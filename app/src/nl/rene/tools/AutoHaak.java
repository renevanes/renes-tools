package nl.rene.tools;

import android.content.Context;

/** Haken van Automatiseringen in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class AutoHaak extends ModuleHaak {
    @Override void wekkers(Context c) {
        if (play(c)) return;
        Auto.armPlaces(c, true);
        AutoActions.armTimes(c);
        AutoActions.armCharge(c);
    }

    /** Niet de plekken: Auto.armPlaces wist dan of je binnen of buiten bent. */
    @Override void tijdzone(Context c) { if (!play(c)) AutoActions.armTimes(c); }
}
