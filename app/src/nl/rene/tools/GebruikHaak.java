package nl.rene.tools;

import android.content.Context;

/** Haken van Gebruik in de basis ({@link ModuleHaak}). */
final class GebruikHaak extends ModuleHaak {
    /** Uit: houdt niets meer bij; aan: meteen weer (start doet niets als het al loopt of uit staat). */
    @Override void naWissel(Context c) { if (!Modules.aan(c, id)) GebruikLive.stop(); else GebruikLive.start(c); }
}
