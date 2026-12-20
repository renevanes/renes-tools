package nl.rene.tools;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.UserManager;

/** Haalt Bitwarden Cloud op de achtergrond op, zo vaak als Rene kiest (WachtwoordInstellingen: hoe vaak, alleen via wifi). */
public final class BitwardenSyncJob extends JobService {
    private static final int ID = 7317;
    private volatile JobParameters running;

    static boolean schedule(Context c, boolean enabled) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler == null) return false;
        if (!enabled) { scheduler.cancel(ID); return true; }
        long elke = WachtwoordInstellingen.bwMin(c) * 60_000L;
        int net = WachtwoordInstellingen.bwWifi(c) ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY;
        JobInfo existing = scheduler.getPendingJob(ID);
        // Al zo gepland: laten staan (opnieuw plannen zet de klok terug).
        if (existing != null && existing.isPeriodic() && existing.getIntervalMillis() == elke && existing.getNetworkType() == net) return true;
        return scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(c, BitwardenSyncJob.class))
                .setRequiredNetworkType(net)
                .setPeriodic(elke).setPersisted(true).build()) == JobScheduler.RESULT_SUCCESS;
    }

    /** Na het terugzetten van een back-up: weer plannen als de koppeling vanzelf ophaalt, en meteen één keer ophalen. */
    static void naHerstart(Context c) {
        try {
            if (!BitwardenLocal.status(c).optBoolean("auto")) return;
            schedule(c, true);
            new Thread(App.veilig(() -> {
                try { BitwardenLocal.sync(c, true, () -> true); } catch (Exception ignored) { /* de volgende keer weer */ }
            }), "bitwarden-herstel").start();
        } catch (Throwable ignored) { /* de koppeling staat er niet of is niet te lezen */ }
    }

    @Override public boolean onStartJob(JobParameters args) {
        if (Modules.taakUit(this, args, "wachtwoordkluis")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        UserManager user = getSystemService(UserManager.class);
        if (user != null && !user.isUserUnlocked()) return false;
        Context c = getApplicationContext();
        if (!BitwardenLocal.deviceSecure(c)) { schedule(c, false); return false; }
        running = args;
        new Thread(() -> {
            try { BitwardenLocal.sync(c, true, () -> running == args); } catch (Throwable ignored) { /* Laatste goede kopie bewaren. */ }
            finally {
                if (running == args) { running = null; jobFinished(args, false); }
            }
        }, "bitwarden-sync").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters args) {
        if (running == args) running = null;
        return false;
    }
}
