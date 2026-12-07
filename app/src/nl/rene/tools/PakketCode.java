package nl.rene.tools;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pakketten: volgcodes herkennen in een link of een tekst (een mail, gedeelde tekst, wat Rene plakt). Zuiver (getest in
 * PakketTest). Een link van een vervoerder geeft de vervoerder, de code en soms de postcode; een losse code alleen als hij er
 * duidelijk uitziet als een code van die vervoerder. Een losse reeks cijfers (DPD, GLS) telt alleen als de naam van de
 * vervoerder er vlak voor staat. Codes bestaan alleen uit letters en cijfers (ze gaan in een adres).
 */
final class PakketCode {
    private PakketCode() { }

    static final String[] VERVOERDERS = {"dhl", "postnl", "dpd", "gls"};
    static final int MAX = 20, MAX_TEKST = 200_000;

    static final class Gevonden {
        final String vervoerder, code, postcode, land;
        Gevonden(String vervoerder, String code, String postcode, String land) {
            this.vervoerder = vervoerder; this.code = code; this.postcode = postcode == null ? "" : postcode; this.land = land == null || land.isEmpty() ? "NL" : land;
        }
    }

    static boolean vervoerder(String v) {
        for (String x : VERVOERDERS) if (x.equals(v)) return true;
        return false;
    }

    static String naam(String v) {
        switch (v == null ? "" : v) {
            case "dhl": return "DHL";
            case "postnl": return "PostNL";
            case "dpd": return "DPD";
            case "gls": return "GLS";
            default: return "";
        }
    }

    /** Een code netjes: hoofdletters, zonder spaties of streepjes; "" als het geen code kan zijn. */
    static String code(String s) {
        if (s == null) return "";
        String c = s.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return c.matches("[A-Z0-9]{6,40}") ? c : "";
    }

    /** Een postcode netjes ("1234 ab" → "1234AB"); "" als het er geen is. Buiten Nederland: 3 tot 10 letters of cijfers. */
    static String postcode(String s) {
        if (s == null) return "";
        String p = s.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return p.matches("[1-9]\\d{3}[A-Z]{2}|[A-Z0-9]{3,10}") ? p : "";
    }

    static String land(String s) {
        String l = s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
        return l.matches("[A-Z]{2}") ? l : "";
    }

    /** Welke vervoerder bij een losse code hoort, of "" als dat niet zeker is. */
    static String raad(String code) {
        String c = code(code);
        if (c.isEmpty()) return "";
        if (c.matches("JVGL\\d{14,26}|JJD\\d{10,22}|JD\\d{16,22}|3SDHL[A-Z0-9]{6,15}")) return "dhl";
        if (c.matches("3S[A-Z]{3,4}\\d{6,11}|[A-Z]{2}\\d{9}NL")) return "postnl";
        return "";
    }

