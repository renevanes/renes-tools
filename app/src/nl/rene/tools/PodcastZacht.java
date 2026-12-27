package nl.rene.tools;

import nl.rene.kern.Regio;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;

import org.json.JSONObject;

/**
 * Zacht beginnen (wens van Rene, 28-11-2026): begint een luisterbeurt in de avond (of altijd), dan zet de speler het
 * volume eerst op een zacht niveau: zacht, maar nog net hoorbaar. Alleen aan het begin van een beurt (er speelde een
 * tijd niets): daarna is het volume van Rene, ook als de speler vanzelf doorgaat met de volgende aflevering. Het volume
 * gaat alleen omlaag, of van stil naar het zachte niveau; wat al zachter staat blijft zo. Niet in de auto en niet als
 * het volume op het toestel vast staat. Het zuivere deel is getest in PodcastZachtTest.
 *
 * Opnieuw zacht (wens van Rene, 12-12-2026: na een herstart ging het volume steeds terug naar zacht, ook als hij het
 * tussendoor zelf hoger zette): `zachtOpnieuw` = beurt (standaard, keuze van Rene: elke nieuwe beurt), eigen (niet opnieuw
 * als het volume op dezelfde avond en dezelfde uitgang harder staat dan Tools het liet) of avond (één keer per avond). Hoe lang
 * niets spelen een nieuwe beurt is, kiest Rene met `zachtPauze` (minuten, PAUZES; 0 = direct, elke keer afspelen, maar
 * niet als de speler vanzelf de volgende aflevering begint). PodcastWakker houdt PAUZE_MS.
 */
final class PodcastZacht {
    private PodcastZacht() { }

    static final String AVOND = "avond", ALTIJD = "altijd", UIT = "uit";
    static final int VAN = 20 * 60, TOT = 7 * 60, PCT = 7, PCT_MIN = 1, PCT_MAX = 40;
    /** Zo lang niets gespeeld = een nieuwe luisterbeurt. */
    static final long PAUZE_MS = 30 * 60_000L;
    static final String EIGEN = "eigen", PER_AVOND = "avond", BEURT = "beurt";
    static final int[] PAUZES = { 0, 5, 15, 30, 60, 120, 240 }; // 0 = direct: elke keer dat Rene weer afspeelt
    static final int PAUZE = 30;

    // ---- zuiver ----

    static String wijze(String w) { return ALTIJD.equals(w) || UIT.equals(w) ? w : AVOND; }
    static int minuut(int m, int std) { return m < 0 || m >= 24 * 60 ? std : m; }
    static int pct(int p) { return p < PCT_MIN || p > PCT_MAX ? PCT : p; }
    static String opnieuw(String o) { return PER_AVOND.equals(o) || EIGEN.equals(o) ? o : BEURT; }
    static int pauze(int m) { for (int k : PAUZES) if (k == m) return m; return PAUZE; }

    /** Bij welke avond hoort dit moment: loopt het venster over middernacht, dan hoort de nacht (vóór `tot`) bij de dag
     *  ervoor. Geeft een moment op die dag (vlak voor middernacht), ook goed bij de wissel van zomer- naar wintertijd. */
    static long avondMoment(String wijze, int van, int tot, long nu, int minuutVanDag) {
        return AVOND.equals(wijze(wijze)) && van > tot && minuutVanDag < tot ? nu - (minuutVanDag + 1) * 60_000L : nu;
    }

    /** Een volume op een andere schaal (fijn of de stappen van Android) omrekenen naar de schaal van nu; -1 = onbekend. */
    static int omrekenen(int waarde, int schaal, int nuSchaal) {
        if (waarde < 0 || schaal <= 0 || nuSchaal <= 0) return -1;
        return schaal == nuSchaal ? waarde : Math.round(waarde * (float) nuSchaal / schaal);
    }

