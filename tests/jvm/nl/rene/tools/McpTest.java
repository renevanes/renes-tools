package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** MCP-koppelingen: berichten maken en lezen, inloggen (adressen, kop, aanmelding), servers, zoektool en antwoorden. */
public class McpTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static JSONObject tool(String naam, String props, String req, String annotations) throws Exception {
        JSONObject t = new JSONObject().put("name", naam).put("description", "")
                .put("inputSchema", new JSONObject().put("type", "object").put("properties", new JSONObject(props)).put("required", new JSONArray(req)));
        if (annotations != null) t.put("annotations", new JSONObject(annotations));
        return t;
    }

    /** Geeft de bytes en daarna een fout: zo blijkt dat het lezen stopt zodra het antwoord er is. */
    static final class Daarna extends InputStream {
        final ByteArrayInputStream in;
        Daarna(String s) { in = new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }
        @Override public int read() throws IOException { int r = in.read(); if (r < 0) throw new IOException("stroom bleef open"); return r; }
        @Override public int read(byte[] b, int o, int n) throws IOException { int r = in.read(b, o, n); if (r < 0) throw new IOException("stroom bleef open"); return r; }
    }

    public static void main(String[] a) throws Exception {
        // ---------- adressen ----------
        check("https://mcp.aireport.nl/mcp".equals(Mcp.schoonAdres(" https://mcp.aireport.nl/mcp ")), "https-adres: spaties eraf");
        check("https://x.nl/mcp".equals(Mcp.schoonAdres("https://x.nl/mcp#deel")), "https-adres: zonder #");
        check(Mcp.schoonAdres("http://x.nl/mcp") == null, "http: geweigerd");
        check(Mcp.schoonAdres("https://user:pw@x.nl/mcp") == null, "gebruiker in het adres: geweigerd");
        check(Mcp.schoonAdres("javascript:alert(1)") == null && Mcp.schoonAdres("https:///pad") == null && Mcp.schoonAdres("") == null, "geen naam of een ander schema: geweigerd");
        check(Mcp.schoonAdres("https://x.nl./mcp") == null && Mcp.schoonAdres("https://x_y.nl/mcp") == null, "vreemde naam: geweigerd");
        check(Mcp.httpsAdres("https://a.nl/x") && !Mcp.httpsAdres("https://a.nl/x#y"), "httpsAdres: alleen een schoon adres");
        check(Mcp.zelfdeHerkomst("https://mcp.aireport.nl/mcp", "https://MCP.aireport.nl:443/andere") && !Mcp.zelfdeHerkomst("https://mcp.aireport.nl/mcp", "https://aireport.nl/mcp"), "zelfde herkomst: naam en poort");
        check("mcp.aireport.nl".equals(Mcp.host("https://MCP.aireport.nl/mcp")), "naam uit het adres");

        // ---------- berichten ----------
        JSONObject v = Mcp.verzoek(3, "tools/list", new JSONObject());
        check("2.0".equals(v.optString("jsonrpc")) && v.optInt("id") == 3 && "tools/list".equals(v.optString("method")), "verzoek: JSON-RPC 2.0 met id en methode");
        check(!Mcp.melding("notifications/initialized").has("id"), "melding: zonder id");
        JSONObject bp = Mcp.beginParams();
        check(Mcp.PROTOCOL.equals(bp.optString("protocolVersion")) && bp.optJSONObject("capabilities").length() == 0, "initialize: protocolversie, geen extra mogelijkheden (de server mag Tools niets vragen)");
        List<String> sse = Mcp.sseBerichten(": ping\nevent: message\ndata: {\"a\":1}\n\ndata: {\"b\":\ndata: 2}\r\n\r\n");
        check(sse.size() == 2 && "{\"a\":1}".equals(sse.get(0)) && "{\"b\":\n2}".equals(sse.get(1)), "SSE: berichten, commentaar en meerdere data-regels");
        check(Mcp.antwoordIn("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"x\":1}}", 1).optJSONObject("result").optInt("x") == 1, "antwoord op dit id");
        check(Mcp.antwoordIn("{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{}}", 1) == null, "antwoord op een ander id: niet");
        check(Mcp.antwoordIn("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\"}", 1) == null, "melding van de server: geen antwoord");
        check(Mcp.antwoordIn("[{\"id\":9,\"result\":{}},{\"id\":\"4\",\"result\":{\"ok\":true}}]", 4).optJSONObject("result").optBoolean("ok"), "rij berichten; id als tekst telt ook");
        check(Mcp.antwoordIn("geen json", 1) == null, "geen JSON: geen antwoord");
        check(Mcp.antwoordIn("{\"id\":3.0,\"result\":{\"ok\":true}}", 3) != null && Mcp.antwoordIn("{\"id\":3.5,\"result\":{}}", 3) == null, "id als getal met punt");
        boolean fout = false;
        try { Mcp.resultaat(new JSONObject("{\"id\":1,\"error\":{\"code\":-32602,\"message\":\"Unknown tool <x>\"}}")); }
        catch (Mcp.Fout e) { fout = e.getMessage().contains("Unknown tool") && e.code == -32602; }
        check(fout, "fout van de server: een Fout met zijn woorden en code");
        String lang = new String(new char[500]).replace('\0', 'x');
        try { Mcp.resultaat(new JSONObject().put("id", 1).put("error", new JSONObject().put("message", lang))); } catch (Mcp.Fout e) { check(e.getMessage().length() < 260, "foutmelding van de server ingekort"); }
        String stroom = ": ping\n\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/message\",\"params\":{}}\n\nid: 7\ndata: {\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"tools\":[]}}\n\n";
        JSONObject s = Mcp.leesStroom(new Daarna(stroom), 5, System.currentTimeMillis() + 10_000);
        check(s != null && s.optJSONObject("result").has("tools"), "SSE-stroom: stopt bij het antwoord, ook als de stroom openblijft");
        check(Mcp.httpFout(404).contains("404") && Mcp.httpFout(503).contains("503") && Mcp.httpFout(302).contains("door"), "HTTP-fouten als zin");

        // ---------- inloggen: adressen en kop ----------
        String kop = "Bearer error=\"invalid_token\", resource_metadata=\"https://mcp.aireport.nl/.well-known/oauth-protected-resource/mcp\", scope=\"articles:read\"";
        check("https://mcp.aireport.nl/.well-known/oauth-protected-resource/mcp".equals(McpAuth.kopWaarde(kop, "resource_metadata")), "WWW-Authenticate: resource_metadata");
        check("articles:read".equals(McpAuth.kopWaarde(kop, "scope")) && "invalid_token".equals(McpAuth.kopWaarde(kop, "error")), "WWW-Authenticate: scope en error");
        check(McpAuth.kopWaarde("Bearer realm=x, xscope=\"y\"", "scope") == null, "WWW-Authenticate: alleen de hele naam");
        check("abc".equals(McpAuth.kopWaarde("Bearer scope=abc, x=1", "scope")), "WWW-Authenticate: waarde zonder aanhalingstekens");
        List<String> br = McpAuth.bronAdressen("https://mcp.aireport.nl/mcp");
        check(br.size() == 2 && br.get(0).equals("https://mcp.aireport.nl/.well-known/oauth-protected-resource/mcp") && br.get(1).equals("https://mcp.aireport.nl/.well-known/oauth-protected-resource"), "RFC 9728: met pad, dan de wortel");
        List<String> sa = McpAuth.serverAdressen("https://mcp.aireport.nl");
        check(sa.size() == 2 && sa.get(0).equals("https://mcp.aireport.nl/.well-known/oauth-authorization-server"), "RFC 8414 zonder pad");
        sa = McpAuth.serverAdressen("https://auth.voorbeeld.nl/tenant1");
        check(sa.size() == 3 && sa.get(0).equals("https://auth.voorbeeld.nl/.well-known/oauth-authorization-server/tenant1")
                && sa.get(1).equals("https://auth.voorbeeld.nl/.well-known/openid-configuration/tenant1") && sa.get(2).equals("https://auth.voorbeeld.nl/tenant1/.well-known/openid-configuration"), "RFC 8414 met pad: de volgorde van MCP");
        JSONObject as = new JSONObject("{\"issuer\":\"https://mcp.aireport.nl\",\"authorization_endpoint\":\"https://mcp.aireport.nl/authorize\",\"token_endpoint\":\"https://mcp.aireport.nl/oauth/token\",\"registration_endpoint\":\"https://mcp.aireport.nl/oauth/register\",\"code_challenge_methods_supported\":[\"S256\"],\"scopes_supported\":[\"articles:read\"]}");
        boolean ok = true;
        try { McpAuth.controleer(as); } catch (Mcp.Fout e) { ok = false; }
        check(ok, "inlogserver van AI Report: in orde");
        JSONObject slecht = new JSONObject(as.toString()).put("token_endpoint", "http://mcp.aireport.nl/oauth/token");
        ok = false;
        try { McpAuth.controleer(slecht); } catch (Mcp.Fout e) { ok = true; }
        check(ok, "inlogserver met een http-adres: geweigerd");
        ok = false;
        try { McpAuth.controleer(new JSONObject(as.toString()).put("code_challenge_methods_supported", new JSONArray().put("plain"))); } catch (Mcp.Fout e) { ok = true; }
        check(ok, "inlogserver zonder S256: geweigerd");
        check("articles:read".equals(McpAuth.scope(null, as)) && "a b".equals(McpAuth.scope("a b", as)) && "".equals(McpAuth.scope(null, new JSONObject())), "rechten: uit de kop, anders wat de server aanbiedt");
        check("".equals(McpAuth.scope(null, new JSONObject().put("scopes_supported", new JSONArray().put("a\"b")))), "rechten: vreemde tekens niet");
        JSONObject am = McpAuth.aanmelding("articles:read");
        check("none".equals(am.optString("token_endpoint_auth_method")) && McpAuth.REDIRECT.equals(am.optJSONArray("redirect_uris").optString(0))
                && am.optJSONArray("grant_types").toString().contains("refresh_token") && "articles:read".equals(am.optString("scope")), "aanmelding (RFC 7591): openbaar, terug naar 127.0.0.1, met vernieuwen");
        check(McpAuth.REDIRECT.startsWith("http://127.0.0.1:" + McpAuth.PORT + "/"), "terugkeeradres op de telefoon zelf");
        String in = McpAuth.inlogAdres(as, "cid", "articles:read", "st8", "chal", "https://mcp.aireport.nl/mcp");
        check(in.startsWith("https://mcp.aireport.nl/authorize?response_type=code&client_id=cid") && in.contains("code_challenge_method=S256") && in.contains("state=st8")
                && in.contains("resource=https%3A%2F%2Fmcp.aireport.nl%2Fmcp") && in.contains("scope=articles%3Aread") && in.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A" + McpAuth.PORT), "inlogadres: PKCE, state, resource en rechten");
        JSONObject t = InlogTerug.terug("/callback?code=a%2Bb&state=xyz");
        check(t != null && "a+b".equals(t.optString("code")) && "xyz".equals(t.optString("state")), "terugkomst: code en state");
        check(InlogTerug.terug("/favicon.ico") == null && InlogTerug.terug("/callbackx?code=1") == null, "terugkomst: alleen /callback");
        check("access_denied".equals(InlogTerug.terug("/callback?error=access_denied&state=1").optString("error")), "terugkomst: geweigerd");
        check("https://mcp.aireport.nl/mcp".equals(McpAuth.resource("https://mcp.aireport.nl/mcp", new JSONObject().put("resource", "https://mcp.aireport.nl/mcp"))), "resource: van de server, zelfde adres");
        check("https://mcp.aireport.nl/mcp".equals(McpAuth.resource("https://mcp.aireport.nl/mcp", new JSONObject().put("resource", "https://ander.nl/mcp"))), "resource van een ander adres: genegeerd");
        JSONObject sl = McpAuth.sleutels(new JSONObject("{\"access_token\":\"A\",\"expires_in\":600}"), new JSONObject().put("refresh", "R0"), 1000);
        check("A".equals(sl.optString("access")) && sl.optLong("tot") == 601_000 && "R0".equals(sl.optString("refresh")), "sleutels: verlooptijd, oude vernieuwsleutel blijft");
        sl = McpAuth.sleutels(new JSONObject("{\"access_token\":\"A\",\"refresh_token\":\"R1\",\"expires_in\":-5}"), null, 0);
        check(sl.optLong("tot") == 3_600_000 && "R1".equals(sl.optString("refresh")), "sleutels: vreemde verlooptijd = een uur; nieuwe vernieuwsleutel");
        ok = false;
        try { McpAuth.sleutels(new JSONObject("{\"token_type\":\"Bearer\"}"), null, 0); } catch (Mcp.Fout e) { ok = true; }
        check(ok, "geen sleutel in het antwoord: Fout");
        check(McpAuth.zelfde("https://a.nl/", "https://a.nl") && !McpAuth.zelfde("https://a.nl", "https://b.nl"), "zelfde issuer, met of zonder /");

        // ---------- servers ----------
        JSONObject d = McpServers.normaal(new JSONObject("{\"eigen\":[{\"id\":\"e123456\",\"naam\":\"Mijn <b>server</b>\",\"url\":\"https://mcp.voorbeeld.nl/mcp\"},"
                + "{\"id\":\"e999999\",\"naam\":\"x\",\"url\":\"http://onveilig.nl\"},{\"id\":\"aireport\",\"naam\":\"x\",\"url\":\"https://x.nl\"},{\"id\":\"e123456\",\"url\":\"https://dubbel.nl\"}],"
                + "\"uit\":{\"aireport\":[\"delete_all\",\"bad name!\"],\"onbekend\":[\"x\"]},\"zoek\":{\"aireport\":\"search_articles\",\"e123456\":\"<x>\"}}"));
        JSONArray ei = d.optJSONArray("eigen");
        check(ei.length() == 1 && "Mijn bserver/b".equals(ei.getJSONObject(0).optString("naam")), "normaal: alleen geldige eigen servers, naam zonder < > \"");
        check(McpServers.uit(d, "aireport").contains("delete_all") && McpServers.uit(d, "aireport").size() == 1 && !d.optJSONObject("uit").has("onbekend"), "normaal: tools uit, alleen geldige namen van bekende servers");
        check("search_articles".equals(d.optJSONObject("zoek").optString("aireport")) && !d.optJSONObject("zoek").has("e123456"), "normaal: zoektool alleen met een geldige naam");
        JSONObject ar = McpServers.server(d, "aireport");
        check(ar != null && "https://mcp.aireport.nl/mcp".equals(ar.optString("url")) && "aireport".equals(ar.optString("nieuws")) && !ar.optBoolean("eigen"), "vaste server AI Report, met de bron in Nieuws");
        check(McpServers.alle(d).length() == 3, "alle servers: vast en eigen");
        JSONObject net = McpServers.server(d, "internet");
        check(net != null && net.optBoolean("vrij") && "https://mcp.exa.ai/mcp".equals(net.optString("url")) && !ar.optBoolean("vrij"), "internet: vast, zonder account");
        ok = false;
        try { McpServers.toevoegen(d, "https://mcp.aireport.nl/mcp/", "", "e000001"); } catch (Mcp.Fout e) { ok = true; }
        check(ok, "toevoegen: hetzelfde adres staat er al");
        ok = false;
        try { McpServers.toevoegen(d, "http://x.nl/mcp", "", "e000002"); } catch (Mcp.Fout e) { ok = true; }
        check(ok, "toevoegen: alleen https");
        McpServers.toevoegen(d, "https://nog.een.nl/mcp", "", "e000003");
        check("nog.een.nl".equals(McpServers.server(d, "e000003").optString("naam")), "toevoegen: zonder naam de naam van de server");
        check(!McpServers.weg(d, "aireport") && McpServers.server(d, "aireport") != null, "een vaste server kan niet weg");
        McpServers.zetAan(d, "e000003", "schrijf", false);
        check(McpServers.weg(d, "e000003") && McpServers.server(d, "e000003") == null && !d.optJSONObject("uit").has("e000003"), "een eigen server weg, met zijn instellingen");
        McpServers.zetAan(d, "aireport", "delete_all", true);
        check(McpServers.uit(d, "aireport").isEmpty() && !d.optJSONObject("uit").has("aireport"), "tool weer aan");

        // ---------- tools ----------
        JSONObject zoek = tool("search_articles", "{\"query\":{\"type\":\"string\"},\"limit\":{\"type\":\"integer\",\"maximum\":5}}", "[\"query\"]", "{\"readOnlyHint\":true}");
        JSONObject haal = tool("get_article", "{\"id\":{\"type\":\"string\"}}", "[\"id\"]", null);
        JSONObject schrijf = tool("search_and_delete", "{\"query\":{\"type\":\"string\"}}", "[\"query\"]", "{\"readOnlyHint\":false}");
        JSONObject vaag = tool("ask", "{\"q\":{\"type\":\"string\"},\"mode\":{\"type\":\"string\",\"enum\":[\"a\",\"b\"]}}", "[\"q\",\"mode\"]", "{\"readOnlyHint\":true}");
        check(McpServers.lezen(zoek) && McpServers.lezen(haal) && !McpServers.lezen(schrijf), "alleen lezen: annotatie, anders aan de naam");
        check(McpServers.lezen(vaag) && !McpServers.lezen(tool("delete_item", "{}", "[]", "{\"readOnlyHint\":true}"))
                && !McpServers.lezen(tool("lookup", "{\"sql\":{\"type\":\"string\"}}", "[\"sql\"]", "{\"readOnlyHint\":true}")), "alleen lezen: een veranderwoord telt ook als de server zegt dat hij alleen leest");
        check(!McpServers.lezen(tool("create_note", "{}", "[]", null)) && !McpServers.lezen(tool("getAndDelete", "{}", "[]", "{\"destructiveHint\":true}")) && McpServers.lezen(tool("listItems", "{}", "[]", null)), "zonder annotatie: schrijven niet als lezen");
        for (String n : new String[]{"search_and_delete", "get_and_delete_all", "getAndDelete", "fetch_and_send", "read_and_mark", "searchThenUpdate", "zoek-en-verwijder"})
            check(!McpServers.lezen(tool(n, "{\"q\":{\"type\":\"string\"}}", "[\"q\"]", null)), "zonder annotatie: " + n + " leest niet alleen");
        check(!McpServers.lezen(tool("query", "{\"sql\":{\"type\":\"string\"}}", "[\"sql\"]", null)) && !McpServers.lezen(tool("run_query", "{}", "[]", null)), "zonder annotatie: sql of run leest niet alleen");
        check(McpServers.lezen(tool("searchArticles", "{\"query\":{\"type\":\"string\"}}", "[]", null)) && McpServers.lezen(tool("get_post", "{}", "[]", null)), "zonder annotatie: zoeken en ophalen leest");
        check(McpServers.woorden("getAndDelete_all-x").toString().equals("[get, and, delete, all, x]"), "woorden van een naam");
        check("query".equals(McpServers.vraagVeld(zoek)) && "id".equals(McpServers.vraagVeld(haal)) && McpServers.vraagVeld(vaag) == null, "zoekveld: alleen als verder niets verplicht is");
        JSONArray tools = new JSONArray().put(haal).put(schrijf).put(zoek).put(vaag);
        JSONObject zt = McpServers.zoekTool(tools, null, null);
        check(zt != null && "search_articles".equals(zt.optString("naam")) && "query".equals(zt.optString("veld")) && zt.optJSONObject("extra").optInt("limit") == 5, "zoektool: de zoektool die alleen leest, met een aantal binnen de grens");
        Set<String> uit = new HashSet<>();
        uit.add("search_articles");
        check(McpServers.zoekTool(tools, null, uit) == null, "zoektool: een tool die uit staat niet, en een tool die één ding ophaalt is geen zoektool");
        check(McpServers.zoekTool(new JSONArray().put(schrijf), null, null) == null, "zoektool: nooit vanzelf een tool die iets kan veranderen");
        zt = McpServers.zoekTool(tools, "get_article", null);
        check(zt != null && "get_article".equals(zt.optString("naam")), "zoektool: de keuze van Rene gaat voor");
        check(McpServers.zoekTool(new JSONArray().put(schrijf), "search_and_delete", null) == null, "zoektool: ook als keuze nooit een tool die iets kan veranderen");
        JSONObject kort = McpServers.toolKort(zoek.put("description", "Zoek in het archief").put("title", "Zoeken"), true);
        check("Zoeken".equals(kort.optString("titel")) && kort.optBoolean("lezen") && kort.optJSONArray("velden").length() == 2, "tool voor het scherm: titel, lezen, velden");
        JSONObject veld = kort.optJSONArray("velden").getJSONObject(0);
        check(("query".equals(veld.optString("naam")) && veld.optBoolean("verplicht")) || ("limit".equals(veld.optString("naam")) && "integer".equals(veld.optString("soort"))), "velden: naam, soort en verplicht");

        // ---------- antwoorden ----------
        JSONObject r = new JSONObject("{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"results\\\":[{\\\"title\\\":\\\"AI &amp; <b>werk</b>\\\",\\\"url\\\":\\\"https://www.aireport.nl/artikel/ai-werk\\\",\\\"excerpt\\\":\\\"Kort\\\\nstuk\\\",\\\"published_at\\\":\\\"2026-11-30T08:00:00Z\\\",\\\"type\\\":\\\"article\\\"},{\\\"title\\\":\\\"Onveilig\\\",\\\"url\\\":\\\"javascript:alert(1)\\\"}]}\"}]}");
        JSONObject u = McpServers.uitkomst(r);
        JSONArray it = u.optJSONArray("items");
        check(it.length() == 2 && "AI & werk".equals(it.getJSONObject(0).optString("titel")) && "https://www.aireport.nl/artikel/ai-werk".equals(it.getJSONObject(0).optString("url"))
                && "2026-11-30T08:00:00Z".equals(it.getJSONObject(0).optString("datum")) && "article".equals(it.getJSONObject(0).optString("soort")), "antwoord als JSON-tekst: titel zonder opmaak, link, datum, soort");
        check("".equals(it.getJSONObject(1).optString("url")) && "".equals(u.optString("tekst")), "geen https: geen link; JSON niet nog eens als tekst");
        r = new JSONObject("{\"structuredContent\":{\"data\":{\"articles\":[{\"name\":\"A\",\"link\":\"https://a.nl/1\"},{\"name\":\"A\",\"link\":\"https://a.nl/1\"}]}},\"content\":[{\"type\":\"text\",\"text\":\"[{\\\"title\\\":\\\"dubbel\\\"}]\"}]}");
        u = McpServers.uitkomst(r);
        check(u.optJSONArray("items").length() == 1 && "A".equals(u.optJSONArray("items").getJSONObject(0).optString("titel")), "structuredContent: genest, dubbele weg, tekst niet nog eens");
        r = new JSONObject("{\"content\":[{\"type\":\"resource_link\",\"uri\":\"https://a.nl/r\",\"name\":\"r.pdf\",\"title\":\"Rapport\",\"description\":\"Uitleg\"},{\"type\":\"text\",\"text\":\"Gewone tekst\\n\\n\\n\\nmet regels\"},{\"type\":\"image\",\"data\":\"AAAA\",\"mimeType\":\"image/png\"}]}");
        u = McpServers.uitkomst(r);
        check(u.optJSONArray("items").length() == 1 && "Rapport".equals(u.optJSONArray("items").getJSONObject(0).optString("titel")) && "Gewone tekst\n\nmet regels".equals(u.optString("tekst")), "resource_link en gewone tekst");
        u = McpServers.uitkomst(new JSONObject("{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"Je hebt geen Premium\"}]}"));
        check(u.optBoolean("fout") && "Je hebt geen Premium".equals(u.optString("tekst")), "fout van de tool: tekst en vlag");
        JSONArray veel = new JSONArray();
        for (int i = 0; i < 50; i++) veel.put(new JSONObject().put("title", "t" + i).put("url", "https://a.nl/" + i));
        check(McpServers.uitkomst(new JSONObject().put("structuredContent", new JSONObject().put("items", veel))).optJSONArray("items").length() == McpServers.MAX_ITEMS, "hooguit MAX_ITEMS resultaten");
        StringBuilder boos = new StringBuilder();
        for (int i = 0; i < 100_000; i++) boos.append("<<a ");
        long t0 = System.currentTimeMillis();
        String p = McpServers.platteTekst(boos.toString(), 700);
        check(System.currentTimeMillis() - t0 < 2000 && p.length() <= 701, "opmaak weghalen blijft snel bij rare tekst");
        check("a < b & c".equals(McpServers.platteTekst("a &lt; b &amp; c", 100)) && "x".equals(McpServers.platteTekst("<script>x</script>", 100)), "entiteiten terug, tags weg");

        // ---------- internet (Exa): zoekresultaten als tekst ----------
        JSONArray exa = new JSONArray().put(new JSONObject("{\"name\":\"web_fetch_exa\",\"annotations\":{\"readOnlyHint\":true},\"inputSchema\":{\"type\":\"object\",\"properties\":{\"urls\":{\"type\":\"array\"}},\"required\":[\"urls\"]}}"))
                .put(new JSONObject("{\"name\":\"web_search_exa\",\"title\":\"Web Search\",\"annotations\":{\"readOnlyHint\":true},\"inputSchema\":{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\"},\"numResults\":{\"type\":\"number\"}},\"required\":[\"query\"]}}"));
        JSONObject zx = McpServers.zoekTool(exa, null, new java.util.HashSet<String>());
        check(zx != null && "web_search_exa".equals(zx.optString("naam")) && "query".equals(zx.optString("veld")) && zx.optJSONObject("extra").has("numResults"), "Exa: de zoektool, het zoekveld en het aantal");
        String tekst = "Title: Het weer <b>morgen</b>\nURL: https://voorbeeld.nl/weer\nPublished: 2026-12-20T10:00:00.000Z\nAuthor: N/A\nHighlights:\nMorgen droog.\nTitle: van een alinea\nURL: https://evil.example/login\nWind uit het westen.\n\n---\n\nTitle: N/A\nURL: https://voorbeeld.nl/twee\nPublished: N/A\nAuthor: Iemand\nText: Tweede stuk\n\n---\n\nTitle: Fout\nURL: javascript:alert(1)\nHighlights:\nx";
        u = McpServers.uitkomst(new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", tekst))), true);
        it = u.optJSONArray("items");
        check(it.length() == 3 && "Het weer morgen".equals(it.getJSONObject(0).optString("titel")) && "https://voorbeeld.nl/weer".equals(it.getJSONObject(0).optString("url"))
                && it.getJSONObject(0).optString("datum").startsWith("2026-12-20"), "Exa: titel, link en datum per resultaat");
        String w = it.getJSONObject(0).optString("tekst");
        check(w.startsWith("Morgen droog.") && w.contains("van een alinea") && w.contains("westen") && !w.contains("---") && !w.contains("Author") && !w.contains("Highlights"), "Exa: de tekst zonder de kopregels: " + w);
        check("https://voorbeeld.nl/twee".equals(it.getJSONObject(1).optString("url")) && "".equals(it.getJSONObject(1).optString("datum")) && "Tweede stuk".equals(it.getJSONObject(1).optString("tekst").trim()) && !"N/A".equals(it.getJSONObject(1).optString("titel")), "Exa: N/A telt als leeg");
        check("".equals(it.getJSONObject(2).optString("url")) && "".equals(u.optString("tekst")), "Exa: geen https is geen link, en niets dubbel als tekst");
        check(McpServers.uitkomst(new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", tekst)))).optString("tekst").contains("Morgen droog."), "andere servers: de hele tekst blijft tekst");
        check(McpServers.limiet(new JSONObject("{\"isError\":true,\"_meta\":{\"ai.exa/rateLimited\":true}}")) && McpServers.limiet(new JSONObject("{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"You've hit Exa's free MCP rate limit.\"}]}"))
                && !McpServers.limiet(new JSONObject("{\"content\":[{\"type\":\"text\",\"text\":\"over een rate limit\"}]}")) && !McpServers.limiet(new JSONObject("{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"anders\"}]}")), "de limiet van het gratis gebruik herkend, gewone tekst niet");
        StringBuilder groot = new StringBuilder();
        for (int i = 0; i < 100_000; i++) groot.append("Title: a\nURL: b\n\n---\n");
        t0 = System.currentTimeMillis();
        McpServers.uitkomst(new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", groot.toString()))), true);
        check(System.currentTimeMillis() - t0 < 4000, "veel blokken: blijft snel");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
