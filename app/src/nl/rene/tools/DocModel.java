package nl.rene.tools;

import java.util.ArrayList;
import java.util.List;

/**
 * Wat de Documentlezer toont: een rij eenvoudige blokken (koppen, alinea's met vet/cursief/onderstreept en links, lijsten,
 * tabellen, plaatjes, vaste tekst, bestanden in een archief of bijlagen). Elke lezer (DocOoxml, DocOdf, DocRtf, DocTekst,
 * DocMail, DocOud) vult dit model; de interface bouwt het met textContent op (nooit als HTML). Zuiver Java (DocLezerTest).
 * Begrensd: hooguit MAX_TEKENS tekst, MAX_BLOKKEN blokken, MAX_CELLEN tabelcellen en MAX_BEELDEN plaatjes; wat erover
 * gaat valt weg en `afgekapt` zegt dat.
 */
final class DocModel {
    static final int MAX_TEKENS = 3_000_000, MAX_BLOKKEN = 60_000, MAX_CELLEN = 200_000, MAX_BEELDEN = 60;
    static final long MAX_BEELD_BYTES = 12L * 1024 * 1024, MAX_BEELDEN_SAMEN = 40L * 1024 * 1024;

    /** Een stukje tekst met opmaak; a = link (alleen https/http/mailto, anders leeg); o = meer opmaak (Word) of null. */
    static final class Run {
        final String x; final boolean b, i, u, s; final String a; final Letter o;
        Run(String x, boolean b, boolean i, boolean u, boolean s, String a) { this(x, b, i, u, s, a, null); }
        Run(String x, boolean b, boolean i, boolean u, boolean s, String a, Letter o) {
            this.x = x; this.b = b; this.i = i; this.u = u; this.s = s; this.a = a == null ? "" : a; this.o = o == null || o.leeg() ? null : o;
        }
        Run met(String nieuw) { return new Run(nieuw, b, i, u, s, a, o); }
        boolean zelfdeOpmaak(Run r) { return b == r.b && i == r.i && u == r.u && s == r.s && a.equals(r.a) && Letter.gelijk(o, r.o); }
    }

    /**
     * Meer opmaak van een stukje tekst (alleen wat afwijkt van de gewone tekst van het document): grootte in punten,
     * kleur en markering als 6 hexcijfers, hoog/laag gezet (1/2) en soort letter (serif/mono). Altijd gecontroleerd.
     */
    static final class Letter {
        final float pt; final String kleur, mark, font; final int va;
        Letter(float pt, String kleur, String mark, int va, String font) {
            this.pt = pt >= 4 && pt <= 96 ? Math.round(pt * 2) / 2f : 0;
            this.kleur = hex(kleur); this.mark = hex(mark); this.va = va == 1 || va == 2 ? va : 0;
            this.font = "serif".equals(font) || "mono".equals(font) ? font : "";
        }
        boolean leeg() { return pt == 0 && kleur.isEmpty() && mark.isEmpty() && va == 0 && font.isEmpty(); }
        static boolean gelijk(Letter a, Letter b) {
            if (a == null || b == null) return a == b;
            return a.pt == b.pt && a.kleur.equals(b.kleur) && a.mark.equals(b.mark) && a.va == b.va && a.font.equals(b.font);
        }
    }

    /** Een kleur als 6 hoofdletter-hexcijfers, of "" als het geen kleur is. */
    static String hex(String k) {
        if (k == null) return "";
        String s = k.trim().toUpperCase(java.util.Locale.ROOT);
        if (s.startsWith("#")) s = s.substring(1);
        return s.matches("[0-9A-F]{6}") ? s : "";
    }

