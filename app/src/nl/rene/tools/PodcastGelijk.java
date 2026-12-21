package nl.rene.tools;

import org.json.JSONObject;

/**
 * Volume gelijk houden binnen een aflevering (wens van Rene, 04-12-2026: "een reclameblok dat harder is, of een stem die
 * de ene keer harder en de andere keer zachter is, zodat ik niet telkens het volume hoef aan te passen"). Tijdens het
 * afspelen hangt de speler een compressor aan het geluid (DynamicsProcessing van Android 9+, PodcastGelijkEffect):
 * langzaam gelijktrekken (wat harder is dan de drempel gaat omlaag, daarna alles samen omhoog: zachte stemmen komen
 * dichterbij), stiltes stil houden (onder de stiltegrens niet versterken) en snel pieken afvangen (een begrenzer). Alleen
 * het geluid op deze telefoon; niets wordt opgeslagen of verstuurd.
 *
 * Instellingen in podcasts/overslaan.json (PodcastOverslaan.schoon): "gelijk" = {sterkte, eigen{…}} en per podcast
 * per[id].gelijk = een sterkte. Sterkte uit/licht/gemiddeld/sterk/eigen; bij eigen gelden de waarden in "eigen", die
 * Rene allemaal zelf kan instellen. Zuiver (getest in PodcastGelijkTest).
 */
final class PodcastGelijk {
    private PodcastGelijk() { }

    static final String UIT = "uit", LICHT = "licht", GEMIDDELD = "gemiddeld", STERK = "sterk", EIGEN = "eigen";
    static final String STANDAARD = GEMIDDELD;
    static final String[] STERKTES = {UIT, LICHT, GEMIDDELD, STERK, EIGEN};

