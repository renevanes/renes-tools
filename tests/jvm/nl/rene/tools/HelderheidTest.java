package nl.rene.tools;

import static nl.rene.tools.Helderheid.*;

/** Scherm 's avonds zacht: wanneer het avond is, wat er gebeurt en de stand van de schuif (zonder Android). */
public class HelderheidTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        // Als Tools donker is
        check(avond(WANNEER_THEMA, true, 1200, 420, 600), "thema: donker = avond, ook overdag (het thema beslist)");
        check(!avond(WANNEER_THEMA, false, 1200, 420, 1300), "thema: licht = geen avond, ook om 21:40");
        check(avond("onbekend", true, 1200, 420, 600), "onbekende keuze telt als thema");
        // Vaste tijden, over middernacht heen
        check(avond(WANNEER_TIJDEN, false, 1200, 420, 1200), "20:00 precies: avond");
        check(avond(WANNEER_TIJDEN, false, 1200, 420, 1439) && avond(WANNEER_TIJDEN, false, 1200, 420, 0) && avond(WANNEER_TIJDEN, false, 1200, 420, 419), "nacht tot 06:59: avond");
        check(!avond(WANNEER_TIJDEN, true, 1200, 420, 420) && !avond(WANNEER_TIJDEN, true, 1200, 420, 1199), "07:00 tot 19:59: dag (het thema telt dan niet)");
        check(avond(WANNEER_TIJDEN, false, 60, 300, 120) && !avond(WANNEER_TIJDEN, false, 60, 300, 400), "zonder middernacht: 01:00–05:00");
        check(!avond(WANNEER_TIJDEN, false, 600, 600, 600), "van = tot: nooit");

        // Eén keer per avond; daarna is de helderheid van Rene
        check(stap(true, true, false) == ZET, "begin van de avond: zacht zetten");
        check(stap(true, true, true) == NIETS, "al gedaan deze avond: niets (ook als Rene hem hoger zette)");
        check(stap(true, false, true) == TERUG, "weer dag: terug");
        check(stap(true, false, false) == NIETS, "dag zonder iets gezet: niets");
        check(stap(false, true, true) == TERUG, "uitgezet terwijl het zacht stond: terug");
        check(stap(false, true, false) == NIETS, "uit: niets");

        // Procent naar de stand van Android
        check(waarde(5) == 13, "5% = 13 van 255: " + waarde(5));
        check(waarde(0) == waarde(1) && waarde(1) >= 1, "nooit helemaal zwart: " + waarde(1));
        check(waarde(100) == waarde(MAX_PCT) && waarde(MAX_PCT) == 153, "hooguit " + MAX_PCT + "%: " + waarde(100));

        // Andere schaal (sommige merken): zelfde verhouding
        check(waarde(5, 2047) == 102 && waarde(5, 0) == 13, "5% bij 2047: " + waarde(5, 2047));

        // Thema van Tools: tijdelijk andersom telt niet, vast Licht of Donker wordt nooit vanzelf avond
        check(themaAvond("dark", true, true) == -1 && themaAvond("light", false, true) == -1, "vast Donker of Licht: nooit (dan vaste tijden kiezen)");
        check(themaAvond("time", true, false) == 1 && themaAvond("sun", false, true) == 0, "op tijd of zon: het rooster beslist");
        check(themaAvond("system", true, false) == 0, "Systeem: donker zonder eerst licht gezien = geen avond (telefoon altijd donker)");
        check(themaAvond("system", true, true) == 1 && themaAvond("", true, true) == 1, "Systeem: van licht naar donker = avond");
        // (zonderTmp gebruikt verder org.json, dat hier alleen als stub bestaat)
        check(zonderTmp("").isEmpty() && "x".equals(zonderTmp("x")), "leeg of onleesbaar blijft");

        // 's Ochtends: de automatische helderheid die Tools uitzette komt terug; een eigen stand blijft
        check(ochtend(true, 13, 13, 1) == (TERUG_STAND | TERUG_AUTO), "niets veranderd, was automatisch: alles terug");
        check(ochtend(true, 13, 13, 0) == TERUG_STAND, "niets veranderd, stond met de hand: de oude stand terug");
        check(ochtend(true, 80, 13, 1) == TERUG_AUTO, "zelf hoger gezet, was automatisch: alleen automatisch weer aan");
        check(ochtend(true, 80, 13, 0) == 0, "zelf hoger gezet, stond met de hand: blijft van Rene");
        check(ochtend(false, 80, 13, 1) == 0, "zelf automatisch weer aangezet: niets");

        // Tijden lezen
        check(minuut("20:00", -1) == 1200 && minuut(" 7:05 ", -1) == 425, "tijden lezen");
        check(minuut("24:00", -1) == -1 && minuut("x", 9) == 9 && minuut("12:60", -1) == -1, "ongeldig: de standaard");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
