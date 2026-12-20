package nl.rene.tools;

import nl.rene.kern.Updater;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Radiowekker, herinneringen bij notities, en na het herstarten van de telefoon alles opnieuw plannen.
 * Werkt ook vóór de eerste ontgrendeling na een herstart (directBootAware): dan alleen de noodwekker.
 */
public class AlarmReceiver extends BroadcastReceiver {
    static final String WIDGET_PP = "nl.rene.tools.WIDGET_PLAYPAUSE", WIDGET_STOP = "nl.rene.tools.WIDGET_STOP";
    static final String ACTION_SENTINEL = "nl.rene.tools.SENTINEL";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        // Vóór de eerste ontgrendeling zijn de gewone instellingen onleesbaar: alleen de noodwekker
        if (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(a)) { RadioAlarm.armLocked(c); return; }
        if (RadioAlarm.ACTION_LOCKED.equals(a)) { RadioAlarm.fireLocked(c); return; }
        if (!App.unlocked(c)) return;
        PlayPolicy.sanitizePreferences(c);
        if (Updater.viaPlay(c) && (RedialPlan.ACTION.equals(a) || SleepReminder.ACTION.equals(a)
                || CheckinNotify.ACTION.equals(a) || CheckinNotify.ACTION_ANSWER.equals(a))) return;
        if (ACTION_SENTINEL.equals(a)) { setSentinel(c); return; }
        // Thema, helderheid en wekkers lezen en schrijven instellingen (met commit): op een eigen draad, niet op de hoofdthread
        final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (ThemaNacht.ACTION.equals(a)) { opDraad("thema", () -> { ThemaNacht.pas(app); Helderheid.pas(app); }); return; } // het thema wisselt vanzelf: het opstartscherm mee (en zo nodig het scherm zacht)
        if (Helderheid.ACTION.equals(a)) { opDraad("helderheid", () -> Helderheid.pas(app, true)); return; } // het wordt avond of dag: het scherm zacht of terug
        if (RadioAlarm.ACTION.equals(a)) { if (Modules.aan(c, "radio")) RadioAlarm.fire(c, false); } // een toepassing die uit staat: geen wekker of herinnering
        else if (RadioAlarm.ACTION_SNOOZE.equals(a)) { if (Modules.aan(c, "radio")) RadioAlarm.fire(c, true); }
        else if (WIDGET_PP.equals(a) || WIDGET_STOP.equals(a)) {
            // Knoppen van de radio-widget
            boolean playing = "playing".equals(RadioService.status) || "connecting".equals(RadioService.status);
            if (WIDGET_STOP.equals(a)) RadioService.send(c, RadioService.STOP, null);
            else RadioService.send(c, playing ? RadioService.PAUSE : RadioService.RESUME, null);
            RadioWidget.refresh(c);
        }
        else if (Reminders.ACTION.equals(a)) { if (Modules.aan(c, "notities")) Reminders.fire(c, i.getStringExtra("id")); }
        else if (Reminders.ACTION_SNOOZE.equals(a) || Reminders.ACTION_DONE.equals(a)) Reminders.onAction(c, i);
        else if (RedialPlan.ACTION.equals(a)) { if (Modules.aan(c, "redial")) RedialPlan.fire(c); }
        else if (SleepReminder.ACTION.equals(a)) { if (Modules.aan(c, "slaappraat")) SleepReminder.fire(c); }
        else if (CheckinNotify.ACTION.equals(a) || CheckinNotify.ACTION_ANSWER.equals(a)) {
            // Check-in leest en schrijft bestanden: niet op de hoofdthread
            opDraad("checkin", () -> {
                try { if (CheckinNotify.ACTION.equals(a)) { if (Modules.aan(app, "checkin")) CheckinNotify.fire(app); } else CheckinNotify.onAnswer(app, i); }
                catch (Throwable e) { App.log(app, "CHECKIN", "ontvanger: " + AppData.safeMsg(e, "fout")); }
            });
        }
        else if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a)) {
            final boolean herstart = Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a);
            opDraad("wekkers", () -> {
                // eerst de Servercontrole (stond hij aan?): na een herstart mag een dienst maar kort op de voorgrond starten
                if (herstart && Modules.aan(app, "beveiliging")) try { DnsWacht.naHerstart(app); } catch (Throwable e) { App.log(app, "ALARM", "servercontrole na herstart: " + e.getClass().getSimpleName()); }
                rearmAll(app);
            });
        }
    }

    /**
     * Werk van de ontvanger op een eigen draad (goAsync): wekkers opnieuw zetten, het thema en de helderheid lezen en
     * schrijven instellingen en bestanden, en dat liet de hoofdthread haperen. Een fout komt als DRAAD in het foutlogboek.
     */
    private void opDraad(String naam, Runnable werk) {
        final PendingResult pr = goAsync();
        new Thread(App.veilig(() -> {
            try { werk.run(); } finally { if (pr != null) pr.finish(); }
        }), naam).start();
    }

    /** Alle wekkers en tijden opnieuw zetten (allemaal veilig om vaker te doen). */
    /** synchronized: na een herstart lopen de app-start en BOOT_COMPLETED anders tegelijk door elkaar. */
    static synchronized void rearmAll(Context c) {
        RadioAlarm.cancelLocked(c);
        RadioAlarm.schedule(c);
        RadioAlarm.rearmSnooze(c);
        Reminders.rearm(c);
        if (!Updater.viaPlay(c)) {
            RedialPlan.arm(c);
            SleepReminder.arm(c);
            CheckinNotify.arm(c);
            TranscribeJob.ensureScheduled(c);
            Auto.armPlaces(c, true);
            AutoActions.armTimes(c);
            AutoActions.armCharge(c);
            Vpn.armAuto(c);
            try { SignalenJob.schedule(c); } catch (Throwable ignored) { } // ook na een herstart of het terugzetten van een backup
            AgendaSyncJob.schedule(c); // vangt zelf alles af
            try { PakkettenJob.schedule(c); } catch (Throwable ignored) { }
            MockLoc.cleanupIfStale(c); // na een update of herstart geen gekozen plek laten hangen
        }
        RadioWidget.refresh(c);
        setSentinel(c);
        ThemaNacht.pas(c); // na een herstart: de wekker voor de volgende wissel van het thema
        Helderheid.pas(c); // en die voor het scherm 's avonds
    }

    /**
     * Na een andere tijdzone (Regio en taal): alles wat op een tijd staat opnieuw plannen. Niet de plekken van
     * automatiseringen (Auto.armPlaces wist dan of je binnen of buiten bent).
     */
    static synchronized void rearmTimes(Context c) {
        RadioAlarm.schedule(c);
        if (!Updater.viaPlay(c)) {
            RedialPlan.arm(c);
            SleepReminder.arm(c);
            CheckinNotify.arm(c);
            AutoActions.armTimes(c);
            FacturenJob.schedule(c);
            ToilettenJob.schedule(c);
            SignalenJob.schedule(c);
            PakkettenJob.schedule(c);
        }
        ThemaNacht.pas(c); // een andere app-zone: de wissels van het thema en het scherm 's avonds opnieuw plannen
        Helderheid.pas(c);
        RadioWidget.refresh(c);
    }

    private static PendingIntent sentinel(Context c, int flags) {
        return PendingIntent.getBroadcast(c, 77, new Intent(c, AlarmReceiver.class).setAction(ACTION_SENTINEL), PendingIntent.FLAG_IMMUTABLE | flags);
    }

    /** Een wekker ver in de toekomst als verklikker: Android wist alle wekkers bij "geforceerd stoppen". */
    static void setSentinel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.set(AlarmManager.RTC, System.currentTimeMillis() + 300L * 86_400_000L, sentinel(c, PendingIntent.FLAG_UPDATE_CURRENT));
    }

    /**
     * Bij het starten van de app: is de verklikker weg (geforceerd gestopt, bijv. door de batterijbesparing van
     * ColorOS), dan zijn ook de radiowekker, herinneringen en geplande acties weg. Die dan meteen terugzetten.
     */
    static void ensureArmed(Context c) {
        try {
            if (!App.unlocked(c)) return;
            PlayPolicy.sanitizePreferences(c);
            synchronized (AlarmReceiver.class) {
                if (sentinel(c, PendingIntent.FLAG_NO_CREATE) != null) return; // (ook als BOOT_COMPLETED het net deed)
                App.log(c, "ALARM", "wekkers waren weg (geforceerd gestopt of herstart): opnieuw gezet");
                rearmAll(c);
            }
        } catch (Exception e) { App.log(c, "ALARM", "opnieuw zetten mislukt: " + e); }
    }
}
