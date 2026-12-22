package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Het werk met een MCP-server: verbinden (met de sleutel uit McpAuth, één keer vernieuwen na een weigering, een verlopen
 * sessie opnieuw beginnen), de tools ophalen en bewaren in de cache, zoeken en een tool aanroepen.
 * Alles op een achtergronddraad (netwerk). Een tool die iets kan veranderen roept Tools alleen aan als Rene het net
 * bevestigde (bevestigd); de interface vraagt dat per keer. In het logboek (soort MCP) alleen vaste woorden en aantallen.
 */
final class McpWerk {
    private McpWerk() { }

    static final long SESSIE_MS = 10 * 60_000L;
    private static final Map<String, Mcp.Sessie> SESSIES = new HashMap<>();

    static synchronized void vergeet(String id) { SESSIES.remove(id); }

    static JSONObject server(Context c, String id) throws Exception {
        JSONObject d = McpServers.lees(c);
        if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
        JSONObject s = McpServers.server(d, id);
        if (s == null) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
        return s;
    }

    /** Een sessie met de server (hergebruikt als hij net gebruikt is). Inloggen = eerst (opnieuw) inloggen. */
    static Mcp.Sessie sessie(Context c, String id, boolean nieuw) throws Exception {
        synchronized (McpWerk.class) {
            Mcp.Sessie s = SESSIES.get(id);
            if (!nieuw && s != null && System.currentTimeMillis() - s.gebruikt < SESSIE_MS) return s;
            SESSIES.remove(id);
        }
        String url = server(c, id).optString("url");
        String token = McpAuth.token(c, id, url);
        Mcp.Sessie s;
        try { s = Mcp.verbind(url, token); }
        catch (Mcp.Inloggen e) {
            if (token == null) throw e;
            String ander = McpAuth.naWeigering(c, id, url, token);
            if (ander == null) throw e;
            s = Mcp.verbind(url, ander);
        }
        synchronized (McpWerk.class) { SESSIES.put(id, s); }
        return s;
    }

    /** Een vraag met één nieuwe poging: na een verlopen sessie of een geweigerde (vernieuwde) sleutel. */
    static JSONObject vraag(Context c, String id, String methode, JSONObject params) throws Exception {
        Mcp.Sessie s = sessie(c, id, false);
        try { return Mcp.vraag(s, methode, params); }
        catch (Mcp.Inloggen e) {
            vergeet(id);
            String ander = s.token == null ? null : McpAuth.naWeigering(c, id, s.url, s.token);
            if (ander == null) throw e;
            return Mcp.vraag(sessie(c, id, true), methode, params);
        } catch (Mcp.Verlopen e) {
            vergeet(id);
            return Mcp.vraag(sessie(c, id, true), methode, params);
        } catch (Mcp.Fout e) {
            vergeet(id);
            throw e;
        }
    }

    /** Verbinden en de tools ophalen; bewaard in de cache. Geeft de cache terug. */
    static JSONObject verbind(Context c, String id) throws Exception {
        Mcp.Sessie s = sessie(c, id, true);
        JSONArray tools = Mcp.tools(s);
        JSONObject si = s.server;
        JSONObject o = new JSONObject().put("t", System.currentTimeMillis())
                .put("server", new JSONObject().put("name", Mcp.kort(si.optString("name"), 80)).put("title", Mcp.kort(si.optString("title"), 80))
                        .put("version", Mcp.kort(si.optString("version"), 40)))
                .put("uitleg", s.uitleg).put("tools", tools).put("fout", "");
        McpServers.zetCache(c, id, o);
        App.log(c, "MCP", "verbonden: " + tools.length() + " tools");
        return o;
    }

    /** De tools uit de cache, of opnieuw opgehaald als ze er niet zijn of oud zijn. */
    static JSONArray tools(Context c, String id) throws Exception {
        JSONObject k = McpServers.cache(c, id);
        JSONArray t = k.optJSONArray("tools");
        if (t != null && System.currentTimeMillis() - k.optLong("t") < McpServers.TOOLS_GELDIG_MS) return t;
        return verbind(c, id).optJSONArray("tools");
    }

