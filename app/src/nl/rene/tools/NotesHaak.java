package nl.rene.tools;

import android.content.Context;
import android.content.Intent;

/** Haken van Notities in de basis ({@link ModuleHaak}): herinneringen. */
final class NotesHaak extends ModuleHaak {
    @Override boolean wekker(Context c, Intent i, String a, Achtergrond op) {
        if (Reminders.ACTION.equals(a)) { if (Modules.aan(c, id)) Reminders.fire(c, i.getStringExtra("id")); return true; }
        if (Reminders.ACTION_SNOOZE.equals(a) || Reminders.ACTION_DONE.equals(a)) { Reminders.onAction(c, i); return true; }
        return false;
    }

    @Override void wekkers(Context c) { Reminders.rearm(c); }
}
