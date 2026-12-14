package nl.rene.tools;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Hoe sterk is een wachtwoord (0 = heel zwak … 4 = heel sterk)? Een schatting op de telefoon, zoals de meter in andere
 * wachtwoordmanagers: lengte en soorten tekens, met aftrek voor herhaling, reeksen (abc, 123, qwerty), jaartallen en
 * bekende wachtwoorden. Er gaat niets naar buiten.
 */
final class WachtwoordSterkte {
    private static final java.util.regex.Pattern JAAR = java.util.regex.Pattern.compile("(?:19|20)\\d\\d");
    private WachtwoordSterkte() { }

    /** Bekende, veelgebruikte wachtwoorden en woorden (kleine letters, zonder cijfers en tekens aan het eind). */
    private static final Set<String> BEKEND = new HashSet<>(Arrays.asList(
            "password", "passw0rd", "wachtwoord", "welkom", "welcome", "geheim", "secret", "qwerty", "azerty", "qwertz",
            "letmein", "admin", "administrator", "root", "login", "iloveyou", "monkey", "dragon", "football", "voetbal",
            "baseball", "master", "sunshine", "princess", "shadow", "superman", "batman", "trustno", "hello", "hallo",
            "abc", "test", "test123", "gebruiker", "user", "changeme", "default", "zomer", "winter", "lente", "herfst",
            "summer", "spring", "autumn", "ajax", "feyenoord", "psv", "nederland", "holland", "amsterdam", "rotterdam",
            "liefde", "schatje", "pasword", "passwort", "motdepasse", "starwars", "pokemon", "minecraft", "google"));

    private static final String[] RIJEN = {"abcdefghijklmnopqrstuvwxyz", "01234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm", "azertyuiop"};

    static int score(String w) {
        if (w == null || w.isEmpty()) return 0;
        double bits = bits(w);
        if (bits < 28) return 0;
        if (bits < 36) return 1;
        if (bits < 60) return 2;
        if (bits < 80) return 3;
        return 4;
    }

    /** Zonder tekens die geen letter zijn aan het begin en eind (lineair, zonder zoekpatroon). */
    static String letters(String l) {
        int b = 0, e = l.length();
        while (b < e && (l.charAt(b) < 'a' || l.charAt(b) > 'z')) b++;
        while (e > b && (l.charAt(e - 1) < 'a' || l.charAt(e - 1) > 'z')) e--;
        return l.substring(b, e);
    }

    /** Geschatte sterkte in bits. */
    static double bits(String w) {
        if (w == null || w.isEmpty()) return 0;
        String kern = letters(w.toLowerCase(Locale.ROOT))
                .replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('@', 'a').replace('$', 's');
        if (BEKEND.contains(w.toLowerCase(Locale.ROOT)) || (kern.length() >= 3 && BEKEND.contains(kern) && w.length() - kern.length() <= 6)) return 10;
        boolean klein = false, groot = false, cijfer = false, teken = false;
        for (int n = 0; n < w.length(); n++) {
            char c = w.charAt(n);
            if (c >= 'a' && c <= 'z') klein = true;
            else if (c >= 'A' && c <= 'Z') groot = true;
            else if (c >= '0' && c <= '9') cijfer = true;
            else teken = true;
        }
        int pool = (klein ? 26 : 0) + (groot ? 26 : 0) + (cijfer ? 10 : 0) + (teken ? 33 : 0);
        double perTeken = Math.log(Math.max(pool, 2)) / Math.log(2);
        // Tekens die herhalen of in een reeks liggen tellen maar voor een kwart.
        double lengte = 0;
        String l = w.toLowerCase(Locale.ROOT);
        for (int n = 0; n < l.length(); n++) {
            char c = l.charAt(n);
            boolean voorspelbaar = n > 0 && (c == l.charAt(n - 1) || inReeks(l.charAt(n - 1), c));
            lengte += voorspelbaar ? 0.25 : 1;
        }
        double b = lengte * perTeken;
        if (JAAR.matcher(l).find()) b -= 6; // een jaartal
        if (!klein && !groot && !teken) b = Math.min(b, lengte * 3.32); // alleen cijfers
        return Math.max(0, b);
    }

    private static boolean inReeks(char a, char b) {
        for (String r : RIJEN) {
            int i = r.indexOf(a);
            if (i >= 0 && ((i + 1 < r.length() && r.charAt(i + 1) == b) || (i > 0 && r.charAt(i - 1) == b))) return true;
        }
        return false;
    }
}
