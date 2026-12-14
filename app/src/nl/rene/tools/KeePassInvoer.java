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
import app.keemobile.kotpass.models.EntryValue;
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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
    /** Grenzen ruim genoeg voor de standaarden van KeePass, KeePassXC en KeePassDX (ook "1 seconde" op een pc). */
    static final long MAX_AES = 100_000_000L, MAX_ARGON_MEM = 1024L * 1024 * 1024, MAX_ARGON_WERK = 8L * 1024 * 1024 * 1024;
    static final int MAX_ARGON_I = 256, MAX_ARGON_P = 64, MAX_SLEUTEL = 4 * 1024 * 1024, MAX_ITEMS = 1500;
    private KeePassInvoer() {}

    /** Wat de kop zegt (geen geheimen): versie, compressie en sleutelafleiding, voor de controle en het logboek. */
    static final class Kop {
        int major, minor;
        boolean gzip;
        String kdf = "onbekend";
        String kdb = ""; // KeePass 1: AES of Twofish
        byte[] start; // KDBX 3: de eerste 32 bytes van de ontsleutelde inhoud
        String tekst() {
            return major == 0 ? "onbekend formaat" : major == 1 ? "KeePass 1 (.kdb), " + kdb + ", " + kdf
                    : "KDBX " + major + "." + minor + ", " + kdf;
        }
    }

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

    /** Een sleutelbestand mag elk soort bestand zijn (KeePass neemt dan de SHA-256); alleen de grootte is begrensd. */
    static byte[] sleutel(InputStream in) throws IOException {
        try { return readLimit(in, MAX_SLEUTEL); }
        catch (Ongeldig e) { throw new Ongeldig("sleutelbestand"); }
    }

    /**
     * Zoals KeePass: een bestand van 64 bytes is alleen een sleutel in hex als het echt hex is, anders telt de SHA-256
     * (Kotpass leest elk bestand van 64 bytes als hex). XML (versie 1 en 2), 32 bytes en de rest regelt Kotpass.
     */
    static byte[] sleutelData(byte[] file) throws Exception {
        if (file.length == 64) {
            byte[] uit = new byte[32];
            for (int i = 0; i < 64; i += 2) {
                int hi = Character.digit((char) (file[i] & 255), 16), lo = Character.digit((char) (file[i + 1] & 255), 16);
                if (hi < 0 || lo < 0) { Arrays.fill(uit, (byte) 0); return MessageDigest.getInstance("SHA-256").digest(file); }
                uit[i / 2] = (byte) (hi << 4 | lo);
            }
            return uit; // 32 bytes: Kotpass neemt ze zoals ze zijn
        }
        if (file.length == 32) return file;
        // Alleen UTF-8-XML gaat naar de DOM-parser van Kotpass: klein en zonder DOCTYPE/entiteiten (zoals checkXml).
        int i = file.length >= 3 && (file[0] & 255) == 239 && (file[1] & 255) == 187 && (file[2] & 255) == 191 ? 3 : 0;
        while (i < file.length && (file[i] == ' ' || file[i] == '\t' || file[i] == '\r' || file[i] == '\n')) i++;
        if (i < file.length && file[i] == '<') {
            if (file.length > 64 * 1024) throw new Ongeldig("sleutelbestand");
            for (int j = 0; j < file.length; j++)
                if (file[j] == 0 || (file[j] == '<' && j + 1 < file.length && file[j + 1] == '!')) throw new Ongeldig("sleutelbestand");
            return file;
        }
        // Al het andere (ook UTF-16): zelf de SHA-256, zoals Kotpass en KeePass; zo komt het nooit bij een XML-parser.
        return MessageDigest.getInstance("SHA-256").digest(file);
    }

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

    private static void kdf(byte[] dict, Kop kop) throws Ongeldig {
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
            aes(number(vals, types, "R", 5), kop);
            return;
        }
        if (!ARGON2D.equals(id) && !ARGON2ID.equals(id)) throw new Ongeldig("kdf");
        kop.kdf = ARGON2D.equals(id) ? "Argon2d" : "Argon2id";
        long m = number(vals, types, "M", 5), i = number(vals, types, "I", 5), p = number(vals, types, "P", 4), v = number(vals, types, "V", 4);
        kop.kdf += ", " + (m / (1024 * 1024)) + " MiB, " + i + " rondes, " + p + " sporen";
        long heapLimit = Math.min(MAX_ARGON_MEM, Runtime.getRuntime().maxMemory() / 2);
        if (p > MAX_ARGON_P || i > MAX_ARGON_I || m < p * 8192 || m % 1024 != 0 || m > heapLimit
                || m * i > MAX_ARGON_WERK || (v != 0x10 && v != 0x13) || vals.containsKey("K") || vals.containsKey("A"))
            throw new Ongeldig("kdf");
    }

    private static void aes(long rondes, Kop kop) throws Ongeldig {
        kop.kdf = "AES-KDF, " + String.format(Locale.ROOT, "%.1f mln rondes", rondes / 1e6);
        if (rondes <= 0 || rondes > MAX_AES) throw new Ongeldig("kdf");
    }

    private static String hex(byte[] b) {
        StringBuilder out = new StringBuilder();
        for (byte x : b) out.append(Character.forDigit((x >>> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return out.toString();
    }

    /** Leest alleen niet-geheime formaatvelden. De decoder controleert daarna de authenticiteit van de header. */
    static Kop header(byte[] raw) throws Ongeldig {
        Kop kop = new Kop();
        header(raw, kop);
        return kop;
    }

    static void header(byte[] raw, Kop kop) throws Ongeldig {
        if (raw.length < 85 || raw.length > MAX_FILE) throw new Ongeldig("grootte");
        ByteBuffer b = little(raw);
        if (b.getInt() != 0x9AA2D903) throw new Ongeldig("bestand");
        int soort = b.getInt();
        if (soort == KeePassKdb.SOORT) { KeePassKdb.kop(raw, kop); return; } // KeePass 1.x (.kdb)
        if (soort != 0xB54BFB67) throw new Ongeldig("bestand");
        int minor = b.getShort() & 0xFFFF, major = b.getShort() & 0xFFFF;
        kop.major = major; kop.minor = minor;
        if (major == 3 && minor <= 1) { header3(b, kop); return; }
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
                kop.gzip = compression == 1;
                return;
            }
            if (id == 3) {
                if (n != 4 || (compression = little(data).getInt()) < 0 || compression > 1) throw new Ongeldig("bestand");
            } else if (id == 11) { kdf(data, kop); key = true; }
        }
        throw new Ongeldig("bestand");
    }

    /** KDBX 3.x: velden met een lengte van 2 bytes, AES-KDF met een aantal rondes; de inhoud erna is in één stuk versleuteld. */
    private static void header3(ByteBuffer b, Kop kop) throws Ongeldig {
        Set<Integer> ids = new HashSet<>();
        int compression = -1;
        boolean rondes = false;
        while (b.remaining() >= 3 && b.position() < MAX_HEADER) {
            int id = b.get() & 255, n = b.getShort() & 0xFFFF;
            if (n > b.remaining() || b.position() + n > MAX_HEADER || !ids.add(id)) throw new Ongeldig("bestand");
            byte[] data = bytes(b, n);
            if (id == 0) {
                if (!rondes || compression < 0 || kop.start == null || b.remaining() < 16) throw new Ongeldig("bestand");
                kop.gzip = compression == 1;
                return;
            }
            if (id == 3) {
                if (n != 4 || (compression = little(data).getInt()) < 0 || compression > 1) throw new Ongeldig("bestand");
            } else if (id == 6) {
                if (n != 8) throw new Ongeldig("bestand");
                aes(little(data).getLong(), kop);
                rondes = true;
            } else if (id == 9) {
                if (n != 32) throw new Ongeldig("bestand");
                kop.start = data;
            }
        }
        throw new Ongeldig("bestand");
    }

    /** KDBX 3: na ontsleutelen eerst de startbytes, dan blokken (nummer, SHA-256, lengte, gegevens) tot een leeg blok. */
    static void checkV3(byte[] clear, Kop kop) throws IOException {
        if (clear.length < 32 || !MessageDigest.isEqual(Arrays.copyOf(clear, 32), kop.start)) throw new Ongeldig("wachtwoord");
        if (!kop.gzip) return; // de XML-grens van de parser geldt dan al
        ByteBuffer b = little(clear);
        b.position(32);
        byte[] samen = new byte[clear.length];
        int lengte = 0;
        try {
            for (int count = 0; ; count++) {
                if (b.remaining() < 40 || count > 1_000_000) throw new Ongeldig("bestand");
                b.position(b.position() + 36); // nummer en SHA-256; Kotpass controleert die
                int n = size(b, MAX_FILE);
                if (n == 0) break;
                b.get(samen, lengte, n);
                lengte += n;
            }
            checkGzip(samen, lengte);
        } finally { Arrays.fill(samen, (byte) 0); }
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

    private static void checkGzip(byte[] bytes, int lengte) throws IOException {
        byte[] b = new byte[8192];
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes, 0, lengte))) {
            int total = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                total += n;
                if (total > MAX_CLEAR) throw new Ongeldig("grootte");
            }
        } finally { Arrays.fill(b, (byte) 0); }
    }

    private static List<CipherProvider> ciphers(Kop kop) {
        List<CipherProvider> out = new ArrayList<>();
        for (BaseCiphers base : BaseCiphers.values()) {
            // Kotlin UInt maakt getIvLength gemangeld; de standaardcipher blijft verantwoordelijk voor decryptie.
            out.add((CipherProvider) Proxy.newProxyInstance(CipherProvider.class.getClassLoader(), new Class<?>[]{CipherProvider.class},
                    (proxy, method, args) -> {
                        try {
                            Object result = method.invoke(base, args);
                            // Kotpass 0.13 maakt bij KDBX 3 wel een fout voor verkeerde startbytes, maar gooit hem niet:
                            // checkV3 is dus de enige controle daarop.
                            if ("decrypt".equals(method.getName())) {
                                if (kop.major == 3) checkV3((byte[]) result, kop);
                                else if (kop.gzip) checkGzip((byte[]) result, ((byte[]) result).length);
                            }
                            return result;
                        } catch (InvocationTargetException e) {
                            // KDBX 3 met Twofish/ChaCha: een verkeerde sleutel geeft onleesbare versleutelde tekst.
                            if (kop.major == 3 && (e.getCause() instanceof CryptoError.InvalidKey
                                    || e.getCause() instanceof CryptoError.InvalidCipherText)) throw new Ongeldig("wachtwoord");
                            throw e.getCause();
                        }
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

    static List<WachtwoordLijst.Item> open(byte[] raw, char[] password) throws Exception { return open(raw, password, null, new Kop()); }

    /** Wachtwoord, sleutelbestand of allebei; een leeg wachtwoord met een sleutelbestand = alleen het sleutelbestand. */
    static List<WachtwoordLijst.Item> open(byte[] raw, char[] password, byte[] keyFile, Kop kop) throws Exception {
        header(raw, kop);
        List<WachtwoordLijst.Item> uit;
        if (kop.major == 1) uit = KeePassKdb.open(raw, password, keyFile, kop);
        else {
            List<String> paden = new ArrayList<>();
            uit = items(kdbx(raw, password, keyFile, kop, paden), paden);
        }
        Collections.sort(uit, (x, y) -> x.titel.toLowerCase(Locale.ROOT).compareTo(y.titel.toLowerCase(Locale.ROOT)));
        return uit;
    }

    private static String value(EntryValue value) { return value == null ? "" : value.getContent(); }

    private static List<WachtwoordLijst.Item> items(List<Entry> entries, List<String> paden) {
        ArrayList<WachtwoordLijst.Item> out = new ArrayList<>();
        for (int n = 0; n < entries.size(); n++) {
            Entry e = entries.get(n);
            String url = value(e.getFields().getUrl());
            WachtwoordLijst.Item i = new WachtwoordLijst.Item(value(e.getFields().getTitle()), value(e.getFields().getUserName()),
                    value(e.getFields().getPassword()), value(e.getFields().getNotes()),
                    url.isEmpty() ? Collections.<String>emptyList() : Collections.singletonList(url));
            i.bronId = e.getUuid().toString();
            java.util.Map<String, String> otp = new java.util.HashMap<>();
            for (String k : new String[]{"otp", "TimeOtp-Secret-Base32", "TimeOtp-Secret-Hex", "TimeOtp-Secret", "TimeOtp-Length",
                    "TimeOtp-Period", "TimeOtp-Algorithm", "TOTP Seed", "TOTP Settings"}) {
                EntryValue v = e.getFields().get(k);
                if (v != null) otp.put(k, v.getContent());
            }
            i.totp = Totp.uitKeePass(otp);
            i.map = paden.get(n);
            out.add(i);
        }
        return out;
    }

    /** KDBX 3.1, 4 en 4.1 via Kotpass. */
    /** Het pad van een groep onder de bovenste (die heet naar de database en telt niet als map). */
    static String pad(String ouder, String naam) {
        // Dieper of langer dan een map in de kluis kan zijn: blijft in de map erboven (zo groeit het pad nooit onbegrensd).
        if (ouder.length() >= WachtwoordKluis.MAX_MAP || (ouder.isEmpty() ? 0 : ouder.split("/", -1).length) >= WachtwoordKluis.MAX_DIEPTE) return ouder;
        String n = naam == null ? "" : naam.replace('/', '-').trim();
        if (n.length() > WachtwoordKluis.MAX_NAAM) n = n.substring(0, WachtwoordKluis.MAX_NAAM).trim();
        if (n.isEmpty()) n = "-";
        return ouder.isEmpty() ? n : ouder + "/" + n;
    }

    /** Items en, op dezelfde plek in {@code paden}, de map (groepen) waarin ze staan. */
    private static List<Entry> kdbx(byte[] raw, char[] password, byte[] keyFile, Kop kop, List<String> paden) throws Exception {
        if (password.length == 0 && keyFile == null) throw new Ongeldig("wachtwoord");
        ByteBuffer utf8 = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(password));
        byte[] clear = new byte[utf8.remaining()];
        byte[] sleutel = null;
        try {
            utf8.get(clear);
            Credentials creds;
            try {
                if (keyFile != null) sleutel = sleutelData(keyFile);
                if (keyFile == null) creds = Credentials.Companion.from(EncryptedValue.Companion.fromBinary(clear, new SecureRandom()));
                else if (clear.length == 0) creds = Credentials.Companion.from(sleutel);
                else creds = Credentials.Companion.from(EncryptedValue.Companion.fromBinary(clear, new SecureRandom()), sleutel);
            } catch (Exception e) { throw new Ongeldig("sleutelbestand"); }
            DatabaseContent db = DecoderKt.decode(KeePassDatabase.Companion, new ByteArrayInputStream(raw), creds, true,
                    new Parser(), ciphers(kop), BaseKdfProvider.INSTANCE, "").getContent();
            ArrayList<Entry> found = new ArrayList<>();
            ArrayDeque<Group> groups = new ArrayDeque<>();
            ArrayDeque<String> waar = new ArrayDeque<>();
            UUID recycle = db.getMeta().getRecycleBinUuid();
            groups.add(db.getGroup());
            waar.add("");
            boolean wortel = true;
            while (!groups.isEmpty()) {
                Group group = groups.removeFirst();
                String hier = waar.removeFirst();
                if (group.getUuid().equals(recycle)) continue;
                if (group.getEntries().size() > MAX_ITEMS - found.size()) throw new Ongeldig("grootte");
                found.addAll(group.getEntries());
                for (int n = 0; n < group.getEntries().size(); n++) paden.add(hier);
                for (Group g : group.getGroups()) { groups.add(g); waar.add(wortel ? pad("", g.getName()) : pad(hier, g.getName())); }
                wortel = false;
            }
            return found;
        } catch (Exception e) {
            if (e instanceof CryptoError.InvalidKey || e.getCause() instanceof CryptoError.InvalidKey) throw new Ongeldig("wachtwoord");
            if (e.getCause() instanceof Ongeldig) throw (Ongeldig) e.getCause();
            throw e;
        }
        finally {
            if (utf8.hasArray()) Arrays.fill(utf8.array(), (byte) 0);
            Arrays.fill(clear, (byte) 0);
            if (sleutel != null && sleutel != keyFile) Arrays.fill(sleutel, (byte) 0);
        }
    }
}
