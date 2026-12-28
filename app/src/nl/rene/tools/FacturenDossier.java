package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.JsonFileStore;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Het dossier van Facturen: per opgehaalde factuur (sleutel = SHA-256 van de PDF) alle gegevens die de app kent:
 * waar hij vandaan komt (website of mail: afzender, onderwerp, datum), bestand, grootte, wanneer opgehaald, de herkende
 * factuurgegevens (nummer, datum, bedrag, btw; aan te passen), op welke plekken hij precies staat (app, backup-map, map op
 * de telefoon, Google Drive, Eigen Cloud) en aan wie hij wanneer is aangeleverd (FacturenAanlever).
 * Opslag: getFilesDir()/facturen/dossier.bin, versleuteld met de kluissleutel (Kluis.writeEncrypted: werkt ook op de
 * achtergrond, zonder dat de kluis open is). Een oud, leesbaar dossier.json wordt bij het eerste lezen eenmalig omgezet.
 * In "Alle appgegevens" gaat het ontsleuteld in het versleutelde archief (AppData.FACTUREN_DOSSIER) en bij terugzetten
 * wordt het opnieuw versleuteld met de sleutel van de nieuwe installatie; in de leesbare Toolgegevens gaat het niet mee.
 */
final class FacturenDossier {
    private FacturenDossier() { }

    /** Het versleutelde dossier, als pad binnen getFilesDir() (AppData.fileRule: gaat apart mee in de backup). */
    static final String PAD = "facturen/dossier.bin";
    static final int MAX_BYTES = 30_000_000;

    static File file(Context c) { return new File(c.getFilesDir(), PAD); }
    /** Het oude, leesbare dossier (van vóór de versleuteling): wordt bij het eerste lezen omgezet. */
    static File oud(Context c) { return new File(Facturen.dir(c), "dossier.json"); }

    static void check(String t) throws Exception { JSONObject o = new JSONObject(t); if (o.length() > 0 && o.optJSONObject("items") == null) throw new Exception("onleesbaar"); }

    // Het laatst gelezen of geschreven dossier (alleen in het geheugen, onder Facturen.LOCK): niet bij elke vraag opnieuw
    // ontsleutelen via de sleutelopslag. Geldt zolang het bestand dezelfde tijd en grootte heeft.
    private static String cache;
    // Lezen mislukte (bijv. de sleutelopslag even niet bereikbaar): dan schrijft bewaar niets, ook als een volgende poging
    // wel lukt, want de aanroeper werkt dan met een leeg dossier uit alle(). Weg na een gelukte alle().
    private static boolean leesFout;
    private static long cacheT = -1, cacheN = -1;

    /** Na terugzetten: het dossier opnieuw van schijf lezen. */
    static void vergeet() { synchronized (Facturen.LOCK) { cache = null; cacheT = cacheN = -1; } }

