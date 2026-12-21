package nl.rene.tools;

import android.content.Context;

/** Haken van Alles back-uppen in de basis ({@link ModuleHaak}). */
final class AllBackupHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { AllBackupJob.schedule(c, 0); }

    @Override void bezig(java.util.List<String> wat) { if (AllBackup.busy) wat.add("een backup"); }
}
