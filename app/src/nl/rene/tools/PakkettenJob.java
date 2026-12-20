package nl.rene.tools;

import nl.rene.kern.Regio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

/**
 * Pakketten op de achtergrond: zendingen nakijken als ze aan de beurt zijn (vaker als de bezorger onderweg is of het
 * bezorgmoment vandaag is) en, als Rene het aanzette, Gmail doorzoeken. Daarna gaan nieuwe momenten via Signalen als melding.
 */
public class PakkettenJob extends JobService {
    static final int JOB_ID = 4861;

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (Modules.taakUit(this, params, "pakketten")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        final Context ctx = getApplicationContext();
        if (!App.unlocked(ctx)) return false;
        laatste = System.currentTimeMillis();
        new Thread(() -> {
            try { ronde(ctx); }
            catch (Throwable ignored) { }
            finally {
                jobFinished(params, false);
                App.plannen(() -> schedule(ctx));
            }
        }, "pakketten-job").start();
        return true;
    }

    /** Eén ronde: de mail (als die aan de beurt is), dan wie aan de beurt is, dan melden. */
    static void ronde(Context c) {
        try {
            JSONObject d = Pakketten.lees(c);
            if (d == null) return;
            if (PakketMail.aanDeBeurt(d) <= System.currentTimeMillis() && PakketMail.kan(c)) {
                try { PakketMail.zoek(c); } catch (Throwable ignored) { }
            }
            Pakketten.bijwerken(c, "", false);
            Pakketten.meldNu(c);
        } catch (Throwable e) {
            App.log(c, "PAKKET", "ronde mislukt: " + e.getClass().getSimpleName());
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }

    private static volatile long laatste;

    /** Plannen (veilig om vaker te doen). */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JSONObject d = Pakketten.lees(c);
        long nu = System.currentTimeMillis();
        long op = d == null ? Long.MAX_VALUE : Math.min(Pakketten.volgende(d, nu, Regio.zone(c)), PakketMail.kan(c) ? PakketMail.aanDeBeurt(d) : Long.MAX_VALUE);
        if (op == Long.MAX_VALUE) { js.cancel(JOB_ID); return; }
        op = Math.max(op, laatste + 10 * Pakketten.MIN); // nooit in een lus: na een ronde minstens tien minuten rust
        long wacht = Math.max(0, op - nu);
        JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, PakkettenJob.class))
                .setMinimumLatency(wacht).setOverrideDeadline(wacht + 30 * Pakketten.MIN)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
        if (Build.VERSION.SDK_INT >= 26) b.setRequiresBatteryNotLow(true);
        js.schedule(b.build());
    }
}
