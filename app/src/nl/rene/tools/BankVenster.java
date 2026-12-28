package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * De website van een bank in beeld, met daarboven een balk: wat Bankzaken ({@link BankLinkActivity}) en Betalen
 * ({@link BetaalLinkActivity}) delen. Alleen https en alleen de domeinen van de bank ({@link BankLink#toegestaan}); van
 * andere apps alleen die van de bank zelf, om in te loggen of te ondertekenen; geen schermafbeeldingen. Bij het sluiten
 * gaan de cookies en websitegegevens van de bank weg. Wat de robot doet, staat in het venster zelf.
 */
abstract class BankVenster extends Activity {

    final Handler h = new Handler(Looper.getMainLooper());
    WebView wv;
    TextView status;
    /** De knop rechts in de balk: sluit het venster. */
    Button knop;
    JSONObject bank;
    /** Waar het venster was: bij het sluiten gaan daar de cookies en websitegegevens weg. */
    final Set<String> hosts = Collections.synchronizedSet(new HashSet<>());
    volatile boolean klaar = false, geladen = false;
    volatile String paginaUrl = "";
    long start, wachtSinds;
    /** Uit beeld sinds (0 = in beeld) en wanneer de app van de bank geopend werd (om in te loggen of te ondertekenen). */
    volatile long wegSinds = 0, appGeopend = 0;
    /** Waarmee de WebView zich meldt (als gewone Chrome). */
    String ua = "";
    SiteVenster.Vensters vensters;

    /** Het weergaveproces van de website stopte: melden en afronden. */
    abstract void vastgelopen();

    /** Een nieuwe pagina van de website begint. */
    void begint() { }

    /** Een pagina van de bank is geladen. */
    void bankpagina(WebView v) { }

    /** Een bestand dat de website in een nieuw venster opent. */
    void bestand(String url, String cd) { }

    /** Balk en website, met de strenge instellingen; openen doet {@link #open()}. */
    void bouw(String titel, String regel, String knopTekst, SiteVenster.Chrome chrome) {
        // Geen schermafdrukken, schermopnames of voorbeeld in "recente apps"
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        start = System.currentTimeMillis();
        SiteVenster.Balk b = new SiteVenster.Balk(this, titel, regel);
        status = b.status;
        // Knop om de app van de bank te openen, alleen als die op de telefoon staat
        String app = appPakket();
        if (app != null) b.knop(bank.optString("appNaam", Taal.tx(this, Taal.T("Bank-app"))), v -> openApp(app));
        knop = b.knop(knopTekst, v -> finish());
        wv = new WebView(this);
        SiteVenster.toon(this, b.wortel, wv);
        WebSettings s = SiteVenster.streng(wv, false);
        SiteVenster.nieuweVensters(s);
        ua = SiteVenster.alsBrowser(s);
        vensters = new SiteVenster.Vensters(this, h, new Opvang(this));
        wv.setWebViewClient(new Client(this));
        wv.setWebChromeClient(chrome);
    }

    void open() {
        hosts.add(NetAdres.host(bank.optString("startUrl")));
        wv.loadUrl(bank.optString("startUrl"));
    }

    String appPakket() {
        JSONArray a = bank.optJSONArray("apps");
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            String pkg = a.optString(i);
            try { if (getPackageManager().getLaunchIntentForPackage(pkg) != null) return pkg; } catch (Throwable ignored) { }
        }
        return null;
    }

    void openApp(String pkg) {
        if (!BankLink.appToegestaan(pkg, bank)) return;
        try { Intent i = getPackageManager().getLaunchIntentForPackage(pkg); if (i != null) { appGeopend = System.currentTimeMillis(); startActivity(i); } }
        catch (Throwable t) { Toast.makeText(this, Taal.tx(this, Taal.T("Openen lukt niet")), Toast.LENGTH_SHORT).show(); }
    }

    /** De regel in de balk (een Nederlandse tekst of een ingevulde tekst uit het woordenboek). */
    void zet(String nl) { h.post(() -> { if (status != null) status.setText(Taal.tx(this, nl)); }); }

    /** Staat de website nu op een pagina van de bank (klaar met laden)? Alleen dan mag de robot iets doen. */
    boolean bijDeBank() { return geladen && BankLink.toegestaan(paginaUrl, bank); }

    @Override protected void onStop() { super.onStop(); if (!isFinishing()) wegSinds = System.currentTimeMillis(); }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (bank != null) wisSporen();
        if (vensters != null) vensters.dicht();
        SiteVenster.weg(wv);
        wv = null;
        super.onDestroy();
    }

    /** Sessie bij de bank afsluiten op de telefoon: cookies, opgeslagen websitegegevens en de cache van de bank weg. */
    private void wisSporen() {
        try { if (wv != null) { wv.clearCache(true); wv.clearHistory(); wv.clearFormData(); } } catch (Throwable ignored) { }
        CookieManager cm = CookieManager.getInstance();
        JSONArray dom = bank.optJSONArray("domeinen");
        List<String> alle = new ArrayList<>(hosts);
        for (String hst : alle) {
            String u = "https://" + hst;
            try { WebStorage.getInstance().deleteOrigin(u); } catch (Throwable ignored) { }
            String ck = cm.getCookie(u);
            if (ck == null) continue;
            for (String part : ck.split(";")) {
                String naam = part.split("=", 2)[0].trim();
                if (naam.isEmpty()) continue;
                cm.setCookie(u, naam + "=; Max-Age=0; Path=/");
                cm.setCookie(u, naam + "=; Max-Age=0; Path=/; Secure"); // __Host-/__Secure-cookies verdwijnen alleen met Secure
                if (dom != null) for (int i = 0; i < dom.length(); i++) {
                    cm.setCookie(u, naam + "=; Max-Age=0; Path=/; Domain=." + dom.optString(i));
                    cm.setCookie(u, naam + "=; Max-Age=0; Path=/; Secure; Domain=." + dom.optString(i));
                }
            }
        }
        try { wisSessies(cm, bankSites(alle, dom)); } catch (Throwable ignored) { }
        try { cm.flush(); } catch (Throwable ignored) { }
    }

    /**
     * Sessiecookies (zonder einddatum) weg, als er niets loopt dat ze nog nodig heeft (Facturen ophalen, het importeren van
     * Bankzaken). Een toepassing kan haar eigen inlog houden (Nieuws), maar nooit iets van {@code sites}, de bank.
     */
    private void wisSessies(CookieManager cm, List<String> sites) {
        ModuleHaak[] haken = ModuleHaak.alle();
        for (ModuleHaak m : haken) try { if (m.websiteBezig()) return; } catch (Throwable ignored) { }
        for (ModuleHaak m : haken) try { if (m.sessiesWissen(getApplicationContext(), cm, sites)) return; } catch (Throwable ignored) { }
        cm.removeSessionCookies(null);
    }

    /** De hosts waar de bank was en de domeinen van de bank: daar komt na het wissen nooit iets terug. */
    static List<String> bankSites(List<String> hosts, JSONArray dom) {
        List<String> s = new ArrayList<>(hosts);
        if (dom != null) for (int i = 0; i < dom.length(); i++) s.add(dom.optString(i));
        return s;
    }

    /** Een nieuw venster van de website: een pagina van de bank in het hoofdvenster openen, al het andere niet. */
    private static final class Opvang implements SiteVenster.Opvang {
        private final BankVenster a;
        Opvang(BankVenster a) { this.a = a; }
        @Override public void adres(String url) {
            if (BankLink.toegestaan(url, a.bank)) a.h.post(() -> { if (a.wv != null) a.wv.loadUrl(url); });
        }
        @Override public void bestand(String url, String cd) { a.bestand(url, cd); }
    }

    private static final class Client extends WebViewClient {
        private final BankVenster a;
        Client(BankVenster a) { this.a = a; }
        @Override public void onPageStarted(WebView v, String url, Bitmap fav) { a.geladen = false; a.paginaUrl = url == null ? "" : url; a.begint(); }
        @Override public void onPageFinished(WebView v, String url) {
            a.paginaUrl = url == null ? "" : url;
            a.geladen = true;
            if (BankLink.toegestaan(url, a.bank)) { a.hosts.add(NetAdres.host(url)); a.bankpagina(v); }
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            Uri u = req.getUrl();
            String s = u.toString();
            if (BankLink.toegestaan(s, a.bank)) { a.hosts.add(NetAdres.host(s)); return false; }
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (scheme.equals("https") || scheme.equals("http")) a.zet(Taal.T("Een andere website dan die van je bank is geblokkeerd"));
            else a.naarBankApp(u, scheme);
            return true;
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            if (v == a.wv) { a.wv = null; a.vastgelopen(); }
            SiteVenster.weg(v);
            return true;
        }
    }

    /** Inloggen of ondertekenen met de app van de bank: alleen die app (uit de lijst) mag de website openen. */
    private void naarBankApp(Uri u, String scheme) {
        try {
            Intent i = scheme.equals("intent") ? Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, u);
            // Geen rechten of bestanden meegeven: alleen de app van de bank openen
            Uri data = i.getData();
            if (data != null && data.getScheme() != null && data.getScheme().toLowerCase(Locale.ROOT).matches("content|file|android\\.resource")) return;
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setClipData(null);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.setComponent(null);
            i.setSelector(null);
            String pkg = i.getPackage();
            if (pkg == null) { android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(i, 0); if (ri != null && ri.activityInfo != null) pkg = ri.activityInfo.packageName; }
            if (BankLink.appToegestaan(pkg, bank)) { i.setPackage(pkg); appGeopend = System.currentTimeMillis(); startActivity(i); }
        } catch (Throwable ignored) { }
    }
}
