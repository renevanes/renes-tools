package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Inloggen bij een MCP-server (OAuth 2.1 zoals de MCP-specificatie het vraagt): de server noemt bij 401 waar zijn
 * gegevens staan (RFC 9728), Tools zoekt de inlogserver op (RFC 8414), meldt zich daar zelf aan (RFC 7591, zonder
 * geheim) en logt in via de browser met PKCE (S256), state en het adres van de server als resource (RFC 8707). De
 * browser komt terug op 127.0.0.1 (RFC 8252, hooguit 5 minuten, alleen de telefoon zelf), zoals bij Spotify.
 * Een server zonder OAuth kan ook met een sleutel die Rene zelf invult (Bearer).
 * Sleutels en de aanmelding staan versleuteld (Secure.deviceKey) in het instellingenbestand "mcp_geheim"; dat gaat
 * nergens mee (AppData.PREFS_SKIP): na terugzetten opnieuw inloggen. Zuiver deel getest in McpTest.
 */
final class McpAuth {
    /** Hoe lang één verbinding met de terugkeer mag duren (de browser stuurt meteen alles). */
    static final long PER_VERBINDING_MS = 3_000;

    /** Leest van een socket met één eindtijd voor de hele vraag, niet per gelezen byte. */
    static final class Termijn extends java.io.InputStream {
        private final Socket s;
        private final java.io.InputStream in;
        private final long tot;

        Termijn(Socket s, long ms) throws java.io.IOException { this.s = s; this.in = s.getInputStream(); this.tot = System.currentTimeMillis() + Math.max(1, ms); }

        private void wacht() throws java.io.IOException {
            long rest = tot - System.currentTimeMillis();
            if (rest <= 0) throw new java.net.SocketTimeoutException("termijn");
            s.setSoTimeout((int) Math.max(1, Math.min(Integer.MAX_VALUE, rest)));
        }

        @Override public int read() throws java.io.IOException { wacht(); return in.read(); }
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException { wacht(); return in.read(b, off, len); }
    }

    private McpAuth() { }

    static final int PORT = 43823;
    static final String REDIRECT = "http://127.0.0.1:43823/callback";
    static final String PREFS = "mcp_geheim";
    static final int MAX_META = 200_000;
    static final long LOGIN_MS = 300_000, MARGE_MS = 60_000;

    interface Klaar { void klaar(String fout); }

    /** Wachten op de browser: één tegelijk. stil = afgebroken zonder dat de interface iets hoeft te horen. */
    static final class Wacht {
        final ServerSocket ss;
        final String id;
        volatile boolean stil;
        Wacht(ServerSocket ss, String id) { this.ss = ss; this.id = id; }
    }

    static volatile Wacht wachten;
    private static final java.util.Map<String, Object> SLOTEN = new java.util.HashMap<>();

    /** Eén slot per server voor vernieuwen (een vernieuwsleutel mag maar één keer gebruikt worden); niet het slot van de opslag. */
    private static Object slot(String id) {
        synchronized (SLOTEN) {
            Object o = SLOTEN.get(id);
            if (o == null) SLOTEN.put(id, o = new Object());
            return o;
        }
    }

    // ---------- zuiver ----------

    /** Een waarde uit een kop als WWW-Authenticate: naam="waarde" of naam=waarde (hoofdletters maken niet uit). */
    static String kopWaarde(String kop, String naam) {
        if (kop == null) return null;
        String low = kop.toLowerCase(Locale.ROOT), n = naam.toLowerCase(Locale.ROOT) + "=";
        int i = 0;
        while ((i = low.indexOf(n, i)) >= 0) {
            boolean grens = i == 0 || !Character.isLetterOrDigit(low.charAt(i - 1)) && low.charAt(i - 1) != '_';
            int v = i + n.length();
            if (!grens) { i = v; continue; }
            if (v < kop.length() && kop.charAt(v) == '"') {
                StringBuilder b = new StringBuilder();
                for (int j = v + 1; j < kop.length() && b.length() < 2000; j++) {
                    char c = kop.charAt(j);
                    if (c == '\\' && j + 1 < kop.length()) { b.append(kop.charAt(++j)); continue; }
                    if (c == '"') return b.toString();
                    b.append(c);
                }
                return b.toString();
            }
            int e = v;
            while (e < kop.length() && kop.charAt(e) != ',' && kop.charAt(e) != ' ') e++;
            return kop.substring(v, e);
        }
        return null;
    }

