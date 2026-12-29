package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * De koppeling met Rene's eigen Eigen Cloud (zelfde API als de webmail), gedeeld door Facturen (mail) en Veilig delen in de
 * wachtwoordkluis. Eén koppeling: wie hem op de ene plek invult, heeft hem ook op de andere. De gegevens staan bij die van
 * Facturen, waar de koppeling begon; het wachtwoord gaat (versleuteld) niet mee in een back-up, dus na terugzetten koppel je opnieuw.
 */
final class CloudKoppeling implements AutoCloseable {
    /** De cloud antwoordt met een fout; de tekst is de uitleg van de cloud zelf. Code 0: hij is op dit adres niet te vinden. */
    static final class Fout extends Exception {
        final int code;
        Fout(int code, String tekst) { super(tekst); this.code = code; }
    }

    final String url;
    /** Bij welk account op welke cloud dit is, om later te zien of er intussen een ander gekoppeld is. */
    final String bij;
    private String token;
    CloudKoppeling(String url, String gebruiker) { this.url = url.replaceAll("/+$", ""); bij = this.url + " " + gebruiker; }

    /** Het account dat nu gekoppeld is, als {@link #bij}. */
    static String bij(Context c) { return prefs(c).getString("ecUrl", "").replaceAll("/+$", "") + " " + prefs(c).getString("ecGebruiker", ""); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("facturen", Context.MODE_PRIVATE); }
    private static SharedPreferences geheim(Context c) { return c.getSharedPreferences("facturen_geheim", Context.MODE_PRIVATE); }

    static boolean gekoppeld(Context c) {
        return !prefs(c).getString("ecUrl", "").isEmpty() && !prefs(c).getString("ecGebruiker", "").isEmpty() && geheim(c).contains("ec");
    }

    /** Zuiver: mag dit het adres van een cloud zijn? */
    static boolean goedAdres(String url) { return url.matches("(?i)https://[^\\s/?#@]+(/[^\\s?#]*)?"); }

    static void bewaar(Context c, String url, String gebruiker, String wachtwoord) throws Exception {
        String dicht = AppData.seal(Secure.deviceKey(), wachtwoord);
        prefs(c).edit().putString("ecUrl", url).putString("ecGebruiker", gebruiker).apply();
        geheim(c).edit().putString("ec", dicht).apply();
    }

    static CloudKoppeling open(Context c) throws Exception {
        String s = geheim(c).getString("ec", null), pw = null;
        try { if (s != null) pw = AppData.open(Secure.deviceKey(), s); } catch (Exception ignored) { } // na terugzetten op een andere telefoon
        if (!gekoppeld(c) || pw == null) throw new Fout(401, "Koppel eerst Eigen Cloud (bovenaan in Facturen)");
        return login(prefs(c).getString("ecUrl", ""), prefs(c).getString("ecGebruiker", ""), pw);
    }

    static CloudKoppeling login(String url, String gebruiker, String wachtwoord) throws Exception {
        CloudKoppeling ec = new CloudKoppeling(url, gebruiker);
        JSONObject r = ec.vraag("POST", "/api/login", new JSONObject().put("user", gebruiker).put("password", wachtwoord), null);
        ec.token = r.optString("token", "");
        if (ec.token.isEmpty()) { ec.token = null; throw new Fout(401, "Eigen Cloud gaf geen toegang"); }
        return ec;
    }

    JSONObject vraag(String methode, String pad, Object body, String idem) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url + pad).openConnection();
        try {
            h.setConnectTimeout(20_000); h.setReadTimeout(60_000); h.setRequestMethod(methode);
            h.setInstanceFollowRedirects(false);
            h.setRequestProperty("Accept", "application/json");
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (idem != null) h.setRequestProperty("Idempotency-Key", idem);
            if (body != null) {
                byte[] b = body.toString().getBytes(StandardCharsets.UTF_8);
                h.setDoOutput(true); h.setRequestProperty("Content-Type", "application/json"); h.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = h.getOutputStream()) { o.write(b); }
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            String t = in == null ? "" : new String(Begrensd.lees(in, 5_000_000), StandardCharsets.UTF_8);
            if (code >= 300 && code < 400) throw new Fout(0, "Eigen Cloud stuurt door naar een ander adres: controleer het adres");
            Object v;
            try { v = t.trim().isEmpty() ? new JSONObject() : new org.json.JSONTokener(t).nextValue(); }
            catch (org.json.JSONException e) { if (code < 400) throw e; v = null; } // een foutpagina die geen JSON is
            if (code >= 400) {
                String fout = v instanceof JSONObject ? ((JSONObject) v).optString("error", "") : "";
                throw new Fout(code, fout.isEmpty() ? "Eigen Cloud antwoordt met fout " + code : fout);
            }
            return v instanceof JSONObject ? (JSONObject) v : new JSONObject().put("lijst", v);
        } finally { h.disconnect(); }
    }

    @Override public void close() {
        if (token == null) return;
        try { vraag("POST", "/api/logout", null, null); } catch (Exception ignored) { }
        token = null;
    }
}
