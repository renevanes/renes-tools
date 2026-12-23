package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van de speler in de basis ({@link ModuleHaak}). */
final class SpelerHaak extends ModuleHaak {
    /** De zwevende speler tekent boven andere apps. */
    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("overlay", FloatPlayer.allowed(c)); }
}
