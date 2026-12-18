package nl.rene.tools;

import org.json.JSONObject;

/** Volume per podcast en het hoogste volume voor de avond (zuiver deel van PodcastVolume). */
public class PodcastVolumeTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        check(PodcastVolume.grensPct(0) == 0 && PodcastVolume.grensPct(3) == 0 && PodcastVolume.grensPct(101) == 0, "geen of ongeldige grens = 0");
        check(PodcastVolume.grensPct(5) == 5 && PodcastVolume.grensPct(47) == 45 && PodcastVolume.grensPct(100) == 100, "grens in stappen van 5");

        JSONObject k = PodcastVolume.in(null, "abc", false, 400, 1);
        k = PodcastVolume.in(k, "abc", true, 120, 2);
        check(PodcastVolume.uit(k, "abc", false) == 400 && PodcastVolume.uit(k, "abc", true) == 120, "overdag en 's avonds apart");
        check(PodcastVolume.uit(k, "xyz", false) == -1 && PodcastVolume.uit(k, "", true) == -1 && PodcastVolume.uit(null, "abc", true) == -1, "onbekend = -1");
        k = PodcastVolume.in(k, "abc", false, 5000, 3);
        check(PodcastVolume.uit(k, "abc", false) == 1000, "nooit boven het hoogste");
        check(PodcastVolume.in(new JSONObject(), "", false, 300, 1).length() == 0, "zonder id niets");

        JSONObject veel = new JSONObject();
        for (int i = 0; i < PodcastVolume.MAX + 5; i++) veel = PodcastVolume.in(veel, "p" + i, false, 100, 1000 + i);
        check(veel.length() == PodcastVolume.MAX && veel.has("p" + (PodcastVolume.MAX + 4)) && !veel.has("p0"), "hooguit MAX: de langst niet gehoorde eraf");

        check(PodcastVolume.doel(-1, 30) == -1, "niets bewaard: niets zetten");
        check(PodcastVolume.doel(500, 0) == 500 && PodcastVolume.doel(500, 30) == 300 && PodcastVolume.doel(200, 30) == 200, "binnen de grens van de avond");

        check(PodcastVolume.doel(500, 0, 70, true) == -1 && PodcastVolume.doel(50, 0, 70, true) == 50, "na zacht beginnen alleen zachter");
        check(PodcastVolume.doel(500, 0, 70, false) == 500 && PodcastVolume.doel(500, 0, -1, true) == -1, "anders gewoon; onbekend volume na zacht: niets");
        check(PodcastVolume.sleutel("abc", true).equals("abc|a") && !PodcastVolume.sleutel("abc", true).equals(PodcastVolume.sleutel("abc", false)), "overdag en 's avonds tellen apart");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
