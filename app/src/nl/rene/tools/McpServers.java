package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * MCP-koppelingen: welke servers er zijn (een vaste lijst, eerst AI Report, en wat Rene zelf toevoegt), welke tools aan
 * staan en waarmee gezocht wordt. Daarnaast het zuivere deel: kiezen welke tool kan zoeken, of een tool alleen leest, en
 * wat een server terugstuurt omzetten naar titels, links en tekst (getest in McpTest).
 * Opslag: mcp/servers.json (gaat mee in Alle appgegevens; geen geheimen, die staan in McpAuth). Wat een server over
 * zichzelf vertelt (zijn tools) staat in de cache (cache/mcp/), want dat is opnieuw op te vragen.
 * Nieuwe vaste server = een regel in STANDAARD (https, met de uitleg in Taal.T en in en.json) en in de testbrug.
 */
final class McpServers {
    private McpServers() { }

    static final String DIR = "mcp";
    static final int VERSIE = 1, MAX_EIGEN = 20, MAX_ITEMS = 20, MAX_TEKST = 20_000, MAX_VELDEN = 30;
    static final long TOOLS_GELDIG_MS = 24 * 3600_000L;

    /** Een vaste server: id, naam, adres, de site (voor de uitleg), de bron in Nieuws met hetzelfde archief, uitleg.
     * vrij = zoeken op internet, zonder account: de interface vraagt Rene één keer om toestemming (internet). */
    static final class Vast {
        final String id, naam, url, site, nieuws, uitleg;
        boolean vrij;
        Vast(String id, String naam, String url, String site, String nieuws, String uitleg) {
            this.id = id; this.naam = naam; this.url = url; this.site = site; this.nieuws = nieuws; this.uitleg = uitleg;
        }
        Vast vrij() { vrij = true; return this; }
    }

    static final Vast[] STANDAARD = {
        new Vast("aireport", "AI Report", "https://mcp.aireport.nl/mcp", "aireport.nl", "aireport",
                Taal.T("Zoeken in de artikelen, podcasts, nieuwsbrieven en masterclasses van AI Report. Inloggen met je Premium-account van AI Report.")),
        new Vast("internet", "Internet", "https://mcp.exa.ai/mcp", "exa.ai", "",
                Taal.T("Zoeken op internet via Exa, een zoekdienst in Amerika. Werkt zonder account, met een limiet op het gratis gebruik.")).vrij(),
    };

    // ---------- opslag ----------

