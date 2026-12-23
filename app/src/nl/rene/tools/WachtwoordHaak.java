package nl.rene.tools;

import android.content.Context;

/** Haken van de Wachtwoordkluis en de Authenticator in de basis ({@link ModuleHaak}): de Bitwarden-kopie en het herstelbestand bijwerken. */
final class WachtwoordHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) throws Exception {
        if (naHerstel) WachtwoordHerstelMap.naTerugzetten(c); // vóór de eerste keer bewaren
        if (naHerstel) { if (Modules.aan(c, id)) BitwardenSyncJob.naHerstart(c); } // plant en haalt meteen op
        else if (BitwardenLocal.status(c).optBoolean("auto")) BitwardenSyncJob.schedule(c, true);
    }

    @Override void dagelijks(Context c) { if (Modules.aan(c, id)) WachtwoordHerstelMap.dagelijks(c); }
}
