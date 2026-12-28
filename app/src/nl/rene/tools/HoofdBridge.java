package nl.rene.tools;

import nl.rene.kern.Bijwerken;
import nl.rene.kern.Opstart;
import nl.rene.kern.Taal;
import nl.rene.kern.Updater;
import nl.rene.kern.WebStart;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Brugfuncties voor de app zelf: versie, bijwerken, toestemmingen, weergave en snelkoppelingen ({@link BrugDeel}). */
public class HoofdBridge extends BrugDeel {
    HoofdBridge(MainActivity act) { super(act); }

    @JavascriptInterface public String version() {
        try {
            JSONObject o = new JSONObject();
            o.put("appName", Version.NAME);
            o.put("appCode", Version.CODE);
            o.put("nativeLevel", Version.NATIVE_LEVEL);
            o.put("webName", Updater.webName(ctx));
            o.put("webCode", Updater.webCode(ctx));
            o.put("kern", nl.rene.kern.Kern.VERSIE);
            o.put("android", Build.VERSION.RELEASE);
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("play", Updater.viaPlay(ctx));
            JSONObject klaar = Updater.klaar(ctx); // al gedownloade nieuwe app: alleen nog installeren
            o.put("apkKlaar", klaar == null ? "" : klaar.optString("versionName"));
            o.put("playTools", new JSONArray(java.util.Arrays.asList(PlayFeatures.TOOLS)));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public String lastManifest() {
        return Updater.prefs(ctx).getString("manifest", "null");
    }

    @JavascriptInterface public void checkUpdates() { a.h.post(() -> a.checkUpdates(true)); }

    /** Nieuwe app vanzelf downloaden: {aan, wifi}. */
    @JavascriptInterface public String updVanzelf() {
        try { return new JSONObject().put("aan", Updater.vanzelf(ctx)).put("wifi", Updater.vanzelfWifi(ctx)).toString(); }
        catch (Exception e) { return "{}"; }
    }
    /** Aanzetten zoekt meteen (als er een nieuwe app is die nog niet klaarstaat, begint het downloaden). */
    @JavascriptInterface public void updVanzelfZet(boolean aan, boolean wifi) {
        boolean was = Updater.vanzelf(ctx), wasWifi = Updater.vanzelfWifi(ctx);
        Updater.vanzelfZet(ctx, aan, wifi);
        if (aan && (!was || (wasWifi && !wifi))) a.h.post(() -> a.checkUpdates(false));
    }

    /** De pagina beslist zelf of alle bewerkingen bewaard zijn, en blokkeert invoer tot de nieuwe pagina er is. */
    @JavascriptInterface public void reloadUi() {
        a.h.post(() -> {
            if (a.web == null) return;
            a.web.evaluateJavascript("!!(window.prepareUiReload&&window.prepareUiReload())", ready -> {
                if (!"true".equals(ready) || a.web == null) return;
                a.coverOn(); a.uiReady = false; a.loadUi();
                a.laadRondjeStraks();
            });
        });
    }

    @JavascriptInterface public void installUpdate() { Bijwerken.installeer(ctx); }

    @JavascriptInterface public String permissions() { return a.permissionState(); }
    @JavascriptInterface public void requestPermissions() { a.h.post(a::requestRedialPermissions); }
    @JavascriptInterface public void openAppSettings() { a.h.post(a::openAppSettings); }
    @JavascriptInterface public void pickContact() { a.h.post(a::pickContact); }

    /** Material You: de kleuren die Android uit je achtergrond haalt, anders leeg. */
    @JavascriptInterface public String themeColors() {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            String[] pals = {"accent1", "accent2", "accent3", "neutral1", "neutral2"};
            int[] tones = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};
            android.content.res.Resources r = ctx.getResources();
            for (String p : pals) {
                org.json.JSONObject t = new org.json.JSONObject();
                for (int tone : tones) {
                    int id = r.getIdentifier("system_" + p + "_" + tone, "color", "android");
                    if (id == 0) return "";
                    t.put(String.valueOf(tone), String.format(java.util.Locale.US, "#%06X", 0xFFFFFF & ctx.getColor(id)));
                }
                o.put(p, t);
            }
            return o.toString();
        } catch (Exception e) { return ""; }
    }

    @JavascriptInterface public void setBars(String top, String bottom, boolean lightBottom) {
        a.h.post(() -> { try { a.setBars(top, bottom, lightBottom); } catch (Exception ignored) { } });
    }

