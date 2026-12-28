package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Sms-berichten ({@link BrugDeel}). */
public class SmsBridge extends BrugDeel {
    SmsBridge(MainActivity act) { super(act); }

    private static final int REQ_SMS = 17;

    static volatile boolean smsBusy = false;

    // ----- SMS-backup -----

    @JavascriptInterface public boolean smsHasPermission() {
        return ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface public void smsRequestPermission() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.READ_SMS}, REQ_SMS));
    }

    @JavascriptInterface public String smsInfo() {
        try {
            JSONObject o = new JSONObject();
            o.put("perm", smsHasPermission());
            o.put("dest", DoelMap.destUri(ctx) != null);
            o.put("destName", DoelMap.destName(ctx));
            o.put("contacts", ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED);
            o.put("lastExport", Sms.prefs(ctx).getLong("lastExport", 0));
            o.put("lastCount", Sms.prefs(ctx).getInt("lastCount", 0));
            o.put("total", smsHasPermission() ? Sms.countTotal(ctx) : 0);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void smsRequestContacts() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_SMS));
    }

    @JavascriptInterface public String smsConversations() {
        try { return Sms.conversationsJson(ctx); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String smsMessages(String threadId) {
        try { return Sms.messagesJson(ctx, Long.parseLong(threadId)); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String smsSearch(String q) {
        try { return Sms.searchJson(ctx, q); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String smsExport() {
        if (smsBusy) return "Er loopt al een export";
        if (!smsHasPermission()) return "Geef eerst toegang tot sms";
        if (DoelMap.destUri(ctx) == null) return "Kies eerst een backup-map (Instellingen)";
        smsBusy = true;
        Sms.prefs(ctx).edit().putString("status", "{\"running\":true,\"done\":0,\"total\":0}").apply();
        new Thread(Doorwerken.door("sms-export", () -> {
            String err = null; int n = 0;
            try {
                n = Sms.export(ctx, (done, total) -> {
                    try { Sms.prefs(ctx).edit().putString("status",
                            new JSONObject().put("running", true).put("done", done).put("total", total).toString()).apply(); } catch (Exception ignored) { }
                });
            } catch (Throwable e) {
                err = e instanceof SecurityException ? DoelMap.NO_ACCESS : e.getMessage() != null ? e.getMessage() : "Exporteren lukt niet. Controleer de vrije ruimte en kies je backup-map opnieuw.";
            } finally {
                try {
                    JSONObject o = new JSONObject().put("running", false);
                    if (err == null) o.put("ok", true).put("count", n); else o.put("ok", false).put("error", err);
                    Sms.prefs(ctx).edit().putString("status", o.toString()).apply();
                } catch (Exception ignored) { }
                smsBusy = false;
            }
        }), "sms-export").start();
        return "";
    }

    @JavascriptInterface public String smsStatus() {
        return Sms.prefs(ctx).getString("status", "{\"running\":false}");
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_SMS) a.js("onSmsChanged", ""); }
}
