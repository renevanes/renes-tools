package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Factuur-PDF's in de documentenkluis (issue #32): één opslag voor documenten, versleuteld. Het dossier (FacturenDossier)
 * blijft de administratie en wijst met plekken.app = {kluis: id, t} naar het kluisdocument; in de kluis staat de factuur in
 * de map Facturen/&lt;leverancier&gt;, met de koppeling {kind: factuur, ref: sha} en de eigenschappen soort, partij, datum en bedrag.
 *
 * Dit is het enige toegangspunt voor de PDF van een factuur in de app: bewaren (bewaar), lezen (open: altijd een tijdelijke
 * kopie in de cache die de aanroeper met close() weer wist), weghalen (weg), bij een andere leverancier zetten (verplaats) en
 * de oude, leesbare bestanden in facturen/pdf/ omzetten (omzetten). De kluissleutel hangt niet aan het ontgrendelen, dus
 * ophalen, afleveren en aanleveren blijven op de achtergrond werken; bekijken en delen in de interface gaat via het slotscherm
 * van de kluis.
 *
 * Volgorde van sloten: eerst Facturen.LOCK, dan Kluis (nooit andersom).
 */
final class FacturenKluis {
    private FacturenKluis() { }

    static final String CATEGORIE = "Facturen";
    static final String WERK = "facturen-werk";
    /** Een werkkopie die zo oud is, hoort bij een keer die afgebroken is (een gewone keer duurt hooguit minuten). */
    static final long OUD_WERK_MS = 6 * 3_600_000L;
    static final java.util.concurrent.atomic.AtomicBoolean BEZIG = new java.util.concurrent.atomic.AtomicBoolean(false);

    // ================= zuiver (getest in FacturenKluisTest) =================

    /** De map in de kluis: Facturen/<leverancier> (zonder schuine strepen of stuurtekens, samen hooguit 60 tekens). */
    static String map(String leverancier) {
        StringBuilder b = new StringBuilder();
        if (leverancier != null) for (char ch : leverancier.trim().toCharArray()) {
            if (Character.isISOControl(ch)) continue;
            b.append(ch == '/' || ch == '\\' ? '-' : ch);
        }
        String n = b.toString().trim();
        int max = 60 - CATEGORIE.length() - 1;
        if (n.length() > max) n = n.substring(0, max).trim();
        return n.isEmpty() ? CATEGORIE : CATEGORIE + "/" + n;
    }

    /** De map in de kluis van dit stuk: een bonnetje in Facturen/Bonnetjes, een factuur bij zijn leverancier. */
    static String mapVan(JSONObject s) { return Bonnetjes.isBon(s) ? map(Bonnetjes.MAP) : map(s == null ? "" : s.optString("leverancierNaam", "")); }

    /** Herkomst en koppeling voor de kluis (alleen het controlegetal, de leverancier en de datum; nummers blijven in het dossier). */
    static JSONObject extra(String sha, String leverancier, String datum) throws Exception {
        JSONObject link = new JSONObject().put("kind", "factuur").put("ref", sha);
        if (leverancier != null && !leverancier.trim().isEmpty()) link.put("leverancier", leverancier.trim());
        if (datum != null && KluisIndex.datum(datum)) link.put("datum", datum);
        return new JSONObject().put("source", "factuur").put("link", link);
    }

    /** "1.234,56" of "1234,56" (zoals het dossier bedragen bewaart) als "1234.56" (zoals de kluis ze bewaart); anders "". */
    static String bedragPunt(String v) {
        if (v == null) return "";
        String s = v.trim().replace("€", "").replace(" ", "");
        if (!s.matches("-?\\d{1,3}(\\.\\d{3})*(,\\d{1,2})?|-?\\d+(,\\d{1,2})?")) return "";
        s = s.replace(".", "").replace(',', '.');
        return s.matches("-?\\d{1,9}(\\.\\d{1,2})?") ? s : "";
    }

