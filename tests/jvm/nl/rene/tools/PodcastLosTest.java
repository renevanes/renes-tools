package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * De speler blijft staan (wens van Rene, 05-12-2026): stoppen van buiten de app (melding weggeveegd, Stoppen in de melding,
 * de mediasessie, de widget) is LOS en laat de laatste aflevering klaarstaan; alleen ✕ en Stoppen in de app (podStop) zijn STOP.
 */
public class PodcastLosTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static String lees(String naam) throws Exception {
        return new String(Files.readAllBytes(BronCode.van(naam).toPath()), StandardCharsets.UTF_8);
    }

    static int tel(String s, String patroon) { Matcher m = Pattern.compile(patroon).matcher(s); int n = 0; while (m.find()) n++; return n; }

    public static void main(String[] args) throws Exception {
        check(!PodcastService.LOS.equals(PodcastService.STOP), "LOS is een eigen opdracht");
        String svc = lees("PodcastService"), brug = lees("PodcastBridge"), speler = lees("Player");

        check(svc.contains(".setDeleteIntent(action(LOS,"), "melding weggeveegd = LOS");
        check(Pattern.compile("\"Stoppen\",\\s*action\\(LOS,").matcher(svc).find(), "Stoppen in de melding = LOS");
        check(svc.contains("public void onStop() { PodcastService s = inst; if (s != null) s.vanBuiten(LOS, PauzeBron.vanSessie(s, s.session), null); }"), "stoppen via de mediasessie = LOS");
        check(svc.contains("else if (STOP.equals(action)) s.handle(LOS, null);"), "Stoppen uit de eigen knoppen van de sessie = LOS");
        check(tel(svc, "handle\\(STOP,") == 0 && tel(svc, "action\\(STOP,") == 0, "de service stuurt zichzelf nergens STOP");
        check(speler.contains("PodcastService.send(c, PodcastService.LOS, null)") && !speler.contains("PodcastService.STOP"),
                "widget en zwevend venster (Player.stop) = LOS");
        check(tel(brug, "PodcastService\\.STOP") == 1 && brug.contains("public void podStop() { if (Cast.active()) Cast.opdracht(Cast::stop); else PodcastService.send(ctx, PodcastService.STOP, null); }"),
                "alleen podStop (✕ en Stoppen in de app) stuurt STOP");

        // Alleen STOP vergeet de laatste aflevering
        int weg = tel(svc, "remove\\(\"last\"\\)");
        check(weg == 2 && tel(svc, "if \\(STOP\\.equals\\(a(ction)?\\)\\) Podcasts\\.prefs\\((c|this)\\)\\.edit\\(\\)\\.remove\\(\"last\"\\)") == 2,
                "\"last\" gaat alleen bij STOP weg (" + weg + "×)");
        check(svc.contains("case STOP:\n            case LOS: {"), "LOS stopt verder precies zoals STOP");

        // De app toont de laatste aflevering gepauzeerd zodra er niets meer speelt
        check(brug.contains("toontLaatste() { return PodcastService.ep == null && (PodcastService.inst == null || \"stopped\".equals(PodcastService.status)); }")
                && brug.contains("@JavascriptInterface public String podState() {\n        String s = PodcastService.stateJson();\n        if (toontLaatste()) {"),
                "podState valt terug op de laatste aflevering, ook als de service nog afsluit");
        check(brug.contains("put(\"status\", \"idle\")"), "die staat er als klaar om verder te spelen (idle)");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
