package nl.rene.tools;

import static nl.rene.tools.DoorBellen.*;

public class DoorBellenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        // Stand van het geluid van Android
        check(stand(0) == NORMAAL && stand(-1) == NORMAAL && stand(99) == NORMAAL, "normaal en onbekend: normaal");
        check(stand(1) == OVERGAAN, "MODE_RINGTONE: overgaan");
        check(stand(2) == GESPREK && stand(3) == GESPREK, "gewoon gesprek en via een app (WhatsApp): gesprek");
        check(stand(4) == GESPREK && stand(5) == GESPREK && stand(6) == GESPREK, "screening en doorverbinden: gesprek");

        // Overgaan: eenmaal opnieuw starten (anders zet Android 12+ de speler op stil), doorspelen, bij opnemen pauzeren
        Volg v = new Volg(false, OVERGAAN, 0);
        check(v.stap(OVERGAAN, 400) == HERSTART, "het gaat over: de speler eenmaal opnieuw starten");
        check(v.stap(OVERGAAN, 800) == DOOR && v.stap(OVERGAAN, 1200) == DOOR, "daarna gewoon doorspelen (niet nog eens herstarten)");
        check(v.stap(GESPREK, 5000) == PAUZEER, "opgenomen: pauzeren");
        check(v.stap(GESPREK, 6000) == DOOR, "tijdens het gesprek: wachten");
        check(v.stap(NORMAAL, 60_000) == DOOR && v.stap(NORMAAL, 60_500) == DOOR, "net opgehangen: nog even rustig afwachten");
        check(v.stap(NORMAAL, 61_000) == KLAAR, "even kwijt geweest: na het gesprek geeft Android het geluid terug (niet zelf)");

        // Kort geflikker tijdens het gesprek: niet al verder
        Volg f = new Volg(false, OVERGAAN, 0);
        f.stap(OVERGAAN, 400); f.stap(GESPREK, 1000);
        check(f.stap(NORMAAL, 2000) == DOOR && f.stap(GESPREK, 2500) == DOOR && f.stap(NORMAAL, 3000) == DOOR, "kort geflikker in het gesprek: blijft gepauzeerd");

        // Overgaan zonder opnemen: doorspelen en klaar zodra het stil is
        Volg n = new Volg(false, OVERGAAN, 0);
        n.stap(OVERGAAN, 400);
        check(n.stap(OVERGAAN, 10_000) == DOOR, "gaat lang over: door");
        check(n.stap(NORMAAL, 20_000) == DOOR && n.stap(NORMAAL, 21_000) == KLAAR, "niet opgenomen: klaar, nooit gepauzeerd");

        // De oproep is pas later te zien (de stand komt na het verlies): dan pas herstarten
        Volg l8 = new Volg(false, NORMAAL, 0);
        check(l8.stap(NORMAAL, 400) == DOOR && l8.stap(OVERGAAN, 800) == HERSTART && l8.stap(OVERGAAN, 1200) == DOOR, "later te zien: dan herstarten");

        // Kwijt zonder teken van een oproep (de assistent, navigatie, een andere app): na even toch gewoon pauzeren
        Volg w = new Volg(false, NORMAAL, 0);
        check(w.stap(NORMAAL, 1000) == DOOR, "kwijt zonder teken: eerst even afwachten");
        check(w.stap(NORMAAL, WACHT_MS) == GEEN_BEL, "geen oproep: gewoon pauzeren");
        Volg p = new Volg(true, NORMAAL, 0);
        check(p.stap(NORMAAL, 1000) == DOOR && p.stap(NORMAAL, WACHT_MS) == GEEN_BEL, "helemaal kwijt zonder oproep: pauzeren zoals altijd");

        // Helemaal kwijt met een oproep: na het gesprek zelf verder (Android geeft het geluid niet terug)
        Volg pb = new Volg(true, NORMAAL, 0);
        check(pb.stap(OVERGAAN, 1000) == HERSTART && pb.stap(OVERGAAN, 5000) == DOOR, "helemaal kwijt maar het belt: herstarten en door");
        check(pb.stap(GESPREK, 6000) == PAUZEER && pb.stap(NORMAAL, 9000) == DOOR && pb.stap(NORMAAL, 10_000) == HERVAT, "na het gesprek zelf verder");

        // Al in gesprek toen het geluid wegging: meteen gepauzeerd, daarna verder
        Volg g0 = new Volg(true, GESPREK, 0);
        check(g0.gepauzeerd && g0.stap(GESPREK, 1000) == DOOR && g0.stap(NORMAAL, 5000) == DOOR && g0.stap(NORMAAL, 6000) == HERVAT, "al in gesprek: gepauzeerd en na afloop verder");

        // Overgaan duurt nooit eindeloos; een gesprek kan lang duren
        Volg l = new Volg(false, OVERGAAN, 0);
        l.stap(OVERGAAN, 400);
        check(l.stap(OVERGAAN, MAX_MS + 1) == KLAAR, "eindeloos overgaan: niet meer volgen");
        Volg g = new Volg(false, OVERGAAN, 0);
        g.stap(OVERGAAN, 400); g.stap(GESPREK, 1000);
        check(g.stap(GESPREK, 2 * 3600_000L) == DOOR, "gesprek van twee uur: blijft wachten");
        check(g.stap(GESPREK, MAX_GESPREK_MS + 1) == KLAAR, "na heel lang: niet meer volgen");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
