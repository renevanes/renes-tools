package nl.rene.tools;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.TimeZone;

/**
 * Scherm 's avonds zacht (wens van Rene, 01-12-2026), zoals Zacht beginnen bij het volume: zodra het avond wordt (als
 * Tools donker wordt, of op vaste tijden) zet Tools de helderheid van de hele telefoon één keer op een lage stand. Daarna
 * is de helderheid van Rene: zet hij hem hoger, dan blijft dat zo. Android kan de automatische helderheid niet begrenzen;
 * daarom gaat die 's avonds uit (vaste lage stand) en 's ochtends, als Rene dat wil, weer aan, met de oude stand terug.
 * Alleen omlaag: staat het scherm al lager, dan verandert er niets. Vraagt de toestemming "Systeeminstellingen wijzigen"
 * (WRITE_SETTINGS, door Rene zelf te geven); zonder die toestemming gebeurt er niets. Niet in de Play-versie.
 * Instellingen in het instellingenbestand "helderheid" (gaan mee in backups); wat er deze avond gebeurde staat in
 * dezelfde prefs maar gaat niet mee (AppData.KEY_SKIP). Zuiver deel getest in HelderheidTest.
 */
final class Helderheid {

    private Helderheid() { }

    static final String ACTION = "nl.rene.tools.HELDERHEID";
    private static final int REQ = 4932;
    static final String WANNEER_THEMA = "thema", WANNEER_TIJDEN = "tijden";
    /** Stand van het scherm in procent van de schuif (1–100) en de standaard. */
    static final int MIN_PCT = 1, MAX_PCT = 60, STANDAARD_PCT = 5;
    /** Zonder vaste grens (Tools volgt de telefoon): zo vaak kijken of het donker werd. */
    static final long KIJK_MS = 30 * 60_000L;

