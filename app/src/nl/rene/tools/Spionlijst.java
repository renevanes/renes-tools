package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kenmerken van bekende spyware (wens van Rene, 07-12-2026: ook op hack en afluisteren letten). Zuiver, getest in
 * {@code SpionlijstTest}. Bronnen: de verzameling van het MVT-project (indicators.yaml: per onderzoek een STIX2-bestand
 * van Amnesty International, het MVT-project of Echap), opgehaald van één vast adres, en de servers uit de
 * stalkerware-lijst van Echap. Er gaat niets van de telefoon mee: de bestanden worden in hun geheel opgehaald en het
 * vergelijken gebeurt hier.
 *
 * Bewust geen volledige YAML- of STIX-lezer: alleen de vormen die deze bestanden hebben, in één doorloop zonder
 * zoekpatronen. Wat er niet op lijkt, wordt overgeslagen.
 */
final class Spionlijst {
    private Spionlijst() { }

    /** Het overzicht van het MVT-project (vast adres). */
    static final String INDEX_URL = "https://raw.githubusercontent.com/mvt-project/mvt-indicators/main/indicators.yaml";
    /**
     * Alleen bestanden van deze eigenaren op GitHub (onderzoekers die we kennen). Echap (AssoEchap) staat er bewust niet
     * bij: die lijst komt al als ioc.yaml binnen, en de STIX-versie is groter dan wat Tools in één keer ophaalt.
     */
    static final String[] EIGENAREN = {"AmnestyTech", "mvt-project"};
    /** Per bestand hooguit zoveel tekst (gelijk aan wat {@code WebHaal.haal} in één keer leest). */
    static final int MAX_BESTANDEN = 30, MAX_INDEX = 200_000, MAX_STIX = 4 * 1024 * 1024;
    static final int MAX_DOMEINEN = 60_000, MAX_PAKKETTEN = 20_000;

    /** Eén bestand uit het overzicht. */
    static final class Bestand {
        final String naam, url;
        Bestand(String naam, String url) { this.naam = naam; this.url = url; }
    }

    /** Wat er na het lezen over is: domein → naam van de bron, pakket → naam van de bron. */
    static final class Lijst {
        final Map<String, String> domeinen = new HashMap<>(), pakketten = new HashMap<>();
        final List<String> bronnen = new ArrayList<>();
        long opgehaald;
        boolean leeg() { return domeinen.isEmpty() && pakketten.isEmpty(); }
    }

    // ---------------------------------------------------------------- indicators.yaml

    private static String waarde(String s) {
        String v = s.trim();
        int h = v.indexOf(" #");
        if (h >= 0) v = v.substring(0, h).trim();
        if (v.length() >= 2 && (v.charAt(0) == '"' || v.charAt(0) == '\'') && v.charAt(v.length() - 1) == v.charAt(0)) v = v.substring(1, v.length() - 1);
        return v.trim();
    }

    private static boolean eigenaar(String s) {
        for (String e : EIGENAREN) if (e.equals(s)) return true;
        return false;
    }