    /** Een fout bewaren bij de server (voor het scherm), zonder de tools weg te gooien. */
    static void fout(Context c, String id, String fout) {
        try { JSONObject k = McpServers.cache(c, id); k.put("fout", fout).put("ft", System.currentTimeMillis()); McpServers.zetCache(c, id, k); } catch (Exception ignored) { }
    }

    /** Zoeken met de zoektool van deze server: {ok, items, tekst, tool}. */
    static JSONObject zoek(Context c, String id, String vraag) throws Exception {
        vraag = vraag == null ? "" : vraag.trim();
        if (vraag.isEmpty()) throw new Mcp.Fout(Taal.T("Typ eerst waar je naar zoekt"));
        if (vraag.length() > 500) vraag = vraag.substring(0, 500);
        JSONObject d = McpServers.lees(c);
        if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
        JSONArray tools = tools(c, id);
        JSONObject zt = McpServers.zoekTool(tools, d.optJSONObject("zoek").optString(id, null), McpServers.uit(d, id));
        if (zt == null) {
            // misschien kwamen er tools bij: één keer opnieuw ophalen
            tools = verbind(c, id).optJSONArray("tools");
            zt = McpServers.zoekTool(tools, d.optJSONObject("zoek").optString(id, null), McpServers.uit(d, id));
        }
        if (zt == null) throw new Mcp.Fout(Taal.T("Deze koppeling heeft geen tool om mee te zoeken"));
        JSONObject args = new JSONObject(zt.optJSONObject("extra").toString()).put(zt.optString("veld"), vraag);
        JSONObject uit = vraag(c, id, "tools/call", new JSONObject().put("name", zt.optString("naam")).put("arguments", args));
        boolean net = McpServers.server(d, id).optBoolean("vrij");
        if (net && McpServers.limiet(uit)) throw new Mcp.Fout(Taal.T("Je zit aan de limiet van het gratis gebruik. Probeer het later opnieuw, of vul een eigen sleutel in bij deze koppeling."), 429);
        JSONObject u = McpServers.uitkomst(uit, net);
        App.log(c, "MCP", "zoeken: " + u.optJSONArray("items").length() + " resultaten" + (u.optBoolean("fout") ? " (fout van de tool)" : ""));
        return u.put("ok", !u.optBoolean("fout")).put("tool", zt.optString("naam"));
    }

    /** Een tool aanroepen. Een tool die iets kan veranderen alleen als Rene het net bevestigde. */
    static JSONObject roep(Context c, String id, String tool, JSONObject args, boolean bevestigd) throws Exception {
        JSONObject d = McpServers.lees(c);
        if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
        JSONObject t = null;
        JSONArray tools = tools(c, id);
        for (int i = 0; i < tools.length(); i++) if (tool.equals(tools.optJSONObject(i).optString("name"))) t = tools.optJSONObject(i);
        if (t == null) throw new Mcp.Fout(Taal.T("Deze tool bestaat niet (meer) bij de server"));
        Set<String> uit = McpServers.uit(d, id);
        if (uit.contains(tool)) throw new Mcp.Fout(Taal.T("Deze tool staat uit"));
        if (!McpServers.lezen(t) && !bevestigd) throw new Mcp.Fout(Taal.T("Deze tool kan iets veranderen; bevestig het eerst"));
        if (args.toString().length() > 100_000) throw new Mcp.Fout(Taal.T("Te veel tekst om mee te sturen"));
        JSONObject u = McpServers.uitkomst(vraag(c, id, "tools/call", new JSONObject().put("name", tool).put("arguments", args)));
        App.log(c, "MCP", (McpServers.lezen(t) ? "tool (lezen): " : "tool (bevestigd): ") + (u.optBoolean("fout") ? "fout van de tool" : "gelukt"));
        return u.put("ok", !u.optBoolean("fout"));
    }

    /** Een vaste reden voor het logboek (geen tekst van de server). */
    static String reden(Throwable e) {
        if (e instanceof Mcp.Inloggen) return "inloggen nodig";
        if (e instanceof Mcp.Fout) { int c = ((Mcp.Fout) e).code; return c > 0 ? "code " + c : "fout"; }
        return e.getClass().getSimpleName();
    }
}
