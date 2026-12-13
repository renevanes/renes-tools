package nl.rene.tools;

import app.keemobile.kotpass.cryptography.EncryptedValue;
import app.keemobile.kotpass.cryptography.format.BaseCiphers;
import app.keemobile.kotpass.cryptography.format.BaseKdfProvider;
import app.keemobile.kotpass.cryptography.format.CipherProvider;
import app.keemobile.kotpass.database.Credentials;
import app.keemobile.kotpass.database.DecoderKt;
import app.keemobile.kotpass.database.KeePassDatabase;
import app.keemobile.kotpass.errors.CryptoError;
import app.keemobile.kotpass.models.DatabaseContent;
import app.keemobile.kotpass.models.Entry;
import app.keemobile.kotpass.models.Group;
import app.keemobile.kotpass.models.Meta;
import app.keemobile.kotpass.models.XmlContext;
import app.keemobile.kotpass.xml.DefaultXmlContentParser;
import app.keemobile.kotpass.xml.XmlContentParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import javax.xml.parsers.SAXParserFactory;
import kotlin.jvm.functions.Function1;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Offline, alleen lezen. Kotpass doet alle cryptografie, wij beperken de invoer vóór dure/verrijkende bewerkingen. */
final class KeePassInvoer {
    static final int MAX_FILE = KeePassBestand.MAX;
    private static final int MAX_CLEAR = 12 * 1024 * 1024, MAX_HEADER = 16 * 1024, MAX_XML = 8 * 1024 * 1024;
    private static final String AES = "c9d9f39a628a4460bf740d08c18a4fea";
    private static final String ARGON2D = "ef636ddf8c29444b91f7a9a403e30a0c";
    private static final String ARGON2ID = "9e298b1956db4773b23dfc3ec6f0a1e6";
    private KeePassInvoer() {}

    static final class Ongeldig extends IOException {
        final String reden;
        Ongeldig(String reden) { super(reden); this.reden = reden; }
    }

    private static byte[] readLimit(InputStream in, int max) throws IOException {
        if (in == null) throw new Ongeldig("bestand");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        try {
            for (int n; (n = in.read(b)) != -1; ) {
                if (n == 0) throw new Ongeldig("bestand");
                if (n > max - out.size()) throw new Ongeldig("grootte");
                out.write(b, 0, n);
            }
            return out.toByteArray();
        } finally { Arrays.fill(b, (byte) 0); }
    }

    static byte[] bestand(InputStream in) throws IOException { return readLimit(in, MAX_FILE); }

    private static int size(ByteBuffer b, int max) throws Ongeldig {
        if (b.remaining() < 4) throw new Ongeldig("bestand");
        int n = b.getInt();
        if (n < 0 || n > max || n > b.remaining()) throw new Ongeldig("bestand");
        return n;
    }

    private static byte[] bytes(ByteBuffer b, int n) {
        byte[] x = new byte[n];
        b.get(x);
        return x;
    }