    /** Waar de gegevens van de server staan (RFC 9728): eerst met het pad van het adres, dan in de wortel. */
    static List<String> bronAdressen(String mcpUrl) {
        List<String> uit = new ArrayList<>();
        try {
            URI u = new URI(mcpUrl);
            String basis = "https://" + u.getRawAuthority(), pad = u.getRawPath() == null ? "" : u.getRawPath();
            if (pad.endsWith("/")) pad = pad.substring(0, pad.length() - 1);
            if (!pad.isEmpty()) uit.add(basis + "/.well-known/oauth-protected-resource" + pad);
            uit.add(basis + "/.well-known/oauth-protected-resource");
        } catch (Exception ignored) { }
        return uit;
    }

    /** Waar de gegevens van de inlogserver staan (RFC 8414 en OpenID Connect), in de volgorde van de MCP-specificatie. */
    static List<String> serverAdressen(String issuer) {
        List<String> uit = new ArrayList<>();
        try {
            URI u = new URI(issuer);
            String basis = "https://" + u.getRawAuthority(), pad = u.getRawPath() == null ? "" : u.getRawPath();
            if (pad.endsWith("/")) pad = pad.substring(0, pad.length() - 1);
            if (pad.isEmpty()) {
                uit.add(basis + "/.well-known/oauth-authorization-server");
                uit.add(basis + "/.well-known/openid-configuration");
            } else {
                uit.add(basis + "/.well-known/oauth-authorization-server" + pad);
                uit.add(basis + "/.well-known/openid-configuration" + pad);
                uit.add(basis + pad + "/.well-known/openid-configuration");
            }
        } catch (Exception ignored) { }
        return uit;
    }

    /** De inlogserver bruikbaar: alle adressen https, en S256 als hij noemt wat hij kan; anders een Fout. */
    static void controleer(JSONObject as) throws Mcp.Fout {
        if (!Mcp.httpsAdres(as.optString("authorization_endpoint")) || !Mcp.httpsAdres(as.optString("token_endpoint")))
            throw new Mcp.Fout(Taal.T("De inlogserver van deze koppeling is niet veilig ingesteld (geen https)"));
        String reg = as.optString("registration_endpoint");
        if (!reg.isEmpty() && !Mcp.httpsAdres(reg)) throw new Mcp.Fout(Taal.T("De inlogserver van deze koppeling is niet veilig ingesteld (geen https)"));
        JSONArray pk = as.optJSONArray("code_challenge_methods_supported");
        if (pk != null) {
            boolean s256 = false;
            for (int i = 0; i < pk.length(); i++) if ("S256".equals(pk.optString(i))) s256 = true;
            if (!s256) throw new Mcp.Fout(Taal.T("De inlogserver ondersteunt geen veilige inlog (PKCE S256)"));
        }
    }

    /** Welke rechten: wat de server bij 401 noemde, anders wat hij aanbiedt; "" = niets vragen. */
    static String scope(String wwwScope, JSONObject bron) {
        if (wwwScope != null && wwwScope.matches("[\\x21\\x23-\\x5b\\x5d-\\x7e ]{1,500}")) return wwwScope.trim();
        JSONArray a = bron == null ? null : bron.optJSONArray("scopes_supported");
        StringBuilder b = new StringBuilder();
        if (a != null) for (int i = 0; i < a.length() && i < 20; i++) {
            String s = a.optString(i);
            if (!s.matches("[\\x21\\x23-\\x5b\\x5d-\\x7e]{1,100}")) continue;
            if (b.length() > 0) b.append(' ');
            b.append(s);
        }
        return b.toString();
    }

