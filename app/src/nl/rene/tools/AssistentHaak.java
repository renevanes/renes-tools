package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Haken van de assistent in de basis ({@link ModuleHaak}): de taalmodellen na terugzetten (sleutel "ai"). */
final class AssistentHaak extends ModuleHaak {
    @Override void modellen(Context c, JSONObject m) throws Exception {
        JSONArray ai = new JSONArray();
        for (LocalAi.Model x : LocalAi.MODELS) if (LocalAi.ready(c, x)) ai.put(x.id);
        m.put("ai", ai);
    }

    /** Wat er was opnieuw downloaden (alleen als het netwerk mag: Alleen via wifi telt); een nieuwer meldt de app zelf. */
    @Override void modellenHervatten(Context c, JSONObject m, JSONObject o) throws Exception {
        JSONArray ai = m.optJSONArray("ai");
        if (ai == null) return;
        boolean netOk = ModelDownloadService.netBlocked(c) == null && ModelDownloadService.online(c);
        JSONArray keep = new JSONArray();
        for (int i = 0; i < ai.length(); i++) {
            LocalAi.Model x = LocalAi.model(ai.optString(i));
            if (x == null || LocalAi.ready(c, x)) continue;
            if (LocalAi.prefs(c).getBoolean("own_" + x.id, false)) continue; // de app downloadt hem al (en gaat vanzelf verder)
            if (netOk && LocalAi.supported()) {
                String r = LocalAi.download(c, x);
                if (r.isEmpty()) continue;
                o.put("modelErr", r);
            }
            keep.put(x.id);
        }
        m.put("ai", keep);
    }

    @Override long modellenNamen(JSONObject m, JSONArray namen) {
        JSONArray ai = m.optJSONArray("ai");
        long bytes = 0;
        if (ai != null) for (int i = 0; i < ai.length(); i++) { LocalAi.Model x = LocalAi.model(ai.optString(i)); if (x != null) { namen.put(x.label); bytes += x.size; } }
        return bytes;
    }
}
