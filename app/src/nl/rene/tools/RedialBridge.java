package nl.rene.tools;

import nl.rene.kern.Taal;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

/** Brugfuncties voor Blijven bellen ({@link BrugDeel}). */
public class RedialBridge extends BrugDeel {
    RedialBridge(MainActivity act) { super(act); }

    private static final int REQ_PERMS = 11, REQ_CONTACT = 12;

    /** Zoals redialStart, maar met willekeurige wachttijd tussen randomMin en randomMax seconden (0 = vast). */
    @JavascriptInterface public String redialStart2(String number, String name, int attempts, int interval,
                                                    int randomMin, int randomMax,
                                                    boolean stopWhenAnswered, boolean speaker) {
        if (!PlayPolicy.allows(ctx, "redial")) return PlayPolicy.unavailable(ctx);
        if (number == null || number.replaceAll("[^0-9]", "").length() < 3) return "Vul een geldig telefoonnummer in";
        if (ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
            return "Geef eerst toestemming om te bellen";
        if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            return "Geef eerst toestemming om de telefoonstatus te lezen";
        Intent i = new Intent(ctx, RedialService.class).setAction(RedialService.ACTION_START)
                .putExtra("number", number.trim())
                .putExtra("name", name == null ? "" : name)
                .putExtra("attempts", attempts)
                .putExtra("interval", interval)
                .putExtra("randomMin", randomMin)
                .putExtra("randomMax", randomMax)
                .putExtra("stopWhenAnswered", stopWhenAnswered)
                .putExtra("speaker", speaker);
        try {
            ctx.startForegroundService(i);
            return "";
        } catch (Exception e) {
            return "Starten mislukt: " + e.getMessage();
        }
    }

    @JavascriptInterface public void redialStop() {
        if (!RedialService.alive) return;
        ctx.startService(new Intent(ctx, RedialService.class).setAction(RedialService.ACTION_STOP));
    }

    @JavascriptInterface public void redialNow() {
        if (!RedialService.alive) return;
        ctx.startService(new Intent(ctx, RedialService.class).setAction(RedialService.ACTION_NOW));
    }

    @JavascriptInterface public String redialStatus() { return RedialService.status(ctx); }

    // ----- Auto redial op een tijdstip -----
    @JavascriptInterface public String redialPlanSet(String json) { return RedialPlan.set(ctx, json); }
    @JavascriptInterface public void redialPlanClear() { RedialPlan.clear(ctx); }
    @JavascriptInterface public String redialPlanState() { return RedialPlan.stateJson(ctx); }

    // ----- toestemmingen & contact kiezen -----
    @JavascriptInterface public String permissions() { return permissionState(); }
    @JavascriptInterface public void requestPermissions() { a.h.post(this::requestRedialPermissions); }
    private String permissionState() {
        try {
            JSONObject o = new JSONObject();
            o.put("call", granted(Manifest.permission.CALL_PHONE));
            o.put("phoneState", granted(Manifest.permission.READ_PHONE_STATE));
            o.put("callLog", granted(Manifest.permission.READ_CALL_LOG));
            o.put("notifications", granted(Manifest.permission.POST_NOTIFICATIONS));
            o.put("installUpdates", ctx.getPackageManager().canRequestPackageInstalls());
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    private boolean granted(String p) { return ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void requestRedialPermissions() {
        if (!PlayPolicy.allows(a, "redial")) return;
        java.util.ArrayList<String> l = new java.util.ArrayList<>();
        l.add(Manifest.permission.CALL_PHONE);
        l.add(Manifest.permission.READ_PHONE_STATE);
        l.add(Manifest.permission.READ_CALL_LOG);
        l.add(Manifest.permission.POST_NOTIFICATIONS);
        java.util.ArrayList<String> need = new java.util.ArrayList<>();
        for (String p : l) if (!granted(p)) need.add(p);
        if (need.isEmpty()) { a.js("onPermissions", permissionState()); return; }
        a.requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @JavascriptInterface public void pickContact() { a.h.post(this::kiesContact); }
    private void kiesContact() {
        Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try { a.startActivityForResult(i, REQ_CONTACT); }
        catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Geen contacten-app gevonden"), Toast.LENGTH_SHORT).show(); }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_CONTACT) return false;
        Uri u = gekozen(res, data);
        if (u == null) return true;
        try (Cursor c = ctx.getContentResolver().query(u, new String[]{
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                JSONObject o = new JSONObject();
                o.put("number", c.getString(0));
                o.put("name", c.getString(1));
                a.js("onContactPicked", o.toString());
            }
        } catch (Exception e) {
            Toast.makeText(a, Taal.tx(a, "Contact lezen lukt niet"), Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_PERMS) a.js("onPermissions", permissionState()); }
}
