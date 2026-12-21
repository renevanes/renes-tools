package nl.rene.tools;

import android.content.Context;

/** Haken van Bestanden in de basis ({@link ModuleHaak}). */
final class BestandenHaak extends ModuleHaak {
    /** Elke dag: wat lang genoeg in de prullenbak lag, gaat weg. */
    @Override void dagelijks(Context c) {
        if (!Modules.aan(c, id)) return;
        try { BestandenBridge.opruimen(c); } catch (Throwable t) { App.log(c, "BESTANDEN", "prullenbak opruimen mislukt (" + t.getClass().getSimpleName() + ")"); }
    }
}