    private static ByteBuffer little(byte[] b) {
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static long number(Map<String, byte[]> vals, Map<String, Integer> types, String name, int type) throws Ongeldig {
        byte[] value = vals.get(name);
        if (!Integer.valueOf(type).equals(types.get(name)) || value == null || value.length != (type == 4 ? 4 : 8))
            throw new Ongeldig("bestand");
        ByteBuffer b = little(value);
        long n = type == 4 ? b.getInt() & 0xFFFFFFFFL : b.getLong();
        if (n <= 0) throw new Ongeldig("kdf");
        return n;
    }

    private static void kdf(byte[] dict) throws Ongeldig {
        ByteBuffer b = little(dict);
        if (b.remaining() < 3 || (b.getShort() & 0xFFFF) != 0x0100) throw new Ongeldig("bestand");
        Map<String, byte[]> vals = new HashMap<>();
        Map<String, Integer> types = new HashMap<>();
        boolean end = false;
        while (b.hasRemaining() && vals.size() < 32) {
            int type = b.get() & 255;
            if (type == 0) { end = !b.hasRemaining(); break; }
            String name = new String(bytes(b, size(b, 30)), StandardCharsets.US_ASCII);
            if (!name.matches("[A-Za-z$][A-Za-z0-9$]*") || vals.containsKey(name)) throw new Ongeldig("bestand");
            types.put(name, type);
            vals.put(name, bytes(b, size(b, 4096)));
        }
        byte[] uuid = vals.get("$UUID"), salt = vals.get("S");
        if (!end || uuid == null || uuid.length != 16 || salt == null || salt.length != 32
                || !Integer.valueOf(0x42).equals(types.get("$UUID")) || !Integer.valueOf(0x42).equals(types.get("S"))) throw new Ongeldig("bestand");
        String id = hex(uuid);
        if (AES.equals(id)) {
            if (number(vals, types, "R", 5) > 10_000_000L) throw new Ongeldig("kdf");
            return;
        }
        if (!ARGON2D.equals(id) && !ARGON2ID.equals(id)) throw new Ongeldig("kdf");
        long m = number(vals, types, "M", 5), i = number(vals, types, "I", 5), p = number(vals, types, "P", 4), v = number(vals, types, "V", 4);
        long heapLimit = Math.min(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 4);
        if (p > 8 || i > 24 || m < p * 8192 || m % 1024 != 0 || m > heapLimit
                || m * i > 768L * 1024 * 1024 || (v != 0x10 && v != 0x13) || vals.containsKey("K") || vals.containsKey("A"))
            throw new Ongeldig("kdf");
    }

    private static String hex(byte[] b) {
        StringBuilder out = new StringBuilder();
        for (byte x : b) out.append(Character.forDigit((x >>> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return out.toString();
    }

    /** Leest alleen niet-geheime formaatvelden. De decoder controleert daarna de authenticiteit van de header. */
    static boolean header(byte[] raw) throws Ongeldig {
        if (raw.length < 85 || raw.length > MAX_FILE) throw new Ongeldig("grootte");
        ByteBuffer b = little(raw);
        if (b.getInt() != 0x9AA2D903 || b.getInt() != 0xB54BFB67) throw new Ongeldig("bestand");
        int minor = b.getShort() & 0xFFFF, major = b.getShort() & 0xFFFF;
        if (major != 4 || minor > 1) throw new Ongeldig("versie");
        Set<Integer> ids = new HashSet<>();
        int compression = -1;
        boolean key = false;
        while (b.hasRemaining() && b.position() < MAX_HEADER) {
            int id = b.get() & 255, n = size(b, MAX_HEADER);
            if (b.position() + n > MAX_HEADER || !ids.add(id)) throw new Ongeldig("bestand");
            byte[] data = bytes(b, n);
            if (id == 0) {
                if (!key || compression < 0 || b.remaining() < 64 || n != 4
                        || !Arrays.equals(data, new byte[]{13, 10, 13, 10})) throw new Ongeldig("bestand");
                b.position(b.position() + 64); // SHA-256 en HMAC van de header
                controleerBlokken(b);
                return compression == 1;
            }
            if (id == 3) {
                if (n != 4 || (compression = little(data).getInt()) < 0 || compression > 1) throw new Ongeldig("bestand");
            } else if (id == 11) { kdf(data); key = true; }
        }
        throw new Ongeldig("bestand");
    }

    private static void controleerBlokken(ByteBuffer b) throws Ongeldig {
        for (int count = 0; count <= 256; count++) {
            if (b.remaining() < 36) break;
            b.position(b.position() + 32); // Kotpass verifieert de gegevensblokken
            int n = size(b, MAX_FILE);
            if (n == 0) {
                if (!b.hasRemaining() && count > 0) return;
                break;
            }
            b.position(b.position() + n);
        }
        throw new Ongeldig("bestand");
    }

    private static void checkGzip(byte[] bytes) throws IOException {
        byte[] b = new byte[8192];
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            int total = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                total += n;
                if (total > MAX_CLEAR) throw new Ongeldig("grootte");
            }
        } finally { Arrays.fill(b, (byte) 0); }
    }

    private static List<CipherProvider> ciphers(boolean gzip) {
        List<CipherProvider> out = new ArrayList<>();
        for (BaseCiphers base : BaseCiphers.values()) {
            // Kotlin UInt maakt getIvLength gemangeld; de standaardcipher blijft verantwoordelijk voor decryptie.
            out.add((CipherProvider) Proxy.newProxyInstance(CipherProvider.class.getClassLoader(), new Class<?>[]{CipherProvider.class},
                    (proxy, method, args) -> {
                        try {
                            Object result = method.invoke(base, args);
                            if ("decrypt".equals(method.getName()) && gzip) checkGzip((byte[]) result);
                            return result;
                        } catch (InvocationTargetException e) { throw e.getCause(); }
                    }));
        }
        return out;
    }

    static final class XmlGrens extends DefaultHandler {
        private int depth, nodes;
        @Override public void startElement(String uri, String local, String qname, Attributes attrs) throws SAXException {
            if (++depth > 48 || ++nodes > 70_000 || attrs.getLength() > 32) throw new SAXException();
        }
        @Override public void endElement(String uri, String local, String qname) { depth--; }
        @Override public InputSource resolveEntity(String pub, String sys) throws SAXException { throw new SAXException(); }
        @Override public void error(org.xml.sax.SAXParseException e) throws SAXException { throw new SAXException(); }
        @Override public void fatalError(org.xml.sax.SAXParseException e) throws SAXException { throw new SAXException(); }
    }

    static void checkXml(byte[] bytes) throws Exception {
        // KeePass schrijft UTF-8. Geen externe entiteiten, DTD's of andere encoding toestaan in de standaard DOM-parser.
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == 0 || (bytes[i] == '<' && i + 1 < bytes.length && bytes[i + 1] == '!')) throw new Ongeldig("xml");
        }
        int start = bytes.length >= 3 && (bytes[0] & 255) == 239 && (bytes[1] & 255) == 187 && (bytes[2] & 255) == 191 ? 3 : 0;
        String begin = new String(bytes, start, Math.min(bytes.length - start, 256), StandardCharsets.US_ASCII);
        if (begin.startsWith("<?xml")) {
            int end = begin.indexOf("?>");
            if (end < 0 || !begin.substring(0, end).matches("(?i)<\\?xml\\s+version\\s*=\\s*(['\"])1\\.0\\1"
                    + "(\\s+encoding\\s*=\\s*(['\"])UTF-8\\3)?(\\s+standalone\\s*=\\s*(['\"])(yes|no)\\5)?\\s*"))
                throw new Ongeldig("xml");
        }
        try (InputStreamReader r = new InputStreamReader(new ByteArrayInputStream(bytes, start, bytes.length - start), StandardCharsets.UTF_8.newDecoder())) {
            SAXParserFactory.newInstance().newSAXParser().parse(new InputSource(r), new XmlGrens());
        }
    }

