package nl.rene.tools;

import android.content.Context;

/** Haken van Contacten in de basis ({@link ModuleHaak}). */
final class ContactsHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { ContactsJob.ensureScheduled(c); }
}
