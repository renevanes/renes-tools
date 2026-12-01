package nl.rene.tools;

import org.xml.sax.Attributes;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Office Open XML in de Documentlezer: Word (.docx), Excel (.xlsx) en PowerPoint (.pptx). Goed leesbaar, niet precies:
 * koppen, alinea's met vet/cursief/onderstreept/doorgestreept, links, lijsten, tabellen en plaatjes; per blad een tabel,
 * per dia de tekst. Zuiver Java (DocLezerTest).
 */
final class DocOoxml {
    private DocOoxml() { }

    static final long PER_STUK = 40L * 1024 * 1024, SAMEN = 120L * 1024 * 1024;
    static final int MAX_RIJEN = 5000, MAX_KOLOMMEN = 200;

    // ---------- gedeeld ----------

    /** Relaties van een deel (Id → doel, met het pad al opgelost; extern blijft zoals het is). */
    static Map<String, String> relaties(Map<String, byte[]> z, String deel) throws Exception {
        Map<String, String> r = new HashMap<>();
        int slash = deel.lastIndexOf('/');
        String map = slash < 0 ? "" : deel.substring(0, slash + 1), naam = deel.substring(slash + 1);
        byte[] x = z.get(map + "_rels/" + naam + ".rels");
        if (x == null) return r;
        DocXml.lees(x, new RelLezer(r, map));
        return r;
    }

    static final class RelLezer extends DocXml.Lezer {
        final Map<String, String> r; final String map;
        RelLezer(Map<String, String> r, String map) { this.r = r; this.map = map; }
        @Override void begin(String n, Attributes a) {
            if (!"Relationship".equals(n)) return;
            String id = DocXml.attr(a, "Id"), doel = DocXml.attr(a, "Target");
            boolean extern = "External".equals(DocXml.attr(a, "TargetMode"));
            r.put(id, extern ? doel : pad(map, doel));
        }
    }

    /** Pad van een doel ten opzichte van een map ("../media/a.png", "/xl/worksheets/sheet1.xml"). */
    static String pad(String map, String doel) {
        if (doel == null) return "";
        String p = doel.startsWith("/") ? doel.substring(1) : map + doel;
        Deque<String> d = new ArrayDeque<>();
        for (String s : p.split("/")) {
            if (s.isEmpty() || ".".equals(s)) continue;
            if ("..".equals(s)) { if (!d.isEmpty()) d.removeLast(); } else d.addLast(s);
        }
        return String.join("/", d);
    }

