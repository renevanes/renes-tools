package nl.rene.tools;

import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * Fijner volume met de volumeknoppen van de telefoon (podcasts, radio en voorlezen).
 *
 * Android kent voor media meestal maar 15 (soms 25) stappen; de onderste klinken als grote sprongen. Zolang Tools iets
 * afspeelt, neemt deze klasse de volumeknoppen over en geeft ze `fijn` keer zo veel (kleinere) stappen als Android:
 * met Tools in beeld via MainActivity.dispatchKeyEvent (werkt op elk toestel), daarbuiten via de mediasessie
 * (MediaSession.setPlaybackToRemote met een eigen VolumeProvider). Dat laatste staat niet elk toestel toe (Android 13+
 * met config_volumeAdjustmentForRemoteGroupSessions uit, zoals Pixels): dan gaan de knoppen buiten Tools gewoon naar
 * Android en volgt Tools dat (volg), zonder dat er iets misgaat. Het geluid is dan: de stap van Android (naar boven afgerond)
 * maal een eigen versterking (gain) in de speler, in dB tussen die stap en de stap eronder. Wordt het volume ergens
 * anders veranderd (de schuif van Android, een koptelefoon, een ander apparaat), dan volgt Tools dat (rebase).
 *
 * Alleen voor gewoon mediageluid: niet voor de wekker (radio als wekker), niet in de auto (die heeft een eigen volume)
 * en niet als het volume op dit toestel vast staat. Alles op de hoofdthread.
 */
final class FijnVolume {

    /** Zoveel keer zo veel stappen als Android. 1,5: elke druk is tweederde stap van Android (raster 3, druk 2); 1,25 en 1,75:
     *  raster 5 en 7, druk 4 (wens van Rene, 15-12-2026: tussenstapjes met een schuif). */
    static final double[] KEUZES = {1.25, 1.5, 1.75, 2, 2.5, 3, 4};
    static final double STANDAARD = 3;
    /** Aangenomen grootte van één stap van Android als het toestel het niet zegt (dB). */
    static final double STAP_DB = 2.5;

    interface Gain { void gain(float g); }
    interface Speelt { boolean nu(); }

    // ---- instelling ----

    static boolean aan(Context c) { return Player.prefs(c).getBoolean("fijnVolume", true); }
    /** De keuze (een oudere installatie heeft alleen een heel getal in fijnStappen). */
    static double fijn(Context c) {
        android.content.SharedPreferences p = Player.prefs(c);
        return norm(p.contains("fijnKeuze") ? p.getFloat("fijnKeuze", (float) STANDAARD) : p.getInt("fijnStappen", (int) STANDAARD));
    }
    static double norm(double f) { for (double x : KEUZES) if (Math.abs(x - f) < 1e-3) return x; return STANDAARD; }
    /** Fijne eenheden per stap van Android: zo valt elke stap van Android op een eenheid. */
    static int raster(double f) { return rasterDruk(norm(f))[0]; }
    /** Eenheden per losse druk. */
    static int druk(double f) { return rasterDruk(norm(f))[1]; }
    private static int[] rasterDruk(double f) {
        for (int d = 1; d <= 4; d++) { double r = f * d; if (Math.abs(r - Math.rint(r)) < 1e-6) return new int[]{(int) Math.rint(r), d}; }
        return new int[]{(int) STANDAARD, 1};
    }

    /** Bewaren en meteen gebruiken bij wat nu speelt. */
    static void zet(Context c, boolean aan, double fijn) {
        Player.prefs(c).edit().putBoolean("fijnVolume", aan).putFloat("fijnKeuze", (float) norm(fijn)).putInt("fijnStappen", (int) Math.round(norm(fijn))).apply();
        new Handler(Looper.getMainLooper()).post(() -> { for (FijnVolume f : levend()) try { f.vernieuw(); } catch (Throwable ignored) { } });
    }

    private static final List<java.lang.ref.WeakReference<FijnVolume>> LEVEND = new ArrayList<>();
    private static synchronized void erbij(FijnVolume f) { for (java.lang.ref.WeakReference<FijnVolume> w : LEVEND) if (w.get() == f) return; LEVEND.add(new java.lang.ref.WeakReference<>(f)); }
    private static synchronized void eraf(FijnVolume f) { for (int i = LEVEND.size() - 1; i >= 0; i--) if (LEVEND.get(i).get() == f) LEVEND.remove(i); }

