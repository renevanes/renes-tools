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
    /** Weggehaalde items (nieuwste eerst), met {@link Item#verwijderd}; na {@link #dagen} dagen gaan ze vanzelf definitief weg. */
    final List<Item> prullenbak = new ArrayList<>();
    /** Instellingen (WachtwoordInstellingen): dagen in de prullenbak en hoeveel eerdere versies per item. */
    int dagen = WachtwoordInstellingen.DAGEN_STD, maxVersies = WachtwoordInstellingen.VERSIES_STD;
    /** Herstelcodes van de authenticator ({@link WachtwoordHerstel}): de sleutel van het herstelbestand en per code een
     *  versleutelde kopie daarvan, nooit de codes zelf. null = nog niet gemaakt. */
    JSONObject herstel;
    /** De links van Veilig delen, nieuwste eerst (nooit de gedeelde inhoud); een link verandert na het maken niet meer. */
    final List<WachtwoordLink> gedeeld = new ArrayList<>();
    /** Hoeveel er bij {@link #laad} uit de prullenbak definitief weg ging (dan moet de kluis bewaard worden). */
    int opgeruimd;
    static final long DAG = 86_400_000L;
    /** Meer eerdere versies dan dit worden nooit gelezen (de grootste keuze). */
    static final int MAX_VERSIES = 50;
    /** Wie een versie verving: zelf bewerkt, een eerdere versie teruggezet, of een bron. */
    static final String DOOR_ZELF = "zelf", DOOR_TERUG = "terug";
    /** Waarom iets in de prullenbak staat: zelf weggehaald, uit de bron verdwenen, een bron opnieuw begonnen, de kluis leeggemaakt. */
    static final String REDEN_ZELF = "zelf", REDEN_BRON = "bron", REDEN_BRONLEEG = "bronleeg", REDEN_LEEG = "leeg";

    /** Een eerdere versie van een item (wordt na het maken nooit meer veranderd: kopie() deelt hem): de inhoud zoals hij was (inhoud.gewijzigd = sinds wanneer), tot wanneer, en wie hem verving. */
    static final class Versie {
        Item inhoud;
        long tot;
        String door = DOOR_ZELF;
    }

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
        /** Herstelcodes die een website gaf (één per regel, gebruikt = met {@link #GEBRUIKT} ervoor). Staan alleen in Tools:
         *  geen aanpassing van een item uit een bron, en een bron raakt ze nooit aan. */
        String codes = "";
        /** De map die de bron het laatst gaf: zolang {@link #map} gelijk is, volgt de map de bron (anders koos Rene zelf). */
        String bronMap = "";
        /** Sinds wanneer dit wachtwoord zo is (0 = onbekend); voor de gezondheidscheck. */
        long wwSinds;
        /** Waar het item vandaan kwam (keepass/bitwarden, of leeg = hier zelf gemaakt); blijft ook als het los van de bron raakt. */
        String herkomst = "";
        /** Eerdere versies, nieuwste eerst (hooguit maxVersies). */
        List<Versie> versies = new ArrayList<>();
        /** Alleen in de prullenbak: wanneer en waarom weggehaald. */
        long verwijderd;
        String reden = "";

        /** Waar het vandaan kwam: de bron van nu, anders de bewaarde herkomst ("" = hier zelf gemaakt). */
        String vandaan() { return !bron.isEmpty() ? bron : herkomst; }

        Item kopie() {
            Item k = new Item();
            k.id = id; k.soort = soort; k.titel = titel; k.gebruiker = gebruiker; k.wachtwoord = wachtwoord; k.notitie = notitie; k.totp = totp;
            k.websites = new ArrayList<>(websites); k.gemaakt = gemaakt; k.gewijzigd = gewijzigd;
            k.bron = bron; k.bronId = bronId; k.vinger = vinger; k.eigen = eigen; k.conflict = conflict == null ? null : conflict.kopie();
            k.favoriet = favoriet; k.map = map; k.bronMap = bronMap; k.wwSinds = wwSinds; k.herkomst = herkomst;
            k.versies = new ArrayList<>(versies); k.verwijderd = verwijderd; k.reden = reden; k.codes = codes;
            return k;
        }
    }

    /** Voor een herstelcode die al gebruikt is. */
    static final String GEBRUIKT = "✓ ";
    static final int MAX_CODES = 4096;

    /** Herstelcodes netjes: per regel één, zonder lege regels of spaties eromheen; er blijft altijd ruimte om elke code af te vinken. */
    static String schoneCodes(String s) {
        StringBuilder b = new StringBuilder();
        int ruimte = 0;
        for (String regel : (s == null ? "" : s).split("[\\r\\n]+")) {
            String t = regel.trim();
            boolean op = t.startsWith(GEBRUIKT.trim());
            if (op) t = t.substring(GEBRUIKT.trim().length()).trim();
            if (t.isEmpty()) continue;
            if (op) t = GEBRUIKT + t;
            if (!op) ruimte += GEBRUIKT.length();
            if (b.length() + t.length() + 1 + ruimte > MAX_CODES) break;
            if (b.length() > 0) b.append('\n');
            b.append(t);
        }
        return b.toString();
    }

    /** De regels van {@link Item#codes}. */
    static List<String> codeRegels(String codes) {
        List<String> uit = new ArrayList<>();
        for (String r : codes.split("\n")) if (!r.isEmpty()) uit.add(r);
        return uit;
    }

    /** Hoeveel herstelcodes nog niet gebruikt zijn. */
    static int codesOver(String codes) {
        int n = 0;
        for (String r : codeRegels(codes)) if (!r.startsWith(GEBRUIKT)) n++;
        return n;
    }

    /** Herstelcodes van een website bewaren (telt niet als aanpassing van een item uit een bron; wel een eerdere versie). */
    boolean zetCodes(String id, String codes, long nu) {
        Item i = zoek(id);
        String n = schoneCodes(codes);
        if (i == null || i.codes.equals(n)) return false;
        versieVan(i, nu, DOOR_ZELF);
        i.codes = n; i.gewijzigd = nu;
        return true;
    }

    /** Eén herstelcode (regel {@code nr}) gebruikt of toch niet. Geen eerdere versie: er gaat niets verloren. */
    boolean codeGebruikt(String id, int nr, boolean gebruikt) {
        Item i = zoek(id);
        if (i == null) return false;
        List<String> l = codeRegels(i.codes);
        if (nr < 0 || nr >= l.size() || l.get(nr).startsWith(GEBRUIKT) == gebruikt) return false;
        l.set(nr, gebruikt ? GEBRUIKT + l.get(nr) : l.get(nr).substring(GEBRUIKT.length()));
        i.codes = schoneCodes(join(l));
        return true;
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String x : l) { if (b.length() > 0) b.append('\n'); b.append(x); }
        return b.toString();
    }

    WachtwoordKluis kopieVoorImport() {
        WachtwoordKluis k = new WachtwoordKluis();
        for (Item i : items) k.items.add(i.kopie());
        for (Item i : prullenbak) k.prullenbak.add(i.kopie());
        k.weg.addAll(weg); k.kpMappen = kpMappen; k.eigenMappen.addAll(eigenMappen);
        k.hernoemd.putAll(hernoemd); k.dagen = dagen; k.maxVersies = maxVersies; k.opgeruimd = opgeruimd;
        k.gedeeld.addAll(gedeeld);
        k.herstel = herstel; // wordt na het maken nooit veranderd, alleen vervangen
        return k;
    }

    /** Alleen labels en veldnamen: nooit de waarden die verschillen. */
    static List<String> wijzigSoorten(Item oud, Item nieuw, boolean en) {
        List<String> uit = new ArrayList<>();
        if (!oud.soort.equals(nieuw.soort)) uit.add(en ? "type" : "type");
        if (!oud.titel.equals(nieuw.titel)) uit.add(en ? "title" : "naam");
        if (!oud.gebruiker.equals(nieuw.gebruiker)) uit.add(en ? "username" : "gebruikersnaam");
        if (!oud.wachtwoord.equals(nieuw.wachtwoord)) uit.add(en ? "password" : "wachtwoord");
        if (!oud.notitie.equals(nieuw.notitie)) uit.add(en ? "note" : "notitie");
        if (!oud.websites.equals(nieuw.websites)) uit.add(en ? "websites" : "websites");
        if (!nieuw.totp.isEmpty() && !oud.totp.equals(nieuw.totp)) uit.add("2FA"); // een bron zonder sleutel wist hem niet
        if (!oud.map.equals(nieuw.map)) uit.add(en ? "folder" : "map");
        return uit;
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
        if (!i.codes.isEmpty()) o.put("codes", i.codes);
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
        i.codes = schoneCodes(o.optString("codes", ""));
    }

    String json() {
        try {
            JSONArray a = new JSONArray(), pb = new JSONArray();
            for (Item i : items) a.put(itemJson(i));
            for (Item i : prullenbak) pb.put(itemJson(i).put("verwijderd", i.verwijderd).put("reden", i.reden));
            JSONObject uit = new JSONObject().put("format", FORMAT).put("items", a).put("prullenbak", pb).put("weg", new JSONArray(weg)).put("kpMappen", kpMappen)
                    .put("mappen", new JSONArray(new ArrayList<>(eigenMappen))).put("hernoemd", new JSONObject(hernoemd));
            if (herstel != null) uit.put("herstel", herstel);
            if (!gedeeld.isEmpty()) {
                JSONArray gd = new JSONArray();
                for (WachtwoordLink l : gedeeld) gd.put(l.json());
                uit.put("gedeeld", gd);
            }
            return uit.toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private static JSONObject itemJson(Item i) throws JSONException {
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
        if (!i.versies.isEmpty()) {
            JSONArray v = new JSONArray();
            for (Versie x : i.versies) v.put(velden(x.inhoud).put("van", x.inhoud.gewijzigd).put("tot", x.tot).put("door", x.door));
            o.put("versies", v);
        }
        return o;
    }

    private static Item leesItem(JSONObject o, Set<String> ids) {
        Item i = new Item();
        velden(o, i);
        i.id = o.optString("id", "");
        if (!i.id.matches("[0-9a-f]{8,64}") || !ids.add(i.id)) { i.id = nieuwId(); ids.add(i.id); }
        i.gemaakt = o.optLong("gemaakt"); i.gewijzigd = o.optLong("gewijzigd", i.gemaakt);
        i.favoriet = o.optBoolean("favoriet");
        i.map = schoneMap(o.optString("map", ""));
        i.wwSinds = Math.max(0, o.optLong("wwSinds"));
        JSONObject b = o.optJSONObject("bron");
        if (b != null && (KEEPASS.equals(b.optString("s")) || BITWARDEN.equals(b.optString("s"))) && !b.optString("id").isEmpty()) {
            i.bron = b.optString("s"); i.bronId = kap(b.optString("id"), 200); i.vinger = kap(b.optString("v", ""), 128);
            i.bronMap = schoneMap(b.optString("m", ""));
            i.eigen = o.optBoolean("eigen");
            JSONObject c = o.optJSONObject("conflict");
            if (c != null) { i.conflict = new Item(); velden(c, i.conflict); i.conflict.vinger = kap(c.optString("v", ""), 128); }
        }
        String h = o.optString("herkomst", "");
        i.herkomst = KEEPASS.equals(h) || BITWARDEN.equals(h) ? h : i.bron; // oudere kluis: uit de bron van nu
        JSONArray v = o.optJSONArray("versies");
        for (int n = 0; v != null && n < v.length() && i.versies.size() < MAX_VERSIES; n++) {
            JSONObject x = v.optJSONObject(n);
            if (x == null) continue;
            Versie ve = new Versie();
            ve.inhoud = new Item();
            velden(x, ve.inhoud);
            ve.inhoud.gewijzigd = Math.max(0, x.optLong("van"));
            ve.tot = Math.max(0, x.optLong("tot"));
            String d = x.optString("door", DOOR_ZELF);
            ve.door = DOOR_TERUG.equals(d) || KEEPASS.equals(d) || BITWARDEN.equals(d) ? d : DOOR_ZELF;
            i.versies.add(ve);
        }
        return i;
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
        for (int n = 0; n < a.length(); n++) k.items.add(leesItem(a.getJSONObject(n), ids));
        JSONArray pb = root.optJSONArray("prullenbak");
        for (int n = 0; pb != null && n < pb.length() && k.prullenbak.size() < MAX_ITEMS; n++) {
            JSONObject o = pb.optJSONObject(n);
            if (o == null) continue;
            Item i = leesItem(o, ids);
            i.verwijderd = Math.max(0, o.optLong("verwijderd"));
            String r = o.optString("reden", REDEN_ZELF);
            i.reden = REDEN_BRON.equals(r) || REDEN_BRONLEEG.equals(r) || REDEN_LEEG.equals(r) ? r : REDEN_ZELF;
            k.prullenbak.add(i);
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
        JSONArray gd = root.optJSONArray("gedeeld");
        for (int n = 0; gd != null && n < gd.length() && k.gedeeld.size() < WachtwoordLink.MAX_LINKS; n++) {
            WachtwoordLink l = WachtwoordLink.lees(gd.optJSONObject(n));
            if (l != null) k.gedeeld.add(l);
        }
        JSONObject hs = root.optJSONObject("herstel");
        if (WachtwoordHerstel.goedeStaat(hs)) k.herstel = hs;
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
    void bewaar(Item nieuw, long nu) { bewaar(nieuw, nu, DOOR_ZELF); }

    private void bewaar(Item nieuw, long nu, String door) {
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
        nieuw.codes = schoneCodes(nieuw.codes);
        boolean anders = !velden(oud, nieuw), codes = !oud.codes.equals(nieuw.codes);
        // Alleen een 2FA-sleutel erbij: dat is een aanvulling, het item blijft zijn bron volgen (die wist hem nooit).
        boolean aanvulling = oud.totp.isEmpty() && zonderTotp(oud, nieuw);
        if (anders || codes) versieVan(oud, nu, door);
        oud.codes = nieuw.codes;
        if (!oud.wachtwoord.equals(nieuw.wachtwoord)) oud.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
        oud.favoriet = nieuw.favoriet; oud.map = schoneMap(nieuw.map);
        oud.soort = nieuw.soort; oud.titel = nieuw.titel; oud.gebruiker = nieuw.gebruiker; oud.wachtwoord = nieuw.wachtwoord;
        oud.notitie = nieuw.notitie; oud.websites = new ArrayList<>(nieuw.websites); oud.totp = nieuw.totp;
        if (anders || codes) oud.gewijzigd = nu;
        if (anders && !aanvulling && !oud.bron.isEmpty()) oud.eigen = true;
    }

    /** Zelfde inhoud (soort, velden, websites, 2FA-sleutel, herstelcodes)? */
    static boolean gelijk(Item a, Item b) { return velden(a, b) && a.codes.equals(schoneCodes(b.codes)); }

    /** Gelijk op de 2FA-sleutel na? */
    private static boolean zonderTotp(Item a, Item b) {
        Item k = b.kopie();
        k.totp = a.totp;
        return velden(a, k);
    }

    /** Zegt de bron hetzelfde als het item, ook als hij geen 2FA-sleutel kent die hier wel staat? */
    private static boolean zelfde(Item oud, Item bron) { return bron.totp.isEmpty() ? zonderTotp(oud, bron) : velden(oud, bron); }

    /** Staat er in een item dat zijn bron volgt iets wat alleen in Tools staat (herstelcodes, een eigen 2FA-sleutel)? */
    private static boolean alleenHier(Item i) {
        return !i.codes.isEmpty() || !i.totp.isEmpty() && !vinger(i.titel, i.gebruiker, i.wachtwoord, i.notitie, i.websites, i.totp).equals(i.vinger);
    }

    private static boolean velden(Item a, Item b) {
        return a.soort.equals(b.soort) && a.titel.equals(b.titel) && a.gebruiker.equals(b.gebruiker)
                && a.wachtwoord.equals(b.wachtwoord) && a.notitie.equals(b.notitie) && a.websites.equals(b.websites)
                && a.totp.equals(b.totp);
    }

    // ---------- versies ----------

    /** Bewaart de inhoud van nu als eerdere versie (vóór een verandering door {@code door}). */
    private void versieVan(Item i, long nu, String door) {
        if (maxVersies <= 0) { i.versies.clear(); return; }
        Versie v = new Versie();
        v.inhoud = new Item();
        v.inhoud.soort = i.soort; v.inhoud.titel = i.titel; v.inhoud.gebruiker = i.gebruiker; v.inhoud.wachtwoord = i.wachtwoord;
        v.inhoud.notitie = i.notitie; v.inhoud.websites = new ArrayList<>(i.websites); v.inhoud.totp = i.totp; v.inhoud.codes = i.codes; v.inhoud.gewijzigd = i.gewijzigd;
        v.tot = nu; v.door = door;
        i.versies.add(0, v);
        while (i.versies.size() > maxVersies) i.versies.remove(i.versies.size() - 1);
    }

    /** Een eerdere versie terugzetten: die wordt de inhoud van nu (en wat er nu stond een eerdere versie). */
    boolean herstelVersie(String id, int index, long nu) {
        Item i = zoek(id);
        if (i == null || index < 0 || index >= i.versies.size()) return false;
        Item v = i.versies.get(index).inhoud, n = i.kopie();
        n.soort = v.soort; n.titel = v.titel; n.gebruiker = v.gebruiker; n.wachtwoord = v.wachtwoord; n.notitie = v.notitie;
        n.websites = new ArrayList<>(v.websites); n.totp = v.totp; n.codes = v.codes;
        if (gelijk(i, n)) return false;
        bewaar(n, nu, DOOR_TERUG);
        return true;
    }

    // ---------- prullenbak ----------

    private void naarPrullenbak(Item i, long nu, String reden) {
        i.verwijderd = nu; i.reden = reden; i.conflict = null;
        prullenbak.add(0, i);
        // Hooguit MAX_ITEMS (20.000): dan gaat de oudste eruit, ook als die er nog geen 'dagen' in stond.
        while (prullenbak.size() > MAX_ITEMS) prullenbak.remove(prullenbak.size() - 1);
    }

    Item inPrullenbak(String id) {
        for (Item i : prullenbak) if (i.id.equals(id)) return i;
        return null;
    }

    /** Weghalen naar de prullenbak; een item uit een bron komt daarna niet terug bij bijwerken. */
    boolean verwijder(String id) { return verwijder(id, System.currentTimeMillis()); }

    boolean verwijder(String id, long nu) {
        Item i = zoek(id);
        if (i == null) return false;
        items.remove(i);
        if (!i.bron.isEmpty()) weg.add(i.bron + ":" + i.bronId);
        naarPrullenbak(i, nu, REDEN_ZELF);
        return true;
    }

    /** Meerdere items naar de prullenbak (zoals {@link #verwijder}); geeft hoeveel er weg zijn. */
    int verwijderAlle(java.util.Collection<String> ids) { return verwijderAlle(ids, System.currentTimeMillis()); }

    int verwijderAlle(java.util.Collection<String> ids, long nu) {
        Set<String> kies = new HashSet<>(ids);
        int n = 0;
        for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) {
            Item i = it.next();
            if (!kies.contains(i.id)) continue;
            it.remove();
            n++;
            if (!i.bron.isEmpty()) weg.add(i.bron + ":" + i.bronId);
            naarPrullenbak(i, nu, REDEN_ZELF);
        }
        return n;
    }

    /**
     * Uit de prullenbak terug in de kluis. Volgt het de bron nog (zelf weggehaald en de bron heeft het nog), dan blijft het
     * de bron volgen; anders staat het er los (de herkomst blijft). null = niet gevonden of de kluis is vol.
     */
    Item terugzetten(String id) {
        Item i = inPrullenbak(id);
        if (i == null || items.size() >= MAX_ITEMS) return null;
        prullenbak.remove(i);
        String reden = i.reden;
        i.verwijderd = 0; i.reden = "";
        if (zoek(i.id) != null) i.id = nieuwId();
        if (!i.bron.isEmpty()) {
            weg.remove(i.bron + ":" + i.bronId);
            boolean dubbel = false;
            for (Item x : items) if (x.bron.equals(i.bron) && x.bronId.equals(i.bronId)) { dubbel = true; break; }
            // Volgt de bron weer, tenzij de bron het niet meer heeft (reden bron, ook gezet als het later uit de bron
            // verdween) of er intussen al een item is dat die bron volgt.
            if (REDEN_BRON.equals(reden) || dubbel) { i.bron = ""; i.bronId = ""; i.vinger = ""; i.eigen = false; i.bronMap = ""; }
        }
        items.add(i);
        return i;
    }

    /** Alles uit de prullenbak terug (zoals {@link #terugzetten}); geeft hoeveel er terug zijn. */
    int allesTerug() {
        int n = 0;
        for (Item i : new ArrayList<>(prullenbak)) if (terugzetten(i.id) != null) n++;
        return n;
    }

    /** Eén item uit de prullenbak definitief weg. */
    boolean definitief(String id) {
        Item i = inPrullenbak(id);
        return i != null && prullenbak.remove(i);
    }

    /** De prullenbak legen; geeft hoeveel er definitief weg zijn. */
    int leegPrullenbak() {
        int n = prullenbak.size();
        prullenbak.clear();
        return n;
    }

    /** Wanneer dit item vanzelf definitief weggaat. */
    long wegOp(Item i) { return i.verwijderd + dagen * DAG; }

    /**
     * Wat langer dan {@link #dagen} in de prullenbak staat definitief weg, en eerdere versies tot {@link #maxVersies}.
     * Geeft hoeveel er uit de prullenbak weg gingen; {@link #opruimenBewaren} zegt of er daarna bewaard moet worden.
     */
    int opruimen(long nu) {
        int n = 0;
        for (java.util.Iterator<Item> it = prullenbak.iterator(); it.hasNext(); ) {
            Item i = it.next();
            // Zonder tijd of meer dan een jaar in de toekomst (beschadigd): vanaf nu tellen, anders blijft het altijd staan.
            // Een klok die terugging (verwijderd iets na nu) laat het staan: dan nooit te vroeg weg.
            if (i.verwijderd <= 0 || i.verwijderd > nu + 365 * DAG) { i.verwijderd = nu; tijdGezet = true; continue; }
            if (i.verwijderd <= nu && nu - i.verwijderd >= dagen * DAG) { it.remove(); n++; }
        }
        boolean minder = false;
        int max = Math.max(0, maxVersies);
        for (List<Item> l : java.util.Arrays.asList(items, prullenbak))
            for (Item i : l) while (i.versies.size() > max) { i.versies.remove(i.versies.size() - 1); minder = true; }
        if (minder) ingekort = true;
        return n;
    }

    /** Er vielen bij opruimen eerdere versies af (de instelling werd lager). */
    boolean ingekort;
    /** Opruimen gaf een item in de prullenbak zonder bruikbare tijd de tijd van nu. */
    boolean tijdGezet;

    /** Moet de kluis na laden bewaard worden omdat opruimen iets veranderde? */
    boolean opruimenBewaren() { return opgeruimd > 0 || ingekort || tijdGezet; }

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
        long nu = System.currentTimeMillis();
        for (java.util.Iterator<Item> it = items.iterator(); it.hasNext(); ) {
            Item i = it.next();
            if (!bron.equals(i.bron)) continue;
            it.remove(); n++;
            naarPrullenbak(i, nu, REDEN_BRONLEEG);
        }
        for (java.util.Iterator<String> it = weg.iterator(); it.hasNext(); ) if (it.next().startsWith(bron + ":")) it.remove();
        if (KEEPASS.equals(bron)) kpMappen = false;
        return n;
    }

    /** De hele kluis leeg: alle items naar de prullenbak, en vergeten wat weggehaald was. De bronnen blijven gekoppeld. */
    int leeg() {
        int n = items.size();
        long nu = System.currentTimeMillis();
        for (Item i : new ArrayList<>(items)) naarPrullenbak(i, nu, REDEN_LEEG);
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
        if (!zelfde(i, c)) versieVan(i, nu, i.bron);
        if (!i.wachtwoord.equals(c.wachtwoord)) i.wwSinds = c.wachtwoord.isEmpty() ? 0 : nu;
        i.soort = c.soort; i.titel = c.titel; i.gebruiker = c.gebruiker; i.wachtwoord = c.wachtwoord; i.notitie = c.notitie;
        i.websites = new ArrayList<>(c.websites); if (!c.totp.isEmpty()) i.totp = c.totp; i.vinger = c.vinger; i.eigen = false; i.conflict = null; i.gewijzigd = nu;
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
        i.map = schoneMap(s.map == null ? "" : s.map); i.bronMap = i.map;
        i.favoriet = s.favoriet;
        return i;
    }

    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, long nu) { return samenvoegen(bron, lijst, null, nu); }

    /**
     * Voegt wat de bron nu geeft samen met de kluis (zie de uitleg bovenaan). Een lege bron haalt niets weg.
     * {@code ookAanwezig}: id's die wel in de bron staan maar niet te lezen waren; die gaan niet weg.
     */
    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig, long nu) {
        return samenvoegen(bron, lijst, ookAanwezig, nu, false, null, false);
    }

    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig, long nu,
            List<String> verschillen, boolean en) {
        return samenvoegen(bron, lijst, ookAanwezig, nu, false, verschillen, en);
    }

    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig, long nu, boolean alleenAanvullen) {
        return samenvoegen(bron, lijst, ookAanwezig, nu, alleenAanvullen, null, false);
    }

    /**
     * {@code alleenAanvullen}: nieuw en bijgewerkt wel, maar niets weghalen (een export van Bitwarden, of een oudere kopie
     * die nog geen notities kent). {@code verschillen}: voor de voorvertoning, alleen namen van velden.
     */
    Uitkomst samenvoegen(String bron, List<WachtwoordLijst.Item> lijst, Set<String> ookAanwezig, long nu, boolean alleenAanvullen,
            List<String> verschillen, boolean en) {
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
            if (!s.mapBekend) { nieuw.bronMap = oud != null ? oud.bronMap : ""; }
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
                meldVerschil(verschillen, oud, nieuw, en ? "Updated" : "Bijgewerkt", en);
                if (!zelfde(oud, nieuw)) versieVan(oud, nu, bron);
                if (!oud.wachtwoord.equals(nieuw.wachtwoord)) oud.wwSinds = nieuw.wachtwoord.isEmpty() ? 0 : nu;
                oud.soort = nieuw.soort; oud.titel = nieuw.titel; oud.gebruiker = nieuw.gebruiker; oud.wachtwoord = nieuw.wachtwoord;
                oud.notitie = nieuw.notitie; oud.websites = nieuw.websites; oud.vinger = nieuw.vinger; oud.gewijzigd = nu;
                // Een bron zonder 2FA-sleutel wist de sleutel hier nooit: zonder die sleutel kom je er niet meer in.
                if (!nieuw.totp.isEmpty()) oud.totp = nieuw.totp;
                oud.conflict = null;
                u.bijgewerkt++;
            } else if (zelfde(oud, nieuw)) {
                // Rene paste het zo aan als de bron het nu zegt: weer gelijk, het volgt de bron weer.
                oud.vinger = nieuw.vinger; oud.eigen = false; oud.conflict = null;
            } else if (oud.conflict == null || !oud.conflict.vinger.equals(nieuw.vinger)) {
                meldVerschil(verschillen, oud, nieuw, en ? "Conflict" : "Conflict", en);
                oud.conflict = nieuw;
                u.conflict++;
            }
        }
        if (!gezien.isEmpty() && !alleenAanvullen) {
            if (ookAanwezig != null) gezien.addAll(ookAanwezig);
            List<Item> houd = new ArrayList<>();
            for (Item i : items) {
                if (!bron.equals(i.bron) || gezien.contains(i.bronId)) { houd.add(i); continue; }
                if (i.eigen || alleenHier(i)) { i.bron = ""; i.bronId = ""; i.vinger = ""; i.eigen = false; i.conflict = null; houd.add(i); u.losgemaakt++; }
                else { u.weg++; naarPrullenbak(i, nu, REDEN_BRON); }
            }
            items.clear(); items.addAll(houd);
            // Wat Rene weghaalde en ook uit de bron verdween, hoeft niet meer onthouden te worden.
            List<String> nogNodig = new ArrayList<>();
            for (String w : weg) if (!w.startsWith(bron + ":") || gezien.contains(w.substring(bron.length() + 1))) nogNodig.add(w);
            // Wat in de prullenbak staat en nu ook uit de bron verdween: na terugzetten los van de bron.
            for (Item i : prullenbak) if (bron.equals(i.bron) && !gezien.contains(i.bronId)) i.reden = REDEN_BRON;
            weg.clear(); weg.addAll(nogNodig);
        }
        return u;
    }

    private static void meldVerschil(List<String> regels, Item oud, Item nieuw, String soort, boolean en) {
        if (regels == null || regels.size() >= 30) return;
        List<String> velden = wijzigSoorten(oud, nieuw, en);
        StringBuilder regel = new StringBuilder(soort).append(" · ").append(kap(oud.titel, 80));
        for (int n = 0; n < velden.size(); n++) regel.append(n == 0 ? ": " : ", ").append(velden.get(n));
        regels.add(regel.toString());
    }

    /** Bitwarden-regels als items voor {@link #samenvoegen}. */
    static List<WachtwoordLijst.Item> uitBitwarden(List<BitwardenKluis.Regel> regels) {
        List<WachtwoordLijst.Item> uit = new ArrayList<>();
        for (BitwardenKluis.Regel r : regels) {
            WachtwoordLijst.Item i = new WachtwoordLijst.Item(r.titel, r.gebruiker, r.wachtwoord, r.notitie, r.websites);
            i.bronId = r.id == null ? "" : r.id;
            i.totp = r.totp == null ? "" : r.totp;
            i.mapBekend = r.map != null;
            i.map = r.map == null ? "" : r.map;
            i.favoriet = r.favoriet;
            uit.add(i);
        }
        return uit;
    }

    /**
     * Een Bitwarden-kopie samenvoegen. Een kopie van vóór mappen en notities (zonder "folders") haalt niets weg en laat
     * de mappen staan; die komt bij de volgende sync vanzelf in de nieuwe vorm.
     */
    Uitkomst bitwardenKopie(List<BitwardenKluis.Regel> regels, JSONObject kopie, long nu) {
        return samenvoegen(BITWARDEN, uitBitwarden(regels), bitwardenAanwezig(kopie), nu, !nieuweKopie(kopie));
    }

    /**
     * Id's die niet weg mogen: alles in de kopie (ook wat niet te lezen was), en wat hier later binnenkwam dan deze kopie
     * (een export van na de laatste sync).
     */
    Set<String> bitwardenAanwezig(JSONObject kopie) {
        Set<String> aanwezig = bitwardenIds(kopie);
        long opgehaald = kopie == null ? 0 : kopie.optLong("updated");
        if (opgehaald > 0) for (Item i : items) if (BITWARDEN.equals(i.bron) && i.gemaakt > opgehaald) aanwezig.add(i.bronId);
        return aanwezig;
    }

    static boolean nieuweKopie(JSONObject kopie) { return kopie != null && kopie.optJSONObject("folders") != null; }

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
    /** Leestekens die bijna elke website aanneemt, en de tekens die op elkaar lijken (alleen als Rene ze wil). */
    static final String TEKENS_EENVOUDIG = "-_.!", LETTERS_LIJKEND = "lIO", CIJFERS_LIJKEND = "01";

    static final int MIN_LENGTE = 8, MAX_LENGTE = 64;

    /** Een willekeurig wachtwoord zonder tekens die op elkaar lijken (0/O, 1/l/I). */
    static String genereer(int lengte, boolean cijfers, boolean tekens, Random r) {
        return genereer(lengte, cijfers, tekens ? TEKENS : "", false, r);
    }

    /** Een willekeurig wachtwoord; van elke gekozen soort minstens één teken. {@code leestekens} leeg = zonder. */
    static String genereer(int lengte, boolean cijfers, String leestekens, boolean lijkend, Random r) {
        final String cijferSet = lijkend ? CIJFERS + CIJFERS_LIJKEND : CIJFERS;
        final boolean tekens = !leestekens.isEmpty();
        lengte = Math.max(MIN_LENGTE, Math.min(MAX_LENGTE, lengte));
        String alles = LETTERS + (lijkend ? LETTERS_LIJKEND : "") + (cijfers ? cijferSet : "") + leestekens;
        char[] uit = new char[lengte];
        for (int n = 0; n < 100; n++) {
            boolean cijfer = false, teken = false, klein = false, groot = false;
            for (int i = 0; i < lengte; i++) {
                char c = alles.charAt(r.nextInt(alles.length()));
                uit[i] = c;
                if (cijferSet.indexOf(c) >= 0) cijfer = true;
                else if (leestekens.indexOf(c) >= 0) teken = true;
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

    /** Laadt de kluis met de instellingen van nu en ruimt de prullenbak en oude versies op ({@link #opgeruimd}). */
    static WachtwoordKluis laad(Context c) throws Exception {
        byte[] b = ontsleuteld(c);
        WachtwoordKluis k;
        if (b == null) k = new WachtwoordKluis();
        else try { k = lees(new String(b, StandardCharsets.UTF_8)); }
        finally { java.util.Arrays.fill(b, (byte) 0); }
        k.dagen = WachtwoordInstellingen.dagen(c);
        k.maxVersies = WachtwoordInstellingen.versies(c);
        k.opgeruimd = k.opruimen(System.currentTimeMillis());
        return k;
    }

    /** Bewaart een momentopname; een oudere momentopname dan de laatst geschreven wordt overgeslagen. */
    static boolean schrijf(Context c, String json, long volgnummer) throws Exception {
        synchronized (LOCK) {
            if (volgnummer > 0 && volgnummer <= geschreven) return false;
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            try {
                if (b.length > MAX_BYTES) throw new Exception("te groot");
                File f = bestand(c), dir = f.getParentFile();
                if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new Exception("map");
                Kluis.writeEncrypted(f, b);
                if (volgnummer > 0) geschreven = volgnummer;
                WachtwoordHerstelMap.straks(c, json.contains("\"herstel\"")); // het herstelbestand van de authenticator volgt elke wijziging
                return true;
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
    static Uitkomst bijwerken(Context c, List<BitwardenKluis.Regel> regels, JSONObject kopie) throws Exception {
        synchronized (LOCK) {
            if (isOpen()) return null;
            WachtwoordKluis k = laad(c);
            Uitkomst u = k.bitwardenKopie(regels, kopie, System.currentTimeMillis());
            if (u.nieuw + u.bijgewerkt + u.conflict + u.weg + u.losgemaakt + u.verplaatst == 0 && !k.opruimenBewaren()) return u;
            if (k.opgeruimd > 0) App.log(c, "WACHTWOORDEN", "prullenbak: " + k.opgeruimd + " definitief weg");
            k.sorteer();
            schrijf(c, k.json(), 0);
            return u;
        }
    }
}
