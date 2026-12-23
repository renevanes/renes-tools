package nl.rene.tools;

import android.content.Context;

/** Haken van Signalen in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class SignalenHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) SignalenJob.schedule(c); } // ook na een herstart of het terugzetten van een backup

    @Override void tijdzone(Context c) { if (!play(c)) SignalenJob.schedule(c); }
}
