package nl.rene.tools;

import nl.rene.kern.Updater;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/**
 * Avondmodus op afroep (wens van Rene, 14-12-2026): meteen avond, ook overdag. Volume en scherm zacht (alleen omlaag:
 * de lage standen van Zacht beginnen en Scherm 's avonds zacht), zolang hij aan staat begint elke luisterbeurt zacht
 * (PodcastZacht.begin) en blijft het scherm 's nachts zacht (Helderheid.pas), en een aflevering die Rene zelf kiest krijgt
 * de herhaalkeuze van de avond. Uit (of na DUUR_MS vanzelf): volume en scherm terug zoals ze waren, als Rene ze intussen
 * niet zelf veranderde. Aan/uit is toestand van dit moment (niet in backups), de herhaalkeuze een instelling.
 * Bereikbaar via de speler, de instellingen van Podcasts en de tegel AvondTile.
 */
final class Avondmodus {
    private Avondmodus() { }

    static final String PREFS = "avondmodus";
    /** Hooguit zo lang aan (daarna vanzelf uit: een vergeten avondmodus mag de volgende dag niet alles zacht houden). */
    static final long DUUR_MS = 12 * 3_600_000L;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Zuiver: staat hij aan (aan gezet, en niet langer dan DUUR_MS geleden)? */
    static boolean aan(boolean aan, long sinds, long nu) { return aan && sinds > 0 && nu >= sinds && nu - sinds < DUUR_MS; }

    static boolean aan(Context c) {
        if (c == null) return false;
        SharedPreferences p = prefs(c);
        return aan(p.getBoolean("aan", false), p.getLong("sinds", 0), System.currentTimeMillis());
    }

    /** Wanneer hij vanzelf uitgaat (ms), 0 = staat uit. */
    static long tot(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean("aan", false) ? p.getLong("sinds", 0) + DUUR_MS : 0;
    }