    /** Opmaak van een alinea (Word): uitlijning (c/r/b), inspringen links en eerste regel, ruimte ervoor en erna (punten), achtergrond. */
    static final class Vorm {
        final String j, bg; final float il, fi, voor, na;
        Vorm(String j, float il, float fi, float voor, float na, String bg) {
            this.j = "c".equals(j) || "r".equals(j) || "b".equals(j) ? j : "";
            this.il = klem(il, 0, 300); this.fi = Math.max(-this.il, klem(fi, -150, 150)); // nooit links buiten de pagina
            this.voor = klem(voor, 0, 100); this.na = klem(na, 0, 100); this.bg = hex(bg);
        }
        /** Dezelfde vorm met andere ruimte ervoor en erna. */
        Vorm met(float voor, float na) { return new Vorm(j, il, fi, voor, na, bg); }
        private static float klem(float v, float min, float max) { return Float.isNaN(v) ? 0 : Math.round(Math.max(min, Math.min(max, v)) * 2) / 2f; }
    }

    static final class Blok {
        String soort; // kop, p, li, tabel, beeld, pre, hr, sectie, meta, bestand, media
        int n; boolean o;
        List<Run> runs;
        List<List<List<Run>>> rijen;
        boolean kopRij;
        byte[] beeld; String mime, alt, x, k, v, naam; long grootte; int index;
        Vorm vorm; float breed; List<List<String>> celBg;
    }

    final List<Blok> blokken = new ArrayList<>();
    String titel = "", soort = "";
    boolean afgekapt;
    /** Word: als een pagina tonen (wit, met de opmaak); basis = grootte van de gewone tekst, breedte = tekstbreedte van de pagina (punten). */
    boolean pagina; float basis = 11, breedte = 451; String letter = "";
    int tekens, cellen, beelden;
    long beeldBytes;

    /**
     * Een blad (rij → kolom → waarde) als tabel: van de eerste tot de laatste gevulde kolom, hooguit twee lege rijen achter
     * elkaar, en niet meer cellen dan er nog over zijn (anders afgekapt). true = afgekapt.
     */
    boolean blad(java.util.TreeMap<Integer, java.util.TreeMap<Integer, String>> rijen) {
        if (rijen.isEmpty()) return false;
        int eersteKol = Integer.MAX_VALUE, laatsteKol = 0;
        for (java.util.TreeMap<Integer, String> r : rijen.values()) { eersteKol = Math.min(eersteKol, r.firstKey()); laatsteKol = Math.max(laatsteKol, r.lastKey()); }
        int breed = laatsteKol - eersteKol + 1, ruimte = (MAX_CELLEN - cellen) / Math.max(1, breed);
        boolean te = false;
        List<List<List<Run>>> t = new ArrayList<>();
        int vorige = rijen.firstKey() - 1;
        for (java.util.Map.Entry<Integer, java.util.TreeMap<Integer, String>> e : rijen.entrySet()) {
            int leeg = Math.min(2, e.getKey() - vorige - 1);
            if (t.size() + leeg + 1 > ruimte) { te = true; break; }
            for (int k = 0; k < leeg; k++) { List<List<Run>> c = new ArrayList<>(); for (int j = 0; j < breed; j++) c.add(new ArrayList<>()); t.add(c); }
            List<List<Run>> c = new ArrayList<>();
            for (int k = eersteKol; k <= laatsteKol; k++) c.add(tekst(e.getValue().get(k)));
            t.add(c);
            vorige = e.getKey();
        }
        if (te) afgekapt = true;
        tabel(t, false);
        return te;
    }

    boolean vol() { return tekens >= MAX_TEKENS || blokken.size() >= MAX_BLOKKEN; }

    private boolean ruimte(int extra) {
        if (blokken.size() >= MAX_BLOKKEN || tekens + extra > MAX_TEKENS) { afgekapt = true; return false; }
        tekens += extra;
        return true;
    }

    private static int lengte(List<Run> runs) { int n = 0; if (runs != null) for (Run r : runs) n += r.x.length(); return n; }

    /** Alleen een veilige link: http(s) of mailto; javascript: en dergelijke nooit. */
    static String link(String a) {
        if (a == null) return "";
        String s = a.trim();
        String l = s.toLowerCase(java.util.Locale.ROOT);
        if ((l.startsWith("https://") || l.startsWith("http://") || l.startsWith("mailto:")) && s.length() < 2000 && s.indexOf(' ') < 0) return s;
        return "";
    }

