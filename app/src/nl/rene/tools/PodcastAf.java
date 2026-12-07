package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Wanneer telt een aflevering als beluisterd? (wens van Rene, 03-12-2026: "staat er aan het eind nog 20 seconden reclame,
 * dan luister ik dat nooit meer, en dan wil ik niet dat hij open blijft staan"). Stopt of pauzeert hij (of kiest hij iets
 * anders) terwijl er nog minder dan {@code afSec} seconden over is, of nadat hij {@code afPct} procent hoorde, dan is de
 * aflevering beluisterd. Ook als wat er nog over is alleen reclame of het overgeslagen einde is. Alleen markeren: de
 * speler speelt gewoon door tot het eind. De instellingen staan in podcasts/overslaan.json (PodcastOverslaan, ook per
 * podcast), zodat ze meegaan in de backup.
 */
final class PodcastAf {
    private PodcastAf() { }

    static final int STANDAARD_SEC = 60, STANDAARD_PCT = 98;
    /** 0 seconden = niet op tijd; 100% = niet op procenten. */
    static final int MAX_SEC = 600, MIN_PCT = 80, UIT_PCT = 100;
    /** Pas vanaf de helft: een lange drempel bij een korte aflevering mag hem niet meteen afmaken. */
    static final int MIN_DEEL = 50;
    /** Speling bij een stuk reclame aan het eind (hoofdstukken sluiten niet altijd precies aan). */
    static final long AANSLUIT_MS = 2000;

    static int sec(int v) { return Math.max(0, Math.min(MAX_SEC, v)); }
    static int pct(int v) { return v >= UIT_PCT || v <= 0 ? UIT_PCT : Math.max(MIN_PCT, v); }

    /** De drempel voor één podcast (eigen waarden, anders de standaard). [0] = seconden, [1] = procent. */
    static int[] drempel(JSONObject inst, String podId) {
        int s = inst == null ? STANDAARD_SEC : sec(inst.optInt("afSec", STANDAARD_SEC));
        int p = inst == null ? STANDAARD_PCT : pct(inst.optInt("afPct", STANDAARD_PCT));
        JSONObject per = inst == null ? null : inst.optJSONObject("per"), eigen = per == null || podId == null ? null : per.optJSONObject(podId);
        if (eigen != null) {
            if (eigen.has("afSec")) s = sec(eigen.optInt("afSec", s));
            if (eigen.has("afPct")) p = pct(eigen.optInt("afPct", p));
        }
        return new int[]{s, p};
    }

    /**
     * Vanaf waar het eind van de aflevering alleen nog overgeslagen stukken is (reclame of het einde), of -1. Zuiver.
     */
    static long staartVanaf(List<PodcastOverslaan.Stuk> stukken, long outroVan, long dur) {
        if (dur <= 0) return -1;
        long vanaf = outroVan > 0 && outroVan < dur ? outroVan : dur;
        boolean verschoven = true;
        while (verschoven && stukken != null) {
            verschoven = false;
            for (PodcastOverslaan.Stuk s : stukken) {
                if (s.van < vanaf && s.tot >= vanaf - AANSLUIT_MS) { vanaf = s.van; verschoven = true; }
            }
        }
        return vanaf < dur ? vanaf : -1;
    }

    /** De stukken zonder die Rene deze keer zelf liet spelen (Terug na overslaan): die tellen niet als "alleen reclame". Zuiver. */
    static List<PodcastOverslaan.Stuk> zonder(List<PodcastOverslaan.Stuk> stukken, java.util.Set<Long> toegestaan) {
        List<PodcastOverslaan.Stuk> uit = new java.util.ArrayList<>();
        if (stukken != null) for (PodcastOverslaan.Stuk s : stukken) if (toegestaan == null || !toegestaan.contains(s.van)) uit.add(s);
        return uit;
    }

    /** Telt deze plek als beluisterd? Zuiver. staart = staartVanaf (of -1). */
    static boolean af(long pos, long dur, int sec, int pct, long staart) {
        if (dur <= 0 || pos <= 0 || pos * 100 < dur * MIN_DEEL) return false;
        if (pos >= dur) return true;
        if (sec > 0 && dur - pos <= sec * 1000L) return true;
        if (pct < UIT_PCT && pos * 100 >= dur * pct) return true;
        return staart > 0 && pos >= staart - AANSLUIT_MS;
    }

    /** Met de instellingen op de telefoon (zonder hoofdstukken: die kent alleen de speler). */
    static boolean af(Context c, String podId, long pos, long dur) {
        int[] d = drempel(PodcastOverslaan.lees(c), podId);
        return af(pos, dur, d[0], d[1], -1);
    }

    // ---------- eenmalig: wat nu al binnen de drempel open staat (keuze van Rene) ----------

    static final int VERSIE = 1;
    private static final String SLEUTEL = "afDrempelVersie";

    /** De sleutels van open afleveringen die binnen de drempel vallen. Zuiver. podVan: aflevering → podcast (kan ontbreken). */
    static java.util.List<String> binnen(JSONObject voortgang, Map<String, String> podVan, JSONObject inst) {
        java.util.List<String> uit = new java.util.ArrayList<>();
        if (voortgang == null) return uit;
        for (Iterator<String> it = voortgang.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject p = voortgang.optJSONObject(k);
            if (p == null || p.optBoolean("done")) continue;
            int[] d = drempel(inst, podVan == null ? null : podVan.get(k));
            if (af(p.optLong("p"), p.optLong("d"), d[0], d[1], -1)) uit.add(k);
        }
        return uit;
    }

    /** Eén keer na de update: wat nu al binnen de drempel open staat als beluisterd markeren. */
    static void eenmalig(Context c) {
        android.content.SharedPreferences pr = Podcasts.prefs(c);
        if (pr.getInt(SLEUTEL, 0) >= VERSIE) return;
        Map<String, String> podVan = new HashMap<>();
        JSONArray recent = Podcasts.recent(c);
        for (int i = 0; i < recent.length(); i++) {
            JSONObject r = recent.optJSONObject(i);
            if (r == null) continue;
            JSONObject ep = r.optJSONObject("ep");
            String key = ep == null ? r.optString("key") : ep.optString("key");
            String pid = PodcastOverslaan.podId(r.optJSONObject("pod"));
            if (!key.isEmpty() && !pid.isEmpty()) podVan.put(key, pid);
        }
        String nu = "";
        try { String e = PodcastService.ep; if (e != null) nu = new JSONObject(e).optString("key"); } catch (Exception ignored) { } // wat de speler vasthoudt (ook gepauzeerd): niet
        java.util.List<String> keys = binnen(Podcasts.progress(c), podVan, PodcastOverslaan.lees(c));
        int n = 0;
        for (String k : keys) {
            if (k.equals(nu)) continue;
            JSONObject p = Podcasts.progressOf(c, k);
            if (p == null || p.optBoolean("done")) continue;
            Podcasts.saveAf(c, k, p.optLong("p"), p.optLong("d"), true);
            n++;
        }
        pr.edit().putInt(SLEUTEL, VERSIE).apply();
        if (n > 0) App.log(c, "PODCAST", "beluisterd door de drempel (eenmalig): " + n);
    }
}
