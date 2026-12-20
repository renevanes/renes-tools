package nl.rene.tools;

import nl.rene.kern.Voortgang;

import nl.rene.kern.Taal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** ID-bronnen blijven in privé-cache. Uitvoer bevat uitsluitend opnieuw getekende, afgeschermde pixels. */
final class IdCopy {
    static final int MAX_PAGES = 4, EDGE = 2400;
    private final List<Source> pages = new ArrayList<>();
    /** Pagina's waarvoor al is gekeken of ze gedraaid staan (herken). */
    private final java.util.Set<Integer> draaiGemeld = new java.util.HashSet<>();
    private File dir;
    private String revision = "";
    private volatile boolean closed;
    /** De laatste opdracht om velden te herkennen: een oudere stopt (na draaien of bijsnijden telt alleen de nieuwste). */
    private volatile int herkenVolg;
    static final long HERKEN_MAX_MS = 45000;
    private static boolean CLEANED;
    private static final java.util.Set<File> PENDING = new java.util.HashSet<>();

    static final class Source {
        final File file; final int page;
        Source(File file, int page) { this.file = file; this.page = page; }
    }

    synchronized boolean clear() {
        closed = true; revision = ""; pages.clear();
        retryPending();
        if (dir == null) return true;
        File previous = dir;
        boolean removed;
        try { removed = erase(previous); } catch (Throwable ignored) { removed = false; }
        if (removed) { dir = null; return true; }
        synchronized (PENDING) { PENDING.add(previous); }
        return false;
    }

    private static boolean erase(File d) {
        File[] files = d.listFiles(); boolean ok = true;
        if (files != null) for (File f : files) if (!f.delete() && f.exists()) ok = false;
        return ok && (d.delete() || !d.exists());
    }

    private static void retryPending() {
        synchronized (PENDING) { java.util.Iterator<File> it = PENDING.iterator(); while (it.hasNext()) { File d = it.next(); try { if (erase(d)) it.remove(); } catch (Throwable ignored) { } } }
    }

    static synchronized void cleanStale(Context c) {
        if (CLEANED || !App.unlocked(c)) return;
        CLEANED = true;
        File[] dirs = c.getCacheDir().listFiles();
        if (dirs != null) for (File d : dirs) if (d.isDirectory() && d.getName().startsWith("id-copy-")) { if (!erase(d)) synchronized (PENDING) { PENDING.add(d); } }
        File stage=new File(c.getCacheDir(),"master-export");if(stage.isDirectory()&&!erase(stage))synchronized(PENDING){PENDING.add(stage);}
        File[] outputs = new File(c.getCacheDir(), "pdf-out").listFiles();
        if (outputs != null) for (File f : outputs) if (f.getName().startsWith("idcopy-") && f.getName().endsWith(".tmp") && !f.delete())
            synchronized (PENDING) { PENDING.add(f); }
    }