    /** Runs opschonen: lege weg, naast elkaar met dezelfde opmaak samen, witruimte aan begin en eind weg. */
    static List<Run> netjes(List<Run> in) {
        List<Run> uit = new ArrayList<>();
        if (in == null) return uit;
        for (Run r : in) {
            if (r == null || r.x.isEmpty()) continue;
            Run v = uit.isEmpty() ? null : uit.get(uit.size() - 1);
            if (v != null && v.zelfdeOpmaak(r)) uit.set(uit.size() - 1, v.met(v.x + r.x));
            else uit.add(r);
        }
        if (!uit.isEmpty()) {
            Run f = uit.get(0); String x = lstrip(f.x);
            if (x.isEmpty()) uit.remove(0); else uit.set(0, f.met(x));
        }
        if (!uit.isEmpty()) {
            Run f = uit.get(uit.size() - 1); String x = rstrip(f.x);
            if (x.isEmpty()) uit.remove(uit.size() - 1); else uit.set(uit.size() - 1, f.met(x));
        }
        return uit;
    }
    private static String lstrip(String s) { int i = 0; while (i < s.length() && Character.isWhitespace(s.charAt(i)) && s.charAt(i) != '\n') i++; return s.substring(i); }
    private static String rstrip(String s) { int i = s.length(); while (i > 0 && Character.isWhitespace(s.charAt(i - 1))) i--; return s.substring(0, i); }

    static List<Run> tekst(String x) { List<Run> l = new ArrayList<>(); if (x != null && !x.isEmpty()) l.add(new Run(x, false, false, false, false, "")); return l; }

    void kop(int n, List<Run> runs) { kop(n, runs, null); }
    void kop(int n, List<Run> runs, Vorm vorm) {
        List<Run> r = netjes(runs);
        if (r.isEmpty() || !ruimte(lengte(r))) return;
        Blok b = new Blok(); b.soort = "kop"; b.n = Math.max(1, Math.min(6, n)); b.runs = r; b.vorm = vorm; blokken.add(b);
    }
    void kop(int n, String x) { kop(n, tekst(x)); }

    void alinea(List<Run> runs) { alinea(runs, null); }
    void alinea(List<Run> runs, Vorm vorm) {
        List<Run> r = netjes(runs);
        if (r.isEmpty() || !ruimte(lengte(r))) return;
        Blok b = new Blok(); b.soort = "p"; b.runs = r; b.vorm = vorm; blokken.add(b);
    }

    /** Een lege regel (Word: een lege alinea geeft ruimte); nooit meer dan twee achter elkaar en niet bovenaan. */
    void witregel(Vorm vorm) {
        int n = 0;
        for (int k = blokken.size() - 1; k >= 0 && "wit".equals(blokken.get(k).soort); k--) n++;
        if (blokken.size() == n || n >= 2 || !ruimte(0)) return;
        Blok b = new Blok(); b.soort = "wit"; b.vorm = vorm; blokken.add(b);
    }
    void alinea(String x) { alinea(tekst(x)); }

    void punt(int diepte, boolean genummerd, List<Run> runs) { punt(diepte, genummerd, runs, null); }
    void punt(int diepte, boolean genummerd, List<Run> runs, Vorm vorm) {
        List<Run> r = netjes(runs);
        if (r.isEmpty() || !ruimte(lengte(r))) return;
        Blok b = new Blok(); b.soort = "li"; b.n = Math.max(0, Math.min(8, diepte)); b.o = genummerd; b.runs = r; b.vorm = vorm; blokken.add(b);
    }

    /** Vaste tekst (monospace, regels blijven staan). */
    void vast(String x) {
        if (x == null || x.isEmpty()) return;
        int ruim = MAX_TEKENS - tekens;
        if (ruim <= 0) { afgekapt = true; return; }
        if (x.length() > ruim) { x = x.substring(0, ruim); afgekapt = true; }
        if (!ruimte(x.length())) return;
        Blok b = new Blok(); b.soort = "pre"; b.x = x; blokken.add(b);
    }

