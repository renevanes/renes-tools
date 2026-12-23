package nl.rene.tools;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Wekkers van de app: de wekkers en knoppen van toepassingen (via hun {@link ModuleHaak}), het thema en de helderheid, en
 * na het herstarten van de telefoon alles opnieuw plannen. Werkt ook vóór de eerste ontgrendeling na een herstart
 * (directBootAware): dan alleen wat een haak in {@link ModuleHaak#voorOntgrendelen} doet (de noodwekker van Radio).
 */
public class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_SENTINEL = "nl.rene.tools.SENTINEL";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        // Vóór de eerste ontgrendeling zijn de gewone instellingen onleesbaar: alleen wat een haak dan zelf kan
        boolean vroeg = Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(a);
        for (ModuleHaak h : ModuleHaak.alle()) {
            try { if (h.voorOntgrendelen(c, a) && !vroeg) return; } catch (Throwable e) { fout(c, h, "voor ontgrendelen", e); }
        }
        if (vroeg || !App.unlocked(c)) return;
        PlayPolicy.sanitizePreferences(c);
        if (ACTION_SENTINEL.equals(a)) { setSentinel(c); return; }
        // Thema, helderheid en wekkers lezen en schrijven instellingen (met commit): op een eigen draad, niet op de hoofdthread
        final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (ThemaNacht.ACTION.equals(a)) { opDraad("thema", () -> { ThemaNacht.pas(app); Helderheid.pas(app); }); return; } // het thema wisselt vanzelf: het opstartscherm mee (en zo nodig het scherm zacht)
        if (Helderheid.ACTION.equals(a)) { opDraad("helderheid", () -> Helderheid.pas(app, true)); return; } // het wordt avond of dag: het scherm zacht of terug
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a)) {
            final boolean herstart = Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a);
            opDraad("wekkers", () -> {
                // eerst wat meteen weer moet lopen (de Servercontrole): na een herstart mag een dienst maar kort op de voorgrond starten
                if (herstart) for (ModuleHaak h : ModuleHaak.alle()) {
                    try { h.naHerstart(app); } catch (Throwable e) { fout(app, h, "na herstart", e); }
                }
                rearmAll(app);
            });
            return;
        }
        // Een wekker of knop van een toepassing: de eerste haak die hem kent (die kijkt zelf of de toepassing aan staat)
        for (ModuleHaak h : ModuleHaak.alle()) {
            try { if (h.wekker(app, i, a, this::opDraad)) return; } catch (Throwable e) { fout(app, h, "wekker", e); }
        }
    }

    /** Een fout in de haak van één toepassing: in het logboek (alleen de module en het soort fout), de rest gaat door. */
    static void fout(Context c, ModuleHaak h, String waar, Throwable e) {
        try { App.log(c, "ALARM", waar + " " + h.id + ": " + e.getClass().getSimpleName()); } catch (Throwable ignored) { }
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
        for (ModuleHaak h : ModuleHaak.alle()) {
            try { h.wekkers(c); } catch (Throwable e) { fout(c, h, "wekkers", e); }
        }
        setSentinel(c);
        ThemaNacht.pas(c); // na een herstart: de wekker voor de volgende wissel van het thema
        Helderheid.pas(c); // en die voor het scherm 's avonds
    }

    /**
     * Na een andere tijdzone (Regio en taal): alles wat op een tijd staat opnieuw plannen. Niet de plekken van
     * automatiseringen (Auto.armPlaces wist dan of je binnen of buiten bent).
     */
    static synchronized void rearmTimes(Context c) {
        for (ModuleHaak h : ModuleHaak.alle()) {
            try { h.tijdzone(c); } catch (Throwable e) { fout(c, h, "tijdzone", e); }
        }
        ThemaNacht.pas(c); // een andere app-zone: de wissels van het thema en het scherm 's avonds opnieuw plannen
        Helderheid.pas(c);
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
