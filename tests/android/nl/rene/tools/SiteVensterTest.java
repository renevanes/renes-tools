package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JsPromptResult;
import android.webkit.PermissionRequest;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.junit.After;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/** Het venster voor websites van buiten: de strenge instellingen, nieuwe vensters, en wat de bankvensters delen. */
public final class SiteVensterTest extends Toestel {

    /** Pagina's van Tools zelf (uit de APK of een vaste tekst); elk ander venster met een WebView toont een website van buiten. */
    private static final List<String> EIGEN_PAGINA = Arrays.asList("MainActivity", "HomeActivity", "NeutralActivity", "WachtwoordScanActivity");
    /** De WebView gaat naar {@link FacturenRun}, die de instellingen zet. */
    private static final List<String> VIA_ANDER = Collections.singletonList("FacturenActivity");

    @After public void opruimen() {
        ProefBank.zonderBank = false;
        Bank.linking = false;
        CookieManager.getInstance().removeAllCookies(null);
    }

    /** Wat Android zelf niet teruggeeft, wel de nagebootste instellingen (RoboWebSettings). */
    static boolean stand(WebSettings s, String naam) throws Exception {
        java.lang.reflect.Method m = s.getClass().getMethod(naam);
        m.setAccessible(true);
        return (Boolean) m.invoke(s);
    }

