package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Lock;
import nl.rene.kern.Taal;
import nl.rene.kern.Voortgang;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;

/** Brugfuncties voor de documentenkluis ({@link BrugDeel}). */
public class KluisBridge extends BrugDeel {
    KluisBridge(MainActivity act) { super(act); }

    private static final int REQ_KLUIS = 27, REQ_KLUIS_SAVE = 75, REQ_SCAN_CAM = 83;
    /** Opslaan als…: welk document en welke versie (0 = huidige) wachten op de gekozen plek. */
    private volatile String saveId = "";
    private volatile int saveVersion;

    /**
     * Openen zonder eigen vraag (voordat deze aanroep terugkomt): de kluis vraagt nooit zelf om te ontgrendelen, dat doet
     * het slotscherm van Extra ontgrendelen. Open gaat hij meteen na dat slotscherm (MainActivity.toolSlotNeem) of met
     * extra ontgrendelen uit; anders onKluis('vraag'), dan toont de interface het slotscherm. Niet onder het app-slot,
     * niet tijdens een andere vraag, en als losse app alleen in die van de kluis of PDF (handtekening bewaren).
     */
    @JavascriptInterface public void kluisUnlock() {
        if (a.isDestroyed() || a.isFinishing()) return;
        if (Lock.busy()) { a.js("onKluis", JSONObject.quote("Er staat al een vraag om te ontgrendelen open")); return; }
        if (a.isSolo() && !"kluis".equals(a.solo) && !"pdf".equals(a.solo)) { a.js("onKluis", JSONObject.quote("De kluis is op slot")); return; }
        if (!a.isSolo() && Lock.wouldLock(ctx)) return; // onder het app-slot: na ontgrendelen vraagt de interface het opnieuw
        if (a.kluisOk()) Kluis.open(ctx);
        else if (a.toolSlotNeem("kluis") >= 0 || ToolSlot.eigenUit(ctx, "kluis")) a.kluisGen = Kluis.ontgrendeld(ctx);
        else { a.js("onKluis", "'vraag'"); return; }
        a.js("onKluis", "true");
    }
    @JavascriptInterface public String kluisList() {
        if (!a.kluisOk()) return "{\"locked\":true}";
        try { Kluis.open(ctx); return new JSONObject().put("docs", Kluis.list(ctx)).put("left", Kluis.remaining()).toString(); } catch (Exception e) { return errJson(e); }
    }
    /** Zoeken in de tekst van de documenten (alleen met de kluis open). Antwoord via onKluisZoek: {q, hits:{id:stukje}, zonder}. */
    @JavascriptInterface public void kluisZoek(String q) {
        if (!a.kluisOk()) { a.js("onKluisZoek", "{\"locked\":true}"); return; }
        final String vraag = q == null ? "" : q.length() > 200 ? q.substring(0, 200) : q;
        final int nr = KluisTekst.VRAAG.incrementAndGet(); // een oudere vraag die nog loopt, stopt
        new Thread(() -> {
            String r;
            try { JSONObject o = KluisTekst.zoek(ctx, vraag, nr); if (o == null) return; r = o.toString(); } catch (Throwable e) { r = "{\"error\":true}"; }
            if (!a.kluisOk()) r = "{\"locked\":true}"; // intussen op slot: geen tekst meer naar de interface
            a.js("onKluisZoek", r);
        }, "kluis-zoek").start();
    }
    /** De tekst van documenten die nog niet gelezen zijn op de achtergrond lezen (alleen met de kluis open). Voortgang via onKluisTekst. */
    @JavascriptInterface public void kluisTekstBijwerken() {
        if (!a.kluisOk()) return;
        KluisTekst.start(ctx, json -> a.js("onKluisTekst", json));
    }
    /** Stand van het lezen van één document: "mislukt", "gelezen", "leeg" of "" (nog niet); op slot of onbekend: "". */
    @JavascriptInterface public String kluisTekstStand(String id) {
        try { if (!a.kluisOk() || id == null || Kluis.find(ctx, id) == null) return ""; return KluisTekst.stand(ctx, id); }
        catch (Throwable e) { return ""; }
    }
    /** Een document dat drie keer niet te lezen was, op verzoek nog een keer lezen. Voortgang via onKluisTekst. */
    @JavascriptInterface public void kluisTekstOpnieuw(String id) {
        try { if (!a.kluisOk() || id == null || Kluis.find(ctx, id) == null) return; }
        catch (Throwable e) { return; }
        KluisTekst.opnieuwLezen(ctx, id, json -> a.js("onKluisTekst", json));
    }
    @JavascriptInterface public void kluisAdd() {
        if (!a.kluisOk()) { a.js("onKluisChanged", JSONObject.quote("De kluis is weer op slot")); return; }
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { a.startActivityForResult(i, REQ_KLUIS); } catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Bestandskiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }
    /** De camera voor Brief scannen (alleen met de kluis open). Antwoord via onKluisScanCamera(true|false). */
    @JavascriptInterface public void kluisScanCamera() {
        a.h.post(() -> {
            if (!a.kluisOk()) { a.js("onKluisScanCamera", "false"); return; }
            if (ctx.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) { a.camAllowed = true; a.js("onKluisScanCamera", "true"); return; }
            a.requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_SCAN_CAM);
        });
    }
    /** Klaar met de camera: de pagina mag hem niet meer gebruiken. */
    @JavascriptInterface public void kluisScanCameraDone() { a.camAllowed = false; }
    /** Opnieuw beginnen, of annuleren: de pagina's die Java nog had, uit het geheugen. */
    @JavascriptInterface public void kluisScanWis() { KluisScan.wis(); }
    /** Een gescande pagina (data:image/jpeg;base64,…) erbij, in het geheugen. "" als het lukte, anders de reden. */
    @JavascriptInterface public String kluisScanPagina(String dataUrl) {
        final String kop = "data:image/jpeg;base64,";
        if (!a.kluisOk()) return Taal.tx(ctx, Taal.T("De kluis is weer op slot"));
        if (dataUrl == null || !dataUrl.startsWith(kop) || dataUrl.length() > KluisScan.MAX_BYTES * 4L / 3 + 100) return Taal.tx(ctx, Taal.T("Deze foto is niet te lezen"));
        byte[] b;
        try { b = android.util.Base64.decode(dataUrl.substring(kop.length()), android.util.Base64.DEFAULT); } catch (Throwable e) { return Taal.tx(ctx, Taal.T("Deze foto is niet te lezen")); }
        String fout = KluisScan.voegToe(b);
        return fout.isEmpty() ? "" : Taal.tx(ctx, fout);
    }
    /**
     * De pagina's als één PDF versleuteld in de kluis (map = de map waar Rene stond, of ""). Er komt geen leesbaar bestand
     * op schijf. Antwoord via onKluisScan: {id, name} of {error}.
     */
    @JavascriptInterface public void kluisScanBewaar(String naam, String map) {
        final java.util.List<KluisScan.Pagina> paginas = KluisScan.neem(); // nu al: een latere kluisScanWis raakt deze brief niet meer
        new Thread(Doorwerken.door("kluis-scan", () -> {
            String res;
            int n = paginas.size();
            try {
                if (!a.kluisOk()) throw new Exception(Taal.T("De kluis is weer op slot"));
                String titel = naam == null ? "" : naam.trim();
                if (titel.isEmpty()) titel = "Brief";
                if (titel.length() > 110) throw new Exception(Taal.T("Kies een naam van hooguit 110 tekens"));
                for (char ch : titel.toCharArray()) if (Character.isISOControl(ch)) throw new Exception(Taal.T("De naam bevat ongeldige tekens"));
                byte[] pdf = KluisScan.pdf(paginas, titel);
                paginas.clear();
                String bestand = titel.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf") ? titel : titel + ".pdf";
                JSONObject d = Kluis.addStream(ctx, new java.io.ByteArrayInputStream(pdf), bestand, "application/pdf", map == null ? "" : map, new JSONObject().put("source", "scan"));
                App.log(ctx, "KLUIS", "brief gescand: " + n + " pagina's");
                res = new JSONObject().put("id", d.getString("id")).put("name", d.optString("name")).toString();
                KluisTekst.start(ctx, json -> a.js("onKluisTekst", json)); // meteen doorzoekbaar
            } catch (Throwable e) { res = PdfTools.err(e); }
            a.js("onKluisScan", res);
        }), "kluis-scan").start();
    }
    /**
     * Gemaakte PDF's (PDF-tools, ID-kopie, formulieren) in de kluis: versleuteld bewaren, daarna het leesbare bestand onder
     * Gemaakt weghalen. Per item: name (bestand in pdf-out), title, category, versionOf (id: nieuwe versie), source, link.
     * Antwoord via onKluisStored {stored:[{name,id,title,version}], failed:[{name,error}]}.
     */
    @JavascriptInterface public void kluisStore(String json) {
        if (!PlayPolicy.allows(ctx, "kluis")) { a.js("onKluisStored", PdfTools.err(new Exception(PlayPolicy.unavailable(ctx)))); return; }
        new Thread(Doorwerken.door("kluis-bewaren", () -> {
            String res;
            try {
                if (json == null || json.length() > 40000) throw new Exception(Taal.T("Ongeldige opdracht"));
                org.json.JSONArray items = new JSONObject(json).getJSONArray("items"), stored = new org.json.JSONArray(), failed = new org.json.JSONArray();
                if (items.length() > 50) throw new Exception(Taal.T("Te veel bestanden tegelijk"));
                for (int k = 0; k < items.length(); k++) {
                    JSONObject it = items.getJSONObject(k);
                    String name = it.optString("name");
                    try {
                        if (!a.kluisOk()) throw new Exception(Taal.T("De kluis is weer op slot"));
                        File f = PdfTools.output(ctx, name);
                        String of = it.optString("versionOf", "");
                        JSONObject d;
                        if (!of.isEmpty()) d = Kluis.addVersion(ctx, of, f, DocumentMeta.note(it.optString("note", "")));
                        else {
                            String title = it.optString("title", "").trim();
                            title = title.isEmpty() ? f.getName() : DocumentMeta.text(title, 120, false, "Naam");
                            d = Kluis.addFile(ctx, f, title, PdfTools.mime(f.getName()), it.optString("category", ""), it);
                        }
                        f.delete(); // staat nu versleuteld in de kluis; het leesbare bestand onder Gemaakt hoeft niet meer
                        if (!of.isEmpty()) PdfTools.dropKluisIn(ctx, of); // en de leesbare invoer van het bewerken ook niet
                        stored.put(new JSONObject().put("name", name).put("id", d.getString("id")).put("title", d.optString("name")).put("version", !of.isEmpty()));
                    } catch (Throwable e) { failed.put(new JSONObject().put("name", name).put("error", new JSONObject(PdfTools.err(e)).optString("error"))); }
                }
                res = new JSONObject().put("stored", stored).put("failed", failed).toString();
            } catch (Throwable e) { res = PdfTools.err(e); }
            a.js("onKluisStored", res);
        }), "kluis-bewaren").start();
    }
    /** Een document (of een oudere versie) openen: een PDF of afbeelding in de eigen viewer (geen kopie buiten de kluis), anders met een andere app. */
    @JavascriptInterface public void kluisOpen(String id, int version) { kluisShow(id, version, true); }
    private void kluisShow(String id, int version, boolean eigen) {
        if (!a.kluisOk()) { a.js("onKluisChanged", JSONObject.quote(Taal.T("De kluis is weer op slot"))); return; }
        new Thread(() -> {
            try {
                JSONObject d = Kluis.find(ctx, Kluis.safeId(id));
                if (d == null) throw new Exception(Taal.T("Document niet gevonden"));
                File f = Kluis.viewVersion(ctx, id, version);
                String mime = d.optString("mime").isEmpty() ? ctx.getContentResolver().getType(Uri.fromFile(f)) : d.optString("mime");
                // Aan de inhoud, niet aan naam of mime: een foto zonder extensie hoort ook in de eigen viewer
                String soort = PdfCompare.isPdf(f) ? "pdf" : PdfDoc.soort(f);
                if (eigen && soort != null && !f.getName().matches(".*" + PdfViewActivity.EXT)) {
                    File met = new File(f.getParentFile(), f.getName() + "." + soort);
                    if (f.renameTo(met)) f = met;
                }
                if (eigen && soort != null && f.getName().matches(".*" + PdfViewActivity.EXT)) { // PDF of afbeelding: in de eigen viewer
                    final Intent v = new Intent(ctx, PdfViewActivity.class).setData(PdfProvider.uri(f)).putExtra(PdfViewActivity.EXTRA_KLUIS, id);
                    a.runOnUiThread(() -> { try { a.startActivity(v); } catch (Exception e) { a.js("onKluisChanged", JSONObject.quote(Taal.T("Openen lukt niet"))); } });
                    return;
                }
                Uri u = new Uri.Builder().scheme("content").authority(KluisProvider.AUTH).appendPath(f.getName()).build();
                Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime == null ? "application/octet-stream" : mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                final Intent ch = Intent.createChooser(v, "Openen met").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{new android.content.ComponentName(ctx, PdfViewActivity.class)});
                a.runOnUiThread(() -> { try { a.startActivity(ch); } catch (Exception e) { a.js("onKluisChanged", JSONObject.quote(Taal.T("Geen app om dit te openen"))); } });
            } catch (Throwable e) { a.js("onKluisChanged", JSONObject.quote(e.getMessage() == null ? "Openen lukt niet" : e.getMessage())); }
        }, "kluis-open").start();
    }
    /** Een PDF uit de kluis bewerken en ondertekenen; bewaren wordt een nieuwe versie (antwoord via onKluisEdit, zoals onPdf). */
    @JavascriptInterface public void kluisEdit(String id) {
        if (!a.kluisOk()) { a.js("onKluisEdit", PdfTools.err(new Exception(Taal.T("De kluis is weer op slot")))); return; }
        new Thread(Doorwerken.door("kluis-bewerken", () -> {
            String r;
            try {
                JSONObject d = Kluis.find(ctx, Kluis.safeId(id));
                if (d == null) throw new Exception(Taal.T("Document niet gevonden"));
                if (!Kluis.fileName(d).toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) throw new Exception(Taal.T("Alleen een PDF is te bewerken"));
                File tmp = new File(PdfTools.dir(ctx, "pdf-in"), "kopie.pdf");
                Kluis.decryptTo(ctx, id, 0, tmp);
                JSONObject j = new JSONObject(PdfTools.openKluisPdf(ctx, tmp, Kluis.fileName(d), id));
                if (!j.has("error")) j.put("kind", "pdf").put("to", "edit");
                r = j.toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onKluisEdit", r);
        }), "kluis-bewerken").start();
    }
    /** Delen met een andere app (mail, WhatsApp): ontsleuteld in de kijkmap, die bij op slot gaan leeg gaat. */
    @JavascriptInterface public void kluisShare(String id, int version) {
        if (!a.kluisOk()) { a.js("onKluisChanged", JSONObject.quote(Taal.T("De kluis is weer op slot"))); return; }
        new Thread(Doorwerken.door("kluis-delen", () -> {
            try {
                JSONObject d = Kluis.find(ctx, Kluis.safeId(id));
                if (d == null) throw new Exception(Taal.T("Document niet gevonden"));
                File f = Kluis.viewVersion(ctx, id, version);
                Uri u = new Uri.Builder().scheme("content").authority(KluisProvider.AUTH).appendPath(f.getName()).build();
                String mime = d.optString("mime").isEmpty() ? "application/octet-stream" : d.optString("mime");
                Intent s = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                s.setClipData(android.content.ClipData.newRawUri("", u));
                final Intent ch = Intent.createChooser(s, Taal.t(ctx, "Delen")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.runOnUiThread(() -> { try { a.startActivity(ch); } catch (Exception e) { a.js("onKluisChanged", JSONObject.quote(Taal.T("Delen lukt niet"))); } });
            } catch (Throwable e) { a.js("onKluisChanged", JSONObject.quote(e.getMessage() == null ? "Delen lukt niet" : e.getMessage())); }
        }), "kluis-delen").start();
    }
    /** Opslaan als… (een plek die Rene kiest): eerst de kiezer, daarna ontsleutelen en schrijven (resultaat, REQ_KLUIS_SAVE). */
    @JavascriptInterface public void kluisSaveAs(String id, int version) {
        if (!a.kluisOk()) { a.js("onKluisChanged", JSONObject.quote(Taal.T("De kluis is weer op slot"))); return; }
        try {
            JSONObject d = Kluis.find(ctx, Kluis.safeId(id));
            if (d == null) throw new Exception(Taal.T("Document niet gevonden"));
            saveId = id; saveVersion = Math.max(0, version);
            String mime = d.optString("mime").isEmpty() ? "application/octet-stream" : d.optString("mime");
            final Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, Kluis.fileName(d));
            a.h.post(() -> { try { a.startActivityForResult(i, REQ_KLUIS_SAVE); } catch (Exception e) { a.js("onKluisChanged", JSONObject.quote(Taal.T("Opslaan niet beschikbaar"))); } });
        } catch (Exception e) { a.js("onKluisChanged", JSONObject.quote(e.getMessage() == null ? "Opslaan lukt niet" : e.getMessage())); }
    }
    /** Een oudere versie terugzetten (wat er nu staat blijft als versie bewaard). Antwoord via onKluisVersie. */
    @JavascriptInterface public void kluisRestore(String id, int version) {
        if (!a.kluisOk()) { a.js("onKluisVersie", PdfTools.err(new Exception(Taal.T("De kluis is op slot")))); return; }
        new Thread(Doorwerken.door("kluis-versie", () -> {
            String r;
            try { Kluis.restoreVersion(ctx, Kluis.safeId(id), version); r = "{\"ok\":true}"; }
            catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onKluisVersie", r);
        }), "kluis-versie").start();
    }
    /** Documenten die aan iets gekoppeld zijn (kind "id": een identiteitsdocument uit Stamgegevens). Op slot: {locked:true}. */
    @JavascriptInterface public String kluisLinked(String kind, String ref) {
        if (!a.kluisOk()) return "{\"locked\":true}";
        try {
            if (!"id".equals(kind) || ref == null || !ref.matches("[A-Za-z0-9_-]{1,64}")) throw new Exception(Taal.T("Onbekende koppeling"));
            return new JSONObject().put("docs", Kluis.linked(ctx, kind, ref)).toString();
        } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String kluisDelete(String id) {
        if (!a.kluisOk()) return "De kluis is op slot";
        try {
            JSONObject d = Kluis.find(ctx, Kluis.safeId(id)), l = d == null ? null : d.optJSONObject("link");
            Kluis.delete(ctx, id);
            if (l != null) for (ModuleHaak h : ModuleHaak.alle())
                try { h.kluisWeg(ctx, l.optString("kind"), id); }
                catch (Throwable t) { App.log(ctx, "KLUIS", "na verwijderen: " + h.id + " " + t.getClass().getSimpleName()); }
            return "";
        } catch (Exception e) { return "Verwijderen lukt niet"; }
    }
    @JavascriptInterface public String kluisRename(String id, String name) {
        if (!a.kluisOk() || name == null || name.trim().isEmpty()) return "Kan niet";
        try { Kluis.rename(ctx, id, name.trim()); return ""; } catch (Exception e) { return "Hernoemen lukt niet"; }
    }
    @JavascriptInterface public String kluisOrganize(String id,String json) {
        if (!a.kluisOk()) return "De kluis is op slot";
        try { Kluis.organize(ctx,id,json);return ""; }
        catch (Exception e) { return e.getMessage()==null?"Ordenen lukt niet":e.getMessage(); }
    }
    /** Map hernoemen of verplaatsen, met alles erin, in één keer. Antwoord {n} of {error} (Nederlands; de interface vertaalt). */
    @JavascriptInterface public String kluisMapHernoem(String oud, String nieuw) {
        try {
            if (!a.kluisOk()) throw new Exception(Taal.T("De kluis is op slot"));
            if (oud == null || nieuw == null || oud.length() > 200 || nieuw.length() > 200) throw new Exception(Taal.T("Kies een naam van 1 tot 60 tekens"));
            return new JSONObject().put("n", Kluis.mapHernoem(ctx, oud, nieuw)).toString();
        } catch (Exception e) {
            try { return new JSONObject().put("error", e.getMessage() == null ? "Document ordenen lukt niet" : e.getMessage()).toString(); } catch (Exception f) { return "{\"error\":\"Document ordenen lukt niet\"}"; }
        }
    }
    @JavascriptInterface public void kluisClose() {
        Kluis.close(ctx);
        try { ctx.revokeUriPermission(Uri.parse("content://" + KluisProvider.AUTH + "/"), Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req == REQ_KLUIS) {
            if (res != Activity.RESULT_OK || data == null || data.getData() == null) return true;
            final Uri u = data.getData();
            new Thread(Doorwerken.door("kluis-add", () -> {
                String r;
                try (Voortgang v = Voortgang.van(a, "kluis", 1)) { if (!a.kluisOk()) throw new Exception("De kluis is weer op slot"); Kluis.add(ctx, u, v); r = "ok"; }
                catch (Throwable e) { r = e instanceof OutOfMemoryError ? "Bestand is te groot" : e.getMessage() == null ? "Toevoegen lukt niet" : e.getMessage(); }
                a.js("onKluisChanged", JSONObject.quote(r));
            }), "kluis-add").start();
            return true;
        }
        if (req == REQ_KLUIS_SAVE) {
            final String id = saveId; final int version = saveVersion; saveId = "";
            if (res != Activity.RESULT_OK || data == null || data.getData() == null || id.isEmpty()) return true;
            final Uri to = data.getData();
            new Thread(Doorwerken.door("kluis-opslaan", () -> {
                String r = "✓ Opgeslagen";
                java.io.File tmp = new java.io.File(ctx.getCacheDir(), "kluistmp-" + Kluis.newId() + ".tmp"); // niet in de kijkmap (die kan intussen leeg)
                try {
                    if (!a.kluisOk()) throw new Exception("De kluis is weer op slot");
                    Kluis.decryptTo(ctx, id, version, tmp);
                    try (java.io.InputStream in = new java.io.FileInputStream(tmp); java.io.OutputStream o = ctx.getContentResolver().openOutputStream(to, "w")) {
                        if (o == null) throw new Exception("Opslaan lukt niet");
                        byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
                    }
                } catch (Throwable e) { r = e.getMessage() == null ? "Opslaan lukt niet" : e.getMessage(); }
                finally { tmp.delete(); }
                a.js("onKluisChanged", JSONObject.quote(r));
            }), "kluis-opslaan").start();
            return true;
        }
        return false;
    }

    @Override int kiezer(String naam) { return "kluis".equals(naam) ? REQ_KLUIS : -1; }

    @Override void toestemming(int req, boolean ja) {
        if (req == REQ_SCAN_CAM) camera("onKluisScanCamera", ja && a.kluisOk());
    }
}
