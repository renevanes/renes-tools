package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.ActivityNotFoundException;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Brug voor de WhatsApp-assistent (Android.walive…). Analyseren loopt op een draad en meldt zich met onWalive; een antwoord
 * laten schrijven met onWaliveToken/-Klaar. Versturen gebeurt alleen hier, met de tekst die Rene in beeld had. Niet in de Play-versie.
 */
public class WaLiveBridge extends BrugDeel {
    WaLiveBridge(MainActivity act) { super(act); }

    private static final int MAX_ANTWOORD = 4000;

    private boolean mag() { return PlayPolicy.allows(ctx, "walive"); }

    private String fout(Throwable e) {
        String m = e instanceof WaLive.Fout ? e.getMessage() : Taal.T("Dat lukte niet.");
        if (!(e instanceof WaLive.Fout)) App.misLog(ctx, "WHATSAPP", "brug", e);
        try { return new JSONObject().put("ok", false).put("fout", Taal.tx(ctx, m)).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
    }

    private static String ok() { return "{\"ok\":true}"; }

    /** Alles voor het scherm: de stand van de toegang, het model en de backup, de instellingen en de chats (zonder berichten). */
    @JavascriptInterface public String walive() {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject sig = WaLive.signalenBron(ctx);
            return new JSONObject().put("ok", true).put("inst", WaLive.inst(ctx)).put("toegang", NotificationHistory.allowed(ctx)).put("verbonden", HistoryListener.inst != null)
                    .put("model", WaLiveAi.kan(ctx)).put("bezig", WaLiveAi.BEZIG.get()).put("signalen", sig != null && sig.optBoolean("aan", true))
                    .put("backup", WaBackup.prefs(ctx).getBoolean("auto", false) && WaChats.autoReadable(ctx)).put("leesbaar", WaChats.dbFile(ctx).exists())
                    .put("aangevuldAt", WaLive.prefs(ctx).getLong("aangevuldAt", 0)).put("stand", WaLiveHaak.stand()).put("chats", WaLive.kort(ctx)).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Een teller die verandert als er iets bij kwam of er iets gelezen is: het open scherm kijkt hiermee of het opnieuw moet laden. */
    @JavascriptInterface public String waliveStand() { return String.valueOf(WaLiveHaak.stand()); }

    /** Eén chat met de berichten, en of een antwoord direct kan (via de melding). */
    @JavascriptInterface public String waliveChat(String id) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject x = WaLive.chat(ctx, id);
            if (x == null) return "{\"ok\":false}";
            return x.put("ok", true).put("direct", WaLiveLezer.knopVoor(ctx, x) != null).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Instellingen: alleen wat erin staat verandert ({aan, groepen, bundel, laden, bewaar, signalen}). */
    @JavascriptInterface public String waliveInstellen(String json) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject in = new JSONObject(json);
            boolean was = WaLive.prefs(ctx).getBoolean("aan", false);
            WaLive.instellen(ctx, in);
            if (in.has("signalen")) WaLive.signalenZet(ctx, in.optBoolean("signalen"));
            if (!was && in.optBoolean("aan")) {
                if (WaLive.signalenBron(ctx) == null) WaLive.signalenZet(ctx, true);
                HistoryListener.importNow(); // wat er nu aan meldingen staat meteen lezen
            }
            App.plannen(() -> { WaLive.ruimOp(ctx); WaLiveJob.herplan(ctx); });
            return ok();
        } catch (Signalen.Fout e) { return fout(new WaLive.Fout(e.getMessage()));
        } catch (Throwable e) { return fout(e); }
    }

    /** Het scherm van Android waar Rene Tools de meldingen laat lezen. */
    @JavascriptInterface public void waliveToegang() { if (mag()) a.runOnUiThread(() -> Rechten.meldingentoegang(a)); }

