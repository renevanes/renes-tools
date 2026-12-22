package nl.rene.tools;

/**
 * Een gevoelige tekst (gebruikersnaam, wachtwoord, 2FA-code) die de ene toepassing aan een andere doorgeeft. Wens van Rene
 * (#94, 22-12-2026): vanuit de wachtwoordmanager naar Klembord delen, zonder het klembord van Android en zonder dat de tekst
 * door de WebView gaat. Alleen in het geheugen, voor één doel, hooguit één keer en hooguit {@link #GELDIG_MS}. De waarde
 * wordt pas bij het nemen gemaakt, zodat een 2FA-code dan nog vers is. Hooguit één tegelijk: een nieuwe vervangt de oude.
 * Zuiver (de tijd komt van buiten): GevoeligDoorgevenTest. Te oud wissen gebeurt bij elke aanroep; de wachtwoordmanager zet
 * daarnaast een wekker (kijk na GELDIG_MS), zodat het ook weg is als niemand meer kijkt.
 */
final class GevoeligDoorgeven {
    private GevoeligDoorgeven() { }

    /** Tijd om met de pagina te koppelen (QR-code scannen) en daarna te versturen. */
    static final long GELDIG_MS = 300_000;
    /** Het doel Klembord delen (de wachtwoordmanager zet klaar, KlembordBridge neemt). */
    static final String KLEMBORD = "klembord";
    static final String[] SOORTEN = {"gebruiker", "wachtwoord", "code"};
    static final int MAX_TITEL = 80;

    /** Kan er iets naar Klembord delen: in deze versie (niet Play) en de toepassing staat aan. Hier in de basis, zodat de
     *  wachtwoordmanager niet zelf naar een andere module kijkt (ModulesTest). */
    static boolean klembordKan(android.content.Context c) { return PlayPolicy.allows(c, "klembord") && Modules.aan(c, "klembord"); }

    /** Maakt de tekst pas als hij genomen wordt. */
    interface Waarde { String maak(); }

    /** Wat er klaarstaat, zonder de tekst zelf. */
    static final class Info {
        final String soort, titel;
        final long over;
        Info(String soort, String titel, long over) { this.soort = soort; this.titel = titel; this.over = over; }
    }

    private static String doel, soort, titel;
    private static Waarde waarde;
    private static long tijd;

    static boolean soortOk(String s) { for (String x : SOORTEN) if (x.equals(s)) return true; return false; }

    /** Zet iets klaar voor doel (bijv. "klembord"); nu = SystemClock.elapsedRealtime(). False bij een onbekende soort. */
    static synchronized boolean zet(String doel, String soort, String titel, Waarde w, long nu) {
        if (doel == null || doel.isEmpty() || !soortOk(soort) || w == null || nu <= 0) return false;
        String t = titel == null ? "" : titel.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
        if (t.length() > MAX_TITEL) t = t.substring(0, MAX_TITEL - 1) + "…";
        GevoeligDoorgeven.doel = doel; GevoeligDoorgeven.soort = soort; GevoeligDoorgeven.titel = t;
        waarde = w; tijd = nu;
        return true;
    }

    private static boolean geldig(String d, long nu) { return waarde != null && d != null && d.equals(doel) && tijd > 0 && nu >= tijd && nu - tijd <= GELDIG_MS; }

    /** Wat er voor dit doel klaarstaat, of null (te oud = meteen weg). */
    static synchronized Info kijk(String d, long nu) {
        if (waarde != null && !geldig(d, nu) && d != null && d.equals(doel)) wis(d);
        if (!geldig(d, nu)) return null;
        return new Info(soort, titel, GELDIG_MS - (nu - tijd));
    }

    /** De tekst één keer (en weg), of null als er voor dit doel niets (meer) klaarstaat of hij leeg is. */
    static synchronized String neem(String d, long nu) {
        if (!geldig(d, nu)) { if (d != null && d.equals(doel)) wis(d); return null; }
        Waarde w = waarde;
        wis(d);
        String s;
        try { s = w.maak(); } catch (Throwable t) { return null; }
        return s == null || s.isEmpty() ? null : s;
    }

    /** Weg, als het voor dit doel was. */
    static synchronized void wis(String d) {
        if (d == null || !d.equals(doel)) return;
        doel = null; soort = null; titel = null; waarde = null; tijd = 0;
    }
}
