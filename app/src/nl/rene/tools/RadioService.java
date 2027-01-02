package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.media.browse.MediaBrowser;
import android.media.MediaDescription;
import android.service.media.MediaBrowserService;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONObject;

/**
 * Speelt een radiozender af als voorgrondservice (mediaPlayback): doorspelen met het scherm uit,
 * bediening in de melding en op het vergrendelscherm (MediaSession), pauzeren als de koptelefoon
 * eruit gaat, onderbreken tijdens een gesprek en daarna vanzelf verder (audiofocus), opnieuw
 * verbinden bij netwerkhaperingen en een slaaptimer.
 *
 * Bediening vanuit de app gaat via send(); knoppen van de MediaSession en de koptelefoon worden
 * direct in de lopende service afgehandeld (geen startService vanaf de achtergrond).
 */
public class RadioService extends MediaBrowserService implements AudioManager.OnAudioFocusChangeListener {

    static final String CHANNEL = "radio";
    static final int NOTIF_ID = 4401;
    static final String PLAY = "play", PAUSE = "pause", RESUME = "resume", STOP = "stop", SLEEP = "sleep", SNOOZE = "snooze", TOCH = "toch";
    static final String REW = "rew", FWD = "fwd", LIVE = "live", TO = "to"; // TO: x = seconden achter live
    /** Wekkermodus: geluid via het wekkervolume, zacht beginnen, en bij geen verbinding de wekkertoon. */
    static volatile boolean alarm = false;
    private android.media.Ringtone ring;
    private PowerManager.WakeLock alarmWl;   // houdt de telefoon wakker tot de wekker klinkt
    private boolean ducked = false;
    static final long ACTIONS = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP
            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
            | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_FAST_FORWARD;

    // Toestand voor de interface
    static volatile String station = null;     // JSON van de zender
    static volatile String status = "stopped"; // connecting, playing, paused, interrupted, error, stopped
    static volatile String title = "";         // nu op de radio (ICY)
    static volatile String error = null;
    static volatile long sleepAt = 0;
    static volatile String info = "{}";        // wat de zender meestuurt (Radio.streamInfo)
    /** Pauzeren/terugspoelen: aan, seconden achter live, seconden die nog terug kunnen. */
    static volatile boolean shiftOn = false;
    static volatile int shiftBehind = 0, shiftBack = 0;
    /** Eerder gehoorde titels op deze zender (nieuwste eerst). */
    static final java.util.LinkedList<String[]> recent = new java.util.LinkedList<>();

    /** De lopende service. Alles hierin is van de hoofdthread; een andere thread mag alleen inst, ts en bel lezen
     *  (stateJson, clipMax en saveClip vanaf de brug) en stuurt verder een opdracht met send. */
    static volatile RadioService inst;

    private MediaPlayer player;
    private volatile Timeshift ts;   // buffer voor pauzeren en terugspoelen (null = direct afspelen)
    private long tsStart = 0;        // bufferpositie waar de huidige speler begon
    private long pausedPos = -1;     // bufferpositie bij pauze/onderbreking
    private long lastPos = -1;       // laatst bekende afspeelplek (elke seconde bijgewerkt)
    private int rateSnap = 16000;    // bytes/s waarmee de huidige speler gerekend wordt
    private boolean noShiftOnce = false; // na mislukken via de buffer: deze keer direct
    private PowerManager.WakeLock shiftWl;     // tijdens pauze met buffer: blijven opnemen met scherm uit
    private android.net.wifi.WifiManager.WifiLock shiftWifi;
    static final int LIVE_LAG = 6;   // seconden achter live beginnen, zodat de speler een voorraadje heeft
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focusReq;
    private final Handler h = new Handler(Looper.getMainLooper());
    private NoisyReceiver noisy;
    private int retries = 0, lastStartId = 0;
    private boolean pausedByFocus = false, foreground = false;
    private Thread metaThread;
    private volatile int metaBeurt; // telt op bij een andere zender, pauze of stoppen: een ouder antwoord telt dan niet meer
    private volatile boolean alive = true;

    /**
     * Geheim per installatie. De service is bereikbaar voor Android Auto; een PLAY-opdracht met een
     * zelfgekozen stream wordt alleen uitgevoerd als hij van de app zelf komt.
     */
    static synchronized String secret(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("radio", Context.MODE_PRIVATE);
        String s = p.getString("secret", null);
        if (s == null) { s = java.util.UUID.randomUUID().toString(); p.edit().putString("secret", s).apply(); }
        return s;
    }

    /** Opdracht vanuit de app. Pauze/stop/slaaptimer starten de service nooit opnieuw. */
    static void send(Context c, String action, String extra) {
        RadioService s = inst;
        try {
            if (PLAY.equals(action) || RESUME.equals(action)) {
                Intent i = new Intent(c, RadioService.class).setAction(action).putExtra("k", secret(c));
                if (extra != null) i.putExtra("x", extra);
                c.startForegroundService(i);
            } else if (s != null) {
                s.h.post(() -> { s.pauzeInTools(action); s.handle(action, extra); });
            } else if (STOP.equals(action)) {
                status = "stopped"; title = ""; sleepAt = 0;
                ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
            }
        } catch (Exception e) {
            error = "Radio starten lukt nu niet; open de app en probeer opnieuw";
            status = "error";
        }
    }

    /** De gekozen opnamebuffer (Radiogids), begrensd door de vrije ruimte; kleiner dan gekozen = een regel in het logboek. */
    private int bufferGrootte(int kbps) {
        int wil = RadioGids.bufferBytes(RadioGids.bufferMin(Radio.prefs(this).getInt("bufferMin", RadioGids.BUFFER_STANDAARD)), kbps);
        long vrij = 0;
        try { vrij = getCacheDir().getUsableSpace(); } catch (Throwable ignored) { }
        int b = RadioGids.bufferPast(wil, vrij);
        if (b < wil) App.log(this, "RADIO", "opnamebuffer kleiner dan gekozen: weinig ruimte (" + (b >> 20) + " MB)");
        return b;
    }

    /** Hoeveel seconden er terug te halen zijn (0 = geen buffer). */
    static int clipMax() { RadioService s = inst; Timeshift t = s == null ? null : s.ts; return t == null ? 0 : (int) ((t.live() - t.oldest()) / Math.max(1, t.rate())); }

