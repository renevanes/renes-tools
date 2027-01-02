package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.ContentProvider;
import android.content.ContentProviderClient;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.DeadObjectException;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import java.io.FileNotFoundException;

/**
 * De mappen-app achter de backup-map (Google Drive, OneDrive, een map op de telefoon), los verbonden. Met een gewone
 * ContentResolver is Tools aan die app gekoppeld zolang er een lijst of bestand van open is: ruimt de telefoon de
 * mappen-app op, dan stopt Android Tools mee ("depends on provider in dying proc"), midden in de backup. Zo niet: Tools
 * blijft draaien en krijgt een fout ({@link Gestopt}).
 * Daarna doet deze verbinding het nooit meer, ook niet als de mappen-app alweer draait: wat er vlak ervoor geschreven is,
 * kan verloren zijn, dus mag er niets meer hernoemd of weggehaald worden. De volgende poging begint met een nieuwe.
 * Geen echte ContentProvider (staat niet in het manifest): alleen zo past hij in {@link ContentResolver#wrap}.
 */
final class MapBron extends ContentProvider {
    static final String GESTOPT = Taal.T("De app van je backup-map stopte onverwacht; probeer het zo opnieuw");

    static final class Gestopt extends IllegalStateException { Gestopt() { super(GESTOPT); } }

    final ContentResolver cr;
    private final String bron;
    private ContentProviderClient client;
    private volatile boolean weg;

    MapBron(ContentResolver cr, String bron) { this.cr = cr; this.bron = bron; }

    /** Pas bij het eerste gebruik verbinden: dat kan de mappen-app starten. */
    private synchronized ContentProviderClient client() {
        if (weg) throw new Gestopt();
        if (client == null) client = cr.acquireUnstableContentProviderClient(bron);
        if (client == null) throw new IllegalStateException("Backup-map niet leesbaar");
        return client;
    }

    private RuntimeException fout(RemoteException e) {
        if (!(e instanceof DeadObjectException)) return new IllegalStateException("Backup-map niet leesbaar", e);
        weg = true;
        sluit();
        return new Gestopt();
    }

    /** Klaar met de backup-map: de mappen-app niet langer vasthouden (anders pas als het geheugen wordt opgeruimd). Een volgende vraag verbindt opnieuw. */
    synchronized void sluit() {
        if (client != null) client.close();
        client = null;
    }

    /** Is de mappen-app gestopt sinds deze verbinding begon? Vraagt het hem ook echt (een open bestand merkt het niet altijd). */
    boolean weg() {
        ContentProviderClient c;
        synchronized (this) { c = client; }
        if (weg || c == null) return weg;
        try { c.getType(new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(bron).build()); }
        catch (DeadObjectException e) { weg = true; }
        catch (RemoteException | RuntimeException ignored) { } // hij antwoordde, alleen niet op deze vraag
        return weg;
    }

    @Override public Cursor query(Uri u, String[] kolommen, Bundle vraag, CancellationSignal s) {
        try { return client().query(u, kolommen, vraag, s); } catch (RemoteException e) { throw fout(e); }
    }

    @Override public AssetFileDescriptor openAssetFile(Uri u, String mode, CancellationSignal s) throws FileNotFoundException {
        try { return client().openAssetFile(u, mode, s); } catch (RemoteException e) { throw fout(e); }
    }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode, CancellationSignal s) throws FileNotFoundException {
        try { return client().openFile(u, mode, s); } catch (RemoteException e) { throw fout(e); }
    }

    /** Maken, hernoemen, verplaatsen en weghalen (DocumentsContract). Nooit stil null: dan leek weghalen gelukt. */
    @Override public Bundle call(String authority, String wat, String arg, Bundle extra) {
        try { return client().call(authority, wat, arg, extra); } catch (RemoteException e) { throw fout(e); }
    }

    @Override public String getType(Uri u) {
        try { return client().getType(u); } catch (RemoteException e) { throw fout(e); }
    }

    // Verplicht, maar een mappen-app kent ze niet
    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return query(u, p, null, null); }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