    static String mime(String naam) {
        String n = naam.toLowerCase(Locale.ROOT);
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".bmp")) return "image/bmp";
        if (n.endsWith(".webp")) return "image/webp";
        return ""; // emf, wmf, tiff e.d. tonen we niet
    }

    static void plaatje(DocModel m, Map<String, byte[]> z, String pad, String alt) {
        String mi = mime(pad);
        byte[] b = mi.isEmpty() ? null : z.get(pad);
        if (b != null) m.beeld(b, mi, alt);
    }

    static boolean aan(Attributes a) { String v = DocXml.attr(a, "val"); return v.isEmpty() || !("0".equals(v) || "false".equals(v) || "none".equals(v) || "off".equals(v)); }

    // ---------- Word ----------

    static void docx(byte[] data, DocModel m) throws Exception {
        Map<String, byte[]> z = DocXml.zip(data, n -> n.startsWith("word/") && (n.endsWith(".xml") || n.endsWith(".rels") || !mime(n).isEmpty()), PER_STUK, SAMEN);
        byte[] doc = z.get("word/document.xml");
        if (doc == null) throw new DocXml.Fout(Taal.T("Dit Word-bestand is beschadigd"));
        Map<String, String> rel = relaties(z, "word/document.xml");
        Map<String, Integer> koppen = new HashMap<>();
        byte[] st = z.get("word/styles.xml");
        if (st != null) stijlen(st, koppen);
        Map<String, Boolean> genummerd = new HashMap<>();
        byte[] num = z.get("word/numbering.xml");
        if (num != null) nummering(num, genummerd);
        DocXml.lees(doc, new WordLezer(m, z, rel, koppen, genummerd));
    }

    /** Welke stijlen koppen zijn (Kop 1 … 6, Titel, Ondertitel, of met een overzichtsniveau). */
    private static void stijlen(byte[] xml, Map<String, Integer> koppen) throws Exception { DocXml.lees(xml, new StijlLezer(koppen)); }

    static final class StijlLezer extends DocXml.Lezer {
            final Map<String, Integer> koppen;
            StijlLezer(Map<String, Integer> k) { koppen = k; }
            String id; int niveau;
            @Override void begin(String n, Attributes a) {
                switch (n) {
                    case "style": id = DocXml.attr(a, "styleId"); niveau = 0; break;
                    case "name": {
                        String v = DocXml.attr(a, "val").toLowerCase(Locale.ROOT);
                        if (v.matches("(heading|kop) ?[1-9]")) niveau = Math.min(6, v.charAt(v.length() - 1) - '0');
                        else if ("title".equals(v) || "titel".equals(v)) niveau = 1;
                        else if ("subtitle".equals(v) || "ondertitel".equals(v)) niveau = 2;
                        break;
                    }
                    case "outlineLvl": try { int l = Integer.parseInt(DocXml.attr(a, "val")); if (l < 9 && niveau == 0) niveau = Math.min(6, l + 1); } catch (Exception ignored) { } break;
                    default: break;
                }
            }
            @Override void eind(String n) { if ("style".equals(n)) { if (id != null && niveau > 0) koppen.put(id, niveau); id = null; } }
    }

    /** Per numId en niveau: genummerd (1, 2, 3 / a, b) of met opsommingstekens. Sleutel "numId:ilvl". */
    private static void nummering(byte[] xml, Map<String, Boolean> genummerd) throws Exception {
        Map<String, Map<String, Boolean>> abs = new HashMap<>();
        Map<String, String> numNaarAbs = new HashMap<>();
        DocXml.lees(xml, new NumLezer(abs, numNaarAbs));
        for (Map.Entry<String, String> e : numNaarAbs.entrySet()) {
            Map<String, Boolean> l = abs.get(e.getValue());
            if (l != null) for (Map.Entry<String, Boolean> x : l.entrySet()) genummerd.put(e.getKey() + ":" + x.getKey(), x.getValue());
        }
    }

    static final class NumLezer extends DocXml.Lezer {
            final Map<String, Map<String, Boolean>> abs; final Map<String, String> numNaarAbs;
            NumLezer(Map<String, Map<String, Boolean>> abs, Map<String, String> n) { this.abs = abs; numNaarAbs = n; }
            String absId, numId, lvl;
            @Override void begin(String n, Attributes a) {
                switch (n) {
                    case "abstractNum": absId = DocXml.attr(a, "abstractNumId"); abs.put(absId, new HashMap<>()); break;
                    case "lvl": lvl = DocXml.attr(a, "ilvl"); break;
                    case "numFmt": if (absId != null && lvl != null) { String v = DocXml.attr(a, "val"); abs.get(absId).put(lvl, !("bullet".equals(v) || "none".equals(v))); } break;
                    case "num": numId = DocXml.attr(a, "numId"); break;
                    case "abstractNumId": if (numId != null) numNaarAbs.put(numId, DocXml.attr(a, "val")); break;
                    default: break;
                }
            }
            @Override void eind(String n) { if ("abstractNum".equals(n)) absId = null; else if ("num".equals(n)) numId = null; else if ("lvl".equals(n)) lvl = null; }
    }

    /** Eén alinea in opbouw. */
    static final class Alinea {
        final List<DocModel.Run> runs = new ArrayList<>();
        final List<String> beelden = new ArrayList<>();
        String stijl = "", numId = "", ilvl = "0"; int niveau;
    }

    /** Eén tabel in opbouw. */
    static final class Tabel {
        final List<List<List<DocModel.Run>>> rijen = new ArrayList<>();
        List<List<DocModel.Run>> rij; List<DocModel.Run> cel; boolean kop;
    }

    static final class WordLezer extends DocXml.Lezer {
        final DocModel m; final Map<String, byte[]> z; final Map<String, String> rel; final Map<String, Integer> koppen; final Map<String, Boolean> genummerd;
        final Deque<Alinea> alineas = new ArrayDeque<>();
        final Deque<Tabel> tabellen = new ArrayDeque<>();
        boolean b, i, u, s, inRPr, inT, weg; int veldDiepte; String link = "";
        final StringBuilder t = new StringBuilder();

        WordLezer(DocModel m, Map<String, byte[]> z, Map<String, String> rel, Map<String, Integer> koppen, Map<String, Boolean> genummerd) {
            this.m = m; this.z = z; this.rel = rel; this.koppen = koppen; this.genummerd = genummerd;
        }

        private void erbij(String x) {
            Alinea p = alineas.peek();
            if (p != null && !x.isEmpty()) p.runs.add(new DocModel.Run(x, b, i, u, s, link));
        }

        @Override void begin(String n, Attributes a) {
            if (m.vol()) return;
            switch (n) {
                case "p": alineas.push(new Alinea()); break;
                case "pStyle": if (alineas.peek() != null) alineas.peek().stijl = DocXml.attr(a, "val"); break;
                case "outlineLvl": if (alineas.peek() != null) { try { alineas.peek().niveau = Math.min(6, Integer.parseInt(DocXml.attr(a, "val")) + 1); } catch (Exception ignored) { } } break;
                case "numId": if (alineas.peek() != null) alineas.peek().numId = DocXml.attr(a, "val"); break;
                case "ilvl": if (alineas.peek() != null) alineas.peek().ilvl = DocXml.attr(a, "val"); break;
                case "r": b = i = u = s = false; break;
                case "rPr": inRPr = true; break;
                case "b": if (inRPr) b = aan(a); break;
                case "i": if (inRPr) i = aan(a); break;
                case "u": if (inRPr) u = aan(a); break;
                case "strike": case "dstrike": if (inRPr) s = aan(a); break;
                case "t": if (!weg && veldDiepte == 0) { inT = true; t.setLength(0); } break;
                case "tab": if (!inRPr && alineas.peek() != null) erbij("\t"); break;
                case "br": case "cr": erbij("\n"); break;
                case "noBreakHyphen": erbij("-"); break;
                case "del": weg = true; break; // verwijderde tekst (wijzigingen bijhouden): niet tonen
                case "instrText": break;
                case "hyperlink": {
                    String id = DocXml.attrQ(a, "r:id");
                    link = DocModel.link(id.isEmpty() ? "" : rel.get(id));
                    break;
                }
                case "blip": { String id = DocXml.attrQ(a, "r:embed"); if (!id.isEmpty() && alineas.peek() != null && rel.containsKey(id)) alineas.peek().beelden.add(rel.get(id)); break; }
                case "imagedata": { String id = DocXml.attrQ(a, "r:id"); if (!id.isEmpty() && alineas.peek() != null && rel.containsKey(id)) alineas.peek().beelden.add(rel.get(id)); break; }
                case "tbl": tabellen.push(new Tabel()); break;
                case "tr": if (tabellen.peek() != null) { tabellen.peek().rij = new ArrayList<>(); } break;
                case "tblHeader": if (tabellen.peek() != null && tabellen.peek().rijen.isEmpty()) tabellen.peek().kop = aan(a); break;
                case "tc": if (tabellen.peek() != null) tabellen.peek().cel = new ArrayList<>(); break;
                case "txbxContent": break;
                default: break;
            }
        }

        @Override void tekst(char[] c, int st, int n) { if (inT && t.length() < 1_000_000) t.append(c, st, n); }

        @Override void eind(String n) {
            switch (n) {
                case "t": if (inT) { inT = false; erbij(t.toString()); } break;
                case "rPr": inRPr = false; break;
                case "del": weg = false; break;
                case "hyperlink": link = ""; break;
                case "p": {
                    Alinea p = alineas.isEmpty() ? null : alineas.pop();
                    if (p == null || m.vol()) break;
                    Tabel tb = tabellen.peek();
                    if (tb != null && tb.cel != null) { // in een tabelcel: alinea's onder elkaar in de cel
                        if (!tb.cel.isEmpty() && !p.runs.isEmpty()) tb.cel.add(new DocModel.Run("\n", false, false, false, false, ""));
                        tb.cel.addAll(p.runs);
                        break;
                    }
                    Integer kop = koppen.get(p.stijl);
                    int niveau = kop != null ? kop : p.niveau;
                    if (niveau > 0) m.kop(niveau, p.runs);
                    else if (!p.numId.isEmpty() && !"0".equals(p.numId)) {
                        int d = 0; try { d = Integer.parseInt(p.ilvl); } catch (Exception ignored) { }
                        m.punt(d, Boolean.TRUE.equals(genummerd.get(p.numId + ":" + p.ilvl)), p.runs);
                    } else m.alinea(p.runs);
                    for (String pad : p.beelden) plaatje(m, z, pad, "");
                    break;
                }
                case "tc": { Tabel tb = tabellen.peek(); if (tb != null && tb.rij != null && tb.cel != null) { if (tb.rij.size() < MAX_KOLOMMEN) tb.rij.add(tb.cel); tb.cel = null; } break; }
                case "tr": { Tabel tb = tabellen.peek(); if (tb != null && tb.rij != null) { if (tb.rijen.size() < MAX_RIJEN) tb.rijen.add(tb.rij); else m.afgekapt = true; tb.rij = null; } break; }
                case "tbl": {
                    Tabel tb = tabellen.isEmpty() ? null : tabellen.pop();
                    if (tb == null) break;
                    Tabel buiten = tabellen.peek();
                    if (buiten != null && buiten.cel != null) { // tabel in een tabel: als tekst in de cel erboven
                        for (List<List<DocModel.Run>> rij : tb.rijen) {
                            StringBuilder r = new StringBuilder();
                            for (List<DocModel.Run> c : rij) { if (r.length() > 0) r.append(" | "); r.append(DocModel.plat(c).replace('\n', ' ')); }
                            buiten.cel.add(new DocModel.Run((buiten.cel.isEmpty() ? "" : "\n") + r, false, false, false, false, ""));
                        }
                    } else m.tabel(tb.rijen, tb.kop);
                    break;
                }
                default: break;
            }
        }
    }

    // ---------- Excel ----------

    static void xlsx(byte[] data, DocModel m) throws Exception {
        Map<String, byte[]> z = DocXml.zip(data, n -> n.startsWith("xl/") && (n.endsWith(".xml") || n.endsWith(".rels")) && !n.startsWith("xl/media/"), PER_STUK, SAMEN);
        byte[] wb = z.get("xl/workbook.xml");
        if (wb == null) throw new DocXml.Fout(Taal.T("Dit Excel-bestand is beschadigd"));
        Map<String, String> rel = relaties(z, "xl/workbook.xml");
        List<String[]> bladen = new ArrayList<>();
        boolean[] jaar1904 = {false};
        DocXml.lees(wb, new WbLezer(bladen, jaar1904));
        List<String> gedeeld = gedeeldeTeksten(z.get("xl/sharedStrings.xml"));
        List<Boolean> datum = datumStijlen(z.get("xl/styles.xml"));
        for (String[] blad : bladen) {
            if (m.vol()) break;
            if ("hidden".equals(blad[2]) || "veryHidden".equals(blad[2])) continue;
            byte[] x = z.get(rel.get(blad[1]));
            if (x == null) continue;
            if (bladen.size() > 1) m.sectie(blad[0]);
            blad(x, gedeeld, datum, jaar1904[0], m);
        }
    }

    static final class WbLezer extends DocXml.Lezer {
        final List<String[]> bladen; final boolean[] jaar1904;
        WbLezer(List<String[]> b, boolean[] j) { bladen = b; jaar1904 = j; }
        @Override void begin(String n, Attributes a) {
            if ("sheet".equals(n)) bladen.add(new String[]{DocXml.attr(a, "name"), DocXml.attrQ(a, "r:id"), DocXml.attr(a, "state")});
            else if ("workbookPr".equals(n)) { String v = DocXml.attr(a, "date1904"); jaar1904[0] = "1".equals(v) || "true".equals(v); }
        }
    }

    private static List<String> gedeeldeTeksten(byte[] xml) throws Exception {
        List<String> l = new ArrayList<>();
        if (xml != null) DocXml.lees(xml, new SstLezer(l));
        return l;
    }

    static final class SstLezer extends DocXml.Lezer {
            final List<String> l;
            SstLezer(List<String> l) { this.l = l; }
            final StringBuilder si = new StringBuilder(); boolean inT, rph;
            @Override void begin(String n, Attributes a) { if ("si".equals(n)) si.setLength(0); else if ("t".equals(n) && !rph) inT = true; else if ("rPh".equals(n)) rph = true; }
            @Override void tekst(char[] c, int s, int n) { if (inT && si.length() < 100_000) si.append(c, s, n); }
            @Override void eind(String n) { if ("t".equals(n)) inT = false; else if ("rPh".equals(n)) rph = false; else if ("si".equals(n) && l.size() < 2_000_000) l.add(si.toString()); }
    }

    /** Per celstijl (index in cellXfs): is het een datum- of tijdnotatie? */
    private static List<Boolean> datumStijlen(byte[] xml) throws Exception {
        List<Boolean> l = new ArrayList<>();
        if (xml == null) return l;
        Map<String, String> eigen = new HashMap<>();
        List<String> xfs = new ArrayList<>();
        DocXml.lees(xml, new XfLezer(eigen, xfs));
        for (String id : xfs) {
            int i = -1; try { i = Integer.parseInt(id); } catch (Exception ignored) { }
            boolean d = (i >= 14 && i <= 22) || (i >= 45 && i <= 47);
            if (!d && eigen.containsKey(id)) d = isDatumCode(eigen.get(id));
            l.add(d);
        }
        return l;
    }

    static final class XfLezer extends DocXml.Lezer {
        final Map<String, String> eigen; final List<String> xfs; boolean inXfs;
        XfLezer(Map<String, String> e, List<String> x) { eigen = e; xfs = x; }
        @Override void begin(String n, Attributes a) {
            if ("numFmt".equals(n)) eigen.put(DocXml.attr(a, "numFmtId"), DocXml.attr(a, "formatCode"));
            else if ("cellXfs".equals(n)) inXfs = true;
            else if ("xf".equals(n) && inXfs) xfs.add(DocXml.attr(a, "numFmtId"));
        }
        @Override void eind(String n) { if ("cellXfs".equals(n)) inXfs = false; }
    }

    /** Een eigen getalnotatie met d/m/j/u/s buiten aanhalingstekens en [kleur] = datum of tijd. */
    static boolean isDatumCode(String code) {
        if (code == null) return false;
        boolean q = false; int haak = 0;
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '"') q = !q;
            else if (q) continue;
            else if (c == '\\') i++;
            else if (c == '[') haak++;
            else if (c == ']') haak = Math.max(0, haak - 1);
            else if (haak == 0 && "dmyhsDMYHS".indexOf(c) >= 0) return true;
        }
        return false;
    }

    private static void blad(byte[] xml, List<String> gedeeld, List<Boolean> datum, boolean j1904, DocModel m) throws Exception {
        java.util.TreeMap<Integer, java.util.TreeMap<Integer, String>> rijen = new java.util.TreeMap<>();
        boolean[] te = {false};
        DocXml.lees(xml, new BladLezer(rijen, te, gedeeld, datum, j1904));
        if (te[0]) m.afgekapt = true;
        if (rijen.isEmpty()) return;
        int eersteRij = rijen.firstKey(), laatsteRij = rijen.lastKey(), eersteKol = Integer.MAX_VALUE, laatsteKol = 0;
        for (java.util.TreeMap<Integer, String> r : rijen.values()) { eersteKol = Math.min(eersteKol, r.firstKey()); laatsteKol = Math.max(laatsteKol, r.lastKey()); }
        List<List<List<DocModel.Run>>> tabel = new ArrayList<>();
        for (int r = eersteRij; r <= laatsteRij; r++) {
            java.util.TreeMap<Integer, String> rij = rijen.get(r);
            List<List<DocModel.Run>> cellen = new ArrayList<>();
            for (int k = eersteKol; k <= laatsteKol; k++) cellen.add(DocModel.tekst(rij == null ? null : rij.get(k)));
            tabel.add(cellen);
        }
        m.tabel(tabel, false);
    }

    static final class BladLezer extends DocXml.Lezer {
            final java.util.TreeMap<Integer, java.util.TreeMap<Integer, String>> rijen; final boolean[] te; final List<String> gedeeld; final List<Boolean> datum; final boolean j1904;
            BladLezer(java.util.TreeMap<Integer, java.util.TreeMap<Integer, String>> r, boolean[] te, List<String> g, List<Boolean> d, boolean j) { rijen = r; this.te = te; gedeeld = g; datum = d; j1904 = j; }
            int rij = -1, kol = -1, stijl; String type = ""; final StringBuilder v = new StringBuilder(); boolean inV, inIs, inT; int volgendeRij;
            @Override void begin(String n, Attributes a) {
                switch (n) {
                    case "row": { String r = DocXml.attr(a, "r"); try { rij = Integer.parseInt(r) - 1; } catch (Exception e) { rij = volgendeRij; } volgendeRij = rij + 1; kol = -1; break; }
                    case "c": {
                        String r = DocXml.attr(a, "r");
                        int k = r.isEmpty() ? kol + 1 : kolom(r);
                        kol = k; type = DocXml.attr(a, "t");
                        try { stijl = Integer.parseInt(DocXml.attr(a, "s")); } catch (Exception e) { stijl = -1; }
                        v.setLength(0); break;
                    }
                    case "v": inV = true; break;
                    case "is": inIs = true; break;
                    case "t": if (inIs) inT = true; break;
                    default: break;
                }
            }
            @Override void tekst(char[] c, int s, int n) { if ((inV || inT) && v.length() < 100_000) v.append(c, s, n); }
            @Override void eind(String n) {
                switch (n) {
                    case "v": inV = false; break;
                    case "t": inT = false; break;
                    case "is": inIs = false; break;
                    case "c": {
                        if (rij < 0 || kol < 0 || v.length() == 0) break;
                        if (rij >= MAX_RIJEN || kol >= MAX_KOLOMMEN) { te[0] = true; break; }
                        String w = waarde(v.toString(), type, stijl >= 0 && stijl < datum.size() && datum.get(stijl), gedeeld, j1904);
                        if (!w.isEmpty()) rijen.computeIfAbsent(rij, k -> new java.util.TreeMap<>()).put(kol, w);
                        break;
                    }
                    default: break;
                }
            }
    }

    /** "AB12" → 27 (A = 0). */
    static int kolom(String ref) {
        int k = 0, i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) { k = k * 26 + (Character.toUpperCase(ref.charAt(i)) - 'A' + 1); i++; if (k > 20_000) break; }
        return k - 1;
    }

    static String waarde(String v, String type, boolean isDatum, List<String> gedeeld, boolean j1904) {
        switch (type) {
            case "s": try { int i = Integer.parseInt(v.trim()); return i >= 0 && i < gedeeld.size() ? gedeeld.get(i) : ""; } catch (Exception e) { return ""; }
            case "b": return "1".equals(v.trim()) ? "WAAR" : "ONWAAR";
            case "str": case "inlineStr": case "e": return v;
            default:
                if (isDatum) { String d = datum(v, j1904); if (d != null) return d; }
                return getal(v);
        }
    }

    /** Een getal zoals Excel het ongeveer toont: hooguit 12 cijfers nauwkeurig, zonder nullen achteraan. */
    static String getal(String v) {
        try {
            BigDecimal b = new BigDecimal(v.trim());
            b = b.round(new MathContext(12)).stripTrailingZeros();
            if (b.scale() < 0 && b.precision() - b.scale() <= 15) b = b.setScale(0);
            return b.toPlainString();
        } catch (Exception e) { return v; }
    }

    /** Excel-datum (dagen sinds 30-12-1899, of 1904) als JJJJ-MM-DD of JJJJ-MM-DD UU:MM (vast, machinaal). */
    static String datum(String v, boolean j1904) {
        try {
            double d = Double.parseDouble(v.trim());
            if (d < 0 || d > 2_958_465) return null;
            long dagen = (long) Math.floor(d);
            long sec = Math.round((d - dagen) * 86400);
            if (sec >= 86400) { dagen++; sec -= 86400; }
            java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
            c.clear();
            if (j1904) c.set(1904, 0, 1); else c.set(1899, 11, 30);
            c.add(java.util.Calendar.DATE, (int) dagen);
            String dag = String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH));
            if (dagen == 0 && !j1904) dag = ""; // alleen een tijd
            if (sec == 0) return dag.isEmpty() ? "00:00" : dag;
            String tijd = String.format(Locale.ROOT, "%02d:%02d", sec / 3600, (sec / 60) % 60);
            return dag.isEmpty() ? tijd : dag + " " + tijd;
        } catch (Exception e) { return null; }
    }

    // ---------- PowerPoint ----------

    static void pptx(byte[] data, DocModel m) throws Exception {
        Map<String, byte[]> z = DocXml.zip(data, n -> n.startsWith("ppt/") && (n.endsWith(".xml") || n.endsWith(".rels") || !mime(n).isEmpty())
                && !n.startsWith("ppt/slideMasters/") && !n.startsWith("ppt/slideLayouts/") && !n.startsWith("ppt/theme/"), PER_STUK, SAMEN);
        byte[] pres = z.get("ppt/presentation.xml");
        if (pres == null) throw new DocXml.Fout(Taal.T("Dit PowerPoint-bestand is beschadigd"));
        Map<String, String> rel = relaties(z, "ppt/presentation.xml");
        List<String> dias = new ArrayList<>();
        DocXml.lees(pres, new SldLezer(rel, dias));
        int nr = 0;
        for (String dia : dias) {
            if (m.vol()) break;
            byte[] x = z.get(dia);
            if (x == null) continue;
            m.sectie(Taal.T("Dia") + " " + (++nr));
            Map<String, String> drel = relaties(z, dia);
            DocXml.lees(x, new DiaLezer(m, z, drel, false));
            for (String doel : drel.values()) if (doel.contains("notesSlide")) {
                byte[] nt = z.get(doel);
                if (nt != null) DocXml.lees(nt, new DiaLezer(m, z, new HashMap<>(), true));
            }
        }
    }

    static final class SldLezer extends DocXml.Lezer {
        final Map<String, String> rel; final List<String> dias;
        SldLezer(Map<String, String> r, List<String> d) { rel = r; dias = d; }
        @Override void begin(String n, Attributes a) { if ("sldId".equals(n)) { String d = rel.get(DocXml.attrQ(a, "r:id")); if (d != null) dias.add(d); } }
    }

    /** De tekst van een dia (of de notities erbij): titels worden koppen, de rest alinea's of punten. */
    static final class DiaLezer extends DocXml.Lezer {
        final DocModel m; final Map<String, byte[]> z; final Map<String, String> rel; final boolean notities;
        boolean titel, inT, b, i, u, inRPr, overslaan; int lvl, tabelDiepte;
        String link = "";
        List<DocModel.Run> p;
        final StringBuilder t = new StringBuilder();
        Tabel tb;

        DiaLezer(DocModel m, Map<String, byte[]> z, Map<String, String> rel, boolean notities) { this.m = m; this.z = z; this.rel = rel; this.notities = notities; }

        @Override void begin(String n, Attributes a) {
            switch (n) {
                case "sp": titel = false; overslaan = false; break;
                case "ph": {
                    String ty = DocXml.attr(a, "type");
                    titel = "title".equals(ty) || "ctrTitle".equals(ty);
                    if (notities) overslaan = !"body".equals(ty); // in de notities alleen de tekst, niet het plaatje van de dia of het nummer
                    else overslaan = "sldNum".equals(ty) || "dt".equals(ty) || "ftr".equals(ty);
                    break;
                }
                case "p": p = new ArrayList<>(); lvl = 0; break;
                case "pPr": { String l = DocXml.attr(a, "lvl"); try { lvl = l.isEmpty() ? 0 : Integer.parseInt(l); } catch (Exception e) { lvl = 0; } break; }
                case "r": b = i = u = false; break;
                case "rPr": inRPr = true; b = "1".equals(DocXml.attr(a, "b")); i = "1".equals(DocXml.attr(a, "i")); u = !DocXml.attr(a, "u").isEmpty() && !"none".equals(DocXml.attr(a, "u")); break;
                case "hlinkClick": if (inRPr) { String id = DocXml.attrQ(a, "r:id"); link = DocModel.link(id.isEmpty() ? "" : rel.get(id)); } break;
                case "t": inT = true; t.setLength(0); break;
                case "br": if (p != null) p.add(new DocModel.Run("\n", false, false, false, false, "")); break;
                case "blip": if (!notities) { String id = DocXml.attrQ(a, "r:embed"); if (rel.containsKey(id)) plaatje(m, z, rel.get(id), ""); } break;
                case "tbl": tabelDiepte++; if (tabelDiepte == 1) tb = new Tabel(); break;
                case "tr": if (tb != null) tb.rij = new ArrayList<>(); break;
                case "tc": if (tb != null) tb.cel = new ArrayList<>(); break;
                default: break;
            }
        }
        @Override void tekst(char[] c, int s, int n) { if (inT && t.length() < 1_000_000) t.append(c, s, n); }
        @Override void eind(String n) {
            switch (n) {
                case "rPr": inRPr = false; break;
                case "r": link = ""; break;
                case "t": inT = false; if (p != null && t.length() > 0) p.add(new DocModel.Run(t.toString(), b, i, u, false, link)); break;
                case "p": {
                    if (p == null) break;
                    if (tb != null && tb.cel != null) { if (!tb.cel.isEmpty() && !p.isEmpty()) tb.cel.add(new DocModel.Run("\n", false, false, false, false, "")); tb.cel.addAll(p); }
                    else if (overslaan) { /* niets */ }
                    else if (notities) { if (!DocModel.plat(p).trim().isEmpty()) { List<DocModel.Run> l = new ArrayList<>(); l.add(new DocModel.Run(Taal.T("Notities") + ": ", true, false, false, false, "")); l.addAll(p); m.alinea(l); } }
                    else if (titel) m.kop(2, p);
                    else if (lvl > 0) m.punt(lvl - 1, false, p);
                    else m.alinea(p);
                    p = null;
                    break;
                }
                case "tc": if (tb != null && tb.rij != null && tb.cel != null) { tb.rij.add(tb.cel); tb.cel = null; } break;
                case "tr": if (tb != null && tb.rij != null) { tb.rijen.add(tb.rij); tb.rij = null; } break;
                case "tbl": tabelDiepte--; if (tabelDiepte == 0 && tb != null) { m.tabel(tb.rijen, true); tb = null; } break;
                default: break;
            }
        }
    }
}
