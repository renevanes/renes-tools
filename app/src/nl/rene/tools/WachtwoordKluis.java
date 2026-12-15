package nl.rene.tools;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * De eigen wachtwoordkluis van Tools (wens van Rene, 14-12-2026: "een normale wachtwoordmanager"). Rene zet hier zelf
 * logins en notities in; een import uit KeePass en de Bitwarden-sync vullen hem aan. Op de telefoon versleuteld met de
 * kluissleutel ({@link Kluis#writeEncrypted}), in "Alle appgegevens" ontsleuteld in het versleutelde archief
 * ({@link AppData#WACHTWOORDEN}). Het zuivere deel (formaat, samenvoegen, generator) is zonder Android te testen.
 *
 * Samenvoegen (keuze "Tools is je eigen kluis"): een item uit een bron dat Rene niet aanpaste, volgt de bron; een item dat
 * hij aanpaste blijft van hem en krijgt bij een wijziging in de bron een melding ({@code conflict}) met Overnemen; wat hij
 * weghaalde komt niet terug ({@code weg}); wat uit de bron verdwijnt gaat weg, behalve als hij het aanpaste.
 */
final class WachtwoordKluis {
    static final String DIR = "wachtwoorden", PAD = DIR + "/kluis.bin";
    static final int FORMAT = 1, MAX_ITEMS = 20_000, MAX_SITES = 20, MAX_VELD = 4096, MAX_NOTITIE = 65_536;
    static final int MAX_BYTES = 64 * 1024 * 1024;
    static final String LOGIN = "login", NOTITIE = "notitie", KEEPASS = "keepass", BITWARDEN = "bitwarden";
    /** Eén schrijver tegelijk (het venster en de achtergrondsync). */
    static final Object LOCK = new Object();
    /** Hoeveel vensters de kluis nu open hebben: dan voegt de achtergrond niets samen (het venster bewaart zijn eigen kopie). */
    private static int open;
    private static long geschreven;

    final List<Item> items = new ArrayList<>();
    final Set<String> weg = new LinkedHashSet<>();
    /** KeePass is bijgewerkt met mappen (sinds de mappen er zijn); anders hebben oudere KeePass-items misschien nog geen map. */
    boolean kpMappen;
    /** Mappen die Rene zelf maakte (ook als er nog niets in staat), als pad met /. */
    final Set<String> eigenMappen = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    static final int MAX_EIGEN_MAPPEN = 1000;
    /**
     * Mappen die Rene hernoemde, verplaatste of weghaalde (oud pad, kleine letters → nieuw pad, "" = bovenaan): een map uit
     * een bron blijft zo zijn bron volgen, en wat de bron later in de oude map zet, komt in de nieuwe.
     */
    final Map<String, String> hernoemd = new java.util.TreeMap<>();

    /** Eén item in de kluis. */
    static final class Item {
        String id = "", soort = LOGIN, titel = "", gebruiker = "", wachtwoord = "", notitie = "", totp = "";
        List<String> websites = new ArrayList<>();
        long gemaakt, gewijzigd;
        /** Uit welke bron (keepass/bitwarden, of leeg = zelf gemaakt), het id daar en de vingerafdruk van wat de bron gaf. */
        String bron = "", bronId = "", vinger = "";
        /** Zelf aangepast na de laatste keer uit de bron. */
        boolean eigen;
        /** Wat de bron nu zegt als Rene het item aanpaste en de bron het ook veranderde (anders null). */
        Item conflict;
        /** Eigen ordening (telt niet als aanpassing van een item uit een bron): favoriet en map. */
        boolean favoriet;
        String map = "";
        /** De map die de bron het laatst gaf: zolang {@link #map} gelijk is, volgt de map de bron (anders koos Rene zelf). */
        String bronMap = "";
        /** Sinds wanneer dit wachtwoord zo is (0 = onbekend); voor de gezondheidscheck. */
        long wwSinds;
        /** Waar het item vandaan kwam (keepass/bitwarden, of leeg = hier zelf gemaakt); blijft ook als het los van de bron raakt. */
        String herkomst = "";

        /** Waar het vandaan kwam: de bron van nu, anders de bewaarde herkomst ("" = hier zelf gemaakt). */
        String vandaan() { return !bron.isEmpty() ? bron : herkomst; }

        Item kopie() {
            Item k = new Item();
            k.id = id; k.soort = soort; k.titel = titel; k.gebruiker = gebruiker; k.wachtwoord = wachtwoord; k.notitie = notitie; k.totp = totp;
            k.websites = new ArrayList<>(websites); k.gemaakt = gemaakt; k.gewijzigd = gewijzigd;
            k.bron = bron; k.bronId = bronId; k.vinger = vinger; k.eigen = eigen; k.conflict = conflict == null ? null : conflict.kopie();
            k.favoriet = favoriet; k.map = map; k.bronMap = bronMap; k.wwSinds = wwSinds; k.herkomst = herkomst;
            return k;
        }
    }

    /** Uitkomst van samenvoegen: alleen aantallen. */
    static final class Uitkomst {
        int nieuw, bijgewerkt, conflict, weg, losgemaakt, overgeslagen, verplaatst;
        String tekst() {
            return nieuw + " nieuw, " + bijgewerkt + " bijgewerkt, " + conflict + " verschil, " + weg + " weg"
                    + (losgemaakt > 0 ? ", " + losgemaakt + " losgemaakt" : "") + (verplaatst > 0 ? ", " + verplaatst + " andere map" : "") + (overgeslagen > 0 ? ", " + overgeslagen + " overgeslagen" : "");
        }
    }

    // ---------- formaat ----------

    private static String kap(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static List<String> sites(JSONArray a) {
        List<String> uit = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && uit.size() < MAX_SITES; i++) {
            String w = kap(a.optString(i, "").trim(), MAX_VELD);
            if (!w.isEmpty()) uit.add(w);
        }
        return uit;
    }

    private static JSONObject velden(Item i) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("soort", i.soort).put("titel", i.titel).put("gebruiker", i.gebruiker).put("wachtwoord", i.wachtwoord)
                .put("notitie", i.notitie).put("websites", new JSONArray(i.websites));
        if (!i.totp.isEmpty()) o.put("totp", i.totp);
        return o;
    }

    private static void velden(JSONObject o, Item i) {
        i.soort = NOTITIE.equals(o.optString("soort")) ? NOTITIE : LOGIN;
        i.titel = kap(o.optString("titel", ""), MAX_VELD);
        i.gebruiker = kap(o.optString("gebruiker", ""), MAX_VELD);
        i.wachtwoord = kap(o.optString("wachtwoord", ""), MAX_VELD);
        i.notitie = kap(o.optString("notitie", ""), MAX_NOTITIE);
        i.websites = sites(o.optJSONArray("websites"));
        i.totp = kap(o.optString("totp", ""), Totp.MAX_TEKST);
    }

    String json() {
        try {
            JSONArray a = new JSONArray();
            for (Item i : items) {
                JSONObject o = velden(i).put("id", i.id).put("gemaakt", i.gemaakt).put("gewijzigd", i.gewijzigd);
                if (!i.bron.isEmpty()) {
                    JSONObject b = new JSONObject().put("s", i.bron).put("id", i.bronId).put("v", i.vinger);
                    if (!i.bronMap.isEmpty()) b.put("m", i.bronMap);
                    o.put("bron", b);
                }
                if (i.eigen) o.put("eigen", true);
                if (i.favoriet) o.put("favoriet", true);
                if (!i.map.isEmpty()) o.put("map", i.map);
                if (i.wwSinds > 0) o.put("wwSinds", i.wwSinds);
                if (!i.herkomst.isEmpty()) o.put("herkomst", i.herkomst);
                if (i.conflict != null) o.put("conflict", velden(i.conflict).put("v", i.conflict.vinger));
                a.put(o);
            }
            return new JSONObject().put("format", FORMAT).put("items", a).put("weg", new JSONArray(weg)).put("kpMappen", kpMappen)
                    .put("mappen", new JSONArray(new ArrayList<>(eigenMappen))).put("hernoemd", new JSONObject(hernoemd)).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Leest de kluis; een nieuwer formaat of iets wat geen kluis is geeft een fout (dan nooit overschrijven). */
    static WachtwoordKluis lees(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        int format = root.getInt("format");
        if (format < 1 || format > FORMAT) throw new JSONException("formaat");
        JSONArray a = root.getJSONArray("items");
        if (a.length() > MAX_ITEMS) throw new JSONException("grootte");
        WachtwoordKluis k = new WachtwoordKluis();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < a.length(); n++) {
            JSONObject o = a.getJSONObject(n);
            Item i = new Item();
            velden(o, i);
            i.id = o.optString("id", "");
            if (!i.id.matches("[0-9a-f]{8,64}") || !ids.add(i.id)) i.id = nieuwId();
            i.gemaakt = o.optLong("gemaakt"); i.gewijzigd = o.optLong("gewijzigd", i.gemaakt);
            i.favoriet = o.optBoolean("favoriet");
            i.map = schoneMap(o.optString("map", ""));
            i.wwSinds = Math.max(0, o.optLong("wwSinds"));
            JSONObject b = o.optJSONObject("bron");
            if (b != null && (KEEPASS.equals(b.optString("s")) || BITWARDEN.equals(b.optString("s"))) && !b.optString("id").isEmpty()) {
                i.bron = b.getString("s"); i.bronId = kap(b.getString("id"), 200); i.vinger = kap(b.optString("v", ""), 128);
                i.bronMap = schoneMap(b.optString("m", ""));
                i.eigen = o.optBoolean("eigen");
                JSONObject c = o.optJSONObject("conflict");
                if (c != null) { i.conflict = new Item(); velden(c, i.conflict); i.conflict.vinger = kap(c.optString("v", ""), 128); }
            }
            String h = o.optString("herkomst", "");
            i.herkomst = KEEPASS.equals(h) || BITWARDEN.equals(h) ? h : i.bron; // oudere kluis: uit de bron van nu
            k.items.add(i);
        }
        k.kpMappen = root.optBoolean("kpMappen");
        JSONArray em = root.optJSONArray("mappen");
        for (int n = 0; em != null && n < em.length() && k.eigenMappen.size() < MAX_EIGEN_MAPPEN; n++) {
            String m = schoneMap(em.optString(n, ""));
            if (!m.isEmpty()) k.eigenMappen.add(m);
        }
        JSONObject hn = root.optJSONObject("hernoemd");
        if (hn != null) for (java.util.Iterator<String> it = hn.keys(); it.hasNext() && k.hernoemd.size() < MAX_EIGEN_MAPPEN; ) {
            String sleutel = it.next(), van = schoneMap(sleutel), naar = schoneMap(hn.optString(sleutel, ""));
            if (!van.isEmpty()) k.hernoemd.put(van.toLowerCase(Locale.ROOT), naar);
        }
        JSONArray w = root.optJSONArray("weg");
        for (int n = 0; w != null && n < w.length() && n < MAX_ITEMS; n++) {
            String s = w.optString(n, "");
            if (!s.isEmpty() && s.length() <= 220) k.weg.add(s);
        }
        return k;
    }

    /** Voor terugzetten: is dit een leesbare kluis? */
    static void check(String json) throws JSONException { lees(json); }

    /** Een map is een pad met / tussen de mappen (zoals de groepen van KeePass): hooguit MAX_MAP tekens, MAX_DIEPTE diep. */
    static final int MAX_MAP = 200, MAX_NAAM = 60, MAX_DIEPTE = 8;

    /** Een mapnaam: één regel, zonder lege stukken tussen de schuine strepen. */
    static String schoneMap(String m) {
        if (m == null) return "";
        StringBuilder b = new StringBuilder();
        int diep = 0;
        for (String deel : m.replaceAll("[\\r\\n\\t]+", " ").split("/")) {
            String d = kap(deel.trim(), MAX_NAAM).trim();
            if (d.isEmpty()) continue;
            if (++diep > MAX_DIEPTE || b.length() + d.length() + 1 > MAX_MAP) break;
            if (b.length() > 0) b.append('/');
            b.append(d);
        }
        return b.toString();
    }

    /** Alle mappen in gebruik, ook de mappen erboven, op naam. */
    List<String> mappen() {
        java.util.TreeSet<String> s = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<String> alle = new ArrayList<>(eigenMappen);
        for (Item i : items) alle.add(i.map);
        for (String m : alle) {
            while (!m.isEmpty() && s.add(m)) { int k = m.lastIndexOf('/'); m = k < 0 ? "" : m.substring(0, k); }
        }
        return new ArrayList<>(s);
    }

    /** Een nieuwe map (ook in een map: pad met /). Geeft het pad, of "" als de naam niet kan of het er te veel zijn. */
    String maakMap(String pad) {
        String m = schoneMap(pad);
        if (m.isEmpty()) return "";
        for (String b : mappen()) if (b.equalsIgnoreCase(m)) return b; // bestaat al
        if (eigenMappen.size() >= MAX_EIGEN_MAPPEN) return "";
        eigenMappen.add(m);
        return m;
    }

    /** Items naar een map ("" = bovenaan); geeft hoeveel er echt verhuisden. Telt niet als aanpassing van het item. */
    int verplaats(java.util.Collection<String> ids, String map) {
        String m = schoneMap(map);
        Set<String> kies = new HashSet<>(ids);
        int n = 0;
        for (Item i : items) if (kies.contains(i.id) && !i.map.equals(m)) { houdMap(i.map); i.map = m; n++; }
        return n;
    }

    /** Map {@code o} heet voortaan {@code n}: ook eerdere hernoemingen naar (iets in) {@code o} gaan mee. */
    private void onthoud(String o, String n, boolean bronHier) {
        Map<String, String> erbij = new HashMap<>();
        for (Map.Entry<String, String> e : hernoemd.entrySet()) {
            String v = e.getValue();
            if (inMap(v, o, true)) e.setValue(verhang(v, o, n)); // een eerdere hernoeming wees hierheen: gaat mee
            else if (v.isEmpty()) erbij.put(e.getKey() + "/" + o.toLowerCase(Locale.ROOT), n); // de oude map ging naar bovenaan
            else if (inMap(o, v, true)) erbij.put(e.getKey() + o.substring(v.length()).toLowerCase(Locale.ROOT), n); // een deel ervan
        }
        // Alleen als hier echt een map van een bron stond (niet een eigen map die toevallig een oude bronnaam heeft).
        String k = o.toLowerCase(Locale.ROOT);
        if (bronHier && (hernoemd.size() < MAX_EIGEN_MAPPEN || hernoemd.containsKey(k))) hernoemd.put(k, n);
        // Zo is de tabel gesloten: naarEigen hoeft maar één keer te zoeken. Een regel die er al is, is preciezer en
        // blijft; een afgeleide regel alleen als een bron daar nu echt een map heeft.
        for (Map.Entry<String, String> e : erbij.entrySet()) {
            if (hernoemd.containsKey(e.getKey()) || hernoemd.size() >= MAX_EIGEN_MAPPEN) continue;
            boolean gebruikt = false;
            for (Item i : items) if (!i.bron.isEmpty() && inMap(i.bronMap, e.getKey(), true)) { gebruikt = true; break; }
            if (gebruikt) hernoemd.put(e.getKey(), e.getValue());
        }
    }

    /** Staat in map {@code o} nu een item uit een bron dat zijn map van die bron hier heeft? */
    private boolean bronHier(String o) {
        for (Item i : items) if (!i.bron.isEmpty() && inMap(i.bronMap, o, true) && inMap(i.map, o, true)) return true;
        return false;
    }

    /** Waar een map uit een bron nu staat (na hernoemen of verplaatsen door Rene); het langste passende oude pad telt. */
    String naarEigen(String bronPad) {
        if (bronPad.isEmpty() || hernoemd.isEmpty()) return bronPad;
        String best = null;
        for (String k : hernoemd.keySet()) if (inMap(bronPad, k, true) && (best == null || k.length() > best.length())) best = k;
        return best == null ? bronPad : schoneMap(verhang(bronPad, best, hernoemd.get(best)));
    }

    /** Een map blijft bestaan als hij leeg raakt doordat Rene iets verplaatst (zoals in elke andere verkenner). */
    private void houdMap(String m) {
        if (!m.isEmpty() && eigenMappen.size() < MAX_EIGEN_MAPPEN) eigenMappen.add(m);
    }

    /** Hoeveel items in deze map staan, ook in de mappen eronder. */
    int aantalIn(String map) {
        int n = 0;
        for (Item i : items) if (inMap(i.map, map, true)) n++;
        return n;
    }

    /** Het pad als {@code oud} (of een map erin) wordt hernoemd of verhuist naar {@code nieuw}. */
    private static String verhang(String m, String oud, String nieuw) {
        if (m.equalsIgnoreCase(oud)) return nieuw;
        return nieuw.isEmpty() ? m.substring(oud.length() + 1) : nieuw + m.substring(oud.length());
    }

    /**
     * Een map hernoemen of verplaatsen (met alles erin). Geeft null als het goed ging, anders een reden:
     * "naam" (leeg of ongeldig), "in zichzelf" (naar een map erin), "bestaat" (er is al een andere map met die naam), "te lang".
     */
    String hernoemMap(String oud, String nieuwPad) {
        String o = schoneMap(oud), n = schoneMap(nieuwPad);
        if (o.isEmpty() || n.isEmpty()) return "naam";
        boolean er = false;
        for (String b : mappen()) if (b.equalsIgnoreCase(o)) er = true;
        if (!er) return "naam";
        if (n.equalsIgnoreCase(o)) {
            if (n.equals(o)) return null;
        } else {
            if (inMap(n, o, true)) return "in zichzelf";
            for (String b : mappen()) if (b.equalsIgnoreCase(n)) return "bestaat";
        }
        // Past alles er nog in (lengte en diepte)?
        for (String m : mappen()) if (inMap(m, o, true) && !schoneMap(verhang(m, o, n)).equalsIgnoreCase(verhang(m, o, n))) return "te lang";
        boolean bron = bronHier(o);
        for (Item i : items) if (inMap(i.map, o, true)) i.map = verhang(i.map, o, n);
        onthoud(o, n, bron);
        houdMap(mapOuder(o));
        List<String> em = new ArrayList<>(eigenMappen);
        eigenMappen.clear();
        for (String m : em) eigenMappen.add(inMap(m, o, true) ? verhang(m, o, n) : m);
        return null;
    }

    /**
     * Een map weghalen zonder items weg te gooien: wat erin staat (ook de mappen erin) gaat een map omhoog.
     * Geeft hoeveel items verhuisden.
     */
    int verwijderMap(String map) {
        String o = schoneMap(map);
        if (o.isEmpty()) return 0;
        String ouder = mapOuder(o);
        int n = 0;
        boolean bron = bronHier(o);
        for (Item i : items) if (inMap(i.map, o, true)) { i.map = verhang(i.map, o, ouder); n++; }
        onthoud(o, ouder, bron);
        List<String> em = new ArrayList<>(eigenMappen);
        eigenMappen.clear();
        houdMap(ouder);
        for (String m : em) {
            if (m.equalsIgnoreCase(o)) continue;
            String v = inMap(m, o, true) ? verhang(m, o, ouder) : m;
            if (!v.isEmpty()) eigenMappen.add(v);
        }
        return n;
    }

    /** De mappen direct onder {@code ouder} ("" = bovenaan), uit {@link #mappen()}. */
    static List<String> submappen(List<String> mappen, String ouder) {
        List<String> uit = new ArrayList<>();
        for (String m : mappen) {
            if (ouder.isEmpty() ? m.indexOf('/') < 0
                    : m.length() > ouder.length() + 1 && m.regionMatches(true, 0, ouder + "/", 0, ouder.length() + 1)
                      && m.indexOf('/', ouder.length() + 1) < 0) uit.add(m);
        }
        return uit;
    }

    /** Staat iets met map {@code m} in {@code map}: precies daar, of ({@code diep}) ook in een map eronder. */
    static boolean inMap(String m, String map, boolean diep) {
        if (m.equalsIgnoreCase(map)) return true;
        return diep && m.length() > map.length() && m.regionMatches(true, 0, map + "/", 0, map.length() + 1);
    }

    /** Laatste stuk van een pad (de naam van de map zelf). */
    static String mapNaam(String m) { int k = m.lastIndexOf('/'); return k < 0 ? m : m.substring(k + 1); }

    /** De map erboven, of "". */
    static String mapOuder(String m) { int k = m.lastIndexOf('/'); return k < 0 ? "" : m.substring(0, k); }

    /** Favoriet aan of uit (telt niet als aanpassing). */
    boolean zetFavoriet(String id, boolean aan) {
        Item i = zoek(id);
        if (i == null || i.favoriet == aan) return false;
        i.favoriet = aan;
        return true;
    }

    static String nieuwId() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return hex(b);
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 255));
        return s.toString();
    }

    /** Vingerafdruk van de inhoud van een item zoals de bron hem gaf. */
    static String vinger(String titel, String gebruiker, String wachtwoord, String notitie, List<String> websites) {
        return vinger(titel, gebruiker, wachtwoord, notitie, websites, "");
    }

    static String vinger(String titel, String gebruiker, String wachtwoord, String notitie, List<String> websites, String totp) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            for (String s : new String[]{titel, gebruiker, wachtwoord, notitie, totp}) {
                d.update((s == null ? "" : s).getBytes(StandardCharsets.UTF_8)); d.update((byte) 0);
            }
            if (websites != null) for (String w : websites) { d.update(w.getBytes(StandardCharsets.UTF_8)); d.update((byte) 1); }
            byte[] h = d.digest();
            return hex(java.util.Arrays.copyOf(h, 16));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ---------- bewerken ----------

    Item zoek(String id) {
        for (Item i : items) if (i.id.equals(id)) return i;
        return null;
    }

    /** Nieuw item of een aangepaste versie (op id). Een item uit een bron telt dan als zelf aangepast. */
    void bewaar(Item nieuw, long nu) {
        Item oud = zoek(nieuw.id);
        nieuw.gewijzigd = nu;
        if (oud == null) {
            if (items.size() >= MAX_ITEMS) throw new IllegalStateException("vol");
            if (nieuw.id.isEmpty()) nieuw.id = nieuwId();
            nieuw.gemaakt = nu;
            nieuw.bron = ""; nieuw.bronId = ""; nieuw.vinger = ""; nieuw.eigen = false; nieuw.conflict = null; nieuw.herkomst = "";
            nieuw.map = schoneMap(nieuw.map);
            nieuw.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
            items.add(nieuw);
            return;
        }
        boolean anders = !velden(oud, nieuw);
        if (!oud.wachtwoord.equals(nieuw.wachtwoord)) oud.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
        oud.favoriet = nieuw.favoriet; oud.map = schoneMap(nieuw.map);
        oud.soort = nieuw.soort; oud.titel = nieuw.titel; oud.gebruiker = nieuw.gebruiker; oud.wachtwoord = nieuw.wachtwoord;
        oud.notitie = nieuw.notitie; oud.websites = new ArrayList<>(nieuw.websites); oud.totp = nieuw.totp;
        if (anders) { oud.gewijzigd = nu; if (!oud.bron.isEmpty()) oud.eigen = true; }
    }

    /** Zelfde inhoud (soort, velden, websites, 2FA-sleutel)? */
    static boolean gelijk(Item a, Item b) { return velden(a, b); }

    private static boolean velden(Item a, Item b) {
        return a.soort.equals(b.soort) && a.titel.equals(b.titel) && a.gebruiker.equals(b.gebruiker)
                && a.wachtwoord.equals(b.wachtwoord) && a.notitie.equals(b.notitie) && a.websites.equals(b.websites)
                && a.totp.equals(b.totp);
    }

    /** Weghalen; een item uit een bron komt daarna niet terug bij bijwerken. */
    boolean verwijder(String id) {
        Item i = zoek(id);
        if (i == null) return false;
        items.remove(i);
        if (!i.bron.isEmpty()) weg.add(i.bron + ":" + i.bronId);
        return true;
    }

    /** Meerdere items weghalen (zoals {@link #verwijder}); geeft hoeveel er weg zijn. */
    int verwijderAlle(java.util.Collection<String> ids) {
        Set<String> kies = new HashSet<>(ids);
        int n = 0;
        for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) {
            Item i = it.next();
            if (!kies.contains(i.id)) continue;
            it.remove();
            n++;
            if (!i.bron.isEmpty()) weg.add(i.bron + ":" + i.bronId);
        }
        return n;
    }

    /** Hoeveel items oorspronkelijk uit deze bron kwamen ("" = hier zelf gemaakt). */
    int aantalHerkomst(String herkomst) {
        int n = 0;
        for (Item i : items) if (herkomst.equals(i.vandaan())) n++;
        return n;
    }

    /** Hoeveel items uit deze bron komen ("" = zelf gemaakt of losgemaakt). */
    int aantalUit(String bron) {
        int n = 0;
        for (Item i : items) if (bron.equals(i.bron)) n++;
        return n;
    }

    /**
     * Alles uit een bron weghalen, ook wat Rene aanpaste, en vergeten wat hij eerder weghaalde: bij de volgende keer
     * bijwerken komt alles uit die bron terug, als nieuw (met de mappen van nu).
     */
    int leegBron(String bron) {
        if (!KEEPASS.equals(bron) && !BITWARDEN.equals(bron)) throw new IllegalArgumentException("bron");
        int n = 0;
        for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) if (bron.equals(it.next().bron)) { it.remove(); n++; }
        for (java.util.Iterator<String> it = weg.iterator(); it.hasNext(); ) if (it.next().startsWith(bron + ":")) it.remove();
        if (KEEPASS.equals(bron)) kpMappen = false;
        return n;
    }

    /** De hele kluis leeg: alle items en wat weggehaald was. De bronnen blijven gekoppeld. */
    int leeg() {
        int n = items.size();
        items.clear();
        weg.clear();
        eigenMappen.clear();
        hernoemd.clear();
        kpMappen = false;
        return n;
    }

    /** Zijn er KeePass-items die van vóór de mappen kunnen zijn? (dan één keer bijwerken uit KeePass) */
    boolean kpZonderMappen() { return !kpMappen && aantalUit(KEEPASS) > 0; }

    /** Verschil met de bron: de versie van de bron overnemen (het item volgt de bron daarna weer). */
    boolean neemOver(String id, long nu) {
        Item i = zoek(id);
        if (i == null || i.conflict == null) return false;
        Item c = i.conflict;
        if (!i.wachtwoord.equals(c.wachtwoord)) i.wwSinds = c.wachtwoord.isEmpty() ? 0 : nu;
        i.soort = c.soort; i.titel = c.titel; i.gebruiker = c.gebruiker; i.wachtwoord = c.wachtwoord; i.notitie = c.notitie;
        i.websites = new ArrayList<>(c.websites); i.totp = c.totp; i.vinger = c.vinger; i.eigen = false; i.conflict = null; i.gewijzigd = nu;
        return true;
    }

    /** Verschil met de bron: de eigen versie houden (de melding gaat weg tot de bron weer iets verandert). */
    boolean houdEigen(String id) {
        Item i = zoek(id);
        if (i == null || i.conflict == null) return false;
        i.vinger = i.conflict.vinger; i.conflict = null;
        return true;
    }

    int conflicten() {
        int n = 0;
        for (Item i : items) if (i.conflict != null) n++;
        return n;
    }

    /** Zoeken in titel, gebruikersnaam en websites; meer woorden = alle woorden. */
    static boolean past(Item i, String vraag) {
        if (vraag == null || vraag.trim().isEmpty()) return true;
        StringBuilder b = new StringBuilder(i.titel).append('\n').append(i.gebruiker);
        for (String w : i.websites) b.append('\n').append(w);
        String hooi = b.toString().toLowerCase(Locale.ROOT);
        for (String woord : vraag.trim().toLowerCase(Locale.ROOT).split("\\s+")) if (!hooi.contains(woord)) return false;
        return true;
    }

    /** Op titel (zonder titel achteraan), dan gebruikersnaam. */
    void sorteer() {
        Collections.sort(items, (x, y) -> {
            if (x.titel.isEmpty() != y.titel.isEmpty()) return x.titel.isEmpty() ? 1 : -1;
            int c = x.titel.toLowerCase(Locale.ROOT).compareTo(y.titel.toLowerCase(Locale.ROOT));
            return c != 0 ? c : x.gebruiker.toLowerCase(Locale.ROOT).compareTo(y.gebruiker.toLowerCase(Locale.ROOT));
        });
    }

    // ---------- samenvoegen met een bron ----------

    private static String sleutel(WachtwoordLijst.Item s) {
        if (s.bronId != null && !s.bronId.isEmpty()) return kap(s.bronId, 200);
        // Zonder vaste id (zou niet moeten): titel en gebruikersnaam als id.
        return "t" + vinger(s.titel, s.gebruiker, "", "", null);
    }

    private static Item uitBron(WachtwoordLijst.Item s) {
        Item i = new Item();
        i.titel = kap(s.titel, MAX_VELD); i.gebruiker = kap(s.gebruiker, MAX_VELD); i.wachtwoord = kap(s.wachtwoord, MAX_VELD);
        i.notitie = kap(s.notitie, MAX_NOTITIE);
        i.totp = kap(s.totp == null ? "" : s.totp.trim(), Totp.MAX_TEKST);
        List<String> w = new ArrayList<>();
        for (String x : s.websites) { String t = kap(x == null ? "" : x.trim(), MAX_VELD); if (!t.isEmpty() && w.size() < MAX_SITES) w.add(t); }
        i.websites = w;
        i.soort = i.wachtwoord.isEmpty() && i.gebruiker.isEmpty() && w.isEmpty() && i.totp.isEmpty() && !i.notitie.isEmpty() ? NOTITIE : LOGIN;
        i.vinger = vinger(i.titel, i.gebruiker, i.wachtwoord, i.notitie, i.websites, i.totp);
        i.map = schoneMap(s.map); i.bronMap = i.map;
        return i;
    }

    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, long nu) { return samenvoegen(bron, lijst, null, nu); }

    /**
     * Voegt wat de bron nu geeft samen met de kluis (zie de uitleg bovenaan). Een lege bron haalt niets weg.
     * {@code ookAanwezig}: id's die wel in de bron staan maar niet te lezen waren; die gaan niet weg.
     */
    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig, long nu) {
        if (!KEEPASS.equals(bron) && !BITWARDEN.equals(bron)) throw new IllegalArgumentException("bron");
        Uitkomst u = new Uitkomst();
        if (KEEPASS.equals(bron) && !lijst.isEmpty()) kpMappen = true;
        Map<String, Item> hier = new HashMap<>();
        for (Item i : items) if (bron.equals(i.bron)) hier.put(i.bronId, i);
        Set<String> gezien = new HashSet<>();
        for (WachtwoordLijst.Item s : lijst) {
            String id = sleutel(s);
            if (!gezien.add(id)) { u.overgeslagen++; continue; }
            if (weg.contains(bron + ":" + id)) continue;
            Item nieuw = uitBron(s);
            Item oud = hier.get(id);
            // De map uit de bron, zoals Rene die map hernoemde of verplaatste.
            nieuw.map = naarEigen(nieuw.bronMap);
            if (oud != null && !oud.bronMap.equals(nieuw.bronMap)) {
                // De map volgt de bron, tenzij Rene het item zelf in een andere map zette.
                if ((oud.map.equalsIgnoreCase(oud.bronMap) || oud.map.equalsIgnoreCase(naarEigen(oud.bronMap))) && !oud.map.equals(nieuw.map)) {
                    oud.map = nieuw.map; u.verplaatst++;
                }
                oud.bronMap = nieuw.bronMap;
            }
            if (oud == null) {
                if (items.size() >= MAX_ITEMS) { u.overgeslagen++; continue; }
                nieuw.id = nieuwId(); nieuw.bron = bron; nieuw.herkomst = bron; nieuw.bronId = id; nieuw.gemaakt = nu; nieuw.gewijzigd = nu;
                nieuw.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
                items.add(nieuw);
                u.nieuw++;
            } else if (oud.vinger.equals(nieuw.vinger)) {
                oud.conflict = null; // de bron zegt weer wat hij eerder zei: geen verschil meer om te melden
            } else if (!oud.eigen) {
                if (!oud.wachtwoord.equals(nieuw.wachtwoord)) oud.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
                oud.soort = nieuw.soort; oud.titel = nieuw.titel; oud.gebruiker = nieuw.gebruiker; oud.wachtwoord = nieuw.wachtwoord;
                oud.notitie = nieuw.notitie; oud.websites = nieuw.websites; oud.totp = nieuw.totp; oud.vinger = nieuw.vinger; oud.gewijzigd = nu;
                oud.conflict = null;
                u.bijgewerkt++;
            } else if (velden(oud, nieuw)) {
                // Rene paste het zo aan als de bron het nu zegt: weer gelijk, het volgt de bron weer.
                oud.vinger = nieuw.vinger; oud.eigen = false; oud.conflict = null;
            } else if (oud.conflict == null || !oud.conflict.vinger.equals(nieuw.vinger)) {
                oud.conflict = nieuw;
                u.conflict++;
            }
        }
        if (!gezien.isEmpty()) {
            if (ookAanwezig != null) gezien.addAll(ookAanwezig);
            List<Item> houd = new ArrayList<>();
            for (Item i : items) {
                if (!bron.equals(i.bron) || gezien.contains(i.bronId)) { houd.add(i); continue; }
                if (i.eigen) { i.bron = ""; i.bronId = ""; i.vinger = ""; i.eigen = false; i.conflict = null; houd.add(i); u.losgemaakt++; }
                else u.weg++;
            }
            items.clear(); items.addAll(houd);
            // Wat Rene weghaalde en ook uit de bron verdween, hoeft niet meer onthouden te worden.
            List<String> nogNodig = new ArrayList<>();
            for (String w : weg) if (!w.startsWith(bron + ":") || gezien.contains(w.substring(bron.length() + 1))) nogNodig.add(w);
            weg.clear(); weg.addAll(nogNodig);
        }
        return u;
    }

    /** Bitwarden-regels als items voor {@link #samenvoegen}. */
    static List<WachtwoordLijst.Item> uitBitwarden(List<BitwardenKluis.Regel> regels) {
        List<WachtwoordLijst.Item> uit = new ArrayList<>();
        for (BitwardenKluis.Regel r : regels) {
            WachtwoordLijst.Item i = new WachtwoordLijst.Item(r.titel, r.gebruiker, r.wachtwoord, r.notitie, r.websites);
            i.bronId = r.id == null ? "" : r.id;
            i.totp = r.totp == null ? "" : r.totp;
            uit.add(i);
        }
        return uit;
    }

    /** Alle id's in de Bitwarden-kopie (ook van items die niet te lezen zijn). */
    static Set<String> bitwardenIds(JSONObject kopie) {
        Set<String> uit = new HashSet<>();
        JSONArray a = kopie == null ? null : kopie.optJSONArray("items");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id", "").isEmpty()) uit.add(kap(o.optString("id"), 200));
        }
        return uit;
    }

    // ---------- generator ----------

    static final String LETTERS = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ", CIJFERS = "23456789", TEKENS = "!#$%&*+-=?@_";

    /** Een willekeurig wachtwoord; van elke gekozen soort minstens één teken. Zonder tekens die op elkaar lijken (0/O, 1/l/I). */
    static final int MIN_LENGTE = 8, MAX_LENGTE = 64;

    static String genereer(int lengte, boolean cijfers, boolean tekens, Random r) {
        lengte = Math.max(MIN_LENGTE, Math.min(MAX_LENGTE, lengte));
        String alles = LETTERS + (cijfers ? CIJFERS : "") + (tekens ? TEKENS : "");
        char[] uit = new char[lengte];
        for (int n = 0; n < 100; n++) {
            boolean cijfer = false, teken = false, klein = false, groot = false;
            for (int i = 0; i < lengte; i++) {
                char c = alles.charAt(r.nextInt(alles.length()));
                uit[i] = c;
                if (CIJFERS.indexOf(c) >= 0) cijfer = true;
                else if (TEKENS.indexOf(c) >= 0) teken = true;
                else if (Character.isLowerCase(c)) klein = true;
                else groot = true;
            }
            if (klein && groot && (!cijfers || cijfer) && (!tekens || teken)) break;
        }
        String s = new String(uit);
        java.util.Arrays.fill(uit, '\0');
        return s;
    }

    // ---------- op de telefoon ----------

    static File bestand(Context c) { return new File(c.getFilesDir(), PAD); }

    /** De ontsleutelde inhoud, of null als er nog geen kluis is. */
    static byte[] ontsleuteld(Context c) throws Exception {
        synchronized (LOCK) {
            File f = bestand(c);
            if (!f.isFile()) return null;
            if (f.length() > MAX_BYTES + 1024L * 1024) throw new Exception("te groot");
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = new java.io.BufferedInputStream(new FileInputStream(f))) { Kluis.decrypt(in, b); }
            return b.toByteArray();
        }
    }

    static WachtwoordKluis laad(Context c) throws Exception {
        byte[] b = ontsleuteld(c);
        if (b == null) return new WachtwoordKluis();
        try { return lees(new String(b, StandardCharsets.UTF_8)); }
        finally { java.util.Arrays.fill(b, (byte) 0); }
    }

    /** Bewaart een momentopname; een oudere momentopname dan de laatst geschreven wordt overgeslagen. */
    static void schrijf(Context c, String json, long volgnummer) throws Exception {
        synchronized (LOCK) {
            if (volgnummer > 0 && volgnummer <= geschreven) return;
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            try {
                if (b.length > MAX_BYTES) throw new Exception("te groot");
                File f = bestand(c), dir = f.getParentFile();
                if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new Exception("map");
                Kluis.writeEncrypted(f, b);
                if (volgnummer > 0) geschreven = volgnummer;
            } finally { java.util.Arrays.fill(b, (byte) 0); }
        }
    }

    private static final java.util.concurrent.atomic.AtomicLong VOLG = new java.util.concurrent.atomic.AtomicLong();

    /** Volgnummer voor {@link #schrijf}: een later gemaakte momentopname heeft een hoger nummer. */
    static long volgende() { return VOLG.incrementAndGet(); }

    static synchronized void geopend(boolean aan) { open = Math.max(0, open + (aan ? 1 : -1)); }

    static synchronized boolean isOpen() { return open > 0; }

    /**
     * Op de achtergrond (Bitwarden-sync): laden, samenvoegen en bewaren. Niet als het venster de kluis open heeft; dat
     * voegt bij openen zelf samen. null = niets gedaan.
     */
    static Uitkomst bijwerken(Context c, String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig) throws Exception {
        synchronized (LOCK) {
            if (isOpen()) return null;
            WachtwoordKluis k = laad(c);
            Uitkomst u = k.samenvoegen(bron, lijst, ookAanwezig, System.currentTimeMillis());
            if (u.nieuw + u.bijgewerkt + u.conflict + u.weg + u.losgemaakt + u.verplaatst == 0) return u;
            k.sorteer();
            schrijf(c, k.json(), 0);
            return u;
        }
    }
}
