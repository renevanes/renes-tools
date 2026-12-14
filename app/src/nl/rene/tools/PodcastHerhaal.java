package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Herhalen in de podcastspeler (wens van Rene, 14-12-2026): wat er gebeurt als een aflevering af is.
 * Wijzen: deze aflevering steeds, deze aflevering nog een paar keer, of de nieuwste 2 of 3 afleveringen van de podcast in
 * een lus. Hoort altijd bij een aflevering (of de afleveringen van de lus): kies je iets anders, dan staat het uit. Alleen in het
 * geheugen. Het zuivere deel (normaal, bij, volgende, lus) is getest in PodcastHerhaalTest.
 */
final class PodcastHerhaal {
    private PodcastHerhaal() { }

    static final String UIT = "", STEEDS = "steeds", KEER = "keer", LUS = "lus";
    static final int MAX_KEER = 3, MIN_LUS = 2, MAX_LUS = 3;

    /** De keuze: wijze, n (keer: nog zo vaak; lus: aantal afleveringen), de aflevering en (bij een lus) de afleveringen. */
    static final class Keuze {
        final String wijze; final int n; final String key; final JSONArray lus; // lus: [{ep, pod}], oudste eerst; key bij een lus: waar hij begon
        Keuze(String wijze, int n, String key, JSONArray lus) { this.wijze = wijze; this.n = n; this.key = key; this.lus = lus; }
    }

    private static volatile Keuze nu = new Keuze(UIT, 0, null, null);

    static Keuze nu() { return nu; }
    static synchronized void zet(Keuze k) { nu = k == null ? new Keuze(UIT, 0, null, null) : k; }
    static synchronized void uit() { zet(null); }

    /** Een geldige wijze; n binnen de grenzen (keer 1..MAX_KEER, lus MIN_LUS..MAX_LUS). */
    static String wijze(String w) { return STEEDS.equals(w) || KEER.equals(w) || LUS.equals(w) ? w : UIT; }
    static int n(String wijze, int n) {
        if (KEER.equals(wijze)) return Math.max(1, Math.min(MAX_KEER, n));
        if (LUS.equals(wijze)) return Math.max(MIN_LUS, Math.min(MAX_LUS, n));
        return 0;
    }

    /** Hoort de keuze bij deze aflevering (en staat hij nog aan)? */
    static boolean bij(Keuze k, String key) {
        if (k == null || key == null || key.isEmpty()) return false;
        switch (k.wijze) {
            case STEEDS: return key.equals(k.key);
            case KEER: return key.equals(k.key) && k.n > 0;
            case LUS: return index(k.lus, key) >= 0 || key.equals(k.key); // key: de aflevering waarvandaan de lus begint
            default: return false;
        }
    }
    static boolean bij(String key) { return bij(nu, key); }

    static int index(JSONArray lus, String key) {
        if (lus == null) return -1;
        for (int i = 0; i < lus.length(); i++) {
            JSONObject r = lus.optJSONObject(i), e = r == null ? null : r.optJSONObject("ep");
            if (e != null && key.equals(e.optString("key"))) return i;
        }
        return -1;
    }

    /**
     * De aflevering is af: wat speelt er nu? {ep, pod} (dezelfde, of de volgende van de lus) of null (gewoon verder).
     * cur = de aflevering die af is ({ep, pod}). Werkt de keuze bij (keer telt af).
     */
    static synchronized JSONObject naAfloop(JSONObject cur) {
        Keuze k = nu;
        JSONObject e = cur == null ? null : cur.optJSONObject("ep");
        String key = e == null ? "" : e.optString("key");
        if (!bij(k, key)) { if (KEER.equals(k.wijze) && key.equals(k.key)) uit(); return null; }
        if (STEEDS.equals(k.wijze)) return cur;
        if (KEER.equals(k.wijze)) { nu = new Keuze(KEER, k.n - 1, k.key, null); return cur; }
        int i = index(k.lus, key); // -1: de aflevering waarvandaan hij begon (hoort zelf niet bij de nieuwste), dan de eerste
        return k.lus.optJSONObject((i + 1) % k.lus.length());
    }

    /**
     * De lus (keuze van Rene, 14-12-2026): de nieuwste n afleveringen van de podcast, oudste eerst. items = de afleveringen
     * uit de feed (Podcasts.afleveringen); afleveringen zonder geldig adres doen niet mee.
     */
    static JSONArray lus(JSONArray items, JSONObject pod, int n) {
        java.util.ArrayList<JSONObject> l = new java.util.ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject e = items.optJSONObject(i);
            if (e == null || e.optString("key").isEmpty() || !Podcasts.httpUrl(e.optString("url"))) continue;
            boolean dubbel = false;
            for (JSONObject x : l) if (x.optString("key").equals(e.optString("key"))) dubbel = true;
            if (!dubbel) l.add(e);
        }
        java.util.Collections.sort(l, (a, b) -> Long.compare(b.optLong("date"), a.optLong("date"))); // nieuwste eerst (stabiel)
        JSONArray uit = new JSONArray();
        for (int i = Math.min(n, l.size()) - 1; i >= 0; i--)
            try { uit.put(new JSONObject().put("ep", l.get(i)).put("pod", pod == null ? new JSONObject() : pod)); } catch (Exception ignored) { }
        return uit;
    }

    /** Voor de interface: {wijze, n, key, lus: [keys]}. */
    static JSONObject json() {
        Keuze k = nu;
        JSONObject o = new JSONObject();
        try {
            o.put("wijze", k.wijze).put("n", k.n);
            if (k.key != null) o.put("key", k.key);
            if (k.lus != null) {
                JSONArray keys = new JSONArray();
                for (int i = 0; i < k.lus.length(); i++) { JSONObject r = k.lus.optJSONObject(i); keys.put(r == null || r.optJSONObject("ep") == null ? "" : r.optJSONObject("ep").optString("key")); }
                o.put("lus", keys);
            }
        } catch (Exception ignored) { }
        return o;
    }
}
