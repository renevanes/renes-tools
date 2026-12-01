package nl.rene.tools;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Oude Office-bestanden (97–2003) in de Documentlezer, alleen de tekst: Word (.doc, via de stukjestabel), Excel (.xls,
 * BIFF8: teksten, getallen en formule-uitkomsten per blad) en PowerPoint (.ppt, de tekst per dia). Een bestand met een
 * wachtwoord geeft een nette melding. Zuiver Java (DocLezerTest).
 */
final class DocOud {
    private DocOud() { }

    // ---------- Word 97–2003 ----------

    static void doc(DocCfb f, DocModel m) throws DocXml.Fout {
        byte[] w = f.stroom("WordDocument");
        if (w == null || w.length < 0x1AA) throw new DocXml.Fout(Taal.T("Dit Word-bestand is beschadigd"));
        if (DocCfb.u16(w, 0) != 0xA5EC) throw new DocXml.Fout(Taal.T("Dit Word-bestand is te oud of beschadigd"));
        int vlag = DocCfb.u16(w, 0x0A);
        if ((vlag & 0x0100) != 0) throw new DocXml.Fout(Taal.T("Dit document is beveiligd met een wachtwoord"));
        byte[] tbl = f.stroom((vlag & 0x0200) != 0 ? "1Table" : "0Table");
        if (tbl == null) throw new DocXml.Fout(Taal.T("Dit Word-bestand is beschadigd"));
        long ccpText = DocCfb.u32(w, 0x4C);
        int fcClx = DocCfb.i32(w, 0x1A2), lcbClx = DocCfb.i32(w, 0x1A6);
        StringBuilder tekst = new StringBuilder();
        if (fcClx >= 0 && lcbClx > 0 && fcClx + lcbClx <= tbl.length) {
            int p = fcClx, eind = fcClx + lcbClx;
            while (p < eind && tbl[p] == 0x01) { int cb = DocCfb.u16(tbl, p + 1); p += 3 + cb; } // Prc overslaan
            if (p < eind && tbl[p] == 0x02) {
                int lcb = DocCfb.i32(tbl, p + 1); p += 5;
                int n = (lcb - 4) / 12;
                if (n > 0 && n < 1_000_000 && p + lcb <= tbl.length) {
                    for (int k = 0; k < n && tekst.length() < ccpText && tekst.length() < DocModel.MAX_TEKENS; k++) {
                        long cp0 = DocCfb.u32(tbl, p + k * 4), cp1 = DocCfb.u32(tbl, p + (k + 1) * 4);
                        int pcd = p + (n + 1) * 4 + k * 8;
                        long fc = DocCfb.u32(tbl, pcd + 2);
                        long aantal = Math.max(0, Math.min(cp1 - cp0, ccpText - tekst.length()));
                        boolean kort = (fc & 0x40000000L) != 0;
                        if (kort) {
                            int van = (int) ((fc & ~0x40000000L) / 2);
                            for (int c = 0; c < aantal && van + c < w.length; c++) tekst.append(cp1252(w[van + c] & 0xff));
                        } else {
                            int van = (int) fc;
                            for (int c = 0; c < aantal && van + c * 2 + 1 < w.length; c++) tekst.append((char) DocCfb.u16(w, van + c * 2));
                        }
                    }
                }
            }
        }
        if (tekst.length() == 0) { // geen stukjestabel: de tekst staat dan aaneen na de kop (Word 97 snel bewaard)
            int fcMin = DocCfb.i32(w, 0x18), fcMac = DocCfb.i32(w, 0x1C);
            for (int k = fcMin; k >= 0 && k < fcMac && k < w.length && tekst.length() < ccpText; k++) tekst.append(cp1252(w[k] & 0xff));
        }
        wordTekst(tekst, m);
    }

    private static final Charset CP1252 = Charset.forName("windows-1252");
    static char cp1252(int b) { return b < 0x80 ? (char) b : new String(new byte[]{(byte) b}, CP1252).charAt(0); }

