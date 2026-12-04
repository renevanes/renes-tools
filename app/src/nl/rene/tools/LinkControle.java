package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Veilig openen: een link nakijken op de telefoon zelf, zonder internet (zuiver, LinkControleTest). Het adres wordt gelezen
 * zoals een browser dat doet (een \ telt als /, wat vóór @ staat is geen adres, een getal kan een IP-adres zijn) en daarna
 * nagelopen op aanwijzingen: een naam die op die van een bank of bekende organisatie lijkt, letters uit een ander alfabet,
 * een verkorte link, een IP-adres, een vreemde poort, onzichtbare tekens, een app om te installeren. De lijsten staan in
 * web/veilig-openen.json (in de APK). Een bevinding is een aanwijzing, geen bewijs; zonder bevindingen is een link nog
 * niet veilig. De teksten bij elke soort staan in de interface (VO_SOORT).
 */
final class LinkControle {
    private LinkControle() { }

    static final int MAX_INVOER = 20_000, MAX_LINKS = 10, MAX_URL = 8_000;

    /** Een organisatie die vaak nagemaakt wordt: de eigen domeinen en de woorden waaraan een nagemaakte naam te herkennen is. */
    static final class Merk {
        final String naam;
        final List<String> domeinen = new ArrayList<>(), woorden = new ArrayList<>();
        final boolean landen;
        Merk(String naam, boolean landen) { this.naam = naam; this.landen = landen; }
    }

    static final class Lijst {
        final List<Merk> merken = new ArrayList<>();
        final Set<String> verkorters = new HashSet<>(), platforms = new HashSet<>(), achtervoegsels = new HashSet<>(),
                misbruik = new HashSet<>(), bestand = new HashSet<>(), lokwoorden = new HashSet<>();

        static Lijst lees(String json) {
            Lijst l = new Lijst();
            try {
                JSONObject o = new JSONObject(json);
                JSONArray m = o.optJSONArray("merken");
                for (int i = 0; m != null && i < m.length(); i++) {
                    JSONObject j = m.optJSONObject(i);
                    if (j == null || j.optString("naam").isEmpty()) continue;
                    Merk k = new Merk(j.optString("naam"), j.optBoolean("landen"));
                    vul(k.domeinen, j.optJSONArray("domeinen"));
                    vul(k.woorden, j.optJSONArray("woorden"));
                    if (!k.domeinen.isEmpty()) l.merken.add(k);
                }
                vul(l.verkorters, o.optJSONArray("verkorters"));
                vul(l.platforms, o.optJSONArray("platforms"));
                vul(l.achtervoegsels, o.optJSONArray("achtervoegsels"));
                vul(l.misbruik, o.optJSONArray("misbruik"));
                vul(l.bestand, o.optJSONArray("bestandsextensies"));
                vul(l.lokwoorden, o.optJSONArray("lokwoorden"));
            } catch (Exception ignored) { }
            return l;
        }

        private static void vul(java.util.Collection<String> doel, JSONArray a) {
            for (int i = 0; a != null && i < a.length(); i++) {
                String s = a.optString(i).trim().toLowerCase(Locale.ROOT);
                if (!s.isEmpty()) doel.add(s);
            }
        }
    }

    private static volatile Lijst lijst;

