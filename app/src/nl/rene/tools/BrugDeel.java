package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Een deel van de brug naar de interface: de functies met {@code @JavascriptInterface} van één onderdeel. Het moduleblad
 * noemt de klasse bij {@code "brug"}; {@code tools/modules-brug.py} maakt bij het bouwen uit alle delen samen
 * {@code ModuleBrug}, het ene object dat de interface als {@code Android} ziet. Een deel kent de andere delen dus niet:
 * wat ze samen gebruiken staat in een gewone klasse (of is een statische functie), niet in een ander deel.
 */
abstract class BrugDeel {
    final MainActivity a;
    final Context ctx;

    BrugDeel(MainActivity act) { a = act; ctx = act.getApplicationContext(); }

    /** Het antwoord bij een fout: {"error": melding}. */
    static String errJson(Exception e) {
        try { return new JSONObject().put("error", String.valueOf(e.getMessage())).toString(); } catch (Exception x) { return "{}"; }
    }

    /**
     * Een ID-kopie of formulier met gegevens uit Stamgegevens alleen maken terwijl de app in beeld is (bij de aanroep en nu):
     * tijdens het kiezen van een kaartfoto is de sessie nog even open, maar dan mag er niets met die gegevens gebeuren.
     */
    void masterVoor(boolean bijAanroep) throws MasterError {
        if (!bijAanroep || !a.masterForeground) throw new MasterError(Taal.T("Ontgrendel de stamgegevens opnieuw"));
    }

    /** Een voorbeeld met gegevens uit Stamgegevens: alleen zolang die open zijn. */
    void masterOpen() throws MasterError {
        if (!a.masterSession.isOpen()) throw new MasterError(Taal.T("Ontgrendel de stamgegevens opnieuw"));
    }

    /** Een fout van Stamgegevens zelf: die melding is voor Rene bedoeld en mag in beeld. */
    static boolean masterFout(Throwable e) { return e instanceof MasterError; }

    /** De uitkomst van een scherm dat dit deel opende (startActivityForResult). True = die code is van dit deel. */
    boolean resultaat(int req, int res, Intent data) { return false; }

    /** Het antwoord op een toestemming; elk deel krijgt elke code. ja = de eerste (of enige) gevraagde toestemming is gegeven. */
    void toestemming(int req, boolean ja) { }

    /**
     * De code van de bestandskiezer met deze naam, of -1 als hij niet van dit deel is: de kiezers die een bestand uit de app zelf
     * mogen krijgen (Bron). Wens van Rene: overal dezelfde keuze, ook bij Stamgegevens (kaartfoto's en ID-bewijs uit een document)
     * en de handtekening; niet bij Bankzaken en back-ups.
     */
    int kiezer(String naam) { return -1; }

    /** Het gekozen bestand of de gekozen map; null = weggetikt. */
    static Uri gekozen(int res, Intent data) { return res == Activity.RESULT_OK && data != null ? data.getData() : null; }

    /** Alle gekozen bestanden (een of meer); leeg = weggetikt. */
    static ArrayList<Uri> alleGekozen(int res, Intent data) {
        ArrayList<Uri> l = new ArrayList<>();
        if (res != Activity.RESULT_OK || data == null) return l;
        if (data.getClipData() == null) { if (data.getData() != null) l.add(data.getData()); return l; }
        for (int i = 0; i < data.getClipData().getItemCount(); i++) { Uri u = data.getClipData().getItemAt(i).getUri(); if (u != null) l.add(u); }
        return l;
    }

    /** Het antwoord op de vraag om de camera: de pagina mag hem nu gebruiken (of niet). */
    void camera(String functie, boolean mag) { a.camAllowed = mag; a.js(functie, mag ? "true" : "false"); }
}
