package nl.rene.tools;

import nl.rene.kern.Taal;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * E-mail in de Documentlezer: .eml (MIME) en Outlook .msg. Van, Aan, Cc, Onderwerp en Datum bovenaan, dan de tekst (de
 * HTML-versie als die er is, anders de platte tekst; plaatjes uit de mail zelf via cid:, nooit van internet) en de
 * bijlagen als lijst; een bijlage opent weer in de Documentlezer. Grenzen: hooguit MAX_DELEN delen en MAX_DIEPTE niveaus.
 * Zuiver Java (DocLezerTest).
 */
final class DocMail {
    private DocMail() { }

    static final int MAX_DELEN = 300, MAX_DIEPTE = 6;

    static final class Bijlage { final String naam; final byte[] data; Bijlage(String n, byte[] d) { naam = n; data = d; } }

    static final class Deel {
        final Map<String, String> kop = new LinkedHashMap<>();
        byte[] inhoud = new byte[0];
        String type() { return param(kop.get("content-type"), null).toLowerCase(Locale.ROOT); }
    }

    // ---------- .eml ----------

    static List<Bijlage> eml(byte[] data, DocModel m) {
        Deel d = deel(data, 0, data.length);
        kopRegels(d.kop, m);
        List<Deel> tekst = new ArrayList<>(), html = new ArrayList<>(), bijlagen = new ArrayList<>();
        Map<String, byte[]> cid = new HashMap<>();
        verdeel(d, 0, tekst, html, bijlagen, cid, new int[]{0});
        if (!html.isEmpty()) DocTekst.html(DocTekst.decodeer(inhoud(html.get(0)), param(html.get(0).kop.get("content-type"), "charset")), m, cid);
        else if (!tekst.isEmpty()) DocTekst.platteTekst(DocTekst.decodeer(inhoud(tekst.get(0)), param(tekst.get(0).kop.get("content-type"), "charset")), m);
        List<Bijlage> uit = new ArrayList<>();
        if (!bijlagen.isEmpty()) {
            m.kop(3, Taal.T("Bijlagen"));
            for (Deel b : bijlagen) {
                byte[] inh = inhoud(b);
                String naam = bestandsnaam(b);
                m.bestand(naam, inh.length, uit.size());
                uit.add(new Bijlage(naam, inh));
            }
        }
        return uit;
    }

    private static void kopRegels(Map<String, String> k, DocModel m) {
        String onderwerp = woorden(k.get("subject"));
        if (!onderwerp.isEmpty()) m.titel = onderwerp;
        m.meta(Taal.T("Van"), woorden(k.get("from")));
        m.meta(Taal.T("Aan"), woorden(k.get("to")));
        m.meta(Taal.T("Cc"), woorden(k.get("cc")));
        m.meta(Taal.T("Datum"), woorden(k.get("date")));
        m.meta(Taal.T("Onderwerp"), onderwerp);
        m.lijn();
    }

    /** Een MIME-deel: koppen (met vervolgregels) tot de lege regel, daarna de inhoud. */
    static Deel deel(byte[] b, int van, int tot) {
        Deel d = new Deel();
        int p = van;
        String laatste = null;
        while (p < tot) {
            int e = p; while (e < tot && b[e] != '\n') e++;
            int regelEind = e > p && b[e - 1] == '\r' ? e - 1 : e;
            if (regelEind == p) { p = Math.min(tot, e + 1); break; } // lege regel: einde van de koppen
            String r = new String(b, p, regelEind - p, StandardCharsets.ISO_8859_1);
            if ((r.startsWith(" ") || r.startsWith("\t")) && laatste != null) d.kop.put(laatste, d.kop.get(laatste) + " " + r.trim());
            else { int c = r.indexOf(':'); if (c > 0 && d.kop.size() < 500) { laatste = r.substring(0, c).trim().toLowerCase(Locale.ROOT); d.kop.put(laatste, r.substring(c + 1).trim()); } }
            p = e + 1;
            if (e >= tot) { p = tot; break; }
        }
        d.inhoud = java.util.Arrays.copyOfRange(b, Math.min(p, tot), tot);
        return d;
    }

    private static void verdeel(Deel d, int diepte, List<Deel> tekst, List<Deel> html, List<Deel> bijlagen, Map<String, byte[]> cid, int[] teller) {
        if (diepte > MAX_DIEPTE || ++teller[0] > MAX_DELEN) return;
        String type = d.type();
        String disp = d.kop.getOrDefault("content-disposition", "").toLowerCase(Locale.ROOT);
        if (type.startsWith("multipart/")) {
            String grens = param(d.kop.get("content-type"), "boundary");
            if (grens.isEmpty() || grens.length() > 70) return; // RFC 2046: hooguit 70 tekens
            List<Deel> delen = splits(d.inhoud, grens);
            if (type.equals("multipart/alternative")) { // de beste versie: html boven tekst
                Deel beste = null;
                for (Deel x : delen) { String t = x.type(); if (t.equals("text/html") || (beste == null && (t.equals("text/plain") || t.isEmpty() || t.startsWith("multipart/")))) beste = x; }
                for (Deel x : delen) if (x == beste) verdeel(x, diepte + 1, tekst, html, bijlagen, cid, teller);
                return;
            }
            for (Deel x : delen) verdeel(x, diepte + 1, tekst, html, bijlagen, cid, teller);
            return;
        }
        String id = d.kop.getOrDefault("content-id", "").replaceAll("[<>\\s]", "");
        if (type.startsWith("image/") && !id.isEmpty() && !disp.startsWith("attachment")) { cid.put(id, inhoud(d)); return; }
        boolean bijlage = disp.startsWith("attachment") || !bestandsnaam(d, "").isEmpty();
        if (!bijlage && (type.equals("text/html")) && html.isEmpty()) { html.add(d); return; }
        if (!bijlage && (type.equals("text/plain") || type.isEmpty()) && tekst.isEmpty()) { tekst.add(d); return; }
        if (bijlagen.size() < MAX_DELEN) bijlagen.add(d);
    }