    /**
     * Mag het volume bij deze nieuwe beurt opnieuw zacht? `zelfdeAvond`: Tools keek op deze avond al eens; `zelfdeUitgang`:
     * het geluid gaat nog naar dezelfde soort uitgang (luidspreker of niet) als toen; `gezet`: het volume dat Tools toen liet
     * (-1 = onbekend); `nu`: het volume van nu.
     */
    static boolean magOpnieuw(String keuze, boolean zelfdeAvond, boolean zelfdeUitgang, int gezet, int nu) {
        keuze = opnieuw(keuze);
        if (BEURT.equals(keuze) || !zelfdeAvond) return true;
        if (PER_AVOND.equals(keuze)) return false;
        return !zelfdeUitgang || gezet < 0 || nu <= gezet; // eigen: harder dan Tools het liet = Rene koos zelf
    }

    /** Als magOpnieuw, maar werd het volume na het klaarzetten buiten Tools om harder (intussenHarder), dan altijd: dezelfde
     *  beurt, en geen keuze van Rene. Zuiver. */
    static boolean magNu(boolean intussenHarder, String keuze, boolean zelfdeAvond, boolean zelfdeUitgang, int gezet, int nu) {
        return intussenHarder || magOpnieuw(keuze, zelfdeAvond, zelfdeUitgang, gezet, nu);
    }

    /** Telt dit als de keer van deze avond (eigen, avond)? Pas bij echt afspelen, niet bij klaarzetten of alleen de speler
     *  openen, en niet na het einde van de avond (klaargezet om 06:55, afgespeeld om 07:05). Zuiver. */
    static boolean noteerAvond(boolean vooraf, String keuze, boolean inAvond) { return inAvond && (!vooraf || BEURT.equals(opnieuw(keuze))); }

    /** Geldt zacht beginnen op dit moment van de dag (minuten sinds middernacht)? Van 20:00 tot 07:00 loopt over de nacht. */
    static boolean nu(String wijze, int van, int tot, int minuutVanDag) {
        wijze = wijze(wijze);
        if (UIT.equals(wijze)) return false;
        if (ALTIJD.equals(wijze)) return true;
        if (van == tot) return true;
        return van < tot ? minuutVanDag >= van && minuutVanDag < tot : minuutVanDag >= van || minuutVanDag < tot;
    }

    /** Een nieuwe luisterbeurt: er speelde nog niets, of langer dan PAUZE_MS niet (of de klok is teruggezet). */
    static boolean nieuweBeurt(long nu, long speeldeTot) { return nieuweBeurt(nu, speeldeTot, PAUZE_MS); }
    static boolean nieuweBeurt(long nu, long speeldeTot, long pauzeMs) { return speeldeTot <= 0 || speeldeTot > nu || nu - speeldeTot >= pauzeMs; }

    /** Het zachte niveau op een schaal van 0..max: minstens 1 (hoorbaar). */
    static int niveau(int max, int pct) { return max <= 0 ? 0 : Math.max(1, Math.min(max, Math.round(max * pct(pct) / 100f))); }

    /** Waar het volume heen moet, of -1 als het zo blijft: alleen omlaag, of van stil naar het zachte niveau. */
    static int doel(int nu, int max, int pct) {
        int z = niveau(max, pct);
        if (max <= 0 || z <= 0) return -1;
        return nu > z || nu <= 0 ? z : -1;
    }

    // ---- instellingen (in de instellingen van Podcasts) ----

    static JSONObject staat(Context c) {
        SharedPreferences p = Podcasts.prefs(c);
        JSONObject o = new JSONObject();
        try {
            int[] s = FijnVolume.schuif(c);
            o.put("wijze", wijze(p.getString("zacht", AVOND))).put("van", minuut(p.getInt("zachtVan", VAN), VAN)).put("tot", minuut(p.getInt("zachtTot", TOT), TOT))
                    .put("pct", pct(p.getInt("zachtPct", PCT))).put("luidspreker", p.getBoolean("zachtLuidspreker", false))
                    .put("opnieuw", opnieuw(p.getString("zachtOpnieuw", BEURT))).put("pauze", pauze(p.getInt("zachtPauze", PAUZE))).put("pauzes", new org.json.JSONArray(PAUZES))
                    .put("min", PCT_MIN).put("max", PCT_MAX).put("nuPct", s[1] > 0 ? Math.round(s[0] * 100f / s[1]) : -1);
        } catch (Exception ignored) { }
        return o;
    }

