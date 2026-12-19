package nl.rene.tools;

import nl.rene.kern.Taal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Model Context Protocol (MCP): een algemene client voor MCP-servers via "Streamable HTTP" (JSON-RPC 2.0 met POST; het
 * antwoord komt als JSON of als SSE-stroom). Tools vraagt alleen wat een server kan (tools/list) en roept een tool aan
 * (tools/call); de server mag Tools niets terugvragen (geen sampling, roots of elicitation).
 * Alleen https, geen doorverwijzingen (de sleutel gaat nooit naar een ander adres), begrensd in tijd en grootte.
 * Het zuivere deel (berichten maken en lezen, adressen) is getest in McpTest; inloggen staat in McpAuth.
 */
final class Mcp {
    private Mcp() { }

    static final String PROTOCOL = "2025-06-18";
    static final String UA = "Tools/1.0 (Android; MCP)";
    static final int MAX_ANTWOORD = 4_000_000, MAX_TOOLS = 200, MAX_PAGINAS = 10;
    static final int VERBIND_MS = 15_000, LEES_MS = 45_000;
    static final long MAX_DUUR_MS = 90_000;

    /** Een fout met een zin voor Rene (Nederlands; de brug vertaalt hem met Taal.tx). */
    static class Fout extends Exception {
        final int code;
        Fout(String m) { this(m, 0); }
        Fout(String m, int code) { super(m); this.code = code; }
    }

    /** De server vraagt om inloggen (401); wwwAuth = de kop WWW-Authenticate (voor McpAuth). */
    static final class Inloggen extends Fout {
        final String wwwAuth;
        Inloggen(String wwwAuth) { super(Taal.T("Inloggen nodig"), 401); this.wwwAuth = wwwAuth; }
    }

    /** De server kent de sessie niet (meer) (404 of 400 met een sessie): opnieuw beginnen; de vraag kwam niet aan. */
    static final class Verlopen extends Fout {
        Verlopen(String m, int code) { super(m, code); }
    }

    /** Een verbinding met één server: adres, sleutel, sessie en wat de server bij het begin vertelde. */
    static final class Sessie {
        final String url;
        String token, sessie, versie;
        JSONObject server = new JSONObject(), kan = new JSONObject();
        String uitleg = "";
        final java.util.concurrent.atomic.AtomicInteger volgend = new java.util.concurrent.atomic.AtomicInteger(1);
        long gebruikt = System.currentTimeMillis();
        Sessie(String url, String token) { this.url = url; this.token = token; }
    }

    // ---------- zuiver ----------