    @JavascriptInterface public void vibrate(int ms) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) { }
    }

    @JavascriptInterface public void toast(String m) {
        a.h.post(() -> Toast.makeText(ctx, Taal.tx(ctx, m), Toast.LENGTH_SHORT).show());
    }

    /** Opent een http(s)- of geo-link in de bijbehorende app (bijv. Google Maps). */
    @JavascriptInterface public void openUrl(String url) {
        if (url == null) return;
        String low = url.toLowerCase();
        if (!low.startsWith("https://") && !low.startsWith("http://") && !low.startsWith("geo:")) return;
        a.h.post(() -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                Toast.makeText(ctx, Taal.tx(ctx, "Geen app gevonden om dit te openen"), Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ----- Meldingsgeschiedenis -----
    // ----- meldingen van deze app -----
    @JavascriptInterface public String notifState() { return NotifCenter.state(ctx); }
    /** Android-instelling van één soort melding (of alle meldingen van de app bij een lege id). */
    @JavascriptInterface public void notifOpen(String id) {
        a.h.post(() -> { try { a.startActivity(NotifCenter.settingsIntent(ctx, id)); } catch (Exception e) { a.openAppSettings(); } });
    }
    /** Meldingen aanzetten: eerst de vraag van Android, kan dat niet (meer), dan de instelling. */
    @JavascriptInterface public void notifAsk() {
        a.h.post(() -> {
            if (!NotifCenter.permissionOk(ctx) && !ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("notifAsked", false)) {
                ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("notifAsked", true).apply();
                a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, MainActivity.REQ_NOTIF);
            } else {
                try { a.startActivity(NotifCenter.settingsIntent(ctx, "")); } catch (Exception e) { a.openAppSettings(); }
            }
        });
    }

    // ----- onderhoud: sinds gisteravond, backup-controle -----
    @JavascriptInterface public String overnight() { return Care.overnight(ctx); }
    @JavascriptInterface public void overnightSeen() {
        Care.prefs(ctx).edit().putLong("seen", System.currentTimeMillis()).putLong("seenBattery", Care.batteryProblem(ctx) != null ? System.currentTimeMillis() : 0).apply();
    }

    // ----- Instellingen, foutrapport en app-slot -----

    private boolean has(String p) { return ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    @JavascriptInterface public String settingsInfo() {
        try {
            JSONObject o = new JSONObject();
            o.put("dest", DoelMap.destUri(ctx) != null).put("destName", DoelMap.destName(ctx));
            o.put("audd", Music.tokenHint(ctx));
            o.put("crashes", App.count(ctx));
            o.put("lock", new JSONObject(SlotBridge.staat(a)));
            JSONArray p = new JSONArray();
            p.put(perm("phone", Taal.T("Bellen"), Taal.T("Auto redial"), has(Manifest.permission.CALL_PHONE)));
            p.put(perm("calllog", Taal.T("Oproepgeschiedenis"), Taal.T("Auto redial, Oproepen, Gesprekken"), has(Manifest.permission.READ_CALL_LOG)));
            p.put(perm("contacts", Taal.T("Contacten"), Taal.T("Namen, Contacten-tool"), has(Manifest.permission.READ_CONTACTS) && has(Manifest.permission.WRITE_CONTACTS)));
            p.put(perm("sms", Taal.T("Sms"), Taal.T("SMS-backup"), has(Manifest.permission.READ_SMS)));
            p.put(perm("history", Taal.T("Meldingentoegang"), Taal.T("Meldingsgeschiedenis"), NotificationHistory.allowed(ctx)));
            p.put(perm("location", Taal.T("Locatie"), Taal.T("Mijn routes"), has(Manifest.permission.ACCESS_FINE_LOCATION)));
            p.put(perm("mic", Taal.T("Microfoon"), Taal.T("Muziek herkennen"), has(Manifest.permission.RECORD_AUDIO)));
            p.put(perm("camera", Taal.T("Camera"), Taal.T("QR-code scannen (VPN), foto van een rekening (Betalen), foto bij ontgrendelen (Gebruik)"), has(Manifest.permission.CAMERA)));
            p.put(perm("nearby", Taal.T("Apparaten in de buurt"), Taal.T("Apparaten (Bluetooth en wifi)"), ApparatenScan.btPerm(ctx)));
            p.put(perm("notif", Taal.T("Meldingen"), Taal.T("Voortgang en bediening"), has(Manifest.permission.POST_NOTIFICATIONS)));
            p.put(perm("files", Taal.T("Alle bestanden"), Taal.T("WhatsApp-backup, Gesprekken"), MainActivity.hasFilesAccess(ctx)));
            if (!Updater.viaPlay(ctx)) p.put(perm("install", Taal.T("Updates installeren"), Taal.T("Nieuwe app-versies"), ctx.getPackageManager().canRequestPackageInstalls()));
            if (Updater.viaPlay(ctx)) {
                JSONArray filtered = new JSONArray();
                for (int i = 0; i < p.length(); i++) if ("notif".equals(p.getJSONObject(i).optString("id"))) filtered.put(p.getJSONObject(i));
                p = filtered;
            }
            o.put("perms", p);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    private JSONObject perm(String id, String name, String used, boolean ok) throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("used", used).put("ok", ok);
    }

    @JavascriptInterface public void permRequest(String id) { Rechten.vraag(a, id); }

    /** Eerste keer na installeren (niet na een update): dan geen "Wat is er nieuw". */
    @JavascriptInterface public boolean freshInstall() {
        try {
            android.content.pm.PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.firstInstallTime == pi.lastUpdateTime;
        } catch (Exception e) { return false; }
    }

    /** De pagina is opgebouwd (en toont het slotscherm als dat moet). */
    @JavascriptInterface public void uiReady() {
        a.webGemeld = true;
        a.h.post(() -> {
            if (!a.isSolo()) WebStart.gemeld(ctx, a.webGeladen);
            if (a.opstart != null) { Opstart.log("uiReady na=" + a.opstart.sinds()); a.opstart = null; }
        });
        a.h.postDelayed(a::showUi, 50);
    }

    // ----- Alles back-uppen en terugzetten -----

    /** Overal zoeken; uitkomst via onSearchAll(json met id). Geeft het id terug. */
    @JavascriptInterface public int searchAll(String q) {
        final int id = Search.latest.incrementAndGet();
        final String query = q == null ? "" : q;
        if (Updater.viaPlay(ctx)) return id;
        Search.pool.execute(() -> Search.run(ctx, query, id, r -> a.js("onSearchAll", r.toString())));
        return id;
    }

    /** Publiceren en tests: de stand op GitHub (alleen lezen, openbare gegevens); uitkomst via onGithub({…} of {error}). */
    @JavascriptInterface public void githubStatus(boolean vers) {
        new Thread(App.veilig(() -> {
            String r;
            try { r = GithubStatus.overzicht(vers).toString(); }
            catch (GithubStatus.Fout e) { r = "{\"error\":" + JSONObject.quote(Taal.tx(ctx, e.getMessage())) + "}"; }
            a.js("onGithub", r);
        }, () -> a.js("onGithub", "{\"error\":" + JSONObject.quote(Taal.t(ctx, "Ophalen bij GitHub lukte niet")) + "}")), "github").start();
    }

    /** Tekst die vanuit een andere app met Delen naar Tools is gestuurd (één keer ophalen). */
    @JavascriptInterface public String pendingShare() {
        String s = a.pendingShare;
        a.pendingShare = null;
        return s == null ? "" : s;
    }

    // ----- Zelftest -----

    @JavascriptInterface public String selfTestRun() {
        if (!SelfTest.busy.compareAndSet(false, true)) return "De zelftest loopt al";
        new Thread(() -> {
            try { a.js("onSelfTest", SelfTest.run(ctx).toString()); }
            catch (Throwable e) { App.log(ctx, "ZELFTEST", String.valueOf(e)); a.js("onSelfTest", "[]"); }
            finally { SelfTest.busy.set(false); }
        }, "selftest").start();
        return "";
    }

    // ----- Telefoon-skin -----

    @JavascriptInterface public int textZoomGet() { return ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("textZoom", 0); }
    @JavascriptInterface public void textZoomSet(int z) {
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("textZoom", z).apply();
        a.h.post(() -> { if (a.web != null) a.web.getSettings().setTextZoom(MainActivity.textZoom(ctx)); });
    }

    @JavascriptInterface public String selfTestLast() {
        return ctx.getSharedPreferences("selftest", Context.MODE_PRIVATE).getString("last", "{}");
    }

    /** Vraagt Android om de app niet te beperken op de achtergrond (belangrijk op Oppo). */
    @JavascriptInterface public void batterySettings() { Rechten.accu(a); }

    @JavascriptInterface public void notificationSettings() {
        a.h.post(() -> {
            try {
                a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.getPackageName()));
            } catch (Exception e) { a.openAppSettings(); }
        });
    }

    // ----- Snelkoppelingen -----

    @JavascriptInterface public String shortcutPin(String tool, String label, String color, String glyph) {
        if (tool == null || !tool.matches("[a-z]{2,20}")) return "Onbekende tool";
        return Shortcuts.pin(ctx, "tool-" + tool, label, tool, null, color, glyph);
    }

    /** items: JSON [[tool, label, color, glyph], ...] voor lang indrukken van het app-icoon. */
    @JavascriptInterface public void shortcutsDynamic(String items) {
        try {
            JSONArray a2 = new JSONArray(items);
            String[][] it = new String[a2.length()][];
            for (int i = 0; i < a2.length(); i++) {
                JSONArray x = a2.getJSONArray(i);
                it[i] = new String[]{x.getString(0), x.getString(1), x.getString(2), x.getString(3)};
            }
            Shortcuts.dynamic(ctx, it);
        } catch (Exception ignored) { }
    }

    @JavascriptInterface public String pendingOpen() {
        String p = a.pendingOpen; a.pendingOpen = null; return p == null ? "" : p;
    }
}
