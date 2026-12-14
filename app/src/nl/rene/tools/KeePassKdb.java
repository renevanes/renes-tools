package nl.rene.tools;

import app.keemobile.kotpass.cryptography.format.TwofishCipher;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * KeePass 1.x (.kdb) lezen, alleen lezen (wens van Rene, 14-12-2026: zijn kluis is een .kdb).
 * Kop van 124 bytes, sleutel = SHA-256(hoofdzaad + AES-KDF(ruwe sleutel)), inhoud AES-256-CBC of Twofish-CBC,
 * gecontroleerd met de SHA-256 in de kop; daarna groepen en items als velden (soort, lengte, data).
 * Zoals KeePass en KeePassXC: het wachtwoord als Windows-1252, en (oudere KeePassX) Latin-1 of UTF-8.
 */
final class KeePassKdb {
    static final int SOORT = 0xB54BFB65, KOP = 124;
    private static final int AES = 2, TWOFISH = 8, VERSIE = 0x00030000, VERSIE_MASKER = 0xFFFFFF00;
    /** Hooguit zoveel groepen en items in het bestand (de lijst zelf heeft de grens van {@link KeePassInvoer#MAX_ITEMS}). */
    private static final int MAX_GROEPEN = 10_000, MAX_REGELS = 20_000;
    private KeePassKdb() {}

    /** Leest de kop in {@code kop} (alleen soort, versleuteling en rondes; geen geheimen). */
    static void kop(byte[] raw, KeePassInvoer.Kop kop) throws KeePassInvoer.Ongeldig {
        if (raw.length < KOP + 16 || (raw.length - KOP) % 16 != 0) throw new KeePassInvoer.Ongeldig("bestand");
        ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        b.position(8);
        int vlaggen = b.getInt(), versie = b.getInt();
        if ((versie & VERSIE_MASKER) != VERSIE) throw new KeePassInvoer.Ongeldig("versie");
        kop.major = 1; kop.minor = 0;
        kop.kdb = (vlaggen & AES) != 0 ? "AES" : (vlaggen & TWOFISH) != 0 ? "Twofish" : "";
        if (kop.kdb.isEmpty()) throw new KeePassInvoer.Ongeldig("versleuteling");
        long rondes = b.getInt(120) & 0xFFFFFFFFL;
        kop.kdf = "AES-KDF, " + (rondes < 1_000_000 ? rondes + " rondes" : String.format(Locale.ROOT, "%.1f mln rondes", rondes / 1e6));
        if (rondes > KeePassInvoer.MAX_AES) throw new KeePassInvoer.Ongeldig("kdf");
    }

    /** Ontgrendelt en geeft de items; een verkeerd wachtwoord of sleutelbestand = reden "wachtwoord". */
    static List<WachtwoordLijst.Item> open(byte[] raw, char[] wachtwoord, byte[] sleutelbestand, KeePassInvoer.Kop kop) throws Exception {
        kop(raw, kop);
        if (wachtwoord.length == 0 && sleutelbestand == null) throw new KeePassInvoer.Ongeldig("wachtwoord");
        byte[] bestandSleutel = null;
        if (sleutelbestand != null) {
            try { bestandSleutel = sleutel(sleutelbestand); }
            catch (Exception e) { throw new KeePassInvoer.Ongeldig("sleutelbestand"); }
        }
        List<byte[]> pogingen = new ArrayList<>();
        try {
            if (wachtwoord.length == 0) pogingen.add(new byte[0]);
            else for (Charset cs : new Charset[]{Charset.forName("windows-1252"), StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8}) {
                byte[] p = codeer(wachtwoord, cs);
                boolean al = false;
                for (byte[] q : pogingen) al |= Arrays.equals(p, q);
                if (al) Arrays.fill(p, (byte) 0); else pogingen.add(p);
            }
            byte[] inhoud = null;
            for (byte[] p : pogingen) {
                inhoud = ontsleutel(raw, p, bestandSleutel, kop.kdb);
                if (inhoud != null) break;
            }
            if (inhoud == null) throw new KeePassInvoer.Ongeldig("wachtwoord");
            try { return lees(inhoud, raw); }
            finally { Arrays.fill(inhoud, (byte) 0); }
        } finally {
            for (byte[] p : pogingen) Arrays.fill(p, (byte) 0);
            if (bestandSleutel != null) Arrays.fill(bestandSleutel, (byte) 0);
        }
    }

