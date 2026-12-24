package nl.rene.tools;

import nl.rene.kern.Regio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * Podcasts: misschien gemist bij lang doorspelen 's nachts (wens van Rene, 03-12-2026). Ook zonder slaaptimer val je in
 * slaap terwijl de speler de ene aflevering na de andere afspeelt. Loopt een luisterbeurt in de avond (de avondtijden van
 * Zacht beginnen, PodcastZacht.avond; wens van Rene 15-12-2026: één avond; app-zone; gerekend vanaf het begin van de avond) al minstens de drempel (standaard 2 uur), dan telt een teken van wakker zijn maar kort
 * (WAKKER_MS): de speler bedienen (afspelen, pauze, spoelen, vorige/volgende, volume, de slaaptimer), de telefoon
 * ontgrendelen of Tools openen. Een aflevering die daarna afloopt komt op de lijst van PodcastSlaap ("Misschien gemist",
 * soort LANG), met de plek waar je laatst wakker was. In de auto telt het altijd als gehoord.
 *
 * Een luisterbeurt begint als er PodcastZacht.PAUZE_MS niets speelde; de prefs van Podcasts houden langBeurt (begin) en
 * langWakker (laatste teken) bij, zodat dat ook na het herstarten van de app klopt. Instellingen: lang (aan/uit),
 * langDrempel (minuten). Het zuivere deel is getest in PodcastSlaapTest.
 */
final class PodcastWakker {
    private PodcastWakker() { }

    /** Zo lang telt een teken van wakker zijn tijdens een lange beurt in de avond. */
    static final long WAKKER_MS = 30 * 60_000L;
    static final int DREMPEL = 120;
    static final int[] DREMPELS = {60, 90, 120, 180, 240};

    // ---------- zuiver ----------

    static int drempel(int m) { for (int d : DREMPELS) if (d == m) return m; return DREMPEL; }

    /**
     * Misschien gemist? aan = instelling, auto = in de auto, minuutVanDag in de app-zone, beurt = begin van de
     * luisterbeurt, wakker = laatste teken (0 = geen). Zuiver.
     */
    static boolean gemist(boolean aan, boolean auto, long nu, int minuutVanDag, int van, int tot, long beurt, long wakker, int drempelMin) {
        if (!aan || auto || beurt <= 0 || beurt > nu) return false;
        if (!PodcastZacht.nu(PodcastZacht.AVOND, van, tot, minuutVanDag)) return false;
        // Alleen in de avond telt: een beurt die eerder begon, telt vanaf het begin van de avond
        long nacht = nu - (long) (((minuutVanDag - van) % 1440 + 1440) % 1440) * 60_000L;
        if (nu - Math.max(beurt, nacht) < drempel(drempelMin) * 60_000L) return false;
        return wakker <= 0 || wakker > nu || nu - wakker > WAKKER_MS;
    }

    // ---------- instellingen ----------

    static JSONObject staat(Context c) {
        SharedPreferences p = Podcasts.prefs(c);
        JSONObject o = new JSONObject();
        try {
            int[] av = PodcastZacht.avond(c); // dezelfde avond als het volume en het scherm
            o.put("aan", p.getBoolean("lang", true)).put("drempel", drempel(p.getInt("langDrempel", DREMPEL)))
                    .put("van", av[0]).put("tot", av[1]).put("gedeeld", true);
        } catch (Exception ignored) { }
        return o;
    }

    static void zet(Context c, JSONObject o) {
        JSONObject nu = staat(c);
        Podcasts.prefs(c).edit().putBoolean("lang", o.optBoolean("aan", nu.optBoolean("aan")))
                .putInt("langDrempel", drempel(o.optInt("drempel", nu.optInt("drempel")))).remove("langVan").remove("langTot").apply();
    }

    // ---------- bijhouden (hoofdthread van de speler) ----------

    /** De speler begint te spelen. Vóór PodcastZacht.speelde aanroepen: na een lange pauze begint een nieuwe beurt. */
    static void speelt(Context c) {
        SharedPreferences p = Podcasts.prefs(c);
        long nu = System.currentTimeMillis();
        if (PodcastZacht.nieuweBeurt(nu, p.getLong("speeldeTot", 0)) || p.getLong("langBeurt", 0) <= 0)
            p.edit().putLong("langBeurt", nu).putLong("langWakker", nu).apply();
    }

    /** Een teken dat Rene wakker is (bediening, ontgrendelen, Tools geopend). */
    static void teken(Context c) {
        SharedPreferences p = Podcasts.prefs(c);
        long nu = System.currentTimeMillis(), oud = p.getLong("langWakker", 0);
        // Hooguit eens per TEKEN_MS schrijven: de volumeknoppen geven bij vasthouden tientallen tekens per seconde, en elk
        // schrijven zet het hele instellingenbestand van Podcasts opnieuw neer (WAKKER_MS is een half uur, dus dit scheelt niets).
        if (!nieuwTeken(nu, oud)) return;
        p.edit().putLong("langWakker", nu).apply();
    }
    static final long TEKEN_MS = 30_000;
    /** Zuiver: is een teken op {@code nu} het schrijven waard, na het vorige op {@code oud}? (een klok die terugging: ja) */
    static boolean nieuwTeken(long nu, long oud) { return oud <= 0 || nu - oud >= TEKEN_MS || nu < oud; }

    /** Het begin van de beurt (de sessie in de lijst; 0 = geen). */
    static long beurt(Context c) { return Podcasts.prefs(c).getLong("langBeurt", 0); }

    /** Nu, bij het einde van een aflevering zonder slaaptimer: misschien gemist? */
    static boolean gemistNu(Context c) {
        try {
            if (PodcastSlaap.UIT.equals(PodcastSlaap.wijze(c))) return false;
            SharedPreferences p = Podcasts.prefs(c);
            JSONObject s = staat(c);
            long nu = System.currentTimeMillis();
            return gemist(s.optBoolean("aan"), inDeAuto(c), nu, Regio.minuteOfDay(Regio.zone(c), nu), s.optInt("van"), s.optInt("tot"),
                    p.getLong("langBeurt", 0), p.getLong("langWakker", 0), s.optInt("drempel"));
        } catch (Throwable t) { return false; }
    }

    /** In de auto (Android Auto / autostand): daar luister je altijd. */
    static boolean inDeAuto(Context c) {
        try {
            android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            return ui != null && ui.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_CAR;
        } catch (Throwable t) { return false; }
    }
}