    /**
     * De avond (wens van Rene, 15-12-2026: één avond voor het volume en het scherm): van en tot in minuten na middernacht,
     * wandklok in de app-zone. Zacht beginnen en Scherm 's avonds zacht (Helderheid) gebruiken dezelfde tijden.
     */
    static int[] avond(Context c) {
        SharedPreferences p = Podcasts.prefs(c);
        return new int[]{ minuut(p.getInt("zachtVan", VAN), VAN), minuut(p.getInt("zachtTot", TOT), TOT) };
    }

    /** Alleen bewaren (wie Helderheid zelf al laat kijken, zoals helderheidZet). */
    static void bewaarAvond(Context c, int van, int tot) {
        Podcasts.prefs(c).edit().putInt("zachtVan", minuut(van, VAN)).putInt("zachtTot", minuut(tot, TOT)).commit();
    }

    /** Andere avondtijden: bewaren en het scherm meteen opnieuw laten kijken (een eigen draad). */
    static void zetAvond(Context c, int van, int tot) {
        bewaarAvond(c, van, tot);
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        new Thread(App.veilig(() -> Helderheid.pas(app)), "helderheid").start();
    }

    static void zet(Context c, JSONObject o) {
        JSONObject nu = staat(c);
        int[] av = avond(c);
        int van = minuut(o.optInt("van", av[0]), VAN), tot = minuut(o.optInt("tot", av[1]), TOT);
        if (van != av[0] || tot != av[1]) zetAvond(c, van, tot);
        Podcasts.prefs(c).edit().putString("zacht", wijze(o.optString("wijze", nu.optString("wijze"))))
                .putInt("zachtPct", pct(o.optInt("pct", nu.optInt("pct")))).putBoolean("zachtLuidspreker", o.optBoolean("luidspreker", nu.optBoolean("luidspreker")))
                .putString("zachtOpnieuw", opnieuw(o.optString("opnieuw", nu.optString("opnieuw")))).putInt("zachtPauze", pauze(o.optInt("pauze", nu.optInt("pauze")))).apply();
    }

    /** De speler speelt (of hield net op): vanaf hier telt de pauze. */
    static void speelde(Context c) { Podcasts.prefs(c).edit().putLong("speeldeTot", System.currentTimeMillis()).apply(); }

    /** Zo lang na het klaarzetten telt dat als het begin van de beurt: dan bij Afspelen niet nog eens zacht. */
    static final long VOORAF_MS = 15 * 60_000L;

    /** Zuiver: zette het klaarzetten het volume al voor deze beurt (hooguit VOORAF_MS geleden)? */
    static boolean alVooraf(long vooraf, long nu) { return vooraf > 0 && vooraf <= nu && nu - vooraf < VOORAF_MS; }

    /**
     * Zuiver: staat het volume nu harder dan Rene of Tools het na het klaarzetten liet (gezet, op zijn eigen schaal)? Dan
     * deed iets anders dat (een andere app, een ander apparaat). Naar boven afgerond, zodat omrekenen nooit "harder" geeft.
     */
    static boolean harder(int nu, int nuSchaal, int gezet, int schaal) {
        if (nu < 0 || nuSchaal <= 0 || gezet < 0 || schaal <= 0) return false;
        return nu > (int) (((long) gezet * nuSchaal + schaal - 1) / schaal);
    }

    /** Is het volume al gezet bij het klaarzetten, en sindsdien niet buiten Tools om harder geworden? */
    private static boolean nogVooraf(Context c, SharedPreferences p, long nu) {
        if (!alVooraf(p.getLong("zachtVooraf", 0), nu)) return false;
        long sinds = android.os.SystemClock.elapsedRealtime() - knopT;
        if (knopT > 0 && sinds >= 0 && sinds < KNOP_MS) return true; // net nog zelf met de knoppen: Android voert die iets later uit
        int[] s = FijnVolume.schuifVers(c);
        return !harder(s[0], s[1], p.getInt("zachtEigen", -1), p.getInt("zachtEigenSchaal", 0));
    }

