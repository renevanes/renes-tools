package nl.rene.tools;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Welke aflevering er vanzelf komt als er een afgelopen is en Hierna leeg is (wens van Rene, 06-12-2026), in twee
 * stappen: eerst binnen dezelfde podcast (binnen, per podcast anders te zetten), dan, als daar niets meer is, een andere
 * podcast (andere). Of de speler naar een andere podcast gaat, volgt uit de oude instelling PodcastNa ("nieuw"); hier
 * alleen welke. Instellingen in podcasts/overslaan.json (PodcastOverslaan.schoon). Zuiver (PodcastVolgendeTest).
 */
final class PodcastVolgende {
    private PodcastVolgende() { }

    /** Binnen dezelfde podcast: de volgende nieuwere, meteen de nieuwste, de vorige oudere, vanaf de oudste (series), of niet. */
    static final String NIEUWER = "nieuwer", NIEUWSTE = "nieuwste", OUDER = "ouder", OUDSTE = "oudste", NIET = "niet";
    static final String[] BINNEN = {NIEUWER, NIEUWSTE, OUDER, OUDSTE, NIET};
    /** Een andere podcast: stoppen, de nieuwste van alles wat je volgt, eerst Verder luisteren, de volgende in Mijn podcasts, willekeurig. */
    static final String STOP = "stop", ALLES = "nieuwste", VERDER = "verder", RIJ = "rij", WILLEKEURIG = "willekeurig";
    static final String[] ANDERE = {STOP, ALLES, VERDER, RIJ, WILLEKEURIG};
    /** Niet vanzelf kiezen als hij ouder is dan zoveel dagen; 0 = geen grens. */
    static final int[] OUD_DAGEN = {0, 7, 14, 30, 90, 365};
    /** Zoveel afleveringen kijkt hij hooguit na per keuze. */
    static final int MAX_STAPPEN = 500;
    /** Willekeurig: uit zoveel van de nieuwste die je nog niet hoorde. */
    static final int WILLEKEURIG_UIT = 30;
    static final long DAG = 24L * 3600 * 1000;

    static boolean binnenOk(String s) { return in(BINNEN, s); }
    static boolean andereOk(String s) { return in(ANDERE, s); }
    private static boolean in(String[] a, String s) { for (String x : a) if (x.equals(s)) return true; return false; }
    static String binnen(String s, String std) { return binnenOk(s) ? s : std; }
    static String andere(String s, String std) { return andereOk(s) ? s : std; }
    static int oudDagen(int v) { for (int d : OUD_DAGEN) if (d == v) return v; return 0; }

    /**
     * Naar welke andere podcast. mode is wat er nu geldt (PodcastNa.effective): alleen bij "nieuw" naar een andere
     * podcast, en dan zoals ingesteld (stop telt daar niet: dan was het "podcast" geweest).
     */
    static String andereVoor(String mode, JSONObject inst) {
        if (!PodcastNa.NIEUW.equals(mode)) return STOP;
        String a = andere(inst == null ? "" : inst.optString("naAndere", ""), ALLES);
        return STOP.equals(a) ? ALLES : a;
    }

    /**
     * Binnen deze podcast: de eigen keuze van de podcast, anders die voor alle podcasts. doorTimer = de slaaptimer laat
     * hem doorgaan terwijl Stoppen of alleen Hierna ingesteld is, of Rene drukt op ⏭: dan in elk geval een van dezelfde podcast.
     */
    static String binnenVoor(JSONObject inst, String podId, boolean doorTimer) {
        String b = binnen(inst == null ? "" : inst.optString("naBinnen", ""), NIEUWER);
        JSONObject p = per(inst, podId);
        if (p != null) b = binnen(p.optString("binnen", ""), b);
        return doorTimer && NIET.equals(b) ? NIEUWER : b;
    }

    /** Mag deze podcast vanzelf komen na een andere podcast? Per podcast uit te zetten. */
    static boolean vanzelf(JSONObject inst, String podId) {
        JSONObject p = per(inst, podId);
        return p == null || p.optBoolean("vanzelf", true);
    }

    private static JSONObject per(JSONObject inst, String podId) {
        JSONObject per = inst == null ? null : inst.optJSONObject("per");
        return per == null || podId == null || podId.isEmpty() ? null : per.optJSONObject(podId);
    }

    /** Of een aflevering mag (niet beluisterd, een bruikbaar adres, binnen de grenzen). */
    interface Mag { boolean mag(int i); }

    /**
     * Binnen een lijst die nieuwste eerst staat; at = de aflevering die net speelde (-1 = staat er niet in). terugval =
     * is de eigen richting op, dan ook de andere kant op (alleen als hij daarna niet naar een andere podcast gaat: anders
     * komen je nieuwe afleveringen pas na de hele achterstand). Geeft de index of -1.
     */
    static int binnenIndex(int count, int at, String binnen, boolean terugval, Mag mag) {
        if (count <= 0) return -1;
        if (NIEUWSTE.equals(binnen)) return vanaf(count, 0, 1, at, mag);
        if (OUDSTE.equals(binnen)) return vanaf(count, count - 1, -1, at, mag);
        if (at < 0 || at >= count || NIET.equals(binnen)) return -1;
        int eerst = OUDER.equals(binnen) ? 1 : -1;
        int i = vanaf(count, at + eerst, eerst, at, mag);
        return i >= 0 || !terugval ? i : vanaf(count, at - eerst, -eerst, at, mag);
    }

    /** Waar hij begint in een andere podcast: bij "vanaf de oudste" de oudste die nog niet beluisterd is, anders de nieuwste. */
    static int beginIndex(int count, String binnen, Mag mag) {
        return OUDSTE.equals(binnen) ? vanaf(count, count - 1, -1, -1, mag) : vanaf(count, 0, 1, -1, mag);
    }

    private static int vanaf(int count, int start, int dir, int behalve, Mag mag) {
        for (int i = start, n = 0; i >= 0 && i < count && n < MAX_STAPPEN; i += dir, n++) if (i != behalve && mag.mag(i)) return i;
        return -1;
    }

    /** Te oud om vanzelf te kiezen (datum in ms; zonder datum telt hij niet als te oud). */
    static boolean teOud(long datum, long nu, int dagen) { return dagen > 0 && datum > 0 && datum < nu - dagen * DAG; }

    /** De podcasts na de huidige in de volgorde waarin je ze volgt, daarna weer van voren af aan, zonder de huidige. */
    static List<Integer> rij(int count, int at) {
        List<Integer> out = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            int i = at < 0 ? n - 1 : (at + n) % count;
            if (i != at) out.add(i);
        }
        return out;
    }

    /** Willekeurig, maar vast per aflevering: wat de speler als volgende toont, speelt hij ook. */
    static int willekeurig(int n, String zaad) { return n <= 0 ? -1 : new java.util.Random(zaad == null ? 0 : zaad.hashCode()).nextInt(n); }
}