    /** Zich zelf aanmelden bij de inlogserver (RFC 7591): een openbare app zonder geheim. */
    static JSONObject aanmelding(String scope) throws Exception {
        JSONObject o = new JSONObject().put("client_name", "Tools").put("redirect_uris", new JSONArray().put(REDIRECT))
                .put("grant_types", new JSONArray().put("authorization_code").put("refresh_token"))
                .put("response_types", new JSONArray().put("code")).put("token_endpoint_auth_method", "none")
                .put("software_id", "nl.rene.tools").put("client_uri", "https://github.com/renevanes/renes-tools");
        if (scope != null && !scope.isEmpty()) o.put("scope", scope);
        return o;
    }

    static String inlogAdres(JSONObject as, String clientId, String scope, String state, String challenge, String resource) {
        String a = as.optString("authorization_endpoint");
        StringBuilder b = new StringBuilder(a).append(a.contains("?") ? '&' : '?');
        b.append("response_type=code&client_id=").append(Spotify.enc(clientId)).append("&redirect_uri=").append(Spotify.enc(REDIRECT))
                .append("&state=").append(Spotify.enc(state)).append("&code_challenge=").append(Spotify.enc(challenge))
                .append("&code_challenge_method=S256");
        if (scope != null && !scope.isEmpty()) b.append("&scope=").append(Spotify.enc(scope));
        if (resource != null && !resource.isEmpty()) b.append("&resource=").append(Spotify.enc(resource));
        return b.toString();
    }

    /** De parameters van het adres waarop de browser terugkomt (alleen /callback); null = een ander adres. */
    static JSONObject terug(String target) {
        if (target == null || !(target.equals("/callback") || target.startsWith("/callback?"))) return null;
        JSONObject o = new JSONObject();
        int q = target.indexOf('?');
        if (q < 0) return o;
        for (String p : target.substring(q + 1).split("&")) {
            int e = p.indexOf('=');
            if (e <= 0) continue;
            try { o.put(URLDecoder.decode(p.substring(0, e), "UTF-8"), URLDecoder.decode(p.substring(e + 1), "UTF-8")); } catch (Exception ignored) { }
        }
        return o;
    }

    /** De resource voor de sleutel: wat de server noemt als dat bij hetzelfde adres hoort, anders het adres zelf. */
    static String resource(String mcpUrl, JSONObject bron) {
        String r = bron == null ? "" : bron.optString("resource");
        return !r.isEmpty() && Mcp.httpsAdres(r) && Mcp.zelfdeHerkomst(r, mcpUrl) ? r : mcpUrl;
    }

    /** Hetzelfde adres, ook met of zonder schuine streep aan het eind. */
    static boolean zelfde(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.endsWith("/") ? a.substring(0, a.length() - 1) : a, y = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
        return x.equals(y);
    }

    /** Uit een antwoord met een sleutel: {access, tot, refresh}; de oude vernieuwsleutel blijft als er geen nieuwe is. */
    static JSONObject sleutels(JSONObject t, JSONObject oud, long nu) throws Exception {
        String acc = t.optString("access_token");
        if (acc.isEmpty() || acc.length() > 20_000) throw new Mcp.Fout(Taal.T("De inlogserver gaf geen sleutel"));
        long sec = t.optLong("expires_in", 3600);
        if (sec <= 0 || sec > 365L * 86400) sec = 3600;
        JSONObject o = new JSONObject().put("access", acc).put("tot", nu + sec * 1000);
        String ref = t.optString("refresh_token", oud == null ? "" : oud.optString("refresh"));
        if (!ref.isEmpty() && ref.length() <= 20_000) o.put("refresh", ref);
        return o;
    }

    // ---------- opslag ----------

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static synchronized JSONObject lees(Context c, String id) {
        String s = prefs(c).getString(id, null);
        if (s == null) return null;
        try { return new JSONObject(AppData.open(Secure.deviceKey(), s)); }
        catch (javax.crypto.AEADBadTagException | org.json.JSONException e) { prefs(c).edit().remove(id).apply(); return null; } // sleutel van de telefoon veranderd: opnieuw inloggen
        catch (Exception e) { return null; } // de sleutelopslag even niet bereikbaar: niets weggooien
    }

    static synchronized void bewaar(Context c, String id, JSONObject o) throws Exception {
        prefs(c).edit().putString(id, AppData.seal(Secure.deviceKey(), o.toString())).apply();
    }

