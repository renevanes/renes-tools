package nl.rene.tools;

import android.content.Context;

/** Haken van de Wachtwoordkluis in de basis ({@link ModuleHaak}): de Bitwarden-kopie bijwerken. */
final class WachtwoordHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) throws Exception {
        if (naHerstel) { if (Modules.aan(c, id)) BitwardenSyncJob.naHerstart(c); } // plant en haalt meteen op
        else if (BitwardenLocal.status(c).optBoolean("auto")) BitwardenSyncJob.schedule(c, true);
    }
}
