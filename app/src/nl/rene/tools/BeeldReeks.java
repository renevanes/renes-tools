package nl.rene.tools;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Een reeks foto's uit één map voor de viewer (wens van Rene, 18-12-2026: bij foto's in een map ook vorige en volgende).
 * Bestanden zet hem klaar (alleen bestanden die Bestanden.binnen goedkeurde) en geeft de viewer een onraadbaar token; de
 * viewer vraagt per stap het volgende bestand. Alleen in het geheugen, hooguit MAX reeksen en GELDIG_MS na de laatste stap.
 * Zuiver (geen Android), getest in BestandenTest.
 */
final class BeeldReeks {
    static final int MAX = 3, MAX_BEELDEN = 3000;
    static final long GELDIG_MS = 6 * 3_600_000L;
    private static final SecureRandom RND = new SecureRandom();

    static final class Reeks {
        final List<File> beelden; final File map; int at; long tot;
        Reeks(List<File> beelden, File map, int at, long tot) { this.beelden = beelden; this.map = map; this.at = at; this.tot = tot; }
    }

    private static final Map<String, Reeks> REG = new LinkedHashMap<>();

    private BeeldReeks() { }

    /** Een nieuwe reeks (at = het beeld dat nu opengaat). Geeft het token, of null zonder beelden. */
    static String maak(List<File> beelden, File map, int at, long nu) {
        if (beelden == null || beelden.isEmpty()) return null;
        List<File> l = new ArrayList<>(beelden.subList(0, Math.min(beelden.size(), MAX_BEELDEN)));
        String token = Long.toHexString(RND.nextLong()) + Long.toHexString(RND.nextLong());
        synchronized (REG) {
            opruimen(nu);
            while (REG.size() >= MAX) { Iterator<String> i = REG.keySet().iterator(); i.next(); i.remove(); }
            REG.put(token, new Reeks(l, map, Math.max(0, Math.min(at, l.size() - 1)), nu + GELDIG_MS));
        }
        return token;
    }

    /** De reeks bij het token, zolang hij geldt. */
    static Reeks neem(String token, long nu) {
        synchronized (REG) {
            Reeks r = token == null ? null : REG.get(token);
            if (r == null || nu > r.tot) return null;
            return r;
        }
    }

    /**
     * Een stap vorige (-1) of volgende (+1) vanaf at: het eerstvolgende beeld dat nog bestaat (een weggehaalde foto slaat hij
     * over). -1 = er is niets meer in die richting. Zet at en verlengt de reeks.
     */
    static int stap(String token, int d, long nu) {
        synchronized (REG) {
            Reeks r = neem(token, nu);
            if (r == null || d == 0) return -1;
            for (int i = r.at + (d > 0 ? 1 : -1); i >= 0 && i < r.beelden.size(); i += d > 0 ? 1 : -1) {
                if (r.beelden.get(i).isFile()) { r.at = i; r.tot = nu + GELDIG_MS; return i; }
            }
            return -1;
        }
    }

    /** Of er nog een beeld in die richting is (zonder te stappen). */
    static boolean kan(String token, int d, long nu) {
        synchronized (REG) {
            Reeks r = neem(token, nu);
            if (r == null) return false;
            int i = r.at + (d > 0 ? 1 : -1);
            return i >= 0 && i < r.beelden.size();
        }
    }

    static void opruimen(long nu) {
        synchronized (REG) { for (Iterator<Reeks> i = REG.values().iterator(); i.hasNext(); ) if (nu > i.next().tot) i.remove(); }
    }
}
