package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Taal;
import nl.rene.kern.Voortgang;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.io.File;

/** Brugfuncties voor ID-kopie: een eigen tijdelijke bron, nooit via de gewone PDF-bewerklaag ({@link BrugDeel}). */
public class IdKopieBridge extends BrugDeel {
    IdKopieBridge(MainActivity act) { super(act); }

    private static final int REQ_ID_COPY = 65;
    /** De kopie en de sessie waarvoor de kiezer open staat. */
    private volatile IdCopy pickStore;
    private volatile String pickSession = "";

    @JavascriptInterface public void idCopyPick() {
        if (!a.idScreen) return;
        if (pickStore != null) { a.js("onIdCopyPicked", "{\"cancelled\":true,\"session\":" + JSONObject.quote(a.idSession) + "}"); return; }
        final IdCopy store = a.idCopy; final String session = a.idSession;
        pickStore = store; pickSession = session;
        a.h.post(() -> {
            if (store != a.idCopy || !session.equals(a.idSession) || !a.idScreen) { if (pickStore == store) pickStore = null; return; }
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/pdf"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try { a.startActivityForResult(i, REQ_ID_COPY); }
            catch (Throwable e) {
                if (pickStore == store) pickStore = null;
                a.js("onIdCopyPicked", idAnswer("{\"error\":" + JSONObject.quote(Taal.T("Bestandskiezer niet beschikbaar")) + "}", session, ""));
            }
        });
    }
    /** De kaartfoto's die Stamgegevens net klaarzette (masterIdCopySource) als pagina's; antwoord via onIdCopyPicked. */
    @JavascriptInterface public void idCopyTakeMaster() {
        if (!a.idScreen) { a.idMasterClear(); a.js("onIdCopyPicked", "{\"cancelled\":true,\"session\":" + JSONObject.quote(a.idSession) + "}"); return; }
        final IdCopy store = a.idCopy; final String session = a.idSession;
        final java.util.List<byte[]> images = a.idMasterPop();
        new Thread(Doorwerken.door("id-copy-master", () -> {
            String result;
            try {
                if (images == null) throw new Exception(Taal.T("De foto's uit Stamgegevens zijn niet meer beschikbaar; probeer opnieuw"));
                result = store.addImages(ctx, images).toString();
            } catch (Throwable e) { result = PdfTools.err(e); }
            try { result = new JSONObject(result).put("session", session).put("master", true).toString(); } catch (Exception ignored) { }
            if (store == a.idCopy && a.idScreen) a.js("onIdCopyPicked", result);
        }), "id-copy-master").start();
    }
    @JavascriptInterface public void idCopySecure(boolean on, String session) {
        final long generation;
        synchronized (a.idSecurityGeneration) {
            generation = a.idSecurityGeneration.incrementAndGet();
            a.idSession = on && session != null ? session : "";
            if (on) a.idScreen = true;
        }
        if (on) a.h.post(() -> { if (!a.isDestroyed()) { a.applySecure(); a.bankPrive(a.bankScreen || a.idScreen || a.masterScreen); } });
        else a.h.post(() -> a.finishIdScreen(generation));
    }
    @JavascriptInterface public void idCopyClear() {
        final IdCopy previous = a.idCopy; a.idCopy = new IdCopy();a.masterIdBound=false;
        new Thread(() -> { try {
            if (!previous.clear()) a.js("onIdCopyCleanup", "{\"error\":" + JSONObject.quote(Taal.T("Werkbestand wissen lukt niet. Sluit dit scherm en probeer opnieuw.")) + "}");
        } catch (Throwable ignored) { } }, "id-copy-clear").start();
    }
    private static String idAnswer(String json, String session, String revision) {
        try { return new JSONObject(json).put("session", session).put("revision", revision).toString(); }
        catch (Exception ignored) { return "{}"; }
    }
    /**
     * Voorbeeld van een pagina met een bewerking (Foto bewerken: bijsnijden, rechtzetten, lichter). bron = zonder bewerking,
     * om in de bewerker te openen. volg komt terug, zodat de interface een oud antwoord herkent. Antwoord onIdCopyPreview.
     */
    @JavascriptInterface public void idCopyPreviewBewerkt(String revision, int page, int turn, String ops, int volg, boolean bron) {
        final IdCopy store = a.idCopy; final String session = a.idSession;
        if (!a.idScreen) return;
        new Thread(() -> {
            String result;
            try {
                FotoOps o = bron ? null : FotoOps.lees(ops);
                if (o != null && o.vlakken.length > 0) throw new Exception(Taal.T("Ongeldige bewerking"));
                result = store.preview(revision, page, turn, o).put("volg", volg).put("bron", bron).toString();
            } catch (Throwable e) {
                try { result = new JSONObject(PdfTools.err(e)).put("page", page).put("turn", turn).put("volg", volg).put("bron", bron).toString(); }
                catch (Exception ignored) { result = "{}"; }
            }
            if (store == a.idCopy && a.idScreen) a.js("onIdCopyPreview", idAnswer(result, session, revision));
        }, "id-copy-preview").start();
    }
    /**
     * Velden herkennen op een pagina (burgerservicenummer, strook, documentnummer, pasfoto), met dezelfde bewerking als het
     * voorbeeld. Alleen plekken en de soort komen terug, nooit de gelezen tekst. Antwoord onIdCopyHerkend.
     */
    @JavascriptInterface public void idCopyHerken(String revision, int page, int turn, String ops, int volg) {
        final IdCopy store = a.idCopy; final String session = a.idSession;
        if (!a.idScreen) return;
        new Thread(() -> {
            String result;
            try {
                FotoOps o = FotoOps.lees(ops);
                if (o.vlakken.length > 0) throw new Exception(Taal.T("Ongeldige bewerking"));
                result = store.herken(ctx, revision, page, turn, o).put("volg", volg).toString();
            } catch (Throwable e) {
                try { result = new JSONObject(PdfTools.err(e)).put("page", page).put("turn", turn).put("volg", volg).toString(); }
                catch (Throwable ignored) { result = "{}"; }
            }
            if (store == a.idCopy && a.idScreen) a.js("onIdCopyHerkend", idAnswer(result, session, revision));
        }, "id-copy-herken").start();
    }
    /** Eén pagina uit het werk weghalen (alleen de voorzijde mee); antwoord {revision, pages} of {error}. */
    @JavascriptInterface public String idCopyWeg(String revision, int page) {
        try { if (!a.idScreen) throw new Exception(Taal.T("Kies de ID-kopie opnieuw")); return a.idCopy.weg(revision, page).toString(); }
        catch (Throwable e) { return PdfTools.err(e); }
    }
    @JavascriptInterface public void idCopySave(String revision, String plan) {
        final IdCopy store = a.idCopy; final String session = a.idSession;
        final boolean masterBound=a.masterIdBound;final String masterToken=a.masterSession.consumerToken();final boolean masterFg=a.masterForeground;
        if (!a.idScreen) return;
        final java.util.List<java.util.function.Consumer<String>> na = new java.util.ArrayList<>(); // wie de kopie wil gebruiken, bijv. een open reisverzoek
        for (ModuleHaak h : ModuleHaak.alle()) try { java.util.function.Consumer<String> v = h.idKopieKomt(); if (v != null) na.add(v); } catch (Throwable ignored) { }
        new Thread(Doorwerken.door("id-copy-save", () -> {
            String result;
            try { File f; if(masterBound){masterVoor(masterFg);MasterExport.attempt(ctx,a.masterSession,masterToken,"idcopy");File staged=store.save(ctx,revision,plan,true);f=MasterExport.publish(ctx,a.masterSession,masterToken,"idcopy",staged,"ID-kopie afgeschermd");}else f=store.save(ctx,revision,plan); for (java.util.function.Consumer<String> v : na) v.accept(f.getName()); result = new JSONObject().put("revision", revision).put("name", f.getName()).toString(); }
            catch (Throwable e) { result = PdfTools.err(e); }
            if (store == a.idCopy && a.idScreen) a.js("onIdCopySaved", idAnswer(result, session, revision));
        }), "id-copy-save").start();
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_ID_COPY) return false;
        final IdCopy store = pickStore; final String session = pickSession; pickStore = null;
        if (store == null || store != a.idCopy || !a.idScreen) return true;
        final java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
        if (res == Activity.RESULT_OK && data != null) {
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount() && i <= IdCopy.MAX_PAGES; i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        new Thread(Doorwerken.door("id-copy-pick", () -> {
            String result;
            try (Voortgang v = Voortgang.van(a, "idkopie", uris.size())) { result = store.add(ctx, uris, v).put("session", session).toString(); }
            catch (Throwable e) { result = PdfTools.err(e); }
            try { result = new JSONObject(result).put("session", session).toString(); } catch (Exception ignored) { }
            if (store == a.idCopy && a.idScreen) a.js("onIdCopyPicked", result);
        }), "id-copy-pick").start();
        return true;
    }

    @Override int kiezer(String naam) { return "idkopie".equals(naam) ? REQ_ID_COPY : -1; }
}
