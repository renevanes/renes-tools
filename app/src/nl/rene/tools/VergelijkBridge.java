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

/** Brugfuncties voor Documenten vergelijken ({@link PdfCompare}): A en B uit een bestand, de kluis of Gemaakt ({@link BrugDeel}). */
public class VergelijkBridge extends BrugDeel {
    VergelijkBridge(MainActivity act) { super(act); }

    private static final int REQ_CMP = 74;
    /** Voor welke kant (A of B) de kiezer open staat. */
    private volatile int pickSlot;

    /** Document A (0) of B (1) kiezen met de bestandskiezer; antwoord via onCmp. */
    @JavascriptInterface public void cmpPick(int slot) {
        if (slot < 0 || slot > 1) return;
        pickSlot = slot;
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
            try { a.startActivityForResult(i, REQ_CMP); }
            catch (Throwable e) { a.js("onCmp", PdfTools.err(new Exception(Taal.T("Bestandskiezer niet beschikbaar")))); }
        });
    }
    /** Een kluisdocument (of een oudere versie) als A of B: alleen tijdelijk ontsleuteld in de werkmap van vergelijken. */
    @JavascriptInterface public void cmpKluis(int slot, String id, int version) {
        if (slot < 0 || slot > 1) return;
        if (!a.kluisOk()) { a.js("onCmp", PdfTools.err(new Exception(Taal.T("De kluis is op slot")))); return; }
        final PdfCompare cmp = a.cmp;
        new Thread(Doorwerken.door("vergelijken-kluis", () -> {
            String r;
            try {
                JSONObject d = Kluis.find(ctx, Kluis.safeId(id));
                if (d == null) throw new Exception(Taal.T("Document niet gevonden"));
                File f = cmp.work(ctx);
                Kluis.decryptTo(ctx, id, version, f);
                String name = d.optString("name", "document") + (version > 0 ? " · " + Taal.t(ctx, "versie {n}", "n", version) : "");
                r = cmp.set(slot, f, name, id, version).put("slot", slot).toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onCmp", r);
        }), "vergelijken-kluis").start();
    }
    /** Een gemaakte PDF (Gemaakt) als A of B. */
    @JavascriptInterface public void cmpMade(int slot, String name) {
        if (slot < 0 || slot > 1) return;
        final PdfCompare cmp = a.cmp;
        new Thread(Doorwerken.door("vergelijken-gemaakt", () -> {
            String r;
            try {
                File src = PdfTools.output(ctx, name), f = cmp.work(ctx);
                try (java.io.InputStream in = new java.io.FileInputStream(src); java.io.OutputStream o = new java.io.FileOutputStream(f)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); }
                r = cmp.set(slot, f, PdfTools.base(name), "", 0).put("slot", slot).toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            a.js("onCmp", r);
        }), "vergelijken-gemaakt").start();
    }
    @JavascriptInterface public String cmpInfo() { try { return a.cmp.info().toString(); } catch (Exception e) { return "{}"; } }
    @JavascriptInterface public void cmpSwap() { a.cmp.swap(); }
    @JavascriptInterface public void cmpClear() { final PdfCompare old = a.cmp; a.cmp = new PdfCompare(); new Thread(() -> { try { old.clear(); } catch (Throwable ignored) { } }, "vergelijken-wissen").start(); }
    /** Tekstverschillen; antwoord via onCmpText. */
    @JavascriptInterface public void cmpText() {
        final PdfCompare cmp = a.cmp;
        new Thread(Doorwerken.door("vergelijken-tekst", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "vergelijken", 1)) { r = cmp.text(ctx, () -> cmp == a.cmp && !a.isDestroyed(), v).toString(); }
            catch (Throwable e) { r = PdfTools.err(e); }
            if (cmp == a.cmp) a.js("onCmpText", r);
        }), "vergelijken-tekst").start();
    }
    /** Pagina's met verschillen zoeken (grof); antwoord via onCmpScan. */
    @JavascriptInterface public void cmpScan() {
        final PdfCompare cmp = a.cmp;
        new Thread(Doorwerken.door("vergelijken-beeld", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "vergelijken", 1)) { r = cmp.scan(() -> cmp == a.cmp && !a.isDestroyed(), v).toString(); }
            catch (Throwable e) { r = PdfTools.err(e); }
            if (cmp == a.cmp) a.js("onCmpScan", r);
        }), "vergelijken-beeld").start();
    }
    /** Eén pagina groot (mode verschil, a of b); antwoord via onCmpPage. */
    @JavascriptInterface public void cmpPage(int i, String mode) {
        final PdfCompare cmp = a.cmp; final String m = "a".equals(mode) || "b".equals(mode) ? mode : "verschil";
        final int vraag = cmp.vraag(); // alleen de laatste vraag telt: snel doortikken stapelt geen werk op
        new Thread(Doorwerken.door("vergelijken-pagina", () -> {
            String r;
            try { if (vraag != cmp.laatste()) return; r = cmp.page(i, m).toString(); }
            catch (Throwable e) { try { r = new JSONObject(PdfTools.err(e)).put("i", i).put("mode", m).toString(); } catch (Exception x) { r = "{}"; } }
            if (cmp == a.cmp) a.js("onCmpPage", r);
        }), "vergelijken-pagina").start();
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_CMP) return false;
        if (res != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        final Uri u = data.getData(); final int slot = pickSlot; final PdfCompare store = a.cmp;
        new Thread(Doorwerken.door("vergelijken-kiezen", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "vergelijken", 1)) {
                java.io.File f = store.work(ctx);
                v.stap("lezen", 0, 0);
                PdfTools.copy(ctx, u, f, PdfCompare.MAX_BYTES);
                r = store.set(slot, f, PdfTools.base(PdfTools.displayName(ctx, u)), "", 0).put("slot", slot).toString();
            } catch (Throwable e) { r = PdfTools.err(e); }
            if (store == a.cmp) a.js("onCmp", r);
        }), "vergelijken-kiezen").start();
        return true;
    }

    @Override int kiezer(String naam) { return "vergelijken".equals(naam) ? REQ_CMP : -1; }
}
