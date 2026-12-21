package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import nl.rene.kern.Taal;

import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.io.File;

/**
 * Brug voor Reisverzoek ondertekenen (Android.reis…): zoeken in Gmail, het gekozen formulier (alleen in het geheugen),
 * voorbeeld, de ondertekende PDF en het conceptantwoord. Alles alleen na een handeling van Rene; er wordt niets
 * verstuurd (alleen een concept in zijn eigen Gmail). Niet in de Play-versie.
 */
public class ReisBridge extends BestandenBridge {
    ReisBridge(MainActivity act) { super(act); }

    private boolean mag() { return PlayPolicy.allows(ctx, "reisverzoek"); }

    private JSONObject fout(Throwable e) {
        String m = e.getMessage();
        try { return new JSONObject().put("ok", false).put("fout", m == null || m.isEmpty() ? Taal.t(ctx, "Dat is niet gelukt. Probeer het nog eens.") : Taal.tx(ctx, m)); }
        catch (Exception x) { return new JSONObject(); }
    }

    /** Wat er klaarstaat: Google gekoppeld, lezen in Gmail, concepten maken, en of er een formulier open is. */
    @JavascriptInterface public String reisStand() {
        try {
            return new JSONObject().put("kan", mag()).put("gekoppeld", FacturenDrive.gekoppeld(ctx)).put("gmail", FacturenDrive.heeftRecht(ctx, "gmail"))
                    .put("concept", FacturenDrive.heeftRecht(ctx, "gmailconcept")).put("open", ReisVerzoek.open()).toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void reisZoek(int dagen, String woorden, String afzenders, String vraag) {
        if (!mag()) return;
        new Thread(App.veilig(() -> {
            JSONObject r;
            try { r = new JSONObject().put("ok", true).put("mails", ReisVerzoek.zoek(ctx, dagen, woorden, afzenders)); }
            catch (Throwable e) { App.log(ctx, "REISVERZOEK", "zoeken mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisZoek", r.toString());
        }), "reis-zoek").start();
    }

    @JavascriptInterface public void reisLaad(String id, int index, String vraag) {
        if (!mag()) return;
        new Thread(Doorwerken.door("reis-laden", () -> {
            JSONObject r;
            try { r = ReisVerzoek.laad(ctx, id, index).put("ok", true); }
            catch (Throwable e) { App.log(ctx, "REISVERZOEK", "laden mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisLaad", r.toString());
        }), "reis-laden").start();
    }

    @JavascriptInterface public void reisVoorbeeld(int pagina, String vraag) {
        if (!mag()) return;
        new Thread(App.veilig(() -> {
            JSONObject r;
            try { r = ReisVerzoek.voorbeeld(ctx, pagina).put("ok", true); }
            catch (Throwable e) { r = fout(e); }
            try { r.put("pagina", pagina).put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisVoorbeeld", r.toString());
        }), "reis-voorbeeld").start();
    }

    /** Stamgegevens zijn intussen op slot gegaan: de interface heeft nog gegevens die Java niet meer vrijgeeft. */
    private JSONObject stamFout() { return fout(new Exception(Taal.T("Ontgrendel de stamgegevens opnieuw"))); }
    private String stamWeg(String vraag) {
        JSONObject r = stamFout();
        try { r.put("vraag", vraag); } catch (Exception ignored) { }
        return r.toString();
    }

    /** De ondertekende PDF maken; met gegevens uit Stamgegevens (stam) via MasterExport, zoals een formulier. */
    @JavascriptInterface public void reisMaak(String lagen, String naam, boolean stam, String vraag) {
        if (!mag()) return;
        // Of Stamgegevens meedoen beslist Java (zoals bij Formulieren): de interface kan de controle niet overslaan
        if (stam && !a.masterFormBound) { a.js("onReisGemaakt", stamWeg(vraag)); return; }
        final boolean masterBound = a.masterFormBound; final long gen = ReisVerzoek.generatie(); final String masterToken = a.masterSession.consumerToken(); final boolean masterFg = a.masterForeground;
        new Thread(Doorwerken.door("reis-maken", () -> {
            JSONObject r = new JSONObject();
            try {
                File f;
                if (masterBound) {
                    masterVoor(masterFg); MasterExport.attempt(ctx, a.masterSession, masterToken, "formulieren");
                    File staged = ReisVerzoek.maak(ctx, lagen, naam, true);
                    f = MasterExport.publish(ctx, a.masterSession, masterToken, "formulieren", staged, PdfTools.base(naam));
                } else f = ReisVerzoek.maak(ctx, lagen, naam, false);
                ReisVerzoek.gemaakt(f.getName(), gen);
                r.put("ok", true).put("name", f.getName());
                App.log(ctx, "REISVERZOEK", "ondertekend");
            } catch (Throwable e) { App.log(ctx, "REISVERZOEK", "ondertekenen mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisGemaakt", r.toString());
        }), "reis-maken").start();
    }

    /** Volledig scherm: het formulier zoals het wordt in de viewer van Tools (zoomen, zoeken, bladeren). Met gegevens uit
     *  Stamgegevens alleen zolang die ontgrendeld zijn, met een regel in Activiteiten zoals bij een formulier. */
    @JavascriptInterface public void reisBekijk(String lagen, String naam, boolean stam, String vraag) {
        if (!mag()) return;
        if (stam && !a.masterFormBound) { bekijkAntwoord(stamFout(), vraag); return; }
        final boolean masterBound = a.masterFormBound; final String masterToken = a.masterSession.consumerToken(); final boolean masterFg = a.masterForeground;
        new Thread(Doorwerken.door("reis-bekijken", () -> {
            try {
                if (masterBound) { masterVoor(masterFg); MasterExport.attempt(ctx, a.masterSession, masterToken, "formulieren"); }
                File f = ReisVerzoek.bekijk(ctx, lagen, naam);
                // alleen bekijken: geen delen of opslaan, geen schermafbeeldingen, weg als de viewer sluit
                android.content.Intent v = new android.content.Intent(ctx, PdfViewActivity.class).setData(PdfProvider.uri(f)).putExtra(PdfViewActivity.EXTRA_ALLEEN_KIJKEN, true);
                a.h.post(() -> {
                    JSONObject r;
                    try { a.startActivity(v); r = new JSONObject().put("ok", true); App.log(ctx, "REISVERZOEK", "volledig scherm"); }
                    catch (Throwable e) { f.delete(); File d = f.getParentFile(); if (d != null) d.delete(); r = fout(new Exception(Taal.T("Openen lukt niet"))); }
                    bekijkAntwoord(r, vraag);
                });
            } catch (Throwable e) { App.log(ctx, "REISVERZOEK", "volledig scherm mislukt: " + e.getClass().getSimpleName()); bekijkAntwoord(fout(e), vraag); }
        }), "reis-bekijken").start();
    }

    private void bekijkAntwoord(JSONObject r, String vraag) {
        try { r.put("vraag", vraag); } catch (Exception ignored) { }
        a.js("onReisBekijk", r.toString());
    }

    /** Conceptantwoord in Gmail aan de afzender van het verzoek: {tekst, bijlagen:[naam in Gemaakt]}. */
    @JavascriptInterface public void reisConcept(String json, String vraag) {
        if (!mag()) return;
        new Thread(Doorwerken.door("reis-concept", () -> {
            JSONObject r;
            try {
                if (json == null || json.length() > 40_000) throw new Exception(Taal.T("De tekst is te lang"));
                r = new JSONObject().put("ok", true).put("id", ReisVerzoek.concept(ctx, new JSONObject(json)));
            } catch (Throwable e) { App.log(ctx, "REISVERZOEK", "concept mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisConcept", r.toString());
        }), "reis-concept").start();
    }

    @JavascriptInterface public void reisSluit() { ReisVerzoek.sluit(); }

    /** Het open verzoek als concept bewaren (staat = wat Rene invulde, zonder gegevens uit Stamgegevens). */
    @JavascriptInterface public void reisConceptBewaar(String staat, String vraag) {
        if (!mag()) return;
        final Object[] h = ReisVerzoek.huidig(); // nu: vlak hierna kan de interface het formulier al sluiten (weggaan)
        final long nr = ReisConcept.volgende();
        new Thread(App.veilig(() -> {
            JSONObject r;
            try { r = new JSONObject().put("ok", true).put("id", ReisConcept.bewaar(ctx, staat, h, nr)); }
            catch (Throwable e) { App.log(ctx, "REISVERZOEK", "concept bewaren mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisConceptBewaard", r.toString());
        }), "reis-concept-bewaar").start();
    }

    /** De bewaarde concepten (verlopen gaan weg): [{id, van, onderwerp, bijlage, t, klaar, kopie}]. */
    @JavascriptInterface public String reisConcepten(int dagen) {
        if (!mag()) return "[]";
        try { return ReisConcept.lijst(ctx, dagen).toString(); } catch (Throwable e) { return "[]"; }
    }

    @JavascriptInterface public void reisConceptOpen(String id, String vraag) {
        if (!mag()) return;
        new Thread(Doorwerken.door("reis-laden", () -> {
            JSONObject r;
            try { r = ReisConcept.open(ctx, id).put("ok", true); }
            catch (Throwable e) { App.log(ctx, "REISVERZOEK", "concept openen mislukt: " + e.getClass().getSimpleName()); r = fout(e); }
            try { r.put("vraag", vraag); } catch (Exception ignored) { }
            a.js("onReisLaad", r.toString());
        }), "reis-concept-open").start();
    }

    @JavascriptInterface public void reisConceptWeg(String id) { if (mag()) ReisConcept.weg(ctx, id); }
}