    /** Eén chat, of (leeg) alles wat nieuw is, nu laten lezen door het taalmodel. False = er loopt al een ronde. */
    @JavascriptInterface public boolean waliveAnalyse(String id) {
        if (!mag() || WaLiveAi.BEZIG.get()) return false;
        new Thread(App.veilig(nl.rene.kern.Doorwerken.door("walive", () -> {
            String r;
            try { r = WaLiveAi.ronde(ctx, id == null ? "" : id, true).toString(); } catch (Throwable e) { r = fout(e); }
            a.js("onWalive", r);
        })), "walive-analyse").start();
        return true;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean VULT = new java.util.concurrent.atomic.AtomicBoolean();

    /** De laatste dagen uit de leesbare WhatsApp-backup erbij halen (gebeurt 's nachts vanzelf). */
    @JavascriptInterface public String waliveVul() {
        if (!mag()) return "{\"ok\":false}";
        if (!WaChats.dbFile(ctx).exists()) return fout(new WaLive.Fout(Taal.T("Er zijn nog geen leesbare chats. Zet dat aan bij WhatsApp.")));
        if (!VULT.compareAndSet(false, true)) return ok(); // loopt al en meldt zich straks
        new Thread(App.veilig(nl.rene.kern.Doorwerken.door("walive", () -> {
            String r;
            try { r = new JSONObject().put("ok", true).put("aangevuld", WaLive.uitBackup(ctx)).toString(); WaLiveJob.nieuw(ctx); } catch (Throwable e) { r = fout(e); } finally { VULT.set(false); }
            a.js("onWalive", r);
        })), "walive-aanvullen").start();
        return ok();
    }

    // ---------------------------------------------------------------- antwoorden

    /**
     * Versturen, na de tik van Rene. {ok, hoe: "melding"} = aan WhatsApp doorgegeven via de antwoordknop van de melding;
     * {ok, hoe: "open"} = die is er niet: WhatsApp gaat open met de tekst klaar en daar verstuurt Rene zelf. {@code gezien} = de tijd
     * van het laatste bericht van een ander en het adres van de chat ("millis|adres") toen Rene aan deze tekst begon. {ok: false, nieuw} = er kwam intussen iets bij dat van een
     * naamgenoot kan zijn ({@link WaLive#nieuwerDan}), dus eerst kijken.
     */
    @JavascriptInterface public String waliveAntwoord(String id, String tekst, String gezien) {
        if (!mag()) return "{\"ok\":false}";
        try {
            String s = tekst == null ? "" : tekst.trim();
            if (s.isEmpty()) throw new WaLive.Fout(Taal.T("Schrijf eerst een antwoord."));
            if (s.length() > MAX_ANTWOORD) throw new WaLive.Fout(Taal.T("Dit antwoord is te lang."));
            JSONObject chat = WaLive.chat(ctx, id);
            if (chat == null) throw new WaLive.Fout(Taal.T("Deze chat staat er niet meer."));
            if (WaLive.nieuwerDan(chat, gezien)) return new JSONObject(fout(new WaLive.Fout(Taal.T("Er kwam net iets bij. Kijk eerst of je antwoord nog klopt.")))).put("nieuw", true).toString();
            if (WaLiveLezer.antwoord(ctx, chat, s)) {
                // het is al weg: lukt onthouden niet, dan mag er geen fout staan (Rene zou het nog eens versturen)
                try { WaLive.ikZei(ctx, id, s); } catch (Throwable e) { App.misLog(ctx, "WHATSAPP", "eigen antwoord onthouden", e); }
                return new JSONObject().put("ok", true).put("hoe", "melding").toString();
            }
            open(chat, s);
            return new JSONObject().put("ok", true).put("hoe", "open").toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Deze chat in WhatsApp openen. */
    @JavascriptInterface public String waliveOpen(String id) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject chat = WaLive.chat(ctx, id);
            if (chat == null) throw new WaLive.Fout(Taal.T("Deze chat staat er niet meer."));
            open(chat, "");
            return ok();
        } catch (Throwable e) { return fout(e); }
    }

    private void open(JSONObject chat, String tekst) throws WaLive.Fout {
        try { a.startActivity(WaLiveLezer.open(chat, tekst)); }
        catch (ActivityNotFoundException | SecurityException e) { throw new WaLive.Fout(WaLiveLezer.nietOpen()); }
    }

    private static volatile long schrijft;

    /** Een antwoord laten schrijven door het taalmodel op de telefoon; er wordt niets verstuurd. "" of een melding. */
    @JavascriptInterface public String waliveConcept(String id, String aanwijzing) {
        if (!mag()) return Taal.t(ctx, "Dat lukte niet.");
        try {
            if (!WaLiveAi.kan(ctx)) return Taal.t(ctx, "Download eerst een taalmodel (Instellingen → Taalmodel)");
            long j = WaLiveAi.concept(ctx, id, aanwijzing, new Schrijver(a, id));
            if (j == 0) return Taal.tx(ctx, AiBridge.BUSY);
            schrijft = j;
            return "";
        } catch (WaLive.Fout e) { return Taal.tx(ctx, e.getMessage());
        } catch (Throwable e) { App.misLog(ctx, "WHATSAPP", "concept", e); return Taal.t(ctx, "De lokale AI kon niet starten"); }
    }

    @JavascriptInterface public void waliveConceptStop() { long j = schrijft; if (j != 0) { schrijft = 0; LocalAi.cancelJob(j); } }

    /** Het concept woord voor woord naar het scherm. */
    static final class Schrijver implements LocalAi.Sink {
        private final MainActivity a;
        private final String id;
        private final StringBuilder wacht = new StringBuilder();
        private long laatst;
        Schrijver(MainActivity a, String id) { this.a = a; this.id = id; }
        private void naar() {
            if (wacht.length() > 0) a.js("onWaliveToken", JSONObject.quote(id) + "," + JSONObject.quote(wacht.toString()));
            wacht.setLength(0);
            laatst = System.currentTimeMillis();
        }
        private void klaar(String fout) { naar(); schrijft = 0; a.js("onWaliveKlaar", JSONObject.quote(id) + "," + JSONObject.quote(fout)); }
        @Override public void status(String t) { }
        @Override public void sources(JSONArray items) { }
        @Override public synchronized void token(String t) { wacht.append(t); if (System.currentTimeMillis() - laatst > 80) naar(); }
        @Override public synchronized void done(JSONObject info) { klaar(""); }
        @Override public synchronized void error(String msg) { klaar(msg == null ? "" : Taal.tx(a, msg)); }
        @Override public void memory(JSONObject o) { }
    }

    // ---------------------------------------------------------------- afhandelen

    /** Op deze chat hoeft geen antwoord meer (tot er iets nieuws komt). */
    @JavascriptInterface public String waliveKlaar(String id) {
        if (!mag()) return "{\"ok\":false}";
        try { WaLive.klaar(ctx, id); return ok(); } catch (Throwable e) { return fout(e); }
    }

    /** Een afspraak of taak afgehandeld (of toch niet). */
    @JavascriptInterface public String walivePunt(String id, String punt, boolean klaar) {
        if (!mag()) return "{\"ok\":false}";
        try { WaLive.punt(ctx, id, punt, klaar); return ok(); } catch (Throwable e) { return fout(e); }
    }

    /** Deze chat wel of niet laten lezen; niet = wat er van bewaard is gaat meteen weg. */
    @JavascriptInterface public String waliveVolg(String id, boolean aan) {
        if (!mag()) return "{\"ok\":false}";
        try { WaLive.volg(ctx, id, aan); return ok(); } catch (Throwable e) { return fout(e); }
    }

    /** Alles wat gelezen en geanalyseerd is wissen (WhatsApp zelf en de backup blijven). */
    @JavascriptInterface public String waliveWis() {
        if (!mag()) return "{\"ok\":false}";
        try { WaLiveAi.stop(); WaLive.wis(ctx); return ok(); } catch (Throwable e) { return fout(e); }
    }
}
