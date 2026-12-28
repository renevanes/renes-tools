package nl.rene.tools;

import nl.rene.kern.Bijwerken;
import nl.rene.kern.Logboek;
import nl.rene.kern.Statistiek;

import nl.rene.kern.Taal;

import android.Manifest;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.CallLog;

import org.json.JSONArray;
import org.json.JSONObject;


/**
 * Onderhoud op de achtergrond (één keer per dag): elke week kijken of Android Tools op de achtergrond beperkt
 * (ColorOS doet dat graag na een update), en het onderhoud van elke toepassing via haar haak ({@link ModuleHaak#dagelijks}:
 * zoals elke maand de backup-controle, {@link BackupControle}). Ook: het overzicht "sinds gisteravond" op het startscherm.
 */
public class Care extends JobService {

    static final int JOB_ID = 4310;
    static final String CHANNEL = "care";
    static final long DAY = 86_400_000L;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("care", Context.MODE_PRIVATE); }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        if (params.getJobId() == Logboek.JOB_ID) { // het foutlogboek naar de privé repository (Logboek.plan)
            new Thread(() -> {
                boolean opnieuw = false, gelukt = false;
                try { String r = Logboek.stuur(ctx); gelukt = r.isEmpty(); opnieuw = r.startsWith("Versturen lukte niet (geen verbinding"); } catch (Throwable ignored) { }
                jobFinished(params, opnieuw);
                if (gelukt) Logboek.naRonde(ctx); // wat er tijdens het versturen bijkwam
            }, "logboek").start();
            return true;
        }
        new Thread(() -> {
            try { daily(ctx); } catch (Throwable t) { App.log(ctx, "ONDERHOUD", String.valueOf(t)); }
            jobFinished(params, false);
        }, "care").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }

    static void ensureScheduled(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, Care.class)).setPeriodic(DAY).setPersisted(true);
            if (Build.VERSION.SDK_INT >= 26) b.setRequiresBatteryNotLow(true);
            js.schedule(b.build());
        } catch (Exception e) { App.misLog(c, "ONDERHOUD", "dagelijkse controle plannen", e); }
    }

    static void daily(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        // Elke week: wordt de app op de achtergrond beperkt?
        if (now - p.getLong("batteryAt", 0) > 7 * DAY) {
            p.edit().putLong("batteryAt", now).apply();
            String b = batteryProblem(c);
            // Gewone batterijoptimalisatie: één keer melden; echte beperking: elke week
            boolean plain = b != null && b.startsWith("Batterijoptimalisatie");
            if (plain && p.getBoolean("optNotified", false)) b = null;
            if (plain) p.edit().putBoolean("optNotified", true).apply();
            if (b != null) notify(c, 4311, "Tools wordt beperkt door Android", b + " Tik om dit op te lossen; anders kunnen backups, herinneringen en de radiowekker uitblijven.", "selftest");
        }
        // Elke week: de statistieken voor verbeteringen (alleen als je een bestemming hebt ingesteld)
        try { Statistiek.daily(c); } catch (Throwable t) { App.log(c, "STATISTIEK", t.getClass().getSimpleName()); }
        Logboek.bijStart(c); // vangnet: wat nog niet weg is (bijv. als de geplande taak verviel)
        // Het onderhoud van elke toepassing (de backup-controle, de lijst van de Beveiligingscheck, de prullenbak van
        // Bestanden …) via haar haak; een toepassing die uit staat (Instellingen → Toepassingen) doet daar niets
        for (ModuleHaak h : ModuleHaak.alle()) {
            try { h.dagelijks(c); } catch (Throwable t) { App.log(c, "ONDERHOUD", "dagelijks " + h.id + ": " + t.getClass().getSimpleName()); }
        }
        // Een nieuwe app alvast downloaden, ook als Tools niet open is (Nieuwe app vanzelf downloaden; alleen downloaden)
        try { Bijwerken.vanzelfHier(c, ""); } catch (Throwable t) { App.log(c, "UPDATE", "vanzelf downloaden mislukt (" + t.getClass().getSimpleName() + ")"); }
    }

    // ---------- batterij ----------

    /** Null als alles goed is, anders een korte uitleg. */
    static String batteryProblem(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null && am.isBackgroundRestricted()) return "Achtergrondgebruik staat op 'beperkt'.";
                android.app.usage.UsageStatsManager us = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                if (us != null && us.getAppStandbyBucket() >= 45) return "Android zet de app in de zwaarst beperkte groep.";
            }
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(c.getPackageName())) return "Batterijoptimalisatie staat aan voor Tools.";
        } catch (Exception ignored) { }
        return null;
    }

    /** Wat Tools op de achtergrond beperkt, in vaste woorden voor het logboek (zelfde volgorde als batteryProblem). */
    static String beperking(Context c) {
        String b = batteryProblem(c);
        return b == null ? "geen" : b.startsWith("Achtergrondgebruik") ? "achtergrond beperkt" : b.startsWith("Batterijoptimalisatie") ? "batterijoptimalisatie" : "zwaarst beperkte groep";
    }

    // ---------- "sinds gisteravond" ----------

    /** Wat er gebeurde sinds het vorige "gezien" (hoogstens 18 uur terug): gemiste oproepen, backup, automatiseringen, Auto redial. */
    static String overnight(Context c) {
        JSONObject o = new JSONObject();
        try {
            long now = System.currentTimeMillis();
            long since = Math.max(prefs(c).getLong("seen", 0), now - 18 * 3_600_000L);
            o.put("since", since);
            // Gemiste oproepen
            JSONArray missed = new JSONArray();
            if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
                try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE},
                        CallLog.Calls.TYPE + "=? AND " + CallLog.Calls.DATE + ">?", new String[]{String.valueOf(CallLog.Calls.MISSED_TYPE), String.valueOf(since)}, CallLog.Calls.DATE + " DESC")) {
                    while (cur != null && cur.moveToNext() && missed.length() < 5) {
                        String name = cur.getString(1);
                        missed.put(new JSONObject().put("who", name == null || name.isEmpty() ? cur.getString(0) : name).put("t", cur.getLong(2)));
                    }
                }
            }
            o.put("missed", missed);
            // Wat de toepassingen meegeven (de backup, automatiseringen)
            for (ModuleHaak h : ModuleHaak.alle()) {
                try { h.sindsGezien(c, since, o); } catch (Throwable t) { App.log(c, "ONDERHOUD", "sinds gezien " + h.id + ": " + t.getClass().getSimpleName()); }
            }
            // Batterij en backup-controle
            // Batterij: alleen als echte beperking (niet de gewone batterijoptimalisatie), en tot "Gezien"
            String bat = batteryProblem(c);
            if (bat != null && !bat.startsWith("Batterijoptimalisatie") && prefs(c).getLong("seenBattery", 0) == 0) o.put("battery", bat);
            if (bat == null) prefs(c).edit().remove("seenBattery").apply();
            String chk = prefs(c).getString("check", null);
            if (chk != null) { JSONObject ch = new JSONObject(chk); if (!ch.optBoolean("ok") && ch.optLong("t") > since) o.put("checkBad", ch.optString("summary")); }
        } catch (Exception ignored) { }
        return o.toString();
    }

    // ---------- melding ----------

    static void notify(Context c, int id, String title, String text, String tool) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, Taal.t(c, "Onderhoud (backup-controle, batterij)"), NotificationManager.IMPORTANCE_DEFAULT));
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
            Intent open = new Intent(c, MainActivity.class).putExtra("open", tool).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .setData(Uri.parse("renestools://care/" + id));
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, NotifCenter.ch(c, CHANNEL)) : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            if (!NotifCenter.muted(c)) nm.notify(id, Taal.n(c, b.build()));
        } catch (Exception ignored) { }
    }
}
