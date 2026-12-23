package nl.rene.tools;

import android.content.Context;

/** Haken van Locatie kiezen in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class MockLocHaak extends ModuleHaak {
    /** Na een update of herstart geen gekozen plek laten hangen. */
    @Override void wekkers(Context c) { if (!play(c)) MockLoc.cleanupIfStale(c); }
}