    /** De speler die nu speelt met fijn volume aan (voor de knoppen terwijl Tools in beeld is), of null. */
    static FijnVolume speler() {
        for (FijnVolume f : levend()) try { if (f.bezig && f.speelt.nu()) return f; } catch (Throwable ignored) { }
        return null;
    }

    /** Voor de schuif in de speler: wat speelt, anders de laatste die nog aan het werk is (gepauzeerd), of null. */
    static FijnVolume huidig() {
        FijnVolume f = speler();
        if (f != null) return f;
        for (FijnVolume x : levend()) if (x.bezig) return x;
        return null;
    }

    /** Het volume voor de schuif in de speler: [niveau, hoogste, fijn 1/0]. Fijn volume aan het werk: de fijne stappen;
     *  anders de stappen van Android. Mag van elke thread. */
    static int[] schuif(Context c) {
        FijnVolume f = huidig();
        if (f != null && f.max > 0) return new int[]{f.niveau, f.max * f.k, 1};
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            return new int[]{a.getStreamVolume(AudioManager.STREAM_MUSIC), a.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0};
        } catch (Throwable e) { return new int[]{0, 0, 0}; }
    }

    /**
     * De schuif in de speler is verschoven (op de hoofdthread): n op een schaal van 0..schaal (zoals de schuif het zag;
     * is de schaal intussen anders, bijv. Fijner volume net uit, dan omrekenen: nooit ineens veel harder). klaar = losgelaten.
     */
    static void schuifNaar(Context c, int n, int schaal, boolean klaar) {
        FijnVolume f = speler();
        List<FijnVolume> l = new ArrayList<>();
        if (f != null) l.add(f); else for (FijnVolume x : levend()) if (x.bezig) l.add(x); // niets speelt: alle gepauzeerde gelijk houden
        if (!l.isEmpty()) {
            for (FijnVolume x : l) { int nu = x.max * x.k; x.naar(schaal > 0 && schaal != nu ? Math.round((float) n * nu / schaal) : n); }
            return;
        }
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (a.isVolumeFixed()) return;
            int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int doel = Math.max(0, Math.min(max, schaal > 0 && schaal != max ? Math.round((float) n * max / schaal) : n));
            a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, 0);
            // Geweigerd (waarschuwing voor hard volume op een koptelefoon): bij loslaten de waarschuwing laten zien
            if (klaar && a.getStreamVolume(AudioManager.STREAM_MUSIC) != doel) a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, AudioManager.FLAG_SHOW_UI);
        } catch (Throwable ignored) { }
    }

    private static synchronized List<FijnVolume> levend() {
        List<FijnVolume> l = new ArrayList<>();
        for (int i = LEVEND.size() - 1; i >= 0; i--) { FijnVolume f = LEVEND.get(i).get(); if (f == null) LEVEND.remove(i); else l.add(f); }
        return l;
    }

    // ---- zuiver (getest in FijnVolumeTest) ----

    /** De stap van Android bij een fijn niveau: naar boven afgerond, binnen min..max. */
    static int stap(int niveau, int k, int min, int max) {
        int s = niveau <= 0 ? 0 : (niveau + k - 1) / k;
        return Math.max(min, Math.min(max, s));
    }

    /**
     * Versterking (0..1) voor een fijn niveau dat `rest` fijne stappen onder stap s ligt. dbOnder/dbStap: het geluid van
     * stap s-1 en s in dB (NaN of oneindig = onbekend). Van stilte (stap 0) naar stap 1: rechtlijnig in amplitude.
     */
    static float gain(int niveau, int k, int s, double dbOnder, double dbStap) {
        int rest = s * k - niveau;
        if (rest <= 0 || k <= 1) return 1f;
        if (rest >= k) return 0f;
        if (s <= 1) return (float) (1.0 - (double) rest / k);
        double d = dbStap - dbOnder;
        if (Double.isNaN(d) || Double.isInfinite(d) || d < 0.3 || d > 20) d = STAP_DB;
        return (float) Math.pow(10, -d * rest / k / 20.0);
    }

    /** Binnen zoveel ms na de vorige druk in dezelfde richting telt een druk als "snel achter elkaar" (of vasthouden). */
    static final long SNEL_MS = 600; // de eerste herhaling bij vasthouden komt pas na ±400–500 ms
    /** Vanaf de zoveelste snelle druk gaat het met hele stappen van Android. */
    static final int SNEL_NA = 2;

    /** Hoe groot één druk is (wens van Rene, 15-12-2026: 's nachts ging harder en zachter te langzaam): klein = een fijne
     *  stap (zoals altijd), gemiddeld = een grote stap, groot = twee (ook snel achter elkaar). Vasthouden blijft een grote stap
     *  per herhaling. Een grote stap is zo'n vijftiende van het hele volume (groteStap): op de meeste telefoons één stap van
     *  Android, op een telefoon met veel stappen (Rene's OPPO: 160) meer. */
    static final String KLEIN = "klein", GEMIDDELD = "gemiddeld", GROOT = "groot";
    static final String[] DRUKKEN = { KLEIN, GEMIDDELD, GROOT };
    static String perDruk(String w) { return GEMIDDELD.equals(w) || GROOT.equals(w) ? w : KLEIN; }
    static String perDruk(Context c) { return perDruk(Player.prefs(c).getString("volDruk", KLEIN)); }
    static void perDrukZet(Context c, String w) {
        Player.prefs(c).edit().putString("volDruk", perDruk(w)).apply();
        new Handler(Looper.getMainLooper()).post(() -> { for (FijnVolume f : levend()) f.perDruk = perDruk(w); });
    }

    /** Hoeveel hele stappen van Android deze druk gaat: 0 = een fijne stap. Zuiver. */
    static int hele(String perDruk, boolean snel) {
        int basis = GROOT.equals(perDruk) ? 2 : GEMIDDELD.equals(perDruk) ? 1 : 0;
        return Math.max(basis, snel ? 1 : 0);
    }

    /** Zoveel stappen van Android zijn samen één grote stap: zo'n vijftiende van het hele volume (15 stappen: 1, 160: 11). Zuiver. */
    static final int GROTE_STAPPEN = 15;
    static int groteStap(int max) { return Math.max(1, Math.round(max / (float) GROTE_STAPPEN)); }

    /** Als doel(), met een aantal hele stappen van Android (0 = een fijne druk). Zuiver. */
    static int doel(int niveau, int k, int druk, int richting, int hele) {
        if (hele <= 0) return doel(niveau, k, druk, richting, false);
        int v = niveau;
        for (int i = 0; i < hele; i++) v = doel(v, k, druk, richting, true);
        return v;
    }

    /**
     * Waar een druk heen gaat: `druk` fijne eenheden, of (snel) naar de volgende hele stap van Android in die richting. Zo
     * is één keer drukken fijn, en gaat vasthouden of snel drukken net zo vlot als zonder fijn volume.
     */
    static int doel(int niveau, int k, int druk, int richting, boolean snel) {
        if (richting > 0) return snel && k > 1 ? (niveau / k + 1) * k : niveau + druk;
        if (richting < 0) return snel && k > 1 ? Math.max(0, (niveau - 1) / k * k) : niveau - druk;
        return niveau;
    }

    /** Hoeveelste snelle druk dit is (0 = een losse druk). Zuiver. */
    static int reeks(int vorige, long sinds, boolean zelfdeRichting) {
        return zelfdeRichting && sinds >= 0 && sinds < SNEL_MS ? vorige + 1 : 0;
    }

    // ---- tellen (alleen aantallen, voor het logboek): komen de knoppen buiten Tools bij de speler aan, ook met het scherm uit? ----

    private static int telSpeler, telSchermUit, telAndroid;

    private void tel() {
        telSpeler++;
        PodcastService.wakkerTeken(); // volumeknoppen: Rene is wakker (misschien gemist; doet niets als er geen podcast speelt)
        try { android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE); if (pm != null && !pm.isInteractive()) telSchermUit++; } catch (Throwable ignored) { }
    }

    /** Wat er sinds de vorige keer geteld is als vaste tekst (en weer op nul), of null als er niets was. Hoofdthread. */
    static String telling() {
        if (telSpeler == 0 && telAndroid == 0) return null;
        String s = "volumeknoppen buiten Tools: via de speler " + telSpeler + " (scherm uit " + telSchermUit + "), door Android zelf " + telAndroid;
        telSpeler = telSchermUit = telAndroid = 0;
        return s;
    }

    // ---- per speler ----

    private final Context app;
    private final AudioManager am;
    private final Gain uit;
    private final Speelt speelt;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private boolean wissel; // een ander apparaat: dat is geen druk op een knop (tellen)
    private final Runnable volgLater = () -> { wissel = true; try { volg(); } finally { wissel = false; } };
    private MediaSession session;
    private Knoppen provider;
    private Kijker kijker;
    private Uitgangen uitgangen;
    private boolean actief = true, gekoppeld, remoteMislukt;
    private volatile boolean bezig;
    private int min, gezet = -1;
    private volatile int k = (int) STANDAARD, max, niveau; // volatile: ook gelezen door de schuif in de speler (brug)
    private int druk = 1;
    private String perDruk = KLEIN;
    private volatile float gain = 1f;
    private long vorigeDruk = -1;
    private int vorigeRichting, snelle;
    /** dB per stap van Android voor de uitgang van nu; leeg na een ander apparaat of opnieuw starten. */
    private double[] dbs;
    private int dbsUitgang = -1;

    /**
     * Het fijne niveau, gedeeld door alle spelers (podcast, radio, voorlezen): wisselen of opnieuw starten houdt het
     * niveau zolang de stap van Android niet veranderd is (anders tot een hele stap harder).
     */
    private static int deelStap = -1, deelNiveau, deelK;

    FijnVolume(Context c, Gain uit, Speelt speelt) {
        app = c.getApplicationContext();
        am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        this.uit = uit;
        this.speelt = speelt;
    }

    /** De versterking die de speler nu moet toepassen (1 = gewoon). Mag van elke thread gelezen worden. */
    float gain() { return gain; }
    int niveau() { return niveau; }
    int hoogste() { return max * k; }

    /**
     * Aan het werk, met de mediasessie van de speler (de knoppen buiten Tools gaan naar de sessie die het laatst
     * speelde) of zonder (null: alleen de knoppen terwijl Tools in beeld is).
     */
    void koppel(MediaSession s) {
        if (gekoppeld && s != session) { stop(); remoteMislukt = false; } // andere sessie: de oude terug naar gewoon
        session = s; gekoppeld = true; erbij(this); vernieuw();
    }

    /** Uit voor bijvoorbeeld de wekker: dan gewoon het volume van Android. Bij elke andere stand van de speler
     *  aanroepen: de knoppen buiten Tools horen alleen bij Tools zolang er gespeeld wordt, en een auto die intussen
     *  verbonden is (autostand) telt zo meteen mee. */
    void actief(boolean a) { actief = a; vernieuw(); }

    /** Loslaten (dienst of voorlezen stopt): knoppen terug naar Android. */
    void los() { stop(); session = null; gekoppeld = false; eraf(this); }

    void vernieuw() {
        if (!(gekoppeld && actief && aan(app) && mag())) { stop(); return; }
        start();
        if (!bezig) return;
        // Alleen tijdens het spelen een eigen volume voor Android (setPlaybackToRemote): gepauzeerd blijft alles gewoon,
        // ook de knop "waar het speelt" in de mediabediening.
        boolean wil = session != null && !remoteMislukt && speeltNu();
        if (wil && provider == null) {
            Knoppen p = new Knoppen(this, max * k, niveau);
            try { session.setPlaybackToRemote(p); provider = p; } catch (Throwable e) { remoteMislukt = true; }
        } else if (!wil && provider != null) lokaal();
    }

    private boolean speeltNu() { try { return speelt.nu(); } catch (Throwable e) { return false; } }

    private void lokaal() {
        provider = null;
        try { if (session != null) session.setPlaybackToLocal(attrs); } catch (Throwable ignored) { }
    }

    private boolean mag() {
        try {
            if (am == null || am.isVolumeFixed()) return false;
            android.app.UiModeManager ui = (android.app.UiModeManager) app.getSystemService(Context.UI_MODE_SERVICE);
            return ui == null || ui.getCurrentModeType() != android.content.res.Configuration.UI_MODE_TYPE_CAR;
        } catch (Throwable e) { return false; }
    }

    private void start() {
        double f = fijn(app);
        int nk = raster(f);
        druk = druk(f);
        perDruk = perDruk(app);
        int nmax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int nmin = Build.VERSION.SDK_INT >= 28 ? am.getStreamMinVolume(AudioManager.STREAM_MUSIC) : 0;
        if (nmax <= 0) { stop(); return; }
        if (bezig && nk == k && nmax == max) { volg(); return; }
        if (provider != null) lokaal(); // andere schaal: straks opnieuw
        dbs = null;
        k = nk; max = nmax; min = Math.max(0, nmin);
        int idx = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        gezet = idx; bezig = true;
        if (idx == deelStap && k == deelK && stap(deelNiveau, k, min, max) == idx) { niveau = deelNiveau; zetGain(gain(niveau, k, idx, db(idx - 1), db(idx))); }
        else { niveau = idx * k; zetGain(1f); onthoud(); }
        if (kijker == null) {
            kijker = new Kijker(this, h);
            try { app.getContentResolver().registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, kijker); } catch (Throwable e) { kijker = null; }
        }
        if (uitgangen == null && Build.VERSION.SDK_INT >= 23) {
            uitgangen = new Uitgangen(this);
            try { am.registerAudioDeviceCallback(uitgangen, h); } catch (Throwable e) { uitgangen = null; }
        }
    }

    private void stop() {
        if (kijker != null) { try { app.getContentResolver().unregisterContentObserver(kijker); } catch (Throwable ignored) { } kijker = null; }
        if (uitgangen != null) { try { am.unregisterAudioDeviceCallback(uitgangen); } catch (Throwable ignored) { } uitgangen = null; }
        h.removeCallbacks(volgLater);
        if (provider != null) lokaal();
        bezig = false;
        gezet = -1;
        zetGain(1f);
    }

    private void onthoud() { deelStap = gezet; deelNiveau = niveau; deelK = k; }

    private void zetGain(float g) {
        if (g == gain) return;
        gain = g;
        try { uit.gain(g); } catch (Throwable ignored) { }
    }

    /** Is het volume ergens anders veranderd (ook: een ander apparaat)? Dan dat aanhouden, zonder eigen versterking. */
    void volg() {
        if (!bezig) return;
        int idx = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (idx == gezet) return;
        gezet = idx; niveau = idx * k; zetGain(1f); onthoud();
        if (!wissel && speeltNu()) telAndroid++;
        dbs = null; // Android wisselt ook van stap bij een ander apparaat (uitvoerkeuze): dB opnieuw opvragen
        if (provider != null) try { provider.setCurrentVolume(niveau); } catch (Throwable ignored) { }
    }

    /** Een ander apparaat (koptelefoon, Bluetooth): Android wisselt dan zelf van stap; even later nakijken. */
    void uitgangVeranderd() { dbs = null; h.removeCallbacks(volgLater); h.postDelayed(volgLater, 600); }

    void stapje(int richting) { stapje(richting, false); }

    /** vast = de knop wordt vastgehouden (herhaalde druk): meteen hele stappen. */
    void stapje(int richting, boolean vast) {
        if (!bezig) return;
        if (richting == AudioManager.ADJUST_MUTE) { naar(0); return; }
        int r = richting == AudioManager.ADJUST_RAISE ? 1 : richting == AudioManager.ADJUST_LOWER ? -1 : 0;
        if (r == 0) return;
        long nu = android.os.SystemClock.uptimeMillis();
        snelle = reeks(snelle, vorigeDruk < 0 ? -1 : nu - vorigeDruk, r == vorigeRichting);
        vorigeDruk = nu; vorigeRichting = r;
        if (snelle == 0 && !mag()) { vernieuw(); return; } // intussen in de auto (niet bij elke druk van een reeks nakijken)
        volg();
        naarNu(doel(niveau, k, druk, r, (vast ? 1 : hele(perDruk, snelle >= SNEL_NA)) * groteStap(max))); // vasthouden: een grote stap per herhaling
    }

    void naar(int v) {
        if (!bezig) return;
        volg();
        naarNu(v);
    }

    private void naarNu(int v) {
        v = Math.max(min * k, Math.min(max * k, v));
        int s = stap(v, k, min, max);
        float g = gain(v, k, s, db(s - 1), db(s));
        // Eerst wat zachter maakt, dan wat harder maakt: geen tik te hard tussendoor
        boolean gezetNu;
        if (s > gezet) { zetGain(g); gezetNu = zetStap(s, 0); } else { gezetNu = zetStap(s, 0); zetGain(g); }
        int echt = gezetNu ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : s; // alleen nakijken als de stap van Android veranderde
        if (echt != s) {
            // Geweigerd, meestal de waarschuwing voor hard volume op een koptelefoon: die laten zien (het volumevenster
            // van Android), anders gebeurt er voor Rene niets zichtbaars. De reeks stopt: vasthouden probeert het niet elke 50 ms opnieuw.
            gezet = echt; zetStap(s, AudioManager.FLAG_SHOW_UI);
            gezet = echt = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            niveau = echt * k; zetGain(1f);
            snelle = 0; vorigeDruk = -1;
        } else niveau = v;
        onthoud();
        if (provider != null) try { provider.setCurrentVolume(niveau); } catch (Throwable ignored) { }
    }

    /** Geeft true als Android echt gevraagd is een andere stap te zetten. */
    private boolean zetStap(int s, int vlag) {
        if (s == gezet) return false;
        gezet = s;
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, s, vlag); } catch (Throwable ignored) { }
        return true;
    }

    /** Hoe hard een stap van Android klinkt op het apparaat waar het geluid nu heen gaat (dB), of NaN. */
    private double db(int s) {
        if (s <= 0) return Double.NEGATIVE_INFINITY;
        if (Build.VERSION.SDK_INT < 28 || s > max) return Double.NaN;
        // Onthouden per uitgang: zo vraagt een druk Android niets extra's (snel, ook bij vasthouden)
        if (dbs == null || dbs.length != max + 1) { dbs = new double[max + 1]; java.util.Arrays.fill(dbs, Double.MAX_VALUE); dbsUitgang = uitgang(); }
        if (dbs[s] == Double.MAX_VALUE) {
            double d;
            try { d = am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, s, dbsUitgang); } catch (Throwable e) { d = Double.NaN; }
            dbs[s] = d;
        }
        return dbs[s];
    }

    private int uitgang() {
        if (Build.VERSION.SDK_INT >= 33) try {
            List<AudioDeviceInfo> l = am.getAudioDevicesForAttributes(attrs);
            if (l != null && !l.isEmpty()) return l.get(0).getType();
        } catch (Throwable ignored) { }
        int beste = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
        try {
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return t;
                if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) beste = t;
            }
        } catch (Throwable ignored) { }
        return beste;
    }

    /** Koptelefoon of Bluetooth erbij of eraf. */
    static final class Uitgangen extends android.media.AudioDeviceCallback {
        private final java.lang.ref.WeakReference<FijnVolume> f;
        Uitgangen(FijnVolume f) { this.f = new java.lang.ref.WeakReference<>(f); }
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { FijnVolume v = f.get(); if (v != null) v.uitgangVeranderd(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { FijnVolume v = f.get(); if (v != null) v.uitgangVeranderd(); }
    }

    /** De volumeknoppen (en de schuif in het volumevenster van Android) terwijl Tools speelt. */
    static final class Knoppen extends VolumeProvider {
        private final java.lang.ref.WeakReference<FijnVolume> f;
        Knoppen(FijnVolume f, int max, int nu) { super(VOLUME_CONTROL_ABSOLUTE, max, nu); this.f = new java.lang.ref.WeakReference<>(f); }
        @Override public void onAdjustVolume(int richting) { FijnVolume v = f.get(); if (v != null) try { if (richting != 0) v.tel(); v.stapje(richting); } catch (Throwable ignored) { } }
        @Override public void onSetVolumeTo(int niveau) { FijnVolume v = f.get(); if (v != null) try { v.naar(niveau); } catch (Throwable ignored) { } }
    }

    /** Ziet veranderingen van het mediavolume buiten Tools om. */
    static final class Kijker extends ContentObserver {
        private final java.lang.ref.WeakReference<FijnVolume> f;
        Kijker(FijnVolume f, Handler h) { super(h); this.f = new java.lang.ref.WeakReference<>(f); }
        @Override public void onChange(boolean self) { FijnVolume v = f.get(); if (v != null) try { v.volg(); } catch (Throwable ignored) { } }
    }
}
