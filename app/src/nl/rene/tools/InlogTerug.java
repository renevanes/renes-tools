package nl.rene.tools;

import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * De terugkeer na inloggen in de browser (OAuth met PKCE), voor elke module die ergens koppelt (Spotify, Google,
 * MCP-servers): een server op 127.0.0.1 die wacht tot de browser terugkomt op /callback, met de state als controle
 * en één eindtijd voor het geheel. Zuiver deel getest in InlogTerugTest en McpTest.
 */
final class InlogTerug {
    private InlogTerug() { }

    /** Hoe lang één verbinding met de terugkeer mag duren (de browser stuurt meteen alles), en het geheel. */
    static final long PER_VERBINDING_MS = 5_000, WACHT_MS = 300_000;

    /** Inloggen stopt zonder browserverbinding (verlopen of opnieuw gestart). */
    static final class LoginEnd extends Exception { LoginEnd(String m) { super(m); } }

    /** Klaar met koppelen: een fout, of de naam van het account (beide null = stil afgebroken). */
    interface Done { void done(String error, String name); }

    /** Leest van een socket met één eindtijd voor de hele vraag, niet per gelezen byte. */
    static final class Termijn extends InputStream {
        private final Socket s;
        private final InputStream in;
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

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static String randomString(java.security.SecureRandom r, int n) {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
        StringBuilder b = new StringBuilder(n);
        for (int i = 0; i < n; i++) b.append(a.charAt(r.nextInt(a.length())));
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

    /** Wacht op de browser die terugkomt op /callback; geeft {code, socket} (het antwoord volgt na het inwisselen). */
    static Object[] wacht(ServerSocket ss, String state, String dienst) throws Exception {
        return wacht(ss, state, System.currentTimeMillis() + WACHT_MS, dienst);
    }

    /** Zoals hierboven, met één eindtijd voor het geheel: een verbinding die niets of heel traag stuurt houdt het niet op. */
    static Object[] wacht(ServerSocket ss, String state, long tot, String dienst) throws Exception {
        while (true) {
            long rest = tot - System.currentTimeMillis();
            if (rest <= 0) throw new java.net.SocketTimeoutException("termijn");
            ss.setSoTimeout((int) Math.max(1, Math.min(Integer.MAX_VALUE, rest)));
            Socket s = ss.accept();
            boolean keep = false;
            try {
                long over = Math.max(1, Math.min(PER_VERBINDING_MS, tot - System.currentTimeMillis()));
                JSONObject q = terug(readRequest(new Termijn(s, over)));
                if (q == null) { reply(s, 404, "Niet gevonden"); continue; }
                if (!state.equals(q.optString("state", null))) { reply(s, 400, "Deze aanvraag hoort niet bij Tools. Probeer opnieuw vanuit de app."); continue; }
                String err = q.optString("error", null);
                if (err != null) {
                    reply(s, 200, "Niet gekoppeld (" + esc(err) + "). Je kunt dit tabblad sluiten en terug naar Tools.");
                    throw new Exception("access_denied".equals(err) ? "Je hebt het koppelen geweigerd" : dienst + ": " + err);
                }
                String code = q.optString("code", null);
                if (code == null) { reply(s, 400, "Geen code ontvangen"); continue; }
                keep = true;
                return new Object[]{code, s};
            } catch (java.io.IOException e) {
                // Een verbinding die niets (op tijd) stuurt (bijv. het browser-voorwerk): negeren en verder wachten
            } finally { if (!keep) try { s.close(); } catch (Exception ignored) { } }
        }
    }

    /** Leest de verzoekregel en de koppen (tot de lege regel, hooguit 16 kB); geeft het pad of null. */
    static String readRequest(InputStream in) throws java.io.IOException {
        StringBuilder line = new StringBuilder();
        String first = null;
        int ch, total = 0;
        while ((ch = in.read()) != -1 && total++ < 16_384) {
            if (ch == '\n') {
                String l = line.toString().trim();
                if (first == null) first = l; else if (l.isEmpty()) break;
                line.setLength(0);
            } else line.append((char) ch);
        }
        if (first == null) return null;
        String[] parts = first.split(" ");
        return parts.length >= 2 && "GET".equals(parts[0]) ? parts[1] : null;
    }

    /** Een kleine pagina voor de browser (text mag HTML zijn: alles van buiten eerst door esc). */
    static void reply(Socket s, int code, String text) {
        try {
            String html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><title>Tools</title>"
                    + "<body style='font-family:sans-serif;padding:28px;font-size:18px;line-height:1.5'><h2>Tools</h2><p>" + text + "</p></body>";
            byte[] b = html.getBytes(StandardCharsets.UTF_8);
            OutputStream o = s.getOutputStream();
            o.write(("HTTP/1.1 " + code + " OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length
                    + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            o.write(b);
            o.flush();
        } catch (Exception ignored) { }
    }
}
