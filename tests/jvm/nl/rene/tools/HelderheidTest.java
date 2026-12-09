package nl.rene.tools;

import static nl.rene.tools.Helderheid.*;

/** Scherm 's avonds zacht: wanneer het avond is, wat er gebeurt en de stand van de schuif (zonder Android). */
public class HelderheidTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    /** Doet wat pas doet bij Systeem, per keer kijken (donker of niet): Z = zacht gezet, T = terug, . = niets. */
    static String systeemDag(boolean[] donker) { return systeemDagVanaf(false, donker); }
    static String systeemDagVanaf(boolean zag, boolean[] donker) {
        StringBuilder r = new StringBuilder(); boolean toegepast = false;
        for (boolean d : donker) {
            zag = zagDagNa(zag, d);
            int wat = stap(true, themaAvond("system", d, zag, toegepast) == 1, toegepast);
            if (wat == ZET) { toegepast = true; zag = false; r.append('Z'); }
            else if (wat == TERUG) { toegepast = false; r.append('T'); }
            else r.append('.');
        }
        return r.toString();
    }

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

        // Opnieuw zacht na een pauze: het scherm een half uur uit tijdens de avond (wens van Rene, 09-12-2026)
        long m = 60_000L, t0 = 1_000_000_000L;
        long[] r = nacht(false, 0, t0 - 10 * m, t0, 0);
        check(r[0] == 0 && r[1] == t0, "scherm net uit gezien: onthouden, nog niets");
        r = nacht(false, t0, t0 + 10 * m, t0 + 20 * m, 0);
        check(r[0] == 0 && r[1] == t0, "twintig minuten uit: nog niets");
        r = nacht(false, t0, t0 + 20 * m, t0 + 30 * m, 0);
        check(r[0] == 1 && r[1] == AL_GEDAAN, "een half uur uit (elke keer kijken uit): opnieuw zacht, terwijl het scherm uit is");
        r = nacht(false, t0, t0 + 2 * m, t0 + 30 * m, 0);
        check(r[0] == 0 && r[1] == t0 + 30 * m, "keer kijken gemist (kan tussendoor aan geweest zijn): opnieuw tellen");
        r = nacht(false, AL_GEDAAN, t0 + 80 * m, t0 + 90 * m, 0);
        check(r[0] == 0 && r[1] == AL_GEDAAN, "in dezelfde pauze maar één keer");
        r = nacht(true, AL_GEDAAN, t0 + 90 * m, t0 + 95 * m, 60 * m);
        check(r[0] == 0 && r[1] == 0, "scherm weer aan na een pauze die al zacht gezet is: niets, en opnieuw beginnen");
        r = nacht(true, 0, t0 - 10 * m, t0, 0);
        check(r[0] == 0 && r[1] == 0, "scherm aan, wekker op tijd (Rene gebruikt de telefoon): niets");
        r = nacht(true, t0, t0 + 20 * m, t0 + 35 * m, 0);
        check(r[0] == 0, "lang uit gezien, maar nu al even aan (wekker op tijd): niet midden in gebruik");
        r = nacht(true, 0, t0 - 50 * m, t0, 45 * m);
        check(r[0] == 1 && r[1] == 0, "telefoon sliep (45 minuten geslapen, nu scherm aan): opnieuw zacht");
        r = nacht(true, 0, t0 - 25 * m, t0, 15 * m);
        check(r[0] == 0, "een kwartier geslapen: te kort voor een pauze");
        r = nacht(false, t0, t0 + 17 * m, t0 + 42 * m, 15 * m);
        check(r[0] == 1 && r[1] == AL_GEDAAN, "keer kijken gemist doordat de telefoon sliep (geslapen): doortellen, opnieuw zacht");
        r = nacht(false, 0, t0 - 10 * m, t0, 25 * m);
        check(r[0] == 0 && r[1] == t0 - 25 * m, "telefoon sliep, scherm nog uit: uit sinds de geplande tijd");
        r = nacht(true, t0, t0 + 10 * m, t0 + 35 * m, 12 * m);
        check(r[0] == 1, "net wakker (geslapen) en ervoor al lang uit gezien: opnieuw zacht");
        r = nacht(true, AL_GEDAAN, t0, t0 + 60 * m, 50 * m);
        check(r[0] == 0 && r[1] == 0, "al zacht gezet in deze pauze: bij scherm aan niet nog eens");
        r = nacht(true, 0, t0 - 10 * m, t0, 0);
        check(r[0] == 0, "wekker veel te laat zonder te slapen (batterijbesparing, andere klok): telt niet");
        check(geslapenSinds(5000, 9000) == 4000 && geslapenSinds(9000, 5000) == 0 && geslapenSinds(-1, 5000) == 0, "geslapen: na een herstart of zonder meting 0");
        r = nacht(false, t0 + 60 * m, t0 - 10 * m, t0, 0);
        check(r[0] == 0 && r[1] == t0, "klok ging terug: opnieuw tellen");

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
        check(themaAvond("dark", true, true, false) == -1 && themaAvond("light", false, true, false) == -1, "vast Donker of Licht: nooit (dan vaste tijden kiezen)");
        check(themaAvond("time", true, false, false) == 1 && themaAvond("sun", false, true, false) == 0, "op tijd of zon: het rooster beslist");
        check(themaAvond("system", true, false, false) == 0, "Systeem: donker zonder eerst licht gezien = geen avond (telefoon altijd donker)");
        check(themaAvond("system", true, true, false) == 1 && themaAvond("", true, true, false) == 1, "Systeem: van licht naar donker = avond");
        check(!zagDagNa(false, true) && zagDagNa(false, false) && zagDagNa(true, true), "licht gezien alleen als het echt licht is");
        // Een hele dag bij Systeem, zoals pas het elke half uur doet: één keer zacht, de hele avond, 's ochtends terug
        String log = systeemDag(new boolean[]{false, false, true, true, true, true, false, false, true, true});
        check("..Z...T.Z.".equals(log), "Systeem: zacht, blijft zacht tot licht, dan terug, volgende avond weer: " + log);
        check("..........".equals(systeemDagVanaf(false, new boolean[]{true, true, true, true, true, true, true, true, true, true})), "Systeem, telefoon altijd donker: nooit zacht");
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
