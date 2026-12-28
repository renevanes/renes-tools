package nl.rene.tools;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** De mappen-app: een gewone map op de computer, met het pad als document-id. {@link #storing} laat een actie mislukken. */
public final class ProefMappen extends DocumentsProvider {
    /** Wat er mislukt: krijgt "maken", "lezen", "schrijven", "weg", "hernoemen" of "lijst" en de naam. */
    interface Storing { boolean mis(String actie, String naam); }

    static final String[] KOLOMMEN = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS};
    static volatile File wortel;
    static volatile Storing storing;

    /** Zo aangemeld bij Android: Robolectric vraagt op de oude manier op (zonder Bundle), en dat weigert DocumentsProvider. */
    public static final class Ingang extends ContentProvider {
        private final ProefMappen echt = new ProefMappen();
        @Override public void attachInfo(Context c, ProviderInfo i) { super.attachInfo(c, i); echt.attachInfo(c, i); }
        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return echt.query(u, p, (Bundle) null, null); }
        @Override public Bundle call(String m, String a, Bundle b) { return echt.call(m, a, b); }
        @Override public ParcelFileDescriptor openFile(Uri u, String m) throws FileNotFoundException { return echt.openFile(u, m); }
        @Override public String getType(Uri u) { return echt.getType(u); }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }

    private static File f(String id) { return new File(wortel, id); }

    private static void kan(String actie, String id) throws FileNotFoundException {
        Storing s = storing;
        if (s != null && s.mis(actie, id.substring(id.lastIndexOf('/') + 1))) throw new FileNotFoundException("storing: " + actie);
    }

    private static void rij(MatrixCursor m, String id) {
        File f = f(id);
        MatrixCursor.RowBuilder r = m.newRow();
        r.add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, f.getName())
                .add(Document.COLUMN_SIZE, f.isDirectory() ? null : f.length()).add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
                .add(Document.COLUMN_MIME_TYPE, f.isDirectory() ? Document.MIME_TYPE_DIR : "application/octet-stream").add(Document.COLUMN_FLAGS, 0);
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor queryRoots(String[] p) { return new MatrixCursor(new String[0]); }

    @Override public Cursor queryDocument(String id, String[] p) throws FileNotFoundException {
        if (!f(id).exists()) throw new FileNotFoundException(id);
        MatrixCursor m = new MatrixCursor(p == null ? KOLOMMEN : p);
        rij(m, id);
        return m;
    }

    @Override public Cursor queryChildDocuments(String id, String[] p, String volgorde) throws FileNotFoundException {
        kan("lijst", id);
        MatrixCursor m = new MatrixCursor(p == null ? KOLOMMEN : p);
        File[] k = f(id).listFiles();
        if (k == null) throw new FileNotFoundException(id);
        for (File x : k) rij(m, id + "/" + x.getName());
        return m;
    }

    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal s) throws FileNotFoundException {
        kan(mode.contains("w") ? "schrijven" : "lezen", id);
        return ParcelFileDescriptor.open(f(id), ParcelFileDescriptor.parseMode(mode));
    }

    @Override public String createDocument(String ouder, String mime, String naam) throws FileNotFoundException {
        kan("maken", naam);
        File f = new File(f(ouder), naam);
        for (int i = 1; f.exists(); i++) f = new File(f(ouder), naam + " (" + i + ")");
        try {
            if (Document.MIME_TYPE_DIR.equals(mime) ? !f.mkdir() : !f.createNewFile()) throw new FileNotFoundException(naam);
        } catch (IOException e) { throw new FileNotFoundException(e.getMessage()); }
        return ouder + "/" + f.getName();
    }

    @Override public void deleteDocument(String id) throws FileNotFoundException {
        kan("weg", id);
        AppBackup.wipe(f(id));
    }

    @Override public String renameDocument(String id, String naam) throws FileNotFoundException {
        kan("hernoemen", id);
        String nieuw = id.substring(0, id.lastIndexOf('/') + 1) + naam;
        if (f(nieuw).exists() || !f(id).renameTo(f(nieuw))) throw new FileNotFoundException(naam);
        return nieuw;
    }

    @Override public boolean isChildDocument(String ouder, String id) { return id.equals(ouder) || id.startsWith(ouder + "/"); }
}
