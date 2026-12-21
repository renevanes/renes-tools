package nl.rene.tools;

/** Thema van Tools: de kleuren en de neutrale versie (de keuze zelf: ThemaKeuzeTest in de kern). */
public class ThemaTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        // Neutrale versie: @media vast op donker of licht
        String css = "a{}@media (prefers-color-scheme: dark){:root{--bg:#000}}@media (prefers-color-scheme:dark){b{}}";
        check(Thema.forceCss(css, true).equals("a{}@media all{:root{--bg:#000}}@media all{b{}}"), "neutrale versie: donker");
        check(Thema.forceCss(css, false).equals("a{}@media not all{:root{--bg:#000}}@media not all{b{}}"), "neutrale versie: licht");
        check(Thema.hex(Thema.BG_DARK).equals("#111619") && Thema.hex(Thema.BG_LIGHT).equals("#F4F5F6"), "achtergrondkleuren als #RRGGBB");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
