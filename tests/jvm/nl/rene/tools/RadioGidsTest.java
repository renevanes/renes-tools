package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/** Radiogids: zenders herkennen en uitzendingen van een bron netjes maken. */
public final class RadioGidsTest {
    private static int checks;
    private static void check(boolean c, String t) { checks++; if (!c) throw new AssertionError(t); }

    public static void main(String[] args) throws Exception {
        check(RadioGids.bronVoor("BNR Nieuwsradio", "").equals("bnr"), "naam BNR");
        check(RadioGids.bronVoor("bnr", "").equals("bnr"), "korte naam");
        check(RadioGids.bronVoor("Radio X", "https://stream.voorbeeld.nl/bnr_mp3_128_20").equals("bnr"), "stream-adres BNR");
        check(RadioGids.bronVoor("BNR Business Beats", "https://stream.voorbeeld.nl/beats").isEmpty(), "andere zender van BNR heeft geen gids");
        check(RadioGids.bronVoor("Radio 538", "https://stream.voorbeeld.nl/538").isEmpty(), "onbekende zender");
        check(RadioGids.bronVoor(null, null).isEmpty(), "niets");

        JSONArray ruw = new JSONArray()
                .put(new JSONObject().put("titel", "Later").put("start", 2000).put("eind", 3000).put("audio", "https://cdn.voorbeeld.nl/a.mp3"))
                .put(new JSONObject().put("titel", "Eerst\u0007 programma").put("start", 1000).put("eind", 900)
                        .put("audio", "javascript:alert(1)").put("beeld", "http://onveilig.nl/x.png").put("id", "<b>"))
                .put(new JSONObject().put("titel", "").put("start", 5))
                .put(new JSONObject().put("titel", "Zonder start"));
        JSONArray n = RadioGids.netjes(ruw);
        check(n.length() == 2, "alleen bruikbare uitzendingen");
        JSONObject a = n.getJSONObject(0), b = n.getJSONObject(1);
        check(a.getString("titel").equals("Eerst programma") && !a.has("eind") && !a.has("audio") && !a.has("beeld"), "opgeschoond, geen onveilige adressen");
        check(!a.getString("id").contains("<"), "eigen id als het id niet deugt");
        check(b.getString("audio").equals("https://cdn.voorbeeld.nl/a.mp3") && b.getLong("eind") == 3000, "op volgorde, adres blijft");

        check(RadioGids.gids("Radio 538", "", "2026-12-19").has("fout"), "geen gids");
        check(RadioGids.gids("BNR", "", "19-12-2026").optString("fout").contains("datum"), "datum gecontroleerd");
        check(RadioGids.datumOk("2026-12-19") && !RadioGids.datumOk("2026-1-9"), "datumvorm");
        System.out.println("RadioGidsTest: " + checks + " controles in orde");
    }
}
