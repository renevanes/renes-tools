package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * Schermafbeeldingen toestaan op de gevoelige schermen (wens van Rene, 17-12-2026: "sta screenshot maken toe,
 * configureerbaar"). Standaard staat Android ze daar niet toe (FLAG_SECURE, MainActivity.applySecure). Per onderdeel kan
 * Rene ze toestaan; "recente apps" blijft altijd afgeschermd. Instellingenbestand {@link #PREFS} gaat mee in backups.
 */
final class Schermafdruk {
    static final String PREFS = "schermafdruk";
    /** De onderdelen met een eigen keuze: ID-kopie afschermen, Stamgegevens en Bankzaken. */
    static final String[] SOORTEN = {"idkopie", "stamgegevens", "bank"};

    private Schermafdruk() { }

    static boolean bekend(String soort) {
        for (String s : SOORTEN) if (s.equals(soort)) return true;
        return false;
    }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Mag Rene op dit onderdeel een schermafbeelding maken? Standaard niet. */
    static boolean mag(Context c, String soort) {
        if (c == null || !bekend(soort)) return false;
        try { return p(c).getBoolean(soort, false); } catch (Throwable e) { return false; }
    }

    static boolean zet(Context c, String soort, boolean aan) {
        if (c == null || !bekend(soort)) return false;
        p(c).edit().putBoolean(soort, aan).apply();
        App.log(c, "SCHERMAFDRUK", soort + ": " + (aan ? "toegestaan" : "afgeschermd"));
        return true;
    }

    /**
     * Moet het venster FLAG_SECURE krijgen? bank/id/master = dat gevoelige scherm is in beeld, mag* = toegestaan.
     */
    static boolean blokkeer(boolean bank, boolean magBank, boolean id, boolean magId, boolean master, boolean magMaster) {
        return (bank && !magBank) || (id && !magId) || (master && !magMaster);
    }

    static String json(Context c) {
        JSONObject o = new JSONObject();
        try { for (String s : SOORTEN) o.put(s, mag(c, s)); } catch (Exception ignored) { }
        return o.toString();
    }
}
