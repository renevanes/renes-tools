package nl.rene.tools;

import android.content.Context;

/** Haken van Agenda in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class AgendaHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) AgendaSyncJob.schedule(c); } // vangt zelf alles af
}
