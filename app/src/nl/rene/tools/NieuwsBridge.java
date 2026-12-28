package nl.rene.tools;

import nl.rene.kern.Bijwerken;
import nl.rene.kern.Doorwerken;
import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Nieuws (scherm s-nieuws): de brug naar {@link Nieuws}. Bijwerken en een bron toevoegen gaan over het netwerk en lopen
 * op een eigen thread; het antwoord komt via onNieuws en onNieuwsBron.
 */
public class NieuwsBridge extends BrugDeel {
    NieuwsBridge(MainActivity a) { super(a); }

    /** OPML (abonnementen van Podcasts, bronnen van Nieuws): bestand kiezen om te lezen of een plek om te bewaren. */
    private static final int REQ_OPML_OPEN = 76, REQ_OPML_SAVE = 77;
    private String opmlSoort;
    private byte[] opmlKlaar;
    /** Podcasts: de feeds uit een gelezen OPML-bestand, tot Rene na het aantal zegt of ze erbij moeten (opmlToevoegen). Alleen in het geheugen. */
    private java.util.List<Opml.Regel> opmlRegels;

    private String fout(Throwable e, String standaard) {
        String m = e instanceof WebHaal.Fout || e instanceof NieuwsFeed.GeenFeed ? e.getMessage() : standaard;
        return Taal.tx(ctx, m == null ? standaard : m);
    }

    private String foutJson(Throwable e, String standaard) { return "{\"error\":" + JSONObject.quote(fout(e, standaard)) + "}"; }

    @JavascriptInterface public String nieuwsLijst() {
        try {
            JSONObject o = Nieuws.lijst(Nieuws.dir(ctx), Nieuws.cache(ctx));
            JSONArray bs = o.getJSONArray("bronnen");
            for (int i = 0; i < bs.length(); i++) {
                JSONObject b = bs.getJSONObject(i);
                if (b.has("fout")) b.put("fout", Taal.tx(ctx, b.getString("fout")));
            }
            return o.toString();
        } catch (Throwable e) { return foutJson(e, Taal.T("Nieuws lezen lukt niet")); }
    }

    @JavascriptInterface public String nieuwsArtikel(String id) {
        try { return Nieuws.artikel(Nieuws.dir(ctx), Nieuws.cache(ctx), id).toString(); }
        catch (Throwable e) { return foutJson(e, Taal.T("Dit artikel is niet meer beschikbaar")); }
    }

    /**
     * Bijwerken: alles = ook bronnen die net bijgewerkt zijn; beelden = Rene wil afbeeldingen zien (anders geen artikelpagina's
     * ophalen). Antwoord via onNieuws({ok, totaal, nieuw} of {bezig} of {error}).
     */
    @JavascriptInterface public void nieuwsVerversen(boolean alles, boolean beelden) {
        new Thread(Doorwerken.door("nieuws-bijwerken", () -> {
            String r;
            try { r = Nieuws.ververs(ctx, alles, beelden).toString(); }
            catch (Throwable e) { r = foutJson(e, Taal.T("Bijwerken lukt niet")); }
            a.js("onNieuws", r);
        }), "nieuws-bijwerken").start();
    }

    /** Oudere artikelen uit het archief (bron "" = alle bronnen die aan staan); al = JSON-lijst met id's die er al staan. */
    @JavascriptInterface public String nieuwsOuder(String bron, String al, int n) {
        try {
            java.util.Set<String> ids = new java.util.HashSet<>();
            JSONArray l = new JSONArray(al == null || al.isEmpty() ? "[]" : al);
            for (int i = 0; i < l.length() && i < 20_000; i++) ids.add(l.optString(i));
            return Nieuws.ouder(Nieuws.dir(ctx), Nieuws.cache(ctx), bron, ids, n).toString();
        }
        catch (Throwable e) { return foutJson(e, Taal.T("Nieuws lezen lukt niet")); }
    }

    /** Verder terug in de sitemap van een bron. Antwoord via onNieuwsOuder({erbij} of {error}). */
    @JavascriptInterface public void nieuwsOuderHalen(String bron) {
        new Thread(Doorwerken.door("nieuws-ouder", () -> {
            String r;
            try {
                int n = Nieuws.ouderHalen(ctx, bron);
                if (n < 0) r = "{\"bezig\":true}";
                else { App.log(ctx, "NIEUWS", "ouder opgehaald: " + n); r = new JSONObject().put("erbij", n).toString(); }
            } catch (Throwable e) { r = foutJson(e, Taal.T("Ouder nieuws ophalen lukt niet")); }
            a.js("onNieuwsOuder", r);
        }), "nieuws-ouder").start();
    }

