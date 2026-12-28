package nl.rene.tools;

import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Muziek herkennen ({@link BrugDeel}). */
public class MusicBridge extends BrugDeel {
    MusicBridge(MainActivity act) { super(act); }

    // ----- Muziek herkennen -----



    @JavascriptInterface public boolean musicHasMic() {
        return ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface public void musicRequestMic() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MainActivity.REQ_MIC));
    }

    @JavascriptInterface public void musicSetToken(String t) {
        Music.prefs(ctx).edit().putString("token", t == null ? "" : t.trim()).apply();
    }

    @JavascriptInterface public String musicTokenHint() { return Music.tokenHint(ctx); }

    @JavascriptInterface public String musicStart() {
        if (!musicHasMic()) return "Geef eerst toegang tot de microfoon";
        return Music.start(ctx, null, 0, null);
    }

    /** Herkent wat de radio nu speelt, met een stukje van de stream zelf (geen microfoon nodig). */
    @JavascriptInterface public String musicStartRadio() {
        String st = null;
        for (ModuleHaak k : ModuleHaak.alle()) if (st == null) st = k.zenderNu();
        if (st == null) return "Er speelt geen radio";
        try {
            JSONObject s = new JSONObject(st);
            return Music.start(ctx, s.optString("url"), s.optInt("bitrate"), s.optString("name"));
        } catch (Exception e) { return "Herkennen mislukt"; }
    }

    @JavascriptInterface public void musicCancel() { Music.cancel(); }

    @JavascriptInterface public String musicState() { return Music.stateJson(ctx); }

    @JavascriptInterface public String musicHistory() { return Music.history(ctx).toString(); }

    @JavascriptInterface public void musicDelete(String t) {
        try { Music.deleteHistory(ctx, Long.parseLong(t)); } catch (Exception ignored) { }
    }
}
