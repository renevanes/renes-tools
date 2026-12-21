package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van de Telefoon-skin in de basis ({@link ModuleHaak}). */
final class HomeHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { HomeWidgets.refresh(c, HomeWidgets.Overview.class); }

    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("home", Launcher.isDefaultHome(c)); }
}