    /** Een https-adres met een naam (geen gebruiker in het adres, geen #); anders null. */
    static String schoonAdres(String s) {
        if (s == null) return null;
        s = s.trim();
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        if (s.length() > 500 || s.isEmpty()) return null;
        try {
            URI u = new URI(s);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getHost().isEmpty() || u.getRawUserInfo() != null) return null;
            if (!u.getHost().matches("[A-Za-z0-9.-]+") || u.getHost().startsWith(".") || u.getHost().endsWith(".")) return null;
            return s;
        } catch (Exception e) { return null; }
    }

    static boolean httpsAdres(String s) { return s != null && s.equals(schoonAdres(s)); }

    /** De naam van de server uit een adres (kleine letters), of "". */
    static String host(String s) {
        try { String h = new URI(s).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; }
    }

    /** Hetzelfde schema, dezelfde naam en dezelfde poort. */
    static boolean zelfdeHerkomst(String a, String b) {
        try {
            URI x = new URI(a), y = new URI(b);
            return x.getScheme() != null && x.getScheme().equalsIgnoreCase(y.getScheme()) && x.getHost() != null
                    && x.getHost().equalsIgnoreCase(y.getHost()) && poort(x) == poort(y);
        } catch (Exception e) { return false; }
    }

    private static int poort(URI u) { return u.getPort() > 0 ? u.getPort() : "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80; }

    static JSONObject verzoek(int id, String methode, JSONObject params) throws Exception {
        JSONObject o = new JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", methode);
        if (params != null) o.put("params", params);
        return o;
    }

    static JSONObject melding(String methode) throws Exception { return new JSONObject().put("jsonrpc", "2.0").put("method", methode); }

    static JSONObject beginParams() throws Exception {
        return new JSONObject().put("protocolVersion", PROTOCOL).put("capabilities", new JSONObject())
                .put("clientInfo", new JSONObject().put("name", "renes-tools").put("title", "Tools").put("version", "1"));
    }

    /** De berichten (data) uit een SSE-stroom, in volgorde; regels die met ":" beginnen zijn commentaar. */
    static List<String> sseBerichten(String stroom) {
        List<String> uit = new ArrayList<>();
        StringBuilder data = new StringBuilder();
        boolean heeft = false;
        for (String r : stroom.split("\n", -1)) {
            if (r.endsWith("\r")) r = r.substring(0, r.length() - 1);
            if (r.isEmpty()) { if (heeft) uit.add(data.toString()); data.setLength(0); heeft = false; continue; }
            if (r.startsWith(":")) continue;
            if (r.startsWith("data:")) {
                String v = r.substring(5);
                if (v.startsWith(" ")) v = v.substring(1);
                if (heeft) data.append('\n');
                data.append(v); heeft = true;
            }
        }
        if (heeft) uit.add(data.toString());
        return uit;
    }

    /** Het antwoord met dit id uit één JSON-bericht (of een rij berichten); null = er zit geen antwoord op dit id in. */
    static JSONObject antwoordIn(String json, int id) {
        if (json == null) return null;
        String s = json.trim();
        try {
            if (s.startsWith("[")) {
                JSONArray a = new JSONArray(s);
                for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (isAntwoord(o, id)) return o; }
                return null;
            }
            if (s.startsWith("{")) { JSONObject o = new JSONObject(s); return isAntwoord(o, id) ? o : null; }
        } catch (Exception ignored) { }
        return null;
    }

    private static boolean isAntwoord(JSONObject o, int id) {
        if (o == null || !o.has("id") || !(o.has("result") || o.has("error"))) return false;
        Object v = o.opt("id");
        return v instanceof Number ? ((Number) v).doubleValue() == id : String.valueOf(id).equals(String.valueOf(v));
    }

    /** Het resultaat van een antwoord; een fout van de server wordt een Fout met zijn eigen woorden (ingekort). */
    static JSONObject resultaat(JSONObject antwoord) throws Fout {
        if (antwoord == null) throw new Fout(Taal.T("Geen antwoord van de server"));
        JSONObject e = antwoord.optJSONObject("error");
        if (e != null) {
            String m = kort(e.optString("message"), 200);
            throw new Fout(m.isEmpty() ? Taal.T("De server meldt een fout") : Taal.fill(Taal.T("De server meldt: {fout}"), "fout", m), e.optInt("code"));
        }
        JSONObject r = antwoord.optJSONObject("result");
        return r == null ? new JSONObject() : r;
    }

    static String kort(String s, int n) {
        if (s == null) return "";
        s = s.replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f]", "").trim();
        return s.length() > n ? s.substring(0, n) + "…" : s;
    }

    /** Een zin voor een HTTP-fout van de server. */
    static String httpFout(int code) {
        if (code == 403) return Taal.T("De server weigert de toegang (403). Heb je met dit account toegang?");
        if (code == 404) return Taal.T("Op dit adres staat geen MCP-server (404)");
        if (code == 405 || code == 415) return Taal.T("Op dit adres staat geen MCP-server die Tools kan gebruiken");
        if (code == 429) return Taal.T("De server vraagt even te wachten (te veel verzoeken)");
        if (code >= 500) return Taal.fill(Taal.T("De server heeft een storing ({code})"), "code", code);
        if (code >= 300 && code < 400) return Taal.T("De server stuurt door naar een ander adres; vul het adres in waar hij naartoe stuurt");
        return Taal.fill(Taal.T("De server antwoordt met {code}"), "code", code);
    }

    // ---------- verbinding ----------

    /** Begint een sessie (initialize, daarna notifications/initialized). Inloggen = de server wil een (nieuwe) sleutel. */
    static Sessie verbind(String url, String token) throws Exception {
        if (!httpsAdres(url)) throw new Fout(Taal.T("Alleen https-adressen"));
        Sessie s = new Sessie(url, token);
        long tot = System.currentTimeMillis() + MAX_DUUR_MS;
        int id = s.volgend.getAndIncrement();
        Antwoord a = post(s, verzoek(id, "initialize", beginParams()), id, tot);
        JSONObject r = resultaat(a.bericht);
        if (a.sessie != null && a.sessie.matches("[\\x21-\\x7e]{1,200}")) s.sessie = a.sessie;
        String v = r.optString("protocolVersion");
        s.versie = v.matches("\\d{4}-\\d{2}-\\d{2}") ? v : PROTOCOL;
        JSONObject si = r.optJSONObject("serverInfo");
        if (si != null) s.server = si;
        JSONObject kan = r.optJSONObject("capabilities");
        if (kan != null) s.kan = kan;
        s.uitleg = kort(r.optString("instructions"), 2000);
        try { post(s, melding("notifications/initialized"), -1, tot); } catch (Fout ignored) { } // sommige servers antwoorden er niet netjes op
        return s;
    }

    /** Eén vraag aan de server; het resultaat (of een Fout / Inloggen). */
    static JSONObject vraag(Sessie s, String methode, JSONObject params) throws Exception {
        long tot = System.currentTimeMillis() + MAX_DUUR_MS;
        int id = s.volgend.getAndIncrement();
        s.gebruikt = System.currentTimeMillis();
        return resultaat(post(s, verzoek(id, methode, params), id, tot).bericht);
    }

    /** Alle tools van de server (tools/list, met de volgende pagina's), hooguit MAX_TOOLS. */
    static JSONArray tools(Sessie s) throws Exception {
        JSONArray uit = new JSONArray();
        String cursor = null;
        for (int p = 0; p < MAX_PAGINAS && uit.length() < MAX_TOOLS; p++) {
            JSONObject params = new JSONObject();
            if (cursor != null) params.put("cursor", cursor);
            JSONObject r = vraag(s, "tools/list", params);
            JSONArray t = r.optJSONArray("tools");
            if (t != null) for (int i = 0; i < t.length() && uit.length() < MAX_TOOLS; i++) { JSONObject o = t.optJSONObject(i); if (o != null && !o.optString("name").isEmpty()) uit.put(o); }
            cursor = r.optString("nextCursor", null);
            if (cursor == null || cursor.isEmpty()) break;
        }
        return uit;
    }

    static JSONObject roep(Sessie s, String tool, JSONObject args) throws Exception {
        return vraag(s, "tools/call", new JSONObject().put("name", tool).put("arguments", args == null ? new JSONObject() : args));
    }

    static final class Antwoord {
        int code;
        String soort = "", sessie;
        JSONObject bericht;
    }

    /** POST naar de server. id &lt; 0 = een melding (geen antwoord verwacht). */
    static Antwoord post(Sessie s, JSONObject body, int id, long tot) throws Exception {
        if (!httpsAdres(s.url)) throw new Fout(Taal.T("Alleen https-adressen"));
        HttpURLConnection h = (HttpURLConnection) new URL(s.url).openConnection();
        try {
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(VERBIND_MS);
            h.setReadTimeout(LEES_MS);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setUseCaches(false);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("Accept", "application/json, text/event-stream");
            h.setRequestProperty("User-Agent", UA);
            if (s.token != null && !s.token.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + s.token);
            if (s.sessie != null) h.setRequestProperty("Mcp-Session-Id", s.sessie);
            if (s.versie != null) h.setRequestProperty("MCP-Protocol-Version", s.versie);
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            Antwoord a = new Antwoord();
            a.code = h.getResponseCode();
            a.soort = String.valueOf(h.getContentType()).toLowerCase(Locale.ROOT);
            a.sessie = h.getHeaderField("Mcp-Session-Id");
            if (a.code == 401) throw new Inloggen(h.getHeaderField("WWW-Authenticate"));
            if ((a.code == 404 || a.code == 400) && s.sessie != null) throw new Verlopen(a.code == 404 ? Taal.T("De sessie bij de server is verlopen") : httpFout(a.code), a.code);
            if (a.code >= 300) throw new Fout(httpFout(a.code), a.code);
            if (id < 0) return a;
            InputStream in = h.getInputStream();
            if (in == null) throw new Fout(Taal.T("Geen antwoord van de server"));
            in = new PodcastFeed.Limited(in, MAX_ANTWOORD);
            if (a.soort.startsWith("text/event-stream")) a.bericht = leesStroom(in, id, tot);
            else a.bericht = antwoordIn(new String(SelfTest.readAll(in), StandardCharsets.UTF_8), id);
            if (a.bericht == null) throw new Fout(Taal.T("Geen antwoord van de server"));
            return a;
        } catch (java.net.SocketTimeoutException e) {
            throw new Fout(Taal.T("De server antwoordt niet op tijd"));
        } catch (java.net.UnknownHostException e) {
            throw new Fout(Taal.T("Geen verbinding met de server (geen internet of een onbekende naam)"));
        } catch (javax.net.ssl.SSLException e) {
            throw new Fout(Taal.T("Geen veilige verbinding met de server (certificaat)"));
        } catch (java.io.IOException e) {
            throw new Fout(Taal.T("De verbinding met de server ging mis"));
        } finally { h.disconnect(); }
    }

    /** Leest een SSE-stroom tot het antwoord op dit id er is (de server mag de stroom daarna openhouden). */
    static JSONObject leesStroom(InputStream in, int id, long tot) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder data = new StringBuilder();
        boolean heeft = false;
        String regel;
        while ((regel = r.readLine()) != null) {
            if (System.currentTimeMillis() > tot) throw new Fout(Taal.T("De server antwoordt niet op tijd"));
            if (regel.isEmpty()) {
                if (heeft) { JSONObject o = antwoordIn(data.toString(), id); if (o != null) return o; }
                data.setLength(0); heeft = false;
                continue;
            }
            if (regel.startsWith(":") || !regel.startsWith("data:")) continue;
            String v = regel.substring(5);
            if (v.startsWith(" ")) v = v.substring(1);
            if (heeft) data.append('\n');
            data.append(v); heeft = true;
        }
        return heeft ? antwoordIn(data.toString(), id) : null;
    }
}
