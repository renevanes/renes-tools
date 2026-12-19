package nl.rene.kern;

/**
 * De gedeelde kern van Tools (en later andere apps): updates, regio, opslag, lijsten in pagina's.
 * Eigen versie (semver) naast die van de app; gelijk aan kern/VERSION (tests/kern/controle.py en KernTest bewaken dat).
 * Zie kern/LEESMIJ.md.
 */
public final class Kern {
    /** Versie van de kern: hoofd.minor.patch. Hoofd omhoog = een app moet iets aanpassen. */
    public static final String VERSIE = "1.0.0";

    private Kern() {}
}