    /** Word-tekens: 0x0D alinea, 0x07 cel/rij, 0x0B regel, 0x0C pagina, 0x13–0x15 velden (de code weg, de uitkomst blijft). */
    static void wordTekst(CharSequence t, DocModel m) {
        StringBuilder al = new StringBuilder();
        List<List<List<DocModel.Run>>> tabel = new ArrayList<>();
        List<List<DocModel.Run>> rij = new ArrayList<>();
        int veld = 0; boolean[] code = new boolean[64];
        for (int k = 0; k < t.length() && !m.vol(); k++) {
            char c = t.charAt(k);
            switch (c) {
                case 0x13: if (veld < 63) { veld++; code[veld] = true; } continue;
                case 0x14: code[veld] = false; continue;
                case 0x15: if (veld > 0) veld--; continue;
                default: break;
            }
            if (veld > 0 && code[veld]) continue;
            switch (c) {
                case 0x0D: case 0x0C:
                    if (!rij.isEmpty()) { al.append('\n'); break; } // een alinea binnen een cel
                    if (!tabel.isEmpty()) { m.tabel(tabel, false); tabel = new ArrayList<>(); } // na de tabel
                    m.alinea(al.toString()); al.setLength(0); break;
                case 0x07:
                    if (al.length() == 0 && !rij.isEmpty()) { tabel.add(rij); rij = new ArrayList<>(); } // twee keer 0x07 = einde van de rij
                    else { rij.add(DocModel.tekst(al.toString())); al.setLength(0); }
                    break;
                case 0x0B: al.append('\n'); break;
                case 0x09: al.append('\t'); break;
                case 0x1E: al.append('-'); break;
                case 0x1F: case 0x01: case 0x08: case 0x02: case 0x05: break;
                default: if (c >= 0x20) al.append(c);
            }
        }
        if (!rij.isEmpty()) tabel.add(rij);
        if (!tabel.isEmpty()) m.tabel(tabel, false);
        m.alinea(al.toString());
    }

    // ---------- Excel 97–2003 (BIFF8) ----------

    static void xls(DocCfb f, DocModel m) throws DocXml.Fout {
        byte[] wb = f.stroom("Workbook");
        if (wb == null) wb = f.stroom("Book");
        if (wb == null) throw new DocXml.Fout(Taal.T("Dit Excel-bestand is beschadigd"));
        List<String> namen = new ArrayList<>();
        List<String> sst = new ArrayList<>();
        List<TreeMap<Integer, TreeMap<Integer, String>>> bladen = new ArrayList<>();
        TreeMap<Integer, TreeMap<Integer, String>> blad = null;
        int bofs = 0, formuleRij = -1, formuleKol = -1;
        boolean te = false;
        int p = 0;
        while (p + 4 <= wb.length) {
            int type = DocCfb.u16(wb, p), len = DocCfb.u16(wb, p + 2), d = p + 4;
            if (d + len > wb.length) break;
            switch (type) {
                case 0x002F: throw new DocXml.Fout(Taal.T("Dit document is beveiligd met een wachtwoord"));
                case 0x0809: bofs++; if (bofs > 1) { blad = new TreeMap<>(); bladen.add(blad); } break;
                case 0x000A: blad = null; break;
                case 0x0085: { // BOUNDSHEET: naam
                    int n = wb[d + 6] & 0xff, opt = wb[d + 7] & 0xff;
                    namen.add(tekst(wb, d + 8, n, (opt & 1) != 0));
                    break;
                }
                case 0x00FC: { // SST, met de CONTINUE-records erachter
                    List<int[]> stukken = new ArrayList<>();
                    stukken.add(new int[]{d + 8, d + len});
                    int q = d + len;
                    while (q + 4 <= wb.length && DocCfb.u16(wb, q) == 0x003C) { int l2 = DocCfb.u16(wb, q + 2); stukken.add(new int[]{q + 4, Math.min(wb.length, q + 4 + l2)}); q += 4 + l2; }
                    long uniek = DocCfb.u32(wb, d + 4);
                    sstLezen(wb, stukken, uniek, sst);
                    break;
                }
                case 0x00FD: if (blad != null && len >= 10) cel(blad, DocCfb.u16(wb, d), DocCfb.u16(wb, d + 2), idx(sst, DocCfb.u32(wb, d + 6))); break;
                case 0x0203: if (blad != null && len >= 14) cel(blad, DocCfb.u16(wb, d), DocCfb.u16(wb, d + 2), DocOoxml.getal(Double.toString(Double.longBitsToDouble(i64(wb, d + 6))))); break;
                case 0x027E: if (blad != null && len >= 10) cel(blad, DocCfb.u16(wb, d), DocCfb.u16(wb, d + 2), rk(DocCfb.i32(wb, d + 6))); break;
                case 0x00BD: if (blad != null && len >= 6) { // MULRK
                    int rij = DocCfb.u16(wb, d), kol = DocCfb.u16(wb, d + 2);
                    for (int o = d + 4; o + 6 <= d + len - 2; o += 6) cel(blad, rij, kol++, rk(DocCfb.i32(wb, o + 2)));
                    break;
                }
                case 0x0204: if (blad != null && len >= 9) { int n = DocCfb.u16(wb, d + 6); cel(blad, DocCfb.u16(wb, d), DocCfb.u16(wb, d + 2), tekst(wb, d + 9, n, (wb[d + 8] & 1) != 0)); } break;
                case 0x0205: if (blad != null && len >= 8) { int v = wb[d + 6] & 0xff; boolean fout = (wb[d + 7] & 0xff) != 0; cel(blad, DocCfb.u16(wb, d), DocCfb.u16(wb, d + 2), fout ? "#FOUT" : v != 0 ? "WAAR" : "ONWAAR"); } break;
                case 0x0006: if (blad != null && len >= 20) { // FORMULA: de laatst berekende uitkomst
                    int rij = DocCfb.u16(wb, d), kol = DocCfb.u16(wb, d + 2);
                    if (DocCfb.u16(wb, d + 12) == 0xFFFF) {
                        int soort = wb[d + 6] & 0xff;
                        if (soort == 0) { formuleRij = rij; formuleKol = kol; }
                        else if (soort == 1) cel(blad, rij, kol, (wb[d + 8] & 0xff) != 0 ? "WAAR" : "ONWAAR");
                    } else cel(blad, rij, kol, DocOoxml.getal(Double.toString(Double.longBitsToDouble(i64(wb, d + 6)))));
                    break;
                }
                case 0x0207: if (blad != null && formuleRij >= 0 && len >= 3) { int n = DocCfb.u16(wb, d); cel(blad, formuleRij, formuleKol, tekst(wb, d + 3, n, (wb[d + 2] & 1) != 0)); formuleRij = -1; } break;
                default: break;
            }
            p = d + len;
        }
        for (int k = 0; k < bladen.size() && !m.vol(); k++) {
            TreeMap<Integer, TreeMap<Integer, String>> b = bladen.get(k);
            if (b.isEmpty()) continue;
            if (bladen.size() > 1) m.sectie(k < namen.size() ? namen.get(k) : Taal.T("Blad") + " " + (k + 1));
            te |= tabelUit(b, m);
        }
        if (te) m.afgekapt = true;
    }

