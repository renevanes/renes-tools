package nl.rene.tools;

import android.content.Context;
import android.content.Intent;

/** Haken van Check-in in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class CheckinHaak extends ModuleHaak {
    @Override boolean wekker(Context c, Intent i, String a, Achtergrond op) {
        if (!CheckinNotify.ACTION.equals(a) && !CheckinNotify.ACTION_ANSWER.equals(a)) return false;
        if (play(c)) return true;
        // Check-in leest en schrijft bestanden: niet op de hoofdthread
        op.op("checkin", () -> {
            try { if (CheckinNotify.ACTION.equals(a)) { if (Modules.aan(c, id)) CheckinNotify.fire(c); } else CheckinNotify.onAnswer(c, i); }
            catch (Throwable e) { App.log(c, "CHECKIN", "ontvanger: " + AppData.safeMsg(e, "fout")); }
        });
        return true;
    }

    @Override void wekkers(Context c) { if (!play(c)) CheckinNotify.arm(c); }

    @Override void tijdzone(Context c) { if (!play(c)) CheckinNotify.arm(c); }
}
