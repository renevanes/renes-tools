package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Voortgang;

import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Brug voor Bestanden (de bestandsbrowser, Android.bestanden…). Een pad uit de interface is altijd een plek (het nummer
 * uit {@link #plekken}) plus een pad daarbinnen, dat Bestanden.binnen controleert. Bladeren, een nieuwe map en hernoemen
 * gaan meteen; kopiëren, verplaatsen en verwijderen lopen op een eigen draad (Doorwerken, één tegelijk) en melden zich met
 * onBestanden. Openen geeft het bestand via de provider (Bron, alleen lezen) aan de viewer, de Documentlezer, de speler of
 * een andere app; er komt geen kopie buiten de app. Niet in de Play-versie. Logsoort BESTANDEN alleen aantallen.
 */
public class BestandenBridge extends KlembordBridge {
    BestandenBridge(MainActivity act) { super(act); }

    static final long OPEN_MS = 30 * 60_000L;
    /** Een stap in een reeks foto's: de viewer leest hem meteen; korter geldig (bladeren door honderden foto's). */
    static final long STAP_MS = 10 * 60_000L;
    static final int MAX_KEUZE = 500;
    static final AtomicBoolean BEZIG = new AtomicBoolean();

    private boolean mag() { return PlayPolicy.allows(ctx, "bestanden"); }

    static final class Plek {
        final String id, naam, soort; final File map;
        Plek(String id, String naam, String soort, File map) { this.id = id; this.naam = naam; this.soort = soort; this.map = map; }
    }

    /** De opslag van de telefoon: eerst de interne opslag, daarna SD-kaarten en USB-sticks die erin zitten. */
    static List<Plek> plekken(Context c) {
        List<Plek> l = new ArrayList<>();
        File intern = Environment.getExternalStorageDirectory();
        if (intern != null) l.add(new Plek("0", Taal.t(c, "Interne opslag"), "intern", intern));
        try {
            File[] fs = c.getExternalFilesDirs(null);
            android.os.storage.StorageManager sm = (android.os.storage.StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            int n = 1;
            if (fs != null) for (int i = 1; i < fs.length; i++) {
                File f = fs[i];
                if (f == null) continue;
                String p = f.getAbsolutePath();
                int k = p.indexOf("/Android/data/");
                if (k <= 0) continue;
                File root = new File(p.substring(0, k));
                String naam = Taal.t(c, "SD-kaart");
                try { android.os.storage.StorageVolume v = sm == null ? null : sm.getStorageVolume(root); if (v != null) naam = v.getDescription(c); } catch (Throwable ignored) { }
                l.add(new Plek(String.valueOf(n++), naam, "extern", root));
            }
        } catch (Throwable ignored) { }
        return l;
    }

    static Plek plek(Context c, String id) throws Bestanden.Fout {
        for (Plek p : plekken(c)) if (p.id.equals(id)) return p;
        throw new Bestanden.Fout(Taal.T("Deze plek bestaat niet meer"));
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(Bestanden.PREFS, Context.MODE_PRIVATE); }
    static boolean prulAan(Context c) { return prefs(c).getBoolean("prullenbak", true); }
    static int dagen(Context c) { return Bestanden.dagen(prefs(c).getInt("dagen", Bestanden.STANDAARD_DAGEN)); }

    /** Elke dag (Care.daily) en bij openen: wat lang genoeg in de prullenbak lag voorgoed weg. */
    static void opruimen(Context c) {
        if (!MainActivity.hasFilesAccess(c)) return;
        int n = 0;
        for (Plek p : plekken(c)) { try { n += Bestanden.opruimen(p.map, dagen(c), System.currentTimeMillis()); } catch (Throwable ignored) { } }
        if (n > 0) App.log(c, "BESTANDEN", "prullenbak opgeruimd: " + n);
    }

    private String fout(Throwable e) {
        String m = e instanceof Bestanden.Fout && e.getMessage() != null ? e.getMessage() : Taal.T("Dat lukte niet");
        try { return new JSONObject().put("ok", false).put("fout", Taal.tx(ctx, m)).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
    }

    // ---------- overzicht en bladeren ----------

    /** De plekken (met vrije ruimte), snelle mappen, of er toegang is, de instellingen en wat er in de prullenbak ligt. */
    @JavascriptInterface public String bestanden() {
        if (!mag()) return "{\"ok\":false}";
        try {
            boolean toegang = MainActivity.hasFilesAccess(ctx);
            JSONArray pl = new JSONArray(), snel = new JSONArray();
            int prul = 0;
            for (Plek p : plekken(ctx)) {
                JSONObject o = new JSONObject().put("id", p.id).put("naam", p.naam).put("soort", p.soort);
                try { StatFs s = new StatFs(p.map.getPath()); o.put("vrij", s.getAvailableBytes()).put("totaal", s.getTotalBytes()); } catch (Throwable ignored) { }
                pl.put(o);
                if (toegang) { JSONArray l = Bestanden.prulLees(p.map); for (int k = 0; k < l.length(); k++) prul += Math.max(1, l.optJSONObject(k).optInt("samen")); }
            }
            File intern = Environment.getExternalStorageDirectory();
            if (intern != null) for (String[] m : new String[][]{{"Download", "download"}, {"Documents", "document"}, {"DCIM", "camera"}, {"Pictures", "image"}, {"Music", "music"}, {"Movies", "play"}}) {
                if (new File(intern, m[0]).isDirectory()) snel.put(new JSONObject().put("plek", "0").put("pad", m[0]).put("icoon", m[1]));
            }
            return new JSONObject().put("ok", true).put("toegang", toegang).put("plekken", pl).put("snel", snel).put("prullenbak", prul)
                    .put("inst", new JSONObject().put("prullenbak", prulAan(ctx)).put("dagen", dagen(ctx))).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** De inhoud van een map: {ok, pad, items:[{n, d, s, t}], meer}. */
    @JavascriptInterface public String bestandenLijst(String plek, String pad) {
        if (!mag()) return "{\"ok\":false}";
        try {
            if (!MainActivity.hasFilesAccess(ctx)) throw new Bestanden.Fout(Taal.T("Tools heeft nog geen toegang tot je bestanden"));
            Plek p = plek(ctx, plek);
            File root = p.map.getCanonicalFile();
            return Bestanden.lijst(root, Bestanden.binnen(root, pad)).put("ok", true).put("plek", p.id).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Grootte, aantal bestanden en datum (een map: alles erin, begrensd). */
    @JavascriptInterface public String bestandenInfo(String plek, String pad) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File root = root(plek), f = Bestanden.binnen(root, pad);
            if (!f.exists()) throw new Bestanden.Fout(Taal.T("Dit bestand bestaat niet meer"));
            long[] om = Bestanden.omvang(f, 50_000, System.currentTimeMillis() + 3000);
            return new JSONObject().put("ok", true).put("d", f.isDirectory()).put("s", om[0]).put("n", om[1]).put("afgekapt", om[2] != 0).put("t", f.lastModified()).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /**
     * Zoals {@link #bestandenLijst} en {@link #bestandenInfo}, maar op een eigen draad met het antwoord naar
     * {@code onBestandenLijst}/{@code onBestandenInfo} (met {@code nr}): een grote map (DCIM, WhatsApp-media) of een map met
     * duizenden bestanden laat de interface dan niet stilstaan, en de andere brugaanroepen hoeven niet te wachten.
     */
    @JavascriptInterface public void bestandenLijstLos(String plek, String pad, int nr) { los("onBestandenLijst", () -> bestandenLijst(plek, pad), nr, "bestanden-lijst"); }
    @JavascriptInterface public void bestandenInfoLos(String plek, String pad, int nr) { los("onBestandenInfo", () -> bestandenInfo(plek, pad), nr, "bestanden-info"); }

    // Het nummer van de nieuwste vraag per soort: een vraag die bij het starten al achterhaald is (snel door mappen
    // getikt), leest de opslag niet meer, zodat hij de nieuwste niet vertraagt. Per brug: elk venster (de app, een losse
    // app) telt zijn eigen nummers.
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> nieuwste = new java.util.concurrent.ConcurrentHashMap<>();

    private void los(String terug, java.util.concurrent.Callable<String> werk, int nr, String naam) {
        nieuwste.put(terug, nr);
        new Thread(App.veilig(() -> {
            Integer n = nieuwste.get(terug);
            if (n != null && n != nr) return; // achterhaald: de interface wacht er niet meer op
            JSONObject uit;
            try { uit = new JSONObject(werk.call()); }
            catch (Throwable e) { try { uit = new JSONObject(fout(e)); } catch (Exception x) { uit = new JSONObject(); } }
            try { uit.put("nr", nr); } catch (Exception ignored) { }
            a.js(terug, uit.toString());
        }), naam).start();
    }

    /** De instellingen van Android om Tools toegang tot alle bestanden te geven. */
    @JavascriptInterface public void bestandenToegang() { if (mag()) a.h.post(a::requestFilesAccess); }

    // ---------- openen en delen ----------

    /** De plek als map, alleen met Toegang tot alle bestanden (anders een duidelijke melding). */
    private File root(String plek) throws Exception {
        if (!MainActivity.hasFilesAccess(ctx)) throw new Bestanden.Fout(Taal.T("Tools heeft nog geen toegang tot je bestanden"));
        return plek(ctx, plek).map.getCanonicalFile();
    }

    private File bestand(String plek, String pad) throws Exception {
        File root = root(plek), f = Bestanden.binnen(root, pad);
        if (!f.isFile()) throw new Bestanden.Fout(Taal.T("Dit bestand bestaat niet meer"));
        return f;
    }

    /** Openen in de app zelf (viewer, Documentlezer, speler); anders met een andere app. Antwoord {ok, met} of {fout}; de Documentlezer meldt zich met onDocLezer. */
    @JavascriptInterface public String bestandenOpen(String plek, String pad) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File f = bestand(plek, pad);
            String met = Bestanden.openMet(f.getName());
            Bron.Bestand b = Bron.bestand(f, DocLezerBridge.mime(f.getName()), android.os.SystemClock.elapsedRealtime(), OPEN_MS);
            Uri u = PdfProvider.bronUri(b);
            if ("lezer".equals(met) && f.length() > DocLezer.MAX_BESTAND) met = "elders";
            final String m = met;
            a.h.post(() -> {
                try {
                    if ("pdf".equals(m) || "beeld".equals(m))
                        a.startActivity(new Intent(a, PdfViewActivity.class).setData(u).putExtra(PdfViewActivity.EXTRA_IN_APP, PdfViewActivity.TOKEN).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    else if ("media".equals(m)) MediaKijkActivity.start(a, u, b.naam, true);
                    else if ("lezer".equals(m)) DocLezerBridge.opGekozen(a, u);
                    else elders(u, b.mime);
                } catch (Throwable e) { a.js("onBestandenOpen", fout(new Bestanden.Fout(Taal.T("Dit bestand kan niet worden geopend")))); }
            });
            App.log(ctx, "BESTANDEN", "openen: " + m);
            return new JSONObject().put("ok", true).put("met", m).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /**
     * Een foto openen met vorige en volgende (de andere foto's van de map, in de volgorde van de lijst): namen = JSON met de
     * namen van de foto's in die map, at = welke nu opengaat. Alleen bestanden binnen de plek die de viewer kan tonen.
     */
    @JavascriptInterface public String bestandenOpenReeks(String plek, String map, String namen, int at) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File root = root(plek), dir = Bestanden.binnen(root, map);
            if (!dir.isDirectory()) throw new Bestanden.Fout(Taal.T("Deze map bestaat niet meer"));
            List<String> alle = Bestanden.paden(namen, BeeldReeks.MAX_BEELDEN);
            if (at < 0 || at >= alle.size()) throw new Bestanden.Fout(Taal.T("Onbekend bestand"));
            String gekozen = alle.get(at);
            String rel = Bestanden.rel(root, dir);
            // Alleen de gekozen foto nu helemaal nakijken (de andere pas bij hun stap, reeksUri: snel, ook in een grote map)
            File eerst = Bestanden.binnen(root, rel.isEmpty() ? gekozen : rel + "/" + gekozen);
            if (!eerst.isFile() || !dir.equals(eerst.getParentFile())) throw new Bestanden.Fout(Taal.T("Dit bestand bestaat niet meer"));
            List<File> beelden = new ArrayList<>();
            int nu = -1;
            for (String n : Bestanden.beeldNamen(alle, BeeldReeks.MAX_BEELDEN)) { // naam() is al nagekeken: geen / of ..
                if (n.equals(gekozen)) nu = beelden.size();
                beelden.add(new File(dir, n));
            }
            if (nu < 0) throw new Bestanden.Fout(Taal.T("Dit bestand bestaat niet meer"));
            long t = android.os.SystemClock.elapsedRealtime();
            String token = BeeldReeks.maak(beelden, dir, nu, t);
            Bron.Bestand b = Bron.bestand(beelden.get(nu), null, t, OPEN_MS);
            Uri u = PdfProvider.bronUri(b);
            a.h.post(() -> {
                try {
                    a.startActivity(new Intent(a, PdfViewActivity.class).setData(u).putExtra(PdfViewActivity.EXTRA_IN_APP, PdfViewActivity.TOKEN)
                            .putExtra(PdfViewActivity.EXTRA_REEKS, token).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (Throwable e) { a.js("onBestandenOpen", fout(new Bestanden.Fout(Taal.T("Dit bestand kan niet worden geopend")))); }
            });
            App.log(ctx, "BESTANDEN", "openen: reeks van " + beelden.size());
            return new JSONObject().put("ok", true).put("met", "beeld").put("n", beelden.size()).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Het bestand van een stap in een reeks foto's (de viewer): een adres van de provider, of null. */
    static Uri reeksUri(String token, int i) {
        long t = android.os.SystemClock.elapsedRealtime();
        BeeldReeks.Reeks r = BeeldReeks.neem(token, t);
        if (r == null || i < 0 || i >= r.beelden.size()) return null;
        try {
            // Zoals Bestanden.binnen: na het oplossen van links precies in de map van de reeks, en een gewoon bestand
            File f = r.beelden.get(i).getCanonicalFile();
            if (!f.isFile() || !r.map.equals(f.getParentFile())) return null;
            return PdfProvider.bronUri(Bron.bestand(f, null, t, STAP_MS));
        } catch (Exception e) { return null; }
    }

    private static final java.util.concurrent.atomic.AtomicInteger ZOEK = new java.util.concurrent.atomic.AtomicInteger();
    static final long ZOEK_MS = 20_000;

    /**
     * Zoeken op naam (wens van Rene, 18-12-2026: over alle mappen heen). overal = alle plekken vanaf het begin, anders pad en
     * alle mappen eronder. Op een eigen draad; antwoord onBestandenZoek({nr, ok, items:[{plek, n, p, d, s, t}], afgekapt}).
     * Een nieuwe zoekopdracht (of bestandenZoekStop) stopt de vorige.
     */
    @JavascriptInterface public void bestandenZoek(String plek, String pad, String vraag, boolean overal, boolean verborgen, int nr) {
        if (!mag()) return;
        final int mijn = ZOEK.incrementAndGet();
        new Thread(App.veilig(() -> {
            JSONObject uit;
            try {
                if (!MainActivity.hasFilesAccess(ctx)) throw new Bestanden.Fout(Taal.T("Tools heeft nog geen toegang tot je bestanden"));
                String q = vraag == null ? "" : vraag.trim();
                if (q.length() > 200) q = q.substring(0, 200);
                List<Plek> waar = new ArrayList<>();
                if (overal) waar.addAll(plekken(ctx)); else waar.add(plek(ctx, plek));
                JSONArray items = new JSONArray();
                boolean afgekapt = false;
                long tot = System.currentTimeMillis() + ZOEK_MS;
                for (Plek p : waar) {
                    if (ZOEK.get() != mijn) { afgekapt = true; break; }
                    File root = p.map.getCanonicalFile();
                    File start = overal ? root : Bestanden.binnen(root, pad);
                    if (!start.isDirectory()) continue;
                    Bestanden.Treffers t = Bestanden.zoek(root, start, q, verborgen, Bestanden.MAX_ZOEK - items.length(), tot, () -> ZOEK.get() != mijn);
                    for (int i = 0; i < t.items.length(); i++) items.put(t.items.getJSONObject(i).put("plek", p.id));
                    if (t.afgekapt) { afgekapt = true; break; }
                }
                if (ZOEK.get() != mijn) return; // een nieuwere zoekopdracht geeft het antwoord
                uit = new JSONObject().put("ok", true).put("items", items).put("afgekapt", afgekapt);
                App.log(ctx, "BESTANDEN", "zoeken: " + items.length() + (afgekapt ? " (afgekapt)" : ""));
            } catch (Throwable e) {
                if (ZOEK.get() != mijn) return;
                try { uit = new JSONObject(fout(e)); } catch (Exception x) { uit = new JSONObject(); }
            }
            try { uit.put("nr", nr); } catch (Exception ignored) { }
            a.js("onBestandenZoek", uit.toString());
        }), "bestanden-zoek").start();
    }

    /** Een lopende zoekopdracht stoppen (Bestanden verlaten of de vraag leeg). */
    @JavascriptInterface public void bestandenZoekStop() { ZOEK.incrementAndGet(); }

    /** Openen met een andere app (de keuze van Android). */
    @JavascriptInterface public String bestandenElders(String plek, String pad) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File f = bestand(plek, pad);
            Bron.Bestand b = Bron.bestand(f, DocLezerBridge.mime(f.getName()), android.os.SystemClock.elapsedRealtime(), OPEN_MS);
            String mime = DocLezerBridge.mime(f.getName());
            a.h.post(() -> elders(PdfProvider.bronUri(b), mime));
            return "{\"ok\":true}";
        } catch (Throwable e) { return fout(e); }
    }

    private void elders(Uri u, String mime) {
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime == null || mime.isEmpty() ? "*/*" : mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Intent ch = Intent.createChooser(i, Taal.t(ctx, "Openen met"));
            if (Build.VERSION.SDK_INT >= 24) ch.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{new android.content.ComponentName(a, DocOpenActivity.class)});
            a.startActivity(ch); // altijd de kiezer zonder Tools zelf (Openen met van Tools zou hier weer terugkomen)
        } catch (Throwable e) {
            try { a.startActivity(Intent.createChooser(i, Taal.t(ctx, "Openen met")).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{new android.content.ComponentName(a, DocOpenActivity.class)})); }
            catch (Throwable x) { a.js("onBestandenOpen", fout(new Bestanden.Fout(Taal.T("Geen app gevonden om dit bestand te openen")))); }
        }
    }

    /** Delen (alleen bestanden, geen mappen) met een app die Rene kiest. */
    @JavascriptInterface public String bestandenDeel(String plek, String paden) {
        if (!mag()) return "{\"ok\":false}";
        try {
            ArrayList<Uri> us = new ArrayList<>();
            Set<String> mimes = new HashSet<>();
            for (String p : Bestanden.paden(paden, 50)) {
                File f = bestand(plek, p);
                Bron.Bestand b = Bron.bestand(f, DocLezerBridge.mime(f.getName()), android.os.SystemClock.elapsedRealtime(), OPEN_MS);
                us.add(PdfProvider.bronUri(b)); mimes.add(DocLezerBridge.mime(f.getName()));
            }
            String mime = mimes.size() == 1 ? mimes.iterator().next() : "*/*";
            Intent i = us.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, us.get(0))
                    : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
            i.setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            android.content.ClipData clip = android.content.ClipData.newRawUri("", us.get(0));
            for (int k = 1; k < us.size(); k++) clip.addItem(new android.content.ClipData.Item(us.get(k)));
            i.setClipData(clip);
            a.h.post(() -> {
                try { a.startActivity(Intent.createChooser(i, Taal.t(ctx, "Delen"))); }
                catch (Throwable e) { a.js("onBestandenOpen", fout(new Bestanden.Fout(Taal.T("Delen lukte niet")))); }
            });
            return "{\"ok\":true}";
        } catch (Throwable e) { return fout(e); }
    }

    /** Het bestand zoals het is versleuteld in de documentenkluis (alleen met de kluis open). Antwoord onBestandenKluis. */
    @JavascriptInterface public void bestandenNaarKluis(String plek, String pad) {
        if (!mag()) return;
        new Thread(Doorwerken.door("bestanden-kluis", App.veilig(() -> {
            String r;
            try {
                File f = bestand(plek, pad);
                if (!a.kluisOk()) throw new Bestanden.Fout(Taal.T("De kluis is op slot"));
                String naam = DocumentMeta.text(f.getName(), 120, false, "Naam");
                JSONObject d;
                try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                    d = Kluis.addStream(ctx, in, naam, DocLezerBridge.mime(naam), Taal.t(ctx, "Documenten"), new JSONObject().put("source", "bestanden"));
                }
                r = new JSONObject().put("ok", true).put("id", d.optString("id")).toString();
            } catch (Throwable t) { r = fout(t instanceof Bestanden.Fout ? t : new Bestanden.Fout(Taal.T("Bewaren in de kluis lukte niet."))); }
            a.js("onBestandenKluis", r);
        }, () -> a.js("onBestandenKluis", fout(new Exception())))), "bestanden-kluis").start();
    }

    // ---------- beheren ----------

    /** Een nieuwe map in pad. Antwoord {ok, pad} of {fout}. */
    @JavascriptInterface public String bestandenNieuweMap(String plek, String pad, String naam) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File root = root(plek), map = Bestanden.binnen(root, pad);
            File f = new File(map, Bestanden.naam(naam));
            Bestanden.binnen(root, Bestanden.rel(root, f));
            if (f.exists()) throw new Bestanden.Fout(Taal.T("Er staat hier al iets met deze naam"));
            if (!f.mkdir()) throw new Bestanden.Fout(Taal.T("Een map maken lukte niet"));
            return new JSONObject().put("ok", true).put("pad", Bestanden.rel(root, f)).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Hernoemen (in dezelfde map). Antwoord {ok, pad} of {fout}. */
    @JavascriptInterface public String bestandenHernoem(String plek, String pad, String naam) {
        if (!mag()) return "{\"ok\":false}";
        try {
            File root = root(plek), f = Bestanden.binnen(root, pad);
            if (f.equals(root)) throw new Bestanden.Fout(Taal.T("Deze map kan niet"));
            if (!f.exists()) throw new Bestanden.Fout(Taal.T("Dit bestand bestaat niet meer"));
            String n = Bestanden.naam(naam);
            if (n.equals(f.getName())) return new JSONObject().put("ok", true).put("pad", pad).toString();
            File naar = new File(f.getParentFile(), n);
            boolean alleenHoofdletters = n.equalsIgnoreCase(f.getName());
            if (naar.exists() && !alleenHoofdletters) throw new Bestanden.Fout(Taal.T("Er staat hier al iets met deze naam"));
            if (!f.renameTo(naar)) throw new Bestanden.Fout(Taal.T("Hernoemen lukte niet"));
            return new JSONObject().put("ok", true).put("pad", Bestanden.rel(root, naar)).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /**
     * Kopiëren, verplaatsen of verwijderen, op een eigen draad: {actie: kopieer|verplaats|weg, plek, paden:[…], naarPlek, naar}.
     * Verwijderen gaat naar de prullenbak als die aan staat. Antwoord onBestanden {ok, actie, n, mis, fout}; meteen "" als het
     * loopt, anders een fout.
     */
    @JavascriptInterface public String bestandenWerk(String json) {
        if (!mag()) return "{\"ok\":false}";
        final JSONObject w;
        final List<String> paden;
        try {
            w = new JSONObject(json);
            paden = Bestanden.paden(w.optJSONArray("paden") == null ? "[]" : w.getJSONArray("paden").toString(), MAX_KEUZE);
            String act = w.optString("actie");
            if (!act.equals("kopieer") && !act.equals("verplaats") && !act.equals("weg")) throw new Bestanden.Fout(Taal.T("Dat lukte niet"));
        } catch (Throwable e) { return fout(e); }
        if (!BEZIG.compareAndSet(false, true)) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even")));
        new Thread(Doorwerken.door("bestanden", () -> {
            String r;
            try { r = werk(w, paden); }
            catch (Throwable t) { r = fout(t); }
            finally { BEZIG.set(false); }
            a.js("onBestanden", r);
        }), "bestanden").start();
        return "";
    }

    private String werk(JSONObject w, List<String> paden) throws Exception {
        String actie = w.optString("actie");
        File root = root(w.optString("plek"));
        List<File> van = new ArrayList<>();
        for (String p : paden) {
            File f = Bestanden.binnen(root, p);
            if (f.equals(root)) throw new Bestanden.Fout(Taal.T("Deze map kan niet"));
            if (f.exists()) van.add(f);
        }
        int n = 0, mis = 0;
        boolean prul = "weg".equals(actie) && prulAan(ctx);
        String waarom = "";
        if ("weg".equals(actie)) {
            for (File f : van) {
                try { if (prul) { Bestanden.naarPrul(root, f, System.currentTimeMillis()); n++; } else if (Bestanden.wis(f)) n++; else mis++; }
                catch (Bestanden.Fout e) { mis++; waarom = e.getMessage(); }
                catch (Throwable t) { mis++; }
            }
            App.log(ctx, "BESTANDEN", (prul ? "naar de prullenbak: " : "verwijderd: ") + n + (mis > 0 ? ", niet gelukt: " + mis : ""));
            return new JSONObject().put("ok", mis == 0).put("actie", actie).put("prullenbak", prul).put("n", n).put("mis", mis)
                    .put("fout", mis > 0 ? Taal.tx(ctx, waarom == null || waarom.isEmpty() ? Taal.T("Niet alles kon weg") : waarom) : "").toString();
        }
        File doelRoot = root(w.optString("naarPlek")), doel = Bestanden.binnen(doelRoot, w.optString("naar"));
        if (!doel.isDirectory()) throw new Bestanden.Fout(Taal.T("Deze map bestaat niet meer"));
        long totaal = 0;
        long tel = System.currentTimeMillis() + 3000; // samen hooguit een paar tellen; daarna loopt de balk zonder totaal
        for (File f : van) totaal += Bestanden.omvang(f, 100_000, tel)[0];
        final long tot = totaal;
        try (Voortgang v = Voortgang.van(a, "bestanden", 1)) {
            final long[] gedaan = {0};
            Bestanden.Stap s = new Teller(v, gedaan, tot);
            String fout = "";
            for (File f : van) {
                try {
                    if (Bestanden.onder(f, doel)) throw new Bestanden.Fout(Taal.T("Een map kan niet in zichzelf"));
                    boolean zelfdeMap = doel.equals(f.getParentFile());
                    if ("verplaats".equals(actie) && zelfdeMap) { n++; continue; }
                    File naar = Bestanden.vrij(doel, f.getName());
                    if ("kopieer".equals(actie)) Bestanden.kopieer(f, naar, s); else Bestanden.verplaats(f, naar, s);
                    n++;
                } catch (Bestanden.Fout e) { mis++; fout = e.getMessage(); }
                catch (Throwable t) { mis++; }
            }
            App.log(ctx, "BESTANDEN", ("kopieer".equals(actie) ? "gekopieerd: " : "verplaatst: ") + n + (mis > 0 ? ", niet gelukt: " + mis : ""));
            return new JSONObject().put("ok", mis == 0).put("actie", actie).put("n", n).put("mis", mis)
                    .put("fout", mis > 0 ? Taal.tx(ctx, fout.isEmpty() ? Taal.T("Niet alles is gelukt") : fout) : "").toString();
        }
    }

    /** Telt de gekopieerde bytes voor de balk onderin. */
    static final class Teller implements Bestanden.Stap {
        private final Voortgang v; private final long[] gedaan; private final long tot;
        Teller(Voortgang v, long[] gedaan, long tot) { this.v = v; this.gedaan = gedaan; this.tot = tot; }
        public void gedaan(long b) { gedaan[0] += b; v.stap("bezig", gedaan[0], tot); }
        public boolean stop() { return false; }
    }

    // ---------- prullenbak ----------

    /** Alles in de prullenbak van alle plekken: [{plek, plekNaam, id, naam, pad, t, d, s, weg}]. */
    @JavascriptInterface public String bestandenPrullenbak() {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONArray uit = new JSONArray();
            int dagen = dagen(ctx);
            String onleesbaar = "";
            if (MainActivity.hasFilesAccess(ctx)) for (Plek p : plekken(ctx)) {
                JSONArray a;
                try { a = Bestanden.prulLeesStreng(p.map.getCanonicalFile()); }
                catch (Bestanden.Fout e) { onleesbaar = Taal.tx(ctx, Taal.T("De prullenbak kan niet gelezen worden; leegmaken kan nog wel")); continue; }
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    uit.put(new JSONObject().put("plek", p.id).put("plekNaam", p.naam).put("id", o.optString("id")).put("naam", o.optString("naam"))
                            .put("pad", o.optString("pad")).put("t", o.optLong("t")).put("d", o.optBoolean("d")).put("s", o.optLong("s"))
                            .put("samen", o.optInt("samen")).put("weg", o.optLong("t") + dagen * Bestanden.DAG));
                }
            }
            return new JSONObject().put("ok", true).put("items", uit).put("dagen", dagen).put("fout", onleesbaar).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Terugzetten: [{plek, id}]. Antwoord {ok, n, mis}. */
    @JavascriptInterface public String bestandenTerug(String json) {
        if (!mag()) return "{\"ok\":false}";
        if (BEZIG.get()) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even"))); // anders wacht de interface op het slot van de prullenbak
        return terugzetten(json);
    }

    /** Hetzelfde voor een regel met veel bestanden (Ruimte vrijmaken), op een eigen draad; antwoord onBestanden {actie: terug}. */
    @JavascriptInterface public String bestandenTerugLos(String json) {
        if (!mag()) return "{\"ok\":false}";
        if (!BEZIG.compareAndSet(false, true)) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even")));
        new Thread(Doorwerken.door("bestanden", () -> {
            String r;
            try { r = new JSONObject(terugzetten(json)).put("actie", "terug").toString(); }
            catch (Throwable t) { r = fout(t); }
            finally { BEZIG.set(false); }
            a.js("onBestanden", r);
        }), "bestanden").start();
        return "";
    }

    private String terugzetten(String json) {
        try {
            JSONArray l = new JSONArray(json);
            int n = 0, mis = 0;
            String waarom = "";
            for (int i = 0; i < l.length() && i < MAX_KEUZE; i++) {
                JSONObject o = l.getJSONObject(i);
                try { Bestanden.terug(root(o.optString("plek")), o.optString("id"), System.currentTimeMillis()); n++; }
                catch (Bestanden.Fout e) { mis++; waarom = Taal.tx(ctx, e.getMessage()); }
                catch (Throwable t) { mis++; }
            }
            App.log(ctx, "BESTANDEN", "teruggezet: " + n + (mis > 0 ? ", niet gelukt: " + mis : ""));
            return new JSONObject().put("ok", mis == 0).put("n", n).put("mis", mis).put("fout", waarom).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Voorgoed verwijderen: [{plek, id}], of "alles" = de prullenbak leegmaken. Op een eigen draad, antwoord onBestanden {actie: definitief}. */
    @JavascriptInterface public String bestandenDefinitief(String json) {
        if (!mag()) return "{\"ok\":false}";
        if (!BEZIG.compareAndSet(false, true)) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even")));
        new Thread(Doorwerken.door("bestanden", () -> {
            String r;
            try {
                int n = 0;
                if ("alles".equals(json)) { for (Plek p : plekken(ctx)) n += Bestanden.definitief(root(p.id), null); }
                else {
                    JSONArray l = new JSONArray(json);
                    java.util.Map<String, Set<String>> per = new java.util.HashMap<>();
                    for (int i = 0; i < l.length() && i < MAX_KEUZE; i++) {
                        JSONObject o = l.getJSONObject(i);
                        Set<String> s = per.get(o.optString("plek"));
                        if (s == null) { s = new HashSet<>(); per.put(o.optString("plek"), s); }
                        s.add(o.optString("id"));
                    }
                    for (java.util.Map.Entry<String, Set<String>> e : per.entrySet()) n += Bestanden.definitief(root(e.getKey()), e.getValue());
                }
                App.log(ctx, "BESTANDEN", "voorgoed verwijderd: " + n);
                r = new JSONObject().put("ok", true).put("actie", "definitief").put("n", n).toString();
            } catch (Throwable t) { r = fout(t); }
            finally { BEZIG.set(false); }
            a.js("onBestanden", r);
        }), "bestanden").start();
        return "";
    }

    // ---------- ruimte vrijmaken ----------

    /**
     * De laatste ronde: alleen in het geheugen (Android mag hem weggooien als het krap wordt;
     * dan opnieuw zoeken). Het nummer hoort bij de ronde: een keuze uit een oudere ronde telt niet. */
    private static volatile java.lang.ref.SoftReference<BestandenRuimte.Ronde> ronde = new java.lang.ref.SoftReference<>(null);
    private static final java.util.concurrent.atomic.AtomicInteger RONDE_NR = new java.util.concurrent.atomic.AtomicInteger();
    private static final AtomicBoolean RUIMTE_BEZIG = new AtomicBoolean();
    private static volatile boolean ruimteStop;
    static final long RUIMTE_ZOEK_MS = 5 * 60_000L, RUIMTE_VERGELIJK_MS = 10 * 60_000L;

    /** Voortgang van de ronde of het weghalen, met Stoppen. */
    static final class RuimteKijk implements BestandenRuimte.Kijk {
        private final Voortgang v; private final boolean stopbaar;
        RuimteKijk(Voortgang v, boolean stopbaar) { this.v = v; this.stopbaar = stopbaar; }
        public void stap(String naam, long gedaan, long totaal) { v.stap(naam, gedaan, totaal); }
        public boolean stop() { return stopbaar && ruimteStop; }
    }

    private String ruimteJson(BestandenRuimte.Ronde r) throws Exception { // nummer en onderdelen horen bij deze ronde, ook als er intussen een nieuwe klaar is
        if (r != null && verlopen(r)) { ronde.clear(); r = null; }
        if (r == null) return new JSONObject().put("ok", true).put("bezig", RUIMTE_BEZIG.get()).toString();
        long prul = 0; boolean prulIets = false;
        for (Plek p : plekken(ctx)) {
            File m = Bestanden.prulMap(p.map);
            if (m.isDirectory() && Bestanden.prulLees(p.map).length() > 0) { prulIets = true; prul += Bestanden.omvang(m, 50_000, System.currentTimeMillis() + 1000)[0]; }
        }
        return new JSONObject().put("ok", true).put("bezig", RUIMTE_BEZIG.get()).put("nr", r.nummer).put("ronde", r.json()).put("tools", r.tools)
                .put("prul", prulIets).put("prulS", prul).toString();
    }

    /** Wat er al gevonden is (of er nu gezocht wordt); antwoord onBestandenRuimte. */
    @JavascriptInterface public void bestandenRuimteStand() {
        if (!mag()) return;
        new Thread(App.veilig(() -> {
            String uit;
            try { uit = ruimteJson(ronde.get()); } catch (Throwable e) { uit = fout(e); }
            a.js("onBestandenRuimte", uit);
        }), "bestanden-ruimte-stand").start();
    }

    /** Eén ronde langs alle opslag: {minKb, verborgen}. Op een eigen draad; antwoord onBestandenRuimte. Meteen "" als hij loopt. */
    @JavascriptInterface public String bestandenRuimte(String json) {
        if (!mag()) return "{\"ok\":false}";
        final long min; final boolean verborgen;
        try {
            if (!MainActivity.hasFilesAccess(ctx)) throw new Bestanden.Fout(Taal.T("Tools heeft nog geen toegang tot je bestanden"));
            JSONObject o = new JSONObject(json);
            min = BestandenRuimte.minKb(o.optInt("minKb")) * 1000L; verborgen = o.optBoolean("verborgen");
        } catch (Throwable e) { return fout(e); }
        if (!RUIMTE_BEZIG.compareAndSet(false, true)) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even")));
        ruimteStop = false;
        new Thread(App.veilig(() -> {
            String uit; final BestandenRuimte.Ronde nieuw;
            try (Voortgang v = Voortgang.van(a, "bestanden-ruimte", 1)) {
                v.stap("zoeken", 0, 0);
                List<BestandenRuimte.Plek> l = new ArrayList<>();
                List<File> buiten = new ArrayList<>();
                File b = backupMap(ctx);
                if (b != null) buiten.add(b);
                for (Plek p : plekken(ctx)) l.add(new BestandenRuimte.Plek(p.id, p.map.getCanonicalFile(), buiten));
                BestandenRuimte.Ronde r = BestandenRuimte.zoek(l, min, verborgen, System.currentTimeMillis(), System.currentTimeMillis() + RUIMTE_ZOEK_MS, RUIMTE_VERGELIJK_MS, new RuimteKijk(v, true));
                r.tools = tools(ctx, b, r.gestopt ? 2000 : 15_000); r.nummer = RONDE_NR.incrementAndGet();
                ronde = new java.lang.ref.SoftReference<>(r); nieuw = r;
                App.log(ctx, "BESTANDEN", "ruimte: " + r.bestanden + " bekeken, dubbel " + r.dubbel.size() + ", oud " + r.oud.size() + " groepen" + (r.gestopt ? ", gestopt" : r.afgekapt || r.dubbelAfgekapt ? " (afgekapt)" : ""));
            } catch (Throwable e) {
                App.log(ctx, "BESTANDEN", "ruimte zoeken mislukt: " + e.getClass().getSimpleName());
                RUIMTE_BEZIG.set(false);
                a.js("onBestandenRuimte", fout(e)); return;
            }
            RUIMTE_BEZIG.set(false);
            try { uit = ruimteJson(nieuw); } catch (Throwable e) { uit = fout(e); }
            a.js("onBestandenRuimte", uit);
        }), "bestanden-ruimte").start();
        return "";
    }

    /** De ronde stoppen; wat al gevonden is, blijft staan. */
    @JavascriptInterface public void bestandenRuimteStop() { ruimteStop = true; }

    /** De oude bestanden van een groep: {ok, items, n, s}. */
    @JavascriptInterface public String bestandenRuimteOud(int nr, int groep, int maanden) {
        if (!mag()) return "{\"ok\":false}";
        try { return rondeVan(nr).oudJson(groep, maanden).put("ok", true).toString(); } catch (Throwable e) { return fout(e); }
    }

    private static BestandenRuimte.Ronde rondeVan(int nr) throws Bestanden.Fout {
        BestandenRuimte.Ronde r = ronde.get();
        if (r == null || nr != r.nummer || verlopen(r)) throw new Bestanden.Fout(Taal.T("Zoek eerst opnieuw"));
        return r;
    }
    private static boolean verlopen(BestandenRuimte.Ronde r) { return Math.abs(System.currentTimeMillis() - r.nu) > BestandenRuimte.GELDIG_MS; }

    /**
     * Weghalen: {nr, prul, stukken:[nummers]} of {nr, prul, dubbel:[{g, houd}]} (van elke groep blijft houd staan). Naar de
     * prullenbak als die aan staat; prul = wat het scherm zei, verschilt dat van de instelling dan gebeurt er niets.
     * Antwoord onBestandenRuimteWeg; meteen "" als het loopt.
     */
    @JavascriptInterface public String bestandenRuimteWeg(String json) {
        if (!mag()) return "{\"ok\":false}";
        final BestandenRuimte.Ronde r; final JSONObject o;
        final boolean prul = prulAan(ctx);
        try {
            if (!MainActivity.hasFilesAccess(ctx)) throw new Bestanden.Fout(Taal.T("Tools heeft nog geen toegang tot je bestanden"));
            o = new JSONObject(json); r = rondeVan(o.optInt("nr", -1));
            if (o.optBoolean("prul") != prul) throw new Bestanden.Fout(Taal.T("Dat lukte niet"));
        } catch (Throwable e) { return fout(e); }
        if (!BEZIG.compareAndSet(false, true)) return fout(new Bestanden.Fout(Taal.T("Er loopt al iets; wacht even")));
        new Thread(App.veilig(() -> {
            String uit;
            try (Voortgang v = Voortgang.van(a, "bestanden-ruimte", 1)) {
                v.stap("verwijderen", 0, 0);
                List<BestandenRuimte.Stuk> l = new ArrayList<>();
                java.util.Map<BestandenRuimte.Stuk, BestandenRuimte.Stuk> blijft = java.util.Collections.emptyMap();
                JSONArray d = o.optJSONArray("dubbel"), st = o.optJSONArray("stukken");
                if (d != null) { blijft = r.dubbelWeg(d); l.addAll(blijft.keySet()); }
                else if (st != null) l = BestandenRuimte.kies(r, st);
                BestandenRuimte.Uitkomst u = BestandenRuimte.haalWeg(r, l, blijft, prul, System.currentTimeMillis(), new RuimteKijk(v, false));
                App.log(ctx, "BESTANDEN", "ruimte: " + (prul ? "naar de prullenbak: " : "verwijderd: ") + u.n + (u.mis > 0 ? ", niet gelukt: " + u.mis : "") + (u.anders > 0 ? ", veranderd: " + u.anders : ""));
                uit = new JSONObject().put("ok", true).put("prullenbak", prul).put("n", u.n).put("s", u.s).put("mis", u.mis).put("anders", u.anders)
                        .put("fout", u.fout.isEmpty() ? "" : Taal.tx(ctx, u.fout)).put("stand", new JSONObject(ruimteJson(r))).toString();
            } catch (Throwable t) { uit = fout(t); }
            finally { BEZIG.set(false); }
            a.js("onBestandenRuimteWeg", uit);
        }), "bestanden-ruimte-weg").start();
        return "";
    }

    /** De backup-map van Tools als gewone map (op de telefoon of een SD-kaart), of null (bijv. een cloudmap). */
    static File backupMap(Context c) {
        try {
            Uri u = DoelMap.destUri(c);
            if (u == null || !"com.android.externalstorage.documents".equals(u.getAuthority())) return null;
            String tid = android.provider.DocumentsContract.getTreeDocumentId(u);
            int k = tid.indexOf(':');
            String vol = k < 0 ? tid : tid.substring(0, k), rel = k < 0 ? "" : tid.substring(k + 1);
            if (rel.isEmpty()) return null; // de hele opslag als backup-map: dan alleen de mappen met grote stukken overslaan (BestandenRuimte.mag)
            File f = new File("primary".equals(vol) ? Environment.getExternalStorageDirectory() : new File("/storage/" + vol), rel);
            return f.isDirectory() ? f.getCanonicalFile() : null;
        } catch (Throwable e) { return null; }
    }

    /** Wat Tools zelf gebruikt, per onderdeel: [{k, s}] (de grootste eerst; cache en backup apart). */
    static JSONArray tools(Context c, File backup, long ms) throws Exception {
        java.util.Map<String, long[]> m = new java.util.HashMap<>(); // bytes, en 1 als niet alles geteld is
        long tot = System.currentTimeMillis() + ms;
        deel(m, "files", c.getFilesDir(), tot);
        deel(m, "apart", c.getNoBackupFilesDir(), tot);
        deel(m, "buiten", c.getExternalFilesDir(null), tot);
        for (File f : new File[]{c.getCacheDir(), c.getExternalCacheDir()}) if (f != null) tel(m, "cache", f, tot);
        if (backup != null) tel(m, "backup", backup, tot);
        List<java.util.Map.Entry<String, long[]>> l = new ArrayList<>(m.entrySet());
        java.util.Collections.sort(l, (x, y) -> Long.compare(y.getValue()[0], x.getValue()[0]));
        JSONArray uit = new JSONArray();
        for (java.util.Map.Entry<String, long[]> e : l) if (e.getValue()[0] + e.getValue()[1] > 0) uit.put(new JSONObject().put("k", e.getKey()).put("s", e.getValue()[0]).put("meer", e.getValue()[1] > 0));
        return uit;
    }
    private static void deel(java.util.Map<String, long[]> m, String waar, File map, long tot) {
        File[] fs = map == null ? null : map.listFiles();
        if (fs != null) for (File f : fs) tel(m, BestandenRuimte.onderdeel(waar, f.getName()), f, tot);
    }
    private static void tel(java.util.Map<String, long[]> m, String k, File f, long tot) {
        long[] al = m.get(k), o = Bestanden.omvang(f, 200_000, tot);
        if (al == null) m.put(k, al = new long[2]);
        al[0] += o[0]; al[1] |= o[2];
    }

    /** Instellingen: {prullenbak: bool, dagen: int}. Geeft de nieuwe stand. */
    @JavascriptInterface public String bestandenInst(String json) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject o = new JSONObject(json);
            SharedPreferences.Editor e = prefs(ctx).edit();
            if (o.has("prullenbak")) e.putBoolean("prullenbak", o.optBoolean("prullenbak", true));
            if (o.has("dagen")) e.putInt("dagen", Bestanden.dagen(o.optInt("dagen")));
            e.apply();
            return new JSONObject().put("ok", true).put("prullenbak", prulAan(ctx)).put("dagen", dagen(ctx)).toString();
        } catch (Throwable e) { return fout(e); }
    }
}
