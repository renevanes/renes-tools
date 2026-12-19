package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Leveranciers uit de mail beheren: goedkeuren (Klopt), samenvoegen (ook "Hoort bij" een website-leverancier),
 * overslaan, één factuur naar een andere leverancier (met "Onthoud dit voor deze afzender": een regel) en eenmalig
 * herindelen van de facturen die vroeger allemaal onder de mailbron stonden. Bestanden in de app verhuizen mee;
 * kopieën buiten de app (backup-map, telefoon, Drive) blijven waar ze zijn.
 */
final class FacturenIndeling {
    private FacturenIndeling() { }

    static final int VERSIE = 1;
    static final AtomicBoolean BEZIG = new AtomicBoolean(false);

    /**
     * Iets aan de indeling veranderen: nooit tegelijk met ophalen, aanleveren, het dossier leegmaken of een andere indeling
     * (die controleren BEZIG na hun eigen vlag). Na afloop BEZIG vrijgeven.
     */
    private static void begin() throws Exception {
        if (!BEZIG.compareAndSet(false, true)) throw new Exception("De facturen uit je mail worden nu ingedeeld; probeer het straks nog een keer");
        String fout = FacturenRun.LOPEND.get() != null ? "Er worden nu facturen opgehaald; probeer het straks nog een keer"
                : FacturenAanlever.BEZIG.get() ? "Er wordt nu aangeleverd; probeer het straks nog een keer"
                : FacturenDossier.WEGHALEN.get() ? "Het dossier wordt nu leeggemaakt; probeer het straks nog een keer" : null;
        if (fout != null) { BEZIG.set(false); throw new Exception(fout); }
    }

    /** De leveranciers, of een fout als het bestand onleesbaar is (dan nooit een lege lijst wegschrijven). */
    private static JSONArray leveranciers(Context c) throws Exception {
        JSONArray levs = Facturen.leveranciers(c);
        if (levs == null) throw new Exception("De opgeslagen leveranciers zijn niet leesbaar");
        return levs;
    }

    private static JSONObject uitMail(JSONArray levs, String id) throws Exception {
        JSONObject l = Facturen.zoek(levs, id);
        if (l == null) throw new Exception("Leverancier niet gevonden");
        if (!Facturen.uitMail(l)) throw new Exception("Dit kan alleen bij een leverancier uit je mail");
        return l;
    }

