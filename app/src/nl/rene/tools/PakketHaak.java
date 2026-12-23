package nl.rene.tools;

import android.content.Context;

/** Haken van Pakketten in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class PakketHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) PakkettenJob.schedule(c); }

    @Override void tijdzone(Context c) { if (!play(c)) PakkettenJob.schedule(c); }
}
