package nl.rene.tools;

import nl.rene.kern.Taal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Veilig openen: een link bekijken in een afgeschermd venster. Het draait in een eigen proces (":veilig") met een eigen
 * opslag voor de WebView (cookies, cache, websitegegevens), die bij het sluiten en bij het volgende openen helemaal weg
 * gaat. Geen brug naar de app, geen camera, microfoon of locatie, geen downloads, geen andere apps openen, alleen http(s)
 * naar openbare adressen (nooit het toestel of het thuisnetwerk), geen formulieren versturen en niet typen in wachtwoord-,
 * pincode- of nummervelden. JavaScript staat uit; Rene kan het per keer aanzetten. Vraagt Android 9 (eigen opslag per proces).
 * Het proces draait onder dezelfde Linux-gebruiker als Tools: het scheidt de opslag en de brug, het is geen zandbak van Android.
 */
public class VeiligOpenenActivity extends Activity {
    static final String EXTRA_URL = "url", EXTRA_JS = "js", PROCES = ":veilig", SUFFIX = "veilig";
    /** Zo lang mag het venster uit beeld zijn; daarna gaat het dicht (en de sessie weg). */
    static final long WEG_MS = 10 * 60_000L;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Kijker wv;
    private TextView host, adres, status;
    private Button jsKnop;
    boolean js;
    /** Service workers van een website lopen buiten shouldInterceptRequest (eigen filter, Werker); lukt dat niet, dan blijft JavaScript uit. */
    private boolean werkersDicht;
    /** Het venster van dit proces, voor het filter van de service workers (die gelden voor het hele proces). */
    static volatile VeiligOpenenActivity nu;
    /** Doorverwijzingen van de pagina achter elkaar (een rondje stopt). */
    int omleidingen;
    static final int OPENBAAR = 0, INTERN = 1, ONBEKEND = 2, MAX_OMLEIDINGEN = 20;
    /** Een openbare naam geldt maar even: dezelfde naam kan later naar een ander adres wijzen. */
    static final long OPENBAAR_MS = 10_000L;
    final Set<String> binnen = java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    final Map<String, Long> buiten = new ConcurrentHashMap<>();
    private final Runnable sluitWeg = this::finish;

    /** In het proces ":veilig", vóór er een WebView is: de vorige sessie wissen en een eigen map voor de WebView kiezen. */
    static void procesStart(Application app) {
        if (Build.VERSION.SDK_INT < 28) return;
        // Zolang dit proces leeft, houdt het het slot vast: de app wist dan niets (ruimOp); wist de app net, dan wacht dit even
        try { slot = new RandomAccessFile(slotBestand(app), "rw").getChannel(); slot.lock(); } catch (Throwable ignored) { }
        try { wis(app); } catch (Throwable ignored) { }
        try { WebView.setDataDirectorySuffix(SUFFIX); } catch (Throwable ignored) { }
    }

    /** Het slot van het proces van het venster (open tot het proces stopt). */
    static FileChannel slot;

    static File slotBestand(Context c) { return new File(c.getNoBackupFilesDir(), "veilig-openen.slot"); }

    /** De opslag van het venster: de map van de WebView en zijn cache (de namen die de WebView bij een eigen achtervoegsel kiest). */
    static File[] mappen(Context c) {
        return new File[] { new File(c.getApplicationInfo().dataDir, "app_webview_" + SUFFIX), new File(c.getCacheDir(), "webview_" + SUFFIX) };
    }

    /** Eerst hernoemen (in één keer weg voor de WebView), dan wissen; ook wat een eerder afgebroken wissen achterliet. */
    static void wis(Context c) {
        for (File f : mappen(c)) {
            if (f.exists()) {
                File oud = new File(f.getParentFile(), f.getName() + ".weg" + System.nanoTime());
                weg(f.renameTo(oud) ? oud : f);
            }
            final String voor = f.getName() + ".weg";
            File[] rest = f.getParentFile() == null ? null : f.getParentFile().listFiles((d, n) -> n.startsWith(voor));
            if (rest != null) for (File x : rest) weg(x);
        }
    }

