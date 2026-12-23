package nl.rene.tools;

import static nl.rene.tools.DoorBellen.*;

import org.json.JSONObject;

public class DoorBellenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static String bron(String klasse) throws Exception { return new String(java.nio.file.Files.readAllBytes(BronCode.van(klasse).toPath()), "UTF-8"); }
    static Keuze k(String json) { return Keuze.lees(json); }
    static final String OVER = "{\"over\":true}", GESPR = "{\"gesprek\":true}", BEIDE = "{\"over\":true,\"gesprek\":true}";

    public static void main(String[] a) throws Exception {
        // Stand van het geluid van Android
        check(stand(0) == NORMAAL && stand(-1) == NORMAAL && stand(99) == NORMAAL, "normaal en onbekend: normaal");
        check(stand(1) == OVERGAAN, "MODE_RINGTONE: overgaan");
        check(stand(2) == GESPREK && stand(3) == GESPREK, "gewoon gesprek en via een app (WhatsApp): gesprek");
        check(stand(4) == GESPREK && stand(5) == GESPREK && stand(6) == GESPREK, "screening en doorverbinden: gesprek");

        // De keuzes: los aan en uit, standaard alles uit en hetzelfde volume
        Keuze std = k("{}");
        check(!std.over && !std.gesprek && !std.start && !std.meld && !std.apps && std.gelijk, "standaard: alles uit, zelfde volume");
        check(k("kapot").json().toString().equals(std.json().toString()), "onleesbaar: de standaard");
        for (String veld : new String[]{"over", "gesprek", "start", "meld", "apps", "gelijk"}) {
            Keuze aan = std.met(new JSONObject().put(veld, true)), uit = k("{\"over\":true,\"gesprek\":true,\"start\":true,\"meld\":true,\"apps\":true}").met(new JSONObject().put(veld, false));
            int naAan = 0, naUit = 0;
            for (String w : new String[]{"over", "gesprek", "start", "meld", "apps"}) { if (aan.json().getBoolean(w)) naAan++; if (!uit.json().getBoolean(w)) naUit++; }
            check(aan.json().getBoolean(veld) && !uit.json().getBoolean(veld) && naAan == ("gelijk".equals(veld) ? 0 : 1) && naUit == ("gelijk".equals(veld) ? 0 : 1), veld + ": los aan en uit, de rest blijft zoals het was");
        }
        check(k("{\"pctOver\":50}").pctOver == 50 && k("{\"pctOver\":0}").pctOver == 30 && k("{\"pctOver\":999}").pctOver == 30, "volume: alleen de vaste percentages (nooit stil)");
        check(k(k("{\"over\":true,\"gelijk\":false,\"pctGesprek\":20}").json().toString()).json().toString().equals(k("{\"over\":true,\"gelijk\":false,\"pctGesprek\":20}").json().toString()), "bewaren en lezen geeft hetzelfde");

        // Hetzelfde volume: nooit een andere factor; uit: per stand
        check(std.factor(NORMAAL) == 1f && std.factor(OVERGAAN) == 1f && std.factor(GESPREK) == 1f, "zelfde volume: overal gelijk");
        Keuze zacht = k("{\"gelijk\":false,\"pctOver\":50,\"pctGesprek\":20}");
        check(zacht.factor(NORMAAL) == 1f && zacht.factor(OVERGAAN) == 0.5f && zacht.factor(GESPREK) == 0.2f, "eigen volume: alleen tijdens bellen");

        // Alles aan: van overgaan tot ophangen geen enkele onderbreking
        Volg v = new Volg(false, 0);
        int[][] rit = {{OVERGAAN, 0}, {OVERGAAN, 400}, {OVERGAAN, 5000}, {NORMAAL, 5200}, {GESPREK, 5600}, {GESPREK, 60_000}, {NORMAAL, 60_400}};
        boolean door = true;
        for (int[] s : rit) door &= v.stap(s[0], s[1], k(BEIDE)) == DOOR && !v.gepauzeerd;
        check(door, "belt, opnemen, gesprek, ophangen: speelt steeds door (ook in het gaatje tussen overgaan en gesprek)");
        check(v.stap(NORMAAL, 61_500, k(BEIDE)) == KLAAR && !v.gepauzeerd, "daarna klaar, nooit gepauzeerd");

        // Alleen als het belt
        Volg o = new Volg(false, 0);
        check(o.stap(OVERGAAN, 0, k(OVER)) == DOOR && o.stap(GESPREK, 5000, k(OVER)) == PAUZEER && o.stap(GESPREK, 6000, k(OVER)) == DOOR, "alleen als het belt: bij opnemen pauzeren");
        check(o.stap(NORMAAL, 60_000, k(OVER)) == DOOR && o.stap(NORMAAL, 61_000, k(OVER)) == KLAAR, "even kwijt: na het gesprek geeft Android het geluid terug");

        // Alleen tijdens het gesprek
        Volg g = new Volg(false, 0);
        check(g.stap(OVERGAAN, 0, k(GESPR)) == PAUZEER && g.stap(GESPREK, 5000, k(GESPR)) == VERDER && g.stap(GESPREK, 6000, k(GESPR)) == DOOR && !g.gepauzeerd, "alleen in gesprek: bij opnemen weer verder");

        // Een schakelaar midden in de oproep werkt meteen
        Volg m = new Volg(false, 0);
        m.stap(GESPREK, 0, k(OVER));
        check(m.gepauzeerd && m.stap(GESPREK, 1000, k(BEIDE)) == VERDER && m.stap(GESPREK, 2000, k(OVER)) == PAUZEER, "aan en uit midden in een gesprek: meteen verder en weer pauzeren");

        // Zelf gestart tijdens een gesprek: speelt door, wat er ook aan staat, tot het gesprek voorbij is
        Volg z = new Volg(true, 0);
        z.zelf = true; z.belGezien = true;
        check(z.stap(GESPREK, 0, std) == DOOR && z.stap(GESPREK, 90_000, std) == DOOR, "zelf gestart in het gesprek: door");
        check(z.stap(NORMAAL, 100_000, std) == DOOR && z.stap(NORMAAL, 101_000, std) == KLAAR && !z.zelf, "gesprek voorbij: klaar");

        // Helemaal kwijt en gepauzeerd: zelf weer vragen; kort geflikker telt niet
        Volg p = new Volg(true, 0);
        p.stap(GESPREK, 0, k(OVER));
        check(p.stap(NORMAAL, 1000, k(OVER)) == DOOR && p.stap(GESPREK, 1500, k(OVER)) == DOOR && p.stap(NORMAAL, 2000, k(OVER)) == DOOR && p.stap(NORMAAL, 2900, k(OVER)) == DOOR, "kort geflikker: blijft gepauzeerd");
        check(p.stap(NORMAAL, 3000, k(OVER)) == HERVAT && p.stap(NORMAAL, 4000, k(OVER)) == HERVAT, "helemaal kwijt: na het gesprek zelf verder (en opnieuw proberen)");

        // Heel lang in gesprek: opgeven
        Volg l = new Volg(true, 0);
        l.stap(GESPREK, 0, k(OVER));
        check(l.stap(GESPREK, MAX_GESPREK_MS, k(OVER)) == DOOR && l.stap(GESPREK, MAX_GESPREK_MS + 1, k(OVER)) == OP, "na zes uur gepauzeerd niet meer volgen");

        // Geen oproep: korte geluiden en andere apps, elk los
        Volg n = new Volg(false, 0);
        check(n.stap(NORMAAL, 0, k(OVER)) == DOOR && n.stap(NORMAAL, WACHT_MS - 1, k(OVER)) == DOOR && n.stap(NORMAAL, WACHT_MS, k(OVER)) == GEEN_BEL, "geen oproep te zien: even afwachten, dan zoals altijd");
        check(new Volg(false, 0).stap(NORMAAL, 0, k("{\"meld\":true}")) == DOOR && new Volg(true, 0).stap(NORMAAL, 0, k("{\"meld\":true}")) == GEEN_BEL, "bij meldingen: alleen korte geluiden");
        check(new Volg(true, 0).stap(NORMAAL, 0, k("{\"apps\":true}")) == DOOR && new Volg(false, 0).stap(NORMAAL, 0, k("{\"apps\":true}")) == GEEN_BEL, "naast andere apps: alleen als een app het geluid overneemt");
        Volg w = new Volg(true, 0);
        w.stap(NORMAAL, 0, k("{\"apps\":true}"));
        check(w.naast && w.stap(GESPREK, 5000, k("{\"apps\":true}")) == PAUZEER && w.stap(NORMAAL, 9000, k("{\"apps\":true}")) == DOOR && w.stap(NORMAAL, 10_000, k("{\"apps\":true}")) == VERDER, "naast een app en dan gebeld: pauzeren en daarna weer ernaast");

        // De spelers: een soort gebruik dat Android bij bellen niet op stil zet, en nooit opnieuw starten voor een oproep
        check(GEBRUIK == android.media.AudioAttributes.USAGE_UNKNOWN, "het soort gebruik dat Android niet dempt");
        String pod = bron("PodcastService"), rad = bron("RadioService");
        check(pod.contains("setUsage(DoorBellen.GEBRUIK)") && rad.contains("AudioAttributes.USAGE_ALARM : DoorBellen.GEBRUIK"), "podcast en radio spelen zo; de wekker blijft een wekker");
        check(!bron("DoorBellen").contains("App.log("), "het volgen van een oproep zet zelf niets in het logboek");

        // Een pauze van buiten: wie gaf hem?
        String ik = "nl.rene.tools";
        check(PauzeBron.van(ik, ik).equals(PauzeBron.TOOLS) && PauzeBron.van("com.android.systemui", ik).equals(PauzeBron.MELDING)
                && PauzeBron.van("com.google.android.projection.gearhead", ik).equals(PauzeBron.AUTO), "Tools, de melding en het autoscherm");
        check(PauzeBron.van("com.android.bluetooth", ik).equals(PauzeBron.BLUETOOTH) && PauzeBron.van("com.google.android.bluetooth", ik).equals(PauzeBron.BLUETOOTH), "bluetooth");
        check(PauzeBron.van("com.android.incallui", ik).equals(PauzeBron.TELEFOON) && PauzeBron.van("com.google.android.dialer", ik).equals(PauzeBron.TELEFOON)
                && PauzeBron.van("com.android.phone", ik).equals(PauzeBron.TELEFOON), "de bel-app");
        check(PauzeBron.van("android", ik).equals(PauzeBron.SYSTEEM) && PauzeBron.van("com.oplus.audio", ik).equals(PauzeBron.SYSTEEM)
                && PauzeBron.van("org.voorbeeld.app", ik).equals(PauzeBron.ANDERS) && PauzeBron.van(null, ik).equals(PauzeBron.ONBEKEND), "systeem, een andere app en onbekend");
        for (String q : new String[]{PauzeBron.TOOLS, PauzeBron.MELDING, PauzeBron.ASSISTENT, PauzeBron.KNOP}) check(PauzeBron.zelf(q), "altijd pauzeren: " + q);
        for (String q : new String[]{PauzeBron.AUTO, PauzeBron.BLUETOOTH, PauzeBron.TELEFOON, PauzeBron.SYSTEEM, PauzeBron.ANDERS, PauzeBron.ONBEKEND, PauzeBron.OOR}) check(!PauzeBron.zelf(q), "telt niet tijdens bellen: " + q);
        check(PauzeBron.opOor(8) && PauzeBron.opOor(7) && PauzeBron.opOor(3) && PauzeBron.opOor(26) && !PauzeBron.opOor(2) && !PauzeBron.opOor(1), "oortje of koptelefoon, niet de luidspreker of het telefoonoortje");
        check(PauzeBron.regel(PauzeBron.BLUETOOTH, false, true, SPEEL_DOOR).equals("pauze van buiten: bluetooth, tijdens bellen, telt niet")
                && PauzeBron.regel(PauzeBron.SYSTEEM, false, false, PAUZE).equals("pauze van buiten: systeem, gepauzeerd en gaat misschien vanzelf verder")
                && PauzeBron.regel(PauzeBron.TELEFOON, true, true, NEE).equals("stop van buiten: bel-app, tijdens bellen, gestopt")
                && PauzeBron.geluid(true, false).equals("pauze: geluid kwijt (helemaal)"), "vaste woorden in het logboek, geen namen van apps");
        check(PauzeBron.regel(PauzeBron.TOOLS, false, true, NEE).equals("pauze in Tools, tijdens bellen, gepauzeerd"), "zelf gepauzeerd in Tools is te herkennen");
        for (String b : new String[]{pod, rad}) check(b.contains("s.vanBuiten(PAUSE, PauzeBron.vanSessie(") && b.contains("s.vanBuiten(PAUSE, PauzeBron.OOR"), "elke pauze van buiten gaat langs DoorBellen.buiten");

        // Een pauze van buiten: speelt, wacht, oor, na
        Volg b1 = new Volg(false, 0);
        b1.stap(OVERGAAN, 0, k(BEIDE));
        check(b1.vanBuiten(OVERGAAN, 1500, k(BEIDE), true, false, false, false) == SPEEL_DOOR && !b1.gepauzeerd, "het belt en het oortje zegt pauze: speelt door");
        check(b1.vanBuiten(OVERGAAN, 20_000, k(BEIDE), true, false, false, false) == SPEEL_DOOR && !b1.gepauzeerd, "gaat al lang over en dan vlak voor het opnemen een pauze: speelt door");
        b1.stap(GESPREK, 20_500, k(BEIDE));
        check(b1.vanBuiten(GESPREK, 21_000, k(BEIDE), true, false, false, false) == SPEEL_DOOR, "net opgenomen: ook");
        // Midden in het gesprek: de knop op het oortje, of net iets vóór het ophangen
        Volg b7 = new Volg(false, 0);
        b7.stap(GESPREK, 0, k(BEIDE));
        long mid = WISSEL_MS + 1;
        check(b7.vanBuiten(GESPREK, mid, k(BEIDE), true, false, false, false) == PAUZE && b7.kijk(GESPREK, mid + 400, false) == KIJKEN, "midden in het gesprek: meteen stil");
        check(b7.vanBuiten(GESPREK, mid + 500, k(BEIDE), false, true, false, false) == SPEEL_DOOR && b7.kijk(GESPREK, mid + WACHT_MS, false) == PAUZE_BLIJFT, "het gesprek gaat door: een gewone pauze");
        Volg b8 = new Volg(false, 0);
        b8.stap(GESPREK, 0, k(BEIDE));
        b8.vanBuiten(GESPREK, mid, k(BEIDE), true, false, false, false);
        check(b8.kijk(NORMAAL, mid + 400, false) == VOLGEN && b8.stap(NORMAAL, mid + 400, k(BEIDE)) == DOOR && b8.kijk(NORMAAL, mid + 1500, false) == VOLGEN && b8.stap(NORMAAL, mid + 1500, k(BEIDE)) == HERVAT, "meteen daarna opgehangen: vanzelf weer verder");
        b1.stap(NORMAAL, 60_000, k(BEIDE));
        check(b1.vanBuiten(NORMAAL, 60_300, k(BEIDE), true, false, false, false) == SPEEL_DOOR, "op het moment van ophangen: speelt door");
        check(b1.vanBuiten(NORMAAL, 61_500, k(BEIDE), true, false, false, true) == SPEEL_DOOR && b1.vanBuiten(NORMAAL, 60_001 + NA_MS, k(BEIDE), true, false, false, true) == NEE, "vlak na het gesprek telt niet, later wel");

        Volg b10 = new Volg(false, 0);
        b10.stap(GESPREK, 0, k(BEIDE));
        b10.vanBuiten(GESPREK, mid, k(BEIDE), true, false, false, false);
        b10.kijk(NORMAAL, mid + 400, false); b10.stap(NORMAAL, mid + 400, k(BEIDE));
        check(b10.kijk(GESPREK, mid + 800, false) == PAUZE_BLIJFT, "de stand viel maar even weg en het gesprek gaat door: blijft gepauzeerd");
        Volg b11 = new Volg(false, 0);
        b11.stap(OVERGAAN, 0, k(BEIDE));
        check(b11.vanBuiten(OVERGAAN, OVER_MS + 1, k(BEIDE), true, false, false, false) == PAUZE, "een stand die maar blijft overgaan: pauzeren werkt weer");
        check(b11.hangt(OVERGAAN) && !b11.hangt(GESPREK) && !b11.hangt(NORMAAL) && !new Volg(false, 0).hangt(GESPREK), "geluid terug: alleen de stand die er al was blijft hangen, opnemen telt als gesprek");

        // Eerst de pauze, dan pas de oproep
        Volg b2 = new Volg(false, 1000);
        check(b2.vanBuiten(NORMAAL, 1000, k(BEIDE), true, false, false, false) == PAUZE && b2.buiten, "nog geen oproep te zien: pauzeren en kijken");
        check(b2.vanBuiten(NORMAAL, 2000, k(BEIDE), false, true, false, false) == SPEEL_DOOR && b2.sinds == 1000, "nog een pauze erachteraan: blijft kijken, niet langer dan eerst");
        check(!b2.buitenVoorbij(1000 + WACHT_MS - 1, NORMAAL) && b2.buitenVoorbij(1000 + WACHT_MS, NORMAAL), "geen oproep binnen de wachttijd: een gewone pauze");
        check(b2.buitenVoorbij(3600_000, OVERGAAN) && !b2.buitenVoorbij(1000 + WACHT_MS, OVERGAAN), "sliep de telefoon intussen: een oproep van later start hem niet meer");
        check(b2.kijk(NORMAAL, 2000, false) == KIJKEN && !b2.terug(), "nog aan het kijken: het geluid terugkrijgen start hem niet");
        check(b2.kijk(OVERGAAN, 2500, false) == VOLGEN && b2.stap(OVERGAAN, 2500, k(BEIDE)) == VERDER && !b2.gepauzeerd && b2.terug(), "de oproep komt: weer verder");
        Volg b3 = new Volg(false, 0);
        b3.vanBuiten(NORMAAL, 0, k(GESPR), true, false, false, false);
        check(b3.stap(OVERGAAN, 1000, k(GESPR)) == DOOR && b3.gepauzeerd && b3.stap(GESPREK, 4000, k(GESPR)) == VERDER, "alleen in gesprek: wacht tijdens het overgaan, daarna verder");

        // Keuze uit: pauzeren, en na de oproep vanzelf verder
        Volg b4 = new Volg(false, 0);
        check(b4.vanBuiten(OVERGAAN, 0, std, true, false, false, false) == PAUZE && b4.gepauzeerd && b4.permanent, "doorspelen uit: pauzeert voor de oproep");
        check(b4.vanBuiten(GESPREK, 5000, std, false, true, false, false) == SPEEL_DOOR, "wacht al: een pauze erbij verandert niets");
        b4.stap(NORMAAL, 9000, std);
        check(b4.stap(NORMAAL, 9000 + RUST_MS, std) == HERVAT, "en na het gesprek vanzelf verder");
        check(new Volg(false, 0).vanBuiten(NORMAAL, 0, std, true, false, false, false) == NEE, "alles uit en geen oproep: een gewone pauze, zoals altijd");

        // Het geluid gaat naar de luidspreker: altijd meteen stil, straks kijken of het oortje echt los is
        Volg b5 = new Volg(false, 0);
        b5.stap(OVERGAAN, 0, k(BEIDE));
        check(b5.vanBuiten(OVERGAAN, 500, k(BEIDE), true, false, true, false) == PAUZE && b5.gepauzeerd && b5.oorSinds == 500, "oortje los tijdens een oproep: meteen stil");
        check(b5.kijk(OVERGAAN, 1500, true) == KIJKEN && !b5.terug(), "de eerste tel zegt Android nog dat het oortje er is: wachten");
        check(b5.kijk(OVERGAAN, 500 + OOR_MS, false) == PAUZE_BLIJFT, "echt los: blijft stil, ook al wordt er gebeld");
        Volg b9 = new Volg(false, 0);
        b9.stap(OVERGAAN, 0, k(BEIDE));
        b9.vanBuiten(OVERGAAN, 500, k(BEIDE), true, false, true, false);
        check(b9.kijk(OVERGAAN, 500 + OOR_MS, true) == VOLGEN && b9.stap(OVERGAAN, 500 + OOR_MS, k(BEIDE)) == VERDER, "alleen van uitgang gewisseld: weer verder");
        Volg b6 = new Volg(false, 0);
        check(b6.vanBuiten(NORMAAL, 0, k(BEIDE), true, false, true, false) == PAUZE && b6.buiten, "oortje los zonder oproep: meteen stil");
        check(new Volg(false, 0).vanBuiten(NORMAAL, 0, std, true, false, true, false) == NEE, "alles uit: een gewone pauze");
        check(OOR_MS > 1000 && OOR_MS < WACHT_MS, "kijken na de seconde die Android te vroeg is, binnen de wachttijd");

        System.out.println(fails == 0 ? "OK" : fails + " fout(en)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
