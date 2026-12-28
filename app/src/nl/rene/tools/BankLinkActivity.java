package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import nl.rene.kern.Taal;

import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/**
 * Bankzaken, automatisch importeren: de website van de bank (eerst Rabobank) in beeld. Je logt zelf in met de app van je
 * bank; de robot (web/bank-robot.js) zoekt daarna "Transacties downloaden", kiest CAMT.053 of CSV en de periode, en het
 * bestand gaat in het geheugen rechtstreeks naar Bankzaken (versleuteld opgeslagen). Er is geen derde partij en het
 * afschrift komt nooit onversleuteld op de telefoon. Alleen https en alleen de domeinen van de bank; na afloop worden
 * de cookies en opgeslagen websitegegevens van de bank gewist.
 */
public class BankLinkActivity extends BankVenster {

    static final long MAX_MS = 12 * 60_000L;

    String cfg = "", robot = "";
    final String sleutel = java.util.UUID.randomUUID().toString().replace("-", "");
    final Set<String> opgehaald = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    volatile boolean bezig = false;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        String id = getIntent().getStringExtra("bank");
        bank = id == null ? null : BankLink.bank(BankLink.banken(this), id);
        if (bank == null || !bank.optBoolean("robot")) { Bank.linking = false; finish(); return; }
        if (!Bank.isOpen()) { Bank.linking = false; Toast.makeText(this, Taal.t(this, "Ontgrendel Bankzaken eerst"), Toast.LENGTH_LONG).show(); finish(); return; }
        Bank.linking = true;
        try {
            try (InputStream in = getAssets().open("bank-robot.js")) { robot = new String(Begrensd.lees(in, 200_000), StandardCharsets.UTF_8).replace("__SLEUTEL__", sleutel); }
            cfg = BankLink.robotCfg(bank, getIntent().getStringExtra("van"));
        } catch (Exception e) { Bank.linking = false; finish(); return; }

