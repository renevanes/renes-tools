package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/** Podcasts: spoelknoppen, terug na een pauze, eigen snelheid en melding per podcast, en welke podcasts een melding krijgen. */
public class PodcastEigenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // Opschonen: standaarden en grenzen
        JSONObject leeg = PodcastOverslaan.schoon(new JSONObject());
        check(leeg.optInt("spoelTerug") == 15 && leeg.optInt("spoelVooruit") == 30, "standaard 15 s terug en 30 s vooruit");
        check(leeg.optInt("pauzeTerug") == 0 && leeg.optInt("pauzeNa") == 300, "terug na een pauze: standaard uit, na 5 minuten");
        check(!leeg.optBoolean("melding"), "melding bij nieuwe afleveringen: standaard uit");
        JSONObject gek = PodcastOverslaan.schoon(new JSONObject("{\"spoelTerug\":9999,\"spoelVooruit\":-4,\"pauzeTerug\":500,\"pauzeNa\":-1,\"melding\":true}"));
        check(gek.optInt("spoelTerug") == PodcastEigen.MAX_SPOEL, "spoelen hooguit " + PodcastEigen.MAX_SPOEL + " s");
        check(gek.optInt("spoelVooruit") == 30, "een ongeldige waarde wordt de standaard");
        check(gek.optInt("pauzeTerug") == PodcastEigen.MAX_PAUZE_TERUG && gek.optInt("pauzeNa") == 0, "terug na een pauze binnen de grenzen");
        check(gek.optBoolean("melding"), "melding aan blijft aan");

        JSONObject per = PodcastOverslaan.schoon(new JSONObject("{\"spoelTerug\":10,\"per\":{"
                + "\"a1\":{\"spoelTerug\":5,\"spoelVooruit\":60,\"snelheid\":1.333,\"melding\":true},"
                + "\"b2\":{\"snelheid\":7,\"melding\":\"ja\",\"spoelTerug\":0},"
                + "\"c3\":{\"melding\":false}}}"));
        JSONObject p1 = per.getJSONObject("per").getJSONObject("a1");
        check(p1.optInt("spoelTerug") == 5 && p1.optInt("spoelVooruit") == 60, "per podcast: eigen spoelknoppen");
        check(Math.abs(p1.optDouble("snelheid") - 1.33) < 1e-9, "per podcast: snelheid afgerond op twee cijfers");
        check(!per.getJSONObject("per").has("b2"), "een ongeldige snelheid, melding of 0 s telt niet: geen eigen instellingen");
        check(per.getJSONObject("per").getJSONObject("c3").has("melding"), "per podcast uitgezette melding blijft bewaard");

        int[] s1 = PodcastEigen.spoel(per, "a1"), s2 = PodcastEigen.spoel(per, "zz"), s0 = PodcastEigen.spoel((JSONObject) null, (String) null);
        check(s1[0] == 5 && s1[1] == 60, "spoelen: de eigen waarden van de podcast");
        check(s2[0] == 10 && s2[1] == 30, "spoelen: anders zoals bij alle podcasts");
        check(s0[0] == 15 && s0[1] == 30, "spoelen zonder instellingen: 15 en 30");
        check(Math.abs(PodcastEigen.snelheid(per, "a1") - 1.33f) < 1e-6, "eigen snelheid van een podcast");
        check(Float.isNaN(PodcastEigen.snelheid(per, "zz")), "geen eigen snelheid: die voor alle podcasts");

        check(PodcastEigen.melding(per, "a1") && !PodcastEigen.melding(per, "zz"), "melding: per podcast aan, anders zoals bij alle (uit)");
        JSONObject allesAan = PodcastOverslaan.schoon(new JSONObject("{\"melding\":true,\"per\":{\"c3\":{\"melding\":false}}}"));
        check(PodcastEigen.melding(allesAan, "zz") && !PodcastEigen.melding(allesAan, "c3"), "melding: voor alle aan, per podcast uit te zetten");
        check(PodcastEigen.meldingErgens(per) && PodcastEigen.meldingErgens(allesAan) && !PodcastEigen.meldingErgens(leeg), "ergens een melding aan: de taak moet bijwerken");

        // Terug na een pauze
        long min = 60_000L;
        check(PodcastEigen.naPauze(10 * min, 6 * min, 10, 300) == 10 * min - 10_000, "6 minuten gepauzeerd: 10 seconden terug");
        check(PodcastEigen.naPauze(10 * min, 4 * min, 10, 300) == 10 * min, "korter dan 5 minuten: niet terug");
        check(PodcastEigen.naPauze(10 * min, 6 * min, 0, 300) == 10 * min, "uit: niet terug");
        check(PodcastEigen.naPauze(5_000, 6 * min, 10, 300) == 0, "niet voorbij het begin");
        check(PodcastEigen.naPauze(10 * min, 1_000, 10, 0) == 10 * min, "elke pauze, maar niet een tel (opnieuw tikken)");
        check(PodcastEigen.naPauze(10 * min, 5_000, 10, 0) == 10 * min - 10_000, "elke pauze: na een paar tellen wel");
        check(PodcastEigen.naPauze(0, 6 * min, 10, 300) == 0, "aan het begin: niets");
        check(PodcastEigen.naPauze(10 * min, 6 * min, PodcastOverslaan.schoon(new JSONObject("{\"pauzeTerug\":20}"))) == 10 * min - 20_000, "uit de instellingen");

        // Meldingen: welke podcasts
        JSONArray subs = new JSONArray()
                .put(new JSONObject().put("id", "a1").put("title", "A").put("checked", 1).put("newest", 2000))
                .put(new JSONObject().put("id", "zz").put("title", "Z").put("checked", 1).put("newest", 2000))
                .put(new JSONObject().put("id", "nieuw").put("title", "N").put("newest", 2000));
        Map<String, Long> voor = PodcastMelding.stand(subs);
        check(voor.size() == 2 && voor.get("a1") == 2000 && !voor.containsKey("nieuw"), "stand: alleen podcasts die al eens bijgewerkt zijn");
        check(PodcastMelding.teMelden(subs, voor, allesAan).isEmpty(), "niets nieuws: geen melding");
        subs.getJSONObject(0).put("newest", 3000); subs.getJSONObject(1).put("newest", 3000);
        voor.put("nieuw", 0L);
        List<JSONObject> m1 = PodcastMelding.teMelden(subs, voor, per);
        check(m1.size() == 1 && "a1".equals(m1.get(0).optString("id")), "alleen waar de melding aan staat: " + m1.size());
        check(PodcastMelding.teMelden(subs, voor, allesAan).size() == 2, "voor alle aan: elke podcast met iets nieuws");
        JSONArray items = new JSONArray().put(new JSONObject().put("date", 1000).put("title", "oud"))
                .put(new JSONObject().put("date", 3000).put("title", "nieuwst")).put(new JSONObject().put("date", 2500).put("title", "nieuw"));
        List<JSONObject> nw = PodcastMelding.nieuwer(items, 2000);
        check(nw.size() == 2 && "nieuwst".equals(nw.get(0).optString("title")), "de nieuwe afleveringen, nieuwste eerst");
        check(PodcastMelding.nieuwer(null, 0).isEmpty(), "geen feed: niets");
        check(PodcastMelding.nr("a1") >= 5300 && PodcastMelding.nr("a1") < 5380, "eigen reeks nummers");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("PodcastEigenTest: alles goed");
    }
}
