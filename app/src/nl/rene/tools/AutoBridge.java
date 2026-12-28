package nl.rene.tools;

import nl.rene.kern.Lock;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Automatiseringen ({@link BrugDeel}). */
public class AutoBridge extends BrugDeel {
    AutoBridge(MainActivity act) { super(act); }

    // ----- Automatiseringen -----

    @JavascriptInterface public String autoState() { return Auto.stateJson(ctx); }
    @JavascriptInterface public String autoSave(String json) { return Auto.save(ctx, json); }
    @JavascriptInterface public void autoDelete(String id) { Auto.delete(ctx, id); }
    @JavascriptInterface public void autoSetOn(String id, boolean on) { Auto.setOn(ctx, id, on); }
    @JavascriptInterface public String autoBt() { return Auto.btDevices(ctx); }

    @JavascriptInterface public String autoApps() { return Auto.apps(ctx); }

    /** Nu uitvoeren (zonder trigger en voorwaarden), om te testen. */
    @JavascriptInterface public String autoTest(String id) {
        if (!PlayPolicy.allows(ctx, "auto")) return PlayPolicy.unavailable(ctx);
        JSONObject r = Auto.rule(ctx, id);
        if (r == null) return "Sla de automatisering eerst op";
        if (!Auto.notifOk(ctx) && !"auto".equals(r.optString("mode"))) return "Geef eerst toestemming voor meldingen";
        Auto.run(ctx, r, "Test", true);
        return "";
    }

    /** Huidige plek bepalen; antwoord via window.onAutoHere({lat,lng,acc} of {error}). */
    @JavascriptInterface public void autoHere() {
        if (!Auto.locOk(ctx)) { a.js("onAutoHere", "{\"error\":\"perm\"}"); return; }
        Auto.locate(ctx, 15_000, l -> {
            try {
                a.js("onAutoHere", l == null ? "{\"error\":\"Geen locatie gevonden. Staat de locatie (gps) aan?\"}"
                        : new JSONObject().put("lat", l.getLatitude()).put("lng", l.getLongitude()).put("acc", l.hasAccuracy() ? Math.round(l.getAccuracy()) : 0).toString());
            } catch (Exception ignored) { }
        });
    }

    @JavascriptInterface public String autoRecord(String pkg) {
        if (!a.isSolo()) Lock.internalNav = true;
        return AutoA11y.record(ctx, pkg);
    }

    /** Opgenomen stappen ophalen (en wissen): {pkg, steps} of null. */
    @JavascriptInterface public String autoRecTake() {
        String s = Auto.prefs(ctx).getString("rec", null);
        Auto.prefs(ctx).edit().remove("rec").apply();
        return s == null ? "null" : s;
    }

    @JavascriptInterface public void autoA11ySettings() { Rechten.toegankelijkheid(a); }

    @JavascriptInterface public void autoPerm(String kind) {
        a.h.post(() -> {
            String[] p = null;
            switch (kind == null ? "" : kind) {
                case "loc": p = new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}; break;
                case "bgloc":
                    if (!Auto.fineOk(ctx)) p = new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
                    else p = new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION};
                    break;
                case "bt": p = new String[]{Manifest.permission.BLUETOOTH_CONNECT}; break;
                case "notif": p = new String[]{Manifest.permission.POST_NOTIFICATIONS}; break;
                default: a.openAppSettings(); return;
            }
            if (p == null) { a.js("onAutoChanged", ""); return; }
            android.content.SharedPreferences sp = ctx.getSharedPreferences("perm", Context.MODE_PRIVATE);
            String key = "auto_" + kind;
            if (sp.getBoolean(key, false) && !a.shouldShowRequestPermissionRationale(p[0])
                    && ctx.checkSelfPermission(p[0]) != PackageManager.PERMISSION_GRANTED) { a.openAppSettings(); return; }
            sp.edit().putBoolean(key, true).apply();
            a.requestPermissions(p, Rechten.REQ_ACHTERGROND);
        });
    }

    @Override void toestemming(int req, boolean ja) {
        if (req == Rechten.REQ_ACHTERGROND) { Auto.armPlaces(a); a.js("onAutoChanged", ""); }
    }
}
