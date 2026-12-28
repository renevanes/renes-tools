package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Voortgang;

import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Brug voor de Documentlezer (Android.docLezer…). Het geopende bestand staat alleen in het geheugen (een stapel: een
 * bestand uit een zip of een bijlage komt erbovenop, Terug haalt het eraf); weg bij Sluiten of als de app stopt. Bestanden
 * uit "Openen met" zet DocOpenActivity klaar (zet). Audio en video gaan naar MediaKijkActivity, PDF's en foto's naar de
 * eigen viewer, e-boeken naar de e-reader. Bewaren in de documentenkluis en omzetten naar PDF alleen op Renes tik.
 */
public class DocLezerBridge extends BrugDeel {
    static final int REQ_DOC = 85;
    static final int MAX_STAPEL = 5;
    /** Zoveel bytes houdt de stapel samen hooguit vast (ruwe bestanden); daarboven gaat het onderste eraf. */
    static final long MAX_SAMEN = 96L * 1024 * 1024;
    private static final Object LOCK = new Object();

    static final class Niveau {
        final String naam; final byte[] data; final DocLezer.Uitkomst uit;
        /** Het model als JSON (met plaatjes); alleen van de bovenste twee bestanden, dieper maakt docLezer() hem opnieuw als je teruggaat. */
        volatile String json;
        Niveau(String naam, byte[] data, DocLezer.Uitkomst uit) { this.naam = naam; this.data = data; this.uit = uit; }
        /** Wat dit niveau ongeveer in het geheugen houdt: het bestand en de JSON (twee bytes per teken). */
        long gewicht() { String j = json; return data.length + (j == null ? 0 : 2L * j.length()); }
    }

    private static final Deque<Niveau> STAPEL = new ArrayDeque<>();
    private static File media; // een audio- of videobestand uit een zip of bijlage, tijdelijk in de cache
    /** Wat "Openen met" opleverde ({"ok":true} of {"error":…}), voor de interface als die opent. */
    static volatile String wacht;
    /** Rene koos Open houden (menu ⋯): het document blijft na het verlaten van de Documentlezer en na sluiten van de app
     *  (zolang de app in het geheugen blijft). Alleen in het geheugen; een nieuw bestand of Sluiten zet het uit. */
    static volatile boolean houden;

    DocLezerBridge(MainActivity act) { super(act); }

    static File werkMap(Context c) { return PdfTools.dir(c, "doclezer"); }

