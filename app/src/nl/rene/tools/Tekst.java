package nl.rene.tools;

/** Kleine tekst-hulpjes van de basis, voor elke module. */
final class Tekst {
    private Tekst() { }

    /** Hooguit {@code max} tekens (zonder iets toe te voegen). */
    static String kap(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
}
