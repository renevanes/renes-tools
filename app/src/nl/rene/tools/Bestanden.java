package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.ZoekWoorden;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bestanden (de bestandsbrowser): het zuivere deel, zonder Android. Een pad uit de interface is altijd een plek (de map van
 * een opslag, bijv. de interne opslag of een SD-kaart) plus een pad daarbinnen; {@link #binnen} zorgt dat het na het
 * oplossen van ".." en symbolische links binnen die plek blijft en niet in de prullenbak van Tools ligt.
 *
 * De prullenbak staat per plek in de map {@link #PRUL} (op dezelfde opslag, dus naar de prullenbak = hernoemen, ook bij
 * grote bestanden): elk weggegooid bestand of elke map onder een eigen id, met {@link #INDEX} erbij (waar het vandaan kwam,
 * wanneer). Na het ingestelde aantal dagen ruimt {@link #opruimen} het op. De map staat op de opslag van de telefoon zelf en
 * gaat dus niet mee in de backups van Tools.
 */
final class Bestanden {
    static final String PREFS = "bestanden";
    static final String PRUL = ".Tools-prullenbak", INDEX = "index.json";
    static final int MAX_LIJST = 5000, MAX_PRUL = 2000;
    /** Keuzes voor het aantal dagen in de prullenbak. */
    static final int[] DAGEN = {1, 7, 14, 30, 60, 90};
    static final int STANDAARD_DAGEN = 30;
    static final long DAG = 86_400_000L;

    static final class Fout extends Exception { Fout(String m) { super(m); } }

    private Bestanden() { }

    // ---------- paden ----------

    /** Het bestand bij pad (relatief, met /) binnen de plek root; nooit erbuiten en nooit in de prullenbak. */
    static File binnen(File root, String pad) throws Fout {
        if (root == null) throw new Fout(Taal.T("Deze plek bestaat niet meer"));
        String p = pad == null ? "" : pad;
        if (p.indexOf('\0') >= 0 || p.length() > 4000) throw new Fout(Taal.T("Onbekend bestand"));
        try {
            File r = root.getCanonicalFile();
            File f = p.isEmpty() || "/".equals(p) ? r : new File(r, p).getCanonicalFile();
            if (!f.equals(r) && !f.getPath().startsWith(r.getPath() + File.separator)) throw new Fout(Taal.T("Onbekend bestand"));
            if (inPrul(r, f)) throw new Fout(Taal.T("Onbekend bestand"));
            return f;
        } catch (IOException e) { throw new Fout(Taal.T("Onbekend bestand")); }
    }

    static boolean inPrul(File root, File f) {
        File pr = new File(root, PRUL);
        // Gedeelde opslag en SD-kaarten kennen geen verschil tussen hoofd- en kleine letters
        String a = f.getPath().toLowerCase(Locale.ROOT), b = pr.getPath().toLowerCase(Locale.ROOT);
        return a.equals(b) || a.startsWith(b + File.separator);
    }

    /** Het pad van f binnen root ("" = de plek zelf), met /. */
    static String rel(File root, File f) {
        String r = root.getPath(), p = f.getPath();
        if (p.equals(r)) return "";
        String s = p.startsWith(r + File.separator) ? p.substring(r.length() + 1) : p;
        return File.separatorChar == '/' ? s : s.replace(File.separatorChar, '/');
    }

    /** Een nieuwe naam (map of bestand) controleren: geen schuine streep, geen . of .., niet te lang. */
    static String naam(String n) throws Fout {
        String s = n == null ? "" : n.trim();
        if (s.isEmpty()) throw new Fout(Taal.T("Vul een naam in"));
        if (s.equals(".") || s.equals("..") || s.indexOf('/') >= 0 || s.indexOf('\\') >= 0 || s.indexOf('\0') >= 0) throw new Fout(Taal.T("Deze naam kan niet"));
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 32) throw new Fout(Taal.T("Deze naam kan niet"));
        if (s.getBytes(StandardCharsets.UTF_8).length > 255) throw new Fout(Taal.T("Deze naam is te lang"));
        if (PRUL.equalsIgnoreCase(s)) throw new Fout(Taal.T("Deze naam kan niet"));
        return s;
    }

    /** Een naam in map die nog vrij is: "foto.jpg", anders "foto (2).jpg", "foto (3).jpg", … */
    static File vrij(File map, String naam) {
        // Nooit de naam van de prullenbak (een gekopieerde map met die naam zou in de hoofdmap de prullenbak worden)
        if (PRUL.equalsIgnoreCase(naam)) naam = naam.substring(1);
        File f = new File(map, naam);
        if (!f.exists()) return f;
        int p = naam.lastIndexOf('.');
        String basis = p > 0 ? naam.substring(0, p) : naam, ext = p > 0 ? naam.substring(p) : "";
        for (int i = 2; i < 10_000; i++) { File g = new File(map, basis + " (" + i + ")" + ext); if (!g.exists()) return g; }
        return new File(map, basis + " (" + System.nanoTime() + ")" + ext);
    }

    /** Ligt kind in (of is het) ouder? Dan kan ouder niet naar kind gekopieerd of verplaatst worden. */
    static boolean onder(File ouder, File kind) {
        String a = ouder.getPath(), b = kind.getPath();
        return b.equals(a) || b.startsWith(a + File.separator);
    }

    // ---------- lijst ----------

    /** De inhoud van een map: [{n, d (map), s (grootte), t (gewijzigd)}], hooguit MAX_LIJST. Zonder de prullenbak. */
    static JSONObject lijst(File root, File map) throws Exception {
        if (!map.isDirectory()) throw new Fout(Taal.T("Deze map bestaat niet meer"));
        File[] fs = map.listFiles();
        if (fs == null) throw new Fout(Taal.T("Deze map kan niet gelezen worden"));
        JSONArray a = new JSONArray();
        int n = 0;
        for (File f : fs) {
            if (map.equals(root) && PRUL.equals(f.getName())) continue;
            if (n++ >= MAX_LIJST) break;
            boolean d = f.isDirectory();
            JSONObject o = new JSONObject().put("n", f.getName()).put("d", d).put("t", f.lastModified());
            if (!d) o.put("s", f.length());
            a.put(o);
        }
        return new JSONObject().put("pad", rel(root, map)).put("items", a).put("meer", fs.length - (map.equals(root) && new File(root, PRUL).exists() ? 1 : 0) > MAX_LIJST);
    }

    // ---------- zoeken ----------

    /** Hooguit zoveel treffers en zoveel mappen per zoekopdracht. */
    static final int MAX_ZOEK = 500, MAX_ZOEK_MAPPEN = 20_000;

    /** Wat zoeken vond: [{n, p (de map, relatief aan de plek), d, s, t}] en of het afgekapt is (te veel, te lang of gestopt). */
    static final class Treffers {
        final JSONArray items = new JSONArray();
        boolean afgekapt;
        int mappen;
    }

    /**
     * Zoeken op naam in start en alle mappen eronder (wens van Rene, 18-12-2026): alle woorden van de vraag, in elke volgorde
     * (ZoekWoorden). Niet in de prullenbak, niet door symbolische links (geen rondjes), verborgen bestanden alleen als
     * verborgen. Stopt bij max treffers, MAX_ZOEK_MAPPEN mappen, na totMs (wandklok) of als stop zegt dat het niet meer hoeft.
     */
    static Treffers zoek(File root, File start, String vraag, boolean verborgen, int max, long totMs, java.util.function.BooleanSupplier stop) throws Exception {
        Treffers r = new Treffers();
        if (ZoekWoorden.woorden(vraag).length == 0) return r;
        java.util.ArrayDeque<File> rij = new java.util.ArrayDeque<>();
        rij.add(start);
        while (!rij.isEmpty()) {
            if (r.items.length() >= max || r.mappen >= MAX_ZOEK_MAPPEN || System.currentTimeMillis() > totMs || (stop != null && stop.getAsBoolean())) { r.afgekapt = true; break; }
            File map = rij.poll();
            r.mappen++;
            File[] fs = map.listFiles();
            if (fs == null) continue;
            String waar = rel(root, map);
            for (File f : fs) {
                String n = f.getName();
                if (!verborgen && n.startsWith(".")) continue;
                if (inPrul(root, f)) continue;
                boolean d = f.isDirectory();
                if (ZoekWoorden.past(n, vraag)) {
                    if (r.items.length() >= max) { r.afgekapt = true; break; }
                    JSONObject o = new JSONObject().put("n", n).put("p", waar).put("d", d).put("t", f.lastModified());
                    if (!d) o.put("s", f.length());
                    r.items.put(o);
                }
                if (d && !isLink(f)) rij.add(f);
            }
        }
        return r;
    }

    /** Een reeks foto's uit één map (vorige en volgende in de viewer): alleen namen die openMet "beeld" geven, hooguit max. */
    static List<String> beeldNamen(List<String> namen, int max) {
        List<String> l = new ArrayList<>();
        for (String n : namen) {
            if (l.size() >= max) break;
            try { if ("beeld".equals(openMet(naam(n))) && !l.contains(n)) l.add(n); } catch (Fout ignored) { }
        }
        return l;
    }

    /** Grootte en aantal bestanden (een map: alles erin, begrensd in aantal en tijd). */
    static long[] omvang(File f, int max, long totMs) {
        long[] r = {0, 0, 0}; // bytes, bestanden, afgekapt
        tel(f, r, max, totMs);
        return r;
    }
    private static void tel(File f, long[] r, int max, long totMs) {
        if (r[2] != 0) return;
        if (r[1] >= max || System.currentTimeMillis() > totMs) { r[2] = 1; return; }
        if (f.isDirectory() && !isLink(f)) {
            File[] fs = f.listFiles();
            if (fs != null) for (File g : fs) tel(g, r, max, totMs);
        } else { r[0] += f.length(); r[1]++; }
    }

    static boolean isLink(File f) {
        try { File c = f.getCanonicalFile(), p = f.getParentFile(); return p != null && !c.equals(new File(p.getCanonicalFile(), f.getName())); }
        catch (IOException e) { return true; }
    }

    // ---------- kopiëren, verplaatsen, verwijderen ----------

    interface Stap { void gedaan(long bytes); boolean stop(); }
    static final Stap GEEN = new Geen();
    static final class Geen implements Stap { public void gedaan(long b) { } public boolean stop() { return false; } }

    /** Kopieert van (bestand of map, met alles erin) naar naar (bestaat nog niet). */
    static void kopieer(File van, File naar, Stap s) throws IOException, Fout {
        if (onder(van, naar)) throw new Fout(Taal.T("Een map kan niet in zichzelf"));
        kopieerHeel(van, naar, s);
    }
    /** Kopiëren; mislukt het, dan gaat wat er al gekopieerd was weer weg (geen halve map onder de echte naam). */
    private static void kopieerHeel(File van, File naar, Stap s) throws IOException {
        boolean was = naar.exists();
        try { kopieerIn(van, naar, s); }
        catch (IOException | RuntimeException e) { if (!was) wis(naar); throw e; }
    }
    private static void kopieerIn(File van, File naar, Stap s) throws IOException {
        if (s.stop()) throw new IOException("gestopt");
        if (isLink(van)) return; // een symbolische link (kan naar buiten de plek wijzen): niet meenemen
        if (van.isDirectory()) {
            if (!naar.mkdirs() && !naar.isDirectory()) throw new IOException("map");
            File[] fs = van.listFiles();
            if (fs != null) for (File f : fs) kopieerIn(f, new File(naar, f.getName()), s);
            naar.setLastModified(van.lastModified());
            return;
        }
        File tmp = new File(naar.getParentFile(), "." + naar.getName() + ".part");
        boolean ok = false;
        try (InputStream in = new FileInputStream(van); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = in.read(b)) > 0) {
                if (s.stop()) throw new IOException("gestopt");
                out.write(b, 0, n); s.gedaan(n);
            }
            ok = true;
        } finally { if (!ok) tmp.delete(); }
        if (!tmp.renameTo(naar)) { tmp.delete(); throw new IOException("hernoemen"); }
        naar.setLastModified(van.lastModified());
    }

    /** Verplaatst (hernoemen op dezelfde opslag, anders kopiëren en daarna het origineel weg). */
    static void verplaats(File van, File naar, Stap s) throws IOException, Fout {
        if (onder(van, naar)) throw new Fout(Taal.T("Een map kan niet in zichzelf"));
        if (van.renameTo(naar)) { s.gedaan(van.isDirectory() ? 0 : naar.length()); return; }
        kopieerHeel(van, naar, s);
        if (!wis(van)) throw new IOException("wissen");
    }

    /** Verwijdert f (een map met alles erin; een symbolische link alleen zelf). */
    static boolean wis(File f) {
        if (f.isDirectory() && !isLink(f)) {
            File[] fs = f.listFiles();
            if (fs != null) for (File g : fs) wis(g);
        }
        return f.delete() || !f.exists();
    }

    // ---------- prullenbak ----------

    static File prulMap(File root) { return new File(root, PRUL); }

    /** De regels van de prullenbak van een plek (nieuwste eerst). */
    static JSONArray prulLees(File root) {
        try { return prulLeesStreng(root); } catch (Fout e) { return new JSONArray(); }
    }

    /** Zoals prulLees, maar een index die er is en niet te lezen is geeft een fout: dan nooit overschrijven (anders raken items zoek). */
    static JSONArray prulLeesStreng(File root) throws Fout {
        File i = new File(prulMap(root), INDEX);
        if (!i.exists()) return new JSONArray();
        try (InputStream in = new FileInputStream(i)) {
            byte[] b = DocXml.lees(in, 4 * 1024 * 1024);
            if (b == null) throw new Fout(Taal.T("De prullenbak kan niet gelezen worden"));
            JSONObject o = new JSONObject(new String(b, StandardCharsets.UTF_8));
            JSONArray a = o.optJSONArray("items");
            JSONArray uit = new JSONArray();
            if (a != null) for (int k = 0; k < a.length(); k++) {
                JSONObject r = a.optJSONObject(k);
                if (r != null && r.optString("id").matches("[0-9a-f]{8,40}") && new File(prulMap(root), r.optString("id")).exists()) uit.put(r);
            }
            return uit;
        } catch (Fout e) { throw e; }
        catch (Exception e) { throw new Fout(Taal.T("De prullenbak kan niet gelezen worden")); }
    }

    static void prulSchrijf(File root, JSONArray items) throws IOException {
        File m = prulMap(root);
        if (!m.isDirectory() && !m.mkdirs()) throw new IOException("prullenbak");
        File nomedia = new File(m, ".nomedia"); // geen foto's uit de prullenbak in de galerij
        if (!nomedia.exists()) { try { nomedia.createNewFile(); } catch (IOException ignored) { } }
        File i = new File(m, INDEX), tmp = new File(m, INDEX + ".tmp");
        try {
            byte[] b = new JSONObject().put("format", 1).put("items", items).toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(b); }
        } catch (org.json.JSONException e) { throw new IOException("json"); }
        if (!tmp.renameTo(i)) { i.delete(); if (!tmp.renameTo(i)) throw new IOException("index"); }
    }

    static String id() { return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20); }

    /** Gooit f weg in de prullenbak van zijn plek; geeft de nieuwe regel. Gooit een fout als dat niet kan (bijv. een andere opslag). */
    static JSONObject naarPrul(File root, File f, long nu) throws Exception {
        synchronized (Bestanden.class) {
            JSONArray items = prulLeesStreng(root);
            if (items.length() >= MAX_PRUL) throw new Fout(Taal.T("De prullenbak is vol; maak hem eerst leeg"));
            String id = id();
            File m = prulMap(root);
            if (!m.isDirectory() && !m.mkdirs()) throw new Fout(Taal.T("De prullenbak kan hier niet"));
            boolean d = f.isDirectory();
            long[] om = omvang(f, 20_000, System.currentTimeMillis() + 300); // alleen om te tonen: kort, het slot is vast
            File in = new File(m, id);
            if (!f.renameTo(in)) throw new Fout(Taal.T("Naar de prullenbak lukte niet"));
            JSONObject r = new JSONObject().put("id", id).put("naam", f.getName()).put("pad", rel(root, f)).put("t", nu).put("d", d).put("s", om[0]);
            JSONArray nieuw = new JSONArray().put(r);
            for (int k = 0; k < items.length(); k++) nieuw.put(items.get(k));
            try { prulSchrijf(root, nieuw); }
            catch (IOException e) { in.renameTo(f); throw new Fout(Taal.T("Naar de prullenbak lukte niet")); } // terug waar het stond: niets zonder regel
            return r;
        }
    }

    /**
     * Veel bestanden tegelijk in de prullenbak als één regel (Ruimte vrijmaken): in een eigen map met hun pad erin, zodat ze samen
     * weer terug te zetten zijn en de prullenbak geen duizenden regels krijgt. De regel staat er al vóór het verplaatsen: stopt
     * de app halverwege, dan is wat al verplaatst is gewoon terug te zetten. Geeft de bestanden die nu in de prullenbak staan.
     */
    static List<File> samenNaarPrul(File root, List<File> bestanden, long nu) throws Exception {
        synchronized (Bestanden.class) {
            JSONArray items = prulLeesStreng(root);
            if (items.length() >= MAX_PRUL) throw new Fout(Taal.T("De prullenbak is vol; maak hem eerst leeg"));
            String id = id();
            File in = new File(prulMap(root), id);
            if (!in.mkdirs()) throw new Fout(Taal.T("De prullenbak kan hier niet"));
            long totaal = 0;
            for (File f : bestanden) totaal += f.length();
            JSONObject r = new JSONObject().put("id", id).put("naam", "").put("pad", "").put("samen", bestanden.size()).put("t", nu).put("d", true).put("s", totaal);
            JSONArray nieuw = new JSONArray().put(r);
            for (int k = 0; k < items.length(); k++) nieuw.put(items.get(k));
            try { prulSchrijf(root, nieuw); }
            catch (IOException e) { wis(in); throw new Fout(Taal.T("Naar de prullenbak lukte niet")); }
            List<File> weg = new ArrayList<>();
            long s = 0;
            for (File f : bestanden) {
                File naar = new File(in, rel(root, f)), map = naar.getParentFile();
                long n = f.length();
                if ((map.isDirectory() || map.mkdirs()) && f.renameTo(naar)) { weg.add(f); s += n; }
            }
            if (weg.isEmpty()) { wis(in); prulSchrijf(root, items); throw new Fout(Taal.T("Naar de prullenbak lukte niet")); }
            if (weg.size() != bestanden.size()) { r.put("samen", weg.size()).put("s", s); try { prulSchrijf(root, nieuw); } catch (IOException ignored) { } } // alleen het aantal om te tonen
            return weg;
        }
    }

    /** Een regel van {@link #samenNaarPrul}: elk bestand terug naar zijn eigen map; wat niet lukt blijft in de prullenbak. */
    private static void samenTerug(File root, File in, JSONObject r, JSONArray items, JSONArray rest) throws Exception {
        List<File> l = new ArrayList<>();
        int over = inMap(in, l);
        for (File f : l) {
            try {
                File doel = binnen(root, rel(in, f)), map = doel.getParentFile();
                if (map == null || (!map.isDirectory() && !map.mkdirs()) || !f.renameTo(vrij(map, doel.getName()))) over++;
            } catch (Fout e) { over++; }
        }
        // Alleen lege mappen weg, nooit een bestand: wat niet te lezen was, blijft met zijn regel in de prullenbak staan
        if (over == 0 && leegWeg(in)) { prulSchrijf(root, rest); return; }
        r.put("samen", Math.max(1, over)).put("s", omvang(in, 20_000, System.currentTimeMillis() + 300)[0]);
        prulSchrijf(root, items);
        throw new Fout(Taal.T("Niet alles kon terug; de rest staat nog in de prullenbak"));
    }
    /** Alle bestanden in een map; geeft hoeveel er overgeslagen is (een map die niet te lezen is, of een link). */
    private static int inMap(File map, List<File> l) {
        File[] fs = map.listFiles();
        if (fs == null) return 1;
        int mis = 0;
        for (File f : fs) { if (isLink(f)) mis++; else if (f.isDirectory()) mis += inMap(f, l); else l.add(f); }
        return mis;
    }
    /** Haalt een map met alleen lege mappen erin weg (een map waar nog iets in staat, weigert Android). */
    private static boolean leegWeg(File map) {
        File[] fs = map.listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory() && !isLink(f)) leegWeg(f);
        return map.delete();
    }

    /** Zet een regel terug op zijn oude plek (bestaat daar al iets met die naam: "naam (2)"). Geeft het nieuwe pad. */
    static String terug(File root, String id, long nu) throws Exception {
        synchronized (Bestanden.class) {
            JSONArray items = prulLeesStreng(root), rest = new JSONArray();
            JSONObject r = null;
            for (int k = 0; k < items.length(); k++) { JSONObject o = items.getJSONObject(k); if (id.equals(o.optString("id")) && r == null) r = o; else rest.put(o); }
            if (r == null) throw new Fout(Taal.T("Niet meer in de prullenbak"));
            if (r.optInt("samen") > 0) { samenTerug(root, new File(prulMap(root), id), r, items, rest); return ""; }
            // index.json staat op gedeelde opslag (andere apps kunnen hem veranderen): het pad moet een naam binnen de plek zijn
            File doel = binnen(root, r.optString("pad"));
            if (doel.equals(root.getCanonicalFile())) throw new Fout(Taal.T("Terugzetten lukte niet"));
            naam(doel.getName());
            File map = doel.getParentFile();
            if (map == null || (!map.isDirectory() && !map.mkdirs())) throw new Fout(Taal.T("Terugzetten lukte niet"));
            File naar = vrij(map, doel.getName());
            if (!new File(prulMap(root), id).renameTo(naar)) throw new Fout(Taal.T("Terugzetten lukte niet"));
            prulSchrijf(root, rest);
            return rel(root, naar);
        }
    }

    /** Verwijdert regels voorgoed: alle (ids == null), of de gekozen. Geeft het aantal (een regel met veel bestanden telt ze allemaal). */
    static int definitief(File root, java.util.Set<String> ids) throws Exception {
        synchronized (Bestanden.class) {
            JSONArray items = (ids == null ? prulLees(root) : prulLeesStreng(root)), rest = new JSONArray();
            int n = 0;
            for (int k = 0; k < items.length(); k++) {
                JSONObject o = items.getJSONObject(k);
                if (ids == null || ids.contains(o.optString("id"))) { if (wis(new File(prulMap(root), o.optString("id")))) n += Math.max(1, o.optInt("samen")); else rest.put(o); }
                else rest.put(o);
            }
            if (ids == null) wisWezen(root, rest);
            prulSchrijf(root, rest);
            return n;
        }
    }

    /** Wat ouder is dan dagen (gerekend vanaf weggooien) voorgoed weg; een klok die terugging haalt niets weg. */
    static int opruimen(File root, int dagen, long nu) throws Exception {
        if (!prulMap(root).isDirectory()) return 0;
        synchronized (Bestanden.class) {
            JSONArray items = prulLeesStreng(root), rest = new JSONArray();
            int n = 0;
            for (int k = 0; k < items.length(); k++) {
                JSONObject o = items.getJSONObject(k);
                long t = o.optLong("t");
                if (t > 0 && t <= nu && nu - t >= dagen * DAG && wis(new File(prulMap(root), o.optString("id")))) n++;
                else rest.put(o);
            }
            if (n > 0) prulSchrijf(root, rest);
            return n;
        }
    }

    /** Bij leegmaken: ook wat in de prullenbakmap staat zonder regel (bijv. na een onderbroken weggooien). */
    private static void wisWezen(File root, JSONArray houden) {
        java.util.Set<String> h = new java.util.HashSet<>();
        for (int k = 0; k < houden.length(); k++) h.add(houden.optJSONObject(k).optString("id"));
        File[] fs = prulMap(root).listFiles();
        if (fs != null) for (File f : fs) {
            String n = f.getName();
            if (n.equals(INDEX) || n.equals(".nomedia") || h.contains(n)) continue;
            // Alleen wat de prullenbak zelf maakte (een id of de tijdelijke index): de rest laat hij staan
            if (!n.matches("[0-9a-f]{8,40}") && !n.equals(INDEX + ".tmp")) continue;
            wis(f);
        }
    }

    /** Een geldig aantal dagen (een van DAGEN), anders de standaard. */
    static int dagen(int d) { for (int x : DAGEN) if (x == d) return d; return STANDAARD_DAGEN; }

    // ---------- soort ----------

    /** Wat de app met een bestand doet bij openen: pdf, beeld (de viewer), lezer (Documentlezer), media, of elders (andere app). */
    static String openMet(String naam) {
        String e = ext(naam);
        switch (e) {
            case "pdf": return "pdf";
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "heic": return "beeld";
            case "docx": case "docm": case "doc": case "xlsx": case "xlsm": case "xls": case "pptx": case "ppt": case "odt": case "ods": case "odp":
            case "rtf": case "txt": case "md": case "markdown": case "csv": case "tsv": case "json": case "xml": case "htm": case "html": case "log":
            case "eml": case "msg": case "zip": case "epub": return "lezer";
            case "mp3": case "m4a": case "aac": case "ogg": case "opus": case "wav": case "flac": case "mp4": case "m4v": case "webm": case "mkv": case "3gp": return "media";
            default: return "elders";
        }
    }

    static String ext(String naam) {
        String n = naam == null ? "" : naam.toLowerCase(Locale.ROOT);
        int p = n.lastIndexOf('.');
        String e = p < 0 ? "" : n.substring(p + 1);
        return e.matches("[a-z0-9]{1,8}") ? e : "";
    }

    /** Paden uit een JSON-lijst (["a/b.txt", …]), hooguit max. */
    static List<String> paden(String json, int max) throws Fout {
        List<String> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json == null ? "[]" : json);
            if (a.length() == 0) throw new Fout(Taal.T("Kies eerst een bestand"));
            if (a.length() > max) throw new Fout(Taal.T("Te veel tegelijk; kies er minder"));
            for (int i = 0; i < a.length(); i++) l.add(a.getString(i));
        } catch (org.json.JSONException e) { throw new Fout(Taal.T("Kies eerst een bestand")); }
        return l;
    }
}