    /** De waarden van de compressor. Alle niveaus in dB (0 = volle uitsturing), tijden in ms. */
    static final class Waarden {
        String sterkte = GEMIDDELD;
        float drempel, verhouding, knie, aanslag, loslaten, versterking, stilte, piek;
        Waarden(float drempel, float verhouding, float knie, float aanslag, float loslaten, float versterking, float stilte, float piek) {
            this.drempel = drempel; this.verhouding = verhouding; this.knie = knie; this.aanslag = aanslag; this.loslaten = loslaten;
            this.versterking = versterking; this.stilte = stilte; this.piek = piek;
        }
        Waarden kopie() { Waarden w = new Waarden(drempel, verhouding, knie, aanslag, loslaten, versterking, stilte, piek); w.sterkte = sterkte; return w; }
        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                o.put("drempel", drempel).put("verhouding", verhouding).put("knie", knie).put("aanslag", aanslag).put("loslaten", loslaten)
                        .put("versterking", versterking).put("stilte", stilte).put("piek", piek);
            } catch (Exception ignored) { }
            return o;
        }
        @Override public boolean equals(Object x) {
            if (!(x instanceof Waarden)) return false;
            Waarden w = (Waarden) x;
            return sterkte.equals(w.sterkte) && drempel == w.drempel && verhouding == w.verhouding && knie == w.knie && aanslag == w.aanslag
                    && loslaten == w.loslaten && versterking == w.versterking && stilte == w.stilte && piek == w.piek;
        }
        @Override public int hashCode() { return (int) (drempel * 31 + verhouding * 17 + versterking); }
    }

    /** Grenzen per waarde: {min, max}. Ook de interface gebruikt ze (via de brug). */
    static final String[] VELDEN = {"drempel", "verhouding", "knie", "aanslag", "loslaten", "versterking", "stilte", "piek"};
    static final float[][] GRENZEN = {{-60, -6}, {1, 20}, {0, 24}, {1, 500}, {20, 5000}, {0, 18}, {-90, -20}, {-12, 0}};

    /**
     * Voorinstellingen voor gesproken woord. Gemiddeld: boven -30 dB gaat het geluid voor 3 dB nog 1 dB omhoog, daarna
     * alles 8 dB omhoog; een zachte stem (-40 dB) wordt zo 8 dB harder, een harde reclame (-10 dB) ruim 5 dB zachter.
     * Lang loslaten (ruim een seconde): de versterking zakt niet per woord en komt niet in elke korte pauze terug, zodat
     * het niet "pompt"; het gedraagt zich meer als een rustige gelijkmaker dan als een compressor.
     */
    static Waarden voorinstelling(String sterkte) {
        Waarden w;
        if (LICHT.equals(sterkte)) w = new Waarden(-24, 2f, 6, 20, 1500, 4, -55, -3);
        else if (STERK.equals(sterkte)) w = new Waarden(-36, 5f, 8, 20, 900, 12, -48, -2);
        else w = new Waarden(-30, 3f, 6, 15, 1200, 8, -50, -3);
        w.sterkte = LICHT.equals(sterkte) || STERK.equals(sterkte) ? sterkte : GEMIDDELD;
        return w;
    }

    static boolean geldig(String sterkte) {
        for (String s : STERKTES) if (s.equals(sterkte)) return true;
        return false;
    }

    /**
     * Het eigen volume van de speler (fijn volume maal slaaptimer, 0..1) als versterking in dB ná de gelijkmaker. Vóór de
     * gelijkmaker trekt die een kleiner volume weer bijna helemaal op (gemiddeld: een derde blijft over), zodat een fijn
     * stapje met de volumeknop niet te horen was (wens van Rene, 21-12-2026). Op 0,1 dB afgerond, hooguit NA_MIN_DB. Zuiver.
     */
    static final float NA_MIN_DB = -60f, STIL = 0.001f;
    static float naDb(float g) {
        if (Float.isNaN(g) || g >= 1f) return 0f;
        if (g <= STIL) return NA_MIN_DB;
        return Math.max(NA_MIN_DB, Math.round(200 * Math.log10(g)) / 10f);
    }
    /** Wat de speler zelf dan nog doet: niets (1), behalve vrijwel stil (0, het einde van de slaaptimer). Zuiver. */
    static float naSpeler(float g) { return Float.isNaN(g) || g > STIL ? 1f : 0f; }

    static float grens(int i, double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) v = GRENZEN[i][0];
        return (float) Math.max(GRENZEN[i][0], Math.min(GRENZEN[i][1], Math.round(v * 10) / 10.0));
    }

    /** Het opgeschoonde blok "gelijk" (alleen bekende velden, binnen de grenzen; eigen begint als gemiddeld). */
    static JSONObject schoon(JSONObject in) {
        JSONObject o = new JSONObject();
        try {
            String s = in == null ? STANDAARD : in.optString("sterkte", STANDAARD);
            o.put("sterkte", geldig(s) ? s : STANDAARD);
            Waarden basis = voorinstelling(GEMIDDELD);
            JSONObject e = in == null ? null : in.optJSONObject("eigen");
            JSONObject b = basis.json(), uit = new JSONObject();
            for (int i = 0; i < VELDEN.length; i++) {
                double v = e != null && e.has(VELDEN[i]) ? e.optDouble(VELDEN[i], b.optDouble(VELDEN[i])) : b.optDouble(VELDEN[i]);
                uit.put(VELDEN[i], grens(i, v));
            }
            o.put("eigen", uit);
        } catch (Exception ignored) { }
        return o;
    }

    /** De sterkte voor deze podcast: die van de podcast zelf, anders de standaard. */
    static String sterkte(JSONObject cfg, String podId) {
        JSONObject g = cfg == null ? null : cfg.optJSONObject("gelijk");
        String s = g == null ? STANDAARD : g.optString("sterkte", STANDAARD);
        JSONObject per = cfg == null ? null : cfg.optJSONObject("per");
        JSONObject eigen = per == null || podId == null ? null : per.optJSONObject(podId);
        String p = eigen == null ? "" : eigen.optString("gelijk", "");
        if (geldig(p)) s = p;
        return geldig(s) ? s : STANDAARD;
    }

    /** Wat de speler voor deze podcast moet doen; null = uit. */
    static Waarden voor(JSONObject cfg, String podId) {
        String s = sterkte(cfg, podId);
        if (UIT.equals(s)) return null;
        if (!EIGEN.equals(s)) return voorinstelling(s);
        JSONObject g = schoon(cfg == null ? null : cfg.optJSONObject("gelijk"));
        JSONObject e = g.optJSONObject("eigen");
        Waarden w = new Waarden((float) e.optDouble("drempel"), (float) e.optDouble("verhouding"), (float) e.optDouble("knie"),
                (float) e.optDouble("aanslag"), (float) e.optDouble("loslaten"), (float) e.optDouble("versterking"),
                (float) e.optDouble("stilte"), (float) e.optDouble("piek"));
        w.sterkte = EIGEN;
        return w;
    }

    /**
     * Hoe hard een blijvend geluid van in dB eruit komt (de rustige toestand, zonder knie en tijden). Zuiver: om de
     * voorinstellingen te controleren en voor de uitleg op het scherm.
     */
    static float uit(Waarden w, float in) {
        if (w == null) return in;
        float o;
        if (in >= w.drempel) o = w.drempel + (in - w.drempel) / Math.max(1f, w.verhouding);
        else if (in < w.stilte) o = w.stilte - (w.stilte - in) * STILTE_VERHOUDING; // stiltes: niet opblazen
        else o = in;
        o += w.versterking;
        return o > w.piek ? w.piek + (o - w.piek) / PIEK_VERHOUDING : o; // de begrenzer vlakt af (geen harde muur)
    }

    /**
     * Onder de stiltegrens gaat het geluid voor elke dB nog zoveel dB omlaag (expander), vóór de versterking erna: ruis
     * in pauzes komt zo hooguit versterking / (verhouding - 1) dB onder de grens nog iets omhoog (bij gemiddeld ±2,7 dB).
     */
    static final float STILTE_VERHOUDING = 4f;
    /** De begrenzer: boven de piekgrens nog maar 1 dB per zoveel dB (hij meet per blok, dus pieken worden afgevlakt). */
    static final float PIEK_VERHOUDING = 20f;
}
