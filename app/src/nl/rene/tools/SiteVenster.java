package nl.rene.tools;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Message;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Eén veilig venster voor websites van buiten (28-12-2026): de instellingen, de balk, het opvangen van nieuwe vensters en
 * het opruimen, die elk venster (bank, betalen, facturen, nieuws, veilig openen) eerst zelf had. Alles begint streng; een
 * venster dat meer nodig heeft, zet dat zelf zichtbaar aan. Welke adressen een venster opent, beslist het venster: dat
 * hoort in zijn eigen {@link WebViewClient}. Een website krijgt nooit de brug {@code Android}.
 */
final class SiteVenster {
    private SiteVenster() { }

    /**
     * Strenge instellingen voor een website: geen bestanden of content:-adressen, geen http in een https-pagina, geen nieuwe
     * vensters, geen locatie, geen geluid zonder tik, niets van formulieren bewaren. {@code derden} = cookies van andere sites.
     */
    @SuppressLint("SetJavaScriptEnabled")
    static WebSettings streng(WebView wv, boolean derden) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSaveFormData(false);
        s.setGeolocationEnabled(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, derden);
        return s;
    }

    /** Nieuwe vensters van de website toelaten: alleen samen met {@link Vensters}, die het adres opvangt. */
    static void nieuweVensters(WebSettings s) {
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
    }

    /** Zich melden als gewone Chrome: sommige inlogpagina's weigeren een "WebView". Geeft de naam terug. */
    static String alsBrowser(WebSettings s) {
        String ua = s.getUserAgentString().replace("; wv)", ")").replaceAll("Version/[0-9.]+ ", "");
        s.setUserAgentString(ua);
        return ua;
    }

    /** Een leeg antwoord: wat een website niet mag laden. */
    static WebResourceResponse leeg() { return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0])); }

    /** Uitkomst van evaluateJavascript (een JSON-waarde) als gewone tekst. */
    static String str(String v) {
        if (v == null || v.equals("null") || v.isEmpty()) return "";
        if (!v.startsWith("\"")) return v;
        try { return new JSONArray("[" + v + "]").optString(0, ""); } catch (Exception e) { return ""; }
    }

    /** Uit het scherm halen en opruimen, ook als de weergave net vastliep. */
    static void weg(WebView v) {
        if (v == null) return;
        try { v.stopLoading(); } catch (Throwable ignored) { }
        try { ViewGroup p = (ViewGroup) v.getParent(); if (p != null) p.removeView(v); } catch (Throwable ignored) { }
        try { v.destroy(); } catch (Throwable ignored) { }
    }

    static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + .5f); }

    /** Het hele scherm: van boven naar beneden, buiten de balken van Android. */
    static LinearLayout wortel(Activity a) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            v.setPadding(ins.getSystemWindowInsetLeft(), ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetRight(), ins.getSystemWindowInsetBottom());
            return ins.consumeSystemWindowInsets();
        });
        return root;
    }

    /** De website onder wat er al in het scherm staat. */
    static void toon(Activity a, LinearLayout wortel, WebView wv) {
        wortel.addView(wv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        a.setContentView(wortel);
    }

    /** De balk boven de website: een titel, een regel met wat er gebeurt (de schermlezer leest hem voor) en knoppen. */
    static final class Balk {
        final LinearLayout wortel, balk;
        final TextView titel, status;

        Balk(Activity a, String titelTekst, String statusTekst) {
            wortel = wortel(a);
            int p = dp(a, 12);
            balk = new LinearLayout(a);
            balk.setOrientation(LinearLayout.HORIZONTAL);
            balk.setGravity(Gravity.CENTER_VERTICAL);
            balk.setPadding(p, p / 2, p / 2, p / 2);
            LinearLayout tekst = new LinearLayout(a);
            tekst.setOrientation(LinearLayout.VERTICAL);
            titel = new TextView(a);
            titel.setText(titelTekst);
            titel.setTypeface(Typeface.DEFAULT_BOLD);
            titel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            status = new TextView(a);
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            status.setText(statusTekst);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            tekst.addView(titel);
            tekst.addView(status);
            balk.addView(tekst, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            wortel.addView(balk);
        }

        Button knop(String tekst, View.OnClickListener tik) {
            Button k = new Button(balk.getContext());
            k.setText(tekst);
            k.setOnClickListener(tik);
            balk.addView(k);
            return k;
        }
    }

    /**
     * Wat een website vraagt, krijgt ze niet: geen vraag die ongezien bevestigd wordt, geen camera, microfoon, locatie of
     * bestand. Een venster dat iets wil melden of tonen, breidt dit uit.
     */
    static class Chrome extends WebChromeClient {
        @Override public boolean onJsAlert(WebView v, String url, String m, JsResult r) { r.confirm(); return true; }
        @Override public boolean onJsConfirm(WebView v, String url, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsPrompt(WebView v, String url, String m, String d, JsPromptResult r) { r.cancel(); return true; }
        @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
        @Override public void onGeolocationPermissionsShowPrompt(String van, GeolocationPermissions.Callback cb) { cb.invoke(van, false, false); }
        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) { cb.onReceiveValue(null); return true; }
    }

    /** Wat er gebeurt met een venster dat de website opent. */
    interface Opvang {
        /** Het adres waar het nieuwe venster heen wilde. */
        void adres(String url);
        /** Het nieuwe venster was meteen een bestand (cd = Content-Disposition). */
        default void bestand(String url, String cd) { }
    }

    /**
     * Vensters die de website opent (vaak het bestand zelf): het adres opvangen en het venster meteen weer weg, zonder dat
     * er iets laadt of een script draait. Alleen op de hoofdthread.
     */
    static final class Vensters {
        private static final long HOOGUIT_MS = 30_000;
        private final Context c;
        private final Handler h;
        private final Opvang opvang;
        private final List<WebView> open = new ArrayList<>();

        Vensters(Context c, Handler h, Opvang opvang) { this.c = c; this.h = h; this.opvang = opvang; }

        /** Vanuit onCreateWindow. */
        boolean nieuw(Message msg) {
            WebView kind = new WebView(c);
            open.add(kind);
            WebSettings s = kind.getSettings();
            s.setJavaScriptEnabled(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            kind.setWebViewClient(new Kind(this));
            kind.setDownloadListener((url, agent, cd, mime, len) -> { opvang.bestand(url, cd); straksWeg(kind, 0); });
            ((WebView.WebViewTransport) msg.obj).setWebView(kind);
            msg.sendToTarget();
            straksWeg(kind, HOOGUIT_MS);
            return true;
        }

        private void straksWeg(WebView v, long ms) { h.postDelayed(() -> dicht(v), ms); }

        private void dicht(WebView v) { if (open.remove(v)) weg(v); }

        /** Het hoofdvenster gaat dicht: wat nog open is mee. */
        void dicht() { for (WebView v : new ArrayList<>(open)) dicht(v); }

        private void vang(WebView v, String url) {
            if (open.contains(v)) opvang.adres(url);
            straksWeg(v, 0);
        }
    }

    private static final class Kind extends WebViewClient {
        private final Vensters w;
        Kind(Vensters w) { this.w = w; }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) { w.vang(v, req.getUrl().toString()); return true; }
        @Override public void onPageStarted(WebView v, String url, Bitmap fav) {
            if (url == null || url.startsWith("about:")) return;
            v.stopLoading();
            w.vang(v, url);
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { w.dicht(v); return true; }
    }
}
