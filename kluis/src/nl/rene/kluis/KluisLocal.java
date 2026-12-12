package nl.rene.kluis;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Alleen de Android-proef. Sleutel, synchronisatiegegevens en versleutelde kopie gaan niet mee in back-ups. */
final class KluisLocal {
    private static final String ALIAS = "rene-kluis-v1";
    private static final String STATE = "kluis-v1";
    private static boolean busy;
    private static int generation;

    private KluisLocal() {}

    static AtomicFile file(Context c, String name) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "rene-kluis-" + name));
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
        byte[] plain = value.toString().getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            byte[] nonce = cipher.getIV();
            if (nonce.length != 12) throw new IllegalStateException();
            byte[] bytes = cipher.doFinal(plain);
            AtomicFile f = file(c, name);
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

    private static JSONObject fetch(KluisBron bron, JSONObject instellingen) throws Exception {
        return bron.ophalen(instellingen).put("updated", System.currentTimeMillis());
    }

    /** Eerst ophalen; bij fouten verandert de vorige koppeling of kopie niet. */
    static boolean link(Context c, KluisBron bron, JSONObject instellingen) throws Exception {
        final int start;
        synchronized (KluisLocal.class) {
            if (busy || !deviceSecure(c) || read(c, STATE) != null) return false;
            start = generation;
            busy = true;
        }
        try {
            JSONObject copy = fetch(bron, instellingen);
            synchronized (KluisLocal.class) {
                if (start != generation || !deviceSecure(c)) return false;
                put(c, STATE, new JSONObject().put("source", bron.id()).put("settings", instellingen)
                        .put("auto", false).put("copy", copy));
                generation++;
                return true;
            }
        } finally { synchronized (KluisLocal.class) { busy = false; } }
    }

    static boolean sync(Context c, boolean automatic, java.util.function.BooleanSupplier enabled) throws Exception {
        final JSONObject state;
        final int start;
        synchronized (KluisLocal.class) {
            if (busy || !deviceSecure(c)) return false;
            state = read(c, STATE);
            if (state == null || (automatic && !state.optBoolean("auto"))) return false;
            start = generation;
            busy = true;
        }
        try {
            JSONObject copy = fetch(KluisBron.voor(state.getString("source")), state.getJSONObject("settings"));
            synchronized (KluisLocal.class) {
                if (start != generation || !enabled.getAsBoolean() || !deviceSecure(c)) return false;
                put(c, STATE, state.put("copy", copy));
                return true;
            }
        } finally { synchronized (KluisLocal.class) { busy = false; } }
    }

    static synchronized boolean setAuto(Context c, boolean enabled) throws Exception {
        JSONObject state = read(c, STATE);
        if (state == null || !deviceSecure(c)) return false;
        put(c, STATE, state.put("auto", enabled));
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

    static synchronized JSONObject status(Context c) throws Exception {
        JSONObject state = read(c, STATE);
        if (state == null) return new JSONObject().put("linked", false);
        JSONObject settings = state.getJSONObject("settings");
        JSONObject copy = state.getJSONObject("copy");
        JSONArray items = copy.getJSONArray("items");
        return new JSONObject().put("linked", true).put("auto", state.optBoolean("auto"))
                .put("cloud", settings.getString("cloud")).put("count", items.length())
                .put("selected", settings.getJSONArray("selected").length()).put("updated", copy.optLong("updated"))
                .put("fingerprint", fingerprint(items));
    }

    static synchronized void unlink(Context c) throws Exception {
        generation++;
        keyStore().deleteEntry(ALIAS);
        AtomicFile state = file(c, STATE);
        state.delete();
        if (state.getBaseFile().exists() || new File(state.getBaseFile().getPath() + ".bak").exists())
            throw new java.io.IOException("Lokale kluis niet gewist");
    }
}
