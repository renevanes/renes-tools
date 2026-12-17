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

    /**
     * Kan het op deze telefoon? Pas vanaf Android 13 houdt Tools "recente apps" los van FLAG_SECURE afgeschermd
     * (setRecentsScreenshotEnabled); daarvoor zou toestaan ook de miniatuur in recente apps leesbaar maken.
     */
    static boolean kan(int sdk) { return sdk >= 33; }

    /** Mag Rene op dit onderdeel een schermafbeelding maken? Standaard niet, en nooit vóór Android 13. */
    static boolean mag(Context c, String soort) {
        if (c == null || !bekend(soort) || !kan(android.os.Build.VERSION.SDK_INT)) return false;
        try { return p(c).getBoolean(soort, false); } catch (Throwable e) { return false; }
    }

    static boolean zet(Context c, String soort, boolean aan) {
        if (c == null || !bekend(soort) || (aan && !kan(android.os.Build.VERSION.SDK_INT))) return false;
        p(c).edit().putBoolean(soort, aan).apply();
        App.log(c, "SCHERMAFDRUK", soort + ": " + (aan ? "toegestaan" : "afgeschermd"));
        return true;
    }

    /**
     * Moet het venster FLAG_SECURE krijgen? bank/id/master = dat gevoelige scherm is in beeld, mag* = toegestaan,
     * slot = app-slot of een tool op slot (vóór Android 13 alleen af te schermen met FLAG_SECURE).
     */
    static boolean blokkeer(int sdk, boolean slot, boolean bank, boolean magBank, boolean id, boolean magId, boolean master, boolean magMaster) {
        boolean toe = kan(sdk);
        return (bank && !(toe && magBank)) || (id && !(toe && magId)) || (master && !(toe && magMaster)) || (sdk < 33 && slot);
    }

    static String json(Context c) {
        JSONObject o = new JSONObject();
        try { o.put("kan", kan(android.os.Build.VERSION.SDK_INT)); for (String s : SOORTEN) o.put(s, mag(c, s)); } catch (Exception ignored) { }
        return o.toString();
    }
}
