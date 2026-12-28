package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Concepten van Reisverzoek ondertekenen (wens van Rene, 16-12-2026: een gevonden verzoek vasthouden en later verder
 * bewerken). Per verzoek (mail + bijlage) één bestand reisverzoek/&lt;id&gt;.concept, versleuteld met de sleutel van deze
 * telefoon (AES-GCM, Android-sleutelopslag), met het platte formulier, de gegevens van de mail en wat Rene invulde.
 * Gegevens uit Stamgegevens laat de interface er bewust uit. Niet in backups (zoals de concepten van Formulieren invullen).
 * Na de bewaartermijn (instelling in de interface) ruimt de lijst ze vanzelf op. Het zuivere deel staat in ReisConceptTest.
 */
final class ReisConcept {
    private ReisConcept() { }

    static final String DIR = "reisverzoek", FORMAT = "renes-tools-reisverzoek-concept";
    static final int VERSION = 1, MAX = 10, MAX_STAAT = 200_000, MAX_DAGEN = 365;
    static final long MAX_PDF = 12L * 1024 * 1024;
    private static final Object LOCK = new Object();
    /** Volgorde van de vragen: een oudere vraag die later klaar is, overschrijft een nieuwere niet. */
    private static long volg;
    /** Per concept het nummer van de laatste bewaarde (of weggehaalde) vraag. */
    private static final java.util.Map<String, Long> GESCHREVEN = new java.util.HashMap<>();

    static synchronized long volgende() { return ++volg; }

    /** Het id van een verzoek: Gmail-id en de bijlage ("" als de mail niet klopt). */
    static String id(JSONObject meta) {
        String id = meta == null ? "" : meta.optString("id");
        int i = meta == null ? -1 : meta.optInt("index", -1);
        return ReisVerzoek.gmailId(id) && i >= 0 && i < 100 ? id + "-" + i : "";
    }

    static boolean geldig(String id) { return id != null && id.matches("[A-Za-z0-9_-]{1,64}-\\d{1,2}"); }

    static File map(Context c) { return new File(c.getFilesDir(), DIR); }

    static File bestand(Context c, String id) { return new File(map(c), id + ".concept"); }

    /** Klein bestand naast het concept met alleen wat de lijst toont (de lijst hoeft dan het formulier niet te ontsleutelen). */
    static File info(Context c, String id) { return new File(map(c), id + ".info"); }

