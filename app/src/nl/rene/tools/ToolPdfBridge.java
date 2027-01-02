package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Taal;
import nl.rene.kern.Voortgang;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;

/** Brugfuncties voor PDF: maken, bewerken, formulieren, handtekening en de eigen viewer ({@link BrugDeel}). */
public class ToolPdfBridge extends BrugDeel {
    ToolPdfBridge(MainActivity act) { super(act); }

    static final int REQ_PDF_IMG = 28, REQ_PDF_FILE = 29, REQ_PDF_SAVE = 30, REQ_PDF_DOC = 31, REQ_PDF_VIEW = 32, REQ_SIG_IMG = 33;
    /** Opslaan als: welk gemaakt bestand op de gekozen plek wacht (ook in de voorkeuren, voor als Android de app intussen stopt). */
    private volatile String saveName;

    private void pick(String type, String[] mimes, boolean multi, int req) {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
            if (mimes != null) i.putExtra(Intent.EXTRA_MIME_TYPES, mimes);
            if (multi) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try { a.startActivityForResult(i, req); } catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Bestandskiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Uitkomst van een bestandskeuze voor het PDF-scherm (op een achtergrondthread). */
    static String pdfResult(Context c, int req, java.util.List<Uri> us, String saveName, Voortgang v) {
        try {
            if (req != REQ_PDF_IMG) v.stap("verwerken", 0, 0);
            if (req == REQ_PDF_IMG) {
                int n = 0; StringBuilder warn = new StringBuilder();
                for (int k = 0; k < us.size(); k++) { Uri u = us.get(k); v.bestand(k); v.stap("verwerken", 0, 0); try { PdfTools.addImage(c, u); n++; } catch (Exception e) { if (warn.length() < 200) warn.append(e.getMessage()).append(". "); } }
                return new JSONObject().put("kind", "images").put("count", n).put("warn", warn.toString().trim()).toString();
            }
            if (req == REQ_PDF_FILE) return new JSONObject(PdfTools.openPdf(c, us.get(0))).put("kind", "pdf").toString();
            if (req == REQ_PDF_DOC) return new JSONObject(PdfShare.take(c, us, null, null, null, null)).toString();
            // Opslaan als
            File f = PdfTools.output(c, saveName);
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream o = c.getContentResolver().openOutputStream(us.get(0), "w")) {
                if (o == null) throw new Exception("Opslaan lukt niet");
                byte[] b = new byte[1 << 16]; int r; while ((r = in.read(b)) > 0) o.write(b, 0, r);
            }
            return new JSONObject().put("kind", "saved").put("name", saveName).toString();
        } catch (Throwable e) { return PdfTools.err(e); }
    }