    /** De laatste 'seconds' van de buffer bewaren in Radio/ in de backup-map. Geeft "" of een foutmelding. */
    static String saveClip(Context c, int seconds) {
        RadioService s = inst;
        Timeshift t = s == null ? null : s.ts;
        if (t == null) return "Dit kan alleen als terugspoelen aan staat (bij deze zender)";
        android.net.Uri tree = DoelMap.destUri(c);
        if (tree == null) return "Kies eerst een backup-map (Instellingen)";
        try {
            long to = t.live(), from = Math.max(t.oldest(), to - (long) seconds * t.rate());
            if (to - from < t.rate() * 3L) return "Er is nog te weinig opgenomen";
            String name = "Radio";
            try { if (station != null) name = new JSONObject(station).optString("name", "Radio"); } catch (Exception ignored) { }
            String file = Sms.safeName(name) + "_" + new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(new java.util.Date()) + "." + t.ext();
            DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), tree);
            DoelMap.DestDir dir = dest.dir("Radio", true);
            android.net.Uri u = DoelMap.create(dest, dir.uri, "aac".equals(t.ext()) ? "audio/aac" : "audio/mpeg", file);
            if (u == null) return "Bestand maken lukt niet";
            boolean klaar = false;
            try {
                long n;
                try (java.io.OutputStream os = dest.cr.openOutputStream(u, "w")) {
                    if (os == null) return "Bestand openen lukt niet";
                    n = t.copy(from, to, os);
                }
                if (t.closed && n < to - from) return "De zender werd intussen gestopt; niets bewaard";
                dest.nogDaar();
                klaar = true;
                return "";
            } finally { // mislukt of halverwege gestopt: geen half bestand laten staan
                if (!klaar) try { android.provider.DocumentsContract.deleteDocument(dest.cr, u); } catch (Exception ignored) { }
                dest.sluit();
            }
        } catch (Exception e) { return "Bewaren lukt niet: " + (e.getMessage() == null ? "" : e.getMessage()); }
    }

    static String stateJson() {
        try {
            JSONObject o = new JSONObject().put("status", "interrupted".equals(status) ? "paused" : status)
                    .put("title", title).put("sleepAt", sleepAt).put("belVraag", belVraag());
            if (station != null) o.put("station", new JSONObject(station));
            if (error != null) o.put("error", error);
            o.put("info", new JSONObject(info));
            if (shiftOn) o.put("shift", new JSONObject().put("behind", shiftBehind).put("back", shiftBack).put("clip", clipMax()));
            org.json.JSONArray r = new org.json.JSONArray();
            synchronized (recent) { for (String[] x : recent) r.put(new JSONObject().put("t", Long.parseLong(x[0])).put("title", x[1])); }
            o.put("recent", r);
            return o.toString();
        } catch (Exception e) { return "{\"status\":\"stopped\"}"; }
    }

    /** Pauzeert als de koptelefoon wordt losgekoppeld. */
    static final class NoisyReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            RadioService s = inst;
            if (s != null && AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) s.vanBuiten(PAUSE, PauzeBron.OOR);
        }
    }

    /** Knoppen op het vergrendelscherm, de koptelefoon en in de melding (via de MediaSession). */
    static final class SessionCallback extends MediaSession.Callback {
        @Override public void onPlay() { RadioService s = inst; if (s != null) { alarm = false; s.startCmd(RESUME, null); } }
        @Override public void onPause() { RadioService s = inst; if (s != null) s.vanBuiten(PAUSE, PauzeBron.vanSessie(s, s.session)); }
        @Override public void onStop() { RadioService s = inst; if (s != null) s.vanBuiten(STOP, PauzeBron.vanSessie(s, s.session)); }
        @Override public void onPlayFromMediaId(String id, android.os.Bundle extras) { RadioService s = inst; if (s != null) s.playMedia(id); }
        @Override public void onSkipToNext() { RadioService s = inst; if (s != null) s.skip(1); }
        @Override public void onSkipToPrevious() { RadioService s = inst; if (s != null) s.skip(-1); }
        @Override public void onRewind() { RadioService s = inst; if (s != null) s.handle(REW, null); }
        @Override public void onFastForward() { RadioService s = inst; if (s != null) s.handle(FWD, null); }
    }

    // ---------- Android Auto / mediabrowser ----------

    @Override
    public BrowserRoot onGetRoot(String clientPackageName, int clientUid, android.os.Bundle rootHints) {
        // Alleen de auto (Android Auto / Automotive), het systeem en de app zelf zien je zenders
        return trustedBrowser(clientPackageName, clientUid) ? new BrowserRoot("root", null) : new BrowserRoot("empty", null);
    }

    static final String[] BROWSERS = {"com.google.android.projection.gearhead", "com.google.android.autosimulator", "com.android.car.media",
            "com.google.android.carassistant", "com.android.systemui", "com.google.android.googlequicksearchbox", "com.google.android.wearable.app",
            "com.google.android.apps.automotive.templates.host", "com.android.bluetooth"};

    boolean trustedBrowser(String pkg, int uid) {
        if (uid == android.os.Process.myUid() || uid == android.os.Process.SYSTEM_UID || uid < android.os.Process.FIRST_APPLICATION_UID) return true;
        if (pkg == null) return false;
        for (String b : BROWSERS) if (b.equals(pkg)) return true;
        return false;
    }

    /** Zenders voor in de auto: favorieten, anders de populaire zenders uit de laatste lijst. */
    static org.json.JSONArray browseList(Context c) {
        org.json.JSONArray f = Radio.favorites(c);
        if (f.length() > 0) return f;
        try {
            org.json.JSONArray all = new org.json.JSONArray(Radio.prefs(c).getString("cache", "[]")), out = new org.json.JSONArray();
            for (int i = 0; i < all.length() && i < 25; i++) out.put(all.get(i));
            return out;
        } catch (Exception e) { return f; }
    }

    @Override
    public void onLoadChildren(String parentId, Result<java.util.List<MediaBrowser.MediaItem>> result) {
        java.util.List<MediaBrowser.MediaItem> items = new java.util.ArrayList<>();
        boolean allowed = true;
        try { android.media.session.MediaSessionManager.RemoteUserInfo ri = getCurrentBrowserInfo(); allowed = trustedBrowser(ri.getPackageName(), ri.getUid()); } catch (Exception ignored) { }
        if (allowed && "root".equals(parentId)) {
            org.json.JSONArray l = browseList(this);
            for (int i = 0; i < l.length(); i++) {
                JSONObject s = l.optJSONObject(i);
                if (s == null) continue;
                MediaDescription d = new MediaDescription.Builder().setMediaId("u:" + s.optString("url")).setTitle(s.optString("name"))
                        .setSubtitle(s.optString("tags").replace(",", ", ")).build();
                items.add(new MediaBrowser.MediaItem(d, MediaBrowser.MediaItem.FLAG_PLAYABLE));
            }
        }
        result.sendResult(items);
    }

    /** Alleen zenders uit de eigen lijst (favorieten/populair) kunnen vanuit de auto gestart worden. */
    void playMedia(String id) {
        if (id == null || !id.startsWith("u:")) return;
        String url = id.substring(2);
        org.json.JSONArray l = browseList(this);
        for (int i = 0; i < l.length(); i++) {
            JSONObject s = l.optJSONObject(i);
            if (s != null && url.equals(s.optString("url"))) {
                Radio.prefs(this).edit().putString("last", s.toString()).apply();
                alarm = false;
                startCmd(PLAY, s.toString());
                return;
            }
        }
    }

    /** Via een echte startopdracht, zodat de radio blijft spelen als de auto of het slotscherm loskoppelt. */
    void startCmd(String action, String x) {
        try {
            Intent it = new Intent(this, RadioService.class).setAction(action).putExtra("k", secret(this));
            if (x != null) it.putExtra("x", x);
            startForegroundService(it);
        } catch (Exception e) {
            if (!foreground) startFg();
            handle(action, x);
        }
    }

    /** De zender naast de huidige (of de laatste) in de favorieten (anders populair); null als er geen is. */
    static JSONObject neighbour(Context c, int dir) {
        org.json.JSONArray l = browseList(c);
        if (l.length() == 0) return null;
        String st = station != null ? station : Radio.prefs(c).getString("last", null);
        int cur = -1;
        try { String url = new JSONObject(st).optString("url"); for (int i = 0; i < l.length(); i++) if (url.equals(l.getJSONObject(i).optString("url"))) cur = i; }
        catch (Exception ignored) { }
        if (cur < 0 && dir < 0) cur = 0; // niet in de lijst: vorige = de laatste
        return l.optJSONObject(((cur + dir) % l.length() + l.length()) % l.length());
    }

    /** Volgende/vorige favoriet (stuurknoppen in de auto, koptelefoon). */
    void skip(int dir) {
        org.json.JSONArray l = browseList(this);
        if (l.length() == 0) return;
        int cur = -1;
        try {
            String url = new JSONObject(station).optString("url");
            for (int i = 0; i < l.length(); i++) if (url.equals(l.getJSONObject(i).optString("url"))) cur = i;
        } catch (Exception ignored) { }
        JSONObject nx = l.optJSONObject((cur + dir + l.length()) % l.length());
        if (nx != null) playMedia("u:" + nx.optString("url"));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        session = new MediaSession(this, "RenesRadio");
        session.setCallback(new SessionCallback());
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        setSessionToken(session.getSessionToken()); // voor Android Auto en andere mediabedieningen
        fv = new FijnVolume(this, g -> applyVolume(), () -> "playing".equals(status) && !alarm);
        fv.koppel(session);
        bel = new DoorBellen(this, am, h, new BelDoel(this));
        session.setPlaybackState(new PlaybackState.Builder().setActions(ACTIONS)
                .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        // Buffers van een vorige keer (bijv. na een crash) opruimen.
        java.io.File[] old = getCacheDir().listFiles();
        if (old != null) for (java.io.File f : old) if (f.getName().startsWith("radio-") && f.getName().endsWith(".buf")) f.delete();
        noisy = new NoisyReceiver();
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        String a = intent == null ? null : intent.getAction();
        // Na startForegroundService moet altijd startForeground volgen, ook als er niets te doen is.
        String x = intent == null ? null : intent.getStringExtra("x");
        boolean trusted = intent != null && secret(this).equals(intent.getStringExtra("k"));
        final boolean wasFg = foreground; // vóór startFg hieronder
        if (PLAY.equals(a) || RESUME.equals(a)) startFg(); // verplicht na startForegroundService
        if (!trusted) {
            // Niet van de app zelf (de service is zichtbaar voor Android Auto): niets doen.
            // Wel eerst voorgrond worden: een andere app kan ons via startForegroundService starten, en stoppen
            // zonder startForeground laat Android de hele app afsluiten (ook een lopende opname of route).
            if (!foreground) startFg();
            if (player == null && !"paused".equals(status) && !"interrupted".equals(status)) stopAll();
            else if (!wasFg) detach(); // gepauzeerd/onderbroken: alles laten zoals het was (melding blijft, geen voorgrond)
            return START_NOT_STICKY;
        }
        if (PLAY.equals(a) || RESUME.equals(a)) {
            alarm = intent.getBooleanExtra("alarm", false) && x != null;
            if (alarm && alarmWl == null) {
                alarmWl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "renestools:radioalarm");
                alarmWl.acquire(120_000L);
            }
        }
        pauzeInTools(a);
        handle(a, x);
        return START_NOT_STICKY;
    }

    /** Verwerkt een opdracht in de lopende service (hoofdthread). */
    void handle(String a, String x) {
        if (PLAY.equals(a)) {
            if (x != null) {
                if (!x.equals(station)) { info = "{}"; synchronized (recent) { recent.clear(); } }
                station = x; retries = 0; claim(); start();
            } else if (station == null) stopAll();
        } else if (RESUME.equals(a)) {
            if (TOCH.equals(x)) bel.toch(); // er wordt gebeld en Rene wil het toch
            if (station == null) station = Radio.prefs(this).getString("last", null); // bijv. vanaf de widget
            if (station != null) { if (!foreground) startFg(); retries = 0; claim(); resumeOrStart(); } else stopAll();
        } else if (SNOOZE.equals(a)) {
            stopAll();
            RadioAlarm.snooze(this, 10);
        } else if (PAUSE.equals(a)) {
            pausedByFocus = false;
            alarm = false;
            stopRing();
            // Onderbroken (een oproep, ander geluid): dan gewoon gepauzeerd, met zijn buffer
            if (player == null && !"connecting".equals(status) && !("interrupted".equals(status) && station != null)) { if (!"paused".equals(status)) stopAll(); return; }
            pause();
        } else if (SLEEP.equals(a)) {
            int min = 0;
            try { min = Integer.parseInt(x); } catch (Exception ignored) { }
            h.removeCallbacks(sleepRun);
            sleepAt = min > 0 ? System.currentTimeMillis() + min * 60_000L : 0;
            sleepTotalMs = min * 60_000L; fadeMin = 1f;
            if (min > 0) h.post(sleepRun);
            // Altijd het volume terug (ook als de tijd tijdens het uitfaden verlengd wordt)
            applyVolume();
            update();
        } else if (STOP.equals(a)) {
            stopAll();
        } else if (REW.equals(a) || FWD.equals(a) || LIVE.equals(a) || TO.equals(a)) {
            if (ts == null || !shiftOn) return;
            alarm = false;
            long cur = curPos(), r = rateSnap;
            long behind = 0;
            if (TO.equals(a)) { try { behind = Math.max(0, Long.parseLong(x)); } catch (Exception e) { return; } }
            long target = LIVE.equals(a) ? ts.live() : TO.equals(a) ? ts.live() - behind * r : cur + (REW.equals(a) ? -30 : 30) * r;
            if ("interrupted".equals(status)) { pausedPos = clampShift(target); tick(); update(); } // tijdens een gesprek: alleen de plek verzetten
            else if ("paused".equals(status)) { pausedPos = clampShift(target); resumeOrStart(); }
            else seekShift(target);
        } else if (station == null || player == null) {
            stopAll(); // onbekende of lege opdracht zonder lopende radio
        }
    }

    /** Hoe lang de slaaptimer nog liep toen hij gezet werd; het uitfaden is zo lang als gekozen, bij een korte timer
     *  korter (SleepFade). fadeMin: zo zacht als het uitfaden al was, alleen omlaag (SleepFade.omlaag). */
    private long sleepTotalMs = 0;
    private float fadeMin = 1f;
    private long sleepFadeMs() { return SleepFade.length(sleepTotalMs, SleepFade.gekozen(this)); }

    /** Slaaptimer: de laatste minuten langzaam zachter, dan stoppen. */
    private final Runnable sleepRun = this::sleepFade;

    private void sleepFade() {
        if (sleepAt == 0) return;
        long left = sleepAt - System.currentTimeMillis();
        if (left <= 0) { sleepAt = 0; stopAll(); return; }
        applyVolume();
        h.postDelayed(sleepRun, SleepFade.wacht(left, sleepFadeMs()));
    }

    /** Wekker: hoe ver hij al is aangezwollen (ramp). */
    private float alarmVol = 1f;
    private FijnVolume fv;

    /** Volume = (wekker of slaaptimer) × even zachter voor een melding. */
    private void applyVolume() {
        MediaPlayer p = player;
        if (p == null) return;
        if (sleepAt > 0 && !alarm) fadeMin = SleepFade.omlaag(fadeMin, SleepFade.gain(sleepAt - System.currentTimeMillis(), sleepFadeMs()));
        float base = alarm ? alarmVol : sleepAt > 0 ? fadeMin : 1f;
        float v = base * (ducked ? 0.3f : 1f) * (alarm || fv == null ? 1f : fv.gain()) * (alarm || bel == null ? 1f : bel.factor()); // fijn volume en bellen niet bij de wekker
        try { p.setVolume(v, v); } catch (Exception ignored) { }
    }

    private void startFg() {
        createChannel(this);
        try {
            Notification n = notif();
            startForeground(NOTIF_ID, Taal.n(this, n), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            foreground = true;
        } catch (Exception e) {
            // Android staat een voorgrondservice nu niet toe (bijv. vanaf de achtergrond).
            foreground = false;
        }
    }

    private boolean requestFocus() {
        if (focusReq == null) focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setWillPauseWhenDucked(true) // zachter zetten doet de radio zelf (ducked), of niet (DoorBellen)
                .setOnAudioFocusChangeListener(this, h).build();
        return granted(am.requestAudioFocus(focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
    }

    /** Geluid (weer) helemaal van ons: dan is een oude "even zachter" voorbij (anders blijft de radio op 30%). */
    private boolean granted(boolean ok) { if (ok) nietZachter(); return ok; }
    private void nietZachter() { if (ducked) { ducked = false; applyVolume(); } }

    private void abandonFocus() {
        if (focusReq != null) am.abandonAudioFocusRequest(focusReq);
    }

    /** Doorspelen bij bellen en naast andere apps (de keuzes staan in DoorBellen.Keuze); nooit bij de wekker. */
    private volatile DoorBellen bel;

    static final class BelDoel implements DoorBellen.Doel {
        private final RadioService s;
        BelDoel(RadioService s) { this.s = s; }
        @Override public boolean speelt() { return "playing".equals(status) || "connecting".equals(status); }
        @Override public boolean wacht() { return s.pausedByFocus && "interrupted".equals(status); }
        @Override public void pauzeer() { if (speelt()) { s.pausedByFocus = true; s.interrupt(); } }
        @Override public void verder() { if (wacht()) App.log(s, "RADIO", "vanzelf verder"); s.naFocus(); }
        @Override public boolean hervat() {
            if (!wacht()) return true; // al verder (of zelf gepauzeerd)
            if (!s.requestFocus()) return false; // het geluid is nog niet vrij: straks opnieuw
            App.log(s, "RADIO", "vanzelf verder na het bellen");
            s.naFocus();
            return true;
        }
        @Override public void geenBel(boolean permanent) {
            if (!speelt() && !(permanent && wacht())) return;
            if (speelt()) App.log(s, "RADIO", PauzeBron.geluid(permanent, false));
            s.pausedByFocus = !permanent;
            if (permanent) s.pause(); else s.interrupt();
        }
        @Override public boolean vraag() { return s.requestFocus(); }
        @Override public void volume() { s.applyVolume(); }
        @Override public boolean houdSpelend(boolean log) {
            MediaPlayer p = s.player;
            if (p == null || !"playing".equals(status)) return false;
            try {
                if (p.isPlaying()) return false;
                p.start();
                if (log) App.log(s, "RADIO", "speler stilgezet tijdens bellen: weer gestart");
                return true;
            } catch (Exception e) { return false; }
        }
        @Override public void knoppen() { if (s.fv != null) s.fv.kijk(); }
    }

    /** Een pauze van buiten Tools (PauzeBron), of stoppen: als er gebeld wordt telt die niet als doorspelen aan staat. */
    private void vanBuiten(String a, String bron) {
        boolean speelt = "playing".equals(status) || "connecting".equals(status);
        boolean bellen = bel != null && !alarm && bel.inOproep();
        // Stoppen zonder oproep: alleen de telefoon zelf doet dat misschien voor een oproep die nog niet te zien is
        boolean gewoon = bel == null || alarm || PauzeBron.zelf(bron) || STOP.equals(a) && !bellen && !PauzeBron.telefoon(bron);
        int b = gewoon ? DoorBellen.NEE : bel.buiten(PauzeBron.OOR.equals(bron));
        if (speelt || bellen) App.log(this, "RADIO", PauzeBron.regel(bron, STOP.equals(a), bellen, b));
        if (b == DoorBellen.SPEEL_DOOR) return;
        if (b == DoorBellen.PAUZE) { pausedByFocus = true; interrupt(); return; } // komt er een oproep, dan gaat hij vanzelf verder
        handle(a, null);
    }

    /** Pauze in Tools, de melding of de widget: tijdens bellen in het logboek, om hem van een pauze van buiten te onderscheiden. */
    private void pauzeInTools(String a) {
        if (PAUSE.equals(a) && "playing".equals(status) && bel != null && bel.inOproep()) App.log(this, "RADIO", PauzeBron.regel(PauzeBron.TOOLS, false, true, DoorBellen.NEE));
    }

    /** Een keuze veranderde (DoorBellen.zet): meteen toepassen. */
    void belGewijzigd() {
        if (bel == null || alarm) return;
        if (ducked && DoorBellen.keuze(this).meld) nietZachter();
        bel.gewijzigd();
    }

    /** Wanneer afspelen niet mocht omdat er gebeld wordt (0 = niet); de interface vraagt dan of het toch moet. */
    private static long belVraag() { RadioService s = inst; DoorBellen b = s == null ? null : s.bel; return b == null ? 0 : b.geweigerd; }

    /** Mag het afspelen beginnen of doorgaan: het geluid vragen, behalve als het tijdens een oproep doorspeelt. */
    private boolean focusOk() {
        if (alarm) { belLos(); return requestFocus(); }
        return bel == null ? requestFocus() : bel.start();
    }

    private void belLos() { if (bel != null) bel.los(); }

    /** Het geluid is bezet. Was de radio onderbroken of gepauzeerd, dan blijft hij dat (met zijn buffer); anders een fout. */
    private void bezet() {
        error = "Geluid is nu in gebruik (bijvoorbeeld door een gesprek)";
        if (ts != null && ("interrupted".equals(status) || "paused".equals(status))) {
            h.removeCallbacks(shiftExpire); h.postDelayed(shiftExpire, pauseLimit());
            update();
            if ("paused".equals(status)) detach();
            return;
        }
        status = "error"; stopMeta(); closeShift(); update();
    }

    /** Het geluid terug na een gesprek: verder als we daarvoor onderbroken waren. */
    private void naFocus() {
        if (pausedByFocus) { pausedByFocus = false; if (station != null) { retries = 0; resumeOrStart(); } }
    }

    @Override
    public void onAudioFocusChange(int change) {
        boolean speelt = "playing".equals(status) || "connecting".equals(status);
        if (speelt && !alarm && bel != null && change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && bel.negeerZachter()) return;
        int b = (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) && speelt && !alarm && bel != null
                ? bel.verlies(change == AudioManager.AUDIOFOCUS_LOSS) : DoorBellen.NEE; // doorspelen bij bellen
        if (b == DoorBellen.SPEEL_DOOR) { nietZachter(); return; } // een oude "even zachter" is voorbij; er komt misschien geen GAIN meer
        if (speelt && (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)) App.log(this, "RADIO", PauzeBron.geluid(change == AudioManager.AUDIOFOCUS_LOSS, bel != null && bel.inOproep()));
        if (b == DoorBellen.PAUZE) { pausedByFocus = true; interrupt(); nietZachter(); return; } // mag niet door tijdens deze oproep: onderbreken, daarna verder
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            if (!speelt && !alarm && bel != null && bel.blijftWachten()) return; // onderbroken voor een oproep: daarna gewoon verder
            pausedByFocus = false;
            ducked = false; // er komt geen GAIN meer: niet op 30% blijven hangen
            // Ook als we al "onderbroken" waren (bijv. na een gesprek start je Spotify): echt pauzeren, anders
            // blijven de melding, de wakelock en de wifi-lock eindeloos staan
            // Ook tijdens opnieuw verbinden: anders pakt een geplande nieuwe poging het geluid terug
            if (player != null || "interrupted".equals(status) || "connecting".equals(status)) pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            // Bijvoorbeeld een telefoongesprek: onderbreken maar op de voorgrond blijven, zodat we daarna verder kunnen.
            if ("playing".equals(status) || "connecting".equals(status)) { pausedByFocus = true; interrupt(); nietZachter(); }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            ducked = true;
            applyVolume();
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            boolean verder = bel == null || bel.terug();
            ducked = false;
            applyVolume();
            if (verder) naFocus();
        }
    }

    private void release() {
        if (player != null) { try { player.reset(); player.release(); } catch (Exception ignored) { } player = null; }
    }

    /** De radio begint: een podcast stopt, en een slaaptimer daarvan loopt hier door. */
    private void claim() {
        long other = Player.takeOver(this, Player.RADIO);
        if (other > 0 && sleepAt == 0 && !alarm) { // de wekker laat zich niet door een oude slaaptimer uitzetten
            sleepAt = other;
            sleepTotalMs = other - System.currentTimeMillis(); fadeMin = 1f;
            h.removeCallbacks(sleepRun);
            h.post(sleepRun);
        }
    }

    private void start() {
        release();
        closeShift();
        stopMeta();
        alive = true;
        session.setActive(true);
        error = null;
        stopRing();
        if (!focusOk() && !alarm) { error = "Geluid is nu in gebruik (bijvoorbeeld door een gesprek)"; status = "error"; update(); return; }
        String url;
        try { url = new JSONObject(station).optString("url"); } catch (Exception e) { url = ""; }
        if (url.isEmpty()) { error = "Geen stream-adres"; status = "error"; update(); return; }
        status = "connecting";
        title = "";
        update();
        boolean direct0 = noShiftOnce;
        noShiftOnce = false;
        if (!alarm && !direct0 && Radio.prefs(this).getBoolean("timeshift", true)) {
            int kbps = 0;
            try { kbps = new JSONObject(station).optInt("bitrate"); } catch (Exception ignored) { }
            final Timeshift t = new Timeshift(new java.io.File(getCacheDir(), "radio-" + System.nanoTime() + ".buf"), url, Radio.UA, kbps, bufferGrootte(kbps));
            final String direct = url;
            ts = t;
            t.begin((ok, why) -> h.post(() -> {
                if (ts != t || !alive) { if (ts != t) t.close(); return; }
                if (!"connecting".equals(status)) {
                    // Intussen gepauzeerd of onderbroken (gesprek): niet gaan spelen; de buffer neemt wel op.
                    if (ok) { shiftOn = true; if (pausedPos < 0) pausedPos = t.live(); rateSnap = t.rate(); tick(); }
                    else closeShift();
                    return;
                }
                if (ok) { shiftOn = true; long p0 = Math.max(0, t.live() - LIVE_LAG * (long) t.rate()); startPlayer(t.url(p0), p0); tick(); }
                else { closeShift(); startPlayer(direct, -1); } // formaat dat niet midden in kan beginnen: direct afspelen
            }));
            return;
        }
        startPlayer(url, -1);
    }

    /** Speler starten op een adres; startPos = plek in de buffer (of -1 bij direct afspelen). */
    private void startPlayer(String url, long startPos) {
        release();
        tsStart = Math.max(0, startPos);
        lastPos = startPos;
        pausedPos = -1;
        if (ts != null) rateSnap = ts.rate();
        releaseShiftLocks();
        try {
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(alarm ? AudioAttributes.USAGE_ALARM : DoorBellen.GEBRUIK)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            if (alarm) alarmVol = 0.15f;
            applyVolume(); // wekker zacht beginnen; tijdens het uitfaden van de slaaptimer niet ineens weer vol
            java.util.Map<String, String> hdr = new java.util.HashMap<>();
            hdr.put("User-Agent", Radio.UA);
            p.setDataSource(this, android.net.Uri.parse(url), hdr);
            p.setOnPreparedListener(mp -> {
                if (mp != player) return;
                mp.start();
                releaseAlarmWl();
                if (alarm) ramp(0.15f);
                status = "playing";
                retries = 0;
                update();
                startMeta();
            });
            p.setOnErrorListener((mp, what, extra) -> {
                if (mp != player) return true;
                onStreamError("Zender niet te bereiken (" + what + "/" + extra + ")");
                return true;
            });
            p.setOnCompletionListener(mp -> { if (mp == player) onStreamError("Stream gestopt"); });
            p.prepareAsync();
        } catch (Exception e) {
            onStreamError("Afspelen lukt niet: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** Netwerkhapering: een paar keer opnieuw proberen voordat we opgeven. */
    private void onStreamError(String msg) {
        if (ts != null && shiftOn && !ts.dead && station != null && retries < 3) {
            // Hapering tussen speler en buffer: verder op dezelfde plek (de speler zelf weet die na een fout niet meer).
            final long at = lastPos >= 0 ? lastPos : tsStart;
            lastPos = at;
            release();
            retries++;
            status = "connecting";
            update();
            h.postDelayed(() -> { if (alive && ts != null && "connecting".equals(status)) startPlayer(ts.url(at), at); }, 1500L * retries);
            return;
        }
        if (ts != null && shiftOn) { retries = 0; noShiftOnce = true; } // via de buffer lukt het niet: zender direct proberen
        closeShift();
        release();
        if (station != null && retries < 3) {
            retries++;
            status = "connecting";
            update();
            h.postDelayed(() -> { if (alive && "connecting".equals(status) && station != null) start(); }, 3000L * retries);
            return;
        }
        status = "error";
        error = msg;
        belLos();
        stopMeta();
        if (alarm) { playRing(); return; } // geen internet: dan de gewone wekkertoon
        update();
        detach();
    }

    /** Wekker: in 30 seconden zacht naar vol. */
    private void ramp(float v) {
        MediaPlayer p = player;
        if (p == null || !alarm) return;
        float nv = Math.min(1f, v + 0.05f);
        alarmVol = nv;
        applyVolume();
        if (nv < 1f) h.postDelayed(() -> ramp(nv), 1700);
    }

    private void releaseAlarmWl() {
        if (alarmWl != null) { try { if (alarmWl.isHeld()) alarmWl.release(); } catch (Exception ignored) { } alarmWl = null; }
    }

    private void playRing() {
        releaseAlarmWl();
        h.postDelayed(this::stopAll, 10 * 60_000L); // wekkertoon stopt vanzelf na 10 minuten
        try {
            android.net.Uri u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
            if (u == null) u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE);
            ring = android.media.RingtoneManager.getRingtone(this, u);
            if (ring != null) {
                ring.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
                ring.setLooping(true);
                ring.play();
            }
        } catch (Exception ignored) { }
        error = "Geen verbinding met de zender; wekkertoon";
        status = "playing";
        update();
    }

    private void stopRing() {
        if (ring != null) { try { ring.stop(); } catch (Exception ignored) { } ring = null; }
    }

    /** Onderbreken voor een gesprek: speler weg, service blijft op de voorgrond. */
    private void interrupt() {
        stopRing();
        if (ts != null) {
            if (shiftOn) pausedPos = curPos();
            holdShiftLocks();
            h.removeCallbacks(shiftExpire);
            h.postDelayed(shiftExpire, pauseLimit());
        }
        release();
        stopMeta();
        status = "interrupted";
        h.removeCallbacks(interruptExpire);
        h.postDelayed(interruptExpire, 45 * 60_000L);
        update();
    }

    /** Onderbroken en na 45 minuten nog steeds niet terug (geen geluid meer teruggekregen): gewoon pauzeren. */
    private final Runnable interruptExpire = () -> { if ("interrupted".equals(status)) { pausedByFocus = false; pause(); } };

    /** Pauze door de gebruiker: de melding blijft staan, de service mag weg. */
    private void pause() {
        PodcastService.volumeVerslag(this); // wat de volumeknoppen deden (alleen aantallen en vaste letters)
        stopRing();
        stopMeta();
        if (ts != null && !ts.dead) {
            // Met buffer: de radio loopt op de achtergrond door; verder gaan kan straks precies hier.
            if (shiftOn) pausedPos = curPos();
            release();
            belLos(); // gepauzeerd (door Rene, de slaaptimer of een andere app): niets meer te volgen
            status = "paused";
            holdShiftLocks();
            h.removeCallbacks(shiftExpire);
            h.postDelayed(shiftExpire, pauseLimit());
            update();
            return;
        }
        release();
        belLos();
        if (station != null) status = "paused";
        update();
        detach();
    }

    /** Na een uur pauze (of zodra de buffer vol is) stopt de buffer (scheelt data); daarna begint afspelen gewoon live. */
    private final Runnable shiftExpire = () -> {
        if ("paused".equals(status)) { closeShift(); update(); detach(); }
        else if ("interrupted".equals(status)) { belLos(); closeShift(); pausedByFocus = false; status = "paused"; update(); detach(); }
    };

    /** Zo lang mag pauzeren met buffer duren: een uur, of korter als de buffer eerder vol is. */
    private long pauseLimit() {
        Timeshift t = ts;
        long buf = t == null ? 3600 : Math.max(300, t.seconds());
        return Math.min(3600, buf) * 1000L;
    }

    private void holdShiftLocks() {
        try {
            if (shiftWl == null) {
                shiftWl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "renestools:radiobuffer");
                shiftWl.acquire(61 * 60_000L);
            }
            if (shiftWifi == null) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) { shiftWifi = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "renestools:radiobuffer"); shiftWifi.acquire(); }
            }
        } catch (Exception ignored) { }
    }

    private void releaseShiftLocks() {
        try { if (shiftWl != null && shiftWl.isHeld()) shiftWl.release(); } catch (Exception ignored) { }
        shiftWl = null;
        try { if (shiftWifi != null && shiftWifi.isHeld()) shiftWifi.release(); } catch (Exception ignored) { }
        shiftWifi = null;
    }

    /** Verder na pauze of onderbreking: uit de buffer als die er is, anders opnieuw verbinden. */
    private void resumeOrStart() {
        if (("playing".equals(status) || "connecting".equals(status)) && player != null) return; // speelt al
        h.removeCallbacks(shiftExpire);
        // Ook als de opname intussen gestopt is (bijv. geen netwerk): wat in de buffer zit, kan nog afgespeeld worden.
        if (ts != null && shiftOn && pausedPos >= 0) {
            if (!focusOk()) { bezet(); return; }
            session.setActive(true);
            seekShift(pausedPos);
        } else start();
    }

    /** Huidige plek in de buffer. */
    private long curPos() {
        Timeshift t = ts;
        if (t == null) return -1;
        if (pausedPos >= 0) return pausedPos;
        MediaPlayer p = player;
        if (p == null || !"playing".equals(status)) return lastPos >= 0 ? lastPos : tsStart;
        long ms = 0;
        try { ms = p.getCurrentPosition(); } catch (Exception ignored) { }
        return Math.min(t.live(), tsStart + ms * rateSnap / 1000);
    }

    private long clampShift(long pos) {
        Timeshift t = ts;
        if (t == null) return pos;
        long live = t.live(), lag = LIVE_LAG * (long) rateSnap;
        pos = Math.max(t.oldest(), Math.min(pos, live));
        if (live - pos < lag + 2L * rateSnap) pos = Math.max(t.oldest(), live - lag); // (bijna) live = live, met een voorraadje
        return pos;
    }

    /** Naar een plek in de buffer springen (begrensd tussen het oudste en live). */
    private void seekShift(long pos) {
        Timeshift t = ts;
        if (t == null) return;
        pos = clampShift(pos);
        if (!focusOk()) { bezet(); return; }
        error = null;
        session.setActive(true);
        h.removeCallbacks(shiftExpire);
        stopRing();
        status = "connecting";
        update();
        startPlayer(t.url(pos), pos);
    }

    private void closeShift() {
        if (ts != null) { final Timeshift t = ts; ts = null; new Thread(App.veilig(t::close), "timeshift-close").start(); }
        shiftOn = false; shiftBehind = 0; shiftBack = 0; pausedPos = -1; lastPos = -1;
        h.removeCallbacks(tickRun);
        h.removeCallbacks(shiftExpire);
        releaseShiftLocks();
    }

    private final Runnable tickRun = this::tick;

    /** Elke seconde: hoever achter live en hoever terug kan nog (voor de interface en de melding). */
    private void tick() {
        h.removeCallbacks(tickRun);
        Timeshift t = ts;
        if (t == null || !alive) { shiftOn = false; return; }
        long cur = curPos(), r = Math.max(1, rateSnap);
        if ("playing".equals(status)) lastPos = cur;
        int before = shiftBehind;
        shiftBehind = (int) Math.max(0, (t.live() - cur) / r);
        shiftBack = (int) Math.max(0, (cur - t.oldest()) / r);
        boolean was = before > LIVE_LAG + 2, now = shiftBehind > LIVE_LAG + 2;
        if ("playing".equals(status) && (was != now || (now && before / 10 != shiftBehind / 10))) update();
        h.postDelayed(tickRun, 1000);
    }

    private void detach() {
        if (foreground) { stopForeground(STOP_FOREGROUND_DETACH); foreground = false; }
    }

    private void stopAll() {
        PodcastService.volumeVerslag(this);
        stopRing();
        releaseAlarmWl();
        alarm = false;
        try {
            session.setPlaybackState(new PlaybackState.Builder().setActions(ACTIONS)
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        } catch (Exception ignored) { }
        alive = false;
        stopMeta();
        pausedByFocus = false;
        h.removeCallbacksAndMessages(null);
        closeShift();
        release();
        if (bel != null) bel.stop(); // na het loslaten: niet nog even op vol volume
        abandonFocus();
        status = "stopped";
        title = "";
        sleepAt = 0;
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIF_ID);
        Player.changed(this);
        stopSelf(lastStartId); // een PLAY die intussen binnenkwam, houdt de service in leven
    }

    /** Leest elke 20 seconden wat er nu speelt (als de zender dat meestuurt); de uitkomst gaat naar de hoofdthread. */
    void startMeta() {
        if (metaThread != null && metaThread.isAlive()) return; // nog dezelfde zender (stopMeta maakt hem los)
        final int beurt = ++metaBeurt;
        final String url;
        try { url = new JSONObject(station).optString("url"); } catch (Exception e) { return; }
        metaThread = new Thread(App.veilig(() -> {
            while (beurt == metaBeurt) {
                JSONObject in = Radio.streamInfo(url);
                h.post(() -> metaBinnen(beurt, in));
                try { Thread.sleep(20_000); } catch (InterruptedException e) { break; }
            }
        }), "radio-meta");
        metaThread.start();
    }

    /** Een andere zender, pauze of stoppen: niet meer lezen, en een antwoord dat nog onderweg is telt niet meer. */
    void stopMeta() {
        metaBeurt++;
        if (metaThread != null) { metaThread.interrupt(); metaThread = null; }
    }

    private void metaBinnen(int beurt, JSONObject in) {
        if (beurt != metaBeurt || !alive) return;
        info = in.toString();
        String t = in.optString("title");
        if (t.equals(title)) return;
        title = t;
        if (!t.isEmpty()) synchronized (recent) {
            if (recent.isEmpty() || !recent.getFirst()[1].equals(t)) recent.addFirst(new String[]{String.valueOf(System.currentTimeMillis()), t});
            while (recent.size() > 20) recent.removeLast();
        }
        update();
    }

    private void update() {
        if (!alive || inst != this) return;
        if (fv != null) fv.actief(!alarm); // de wekker: gewoon het volume van Android
        String name = "Radio";
        try { name = new JSONObject(station).optString("name", "Radio"); } catch (Exception ignored) { }
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title.isEmpty() ? name : title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, name).build());
        int st = "playing".equals(status) ? PlaybackState.STATE_PLAYING : "connecting".equals(status) ? PlaybackState.STATE_BUFFERING
                : "paused".equals(status) || "interrupted".equals(status) ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_STOPPED;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(shiftOn ? ACTIONS : ACTIONS & ~(PlaybackState.ACTION_REWIND | PlaybackState.ACTION_FAST_FORWARD))
                .setState(st, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        if (!"stopped".equals(status))
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, Taal.n(this, notif()));
        Player.changed(this);
    }

    private PendingIntent action(String a, int code) {
        Intent i = new Intent(this, RadioService.class).setAction(a).putExtra("k", secret(this));
        if (RESUME.equals(a)) return PendingIntent.getForegroundService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification notif() {
        String name = "Radio";
        try { name = new JSONObject(station).optString("name", "Radio"); } catch (Exception ignored) { }
        // Vaste tekst hier al in de taal van de app; zender en titel zijn gegevens (Taal.keep hieronder)
        String text = "connecting".equals(status) ? Taal.t(this, "Verbinden…") : "error".equals(status) ? (error == null ? Taal.t(this, "Fout") : Taal.tx(this, error))
                : "paused".equals(status) ? Taal.t(this, ts != null ? "Gepauzeerd · gaat straks verder waar je was" : "Gepauzeerd")
                : "interrupted".equals(status) ? Taal.t(this, "Onderbroken, gaat zo verder")
                : ts != null && shiftBehind > LIVE_LAG + 2 ? Taal.t(this, "{tijd} achter live", "tijd", behindText(shiftBehind)) // de ICY-titel is die van live: niet tonen
                : (title.isEmpty() ? "Live" : title);
        if (alarm) text = Taal.t(this, "⏰ Wekker") + " · " + text;
        if (sleepAt > 0) text += " · " + Taal.t(this, "stopt om {tijd}", "tijd", Regio.time(this, sleepAt));
        Notification.Builder b = new Notification.Builder(this, NotifCenter.ch(this, CHANNEL));
        boolean playing = "playing".equals(status) || "connecting".equals(status) || "interrupted".equals(status);
        boolean shift = ts != null && shiftOn && !alarm && !"error".equals(status);
        Intent open = new Intent(this, MainActivity.class).putExtra("open", "radio").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Taal.keep(b, Notification.EXTRA_TITLE, Notification.EXTRA_TEXT);
        b.setSmallIcon(R.drawable.ic_radio).setContentTitle(name).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, 22, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(action(STOP, 33))
                .setOngoing(playing || shift).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC);
        if (shift) b.addAction(new Notification.Action.Builder(null, "−30 s", action(REW, 35)).build());
        b.addAction(alarm ? new Notification.Action.Builder(null, "Snooze 10 min", action(SNOOZE, 34)).build()
                        : new Notification.Action.Builder(null, playing ? "Pauze" : "Afspelen", action(playing ? PAUSE : RESUME, 31)).build())
                .addAction(new Notification.Action.Builder(null, "Stoppen", action(STOP, 32)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(shift ? new int[]{0, 1, 2} : new int[]{0, 1}));
        return b.build();
    }

    static String behindText(int s) { return s >= 3600 ? (s / 3600) + ":" + String.format(java.util.Locale.US, "%02d:%02d", s / 60 % 60, s % 60) : (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60); }

    static void createChannel(Context c) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, Taal.t(c, "Radio"), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
    }

    @Override
    public void onDestroy() {
        stopRing();
        releaseAlarmWl();
        alive = false;
        stopMeta();
        if (inst == this) inst = null;
        h.removeCallbacksAndMessages(null);
        closeShift();
        release();
        abandonFocus();
        try { unregisterReceiver(noisy); } catch (Exception ignored) { }
        try { fv.los(); } catch (Throwable ignored) { }
        session.release();
        if ("interrupted".equals(status) || "connecting".equals(status) || "playing".equals(status)) status = "paused";
        if (!"error".equals(status) && !"paused".equals(status)) status = "stopped";
        Player.changed(this);
        super.onDestroy();
    }
}
