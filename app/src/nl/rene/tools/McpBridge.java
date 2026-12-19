package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

/**
 * Brug voor MCP-koppelingen (Android.mcp…): de lijst en de instellingen gaan meteen; verbinden, inloggen, zoeken en een
 * tool aanroepen lopen op een draad en melden zich met onMcp / onMcpZoek / onMcpRoep. Er gaat alleen iets naar een
 * server na een handeling van Rene (verbinden, zoeken, een tool, een vraag aan de assistent), en alleen naar servers
 * die hij zelf koos (de vaste lijst of een eigen adres). Een tool die iets kan veranderen alleen met bevestigd = true:
 * de interface vraagt dat per keer. Niet in de Play-versie.
 */
public class McpBridge extends ReisBridge {
    McpBridge(MainActivity act) { super(act); }

    private boolean mag() { return PlayPolicy.allows(ctx, "mcp"); }

    private String fout(Throwable e, String standaard) {
        String m = e instanceof Mcp.Fout && e.getMessage() != null ? e.getMessage() : standaard;
        try { return new JSONObject().put("ok", false).put("fout", Taal.tx(ctx, m)).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
    }

    private JSONObject foutJson(Throwable e, String standaard) {
        try { return new JSONObject(fout(e, standaard)).put("inloggen", e instanceof Mcp.Inloggen); } catch (Exception x) { return new JSONObject(); }
    }

    private static boolean id(String s) { return s != null && s.matches("[a-z0-9]{1,20}"); }

    /** Eén server voor het scherm: zijn gegevens, of hij ingelogd en verbonden is, hoeveel tools en de laatste fout. */
    private JSONObject stand(JSONObject s) throws Exception {
        String id = s.optString("id");
        JSONObject k = McpServers.cache(ctx, id);
        JSONArray tools = k.optJSONArray("tools");
        JSONObject si = k.optJSONObject("server");
        return new JSONObject(s.toString()).put("uitleg", Taal.tx(ctx, s.optString("uitleg"))).put("host", Mcp.host(s.optString("url"))).put("soort", McpAuth.soort(ctx, id, s.optString("url")))
                .put("verbonden", tools != null && k.optLong("t") > 0).put("tools", tools == null ? 0 : tools.length())
                .put("t", k.optLong("t")).put("fout", Taal.tx(ctx, k.optString("fout"))).put("ft", k.optLong("ft"))
                .put("serverNaam", si == null ? "" : si.optString("title", si.optString("name")));
    }

    /** Alle koppelingen: {ok, servers:[…], kan}. */
    @JavascriptInterface public String mcpLijst() {
        if (!mag()) return "{\"ok\":false,\"servers\":[]}";
        try {
            JSONObject d = McpServers.lees(ctx);
            if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
            JSONArray a = McpServers.alle(d), uit = new JSONArray();
            for (int i = 0; i < a.length(); i++) uit.put(stand(a.getJSONObject(i)));
            return new JSONObject().put("ok", true).put("servers", uit).put("max", McpServers.MAX_EIGEN).toString();
        } catch (Throwable e) { return fout(e, Taal.T("De koppelingen zijn niet te lezen")); }
    }

    /** Eén koppeling met zijn tools: {…, tools:[{naam,titel,uitleg,lezen,aan,velden}], zoek, zoekAuto, uitleg}. */
    @JavascriptInterface public String mcpServer(String id) {
        if (!mag() || !id(id)) return "{\"ok\":false}";
        try {
            JSONObject d = McpServers.lees(ctx);
            if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
            JSONObject s = McpServers.server(d, id);
            if (s == null) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
            JSONObject o = stand(s).put("ok", true);
            JSONObject k = McpServers.cache(ctx, id);
            JSONArray tools = k.optJSONArray("tools"), kort = new JSONArray(), kan = new JSONArray();
            Set<String> uit = McpServers.uit(d, id);
            for (int i = 0; tools != null && i < tools.length(); i++) {
                JSONObject t = tools.optJSONObject(i);
                if (t == null) continue;
                kort.put(McpServers.toolKort(t, !uit.contains(t.optString("name"))));
                if (McpServers.vraagVeld(t) != null && McpServers.lezen(t)) kan.put(t.optString("name"));
            }
            String keuze = d.optJSONObject("zoek").optString(id, "");
            JSONObject auto = McpServers.zoekTool(tools, null, uit);
            return o.put("tools", kort).put("zoek", keuze).put("zoekAuto", auto == null ? "" : auto.optString("naam")).put("zoekKan", kan)
                    .put("serverUitleg", k.optString("uitleg")).toString();
        } catch (Throwable e) { return fout(e, Taal.T("De koppelingen zijn niet te lezen")); }
    }

    /** Een eigen koppeling toevoegen: {ok, id} of {ok:false, fout}. Er gaat nog niets naar de server. */
    @JavascriptInterface public String mcpToevoegen(String url, String naam) {
        if (!mag()) return "{\"ok\":false}";
        try {
            synchronized (McpServers.class) {
                JSONObject d = McpServers.lees(ctx);
                if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
                String id = "e" + Long.toHexString(new java.security.SecureRandom().nextLong() & 0xffffffffffL);
                while (id.length() < 11) id += "0";
                McpServers.toevoegen(d, url, naam, id);
                McpServers.bewaar(ctx, d);
                App.log(ctx, "MCP", "eigen koppeling toegevoegd");
                return new JSONObject().put("ok", true).put("id", id).toString();
            }
        } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukte niet.")); }
    }

    /** Een eigen koppeling weghalen (met de inlog en wat de server vertelde). */
    @JavascriptInterface public String mcpWeg(String id) {
        if (!mag() || !id(id)) return "{\"ok\":false}";
        try {
            synchronized (McpServers.class) {
                JSONObject d = McpServers.lees(ctx);
                if (d == null) throw new Mcp.Fout(Taal.T("De koppelingen zijn niet te lezen"));
                if (!McpServers.weg(d, id)) throw new Mcp.Fout(Taal.T("Deze koppeling kan niet weg"));
                McpServers.bewaar(ctx, d);
            }
            McpAuth.wis(ctx, id); McpServers.wisCache(ctx, id); McpWerk.vergeet(id);
            return "{\"ok\":true}";
        } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukte niet.")); }
    }

    /**
     * Verbinden: met de inlog die er is; vraagt de server om inloggen, dan opent de inlogpagina in de browser
     * (onMcp {id, stap:"browser"}). Daarna onMcp {id, ok, tools} of {id, ok:false, fout}.
     */
    @JavascriptInterface public void mcpVerbind(String id) {
        if (!mag() || !id(id)) { meld("onMcp", foutJson(new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer")), ""), id(id) ? id : ""); return; }
        new Thread(App.veilig(() -> {
            JSONObject r;
            try {
                JSONObject k = McpWerk.verbind(ctx, id);
                r = new JSONObject().put("ok", true).put("tools", k.optJSONArray("tools").length());
            } catch (Mcp.Inloggen e) {
                if ("sleutel".equals(McpAuth.soort(ctx, id, adres(id)))) {
                    r = foutJson(new Mcp.Fout(Taal.T("De server weigert deze sleutel")), "");
                    McpWerk.fout(ctx, id, Taal.T("De server weigert deze sleutel"));
                } else { inloggen(id, e.wwwAuth); return; }
            } catch (Throwable e) {
                App.log(ctx, "MCP", "verbinden mislukt: " + McpWerk.reden(e));
                r = foutJson(e, Taal.T("Verbinden lukt niet"));
                if (e instanceof Mcp.Fout) McpWerk.fout(ctx, id, e.getMessage());
            }
            meld("onMcp", r, id);
        }), "mcp-verbind").start();
    }

    private void inloggen(String id, String wwwAuth) {
        try {
            JSONObject s = McpWerk.server(ctx, id);
            String adres = McpAuth.start(ctx, id, s.optString("naam"), s.optString("url"), wwwAuth, fout -> {
                if (fout != null) { McpWerk.fout(ctx, id, fout); meld("onMcp", foutJson(new Mcp.Fout(fout), ""), id); return; }
                McpWerk.vergeet(id);
                JSONObject r;
                try {
                    JSONObject k = McpWerk.verbind(ctx, id);
                    r = new JSONObject().put("ok", true).put("tools", k.optJSONArray("tools").length()).put("ingelogd", true);
                } catch (Throwable e) {
                    App.log(ctx, "MCP", "verbinden na inloggen mislukt: " + McpWerk.reden(e));
                    r = foutJson(e, Taal.T("Verbinden lukt niet"));
                    if (e instanceof Mcp.Fout) McpWerk.fout(ctx, id, e.getMessage());
                }
                meld("onMcp", r, id);
            });
            a.h.post(() -> {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(adres)).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (Exception e) { McpAuth.stop(id); meld("onMcp", foutJson(new Mcp.Fout(Taal.T("Geen browser gevonden")), ""), id); }
            });
            meld("onMcp", new JSONObject().put("stap", "browser"), id);
        } catch (Throwable e) {
            App.log(ctx, "MCP", "inloggen starten mislukt: " + McpWerk.reden(e));
            if (e instanceof Mcp.Fout) McpWerk.fout(ctx, id, e.getMessage());
            meld("onMcp", foutJson(e, Taal.T("Inloggen lukt niet")), id);
        }
    }

    private String adres(String id) {
        try { return McpWerk.server(ctx, id).optString("url"); } catch (Exception e) { return ""; }
    }

    private void meld(String fn, JSONObject r, String id) {
        try { r.put("id", id); } catch (Exception ignored) { }
        a.js(fn, r.toString());
    }

    /** Wachten op de browser afbreken. */
    @JavascriptInterface public void mcpInlogStop() { McpAuth.stop(null); }

    /** Een sleutel die Rene zelf invult (voor een server zonder OAuth); daarna verbinden. "" of de reden. */
    @JavascriptInterface public String mcpSleutel(String id, String sleutel) {
        if (!mag() || !id(id)) return Taal.tx(ctx, Taal.T("Deze koppeling bestaat niet meer"));
        try { McpAuth.zetSleutel(ctx, id, McpWerk.server(ctx, id).optString("url"), sleutel); McpWerk.vergeet(id); }
        catch (Throwable e) { return Taal.tx(ctx, e instanceof Mcp.Fout ? e.getMessage() : Taal.T("Opslaan lukte niet.")); }
        mcpVerbind(id);
        return "";
    }

    /** Uitloggen: de sleutels op deze telefoon weg (en wat de server vertelde). */
    @JavascriptInterface public void mcpUitloggen(String id) {
        if (!mag() || !id(id)) return;
        McpAuth.stop(id); McpAuth.wis(ctx, id); McpServers.wisCache(ctx, id); McpWerk.vergeet(id);
        App.log(ctx, "MCP", "uitgelogd");
    }

    /** Een tool aan of uit (uit = de assistent en zoeken gebruiken hem niet, en hij is niet aan te roepen). */
    @JavascriptInterface public String mcpToolZet(String id, String tool, boolean aan) {
        if (!mag() || !id(id) || !McpServers.toolNaam(tool)) return "{\"ok\":false}";
        try {
            synchronized (McpServers.class) {
                JSONObject d = McpServers.lees(ctx);
                if (d == null || McpServers.server(d, id) == null) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
                McpServers.zetAan(d, id, tool, aan);
                McpServers.bewaar(ctx, d);
            }
            return "{\"ok\":true}";
        } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukte niet.")); }
    }

    /** Met welke tool zoeken ("" = vanzelf kiezen). */
    @JavascriptInterface public String mcpZoekZet(String id, String tool) {
        if (!mag() || !id(id) || tool == null || !tool.isEmpty() && !McpServers.toolNaam(tool)) return "{\"ok\":false}";
        try {
            synchronized (McpServers.class) {
                JSONObject d = McpServers.lees(ctx);
                if (d == null || McpServers.server(d, id) == null) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
                if (tool.isEmpty()) d.optJSONObject("zoek").remove(id); else d.optJSONObject("zoek").put(id, tool);
                McpServers.bewaar(ctx, d);
            }
            return "{\"ok\":true}";
        } catch (Throwable e) { return fout(e, Taal.T("Opslaan lukte niet.")); }
    }

    /** Zoeken bij deze koppeling. Antwoord via onMcpZoek {vraag, id, ok, items, tekst, tool} of {ok:false, fout, inloggen}. */
    @JavascriptInterface public void mcpZoek(String id, String vraag, String nr) {
        final String n = nr == null ? "" : nr.length() > 40 ? nr.substring(0, 40) : nr;
        new Thread(App.veilig(() -> {
            JSONObject r;
            try {
                if (!mag() || !id(id)) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
                r = McpWerk.zoek(ctx, id, vraag);
            }
            catch (Throwable e) {
                App.log(ctx, "MCP", "zoeken mislukt: " + McpWerk.reden(e));
                r = foutJson(e, Taal.T("Zoeken lukt niet"));
            }
            try { r.put("vraag", n); } catch (Exception ignored) { }
            meld("onMcpZoek", r, id(id) ? id : "");
        }), "mcp-zoek").start();
    }

    /**
     * Een tool aanroepen met argumenten (JSON). bevestigd = Rene tikte net op Uitvoeren in de vraag (verplicht voor een
     * tool die iets kan veranderen). Antwoord via onMcpRoep {vraag, id, tool, ok, items, tekst} of {ok:false, fout}.
     */
    @JavascriptInterface public void mcpRoep(String id, String tool, String args, String nr, boolean bevestigd) {
        final String n = nr == null ? "" : nr.length() > 40 ? nr.substring(0, 40) : nr;
        new Thread(App.veilig(() -> {
            JSONObject r;
            try {
                if (!mag() || !id(id)) throw new Mcp.Fout(Taal.T("Deze koppeling bestaat niet meer"));
                if (!McpServers.toolNaam(tool)) throw new Mcp.Fout(Taal.T("Deze tool is er niet meer"));
                JSONObject a2 = args == null || args.trim().isEmpty() ? new JSONObject() : new JSONObject(args);
                r = McpWerk.roep(ctx, id, tool, a2, bevestigd);
            } catch (Throwable e) {
                App.log(ctx, "MCP", "tool mislukt: " + McpWerk.reden(e));
                r = foutJson(e, Taal.T("De tool gaf een fout"));
            }
            try { r.put("vraag", n).put("tool", McpServers.toolNaam(tool) ? tool : ""); } catch (Exception ignored) { }
            meld("onMcpRoep", r, id(id) ? id : "");
        }), "mcp-tool").start();
    }
}
