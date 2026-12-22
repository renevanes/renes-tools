package nl.rene.tools;

import java.util.List;
import java.util.Map;

/** Sterktemeter, gezondheidscheck en de eigen ordening (favoriet, map, sinds wanneer) van de wachtwoordkluis. */
public class WachtwoordGezondheidTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    static WachtwoordKluis.Item login(String titel, String ww) {
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = titel; i.gebruiker = "rene"; i.wachtwoord = ww;
        return i;
    }

    public static void main(String[] a) throws Exception {
        // Sterkte
        for (String zwak : new String[]{"", "123456", "password", "Wachtwoord1!", "qwerty123", "aaaaaaaaaaaa", "abcdefgh", "Welkom2024", "12345678901234"})
            check(WachtwoordSterkte.score(zwak) <= 1, "zwak: " + zwak + " = " + WachtwoordSterkte.score(zwak));
        check(WachtwoordSterkte.score("Kx9#mQ2vLp") >= 2, "redelijk");
        check(WachtwoordSterkte.score("j7$Kp2!xQz9@wLm4") >= 3, "sterk");
        check(WachtwoordSterkte.score(WachtwoordKluis.genereer(20, true, true, new java.security.SecureRandom())) == 4, "gegenereerd = heel sterk");
        check(WachtwoordSterkte.score("correct paard batterij nietje") >= 3, "lange wachtzin");

        // Gezondheid
        WachtwoordKluis k = new WachtwoordKluis();
        long nu = 2_000_000_000_000L;
        k.bewaar(login("A", "j7$Kp2!xQz9@wLm4"), nu);
        k.bewaar(login("B", "j7$Kp2!xQz9@wLm4"), nu);
        k.bewaar(login("C", "welkom"), nu);
        WachtwoordKluis.Item n = new WachtwoordKluis.Item(); n.soort = WachtwoordKluis.NOTITIE; n.titel = "N"; n.wachtwoord = "welkom";
        k.bewaar(n, nu);
        k.bewaar(login("D", "Zq8!vR3#pL6@tN1x"), nu - WachtwoordGezondheid.OUD_MS - 1);
        Map<String, List<WachtwoordKluis.Item>> c = WachtwoordGezondheid.check(k.items, nu);
        check(c.get(WachtwoordGezondheid.ZWAK).size() == 1 && c.get(WachtwoordGezondheid.ZWAK).get(0).titel.equals("C"), "zwak, notitie telt niet");
        check(c.get(WachtwoordGezondheid.DUBBEL).size() == 2, "dubbel");
        check(c.get(WachtwoordGezondheid.OUD).size() == 1 && c.get(WachtwoordGezondheid.OUD).get(0).titel.equals("D"), "oud");
        check(WachtwoordGezondheid.aantal(c) == 4, "aantal items met een probleem");
        // Hetzelfde account uit twee bronnen (KeePass en Bitwarden) is geen hergebruik
        java.util.List<WachtwoordKluis.Item> twee = new java.util.ArrayList<>();
        WachtwoordKluis.Item x = login("Mail", "Ab3!xY9#qW2z"); x.gebruiker = "rene"; twee.add(x);
        WachtwoordKluis.Item y = login(" mail ", "Ab3!xY9#qW2z"); y.gebruiker = "Rene"; y.id = "2"; twee.add(y);
        // Instelbaar: wat zwak heet, dubbel uit, en na hoeveel dagen oud (0 = niet nakijken).
        Map<String, List<WachtwoordKluis.Item>> niets = WachtwoordGezondheid.check(k.items, nu, -1, false, 0);
        check(WachtwoordGezondheid.aantal(niets) == 0, "alles uit");
        check(WachtwoordGezondheid.check(k.items, nu, 1, true, WachtwoordGezondheid.OUD_MS * 2).get(WachtwoordGezondheid.OUD).isEmpty(), "pas na twee jaar");
        String redelijk = "Kx9#mQ2v";
        check(WachtwoordSterkte.score(redelijk) == 2, "score redelijk = " + WachtwoordSterkte.score(redelijk));
        List<WachtwoordKluis.Item> een = java.util.Collections.singletonList(login("R", redelijk));
        check(WachtwoordGezondheid.check(een, nu, 1, true, 0).get(WachtwoordGezondheid.ZWAK).isEmpty(), "redelijk is niet zwak");
        check(WachtwoordGezondheid.check(een, nu, 2, true, 0).get(WachtwoordGezondheid.ZWAK).size() == 1, "ook redelijk");
        // Alleen heel zwak (grens 0): score 0 wel, score 1 niet.
        List<WachtwoordKluis.Item> tweeZwak = java.util.Arrays.asList(login("Heel", "123456"), login("Zwak", "tafelbeen"));
        check(WachtwoordGezondheid.check(tweeZwak, nu, 1, true, 0).get(WachtwoordGezondheid.ZWAK).size() == 2, "zwak: allebei");
        check(WachtwoordGezondheid.check(tweeZwak, nu, 0, true, 0).get(WachtwoordGezondheid.ZWAK).size() == 1, "alleen heel zwak");
        check(WachtwoordGezondheid.check(twee, nu).get(WachtwoordGezondheid.DUBBEL).isEmpty(), "zelfde account uit twee bronnen");
        WachtwoordKluis.Item z = login("Bank", "Ab3!xY9#qW2z"); z.gebruiker = "rene"; z.id = "3"; twee.add(z);
        check(WachtwoordGezondheid.check(twee, nu).get(WachtwoordGezondheid.DUBBEL).size() == 3, "ander account: wel hergebruikt");

        // wwSinds: alleen nieuw bij een ander wachtwoord
        WachtwoordKluis.Item d = k.items.get(4).kopie();
        d.notitie = "iets"; k.bewaar(d, nu);
        check(k.items.get(4).wwSinds == nu - WachtwoordGezondheid.OUD_MS - 1, "andere notitie: wachtwoord blijft oud");
        d = k.items.get(4).kopie(); d.wachtwoord = "Nieuw!8xQ#vL2pZ"; k.bewaar(d, nu);
        check(k.items.get(4).wwSinds == nu, "nieuw wachtwoord: vanaf nu");

        // Favoriet en map: mee in het formaat, en geen aanpassing van een item uit een bron
        WachtwoordLijst.Item s = new WachtwoordLijst.Item("Bank", "rene", "geheim123!X", "", java.util.Collections.<String>emptyList());
        s.bronId = "b1";
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Collections.singletonList(s), nu);
        WachtwoordKluis.Item b = null;
        for (WachtwoordKluis.Item i : k.items) if ("b1".equals(i.bronId)) b = i;
        check(b != null && b.wwSinds == nu, "uit de bron: sinds de import");
        check(k.zetFavoriet(b.id, true) && !k.zetFavoriet(b.id, true), "favoriet aan, één keer");
        WachtwoordKluis.Item bm = b.kopie(); bm.map = "  Geld\nzaken  "; k.bewaar(bm, nu);
        check(!b.eigen && b.map.equals("Geld zaken"), "map telt niet als aanpassing: " + b.eigen + " " + b.map);
        check(k.mappen().equals(java.util.Collections.singletonList("Geld zaken")), "mappen");
        WachtwoordKluis l = WachtwoordKluis.lees(k.json());
        WachtwoordKluis.Item lb = l.zoek(b.id);
        check(lb.favoriet && lb.map.equals("Geld zaken") && lb.wwSinds == nu, "formaat");
        // De bron verandert het wachtwoord: favoriet en map blijven, sinds gaat mee
        s = new WachtwoordLijst.Item("Bank", "rene", "anders!Q8xv#", "", java.util.Collections.<String>emptyList());
        s.bronId = "b1";
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Collections.singletonList(s), nu + 5);
        check(b.favoriet && b.map.equals("Geld zaken") && b.wwSinds == nu + 5 && b.wachtwoord.equals("anders!Q8xv#"), "bron werkt bij, ordening blijft");
        check(WachtwoordKluis.schoneMap(new String(new char[200]).replace((char) 0, (char) 120)).length() == WachtwoordKluis.MAX_NAAM, "mapnaam begrensd");
        System.out.println("✓ WachtwoordGezondheidTest");
    }
}
