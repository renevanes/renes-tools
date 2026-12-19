package nl.rene.tools;

import nl.rene.kern.Taal;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.net.ConnectivityManager;
import android.net.DnsResolver;
import android.net.Network;
import android.net.VpnService;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.system.OsConstants;

import org.json.JSONObject;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * De Servercontrole als "tunnel" van {@link VpnSvc} (Android 10+): een lokale VPN met alleen het nep-adres van de
 * DNS-server ({@link DnsWacht#DNS_ADRES}). Elke opzoekvraag van een app komt hier binnen; Tools noteert welke app welke naam
 * opzoekt (Android zegt bij welke app de vraag hoort) en stuurt de vraag ongewijzigd door via het gewone netwerk
 * ({@link DnsResolver#rawQuery}, dus ook via Privé-DNS van dat netwerk). Het antwoord gaat terug naar de app. Ander
 * verkeer gaat buiten de VPN om. Daarnaast houdt hij bij wanneer de microfoon en camera in gebruik zijn (Android zegt
 * dat het gebeurt, niet door welke app). Alles blijft op de telefoon.
 *
 * Vangnet (wens van Rene): lukt het doorsturen een tijd niet terwijl er wel een netwerk met internet is, lukt de proef
 * bij het aanzetten niet, of stopt het lezen, dan zet Tools de Servercontrole uit ({@link DnsWacht#vangnet}), zodat
 * internet weer gewoon werkt. Tijdslimieten, de proef en het bijhouden lopen op een eigen draad ({@code wacht}), niet op
 * de hoofddraad van Tools: hapert die, dan krijgen apps toch na {@link DnsWacht#VRAAG_MS} antwoord en werkt het vangnet.
 * Alleen het wachten op het antwoord van het netwerk loopt via de hoofddraad (zo werkt {@link DnsResolver}); de
 * verwerking daarvan gaat naar de eigen draad ({@code uitvoer}).
 * Het doorsturen zelf wacht nooit op een slot: wat er opgezocht werd, gaat via een wachtrij naar het logboek.
 */
@TargetApi(29)
final class DnsWachtTunnel implements VpnBackend {
    private final VpnSvc s;
    private final int gen;
    private volatile WgDevice.Tun tun;
    private volatile boolean loopt;
    private Thread lezer;
    private HandlerThread wachtDraad;
    private volatile Handler h; // de eigen draad: tijdslimieten, proef, logboek, microfoon en camera
    private final ConcurrentLinkedQueue<String[]> gezien = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inRij = new AtomicInteger();
    private volatile DnsWacht.Logboek lb;

    static volatile DnsWachtTunnel actief;
    static volatile long vragen, fouten, laatsteOk, begonnen;
    private volatile int foutenRij;
    private volatile long opgebouwd;

    DnsWachtTunnel(VpnSvc s, int gen) { this.s = s; this.gen = gen; }

    @Override public String tunnelId() { return DnsWacht.ID; }
    @Override public String name() { return Taal.t(s, "Servercontrole"); }
    @Override public String kind() { return "DNS"; }
    @Override public long timeoutMs() { return 8_000; }
    @Override public boolean fatal() { return false; }
    @Override public boolean healthy() { return loopt; }
    @Override public long lastOkWall() { return opgebouwd; }
    @Override public long rx() { return vragen; }
    @Override public long tx() { return fouten; }
    @Override public String endpoint() { return ""; }
    @Override public String error() { return null; }
    @Override public void networkChanged() { foutenRij = 0; begonnen = System.currentTimeMillis(); } // een nieuw netwerk: opnieuw kansen geven

    // ---------------------------------------------------------------- opslag (gedeeld met de brug, zelfde proces)

    private static DnsWacht.Logboek log;
    private static DnsWacht.Gebruik gebruik;
    private static long bewaard;

    static synchronized DnsWacht.Logboek logboek(Context c) {
        if (log == null) {
            log = DnsWacht.Logboek.uit(leesJson(new File(BeveiligingScan.map(c), "dns.json")));
            log.ruim(System.currentTimeMillis(), DnsWacht.BEWAAR_MS);
        }
        return log;
    }

    static synchronized DnsWacht.Gebruik gebruik(Context c) {
        if (gebruik == null) {
            gebruik = DnsWacht.Gebruik.uit(leesJson(new File(BeveiligingScan.map(c), "gebruik.json")));
            gebruik.ruim(System.currentTimeMillis());
        }
        return gebruik;
    }

    private static JSONObject leesJson(File f) {
        if (!f.isFile() || f.length() > 8_000_000) return null;
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            return new JSONObject(new String(Facturen.lees(in, 8_000_000), java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable t) { return null; }
    }

    private static final Object BEWAREN = new Object();

    /** Wat veranderde naar schijf (op een eigen draad aanroepen). Het slot van het logboek alleen kort, voor een kopie. */
    static void bewaar(Context c) {
        synchronized (BEWAREN) {
            try {
                DnsWacht.Logboek l; DnsWacht.Gebruik g;
                synchronized (DnsWachtTunnel.class) { l = log; g = gebruik; }
                File map = BeveiligingScan.map(c);
                long nu = System.currentTimeMillis();
                if (l != null) {
                    l.ruim(nu, DnsWacht.BEWAAR_MS);
                    DnsWacht.Logboek k = null;
                    synchronized (l) { if (l.veranderd) { k = l.kopie(); l.veranderd = false; } }
                    if (k != null) schrijf(new File(map, "dns.json"), k.json());
                }
                if (g != null) {
                    g.ruim(nu);
                    JSONObject j = null;
                    synchronized (g) { if (g.veranderd) { j = g.json(); g.veranderd = false; } }
                    if (j != null) schrijf(new File(map, "gebruik.json"), j);
                }
                bewaard = nu;
            } catch (Throwable t) { App.log(c, "VEILIG", "servercontrole: bewaren mislukt (" + t.getClass().getSimpleName() + ")"); }
        }
    }

    private static void schrijf(File f, JSONObject o) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) { out.write(o.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new java.io.IOException("hernoemen"); }
    }

    // ---------------------------------------------------------------- starten en stoppen

    @Override
    public void start() throws Exception {
        VpnService.Builder b = s.builder(Taal.t(s, "Servercontrole"));
        b.setMtu(DnsWacht.MTU);
        b.addAddress(InetAddress.getByAddress(DnsWacht.TUN_ADRES), 32);
        b.addDnsServer(InetAddress.getByAddress(DnsWacht.DNS_ADRES));
        b.addRoute(InetAddress.getByAddress(DnsWacht.DNS_ADRES), 32); // alleen dit ene adres gaat door de VPN
        b.allowFamily(OsConstants.AF_INET6); // IPv6 gewoon buitenom (zonder dit blokkeert Android het)
        // Betaald of niet: de builder zet setMetered(false), dan volgt het het gewone netwerk (nooit true: dan geldt
        // elke wifi als betaald en wachten updates en taken "alleen via wifi" op de hele telefoon).
        lb = logboek(s); gebruik(s);
        wachtDraad = new HandlerThread("vpn-dns-wacht");
        wachtDraad.start();
        h = new Handler(wachtDraad.getLooper());
        WgDevice.Tun t;
        try { t = s.establish(b, gen); }
        catch (Exception e) { wachtDraad.quit(); throw e; }
        tun = t;
        loopt = true;
        opgebouwd = System.currentTimeMillis();
        begonnen = opgebouwd; foutenRij = 0; vragen = 0; fouten = 0; laatsteOk = 0;
        actief = this;
        DnsWacht.prefs(s).edit().putBoolean("draait", true).apply();
        lezer = new Thread(App.veilig(this::lees), "vpn-dns");
        lezer.start();
        h.post(this::luisterApparaten);
        h.post(this::proef);
        s.onEvent("connected");
        App.log(s, "VEILIG", "servercontrole aan");
    }

    /**
     * Proef bij het aanzetten: één gewone vraag via het netwerk. Is er binnen {@link DnsWacht#PROEF_MS} geen enkele
     * vraag gelukt terwijl er een netwerk met internet is, dan meteen weer uit (het vangnet).
     */
    private void proef() {
        if (!loopt) return;
        final long start = System.currentTimeMillis();
        final AtomicBoolean gelukt = new AtomicBoolean(false);
        try {
            Network net = s.onderNetwerk();
            if (net != null) {
                byte[] v = DnsWacht.proefVraag(0x5a17, DnsWacht.PROEF_NAAM);
                DnsResolver.getInstance().rawQuery(net, v, DnsResolver.FLAG_EMPTY, uitvoer, new CancellationSignal(), new Proef(gelukt));
            }
        } catch (Throwable ignored) { }
        h.postDelayed(() -> {
            if (!loopt || gelukt.get() || laatsteOk >= start || !s.onderMetInternet()) return;
            App.log(s, "VEILIG", "servercontrole: proef lukte niet");
            s.dnsVangnet("proef");
        }, DnsWacht.PROEF_MS);
    }

    static final class Proef implements DnsResolver.Callback<byte[]> {
        private final AtomicBoolean gelukt;
        Proef(AtomicBoolean gelukt) { this.gelukt = gelukt; }
        @Override public void onAnswer(byte[] antwoord, int rcode) { if (antwoord != null && antwoord.length >= 12) { gelukt.set(true); laatsteOk = System.currentTimeMillis(); } }
        @Override public void onError(DnsResolver.DnsException e) { }
    }

    @Override
    public void stop() {
        if (!loopt && actief != this) return;
        loopt = false;
        if (actief == this) actief = null;
        final Handler wh = h;
        final HandlerThread wd = wachtDraad;
        try { DnsWacht.prefs(s).edit().putBoolean("draait", false).apply(); } catch (Throwable ignored) { }
        // Eerst de laatste namen naar het logboek (op de eigen draad), daarna pas bewaren
        final Runnable bewaarNu = () -> new Thread(App.veilig(() -> {
            try { gebruik(s).sluitAlles(System.currentTimeMillis()); } catch (Throwable ignored) { }
            bewaar(s);
        }), "vpn-dns-bewaar").start();
        if (wh != null && wh.post(() -> { stopLuisteren(); verwerkGezien(); bewaarNu.run(); })) { if (wd != null) wd.quitSafely(); }
        else { if (wd != null) wd.quitSafely(); bewaarNu.run(); }
        App.log(s, "VEILIG", "servercontrole uit");
    }

    // ---------------------------------------------------------------- vragen lezen en doorsturen

    private final Map<Integer, String> appVan = new HashMap<>();
    /**
     * Android luistert zelf op de hoofddraad naar het antwoord van {@link DnsResolver#rawQuery}; wat er daarna gebeurt
     * (terugschrijven, een fout tellen, het vangnet) zet deze uitvoerder over naar de eigen draad, zodat de hoofddraad van
     * Tools daar zo kort mogelijk mee bezig is.
     */
    private final Executor uitvoer = r -> { Handler x = h; if (x == null || !x.post(r)) r.run(); }; // gestopt: toch uitvoeren (Android sluit dan de socket)

    /**
     * Leest de vragen. Stopt dit terwijl de Servercontrole nog aan hoort te staan (een fout, het einde van de tunnel),
     * dan meteen het vangnet: anders zouden alle vragen van de telefoon in het niets verdwijnen.
     */
    private void lees() {
        byte[] buf = new byte[DnsWacht.MTU + 100], weiger = new byte[40];
        String waarom = "lezen";
        try {
            while (loopt) {
                WgDevice.Tun t = tun;
                if (t == null) break;
                int n = t.read(buf);
                if (n < 0) break; // einde van de tunnel
                if (n == 0) continue;
                DnsWacht.Vraag v = DnsWacht.lees(buf, n);
                if (v == null) { // geen opzoekvraag via UDP: een TCP-poging meteen weigeren, de rest negeren
                    int w = DnsWacht.tcpWeiger(buf, n, weiger);
                    if (w > 0) try { t.write(weiger, 0, w); } catch (Throwable ignored) { }
                    continue;
                }
                vragen++;
                if (v.naam != null && !DnsWacht.overslaan(v.naam)) {
                    String app = app(v);
                    if (app != null) {
                        if (inRij.incrementAndGet() <= 5000) gezien.add(new String[]{app, v.naam, Long.toString(System.currentTimeMillis())});
                        else inRij.decrementAndGet(); // vol: deze naam valt weg, de ruimte blijft
                    }
                }
                byte[] vraag = new byte[v.dnsLen];
                System.arraycopy(buf, v.dnsVan, vraag, 0, v.dnsLen);
                stuur(v, vraag);
            }
        } catch (Throwable e) {
            waarom = "fout";
            if (loopt) App.log(s, "VEILIG", "servercontrole: lezen gestopt (" + e.getClass().getSimpleName() + ")");
        }
        if (loopt && actief == this) s.dnsVangnet(waarom); // kan van elke draad
    }

    /** Wat er opgezocht werd naar het logboek (op de eigen draad; het doorsturen wacht hier nooit op). */
    private void verwerkGezien() {
        gepland.set(false);
        DnsWacht.Logboek l = lb;
        String[] r;
        while ((r = gezien.poll()) != null) {
            inRij.decrementAndGet();
            if (l != null) try { l.zie(r[0], r[1], Long.parseLong(r[2])); } catch (Throwable ignored) { }
        }
        if (System.currentTimeMillis() - bewaard > 5 * 60_000L) {
            bewaard = System.currentTimeMillis();
            new Thread(App.veilig(() -> bewaar(s)), "vpn-dns-bewaar").start();
        }
    }

    private final Runnable verwerk = this::verwerkGezien;
    private final AtomicBoolean gepland = new AtomicBoolean(false);

    /** Bij welke app hoort de vraag? Pakketnaam, "android" voor het systeem, null als Android het niet zegt. */
    private String app(DnsWacht.Vraag v) {
        try {
            ConnectivityManager cm = s.getSystemService(ConnectivityManager.class);
            int uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP,
                    new InetSocketAddress(InetAddress.getByAddress(v.bron), v.bronPoort), new InetSocketAddress(InetAddress.getByAddress(v.doel), v.doelPoort));
            if (uid < 0) return null;
            if (uid < 10_000) return "android";
            String p = appVan.get(uid);
            if (p == null) {
                String[] pk = s.getPackageManager().getPackagesForUid(uid);
                p = pk == null || pk.length == 0 ? "uid:" + uid : pk[0];
                if (appVan.size() > 2000) appVan.clear();
                appVan.put(uid, p);
            }
            return p;
        } catch (Throwable t) { return null; }
    }

    private void stuur(DnsWacht.Vraag v, byte[] vraag) {
        Handler wh = h;
        if (wh != null && !gezien.isEmpty() && gepland.compareAndSet(false, true)) wh.postDelayed(verwerk, 2_000); // eens per 2 s, niet steeds opschuiven
        Network net = s.onderNetwerk();
        if (net == null || wh == null) { schrijfTerug(v, DnsWacht.mislukt(vraag, vraag.length)); return; } // geen netwerk: telt niet als fout
        final AtomicBoolean klaar = new AtomicBoolean(false);
        final CancellationSignal stop = new CancellationSignal();
        wh.postDelayed(() -> { if (klaar.compareAndSet(false, true)) { try { stop.cancel(); } catch (Throwable ignored) { } mislukt(v, vraag, true); } }, DnsWacht.VRAAG_MS);
        try {
            DnsResolver.getInstance().rawQuery(net, vraag, DnsResolver.FLAG_EMPTY, uitvoer, stop, new Antwoord(this, v, vraag, klaar));
        } catch (Throwable t) {
            if (klaar.compareAndSet(false, true)) mislukt(v, vraag, true);
        }
    }

    // (javap toont bij de overbrugmethode van de generieke Callback "<no name>"-parameters: geen anonieme klasse)
    static final class Antwoord implements DnsResolver.Callback<byte[]> {
        private final DnsWachtTunnel t; private final DnsWacht.Vraag v; private final byte[] vraag; private final AtomicBoolean klaar;
        Antwoord(DnsWachtTunnel t, DnsWacht.Vraag v, byte[] vraag, AtomicBoolean klaar) { this.t = t; this.v = v; this.vraag = vraag; this.klaar = klaar; }
        @Override public void onAnswer(byte[] antwoord, int rcode) {
            if (!klaar.compareAndSet(false, true)) return;
            if (antwoord == null || antwoord.length < 12) { t.mislukt(v, vraag, true); return; }
            antwoord[0] = vraag[0]; antwoord[1] = vraag[1]; // het nummer van de vraag van de app
            t.foutenRij = 0; laatsteOk = System.currentTimeMillis();
            t.schrijfTerug(v, antwoord);
        }
        @Override public void onError(DnsResolver.DnsException e) { if (klaar.compareAndSet(false, true)) t.mislukt(v, vraag, true); }
    }

    private void mislukt(DnsWacht.Vraag v, byte[] vraag, boolean tellen) {
        if (!loopt) return; // een laat antwoord van een gestopte tunnel telt niet meer mee
        if (tellen) {
            fouten++; foutenRij++;
            if (foutenRij >= DnsWacht.MAX_FOUTEN && DnsWacht.vangnet(foutenRij, laatsteOk, begonnen, System.currentTimeMillis(), s.onderMetInternet()))
                s.dnsVangnet("opzoeken"); // kan van elke draad
        }
        schrijfTerug(v, DnsWacht.mislukt(vraag, vraag.length));
    }

    private final byte[] uitBuf = new byte[DnsWacht.MTU + 100];

    private void schrijfTerug(DnsWacht.Vraag v, byte[] dns) {
        WgDevice.Tun t = tun;
        if (t == null || dns == null || !loopt) return;
        try {
            synchronized (uitBuf) {
                int n = DnsWacht.antwoord(v, dns, dns.length, uitBuf);
                if (n > 0) t.write(uitBuf, 0, n);
            }
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- microfoon en camera (alleen een overzicht)

    private AudioManager.AudioRecordingCallback micCb;
    private CameraManager.AvailabilityCallback camCb;
    private boolean micAan;
    private final java.util.Set<String> camBezig = new java.util.HashSet<>();

    static final class Mic extends AudioManager.AudioRecordingCallback {
        private final DnsWachtTunnel t;
        Mic(DnsWachtTunnel t) { this.t = t; }
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) { t.micStand(configs != null && !configs.isEmpty()); }
    }

    static final class Cam extends CameraManager.AvailabilityCallback {
        private final DnsWachtTunnel t;
        Cam(DnsWachtTunnel t) { this.t = t; }
        @Override public void onCameraUnavailable(String id) { t.camStand(id, true); }
        @Override public void onCameraAvailable(String id) { t.camStand(id, false); }
    }

    private void luisterApparaten() {
        if (!loopt) return;
        try {
            AudioManager am = s.getSystemService(AudioManager.class);
            micCb = new Mic(this);
            am.registerAudioRecordingCallback(micCb, h);
            List<AudioRecordingConfiguration> nu = am.getActiveRecordingConfigurations();
            micStand(nu != null && !nu.isEmpty());
        } catch (Throwable t) { micCb = null; }
        try {
            CameraManager cm = s.getSystemService(CameraManager.class);
            camCb = new Cam(this);
            cm.registerAvailabilityCallback(camCb, h); // meldt meteen elke camera die vrij is: dat verandert niets
        } catch (Throwable t) { camCb = null; }
    }

    private void stopLuisteren() {
        try { if (micCb != null) s.getSystemService(AudioManager.class).unregisterAudioRecordingCallback(micCb); } catch (Throwable ignored) { }
        try { if (camCb != null) s.getSystemService(CameraManager.class).unregisterAvailabilityCallback(camCb); } catch (Throwable ignored) { }
        micCb = null; camCb = null; micAan = false; camBezig.clear();
    }

    private void micStand(boolean aan) {
        if (aan == micAan || !loopt) return;
        micAan = aan;
        try {
            if (aan) { JSONObject r = gebruik(s).begin("mic", System.currentTimeMillis(), schermAan(), gesprek(), inBeeld()); if (toolsNeemtOp()) r.put("tools", true); }
            else gebruik(s).eind("mic", System.currentTimeMillis());
        } catch (Throwable ignored) { }
    }

    private void camStand(String id, boolean bezig) {
        if (!loopt) return;
        boolean was = !camBezig.isEmpty();
        if (bezig) camBezig.add(id); else camBezig.remove(id);
        boolean nu = !camBezig.isEmpty();
        if (nu == was) return;
        try {
            if (nu) gebruik(s).begin("camera", System.currentTimeMillis(), schermAan(), gesprek(), inBeeld());
            else gebruik(s).eind("camera", System.currentTimeMillis());
        } catch (Throwable ignored) { }
    }

    /** Neemt Tools zelf op (Slaappraat, gesprekken opnemen)? Dan hoort het gebruik bij Tools, niet bij een andere app. */
    private boolean toolsNeemtOp() {
        try {
            android.app.ActivityManager am = s.getSystemService(android.app.ActivityManager.class);
            for (android.app.ActivityManager.RunningServiceInfo i : am.getRunningServices(50)) {
                if (i.service == null || !s.getPackageName().equals(i.service.getPackageName())) continue;
                String k = i.service.getClassName();
                if (k.endsWith(".SleepService") || k.endsWith(".CallRecorderService")) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private boolean schermAan() {
        try { PowerManager pm = s.getSystemService(PowerManager.class); return pm == null || pm.isInteractive(); } catch (Throwable t) { return true; }
    }

    private boolean gesprek() {
        try {
            int m = s.getSystemService(AudioManager.class).getMode();
            return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE;
        } catch (Throwable t) { return false; }
    }

    /** De app die op dat moment in beeld was (met Toegang tot gebruik), anders "". */
    private String inBeeld() {
        try {
            if (!schermAan() || !GebruikStore.usageAccess(s)) return "";
            android.app.usage.UsageStatsManager um = s.getSystemService(android.app.usage.UsageStatsManager.class);
            long nu = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = um.queryEvents(nu - 10 * 60_000L, nu + 1000);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            String app = "";
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) app = e.getPackageName();
            }
            return app == null ? "" : app;
        } catch (Throwable t) { return ""; }
    }

    /** Welke app hoort bij een pakketnaam (voor het scherm). */
    static String label(Context c, String pkg) {
        if ("android".equals(pkg)) return Taal.t(c, "Android zelf");
        if (pkg == null || pkg.startsWith("uid:")) return Taal.t(c, "Onbekende app");
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable t) { return pkg; }
    }
}