    void lijn() { if (!blokken.isEmpty() && ruimte(0)) { Blok b = new Blok(); b.soort = "hr"; blokken.add(b); } }

    void sectie(String titel) {
        if (titel == null || !ruimte(titel.length())) return;
        Blok b = new Blok(); b.soort = "sectie"; b.x = titel; blokken.add(b);
    }

    void meta(String k, String v) {
        if (v == null || v.trim().isEmpty() || !ruimte(k.length() + v.length())) return;
        Blok b = new Blok(); b.soort = "meta"; b.k = k; b.v = v.trim(); blokken.add(b);
    }

    /** Een bestand in een archief of een bijlage; index = waar de lezer het later terugvindt. */
    void bestand(String naam, long grootte, int index) {
        if (!ruimte(naam.length())) return;
        Blok b = new Blok(); b.soort = "bestand"; b.naam = naam; b.grootte = grootte; b.index = index; blokken.add(b);
    }

    void media(String mime) { if (!ruimte(0)) return; Blok b = new Blok(); b.soort = "media"; b.mime = mime == null ? "" : mime; blokken.add(b); }

    /** Een tabel; lege rijen en lege kolommen aan het eind vallen weg. */
    void tabel(List<List<List<Run>>> rijen, boolean kopRij) { tabel(rijen, kopRij, null); }
    /** Een tabel; bg = per rij en cel een achtergrondkleur (hex of ""), of null. */
    void tabel(List<List<List<Run>>> rijen, boolean kopRij, List<List<String>> bg) {
        List<List<List<Run>>> r = new ArrayList<>();
        List<List<String>> kl = new ArrayList<>();
        boolean kleur = false;
        int breed = 0;
        for (int ri = 0; ri < rijen.size(); ri++) {
            List<List<Run>> rij = rijen.get(ri);
            List<String> rijBg = bg != null && ri < bg.size() ? bg.get(ri) : null;
            List<List<Run>> cellen2 = new ArrayList<>();
            List<String> k2 = new ArrayList<>();
            int laatste = -1;
            for (int i = 0; i < rij.size(); i++) {
                List<Run> c = netjes(rij.get(i)); cellen2.add(c);
                String h = hex(rijBg != null && i < rijBg.size() ? rijBg.get(i) : ""); k2.add(h);
                if (!c.isEmpty() || !h.isEmpty()) laatste = i;
                if (!h.isEmpty()) kleur = true;
            }
            while (cellen2.size() > laatste + 1) { cellen2.remove(cellen2.size() - 1); k2.remove(k2.size() - 1); }
            r.add(cellen2); kl.add(k2);
            breed = Math.max(breed, cellen2.size());
        }
        while (!r.isEmpty() && r.get(r.size() - 1).isEmpty()) { r.remove(r.size() - 1); kl.remove(kl.size() - 1); }
        if (r.isEmpty() || breed == 0) return;
        int n = 0, cel = 0;
        for (List<List<Run>> rij : r) { cel += rij.size(); for (List<Run> c : rij) n += lengte(c); }
        if (cellen + cel > MAX_CELLEN) { afgekapt = true; return; }
        if (!ruimte(n)) return;
        cellen += cel;
        Blok b = new Blok(); b.soort = "tabel"; b.rijen = r; b.kopRij = kopRij; b.celBg = kleur ? kl : null; blokken.add(b);
    }

    void beeld(byte[] data, String mime, String alt) { beeld(data, mime, alt, 0, null); }
    /** Een plaatje; breed = breedte op de pagina in punten (0 = onbekend), vorm = uitlijning van de alinea. */
    void beeld(byte[] data, String mime, String alt, float breed, Vorm vorm) {
        if (data == null || data.length == 0) return;
        if (beelden >= MAX_BEELDEN || data.length > MAX_BEELD_BYTES || beeldBytes + data.length > MAX_BEELDEN_SAMEN) { afgekapt = true; return; }
        if (!ruimte(0)) return;
        beelden++; beeldBytes += data.length;
        Blok b = new Blok(); b.soort = "beeld"; b.beeld = data; b.mime = mime == null ? "" : mime; b.alt = alt == null ? "" : alt;
        b.breed = breed > 0 && breed < 5000 ? Math.round(breed) : 0; b.vorm = vorm; blokken.add(b);
    }