    /** Zonder balk; ook gebruikt door tests/telefoon/idcopy/IdCopyDeviceTest (via reflectie). */
    JSONObject add(Context c, List<Uri> uris) throws Exception { return add(c, uris, Voortgang.GEEN); }
    synchronized JSONObject add(Context c, List<Uri> uris, Voortgang v) throws Exception {
        if (closed) throw new Exception(Taal.T("Kies de ID-kopie opnieuw"));
        cleanStale(c); retryPending();
        if (uris == null || uris.isEmpty()) return new JSONObject().put("cancelled", true);
        if (uris.size() > MAX_PAGES) throw new Exception(Taal.T("Kies maximaal vier pagina's"));
        if (dir == null) { dir = new File(c.getCacheDir(), "id-copy-" + java.util.UUID.randomUUID()); if (!dir.mkdirs()) throw new Exception(Taal.T("Werkbestand maken lukt niet")); }
        List<Source> added = new ArrayList<>(); List<File> copied = new ArrayList<>();
        try {
            for (int k = 0; k < uris.size(); k++) {
                Uri u = uris.get(k); v.bestand(k); v.stap("lezen", 0, 0);
                File f = new File(dir, java.util.UUID.randomUUID().toString()); copied.add(f);
                PdfTools.copy(c, u, f, 24L * 1024 * 1024); v.stap("verwerken", 0, 0);
                if (isPdf(f)) {
                    try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(fd)) {
                        if (pages.size() + added.size() + r.getPageCount() > MAX_PAGES) throw new Exception(Taal.T("Kies maximaal vier pagina's"));
                        for (int i = 0; i < r.getPageCount(); i++) added.add(new Source(f, i));
                    }
                } else {
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(f.getPath(), o);
                    if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception(Taal.T("Kies een leesbare foto of PDF"));
                    added.add(new Source(f, -1));
                }
                if (pages.size() + added.size() > MAX_PAGES) throw new Exception(Taal.T("Kies maximaal vier pagina's"));
            }
        } catch (Throwable e) {
            for (File f : copied) f.delete();
            if (e instanceof Exception) throw (Exception) e;
            throw new Exception(Taal.T("Dit bestand is te groot of niet leesbaar"));
        }
        pages.addAll(added); revision = java.util.UUID.randomUUID().toString();
        return new JSONObject().put("revision", revision).put("pages", pages.size());
    }

    /** Kaartfoto's (JPEG) uit Stamgegevens als pagina's; de bytes worden daarna gewist. Zelfde werkmap en grenzen als kiezen. */
    synchronized JSONObject addImages(Context c, List<byte[]> images) throws Exception {
        if (closed) throw new Exception(Taal.T("Kies de ID-kopie opnieuw"));
        cleanStale(c); retryPending();
        if (images == null || images.isEmpty()) return new JSONObject().put("cancelled", true);
        if (pages.size() + images.size() > MAX_PAGES) throw new Exception(Taal.T("Kies maximaal vier pagina's"));
        if (dir == null) { dir = new File(c.getCacheDir(), "id-copy-" + java.util.UUID.randomUUID()); if (!dir.mkdirs()) throw new Exception(Taal.T("Werkbestand maken lukt niet")); }
        List<Source> added = new ArrayList<>();
        try {
            for (byte[] b : images) {
                File f = new File(dir, java.util.UUID.randomUUID().toString());
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(f.getPath(), o);
                if (o.outWidth <= 0 || o.outHeight <= 0) { f.delete(); throw new Exception(Taal.T("Kies een leesbare foto of PDF")); }
                added.add(new Source(f, -1));
            }
        } catch (Throwable e) {
            for (Source s : added) s.file.delete();
            if (e instanceof Exception) throw (Exception) e;
            throw new Exception(Taal.T("Dit bestand is te groot of niet leesbaar"));
        } finally { for (byte[] b : images) java.util.Arrays.fill(b, (byte) 0); }
        pages.addAll(added); revision = java.util.UUID.randomUUID().toString();
        return new JSONObject().put("revision", revision).put("pages", pages.size());
    }

    private static boolean isPdf(File f) throws Exception {
        byte[] header = new byte[5];
        try (FileInputStream in = new FileInputStream(f)) { return in.read(header) == 5 && "%PDF-".equals(new String(header, java.nio.charset.StandardCharsets.US_ASCII)); }
    }

    /** Eén pagina weghalen (wens van Rene, 17-12-2026: vaak is alleen de voorzijde nodig). Het werkbestand gaat weg als
     *  geen andere pagina het nog gebruikt (een PDF geeft meer pagina's uit één bestand). Daarna een nieuwe revisie. */
    synchronized JSONObject weg(String token, int index) throws Exception {
        check(token);
        if (index < 0 || index >= pages.size() || pages.size() < 2) throw new Exception(Taal.T("Ongeldige pagina"));
        Source s = pages.remove(index);
        boolean gedeeld = false; for (Source o : pages) if (o.file.equals(s.file)) gedeeld = true;
        if (!gedeeld && !s.file.delete() && s.file.exists()) synchronized (PENDING) { PENDING.add(s.file); }
        // de nummers van de pagina's erna schuiven één op (de interface onthoudt per pagina dat de stand al gemeld is)
        java.util.Set<Integer> was = new java.util.HashSet<>(draaiGemeld); draaiGemeld.clear();
        for (int i : was) if (i < index) draaiGemeld.add(i); else if (i > index) draaiGemeld.add(i - 1);
        revision = java.util.UUID.randomUUID().toString();
        return new JSONObject().put("revision", revision).put("pages", pages.size());
    }

    private void check(String token) throws Exception {
        if (closed || revision.isEmpty() || !revision.equals(token) || pages.isEmpty()) throw new Exception(Taal.T("Kies de ID-kopie opnieuw"));
    }

    private Bitmap render(int index, int turn, int edge) throws Exception {
        if (index < 0 || index >= pages.size() || turn < 0 || turn > 3) throw new Exception(Taal.T("Ongeldige pagina"));
        Source source = pages.get(index); Bitmap image;
        if (source.page < 0) image = PdfTools.decode(source.file, edge);
        else try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(source.file, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(fd); PdfRenderer.Page p = r.openPage(source.page)) {
            float scale = (float) edge / Math.max(p.getWidth(), p.getHeight());
            image = Bitmap.createBitmap(Math.max(1, Math.round(p.getWidth() * scale)), Math.max(1, Math.round(p.getHeight() * scale)), Bitmap.Config.ARGB_8888);
            image.eraseColor(Color.WHITE); p.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
        }
        if (image == null) throw new Exception(Taal.T("Kies een leesbare foto of PDF"));
        if (turn != 0) { Matrix m = new Matrix(); m.postRotate(turn * 90); Bitmap rotated = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), m, true); if (rotated != image) image.recycle(); image = rotated; }
        // Ook transparante plaatjes krijgen een vaste achtergrond. Werk altijd op eigen schrijfbare pixels.
        Bitmap flat = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
        flat.eraseColor(Color.WHITE); new Canvas(flat).drawBitmap(image, 0, 0, null); image.recycle(); return flat;
    }

    synchronized JSONObject preview(String token, int page, int turn) throws Exception { return preview(token, page, turn, null); }
    /** Voorbeeld met een bewerking (bijsnijden, rechtzetten: FotoOps uit Foto bewerken, op de gedraaide pagina); null = zonder. */
    synchronized JSONObject preview(String token, int page, int turn, FotoOps ops) throws Exception {
        check(token); Bitmap b = bewerkt(render(page, turn, 1200), ops, 1200);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 88, out);
            return new JSONObject().put("revision", token).put("page", page).put("turn", turn).put("w", b.getWidth()).put("h", b.getHeight())
                    .put("image", "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP));
        } finally { b.recycle(); }
    }

    /**
     * Velden herkennen op een pagina (IdVelden): de tekst met de lokale tekstherkenning, de pasfoto met de gezichtsherkenning
     * van Android. Alles op de telefoon; de uitkomst is een voorstel. Het tekenen gebeurt onder het slot, het lezen (een paar
     * tellen) erbuiten, zodat bladeren niet wacht.
     */
    JSONObject herken(Context c, String token, int page, int turn, FotoOps ops) throws Exception {
        final int volg = ++herkenVolg; final long eind = android.os.SystemClock.elapsedRealtime() + HERKEN_MAX_MS;
        Bitmap b; synchronized (this) { check(token); b = bewerkt(render(page, turn, 1800), ops, 1800); }
        try {
            int w = b.getWidth(), h = b.getHeight(); double verhouding = (double) w / h;
            // Stap 1, houvast: de strook (MrzOcr: alle vier de richtingen, met de controlecijfers) en het gezicht op de pasfoto.
            long t0 = android.os.SystemClock.elapsedRealtime();
            // het spoor van de strooklezer (alleen aantallen en ja/nee) komt in het logboek als er geen strook gevonden is
            MrzOcr.Spoor spoor = new MrzOcr.Spoor(); MrzOcr.volg(spoor); IdStappen.Strook strook;
            try { strook = IdStappen.van(strook(b, () -> !closed && volg == herkenVolg && android.os.SystemClock.elapsedRealtime() < eind)); } finally { MrzOcr.volg(null); }
            long t1 = android.os.SystemClock.elapsedRealtime();
            int[] draai = new int[1]; double[][] gezichten = gezichten(b, draai);
            long t2 = android.os.SystemClock.elapsedRealtime();
            // Stap 2, stand: de strook gaat voor het gezicht. Staat de foto op zijn kant of op zijn kop, dan eerst rechtop, daarna pas lezen.
            if (volg != herkenVolg || closed) throw new Exception(Taal.T("Kies de ID-kopie opnieuw"));
            int kwart = IdStappen.draai(strook, draai[0], gezichten.length);
            // Eén keer per pagina: draait de interface niet (Rene draaide zelf, of tekende al vlakken), dan vraagt ze opnieuw en wordt er gewoon gelezen.
            boolean eerst; synchronized (this) { check(token); if (volg != herkenVolg) throw new Exception(Taal.T("Kies de ID-kopie opnieuw")); eerst = draaiGemeld.add(page); }
            if (kwart != 0 && eerst) {
                JSONObject vs = IdStappen.verslag(strook, gezichten.length, draai[0], strook == null ? "" : strook.soort, strook != null && !strook.soort.isEmpty() ? "strook" : "geen", "onbekend", "", t1 - t0, t2 - t1, 0);
                log(c, "draaien", vs);
                return new JSONObject().put("revision", token).put("page", page).put("turn", turn).put("draai", kwart).put("velden", new JSONArray()).put("soort", "").put("gelezen", false).put("verslag", vs);
            }
            // Stap 3, de tekst lezen (de lokale tekstherkenning)
            int[] maat = new int[2];
            List<OcrIndeling.Woord> gelezen = RijbewijsOcr.pageWoorden(c, b, () -> !closed && volg == herkenVolg && android.os.SystemClock.elapsedRealtime() < eind, maat);
            if (volg != herkenVolg) throw new Exception(Taal.T("Kies de ID-kopie opnieuw"));
            long t3 = android.os.SystemClock.elapsedRealtime();
            List<IdVelden.Woord> woorden = new ArrayList<>();
            if (maat[0] > 0 && maat[1] > 0) for (OcrIndeling.Woord x : gelezen) woorden.add(new IdVelden.Woord(x.tekst, (double) x.x0 / maat[0], (double) x.y0 / maat[1], (double) x.x1 / maat[0], (double) x.y1 / maat[1], x.regel));
            synchronized (this) { check(token); }
            // Stap 4, soort, vorm en zijde: wat de strook zegt gaat voor de tekst (die kan een opschrift verkeerd lezen)
            IdStappen.Strook recht = strook != null && strook.kwart == 0 ? strook : null; // een strook die nog gedraaid moet, zegt niets over deze stand
            String soortTekst = IdVelden.soort(woorden);
            String soort = recht != null && !recht.soort.isEmpty() ? recht.soort : soortTekst;
            String soortBron = recht != null && !recht.soort.isEmpty() ? "strook" : soortTekst.isEmpty() ? "geen" : "tekst";
            IdVelden.Pagina pg = IdStappen.pagina(recht, verhouding);
            if (pg == null) pg = IdVelden.pagina(woorden, verhouding);
            // Stap 5, de velden: uit de tekst en het gezicht; de strook uit de strooklezer vervangt die uit de tekst
            List<IdVelden.Veld> lijst = IdVelden.uit(woorden, gezichten, verhouding);
            IdStappen.zetStrook(lijst, IdStappen.strookVeld(recht));
            boolean metStrook = false; for (IdVelden.Veld v : lijst) if (IdVelden.STROOK.equals(v.veld)) metStrook = true;
            String vorm = IdStappen.vorm(pg, soort), zijde = IdStappen.zijde(soort, metStrook, gezichten.length);
            JSONArray velden = new JSONArray();
            for (IdVelden.Veld v : lijst) velden.put(new JSONObject().put("veld", v.veld).put("x", v.x).put("y", v.y).put("w", v.w).put("h", v.h));
            JSONObject uit = new JSONObject().put("revision", token).put("page", page).put("turn", turn).put("velden", velden).put("soort", soort).put("zijde", zijde).put("gelezen", !woorden.isEmpty());
            if (pg != null) uit.put("pagina", new JSONObject().put("x", pg.x).put("y", pg.y).put("w", pg.w).put("h", pg.h).put("soort", pg.soort));
            // alleen tellingen (voor Melden, IdKopieMelding): hoeveel er gelezen is, nooit de tekst
            int[] tel = IdVelden.tel(woorden);
            uit.put("tel", new JSONObject().put("woorden", tel[0]).put("regels", tel[1]).put("strookregels", tel[2]).put("strooktekens", tel[3])
                    .put("opschrift", tel[4]).put("cijferwoorden", tel[5]).put("woordhoogte", tel[6]).put("gezichten", gezichten.length)
                    .put("ms", Math.max(0, HERKEN_MAX_MS - (eind - android.os.SystemClock.elapsedRealtime()))).put("breed", w).put("hoog", h));
            JSONObject vs = IdStappen.verslag(strook, gezichten.length, draai[0], soort, soortBron, vorm, zijde, t1 - t0, t2 - t1, t3 - t2);
            uit.put("verslag", vs); log(c, "klaar", vs);
            if (strook == null && !"rijbewijs".equals(soort)) try { App.log(c, "IDKOPIE", "herkennen " + spoor.tekst() + "; woorden " + tel[0] + ", regels " + tel[1] + ", strookregels " + tel[2]); } catch (Throwable ignored) { }
            return uit;
        } finally { b.recycle(); }
    }
    /**
     * De strook lezen met MrzOcr (alle vier de richtingen); null als er geen strook is of het lezen misgaat. Lukt het op de hele
     * foto niet (een opengeklapt paspoort: veel patroon, de tekens vallen weg of het is "te druk"), dan op de helften waar een
     * strook kan liggen (IdStappen.delen), met de plek terug naar de hele foto.
     */
    private static Mrz.Result strook(Bitmap b, java.util.function.BooleanSupplier door) {
        Mrz.Result best = null;
        try {
            int w = b.getWidth(), h = b.getHeight(); int[] px = new int[w * h]; b.getPixels(px, 0, w, 0, 0, w, h);
            for (int i = 0; i < px.length; i++) { int c = px[i]; px[i] = ((c >> 16 & 255) * 30 + (c >> 8 & 255) * 59 + (c & 255) * 11) / 100; }
            best = MrzOcr.read(px, w, h);
            if (best != null && best.anker()) return best;
            // alleen als er iets van een strook te zien was (of het beeld te druk was): een rijbewijs of voorkant kost zo geen extra tijd
            MrzOcr.Spoor sp = MrzOcr.spoor();
            if (best == null && sp != null && sp.regels.isEmpty() && sp.mildRegels.isEmpty() && sp.teDruk == 0 && sp.mildTeDruk == 0) return null;
            for (double[] d : IdStappen.delen(w, h)) {
                if (!door.getAsBoolean()) break;
                int x0 = (int) Math.round(d[0] * w), y0 = (int) Math.round(d[1] * h), dw = Math.min(w - x0, (int) Math.round(d[2] * w)), dh = Math.min(h - y0, (int) Math.round(d[3] * h));
                if (dw < 32 || dh < 32) continue;
                int[] deel = new int[dw * dh]; for (int y = 0; y < dh; y++) System.arraycopy(px, (y0 + y) * w + x0, deel, y * dw, dw);
                Mrz.Result r = MrzOcr.read(deel, dw, dh);
                if (r == null || r.vlak == null) continue;
                r.vlak = IdStappen.uitDeel(r.vlak, (double) x0 / w, (double) y0 / h, (double) dw / w, (double) dh / h);
                if (r.anker()) return r;
                if (best == null) best = r;
            }
            return best;
        } catch (Throwable e) { return best; }
    }
    /** Eén regel in het foutlogboek (soort IDKOPIE): alleen vaste woorden en getallen (IdStappen.regel), nooit tekst of de foto. */
    private static void log(Context c, String wat, JSONObject verslag) {
        try { App.log(c, "IDKOPIE", "herkennen " + wat + ": " + IdStappen.regel(verslag)); } catch (Throwable ignored) { }
    }
    /**
     * Gezichten (midden tussen de ogen en de afstand tussen de ogen, als deel van breedte en hoogte); leeg als het niet lukt.
     * Staat er rechtop geen gezicht en na een of meer kwartslagen (met de klok mee) wel, dan komt dat aantal in draai[0].
     */
    private static double[][] gezichten(Bitmap bron, int[] draai) {
        Bitmap klein = null;
        try {
            float f = Math.min(1f, 900f / Math.max(bron.getWidth(), bron.getHeight()));
            int w = Math.max(2, Math.round(bron.getWidth() * f)), h = Math.max(2, Math.round(bron.getHeight() * f));
            klein = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            new Canvas(klein).drawBitmap(bron, null, new android.graphics.Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
            double[][] recht = gezichtenIn(klein);
            if (recht.length > 0) return recht;
            // Alleen draaien bij een duidelijk gezicht in precies één stand: een toevallige treffer mag een goede foto niet draaien.
            int gevonden = 0, stand = 0;
            for (int k = 1; k <= 3; k++) {
                Matrix m = new Matrix(); m.postRotate(k * 90);
                Bitmap gedraaid = Bitmap.createBitmap(klein, 0, 0, w, h, m, true);
                try { for (double[] g : gezichtenIn(gedraaid)) if (g[3] >= 0.5 && g[2] >= 0.04) { gevonden++; stand = k; break; } }
                finally { if (gedraaid != klein) gedraaid.recycle(); }
            }
            if (gevonden == 1) draai[0] = stand;
            return recht;
        } catch (Throwable e) { return new double[0][]; }
        finally { if (klein != null) klein.recycle(); }
    }
    /** De gezichtsherkenning van Android wil RGB_565 en een even breedte; ze vindt alleen gezichten die rechtop staan. */
    private static double[][] gezichtenIn(Bitmap b) {
        Bitmap even = null;
        try {
            int w = b.getWidth() & ~1, h = b.getHeight(); if (w < 2 || h < 2) return new double[0][];
            even = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565); new Canvas(even).drawBitmap(b, 0, 0, null);
            android.media.FaceDetector.Face[] gevonden = new android.media.FaceDetector.Face[3];
            int n = new android.media.FaceDetector(w, h, gevonden.length).findFaces(even, gevonden);
            List<double[]> uit = new ArrayList<>(); android.graphics.PointF m = new android.graphics.PointF();
            for (int i = 0; i < n; i++) { if (gevonden[i] == null || gevonden[i].confidence() < 0.4f) continue; gevonden[i].getMidPoint(m); uit.add(new double[]{m.x / w, m.y / h, gevonden[i].eyesDistance() / w, gevonden[i].confidence()}); }
            return uit.toArray(new double[0][]);
        } catch (Throwable e) { return new double[0][]; }
        finally { if (even != null) even.recycle(); }
    }

    synchronized File save(Context c, String token, String json) throws Exception {
        return save(c,token,json,false);
    }
    synchronized File save(Context c,String token,String json,boolean staged)throws Exception {
        check(token);
        if (json == null || json.length() > 40000) throw new Exception(Taal.T("Ongeldige afscherming"));
        JSONObject plan = new JSONObject(json); JSONArray entries = plan.getJSONArray("pages");
        String watermark = plan.optString("watermark").trim(); IdMerk merk = IdMerk.lees(plan.optJSONObject("merk"));
        if (entries.length() != pages.size()) throw new Exception(Taal.T("Ongeldige afscherming"));
        // zonder watermerk (Rene zette het uit) geen tekst nodig; anders ontvanger, doel en datum
        if (merk.aan && (watermark.length() < 12 || watermark.length() > 300 || watermark.split("\n", -1).length > 4))
            throw new Exception(Taal.T("Vul ontvanger, doel en datum in"));
        int masks = 0; FotoOps[] ops = new FotoOps[entries.length()];
        for (int i = 0; i < entries.length(); i++) {
            JSONObject p = entries.getJSONObject(i);
            JSONObject bw = p.optJSONObject("ops");
            if (bw != null) { ops[i] = FotoOps.lees(bw.toString()); if (ops[i].vlakken.length > 0) throw new Exception(Taal.T("Ongeldige bewerking")); }
            if (!p.optBoolean("checked")) throw new Exception(Taal.T("Controleer elke pagina voordat je de kopie maakt"));
            int turn = p.getInt("turn"); if (turn < 0 || turn > 3) throw new Exception(Taal.T("Ongeldige pagina"));
            JSONArray rects = p.getJSONArray("rects"); if (rects.length() > 60) throw new Exception(Taal.T("Maximaal 60 vlakken per pagina"));
            for (int n = 0; n < rects.length(); n++) { JSONArray r = rects.getJSONArray(n); if (r.length() != 4) throw new Exception(Taal.T("Ongeldig afschermvlak")); IdCopyPixels.bounds(r.getDouble(0), r.getDouble(1), r.getDouble(2), r.getDouble(3), 100, 100); }
            masks += rects.length();
        }
        if (masks == 0) throw new Exception(Taal.T("Scherm eerst de gegevens af die je niet wilt delen"));
        List<PdfWriter.Page> output = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject p = entries.getJSONObject(i); Bitmap b = bewerkt(render(i, p.getInt("turn"), EDGE), ops[i], EDGE);
            try {
                int w = b.getWidth(), h = b.getHeight(); int[] pixels = new int[w * h]; b.getPixels(pixels, 0, w, 0, 0, w, h);
                JSONArray rects = p.getJSONArray("rects");
                for (int n = 0; n < rects.length(); n++) { JSONArray r = rects.getJSONArray(n); IdCopyPixels.blacken(pixels, w, h, r.getDouble(0), r.getDouble(1), r.getDouble(2), r.getDouble(3)); }
                b.setPixels(pixels, 0, w, 0, 0, w, h); java.util.Arrays.fill(pixels, 0);
                if (merk.aan) stamp(b, watermark, merk);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 94, bytes);
                output.add(PdfWriter.layout(bytes.toByteArray(), w, h, false, false, 0));
            } finally { b.recycle(); }
        }
        File temporary = File.createTempFile("idcopy-", ".tmp", staged ? MasterExport.directory(c) : PdfTools.outDir(c));
        File out = null;
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary)) { PdfWriter.write(stream, output, ""); }
            if (!clear()) throw new Exception(Taal.T("Werkbestand wissen lukt niet. Sluit dit scherm en probeer opnieuw."));
            if(staged){File ready=temporary;temporary=null;return ready;}
            // Exclusieve reservering; alleen de geheel geschreven, afgeschermde PDF wordt gepubliceerd.
            do { out = new File(PdfTools.outDir(c), "ID-kopie afgeschermd-" + java.util.UUID.randomUUID().toString().substring(0, 8) + ".pdf"); } while (!out.createNewFile());
            if (!temporary.renameTo(out)) throw new Exception(Taal.T("Kopie opslaan lukt niet"));
            return out;
        } catch (Throwable e) {
            if (out != null) out.delete();
            throw e;
        } finally { if(temporary!=null)temporary.delete(); }
    }

    /** Bewerking op een gerenderde pagina; de oude bitmap gaat weg. Daarna weer eigen, schrijfbare pixels. */
    private static Bitmap bewerkt(Bitmap b, FotoOps ops, int edge) throws Exception {
        if (ops == null || ops.leeg()) return b;
        try { return FotoBewerk.toepassen(b, ops, edge); } finally { b.recycle(); }
    }

    /** Het watermerk in de pixels (IdMerk rekent; het voorbeeld in de interface rekent hetzelfde: idCopyMerkTeken). */
    private static void stamp(Bitmap b, String text, IdMerk merk) {
        int w = b.getWidth(), h = b.getHeight();
        Canvas canvas = new Canvas(b); Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(merk.argb());
        paint.setTypeface(merk.gewicht() == 0 ? android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
                : android.graphics.Typeface.create("sans-serif", merk.gewicht() == 2 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        String[] lines = text.split("\n"); float size = merk.basis(w, h); paint.setTextSize(size);
        float longest = 1; for (String line : lines) longest = Math.max(longest, paint.measureText(line));
        size = merk.pas(size, longest, w, h); paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER);
        // dikker dan vet: een rand in dezelfde kleur om de letters (zoals strokeText in het voorbeeld)
        // met een eigen laag: overlappende randen van letters worden zo niet donkerder (zoals de laag in het voorbeeld)
        boolean laag = merk.rand() > 0;
        if (laag) { paint.setStyle(Paint.Style.FILL_AND_STROKE); paint.setStrokeWidth(size * merk.rand()); paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(merk.argb() | 0xFF000000); canvas.saveLayerAlpha(0, 0, w, h, merk.argb() >>> 24); }
        float blokB = longest * size / merk.basis(w, h), blokH = lines.length * size * 1.35f;
        for (float[] m : merk.plekken(w, h, blokB, blokH)) {
            canvas.save(); canvas.rotate(merk.hoek(), m[0], m[1]);
            for (int i = 0; i < lines.length; i++) canvas.drawText(lines[i], m[0], m[1] + (i - (lines.length - 1) / 2f) * size * 1.35f + size * .35f, paint);
            canvas.restore();
        }
        if (laag) canvas.restore();
    }
}