    private static List<Deel> splits(byte[] b, String grens) {
        List<Deel> uit = new ArrayList<>();
        byte[] g = ("--" + grens).getBytes(StandardCharsets.ISO_8859_1);
        int start = -1, p = 0;
        while (p < b.length && uit.size() < MAX_DELEN) {
            int k = zoek(b, g, p);
            if (k < 0) break;
            boolean regelBegin = k == 0 || b[k - 1] == '\n';
            if (!regelBegin) { p = k + 1; continue; }
            if (start >= 0) {
                int eind = k; if (eind > 0 && b[eind - 1] == '\n') eind--; if (eind > 0 && b[eind - 1] == '\r') eind--;
                uit.add(deel(b, start, Math.max(start, eind)));
            }
            int na = k + g.length;
            if (na + 1 < b.length && b[na] == '-' && b[na + 1] == '-') break; // laatste grens
            while (na < b.length && b[na] != '\n') na++;
            start = na + 1; p = start;
        }
        return uit;
    }

    private static int zoek(byte[] b, byte[] g, int van) {
        outer:
        for (int i = van; i <= b.length - g.length; i++) {
            for (int j = 0; j < g.length; j++) if (b[i + j] != g[j]) continue outer;
            return i;
        }
        return -1;
    }

    /** De inhoud gedecodeerd (base64 of quoted-printable). */
    static byte[] inhoud(Deel d) {
        String enc = d.kop.getOrDefault("content-transfer-encoding", "").trim().toLowerCase(Locale.ROOT);
        if (enc.equals("base64")) return DocTekst.base64(new String(d.inhoud, StandardCharsets.ISO_8859_1));
        if (enc.equals("quoted-printable")) return qp(d.inhoud, false);
        return d.inhoud;
    }

