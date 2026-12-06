package nl.rene.tools;

import org.json.JSONObject;

import java.util.Arrays;

/** Podcasts: welke aflevering er vanzelf komt na een afgelopen aflevering (binnen de podcast, een andere podcast, grenzen). */
public class PodcastVolgendeTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // Binnen de podcast, lijst nieuwste eerst (index 0 is de nieuwste); at = wat net speelde
        final boolean[] done = new boolean[10];
        PodcastVolgende.Mag m = i -> !done[i];
        String NW = PodcastVolgende.NIEUWER;
        check(PodcastVolgende.binnenIndex(10, 5, NW, true, m) == 4, "de volgende nieuwere (at - 1)");
        done[4] = true; done[3] = true;
        check(PodcastVolgende.binnenIndex(10, 5, NW, true, m) == 2, "beluisterde nieuwere overslaan");
        done[2] = true; done[1] = true; done[0] = true;
        check(PodcastVolgende.binnenIndex(10, 5, NW, true, m) == 6, "alle nieuwere beluisterd: de oudere (zonder andere podcast)");
        check(PodcastVolgende.binnenIndex(10, 5, NW, false, m) == -1, "daarna een andere podcast: niet terug in de achterstand");
        check(PodcastVolgende.binnenIndex(10, 0, NW, true, i -> true) == 1, "de nieuwste: dan de oudere");
        check(PodcastVolgende.binnenIndex(10, -1, NW, true, i -> true) == -1 && PodcastVolgende.binnenIndex(0, 0, NW, true, i -> true) == -1, "onbekende aflevering: geen");
        check(PodcastVolgende.binnenIndex(10, 5, NW, true, i -> i == 5 || i == 7) == 7, "de huidige wordt nooit gekozen");

        Arrays.fill(done, false);
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.OUDER, false, m) == 6, "de vorige, oudere (at + 1)");
        done[6] = done[7] = done[8] = done[9] = true;
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.OUDER, false, m) == -1, "geen oudere meer: niets (met een andere podcast daarna)");
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.OUDER, true, m) == 4, "geen oudere meer: dan de nieuwere");

        Arrays.fill(done, false);
        done[0] = true;
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.NIEUWSTE, false, m) == 1, "meteen de nieuwste die je nog niet hoorde");
        check(PodcastVolgende.binnenIndex(10, 1, PodcastVolgende.NIEUWSTE, false, m) == 2, "de nieuwste, maar niet wat net speelde");
        check(PodcastVolgende.binnenIndex(10, -1, PodcastVolgende.NIEUWSTE, false, m) == 1, "nieuwste: ook als de huidige niet in de lijst staat");
        done[9] = done[8] = true;
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.OUDSTE, false, m) == 7, "vanaf de oudste die je nog niet hoorde (series)");
        check(PodcastVolgende.binnenIndex(10, 7, PodcastVolgende.OUDSTE, false, m) == 6, "vanaf de oudste: wat net speelde telt niet");
        check(PodcastVolgende.binnenIndex(10, 5, PodcastVolgende.NIET, true, i -> true) == -1, "niet binnen dezelfde podcast");

        // Beginnen in een andere podcast
        Arrays.fill(done, false); done[0] = true; done[9] = true;
        check(PodcastVolgende.beginIndex(10, NW, m) == 1 && PodcastVolgende.beginIndex(10, PodcastVolgende.NIEUWSTE, m) == 1, "andere podcast: de nieuwste die je nog niet hoorde");
        check(PodcastVolgende.beginIndex(10, PodcastVolgende.OUDSTE, m) == 8, "andere podcast met 'vanaf de oudste': de oudste die je nog niet hoorde");
        check(PodcastVolgende.beginIndex(10, NW, i -> false) == -1, "alles beluisterd: geen");

        // De rij van podcasts: na de huidige, rondom, zonder de huidige
        check(PodcastVolgende.rij(4, 1).equals(Arrays.asList(2, 3, 0)), "de podcasts na de huidige, dan van voren af aan");
        check(PodcastVolgende.rij(3, -1).equals(Arrays.asList(0, 1, 2)), "huidige volg je niet: vanaf de eerste");
        check(PodcastVolgende.rij(1, 0).isEmpty() && PodcastVolgende.rij(0, -1).isEmpty(), "alleen deze podcast: geen andere");

        // Willekeurig maar vast per aflevering (kijken en afspelen kiezen hetzelfde)
        int w = PodcastVolgende.willekeurig(30, "e123");
        check(w >= 0 && w < 30 && w == PodcastVolgende.willekeurig(30, "e123"), "willekeurig: binnen de lijst en steeds dezelfde voor dezelfde aflevering");
        check(PodcastVolgende.willekeurig(0, "x") == -1, "willekeurig zonder keuze: geen");

        // Te oud
        long nu = 100L * PodcastVolgende.DAG;
        check(PodcastVolgende.teOud(nu - 15 * PodcastVolgende.DAG, nu, 14) && !PodcastVolgende.teOud(nu - 13 * PodcastVolgende.DAG, nu, 14), "ouder dan 2 weken");
        check(!PodcastVolgende.teOud(1, nu, 0) && !PodcastVolgende.teOud(0, nu, 7), "geen grens, of geen datum: niet te oud");

        // Instellingen: opschonen, standaard, per podcast
        JSONObject leeg = PodcastOverslaan.schoon(new JSONObject());
        check("nieuwer".equals(leeg.optString("naBinnen")) && "nieuwste".equals(leeg.optString("naAndere")), "standaard: de volgende nieuwere, daarna de nieuwste van alles");
        check(leeg.optInt("naOudDagen") == 0 && !leeg.optBoolean("naOffline"), "standaard geen grenzen");
        JSONObject gek = PodcastOverslaan.schoon(new JSONObject("{\"naBinnen\":\"x\",\"naAndere\":\"<b>\",\"naOudDagen\":13,\"naOffline\":true,"
                + "\"per\":{\"a1\":{\"binnen\":\"oudste\",\"vanzelf\":false},\"b2\":{\"binnen\":\"zomaar\",\"vanzelf\":true},\"c3\":{\"vanzelf\":\"nee\"}}}"));
        check("nieuwer".equals(gek.optString("naBinnen")) && "nieuwste".equals(gek.optString("naAndere")) && gek.optInt("naOudDagen") == 0, "ongeldige waarden worden de standaard");
        check(gek.optBoolean("naOffline"), "zonder internet alleen gedownloade: aan blijft aan");
        JSONObject per = gek.getJSONObject("per");
        check("oudste".equals(per.getJSONObject("a1").optString("binnen")) && !per.getJSONObject("a1").optBoolean("vanzelf", true), "per podcast: eigen volgorde en niet vanzelf");
        check(!per.has("b2") && !per.has("c3"), "per podcast: ongeldige volgorde, of vanzelf aan (de standaard), wordt niet bewaard");

        JSONObject inst = PodcastOverslaan.schoon(new JSONObject("{\"naBinnen\":\"niet\",\"naAndere\":\"rij\",\"per\":{\"a1\":{\"binnen\":\"oudste\",\"vanzelf\":false}}}"));
        check("oudste".equals(PodcastVolgende.binnenVoor(inst, "a1", false)) && "niet".equals(PodcastVolgende.binnenVoor(inst, "b2", false)), "binnen: per podcast, anders die voor alle podcasts");
        check("nieuwer".equals(PodcastVolgende.binnenVoor(inst, "b2", true)), "slaaptimer laat hem doorgaan bij Stoppen: toch de volgende van dezelfde podcast");
        check(!PodcastVolgende.vanzelf(inst, "a1") && PodcastVolgende.vanzelf(inst, "b2"), "per podcast uit te zetten: niet vanzelf na een andere podcast");
        check("rij".equals(PodcastVolgende.andereVoor(PodcastNa.NIEUW, inst)), "naar een andere podcast zoals ingesteld");
        check("stop".equals(PodcastVolgende.andereVoor(PodcastNa.PODCAST, inst)), "bij 'de volgende van dezelfde podcast' niet naar een andere podcast");
        check("nieuwste".equals(PodcastVolgende.andereVoor(PodcastNa.NIEUW, PodcastOverslaan.schoon(new JSONObject("{\"naAndere\":\"stop\"}")))), "'nieuw' met stop bewaard: de nieuwste van alles");

        if (fails > 0) { System.out.println(fails + " fout(en)"); System.exit(1); }
        System.out.println("alles goed");
    }
}
