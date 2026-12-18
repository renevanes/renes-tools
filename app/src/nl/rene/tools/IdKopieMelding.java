package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Wat ID-kopie meegeeft aan een melding (Melding; keuze van Rene 17-12-2026: "velden worden niet goed herkend, kijk zelf").
 * Alleen de plekken van de vlakken en velden (als deel van de breedte en hoogte van de pagina), vaste namen uit een lijst en
 * tellingen van de tekstherkenning. Geen foto, geen gelezen tekst, geen namen of nummers: alles wat de interface meegeeft
 * wordt hier opnieuw opgebouwd uit getallen en vaste woorden, de rest valt weg. Zuiver (MeldingTest).
 */
final class IdKopieMelding {
    private IdKopieMelding() { }

    static final int MAX_PAGINAS = 10, MAX_VELDEN = 30, MAX_EIGEN = 30, MAX_HERKEND = 20;
    static final Set<String> VELDEN = new HashSet<>(Arrays.asList("bsn", "strook", "qr", "pasfoto", "handtekening", "documentnummer", "overig", "anderepagina"));
    static final Set<String> SOORTEN = new HashSet<>(Arrays.asList("paspoort", "idkaart", "rijbewijs"));
    static final Set<String> ZIJDEN = new HashSet<>(Arrays.asList("front", "back"));
    static final Set<String> BRONNEN = new HashSet<>(Arrays.asList("herkend", "geschat"));
    static final Set<String> HERKEN = new HashSet<>(Arrays.asList("bezig", "klaar", "fout"));
    static final Set<String> RECHTOP = new HashSet<>(Arrays.asList("vanzelf", "zelf", "stam"));
    static final String[] TEL = { "woorden", "regels", "strookregels", "strooktekens", "opschrift", "cijferwoorden", "woordhoogte", "gezichten", "ms", "breed", "hoog" };

    static String kies(Set<String> lijst, String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT);
        return lijst.contains(t) ? t : "-";
    }

    /** Een getal als deel van de pagina, afgerond op 3 decimalen, begrensd. */
    static String getal(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return "?";
        d = Math.max(-1, Math.min(2, d));
        return String.format(Locale.ROOT, "%.3f", d);
    }

    /** Een vlak {x, y, b, h} als vier getallen, of "-". */
    static String vlak(JSONArray a) {
        if (a == null || a.length() != 4) return "-";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            Object o = a.opt(i);
            if (!(o instanceof Number)) return "-";
            if (i > 0) b.append(' ');
            b.append(getal(((Number) o).doubleValue()));
        }
        return b.toString();
    }

    private static long telling(Object o) {
        if (!(o instanceof Number)) return -1;
        double d = ((Number) o).doubleValue();
        if (Double.isNaN(d) || d < 0) return -1;
        return (long) Math.min(1_000_000, Math.round(d));
    }

    /** De tekst voor de melding; leeg als er niets bruikbaars is. */
    static String voor(JSONObject in) {
        if (in == null) return "";
        JSONArray paginas = in.optJSONArray("paginas");
        if (paginas == null || paginas.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        b.append("ID-kopie: plekken als deel van breedte en hoogte (x y breedte hoogte), geen foto en geen tekst\n");
        b.append("Pagina's: ").append(Math.min(paginas.length(), MAX_PAGINAS)).append(", open: ").append(Math.max(0, Math.min(MAX_PAGINAS - 1, in.optInt("open"))) + 1)
                .append(", voor een reisverzoek: ").append(in.optBoolean("voorReis") ? "ja" : "nee")
                .append(", uit Stamgegevens: ").append(in.optBoolean("uitStam") ? "ja" : "nee").append('\n');
        for (int i = 0; i < paginas.length() && i < MAX_PAGINAS; i++) {
            JSONObject p = paginas.optJSONObject(i);
            if (p == null) continue;
            b.append("\nPagina ").append(i + 1).append(": gedraaid ").append(Math.floorMod(p.optInt("turn"), 4)).append(" kwartslag")
                    .append(", rechtop ").append(kies(RECHTOP, p.optString("rechtop")))
                    .append(", soort ").append(kies(SOORTEN, p.optString("soort")))
                    .append(", zijde ").append(kies(ZIJDEN, p.optString("zijde")))
                    .append(", herkennen ").append(kies(HERKEN, p.optString("herken")))
                    .append(", bewerkt ").append(p.optBoolean("bewerkt") ? "ja" : "nee")
                    .append(", aangevinkt ").append(p.optBoolean("checked") ? "ja" : "nee").append('\n');
            b.append("  gelezen: ").append(p.optBoolean("gelezen") ? "ja" : "nee").append(p.optBoolean("fout") ? " (fout)" : "")
                    .append(", soort volgens de app ").append(kies(SOORTEN, p.optString("gelezenSoort")))
                    .append(", draaivoorstel ").append(Math.floorMod(p.optInt("draai"), 4)).append('\n');
            String stappen = IdStappen.regel(p.optJSONObject("verslag"));
            if (!stappen.isEmpty()) b.append("  stappen: ").append(stappen).append('\n');
            JSONObject tel = p.optJSONObject("tel");
            if (tel != null) {
                StringBuilder t = new StringBuilder();
                for (String k : TEL) { long v = telling(tel.opt(k)); if (v >= 0) t.append(t.length() == 0 ? "" : ", ").append(k).append(' ').append(v); }
                if (t.length() > 0) b.append("  tellingen: ").append(t).append('\n');
            }
            b.append("  document gevonden: ").append(vlak(p.optJSONArray("doc"))).append('\n');
            JSONObject pg = p.optJSONObject("pagina");
            if (pg != null) b.append("  pagina uit de strook: ").append(vlak(pg.optJSONArray("rect"))).append(" (").append(kies(SOORTEN, pg.optString("soort"))).append(")\n");
            JSONArray herkend = p.optJSONArray("herkend");
            for (int j = 0; herkend != null && j < herkend.length() && j < MAX_HERKEND; j++) {
                JSONObject v = herkend.optJSONObject(j);
                if (v != null) b.append("  herkend door de app: ").append(kies(VELDEN, v.optString("veld"))).append(' ').append(vlak(v.optJSONArray("rect"))).append('\n');
            }
            JSONArray velden = p.optJSONArray("velden");
            for (int j = 0; velden != null && j < velden.length() && j < MAX_VELDEN; j++) {
                JSONObject v = velden.optJSONObject(j);
                if (v == null) continue;
                b.append("  veld ").append(kies(VELDEN, v.optString("veld"))).append(" (").append(kies(BRONNEN, v.optString("bron")))
                        .append(v.optBoolean("aan") ? ", aan" : ", uit").append(v.optBoolean("zelf") ? ", verschoven" : "").append("): ")
                        .append(vlak(v.optJSONArray("rect"))).append('\n');
            }
            JSONArray eigen = p.optJSONArray("eigen");
            for (int j = 0; eigen != null && j < eigen.length() && j < MAX_EIGEN; j++) b.append("  eigen vlak: ").append(vlak(eigen.optJSONArray(j))).append('\n');
        }
        return b.toString();
    }
}