    /** Alle tekst achter elkaar (voorlezen, zoeken, omzetten naar PDF). */
    String platteTekst() {
        StringBuilder s = new StringBuilder();
        for (Blok b : blokken) {
            switch (b.soort) {
                case "kop": case "p": case "li": s.append(plat(b.runs)).append("\n\n"); break;
                case "pre": s.append(b.x).append("\n\n"); break;
                case "sectie": s.append(b.x).append("\n\n"); break;
                case "meta": s.append(b.k).append(": ").append(b.v).append('\n'); break;
                case "tabel":
                    for (List<List<Run>> rij : b.rijen) {
                        for (int i = 0; i < rij.size(); i++) { if (i > 0) s.append('\t'); s.append(plat(rij.get(i))); }
                        s.append('\n');
                    }
                    s.append('\n');
                    break;
                default: break;
            }
        }
        return s.toString().trim();
    }

    static String plat(List<Run> runs) { StringBuilder s = new StringBuilder(); if (runs != null) for (Run r : runs) s.append(r.x); return s.toString(); }

    // ---------- JSON (zelf geschreven: zuiver en snel) ----------

    interface Beelden { String dataUrl(byte[] data, String mime); }

    String json(Beelden beelden) {
        StringBuilder s = new StringBuilder(tekens + 4096);
        s.append("{\"titel\":"); str(s, titel); s.append(",\"soort\":"); str(s, soort);
        s.append(",\"afgekapt\":").append(afgekapt);
        if (pagina) s.append(",\"pagina\":true,\"basis\":").append(getal(basis)).append(",\"breedte\":").append(getal(breedte));
        if (pagina && ("serif".equals(letter) || "mono".equals(letter))) s.append(",\"letter\":\"").append(letter).append('"');
        s.append(",\"blokken\":[");
        boolean eerste = true;
        for (Blok b : blokken) {
            String url = null;
            if ("beeld".equals(b.soort)) { url = beelden == null ? null : beelden.dataUrl(b.beeld, b.mime); if (url == null) continue; }
            if (!eerste) s.append(','); eerste = false;
            s.append("{\"s\":"); str(s, b.soort);
            switch (b.soort) {
                case "kop": s.append(",\"n\":").append(b.n); runs(s, b.runs); break;
                case "p": runs(s, b.runs); break;
                case "li": s.append(",\"n\":").append(b.n).append(",\"o\":").append(b.o); runs(s, b.runs); break;
                case "pre": case "sectie": s.append(",\"x\":"); str(s, b.x); break;
                case "meta": s.append(",\"k\":"); str(s, b.k); s.append(",\"v\":"); str(s, b.v); break;
                case "bestand": s.append(",\"naam\":"); str(s, b.naam); s.append(",\"grootte\":").append(b.grootte).append(",\"i\":").append(b.index); break;
                case "media": s.append(",\"mime\":"); str(s, b.mime); break;
                case "beeld": s.append(",\"src\":"); str(s, url); s.append(",\"alt\":"); str(s, b.alt); if (b.breed > 0) s.append(",\"w\":").append(getal(b.breed)); break;
                case "tabel":
                    s.append(",\"kop\":").append(b.kopRij).append(",\"rijen\":[");
                    for (int r = 0; r < b.rijen.size(); r++) {
                        if (r > 0) s.append(',');
                        s.append('[');
                        List<List<Run>> rij = b.rijen.get(r);
                        for (int c = 0; c < rij.size(); c++) { if (c > 0) s.append(','); runLijst(s, rij.get(c)); }
                        s.append(']');
                    }
                    s.append(']');
                    if (b.celBg != null) {
                        s.append(",\"bg\":[");
                        for (int r = 0; r < b.celBg.size(); r++) {
                            if (r > 0) s.append(',');
                            s.append('[');
                            List<String> rij = b.celBg.get(r);
                            for (int c = 0; c < rij.size(); c++) { if (c > 0) s.append(','); str(s, rij.get(c)); }
                            s.append(']');
                        }
                        s.append(']');
                    }
                    break;
                default: break;
            }
            vorm(s, b.vorm);
            s.append('}');
        }
        s.append("]}");
        return s.toString();
    }

