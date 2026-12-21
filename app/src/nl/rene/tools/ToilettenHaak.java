package nl.rene.tools;

import android.content.Context;

/** Haken van Toiletten en douches in de basis ({@link ModuleHaak}). */
final class ToilettenHaak extends ModuleHaak {
    @Override void tijdzone(Context c) { if (!play(c)) ToilettenJob.schedule(c); }

    @Override void naWissel(Context c) { ToilettenJob.schedule(c); }
}
