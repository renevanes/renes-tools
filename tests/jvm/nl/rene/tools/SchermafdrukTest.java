package nl.rene.tools;

/** Schermafbeeldingen toestaan per gevoelig onderdeel: wanneer het venster toch afgeschermd blijft. */
public class SchermafdrukTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        check(!Schermafdruk.blokkeer(false, false, false, false, false, false), "geen gevoelig scherm: niet afgeschermd");
        check(Schermafdruk.blokkeer(true, false, false, false, false, false), "Bankzaken standaard afgeschermd");
        check(!Schermafdruk.blokkeer(true, true, false, false, false, false), "Bankzaken toegestaan: niet afgeschermd");
        check(Schermafdruk.blokkeer(true, true, true, false, false, false), "Bankzaken toegestaan, ID-kopie niet en ook in beeld: afgeschermd");
        check(!Schermafdruk.blokkeer(false, false, true, true, true, true), "ID-kopie en Stamgegevens beide toegestaan");
        check(Schermafdruk.blokkeer(false, false, false, false, true, false), "Stamgegevens standaard afgeschermd");
        check(Schermafdruk.bekend("idkopie") && Schermafdruk.bekend("stamgegevens") && Schermafdruk.bekend("bank") && !Schermafdruk.bekend("kluis") && !Schermafdruk.bekend(null), "alleen de vaste onderdelen");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("SchermafdrukTest: alles goed");
    }
}
