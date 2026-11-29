package nl.rene.tools;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Het echte adres van een aflevering, vooraf opgezocht. Veel podcasts lopen via één of meer tellers (doorverwijzingen)
 * voordat het bestand komt. Android doet die hele keten bij elke sprong of herverbinding opnieuw; dat kost seconden en
 * geeft het "hangen" na terugspoelen. Daarom één keer opzoeken en daarna rechtstreeks.
 *
 * Grenzen: alles samen hooguit WAIT_MS (anders het gewone adres, zodat starten nooit lang wacht); lukt het niet, dan
 * wordt ook dat even onthouden (niet bij elke herverbinding opnieuw wachten). Het verzoek is een gewone GET zonder
 * Range-kop (de tellers van makers zien een gewone luisterbeurt); na de kopregels wordt de verbinding verbroken.
 * Ondertekende adressen (met een vervaltijd) worden maar kort bewaard. Bij een fout gaat het opnieuw via het gewone
 * adres (forget).
 *
 * Een gevonden adres zonder vervaltijd blijft KEEP_OK_MS bruikbaar en staat ook in een klein bestand in de cache van de
 * app (bewaarIn): verder luisteren, ook de volgende dag of na het herstarten van de app, start dan zonder eerst de
 * doorverwijzingen te volgen. Klopt het adres niet meer, dan meldt de speler een fout en gaat het via forget opnieuw.
 */
final class PodcastUrl {
    private PodcastUrl() { }

    /** Niet gelukt (dan het gewone adres): kort onthouden. Gelukt: lang, behalve een ondertekend adres. */
    static final long KEEP_MS = 20 * 60_000L, KEEP_OK_MS = 7 * 24 * 60 * 60_000L, KEEP_SIGNED_MS = 2 * 60_000L, WAIT_MS = 4000;
    static final int MAX = 60;
    private static final int HOPS = 8;
    private static final ConcurrentHashMap<String, String[]> CACHE = new ConcurrentHashMap<>();

    static boolean web(String u) { return u != null && (u.startsWith("https://") || u.startsWith("http://")); }

    /** Lijkt het eindadres een ondertekend adres met een vervaltijd (CDN-tokens)? Dan maar kort bewaren. */
    static boolean signed(String u) {
        String q = u == null ? "" : u.toLowerCase(java.util.Locale.ROOT);
        int at = q.indexOf('?');
        if (at < 0) return false;
        q = q.substring(at);
        return q.contains("expires=") || q.contains("x-amz-") || q.contains("signature=") || q.contains("token=") || q.contains("policy=") || q.contains("hdnts=");
    }

    /** Het adres om af te spelen: opgezocht (bewaard) of, als dat niet lukt, het gewone. Niet op de hoofdthread aanroepen. */
    static String resolve(String url) {
        if (!web(url)) return url;
        laad();
        String c = cached(url);
        if (c != null) return c;
        long now = System.currentTimeMillis();
        String fin = follow(url, Radio.UA, now + WAIT_MS);
        String use = fin == null ? url : fin; // niet gelukt: het gewone adres, en dat ook onthouden
        zet(url, use, fin != null, now);
        return use;
    }

    /** Onthouden; een gelukt adres zonder vervaltijd ook in het bestand. */
    static void zet(String url, String use, boolean gelukt, long now) {
        if (CACHE.size() >= MAX) ruim(now);
        boolean lang = gelukt && !signed(use);
        CACHE.put(url, new String[]{use, String.valueOf(now + (lang ? KEEP_OK_MS : gelukt ? KEEP_SIGNED_MS : KEEP_MS)), lang ? "1" : "0"});
        if (lang) schrijfLater();
    }

    /** Vol: eerst wat verlopen is weg, anders alles (het bestand volgt bij de volgende keer bewaren). */
    private static void ruim(long now) {
        for (java.util.Iterator<java.util.Map.Entry<String, String[]>> it = CACHE.entrySet().iterator(); it.hasNext(); ) if (now >= Long.parseLong(it.next().getValue()[1])) it.remove();
        // Nog vol: wat het eerst verloopt eruit, tot er weer ruimte is
        while (CACHE.size() >= MAX) {
            String oudste = null; long t = Long.MAX_VALUE;
            for (java.util.Map.Entry<String, String[]> e : CACHE.entrySet()) { long x = Long.parseLong(e.getValue()[1]); if (x < t) { t = x; oudste = e.getKey(); } }
            if (oudste == null) break;
            CACHE.remove(oudste);
        }
    }

    // ---------- bewaren over het herstarten van de app heen ----------

