package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

public class CpapBridge extends BrugDeel {
    CpapBridge(MainActivity a) { super(a); }

    static final int REQ_MYAIR = 82;

    @JavascriptInterface public void cpapImport() {
        a.h.post(() -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { a.startActivityForResult(picker, REQ_MYAIR); }
            catch (Exception e) { a.js("onCpapImport", "{\"error\":true}"); }
        });
    }

    @JavascriptInterface public String cpapList() {
        try { return new JSONObject().put("nights", CpapLog.list(ctx)).toString(); }
        catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public String cpapSave(String night, String expected) {
        try { return CpapLog.save(ctx, night, expected == null ? "" : expected); }
        catch (Exception e) { return "error"; }
    }

    @JavascriptInterface public String cpapDelete(String day, String expected) {
        try { return CpapLog.delete(ctx, day, expected); }
        catch (Exception e) { return "error"; }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_MYAIR) return false;
        final Uri uri = gekozen(res, data);
        if (uri == null) {
            a.js("onCpapImport", "{\"cancelled\":true}");
            return true;
        }
        new Thread(Doorwerken.door("myair-import", () -> {
            try {
                java.io.InputStream input = ctx.getContentResolver().openInputStream(uri);
                if (input == null) throw new java.io.IOException();
                JSONObject imported = MyAirImport.read(input);
                a.js("onCpapImport", CpapLog.importNights(ctx, imported).toString());
            } catch (Throwable e) {
                a.js("onCpapImport", "{\"error\":true}");
            }
        }), "myair-import").start();
        return true;
    }
}
