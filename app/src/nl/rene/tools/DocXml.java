package nl.rene.tools;

import nl.rene.kern.Taal;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * Hulp voor de Documentlezer: veilig XML lezen (zonder externe entiteiten; een DOCTYPE met eigen declaraties weigert
 * PodcastFeed.EntityGuard al vóór de parser) en een zip begrensd uitpakken in het geheugen (tegen zip-bommen: hooguit
 * MAX_ITEMS bestanden, per bestand en samen een grens, en MAX_DOORLOOP voor alles wat een doorloop uitpakt). Zuiver Java.
 */
final class DocXml {
    private DocXml() { }

    static final int MAX_ITEMS = 20_000;

    /** Gebeurtenissen met de lokale naam (zonder voorvoegsel zoals w: of text:). */
    abstract static class Lezer extends DefaultHandler {
        void begin(String naam, Attributes a) { }
        void eind(String naam) { }
        void tekst(char[] c, int s, int n) { }
        @Override public final void startElement(String uri, String local, String q, Attributes a) { begin(lokaal(q), a); }
        @Override public final void endElement(String uri, String local, String q) { eind(lokaal(q)); }
        @Override public final void characters(char[] c, int s, int n) { tekst(c, s, n); }
        /** Vangnet: nooit iets van buiten laden (ook als de parser de features negeert). */
        @Override public org.xml.sax.InputSource resolveEntity(String publicId, String systemId) { return new org.xml.sax.InputSource(new java.io.StringReader("")); }
    }

    static String lokaal(String q) { int i = q == null ? -1 : q.indexOf(':'); return q == null ? "" : i < 0 ? q : q.substring(i + 1); }

    /** Een attribuut op lokale naam (eerste die past), of "". */
    static String attr(Attributes a, String lokaal) {
        if (a == null) return "";
        for (int i = 0; i < a.getLength(); i++) if (lokaal.equals(lokaal(a.getQName(i)))) return a.getValue(i) == null ? "" : a.getValue(i);
        return "";
    }

    /** Een attribuut met precies deze naam (bijv. "r:id"), anders op lokale naam met het voorvoegsel r of xlink. */
    static String attrQ(Attributes a, String q) {
        if (a == null) return "";
        String v = a.getValue(q);
        if (v != null) return v;
        String l = lokaal(q);
        for (int i = 0; i < a.getLength(); i++) {
            String qn = a.getQName(i);
            if (qn != null && qn.endsWith(":" + l) && !qn.startsWith("w:") && !qn.startsWith("a:")) return a.getValue(i);
        }
        return "";
    }