    private static volatile java.io.File bestand;
    private static volatile java.util.concurrent.Executor achtergrond;
    private static boolean geladen;

    /** Waar de gevonden adressen bewaard worden (een bestand in de cache van de app) en op welke draad; daarna laad(). */
    static void bewaarIn(java.io.File f, java.util.concurrent.Executor ex) {
        synchronized (PodcastUrl.class) { achtergrond = ex; if (f != null && f.equals(bestand)) return; bestand = f; geladen = false; } // dezelfde plek (de dienst start opnieuw): niet opnieuw inlezen
    }

    /** Het bestand inlezen (één keer; niet op de hoofdthread). Wat intussen al opgezocht is, gaat voor. */
    static synchronized void laad() {
        if (geladen || bestand == null) return;
        geladen = true;
        try {
            if (!bestand.isFile() || bestand.length() > 200_000) return;
            byte[] b = new byte[(int) bestand.length()];
            try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(bestand))) { in.readFully(b); }
            uitJson(new String(b, "UTF-8"), System.currentTimeMillis());
        } catch (Throwable ignored) { }
    }

    /** {"adres": ["eindadres", verloopt]}: alleen wat lang bruikbaar is. */
    static String naarJson(long now) {
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            for (java.util.Map.Entry<String, String[]> e : CACHE.entrySet()) {
                String[] v = e.getValue();
                if (v.length > 2 && "1".equals(v[2]) && now < Long.parseLong(v[1])) o.put(e.getKey(), new org.json.JSONArray().put(v[0]).put(Long.parseLong(v[1])));
            }
        } catch (Exception ignored) { }
        return o.toString();
    }

    /** Inlezen wat nog geldig is (alleen http(s), niet langer dan KEEP_OK_MS vooruit); bestaande regels blijven. */
    static void uitJson(String json, long now) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            for (java.util.Iterator<String> it = o.keys(); it.hasNext() && CACHE.size() < MAX; ) {
                String k = it.next(); org.json.JSONArray a = o.optJSONArray(k);
                if (a == null || !web(k) || !web(a.optString(0)) || signed(a.optString(0))) continue;
                long tot = a.optLong(1);
                if (tot <= now || tot > now + KEEP_OK_MS) continue;
                CACHE.putIfAbsent(k, new String[]{a.optString(0), String.valueOf(tot), "1"});
            }
        } catch (Exception ignored) { }
    }

    private static void schrijfLater() {
        java.util.concurrent.Executor ex = achtergrond;
        if (bestand == null) return;
        if (ex == null) schrijf(); else try { ex.execute(PodcastUrl::schrijf); } catch (Throwable ignored) { }
    }

    private static synchronized void schrijf() {
        java.io.File f = bestand;
        if (f == null || !geladen) return; // nog niet ingelezen: niets overschrijven
        try {
            java.io.File t = new java.io.File(f.getPath() + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(t)) { out.write(naarJson(System.currentTimeMillis()).getBytes("UTF-8")); }
            if (!t.renameTo(f)) t.delete();
        } catch (Throwable ignored) { }
    }

    /** Wat al bekend is (ook "gewoon het gewone adres"), of null als het nog opgezocht moet worden. */
    static String cached(String url) {
        String[] c = url == null ? null : CACHE.get(url);
        return c != null && System.currentTimeMillis() < Long.parseLong(c[1]) ? c[0] : null;
    }

    static void forget(String url) { if (url == null) return; String[] v = CACHE.remove(url); if (v != null && v.length > 2 && "1".equals(v[2])) schrijfLater(); }

    /**
     * Volgt de doorverwijzingen (ook http ↔ https) tot het bestand, hooguit HOPS stappen en tot deadline (ms sinds
     * 1970). null = lukt niet (fout, te veel stappen, te laat, geen http(s)).
     */
    static String follow(String url, String ua, long deadline) {
        String u = url;
        try {
            for (int hop = 0; hop < HOPS; hop++) {
                if (!web(u)) return null;
                int left = (int) Math.min(Integer.MAX_VALUE, deadline - System.currentTimeMillis());
                if (left < 200) return null;
                HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
                try {
                    h.setInstanceFollowRedirects(false);
                    h.setConnectTimeout(left);
                    h.setReadTimeout(left);
                    if (ua != null) h.setRequestProperty("User-Agent", ua);
                    int code = h.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = h.getHeaderField("Location");
                        if (loc == null) return null;
                        u = new URL(new URL(u), loc).toString();
                        continue;
                    }
                    return code == 200 || code == 206 ? u : null;
                } finally { h.disconnect(); }
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
