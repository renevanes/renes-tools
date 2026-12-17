package nl.rene.tools;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Koppeling en kopie van Bitwarden op deze telefoon. De Bitwarden-inhoud blijft versleuteld (ook nog met de sleutel van
 *  deze installatie); alleen de koppeling gaat via AppBackup mee in Alle appgegevens, de kopie wordt opnieuw opgehaald. */
final class BitwardenLocal {
    private static final String ALIAS = "rt-bitwarden-test-v1";
    private static final String CONFIG = "koppeling", COPY = "kopie", SLEUTEL = "sleutel";
    /** Een kleine samenvatting van de kopie (aantallen en vingerafdruk), zodat het scherm niet de hele kopie hoeft te ontsleutelen. */
    static final String INFO = "kopie-info";
    private static final String PREFIX = "rt-bitwarden-";
    static final String STAGE = "bitwarden-klaar";
    private static boolean busy;
    private static int generation;

    private BitwardenLocal() {}

    static AtomicFile file(Context c, String name) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), PREFIX + name));
    }

    static boolean deviceSecure(Context c) {
        android.app.KeyguardManager manager = c.getSystemService(android.app.KeyguardManager.class);
        return manager != null && manager.isDeviceSecure();
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore ks = keyStore();
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        if (!create) throw new IllegalStateException();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    private static void put(Context c, String name, JSONObject value) throws Exception {
        put(file(c, name), name, value);
    }

    private static void put(AtomicFile f, String name, JSONObject value) throws Exception {
        byte[] plain = value.toString().getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            byte[] nonce = cipher.getIV();
            if (nonce.length != 12) throw new IllegalStateException();
            byte[] bytes = cipher.doFinal(plain);
            FileOutputStream out = f.startWrite();
            try { out.write(nonce); out.write(bytes); f.finishWrite(out); }
            catch (Exception e) { f.failWrite(out); throw e; }
        } finally { Arrays.fill(plain, (byte) 0); }
    }

    private static JSONObject read(Context c, String name) throws Exception {
        AtomicFile f = file(c, name);
        if (!f.getBaseFile().exists() && !new File(f.getBaseFile().getPath() + ".bak").exists()) return null;
        byte[] envelope = f.readFully();
        if (envelope.length < 28) throw new IllegalStateException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, envelope, 0, 12));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        byte[] plain = cipher.doFinal(envelope, 12, envelope.length - 12);
        try { return new JSONObject(new String(plain, StandardCharsets.UTF_8)); }
        finally { Arrays.fill(plain, (byte) 0); }
    }

    /** Alleen AppBackup roept dit aan, met een al geopend versleuteld archief. Snapshot onder hetzelfde slot als sync. */
    static synchronized JSONObject backupSnapshot(Context c) throws Exception {
        // De koppeling en de bewaarde sleutel; de opgehaalde kopie gaat niet mee (opnieuw op te halen).
        JSONObject cfg = read(c, CONFIG);
        String k = null;
        if (cfg != null) {
            try {
                JSONObject s = read(c, SLEUTEL);
                if (s != null && cfg.getString("device").equals(s.optString("device"))) k = s.optString("k", null);
            } catch (Exception e) { k = null; /* niet te lezen: dan na terugzetten één keer het hoofdwachtwoord */ }
        }
        return BitwardenBackup.snapshot(cfg, k);
    }

    /** Schrijft de gevalideerde back-up met de Android-sleutel van deze installatie versleuteld naar de herstelmap. */
    static void stageRestore(File st, JSONObject ready) throws Exception {
        File dir = new File(st, STAGE);
        if (!dir.mkdir()) throw new java.io.IOException("Bitwarden terugzetten lukt niet");
        if (!ready.getBoolean("linked")) return;
        File stagedConfig = new File(dir, CONFIG);
        JSONObject cfg = ready.getJSONObject("config");
        put(new AtomicFile(stagedConfig), CONFIG, cfg);
        if (!stagedConfig.isFile()) throw new java.io.IOException("Bitwarden terugzetten lukt niet");
        String k = ready.optString("sleutel", "");
        if (k.matches("[0-9a-f]{128}")) {
            File stagedKey = new File(dir, SLEUTEL);
            put(new AtomicFile(stagedKey), SLEUTEL, new JSONObject().put("device", cfg.getString("device")).put("k", k));
            if (!stagedKey.isFile()) throw new java.io.IOException("Bitwarden terugzetten lukt niet");
        }
        JSONObject copy = ready.optJSONObject("copy");
        if (copy != null) {
            File stagedCopy = new File(dir, COPY);
            put(new AtomicFile(stagedCopy), COPY, copy);
            if (!stagedCopy.isFile()) throw new java.io.IOException("Bitwarden terugzetten lukt niet");
        }
    }

    /** Valt onder hetzelfde verplaatsingslogboek als de rest van Alles terugzetten. Oudere back-ups laten Bitwarden staan. */
    static synchronized void applyRestore(Context c, File st, File old, File journal) throws Exception {
        File dir = new File(st, STAGE);
        if (!dir.isDirectory()) return;
        generation++;
        BitwardenSyncJob.schedule(c, false);
        c.getSharedPreferences(STAND, Context.MODE_PRIVATE).edit().clear().apply();
        file(c, INFO).delete();
        // De sleutel van de vorige koppeling gaat mee weg; die uit de back-up (als die er was) komt ervoor in de plaats.
        moveRestore(c.getNoBackupFilesDir(), dir, new File(old, STAGE), journal);
    }

    /** De verplaatsingen met terugdraaien zijn ook zonder Android te testen. Bestanden zijn al versleuteld. */
    static void moveRestore(File currentDir, File staged, File previous, File journal) throws java.io.IOException {
        if (!staged.isDirectory()) return;
        for (String name : new String[]{CONFIG, COPY, SLEUTEL}) {
            File current = new File(currentDir, PREFIX + name);
            for (String suffix : new String[]{"", ".bak", ".new"}) {
                File before = new File(current.getPath() + suffix);
                if (before.exists()) HerstelLog.move(journal, before, new File(previous, name + suffix));
            }
            File restore = new File(staged, name);
            if (restore.isFile()) HerstelLog.move(journal, restore, current);
        }
    }

    private static JSONObject fetch(JSONObject cfg) throws Exception {
        BitwardenReplica.Cloud cloud = BitwardenReplica.Cloud.valueOf(cfg.getString("cloud"));
        String client = cfg.getString("client");
        String bearer = BitwardenReplica.token(cloud, client, cfg.getString("secret"), UUID.fromString(cfg.getString("device")));
        JSONObject copy = BitwardenReplica.fetch(BitwardenReplica::download, cloud, bearer, BitwardenReplica.personalAccount(client));
        copy.put("updated", System.currentTimeMillis());
        copy.put("device", cfg.getString("device"));
        return copy;
    }

    /** Eerst ophalen; een verkeerde sleutel of regio vervangt nooit een werkende koppeling. */
    static boolean link(Context c, BitwardenReplica.Cloud cloud, String client, String secret) throws Exception {
        int start;
        synchronized (BitwardenLocal.class) { start = generation; }
        BitwardenReplica.personalAccount(client);
        JSONObject cfg = new JSONObject().put("cloud", cloud.name()).put("client", client).put("secret", secret)
                .put("device", UUID.randomUUID().toString()).put("auto", true);
        JSONObject copy;
        try { copy = fetch(cfg); }
        catch (Exception e) { uitkomst(c, "koppelen", e, null); throw e; }
        synchronized (BitwardenLocal.class) {
            if (start != generation || !deviceSecure(c)) return false;
            put(c, CONFIG, cfg);
            generation++;
            put(c, COPY, copy);
            bewaarInfo(c, copy);
        }
        uitkomst(c, "koppelen", null, copy);
        return true;
    }

    private static final String STAND = "bitwarden_stand";

    /** Legt de uitkomst vast: in de toestand van deze telefoon en in het logboek, alleen vaste woorden en aantallen. */
    static void uitkomst(Context c, String wat, Throwable fout, JSONObject copy) {
        try {
            android.content.SharedPreferences.Editor e = c.getSharedPreferences(STAND, Context.MODE_PRIVATE).edit()
                    .putLong("poging", System.currentTimeMillis());
            if (fout == null) {
                int n = copy == null ? 0 : copy.optJSONArray("items") == null ? 0 : copy.getJSONArray("items").length();
                int over = copy == null ? 0 : copy.optInt("skipped");
                e.remove("fout");
                App.log(c, "BITWARDEN", wat + ": gelukt, " + n + " items" + (over > 0 ? ", " + over + " overgeslagen (onbekend formaat)" : ""));
            } else {
                String reden = BitwardenReplica.reden(fout);
                e.putString("fout", reden);
                App.log(c, "BITWARDEN", wat + ": niet gelukt (" + reden + ")");
            }
            e.apply();
        } catch (Throwable ignored) { /* Logboek mag de sync nooit laten mislukken. */ }
    }

    /** Vaste reden van de laatste mislukte poging, of "" als die lukte. */
    static String laatsteFout(Context c) {
        return c.getSharedPreferences(STAND, Context.MODE_PRIVATE).getString("fout", "");
    }

    /** Vaste reden als een poging vanaf {@code sinds} mislukte, anders "". */
    static String foutSinds(Context c, long sinds) {
        android.content.SharedPreferences p = c.getSharedPreferences(STAND, Context.MODE_PRIVATE);
        return p.getLong("poging", 0) >= sinds ? p.getString("fout", "") : "";
    }

    static boolean sync(Context c, boolean automatic, java.util.function.BooleanSupplier enabled) throws Exception {
        final JSONObject cfg;
        final int start;
        synchronized (BitwardenLocal.class) {
            if (busy || !deviceSecure(c)) return false;
            cfg = read(c, CONFIG);
            if (cfg == null || (automatic && !cfg.optBoolean("auto"))) return false;
            start = generation;
            busy = true;
        }
        String wat = automatic ? "achtergrond" : "sync";
        try {
            JSONObject copy;
            try { copy = fetch(cfg); }
            catch (Exception e) { uitkomst(c, wat, e, null); throw e; }
            synchronized (BitwardenLocal.class) {
                if (start != generation || !enabled.getAsBoolean() || !deviceSecure(c)) return false;
                put(c, COPY, copy);
                bewaarInfo(c, copy);
            }
            uitkomst(c, wat, null, copy);
            naarEigenKluis(c, copy);
            return true;
        } finally { synchronized (BitwardenLocal.class) { busy = false; } }
    }

    static synchronized boolean setAuto(Context c, boolean enabled) throws Exception {
        JSONObject cfg = read(c, CONFIG);
        if (cfg == null) return false;
        put(c, CONFIG, cfg.put("auto", enabled));
        generation++;
        return true;
    }

    private static String fingerprint(JSONArray items) throws Exception {
        java.util.SortedMap<String, String> sorted = new java.util.TreeMap<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            sorted.put(item.getString("id"), item.toString());
        }
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        for (String item : sorted.values()) {
            digest.update(item.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
        byte[] hash = digest.digest();
        return String.format(java.util.Locale.ROOT, "%02x%02x%02x%02x", hash[0] & 255, hash[1] & 255, hash[2] & 255, hash[3] & 255);
    }

    /** De kopie om te ontgrendelen (nog versleuteld zoals Bitwarden hem gaf), of null. */
    static synchronized JSONObject kopie(Context c) throws Exception {
        JSONObject cfg = read(c, CONFIG);
        if (cfg == null) return null;
        JSONObject copy = read(c, COPY);
        return copy != null && cfg.getString("device").equals(copy.optString("device")) && copy.has("unlock") ? copy : null;
    }

    /**
     * De stand van de koppeling. Het scherm roept dit op de hoofddraad aan: de kopie zelf (bij duizenden items megabytes,
     * ontsleuteld via de Keystore) wordt alleen gelezen als de samenvatting ontbreekt of niet meer bij de kopie past.
     */
    static synchronized JSONObject status(Context c) throws Exception {
        JSONObject cfg = read(c, CONFIG);
        if (cfg == null) return new JSONObject().put("linked", false);
        String device = cfg.getString("device");
        JSONObject sam = samenvatting(c, device);
        boolean good = sam != null && device.equals(sam.optString("device"));
        return new JSONObject().put("linked", true).put("auto", cfg.optBoolean("auto")).put("fout", laatsteFout(c))
                .put("skipped", good ? sam.optInt("skipped") : 0)
                .put("cloud", cfg.getString("cloud")).put("count", good ? sam.optInt("count") : 0)
                .put("unlock", good && sam.optBoolean("unlock")).put("updated", good ? sam.optLong("updated") : 0)
                .put("fingerprint", good ? sam.optString("fingerprint") : "");
    }

    /** Wat het scherm van een kopie nodig heeft (zuiver). */
    static JSONObject samenvatting(JSONObject copy) throws Exception {
        JSONArray items = copy.optJSONArray("items");
        if (items == null) items = new JSONArray();
        return new JSONObject().put("device", copy.optString("device")).put("skipped", copy.optInt("skipped"))
                .put("count", items.length()).put("unlock", copy.has("unlock")).put("updated", copy.optLong("updated"))
                .put("fingerprint", fingerprint(items));
    }

    /** Hoort een bewaarde samenvatting nog bij het bestand van de kopie zoals het nu op schijf staat (zuiver)? */
    static boolean infoPast(JSONObject info, long lengte, long gewijzigd) {
        return info != null && lengte > 0 && info.optLong("len", -1) == lengte && info.optLong("mtime", -1) == gewijzigd;
    }

    /** De samenvatting van de kopie, of null zonder kopie. Uit het kleine bestand als dat nog past, anders opnieuw. */
    private static JSONObject samenvatting(Context c, String device) throws Exception {
        File base = file(c, COPY).getBaseFile();
        long len = base.length(), mtime = base.lastModified();
        JSONObject info = null;
        try { info = read(c, INFO); } catch (Exception e) { file(c, INFO).delete(); }
        if (infoPast(info, len, mtime) && device.equals(info.optString("device"))) return info;
        JSONObject copy = read(c, COPY);
        if (copy == null) { file(c, INFO).delete(); return null; }
        JSONObject sam = samenvatting(copy);
        bewaarInfo(c, copy, sam);
        return sam;
    }

    /** Na het schrijven van de kopie: de samenvatting erbij (lukt het niet, dan maakt status() hem later opnieuw). */
    private static void bewaarInfo(Context c, JSONObject copy) { bewaarInfo(c, copy, null); }

    private static void bewaarInfo(Context c, JSONObject copy, JSONObject sam) {
        try {
            if (sam == null) sam = samenvatting(copy);
            File base = file(c, COPY).getBaseFile();
            put(c, INFO, new JSONObject(sam.toString()).put("len", base.length()).put("mtime", base.lastModified()));
        } catch (Exception e) { file(c, INFO).delete(); }
    }

    // ---------- de eigen wachtwoordkluis vanzelf bijwerken ----------

    /**
     * Bewaart de gebruikerssleutel van Bitwarden met de sleutel van deze installatie (keuze van Rene: de wachtwoordmanager
     * opent met de schermvergrendeling en Bitwarden werkt vanzelf bij). Hoort bij deze koppeling; weg bij ontkoppelen.
     */
    static synchronized boolean bewaarSleutel(Context c, byte[] gebruiker) throws Exception {
        JSONObject cfg = read(c, CONFIG);
        if (cfg == null || gebruiker == null || gebruiker.length != 64 || !deviceSecure(c)) return false;
        StringBuilder hex = new StringBuilder(128);
        for (byte b : gebruiker) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        put(c, SLEUTEL, new JSONObject().put("device", cfg.getString("device")).put("k", hex.toString()));
        return true;
    }

    /** De bewaarde gebruikerssleutel van deze koppeling, of null. */
    static synchronized byte[] sleutel(Context c) throws Exception {
        JSONObject cfg = read(c, CONFIG);
        if (cfg == null) return null;
        JSONObject s;
        try { s = read(c, SLEUTEL); } catch (Exception e) { file(c, SLEUTEL).delete(); return null; }
        if (s == null || !cfg.getString("device").equals(s.optString("device"))) return null;
        String k = s.optString("k", "");
        if (!k.matches("[0-9a-f]{128}")) return null;
        byte[] out = new byte[64];
        for (int i = 0; i < 64; i++) out[i] = (byte) Integer.parseInt(k.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    static synchronized boolean heeftSleutel(Context c) {
        try { byte[] k = sleutel(c); if (k == null) return false; Arrays.fill(k, (byte) 0); return true; }
        catch (Exception e) { return false; }
    }

    static synchronized void vergeetSleutel(Context c) { file(c, SLEUTEL).delete(); }

    /**
     * Na een geslaagde sync: de nieuwe kopie in de eigen wachtwoordkluis zetten, als de sleutel bewaard is. Klopt de sleutel
     * niet meer (ander hoofdwachtwoord), dan vergeten; Rene vult het dan één keer opnieuw in. Fouten raken de sync niet.
     */
    static void naarEigenKluis(Context c, JSONObject copy) {
        byte[] k = null;
        try {
            k = sleutel(c);
            if (k == null) return;
            int[] over = new int[1];
            List<BitwardenKluis.Regel> regels = BitwardenKluis.regels(copy, k, over);
            if (regels.isEmpty() && over[0] > 0 && !BitwardenKluis.sleutelPast(copy, k)) {
                vergeetSleutel(c);
                App.log(c, "WACHTWOORDEN", "bitwarden vanzelf: sleutel klopt niet meer, vergeten");
                return;
            }
            WachtwoordKluis.Uitkomst u = WachtwoordKluis.bijwerken(c, regels, copy);
            App.log(c, "WACHTWOORDEN", u == null ? "bitwarden vanzelf: later (kluis open)" : "bitwarden vanzelf: " + u.tekst());
        } catch (Throwable e) {
            App.log(c, "WACHTWOORDEN", "bitwarden vanzelf: niet gelukt (" + e.getClass().getSimpleName() + ")");
        } finally { if (k != null) Arrays.fill(k, (byte) 0); }
    }

    static synchronized void unlink(Context c) throws Exception {
        generation++;
        file(c, SLEUTEL).delete();
        c.getSharedPreferences(STAND, Context.MODE_PRIVATE).edit().clear().apply();
        file(c, CONFIG).delete();
        file(c, COPY).delete();
        file(c, INFO).delete();
        keyStore().deleteEntry(ALIAS);
    }
}
