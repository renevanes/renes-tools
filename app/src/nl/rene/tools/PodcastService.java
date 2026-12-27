package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONObject;

/**
 * Speelt een podcast-aflevering af (stream van de maker): doorspelen met het scherm uit, bediening in de melding,
 * op het vergrendelscherm en met de koptelefoon (15 s terug / 30 s vooruit), snelheid, onthouden waar je was,
 * pauzeren bij een gesprek of als de koptelefoon eruit gaat, en een slaaptimer die zacht uitfadet.
 */
public class PodcastService extends Service implements AudioManager.OnAudioFocusChangeListener {

    static final String CHANNEL = "podcast";
    static final int NOTIF_ID = 4501;
    static final String PLAY = "play", PAUSE = "pause", RESUME = "resume", STOP = "stop", SEEK = "seek", SKIP = "skip", SPEED = "speed",
            SLEEP = "sleep", SLEEP_ADD = "sleepAdd", YIELD = "yield", HANDOFF = "handoff", TERUG = "terug", TOCH = "toch",
            HERHAAL = "herhaal", SLEEP_HERHAAL = "sleepHerhaal",
            LOS = "los"; // stoppen van buiten de app (melding weggeveegd, Stoppen in de melding, Android): de aflevering blijft klaarstaan
    // STOP vergeet ook de laatste aflevering ("last"): alleen voor ✕ en Stoppen in de app (PodcastBridge.podStop)
    /** Hoe ver de spoelknoppen springen (seconden) bij wat er nu speelt: PodcastEigen.spoel, bij elke aflevering opnieuw. */
    static volatile int spoelT = PodcastEigen.STD_TERUG, spoelV = PodcastEigen.STD_VOORUIT;
    /** Heeft de podcast die speelt een eigen snelheid? Dan bewaart een andere snelheid kiezen hem bij die podcast. */
    static volatile boolean speedEigen;
    static final long ACTIONS = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP
            | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_FAST_FORWARD;
    // Bewust zonder "vorige/volgende": dan zet Android 13+ in de mediaspeler (meldingen, snelle instellingen,
    // vergrendelscherm) onze eigen knoppen 15 s terug en 30 s vooruit op die plekken. De vorige/volgende-knop van
    // een koptelefoon of auto werkt nog steeds (zie onMediaButtonEvent en onSkipToNext/onSkipToPrevious).
    static final String BACK = "back", FWD = "fwd";

    // Toestand voor de interface
    static volatile String status = "stopped"; // connecting, playing, paused, ended, error, stopped
    static volatile String ep = null, pod = null; // JSON van de aflevering en de podcast
    static volatile String error = null;
    static volatile long pos = 0, dur = 0;        // ms
    static volatile float speed = 1f;
    static volatile long sleepAt = 0;             // 0 = geen slaaptimer
    static volatile boolean buffering;            // speelt, maar wacht op gegevens (de interface toont "Bufferen…")
    static volatile boolean sleepEnd = false;     // stoppen aan het einde van de aflevering
    /** Slaaptimer gezet terwijl er nog niets speelde: minuten (of -1 = na de aflevering), begint bij afspelen (0 = geen).
     *  Geldt hooguit WACHT_MS (daarna vergeten: een oude keuze mag niet onverwacht een volgende avond stoppen). */
    static volatile int sleepWacht = 0;
    /** Slaaptimer op tijd: is de aflevering af terwijl de timer loopt, dan begint hij opnieuw (geen volgende). Uit met de timer. */
    static volatile boolean sleepHerhaal;
    static String keyVan(String epJson) { try { return epJson == null ? "" : new JSONObject(epJson).optString("key"); } catch (Exception e) { return ""; } }
    static volatile long sleepWachtT = 0;
    static final long WACHT_MS = 2 * 3_600_000L;
    /** Het laatst overgeslagen stuk (reclame, intro of einde) als JSON, voor de melding met Terug; null = niets. */
    static volatile String overgeslagen;
    /** Iets om kort te melden in de interface ({wat: zacht|terug, t}): zacht begonnen, of terug in de vorige aflevering. */
    static volatile String melding;
    private static void meldKort(String wat) { try { melding = new JSONObject().put("wat", wat).put("t", System.currentTimeMillis()).toString(); } catch (Exception ignored) { } }
    /** Terug in het einde van de vorige aflevering (terugspoelen aan het begin): deze beurt niets overslaan. */
    private boolean nietsOverslaan, blijftBeluisterd;
    /** Start deze poging met een adres dat al bewaard was (PodcastUrl)? En is de ene snelle herkansing daarvoor al gebruikt? */
    private boolean adresBewaard, adresHerkanst;
    /** Een bewaard adres dat hangt: niet de volle laadtijd wachten voor het opnieuw opzoeken. */
    private static final long LAAD_BEWAARD_MS = 8_000;
    private long vorigeTerug;
    /** Hoe lang het starten duurde (alleen tijden in het logboek): begin, adres bekend, geladen. */
    private long startT, startAdres, startKlaar;
    private boolean startGemeld;
    private long sleepTotalMs = 0;  // hoe lang de slaaptimer nog liep toen hij gezet werd (bij een korte timer korter uitfaden)
    private float fadeMin = 1f;     // zo zacht als het uitfaden al was: alleen omlaag (SleepFade.omlaag)
    // Afgespeeld met de slaaptimer (PodcastSlaap): de laatste plek waar Rene zeker wakker was (begin van de beurt, timer
    // gezet of verlengd, doorgespoeld, op Afspelen gedrukt) en het begin van deze slaaptimer (0 = geen)
    private long wakker = 0, slaapSessie = 0;
    static volatile PodcastService inst;

    /** Sleutel van de aflevering die nu speelt (of laadt), anders "". */
    static String playingKey() {
        if (inst == null || !("playing".equals(status) || "connecting".equals(status))) return "";
        try { return ep == null ? "" : new JSONObject(ep).optString("key"); } catch (Exception e) { return ""; }
    }
    /** Stoppen gevraagd terwijl de service nog moest starten: dan niet alsnog gaan spelen. */
    static volatile boolean stopPending;

