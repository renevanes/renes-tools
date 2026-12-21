package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Reisverzoek met gegevens uit Stamgegevens: of de controle via MasterExport (ontgrendeld, regel in Activiteiten) nodig is,
 * beslist Java met de eigen stand ({@code masterFormBound}), zoals bij Formulieren; de interface kan die nooit overslaan.
 */
public class ReisStamTest {
    static void check(boolean ok, String wat) { System.out.println((ok ? "✓ " : "✗ ") + wat); if (!ok) throw new AssertionError(wat); }

    public static void main(String[] a) throws Exception {
        String src = new String(Files.readAllBytes(BronCode.van("ReisBridge").toPath()), StandardCharsets.UTF_8);
        check(!src.contains("stam && a.masterFormBound"), "de interface beslist niet of Stamgegevens meedoen");
        int n = 0, i = -1;
        while ((i = src.indexOf("if (stam && !a.masterFormBound)", i + 1)) >= 0) n++;
        check(n == 2, "maken en bekijken weigeren gegevens uit Stamgegevens die Java niet meer vrijgeeft");
        int m = 0; i = -1;
        while ((i = src.indexOf("final boolean masterBound = a.masterFormBound;", i + 1)) >= 0) m++;
        check(m == 2, "maken en bekijken volgen de stand van Java");
        System.out.println("ReisStamTest: alles goed");
    }
}