    /** Onvertaalbare tekens worden '?', zoals bij KeePass zelf. */
    private static byte[] codeer(char[] w, Charset cs) throws Exception {
        CharsetEncoder enc = cs.newEncoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        ByteBuffer bb = enc.encode(CharBuffer.wrap(w));
        byte[] uit = new byte[bb.remaining()];
        bb.get(uit);
        if (bb.hasArray()) Arrays.fill(bb.array(), (byte) 0);
        return uit;
    }

    /** Sleutelbestand van KeePass 1: 32 bytes as-is, 64 hextekens, anders de SHA-256 van het hele bestand (geen XML). */
    static byte[] sleutel(byte[] f) throws Exception {
        if (f.length == 0) throw new KeePassInvoer.Ongeldig("sleutelbestand");
        if (f.length == 32) return f.clone();
        if (f.length == 64) {
            byte[] uit = new byte[32];
            boolean hex = true;
            for (int i = 0; i < 64 && hex; i++) hex = Character.digit(f[i], 16) >= 0;
            if (hex) {
                for (int i = 0; i < 32; i++) uit[i] = (byte) (Character.digit(f[2 * i], 16) << 4 | Character.digit(f[2 * i + 1], 16));
                return uit;
            }
        }
        return MessageDigest.getInstance("SHA-256").digest(f);
    }