    /** De tekst van het dossier (ontsleuteld en gecontroleerd), of null als er nog geen is. Zet een oud dossier.json eenmalig om. */
    private static String lees(Context c) throws Exception {
        File f = file(c);
        if (f.exists()) {
            if (cache != null && f.lastModified() == cacheT && f.length() == cacheN) return cache;
            if (f.length() > MAX_BYTES + 1024) throw new Exception("Het dossier is te groot");
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(f))) { Kluis.decrypt(in, b); }
            String t = new String(b.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            check(t);
            cache = t; cacheT = f.lastModified(); cacheN = f.length();
            File o = oud(c); // een leesbaar dossier.json naast het (goed te lezen) versleutelde, bijv. wissen mislukt: weg
            if (JsonFileStore.exists(o)) JsonFileStore.delete(o);
            return t;
        }
        File o = oud(c);
        if (!JsonFileStore.exists(o)) return null;
        String t = JsonFileStore.read(o, FacturenDossier::check);
        schrijf(c, t); // eerst versleuteld (en nagelezen), dan pas het leesbare weg
        JsonFileStore.delete(o);
        App.log(c, "FACTUREN", "dossier versleuteld");
        return t;
    }

    private static void schrijf(Context c, String t) throws Exception {
        check(t);
        byte[] b = t.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (b.length > MAX_BYTES) throw new Exception("Het dossier is te groot");
        File f = file(c), d = f.getParentFile();
        if (d != null && !d.isDirectory() && !d.mkdirs()) throw new Exception("Opslagmap maken lukt niet");
        cache = null;
        Kluis.writeEncrypted(f, b);
        cache = t; cacheT = f.lastModified(); cacheN = f.length();
    }

    /** Het dossier ontsleuteld (voor "Alle appgegevens", in het versleutelde archief), of null als er geen versleuteld dossier is. */
    static byte[] ontsleuteld(Context c) throws Exception {
        synchronized (Facturen.LOCK) {
            if (!file(c).exists()) return null; // een oud dossier.json gaat gewoon met de bestanden mee
            String t = lees(c);
            return t == null ? null : t.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    /** Alle stukken: {sha: stuk}. Bij de eerste keer worden de al opgehaalde facturen overgenomen. */
    static JSONObject alle(Context c) {
        synchronized (Facturen.LOCK) {
            try {
                String t = lees(c);
                leesFout = false;
                if (t == null) { JSONObject o = overnemen(c); bewaar(c, o); return o; }
                JSONObject o = new JSONObject(t).optJSONObject("items");
                return o == null ? new JSONObject() : o;
            } catch (Throwable e) { leesFout = true; return new JSONObject(); }
        }
    }

    /** Is het dossier te lezen? Zo niet, dan wordt er niets in geschreven en niets aangeleverd (anders gaat alles kwijt of dubbel). */
    static boolean leesbaar(Context c) {
        synchronized (Facturen.LOCK) {
            try { lees(c); return true; } catch (Throwable e) { return false; }
        }
    }

    static void bewaar(Context c, JSONObject items) throws Exception {
        synchronized (Facturen.LOCK) {
            if (leesFout || !leesbaar(c)) throw new Exception("Het dossier is onleesbaar; er is niets veranderd");
            schrijf(c, new JSONObject().put("items", items).toString());
        }
    }

    /**
     * Een leverancier heeft een andere naam: in het dossier (leverancierNaam) en in de kluis (map Facturen/<naam>) bijwerken.
     * Alleen facturen met de oude naam (oud), zonder naam of met een nummer als naam: een naam die Rene bij één factuur zelf
     * gaf, blijft. De naam is die van nu (onder het slot gelezen), zodat twee keer snel hernoemen goed eindigt. Bonnetjes
     * houden de naam van hun winkel. Geeft het aantal facturen.
     */
    static int levNaam(Context c, String id, String oud) throws Exception {
        if (id == null || id.isEmpty()) return 0;
        java.util.List<JSONObject> bij = new java.util.ArrayList<>();
        synchronized (Facturen.LOCK) {
            JSONObject lev = Facturen.leverancier(c, id);
            String naam = lev == null ? "" : lev.optString("naam").trim();
            if (naam.isEmpty()) return 0;
            JSONObject all = alle(c);
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                JSONObject s = all.optJSONObject(it.next());
                if (s == null || !id.equals(s.optString("leverancier")) || Bonnetjes.isBon(s)) continue;
                String nu = s.optString("leverancierNaam").trim();
                if (nu.equals(naam) || !(nu.isEmpty() || nu.equals(id) || oud != null && nu.equals(oud.trim()) || FacturenIndeling.slechteNaam(nu))) continue;
                s.put("leverancierNaam", naam);
                bij.add(s);
            }
            if (bij.isEmpty()) return 0;
            bewaar(c, all);
            for (JSONObject s : bij) FacturenKluis.bijwerken(c, s); // naar de map met de nieuwe naam
        }
        return bij.size();
    }

    /** Een stuk bijwerken (velden samenvoegen; JSONObject-velden zoals plekken en verzonden worden ook samengevoegd). */
    static void werkBij(Context c, String sha, JSONObject wijziging) {
        synchronized (Facturen.LOCK) {
            try {
                JSONObject all = alle(c);
                JSONObject s = all.optJSONObject(sha);
                if (s == null) return;
                samenvoegen(s, wijziging);
                all.put(sha, s);
                bewaar(c, all);
            } catch (Exception e) { App.misLog(c, "FACTUREN", "dossier bijwerken", e); }
        }
    }

    static void samenvoegen(JSONObject doel, JSONObject bron) throws Exception {
        for (Iterator<String> it = bron.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = bron.get(k);
            if (v instanceof JSONObject && doel.optJSONObject(k) != null && !"meta".equals(k)) samenvoegen(doel.getJSONObject(k), (JSONObject) v);
            else doel.put(k, v);
        }
    }


    /**
     * Nieuwe factuur in het dossier (na het bewaren in de app). f = een leesbare (tijdelijke) kopie om te herkennen,
     * app = waar hij in de app staat (Facturen.opslaan: {kluis, t} of {pad, t}).
     * tekst = de tekst van de PDF als die al gelezen is (null: hier lezen). extra = velden erbij, bijv. bij facturen uit de
     * mail {via: de mailbron, kenmerken: wat de afzender en de PDF zeggen (FacturenHerken)}.
     */
    static void nieuw(Context c, JSONObject lev, Facturen.Pdf p, String naam, File f, JSONObject app, String tekst, JSONObject extra) {
        try {
            JSONObject bron = p.bron == null ? new JSONObject() : new JSONObject(p.bron.toString());
            if (bron.optBoolean("toegevoegd")) bron.put("soort", "hand");
            else bron.put("soort", Facturen.uitMail(lev) || extra != null && extra.has("via") ? "mail" : lev.optString("soort", "website"));
            JSONObject s = new JSONObject()
                    .put("sha", p.sha).put("naam", naam).put("origineel", p.naam).put("grootte", p.data.length)
                    .put("leverancier", lev.optString("id")).put("leverancierNaam", lev.optString("naam"))
                    .put("opgehaald", System.currentTimeMillis()).put("bron", bron)
                    .put("plekken", new JSONObject().put("app", app))
                    .put("verzonden", new JSONObject());
            if (extra != null) for (Iterator<String> it = extra.keys(); it.hasNext(); ) { String k = it.next(); s.put(k, extra.get(k)); }
            // Factuurgegevens uit de tekst van de PDF (Android 15+), anders uit de bestandsnaam; met wat Tools bij deze
            // leverancier geleerd heeft. Uit de mail ook: is het wel een factuur? (FacturenSoort; anders apart om te beoordelen)
            String pdfTekst = tekst == null ? tekst(f) : tekst;
            if (pdfTekst.trim().length() < 40 && PdfDoc.canText() && f != null && f.isFile()) pdfTekst = tekstOfScan(c, f, false, null); // een gescande factuur: de tekstherkenning (Android 15+, zoals het opnieuw lezen)
            JSONObject hoe = new JSONObject();
            String levId = lev.optString("id");
            JSONObject geleerd = FacturenLeren.voor(c, levId);
            JSONObject meta = herken(pdfTekst + "\n" + naamZonderSha(p.naam, p.sha), geleerd, hoe);
            boolean uitDeMail = "mail".equals(bron.optString("soort"));
            JSONObject herk = FacturenLeren.herkenning(c, levId, pdfTekst, p.naam, bron, uitDeMail, meta, hoe);
            s.put("herkenning", herk);
            meta.put("bron", meta.length() > 0 ? "herkend" : "");
            if (PdfDoc.canText()) meta.put("versie", HERKEN_VERSIE);
            s.put("meta", meta);
            FacturenLeren.log(c, FacturenLeren.logDocument("nieuw", bron.optString("soort"), meta, hoe, uitDeMail ? herk : null,
                    !pdfTekst.trim().isEmpty(), FacturenLeren.levHash(c, levId)));
            JSONObject stuk;
            synchronized (Facturen.LOCK) {
                JSONObject all = alle(c);
                JSONObject oud = all.optJSONObject(p.sha);
                File oudBestand = null;
                stuk = s;
                if (oud == null) { // eerder al aangeleverd (voor verwijderen of leegmaken)? Dan niet nog eens sturen
                    JSONObject eerder = FacturenAanlever.data(c).optJSONObject("eerder");
                    JSONObject v = eerder == null ? null : eerder.optJSONObject(p.sha);
                    if (v != null) s.put("verzonden", new JSONObject(v.toString()));
                    all.put(p.sha, s);
                }
                else { // opnieuw opgehaald (bijv. na het opnieuw toevoegen van de leverancier): de plek in de app klopt weer
                    if (oud.optJSONObject("plekken") == null) oud.put("plekken", new JSONObject());
                    if (FacturenKluis.kluisId(s) != null) oudBestand = FacturenKluis.oudBestand(c, oud); // stond hij nog leesbaar: dat bestand is nu over
                    oud.getJSONObject("plekken").put("app", s.getJSONObject("plekken").getJSONObject("app"));
                    stuk = oud;
                }
                bewaar(c, all);
                if (oudBestand != null) oudBestand.delete();
            }
            FacturenKluis.bijwerken(c, stuk); // datum en bedrag die nu herkend zijn, ook in de kluis
        } catch (Throwable ignored) { }
    }

    // ---------- welke documenten horen bij één factuur ----------

    static String nummer(JSONObject s) { JSONObject m = s.optJSONObject("meta"); return m == null ? "" : m.optString("nummer", "").trim().toLowerCase(Locale.ROOT); }
    static String mailId(JSONObject s) { JSONObject b = s.optJSONObject("bron"); return b == null ? "" : b.optString("mailId", ""); }
    /** jjjj-mm van de herkende factuurdatum, of "". */
    static String maand(JSONObject s) { JSONObject m = s.optJSONObject("meta"); String d = m == null ? "" : m.optString("datum", ""); return d.matches("\\d{4}-\\d{2}-\\d{2}") ? d.substring(0, 7) : ""; }

    private static final java.util.regex.Pattern AFZ_ADRES = java.util.regex.Pattern.compile("[^@<>\\s\"']+@([^@<>\\s\"']+)");

    /** Het domein van de afzender ("KPN <noreply@kpn.nl>" → kpn.nl), anders de afzender zelf; klein geschreven. */
    static String afzenderDomein(String afz) {
        String a = afz == null ? "" : afz.replace('\u00a0', ' ').trim().toLowerCase(Locale.ROOT);
        // Een mailkop van buiten: begrensd, zodat AFZ_ADRES (find op elke plek) niet kwadratisch traag wordt.
        java.util.regex.Matcher m = AFZ_ADRES.matcher(a.length() > 1000 ? a.substring(a.length() - 1000) : a);
        return m.find() ? m.group(1) : a;
    }

    /** Het bedrag zonder spaties en valutateken, om te vergelijken ("€ 40,00" = "40,00"). */
    static String bedragSleutel(JSONObject s) {
        JSONObject m = s.optJSONObject("meta");
        return m == null ? "" : m.optString("bedrag", "").toLowerCase(Locale.ROOT).replaceAll("[\\s\u00a0€]|eur", "");
    }

    /** De volledige factuurdatum (jjjj-mm-dd) of "". */
    static String datumVol(JSONObject s) { JSONObject m = s.optJSONObject("meta"); String d = m == null ? "" : m.optString("datum", ""); return d.matches("\\d{4}-\\d{2}-\\d{2}") ? d : ""; }

    /**
     * Per document (sha) de sleutel van de factuur waar het bij hoort. Zelfde leverancier en factuurnummer (en
     * afzenderdomein) = één factuur (factuur, specificatie, twee keer gedownload, een herinnering met de factuur opnieuw).
     * Een document zonder nummer uit dezelfde mail als een factuur met nummer (bijv. algemene voorwaarden of een bijlage)
     * hoort bij die factuur; documenten zonder nummer in één mail samen ook. Daarna: zelfde leverancier, factuurdatum en
     * bedrag = dezelfde factuur, ook uit een andere mail, behalve als beide een ander nummer hebben (niet bij bonnetjes en Niet
     * herkend: daar zitten verschillende winkels en afzenders bij elkaar). Zelfde regels als
     * fdGroepen in 63-facturen.js. Zuiver (getest).
     */
    static java.util.Map<String, String> groepen(JSONObject items) {
        java.util.Map<String, String> uit = new java.util.HashMap<>(), perMail = new java.util.HashMap<>();
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) keys.add(it.next());
        java.util.Collections.sort(keys); // vaste volgorde
        // Zelfde nummer maar een andere maand (bijv. een klantnummer dat als factuurnummer is herkend): aparte facturen.
        // Een document met nummer maar zonder datum hoort bij de eerste factuur met dat nummer.
        java.util.Map<String, String> eersteMetNr = new java.util.HashMap<>();
        for (int ronde = 0; ronde < 2; ronde++) for (String k : keys) {
            JSONObject s = items.optJSONObject(k); if (s == null) continue;
            String nr = nummer(s), mid = mailId(s), mnd = maand(s);
            if (nr.isEmpty() || (ronde == 0) == mnd.isEmpty()) continue; // eerst de documenten met datum
            JSONObject b = s.optJSONObject("bron");
            String basis = "n|" + s.optString("leverancier") + "|" + afzenderDomein(b == null ? "" : b.optString("afzender", "")) + "|" + nr;
            String g = !mnd.isEmpty() ? basis + "|" + mnd : eersteMetNr.containsKey(basis) ? eersteMetNr.get(basis) : basis;
            if (!eersteMetNr.containsKey(basis)) eersteMetNr.put(basis, g);
            uit.put(k, g);
            if (!mid.isEmpty() && !perMail.containsKey(s.optString("leverancier") + "|" + mid)) perMail.put(s.optString("leverancier") + "|" + mid, g);
        }
        for (String k : keys) {
            JSONObject s = items.optJSONObject(k); if (s == null || uit.containsKey(k)) continue;
            String mid = mailId(s), lev = s.optString("leverancier");
            if (!mid.isEmpty()) { String g = perMail.get(lev + "|" + mid); uit.put(k, g != null ? g : "m|" + lev + "|" + mid); }
            else uit.put(k, "s|" + k);
        }
        // Zelfde leverancier, datum en bedrag: dezelfde factuur (ook uit een andere mail), tenzij de nummers verschillen.
        java.util.Map<String, java.util.Set<String>> nrs = new java.util.HashMap<>();
        for (String k : keys) {
            JSONObject s = items.optJSONObject(k); if (s == null) continue;
            String g = uit.get(k), nr = nummer(s);
            java.util.Set<String> x = nrs.get(g); if (x == null) { x = new java.util.HashSet<>(); nrs.put(g, x); }
            if (!nr.isEmpty()) x.add(nr);
        }
        java.util.Map<String, String> naar = new java.util.HashMap<>(), sig = new java.util.HashMap<>();
        for (String k : keys) {
            JSONObject s = items.optJSONObject(k); if (s == null) continue;
            String d = datumVol(s), bd = bedragSleutel(s), lv = s.optString("leverancier");
            if (d.isEmpty() || bd.isEmpty() || Bonnetjes.BON.equals(lv) || FacturenHerken.NIET_HERKEND.equals(lv)) continue; // verschillende winkels of afzenders
            String sg = s.optString("leverancier") + "|" + d + "|" + bd, g = wortel(naar, uit.get(k)), eerder = sig.get(sg);
            if (eerder == null) { sig.put(sg, g); continue; }
            eerder = wortel(naar, eerder);
            if (eerder.equals(g)) continue;
            java.util.Set<String> a = nrs.get(eerder), b = nrs.get(g);
            if (a != null && b != null && !a.isEmpty() && !b.isEmpty() && java.util.Collections.disjoint(a, b)) continue; // andere nummers: aparte facturen
            String hoofd = eerder.compareTo(g) <= 0 ? eerder : g, ander = hoofd.equals(eerder) ? g : eerder;
            naar.put(ander, hoofd);
            java.util.Set<String> h = nrs.get(hoofd); if (h == null) { h = new java.util.HashSet<>(); nrs.put(hoofd, h); }
            if (nrs.get(ander) != null) h.addAll(nrs.get(ander));
        }
        if (!naar.isEmpty()) for (String k : keys) if (uit.containsKey(k)) uit.put(k, wortel(naar, uit.get(k)));
        return uit;
    }

    private static String wortel(java.util.Map<String, String> naar, String g) { while (naar.containsKey(g)) g = naar.get(g); return g; }

    /** Hoeveel facturen deze documenten samen zijn. */
    static int aantal(JSONObject items, java.util.Collection<String> shas) {
        java.util.Map<String, String> g = groepen(items);
        java.util.Set<String> s = new java.util.HashSet<>();
        for (String sha : shas) s.add(g.containsKey(sha) ? g.get(sha) : "s|" + sha);
        return s.size();
    }

    /** Hoeveel nieuwe facturen: documenten die bij een factuur horen die er al was (een extra bijlage) tellen niet. */
    static int aantalNieuw(JSONObject items, java.util.Collection<String> nieuw) {
        java.util.Map<String, String> g = groepen(items);
        java.util.Set<String> oud = new java.util.HashSet<>(), s = new java.util.HashSet<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) { String k = it.next(); if (!nieuw.contains(k) && g.containsKey(k)) oud.add(g.get(k)); }
        for (String sha : nieuw) { String k = g.containsKey(sha) ? g.get(sha) : "s|" + sha; if (!oud.contains(k)) s.add(k); }
        return s.size();
    }

    /** Hoeveel facturen (niet documenten) er van deze leverancier zijn. */
    static int aantalVan(JSONObject items, String lev) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) { String k = it.next(); JSONObject s = items.optJSONObject(k); if (s != null && lev.equals(s.optString("leverancier"))) l.add(k); }
        return l.isEmpty() ? 0 : aantal(items, l);
    }

    /** De datum van een document voor het overzicht: factuurdatum, anders de datum van de mail, anders de dag van ophalen. */
    static String dag(JSONObject s) {
        JSONObject m = s.optJSONObject("meta");
        String d = m == null ? "" : m.optString("datum", "");
        if (d.matches("\\d{4}-\\d{2}-\\d{2}")) return d;
        JSONObject b = s.optJSONObject("bron");
        long t = b != null && b.optLong("maildatum") > 0 ? b.optLong("maildatum") : s.optLong("opgehaald");
        return t <= 0 ? "" : new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date(t));
    }

    /**
     * Per maand (jjjj-mm) hoeveel facturen van deze leverancier, op factuurdatum. Per factuur telt het document met een
     * bedrag (de factuur zelf), anders het oudste herkende. Zuiver (getest).
     */
    static JSONObject maanden(JSONObject items, String lev) {
        JSONObject uit = new JSONObject();
        try {
            java.util.Map<String, String> g = groepen(items);
            java.util.Map<String, String> maandVan = new java.util.HashMap<>(), metBedrag = new java.util.HashMap<>();
            for (Iterator<String> it = items.keys(); it.hasNext(); ) {
                String k = it.next(); JSONObject s = items.optJSONObject(k);
                if (s == null || !lev.equals(s.optString("leverancier"))) continue;
                String d = dag(s); if (d.length() < 7) continue;
                String key = g.containsKey(k) ? g.get(k) : "s|" + k, m = d.substring(0, 7);
                JSONObject meta = s.optJSONObject("meta");
                boolean bedrag = meta != null && !meta.optString("bedrag", "").isEmpty() && !meta.optString("datum", "").isEmpty();
                if (bedrag) { if (!metBedrag.containsKey(key) || m.compareTo(metBedrag.get(key)) < 0) metBedrag.put(key, m); }
                else if (!maandVan.containsKey(key) || m.compareTo(maandVan.get(key)) < 0) maandVan.put(key, m);
            }
            maandVan.putAll(metBedrag);
            for (String m : maandVan.values()) uit.put(m, uit.optInt(m) + 1);
        } catch (Exception ignored) { }
        return uit;
    }

    /**
     * Voor het overzicht, alle leveranciers in één keer (het scherm vraagt dit vaak): per leverancier {maanden, facturen,
     * laatste}, geteld zoals maanden() en aantalVan(). Zuiver (getest).
     */
    static java.util.Map<String, JSONObject> perLeverancier(JSONObject items) {
        java.util.Map<String, JSONObject> uit = new java.util.HashMap<>();
        try {
            java.util.Map<String, String> g = groepen(items);
            java.util.Map<String, java.util.Map<String, String>> maandVan = new java.util.HashMap<>(), metBedrag = new java.util.HashMap<>();
            java.util.Map<String, java.util.Set<String>> facturen = new java.util.HashMap<>();
            java.util.Map<String, Long> laatste = new java.util.HashMap<>();
            for (Iterator<String> it = items.keys(); it.hasNext(); ) {
                String k = it.next(); JSONObject s = items.optJSONObject(k);
                if (s == null) continue;
                String lev = s.optString("leverancier"), key = g.containsKey(k) ? g.get(k) : "s|" + k;
                if (!facturen.containsKey(lev)) { facturen.put(lev, new java.util.HashSet<String>()); maandVan.put(lev, new java.util.HashMap<String, String>()); metBedrag.put(lev, new java.util.HashMap<String, String>()); }
                facturen.get(lev).add(key);
                Long l = laatste.get(lev);
                if (l == null || s.optLong("opgehaald") > l) laatste.put(lev, s.optLong("opgehaald"));
                String d = dag(s); if (d.length() < 7) continue;
                String m = d.substring(0, 7);
                JSONObject meta = s.optJSONObject("meta");
                boolean bedrag = meta != null && !meta.optString("bedrag", "").isEmpty() && !meta.optString("datum", "").isEmpty();
                java.util.Map<String, String> mv = bedrag ? metBedrag.get(lev) : maandVan.get(lev);
                if (!mv.containsKey(key) || m.compareTo(mv.get(key)) < 0) mv.put(key, m);
            }
            for (String lev : facturen.keySet()) {
                java.util.Map<String, String> mv = maandVan.get(lev);
                mv.putAll(metBedrag.get(lev));
                JSONObject maanden = new JSONObject();
                for (String m : mv.values()) maanden.put(m, maanden.optInt(m) + 1);
                uit.put(lev, new JSONObject().put("maanden", maanden).put("facturen", facturen.get(lev).size()).put("laatste", laatste.get(lev)));
            }
        } catch (Exception ignored) { }
        return uit;
    }

    /** Waar een factuur staat (map, lok, gd, ec): {pad of id, link, t}. */
    static void plek(Context c, String sha, String plek, JSONObject info) {
        try { info.put("t", System.currentTimeMillis()); werkBij(c, sha, new JSONObject().put("plekken", new JSONObject().put(plek, info))); } catch (Exception ignored) { }
    }

    /** Aangeleverd (of mislukt) aan een afnemer. */
    static void verzonden(Context c, String sha, String ontvanger, JSONObject info) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject all = alle(c), s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            if (s.optJSONObject("verzonden") == null) s.put("verzonden", new JSONObject());
            s.getJSONObject("verzonden").put(ontvanger, info); // vervangen, niet samenvoegen (geen oude fout of opnieuw-vlag)
            bewaar(c, all);
        }
    }

    /** Opnieuw aanleveren aan deze ontvanger: de aantekening weghalen, dan staat hij weer open. */
    static void vergeet(Context c, String sha, String ontvanger) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject all = alle(c), s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            JSONObject v = s.optJSONObject("verzonden");
            if (v == null) { v = new JSONObject(); s.put("verzonden", v); }
            v.put(ontvanger, new JSONObject().put("ok", false).put("opnieuw", true).put("t", System.currentTimeMillis()));
            bewaar(c, all);
        }
    }

    /** Factuurgegevens met de hand aanpassen. Geeft de gegevens van vóór de aanpassing (om van te leren, FacturenLeren). */
    static JSONObject meta(Context c, String sha, JSONObject in) throws Exception {
        JSONObject m = new JSONObject();
        for (String k : new String[]{"nummer", "datum", "bedrag", "btw", "notitie", "categorie", "vervaldatum", "betaald", "btw21", "btw9", "btw0", "betaalwijze"}) {
            String v = in.optString(k, "").trim();
            if (v.length() > ("notitie".equals(k) ? 1000 : 80)) throw new Exception("Te lang: " + k);
            m.put(k, v);
        }
        for (String k : new String[]{"datum", "vervaldatum", "betaald"})
            if (!m.optString(k).isEmpty() && !m.optString(k).matches("(19|20|21)\\d{2}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])")) throw new Exception("Datum als JJJJ-MM-DD, bijv. 2026-10-05");
        if (!m.optString("betaalwijze").isEmpty() && Bonnetjes.betaalNaam(m.optString("betaalwijze")).equals(m.optString("betaalwijze"))) throw new Exception("Kies hoe je betaald hebt");
        for (String k : new String[]{"bedrag", "btw", "btw21", "btw9", "btw0"}) { // als 1234,56 bewaren (ook als er 1.234,56 of 12.50 is ingetypt)
            if (m.optString(k).isEmpty()) continue;
            String b = bedrag(m.optString(k));
            if (b == null) throw new Exception((k.startsWith("btw") ? "Btw" : "Bedrag") + " als 123,45");
            m.put(k, b);
        }
        if (!(m.optString("btw21") + m.optString("btw9") + m.optString("btw0")).isEmpty()) { // bonnetje: de btw is de som per tarief
            double som = 0;
            for (String k : new String[]{"btw21", "btw9", "btw0"}) som += Bonnetjes.getal(m.optString(k));
            if (!m.optString("bedrag").isEmpty() && Math.abs(som) > Math.abs(Bonnetjes.getal(m.optString("bedrag"))) + 0.005) throw new Exception("De btw is hoger dan het totaal");
            m.put("btw", Bonnetjes.nl(som));
        }
        String lev = in.optString("leverancierNaam", "").trim();
        if (lev.length() > 80) throw new Exception("De naam van de leverancier is te lang");
        synchronized (Facturen.LOCK) {
            JSONObject all = alle(c);
            JSONObject s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            JSONObject oud = s.optJSONObject("meta") == null ? new JSONObject() : new JSONObject(s.optJSONObject("meta").toString());
            zelfNa(oud, m, Bonnetjes.isBon(s));
            s.put("meta", m);
            if (!lev.isEmpty()) s.put("leverancierNaam", lev);
            bewaar(c, all);
            FacturenKluis.bijwerken(c, s); // datum, bedrag en leverancier ook bij het document in de kluis
            return oud;
        }
    }

    /**
     * Na Bewaren door Rene: welke velden hij zelf invulde (meta.zelf). Een veld dat hij veranderde, of dat al zelf was, telt
     * als zelf; wat hij liet staan blijft herkend (en wordt bij een betere herkenning nog verbeterd). Versie en bron volgen.
     * Een bonnetje vult Rene helemaal zelf in. (zonder Android)
     */
    static void zelfNa(JSONObject oud, JSONObject m, boolean bon) throws Exception {
        JSONArray zelf = new JSONArray();
        for (String k : VELDEN) if (bon || zelfVeld(oud, k) || !oud.optString(k).equals(m.optString(k))) zelf.put(k);
        m.put("zelf", zelf);
        if (oud.has("versie")) m.put("versie", oud.optInt("versie"));
        m.put("bron", bronVan(m));
    }

    /**
     * Onthoud per factuur (sha) bij welke ontvangers hij al is aangeleverd, ook als hij uit het dossier gaat: komt hij
     * later terug (opnieuw opgehaald), dan gaat hij niet nog een keer naar de accountant. In aanleveren.json ("eerder").
     */
    static void onthoudVerzonden(Context c, JSONObject stukken) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject a = FacturenAanlever.data(c), eerder = a.optJSONObject("eerder");
            if (eerder == null) eerder = new JSONObject();
            boolean iets = false;
            for (java.util.Iterator<String> it = stukken.keys(); it.hasNext(); ) {
                String sha = it.next();
                JSONObject s = stukken.optJSONObject(sha), v = s == null ? null : s.optJSONObject("verzonden");
                if (v == null) continue;
                JSONObject ok = eerder.optJSONObject(sha) == null ? new JSONObject() : eerder.getJSONObject(sha);
                for (java.util.Iterator<String> io = v.keys(); io.hasNext(); ) {
                    String o = io.next(); JSONObject x = v.optJSONObject(o);
                    if (x != null && x.optBoolean("ok")) { ok.put(o, x); iets = true; }
                }
                if (ok.length() > 0) eerder.put(sha, ok);
            }
            if (iets) { a.put("eerder", eerder); FacturenAanlever.bewaarData(c, a); }
        }
    }

    /** Leverancier-id voor facturen die Rene zelf toevoegt (zonder leverancier in Facturen). */
    static final String HANDMATIG = "handmatig";

    /**
     * Een PDF zelf aan het dossier toevoegen (bijv. een factuur die je per post of los kreeg): in de app bewaren en de
     * gegevens herkennen. levId = een bestaande leverancier, anders levNaam (eigen naam). Geeft de SHA-256.
     */
    static String voegToe(Context c, byte[] data, String bestandsnaam, String levId, String levNaam) throws Exception {
        if (data == null || !Facturen.isPdf(data)) throw new Exception("Dit is geen PDF");
        JSONObject lev = levId == null || levId.isEmpty() ? null : Facturen.leverancier(c, levId);
        String naamLev = lev != null ? lev.optString("naam") : levNaam == null ? "" : levNaam.trim();
        if (naamLev.isEmpty()) throw new Exception("Kies of vul de leverancier in");
        if (naamLev.length() > 80) throw new Exception("De naam van de leverancier is te lang");
        String sha = AppData.sha256(data);
        if (bestandsnaam != null && bestandsnaam.length() > 120) bestandsnaam = bestandsnaam.substring(0, 110) + ".pdf";
        synchronized (Facturen.LOCK) { if (alle(c).has(sha)) throw new Exception("Deze factuur staat al in het dossier"); }
        String naam = Facturen.veiligeNaam(bestandsnaam == null || bestandsnaam.trim().isEmpty() ? naamLev + " " + sha.substring(0, 8) : bestandsnaam.trim());
        if (!naam.toLowerCase(Locale.ROOT).endsWith(".pdf")) naam += ".pdf";
        JSONObject l = lev != null ? lev : new JSONObject().put("id", HANDMATIG).put("naam", naamLev).put("soort", "hand");
        JSONObject app;
        try (FacturenKluis.Stuk st = FacturenKluis.tijdelijk(c, data, naam)) { // versleuteld in de documentenkluis (anders leesbaar, zoals vroeger)
            app = Facturen.opslaan(c, l, data, naam, st.f, sha);
            if (app.has("pad")) naam = new File(app.getString("pad")).getName(); // leesbaar bewaard (geen kluis): de echte naam
            Facturen.Pdf p = new Facturen.Pdf(data, naam, sha, null, new JSONObject().put("toegevoegd", true));
            nieuw(c, l, p, naam, st.f, app, null, null);
        }
        if (lev == null) werkBij(c, sha, new JSONObject().put("leverancierNaam", naamLev));
        synchronized (Facturen.LOCK) {
            if (!alle(c).has(sha)) { // niet in het dossier gekomen: ook niet in de app laten staan
                try { FacturenKluis.weg(c, new JSONObject().put("plekken", new JSONObject().put("app", app))); } catch (Exception ignored) { }
                throw new Exception("Toevoegen aan het dossier lukt niet");
            }
        }
        return sha;
    }

    /**
     * Een bonnetje in het dossier: de PDF (gemaakt van de foto's, of het gekozen bestand) versleuteld in de documentenkluis
     * (Facturen/Bonnetjes) en de gegevens die Rene controleerde (Bonnetjes.velden). Geeft de SHA-256.
     */
    static String voegBonToe(Context c, byte[] pdf, JSONObject velden) throws Exception {
        if (pdf == null || !Facturen.isPdf(pdf)) throw new Exception(Taal.T("Dit is geen PDF"));
        JSONObject v = Bonnetjes.velden(velden);
        String sha = AppData.sha256(pdf);
        synchronized (Facturen.LOCK) { if (alle(c).has(sha)) throw new Exception(Taal.T("Dit bonnetje staat al in het dossier")); }
        String naam = Facturen.veiligeNaam("Bon " + v.optString("datum") + " " + v.optString("winkel") + " " + sha.substring(0, 8));
        if (naam.length() > 110) naam = naam.substring(0, 110);
        naam += ".pdf";
        JSONObject l = new JSONObject().put("id", Bonnetjes.BON).put("naam", v.optString("winkel")).put("soort", "bon");
        JSONObject app;
        try (FacturenKluis.Stuk st = FacturenKluis.tijdelijk(c, pdf, naam)) {
            app = Facturen.opslaan(c, l, pdf, naam, st.f, sha);
            if (app.has("pad")) naam = new File(app.getString("pad")).getName();
            JSONObject s = new JSONObject()
                    .put("sha", sha).put("naam", naam).put("origineel", naam).put("grootte", pdf.length)
                    .put("leverancier", Bonnetjes.BON).put("leverancierNaam", v.optString("winkel")).put("soort", "bon")
                    .put("opgehaald", System.currentTimeMillis()).put("bron", new JSONObject().put("soort", "bon"))
                    .put("plekken", new JSONObject().put("app", app)).put("verzonden", new JSONObject()).put("meta", Bonnetjes.meta(v));
            synchronized (Facturen.LOCK) {
                JSONObject all = alle(c);
                all.put(sha, s);
                bewaar(c, all);
            }
            FacturenKluis.bijwerken(c, s);
        }
        synchronized (Facturen.LOCK) {
            if (!alle(c).has(sha)) {
                try { FacturenKluis.weg(c, new JSONObject().put("plekken", new JSONObject().put("app", app))); } catch (Exception ignored) { }
                throw new Exception(Taal.T("Bewaren in het dossier lukt niet"));
            }
        }
        return sha;
    }

    /**
     * Een factuur uit het dossier en uit de app weghalen (kopieën in je backup-map, Drive of mail blijven staan).
     * opnieuw = de app mag hem de volgende keer weer ophalen; anders onthoudt de leverancier dat hij hem al had.
     */
    static void verwijder(Context c, String sha, boolean opnieuw) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject all = alle(c), s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            FacturenRun r = FacturenRun.LOPEND.get();
            if (r != null && (r.id.equals(s.optString("leverancier")) || r.id.equals(s.optString("via")))) throw new Exception("Er worden nu facturen opgehaald; probeer het straks nog een keer");
            onthoudVerzonden(c, new JSONObject().put(sha, s));
            FacturenKluis.weg(c, s); // uit de documentenkluis (of het oude bestand); lukt dat niet, dan blijft alles staan
            all.remove(sha);
            bewaar(c, all);
            String lev = s.optString("via", "").isEmpty() ? s.optString("leverancier") : s.optString("via"); // uit de mail: de mailbron onthoudt wat hij had
            if (opnieuw && !lev.isEmpty() && !HANDMATIG.equals(lev)) {
                JSONObject t = Facturen.toestand(c, lev), vw = t.optJSONObject("verwerkt");
                if (vw != null && vw.has(sha)) { vw.remove(sha); Facturen.werkBij(c, lev, new JSONObject().put("verwerkt", vw)); }
            }
        }
    }

    /** Bezig met alles weghalen: dan start er geen ophalen of aanleveren (die controleren dit na hun eigen vlag). */
    static final java.util.concurrent.atomic.AtomicBoolean WEGHALEN = new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * Welke kopieën de app zelf zette en die bij "alles weghalen" weg moeten: per plek (map = backup-map, lok = map op de
     * telefoon, gd = Google Drive) {sha, plek, uri of id}. Elk bestand één keer (twee facturen kunnen naar hetzelfde
     * bestand wijzen); alleen content://-uri's en geldige Drive-id's. In de app zelf en mail (ec) tellen niet. Zuiver (getest).
     */
    static JSONArray doelen(JSONObject alles) throws Exception {
        JSONArray uit = new JSONArray();
        java.util.HashSet<String> gehad = new java.util.HashSet<>();
        for (Iterator<String> it = alles.keys(); it.hasNext(); ) {
            String sha = it.next();
            JSONObject s = alles.optJSONObject(sha), pl = s == null ? null : s.optJSONObject("plekken");
            if (pl == null) continue;
            for (String k : new String[]{"map", "lok"}) {
                JSONObject p = pl.optJSONObject(k); String u = p == null ? "" : p.optString("uri", "");
                if (!u.startsWith("content://") || !gehad.add(u)) continue;
                uit.put(new JSONObject().put("sha", sha).put("plek", k).put("uri", u));
            }
            JSONObject gd = pl.optJSONObject("gd"); String id = gd == null ? "" : gd.optString("id", "");
            if (FacturenDrive.geldigId(id) && gehad.add("gd:" + id)) uit.put(new JSONObject().put("sha", sha).put("plek", "gd").put("id", id));
        }
        return uit;
    }

    /** Bestaat dit document (nog)? Op Android 9 en ouder geeft deleteDocument bij een verdwenen bestand alleen false. */
    private static boolean bestaat(Context c, android.net.Uri u) {
        try (android.database.Cursor cu = c.getContentResolver().query(u, new String[]{android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
            return cu != null && cu.moveToFirst();
        } catch (IllegalArgumentException e) { return false; }
        catch (Exception e) { // de provider meldt "niet gevonden" soms verpakt; anders (geen toegang meer) telt het als niet gelukt
            String m = e + " " + e.getCause();
            return !(m.contains("FileNotFound") || m.toLowerCase(Locale.ROOT).contains("not found"));
        }
    }

    /**
     * Echt alles weg: eerst de opgeslagen kopieën (backup-map, map op de telefoon, Google Drive; alleen de bestanden die
     * de app zelf daar zette en in het dossier staan), daarna het dossier leeg zoals bij reset. Lukt een kopie niet (geen
     * verbinding, Google niet gekoppeld, geen toegang meer tot de map), dan blijft het dossier staan zodat je het opnieuw
     * kunt proberen; wat wel weg is, gaat uit het dossier. Mail die al verstuurd is (Eigen Cloud, aanleveren) kan niet
     * terug. Geeft {aantal, weg, mislukt, nietGevonden, leeg}. Netwerk: niet op de hoofdthread.
     */
    static JSONObject allesWeg(Context c) throws Exception {
        if (!WEGHALEN.compareAndSet(false, true)) throw new Exception("Er wordt al weggehaald; even wachten");
        try {
            if (FacturenRun.LOPEND.get() != null) throw new Exception("Er worden nu facturen opgehaald; probeer het straks nog een keer");
            if (FacturenAanlever.BEZIG.get()) throw new Exception("Er wordt nu aangeleverd; probeer het straks nog een keer");
            if (FacturenIndeling.BEZIG.get()) throw new Exception("De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer");
            JSONArray d;
            synchronized (Facturen.LOCK) { d = doelen(alle(c)); }
            int weg = 0, mislukt = 0, niet = 0;
            JSONArray klaar = new JSONArray(); // {sha, plek} die weg zijn (of er al niet meer waren)
            for (int i = 0; i < d.length(); i++) {
                JSONObject x = d.getJSONObject(i);
                boolean ok;
                if (x.has("uri")) {
                    android.net.Uri u = android.net.Uri.parse(x.getString("uri"));
                    if (!bestaat(c, u)) { niet++; ok = true; }
                    else {
                        try { ok = android.provider.DocumentsContract.deleteDocument(c.getContentResolver(), u); }
                        catch (java.io.FileNotFoundException e) { ok = true; niet++; klaar.put(x); continue; }
                        catch (Exception e) { ok = false; }
                        if (ok) weg++; else mislukt++;
                    }
                } else {
                    try { FacturenDrive.verwijder(c, x.getString("id")); ok = true; weg++; }
                    catch (Exception e) {
                        // 404: al weg, of gemaakt met een ander Google-project (dan kan de app er niet meer bij)
                        ok = String.valueOf(e.getMessage()).contains("niet (meer) gevonden");
                        if (ok) niet++; else mislukt++;
                    }
                }
                if (ok) klaar.put(x);
            }
            if (mislukt > 0) { // wat weg is uit het dossier halen, de rest laten staan om het opnieuw te proberen
                synchronized (Facturen.LOCK) {
                    JSONObject all = alle(c);
                    for (int i = 0; i < klaar.length(); i++) {
                        JSONObject x = klaar.getJSONObject(i), s = all.optJSONObject(x.optString("sha")), pl = s == null ? null : s.optJSONObject("plekken");
                        if (pl != null) pl.remove(x.optString("plek"));
                    }
                    bewaar(c, all);
                }
                return new JSONObject().put("weg", weg).put("mislukt", mislukt).put("nietGevonden", niet).put("leeg", false);
            }
            int n = reset(c);
            App.log(c, "FACTUREN", "alles weggehaald");
            return new JSONObject().put("aantal", n).put("weg", weg).put("mislukt", 0).put("nietGevonden", niet).put("leeg", true);
        } finally { WEGHALEN.set(false); }
    }

    /**
     * Opnieuw beginnen: het hele dossier leeg, de facturen in de app weg, bij elke leverancier vergeten wat al
     * was opgehaald (de volgende keer begint hij weer bij het begin van de periode) en het aanleveren vergeten. Kopieën in
     * je backup-map, op Drive en in de mail blijven staan; instellingen (leveranciers, ontvangers, koppelingen) ook.
     */
    static int reset(Context c) throws Exception {
        int n;
        synchronized (Facturen.LOCK) {
            if (FacturenRun.LOPEND.get() != null) throw new Exception("Er worden nu facturen opgehaald; probeer het straks nog een keer");
            if (FacturenAanlever.BEZIG.get()) throw new Exception("Er wordt nu aangeleverd; probeer het straks nog een keer");
            if (FacturenIndeling.BEZIG.get()) throw new Exception("De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer");
            JSONObject alles = alle(c);
            n = alles.length();
            onthoudVerzonden(c, alles); // wat al bij de accountant is, gaat na opnieuw ophalen niet nog een keer
            JSONArray l = Facturen.lijst(c);
            for (int i = 0; i < l.length(); i++) {
                String id = l.getJSONObject(i).optString("id");
                Facturen.werkBij(c, id, new JSONObject().put("verwerkt", new JSONObject()).put("lastOk", 0).put("lastTry", 0)
                        .put("mailSinds", 0).put("mailMeer", false).put("log", new JSONArray()).put("nieuw", 0).put("msg", "").put("ok", true)
                        .put("heelPogingen", 0).put("gedekt", 0).put("mailFouten", 0));
            }
            FacturenKluis.allesWeg(c); // de facturen in de documentenkluis
            File pdf = new File(Facturen.dir(c), "pdf");
            File[] mappen = pdf.listFiles();
            if (mappen != null) for (File m : mappen) {
                File[] fs = m.listFiles();
                if (fs != null) for (File f : fs) f.delete();
                m.delete();
            }
            JsonFileStore.delete(oud(c));
            cache = null;
            leesFout = false; // bewust leegmaken: het oude dossier is niet meer nodig
            if (file(c).exists() && !file(c).delete()) throw new Exception("Het dossier wissen lukt niet");
            bewaar(c, new JSONObject());
            JSONObject a = FacturenAanlever.data(c);
            a.put("toestand", new JSONObject()).put("log", new JSONArray());
            FacturenAanlever.bewaarData(c, a);
        }
        App.log(c, "FACTUREN", "dossier leeggemaakt");
        return n;
    }

    /** De facturen in de app van deze leverancier zijn weg (leverancier verwijderd): in het dossier noteren. */
    static void appWeg(Context c, String levId) {
        synchronized (Facturen.LOCK) {
            try {
                JSONObject all = alle(c);
                for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                    JSONObject s = all.optJSONObject(it.next());
                    if (s == null || !levId.equals(s.optString("leverancier"))) continue;
                    JSONObject app = s.optJSONObject("plekken") == null ? null : s.optJSONObject("plekken").optJSONObject("app");
                    if (app != null) app.put("weg", System.currentTimeMillis());
                }
                bewaar(c, all);
            } catch (Exception e) { App.misLog(c, "FACTUREN", "dossier bijwerken", e); }
        }
    }

    /** Eerste keer: de facturen die al eerder opgehaald zijn (toestand → verwerkt) overnemen. */
    static JSONObject overnemen(Context c) throws Exception {
        JSONObject items = new JSONObject(), toestand = Facturen.toestand(c);
        for (Iterator<String> it = toestand.keys(); it.hasNext(); ) {
            String id = it.next();
            JSONObject t = toestand.optJSONObject(id), vw = t == null ? null : t.optJSONObject("verwerkt");
            JSONObject lev = Facturen.leverancier(c, id);
            if (vw == null) continue;
            for (Iterator<String> j = vw.keys(); j.hasNext(); ) {
                String sha = j.next();
                JSONObject r = vw.optJSONObject(sha);
                if (r == null || r.optBoolean("buiten") || r.optBoolean("overgeslagen") || r.optBoolean("geenFactuur")) continue; // buiten de periode of overgeslagen: niet bewaard
                String bij = r.optString("l", id); // uit de mail: bij de leverancier waar hij hoort
                JSONObject levBij = bij.equals(id) ? lev : Facturen.leverancier(c, bij);
                File f = new File(Facturen.pdfDir(c, bij), r.optString("n"));
                JSONObject plekken = new JSONObject();
                if (f.isFile()) plekken.put("app", new JSONObject().put("pad", f.getAbsolutePath()).put("t", r.optLong("t")));
                for (String k : new String[]{"map", "lok", "gd", "ec"}) if (r.optBoolean(k)) plekken.put(k, new JSONObject().put("t", r.optLong("t")));
                JSONObject s = new JSONObject().put("sha", sha).put("naam", r.optString("n")).put("origineel", r.optString("o", r.optString("n")))
                        .put("grootte", f.isFile() ? f.length() : 0).put("leverancier", bij).put("leverancierNaam", levBij == null ? bij : levBij.optString("naam"))
                        .put("opgehaald", r.optLong("t")).put("bron", new JSONObject().put("soort", lev == null ? "" : lev.optString("soort", "website")))
                        .put("plekken", plekken).put("verzonden", new JSONObject()).put("meta", herken(r.optString("n")).put("bron", "herkend"));
                if (!bij.equals(id)) s.put("via", id);
                items.put(sha, s);
            }
        }
        return items;
    }

    /**
     * Versie van het herkennen: gaat omhoog als herken() beter wordt, dan wordt alles nog een keer gelezen. 5 (wens van Rene,
     * 11-12-2026: "een proces dat alles nog een keer checkt wat al geïmporteerd is"): alles opnieuw, de PDF is de bron (een
     * oude waarde die nu niet meer gevonden wordt gaat weg), scans met de tekstherkenning, en wat Rene zelf invulde per veld.
     */
    static final int HERKEN_VERSIE = 5;

    /** De velden die uit de factuur herkend worden (en die Rene per veld zelf kan invullen: meta.zelf). */
    static final String[] VELDEN = {"nummer", "datum", "bedrag", "btw", "vervaldatum"};

    /** Er wordt nu gelezen (herkenAlle): met de hand (de knop in het dossier) of op de achtergrond (FacturenJob). */
    static final java.util.concurrent.atomic.AtomicBoolean LEZEN = new java.util.concurrent.atomic.AtomicBoolean(false);

    /** Staat er in het dossier iets wat (opnieuw) gelezen moet worden en kan deze telefoon tekst uit een PDF lezen? */
    static boolean moetLezen(Context c) {
        if (!PdfDoc.canText()) return false;
        JSONObject all = alle(c);
        for (Iterator<String> it = all.keys(); it.hasNext(); ) { JSONObject s = all.optJSONObject(it.next()); if (s != null && !Bonnetjes.isBon(s) && opnieuwLezen(s)) return true; }
        return false;
    }

    /**
     * Vulde Rene dit veld zelf in? meta.zelf = de velden die hij zelf aanpaste. Van vroeger (bron "zelf" zonder die lijst:
     * Bewaren maakte alles "zelf", ook als hij alleen een notitie typte) telt elk ingevuld veld als zelf. (zonder Android)
     */
    static boolean zelfVeld(JSONObject m, String k) {
        if (m == null) return false;
        JSONArray z = m.optJSONArray("zelf");
        if (z != null) { for (int i = 0; i < z.length(); i++) if (k.equals(z.optString(i))) return true; return false; }
        return "zelf".equals(m.optString("bron")) && !m.optString(k).isEmpty();
    }

    /** Alle herkende velden zelf ingevuld: dan valt er niets meer te herkennen. */
    static boolean alleZelf(JSONObject m) { for (String k : VELDEN) if (!zelfVeld(m, k)) return false; return true; }

    /** "zelf" als alles wat er staat door Rene is ingevuld, "herkend" als er iets herkends bij is, anders "". */
    static String bronVan(JSONObject m) {
        boolean iets = false, herkend = false, zelf = false;
        for (String k : VELDEN) {
            boolean z = zelfVeld(m, k);
            if (z) zelf = true;
            if (!m.optString(k).isEmpty()) { iets = true; if (!z) herkend = true; }
        }
        return herkend ? "herkend" : iets || zelf ? "zelf" : "";
    }

    /** Moet deze factuur (opnieuw) gelezen worden? Een oudere herkenning: ja, behalve als Rene alles zelf invulde. (zonder Android) */
    static boolean opnieuwLezen(JSONObject s) {
        if (Bonnetjes.isBon(s)) return false;
        JSONObject m = s.optJSONObject("meta");
        if (m == null) return true;
        if (m.optInt("versie") >= HERKEN_VERSIE) return false;
        return !alleZelf(m);
    }

    static int gevuld(JSONObject m) { int n = 0; if (m != null) for (String k : VELDEN) if (!m.optString(k).isEmpty()) n++; return n; }

    /** Zijn er velden anders dan eerst? */
    static boolean anders(JSONObject oud, JSONObject nieuw) {
        for (String k : VELDEN) if (!(oud == null ? "" : oud.optString(k)).equals(nieuw == null ? "" : nieuw.optString(k))) return true;
        return false;
    }

    /** Zoals aanvullen(oud, nieuw, false): wat nu niet gevonden wordt, blijft van de vorige keer. */
    static JSONObject aanvullen(JSONObject oud, JSONObject nieuw) throws Exception { return aanvullen(oud, nieuw, false); }

    /**
     * Opnieuw herkend. Wat Rene zelf invulde (zelfVeld) blijft altijd. Voor de rest gaat de nieuwe herkenning voor. gelezen =
     * er was tekst uit de factuur: dan is de PDF de bron en gaat een oude waarde die nu niet meer gevonden wordt weg (bijv.
     * een verkeerde datum van een oudere herkenning). Niet gelezen: wat er stond blijft (behalve een factuurnummer dat niet
     * klopt). Categorie, notitie en betaald blijven altijd. (zonder Android)
     */
    static JSONObject aanvullen(JSONObject oud, JSONObject nieuw, boolean gelezen) throws Exception {
        JSONObject m = oud == null ? new JSONObject() : new JSONObject(oud.toString());
        JSONArray zelf = new JSONArray();
        for (String k : VELDEN) {
            if (zelfVeld(oud, k)) { zelf.put(k); continue; }
            String v = nieuw.optString(k);
            if (!v.isEmpty()) m.put(k, v);
            else if (gelezen || "nummer".equals(k) && !geldigNummer(m.optString(k))) m.remove(k);
        }
        if (zelf.length() > 0) m.put("zelf", zelf); else m.remove("zelf");
        m.put("bron", bronVan(m)).put("versie", HERKEN_VERSIE);
        return m;
    }

    /** Ontbrekende of oudere gegevens opnieuw lezen (zie herkenAlle(c, vanJob, alles)). */
    static int herkenAlle(Context c) throws Exception { return herkenAlle(c, false, false); }

    static int herkenAlle(Context c, boolean vanJob) throws Exception { return herkenAlle(c, vanJob, false); }

    /** Per groep van PER_KEER lezen en bewaren: stopt de taak (vanJob en FacturenJob.gestopt), dan blijft wat al gelezen is. */
    static final int PER_KEER = 10;

    /** Hoe lang de tekstherkenning over één gescande factuur mag doen. */
    static final long OCR_MS = 30_000L;

    /**
     * De facturen in het dossier opnieuw lezen (de tekst van de PDF, Android 15+; een scan met de tekstherkenning) en de
     * gegevens verbeteren: bij een oudere herkenning (opnieuwLezen), of alles = elke factuur (de knop Alles opnieuw
     * controleren). Wat Rene zelf invulde blijft. Geeft het aantal facturen waarbij er iets veranderde.
     */
    static int herkenAlle(Context c, boolean vanJob, boolean alles) throws Exception {
        java.util.List<String> lezen = new java.util.ArrayList<>();
        synchronized (Facturen.LOCK) {
            JSONObject all = alle(c);
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String sha = it.next();
                JSONObject s = all.optJSONObject(sha);
                if (s != null && !Bonnetjes.isBon(s) && (alles ? !alleZelf(s.optJSONObject("meta")) : opnieuwLezen(s))) lezen.add(sha);
            }
        }
        if (lezen.isEmpty()) return 0;
        JSONObject leren = FacturenLeren.alles(c);
        String zout = leren.optString("zout");
        int veranderd = 0;
        for (int van = 0; van < lezen.size(); van += PER_KEER) {
            if (vanJob && FacturenJob.gestopt) break;
            java.util.Map<String, JSONObject> nieuw = new java.util.LinkedHashMap<>();
            java.util.Map<String, Boolean> gelezen = new java.util.HashMap<>();
            java.util.Map<String, JSONObject> herkenning = new java.util.HashMap<>();
            JSONObject all0 = alle(c);
            for (String sha : lezen.subList(van, Math.min(lezen.size(), van + PER_KEER))) { // buiten het slot: PDF's lezen duurt even
                if (vanJob && FacturenJob.gestopt) break; // wat al gelezen is, wordt hieronder bewaard
                JSONObject s = all0.optJSONObject(sha);
                if (s == null) continue;
                try {
                    String tekst;
                    boolean[] heel = {false};
                    try (FacturenKluis.Stuk st = FacturenKluis.open(c, s)) { tekst = st == null ? "" : tekstOfScan(c, st.f, vanJob, heel); }
                    String levId = s.optString("leverancier");
                    JSONObject geleerd = FacturenLeren.leert(levId) ? leren.optJSONObject("lev").optJSONObject(levId) : null, hoe = new JSONObject();
                    JSONObject m = herken(tekst + "\n" + naamZonderSha(s.optString("origineel"), s.optString("sha")) + "\n" + naamZonderSha(s.optString("naam"), s.optString("sha")), geleerd, hoe);
                    nieuw.put(sha, m);
                    gelezen.put(sha, heel[0]); // alleen helemaal gelezen tekst mag een oude waarde weghalen
                    JSONObject bron = s.optJSONObject("bron") == null ? new JSONObject() : s.optJSONObject("bron");
                    boolean uitDeMail = "mail".equals(bron.optString("soort")) && !Bonnetjes.isBon(s);
                    JSONObject soort = uitDeMail ? FacturenSoort.beoordeel(tekst, m, bron.optString("bijlage", s.optString("origineel")), bron.optString("onderwerp"), geleerd) : new JSONObject();
                    JSONObject h = new JSONObject().put("hoe", hoe).put("t", System.currentTimeMillis()).put("versie", HERKEN_VERSIE);
                    if (soort.length() > 0) h.put("soort", soort.optString("soort")).put("score", soort.optInt("score")).put("redenen", soort.optJSONArray("redenen"));
                    herkenning.put(sha, h);
                    FacturenLeren.log(c, FacturenLeren.logDocument("opnieuw", bron.optString("soort"), m, hoe, uitDeMail ? soort : null, !tekst.trim().isEmpty(), FacturenLeren.levHash(zout, levId)));
                } catch (Throwable e) {
                    // Eén document dat niet te lezen is: wat er stond blijft, maar met deze versie (anders elke keer opnieuw)
                    nieuw.put(sha, new JSONObject());
                    FacturenLeren.log(c, "opnieuw: lezen lukte niet (" + e.getClass().getSimpleName() + ")");
                }
            }
            int nu = 0, weg = 0;
            synchronized (Facturen.LOCK) {
                JSONObject all = alle(c);
                for (java.util.Map.Entry<String, JSONObject> e : nieuw.entrySet()) {
                    JSONObject s = all.optJSONObject(e.getKey());
                    if (s == null || (alles ? alleZelf(s.optJSONObject("meta")) : !opnieuwLezen(s))) continue; // intussen met de hand aangepast
                    JSONObject oud = s.optJSONObject("meta"), m = aanvullen(oud, e.getValue(), Boolean.TRUE.equals(gelezen.get(e.getKey())));
                    if (anders(oud, m)) { veranderd++; nu++; }
                    for (String k : VELDEN) if (oud != null && !oud.optString(k).isEmpty() && m.optString(k).isEmpty()) weg++;
                    s.put("meta", m);
                    JSONObject h = herkenning.get(e.getKey()); // het oordeel over al bewaarde documenten is alleen voor het logboek
                    if (h != null) s.put("herkenning", h);
                }
                bewaar(c, all);
                for (String sha : nieuw.keySet()) { JSONObject s = all.optJSONObject(sha); if (s != null) FacturenKluis.bijwerken(c, s); }
            }
            FacturenLeren.log(c, "opnieuw: " + nieuw.size() + " gelezen, " + nu + " verbeterd, " + weg + " velden leeg" + (alles ? " (alles)" : ""));
        }
        return veranderd;
    }

    /**
     * De tekst van een factuur: uit de PDF, en is dat (vrijwel) niets (een scan), dan met de tekstherkenning op de telefoon
     * (de eerste twee pagina's, hooguit OCR_MS; vanJob: ook tot de taak moet stoppen). Alleen in het geheugen. volledig[0]
     * (mag null) = de tekst is helemaal gelezen (PDF-tekst, of de tekstherkenning kwam binnen de tijd door alle pagina's):
     * alleen dan mag opnieuw lezen een oude waarde weghalen.
     */
    static String tekstOfScan(Context c, File f, boolean vanJob, boolean[] volledig) {
        String t = tekst(f);
        if (volledig != null) volledig[0] = t.trim().length() >= 40;
        if (t.trim().length() >= 40 || c == null || !PdfDoc.canText()) return t;
        try {
            int blz = PdfCompare.paginas(f);
            final long tot = android.os.SystemClock.elapsedRealtime() + OCR_MS;
            final boolean[] gestopt = {false}; // eenmaal gestopt blijft gestopt (een nieuwe taak zet FacturenJob.gestopt weer uit)
            java.util.function.BooleanSupplier door = () -> { if (vanJob && FacturenJob.gestopt) gestopt[0] = true; return !gestopt[0] && android.os.SystemClock.elapsedRealtime() < tot; };
            String o = BetalenBridge.leesTekst(c, new PdfCompare.Slot(f, "factuur", Math.min(blz, 2), true, "", 0), door);
            if (volledig != null) volledig[0] = door.getAsBoolean() && o.trim().length() >= 40;
            return o.trim().length() > t.trim().length() ? o : t;
        } catch (Throwable e) { return t; }
    }

    // ================= factuurgegevens herkennen (zonder Android: getest in FacturenTest) =================

    private static final String MAAND = "(jan(?:uari)?|feb(?:ruari)?|mrt|maart|apr(?:il)?|mei|jun(?:i)?|jul(?:i)?|aug(?:ustus)?|sep(?:t(?:ember)?)?|okt(?:ober)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?|"
            + "january|february|march|april|may|june|july|august|september|october|november|december)";

    /** Een factuurnummer: met cijfers (minstens 4), geen datum, geen bestandsnaam en geen stukje controlegetal van de app. */
    static boolean geldigNummer(String n) {
        if (n == null) return false;
        String v = n.trim();
        if (v.length() < 4 || v.length() > 30 || v.toLowerCase(Locale.ROOT).endsWith(".pdf")) return false;
        if (v.replaceAll("\\D", "").length() < 4) return false;
        if (v.matches("\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|(19|20)\\d{2}[-_.](0[1-9]|1[0-2])")) return false; // datum of jaar-maand
        if (v.matches("[0-9a-f]{8}") && v.matches(".*[a-f].*")) return false; // de eerste 8 tekens van de SHA-256 in onze bestandsnamen
        return !v.matches("(?i)(NL)?\\d{2}[A-Z]{4}\\d{10}"); // geen IBAN
    }

    // Namen van velden zoals ze op facturen staan (ook in een kopregel van een tabel, met de waarden op de regel eronder)
    static final String L_NUMMER = "factuur[ -]?nummer|factuur[ -]?nr\\.?|factuurnr\\.?|fact\\.? ?nr\\.?|nummer factuur|nota[ -]?nummer|nota[ -]?nr\\.?|notanr\\.?|invoice (?:number|no\\.?|nr\\.?|id)|invoice ?#|invoice-?nr\\.?|rechnungs?[ -]?(?:nummer|nr\\.?)|rechnung nr\\.?|documentnummer|creditnota ?nummer|creditnotanummer|factuur ?id|factuurreferentie";
    static final String L_DATUM = "factuurdatum|factuur datum|notadatum|documentdatum|datum factuur|invoice date|rechnungsdatum|datum";
    static final String L_VERVAL = "uiterste betaaldatum|uiterlijk betalen(?: op| voor)?|vervaldatum|betaaldatum|due date|payment due";
    static final String L_ANDERS = "leverdatum|subtotaal|totaal excl\\.?(?: btw)?|totaal btw|btw|klant ?nummer|klantnr\\.?|klant ?id|debiteur ?nummer|debiteurnr\\.?|relatie ?nummer|relatienr\\.?|contract ?nummer|order ?nummer|ordernr\\.?|bestel ?nummer|referentie|uw referentie|periode|betalingskenmerk|btw[- ]?nummer|kvk[- ]?nummer|iban|pagina";
    static final String L_BEDRAG = "totaal te betalen|te betalen|totaalbedrag|totaal incl\\.?(?: btw)?|factuurbedrag|totaal";
    static final String DATUMWAARDE = "\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}|\\d{1,2} " + "(?:jan(?:uari)?|feb(?:ruari)?|mrt|maart|apr(?:il)?|mei|jun(?:i)?|jul(?:i)?|aug(?:ustus)?|sep(?:t(?:ember)?)?|okt(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.? \\d{4}|\\d{4}-\\d{2}-\\d{2}";
    /** Een datum zoals op facturen, ook "5 okt 2026" en "05-okt-26". */
    static final String DATUM_RUIM = "(?:" + DATUMWAARDE + "|\\d{1,2}[-/. ](?:" + MAAND + ")\\.?[-/. ]\\d{2,4})";
    private static final String BEDRAGWAARDE = "(?:€|eur)?\\s?-?\\d{1,3}(?:\\.\\d{3})*,\\d{2}(?![\\d])|(?:€|eur)?\\s?-?\\d+\\.\\d{2}(?![\\d.])";

    /**
     * Een tabel met een kopregel (bijv. "Factuurnummer  Factuurdatum  Vervaldatum") en de waarden op de regel eronder:
     * per kolom de waarde in dezelfde volgorde. Vult alleen wat nog ontbreekt.
     */
    private static void kopregels(String t, JSONObject m, JSONObject hoe) throws Exception {
        String[] regels = t.split("\\r?\\n");
        Pattern lab = Pattern.compile("(?i)(?<![a-z])(?:(" + L_VERVAL + ")|(" + L_NUMMER + ")|(" + L_DATUM + ")|(" + L_ANDERS + ")|(" + L_BEDRAG + "))(?![a-z])");
        Pattern waarde = Pattern.compile("(?i)(" + DATUMWAARDE + ")|(" + BEDRAGWAARDE + ")|([A-Z0-9][A-Z0-9./-]*)");
        for (int i = 0; i + 1 < regels.length; i++) {
            java.util.List<String> soorten = new java.util.ArrayList<>();
            Matcher x = lab.matcher(regels[i]);
            int eind = 0;
            while (x.find()) {
                soorten.add(x.group(1) != null ? "vervaldatum" : x.group(2) != null ? "nummer" : x.group(3) != null ? "datum" : x.group(5) != null ? "bedrag" : "");
                eind = x.end();
            }
            if (soorten.size() < 2 || regels[i].substring(eind).matches(".*\\d.*")) continue; // geen kopregel (er staan al waarden in)
            String volgende = "";
            for (int j = i + 1; j < Math.min(regels.length, i + 3) && volgende.trim().isEmpty(); j++) volgende = regels[j];
            java.util.List<String> waarden = new java.util.ArrayList<>();
            Matcher w = waarde.matcher(volgende);
            while (w.find()) waarden.add(w.group().trim());
            if (waarden.size() != soorten.size()) continue;
            for (int k = 0; k < soorten.size(); k++) {
                String soort = soorten.get(k), v = waarden.get(k);
                if (soort.isEmpty() || !m.optString(soort).isEmpty()) continue;
                if (soort.equals("nummer") && geldigNummer(v)) { m.put("nummer", v.replaceAll("[./-]+$", "")); hoe.put("nummer", "tabel"); }
                else if (soort.equals("datum") || soort.equals("vervaldatum")) { String d = datum(v); if (d != null) { m.put(soort, d); hoe.put(soort, "tabel"); } }
                else if (soort.equals("bedrag")) { String b = bedrag(v); if (b != null) { m.put("bedrag", b); hoe.put("bedrag", "tabel"); } }
            }
        }
    }

    /**
     * Een blok namen onder elkaar met de waarden in een tweede blok eronder (zo geeft een PDF met twee kolommen zijn tekst
     * vaak terug): "Factuurnummer / Factuurdatum / Klantnummer" en daarna "F-2026-12 / 5-10-2026 / 4711". Per regel één naam,
     * minstens twee, en direct daarna evenveel regels met elk één waarde. Vult alleen wat nog ontbreekt.
     */
    private static void blokken(String t, JSONObject m, JSONObject hoe) throws Exception {
        String[] regels = t.split("\\r?\\n");
        Pattern lab = Pattern.compile("(?i)^\\s*(?:(" + L_VERVAL + ")|(" + L_NUMMER + ")|(" + L_DATUM + ")|(" + L_ANDERS + ")|(" + L_BEDRAG + "))\\s*[:#.]?\\s*$");
        Pattern waarde = Pattern.compile("(?i)^\\s*(?:€|eur)?\\s*(" + DATUM_RUIM + "|" + BEDRAGWAARDE + "|[A-Z0-9][A-Z0-9./ -]{0,30}[A-Z0-9])\\s*$");
        for (int i = 0; i < regels.length; i++) {
            java.util.List<String> soorten = new java.util.ArrayList<>();
            int j = i;
            for (; j < regels.length; j++) {
                Matcher x = lab.matcher(regels[j]);
                if (!x.find()) break;
                soorten.add(x.group(1) != null ? "vervaldatum" : x.group(2) != null ? "nummer" : x.group(3) != null ? "datum" : x.group(5) != null ? "bedrag" : "");
            }
            if (soorten.size() < 2 || j + soorten.size() > regels.length) { i = Math.max(i, j - 1); continue; }
            java.util.List<String> waarden = new java.util.ArrayList<>();
            for (int k = 0; k < soorten.size(); k++) { Matcher w = waarde.matcher(regels[j + k]); if (!w.find()) break; waarden.add(w.group(1).trim()); }
            if (waarden.size() != soorten.size()) { i = j - 1; continue; }
            for (int k = 0; k < soorten.size(); k++) {
                String soort = soorten.get(k), v = waarden.get(k);
                if (soort.isEmpty() || !m.optString(soort).isEmpty()) continue;
                if (soort.equals("nummer")) { String n = v.replaceAll("[./-]+$", ""); if (geldigNummer(n) && datum(n) == null) { m.put("nummer", n); hoe.put("nummer", "blok"); } }
                else if (soort.equals("datum") || soort.equals("vervaldatum")) { String d = datum(v); if (d != null) { m.put(soort, d); hoe.put(soort, "blok"); } }
                else if (soort.equals("bedrag")) { String b = bedrag(v); if (b != null) { m.put("bedrag", b); hoe.put("bedrag", "blok"); } }
            }
            i = j + soorten.size() - 1;
        }
    }

    /** Onze eigen bestandsnaam zonder het stukje controlegetal ("… f59e6964.pdf"), zodat dat nooit als nummer telt. */
    static String naamZonderSha(String n, String sha) {
        if (n == null) return "";
        if (sha == null || sha.length() < 8) return n;
        return n.replace(" " + sha.substring(0, 8) + ".pdf", ".pdf");
    }

    /** Factuurnummer, -datum, totaalbedrag, btw en uiterste betaaldatum uit de tekst van een factuur (of de bestandsnaam). */
    static JSONObject herken(String tekst) { return herken(tekst, null, null); }

    /**
     * Zoals herken(tekst), met wat Tools bij deze leverancier geleerd heeft (FacturenLeren: dat gaat voor) en in hoe per
     * veld met welke regel het gevonden is (vaste woorden voor het logboek: tabel, blok, label, factuur, sterk, datum, naam,
     * te-betalen, totaal, bedrag, btw, geleerd).
     */
    static JSONObject herken(String tekst, JSONObject geleerd, JSONObject hoe) {
        JSONObject m = new JSONObject();
        if (hoe == null) hoe = new JSONObject();
        if (tekst == null) return m;
        String t = tekst.replace('\u00a0', ' ').replace('\t', ' ').replace('\r', ' ');
        try {
            kopregels(t, m, hoe); // eerst tabellen (kopregel met de waarden eronder): daar hoort elke waarde bij zijn eigen kolom
            blokken(t, m, hoe); // namen onder elkaar met de waarden in een blok eronder (twee kolommen)
            // Naam en waarde op dezelfde regel, of een naam alleen op zijn regel met de waarde eronder. Een nummer met een
            // spatie erin ("2026 0012") alleen als de rest van de regel daarna leeg is.
            Matcher x = Pattern.compile("(?im)(?:(?<![a-z])(?:" + L_NUMMER + ")[ :#.]{1,6}|^[ ]*(?:" + L_NUMMER + ")[ :#.]*\\n\\s*)([A-Z0-9][A-Z0-9./-]{2,30}(?: [0-9]{2,10}(?=[ ]*$))?)").matcher(t);
            while (!m.has("nummer") && x.find()) { String n = x.group(1).replaceAll("[./-]+$", ""); if (geldigNummer(n) && datum(n) == null) { m.put("nummer", n); hoe.put("nummer", "label"); } }
            if (!m.has("nummer")) { // alleen "Factuur 123456" (niet in onze eigen bestandsnaam met controlegetal)
                x = Pattern.compile("(?i)\\b(?:factuur|invoice|nota|rechnung)[\\s:#.]{1,4}([A-Z]{0,4}[-/]?\\d[A-Z0-9/-]{3,29})\\b").matcher(t);
                while (x.find()) { String n = x.group(1).replaceAll("[./-]+$", ""); if (geldigNummer(n) && datum(n) == null) { m.put("nummer", n); hoe.put("nummer", "factuur"); break; } }
            }
            String d = m.has("datum") ? m.optString("datum") : null;
            String wv = "(" + DATUMWAARDE + "|\\d{1,2}[-/. ](?:" + MAAND + ")[-/. ]\\d{2,4})";
            String sterk = "factuurdatum|factuur datum|notadatum|documentdatum|datum factuur|invoice date|rechnungsdatum";
            if (d == null) { x = Pattern.compile("(?im)(?:(?<![a-z])(?:" + sterk + ")[ :]{1,6}|^[ ]*(?:" + sterk + ")[ :]*\\n\\s*)" + wv).matcher(t); if (x.find()) { d = datum(x.group(1)); if (d != null) hoe.put("datum", "sterk"); } }
            if (d == null) {
                x = Pattern.compile("(?im)(?:(?<![a-z])(?<!due |payment |verval |uiterste |betaal |betalings|lever |geboorte|order|bestel)(?:datum|date)[ :]{1,6}|^[ ]*(?:datum|date)[ :]*\\n\\s*)" + wv).matcher(t);
                if (x.find()) { d = datum(x.group(1)); if (d != null) hoe.put("datum", "datum"); }
            }
            if (d != null) m.put("datum", d);
            String verval = "uiterste betaaldatum|uiterlijk betalen(?: op| voor)?|te betalen (?:voor|v\\u00f3\\u00f3r|uiterlijk)|vervaldatum|betaaldatum|due date|payment due";
            x = Pattern.compile("(?imu)(?:(?<![a-z])(?:" + verval + ")[ :]{1,6}|^[ ]*(?:" + verval + ")[ :]*\\n\\s*)" + wv).matcher(t);
            if (!m.has("vervaldatum") && x.find()) { String v = datum(x.group(1)); if (v != null) { m.put("vervaldatum", v); hoe.put("vervaldatum", "label"); } }
            // Bedrag: eerst wat "te betalen" / "totaal incl." heet, dan een gewoon "totaal" (niet excl. btw of totaal btw),
            // dan "bedrag"; telkens de laatste (meestal het eindbedrag); nooit een stukje van een datum
            String getal = "(?:€|eur|euro)?\\s*(-?\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|-?\\d+[.,]\\d{2})(?![\\d]|[.,]\\d)";
            String[] soorten = {
                    "(?<![a-z])(?:totaal te betalen|te betalen|totaalbedrag|totaal incl\\.?(?: btw)?|totaal inclusief(?: btw)?|factuurbedrag|amount due|total due|total amount)(?![a-z])",
                    "(?<![a-z])(?:totaal|total)(?![a-z])(?!\\s*(?:excl|exclusief|btw|vat|ex\\b))",
                    "(?<![a-z])bedrag(?![a-z])"};
            String best = null, regel = null;
            String[] regelNamen = {"te-betalen", "totaal", "bedrag"};
            for (int si = 0; si < soorten.length; si++) {
                if (m.has("bedrag") || best != null) break;
                x = Pattern.compile("(?i)" + soorten[si] + "[^\\d€\\n]{0,30}(?:\\n[^\\d€\\n]{0,10})?" + getal).matcher(t);
                while (x.find()) { best = x.group(1); regel = regelNamen[si]; }
            }
            if (best != null) { String bd = bedrag(best); if (bd != null) { m.put("bedrag", bd); hoe.put("bedrag", regel); } }
            x = Pattern.compile("(?i)(?<![a-z])(?<!excl\\. |incl\\. |excl |incl |exclusief |inclusief )(?:totaal )?(?:btw|vat|omzetbelasting)(?![a-z-])(?:\\s*\\d{1,2}(?:[.,]\\d)?\\s*%)?[^\\d€\\n]{0,15}(?:€|eur)?\\s*(\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|\\d+\\.\\d{2})(?![\\d]|[.,]\\d)").matcher(t);
            if (!m.has("btw") && x.find()) { String bd = bedrag(x.group(1)); if (bd != null) { m.put("btw", bd); hoe.put("btw", "btw"); } }
            // Als laatste: een datum in de bestandsnaam (2026-10)
            if (!m.has("datum")) { x = Pattern.compile("\\b(20\\d{2})[-_.](0[1-9]|1[0-2])(?:[-_.](0[1-9]|[12]\\d|3[01]))?\\b").matcher(t); if (x.find()) { m.put("datum", x.group(1) + "-" + x.group(2) + "-" + (x.group(3) == null ? "01" : x.group(3))); hoe.put("datum", "naam"); } }
            FacturenLeren.pasToe(m, t, geleerd, hoe); // wat Rene bij deze leverancier verbeterde, gaat voor
        } catch (Exception ignored) { }
        return m;
    }

    /** "1.234,56" / "1234.56" / "12,5" → "1234,56" (Nederlandse schrijfwijze), of null. */
    static String bedrag(String s) {
        if (s == null) return null;
        String v = s.replaceAll("[€\\s]|eur|EUR", "").trim();
        if (v.matches("-?\\d{1,3}(\\.\\d{3})+(,\\d{1,2})?")) v = v.replace(".", "");
        else if (v.matches("-?\\d{1,3}(,\\d{3})+(\\.\\d{1,2})?")) v = v.replace(",", "");
        v = v.replace(',', '.');
        if (!v.matches("-?\\d+(\\.\\d{1,2})?")) return null;
        try { return String.format(Locale.ROOT, "%.2f", Double.parseDouble(v)).replace('.', ','); } catch (Exception e) { return null; }
    }

    /** "5-10-2026", "05/10/26", "5 oktober 2026", "2026-10-05" → "2026-10-05", of null. */
    static String datum(String s) {
        if (s == null) return null;
        String v = s.trim().toLowerCase(Locale.ROOT).replaceAll("([a-z])\\.", "$1").replaceAll("\\s+", " ");
        Matcher m = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})").matcher(v);
        if (m.matches()) return v;
        m = Pattern.compile("(\\d{1,2})[-/. ]([a-z]+|\\d{1,2})[-/. ](\\d{2,4})").matcher(v);
        if (!m.matches()) return null;
        int dag = Integer.parseInt(m.group(1)), jaar = Integer.parseInt(m.group(3));
        if (jaar < 100) jaar += 2000;
        int maand;
        if (m.group(2).matches("\\d+")) maand = Integer.parseInt(m.group(2));
        else {
            String[] nl = {"jan", "feb", "m", "apr", "mei", "jun", "jul", "aug", "sep", "o", "nov", "dec"};
            String w = m.group(2);
            maand = 0;
            if (w.startsWith("mrt") || w.startsWith("maa") || w.startsWith("mar")) maand = 3;
            else if (w.startsWith("okt") || w.startsWith("oct")) maand = 10;
            else if (w.startsWith("may")) maand = 5;
            else for (int i = 0; i < nl.length; i++) if (nl[i].length() > 1 && w.startsWith(nl[i])) maand = i + 1;
            if (w.startsWith("ma") && maand == 0) maand = 3;
        }
        if (maand < 1 || maand > 12 || dag < 1 || dag > 31 || jaar < 2000 || jaar > 2100) return null;
        return String.format(Locale.ROOT, "%04d-%02d-%02d", jaar, maand, dag);
    }

    /** De tekst van de eerste twee pagina's (Android 15+), of "". */
    static String tekst(File f) {
        if (!PdfDoc.canText()) return "";
        try (PdfDoc d = new PdfDoc(f, f.getName(), null)) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Math.min(2, d.count); i++) b.append(d.text(i)).append('\n');
            return b.length() > 20000 ? b.substring(0, 20000) : b.toString();
        } catch (Throwable e) { return ""; }
    }

    // ================= CSV voor de boekhouding =================

    static String cel(String s) {
        String v = s == null ? "" : s.replace("\r", " ").replace("\n", " ");
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(,\\d+)?")) v = "'" + v; // geen formules in Excel
        return v.matches(".*[;\"].*") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    /** Het dossier als CSV (puntkomma, met BOM, voor Excel): één regel per factuur. */
    static String csv(JSONObject items) {
        StringBuilder b = new StringBuilder("\ufeffOpgehaald;Leverancier;Bestand;Factuurnummer;Factuurdatum;Bedrag;Btw;Uiterste betaaldatum;Betaald op;Categorie;Notitie;Bron;Afzender;Onderwerp;Plekken;Aangeleverd;SHA-256;Btw 21%;Btw 9%;Btw 0%;Betaalwijze\r\n");
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) { JSONObject s = items.optJSONObject(it.next()); if (s != null) l.add(s); }
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.optLong("opgehaald"), y.optLong("opgehaald")));
        for (JSONObject s : l) {
            JSONObject m = s.optJSONObject("meta") == null ? new JSONObject() : s.optJSONObject("meta");
            JSONObject bron = s.optJSONObject("bron") == null ? new JSONObject() : s.optJSONObject("bron");
            StringBuilder plekken = new StringBuilder(), aan = new StringBuilder();
            JSONObject p = s.optJSONObject("plekken");
            if (p != null) for (Iterator<String> it = p.keys(); it.hasNext(); ) { String k = it.next(); JSONObject x = p.optJSONObject(k); if (x != null && x.optLong("weg") == 0) plekken.append(plekken.length() > 0 ? ", " : "").append(PLEK.containsKey(k) ? PLEK.get(k) : k); }
            JSONObject v = s.optJSONObject("verzonden");
            if (v != null) for (Iterator<String> it = v.keys(); it.hasNext(); ) { JSONObject x = v.optJSONObject(it.next()); if (x != null && x.optBoolean("ok")) aan.append(aan.length() > 0 ? ", " : "").append(x.optString("naam")).append(" (").append(df.format(new java.util.Date(x.optLong("t")))).append(")"); }
            b.append(cel(df.format(new java.util.Date(s.optLong("opgehaald"))))).append(';').append(cel(s.optString("leverancierNaam"))).append(';').append(cel(s.optString("naam"))).append(';')
                    .append(cel(m.optString("nummer"))).append(';').append(cel(m.optString("datum"))).append(';').append(cel(m.optString("bedrag"))).append(';').append(cel(m.optString("btw"))).append(';')
                    .append(cel(m.optString("vervaldatum"))).append(';').append(cel(m.optString("betaald"))).append(';')
                    .append(cel(m.optString("categorie"))).append(';').append(cel(m.optString("notitie"))).append(';').append(cel(bron.optString("soort"))).append(';')
                    .append(cel(bron.optString("afzender"))).append(';').append(cel(bron.optString("onderwerp"))).append(';').append(cel(plekken.toString())).append(';')
                    .append(cel(aan.toString())).append(';').append(s.optString("sha")).append(';') // nieuwe kolommen achteraan: een sjabloon dat op kolomnummer leest blijft kloppen
                    .append(cel(m.optString("btw21"))).append(';').append(cel(m.optString("btw9"))).append(';').append(cel(m.optString("btw0"))).append(';')
                    .append(cel(Bonnetjes.betaalNaam(m.optString("betaalwijze")))).append("\r\n");
        }
        return b.toString();
    }

    static final java.util.Map<String, String> PLEK = new java.util.LinkedHashMap<>();
    static {
        PLEK.put("app", "in de app"); PLEK.put("lok", "map op de telefoon"); PLEK.put("map", "backup-map");
        PLEK.put("gd", "Google Drive"); PLEK.put("ec", "Eigen Cloud");
    }

    /** CSV in de map op de telefoon (of de backup-map): Facturen/dossier.csv. Geeft waar het staat. */
    static String exporteer(Context c) throws Exception {
        String csv = csv(alle(c));
        File tmp = new File(Facturen.dir(c), "dossier.csv.tmp");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
        try {
            android.net.Uri tree = Facturen.lokaleMap(c);
            if (tree != null && DoelMap.hasGrant(c.getContentResolver(), tree)) { Facturen.naarBoom(c, tree, "", "", "dossier.csv", tmp, true); return "de map op je telefoon (dossier.csv)"; }
            tree = DoelMap.destUri(c);
            if (tree == null) throw new Exception("Kies eerst een map op je telefoon of een backup-map");
            Facturen.naarBoom(c, tree, "", Facturen.MAP, "dossier.csv", tmp, true);
            return "je backup-map (Facturen/dossier.csv)";
        } finally { tmp.delete(); }
    }

    /** De kopie van een factuur in de app zelf (facturen/pdf/…), om hem in een andere tool te gebruiken (Bron). */
    static File appBestand(Context c, String sha) throws Exception {
        JSONObject s = alle(c).optJSONObject(sha == null ? "" : sha);
        JSONObject app = s == null || s.optJSONObject("plekken") == null ? null : s.optJSONObject("plekken").optJSONObject("app");
        if (app == null || app.has("weg") || app.optString("pad").isEmpty()) throw new Exception(Taal.T("Deze factuur staat niet meer in de app"));
        File d = new File(Facturen.dir(c), "pdf").getCanonicalFile(), f = new File(app.optString("pad")).getCanonicalFile();
        if (!f.getPath().startsWith(d.getPath() + File.separator) || !f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf"))
            throw new Exception(Taal.T("Deze factuur staat niet meer in de app"));
        return f;
    }

    /** Een kort overzicht voor het scherm: [{…stuk, zonder grote velden}], nieuwste eerst. */
    static JSONArray lijst(Context c) {
        JSONArray out = new JSONArray();
        JSONObject all = alle(c);
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) { JSONObject s = all.optJSONObject(it.next()); if (s != null) l.add(s); }
        java.util.Collections.sort(l, (x, y) -> Long.compare(y.optLong("opgehaald"), x.optLong("opgehaald")));
        for (JSONObject s : l) out.put(s);
        return out;
    }
}
