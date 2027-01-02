package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentProviderClient;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.DeadObjectException;
import android.os.RemoteException;
import android.provider.DocumentsContract;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowContentProviderClient;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.Reflector;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;

/**
 * De telefoon ruimt de mappen-app (Google Drive) op terwijl Tools ermee bezig is. Gewoon verbonden stopte Android Tools dan
 * mee; nu mislukt alleen de backup, telt hij nergens als gelukt, en lukt de volgende poging weer.
 */
@Config(shadows = MappenAppGestoptTest.Verbinding.class)
public final class MappenAppGestoptTest extends BackupProef {
    /** De mappen-app is opgeruimd: elke vraag via een losse verbinding geeft DeadObjectException, zoals Android dan doet. */
    static volatile boolean gestopt;
    /** Telt op als de mappen-app stopte en meteen weer startte: verbindingen van daarvoor doen het niet meer, nieuwe wel. */
    static volatile int ronde;
    /** Bij de lijst van een map met dit in het adres stopt de mappen-app terwijl Tools de rijen leest. */
    static volatile String lijstStopt;

    /** Zo doet Android het dan: geen fout, alleen "geen rijen meer", en de plek staat weer vóór de eerste rij. */
    static final class HalveLijst extends CursorWrapper {
        HalveLijst(Cursor c) { super(c); }
        @Override public boolean moveToNext() { gestopt = true; return false; }
        @Override public int getPosition() { return -1; }
    }

    @ForType(ContentProviderClient.class)
    interface Echt {
        @Direct Cursor query(Uri u, String[] p, Bundle v, CancellationSignal s) throws RemoteException;
        @Direct Bundle call(String a, String w, String g, Bundle b) throws RemoteException;
        @Direct AssetFileDescriptor openAssetFile(Uri u, String m, CancellationSignal s) throws RemoteException, FileNotFoundException;
        @Direct String getType(Uri u) throws RemoteException;
    }

    @Implements(ContentProviderClient.class)
    public static class Verbinding extends ShadowContentProviderClient {
        @RealObject ContentProviderClient echt;
        private final int van = ronde;
        private Echt leeft() throws RemoteException {
            if (gestopt || van != ronde) throw new DeadObjectException();
            return Reflector.reflector(Echt.class, echt);
        }
        @Implementation protected Cursor query(Uri u, String[] p, Bundle v, CancellationSignal s) throws RemoteException {
            Cursor c = leeft().query(u, p, v, s);
            return lijstStopt != null && u.toString().contains(lijstStopt) ? new HalveLijst(c) : c;
        }
        @Implementation protected Bundle call(String a, String w, String g, Bundle b) throws RemoteException { return leeft().call(a, w, g, b); }
        @Implementation protected AssetFileDescriptor openAssetFile(Uri u, String m, CancellationSignal s) throws RemoteException, FileNotFoundException { return leeft().openAssetFile(u, m, s); }
        @Implementation protected String getType(Uri u) throws RemoteException { return leeft().getType(u); }
    }

    @Before public void mappenAppDraait() { weerTerug(); }

    private String logboek() throws Exception { File f = App.file(c); return f.isFile() ? new String(lees(f), StandardCharsets.UTF_8) : ""; }

    private DoelMap.Dest dest() { return new DoelMap.Dest(c.getContentResolver(), map); }

    /** Vanaf de eerste keer dat deze actie op een naam met dit stuk erin komt, is de mappen-app weg. Hernoemen is dan ook niet gebeurd. */
    private static void stopBij(String actie, String stuk) {
        ProefMappen.storing = (a, naam) -> {
            if (!a.equals(actie) || !naam.contains(stuk)) return false;
            gestopt = true;
            return a.equals("hernoemen");
        };
    }

    private static void weerTerug() { ProefMappen.storing = null; gestopt = false; lijstStopt = null; }

    private int archieven() {
        int n = 0;
        for (File f : kinderen(new File(backups, Secure.DIR))) if (f.getName().endsWith(".rtb")) n++;
        return n;
    }

