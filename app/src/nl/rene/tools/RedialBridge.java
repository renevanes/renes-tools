package nl.rene.tools;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

/** Brugfuncties voor Blijven bellen ({@link BrugDeel}). */
public class RedialBridge extends BrugDeel {
    RedialBridge(MainActivity act) { super(act); }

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
}
