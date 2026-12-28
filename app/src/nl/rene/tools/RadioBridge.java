package nl.rene.tools;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/** Brugfuncties voor Radio en de radiowekker ({@link BrugDeel}). */
public class RadioBridge extends BrugDeel {
    RadioBridge(MainActivity act) { super(act); }

    // ----- Radiowekker -----

    @JavascriptInterface public String alarmState() { return RadioAlarm.stateJson(ctx); }

    @JavascriptInterface public String alarmSet(boolean on, int hour, int minute, int days, String station) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59 || days < 0 || days > 127) return "Ongeldige tijd";
        android.content.SharedPreferences.Editor e = RadioAlarm.prefs(ctx).edit()
                .putBoolean("on", on).putInt("hour", hour).putInt("minute", minute).putInt("days", days);
        if (station != null && !station.isEmpty()) {
            try {
                JSONObject s = new JSONObject(station);
                String url = s.optString("url").toLowerCase();
                if (!url.startsWith("http://") && !url.startsWith("https://")) return "Kies een zender";
                e.putString("station", Radio.slimFav(s).toString());
            } catch (Exception ex) { return "Kies een zender"; }
        }
        e.apply();
        if (on && RadioAlarm.prefs(ctx).getString("station", null) == null) return "Kies een zender";
        RadioAlarm.schedule(ctx);
        return "";
    }

    /** Proef: de wekker gaat over 10 seconden af. */
    @JavascriptInterface public String alarmTest() {
        if (RadioAlarm.prefs(ctx).getString("station", null) == null) return "Kies eerst een zender";
        RadioAlarm.setAt(ctx, System.currentTimeMillis() + 10_000L, true); // als snooze: verandert de echte wekker niet
        return "";
    }

    @JavascriptInterface public void alarmExactSettings() { Rechten.exacteWekker(a); }

    @JavascriptInterface public String shortcutPinStation(String station) {
        try {
            JSONObject s = new JSONObject(station);
            String url = s.optString("url").toLowerCase();
            if (!url.startsWith("http://") && !url.startsWith("https://")) return "Geen geldige zender";
            String id = s.optString("id").replaceAll("[^A-Za-z0-9-]", "");
            if (id.isEmpty()) id = Integer.toHexString(url.hashCode());
            return Shortcuts.pin(ctx, "station-" + id, s.optString("name", "Radio"), "radio",
                    Radio.slimFav(s).toString(), "#D35400", "📻");
        } catch (Exception e) { return "Snelkoppeling maken lukt niet"; }
    }

    // ----- Radio -----

    /** Laadt de zenderlijst op de achtergrond; resultaat via window.onRadioStations(json). */
    @JavascriptInterface public void radioLoad(String q) {
        new Thread(App.veilig(() -> {
            String r;
            try { r = new JSONObject().put("q", q == null ? "" : q).put("stations", new JSONArray(Radio.stations(ctx, q))).toString(); }
            catch (Exception e) {
                try { r = new JSONObject().put("q", q == null ? "" : q).put("error", e.getMessage() == null ? "Zenderlijst niet bereikbaar" : e.getMessage()).toString(); }
                catch (Exception e2) { r = "{\"error\":\"Zenderlijst niet bereikbaar\"}"; }
            }
            a.js("onRadioStations", r);
        }), "radio-load").start();
    }

    @JavascriptInterface public String radioCache() { return Radio.prefs(ctx).getString("cache", "[]"); }

    @JavascriptInterface public String radioFavorites() { return Radio.favorites(ctx).toString(); }

    @JavascriptInterface public boolean radioToggleFav(String station) {
        try {
            boolean on = Radio.toggleFavorite(ctx, station);
            a.h.post(() -> { RadioService s = RadioService.inst; if (s != null) s.notifyChildrenChanged("root"); }); // lijst in de auto bijwerken
            return on;
        } catch (Exception e) { return false; }
    }

    @JavascriptInterface public void radioPlay(String station) {
        try {
            JSONObject s = new JSONObject(station);
            String url = s.optString("url").toLowerCase();
            if (!url.startsWith("http://") && !url.startsWith("https://")) return;
            Radio.prefs(ctx).edit().putString("last", station).apply();
            if (Cast.active()) { final JSONObject st = s; Cast.opdracht(() -> Cast.load(Cast.fromStation(st))); } // er wordt gecast: daar afspelen
            else RadioService.send(ctx, RadioService.PLAY, station);
            final String id = s.optString("id");
            new Thread(App.veilig(() -> Radio.click(ctx, id)), "radio-click").start();
        } catch (Exception ignored) { }
    }

    @JavascriptInterface public void radioPause() { if (Cast.active()) Cast.opdracht(() -> Cast.setPlaying(false)); else RadioService.send(ctx, RadioService.PAUSE, null); }
    /** Terugspoelen (rew), vooruit (fwd) of terug naar live (live) in de buffer. */
    @JavascriptInterface public void radioShift(String what) {
        if (RadioService.REW.equals(what) || RadioService.FWD.equals(what) || RadioService.LIVE.equals(what)) RadioService.send(ctx, what, null);
    }
    @JavascriptInterface public boolean radioTimeshift() { return Radio.prefs(ctx).getBoolean("timeshift", true); }
    @JavascriptInterface public void radioSetTimeshift(boolean on) { Radio.prefs(ctx).edit().putBoolean("timeshift", on).apply(); }

    @JavascriptInterface public void radioResume() {
        if (Cast.active()) { Cast.opdracht(() -> Cast.setPlaying(true)); return; }
        if (RadioService.station == null) {
            String last = Radio.prefs(ctx).getString("last", null);
            if (last != null) radioPlay(last);
            return;
        }
        RadioService.send(ctx, RadioService.RESUME, null);
    }

    @JavascriptInterface public void radioStop() { if (Cast.active()) Cast.opdracht(Cast::stop); else RadioService.send(ctx, RadioService.STOP, null); }

    @JavascriptInterface public void radioSleep(int minutes) { if (Cast.active()) Cast.sleep(minutes); else RadioService.send(ctx, RadioService.SLEEP, String.valueOf(minutes)); }

    @JavascriptInterface public String radioState() {
        String s = RadioService.stateJson();
        if (RadioService.station == null) {
            String last = Radio.prefs(ctx).getString("last", null);
            if (last != null) try { return new JSONObject(s).put("last", new JSONObject(last)).toString(); } catch (Exception ignored) { }
        }
        return s;
    }

    /** Nummer van de radio bewaren in Herkende muziek, zonder herkenning (kost geen AudD-tegoed). Geeft "" of "dubbel". */
    @JavascriptInterface public void radioSaveClip(int seconds) {
        new Thread(App.veilig(() -> { String r = RadioService.saveClip(ctx, Math.max(30, Math.min(seconds, 3 * 3600))); a.js("onRadioClip", JSONObject.quote(r)); }), "radio-clip").start();
    }
    @JavascriptInterface public void radioMoveFavTo(int from, int to) {
        try { Radio.moveFavoriteTo(ctx, from, to); RadioWidget.refresh(ctx); } catch (Exception ignored) { }
    }
}