    private MediaPlayer player;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focusReq;
    private final Handler h = new Handler(Looper.getMainLooper());
    private NoisyReceiver noisy;
    private OntgrendelReceiver ontgrendeld;
    private android.net.wifi.WifiManager.WifiLock wifi;
    private boolean foreground, resumeOnFocus, prepared;
    /** Sinds wanneer (wandklok) er gepauzeerd is, 0 = speelt of niet gepauzeerd. */
    private long pauzeOp;
    private int lastStartId, retries;
    private long saveAt, shownAt;
    private Bitmap art;
    private String artFor, metaSig;
    // Stabiliteit (zie PodcastNa): sprongen samenvoegen, vastlopen herkennen en opnieuw verbinden
    private final PodcastNa.Seek sk = new PodcastNa.Seek();
    private final PodcastNa.Stall stall = new PodcastNa.Stall();
    private int beginSeq;
    private boolean local, endRetried;
    // Overslaan (PodcastOverslaan): alleen op de hoofdthread
    private java.util.List<PodcastOverslaan.Stuk> stukken = new java.util.ArrayList<>();
    private final java.util.Set<Long> toegestaan = new java.util.HashSet<>();
    private PodcastOverslaan.Keuze keuze = new PodcastOverslaan.Keuze();
    private java.util.List<String> woorden = new java.util.ArrayList<>();
    private String stukkenKey = "", hoofdstukJson;
    private long outroVan = -1;
    private boolean outroToe;
    private int stukSeq;
    /** Hoofdstukken ophalen: eigen draad, zodat een trage server het afspelen en opzoeken niet ophoudt. */
    static final java.util.concurrent.ExecutorService HOOFDSTUK = java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(App.veilig(r), "podcast-hoofdstuk"));
    private final Runnable prepWatch = this::prepTimeout, seekWatch = this::seekTimeout;
    /** Netwerk (adres opzoeken) en een speler loslaten: nooit op de hoofdthread (dat kan seconden blokkeren). */
    static final java.util.concurrent.ExecutorService NET = java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(App.veilig(r), "podcast-net"));
    /** Elke speler een eigen draad: blijft er één hangen in reset(), dan wachten de andere er niet op. */
    static final java.util.concurrent.ExecutorService RELEASER = java.util.concurrent.Executors.newCachedThreadPool(r -> new Thread(App.veilig(r), "podcast-release"));

    /** Wat er na deze aflevering gebeurt (instelling bij Podcasts → Instellingen; zie PodcastNa). */
    static String naMode(Context c) { return naMode(c, sleepAt > 0, sleepEnd); }

    static String naMode(Context c, boolean sleepTimer, boolean stopAfter) {
        android.content.SharedPreferences pr = Podcasts.prefs(c);
        return PodcastNa.effective(pr.getString("na", PodcastNa.STANDAARD), sleepTimer, stopAfter, pr.getBoolean("naSlaap", true));
    }

    /** Of de slaaptimer hem laat doorgaan (Doorgaan zolang de slaaptimer loopt): dan in elk geval een van dezelfde podcast. */
    static boolean doorTimer(Context c) { return doorTimer(c, sleepAt > 0, sleepEnd); }

    static boolean doorTimer(Context c, boolean sleepTimer, boolean stopAfter) {
        return sleepTimer && !stopAfter && Podcasts.prefs(c).getBoolean("naSlaap", true);
    }

    /** Opdracht vanuit de app. Afspelen start de service; de rest gaat naar de lopende service. */
    static void send(Context c, String action, String extra) {
        PodcastService s = inst;
        if (STOP.equals(action)) { zetWacht(0); sleepHerhaal = false; } // ✕: ook een slaaptimer die op afspelen wachtte
        try {
            if (PLAY.equals(action) || (RESUME.equals(action) && s == null)) {
                stopPending = false;
                Intent i = new Intent(c, PodcastService.class).setAction(action);
                if (extra != null) i.putExtra("x", extra);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            } else if (s != null) {
                s.h.post(() -> { s.pauzeInTools(action); s.handle(action, extra); });
            } else if (STOP.equals(action) || LOS.equals(action)) {
                stopPending = true; status = "stopped"; ep = null; pod = null;
                if (STOP.equals(action)) Podcasts.prefs(c).edit().remove("last").apply();
            } else if (SPEED.equals(action)) {
                try { speed = clampSpeed(Float.parseFloat(extra)); Podcasts.prefs(c).edit().putFloat("speed", speed).apply(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            error = "Afspelen starten lukt nu niet; probeer het opnieuw";
            status = "error";
        }
    }

    /** De slaaptimer die wacht tot er iets speelt (0 = geen, of verlopen). */
    static synchronized int wacht() {
        int w = sleepWacht;
        if (w != 0 && System.currentTimeMillis() - sleepWachtT > WACHT_MS) { sleepWacht = 0; if (inst == null) sleepHerhaal = false; return 0; }
        return w;
    }
    static synchronized void zetWacht(int m) { sleepWachtT = System.currentTimeMillis(); sleepWacht = m; }

    static float clampSpeed(float v) { return Math.max(0.5f, Math.min(3f, v)); }

    static String stateJson() {
        try {
            JSONObject o = new JSONObject().put("status", status).put("pos", pos).put("dur", dur).put("speed", speed)
                    .put("sleepAt", sleepAt).put("sleepEnd", sleepEnd).put("sleepWacht", wacht()).put("buffering", buffering && "playing".equals(status))
                    .put("belVraag", belVraag()).put("herhaal", PodcastHerhaal.bij(keyVan(ep))).put("herhaalKeuze", PodcastHerhaal.json()).put("sleepHerhaal", sleepHerhaal).put("speedEigen", speedEigen).put("spoelTerug", spoelT).put("spoelVooruit", spoelV);
            if (ep != null) o.put("ep", new JSONObject(ep));
            if (pod != null) o.put("pod", new JSONObject(pod));
            if (error != null) o.put("error", error);
            String sk = overgeslagen;
            if (sk != null) o.put("skip", new JSONObject(sk));
            String ml = melding;
            if (ml != null) o.put("meld", new JSONObject(ml));
            o.put("gelijk", new JSONObject().put("stand", gelijkStand).put("sterkte", gelijkSterkte));
            return o.toString();
        } catch (Exception e) { return "{\"status\":\"stopped\"}"; }
    }

    static final class OntgrendelReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) wakkerTeken(); }
    }

    static final class NoisyReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            PodcastService s = inst;
            if (s != null && AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) s.vanBuiten(PAUSE, PauzeBron.OOR, "vanzelf"); // geen teken van wakker zijn
        }
    }

    /** Vergrendelscherm, koptelefoon, auto: vooruit/volgende = 30 s verder, terug/vorige = 15 s terug. */
    static final class SessionCallback extends MediaSession.Callback {
        @Override public void onPlay() { PodcastService s = inst; if (s != null) s.handle(RESUME, null); }
        @Override public void onPause() { PodcastService s = inst; if (s != null) s.vanBuiten(PAUSE, PauzeBron.vanSessie(s, s.session), null); }
        @Override public void onStop() { PodcastService s = inst; if (s != null) s.vanBuiten(LOS, PauzeBron.vanSessie(s, s.session), null); }
        @Override public void onSeekTo(long p) { PodcastService s = inst; if (s != null) s.handle(SEEK, String.valueOf(p)); }
        @Override public void onFastForward() { PodcastService s = inst; if (s != null) s.handle(SKIP, String.valueOf(spoelV)); }
        @Override public void onSkipToNext() { onFastForward(); }
        @Override public void onRewind() { PodcastService s = inst; if (s != null) s.handle(SKIP, String.valueOf(-spoelT)); }
        @Override public void onSkipToPrevious() { onRewind(); }
        private static Runnable pendingTap; // alleen op de hoofdthread
        @Override public boolean onMediaButtonEvent(Intent i) {
            // Android stuurt vorige/volgende alleen door als die acties aan staan: hier zelf afhandelen
            android.view.KeyEvent k = i == null ? null : (android.view.KeyEvent) i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            PodcastService s = inst;
            // Koptelefoon met één knop: twee keer drukken = 30 s vooruit (zoals Android dat alleen met "volgende" doet)
            if (s != null && k != null && (k.getKeyCode() == android.view.KeyEvent.KEYCODE_HEADSETHOOK || k.getKeyCode() == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                if (k.getAction() == android.view.KeyEvent.ACTION_DOWN && k.getRepeatCount() == 0) {
                    if (pendingTap != null) { s.h.removeCallbacks(pendingTap); pendingTap = null; onFastForward(); }
                    else {
                        pendingTap = () -> {
                            pendingTap = null;
                            PodcastService t = inst;
                            if (t == null) return;
                            if ("playing".equals(status) || "connecting".equals(status)) t.vanBuiten(PAUSE, PauzeBron.KNOP, null); else t.handle(RESUME, null);
                        };
                        s.h.postDelayed(pendingTap, android.view.ViewConfiguration.getDoubleTapTimeout());
                    }
                }
                return true;
            }
            if (k != null && (k.getKeyCode() == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || k.getKeyCode() == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
                if (k.getAction() == android.view.KeyEvent.ACTION_DOWN && k.getRepeatCount() == 0) {
                    if (k.getKeyCode() == android.view.KeyEvent.KEYCODE_MEDIA_NEXT) onFastForward(); else onRewind();
                }
                return true;
            }
            return super.onMediaButtonEvent(i);
        }
        @Override public void onCustomAction(String action, android.os.Bundle extras) {
            PodcastService s = inst;
            if (s == null) return;
            if (BACK.equals(action)) onRewind();
            else if (FWD.equals(action)) onFastForward();
            else if (SLEEP_ADD.equals(action)) s.handle(SLEEP_ADD, "10");
            else if (STOP.equals(action)) s.handle(LOS, null);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        speed = clampSpeed(Podcasts.prefs(this).getFloat("speed", 1f));
        session = new MediaSession(this, "RenesPodcast");
        session.setCallback(new SessionCallback());
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        // Gevonden adressen van afleveringen bewaren over het herstarten heen (cache van de app: niet in backups)
        PodcastUrl.bewaarIn(new java.io.File(getCacheDir(), "podcast-adres.json"), NET);
        NET.execute(PodcastUrl::laad);
        fv = new FijnVolume(this, g -> setVolume(vol), () -> "playing".equals(status));
        bel = new DoorBellen(this, am, h, new BelDoel(this));
        fv.koppel(session);
        noisy = new NoisyReceiver();
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(noisy, f);
        // Telefoon ontgrendeld: een teken dat Rene wakker is (misschien gemist, PodcastWakker); alleen van het systeem
        ontgrendeld = new OntgrendelReceiver();
        IntentFilter fo = new IntentFilter(Intent.ACTION_USER_PRESENT);
        try { if (Build.VERSION.SDK_INT >= 33) registerReceiver(ontgrendeld, fo, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(ontgrendeld, fo); } catch (Exception ignored) { ontgrendeld = null; }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        String a = intent == null ? null : intent.getAction();
        String x = intent == null ? null : intent.getStringExtra("x");
        boolean start = PLAY.equals(a) || RESUME.equals(a);
        if (start) startFg(); // na startForegroundService verplicht (alleen afspelen gaat zo)
        if (start && stopPending) { stopPending = false; stopAll(); return START_NOT_STICKY; }
        if (a == null) { if (player == null) stopAll(); return START_NOT_STICKY; }
        pauzeInTools(a);
        handle(a, x);
        // Een knop uit een oude melding terwijl er niets speelt: niet als lege voorgrondservice blijven hangen
        if (!start && player == null && !foreground && !"paused".equals(status)) stopSelfResult(startId);
        return START_NOT_STICKY;
    }

    void handle(String a, String x) {
        if (inst != this) return; // intussen afgesloten
        switch (a) {
            case PLAY: {
                try {
                    JSONObject o = new JSONObject(x), e = o.getJSONObject("ep");
                    if (!Podcasts.httpUrl(e.optString("url"))) throw new Exception("Geen geldig adres");
                    // Eerst bij "recent gestart" (dezelfde draad schrijft daarna pas de plek van de vorige): ⏮ en ⏭ lezen die lijst
                    Podcasts.touchRecent(this, e, o.optJSONObject("pod") == null ? new JSONObject() : o.getJSONObject("pod"));
                    boolean ander = !e.optString("key").equals(optEp("key"));
                    // Herhalen hoort bij een aflevering (of de afleveringen van de lus): iets anders gekozen = uit
                    // (ook een keuze voor een klaargezette aflevering die nooit speelde: zelf iets anders gekozen)
                    if (ander && !PodcastHerhaal.bij(e.optString("key")) && (!o.optBoolean("doorVanzelf") || PodcastHerhaal.bij(optEp("key")))) PodcastHerhaal.uit();
                    // Avondmodus: zelf een aflevering gekozen = de herhaalkeuze van de avond (als er niets anders voor staat)
                    if (ander && !o.optBoolean("doorVanzelf")) Avondmodus.herhaalBijStart(this, e, o.optJSONObject("pod"));
                    String wisVorige = saveNow(ander, true); // de vorige aflevering (iets anders gekozen: de drempel telt, de download mag weg)
                    afKey = null;
                    // Volume per podcast: speelde er een andere podcast, dan eerst zijn volume onthouden (PodcastVolume)
                    String oudPod = podIdNu(), nieuwPod = PodcastOverslaan.podId(o.optJSONObject("pod") == null ? new JSONObject() : o.getJSONObject("pod"));
                    boolean speelde = "playing".equals(status) || "connecting".equals(status);
                    if (speelde && !oudPod.equals(nieuwPod)) PodcastVolume.bewaar(this, oudPod);
                    ep = e.toString(); pod = o.optJSONObject("pod") == null ? "{}" : o.getJSONObject("pod").toString();
                    if (wisVorige != null) Podcasts.wisDownload(this, wisVorige); // pas nu: de vorige speelt niet meer
                    // Vanaf de bewaarde plek (die is actueler dan wat het scherm nog weet), tenzij al beluisterd of "vanaf het begin"
                    JSONObject saved = Podcasts.progressOf(this, e.optString("key"));
                    // "plek": vooraf met de schuif gekozen (klaargezette aflevering); gewoon overslaan en geen melding, anders dan "at"
                    long start = o.has("at") ? Math.max(0, o.optLong("at")) : o.has("plek") ? Math.max(0, o.optLong("plek")) : o.optBoolean("fromStart") ? 0 : Podcasts.startVan(saved); // beluisterd door de drempel: waar hij was
                    if (!o.has("at") && !o.has("plek") && !o.optBoolean("fromStart")) start = naPauze(start, ander ? (saved == null ? 0 : System.currentTimeMillis() - saved.optLong("t")) : pauzeSinds());
                    nietsOverslaan = o.has("at");
                    adresHerkanst = false;
                    // Terug naar een aflevering die al beluisterd is: hij blijft beluisterd, ook als Rene hem niet opnieuw uitluistert
                    blijftBeluisterd = (o.has("at") || o.optBoolean("nav")) && saved != null && saved.optBoolean("done");
                    if (!o.optBoolean("nav")) Podcasts.prefs(this).edit().remove("terugRij").apply(); // zelf gekozen of vanzelf verder: ⏮ begint opnieuw
                    if (nietsOverslaan) meldKort("terug");
                    boolean zacht = PodcastZacht.alVooraf(Podcasts.prefs(this).getLong("zachtVooraf", 0), System.currentTimeMillis()); // al zacht bij klaarzetten
                    if (!o.optBoolean("doorVanzelf") && zachtBeginnen()) { zacht = true; if (!nietsOverslaan) meldKort("zacht"); } // vanzelf de volgende: dezelfde beurt (ook bij pauze 0)
                    // Het eigen volume van deze podcast, binnen de grens van de avond; na zacht beginnen alleen zachter
                    if (!nietsOverslaan && !PodcastVolume.zelfde(this, nieuwPod) && PodcastVolume.zet(this, nieuwPod, zacht)) meldKort("podvol");
                    wakker = start;
                    if (!o.optBoolean("doorVanzelf")) PodcastWakker.teken(this); // zelf gekozen (ook ⏮/⏭): wakker
                    retries = 0; stall.reconnects = 0; endRetried = false; // een nieuwe aflevering: opnieuw alle kansen
                    stukkenKey = ""; // een nieuwe beurt: opnieuw overslaan (ook als het dezelfde aflevering is)
                    final String qk = e.optString("key");
                    final Context app = getApplicationContext();
                    Podcasts.IO.execute(() -> Podcasts.queueRemove(app, qk)); // speelt nu: niet meer in Hierna
                    Podcasts.prefs(this).edit().putString("last", x).apply();
                    begin(start);
                } catch (Exception e) { error = "Deze aflevering kan niet worden afgespeeld"; status = "error"; releaseAutoWake(); releaseWifi(); abandonFocus(); update(); detach(); }
                break;
            }
            case RESUME:
                if (TOCH.equals(x) && bel != null) bel.toch(); // er wordt gebeld en Rene wil het toch
                stall.reconnects = 0; // Rene kiest zelf weer Afspelen (bijv. na "blijft haperen"): opnieuw proberen mag
                if (zachtBeginnen()) meldKort("zacht");
                if (player != null && prepared) { if (!"playing".equals(status)) { naPauzeTerug(); play(); } }
                else if (ep != null) begin(naPauze(pos, pauzeSinds()));
                else {
                    // Na herstarten van de app: de laatste aflevering
                    String last = Podcasts.prefs(this).getString("last", null);
                    if (last == null) { stopAll(); break; }
                    try {
                        JSONObject o = new JSONObject(last), e = o.getJSONObject("ep");
                        JSONObject p = Podcasts.progressOf(this, e.optString("key"));
                        ep = e.toString(); pod = o.optJSONObject("pod") == null ? "{}" : o.getJSONObject("pod").toString();
                        begin(naPauze(Podcasts.startVan(p), p == null ? 0 : System.currentTimeMillis() - p.optLong("t")));
                    } catch (Exception e) { stopAll(); }
                }
                teken(curPos()); // zelf op Afspelen gedrukt: hier was Rene wakker
                break;
            case PAUSE: {
                boolean zelf = !"vanzelf".equals(x);
                pause(false);
                if (zelf) { PodcastWakker.teken(this); langKlaar(); saveNow(true, false); } // zelf gepauzeerd: wakker, de lange beurt is afgelopen, en de drempel telt (de download blijft: hervatten kan)
                break;
            }
            case HERHAAL: update(); break; // de keuze staat al in PodcastHerhaal (de brug zet hem meteen)
            case SLEEP_HERHAAL: sleepHerhaal = "1".equals(x) && !sleepEnd; update(); break;
            case HANDOFF: // de Chromecast neemt het over: plek bewaren, dan helemaal los (de Chromecast bewaart verder)
                if ("playing".equals(status) || "connecting".equals(status)) pause(false); else saveNow(); // de Chromecast speelt hem verder: niet als beluisterd
                langKlaar();
                ep = null; pod = null; status = "stopped";
                // valt door naar YIELD: melding weg en stoppen
            case YIELD: // de radio neemt het over: pauzeren (plek bewaard) en de melding weg
                if ("playing".equals(status) || "connecting".equals(status)) pause(false);
                if (ep != null) { String w = saveNow(true, true); if (w != null) Podcasts.wisDownload(this, w); } // iets anders gekozen (ook na HANDOFF: ep is dan al leeg): de drempel telt
                h.removeCallbacks(idleRun); h.removeCallbacks(sleepTick);
                sleepAt = 0; sleepEnd = false; slaapSessie = 0; sleepHerhaal = false; PodcastHerhaal.uit();
                abandonFocus();
                stopForeground(STOP_FOREGROUND_REMOVE); foreground = false;
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
                stopSelfResult(lastStartId);
                break;
            case STOP:
            case LOS: {
                langKlaar();
                if ("playing".equals(status)) PodcastVolume.bewaar(this, podIdNu());
                String wisNa = saveNow(true, true);
                ep = null; pod = null; // in Verder luisteren staat hij nog
                // LOS: "last" blijft, dus de app toont hem gepauzeerd en Afspelen gaat verder (PodcastBridge.podState)
                if (STOP.equals(a)) Podcasts.prefs(this).edit().remove("last").apply();
                PodcastHerhaal.uit(); sleepHerhaal = false;
                stopAll();
                if (wisNa != null) Podcasts.wisDownload(this, wisNa); // pas nu hij niet meer speelt
                break;
            }
            case SEEK: try { long to = Long.parseLong(x); staToe(to); seekTo(to); teken(wakkerOp(to)); } catch (Exception ignored) { } break;
            case SKIP: try { int sec = Integer.parseInt(x);
                if (sec < 0) {
                    // Terugspoelen aan het begin: door naar het einde van wat hiervoor speelde (PodcastTerug)
                    long t = SystemClock.elapsedRealtime(), sinds = vorigeTerug == 0 ? -1 : t - vorigeTerug;
                    vorigeTerug = t;
                    if (ep != null && PodcastTerug.overBegin(curPos(), sinds) && Player.naarEindeVorige(this, optEp("key"), -sec * 1000L)) break;
                }
                long to = curPos() + sec * 1000L; if (sec < 0) staToe(to); seekTo(to); teken(wakkerOp(to)); } catch (Exception ignored) { } break;
            case TERUG: // na "Reclame overgeslagen": terug naar het begin van dat stuk, en dat stuk deze keer niet overslaan
                try {
                    int i = x.lastIndexOf('|');
                    long van = Long.parseLong(x.substring(i + 1));
                    if (i <= 0 || !x.substring(0, i).equals(stukkenKey)) break; // intussen een andere aflevering
                    toegestaan.add(van); staToe(van); overgeslagen = null; seekTo(van); teken(wakkerOp(van));
                } catch (Exception ignored) { }
                break;
            case SPEED:
                try {
                    speed = clampSpeed(Float.parseFloat(x));
                    if (!speedEigen) Podcasts.prefs(this).edit().putFloat("speed", speed).apply();
                    else { final JSONObject p0 = optPodJson(); final float sp = speed; final Context app = getApplicationContext(); new Thread(App.veilig(() -> PodcastEigen.zetSnelheid(app, p0, sp)), "podcast-snelheid").start(); }
                    if ("playing".equals(status)) applySpeed();
                    update();
                } catch (Exception ignored) { }
                break;
            case SLEEP: {
                // minuten > 0: na zoveel minuten; -1: aan het einde van de aflevering; 0: uit
                int m = 0;
                try { m = Integer.parseInt(x); } catch (Exception ignored) { }
                h.removeCallbacks(sleepTick);
                zetWacht(0); // de speler loopt al: de timer begint nu
                boolean wasAan = sleepAt > 0 || sleepEnd;
                if (m == 0) slaapSessie = 0; // uitgezet: wakker (wat al afliep blijft open staan in de lijst)
                else { if (!wasAan || slaapSessie == 0) slaapSessie = System.currentTimeMillis(); teken(curPos()); }
                sleepEnd = m == -1;
                sleepAt = m > 0 ? System.currentTimeMillis() + m * 60_000L : 0;
                if (m <= 0) sleepHerhaal = false; // uit, of tot het einde van de aflevering: dan valt er niets te herhalen
                sleepTotalMs = m * 60_000L; fadeMin = 1f;
                setVolume(1f);
                if (sleepAt > 0) h.post(sleepTick);
                update();
                break;
            }
            case SLEEP_ADD: {
                int m = 0;
                try { m = Integer.parseInt(x); } catch (Exception ignored) { }
                if (m <= 0) break;
                long base = sleepAt > System.currentTimeMillis() ? sleepAt : System.currentTimeMillis();
                if (slaapSessie == 0) slaapSessie = System.currentTimeMillis();
                teken(curPos()); // verlengd: nog wakker
                sleepAt = base + m * 60_000L; sleepEnd = false;
                sleepTotalMs = sleepAt - System.currentTimeMillis(); fadeMin = 1f;
                setVolume(1f);
                h.removeCallbacks(sleepTick); h.post(sleepTick);
                update();
                break;
            }
            default: break;
        }
    }

    // ---------- afspelen ----------

    private void begin(long startMs) {
        h.removeCallbacks(idleRun);
        // Vanaf nu is dit wat er speelt: de radio stopt; een slaaptimer daarvan loopt hier door
        long other = Player.takeOver(this, Player.PODCAST);
        if (other > 0 && sleepAt == 0 && !sleepEnd) { if (slaapSessie == 0) slaapSessie = System.currentTimeMillis(); sleepAt = other; sleepTotalMs = other - System.currentTimeMillis(); fadeMin = 1f; h.removeCallbacks(sleepTick); h.post(sleepTick); }
        // Een slaaptimer die Rene zette toen er nog niets speelde (hooguit WACHT_MS geleden): begint nu. De radio wist hem
        // als die begint, dus een timer van de radio hierboven is ouder: de wachtende gaat voor
        int w = wacht();
        if (w != 0) {
            zetWacht(0);
            slaapSessie = System.currentTimeMillis(); teken(startMs);
            sleepEnd = w == -1;
            sleepAt = w > 0 ? System.currentTimeMillis() + w * 60_000L : 0;
            if (w < 0) sleepHerhaal = false;
            sleepTotalMs = w > 0 ? w * 60_000L : 0; fadeMin = 1f;
            h.removeCallbacks(sleepTick);
            if (sleepAt > 0) h.post(sleepTick);
        }
        release();
        prepared = false;
        error = null;
        JSONObject e;
        try { e = new JSONObject(ep); } catch (Exception x) { stopAll(); return; }
        pos = startMs;
        dur = e.optLong("dur") * 1000L;
        laadStukken(e);
        if (!foreground) startFg(); // eerst voorgrond: Android 15+ geeft anders geen audiofocus vanaf de achtergrond
        if (!focusOk()) { error = "Geluid is nu in gebruik (bijvoorbeeld door een gesprek)"; status = "error"; if (pauzeOp > 0) pauzeOp = System.currentTimeMillis(); releaseAutoWake(); releaseWifi(); update(); detach(); return; }
        status = "connecting";
        session.setActive(true);
        update();
        loadArt(e.optString("image").isEmpty() ? optPod("image") : e.optString("image"));
        holdAutoWake(); // laden en opzoeken met het scherm uit: de telefoon wakker houden tot hij speelt
        stall.reset(SystemClock.elapsedRealtime());
        final int seq = ++beginSeq;
        startT = SystemClock.elapsedRealtime(); startAdres = startKlaar = 0; startGemeld = false;
        final String url = e.optString("url"), file = PodcastDownloads.localPath(this, e.optString("key")); // gedownload: offline afspelen
        local = file != null;
        if (file != null) { startPlayer(file); return; }
        String quick = PodcastUrl.cached(url);
        adresBewaard = file == null && quick != null && !quick.equals(url);
        if (quick != null) { startPlayer(quick); return; }
        // Het echte adres eerst opzoeken (doorverwijzingen van tellers; hooguit een paar seconden), dan rechtstreeks:
        // sneller springen en herverbinden
        NET.execute(() -> {
            if (seq != beginSeq) return; // intussen iets anders gekozen
            String u;
            try { u = PodcastUrl.resolve(url); } catch (Throwable t) { u = url; }
            final String src = u;
            h.post(() -> { if (seq == beginSeq && inst == this && "connecting".equals(status) && player == null) startPlayer(src); });
        });
    }

    private void startPlayer(String src) {
        startAdres = SystemClock.elapsedRealtime();
        try {
            MediaPlayer p = new MediaPlayer();
            player = p;
            prepared = false;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(DoorBellen.GEBRUIK).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            p.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            gelijkToepassen(); // Volume gelijk houden: aan de audiosessie van deze speler, vóór het laden
            java.util.Map<String, String> hdr = new java.util.HashMap<>();
            hdr.put("User-Agent", Radio.UA);
            if (src.startsWith("/")) p.setDataSource(src);
            else p.setDataSource(this, android.net.Uri.parse(src), hdr);
            p.setOnPreparedListener(mp -> {
                if (mp != player) return;
                h.removeCallbacks(prepWatch);
                prepared = true;
                startKlaar = SystemClock.elapsedRealtime();
                long d = mp.getDuration();
                if (d > 0) dur = d;
                herreken();
                long at = pos; // ook als er tijdens het laden geschoven is
                if (nietsOverslaan && dur > 0 && at >= dur - 5000) { at = Math.max(0, dur - 20_000); pos = at; } // de aflevering is korter dan gedacht: toch het einde
                // Begint hij in een stuk dat overgeslagen wordt (intro, reclame): meteen erna
                PodcastOverslaan.Stuk st = PodcastOverslaan.nu(stukken, at, toegestaan);
                if (st != null) {
                    meld(st);
                    if (dur > 0 && st.tot >= dur - 5000) { onEnded(); return; } // een stuk tot het eind: de aflevering is af
                    at = st.tot; pos = at;
                }
                if ((st != null || at > 5000) && (dur <= 0 || at < dur - 5000) && sk.ask(at)) doSeek(mp, at);
                play();
            });
            p.setOnCompletionListener(mp -> {
                if (mp != player) return;
                long at = pos;
                // Verbinding afgebroken (Android meldt dat soms als "afgelopen"): één keer per aflevering opnieuw op die
                // plek. Niet bij een bestand op de telefoon, en niet als het herverbinden op is: dan gewoon de volgende.
                if (!local && !endRetried && stall.reconnects < PodcastNa.MAX_RECONNECT && PodcastNa.prematureEnd(at, dur)) { endRetried = true; reconnect(at, "afgebroken"); return; }
                onEnded();
            });
            p.setOnSeekCompleteListener(mp -> {
                if (mp != player) return;
                h.removeCallbacks(seekWatch);
                stall.reset(SystemClock.elapsedRealtime());
                long n = sk.done(); // nog een keer gedrukt intussen: alleen de laatste plek
                if (n >= 0) doSeek(mp, n); else update();
            });
            p.setOnInfoListener((mp, what, extra) -> {
                if (mp != player) return false;
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START && !buffering) { buffering = true; update(); }
                else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END && buffering) { buffering = false; update(); }
                return false;
            });
            p.setOnErrorListener((mp, what, extra) -> {
                if (mp == player && !local && PodcastUrl.cached(optEp("url")) != null) PodcastUrl.forget(optEp("url")); // opgezocht adres verlopen?
                if (mp != player) return true;
                onError("Aflevering niet te bereiken (" + what + "/" + extra + ")");
                return true;
            });
            p.prepareAsync();
            h.removeCallbacks(prepWatch); h.postDelayed(prepWatch, adresBewaard && !adresHerkanst ? LAAD_BEWAARD_MS : PodcastNa.PREPARE_MS);
        } catch (Exception x) {
            onError("Afspelen lukt niet: " + (x.getMessage() == null ? x.getClass().getSimpleName() : x.getMessage()));
        }
    }

    /** Laden duurt te lang (de verbinding hangt): als een fout behandelen (dat probeert het nog twee keer). */
    private void prepTimeout() { if (player != null && !prepared && "connecting".equals(status)) onError(Taal.T("De aflevering laadt niet")); }

    /**
     * Een sprong blijft hangen: opnieuw verbinden op de plek waar je heen wilde. Is hij er stilletjes toch al (sommige
     * toestellen melden een sprong naar bijna dezelfde plek niet), dan alleen verder.
     */
    private void seekTimeout() {
        MediaPlayer p = player;
        if (p == null || !sk.busy()) return;
        long want = sk.where();
        long now = -1;
        try { now = p.getCurrentPosition(); } catch (Throwable ignored) { }
        if (now >= 0 && Math.abs(now - sk.target) < 3000) { long n = sk.done(); if (n >= 0) doSeek(p, n); else update(); return; }
        reconnect(want, "sprong");
    }

    /**
     * Opnieuw verbinden op een plek (vastgelopen, sprong blijft hangen, verbinding afgebroken). Hooguit een paar keer
     * achter elkaar; daarna een melding, en Afspelen gaat verder waar hij was.
     */
    private void reconnect(long at, String why) {
        App.log(this, "PODCAST", "speler: opnieuw verbinden (" + why + ")");
        if (stall.reconnects >= PodcastNa.MAX_RECONNECT) { retries = 2; pos = at; onError(Taal.T("De verbinding met de aflevering blijft haperen")); return; }
        stall.reconnects++;
        PodcastUrl.forget(optEp("url"));
        pos = at;
        if ("paused".equals(status)) { release(); prepared = false; saveNow(); update(); return; } // Afspelen laadt hem opnieuw, op deze plek
        begin(at);
    }

    private void play() {
        MediaPlayer p = player;
        if (p == null || !prepared) return;
        if (!foreground) startFg(); // eerst voorgrond (zie begin)
        if (!focusOk()) { error = "Geluid is nu in gebruik"; pause(resumeOnFocus); return; } // wachtte hij al op het geluid, dan blijft hij dat doen
        afKey = null; // speelt weer: de plek telt weer gewoon (en bij het einde of de volgende pauze opnieuw de drempel)
        pauzeOp = 0;
        h.removeCallbacks(idleRun);
        setVolume(targetVolume()); // vóór het starten: tijdens het uitfaden geen klap op vol volume
        try { p.start(); applySpeed(); } catch (Exception e) { onError("Afspelen lukt niet"); return; }
        releaseAutoWake(); // de speler houdt de telefoon nu zelf wakker
        resumeOnFocus = false;
        error = null;
        status = "playing";
        PodcastWakker.speelt(this); // vóór speelde: na een lange pauze een nieuwe beurt (misschien gemist)
        PodcastZacht.speelde(this);
        if (!startGemeld && startT > 0 && startKlaar >= startAdres && startAdres >= startT) {
            // Alleen tijden en vaste woorden: zo is te zien waar het starten op wacht
            startGemeld = true;
            App.log(this, "PODCAST", "start: " + (local ? "bestand" : "stream") + ", adres " + (startAdres - startT) + " ms, laden " + (startKlaar - startAdres) + " ms, samen " + (SystemClock.elapsedRealtime() - startT) + " ms");
        }
        retries = 0;
        holdWifi();
        stall.reset(SystemClock.elapsedRealtime());
        h.removeCallbacks(tickRun); h.post(tickRun);
        if (sleepAt > 0) { h.removeCallbacks(sleepTick); h.post(sleepTick); }
        update();
    }

    private void applySpeed() {
        MediaPlayer p = player;
        if (p == null || Build.VERSION.SDK_INT < 23) return;
        try { p.setPlaybackParams(p.getPlaybackParams().setSpeed(speed)); } catch (Exception ignored) { }
    }

    /** Wat de volumeknoppen deden sinds de vorige keer (FijnVolume.verslag) in het logboek. */
    static void volumeVerslag(Context c) {
        String[] r = FijnVolume.verslag();
        if (r != null) for (String x : r) App.log(c, "VOLUME", x);
    }

    /** v = slaaptimer en einde (targetVolume); daarbovenop het fijne volume van de knoppen (FijnVolume). */
    private void setVolume(float v) {
        vol = v;
        float g = eigenVolume();
        // Met Volume gelijk houden: het eigen volume ná de gelijkmaker (anders trekt die het weer gelijk), de speler zelf op vol
        android.media.audiofx.AudioEffect fx = gelijkFx;
        PodcastGelijk.Waarden w = gelijkW;
        if (fx != null && w != null && Build.VERSION.SDK_INT >= 28) {
            float db = PodcastGelijk.naDb(g);
            boolean ok = true;
            if (db != gelijkNaDb) try { PodcastGelijkEffect.zetNa(fx, w, db); gelijkNaDb = db; } catch (Throwable t) {
                ok = false;
                // Lukt het niet (meer): het eigen volume weer in de speler en het effect weg (anders twee keer zachter)
                MediaPlayer p = player; if (p != null) try { p.setVolume(g, g); } catch (Exception ignored) { }
                gelijkWeg(); gelijkStand = "fout";
                if (!gelijkFoutGemeld) { gelijkFoutGemeld = true; App.log(this, "PODCAST", "volume gelijk: eigen volume lukt niet: " + t.getClass().getSimpleName()); }
            }
            if (ok) g = PodcastGelijk.naSpeler(g);
        }
        MediaPlayer p = player; if (p != null) try { p.setVolume(g, g); } catch (Exception ignored) { }
    }
    /** Slaaptimer en einde × fijn volume × zachter bij bellen. */
    private float eigenVolume() { return vol * (fv == null ? 1f : fv.gain()) * (bel == null ? 1f : bel.factor()); }
    /** Het eigen volume dat nu na de gelijkmaker staat (dB), NaN = (nog) niet gezet. */
    private float gelijkNaDb = Float.NaN;
    private float vol = 1f;
    private FijnVolume fv;

    /** Doorspelen bij bellen en naast andere apps (de keuzes staan in DoorBellen.Keuze). */
    private DoorBellen bel;

    static final class BelDoel implements DoorBellen.Doel {
        private final PodcastService s;
        BelDoel(PodcastService s) { this.s = s; }
        @Override public boolean speelt() { return "playing".equals(status) || "connecting".equals(status); }
        @Override public boolean wacht() { return s.resumeOnFocus && "paused".equals(status); }
        @Override public void pauzeer() { if (speelt()) s.pause(true); }
        @Override public void verder() { if (wacht()) App.log(s, "PODCAST", "vanzelf verder"); s.naFocus(); }
        @Override public boolean hervat() {
            if (!wacht()) return true; // al verder (of zelf gepauzeerd): niets te doen
            if (!s.requestFocus()) return false; // het geluid is nog niet vrij: straks opnieuw
            App.log(s, "PODCAST", "vanzelf verder na het bellen");
            s.naFocus();
            return true;
        }
        @Override public void geenBel(boolean permanent) {
            if (speelt()) { App.log(s, "PODCAST", PauzeBron.geluid(permanent, false)); s.pause(!permanent); if (permanent) s.langKlaar(); }
            else if (permanent && wacht()) s.pause(false); // het geluid bleef bezet: gewoon gepauzeerd
        }
        @Override public boolean vraag() { return s.requestFocus(); }
        @Override public void volume() { s.setVolume(s.vol); }
        @Override public boolean houdSpelend(boolean log) {
            MediaPlayer p = s.player;
            if (p == null || !s.prepared || !"playing".equals(status) || s.buffering || s.sk.busy()) return false;
            try {
                if (p.isPlaying() || s.dur <= 0 || p.getCurrentPosition() > s.dur - 3000) return false; // aan het einde: gewoon afgelopen
                p.start(); s.applySpeed();
                if (log) App.log(s, "PODCAST", "speler stilgezet tijdens bellen: weer gestart");
                return true;
            } catch (Exception e) { return false; }
        }
        @Override public void knoppen() { if (s.fv != null) s.fv.kijk(); }
    }

    /** Een pauze van buiten Tools (PauzeBron), of stoppen: als er gebeld wordt telt die niet als doorspelen aan staat. */
    private void vanBuiten(String a, String bron, String x) {
        boolean speelt = "playing".equals(status) || "connecting".equals(status);
        boolean bellen = bel != null && bel.inOproep();
        // Stoppen zonder oproep: alleen de telefoon zelf doet dat misschien voor een oproep die nog niet te zien is
        boolean gewoon = bel == null || PauzeBron.zelf(bron) || LOS.equals(a) && !bellen && !PauzeBron.telefoon(bron);
        int b = gewoon ? DoorBellen.NEE : bel.buiten(PauzeBron.OOR.equals(bron));
        if (speelt || bellen) App.log(this, "PODCAST", PauzeBron.regel(bron, LOS.equals(a), bellen, b));
        if (b == DoorBellen.SPEEL_DOOR) return;
        if (b == DoorBellen.PAUZE) { // komt er een oproep, dan gaat hij vanzelf verder
            pause(true);
            if (!"vanzelf".equals(x) && bel.kijkt()) { PodcastWakker.teken(this); langKlaar(); saveNow(true, false); } // zoals bij zelf pauzeren
            return;
        }
        handle(a, x);
    }

    /** Pauze in Tools, de melding of de widget: tijdens bellen in het logboek, om hem van een pauze van buiten te onderscheiden. */
    private void pauzeInTools(String a) {
        if (PAUSE.equals(a) && "playing".equals(status) && bel != null && bel.inOproep()) App.log(this, "PODCAST", PauzeBron.regel(PauzeBron.TOOLS, false, true, DoorBellen.NEE));
    }

    /** Een keuze veranderde (DoorBellen.zet): meteen toepassen. */
    void belGewijzigd() { if (bel != null) bel.gewijzigd(); }

    /** Wanneer afspelen niet mocht omdat er gebeld wordt (0 = niet); de interface vraagt dan of het toch moet. */
    private static long belVraag() { PodcastService s = inst; DoorBellen b = s == null ? null : s.bel; return b == null ? 0 : b.geweigerd; }

    /** Mag het afspelen beginnen of doorgaan: het geluid vragen, behalve als het tijdens een oproep doorspeelt. */
    private boolean focusOk() { return bel == null ? requestFocus() : bel.start(); }

    private void belLos() { if (bel != null) bel.los(); }

    /** byFocus = door een gesprek of ander geluid (dan straks vanzelf verder). */
    private void pause(boolean byFocus) {
        MediaPlayer p = player;
        if ("playing".equals(status)) { PodcastZacht.speelde(this); PodcastVolume.bewaar(this, podIdNu()); } // vanaf hier telt de pauze (zacht beginnen); het volume van deze podcast
        volumeVerslag(this); // alleen aantallen en vaste letters: komen de knoppen aan en wat deed elke druk
        if (p != null && prepared && "playing".equals(status)) { try { p.pause(); } catch (Exception ignored) { } }
        if (p == null && !"connecting".equals(status) && ep == null) { stopAll(); return; }
        pos = curPos();
        if (pauzeOp == 0) pauzeOp = System.currentTimeMillis();
        resumeOnFocus = byFocus;
        if ("connecting".equals(status) && !prepared) { release(); prepared = false; }
        status = "paused";
        buffering = false;
        saveNow();
        releaseWifi();
        releaseAutoWake();
        h.removeCallbacks(tickRun);
        update();
        if (!byFocus) {
            belLos(); // gepauzeerd (door Rene, de slaaptimer of een andere app): niets meer te volgen
            abandonFocus();
            // Nog een tijdje op de voorgrond blijven: dan blijven de knoppen op het vergrendelscherm werken
            h.removeCallbacks(idleRun); h.postDelayed(idleRun, PAUSE_KEEP_MS);
        }
    }

    /** Lang genoeg gepauzeerd: de voorgrond loslaten en stoppen (verder luisteren kan in de app). */
    private static final long PAUSE_KEEP_MS = 15 * 60_000L;
    private final Runnable idleRun = this::idle;

    private void idle() {
        if (!"paused".equals(status) || resumeOnFocus) return;
        String k = afKey;
        if (k != null && k.equals(optEp("key"))) Podcasts.wisDownload(this, k); // lang gepauzeerd en beluisterd door de drempel: nu mag de download weg
        detach();
        stopSelfResult(lastStartId);
    }

    private void seekTo(long ms) {
        afKey = null; // zelf naar een plek: die plek geldt
        long d = dur > 0 ? dur : Long.MAX_VALUE;
        ms = Math.max(0, Math.min(ms, d - 1000));
        pos = ms;
        MediaPlayer p = player;
        if (p != null && prepared) {
            // Loopt er nog een sprong (een paar keer snel terug): alleen de laatste plek onthouden, die volgt daarna
            if (sk.ask(ms)) doSeek(p, ms);
        }
        else if (ep != null && !"connecting".equals(status)) { saveNow(); }
        update();
    }

    /** Echt springen (sk.target is al ms). */
    private void doSeek(MediaPlayer p, long ms) {
        try { p.seekTo((int) ms); } catch (Exception e) { sk.clear(); return; }
        h.removeCallbacks(seekWatch); h.postDelayed(seekWatch, PodcastNa.SEEK_MS);
    }

    /** Na een pauze een paar seconden terug, als dat zo ingesteld is (PodcastEigen.naPauze). */
    private long naPauze(long p, long sindsMs) { return sindsMs <= 0 ? p : PodcastEigen.naPauze(p, sindsMs, PodcastOverslaan.lees(this)); }
    private long pauzeSinds() { return pauzeOp > 0 ? System.currentTimeMillis() - pauzeOp : 0; }
    private void naPauzeTerug() { long p = curPos(), naar = naPauze(p, pauzeSinds()); if (naar < p) { seekTo(naar); pauzeOp = System.currentTimeMillis(); } } // één keer terug, ook als Android het geluid nog weigert

    /** De plek: tijdens een sprong de plek waar hij heen gaat (zo telt nog eens 15 s terug vanaf daar). */
    private long curPos() {
        if (sk.busy()) return sk.where();
        MediaPlayer p = player;
        if (p != null && prepared) { try { return p.getCurrentPosition(); } catch (Exception ignored) { } }
        return pos;
    }

    // ---------- overslaan ----------

    /** Bij het begin van een aflevering: instellingen van deze podcast en (op de achtergrond) de hoofdstukken. */
    private void laadStukken(JSONObject e) {
        String key = e.optString("key");
        if (key.equals(stukkenKey)) { herreken(); return; } // opnieuw verbinden: dezelfde aflevering, zelfde keuzes
        stukkenKey = key;
        toegestaan.clear(); outroToe = false; hoofdstukJson = null; // overgeslagen blijft: de melding over het einde van de vorige
        laadKeuze(e);
    }

    private void laadKeuze(JSONObject e) {
        JSONObject p;
        try { p = new JSONObject(pod == null ? "{}" : pod); } catch (Exception x) { p = new JSONObject(); }
        JSONObject cfg = PodcastOverslaan.lees(this);
        String id = PodcastOverslaan.podId(p);
        keuze = PodcastOverslaan.keuze(cfg, id);
        afDrempel = PodcastAf.drempel(cfg, id);
        gelijkW = PodcastGelijk.voor(cfg, id);
        int[] sp = PodcastEigen.spoel(cfg, id);
        spoelT = sp[0]; spoelV = sp[1];
        float eigen = PodcastEigen.snelheid(cfg, id);
        speedEigen = !Float.isNaN(eigen);
        float sn = speedEigen ? eigen : clampSpeed(Podcasts.prefs(this).getFloat("speed", 1f));
        if (sn != speed) { speed = sn; if ("playing".equals(status)) applySpeed(); }
        gelijkToepassen();
        woorden = PodcastOverslaan.woorden(cfg.optString("woorden"));
        herreken();
        if (!keuze.reclame || hoofdstukJson != null) return;
        final int seq = ++stukSeq;
        final String key = stukkenKey;
        final Context app = getApplicationContext();
        final JSONObject ep0 = e, pod0 = p;
        HOOFDSTUK.execute(() -> {
            String json = PodcastOverslaan.hoofdstukken(app, PodcastOverslaan.adres(app, ep0, pod0));
            if (json == null) return;
            h.post(() -> { if (seq == stukSeq && key.equals(stukkenKey) && inst == this) { hoofdstukJson = json; herreken(); } });
        });
    }

    /** De stukken opnieuw uitrekenen (lengte bekend, hoofdstukken binnen, instellingen veranderd). */
    private void herreken() {
        java.util.List<PodcastOverslaan.Stuk> reclame = hoofdstukJson == null ? new java.util.ArrayList<>() : PodcastOverslaan.reclameUit(hoofdstukJson, dur, woorden);
        stukken = PodcastOverslaan.stukken(keuze, reclame, dur);
        outroVan = PodcastOverslaan.outroVanaf(keuze, dur);
        if (nietsOverslaan) { stukken = new java.util.ArrayList<>(); outroVan = -1; } // Rene ging zelf terug naar het einde
    }

    /** Het id van de podcast die nu geladen is ("" = geen). */
    private String podIdNu() {
        try { return PodcastOverslaan.podId(new JSONObject(pod == null ? "{}" : pod)); } catch (Exception e) { return ""; }
    }

    /** Gepauzeerd door ander geluid of een oproep, en gaat hij straks vanzelf verder? Hoofdthread. */
    static boolean wachtOpGeluid() { PodcastService s = inst; return s != null && s.resumeOnFocus && "paused".equals(status); }

    /** Begint hier een nieuwe luisterbeurt in de avond (PodcastZacht)? Dan eerst het volume zacht. */
    private boolean zachtBeginnen() {
        if ("playing".equals(status) || "connecting".equals(status)) return false; // er speelt al iets: geen nieuwe beurt
        String rs = RadioService.status; // van de radio (of voorlezen) naar een podcast: Rene luistert al
        if ("playing".equals(rs) || "connecting".equals(rs) || FijnVolume.speler() != null) return false;
        return PodcastZacht.begin(this);
    }

    /** Rene ging zelf naar deze plek: het stuk waar die in valt deze keer niet overslaan (ook het einde). */
    private void staToe(long ms) {
        for (PodcastOverslaan.Stuk st : stukken) if (ms >= st.van && ms < st.tot) toegestaan.add(st.van);
        if (outroVan > 0 && ms >= outroVan) outroToe = true;
    }

    private void meld(PodcastOverslaan.Stuk st) {
        // Elk stuk hooguit één keer per beurt: een sprong landt soms net vóór het eind (synchronisatiepunt), dan niet opnieuw
        toegestaan.add(st.van);
        try {
            overgeslagen = new JSONObject().put("van", st.van).put("tot", st.tot).put("waarom", st.waarom).put("titel", st.titel)
                    .put("key", stukkenKey).put("t", System.currentTimeMillis()).toString();
        } catch (Exception ignored) { }
        App.log(this, "PODCAST", "overgeslagen: " + st.waarom);
    }

    /** De instellingen voor overslaan zijn veranderd: meteen gebruiken voor wat er nu speelt. */
    static void instellingenGewijzigd() {
        PodcastService s = inst;
        if (s == null) return;
        s.h.post(() -> {
            if (ep == null) return;
            try { s.laadKeuze(new JSONObject(ep)); s.update(); } catch (Exception ignored) { }
        });
    }

    private void onEnded() {
        PodcastVolume.bewaar(this, podIdNu()); // vóór de volgende aflevering (misschien van een andere podcast)
        pos = 0;
        release(); prepared = false;
        status = "ended"; // eerst: dan telt hij niet meer als "speelt nog" en kan een download weg
        PodcastZacht.speelde(this);
        final Context app0 = getApplicationContext();
        if (sleepAt > 0 || sleepEnd) { // met de slaaptimer afgelopen: misschien niet gehoord (vóór beluisterd, zodat de download blijft)
            final String e0 = ep, p0 = pod;
            final long w = wakker, d0 = dur, s0 = slaapSessie;
            Podcasts.IO.execute(() -> PodcastSlaap.liepAf(app0, e0, p0, w, d0, s0));
        } else if (PodcastWakker.gemistNu(this)) { // 's nachts lang doorgespeeld zonder teken van wakker zijn: misschien gemist
            final String e0 = ep, p0 = pod;
            final long w = wakker, d0 = dur, s0 = PodcastWakker.beurt(this);
            Podcasts.IO.execute(() -> PodcastSlaap.liepAf(app0, e0, p0, w, d0, s0, PodcastSlaap.LANG));
        } else { // wakker uitgeluisterd: stond hij nog open in de lijst, dan is hij gehoord
            final String k0 = optEp("key");
            Podcasts.IO.execute(() -> PodcastSlaap.wakkerAf(app0, k0));
        }
        // Herhalen (dezelfde of de volgende van de lus), of de slaaptimer met herhalen; "einde van deze aflevering" gaat voor
        JSONObject opnieuw = null;
        if (ep != null && !sleepEnd) try {
            JSONObject cur = new JSONObject().put("ep", new JSONObject(ep)).put("pod", jsonOr(pod) == null ? new JSONObject() : new JSONObject(pod));
            opnieuw = PodcastHerhaal.naAfloop(cur);
            if (opnieuw == null && sleepHerhaal && sleepAt > 0) opnieuw = cur;
        } catch (Exception ignored) { }
        // Beluisterd; bij herhalen blijft de download staan (hij komt terug)
        try { JSONObject e = new JSONObject(ep); Podcasts.saveProgress(this, e.optString("key"), 0, dur, true, opnieuw == null); } catch (Exception ignored) { }
        h.removeCallbacks(tickRun);
        if (opnieuw != null) { // vóór Hierna
            try {
                JSONObject o = new JSONObject().put("ep", opnieuw.getJSONObject("ep")).put("pod", opnieuw.optJSONObject("pod") == null ? new JSONObject() : opnieuw.getJSONObject("pod"))
                        .put("plek", 0).put("doorVanzelf", true);
                holdAutoWake();
                final String x = o.toString();
                h.post(() -> { if (inst == this && "ended".equals(status)) handle(PLAY, x); else releaseAutoWake(); });
                return;
            } catch (Exception ignored) { }
        }
        final String mode = naMode(this);
        final boolean timer = doorTimer(this);
        if (!PodcastNa.STOP.equals(mode)) {
            // De volgende (Hierna, en volgens de instelling de volgende van deze podcast of een nieuwe aflevering); een
            // slaaptimer op tijd loopt gewoon door. Het bestand lezen gebeurt op de achtergrond; zolang houdt een korte
            // wakelock de telefoon wakker (het scherm staat vaak uit).
            holdAutoWake();
            final Context app = getApplicationContext();
            final JSONObject curEp = jsonOr(ep), curPod = jsonOr(pod);
            Podcasts.IO.execute(() -> {
                JSONObject found = null;
                // Was Rene teruggegaan naar deze aflevering, dan eerst weer verder waar hij was (PodcastTerug)
                // Niet als er iets in Hierna staat of alleen Hierna mag: dat gaat voor
                boolean hierna = PodcastNa.HIERNA.equals(mode);
                if (!hierna) hierna = Podcasts.inHierna(app, curEp == null ? "" : curEp.optString("key"));
                if (!hierna) try { found = Player.stap(app, curEp == null ? "" : curEp.optString("key"), 1); } catch (Throwable ignored) { }
                if (found == null) try { found = Podcasts.nextFor(app, mode, curEp, curPod, true, timer); } catch (Throwable ignored) { }
                final JSONObject nx = found;
                h.post(() -> {
                    if (inst != this || !"ended".equals(status)) { releaseAutoWake(); return; } // intussen iets anders gekozen
                    if (nx != null) { try { nx.put("doorVanzelf", true); } catch (Exception ignored) { } handle(PLAY, nx.toString()); } // de wakelock gaat los zodra het speelt (of mislukt)
                    else { releaseAutoWake(); endedDone(); }
                });
            });
            return;
        }
        endedDone();
    }

    /** Afgelopen en er komt niets meer: loslaten (bij een slaaptimer ook de melding weg). */
    private void endedDone() {
        belLos();
        boolean wasSleep = sleepEnd || sleepAt > 0;
        sleepEnd = false; sleepAt = 0; sleepHerhaal = false;
        if (wasSleep) slaapKlaar();
        langKlaar(); // ook wat eerder die nacht zonder slaaptimer afliep
        h.removeCallbacks(sleepTick);
        releaseWifi();
        releaseAutoWake(); // ook als hij al bij het laden af was (een stuk tot het eind overgeslagen)
        abandonFocus();
        update();
        detach();
        if (wasSleep) { stopForeground(STOP_FOREGROUND_REMOVE); foreground = false; ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID); }
        stopSelfResult(lastStartId);
    }

    private static JSONObject jsonOr(String s) { try { return s == null ? null : new JSONObject(s); } catch (Exception e) { return null; } }

    private PowerManager.WakeLock autoWl;

    private void holdAutoWake() {
        try {
            if (autoWl == null) { autoWl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "renestools:podcast-next"); autoWl.setReferenceCounted(false); }
            autoWl.acquire(60_000L);
        } catch (Exception ignored) { }
    }

    private void releaseAutoWake() { try { if (autoWl != null && autoWl.isHeld()) autoWl.release(); } catch (Exception ignored) { } }

    /** Netwerkhapering: één keer opnieuw op dezelfde plek, daarna melden. */
    private void onError(String msg) {
        long at = curPos();
        boolean geladen = prepared;
        release(); prepared = false;
        // Een bewaard adres dat niet meer werkt (verlopen): meteen opnieuw via het gewone adres, één keer per aflevering,
        // zonder een herkansing of wachttijd te kosten
        if (adresBewaard && !adresHerkanst && !geladen && ep != null && !"paused".equals(status)) {
            adresHerkanst = true;
            PodcastUrl.forget(optEp("url"));
            App.log(this, "PODCAST", "speler: bewaard adres werkt niet meer, opnieuw opzoeken");
            begin(at);
            return;
        }
        if ("paused".equals(status)) { // gepauzeerd: niet vanzelf weer gaan spelen; bij Afspelen opnieuw laden
            pos = at; saveNow(); update();
            return;
        }
        if (retries < 2 && ep != null) {
            retries++;
            PodcastUrl.forget(optEp("url")); // het opgezochte adres kan verlopen zijn: opnieuw via het gewone
            status = "connecting";
            update();
            final long back = at;
            h.postDelayed(() -> { if ("connecting".equals(status) && player == null) begin(back); }, 2500L * retries);
            return;
        }
        pos = at;
        saveNow();
        releaseAutoWake();
        status = "error";
        error = msg;
        belLos();
        releaseWifi();
        abandonFocus();
        update();
        detach();
    }

    private final Runnable tickRun = this::tick;

    /** Elke seconde de plek bijwerken; elke 10 seconden bewaren. */
    private void tick() {
        if (!"playing".equals(status)) return;
        pos = curPos();
        long now = SystemClock.elapsedRealtime();
        // Staat de plek te lang stil (hapering, verbinding hangt): opnieuw verbinden op dezelfde plek
        if (prepared && stall.check(now, pos, true, sk.busy(), buffering)) {
            if (dur > 0 && pos >= dur - 5000) { onEnded(); return; } // stil aan het einde: gewoon afgelopen
            reconnect(pos, "vastgelopen"); return;
        }
        // Overslaan: reclame of intro → erna; het einde (outro) → de aflevering is af
        if (prepared && !sk.busy()) {
            PodcastOverslaan.Stuk st = PodcastOverslaan.nu(stukken, pos, toegestaan);
            if (st != null) { meld(st); seekTo(st.tot); h.postDelayed(tickRun, 1000); return; }
            if (outroVan > 0 && !outroToe && pos >= outroVan && pos < dur - 2000) {
                meld(new PodcastOverslaan.Stuk(outroVan, dur, "outro", ""));
                onEnded(); return;
            }
        }
        if (now - saveAt > 10_000) { saveAt = now; saveNow(); PodcastZacht.speelde(this); } // ook: laatst zeker gespeeld (zacht beginnen)
        if (now - shownAt > 30_000) { shownAt = now; Player.changed(this); } // voortgang in de widget
        // Slaaptimer "aan het einde van deze aflevering": het laatste stuk langzaam zachter (zo lang als gekozen)
        if (sleepEnd && sleepAt == 0 && dur > 0) {
            setVolume(targetVolume());
            if (endLeft() < endFade() + 1000) { h.postDelayed(tickRun, SleepFade.STEP_MS); return; }
        }
        h.postDelayed(tickRun, 1000);
    }

    /** Hoeveel speeltijd de aflevering nog heeft (rekening houdend met de snelheid). */
    private long endLeft() { long eind = outroVan > 0 && !outroToe ? outroVan : dur; return (long) ((eind - pos) / Math.max(0.5f, speed)); }
    /** Uitfaden aan het eind van de aflevering: zo lang als gekozen, bij een heel korte aflevering hooguit een derde. */
    private long endFade() { return SleepFade.length(dur, SleepFade.gekozen(this)); }
    /** Uitfaden bij een slaaptimer op tijd: zo lang als gekozen (ook als het intussen anders gekozen is). */
    private long sleepFadeMs() { return SleepFade.length(sleepTotalMs, SleepFade.gekozen(this)); }

    /** Het volume dat nu hoort: slaaptimer op tijd, of aan het einde van de aflevering, of vol. */
    private float targetVolume() {
        if (sleepAt > 0) return SleepFade.omlaag(fadeMin, SleepFade.gain(sleepAt - System.currentTimeMillis(), sleepFadeMs()));
        if (sleepEnd && dur > 0) {
            // Niet helemaal stil: de lengte van een aflevering is soms een schatting, het laatste stukje moet nog hoorbaar zijn
            return Math.max(SleepFade.gain(SleepFade.STEP_MS, SleepFade.MAX_MS), SleepFade.gain(endLeft(), endFade()));
        }
        return 1f;
    }

    /** Slaaptimer: de laatste minuten langzaam zachter (zie SleepFade), dan pauzeren (niet stoppen: morgen verder waar je was). */
    private final Runnable sleepTick = this::sleepTick;

    private void sleepTick() {
        if (sleepAt <= 0) return;
        long left = sleepAt - System.currentTimeMillis();
        if (left <= 0) {
            sleepAt = 0; sleepHerhaal = false;
            pause(false);
            slaapKlaar();
            h.removeCallbacks(idleRun);
            setVolume(1f);
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
            stopSelfResult(lastStartId);
            return;
        }
        long fade = sleepFadeMs();
        fadeMin = SleepFade.omlaag(fadeMin, SleepFade.gain(left, fade));
        if ("playing".equals(status)) setVolume(fadeMin);
        h.postDelayed(sleepTick, SleepFade.wacht(left, fade));
    }

    /** Een teken dat Rene wakker is: de plek in deze aflevering, en de tijd (PodcastWakker). */
    private void teken(long pos) { wakker = pos; PodcastWakker.teken(this); }

    /** Van buiten de speler: telefoon ontgrendeld, Tools geopend of de volumeknoppen (alleen terwijl er iets speelt). */
    static void wakkerTeken() {
        PodcastService s = inst;
        if (s == null) return;
        s.h.post(() -> { if ("playing".equals(s.status)) s.teken(s.curPos()); });
    }

    /** De beurt is voorbij (zelf gestopt of gepauzeerd, of er komt niets meer): bij "vanzelf" wat misschien gemist is terugzetten. */
    private void langKlaar() {
        final long s = PodcastWakker.beurt(this);
        if (s <= 0) return;
        final Context app = getApplicationContext();
        Podcasts.IO.execute(() -> PodcastSlaap.sessieKlaar(app, s, PodcastSlaap.LANG)); // na het bijhouden (dezelfde draad)
    }

    /** Een plek die Rene zelf koos, binnen de aflevering. */
    private long wakkerOp(long to) { return dur > 0 ? Math.max(0, Math.min(to, dur)) : Math.max(0, to); }

    /** De slaaptimer stopte de speler: bij "vanzelf" wat in deze sessie afliep als niet beluisterd markeren. */
    private void slaapKlaar() {
        final long s = slaapSessie;
        slaapSessie = 0;
        if (s <= 0) return;
        final Context app = getApplicationContext();
        Podcasts.IO.execute(() -> PodcastSlaap.sessieKlaar(app, s)); // na het bijhouden (dezelfde draad)
    }

    /** Tussendoor de plek bewaren (de aflevering speelt nog, of komt vanzelf terug: een gesprek, opnieuw verbinden). */
    private void saveNow() { saveNow(false, false); }

    /**
     * De plek bewaren. klaar = Rene laat de aflevering zelf los: pauzeren, stoppen of iets anders kiezen (niet de
     * slaaptimer, een losgekoppelde koptelefoon, een gesprek of de Chromecast die hem overneemt). Dan telt de drempel
     * (PodcastAf): is er nog maar weinig over, of alleen reclame of het overgeslagen einde, dan is hij beluisterd.
     * wis = de download mag dan ook weg: dan geeft hij de sleutel terug, en wist de aanroeper hem zodra die niet meer speelt. Daarna overschrijft tussendoor bewaren dat niet meer (afKey), tot hij weer speelt.
     */
    private String saveNow(boolean klaar, boolean wis) {
        if (ep == null || "ended".equals(status) || blijftBeluisterd) return null; // afgelopen (of al beluisterd en alleen teruggeluisterd): de markering "beluisterd" niet overschrijven
        try {
            JSONObject e = new JSONObject(ep);
            String key = e.optString("key");
            long p = curPos();
            if (key.equals(afKey)) return klaar && wis ? key : null; // al beluisterd door de drempel
            int[] d = afDrempel;
            if (klaar && d != null && PodcastAf.af(p, dur, d[0], d[1], PodcastAf.staartVanaf(PodcastAf.zonder(stukken, toegestaan), outroToe ? -1 : outroVan, dur))) {
                afKey = key;
                App.log(this, "PODCAST", "beluisterd door de drempel");
                Podcasts.saveAf(this, key, p, dur, false);
                return wis ? key : null;
            }
            Podcasts.saveProgress(this, key, p, dur, false);
        } catch (Exception ignored) { }
        return null;
    }
    /** Deze aflevering is beluisterd door de drempel (saveNow): niet meer als open bewaren, tot hij weer speelt. */
    private static volatile String afKey;
    private int[] afDrempel = {PodcastAf.STANDAARD_SEC, PodcastAf.STANDAARD_PCT};

    // ---------- volume gelijk houden (PodcastGelijk) ----------

    private PodcastGelijk.Waarden gelijkW = PodcastGelijk.voorinstelling(PodcastGelijk.STANDAARD);
    private android.media.audiofx.AudioEffect gelijkFx;
    private int gelijkSessie;
    /** Voor de interface: aan, uit, oud (Android 8 of ouder) of fout; en de sterkte. */
    static volatile String gelijkStand = "uit", gelijkSterkte = "";
    private static boolean gelijkGemeld, gelijkFoutGemeld;

    /** Het effect zetten zoals de instellingen voor deze podcast zeggen (ook terwijl hij speelt). Lukt het niet: gewoon zonder. */
    private void gelijkToepassen() {
        PodcastGelijk.Waarden w = gelijkW;
        gelijkSterkte = w == null ? PodcastGelijk.UIT : w.sterkte;
        if (w == null) { spelerVolumeZonderEffect(); gelijkWeg(); gelijkStand = "uit"; setVolume(vol); return; }
        if (Build.VERSION.SDK_INT < 28) { gelijkStand = "oud"; return; }
        MediaPlayer p = player;
        if (p == null) return;
        try {
            int sessie = p.getAudioSessionId();
            float db = PodcastGelijk.naDb(eigenVolume());
            if (gelijkFx != null && gelijkSessie == sessie) PodcastGelijkEffect.zet(gelijkFx, w, db);
            else { gelijkWeg(); gelijkFx = PodcastGelijkEffect.maak(sessie, w, db); gelijkSessie = sessie; }
            gelijkNaDb = db;
            gelijkStand = "aan";
            setVolume(vol); // de speler zelf op vol: het eigen volume zit nu na de gelijkmaker
            if (!gelijkGemeld) { gelijkGemeld = true; App.log(this, "PODCAST", "volume gelijk: aan (" + w.sterkte + ")"); }
        } catch (Throwable t) {
            spelerVolumeZonderEffect(); // eerst de speler, dan het effect weg: geen tel op vol volume
            gelijkWeg();
            gelijkStand = "fout";
            setVolume(vol);
            if (!gelijkFoutGemeld) { gelijkFoutGemeld = true; App.log(this, "PODCAST", "volume gelijk lukt niet: " + t.getClass().getSimpleName()); }
        }
    }

    /** Het eigen volume in de speler zelf zetten (vóór het effect weggaat). */
    private void spelerVolumeZonderEffect() {
        float g = eigenVolume();
        MediaPlayer p = player; if (p != null && gelijkFx != null) try { p.setVolume(g, g); } catch (Throwable ignored) { }
    }

    private void gelijkWeg() {
        android.media.audiofx.AudioEffect f = gelijkFx;
        gelijkFx = null; gelijkSessie = 0; gelijkNaDb = Float.NaN;
        if (f == null) return;
        try { f.setEnabled(false); } catch (Throwable ignored) { }
        try { f.release(); } catch (Throwable ignored) { }
    }

    /** De speler loslaten op een eigen draad: reset() op een speler die nog laadt kan seconden blokkeren. */
    private void release() {
        MediaPlayer p = player;
        boolean started = prepared;
        player = null;
        sk.clear(); buffering = false;
        h.removeCallbacks(prepWatch); h.removeCallbacks(seekWatch);
        if (p == null) return;
        try { p.setVolume(0f, 0f); } catch (Throwable ignored) { } // meteen stil, ook als loslaten even duurt
        gelijkWeg(); // het effect hoort bij deze speler (na stil: geen sprong in het niveau)
        // Een geladen speler eerst pauzeren (snel): stopt het netwerk en laat zijn eigen wakelock los
        if (started) try { p.pause(); } catch (Throwable ignored) { }
        RELEASER.execute(() -> { try { p.reset(); } catch (Throwable ignored) { } try { p.release(); } catch (Throwable ignored) { } });
    }

    // ---------- audiofocus ----------

    private boolean requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusReq == null) focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setWillPauseWhenDucked(true) // gesproken woord: liever even pauzeren dan zachter
                    .setOnAudioFocusChangeListener(this, h).build();
            return am.requestAudioFocus(focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
        return am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) { if (focusReq != null) am.abandonAudioFocusRequest(focusReq); }
        else am.abandonAudioFocus(this);
    }

    @Override
    public void onAudioFocusChange(int change) {
        boolean speelt = "playing".equals(status) || "connecting".equals(status);
        // Doorspelen bij bellen of naast een andere app: DoorBellen volgt het
        if (speelt && bel != null && change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && bel.negeerZachter()) return;
        int b = speelt && bel != null && (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                ? bel.verlies(change == AudioManager.AUDIOFOCUS_LOSS) : DoorBellen.NEE;
        if (b == DoorBellen.SPEEL_DOOR) return;
        if (change != AudioManager.AUDIOFOCUS_GAIN && ("playing".equals(status) || speelt && (b == DoorBellen.PAUZE || change == AudioManager.AUDIOFOCUS_LOSS))) App.log(this, "PODCAST", PauzeBron.geluid(change == AudioManager.AUDIOFOCUS_LOSS, bel != null && bel.inOproep()));
        if (b == DoorBellen.PAUZE) { pause(true); return; } // mag niet door tijdens deze oproep: pauzeren, daarna verder
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            if (!speelt && bel != null && bel.blijftWachten()) return; // gepauzeerd voor een oproep: daarna gewoon verder
            if (speelt || resumeOnFocus) { pause(false); langKlaar(); } // een andere app neemt het geluid over: de beurt is voorbij
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if ("playing".equals(status)) pause(true);
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (bel == null || bel.terug()) naFocus();
        }
    }

    /** Het geluid terug na een gesprek of ander geluid: verder als we daarvoor gepauzeerd waren. */
    private void naFocus() {
        if (resumeOnFocus && "paused".equals(status)) { resumeOnFocus = false; if (player != null && prepared) { naPauzeTerug(); play(); } else begin(naPauze(pos, pauzeSinds())); }
    }

    private void holdWifi() {
        try {
            if (wifi == null) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) { wifi = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "renestools:podcast"); wifi.setReferenceCounted(false); }
            }
            if (wifi != null && !wifi.isHeld()) wifi.acquire();
        } catch (Exception ignored) { }
    }

    private void releaseWifi() { try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Exception ignored) { } }

    // ---------- melding en mediasessie ----------

    private String optPod(String k) { try { return new JSONObject(pod).optString(k); } catch (Exception e) { return ""; } }
    private JSONObject optPodJson() { try { return new JSONObject(pod); } catch (Exception e) { return new JSONObject(); } }
    private String optEp(String k) { try { return new JSONObject(ep).optString(k); } catch (Exception e) { return ""; } }

    private void startFg() {
        createChannel(this);
        try {
            Notification n = notif();
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, Taal.n(this, n), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTIF_ID, Taal.n(this, n));
            foreground = true;
        } catch (Exception e) { foreground = false; }
    }

    private void detach() { if (foreground) { stopForeground(STOP_FOREGROUND_DETACH); foreground = false; } }

    private void update() {
        if (inst != this) return;
        if (fv != null) fv.actief(true); // autostand kan intussen veranderd zijn
        Player.changed(this); // widget en zwevend venster
        String title = optEp("title"), podTitle = optPod("title");
        String sig = title + "|" + podTitle + "|" + dur + "|" + System.identityHashCode(art);
        if (!sig.equals(metaSig)) { // alleen bij verandering (het hoesje gaat elke keer mee naar andere processen)
            metaSig = sig;
            MediaMetadata.Builder mb = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title.isEmpty() ? "Podcast" : title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, podTitle).putString(MediaMetadata.METADATA_KEY_ALBUM, podTitle);
            if (dur > 0) mb.putLong(MediaMetadata.METADATA_KEY_DURATION, dur);
            if (art != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ART, art);
            session.setMetadata(mb.build());
        }
        int st = "playing".equals(status) && buffering ? PlaybackState.STATE_BUFFERING : "playing".equals(status) ? PlaybackState.STATE_PLAYING : "connecting".equals(status) ? PlaybackState.STATE_BUFFERING
                : "paused".equals(status) ? PlaybackState.STATE_PAUSED : "error".equals(status) ? PlaybackState.STATE_ERROR : PlaybackState.STATE_STOPPED;
        // Android 13+ bouwt de knoppen in de melding uit de mediasessie: de eerste twee eigen acties komen op de
        // plekken van vorige/volgende (links en rechts van afspelen), de rest ernaast
        PlaybackState.Builder pb = new PlaybackState.Builder().setActions(ACTIONS)
                .setState(st, curPos(), "playing".equals(status) && !buffering ? speed : 0f, SystemClock.elapsedRealtime());
        pb.addCustomAction(new PlaybackState.CustomAction.Builder(BACK, Taal.t(this, "{n} s terug", "n", spoelT), R.drawable.ic_back).build());
        pb.addCustomAction(new PlaybackState.CustomAction.Builder(FWD, Taal.t(this, "{n} s vooruit", "n", spoelV), R.drawable.ic_fwd).build());
        if (sleepAt > 0) pb.addCustomAction(new PlaybackState.CustomAction.Builder(SLEEP_ADD, "+10 min slaaptimer", R.drawable.ic_bedtime).build());
        pb.addCustomAction(new PlaybackState.CustomAction.Builder(STOP, "Stoppen", R.drawable.ic_stop).build());
        session.setPlaybackState(pb.build());
        if (!"stopped".equals(status)) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, Taal.n(this, notif()));
    }

    private PendingIntent action(String a, String x, int code) {
        Intent i = new Intent(this, PodcastService.class).setAction(a);
        if (x != null) i.putExtra("x", x);
        if (RESUME.equals(a) && Build.VERSION.SDK_INT >= 26) return PendingIntent.getForegroundService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? (s / 3600) + ":" + String.format(java.util.Locale.US, "%02d:%02d", s / 60 % 60, s % 60) : (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }

    private android.graphics.drawable.Icon icon(int res) { return android.graphics.drawable.Icon.createWithResource(this, res); }

    private Notification notif() {
        String title = optEp("title"), podTitle = optPod("title");
        String text = "connecting".equals(status) ? Taal.t(this, "Laden…") : "error".equals(status) ? (error == null ? Taal.t(this, "Fout") : Taal.tx(this, error))
                : "ended".equals(status) ? Taal.t(this, "Afgelopen") : podTitle;
        if (sleepAt > 0) text += " · " + Taal.t(this, "stopt om {tijd}", "tijd", Regio.time(this, sleepAt));
        else if (sleepEnd) text += " · " + Taal.t(this, "stopt na deze aflevering");
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, NotifCenter.ch(this, CHANNEL)) : new Notification.Builder(this);
        boolean playing = "playing".equals(status) || "connecting".equals(status);
        Intent open = new Intent(this, MainActivity.class).putExtra("open", "podcasts").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Taal.keep(b, Notification.EXTRA_TITLE, Notification.EXTRA_TEXT); // titels zijn gegevens; de vaste tekst staat er al vertaald in
        b.setSmallIcon(R.drawable.ic_podcast).setContentTitle(title.isEmpty() ? "Podcast" : title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, 45, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(action(LOS, null, 46))
                .setOngoing(playing).setOnlyAlertOnce(true).setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC);
        if (art != null) b.setLargeIcon(art);
        // Met pictogrammen: oudere Android-versies tonen in de kleine mediaspeler alleen het pictogram
        b.addAction(new Notification.Action.Builder(icon(R.drawable.ic_back), Taal.t(this, "{n} s terug", "n", spoelT), action(SKIP, String.valueOf(-spoelT), 47)).build())
                .addAction(new Notification.Action.Builder(icon(playing ? R.drawable.ic_pause : R.drawable.ic_play), playing ? "Pauze" : "Afspelen", action(playing ? PAUSE : RESUME, null, 48)).build())
                .addAction(new Notification.Action.Builder(icon(R.drawable.ic_fwd), Taal.t(this, "{n} s vooruit", "n", spoelV), action(SKIP, String.valueOf(spoelV), 49)).build());
        if (sleepAt > 0) b.addAction(new Notification.Action.Builder(icon(R.drawable.ic_bedtime), "+10 min", action(SLEEP_ADD, "10", 50)).build());
        b.addAction(new Notification.Action.Builder(icon(R.drawable.ic_stop), "Stoppen", action(LOS, null, 51)).build());
        b.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    /** Hoesje op de achtergrond ophalen (voor de melding en het vergrendelscherm). */
    private void loadArt(String url) {
        if (url == null || !Podcasts.httpUrl(url) || url.equals(artFor)) return;
        artFor = url;
        final String u = url;
        new Thread(App.veilig(() -> {
            final Bitmap bm = Art.small(Art.load(getApplicationContext(), u), 320); // klein: gaat via de mediasessie naar andere processen
            h.post(() -> { if (u.equals(artFor) && inst == this) { art = bm; if (!"stopped".equals(status)) update(); } });
        }), "podcast-art").start();
    }

    static void createChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, Taal.t(c, "Podcasts"), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
    }

    private void stopAll() {
        if ("playing".equals(status)) PodcastZacht.speelde(this);
        volumeVerslag(this);
        saveNow();
        releaseAutoWake();
        h.removeCallbacksAndMessages(null);
        release(); prepared = false;
        if (bel != null) bel.stop(); // na het loslaten: niet nog even op vol volume
        releaseWifi();
        abandonFocus();
        if (!"ended".equals(status)) status = "stopped";
        sleepAt = 0; sleepEnd = false; slaapSessie = 0;
        try { session.setPlaybackState(new PlaybackState.Builder().setActions(ACTIONS).setState(PlaybackState.STATE_STOPPED, 0, 0f).build()); } catch (Exception ignored) { }
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
        stopSelfResult(lastStartId);
    }

    @Override
    public void onDestroy() {
        saveNow();
        try { langKlaar(); } catch (Throwable ignored) { }
        if (inst == this) inst = null;
        h.removeCallbacksAndMessages(null);
        releaseAutoWake();
        release();
        releaseWifi();
        abandonFocus();
        try { unregisterReceiver(noisy); } catch (Exception ignored) { }
        if (ontgrendeld != null) try { unregisterReceiver(ontgrendeld); } catch (Exception ignored) { }
        try { fv.los(); } catch (Throwable ignored) { }
        session.release();
        // Een melding met knoppen naar een gestopte service doet niets meer: weghalen (verder luisteren kan in de app)
        if (!foreground) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
        if ("playing".equals(status) || "connecting".equals(status)) status = "paused";
        sleepAt = 0; sleepEnd = false; slaapSessie = 0;
        Player.changed(this);
        super.onDestroy();
    }
}
