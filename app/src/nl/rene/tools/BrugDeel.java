package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONObject;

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
}