    /** De lijsten uit de APK (één keer gelezen); lukt dat niet, dan zonder lijsten (de andere controles werken dan nog). */
    static Lijst lijst(Context c) {
        Lijst l = lijst;
        if (l != null) return l;
        try (InputStream in = c.getAssets().open("veilig-openen.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0 && out.size() < 1_000_000) out.write(b, 0, n);
            l = Lijst.lees(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) { l = new Lijst(); }
        lijst = l;
        return l;
    }

    // ---------- links in een tekst ----------

    private static final Pattern LINK = Pattern.compile("(?i)(?:https?:[/\\\\]{0,3}|www\\.)[^\\s<>\"'`\\u00a0\\u3000]{1,8000}");
    private static final String STAART = ".,;:!?'\"»”’)]}>";

    /**
     * Een naam zonder https ervoor (rabo-veilig.nl/inloggen). De hele naam (ook rabobank.nl.iets.example), en alleen als er
     * een gangbare extensie in staat ({@link #TLD}): anders is "zie bijv.dit" of 10.30 ook een link.
     */
    private static final Pattern KAAL = Pattern.compile("(?<![\\p{L}\\p{N}@._/\\-])(?:[\\p{L}\\p{N}][\\p{L}\\p{N}\\-]{0,62}\\.){1,8}"
            + "[\\p{L}\\p{N}][\\p{L}\\p{N}\\-]{0,62}(?![\\p{L}\\p{N}\\-]|\\.[\\p{L}\\p{N}])(?::[0-9]{1,5})?(?:[/?#][^\\s<>\"'`\\u00a0\\u3000]{0,8000})?");
    private static final Set<String> TLD = new HashSet<>(Arrays.asList(("nl be de com net org eu info io me co app xyz top online site shop store "
            + "live click link ly gl gd to cc tk ml ga cf gq icu buzz cfd sbs bond vip cn ru uk fr es it biz us ws pw work support help "
            + "services digital cloud page dev club life world email mobi pro fyi lat rest monster quest cyou win bid loan zip mov sh lol "
            + "gle ee cz id in ms su tr pl ch at nu frl amsterdam ai").split(" ")));

    /** Staat er in de naam (na het eerste deel) een gangbare extensie? */
    private static boolean kaalOk(String s) {
        int e = s.length();
        for (int i = 0; i < s.length(); i++) if (":/?#".indexOf(s.charAt(i)) >= 0) { e = i; break; }
        String[] d = s.substring(0, e).toLowerCase(Locale.ROOT).split("\\.");
        for (int i = 1; i < d.length; i++) if (TLD.contains(d[i])) return true;
        return false;
    }

    /** De links in een tekst (gedeeld of geplakt), hooguit MAX_LINKS, elk één keer. Is de hele tekst één woord, dan dat. */
    static List<String> zoek(String tekst) {
        List<String> uit = new ArrayList<>();
        if (tekst == null) return uit;
        String t = tekst.length() > MAX_INVOER ? tekst.substring(0, MAX_INVOER) : tekst;
        Set<String> al = new LinkedHashSet<>();
        Matcher m = LINK.matcher(t);
        StringBuilder rest = new StringBuilder(t);
        while (m.find() && al.size() < MAX_LINKS) {
            String s = netjesEind(m.group());
            if (s.length() > 4) al.add(s);
            for (int i = m.start(); i < m.end(); i++) rest.setCharAt(i, ' ');
        }
        Matcher k = KAAL.matcher(rest);
        while (k.find() && al.size() < MAX_LINKS) {
            String g = netjesEind(k.group());
            if (kaalOk(g)) al.add(g);
        }
        if (al.isEmpty()) {
            String s = t.trim();
            boolean woord = !s.isEmpty() && s.length() <= MAX_URL;
            for (int i = 0; woord && i < s.length(); i++) if (Character.isWhitespace(s.charAt(i))) woord = false;
            if (woord && (s.indexOf('.') > 0 || s.indexOf(':') > 0)) al.add(netjesEind(s));
        }
        uit.addAll(al);
        return uit;
    }

    /** Leestekens achter een link in een zin horen er niet bij (een haakje alleen als het er niet geopend werd). */
    private static String netjesEind(String s) {
        int e = s.length();
        while (e > 0 && STAART.indexOf(s.charAt(e - 1)) >= 0) {
            char c = s.charAt(e - 1);
            if (c == ')' && tel(s, '(', e) >= tel(s, ')', e)) break;
            e--;
        }
        return s.substring(0, e);
    }

    private static int tel(String s, char c, int tot) {
        int n = 0;
        for (int i = 0; i < tot; i++) if (s.charAt(i) == c) n++;
        return n;
    }

    // ---------- een adres lezen zoals de browser ----------

    /** Een adres in onderdelen. {@code fout}: "geen-web" (geen website: javascript:, intent:, …) of "ongeldig". */
    static final class Adres {
        String fout, schema = "", userinfo = "", ascii = "", unicode = "", pad = "/", query = "", fragment = "", ip;
        int poort = -1;
        boolean zonderSchema, schuin, procent, onzichtbaar, vreemd, ipVerstopt, ipv6;

        /** Het adres zoals Tools het opent: zonder wat vóór @ stond, met / in plaats van \. */
        String url() { return schema + "://" + ascii + (poort >= 0 ? ":" + poort : "") + pad + query + fragment; }
    }

    private static final Pattern SCHEMA = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.\\-]{0,30}):");

