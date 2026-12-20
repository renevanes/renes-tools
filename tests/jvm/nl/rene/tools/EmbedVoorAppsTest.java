package nl.rene.tools;

import nl.rene.kern.Embedden;

/** De apps die het zoekmodel mogen gebruiken: elke regel geldig (een fout zou Tools bij elke start laten stoppen). */
public class EmbedVoorAppsTest {
    static int fails = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "✓ " : "✗ ") + msg); if (!ok) fails++; }
    public static void main(String[] args) {
        check(EmbedVoorApps.APPS.length > 0, "er staan apps op de lijst");
        for (String[] a : EmbedVoorApps.APPS) {
            boolean ok = a.length == 2 && a[0].matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+") && a[1].replace(":", "").matches("[0-9A-F]{64}");
            check(ok, "geldige regel: " + (a.length > 0 ? a[0] : "?"));
            try { Embedden.toestaan(a[0], a[1]); } catch (IllegalArgumentException e) { check(false, "toestaan weigert " + a[0]); }
            check(!a[0].equals("nl.rene.tools"), "Tools zelf hoeft niet op de lijst: " + a[0]);
        }
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
