package nl.rene.tools;

import nl.rene.kern.Diagnose;
import nl.rene.kern.Doorwerken;
import nl.rene.kern.Regio;
import nl.rene.kern.Taal;
import nl.rene.kern.Voortgang;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/** Brugfuncties voor Facturen ophalen. */
public class FacturenBridge extends BrugDeel {

    FacturenBridge(MainActivity act) { super(act); }

    private static final int REQ_FACT_TREE = 46, REQ_GOOGLE_ACC = 49, REQ_FACT_PDF = 50;
    /** Bij "Factuur toevoegen": voor welke leverancier (id of eigen naam). */
    private String factLevId = "", factLevNaam = "";

    /** Een PDF kiezen om zelf aan het dossier van Facturen toe te voegen. */
    private void kiesFactuurPdf(String levId, String levNaam) {
        factLevId = levId == null ? "" : levId; factLevNaam = levNaam == null ? "" : levNaam;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf");
        try { a.startActivityForResult(i, REQ_FACT_PDF); }
        catch (ActivityNotFoundException e) { a.js("onFacturenToegevoegd", "{\"error\":\"Bestanden kiezen lukt niet op deze telefoon\"}"); }
    }
    /** Welke rechten (gmail, drive, gmailsend, gmailconcept) bij het kiezen van het Google-account op de telefoon. */
    private String googleRechten = "";

