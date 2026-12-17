package nl.rene.tools;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Zoeken in gelezen woorden (tekstherkenning op de telefoon), voor de viewer als een pagina geen tekst heeft (een scan,
 * een foto) of Android ouder is dan 15. Zuiver: geen Android, getest in PdfZoekTest.
 *
 * Hoofdletters, accenten en leestekens tellen niet mee ("Café," vindt "cafe"); een zoekvraag van meer woorden mag over
 * de grens van woorden en regels heen lopen. Per treffer één vlak per regel (in de eenheid van de woorden).
 */
final class PdfZoek {
    private PdfZoek() { }

    /** Hooguit zoveel treffers per pagina (zoals een gewone zoekfunctie: genoeg om door te bladeren). */
    static final int MAX_TREFFERS = 500;

    /** Eén treffer: per regel een vlak {x0, y0, x1, y1}. */
    static final class Treffer {
        final List<int[]> vlakken = new ArrayList<>();
    }

    /** Kleine letters, zonder accenten, alleen letters en cijfers (de rest valt weg). */
    static String schoon(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }

    /** De zoekvraag als woorden, elk geschoond; lege woorden vallen weg. */
    static List<String> woorden(String q) {
        List<String> uit = new ArrayList<>();
        if (q == null) return uit;
        for (String w : q.trim().split("\\s+")) { String s = schoon(w); if (!s.isEmpty()) uit.add(s); }
        return uit;
    }

    static List<Treffer> zoek(List<OcrIndeling.Woord> ws, String q) {
        List<Treffer> uit = new ArrayList<>();
        List<String> vraag = woorden(q);
        if (ws == null || ws.isEmpty() || vraag.isEmpty()) return uit;
        // Alle woorden achter elkaar met één spatie ertussen; per teken het woord waar het bij hoort
        StringBuilder tekst = new StringBuilder();
        List<Integer> van = new ArrayList<>();
        List<OcrIndeling.Woord> bij = new ArrayList<>();
        for (OcrIndeling.Woord w : ws) {
            if (w == null) continue;
            String s = schoon(w.tekst);
            if (s.isEmpty()) continue;
            if (tekst.length() > 0) { tekst.append(' '); van.add(-1); }
            for (int i = 0; i < s.length(); i++) { tekst.append(s.charAt(i)); van.add(bij.size()); }
            bij.add(w);
        }
        String naald = String.join(" ", vraag), hooi = tekst.toString();
        int p = hooi.indexOf(naald);
        while (p >= 0 && uit.size() < MAX_TREFFERS) {
            int eerste = van.get(p), laatste = van.get(p + naald.length() - 1);
            Treffer t = new Treffer();
            int[] vlak = null; int regel = Integer.MIN_VALUE;
            for (int k = eerste; k <= laatste; k++) {
                OcrIndeling.Woord w = bij.get(k);
                if (vlak == null || w.regel != regel) { vlak = new int[]{w.x0, w.y0, w.x1, w.y1}; t.vlakken.add(vlak); regel = w.regel; }
                else { vlak[0] = Math.min(vlak[0], w.x0); vlak[1] = Math.min(vlak[1], w.y0); vlak[2] = Math.max(vlak[2], w.x1); vlak[3] = Math.max(vlak[3], w.y1); }
            }
            uit.add(t);
            p = hooi.indexOf(naald, p + naald.length());
        }
        return uit;
    }
}
