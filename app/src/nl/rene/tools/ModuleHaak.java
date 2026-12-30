package nl.rene.tools;

import nl.rene.kern.Updater;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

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

    /** Alle appgegevens zijn net teruggezet, nog vóór er iets gepland wordt: toestand van deze installatie die niet meer klopt weg. */
    void teruggezet(Context c) throws Exception { }

    /** Na het aan- of uitzetten van een toepassing: wat zonder taak blijft lopen aan- of uitzetten. */
    void naWissel(Context c) throws Exception { }

    /** Een losse app ({@link Solo}) van een tool met een eigen venster in plaats van een scherm in de interface: dat venster
     *  openen en true geven; de losse app zelf sluit dan meteen, zonder iets te laten zien. False = een gewone losse app. */
    boolean losVenster(android.app.Activity a, String tool) { return false; }

    /** Loopt er iets wat niet tegelijk met terugzetten mag? Dan een korte omschrijving erbij ("een backup"). */
    void bezig(java.util.List<String> wat) { }

    /** Laat Tools hier zelf iets anders horen (voorlezen, een opname)? Daar pauzeert de speler altijd voor (DoorBellen). */
    boolean klinkt() { return false; }

    /** Luistert dit onderdeel nu zelf mee met de microfoon? Dan de tekst voor wie hem ook wil gebruiken, anders null. */
    String microfoonBezet() { return null; }

    /** De zender (JSON) die de radio nu speelt, of null. */
    String zenderNu() { return null; }

    /** Een kluisdocument met een koppeling (soort, bijv. "factuur") is verwijderd. */
    void kluisWeg(Context c, String soort, String id) throws Exception { }

    /** Er wordt een ID-kopie gemaakt: wie hem wil gebruiken geeft hier wat er met de bestandsnaam moet gebeuren als hij klaar is, anders null. */
    java.util.function.Consumer<String> idKopieKomt() { return null; }

    /** Het venster van de app gaat dicht (niet bij draaien, niet bij een losse app): wat zonder app niet door moet lopen. */
    void appDicht(Context c) { }

    /** Is een website-venster van deze toepassing bezig, met een inlog die moet blijven? Dan blijven de sessiecookies staan. */
    boolean websiteBezig() { return false; }

    /** Na een bezoek aan de bank ({@link BankVenster}): alle sessiecookies weg, op de eigen inlog van deze toepassing na, maar
     *  nooit iets terugzetten van {@code sites} (de bank). True = gedaan; doet niemand het, dan gaat alles weg. */
    boolean sessiesWissen(Context c, android.webkit.CookieManager cm, java.util.Collection<String> sites) { return false; }

    /** Dagelijks onderhoud ({@link Care}): wat eens per dag, week of maand moet gebeuren (kijkt zelf of het aan de beurt is). */
    void dagelijks(Context c) throws Exception { }

    /** "Sinds gisteravond" op het startscherm ({@link Care#overnight}): wat er na {@code sinds} gebeurde, in {@code o}. */
    void sindsGezien(Context c, long sinds, JSONObject o) throws Exception { }

    /** Toestemmingen en instellingen van Android die na terugzetten niet terugkomen ({@link Herstel#perms}): id → aan. */
    void toestemmingen(Context c, JSONObject o) throws Exception { }

    /** Grote modellen die er nu zijn, onder een eigen sleutel in {@code m} (gaat mee in een backup, zie {@link Herstel}). */
    void modellen(Context c, JSONObject m) throws Exception { }

    /** Na terugzetten: de modellen van deze haak in {@code m} die er nog niet zijn opnieuw ophalen. Daarna staat in {@code m}
     *  alleen wat nog moet komen; een fout bij het starten gaat naar {@code o} ("modelErr"). */
    void modellenHervatten(Context c, JSONObject m, JSONObject o) throws Exception { }

    /** De namen van de modellen van deze haak in {@code m} (het lijstje na terugzetten); geeft hun grootte samen. */
    long modellenNamen(JSONObject m, JSONArray namen) throws Exception { return 0; }

    /** Een melding van een andere app (alleen met meldingentoegang; ook wat er al stond toen de toegang begon). Loopt op de draad
     *  van {@link HistoryListener}: kort houden. */
    void melding(Context c, android.service.notification.StatusBarNotification sbn) throws Exception { }

    /** Wil deze toepassing de meldingen van deze app zien ({@link #melding})? Zonder dit komt er geen enkele melding langs. */
    boolean wilMelding(String pakket) { return false; }

    /** De WhatsApp-chats uit de backup zijn net opnieuw leesbaar gemaakt ({@link WaChats#makeReadable}). */
    void chatsLeesbaar(Context c) throws Exception { }

    /** Wat een bron van Signalen van deze toepassing nu te melden heeft; null = deze soort is niet van deze toepassing. */
    java.util.List<JSONObject> signalen(Context c, JSONObject bron, long nu) throws Exception { return null; }

    /** Waarom modellen nu niet gedownload worden (Alleen via wifi, geen netwerk), of null. */
    String modellenWacht(Context c) throws Exception { return null; }
}
