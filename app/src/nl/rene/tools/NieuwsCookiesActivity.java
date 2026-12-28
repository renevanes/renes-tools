package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Nieuws: de cookiekeuze voor een site die zijn artikelpagina's pas laat zien als je die gemaakt hebt (Tweakers, via de
 * toestemmingspagina van DPG Media). Rene kiest zelf op de echte pagina; Tools klikt niets aan. De WebView bewaart de
 * cookies, en {@link Nieuws#beelden} stuurt die van de site zelf mee als hij een artikelpagina ophaalt. Alleen https en
 * alleen de hosts van de bron ({@link Nieuws#cookieAdres}); als pagina alleen die voor de keuze ({@link Nieuws#cookieStap}),
 * zodat inloggen of rondkijken op de site hier niet kan. Het venster sluit vanzelf als {@link Nieuws#cookieVenster} "klaar" zegt.
 */
public class NieuwsCookiesActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    WebView wv;
    private TextView status;
    String bron = "", start = "";
    /** Origins die geladen zijn: bij het sluiten gaan hun websitegegevens weg (de cookies blijven). */
    final Set<String> origins = Collections.synchronizedSet(new HashSet<>());
    volatile boolean keuzeGezien = false, bewaard = false, klaar = false;
    /** De pagina die niet laadde (de foutmelding komt soms vóór onPageStarted van die pagina). */
    volatile String foutAdres = null;
    /** De namen van de cookies van de site toen de toestemmingspagina er stond: pas met nieuwe namen is de keuze echt bewaard. */
    private String koekjesVoor = null;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        String id = getIntent().getStringExtra("bron");
        String[] cfg = id == null ? null : Nieuws.paginaBron(id);
        if (cfg == null) { finish(); return; }
        bron = id;
        start = cfg[2];

        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE); // de eigen balk zegt al waar je bent
        SiteVenster.Balk balk = new SiteVenster.Balk(this, Taal.t(this, "Cookiekeuze voor {naam}", "naam", cfg[1]),
                Taal.t(this, "Kies op de pagina welke cookies je toestaat. Log hier niet in. Daarna sluit dit venster vanzelf."));
        status = balk.status;
        balk.knop(Taal.t(this, "Klaar"), v -> sluit());
        wv = new WebView(this);
        SiteVenster.toon(this, balk.wortel, wv);
        // De site bewaart de keuze zelf (via /privacy-gate/…); geen cookies van derden, zodat DPG Media je niet over sites heen volgt
        SiteVenster.streng(wv, false);
        wv.setWebViewClient(new Client(this, bron));
        wv.setWebChromeClient(new SiteVenster.Chrome());
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, (android.window.OnBackInvokedCallback) this::terug);
        wv.loadUrl(cfg[2]);
    }

    void zet(String s) { h.post(() -> { if (status != null) status.setText(s); }); }

    void sluit() {
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
        setResult(RESULT_OK);
        finish();
    }

    void terug() {
        if (wv != null && wv.canGoBack()) wv.goBack();
        else sluit();
    }

    /** Een adres dat geladen wordt: de origin onthouden (om op te ruimen). */
    void geladenVan(String url) {
        try { URL u = new URL(url); origins.add(u.getProtocol() + "://" + u.getHost()); } catch (Throwable ignored) { }
    }

    /** De pagina gaat naar {@code url} (ook via een doorverwijzing): onthouden of de toestemmingspagina en het bewaren voorbij kwamen. */
    void onderweg(String url) {
        String stap = Nieuws.cookieStap(bron, url);
        if (stap.equals("keuze")) keuzeGezien = true;
        else if (stap.equals("bewaar")) bewaard = true;
    }

    /** Een nieuwe pagina wordt aangevraagd: een eerdere fout telt niet meer. */
    void nieuwePagina(String url) {
        foutAdres = null;
        onderweg(url);
    }

    String koekjes() {
        try { return Nieuws.koekjesNamen(CookieManager.getInstance().getCookie(start)); } catch (Throwable e) { return ""; }
    }

    /** De pagina is geladen: wat het venster nu zegt, en of het klaar is. */
    void geladen(String url) {
        if (klaar || url == null) return;
        boolean fout = url.equals(foutAdres);
        if (!fout) onderweg(url);
        String nu = koekjes();
        switch (Nieuws.cookieVenster(bron, url, keuzeGezien, bewaard, fout, koekjesVoor != null && !nu.equals(koekjesVoor))) {
            case "kiezen":
                if (koekjesVoor == null) koekjesVoor = nu;
                zet(Taal.t(this, "Kies op de pagina welke cookies je toestaat. Log hier niet in. Daarna sluit dit venster vanzelf."));
                break;
            case "klaar":
                klaar = true;
                zet(Taal.t(this, "Je keuze is bewaard."));
                h.postDelayed(this::sluit, 1500);
                break;
            case "nagaan": zet(Taal.t(this, "Klaar met kiezen? Tik dan op Klaar.")); break;
            case "al": zet(Taal.t(this, "Je cookiekeuze is al gemaakt. Tik op Klaar.")); break;
            default: break;
        }
    }

    void laadFout(String url) {
        foutAdres = url;
        zet(Taal.t(this, "De pagina laden lukte niet. Controleer de verbinding en probeer het opnieuw."));
    }

    void geblokkeerd() { zet(Taal.t(this, "Dit venster opent alleen de pagina's voor de cookiekeuze.")); }

    @Override
    public void onBackPressed() { terug(); }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
        SiteVenster.weg(wv);
        wv = null;
        // Opgeslagen websitegegevens weg; de cookies met de keuze blijven
        for (String o : new ArrayList<>(origins)) try { WebStorage.getInstance().deleteOrigin(o); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    static final class Client extends WebViewClient {
        final NieuwsCookiesActivity a;
        final String bron;
        Client(NieuwsCookiesActivity a, String bron) { this.a = a; this.bron = bron; }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
            try {
                String u = req.getUrl().toString();
                if (req.isForMainFrame() ? !Nieuws.cookieStap(bron, u).isEmpty() : Nieuws.cookieAdres(bron, u)) {
                    a.geladenVan(u);
                    if (req.isForMainFrame()) a.nieuwePagina(u);
                    return null;
                }
                if (req.isForMainFrame()) a.geblokkeerd();
            } catch (Throwable ignored) { }
            return SiteVenster.leeg();
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            String u = req.getUrl().toString();
            if (req.isForMainFrame() ? !Nieuws.cookieStap(bron, u).isEmpty() : Nieuws.cookieAdres(bron, u)) {
                if (req.isForMainFrame()) a.nieuwePagina(u);
                return false;
            }
            if (req.isForMainFrame()) a.geblokkeerd();
            else a.zet(Taal.t(a, "Een andere website is geblokkeerd"));
            return true;
        }
        @Override public void onPageStarted(WebView v, String url, Bitmap fav) {
            if (url != null && !url.equals(a.foutAdres)) a.onderweg(url);
        }
        @Override public void onPageFinished(WebView v, String url) { a.geladen(url); }
        @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
            if (req.isForMainFrame()) a.laadFout(req.getUrl().toString());
        }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse res) {
            if (req.isForMainFrame() && res != null && res.getStatusCode() >= 400) a.laadFout(req.getUrl().toString());
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            a.zet(Taal.t(a, "De website liep vast. Probeer het opnieuw."));
            SiteVenster.weg(v);
            a.wv = null;
            return true;
        }
    }
}