    /** Een eigen bron (adres van een feed of van een nieuwssite). Antwoord via onNieuwsBron({bron} of {error}). */
    @JavascriptInterface public void nieuwsToevoegen(String adres) {
        new Thread(() -> {
            String r;
            try { r = new JSONObject().put("bron", Nieuws.toevoegen(ctx, adres)).toString(); }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(Taal.tx(ctx, Nieuws.kort(e, Taal.T("Toevoegen lukt niet")))) + "}"; }
            a.js("onNieuwsBron", r);
        }, "nieuws-bron").start();
    }

    @JavascriptInterface public String nieuwsBron(String id, boolean aan) {
        try { Nieuws.zetAan(Nieuws.dir(ctx), id, aan); return ""; } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukt niet")); }
    }

    @JavascriptInterface public String nieuwsVerwijder(String id) {
        try { Nieuws.verwijder(Nieuws.dir(ctx), Nieuws.cache(ctx), id); return ""; } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukt niet")); }
    }

    /** ids: JSON-lijst met artikel-id's. */
    @JavascriptInterface public String nieuwsGelezen(String ids, boolean aan) {
        try { Nieuws.gelezen(Nieuws.dir(ctx), new JSONArray(ids), aan, System.currentTimeMillis()); return ""; }
        catch (Throwable e) { return fout(e, Taal.T("Opslaan lukt niet")); }
    }

    @JavascriptInterface public String nieuwsBewaar(String id, boolean aan) {
        try { Nieuws.bewaar(Nieuws.dir(ctx), Nieuws.cache(ctx), id, aan, System.currentTimeMillis()); return ""; }
        catch (Throwable e) { return fout(e, Taal.T("Opslaan lukt niet")); }
    }

    /** De cookiekeuze voor een bron die afbeeldingen van de artikelpagina haalt (Tweakers): de echte pagina, in een eigen venster. */
    @JavascriptInterface public String nieuwsCookies(String id) {
        if (id == null || Nieuws.paginaBron(id) == null) return Taal.tx(ctx, "Bijwerken lukt niet");
        Intent i = new Intent(ctx, NieuwsCookiesActivity.class).putExtra("bron", id);
        a.h.post(() -> { try { a.startActivity(i); } catch (Throwable ignored) { } });
        return "";
    }

    /**
     * De instellingen van een bron aanpassen (json met alleen wat verandert; "standaard": true = terug naar de vaste
     * waarden). Een ander feedadres wordt eerst gelezen (met de cookies van de inlog als die aan staat). Antwoord via
     * onNieuwsInstellen({bron} of {error}).
     */
    @JavascriptInterface public void nieuwsInstellen(String id, String json) {
        new Thread(() -> {
            String r;
            try {
                JSONObject in = new JSONObject(json == null ? "{}" : json);
                String feed = null;
                if (in.has("url")) {
                    String u = Nieuws.adres(in.optString("url"));
                    if (Nieuws.andereFeed(Nieuws.dir(ctx), id, u)) {
                        JSONObject b = bron(id);
                        boolean inlog = in.has("inlog") ? in.optBoolean("inlog") : b.optBoolean("inlog");
                        Nieuws.Gelezen g = Nieuws.lees(u, System.currentTimeMillis() + Nieuws.MAX_HAAL,
                                inlog ? Nieuws.inlogKoekjes(b.put("inlog", true)) : null, inlog ? Nieuws.paginaUa(Nieuws.webUa(ctx)) : Nieuws.UA);
                        if (g.feed.artikelen.isEmpty()) throw new WebHaal.Fout(Taal.T("Deze feed heeft geen artikelen"));
                        feed = g.url;
                    }
                }
                r = new JSONObject().put("bron", Nieuws.instellen(Nieuws.dir(ctx), Nieuws.cache(ctx), id, in, feed)).toString();
                App.log(ctx, "NIEUWS", "bron ingesteld");
            } catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(Taal.tx(ctx, Nieuws.kort(e, Taal.T("Opslaan lukt niet")))) + "}"; }
            a.js("onNieuwsInstellen", r);
        }, "nieuws-instellen").start();
    }

    private JSONObject bron(String id) throws Exception {
        JSONObject b = null;
        synchronized (Nieuws.LOCK) {
            JSONArray bs = Nieuws.bronnen(Nieuws.dir(ctx));
            for (int i = 0; i < bs.length(); i++) if (bs.getJSONObject(i).optString("id").equals(id)) b = bs.getJSONObject(i);
        }
        if (b == null) throw new WebHaal.Fout(Taal.T("Deze bron bestaat niet meer"));
        return b;
    }

    /** Inloggen bij de website van een bron: de echte site, in een eigen venster (alleen de sites van die bron). */
    @JavascriptInterface public String nieuwsInloggen(String id) {
        try {
            JSONObject b = bron(id);
            if (!b.optBoolean("inlog")) return Taal.tx(ctx, "Zet eerst Inloggen bij de website aan");
            open(id, NieuwsInlogActivity.INLOGGEN, b.getString("inlogStart"));
            Nieuws.inlogVergeet(ctx, id, false); // de balk en de melding weg: Rene logt nu zelf in
            return "";
        } catch (Throwable e) { return fout(e, Taal.T("Openen lukt niet")); }
    }

    /**
     * Een artikel lezen in het venster van de bron, met de inlog. "extern" = dat kan niet (inloggen staat uit, lezen gaat
     * in de browser, of de link is van een andere site): dan opent de interface de browser.
     */
    @JavascriptInterface public String nieuwsLees(String id, String link) {
        try {
            JSONObject b = bron(id);
            if (!b.optBoolean("inlog") || !"app".equals(b.optString("lezen")) || !Nieuws.siteMag(b.optString("inlogSites"), link)) return "extern";
            open(id, NieuwsInlogActivity.LEZEN, link);
            return "";
        } catch (Throwable e) { return "extern"; }
    }

    private void open(String id, String soort, String url) {
        Intent i = new Intent(ctx, NieuwsInlogActivity.class).putExtra("bron", id).putExtra("soort", soort).putExtra("url", url);
        a.h.post(() -> { try { a.startActivity(i); } catch (Throwable ignored) { } });
    }

    /** Uitloggen: de cookies en websitegegevens van de sites van de inlog weg. */
    @JavascriptInterface public String nieuwsUitloggen(String id) {
        try {
            JSONObject b = bron(id);
            NieuwsInlogActivity.wis(Nieuws.uitlogAdressen(b.optString("inlogSites"), b.optString("inlogStart")));
            Nieuws.inlogVergeet(ctx, id, true);
            App.log(ctx, "NIEUWS", "uitgelogd");
            return "";
        } catch (Throwable e) { return fout(e, Taal.T("Uitloggen lukt niet")); }
    }

    /** Heeft de site cookies bewaard (dan ben je waarschijnlijk ingelogd)? {koekjes: aantal namen} */
    @JavascriptInterface public String nieuwsInlogStand(String id) {
        try {
            JSONObject b = bron(id);
            int n = 0;
            for (String u : Nieuws.uitlogAdressen(b.optString("inlogSites"), b.optString("inlogStart"))) {
                String k = Nieuws.koekjesNamen(android.webkit.CookieManager.getInstance().getCookie(u));
                if (!k.isEmpty()) n = Math.max(n, k.split(";").length);
            }
            return new JSONObject().put("koekjes", n).toString();
        } catch (Throwable e) { return "{\"koekjes\":0}"; }
    }

    /** Delen: titel en adres van het artikel (zonder volgparameters), via de gewone Android-keuze. */
    @JavascriptInterface public void nieuwsDeel(String titel, String link) {
        if (link == null || !Podcasts.httpUrl(link)) return;
        String tekst = (titel == null || titel.trim().isEmpty() ? "" : titel.trim() + "\n") + Nieuws.schoon(link);
        Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tekst);
        a.h.post(() -> { try { a.startActivity(Intent.createChooser(s, Taal.t(ctx, "Delen"))); } catch (Throwable ignored) { } });
    }

    // ----- OPML: abonnementen en bronnen overzetten -----
    /** Lijst als OPML bewaren op een plek die Rene kiest. soort = podcasts of nieuws. Antwoord via onOpml. */
    @JavascriptInterface public void opmlExport(String soort) {
        if (!OpmlWerk.soortGoed(soort)) return;
        new Thread(Doorwerken.door("opml-maak", () -> {
            try {
                final byte[] xml = OpmlWerk.maak(ctx, soort);
                final Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/x-opml").putExtra(Intent.EXTRA_TITLE, OpmlWerk.bestandsnaam(soort));
                a.h.post(() -> {
                    opmlSoort = soort; opmlKlaar = xml;
                    try { a.startActivityForResult(i, REQ_OPML_SAVE); }
                    catch (Exception e) { opmlKlaar = null; a.js("onOpml", OpmlWerk.antwoord(soort, false, 0, 0, 0, Taal.tx(ctx, Taal.T("Bestandskiezer niet beschikbaar")))); }
                });
            } catch (Throwable e) { a.js("onOpml", OpmlWerk.antwoord(soort, false, 0, 0, 0, Taal.tx(ctx, OpmlWerk.melding(e, Taal.T("Exporteren lukt niet"))))); }
        }), "opml-maak").start();
    }
    /** Een OPML-bestand kiezen en de feeds eruit toevoegen. Antwoord via onOpml. */
    @JavascriptInterface public void opmlImport(String soort) {
        if (!OpmlWerk.soortGoed(soort)) return;
        a.h.post(() -> {
            opmlSoort = soort; opmlKlaar = null;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { a.startActivityForResult(i, REQ_OPML_OPEN); }
            catch (Exception e) { a.js("onOpml", OpmlWerk.antwoord(soort, true, 0, 0, 0, Taal.tx(ctx, Taal.T("Bestandskiezer niet beschikbaar")))); }
        });
    }

    /** Na het aantal (onOpmlVoorbeeld): ja = de podcasts uit het gelezen bestand toevoegen, nee = vergeten. Antwoord via onOpml. */
    @JavascriptInterface public void opmlToevoegen(String soort, boolean ja) {
        if (!"podcasts".equals(soort)) return;
        a.h.post(() -> {
            final java.util.List<Opml.Regel> regels = opmlRegels; opmlRegels = null;
            if (!ja) return;
            if (regels == null) { a.js("onOpml", OpmlWerk.antwoord(soort, true, 0, 0, 0, Taal.tx(ctx, Taal.T("Dat lukte niet. Probeer het nog een keer.")))); return; }
            a.js("onOpmlBezig", JSONObject.quote(soort));
            new Thread(Doorwerken.door("opml", () -> {
                String r;
                try { r = OpmlWerk.voegToe(ctx, soort, regels); }
                catch (Throwable e) { r = OpmlWerk.antwoord(soort, true, 0, 0, 0, Taal.tx(ctx, OpmlWerk.melding(e, Taal.T("Het bestand is niet te lezen")))); }
                (MainActivity.live != null ? MainActivity.live : a).js("onOpml", r);
            }), "opml").start();
        });
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_OPML_OPEN && req != REQ_OPML_SAVE) return false;
        final String soort = opmlSoort; final byte[] klaar = opmlKlaar; opmlKlaar = null;
        final Uri u = gekozen(res, data);
        final boolean lezen = req == REQ_OPML_OPEN;
        final Context c = ctx;
        if (u == null) { a.js("onOpml", OpmlWerk.antwoord(soort, lezen, 0, 0, 0, "geannuleerd")); return true; }
        // het venster is tijdens het kiezen opnieuw gemaakt: niet stil blijven
        if (soort == null || (!lezen && klaar == null)) { a.js("onOpml", OpmlWerk.antwoord(soort, lezen, 0, 0, 0, Taal.tx(c, Taal.T("Dat lukte niet. Probeer het nog een keer.")))); return true; }
        if (lezen) a.js("onOpmlBezig", JSONObject.quote(soort));
        if (lezen && "podcasts".equals(soort)) { // eerst het aantal tonen, pas na een ja toevoegen
            opmlRegels = null;
            new Thread(Doorwerken.door("opml", () -> {
                try {
                    final java.util.List<Opml.Regel> regels = OpmlWerk.inlezen(c, u);
                    final int[] n = OpmlWerk.telPodcasts(c, regels);
                    final String v = OpmlWerk.voorbeeld(soort, n), niets = OpmlWerk.antwoord(soort, true, 0, n[1], 0, null);
                    a.h.post(() -> {
                        MainActivity m = MainActivity.live != null ? MainActivity.live : a;
                        if (n[0] <= 0) { m.js("onOpml", niets); return; } // niets nieuws: meteen de uitkomst
                        NieuwsBridge d = m.deel(NieuwsBridge.class); // het venster kan intussen opnieuw gemaakt zijn
                        if (d == null) return; // dat venster is nog niet klaar: daar staat ook geen vraag open
                        d.opmlRegels = regels; m.js("onOpmlVoorbeeld", v);
                    });
                } catch (Throwable e) { (MainActivity.live != null ? MainActivity.live : a).js("onOpml", OpmlWerk.antwoord(soort, true, 0, 0, 0, Taal.tx(c, OpmlWerk.melding(e, Taal.T("Het bestand is niet te lezen"))))); }
            }), "opml").start();
            return true;
        }
        new Thread(Doorwerken.door("opml", () -> {
            String r;
            try { r = lezen ? OpmlWerk.lees(c, soort, u) : OpmlWerk.bewaar(c, soort, u, klaar); }
            catch (Throwable e) { r = OpmlWerk.antwoord(soort, lezen, 0, 0, 0, Taal.tx(c, OpmlWerk.melding(e, lezen ? Taal.T("Het bestand is niet te lezen") : Taal.T("Opslaan lukt niet")))); }
            a.js("onOpml", r);
        }), "opml").start();
        return true;
    }
}
