package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/** Podcasts: herhalen (deze aflevering steeds, een paar keer, of de laatste afleveringen in een lus) en de avondmodus. */
public class PodcastHerhaalTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static JSONObject ep(String key) throws Exception { return new JSONObject().put("key", key).put("url", "https://voorbeeld.nl/" + key + ".mp3"); }
    static JSONObject rij(String key) throws Exception { return new JSONObject().put("ep", ep(key)).put("pod", new JSONObject().put("title", "P")); }
    static String key(JSONObject r) { return r == null ? null : r.optJSONObject("ep").optString("key"); }

    public static void main(String[] a) throws Exception {
        // Grenzen
        check(PodcastHerhaal.wijze("iets").equals(PodcastHerhaal.UIT), "onbekende wijze = uit");
        check(PodcastHerhaal.n(PodcastHerhaal.KEER, 9) == 3 && PodcastHerhaal.n(PodcastHerhaal.KEER, 0) == 1, "keer: 1 tot 3");
        check(PodcastHerhaal.n(PodcastHerhaal.LUS, 1) == 2 && PodcastHerhaal.n(PodcastHerhaal.LUS, 5) == 3, "lus: 2 of 3 afleveringen");

        // Steeds: dezelfde aflevering, alleen deze
        PodcastHerhaal.zet(new PodcastHerhaal.Keuze(PodcastHerhaal.STEEDS, 0, "a", null));
        check(PodcastHerhaal.bij("a") && !PodcastHerhaal.bij("b"), "steeds hoort alleen bij zijn aflevering");
        check("a".equals(key(PodcastHerhaal.naAfloop(rij("a")))), "steeds: af = dezelfde opnieuw");
        check("a".equals(key(PodcastHerhaal.naAfloop(rij("a")))), "steeds: en nog eens");
        check(PodcastHerhaal.naAfloop(rij("b")) == null, "een andere aflevering die afloopt: gewoon verder");

        // Keer: nog 2 keer, daarna uit
        PodcastHerhaal.zet(new PodcastHerhaal.Keuze(PodcastHerhaal.KEER, 2, "a", null));
        check("a".equals(key(PodcastHerhaal.naAfloop(rij("a")))), "keer: eerste herhaling");
        check("a".equals(key(PodcastHerhaal.naAfloop(rij("a")))), "keer: tweede herhaling");
        check(!PodcastHerhaal.bij("a"), "keer: na de laatste herhaling staat hij niet meer aan");
        check(PodcastHerhaal.naAfloop(rij("a")) == null, "keer: daarna gewoon verder");
        check(PodcastHerhaal.UIT.equals(PodcastHerhaal.nu().wijze), "keer: en de keuze is weg");

        // Lus: de nieuwste 3 van de podcast, oudste eerst
        JSONArray items = new JSONArray().put(ep("x").put("date", 300)).put(ep("c").put("date", 100)).put(ep("b").put("date", 200)).put(ep("z").put("date", 50)).put(ep("x").put("date", 300));
        items.put(new JSONObject().put("key", "y").put("url", "javascript:alert(1)").put("date", 999));
        JSONArray lus = PodcastHerhaal.lus(items, new JSONObject(), 3);
        check(lus.length() == 3 && "c".equals(key(lus.optJSONObject(0))) && "b".equals(key(lus.optJSONObject(1))) && "x".equals(key(lus.optJSONObject(2))),
                "lus: c, b, x (de nieuwste drie, oudste eerst, zonder dubbele of ongeldige): " + lus);
        check(PodcastHerhaal.lus(new JSONArray(), null, 3).length() == 0, "lus zonder bekende afleveringen: leeg");
        PodcastHerhaal.zet(new PodcastHerhaal.Keuze(PodcastHerhaal.LUS, 3, "z", lus));
        check(PodcastHerhaal.bij("x") && PodcastHerhaal.bij("b") && PodcastHerhaal.bij("c") && PodcastHerhaal.bij("z") && !PodcastHerhaal.bij("q"), "lus hoort bij zijn afleveringen en waar hij begon");
        check("c".equals(key(PodcastHerhaal.naAfloop(rij("z")))), "lus: begonnen bij een oudere: daarna de eerste van de lus");
        check("c".equals(key(PodcastHerhaal.naAfloop(rij("x")))), "lus: na de laatste weer de eerste");
        check("b".equals(key(PodcastHerhaal.naAfloop(rij("c")))), "lus: na de eerste de tweede");
        JSONObject j = PodcastHerhaal.json();
        check("lus".equals(j.optString("wijze")) && j.optJSONArray("lus").length() == 3 && "x".equals(j.optJSONArray("lus").optString(2)) && "z".equals(j.optString("key")), "json voor de interface: alleen de sleutels");
        PodcastHerhaal.uit();
        check(!PodcastHerhaal.bij("c") && PodcastHerhaal.naAfloop(rij("c")) == null, "uit: niets meer");

        // Avondmodus: hooguit 12 uur, volume alleen omlaag en alleen terug als het nog zo staat
        long t = 1_000_000_000L;
        check(Avondmodus.aan(true, t, t + 60_000) && !Avondmodus.aan(true, t, t + Avondmodus.DUUR_MS) && !Avondmodus.aan(false, t, t + 1), "avondmodus: aan tot 12 uur");
        check(!Avondmodus.aan(true, t, t - 1), "avondmodus: klok teruggezet = uit");
        check(Avondmodus.volumeDoel(10, 15, 7) == 1 && Avondmodus.volumeDoel(1, 15, 7) == -1 && Avondmodus.volumeDoel(0, 15, 7) == -1, "avondmodus: volume alleen omlaag (niet van stil naar zacht)");
        check(Avondmodus.volumeTerugNaar(1, 1, 10) == 10, "uit: terug naar het volume van daarvoor");
        check(Avondmodus.volumeTerugNaar(5, 1, 10) == -1, "uit: zelf veranderd = blijft zo");
        check(Avondmodus.volumeTerugNaar(1, -1, 10) == -1, "uit: niets gezet = niets terug");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
