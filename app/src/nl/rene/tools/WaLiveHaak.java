package nl.rene.tools;

import nl.rene.kern.Regio;

import android.content.Context;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Haken van de WhatsApp-assistent in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class WaLiveHaak extends ModuleHaak {
    /** Telt op bij elk nieuw bericht en elke analyse. Het open scherm vraagt het (Android.waliveStand) en laadt dan opnieuw. */
    private static final java.util.concurrent.atomic.AtomicLong STAND = new java.util.concurrent.atomic.AtomicLong();

    static void veranderd() { STAND.incrementAndGet(); }

    static long stand() { return STAND.get(); }

    @Override boolean wilMelding(String pakket) { return WaLiveLezer.vanWhatsApp(pakket); }

    @Override void melding(Context c, StatusBarNotification sbn) throws Exception {
        if (!WaLiveLezer.vanWhatsApp(sbn.getPackageName()) || !WaLive.aan(c)) return;
        WaLive.Melding m = WaLiveLezer.lees(sbn);
        if (m == null || WaLive.binnen(c, m) == null) return;
        veranderd();
        WaLiveJob.nieuw(c);
    }

    @Override void chatsLeesbaar(Context c) throws Exception {
        if (!WaLive.aan(c)) return;
        WaLive.uitBackup(c);
        veranderd();
        WaLiveJob.nieuw(c);
    }

    @Override List<JSONObject> signalen(Context c, JSONObject bron, long nu) throws Exception {
        if (!"whatsapp".equals(bron.optString("soort"))) return null;
        if (!WaLive.aan(c)) return new ArrayList<>();
        synchronized (WaLive.class) { return WaLive.signalen(c, WaLive.chats(c).values(), bron, nu, Regio.zone(c)); }
    }

    @Override void wekkers(Context c) { if (!play(c)) WaLiveJob.nieuw(c); }

    @Override void plannen(Context c, boolean naHerstel) { if (!play(c)) WaLiveJob.nieuw(c); }

    @Override void teruggezet(Context c) { WaLive.vergeet(); }

    @Override void dagelijks(Context c) { if (!play(c)) WaLive.ruimOp(c); }
}