    static long i64(byte[] b, int o) { return DocCfb.u32(b, o) | DocCfb.u32(b, o + 4) << 32; }

    static String idx(List<String> l, long i) { return i >= 0 && i < l.size() ? l.get((int) i) : ""; }

    static String rk(int v) {
        boolean keer100 = (v & 1) != 0, geheel = (v & 2) != 0;
        double d = geheel ? (double) (v >> 2) : Double.longBitsToDouble(((long) (v & 0xFFFFFFFC)) << 32);
        if (keer100) d /= 100;
        return DocOoxml.getal(Double.toString(d));
    }

    private static void cel(TreeMap<Integer, TreeMap<Integer, String>> b, int rij, int kol, String v) {
        if (v == null || v.isEmpty() || rij >= DocOoxml.MAX_RIJEN || kol >= DocOoxml.MAX_KOLOMMEN) return;
        b.computeIfAbsent(rij, x -> new TreeMap<>()).put(kol, v);
    }

    private static boolean tabelUit(TreeMap<Integer, TreeMap<Integer, String>> b, DocModel m) {
        int eersteKol = Integer.MAX_VALUE, laatsteKol = 0;
        for (TreeMap<Integer, String> r : b.values()) { eersteKol = Math.min(eersteKol, r.firstKey()); laatsteKol = Math.max(laatsteKol, r.lastKey()); }
        List<List<List<DocModel.Run>>> t = new ArrayList<>();
        for (int r = b.firstKey(); r <= b.lastKey(); r++) {
            TreeMap<Integer, String> rij = b.get(r);
            List<List<DocModel.Run>> c = new ArrayList<>();
            for (int k = eersteKol; k <= laatsteKol; k++) c.add(DocModel.tekst(rij == null ? null : rij.get(k)));
            t.add(c);
        }
        m.tabel(t, false);
        return false;
    }

    /** Een tekst van n tekens: 16-bits (breed) of 8-bits (gecomprimeerd, Latin-1). */
    static String tekst(byte[] b, int o, int n, boolean breed) {
        StringBuilder s = new StringBuilder(n);
        for (int k = 0; k < n; k++) {
            if (breed) { if (o + k * 2 + 1 >= b.length) break; s.append((char) DocCfb.u16(b, o + k * 2)); }
            else { if (o + k >= b.length) break; s.append((char) (b[o + k] & 0xff)); }
        }
        return s.toString();
    }

