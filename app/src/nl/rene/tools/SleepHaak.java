package nl.rene.tools;

import android.content.Context;
import android.content.Intent;

/** Haken van Slaappraat in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class SleepHaak extends ModuleHaak {
    @Override boolean wekker(Context c, Intent i, String a, Achtergrond op) {
        if (!SleepReminder.ACTION.equals(a)) return false;
        if (!play(c) && Modules.aan(c, id)) SleepReminder.fire(c);
        return true;
    }

    @Override void wekkers(Context c) { if (!play(c)) SleepReminder.arm(c); }

    @Override void tijdzone(Context c) { if (!play(c)) SleepReminder.arm(c); }

    @Override void bezig(java.util.List<String> wat) { if (SleepService.running()) wat.add("Slaappraat"); }

    @Override String microfoonBezet() { return "luistert".equals(SleepService.phase) ? "Stop eerst Slaappraat" : null; }
}
