package nl.rene.tools;

import org.json.JSONObject;

/**
 * Welke aflevering er vanzelf komt als er een afgelopen is en Hierna leeg is (wens van Rene, 06-12-2026). De keuze zelf
 * staat in één keuzelijst (PodcastNa: stop, hierna, podcast, nieuw); daarnaast in podcasts/overslaan.json
 * (PodcastOverslaan.schoon): naBinnen ("niet" = bij "nieuw" niet eerst in dezelfde podcast, meteen de nieuwste van een
 * andere), naOudDagen (niet vanzelf als hij ouder is) en per podcast een eigen volgorde (binnen). Zuiver (PodcastVolgendeTest).
 */
final class PodcastVolgende {
    private PodcastVolgende() { }

    /** In dezelfde podcast: de volgende nieuwere, meteen de nieuwste, de vorige oudere, vanaf de oudste (series), of niet. */
    static final String NIEUWER = "nieuwer", NIEUWSTE = "nieuwste", OUDER = "ouder", OUDSTE = "oudste", NIET = "niet";
    static final String[] BINNEN = {NIEUWER, NIEUWSTE, OUDER, OUDSTE, NIET};
    /** Niet vanzelf kiezen als hij ouder is dan zoveel dagen; 0 = geen grens. */
    static final int[] OUD_DAGEN = {0, 7, 14, 30, 90, 365};
    /** Zoveel afleveringen kijkt hij hooguit na per keuze. */
    static final int MAX_STAPPEN = 500;
    static final long DAG = 24L * 3600 * 1000;

    static boolean binnenOk(String s) { for (String x : BINNEN) if (x.equals(s)) return true; return false; }
    static String binnen(String s, String std) { return binnenOk(s) ? s : std; }
    /** Voor alle podcasts alleen de volgende nieuwere of niet; de andere volgordes kies je per podcast. */
    static String binnenAlle(String s) { return NIET.equals(s) ? NIET : NIEUWER; }
    static int oudDagen(int v) { for (int d : OUD_DAGEN) if (d == v) return v; return 0; }
    /** De leeftijdsgrens geldt alleen voor wat vanzelf komt, niet voor ⏭. */
    static int oudDagen(JSONObject inst, boolean vanzelf) { return vanzelf && inst != null ? oudDagen(inst.optInt("naOudDagen", 0)) : 0; }

    /**
     * In deze podcast: de eigen volgorde van de podcast, anders die voor alle podcasts. "Niet" geldt alleen bij "nieuw"
     * (meteen naar een andere podcast); zelf = de slaaptimer laat hem doorgaan terwijl Stoppen of alleen Hierna ingesteld
     * is, of Rene drukt op ⏭: dan in elk geval een van dezelfde podcast.
     */
    static String binnenVoor(JSONObject inst, String podId, String mode, boolean zelf) {
        String b = PodcastNa.NIEUW.equals(mode) ? binnenAlle(inst == null ? "" : inst.optString("naBinnen", "")) : NIEUWER;
        JSONObject p = per(inst, podId);
        if (p != null) b = binnen(p.optString("binnen", ""), b);
        return zelf && NIET.equals(b) ? NIEUWER : b;
    }

    private static JSONObject per(JSONObject inst, String podId) {
        JSONObject per = inst == null ? null : inst.optJSONObject("per");
        return per == null || podId == null || podId.isEmpty() ? null : per.optJSONObject(podId);
    }

    /** Of een aflevering mag (niet beluisterd, een bruikbaar adres, niet te oud). */
    interface Mag { boolean mag(int i); }

    /**
     * Binnen een lijst die nieuwste eerst staat; at = de aflevering die net speelde (-1 = staat er niet in). terugval =
     * is de eigen richting op, dan ook de andere kant op (alleen als hij daarna niet naar een andere podcast gaat: anders
     * komen je nieuwe afleveringen pas na de hele achterstand; "nieuwste" dan alleen een nieuwere). Geeft de index of -1.
     */
    static int binnenIndex(int count, int at, String binnen, boolean terugval, Mag mag) {
        if (count <= 0) return -1;
        if (NIEUWSTE.equals(binnen)) { int i = vanaf(count, 0, 1, at, mag); return terugval || at < 0 || i < at ? i : -1; }
        if (OUDSTE.equals(binnen)) return vanaf(count, count - 1, -1, at, mag);
        if (at < 0 || at >= count || NIET.equals(binnen)) return -1;
        int eerst = OUDER.equals(binnen) ? 1 : -1;
        int i = vanaf(count, at + eerst, eerst, at, mag);
        return i >= 0 || !terugval ? i : vanaf(count, at - eerst, -eerst, at, mag);
    }

    private static int vanaf(int count, int start, int dir, int behalve, Mag mag) {
        for (int i = start, n = 0; i >= 0 && i < count && n < MAX_STAPPEN; i += dir, n++) if (i != behalve && mag.mag(i)) return i;
        return -1;
    }

    /** Te oud om vanzelf te kiezen (datum in ms; zonder datum telt hij niet als te oud). */
    static boolean teOud(long datum, long nu, int dagen) { return dagen > 0 && datum > 0 && datum < nu - dagen * DAG; }
}