    static File bestand(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.isDirectory()) d.mkdirs();
        return new File(d, "servers.json");
    }

    /** Alles lezen; null = het bestand is er wel maar niet te lezen (dan schrijft Tools er ook niet overheen). */
    static synchronized JSONObject lees(Context c) {
        File f = bestand(c);
        try {
            if (!f.exists()) return normaal(new JSONObject());
            return normaal(new JSONObject(new String(PdfTools.readAll(f, 2_000_000L), StandardCharsets.UTF_8)));
        } catch (Throwable e) { return null; }
    }

    static synchronized void bewaar(Context c, JSONObject d) throws Exception {
        TekstBestand.schrijf(bestand(c), normaal(d).toString(), false);
    }

    /** Alleen bekende velden, met grenzen: {versie, eigen:[{id,naam,url}], uit:{server:[tool]}, zoek:{server:tool}}. */
    static JSONObject normaal(JSONObject in) throws Exception {
        JSONObject o = new JSONObject().put("versie", VERSIE);
        JSONArray eigen = new JSONArray(), ie = in.optJSONArray("eigen");
        Set<String> ids = new HashSet<>();
        for (Vast v : STANDAARD) ids.add(v.id);
        if (ie != null) for (int i = 0; i < ie.length() && eigen.length() < MAX_EIGEN; i++) {
            JSONObject x = ie.optJSONObject(i);
            if (x == null) continue;
            String id = x.optString("id"), url = Mcp.schoonAdres(x.optString("url")), naam = naamNetjes(x.optString("naam"));
            if (!id.matches("e[0-9a-f]{6,12}") || url == null || !ids.add(id)) continue;
            eigen.put(new JSONObject().put("id", id).put("naam", naam.isEmpty() ? Mcp.host(url) : naam).put("url", url));
        }
        o.put("eigen", eigen);
        JSONObject uit = new JSONObject(), iu = in.optJSONObject("uit");
        if (iu != null) for (java.util.Iterator<String> k = iu.keys(); k.hasNext(); ) {
            String s = k.next();
            JSONArray a = iu.optJSONArray(s), b = new JSONArray();
            if (!ids.contains(s) || a == null) continue;
            for (int i = 0; i < a.length() && b.length() < Mcp.MAX_TOOLS; i++) if (toolNaam(a.optString(i))) b.put(a.optString(i));
            if (b.length() > 0) uit.put(s, b);
        }
        o.put("uit", uit);
        JSONObject zoek = new JSONObject(), iz = in.optJSONObject("zoek");
        if (iz != null) for (java.util.Iterator<String> k = iz.keys(); k.hasNext(); ) {
            String s = k.next();
            if (ids.contains(s) && toolNaam(iz.optString(s))) zoek.put(s, iz.optString(s));
        }
        o.put("zoek", zoek);
        return o;
    }

    static boolean toolNaam(String s) { return s != null && s.matches("[A-Za-z0-9_.\\-/]{1,128}"); }

    static String naamNetjes(String s) {
        s = Mcp.kort(s == null ? "" : s.replaceAll("[<>\"]", ""), 40);
        return s.endsWith("…") ? s.substring(0, s.length() - 1).trim() : s;
    }

    /** De server met dit id (vast of eigen): {id, naam, url, eigen, site, nieuws, uitleg}; null = bestaat niet. */
    static JSONObject server(JSONObject d, String id) throws Exception {
        for (Vast v : STANDAARD) if (v.id.equals(id))
            return new JSONObject().put("id", v.id).put("naam", v.naam).put("url", v.url).put("eigen", false).put("site", v.site).put("nieuws", v.nieuws).put("uitleg", v.uitleg).put("vrij", v.vrij);
        JSONArray e = d.optJSONArray("eigen");
        if (e != null) for (int i = 0; i < e.length(); i++) {
            JSONObject x = e.optJSONObject(i);
            if (x != null && id.equals(x.optString("id")))
                return new JSONObject().put("id", id).put("naam", x.optString("naam")).put("url", x.optString("url")).put("eigen", true)
                        .put("site", Mcp.host(x.optString("url"))).put("nieuws", "").put("uitleg", "");
        }
        return null;
    }

    static JSONArray alle(JSONObject d) throws Exception {
        JSONArray a = new JSONArray();
        for (Vast v : STANDAARD) a.put(server(d, v.id));
        JSONArray e = d.optJSONArray("eigen");
        if (e != null) for (int i = 0; i < e.length(); i++) { JSONObject s = server(d, e.optJSONObject(i).optString("id")); if (s != null) a.put(s); }
        return a;
    }

    /** Een eigen server toevoegen (zuiver: verandert d); geeft het nieuwe id. */
    static String toevoegen(JSONObject d, String url, String naam, String id) throws Exception {
        String u = Mcp.schoonAdres(url);
        if (u == null) throw new Mcp.Fout(Taal.T("Vul een https-adres in, zoals https://voorbeeld.nl/mcp"));
        JSONArray a = alle(d);
        for (int i = 0; i < a.length(); i++) if (McpAuth.zelfde(a.getJSONObject(i).optString("url"), u)) throw new Mcp.Fout(Taal.T("Deze koppeling staat er al"));
        JSONArray e = d.optJSONArray("eigen");
        if (e == null) d.put("eigen", e = new JSONArray());
        if (e.length() >= MAX_EIGEN) throw new Mcp.Fout(Taal.T("Er kunnen niet meer koppelingen bij"));
        String n = naamNetjes(naam);
        e.put(new JSONObject().put("id", id).put("naam", n.isEmpty() ? Mcp.host(u) : n).put("url", u));
        return id;
    }

    /** Een eigen server weghalen (zuiver); een vaste kan niet weg. */
    static boolean weg(JSONObject d, String id) throws Exception {
        JSONArray e = d.optJSONArray("eigen"), b = new JSONArray();
        boolean weg = false;
        if (e != null) for (int i = 0; i < e.length(); i++) { JSONObject x = e.optJSONObject(i); if (x != null && id.equals(x.optString("id"))) weg = true; else b.put(x); }
        d.put("eigen", b);
        if (weg) { d.optJSONObject("uit").remove(id); d.optJSONObject("zoek").remove(id); }
        return weg;
    }

    static Set<String> uit(JSONObject d, String id) {
        Set<String> s = new HashSet<>();
        JSONArray a = d.optJSONObject("uit") == null ? null : d.optJSONObject("uit").optJSONArray(id);
        if (a != null) for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        return s;
    }

    static void zetAan(JSONObject d, String id, String tool, boolean aan) throws Exception {
        Set<String> s = uit(d, id);
        if (aan) s.remove(tool); else s.add(tool);
        JSONArray a = new JSONArray();
        for (String t : s) a.put(t);
        if (a.length() == 0) d.optJSONObject("uit").remove(id); else d.optJSONObject("uit").put(id, a);
    }

    // ---------- wat de server over zichzelf vertelde (cache) ----------

    static File cacheBestand(Context c, String id) {
        File d = new File(c.getCacheDir(), DIR);
        if (!d.isDirectory()) d.mkdirs();
        return new File(d, id.replaceAll("[^a-z0-9]", "") + ".json");
    }

    /** {t, server:{name,version,title}, uitleg, tools:[…], fout, ft}; leeg als er nog niets is. */
    static synchronized JSONObject cache(Context c, String id) {
        try { File f = cacheBestand(c, id); if (f.exists()) return new JSONObject(TekstBestand.lees(f, false)); } catch (Throwable ignored) { }
        return new JSONObject();
    }

    static synchronized void zetCache(Context c, String id, JSONObject o) {
        try { TekstBestand.schrijf(cacheBestand(c, id), o.toString(), false); } catch (Throwable ignored) { }
    }

    static synchronized void wisCache(Context c, String id) { cacheBestand(c, id).delete(); }

    // ---------- tools (zuiver) ----------

    private static final Set<String> LEESWOORD = new HashSet<>(java.util.Arrays.asList(
            "search", "searches", "zoek", "zoeken", "find", "get", "list", "lists", "read", "fetch", "lookup", "query", "show", "describe", "retrieve"));
    /** Woorden in een naam die op veranderen wijzen: zo'n tool leest niet alleen, ook als hij begint met get_ of search_. */
    private static final Set<String> VERANDERWOORD = new HashSet<>(java.util.Arrays.asList(
            "add", "apply", "approve", "archive", "assign", "buy", "cancel", "change", "clear", "close", "command", "commit",
            "create", "del", "delete", "disable", "drop", "edit", "enable", "eval", "exec", "execute", "forward", "grant",
            "import", "insert", "invite", "mark", "merge", "modify", "move", "patch", "pay", "publish", "purge", "push", "put",
            "remove", "rename", "reply", "reset", "restore", "revoke", "rm", "run", "save", "script", "send", "set", "shell",
            "sql", "submit", "subscribe", "sync", "toggle", "transfer", "trigger", "unsubscribe", "update", "upload", "upsert",
            "write", "maak", "verwijder", "wis", "stuur", "verstuur", "zet", "wijzig", "bewaar", "plaats", "betaal"));

    /** De woorden van een naam: search_and_delete, getAndDelete en fetch-send worden [search, and, delete] enz. */
    static List<String> woorden(String naam) {
        List<String> uit = new ArrayList<>();
        for (String w : naam.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (!w.isEmpty()) uit.add(w);
        return uit;
    }

    /**
     * Leest deze tool alleen? Zegt de server van niet (readOnlyHint onwaar, destructiveHint), dan niet. Verder mag er niets
     * in de naam of de velden staan wat op veranderen wijst (zoals delete, sql of command), ook niet als de server zegt dat
     * hij alleen leest: liever een keer te veel bevestigen. Zegt de server niets, dan moet de naam ook beginnen met zoeken,
     * ophalen of tonen.
     */
    static boolean lezen(JSONObject tool) {
        JSONObject an = tool.optJSONObject("annotations");
        if (an != null && an.has("readOnlyHint") && !an.optBoolean("readOnlyHint")) return false;
        if (an != null && an.optBoolean("destructiveHint", false)) return false;
        boolean server = an != null && an.optBoolean("readOnlyHint", false);
        List<String> w = woorden(tool.optString("name"));
        if (w.isEmpty() || !server && !LEESWOORD.contains(w.get(0))) return false;
        for (String x : w) if (VERANDERWOORD.contains(x)) return false;
        JSONObject schema = tool.optJSONObject("inputSchema"), props = schema == null ? null : schema.optJSONObject("properties");
        if (props != null) for (java.util.Iterator<String> k = props.keys(); k.hasNext(); ) for (String x : woorden(k.next())) if (VERANDERWOORD.contains(x)) return false;
        return true;
    }

    private static final String[] ZOEKWOORDEN = {"query", "q", "zoekterm", "zoekopdracht", "search", "search_query", "searchquery", "term", "keywords", "keyword", "text", "vraag", "question", "prompt"};
    private static final String[] AANTAL = {"limit", "max_results", "maxresults", "aantal", "count", "top_k", "topk", "num_results", "numResults", "per_page", "size", "k"};

    /** Het veld waarin de zoekvraag kan: een tekstveld, en verder niets verplicht; null = deze tool kan niet zoeken. */
    static String vraagVeld(JSONObject tool) {
        JSONObject schema = tool.optJSONObject("inputSchema"), props = schema == null ? null : schema.optJSONObject("properties");
        if (props == null) return null;
        Set<String> verplicht = new HashSet<>();
        JSONArray req = schema.optJSONArray("required");
        if (req != null) for (int i = 0; i < req.length(); i++) verplicht.add(req.optString(i));
        String gevonden = null;
        int tekst = 0;
        for (java.util.Iterator<String> k = props.keys(); k.hasNext(); ) {
            String n = k.next();
            JSONObject p = props.optJSONObject(n);
            if (p != null && "string".equals(p.optString("type")) && p.optJSONArray("enum") == null) { tekst++; if (gevonden == null) gevonden = n; }
        }
        String beste = null;
        for (String w : ZOEKWOORDEN) for (java.util.Iterator<String> k = props.keys(); k.hasNext() && beste == null; ) {
            String n = k.next();
            JSONObject p = props.optJSONObject(n);
            if (n.equalsIgnoreCase(w) && p != null && "string".equals(p.optString("type"))) beste = n;
        }
        if (beste == null && tekst == 1) beste = gevonden;
        if (beste == null) return null;
        for (String v : verplicht) if (!v.equals(beste)) return null;
        return beste;
    }

    /** Welke tool zoekt: alleen een tool die alleen leest en een zoekveld heeft (de keuze van Rene gaat voor); null = geen.
     * Zoeken gaat zonder vraag (ook vanuit de assistent), dus nooit met een tool die iets kan veranderen. */
    static JSONObject zoekTool(JSONArray tools, String voorkeur, Set<String> uit) throws Exception {
        JSONObject beste = null;
        int top = 0; // zonder zoekachtige naam, veld of uitleg niet vanzelf (een tool die één ding ophaalt is geen zoektool)
        for (int i = 0; tools != null && i < tools.length(); i++) {
            JSONObject t = tools.optJSONObject(i);
            if (t == null) continue;
            String naam = t.optString("name"), low = naam.toLowerCase(Locale.ROOT);
            if (uit != null && uit.contains(naam)) continue;
            String veld = vraagVeld(t);
            if (veld == null) continue;
            if (!lezen(t)) continue;
            boolean gekozen = naam.equals(voorkeur);
            int s = gekozen ? 1000 : 0;
            if (low.contains("search") || low.contains("zoek")) s += 8;
            else if (low.contains("find") || low.contains("query") || low.contains("lookup")) s += 4;
            for (String w : ZOEKWOORDEN) if (veld.equalsIgnoreCase(w)) { s += 2; break; }
            String uitleg = t.optString("description").toLowerCase(Locale.ROOT);
            if (uitleg.contains("search") || uitleg.contains("zoek")) s += 1;
            if (s > top) {
                top = s;
                JSONObject extra = new JSONObject();
                JSONObject props = t.optJSONObject("inputSchema").optJSONObject("properties");
                for (String w : AANTAL) {
                    JSONObject p = props.optJSONObject(w);
                    if (p != null && ("integer".equals(p.optString("type")) || "number".equals(p.optString("type")))) {
                        int n = 8;
                        if (p.has("maximum")) n = Math.min(n, p.optInt("maximum", 8));
                        if (p.has("minimum")) n = Math.max(n, p.optInt("minimum", 1));
                        extra.put(w, n);
                        break;
                    }
                }
                beste = new JSONObject().put("naam", naam).put("veld", veld).put("extra", extra);
            }
        }
        return beste;
    }

    /** Een tool voor het scherm: naam, titel, uitleg, alleen lezen, aan, en de velden om in te vullen. */
    static JSONObject toolKort(JSONObject t, boolean aan) throws Exception {
        JSONObject o = new JSONObject().put("naam", t.optString("name")).put("lezen", lezen(t)).put("aan", aan);
        JSONObject an = t.optJSONObject("annotations");
        String titel = t.optString("title", an == null ? "" : an.optString("title"));
        o.put("titel", Mcp.kort(titel, 80)).put("uitleg", Mcp.kort(t.optString("description"), 600));
        JSONArray velden = new JSONArray();
        JSONObject schema = t.optJSONObject("inputSchema"), props = schema == null ? null : schema.optJSONObject("properties");
        Set<String> verplicht = new HashSet<>();
        JSONArray req = schema == null ? null : schema.optJSONArray("required");
        if (req != null) for (int i = 0; i < req.length(); i++) verplicht.add(req.optString(i));
        if (props != null) for (java.util.Iterator<String> k = props.keys(); k.hasNext() && velden.length() < MAX_VELDEN; ) {
            String n = k.next();
            JSONObject p = props.optJSONObject(n);
            if (p == null) continue;
            String soort = p.optString("type");
            if (!soort.matches("string|integer|number|boolean|array|object")) soort = "string";
            JSONObject v = new JSONObject().put("naam", n).put("soort", soort).put("verplicht", verplicht.contains(n))
                    .put("titel", Mcp.kort(p.optString("title"), 80)).put("uitleg", Mcp.kort(p.optString("description"), 300));
            JSONArray en = p.optJSONArray("enum");
            if (en != null) { JSONArray k2 = new JSONArray(); for (int i = 0; i < en.length() && i < 50; i++) k2.put(Mcp.kort(String.valueOf(en.opt(i)), 80)); v.put("keuzes", k2); }
            if (p.has("default") && !(p.opt("default") instanceof JSONObject) && !(p.opt("default") instanceof JSONArray)) v.put("standaard", Mcp.kort(String.valueOf(p.opt("default")), 200));
            velden.put(v);
        }
        return o.put("velden", velden);
    }

    // ---------- antwoord van een tool (zuiver) ----------

    private static final String[] LIJSTEN = {"results", "items", "articles", "data", "hits", "documents", "entries", "posts", "matches", "resultaten", "artikelen", "records", "nodes"};
    private static final String[] TITEL = {"title", "titel", "name", "naam", "headline", "kop", "subject"};
    private static final String[] LINK = {"url", "link", "href", "permalink", "web_url", "webUrl", "uri", "canonical_url"};
    private static final String[] TEKST = {"snippet", "excerpt", "summary", "samenvatting", "description", "beschrijving", "subtitle", "preview", "text", "content", "body", "tekst"};
    private static final String[] DATUM = {"published_at", "publishedAt", "published", "publish_date", "date", "datum", "created_at", "createdAt", "updated_at", "pubDate"};
    private static final String[] SOORT = {"type", "kind", "soort", "category", "content_type", "contentType", "format"};

    /** Wat een tool terugstuurt als {fout, items:[{titel,url,tekst,datum,soort}], tekst}: links alleen https, tekst zonder opmaak. */
    static JSONObject uitkomst(JSONObject r) throws Exception { return uitkomst(r, false); }

    /** net = een antwoord van zoeken op internet: tekst met blokken (blokken) wordt een lijst resultaten. */
    static JSONObject uitkomst(JSONObject r, boolean net) throws Exception {
        JSONArray items = new JSONArray();
        StringBuilder tekst = new StringBuilder();
        Set<String> gezien = new HashSet<>();
        Object sc = r.opt("structuredContent");
        if (sc instanceof JSONObject || sc instanceof JSONArray) verzamel(sc, items, gezien, 0);
        boolean uitStructuur = items.length() > 0;
        JSONArray content = r.optJSONArray("content");
        for (int i = 0; content != null && i < content.length(); i++) {
            JSONObject c = content.optJSONObject(i);
            if (c == null) continue;
            String type = c.optString("type");
            if ("text".equals(type)) {
                String t = c.optString("text"), s = t.trim();
                if (s.startsWith("{") || s.startsWith("[")) {
                    Object j = null;
                    try { j = s.startsWith("{") ? new JSONObject(s) : new JSONArray(s); } catch (Exception ignored) { }
                    if (j != null) {
                        if (uitStructuur) continue;
                        int voor = items.length();
                        verzamel(j, items, gezien, 0);
                        if (items.length() > voor) continue;
                    }
                }
                if (uitStructuur || !net || !blokken(t, items, gezien)) plak(tekst, platteTekst(t, MAX_TEKST));
            } else if ("resource_link".equals(type)) {
                voegToe(items, gezien, c.optString("title", c.optString("name")), c.optString("uri"), c.optString("description"), "", "");
            } else if ("resource".equals(type)) {
                JSONObject res = c.optJSONObject("resource");
                if (res == null) continue;
                String t = res.optString("text");
                if (Mcp.httpsAdres(res.optString("uri"))) voegToe(items, gezien, res.optString("title", res.optString("name")), res.optString("uri"), t, "", "");
                else plak(tekst, platteTekst(t, MAX_TEKST));
            }
        }
        String t = tekst.length() > MAX_TEKST ? tekst.substring(0, MAX_TEKST) + "…" : tekst.toString();
        return new JSONObject().put("fout", r.optBoolean("isError")).put("items", items).put("tekst", t);
    }

    /**
     * Zoekresultaten als tekst (Exa): blokken met "Title: …" en meteen daarna "URL: …", met eventueel "Published: …" en
     * "Author: …" en dan de gevonden tekst. Een nieuw blok begint alleen na een regel "---": tekst van een pagina die op een
     * blok lijkt, wordt zo meestal geen eigen resultaat (een pagina met zelf een streep ervoor nog wel: het blijft tekst en een link). Waar = er stond minstens één blok in.
     */
    static boolean blokken(String t, JSONArray items, Set<String> gezien) {
        String[] r = t.split("\\r?\\n", -1);
        boolean raak = false;
        for (int i = 0; i + 1 < r.length; i++) {
            if (raak ? !naStreep(r, i) : !blok(r, i)) continue;
            raak = true;
            String titel = r[i].substring(7).trim(), url = r[i + 1].substring(5).trim(), datum = "";
            StringBuilder b = new StringBuilder();
            int k = i + 2;
            for (; k < r.length && !naStreep(r, k); k++) {
                String x = r[k];
                if (b.length() == 0) {
                    if (x.startsWith("Published: ")) { datum = x.substring(11).trim(); continue; }
                    if (x.startsWith("Author: ") || x.startsWith("Score: ")) continue;
                    x = x.replaceFirst("^(?:Highlights|Text|Content): ?", "");
                }
                if (x.trim().equals("---") || x.trim().isEmpty()) continue;
                if (b.length() < 4000) b.append(x).append('\n');
            }
            voegToe(items, gezien, leeg(titel), url, b.toString(), leeg(datum), "");
            i = k - 1;
        }
        return raak;
    }

    private static boolean blok(String[] r, int i) { return i + 1 < r.length && r[i].startsWith("Title: ") && r[i + 1].startsWith("URL: "); }
    private static boolean naStreep(String[] r, int i) {
        if (!blok(r, i)) return false;
        int k = i - 1;
        while (k >= 0 && r[k].trim().isEmpty()) k--;
        return k < 0 || r[k].trim().equals("---");
    }
    private static String leeg(String s) { return "N/A".equals(s) ? "" : s; }

    /** Zegt de dienst dat het gratis gebruik op is (Exa zonder account)? */
    static boolean limiet(JSONObject r) {
        if (!r.optBoolean("isError")) return false;
        JSONObject m = r.optJSONObject("_meta");
        if (m != null && m.optBoolean("ai.exa/rateLimited")) return true;
        JSONArray c = r.optJSONArray("content");
        for (int i = 0; c != null && i < c.length(); i++) {
            JSONObject x = c.optJSONObject(i);
            if (x != null && x.optString("text").toLowerCase(Locale.ROOT).contains("rate limit")) return true;
        }
        return false;
    }

    private static void plak(StringBuilder b, String t) {
        if (t.isEmpty() || b.length() > MAX_TEKST) return;
        if (b.length() > 0) b.append("\n\n");
        b.append(t);
    }

    private static void verzamel(Object o, JSONArray items, Set<String> gezien, int diepte) {
        if (diepte > 3 || items.length() >= MAX_ITEMS) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length() && items.length() < MAX_ITEMS; i++) {
                Object x = a.opt(i);
                if (x instanceof JSONObject) { if (!item((JSONObject) x, items, gezien)) verzamel(x, items, gezien, diepte + 1); }
            }
            return;
        }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        for (String k : LIJSTEN) {
            Object v = j.opt(k);
            if (v instanceof JSONArray) { verzamel(v, items, gezien, diepte + 1); return; }
            if (v instanceof JSONObject) { verzamel(v, items, gezien, diepte + 1); if (items.length() > 0) return; }
        }
        item(j, items, gezien);
    }

    private static String eerste(JSONObject j, String[] namen) {
        for (String n : namen) { Object v = j.opt(n); if (v instanceof String && !((String) v).trim().isEmpty()) return (String) v; }
        return "";
    }

    private static boolean item(JSONObject j, JSONArray items, Set<String> gezien) {
        String titel = eerste(j, TITEL), url = eerste(j, LINK), tekst = eerste(j, TEKST);
        if (titel.isEmpty() && url.isEmpty()) return false;
        return voegToe(items, gezien, titel, url, tekst, eerste(j, DATUM), eerste(j, SOORT));
    }

    private static boolean voegToe(JSONArray items, Set<String> gezien, String titel, String url, String tekst, String datum, String soort) {
        if (items.length() >= MAX_ITEMS) return false;
        String u = Mcp.httpsAdres(url == null ? "" : url.trim()) ? url.trim() : "";
        String ti = platteTekst(titel, 200), te = platteTekst(tekst, 700);
        if (ti.isEmpty() && u.isEmpty() && te.isEmpty()) return false;
        String sleutel = u.isEmpty() ? ti + "|" + te : u;
        if (!gezien.add(sleutel)) return true;
        try {
            items.put(new JSONObject().put("titel", ti).put("url", u).put("tekst", te)
                    .put("datum", Mcp.kort(datum, 40)).put("soort", Mcp.kort(platteTekst(soort, 40), 40)));
        } catch (Exception ignored) { }
        return true;
    }

    /** Tekst zonder HTML-opmaak, met de gewone entiteiten terug, zonder dubbele witruimte; hooguit n tekens. */
    static String platteTekst(String s, int n) {
        if (s == null || s.isEmpty()) return "";
        if (s.length() > n * 4L + 1000) s = s.substring(0, n * 4 + 1000);
        String t = s.replaceAll("<[^<>]{0,400}>", " ").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        t = t.replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f]", "").replaceAll("[ \\t]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        return t.length() > n ? t.substring(0, n).trim() + "…" : t;
    }
}