    /** Bij het starten: wat van een vorige keer in de werkmap staat (in de cache, nooit van Rene zelf). */
    static void opruimen(Context c) {
        File d = new File(c.getCacheDir(), "doclezer");
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    /** Alles weg (Sluiten, een nieuw bestand). */
    static void wis(Context c) {
        synchronized (LOCK) { STAPEL.clear(); houden = false; }
        File[] fs = werkMap(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
        media = null;
    }

    private static String fout(Context c, Throwable e) {
        String m = e instanceof DocXml.Fout && e.getMessage() != null ? e.getMessage()
                : e instanceof OutOfMemoryError ? Taal.T("Dit bestand is te groot om te openen")
                : Taal.T("Dit bestand kan niet worden geopend");
        try { return new JSONObject().put("error", Taal.tx(c, m)).toString(); } catch (Exception x) { return "{\"error\":\"\"}"; }
    }

    /** Een bestand openen (bovenop de stapel als erbij, anders als enige). Geeft het antwoord voor onDocLezer. */
    static String open(Context c, String naam, byte[] data, boolean erbij) {
        try {
            DocLezer.Uitkomst u = DocLezer.lees(naam, data);
            Niveau n = new Niveau(naam, data, u);
            n.json = u.model.json(DocLezerBridge::dataUrl); // hier op de werkdraad, niet in docLezer() (dat houdt de pagina vast)
            synchronized (LOCK) { erop(STAPEL, n, erbij); if (!erbij) houden = false; }
            App.log(c, "LEZER", "geopend: " + u.model.soort);
            return "{\"ok\":true}";
        } catch (Throwable t) {
            App.log(c, "LEZER", "openen mislukt: " + (t instanceof DocXml.Fout ? "niet te lezen" : t.getClass().getSimpleName()));
            return fout(c, t);
        }
    }

    /**
     * Een niveau bovenop de stapel (zonder erbij als enige). Het niveau direct eronder houdt zijn JSON (Terug is dan meteen
     * klaar), dieper gaat hij weg (docLezer() maakt hem opnieuw). Zijn bestanden en JSON samen meer dan MAX_SAMEN, dan eerst
     * die JSON weg en daarna het onderste niveau, net als bij te veel niveaus.
     */
    static void erop(Deque<Niveau> stapel, Niveau n, boolean erbij) {
        if (!erbij) stapel.clear();
        Niveau onder = stapel.peek();
        for (Niveau x : stapel) if (x != onder) x.json = null;
        long samen = n.gewicht();
        for (Niveau x : stapel) samen += x.gewicht();
        if (onder != null && samen > MAX_SAMEN) { samen -= onder.gewicht(); onder.json = null; samen += onder.gewicht(); }
        while (!stapel.isEmpty() && (stapel.size() >= MAX_STAPEL || samen > MAX_SAMEN)) samen -= stapel.removeLast().gewicht();
        stapel.push(n);
    }

    /**
     * MainActivity.onTrimMemory (de app uit beeld of geheugennood): de JSON van alle niveaus weg (docLezer() maakt hem
     * opnieuw). Bij alles (TRIM_MEMORY_COMPLETE, alleen tot Android 13) de hele stapel, net als bij Sluiten.
     */
    static void minderGeheugen(Context c, boolean alles) {
        if (alles) { wis(c); return; }
        synchronized (LOCK) { for (Niveau x : STAPEL) x.json = null; }
    }

    /**
     * Wens van Rene (14-12-2026): een document blijft niet in de lezer na afsluiten, tenzij hij Open houden koos. Vanuit
     * MainActivity: de app start opnieuw (niet voor Openen met) of het venster gaat echt dicht. Een losse app van een andere
     * tool laat het staan (die heeft er niets mee te maken).
     */
    static void naAfsluiten(Context c, String solo, String open) {
        if (houden || "doclezer".equals(open) || (solo != null && !"doclezer".equals(solo))) return;
        boolean iets; synchronized (LOCK) { iets = !STAPEL.isEmpty(); }
        if (iets) wis(c);
    }

    /** De foutmelding uit een antwoord van open/zet ({"error":…}), of null als het gelukt is. Een lege melding = de algemene. */
    static String foutUit(String antwoord) {
        if (antwoord == null) return null;
        try {
            JSONObject o = new JSONObject(antwoord);
            if (!o.has("error")) return null;
            return o.optString("error", "");
        } catch (Exception e) { return null; }
    }

    /** Uit "Openen met" (DocOpenActivity): klaarzetten voor als de interface er is. */
    static String zet(Context c, String naam, byte[] data) {
        // Pas na een gelukt openen het oude weg: lukt het niet, dan blijft wat er in de lezer stond (Tools opent dan niet).
        minderGeheugen(c, false); // de JSON van het oude kan weg (wordt zo nodig opnieuw gemaakt): ruimte voor het nieuwe
        String r = open(c, naam, data, false);
        if (foutUit(r) == null) {
            File[] fs = werkMap(c).listFiles();
            if (fs != null) for (File f : fs) f.delete();
            media = null;
        }
        return r;
    }

    // ---------- brug ----------

    /** Wat "Openen met" net opleverde (een foutmelding of ok), één keer; "" als er niets wacht. */
    @JavascriptInterface public String docLezerWacht() { String w = wacht; wacht = null; return w == null ? "" : w; }

    @JavascriptInterface public void docLezerKies() {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { a.startActivityForResult(i, REQ_DOC); }
            catch (Exception e) { a.js("onDocLezer", fout(ctx, new DocXml.Fout(Taal.T("Bestanden kiezen lukt niet op deze telefoon")))); }
        });
    }

