package nl.rene.tools;

/** Kleine tekst-hulpjes van de basis, voor elke module. */
final class Tekst {
    private Tekst() { }

    /** Hooguit {@code max} tekens (zonder iets toe te voegen). */
    static String kap(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    /** Staat v in de lijst? */
    static boolean in(String v, String[] set) { for (String s : set) if (s.equals(v)) return true; return false; }

    /** Een veilige id uit een naam: kleine letters, cijfers en streepjes, hooguit 40 tekens ("leverancier" als er niets overblijft). */
    static String veiligId(String s) {
        String id = s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (id.length() > 40) id = id.substring(0, 40).replaceAll("-+$", "");
        return id.isEmpty() ? "leverancier" : id;
    }
}