    /** Een volumeknop die Android zelf uitvoert (in Tools, buiten FijnVolume om): zo lang kan het duren tot de nieuwe stand te lezen is. */
    static final long KNOP_MS = 1500, KNOP_LEES_MS = 700;
    private static long knopT; // elapsedRealtime van die laatste druk; hoofdthread
    static void knop() { knopT = android.os.SystemClock.elapsedRealtime(); }

    /** Rene veranderde zelf het volume in Tools (knoppen of schuif): na het klaarzetten is dat het volume dat blijft, ook
     *  weer VOORAF_MS lang. Hoofdthread. */
    static void zelfGezet(Context c) {
        try {
            SharedPreferences p = Podcasts.prefs(c);
            long nu = System.currentTimeMillis();
            if (!alVooraf(p.getLong("zachtVooraf", 0), nu)) return;
            int[] s = FijnVolume.schuifVers(c);
            p.edit().putLong("zachtVooraf", nu).putInt("zachtEigen", s[0]).putInt("zachtEigenSchaal", s[1]).apply();
        } catch (Throwable ignored) { }
    }

    /**
     * Aan het begin van een luisterbeurt aanroepen (hoofdthread, vóór het starten). Geeft true als het volume zacht gezet is.
     */
    static boolean begin(Context c) { return begin(c, false); }

