package nl.rene.tools;

import nl.rene.kern.Taal;

import android.os.Bundle;
import android.os.Message;
import android.webkit.JsResult;
import android.webkit.WebView;

import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Betalen, klaarzetten bij de bank: de website van de bank (eerst Rabobank) in beeld. Rene logt zelf in met de app van zijn
 * bank; de robot (web/betaal-robot.js) gaat daarna naar het formulier voor een overboeking en vult de naam, het IBAN, het
 * bedrag en het kenmerk of de omschrijving in. Meer niet: controleren, versturen en ondertekenen doet Rene zelf. De robot
 * klikt alleen op links en menukeuzes, hooguit één keer op het menu en één keer op "Overboeken" (dit venster houdt dat bij,
 * niet de pagina), niet meer zodra Rene de website zelf aanraakt of een minuut na het inloggen, en na één keer invullen doet
 * hij niets meer. De pagina krijgt geen brug naar de app. Alleen https en alleen de domeinen van de bank; na afloop gaan de cookies en websitegegevens van de bank weg.
 */
public class BetaalLinkActivity extends BankVenster {

    static final long MAX_MS = 20 * 60_000L;
    /** Uit beeld: kort, tenzij de app van de bank net vanuit dit venster geopend is (inloggen of ondertekenen). */
    static final long WEG_MS = 45_000L, WEG_BANKAPP_MS = 4 * 60_000L, BANKAPP_GELDT_MS = 5 * 60_000L;
    /** Zo lang na het inloggen mag de robot nog naar het formulier zoeken; daarna klikt hij nergens meer op. */
    static final long ZOEK_MS = 60_000L;
    /** Harde grens vanaf het openen: daarna klikt de robot nergens meer op, wat de pagina ook zegt. */
    static final long ZOEK_MAX_MS = 5 * 60_000L;
    /** Er staat al een venster open (één tegelijk). */
    static volatile boolean LOPEND = false;
    /** Uitkomst voor het scherm Betalen (eenmalig): {id, stand: ingevuld|gestopt}. */
    static volatile String uitkomst = "";

    JSONObject cfg;
    String robot = "", betaling = "", id = "";
    /** stil: nergens meer op klikken. menu: het menu is al aangeklikt. gevuld: het formulier is ingevuld (alleen nog kijken). gestopt: de robot doet niets meer. */
    volatile boolean stil = false, menu = false, gevuld = false, gestopt = false;
    /** inlogNu: het laatste antwoord was "inlog" (dan mag Rene de pagina aanraken zonder dat de robot stopt). bezig: er loopt een stap. */
    volatile boolean inlogNu = true, bezig = false;
    long naInlog;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        String bankId = getIntent().getStringExtra("bank");
        id = getIntent().getStringExtra("id");
        bank = bankId == null ? null : BankLink.bank(BankLink.banken(this), bankId);
        try {
            if (!BetaalLink.kan(bank) || id == null) throw new Exception();
            JSONObject bet = Betalen.vind(Betalen.lijst(Betalen.lees(this)), id);
            betaling = BetaalLink.robotBetaling(bet);
            try (InputStream in = getAssets().open("betaal-robot.js")) { robot = new String(Begrensd.lees(in, 200_000), StandardCharsets.UTF_8); }
            cfg = new JSONObject(BetaalLink.robotCfg(bank));
        } catch (Throwable t) { LOPEND = false; finish(); return; }
        LOPEND = true;

