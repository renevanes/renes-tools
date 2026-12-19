package nl.rene.tools;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** De Java-broncode van de app voor tests die de bron doorzoeken: de tools én de kern (kern/java). */
final class BronCode {
    private BronCode() { }
    static final String[] MAPPEN = {"app/src/nl/rene/tools", "kern/java/nl/rene/kern"};

    /** Alle .java-bestanden van de app en de kern (null als de bron er niet is, zoals listFiles). */
    static File[] java() {
        List<File> uit = new ArrayList<>();
        for (String m : MAPPEN) {
            File[] fs = new File(m).listFiles((d, n) -> n.endsWith(".java"));
            if (fs == null) return null;
            for (File f : fs) uit.add(f);
        }
        return uit.toArray(new File[0]);
    }

    /** Het bronbestand van een klasse, in de app of in de kern. */
    static File van(String klasse) {
        for (String m : MAPPEN) { File f = new File(m, klasse + ".java"); if (f.isFile()) return f; }
        return new File(MAPPEN[0], klasse + ".java");
    }
}
