package nl.rene.tools;

import android.app.UiModeManager;

/** ThemaNacht: welke nachtstand de app aan Android geeft (voor het opstartscherm) en wanneer het thema weer wisselt. */
public class ThemaNachtTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        // Nachtstand: Systeem volgt de telefoon, de rest zoals de app nu is
        check(ThemaNacht.gewenst("", true) == UiModeManager.MODE_NIGHT_AUTO, "niets gekozen: de telefoon volgen");
        check(ThemaNacht.gewenst("{\"mode\":\"system\",\"tmp\":[1,5000,0]}", true) == UiModeManager.MODE_NIGHT_AUTO, "systeem (ook tijdelijk andersom): de telefoon volgen");
        check(ThemaNacht.gewenst("{\"mode\":\"time\",\"win\":[1200,420]}", true) == UiModeManager.MODE_NIGHT_YES, "op tijd, nu donker: nacht");
        check(ThemaNacht.gewenst("{\"mode\":\"time\",\"win\":[1200,420]}", false) == UiModeManager.MODE_NIGHT_NO, "op tijd, nu licht: dag");
        check(ThemaNacht.gewenst("{\"mode\":\"dark\"}", true) == UiModeManager.MODE_NIGHT_YES && ThemaNacht.gewenst("{\"mode\":\"light\"}", false) == UiModeManager.MODE_NIGHT_NO, "vast donker en vast licht");
        check(ThemaNacht.gewenst("kapot{", false) == UiModeManager.MODE_NIGHT_AUTO, "onleesbaar: de telefoon volgen");

        // Geen wissel: systeem, licht, donker
        check(ThemaNacht.volgende("", 0, 0, 0) == 0 && ThemaNacht.volgende("{\"mode\":\"system\"}", 0, 0, 0) == 0
                && ThemaNacht.volgende("{\"mode\":\"dark\",\"tmp\":[0,9000,0]}", 0, 0, 0) == 0, "geen wissel bij systeem, licht en donker");

        // Op tijd, donker van 20:00 tot 07:00: om 19:30:15 de volgende wissel om 20:00:00
        long m = 60_000L, nu = 1_000_000_000L;
        String t = "{\"mode\":\"time\",\"win\":[1200,420]}";
        check(ThemaNacht.volgende(t, nu, 19 * 60 + 30, 15) == nu + 30 * m - 15_000, "19:30:15 → 20:00");
        check(ThemaNacht.volgende(t, nu, 23 * 60, 0) == nu + 8 * 60 * m, "23:00 → 07:00 (over middernacht)");
        check(ThemaNacht.volgende(t, nu, 20 * 60, 0) == nu + 11 * 60 * m, "precies 20:00 → de volgende is 07:00");
        check(ThemaNacht.volgende("{\"mode\":\"time\",\"win\":[600,600]}", nu, 0, 0) == 0, "zelfde tijd: nooit een wissel");
        // Tijdelijk andersom: de eindtijd is ook een wissel
        check(ThemaNacht.volgende("{\"mode\":\"time\",\"win\":[1200,420],\"tmp\":[1," + (nu + 5 * m) + ",0]}", nu, 19 * 60, 0) == nu + 5 * m, "tijdelijk: de eindtijd eerst");

        // Zon: het rooster, en daarna weer het venster
        long h = 3600_000L, b = 1000;
        String s = "{\"mode\":\"sun\",\"sched\":[[" + b + ",1],[" + (b + 8 * h) + ",0],[" + (b + 17 * h) + ",1]],\"end\":" + (b + 20 * h) + ",\"win\":[1020,480]}";
        check(ThemaNacht.volgende(s, b + h, 0, 0) == b + 8 * h, "zon: de volgende wissel uit het rooster");
        check(ThemaNacht.volgende(s, b + 18 * h, 0, 0) == b + 20 * h, "zon: na de laatste wissel het einde van het rooster");
        check(ThemaNacht.volgende(s, b + 30 * h, 16 * 60, 0) == b + 30 * h + 60 * m, "zon: na het rooster het venster (16:00 → 17:00)");
        check(ThemaNacht.volgende(s, 500, 16 * 60, 0) == b, "zon: vóór het rooster de eerste wissel");

        System.out.println(fails == 0 ? "Alle ThemaNacht-tests geslaagd" : fails + " mislukt");
        if (fails > 0) System.exit(1);
    }
}
