package nl.rene.tools;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Podcasts: wanneer een aflevering als beluisterd telt (de drempel), en de instellingen ervoor. */
public class PodcastAfTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        long uur = 3_600_000L;
        // Op tijd: 1 minuut
        check(PodcastAf.af(uur - 20_000, uur, 60, 100, -1), "20 seconden voor het einde: beluisterd");
        check(PodcastAf.af(uur - 60_000, uur, 60, 100, -1), "precies 1 minuut voor het einde: beluisterd");
        check(!PodcastAf.af(uur - 61_000, uur, 60, 100, -1), "net meer dan 1 minuut over: niet");
        check(!PodcastAf.af(uur - 20_000, uur, 0, 100, -1), "drempel uit: niet");
        // Op procenten: 98%
        check(PodcastAf.af(uur * 98 / 100, uur, 0, 98, -1), "98% gehoord: beluisterd");
        check(!PodcastAf.af(uur * 97 / 100, uur, 0, 98, -1), "97% gehoord bij een drempel van 98%: niet");
        check(PodcastAf.af(uur * 98 / 100, uur, 60, 98, -1), "tijd of procent: wat het eerst komt (procent)");
        check(PodcastAf.af(uur - 30_000, uur, 60, 99, -1), "tijd of procent: wat het eerst komt (tijd)");
        // Korte aflevering: niet vóór de helft, ook niet met een lange drempel
        long kort = 4 * 60_000L;
        check(!PodcastAf.af(60_000, kort, 300, 100, -1), "korte aflevering: 5 minuten drempel maakt hem niet al na 1 minuut af");
        check(PodcastAf.af(2 * 60_000L + 1, kort, 300, 100, -1), "korte aflevering: na de helft wel");
        // Onbekende lengte of niets gehoord
        check(!PodcastAf.af(50_000, 0, 60, 98, -1), "lengte onbekend: niet");
        check(!PodcastAf.af(0, uur, 60, 98, -1), "nog niets gehoord: niet");
        check(PodcastAf.af(uur, uur, 0, 100, -1), "op het einde: beluisterd, ook zonder drempel");

        // Wat er nog over is, is alleen reclame of het overgeslagen einde
        List<PodcastOverslaan.Stuk> st = new ArrayList<>();
        st.add(new PodcastOverslaan.Stuk(10 * 60_000L, 11 * 60_000L, PodcastOverslaan.RECLAME, ""));
        st.add(new PodcastOverslaan.Stuk(uur - 5 * 60_000L, uur - 3 * 60_000L, PodcastOverslaan.RECLAME, ""));
        st.add(new PodcastOverslaan.Stuk(uur - 3 * 60_000L - 1000, uur, PodcastOverslaan.RECLAME, ""));
        long staart = PodcastAf.staartVanaf(st, -1, uur);
        check(staart == uur - 5 * 60_000L, "staart: aansluitende reclame tot het einde");
        check(PodcastAf.af(uur - 5 * 60_000L, uur, 60, 100, staart), "in de reclame aan het einde: beluisterd");
        check(!PodcastAf.af(uur - 6 * 60_000L, uur, 60, 100, staart), "net vóór de reclame aan het einde: niet");
        check(PodcastAf.staartVanaf(st.subList(0, 1), -1, uur) == -1, "reclame halverwege is geen staart");
        long outro = uur - 2 * 60_000L;
        check(PodcastAf.staartVanaf(new ArrayList<>(), outro, uur) == outro, "het overgeslagen einde telt als staart");
        check(PodcastAf.staartVanaf(st, outro, uur) == uur - 5 * 60_000L, "einde plus reclame ervoor");
        check(PodcastAf.staartVanaf(null, -1, 0) == -1, "zonder lengte geen staart");

        // Instellingen: standaard, opschonen en per podcast
        JSONObject leeg = PodcastOverslaan.schoon(new JSONObject());
        check(leeg.optInt("afSec") == 60 && leeg.optInt("afPct") == 98, "standaard 1 minuut en 98%");
        JSONObject vies = PodcastOverslaan.schoon(new JSONObject("{\"afSec\":99999,\"afPct\":12,\"per\":{\"p1\":{\"afSec\":-5,\"afPct\":150},\"p2\":{\"intro\":10},\"x y\":{\"afSec\":30}}}"));
        check(vies.optInt("afSec") == 600, "seconden begrensd op 10 minuten");
        check(vies.optInt("afPct") == 80, "procent niet lager dan 80");
        JSONObject p1 = vies.getJSONObject("per").getJSONObject("p1");
        check(p1.optInt("afSec") == 0 && p1.optInt("afPct") == 100, "per podcast begrensd (0 = uit, 100 = uit)");
        check(!vies.getJSONObject("per").getJSONObject("p2").has("afSec"), "per podcast alleen wat er is ingesteld");
        check(!vies.getJSONObject("per").has("x y"), "ongeldig id weg");
        JSONObject inst = PodcastOverslaan.schoon(new JSONObject("{\"afSec\":30,\"afPct\":100,\"per\":{\"p1\":{\"afPct\":95}}}"));
        check(Arrays.equals(PodcastAf.drempel(inst, "p1"), new int[]{30, 95}), "per podcast: eigen procent, standaard tijd");
        check(Arrays.equals(PodcastAf.drempel(inst, "p9"), new int[]{30, 100}), "andere podcast: de standaard");
        check(Arrays.equals(PodcastAf.drempel(null, null), new int[]{60, 98}), "zonder instellingen: de standaard");

        // Eenmalig: wat nu al binnen de drempel open staat
        JSONObject vg = new JSONObject()
                .put("e1", new JSONObject().put("p", uur - 20_000).put("d", uur).put("done", false))
                .put("e2", new JSONObject().put("p", uur / 2).put("d", uur).put("done", false))
                .put("e3", new JSONObject().put("p", 0).put("d", uur).put("done", true))
                .put("e4", new JSONObject().put("p", uur - 90_000).put("d", uur).put("done", false));
        Map<String, String> podVan = new HashMap<>();
        podVan.put("e4", "p4");
        JSONObject inst2 = PodcastOverslaan.schoon(new JSONObject("{\"per\":{\"p4\":{\"afSec\":120}}}"));
        List<String> b = PodcastAf.binnen(vg, podVan, inst2);
        java.util.Collections.sort(b);
        check(b.equals(Arrays.asList("e1", "e4")), "eenmalig: binnen de drempel (ook per podcast), niet halverwege of al beluisterd: " + b);

        // Verder luisteren na een markering door de drempel: waar hij was; anders de plek of vooraan
        check(Podcasts.startVan(new JSONObject().put("p", 0).put("done", true).put("af", 3_540_000L)) == 3_540_000L, "beluisterd door de drempel: verder waar je was");
        check(Podcasts.startVan(new JSONObject().put("p", 0).put("done", true)) == 0, "gewoon beluisterd: vooraan");
        check(Podcasts.startVan(new JSONObject().put("p", 1234).put("done", false)) == 1234, "open: de bewaarde plek");
        check(Podcasts.startVan(null) == 0, "nooit gespeeld: vooraan");
        // Wat Rene zelf liet spelen telt niet als staart
        java.util.Set<Long> toe = new java.util.HashSet<>(); toe.add(uur - 5 * 60_000L);
        check(PodcastAf.staartVanaf(PodcastAf.zonder(st, toe), -1, uur) == uur - 3 * 60_000L - 1000, "zelf toegelaten reclame telt niet mee in de staart");
        check(PodcastAf.zonder(null, toe).isEmpty() && PodcastAf.zonder(st, null).size() == 3, "zonder: leeg en zonder toegestaan");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("PodcastAfTest: alles goed");
    }
}
