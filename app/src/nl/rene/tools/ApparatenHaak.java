package nl.rene.tools;

import android.content.Context;

/** Haken van Apparaten in de basis ({@link ModuleHaak}). */
final class ApparatenHaak extends ModuleHaak {
    @Override void naWissel(Context c) { ApparatenJob.ensure(c, false); }
}
