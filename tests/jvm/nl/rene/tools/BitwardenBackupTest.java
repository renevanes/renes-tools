package nl.rene.tools;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Versleutelde back-up en dezelfde voorbereidingscode als Alles terugzetten, zonder netwerk of echte kluis. */
public final class BitwardenBackupTest {
    private static final String ACCOUNT = "11111111-2222-4333-8444-555555555555";
    private static final String OTHER = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
    private static final String ITEM = "aaaaaaaa-2222-4333-8444-555555555555";
    private static final String DEVICE = "bbbbbbbb-2222-4333-8444-555555555555";
    private static final String API_SECRET = "fictieve+sleutel_voor_test==";
    private static final String ENC = "2.AAAAAAAAAAAAAAAAAAAAAA==|" + largeCipherText() + "|AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private static String largeCipherText() {
        char[] chars = new char[40 * 1024];
        java.util.Arrays.fill(chars, 'A'); // groot genoeg om zonder uitzondering een tussentijds bestand te maken
        return new String(chars);
    }
    private static final byte[] PREFS = ("{\"format\":\"" + AppData.FORMAT
            + "-prefs\",\"version\":1,\"files\":{}}").getBytes(StandardCharsets.UTF_8);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Bitwarden-back-up");
    }

    private static byte[] secrets(JSONObject x) throws Exception {
        return new JSONObject().put(BitwardenBackup.FIELD, x).toString().getBytes(StandardCharsets.UTF_8);
    }

    private static JSONObject config() throws Exception {
        return new JSONObject().put("client", "user." + ACCOUNT).put("secret", API_SECRET).put("device", DEVICE)
                .put("cloud", "EU").put("selected", new JSONArray().put(ITEM)).put("auto", true);
    }

    private static JSONObject copy() throws Exception {
        JSONObject item = new JSONObject().put("id", ITEM).put("name", ENC).put("key", ENC)
                .put("login", new JSONObject().put("password", ENC).put("username", ENC)
                        .put("uris", new JSONArray().put(new JSONObject().put("uri", ENC))));
        return new JSONObject().put("device", DEVICE).put("accountId", ACCOUNT).put("updated", 100)
                .put("items", new JSONArray().put(item));
    }

    private static void refuses(JSONObject x) throws Exception {
        try {
            AppBackup.readyPrefs(PREFS, secrets(x));
            throw new AssertionError("ongeldige koppeling is teruggezet");
        } catch (IOException e) {
            check(!e.getMessage().contains(API_SECRET));
        }
    }

    public static void main(String[] args) throws Exception {
        String sleutel = new String(new char[128]).replace('\0', 'a');
        JSONObject snapshot = BitwardenBackup.snapshot(config(), sleutel);
        check(snapshot.getJSONObject("config").getBoolean("auto"));
        Vault.Key key = Vault.create("fictieve back-upcode voor deze test".toCharArray());
        ByteArrayOutputStream encrypted = new ByteArrayOutputStream();
        Secure.Zip zip = new Secure.Zip(null, null, null, "test.zip", encrypted, key);
        AppData.Manifest manifest = new AppData.Manifest();
        AppBackup.putBytes(zip, manifest, AppData.PREFS, PREFS);
        // Met externe blokken ingeschakeld mag ook een grote geheime sectie niet via de leesbare spool naar schijf.
        zip.blok = new Blokken.Schrijver(null, key);
        zip.tmpDir = java.io.File.createTempFile("bw-spool", ".verboden");
        try { AppBackup.putBytes(zip, manifest, AppData.SECRETS, secrets(snapshot)); }
        finally { java.nio.file.Files.deleteIfExists(zip.tmpDir.toPath()); }
        zip.lijst();
        zip.z.close();
        byte[] archive = encrypted.toByteArray();
        check(!new String(archive, StandardCharsets.ISO_8859_1).contains(API_SECRET));
        ByteArrayInputStream bytes = new ByteArrayInputStream(archive);
        Vault.In input = new Vault.In(bytes, Vault.readHeader(bytes), key);
        JSONObject ready;
        try (Blokken.Lezer reader = new Blokken.Lezer(new ZipInputStream(input), input, null)) {
            check(reader.volgende() && AppData.PREFS.equals(reader.naam()));
            byte[] prefs = consume(reader.inhoud());
            check(reader.volgende() && AppData.SECRETS.equals(reader.naam()));
            ready = AppBackup.readyPrefs(prefs, consume(reader.inhoud()));
            check(!reader.volgende());
        }
        check(ready.length() == 1 && !AppData.keepPrefsFile(BitwardenBackup.READY));
        JSONObject portable = ready.getJSONObject(BitwardenBackup.READY);
        JSONObject cfg = portable.getJSONObject("config");
        // De kopie van de kluis gaat niet mee (opnieuw op te halen); de koppeling en de sleutel wel, vanzelf ophalen blijft aan.
        check(!portable.has("copy") && portable.getInt("version") == 3);
        check(cfg.getString("secret").equals(API_SECRET) && cfg.getString("cloud").equals("EU"));
        check(!cfg.has("selected") && cfg.getBoolean("auto"));
        check(sleutel.equals(portable.getString("sleutel")));
        check(!new String(archive, StandardCharsets.ISO_8859_1).contains(sleutel));
        // Een versie-2-back-up: zonder sleutel en (zoals toen) vanzelf ophalen uit.
        JSONObject v2 = new JSONObject(snapshot.toString()).put("version", 2);
        JSONObject v2Klaar = BitwardenBackup.clean(v2, UUID.randomUUID());
        check(!v2Klaar.has("sleutel") && !v2Klaar.getJSONObject("config").getBoolean("auto"));
        // Een sleutel in een ander formaat weigert de hele koppeling.
        JSONObject rareSleutel = new JSONObject(snapshot.toString()).put("sleutel", "XYZ");
        refuses(rareSleutel);
        // Zonder koppeling geen sleutel.
        check(!BitwardenBackup.snapshot(null, sleutel).has("sleutel"));
        check(!cfg.getString("device").equals(DEVICE));
        UUID.fromString(cfg.getString("device"));
        // Een oudere back-up (versie 1, met gekozen items en een kopie) levert alleen de koppeling.
        JSONObject oud = new JSONObject(snapshot.toString()).put("version", 1).put("copy", copy());
        oud.getJSONObject("config").put("selected", new JSONArray().put(ITEM));
        JSONObject oudKlaar = BitwardenBackup.clean(oud, UUID.randomUUID());
        check(oudKlaar.getBoolean("linked") && !oudKlaar.has("copy") && !oudKlaar.getJSONObject("config").has("selected"));

        check(!AppBackup.readyPrefs(PREFS, new byte[]{'{', '}'}).has(BitwardenBackup.READY));
        JSONObject empty = AppBackup.readyPrefs(PREFS, secrets(BitwardenBackup.snapshot(null, null))).getJSONObject(BitwardenBackup.READY);
        check(!empty.getBoolean("linked") && !empty.has("config"));
        check(!snapshot.has("copy"));
        JSONObject bad = new JSONObject(snapshot.toString());
        bad.getJSONObject("config").put("cloud", "andere.example");
        refuses(bad);
        bad = new JSONObject(snapshot.toString());
        bad.getJSONObject("config").put("client", "organization." + OTHER);
        refuses(bad);
        bad = new JSONObject(snapshot.toString()).put("version", 4);
        refuses(bad);
        moveAndUndo();
    }

    private static void moveAndUndo() throws IOException {
        java.nio.file.Path root = java.nio.file.Files.createTempDirectory("bw-back-up-test");
        try {
            java.nio.file.Path current = java.nio.file.Files.createDirectory(root.resolve("huidig"));
            java.io.File stage = root.resolve(BitwardenLocal.STAGE).toFile();
            java.io.File old = root.resolve("oud").toFile();
            java.nio.file.Path journal = root.resolve("log");
            java.nio.file.Path config = current.resolve("rt-bitwarden-koppeling"), copy = current.resolve("rt-bitwarden-kopie"),
                    sidecar = current.resolve("rt-bitwarden-kopie.bak");
            byte[] before = {1, 2, 3}, beforeCopy = {4, 5, 6}, restored = {7, 8, 9}, restoredCopy = {10, 11, 12};
            java.nio.file.Files.write(config, before);
            java.nio.file.Files.write(copy, beforeCopy);
            java.nio.file.Files.write(sidecar, beforeCopy);
            // Een oudere back-up zonder Bitwarden raakt de huidige bestanden niet.
            BitwardenLocal.moveRestore(current.toFile(), stage, old, journal.toFile());
            check(!java.nio.file.Files.exists(journal) && java.util.Arrays.equals(before, java.nio.file.Files.readAllBytes(config)));
            check(stage.mkdir());
            java.nio.file.Files.write(stage.toPath().resolve("koppeling"), restored);
            java.nio.file.Files.write(stage.toPath().resolve("kopie"), restoredCopy);
            BitwardenLocal.moveRestore(current.toFile(), stage, old, journal.toFile());
            check(java.util.Arrays.equals(restored, java.nio.file.Files.readAllBytes(config)));
            check(java.util.Arrays.equals(restoredCopy, java.nio.file.Files.readAllBytes(copy)));
            check(!java.nio.file.Files.exists(sidecar));
            check(HerstelLog.rollback(new String(java.nio.file.Files.readAllBytes(journal), StandardCharsets.UTF_8)) == 5);
            check(java.util.Arrays.equals(before, java.nio.file.Files.readAllBytes(config)));
            check(java.util.Arrays.equals(beforeCopy, java.nio.file.Files.readAllBytes(copy)));
            check(java.util.Arrays.equals(beforeCopy, java.nio.file.Files.readAllBytes(sidecar)));
        } finally {
            try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(root)) {
                java.nio.file.Path[] descending = paths.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new);
                for (java.nio.file.Path p : descending) java.nio.file.Files.deleteIfExists(p);
            }
        }
    }

    private static byte[] consume(java.io.InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        for (int n; (n = in.read(buf)) != -1;) b.write(buf, 0, n);
        return b.toByteArray();
    }
}
