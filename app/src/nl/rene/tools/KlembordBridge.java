package nl.rene.tools;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

/**
 * Brug voor Klembord delen (Android.klembord…): tekst uitwisselen met een browser op een ander apparaat, eind-tot-eind
 * versleuteld met de sleutel uit de QR-code van de pagina (Klembord). Via de doorgeefdienst (ntfy.sh, alleen versleutelde
 * stukken, zonder opslag bij de dienst: cache=no) leest en schrijft Java zelf; rechtstreeks (WebRTC) loopt de verbinding in
 * de interface en geeft die alleen versleutelde stukken door (klembordIn, onKlembordUit). De sleutel en de teksten staan
 * alleen in het geheugen en zijn weg als de sessie stopt (zelf, verlopen, de andere kant, scherm verlaten).
 * Logsoort KLEMBORD alleen vaste woorden en aantallen. Niet in de Play-versie.
 */
public class KlembordBridge extends FeatureBridge {
    KlembordBridge(MainActivity act) { super(act); }

    static final int[] MINUTEN = {5, 10, 15, 30, 60};
    static final int[] WIS = {0, 30, 60, 120, 300};
    static final int MAX_LIJST = 20;

    /** Er is hooguit één sessie; de interface die als laatste iets vroeg krijgt de berichten. */
    static volatile Sessie S;
    /** De interface die als laatste iets vroeg (zwak: een oud venster blijft niet hangen). */
    static volatile java.lang.ref.WeakReference<MainActivity> doelRef = new java.lang.ref.WeakReference<>(null);
    static MainActivity doel() { return doelRef.get(); }
    private void zetDoel() { doelRef = new java.lang.ref.WeakReference<>(a); }
    private static Handler h;
    /** Pas bij gebruik (niet bij het laden van de klasse: de JVM-tests laden de brugketen zonder Android). */
    private static synchronized Handler h() { if (h == null) h = new Handler(Looper.getMainLooper()); return h; }
    private static final Object WIS_TOKEN = new Object();
    private static long gekopieerd;

    static final class Sessie {
        final Klembord.Koppel k;
        final String onderwerp;
        final long tot;
        /** Begin (wandklok, voor oude berichten) en einde (elapsedRealtime: loopt ook door als de telefoon slaapt). */
        final long begin = System.currentTimeMillis(), eind;
        final int wisSec;
        final Klembord.Samensteller sam = new Klembord.Samensteller();
        final List<JSONObject> ontvangen = new ArrayList<>(), verstuurd = new ArrayList<>();
        final LinkedBlockingQueue<String> uit = new LinkedBlockingQueue<>();
        volatile boolean actief = true, verbonden, dienstOk, foutGelogd;
        /** Stoppen is begonnen (één keer, ook als de lezer en de interface tegelijk stoppen). */
        boolean stopt;
        /** De pagina's die meededen (een willekeurig id per pagina): meer dan één = een tweede apparaat met de sleutel. */
        final java.util.Set<String> paginas = new java.util.HashSet<>();
        final String controle;
        volatile HttpURLConnection lees;
        Sessie(Klembord.Koppel k, long tot, int wisSec) { this.k = k; this.onderwerp = Klembord.onderwerp(k.sleutel); this.tot = tot; this.eind = SystemClock.elapsedRealtime() + Math.max(0, tot - begin); this.wisSec = wisSec; this.controle = Klembord.controle(k.sleutel); }
    }

    static final int REQ_CAM = 93;

    private boolean mag() { return PlayPolicy.allows(ctx, "klembord"); }

