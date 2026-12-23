package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van de Meldingsgeschiedenis in de basis ({@link ModuleHaak}). */
final class MeldingenHaak extends ModuleHaak {
    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("history", NotificationHistory.allowed(c)); }
}
