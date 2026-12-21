package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van Alles back-uppen in de basis ({@link ModuleHaak}). */
final class AllBackupHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { AllBackupJob.schedule(c, 0); }

    @Override void bezig(java.util.List<String> wat) { if (AllBackup.busy) wat.add("een backup"); }

    /** Elke maand de backup-controle met een proef-terugzetten, met een melding van de uitkomst. */
    @Override void dagelijks(Context c) {
        if (!Modules.aan(c, id)) return;
        if (System.currentTimeMillis() - Care.prefs(c).getLong("checkAt", 0) <= 30 * Care.DAY) return;
        if (DoelMap.destUri(c) == null || AllBackup.running.get()) return;
        JSONObject r = BackupControle.backupCheck(c);
        String title = r.optBoolean("ok") ? "Backup-controle: alles in orde ✓" : "Backup-controle: er is iets mis";
        Care.notify(c, 4312, title, r.optString("summary"), "backup");
    }

    /** De laatste volledige backup, als die na {@code sinds} was: wanneer, en hoeveel onderdelen mislukten. */
    @Override void sindsGezien(Context c, long sinds, JSONObject o) throws Exception {
        String last = AllBackup.prefs(c).getString("last", null);
        if (last == null) return;
        JSONObject l = new JSONObject(last);
        if (l.optLong("t") <= sinds) return;
        int failed = 0;
        java.util.Iterator<String> it = l.keys();
        while (it.hasNext()) { JSONObject r = l.optJSONObject(it.next()); if (r != null && r.has("ok") && !r.optBoolean("ok")) failed++; }
        o.put("backup", new JSONObject().put("t", l.optLong("t")).put("failed", failed));
    }
}