    @JavascriptInterface public void pdfPickImages() { pick("image/*", null, true, REQ_PDF_IMG); }
    @JavascriptInterface public void pdfPickPdf() { pick("application/pdf", null, false, REQ_PDF_FILE); }
    @JavascriptInterface public void pdfPickDoc() { pick("*/*", new String[]{"message/rfc822", "text/plain", "text/html", "application/octet-stream"}, false, REQ_PDF_DOC); }
    @JavascriptInterface public String pdfImages() { return PdfTools.imagesJson(ctx); }
    @JavascriptInterface public void pdfImageMove(int i, int to) { PdfTools.moveImage(i, to); }
    @JavascriptInterface public void pdfImageRemove(int i) { PdfTools.removeImage(i); }
    @JavascriptInterface public void pdfImagesClear() { PdfTools.clearImages(ctx); }
    @JavascriptInterface public void pdfMakeFromImages(boolean a4, String name) {
        new Thread(Doorwerken.door("pdf-images", () -> {
            String r;
            try { File f = PdfTools.imagesToPdf(ctx, a4, name); r = new JSONObject().put("kind", "done").put("made", new org.json.JSONArray().put(f.getName())).toString(); }
            catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onPdf", r);
        }), "pdf-images").start();
    }
    @JavascriptInterface public String pdfInfo() {
        try { return PdfTools.inFile(ctx).isFile() ? new JSONObject().put("name", PdfTools.inName).put("pages", PdfTools.inPages).put("lossless", PdfTools.inLossless).put("revision", PdfTools.inRevision).put("kluis", PdfTools.inKluis).toString() : "{}"; }
        catch (Exception e) { return "{}"; }
    }
    @JavascriptInterface public String pdfThumb(int i) { return PdfTools.pageThumb(ctx, i, 160); }
    @JavascriptInterface public void pdfEditPreview(String revision, int page) {
        new Thread(() -> {
            String result;
            try { result = PdfEditor.preview(ctx, revision, page).toString(); }
            catch (Throwable e) {
                try { result = new JSONObject(PdfTools.err(e)).put("revision", revision).put("page", page).toString(); }
                catch (Exception ignored) { result = "{}"; }
            }
            a.js("onPdfEditPreview", result);
        }, "pdf-edit-preview").start();
    }
    @JavascriptInterface public void pdfEditSave(String revision, String layers, String name) {
        new Thread(Doorwerken.door("pdf-edit-save", () -> {
            String result;
            try { File f = PdfEditor.save(ctx, revision, layers, name); result = new JSONObject().put("kind", "edited").put("revision", revision).put("made", new org.json.JSONArray().put(f.getName())).toString(); }
            catch (Throwable e) { result = PdfTools.err(e); }
            a.js("onPdf", result);
        }), "pdf-edit-save").start();
    }
    @JavascriptInterface public void pdfFormPreview(String id, int page, String request) {
        new Thread(() -> {
            JSONObject result;
            try { if (a.masterFormBound) masterOpen(); result = PdfFormulier.preview(ctx, id, page); }
            catch (Throwable e) { result = new JSONObject(); try { result.put("error", Taal.t(ctx, "Het voorbeeld kan niet worden geladen. Ga een stap terug en probeer opnieuw.")); } catch (Exception ignored) { } }
            try { result.put("id", id).put("page", page).put("request", request); } catch (Exception ignored) { }
            a.js("onPdfFormPreview", result.toString());
        }, "pdf-form-preview").start();
    }
    /** Concept van een formulier opslaan (ook met lege verplichte velden). Geeft {t} of {error}. */
    @JavascriptInterface public String pdfFormConceptSave(String id, String json) {
        try { return new JSONObject().put("t", FormConcept.save(ctx, id, json)).toString(); }
        catch (Throwable e) {
            App.log(ctx, "PDF", "concept opslaan mislukt");
            try { return new JSONObject().put("error", Taal.t(ctx, "Opslaan is niet gelukt. Probeer het nog eens.")).toString(); } catch (Exception x) { return "{}"; }
        }
    }
    /** Het opgeslagen concept ({…} of {} als er geen is, of {error}). */
    @JavascriptInterface public String pdfFormConceptLoad(String id) {
        try { JSONObject o = FormConcept.load(ctx, id); return o == null ? "{}" : o.toString(); }
        catch (Throwable e) {
            try { return new JSONObject().put("error", Taal.t(ctx, "Het opgeslagen concept kan niet worden gelezen.")).toString(); } catch (Exception x) { return "{}"; }
        }
    }
    @JavascriptInterface public void pdfFormConceptDelete(String id) { FormConcept.delete(ctx, id); }
    @JavascriptInterface public void pdfFormMake(String id, String layers, String name, String request) {
        final boolean masterBound=a.masterFormBound;final String masterToken=a.masterSession.consumerToken();final boolean masterFg=a.masterForeground;
        new Thread(Doorwerken.door("pdf-form-make", () -> {
            JSONObject result = new JSONObject();
            try { File f;if(masterBound){masterVoor(masterFg);MasterExport.attempt(ctx,a.masterSession,masterToken,"formulieren");File staged=PdfFormulier.make(ctx,id,layers,name,true);f=MasterExport.publish(ctx,a.masterSession,masterToken,"formulieren",staged,PdfTools.base(name));}else f=PdfFormulier.make(ctx,id,layers,name);result.put("name",f.getName()); }
            catch (Throwable e) { try { result.put("error", masterFout(e) ? Taal.t(ctx, e.getMessage()) : Taal.t(ctx, "De PDF kan niet worden gemaakt. Probeer opnieuw.")); } catch (Exception ignored) { } }
            try { result.put("id", id).put("request", request); } catch (Exception ignored) { }
            a.js("onPdfFormMade", result.toString());
        }), "pdf-form-make").start();
    }
    /** mode: each (elke pagina apart), pick (gekozen pagina's samen), parts (elke groep in "1-3, 4-6" apart). */
    @JavascriptInterface public void pdfSplit(String mode, String ranges) {
        new Thread(Doorwerken.door("pdf-split", () -> {
            String r;
            try {
                int n = PdfTools.inPages;
                java.util.List<java.util.List<Integer>> groups = new java.util.ArrayList<>();
                if ("each".equals(mode)) for (int i = 0; i < n; i++) groups.add(java.util.Collections.singletonList(i));
                else if ("pick".equals(mode)) { java.util.List<Integer> g = PdfSplit.parseRange(ranges, n); if (g == null) throw new Exception("Kies geldige pagina's, bijv. 1-3, 5"); groups.add(g); }
                else {
                    for (String part : (ranges == null ? "" : ranges).split("[,;]+")) {
                        if (part.trim().isEmpty()) continue;
                        java.util.List<Integer> g = PdfSplit.parseRange(part.trim(), n);
                        if (g == null) throw new Exception("\"" + part.trim() + "\" is geen geldig bereik (bijv. 1-3, 4-6)");
                        groups.add(g);
                    }
                    if (groups.isEmpty()) throw new Exception("Vul in hoe je wilt splitsen, bijv. 1-3, 4-6");
                }
                if (groups.size() > 500) throw new Exception("Te veel delen");
                r = new JSONObject().put("kind", "done").put("made", PdfTools.split(ctx, groups)).put("lossless", PdfTools.inLossless).toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onPdf", r);
        }), "pdf-split").start();
    }
    /** Foto's uit PDF: elke foto uit de gekozen PDF als losse JPG onder Gemaakt (PdfTools.fotos). Antwoord via onPdf. */
    @JavascriptInterface public void pdfFotos() {
        new Thread(Doorwerken.door("pdf-fotos", () -> {
            String r;
            try { r = PdfTools.fotos(ctx).toString(); } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onPdf", r);
        }), "pdf-fotos").start();
    }
    @JavascriptInterface public void pdfFromText(String title, String text) {
        new Thread(Doorwerken.door("pdf-text", () -> {
            String r;
            try { File f = PdfTools.textToPdf(ctx, title == null ? "" : title.trim(), "", text == null ? "" : text); r = new JSONObject().put("kind", "done").put("made", new org.json.JSONArray().put(f.getName())).toString(); }
            catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onPdf", r);
        }), "pdf-text").start();
    }
    @JavascriptInterface public String pdfOutputs() { return PdfTools.outputs(ctx); }
    @JavascriptInterface public String pdfPending() { String p = PdfShare.pending; PdfShare.pending = null; return p == null ? "" : p; }
    @JavascriptInterface public String pdfSignatureLoad() {
        try { return new JSONObject().put("signature",PdfSignature.load(ctx)).toString(); }
        catch (Exception e) { return errJson(e); }
    }
    @JavascriptInterface public String pdfSignatureSave(String json) {
        try { PdfSignature.save(ctx,json);return ""; }
        catch (Exception e) { return e.getMessage()==null?"Handtekening bewaren lukt niet":e.getMessage(); }
    }
    @JavascriptInterface public String pdfSignatureDelete() {
        try { PdfSignature.delete(ctx);return ""; }
        catch (Exception e) { return "Handtekening verwijderen lukt niet"; }
    }
    /**
     * Een foto of scan van je handtekening kiezen; het antwoord komt in onSignatureImage ({image} als verkleinde JPEG,
     * {cancelled} of {error}). masterToken: is Stamgegevens open, dan blijft die tijdens het kiezen open (zoals bij een kaartfoto).
     */
    @JavascriptInterface public void pdfSignaturePick(String masterToken) {
        a.h.post(() -> {
            if (masterToken != null && !masterToken.isEmpty() && a.masterForeground && a.masterSession.accepts(masterToken)) {
                a.masterPickReturned = false; a.masterPickKind = "sig"; a.masterPickUntil = android.os.SystemClock.elapsedRealtime() + MainActivity.MASTER_PICK_MS;
                a.h.postDelayed(a::masterPickExpired, MainActivity.MASTER_PICK_MS + 500);
            }
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            try { a.startActivityForResult(i, REQ_SIG_IMG); }
            catch (Throwable e) {
                if ("sig".equals(a.masterPickKind)) { a.masterPickUntil = 0; a.masterPickKind = ""; }
                a.js("onSignatureImage", "{\"error\":" + JSONObject.quote(Taal.T("Bestandskiezer niet beschikbaar")) + "}");
            }
        });
    }
    /** Openen in de eigen viewer. */
    @JavascriptInterface public void pdfOpen(String name) {
        try {
            File f = PdfTools.output(ctx, name);
            Intent v = new Intent(ctx, PdfViewActivity.class).setData(PdfProvider.uri(f));
            a.h.post(() -> { try { a.startActivity(v); } catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Openen lukt niet"), Toast.LENGTH_SHORT).show(); } });
        } catch (Exception ignored) { }
    }
    /** Een PDF van de telefoon kiezen om te bekijken. */
    @JavascriptInterface public void pdfViewPick() { pick("application/pdf", null, false, REQ_PDF_VIEW); }
    /** Welke app opent PDF's: {state: ours|none|other, app}. */
    @JavascriptInterface public String pdfDefaultState() {
        JSONObject o = PdfViewActivity.defaultState(ctx);
        o.remove("pkg");
        return o.toString();
    }
    /** Tools als standaard PDF-app instellen (Android laat de gebruiker dat zelf kiezen). */
    @JavascriptInterface public void pdfMakeDefault() {
        a.h.post(() -> {
            JSONObject s = PdfViewActivity.defaultState(a);
            if ("other".equals(s.optString("state"))) PdfViewActivity.defaultDialog(a);
            else if ("none".equals(s.optString("state"))) PdfViewActivity.askAndroid(a);
            else Toast.makeText(a, Taal.tx(a, "PDF's openen al in Tools"), Toast.LENGTH_SHORT).show();
        });
    }
    @JavascriptInterface public void pdfShare(String names) {
        try {
            org.json.JSONArray l = new org.json.JSONArray(names);
            java.util.ArrayList<Uri> us = new java.util.ArrayList<>();
            for (int i = 0; i < l.length(); i++) us.add(PdfProvider.uri(PdfTools.output(ctx, l.getString(i))));
            if (us.isEmpty()) return;
            Intent s = us.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, us.get(0))
                    : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
            String soort = null;
            for (int i = 0; i < l.length(); i++) { String m = PdfTools.mime(l.getString(i)); soort = soort == null || soort.equals(m) ? m : "*/*"; }
            s.setType(soort).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            android.content.ClipData cd = android.content.ClipData.newRawUri("", us.get(0));
            for (int i = 1; i < us.size(); i++) cd.addItem(new android.content.ClipData.Item(us.get(i)));
            s.setClipData(cd);
            a.h.post(() -> { try { a.startActivity(Intent.createChooser(s, "PDF delen")); } catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Delen lukt niet"), Toast.LENGTH_SHORT).show(); } });
        } catch (Exception ignored) { }
    }
    /** Opslaan als: de gebruiker kiest waar (bijv. Downloads). */
    @JavascriptInterface public void pdfSave(String name) {
        try { PdfTools.output(ctx, name); } catch (Exception e) { return; }
        saveName = name;
        ctx.getSharedPreferences("pdf", Context.MODE_PRIVATE).edit().putString("saveName", name).apply(); // na herstarten van de app nog bekend
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(PdfTools.mime(name)).putExtra(Intent.EXTRA_TITLE, name);
            try { a.startActivityForResult(i, REQ_PDF_SAVE); } catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Opslaan niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }
    /** Alles in de map PDF van de backup-map. */
    @JavascriptInterface public void pdfSaveAll(String names) {
        new Thread(Doorwerken.door("pdf-save", () -> {
            String r;
            try {
                Uri tree = DoelMap.destUri(ctx);
                if (tree == null) throw new Exception("Kies eerst een backup-map (Instellingen), of gebruik Opslaan per bestand");
                org.json.JSONArray l = new org.json.JSONArray(names);
                DoelMap.Dest dest = new DoelMap.Dest(ctx.getContentResolver(), tree);
                DoelMap.DestDir dir = dest.dir("PDF", true);
                int n = 0;
                for (int i = 0; i < l.length(); i++) {
                    File f = PdfTools.output(ctx, l.getString(i));
                    String name = f.getName();
                    String ext = f.getName().endsWith(".jpg") ? ".jpg" : ".pdf";
                    for (int k = 2; dir.kids.containsKey(name); k++) name = f.getName().substring(0, f.getName().length() - ext.length()) + " (" + k + ")" + ext;
                    Uri u = DoelMap.create(dest, dir.uri, PdfTools.mime(name), name);
                    if (u == null) throw new Exception("Bestand maken lukt niet");
                    try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream o = dest.cr.openOutputStream(u, "w")) {
                        if (o == null) throw new Exception("Opslaan lukt niet");
                        byte[] b = new byte[1 << 16]; int rr; while ((rr = in.read(b)) > 0) o.write(b, 0, rr);
                    }
                    dest.nogDaar();
                    dir.kids.put(name, null);
                    n++;
                }
                dest.sluit();
                r = new JSONObject().put("kind", "savedAll").put("count", n).toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onPdf", r);
        }), "pdf-save").start();
    }
    @JavascriptInterface public void pdfDelete(String name) { try { PdfTools.output(ctx, name).delete(); } catch (Exception ignored) { } }
    /** De leesbare kopie van een kluisdocument dat in de bewerker openstond weghalen (weg uit de PDF-schermen zonder bewaren). */
    @JavascriptInterface public void pdfKluisSluit() { new Thread(() -> { try { PdfTools.dropKluisIn(ctx, null); } catch (Throwable ignored) { } }, "pdf-kluis-sluit").start(); }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req == REQ_SIG_IMG) {
            // Terug uit de eigen kiezer (ook bij annuleren): Stamgegevens hoeft dan niet op slot.
            if ("sig".equals(a.masterPickKind)) a.masterPickReturned = a.masterPickUntil != 0;
            final Uri u = gekozen(res, data);
            if (u == null) { a.js("onSignatureImage", "{\"cancelled\":true}"); return true; }
            new Thread(Doorwerken.door("sig-image", () -> {
                String r;
                try (Voortgang v = Voortgang.van(a, "handtekening", 1)) { r = new JSONObject().put("image", PdfSignatureImage.load(a, u, v)).toString(); }
                catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(e instanceof PdfSignatureImage.Fout ? e.getMessage() : "Deze afbeelding kan niet worden geopend") + "}"; }
                a.js("onSignatureImage", r);
            }), "sig-image").start();
            return true;
        }
        if (req == REQ_PDF_VIEW) {
            if (res != Activity.RESULT_OK || data == null || data.getData() == null) return true;
            try { a.startActivity(new Intent(a, PdfViewActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { }
            return true;
        }
        if (req == REQ_PDF_IMG || req == REQ_PDF_FILE || req == REQ_PDF_SAVE || req == REQ_PDF_DOC) {
            final java.util.ArrayList<Uri> us = alleGekozen(res, data);
            if (us.isEmpty()) return true;
            final String naam = saveName != null ? saveName : ctx.getSharedPreferences("pdf", Context.MODE_PRIVATE).getString("saveName", null);
            new Thread(Doorwerken.door("pdf-pick", () -> {
                // Opslaan als schrijft alleen weg; bij toevoegen de balk onderin (bestand 2 van 5 …).
                try (Voortgang v = req == REQ_PDF_SAVE ? Voortgang.GEEN : Voortgang.van(a, "pdf", us.size())) { a.js("onPdf", pdfResult(ctx, req, us, naam, v)); }
                catch (Throwable e) { a.js("onPdf", PdfTools.err(e)); }
            }), "pdf-pick").start();
            return true;
        }
        return false;
    }

    @Override int kiezer(String naam) {
        switch (naam) {
            case "pdfbeeld": return REQ_PDF_IMG;
            case "pdf": return REQ_PDF_FILE;
            case "pdfdoc": return REQ_PDF_DOC;
            case "pdfview": return REQ_PDF_VIEW;
            case "handtekening": return REQ_SIG_IMG;
            default: return -1;
        }
    }
}