    static synchronized void wis(Context c, String id) { prefs(c).edit().remove(id).apply(); }

    /** "oauth", "sleutel" of "" (niet ingelogd). */
    static String soort(Context c, String id, String url) {
        JSONObject o = lees(c, id);
        if (!hoortBij(o, url)) return "";
        if (!o.optString("sleutel").isEmpty()) return "sleutel";
        return !o.optString("access").isEmpty() || !o.optString("refresh").isEmpty() ? "oauth" : "";
    }

    /** Hoort de inlog bij dit adres? Een sleutel gaat nooit naar een ander adres (ook niet na een veranderd of teruggezet bestand). */
    static boolean hoortBij(JSONObject o, String url) {
        return o != null && url != null && url.equals(o.optString("url"));
    }

    static void zetSleutel(Context c, String id, String url, String sleutel) throws Exception {
        sleutel = sleutel == null ? "" : sleutel.trim();
        if (sleutel.regionMatches(true, 0, "Bearer ", 0, 7)) sleutel = sleutel.substring(7).trim();
        if (!sleutel.matches("[\\x21-\\x7e]{8,4000}")) throw new Mcp.Fout(Taal.T("Dat lijkt geen sleutel"));
        bewaar(c, id, new JSONObject().put("sleutel", sleutel).put("url", url));
    }

    /** De sleutel voor deze server op dit adres (vernieuwd als hij bijna verloopt); null = niet ingelogd. */
    static String token(Context c, String id, String url) throws Exception {
        synchronized (slot(id)) {
            JSONObject o = lees(c, id);
            if (!hoortBij(o, url)) return null;
            if (!o.optString("sleutel").isEmpty()) return o.optString("sleutel");
            if (!o.optString("access").isEmpty() && System.currentTimeMillis() < o.optLong("tot") - MARGE_MS) return o.optString("access");
            return vernieuw(c, id, o);
        }
    }

    /** Na een 401 met een sleutel: één keer vernieuwen; null = opnieuw inloggen. */
    static String naWeigering(Context c, String id, String url, String gebruikt) throws Exception {
        synchronized (slot(id)) {
            JSONObject o = lees(c, id);
            if (!hoortBij(o, url) || !o.optString("sleutel").isEmpty()) return null;
            if (!o.optString("access").isEmpty() && !o.optString("access").equals(gebruikt) && System.currentTimeMillis() < o.optLong("tot") - MARGE_MS) return o.optString("access");
            return vernieuw(c, id, o);
        }
    }

    private static String vernieuw(Context c, String id, JSONObject o) throws Exception {
        String ref = o.optString("refresh");
        JSONObject as = o.optJSONObject("as");
        if (ref.isEmpty() || as == null) { o.remove("access"); bewaar(c, id, o); return null; }
        String body = "grant_type=refresh_token&refresh_token=" + Spotify.enc(ref) + "&client_id=" + Spotify.enc(o.optString("client_id"));
        if (!o.optString("resource").isEmpty()) body += "&resource=" + Spotify.enc(o.optString("resource"));
        JSONObject t = formPost(as.optString("token_endpoint"), body, o);
        if (t.has("error")) {
            String e = t.optString("error");
            if ("invalid_grant".equals(e) || "invalid_client".equals(e) || "unauthorized_client".equals(e)) {
                o.remove("access"); o.remove("refresh"); o.remove("tot"); bewaar(c, id, o);
                App.log(c, "MCP", "vernieuwen geweigerd: opnieuw inloggen");
                return null;
            }
            throw new Mcp.Fout(Taal.T("Vernieuwen van de inlog lukt nu niet; probeer het zo opnieuw"));
        }
        JSONObject s = sleutels(t, o, System.currentTimeMillis());
        o.put("access", s.optString("access")).put("tot", s.optLong("tot"));
        if (s.has("refresh")) o.put("refresh", s.optString("refresh"));
        bewaar(c, id, o);
        return o.optString("access");
    }

    // ---------- netwerk ----------

