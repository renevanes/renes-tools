package nl.rene.tools;

import android.content.Context;

/** Haken van de WhatsApp-backup in de basis ({@link ModuleHaak}). */
final class WaBackupHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { WaBackupJob.ensureScheduled(c); }

    @Override void bezig(java.util.List<String> wat) { if (WaBackup.busy) wat.add("de WhatsApp-backup"); }
}