    /** Klopt: de nieuwe leverancier is goed zo (geen label Nieuw en geen voorstel meer). */
    static void klopt(Context c, String id) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject l = uitMail(Facturen.lijst(c), id);
            l.put("nieuw", false).put("voorstel", "");
            Facturen.bewaar(c, l, null);
        }
    }

    /**
     * Overslaan (aan) of terugzetten (uit). ookUitDossier: de facturen die er al zijn ook uit het dossier en de app halen.
     * Geeft bij overslaan hoeveel er weg zijn, bij terugzetten hoeveel overgeslagen facturen de volgende keer alsnog komen.
     */
    static int overslaan(Context c, String id, boolean aan, boolean ookUitDossier) throws Exception {
        begin();
        try {
            int n = 0;
            synchronized (Facturen.LOCK) {
                JSONObject l = uitMail(leveranciers(c), id);
                l.put("overslaan", aan).put("nieuw", false);
                Facturen.bewaar(c, l, null);
                if (aan && ookUitDossier) {
                    JSONObject all = FacturenDossier.alle(c);
                    List<String> shas = new ArrayList<>();
                    for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); JSONObject s = all.optJSONObject(k); if (s != null && id.equals(s.optString("leverancier"))) shas.add(k); }
                    for (String sha : shas) { FacturenDossier.verwijder(c, sha, false); n++; } // niet opnieuw ophalen: de mailbron onthoudt ze
                }
                if (!aan) {
                    java.util.Set<String> bronnen = new java.util.HashSet<>();
                    JSONArray levs = leveranciers(c);
                    for (int i = 0; i < levs.length(); i++) { JSONObject x = levs.optJSONObject(i); if (x != null && "mail".equals(x.optString("soort"))) bronnen.add(x.optString("id")); }
                    JSONObject t = Facturen.toestand(c); n = terug(t, id, bronnen); if (n > 0) Facturen.bewaarToestand(c, t);
                    // Een regel uit Genegeerd (verwijderd en geblokkeerd): weg; de volgende mail van deze afzender is weer Te beoordelen
                    if (l.optBoolean("negeer")) Facturen.verwijder(c, id);
                }
            }
            return n;
        } finally { BEZIG.set(false); }
    }

    /**
     * Terugzetten: de mailbronnen vergeten wat ze van deze leverancier oversloegen en zoeken de volgende keer de hele
     * periode af (wat al binnen is, komt niet dubbel). Weggehaalde facturen blijven weg. bronnen = de mailbronnen die er
     * nu zijn (van een weggehaalde komt niets). Zuiver (getest); geeft het aantal.
     */
    static int terug(JSONObject t, String id, java.util.Set<String> bronnen) throws Exception {
        int n = 0;
        for (Iterator<String> it = t.keys(); it.hasNext(); ) {
            String bron = it.next();
            if (!bronnen.contains(bron)) continue;
            JSONObject tb = t.optJSONObject(bron), vw = tb == null ? null : tb.optJSONObject("verwerkt");
            if (vw == null) continue;
            int was = n;
            for (Iterator<String> j = vw.keys(); j.hasNext(); ) {
                JSONObject r = vw.optJSONObject(j.next());
                if (r != null && r.optBoolean("overgeslagen") && id.equals(r.optString("l"))) { j.remove(); n++; }
            }
            if (n > was) tb.put("lastOk", 0).put("mailSinds", 0).put("mailMeer", false).put("heelPogingen", 0);
        }
        return n;
    }

    /**
     * Een dossierstuk bij een andere leverancier zetten (in het geheugen: all = het dossier, t = de hele toestand).
     * Het bestand in de app verhuist naar de map van die leverancier; de mailbron onthoudt waar hij nu staat.
     */
    static void zetBij(Context c, JSONObject all, JSONObject t, String sha, JSONObject naar) throws Exception {
        JSONObject s = all.optJSONObject(sha);
        if (s == null) return;
        String naarId = naar.optString("id");
        File f = FacturenKluis.oudBestand(c, s), nf = null; // nog niet omgezet: het oude bestand verhuist mee
        if (f != null) nf = Facturen.verplaats(f, Facturen.pdfDir(c, naarId), f.getName()); // eerst het bestand: lukt dat niet, dan blijft alles zoals het was
        s.put("leverancier", naarId).put("leverancierNaam", naar.optString("naam"));
        if (nf != null) {
            s.getJSONObject("plekken").getJSONObject("app").put("pad", nf.getAbsolutePath());
            s.put("naam", nf.getName());
        }
        FacturenKluis.bijwerken(c, s); // in de kluis: naar de map van die leverancier
        String via = s.optString("via");
        JSONObject tb = via.isEmpty() ? null : t.optJSONObject(via), vw = tb == null ? null : tb.optJSONObject("verwerkt");
        JSONObject rec = vw == null ? null : vw.optJSONObject(sha);
        if (rec != null) {
            if (naarId.equals(via)) rec.remove("l"); else rec.put("l", naarId);
            if (nf != null) rec.put("n", nf.getName());
            rec.remove("s"); // de oude map per afzender: voortaan de map van de leverancier
        }
    }

    /**
     * Eén factuur (met de documenten die erbij horen) bij een andere leverancier zetten. onthoud = voortaan komen
     * facturen van deze afzender ook daar (een regel: het adres, of bij een platform de naam; de nummers uit de PDF gaan mee).
     */
    static int verplaats(Context c, String sha, String naarId, boolean onthoud) throws Exception {
        begin();
        try { return verplaatsNu(c, sha, naarId, onthoud); } finally { BEZIG.set(false); }
    }

    private static int verplaatsNu(Context c, String sha, String naarId, boolean onthoud) throws Exception {
        JSONObject km;
        int n = 0;
        synchronized (Facturen.LOCK) {
            JSONArray levs = leveranciers(c);
            JSONObject naar = Facturen.zoek(levs, naarId);
            if (naar == null || "mail".equals(naar.optString("soort"))) throw new Exception("Leverancier niet gevonden");
            JSONObject all = FacturenDossier.alle(c), s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            if (s.optString("via").isEmpty()) throw new Exception("Alleen facturen uit je mail kunnen naar een andere leverancier");
            km = s.optJSONObject("kenmerken");
            String van = s.optString("leverancier");
            Map<String, String> g = FacturenDossier.groepen(all);
            String groep = g.get(sha);
            List<String> shas = new ArrayList<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject x = all.optJSONObject(k);
                if (k.equals(sha) || groep != null && groep.equals(g.get(k)) && x != null && van.equals(x.optString("leverancier")) && !x.optString("via").isEmpty()) shas.add(k);
            }
            // De regel eerst controleren (zoals bij bewaren): gaat die mis, dan is er nog niets verplaatst
            JSONArray lijst = onthoud && km != null && regel(levs, naarId, km, FacturenHerken.platforms(c)) ? Facturen.normaalAlle(levs) : null;
            JSONObject t = Facturen.toestand(c);
            Exception fout = null;
            for (String k : shas) { try { zetBij(c, all, t, k, naar); n++; } catch (Exception e) { fout = e; break; } }
            FacturenDossier.bewaar(c, all); // ook als het halverwege misging: wat verplaatst is, klopt in het dossier
            Facturen.bewaarToestand(c, t);
            if (fout != null) throw fout;
            if (lijst != null) Facturen.schrijfAlle(c, lijst);
        }
        return n;
    }

    /**
     * De regel "deze afzender hoort bij naar": het adres (bij een platform de naam, of het domein van het antwoordadres;
     * nooit het adres van het platform zelf, dat delen alle winkels daar) en de nummers uit de PDF bij naar, en weg bij de
     * andere leveranciers (anders wint daar een oude regel). platforms = de maildomeinen van platforms. Zuiver (getest).
     * Geeft true als er iets veranderde.
     */
    static boolean regel(JSONArray levs, String naarId, JSONObject km, java.util.Set<String> platforms) throws Exception {
        JSONObject naar = Facturen.zoek(levs, naarId);
        if (naar == null || km == null || FacturenHerken.NIET_HERKEND.equals(naarId)) return false;
        List<String[]> wat = new ArrayList<>();
        String soort = km.optString("soort"), adres = km.optString("adres"), domein = km.optString("domein"), naam = km.optString("naam").toLowerCase(Locale.ROOT);
        boolean platform = km.optBoolean("platform") || platforms.contains(FacturenHerken.domein(adres));
        if ("platform".equals(soort)) { if (!naam.isEmpty()) wat.add(new String[]{"namen", naam}); }
        else if ("eigen".equals(soort)) { } // Rene's eigen adres: alleen de nummers
        else if (platform) { if ("domein".equals(soort) && !domein.isEmpty() && !platforms.contains(domein)) wat.add(new String[]{"domeinen", domein}); }
        else if (!adres.isEmpty()) wat.add(new String[]{"afzenders", adres});
        for (String s : FacturenHerken.NUMMERS) for (String x : FacturenHerken.lijst(km.optJSONArray(s))) wat.add(new String[]{s, x});
        boolean bij = false;
        for (int i = 0; i < levs.length(); i++) {
            JSONObject l = levs.optJSONObject(i);
            if (l == null || l == naar || l.optJSONObject("herken") == null) continue;
            for (String[] w : wat) {
                JSONArray a = l.getJSONObject("herken").optJSONArray(w[0]);
                if (a == null) continue;
                JSONArray n = new JSONArray();
                for (int j = 0; j < a.length(); j++) if (!w[1].equals(a.optString(j))) n.put(a.optString(j)); else bij = true;
                l.getJSONObject("herken").put(w[0], n);
            }
        }
        JSONObject h = naar.optJSONObject("herken");
        if (h == null) { h = new JSONObject(); naar.put("herken", h); }
        for (String[] w : wat) {
            JSONArray a = h.optJSONArray(w[0]);
            if (a == null) { a = new JSONArray(); h.put(w[0], a); }
            if (FacturenHerken.lijst(a).contains(w[1]) || a.length() >= ("afzenders".equals(w[0]) ? 30 : "domeinen".equals(w[0]) ? 20 : FacturenHerken.MAX)) continue;
            a.put(w[1]);
            bij = true;
        }
        if (Facturen.uitMail(naar) && naar.optBoolean("nieuw")) { naar.put("nieuw", false); bij = true; }
        return bij;
    }

    /** id vervangen in een lijst met ids (zonder dubbele). Zuiver. */
    static boolean vervang(JSONArray ids, String van, String naar) throws Exception {
        if (ids == null) return false;
        boolean bij = false, heeft = false;
        JSONArray n = new JSONArray();
        for (int i = 0; i < ids.length(); i++) {
            String x = ids.optString(i);
            if (x.equals(van)) { bij = true; x = naar; }
            if (x.equals(naar)) { if (heeft) continue; heeft = true; }
            n.put(x);
        }
        if (!bij) return false;
        while (ids.length() > 0) ids.remove(0);
        for (int i = 0; i < n.length(); i++) ids.put(n.get(i));
        return true;
    }

    /**
     * Samenvoegen: alles van van (een leverancier uit de mail) gaat naar naar (uit de mail, of een website: "Hoort bij").
     * Herkenning, dossier, bestanden in de app, wat de mailbron onthoudt en de keuzes bij Aanleveren gaan mee; van verdwijnt.
     */
    static int samenvoegen(Context c, String vanId, String naarId) throws Exception {
        if (vanId.equals(naarId)) throw new Exception("Kies een andere leverancier");
        begin();
        try { int n = samenvoegenNu(c, vanId, naarId); FacturenLeren.samenvoegen(c, vanId, naarId); return n; } finally { BEZIG.set(false); }
    }

    private static int samenvoegenNu(Context c, String vanId, String naarId) throws Exception {
        int n = 0;
        synchronized (Facturen.LOCK) {
            JSONArray levs = leveranciers(c);
            JSONObject van = uitMail(levs, vanId), naar = Facturen.zoek(levs, naarId);
            if (naar == null || "mail".equals(naar.optString("soort"))) throw new Exception("Leverancier niet gevonden");
            JSONObject h = FacturenHerken.samen(FacturenHerken.herken(naar), FacturenHerken.herken(van));
            if (h.length() > 0) naar.put("herken", h);
            if (Facturen.uitMail(naar)) {
                JSONArray b = naar.optJSONArray("bronnen");
                if (b == null) { b = new JSONArray(); naar.put("bronnen", b); }
                for (String x : FacturenHerken.lijst(van.optJSONArray("bronnen"))) if (!FacturenHerken.lijst(b).contains(x)) b.put(x);
                if (vanId.equals(naar.optString("voorstel"))) naar.put("voorstel", "");
            }
            // De nieuwe lijst (van weg, voorstellen die naar van wezen naar naar) eerst controleren: dan gaat niets half
            JSONArray rest = new JSONArray();
            for (int i = 0; i < levs.length(); i++) {
                JSONObject l = levs.optJSONObject(i);
                if (l == null || l == van) continue;
                if (vanId.equals(l.optString("voorstel"))) l.put("voorstel", l == naar ? "" : naarId);
                rest.put(l);
            }
            JSONArray lijst = Facturen.normaalAlle(rest);
            // dossier en bestanden in de app
            JSONObject all = FacturenDossier.alle(c), t = Facturen.toestand(c);
            List<String> shas = new ArrayList<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); JSONObject s = all.optJSONObject(k); if (s != null && vanId.equals(s.optString("leverancier"))) shas.add(k); }
            Exception fout = null;
            for (String k : shas) { try { zetBij(c, all, t, k, naar); n++; } catch (Exception e) { fout = e; break; } }
            if (fout != null) { // wat verplaatst is, klopt; van blijft staan met de rest (nog een keer proberen)
                FacturenDossier.bewaar(c, all);
                Facturen.bewaarToestand(c, t);
                throw fout;
            }
            // wat de mailbronnen onthouden (ook overgeslagen facturen)
            for (Iterator<String> it = t.keys(); it.hasNext(); ) {
                JSONObject tb = t.optJSONObject(it.next()), vw = tb == null ? null : tb.optJSONObject("verwerkt");
                if (vw == null) continue;
                for (Iterator<String> j = vw.keys(); j.hasNext(); ) { JSONObject r = vw.optJSONObject(j.next()); if (r != null && vanId.equals(r.optString("l"))) r.put("l", naarId); }
            }
            t.remove(vanId);
            FacturenDossier.bewaar(c, all);
            Facturen.bewaarToestand(c, t);
            // Aanleveren: wie van aangevinkt had, krijgt naar
            JSONObject a = FacturenAanlever.data(c);
            JSONArray ol = a.optJSONArray("lijst");
            boolean ontv = false;
            for (int i = 0; ol != null && i < ol.length(); i++) { JSONObject o = ol.optJSONObject(i); if (o != null) ontv |= vervang(o.optJSONArray("leveranciers"), vanId, naarId); }
            if (ontv) FacturenAanlever.bewaarData(c, a);
            Facturen.schrijfAlle(c, lijst);
            File d = Facturen.pdfDir(c, vanId);
            File[] over = d.listFiles();
            if (over == null || over.length == 0) d.delete();
        }
        return n;
    }

    // ================= verwijderen en blokkeren (Genegeerd) =================

    /**
     * Waarop Rene een afzender kan blokkeren: {domeinen, adressen, namen}. Uit de herkenning van de leverancier en de
     * kenmerken van zijn facturen (kms). Het domein van een gratis mailadres of factuurplatform telt niet (dat zou iedereen
     * tegenhouden); bij een platform telt de naam. Zuiver (getest).
     */
    static JSONObject blokKeuzes(JSONObject lev, List<JSONObject> kms, FacturenHerken.Kennis k) throws Exception {
        java.util.LinkedHashSet<String> dom = new java.util.LinkedHashSet<>(), adr = new java.util.LinkedHashSet<>(), nm = new java.util.LinkedHashSet<>();
        if (lev != null) {
            JSONObject h = FacturenHerken.herken(lev);
            for (String x : FacturenHerken.lijst(h.optJSONArray("afzenders"))) (x.contains("@") ? adr : dom).add(x);
            dom.addAll(FacturenHerken.lijst(h.optJSONArray("domeinen")));
            nm.addAll(FacturenHerken.lijst(h.optJSONArray("namen")));
        }
        for (JSONObject km : kms) {
            if (km == null) continue;
            String soort = km.optString("soort"), a = km.optString("adres"), d = km.optString("domein"), n = km.optString("naam").toLowerCase(Locale.ROOT).trim();
            if ("eigen".equals(soort) || a.isEmpty() && d.isEmpty() && n.isEmpty()) continue;
            if (km.optBoolean("platform")) { if (!n.isEmpty()) nm.add(n); if ("domein".equals(soort) && !d.isEmpty()) dom.add(d); continue; }
            if (!a.isEmpty() && !k.adressen.contains(a)) adr.add(a);
            if ("domein".equals(soort) && !d.isEmpty()) dom.add(d);
        }
        JSONArray jd = new JSONArray(), ja = new JSONArray(), jn = new JSONArray();
        for (String d : dom) if (!k.platforms.contains(d) && !k.freemail.contains(d) && jd.length() < 5) jd.put(d);
        for (String a : adr) if (ja.length() < 8) ja.put(a);
        for (String n : nm) if (jn.length() < 5) jn.put(n);
        return new JSONObject().put("domeinen", jd).put("adressen", ja).put("namen", jn);
    }

    /** De keuzes voor een leverancier uit de mail (id), of voor de afzender van één factuur (sha). */
    static JSONObject blokKeuzes(Context c, String id, String sha) throws Exception {
        JSONObject all = FacturenDossier.alle(c), lev = null;
        List<JSONObject> kms = new ArrayList<>();
        if (!sha.isEmpty()) {
            JSONObject s = all.optJSONObject(sha);
            if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
            kms.add(s.optJSONObject("kenmerken"));
        } else {
            lev = uitMail(leveranciers(c), id);
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                JSONObject s = all.optJSONObject(it.next());
                if (s != null && id.equals(s.optString("leverancier")) && kms.size() < 200) kms.add(s.optJSONObject("kenmerken"));
            }
        }
        return blokKeuzes(lev, kms, FacturenHerken.kennis(c));
    }

    /** De regel die een afzender tegenhoudt: een adres of domein (afzenders: gaat voor alles) of een naam bij een platform. */
    static JSONObject blokRegel(String soort, String waarde) throws Exception {
        String w = waarde == null ? "" : waarde.trim();
        if (w.isEmpty()) throw new Exception("Vul een mailadres of domein in");
        if ("naam".equals(soort)) return FacturenHerken.herkenNormaal(new JSONObject().put("namen", new JSONArray().put(w)));
        if ("adres".equals(soort) || "domein".equals(soort)) {
            if ("adres".equals(soort) != w.contains("@")) throw new Exception("adres".equals(soort) ? "Vul een mailadres in" : "Vul een domein in, zoals winkel.nl");
            return FacturenHerken.herkenNormaal(new JSONObject().put("afzenders", new JSONArray().put(w)));
        }
        throw new Exception("Kies wat je wilt blokkeren");
    }

    /**
     * Een regel die te veel tegenhoudt weigeren: een gratis maildomein of factuurplatform (dan alles van iedereen daar) of
     * Rene's eigen adres of domein (dan alles wat hij doorstuurt). Zuiver (getest).
     */
    static void nietTeBreed(JSONObject regel, FacturenHerken.Kennis k) throws Exception {
        for (String w : FacturenHerken.lijst(regel.optJSONArray("afzenders"))) {
            String d = w.contains("@") ? FacturenHerken.domein(w) : w;
            if (k.adressen.contains(w)) throw new Exception("Dit is je eigen adres: dat kun je niet negeren");
            if (!w.contains("@") && (k.freemail.contains(d) || k.platforms.contains(d))) throw new Exception("Dit domein gebruiken veel afzenders (gratis mail of een factuurplatform): kies een los adres of de naam");
            if (!w.contains("@")) for (String a : k.adressen) if (FacturenHerken.regelPast(w, a)) throw new Exception("Dit is het domein van je eigen adres: kies een los adres");
        }
    }

    /** De waarde van een regel (het adres, domein of de naam), om hem bij andere leveranciers weg te halen. */
    private static String regelWaarde(JSONObject regel) {
        List<String> a = FacturenHerken.lijst(regel.optJSONArray("afzenders"));
        if (!a.isEmpty()) return a.get(0);
        List<String> n = FacturenHerken.lijst(regel.optJSONArray("namen"));
        return n.isEmpty() ? "" : n.get(0);
    }

    /**
     * Een regel bij alle andere leveranciers weghalen (anders kan een eerdere leverancier in de lijst hem nog winnen).
     * Zuiver (getest); geeft true als er iets veranderde.
     */
    static boolean regelElders(JSONArray levs, String behalve, JSONObject regel) throws Exception {
        String w = regelWaarde(regel);
        if (w.isEmpty()) return false;
        boolean iets = false;
        for (int i = 0; i < levs.length(); i++) {
            JSONObject l = levs.optJSONObject(i), h = l == null || l.optString("id").equals(behalve) ? null : l.optJSONObject("herken");
            if (h == null) continue;
            for (String soort : new String[]{"afzenders", "namen"}) {
                JSONArray a = h.optJSONArray(soort);
                if (a == null) continue;
                JSONArray n = new JSONArray();
                for (String x : FacturenHerken.lijst(a)) if (!x.equalsIgnoreCase(w)) n.put(x);
                if (n.length() != a.length()) { h.put(soort, n); iets = true; }
            }
        }
        return iets;
    }

    /**
     * Verwijderen en blokkeren (keuze van Rene): de leverancier uit de mail wordt een regel in Genegeerd (alleen de gekozen
     * afzender, domein of naam, zonder nummers), en zijn facturen gaan uit het dossier en de app. Geeft hoeveel facturen weg zijn.
     */
    static int verwijderEnBlokkeer(Context c, String id, String soort, String waarde) throws Exception {
        if (FacturenHerken.NIET_HERKEND.equals(id)) throw new Exception("Niet herkend kun je niet blokkeren: zet de facturen bij een leverancier of verwijder ze");
        JSONObject regel = blokRegel(soort, waarde);
        nietTeBreed(regel, FacturenHerken.kennis(c));
        begin();
        try {
            int n = 0;
            synchronized (Facturen.LOCK) {
                JSONArray levs = leveranciers(c);
                JSONObject l = uitMail(levs, id);
                if (l.optBoolean("zelf")) throw new Exception("Een leverancier die je zelf toevoegde, verwijder je zonder blokkeren");
                l.put("herken", regel).put("overslaan", true).put("negeer", true).put("nieuw", false).put("voorstel", "").put("zelf", false);
                regelElders(levs, id, regel);
                Facturen.schrijfAlle(c, Facturen.normaalAlle(levs));
                JSONObject all = FacturenDossier.alle(c);
                List<String> shas = new ArrayList<>();
                for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); JSONObject s = all.optJSONObject(k); if (s != null && id.equals(s.optString("leverancier"))) shas.add(k); }
                int mis = 0;
                for (String sha : shas) { // de mailbron onthoudt ze: komen niet terug. Lukt er een niet, dan de rest wel
                    try { FacturenDossier.verwijder(c, sha, false); n++; } catch (Exception e) { mis++; }
                }
                if (mis > 0) throw new Exception("Geblokkeerd, maar " + mis + " van de " + shas.size() + " facturen konden niet weg; verwijder ze in het dossier");
            }
            return n;
        } finally { BEZIG.set(false); }
    }

    /**
     * Een afzender negeren: een regel in Genegeerd (een leverancier uit de mail met overslaan en negeer). Bestaat er al een
     * regel met precies deze waarde, dan die. sha = deze factuur ook uit het dossier halen ("Geen factuur"). Geeft het id.
     */
    static String negeer(Context c, String soort, String waarde, String sha) throws Exception {
        JSONObject regel = blokRegel(soort, waarde);
        nietTeBreed(regel, FacturenHerken.kennis(c));
        String w = regelWaarde(regel);
        begin();
        try {
            synchronized (Facturen.LOCK) {
                JSONArray levs = leveranciers(c);
                JSONObject s = sha.isEmpty() ? null : FacturenDossier.alle(c).optJSONObject(sha);
                if (!sha.isEmpty() && s == null) throw new Exception("Factuur niet gevonden in het dossier");
                String id = "";
                for (int i = 0; i < levs.length() && id.isEmpty(); i++) {
                    JSONObject l = levs.optJSONObject(i);
                    if (l != null && Facturen.uitMail(l) && l.optBoolean("overslaan") && w.equalsIgnoreCase(regelWaarde(FacturenHerken.herken(l)))) id = l.optString("id");
                }
                if (regelElders(levs, id, regel)) Facturen.schrijfAlle(c, Facturen.normaalAlle(levs));
                if (id.isEmpty()) {
                    JSONArray bronnen = new JSONArray();
                    for (int i = 0; i < levs.length(); i++) { JSONObject x = levs.optJSONObject(i); if (x != null && "mail".equals(x.optString("soort"))) bronnen.put(x.optString("id")); }
                    String naam = w.length() > 60 ? w.substring(0, 60) : w;
                    id = Facturen.bewaar(c, new JSONObject().put("naam", naam).put("id", "").put("soort", FacturenHerken.SOORT).put("herken", regel)
                            .put("overslaan", true).put("negeer", true).put("bronnen", bronnen).put("map", false), null);
                }
                if (s != null) FacturenDossier.verwijder(c, sha, false);
                return id;
            }
        } finally { BEZIG.set(false); }
    }

    // ================= eenmalig: namen van leveranciers herstellen =================

    static final int NAMEN_VERSIE = 1;

    static boolean namenNodig(Context c) { return Facturen.prefs(c).getInt("namen", 0) < NAMEN_VERSIE; }

    /** Een naam die geen naam is: leeg, een rekening-, KvK- of btw-nummer (zoals oudere versies een leverancier noemden). */
    static boolean slechteNaam(String n) { return n == null || n.trim().isEmpty() || FacturenHerken.lijktNummer(n); }

    /**
     * Eén keer: leveranciers uit de mail die een nummer als naam hebben (bijv. "IBAN NL…") krijgen een echte naam uit hun
     * nieuwste facturen (de afzender, de naam in de PDF, het domein), en het dossier en de kluis volgen. Lukt dat niet, dan
     * "Onbekend (…)". Een naam die Rene intussen zelf gaf, blijft. Niet tegelijk met ophalen, aanleveren of weghalen.
     */
    static int namenHerstel(Context c) {
        if (!namenNodig(c) || !BEZIG.compareAndSet(false, true)) return 0;
        int n = 0, mis = 0;
        try {
            if (FacturenRun.LOPEND.get() != null || FacturenAanlever.BEZIG.get() || FacturenDossier.WEGHALEN.get()) return 0;
            JSONArray levs = Facturen.leveranciers(c);
            if (levs == null || !FacturenDossier.leesbaar(c)) return 0; // niet te lezen: niets veranderen, later opnieuw
            Map<String, List<JSONObject>> per = new HashMap<>();
            for (int i = 0; i < levs.length(); i++) {
                JSONObject l = levs.optJSONObject(i);
                if (l != null && Facturen.uitMail(l) && !FacturenHerken.NIET_HERKEND.equals(l.optString("id")) && slechteNaam(l.optString("naam"))) per.put(l.optString("id"), new ArrayList<>());
            }
            if (!per.isEmpty()) {
                JSONObject items = FacturenDossier.alle(c);
                for (Iterator<String> it = items.keys(); it.hasNext(); ) {
                    JSONObject s = items.optJSONObject(it.next());
                    List<JSONObject> l = s == null ? null : per.get(s.optString("leverancier"));
                    if (l != null) l.add(s);
                }
                FacturenHerken.Kennis k = FacturenHerken.kennis(c);
                for (Map.Entry<String, List<JSONObject>> e : per.entrySet()) {
                    List<JSONObject> stukken = e.getValue();
                    java.util.Collections.sort(stukken, (x, y) -> Long.compare(y.optLong("opgehaald"), x.optLong("opgehaald")));
                    String best = "";
                    for (int i = 0; i < stukken.size() && i < 5 && best.isEmpty(); i++) {
                        JSONObject s = stukken.get(i);
                        try {
                            String tekst;
                            try (FacturenKluis.Stuk st = FacturenKluis.open(c, s)) { tekst = st == null ? "" : FacturenDossier.tekst(st.f); }
                            String t = FacturenHerken.titel(FacturenHerken.kenmerken(s.optJSONObject("bron"), tekst, k));
                            if (!slechteNaam(t)) best = t;
                        } catch (Throwable ignored) { } // dit document niet te lezen: het volgende
                    }
                    try { synchronized (Facturen.LOCK) {
                        JSONArray nu = Facturen.leveranciers(c);
                        JSONObject l = nu == null ? null : Facturen.zoek(nu, e.getKey());
                        if (l == null || !slechteNaam(l.optString("naam"))) continue; // weg of intussen zelf een naam gegeven
                        String oud = l.optString("naam").trim();
                        String naam = !best.isEmpty() ? best : oud.toLowerCase(Locale.ROOT).startsWith("onbekend") || oud.isEmpty() ? oud : "Onbekend (" + oud + ")";
                        if (naam.isEmpty() || naam.equals(oud)) continue;
                        if (naam.length() > 60) naam = naam.substring(0, 60).trim();
                        if (l.optString("voorstel").isEmpty()) for (int i = 0; i < nu.length(); i++) { // dezelfde naam als een andere leverancier: voorstellen om samen te voegen
                            JSONObject x = nu.optJSONObject(i);
                            if (x != null && x != l && !"mail".equals(x.optString("soort")) && x.optString("naam").equalsIgnoreCase(naam)) { l.put("voorstel", x.optString("id")); break; }
                        }
                        l.put("naam", naam);
                        Facturen.bewaar(c, l, null);
                        FacturenDossier.levNaam(c, e.getKey(), oud);
                        n++;
                    } } catch (Throwable fout) { mis++; } // deze leverancier niet: de rest wel
                }
            }
            JSONArray alle = Facturen.lijst(c); // facturen zonder naam of met een nummer als naam: de naam van hun leverancier
            for (int i = 0; i < alle.length(); i++) {
                JSONObject l = alle.optJSONObject(i);
                if (l != null && !"mail".equals(l.optString("soort"))) try { FacturenDossier.levNaam(c, l.optString("id"), null); } catch (Throwable ignored) { }
            }
            if (n > 0 || mis > 0) App.log(c, "FACTUREN", "namen hersteld: " + n + (mis > 0 ? ", niet gelukt: " + mis : ""));
            Facturen.prefs(c).edit().putInt("namen", NAMEN_VERSIE).apply(); // eenmalig, ook als het bij een enkele leverancier niet lukte
        } catch (Throwable e) {
            App.log(c, "FACTUREN", "namen herstellen mislukt (" + e.getClass().getSimpleName() + ")");
        } finally {
            BEZIG.set(false);
        }
        return n;
    }

    // ================= eenmalig herindelen =================

    static boolean nodig(Context c) { return Facturen.prefs(c).getInt("indeling", 0) < VERSIE; }

    /**
     * Facturen uit de mail die nog onder de mailbron staan (van vóór deze indeling): elk naar zijn eigen leverancier,
     * zoals bij nieuw ophalen. Eén keer (niet als er opgehaald, aangeleverd of weggehaald wordt: dan de volgende keer).
     * Zelf toegevoegde facturen blijven waar ze zijn. Geeft {aantal, leveranciers, klaar}.
     */
    static JSONObject herindelen(Context c) {
        JSONObject uit = new JSONObject();
        if (!nodig(c) || !BEZIG.compareAndSet(false, true)) return uit;
        try {
            if (FacturenRun.LOPEND.get() != null || FacturenAanlever.BEZIG.get() || FacturenDossier.WEGHALEN.get()) return uit;
            JSONArray levs = Facturen.lijst(c);
            Map<String, JSONObject> bronnen = new HashMap<>();
            for (int i = 0; i < levs.length(); i++) { JSONObject l = levs.optJSONObject(i); if (l != null && "mail".equals(l.optString("soort"))) bronnen.put(l.optString("id"), l); }
            JSONObject items = FacturenDossier.alle(c);
            List<JSONObject> todo = new ArrayList<>();
            for (Iterator<String> it = items.keys(); it.hasNext(); ) {
                JSONObject s = items.optJSONObject(it.next()), b = s == null ? null : s.optJSONObject("bron");
                if (s == null || !bronnen.containsKey(s.optString("leverancier")) || !s.optString("via").isEmpty()) continue;
                if (b != null && (b.optBoolean("toegevoegd") || "hand".equals(b.optString("soort")))) continue; // zelf toegevoegd: niet uit de mail
                todo.add(s);
            }
            java.util.Collections.sort(todo, (x, y) -> Long.compare(x.optLong("opgehaald"), y.optLong("opgehaald")));
            FacturenHerken.Kennis k = FacturenHerken.kennis(c);
            JSONArray nieuwe = new JSONArray();
            Map<String, JSONObject> perMail = new HashMap<>();
            List<Object[]> stap = new ArrayList<>(); // {sha, bronId, kenmerken, doel}; per 25 weggeschreven
            int[] tel = {0, 0}; // ingedeeld, niet gelukt
            for (int i = 0; i < todo.size(); i++) {
                JSONObject s0 = todo.get(i), b0 = s0.optJSONObject("bron"), km = new JSONObject();
                String sha = s0.optString("sha"), bronId = s0.optString("leverancier");
                try {
                    String tekst;
                    try (FacturenKluis.Stuk st = FacturenKluis.open(c, s0)) { tekst = st == null ? "" : FacturenDossier.tekst(st.f); }
                    km = FacturenHerken.kenmerken(b0, tekst, k);
                    if (b0 == null || b0.optString("afzender").isEmpty()) stap.add(new Object[]{sha, bronId, km, null}); // afzender onbekend: blijft bij de mailbron
                    else {
                        String mailId = FacturenDossier.mailId(s0);
                        JSONObject doel = Facturen.toewijzen(c, bronnen.get(bronId), km, k, perMail.get(mailId), nieuwe);
                        if (!mailId.isEmpty()) perMail.put(mailId, doel);
                        k.tel(km);
                        stap.add(new Object[]{sha, bronId, km, doel});
                    }
                } catch (Throwable e) { tel[1]++; stap.add(new Object[]{sha, bronId, km, null}); } // blijft bij de mailbron staan
                if (stap.size() >= 25 || i == todo.size() - 1) { schrijf(c, stap, tel); stap.clear(); }
            }
            if (tel[1] > 0) App.log(c, "FACTUREN", "herindelen: " + tel[1] + " niet gelukt");
            Facturen.prefs(c).edit().putInt("indeling", VERSIE).apply();
            uit.put("aantal", tel[0]).put("leveranciers", nieuwe).put("klaar", true);
            if (tel[0] > 0) melding(c, tel[0], nieuwe.length());
        } catch (Throwable e) {
            App.log(c, "FACTUREN", "herindelen mislukt");
        } finally {
            BEZIG.set(false);
        }
        return uit;
    }

    /** Een stap van het herindelen wegschrijven: dossier en toestand één keer lezen en schrijven. */
    private static void schrijf(Context c, List<Object[]> stap, int[] tel) {
        if (stap.isEmpty()) return;
        synchronized (Facturen.LOCK) {
            try {
                JSONObject all = FacturenDossier.alle(c), t = Facturen.toestand(c);
                int n = 0;
                for (Object[] x : stap) {
                    String sha = (String) x[0], bronId = (String) x[1];
                    JSONObject km = (JSONObject) x[2], doel = (JSONObject) x[3], s = all.optJSONObject(sha);
                    if (s == null || !s.optString("via").isEmpty()) continue;
                    try {
                        if (doel != null && !bronId.equals(doel.optString("id"))) zetBij(c, all, t, sha, doel);
                        if (doel != null) n++;
                    } catch (Throwable e) { tel[1]++; }
                    s.put("via", bronId).put("kenmerken", km); // ook als hij bij de mailbron blijft: dan is hij met de hand te verplaatsen
                }
                FacturenDossier.bewaar(c, all);
                Facturen.bewaarToestand(c, t);
                tel[0] += n;
            } catch (Throwable e) { tel[1] += stap.size(); }
        }
    }

    private static void melding(Context c, int facturen, int leveranciers) {
        try {
            Facturen.kanaal(c);
            String titel = Taal.t(c, "Facturen uit je mail ingedeeld");
            String tekst = Taal.tn(c, facturen, "Eén factuur uit je mail staat nu bij zijn eigen leverancier.", "{n} facturen uit je mail staan nu bij hun eigen leverancier.")
                    + (leveranciers > 0 ? " " + Taal.tn(c, leveranciers, "Er is één nieuwe leverancier bij gekomen.", "Er zijn {n} nieuwe leveranciers bij gekomen.") : "")
                    + " " + Taal.t(c, "Kijk even of het klopt.");
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, NotifCenter.ch(c, Facturen.CHANNEL)) : new Notification.Builder(c);
            Intent i = new Intent(c, MainActivity.class).putExtra("open", "facturen").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int nr = 4398;
            Taal.keep(b, Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT);
            NotifCenter.post(c, nr, b.setSmallIcon(R.drawable.ic_backup).setContentTitle(titel).setContentText(tekst)
                    .setStyle(new Notification.BigTextStyle().bigText(tekst)).setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, nr, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        } catch (Throwable ignored) { }
    }
}
