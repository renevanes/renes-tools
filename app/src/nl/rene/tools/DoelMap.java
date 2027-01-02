package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.webkit.MimeTypeMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * De backup-map die Rene kiest (Storage Access Framework): mappen opvragen, maken, hernoemen en controleren.
 * Een gedeeld onderdeel van de basis: alle backups (WhatsApp, Alles back-uppen, facturen, …) schrijven hierheen.
 * De gekozen map staat (om historische redenen) in het instellingenbestand "wabackup".
 */
final class DoelMap {
    private static final String PREFS = "wabackup";

    private DoelMap() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }


    static final class Child { final String docId; final long size; final long mod; final boolean dir;
        Child(String i, long s, long m, boolean d) { docId = i; size = s; mod = m; dir = d; } }

    static final class DestDir {
        Uri uri; String path = "";
        final Map<String, Child> kids = new HashMap<>();
        /** Namen die meer dan één keer in deze map staan (kan op Google Drive): alle exemplaren, voor het opruimen. */
        final Map<String, List<Child>> dups = new HashMap<>();
    }

    /**
     * Eén slot voor het maken van mappen in de backup-map (en voor het opruimen ervan): de nachtelijke taken lopen
     * tegelijk, en twee taken die dezelfde map maken, gaven op Google Drive twee mappen met dezelfde naam.
     */
    static final java.util.concurrent.locks.ReentrantLock FOLDER_LOCK = new java.util.concurrent.locks.ReentrantLock();

    /**
     * Welke van twee items met dezelfde naam telt. Map boven bestand (daar staat de backup in; het bestand gaat bij het
     * opruimen opzij als naam~datum); daarna bij bestanden de nieuwste, bij mappen de map met de
     * meeste inhoud (die telt het opruimen vooraf); gelijk: de laagste document-id (altijd dezelfde keuze).
     */
    static boolean better(Child a, Child b, Map<String, Integer> sizes) {
        if (a.dir != b.dir) return a.dir; // een map telt (een bestand met dezelfde naam gaat bij het opruimen opzij)
        if (!a.dir) { if (a.mod != b.mod) return a.mod > b.mod; }
        else if (sizes != null) {
            int sa = sizes.containsKey(a.docId) ? sizes.get(a.docId) : -1, sb = sizes.containsKey(b.docId) ? sizes.get(b.docId) : -1;
            if (sa != sb) return sa > sb;
        }
        return a.docId.compareTo(b.docId) < 0;
    }

    /** Doelmap met cache: één opvraging per map. */
    static final class Dest {
        /** Via MapBron: stopt de mappen-app, dan stopt Android Tools niet mee. bron is null bij {@link #lezen}. */
        final ContentResolver cr; final MapBron bron; final Uri tree;
        final Map<String, DestDir> cache = new HashMap<>();
        final Map<String, DocumentWrite.Session> documentWrites = new HashMap<>();
        /** Als er een versleuteld archief wordt gemaakt, gaan alle bestanden daarin in plaats van in de map. */
        final Secure.Zip zip;
        Dest(ContentResolver r, Uri t) { this(r, t, Secure.CAPTURE.get(), true); }
        private Dest(ContentResolver r, Uri t, Secure.Zip z, boolean los) {
            bron = los ? new MapBron(r, t.getAuthority()) : null;
            cr = los ? ContentResolver.wrap(bron) : r;
            tree = t; zip = z;
        }
        /** Altijd de echte map, ook terwijl er een archief gemaakt wordt (voor de grote bestanden naast het archief). */
        static Dest echt(ContentResolver r, Uri t) { return new Dest(r, t, null, true); }
        /**
         * Om terug te zetten: gewoon verbonden, zoals elk ander bestand. Stopt de mappen-app midden in een bestand, dan lijkt
         * dat hier soms al afgelopen; liever dat Android Tools dan stopt dan een half bestand terugzetten.
         */
        static Dest lezen(ContentResolver r, Uri t) { return new Dest(r, t, null, false); }

        /** Stopte de mappen-app intussen? Dan is niet zeker dat het laatste er echt staat, en lukt hier niets meer. */
        boolean weg() { return bron != null && bron.weg(); }

        /** Klaar: de mappen-app loslaten. */
        void sluit() { if (bron != null) bron.sluit(); }

        /** Na lezen of kopiëren, vóór de uitkomst telt: een bestand van een gestopte mappen-app kan te vroeg ophouden. */
        void nogDaar() { if (weg()) throw new MapBron.Gestopt(); }

        Cursor vraag(Uri u, String... kolommen) {
            return bron != null ? bron.query(u, kolommen, null, null) : cr.query(u, kolommen, null, null, null);
        }

        /**
         * De volgende rij van een lijst; altijd zo, nooit kaal moveToNext(). Stopt de mappen-app tijdens het lezen, dan zegt
         * Android gewoon "geen rijen meer" en zou een halve of lege lijst compleet lijken.
         */
        boolean volgende(Cursor c) {
            if (c.moveToNext()) return true;
            if (c.getPosition() >= c.getCount()) return false;
            nogDaar();
            throw new IllegalStateException("Backup-map niet leesbaar");
        }

        /** Dezelfde map met een nieuwe verbinding (de mappen-app start dan opnieuw). */
        Dest opnieuw() { return new Dest(bron.cr, tree, null, true); }

        DestDir root() throws Exception {
            DestDir d = cache.get("");
            if (d == null) {
                d = new DestDir();
                if (zip != null) { cache.put("", d); return d; }
                d.uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
                try { list(d); }
                catch (SecurityException e) { throw hasGrant(cr, tree) ? e : new SecurityException(NO_ACCESS); }
                cache.put("", d);
            }
            return d;
        }

        void list(DestDir d) throws Exception { list(d, 60); }

        void list(DestDir d, int laadPogingen) throws Exception {
            Uri q = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(d.uri));
            Cursor c = null;
            // Google Drive geeft soms eerst een deel ("nog aan het laden"): even wachten en opnieuw, anders zou een map
            // leeg of onvolledig lijken (en zou er een dubbele bij komen)
            for (int i = 0; ; i++) {
                c = vraag(q, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE);
                if (c == null) throw new Exception("Backup-map niet leesbaar");
                android.os.Bundle ex = c.getExtras();
                if (ex == null || !ex.getBoolean(DocumentsContract.EXTRA_LOADING, false)) break;
                c.close();
                // Een grote map (WhatsApp-media, grote bestanden) laadt bij Google Drive soms lang: tot een halve minuut wachten
                if (i >= laadPogingen) throw new Exception("De backup-map is nog aan het laden; probeer het zo opnieuw");
                try { Thread.sleep(500); } catch (InterruptedException e) { throw new Exception("Gestopt"); }
            }
            try {
                d.kids.clear(); d.dups.clear();
                while (volgende(c)) {
                    boolean isDir = Document.MIME_TYPE_DIR.equals(c.getString(4));
                    String name = c.getString(1);
                    if (name == null) continue;
                    Child ch = new Child(c.getString(0), c.isNull(2) ? -1 : c.getLong(2), c.isNull(3) ? 0 : c.getLong(3), isDir);
                    Child had = d.kids.get(name);
                    if (had == null) { d.kids.put(name, ch); continue; }
                    List<Child> all = d.dups.get(name);
                    if (all == null) { all = new ArrayList<>(); all.add(had); d.dups.put(name, all); }
                    all.add(ch);
                }
            } finally { c.close(); }
            // Dubbele namen: altijd dezelfde keuze (bij mappen de map met de meeste inhoud)
            for (Map.Entry<String, List<Child>> e : d.dups.entrySet()) {
                Map<String, Integer> sizes = null;
                for (Child x : e.getValue()) if (x.dir) { sizes = countKids(e.getValue()); break; }
                Child best = null;
                for (Child x : e.getValue()) if (best == null || better(x, best, sizes)) best = x;
                d.kids.put(e.getKey(), best);
            }
        }

        /** De map met deze naam (ook als er per ongeluk een bestand met dezelfde naam naast staat). */
        Child dirChild(DestDir parent, String name) throws Exception {
            Child ch = parent.kids.get(name);
            if (ch == null || ch.dir) return ch;
            List<Child> all = parent.dups.get(name);
            if (all == null) return ch;
            Map<String, Integer> sizes = countKids(all);
            Child best = null;
            for (Child x : all) if (x.dir && (best == null || better(x, best, sizes))) best = x;
            return best == null ? ch : best;
        }

        /** Hoeveel er in elke (dubbele) map staat. */
        Map<String, Integer> countKids(List<Child> l) {
            Map<String, Integer> m = new HashMap<>();
            for (Child x : l) {
                if (!x.dir) continue;
                Uri q = DocumentsContract.buildChildDocumentsUriUsingTree(tree, x.docId);
                try (Cursor c = vraag(q, Document.COLUMN_DOCUMENT_ID)) { m.put(x.docId, c == null ? 0 : c.getCount()); }
                catch (MapBron.Gestopt e) { throw e; }
                catch (Exception e) { m.put(x.docId, 0); }
            }
            return m;
        }

        /** Map op relatief pad; null als hij niet bestaat en create false is. */
        DestDir dir(String rel, boolean create) throws Exception {
            DestDir d = cache.get(rel);
            if (d != null) return d;
            if (zip != null) { d = new DestDir(); d.path = rel; cache.put(rel, d); return d; }
            int i = rel.lastIndexOf('/');
            DestDir parent = i < 0 ? root() : dir(rel.substring(0, i), create);
            if (parent == null) return null;
            String name = i < 0 ? rel : rel.substring(i + 1);
            Child ch = dirChild(parent, name);
            d = new DestDir();
            if (ch == null && create) ch = createDir(this, parent, name);
            if (ch != null && ch.dir) {
                d.uri = DocumentsContract.buildDocumentUriUsingTree(tree, ch.docId);
                list(d);
            } else if (create) {
                throw new Exception("Map maken lukt niet: " + name);
            } else {
                return null;
            }
            d.path = rel;
            cache.put(rel, d);
            return d;
        }
    }

    /**
     * Map maken zonder dubbelen: onder het slot de bovenliggende map opnieuw inlezen (een andere taak, of Google Drive met
     * vertraging, kan hem intussen al gemaakt hebben), pas dan maken, en daarna nakijken. Staan er toch twee, dan blijft
     * de gekozen map en gaat een lege die wij net maakten meteen weer weg.
     */
    static Child createDir(Dest dest, DestDir parent, String name) throws Exception {
        boolean locked = false;
        try { locked = FOLDER_LOCK.tryLock(60, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        try {
            relist(dest, parent);
            Child ch = dest.dirChild(parent, name);
            if (ch != null && ch.dir) return ch;
            Uri u = create(dest, parent.uri, Document.MIME_TYPE_DIR, name);
            if (u == null) throw new Exception("Map maken lukt niet: " + name);
            String mine = DocumentsContract.getDocumentId(u);
            relist(dest, parent);
            ch = dest.dirChild(parent, name);
            if (ch == null || !ch.dir) { ch = new Child(mine, 0, 0, true); parent.kids.put(name, ch); }
            else if (!mine.equals(ch.docId)) {
                // Een andere taak (of een eerdere, nog niet zichtbare map) was ons voor: onze lege map weer weg
                try { DocumentsContract.deleteDocument(dest.cr, DocumentsContract.buildDocumentUriUsingTree(dest.tree, mine)); relist(dest, parent); Child again = dest.dirChild(parent, name); if (again != null && again.dir) ch = again; }
                catch (Exception ignored) { }
            }
            return ch;
        } finally { if (locked) FOLDER_LOCK.unlock(); }
    }

    /**
     * De map opnieuw inlezen en samenvoegen met wat deze ronde zelf al schreef (een trage lijst van Google Drive kan
     * net geschreven bestanden nog missen; die blijven dan bekend).
     */
    static void relist(Dest dest, DestDir parent) throws Exception {
        DestDir fresh = new DestDir();
        fresh.uri = parent.uri;
        dest.list(fresh);
        for (Map.Entry<String, Child> e : fresh.kids.entrySet()) parent.kids.put(e.getKey(), e.getValue());
        parent.dups.putAll(fresh.dups);
    }

    /** Bestandsnaam die ook op USB-sticks en SD-kaarten (FAT) kan. */
    static String safeName(String n) {
        StringBuilder b = new StringBuilder(n.length());
        for (char ch : n.toCharArray()) b.append(ch < 32 || "\"*/:<>?\\|".indexOf(ch) >= 0 ? '_' : ch);
        return b.toString();
    }

    static String mime(String name) {
        int i = name.lastIndexOf('.');
        String m = i < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(i + 1).toLowerCase());
        return m != null ? m : "application/octet-stream";
    }

    static final String NO_ACCESS = "Geen toegang meer tot je backup-map. Kies de map opnieuw bij Instellingen → Backup-map.";

    /** Heeft de app (nog) blijvende schrijftoegang tot deze map? Android of de mappen-app kan die intrekken. */
    static boolean hasGrant(ContentResolver cr, Uri tree) {
        try {
            for (android.content.UriPermission p : cr.getPersistedUriPermissions())
                if (p.isWritePermission() && p.getUri().equals(tree)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    /**
     * Sommige mappen-apps (zoals Google Drive) geven na maken of hernoemen een adres terug dat niet via de gekozen
     * map loopt. Daar heeft de app geen toegang toe ("Permission Denial … ACTION_OPEN_DOCUMENT"). Altijd via de map.
     */
    static Uri inTree(Uri tree, Uri u) {
        if (u == null || tree == null) return u;
        try {
            if (!String.valueOf(u.getAuthority()).equals(tree.getAuthority())) return u;
            return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getDocumentId(u));
        } catch (Exception e) { return u; }
    }

    static Uri create(Dest dest, Uri parent, String mime, String name) throws Exception {
        if(Document.MIME_TYPE_DIR.equals(mime))return createVerified(dest,parent,mime,name);
        try { return inTree(dest.tree, DocumentsContract.createDocument(dest.cr, parent, mime, name)); }
        catch(NullPointerException emptyReply) { throw new java.io.IOException(DocumentWrite.NO_REPLY,emptyReply); }
    }

    static Uri createVerified(Dest dest, Uri parent, String mime, String name) throws Exception {
        String id=documentWrite(dest,parent).create(name,mime);
        return DocumentsContract.buildDocumentUriUsingTree(dest.tree,id);
    }

    static Uri renameVerified(Dest dest, Uri parent, Uri doc, String name) throws Exception {
        String id=documentWrite(dest,parent).rename(DocumentsContract.getDocumentId(doc),name);
        return id==null?null:DocumentsContract.buildDocumentUriUsingTree(dest.tree,id);
    }

    private static DocumentWrite.Session documentWrite(Dest dest,Uri parent) {
        String id=DocumentsContract.getDocumentId(parent);
        DocumentWrite.Session session=dest.documentWrites.get(id);
        if(session==null) { session=new DocumentWrite.Session(new DocumentStore(dest,parent));dest.documentWrites.put(id,session); }
        return session;
    }

    static final class DocumentStore implements DocumentWrite.Store {
        final Dest dest; final Uri parent;
        DocumentStore(Dest dest,Uri parent) { this.dest=dest;this.parent=parent; }
        public List<DocumentWrite.Entry> list() throws Exception {
            List<DocumentWrite.Entry> entries=new ArrayList<>();
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(dest.tree,DocumentsContract.getDocumentId(parent));
            try(Cursor c=dest.vraag(children,Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE)) {
                if(c==null)throw new java.io.IOException("De backup-map kan niet worden gelezen. Kies de map opnieuw bij Instellingen → Backup-map.");
                while(dest.volgende(c))entries.add(new DocumentWrite.Entry(c.getString(0),c.getString(1),c.getString(2)));
            }
            return entries;
        }
        public String create(String name,String mime) throws Exception {
            Uri u=DocumentsContract.createDocument(dest.cr,parent,mime,name);
            return u==null?null:DocumentsContract.getDocumentId(u);
        }
        public String rename(String id,String name) throws Exception {
            Uri u=DocumentsContract.renameDocument(dest.cr,DocumentsContract.buildDocumentUriUsingTree(dest.tree,id),name);
            return u==null?null:DocumentsContract.getDocumentId(u);
        }
    }

    static Uri rename(Dest dest, Uri u, String to) throws Exception {
        return inTree(dest.tree, DocumentsContract.renameDocument(dest.cr, u, to));
    }

    /** Gaat de fout over toegang tot de map (dan helpt opnieuw kiezen)? */
    static boolean accessErr(Exception e) {
        return e instanceof SecurityException || String.valueOf(e.getMessage()).contains("Permission Denial") || NO_ACCESS.equals(e.getMessage());
    }

    /** Leesbare melding voor een fout bij de backup-map. */
    static String folderMsg(Context c, Exception e) {
        if (accessErr(e)) {
            Uri t = destUri(c);
            if (t == null || !hasGrant(c.getContentResolver(), t)) return NO_ACCESS;
            return String.valueOf(t.getAuthority()).startsWith("com.google.android.apps.docs")
                    ? "Google Drive geeft de app geen toegang tot je backup-map. Kies de map opnieuw, of kies een map op je telefoon."
                    : "De backup-map geeft de app geen toegang. Kies de map opnieuw bij Instellingen → Backup-map.";
        }
        return e.getMessage() == null ? "Backup-map: schrijven lukt niet" : "Backup-map: " + Tekst.kap(e.getMessage(), 160);
    }

    /**
     * Staat een map uit deze bron bij een bekende clouddienst (Google Drive, OneDrive, Dropbox, Nextcloud, …)? Die laadt
     * via internet; een onbekende bron telt als op de telefoon (zoals vroeger: geen eis van een verbinding).
     */
    static boolean cloud(String authority) {
        if (authority == null) return false;
        String a = authority.toLowerCase(java.util.Locale.ROOT);
        for (String w : new String[]{"com.google.android.apps.docs", "skydrive", "onedrive", "dropbox", "nextcloud", "owncloud", "me.proton", "pcloud", "mega.privacy"})
            if (a.contains(w)) return true;
        return false;
    }

    /** Rene koos een map in de mappenkiezer: gebruiken, of zeggen waarom dat niet kan. */
    static void gekozen(android.app.Activity a, Uri map) {
        if (map == null) return; // weggetikt
        String fout = kies(a, map);
        if (!fout.isEmpty()) android.widget.Toast.makeText(a, Taal.tx(a, fout), android.widget.Toast.LENGTH_LONG).show();
    }

    /** De gekozen map (ACTION_OPEN_DOCUMENT_TREE) wordt de backup-map. Geeft "" of waarom het niet kan (Nederlands, voor Taal.tx). */
    static String kies(Context c, Uri map) {
        String tid = "";
        try { tid = DocumentsContract.getTreeDocumentId(map); } catch (Exception ignored) { }
        if (tid.startsWith("primary:Android/media/com.whatsapp")) return Taal.T("Kies een map buiten de WhatsApp-map");
        try {
            c.getContentResolver().takePersistableUriPermission(map, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            prefs(c).edit().putString("dest", map.toString()).apply();
            AllBackupJob.ensureScheduled(c); // elke nacht (standaard aan) kan nu echt lopen
            return "";
        } catch (Exception e) { return Taal.T("Deze map kan niet worden gebruikt"); }
    }

    /** Eén tekstbestand in de backup-map zetten; het vorige blijft staan tot het nieuwe er helemaal is. */
    static void schrijf(Dest dest, DestDir dir, String naam, String mime, String tekst) throws Exception {
        try (Sms.Out w = Sms.open(dest, dir, naam, mime)) { w.write(tekst); w.done(); }
    }

    static Uri destUri(Context c) {
        String s = prefs(c).getString("dest", null);
        return s == null ? null : Uri.parse(s);
    }

    static String destName(Context c) {
        Uri t = destUri(c);
        if (t == null) return null;
        if (!hasGrant(c.getContentResolver(), t)) return "(map niet meer bereikbaar)";
        try (Cursor cur = c.getContentResolver().query(
                DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t)),
                new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) { }
        return "(map niet meer bereikbaar)";
    }

}
