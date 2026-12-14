package nl.rene.tools;

/** De vrijgave voor een bronvenster: één keer, alleen de juiste, en niet na GELDIG_MS. */
public class WachtwoordVrijgaveTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    public static void main(String[] a) {
        String p = WachtwoordVrijgave.geef(1000);
        check(p.length() == 32 && p.matches("[0-9a-f]+"), "128 bits hex");
        check(WachtwoordVrijgave.neem(p, 1000 + WachtwoordVrijgave.GELDIG_MS - 1), "geldig binnen de tijd");
        check(!WachtwoordVrijgave.neem(p, 1001), "maar één keer");

        p = WachtwoordVrijgave.geef(1000);
        check(!WachtwoordVrijgave.neem(p, 1000 + WachtwoordVrijgave.GELDIG_MS), "verlopen");
        check(!WachtwoordVrijgave.neem(p, 1001), "verlopen blijft weg");

        p = WachtwoordVrijgave.geef(1000);
        check(!WachtwoordVrijgave.neem(p + "0", 1001), "verkeerde telt niet");
        check(!WachtwoordVrijgave.neem(p, 1001), "een verkeerde poging maakt hem op");
        check(!WachtwoordVrijgave.neem(null, 1001), "zonder vrijgave niets");
        check(!WachtwoordVrijgave.geef(1).equals(WachtwoordVrijgave.geef(1)), "elke keer een andere");

        final int[] dicht = {0};
        Runnable r = () -> dicht[0]++;
        WachtwoordVrijgave.bijVerlaten(r);
        WachtwoordVrijgave.verlaten();
        WachtwoordVrijgave.verlaten();
        check(dicht[0] == 1, "verlaten sluit de manager één keer");
        WachtwoordVrijgave.bijVerlaten(r);
        WachtwoordVrijgave.bijVerlaten(null);
        WachtwoordVrijgave.verlaten();
        check(dicht[0] == 1, "na terugkomen niets meer");
        System.out.println("✓ WachtwoordVrijgaveTest");
    }
}