    private static void runs(StringBuilder s, List<Run> runs) { s.append(",\"t\":"); runLijst(s, runs); }

    private static void runLijst(StringBuilder s, List<Run> runs) {
        s.append('[');
        for (int i = 0; i < runs.size(); i++) {
            Run r = runs.get(i);
            if (i > 0) s.append(',');
            if (!r.b && !r.i && !r.u && !r.s && r.a.isEmpty() && r.o == null) { str(s, r.x); continue; } // gewone tekst: alleen de tekst
            s.append("{\"x\":"); str(s, r.x);
            if (r.b) s.append(",\"b\":1");
            if (r.i) s.append(",\"i\":1");
            if (r.u) s.append(",\"u\":1");
            if (r.s) s.append(",\"s\":1");
            if (!r.a.isEmpty()) { s.append(",\"a\":"); str(s, r.a); }
            if (r.o != null) {
                if (r.o.pt > 0) s.append(",\"z\":").append(getal(r.o.pt));
                if (!r.o.kleur.isEmpty()) { s.append(",\"c\":"); str(s, r.o.kleur); }
                if (!r.o.mark.isEmpty()) { s.append(",\"h\":"); str(s, r.o.mark); }
                if (r.o.va > 0) s.append(",\"v\":").append(r.o.va);
                if (!r.o.font.isEmpty()) { s.append(",\"f\":"); str(s, r.o.font); }
            }
            s.append('}');
        }
        s.append(']');
    }

    private static void vorm(StringBuilder s, Vorm v) {
        if (v == null) return;
        if (!v.j.isEmpty()) { s.append(",\"j\":"); str(s, v.j); }
        if (v.il != 0) s.append(",\"il\":").append(getal(v.il));
        if (v.fi != 0) s.append(",\"fi\":").append(getal(v.fi));
        if (v.voor != 0) s.append(",\"vb\":").append(getal(v.voor));
        if (v.na != 0) s.append(",\"na\":").append(getal(v.na));
        if (!v.bg.isEmpty()) { s.append(",\"bg\":"); str(s, v.bg); }
    }

    /** Een getal zonder overbodige nullen ("11", "10.5"). */
    static String getal(float f) {
        if (Float.isNaN(f) || Float.isInfinite(f)) return "0";
        float r = Math.round(f * 2) / 2f;
        return r == (int) r ? Integer.toString((int) r) : Float.toString(r);
    }

    static void str(StringBuilder s, String x) {
        s.append('"');
        if (x != null) for (int i = 0; i < x.length(); i++) {
            char c = x.charAt(i);
            switch (c) {
                case '"': s.append("\\\""); break;
                case '\\': s.append("\\\\"); break;
                case '\n': s.append("\\n"); break;
                case '\r': break;
                case '\t': s.append("\\t"); break;
                case '<': s.append("\\u003c"); break; // nooit "</script>" of HTML in een tekenreeks
                case '>': s.append("\\u003e"); break;
                case '&': s.append("\\u0026"); break;
                case ' ': s.append("\\u2028"); break;
                case ' ': s.append("\\u2029"); break;
                default:
                    if (c < 0x20) { s.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c)); }
                    else if (Character.isSurrogate(c) && !(Character.isHighSurrogate(c) && i + 1 < x.length() && Character.isLowSurrogate(x.charAt(i + 1)))
                            && !(Character.isLowSurrogate(c) && i > 0 && Character.isHighSurrogate(x.charAt(i - 1)))) s.append('�'); // losse helft
                    else s.append(c);
            }
        }
        s.append('"');
    }
}
