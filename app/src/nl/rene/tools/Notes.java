package nl.rene.tools;

import nl.rene.kern.Regio;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Notities en lijstjes. De interface beheert de inhoud (JSON); hier wordt hij veilig
 * opgeslagen in de app-map (eerst naar een tijdelijk bestand, dan hernoemen, zodat een
 * onderbroken opslag de vorige versie niet kapotmaakt) en desgewenst als kopie in de
 * backup-map gezet.
 */
final class Notes {

    private Notes() { }

    static final String DIR = "Notities";

    static File file(Context c) { return new File(c.getFilesDir(), "notes.json"); }

    // ----- Vastgezette notities: op het startscherm van Tools ("app") en van de telefoon-skin ("skin") -----

    static android.content.SharedPreferences pinPrefs(Context c) { return c.getSharedPreferences("notepins", Context.MODE_PRIVATE); }

    static JSONArray pinned(Context c, String where) {
        try { return new JSONArray(pinPrefs(c).getString(where, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void setPinned(Context c, String where, String id, boolean on) {
        if (!"app".equals(where) && !"skin".equals(where)) return;
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) return;
        JSONArray a = pinned(c, where), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!id.equals(a.optString(i))) out.put(a.optString(i));
        if (on) out.put(id);
        pinPrefs(c).edit().putString(where, out.toString()).apply();
    }

    /** De vastgezette notities met titel en de eerste open items: [{id, title, open, total, items:[…]}]. Verwijderde notities vallen weg. */
    static String pinnedJson(Context c, String where) {
        JSONArray out = new JSONArray();
        try {
            String raw = load(c);
            JSONArray all = new JSONArray(raw.isEmpty() ? "[]" : raw), ids = pinned(c, where);
            for (int k = 0; k < ids.length(); k++) {
                String id = ids.optString(k);
                for (int i = 0; i < all.length(); i++) {
                    JSONObject n = all.optJSONObject(i);
                    if (n == null || !id.equals(n.optString("id"))) continue;
                    JSONArray items = n.optJSONArray("items"), open = new JSONArray();
                    int total = items == null ? 0 : items.length(), nOpen = 0;
                    if (items != null) for (NoteTree.Row row : NoteTree.rows(items)) {
                        JSONObject it = items.optJSONObject(row.index);
                        if (it == null || it.optBoolean("done")) continue;
                        nOpen++;
                        if (open.length() < 5) open.put(row.indent() + it.optString("text"));
                    }
                    String title = showTitle(n);
                    String body = showText(n);
                    if (body.length() > 120) body = body.substring(0, 120);
                    out.put(new JSONObject().put("id", id).put("title", title.isEmpty() ? "Notitie" : title)
                            .put("open", nOpen).put("total", total).put("items", open)
                            .put("text", body));
                }
            }
        } catch (Exception ignored) { }
        return out.toString();
    }

    static long version(Context c) { return pinPrefs(c).getLong("ver", 1); }

    /** Item afstrepen of terugzetten (vanuit de widget). Geeft true als het gelukt is. */
    static synchronized boolean toggleItem(Context c, String noteId, String itemId) {
        try {
            String raw = load(c);
            if (raw.isEmpty()) return false; // onleesbaar: niets overschrijven
            JSONArray all = new JSONArray(raw);
            for (int i = 0; i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                if (n == null || !noteId.equals(n.optString("id"))) continue;
                JSONArray items = n.optJSONArray("items");
                if (items == null) return false;
                for (int j = 0; j < items.length(); j++) {
                    JSONObject it = items.optJSONObject(j);
                    if (it == null || !itemId.equals(it.optString("id"))) continue;
                    it.put("done", !it.optBoolean("done"));
                    n.put("updated", System.currentTimeMillis());
                    return save(c, all.toString()).isEmpty();
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    /**
     * Wanneer een terugkerend lijstje weer "leeg" moet (alle vinkjes weg), na het vorige moment {@code last}.
     * every: day | week (n = 1 maandag … 7 zondag) | month (n = dag van de maand; korte maanden: de laatste dag).
     * Altijd om 0:00 in de app-zone (Regio.zone). Puur rekenwerk, zodat het op een gewone JVM te testen is.
     */
    static long nextReset(String every, int n, long last, java.util.TimeZone tz) {
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.setTimeInMillis(last);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        for (int i = 0; i < 400; i++) {
            c.add(java.util.Calendar.DAY_OF_MONTH, 1);
            if ("day".equals(every)) return c.getTimeInMillis();
            if ("week".equals(every)) {
                int iso = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 + 1; // maandag = 1
                if (iso == Math.max(1, Math.min(7, n))) return c.getTimeInMillis();
            }
            if ("month".equals(every)) {
                int want = Math.min(Math.max(1, n), c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH));
                if (c.get(java.util.Calendar.DAY_OF_MONTH) == want) return c.getTimeInMillis();
            }
        }
        return Long.MAX_VALUE;
    }

    /** Terugkerende lijstjes die aan de beurt zijn: alle vinkjes weg. Geeft true als er iets veranderde. */
    static synchronized boolean applyRepeats(Context c) {
        try {
            String raw = load(c);
            if (raw.isEmpty()) return false;
            JSONArray all = new JSONArray(raw);
            long now = System.currentTimeMillis();
            boolean changed = false;
            for (int i = 0; i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                JSONObject r = n == null ? null : n.optJSONObject("repeat");
                if (r == null || r.optString("every").isEmpty()) continue;
                long last = r.optLong("last", now);
                if (!r.has("last")) { r.put("last", now); changed = true; continue; }
                if (now < nextReset(r.optString("every"), r.optInt("n", 1), last, Regio.zone(c))) continue;
                JSONArray items = n.optJSONArray("items");
                if (items != null) for (int j = 0; j < items.length(); j++) { JSONObject it = items.optJSONObject(j); if (it != null) it.put("done", false); }
                r.put("last", now);
                n.put("updated", now);
                changed = true;
            }
            return changed && save(c, all.toString()).isEmpty();
        } catch (Exception e) { return false; }
    }

    /** Items toevoegen aan een notitie (vanuit de widget). Geeft true als het gelukt is. */
    static synchronized boolean addItems(Context c, String noteId, java.util.List<String> texts) {
        try {
            String raw = load(c);
            if (raw.isEmpty() || texts.isEmpty()) return false;
            JSONArray all = new JSONArray(raw);
            for (int i = 0; i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                if (n == null || !noteId.equals(n.optString("id"))) continue;
                JSONArray items = n.optJSONArray("items");
                if (items == null) { items = new JSONArray(); n.put("items", items); }
                for (String t : texts) items.put(new JSONObject().put("id", Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1e6), 36))
                        .put("text", t).put("done", false));
                n.put("updated", System.currentTimeMillis());
                return save(c, all.toString()).isEmpty();
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** Eén notitie (of null). */
    static JSONObject note(Context c, String id) {
        try {
            String raw = load(c);
            JSONArray all = new JSONArray(raw.isEmpty() ? "[]" : raw);
            for (int i = 0; i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                if (n != null && id != null && id.equals(n.optString("id"))) return n;
            }
        } catch (Exception ignored) { }
        return null;
    }

    /** Titel in lijsten en de widget: de ingevulde titel, anders de eerste regel van de tekst. */
    static String showTitle(JSONObject n) {
        if (n == null) return "";
        String title = n.optString("title").trim();
        if (!title.isEmpty()) return shorten(title, 80);
        return shorten(firstLine(n.optString("text")), 80);
    }

    /** Tekst onder de titel. Is de titel de eerste regel, dan zonder die regel. */
    static String showText(JSONObject n) {
        if (n == null) return "";
        String text = n.optString("text").trim();
        if (text.isEmpty() || !n.optString("title").trim().isEmpty()) return text;
        int nl = text.indexOf('\n');
        return nl < 0 ? "" : text.substring(nl + 1).trim();
    }

    static String firstLine(String text) {
        if (text == null) return "";
        String s = text.trim();
        int nl = s.indexOf('\n');
        return (nl < 0 ? s : s.substring(0, nl)).trim();
    }

    static String shorten(String s, int max) {
        if (s == null || s.length() <= max) return s == null ? "" : s;
        int sp = s.lastIndexOf(' ', max);
        return (sp >= 40 ? s.substring(0, sp) : s.substring(0, max)).trim();
    }

    /** Alle notities: [{id, title, open}] (voor het kiezen in de widget), nieuwste eerst. */
    static java.util.List<String[]> list(Context c) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        java.util.List<Long> when = new java.util.ArrayList<>();
        try {
            String raw = load(c);
            JSONArray all = new JSONArray(raw.isEmpty() ? "[]" : raw);
            for (int i = 0; i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                if (n == null || n.optString("id").isEmpty()) continue;
                JSONArray items = n.optJSONArray("items");
                int open = 0, total = items == null ? 0 : items.length();
                if (items != null) for (int j = 0; j < items.length(); j++) { JSONObject it = items.optJSONObject(j); if (it != null && !it.optBoolean("done")) open++; }
                String t = showTitle(n);
                long u = n.optLong("updated");
                int at = 0;
                while (at < when.size() && when.get(at) >= u) at++;
                when.add(at, u);
                String sub = total > 0 ? open + " van " + total + " open"
                        : (n.optString("text").trim().isEmpty() ? "geen lijstje" : "notitie");
                out.add(at, new String[]{n.optString("id"), t.isEmpty() ? "Notitie" : t, sub});
            }
        } catch (Exception ignored) { }
        return out;
    }

    static File bak(Context c) { return new File(c.getFilesDir(), "notes.json.bak"); }

    /**
     * Leest de notities. Geeft "[]" als er nog niets is, en "" als het bestand niet te lezen
     * is: de interface slaat dan niets op, zodat de echte notities niet overschreven worden.
     * Valt terug op de vorige versie (notes.json.bak) als het hoofdbestand ontbreekt of kapot is.
     */
    static synchronized String load(Context c) {
        File f = file(c), b = bak(c);
        if (!f.exists() && !b.exists()) return "[]";
        String r = f.exists() ? readValid(f) : null;
        if (r == null && b.exists()) r = readValid(b);
        return r == null ? "" : r;
    }

    private static String readValid(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            String s = new String(b.toByteArray(), StandardCharsets.UTF_8);
            new JSONArray(s);
            return s;
        } catch (Exception e) { return null; }
    }

    /** Slaat de notities op. Geeft "" bij succes, anders een foutmelding. */
    /** Opslaan, maar alleen als de notities sinds versie {@code expected} niet elders veranderd zijn; null = conflict. */
    static final class SaveResult {
        final String error;
        final long version;
        final boolean conflict;
        SaveResult(String error, long version, boolean conflict) {
            this.error = error; this.version = version; this.conflict = conflict;
        }
    }

    static synchronized SaveResult saveIf(Context c, String json, long expected) {
        if (expected > 0 && version(c) != expected) return new SaveResult("", version(c), true);
        String error = save(c, json);
        // De versie hoort bij deze opslag, nooit bij een widgetwijziging na het vrijgeven van dit slot.
        return new SaveResult(error, version(c), false);
    }

    static synchronized String save(Context c, String json) {
        try {
            new JSONArray(json); // alleen geldige JSON opslaan
            File f = file(c), tmp = new File(c.getFilesDir(), "notes.json.tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(json.getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            }
            File b = bak(c);
            if (f.exists()) { b.delete(); if (!f.renameTo(b)) throw new Exception("Opslaan lukt niet"); }
            if (!tmp.renameTo(f)) throw new Exception("Opslaan lukt niet");
            // Volgnummer: zo merken de app en de widgets dat de notities elders veranderd zijn
            pinPrefs(c).edit().putLong("ver", version(c) + 1).apply();
            NoteWidget.refresh(c); // widgets met een lijstje bijwerken (ook na terugzetten van een backup)
            return "";
        } catch (Exception e) {
            return e.getMessage() != null ? e.getMessage() : "Opslaan lukt niet";
        }
    }

    /** Zet een kopie in de backup-map: notities.json (terug te lezen) en notities.txt (leesbaar). */
    static int export(Context c) throws Exception {
        Uri tree = WaBackup.destUri(c);
        if (tree == null) throw new Exception("Kies eerst een backup-map (Instellingen)");
        String json = load(c);
        if (json.isEmpty()) throw new Exception("Notities zijn niet te lezen");
        JSONArray arr = new JSONArray(json);
        WaBackup.Dest dest = new WaBackup.Dest(c.getContentResolver(), tree);
        WaBackup.DestDir dir = dest.dir(DIR, true);
        try (Sms.Out w = Sms.open(dest, dir, "notities.json", "application/json")) { w.write(json); w.done(); }
        SimpleDateFormat df = Regio.df(c, "d MMM yyyy HH:mm");
        try (Sms.Out w = Sms.open(dest, dir, "notities.txt", "text/plain")) {
            w.write("Notities - Tools - " + df.format(new Date()) + "\r\n\r\n");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject n = arr.getJSONObject(i);
                String stored = n.optString("title", "").trim();
                String heading = stored.isEmpty() ? firstLine(n.optString("text", "")) : stored;
                w.write("== " + (heading.isEmpty() ? "Zonder titel" : heading) + " ==\r\n");
                String text = stored.isEmpty() ? showText(n) : n.optString("text", "");
                if (!text.isEmpty()) w.write(text.replace("\n", "\r\n") + "\r\n");
                JSONArray items = n.optJSONArray("items");
                if (items != null) for (NoteTree.Row row : NoteTree.rows(items)) {
                    JSONObject it = items.getJSONObject(row.index);
                    w.write(row.indent() + (it.optBoolean("done") ? "[x] " : "[ ] ") + it.optString("text") + "\r\n");
                }
                w.write("\r\n");
            }
            w.done(); // pas nu vervangt het nieuwe bestand het oude
        }
        return arr.length();
    }
}
