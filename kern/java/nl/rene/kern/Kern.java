package nl.rene.kern;

/**
 * De gedeelde kern van Tools (en later andere apps): updates, regio, opslag, lijsten in pagina's.
 * Eigen versie (semver) naast die van de app; gelijk aan kern/VERSION (tests/kern/controle.py en KernTest bewaken dat).
 * Zie kern/LEESMIJ.md.
 */
public final class Kern {
    /** Versie van de kern: hoofd.minor.patch. Hoofd omhoog = een app moet iets aanpassen. */
    public static final String VERSIE = "1.4.0";

    /** Het logboek van de app (Tools: App.log). Zonder: de kern logt niets. Alleen vaste woorden, nooit gegevens. */
    public interface Logboek { void log(android.content.Context c, String soort, String tekst); }
    private static volatile Logboek logboek;

    /** De app geeft haar logboek bij het starten (vóór iets anders). */
    public static void logboek(Logboek l) { logboek = l; }

    public static void log(android.content.Context c, String soort, String tekst) {
        Logboek l = logboek;
        if (l != null) try { l.log(c, soort, tekst); } catch (Throwable ignored) { }
    }

    /**
     * Hoe de app werk voor een achtergronddraad veilig maakt (Tools: App.veilig, met de fout als DRAAD in het logboek).
     * Zonder: de kern vangt elke fout zelf en logt alleen de soort.
     */
    public interface Draden { Runnable veilig(Runnable r); }
    private static volatile Draden draden;

    /** De app geeft bij het starten haar manier om draden veilig te maken. */
    public static void draden(Draden d) { draden = d; }

    /** Werk voor een achtergronddraad: een fout erin (ook een Error) stopt alleen dat werk, nooit de app. */
    public static Runnable veilig(Runnable r) {
        Draden d = draden;
        if (d != null) try { Runnable v = d.veilig(r); if (v != null) return v; } catch (Throwable ignored) { }
        return () -> {
            try { r.run(); } catch (Throwable t) { log(null, "DRAAD", "fout: " + t.getClass().getSimpleName()); }
        };
    }

    private Kern() {}
}