    /** Eigenschappen van het kluisdocument uit een dossierstuk: soort Factuur, de leverancier, de factuurdatum en het bedrag. */
    static JSONObject props(JSONObject s) throws Exception {
        JSONObject p = new JSONObject().put("soort", Bonnetjes.isBon(s) ? "Bonnetje" : "Factuur"), m = s == null ? null : s.optJSONObject("meta");
        String lev = s == null ? "" : s.optString("leverancierNaam", "").trim();
        if (!lev.isEmpty()) p.put("partij", lev.length() > 120 ? lev.substring(0, 120) : lev);
        String d = m == null ? "" : m.optString("datum", "");
        if (KluisIndex.datum(d)) p.put("datum", d);
        String b = bedragPunt(m == null ? "" : m.optString("bedrag", ""));
        if (!b.isEmpty()) p.put("bedrag", b);
        return p;
    }

    private static JSONObject app(JSONObject s) {
        JSONObject p = s == null ? null : s.optJSONObject("plekken");
        JSONObject a = p == null ? null : p.optJSONObject("app");
        return a == null || a.has("weg") ? null : a;
    }

    /** Het id van de factuur in de kluis, of null (nog een oud bestand, of niet meer in de app). */
    static String kluisId(JSONObject s) {
        JSONObject a = app(s);
        String id = a == null ? "" : a.optString("kluis", "");
        return id.matches("[a-z0-9]{6,24}") ? id : null;
    }

    /** Staat de factuur nog als leesbaar bestand in facturen/pdf/ (van vóór de kluis)? Dan moet hij nog omgezet worden. */
    static boolean omTeZetten(JSONObject s) {
        JSONObject a = app(s);
        return a != null && kluisId(s) == null && !a.optString("pad", "").isEmpty();
    }

    /** Plek in het dossier voor een factuur in de kluis. */
    static JSONObject plek(String kluisId, long t) throws Exception { return new JSONObject().put("kluis", kluisId).put("t", t); }

    // ================= lezen: altijd een tijdelijke kopie =================

    /** Een leesbare kopie in de cache (eigen map met de naam van de factuur); close() wist hem. */
    static final class Stuk implements AutoCloseable {
        final File f;
        Stuk(File f) { this.f = f; }
        @Override public void close() { wis(f.getParentFile()); }
    }

    static File werkDir(Context c) { return new File(c.getCacheDir(), WERK); }

    /** Een nieuwe, lege werkplek met deze bestandsnaam (nog niet geschreven). */
    static File werkBestand(Context c, String naam) throws Exception {
        File d = new File(werkDir(c), Bron.token());
        if (!d.mkdirs()) throw new Exception("Werkmap maken lukt niet");
        String n = Bron.naam(naam == null || naam.trim().isEmpty() ? "factuur.pdf" : naam);
        if (!n.toLowerCase(Locale.ROOT).endsWith(".pdf")) n += ".pdf";
        return new File(d, n);
    }

