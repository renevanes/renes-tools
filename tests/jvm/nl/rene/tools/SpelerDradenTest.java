package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * De spelers zijn van de hoofdthread; de brug, de widget en werk op de achtergrond lezen alleen statische velden. Die zijn
 * daarom volatile (docs/agents/java.md, "Van welke draad is een veld"), behalve de velden hieronder, met de reden.
 */
public class SpelerDradenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static final Pattern NAAM = Pattern.compile("^(Podcast|Radio|Player|Cast|Timeshift|FloatPlayer|DoorBellen|FijnVolume|PauzeBron|Avond|Art).*");

    /** Bestand → velden die niet volatile hoeven te zijn; "*" = de hele klasse is van de hoofdthread. */
    static final Map<String, Set<String>> MAG = new HashMap<>();
    static void mag(String f, String... v) { MAG.put(f, new HashSet<>(Arrays.asList(v))); }
    static {
        mag("FloatPlayer", "*");                                           // schermen: alleen de hoofdthread (refresh stuurt door)
        mag("FijnVolume", "losVorigeDruk", "losVorigeRichting", "losSnelle", "telSpeler", "telSchermUit", "telAndroid",
                "spoorAantal", "spoorStand", "deelStap", "deelNiveau", "deelK"); // volumeknoppen en het spoor daarvan: hoofdthread
        mag("PodcastService", "gelijkGemeld", "gelijkFoutGemeld", "pendingTap"); // hoofdthread
        mag("PodcastZacht", "knopT");                                      // hoofdthread
        mag("PodcastUrl", "geladen");                                      // onder het slot van de klasse
        mag("Podcasts", "progCache", "progDirty");                         // onder het slot PROG
        mag("Player", "stapKey", "stapT");                                 // stap() is synchronized
        mag("PlayerBridge", "volN", "volMax", "volKlaar", "volBezig");     // onder het slot VOL
    }

    static final Pattern VELD = Pattern.compile("^\\s*((?:private|public|protected|static|volatile|final|transient)\\s+)+[\\w.<>\\[\\], ]+?\\s+(\\w+(?:\\s*(?:=[^,;]*)?,\\s*\\w+)*)\\s*(?:=.*|;.*)$");

    /** Statische velden zonder final of volatile: "Bestand.veld". */
    static List<String> open(String naam, String bron) {
        List<String> uit = new ArrayList<>();
        for (String stuk : bron.split("(?<=;)[ \\t]+(?=private )|\n")) {
            if (!stuk.matches("^\\s*(?:(?:private|public|protected)\\s+)?static\\s.*") || stuk.matches(".*\\b(final|volatile|class|interface|enum|synchronized)\\b.*")) continue;
            int is = stuk.indexOf('='), haak = stuk.indexOf('('), pk = stuk.indexOf(';');
            if (haak >= 0 && (is < 0 || haak < is) && (pk < 0 || haak < pk)) continue; // een methode
            if (pk < 0 && is < 0) continue;
            Matcher m = VELD.matcher(stuk);
            if (!m.matches()) { uit.add(naam + ".?" + stuk.trim()); continue; }
            for (String v : m.group(2).split(",")) uit.add(naam + "." + v.trim().split("\\W")[0]);
        }
        return uit;
    }

    public static void main(String[] a) throws Exception {
        // De controle zelf
        List<String> p = open("Proef", "class Proef {\n    static Proef inst;\n    static volatile int goed;\n    static final int VAST = 1;\n"
                + "    private static int x, y = 2; private static boolean z;\n    static int f(int q) { int r = 1; return r; }\n    static { }\n    int eigen;\n}");
        check(p.equals(Arrays.asList("Proef.inst", "Proef.x", "Proef.y", "Proef.z")), "controle herkent open statische velden " + p);

        int bestanden = 0;
        for (File f : BronCode.java()) {
            String n = f.getName().replace(".java", "");
            if (!NAAM.matcher(n).matches()) continue;
            bestanden++;
            Set<String> ok = MAG.containsKey(n) ? MAG.get(n) : Collections.<String>emptySet();
            List<String> fout = new ArrayList<>();
            for (String v : open(n, DraadVeiligTest.zonderCommentaar(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))))
                if (!ok.contains("*") && !ok.contains(v.substring(n.length() + 1))) fout.add(v);
            if (!fout.isEmpty()) check(false, "statisch veld zonder volatile (of zet het met de reden in MAG): " + fout);
        }
        check(bestanden > 30, bestanden + " bestanden van de spelers nagekeken");

        // Opdrachten voor de Chromecast: op volgorde, en een fout houdt de volgende niet tegen
        List<Integer> kwam = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch klaar = new CountDownLatch(1);
        for (int i = 0; i < 50; i++) {
            final int k = i;
            Cast.opdracht(() -> { if (k % 7 == 0) try { Thread.sleep(3); } catch (InterruptedException ignored) { } kwam.add(k); if (k == 20) throw new IllegalStateException("proef"); });
        }
        Cast.opdracht(klaar::countDown);
        check(klaar.await(10, TimeUnit.SECONDS), "alle opdrachten uitgevoerd, ook na een fout");
        boolean volgorde = kwam.size() == 50;
        for (int i = 0; volgorde && i < 50; i++) volgorde = kwam.get(i) == i;
        check(volgorde, "opdrachten voor de Chromecast op volgorde");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
        System.exit(0); // de thread van Cast blijft anders wachten
    }
}