    static final int NIETS = 0, ZET = 1, TERUG = 2;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("helderheid", Context.MODE_PRIVATE); }

    // ---------- zuiver ----------

    /** Is het nu avond? thema: als Tools donker is; tijden: van–tot (minuten na middernacht, over middernacht heen). */
    static boolean avond(String wanneer, boolean themaDonker, int van, int tot, int nu) {
        if (!WANNEER_TIJDEN.equals(wanneer)) return themaDonker;
        if (van == tot) return false;
        return van < tot ? nu >= van && nu < tot : nu >= van || nu < tot;
    }

    /**
     * Avond volgens het thema van Tools, zonder "tijdelijk andersom" (de maan in Nieuws is geen avond):
     * 1 = avond, 0 = dag, -1 = het thema wisselt nooit vanzelf (vast Licht of Donker): dan niets doen.
     * Bij Systeem telt donker pas na een keer licht gezien (zagDag): een telefoon die altijd donker staat is geen avond.
     * Een avond die al toegepast is, loopt door tot het echt licht is (toegepast).
     */
    static int themaAvond(String modus, boolean donkerZonderTmp, boolean zagDag, boolean toegepast) {
        if ("light".equals(modus) || "dark".equals(modus)) return -1;
        if ("time".equals(modus) || "sun".equals(modus)) return donkerZonderTmp ? 1 : 0;
        return donkerZonderTmp && (zagDag || toegepast) ? 1 : 0;
    }

    /** Na een keer kijken: nog steeds licht gezien? Alleen echt licht telt (bij Systeem kan "geen avond" ook donker zijn). */
    static boolean zagDagNa(boolean zagDag, boolean donkerZonderTmp) { return zagDag || !donkerZonderTmp; }

    /** Wat er moet gebeuren: één keer zetten bij het begin van de avond, terug (of alleen vergeten) als het geen avond meer is. */
    static int stap(boolean aan, boolean avond, boolean toegepast) {
        if (aan && avond && !toegepast) return ZET;
        if (toegepast && (!avond || !aan)) return TERUG;
        return NIETS;
    }

    /** Procent van de schuif naar de waarde van Android (0–max; meestal 255, bij sommige merken meer). */
    static int waarde(int pct) { return waarde(pct, 255); }
    static int waarde(int pct, int max) {
        int p = Math.max(MIN_PCT, Math.min(MAX_PCT, pct));
        return Math.max(1, Math.round(p * (max > 0 ? max : 255) / 100f));
    }

    /** Het hoogste getal dat deze telefoon voor de helderheid gebruikt (de meeste 255; sommige merken 1023, 2047 of 4095). */
    static int max() {
        try {
            android.content.res.Resources r = android.content.res.Resources.getSystem();
            int id = r.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android");
            int m = id != 0 ? r.getInteger(id) : 0;
            return m >= 255 && m <= 65535 ? m : 255;
        } catch (Throwable t) { return 255; }
    }

    /** Ochtend: wat terug moet. Bit 1 = de oude stand, bit 2 = automatische helderheid weer aan. */
    static final int TERUG_STAND = 1, TERUG_AUTO = 2;
    static int ochtend(boolean handNu, int nu, int gezet, int oudModusAuto) {
        if (!handNu) return 0; // Rene zette de automatische helderheid zelf weer aan: niets te doen
        int r = 0;
        if (Math.abs(nu - gezet) <= 1) r |= TERUG_STAND; // de stand die Tools zette staat er nog
        if (oudModusAuto == 1) r |= TERUG_AUTO; // Tools zette de automatische helderheid uit: die komt terug, ook als Rene de stand veranderde
        return r;
    }

    /** "20:00" → 1200; ongeldig = d. */
    static int minuut(String hm, int d) {
        try {
            String[] p = hm.trim().split(":");
            int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) return d;
            return h * 60 + m;
        } catch (Exception e) { return d; }
    }

    // ---------- instellingen ----------

    static JSONObject keuze(Context c) {
        SharedPreferences p = prefs(c);
        try {
            return new JSONObject().put("aan", p.getBoolean("aan", false))
                    .put("wanneer", WANNEER_TIJDEN.equals(p.getString("wanneer", WANNEER_THEMA)) ? WANNEER_TIJDEN : WANNEER_THEMA)
                    .put("van", p.getString("van", "20:00")).put("tot", p.getString("tot", "07:00"))
                    .put("pct", Math.max(MIN_PCT, Math.min(MAX_PCT, p.getInt("pct", STANDAARD_PCT))))
                    .put("terug", p.getBoolean("terug", true));
        } catch (Exception e) { return new JSONObject(); }
    }

    /** Bewaren (alleen bekende velden, gecontroleerd); toepassen daarna met pas (op een eigen draad). */
    static void bewaar(Context c, JSONObject o) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (o.has("aan")) e.putBoolean("aan", o.optBoolean("aan"));
        if (o.has("wanneer")) e.putString("wanneer", WANNEER_TIJDEN.equals(o.optString("wanneer")) ? WANNEER_TIJDEN : WANNEER_THEMA);
        if (o.has("van") && minuut(o.optString("van"), -1) >= 0) e.putString("van", o.optString("van").trim());
        if (o.has("tot") && minuut(o.optString("tot"), -1) >= 0) e.putString("tot", o.optString("tot").trim());
        if (o.has("pct")) e.putInt("pct", Math.max(MIN_PCT, Math.min(MAX_PCT, o.optInt("pct", STANDAARD_PCT))));
        if (o.has("terug")) e.putBoolean("terug", o.optBoolean("terug"));
        if (o.has("aan") && o.optBoolean("aan")) e.putBoolean("zagDag", false); // Systeem: pas na een keer licht
        e.commit();
    }

    static boolean mag(Context c) {
        if (Updater.viaPlay(c)) return false;
        try { return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(c); } catch (Throwable t) { return false; }
    }

    /** Toestand voor de interface. */
    static JSONObject stand(Context c) {
        JSONObject o = keuze(c);
        try {
            o.put("kan", !Updater.viaPlay(c)).put("mag", mag(c)).put("toegepast", prefs(c).getBoolean("toegepast", false))
                    .put("gezet", prefs(c).getInt("gezet", -1) >= 0).put("avond", nuAvond(c) == 1).put("nooit", nuAvond(c) < 0).put("volgende", volgende(c, System.currentTimeMillis()));
        } catch (Exception ignored) { }
        return o;
    }

    /** 1 = avond, 0 = dag, -1 = wordt nooit vanzelf avond (thema vast Licht of Donker). Bij het thema: ook zagDag bijwerken. */
    private static int nuAvond(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        java.util.Calendar k = Regio.cal(c, now);
        int nu = k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
        if (WANNEER_TIJDEN.equals(p.getString("wanneer", WANNEER_THEMA)))
            return avond(WANNEER_TIJDEN, false, minuut(p.getString("van", "20:00"), 1200), minuut(p.getString("tot", "07:00"), 420), nu) ? 1 : 0;
        String json = zonderTmp(Thema.get(c));
        boolean donker = Thema.dark(json, now, nu, HomeActivity.night(c));
        boolean zag = p.getBoolean("zagDag", false);
        if (zagDagNa(zag, donker) != zag) { p.edit().putBoolean("zagDag", true).commit(); zag = true; }
        return themaAvond(ThemaNacht.modus(json), donker, zag, p.getBoolean("toegepast", false));
    }

    /** Het thema zonder "tijdelijk andersom". */
    static String zonderTmp(String json) {
        if (json == null || json.isEmpty()) return json;
        try { JSONObject o = new JSONObject(json); o.remove("tmp"); return o.toString(); } catch (Exception e) { return json; }
    }

    // ---------- toepassen ----------

    /** Kijken of het avond werd of voorbij is, en de wekker voor de volgende keer. Mag vaker. */
    static synchronized void pas(Context c) {
        if (c == null) return;
        try {
            SharedPreferences p = prefs(c);
            proefHerstel(c, p);
            boolean aan = p.getBoolean("aan", false) && !Updater.viaPlay(c);
            int avond = nuAvond(c);
            if (!proefBezig) { // tijdens een proef niets: die zet zelf alles terug en kijkt daarna opnieuw
                int wat = stap(aan, avond == 1, p.getBoolean("toegepast", false));
                if (wat == ZET && mag(c)) zetLaag(c, p);
                else if (wat == TERUG) zetTerug(c, p);
            }
            plan(c, aan);
        } catch (Throwable e) {
            App.log(c, "HELDERHEID", "toepassen mislukt: " + e.getClass().getSimpleName());
        }
    }

    private static void zetLaag(Context c, SharedPreferences p) {
        ContentResolver cr = c.getContentResolver();
        int modus = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        int nu = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128);
        int doel = waarde(p.getInt("pct", STANDAARD_PCT), max());
        boolean auto = modus == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        SharedPreferences.Editor e = p.edit().putBoolean("toegepast", true).putBoolean("zagDag", false).putInt("oudModus", modus).putInt("oudWaarde", nu);
        if (!auto && nu <= doel) { e.putInt("gezet", -1).commit(); return; } // al zo laag: alleen omlaag
        e.putInt("gezet", doel).commit(); // eerst vastleggen: stopt de app hierna, dan weet de ochtend nog wat terug moet
        if (auto) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, doel);
        App.log(c, "HELDERHEID", "avond: scherm zacht");
    }

    /** Het is weer dag (of het staat uit): de oude stand terug als Rene dat wil, en vergeten wat er gezet was. */
    private static void zetTerug(Context c, SharedPreferences p) {
        int gezet = p.getInt("gezet", -1), oudModus = p.getInt("oudModus", -1), oudWaarde = p.getInt("oudWaarde", -1);
        if (p.getBoolean("terug", true) && gezet >= 0) {
            if (!mag(c)) return; // toestemming (even) weg: onthouden wat terug moet, tot het weer mag
            ContentResolver cr = c.getContentResolver();
            int modus = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            int nu = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, gezet);
            // De stand die Rene 's avonds zelf koos blijft van hem; de automatische helderheid die Tools uitzette komt wel terug
            int r = ochtend(modus == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, nu, gezet,
                    oudModus == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC ? 1 : 0);
            if ((r & TERUG_STAND) != 0 && oudWaarde >= 0) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, oudWaarde);
            if ((r & TERUG_AUTO) != 0) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
            if (r != 0) App.log(c, "HELDERHEID", "ochtend: helderheid terug");
        }
        p.edit().putBoolean("toegepast", false).remove("gezet").remove("oudModus").remove("oudWaarde").commit();
    }

    private static volatile boolean proefBezig;

    /**
     * Even laten zien hoe zacht het wordt (PROEF_MS), daarna precies terug zoals het was. De oude stand staat eerst in de
     * prefs (commit): stopt de app tijdens de proef, dan zet pas (bij het starten, de volgende wekker) hem terug.
     * false = mag niet of loopt al.
     */
    static boolean proef(Context c, android.os.Handler h) {
        synchronized (Helderheid.class) {
            if (proefBezig || !mag(c)) return false;
            try {
                ContentResolver cr = c.getContentResolver();
                int modus = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                int nu = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128);
                int doel = waarde(prefs(c).getInt("pct", STANDAARD_PCT), max());
                prefs(c).edit().putInt("proefModus", modus).putInt("proefWaarde", nu).putInt("proefDoel", doel).commit();
                proefBezig = true;
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, doel);
                h.postDelayed(() -> new Thread(App.veilig(() -> {
                    synchronized (Helderheid.class) { proefBezig = false; proefHerstel(c, prefs(c)); }
                    pas(c);
                }), "helderheid").start(), PROEF_MS);
                return true;
            } catch (Throwable t) { proefBezig = false; proefHerstel(c, prefs(c)); return false; }
        }
    }

    /** Een proef die niet meer loopt (klaar, of de app stopte): terug zoals het was, als de stand nog die van de proef is. */
    private static void proefHerstel(Context c, SharedPreferences p) {
        if (proefBezig || !p.contains("proefDoel")) return;
        if (!mag(c)) return; // toestemming (even) weg: onthouden, tot het weer mag
        try {
            {
                ContentResolver cr = c.getContentResolver();
                int modus = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                int nu = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1);
                if (modus == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL && Math.abs(nu - p.getInt("proefDoel", -9)) <= 1) {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, p.getInt("proefWaarde", nu));
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, p.getInt("proefModus", modus));
                }
            }
        } catch (Throwable ignored) { }
        p.edit().remove("proefModus").remove("proefWaarde").remove("proefDoel").commit();
    }
    static final long PROEF_MS = 4000;

    /** Wanneer het de volgende keer avond of dag kan worden (ms), 0 = nooit vanzelf. */
    static long volgende(Context c, long now) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("aan", false)) return 0;
        TimeZone tz = Regio.zone(c);
        if (WANNEER_TIJDEN.equals(p.getString("wanneer", WANNEER_THEMA))) {
            long best = Long.MAX_VALUE;
            for (int g : new int[]{minuut(p.getString("van", "20:00"), 1200), minuut(p.getString("tot", "07:00"), 420)}) {
                long t = Regio.nextAt(tz, g / 60, g % 60, 0, now);
                if (t > 0) best = Math.min(best, t);
            }
            return best == Long.MAX_VALUE ? 0 : best;
        }
        String json = zonderTmp(Thema.get(c));
        long t = ThemaNacht.volgende(json, now, tz);
        if (t > 0) return t;
        String m = ThemaNacht.modus(json);
        // Licht of Donker wisselen niet vanzelf; Systeem volgt de telefoon (geen moment bekend): af en toe kijken
        return "light".equals(m) || "dark".equals(m) ? 0 : now + KIJK_MS;
    }

    private static void plan(Context c, boolean aan) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ, new Intent(c, AlarmReceiver.class).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long t = aan ? volgende(c, System.currentTimeMillis()) : 0;
        if (t <= 0) { am.cancel(pi); return; }
        // Zonder wekken (RTC): het scherm hoeft pas zacht als het aan is; precies als dat mag, anders binnen tien minuten
        long op = t + 5_000L;
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, op, pi);
        else am.setWindow(AlarmManager.RTC, op, 10 * 60_000L, pi);
    }
}
