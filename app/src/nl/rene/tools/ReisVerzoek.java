package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Een ontvangen reistoestemming ondertekenen: zoekt via de Google-koppeling (Gmail, alleen lezen) naar een mail met het
 * formulier als PDF, houdt het gekozen formulier alleen in het geheugen, zet er een tekenlaag op (je gegevens als
 * toestemminggever, datum, plaats en je eigen bewaarde handtekening) en zet een conceptantwoord met bijlagen klaar in
 * Gmail (recht gmail.compose). Versturen doet Rene zelf in Gmail; Tools verstuurt niets.
 * Het zuivere deel (zoekvraag, onderwerp, koppen, controles) staat zonder Android en is getest in ReisVerzoekTest.
 */
final class ReisVerzoek {
    private ReisVerzoek() { }

    static final String API = FacturenGmail.API;
    static final int MAX_MAILS = 20, MAX_DAGEN = 365, STANDAARD_DAGEN = 7;
    static final long MAX_BIJLAGEN = 17L * 1024 * 1024; // Gmail staat 25 MB per mail toe, na base64 (×4/3)
    static final String STANDAARD_WOORDEN = "toestemming, reistoestemming, reizen met minderjarige, minderjarige";

    /** Het formulier dat nu open is (alleen in het geheugen; weg bij sluiten of als de app stopt). */
    private static byte[] pdf;
    private static JSONObject mail;
    /** Wat bij dit verzoek gemaakt is en als bijlage mag: de ondertekende PDF en de ID-kopie (alleen die, gemaakt terwijl het open was). */
    private static final java.util.Set<String> GEMAAKT = new java.util.HashSet<>();
    /** Hoger bij elk sluiten: een download die daarna klaar is, bewaart niets meer. */
    private static long generatie;
    private static final Object LOCK = new Object();

    // ---------- zuiver ----------

    /** Lijst uit een invoerveld (komma's, puntkomma's of regels), zonder lege of te lange stukken, hooguit 20. */
    static List<String> delen(String s) {
        List<String> uit = new ArrayList<>();
        if (s == null) return uit;
        for (String d : s.split("[,;\\n]+")) {
            String x = d.trim().replaceAll("[\"()\\\\{}]", "");
            if (!x.isEmpty() && x.length() <= 80 && uit.size() < 20) uit.add(x);
        }
        return uit;
    }

    static int dagen(int d) { return d < 1 ? STANDAARD_DAGEN : Math.min(d, MAX_DAGEN); }

    /** De Gmail-zoekopdracht: een PDF-bijlage, de laatste dagen, met een van de woorden (onderwerp, tekst of bestandsnaam), eventueel van vaste afzenders. */
    static String zoekvraag(int dagen, String woorden, String afzenders) {
        StringBuilder q = new StringBuilder("has:attachment filename:pdf newer_than:").append(dagen(dagen)).append("d");
        List<String> w = delen(woorden == null || woorden.trim().isEmpty() ? STANDAARD_WOORDEN : woorden);
        if (!w.isEmpty()) {
            q.append(" (");
            for (int i = 0; i < w.size(); i++) {
                String t = w.get(i);
                if (i > 0) q.append(" OR ");
                q.append(t.contains(" ") ? "\"" + t + "\"" : t);
                if (!t.contains(" ")) q.append(" OR filename:").append(t);
            }
            q.append(")");
        }
        List<String> a = delen(afzenders);
        if (!a.isEmpty()) {
            q.append(" from:(");
            for (int i = 0; i < a.size(); i++) q.append(i > 0 ? " OR " : "").append(a.get(i).contains(" ") ? "\"" + a.get(i) + "\"" : a.get(i));
            q.append(")");
        }
        return q.toString();
    }

    /** Onderwerp van het antwoord: "Re: …", niet dubbel. */
    static String antwoordOnderwerp(String onderwerp) {
        String s = onderwerp == null ? "" : onderwerp.replaceAll("[\\r\\n]+", " ").trim();
        if (s.isEmpty()) return "Re: Toestemming reizen met minderjarige";
        return s.matches("(?i)^(re|antw|aw)\\s*:.*") ? s : "Re: " + s;
    }