    /**
     * Een aflevering is klaargezet in de speler (wens van Rene, 15-12-2026: het volume stond dan nog niet zacht), of de grote
     * speler staat open met een gepauzeerde aflevering (27-12-2026: daar stond het volume nog op zijn hoogst): het begin
     * van de beurt al nu, zodat de schuif en het volume meteen kloppen. Niet als er iets speelt (ook een andere app). Wat
     * Rene daarna zelf aan het volume doet blijft: Afspelen zet het binnen VOORAF_MS niet nog eens zacht, behalve als het intussen buiten Tools
     * om harder werd (nogVooraf). Hoofdthread.
     */
    static boolean vooraf(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null || am.isMusicActive() || FijnVolume.speler() != null || Cast.active()) return false;
            // Tijdens een oproep, of gepauzeerd door ander geluid (gaat vanzelf verder): dat is geen nieuwe beurt
            if (am.getMode() != AudioManager.MODE_NORMAL || PodcastService.wachtOpGeluid()) return false;
            String ps = PodcastService.status, rs = RadioService.status;
            if ("playing".equals(ps) || "connecting".equals(ps) || "playing".equals(rs) || "connecting".equals(rs)) return false;
            // Net al een keer klaargezet (een andere aflevering aangetikt): dezelfde beurt, het volume is nu van Rene
            if (nogVooraf(c, Podcasts.prefs(c), System.currentTimeMillis())) return false;
            return begin(c, true);
        } catch (Throwable e) { return false; }
    }

    private static boolean begin(Context c, boolean vooraf) {
        try {
            SharedPreferences p = Podcasts.prefs(c);
            long nu = System.currentTimeMillis();
            if (!nieuweBeurt(nu, p.getLong("speeldeTot", 0), pauze(p.getInt("zachtPauze", PAUZE)) * 60_000L)) return false;
            String w = wijze(p.getString("zacht", AVOND));
            int van = minuut(p.getInt("zachtVan", VAN), VAN), tot = minuut(p.getInt("zachtTot", TOT), TOT);
            java.util.TimeZone tz = Regio.zone(c);
            String avond = Regio.dayKey(tz, avondMoment(w, van, tot, nu, Regio.minuteOfDay(tz, nu)));
            boolean klaargezet = alVooraf(p.getLong("zachtVooraf", 0), nu);
            if (!vooraf && klaargezet && nogVooraf(c, p, nu)) {
                SharedPreferences.Editor ed = p.edit().remove("zachtVooraf");
                if (noteerAvond(false, BEURT, nu(w, van, tot, Regio.minuteOfDay(tz, nu)))) ed.putString("zachtAvond", avond);
                ed.apply();
                App.log(c, "PODCAST", "zacht beginnen: al bij klaarzetten"); return false;
            }
            boolean avm = Avondmodus.aan(c); // de avondmodus op afroep: elke beurt zacht, ook overdag of met Zacht beginnen uit
            if (!avm && !nu(w, van, tot, Regio.minuteOfDay(tz, nu))) return false;
            // Vanaf hier een regel in het logboek (vaste woorden): zo is na te gaan of het volume zacht ging en waarom niet
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null || am.isVolumeFixed()) { niet(c, vooraf, "volume vast"); return false; }
            android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            if (ui != null && ui.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_CAR) { niet(c, vooraf, "in de auto"); return false; }
            boolean ls = opLuidspreker(am);
            if (p.getBoolean("zachtLuidspreker", false) && !ls) { niet(c, vooraf, "geen luidspreker"); return false; }
            int[] s = FijnVolume.schuifVers(c);
            boolean zelfde = avond.equals(p.getString("zachtAvond", "")), zelfdeUit = p.getBoolean("zachtLs", ls) == ls;
            int gezet = omrekenen(p.getInt("zachtGezet", -1), p.getInt("zachtSchaal", 0), s[1]);
            String keuze = opnieuw(p.getString("zachtOpnieuw", BEURT));
            // klaargezet en hier: intussen buiten Tools om harder geworden (anders nogVooraf)
            if (!magNu(klaargezet, keuze, zelfde, zelfdeUit, gezet, s[0])) {
                niet(c, vooraf, "eigen volume van deze avond"); return false;
            }
            int doel = doel(s[0], s[1], p.getInt("zachtPct", PCT));
            SharedPreferences.Editor ed = p.edit();
            if (noteerAvond(vooraf, keuze, true)) ed.putString("zachtAvond", avond); // alleen kijken verbruikt de ene keer van deze avond niet
            ed.putBoolean("zachtLs", ls).putInt("zachtGezet", doel < 0 ? s[0] : doel).putInt("zachtSchaal", s[1]);
            if (vooraf) ed.putLong("zachtVooraf", nu).putInt("zachtEigen", doel < 0 ? s[0] : doel).putInt("zachtEigenSchaal", s[1]); else ed.remove("zachtVooraf");
            ed.apply();
            String bij = vooraf ? " (klaargezet)" : "";
            if (doel < 0) { App.log(c, "PODCAST", "zacht beginnen: al zacht genoeg" + bij); return false; }
            FijnVolume.schuifNaar(c, doel, s[1], false);
            App.log(c, "PODCAST", "zacht beginnen: volume zacht" + bij + ", van " + Math.round(s[0] * 100f / s[1]) + "% naar " + Math.round(doel * 100f / s[1]) + "%");
            return true;
        } catch (Throwable e) { App.log(c, "PODCAST", "zacht beginnen mislukt: " + e.getClass().getSimpleName()); return false; }
    }

    /** Waarom niet, voor het logboek; bij klaarzetten of alleen de speler openen niet (anders bij elke keer openen een regel). */
    private static void niet(Context c, boolean vooraf, String reden) { if (!vooraf) App.log(c, "PODCAST", "zacht beginnen: niet, " + reden); }

    /** Gaat het geluid nu naar de telefoon zelf (geen koptelefoon, Bluetooth of USB)? */
    private static boolean opLuidspreker(AudioManager am) {
        if (Build.VERSION.SDK_INT < 23) return true;
        java.util.List<AudioDeviceInfo> l = null;
        // Waar mediageluid nu heen gaat (Android 13+); daarvoor: alles wat aangesloten is
        if (Build.VERSION.SDK_INT >= 33) try {
            l = am.getAudioDevicesForAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
        } catch (Throwable ignored) { }
        if (l == null || l.isEmpty()) l = java.util.Arrays.asList(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS));
        for (AudioDeviceInfo d : l) {
            int t = d.getType();
            if (t != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && t != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE && t != AudioDeviceInfo.TYPE_TELEPHONY
                    && (Build.VERSION.SDK_INT < 30 || t != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE) && t != AudioDeviceInfo.TYPE_REMOTE_SUBMIX) return false;
        }
        return true;
    }
}
