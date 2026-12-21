package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stabiliteit: {@code getWindow().getInsetsController()} vóór {@code setContentView} gaf op een telefoon van Rene een
 * NullPointerException (het venster had nog geen DecorView) en liet de app stoppen. Wie de balken instelt vóórdat de
 * inhoud gezet is, vraagt daarom eerst {@code getDecorView()} op (dat maakt het venster).
 */
public class BalkenVolgordeTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    /** Begin van een methode op het niveau van de klasse (vier spaties inspringen). */
    static final Pattern METHODE = Pattern.compile(
            "\\n    (?:@\\w+ )*(?:(?:public|private|protected|static|final|synchronized) )*[\\w<>\\[\\]., ]+ \\w+\\([^)]*\\)(?: throws [\\w., ]+)? \\{");
    static final Pattern CONTROLLER = Pattern.compile("getInsetsController\\(\\)");

    /** Fout als in hetzelfde stuk code na de controller nog setContentView komt en er vlak ervoor geen getDecorView() staat. */
    static boolean goed(String src, int plek) {
        Matcher m = METHODE.matcher(src);
        int eind = m.find(plek) ? m.start() : src.length();
        if (src.substring(plek, eind).indexOf("setContentView(") < 0) return true;
        int van = Math.max(0, plek - 600);
        return src.substring(van, plek).contains("getDecorView()");
    }

    public static void main(String[] a) throws Exception {
        // De regel zelf: zonder getDecorView ervoor fout, met ervoor goed, zonder setContentView erna goed.
        String fout = "\n    void maak() {\n        if (getWindow().getInsetsController() != null) x();\n        setContentView(v);\n    }\n";
        String goed = "\n    void maak() {\n        getWindow().getDecorView();\n        if (getWindow().getInsetsController() != null) x();\n        setContentView(v);\n    }\n";
        String later = "\n    void balk() {\n        getWindow().getInsetsController();\n    }\n    void maak() {\n        setContentView(v);\n    }\n";
        check(!goed(fout, fout.indexOf("getInsetsController")), "controller vóór setContentView zonder getDecorView: fout");
        check(goed(goed, goed.indexOf("getInsetsController")), "met getDecorView ervoor: goed");
        check(goed(later, later.indexOf("getInsetsController")), "setContentView in een andere methode telt niet");

        File[] fs = BronCode.java();
        check(fs != null && fs.length > 100, "bron van de app gevonden");
        int n = 0;
        if (fs != null) for (File f : fs) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = CONTROLLER.matcher(src);
            while (m.find()) {
                n++;
                if (!goed(src, m.start())) {
                    int regel = src.substring(0, m.start()).split("\n", -1).length;
                    check(false, f.getName() + ":" + regel + " vraagt de balken vóór setContentView zonder getDecorView()");
                }
            }
        }
        check(n >= 5, n + " plekken met getInsetsController() nagekeken");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("BalkenVolgordeTest: alles goed");
    }
}