    static Adres ontleed(String invoer) {
        Adres a = new Adres();
        if (invoer == null) { a.fout = "ongeldig"; return a; }
        String s = invoer.length() > MAX_URL ? invoer.substring(0, MAX_URL) : invoer;
        a.onzichtbaar = onzichtbaar(s);
        // zoals een browser: tab en regeleinde tellen niet, spaties en stuurtekens aan begin en eind ook niet
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c != '\t' && c != '\n' && c != '\r') b.append(c); }
        s = b.toString();
        int van = 0, tot = s.length();
        while (van < tot && s.charAt(van) <= ' ') van++;
        while (tot > van && s.charAt(tot - 1) <= ' ') tot--;
        s = s.substring(van, tot);
        if (s.isEmpty()) { a.fout = "ongeldig"; return a; }
        String rest;
        Matcher m = SCHEMA.matcher(s);
        boolean heeft = m.find();
        // "rabobank.nl:443/…" en "localhost:8080" zijn een naam met een poort, geen schema
        boolean poort0 = heeft && (m.group(1).indexOf('.') > 0 || "localhost".equalsIgnoreCase(m.group(1))) && s.length() > m.end() && Character.isDigit(s.charAt(m.end()));
        if (heeft && !poort0) {
            String sc = m.group(1).toLowerCase(Locale.ROOT);
            a.schema = sc;
            if (!sc.equals("http") && !sc.equals("https")) { a.fout = "geen-web"; return a; }
            rest = s.substring(m.end());
        } else {
            a.schema = "https";
            a.zonderSchema = true;
            rest = s;
        }
        int i = 0;
        while (i < rest.length() && (rest.charAt(i) == '/' || rest.charAt(i) == '\\')) { if (rest.charAt(i) == '\\') a.schuin = true; i++; }
        rest = rest.substring(i);
        int eind = rest.length();
        for (int j = 0; j < rest.length(); j++) {
            char c = rest.charAt(j);
            if (c == '/' || c == '\\' || c == '?' || c == '#') { eind = j; break; }
        }
        String gezag = rest.substring(0, eind), na = rest.substring(eind);
        int at = gezag.lastIndexOf('@');
        if (at >= 0) { a.userinfo = gezag.substring(0, at); gezag = gezag.substring(at + 1); }
        String host, poort = "";
        if (gezag.startsWith("[")) {
            int dicht = gezag.indexOf(']');
            if (dicht < 0) { a.fout = "ongeldig"; return a; }
            host = gezag.substring(0, dicht + 1).toLowerCase(Locale.ROOT);
            String p = gezag.substring(dicht + 1);
            if (!p.isEmpty()) { if (!p.startsWith(":")) { a.fout = "ongeldig"; return a; } poort = p.substring(1); }
            if (!host.matches("\\[[0-9a-f:.]{2,45}\\]")) { a.fout = "ongeldig"; return a; }
            a.ipv6 = true;
            a.ip = host;
            a.ascii = a.unicode = host;
        } else {
            int dp = gezag.lastIndexOf(':');
            host = dp >= 0 ? gezag.substring(0, dp) : gezag;
            if (dp >= 0) poort = gezag.substring(dp + 1);
            if (host.indexOf('%') >= 0) { a.procent = true; host = procentWeg(host); }
            host = host.toLowerCase(Locale.ROOT);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
            if (host.isEmpty() || host.length() > 253) { a.fout = "ongeldig"; return a; }
            for (int j = 0; j < host.length(); j++) if (" #/:<>?@[\\]^|\"".indexOf(host.charAt(j)) >= 0 || host.charAt(j) < ' ') { a.fout = "ongeldig"; return a; }
            String ip = ipv4(host);
            if (ip != null) {
                if (ip.isEmpty()) { a.fout = "ongeldig"; return a; }
                a.ip = ip;
                a.ipVerstopt = !ip.equals(host);
                a.ascii = a.unicode = ip;
            } else {
                try {
                    a.ascii = IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
                    a.unicode = IDN.toUnicode(a.ascii, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
                } catch (Exception e) { a.fout = "ongeldig"; return a; }
                if (a.ascii.isEmpty() || a.ascii.startsWith(".") || a.ascii.contains("..")) { a.fout = "ongeldig"; return a; }
                for (int j = 0; j < a.ascii.length(); j++) {
                    char c = a.ascii.charAt(j);
                    if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-')) a.vreemd = true;
                }
            }
        }
        if (!poort.isEmpty()) {
            if (!poort.matches("[0-9]{1,5}")) { a.fout = "ongeldig"; return a; }
            int p = Integer.parseInt(poort);
            if (p > 65535) { a.fout = "ongeldig"; return a; }
            if (!(p == 443 && a.schema.equals("https")) && !(p == 80 && a.schema.equals("http"))) a.poort = p;
        }
        int q = na.indexOf('?'), h = na.indexOf('#');
        if (h >= 0 && q > h) q = -1;
        int padEind = q >= 0 ? q : h >= 0 ? h : na.length();
        String pad = na.substring(0, padEind);
        if (pad.indexOf('\\') >= 0) { a.schuin = true; pad = pad.replace('\\', '/'); }
        a.pad = pad.isEmpty() ? "/" : codeer(pad);
        if (q >= 0) a.query = codeer(na.substring(q, h > q ? h : na.length()));
        if (h >= 0) a.fragment = codeer(na.substring(h));
        if (a.url().length() > MAX_URL) { a.fout = "ongeldig"; return a; }
        return a;
    }

    /** Wat de browser met een host als 3232235777, 0x7f.1 of 0177.0.0.1 doet: een IPv4-adres. null = geen getal, "" = ongeldig. */
    static String ipv4(String host) {
        String[] d = host.split("\\.", -1);
        if (!getal(d[d.length - 1])) return null;
        if (d.length > 4) return "";
        List<Long> n = new ArrayList<>();
        for (String x : d) {
            Long v = x.isEmpty() ? null : waarde(x);
            if (v == null) return "";
            n.add(v);
        }
        if (n.isEmpty() || n.size() > 4) return "";
        for (int i = 0; i < n.size() - 1; i++) if (n.get(i) > 255) return "";
        long laatst = n.get(n.size() - 1);
        if (laatst >= (1L << (8 * (5 - n.size())))) return "";
        long ip = laatst;
        for (int i = 0; i < n.size() - 1; i++) ip += n.get(i) << (8 * (3 - i));
        return ((ip >> 24) & 255) + "." + ((ip >> 16) & 255) + "." + ((ip >> 8) & 255) + "." + (ip & 255);
    }

    private static boolean getal(String s) {
        if (s.isEmpty()) return false;
        if (s.matches("[0-9]{1,20}")) return true;
        return s.matches("0[xX][0-9a-fA-F]{0,16}");
    }

    private static Long waarde(String s) {
        try {
            if (s.startsWith("0x") || s.startsWith("0X")) return s.length() == 2 ? 0L : Long.parseLong(s.substring(2), 16);
            if (s.length() > 1 && s.startsWith("0")) return s.matches("[0-7]{1,22}") ? Long.parseLong(s.substring(1), 8) : null;
            return s.matches("[0-9]{1,15}") ? Long.parseLong(s) : null;
        } catch (Exception e) { return null; }
    }

    /** %XX in een naam (de browser leest die als tekens). */
    private static String procentWeg(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length() && hex(s.charAt(i + 1)) >= 0 && hex(s.charAt(i + 2)) >= 0) {
                out.write(hex(s.charAt(i + 1)) * 16 + hex(s.charAt(i + 2)));
                i += 2;
            } else {
                byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                out.write(b, 0, b.length);
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static int hex(char c) { return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1; }

    /** Pad, vraag en anker in ASCII: spaties, stuurtekens en andere tekens als %XX, zoals de browser ze verstuurt. */
    private static String codeer(String s) {
        StringBuilder b = new StringBuilder(s.length());
        byte[] u = s.getBytes(StandardCharsets.UTF_8);
        for (byte x : u) {
            int c = x & 0xff;
            if (c <= 0x20 || c >= 0x7f || c == '"' || c == '<' || c == '>' || c == '`') b.append('%').append("0123456789ABCDEF".charAt(c >> 4)).append("0123456789ABCDEF".charAt(c & 15));
            else b.append((char) c);
        }
        return b.toString();
    }

    /** Tekens die je niet ziet of die de leesrichting omdraaien. */
    static boolean onzichtbaar(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '\u200b' && c <= '\u200f') || (c >= '\u202a' && c <= '\u202e') || (c >= '\u2060' && c <= '\u2069') || c == '\ufeff' || c == '\u00ad' || c == '\u180e') return true;
        }
        return false;
    }

    // ---------- namen vergelijken ----------

    /** Het deel van de naam dat iemand registreert (rabobank.nl, x.github.io, bbc.co.uk). */
    static String domein(String host, Lijst l) {
        String p = platform(host, l);
        if (p != null) {
            if (host.equals(p)) return p;
            String voor = host.substring(0, host.length() - p.length() - 1);
            return voor.substring(voor.lastIndexOf('.') + 1) + "." + p;
        }
        String[] d = host.split("\\.");
        int n = d.length;
        if (n <= 2) return host;
        String twee = d[n - 2] + "." + d[n - 1];
        return l.achtervoegsels.contains(twee) ? d[n - 3] + "." + twee : twee;
    }

    /** De extensie van een domein: nl, co.uk, of het platform (github.io). */
    static String achtervoegsel(String domein, Lijst l) {
        String p = platform(domein, l);
        if (p != null && !domein.equals(p)) return p;
        int i = domein.indexOf('.');
        return i < 0 ? "" : domein.substring(i + 1);
    }

    /** Een site waar iedereen een eigen pagina kan maken (de langste die past), of null. */
    static String platform(String host, Lijst l) {
        String beste = null;
        for (String p : l.platforms) if ((host.equals(p) || host.endsWith("." + p)) && (beste == null || p.length() > beste.length())) beste = p;
        return beste;
    }

    /** Van wie is deze naam (een eigen domein van een merk of een naam daaronder)? */
    static Merk eigenaar(String host, Lijst l) {
        for (Merk m : l.merken) for (String d : m.domeinen) if (host.equals(d) || host.endsWith("." + d)) return m;
        return null;
    }

    /** Hoe een naam eruitziet: ä als a, Cyrillische а als a, 0 als o, 1 en i als l, rn als m. Alleen om te vergelijken. */
    static String skelet(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); ) {
            int cp = n.codePointAt(i);
            i += Character.charCount(cp);
            int t = Character.getType(cp);
            if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.FORMAT) continue;
            char g = gelijk(cp);
            if (g != 0) b.append(g); else b.appendCodePoint(cp);
        }
        return b.toString().replace("rn", "m").replace("vv", "w");
    }

    /** Letters uit een ander alfabet die eruitzien als een Latijnse letter (een kleine, vaste lijst), en cijfers als letters. */
    static char gelijk(int cp) {
        switch (cp) {
            case 'i': case '1': case '|': case 0x0131: case 0x0269: case 0x0456: case 0x04CF: case 0x03B9: return 'l';
            case '0': case 0x043E: case 0x03BF: return 'o';
            case '3': case 0x0435: case 0x0451: case 0x03B5: return 'e';
            case '5': case 0x0455: return 's';
            case 0x0430: case 0x03B1: return 'a';
            case 0x0441: return 'c';
            case 0x0501: return 'd';
            case 0x0261: return 'g';
            case 0x04BB: return 'h';
            case 0x0458: return 'j';
            case 0x043A: case 0x03BA: return 'k';
            case 0x0440: case 0x03C1: return 'p';
            case 0x051B: return 'q';
            case 0x03C4: return 't';
            case 0x03C5: return 'u';
            case 0x03BD: return 'v';
            case 0x051D: return 'w';
            case 0x0445: case 0x03C7: return 'x';
            case 0x0443: case 0x04AF: case 0x03B3: return 'y';
            default: return 0;
        }
    }

    private static boolean nabootsbaar(Character.UnicodeScript s) {
        return s == Character.UnicodeScript.CYRILLIC || s == Character.UnicodeScript.GREEK || s == Character.UnicodeScript.ARMENIAN || s == Character.UnicodeScript.CHEROKEE;
    }

    /** Mengt dit deel van de naam Latijnse letters met letters die erop lijken uit een ander alfabet, of bestaat het alleen uit zulke nabootsingen? */
    static boolean alfabet(String label) {
        boolean latijn = false, ander = false, allesNa = true, iets = false;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            i += Character.charCount(cp);
            Character.UnicodeScript s = Character.UnicodeScript.of(cp);
            if (s == Character.UnicodeScript.COMMON || s == Character.UnicodeScript.INHERITED) continue;
            iets = true;
            if (s == Character.UnicodeScript.LATIN) { latijn = true; allesNa = false; }
            else if (nabootsbaar(s)) { ander = true; if (gelijk(cp) == 0) allesNa = false; }
            else allesNa = false;
        }
        return (latijn && ander) || (iets && ander && allesNa);
    }

    /** Damerau-Levenshtein (met verwisselen van twee buren), begrensd: korte namen. */
    static int afstand(String a, String b) {
        if (a.length() > 63 || b.length() > 63) return 99;
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) for (int j = 1; j <= b.length(); j++) {
            int k = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
            d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + k);
            if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
        }
        return d[a.length()][b.length()];
    }

    private static final Set<String> VUL = new HashSet<>(Arrays.asList("nl", "be", "com", "net", "online", "app", "web", "mijn", "my", "help", "service", "info", "nu", "direct", "team", "site", "portal", "portaal", "hulp", "klant", "klanten"));

    /** Losse delen van een naam (tussen punten, streepjes en lage streepjes), zonder www. */
    static List<String> delen(String naam) {
        List<String> uit = new ArrayList<>();
        for (String x : naam.split("[.\\-_]+")) if (!x.isEmpty() && !x.equals("www")) uit.add(x);
        return uit;
    }

    /** Noemt een deel van de naam dit woord: precies, of met een vulwoord ervoor of erachter (paypallogin, mijnrabo)? */
    private static String raakt(List<String> delen, String w, Set<String> vul) {
        for (String d : delen) {
            if (d.equals(w)) return "";
            if (w.length() >= 4 && d.length() > w.length()) {
                if (d.startsWith(w) && vul.contains(d.substring(w.length()))) return d.substring(w.length());
                if (d.endsWith(w) && vul.contains(d.substring(0, d.length() - w.length()))) return d.substring(0, d.length() - w.length());
            }
        }
        return null;
    }

    // ---------- de controle ----------

    private static final Pattern INGEBED = Pattern.compile("(?i)https?:/{0,2}([^/?#&\\s\"'<>]{1,253})");
    private static final List<String> APP = Arrays.asList("apk", "apks", "xapk", "apkm");
    private static final List<String> PROGRAMMA = Arrays.asList("exe", "msi", "scr", "bat", "cmd", "vbs", "jar", "dmg", "pkg", "ps1", "hta", "lnk");
    private static final List<String> ARCHIEF = Arrays.asList("zip", "rar", "7z", "iso", "img", "tar", "gz");
    private static final List<String> LOKAAL = Arrays.asList("localhost", "local", "lan", "home", "internal", "intranet", "corp", "home.arpa", "localdomain");

    private static final String[] ERNST = { "laag", "midden", "hoog" };

    private static int ernst(String e) { return Arrays.asList(ERNST).indexOf(e); }

    private static void bij(List<JSONObject> b, String soort, String ernst, String... kv) {
        try {
            JSONObject o = new JSONObject().put("soort", soort).put("ernst", ernst);
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(kv[i], kv[i + 1]);
            b.add(o);
        } catch (Exception ignored) { }
    }

    /**
     * Eén link nakijken: {ok, url (zoals Tools hem opent), invoer, schema, host, weergave (met bijzondere letters), domein,
     * officieel (naam van het merk als het hun eigen domein is), oordeel (hoog/midden/laag/geen), bevindingen [{soort, ernst, …}]}
     * of {ok:false, reden: geen-web/ongeldig, schema}.
     */
    static JSONObject controleer(String invoer, Lijst l) {
        JSONObject r = new JSONObject();
        try {
            String in = invoer == null ? "" : invoer.length() > MAX_URL ? invoer.substring(0, MAX_URL) : invoer;
            r.put("invoer", in);
            Adres a = ontleed(in);
            if (a.fout != null) {
                r.put("ok", false).put("reden", a.fout);
                if (!a.schema.isEmpty()) r.put("schema", a.schema);
                return r;
            }
            List<JSONObject> b = new ArrayList<>();
            String host = a.ascii, uni = a.unicode;
            boolean ip = a.ip != null;
            String domein = ip ? host : domein(host, l);
            String domeinUni = ip ? uni : unicode(domein);
            Merk eigen = ip ? null : eigenaar(host, l);
            String platform = ip ? null : platform(host, l);

            if (a.onzichtbaar) bij(b, "onzichtbaar", "hoog");
            if (!a.userinfo.isEmpty()) bij(b, "apenstaart", "hoog", "voor", kort(a.userinfo, 80), "host", uni);
            if (a.procent) bij(b, "procent", "hoog");
            if (ip) {
                if (a.ipVerstopt) bij(b, "ipverstopt", "hoog", "ip", a.ip);
                else if (intern(a.ip)) bij(b, "ipintern", "midden", "ip", a.ip);
                else bij(b, "ip", "midden", "ip", a.ip);
            } else {
                for (String x : LOKAAL) if (host.equals(x) || host.endsWith("." + x)) { bij(b, "lokaal", "midden"); break; }
            }
            if ("http".equals(a.schema)) bij(b, "http", "midden");
            if (a.poort >= 0) bij(b, "poort", "midden", "poort", String.valueOf(a.poort));
            if (a.schuin) bij(b, "schuin", "midden");
            if (a.vreemd) bij(b, "vreemdeteken", "midden");

            if (!ip && !uni.equals(host)) {
                boolean gemengd = false;
                for (String x : uni.split("\\.")) if (alfabet(x)) gemengd = true;
                if (gemengd) bij(b, "alfabet", "hoog", "weergave", uni, "host", host);
                else bij(b, "internationaal", "laag", "weergave", uni, "host", host);
            }

            if (!ip && eigen == null) merken(b, host, uni, domein, domeinUni, platform, l);

            if (!ip) {
                for (String v : l.verkorters) if (host.equals(v) || host.endsWith("." + v)) { bij(b, "verkorter", "midden", "dienst", v); break; }
                if (platform != null) bij(b, "platform", "laag", "platform", platform);
                int voor = host.length() - domein.length() <= 0 ? 0 : host.substring(0, host.length() - domein.length() - 1).split("\\.").length;
                if (voor >= 4 || host.length() > 60) bij(b, "lang", "midden", "domein", domeinUni);
                String tld = host.substring(host.lastIndexOf('.') + 1);
                if (l.bestand.contains(tld)) bij(b, "bestandsnaam", "midden", "tld", tld);
                else if (l.misbruik.contains(tld)) bij(b, "extensie", "laag", "tld", tld);
                if (eigen == null) {
                    for (String d : delen(uni)) if (l.lokwoorden.contains(d)) { bij(b, "lokwoord", "laag", "woord", d); break; }
                }
            }

            String laatste = a.pad.substring(a.pad.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            int punt = laatste.lastIndexOf('.');
            String ext = punt >= 0 ? laatste.substring(punt + 1) : "";
            if (APP.contains(ext)) bij(b, "app", "hoog", "ext", ext);
            else if (PROGRAMMA.contains(ext)) bij(b, "programma", "midden", "ext", ext);
            else if (ARCHIEF.contains(ext)) bij(b, "archief", "laag", "ext", ext);

            Matcher m = INGEBED.matcher(procentWeg(kort(a.query + a.fragment, 4000)));
            while (m.find()) {
                String h2 = m.group(1).toLowerCase(Locale.ROOT);
                int at = h2.lastIndexOf('@');
                if (at >= 0) h2 = h2.substring(at + 1);
                int dp = h2.indexOf(':');
                if (dp >= 0) h2 = h2.substring(0, dp);
                if (h2.isEmpty() || h2.equals(host) || (!ip && h2.endsWith("." + domein)) || h2.equals(domein)) continue;
                bij(b, "doorsturen", "midden", "host", kort(h2, 100));
                break;
            }

            int max = -1;
            JSONArray ba = new JSONArray();
            for (JSONObject o : b) { ba.put(o); max = Math.max(max, ernst(o.optString("ernst"))); }
            r.put("ok", true).put("url", a.url()).put("schema", a.schema).put("host", host).put("weergave", uni)
                    .put("domein", domeinUni).put("pad", kort(a.pad + a.query, 300)).put("zonderSchema", a.zonderSchema)
                    .put("oordeel", max < 0 ? "geen" : ERNST[max]).put("bevindingen", ba);
            if (eigen != null && platform == null) r.put("officieel", eigen.naam);
        } catch (Exception e) {
            try { r.put("ok", false).put("reden", "ongeldig"); } catch (Exception ignored) { }
        }
        return r;
    }

    /** Noemt of lijkt de naam op die van een merk (terwijl hij niet van dat merk is)? Hooguit één bevinding per merk. */
    private static void merken(List<JSONObject> b, String host, String uni, String domein, String domeinUni, String platform, Lijst l) {
        String suf = achtervoegsel(domein, l), sufUni = unicode(suf);
        // de extensie (nl, co.uk) is geen deel van de naam; bij een platform telt het platform zelf ook niet mee
        String voor = !suf.isEmpty() && uni.endsWith("." + sufUni) ? uni.substring(0, uni.length() - sufUni.length() - 1) : uni;
        List<String> naam = delen(voor);
        if (naam.isEmpty()) naam = delen(uni);
        List<String> sk = new ArrayList<>();
        for (String d : naam) sk.add(skelet(d));
        Set<String> vul = new HashSet<>(VUL);
        vul.addAll(l.lokwoorden);
        Set<String> vulSk = new HashSet<>();
        for (String v : vul) vulSk.add(skelet(v));
        StringBuilder aaneen = new StringBuilder();
        for (String d : naam) aaneen.append(d);
        String samen = aaneen.toString(), samenSk = skelet(samen);
        boolean lok = false;
        for (String d : naam) if (l.lokwoorden.contains(d)) lok = true;
        boolean verdacht = lok || platform != null || l.misbruik.contains(host.substring(host.lastIndexOf('.') + 1));
        String label = domein.substring(0, Math.max(0, domein.length() - suf.length() - (suf.isEmpty() ? 0 : 1)));
        String labelUni = unicode(label);
        int gevonden = 0;
        for (Merk mk : l.merken) {
            if (gevonden >= 3) break;
            String echt = mk.domeinen.get(0);
            String soort = null, ernst = "hoog";
            boolean land = false;
            for (String d : mk.domeinen) {
                if (host.startsWith(d + ".") || host.contains("." + d + ".")) { soort = "merkvoor"; echt = d; break; }
            }
            if (soort == null) {
                // cijfers of letters uit een ander alfabet vallen op; bij een korte naam tellen alleen die (anders is boi.com "bol")
                boolean opvallend = !labelUni.matches("[a-z\\-]*");
                for (String d : mk.domeinen) {
                    int i = d.indexOf('.');
                    String ol = i < 0 ? d : d.substring(0, i);
                    if (label.equals(ol)) {
                        // hetzelfde merk in een ander land (google.be, dhl.fr): geen bevinding; live.nl is geen Microsoft
                        land = mk.landen && (suf.length() == 2 || l.achtervoegsels.contains(suf));
                        if (!land && mk.woorden.contains(ol)) { soort = "lijkt"; echt = d; }
                        break;
                    }
                    if (ol.length() >= 3 && (ol.length() >= 5 || opvallend) && skelet(labelUni).equals(skelet(ol))) { soort = "lijkt"; echt = d; break; }
                    // een tikfout alleen bij de naam van het merk zelf (rabobank, niet office of live)
                    int af = ol.length() >= 6 && mk.woorden.contains(ol) ? afstand(label, ol) : 99;
                    if (af == 1 || (af == 2 && ol.length() >= 10)) {
                        // een tikfout van de naam; ook gewone woorden lijken zo (finance, binance): zonder ander teken "Let op"
                        soort = "lijkt"; echt = d;
                        if (!verdacht) ernst = "midden";
                        break;
                    }
                }
            }
            if (soort == null && !land) {
                for (String w : mk.woorden) {
                    String r = raakt(naam, w, vul);
                    if (r != null || (w.length() >= 8 && samen.contains(w))) {
                        // alleen het woord als los deel (ideal-living.com, apple-taart.nl) is "Let op"; met inlog, help of een vreemd stuk eraan "Ernstig"
                        soort = "merknaam";
                        if (!verdacht && "".equals(r)) ernst = "midden";
                        break;
                    }
                    if (w.length() >= 4) {
                        String ws = skelet(w);
                        if (raakt(sk, ws, vulSk) != null || (w.length() >= 8 && samenSk.contains(ws))) { soort = "merklijkt"; break; }
                    }
                }
            }
            if (soort != null) {
                bij(b, soort, ernst, "merk", mk.naam, "echt", echt, "domein", domeinUni);
                gevonden++;
            }
        }
    }

    private static String unicode(String ascii) {
        try { return IDN.toUnicode(ascii, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT); } catch (Exception e) { return ascii; }
    }

    private static String kort(String s, int max) { return s.length() > max ? s.substring(0, max) + "…" : s; }

    /** Een IPv4-adres (a.b.c.d) of [IPv6] van het toestel zelf of het eigen netwerk. */
    static boolean intern(String ip) {
        if (ip.startsWith("[")) {
            String v = ip.substring(1, ip.length() - 1);
            return v.equals("::1") || v.equals("::") || v.startsWith("fc") || v.startsWith("fd") || v.startsWith("fe8") || v.startsWith("fe9") || v.startsWith("fea") || v.startsWith("feb") || v.startsWith("::ffff:");
        }
        String[] d = ip.split("\\.");
        if (d.length != 4) return true;
        int a = Integer.parseInt(d[0]), b = Integer.parseInt(d[1]);
        return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168) || (a == 100 && b >= 64 && b <= 127) || a >= 224;
    }

    /** Alle links in een tekst nagekeken: {links: [uitkomst van controleer]}. */
    static JSONObject alles(String tekst, Lijst l) {
        JSONObject r = new JSONObject();
        JSONArray a = new JSONArray();
        for (String s : zoek(tekst)) a.put(controleer(s, l));
        try { r.put("links", a); } catch (Exception ignored) { }
        return r;
    }
}
