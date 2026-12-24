package nl.rene.tools;

import nl.rene.kern.Regio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Facturen ophalen op de achtergrond: één keer per dag kijken welke leveranciers aan de beurt zijn (elke dag, week of
 * maand) en die na elkaar ophalen, alleen met internet. Meldingen bij nieuwe facturen of als inloggen niet lukt.
 */
public class FacturenJob extends JobService {

    static final int JOB_ID = 4401, JOB_NOG = 4402, JOB_TIJD = 4403, JOB_WIFI = 4404;
    static volatile boolean gestopt;
    /** Welke taken Android stopte terwijl kies() nog besliste (per taak; gestopt is gedeeld met de andere taken van Facturen). */
    static final java.util.Set<Integer> GESTOPT = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (Modules.taakUit(this, params, "facturen")) return false; // de toepassing staat uit (Instellingen → Toepassingen)
        final Context ctx = getApplicationContext();
        if (!App.unlocked(ctx)) return false;
        GESTOPT.remove(params.getJobId());
        // Kijken wat er te doen is leest en ontsleutelt het dossier en wacht op Facturen.LOCK (dat ophalen of omzetten
        // lang vast kan houden): niet op de hoofdthread, anders hapert Tools of reageert hij niet meer (ANR).
        new Thread(App.veilig(() -> { bezig(params, true); kies(ctx, params); }, () -> klaar(ctx, params, false)), "facturen-kies").start();
        return true;
    }

    /** Voor het logboek: welke taken van Facturen bezig zijn (er kunnen er meer tegelijk lopen; klaar kan twee keer komen). */
    private static final Set<Integer> ACTIEF = new HashSet<>();
    private static void bezig(JobParameters params, boolean aan) {
        synchronized (ACTIEF) {
            if (aan) ACTIEF.add(params.getJobId()); else ACTIEF.remove(params.getJobId());
            Afsluiting.loopt("FacturenJob", !ACTIEF.isEmpty());
        }
    }

    /** De taak is klaar: afmelden en daarna (niet ervoor: dat stopt hem) opnieuw plannen, eventueel ook de volgende leverancier. */
    private void klaar(Context ctx, JobParameters params, boolean verder) {
        bezig(params, false);
        try { jobFinished(params, false); } catch (Throwable ignored) { }
        App.plannen(() -> { schedule(ctx); if (verder) nog(ctx); });
    }

    /** Op de draad facturen-kies: opruimen, kiezen wat aan de beurt is en dat doen (ophalen begint op de hoofdthread: WebView). */
    private void kies(final Context ctx, final JobParameters params) {
        FacturenKluis.ruimWerkOp(ctx); // leesbare werkkopieën van een keer die afgebroken werd (alleen oude)
        final List<String> beurt = aanDeBeurt(ctx, System.currentTimeMillis());
        if (beurt.isEmpty()) {
            // Niets op te halen: dan aanleveren aan de accountant/boekhouder als dat aan de beurt is
            final List<String> ontv = FacturenAanlever.aanDeBeurt(ctx, System.currentTimeMillis());
            final boolean leveren = !ontv.isEmpty() && !FacturenAanlever.BEZIG.get();
            final boolean indelen = FacturenIndeling.nodig(ctx) && !FacturenIndeling.BEZIG.get(); // eenmalig: facturen uit de mail per leverancier
            final boolean namen = FacturenIndeling.namenNodig(ctx) && !FacturenIndeling.BEZIG.get(); // eenmalig: leveranciers met een nummer als naam
            final boolean omzetten = FacturenKluis.nodig(ctx) && !FacturenKluis.BEZIG.get(); // eenmalig: oude, leesbare facturen naar de documentenkluis
            final boolean lezen = FacturenDossier.moetLezen(ctx) && !FacturenDossier.LEZEN.get(); // na een betere herkenning: alles nog eens lezen
            if (!leveren && !indelen && !namen && !omzetten && !lezen) { klaar(ctx, params, false); return; }
            if (GESTOPT.contains(params.getJobId())) { klaar(ctx, params, false); return; } // Android stopte hem al
            gestopt = false; // pas als er echt iets begint (gedeeld met andere taken van Facturen, zoals vroeger)
            try {
                if (omzetten) FacturenKluis.omzetten(ctx);
                if (indelen) FacturenIndeling.herindelen(ctx);
                if (namen) FacturenIndeling.namenHerstel(ctx);
                if (lezen && FacturenDossier.LEZEN.compareAndSet(false, true)) {
                    try { FacturenDossier.herkenAlle(ctx, true); } catch (Throwable e) { App.log(ctx, FacturenLeren.LOG, "opnieuw lezen lukte niet (" + e.getClass().getSimpleName() + ")"); }
                    finally { FacturenDossier.LEZEN.set(false); }
                }
                if (leveren) for (String beurtId : ontv) {
                    if (gestopt) break;
                    boolean bon = beurtId.startsWith(FacturenAanlever.BON_BEURT); // alleen de bonnetjes (direct), de facturen wachten op hun moment
                    String id = bon ? beurtId.substring(FacturenAanlever.BON_BEURT.length()) : beurtId;
                    JSONObject r = FacturenAanlever.stuurNu(ctx, id, false, true, bon);
                    JSONObject o = FacturenAanlever.ontvanger(ctx, id);
                    if (r.optBoolean("bezig")) break; // een andere taak levert al aan
                    if (o != null && (r.optBoolean("ok") || FacturenAanlever.eersteFout(ctx, id))) FacturenAanlever.melding(ctx, o, r);
                }
            } catch (Throwable ignored) {
            } finally {
                klaar(ctx, params, false);
            }
            return;
        }
        if (GESTOPT.contains(params.getJobId())) { klaar(ctx, params, false); return; } // Android stopte hem al
        gestopt = false;
        // Eén leverancier per keer (Android geeft een taak ±10 minuten); de volgende komt een minuut later
        final String id = beurt.get(0);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                if (GESTOPT.contains(params.getJobId())) { klaar(ctx, params, false); return; }
                String err = FacturenRun.begin(ctx, id, null, r -> {
                    try {
                        JSONObject lev = Facturen.leverancier(ctx, id);
                        if (lev != null && (r.optBoolean("ok") || eersteFout(ctx, lev))) Facturen.melding(ctx, lev, r);
                    } catch (Throwable ignored) {
                    } finally {
                        klaar(ctx, params, !gestopt);
                    }
                });
                if (!err.isEmpty()) { klaar(ctx, params, false); return; } // er loopt al iets (met de hand gestart): later opnieuw
                FacturenRun r = FacturenRun.LOPEND.get();
                if (r != null) r.klaarAuto = true;
            } catch (Throwable e) {
                App.draadFout("facturen-begin", e);
                klaar(ctx, params, false);
            }
        });
    }

    /** Alleen bij de eerste mislukte poging van een periode een melding (niet bij elke nieuwe poging). */
    static boolean eersteFout(Context c, JSONObject lev) {
        long g = Planning.gepland(lev, System.currentTimeMillis(), false, Regio.zone(c));
        JSONArray log = Facturen.toestand(c, lev.optString("id")).optJSONArray("log");
        int fouten = 0;
        for (int i = 0; log != null && i < log.length(); i++) { JSONObject r = log.optJSONObject(i); if (r != null && !r.optBoolean("ok") && r.optLong("t") >= g) fouten++; }
        return fouten <= 1;
    }

    /** Zijn er na deze nog leveranciers aan de beurt? Dan over een minuut nog een keer. */
    static void nog(Context c) {
        long nu = System.currentTimeMillis();
        if (aanDeBeurt(c, nu).isEmpty() && FacturenAanlever.aanDeBeurt(c, nu).isEmpty()) return;
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        js.schedule(new JobInfo.Builder(JOB_NOG, new ComponentName(c, FacturenJob.class))
                .setMinimumLatency(60_000L).setOverrideDeadline(6 * 3_600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        gestopt = true;
        GESTOPT.add(params.getJobId());
        FacturenRun r = FacturenRun.LOPEND.get();
        if (r != null && !r.zichtbaar) r.stoppen();
        return true; // later opnieuw
    }

    /** Leveranciers waarvoor het nu tijd is (en die niet al bezig zijn). */
    static List<String> aanDeBeurt(Context c, long nu) {
        List<String> out = new ArrayList<>();
        JSONArray l = Facturen.lijst(c);
        boolean betaald = true; // mobiel internet (kan geld kosten)?
        try { android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE); betaald = cm == null || cm.isActiveNetworkMetered(); } catch (Throwable ignored) { }
        for (int i = 0; i < l.length(); i++) {
            JSONObject lev = l.optJSONObject(i);
            if (lev == null || Facturen.uitMail(lev)) continue; // uit de mail: de mailbron haalt op
            if (lev.optBoolean("wifi") && betaald) continue; // wacht op wifi (de dagelijkse controle haalt het in)
            JSONObject t = Facturen.toestand(c, lev.optString("id"));
            if (Facturen.wachtOpRene(lev, t, nu, Regio.zone(c))) continue; // inloggen nodig: niet elke paar uur opnieuw
            boolean verder = t.optBoolean("mailMeer") && nu - t.optLong("lastTry") >= 3_600_000L; // mail: nog meer op te halen
            if (verder || Facturen.inhalen(lev, t, nu, Regio.zone(c)) || Planning.aanDeBeurt(lev, t.optLong("lastOk"), t.optLong("lastTry"), nu, Regio.zone(c))) out.add(lev.optString("id"));
        }
        return out;
    }

    static boolean nodig(Context c) {
        JSONArray l = Facturen.lijst(c);
        for (int i = 0; i < l.length(); i++) if (!"uit".equals(l.optJSONObject(i) == null ? "uit" : l.optJSONObject(i).optString("schema"))) return true;
        return FacturenAanlever.nodig(c);
    }

    /**
     * Het eerstvolgende moment om te kijken: {met elk internet, alleen wifi}. Per leverancier het volgende vaste moment,
     * of (staat er nog iets open van deze periode) de volgende poging na "opnieuw" uur.
     */
    static long[] volgende(Context c, long nu) {
        long any = Long.MAX_VALUE, wifi = Long.MAX_VALUE;
        java.util.TimeZone tz = Regio.zone(c);
        JSONArray l = Facturen.lijst(c);
        for (int i = 0; i < l.length(); i++) {
            JSONObject lev = l.optJSONObject(i);
            if (lev == null || "uit".equals(lev.optString("schema")) || Facturen.uitMail(lev)) continue;
            long m = Planning.gepland(lev, nu, true, tz);
            JSONObject t = Facturen.toestand(c, lev.optString("id"));
            if (Facturen.wachtOpRene(lev, t, nu, tz)) { // inloggen nodig: hooguit eens per dag, of op het volgende vaste moment
                m = Math.min(m, t.optLong("lastTry") + Facturen.OPNIEUW_INLOG);
                if (lev.optBoolean("wifi")) wifi = Math.min(wifi, m); else any = Math.min(any, m);
                continue;
            }
            if (t.optBoolean("mailMeer")) m = Math.min(m, Math.max(nu + 60_000L, t.optLong("lastTry") + 3_600_000L)); // de rest van de mail over een uur
            if (Facturen.heelPeriode(lev, t, nu, tz)) m = Math.min(m, Math.max(nu + 60_000L, t.optLong("lastTry") + lev.optInt("opnieuw", 3) * 3_600_000L)); // hele periode nog inhalen
            if (t.optLong("lastOk") < Planning.gepland(lev, nu, false, tz)) // nog open: opnieuw proberen
                m = Math.min(m, Math.max(nu + 60_000L, t.optLong("lastTry") + lev.optInt("opnieuw", 3) * 3_600_000L));
            if (lev.optBoolean("wifi")) wifi = Math.min(wifi, m); else any = Math.min(any, m);
        }
        any = Math.min(any, FacturenAanlever.volgende(c, nu)); // aanleveren: altijd met elk internet
        return new long[]{any, wifi};
    }

    private static void plan(JobScheduler js, Context c, int id, long op, long nu, int net) {
        if (op == Long.MAX_VALUE) { js.cancel(id); return; }
        js.schedule(new JobInfo.Builder(id, new ComponentName(c, FacturenJob.class))
                .setMinimumLatency(Math.max(0, op - nu)).setOverrideDeadline(Math.max(0, op - nu) + 6 * 3_600_000L)
                .setRequiredNetworkType(net).setPersisted(true).build());
    }

    /**
     * Plannen: een taak op het eerstvolgende moment (met internet, of alleen wifi voor leveranciers die dat willen;
     * Android kan hem bij een slapende telefoon iets later starten), plus elke dag een controle die gemiste momenten
     * inhaalt. Alles uit: niets gepland. Niet aanroepen terwijl een van deze taken loopt (dan stopt Android hem).
     */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!nodig(c)) { js.cancel(JOB_ID); js.cancel(JOB_NOG); js.cancel(JOB_TIJD); js.cancel(JOB_WIFI); return; }
        long nu = System.currentTimeMillis();
        long[] v = volgende(c, nu);
        plan(js, c, JOB_TIJD, v[0], nu, JobInfo.NETWORK_TYPE_ANY);
        plan(js, c, JOB_WIFI, v[1], nu, JobInfo.NETWORK_TYPE_UNMETERED);
        if (js.getPendingJob(JOB_ID) != null) return;
        JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, FacturenJob.class))
                .setPeriodic(86_400_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true);
        if (Build.VERSION.SDK_INT >= 26) b.setRequiresBatteryNotLow(true);
        js.schedule(b.build());
    }
}
