package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor de meldingsgeschiedenis ({@link BrugDeel}). */
public class HistoryBridge extends BrugDeel {
    HistoryBridge(MainActivity act) { super(act); }

    @JavascriptInterface public String historyStamp() { return NotificationHistory.stamp(ctx); }
    @JavascriptInterface public String historyListBy(String query, String pkg, int limit) {
        try { return NotificationHistory.list(ctx, query, pkg, limit); } catch (Exception e) { return errJson(e); }
    }
    @JavascriptInterface public String historyApps() { return NotificationHistory.apps(ctx); }
    @JavascriptInterface public void historySetEnabled(boolean enabled) {
        NotificationHistory.prefs(ctx).edit().putBoolean("enabled", enabled).apply();
        if (enabled) HistoryListener.importNow(); // wat nog in het meldingenpaneel staat meteen bewaren
        if (enabled && NotificationHistory.allowed(ctx))
            android.service.notification.NotificationListenerService.requestRebind(new android.content.ComponentName(ctx, HistoryListener.class));
    }
    @JavascriptInterface public void historyRequestPermission() { Rechten.meldingentoegang(a); }
    @JavascriptInterface public String historyClear() {
        try { NotificationHistory.clear(ctx); return ""; } catch (Exception e) { return "Geschiedenis wissen lukt niet"; }
    }
    @JavascriptInterface public String historyExport() {
        if (DoelMap.destUri(ctx) == null) return "Kies eerst een backup-map";
        if (NotificationHistory.exporting.get()) return "Er loopt al een meldingen-export";
        new Thread(Doorwerken.door("history-export", App.veilig(() -> {
            String result;
            try { int n = NotificationHistory.export(ctx); result = n < 0 ? "Nog geen meldingen om te exporteren" : "✓ " + n + " meldingen geëxporteerd naar Meldingen backup"; }
            catch (Exception e) { result = e.getMessage() == null ? "Meldingen exporteren mislukt" : e.getMessage(); }
            a.js("onHistoryExport", JSONObject.quote(result));
        })), "history-export").start();
        return "";
    }
}