    /** Bytes (net opgehaald) als tijdelijke kopie, om te herkennen en af te leveren. */
    static Stuk tijdelijk(Context c, byte[] data, String naam) throws Exception {
        File f = werkBestand(c, naam);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); }
        catch (Exception e) { wis(f.getParentFile()); throw e; }
        return new Stuk(f);
    }

    /** De factuur met dit controlegetal als tijdelijke kopie (uit de kluis of het oude bestand), of null als hij er niet (meer) is. */
    static Stuk open(Context c, String sha) {
        synchronized (Facturen.LOCK) { // vers uit het dossier: het kan net omgezet of verplaatst zijn
            JSONObject all = FacturenDossier.alle(c), s = all.optJSONObject(sha == null ? "" : sha);
            if (s == null) return null;
            String id = kluisId(s);
            File oud = id == null ? oudBestand(c, s) : null;
            if (id == null && oud == null) return null;
            File uit = null;
            try {
                if (id != null) {
                    String echt = echtId(c, s);
                    if (echt == null) return null;
                    if (!echt.equals(id)) { s.getJSONObject("plekken").getJSONObject("app").put("kluis", echt); FacturenDossier.bewaar(c, all); } // id hersteld (na terugzetten)
                    id = echt;
                }
                uit = werkBestand(c, s.optString("naam", "factuur.pdf"));
                if (id != null) Kluis.decryptTo(c, id, origineel(c, id), uit);
                else kopieer(oud, uit);
                return new Stuk(uit);
            } catch (Throwable e) {
                if (uit != null) wis(uit.getParentFile());
                return null;
            }
        }
    }
    static Stuk open(Context c, JSONObject s) { return s == null ? null : open(c, s.optString("sha")); }

    /** Staat de PDF nog in de app (kluis of oud bestand)? Zonder te ontsleutelen. */
    static boolean heeft(Context c, JSONObject s) {
        if (kluisId(s) != null) return echtId(c, s) != null;
        return oudBestand(c, s) != null;
    }

    /**
     * Het kluisdocument van deze factuur: het id uit het dossier, of (bijv. na terugzetten met andere id's) het document met
     * de koppeling naar dit controlegetal. null = niet (meer) in de kluis.
     */
    static String echtId(Context c, JSONObject s) {
        String id = kluisId(s);
        if (id == null) return null;
        try {
            if (new File(Kluis.dir(c), id + ".bin").isFile()) return id;
            org.json.JSONArray l = Kluis.linked(c, "factuur", s.optString("sha"));
            return l.length() == 0 ? null : l.getJSONObject(0).getString("id");
        } catch (Throwable e) { return null; }
    }

    /**
     * De versie met de factuur zoals hij binnenkwam: bewerkte Rene hem in de kluis (een nieuwe versie), dan de oudste. Aanleveren,
     * afleveren en herkennen gaan zo altijd over de echte factuur (het controlegetal in het dossier).
     */
    static int origineel(Context c, String id) {
        try {
            JSONObject d = Kluis.find(c, id);
            org.json.JSONArray v = d == null ? null : d.optJSONArray("versions");
            return v != null && v.length() > 0 ? 1 : 0;
        } catch (Throwable e) { return 0; }
    }

    /** Het oude, leesbare bestand, alleen als het echt in facturen/pdf/ staat (een aangepast dossier kan niets anders aanwijzen). */
    static File oudBestand(Context c, JSONObject s) {
        JSONObject a = app(s);
        if (a == null || a.optString("pad").isEmpty()) return null;
        try {
            File f = new File(a.optString("pad")).getCanonicalFile();
            String root = new File(Facturen.dir(c), "pdf").getCanonicalPath() + File.separator;
            return f.getPath().startsWith(root) && f.isFile() ? f : null;
        } catch (Exception e) { return null; }
    }

    // ================= bewaren, verplaatsen, weghalen =================

    /** Mag de kluis hier (niet in de Play-versie)? Anders blijft het oude bestand in facturen/pdf/. */
    static boolean kan(Context c) { return PlayPolicy.allows(c, "kluis"); }

    /**
     * Een factuur versleuteld in de kluis (map Facturen/<leverancier>). Staat er al een document met deze koppeling
     * (een eerdere poging die halverwege stopte), dan dat. Geeft de plek voor het dossier: {kluis, t}.
     */
    static JSONObject bewaar(Context c, File f, String naam, String sha, JSONObject stuk) throws Exception {
        org.json.JSONArray al = Kluis.linked(c, "factuur", sha);
        if (al.length() > 0) return plek(al.getJSONObject(0).getString("id"), System.currentTimeMillis());
        String lev = stuk.optString("leverancierNaam", "");
        JSONObject m = stuk.optJSONObject("meta");
        String datum = m == null ? "" : m.optString("datum", "");
        try (InputStream in = new FileInputStream(f)) {
            JSONObject d = Kluis.addFactuur(c, in, naam == null || naam.isEmpty() ? "factuur.pdf" : naam, mapVan(stuk), extra(sha, lev, datum), props(stuk));
            return plek(d.getString("id"), System.currentTimeMillis());
        }
    }

    /** De PDF uit de app halen (kluis of oud bestand). Gooit als het niet lukt; staat hij er al niet meer, dan niets. */
    static void weg(Context c, JSONObject s) throws Exception {
        String id = kluisId(s);
        if (id != null) { if (Kluis.find(c, id) != null) Kluis.delete(c, id); return; }
        File f = oudBestand(c, s);
        if (f != null && !f.delete() && f.exists()) throw new Exception("Het bestand weghalen lukt niet");
    }

    /** Na een andere leverancier of aangepaste gegevens: map, koppeling en eigenschappen in de kluis gelijk trekken. */
    static void bijwerken(Context c, JSONObject s) {
        String id = kluisId(s);
        if (id == null) return;
        try {
            JSONObject m = s.optJSONObject("meta");
            String lev = s.optString("leverancierNaam", "");
            Kluis.setFactuur(c, id, mapVan(s), extra(s.optString("sha"), lev, m == null ? "" : m.optString("datum", "")), props(s));
        } catch (Throwable e) { App.log(c, "FACTUREN", "kluis bijwerken mislukt: " + e.getClass().getSimpleName()); }
    }

    /** In de kluis weggehaald: het dossier noteert dat de factuur niet meer in de app staat. */
    static void kluisWeg(Context c, String kluisId) {
        if (kluisId == null) return;
        synchronized (Facturen.LOCK) {
            try {
                JSONObject all = FacturenDossier.alle(c);
                boolean iets = false;
                for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                    JSONObject s = all.optJSONObject(it.next());
                    if (s != null && kluisId.equals(kluisId(s))) { s.getJSONObject("plekken").getJSONObject("app").put("weg", System.currentTimeMillis()); iets = true; }
                }
                if (iets) FacturenDossier.bewaar(c, all);
            } catch (Exception e) { App.log(c, "FACTUREN", "dossier niet bijgewerkt na weghalen in de kluis"); }
        }
    }

    /** Alle facturen van deze leverancier uit de kluis (leverancier verwijderd). */
    static void wegVan(Context c, String levId) {
        synchronized (Facturen.LOCK) {
            JSONObject all = FacturenDossier.alle(c);
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                JSONObject s = all.optJSONObject(it.next());
                if (s == null || !levId.equals(s.optString("leverancier"))) continue;
                String id = kluisId(s);
                if (id != null) try { JSONObject d = Kluis.find(c, id); if (d != null && inFacturen(d)) Kluis.delete(c, id); } catch (Exception e) { App.log(c, "FACTUREN", "kluisdocument niet weggehaald"); }
            }
        }
    }

    /** Staat het document nog in de map Facturen? Wat Rene zelf naar een andere map verplaatste, haalt Facturen nooit weg. */
    static boolean inFacturen(JSONObject d) {
        String cat = d == null ? "" : d.optString("category", "");
        return cat.isEmpty() || cat.equals(CATEGORIE) || cat.startsWith(CATEGORIE + "/");
    }

    /** Alle facturen uit de kluis (dossier leegmaken). Geeft het aantal. */
    static int allesWeg(Context c) {
        int n = 0;
        try {
            org.json.JSONArray l = Kluis.list(c);
            for (int i = 0; i < l.length(); i++) {
                JSONObject d = l.getJSONObject(i), k = d.optJSONObject("link");
                if (k == null || !"factuur".equals(k.optString("kind")) || !inFacturen(d)) continue;
                try { Kluis.delete(c, d.getString("id")); n++; } catch (Exception e) { App.log(c, "FACTUREN", "kluisdocument niet weggehaald"); }
            }
        } catch (Exception e) { App.log(c, "FACTUREN", "kluis niet te lezen bij leegmaken"); }
        return n;
    }

    // ================= omzetten: oude bestanden naar de kluis =================

    /** Staan er in het dossier nog facturen als oud, leesbaar bestand in facturen/pdf/? */
    static boolean nodig(Context c) {
        if (!kan(c)) return false;
        synchronized (Facturen.LOCK) {
            JSONObject all = FacturenDossier.alle(c);
            for (Iterator<String> it = all.keys(); it.hasNext(); ) { JSONObject s = all.optJSONObject(it.next()); if (omTeZetten(s) && oudBestand(c, s) != null) return true; }
        }
        return false;
    }

    /**
     * Elke factuur die nog als leesbaar bestand in facturen/pdf/ staat, versleuteld de kluis in. Per factuur: versleutelen,
     * teruglezen en het controlegetal vergelijken, het dossier bijwerken, en pas dan het leesbare bestand weg. Herstartbaar
     * (een factuur die al in de kluis staat, wordt niet dubbel gezet) en per factuur onder Facturen.LOCK, zodat ophalen,
     * aanleveren of indelen hem nooit half ziet. Geeft {omgezet, mislukt}.
     */
    static JSONObject omzetten(Context c) {
        JSONObject uit = new JSONObject();
        if (!kan(c) || !BEZIG.compareAndSet(false, true)) return uit;
        int n = 0, mis = 0;
        try {
            List<String> todo = new ArrayList<>();
            synchronized (Facturen.LOCK) {
                if (!FacturenDossier.leesbaar(c)) return uit;
                JSONObject all = FacturenDossier.alle(c);
                for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); if (omTeZetten(all.optJSONObject(k))) todo.add(k); }
            }
            for (String sha : todo) {
                synchronized (Facturen.LOCK) {
                    try {
                        JSONObject all = FacturenDossier.alle(c), s = all.optJSONObject(sha);
                        if (s == null || !omTeZetten(s)) continue;
                        File f = oudBestand(c, s);
                        if (f == null) continue; // het bestand is er niet meer: dan valt er niets om te zetten
                        String bron;
                        try (InputStream in = new FileInputStream(f)) { bron = AppData.sha256(Begrensd.lees(in, Facturen.MAX_PDF)); }
                        boolean had = Kluis.linked(c, "factuur", sha).length() > 0; // al een document (eerdere poging, terugzetten): nooit weghalen
                        JSONObject plek = bewaar(c, f, s.optString("naam", f.getName()), sha, s);
                        if (!bron.equals(inhoud(c, plek.getString("kluis")))) { // niet goed in de kluis: het bestand blijft
                            if (!had) try { Kluis.delete(c, plek.getString("kluis")); } catch (Exception ignored) { }
                            mis++; continue;
                        }
                        s.getJSONObject("plekken").put("app", plek);
                        FacturenDossier.bewaar(c, all);
                        if (!f.delete()) App.log(c, "FACTUREN", "omzetten: oud bestand niet weggehaald");
                        n++;
                    } catch (Throwable e) { mis++; }
                }
            }
            File[] mappen = new File(Facturen.dir(c), "pdf").listFiles();
            if (mappen != null) for (File m : mappen) { String[] fs = m.list(); if (fs != null && fs.length == 0) m.delete(); }
            if (n > 0 || mis > 0) App.log(c, "FACTUREN", "omgezet naar de kluis: " + n + (mis > 0 ? ", niet gelukt: " + mis : ""));
            uit.put("omgezet", n).put("mislukt", mis);
        } catch (Throwable e) {
            App.log(c, "FACTUREN", "omzetten mislukt: " + e.getClass().getSimpleName());
        } finally { BEZIG.set(false); }
        return uit;
    }

    /** Het controlegetal van wat er in de kluis staat (helemaal ontsleuteld en gecontroleerd). */
    private static String inhoud(Context c, String kluisId) throws Exception {
        File t = werkBestand(c, "controle.pdf");
        try {
            Kluis.decryptTo(c, kluisId, origineel(c, kluisId), t);
            try (InputStream in = new FileInputStream(t)) { return AppData.sha256(Begrensd.lees(in, Facturen.MAX_PDF)); }
        } finally { wis(t.getParentFile()); }
    }

    // ================= hulp =================

    /** Werkkopieën van een keer die afgebroken is (de app stopte): weg. Niet wat nu nog gebruikt kan worden. */
    static void ruimWerkOp(Context c) {
        File[] fs = werkDir(c).listFiles();
        long nu = System.currentTimeMillis();
        if (fs != null) for (File d : fs) if (nu - d.lastModified() > OUD_WERK_MS) wis(d);
    }

    static void wis(File d) {
        if (d == null) return;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        d.delete();
    }

    static void kopieer(File van, File naar) throws Exception {
        try (InputStream in = new FileInputStream(van); OutputStream o = new FileOutputStream(naar)) {
            byte[] b = new byte[32768]; int r;
            while ((r = in.read(b)) != -1) o.write(b, 0, r);
        }
    }
}
