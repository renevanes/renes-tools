package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wat Facturen meegeeft aan een melding (Melding): de opbouw van leveranciers en facturen, zonder namen, adressen, nummers,
 * bedragen of tekst. Elke waarde wordt een kort kenmerk (een letter en zes tekens van een controlegetal met het zout uit
 * leren.json): dezelfde waarde geeft hetzelfde kenmerk, zodat te zien is dat een factuur van een ander domein bij een
 * leverancier staat, zonder dat het domein zelf meegaat. Leveranciers krijgen hetzelfde kenmerk als in het logboek
 * (FacturenLeren.levHash). Daarnaast rekent hij na wat de herkenning nu zou kiezen (FacturenHerken.kies) en of de afzender
 * zijn leverancier tegenspreekt: dat is precies wat bij "facturen van A staan bij B" opvalt.
 */
final class FacturenMelding {
    private FacturenMelding() { }

    static final int MAX_LEV = 150, MAX_FOCUS = 200, MAX_AFWIJKEND = 100, MAX_RECENT = 40;

    /** Een kort, niet terug te rekenen kenmerk: letter + 6 hex. Leeg blijft leeg. */
    static String k(String zout, String letter, String waarde) {
        if (waarde == null || waarde.trim().isEmpty()) return "";
        try { return letter + AppData.sha256((zout + "|" + letter + "|" + waarde.trim().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8)).substring(0, 6); }
        catch (Exception e) { return letter + "?"; }
    }