    /** Google koppelen met een account op de telefoon: eerst kiezen, dan vraagt Android toestemming. */
    private void kiesGoogleAccount(String rechten) {
        googleRechten = rechten;
        Facturen.prefs(a).edit().putString("gdRechtenKeuze", rechten).apply(); // ook als Android de app intussen stopt
        try { a.startActivityForResult(FacturenGoogleToestel.kiesIntent(), REQ_GOOGLE_ACC); }
        catch (Exception e) { a.js("onFacturenDrive", "{\"error\":\"Accounts kiezen lukt niet op deze telefoon\"}"); }
    }
    /** Een map op de telefoon kiezen voor Facturen (begint in Documenten). */
    private void pickFacturenFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"));
        try { a.startActivityForResult(i, REQ_FACT_TREE); }
        catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Mappenkiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
    }

    private static long indelenT, omzettenT, namenT;

    /** Alles voor het scherm: leveranciers (zonder wachtwoorden), toestand, Eigen Cloud, sjablonen. */
    @JavascriptInterface public String facturenState() {
        try {
            JSONArray l = Facturen.leveranciers(ctx);
            JSONObject all = Facturen.toestand(ctx), dossier = FacturenDossier.alle(ctx);
            java.util.Map<String, JSONObject> per = FacturenDossier.perLeverancier(dossier); // {maanden, facturen, laatste}
            java.util.Map<String, Integer> inApp = Facturen.aantallen(dossier); // documenten in de app (kluis of nog leesbaar), per leverancier
            java.text.SimpleDateFormat ym = new java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US);
            ym.setTimeZone(Regio.zone(ctx)); // per maand in de app-zone
            JSONArray out = new JSONArray();
            if (l != null) for (int i = 0; i < l.length(); i++) {
                JSONObject o = new JSONObject(l.getJSONObject(i).toString());
                String id = o.optString("id");
                JSONObject t = all.optJSONObject(id);
                if (t == null) t = new JSONObject();
                // Per maand: hoeveel facturen, op factuurdatum (bijlagen tellen niet apart); zonder dossier op de dag van ophalen
                JSONObject vw = t.optJSONObject("verwerkt"), pl = per.get(id);
                JSONObject maanden = pl == null ? new JSONObject() : pl.getJSONObject("maanden");
                if (maanden.length() == 0 && vw != null && !"mail".equals(o.optString("soort"))) for (java.util.Iterator<String> it = vw.keys(); it.hasNext(); ) {
                    JSONObject r = vw.optJSONObject(it.next());
                    if (r == null || r.optLong("t") == 0 || r.optBoolean("buiten")) continue; // buiten de periode: niet binnengekomen
                    String m = ym.format(new java.util.Date(r.optLong("t")));
                    maanden.put(m, maanden.optInt(m) + 1);
                }
                t.remove("verwerkt");
                long nu = System.currentTimeMillis();
                long volgende = Planning.gepland(o, nu, true, Regio.zone(ctx)), vorige = Planning.gepland(o, nu, false, Regio.zone(ctx));
                o.put("maanden", maanden).put("volgende", volgende == Long.MAX_VALUE ? 0 : volgende).put("vorige", vorige == Long.MIN_VALUE ? 0 : vorige);
                o.put("toestand", t).put("heeftWachtwoord", Facturen.heeftGeheim(ctx, "lev_" + id))
                        .put("aantal", inApp.containsKey(id) ? inApp.get(id) : 0).put("facturen", pl == null ? 0 : pl.optInt("facturen"))
                        .put("heelPeriode", Facturen.heelPeriode(o, t, nu, Regio.zone(ctx)));
                if (pl != null) o.put("laatste", pl.optLong("laatste"));
                out.put(o);
            }
            SharedPreferences p = Facturen.prefs(ctx);
            FacturenRun r = FacturenRun.LOPEND.get();
            long nuT = System.currentTimeMillis();
            boolean indelen = FacturenIndeling.nodig(ctx) && r == null && !FacturenIndeling.BEZIG.get() && nuT - indelenT > 600_000L; // het scherm vraagt elke seconde
            if (indelen) indelenT = nuT;
            if (indelen) new Thread(Doorwerken.door("facturen-indelen", () -> { // eenmalig: de facturen uit de mail per leverancier (meldt zich via onFacturenIngedeeld)
                try {
                    JSONObject u = FacturenIndeling.herindelen(ctx);
                    if (u.optInt("aantal") > 0) a.js("onFacturenIngedeeld", u.toString());
                } catch (Throwable ignored) { }
            }), "facturen-indelen").start();
            boolean omzetten = FacturenKluis.nodig(ctx) && !FacturenKluis.BEZIG.get() && nuT - omzettenT > 600_000L;
            boolean namen = FacturenIndeling.namenNodig(ctx) && !indelen && r == null && !FacturenIndeling.BEZIG.get() && nuT - namenT > 600_000L;
            if (namen) { namenT = nuT; new Thread(Doorwerken.door("facturen-namen", () -> FacturenIndeling.namenHerstel(ctx)), "facturen-namen").start(); } // eenmalig: een nummer als naam van een leverancier
            if (omzetten) { omzettenT = nuT; new Thread(Doorwerken.door("facturen-naar-kluis", () -> FacturenKluis.omzetten(ctx)), "facturen-naar-kluis").start(); } // eenmalig: oude, leesbare facturen versleuteld in de kluis
            JSONObject eigen = FacturenHerken.eigen(ctx);
            return new JSONObject().put("leveranciers", out).put("onleesbaar", l == null)
                    .put("indelen", indelen || FacturenIndeling.BEZIG.get())
                    .put("herkennen", new JSONObject().put("nummers", eigen.optJSONArray("nummers") == null ? new JSONArray() : eigen.optJSONArray("nummers"))
                            .put("adressen", eigen.optJSONArray("adressen") == null ? new JSONArray() : eigen.optJSONArray("adressen")))
                    .put("pdfTekst", PdfDoc.canText())
                    .put("bezig", r == null ? "" : r.id).put("voortgang", r == null ? "" : r.voortgang).put("zichtbaar", r != null && r.zichtbaar)
                    .put("ec", new JSONObject().put("url", p.getString("ecUrl", "")).put("gebruiker", p.getString("ecGebruiker", ""))
                            .put("adres", p.getString("ecAdres", "")).put("heeftWachtwoord", Facturen.heeftGeheim(ctx, "ec")))
                    .put("map", DoelMap.destUri(ctx) != null)
                    .put("lokaal", lokaalNaam())
                    .put("drive", new JSONObject().put("gekoppeld", FacturenDrive.gekoppeld(ctx))
                            .put("rechtDrive", FacturenDrive.heeftRecht(ctx, "drive")).put("rechtGmail", FacturenDrive.heeftRecht(ctx, "gmail")).put("rechtGmailSend", FacturenDrive.heeftRecht(ctx, "gmailsend")).put("rechtGmailConcept", FacturenDrive.heeftRecht(ctx, "gmailconcept")).put("gebruiker", p.getString("gdGebruiker", ""))
                            .put("clientId", p.getString("gdClientId", "")).put("heeftGeheim", Facturen.heeftGeheim(ctx, "gd_secret"))
                            .put("viaToestel", FacturenGoogleToestel.actief(ctx)).put("accountWeg", FacturenGoogleToestel.actief(ctx) && !FacturenGoogleToestel.werkt(ctx)))
                    .put("smtp", new JSONObject().put("host", p.getString("smtpHost", "")).put("poort", p.getInt("smtpPoort", 587))
                            .put("beveiliging", p.getString("smtpBeveiliging", "starttls")).put("gebruiker", p.getString("smtpGebruiker", ""))
                            .put("van", p.getString("smtpVan", "")).put("naam", p.getString("smtpNaam", "")).put("heeftWachtwoord", Facturen.heeftGeheim(ctx, "smtp")))
                    .put("ontvangers", FacturenAanlever.lijst(ctx).length()).put("dossier", dossier.length())
                    .put("sms", ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED)
                    .put("sjablonen", Facturen.sjablonen(ctx)).toString();
        } catch (Exception e) { return "{\"leveranciers\":[],\"sjablonen\":[],\"ec\":{},\"error\":\"Laden lukt niet\"}"; }
    }

    /** Leverancier bewaren; json met de instellingen en eventueel "wachtwoord". Geeft {id} of {error}. */
    @JavascriptInterface public String facturenBewaar(String json) {
        try {
            JSONObject in = new JSONObject(json == null ? "{}" : json);
            String pw = in.optString("wachtwoord", "");
            in.remove("wachtwoord");
            JSONObject was = Facturen.leverancier(ctx, in.optString("id", ""));
            String id = Facturen.bewaar(ctx, in, pw);
            JSONObject nu = Facturen.leverancier(ctx, id);
            if (was != null && nu != null && !was.optString("naam").equals(nu.optString("naam"))) { // andere naam: het dossier en de map in de kluis volgen
                final String oud = was.optString("naam");
                new Thread(Doorwerken.door("facturen-naam", () -> { try { FacturenDossier.levNaam(ctx, id, oud); } catch (Throwable e) { App.log(ctx, "FACTUREN", "naam bijwerken lukte niet (" + e.getClass().getSimpleName() + ")"); } }), "facturen-naam").start();
            }
            Facturen.werkBij(ctx, id, new JSONObject().put("inlogNodig", false)); // Rene paste hem aan: de achtergrond mag het meteen weer proberen
            FacturenJob.schedule(ctx);
            return new JSONObject().put("id", id).toString();
        } catch (Exception e) { return err(e, "Bewaren lukt niet"); }
    }

    @JavascriptInterface public String facturenVerwijder(String id) {
        try {
            FacturenRun r = FacturenRun.LOPEND.get();
            if (r != null && r.id.equals(id)) return "Even wachten: deze leverancier wordt nu opgehaald";
            if (FacturenIndeling.BEZIG.get()) return "De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer";
            Facturen.verwijder(ctx, id);
            FacturenJob.schedule(ctx);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Verwijderen lukt niet" : e.getMessage(); }
    }

    // ----- leveranciers uit de mail -----

    /** Klopt: de nieuwe leverancier uit de mail is goed zo. Geeft "" of een fout. */
    @JavascriptInterface public String facturenLevKlopt(String id) {
        try { FacturenIndeling.klopt(ctx, id == null ? "" : id); return ""; }
        catch (Exception e) { return e.getMessage() == null ? "Lukt niet" : e.getMessage(); }
    }

    /** Samenvoegen (ook "Hoort bij" een website-leverancier): alles van van gaat naar naar. Geeft {aantal} of {error}. */
    @JavascriptInterface public String facturenLevSamen(String van, String naar) {
        try { return new JSONObject().put("aantal", FacturenIndeling.samenvoegen(ctx, van == null ? "" : van, naar == null ? "" : naar)).toString(); }
        catch (Exception e) { return err(e, "Samenvoegen lukt niet"); }
    }

    /** Een leverancier uit de mail overslaan (aan) of terugzetten; ookUitDossier = wat er al is ook weghalen. Geeft {weg}, bij terugzetten {terug} (hoeveel er alsnog komen), of {error}. */
    @JavascriptInterface public String facturenLevOverslaan(String id, boolean aan, boolean ookUitDossier) {
        try { int n = FacturenIndeling.overslaan(ctx, id == null ? "" : id, aan, ookUitDossier); return new JSONObject().put(aan ? "weg" : "terug", n).toString(); }
        catch (Exception e) { return err(e, "Lukt niet"); }
    }

    /** Waarop een afzender te blokkeren is: van een leverancier uit de mail (id) of van één factuur (sha). Geeft {domeinen, adressen, namen} of {error}. */
    @JavascriptInterface public String facturenLevBlokKeuzes(String id, String sha) {
        try { return FacturenIndeling.blokKeuzes(ctx, id == null ? "" : id, sha == null ? "" : sha).toString(); }
        catch (Exception e) { return err(e, "Lukt niet"); }
    }

    /** Verwijderen en blokkeren: soort domein|adres|naam met de waarde. Geeft {weg} (aantal facturen) of {error}. */
    @JavascriptInterface public String facturenLevBlokkeer(String id, String soort, String waarde) {
        try { return new JSONObject().put("weg", FacturenIndeling.verwijderEnBlokkeer(ctx, id == null ? "" : id, soort == null ? "" : soort, waarde)).toString(); }
        catch (Exception e) { return err(e, "Verwijderen lukt niet"); }
    }

    /** Een afzender negeren (Genegeerd); sha = deze factuur ook weghalen (Geen factuur). Geeft {id} of {error}. */
    @JavascriptInterface public String facturenNegeer(String soort, String waarde, String sha) {
        try { return new JSONObject().put("id", FacturenIndeling.negeer(ctx, soort == null ? "" : soort, waarde, sha == null ? "" : sha)).toString(); }
        catch (Exception e) { return err(e, "Negeren lukt niet"); }
    }

    /** Een factuur uit de mail bij een andere leverancier zetten; onthoud = voortaan ook voor deze afzender. Geeft {aantal} of {error}. */
    @JavascriptInterface public String facturenDossierLeverancier(String sha, String levId, boolean onthoud) {
        try { return new JSONObject().put("aantal", FacturenIndeling.verplaats(ctx, sha == null ? "" : sha, levId == null ? "" : levId, onthoud)).toString(); }
        catch (Exception e) { return err(e, "Verplaatsen lukt niet"); }
    }

    /** Je eigen nummers (KvK, btw, IBAN) en mailadressen, die nooit een leverancier aanwijzen: {nummers, adressen}. Geeft "" of een fout. */
    @JavascriptInterface public String facturenHerkennen(String json) {
        try { FacturenHerken.bewaarEigen(ctx, new JSONObject(json == null ? "{}" : json)); return ""; }
        catch (Exception e) { return e.getMessage() == null ? "Bewaren lukt niet" : e.getMessage(); }
    }

    /** Nu ophalen. Meekijken = in beeld (FacturenActivity). Uitkomst via onFacturenKlaar({id, ok, msg, nieuw …}). */
    @JavascriptInterface public String facturenNu(String id, boolean meekijken) {
        if (FacturenRun.LOPEND.get() != null) return "Er worden al facturen opgehaald";
        JSONObject lev = Facturen.leverancier(ctx, id);
        if (lev == null) return "Leverancier niet gevonden";
        if (meekijken && !"mail".equals(lev.optString("soort")) && !Facturen.uitMail(lev)) { // facturen uit de mail: niets om naar te kijken
            a.h.post(() -> {
                try { a.startActivity(new Intent(a, FacturenActivity.class).putExtra("id", id)); }
                catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Openen lukt niet"), Toast.LENGTH_SHORT).show(); }
            });
            return "";
        }
        a.h.post(() -> {
            String e = FacturenRun.begin(ctx, id, null, r -> a.js("onFacturenKlaar", r.toString()));
            if (!e.isEmpty()) a.js("onFacturenKlaar", "{\"id\":" + JSONObject.quote(id) + ",\"ok\":false,\"msg\":" + JSONObject.quote(e) + "}");
        });
        return "";
    }

    /**
     * Alles van de gekozen periode (opnieuw) ophalen: de app begint weer bij het begin van de periode (mail: vanaf die datum;
     * website: ook de facturen die eerder buiten de periode vielen). Wat al binnen is, komt niet dubbel.
     */
    @JavascriptInterface public String facturenOpnieuw(String id) {
        try {
            if (Facturen.leverancier(ctx, id) == null) return "Leverancier niet gevonden";
            if (FacturenRun.LOPEND.get() != null) return "Er worden al facturen opgehaald; probeer het straks nog een keer";
            synchronized (Facturen.LOCK) {
                JSONObject t = Facturen.toestand(ctx, id), vw = t.optJSONObject("verwerkt");
                if (vw != null) for (java.util.Iterator<String> it = vw.keys(); it.hasNext(); ) { JSONObject r = vw.optJSONObject(it.next()); if (r != null && r.optBoolean("buiten")) it.remove(); }
                Facturen.werkBij(ctx, id, new JSONObject().put("lastOk", 0).put("mailSinds", 0).put("mailMeer", false).put("heelPogingen", 0).put("verwerkt", vw == null ? new JSONObject() : vw));
            }
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Lukt niet" : e.getMessage(); }
    }

    /** Alleen wat er nu gebeurt (het scherm vraagt dit elke seconde; de rest via facturenState): {bezig, voortgang, zichtbaar, indelen}. */
    @JavascriptInterface public String facturenBezig() {
        try {
            FacturenRun r = FacturenRun.LOPEND.get();
            return new JSONObject().put("bezig", r == null ? "" : r.id).put("voortgang", r == null ? "" : r.voortgang).put("zichtbaar", r != null && r.zichtbaar)
                    .put("indelen", FacturenIndeling.BEZIG.get()).toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void facturenStop() { FacturenRun r = FacturenRun.LOPEND.get(); if (r != null) r.stoppen(); }

    /** Facturen in de app van één leverancier: [{naam, t, grootte}]. */
    @JavascriptInterface public String facturenLijst(String id) {
        try { return Facturen.bestanden(FacturenDossier.alle(ctx), id).toString(); } catch (Exception e) { return "[]"; }
    }

    /** Een factuur openen in de eigen PDF-viewer (via een kopie in de viewer-map). */
    @JavascriptInterface public void facturenOpen(String id, String naam) {
        try {
            File f = Facturen.bestand(ctx, id, naam);
            File d = new File(PdfTools.dir(ctx, PdfViewActivity.DIR), "facturen");
            if (!d.isDirectory() && !d.mkdirs()) throw new Exception("map");
            File[] oud = d.listFiles();
            if (oud != null) for (File x : oud) x.delete();
            File kopie = new File(d, f.getName());
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream o = new java.io.FileOutputStream(kopie)) {
                byte[] b = new byte[32768]; int n; while ((n = in.read(b)) != -1) o.write(b, 0, n);
            }
            Intent v = new Intent(ctx, PdfViewActivity.class).setData(PdfProvider.uri(kopie)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.h.post(() -> { try { a.startActivity(v); } catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Openen lukt niet"), Toast.LENGTH_SHORT).show(); } });
        } catch (Exception e) { a.h.post(() -> Toast.makeText(a, Taal.tx(a, "Factuur niet gevonden"), Toast.LENGTH_SHORT).show()); }
    }

    /** Eigen Cloud koppelen: {url, gebruiker, adres, wachtwoord (leeg = ongewijzigd)}. Geeft "" of een fout. */
    @JavascriptInterface public String facturenEc(String json) {
        try {
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            String url = o.optString("url", "").trim().replaceAll("/+$", ""), user = o.optString("gebruiker", "").trim(), adres = o.optString("adres", "").trim();
            if (url.isEmpty() && user.isEmpty()) {
                Facturen.prefs(ctx).edit().remove("ecUrl").remove("ecGebruiker").remove("ecAdres").apply();
                Facturen.geheim(ctx).edit().remove("ec").apply();
                return "";
            }
            if (!url.matches("(?i)https://[^\\s/?#]+[^\\s]*")) return "Het adres van Eigen Cloud moet beginnen met https://";
            if (user.isEmpty() || user.length() > 320) return "Vul je gebruikersnaam of mailadres in";
            if (adres.length() > 320 || (!adres.isEmpty() && !adres.matches("[^\\s@]+@[^\\s@]+"))) return "Het mailadres voor de facturen klopt niet";
            Facturen.prefs(ctx).edit().putString("ecUrl", url).putString("ecGebruiker", user).putString("ecAdres", adres).apply();
            String pw = o.optString("wachtwoord", "");
            if (!pw.isEmpty()) Facturen.zetGeheim(ctx, "ec", pw);
            FacturenJob.schedule(ctx);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Bewaren lukt niet" : e.getMessage(); }
    }

    /** Koppeling testen; antwoord via onFacturenEcTest({ok} of {error}). */
    @JavascriptInterface public void facturenEcTest() {
        new Thread(() -> {
            String r;
            try { Facturen.testEigenCloud(ctx); r = "{\"ok\":true}"; }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(WebHaal.kort(e)) + "}"; }
            a.js("onFacturenEcTest", r);
        }, "facturen-ec-test").start();
    }

    /** De gekozen map op de telefoon, leesbaar ("Documents/Facturen"), of "" (geen) of "!" (geen toegang meer). */
    private String lokaalNaam() {
        android.net.Uri u = Facturen.lokaleMap(ctx);
        if (u == null) return "";
        if (!DoelMap.hasGrant(ctx.getContentResolver(), u)) return "!";
        try {
            String id = android.provider.DocumentsContract.getTreeDocumentId(u);
            int i = id.indexOf(':');
            String rel = i < 0 ? id : id.substring(i + 1), vol = i < 0 ? "" : id.substring(0, i);
            return ("primary".equals(vol) ? "" : vol + ": ") + (rel.isEmpty() ? "hoofdmap" : rel);
        } catch (Exception e) { return "gekozen map"; }
    }

    /** Map op de telefoon kiezen; antwoord via onFacturenMap("" of fout of "geen"). */
    @JavascriptInterface public void facturenKiesMap() { a.h.post(this::pickFacturenFolder); }

    @JavascriptInterface public void facturenMapLos() {
        android.net.Uri u = Facturen.lokaleMap(ctx);
        Facturen.prefs(ctx).edit().remove("lokaal").apply();
        Facturen.laatMapLos(ctx, u);
    }

    /** Google Drive koppelen: opent de inlogpagina van Google in de browser. Antwoord via onFacturenDrive({error|naam}). */
    /** rechten: "drive", "gmail" of "drive,gmail". */
    @JavascriptInterface public String facturenDriveKoppel(String clientId, String geheim, String rechten) {
        try {
            if (rechten == null || (!rechten.contains("drive") && !rechten.contains("gmail"))) return "Kies waarvoor Tools Google mag gebruiken (Drive en/of Gmail)";
            String url = FacturenDrive.start(ctx, clientId, geheim, rechten, (err, naam) -> {
                try { a.js("onFacturenDrive", (err != null ? new JSONObject().put("error", err) : new JSONObject().put("naam", naam)).toString()); } catch (Exception ignored) { }
            });
            a.h.post(() -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (Exception e) { a.js("onFacturenDrive", "{\"error\":\"Geen browser gevonden\"}"); } });
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Koppelen lukt niet" : e.getMessage(); }
    }

    /** Google koppelen met het Google-account op deze telefoon (geen browser). Antwoord via onFacturenDrive({error|naam}). */
    @JavascriptInterface public String facturenGoogleToestel(String rechten) {
        if (rechten == null || (!rechten.contains("drive") && !rechten.contains("gmail"))) return "Kies waarvoor Tools Google mag gebruiken (Drive en/of Gmail)";
        a.h.post(() -> kiesGoogleAccount(rechten));
        return "";
    }

    /** Pakketnaam en SHA-1 van deze app, voor de Android-client in het Google-project: {pakket, sha1}. */
    @JavascriptInterface public String facturenAppSleutel() {
        try { return new JSONObject().put("pakket", ctx.getPackageName()).put("sha1", FacturenGoogleToestel.sha1(ctx)).toString(); }
        catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void facturenDriveLos() { FacturenDrive.ontkoppel(ctx); }

    // ================= dossier =================

    /** Het dossier: {items: [stuk], ontvangers: [{id, naam}]}, nieuwste eerst. */
    @JavascriptInterface public String facturenDossier() {
        try {
            JSONArray o = new JSONArray(), l = FacturenAanlever.lijst(ctx);
            for (int i = 0; i < l.length(); i++) o.put(new JSONObject().put("id", l.getJSONObject(i).optString("id")).put("naam", l.getJSONObject(i).optString("naam")));
            JSONArray items = FacturenDossier.lijst(ctx);
            int teLezen = 0;
            for (int i = 0; PdfDoc.canText() && i < items.length(); i++) if (FacturenDossier.opnieuwLezen(items.getJSONObject(i))) teLezen++;
            return new JSONObject().put("items", items).put("ontvangers", o).put("pdfTekst", PdfDoc.canText()).put("teLezen", teLezen).put("bezigMetLezen", HERKEN.get()).toString();
        } catch (Exception e) { return "{\"items\":[],\"ontvangers\":[]}"; }
    }

    /** Ontbrekende gegevens opnieuw uit de PDF's lezen (op de achtergrond); antwoord via onFacturenHerkend({aantal} of {error}). */
    private static final java.util.concurrent.atomic.AtomicBoolean HERKEN = FacturenDossier.LEZEN;

    @JavascriptInterface public void facturenDossierHerken() { herken(false); }

    /**
     * Alles opnieuw controleren (knop in het dossier, wens van Rene 11-12-2026): elke factuur opnieuw lezen en de gegevens
     * verbeteren, behalve wat Rene zelf invulde. Antwoord via onFacturenHerkend({aantal, alles: true} of {error}).
     */
    @JavascriptInterface public void facturenDossierControleer() { herken(true); }

    private void herken(boolean alles) {
        if (!HERKEN.compareAndSet(false, true)) { // loopt al: die meldt zich straks; de knop krijgt wel een antwoord
            a.js("onFacturenHerkend", alles ? "{\"alles\":true,\"error\":" + JSONObject.quote("Er worden nu al facturen gelezen; probeer het straks nog een keer") + "}" : "{\"bezig\":true}");
            return;
        }
        new Thread(Doorwerken.door("facturen-herken", () -> {
            String r;
            try { r = new JSONObject().put("aantal", PdfDoc.canText() ? FacturenDossier.herkenAlle(ctx, false, alles) : 0).put("pdfTekst", PdfDoc.canText()).put("alles", alles).toString(); }
            catch (Throwable e) { r = "{\"alles\":" + alles + ",\"error\":" + JSONObject.quote(WebHaal.kort(e)) + "}"; }
            HERKEN.set(false);
            try { a.js("onFacturenHerkend", r); } catch (Throwable ignored) { }
        }), "facturen-herken").start();
    }

    /** De tekst uit de PDF van een factuur (om de herkenning te controleren): {tekst} of {error}. Blijft op de telefoon. */
    @JavascriptInterface public String facturenDossierTekst(String sha) {
        try {
            if (!PdfDoc.canText()) return "{\"error\":\"Tekst uit een PDF lezen kan pas vanaf Android 15\"}";
            JSONObject s = FacturenDossier.alle(ctx).optJSONObject(sha == null ? "" : sha);
            try (FacturenKluis.Stuk st = s == null ? null : FacturenKluis.open(ctx, s)) { // even leesbaar in de cache, daarna weer weg
                if (st == null) return "{\"error\":\"De factuur staat niet (meer) in de app\"}";
                return new JSONObject().put("tekst", FacturenDossier.tekst(st.f)).toString();
            }
        } catch (Throwable e) { return "{\"error\":\"Lezen lukt niet\"}"; }
    }

    /** Zelf een PDF aan het dossier toevoegen: kiest een bestand; antwoord via onFacturenToegevoegd({sha} of {error}). */
    @JavascriptInterface public void facturenDossierToevoegen(String levId, String levNaam) { a.h.post(() -> kiesFactuurPdf(levId, levNaam)); }

    /** Een factuur uit het dossier weghalen (opnieuw = de leverancier mag hem weer ophalen). Geeft "" of een fout. */
    @JavascriptInterface public String facturenDossierWeg(String sha, boolean opnieuw) {
        try {
            if (FacturenIndeling.BEZIG.get()) return "De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer";
            FacturenDossier.verwijder(ctx, sha, opnieuw); return "";
        } catch (Exception e) { return e.getMessage() == null ? "Weghalen lukt niet" : e.getMessage(); }
    }

    /** Echt alles weghalen, ook de opgeslagen kopieën; antwoord via onFacturenAllesWeg({aantal, weg, mislukt, mail} of {error}). */
    @JavascriptInterface public void facturenDossierAllesWeg() {
        new Thread(Doorwerken.door("facturen-alles-weg", () -> {
            String r;
            try { r = FacturenDossier.allesWeg(ctx).toString(); }
            catch (Throwable e) { r = err(e instanceof Exception ? (Exception) e : new Exception(e), "Weghalen lukt niet"); }
            App.plannen(() -> FacturenJob.schedule(ctx));
            a.js("onFacturenAllesWeg", r);
        }), "facturen-alles-weg").start();
    }

    /** Het hele dossier leegmaken (opnieuw beginnen). Geeft {aantal} of {error}. */
    @JavascriptInterface public String facturenDossierReset() {
        try { if (FacturenDossier.WEGHALEN.get()) throw new Exception("Er wordt al weggehaald; even wachten");
            int n = FacturenDossier.reset(ctx); App.plannen(() -> FacturenJob.schedule(ctx)); return new JSONObject().put("aantal", n).toString(); }
        catch (Exception e) { return err(e, "Leegmaken lukt niet"); }
    }

    /** Factuurgegevens aanpassen: {nummer, datum, bedrag, btw, categorie, notitie}. Geeft "" of een fout. */
    @JavascriptInterface public String facturenDossierMeta(String sha, String json) {
        try {
            JSONObject oud = FacturenDossier.meta(ctx, sha, new JSONObject(json == null ? "{}" : json));
            JSONObject s = FacturenDossier.alle(ctx).optJSONObject(sha);
            JSONObject nieuw = s == null ? null : s.optJSONObject("meta");
            // Leren van de correctie (leest de PDF): op een eigen draad, de interface wacht er niet op
            if (nieuw != null && !Bonnetjes.isBon(s)) new Thread(App.veilig(() -> FacturenLeren.naCorrectie(ctx, sha, oud, nieuw)), "facturen-leren").start();
            return "";
        }
        catch (Exception e) { return e.getMessage() == null ? "Bewaren lukt niet" : e.getMessage(); }
    }

    /** Rene: dit document is geen factuur (uit het dossier, en Tools onthoudt het voor deze soort bijlage). Geeft "" of een fout. */
    @JavascriptInterface public String facturenDossierGeenFactuur(String sha) {
        try {
            if (FacturenIndeling.BEZIG.get()) return "De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer";
            if (FacturenDossier.WEGHALEN.get()) return "Het dossier wordt nu leeggemaakt; probeer het straks nog een keer";
            FacturenLeren.geenFactuur(ctx, sha == null ? "" : sha);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Lukt niet" : e.getMessage(); }
    }

    /** Bijlagen uit de mail die Tools oversloeg omdat ze geen factuur leken: {lijst: [{sha, afzender, onderwerp, bijlage, maildatum, t}]}. */
    @JavascriptInterface public String facturenGeenFactuur() {
        try {
            JSONArray a = FacturenLeren.overgeslagen(ctx).optJSONArray("lijst"), o = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x != null) o.put(new JSONObject().put("sha", x.optString("sha")).put("afzender", x.optString("afzender")).put("onderwerp", x.optString("onderwerp"))
                        .put("bijlage", x.optString("bijlage")).put("maildatum", x.optLong("maildatum")).put("t", x.optLong("t")));
            }
            return new JSONObject().put("lijst", o).toString();
        } catch (Exception e) { return "{\"lijst\":[]}"; }
    }

    /** Een overgeslagen bijlage: toch = toch een factuur (de volgende keer opnieuw ophalen), anders uit de lijst halen. Geeft "" of een fout. */
    @JavascriptInterface public String facturenGeenFactuurKeuze(String sha, boolean toch) {
        try {
            if (toch) { FacturenLeren.tochFactuur(ctx, sha == null ? "" : sha); App.plannen(() -> FacturenJob.schedule(ctx)); }
            else FacturenLeren.overgeslagenWeg(ctx, sha == null ? "" : sha);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Lukt niet" : e.getMessage(); }
    }

    /** Opnieuw aanleveren aan deze ontvanger (de volgende keer, of met Nu versturen). */
    @JavascriptInterface public String facturenDossierOpnieuw(String sha, String ontvanger) {
        try { FacturenDossier.vergeet(ctx, sha, ontvanger); App.plannen(() -> FacturenJob.schedule(ctx)); return ""; }
        catch (Exception e) { return e.getMessage() == null ? "Lukt niet" : e.getMessage(); }
    }

    /** Het dossier als CSV in de map op de telefoon of de backup-map; antwoord via onFacturenCsv({waar} of {error}). */
    @JavascriptInterface public void facturenDossierCsv() {
        new Thread(Doorwerken.door("facturen-csv", () -> {
            String r;
            try { r = new JSONObject().put("waar", FacturenDossier.exporteer(ctx)).toString(); }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(WebHaal.kort(e)) + "}"; }
            a.js("onFacturenCsv", r);
        }), "facturen-csv").start();
    }

    // ================= aanleveren =================

    /** Ontvangers (accountant, boekhouder) met wat er open staat, de kanalen en manieren van versturen, en het logboek. */
    @JavascriptInterface public String facturenOntvangers() {
        try {
            JSONArray kan = new JSONArray(), via = new JSONArray();
            for (java.util.Map.Entry<String, FacturenAanlever.Kanaal> k : FacturenAanlever.KANALEN.entrySet()) kan.put(new JSONObject().put("id", k.getKey()).put("naam", k.getValue().naam()));
            for (java.util.Map.Entry<String, FacturenEmail.Verzender> v : FacturenEmail.VERZENDERS.entrySet())
                via.put(new JSONObject().put("id", v.getKey()).put("naam", v.getValue().naam()).put("mist", v.getValue().klaar(ctx)).put("van", v.getValue().van(ctx)));
            return new JSONObject().put("lijst", FacturenAanlever.overzicht(ctx)).put("kanalen", kan).put("via", via)
                    .put("log", FacturenAanlever.data(ctx).optJSONArray("log")).put("bezig", FacturenAanlever.BEZIG.get())
                    .put("voortgang", FacturenAanlever.voortgang).toString();
        } catch (Exception e) { return "{\"lijst\":[],\"kanalen\":[],\"via\":[],\"log\":[],\"error\":\"Laden lukt niet\"}"; }
    }

    /** Ontvanger bewaren. Geeft {id} of {error}. */
    @JavascriptInterface public String facturenOntvangerBewaar(String json) {
        try {
            String id = FacturenAanlever.bewaar(ctx, new JSONObject(json == null ? "{}" : json));
            App.plannen(() -> FacturenJob.schedule(ctx));
            return new JSONObject().put("id", id).toString();
        } catch (Exception e) { return err(e, "Bewaren lukt niet"); }
    }

    @JavascriptInterface public String facturenOntvangerWeg(String id) {
        try { FacturenAanlever.verwijder(ctx, id); App.plannen(() -> FacturenJob.schedule(ctx)); return ""; }
        catch (Exception e) { return e.getMessage() == null ? "Verwijderen lukt niet" : e.getMessage(); }
    }

    /** Nu aanleveren (of een proef naar jezelf). Antwoord via onFacturenAanlever({id, ok, msg, aantal}). */
    @JavascriptInterface public String facturenAanleveren(String id, boolean proef) {
        if (FacturenAanlever.BEZIG.get()) return "Er wordt al aangeleverd; even wachten";
        new Thread(Doorwerken.door("facturen-aanleveren", () -> {
            try {
                JSONObject r = FacturenAanlever.stuurNu(ctx, id, proef, false);
                a.js("onFacturenAanlever", r.toString());
                App.plannen(() -> FacturenJob.schedule(ctx));
            } catch (Throwable ignored) { }
        }), "facturen-aanleveren").start();
        return "";
    }

    /** Eigen mailserver (SMTP): {host, poort, beveiliging, gebruiker, van, naam, wachtwoord (leeg = ongewijzigd)}. Leeg = loskoppelen. */
    @JavascriptInterface public String facturenSmtp(String json) {
        try {
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            String host = o.optString("host", "").trim(), van = o.optString("van", "").trim(), user = o.optString("gebruiker", "").trim(), naam = o.optString("naam", "").trim();
            if (host.isEmpty() && van.isEmpty()) {
                Facturen.prefs(ctx).edit().remove("smtpHost").remove("smtpPoort").remove("smtpBeveiliging").remove("smtpGebruiker").remove("smtpVan").remove("smtpNaam").apply();
                Facturen.geheim(ctx).edit().remove("smtp").apply();
                return "";
            }
            int poort = o.optInt("poort", 587);
            String bev = o.optString("beveiliging", "starttls");
            FacturenSmtp.controleer(host, poort, bev);
            if (!van.matches(FacturenEmail.ADRES) || van.length() > 254) return "Vul je eigen mailadres in (de afzender)";
            if (user.length() > 320 || naam.length() > 80 || naam.matches("(?s).*[\\r\\n\"<>].*")) return "Gebruikersnaam of naam klopt niet";
            Facturen.prefs(ctx).edit().putString("smtpHost", host).putInt("smtpPoort", poort).putString("smtpBeveiliging", bev)
                    .putString("smtpGebruiker", user).putString("smtpVan", van.toLowerCase(java.util.Locale.ROOT)).putString("smtpNaam", naam).apply();
            String pw = o.optString("wachtwoord", "");
            if (!pw.isEmpty()) Facturen.zetGeheim(ctx, "smtp", pw);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Bewaren lukt niet" : e.getMessage(); }
    }

    /** Mailserver testen (verbinden en inloggen, niets versturen); antwoord via onFacturenSmtpTest({ok} of {error}). */
    @JavascriptInterface public void facturenSmtpTest() {
        new Thread(() -> {
            String r;
            try {
                SharedPreferences p = Facturen.prefs(ctx);
                if (p.getString("smtpHost", "").isEmpty()) throw new Exception("Stel eerst de mailserver in");
                FacturenSmtp.stuur(p.getString("smtpHost", ""), p.getInt("smtpPoort", 587), p.getString("smtpBeveiliging", "starttls"),
                        p.getString("smtpGebruiker", ""), Facturen.geheim(ctx, "smtp"), p.getString("smtpVan", ""), new java.util.ArrayList<String>(), null);
                r = "{\"ok\":true}";
            } catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(WebHaal.kort(e)) + "}"; }
            a.js("onFacturenSmtpTest", r);
        }, "facturen-smtp-test").start();
    }

    // ================= bonnetjes =================

    static final int REQ_BON_CAM = 91, REQ_BON_IMPORT = 92;
    private static final java.util.concurrent.atomic.AtomicBoolean BON_BEZIG = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static String bonWacht; private static int bonWachtNr; // een leesvraag die binnenkwam terwijl er al gelezen werd (onder BON_BEZIG)

    /** De camera voor een bonnetje (in de interface). Antwoord via onFacturenBonCamera(true|false). */
    @JavascriptInterface public void facturenBonCamera() {
        a.h.post(() -> {
            if (ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) { a.camAllowed = true; a.js("onFacturenBonCamera", "true"); return; }
            a.requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_BON_CAM);
        });
    }

    @JavascriptInterface public void facturenBonCameraDone() { a.camAllowed = false; }

    /** Opnieuw beginnen: de foto's van het bonnetje uit het geheugen. */
    @JavascriptInterface public void facturenBonWis() { Bonnetjes.wis(); }

    /** Een rechtgezette foto (data:image/jpeg;base64,…) van het bonnetje erbij, in het geheugen. "" of de reden. */
    @JavascriptInterface public String facturenBonPagina(String dataUrl) {
        final String kop = "data:image/jpeg;base64,";
        if (dataUrl == null || !dataUrl.startsWith(kop) || dataUrl.length() > KluisScan.MAX_BYTES * 4L / 3 + 100) return Taal.tx(ctx, Taal.T("Deze foto is niet te lezen"));
        try {
            String f = Bonnetjes.voegToe(android.util.Base64.decode(dataUrl.substring(kop.length()), android.util.Base64.DEFAULT));
            return f.isEmpty() ? "" : Taal.tx(ctx, f);
        } catch (Throwable e) { return Taal.tx(ctx, Taal.T("Deze foto is niet te lezen")); }
    }

    /** Foto's en PDF's kiezen (meer tegelijk). Antwoord via onFacturenBonImport({items: [{token, soort}], fouten} of {error}). */
    @JavascriptInterface public void facturenBonImport() {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/pdf"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try { a.startActivityForResult(i, REQ_BON_IMPORT); }
            catch (Exception e) { a.js("onFacturenBonImport", "{\"error\":" + JSONObject.quote(Taal.tx(ctx, Taal.T("Bestanden kiezen lukt niet op deze telefoon"))) + "}"); }
        });
    }

    /** De gekozen bestanden in de werkmap (cache) zetten; elk krijgt een token. Vanuit MainActivity.onActivityResult. */
    static void bonGekozen(MainActivity a, java.util.List<android.net.Uri> uris) {
        if (uris == null || uris.isEmpty()) { a.js("onFacturenBonImport", "{\"error\":\"\"}"); return; }
        final android.content.Context ctx = a.getApplicationContext();
        new Thread(Doorwerken.door("bonnetjes-import", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "bonnetjes", Math.min(uris.size(), Bonnetjes.MAX_IMPORT))) {
                JSONArray items = new JSONArray();
                int fouten = 0, n = 0;
                for (android.net.Uri u : uris) {
                    if (n++ >= Bonnetjes.MAX_IMPORT) { fouten++; continue; }
                    try {
                        byte[] b;
                        try (java.io.InputStream in = v.open(a, u)) { b = Begrensd.lees(in, Bonnetjes.MAX_BESTAND); }
                        boolean pdf = Facturen.isPdf(b);
                        String token = Long.toHexString(new java.security.SecureRandom().nextLong() & Long.MAX_VALUE) + Long.toHexString(System.nanoTime());
                        File f = new File(Bonnetjes.werkMap(ctx), token + (pdf ? ".pdf" : ".img"));
                        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(b); }
                        if (!pdf && PdfDoc.soort(f) == null) { f.delete(); fouten++; continue; } // geen foto die de app kan lezen
                        items.put(new JSONObject().put("token", token).put("soort", pdf ? "pdf" : "foto"));
                    } catch (Throwable e) { fouten++; }
                }
                r = new JSONObject().put("items", items).put("fouten", fouten).toString();
                App.log(ctx, "BONNETJES", "import: " + items.length() + " bestanden" + (fouten > 0 ? ", " + fouten + " niet te lezen" : "")); // "niet te lezen" alleen als het misging (Logboek.MIS)
            } catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(Taal.tx(ctx, Taal.T("Importeren lukt niet"))) + "}"; }
            a.js("onFacturenBonImport", r);
        }), "bonnetjes-import").start();
    }

    /**
     * Een geïmporteerd bestand als beeld voor het scherm (op een eigen draad): een foto zo groot als nodig om recht te zetten,
     * een PDF de eerste pagina. Antwoord via onFacturenBonBeeld({nr, beeld}); beeld "" als het niet lukt.
     */
    @JavascriptInterface public void facturenBonBeeld(String token, int nr) {
        final File f = Bonnetjes.werkBestand(ctx, token);
        new Thread(Doorwerken.door("bonnetje-openen", () -> {
            String beeld = "";
            android.graphics.Bitmap b = null;
            try {
                if (f != null && f.isFile()) {
                    boolean pdf = f.getName().endsWith(".pdf");
                    b = PdfCompare.render(new PdfCompare.Slot(f, f.getName(), 1, pdf, "", 0), 0, pdf ? 1400 : 3200);
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, o);
                    beeld = "data:image/jpeg;base64," + android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
                }
            } catch (Throwable e) { beeld = ""; }
            finally { if (b != null) b.recycle(); }
            a.js("onFacturenBonBeeld", "{\"nr\":" + nr + ",\"beeld\":" + JSONObject.quote(beeld) + "}");
        }), "bonnetje-openen").start();
    }

    /** Een geïmporteerd bestand weggooien (overgeslagen, of na het bewaren als foto). */
    @JavascriptInterface public void facturenBonWeg(String token) { File f = Bonnetjes.werkBestand(ctx, token); if (f != null) f.delete(); }

    /**
     * Het bonnetje lezen met de tekstherkenning op de telefoon. token = een geïmporteerde PDF, "" = de foto's in het geheugen.
     * Antwoord via onFacturenBonGelezen({nr, winkel, datum, totaal, btw21, btw9, btw0, betaalwijze, categorie, tekst} of {nr, error}).
     */
    @JavascriptInterface public void facturenBonLees(String token, int nr) {
        synchronized (BON_BEZIG) { if (!BON_BEZIG.compareAndSet(false, true)) { bonWacht = token == null ? "" : token; bonWachtNr = nr; return; } } // loopt al: daarna deze (de nieuwste vraag)
        final java.util.List<KluisScan.Pagina> paginas = token == null || token.isEmpty() ? Bonnetjes.paginas() : null;
        final File pdf = paginas == null ? Bonnetjes.werkBestand(ctx, token) : null;
        new Thread(Doorwerken.door("bonnetje-lezen", () -> {
            String r;
            try (Voortgang v = Voortgang.van(a, "bonnetje", 1)) {
                final long tot = android.os.SystemClock.elapsedRealtime() + BetalenBridge.MAX_LEZEN_MS;
                v.tijd("herkennen", BetalenBridge.MAX_LEZEN_MS);
                StringBuilder tekst = new StringBuilder();
                if (paginas != null) {
                    if (paginas.isEmpty()) throw new Bonnetjes.Melding(Taal.T("Maak eerst een foto van het bonnetje"));
                    for (KluisScan.Pagina p : paginas) {
                        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(p.jpeg, 0, p.jpeg.length);
                        if (b == null) continue;
                        try {
                            String t = OcrIndeling.tekst(RijbewijsOcr.pageWoorden(ctx, b, () -> android.os.SystemClock.elapsedRealtime() < tot));
                            if (t.trim().isEmpty()) t = RijbewijsOcr.pageText(ctx, b, () -> android.os.SystemClock.elapsedRealtime() < tot);
                            tekst.append(t).append('\n');
                        } finally { b.recycle(); }
                    }
                } else {
                    if (pdf == null || !pdf.getName().endsWith(".pdf")) throw new Bonnetjes.Melding(Taal.T("Dit bonnetje is er niet meer"));
                    int blz = 1;
                    try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY); android.graphics.pdf.PdfRenderer pr = new android.graphics.pdf.PdfRenderer(fd)) { blz = pr.getPageCount(); }
                    tekst.append(BetalenBridge.leesTekst(ctx, new PdfCompare.Slot(pdf, "bon", Math.min(blz, BetalenBridge.BLZ), true, "", 0), () -> android.os.SystemClock.elapsedRealtime() < tot));
                }
                JSONObject h = Bonnetjes.herken(tekst.toString());
                h.put("nr", nr).put("tekst", !tekst.toString().trim().isEmpty());
                try { Diagnose.leg(ctx, "facturen", "Bonnetje gelezen", "Herkend: " + h + "\n\n--- Tekst ---\n" + tekst); } catch (Throwable ignored) { }
                App.log(ctx, "BONNETJES", "gelezen: " + h.length() + " velden");
                r = h.toString();
            } catch (Throwable e) {
                App.log(ctx, "BONNETJES", "lezen mislukt: " + e.getClass().getSimpleName());
                r = "{\"nr\":" + nr + ",\"error\":" + JSONObject.quote(Taal.tx(ctx, e instanceof Bonnetjes.Melding ? e.getMessage() : Taal.T("Lezen lukt niet. Vul de gegevens zelf in."))) + "}";
            }
            String volgende; int volgendeNr;
            try { a.js("onFacturenBonGelezen", r); }
            finally { synchronized (BON_BEZIG) { BON_BEZIG.set(false); volgende = bonWacht; volgendeNr = bonWachtNr; bonWacht = null; } }
            if (volgende != null) facturenBonLees(volgende, volgendeNr);
        }), "bonnetje-lezen").start();
    }

    /**
     * Het bonnetje bewaren in het dossier en (als een ontvanger bonnetjes meteen wil) meteen naar de boekhouder sturen.
     * token = een geïmporteerde PDF, "" = de foto's in het geheugen (die worden één PDF). Antwoord via onFacturenBon:
     * {nr, sha, aantal, namen, fouten} of {nr, error}.
     */
    @JavascriptInterface public void facturenBonBewaar(String token, String json, int nr) {
        final java.util.List<KluisScan.Pagina> paginas = token == null || token.isEmpty() ? Bonnetjes.paginas() : null;
        final File pdfBestand = paginas == null ? Bonnetjes.werkBestand(ctx, token) : null;
        new Thread(Doorwerken.door("bonnetje-bewaren", () -> {
            String r;
            try {
                if (FacturenDossier.WEGHALEN.get()) throw new Bonnetjes.Melding(Taal.T("Het dossier wordt nu leeggemaakt; probeer het straks nog een keer"));
                JSONObject velden = Bonnetjes.velden(new JSONObject(json == null ? "{}" : json));
                byte[] pdf;
                if (paginas != null) {
                    if (paginas.isEmpty()) throw new Bonnetjes.Melding(Taal.T("Maak eerst een foto van het bonnetje"));
                    pdf = KluisScan.pdf(paginas, "Bon " + velden.optString("winkel"));
                } else {
                    if (pdfBestand == null || !pdfBestand.getName().endsWith(".pdf")) throw new Bonnetjes.Melding(Taal.T("Dit bonnetje is er niet meer"));
                    try (java.io.InputStream in = new java.io.FileInputStream(pdfBestand)) { pdf = Begrensd.lees(in, Bonnetjes.MAX_BESTAND); }
                }
                String sha = FacturenDossier.voegBonToe(ctx, pdf, velden);
                if (paginas != null) Bonnetjes.wis(); else pdfBestand.delete();
                App.log(ctx, "BONNETJES", "bewaard");
                JSONObject uit = FacturenAanlever.bonnenNu(ctx);
                uit.put("nr", nr).put("sha", sha);
                App.plannen(() -> FacturenJob.schedule(ctx)); // wat niet lukte, probeert de taak opnieuw
                r = uit.toString();
            } catch (Throwable e) {
                App.log(ctx, "BONNETJES", "bewaren mislukt: " + e.getClass().getSimpleName());
                r = "{\"nr\":" + nr + ",\"error\":" + JSONObject.quote(Taal.tx(ctx, e instanceof Bonnetjes.Melding ? e.getMessage() : Taal.T("Bewaren lukt niet"))) + "}";
            }
            a.js("onFacturenBon", r);
        }), "bonnetje-bewaren").start();
    }

    /** Welke ontvangers bonnetjes krijgen en wanneer: [{naam, bonnen}], voor op het scherm. */
    @JavascriptInterface public String facturenBonOntvangers() {
        try {
            JSONArray l = FacturenAanlever.lijst(ctx), o = new JSONArray();
            for (int i = 0; i < l.length(); i++) {
                JSONObject x = l.getJSONObject(i);
                o.put(new JSONObject().put("id", x.optString("id")).put("naam", x.optString("naam")).put("bonnen", x.optString("bonnen", "direct")).put("actief", x.optBoolean("actief", true)));
            }
            return o.toString();
        } catch (Exception e) { return "[]"; }
    }

    private static String err(Exception e, String fb) {
        try { return new JSONObject().put("error", e.getMessage() == null ? fb : e.getMessage()).toString(); } catch (Exception x) { return "{\"error\":\"" + fb + "\"}"; }
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req == REQ_BON_IMPORT) {
            bonGekozen(a, alleGekozen(res, data));
            return true;
        }
        if (req == REQ_FACT_PDF) {
            final Uri u = gekozen(res, data);
            if (u == null) { a.js("onFacturenToegevoegd", "{\"error\":\"\"}"); return true; }
            final String levId = factLevId, levNaam = factLevNaam;
            new Thread(Doorwerken.door("facturen-toevoegen", () -> {
                String r;
                try {
                    String naam = "";
                    try (android.database.Cursor cu = ctx.getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (cu != null && cu.moveToFirst()) naam = cu.getString(0);
                        if (naam == null) naam = "";
                    } catch (Exception ignored) { }
                    byte[] b;
                    try (Voortgang v = Voortgang.van(a, "factuur", 1)) {
                        try (java.io.InputStream in = v.open(a, u)) { b = Begrensd.lees(in, Facturen.MAX_PDF); }
                        v.stap("verwerken", 0, 0);
                        r = new JSONObject().put("sha", FacturenDossier.voegToe(a, b, naam, levId, levNaam)).toString();
                    }
                } catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(WebHaal.kort(e)) + "}"; }
                a.js("onFacturenToegevoegd", r);
            }), "facturen-toevoegen").start();
            return true;
        }
        if (req == REQ_GOOGLE_ACC) {
            String naam = res == Activity.RESULT_OK && data != null ? data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME) : null;
            if (naam == null || naam.isEmpty()) { a.js("onFacturenDrive", "{\"error\":\"Geen account gekozen\"}"); return true; }
            FacturenGoogleToestel.koppel(a, naam, googleRechten, (err, wie) -> {
                try { a.js("onFacturenDrive", (err != null ? new JSONObject().put("error", err) : new JSONObject().put("naam", wie)).toString()); } catch (Exception ignored) { }
            });
            return true;
        }
        if (req == REQ_FACT_TREE) {
            String fout = "";
            if (res == Activity.RESULT_OK && data != null && data.getData() != null) {
                try {
                    ctx.getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    Uri oud = Facturen.lokaleMap(a);
                    Facturen.prefs(a).edit().putString("lokaal", data.getData().toString()).apply();
                    if (oud != null && !oud.equals(data.getData())) Facturen.laatMapLos(a, oud);
                } catch (Exception e) { fout = "Deze map kan niet worden gebruikt"; }
            } else fout = "geen";
            a.js("onFacturenMap", JSONObject.quote(fout));
            return true;
        }
        return false;
    }

    @Override int kiezer(String naam) { return "factuur".equals(naam) ? REQ_FACT_PDF : -1; }

    @Override void toestemming(int req, boolean ja) {
        if (req == REQ_BON_CAM) camera("onFacturenBonCamera", ja);
    }
}