    /** Weghalen door een gestopte app mag nooit gelukt lijken (Android zelf geeft dan true terug). */
    @Test public void wegIsNooitStilGelukt() throws Exception {
        DoelMap.Dest d = dest();
        DoelMap.schrijf(d, d.dir("Notities", true), "een.txt", "text/plain", "hallo");
        assertFalse(d.weg());
        d.nogDaar();
        gestopt = true;
        try { DocumentsContract.deleteDocument(d.cr, adres("Notities/een.txt")); fail("leek gelukt"); } catch (MapBron.Gestopt goed) { }
        try { d.cr.openInputStream(adres("Notities/een.txt")); fail(); } catch (MapBron.Gestopt goed) { }
        try { d.list(d.root()); fail(); } catch (MapBron.Gestopt goed) { }
        assertTrue(new File(backups, "Notities/een.txt").isFile());
        // De mappen-app draait alweer, maar deze verbinding vertrouwt niets meer; een nieuwe wel
        weerTerug();
        assertTrue(d.weg());
        try { DoelMap.rename(d, adres("Notities/een.txt"), "twee.txt"); fail(); } catch (MapBron.Gestopt goed) { }
        assertTrue(dest().dir("Notities", false).kids.containsKey("een.txt"));
    }

    /** Gestopt zonder dat er iets gevraagd is (een open bestand merkt het niet): weg() vraagt het zelf. */
    @Test public void wegVraagtHetZelf() throws Exception {
        DoelMap.Dest d = dest();
        assertFalse(d.weg()); // nog niet verbonden
        d.root();
        gestopt = true;
        try { d.nogDaar(); fail(); } catch (MapBron.Gestopt goed) { }
        weerTerug();
        assertTrue(d.weg());
    }

    /** Een bestand vervangen: stopt de mappen-app ertussen, dan blijft het vorige staan en is de melding de echte reden. */
    @Test public void vervangenHoudtHetVorige() throws Exception {
        DoelMap.Dest d = dest();
        DoelMap.DestDir m = d.dir("Notities", true);
        DoelMap.schrijf(d, m, "een.txt", "text/plain", "oud");
        stopBij("schrijven", "een.txt.rt-tmp");
        try { DoelMap.schrijf(d, m, "een.txt", "text/plain", "nieuw"); fail(); }
        catch (Exception e) { assertTrue(String.valueOf(e.getMessage()), e.getMessage().contains(MapBron.GESTOPT)); }
        assertEquals("oud", new String(lees(new File(backups, "Notities/een.txt")), StandardCharsets.UTF_8));
    }