    /** Het adres uit "Naam <adres@x.nl>" of een kaal adres; "" als het geen adres is. */
    static String adres(String kop) {
        if (kop == null) return "";
        if (kop.indexOf(',') >= 0) { // een lijst: het eerste geldige adres
            for (String d : kop.split(",")) { String a = adres(d); if (!a.isEmpty()) return a; }
            return "";
        }
        String s = kop;
        int lt = s.lastIndexOf('<'), gt = s.lastIndexOf('>');
        if (lt >= 0 && gt > lt) s = s.substring(lt + 1, gt);
        s = s.trim();
        return s.matches("[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9.-]{1,200}\\.[A-Za-z]{2,24}") ? s : "";
    }

    /** References voor het antwoord: de bestaande plus het Message-ID van de mail, alleen <…>-id's, hooguit 20. */
    static String referenties(String bestaand, String messageId) {
        List<String> ids = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<[^<>\\s]{1,250}>").matcher((bestaand == null ? "" : bestaand) + " " + (messageId == null ? "" : messageId));
        while (m.find()) if (!ids.contains(m.group())) ids.add(m.group());
        while (ids.size() > 20) ids.remove(1); // de eerste (begin van de draad) en de laatste blijven
        return String.join(" ", ids);
    }

    /** Eén Message-ID (<…>) of "". */
    static String messageId(String kop) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<[^<>\\s]{1,250}>").matcher(kop == null ? "" : kop);
        return m.find() ? m.group() : "";
    }

    static boolean gmailId(String s) { return s != null && s.matches("[A-Za-z0-9_-]{1,64}"); }

    /** De mail als RFC 5322 met de antwoordkoppen erbij (In-Reply-To en References, zodat Gmail hem in de draad zet). */
    static byte[] mime(FacturenEmail.Bericht b, String inReplyTo, String references, long nu) {
        byte[] m = FacturenEmail.mime(b, FacturenEmail.messageId("", b.van), nu, false);
        String extra = (inReplyTo.isEmpty() ? "" : "In-Reply-To: " + FacturenEmail.geenRegels(inReplyTo) + "\r\n")
                + (references.isEmpty() ? "" : "References: " + String.join("\r\n ", FacturenEmail.geenRegels(references).trim().split("\\s+")) + "\r\n"); // gevouwen: één id per regel
        if (extra.isEmpty()) return m;
        byte[] e = extra.getBytes(StandardCharsets.US_ASCII), uit = new byte[e.length + m.length];
        System.arraycopy(e, 0, uit, 0, e.length);
        System.arraycopy(m, 0, uit, e.length, m.length);
        return uit;
    }

    /** Het verzoek voor drafts.create (multipart/related: JSON met de draad, dan de mail). */
    static byte[] conceptBody(String grens, String threadId, byte[] mime) throws Exception {
        JSONObject meta = new JSONObject().put("message", gmailId(threadId) ? new JSONObject().put("threadId", threadId) : new JSONObject());
        byte[] kop = ("--" + grens + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + grens
                + "\r\nContent-Type: message/rfc822\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] staart = ("\r\n--" + grens + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] uit = new byte[kop.length + mime.length + staart.length];
        System.arraycopy(kop, 0, uit, 0, kop.length);
        System.arraycopy(mime, 0, uit, kop.length, mime.length);
        System.arraycopy(staart, 0, uit, kop.length + mime.length, staart.length);
        return uit;
    }

    // ---------- met Android ----------

    static void klaar(Context c) throws Exception {
        if (!FacturenDrive.gekoppeld(c)) throw new Exception(Taal.T("Koppel eerst Google (Facturen → Instellingen → Koppelingen) en geef toegang tot Gmail"));
        if (!FacturenDrive.heeftRecht(c, "gmail")) throw new Exception(Taal.T("Geef Tools toegang tot Gmail (Facturen → Instellingen → Koppelingen → Google)"));
    }

    /** Mails met een PDF-bijlage die op een reistoestemming lijken, nieuwste eerst: [{id, draad, van, onderwerp, datum, bijlagen:[{i, naam, grootte}]}]. */
    static JSONArray zoek(Context c, int dagen, String woorden, String afzenders) throws Exception {
        klaar(c);
        String q = zoekvraag(dagen, woorden, afzenders);
        JSONObject r = FacturenDrive.api(c, "GET", API + "/messages?maxResults=" + MAX_MAILS + "&q=" + FacturenDrive.enc(q), null);
        JSONArray l = r.optJSONArray("messages"), uit = new JSONArray();
        for (int i = 0; l != null && i < l.length(); i++) {
            String id = l.getJSONObject(i).optString("id");
            if (!gmailId(id)) continue;
            JSONObject m;
            try { m = FacturenDrive.api(c, "GET", API + "/messages/" + id + "?format=full", null); } catch (Exception e) { continue; }
            JSONObject payload = m.optJSONObject("payload");
            JSONArray b = new JSONArray();
            List<JSONObject> bij = FacturenGmail.bijlagen(payload, null);
            for (int k = 0; k < bij.size(); k++)
                b.put(new JSONObject().put("i", k).put("naam", bij.get(k).optString("naam")).put("grootte", bij.get(k).optLong("grootte")));
            if (b.length() == 0) continue;
            uit.put(new JSONObject().put("id", id).put("van", FacturenGmail.kop(payload, "From")).put("onderwerp", FacturenGmail.kop(payload, "Subject"))
                    .put("datum", m.optLong("internalDate")).put("bijlagen", b));
        }
        App.log(c, "REISVERZOEK", "zoeken: " + uit.length() + " mails");
        return uit;
    }

    /** Eén bijlage ophalen en in het geheugen houden. Geeft {pagina's, naam, van, onderwerp, antwoordAan}. */
    static JSONObject laad(Context c, String id, int index) throws Exception {
        klaar(c);
        long gen;
        synchronized (LOCK) { gen = generatie; }
        if (!gmailId(id)) throw new Exception(Taal.T("Deze mail is niet te lezen"));
        // Staat er al een concept van deze bijlage, dan dat openen: anders zou het lege formulier het concept overschrijven.
        String cid = id + "-" + index;
        if (index >= 0 && ReisConcept.geldig(cid) && ReisConcept.bestand(c, cid).isFile()) {
            try { return ReisConcept.open(c, cid); }
            catch (ReisConcept.Kapot e) { ReisConcept.weg(c, cid); } // beschadigd: weg, en het verzoek opnieuw uit de mail
            catch (Exception e) { if (ReisConcept.bestand(c, cid).isFile()) throw e; } // verlopen (net weggehaald): opnieuw uit de mail
        }
        JSONObject m = FacturenDrive.api(c, "GET", API + "/messages/" + id + "?format=full", null);
        JSONObject payload = m.optJSONObject("payload");
        List<JSONObject> bij = FacturenGmail.bijlagen(payload, null);
        if (index < 0 || index >= bij.size()) throw new Exception(Taal.T("Deze bijlage is er niet meer"));
        JSONObject b = bij.get(index);
        if (b.optLong("grootte") > Facturen.MAX_PDF) throw new Exception(Taal.T("De bijlage is te groot"));
        byte[] data;
        if (!b.optString("data").isEmpty()) data = FacturenGmail.base64url(b.optString("data"));
        else if (b.optString("id").matches("[A-Za-z0-9_-]{1,1024}"))
            data = FacturenGmail.base64url(FacturenDrive.apiGroot(c, API + "/messages/" + id + "/attachments/" + b.optString("id")).optString("data"));
        else throw new Exception(Taal.T("Deze bijlage is niet te lezen"));
        if (!Facturen.isPdf(data)) throw new Exception(Taal.T("De bijlage is geen PDF"));
        // Ingevuld in een PDF-lezer = formuliervelden of annotaties: vanzelf plat maken (wat erop staat blijft zichtbaar).
        PdfPlat.Uitkomst plat = PdfPlat.plat(data);
        if (plat.veranderd()) App.log(c, "REISVERZOEK", "plat gemaakt: " + plat.getekend + " getekend, " + plat.weg + " weggelaten");
        String van = FacturenGmail.kop(payload, "From"), antw = FacturenGmail.kop(payload, "Reply-To");
        JSONObject meta = new JSONObject().put("id", id).put("index", index).put("draad", m.optString("threadId")).put("van", van)
                .put("aan", adres(antw.isEmpty() ? van : antw)).put("antwoordAnders", !adres(antw).isEmpty() && !adres(antw).equalsIgnoreCase(adres(van)))
                .put("onderwerp", FacturenGmail.kop(payload, "Subject"))
                .put("messageId", messageId(FacturenGmail.kop(payload, "Message-ID").isEmpty() ? FacturenGmail.kop(payload, "Message-Id") : FacturenGmail.kop(payload, "Message-ID")))
                .put("references", FacturenGmail.kop(payload, "References")).put("bijlage", b.optString("naam"))
                .put("datum", m.optLong("internalDate"));
        PdfSplit split = new PdfSplit(plat.pdf);
        meta.put("teksten", teksten(split, plat.teksten));
        return openen(c, plat.pdf, meta, gen);
    }

    /** De tekst uit velden en annotaties in de maat van de interface: punten vanaf linksboven van de pagina (alleen rechtop staande pagina's). */
    static JSONArray teksten(PdfSplit split, List<PdfPlat.Tekst> l) throws Exception {
        JSONArray uit = new JSONArray();
        for (PdfPlat.Tekst t : l) {
            if (t.pagina < 0 || t.pagina >= split.pageCount()) continue;
            PdfOverlay.Box b = PdfOverlay.box(split, t.pagina);
            if (b.rotation != 0) continue;
            double x = (t.rect[0] - b.x) * b.unit, y = (b.y + b.h - t.rect[3]) * b.unit, w = (t.rect[2] - t.rect[0]) * b.unit, h = (t.rect[3] - t.rect[1]) * b.unit;
            uit.put(new JSONObject().put("p", t.pagina).put("x", rond(x)).put("y", rond(y)).put("w", rond(w)).put("h", rond(h)).put("t", t.tekst));
        }
        return uit;
    }

    private static double rond(double v) { return Math.round(v * 100) / 100.0; }

    /** Een (platte) PDF als het open formulier nemen: na laden uit de mail en bij een bewaard concept. */
    static JSONObject openen(Context c, byte[] data, JSONObject meta, long gen) throws Exception {
        PdfSplit split = new PdfSplit(data);
        int paginas = split.pageCount();
        if (paginas < 1 || paginas > 30) throw new Exception(Taal.T("Deze PDF kan niet worden ondertekend"));
        JSONArray maten = new JSONArray();
        for (int p = 0; p < paginas; p++) {
            PdfOverlay.Box box = PdfOverlay.editableBox(split, p);
            maten.put(new JSONObject().put("width", box.width()).put("height", box.height()));
        }
        synchronized (LOCK) {
            if (gen != generatie) throw new Exception(Taal.T("Kies eerst het formulier uit je mail")); // intussen gesloten
            pdf = data; mail = meta; GEMAAKT.clear();
        }
        App.log(c, "REISVERZOEK", "formulier geladen: " + paginas + " pagina's");
        return new JSONObject().put("paginas", maten).put("naam", meta.optString("bijlage")).put("van", meta.optString("van")).put("aan", meta.optString("aan"))
                .put("onderwerp", meta.optString("onderwerp")).put("id", meta.optString("id")).put("antwoordAnders", meta.optBoolean("antwoordAnders"))
                .put("teksten", meta.optJSONArray("teksten") == null ? new JSONArray() : meta.getJSONArray("teksten")).put("concept", ReisConcept.id(meta));
    }

    /** Het open formulier en de mail (voor het concept). */
    static Object[] huidig() { synchronized (LOCK) { return pdf == null ? null : new Object[]{pdf, mail}; } }

    private static File tijdelijk(Context c) throws Exception {
        byte[] d;
        synchronized (LOCK) { d = pdf; }
        if (d == null) throw new Exception(Taal.T("Kies eerst het formulier uit je mail"));
        File f = File.createTempFile("reisverzoek-", ".pdf", c.getCacheDir());
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(d); } catch (Throwable e) { f.delete(); throw e; }
        return f;
    }

    static JSONObject voorbeeld(Context c, int pagina) throws Exception {
        File f = tijdelijk(c);
        try { return PdfEditor.preview(f, pagina); } finally { f.delete(); }
    }

    /** De ondertekende PDF maken (in Gemaakt, of klaargezet voor MasterExport als er stamgegevens in staan). */
    static File maak(Context c, String lagen, String naam, boolean klaarzetten) throws Exception {
        if (lagen == null || lagen.length() > 12_000_000) throw new Exception(Taal.T("Te veel toevoegingen om tegelijk op te slaan"));
        byte[] d;
        synchronized (LOCK) { d = pdf; }
        if (d == null) throw new Exception(Taal.T("Kies eerst het formulier uit je mail"));
        PdfSplit split = new PdfSplit(d);
        java.util.Map<Integer, PdfOverlay.Image> images = PdfEditor.layers(split, new JSONArray(lagen));
        File out = klaarzetten ? null : PdfTools.outFile(c, PdfTools.base(naam));
        File part = File.createTempFile("reisverzoek-", ".part", klaarzetten ? MasterExport.directory(c) : out.getParentFile());
        try {
            try (java.io.OutputStream s = new java.io.BufferedOutputStream(new FileOutputStream(part))) { PdfOverlay.write(split, images, s); }
            if (klaarzetten) { File ready = part; part = null; return ready; }
            if (!part.renameTo(out)) throw new Exception(Taal.T("De ondertekende PDF kan niet worden opgeslagen"));
            return out;
        } finally { if (part != null) part.delete(); }
    }

    /** Map van de laatste kopie voor Volledig scherm (pdf-view/reis-…); weg bij een volgende, bij sluiten en bij opstarten. */
    private static File kijk;
    static final String KIJK = "reis-";

    /** Het formulier zoals het wordt (met de lagen) als tijdelijke kopie voor de viewer van Tools. Alleen de laatste blijft. */
    static File bekijk(Context c, String lagen, String naam) throws Exception {
        if (lagen == null || lagen.length() > 12_000_000) throw new Exception(Taal.T("Te veel toevoegingen om tegelijk op te slaan"));
        byte[] d; long gen;
        synchronized (LOCK) { d = pdf; gen = generatie; }
        if (d == null) throw new Exception(Taal.T("Kies eerst het formulier uit je mail"));
        PdfSplit split = new PdfSplit(d);
        java.util.Map<Integer, PdfOverlay.Image> images = PdfEditor.layers(split, new JSONArray(lagen));
        File map = new File(PdfTools.dir(c, PdfViewActivity.DIR), KIJK + Long.toHexString(System.nanoTime()));
        if (!map.mkdirs()) throw new Exception(Taal.T("Geen ruimte om het bestand te openen"));
        String basis = PdfTools.base(naam);
        File f = new File(map, (basis.isEmpty() ? "formulier" : basis) + ".pdf");
        try (java.io.OutputStream s = new java.io.BufferedOutputStream(new FileOutputStream(f))) { PdfOverlay.write(split, images, s); }
        catch (Throwable e) { PdfTools.clear(map); map.delete(); throw e; }
        File oud;
        synchronized (LOCK) {
            if (pdf == null || gen != generatie) { PdfTools.clear(map); map.delete(); throw new Exception(Taal.T("Kies eerst het formulier uit je mail")); } // intussen gesloten of een ander formulier
            oud = kijk; kijk = map;
        }
        weg(oud);
        return f;
    }

    private static void weg(File map) { if (map != null) { PdfTools.clear(map); map.delete(); } }

    /** Conceptantwoord in Gmail met de bijlagen uit Gemaakt, aan de afzender van het verzoek. j = {tekst, bijlagen:[naam]}. Geeft het id van het concept. */
    static String concept(Context c, JSONObject j) throws Exception {
        klaar(c);
        if (!FacturenDrive.heeftRecht(c, "gmailconcept")) throw new Exception(Taal.T("Geef Tools het recht om concepten in Gmail te maken (Facturen → Instellingen → Koppelingen → Google)"));
        JSONObject m;
        synchronized (LOCK) { m = mail; }
        if (m == null) throw new Exception(Taal.T("Kies eerst het formulier uit je mail"));
        FacturenEmail.Bericht b = new FacturenEmail.Bericht();
        String eigen = Facturen.prefs(c).getString("gdGebruiker", "");
        b.van = adres(eigen);
        if (b.van.isEmpty()) throw new Exception(Taal.T("Koppel Google opnieuw (Facturen → Instellingen → Koppelingen)"));
        String aan = adres(m.optString("aan")); // altijd het adres uit de mail zelf, nooit een ander
        if (aan.isEmpty()) throw new Exception(Taal.T("Er is geen geldig adres om naar te antwoorden"));
        b.aan.add(aan);
        b.onderwerp = antwoordOnderwerp(m.optString("onderwerp"));
        b.tekst = j.optString("tekst", "");
        if (b.tekst.length() > 20_000) throw new Exception(Taal.T("De tekst is te lang"));
        JSONArray namen = j.optJSONArray("bijlagen");
        long samen = 0;
        for (int i = 0; namen != null && i < namen.length() && i < 5; i++) {
            String naam = namen.getString(i);
            boolean mag;
            synchronized (LOCK) { mag = GEMAAKT.contains(naam); }
            if (!mag) throw new Exception(Taal.T("Deze bijlage hoort niet bij dit verzoek"));
            File f = PdfTools.output(c, naam);
            samen += f.length();
            if (samen > MAX_BIJLAGEN) throw new Exception(Taal.T("De bijlagen zijn samen te groot voor een mail"));
            b.bijlagen.add(new FacturenEmail.Bijlage(f.getName(), PdfTools.mime(f.getName()), PdfTools.readAll(f, MAX_BIJLAGEN)));
        }
        String in = m.optString("messageId");
        byte[] mime = mime(b, in, referenties(m.optString("references"), in), System.currentTimeMillis());
        String grens = "=_tools_concept_" + Long.toHexString(System.nanoTime());
        JSONObject r = FacturenDrive.gmailConcept(c, conceptBody(grens, m.optString("draad"), mime), "multipart/related; boundary=\"" + grens + "\"");
        App.log(c, "REISVERZOEK", "concept klaargezet: " + b.bijlagen.size() + " bijlagen");
        return r.optString("id", "");
    }

    static void sluit() { File oud; synchronized (LOCK) { pdf = null; mail = null; GEMAAKT.clear(); generatie++; oud = kijk; kijk = null; } weg(oud); }

    /** De ondertekende PDF mag als bijlage mee. */
    static void gemaakt(String naam, long gen) { synchronized (LOCK) { if (mail != null && gen == generatie && naam.indexOf('/') < 0 && naam.indexOf('\\') < 0) GEMAAKT.add(naam); } }

    static long generatie() { synchronized (LOCK) { return generatie; } }

    /** Een ID-kopie uit een bewaard concept mag weer mee, als hij nog onder Gemaakt staat. */
    static void kopieTerug(Context c, String naam, long gen) {
        try { if (naam != null && !naam.isEmpty() && PdfTools.output(c, naam).isFile()) gemaakt(naam, gen); } catch (Exception ignored) { }
    }

    /** Bij het starten: tijdelijke bestanden van een vorige keer (de app stopte tijdens het werk). */
    static void ruimOp(Context c) {
        File[] l = c.getCacheDir().listFiles();
        if (l != null) for (File f : l) if (f.getName().startsWith("reisverzoek-")) f.delete();
        try { File[] v = PdfTools.dir(c, PdfViewActivity.DIR).listFiles(); if (v != null) for (File d : v) if (d.getName().startsWith(KIJK)) weg(d); } catch (Throwable ignored) { }
        App.plannen(() -> { try { ReisConcept.lijst(c, ReisConcept.termijn(c)); } catch (Throwable ignored) { } }); // verlopen concepten, ook als Rene het scherm niet opent (niet op de hoofddraad)
    }

    static boolean open() { synchronized (LOCK) { return pdf != null; } }
}
