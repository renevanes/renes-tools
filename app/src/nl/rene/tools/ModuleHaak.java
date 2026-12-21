package nl.rene.tools;

import nl.rene.kern.Updater;

import android.content.Context;
import android.content.Intent;

/**
 * Haken van een toepassing in de basis (modules ontvlechten, fase 1; wens van Rene, 20-12-2026: toepassingen als losse
 * onderdelen). De basis (opstarten, wekkers na een herstart, terugzetten, toepassingen aan of uit) roept niet meer zelf
 * elke toepassing aan, maar loopt {@link #alle()} langs. Een toepassing die iets op die momenten moet doen, heeft één
 * klasse die deze klasse uitbreidt, en noemt die in haar moduleblad bij {@code "haak"} (modules/&lt;id&gt;.json). De lijst
 * {@code ModuleHaken} maakt {@code tools/modules-haken.py} bij het bouwen uit de modulebladen; {@code tests/modules/controle.py}
 * kijkt of de klasse bestaat en bij die module hoort.
 *
 * Elke methode doet standaard niets. Een fout in de haak van de ene toepassing houdt de andere niet tegen: de basis vangt
 * {@link Throwable} per haak. Was iets alleen in de volledige versie, dan kijkt de haak zelf met {@link #play(Context)}.
 * Of een toepassing aan staat, beslist de haak zelf (zoals de code eerst deed): een taak die uit staat zegt zichzelf af.
 */
abstract class ModuleHaak {

    /** Werk op een eigen draad voor een ontvanger (goAsync), zie {@link AlarmReceiver}. */
    interface Achtergrond { void op(String naam, Runnable werk); }

    /** De module waar deze haak bij hoort (het id van het moduleblad); de gemaakte lijst vult het in. */
    String id;

    /** Alle haken, in de volgorde van de modulebladen (op naam). */
    static ModuleHaak[] alle() { return ModuleHaken.alle(); }

    /** Alleen de Play-versie? Dan doet een toepassing die daar niet in zit niets. */
    static boolean play(Context c) { return Updater.viaPlay(c); }

    /** Vóór de eerste ontgrendeling na een herstart (de gewone instellingen zijn dan onleesbaar): true = afgehandeld. */
    boolean voorOntgrendelen(Context c, String actie) throws Exception { return false; }

    /** Een wekker of knop van deze toepassing via {@link AlarmReceiver}: true = afgehandeld. */
    boolean wekker(Context c, Intent i, String actie, Achtergrond op) throws Exception { return false; }

    /** Na een herstart van de telefoon of een nieuwe versie, vóór de wekkers: wat meteen weer moet lopen. */
    void naHerstart(Context c) throws Exception { }

    /** Alle wekkers en tijden opnieuw zetten (bij opstarten, na een herstart, na terugzetten); vaker doen moet veilig zijn. */
    void wekkers(Context c) throws Exception { }

    /** Een andere tijdzone: wat op een tijd staat opnieuw plannen. */
    void tijdzone(Context c) throws Exception { }

    /** Taken opnieuw plannen (na terugzetten met naHerstel, of na het aan- of uitzetten van een toepassing). */
    void plannen(Context c, boolean naHerstel) throws Exception { }

    /** Na het aan- of uitzetten van een toepassing: wat zonder taak blijft lopen aan- of uitzetten. */
    void naWissel(Context c) throws Exception { }

    /** Loopt er iets wat niet tegelijk met terugzetten mag? Dan een korte omschrijving erbij ("een backup"). */
    void bezig(java.util.List<String> wat) { }
}
