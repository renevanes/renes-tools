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
    /** Grenzen voor eigen stapgroottes (%) en maximumvolume (%). */
    static final int STAP_MIN = 0, STAP_MAX = 25, SNEL_PCT_STANDAARD = 7;
    static final int SNEL_NA_MIN = 0, SNEL_NA_MAX = 3;
    static final int SPELER_ZELFDE = 0, SPELER_FIJN = -1;
    static final int MAX_MIN = 20, MAX_MAX = 100, MAX_STANDAARD = 100;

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
        for (FijnVolume f : levend()) try { if (f.bezig && !f.bevroren && f.speelt.nu()) return f; } catch (Throwable ignored) { }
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

    /** schuif(), maar eerst nakijken of Android intussen iets anders heeft staan (een gepauzeerde speler hoort dat soms pas
     *  later: Kijker). Alleen op de hoofdthread. */
    static int[] schuifVers(Context c) {
        long nu = android.os.SystemClock.uptimeMillis();
        for (FijnVolume f : levend()) try { if (f.bezig && (f.laatsteZet < 0 || nu - f.laatsteZet > 400)) f.volg(); } catch (Throwable ignored) { }
        return schuif(c);
    }

    /**
     * De schuif in de speler is verschoven (op de hoofdthread): n op een schaal van 0..schaal (zoals de schuif het zag;
     * is de schaal intussen anders, bijv. Fijner volume net uit, dan omrekenen: nooit ineens veel harder). klaar = losgelaten.
     */
    static void schuifNaar(Context c, int n, int schaal, boolean klaar) {
        int mp = grensNu(c);
        FijnVolume f = speler();
        List<FijnVolume> l = new ArrayList<>();
        if (f != null) l.add(f); else for (FijnVolume x : levend()) if (x.bezig) l.add(x); // niets speelt: alle gepauzeerde gelijk houden
        if (!l.isEmpty()) {
            for (FijnVolume x : l) {
                int nu = x.max * x.k;
                int doel = schaal > 0 && schaal != nu ? Math.round((float) n * nu / schaal) : n;
                int cap = bovengrens(nu, mp);
                if (doel > cap && doel > x.niveau) doel = Math.max(x.niveau, cap);
                x.naar(doel);
            }
            return;
        }
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (a.isVolumeFixed()) return;
            int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int oud = a.getStreamVolume(AudioManager.STREAM_MUSIC);
            int doel = Math.max(0, Math.min(max, schaal > 0 && schaal != max ? Math.round((float) n * max / schaal) : n));
            int cap = bovengrens(max, mp);
            if (doel > cap && doel > oud) doel = Math.max(oud, cap);
            a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, 0);
            // Geweigerd (waarschuwing voor hard volume op een koptelefoon): bij loslaten de waarschuwing laten zien
            if (klaar && doel > oud && doel * 2 > max && a.getStreamVolume(AudioManager.STREAM_MUSIC) != doel) {
                a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, AudioManager.FLAG_SHOW_UI);
            }
        } catch (Throwable ignored) { }
    }

    /** Stapje vanuit de spelerknoppen (− / +) op de hoofdthread: geeft [niveau, hoogste, fijn 1/0]. */
    static int[] knopStap(Context c, int richting) {
        int r = richting > 0 ? 1 : richting < 0 ? -1 : 0;
        if (r == 0) return schuif(c);
        int pct = spelerKiesPct(spelerPct(c), stapPct(c));
        int mp = grensNu(c);
        FijnVolume f = huidig();
        if (f != null && f.bezig && f.max > 0) {
            f.stapMetPct(r, pct, mp);
            return new int[]{f.niveau, f.max * f.k, 1};
        }
        int[] v = stapZonderSpeler(c, r, pct, mp);
        spoor('s', r, v == null ? 'N' : v[2] != 0 ? 'S' : 'R');
        return v != null ? new int[]{v[0], v[1], 0} : schuif(c);
    }

    /** Hardware-volumeknop terwijl de grote speler open is maar er niets speelt (gepauzeerd of klaargezet). Hoofdthread. */
    private static long losVorigeDruk = -1;
    private static int losVorigeRichting, losSnelle;
    static int[] stapLos(Context c, int richting, boolean vast) {
        if (!magOp(c)) return null;
        FijnVolume f = huidig();
        if (f != null && f.bezig && f.max > 0) {
            f.stapje(richting, vast);
            return new int[]{f.niveau, f.max * f.k};
        }
        int r = richting == AudioManager.ADJUST_RAISE ? 1 : richting == AudioManager.ADJUST_LOWER ? -1 : 0;
        if (r == 0) return null;
        long nu = android.os.SystemClock.uptimeMillis();
        losSnelle = reeks(losSnelle, losVorigeDruk < 0 ? -1 : nu - losVorigeDruk, r == losVorigeRichting);
        losVorigeDruk = nu; losVorigeRichting = r;
        int pct = kiesPct(stapPct(c), snelPct(c), snelNa(c), losSnelle, vast);
        int[] v = stapZonderSpeler(c, r, pct, grensNu(c));
        spoor('p', r, v == null ? 'N' : v[2] != 0 ? 'S' : 'R'); // p = speler open, er speelt niets
        return v;
    }

    private static int[] stapZonderSpeler(Context c, int r, int pct, int mp) {
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (a == null || a.isVolumeFixed()) return null;
            int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int min = Build.VERSION.SDK_INT >= 28 ? Math.max(0, a.getStreamMinVolume(AudioManager.STREAM_MUSIC)) : 0;
            if (max <= 0) return null;
            int oud = a.getStreamVolume(AudioManager.STREAM_MUSIC);
            int doel;
            if (pct == 0) {
                final int uit = uitgang(a, null), laag = Math.max(1, min);
                final double[] gevraagd = new double[max + 1];
                java.util.Arrays.fill(gevraagd, Double.MAX_VALUE);
                Curve curve = i -> { // alleen de stappen die nodig zijn (meestal 2 tot 5), elk één keer
                    if (i <= 0) return Double.NEGATIVE_INFINITY;
                    if (i > max || i < laag || Build.VERSION.SDK_INT < 28) return Double.NaN;
                    if (gevraagd[i] == Double.MAX_VALUE) {
                        double d;
                        try { d = a.getStreamVolumeDb(AudioManager.STREAM_MUSIC, i, uit); } catch (Throwable e) { d = Double.NaN; }
                        gevraagd[i] = d;
                    }
                    return gevraagd[i];
                };
                doel = binnenGrens(hoorbaarDoel(oud, 1, 1, r, max, curve, groteStap(max)), oud, max, r, mp);
            } else doel = doelStap(oud, max, 1, 1, r, Math.max(0, pct), mp);
            doel = Math.max(min, Math.min(max, doel));
            if (doel != oud) {
                a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, 0);
                if (doel > oud && doel * 2 > max) {
                    int echt = a.getStreamVolume(AudioManager.STREAM_MUSIC);
                    if (echt != doel) {
                        a.setStreamVolume(AudioManager.STREAM_MUSIC, doel, AudioManager.FLAG_SHOW_UI);
                        doel = a.getStreamVolume(AudioManager.STREAM_MUSIC);
                    }
                }
            }
            return new int[]{doel, max, doel != oud ? 1 : 0};
        } catch (Throwable e) { return null; }
    }

    private static boolean magOp(Context c) {
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (a == null || a.isVolumeFixed() || a.getMode() != AudioManager.MODE_NORMAL) return false;
            android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            return ui == null || ui.getCurrentModeType() != android.content.res.Configuration.UI_MODE_TYPE_CAR;
        } catch (Throwable e) { return false; }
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
    /** Vanaf de zoveelste snelle druk gaat het met de snelle stap (standaard vanaf de 3e druk). */
    static final int SNEL_NA = 2;

    /** Hoe groot één druk is (legacy klein/gemiddeld/groot en vrij instelbaar percentage stapPct 0..25). */
    static final String KLEIN = "klein", GEMIDDELD = "gemiddeld", GROOT = "groot";
    static final String[] DRUKKEN = { KLEIN, GEMIDDELD, GROOT };
    static String perDruk(String w) { return GEMIDDELD.equals(w) || GROOT.equals(w) ? w : KLEIN; }
    static String perDruk(Context c) { return perDruk(Player.prefs(c).getString("volDruk", KLEIN)); }
    static int stapPctVanDruk(String w) { return GROOT.equals(w) ? 13 : GEMIDDELD.equals(w) ? 7 : 0; }
    static String drukVanStapPct(int p) { return p <= 0 ? KLEIN : p <= 9 ? GEMIDDELD : GROOT; }

    static int stapPct(int p) { return Math.max(STAP_MIN, Math.min(STAP_MAX, p)); }
    static int snelPct(int p) { return Math.max(STAP_MIN, Math.min(STAP_MAX, p)); }
    static int snelNa(int n) { return Math.max(SNEL_NA_MIN, Math.min(SNEL_NA_MAX, n)); }
    static int spelerPct(int p) { return p == SPELER_FIJN ? SPELER_FIJN : p <= 0 ? SPELER_ZELFDE : Math.min(STAP_MAX, p); }
    static int maxPct(int p) { return p <= 0 || p >= MAX_MAX ? MAX_MAX : Math.max(MAX_MIN, p); }
    static int bovengrens(int totaal, int maxPct) {
        int m = maxPct <= 0 || maxPct >= MAX_MAX ? MAX_MAX : maxPct; // geen ondergrens: de avondgrens kan lager zijn dan MAX_MIN
        return m >= MAX_MAX || totaal <= 0 ? totaal : Math.max(1, Math.min(totaal, Math.round(totaal * m / 100f)));
    }

    static int stapPct(Context c) {
        android.content.SharedPreferences p = Player.prefs(c);
        return p.contains("volStapPct") ? stapPct(p.getInt("volStapPct", 0)) : stapPctVanDruk(perDruk(c));
    }
    static int snelPct(Context c) {
        android.content.SharedPreferences p = Player.prefs(c);
        if (p.contains("volSnelPct")) return snelPct(p.getInt("volSnelPct", SNEL_PCT_STANDAARD));
        return GROOT.equals(perDruk(c)) ? 13 : SNEL_PCT_STANDAARD;
    }
    static int snelNa(Context c) { return snelNa(Player.prefs(c).getInt("volSnelNa", SNEL_NA)); }
    static int spelerPct(Context c) { return spelerPct(Player.prefs(c).getInt("volSpelerPct", SPELER_ZELFDE)); }
    static int maxPct(Context c) { return maxPct(Player.prefs(c).getInt("volMaxPct", MAX_STANDAARD)); }
    /** De bovengrens die nu geldt: het maximumvolume, en in de avond (of met de avondmodus) ook het hoogste volume 's avonds
     *  (PodcastVolume, wens van Rene 17-12-2026). Dat kan lager zijn dan MAX_MIN. */
    static int grensNu(Context c) { return laagste(maxPct(c), PodcastVolume.grens(c)); }
    /** De laagste van het maximumvolume en de avondgrens (0 = geen avondgrens). Zuiver. */
    static int laagste(int maxPct, int avondPct) { int m = maxPct(maxPct); return avondPct > 0 && avondPct < m ? avondPct : m; }

    static void perDrukZet(Context c, String w) {
        String d = perDruk(w);
        int sp = stapPctVanDruk(d);
        android.content.SharedPreferences.Editor ed = Player.prefs(c).edit().putString("volDruk", d).putInt("volStapPct", sp);
        if (GROOT.equals(d)) ed.putInt("volSnelPct", 13);
        ed.apply();
        verversOpties(c);
    }

    /** Eigen instellingen voor stapgroottes, snel drukken en maximumvolume bewaren en meteen toepassen. */
    static void zetOpties(Context c, org.json.JSONObject o) {
        if (o == null) return;
        android.content.SharedPreferences.Editor ed = Player.prefs(c).edit();
        if (o.has("stapPct")) { int p = stapPct(o.optInt("stapPct", 0)); ed.putInt("volStapPct", p).putString("volDruk", drukVanStapPct(p)); }
        if (o.has("snelPct")) ed.putInt("volSnelPct", snelPct(o.optInt("snelPct", SNEL_PCT_STANDAARD)));
        if (o.has("snelNa")) ed.putInt("volSnelNa", snelNa(o.optInt("snelNa", SNEL_NA)));
        if (o.has("spelerPct")) ed.putInt("volSpelerPct", spelerPct(o.optInt("spelerPct", SPELER_ZELFDE)));
        if (o.has("maxPct")) ed.putInt("volMaxPct", maxPct(o.optInt("maxPct", MAX_STANDAARD)));
        ed.apply();
        verversOpties(c);
    }

    private static void verversOpties(Context c) {
        final Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            int sp = stapPct(app), sn = snelPct(app), sna = snelNa(app), mp = maxPct(app);
            for (FijnVolume f : levend()) {
                f.stapPct = sp; f.snelPct = sn; f.snelNa = sna; f.maxPct = mp;
            }
        });
    }

    /** Hoeveel hele stappen van Android deze druk gaat: 0 = een fijne stap. Zuiver. */
    static int hele(String perDruk, boolean snel) {
        int basis = GROOT.equals(perDruk) ? 2 : GEMIDDELD.equals(perDruk) ? 1 : 0;
        return Math.max(basis, snel ? 1 : 0);
    }

    /** Zoveel stappen van Android zijn samen één grote stap: zo'n vijftiende van het hele volume (15 stappen: 1, 160: 11). Zuiver. */
    static final int GROTE_STAPPEN = 15;
    static int groteStap(int max) { return Math.max(1, Math.round(max / (float) GROTE_STAPPEN)); }

    /**
     * Hoeveel hele stappen van Android nauwkeurig overeenkomen met `pct`%, of 0 als fijne eenheden nauwkeuriger zijn.
     * Op telefoons met veel stappen (zoals 160) blijven alle percentages op hele stappen van Android: geen extra
     * versterking in MediaPlayer, dus directe reactie zonder buffervertraging of compressor-effect. Zuiver.
     */
    static int heleAndroidStap(int max, int pct) {
        if (max <= 0 || pct <= 0) return 0;
        int h = Math.round(max * pct / 100f);
        if (h < 1) return 0;
        double echt = h * 100.0 / max;
        return Math.abs(echt - pct) <= Math.max(0.5, pct * 0.08) ? h : 0;
    }

    /** Welke stap (%) geldt voor deze druk op de volumeknop: 0 = hoorbaar (zo'n 1 dB, hoorbaarDoel). Zuiver. */
    static int kiesPct(int stapPct, int snelPct, int snelNa, int snelle, boolean vast) {
        boolean isSnel = vast || (snelNa > 0 && snelle >= snelNa);
        if (isSnel && snelPct > 0) return snelPct;
        return stapPct(stapPct);
    }

    /** Welke stap (%) geldt voor de knoppen in de speler: 0 = een hoorbaar stapje, ECHT_FIJN = één fijn stapje. Zuiver. */
    static int spelerKiesPct(int spelerPct, int stapPct) {
        if (spelerPct == SPELER_FIJN) return ECHT_FIJN;
        return spelerPct > 0 ? stapPct(spelerPct) : stapPct(stapPct);
    }

    /** Waar een stap van `pct`% (0 = één fijn stapje) heen gaat, met optionele bovengrens `maxPct`. Zuiver. */
    static int doelStap(int niveau, int max, int k, int druk, int richting, int pct, int maxPct) {
        if (richting == 0 || max <= 0 || k <= 0) return niveau;
        int totaal = max * k;
        int v;
        if (pct <= 0) {
            v = niveau + (richting > 0 ? druk : -druk);
        } else {
            int hele = heleAndroidStap(max, pct);
            if (hele > 0) {
                v = doel(niveau, k, druk, richting, hele);
            } else {
                int eenheden = Math.max(druk, Math.round(totaal * pct / 100f));
                v = niveau + (richting > 0 ? eenheden : -eenheden);
            }
        }
        v = Math.max(0, Math.min(totaal, v));
        if (richting > 0) {
            int cap = bovengrens(totaal, maxPct);
            if (v > cap) v = Math.max(niveau, cap);
        }
        return v;
    }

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

    /**
     * Stap per druk 0% = elke druk minstens zo'n HOORBAAR_DB (wens van Rene, 23-12-2026: op zijn telefoon met 160 stappen
     * van Android en vier keer zo fijn was een fijn stapje ±0,1 dB: je hoorde alleen elke vierde druk). Een fijn stapje
     * blijft als dat al hoorbaar is; zijn er zoveel fijne stapjes nodig als een stap van Android, dan gaat het met hele
     * stappen van Android (meteen, zonder versterking in de speler), tot het verschil HOORBAAR_DB is, hooguit `cap`.
     * curve[i] = het geluid van stap i in dB (NaN = onbekend: dan STAP_DB per stap). Zuiver (FijnVolumeTest).
     */
    static final double HOORBAAR_DB = 1.0;
    /** De knoppen in de speler met "Eén fijn stapje": echt één fijn stapje, ook als dat niet te horen is. */
    static final int ECHT_FIJN = -1;
    /** Het geluid van stap i van Android in dB (NaN = onbekend, stap 0 = -oneindig). */
    interface Curve { double db(int i); }
    static int hoorbaarDoel(int niveau, int k, int druk, int richting, int max, double[] curve, int cap) {
        return hoorbaarDoel(niveau, k, druk, richting, max, (Curve) i -> i <= 0 ? Double.NEGATIVE_INFINITY : curve == null || i >= curve.length ? Double.NaN : curve[i], cap);
    }
    static int hoorbaarDoel(int niveau, int k, int druk, int richting, int max, Curve curve, int cap) {
        if (richting == 0 || max <= 0 || k <= 0) return niveau;
        int totaal = max * k;
        int s = stap(niveau, k, 0, max);
        int naast = Math.max(0, Math.min(max, s + (richting > 0 ? 1 : -1)));
        if (naast == s) return richting > 0 ? totaal : 0; // bovenaan meteen naar het hoogste (de laatste fijne stapjes hoor je niet)
        double d = Math.abs(dbVan(curve, s) - dbVan(curve, naast));
        if (Double.isNaN(d)) d = STAP_DB;
        else if (d > 20) d = 20; // naar of van stil
        else if (d < 0.05) d = 0.05; // heel kleine stappen: dan hele stappen van Android
        int u = Math.max(druk, (int) Math.ceil(HOORBAAR_DB * k / d - 1e-9));
        if (u < k && k > 1) return Math.max(0, Math.min(totaal, niveau + (richting > 0 ? u : -u)));
        int start = richting > 0 ? niveau / k : s; // het geluid nu, voorzichtig geschat: de stap waar het vandaan komt
        int v = niveau;
        for (int h = 0; h < Math.max(1, cap); h++) {
            int w = doel(v, k, druk, richting, true);
            if (w == v) break;
            v = w;
            double verschil = Math.abs(dbVan(curve, v / k) - dbVan(curve, start));
            if (Double.isNaN(verschil)) verschil = Math.abs(v / k - start) * STAP_DB;
            if (verschil >= HOORBAAR_DB - 1e-9 || v <= 0 || v >= totaal) break;
        }
        return Math.max(0, Math.min(totaal, v));
    }
    private static double dbVan(Curve curve, int i) {
        if (i <= 0) return Double.NEGATIVE_INFINITY;
        try { return curve.db(i); } catch (Throwable e) { return Double.NaN; }
    }
    /** Een doel binnen het hoogste volume houden (zoals doelStap). Zuiver. */
    static int binnenGrens(int v, int niveau, int totaal, int richting, int maxPct) {
        v = Math.max(0, Math.min(totaal, v));
        if (richting > 0) { int c = bovengrens(totaal, maxPct); if (v > c) v = Math.max(niveau, c); }
        return v;
    }

    /** Hoeveelste snelle druk dit is (0 = een losse druk). Zuiver. */
    static int reeks(int vorige, long sinds, boolean zelfdeRichting) {
        return zelfdeRichting && sinds >= 0 && sinds < SNEL_MS ? vorige + 1 : 0;
    }

    // ---- tellen (alleen aantallen, voor het logboek): komen de knoppen buiten Tools bij de speler aan, ook met het scherm uit? ----

    private static int telSpeler, telSchermUit, telAndroid;

    /**
     * Wat elke druk deed (wens van Rene, 21-12-2026: het volume reageerde niet altijd), voor het logboek: per druk de
     * richting en een vaste letter (SPOOR_UITLEG), hooguit SPOOR_MAX, plus tellingen per letter. Alleen vaste tekens en
     * kleine getallen. Hoofdthread.
     */
    static final int SPOOR_MAX = 30; // samen met de stand onder Logboek.MAX_REGEL
    /** S = andere stap van Android, F = alleen het fijne volume (versterking in de speler), G = tegengehouden door het
     *  hoogste volume (ook 's avonds), R = aan de rand (al stil of al op het hoogste), W = Android weigerde (waarschuwing
     *  voor hard volume), N = niet uitgevoerd (de speler was niet aan het werk of het mocht niet). */
    static final String SPOOR_UITLEG = "SFGRWN";
    private static final StringBuilder SPOOR = new StringBuilder();
    private static final int[] SPOOR_TEL = new int[SPOOR_UITLEG.length()];
    private static int spoorAantal;
    private static String spoorStand;

    /** Eén druk vastleggen. bron: k = volumeknop buiten Tools, t = volumeknop in Tools, s = knop in de speler. Zuiver deel: letter(). */
    static synchronized void spoor(char bron, int richting, char letter) {
        int i = SPOOR_UITLEG.indexOf(letter);
        if (i >= 0) SPOOR_TEL[i]++;
        spoorAantal++;
        if (SPOOR.length() / 4 >= SPOOR_MAX) SPOOR.delete(0, 4);
        SPOOR.append(bron).append(richting > 0 ? '+' : richting < 0 ? '-' : '0').append(letter).append(' ');
    }

    /** De letter bij een druk: wat er veranderde. Zuiver (FijnVolumeTest). */
    static char letter(boolean uitgevoerd, int vorigNiveau, int nieuwNiveau, int vorigeStap, int nieuweStap, boolean geweigerd, boolean grens) {
        if (!uitgevoerd) return 'N';
        if (geweigerd) return 'W';
        if (nieuweStap != vorigeStap) return 'S';
        if (nieuwNiveau != vorigNiveau) return 'F';
        return grens ? 'G' : 'R';
    }

    /** Het spoor als vaste tekst (en weer leeg), of null. */
    static synchronized String spoorTekst() {
        if (spoorAantal == 0) return null;
        StringBuilder t = new StringBuilder("volumedrukken ").append(spoorAantal).append(':');
        for (int i = 0; i < SPOOR_TEL.length; i++) if (SPOOR_TEL[i] > 0) t.append(' ').append(SPOOR_UITLEG.charAt(i)).append(SPOOR_TEL[i]);
        if (spoorStand != null) t.append("; ").append(spoorStand);
        t.append("; laatste: ").append(SPOOR.toString().trim());
        SPOOR.setLength(0); java.util.Arrays.fill(SPOOR_TEL, 0); spoorAantal = 0; spoorStand = null;
        return t.toString();
    }

    /** Hoe het volume stond bij de laatste druk (alleen instellingen en stappen). */
    private void spoorStand() {
        String gl = PodcastService.gelijkStand;
        zetSpoorStand("android " + gezet + "/" + max + ", fijn " + k + "/" + druk + ", stap " + stapPct + "% snel " + snelPct + "%, grens "
                + laagste(maxPct, PodcastVolume.grens(app)) + "%, versterking " + Math.round(gain * 100) + "%, gelijk " + ("aan".equals(gl) ? "aan" : "uit"));
    }
    private static synchronized void zetSpoorStand(String s) { spoorStand = s; }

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

    /** telling() en het spoor samen (elk op een eigen regel), of null. Hoofdthread. */
    static String[] verslag() {
        String a = telling(), b = spoorTekst();
        if (a == null && b == null) return null;
        return a == null ? new String[]{b} : b == null ? new String[]{a} : new String[]{a, b};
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
    /** Er wordt gebeld: de volumeknoppen zijn van het gesprek, het fijne niveau van de speler blijft precies zoals het was. */
    private volatile boolean bevroren;
    private long normaalSinds = -1;
    private static final long DOOI_MS = 1000;
    private final Runnable dooi = this::vernieuw;
    private int min, gezet = -1;
    private volatile int k = (int) STANDAARD, max, niveau; // volatile: ook gelezen door de schuif in de speler (brug)
    private int druk = 1;
    private int stapPct, snelPct = SNEL_PCT_STANDAARD, snelNa = SNEL_NA, maxPct = MAX_STANDAARD;
    private volatile float gain = 1f;
    private long vorigeDruk = -1, laatsteZet = -1, magT = -1;
    private boolean magCache = true;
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
        magT = -1;
        if (bezig && gekoppeld && actief && aan(app) && blijftBevroren()) {
            bevroren = true;
            if (provider != null) lokaal();
            h.removeCallbacks(dooi); h.postDelayed(dooi, DOOI_MS); // zelf kijken wanneer het gesprek voorbij is
            return;
        }
        bevroren = false; normaalSinds = -1;
        if (!(gekoppeld && actief && aan(app) && mag())) {
            stop();
            if (gekoppeld && actief && aan(app) && belt()) h.postDelayed(dooi, DOOI_MS); // begonnen tijdens een gesprek: daarna alsnog
            return;
        }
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

    /** Tijdens een oproep (de speler die het volgt, vraagt dit steeds): begint er een, dan meteen de knoppen loslaten. */
    void kijk() { if (bezig && !bevroren && belt()) vernieuw(); }

    /** Belt het, of is het net voorbij (Android schakelt dan nog terug naar de gewone uitgang)? */
    private boolean blijftBevroren() {
        if (belt()) { normaalSinds = -1; return true; }
        if (!bevroren) return false;
        long nu = android.os.SystemClock.uptimeMillis();
        if (normaalSinds < 0) normaalSinds = nu;
        return nu - normaalSinds < DOOI_MS;
    }

    private boolean belt() { try { return am.getMode() != AudioManager.MODE_NORMAL; } catch (Throwable e) { return false; } }

    private boolean speeltNu() { try { return speelt.nu(); } catch (Throwable e) { return false; } }

    private void lokaal() {
        provider = null;
        try { if (session != null) session.setPlaybackToLocal(attrs); } catch (Throwable ignored) { }
    }

    private boolean mag() {
        long nu = android.os.SystemClock.uptimeMillis();
        if (magT >= 0 && nu - magT < 5000) return magCache;
        magCache = magOp(app);
        magT = nu;
        return magCache;
    }

    private void start() {
        double f = fijn(app);
        int nk = raster(f);
        druk = druk(f);
        stapPct = stapPct(app);
        snelPct = snelPct(app);
        snelNa = snelNa(app);
        maxPct = maxPct(app);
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
        h.removeCallbacks(volgLater); h.removeCallbacks(dooi); normaalSinds = -1;
        if (provider != null) lokaal();
        bezig = false; bevroren = false;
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
    void volg() { if (!bevroren) volgNu(); } // tijdens een gesprek wisselt Android zelf van uitgang en stap: daarna nakijken

    private void volgNu() {
        if (!bezig) return;
        int idx = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (idx == gezet) return;
        gezet = idx; niveau = idx * k; zetGain(1f);
        dbs = null; // Android wisselt ook van stap bij een ander apparaat (uitvoerkeuze): dB opnieuw opvragen
        if (provider != null) try { provider.setCurrentVolume(niveau); } catch (Throwable ignored) { }
        if (this == huidig()) {
            onthoud();
            if (!wissel && speeltNu()) telAndroid++;
            try { MainActivity.volumeStatus(niveau, max * k); } catch (Throwable ignored) { }
        }
    }

    /** Een ander apparaat (koptelefoon, Bluetooth): Android wisselt dan zelf van stap; even later nakijken. */
    void uitgangVeranderd() { dbs = null; magT = -1; h.removeCallbacks(volgLater); h.postDelayed(volgLater, 600); }

    void stapje(int richting) { stapje(richting, false); }

    /** vast = de knop wordt vastgehouden (herhaalde druk): meteen de snelle stap. */
    void stapje(int richting, boolean vast) { stapje(richting, vast, 't'); }

    /** bron: zie spoor(). */
    void stapje(int richting, boolean vast, char bron) {
        int r = richting == AudioManager.ADJUST_RAISE ? 1 : richting == AudioManager.ADJUST_LOWER ? -1 : 0;
        if (!bezig) { if (r != 0) spoor(bron, r, 'N'); return; }
        if (richting == AudioManager.ADJUST_MUTE) { naar(0); return; }
        if (r == 0) return;
        long nu = android.os.SystemClock.uptimeMillis();
        snelle = reeks(snelle, vorigeDruk < 0 ? -1 : nu - vorigeDruk, r == vorigeRichting);
        vorigeDruk = nu; vorigeRichting = r;
        if (snelle == 0 && !mag()) { vernieuw(); spoor(bron, r, 'N'); return; } // gecachet (5 s): geen Binder-vertraging bij elke druk
        if (snelle == 0 && (kijker == null || laatsteZet < 0 || nu - laatsteZet > 400)) volg(); // alleen nakijken als er geen recente eigen druk was
        int pct = kiesPct(stapPct, snelPct, snelNa, snelle, vast);
        doeDruk(bron, r, pct, laagste(maxPct, PodcastVolume.grens(app))); // ook het hoogste volume 's avonds
    }

    /** Een losse stap (vanuit de knoppen in de speler) met een opgegeven percentage (0 = hoorbaar, ECHT_FIJN = één fijn stapje). */
    void stapMetPct(int r, int pct, int mp) {
        if (r == 0) return;
        if (!bezig) { spoor('s', r, 'N'); return; }
        long nu = android.os.SystemClock.uptimeMillis();
        if (kijker == null || laatsteZet < 0 || nu - laatsteZet > 400) volgNu();
        doeDruk('s', r, pct, mp);
    }

    /** Eén druk uitvoeren en vastleggen in het spoor. */
    private void doeDruk(char bron, int r, int pct, int mp) {
        int vorig = niveau, vorigeStap = gezet;
        int doel, vrij;
        if (pct == 0) {
            vrij = hoorbaarDoel(niveau, k, druk, r, max, this::db, groteStap(max)); // db() vraagt alleen wat nodig is, gecachet
            doel = binnenGrens(vrij, niveau, max * k, r, mp);
        } else {
            int p = Math.max(0, pct); // ECHT_FIJN: één fijn stapje
            doel = doelStap(niveau, max, k, druk, r, p, mp);
            vrij = doelStap(niveau, max, k, druk, r, p, MAX_MAX);
        }
        boolean grens = r > 0 && doel != vrij;
        boolean geweigerd = naarNu(doel, false);
        spoor(bron, r, letter(true, vorig, niveau, vorigeStap, gezet, geweigerd, grens));
        spoorStand();
    }

    void naar(int v) { naar(v, false); }
    void naar(int v, boolean meld) {
        if (!bezig) return;
        long nu = android.os.SystemClock.uptimeMillis();
        if (kijker == null || laatsteZet < 0 || nu - laatsteZet > 400) volgNu();
        naarNu(v, meld);
    }

    /** Geeft true als Android de stap weigerde. */
    private boolean naarNu(int v, boolean meld) {
        int vorig = niveau;
        int oudStap = gezet;
        v = Math.max(min * k, Math.min(max * k, v));
        int s = stap(v, k, min, max);
        float g = gain(v, k, s, db(s - 1), db(s));
        // Eerst wat zachter maakt, dan wat harder maakt: geen tik te hard tussendoor
        boolean gezetNu, geweigerd = false;
        if (s > oudStap) { zetGain(g); gezetNu = zetStap(s, 0); } else { gezetNu = zetStap(s, 0); zetGain(g); }
        // Alleen bij harder boven halverwege nakijken of Android het tegenhield (koptelefoon-waarschuwing): scheelt een Binder-aanroep bij elke druk
        int echt = (gezetNu && s > oudStap && s * 2 > max) ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : s;
        if (echt != s) {
            // Geweigerd, meestal de waarschuwing voor hard volume op een koptelefoon: die laten zien (het volumevenster
            // van Android), anders gebeurt er voor Rene niets zichtbaars. De reeks stopt: vasthouden probeert het niet elke 50 ms opnieuw.
            gezet = echt; zetStap(s, AudioManager.FLAG_SHOW_UI);
            gezet = echt = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            niveau = echt * k; zetGain(1f);
            snelle = 0; vorigeDruk = -1;
            geweigerd = true;
        } else niveau = v;
        laatsteZet = android.os.SystemClock.uptimeMillis();
        onthoud();
        // Andere gepauzeerde instanties (bijv. Radio naast Podcasts) synchroon houden zodat hun ContentObserver niet terugspringt
        for (FijnVolume x : levend()) {
            if (x != this && x.bezig) {
                x.gezet = gezet;
                if (x.k == k && x.max == max) { x.niveau = niveau; x.zetGain(gain); }
            }
        }
        if (provider != null && niveau != vorig) try { provider.setCurrentVolume(niveau); } catch (Throwable ignored) { }
        if (meld) try { MainActivity.volumeStatus(niveau, max * k); } catch (Throwable ignored) { }
        return geweigerd;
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

    private int uitgang() { return uitgang(am, attrs); }
    /** Waar het geluid heen gaat (attrs null = gewone media). */
    static int uitgang(AudioManager am, AudioAttributes attrs) {
        if (Build.VERSION.SDK_INT >= 33) try {
            AudioAttributes at = attrs != null ? attrs : new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            List<AudioDeviceInfo> l = am.getAudioDevicesForAttributes(at);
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
        @Override public void onAdjustVolume(int richting) {
            FijnVolume v = f.get();
            if (v != null) try {
                if (richting != 0) v.tel();
                v.stapje(richting, false, 'k');
                if (richting != 0) MainActivity.volumeStatus(v.niveau(), v.hoogste());
            } catch (Throwable ignored) { }
        }
        @Override public void onSetVolumeTo(int niveau) { FijnVolume v = f.get(); if (v != null) try { v.naar(niveau, true); } catch (Throwable ignored) { } }
    }

    /** Ziet veranderingen van het mediavolume buiten Tools om. */
    static final class Kijker extends ContentObserver {
        private final java.lang.ref.WeakReference<FijnVolume> f;
        Kijker(FijnVolume f, Handler h) { super(h); this.f = new java.lang.ref.WeakReference<>(f); }
        @Override public void onChange(boolean self) { FijnVolume v = f.get(); if (v != null) try { v.volg(); } catch (Throwable ignored) { } }
    }
}
