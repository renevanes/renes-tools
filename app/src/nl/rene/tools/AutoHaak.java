package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Haken van Automatiseringen in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class AutoHaak extends ModuleHaak {
    @Override void wekkers(Context c) {
        if (play(c)) return;
        Auto.armPlaces(c, true);
        AutoActions.armTimes(c);
        AutoActions.armCharge(c);
    }

    /** Niet de plekken: Auto.armPlaces wist dan of je binnen of buiten bent. */
    @Override void tijdzone(Context c) { if (!play(c)) AutoActions.armTimes(c); }

    /** Wat de automatiseringen na {@code sinds} deden (hooguit 4, uit hun logboek). */
    @Override void sindsGezien(Context c, long sinds, JSONObject o) throws Exception {
        JSONArray auto = new JSONArray(), log = new JSONArray(Auto.prefs(c).getString("log", "[]"));
        for (int i = 0; i < log.length() && auto.length() < 4; i++) {
            JSONObject e = log.optJSONObject(i);
            if (e != null && e.optLong("t") > sinds) auto.put(e);
        }
        o.put("auto", auto);
    }

    /** Toegankelijkheid: automatiseringen die tikken in andere apps. */
    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("a11y", AutoA11y.enabled(c)); }
}
