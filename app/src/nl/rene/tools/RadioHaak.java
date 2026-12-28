package nl.rene.tools;

import android.content.Context;
import android.content.Intent;

/** Haken van Radio in de basis ({@link ModuleHaak}): de radiowekker (ook vóór ontgrendelen) en de widget. */
final class RadioHaak extends ModuleHaak {
    static final String WIDGET_PP = "nl.rene.tools.WIDGET_PLAYPAUSE", WIDGET_STOP = "nl.rene.tools.WIDGET_STOP";

    @Override boolean voorOntgrendelen(Context c, String a) {
        // Vóór de eerste ontgrendeling zijn de gewone instellingen onleesbaar: alleen de noodwekker
        if (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(a)) { RadioAlarm.armLocked(c); return true; }
        if (RadioAlarm.ACTION_LOCKED.equals(a)) { RadioAlarm.fireLocked(c); return true; }
        return false;
    }

    @Override boolean wekker(Context c, Intent i, String a, Achtergrond op) {
        if (RadioAlarm.ACTION.equals(a)) { if (Modules.aan(c, id)) RadioAlarm.fire(c, false); return true; } // een toepassing die uit staat: geen wekker
        if (RadioAlarm.ACTION_SNOOZE.equals(a)) { if (Modules.aan(c, id)) RadioAlarm.fire(c, true); return true; }
        if (WIDGET_PP.equals(a) || WIDGET_STOP.equals(a)) {
            // Knoppen van de radio-widget
            boolean playing = "playing".equals(RadioService.status) || "connecting".equals(RadioService.status);
            if (WIDGET_STOP.equals(a)) RadioService.send(c, RadioService.STOP, null);
            else RadioService.send(c, playing ? RadioService.PAUSE : RadioService.RESUME, null);
            RadioWidget.refresh(c);
            return true;
        }
        return false;
    }

    @Override void wekkers(Context c) {
        RadioAlarm.cancelLocked(c);
        RadioAlarm.schedule(c);
        RadioAlarm.rearmSnooze(c);
        RadioWidget.refresh(c);
    }

    @Override void tijdzone(Context c) {
        RadioAlarm.schedule(c);
        RadioWidget.refresh(c);
    }

    @Override void plannen(Context c, boolean naHerstel) { RadioWidget.refresh(c); }

    @Override String zenderNu() { return RadioService.station; }
}