    static void lees(byte[] xml, Lezer h) throws Exception {
        if (xml == null) return;
        SAXParserFactory f = SAXParserFactory.newInstance();
        f.setNamespaceAware(false);
        f.setValidating(false);
        for (String feat : new String[]{"http://xml.org/sax/features/external-general-entities", "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd"}) {
            try { f.setFeature(feat, false); } catch (Exception ignored) { }
        }
        try { f.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true); } catch (Exception ignored) { }
        SAXParser p = f.newSAXParser();
        try (InputStream in = new ByteArrayInputStream(xml)) {
            p.parse(new org.xml.sax.InputSource(new PodcastFeed.EntityGuard(new InputStreamReader(bomWeg(in, xml), tekenset(xml)))), h);
        }
    }

    /** De tekenset uit de BOM of de xml-kop; anders UTF-8. */
    static Charset tekenset(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE) return StandardCharsets.UTF_16LE;
        if (b.length >= 2 && (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF) return StandardCharsets.UTF_16BE;
        String kop = new String(b, 0, Math.min(200, b.length), StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*<\\?xml[^>]*encoding=[\"']([A-Za-z0-9._-]{1,40})[\"']").matcher(kop);
        if (m.find()) { try { return Charset.forName(m.group(1)); } catch (Exception ignored) { } }
        return StandardCharsets.UTF_8;
    }

    private static InputStream bomWeg(InputStream in, byte[] b) throws java.io.IOException {
        int n = b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF ? 3
                : b.length >= 2 && ((b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE || (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF) ? 2 : 0;
        long weg = in.skip(n);
        if (weg != n) throw new java.io.IOException("kop");
        return in;
    }

    static final class Fout extends Exception { Fout(String m) { super(m); } }

    /** Grens op alles wat één doorloop van een zip uitpakt, ook wat overgeslagen wordt. */
    static final long MAX_DOORLOOP = 512L << 20;

    /** Eén doorloop door een zip met een grens op alles wat er uitgepakt wordt. */
    private static final class Doorloop implements AutoCloseable {
        final ZipInputStream z;
        private final byte[] buf = new byte[1 << 15];
        private long over;

        Doorloop(byte[] data, long max) { z = new ZipInputStream(new ByteArrayInputStream(data)); over = max; }

        /** Het volgende bestand; de rest van het vorige wordt eerst zelf (geteld) gelezen. */
        ZipEntry volgende() throws Exception {
            int r;
            while ((r = z.read(buf)) > 0) {
                over -= r;
                if (over < 0) throw new Fout(Taal.T("Dit bestand is te groot om te openen"));
            }
            return z.getNextEntry();
        }

        @Override public void close() throws java.io.IOException { z.close(); }
    }

    /**
     * De bestanden uit een zip die `wil` kiest, in het geheugen. perStuk/samen = hooguit zoveel bytes uitgepakt (anders
     * valt dat bestand weg, of stopt het geheel met een Fout als `samen` op is).
     */
    static Map<String, byte[]> zip(byte[] data, Predicate<String> wil, long perStuk, long samen) throws Exception {
        Map<String, byte[]> uit = new LinkedHashMap<>();
        long totaal = 0; int n = 0;
        try (Doorloop d = new Doorloop(data, MAX_DOORLOOP)) {
            ZipInputStream z = d.z;
            ZipEntry e;
            while ((e = d.volgende()) != null) {
                if (++n > MAX_ITEMS) throw new Fout(Taal.T("Dit archief heeft te veel bestanden"));
                String naam = e.getName();
                if (e.isDirectory() || naam == null || !wil.test(naam) || uit.containsKey(naam)) continue;
                byte[] b = lees(z, Math.min(perStuk, samen - totaal));
                if (b == null) { if (samen - totaal <= perStuk) throw new Fout(Taal.T("Dit bestand is te groot om te openen")); continue; }
                totaal += b.length;
                uit.put(naam, b);
            }
        }
        return uit;
    }

    /** Wat er in een zip staat (naam, grootte), zonder uit te pakken. */
    static java.util.List<String[]> inhoud(byte[] data, int max) throws Exception { return inhoud(data, max, MAX_DOORLOOP); }

    static java.util.List<String[]> inhoud(byte[] data, int max, long grens) throws Exception {
        java.util.List<String[]> uit = new java.util.ArrayList<>();
        try (Doorloop d = new Doorloop(data, grens)) {
            ZipEntry e; int n = 0;
            while (true) {
                try { e = d.volgende(); } catch (Fout f) { break; } // grens bereikt: de lijst tot hier
                if (e == null || ++n > MAX_ITEMS) break;
                if (e.isDirectory()) continue;
                uit.add(new String[]{e.getName(), Long.toString(e.getSize())});
                if (uit.size() >= max) break;
            }
        }
        return uit;
    }

    /** Eén bestand uit een zip (op volgorde, zoals inhoud ze gaf), begrensd; null = te groot of niet gevonden. */
    static byte[] item(byte[] data, int index, long max) throws Exception {
        try (Doorloop d = new Doorloop(data, MAX_DOORLOOP)) {
            ZipEntry e; int n = 0, i = 0;
            while ((e = d.volgende()) != null) {
                if (++n > MAX_ITEMS) break;
                if (e.isDirectory()) continue;
                if (i++ == index) return lees(d.z, max);
            }
        }
        return null;
    }

    /** Lezen tot max bytes; null als er meer is. */
    static byte[] lees(InputStream in, long max) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 15];
        long n = 0; int r;
        while ((r = in.read(buf)) > 0) {
            n += r;
            if (n > max) return null;
            o.write(buf, 0, r);
        }
        return o.toByteArray();
    }
}
