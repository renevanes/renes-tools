package nl.rene.tools;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.UserManager;

public final class BitwardenSyncJob extends JobService {
    private static final int ID = 7317;
    private volatile JobParameters running;

    static boolean schedule(Context c, boolean enabled) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler == null) return false;
        if (!enabled) { scheduler.cancel(ID); return true; }
        JobInfo existing = scheduler.getPendingJob(ID);
        if (existing != null && existing.isPeriodic()) return true;
        return scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(c, BitwardenSyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(60 * 60_000L).setPersisted(true).build()) == JobScheduler.RESULT_SUCCESS;
    }

    @Override public boolean onStartJob(JobParameters args) {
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