    /** Een deel van een pad of naam op GitHub: letters, cijfers, punt, streep, liggend streepje; geen "..". */
    static boolean deel(String s, boolean pad) {
        if (s == null || s.isEmpty() || s.length() > 200 || s.contains("..")) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '-' || c == '_' || pad && c == '/';
            if (!ok) return false;
        }
        return !pad || !s.startsWith("/");
    }

    /**
     * Leest het overzicht: per item een naam en de plek op GitHub (owner, repo, branch, path). Alleen eigenaren uit
     * {@link #EIGENAREN} en een pad dat op .stix2 eindigt; het adres maakt Tools zelf (raw.githubusercontent.com).
     */
    static List<Bestand> leesIndex(String yaml) {
        List<Bestand> uit = new ArrayList<>();
        if (yaml == null || yaml.length() > MAX_INDEX) return uit;
        String naam = "", owner = "", repo = "", branch = "", path = "";
        int ghInsprong = -1; // insprong van "github:" binnen dit item, -1 = niet erin
        String[] regels = yaml.split("\n", -1);
        for (int i = 0; i <= regels.length; i++) {
            String r = i < regels.length ? regels[i] : "-";
            if (r.endsWith("\r")) r = r.substring(0, r.length() - 1);
            if (r.length() > 500) continue;
            String t = r.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int insprong = r.indexOf(t.charAt(0));
            // een nieuw item: een streepje helemaal links of na hooguit twee spaties (lijsten in een item springen verder in)
            if (insprong <= 2 && (t.equals("-") || t.startsWith("- "))) {
                if (!naam.isEmpty() && eigenaar(owner) && deel(repo, false) && deel(branch, false) && deel(path, true) && path.endsWith(".stix2") && uit.size() < MAX_BESTANDEN)
                    uit.add(new Bestand(naam.length() > 80 ? naam.substring(0, 80) : naam, "https://raw.githubusercontent.com/" + owner + "/" + repo + "/" + branch + "/" + path));
                naam = ""; owner = ""; repo = ""; branch = ""; path = ""; ghInsprong = -1;
                if (t.equals("-")) continue;
                t = t.substring(2).trim();
                insprong += 2;
            }
            if (t.startsWith("- ")) continue; // een waarde in een lijst (sources, references)
            int d = t.indexOf(':');
            if (d <= 0) continue;
            String sleutel = t.substring(0, d).trim(), w = waarde(t.substring(d + 1));
            if (ghInsprong >= 0 && insprong <= ghInsprong) ghInsprong = -1;
            if ("github".equals(sleutel) && w.isEmpty()) { ghInsprong = insprong; continue; }
            if (ghInsprong < 0) { if ("name".equals(sleutel)) naam = w; continue; }
            if ("owner".equals(sleutel)) owner = w;
            else if ("repo".equals(sleutel)) repo = w;
            else if ("branch".equals(sleutel)) branch = w;
            else if ("path".equals(sleutel)) path = w;
        }
        return uit;
    }

    // ---------------------------------------------------------------- STIX2

    /** Een domeinnaam zoals in de lijsten: kleine letters, punten, geen IP-adres. Anders null. */
    static String domein(String s) {
        if (s == null) return null;
        String d = s.trim().toLowerCase(Locale.ROOT);
        if (d.startsWith("*.")) d = d.substring(2);
        while (d.endsWith(".")) d = d.substring(0, d.length() - 1);
        if (d.length() < 4 || d.length() > 253 || d.indexOf('.') < 0 || d.startsWith(".") || d.startsWith("-")) return null;
        boolean alleenCijfers = true;
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '.' || c == '-' || c == '_')) return null;
            if (c >= 'a' && c <= 'z') alleenCijfers = false;
        }
        return alleenCijfers ? null : d;
    }

    private static boolean pakketnaam(String s) {
        if (s == null || s.length() > 200 || s.indexOf('.') < 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '_')) return false;
        }
        return !s.startsWith(".") && !s.endsWith(".") && !s.contains("..");
    }

    /**
     * Haalt uit een STIX2-bestand de patronen {@code domain-name:value = '…'} en {@code app:id = '…'}. Leest de tekst
     * zoals hij is (ook een patroon met OR); alles wat geen domein of pakketnaam is, valt weg.
     */
    static void leesStix(String tekst, String bron, Lijst l) {
        if (tekst == null || tekst.length() > MAX_STIX) return;
        zoek(tekst, "domain-name:value", bron, l, true);
        zoek(tekst, "app:id", bron, l, false);
    }

    private static void zoek(String tekst, String sleutel, String bron, Lijst l, boolean dom) {
        int van = 0;
        while (true) {
            int p = tekst.indexOf(sleutel, van);
            if (p < 0) return;
            van = p + sleutel.length();
            int q = van;
            while (q < tekst.length() && (tekst.charAt(q) == ' ' || tekst.charAt(q) == '=')) q++;
            if (q >= tekst.length() || tekst.charAt(q) != '\'') continue;
            int eind = -1, grens = Math.min(tekst.length(), q + 262); // begrensd zoeken: geen kwadratische tijd bij een kwaadaardig bestand
            for (int k = q + 1; k < grens; k++) if (tekst.charAt(k) == '\'') { eind = k; break; }
            if (eind < 0) continue;
            String w = tekst.substring(q + 1, eind);
            van = eind + 1;
            if (dom) {
                String d = domein(w);
                if (d != null && !wijdverbreid(d) && l.domeinen.size() < MAX_DOMEINEN && !l.domeinen.containsKey(d)) l.domeinen.put(d, bron);
            } else if (pakketnaam(w) && l.pakketten.size() < MAX_PAKKETTEN && !l.pakketten.containsKey(w)) l.pakketten.put(w, bron);
        }
    }

    // ---------------------------------------------------------------- vergelijken

    /**
     * Domeinen van grote diensten die in een lijst kunnen staan omdat spyware ze (ook) gebruikt, maar die gewone apps
     * de hele dag gebruiken. Staan ze zelf op een lijst, dan tellen ze niet (een eigen subdomein wel).
     */
    static final java.util.Set<String> WIJD = new java.util.HashSet<>(java.util.Arrays.asList(
            "google.com", "googleapis.com", "gstatic.com", "firebaseio.com", "firebaseapp.com", "appspot.com", "web.app",
            "amazonaws.com", "cloudfront.net", "azurewebsites.net", "cloudflare.com", "github.com", "githubusercontent.com",
            "github.io", "dropbox.com", "telegram.org", "t.me", "whatsapp.net", "whatsapp.com", "facebook.com", "fbcdn.net",
            "instagram.com", "microsoft.com", "apple.com", "icloud.com", "pastebin.com", "bit.ly", "ngrok.io", "000webhostapp.com",
            "herokuapp.com", "blogspot.com", "wordpress.com", "youtube.com", "twitter.com", "x.com", "akamaihd.net"));

    static boolean wijdverbreid(String domein) { return domein != null && WIJD.contains(domein); }

    /**
     * Staat deze naam (of een domein erboven: a.b.voorbeeld.nl → b.voorbeeld.nl → voorbeeld.nl) op de lijst? Geeft de
     * naam van de bron, anders null. Een topdomein alleen ("nl") telt nooit.
     */
    static String treffer(Map<String, String> domeinen, String naam) {
        String d = domein(naam);
        if (d == null || domeinen == null || domeinen.isEmpty()) return null;
        while (d.indexOf('.') > 0) {
            String b = domeinen.get(d);
            if (b != null) return b;
            d = d.substring(d.indexOf('.') + 1);
        }
        return null;
    }

    // ---------------------------------------------------------------- bewaren (compact, in de cache)

    static JSONObject json(Lijst l) throws Exception {
        JSONObject bron = new JSONObject();
        Map<String, Integer> nr = new HashMap<>();
        JSONArray namen = new JSONArray();
        for (String b : l.bronnen) { nr.put(b, namen.length()); namen.put(b); }
        JSONObject d = new JSONObject(), p = new JSONObject();
        for (Map.Entry<String, String> e : l.domeinen.entrySet()) d.put(e.getKey(), nummer(nr, namen, e.getValue()));
        for (Map.Entry<String, String> e : l.pakketten.entrySet()) p.put(e.getKey(), nummer(nr, namen, e.getValue()));
        return bron.put("v", 1).put("t", l.opgehaald).put("bronnen", namen).put("d", d).put("p", p);
    }

    private static int nummer(Map<String, Integer> nr, JSONArray namen, String b) {
        Integer n = nr.get(b);
        if (n == null) { n = namen.length(); nr.put(b, n); namen.put(b); }
        return n;
    }

    static Lijst uit(JSONObject o) {
        Lijst l = new Lijst();
        if (o == null || o.optInt("v") != 1) return l;
        l.opgehaald = o.optLong("t");
        JSONArray namen = o.optJSONArray("bronnen");
        for (int i = 0; namen != null && i < namen.length(); i++) l.bronnen.add(namen.optString(i));
        JSONObject d = o.optJSONObject("d"), p = o.optJSONObject("p");
        if (d != null) for (java.util.Iterator<String> k = d.keys(); k.hasNext(); ) {
            String x = k.next(), dd = domein(x);
            int n = d.optInt(x, -1);
            if (dd != null && n >= 0 && n < l.bronnen.size()) l.domeinen.put(dd, l.bronnen.get(n));
        }
        if (p != null) for (java.util.Iterator<String> k = p.keys(); k.hasNext(); ) {
            String x = k.next();
            int n = p.optInt(x, -1);
            if (pakketnaam(x) && n >= 0 && n < l.bronnen.size()) l.pakketten.put(x, l.bronnen.get(n));
        }
        return l;
    }
}
