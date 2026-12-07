package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/**
 * Keuzes van de speler voor alle podcasts en per podcast (wens van Rene, 06-12-2026), in podcasts/overslaan.json naast
 * reclame overslaan (PodcastOverslaan.schoon): hoe ver de spoelknoppen springen, een paar seconden terug na een pauze,
 * een eigen afspeelsnelheid per podcast en een melding bij nieuwe afleveringen. Zuiver op de twee hulpjes met een
 * Context na (PodcastEigenTest).
 */
final class PodcastEigen {
    private PodcastEigen() { }

    static final int STD_TERUG = 15, STD_VOORUIT = 30, MAX_SPOEL = 300;
    /** Terug na een pauze: standaard uit; telt pas na een pauze van minstens pauzeNa seconden (standaard 5 minuten). */
    static final int STD_PAUZE_TERUG = 0, MAX_PAUZE_TERUG = 60, STD_PAUZE_NA = 300, MAX_PAUZE_NA = 24 * 3600;
    /** Korter dan dit is geen pauze (opnieuw op dezelfde aflevering tikken, even haperen). */
    static final long MIN_PAUZE_MS = 3000;

    static int spoel(int v, int std) { return v < 1 ? std : Math.min(MAX_SPOEL, v); }
    static int pauzeTerug(int v) { return Math.max(0, Math.min(MAX_PAUZE_TERUG, v)); }
    static int pauzeNa(int v) { return Math.max(0, Math.min(MAX_PAUZE_NA, v)); }
    static boolean snelheidOk(double v) { return !Double.isNaN(v) && v >= 0.5 && v <= 3; }
    static double snelheidRond(double v) { return Math.round(v * 100) / 100.0; }

    private static JSONObject per(JSONObject inst, String podId) {
        JSONObject per = inst == null ? null : inst.optJSONObject("per");
        return per == null || podId == null || podId.isEmpty() ? null : per.optJSONObject(podId);
    }

    /** {terug, vooruit} in seconden: de eigen waarden van deze podcast, anders die voor alle podcasts. */
    static int[] spoel(JSONObject inst, String podId) {
        int t = STD_TERUG, v = STD_VOORUIT;
        if (inst != null) { t = spoel(inst.optInt("spoelTerug", t), STD_TERUG); v = spoel(inst.optInt("spoelVooruit", v), STD_VOORUIT); }
        JSONObject p = per(inst, podId);
        if (p != null && p.has("spoelTerug")) t = spoel(p.optInt("spoelTerug"), t);
        if (p != null && p.has("spoelVooruit")) v = spoel(p.optInt("spoelVooruit"), v);
        return new int[]{t, v};
    }

    /** De eigen snelheid van deze podcast, of NaN: dan geldt de snelheid voor alle podcasts. */
    static float snelheid(JSONObject inst, String podId) {
        JSONObject p = per(inst, podId);
        double s = p == null ? Double.NaN : p.optDouble("snelheid", Double.NaN);
        return snelheidOk(s) ? (float) s : Float.NaN;
    }

    /** Een melding bij nieuwe afleveringen van deze podcast? Per podcast aan of uit, anders zoals bij alle podcasts. */
    static boolean melding(JSONObject inst, String podId) {
        boolean m = inst != null && inst.optBoolean("melding", false);
        JSONObject p = per(inst, podId);
        return p != null && p.has("melding") && !p.isNull("melding") ? p.optBoolean("melding", m) : m;
    }

    /** Staat ergens een melding bij nieuwe afleveringen aan (voor alle podcasts of bij één)? Dan moet de taak bijwerken. */
    static boolean meldingErgens(JSONObject inst) {
        if (inst == null) return false;
        if (inst.optBoolean("melding", false)) return true;
        JSONObject per = inst.optJSONObject("per");
        if (per == null) return false;
        for (java.util.Iterator<String> it = per.keys(); it.hasNext(); ) {
            JSONObject p = per.optJSONObject(it.next());
            if (p != null && p.optBoolean("melding", false)) return true;
        }
        return false;
    }

    /** Waar verder spelen begint na een pauze van sindsMs: terugSec eerder als de pauze minstens naSec duurde. */
    static long naPauze(long pos, long sindsMs, int terugSec, int naSec) {
        if (terugSec <= 0 || pos <= 0 || sindsMs < Math.max(MIN_PAUZE_MS, naSec * 1000L)) return pos;
        return Math.max(0, pos - terugSec * 1000L);
    }

    static long naPauze(long pos, long sindsMs, JSONObject inst) {
        if (inst == null) return pos;
        return naPauze(pos, sindsMs, pauzeTerug(inst.optInt("pauzeTerug", STD_PAUZE_TERUG)), pauzeNa(inst.optInt("pauzeNa", STD_PAUZE_NA)));
    }

    /** De snelheid die geldt voor deze podcast: de eigen, anders die voor alle podcasts. */
    static float snelheidVoor(Context c, JSONObject pod) {
        float s = snelheid(PodcastOverslaan.lees(c), PodcastOverslaan.podId(pod));
        return Float.isNaN(s) ? PodcastService.clampSpeed(Podcasts.prefs(c).getFloat("speed", 1f)) : s;
    }

    /** Een andere snelheid gekozen bij een podcast met een eigen snelheid: die van deze podcast bijwerken. */
    static boolean zetSnelheid(Context c, JSONObject pod, float v) {
        String id = PodcastOverslaan.podId(pod);
        if (!PodcastOverslaan.geldigId(id) || !snelheidOk(v)) return false;
        try {
            synchronized (PodcastOverslaan.class) {
                JSONObject inst = PodcastOverslaan.lees(c), per = inst.optJSONObject("per");
                JSONObject p = per == null ? null : per.optJSONObject(id);
                if (p == null || !p.has("snelheid")) return false;
                p.put("snelheid", snelheidRond(v));
                PodcastOverslaan.bewaar(c, inst);
            }
            return true;
        } catch (Exception e) { return false; }
    }

    static int[] spoel(Context c, JSONObject pod) { return spoel(PodcastOverslaan.lees(c), PodcastOverslaan.podId(pod)); }
}