    private static final Pattern URL = Pattern.compile("https?://[^\\s\"'<>()\\[\\]{}]{4,2000}", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOS = Pattern.compile("(?<![A-Z0-9])(JVGL\\d{14,26}|JJD\\d{10,22}|3SDHL[A-Z0-9]{6,15}|3S[A-Z]{3,4}\\d{6,11}|[A-Z]{2}\\d{9}NL)(?![A-Z0-9])");
    private static final Pattern CIJFERS = Pattern.compile("(?<![0-9A-Za-z])(\\d{8,14})(?![0-9A-Za-z])");

    /** Alle volgcodes in een tekst (links eerst, dan losse codes), zonder dubbele. Hooguit MAX. */
    static List<Gevonden> uit(String tekst) { return uit(tekst, true); }

    /** Woorden vlak voor een getal die zeggen dat het geen volgcode is. */
    private static final Pattern GEEN_CODE = Pattern.compile("(kvk|k\\.v\\.k|order|bestel|factuur|klant|btw|tel|telefoon|iban|referentie|ref|artikel)[^0-9]{0,15}$");

    /** losseCijfers: ook codes van alleen cijfers (DPD, GLS) met de naam van de vervoerder ervoor; uit de mail alleen van een vervoerder zelf. */
    static List<Gevonden> uit(String tekst, boolean losseCijfers) {
        Map<String, Gevonden> uit = new LinkedHashMap<>();
        if (tekst == null) return new ArrayList<>();
        String t = tekst.length() > MAX_TEKST ? tekst.substring(0, MAX_TEKST) : tekst;
        Matcher m = URL.matcher(t);
        while (m.find() && uit.size() < MAX) {
            Gevonden g = link(m.group().replace("&amp;", "&"), 0);
            if (g != null) erbij(uit, g);
        }
        m = LOS.matcher(t.toUpperCase(Locale.ROOT));
        while (m.find() && uit.size() < MAX) {
            String c = m.group(1), v = raad(c);
            if (!v.isEmpty()) erbij(uit, new Gevonden(v, c, "", "NL"));
        }
        // losse cijfers alleen met de naam van de vervoerder vlak ervoor (een ordernummer of telefoonnummer is het anders)
        String laag = t.toLowerCase(Locale.ROOT);
        m = CIJFERS.matcher(t);
        while (losseCijfers && m.find() && uit.size() < MAX) {
            String c = m.group(1);
            String voor = laag.substring(Math.max(0, m.start() - 150), m.start());
            if (GEEN_CODE.matcher(laag.substring(Math.max(0, m.start() - 30), m.start())).find()) continue;
            if (c.length() == 14 && c.startsWith("0") && voor.matches("(?s).*\\bdpd\\b.*")) erbij(uit, new Gevonden("dpd", c, "", "NL"));
            else if ((c.length() == 8 || c.length() == 11 || c.length() == 12) && voor.matches("(?s).*\\bgls\\b.*")) erbij(uit, new Gevonden("gls", c, "", "NL"));
        }
        return new ArrayList<>(uit.values());
    }

    private static void erbij(Map<String, Gevonden> uit, Gevonden g) {
        String k = g.vervoerder + ":" + g.code;
        Gevonden oud = uit.get(k);
        if (oud == null || (oud.postcode.isEmpty() && !g.postcode.isEmpty())) uit.put(k, g);
    }

    static Map<String, String> params(String query) {
        Map<String, String> p = new LinkedHashMap<>();
        if (query == null) return p;
        for (String deel : query.split("&")) {
            int i = deel.indexOf('=');
            if (i <= 0) continue;
            try { p.put(deel.substring(0, i).toLowerCase(Locale.ROOT), URLDecoder.decode(deel.substring(i + 1), "UTF-8")); }
            catch (Exception ignored) { }
        }
        return p;
    }

    private static String eerste(Map<String, String> p, String... namen) {
        for (String n : namen) { String v = p.get(n); if (v != null && !v.trim().isEmpty()) return v.trim(); }
        return "";
    }

    /** Eén link: van welke vervoerder, met welke code en postcode. null = geen link van een vervoerder. {@code diepte} begrenst doorverwijslinks. */
    static Gevonden link(String url, int diepte) {
        if (url == null || url.length() > 4000) return null;
        Matcher m = Pattern.compile("(?i)^https?://([^/?#:]+)(?::\\d+)?([^?#]*)(?:\\?([^#]*))?").matcher(url.trim());
        if (!m.find() || m.group(1).length() > 253) return null; // langer kan een domeinnaam niet zijn
        String host = m.group(1).toLowerCase(Locale.ROOT), pad = m.group(2) == null ? "" : m.group(2), query = m.group(3);
        Map<String, String> p = params(query);
        String[] delen = pad.split("/");
        if (eind(host, "dhlecommerce.nl") || eind(host, "dhlparcel.nl") || eind(host, "dhl.nl") || eind(host, "dhl.com") || eind(host, "dhl.de")) {
            String key = eerste(p, "tc", "tt", "trackingcode", "tracking-id", "tracking_id", "trackingnumber", "trackingnumbers", "barcode", "key", "code", "id");
            String pc = eerste(p, "pc", "postcode", "postalcode", "zip", "zipcode");
            int plus = key.indexOf('+');
            if (plus > 0) { if (pc.isEmpty()) pc = key.substring(plus + 1); key = key.substring(0, plus); }
            String c = code(key);
            if (c.isEmpty()) for (String d : delen) { String x = code(d); if (!x.isEmpty() && "dhl".equals(raad(x))) { c = x; break; } }
            if (!c.isEmpty()) return new Gevonden("dhl", c, postcode(pc), "NL");
            return diepte < 2 ? verpakt(delen, diepte) : null; // een doorverwijslink in de mail (secure.dhlecommerce.nl/lnk/…): het echte adres staat erin
        }
        if (eind(host, "postnl.nl") || eind(host, "postnl.com") || eind(host, "postnl.post")) {
            String c = code(eerste(p, "b", "barcode", "code", "trackingcode")), pc = eerste(p, "p", "postcode", "postalcode"), land = land(eerste(p, "d", "country", "land"));
            if (c.isEmpty()) {
                Matcher z = Pattern.compile("([A-Za-z0-9]{8,40})-([A-Za-z]{2})-([A-Za-z0-9]{3,10})").matcher(pad);
                if (z.find()) { c = code(z.group(1)); land = land(z.group(2)); pc = z.group(3); }
                else for (String d : delen) { String x = code(d); if (!x.isEmpty() && "postnl".equals(raad(x))) { c = x; break; } }
            }
            return c.isEmpty() ? null : new Gevonden("postnl", c, postcode(pc), land);
        }
        if (host.matches("(.*\\.)?dpd(group)?\\.[a-z.]+")) {
            String c = code(eerste(p, "parcelnumber", "parcelno", "parcelnr", "pknr", "query", "parcel", "parcelid"));
            if (c.isEmpty()) for (String d : delen) if (d.matches("\\d{14}|\\d{10,28}")) { c = d; break; }
            return c.isEmpty() ? null : new Gevonden("dpd", c, postcode(eerste(p, "postcode", "zip", "zipcode", "postalcode")), "NL");
        }
        if (host.matches("(.*\\.)?gls(-info|-group|-pakete)?\\.[a-z.]+")) {
            String c = code(eerste(p, "match", "parcelno", "parcelnumber", "parcelnr", "trackid", "tracking", "trackingnumber", "parcel"));
            String pc = eerste(p, "postalcode", "postcode", "zip", "zipcode", "pc");
            if (c.isEmpty()) {
                for (int i = 0; i < delen.length; i++) if (delen[i].matches("\\d{8,14}")) {
                    c = delen[i];
                    if (pc.isEmpty() && i + 1 < delen.length && !postcode(delen[i + 1]).isEmpty()) pc = delen[i + 1];
                    break;
                }
            }
            return c.isEmpty() ? null : new Gevonden("gls", c, postcode(pc), "NL");
        }
        return null;
    }

    private static boolean eind(String host, String domein) { return host.equals(domein) || host.endsWith("." + domein); }

    /** Een stuk van het pad dat een (base64url-)versleuteld adres is: uitpakken en nog eens bekijken. */
    private static Gevonden verpakt(String[] delen, int diepte) {
        for (String d : delen) {
            if (d.length() < 24 || d.length() > 3000 || !d.matches("[A-Za-z0-9_=-]+")) continue;
            String s;
            try { s = new String(DocTekst.base64(d), StandardCharsets.UTF_8); } catch (Throwable e) { continue; }
            if (s.regionMatches(true, 0, "https://", 0, 8) || s.regionMatches(true, 0, "http://", 0, 7)) {
                Gevonden g = link(s, diepte + 1);
                if (g != null) return g;
            }
        }
        return null;
    }

    /** Het adres om de zending bij de vervoerder zelf te bekijken (in de browser). */
    static String webadres(String v, String code, String postcode, String land) {
        String c = code(code), pc = postcode(postcode), l = land(land).isEmpty() ? "NL" : land(land);
        switch (v == null ? "" : v) {
            case "dhl": return "https://www.dhlparcel.nl/nl/volg-uw-zending-0?tt=" + c + (pc.isEmpty() ? "" : "&pc=" + pc);
            case "postnl": return "https://jouw.postnl.nl/track-and-trace/" + c + "-" + l + (pc.isEmpty() ? "" : "-" + pc);
            case "dpd": return "https://www.dpdgroup.com/nl/mydpd/my-parcels/search?lang=nl&parcelNumber=" + c;
            case "gls": return "https://www.gls-info.nl/";
            default: return "";
        }
    }

    /** Moet de postcode erbij om deze vervoerder te kunnen vragen? (PostNL en GLS geven anders niets.) */
    static boolean postcodeNodig(String v) { return "postnl".equals(v) || "gls".equals(v); }
}