    /** Camera voor de QR-code van de pagina: toestemming vragen; antwoord via onKlembordCamera(true/false). */
    @JavascriptInterface public void klembordCamera() {
        if (!mag()) return;
        a.h.post(() -> {
            if (ctx.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) { a.camAllowed = true; a.js("onKlembordCamera", "true"); return; }
            a.requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAM);
        });
    }

    /** Klaar met scannen: de pagina mag de camera niet meer gebruiken. */
    @JavascriptInterface public void klembordCameraDone() { a.camAllowed = false; }

    /** De code van de pagina die de gewone camera aan Tools gaf (KlembordLinkActivity), één keer: {code, controle} of "".
     *  De controlecode komt vooraf mee: de interface vraagt of de pagina die toont (een andere app kan de link ook openen). */
    @JavascriptInterface public String klembordLinkWacht() {
        String c = KlembordLinkActivity.neemCode();
        if (c.isEmpty() || !mag()) return "";
        try {
            JSONObject r = new JSONObject().put("code", c);
            try { r.put("controle", Klembord.controle(Klembord.lees(c).sleutel)); } catch (Klembord.Fout f) { r.put("fout", f.getMessage()); }
            return r.toString();
        } catch (Exception e) { return ""; }
    }

    /** Mag Tools de link van de pagina openen? {stand: 1 ja, 0 nee, -1 onbekend of Android vraagt het zelf}. */
    @JavascriptInterface public String klembordLinkStand() {
        return "{\"stand\":" + (mag() ? KlembordLinkActivity.stand(ctx) : -1) + "}";
    }

    /** Het scherm van Android waar Rene aanzet dat Tools de link van de pagina opent. */
    @JavascriptInterface public void klembordLinkInstellen() { if (mag()) a.h.post(() -> KlembordLinkActivity.instellen(a)); }

    /** Het adres van de pagina op het klembord (om op de computer te openen). */
    @JavascriptInterface public void klembordAdresKopieer() { if (mag()) kopieer(ctx, Klembord.PAGINA, false, 0); }

    private static int kies(int[] lijst, int v, int std) { for (int x : lijst) if (x == v) return v; return std; }

    @JavascriptInterface public String klembordStaat() {
        zetDoel();
        try {
            JSONObject r = new JSONObject().put("ok", mag()).put("pagina", Klembord.PAGINA).put("dienst", Klembord.DIENST);
            Sessie s = S;
            if (s != null) verloop(s);
            if (s == null || !s.actief) return r.put("actief", false).toString();
            synchronized (s) { // binnen het slot: de lezer en schrijver veranderen de lijsten
                r.put("actief", true).put("modus", s.k.modus).put("dienst", s.k.dienst).put("verbonden", s.verbonden)
                        .put("dienstOk", s.dienstOk).put("over", Math.max(0, s.eind - SystemClock.elapsedRealtime()))
                        .put("controle", s.controle).put("wis", s.wisSec).put("paginas", s.paginas.size())
                        .put("ontvangen", new JSONArray(s.ontvangen)).put("verstuurd", new JSONArray(s.verstuurd));
                return r.toString();
            }
        } catch (Exception e) { return "{\"ok\":false}"; }
    }

    /** De QR-code lezen en de sessie beginnen. {ok, modus, aanbod} of {ok:false, fout: geen-code/versie/ongeldig/kan-niet}. */
    @JavascriptInterface public String klembordStart(String tekst, String opties) {
        zetDoel();
        try {
            if (!mag()) return new JSONObject().put("ok", false).put("fout", "kan-niet").toString();
            Klembord.Koppel k;
            try { k = Klembord.lees(tekst); }
            catch (Klembord.Fout f) { return new JSONObject().put("ok", false).put("fout", f.getMessage()).toString(); }
            JSONObject o = opties == null ? new JSONObject() : new JSONObject(opties);
            int min = kies(MINUTEN, o.optInt("min", 10), 10), wis = kies(WIS, o.optInt("wis", 60), 60);
            stop(false, "nieuwe sessie");
            final Sessie s = new Sessie(k, System.currentTimeMillis() + min * 60_000L, wis);
            S = s;
            h().postAtTime(() -> verloop(s), s, SystemClock.uptimeMillis() + min * 60_000L);
            App.log(ctx, "KLEMBORD", "sessie gestart: " + ("n".equals(k.modus) ? "via dienst" : "rechtstreeks") + ", " + min + " min");
            JSONObject r = new JSONObject().put("ok", true).put("modus", k.modus);
            if ("n".equals(k.modus)) {
                final Context c = ctx.getApplicationContext();
                new Thread(App.veilig(() -> lezer(c, s)), "klembord-lezer").start();
                new Thread(App.veilig(() -> schrijver(c, s)), "klembord-schrijver").start();
            } else r.put("aanbod", k.aanbod);
            return r.toString();
        } catch (Exception e) { return "{\"ok\":false,\"fout\":\"ongeldig\"}"; }
    }

    /** Rechtstreeks: de verbinding in de interface is open (of dicht). */
    @JavascriptInterface public void klembordVerbonden(boolean open) {
        zetDoel();
        Sessie s = S;
        if (s == null || !s.actief || !"d".equals(s.k.modus)) return;
        if (open) stuurEnvelop(s, "hallo", false);
        else if (s.verbonden) { s.verbonden = false; App.log(ctx, "KLEMBORD", "verbinding verbroken"); event("verbroken", null); }
    }

    /** Rechtstreeks: een stuk dat binnenkwam over de verbinding in de interface. */
    @JavascriptInterface public void klembordIn(String stuk) {
        zetDoel();
        Sessie s = S;
        if (s != null && verloop(s)) return;
        if (s != null && s.actief && "d".equals(s.k.modus)) ontvang(ctx, s, stuk);
    }

    /** Tekst versturen; {ok, id} of {ok:false, fout: leeg/te-lang/geen-sessie}. */
    @JavascriptInterface public String klembordStuur(String tekst, boolean gevoelig) {
        zetDoel();
        return stuur(tekst, gevoelig);
    }

    // ----- uit de wachtwoordmanager (GevoeligDoorgeven, #94) -----

    /** Wat de wachtwoordmanager klaarzette (zonder de tekst): {soort, titel, over} of "". */
    @JavascriptInterface public String klembordKlaar() {
        if (!mag()) return "";
        GevoeligDoorgeven.Info i = GevoeligDoorgeven.kijk(GevoeligDoorgeven.KLEMBORD, SystemClock.elapsedRealtime());
        if (i == null) return "";
        try { return new JSONObject().put("soort", i.soort).put("titel", i.titel).put("over", i.over).toString(); }
        catch (Exception e) { return ""; }
    }

    /** Het klaargezette veld als gevoelige tekst versturen; alleen met een verbonden sessie. {ok, id} of
     *  {ok:false, fout: geen-sessie/niet-verbonden/verlopen/te-lang}. Daarna staat er niets meer klaar. */
    @JavascriptInterface public String klembordKlaarStuur() {
        zetDoel();
        try {
            Sessie s = S;
            if (s != null) verloop(s);
            if (!mag() || s == null || !s.actief) return "{\"ok\":false,\"fout\":\"geen-sessie\"}";
            if (!s.verbonden) return "{\"ok\":false,\"fout\":\"niet-verbonden\"}";
            String tekst = GevoeligDoorgeven.neem(GevoeligDoorgeven.KLEMBORD, SystemClock.elapsedRealtime());
            if (tekst == null) return "{\"ok\":false,\"fout\":\"verlopen\"}";
            String r = stuur(tekst, true);
            if (new JSONObject(r).optBoolean("ok")) App.log(ctx, "KLEMBORD", "uit de wachtwoordmanager verstuurd");
            return r;
        } catch (Exception e) { return "{\"ok\":false,\"fout\":\"verlopen\"}"; }
    }

    /** Niet versturen: weg uit het geheugen. */
    @JavascriptInterface public void klembordKlaarWis() { GevoeligDoorgeven.wis(GevoeligDoorgeven.KLEMBORD); }

    private String stuur(String tekst, boolean gevoelig) {
        try {
            Sessie s = S;
            if (s != null) verloop(s);
            if (s == null || !s.actief) return new JSONObject().put("ok", false).put("fout", "geen-sessie").toString();
            if (tekst == null || tekst.isEmpty()) return new JSONObject().put("ok", false).put("fout", "leeg").toString();
            if (tekst.length() > Klembord.MAX_TEKST) return new JSONObject().put("ok", false).put("fout", "te-lang").toString();
            String id = Klembord.nieuwId();
            JSONObject env = Klembord.envelop("tools", "tekst", id).put("tekst", tekst).put("gevoelig", gevoelig);
            synchronized (s) {
                s.verstuurd.add(0, new JSONObject().put("id", id).put("gevoelig", gevoelig).put("lengte", tekst.length())
                        .put("status", "onderweg").put("t", System.currentTimeMillis()));
                while (s.verstuurd.size() > MAX_LIJST) s.verstuurd.remove(s.verstuurd.size() - 1);
            }
            int n = verstuur(s, id, env);
            if (n < 0) {
                synchronized (s) { for (int i = 0; i < s.verstuurd.size(); i++) if (id.equals(s.verstuurd.get(i).optString("id"))) { s.verstuurd.remove(i); break; } }
                return new JSONObject().put("ok", false).put("fout", "te-lang").toString();
            }
            App.log(ctx, "KLEMBORD", "verstuurd: " + n + (n == 1 ? " stuk" : " stukken"));
            return new JSONObject().put("ok", true).put("id", id).toString();
        } catch (Exception e) { return "{\"ok\":false,\"fout\":\"leeg\"}"; }
    }

    /** Een ontvangen tekst op het klembord van de telefoon; gevoelig = zonder voorbeeld en na de ingestelde tijd weer leeg. */
    @JavascriptInterface public boolean klembordKopieer(String id) {
        Sessie s = S;
        if (s == null || id == null || verloop(s)) return false;
        String tekst = null; boolean gevoelig = false;
        synchronized (s) {
            for (JSONObject o : s.ontvangen) if (id.equals(o.optString("id"))) { tekst = o.optString("tekst"); gevoelig = o.optBoolean("gevoelig"); }
        }
        if (tekst == null) return false;
        return kopieer(ctx, tekst, gevoelig, s.wisSec);
    }

    /** Wat nu op het klembord van de telefoon staat (voor Plakken). */
    @JavascriptInterface public String klembordPlak() {
        try {
            ClipboardManager cm = ctx.getSystemService(ClipboardManager.class);
            ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "";
            CharSequence t = cd.getItemAt(0).coerceToText(ctx);
            String s = t == null ? "" : t.toString();
            return s.length() > Klembord.MAX_TEKST ? s.substring(0, Klembord.MAX_TEKST) : s;
        } catch (Exception e) { return ""; }
    }

    /** Stoppen: de andere kant hoort het, sleutel en teksten zijn weg. */
    @JavascriptInterface public void klembordStop() { zetDoel(); stop(true, "zelf"); }

    // ----- de sessie -----

    /**
     * Is de tijd om, dan stopt de sessie (true). De wekker van de handler loopt niet door als de telefoon diep slaapt;
     * daarom kijken ontvangen, versturen en de lezer ook zelf op de klok die wel doorloopt.
     */
    static boolean verloop(Sessie s) {
        if (!s.actief || SystemClock.elapsedRealtime() < s.eind) return !s.actief;
        if (stop(s, true, "verlopen")) event("verlopen", null);
        return true;
    }

    static void stop(boolean zeg, String reden) { stop(S, zeg, reden); }

    /** Stopt precies deze sessie (een lezer van een oude sessie raakt een nieuwe nooit); true voor wie hem echt stopte. */
    static boolean stop(Sessie s, boolean zeg, String reden) {
        if (s == null) return false;
        synchronized (s) { if (!s.actief || s.stopt) return false; s.stopt = true; }
        if (zeg) try { stuurEnvelop(s, "weg", false); } catch (Exception ignored) { }
        synchronized (s) {
            s.actief = false;
            s.ontvangen.clear(); s.verstuurd.clear();
            java.util.Arrays.fill(s.k.sleutel, (byte) 0);
        }
        s.uit.offer(""); // de schrijver stopt (na wat er nog in de rij stond)
        HttpURLConnection c = s.lees;
        if (c != null) new Thread(App.veilig(c::disconnect), "klembord-dicht").start();
        h().removeCallbacksAndMessages(s);
        if (S == s) S = null;
        MainActivity d = doel();
        if (d != null) App.log(d, "KLEMBORD", "sessie gestopt: " + reden);
        return true;
    }

    private static void event(String soort, JSONObject extra) {
        MainActivity d = doel();
        if (d == null) return;
        try { d.js("onKlembord", (extra == null ? new JSONObject() : extra).put("soort", soort).toString()); } catch (Exception ignored) { }
    }

    private static void stuurEnvelop(Sessie s, String soort, boolean antwoord) {
        try {
            JSONObject env = Klembord.envelop("tools", soort, Klembord.nieuwId());
            if (antwoord) env.put("antwoord", true);
            verstuur(s, env.getString("id"), env);
        } catch (Exception ignored) { }
    }

    /** Versleutelen en de stukken weg: via de dienst in de rij van de schrijver, rechtstreeks via de interface. */
    private static int verstuur(Sessie s, String id, JSONObject env) throws Exception {
        String data;
        synchronized (s) { if (!s.actief) return 0; data = Klembord.versleutel(s.k.sleutel, env.toString()); }
        List<String> st = Klembord.stukken(id, data);
        if (st.size() > Klembord.MAX_STUKKEN) return -1; // de andere kant neemt het niet aan
        if ("n".equals(s.k.modus)) for (String x : st) s.uit.offer(x);
        else {
            MainActivity d = doel();
            if (d != null) d.js("onKlembordUit", new JSONObject().put("stukken", new JSONArray(st)).toString());
        }
        return st.size();
    }

    /** Een fout in een bericht één keer per sessie in het logboek (een ander op het onderwerp kan er veel sturen). */
    private static void foutLog(Context c, Sessie s, String wat) { if (!s.foutGelogd) { s.foutGelogd = true; App.log(c, "KLEMBORD", wat); } }

    static void ontvang(Context c, Sessie s, String stuk) {
        if (verloop(s)) return;
        String data = s.sam.erbij(stuk, System.currentTimeMillis());
        if (data == null) return;
        String plat;
        synchronized (s) { if (!s.actief) return; plat = Klembord.ontsleutel(s.k.sleutel, data); }
        if (plat == null) { foutLog(c, s, "bericht niet te ontsleutelen"); return; }
        try {
            JSONObject env = new JSONObject(plat);
            if (env.optInt("v") != 1 || "tools".equals(env.optString("van"))) return; // de eigen berichten komen bij de dienst ook terug
            // Het id staat ook versleuteld in het bericht: een oud bericht onder een nieuw id telt niet (de samensteller
            // laat elk id maar één keer door)
            if (!env.optString("id", "").equals(Klembord.stukId(stuk))) { foutLog(c, s, "bericht herhaald"); return; }
            // Een tekst van vóór deze sessie (dezelfde QR-code opnieuw gescand) telt niet; vóór het tellen van de pagina's
            if ("tekst".equals(env.optString("soort")) && Klembord.teOud(env.optLong("t"), s.begin)) { foutLog(c, s, "bericht van vóór deze sessie"); return; }
            // Elke pagina stuurt haar eigen id mee: zo ziet Tools een tweede apparaat. Zonder id telt een bericht niet.
            String pid = env.optString("pid", "");
            if (pid.isEmpty() || pid.length() > 24) { foutLog(c, s, "bericht zonder pagina"); return; }
            boolean tweede;
            synchronized (s) {
                if (!s.paginas.contains(pid) && s.paginas.size() >= 8) return;
                tweede = s.paginas.add(pid) && s.paginas.size() == 2;
            }
            if (tweede) { App.log(c, "KLEMBORD", "tweede pagina"); event("tweede", null); }
            String soort = env.optString("soort");
            if ("hallo".equals(soort)) {
                boolean eerst = !s.verbonden;
                s.verbonden = true;
                if (!env.optBoolean("antwoord")) stuurEnvelop(s, "hallo", true);
                if (eerst) { App.log(c, "KLEMBORD", "verbonden"); event("verbonden", null); }
            } else if ("tekst".equals(soort)) {
                String tekst = env.optString("tekst", "");
                if (tekst.isEmpty() || tekst.length() > Klembord.MAX_TEKST) return;
                String id = env.optString("id", "");
                boolean gevoelig = env.optBoolean("gevoelig");
                synchronized (s) {
                    if (!s.actief) return;
                    s.ontvangen.add(0, new JSONObject().put("id", id).put("tekst", tekst).put("gevoelig", gevoelig).put("t", System.currentTimeMillis()));
                    while (s.ontvangen.size() > MAX_LIJST) s.ontvangen.remove(s.ontvangen.size() - 1);
                }
                s.verbonden = true;
                JSONObject ack = Klembord.envelop("tools", "ontvangen", Klembord.nieuwId()).put("ref", id);
                verstuur(s, ack.getString("id"), ack);
                App.log(c, "KLEMBORD", "tekst ontvangen");
                event("nieuw", new JSONObject().put("id", id).put("gevoelig", gevoelig));
            } else if ("ontvangen".equals(soort)) {
                String ref = env.optString("ref");
                synchronized (s) { for (JSONObject o : s.verstuurd) if (ref.equals(o.optString("id"))) o.put("status", "afgeleverd"); }
                event("staat", null);
            } else if ("weg".equals(soort)) {
                App.log(c, "KLEMBORD", "de andere kant stopte");
                stop(s, false, "andere kant");
                event("weg", null);
            }
        } catch (Exception e) { foutLog(c, s, "bericht niet te lezen"); }
    }

    // ----- de doorgeefdienst -----

    private static String adres(Sessie s, String pad) { return "https://" + s.k.dienst + "/" + s.onderwerp + pad; }

    /** Luistert naar het onderwerp (ntfy: een regel JSON per gebeurtenis) en verbindt opnieuw tot de sessie stopt. */
    static void lezer(Context c, Sessie s) {
        int poging = 0;
        while (s.actief) {
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL(adres(s, "/json")).openConnection();
                if (!(con instanceof HttpsURLConnection)) throw new java.io.IOException("geen https");
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(15_000); con.setReadTimeout(90_000);
                con.setRequestProperty("User-Agent", "Tools");
                s.lees = con;
                int code = con.getResponseCode();
                if (code != 200) throw new java.io.IOException("code " + code);
                try (Reader r = new InputStreamReader(con.getInputStream(), StandardCharsets.UTF_8)) {
                    StringBuilder regel = new StringBuilder();
                    int ch;
                    while (s.actief && (ch = r.read()) != -1) {
                        if (ch != '\n') { if (regel.length() < 16_384) regel.append((char) ch); else throw new java.io.IOException("te lang"); continue; }
                        String l = regel.toString(); regel.setLength(0);
                        if (verloop(s)) break; // ntfy stuurt ook zonder berichten geregeld een teken van leven
                        if (l.isEmpty()) continue;
                        JSONObject ev = new JSONObject(l);
                        String e = ev.optString("event");
                        if ("open".equals(e)) {
                            poging = 0;
                            if (!s.dienstOk) { s.dienstOk = true; event("staat", null); }
                            stuurEnvelop(s, "hallo", false);
                        } else if ("message".equals(e)) ontvang(c, s, ev.optString("message", ""));
                    }
                }
            } catch (Throwable t) {
                if (!s.actief) break;
                if (s.dienstOk || poging == 0) App.log(c, "KLEMBORD", "dienst niet bereikbaar: " + (t instanceof java.io.IOException && t.getMessage() != null && t.getMessage().startsWith("code ") ? t.getMessage() : t.getClass().getSimpleName()));
                if (s.dienstOk) { s.dienstOk = false; event("staat", null); }
            } finally { if (con != null) con.disconnect(); }
            if (!s.actief) break;
            poging++;
            SystemClock.sleep(Math.min(30_000, 2_000L * poging));
        }
    }

    /** Stuurt de stukken op volgorde; twee keer proberen, anders telt het bericht als niet verstuurd. */
    static void schrijver(Context c, Sessie s) {
        String mislukt = null;
        while (true) {
            String stuk;
            try { stuk = s.uit.poll(30, TimeUnit.SECONDS); } catch (InterruptedException e) { return; }
            if (stuk == null) { if (!s.actief) return; continue; }
            if (stuk.isEmpty()) { if (!s.actief && s.uit.isEmpty()) return; continue; }
            String id = Klembord.stukId(stuk);
            if (id != null && id.equals(mislukt)) continue; // de rest van een bericht dat al mislukte
            int code = 0;
            for (int i = 0; i < 2 && !(code >= 200 && code < 300); i++) {
                code = post(s, stuk);
                if (!(code >= 200 && code < 300)) SystemClock.sleep(code == 429 ? 5000 : 1500);
            }
            if (!(code >= 200 && code < 300)) {
                mislukt = id;
                App.log(c, "KLEMBORD", "versturen mislukt: " + (code == 0 ? "geen verbinding" : "code " + code));
                synchronized (s) { for (JSONObject o : s.verstuurd) if (o.optString("id").equals(id)) try { o.put("status", "mislukt"); } catch (Exception ignored) { } }
                event("staat", null);
            }
        }
    }

    /** De HTTP-code, of 0 zonder verbinding. */
    private static int post(Sessie s, String stuk) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(adres(s, "?cache=no&firebase=no")).openConnection();
            if (!(con instanceof HttpsURLConnection)) return 0;
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(15_000); con.setReadTimeout(20_000);
            con.setRequestMethod("POST"); con.setDoOutput(true);
            con.setRequestProperty("User-Agent", "Tools");
            con.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            byte[] b = stuk.getBytes(StandardCharsets.US_ASCII);
            con.setFixedLengthStreamingMode(b.length);
            try (OutputStream o = con.getOutputStream()) { o.write(b); }
            int code = con.getResponseCode();
            try (InputStream in = code < 400 ? con.getInputStream() : con.getErrorStream()) { if (in != null) { byte[] buf = new byte[4096]; while (in.read(buf) > 0) { /* leeg lezen */ } } }
            return code;
        } catch (Exception e) { return 0; }
        finally { if (con != null) con.disconnect(); }
    }

    // ----- het klembord van de telefoon -----

    static boolean kopieer(Context c, String tekst, boolean gevoelig, int wisSec) {
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            if (cm == null) return false;
            ClipData clip = ClipData.newPlainText("", tekst);
            if (gevoelig) {
                PersistableBundle x = new PersistableBundle();
                x.putBoolean(Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(x);
            }
            cm.setPrimaryClip(clip);
            final long nu = SystemClock.elapsedRealtime();
            synchronized (WIS_TOKEN) { gekopieerd = nu; }
            h().removeCallbacksAndMessages(WIS_TOKEN);
            if (gevoelig && wisSec > 0) {
                final Context app = c.getApplicationContext();
                h().postAtTime(() -> leeg(app, nu), WIS_TOKEN, SystemClock.uptimeMillis() + wisSec * 1000L);
            }
            return true;
        } catch (Exception e) { return false; }
    }

    /** Alleen als er sindsdien niet opnieuw iets uit Klembord delen gekopieerd is. */
    static void leeg(Context c, long wanneer) {
        synchronized (WIS_TOKEN) { if (gekopieerd != wanneer) return; gekopieerd = 0; }
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            if (cm == null) return;
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip(); else cm.setPrimaryClip(ClipData.newPlainText("", ""));
        } catch (Exception ignored) { /* klembord niet bereikbaar */ }
    }
}