    /** GET van JSON (alleen https, geen doorverwijzing); null = niet gevonden of geen JSON. */
    static JSONObject haalJson(String url) throws Exception {
        if (!Mcp.httpsAdres(url)) return null;
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(Mcp.VERBIND_MS); h.setReadTimeout(30_000);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("User-Agent", Mcp.UA);
            h.setRequestProperty("MCP-Protocol-Version", Mcp.PROTOCOL);
            if (h.getResponseCode() != 200) return null;
            String s = new String(SelfTest.readAll(new PodcastFeed.Limited(h.getInputStream(), MAX_META)), StandardCharsets.UTF_8).trim();
            return s.startsWith("{") ? new JSONObject(s) : null;
        } catch (java.net.UnknownHostException e) {
            throw new Mcp.Fout(Taal.T("Geen verbinding met de server (geen internet of een onbekende naam)"));
        } catch (java.io.IOException | org.json.JSONException e) {
            return null;
        } finally { h.disconnect(); }
    }

    private static JSONObject post(String url, String soort, byte[] body, String basic) throws Exception {
        if (!Mcp.httpsAdres(url)) throw new Mcp.Fout(Taal.T("De inlogserver van deze koppeling is niet veilig ingesteld (geen https)"));
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(Mcp.VERBIND_MS); h.setReadTimeout(30_000);
            h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Content-Type", soort);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("User-Agent", Mcp.UA);
            if (basic != null) h.setRequestProperty("Authorization", "Basic " + basic);
            try (OutputStream o = h.getOutputStream()) { o.write(body); }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            String s = in == null ? "" : new String(SelfTest.readAll(new PodcastFeed.Limited(in, MAX_META)), StandardCharsets.UTF_8).trim();
            try { JSONObject o = new JSONObject(s); if (code >= 400 && !o.has("error")) o.put("error", "http_" + code); return o; }
            catch (Exception e) { return new JSONObject().put("error", "http_" + code); }
        } catch (java.io.IOException e) {
            throw new Mcp.Fout(Taal.T("Geen verbinding met de inlogserver"));
        } finally { h.disconnect(); }
    }

    static JSONObject formPost(String url, String body, JSONObject client) throws Exception {
        String geheim = client.optString("client_secret"), basic = null;
        if (!geheim.isEmpty()) {
            if ("client_secret_basic".equals(client.optString("auth"))) basic = android.util.Base64.encodeToString(
                    (Spotify.enc(client.optString("client_id")) + ":" + Spotify.enc(geheim)).getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
            else body += "&client_secret=" + Spotify.enc(geheim);
        }
        return post(url, "application/x-www-form-urlencoded", body.getBytes(StandardCharsets.UTF_8), basic);
    }

    /** Zoekt uit hoe deze server inloggen wil: {as, resource, scope}. */
    static JSONObject ontdek(String mcpUrl, String wwwAuth) throws Exception {
        JSONObject bron = null;
        String meta = kopWaarde(wwwAuth, "resource_metadata");
        if (meta != null && Mcp.httpsAdres(meta)) bron = haalJson(meta);
        if (bron == null) for (String a : bronAdressen(mcpUrl)) { bron = haalJson(a); if (bron != null) break; }
        String issuer = null;
        JSONArray servers = bron == null ? null : bron.optJSONArray("authorization_servers");
        if (servers != null) for (int i = 0; i < servers.length() && issuer == null; i++) if (Mcp.httpsAdres(servers.optString(i))) issuer = servers.optString(i);
        if (issuer == null) { URI u = new URI(mcpUrl); issuer = "https://" + u.getRawAuthority(); } // oudere servers: de inlog op dezelfde plek
        JSONObject as = null;
        for (String a : serverAdressen(issuer)) {
            JSONObject x = haalJson(a);
            if (x == null) continue;
            if (!x.optString("issuer").isEmpty() && !zelfde(x.optString("issuer"), issuer)) throw new Mcp.Fout(Taal.T("De inlogserver van deze koppeling klopt niet (andere naam)"));
            as = x; break;
        }
        if (as == null) {
            if (bron != null) throw new Mcp.Fout(Taal.T("De inlogserver van deze koppeling is niet te vinden"));
            if (wwwAuth == null) throw new Mcp.Fout(Taal.T("Deze server vraagt om inloggen, maar zegt niet hoe; vul een sleutel in als je die hebt"));
            String o = issuer;
            as = new JSONObject().put("issuer", o).put("authorization_endpoint", o + "/authorize").put("token_endpoint", o + "/token").put("registration_endpoint", o + "/register");
        }
        controleer(as);
        JSONObject klein = new JSONObject().put("issuer", as.optString("issuer", issuer))
                .put("authorization_endpoint", as.optString("authorization_endpoint")).put("token_endpoint", as.optString("token_endpoint"));
        if (!as.optString("registration_endpoint").isEmpty()) klein.put("registration_endpoint", as.optString("registration_endpoint"));
        return new JSONObject().put("as", klein).put("resource", resource(mcpUrl, bron))
                .put("scope", scope(kopWaarde(wwwAuth, "scope"), bron != null ? bron : as));
    }

    /**
     * Inloggen starten (op een achtergronddraad aanroepen: zoekt op internet op hoe). Geeft het adres voor de browser;
     * klaar komt op een achtergronddraad als de browser terugkwam (of na 5 minuten, of als het afgebroken werd).
     */
    static String start(Context c, String id, String naam, String mcpUrl, String wwwAuth, Klaar klaar) throws Exception {
        final Context app = c.getApplicationContext();
        JSONObject plan = ontdek(mcpUrl, wwwAuth);
        JSONObject as = plan.getJSONObject("as");
        final String resource = plan.optString("resource"), scope = plan.optString("scope");
        JSONObject oud = lees(app, id);
        JSONObject client = new JSONObject();
        if (hoortBij(oud, mcpUrl) && oud.optJSONObject("as") != null && zelfde(oud.getJSONObject("as").optString("issuer"), as.optString("issuer"))
                && REDIRECT.equals(oud.optString("redirect")) && !oud.optString("client_id").isEmpty()) {
            for (String k : new String[]{"client_id", "client_secret", "auth"}) if (oud.has(k)) client.put(k, oud.optString(k));
        } else {
            String reg = as.optString("registration_endpoint");
            if (reg.isEmpty()) throw new Mcp.Fout(Taal.T("Deze inlogserver laat Tools zich niet zelf aanmelden; vul een sleutel in als je die hebt"));
            JSONObject r = post(reg, "application/json", aanmelding(scope).toString().getBytes(StandardCharsets.UTF_8), null);
            if (r.has("error") || r.optString("client_id").isEmpty()) throw new Mcp.Fout(Taal.T("Aanmelden bij de inlogserver lukt niet"));
            client.put("client_id", r.optString("client_id"));
            if (!r.optString("client_secret").isEmpty()) client.put("client_secret", r.optString("client_secret")).put("auth", r.optString("token_endpoint_auth_method"));
        }
        Wacht vorige = wachten;
        if (vorige != null) {
            vorige.stil = id.equals(vorige.id); // dezelfde koppeling: deze nieuwe poging meldt zich; een andere hoort dat hij afgebroken is
            wachten = null;
            try { vorige.ss.close(); } catch (Exception ignored) { }
        }
        final ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        try { ss.bind(new java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 4); } // alleen de telefoon zelf
        catch (Exception e) { try { ss.close(); } catch (Exception ignored) { } throw new Mcp.Fout(Taal.T("Inloggen kan nu niet (de poort is bezet); probeer het zo opnieuw")); }
        final Wacht w = new Wacht(ss, id);
        final long tot = System.currentTimeMillis() + LOGIN_MS;
        wachten = w;
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        final String verifier = Spotify.randomString(rnd, 64), state = Spotify.randomString(rnd, 32);
        byte[] dig = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        String challenge = android.util.Base64.encodeToString(dig, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
        final JSONObject asF = as, clientF = client;
        final String naamH = Spotify.esc(naam);
        new Thread(App.veilig(() -> {
            String fout = null;
            boolean stil = false;
            Socket browser = null;
            try {
                String code = null;
                while (code == null) {
                    long rest = tot - System.currentTimeMillis();
                    if (rest <= 0) throw new Mcp.Fout(Taal.T("Geen antwoord binnen 5 minuten; probeer opnieuw"));
                    Socket s;
                    try { ss.setSoTimeout((int) Math.max(1, rest)); s = ss.accept(); }
                    catch (java.net.SocketTimeoutException e) { throw new Mcp.Fout(Taal.T("Geen antwoord binnen 5 minuten; probeer opnieuw")); }
                    catch (java.net.SocketException e) { stil = w.stil; throw new Mcp.Fout(Taal.T("Inloggen afgebroken")); }
                    boolean houd = false;
                    try {
                        JSONObject q = terug(Spotify.readRequest(new Termijn(s, Math.min(PER_VERBINDING_MS, rest))));
                        if (q == null) { Spotify.reply(s, 404, Taal.t(app, "Niet gevonden")); continue; }
                        if (!state.equals(q.optString("state"))) { Spotify.reply(s, 400, Taal.t(app, "Deze aanvraag hoort niet bij Tools. Probeer opnieuw vanuit de app.")); continue; }
                        if (q.has("error")) {
                            Spotify.reply(s, 200, Taal.t(app, "Niet ingelogd. Je kunt dit tabblad sluiten en terug naar Tools."));
                            throw new Mcp.Fout("access_denied".equals(q.optString("error")) ? Taal.T("Je hebt het inloggen geweigerd") : Taal.T("De inlogserver weigert het inloggen"));
                        }
                        if (q.optString("code").isEmpty()) { Spotify.reply(s, 400, Taal.t(app, "Geen code ontvangen")); continue; }
                        code = q.optString("code");
                        houd = true;
                        browser = s;
                    } catch (java.io.IOException e) {
                        // een verbinding die niets stuurt: verder wachten
                    } finally { if (!houd) try { s.close(); } catch (Exception ignored) { } }
                }
                String body = "grant_type=authorization_code&code=" + Spotify.enc(code) + "&redirect_uri=" + Spotify.enc(REDIRECT)
                        + "&client_id=" + Spotify.enc(clientF.optString("client_id")) + "&code_verifier=" + Spotify.enc(verifier);
                if (!resource.isEmpty()) body += "&resource=" + Spotify.enc(resource);
                JSONObject t = formPost(asF.optString("token_endpoint"), body, clientF);
                if (t.has("error")) throw new Mcp.Fout(Taal.T("De inlogserver gaf geen sleutel"));
                JSONObject o = sleutels(t, null, System.currentTimeMillis());
                for (String k : new String[]{"client_id", "client_secret", "auth"}) if (clientF.has(k)) o.put(k, clientF.optString(k));
                o.put("as", asF).put("resource", resource).put("scope", scope).put("redirect", REDIRECT).put("url", mcpUrl);
                bewaar(app, id, o);
                Spotify.reply(browser, 200, Taal.t(app, "✓ Ingelogd bij {naam}. Je kunt dit tabblad sluiten en terug naar Tools.", "naam", naamH));
                App.log(app, "MCP", "ingelogd");
            } catch (Mcp.Fout e) {
                fout = e.getMessage();
                if (browser != null) Spotify.reply(browser, 200, Taal.t(app, "Niet ingelogd. Probeer het opnieuw vanuit Tools."));
            } catch (Exception e) {
                fout = Taal.T("Inloggen lukt niet");
                if (browser != null) Spotify.reply(browser, 200, Taal.t(app, "Niet ingelogd. Probeer het opnieuw vanuit Tools."));
            } finally {
                if (browser != null) try { browser.close(); } catch (Exception ignored) { }
                try { ss.close(); } catch (Exception ignored) { }
                if (wachten == w) wachten = null;
            }
            if (w.stil) stil = true;
            if (fout != null && !stil) App.log(app, "MCP", "inloggen mislukt");
            if (!stil) klaar.klaar(fout);
        }), "mcp-inlog").start();
        return inlogAdres(as, client.optString("client_id"), scope, state, challenge, resource);
    }

    /** Wachten op de browser afbreken (alleen voor deze koppeling; null = wat er ook wacht), zonder melding. */
    static void stop(String id) {
        Wacht w = wachten;
        if (w == null || id != null && !id.equals(w.id)) return;
        w.stil = true;
        wachten = null;
        try { w.ss.close(); } catch (Exception ignored) { }
    }
}
