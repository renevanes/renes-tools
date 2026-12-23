package nl.rene.tools;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * De backup-controle met een proef-terugzetten (is de backup echt leesbaar?): elke maand vanzelf via de haak van Alles
 * back-uppen ({@link AllBackupHaak#dagelijks}) en met de hand vanuit de interface. De uitkomst staat in het
 * instellingenbestand van het onderhoud ({@link Care#prefs}, sleutels {@code check} en {@code checkAt}).
 */
final class BackupControle {
    private BackupControle() { }

    static final java.util.concurrent.atomic.AtomicBoolean checking = new java.util.concurrent.atomic.AtomicBoolean(false);

    static JSONObject backupCheck(Context c) {
        if (!checking.compareAndSet(false, true)) {
            try { return new JSONObject(Care.prefs(c).getString("check", "{}")); } catch (Exception e) { return new JSONObject(); }
        }
        try { return backupCheckNow(c); } finally { checking.set(false); }
    }

    private static JSONObject backupCheckNow(Context c) {
        JSONObject o = new JSONObject();
        JSONArray items = new JSONArray();
        boolean ok = true;
        StringBuilder sum = new StringBuilder();
        try {
            Uri tree = DoelMap.destUri(c);
            if (tree == null) { add(items, "Backup-map", false, "Er is geen backup-map gekozen"); ok = false; }
            else {
                String dn = DoelMap.destName(c);
                boolean reach = dn != null && !dn.startsWith("(map niet");
                add(items, "Backup-map", reach, reach ? dn : "Niet meer bereikbaar (map weg, USB-stick of SD-kaart los, of toegang ingetrokken). Kies de map opnieuw");
                ok &= reach;
                // Laatste volledige backup
                String last = AllBackup.prefs(c).getString("last", null);
                if (last == null) { add(items, "Laatste backup", false, "Nog nooit een volledige backup gemaakt"); ok = false; }
                else {
                    JSONObject l = new JSONObject(last);
                    long days = (System.currentTimeMillis() - l.optLong("t")) / Care.DAY;
                    int failed = 0;
                    java.util.Iterator<String> it = l.keys();
                    while (it.hasNext()) { JSONObject r = l.optJSONObject(it.next()); if (r != null && r.has("ok") && !r.optBoolean("ok")) failed++; }
                    boolean fine = days <= 7 && failed == 0;
                    add(items, "Laatste backup", fine, days + (days == 1 ? " dag" : " dagen") + " geleden" + (failed > 0 ? ", " + failed + " onderdeel mislukt" : ""));
                    ok &= fine;
                    sum.append("Laatste backup ").append(days).append(days == 1 ? " dag" : " dagen").append(" geleden. ");
                }
                if (reach) {
                    String t = Secure.on(c) ? testEncrypted(c, tree) : testPlain(c, tree);
                    boolean good = t.startsWith("✓");
                    add(items, "Proef-terugzetten", good, t.replaceFirst("^[✓✗] ", ""));
                    ok &= good;
                    sum.append(t);
                }
            }
        } catch (Throwable e) { add(items, "Controle", false, "Controle mislukt: " + e.getMessage()); ok = false; }
        try {
            o.put("t", System.currentTimeMillis()).put("ok", ok).put("items", items).put("summary", sum.toString().trim());
            Care.prefs(c).edit().putLong("checkAt", System.currentTimeMillis()).putString("check", o.toString()).apply();
        } catch (Exception ignored) { }
        return o;
    }

    static void add(JSONArray a, String what, boolean ok, String msg) {
        try { a.put(new JSONObject().put("what", what).put("ok", ok).put("msg", msg)); } catch (Exception ignored) { }
    }

    /** Zonder versleuteling: notities.json teruglezen en de nieuwste contacten-vCard openen (zonder iets toe te voegen). */
    static String testPlain(Context c, Uri tree) throws Exception {
        DoelMap.Dest d = new DoelMap.Dest(c.getContentResolver(), tree);
        StringBuilder r = new StringBuilder();
        DoelMap.DestDir nd = d.dir(Notes.DIR, false);
        DoelMap.Child nf = nd == null ? null : nd.kids.get("notities.json");
        if (nf != null) {
            JSONArray a = new JSONArray(read(c, tree, nf.docId));
            r.append("Notities leesbaar (").append(a.length()).append("). ");
        } else r.append("Geen notities-backup gevonden. ");
        DoelMap.DestDir cd = d.dir(Contacts.DIR, false);
        String newest = null; DoelMap.Child cf = null;
        if (cd != null) for (java.util.Map.Entry<String, DoelMap.Child> e : cd.kids.entrySet())
            if (e.getKey().matches("contacten-\\d{4}-\\d{2}-\\d{2}\\.vcf") && (newest == null || e.getKey().compareTo(newest) > 0)) { newest = e.getKey(); cf = e.getValue(); }
        if (cf != null) {
            int n = countCards(c, tree, cf.docId);
            if (n == 0) return "✗ De contacten-backup (" + newest + ") is leeg of onleesbaar";
            r.append("Contacten leesbaar (").append(n).append(" in ").append(newest).append(").");
        }
        if (nf == null && cf == null) return "✗ Geen notities- of contacten-backup gevonden om te testen";
        return "✓ " + r.toString().trim();
    }

    private static boolean isPartial(String name) { Rotate.F p = Rotate.parse(name); return p != null && p.partial; }

    /** Met versleuteling: het nieuwste archief openen met de bewaarde sleutel en de notities eruit lezen. */
    static String testEncrypted(Context c, Uri tree) throws Exception {
        DoelMap.Dest d = new DoelMap.Dest(c.getContentResolver(), tree);
        DoelMap.DestDir vd = d.dir(Secure.DIR, false);
        String newest = null; DoelMap.Child f = null;
        if (vd != null) for (java.util.Map.Entry<String, DoelMap.Child> e : vd.kids.entrySet())
            if (e.getKey().endsWith(".rtb") && !isPartial(e.getKey()) && (newest == null || e.getKey().compareTo(newest) > 0)) { newest = e.getKey(); f = e.getValue(); }
        // Alleen onvolledige archieven (de nachtelijke backup werd steeds gestopt): dan daarvan het nieuwste
        if (f == null && vd != null) for (java.util.Map.Entry<String, DoelMap.Child> e : vd.kids.entrySet())
            if (e.getKey().endsWith(".rtb") && (newest == null || e.getKey().compareTo(newest) > 0)) { newest = e.getKey(); f = e.getValue(); }
        if (f == null) return "✗ Geen versleuteld archief gevonden in " + Secure.DIR;
        if (Secure.broken(c)) return "✗ De sleutel voor versleutelde backups is kwijt; stel versleutelen opnieuw in (Alles back-uppen)";
        Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, f.docId);
        try {
            String[] r = Secure.verify(c, u).split("\\|");
            int notes = Integer.parseInt(r[1]);
            return "✓ Archief " + newest + " geopend: " + r[0] + " bestanden" + (notes >= 0 ? ", notities leesbaar (" + notes + ")" : "");
        } catch (Exception e) { return "✗ " + newest + ": " + (e.getMessage() == null ? "niet te openen" : e.getMessage()); }
    }

    /** Aantal contacten in een vCard, regel voor regel (zonder alles in het geheugen te laden). */
    static int countCards(Context c, Uri tree, String docId) throws Exception {
        Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        int n = 0, end = 0;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getContentResolver().openInputStream(u), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) { if (line.trim().equalsIgnoreCase("BEGIN:VCARD")) n++; else if (line.trim().equalsIgnoreCase("END:VCARD")) end++; }
        }
        return n == end ? n : 0; // afgebroken bestand telt als onleesbaar
    }

    static String read(Context c, Uri tree, String docId) throws Exception {
        Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) throw new Exception("niet te openen");
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > 20_000_000) throw new Exception("bestand is te groot om te testen"); }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
