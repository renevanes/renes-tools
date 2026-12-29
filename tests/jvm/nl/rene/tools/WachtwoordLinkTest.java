package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;

/** Veilig delen: het formaat (ook met een voorbeeld uit WebCrypto) en de links in de kluis. */
public final class WachtwoordLinkTest {
    private static final SecureRandom R = new SecureRandom();

    private static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }
    private interface Stap { void doe() throws Exception; }
    private static void weigert(Stap s, String wat) {
        try { s.doe(); } catch (Exception e) { return; }
        throw new AssertionError("had moeten weigeren: " + wat);
    }

    public static void main(String[] args) throws Exception {
        webcrypto();
        heenEnTerug();
        inDeKluis();
        teksten();
        System.out.println("WachtwoordLinkTest geslaagd");
    }

    /** Gemaakt met WebCrypto in Node, los van deze code: de pagina van de ontvanger rekent precies zo. */
    static void webcrypto() throws Exception {
        byte[] g = new byte[32];
        for (int n = 0; n < 32; n++) g[n] = (byte) n;
        String zonder = "ZGVmZ2hpamtsbW5vJsKfQM8hzfhfzhBB7YEJdXVsq-x8wcrTos45K3hm1V32XY9YxncSRbsov7C3M7KmgVtA_M8dieGX9i5D89qdTPOGaWDufAJCWMJIfO-DisKTkVdW_dxmt9qBYkxE6FaKHM8jY9cbrht3YIdfVA4prKrPf_9bzm3jRMBIr_2CrLAkmDlWLQjnF_S8xLqIqEVciTBWykR8LkolRsBNzYkFrwMYNjeEX-vxx9rfwF4qSBTDfMt7tja9c8Z-lAXCSgh8dudUWnWJ9DrZMoLECBs0Kojdhcw0GiZLZfodWa5V1QidWmceL1Dxu0mF0dAzR4DU7K1DE0E4DHFDgZhdlWdSr8Hb_tvdOuIVwgeFS4M3KsM";
        String met = "ZGVmZ2hpamtsbW5vZCeftKahkxGhmGzjaONI2BrnP4y-48mFFyC5aUtWG-CBu4kvNnNrwHpSZt83hVHz_EOTWd8PyeBDYWExSuBcfPswN3x1U931BTdWosY26UPBGAAnlwDkr3S-kCQ_rZn9MVPNtT4rVXiTWuOW6276LHVDa8tBJ3vGp5FV8y9rvg3NjxNh6CmD-UgdCf5_sc9dH7NgfPALLiaUNaSI5WtQ5Byx3lQvqzsUqthXS-LGAid6GWLnoBqIygN58uytav4mCpkrJmmnZ8c4zbhDJhy1kEmDeUsfDfq2WTGDiXm6_8mQNx_EAtmNvr45H1O0OccGwkAPh-u86gAYnCY4ycB02zIeBITiKiNj5gp8wjfrWA4";
        for (String code : new String[]{"", "abcd2345"}) {
            JSONObject o = WachtwoordLink.open(code.isEmpty() ? zonder : met, code, g);
            check("Wifi".equals(o.getString("naam")) && "rené 🔑".equals(o.getString("tekst")), "lezen wat WebCrypto schreef");
            check((code.isEmpty() ? "DJpFSkgeqhAuuLWuo7NyfRUeLzGWg518EXdq2CFtSSY" : "Tgbf-ra1YwkjATJRHJ97zwT6tsbdule-kcgo6h7Po-Y")
                    .equals(WachtwoordLink.dicht("x", "y", code, g, R).bewijsHash), "zelfde bewijs");
        }
        check(WachtwoordLink.open(met, "ABCD 2345", g).getString("naam").equals("Wifi"), "hoofdletters en een spatie maken niet uit");
        weigert(() -> WachtwoordLink.open(met, "abcd2346", g), "verkeerde code");
        weigert(() -> WachtwoordLink.open(met, "", g), "zonder de code");
    }

    static void heenEnTerug() throws Exception {
        byte[] g = WachtwoordLink.nieuwGeheim(R);
        String tekst = "Wachtwoord: p@ss 🔑\nregel 2";
        WachtwoordLink.Pakket p = WachtwoordLink.dicht("Wifi thuis", tekst, "abcd2345", g, R);
        check(tekst.equals(WachtwoordLink.open(p.inhoud, "abcd2345", g).getString("tekst")), "terug te lezen");
        String kaal = new String(Base64.getUrlDecoder().decode(p.inhoud), StandardCharsets.ISO_8859_1);
        check(!kaal.contains("p@ss") && !kaal.contains("Wifi") && !(p.inhoud + p.bewijsHash).contains(WachtwoordLink.url64(g)), "niets leesbaars");
        check(!p.inhoud.equals(WachtwoordLink.dicht("Wifi thuis", tekst, "abcd2345", g, R).inhoud), "elke keer een andere nonce");
        // De lengte van een wachtwoord is niet te zien.
        check(WachtwoordLink.dicht("n", "kort", "", g, R).inhoud.length() == WachtwoordLink.dicht("n", "een veel langer wachtwoord", "", g, R).inhoud.length(), "aangevuld");
        char[] vol = new char[WachtwoordLink.MAX_TEKST];
        Arrays.fill(vol, 'x');
        String lang = new String(vol);
        check(lang.equals(WachtwoordLink.open(WachtwoordLink.dicht("n", lang, "", g, R).inhoud, "", g).getString("tekst")), "lange sleutel");
        weigert(() -> WachtwoordLink.dicht("n", lang + "x", "", g, R), "te lang");
        weigert(() -> WachtwoordLink.dicht("n", "", "", g, R), "leeg");
        weigert(() -> WachtwoordLink.dicht("n", "x", "--", g, R), "een code zonder tekens zou geen code zijn");
        weigert(() -> WachtwoordLink.open(p.inhoud, "abcd2345", WachtwoordLink.nieuwGeheim(R)), "ander geheim");
        StringBuilder naam = new StringBuilder("a");
        for (int n = 0; n < 80; n++) naam.append("🔑");
        String kort = WachtwoordLink.korteNaam(naam.toString());
        check(kort.length() == 99 && !Character.isHighSurrogate(kort.charAt(98)), "korte naam");
        Set<String> codes = new HashSet<>();
        for (int n = 0; n < 200; n++) {
            String c = WachtwoordLink.nieuweCode(R);
            check(c.matches("[a-z2-9]{8}") && !c.matches(".*[ilo].*") && c.equals(WachtwoordLink.schoneCode(c)) && codes.add(c), "code " + c);
        }
    }

    static void inDeKluis() throws Exception {
        String g = WachtwoordLink.url64(WachtwoordLink.nieuwGeheim(R)), id = WachtwoordLink.nieuwId(R);
        WachtwoordLink l = new WachtwoordLink(id, g, "Wifi", "abcd2345", "https://cloud.voorbeeld.test", 5, 10, 1);
        check(("https://cloud.voorbeeld.test/d/geheim/" + id + "#" + g).equals(l.adres()), "adres");
        WachtwoordKluis k = new WachtwoordKluis();
        k.gedeeld.add(l);
        WachtwoordKluis terug = WachtwoordKluis.lees(k.kopieVoorImport().json());
        check(terug.gedeeld.size() == 1 && terug.gedeeld.get(0).adres().equals(l.adres()) && terug.gedeeld.get(0).code.equals("abcd2345")
                && terug.gedeeld.get(0).tot == 10 && terug.gedeeld.get(0).keer == 1, "in de kluis en terug");
        check(!new WachtwoordKluis().json().contains("gedeeld"), "zonder links geen veld");
        for (String plek : new String[]{"http://cloud.voorbeeld.test", "https://a.test/pad", "https://a.test\" onclick", "javascript:x", ""})
            check(WachtwoordLink.lees(l.json().put("plek", plek)) == null, "plek " + plek);
        check(WachtwoordLink.lees(l.json().put("id", "../x")) == null && WachtwoordLink.lees(null) == null, "kapotte link");
        check("https://a.test:8443".equals(WachtwoordLink.plekVan("HTTPS://a.test:8443/pad/x")) && CloudKoppeling.goedAdres("https://a.test") && !CloudKoppeling.goedAdres("http://a.test")
                && !CloudKoppeling.goedAdres("https://wie:pw@a.test"), "adres van de cloud");
    }

    static void teksten() {
        List<String> namen = Arrays.asList("Gebruikersnaam", "Wachtwoord", "Notitie");
        check("p".equals(WachtwoordDelen.tekst(namen.subList(1, 2), Arrays.asList("p"))), "één veld: alleen de waarde");
        check("Gebruikersnaam: r\nWachtwoord: p\nNotitie:\na\nb".equals(WachtwoordDelen.tekst(namen, Arrays.asList("r", "p", "a\nb"))), "meer velden");
        check(WachtwoordDelen.tekst(namen, java.util.Collections.<String>emptyList()).isEmpty(), "niets gekozen");
    }
}
