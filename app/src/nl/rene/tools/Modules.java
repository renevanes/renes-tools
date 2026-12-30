package nl.rene.tools;

import nl.rene.kern.Updater;

import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Welke toepassingen uit staan (Instellingen → Toepassingen; wens van Rene, 20-12-2026: kiezen wat er geïnstalleerd is).
 * Een toepassing is een moduleblad in modules/ met soort "toepassing"; de interface kent de lijst (92-toepassingen.js).
 * Laag A: de code blijft in de app, maar een toepassing die uit staat doet niets meer op de achtergrond. Daarvoor kijkt
 * elke taak (JobService) met {@link #taakUit} en elke wekker, ontvanger of luisteraar met {@link #aan} hier. Na een
 * wijziging plant {@link Herstel#opnieuwPlannen} alles opnieuw. Gegevens blijven altijd staan.
 * Bewaard in het instellingenbestand {@link #PREFS} (gaat mee in backups). Niet in de Play-versie: daar staat alles aan.
 */
final class Modules {
    static final String PREFS = "modules";
    private static final String UIT = "uit";
    /** Hooguit zoveel id's (ruim boven het aantal modulebladen). */
    static final int MAX = 120;
    private static volatile Set<String> uitCache;

    private Modules() { }

    /** Een id van een moduleblad: kleine letters en cijfers. */
    static boolean geldig(String id) {
        if (id == null || id.isEmpty() || id.length() > 32) return false;
        if (id.charAt(0) < 'a' || id.charAt(0) > 'z') return false;
        for (int i = 0; i < id.length(); i++) {
            char ch = id.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))) return false;
        }
        return true;
    }

    /** De bewaarde lijst lezen (zuiver): alleen geldige id's, hooguit MAX; kapot = niets uit. */
    static Set<String> lees(String json) {
        TreeSet<String> s = new TreeSet<>();
        if (json == null || json.isEmpty()) return s;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length() && s.size() < MAX; i++) { String id = a.optString(i, null); if (geldig(id)) s.add(id); }
        } catch (Exception ignored) { }
        return s;
    }

    static String schrijf(Set<String> uit) {
        JSONArray a = new JSONArray();
        for (String id : new TreeSet<>(uit)) if (geldig(id)) a.put(id);
        return a.toString();
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Wat uit staat (leeg in de Play-versie). Een lezing die mislukt (bijv. vóór het ontgrendelen) wordt niet onthouden. */
    static Set<String> uit(Context c) {
        Set<String> s = uitCache;
        if (s != null) return s;
        synchronized (Modules.class) {
            if (uitCache != null) return uitCache;
            try {
                s = Collections.unmodifiableSet(Updater.viaPlay(c) ? new TreeSet<String>() : lees(prefs(c).getString(UIT, "")));
                uitCache = s;
                return s;
            } catch (Throwable t) { return Collections.emptySet(); } // nooit iets laten stoppen omdat dit niet te lezen is
        }
    }

    /** Staat deze toepassing aan? Basis, bibliotheken en onbekende id's staan altijd aan. */
    static boolean aan(Context c, String id) {
        if (c == null || id == null) return true;
        return !uit(c).contains(id);
    }

    /** Bron van Signalen uit een andere toepassing (soort → moduleblad); staat die uit, dan leest Signalen er niets uit. */
    private static final String[][] SIGNAALBRON = {{"agenda", "agenda"}, {"verjaardagen", "agenda"}, {"nieuws", "nieuws"},
            {"facturen", "facturen"}, {"notities", "notities"}, {"beveiliging", "beveiliging"}, {"pakketten", "pakketten"}, {"whatsapp", "walive"}};

    static boolean bronAan(Context c, String soort) {
        for (String[] b : SIGNAALBRON) if (b[0].equals(soort)) return aan(c, b[1]);
        return true;
    }

    /**
     * Voor een taak (eerste regel van onStartJob): staat zijn toepassing uit, dan de taak afzeggen (ook een herhalende)
     * en true; de taak doet dan niets. Zet Rene hem weer aan, dan plant {@link Herstel#opnieuwPlannen} hem opnieuw.
     */
    static boolean taakUit(JobService s, JobParameters p, String id) {
        if (aan(s, id)) return false;
        try {
            JobScheduler js = (JobScheduler) s.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null && p != null) js.cancel(p.getJobId());
        } catch (Throwable ignored) { }
        return true;
    }

    static JSONObject staat(Context c) {
        JSONObject o = new JSONObject();
        try { o.put("uit", new JSONArray(schrijf(uit(c)))); o.put("kan", !Updater.viaPlay(c)); } catch (Exception ignored) { }
        return o;
    }

    /** Aan- of uitzetten; daarna (op de draad van App.plannen) alles opnieuw plannen. */
    static synchronized JSONObject zet(Context c, String id, boolean aan) {
        if (!geldig(id) || Updater.viaPlay(c)) return staat(c);
        TreeSet<String> s = new TreeSet<>(lees(prefs(c).getString(UIT, "")));
        boolean was = s.contains(id);
        if (aan) s.remove(id); else if (s.size() < MAX) s.add(id);
        if (was == !aan) return staat(c);
        prefs(c).edit().putString(UIT, schrijf(s)).commit();
        uitCache = Collections.unmodifiableSet(new TreeSet<>(s)); // binnen dezelfde synchronized als het lezen
        App.log(c, "MODULES", id + (aan ? " aan" : " uit"));
        final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        App.plannen(() -> Herstel.opnieuwPlannen(app));
        return staat(c);
    }
}