    static final class Parser implements XmlContentParser {
        @Override public DatabaseContent unmarshalContent(byte[] bytes, Function1<? super Meta, XmlContext.Decode> context) {
            try {
                if (bytes.length > MAX_XML) throw new Ongeldig("grootte");
                checkXml(bytes);
                return DefaultXmlContentParser.INSTANCE.unmarshalContent(bytes, context);
            } catch (Exception e) { throw new IllegalArgumentException(); }
        }

        @Override public DatabaseContent unmarshalContent(InputStream in, Function1<? super Meta, XmlContext.Decode> context) {
            byte[] bytes = null;
            try { bytes = readLimit(in, MAX_XML); return unmarshalContent(bytes, context); }
            catch (Exception e) { throw new IllegalArgumentException(); }
            finally { if (bytes != null) Arrays.fill(bytes, (byte) 0); }
        }

        @Override public String marshalContent(XmlContext.Encode context, DatabaseContent content, boolean pretty) {
            throw new UnsupportedOperationException();
        }
    }

    static List<Entry> open(byte[] raw, char[] password) throws Exception {
        boolean zipped = header(raw);
        ByteBuffer utf8 = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(password));
        byte[] clear = new byte[utf8.remaining()];
        try {
            utf8.get(clear);
            Credentials creds = Credentials.Companion.from(EncryptedValue.Companion.fromBinary(clear, new SecureRandom()));
            DatabaseContent db = DecoderKt.decode(KeePassDatabase.Companion, new ByteArrayInputStream(raw), creds, true,
                    new Parser(), ciphers(zipped), BaseKdfProvider.INSTANCE, "").getContent();
            ArrayList<Entry> found = new ArrayList<>();
            ArrayDeque<Group> groups = new ArrayDeque<>();
            UUID recycle = db.getMeta().getRecycleBinUuid();
            groups.add(db.getGroup());
            while (!groups.isEmpty()) {
                Group group = groups.removeFirst();
                if (group.getUuid().equals(recycle)) continue;
                if (group.getEntries().size() > 1500 - found.size()) throw new Ongeldig("grootte");
                found.addAll(group.getEntries());
                groups.addAll(group.getGroups());
            }
            return found;
        } catch (Exception e) {
            if (e instanceof CryptoError.InvalidKey) throw new Ongeldig("wachtwoord");
            if (e.getCause() instanceof Ongeldig) throw (Ongeldig) e.getCause();
            throw e;
        }
        finally {
            if (utf8.hasArray()) Arrays.fill(utf8.array(), (byte) 0);
            Arrays.fill(clear, (byte) 0);
        }
    }
}
