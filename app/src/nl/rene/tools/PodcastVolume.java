package nl.rene.tools;

import nl.rene.kern.Regio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;

/**
 * Meer controle over het volume van podcasts (wens van Rene, 17-12-2026: "zoveel mogelijk de geluidsniveaus fine-tunen"):
 * <ul>
 *   <li>een hoogste volume voor de avond (dezelfde avond als Zacht beginnen, of de avondmodus): de volumeknoppen en de
 *   schuif gaan er niet voorbij (FijnVolume.begrens);</li>
 *   <li>volume per podcast: elke podcast onthoudt zijn eigen volume, apart voor overdag en de avond. Bewaard als Rene
 *   pauzeert, een aflevering afloopt of een andere podcast begint; teruggezet als een podcast begint te spelen.</li>
 * </ul>
 * Alles in de prefs van Podcasts (gaat mee in backups): podVolAan, avondMax (0 = geen grens), podVol (per podcast id:
 * {"d": promille overdag, "a": promille 's avonds, "t": laatst}). Promille van het hele volume, zodat het ook klopt als
 * Fijner volume of het aantal stappen verandert.
 */
final class PodcastVolume {
    private PodcastVolume() {}

    static final int GRENS_MIN = 5, GRENS_MAX = 100, GRENS_STAP = 5;
    /** Hooguit zoveel podcasts onthouden (de langst niet gehoorde valt eraf). */
    static final int MAX = 300;

    /** 0 (geen grens) of een veelvoud van 5 tussen 5 en 100. Zuiver. */
    static int grensPct(int p) {
        if (p < GRENS_MIN || p > GRENS_MAX) return 0;
        return Math.max(GRENS_MIN, p / GRENS_STAP * GRENS_STAP);
    }

    static boolean aan(Context c) { return Podcasts.prefs(c).getBoolean("podVolAan", false); }

    /** Is het nu avond (de tijden van De avond, ook als Zacht beginnen uit staat) of staat de avondmodus aan? */
    static boolean avond(Context c) {
        if (Avondmodus.aan(c)) return true;
        int[] av = PodcastZacht.avond(c);
        return PodcastZacht.nu(PodcastZacht.AVOND, av[0], av[1], Regio.minuteOfDay(Regio.zone(c), System.currentTimeMillis()));
    }

    /** Het hoogste volume dat nu geldt in procenten, of 0 (overdag, of geen grens ingesteld). */
    static int grens(Context c) {
        try {
            int g = grensPct(Podcasts.prefs(c).getInt("avondMax", 0));
            return g > 0 && g < 100 && avond(c) ? g : 0;
        } catch (Throwable e) { return 0; }
    }

    // ---- zuiver (PodcastVolumeTest) ----

    /** Het bewaarde volume (promille) van een podcast voor overdag of de avond, of -1. Zuiver. */
    static int uit(JSONObject kaart, String id, boolean avond) {
        if (kaart == null || id == null || id.isEmpty()) return -1;
        JSONObject o = kaart.optJSONObject(id);
        if (o == null) return -1;
        int v = o.optInt(avond ? "a" : "d", -1);
        return v < 0 || v > 1000 ? -1 : v;
    }

    /** Bewaar het volume (promille) van een podcast; hooguit MAX podcasts (de langst niet gehoorde eraf). Zuiver. */
    static JSONObject in(JSONObject kaart, String id, boolean avond, int promille, long nu) {
        JSONObject k = kaart == null ? new JSONObject() : kaart;
        if (id == null || id.isEmpty()) return k;
        try {
            JSONObject o = k.optJSONObject(id);
            if (o == null) o = new JSONObject();
            o.put(avond ? "a" : "d", Math.max(0, Math.min(1000, promille))).put("t", nu);
            k.put(id, o);
            while (k.length() > MAX) {
                String oudste = null; long t = Long.MAX_VALUE;
                for (Iterator<String> it = k.keys(); it.hasNext(); ) {
                    String x = it.next(); JSONObject y = k.optJSONObject(x);
                    long ty = y == null ? 0 : y.optLong("t", 0);
                    if (ty < t) { t = ty; oudste = x; }
                }
                if (oudste == null) break;
                k.remove(oudste);
            }
        } catch (Exception ignored) { }
        return k;
    }

    /** Wat er gezet wordt: het bewaarde volume, niet harder dan de grens van de avond (promille, of -1 = geen). Zuiver. */
    static int doel(int bewaard, int grensPct) {
        if (bewaard < 0) return -1;
        return grensPct > 0 ? Math.min(bewaard, grensPct * 10) : bewaard;
    }