    static void streng(WebSettings s) throws Exception {
        assertFalse(stand(s, "getGeolocationEnabled"));
        assertFalse(s.getAllowFileAccess());
        assertFalse(s.getAllowContentAccess());
        assertFalse(s.getSaveFormData());
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, s.getMixedContentMode());
        assertTrue(s.getMediaPlaybackRequiresUserGesture());
    }

    @Test public void strengeInstellingen() throws Exception {
        WebView wv = new WebView(c);
        WebSettings s = wv.getSettings();
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setSaveFormData(true);
        s.setGeolocationEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        SiteVenster.streng(wv, false);
        streng(s);
        assertFalse(s.supportMultipleWindows());
        assertFalse(s.getJavaScriptCanOpenWindowsAutomatically());
    }

    @Test public void alsGewoneBrowser() {
        WebSettings s = new WebView(c).getSettings();
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 16; Proef; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/140.0.0.0 Mobile Safari/537.36");
        String ua = SiteVenster.alsBrowser(s);
        assertEquals("Mozilla/5.0 (Linux; Android 16; Proef) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36", ua);
        assertEquals(ua, s.getUserAgentString());
    }

    @Test public void antwoordVanEenPagina() {
        assertEquals("", SiteVenster.str(null));
        assertEquals("", SiteVenster.str("null"));
        assertEquals("12", SiteVenster.str("12"));
        assertEquals("a \"b\" é", SiteVenster.str("\"a \\\"b\\\" \\u00e9\""));
    }

    /** Elk nieuw venster met een website van buiten gebruikt de gedeelde instellingen, en krijgt nooit de brug Android. */
    @Test public void elkVensterGebruiktDeGedeeldeInstellingen() throws Exception {
        TreeSet<String> gezien = new TreeSet<>();
        for (File f : new File("app/src/nl/rene/tools").listFiles((d, n) -> n.endsWith(".java"))) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), k = f.getName().replace(".java", "");
            if (!s.matches("(?s).*(new WebView\\(|extends WebView\\b).*") || k.equals("SiteVenster") || EIGEN_PAGINA.contains(k)) continue;
            gezien.add(k);
            assertTrue(k + " gebruikt SiteVenster.streng", VIA_ANDER.contains(k) || s.contains("SiteVenster.streng("));
            assertFalse(k + ": brug Android", s.contains("\"Android\")"));
            assertFalse(k + ": gebruikt SiteVenster.Chrome", s.contains("extends WebChromeClient") || s.contains("new WebChromeClient"));
            // De nagebootste telefoon bewaart de keuze voor cookies van derden niet: alleen deze vensters mogen iets anders dan "uit"
            assertEquals(k + ": cookies van derden", k.equals("FacturenRun") || k.equals("NieuwsInlogActivity") || VIA_ANDER.contains(k), !s.contains("SiteVenster.streng(wv, false)"));
            assertFalse(k + ": geen eigen vensters opvangen", s.contains("WebViewTransport"));
        }
        assertEquals(new TreeSet<>(Arrays.asList("BankVenster", "FacturenActivity", "FacturenRun", "NieuwsCookiesActivity", "NieuwsInlogActivity", "VeiligOpenenActivity")), gezien);
    }

    /** Welke vensters van de standaard (alles nee) afwijken, staat hier: een nieuwe uitzondering is een bewuste keuze. */
    @Test public void vragenVanDeWebsite() throws Exception {
        WebView wv = new WebView(c);
        SiteVenster.Chrome g = new SiteVenster.Chrome();
        String u = "https://a.example/";
        assertEquals("ja nee nee", antwoord(g));
        String[] toe = {""};
        g.onGeolocationPermissionsShowPrompt(u, (van, mag, onthoud) -> toe[0] = mag + " " + onthoud);
        assertEquals("false false", toe[0]);
        List<Object> bestand = new ArrayList<>();
        assertTrue(g.onShowFileChooser(wv, bestand::add, null));
        assertEquals(Collections.singletonList(null), bestand);
        Toestemming t = new Toestemming();
        g.onPermissionRequest(t);
        assertEquals("nee", t.uitkomst);
        // Betalen: Rene ziet de melding of vraag van de bank zelf; Facturen: de robot bevestigt, anders blijft hij hangen
        assertEquals("rene rene nee", antwoord(new BetaalLinkActivity.Chrome(null)));
        assertEquals("ja ja nee", antwoord(new FacturenRun.Chrome(null)));
        assertEquals("ja nee nee", antwoord(new BankLinkActivity.Chrome(null)));
    }

    /** Alert, confirm en prompt: "ja" (bevestigd), "nee" (geweigerd) of "rene" (Android laat hem zien). */
    private String antwoord(SiteVenster.Chrome g) throws Exception {
        WebView wv = new WebView(c);
        String u = "https://a.example/";
        JsPromptResult[] r = new JsPromptResult[3];
        Class<?> ontvanger = Class.forName("android.webkit.JsResult$ResultReceiver"); // verborgen in Android
        Object leeg = java.lang.reflect.Proxy.newProxyInstance(ontvanger.getClassLoader(), new Class<?>[] { ontvanger }, (o, m, x) -> null);
        for (int i = 0; i < 3; i++) r[i] = JsPromptResult.class.getConstructor(ontvanger).newInstance(leeg);
        boolean[] zelf = { g.onJsAlert(wv, u, "m", r[0]), g.onJsConfirm(wv, u, "m", r[1]), g.onJsPrompt(wv, u, "m", "", r[2]) };
        StringBuilder uit = new StringBuilder();
        for (int i = 0; i < 3; i++) uit.append(i == 0 ? "" : " ").append(!zelf[i] ? "rene" : (Boolean) JsPromptResult.class.getMethod("getResult").invoke(r[i]) ? "ja" : "nee");
        return uit.toString();
    }

    private static final class Toestemming extends PermissionRequest {
        String uitkomst = "";
        @Override public Uri getOrigin() { return Uri.parse("https://a.example"); }
        @Override public String[] getResources() { return new String[] { RESOURCE_VIDEO_CAPTURE }; }
        @Override public void grant(String[] r) { uitkomst = "ja"; }
        @Override public void deny() { uitkomst = "nee"; }
    }

    // ---------- nieuwe vensters ----------

    private static final class Vanger implements SiteVenster.Opvang {
        final List<String> l = new ArrayList<>();
        @Override public void adres(String url) { l.add("adres " + url); }
        @Override public void bestand(String url, String cd) { l.add("bestand " + url + " " + cd); }
    }

    private WebView kind(SiteVenster.Vensters v) {
        WebView.WebViewTransport t = new WebView(c).new WebViewTransport();
        Message m = Message.obtain(new Handler(Looper.getMainLooper()), 1, t);
        assertTrue(v.nieuw(m));
        assertNotNull(t.getWebView());
        return t.getWebView();
    }

    @Test public void nieuwVensterVangtAlleenHetAdres() {
        Vanger o = new Vanger();
        SiteVenster.Vensters v = new SiteVenster.Vensters(c, new Handler(Looper.getMainLooper()), o);
        WebView een = kind(v);
        assertFalse(een.getSettings().getJavaScriptEnabled());
        assertFalse(een.getSettings().getAllowFileAccess());
        assertFalse(een.getSettings().getAllowContentAccess());
        WebViewClient k = een.getWebViewClient();
        k.onPageStarted(een, "about:blank", null);
        assertTrue(o.l.isEmpty());
        assertTrue(k.shouldOverrideUrlLoading(een, vraag("https://a.example/1", true)));
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(shadowOf(een).wasDestroyCalled());
        k.onPageStarted(een, "https://a.example/2", null); // al weg: telt niet meer
        WebView twee = kind(v);
        shadowOf(twee).getDownloadListener().onDownloadStart("https://a.example/f", "ua", "attachment; filename=f.pdf", "application/pdf", 1);
        assertEquals(Arrays.asList("adres https://a.example/1", "bestand https://a.example/f attachment; filename=f.pdf"), o.l);
    }

    @Test public void vensterGaatVanzelfOfMetHetHoofdvensterDicht() {
        SiteVenster.Vensters v = new SiteVenster.Vensters(c, new Handler(Looper.getMainLooper()), new Vanger());
        WebView een = kind(v);
        shadowOf(Looper.getMainLooper()).idleFor(29, TimeUnit.SECONDS);
        assertFalse(shadowOf(een).wasDestroyCalled());
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
        assertTrue(shadowOf(een).wasDestroyCalled());
        WebView twee = kind(v);
        v.dicht();
        assertTrue(shadowOf(twee).wasDestroyCalled());
    }

    // ---------- de bank ----------

    static WebResourceRequest vraag(String url, boolean hoofd) {
        return new WebResourceRequest() {
            @Override public Uri getUrl() { return Uri.parse(url); }
            @Override public boolean isForMainFrame() { return hoofd; }
            @Override public boolean isRedirect() { return false; }
            @Override public boolean hasGesture() { return true; }
            @Override public String getMethod() { return "GET"; }
            @Override public Map<String, String> getRequestHeaders() { return Collections.emptyMap(); }
        };
    }

    @Test public void bankvensterBlijftBijDeBank() throws Exception {
        ProefBank a = Robolectric.buildActivity(ProefBank.class).setup().get();
        assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
        streng(a.wv.getSettings());
        WebViewClient k = a.wv.getWebViewClient();
        assertFalse(k.shouldOverrideUrlLoading(a.wv, vraag("https://www.bank.example/x", true)));
        for (String u : new String[] { "https://bank.example.elders.example/", "http://bank.example/", "https://elders.example/" })
            assertTrue(u, k.shouldOverrideUrlLoading(a.wv, vraag(u, true)));
        // een andere app gaat niet open, ook niet via intent: en ook niet met een bestand erbij
        for (String u : new String[] { "tel:0101234567", "intent://x#Intent;scheme=proef;package=nl.elders.app;end",
                "intent://x#Intent;scheme=content;package=nl.proef.bank;end" }) assertTrue(u, k.shouldOverrideUrlLoading(a.wv, vraag(u, true)));
        assertNull(shadowOf(a).getNextStartedActivity());
        assertTrue(k.shouldOverrideUrlLoading(a.wv, vraag("intent://x#Intent;scheme=proefbank;package=nl.proef.bank;component=nl.proef.bank/.Diep;end", true)));
        Intent i = shadowOf(a).getNextStartedActivity();
        assertEquals("nl.proef.bank", i.getPackage());
        assertNull(i.getComponent());
        WebView wv = a.wv;
        assertTrue(k.onRenderProcessGone(wv, null));
        assertEquals(1, a.vast);
        assertNull(a.wv);
        assertTrue(shadowOf(wv).wasDestroyCalled());
    }

    /** Een nieuw venster van de website: alleen een pagina van de bank gaat door naar het hoofdvenster. */
    @Test public void nieuwVensterAlleenNaarDeBank() {
        ProefBank a = Robolectric.buildActivity(ProefBank.class).setup().get();
        WebView een = kind(a.vensters);
        een.getWebViewClient().shouldOverrideUrlLoading(een, vraag("https://elders.example/", true));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("https://bank.example/", shadowOf(a.wv).getLastLoadedUrl());
        WebView twee = kind(a.vensters);
        twee.getWebViewClient().shouldOverrideUrlLoading(twee, vraag("https://www.bank.example/b", true));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("https://www.bank.example/b", shadowOf(a.wv).getLastLoadedUrl());
    }

    /** Na de bank zijn alle sessies weg, behalve de inlog bij een nieuwsbron (NieuwsHaak). */
    @Test public void naDeBankBlijftDeInlogBijNieuws() throws Exception {
        assertTrue(Nieuws.dir(c).mkdirs());
        Files.write(new File(Nieuws.dir(c), "bronnen.json").toPath(), "{\"standaard\":{\"aireport\":true},\"instellingen\":{\"aireport\":{\"inlog\":true}}}".getBytes(StandardCharsets.UTF_8));
        CookieManager cm = CookieManager.getInstance();
        ActivityController<ProefBank> ac = Robolectric.buildActivity(ProefBank.class).setup();
        cm.setCookie("https://www.aireport.nl/", "inlog=1");
        cm.setCookie("https://elders.example", "sessie=1");
        ac.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("inlog=1", cm.getCookie("https://aireport.nl/")); // teruggezet voor de hele site (Domain=aireport.nl)
        assertNull(cm.getCookie("https://elders.example"));
    }

    @Test public void naDeBankAllesWeg() {
        CookieManager cm = CookieManager.getInstance();
        ActivityController<ProefBank> ac = Robolectric.buildActivity(ProefBank.class).setup();
        cm.setCookie("https://bank.example", "sessie=1");
        cm.setCookie("https://elders.example", "sessie=1");
        ac.pause().stop().destroy();
        assertNull(cm.getCookie("https://bank.example"));
        assertNull(cm.getCookie("https://elders.example"));
    }

    /** Loopt er nog iets met een inlog (Facturen, Bankzaken), dan blijven de andere sessies staan; de bank gaat wel weg. */
    @Test public void sessiesBlijvenZolangErIetsLoopt() {
        CookieManager cm = CookieManager.getInstance();
        ActivityController<ProefBank> ac = Robolectric.buildActivity(ProefBank.class).setup();
        cm.setCookie("https://bank.example", "sessie=1");
        cm.setCookie("https://elders.example", "sessie=1");
        Bank.linking = true;
        ac.pause().stop().destroy();
        assertEquals("sessie=", cm.getCookie("https://bank.example")); // leeg en verlopen (de nagebootste telefoon kijkt niet naar Max-Age)
        assertEquals("sessie=1", cm.getCookie("https://elders.example"));
    }

    /** Meteen weer dicht (onbekende bank): opruimen valt niet om. */
    @Test public void zonderBankMeteenDicht() {
        ProefBank.zonderBank = true;
        ActivityController<ProefBank> ac = Robolectric.buildActivity(ProefBank.class).create();
        assertTrue(ac.get().isFinishing());
        ac.destroy();
    }
}