        bouw(Taal.t(this, "Betalen · {bank}", "bank", bank.optString("naam")), Taal.t(this, "Website van de bank openen…"), Taal.t(this, "Sluiten"), new Chrome(this));
        wv.setDownloadListener((url, agent, cd, mime, len) -> { }); // hier wordt niets gedownload
        // Raakt Rene de website aan nadat hij is ingelogd, dan bedient hij hem zelf: de robot klikt nergens meer op
        wv.setOnTouchListener((v, ev) -> { if (!inlogNu) stil = true; return false; });
        open();
        h.postDelayed(this::tik, 2000);
    }

    /** Hoe lang het venster uit beeld mag zijn: kort, of langer als de app van de bank net vanuit dit venster geopend is. */
    long wegMag(long nu) { return nu - appGeopend < BANKAPP_GELDT_MS ? WEG_BANKAPP_MS : WEG_MS; }

    /** De instellingen voor deze stap: de app (niet de pagina) houdt bij wat de robot nog mag. */
    String stapCfg() throws Exception {
        return new JSONObject(cfg.toString()).put("geenNavigatie", stil).put("geenMenu", menu).put("alleenKijken", gevuld).toString();
    }

    /**
     * Elke 1,5 seconde één stap van de robot (alleen op de website van de bank). Hij klikt hooguit één keer op het menu en
     * één keer op "Overboeken", vult het formulier één keer in, kijkt één keer of het klopt en doet daarna niets meer.
     */
    void tik() {
        if (klaar || wv == null || isFinishing()) return;
        long nu = System.currentTimeMillis();
        if (nu - start > MAX_MS) { einde(Taal.T("Gestopt: het duurde te lang. Zet de betaling opnieuw klaar.")); return; }
        if (wegSinds > 0) { // uit beeld (bijv. in de app van de bank om in te loggen of te ondertekenen)
            if (nu - wegSinds > wegMag(nu)) { finish(); return; }
            h.postDelayed(this::tik, 1500);
            return;
        }
        if (naInlog > 0 && nu - naInlog > ZOEK_MS || nu - start > ZOEK_MAX_MS) stil = true;
        // Eén stap tegelijk: pas een nieuwe als het antwoord van de vorige er is (anders zou hij met oude instellingen vertrekken)
        if (!gestopt && !bezig && bijDeBank()) {
            String c;
            try { c = stapCfg(); } catch (Exception e) { gestopt = true; return; }
            bezig = true;
            wv.evaluateJavascript(robot, null);
            wv.evaluateJavascript("(window.__bt?__bt.stap(" + c + "," + betaling + "):'')", v -> {
                bezig = false;
                String r = SiteVenster.str(v);
                if (r.isEmpty() || gestopt) return;
                inlogNu = r.equals("inlog");
                if (inlogNu) { wachtSinds = 0; zet(Taal.T("Log zelf in met de app van je bank. Daarna vult Tools de overboeking in.")); return; }
                if (naInlog == 0) naInlog = System.currentTimeMillis();
                if (r.equals("menu")) { menu = true; wachtSinds = 0; zet(Taal.T("Naar het formulier voor een overboeking…")); }
                else if (r.equals("naar")) { stil = true; wachtSinds = 0; zet(Taal.T("Naar het formulier voor een overboeking…")); }
                else if (r.equals("invullen")) { stil = true; gevuld = true; wachtSinds = 0; zet(Taal.T("Overboeking invullen…")); }
                else if (r.equals("ingevuld")) {
                    stil = true; gevuld = true; gestopt = true;
                    uitkomst = uit("ingevuld");
                    App.log(getApplicationContext(), "BETALEN", "ingevuld");
                    zet(Taal.T("Ingevuld. Controleer de naam, het IBAN en het bedrag, en verstuur en onderteken zelf."));
                }
                else if (r.equals("controleer")) {
                    // Het formulier is er, maar klopt niet met de betaling: Tools vult niets (meer) in en klikt nergens op
                    stil = true; gevuld = true; gestopt = true;
                    zet(Taal.T("Niet alles is overgenomen. Kijk de velden na en vul aan wat ontbreekt."));
                }
                else if (r.equals("wacht")) {
                    if (wachtSinds == 0) wachtSinds = System.currentTimeMillis();
                    if (System.currentTimeMillis() - wachtSinds > 20_000) zet(stil
                            ? Taal.T("Ga zelf naar Overboeken. Staat het formulier in beeld, dan vult Tools het in.")
                            : Taal.T("Lukt het niet vanzelf? Ga zelf naar Overboeken; Tools vult het formulier dan in."));
                }
            });
        }
        if (!gestopt) h.postDelayed(this::tik, 1500);
    }

    String uit(String stand) {
        try { return new JSONObject().put("id", id).put("stand", stand).put("bank", bank.optString("naam")).toString(); }
        catch (Exception e) { return ""; }
    }

    void einde(String nl) {
        klaar = true;
        zet(nl);
        h.postDelayed(this::finish, 6000);
    }

    @Override protected void onStart() {
        super.onStart();
        if (wegSinds > 0 && System.currentTimeMillis() - wegSinds > wegMag(System.currentTimeMillis())) { finish(); return; }
        wegSinds = 0;
    }

    @Override
    protected void onDestroy() {
        LOPEND = false;
        if (uitkomst.isEmpty() && bank != null && id != null) uitkomst = uit("gestopt");
        super.onDestroy();
    }

    @Override void vastgelopen() { einde(Taal.T("De website liep vast. Zet de betaling opnieuw klaar.")); }
    @Override void begint() { bezig = false; }

    /** Vensters die de website opent: een pagina van de bank in het hoofdvenster, al het andere niet. */
    static final class Chrome extends SiteVenster.Chrome {
        final BetaalLinkActivity a;
        Chrome(BetaalLinkActivity a) { this.a = a; }
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gebaar, Message msg) { return !a.klaar && a.vensters.nieuw(msg); }
        // Meldingen en vragen van de website altijd laten zien: Rene beslist zelf, Tools bevestigt nooit iets ongezien
        @Override public boolean onJsAlert(WebView v, String url, String m, JsResult res) { return false; }
        @Override public boolean onJsConfirm(WebView v, String url, String m, JsResult res) { return false; }
    }
}