    /** Toestand voor de interface en de tegel. */
    static JSONObject stand(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences p = prefs(c);
            boolean a = aan(c);
            o.put("aan", a).put("tot", a ? tot(c) : 0).put("kan", !Updater.viaPlay(c)).put("scherm", Helderheid.mag(c))
                    .put("herhaal", PodcastHerhaal.wijze(p.getString("herhaal", PodcastHerhaal.UIT)))
                    .put("n", PodcastHerhaal.n(PodcastHerhaal.wijze(p.getString("herhaal", PodcastHerhaal.UIT)), p.getInt("herhaalN", 0)));
        } catch (Exception ignored) { }
        return o;
    }

    /** De herhaalkeuze van de avond (een instelling; gaat mee in backups). */
    static void herhaalKeuze(Context c, String wijze, int n) {
        String w = PodcastHerhaal.wijze(wijze);
        prefs(c).edit().putString("herhaal", w).putInt("herhaalN", PodcastHerhaal.n(w, n)).apply();
    }

    /** Aan of uit zetten. Mag van elke thread; volume op de hoofdthread, het scherm op een eigen draad. */
    static synchronized void zet(Context c, boolean aan) {
        final Context app = c.getApplicationContext();
        if (Updater.viaPlay(app)) return;
        verlopen(app); // al te lang aan: eerst alles terug, anders gaat het oude volume verloren
        boolean was = aan(app);
        SharedPreferences p = prefs(app);
        if (aan) {
            p.edit().putBoolean("aan", true).putLong("sinds", System.currentTimeMillis()).commit();
            if (!was) {
                App.log(app, "AVOND", "avondmodus aan");
                new Handler(Looper.getMainLooper()).post(() -> volumeZacht(app));
                herhaalNu(app);
            }
        } else {
            boolean stond = p.getBoolean("aan", false);
            p.edit().putBoolean("aan", false).remove("sinds").commit();
            if (stond) {
                App.log(app, "AVOND", "avondmodus uit");
                new Handler(Looper.getMainLooper()).post(() -> volumeTerug(app));
                Helderheid.terugNu(app);
            }
        }
        // Het scherm (en de wekker die hem 's nachts zacht houdt of na DUUR_MS uitzet)
        final boolean nuZacht = aan && !was;
        new Thread(App.veilig(() -> { if (nuZacht) Helderheid.avondmodusAan(app); Helderheid.pas(app); }), "avondmodus").start();
    }

    /** Langer dan DUUR_MS aan: uit, alles terug (vanuit Helderheid.pas; zet het scherm zelf niet). */
    static synchronized boolean verlopen(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("aan", false) || aan(c)) return false;
        p.edit().putBoolean("aan", false).remove("sinds").commit();
        App.log(c, "AVOND", "avondmodus vanzelf uit");
        final Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> volumeTerug(app));
        Helderheid.terugNu(app);
        return true;
    }

    /** Zuiver: het lage volume voor de avondmodus, of -1 als het al zo zacht is (alleen omlaag). */
    static int volumeDoel(int nu, int max, int pct) { int z = PodcastZacht.niveau(max, pct); return max > 0 && nu > z ? z : -1; }

    /** Zuiver: terug naar het volume van daarvoor? Alleen als het nog precies zo zacht staat als Tools het zette. */
    static int volumeTerugNaar(int nu, int gezet, int voor) { return gezet >= 0 && voor > nu && nu == gezet ? voor : -1; }

    private static void volumeZacht(Context c) {
        try {
            int[] s = FijnVolume.schuif(c);
            int doel = volumeDoel(s[0], s[1], PodcastZacht.pct(Podcasts.prefs(c).getInt("zachtPct", PodcastZacht.PCT)));
            if (doel < 0 || s[1] <= 0) { prefs(c).edit().remove("volGezet").remove("volVoor").apply(); return; }
            prefs(c).edit().putInt("volVoor", s[0]).putInt("volGezet", doel).putInt("volSchaal", s[1]).commit();
            FijnVolume.schuifNaar(c, doel, s[1], false);
        } catch (Throwable e) { App.log(c, "AVOND", "volume zacht mislukt: " + e.getClass().getSimpleName()); }
    }

    private static void volumeTerug(Context c) {
        try {
            SharedPreferences p = prefs(c);
            int[] s = FijnVolume.schuif(c);
            int schaal = p.getInt("volSchaal", 0);
            int gezet = PodcastZacht.omrekenen(p.getInt("volGezet", -1), schaal, s[1]), voor = PodcastZacht.omrekenen(p.getInt("volVoor", -1), schaal, s[1]);
            p.edit().remove("volGezet").remove("volVoor").remove("volSchaal").apply();
            int naar = volumeTerugNaar(s[0], gezet, voor);
            if (naar >= 0) FijnVolume.schuifNaar(c, naar, s[1], false);
        } catch (Throwable e) { App.log(c, "AVOND", "volume terug mislukt: " + e.getClass().getSimpleName()); }
    }

    /** Net aangezet terwijl er een aflevering speelt: die krijgt de herhaalkeuze van de avond. */
    private static void herhaalNu(Context c) {
        try {
            String ep = PodcastService.ep, pod = PodcastService.pod;
            if (ep == null || PodcastService.inst == null || Cast.active()) return;
            herhaalBijStart(c, new JSONObject(ep), pod == null ? null : new JSONObject(pod));
            PodcastService.send(c, PodcastService.HERHAAL, null);
        } catch (Throwable ignored) { }
    }

    /** Rene kiest zelf een aflevering terwijl de avondmodus aan staat: de herhaalkeuze van de avond, als er niets staat. */
    static void herhaalBijStart(Context c, JSONObject ep, JSONObject pod) {
        try {
            if (ep == null || !aan(c) || PodcastHerhaal.bij(ep.optString("key"))) return;
            SharedPreferences p = prefs(c);
            String w = PodcastHerhaal.wijze(p.getString("herhaal", PodcastHerhaal.UIT));
            if (PodcastHerhaal.UIT.equals(w)) return;
            int n = PodcastHerhaal.n(w, p.getInt("herhaalN", 0));
            if (PodcastHerhaal.LUS.equals(w)) {
                org.json.JSONArray lus = PodcastHerhaal.lus(Podcasts.afleveringen(c, pod), pod, n);
                if (lus.length() < PodcastHerhaal.MIN_LUS) return; // te weinig afleveringen bekend
                PodcastHerhaal.zet(new PodcastHerhaal.Keuze(w, lus.length(), ep.optString("key"), lus));
            } else PodcastHerhaal.zet(new PodcastHerhaal.Keuze(w, n, ep.optString("key"), null));
        } catch (Throwable ignored) { }
    }
}
