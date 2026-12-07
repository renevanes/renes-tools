package nl.rene.tools;

import org.json.JSONObject;

/** Welke aflevering er vanzelf komt na een afgelopen aflevering (PodcastVolgende), en wat PodcastOverslaan.schoon ervan bewaart. */
public class PodcastVolgendeTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    /** Lijst van 10 (0 = nieuwste); welke beluisterd zijn. */
    static PodcastVolgende.Mag gehoord(int... nrs) {
        return i -> { for (int n : nrs) if (n == i) return false; return true; };
    }

    public static void main(String[] a) throws Exception {
        PodcastVolgende.Mag alles = i -> true;
        // In dezelfde podcast (nieuwste eerst; at = 5)
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwer", true, alles) == 4, "nieuwer: de volgende nieuwere");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwer", true, gehoord(4, 3)) == 2, "nieuwer: beluisterde overgeslagen");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwer", true, gehoord(4, 3, 2, 1, 0)) == 6, "nieuwer: daarna de oudere (terugval)");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwer", false, gehoord(4, 3, 2, 1, 0)) == -1, "nieuwer zonder terugval: niets (dan een andere podcast)");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwste", true, alles) == 0, "nieuwste");
        check(PodcastVolgende.binnenIndex(10, 0, "nieuwste", true, alles) == 1, "nieuwste: niet de huidige");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwste", true, gehoord(0, 1)) == 2, "nieuwste: de nieuwste die je nog niet hoorde");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwste", false, gehoord(0, 1)) == 2, "nieuwste zonder terugval: een nieuwere mag");
        check(PodcastVolgende.binnenIndex(10, 0, "nieuwste", false, alles) == -1, "nieuwste zonder terugval: geen nieuwere = niets (dan een andere podcast)");
        check(PodcastVolgende.binnenIndex(10, 5, "nieuwste", false, gehoord(0, 1, 2, 3, 4)) == -1, "nieuwste zonder terugval: geen oudere");
        check(PodcastVolgende.binnenIndex(10, 5, "ouder", true, alles) == 6, "ouder: de vorige");
        check(PodcastVolgende.binnenIndex(10, 9, "ouder", true, alles) == 8, "ouder: geen oudere meer, dan de nieuwere (terugval)");
        check(PodcastVolgende.binnenIndex(10, 9, "ouder", false, alles) == -1, "ouder zonder terugval: niets");
        check(PodcastVolgende.binnenIndex(10, 5, "oudste", true, alles) == 9, "oudste");
        check(PodcastVolgende.binnenIndex(10, 5, "oudste", true, gehoord(9, 8)) == 7, "oudste: de oudste die je nog niet hoorde");
        check(PodcastVolgende.binnenIndex(10, 5, "niet", true, alles) == -1, "niet: niets in dezelfde podcast");
        check(PodcastVolgende.binnenIndex(10, -1, "nieuwer", true, alles) == -1, "huidige staat niet in de lijst: geen volgende nieuwere");
        check(PodcastVolgende.binnenIndex(10, -1, "nieuwste", true, alles) == 0, "huidige staat niet in de lijst: de nieuwste kan wel");
        check(PodcastVolgende.binnenIndex(0, 0, "nieuwer", true, alles) == -1, "lege lijst");

        // Te oud
        long nu = 1_800_000_000_000L, dag = PodcastVolgende.DAG;
        check(PodcastVolgende.teOud(nu - 31 * dag, nu, 30), "31 dagen oud bij een grens van 30: te oud");
        check(!PodcastVolgende.teOud(nu - 29 * dag, nu, 30), "29 dagen oud: niet te oud");
        check(!PodcastVolgende.teOud(nu - 400 * dag, nu, 0), "geen grens");
        check(!PodcastVolgende.teOud(0, nu, 7), "zonder datum: niet te oud");
        JSONObject grens = new JSONObject().put("naOudDagen", 30);
        check(PodcastVolgende.oudDagen(grens, true) == 30, "leeftijdsgrens voor wat vanzelf komt");
        check(PodcastVolgende.oudDagen(grens, false) == 0, "geen leeftijdsgrens bij ⏭");
        check(PodcastVolgende.oudDagen(new JSONObject().put("naOudDagen", 31), true) == 0, "onbekende grens: geen grens");
        check(PodcastVolgende.binnenVoor(new JSONObject().put("per", new JSONObject().put("p1", new JSONObject().put("binnen", "niet"))), "p1", "podcast", true).equals("nieuwer"), "slaaptimer of ⏭: 'niet' van een podcast wordt de volgende nieuwere");
        check(PodcastVolgende.binnenVoor(new JSONObject().put("per", new JSONObject().put("p1", new JSONObject().put("binnen", "niet"))), "p1", "podcast", false).equals("niet"), "zonder slaaptimer: 'niet' van een podcast blijft");

        // schoon: standaard en grenzen
        JSONObject s = PodcastOverslaan.schoon(new JSONObject());
        check("nieuwer".equals(s.optString("naBinnen")) && s.optInt("naOudDagen", -1) == 0, "standaard: de volgende nieuwere, geen grens");
        check(!s.has("naAndere") && !s.has("naOffline"), "geen keuze welke andere podcast of zonder internet");
        s = PodcastOverslaan.schoon(new JSONObject().put("naBinnen", "niet").put("naOudDagen", 14));
        check("niet".equals(s.optString("naBinnen")) && s.optInt("naOudDagen") == 14, "niet in dezelfde podcast en twee weken bewaard");
        s = PodcastOverslaan.schoon(new JSONObject().put("naBinnen", "oudste").put("naOudDagen", 13));
        check("nieuwer".equals(s.optString("naBinnen")) && s.optInt("naOudDagen") == 0, "voor alle podcasts alleen nieuwer of niet; een vreemde grens wordt geen grens");
        s = PodcastOverslaan.schoon(new JSONObject().put("per", new JSONObject()
            .put("p1", new JSONObject().put("binnen", "oudste").put("vanzelf", false))
            .put("p2", new JSONObject().put("binnen", "raar"))));
        JSONObject per = s.optJSONObject("per");
        check(per.optJSONObject("p1") != null && "oudste".equals(per.optJSONObject("p1").optString("binnen")) && !per.optJSONObject("p1").has("vanzelf"), "per podcast: een eigen volgorde bewaard");
        check(per.optJSONObject("p2") == null, "per podcast: een vreemde keuze niet");

        // binnenVoor: de eigen volgorde van de podcast gaat voor; "niet" alleen bij nieuw
        JSONObject inst = new JSONObject().put("naBinnen", "niet").put("per", new JSONObject().put("p1", new JSONObject().put("binnen", "oudste")).put("p3", new JSONObject().put("binnen", "niet")));
        check("niet".equals(PodcastVolgende.binnenVoor(inst, "p2", "nieuw", false)), "nieuw met niet: niet in dezelfde podcast");
        check("nieuwer".equals(PodcastVolgende.binnenVoor(inst, "p2", "podcast", false)), "podcast: altijd de volgende van dezelfde podcast");
        check("oudste".equals(PodcastVolgende.binnenVoor(inst, "p1", "nieuw", false)), "per podcast: vanaf de oudste");
        check("oudste".equals(PodcastVolgende.binnenVoor(inst, "p1", "podcast", false)), "per podcast ook bij podcast");
        check("niet".equals(PodcastVolgende.binnenVoor(inst, "p3", "podcast", false)), "per podcast niet: ook bij podcast niet verder in die podcast");
        check("nieuwer".equals(PodcastVolgende.binnenVoor(inst, "p3", "podcast", true)), "met de slaaptimer of ⏭: toch de volgende");
        check("nieuwer".equals(PodcastVolgende.binnenVoor(inst, "p2", "nieuw", true)), "nieuw met niet, maar ⏭: de volgende");
        check("nieuwer".equals(PodcastVolgende.binnenVoor(null, "p1", "nieuw", false)), "zonder instellingen: de volgende nieuwere");

        if (fails > 0) { System.out.println(fails + " fout(en)"); System.exit(1); }
        System.out.println("alles goed");
    }
}