        bouw(Taal.t(this, "Bankzaken · {bank}", "bank", bank.optString("naam")), Taal.t(this, "Website van {bank} openen…", "bank", bank.optString("naam")), Taal.t(this, "Stoppen"), new Chrome(this));
        wv.setDownloadListener((url, agent, cd, mime, len) -> opDownload(url, cd));
        wv.addJavascriptInterface(new Brug(this), "BrBrug");
        open();
        h.postDelayed(this::tik, 2000);
    }

    /** Elke 1,5 seconde: de robot een stap laten doen (alleen op de website van de bank). */
    void tik() {
        if (klaar || wv == null || isFinishing()) return;
        if (System.currentTimeMillis() - start > MAX_MS) { einde(Taal.T("Gestopt: het duurde te lang. Probeer het opnieuw of importeer een bestand."), false); return; }
        if (wegSinds > 0) {
            // Uit beeld: Bankzaken niet open houden. Alleen even wachten als je net de app van je bank opende om te bevestigen.
            long nu = System.currentTimeMillis(), mag = nu - appGeopend < 4 * 60_000L ? 3 * 60_000L : 45_000L;
            if (nu - wegSinds > mag) { Bank.close(); Bank.linking = false; finish(); return; }
            h.postDelayed(this::tik, 1500);
            return;
        }
        Bank.touch();
        if (!bezig && bijDeBank()) {
            wv.evaluateJavascript(robot, null);
            wv.evaluateJavascript("(window.__br?__br.stap(" + cfg + "):'')", v -> {
                String r = SiteVenster.str(v);
                long nu = System.currentTimeMillis();
                if (r.equals("inlog")) { wachtSinds = 0;
                    zet(Taal.t(this, "Log in met de {app}. Daarna gaat het vanzelf verder.", "app", bank.optString("appNaam", Taal.t(this, "app van je bank")))); }
                else if (r.equals("menu") || r.equals("naar")) { wachtSinds = 0; zet(Taal.T("Naar Transacties downloaden…")); }
                else if (r.equals("formulier")) { wachtSinds = 0; zet(Taal.T("Formaat en periode kiezen…")); }
                else if (r.equals("download")) { wachtSinds = 0; zet(Taal.T("Downloaden…")); }
                else if (r.equals("wacht")) {
                    if (wachtSinds == 0) wachtSinds = nu;
                    if (nu - wachtSinds > 20_000) zet(Taal.T("Lukt het niet vanzelf? Ga zelf naar Transacties downloaden en tik op Downloaden; de app vangt het bestand op."));
                }
            });
        }
        h.postDelayed(this::tik, 1500);
    }

    // ---------- bestanden opvangen ----------

    void opDownload(String url, String cd) {
        if (url == null || klaar || wv == null) return;
        String naam = WebHaal.naamUitDisposition(cd);
        if (url.startsWith("blob:")) { wv.evaluateJavascript("window.__br&&__br.blob(" + JSONObject.quote(url) + "," + JSONObject.quote(naam) + ")", null); return; }
        if (url.startsWith("data:")) { new Thread(() -> { try { opData(url, naam); } catch (Throwable ignored) { } }, "bank-data").start(); return; }
        if (!BankLink.toegestaan(url, bank) || !opgehaald.add(url)) return;
        final String ref = wv.getUrl();
        zet(Taal.T("Bestand ophalen…"));
        new Thread(() -> { try { haal(url, cd, ref); } catch (Throwable t) { zet(Taal.T("Ophalen lukte niet; probeer het nog eens")); } }, "bank-download").start();
    }

    void opData(String dataUrl, String naam) {
        try {
            int i = dataUrl.indexOf(',');
            if (i < 0 || dataUrl.length() > 36_000_000) return;
            String kop = dataUrl.substring(0, i);
            byte[] b = kop.contains(";base64") ? android.util.Base64.decode(dataUrl.substring(i + 1), android.util.Base64.DEFAULT)
                    : Uri.decode(dataUrl.substring(i + 1)).getBytes(StandardCharsets.UTF_8);
            neem(b, naam);
        } catch (Throwable ignored) { }
    }

    private void haal(String url, String cd, String referer) throws Exception {
        CookieManager cm = CookieManager.getInstance();
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            if (!BankLink.toegestaan(u, bank)) return; // ook na een doorverwijzing alleen de bank zelf
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(20_000); c.setReadTimeout(60_000);
                c.setRequestProperty("User-Agent", ua);
                String ck = cm.getCookie(u);
                if (ck != null) c.setRequestProperty("Cookie", ck);
                if (referer != null && NetAdres.host(referer).equals(NetAdres.host(u))) c.setRequestProperty("Referer", referer);
                int code = c.getResponseCode();
                List<String> zetC = c.getHeaderFields().get("Set-Cookie");
                if (zetC != null) for (String z : zetC) cm.setCookie(u, z);
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { u = new URL(new URL(u), c.getHeaderField("Location")).toString(); continue; }
                if (code >= 400) { zet(Taal.t(this, "De bank gaf geen bestand (fout {code})", "code", code)); return; }
                byte[] b;
                try (InputStream in = c.getInputStream()) { b = Begrensd.lees(in, BankImport.MAX_BYTES); }
                String naam = WebHaal.naamUitDisposition(c.getHeaderField("Content-Disposition"));
                neem(b, naam.isEmpty() ? WebHaal.naamUitDisposition(cd) : naam);
                return;
            } finally { c.disconnect(); }
        }
    }

    /** Een binnengekomen bestand: alleen als het echt een afschrift is (anders bijv. een webpagina: negeren). */
    void neem(byte[] b, String naam) {
        if (b == null || b.length == 0 || klaar) return;
        String n = naam == null || naam.isEmpty() ? "afschrift-" + bank.optString("id") : naam;
        try { BankImport.parse(b, n); } catch (Throwable t) { zet(Taal.T("Dit was geen afschrift; de app wacht op het juiste bestand")); return; }
        synchronized (this) { if (klaar || bezig) return; bezig = true; }
        zet(Taal.T("Afschrift ontvangen, versleuteld opslaan…"));
        new Thread(Doorwerken.door("bank-link-import", () -> {
            java.util.List<Bank.Bestand> l = new java.util.ArrayList<>();
            l.add(new Bank.Bestand(n, b));
            String uit;
            try {
                JSONObject r = Bank.importeer(getApplicationContext(), l, null);
                r.put("bank", bank.optString("naam"));
                uit = r.toString();
                JSONObject s = r.getJSONArray("bestanden").getJSONObject(0).optJSONObject("sum");
                einde(s == null ? Taal.T("Klaar") : Taal.tn(this, s.optInt("nieuw"), "Klaar: {n} nieuwe boeking", "Klaar: {n} nieuwe boekingen"), true);
            } catch (Throwable t) {
                // Op slot gegaan (of de sleutel verliep): bewaren in het geheugen tot je weer ontgrendelt
                synchronized (Bank.WACHT) { Bank.WACHT.addAll(l); Bank.wachtTot = System.currentTimeMillis() + 30 * 60_000L; }
                uit = "{\"wacht\":true,\"bank\":" + JSONObject.quote(bank.optString("naam")) + "}";
                einde(Taal.T("Opgehaald. Ontgrendel Bankzaken om het af te ronden."), true);
            }
            Bank.laatsteKoppeling = uit;
            App.log(getApplicationContext(), "BANK", "automatisch");
        }), "bank-link-import").start();
    }

    void einde(String tekst, boolean ok) {
        klaar = true;
        if (!ok) Bank.linking = false; // mislukt: Bankzaken gaat weer gewoon op slot als de app uit beeld gaat
        zet(tekst);
        h.post(() -> { if (knop != null) knop.setText(Taal.t(this, "Sluiten")); });
        h.postDelayed(this::finish, ok ? 2500 : 6000);
    }

    @Override protected void onStart() {
        super.onStart();
        // Terug na te lang weg (Bankzaken ging op slot): stoppen
        if (wegSinds > 0 && !Bank.isOpen() && !klaar) { Bank.linking = false; finish(); return; }
        wegSinds = 0;
    }

    @Override
    protected void onDestroy() {
        Bank.linking = false; // eerst: anders blijven de sessiecookies staan (BankHaak)
        if (wv != null) try { wv.removeJavascriptInterface("BrBrug"); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override void vastgelopen() { einde(Taal.T("De website liep vast. Probeer het opnieuw."), false); }
    @Override void bankpagina(WebView v) { v.evaluateJavascript(robot, null); }
    @Override void bestand(String url, String cd) { opDownload(url, cd); }

    /** Vensters die de website opent (vaak het bestand zelf): het adres opvangen in plaats van een nieuw venster. */
    static final class Chrome extends SiteVenster.Chrome {
        final BankLinkActivity a;
        Chrome(BankLinkActivity a) { this.a = a; }
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gebaar, Message msg) { return !a.klaar && a.vensters.nieuw(msg); }
    }

    /** Alleen voor de robot in de pagina: bestanden die de pagina zelf maakt (blob:/data:). */
    static final class Brug {
        final BankLinkActivity a;
        Brug(BankLinkActivity a) { this.a = a; }
        @JavascriptInterface public void bestand(String sleutel, String dataUrl, String naam) {
            if (a.klaar || dataUrl == null || !a.sleutel.equals(sleutel) || !BankLink.toegestaan(a.paginaUrl, a.bank)) return;
            a.opData(dataUrl, naam == null ? "" : naam);
        }
    }
}
