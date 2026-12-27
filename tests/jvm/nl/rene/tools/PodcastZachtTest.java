package nl.rene.tools;

public class PodcastZachtTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        int van = 20 * 60, tot = 7 * 60;
        check(PodcastZacht.nu("avond", van, tot, 22 * 60) && PodcastZacht.nu("avond", van, tot, 2 * 60) && PodcastZacht.nu("avond", van, tot, van), "avond en nacht: zacht");
        check(!PodcastZacht.nu("avond", van, tot, 12 * 60) && !PodcastZacht.nu("avond", van, tot, tot) && !PodcastZacht.nu("avond", van, tot, van - 1), "overdag: niet");
        check(PodcastZacht.nu("avond", 9 * 60, 17 * 60, 12 * 60) && !PodcastZacht.nu("avond", 9 * 60, 17 * 60, 18 * 60), "een venster binnen de dag");
        check(PodcastZacht.nu("altijd", van, tot, 12 * 60) && !PodcastZacht.nu("uit", van, tot, 22 * 60) && PodcastZacht.nu("iets", van, tot, 22 * 60), "altijd, uit, en onbekend = avond");
        long nu = 1_800_000_000_000L;
        check(PodcastZacht.nieuweBeurt(nu, 0) && PodcastZacht.nieuweBeurt(nu, nu - PodcastZacht.PAUZE_MS) && PodcastZacht.nieuweBeurt(nu, nu + 5000), "nog niets gespeeld, lang geleden of klok teruggezet: nieuwe beurt");
        check(!PodcastZacht.nieuweBeurt(nu, nu - 60_000) && !PodcastZacht.nieuweBeurt(nu, nu), "net nog gespeeld (ook: vanzelf de volgende): geen nieuwe beurt");
        check(PodcastZacht.niveau(15, 7) == 1 && PodcastZacht.niveau(45, 7) == 3 && PodcastZacht.niveau(15, 1) == 1 && PodcastZacht.niveau(0, 7) == 0, "zacht niveau: minstens één stap");
        check(PodcastZacht.doel(30, 45, 7) == 3 && PodcastZacht.doel(0, 45, 7) == 3, "harder of stil: naar zacht");
        check(PodcastZacht.doel(3, 45, 7) == -1 && PodcastZacht.doel(2, 45, 7) == -1 && PodcastZacht.doel(5, 0, 7) == -1, "al zacht(er): blijft zo");
        check(PodcastZacht.pct(0) == PodcastZacht.PCT && PodcastZacht.pct(99) == PodcastZacht.PCT && PodcastZacht.pct(20) == 20 && PodcastZacht.minuut(-1, 5) == 5 && PodcastZacht.minuut(1440, 5) == 5, "ongeldige waarden: de standaard");
        // Opnieuw zacht na een herstart (wens van Rene, 12-12-2026)
        check(PodcastZacht.magOpnieuw("beurt", true, true, 3, 20), "elke beurt: ook als je het zelf harder zette");
        check(!PodcastZacht.magOpnieuw("avond", true, true, 3, 3) && PodcastZacht.magOpnieuw("avond", false, true, 3, 20), "één keer per avond: alleen een nieuwe avond");
        check(!PodcastZacht.magOpnieuw("eigen", true, true, 3, 20), "eigen: zelf harder gezet op dezelfde avond blijft staan");
        check(PodcastZacht.magOpnieuw("eigen", true, true, 3, 3) && PodcastZacht.magOpnieuw("eigen", true, true, 3, 2), "eigen: niet aangeraakt of zachter: gewoon zacht");
        check(PodcastZacht.magOpnieuw("eigen", true, false, 3, 20) && PodcastZacht.magOpnieuw("eigen", false, true, 3, 20) && PodcastZacht.magOpnieuw("eigen", true, true, -1, 20), "eigen: andere uitgang, nieuwe avond of onbekend: zacht");
        check(PodcastZacht.opnieuw("iets").equals("beurt") && PodcastZacht.opnieuw(null).equals("beurt"), "onbekende keuze = elke beurt (standaard)");
        check(PodcastZacht.pauze(60) == 60 && PodcastZacht.pauze(0) == 0 && PodcastZacht.pauze(7) == PodcastZacht.PAUZE && PodcastZacht.pauze(-1) == PodcastZacht.PAUZE, "pauze: alleen de vaste keuzes, 0 = direct");
        check(PodcastZacht.nieuweBeurt(nu, nu - 1000, 0), "pauze 0: elke keer een nieuwe beurt");
        check(!PodcastZacht.nieuweBeurt(nu, nu - 45 * 60_000L, 60 * 60_000L) && PodcastZacht.nieuweBeurt(nu, nu - 45 * 60_000L, 15 * 60_000L), "pauze: eigen lengte");
        long dag = 1_800_000_000_000L;
        check(PodcastZacht.avondMoment("avond", van, tot, dag, 3 * 60) == dag - (3 * 60 + 1) * 60_000L, "de nacht hoort bij de avond ervoor");
        check(PodcastZacht.avondMoment("avond", van, tot, dag, 22 * 60) == dag && PodcastZacht.avondMoment("avond", 9 * 60, 17 * 60, dag, 3 * 60) == dag && PodcastZacht.avondMoment("altijd", van, tot, dag, 3 * 60) == dag, "de avond zelf, een venster binnen de dag en altijd: deze dag");
        check(PodcastZacht.omrekenen(11, 150, 15) == 1 && PodcastZacht.omrekenen(3, 15, 150) == 30 && PodcastZacht.omrekenen(4, 15, 15) == 4, "volume omrekenen tussen fijn en de stappen van Android");
        check(PodcastZacht.omrekenen(-1, 15, 15) == -1 && PodcastZacht.omrekenen(4, 0, 15) == -1, "onbekend volume of schaal: -1");
        check(!PodcastZacht.magOpnieuw("eigen", true, true, PodcastZacht.omrekenen(11, 150, 15), 5), "eigen: zelf harder op een andere schaal blijft staan");
        // Klaargezet (wens van Rene, 15-12-2026): al zacht bij het klaarzetten, dan bij Afspelen niet nog eens
        long t = 1_000_000_000L;
        check(PodcastZacht.alVooraf(t, t + 60_000) && PodcastZacht.alVooraf(t, t + PodcastZacht.VOORAF_MS - 1), "kort na klaarzetten: al gedaan");
        check(!PodcastZacht.alVooraf(t, t + PodcastZacht.VOORAF_MS) && !PodcastZacht.alVooraf(0, t) && !PodcastZacht.alVooraf(t + 5, t), "te lang geleden, nooit of klok terug: gewoon zacht beginnen");
        // Na het klaarzetten buiten Tools om harder geworden (een andere app, 27-12-2026): bij Afspelen toch weer zacht
        check(PodcastZacht.harder(160, 160, 11, 160) && PodcastZacht.harder(640, 640, 11, 160) && PodcastZacht.harder(160, 160, 45, 640), "intussen harder: opnieuw zacht, ook op een andere schaal");
        check(!PodcastZacht.harder(11, 160, 11, 160) && !PodcastZacht.harder(5, 160, 11, 160) && !PodcastZacht.harder(12, 160, 45, 640) && !PodcastZacht.harder(44, 640, 11, 160), "gelijk, zachter of alleen afronding: blijft zo");
        check(!PodcastZacht.harder(160, 160, -1, 160) && !PodcastZacht.harder(160, 0, 5, 160) && !PodcastZacht.harder(160, 160, 5, 0), "onbekend: blijft zo");
        check(PodcastZacht.magNu(true, "beurt", true, true, 11, 160) && PodcastZacht.magNu(true, "eigen", true, true, 11, 160) && PodcastZacht.magNu(true, "avond", true, true, 11, 160), "intussen harder: bij elke keuze weer zacht");
        check(PodcastZacht.magNu(false, "beurt", true, true, 11, 160) && !PodcastZacht.magNu(false, "eigen", true, true, 11, 160) && !PodcastZacht.magNu(false, "avond", true, true, 11, 160), "niet klaargezet: de keuze van Rene beslist");
        check(PodcastZacht.noteerAvond(false, "avond", true) && PodcastZacht.noteerAvond(false, "eigen", true) && PodcastZacht.noteerAvond(true, "beurt", true), "afspelen telt als de keer van deze avond");
        check(!PodcastZacht.noteerAvond(true, "avond", true) && !PodcastZacht.noteerAvond(true, "eigen", true) && !PodcastZacht.noteerAvond(false, "avond", false), "alleen openen of klaarzetten, of na de avond: telt niet");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
