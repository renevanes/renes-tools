package nl.rene.tools;

import nl.rene.kern.Taal;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

/** Brugfuncties voor de WhatsApp-backup ({@link BrugDeel}). */
public class WaBridge extends BrugDeel {
    WaBridge(MainActivity act) { super(act); }

    private static final int REQ_TREE = 13, REQ_CONTACTS = 15;

    // ----- WhatsApp backup -----

    @JavascriptInterface public String waInfo() {
        try {
            android.content.SharedPreferences p = WaBackup.prefs(ctx);
            JSONObject o = new JSONObject();
            o.put("filesAccess", MainActivity.hasFilesAccess(ctx));
            org.json.JSONArray src = new org.json.JSONArray();
            for (WaBackup.Source s : WaBackup.sources())
                if (s.dir != null) src.put(new JSONObject().put("name", s.name).put("path", s.dir.getAbsolutePath()));
            o.put("sources", src);
            o.put("dest", DoelMap.destUri(ctx) != null);
            o.put("destName", DoelMap.destName(ctx));
            o.put("auto", p.getBoolean("auto", false));
            o.put("autoCharging", p.getBoolean("autoCharging", true));
            o.put("autoMode", p.getString("autoMode", "all"));
            o.put("sel", p.getString("sel", "chats,images,voice,documents"));
            o.put("nextAuto", p.getLong("nextAuto", 0));
            o.put("lastOk", p.getLong("lastOk", 0));
            o.put("history", new org.json.JSONArray(p.getString("history", "[]")));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void waRequestFilesAccess() { a.h.post(a::requestFilesAccess); }
    @JavascriptInterface public void waPickFolder() { if (!a.isSolo() || "backup".equals(a.solo)) a.h.post(this::pickBackupFolder); } // de backup-tool beheert zijn eigen map

    @JavascriptInterface public void waScanSizes() {
        new Thread(() -> {
            String r;
            try { r = WaBackup.sizes().toString(); } catch (Exception e) { r = "null"; }
            a.js("onWaSizes", r);
        }).start();
    }

    @JavascriptInterface public void waSaveSettings(boolean auto, boolean charging, String autoMode, String sel) {
        WaBackup.prefs(ctx).edit().putBoolean("auto", auto).putBoolean("autoCharging", charging)
                .putString("autoMode", autoMode).putString("sel", sel).apply();
        // Tijdens een lopende backup niet opnieuw plannen (dat zou hem stoppen); hij plant zichzelf na afloop.
        if (!WaBackup.busy) WaBackupJob.schedule(ctx);
    }

    @JavascriptInterface public String waStart(String mode, String cats) { return WaBackupService.start(ctx, mode, cats); }

    @JavascriptInterface public String waRestore() {
        if (WaBackup.busy) return "Er loopt al een backup";
        if (!MainActivity.hasFilesAccess(ctx)) return "Geef eerst toegang tot bestanden";
        if (DoelMap.destUri(ctx) == null) return "Kies eerst de map met de backup";
        Intent i = new Intent(ctx, WaBackupService.class).setAction(WaBackupService.ACTION_RESTORE);
        try {
            ctx.startForegroundService(i);
            return "";
        } catch (Exception e) { return "Starten mislukt: " + e.getMessage(); }
    }

    @JavascriptInterface public void waCancel() { WaBackup.cancel = true; }
    @JavascriptInterface public String waStatus() { return WaBackup.status(ctx); }

    // ----- Leesbare chats -----

    @JavascriptInterface public String waReadInfo() {
        try {
            android.content.SharedPreferences p = WaBackup.prefs(ctx);
            JSONObject o = new JSONObject();
            o.put("hasKey", WaChats.key(ctx) != null);
            o.put("auto", p.getBoolean("readableAuto", true));
            o.put("hasDb", WaChats.dbFile(ctx).exists());
            o.put("dbFrom", p.getLong("waDbFrom", 0));
            o.put("dest", DoelMap.destUri(ctx) != null);
            o.put("contacts", ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    /** Controleert de sleutel door de nieuwste backup te ontsleutelen; resultaat via onWaKeyResult. */
    @JavascriptInterface public void waSetKey(final String hex) {
        new Thread(() -> {
            JSONObject r = new JSONObject();
            try {
                if (!MainActivity.hasFilesAccess(ctx)) throw new Exception("Geef eerst toegang tot bestanden");
                WaCrypt.parseKey(hex);
                WaChats.decryptLatest(ctx, hex);
                WaBackup.prefs(ctx).edit().putString("waKey", hex.toLowerCase().replaceAll("[^0-9a-f]", "")).apply();
                int chats = new JSONObject(WaChats.chatsJson(ctx)).getJSONArray("chats").length();
                r.put("ok", true);
                r.put("chats", chats);
            } catch (Exception e) {
                try { r.put("ok", false); r.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
            }
            a.js("onWaKeyResult", r.toString());
        }).start();
    }

    @JavascriptInterface public void waForgetKey() {
        WaBackup.prefs(ctx).edit().remove("waKey").remove("waDbFrom").apply();
        WaChats.closeDb();
        WaChats.dbFile(ctx).delete();
    }

    @JavascriptInterface public void waSetReadableAuto(boolean on) {
        WaBackup.prefs(ctx).edit().putBoolean("readableAuto", on).apply();
    }

    @JavascriptInterface public String waMakeReadable() {
        if (WaBackup.busy) return "Er loopt al een backup";
        if (WaChats.key(ctx) == null) return "Vul eerst je sleutel in";
        if (!MainActivity.hasFilesAccess(ctx)) return "Geef eerst toegang tot bestanden";
        Intent i = new Intent(ctx, WaBackupService.class).setAction(WaBackupService.ACTION_READABLE);
        try {
            ctx.startForegroundService(i);
            return "";
        } catch (Exception e) { return "Starten mislukt: " + e.getMessage(); }
    }

    @JavascriptInterface public String waChats() {
        try { return WaChats.chatsJson(ctx); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String waMessages(String chatId, String before, int limit) {
        try { return WaChats.messagesJson(ctx, Long.parseLong(chatId), Long.parseLong(before), limit); }
        catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String waSearch(String q) {
        try { return WaChats.searchJson(ctx, q); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public void waRequestContacts() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS));
    }

    private void pickBackupFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try { a.startActivityForResult(i, REQ_TREE); }
        catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Mappenkiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_TREE) return false;
        DoelMap.gekozen(a, gekozen(res, data));
        a.js("onWaChanged", "");
        return true;
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_CONTACTS) a.js("onWaChanged", ""); }
}
