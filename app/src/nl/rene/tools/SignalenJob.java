package nl.rene.tools;

import nl.rene.kern.Regio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Build;

import org.json.JSONArray;

/**
 * Signalen op de achtergrond: bronnen nalopen als ze aan de beurt zijn (per bron elk uur tot elke week, standaard alleen
 * via wifi) en melden op het goede moment (na de stille uren, het dagoverzicht, een herinnering voor later).
 */
public class SignalenJob extends JobService {

    static final int JOB_ID = 4801, JOB_NET = 4802, JOB_WIFI = 4803, JOB_MELD = 4804;

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (Modules.taakUit(this, params, "signalen")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        final Context ctx = getApplicationContext();
        if (!App.unlocked(ctx)) return false;
        final int job = params.getJobId();
        new Thread(() -> {
            try {
                // zonder internet (de taak loopt dan door zijn uiterste tijd) alleen de bronnen uit Tools zelf: dat is geen fout van een website
                boolean net = job != JOB_MELD && online(ctx);
                if (job != JOB_MELD) laatste = System.currentTimeMillis(); else laatsteLokaal = System.currentTimeMillis();
                if (!SignalenScan.BEZIG.get()) SignalenScan.scan(ctx, "", true, net, net && !metered(ctx));
                SignalenScan.meld(ctx);
            } catch (Throwable ignored) { }
            finally {
                jobFinished(params, false);
                App.plannen(() -> schedule(ctx));
            }
        }, "signalen-scan").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }

    /** Wanneer een taak voor het laatst ging nakijken: daarna minstens een kwartier rust, wat er ook gebeurde. */
    private static volatile long laatste, laatsteLokaal;
    static final long RUST = 15 * 60_000L;

    @SuppressWarnings("deprecation")
    private static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return false; }
    }

    private static boolean metered(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm == null || cm.isActiveNetworkMetered();
        } catch (Throwable t) { return true; }
    }

    static boolean nodig(Context c) { return nodig(c, Signalen.bronnen(c), Signalen.items(c)); }

    /** Zoals {@link #nodig(Context)}, met bronnen en items die al gelezen zijn (items.json kan groot zijn: één keer lezen). */
    static boolean nodig(Context c, JSONArray l, JSONArray items) {
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i) != null && l.optJSONObject(i).optBoolean("aan", true)) return true;
        return items != null && Signalen.volgendeMelding(items, Signalen.perId(l), Signalen.instellingen(c), Signalen.overzichtDag(c), System.currentTimeMillis(), Regio.zone(c)) != Long.MAX_VALUE;
    }

    private static void plan(JobScheduler js, Context c, int id, long op, long nu, int net) {
        if (op == Long.MAX_VALUE) { js.cancel(id); return; }
        // nooit in een lus: ook niet als er intussen met de hand wordt nagekeken
        op = id != JOB_MELD ? Math.max(op, laatste + RUST) : Math.max(op, laatsteLokaal + 60_000L);
        long wacht = Math.max(0, op - nu);
        JobInfo.Builder b = new JobInfo.Builder(id, new ComponentName(c, SignalenJob.class))
                .setMinimumLatency(wacht).setOverrideDeadline(wacht + (id == JOB_MELD ? 15 * 60_000L : 6 * 3_600_000L))
                .setRequiredNetworkType(net).setPersisted(true);
        if (id != JOB_MELD && Build.VERSION.SDK_INT >= 26) b.setRequiresBatteryNotLow(true);
        js.schedule(b.build());
    }

    /** Plannen (niet aanroepen terwijl een van deze taken loopt). Elke dag ook een controle die gemiste momenten inhaalt. */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        // bronnen en items één keer lezen (items.json kan honderden berichten met tekst bevatten)
        JSONArray bronnen = Signalen.bronnen(c), items = Signalen.items(c);
        if (!nodig(c, bronnen, items)) { js.cancel(JOB_ID); js.cancel(JOB_NET); js.cancel(JOB_WIFI); js.cancel(JOB_MELD); return; }
        long nu = System.currentTimeMillis();
        long[] v = Signalen.toestandBestand(c) == null || items == null ? new long[]{Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE} // niet bij te houden: niet blijven proberen
                : Signalen.volgendeScan(bronnen, Signalen.toestand(c), nu);
        plan(js, c, JOB_NET, v[0], nu, JobInfo.NETWORK_TYPE_ANY);
        plan(js, c, JOB_WIFI, v[1], nu, JobInfo.NETWORK_TYPE_UNMETERED);
        // de taak zonder internet: het moment van melden, of een bron uit Tools zelf (Agenda, Facturen, Notities, taken) die aan de beurt is
        long meld = items == null ? Long.MAX_VALUE : Signalen.volgendeMelding(items, Signalen.perId(bronnen), Signalen.instellingen(c), Signalen.overzichtDag(c), nu, Regio.zone(c));
        // liep de taak net en is een bron uit Tools nog steeds aan de beurt (de toestand kon niet bewaard worden), dan eerst een kwartier rust
        long lokaal = v[2] <= nu ? Math.max(v[2], laatsteLokaal + RUST) : v[2];
        plan(js, c, JOB_MELD, Math.min(meld, lokaal), nu, JobInfo.NETWORK_TYPE_NONE);
        if (js.getPendingJob(JOB_ID) != null) return;
        JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, SignalenJob.class))
                .setPeriodic(86_400_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
        if (Build.VERSION.SDK_INT >= 26) b.setRequiresBatteryNotLow(true);
        js.schedule(b.build());
    }
}