    private static void weg(File f) {
        File[] k = f.isDirectory() ? f.listFiles() : null;
        if (k != null) for (File x : k) weg(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Vanuit de app: wat een vorig venster achterliet weghalen, als het venster niet meer open is. */
    static void ruimOp(Context c) {
        boolean er = false;
        for (File f : mappen(c)) er |= f.exists();
        if (!er) return;
        RandomAccessFile bestand = null;
        FileLock l = null;
        try {
            bestand = new RandomAccessFile(slotBestand(c), "rw");
            l = bestand.getChannel().tryLock();
            if (l != null) wis(c); // anders is het venster open (of start het net)
        } catch (Throwable ignored) {
        } finally {
            try { if (l != null) l.release(); } catch (Throwable ignored) { }
            try { if (bestand != null) bestand.close(); } catch (Throwable ignored) { }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        setTheme(Build.VERSION.SDK_INT >= 29 ? android.R.style.Theme_DeviceDefault_DayNight : android.R.style.Theme_DeviceDefault_Light);
        super.onCreate(b);
        LinkControle.Adres a = adres(b != null ? b.getString(EXTRA_URL) : null);
        if (a == null) a = adres(getIntent().getStringExtra(EXTRA_URL));
        if (Build.VERSION.SDK_INT < 28 || a == null || !App.procesNaam().endsWith(PROCES)) { finish(); return; }
        js = b != null ? b.getBoolean(EXTRA_JS, false) : getIntent().getBooleanExtra(EXTRA_JS, false);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        try {
            ServiceWorkerController sw = ServiceWorkerController.getInstance();
            ServiceWorkerWebSettings ss = sw.getServiceWorkerWebSettings();
            ss.setAllowContentAccess(false);
            ss.setAllowFileAccess(false);
            sw.setServiceWorkerClient(new Werker());
            werkersDicht = true;
        } catch (Throwable e) { js = false; }
        nu = this;
        bouw();
        if (b == null) try {
            // Mocht het proces nog van een vorige keer leven: begin toch leeg (na draaien of een ander formaat juist niet)
            CookieManager.getInstance().removeAllCookies(null);
            WebStorage.getInstance().deleteAllData();
            wv.clearCache(true);
            wv.clearHistory();
        } catch (Throwable ignored) { }
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(js);
        s.setDomStorageEnabled(js);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSaveFormData(false);
        s.setGeolocationEnabled(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv)", ")").replaceAll("Version/[0-9.]+ ", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, false);
        if (Build.VERSION.SDK_INT >= 26) wv.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        wv.setWebViewClient(new Client(this));
        wv.setWebChromeClient(new Chrome(this));
        wv.setDownloadListener((u, agent, cd, mime, len) -> meld(Taal.T("Downloaden kan niet in Veilig openen.")));
        wv.bijBlok = () -> meld(Taal.T("Typen in een wachtwoord-, pincode- of nummerveld kan niet in Veilig openen. Vul hier nooit gegevens in."));
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, (android.window.OnBackInvokedCallback) this::terug);
        toonAdres(a.url());
        wv.loadUrl(a.url());
    }

    private static LinkControle.Adres adres(String url) {
        LinkControle.Adres a = url == null ? null : LinkControle.ontleed(url);
        return a == null || a.fout != null ? null : a;
    }

    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putBoolean(EXTRA_JS, js);
        String u = wv == null ? null : wv.getUrl();
        if (u != null && u.length() <= LinkControle.MAX_URL) o.putString(EXTRA_URL, u);
    }

