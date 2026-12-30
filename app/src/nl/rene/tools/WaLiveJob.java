package nl.rene.tools;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.BatteryManager;

import org.json.JSONObject;

/** WhatsApp-assistent op de achtergrond: een paar minuten na nieuwe berichten de chats laten lezen door het taalmodel op de telefoon. */
public class WaLiveJob extends JobService {
    static final int JOB_ID = 4871;
    /** Zuinig met een bijna lege accu: onder dit percentage (en niet aan de lader) wacht de analyse. */
    static final int ACCU = 20;

    /** Loopt de taak nu? Dan niet opnieuw plannen (dat stopt hem); aan het eind kijkt hij zelf wat er nog ligt. */
    private static volatile boolean loopt;

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (Modules.taakUit(this, params, "walive")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        final Context ctx = getApplicationContext();
        if (!App.unlocked(ctx) || !WaLive.aan(ctx) || bundel(ctx) == 0) return false;
        loopt = true;
        new Thread(App.veilig(() -> {
            long straks = -1;
            try {
                if (zuinig(ctx)) straks = 30;
                else {
                    JSONObject r = WaLiveAi.ronde(ctx, "", false);
                    // gestopt omdat Rene het model zelf gebruikt, of er wachten er nog: straks verder
                    if (r.optBoolean("bezet") || r.optBoolean("bezig")) straks = 3; else if (r.optInt("fouten") > 0 && r.optInt("gedaan") == 0) straks = r.optInt("over") > 0 ? 60 : -1; else if (r.optInt("over") > 0) straks = 1;
                }
                WaLive.ruimOp(ctx);
            } catch (Throwable e) { straks = 60; App.misLog(ctx, "WHATSAPP", "analyse op de achtergrond", e); }
            finally {
                loopt = false;
                jobFinished(params, false); // eerst afmelden: opnieuw plannen met hetzelfde id stopt anders deze taak
                final long over = straks;
                App.plannenNa(() -> { if (over >= 0) plan(ctx, over, true); else nieuw(ctx); }); // ook wat net binnenkwam toen deze taak nog liep
            }
        }), "walive-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { loopt = false; WaLiveAi.stop(); return true; }

    private static boolean zuinig(Context c) {
        BatteryManager b = (BatteryManager) c.getSystemService(BATTERY_SERVICE);
        return b != null && !b.isCharging() && b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) < ACCU;
    }

    /** Na hoeveel minuten; 0 = alleen als Rene erom vraagt. */
    private static int bundel(Context c) { return WaLive.uit(WaLive.BUNDEL, WaLive.prefs(c).getInt("bundel", 5), 5); }

    /** Er is iets nieuws, of de instellingen veranderden: over het gekozen aantal minuten analyseren (als Rene dat wil en er iets te doen is). */
    static void nieuw(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        int bundel = bundel(c);
        if (!WaLive.aan(c) || bundel == 0) { js.cancel(JOB_ID); return; }
        if (loopt) return;
        if (WaLiveAi.kan(c) && !WaLiveAi.wachtrij(c, false).isEmpty()) plan(c, bundel, false);
    }

    /** Staat er al een taak die op tijd is? Eentje die na een fout pas over een uur komt, hoeft nieuwe berichten niet op te houden. */
    private static boolean staat(JobScheduler js, long minuten) { JobInfo i = js.getPendingJob(JOB_ID); return i != null && i.getMinLatencyMillis() <= minuten * WaLive.MIN; }

    /** Staat er al een taak, dan blijft die staan (anders schuift elk nieuw bericht de analyse verder op), behalve met {@code opnieuw}. */
    private static void plan(Context c, long minuten, boolean opnieuw) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null || !WaLive.aan(c) || bundel(c) == 0 || (!opnieuw && staat(js, minuten))) return;
        boolean laden = WaLive.prefs(c).getBoolean("laden", false);
        JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, WaLiveJob.class)).setMinimumLatency(minuten * WaLive.MIN).setPersisted(true).setRequiresCharging(laden);
        if (!laden) b.setOverrideDeadline((minuten + 5) * WaLive.MIN);
        js.schedule(b.build());
    }

    /** Opnieuw plannen na een andere instelling: een taak met de oude keuze eerst weg. */
    static void herplan(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
        nieuw(c);
    }
}
