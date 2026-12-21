package nl.rene.tools;

import android.content.Context;

/** Haken van de Telefoon-skin in de basis ({@link ModuleHaak}). */
final class HomeHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { HomeWidgets.refresh(c, HomeWidgets.Overview.class); }
}
