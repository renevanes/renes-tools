package nl.rene.tools;

import android.content.Context;
import android.content.Intent;

/** Haken van Auto redial in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class RedialHaak extends ModuleHaak {
    @Override boolean wekker(Context c, Intent i, String a, Achtergrond op) {
        if (!RedialPlan.ACTION.equals(a)) return false;
        if (!play(c) && Modules.aan(c, id)) RedialPlan.fire(c);
        return true;
    }

    @Override void wekkers(Context c) { if (!play(c)) RedialPlan.arm(c); }

    @Override void tijdzone(Context c) { if (!play(c)) RedialPlan.arm(c); }
}
