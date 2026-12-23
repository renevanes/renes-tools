package nl.rene.tools;

import nl.rene.kern.Weergave;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.json.JSONObject;

/**
 * Scant de QR-code van een website of van een andere authenticator, met de camera of uit een foto. Alleen te openen door de
 * wachtwoordmanager ({@link WachtwoordAuth#scan}); de uitkomst gaat via het geheugen ({@link #neem}), nooit via een Intent.
 * Een eigen WebView met één pagina uit de app (jsQR erin, geen netwerk) en een kleine eigen brug; FLAG_SECURE. Weggaan
 * (een andere app, het scherm uit) sluit ook de manager.
 */
public final class WachtwoordScanActivity extends Activity {
    static final String BASE = "https://scan.renes-tools.local/";
    private static final int CAMERA = 1, FOTO = 2;
    private static final int MAX_FOTO = 40_000_000;

    /** De uitkomst van de laatste keer scannen; één keer op te halen. */
    private static WachtwoordOtp.Gelezen uit;
    static synchronized WachtwoordOtp.Gelezen neem() { WachtwoordOtp.Gelezen g = uit; uit = null; return g; }
    private static synchronized void geef(WachtwoordOtp.Gelezen g) { uit = g; }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final WachtwoordOtp.Reeks reeks = new WachtwoordOtp.Reeks();
    private WebView web;
    private boolean en, kiest, klaar, geladen, magCamera;

    private String tr(String nl, String engels) { return en ? engels : nl; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        geef(null);
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets e = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                v.setPadding(e.left, e.top, e.right, e.bottom);
                return android.view.WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        LinearLayout balk = new LinearLayout(this);
        balk.setGravity(Gravity.CENTER_VERTICAL);
        balk.setPadding(dp(4), dp(4), dp(8), dp(4));
        ImageButton terug = new ImageButton(this);
        terug.setImageResource(R.drawable.ic_ww_terug);
        terug.setColorFilter(Color.WHITE);
        terug.setContentDescription(tr("Terug", "Back"));
        terug.setBackground(rimpel());
        terug.setMinimumWidth(dp(48)); terug.setMinimumHeight(dp(48));
        terug.setOnClickListener(v -> finish());
        balk.addView(terug);
        TextView titel = new TextView(this);
        titel.setText(tr("QR-code scannen", "Scan QR code"));
        titel.setTextSize(20); titel.setTextColor(Color.WHITE); titel.setTypeface(Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 28) titel.setAccessibilityHeading(true);
        balk.addView(titel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView foto = new TextView(this);
        foto.setText(tr("Uit een foto", "From a photo"));
        foto.setTextSize(15); foto.setTextColor(Color.WHITE); foto.setTypeface(Typeface.DEFAULT_BOLD);
        foto.setGravity(Gravity.CENTER); foto.setMinHeight(dp(48)); foto.setPadding(dp(14), 0, dp(14), 0);
        foto.setBackground(rimpel());
        foto.setOnClickListener(v -> kiesFoto());
        balk.addView(foto);
        root.addView(balk, new LinearLayout.LayoutParams(-1, -2));
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = Weergave.eigenPagina(web);
        s.setDomStorageEnabled(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.addJavascriptInterface(new Brug(this), "Scan");
        web.setWebViewClient(new Klant(this));
        web.setWebChromeClient(new Chroom(this));
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        try {
            String html = WachtwoordHerstelMap.asset(this, "authenticator-scan.html").replace("/*EN*/false", String.valueOf(en))
                    .replace("/*JSQR*/", WachtwoordHerstelMap.asset(this, "vendor/jsQR.js"));
            web.loadDataWithBaseURL(BASE, html, "text/html", "utf-8", null);
        } catch (Exception e) { App.log(this, "WACHTWOORDEN", "scanner: niet geladen (" + e.getClass().getSimpleName() + ")"); finish(); }
    }

    private RippleDrawable rimpel() { return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x55FFFFFF), null, null); }

    void js(String s) { if (web != null && geladen) web.evaluateJavascript(s, null); }

