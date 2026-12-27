package nl.rene.tools;

import android.app.Activity;
import android.content.Context;
import android.os.Build;

/** Haken van de Wachtwoordkluis en de Authenticator in de basis ({@link ModuleHaak}): de Bitwarden-kopie en het herstelbestand bijwerken. */
final class WachtwoordHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) throws Exception {
        if (naHerstel) { if (Modules.aan(c, id)) BitwardenSyncJob.naHerstart(c); } // plant en haalt meteen op
        else if (BitwardenLocal.status(c).optBoolean("auto")) BitwardenSyncJob.schedule(c, true);
    }

    /** De losse apps Wachtwoordkluis en Authenticator: meteen de wachtwoordmanager, zonder scherm van Tools ervoor of eronder. */
    @Override boolean losVenster(Activity a, String tool) {
        boolean auth = "authenticator".equals(tool);
        if (!auth && !"wachtwoordkluis".equals(tool)) return false;
        if (Build.VERSION.SDK_INT < 26 || !PlayPolicy.allows(a, "wachtwoordkluis") || !Modules.aan(a, id)) return false;
        WachtwoordenActivity.openLos(a, auth);
        return true;
    }

    @Override void teruggezet(Context c) { WachtwoordHerstelMap.naTerugzetten(c); }

    @Override void dagelijks(Context c) { if (Modules.aan(c, id)) WachtwoordHerstelMap.dagelijks(c); }
}
