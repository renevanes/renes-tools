package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Haken van Spraak (uitschrijven, modellen) in de basis ({@link ModuleHaak}); de spraakmodellen na terugzetten (sleutel "spraak"). */
final class TranscribeHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) TranscribeJob.ensureScheduled(c); }

    @Override void plannen(Context c, boolean naHerstel) { TranscribeJob.ensureScheduled(c); }

    @Override void bezig(java.util.List<String> wat) {
        if (TranscribeService.busy) wat.add("gesprekken uitschrijven of een spraakmodel downloaden");
        if (!ModelDownloadService.RUN.isEmpty() || !ModelDownloadService.QUEUED.isEmpty()) wat.add("het downloaden van een model");
    }

    @Override void modellen(Context c, JSONObject m) throws Exception {
        JSONArray sp = new JSONArray();
        for (Transcribe.Model x : Transcribe.MODELS) if (Transcribe.modelFile(c, x).isFile()) sp.put(x.id);
        m.put("spraak", sp);
    }

    /** Wat er was opnieuw downloaden, één tegelijk (de dienst doet er één); de rest wacht op de volgende keer. */
    @Override void modellenHervatten(Context c, JSONObject m, JSONObject o) throws Exception {
        JSONArray sp = m.optJSONArray("spraak");
        if (sp == null) return;
        boolean netOk = ModelDownloadService.netBlocked(c) == null && ModelDownloadService.online(c);
        JSONArray keep = new JSONArray();
        for (int i = 0; i < sp.length(); i++) {
            Transcribe.Model x = Transcribe.model(sp.optString(i));
            if (x == null || Transcribe.modelFile(c, x).isFile()) continue;
            keep.put(x.id);
            if (netOk && !TranscribeService.busy && keep.length() == 1) {
                Transcribe.prefs(c).edit().putString("status", "{\"running\":true,\"phase\":\"download\",\"pct\":0}").putString("dlModel", x.id).apply();
                TranscribeService.download(c, x.id);
            }
        }
        m.put("spraak", keep);
    }

    @Override long modellenNamen(JSONObject m, JSONArray namen) {
        JSONArray sp = m.optJSONArray("spraak");
        long bytes = 0;
        if (sp != null) for (int i = 0; i < sp.length(); i++) { Transcribe.Model x = Transcribe.model(sp.optString(i)); if (x != null) { namen.put("Spraakmodel " + x.label); bytes += x.size; } }
        return bytes;
    }

    @Override String modellenWacht(Context c) { return ModelDownloadService.netBlocked(c); }

    @Override boolean klinkt() { return ReadAloud.klinkt() || SystemSpeech.active(); }
}