    private static void schrijf(File f, String tekst) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        TekstBestand.schrijf(tmp, AppData.seal(Secure.deviceKey(), tekst), false);
        if (!tmp.renameTo(f) && !(f.delete() && tmp.renameTo(f))) { tmp.delete(); throw new Exception(Taal.T("Opslaan lukt niet")); }
    }

    /** Alleen bekende velden van wat de interface bewaart (korte teksten en ja/nee). */
    static JSONObject staat(JSONObject in) throws Exception {
        JSONObject uit = new JSONObject();
        for (String k : new String[]{"wie", "datum", "plaats", "kopieNaam", "kopieTitel"}) {
            String v = in.optString(k, "");
            uit.put(k, v.length() > 200 ? v.substring(0, 200) : v);
        }
        for (String k : new String[]{"sig", "mee", "klaar"}) if (in.has(k)) uit.put(k, in.optBoolean(k));
        JSONObject link = in.optJSONObject("kopieLink");
        if (link != null) { // zoals KluisIndex.meta: alleen deze velden, korte tekst
            JSONObject l = new JSONObject();
            for (String k : new String[]{"kind", "ref", "soort", "ontvanger", "doel", "datum"}) {
                String x = link.optString(k, "");
                if (!x.isEmpty()) l.put(k, x.length() > 120 ? x.substring(0, 120) : x);
            }
            uit.put("kopieLink", l);
        }
        JSONObject w = in.optJSONObject("waarden"), v = new JSONObject();
        int n = 0;
        for (Iterator<String> it = w == null ? new ArrayList<String>().iterator() : w.keys(); it.hasNext(); ) {
            String k = it.next();
            Object x = w.opt(k);
            if (!(x instanceof String) || !k.matches("[A-Za-z0-9_-]{1,64}") || ++n > 200) continue;
            String s = (String) x;
            v.put(k, s.length() > 400 ? s.substring(0, 400) : s);
        }
        uit.put("waarden", v);
        return uit;
    }

    /** Het open formulier (ReisVerzoek.huidig(), vastgelegd op het moment van de vraag) met de staat van de interface bewaren. Geeft het id. */
    static String bewaar(Context c, String staatJson, Object[] h, long nr) throws Exception {
        if (staatJson == null || staatJson.length() > MAX_STAAT) throw new Exception(Taal.T("Het concept is te groot om op te slaan"));
        if (h == null) throw new Exception(Taal.T("Kies eerst het formulier uit je mail"));
        byte[] pdf = (byte[]) h[0];
        JSONObject meta = (JSONObject) h[1];
        String id = id(meta);
        if (!geldig(id)) throw new Exception(Taal.T("Dit verzoek kan niet als concept worden bewaard"));
        if (pdf.length > MAX_PDF) throw new Exception(Taal.T("Het formulier is te groot om als concept te bewaren"));
        JSONObject o = new JSONObject().put("format", FORMAT).put("version", VERSION).put("id", id).put("t", System.currentTimeMillis())
                .put("mail", meta).put("staat", staat(new JSONObject(staatJson))).put("pdf", android.util.Base64.encodeToString(pdf, android.util.Base64.NO_WRAP));
        synchronized (LOCK) {
            Long al = GESCHREVEN.get(id);
            if (al != null && nr <= al) return id; // er is al iets nieuwers bewaard, of het concept is net weggehaald
            File d = map(c);
            if (!d.isDirectory() && !d.mkdirs()) throw new Exception(Taal.T("Opslaan lukt niet"));
            File f = bestand(c, id);
            if (!f.isFile() && aantal(c) >= MAX) throw new Exception(Taal.fill(Taal.T("Er staan al {n} concepten. Verwijder er eerst een."), "n", String.valueOf(MAX)));
            JSONObject s = o.getJSONObject("staat");
            JSONObject i = new JSONObject().put("format", FORMAT).put("version", VERSION).put("id", id).put("t", o.getLong("t"))
                    .put("van", meta.optString("van")).put("onderwerp", meta.optString("onderwerp")).put("bijlage", meta.optString("bijlage"))
                    .put("klaar", s.optBoolean("klaar")).put("kopie", s.optString("kopieNaam"));
            schrijf(f, o.toString());
            schrijf(info(c, id), i.toString());
            GESCHREVEN.put(id, nr);
        }
        return id;
    }

    private static int aantal(Context c) {
        File[] l = map(c).listFiles();
        int n = 0;
        if (l != null) for (File f : l) if (f.getName().endsWith(".info")) n++;
        return n;
    }

    private static JSONObject lees(javax.crypto.SecretKey k, File f) throws Exception {
        JSONObject o;
        try { o = new JSONObject(AppData.open(k, TekstBestand.lees(f, false))); }
        catch (javax.crypto.AEADBadTagException | org.json.JSONException | IllegalArgumentException e) { throw new Kapot(); }
        if (!FORMAT.equals(o.optString("format")) || o.optInt("version", 0) > VERSION) throw new Kapot();
        return o;
    }

    /** Het concept van het formulier dat nu open is (dat verloopt niet terwijl Rene eraan werkt). */
    private static String openId() {
        Object[] h = ReisVerzoek.huidig();
        return h == null ? "" : id((JSONObject) h[1]);
    }

    /** Fout in het bestand zelf (ander formaat, beschadigd): dan mag het weg. */
    static final class Kapot extends Exception { Kapot() { super(Taal.T("Dit concept is niet te lezen")); } }

    /** De bewaartermijn die de interface het laatst vroeg (voor het opruimen bij opstarten). */
    static int termijn(Context c) {
        try { int d = Integer.parseInt(new String(java.nio.file.Files.readAllBytes(new File(map(c), "termijn").toPath()), "UTF-8").trim()); return d > 0 ? d : 30; }
        catch (Throwable e) { return 30; }
    }

    private static void zetTermijn(Context c, int dagen) {
        if (dagen == termijn(c)) return;
        try { File d = map(c); if (d.isDirectory() || d.mkdirs()) TekstBestand.schrijf(new File(d, "termijn"), String.valueOf(dagen), false); } catch (Throwable e) { App.misLog(c, "REISVERZOEK", "bewaartermijn van concepten", e); }
    }

    /** Verlopen (ouder dan dagen, of de klok staat ver terug)? */
    static boolean verlopen(long t, long nu, int dagen) {
        int d = Math.max(1, Math.min(MAX_DAGEN, dagen));
        return t <= 0 || nu - t >= d * 86_400_000L || t - nu > 86_400_000L;
    }

    /** De concepten, nieuwste eerst: [{id, van, onderwerp, bijlage, t, klaar, kopie}]. Wat verlopen of onleesbaar is gaat weg. */
    static JSONArray lijst(Context c, int dagen) throws Exception {
        List<JSONObject> l = new ArrayList<>();
        long nu = System.currentTimeMillis();
        int weg = 0;
        zetTermijn(c, Math.max(1, Math.min(MAX_DAGEN, dagen)));
        javax.crypto.SecretKey k = Secure.deviceKey(); // sleutelopslag even niet bereikbaar: niets weggooien
        synchronized (LOCK) {
            File[] fs = map(c).listFiles();
            for (File f : fs == null ? new File[0] : fs) {
                String n = f.getName();
                if (n.endsWith(".tmp")) { f.delete(); continue; }
                String id = n.endsWith(".concept") ? n.substring(0, n.length() - 8) : n.endsWith(".info") ? n.substring(0, n.length() - 5) : "";
                if (!geldig(id)) continue;
                if (n.endsWith(".concept")) { if (!info(c, id).isFile()) { f.delete(); weg++; } continue; } // zonder info: half bewaard
                try {
                    JSONObject o = lees(k, f);
                    if (!id.equals(o.optString("id")) || !bestand(c, id).isFile() || verlopen(o.optLong("t"), nu, dagen) && !id.equals(openId())) { wis(c, id, o.optString("kopie")); weg++; continue; }
                    l.add(new JSONObject().put("id", id).put("van", o.optString("van")).put("onderwerp", o.optString("onderwerp"))
                            .put("bijlage", o.optString("bijlage")).put("t", o.optLong("t")).put("klaar", o.optBoolean("klaar")).put("kopie", o.optString("kopie")));
                } catch (Kapot e) { wis(c, id, kopie(c, id)); weg++; } // beschadigd of een andere sleutel: weg
                catch (Exception e) { App.log(c, "REISVERZOEK", "concept overgeslagen: " + e.getClass().getSimpleName()); } // even niet te lezen: laten staan
            }
        }
        if (weg > 0) App.log(c, "REISVERZOEK", "concepten opgeruimd: " + weg);
        l.sort((a, b) -> Long.compare(b.optLong("t"), a.optLong("t")));
        JSONArray uit = new JSONArray();
        for (JSONObject o : l) uit.put(o);
        return uit;
    }

    /** Een concept openen: het formulier wordt weer het open formulier. Geeft wat het laden geeft, met de staat. */
    static JSONObject open(Context c, String id) throws Exception {
        if (!geldig(id)) throw new Exception(Taal.T("Dit concept bestaat niet meer"));
        long gen = ReisVerzoek.generatie();
        JSONObject o;
        synchronized (LOCK) {
            File f = bestand(c, id);
            if (!f.isFile()) throw new Exception(Taal.T("Dit concept bestaat niet meer"));
            o = lees(Secure.deviceKey(), f);
            if (verlopen(o.optLong("t"), System.currentTimeMillis(), termijn(c))) { wis(c, id, kopie(c, id)); throw new Exception(Taal.T("Dit concept bestaat niet meer")); }
        }
        byte[] pdf = android.util.Base64.decode(o.getString("pdf"), android.util.Base64.DEFAULT);
        if (!Facturen.isPdf(pdf)) throw new Exception(Taal.T("Dit concept is niet te lezen"));
        JSONObject meta = o.getJSONObject("mail");
        if (!id.equals(id(meta))) throw new Exception(Taal.T("Dit concept is niet te lezen"));
        JSONObject r = ReisVerzoek.openen(c, pdf, meta, gen);
        JSONObject s = o.optJSONObject("staat");
        if (s != null) ReisVerzoek.kopieTerug(c, s.optString("kopieNaam"), gen);
        return r.put("staat", s == null ? new JSONObject() : s).put("bewaard", o.optLong("t"));
    }

    /** Weghalen op verzoek van Rene. Een bewaarvraag die nog loopt, schrijft het daarna niet opnieuw. */
    static void weg(Context c, String id) {
        if (!geldig(id)) return;
        long nr = volgende();
        synchronized (LOCK) { wis(c, id); GESCHREVEN.put(id, nr); }
    }

    /** De naam van de ID-kopie onder Gemaakt die bij dit concept hoort ("" als er geen is of het niet te lezen is). */
    private static String kopie(Context c, String id) {
        try { return lees(Secure.deviceKey(), info(c, id)).optString("kopie"); } catch (Throwable e) { return ""; }
    }

    /** Verlopen of kapot: ook de leesbare ID-kopie onder Gemaakt weg (te maken opnieuw; niet maandenlang onversleuteld laten staan). */
    private static void wis(Context c, String id, String kopie) {
        wis(c, id);
        try { if (kopie != null && !kopie.isEmpty() && !kopie.contains("/")) { File f = PdfTools.output(c, kopie); if (f.isFile()) f.delete(); } } catch (Throwable ignored) { }
    }

    private static void wis(Context c, String id) {
        for (File f : new File[]{bestand(c, id), info(c, id)}) { f.delete(); new File(f.getPath() + ".tmp").delete(); }
    }
}
