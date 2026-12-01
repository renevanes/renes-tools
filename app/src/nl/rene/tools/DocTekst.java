package nl.rene.tools;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tekstbestanden in de Documentlezer: platte tekst (.txt, .log), Markdown, CSV/TSV (als tabel), JSON (netjes ingesprongen),
 * XML (vaste tekst) en HTML (koppen, alinea's, lijsten, tabellen, links; scripts, stijlen en plaatjes van internet nooit).
 * De tekenset volgt de BOM, anders UTF-8 als dat klopt, anders Windows-1252. Alle patronen lopen lineair. Zuiver Java.
 */
final class DocTekst {
    private DocTekst() { }

    static String decodeer(byte[] b, String voorkeur) {
        if (b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        if (b.length >= 2 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        if (b.length >= 2 && (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        if (voorkeur != null && !voorkeur.isEmpty()) {
            try { Charset cs = Charset.forName(voorkeur.trim()); if (!cs.equals(StandardCharsets.UTF_8)) return new String(b, cs); } catch (Exception ignored) { }
        }
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString(); }
        catch (CharacterCodingException e) { return new String(b, Charset.forName("windows-1252")); }
    }

    /** Lijkt dit op tekst (geen nullen, weinig stuurtekens in het begin)? */
    static boolean isTekst(byte[] b) {
        int n = Math.min(b.length, 8192), raar = 0;
        if (n >= 2 && ((b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE || (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF)) return true;
        for (int i = 0; i < n; i++) {
            int c = b[i] & 0xff;
            if (c == 0) return false;
            if (c < 0x20 && c != '\n' && c != '\r' && c != '\t' && c != '\f' && c != 0x1b) raar++;
        }
        return raar * 50 < n + 1;
    }

    // ---------- platte tekst ----------

    static void platteTekst(String s, DocModel m) {
        s = s.replace("\r\n", "\n").replace('\r', '\n');
        if (s.length() > 400_000 || lijktOpLog(s)) { m.vast(s); return; } // lang of een logboek: zoals het is
        int start = 0;
        while (start <= s.length() && !m.vol()) {
            int eind = s.indexOf("\n\n", start);
            if (eind < 0) eind = s.length();
            String blok = s.substring(start, eind);
            if (!blok.trim().isEmpty()) m.alinea(blok);
            start = eind + 2;
        }
    }

    private static boolean lijktOpLog(String s) {
        int regels = 0, lang = 0;
        for (int i = 0, b = 0; i <= s.length() && regels < 200; i++) {
            if (i == s.length() || s.charAt(i) == '\n') { regels++; if (i - b > 160) lang++; b = i + 1; }
        }
        return regels > 0 && lang * 4 > regels;
    }

    // ---------- Markdown ----------

    static void markdown(String s, DocModel m) {
        String[] regels = s.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder alinea = new StringBuilder();
        for (int r = 0; r < regels.length && !m.vol(); r++) {
            String l = regels[r], t = l.trim();
            if (t.startsWith("```") || t.startsWith("~~~")) {
                mdAlinea(alinea, m);
                String hek = t.substring(0, 3);
                StringBuilder code = new StringBuilder();
                for (r++; r < regels.length && !regels[r].trim().startsWith(hek); r++) code.append(regels[r]).append('\n');
                m.vast(code.toString().replaceAll("\n$", ""));
                continue;
            }
            if (t.isEmpty()) { mdAlinea(alinea, m); continue; }
            int h = 0; while (h < t.length() && h < 7 && t.charAt(h) == '#') h++;
            if (h >= 1 && h <= 6 && h < t.length() && t.charAt(h) == ' ') { mdAlinea(alinea, m); m.kop(h, inline(t.substring(h + 1).replaceAll("\\s#+$", ""))); continue; }
            if (t.matches("([-*_])\\s*(\\1\\s*){2,}")) { mdAlinea(alinea, m); m.lijn(); continue; }
            if (t.startsWith("|") && r + 1 < regels.length && regels[r + 1].trim().matches("\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?")) {
                mdAlinea(alinea, m);
                List<List<List<DocModel.Run>>> rijen = new ArrayList<>();
                rijen.add(mdRij(t)); r++;
                while (r + 1 < regels.length && regels[r + 1].trim().startsWith("|")) { r++; rijen.add(mdRij(regels[r].trim())); }
                m.tabel(rijen, true);
                continue;
            }
            int inspring = 0; while (inspring < l.length() && l.charAt(inspring) == ' ') inspring++;
            java.util.regex.Matcher lijst = LIJST.matcher(t);
            if (lijst.matches()) { mdAlinea(alinea, m); m.punt(inspring / 2, lijst.group(1).matches("\\d+[.)]"), inline(lijst.group(2))); continue; }
            if (t.startsWith(">")) { mdAlinea(alinea, m); List<DocModel.Run> q = new ArrayList<>(); for (DocModel.Run x : inline(t.replaceFirst("^>+\\s?", ""))) q.add(new DocModel.Run(x.x, x.b, true, x.u, x.s, x.a)); m.alinea(q); continue; }
            if (alinea.length() > 0) alinea.append(l.endsWith("  ") ? "\n" : " ");
            alinea.append(t);
        }
        mdAlinea(alinea, m);
    }
    private static final java.util.regex.Pattern LIJST = java.util.regex.Pattern.compile("([-*+]|\\d{1,9}[.)])\\s+(.*)");

    private static void mdAlinea(StringBuilder a, DocModel m) { if (a.length() > 0) { m.alinea(inline(a.toString())); a.setLength(0); } }

    private static List<List<DocModel.Run>> mdRij(String t) {
        String s = t.replaceAll("^\\|", "").replaceAll("\\|$", "");
        List<List<DocModel.Run>> c = new ArrayList<>();
        for (String cel : s.split("\\|", -1)) c.add(inline(cel.trim()));
        return c;
    }

    /** **vet**, *cursief*, _cursief_, ~~door~~, `code`, [tekst](https://…) en <https://…>; één doorloop. */
    static List<DocModel.Run> inline(String s) {
        List<DocModel.Run> uit = new ArrayList<>();
        StringBuilder t = new StringBuilder();
        boolean b = false, i = false, d = false;
        int n = s.length();
        Na na = new Na(s);
        for (int p = 0; p < n; p++) {
            char c = s.charAt(p);
            if (c == '\\' && p + 1 < n && "\\`*_{}[]()#+-.!~|<>".indexOf(s.charAt(p + 1)) >= 0) { t.append(s.charAt(++p)); continue; }
            if (c == '`') { int e = na.na('`', p + 1); if (e > p) { md(uit, t, b, i, d, ""); uit.add(new DocModel.Run(s.substring(p + 1, e), b, i, false, d, "")); p = e; continue; } }
            if ((c == '*' || c == '_') && p + 1 < n && s.charAt(p + 1) == c) { md(uit, t, b, i, d, ""); b = !b; p++; continue; }
            if (c == '*' || (c == '_' && (p == 0 || !Character.isLetterOrDigit(s.charAt(p - 1)) || b || i))) { md(uit, t, b, i, d, ""); i = !i; continue; }
            if (c == '~' && p + 1 < n && s.charAt(p + 1) == '~') { md(uit, t, b, i, d, ""); d = !d; p++; continue; }
            if (c == '[') {
                int sl = na.na(']', p + 1);
                if (sl > p && sl + 1 < n && s.charAt(sl + 1) == '(') {
                    int hk = na.na(')', sl + 2);
                    if (hk > sl) {
                        String url = s.substring(sl + 2, hk).trim().split("\\s+")[0];
                        md(uit, t, b, i, d, "");
                        uit.add(new DocModel.Run(s.substring(p + 1, sl), b, i, false, d, DocModel.link(url)));
                        p = hk; continue;
                    }
                }
            }
            if (c == '<' && s.startsWith("http", p + 1)) {
                int e = na.na('>', p);
                if (e > p) { String url = s.substring(p + 1, e); md(uit, t, b, i, d, ""); uit.add(new DocModel.Run(url, b, i, false, d, DocModel.link(url))); p = e; continue; }
            }
            t.append(c);
        }
        md(uit, t, b, i, d, "");
        return uit;
    }
    /** indexOf met geheugen: de plek die vanaf een eerdere (kleinere) beginplek gevonden is, geldt ook nu als hij niet
     *  vóór de nieuwe beginplek ligt. Zo blijft een lange regel vol [ of ` zonder afsluiting lineair. */
    static final class Na {
        final String s; final java.util.HashMap<Character, int[]> mem = new java.util.HashMap<>();
        Na(String s) { this.s = s; }
        int na(char c, int van) {
            int[] m = mem.get(c);
            if (m != null && m[0] <= van && (m[1] < 0 || m[1] >= van)) return m[1];
            int r = s.indexOf(c, van);
            mem.put(c, new int[]{van, r});
            return r;
        }
    }
    private static void md(List<DocModel.Run> uit, StringBuilder t, boolean b, boolean i, boolean d, String a) { if (t.length() > 0) { uit.add(new DocModel.Run(t.toString(), b, i, false, d, a)); t.setLength(0); } }

    // ---------- CSV ----------

    static void csv(String s, char scheiding, DocModel m) {
        if (scheiding == 0) scheiding = raadScheiding(s);
        List<List<List<DocModel.Run>>> rijen = new ArrayList<>();
        List<List<DocModel.Run>> rij = new ArrayList<>();
        StringBuilder cel = new StringBuilder();
        boolean q = false;
        int n = s.length();
        for (int p = 0; p < n; p++) {
            char c = s.charAt(p);
            if (q) {
                if (c == '"') { if (p + 1 < n && s.charAt(p + 1) == '"') { cel.append('"'); p++; } else q = false; }
                else if (cel.length() < 100_000) cel.append(c);
                continue;
            }
            if (c == '"' && cel.length() == 0) { q = true; continue; }
            if (c == scheiding) { if (rij.size() < DocOoxml.MAX_KOLOMMEN) rij.add(DocModel.tekst(cel.toString())); cel.setLength(0); continue; }
            if (c == '\r') continue;
            if (c == '\n') {
                rij.add(DocModel.tekst(cel.toString())); cel.setLength(0);
                if (rijen.size() >= DocOoxml.MAX_RIJEN * 4) { m.afgekapt = true; break; }
                rijen.add(rij); rij = new ArrayList<>();
                continue;
            }
            if (cel.length() < 100_000) cel.append(c);
        }
        if (cel.length() > 0 || !rij.isEmpty()) { rij.add(DocModel.tekst(cel.toString())); rijen.add(rij); }
        m.tabel(rijen, true);
    }

    static char raadScheiding(String s) {
        String regel = s.substring(0, Math.min(s.length(), 4000));
        int nl = regel.indexOf('\n'); if (nl > 0) regel = regel.substring(0, nl);
        char beste = ','; int meest = -1;
        for (char c : new char[]{';', ',', '\t', '|'}) { int k = 0; for (int i = 0; i < regel.length(); i++) if (regel.charAt(i) == c) k++; if (k > meest) { meest = k; beste = c; } }
        return beste;
    }

    // ---------- JSON ----------

    /** Netjes ingesprongen (zonder het te ontleden: werkt ook bij een kapot bestand); lineair. */
    static String jsonNetjes(String s) {
        StringBuilder o = new StringBuilder(s.length() + s.length() / 4);
        int diep = 0; boolean q = false;
        for (int p = 0; p < s.length(); p++) {
            char c = s.charAt(p);
            if (q) { o.append(c); if (c == '\\' && p + 1 < s.length()) o.append(s.charAt(++p)); else if (c == '"') q = false; continue; }
            switch (c) {
                case '"': q = true; o.append(c); break;
                case '{': case '[': o.append(c); diep = Math.min(diep + 1, 40); regel(o, diep); break;
                case '}': case ']': diep = Math.max(0, diep - 1); regel(o, diep); o.append(c); break;
                case ',': o.append(c); regel(o, diep); break;
                case ':': o.append(": "); break;
                case ' ': case '\t': case '\n': case '\r': break;
                default: o.append(c);
            }
        }
        return o.toString().replaceAll("([\\[{])\\n\\s*([\\]}])", "$1$2");
    }
    private static void regel(StringBuilder o, int d) { o.append('\n'); for (int i = 0; i < d; i++) o.append("  "); }

    // ---------- HTML ----------

    /** HTML naar het model. cid = plaatjes uit een e-mail (cid:… → bytes); andere plaatjes worden niet geladen. */
    static void html(String s, DocModel m, Map<String, byte[]> cid) {
        new HtmlLezer(m, cid).lees(s);
    }

    static final class HtmlLezer {
        final DocModel m; final Map<String, byte[]> cid;
        final StringBuilder t = new StringBuilder();
        List<DocModel.Run> alinea = new ArrayList<>();
        int b, i, u, s, pre, overslaan, kop, lijst; String link = "";
        final Deque<Boolean> genummerd = new ArrayDeque<>();
        boolean inLi;
        DocOoxml.Tabel tabel; int tabelDiepte;

        HtmlLezer(DocModel m, Map<String, byte[]> cid) { this.m = m; this.cid = cid; }

        private void tekstErbij(String x) {
            if (overslaan > 0 || x.isEmpty()) return;
            if (pre == 0) {
                StringBuilder c = new StringBuilder(x.length());
                for (int k = 0; k < x.length(); k++) {
                    char ch = x.charAt(k);
                    if (Character.isWhitespace(ch) && ch != '\u00a0') { if (c.length() == 0 ? !eindigtOpSpatie() : c.charAt(c.length() - 1) != ' ') c.append(' '); }
                    else c.append(ch);
                }
                x = c.toString();
                if (x.isEmpty()) return;
            }
            alinea.add(new DocModel.Run(x, b > 0, i > 0, u > 0, s > 0, link));
        }
        private boolean eindigtOpSpatie() { if (alinea.isEmpty()) return true; String l = alinea.get(alinea.size() - 1).x; return l.isEmpty() || l.endsWith(" ") || l.endsWith("\n"); }

        private void blokKlaar() {
            if (alinea.isEmpty()) return;
            List<DocModel.Run> a = alinea; alinea = new ArrayList<>();
            if (tabel != null && tabel.cel != null) { if (!tabel.cel.isEmpty()) tabel.cel.add(new DocModel.Run("\n", false, false, false, false, "")); tabel.cel.addAll(a); return; }
            if (tabel != null) return;
            if (pre > 0) { m.vast(DocModel.plat(a)); return; }
            if (kop > 0) m.kop(kop, a);
            else if (inLi) m.punt(Math.max(0, lijst - 1), !genummerd.isEmpty() && genummerd.peek(), a);
            else m.alinea(a);
        }

        void lees(String h) {
            int n = h.length(), p = 0;
            while (p < n && !m.vol()) {
                int lt = h.indexOf('<', p);
                if (lt < 0) { tekstErbij(NieuwsFeed.ontsnap(h.substring(p))); break; }
                if (lt > p) tekstErbij(NieuwsFeed.ontsnap(h.substring(p, lt)));
                if (h.startsWith("<!--", lt)) { int e = h.indexOf("-->", lt + 4); p = e < 0 ? n : e + 3; continue; }
                int gt = tagEinde(h, lt + 1);
                if (gt < 0) { tekstErbij(NieuwsFeed.ontsnap(h.substring(lt))); break; }
                tag(h.substring(lt + 1, gt));
                p = gt + 1;
                // inhoud van script/style niet ontleden: sla door tot de eindtag
                if (sluitOp != null) { int e = indexOfIgnoreCase(h, "</" + sluitOp, p); p = e < 0 ? n : e; sluitOp = null; }
            }
            blokKlaar();
            if (tabel != null) { m.tabel(tabel.rijen, false); tabel = null; }
        }
        String sluitOp;

        static int tagEinde(String h, int p) {
            char q = 0;
            for (int k = p; k < h.length() && k < p + 20_000; k++) {
                char c = h.charAt(k);
                if (q != 0) { if (c == q) q = 0; continue; }
                if (c == '"' || c == '\'') q = c;
                else if (c == '>') return k;
            }
            return -1;
        }

        static int indexOfIgnoreCase(String h, String w, int van) {
            int n = h.length() - w.length();
            for (int k = van; k <= n; k++) if (h.regionMatches(true, k, w, 0, w.length())) return k;
            return -1;
        }

        private void tag(String inhoud) {
            boolean sluit = inhoud.startsWith("/");
            String r = sluit ? inhoud.substring(1) : inhoud;
            int e = 0; while (e < r.length() && (Character.isLetterOrDigit(r.charAt(e)) || r.charAt(e) == ':' || r.charAt(e) == '-')) e++;
            String naam = r.substring(0, e).toLowerCase(Locale.ROOT);
            if (naam.isEmpty()) return;
            switch (naam) {
                case "script": case "style": case "noscript": case "template": case "svg": case "object": case "iframe": case "head": case "title": case "math":
                    if (!sluit && !r.endsWith("/")) sluitOp = naam; return;
                case "b": case "strong": b += sluit ? -1 : 1; b = Math.max(0, b); return;
                case "i": case "em": case "cite": i += sluit ? -1 : 1; i = Math.max(0, i); return;
                case "u": case "ins": u += sluit ? -1 : 1; u = Math.max(0, u); return;
                case "s": case "strike": case "del": s += sluit ? -1 : 1; s = Math.max(0, s); return;
                case "a": link = sluit ? "" : DocModel.link(attr(r, "href")); return;
                case "br": if (!alinea.isEmpty()) alinea.add(new DocModel.Run("\n", false, false, false, false, "")); return;
                case "hr": blokKlaar(); m.lijn(); return;
                case "img": {
                    String src = attr(r, "src"), alt = attr(r, "alt");
                    byte[] beeld = null; String mime = "";
                    if (src.startsWith("cid:") && cid != null) { beeld = cid.get(src.substring(4)); mime = "image/*"; }
                    else if (src.startsWith("data:image/") && src.contains(";base64,")) {
                        mime = src.substring(5, src.indexOf(';'));
                        try { beeld = base64(src.substring(src.indexOf(",") + 1)); } catch (Exception ignored) { }
                    }
                    if (beeld != null) { blokKlaar(); m.beeld(beeld, mime, alt); }
                    else if (!alt.trim().isEmpty()) tekstErbij("[" + alt.trim() + "]");
                    return;
                }
                case "h1": case "h2": case "h3": case "h4": case "h5": case "h6":
                    blokKlaar(); kop = sluit ? 0 : naam.charAt(1) - '0'; return;
                case "pre": blokKlaar(); pre += sluit ? -1 : 1; pre = Math.max(0, pre); return;
                case "ul": case "ol": blokKlaar(); if (sluit) { lijst = Math.max(0, lijst - 1); if (!genummerd.isEmpty()) genummerd.pop(); } else { lijst++; genummerd.push("ol".equals(naam)); } inLi = false; return;
                case "li": blokKlaar(); inLi = !sluit; return;
                case "table":
                    blokKlaar();
                    if (!sluit) { tabelDiepte++; if (tabelDiepte == 1) tabel = new DocOoxml.Tabel(); }
                    else { if (tabelDiepte == 1 && tabel != null) { m.tabel(tabel.rijen, false); tabel = null; } tabelDiepte = Math.max(0, tabelDiepte - 1); }
                    return;
                case "tr": if (tabel != null && tabelDiepte == 1) { blokKlaar(); if (tabel.rij != null && !tabel.rij.isEmpty() && tabel.rijen.size() < DocOoxml.MAX_RIJEN) tabel.rijen.add(tabel.rij); tabel.rij = sluit ? null : new ArrayList<>(); } return;
                case "td": case "th":
                    if (tabel != null && tabelDiepte == 1) {
                        blokKlaar();
                        if (tabel.rij == null) tabel.rij = new ArrayList<>();
                        if (tabel.cel != null && tabel.rij.size() < DocOoxml.MAX_KOLOMMEN) tabel.rij.add(tabel.cel);
                        tabel.cel = sluit ? null : new ArrayList<>();
                        if ("th".equals(naam) && tabel.rijen.isEmpty()) tabel.kop = true;
                    }
                    return;
                case "p": case "div": case "section": case "article": case "blockquote": case "header": case "footer": case "main": case "nav": case "aside":
                case "dl": case "dt": case "dd": case "figure": case "figcaption": case "address": case "body": case "html": case "center":
                    blokKlaar(); return;
                default: return;
            }
        }

        static String attr(String r, String naam) {
            java.util.regex.Matcher x = java.util.regex.Pattern.compile("(?i)(?:^|\\s)" + naam + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))").matcher(r);
            if (!x.find()) return "";
            String v = x.group(2) != null ? x.group(2) : x.group(3) != null ? x.group(3) : x.group(4);
            return NieuwsFeed.ontsnap(v == null ? "" : v).trim();
        }
    }

    // ---------- base64 (zelf: java.util.Base64 pas vanaf API 26) ----------

    static byte[] base64(String s) {
        int[] w = new int[128];
        java.util.Arrays.fill(w, -1);
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        for (int k = 0; k < 64; k++) w[abc.charAt(k)] = k;
        w['-'] = 62; w['_'] = 63;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(s.length() * 3 / 4);
        int buf = 0, bits = 0;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '=') break;
            if (c >= 128 || w[c] < 0) continue;
            buf = (buf << 6) | w[c]; bits += 6;
            if (bits >= 8) { bits -= 8; o.write((buf >> bits) & 0xff); }
        }
        return o.toByteArray();
    }

    static String base64(byte[] b) {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder s = new StringBuilder((b.length + 2) / 3 * 4);
        for (int k = 0; k < b.length; k += 3) {
            int v = (b[k] & 0xff) << 16 | (k + 1 < b.length ? (b[k + 1] & 0xff) << 8 : 0) | (k + 2 < b.length ? b[k + 2] & 0xff : 0);
            s.append(abc.charAt(v >> 18 & 63)).append(abc.charAt(v >> 12 & 63));
            s.append(k + 1 < b.length ? abc.charAt(v >> 6 & 63) : '=').append(k + 2 < b.length ? abc.charAt(v & 63) : '=');
        }
        return s.toString();
    }
}
