package nl.rene.tools;

/** Een gevoelig veld doorgeven (wachtwoordmanager → Klembord delen): één doel, één keer, kort geldig, de waarde pas bij het nemen. */
public class GevoeligDoorgevenTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    public static void main(String[] args) {
        final String K = GevoeligDoorgeven.KLEMBORD;
        long nu = 1_000_000;

        // Niets klaar
        GevoeligDoorgeven.wis(K);
        check(GevoeligDoorgeven.kijk(K, nu) == null && GevoeligDoorgeven.neem(K, nu) == null, "leeg");

        // Onbekende soort of doel weigeren
        check(!GevoeligDoorgeven.zet(K, "pincode", "x", () -> "1", nu), "onbekende soort");
        check(!GevoeligDoorgeven.zet("", "wachtwoord", "x", () -> "1", nu), "zonder doel");
        check(!GevoeligDoorgeven.zet(K, "wachtwoord", "x", null, nu), "zonder waarde");

        // Klaarzetten: kijken toont soort en titel, nooit de tekst; nemen één keer
        check(GevoeligDoorgeven.zet(K, "wachtwoord", "Bank\nthuis", () -> "geheim", nu), "zet");
        GevoeligDoorgeven.Info i = GevoeligDoorgeven.kijk(K, nu + 1000);
        check(i != null && "wachtwoord".equals(i.soort) && "Bank thuis".equals(i.titel), "kijk: soort en titel (zonder stuurtekens)");
        check(i.over == GevoeligDoorgeven.GELDIG_MS - 1000, "kijk: tijd over");
        check(GevoeligDoorgeven.kijk("ander", nu) == null && GevoeligDoorgeven.neem("ander", nu) == null, "ander doel krijgt niets");
        check(GevoeligDoorgeven.kijk(K, nu) != null, "ander doel liet hem staan");
        check("geheim".equals(GevoeligDoorgeven.neem(K, nu + 2000)), "neem");
        check(GevoeligDoorgeven.neem(K, nu + 2000) == null && GevoeligDoorgeven.kijk(K, nu) == null, "maar één keer");

        // Verlopen = weg
        GevoeligDoorgeven.zet(K, "gebruiker", "x", () -> "rene", nu);
        check(GevoeligDoorgeven.kijk(K, nu + GevoeligDoorgeven.GELDIG_MS) != null, "op de grens nog geldig");
        check(GevoeligDoorgeven.kijk(K, nu + GevoeligDoorgeven.GELDIG_MS + 1) == null, "daarna verlopen");
        check(GevoeligDoorgeven.neem(K, nu + 1) == null, "verlopen is echt weg");
        // Een klok die terugloopt telt niet
        GevoeligDoorgeven.zet(K, "gebruiker", "x", () -> "rene", nu);
        check(GevoeligDoorgeven.neem(K, nu - 1) == null, "klok terug: niets");

        // De waarde pas bij het nemen (een 2FA-code is dan vers)
        final int[] gemaakt = {0};
        GevoeligDoorgeven.zet(K, "code", "x", () -> { gemaakt[0]++; return "123456"; }, nu);
        GevoeligDoorgeven.kijk(K, nu);
        check(gemaakt[0] == 0, "kijken maakt de waarde niet");
        check("123456".equals(GevoeligDoorgeven.neem(K, nu)) && gemaakt[0] == 1, "nemen maakt hem één keer");

        // Een nieuwe vervangt de oude; wissen; lege of mislukte waarde = niets
        GevoeligDoorgeven.zet(K, "gebruiker", "a", () -> "oud", nu);
        GevoeligDoorgeven.zet(K, "wachtwoord", "b", () -> "nieuw", nu);
        check("nieuw".equals(GevoeligDoorgeven.neem(K, nu)), "nieuwe vervangt oude");
        GevoeligDoorgeven.zet(K, "gebruiker", "a", () -> "x", nu);
        GevoeligDoorgeven.wis("ander");
        check(GevoeligDoorgeven.kijk(K, nu) != null, "wis van een ander doel raakt hem niet");
        GevoeligDoorgeven.wis(K);
        check(GevoeligDoorgeven.kijk(K, nu) == null, "wis");
        GevoeligDoorgeven.zet(K, "gebruiker", "a", () -> "", nu);
        check(GevoeligDoorgeven.neem(K, nu) == null, "lege waarde");
        GevoeligDoorgeven.zet(K, "gebruiker", "a", () -> { throw new IllegalStateException(); }, nu);
        check(GevoeligDoorgeven.neem(K, nu) == null && GevoeligDoorgeven.kijk(K, nu) == null, "fout bij maken: niets en weg");

        // Tekens die de richting van tekst omdraaien gaan uit de titel
        GevoeligDoorgeven.zet(K, "gebruiker", "Bank\u202Eknab", () -> "x", nu);
        check("Bank knab".equals(GevoeligDoorgeven.kijk(K, nu).titel), "richtingstekens weg");

        // Lange titel ingekort
        StringBuilder lang = new StringBuilder();
        for (int j = 0; j < 200; j++) lang.append('a');
        GevoeligDoorgeven.zet(K, "gebruiker", lang.toString(), () -> "x", nu);
        check(GevoeligDoorgeven.kijk(K, nu).titel.length() == GevoeligDoorgeven.MAX_TITEL, "titel ingekort");
        GevoeligDoorgeven.wis(K);
        System.out.println("GevoeligDoorgevenTest: ok");
    }
}
