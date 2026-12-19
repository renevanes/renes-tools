package nl.rene.tools;

import nl.rene.kern.Taal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maakt een PDF met formuliervelden en annotaties plat: wat een lezer er bovenop tekent (ingevulde velden, een
 * handtekening, tekstvakken) komt als gewone pagina-inhoud in een nieuw bestand, zonder formulier en zonder annotaties.
 * Daarna kan PdfOverlay er veilig een laag op leggen. Zuiver Java (getest in PdfPlatTest).
 */
final class PdfPlat {
    private PdfPlat() { }

    static final int MAX_PAGINAS = 30, MAX_ANNOTATIES = 2000;

    static final int MAX_TEKSTEN = 300, MAX_TEKST = 200;

    static final class Uitkomst {
        final byte[] pdf; final int getekend, weg;
        /** De tekst die in velden en tekstannotaties stond (waar en wat), om het formulier te kunnen nakijken en verbeteren. */
        final List<Tekst> teksten;
        Uitkomst(byte[] pdf, int getekend, int weg, List<Tekst> teksten) { this.pdf = pdf; this.getekend = getekend; this.weg = weg; this.teksten = teksten; }
        boolean veranderd() { return getekend + weg > 0; }
    }

    /** Tekst van één getekend veld of één tekstannotatie: pagina, Rect (PDF-punten, oorsprong linksonder) en de tekst. */
    static final class Tekst {
        final int pagina; final double[] rect; final String tekst;
        Tekst(int pagina, double[] rect, String tekst) { this.pagina = pagina; this.rect = rect; this.tekst = tekst; }
    }

    /** Heeft een pagina annotaties of formuliervelden (dan weigert PdfOverlay.editableBox hem)? */
    static boolean heeftAnnotaties(PdfSplit pdf) throws IOException {
        for (PdfSplit.Dict p : pdf.pages) {
            Object a = pdf.resolve(p.get("Annots"));
            // Zoals PdfOverlay.editableBox: alles behalve een lege lijst telt.
            if (a != null && a != PdfSplit.NULL && (!(a instanceof List) || !((List<?>) a).isEmpty())) return true;
        }
        return false;
    }