    /** Geeft de ontsleutelde inhoud, of null als de sleutel niet past. */
    private static byte[] ontsleutel(byte[] raw, byte[] wachtwoord, byte[] bestand, String cipher) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] ruw;
        if (bestand == null) ruw = sha.digest(wachtwoord);
        else if (wachtwoord.length == 0) ruw = bestand.clone();
        else {
            byte[] h = sha.digest(wachtwoord);
            sha.update(h); sha.update(bestand);
            ruw = sha.digest();
            Arrays.fill(h, (byte) 0);
        }
        byte[] sleutel = null, uit = null;
        try {
            Cipher ecb = Cipher.getInstance("AES/ECB/NoPadding");
            ecb.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(raw, 88, 32, "AES"));
            long rondes = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt(120) & 0xFFFFFFFFL;
            byte[] a = ruw, b = new byte[32];
            try {
                for (long i = 0; i < rondes; i++) { ecb.update(a, 0, 32, b, 0); byte[] w = a; a = b; b = w; }
                System.arraycopy(a, 0, ruw, 0, 32);
            } finally { Arrays.fill(a == ruw ? b : a, (byte) 0); }
            byte[] t = sha.digest(ruw);
            sha.update(raw, 16, 16); sha.update(t);
            sleutel = sha.digest();
            Arrays.fill(t, (byte) 0);
            byte[] iv = Arrays.copyOfRange(raw, 32, 48);
            if ("Twofish".equals(cipher)) {
                try { uit = TwofishCipher.INSTANCE.decrypt(sleutel, iv, Arrays.copyOfRange(raw, KOP, raw.length)); }
                catch (Exception e) { return null; }
            } else {
                Cipher cbc = Cipher.getInstance("AES/CBC/PKCS5Padding");
                cbc.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sleutel, "AES"), new IvParameterSpec(iv));
                try { uit = cbc.doFinal(raw, KOP, raw.length - KOP); }
                catch (javax.crypto.BadPaddingException | javax.crypto.IllegalBlockSizeException e) { return null; }
            }
            if (MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(uit), Arrays.copyOfRange(raw, 56, 88))) {
                byte[] goed = uit; uit = null;
                return goed;
            }
            return null;
        } finally {
            Arrays.fill(ruw, (byte) 0);
            if (sleutel != null) Arrays.fill(sleutel, (byte) 0);
            if (uit != null) Arrays.fill(uit, (byte) 0);
        }
    }

    /** Zuiver: groepen en items uit de ontsleutelde inhoud. Meta-items van KeePass en de groep Backup tellen niet. */
    static List<WachtwoordLijst.Item> lees(byte[] inhoud, byte[] kop) throws KeePassInvoer.Ongeldig {
        ByteBuffer k = ByteBuffer.wrap(kop).order(ByteOrder.LITTLE_ENDIAN);
        long groepen = k.getInt(48) & 0xFFFFFFFFL, regels = k.getInt(52) & 0xFFFFFFFFL;
        if (groepen > MAX_GROEPEN || regels > MAX_REGELS) throw new KeePassInvoer.Ongeldig("grootte");
        ByteBuffer b = ByteBuffer.wrap(inhoud).order(ByteOrder.LITTLE_ENDIAN);
        Set<Integer> backup = new HashSet<>();
        java.util.Map<Integer, String> paden = new java.util.HashMap<>();
        List<String> stapel = new ArrayList<>();
        int backupNiveau = -1;
        for (long g = 0; g < groepen; g++) {
            int id = -1, niveau = 0;
            String naam = "";
            boolean heeftId = false;
            for (;;) {
                int soort = veldSoort(b), n = veldLengte(b);
                if (soort == 0xFFFF) { b.position(b.position() + n); break; }
                if (soort == 1 && n == 4) { id = b.getInt(b.position()); heeftId = true; }
                else if (soort == 2) naam = tekst(b, n);
                else if (soort == 8 && n == 2) niveau = b.getShort(b.position()) & 0xFFFF;
                b.position(b.position() + n);
            }
            if (!heeftId) throw new KeePassInvoer.Ongeldig("bestand");
            // De groep Backup bovenin is de prullenbak van KeePass 1, met alles wat eronder hangt.
            if (backupNiveau >= 0 && niveau <= backupNiveau) backupNiveau = -1;
            if (backupNiveau < 0 && niveau == 0 && "Backup".equals(naam)) backupNiveau = 0;
            if (backupNiveau >= 0) backup.add(id);
            // Groepen staan op volgorde in de boom: een groep hangt onder de laatste groep met een niveau lager.
            int nv = Math.min(niveau, stapel.size());
            while (stapel.size() > nv) stapel.remove(stapel.size() - 1);
            stapel.add(KeePassInvoer.pad(stapel.isEmpty() ? "" : stapel.get(stapel.size() - 1), naam));
            paden.put(id, stapel.get(stapel.size() - 1));
        }
        List<WachtwoordLijst.Item> uit = new ArrayList<>();
        for (long r = 0; r < regels; r++) {
            String titel = "", url = "", gebruiker = "", wachtwoord = "", notitie = "", bijlage = "", uuid = "";
            int groep = 0;
            boolean heeftUuid = false, heeftGroep = false;
            for (;;) {
                int soort = veldSoort(b), n = veldLengte(b);
                if (soort == 0xFFFF) { b.position(b.position() + n); break; }
                switch (soort) {
                    case 1:
                        heeftUuid = n == 16;
                        if (heeftUuid) {
                            StringBuilder hex = new StringBuilder(32);
                            for (int i = 0; i < 16; i++) hex.append(String.format(java.util.Locale.ROOT, "%02x", b.get(b.position() + i) & 255));
                            uuid = hex.toString();
                        }
                        break;
                    case 2: if (n == 4) { groep = b.getInt(b.position()); heeftGroep = true; } break;
                    case 4: titel = tekst(b, n); break;
                    case 5: url = tekst(b, n); break;
                    case 6: gebruiker = tekst(b, n); break;
                    case 7: wachtwoord = tekst(b, n); break;
                    case 8: notitie = tekst(b, n); break;
                    case 13: bijlage = tekst(b, n); break;
                    default: break; // pictogram, tijden, bijlage-inhoud: niet nodig
                }
                b.position(b.position() + n);
            }
            if (!heeftUuid || !heeftGroep) throw new KeePassInvoer.Ongeldig("bestand");
            boolean meta = "bin-stream".equals(bijlage) && "Meta-Info".equals(titel) && "SYSTEM".equals(gebruiker) && "$".equals(url);
            if (meta || backup.contains(groep)) continue;
            if (uit.size() >= KeePassInvoer.MAX_ITEMS) throw new KeePassInvoer.Ongeldig("grootte");
            WachtwoordLijst.Item item = new WachtwoordLijst.Item(titel, gebruiker, wachtwoord, notitie,
                    url.isEmpty() ? java.util.Collections.<String>emptyList() : java.util.Collections.singletonList(url));
            item.bronId = uuid;
            String m = paden.get(groep);
            item.map = m == null ? "" : m;
            uit.add(item);
        }
        return uit;
    }

    private static int veldSoort(ByteBuffer b) throws KeePassInvoer.Ongeldig {
        if (b.remaining() < 6) throw new KeePassInvoer.Ongeldig("bestand");
        return b.getShort() & 0xFFFF;
    }

    private static int veldLengte(ByteBuffer b) throws KeePassInvoer.Ongeldig {
        int n = b.getInt();
        if (n < 0 || n > b.remaining()) throw new KeePassInvoer.Ongeldig("bestand");
        return n;
    }

    /** Tekst tot de eerste nul, als UTF-8 (zoals KeePass 1 hem opslaat). */
    private static String tekst(ByteBuffer b, int n) {
        int start = b.position(), eind = start;
        while (eind < start + n && b.get(eind) != 0) eind++;
        return new String(b.array(), start, eind - start, StandardCharsets.UTF_8);
    }
}
