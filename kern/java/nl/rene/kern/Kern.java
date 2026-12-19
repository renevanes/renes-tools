package nl.rene.kern;

/**
 * De gedeelde kern van Tools (en later andere apps): updates, regio, opslag, lijsten in pagina's.
 * Eigen versie (semver) naast die van de app; gelijk aan kern/VERSION (tests/kern/controle.py en KernTest bewaken dat).
 * Zie kern/LEESMIJ.md.
 */
public final class Kern {
    /** Versie van de kern: hoofd.minor.patch. Hoofd omhoog = een app moet iets aanpassen. */
    public static final String VERSIE = "1.1.0";

    /** Het logboek van de app (Tools: App.log). Zonder: de kern logt niets. Alleen vaste woorden, nooit gegevens. */
    public interface Logboek { void log(android.content.Context c, String soort, String tekst); }
    private static volatile Logboek logboek;

    /** De app geeft haar logboek bij het starten (vóór iets anders). */
    public static void logboek(Logboek l) { logboek = l; }

    public static void log(android.content.Context c, String soort, String tekst) {
        Logboek l = logboek;
        if (l != null) try { l.log(c, soort, tekst); } catch (Throwable ignored) { }
    }

    private Kern() {}
}
