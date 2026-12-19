package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Een melding bij nieuwe afleveringen van de podcasts die Rene volgt (wens van Rene, 06-12-2026): voor alle podcasts of
 * per podcast aan of uit (PodcastEigen.melding). Na een ronde bijwerken (Podcasts.refreshAll) telt wat nieuwer is dan de
 * nieuwste aflevering van vóór die ronde; een podcast die nog nooit bijgewerkt was, meldt niets. Staat Podcasts op slot
 * (Extra ontgrendelen), dan staat er niets van de inhoud in de melding. Zuiver deel: stand, teMelden, nieuwer.
 */
final class PodcastMelding {
    private PodcastMelding() { }

    static final String CHANNEL = "podcast-nieuw";
    /** Eigen reeks nummers: 5300–5379, één per podcast. */
    static final int NR = 5300, NR_AANTAL = 80, MAX_PER_KEER = 8;

    static int nr(String id) { return NR + (id.hashCode() & 0x7fffffff) % NR_AANTAL; }

    /** De nieuwste aflevering per gevolgde podcast die al eens bijgewerkt is, vóór een ronde bijwerken. */
    static Map<String, Long> stand(JSONArray subs) {
        Map<String, Long> m = new HashMap<>();
        for (int i = 0; subs != null && i < subs.length(); i++) {
            JSONObject s = subs.optJSONObject(i);
            if (s != null && s.has("checked") && !s.optString("id").isEmpty()) m.put(s.optString("id"), s.optLong("newest"));
        }
        return m;
    }

    /** Welke podcasts een melding krijgen: melding aan, al eens bijgewerkt en nu een nieuwere aflevering. */
    static List<JSONObject> teMelden(JSONArray subs, Map<String, Long> voor, JSONObject inst) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; subs != null && i < subs.length() && l.size() < MAX_PER_KEER; i++) {
            JSONObject s = subs.optJSONObject(i);
            if (s == null) continue;
            Long oud = voor.get(s.optString("id"));
            if (oud == null || oud <= 0 || s.optLong("newest") <= oud) continue;
            if (PodcastEigen.melding(inst, s.optString("id"))) l.add(s);
        }
        return l;
    }

    /** De afleveringen die nieuwer zijn dan na, nieuwste eerst. */
    static List<JSONObject> nieuwer(JSONArray items, long na) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject e = items.optJSONObject(i);
            if (e != null && e.optLong("date") > na) l.add(e);
        }
        java.util.Collections.sort(l, (x, y) -> Long.compare(y.optLong("date"), x.optLong("date")));
        return l;
    }

    /** Na een ronde bijwerken: wie wat nieuws heeft een melding geven. Geeft het aantal meldingen. */
    static int meld(Context c, Map<String, Long> voor) {
        if (voor == null || voor.isEmpty()) return 0;
        try {
            List<JSONObject> l = teMelden(Podcasts.subs(c), voor, PodcastOverslaan.lees(c));
            if (l.isEmpty()) return 0;
            boolean dicht = ToolSlot.aan(c).contains("podcasts");
            int n = 0;
            for (JSONObject s : l) {
                String id = s.optString("id");
                Long na = voor.get(id);
                JSONObject cache = Podcasts.readJson(Podcasts.cacheFile(c, id));
                List<JSONObject> nw = nieuwer(cache == null ? null : cache.optJSONArray("items"), na == null ? Long.MAX_VALUE : na);
                if (nw.isEmpty()) continue;
                String titel, tekst;
                if (dicht) {
                    titel = Taal.t(c, "Podcasts");
                    tekst = Taal.t(c, "Een podcast die je volgt heeft een nieuwe aflevering");
                } else {
                    titel = s.optString("title", "Podcast");
                    String eerste = nw.get(0).optString("title");
                    tekst = nw.size() == 1 ? eerste : Taal.t(c, "{n} nieuwe afleveringen; de nieuwste: {titel}", "n", nw.size(), "titel", eerste);
                }
                plaats(c, nr(id), dicht ? "podcasts" : "podcast-nieuw:" + id, titel, tekst);
                n++;
            }
            if (n > 0) App.log(c, "PODCAST", "melding nieuwe afleveringen: " + n);
            return n;
        } catch (Throwable t) {
            App.log(c, "PODCAST", "melding nieuwe afleveringen mislukt: " + t.getClass().getSimpleName());
            return 0;
        }
    }

    static void kanaal(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, Taal.t(c, "Podcasts: nieuwe afleveringen"), NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription(Taal.t(c, "Als een podcast die je volgt een nieuwe aflevering heeft (als je dat aanzet bij Podcasts)"));
        nm.createNotificationChannel(ch);
    }

    private static void plaats(Context c, int nr, String open, String titel, String tekst) {
        kanaal(c);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, NotifCenter.ch(c, CHANNEL)) : new Notification.Builder(c);
        Intent i = new Intent(c, MainActivity.class).putExtra("open", open).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Taal.keep(b, Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT);
        NotifCenter.post(c, nr, b.setSmallIcon(R.drawable.ic_notif).setContentTitle(titel).setContentText(tekst)
                .setStyle(new Notification.BigTextStyle().bigText(tekst)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, nr, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
    }
}
