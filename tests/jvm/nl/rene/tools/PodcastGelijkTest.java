package nl.rene.tools;

import org.json.JSONObject;

/** Volume gelijk houden: voorinstellingen, opschonen, per podcast en wat de compressor met hard en zacht doet. */
public class PodcastGelijkTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // Standaard: gemiddeld, ook zonder instellingen
        PodcastGelijk.Waarden std = PodcastGelijk.voor(null, null);
        check(std != null && PodcastGelijk.GEMIDDELD.equals(std.sterkte), "zonder instellingen: gemiddeld");
        check(PodcastGelijk.voor(PodcastOverslaan.schoon(new JSONObject()), "p1").equals(PodcastGelijk.voorinstelling(PodcastGelijk.GEMIDDELD)), "lege instellingen: gemiddeld");

        // Wat de voorinstellingen doen met gesproken woord: zacht omhoog, hard omlaag, verschil kleiner
        for (String st : new String[]{PodcastGelijk.LICHT, PodcastGelijk.GEMIDDELD, PodcastGelijk.STERK}) {
            PodcastGelijk.Waarden w = PodcastGelijk.voorinstelling(st);
            float zacht = PodcastGelijk.uit(w, -40), gewoon = PodcastGelijk.uit(w, -24), hard = PodcastGelijk.uit(w, -10);
            check(zacht > -40, st + ": zachte stem harder (" + zacht + ")");
            check(hard - zacht < 30, st + ": verschil tussen hard en zacht kleiner dan 30 dB (" + (hard - zacht) + ")");
            check(hard <= w.piek, st + ": harde reclame onder de piekgrens");
            check(PodcastGelijk.uit(w, -80) <= -80 + 0.01f, st + ": stilte wordt niet opgeblazen");
            check(PodcastGelijk.uit(w, w.stilte - 6) <= w.stilte - 6, st + ": ruis net onder de stiltegrens niet harder (" + PodcastGelijk.uit(w, w.stilte - 6) + ")");
            check(w.loslaten >= 800, st + ": rustig loslaten, geen pompen tussen woorden");
            check(gewoon >= -24, st + ": gewoon praten niet zachter");
        }
        float vLicht = PodcastGelijk.uit(PodcastGelijk.voorinstelling(PodcastGelijk.LICHT), -10) - PodcastGelijk.uit(PodcastGelijk.voorinstelling(PodcastGelijk.LICHT), -40);
        float vSterk = PodcastGelijk.uit(PodcastGelijk.voorinstelling(PodcastGelijk.STERK), -10) - PodcastGelijk.uit(PodcastGelijk.voorinstelling(PodcastGelijk.STERK), -40);
        check(vSterk < vLicht, "sterk trekt meer gelijk dan licht (" + vSterk + " < " + vLicht + ")");
        check(PodcastGelijk.uit(null, -12) == -12, "uit: niets veranderd");

        // Eigen volume na de gelijkmaker (anders trekt die een fijn stapje weer gelijk)
        check(PodcastGelijk.naDb(1f) == 0f && PodcastGelijk.naDb(1.2f) == 0f, "vol volume: 0 dB");
        check(Math.abs(PodcastGelijk.naDb(0.5f) + 6.0f) < 0.05f, "halve amplitude: -6 dB (" + PodcastGelijk.naDb(0.5f) + ")");
        check(PodcastGelijk.naDb((float) Math.pow(10, -1.0 / 20)) == -1.0f, "fijn stapje van 1 dB: -1 dB");
        check(PodcastGelijk.naDb(0f) == PodcastGelijk.NA_MIN_DB && PodcastGelijk.naDb(0.0001f) == PodcastGelijk.NA_MIN_DB, "stil: de ondergrens");
        check(PodcastGelijk.naDb(Float.NaN) == 0f, "onbekend: niets");
        check(PodcastGelijk.naSpeler(0.8f) == 1f && PodcastGelijk.naSpeler(0f) == 0f, "de speler zelf: vol, behalve stil");

        // Opschonen: grenzen, onbekende sterkte, onbekende velden
        JSONObject g = PodcastGelijk.schoon(new JSONObject("{\"sterkte\":\"heel hard\",\"eigen\":{\"drempel\":-500,\"verhouding\":99,\"aanslag\":0,\"loslaten\":1e9,\"piek\":5,\"raar\":1}}"));
        check(PodcastGelijk.STANDAARD.equals(g.optString("sterkte")), "onbekende sterkte: de standaard");
        JSONObject e = g.getJSONObject("eigen");
        check(e.optDouble("drempel") == -60 && e.optDouble("verhouding") == 20 && e.optDouble("aanslag") == 1 && e.optDouble("loslaten") == 5000 && e.optDouble("piek") == 0, "eigen waarden binnen de grenzen");
        check(!e.has("raar") && e.length() == PodcastGelijk.VELDEN.length, "alleen bekende velden");
        check(e.optDouble("versterking") == 8, "ontbrekend veld: zoals gemiddeld");
        check(PodcastGelijk.schoon(new JSONObject("{\"eigen\":{\"drempel\":\"NaN\"}}")).getJSONObject("eigen").optDouble("drempel") == -60, "geen getal: binnen de grenzen");

        // Per podcast en eigen instellingen
        JSONObject cfg = PodcastOverslaan.schoon(new JSONObject("{\"gelijk\":{\"sterkte\":\"eigen\",\"eigen\":{\"drempel\":-20,\"verhouding\":4,\"versterking\":3}},"
                + "\"per\":{\"p1\":{\"gelijk\":\"uit\"},\"p2\":{\"gelijk\":\"sterk\"},\"p3\":{\"gelijk\":\"onzin\",\"intro\":5}}}"));
        check(PodcastGelijk.voor(cfg, "p1") == null, "per podcast uit");
        check(PodcastGelijk.STERK.equals(PodcastGelijk.voor(cfg, "p2").sterkte), "per podcast sterk");
        PodcastGelijk.Waarden w3 = PodcastGelijk.voor(cfg, "p3");
        check(PodcastGelijk.EIGEN.equals(w3.sterkte) && w3.drempel == -20 && w3.verhouding == 4 && w3.versterking == 3 && w3.knie == 6, "onbekende keuze per podcast: de standaard (eigen)");
        check(!cfg.getJSONObject("per").getJSONObject("p3").has("gelijk"), "onbekende keuze per podcast weg bij opschonen");
        check(PodcastGelijk.UIT.equals(PodcastGelijk.sterkte(cfg, "p1")) && PodcastGelijk.EIGEN.equals(PodcastGelijk.sterkte(cfg, "p9")), "sterkte per podcast en standaard");
        JSONObject alleenUit = PodcastOverslaan.schoon(new JSONObject("{\"gelijk\":{\"sterkte\":\"uit\"},\"per\":{\"p2\":{\"gelijk\":\"licht\"}}}"));
        check(PodcastGelijk.voor(alleenUit, "p9") == null && PodcastGelijk.LICHT.equals(PodcastGelijk.voor(alleenUit, "p2").sterkte), "standaard uit, één podcast aan");

        // Overslaan-instellingen blijven werken naast gelijk
        check(cfg.getJSONObject("per").getJSONObject("p3").optInt("intro") == 5, "intro per podcast blijft");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("PodcastGelijkTest: alles goed");
    }
}
