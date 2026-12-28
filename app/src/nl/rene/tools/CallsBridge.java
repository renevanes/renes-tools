package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Oproepen ({@link BrugDeel}). */
public class CallsBridge extends BrugDeel {
    CallsBridge(MainActivity act) { super(act); }

    private static final int REQ_CALLS = 18;

    static volatile boolean callsBusy = false;

    // ----- Oproepen-backup -----

    @JavascriptInterface public boolean callsHasPermission() {
        return ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface public void callsRequestPermission() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS}, REQ_CALLS));
    }

    @JavascriptInterface public String callsInfo() {
        try {
            JSONObject o = new JSONObject();
            o.put("perm", callsHasPermission());
            o.put("dest", DoelMap.destUri(ctx) != null);
            o.put("contacts", ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED);
            o.put("lastExport", Calls.prefs(ctx).getLong("lastExport", 0));
            o.put("lastCount", Calls.prefs(ctx).getInt("lastCount", 0));
            o.put("total", callsHasPermission() ? Calls.countTotal(ctx) : 0);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public String callsList(String filterJson) {
        try { return Calls.listJson(ctx, filterJson, 500); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String callsExport(String filterJson) {
        if (callsBusy) return "Er loopt al een export";
        if (!callsHasPermission()) return "Geef eerst toegang tot de oproepgeschiedenis";
        if (DoelMap.destUri(ctx) == null) return "Kies eerst een backup-map (Instellingen)";
        callsBusy = true;
        Calls.prefs(ctx).edit().putString("status", "{\"running\":true,\"done\":0,\"total\":0}").apply();
        new Thread(Doorwerken.door("calls-export", () -> {
            String err = null; int n = 0;
            try {
                n = Calls.export(ctx, filterJson, (done, total) -> {
                    try { Calls.prefs(ctx).edit().putString("status",
                            new JSONObject().put("running", true).put("done", done).put("total", total).toString()).apply(); } catch (Exception ignored) { }
                });
            } catch (Throwable e) {
                err = e.getMessage() != null ? e.getMessage() : "onvoldoende geheugen of fout";
            } finally {
                try {
                    JSONObject o = new JSONObject().put("running", false);
                    if (err == null) o.put("ok", true).put("count", n); else o.put("ok", false).put("error", err);
                    Calls.prefs(ctx).edit().putString("status", o.toString()).apply();
                } catch (Exception ignored) { }
                callsBusy = false;
            }
        }), "calls-export").start();
        return "";
    }

    @JavascriptInterface public String callsStatus() {
        return Calls.prefs(ctx).getString("status", "{\"running\":false}");
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_CALLS) a.js("onCallsChanged", ""); }
}