    /** Zonder annotaties: dezelfde bytes. Anders een nieuwe, platte PDF met dezelfde pagina's. */
    static Uitkomst plat(byte[] data) throws IOException {
        PdfSplit src = new PdfSplit(data);
        if (!heeftAnnotaties(src)) return new Uitkomst(data, 0, 0, new ArrayList<>());
        int n = src.pageCount();
        if (n < 1 || n > MAX_PAGINAS) throw new IOException(Taal.T("Deze PDF heeft te veel pagina's"));
        Map<Integer, Integer> pageNum = new HashMap<>();
        Set<Integer> allPages = new HashSet<>();
        for (PdfSplit.Ref r : src.pageRefs) if (r != null) allPages.add(r.num);
        PdfSplit.Writer w = new PdfSplit.Writer(src);
        int catalog = w.reserve(), tree = w.reserve();
        List<Integer> newPages = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int num = w.reserve(); newPages.add(num);
            PdfSplit.Ref r = src.pageRefs.get(i);
            if (r != null && !pageNum.containsKey(r.num)) pageNum.put(r.num, num);
        }
        w.pageNum = pageNum; w.allPages = allPages;
        // Veel invullers laten /Resources weg in het uiterlijk en rekenen op /DR van het formulier (dat hier wegvalt).
        Object rootO = src.resolve(src.trailer.get("Root")), dr = null;
        if (rootO instanceof PdfSplit.Dict) {
            Object af = src.resolve(((PdfSplit.Dict) rootO).get("AcroForm"));
            if (af instanceof PdfSplit.Dict) dr = ((PdfSplit.Dict) af).get("DR");
        }
        Object drKopie = null;
        int getekend = 0, weg = 0, totaal = 0;
        List<Tekst> teksten = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            PdfSplit.Dict s = src.pages.get(k), page = new PdfSplit.Dict();
            for (Map.Entry<String, Object> e : s.m.entrySet()) {
                String key = e.getKey();
                if (key.equals("Parent") || key.equals("StructParents") || key.equals("B") || key.equals("PieceInfo")
                        || key.equals("Annots") || key.equals("Contents") || key.equals("Resources") || key.equals("AA")) continue;
                page.m.put(key, w.copy(e.getValue(), 0));
            }
            page.m.put("Type", new PdfSplit.Name("Page"));
            page.m.put("Parent", new PdfSplit.Ref(tree, 0));
            PdfSplit.Dict res = eigen(w, w.copy(s.get("Resources"), 0));
            PdfSplit.Dict xo = eigen(w, res.get("XObject"));
            StringBuilder na = new StringBuilder("\nQ\n");
            PdfSplit.Dict gs = null;
            int teken = 0;
            Object annots = src.resolve(s.get("Annots"));
            if (annots != null && annots != PdfSplit.NULL && !(annots instanceof List)) weg++; // geen lijst: valt weg
            for (Object a : lijst(src, s.get("Annots"))) {
                if (++totaal > MAX_ANNOTATIES) throw new IOException(Taal.T("Deze PDF heeft te veel annotaties"));
                Object ad = src.resolve(a);
                if (!(ad instanceof PdfSplit.Dict)) { weg++; continue; }
                PdfSplit.Dict annot = (PdfSplit.Dict) ad;
                int flags = src.num(annot.get("F"));
                PdfSplit.Name sub = naam(src, annot.get("Subtype"));
                if ((flags & (2 | 32)) != 0 || (sub != null && "Popup".equals(sub.n))) { weg++; continue; } // verborgen, niet op scherm
                double[] rect = rechthoek(src, annot.get("Rect"));
                if (rect == null) { weg++; continue; }
                Object ref = uiterlijk(src, annot);
                Object vorm; double[] bbox, matrix;
                if (ref != null) {
                    PdfSplit.Stream st = (PdfSplit.Stream) src.resolve(ref);
                    bbox = rechthoek(src, st.dict.get("BBox"));
                    matrix = getallen(src, st.dict.get("Matrix"), 6);
                    if (bbox == null) { weg++; continue; }
                    vorm = w.copy(ref, 0);
                    Object kopie = vorm instanceof PdfSplit.Ref ? w.objs.get(((PdfSplit.Ref) vorm).num) : vorm;
                    if (!(kopie instanceof PdfSplit.Stream)) { weg++; continue; }
                    ((PdfSplit.Stream) kopie).dict.m.put("Type", new PdfSplit.Name("XObject"));
                    ((PdfSplit.Stream) kopie).dict.m.put("Subtype", new PdfSplit.Name("Form"));
                    if (((PdfSplit.Stream) kopie).dict.get("Resources") == null && dr != null) {
                        if (drKopie == null) drKopie = w.copy(dr, 0);
                        ((PdfSplit.Stream) kopie).dict.m.put("Resources", drKopie);
                    }
                } else {
                    PdfSplit.Stream tekst = tekstVeld(src, annot, rect[2] - rect[0], rect[3] - rect[1]);
                    if (tekst == null) { weg++; continue; }
                    int num = w.reserve(); w.set(num, tekst); vorm = new PdfSplit.Ref(num, 0);
                    bbox = new double[]{0, 0, rect[2] - rect[0], rect[3] - rect[1]}; matrix = null;
                }
                double[] cm = plaats(rect, bbox, matrix);
                if (cm == null) { weg++; continue; }
                String name = "RTPlat" + teken; while (xo.m.containsKey(name)) name += "X";
                xo.m.put(name, vorm);
                na.append("q ");
                Object ca = src.resolve(annot.get("CA"));
                if (ca instanceof PdfSplit.Num && ((PdfSplit.Num) ca).v() >= 0 && ((PdfSplit.Num) ca).v() < 1) {
                    if (gs == null) gs = eigen(w, res.get("ExtGState"));
                    String gn = "RTPlatGs" + teken; while (gs.m.containsKey(gn)) gn += "X";
                    PdfSplit.Dict g = new PdfSplit.Dict();
                    String v = f(((PdfSplit.Num) ca).v());
                    g.m.put("Type", new PdfSplit.Name("ExtGState")); g.m.put("CA", new PdfSplit.Num(v)); g.m.put("ca", new PdfSplit.Num(v));
                    gs.m.put(gn, g); na.append('/').append(gn).append(" gs ");
                }
                for (double v : cm) na.append(String.format(Locale.ROOT, "%.6f ", v));
                na.append("cm /").append(name).append(" Do Q\n");
                teken++; getekend++;
                String waarde = waarde(src, annot, sub);
                if (waarde != null && teksten.size() < MAX_TEKSTEN) teksten.add(new Tekst(k, rect, waarde));
            }
            if (!xo.m.isEmpty()) res.m.put("XObject", xo);
            if (gs != null) res.m.put("ExtGState", gs);
            page.m.put("Resources", res);
            List<Object> contents = new ArrayList<>();
            int voor = w.reserve(); w.set(voor, stroom(new PdfSplit.Dict(), "q\n"));
            contents.add(new PdfSplit.Ref(voor, 0));
            Object oud = s.get("Contents"), opgelost = src.resolve(oud);
            if (opgelost instanceof List) for (Object c : (List<?>) opgelost) contents.add(w.copy(c, 0));
            else if (opgelost instanceof PdfSplit.Stream) contents.add(w.copy(oud, 0));
            else if (oud != null && opgelost != PdfSplit.NULL) throw new IOException(Taal.T("Pagina-inhoud is niet ondersteund"));
            int na2 = w.reserve(); w.set(na2, stroom(new PdfSplit.Dict(), na.toString()));
            contents.add(new PdfSplit.Ref(na2, 0));
            page.m.put("Contents", contents);
            w.set(newPages.get(k), page);
        }
        PdfSplit.Dict pagesDict = new PdfSplit.Dict();
        pagesDict.m.put("Type", new PdfSplit.Name("Pages"));
        List<Object> kids = new ArrayList<>();
        for (int num : newPages) kids.add(new PdfSplit.Ref(num, 0));
        pagesDict.m.put("Kids", kids);
        pagesDict.m.put("Count", new PdfSplit.Num(String.valueOf(n)));
        w.set(tree, pagesDict);
        PdfSplit.Dict cat = new PdfSplit.Dict();
        cat.m.put("Type", new PdfSplit.Name("Catalog"));
        cat.m.put("Pages", new PdfSplit.Ref(tree, 0));
        w.set(catalog, cat);
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 4096);
        w.write(out, catalog, src.header());
        return new Uitkomst(out.toByteArray(), getekend, weg, teksten);
    }

    /** Het normale uiterlijk (/AP /N, bij een keuzevakje de stand uit /AS) als verwijzing naar een stream, of null. */
    static Object uiterlijk(PdfSplit pdf, PdfSplit.Dict annot) throws IOException {
        Object ap = pdf.resolve(annot.get("AP"));
        if (!(ap instanceof PdfSplit.Dict)) return null;
        Object nRef = ((PdfSplit.Dict) ap).get("N"), nv = pdf.resolve(nRef);
        if (nv instanceof PdfSplit.Dict) {
            PdfSplit.Name as = naam(pdf, annot.get("AS"));
            if (as == null) return null;
            nRef = ((PdfSplit.Dict) nv).get(as.n); nv = pdf.resolve(nRef);
        }
        return nv instanceof PdfSplit.Stream && nRef instanceof PdfSplit.Ref ? nRef : null;
    }

    /** De matrix die het uiterlijk (BBox na Matrix) precies in Rect zet; Do past Matrix zelf nog toe. */
    static double[] plaats(double[] rect, double[] bbox, double[] matrix) {
        double[] m = matrix == null ? new double[]{1, 0, 0, 1, 0, 0} : matrix;
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        double[][] hoeken = {{bbox[0], bbox[1]}, {bbox[2], bbox[1]}, {bbox[0], bbox[3]}, {bbox[2], bbox[3]}};
        for (double[] p : hoeken) {
            double x = m[0] * p[0] + m[2] * p[1] + m[4], y = m[1] * p[0] + m[3] * p[1] + m[5];
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
        }
        double bw = x1 - x0, bh = y1 - y0, rw = rect[2] - rect[0], rh = rect[3] - rect[1];
        if (!(bw > 1e-6) || !(bh > 1e-6) || !(rw > 0) || !(rh > 0)) return null;
        double sx = rw / bw, sy = rh / bh;
        double[] cm = {sx, 0, 0, sy, rect[0] - sx * x0, rect[1] - sy * y0};
        for (double v : cm) if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 1e7) return null;
        return cm;
    }

    // ---------- tekstvelden zonder uiterlijk (alleen een waarde, NeedAppearances) ----------

    // Eenduidige getallen (lineair: /DA komt van buiten en Android kan een zoekopdracht niet afbreken).
    private static final String GETAL = "(?:\\d{1,6}(?:\\.\\d{0,6})?|\\.\\d{1,6})", W = "[ \\t\\r\\n\\f]";
    private static final Pattern GROOTTE = Pattern.compile("/[^ \\t\\r\\n\\f/]{1,64}" + W + "+(" + GETAL + ")" + W + "+Tf");
    private static final Pattern KLEUR = Pattern.compile("(?:^|" + W + ")(" + GETAL + W + "+(?:" + GETAL + W + "+" + GETAL + W + "+rg|g|" + GETAL + W + "+" + GETAL + W + "+" + GETAL + W + "+k))(?=" + W + "|$)");

    /** De zichtbare tekst van een tekstveld, keuzeveld of tekstannotatie (FreeText), of null. Nooit van een wachtwoordveld. */
    static String waarde(PdfSplit pdf, PdfSplit.Dict annot, PdfSplit.Name sub) throws IOException {
        Object v;
        if (sub != null && "FreeText".equals(sub.n)) v = pdf.resolve(annot.get("Contents"));
        else {
            PdfSplit.Name ft = naam(pdf, erf(pdf, annot, "FT"));
            if (ft == null || !("Tx".equals(ft.n) || "Ch".equals(ft.n)) || (pdf.num(erf(pdf, annot, "Ff")) & 8192) != 0) return null;
            v = pdf.resolve(erf(pdf, annot, "V"));
            if (v instanceof List && !((List<?>) v).isEmpty()) v = pdf.resolve(((List<?>) v).get(0));
        }
        if (!(v instanceof PdfSplit.Str)) return null;
        String t = tekst(((PdfSplit.Str) v).b).replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\p{Cntrl}", "").trim();
        if (t.isEmpty()) return null;
        return t.length() > MAX_TEKST ? t.substring(0, MAX_TEKST) : t;
    }

    /** Een eenvoudig uiterlijk (Helvetica) voor een ingevuld tekst- of keuzeveld zonder eigen uiterlijk; anders null. */
    static PdfSplit.Stream tekstVeld(PdfSplit pdf, PdfSplit.Dict annot, double w, double h) throws IOException {
        PdfSplit.Name ft = naam(pdf, erf(pdf, annot, "FT"));
        if (ft == null || !("Tx".equals(ft.n) || "Ch".equals(ft.n))) return null;
        Object v = pdf.resolve(erf(pdf, annot, "V"));
        if (v instanceof List && !((List<?>) v).isEmpty()) v = pdf.resolve(((List<?>) v).get(0));
        if (!(v instanceof PdfSplit.Str)) return null;
        String waarde = tekst(((PdfSplit.Str) v).b);
        if (waarde.trim().isEmpty() || w <= 0 || h <= 0) return null;
        Object daO = pdf.resolve(erf(pdf, annot, "DA"));
        String da = daO instanceof PdfSplit.Str ? new String(((PdfSplit.Str) daO).b, 0, Math.min(256, ((PdfSplit.Str) daO).b.length), StandardCharsets.ISO_8859_1) : "";
        double grootte = 0;
        Matcher g = GROOTTE.matcher(da);
        if (g.find()) try { grootte = Double.parseDouble(g.group(1)); } catch (NumberFormatException ignored) { }
        int ff = pdf.num(erf(pdf, annot, "Ff"));
        if ((ff & 8192) != 0) return null; // wachtwoordveld: nooit leesbaar op de pagina
        boolean meer = (ff & 4096) != 0;
        String[] regels = meer ? waarde.split("\r\n|\r|\n", 50) : new String[]{waarde.replaceAll("[\r\n]+", " ")};
        if (grootte <= 0 || grootte > 200) grootte = Math.max(4, Math.min(12, (meer ? h / Math.max(1, regels.length) / 1.15 : h * .7)));
        Matcher k = KLEUR.matcher(da);
        String kleur = k.find() ? k.group(1).trim() : "0 g";
        int q = pdf.num(erf(pdf, annot, "Q"));
        StringBuilder c = new StringBuilder("/Tx BMC\nq\n1 1 ").append(f(w - 2)).append(' ').append(f(h - 2)).append(" re W n\nBT\n/Helv ")
                .append(f(grootte)).append(" Tf\n").append(kleur).append('\n');
        double regelHoogte = grootte * 1.15;
        double y = meer ? h - 2 - grootte : (h - grootte) / 2 + grootte * .22;
        for (String regel : regels) {
            double breedte = regel.length() * grootte * .5;
            double x = q == 1 ? (w - breedte) / 2 : q == 2 ? w - 2 - breedte : 2;
            c.append("1 0 0 1 ").append(f(Math.max(2, x))).append(' ').append(f(y)).append(" Tm (");
            for (byte b : winAnsi(regel)) {
                int u = b & 0xff;
                if (u == '(' || u == ')' || u == '\\') c.append('\\').append((char) u);
                else if (u < 32 || u > 126) c.append('\\').append(String.format(Locale.ROOT, "%03o", u));
                else c.append((char) u);
            }
            c.append(") Tj\n");
            y -= regelHoogte;
        }
        c.append("ET\nQ\nEMC\n");
        PdfSplit.Dict d = new PdfSplit.Dict();
        d.m.put("Type", new PdfSplit.Name("XObject"));
        d.m.put("Subtype", new PdfSplit.Name("Form"));
        List<Object> bbox = new ArrayList<>();
        for (double x : new double[]{0, 0, w, h}) bbox.add(new PdfSplit.Num(f(x)));
        d.m.put("BBox", bbox);
        PdfSplit.Dict font = new PdfSplit.Dict();
        font.m.put("Type", new PdfSplit.Name("Font"));
        font.m.put("Subtype", new PdfSplit.Name("Type1"));
        font.m.put("BaseFont", new PdfSplit.Name("Helvetica"));
        font.m.put("Encoding", new PdfSplit.Name("WinAnsiEncoding"));
        PdfSplit.Dict fonts = new PdfSplit.Dict(); fonts.m.put("Helv", font);
        PdfSplit.Dict res = new PdfSplit.Dict(); res.m.put("Font", fonts);
        d.m.put("Resources", res);
        return stroom(d, c.toString());
    }

    /** PDF-tekst: UTF-16BE met BOM, anders (bijna) Latin-1. */
    static String tekst(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        return new String(b, StandardCharsets.ISO_8859_1);
    }
    static byte[] winAnsi(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < s.length() && o.size() < 2000; i++) {
            char ch = s.charAt(i);
            if (ch == '€') o.write(0x80);
            else if (ch == '\t') o.write(' ');
            else if (ch >= 32 && ch < 256 && (ch < 127 || ch >= 160)) o.write(ch);
            else o.write('?');
        }
        return o.toByteArray();
    }

    // ---------- hulpjes ----------

    /** Een waarde van het veld, ook van een ouder (/Parent), hooguit 20 stappen. */
    private static Object erf(PdfSplit pdf, PdfSplit.Dict d, String key) throws IOException {
        Object cur = d;
        for (int i = 0; i < 20 && cur instanceof PdfSplit.Dict; i++) {
            Object v = ((PdfSplit.Dict) cur).get(key);
            if (v != null) return v;
            cur = pdf.resolve(((PdfSplit.Dict) cur).get("Parent"));
        }
        return null;
    }
    private static PdfSplit.Dict eigen(PdfSplit.Writer w, Object o) {
        if (o instanceof PdfSplit.Ref) o = w.objs.get(((PdfSplit.Ref) o).num);
        PdfSplit.Dict d = new PdfSplit.Dict();
        if (o instanceof PdfSplit.Dict) d.m.putAll(((PdfSplit.Dict) o).m);
        return d;
    }
    private static List<?> lijst(PdfSplit pdf, Object o) throws IOException {
        Object r = pdf.resolve(o);
        return r instanceof List ? (List<?>) r : new ArrayList<>();
    }
    private static PdfSplit.Name naam(PdfSplit pdf, Object o) throws IOException {
        Object r = pdf.resolve(o);
        return r instanceof PdfSplit.Name ? (PdfSplit.Name) r : null;
    }
    private static double[] getallen(PdfSplit pdf, Object o, int n) throws IOException {
        Object r = pdf.resolve(o);
        if (!(r instanceof List) || ((List<?>) r).size() != n) return null;
        double[] v = new double[n];
        for (int i = 0; i < n; i++) {
            Object x = pdf.resolve(((List<?>) r).get(i));
            if (!(x instanceof PdfSplit.Num)) return null;
            v[i] = ((PdfSplit.Num) x).v();
            if (Double.isNaN(v[i]) || Double.isInfinite(v[i]) || Math.abs(v[i]) > 1e7) return null;
        }
        return v;
    }
    /** Een rechthoek, genormaliseerd (x0 < x1, y0 < y1), of null. */
    private static double[] rechthoek(PdfSplit pdf, Object o) throws IOException {
        double[] v = getallen(pdf, o, 4);
        if (v == null) return null;
        double[] r = {Math.min(v[0], v[2]), Math.min(v[1], v[3]), Math.max(v[0], v[2]), Math.max(v[1], v[3])};
        return r[2] - r[0] > 0 && r[3] - r[1] > 0 ? r : null;
    }
    private static PdfSplit.Stream stroom(PdfSplit.Dict d, String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        d.m.put("Length", new PdfSplit.Num(String.valueOf(b.length)));
        return new PdfSplit.Stream(d, b, 0, b.length);
    }
    private static String f(double v) { return String.format(Locale.ROOT, "%.3f", v); }
}
