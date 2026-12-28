package nl.rene.tools;

import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Muziek herkennen ({@link BrugDeel}). */
public class MusicBridge extends BrugDeel {
    MusicBridge(MainActivity act) { super(act); }

    private static final int REQ_MIC = 22;

    // ----- Muziek herkennen -----



    @JavascriptInterface public boolean musicHasMic() {
        return ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface public void musicRequestMic() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC));
    }

    @JavascriptInterface public void musicSetToken(String t) {
        try { Secure.geheimZet(Music.prefs(ctx), "token", t == null ? "" : t.trim()); }
        catch (Exception e) { App.log(ctx, "MUZIEK", "sleutel bewaren mislukt: " + e.getClass().getSimpleName()); }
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

    /** Nummer van de radio bewaren in Herkende muziek, zonder herkenning (kost geen AudD-tegoed). Geeft "" of "dubbel". */
    @JavascriptInterface public String musicSaveFromRadio(String artist, String title, String station) {
        try {
            if (title == null || title.trim().isEmpty()) return "leeg";
            org.json.JSONArray h = Music.history(ctx);
            for (int i = 0; i < Math.min(h.length(), 20); i++) {
                JSONObject r = h.getJSONObject(i);
                if (r.optString("title").equalsIgnoreCase(title.trim()) && r.optString("artist").equalsIgnoreCase(artist == null ? "" : artist.trim())
                        && System.currentTimeMillis() - r.optLong("t") < 3 * 60 * 60_000L) return "dubbel";
            }
            Music.addHistory(ctx, new JSONObject().put("t", System.currentTimeMillis()).put("artist", artist == null ? "" : artist.trim())
                    .put("title", title.trim()).put("source", "radio").put("station", station == null ? "" : station));
            return "";
        } catch (Exception e) { return "Bewaren lukt niet"; }
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_MIC) a.js("onMusicChanged", ""); }
}