    static byte[] qp(byte[] b, boolean onderstreepIsSpatie) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(b.length);
        for (int i = 0; i < b.length; i++) {
            int c = b[i] & 0xff;
            if (c == '=' && i + 1 < b.length) {
                if (b[i + 1] == '\n') { i++; continue; }
                if (b[i + 1] == '\r' && i + 2 < b.length && b[i + 2] == '\n') { i += 2; continue; }
                if (i + 2 < b.length) { int h = hex(b[i + 1]), l = hex(b[i + 2]); if (h >= 0 && l >= 0) { o.write(h * 16 + l); i += 2; continue; } }
            }
            o.write(onderstreepIsSpatie && c == '_' ? ' ' : c);
        }
        return o.toByteArray();
    }
    private static int hex(byte c) { return c >= '0' && c <= '9' ? c - '0' : c >= 'A' && c <= 'F' ? c - 'A' + 10 : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1; }

    /** Een parameter uit een kop (charset, boundary, name); null = het eerste stuk (het type zelf). */
    static String param(String kop, String naam) {
        if (kop == null) return "";
        String[] stukken = kop.split(";");
        if (naam == null) return stukken[0].trim();
        for (int i = 1; i < stukken.length; i++) {
            String s = stukken[i].trim();
            int e = s.indexOf('=');
            if (e <= 0) continue;
            String k = s.substring(0, e).trim().toLowerCase(Locale.ROOT);
            String v = s.substring(e + 1).trim();
            if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) v = v.substring(1, v.length() - 1);
            if (k.equals(naam) || k.equals(naam + "*")) {
                if (k.endsWith("*")) { int a = v.indexOf("''"); if (a >= 0) { try { return java.net.URLDecoder.decode(v.substring(a + 2).replace("+", "%2B"), v.substring(0, a).isEmpty() ? "UTF-8" : v.substring(0, a)); } catch (Exception ignored) { } } }
                return woorden(v);
            }
        }
        return "";
    }

    static String bestandsnaam(Deel d) { String n = bestandsnaam(d, ""); return n.isEmpty() ? Taal.T("bijlage") : n; }
    static String bestandsnaam(Deel d, String anders) {
        String n = param(d.kop.get("content-disposition"), "filename");
        if (n.isEmpty()) n = param(d.kop.get("content-type"), "name");
        n = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_").trim();
        return n.isEmpty() ? anders : n.length() > 120 ? n.substring(0, 120) : n;
    }

    /** "=?UTF-8?B?…?=" en "=?iso-8859-1?Q?…?=" in koppen. */
    static String woorden(String s) {
        if (s == null) return "";
        if (!s.contains("=?")) return s.trim();
        StringBuilder o = new StringBuilder();
        int p = 0; boolean vorigeWoord = false;
        while (p < s.length()) {
            int a = s.indexOf("=?", p);
            if (a < 0) { o.append(s, p, s.length()); break; }
            int q1 = s.indexOf('?', a + 2), q2 = q1 < 0 ? -1 : s.indexOf('?', q1 + 1), e = q2 < 0 ? -1 : s.indexOf("?=", q2 + 1);
            if (e < 0) { o.append(s, p, s.length()); break; }
            String tussen = s.substring(p, a);
            if (!(vorigeWoord && tussen.trim().isEmpty())) o.append(tussen);
            String cs = s.substring(a + 2, q1), soort = s.substring(q1 + 1, q2), inh = s.substring(q2 + 1, e);
            int ster = cs.indexOf('*'); if (ster >= 0) cs = cs.substring(0, ster);
            try {
                byte[] b = soort.equalsIgnoreCase("B") ? DocTekst.base64(inh) : qp(inh.getBytes(StandardCharsets.ISO_8859_1), true);
                o.append(new String(b, Charset.forName(cs)));
            } catch (Exception x) { o.append(inh); }
            vorigeWoord = true;
            p = e + 2;
        }
        return o.toString().trim();
    }

    // ---------- Outlook .msg ----------

    static List<Bijlage> msg(DocCfb f, DocModel m) {
        String onderwerp = prop(f, "", "0037");
        m.titel = onderwerp;
        String van = prop(f, "", "0C1A"), adres = prop(f, "", "0C1F");
        if (adres.isEmpty()) adres = prop(f, "", "5D01");
        m.meta(Taal.T("Van"), adres.isEmpty() || van.contains(adres) ? van : (van.isEmpty() ? adres : van + " <" + adres + ">"));
        m.meta(Taal.T("Aan"), prop(f, "", "0E04"));
        m.meta(Taal.T("Cc"), prop(f, "", "0E03"));
        long tijd = msgTijd(f.stroom("__properties_version1.0"));
        if (tijd > 0) m.meta(Taal.T("Datum"), iso(tijd));
        m.meta(Taal.T("Onderwerp"), onderwerp);
        m.lijn();
        byte[] html = f.stroom("__substg1.0_10130102");
        String htmlTekst = html != null ? DocTekst.decodeer(html, null) : prop(f, "", "1013");
        if (!htmlTekst.isEmpty()) DocTekst.html(htmlTekst, m, new HashMap<>());
        else DocTekst.platteTekst(prop(f, "", "1000"), m);
        List<Bijlage> uit = new ArrayList<>();
        List<String> mappen = new ArrayList<>();
        for (String n : f.onder("")) if (n.startsWith("__attach_version1.0_#")) mappen.add(n);
        java.util.Collections.sort(mappen);
        boolean kop = false;
        for (String map : mappen) {
            byte[] data = f.stroom(map + "/__substg1.0_37010102");
            if (data == null) continue;
            String naam = prop(f, map, "3707");
            if (naam.isEmpty()) naam = prop(f, map, "3704");
            naam = naam.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_").trim();
            if (naam.isEmpty()) naam = Taal.T("bijlage");
            if (!kop) { m.kop(3, Taal.T("Bijlagen")); kop = true; }
            m.bestand(naam, data.length, uit.size());
            uit.add(new Bijlage(naam, data));
        }
        return uit;
    }

    /** Een teksteigenschap (unicode 001F of 8-bits 001E). */
    static String prop(DocCfb f, String map, String id) {
        String pre = map.isEmpty() ? "" : map + "/";
        byte[] u = f.stroom(pre + "__substg1.0_" + id + "001F");
        if (u != null) { String s = new String(u, StandardCharsets.UTF_16LE); int z = s.indexOf('\0'); return (z >= 0 ? s.substring(0, z) : s).trim(); }
        byte[] a = f.stroom(pre + "__substg1.0_" + id + "001E");
        if (a != null) { String s = DocTekst.decodeer(a, "windows-1252"); int z = s.indexOf('\0'); return (z >= 0 ? s.substring(0, z) : s).trim(); }
        return "";
    }

    /** Verzendtijd (PR_CLIENT_SUBMIT_TIME, anders PR_MESSAGE_DELIVERY_TIME) uit de vaste eigenschappen, in ms. */
    static long msgTijd(byte[] p) {
        if (p == null) return 0;
        long beste = 0;
        for (int o = 32; o + 16 <= p.length; o += 16) {
            long tag = DocCfb.u32(p, o);
            if (tag == 0x00390040L || (tag == 0x0E060040L && beste == 0)) {
                long ft = DocOud.i64(p, o + 8);
                long ms = ft / 10_000 - 11_644_473_600_000L;
                if (ms > 0) beste = ms;
            }
        }
        return beste;
    }

    static String iso(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%04d-%02d-%02d %02d:%02d UTC", c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1,
                c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    }
}
