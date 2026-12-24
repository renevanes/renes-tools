package nl.rene.tools;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Vanzelf downloaden van podcast-afleveringen en meldingen bij nieuwe afleveringen: zo vaak als Rene kiest
 * (PodcastDownloads.bijwerkenUur, standaard elke 6 uur) de gevolgde podcasts bijwerken (Podcasts.refreshAll meldt wat
 * nieuw is), wat te oud is weer verwijderen en de afleveringen van de gekozen periode downloaden (met "alleen via wifi"
 * alleen op wifi).
 */
public class PodcastDownloadJob extends JobService {

    static final int JOB_ID = 4311;

    static boolean nodig(Context c) { return PodcastDownloads.anyAuto(c) || PodcastEigen.meldingErgens(PodcastOverslaan.lees(c)); }

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (Modules.taakUit(this, params, "podcasts")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        final Context ctx = getApplicationContext();
        if (!App.unlocked(ctx) || !nodig(ctx)) return false;
        new Thread(() -> {
            Afsluiting.loopt("PodcastDownloadJob", true);
            try {
                Podcasts.refreshAll(ctx);
                PodcastDownloads.autoQueue(ctx);
            } catch (Throwable t) { App.log(ctx, "PODCAST", "vanzelf downloaden: " + t); }
            Afsluiting.loopt("PodcastDownloadJob", false);
            jobFinished(params, false);
        }, "podcast-auto-dl").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return false; } // de volgende keer weer

    /** Plannen (of weghalen): alleen als er een podcast is met "vanzelf downloaden" of een melding bij nieuwe afleveringen. */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!nodig(c)) { js.cancel(JOB_ID); return; }
        int net = PodcastDownloads.wifiOnly(c) ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY;
        long periode = PodcastDownloads.bijwerkenUur(c) * 3_600_000L;
        JobInfo cur = js.getPendingJob(JOB_ID);
        if (cur != null && cur.getIntervalMillis() == periode && cur.getNetworkType() == net) return;
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, PodcastDownloadJob.class))
                .setPeriodic(periode)
                .setRequiredNetworkType(net)
                .setPersisted(true)
                .build());
    }
}