    private static String lijst(String zout, String letter, JSONArray a) {
        List<String> uit = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && uit.size() < 12; i++) { String x = k(zout, letter, a.optString(i)); if (!x.isEmpty()) uit.add(x); }
        return uit.isEmpty() ? "-" : String.join(",", uit);
    }

    /** Wat voor naam (nooit de naam zelf): gewoon, nummer (zou niet meer mogen), onbekend of niet herkend. */
    static String naamSoort(String naam) {
        if (naam == null || naam.trim().isEmpty()) return "leeg";
        if (naam.equals(FacturenHerken.NIET_HERKEND_NAAM)) return "niet-herkend";
        if (naam.startsWith("Onbekend")) return "onbekend";
        if (FacturenHerken.lijktNummer(naam)) return "nummer";
        return "gewoon";
    }

    /** Welke factuurgegevens herkend zijn (alleen de namen van de velden). */
    private static String velden(JSONObject m) {
        List<String> v = new ArrayList<>();
        if (m != null) for (String x : new String[]{"nummer", "datum", "bedrag", "btw", "vervaldatum"}) if (!m.optString(x).isEmpty()) v.add(x);
        return v.isEmpty() ? "-" : String.join(",", v);
    }

    /** De sleutel van de afzender als kenmerk (domein, adres of naam), om facturen van één leverancier te vergelijken. */
    static String afzender(String zout, JSONObject km) {
        if (km == null) return "";
        String s = FacturenHerken.sleutel(km);
        if (s.isEmpty()) return "";
        return k(zout, s.startsWith("d:") ? "D" : s.startsWith("a:") ? "E" : "N", s.substring(2));
    }

    /**
     * De tekst voor de melding. levs = de leveranciers, items = het dossier (sha → factuur), focusSoort "factuur" of
     * "leverancier" (of leeg) met het id. Alleen kenmerken, soorten, aantallen en maanden.
     */
    static String bouw(JSONArray levs, JSONObject items, FacturenHerken.Kennis kennis, String zout, String focusSoort, String focusId) {
        StringBuilder b = new StringBuilder();
        if (levs == null) levs = new JSONArray();
        if (items == null) items = new JSONObject();
        Map<String, JSONObject> levVan = new LinkedHashMap<>();
        for (int i = 0; i < levs.length(); i++) { JSONObject l = levs.optJSONObject(i); if (l != null) levVan.put(l.optString("id"), l); }
        // Facturen per leverancier, nieuwste eerst
        Map<String, List<JSONObject>> per = new LinkedHashMap<>();
        List<JSONObject> alle = new ArrayList<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) {
            String sha = it.next();
            JSONObject s = items.optJSONObject(sha);
            if (s == null) continue;
            if (!s.has("sha")) { try { s = new JSONObject(s.toString()).put("sha", sha); } catch (Exception e) { continue; } }
            alle.add(s);
            String l = s.optString("leverancier");
            List<JSONObject> x = per.get(l);
            if (x == null) { x = new ArrayList<>(); per.put(l, x); }
            x.add(s);
        }
        Collections.sort(alle, (p, q) -> Long.compare(q.optLong("opgehaald"), p.optLong("opgehaald")));

        String focusLev = "";
        if ("factuur".equals(focusSoort)) {
            JSONObject f = items.optJSONObject(focusId == null ? "" : focusId);
            focusLev = f == null ? "" : f.optString("leverancier");
            b.append("Gaat over: factuur ").append(k(zout, "F", focusId)).append(f == null ? " (niet meer in het dossier)" : " bij leverancier " + FacturenLeren.levHash(zout, focusLev)).append('\n');
        } else if ("leverancier".equals(focusSoort)) {
            focusLev = focusId == null ? "" : focusId;
            b.append("Gaat over: leverancier ").append(FacturenLeren.levHash(zout, focusLev)).append(levVan.containsKey(focusLev) ? "" : " (bestaat niet meer)").append('\n');
        }
        b.append("Kenmerken: L/A = leverancier (zoals in het logboek), F = factuur, M = mail, D = domein, E = e-mailadres, N = naam, B = btw-, K = KvK-, I = IBAN-nummer, R = factuurnummer, G = bedrag. Zelfde kenmerk = zelfde waarde.\n");
        b.append("Totaal: ").append(levs.length()).append(" leveranciers, ").append(alle.size()).append(" facturen\n\n");

        // ---- Opvallend: afzenders die niet bij hun leverancier passen ----
        java.util.Set<String> opvallend = new java.util.LinkedHashSet<>(); // dezelfde regel één keer
        java.util.Set<String> afwijkend = new java.util.LinkedHashSet<>();
        for (Map.Entry<String, List<JSONObject>> e : per.entrySet()) {
            Map<String, Integer> tel = new LinkedHashMap<>();
            for (JSONObject s : e.getValue()) { String a = afzender(zout, s.optJSONObject("kenmerken")); if (!a.isEmpty()) tel.put(a, tel.containsKey(a) ? tel.get(a) + 1 : 1); }
            if (tel.size() > 1) {
                StringBuilder t = new StringBuilder();
                for (Map.Entry<String, Integer> x : tel.entrySet()) t.append(t.length() == 0 ? "" : ", ").append(x.getKey()).append(" ×").append(x.getValue());
                opvallend.add("Leverancier " + FacturenLeren.levHash(zout, e.getKey()) + " heeft facturen van " + tel.size() + " verschillende afzenders: " + t);
            }
        }
        Map<String, String> mailLev = new LinkedHashMap<>();
        for (JSONObject s : alle) {
            JSONObject km = s.optJSONObject("kenmerken");
            String sha = s.optString("sha"), lev = s.optString("leverancier");
            JSONObject l = levVan.get(lev);
            if (km != null && l != null && FacturenHerken.spreektTegen(l, km)) { afwijkend.add(sha); opvallend.add("Factuur " + k(zout, "F", sha) + " bij " + FacturenLeren.levHash(zout, lev) + ": de afzender spreekt de herkenning van die leverancier tegen"); }
            if (km != null && kennis != null) {
                JSONObject nu = FacturenHerken.kies(levs, km, kennis);
                String id = nu.optString("id");
                if (!id.isEmpty() && !id.equals(lev)) { afwijkend.add(sha); opvallend.add("Factuur " + k(zout, "F", sha) + " staat bij " + FacturenLeren.levHash(zout, lev) + ", de herkenning kiest nu " + FacturenLeren.levHash(zout, id) + " (" + nu.optString("hoe") + ")"); }
            }
            String m = mailIdVan(s);
            if (!m.isEmpty()) {
                String eerder = mailLev.get(m);
                if (eerder == null) mailLev.put(m, lev);
                else if (!eerder.equals(lev)) opvallend.add("Mail " + k(zout, "M", m) + " heeft facturen bij " + FacturenLeren.levHash(zout, eerder) + " en " + FacturenLeren.levHash(zout, lev));
            }
            if (opvallend.size() > 300) break;
        }
        b.append("Opvallend:\n");
        if (opvallend.isEmpty()) b.append("- niets\n");
        int o = 0;
        for (String x : opvallend) { if (o++ >= 150) break; b.append("- ").append(x).append('\n'); }
        if (opvallend.size() > 150) b.append("- … en ").append(opvallend.size() - 150).append(" meer\n");
        dubbel(b, items, zout);

        // ---- Leveranciers ----
        b.append("\nLeveranciers (kenmerk soort bron vlaggen facturen naam herkennen):\n");
        int n = 0;
        for (JSONObject l : levVan.values()) {
            if (n++ >= MAX_LEV) { b.append("… ").append(levVan.size() - MAX_LEV).append(" meer\n"); break; }
            String id = l.optString("id");
            List<JSONObject> f = per.get(id);
            b.append(FacturenLeren.levHash(zout, id)).append(id.equals(focusLev) ? " [GAAT OVER]" : "")
                    .append(" soort=").append(l.optString("soort", "website"))
                    .append(vlag(l, "nieuw")).append(vlag(l, "negeer")).append(vlag(l, "overslaan")).append(vlag(l, "zelf"))
                    .append(" facturen=").append(f == null ? 0 : f.size())
                    .append(" naam=").append(naamSoort(l.optString("naam")));
            JSONArray br = l.optJSONArray("bronnen");
            if (br != null && br.length() > 0) { b.append(" bronnen="); for (int i = 0; i < br.length() && i < 5; i++) b.append(i == 0 ? "" : ",").append(FacturenLeren.levHash(zout, br.optString(i))); }
            if (!l.optString("voorstel").isEmpty()) b.append(" voorstel=").append(FacturenLeren.levHash(zout, l.optString("voorstel")));
            JSONObject h = FacturenHerken.herken(l);
            if (h.length() > 0) b.append(" herken: D=").append(lijst(zout, "D", h.optJSONArray("domeinen"))).append(" E/D=").append(regels(zout, h.optJSONArray("afzenders")))
                    .append(" N=").append(lijst(zout, "N", h.optJSONArray("namen"))).append(" B=").append(lijst(zout, "B", h.optJSONArray("btw")))
                    .append(" K=").append(lijst(zout, "K", h.optJSONArray("kvk"))).append(" I=").append(lijst(zout, "I", h.optJSONArray("iban")));
            b.append('\n');
        }

        // ---- Facturen: van de leverancier waar het over gaat, de opvallende, en de nieuwste ----
        java.util.Set<String> gehad = new java.util.HashSet<>();
        if (!focusLev.isEmpty()) {
            b.append("\nFacturen van ").append(FacturenLeren.levHash(zout, focusLev)).append(":\n");
            List<JSONObject> f = per.get(focusLev);
            if (f == null || f.isEmpty()) b.append("- geen\n");
            else { Collections.sort(f, (p, q) -> Long.compare(q.optLong("opgehaald"), p.optLong("opgehaald"))); for (int i = 0; i < f.size() && i < MAX_FOCUS; i++) { factuur(b, f.get(i), zout, focusSoort, focusId, levVan); gehad.add(f.get(i).optString("sha")); } }
        }
        int a = 0;
        StringBuilder af = new StringBuilder();
        for (String sha : afwijkend) { if (gehad.contains(sha) || a >= MAX_AFWIJKEND) continue; JSONObject s = items.optJSONObject(sha); if (s == null) continue; try { s = new JSONObject(s.toString()).put("sha", sha); } catch (Exception e) { continue; } factuur(af, s, zout, focusSoort, focusId, levVan); gehad.add(sha); a++; }
        if (af.length() > 0) b.append("\nOpvallende facturen:\n").append(af);
        if (focusLev.isEmpty()) {
            b.append("\nNieuwste facturen:\n");
            int r = 0;
            for (JSONObject s : alle) { if (r >= MAX_RECENT) break; if (gehad.contains(s.optString("sha"))) continue; factuur(b, s, zout, focusSoort, focusId, levVan); r++; }
        }
        return b.toString();
    }

    static final int MAX_DUBBEL = 60;

    /**
     * Regels in het Dossier (facturen na FacturenDossier.groepen) van dezelfde leverancier die toch op elkaar lijken: hetzelfde
     * nummer (R), of hetzelfde bedrag (G) in dezelfde maand. Alleen kenmerken: zo is "dubbele facturen" na te gaan.
     */
    static void dubbel(StringBuilder b, JSONObject items, String zout) {
        Map<String, String> g = FacturenDossier.groepen(items);
        Map<String, List<String>> perGroep = new java.util.TreeMap<>();
        for (Map.Entry<String, String> e : g.entrySet()) { List<String> l = perGroep.get(e.getValue()); if (l == null) { l = new ArrayList<>(); perGroep.put(e.getValue(), l); } l.add(e.getKey()); }
        Map<String, List<String>> zelfde = new java.util.TreeMap<>(); // kenmerk → regels
        Map<String, String> regel = new java.util.HashMap<>();
        for (Map.Entry<String, List<String>> e : perGroep.entrySet()) {
            List<String> docs = e.getValue(); Collections.sort(docs);
            java.util.Set<String> sleutels = new java.util.TreeSet<>();
            String lev = "", mails = "";
            java.util.Set<String> ms = new java.util.TreeSet<>();
            for (String sha : docs) {
                JSONObject s = items.optJSONObject(sha); if (s == null) continue;
                lev = s.optString("leverancier");
                String nr = FacturenDossier.nummer(s), bd = FacturenDossier.bedragSleutel(s), mnd = FacturenDossier.maand(s);
                if (!nr.isEmpty()) sleutels.add(lev + "|R|" + nr);
                if (!bd.isEmpty() && !mnd.isEmpty()) sleutels.add(lev + "|G|" + mnd + "|" + bd);
                String m = mailIdVan(s); if (!m.isEmpty()) ms.add(k(zout, "M", m));
            }
            mails = ms.isEmpty() ? "-" : String.join(",", ms);
            regel.put(e.getKey(), k(zout, "F", docs.get(0)) + "(" + docs.size() + " doc, mail " + mails + ")");
            for (String x : sleutels) { List<String> l = zelfde.get(x); if (l == null) { l = new ArrayList<>(); zelfde.put(x, l); } l.add(e.getKey()); }
        }
        List<String> uit = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : zelfde.entrySet()) {
            if (e.getValue().size() < 2) continue;
            String[] p = e.getKey().split("\\|", 4);
            String wat = "R".equals(p[1]) ? "zelfde nummer " + k(zout, "R", p[2]) : "zelfde bedrag " + k(zout, "G", p[3]) + " in " + p[2];
            StringBuilder r = new StringBuilder("Leverancier " + FacturenLeren.levHash(zout, p[0]) + ", " + wat + ", " + e.getValue().size() + " regels:");
            for (String gr : e.getValue()) r.append(' ').append(regel.get(gr));
            uit.add(r.toString());
        }
        b.append("\nMogelijk dubbel (aparte regels in het Dossier; R = factuurnummer, G = bedrag):\n");
        if (uit.isEmpty()) b.append("- niets\n");
        for (int i = 0; i < uit.size() && i < MAX_DUBBEL; i++) b.append("- ").append(uit.get(i)).append('\n');
        if (uit.size() > MAX_DUBBEL) b.append("- … en ").append(uit.size() - MAX_DUBBEL).append(" meer\n");
    }

    private static String vlag(JSONObject l, String k) { return l.optBoolean(k) ? " " + k : ""; }

    /** Regels uit "afzenders": een adres (E) of een domein (D). */
    private static String regels(String zout, JSONArray a) {
        List<String> uit = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && uit.size() < 12; i++) { String r = a.optString(i); if (!r.trim().isEmpty()) uit.add(k(zout, r.contains("@") ? "E" : "D", r)); }
        return uit.isEmpty() ? "-" : String.join(",", uit);
    }

    static String mailIdVan(JSONObject s) { JSONObject b = s.optJSONObject("bron"); return b == null ? "" : b.optString("mailId", ""); }

    /** Eén regel per factuur. */
    private static void factuur(StringBuilder b, JSONObject s, String zout, String focusSoort, String focusId, Map<String, JSONObject> levVan) {
        String sha = s.optString("sha");
        JSONObject bron = s.optJSONObject("bron"), km = s.optJSONObject("kenmerken"), h = s.optJSONObject("herkenning");
        b.append(k(zout, "F", sha)).append("factuur".equals(focusSoort) && sha.equals(focusId) ? " [GAAT OVER]" : "")
                .append(" lev=").append(FacturenLeren.levHash(zout, s.optString("leverancier")))
                .append(" maand=").append(FacturenDossier.maand(s).isEmpty() ? "-" : FacturenDossier.maand(s))
                .append(" bron=").append(bron == null ? "-" : bron.optString("soort", "-"));
        if (!s.optString("via").isEmpty()) b.append(" via=").append(FacturenLeren.levHash(zout, s.optString("via")));
        String m = mailIdVan(s);
        if (!m.isEmpty()) b.append(" mail=").append(k(zout, "M", m));
        if (km != null) {
            b.append(" afzender=").append(km.optString("soort", "-")).append(km.optBoolean("platform") ? "(platform)" : "").append(km.optBoolean("doorgestuurd") ? "(doorgestuurd)" : "")
                    .append(" D=").append(dash(k(zout, "D", km.optString("domein")))).append(" E=").append(dash(k(zout, "E", km.optString("adres"))))
                    .append(" N=").append(dash(k(zout, "N", km.optString("naam"))))
                    .append(" pdf: B=").append(lijst(zout, "B", km.optJSONArray("btw"))).append(" K=").append(lijst(zout, "K", km.optJSONArray("kvk")))
                    .append(" I=").append(lijst(zout, "I", km.optJSONArray("iban")));
            if (!km.optString("pdfNaam").isEmpty()) b.append(" pdfNaam=").append(k(zout, "N", km.optString("pdfNaam")));
            if (!km.optString("pdfDomein").isEmpty()) b.append(" pdfDomein=").append(k(zout, "D", km.optString("pdfDomein")));
        }
        b.append(" velden=").append(velden(s.optJSONObject("meta")));
        JSONObject meta = s.optJSONObject("meta");
        if (meta != null && "zelf".equals(meta.optString("bron"))) b.append("(zelf aangepast)");
        if (h != null && !h.optString("soort").isEmpty()) b.append(" oordeel=").append(h.optString("soort")).append(":").append(h.optInt("score"));
        String nb = s.optString("leverancierNaam");
        if (!nb.isEmpty()) {
            JSONObject l = levVan.get(s.optString("leverancier"));
            b.append(" naamBijFactuur=").append(naamSoort(nb)).append(l != null && !nb.equalsIgnoreCase(l.optString("naam")) ? "(anders dan de leverancier)" : "");
        }
        b.append('\n');
    }

    private static String dash(String s) { return s.isEmpty() ? "-" : s; }

    /** Met Android: de leveranciers, het dossier en de kennis van deze telefoon. */
    static String voor(Context c, String focusSoort, String focusId) {
        try {
            JSONObject items = FacturenDossier.alle(c);
            return bouw(Facturen.lijst(c), items, FacturenHerken.kennis(c), FacturenLeren.alles(c).optString("zout"), focusSoort, focusId);
        } catch (Throwable e) { return "Facturen: gegevens lezen lukte niet (" + e.getClass().getSimpleName() + ")\n"; }
    }
}