    void geladen() {
        if (geladen || isFinishing()) return;
        geladen = true;
        if (getIntent().getBooleanExtra("foto", false)) { js("wachtFoto();"); kiesFoto(); return; }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) { magCamera = true; js("camera();"); }
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
    }

    @Override public void onRequestPermissionsResult(int code, String[] wat, int[] uitkomst) {
        if (code != CAMERA) return;
        magCamera = uitkomst.length > 0 && uitkomst[0] == PackageManager.PERMISSION_GRANTED;
        js(magCamera ? "camera();" : "geenCamera();");
    }

    // ---------- een foto ----------

    private void kiesFoto() {
        if (kiest || isFinishing()) return;
        kiest = true;
        js("stop();");
        try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), FOTO); }
        catch (Exception e) { kiest = false; zeg(tr("De bestandskiezer kan niet worden geopend.", "The file picker could not be opened."), true); }
    }

    @Override protected void onActivityResult(int code, int res, Intent data) {
        super.onActivityResult(code, res, data);
        if (code != FOTO) return;
        kiest = false;
        Uri u = res == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) { if (magCamera) js("camera();"); return; }
        final Context app = getApplicationContext();
        new Thread(App.veilig(() -> {
            final String adres = lees(app, u);
            h.post(() -> { if (isFinishing()) return; if (adres == null) geen(); else js("foto(" + JSONObject.quote(adres) + ");"); });
        }, () -> h.post(this::geen)), "wachtwoorden-qr-foto").start();
    }

    /** De foto verkleind als data-adres; null = niet te lezen. */
    private static String lees(Context c, Uri u) {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) return null;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) { o.write(buf, 0, n); if (o.size() > MAX_FOTO) return null; }
            byte[] b = o.toByteArray();
            BitmapFactory.Options m = new BitmapFactory.Options();
            m.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(b, 0, b.length, m);
            if (m.outWidth <= 0 || m.outHeight <= 0) return null;
            BitmapFactory.Options r = new BitmapFactory.Options();
            r.inSampleSize = 1;
            while (Math.max(m.outWidth, m.outHeight) / r.inSampleSize > 3000) r.inSampleSize *= 2;
            Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length, r);
            if (bm == null) return null;
            try {
                ByteArrayOutputStream uit = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.JPEG, 92, uit);
                return "data:image/jpeg;base64," + Base64.encodeToString(uit.toByteArray(), Base64.NO_WRAP);
            } finally { bm.recycle(); }
        } catch (Exception | OutOfMemoryError e) { return null; }
    }

    void geen() {
        zeg(tr("Geen QR-code gevonden in deze foto. Kies een scherpere foto, of een foto waar de code groter op staat.",
                "No QR code found in this photo. Choose a sharper photo, or one where the code is larger."), !magCamera);
        if (magCamera && !kiest) js("camera();");
    }

    private void zeg(String t, boolean blijf) { js("zeg(" + JSONObject.quote(t) + "," + blijf + ");"); }

    // ---------- gelezen ----------

    void gevonden(String tekst) {
        if (klaar || isFinishing()) return;
        WachtwoordOtp.Gelezen g = WachtwoordOtp.lees(tekst);
        if (g == null) {
            zeg(tr("Dit is geen QR-code voor een authenticator.", "This is not an authenticator QR code."), false);
            if (magCamera && !kiest) js("if(!stroom)camera();");
            return;
        }
        if (g.export && g.delen > 1) {
            boolean nieuw = reeks.erbij(g);
            if (!reeks.klaar()) {
                zeg((nieuw ? tr("Gelezen: ", "Read: ") : tr("Deze had je al: ", "Already read: ")) + reeks.binnen() + tr(" van ", " of ") + reeks.delen()
                        + tr(". Ga naar de volgende QR-code.", ". Go to the next QR code."), true);
                if (magCamera && !kiest) js("if(!stroom)camera();");
                return;
            }
            WachtwoordOtp.Gelezen alles = new WachtwoordOtp.Gelezen();
            alles.export = true;
            alles.accounts.addAll(reeks.accounts());
            alles.kanNiet = reeks.kanNiet();
            g = alles;
        }
        klaar = true;
        geef(g);
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onStop() {
        super.onStop();
        if (kiest || isFinishing()) return;
        // Weggegaan (andere app, scherm uit): dit venster en de manager dicht.
        WachtwoordVrijgave.verlaten();
        finish();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) { try { web.loadUrl("about:blank"); web.destroy(); } catch (Exception ignored) { } web = null; }
        super.onDestroy();
    }

    /** Wat de pagina mag: doorgeven wat er in de QR-code staat, of dat er geen in de foto zat. */
    static final class Brug {
        private final WachtwoordScanActivity a;
        Brug(WachtwoordScanActivity a) { this.a = a; }
        @JavascriptInterface public void gevonden(String tekst) {
            if (tekst == null || tekst.length() > WachtwoordOtp.MAX_TEKST) return;
            a.h.post(() -> a.gevonden(tekst));
        }
        @JavascriptInterface public void geen() { a.h.post(a::geen); }
    }

    /** Alleen de eigen pagina; elk ander adres krijgt niets. */
    static final class Klant extends WebViewClient {
        private final WachtwoordScanActivity a;
        Klant(WachtwoordScanActivity a) { this.a = a; }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String u = String.valueOf(r.getUrl());
            if (u.startsWith("data:") || r.isForMainFrame() && u.equals(BASE)) return null;
            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }
        @Override public void onPageFinished(WebView v, String url) { if (BASE.equals(url)) a.geladen(); }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            App.log(a, "WACHTWOORDEN", "scanner: weergave gestopt");
            a.finish();
            return true;
        }
    }

    /** De camera alleen voor de eigen pagina, en alleen beeld. */
    static final class Chroom extends WebChromeClient {
        private final WachtwoordScanActivity a;
        Chroom(WachtwoordScanActivity a) { this.a = a; }
        @Override public void onPermissionRequest(PermissionRequest r) {
            boolean goed = a.magCamera && r.getOrigin() != null && "scan.renes-tools.local".equals(r.getOrigin().getHost());
            for (String s : r.getResources()) goed &= PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(s);
            if (goed) r.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE}); else r.deny();
        }
    }
}
