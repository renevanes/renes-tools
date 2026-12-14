package nl.rene.tools;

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
    public static void main(String[] args) throws Exception {
        byte[] file = testFile("groups_and_entries");
        check(KeePassInvoer.open(file, new char[]{'1'}).size() == 3);
        check(KeePassInvoer.open(testFile("ver4_argon2"), new char[]{'1'}).isEmpty());
        weigert(() -> KeePassInvoer.open(file, new char[]{'2'}));
        weigert(() -> KeePassInvoer.header(testFile("ver3_aes")));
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