    /**
     * Als doel(), en zette zacht beginnen of de avondmodus het volume net zacht (alleenOmlaag), dan alleen als het bewaarde
     * volume zachter is dan nu (nu = promille, -1 = onbekend): zacht beginnen gaat alleen omlaag. Zuiver.
     */
    static int doel(int bewaard, int grensPct, int nu, boolean alleenOmlaag) {
        int d = doel(bewaard, grensPct);
        if (d < 0 || !alleenOmlaag) return d;
        return nu >= 0 && d < nu ? d : -1;
    }

    // ---- met de telefoon ----

    private static JSONObject kaart(SharedPreferences p) {
        try { return new JSONObject(p.getString("podVol", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Het volume van nu onthouden voor deze podcast (pauze, einde, een andere podcast). */
    static void bewaar(Context c, String id) {
        try {
            if (id == null || id.isEmpty() || !aan(c) || Cast.active()) return; // casten: het volume van de Chromecast, niet van de telefoon
            int[] s = FijnVolume.schuif(c);
            if (s[1] <= 0) return;
            SharedPreferences p = Podcasts.prefs(c);
            JSONObject k = in(kaart(p), id, avond(c), Math.round(s[0] * 1000f / s[1]), System.currentTimeMillis());
            p.edit().putString("podVol", k.toString()).putString("podVolVan", sleutel(id, avond(c))).apply();
        } catch (Throwable ignored) { }
    }

    /** De podcast waarvan het volume het laatst bewaard of gezet is: alleen een andere podcast krijgt zijn eigen volume,
     *  zodat wat Rene tijdens een pauze of bij klaarzetten aan het volume deed blijft (ook bij een andere aflevering). */
    static boolean zelfde(Context c, String id) { return sleutel(id, avond(c)).equals(Podcasts.prefs(c).getString("podVolVan", "")); }
    /** Podcast en dagdeel samen: overdag en 's avonds tellen apart (van de avond naar de ochtend = weer het eigen volume). Zuiver. */
    static String sleutel(String id, boolean avond) { return (id == null ? "" : id) + (avond ? "|a" : "|d"); }

    /** Deze podcast begint te spelen: zijn eigen volume terug (hoofdthread). zacht = zacht beginnen zette het net zacht
     *  (dan alleen zachter, net als met de avondmodus). Geeft true als het volume gezet is. */
    static boolean zet(Context c, String id, boolean zacht) {
        try {
            if (id == null || id.isEmpty() || !aan(c) || Cast.active()) return false;
            boolean av = avond(c);
            int[] s = FijnVolume.schuif(c);
            int nu = s[1] > 0 ? Math.round(s[0] * 1000f / s[1]) : -1;
            int d = doel(uit(kaart(Podcasts.prefs(c)), id, av), grens(c), nu, zacht || Avondmodus.aan(c));
            Podcasts.prefs(c).edit().putString("podVolVan", sleutel(id, av)).apply();
            if (d < 0 || d == nu) return false;
            FijnVolume.schuifNaar(c, d, 1000, false);
            App.log(c, "PODCAST", "volume van deze podcast: " + (av ? "avond" : "overdag"));
            return true;
        } catch (Throwable e) { return false; }
    }

    /** Voor het scherm: {"aan":bool,"avondMax":pct,"aantal":n,"nuAvond":bool,"grensNu":pct}. */
    static JSONObject staat(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences p = Podcasts.prefs(c);
            o.put("aan", aan(c)).put("avondMax", grensPct(p.getInt("avondMax", 0))).put("aantal", kaart(p).length())
                    .put("nuAvond", avond(c)).put("grensNu", grens(c)).put("min", GRENS_MIN).put("max", GRENS_MAX).put("stap", GRENS_STAP);
        } catch (Exception ignored) { }
        return o;
    }

    /** Uit de interface: {"aan":bool} en/of {"avondMax":pct} en/of {"vergeet":true}. */
    static void zetten(Context c, JSONObject o) {
        SharedPreferences.Editor ed = Podcasts.prefs(c).edit();
        if (o.has("aan")) ed.putBoolean("podVolAan", o.optBoolean("aan"));
        if (o.has("avondMax")) ed.putInt("avondMax", grensPct(o.optInt("avondMax")));
        if (o.optBoolean("vergeet")) ed.remove("podVol");
        ed.apply();
    }
}