    private void bouw() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            v.setPadding(ins.getSystemWindowInsetLeft(), ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetRight(), ins.getSystemWindowInsetBottom());
            return ins.consumeSystemWindowInsets();
        });
        int p = dp(12);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(p, p / 2, p / 2, p / 4);
        LinearLayout tekst = new LinearLayout(this);
        tekst.setOrientation(LinearLayout.VERTICAL);
        TextView titel = new TextView(this);
        titel.setText(Taal.tx(this, Taal.T("Veilig openen")));
        titel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        host = new TextView(this);
        host.setTypeface(Typeface.DEFAULT_BOLD);
        host.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        host.setSingleLine(true);
        host.setEllipsize(TextUtils.TruncateAt.START);
        adres = new TextView(this);
        adres.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        adres.setSingleLine(true);
        adres.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        adres.setTextIsSelectable(true);
        tekst.addView(titel);
        tekst.addView(host);
        tekst.addView(adres);
        bar.addView(tekst, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        jsKnop = new Button(this);
        jsKnop.setOnClickListener(v -> zetJs(!js));
        bar.addView(jsKnop);
        Button dicht = new Button(this);
        dicht.setText(Taal.tx(this, Taal.T("Sluiten")));
        dicht.setOnClickListener(v -> finish());
        bar.addView(dicht);
        root.addView(bar);
        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setPadding(p, 0, p, p / 2);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);
        wv = new Kijker(this);
        root.addView(wv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        jsTekst();
        status.setText(Taal.tx(this, Taal.T("Afgeschermd: niets van Tools, geen downloads of andere apps, niet inloggen of betalen. Wat je hier doet, is weg zodra je sluit.")));
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    private void jsTekst() {
        jsKnop.setText(Taal.tx(this, js ? Taal.T("JavaScript aan") : Taal.T("JavaScript uit")));
        jsKnop.setContentDescription(Taal.tx(this, js ? Taal.T("JavaScript staat aan; tik om uit te zetten") : Taal.T("JavaScript staat uit; tik om aan te zetten")));
    }

    void zetJs(boolean aan) {
        if (wv == null) return;
        if (aan && !werkersDicht) { meld(Taal.T("JavaScript kan op deze telefoon niet aan in Veilig openen.")); return; }
        js = aan;
        wv.getSettings().setJavaScriptEnabled(aan);
        wv.getSettings().setDomStorageEnabled(aan);
        jsTekst();
        meld(aan ? Taal.T("JavaScript staat aan, alleen in dit venster. Het gaat weer uit als je sluit.") : Taal.T("JavaScript staat uit."));
        wv.reload();
    }

    /** Waar het venster nu is: de naam van de site groot (zoals de browser hem echt gebruikt) en het hele adres klein. */
    void toonAdres(String url) {
        if (url == null || host == null) return;
        LinkControle.Adres a = LinkControle.ontleed(url);
        if (a.fout != null) return;
        String naam = a.unicode.equals(a.ascii) ? a.ascii : a.unicode + "  (" + a.ascii + ")";
        host.setText(("http".equals(a.schema) ? "http://" : "") + naam);
        adres.setText(a.url());
    }

    void meld(String nl) { h.post(() -> { if (status != null) status.setText(Taal.tx(this, nl)); }); }

    void terug() {
        if (wv != null && wv.canGoBack()) wv.goBack();
        else finish();
    }

    @Override public void onBackPressed() { terug(); }

    private static String naam(String h) {
        String n = h == null ? "" : h.toLowerCase(Locale.ROOT);
        return n.startsWith("[") && n.endsWith("]") ? n.substring(1, n.length() - 1) : n;
    }

    private static boolean lokaleNaam(String n) {
        return n.isEmpty() || n.equals("localhost") || n.endsWith(".localhost") || n.endsWith(".local") || n.endsWith(".lan") || n.endsWith(".home")
                || n.endsWith(".internal") || n.endsWith(".arpa") || n.indexOf('.') < 0 && n.indexOf(':') < 0;
    }

    /** Zonder de naam op te zoeken (voor de hoofdthread): een adres als 192.168.1.1, een lokale naam of wat al als intern bekend is. */
    boolean internZonderOpzoeken(String h) {
        String n = naam(h);
        if (binnen.contains(n) || lokaleNaam(n)) return true;
        LinkControle.Adres a = LinkControle.ontleed("https://" + (n.indexOf(':') >= 0 ? "[" + n + "]" : n) + "/");
        if (a.fout != null) return true;
        if (a.ip == null) return false;
        try { return NetAdres.intern(InetAddress.getByName(a.ip)); } catch (Throwable e) { return true; }
    }

    /** OPENBAAR, INTERN (het toestel, het thuisnetwerk of een ander niet-openbaar adres, ook via een naam) of ONBEKEND. */
    int waar(String h) {
        String n = naam(h);
        if (binnen.contains(n)) return INTERN;
        Long tot = buiten.get(n);
        if (tot != null && tot > System.currentTimeMillis()) return OPENBAAR;
        if (internZonderOpzoeken(n)) return onthoud(n, INTERN);
        try {
            InetAddress[] ips = InetAddress.getAllByName(n);
            if (ips.length == 0) return ONBEKEND;
            for (InetAddress ia : ips) if (NetAdres.intern(ia)) return onthoud(n, INTERN);
        } catch (java.net.UnknownHostException e) {
            return ONBEKEND;
        } catch (Throwable e) { return onthoud(n, INTERN); }
        return onthoud(n, OPENBAAR);
    }

    private int onthoud(String n, int w) {
        if (w == INTERN && binnen.size() < 500) binnen.add(n);
        if (w == OPENBAAR) {
            if (buiten.size() >= 500) buiten.clear();
            buiten.put(n, System.currentTimeMillis() + OPENBAAR_MS);
        }
        return w;
    }

    @Override protected void onStop() {
        super.onStop();
        if (!isFinishing()) h.postDelayed(sluitWeg, WEG_MS);
    }

    @Override protected void onStart() {
        super.onStart();
        h.removeCallbacks(sluitWeg);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (nu == this) nu = null;
        // Alleen echt dicht (niet bij opnieuw opbouwen na draaien of een ander formaat): dan alles weg, ook het proces
        boolean dicht = isFinishing() && !isChangingConfigurations();
        if (wv != null) {
            try { wv.stopLoading(); } catch (Throwable ignored) { }
            if (dicht) {
                try { wv.clearCache(true); wv.clearHistory(); wv.clearFormData(); } catch (Throwable ignored) { }
                try { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); } catch (Throwable ignored) { }
            }
            try { ((ViewGroup) wv.getParent()).removeView(wv); } catch (Throwable ignored) { }
            try { wv.destroy(); } catch (Throwable ignored) { }
            wv = null;
        }
        super.onDestroy();
        // Het hele proces weg: daarmee is ook alles in het geheugen weg; de app wist daarna de map (ruimOp), anders het volgende venster
        if (dicht && App.procesNaam().endsWith(PROCES)) new Handler(Looper.getMainLooper()).postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
    }

    /** Wachtwoord, pincode, nummer of telefoonnummer: daarin kan niet getypt worden. */
    static boolean gevoelig(int t) {
        int k = t & InputType.TYPE_MASK_CLASS, v = t & InputType.TYPE_MASK_VARIATION;
        if (k == InputType.TYPE_CLASS_NUMBER || k == InputType.TYPE_CLASS_PHONE) return true;
        return k == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
    }

    /** De WebView van het venster: geen toetsenbord, toetsen of plakken in een gevoelig veld. */
    static final class Kijker extends WebView {
        volatile boolean geblokt;
        Runnable bijBlok;

        Kijker(Context c) { super(c); }

        @Override public InputConnection onCreateInputConnection(EditorInfo o) {
            InputConnection ic = super.onCreateInputConnection(o);
            geblokt = ic != null && gevoelig(o.inputType);
            if (!geblokt) return ic;
            if (bijBlok != null) bijBlok.run();
            post(() -> {
                InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
            });
            return null;
        }

        @Override public boolean dispatchKeyEvent(KeyEvent e) {
            if (geblokt && (e.getUnicodeChar() != 0 || e.getKeyCode() == KeyEvent.KEYCODE_DEL || e.getKeyCode() == KeyEvent.KEYCODE_FORWARD_DEL || e.isCtrlPressed())) return true;
            return super.dispatchKeyEvent(e);
        }

        @Override public ActionMode startActionMode(ActionMode.Callback cb, int type) {
            if (geblokt) return null;
            return super.startActionMode(cb, type);
        }

        @Override public ActionMode startActionMode(ActionMode.Callback cb) {
            if (geblokt) return null;
            return super.startActionMode(cb);
        }

        void naarNieuwePagina() { geblokt = false; }
    }

    // ---------- website ----------

    static WebResourceResponse blok() {
        return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private static boolean web(Uri u) {
        String s = u == null || u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        return s.equals("https") || s.equals("http");
    }

    /** Op een draad van de WebView: alleen ophalen (GET/HEAD) en alleen van openbare adressen; null = mag. */
    WebResourceResponse filter(WebResourceRequest req) {
        Uri u = req.getUrl();
        if (!web(u)) return null;
        String m = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
        if (!m.equals("GET") && !m.equals("HEAD")) {
            if (req.isForMainFrame()) meld(Taal.T("Versturen naar de website kan niet in Veilig openen. Vul hier nooit gegevens in."));
            return blok();
        }
        int w = waar(u.getHost());
        if (w != OPENBAAR) {
            if (req.isForMainFrame()) meld(w == ONBEKEND ? Taal.T("Deze website is niet te vinden.") : Taal.T("Deze link wijst naar de telefoon zelf of naar het thuisnetwerk; Tools opent hem niet."));
            return blok();
        }
        return null;
    }

    static final class Client extends WebViewClient {
        final VeiligOpenenActivity a;
        Client(VeiligOpenenActivity a) { this.a = a; }

        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            if (web(req.getUrl())) {
                if (a.internZonderOpzoeken(req.getUrl().getHost())) {
                    a.meld(Taal.T("Deze link wijst naar de telefoon zelf of naar het thuisnetwerk; Tools opent hem niet."));
                    return true;
                }
                if (!req.isForMainFrame()) return false;
                if (!req.isRedirect()) { a.omleidingen = 0; return false; }
                // Een doorverwijzing van de server komt niet langs shouldInterceptRequest: opnieuw laden, dan wel (met de naam opgezocht)
                if (++a.omleidingen > MAX_OMLEIDINGEN) {
                    a.meld(Taal.T("Deze link stuurt steeds weer door; Tools stopt."));
                    return true;
                }
                v.loadUrl(req.getUrl().toString());
                return true;
            }
            if (req.isForMainFrame() || req.hasGesture()) a.meld(Taal.T("Tools opent vanuit Veilig openen geen andere apps of soorten links."));
            return true;
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) { return a.filter(req); }

        @Override public void onPageStarted(WebView v, String url, Bitmap fav) {
            if (v instanceof Kijker) ((Kijker) v).naarNieuwePagina();
            a.toonAdres(url);
        }

        @Override public void doUpdateVisitedHistory(WebView v, String url, boolean herladen) { a.toonAdres(url); }

        @Override public void onReceivedSslError(WebView v, SslErrorHandler hd, SslError e) {
            hd.cancel();
            a.meld(Taal.T("Het certificaat van deze website klopt niet; Tools laadt hem niet."));
        }

        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            try { ((ViewGroup) v.getParent()).removeView(v); v.destroy(); } catch (Throwable ignored) { }
            if (v == a.wv) a.wv = null;
            a.finish();
            return true;
        }
    }

    /** Wat een service worker van de website ophaalt: dezelfde regels als de pagina; zonder venster niets. */
    static final class Werker extends ServiceWorkerClient {
        @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest req) {
            VeiligOpenenActivity a = nu;
            if (a == null) return blok();
            WebResourceResponse r = a.filter(req);
            return r != null || web(req.getUrl()) ? r : blok();
        }
    }

    static final class Chrome extends WebChromeClient {
        final VeiligOpenenActivity a;
        Chrome(VeiligOpenenActivity a) { this.a = a; }
        @Override public void onPermissionRequest(PermissionRequest r) {
            r.deny();
            a.meld(Taal.T("De website vroeg om de camera, de microfoon of iets anders van de telefoon; Tools gaf geen toestemming."));
        }
        @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) { cb.invoke(origin, false, false); }
        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            cb.onReceiveValue(null);
            a.meld(Taal.T("Een bestand kiezen kan niet in Veilig openen."));
            return true;
        }
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gebaar, android.os.Message msg) { return false; }
        // Meldingen en vragen van de website niet tonen: oplichters gebruiken ze om je bang te maken of iets te laten bevestigen
        @Override public boolean onJsAlert(WebView v, String url, String m, JsResult r) { r.confirm(); stil(); return true; }
        @Override public boolean onJsConfirm(WebView v, String url, String m, JsResult r) { r.cancel(); stil(); return true; }
        @Override public boolean onJsPrompt(WebView v, String url, String m, String d, JsPromptResult r) { r.cancel(); stil(); return true; }
        @Override public boolean onJsBeforeUnload(WebView v, String url, String m, JsResult r) { r.confirm(); return true; }
        private void stil() { a.meld(Taal.T("De website wilde een melding of vraag tonen; Tools liet hem weg.")); }
    }
}
