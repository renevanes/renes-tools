package nl.rene.tools;

import nl.rene.kern.Regio;
import nl.rene.kern.ZoekWoorden;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SMS-backup: leest de eigen sms-berichten van de telefoon (de sms-database die Android zelf
 * bijhoudt), toont ze in de app en exporteert ze naar de gekozen backup-map. Twee bestanden:
 * een herstelbaar XML-bestand in het formaat van "SMS Backup & Restore", en per gesprek een
 * leesbare HTML-pagina. Alleen lezen; er wordt niets op de telefoon gewijzigd.
 */
final class Sms {

    private Sms() { }

    static final String PREFS = "sms";
    static final String DIR = "SMS backup";
    static final Uri SMS_URI = Uri.parse("content://sms");

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    // ---------- bericht ----------

    static final class Msg {
        long id, threadId, date, dateSent;
        String address, body, contactName, serviceCenter;
        int type, read, status = -1, protocol;
    }

    static List<Msg> read(Context c) { return read(c, null, null); }

    /** Zoals {@link #read(Context)}, alleen de berichten die bij selectie (bijv. "thread_id=?") passen. */
    static List<Msg> read(Context c, String selectie, String[] args) {
        List<Msg> out = new ArrayList<>();
        String[] cols = {"_id", "thread_id", "address", "date", "date_sent", "body", "type", "read", "status", "service_center", "protocol"};
        try (Cursor cur = c.getContentResolver().query(SMS_URI, cols, selectie, args, "date ASC")) {
            if (cur == null) return out;
            int iId = cur.getColumnIndex("_id"), iTh = cur.getColumnIndex("thread_id"), iAddr = cur.getColumnIndex("address"),
                    iDate = cur.getColumnIndex("date"), iDs = cur.getColumnIndex("date_sent"), iBody = cur.getColumnIndex("body"),
                    iType = cur.getColumnIndex("type"), iRead = cur.getColumnIndex("read"), iStatus = cur.getColumnIndex("status"),
                    iSc = cur.getColumnIndex("service_center"), iProto = cur.getColumnIndex("protocol");
            while (cur.moveToNext()) {
                Msg m = new Msg();
                m.id = iId >= 0 ? cur.getLong(iId) : 0;
                m.threadId = iTh >= 0 ? cur.getLong(iTh) : 0;
                m.address = iAddr >= 0 ? cur.getString(iAddr) : null;
                m.date = iDate >= 0 ? cur.getLong(iDate) : 0;
                m.dateSent = iDs >= 0 ? cur.getLong(iDs) : 0;
                m.body = iBody >= 0 ? cur.getString(iBody) : null;
                m.type = iType >= 0 ? cur.getInt(iType) : 0;
                m.read = iRead >= 0 ? cur.getInt(iRead) : 1;
                m.status = iStatus >= 0 && !cur.isNull(iStatus) ? cur.getInt(iStatus) : -1;
                m.serviceCenter = iSc >= 0 ? cur.getString(iSc) : null;
                m.protocol = iProto >= 0 && !cur.isNull(iProto) ? cur.getInt(iProto) : 0;
                out.add(m);
            }
        }
        return out;
    }

    // ---------- namen uit contacten ----------

    private static Map<String, String> names;
    private static long namesAt;