    /**
     * De gedeelde teksten (SST). Een tekst kan doorlopen in het volgende CONTINUE-record; daar staat dan eerst opnieuw
     * een byte die zegt of de rest 8- of 16-bits is.
     */
    static void sstLezen(byte[] b, List<int[]> stukken, long uniek, List<String> uit) {
        int st = 0, p = stukken.get(0)[0];
        while (uit.size() < uniek && uit.size() < 2_000_000 && st < stukken.size()) {
            if (p >= stukken.get(st)[1]) { st++; if (st >= stukken.size()) break; p = stukken.get(st)[0]; continue; }
            if (p + 3 > stukken.get(st)[1]) break;
            int n = DocCfb.u16(b, p), opt = b[p + 2] & 0xff; p += 3;
            boolean breed = (opt & 1) != 0, ext = (opt & 4) != 0, rich = (opt & 8) != 0;
            int runs = 0; long extLen = 0;
            if (rich) { runs = DocCfb.u16(b, p); p += 2; }
            if (ext) { extLen = DocCfb.u32(b, p); p += 4; }
            StringBuilder s = new StringBuilder(Math.min(n, 32_768));
            int over = n;
            while (over > 0) {
                int eind = stukken.get(st)[1];
                if (p >= eind) {
                    st++; if (st >= stukken.size()) break;
                    p = stukken.get(st)[0];
                    breed = (b[p] & 1) != 0; p++; // opnieuw de soort voor de rest van de tekst
                    eind = stukken.get(st)[1];
                }
                int pas = breed ? Math.min(over, (eind - p) / 2) : Math.min(over, eind - p);
                if (pas <= 0) { p = eind; continue; }
                s.append(tekst(b, p, pas, breed));
                p += breed ? pas * 2 : pas;
                over -= pas;
            }
            uit.add(s.toString());
            long overslaan = runs * 4L + extLen; // opmaak en uitbreidingen (kunnen ook doorlopen)
            while (overslaan > 0 && st < stukken.size()) {
                int eind = stukken.get(st)[1];
                long pas = Math.min(overslaan, eind - p);
                p += pas; overslaan -= pas;
                if (overslaan > 0) { st++; if (st >= stukken.size()) break; p = stukken.get(st)[0]; }
            }
        }
    }

    // ---------- PowerPoint 97–2003 ----------

    static void ppt(DocCfb f, DocModel m) throws DocXml.Fout {
        byte[] p = f.stroom("PowerPoint Document");
        if (p == null) throw new DocXml.Fout(Taal.T("Dit PowerPoint-bestand is beschadigd"));
        if (f.heeft("EncryptedSummary")) throw new DocXml.Fout(Taal.T("Dit document is beveiligd met een wachtwoord"));
        Dias d = new Dias(m);
        records(p, 0, p.length, 0, d);
        d.klaar();
        if (d.dia == 0 && d.gevonden.isEmpty()) throw new DocXml.Fout(Taal.T("In dit bestand staat geen tekst"));
    }

    /** Verzamelt de tekst uit de dialijst (SlideListWithText, de dia's zelf), titel apart. */
    static final class Dias {
        final DocModel m; int dia, soort = -1; boolean inLijst;
        final List<String> gevonden = new ArrayList<>();
        Dias(DocModel m) { this.m = m; }
        void nieuweDia() { dia++; m.sectie(Taal.T("Dia") + " " + dia); }
        void tekst(String t) {
            t = t.replace('\r', '\n').replace('\u000b', '\n').trim();
            if (t.isEmpty() || t.equals("*")) return;
            gevonden.add(t);
            if (soort == 0 || soort == 6) m.kop(2, t); else m.alinea(t);
        }
        void klaar() { }
    }

    private static void records(byte[] b, int van, int tot, int diepte, Dias d) {
        int p = van;
        while (p + 8 <= tot && !d.m.vol()) {
            int verInst = DocCfb.u16(b, p), type = DocCfb.u16(b, p + 2);
            long len = DocCfb.u32(b, p + 4);
            int inhoud = p + 8;
            long eind = inhoud + len;
            if (eind > tot) eind = tot;
            boolean container = (verInst & 0x0F) == 0x0F;
            int instantie = verInst >>> 4;
            if (type == 0x0FF0) { // SlideListWithText: 0 = dia's, 1 = modellen, 2 = notities
                boolean was = d.inLijst; d.inLijst = instantie == 0;
                if (d.inLijst) records(b, inhoud, (int) eind, diepte + 1, d);
                d.inLijst = was;
            } else if (container && diepte < 16 && type != 0x03F8) { // niet in het diamodel
                records(b, inhoud, (int) eind, diepte + 1, d);
            } else if (d.inLijst) {
                switch (type) {
                    case 0x03F3: d.nieuweDia(); break; // SlidePersistAtom: een nieuwe dia
                    case 0x0F9F: d.soort = DocCfb.i32(b, inhoud); break; // TextHeaderAtom: titel, tekst, notities …
                    case 0x0FA0: d.tekst(tekst(b, inhoud, (int) ((eind - inhoud) / 2), true)); break;
                    case 0x0FA8: d.tekst(oudTekst(b, inhoud, (int) (eind - inhoud))); break;
                    default: break;
                }
            }
            if (len <= 0 && !container) { p = inhoud; continue; }
            p = (int) eind;
        }
    }

    private static String oudTekst(byte[] b, int o, int n) { StringBuilder s = new StringBuilder(n); for (int k = 0; k < n && o + k < b.length; k++) s.append(cp1252(b[o + k] & 0xff)); return s.toString(); }
}