    /** Gekozen (vanuit MainActivity.onActivityResult of Bron); u == null = geannuleerd. */
    static void opGekozen(MainActivity a, Uri u) {
        if (u == null) { a.js("onDocLezer", "{\"cancelled\":true}"); return; }
        final Context c = a.getApplicationContext();
        String type = "";
        try { type = c.getContentResolver().getType(u); } catch (Exception ignored) { }
        if (type != null && (type.startsWith("audio/") || type.startsWith("video/"))) { // niet in het geheugen: meteen afspelen
            MediaKijkActivity.start(a, u, PdfTools.displayName(c, u), true);
            a.js("onDocLezer", "{\"media\":true}");
            return;
        }
        new Thread(Doorwerken.door("doclezer", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "lezer", 1)) {
                byte[] b;
                try (java.io.InputStream in = v.open(a, u)) { b = DocXml.lees(in, DocLezer.MAX_BESTAND); }
                if (b == null) throw new DocXml.Fout(Taal.T("Dit bestand is te groot om te openen"));
                v.stap("verwerken", 0, 0);
                wis(c);
                r = open(c, PdfTools.displayName(c, u), b, false);
            } catch (Throwable t) { r = fout(c, t); }
            a.js("onDocLezer", r);
        }), "doclezer").start();
    }

    /** Alleen wat er bovenop staat (naam, diepte, grootte), zonder het model te maken: om na terugkomen goedkoop te kijken of het nog hetzelfde is. */
    @JavascriptInterface public String docLezerBoven() {
        synchronized (LOCK) {
            Niveau n = STAPEL.peek();
            return n == null ? "" : "{\"naam\":" + JSONObject.quote(n.naam) + ",\"diepte\":" + STAPEL.size() + ",\"grootte\":" + n.data.length + "}";
        }
    }

    /** Het geopende document als JSON (met plaatjes als data:-adres), of "" als er niets open staat. */
    @JavascriptInterface public String docLezer() {
        Niveau n;
        int diepte;
        synchronized (LOCK) { n = STAPEL.peek(); diepte = STAPEL.size(); }
        if (n == null) return "";
        try {
            String j = n.json;
            if (j == null) { j = n.uit.model.json(DocLezerBridge::dataUrl); synchronized (LOCK) { if (STAPEL.peek() == n) n.json = j; } }
            return "{\"naam\":" + JSONObject.quote(n.naam) + ",\"diepte\":" + diepte + ",\"grootte\":" + n.data.length + ",\"houden\":" + houden + ",\"model\":" + j + "}";
        } catch (OutOfMemoryError e) { return fout(ctx, e); }
    }

    /** Open houden aan of uit (alleen als er iets open staat). Geeft de stand terug. */
    @JavascriptInterface public boolean docLezerHouden(boolean aan) {
        synchronized (LOCK) { houden = aan && !STAPEL.isEmpty(); return houden; }
    }

    /** Een bestand uit het archief of een bijlage openen (bovenop de stapel). Antwoord onDocLezer. */
    @JavascriptInterface public void docLezerItem(int i) {
        new Thread(Doorwerken.door("doclezer-item", App.veilig(() -> {
            String r;
            try {
                Niveau n; synchronized (LOCK) { n = STAPEL.peek(); }
                if (n == null) throw new DocXml.Fout(Taal.T("Open het bestand opnieuw"));
                String naam; byte[] b;
                if (n.uit.archief != null) {
                    if (i < 0 || i >= n.uit.archiefInhoud.size()) throw new DocXml.Fout(Taal.T("Dit bestand staat niet in het archief"));
                    naam = n.uit.archiefInhoud.get(i)[0];
                    b = DocXml.item(n.uit.archief, i, DocLezer.MAX_BESTAND);
                    if (b == null) throw new DocXml.Fout(Taal.T("Dit bestand is te groot om te openen"));
                } else {
                    if (i < 0 || i >= n.uit.bijlagen.size()) throw new DocXml.Fout(Taal.T("Deze bijlage is er niet meer"));
                    naam = n.uit.bijlagen.get(i).naam; b = n.uit.bijlagen.get(i).data;
                }
                int k = naam.lastIndexOf('/'); if (k >= 0) naam = naam.substring(k + 1);
                r = open(ctx, naam, b, true);
            } catch (Throwable t) { r = fout(ctx, t); }
            a.js("onDocLezer", r);
        }, () -> a.js("onDocLezer", fout(ctx, new Exception())))), "doclezer-item").start();
    }

    /** Terug naar het bestand eronder (archief of e-mail). false = er is niets onder. */
    @JavascriptInterface public boolean docLezerTerug() {
        synchronized (LOCK) { if (STAPEL.size() <= 1) return false; STAPEL.pop(); return true; }
    }

    @JavascriptInterface public void docLezerSluit() { new Thread(App.veilig(() -> wis(ctx)), "doclezer-wis").start(); }

    /** Een PDF of foto in de eigen viewer, audio/video in de speler, een e-boek in de e-reader. */
    @JavascriptInterface public void docLezerElders() {
        new Thread(Doorwerken.door("doclezer-elders", App.veilig(() -> {
            String r = "{\"ok\":true}";
            try {
                Niveau n; synchronized (LOCK) { n = STAPEL.peek(); }
                if (n == null) throw new DocXml.Fout(Taal.T("Open het bestand opnieuw"));
                String soort = n.uit.model.soort;
                if (!java.util.Arrays.asList("pdf", "beeld", "epub", "media").contains(soort)) throw new DocXml.Fout(Taal.T("Dit bestand staat al hier in de Documentlezer"));
                if ("epub".equals(soort)) {
                    if (n.data.length > EreaderBook.MAX_FILE) throw new DocXml.Fout(Taal.T("Dit boek is te groot voor de e-reader"));
                    try (Voortgang v = Voortgang.van(a, "ereader", 1)) { JSONObject boek = Ereader.add(ctx, n.naam, n.data, v); r = new JSONObject().put("ereader", boek.optString("id")).toString(); }
                } else {
                    String ext = "pdf".equals(soort) ? "pdf" : "beeld".equals(soort) ? DocLezer.beeld(n.data) : extensie(n.naam);
                    if ("beeld".equals(soort) && !java.util.Arrays.asList("jpg", "jpeg", "png", "webp", "gif", "heic").contains(ext)) throw new DocXml.Fout(Taal.T("Dit plaatje kan de viewer niet groot tonen"));
                    File d = "media".equals(soort) ? werkMap(ctx) : new File(PdfTools.dir(ctx, PdfViewActivity.DIR), Long.toHexString(System.nanoTime()));
                    if (!d.isDirectory() && !d.mkdirs()) throw new DocXml.Fout(Taal.T("Geen ruimte om het bestand te openen"));
                    String basis = PdfTools.base(n.naam);
                    File f = new File(d, (basis.isEmpty() ? "bestand" : basis) + "." + (ext == null || ext.isEmpty() ? "bin" : ext));
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(n.data); }
                    if ("media".equals(soort)) { if (media != null) media.delete(); media = f; a.h.post(() -> MediaKijkActivity.start(a, Uri.fromFile(f), n.naam, false)); }
                    else a.h.post(() -> {
                        try { a.startActivity(new Intent(a, PdfViewActivity.class).setData(PdfProvider.uri(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                        catch (Exception e) { a.js("onDocLezerElders", fout(ctx, e)); }
                    });
                }
            } catch (Throwable t) { r = fout(ctx, t); }
            a.js("onDocLezerElders", r);
        }, () -> a.js("onDocLezerElders", fout(ctx, new Exception())))), "doclezer-elders").start();
    }

    /**
     * Losse app Documentlezer (ook via "Openen met"): een e-boek dat net in de e-reader kwam daar lezen. De e-reader hoort
     * niet bij deze losse app, dus Tools zelf opent bij de e-reader (met het boek; app-slot zoals altijd).
     */
    @JavascriptInterface public void docLezerNaarEreader(String id) {
        if (!a.isSolo() || id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) return;
        a.h.post(() -> {
            try { a.startActivity(new Intent(a, MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("open", "ereader:" + id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)); }
            catch (Exception ignored) { }
        });
    }

    static String extensie(String naam) {
        int k = naam == null ? -1 : naam.lastIndexOf('.');
        String e = k < 0 ? "" : naam.substring(k + 1).toLowerCase(java.util.Locale.ROOT);
        return e.matches("[a-z0-9]{1,5}") ? e : "";
    }

    /** Het bestand zoals het is in de documentenkluis (alleen met de kluis open). Antwoord onDocLezerKluis {id} of {error}. */
    @JavascriptInterface public void docLezerNaarKluis() {
        new Thread(Doorwerken.door("doclezer-kluis", App.veilig(() -> {
            String r;
            try {
                Niveau n; synchronized (LOCK) { n = STAPEL.peek(); }
                if (n == null) throw new DocXml.Fout(Taal.T("Open het bestand opnieuw"));
                if (!a.kluisOk()) throw new DocXml.Fout(Taal.T("De kluis is op slot"));
                String naam = DocumentMeta.text(n.naam.isEmpty() ? Taal.t(ctx, "Document") : n.naam, 120, false, "Naam");
                JSONObject d = Kluis.addStream(ctx, new java.io.ByteArrayInputStream(n.data), naam, mime(naam), Taal.t(ctx, "Documenten"), new JSONObject().put("source", "lezer"));
                r = new JSONObject().put("id", d.optString("id")).toString();
            } catch (Throwable t) { r = fout(ctx, t instanceof DocXml.Fout ? t : new DocXml.Fout(Taal.T("Bewaren in de kluis lukte niet."))); }
            a.js("onDocLezerKluis", r);
        }, () -> a.js("onDocLezerKluis", fout(ctx, new Exception())))), "doclezer-kluis").start();
    }

    static String mime(String naam) {
        String e = extensie(naam);
        String m = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return m == null ? "application/octet-stream" : m;
    }

    /** Een PDF van wat de lezer toont, onder Gemaakt (daarna vanzelf de kluis in, zoals elk resultaat). Antwoord onDocLezerPdf {name}. */
    @JavascriptInterface public void docLezerPdf() {
        new Thread(Doorwerken.door("doclezer-pdf", App.veilig(() -> {
            String r;
            try {
                Niveau n; synchronized (LOCK) { n = STAPEL.peek(); }
                if (n == null) throw new DocXml.Fout(Taal.T("Open het bestand opnieuw"));
                String basis = PdfTools.base(n.uit.model.titel.isEmpty() ? n.naam : n.uit.model.titel);
                File out = PdfTools.outFile(ctx, basis.isEmpty() ? Taal.t(ctx, "Document") : basis);
                File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
                DocPdf.maak(n.uit.model, tmp);
                if (!tmp.renameTo(out)) { tmp.delete(); throw new DocXml.Fout(Taal.T("Opslaan lukte niet.")); }
                r = new JSONObject().put("name", out.getName()).toString();
            } catch (Throwable t) { r = fout(ctx, t instanceof DocXml.Fout ? t : new DocXml.Fout(Taal.T("Omzetten naar PDF lukte niet"))); }
            a.js("onDocLezerPdf", r);
        }, () -> a.js("onDocLezerPdf", fout(ctx, new Exception())))), "doclezer-pdf").start();
    }

    // ---------- plaatjes ----------

    /** Een plaatje als data:-adres, verkleind tot hooguit 1600 px (geen plaatjes van internet; svg alleen in een img). */
    static String dataUrl(byte[] b, String mime) {
        try {
            String soort = DocLezer.beeld(b);
            if ("image/svg+xml".equals(mime)) return b.length < 2_000_000 ? "data:image/svg+xml;base64," + android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP) : null;
            if ("gif".equals(soort) && b.length < 3_000_000) return "data:image/gif;base64," + android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(b, 0, b.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int s = 1; while (Math.max(o.outWidth, o.outHeight) / s > 1600) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = s;
            Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length, o2);
            if (bm == null) return null;
            try {
                java.io.ByteArrayOutputStream uit = new java.io.ByteArrayOutputStream();
                boolean png = "png".equals(soort) && bm.hasAlpha();
                bm.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 85, uit);
                return "data:image/" + (png ? "png" : "jpeg") + ";base64," + android.util.Base64.encodeToString(uit.toByteArray(), android.util.Base64.NO_WRAP);
            } finally { bm.recycle(); }
        } catch (Throwable t) { return null; }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_DOC) return false;
        opGekozen(a, gekozen(res, data));
        return true;
    }

    @Override int kiezer(String naam) { return "doclezer".equals(naam) ? REQ_DOC : -1; }
}
