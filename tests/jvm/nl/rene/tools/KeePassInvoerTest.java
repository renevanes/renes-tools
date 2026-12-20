package nl.rene.tools;

import nl.rene.kern.Logboek;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Alleen fictieve KeePass-kluizen: import, authenticatie en teruglezen uit het versleutelde back-upformaat. */
public class KeePassInvoerTest {
    interface Actie { void run() throws Exception; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static void weigert(Actie werk) throws Exception {
        try { werk.run(); throw new AssertionError("Had de invoer moeten weigeren"); }
        catch (Exception expected) { }
    }
    static byte[] testFile(String name) throws Exception {
        return Files.readAllBytes(new File("tests/keepass", name + ".kdbx").toPath());
    }
    static byte[] kdb(String name) throws Exception {
        return Files.readAllBytes(new File("tests/keepass", "kdb_" + name + ".kdb").toPath());
    }
    static byte[] kdbSleutel(String name) throws Exception {
        return Files.readAllBytes(new File("tests/keepass", "kdb_" + name + ".key").toPath());
    }
    static String reden(Actie werk) throws Exception {
        try { werk.run(); }
        catch (KeePassInvoer.Ongeldig e) { return e.reden; }
        throw new AssertionError("Had de invoer moeten weigeren");
    }
    /** Begin van de gegevens van een veld in een KDBX 3-kop (id 1 byte, lengte 2 bytes). */
    static int veld3(byte[] raw, int id) {
        int p = 12;
        while (p + 3 <= raw.length) {
            int n = (raw[p + 1] & 255) | (raw[p + 2] & 255) << 8;
            if ((raw[p] & 255) == id) return p + 3;
            p += 3 + n;
        }
        throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        byte[] file = testFile("groups_and_entries");
        java.util.List<WachtwoordLijst.Item> ge = KeePassInvoer.open(file, new char[]{'1'});
        check(ge.size() == 3);
        // Groepen worden mappen (de bovenste groep is de database zelf en telt niet).
        java.util.Map<String, String> mapVan = new java.util.HashMap<>();
        for (WachtwoordLijst.Item i : ge) mapVan.put(i.titel, i.map);
        check(mapVan.get("Entry 1").isEmpty() && mapVan.get("Entry 2").equals("Group 2") && mapVan.get("Entry 3").equals("Group 2/Group 3"));
        check(KeePassInvoer.open(testFile("ver4_argon2"), new char[]{'1'}).isEmpty());
        weigert(() -> KeePassInvoer.open(file, new char[]{'2'}));
        // KDBX 3.1 (oudere KeePass) met wachtwoord, sleutelbestand of allebei; KDBX 4 zoals KeePassXC (64 MiB, 14 rondes) met XML-sleutelbestand.
        check(KeePassInvoer.open(testFile("ver3_aes"), new char[]{'1'}).isEmpty());
        KeePassInvoer.Kop kop3 = new KeePassInvoer.Kop();
        check(KeePassInvoer.open(testFile("v3_wachtwoord"), new char[]{'1'}, null, kop3).size() == 1);
        check(kop3.tekst().equals("KDBX 3.1, AES-KDF, 0.3 mln rondes"));
        byte[] sleutel = Files.readAllBytes(new File("tests/keepass/sleutelbestand.key").toPath());
        check(KeePassInvoer.open(testFile("v3_sleutelbestand"), new char[]{'1'}, sleutel, new KeePassInvoer.Kop()).size() == 1);
        check(KeePassInvoer.open(testFile("v3_alleen_sleutel"), new char[0], sleutel, new KeePassInvoer.Kop()).size() == 1);
        check(reden(() -> KeePassInvoer.open(testFile("v3_sleutelbestand"), new char[]{'1'})).equals("wachtwoord"));
        check(reden(() -> KeePassInvoer.open(testFile("v3_wachtwoord"), new char[]{'2'})).equals("wachtwoord"));
        check(reden(() -> KeePassInvoer.open(testFile("v3_alleen_sleutel"), new char[0], null, new KeePassInvoer.Kop())).equals("wachtwoord"));
        byte[] sleutel2 = Files.readAllBytes(new File("tests/keepass/sleutelbestand2.keyx").toPath());
        KeePassInvoer.Kop kop4 = new KeePassInvoer.Kop();
        check(KeePassInvoer.open(testFile("v4_sleutel"), new char[]{'1'}, sleutel2, kop4).size() == 1);
        check(kop4.tekst().startsWith("KDBX 4.") && kop4.tekst().contains("Argon2d, 64 MiB, 14 rondes"));
        check(reden(() -> KeePassInvoer.open(testFile("v4_sleutel"), new char[]{'1'}, sleutel, new KeePassInvoer.Kop())).equals("wachtwoord"));
        check(reden(() -> KeePassInvoer.sleutel(new ByteArrayInputStream(new byte[KeePassInvoer.MAX_SLEUTEL + 1]))).equals("sleutelbestand"));
        // KDBX 3 na ontsleutelen: verkeerde startbytes = verkeerde sleutel, een gzip-bom wordt vóór het uitpakken geweigerd.
        KeePassInvoer.Kop k3 = new KeePassInvoer.Kop();
        k3.major = 3; k3.gzip = true; k3.start = new byte[32];
        byte[] anders = new byte[80];
        anders[0] = 1;
        check(reden(() -> KeePassInvoer.checkV3(anders, k3)).equals("wachtwoord"));
        java.io.ByteArrayOutputStream gz = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream z = new java.util.zip.GZIPOutputStream(gz)) { z.write(new byte[13 * 1024 * 1024]); }
        byte[] bom = gz.toByteArray();
        java.nio.ByteBuffer blok = java.nio.ByteBuffer.allocate(32 + 40 + bom.length + 40).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        blok.position(32 + 36); blok.putInt(bom.length).put(bom).position(blok.position() + 36); blok.putInt(0);
        check(reden(() -> KeePassInvoer.checkV3(blok.array(), k3)).equals("grootte"));
        // Sleutelbestand: 64 tekens hex = de sleutel zelf; XML alleen zonder DOCTYPE (geen entiteiten naar de DOM-parser).
        byte[] hex = new byte[64];
        Arrays.fill(hex, (byte) 'a');
        byte[] uitHex = KeePassInvoer.sleutelData(hex);
        check(uitHex.length == 32 && (uitHex[0] & 255) == 0xaa);
        check(KeePassInvoer.sleutelData(sleutel).length == 32 && !Arrays.equals(KeePassInvoer.sleutelData(sleutel), Arrays.copyOf(sleutel, 32)));
        byte[] xxe = ("<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><KeyFile>&x;</KeyFile>").getBytes(StandardCharsets.UTF_8);
        check(reden(() -> KeePassInvoer.open(testFile("v4_sleutel"), new char[]{'1'}, xxe, new KeePassInvoer.Kop())).equals("sleutelbestand"));
        check(KeePassInvoer.sleutelData(sleutel2) == sleutel2);
        byte[] utf16 = "\uFEFF<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY a \"aaaa\">]><KeyFile>&a;</KeyFile>".getBytes(StandardCharsets.UTF_16LE);
        check(Arrays.equals(KeePassInvoer.sleutelData(utf16), java.security.MessageDigest.getInstance("SHA-256").digest(utf16)));
        byte[] commentaar = "<KeyFile><!-- x --></KeyFile>".getBytes(StandardCharsets.UTF_8);
        check(reden(() -> KeePassInvoer.sleutelData(commentaar)).equals("sleutelbestand"));
        // Een verkeerd wachtwoord is geen fout van de app: de logregel telt niet als probleem.
        check(!Logboek.probleem("KEEPASS", "importeren: niet geopend (wachtwoord) [KDBX 3.1, AES-KDF, 0.3 mln rondes, 1 s]"));
        check(Logboek.probleem("KEEPASS", "importeren: niet gelukt (kdf) [KDBX 4.0, AES-KDF, 200.0 mln rondes, 0 s]"));
        // KeePass 1 (.kdb): bestanden uit de testset van KeePassXC (wachtwoord, sleutelbestand, allebei, Twofish, Windows-1252).
        KeePassInvoer.Kop kop1 = new KeePassInvoer.Kop();
        java.util.List<WachtwoordLijst.Item> kdb1 = KeePassInvoer.open(kdb("basic"), "masterpw".toCharArray(), null, kop1);
        check(kdb1.size() == 5 && kop1.major == 1 && kop1.tekst().startsWith("KeePass 1 (.kdb), AES, AES-KDF"));
        WachtwoordLijst.Item test = null;
        for (WachtwoordLijst.Item i : kdb1) if (i.titel.equals("Test entry")) test = i;
        check(test != null && test.map.equals("Internet"));
        for (WachtwoordLijst.Item i : kdb1) if (i.titel.equals("Auto-Type Test 1")) check(i.map.equals("Internet/Subgroup 1"));
        for (WachtwoordLijst.Item i : kdb1) if (i.titel.equals("Custom Icon")) check(i.map.equals("eMail"));
        check(test != null && test.gebruiker.equals("I") && test.wachtwoord.equals("secretpassword")
                && test.notitie.equals("Lorem ipsum\ndolor sit amet") && test.websites.equals(java.util.Collections.singletonList("http://example.com/")));
        for (WachtwoordLijst.Item i : kdb1) check(!i.titel.equals("Meta-Info")); // meta-items van KeePass tellen niet
        check(reden(() -> KeePassInvoer.open(kdb("basic"), "masterpx".toCharArray())).equals("wachtwoord"));
        check(reden(() -> KeePassInvoer.open(kdb("basic"), new char[0], null, new KeePassInvoer.Kop())).equals("wachtwoord"));
        KeePassInvoer.Kop kopTf = new KeePassInvoer.Kop();
        check(KeePassInvoer.open(kdb("Twofish"), "masterpw".toCharArray(), null, kopTf).isEmpty() && kopTf.tekst().contains("Twofish"));
        check(reden(() -> KeePassInvoer.open(kdb("Twofish"), "fout".toCharArray())).equals("wachtwoord"));
        check(KeePassInvoer.open(kdb("CP-1252"), "\u201epassword\u201d".toCharArray()).isEmpty());
        check(KeePassInvoer.open(kdb("CompositeKey"), "mypassword".toCharArray(), kdbSleutel("FileKeyHex"), new KeePassInvoer.Kop()).isEmpty());
        check(reden(() -> KeePassInvoer.open(kdb("CompositeKey"), "mypassword".toCharArray())).equals("wachtwoord"));
        for (String soort : new String[]{"FileKeyBinary", "FileKeyHex", "FileKeyHashed"}) {
            check(KeePassInvoer.open(kdb(soort), new char[0], kdbSleutel(soort), new KeePassInvoer.Kop()).isEmpty());
            check(reden(() -> KeePassInvoer.open(kdb(soort), new char[0], kdbSleutel("FileKeyHex".equals(soort) ? "FileKeyBinary" : "FileKeyHex"),
                    new KeePassInvoer.Kop())).equals("wachtwoord"));
        }
        // Beschadigd: een ander bit in de inhoud of een afgekapt bestand opent niet.
        byte[] stuk = kdb("basic");
        stuk[stuk.length - 20] ^= 1;
        weigert(() -> KeePassInvoer.open(stuk, "masterpw".toCharArray()));
        weigert(() -> KeePassInvoer.open(Arrays.copyOf(kdb("basic"), 200), "masterpw".toCharArray()));
        byte[] zwaar1 = kdb("basic");
        java.nio.ByteBuffer.wrap(zwaar1).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(120, -1);
        check(reden(() -> KeePassInvoer.header(zwaar1)).equals("kdf"));
        byte[] geenAes = kdb("basic");
        java.nio.ByteBuffer.wrap(geenAes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(8, 1);
        check(reden(() -> KeePassInvoer.header(geenAes)).equals("versleuteling"));
        byte[] kdb2 = kdb("basic");
        kdb2[14] = 2;
        check(reden(() -> KeePassInvoer.header(kdb2)).equals("versie"));
        // Een kopie van een .kdb gaat ook mee in de back-up.
        File kdbKopie = File.createTempFile("kdb", ".kdbx");
        try { Files.write(kdbKopie.toPath(), kdb("basic")); check(KeePassBestand.herstelbaar(kdbKopie)); }
        finally { kdbKopie.delete(); }
        byte[] veel = Arrays.copyOf(kdb("basic"), 124);
        java.nio.ByteBuffer.wrap(veel).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(52, 1_000_000);
        check(reden(() -> KeePassKdb.lees(new byte[64], veel)).equals("grootte"));
        java.nio.ByteBuffer.wrap(veel).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(48, 1).putInt(52, 0);
        check(reden(() -> KeePassKdb.lees(new byte[]{1, 0, 100, 0, 0, 0}, veel)).equals("bestand")); // veld langer dan de inhoud
        byte[] v5 = Arrays.copyOf(file, file.length);
        v5[10] = 5;
        check(reden(() -> KeePassInvoer.header(v5)).equals("versie"));
        // Te zware sleutelafleiding in een KDBX 3-kop (rondes op plek van veld 6) wordt geweigerd vóór het rekenen.
        byte[] zwaar = testFile("v3_wachtwoord");
        int plek = veld3(zwaar, 6);
        java.nio.ByteBuffer.wrap(zwaar, plek, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).putLong(KeePassInvoer.MAX_AES + 1);
        check(reden(() -> KeePassInvoer.header(zwaar)).equals("kdf"));
        weigert(() -> KeePassInvoer.header(Arrays.copyOf(file, 64)));
        weigert(() -> KeePassInvoer.header(Arrays.copyOf(file, file.length + 1)));
        weigert(() -> KeePassInvoer.bestand(new ByteArrayInputStream(new byte[KeePassInvoer.MAX_FILE + 1])));
        // Alleen structuur en veilige parsing testen, geen echte accounts, bestanden of verbindingspogingen.
        KeePassInvoer.checkXml("<?xml version=\"1.0\" encoding=\"UTF-8\"?><KeePassFile/>".getBytes(StandardCharsets.UTF_8));
        weigert(() -> KeePassInvoer.checkXml(new byte[]{0, (byte)'<', (byte)'a'}));
        weigert(() -> KeePassInvoer.checkXml("<a><b></a>".getBytes(StandardCharsets.UTF_8)));
        weigert(() -> KeePassInvoer.checkXml("<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><a>&x;</a>".getBytes(StandardCharsets.UTF_8))); // geen externe entiteiten
        weigert(() -> KeePassInvoer.checkXml("<!DOCTYPE a [<!ENTITY a \"aaaa\"><!ENTITY b \"&a;&a;&a;&a;\">]><a>&b;</a>".getBytes(StandardCharsets.UTF_8))); // geen entiteitsbom
        weigert(() -> KeePassInvoer.checkXml(new String(new char[60]).replace("\0", "<een>").getBytes(StandardCharsets.UTF_8)));

        String rel = "keepass/kluis.kdbx", path = "Appgegevens/bestanden/" + rel;
        check(AppData.FILE_KNOWN.contains("keepass") && AppData.fileRule(rel) == null);
        check(AppData.target(path).equals("f:" + rel));
        check(AppData.fileRule(rel + ".new") != null && AppData.fileRule(rel + ".bak") != null);
        check(ToolData.FILES_OWN.contains("keepass"));
        File tmp = Files.createTempDirectory("keepass-archief").toFile();
        try {
            File staged = new File(tmp, "staged/keepass/kluis.kdbx");
            check(!KeePassBestand.herstelbaar(staged));
            check(KeePassBestand.bewaar(staged, file, () -> true));
            check(KeePassBestand.herstelbaar(staged));
            check(!KeePassBestand.bewaar(staged, new byte[128], () -> false));
            check(Arrays.equals(file, Files.readAllBytes(staged.toPath())));
            Vault.Key key = Vault.derive("archief-test".toCharArray(), new byte[16], 1_000, 1);
            BlokkenTest.MapOpslag blockStore = new BlokkenTest.MapOpslag(tmp);
            Map<String, byte[]> copy = new LinkedHashMap<>();
            copy.put(path, file);
            byte[] archive = BlokkenTest.archief(key, blockStore, copy, null);
            byte[] restored = BlokkenTest.lees(archive, key, blockStore).get(path);
            check(Arrays.equals(file, restored));
            check(KeePassInvoer.open(restored, new char[]{'1'}).size() == 3);
        } finally {
            try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(tmp.toPath())) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }
}
