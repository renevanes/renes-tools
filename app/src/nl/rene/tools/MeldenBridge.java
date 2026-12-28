package nl.rene.tools;

import nl.rene.kern.Diagnose;
import nl.rene.kern.Doorwerken;
import nl.rene.kern.FoutInstellingen;
import nl.rene.kern.Lock;
import nl.rene.kern.Logboek;
import nl.rene.kern.Melding;
import nl.rene.kern.MeldingIssue;
import nl.rene.kern.Statistiek;
import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Brugfuncties voor het foutlogboek, statistieken, diagnose en Melden of voorstellen ({@link BrugDeel}). */
public class MeldenBridge extends BrugDeel {
    MeldenBridge(MainActivity act) { super(act); }

    @JavascriptInterface public void crashShare() {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Foutrapport Tools " + Version.NAME)
                    .putExtra(Intent.EXTRA_TEXT, App.report(ctx));
            try { a.startActivity(Intent.createChooser(i, "Foutrapport delen")); }
            catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Delen lukt niet"), Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Foutrapport naar het klembord (om bijv. in een chat te plakken). */
    @JavascriptInterface public void crashCopy() {
        a.h.post(() -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Foutrapport Tools", App.report(ctx)));
            } catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Kopiëren lukt niet"), Toast.LENGTH_SHORT).show(); }
        });
    }

    // ----- Statistieken voor verbeteringen (Statistiek): tellingen en fouten, naar een privé GitHub-repository -----

    @JavascriptInterface public String statState() { return Statistiek.state(ctx).toString(); }
    @JavascriptInterface public void statOn(boolean on) { if (!a.isSolo()) Statistiek.setOn(ctx, on); } // losse app: zonder app-slot
    /** "" bij succes, anders de reden. Een lege sleutel laat de bewaarde staan; beide leeg = bestemming weg. */
    @JavascriptInterface public String statDest(String repo, String token) { return Taal.tx(ctx, a.isSolo() ? "Kan alleen vanuit de gewone app" : Statistiek.setDest(ctx, repo, token)); }
    /** Precies wat er verstuurd zou worden (om te bekijken). */
    @JavascriptInterface public String statPreview() {
        try { return Statistiek.preview(ctx); } catch (Exception e) { return ""; }
    }
    /** Nu versturen; de uitkomst komt via onStatSent("" of de reden). */
    @JavascriptInterface public void statSend() {
        if (a.isSolo()) return;
        new Thread(() -> {
            String r;
            try { r = Statistiek.send(ctx); } catch (Throwable t) { r = "Versturen lukte niet"; }
            a.js("onStatSent", JSONObject.quote(Taal.tx(ctx, r))); // redenen met een code (HTTP 500) vertaalt alleen Java
        }, "statistiek").start();
    }

    // ----- Keuzes van Foutrapport en statistieken (FoutInstellingen) -----

    /** {elke, wifi, tempo, diagLeg, diagBewaar} */
    @JavascriptInterface public String foutInstellingen() { return FoutInstellingen.staat(ctx).toString(); }
    /** Eén keuze bewaren; "" bij succes, anders de reden. Niet vanuit een losse app (die slaat het app-slot over). */
    @JavascriptInterface public String foutZet(String sleutel, String waarde) { return a.isSolo() ? "Kan alleen vanuit de gewone app" : FoutInstellingen.zet(ctx, sleutel, waarde); }
    /** Verbinding testen: repository bestaat, is privé en de sleutel mag schrijven. Uitkomst via onStatTest("" of de reden). */
    @JavascriptInterface public void statTest() {
        if (a.isSolo()) { a.js("onStatTest", JSONObject.quote("Kan alleen vanuit de gewone app")); return; }
        new Thread(App.veilig(() -> a.js("onStatTest", JSONObject.quote(Taal.tx(ctx, Statistiek.test(ctx)))), () -> a.js("onStatTest", JSONObject.quote("Versturen lukte niet"))), "statistiek-test").start();
    }

    // ----- Diagnose: wat een tool vastlegde om een probleem na te zoeken; alleen in het geheugen, versturen op Rene's keuze -----

    /** De stand; per stuk ook "dicht" als zijn tool op slot staat (Diagnose.dicht): dan geeft Java de inhoud niet. */
    @JavascriptInterface public String diagnoseStaat() {
        JSONObject s = Diagnose.staat(ctx);
        JSONArray items = s.optJSONArray("items");
        if (items != null) {
            java.util.Set<String> slot = diagSlot();
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it != null) try { it.put("dicht", Diagnose.dicht(it.optString("tool"), slot, a.diagVrij, it.optString("id"))); } catch (Exception ignored) { }
            }
        }
        return s.toString();
    }
    /** De tools die in dit venster op slot staan (Extra ontgrendelen; zonder schermvergrendeling werkt dat niet). */
    private java.util.Set<String> diagSlot() {
        if (!Lock.deviceSecure(ctx)) return java.util.Collections.emptySet();
        return ToolSlot.voorVenster(ToolSlot.aan(ctx), a.isSolo() ? a.solo : null, Lock.active(ctx));
    }
    /** Staat de tool van dit stuk op slot (en is het niet net vrijgegeven)? Een onbekend stuk heeft geen inhoud. */
    private boolean diagDicht(String id) {
        Diagnose.Item i = Diagnose.item(id);
        return i != null && Diagnose.dicht(i.tool, diagSlot(), a.diagVrij, i.id);
    }
    /**
     * Na het slotscherm van de tool (tsVraag): dit ene stuk mag getoond, gekopieerd en verstuurd worden tot de app uit
     * beeld gaat. Alleen als die tool echt net ontgrendeld is (MainActivity.toolSlotNeem), of niet op slot staat.
     */
    @JavascriptInterface public boolean diagnoseVrij(String id) {
        if (a.isSolo()) return false;
        Diagnose.Item i = Diagnose.item(id == null ? "" : id);
        if (i == null) return false;
        if (diagSlot().contains(i.tool) && a.toolSlotNeem(i.tool) < 0) return false;
        a.diagVrij = i.id;
        return true;
    }
    /** Precies wat er gekopieerd of verstuurd zou worden. */
    @JavascriptInterface public String diagnoseTekst(String id) { return a.isSolo() || diagDicht(id) ? "" : Diagnose.tekst(id); } // losse app: zonder app-slot, dus geen inhoud
    /** Scherm Bezig (een tik op de melding "Tools maakt iets af"): wat nu loopt en wat net klaar is, alleen vaste soorten en tijden. */
    @JavascriptInterface public String doorwerken() { return Doorwerken.json(); }
    /** De interface legt iets vast (bijv. hoeveel QR-codes er gevonden zijn); alleen in het geheugen. */
    @JavascriptInterface public void diagnoseLeg(String tool, String titel, String tekst) { Diagnose.leg(ctx, tool, titel, tekst); }
    @JavascriptInterface public void diagnoseWis() { Diagnose.wis(); }
    /** Vanzelf sturen aan of uit (standaard uit). Niet vanuit een losse app: die slaat het app-slot over. */
    @JavascriptInterface public void diagnoseAuto(boolean on) { if (!a.isSolo()) Diagnose.setAuto(ctx, on); }
    @JavascriptInterface public void diagnoseKopieer(String id) {
        final String tekst = a.isSolo() || diagDicht(id) ? "" : Diagnose.tekst(id);
        if (tekst.isEmpty()) return;
        a.h.post(() -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                android.content.ClipData cd = android.content.ClipData.newPlainText("Diagnose Tools", tekst);
                android.os.PersistableBundle x = new android.os.PersistableBundle(); x.putBoolean("android.content.extra.IS_SENSITIVE", true); cd.getDescription().setExtras(x);
                cm.setPrimaryClip(cd);
            } catch (Throwable e) { Toast.makeText(a, Taal.tx(a, "Kopiëren lukt niet"), Toast.LENGTH_SHORT).show(); }
        });
    }
    /** Eén stuk nu versturen; de uitkomst komt via onDiagnose("" of de reden). */
    @JavascriptInterface public void diagnoseStuur(String id) {
        if (a.isSolo()) { a.js("onDiagnose", JSONObject.quote(Taal.tx(ctx, "Kan alleen vanuit de gewone app"))); return; }
        if (diagDicht(id)) { a.js("onDiagnose", JSONObject.quote(Taal.tx(ctx, "Ontgrendel eerst de tool van deze diagnose"))); return; }
        new Thread(App.veilig(() -> a.js("onDiagnose", JSONObject.quote(Taal.tx(ctx, Diagnose.stuur(ctx, id)))), () -> a.js("onDiagnose", JSONObject.quote(Taal.tx(ctx, "Versturen lukte niet")))), "diagnose").start();
    }

    // ----- Probleem melden (Melding): alleen kenmerken, eerst bekijken, dan pas versturen naar de privé repository -----

    /** {klaar, kan, repo, lijst: [{code, t, tool, kort}]} */
    @JavascriptInterface public String meldingStaat() {
        JSONObject s = Melding.staat(ctx);
        if (a.isSolo()) s.remove("lijst"); // losse app (zonder app-slot): niet het begin van eerdere omschrijvingen tonen
        return s.toString();
    }
    /** Maakt de melding klaar; {code, tekst} komt via onMeldingKlaar (de tekst is precies wat Versturen stuurt). */
    @JavascriptInterface public void meldingMaak(String json) {
        new Thread(App.veilig(() -> {
            JSONObject in;
            try { in = new JSONObject(json); } catch (Exception e) { in = new JSONObject(); }
            a.js("onMeldingKlaar", Melding.maak(ctx, in).toString());
        }, () -> a.js("onMeldingKlaar", "{}")), "melding").start();
    }
    /** Verstuurt de klaargezette melding; de uitkomst via onMeldingVerstuurd({code, fout}). */
    @JavascriptInterface public void meldingStuur(String code, String tool, String kort) {
        new Thread(App.veilig(() -> {
            JSONObject uit = new JSONObject();
            String r = Melding.stuur(ctx, code, tool, kort, uit);
            try { a.js("onMeldingVerstuurd", uit.put("code", code).put("fout", Taal.tx(ctx, r)).toString()); } catch (Exception ignored) { }
        }, () -> a.js("onMeldingVerstuurd", "{\"fout\":\"Versturen lukte niet\"}")), "melding").start();
    }
    /** De stand van de verstuurde meldingen (de issues in de privé repository); antwoord via onMeldingStand. */
    @JavascriptInterface public void meldingStand() {
        if (a.isSolo()) { a.js("onMeldingStand", "{}"); return; } // losse app: geen lijst, dus ook geen stand
        new Thread(App.veilig(() -> a.js("onMeldingStand", MeldingIssue.lees(ctx).toString()),
                () -> a.js("onMeldingStand", "{\"fout\":\"Lezen lukte niet\"}")), "melding-stand").start();
    }
    /** De klaargezette melding naar het klembord (om zelf in de chat te plakken). */
    @JavascriptInterface public void meldingKopieer(String code) {
        final String tekst = Melding.klaar(code);
        if (tekst.isEmpty()) return;
        a.h.post(() -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Melding Tools", tekst));
            } catch (Throwable e) { Toast.makeText(a, Taal.tx(a, "Kopiëren lukt niet"), Toast.LENGTH_SHORT).show(); }
        });
    }
    @JavascriptInterface public void meldingVergeet(String code) { Melding.vergeet(code); }
    /** Het kenmerk waarmee een leverancier of factuur in een melding staat, om een antwoord van Claude terug te vinden. */
    @JavascriptInterface public String meldingKenmerk(String soort, String id) {
        String zout = FacturenLeren.alles(ctx).optString("zout");
        return "leverancier".equals(soort) ? FacturenLeren.levHash(zout, id) : "factuur".equals(soort) ? FacturenMelding.k(zout, "F", id) : "";
    }

    // ----- Foutlogboek meesturen (Logboek): nieuwe meldingen, opgeschoond, naar dezelfde privé repository -----

    /** {aan, klaar (repository en sleutel ingesteld), kan (niet in de Play-versie), laatst, resultaat} */
    @JavascriptInterface public String logboekStaat() {
        android.content.SharedPreferences p = Statistiek.prefs(ctx);
        try {
            return new JSONObject().put("aan", p.getBoolean("logAuto", true)).put("klaar", !p.getString("repo", "").isEmpty() && !p.getString("token", "").isEmpty())
                    .put("kan", PlayPolicy.allows(ctx, "statistiek")).put("laatst", p.getLong("logLast", 0)).put("resultaat", p.getString("logResult", "")).toString();
        } catch (Exception e) { return "{}"; }
    }
    /** Aan of uit (standaard aan). Niet vanuit een losse app: die slaat het app-slot over. */
    @JavascriptInterface public void logboekAan(boolean on) { if (!a.isSolo()) { Logboek.setAan(ctx, on); if (on) Logboek.plan(ctx); } }
    /** Precies wat er de volgende keer gaat (opgeschoond). */
    @JavascriptInterface public String logboekVoorbeeld() { return a.isSolo() ? "" : Logboek.voorbeeld(ctx); }
    /** Nu versturen; de uitkomst komt via onLogboek("" of de reden). */
    @JavascriptInterface public void logboekNu() {
        if (a.isSolo()) { a.js("onLogboek", JSONObject.quote("Kan alleen vanuit de gewone app")); return; }
        new Thread(App.veilig(() -> {
            boolean leeg = Logboek.aan(ctx) && Logboek.voorbeeld(ctx).isEmpty();
            String r = Logboek.stuur(ctx);
            a.js("onLogboek", JSONObject.quote(r.isEmpty() && leeg ? "Niets nieuws om te versturen" : r));
        }, () -> a.js("onLogboek", JSONObject.quote("Versturen lukte niet"))), "logboek-nu").start();
    }

    @JavascriptInterface public void crashClear() {
        App.file(ctx).delete();
        Statistiek.prefs(ctx).edit().remove("logTot").apply(); // het foutlogboek begint opnieuw: wat erna komt is allemaal nieuw
        ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).edit().remove("new").apply();
    }

    /** True als de app sinds de vorige keer is vastgelopen (één keer melden). */
    @JavascriptInterface public boolean crashNew() {
        boolean n = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).getBoolean("new", false);
        if (n) ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).edit().remove("new").apply();
        return n;
    }

    /** Fout in de interface (window.onerror) vastleggen. */
    @JavascriptInterface public void logJs(String msg) {
        if (msg != null) App.log(ctx, "JS", msg.length() > 2000 ? msg.substring(0, 2000) : msg);
    }
}
