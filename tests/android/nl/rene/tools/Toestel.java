package nl.rene.tools;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowEnvironment;
import org.robolectric.shadows.ShadowStatFs;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Een nagebootste telefoon (Robolectric: de echte Android-code op de computer), met een sleutelopslag in het geheugen
 * en een backup-map ("Backups") in een tijdelijke map, bereikbaar via dezelfde weg als op de telefoon (DocumentsProvider).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 36, manifest = Config.NONE, application = Application.class)
public abstract class Toestel {
    static final String WACHTWOORD = "proefwachtwoord-1";
    static final String BRON = "nl.rene.proef.mappen";

    Context c;
    File backups;
    Uri map;

    @Before public void toestelKlaar() throws Exception {
        c = RuntimeEnvironment.getApplication();
        android.os.SystemClock.setCurrentTimeMillis(java.time.Instant.now().toEpochMilli()); // Robolectric begint anders in 1970
        ShadowEnvironment.addExternalDir("opslag"); // anders valt "alle bestanden" om: er is dan geen gedeelde opslag
        vrij(10_000);
        ProefSleutels.installeer();
        AppBackup.staged = null;
        Secure.forget();
        Secure.CAPTURE.remove();
        AllBackup.end();
        AllBackup.stop = false;
        backups = new File(c.getCacheDir(), "proef-opslag/Backups");
        if (!backups.mkdirs()) throw new Exception("map maken lukt niet");
        ProviderInfo pi = new ProviderInfo();
        pi.authority = BRON;
        pi.exported = true;
        pi.grantUriPermissions = true;
        pi.readPermission = pi.writePermission = android.Manifest.permission.MANAGE_DOCUMENTS;
        ProefMappen.wortel = backups.getParentFile();
        ProefMappen.storing = null;
        Robolectric.buildContentProvider(ProefMappen.Ingang.class).create(pi);
        map = DocumentsContract.buildTreeDocumentUri(BRON, "Backups");
        kiesMap();
    }

    /** De klok gaat verder (in een test met instrumentedPackages staat die anders stil). */
    static void later() throws Exception {
        Thread.sleep(5);
        android.os.SystemClock.setCurrentTimeMillis(java.time.Instant.now().toEpochMilli());
    }

    /** Zoveel MB is er nog vrij op de telefoon. */
    void vrij(int mb) {
        int blokken = mb * 256; // van 4 kB
        ShadowStatFs.registerStats(c.getNoBackupFilesDir(), 64 * 1024 * 256, blokken, blokken);
    }

    void kiesMap() {
        c.getContentResolver().takePersistableUriPermission(map, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        DoelMap.prefs(c).edit().putString("dest", map.toString()).commit();
    }

    /** Adres van een bestand in de backup-map, zoals na zelf kiezen in Android. */
    Uri adres(String pad) { return DocumentsContract.buildDocumentUriUsingTree(map, "Backups/" + pad); }

    /** Een nieuwe telefoon: app-gegevens, instellingen en sleutels weg; alleen de backup-map is er nog (en opnieuw gekozen). */
    void nieuweTelefoon() throws Exception {
        for (String n : prefsNamen()) c.getSharedPreferences(n, Context.MODE_PRIVATE).edit().clear().commit();
        for (File f : kinderen(new File(c.getApplicationInfo().dataDir, "shared_prefs"))) AppBackup.wipe(f);
        NotificationHistory.clear(c);
        for (File f : kinderen(c.getFilesDir())) AppBackup.wipe(f);
        for (File f : kinderen(c.getNoBackupFilesDir())) AppBackup.wipe(f);
        ProefSleutels.leeg();
        AppBackup.staged = null;
        Secure.forget();
        kiesMap();
    }

    java.util.List<String> prefsNamen() {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (File f : kinderen(new File(c.getApplicationInfo().dataDir, "shared_prefs"))) l.add(f.getName().replaceAll("\\.xml$", ""));
        return l;
    }

    SharedPreferences prefs(String naam) { return c.getSharedPreferences(naam, Context.MODE_PRIVATE); }

    static File[] kinderen(File f) { File[] k = f.listFiles(); return k == null ? new File[0] : k; }

    /** Alle bestanden onder een map: pad → inhoud (als SHA-256). */
    static Map<String, String> inhoud(File map) throws Exception {
        Map<String, String> m = new TreeMap<>();
        inhoud(map, "", m);
        return m;
    }

    private static void inhoud(File f, String rel, Map<String, String> m) throws Exception {
        for (File k : kinderen(f)) {
            String r = rel.isEmpty() ? k.getName() : rel + "/" + k.getName();
            if (k.isDirectory()) inhoud(k, r, m); else m.put(r, AppData.hex(AppData.sha256().digest(lees(k))));
        }
    }

    static byte[] lees(File f) throws Exception { try (InputStream in = new FileInputStream(f)) { return lees(in); } }

    static byte[] lees(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    static void schrijf(File f, byte[] b) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    /** Een bestand in de gegevens van de app. */
    void appBestand(String pad, String tekst) throws Exception { schrijf(new File(c.getFilesDir(), pad), tekst.getBytes(StandardCharsets.UTF_8)); }

    void appBestand(String pad, byte[] b) throws Exception { schrijf(new File(c.getFilesDir(), pad), b); }

    /** Vaste willekeurige bytes (elke keer dezelfde bij hetzelfde zaad). */
    static byte[] ruis(int zaad, int n) { byte[] b = new byte[n]; new Random(zaad).nextBytes(b); return b; }

    /** Twee standen vergelijken; de melding noemt alleen wat verschilt. */
    static void gelijk(Map<String, String> verwacht, Map<String, String> nu) {
        StringBuilder b = new StringBuilder();
        java.util.TreeSet<String> alle = new java.util.TreeSet<>(verwacht.keySet());
        alle.addAll(nu.keySet());
        for (String k : alle) if (!String.valueOf(verwacht.get(k)).equals(String.valueOf(nu.get(k)))) b.append("\n  ").append(k).append(": ").append(verwacht.get(k)).append(" → ").append(nu.get(k));
        if (b.length() > 0) throw new AssertionError("verschil:" + b);
    }

    interface Werk { void doe() throws Exception; }

    /** Moet mislukken; geeft de melding. */
    static String mislukt(Werk w) {
        try { w.doe(); } catch (Exception e) { return String.valueOf(e.getMessage()); }
        throw new AssertionError("had moeten mislukken");
    }
}
