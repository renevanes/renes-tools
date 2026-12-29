package nl.rene.tools;

import nl.rene.kern.Geheimlink;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.json.JSONObject;

/** Veilig delen: de links in de kluis en de tekst voor de ontvanger (het formaat: GeheimlinkTest in de kern). */
public final class WachtwoordLinkTest {
    private static final SecureRandom R = new SecureRandom();

    private static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    public static void main(String[] args) throws Exception {
        naamEnCode();
        inDeKluis();
        teksten();
        System.out.println("WachtwoordLinkTest geslaagd");
    }

    static void naamEnCode() {
        StringBuilder naam = new StringBuilder("a");
        for (int n = 0; n < 80; n++) naam.append("🔑");
        String kort = WachtwoordLink.korteNaam(naam.toString());
        check(kort.length() == 99 && !Character.isHighSurrogate(kort.charAt(98)), "korte naam");
        Set<String> codes = new HashSet<>();
        for (int n = 0; n < 200; n++) {
            String c = WachtwoordLink.nieuweCode(R);
            check(c.matches("[a-z2-9]{8}") && !c.matches(".*[ilo].*") && codes.add(c), "code " + c);
        }
    }

    static void inDeKluis() throws Exception {
        String g = Geheimlink.b64(Geheimlink.nieuweSleutel(R)), id = UUID.randomUUID().toString(), t = WachtwoordLink.nieuwToken(R);
        WachtwoordLink l = new WachtwoordLink(id, t, g, "Wifi", "abcd2345", "https://cloud.voorbeeld.test", "https://cloud.voorbeeld.test rene", 5, 10, 1);
        check(("https://cloud.voorbeeld.test/d/geheim/" + t + "#" + g).equals(l.adres()), "adres");
        WachtwoordKluis k = new WachtwoordKluis();
        k.gedeeld.add(l);
        WachtwoordKluis terug = WachtwoordKluis.lees(k.kopieVoorImport().json());
        check(terug.gedeeld.size() == 1 && terug.gedeeld.get(0).adres().equals(l.adres()) && terug.gedeeld.get(0).code.equals("abcd2345")
                && terug.gedeeld.get(0).bij.equals(l.bij) && terug.gedeeld.get(0).tot == 10 && terug.gedeeld.get(0).keer == 1, "in de kluis en terug");
        check(!new WachtwoordKluis().json().contains("gedeeld"), "zonder links geen veld");
        for (String plek : new String[]{"http://cloud.voorbeeld.test", "https://a.test/pad", "https://a.test\" onclick", "javascript:x", ""})
            check(WachtwoordLink.lees(l.json().put("plek", plek)) == null, "plek " + plek);
        check(WachtwoordLink.lees(l.json().put("id", "../x")) == null && WachtwoordLink.lees(l.json().put("t", "x/../y")) == null && WachtwoordLink.lees(null) == null, "kapotte link");
        check("https://a.test:8443".equals(WachtwoordLink.plekVan("HTTPS://a.test:8443/d/geheim/")) && CloudKoppeling.goedAdres("https://a.test") && !CloudKoppeling.goedAdres("http://a.test")
                && !CloudKoppeling.goedAdres("https://wie:pw@a.test"), "adres van de cloud");
    }

    static void teksten() {
        List<String> namen = Arrays.asList("Gebruikersnaam", "Wachtwoord", "Notitie");
        check("p".equals(WachtwoordDelen.tekst(namen.subList(1, 2), Arrays.asList("p"))), "één veld: alleen de waarde");
        check("Gebruikersnaam: r\nWachtwoord: p\nNotitie:\na\nb".equals(WachtwoordDelen.tekst(namen, Arrays.asList("r", "p", "a\nb"))), "meer velden");
        check(WachtwoordDelen.tekst(namen, java.util.Collections.<String>emptyList()).isEmpty(), "niets gekozen");
    }
}