    static synchronized Map<String, String> names(Context c) {
        if (names != null && System.currentTimeMillis() - namesAt < 5 * 60 * 1000L) return names;
        // Zonder toestemming niets cachen, anders blijven namen weg nadat de gebruiker die net geeft.
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return new HashMap<>();
        Map<String, String> m = new HashMap<>();
        try (Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                String k = numKey(cur.getString(0));
                if (k != null && !m.containsKey(k)) m.put(k, cur.getString(1));
            }
        } catch (Exception ignored) { }
        names = m; namesAt = System.currentTimeMillis();
        return m;
    }

    private static String numKey(String n) {
        if (n == null) return null;
        String d = n.replaceAll("[^0-9]", "");
        return d.length() < 6 ? null : d.substring(Math.max(0, d.length() - 9));
    }

    static String nameFor(Context c, String address) {
        if (address == null || address.isEmpty()) return "Onbekend";
        String k = numKey(address);
        String n = k == null ? null : names(c).get(k);
        return n != null ? n : address;
    }

    // ---------- gesprekken groeperen ----------

    static final class Conv {
        long threadId, last, lastId;
        String address, name, lastText;
        int count;
    }

    static List<Conv> conversations(Context c, List<Msg> msgs) {
        Map<Long, Conv> map = new HashMap<>();
        List<Conv> order = new ArrayList<>();
        for (Msg m : msgs) {
            Conv cv = map.get(m.threadId);
            if (cv == null) {
                cv = new Conv();
                cv.threadId = m.threadId;
                cv.address = m.address;
                cv.name = nameFor(c, m.address);
                map.put(m.threadId, cv);
                order.add(cv);
            }
            cv.count++;
            if (m.date >= cv.last) { cv.last = m.date; cv.lastText = m.body; if (cv.address == null) cv.address = m.address; }
        }
        order.sort((a, b) -> Long.compare(b.last, a.last));
        return order;
    }

    /** Het zuivere deel van de gesprekkenlijst (los van Android, getest in SmsTest). */
    static final class Gesprekken {
        private Gesprekken() { }

        /**
         * Gesprekken uit berichten zonder tekst (Prestaties: de lijst hoeft niet elke sms-tekst van de telefoon te lezen).
         * rijen = nieuwste eerst (date DESC); per gesprek telt het aantal, en de nieuwste geeft tijd, id en (als die er is)
         * het adres. Namen en tekst vult de aanroeper in. Zuiver (getest in SmsTest).
         */
        static List<Conv> groepeerNieuwsteEerst(List<Msg> rijen) {
            Map<Long, Conv> map = new HashMap<>();
            List<Conv> order = new ArrayList<>();
            for (Msg m : rijen) {
                Conv cv = map.get(m.threadId);
                if (cv == null) {
                    cv = new Conv();
                    cv.threadId = m.threadId; cv.last = m.date; cv.lastId = m.id; cv.address = m.address;
                    map.put(m.threadId, cv);
                    order.add(cv);
                } else if (cv.address == null) cv.address = m.address;
                cv.count++;
            }
            order.sort((a, b) -> Long.compare(b.last, a.last));
            return order;
        }

        /** Hooguit zoveel ?-tekens in één vraag aan de sms-database (SQLite heeft een grens). */
        static final int PER_VRAAG = 400;

        /** De id's in stukken van hooguit PER_VRAAG. */
        static List<List<Long>> stukken(List<Long> ids) {
            List<List<Long>> uit = new ArrayList<>();
            for (int i = 0; i < ids.size(); i += PER_VRAAG) uit.add(ids.subList(i, Math.min(ids.size(), i + PER_VRAAG)));
            return uit;
        }

        /** Selectie "_id IN (?,?,…)" voor één stuk; de waarden gaan apart mee (args). */
        static String inVraag(int n) {
            StringBuilder sel = new StringBuilder("_id IN (");
            for (int j = 0; j < n; j++) sel.append(j == 0 ? "?" : ",?");
            return sel.append(')').toString();
        }

        /** Hoe lang de laatste tekst in de lijst mag zijn (één regel op het scherm). */
        static final int LAATSTE_TEKST = 200;

        static String kort(String s) {
            if (s == null) return "";
            if (s.length() <= LAATSTE_TEKST) return s;
            int n = LAATSTE_TEKST;
            if (Character.isHighSurrogate(s.charAt(n - 1))) n--; // geen half teken (emoji)
            return s.substring(0, n) + "…";
        }
    }

    /** De gesprekken voor de lijst: eerst alleen nummers en tijden, daarna alleen de tekst van het laatste bericht per gesprek. */
    static List<Conv> conversationsLicht(Context c) {
        List<Msg> rijen = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(SMS_URI, new String[]{"_id", "thread_id", "address", "date"}, null, null, "date DESC")) {
            while (cur != null && cur.moveToNext()) {
                Msg m = new Msg();
                m.id = cur.getLong(0); m.threadId = cur.getLong(1); m.address = cur.getString(2); m.date = cur.getLong(3);
                rijen.add(m);
            }
        }
        List<Conv> cv = Gesprekken.groepeerNieuwsteEerst(rijen);
        Map<Long, Conv> perId = new HashMap<>();
        for (Conv x : cv) { x.name = nameFor(c, x.address); perId.put(x.lastId, x); }
        List<Long> ids = new ArrayList<>(perId.keySet());
        for (List<Long> deel : Gesprekken.stukken(ids)) { // niet te veel ?-tekens in één vraag (SQLite)
            String[] args = new String[deel.size()];
            for (int j = 0; j < deel.size(); j++) args[j] = String.valueOf(deel.get(j));
            try (Cursor cur = c.getContentResolver().query(SMS_URI, new String[]{"_id", "body"}, Gesprekken.inVraag(deel.size()), args, null)) {
                while (cur != null && cur.moveToNext()) {
                    Conv x = perId.get(cur.getLong(0));
                    if (x != null) x.lastText = Gesprekken.kort(cur.getString(1));
                }
            }
        }
        return cv;
    }

    // ---------- JSON voor de app ----------

    static String conversationsJson(Context c) throws Exception {
        List<Conv> cv = conversationsLicht(c);
        JSONArray a = new JSONArray();
        for (Conv x : cv) {
            JSONObject o = new JSONObject();
            o.put("thread", x.threadId);
            o.put("name", x.name);
            o.put("count", x.count);
            o.put("last", x.last);
            o.put("lastText", x.lastText == null ? "" : x.lastText);
            a.put(o);
        }
        JSONObject r = new JSONObject();
        r.put("conversations", a);
        int totaal = 0;
        for (Conv x : cv) totaal += x.count;
        r.put("total", totaal); // al geteld: niet nog eens alle sms'jes opvragen
        return r.toString();
    }

    static int countTotal(Context c) {
        try (Cursor cur = c.getContentResolver().query(SMS_URI, new String[]{"_id"}, null, null, null)) {
            return cur == null ? 0 : cur.getCount();
        } catch (Exception e) { return 0; }
    }

    private static JSONObject msgJson(Msg m) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", m.id);
        o.put("me", m.type == 2 || m.type == 4 || m.type == 5 || m.type == 6);
        o.put("t", m.date);
        o.put("text", m.body == null ? "" : m.body);
        o.put("type", m.type);
        return o;
    }

    static String messagesJson(Context c, long threadId) throws Exception {
        List<Msg> all = read(c, "thread_id=?", new String[]{String.valueOf(threadId)}); // alleen dit gesprek, niet alle sms'jes
        JSONArray a = new JSONArray();
        for (Msg m : all) if (m.threadId == threadId) a.put(msgJson(m));
        return a.toString();
    }

    /**
     * Zoeken in de tekst van alle sms'jes, nieuwste eerst, hooguit {@link Zoeken#MAX} treffers. De database filtert al
     * voor (LIKE), alleen de kolommen die nodig zijn komen mee, en lezen stopt zodra er genoeg zijn: niet meer bij
     * elke zoekopdracht alle berichten met tekst inlezen (Prestaties, 03-12-2026). Java controleert elke treffer zelf
     * (hoofdletters buiten ASCII, zoals É/é, kent LIKE niet: dan alleen het Java-deel).
     */
    static String searchJson(Context c, String q) throws Exception {
        String ql = q.toLowerCase();
        String like = Zoeken.like(ZoekWoorden.langste(q));
        Map<Long, String> nm = new HashMap<>();
        JSONArray a = new JSONArray();
        String[] cols = {"_id", "thread_id", "address", "date", "body", "type"};
        Cursor vraag;
        try { vraag = c.getContentResolver().query(SMS_URI, cols, like == null ? null : Zoeken.SELECTIE, like == null ? null : new String[]{like}, "date DESC"); }
        catch (IllegalArgumentException | android.database.SQLException e) { vraag = c.getContentResolver().query(SMS_URI, cols, null, null, "date DESC"); } // een telefoon die LIKE … ESCAPE weigert: alleen het Java-deel
        try (Cursor cur = vraag) {
            while (cur != null && cur.moveToNext() && a.length() < Zoeken.MAX) {
                String body = cur.getString(4);
                if (!Zoeken.past(body, ql)) continue;
                Msg m = new Msg();
                m.id = cur.getLong(0); m.threadId = cur.getLong(1); m.address = cur.getString(2); m.date = cur.getLong(3);
                m.body = body; m.type = cur.getInt(5);
                String naam = nm.get(m.threadId);
                if (naam == null && !nm.containsKey(m.threadId)) { naam = nameFor(c, m.address); nm.put(m.threadId, naam); }
                JSONObject o = msgJson(m);
                o.put("name", naam);
                o.put("thread", m.threadId);
                a.put(o);
            }
        }
        return a.toString();
    }

    /** Het zuivere deel van zoeken (los van Android, getest in SmsTest). */
    static final class Zoeken {
        private Zoeken() { }
        static final int MAX = 200;
        static final String SELECTIE = "body LIKE ? ESCAPE '\\'";

        /** Patroon voor LIKE (met % en _ ontsnapt), of null als de zoektekst iets anders dan ASCII bevat. */
        static String like(String q) {
            if (q == null) return null;
            StringBuilder b = new StringBuilder("%");
            for (int i = 0; i < q.length(); i++) {
                char ch = q.charAt(i);
                if (ch > 126 || ch < 32) return null; // LIKE kent alleen hoofdletters in ASCII: dan alles in Java
                if (ch == '%' || ch == '_' || ch == '\\') b.append('\\');
                b.append(ch);
            }
            return b.append('%').toString();
        }

        /** Of de tekst alle woorden van de zoektekst bevat, in elke volgorde (ZoekWoorden), ongeacht hoofdletters. */
        static boolean past(String body, String ql) { return ZoekWoorden.past(body, ql); }
    }

    // ---------- export ----------

    /**
     * Escapet tekst voor zowel XML-attributen als HTML-tekst. Regeleindes en tabs worden
     * numerieke entiteiten (anders verliest een XML-parser ze in een attribuut bij het
     * herstellen), en in XML 1.0 verboden stuurtekens worden weggelaten, zodat het hele
     * backupbestand leesbaar blijft.
     */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '&': b.append("&amp;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&#39;"); break;
                case '\n': b.append("&#10;"); break;
                case '\r': b.append("&#13;"); break;
                case '\t': b.append("&#9;"); break;
                default:
                    // Stuurtekens die XML 1.0 niet toestaat, overslaan (kunnen niet escaped worden).
                    if (ch < 0x20) break;
                    b.append(ch);
            }
        }
        return b.toString();
    }

    static String safeName(String n) {
        if (n == null) return "gesprek";
        StringBuilder b = new StringBuilder();
        for (char ch : n.trim().toCharArray()) b.append(Character.isLetterOrDigit(ch) || ch == '-' || ch == '+' ? ch : '_');
        String r = b.toString().replaceAll("_+", "_").replaceAll("^_|_$", "");
        if (r.isEmpty()) r = "gesprek";
        return r.length() > 60 ? r.substring(0, 60) : r;
    }

    interface Progress { void step(int done, int total); }

    /** Exporteert alle sms naar de backup-map: één XML (herstelbaar) en per gesprek een HTML-pagina. */
    static int export(Context c, Progress p) throws Exception {
        Uri tree = DoelMap.destUri(c);
        if (tree == null) throw new Exception("Kies eerst een backup-map (Instellingen)");
        List<Msg> all = read(c);
        if (all.isEmpty()) throw new Exception("Geen sms-berichten gevonden op deze telefoon");
        DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), tree);
        DoelMap.DestDir dir = dest.dir(DIR, true);

        // 1. Herstelbaar XML-bestand (formaat van SMS Backup & Restore)
        SimpleDateFormat rd = new SimpleDateFormat("d MMM yyyy HH:mm:ss", Locale.US);
        SimpleDateFormat stamp = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String xmlName = "sms-" + stamp.format(new Date()) + ".xml";
        try (Sms.Out w = open(dest, dir, xmlName, "text/xml")) {
            w.write("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n");
            w.write("<smses count=\"" + all.size() + "\" backup_set=\"renes-tools\" backup_date=\"" + System.currentTimeMillis() + "\">\n");
            int i = 0;
            for (Msg m : all) {
                w.write("  <sms protocol=\"" + m.protocol + "\" address=\"" + esc(m.address) + "\" date=\"" + m.date
                        + "\" type=\"" + m.type + "\" subject=\"null\" body=\"" + esc(m.body) + "\" toa=\"null\" sc_toa=\"null\""
                        + " service_center=\"" + (m.serviceCenter == null ? "null" : esc(m.serviceCenter)) + "\" read=\"" + m.read
                        + "\" status=\"" + m.status + "\" locked=\"0\" date_sent=\"" + m.dateSent
                        + "\" readable_date=\"" + esc(rd.format(new Date(m.date))) + "\" contact_name=\"" + esc(nameFor(c, m.address)) + "\" />\n");
                if ((++i % 200) == 0) p.step(i, all.size());
            }
            w.write("</smses>\n");
            w.done(); // pas nu vervangt het nieuwe bestand het oude
        }

        // 2. Leesbare HTML per gesprek + index
        List<Conv> convs = conversations(c, all);
        Map<Long, List<Msg>> byThread = new HashMap<>();
        for (Msg m : all) {
            List<Msg> l = byThread.get(m.threadId);
            if (l == null) { l = new ArrayList<>(); byThread.put(m.threadId, l); }
            l.add(m);
        }
        SimpleDateFormat day = Regio.df(c, "EEEE d MMMM yyyy");
        SimpleDateFormat hm = Regio.df(c, "HH:mm");
        SimpleDateFormat full = Regio.df(c, "d MMM yyyy HH:mm");
        java.util.Set<String> used = new java.util.HashSet<>();
        used.add("index"); // het overzicht heet index.html: een gesprek met de naam "index" mag dat niet overschrijven
        StringBuilder idx = new StringBuilder();
        idx.append("<!DOCTYPE html><html lang=nl><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>")
                .append("<title>Sms-berichten</title><style>").append(CSS).append("</style><header><h1>Sms-berichten</h1><small>Gemaakt door Tools op ")
                .append(esc(full.format(new Date()))).append(" · ").append(all.size()).append(" berichten</small></header><main><ul>");
        int done = 0;
        for (Conv cv : convs) {
            String file = safeName(cv.name);
            if (!used.add(file.toLowerCase())) file = file + "-" + cv.threadId;
            file = file + ".html";
            try (Sms.Out w = open(dest, dir, file, "text/html")) {
                w.write("<!DOCTYPE html><html lang=nl><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>");
                w.write(esc(cv.name));
                w.write("</title><style>" + CSS + "</style><header><h1>" + esc(cv.name) + "</h1><small>" + cv.count
                        + " berichten · <a style='color:#fff' href='index.html'>alle gesprekken</a></small></header><main>");
                String lastDay = "";
                List<Msg> l = byThread.get(cv.threadId);
                for (Msg m : l) {
                    String dd = day.format(new Date(m.date));
                    if (!dd.equals(lastDay)) { w.write("<div class=cl></div><div class=d><span>" + esc(dd) + "</span></div>"); lastDay = dd; }
                    boolean me = m.type == 2 || m.type == 4 || m.type == 5 || m.type == 6;
                    w.write("<div class='m" + (me ? " me" : "") + "'>");
                    if (m.body != null) w.write(esc(m.body));
                    w.write("<span class=t>" + hm.format(new Date(m.date)) + "</span></div>");
                }
                w.write("<div class=cl></div></main></html>");
                w.done(); // pas nu vervangt het nieuwe bestand het oude
            }
            idx.append("<li><a href='").append(esc(file)).append("'>").append(esc(cv.name)).append("</a><small>")
                    .append(cv.count).append(" berichten · ").append(esc(full.format(new Date(cv.last)))).append("</small></li>");
            p.step(all.size(), all.size());
            done++;
        }
        idx.append("</ul></main></html>");
        try (Sms.Out w = open(dest, dir, "index.html", "text/html")) { w.write(idx.toString()); w.done(); }

        prefs(c).edit().putLong("lastExport", System.currentTimeMillis()).putInt("lastCount", all.size()).apply();
        return all.size();
    }

    /**
     * Bestand in de backup-map schrijven. Alles gaat eerst naar een tijdelijk bestand; pas na {@link Out#done()}
     * (de aanroeper heeft alles geschreven) vervangt het het echte bestand. Gaat er onderweg iets mis (volle
     * SD-kaart, losgetrokken USB-stick, een fout bij het verzamelen), dan blijft het vorige bestand gewoon staan.
     */
    static Out open(DoelMap.Dest dest, DoelMap.DestDir dir, String name, String mime) throws Exception {
        if (dest.zip != null) { Writer zw = dest.zip.writer(dir.path, name); return new ZipOut(zw, dest.zip, dest.zip.lastPath); }
        String tmpName = name + ".rt-tmp";
        // Vorige keer onderbroken tussen "oud opzij" en "nieuw op zijn plek": het oude terugzetten
        DoelMap.Child aside = dir.kids.remove(name + ".rt-old");
        if (aside != null && !aside.dir) {
            Uri au = DocumentsContract.buildDocumentUriUsingTree(dest.tree, aside.docId);
            // Na een onderbroken kopie kan de definitieve naam een half bestand zijn. Bewaar de vorige backup.
            DoelMap.Child partial = dir.kids.get(name);
            if (partial != null && dir.kids.containsKey(tmpName)) {
                if (partial.dir || !DocumentsContract.deleteDocument(dest.cr, DocumentsContract.buildDocumentUriUsingTree(dest.tree, partial.docId)))
                    throw new java.io.IOException("De vorige backup is bewaard; het onvolledige bestand kan niet worden verwijderd");
                dir.kids.remove(name);
            }
            if (!dir.kids.containsKey(name)) {
                Uri back = DoelMap.renameVerified(dest, dir.uri, au, name);
                if (back == null) throw new java.io.IOException("De vorige backup staat nog als " + name + ".rt-old; herstellen lukt niet");
                dir.kids.put(name, new DoelMap.Child(DocumentsContract.getDocumentId(back), aside.size, aside.mod, false));
            } else if (!DocumentsContract.deleteDocument(dest.cr, au))
                throw new java.io.IOException("De vorige backup kan niet worden opgeruimd");
        }
        DoelMap.Child stale = dir.kids.remove(tmpName);
        if (stale != null && !stale.dir) try { DocumentsContract.deleteDocument(dest.cr, DocumentsContract.buildDocumentUriUsingTree(dest.tree, stale.docId)); } catch (Exception ignored) { }
        // octet-stream: anders plakt Android de extensie er nog eens achter (notities.json.rt-tmp.json)
        Uri tmp = DoelMap.createVerified(dest, dir.uri, "application/octet-stream", tmpName);
        if (tmp == null) throw new Exception("Bestand maken lukt niet: " + name);
        OutputStream o;
        SecurityException denied = null;
        try { o = dest.cr.openOutputStream(tmp, "w"); } catch (SecurityException e) { o = null; denied = e; } catch (Exception e) { o = null; }
        if (o == null) { try { DocumentsContract.deleteDocument(dest.cr, tmp); } catch (Exception ignored) { } if (denied != null) throw denied; throw new Exception("Schrijven lukt niet: " + name); }
        return new SafeWriter(o, dest, dir, name, mime, tmp);
    }

    /** Schrijver voor de backup-map: na alles schrijven done() aanroepen, dan pas telt het. */
    static class Out extends Writer {
        final Writer w;
        boolean ok;
        Out(Writer w) { this.w = w; }
        /** Alles is geschreven: bij sluiten mag het het echte bestand worden. */
        void done() { ok = true; }
        @Override public void write(char[] b, int off, int len) throws java.io.IOException { w.write(b, off, len); }
        @Override public void write(String s, int off, int len) throws java.io.IOException { w.write(s, off, len); }
        @Override public void flush() throws java.io.IOException { w.flush(); }
        @Override public void close() throws java.io.IOException { w.close(); }
    }

    /** In het versleutelde archief: niet afgerond = als onvolledig gemarkeerd (terugzetten biedt het dan niet aan). */
    static final class ZipOut extends Out {
        private final Secure.Zip zip; private final String path;
        ZipOut(Writer w, Secure.Zip zip, String path) { super(w); this.zip = zip; this.path = path; }
        @Override public void close() throws java.io.IOException { w.close(); if (!ok && path != null) zip.bad.add(path); }
    }

    /**
     * Schrijft naar het tijdelijke bestand. Bij sluiten na done(): het oude opzij zetten, het nieuwe de echte naam
     * geven, dan pas het oude weg. Zonder done() (er ging iets mis): het tijdelijke bestand weg, het oude blijft.
     */
    static final class SafeWriter extends Out {
        private final DoelMap.Dest dest; private final DoelMap.DestDir dir; private final String name, mime; private final Uri tmp;
        private boolean failed, closed;

        SafeWriter(OutputStream o, DoelMap.Dest dest, DoelMap.DestDir dir, String name, String mime, Uri tmp) {
            super(new java.io.BufferedWriter(new OutputStreamWriter(o, StandardCharsets.UTF_8), 1 << 16));
            this.dest = dest; this.dir = dir; this.name = name; this.mime = mime; this.tmp = tmp;
        }

        @Override public void write(char[] b, int off, int len) throws java.io.IOException { try { w.write(b, off, len); } catch (java.io.IOException | RuntimeException e) { failed = true; throw e; } }
        @Override public void write(String s, int off, int len) throws java.io.IOException { try { w.write(s, off, len); } catch (java.io.IOException | RuntimeException e) { failed = true; throw e; } }
        @Override public void flush() throws java.io.IOException { try { w.flush(); } catch (java.io.IOException | RuntimeException e) { failed = true; throw e; } }

        @Override public void close() throws java.io.IOException {
            if (closed) return;
            closed = true;
            try { w.close(); } catch (java.io.IOException | RuntimeException e) { failed = true; }
            if (failed || !ok) {
                try { DocumentsContract.deleteDocument(dest.cr, tmp); } catch (Exception ignored) { }
                throw new java.io.IOException(failed ? "Schrijven mislukt (vol of losgekoppeld?); het vorige bestand " + name + " is bewaard"
                        : "Niet afgerond; het vorige bestand " + name + " is bewaard");
            }
            try { commit(); } catch (Exception e) { throw new java.io.IOException("Vervangen van " + name + " mislukt: " + e.getMessage()); }
        }

        private Uri rename(Uri u, String to) throws Exception {
            try { return DoelMap.renameVerified(dest, dir.uri, u, to); } catch (DocumentWrite.UncertainReply | SecurityException | MapBron.Gestopt e) { throw e; } catch (Exception e) { return null; }
        }

        private void commit() throws Exception {
            DoelMap.Child old = dir.kids.get(name);
            Uri oldU = old == null || old.dir ? null : DocumentsContract.buildDocumentUriUsingTree(dest.tree, old.docId);
            // 1. oude opzij (blijft bestaan tot het nieuwe op zijn plek staat)
            Uri aside = null;
            if (oldU != null) {
                aside = rename(oldU, name + ".rt-old");
                if (aside == null) {
                    // Het oude bestand blijft intact als de mappen-app hernoemen niet ondersteunt.
                    throw new java.io.IOException("De backup-map kan bestanden niet veilig vervangen. De vorige backup en het nieuwe tijdelijke bestand zijn bewaard. Kies een map op je telefoon bij Instellingen → Backup-map.");
                }
                dir.kids.remove(name);
            }
            // 2. nieuwe krijgt de naam
            Uri done = rename(tmp, name);
            if (done == null) {
                Uri u = DoelMap.createVerified(dest, dir.uri, mime, name);
                boolean copied = false;
                if (u != null) {
                    try {
                        DocumentWrite.copy(() -> dest.cr.openInputStream(tmp), () -> dest.cr.openOutputStream(u, "w"));
                        dest.nogDaar(); // stopte de mappen-app, dan kan de kopie te kort zijn
                        copied = true;
                    } catch (MapBron.Gestopt e) { throw e; } catch (Exception ignored) { }
                    if (!copied) try { DocumentsContract.deleteDocument(dest.cr, u); } catch (Exception ignored) { }
                }
                if (!copied) {
                    // Terug naar hoe het was
                    if (aside != null) { Uri back = rename(aside, name); if (back != null) dir.kids.put(name, new DoelMap.Child(DocumentsContract.getDocumentId(back), 0, 0, false)); }
                    throw new Exception("het nieuwe bestand staat als " + name + ".rt-tmp");
                }
                try { DocumentsContract.deleteDocument(dest.cr, tmp); } catch (Exception ignored) { }
                done = u;
            }
            dir.kids.put(name, new DoelMap.Child(DocumentsContract.getDocumentId(done), 0, 0, false));
            // 3. oude weg
            if (aside != null) try { DocumentsContract.deleteDocument(dest.cr, aside); } catch (Exception ignored) { }
        }
    }
    static final String CSS = "body{font:15px/1.4 system-ui,sans-serif;background:#ECE5DD;margin:0;color:#111}"
            + "header{background:#1E5AA8;color:#fff;padding:14px 18px;position:sticky;top:0}header h1{margin:0;font-size:19px}"
            + "header small{opacity:.85}main{max-width:820px;margin:0 auto;padding:12px}"
            + ".d{text-align:center;margin:14px 0 8px}.d span{background:#E1F2FB;border-radius:8px;padding:4px 10px;font-size:13px;color:#333}"
            + ".m{max-width:78%;margin:3px 0;padding:6px 9px 4px;border-radius:9px;background:#fff;box-shadow:0 1px 1px rgba(0,0,0,.12);clear:both;float:left;white-space:pre-wrap;word-wrap:break-word}"
            + ".me{float:right;background:#DCF8C6}.t{font-size:11px;color:#777;float:right;margin:4px 0 0 10px}.cl{clear:both}"
            + "ul{list-style:none;padding:0}li{background:#fff;margin:6px 0;border-radius:9px;padding:10px 14px}li a{color:#1E5AA8;font-weight:600;text-decoration:none}li small{display:block;color:#666}";
}