    /** Op verschillende plekken in de backup: nooit een archief dat af lijkt, de nachtelijke taak probeert het opnieuw, en dan lukt het. */
    @Test public void backupMisluktEnKomtTerug() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        for (String[] plek : new String[][]{{"maken", ""}, {"schrijven", Blokken.PART}, {"schrijven", ".rtb.part"}, {"hernoemen", ".rtb.part"}}) {
            later();
            stopBij(plek[0], plek[1]);
            JSONObject r = backup(c);
            String waar = plek[0] + " " + plek[1] + ": " + r;
            assertTrue(waar, gestopt);
            assertTrue(waar, AllBackupJob.nietGelukt(r));
            assertFalse(waar, r.optBoolean("stopped"));
            assertFalse(waar, AllBackup.busy || AllBackup.running.get());
            assertEquals(waar, 0, archieven());
            weerTerug();
        }
        assertTrue(logboek(), logboek().contains("mappen-app gestopt"));
        later();
        JSONObject r = backup(c);
        assertNotNull(r.toString(), r.optString("archive", null));
        assertFalse(r.toString(), AllBackupJob.nietGelukt(r));
        assertEquals(1, archieven());
    }

    /** Opruimen: stopt ermee (niet duizend fouten), telt niet als af, en gaat de volgende keer verder. */
    @Test public void opruimenGaatLaterVerder() throws Exception {
        DoelMap.Dest d = dest();
        for (String top : new String[]{Notes.DIR, Contacts.DIR, Calls.DIR, Sms.DIR}) for (int i = 0; i < 5; i++) DoelMap.schrijf(d, d.dir(top + "/m" + i, true), "x.txt", "text/plain", "x");
        int[] n = {0};
        ProefMappen.storing = (a, naam) -> { if (a.equals("lijst") && ++n[0] == 9) gestopt = true; return false; };
        JSONObject r = BackupMap.run(c, true, true);
        assertTrue(r.toString(), r.getBoolean("stopped"));
        assertTrue(r.toString(), r.getInt("errors") <= 1);
        assertEquals(0, BackupMap.prefs(c).getInt("doneVersion", 0));
        assertTrue(logboek(), logboek().contains("nog niet af (mappen-app gestopt"));
        assertFalse(AllBackup.busy);
        weerTerug();
        r = BackupMap.run(c, true, true);
        assertFalse(r.toString(), r.getBoolean("stopped"));
        assertTrue(r.toString(), r.getInt("overgeslagen") > 0);
        assertEquals(BackupMap.VERSION, BackupMap.prefs(c).getInt("doneVersion", 0));
    }

    /** Stopt de mappen-app tijdens het lezen van een lijst, dan lijkt die nooit gewoon leeg. */
    @Test public void halveLijstLijktNooitCompleet() throws Exception {
        DoelMap.Dest d = dest();
        DoelMap.schrijf(d, d.dir(Secure.DIR, true), "backup-2026-12-01_0330.rtb", "application/octet-stream", "x");
        DoelMap.schrijf(d, d.dir(Notes.DIR, true), "x.txt", "text/plain", "x");
        assertEquals(1, Herstel.scan(c).getJSONArray("archives").length());
        lijstStopt = Secure.DIR;
        try { Herstel.scan(c); fail("leek een lege map"); } catch (MapBron.Gestopt goed) { }
        weerTerug();
        lijstStopt = Secure.DIR;
        try { Secure.space(c); fail("leek een lege map"); } catch (MapBron.Gestopt goed) { }
        weerTerug();
        lijstStopt = Notes.DIR;
        JSONObject r = BackupMap.run(c, true, true);
        assertTrue(r.toString(), r.getBoolean("stopped"));
        assertEquals(0, BackupMap.prefs(c).getInt("doneVersion", 0));
    }

    /** Start de mappen-app meteen weer, dan blijft er van de mislukte backup geen half archief achter. */
    @Test public void halfArchiefGaatWeg() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        boolean[] al = {false};
        ProefMappen.storing = (a, naam) -> { if (!al[0] && a.equals("schrijven") && naam.contains(Blokken.PART)) { al[0] = true; ronde++; } return false; };
        JSONObject r = backup(c);
        assertTrue(r.toString(), al[0] && AllBackupJob.nietGelukt(r));
        for (File f : kinderen(new File(backups, Secure.DIR))) assertFalse(f.getName(), f.getName().contains(".rtb"));
    }

    /** De oude leesbare kopie weghalen: stopt de mappen-app daarbij, dan blijft onthouden dat het nog moet. */
    @Test public void leesbareKopieWordtNietVergeten() throws Exception {
        DoelMap.Dest d = dest();
        DoelMap.schrijf(d, d.dir(AiSleepBackup.SLEEP_DIR + "/1796166000000", true), "c1796166000001.m4a", "audio/mp4", "x");
        Secure.prefs(c).edit().putBoolean("plain_written_sleep", true).commit();
        stopBij("lijst", "1796166000000");
        AiSleepBackup.removePlain(c, map, "sleep");
        assertTrue(gestopt);
        assertTrue(Secure.prefs(c).getBoolean("plain_written_sleep", false));
        weerTerug();
        AiSleepBackup.removePlain(c, map, "sleep");
        assertFalse(Secure.prefs(c).getBoolean("plain_written_sleep", false));
        assertFalse(new File(backups, AiSleepBackup.SLEEP_DIR + "/1796166000000/c1796166000001.m4a").exists());
    }

    /** Terugzetten leest bewust met de gewone verbinding. */
    @Test public void terugzettenGewoonVerbonden() {
        assertEquals(null, BlokOpslag.voor(c).dest.bron);
        assertEquals(c.getContentResolver(), BlokOpslag.voor(c).dest.cr);
        assertNotNull(dest().bron);
    }
}
