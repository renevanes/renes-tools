package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Reisverzoek met gegevens uit Stamgegevens: alleen zolang Java de koppeling nog vrijgeeft ({@code masterFormBound});
 * anders weigeren maken en bekijken het (eerst opnieuw kiezen). Zonder Stamgegevens geen controle en geen regel in
 * Activiteiten (de koppeling kan van Formulieren zijn).
 */
public class ReisStamTest {
    static void check(boolean ok, String wat) { System.out.println((ok ? "✓ " : "✗ ") + wat); if (!ok) throw new AssertionError(wat); }

    public static void main(String[] a) throws Exception {
        String src = new String(Files.readAllBytes(BronCode.van("ReisBridge").toPath()), StandardCharsets.UTF_8);
        int n = 0, i = -1;
        while ((i = src.indexOf("if (stam && !a.masterFormBound)", i + 1)) >= 0) n++;
        check(n == 2, "maken en bekijken weigeren gegevens uit Stamgegevens die Java niet meer vrijgeeft");
        int m = 0; i = -1;
        while ((i = src.indexOf("final boolean masterBound = stam;", i + 1)) >= 0) m++;
        check(m == 2, "zonder Stamgegevens geen controle via MasterExport");
        System.out.println("ReisStamTest: alles goed");
    }
}
