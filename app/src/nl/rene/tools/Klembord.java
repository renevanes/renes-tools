package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Klembord delen (zuiver deel, getest in KlembordTest): het koppelen uit de QR-code van de pagina
 * (docs/klembord/, renevanes.github.io/renes-tools/klembord/), versleutelen met AES-256-GCM, de stukken die over de
 * doorgeefdienst (ntfy.sh) of de rechtstreekse verbinding (WebRTC) gaan en het weer in elkaar zetten.
 *
 * Koppelen: de pagina maakt een sleutel van 32 bytes en zet hem in de QR-code, na het hekje van het adres:
 *   #1n~&lt;sleutel&gt;[~&lt;server&gt;]                                   via een ntfy-server (zonder: ntfy.sh)
 *   #1d~&lt;sleutel&gt;~&lt;ufrag&gt;~&lt;pwd&gt;~&lt;vingerafdruk&gt;~&lt;kandidaat&gt;…      rechtstreeks (WebRTC-aanbod)
 * De sleutel staat nergens anders en is weg als de sessie stopt. Het onderwerp bij de dienst volgt uit de sleutel
 * (onderwerp), dus de dienst ziet alleen versleutelde stukken op een onraadbaar onderwerp.
 * Een stuk: rk1.&lt;id&gt;.&lt;i&gt;.&lt;n&gt;.&lt;deel van base64url(nonce ‖ versleuteld)&gt;. De pagina doet precies hetzelfde.
 */
final class Klembord {
    private Klembord() { }

    static final String PAGINA = "https://renevanes.github.io/renes-tools/klembord/";
    static final String DIENST = "ntfy.sh";
    static final String AAD = "rt-klembord-1";
    /** Hooguit zoveel tekens per bericht (een sleutelpaar past ruim). */
    static final int MAX_TEKST = 20_000;
    /** Tekens per stuk: ntfy neemt standaard tot 4096 bytes als bericht. */
    static final int STUK = 3000;
    static final int MAX_STUKKEN = 40;
    /** Hooguit zoveel berichten tegelijk half binnen, en zo lang wachten op de rest. */
    static final int MAX_OPEN = 8;
    static final long OPEN_MS = 120_000;
    static final int MAX_KANDIDATEN = 8;

    static final Pattern B64URL = Pattern.compile("[A-Za-z0-9_-]+");
    static final Pattern ICE = Pattern.compile("[A-Za-z0-9+/]{4,256}");
    /** Een andere ntfy-server die de pagina koos: alleen een naam met eventueel een poort, altijd via https. Gelijk aan
     *  DIENST_RE op de pagina. Wie de QR-code maakt kent de sleutel al, dus een server kiezen geeft geen extra toegang. */
    static final Pattern DIENST_RE = Pattern.compile("(?=.{4,100}$)[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*\\.[a-z]([a-z0-9-]{0,61}[a-z0-9])?(:[0-9]{1,5})?");
    static final Pattern ADRES = Pattern.compile("[0-9a-fA-F:.]{2,45}|[0-9a-f-]{8,64}\\.local");

    static final class Fout extends Exception { Fout(String r) { super(r); } }

    /** Wat de QR-code zegt. */
    static final class Koppel {
        String modus;      // n = via de dienst, d = rechtstreeks
        byte[] sleutel;
        String dienst = DIENST; // ntfy.sh, of de server uit de QR-code (DIENST_RE)
        JSONObject aanbod; // bij d: {ufrag, pwd, fp, kandidaten: [{t, a, p}]}
    }

    /** De link van de pagina die een andere app (de gewone camera) aan Tools gaf: null = niet de pagina, "" = de pagina
     *  zonder code (alleen het scherm openen), anders het hele adres met de code (Tools leest het pas na een tik van Rene).
     *  Met of zonder schuine streep aan het eind, of index.html; nooit een ander adres. Een ~ als %7E telt ook. */
    static String linkCode(String adres) {
        if (adres == null) return null;
        String s = adres.trim();
        if (s.length() > 2000) return null;
        int h = s.indexOf('#');
        String voor = h < 0 ? s : s.substring(0, h), na = h < 0 ? "" : s.substring(h + 1).replace("%7E", "~").replace("%7e", "~");
        int q = voor.indexOf('?');
        if (q >= 0) voor = voor.substring(0, q);
        String pagina = PAGINA.substring(0, PAGINA.length() - 1); // zonder de laatste /
        if (!voor.equals(PAGINA) && !voor.equals(pagina) && !voor.equals(PAGINA + "index.html")) return null;
        if (!na.matches("\\d+[nd]~\\S*")) return ""; // de rest controleert lees() bij Verbinden
        return PAGINA + "#" + na;
    }

    /** Leest de tekst van de QR-code: alleen een adres van de eigen pagina ({@link #PAGINA}#…), zodat een nagemaakte pagina
     *  niet als de echte geldt. Fout: geen-code, andere-pagina, versie of ongeldig. */
    static Koppel lees(String tekst) throws Fout {
        if (tekst == null) throw new Fout("geen-code");
        String s = tekst.trim();
        if (s.length() > 2000) throw new Fout("ongeldig");
        int h = s.indexOf('#');
        if (h < 0) throw new Fout("geen-code");
        String voor = s.substring(0, h), na = s.substring(h + 1);
        boolean onze = na.matches("\\d+[nd]~.*");
        if (!onze) throw new Fout("geen-code");
        if (!voor.equals(PAGINA)) throw new Fout("andere-pagina");
        s = na;
        if (!s.startsWith("1n~") && !s.startsWith("1d~")) throw new Fout("versie");
        String[] d = s.split("~", -1);
        Koppel k = new Koppel();
        k.modus = d[0].substring(1);
        k.sleutel = b64(d.length > 1 ? d[1] : "");
        if (k.sleutel == null || k.sleutel.length != 32) throw new Fout("ongeldig");
        if ("n".equals(k.modus)) {
            if (d.length == 3) {
                if (!DIENST_RE.matcher(d[2]).matches()) throw new Fout("ongeldig");
                int c = d[2].lastIndexOf(':');
                if (c > 0) { int p = Integer.parseInt(d[2].substring(c + 1)); if (p < 1 || p > 65535) throw new Fout("ongeldig"); }
                k.dienst = d[2];
            } else if (d.length != 2) throw new Fout("ongeldig");
            return k;
        }
        if (d.length < 6 || d.length > 5 + MAX_KANDIDATEN) throw new Fout("ongeldig");
        byte[] fp = b64(d[4]);
        if (!ICE.matcher(d[2]).matches() || !ICE.matcher(d[3]).matches() || fp == null || fp.length != 32) throw new Fout("ongeldig");
        try {
            JSONArray ks = new JSONArray();
            for (int i = 5; i < d.length; i++) {
                String[] c = d[i].split(",", -1);
                if (c.length != 3 || !("h".equals(c[0]) || "s".equals(c[0])) || !ADRES.matcher(c[1]).matches() || !c[2].matches("\\d{1,5}"))
                    throw new Fout("ongeldig");
                int p = Integer.parseInt(c[2]);
                if (p < 1 || p > 65535) throw new Fout("ongeldig");
                ks.put(new JSONObject().put("t", c[0]).put("a", c[1]).put("p", p));
            }
            k.aanbod = new JSONObject().put("ufrag", d[2]).put("pwd", d[3]).put("fp", d[4]).put("kandidaten", ks);
        } catch (Fout f) { throw f; } catch (Exception e) { throw new Fout("ongeldig"); }
        return k;
    }

    /** Het onderwerp bij de doorgeefdienst: 24 tekens uit SHA-256 van de sleutel. */
    static String onderwerp(byte[] sleutel) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(("rt-klembord:" + b64(sleutel)).getBytes(StandardCharsets.US_ASCII));
            byte[] h = md.digest();
            byte[] k = new byte[18];
            System.arraycopy(h, 0, k, 0, 18);
            return b64(k);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Vier cijfers die beide kanten tonen: zelfde code = zelfde sleutel. */
    static String controle(byte[] sleutel) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(("rt-klembord-controle:" + b64(sleutel)).getBytes(StandardCharsets.US_ASCII));
            byte[] h = md.digest();
            int v = ((h[0] & 0xff) << 8 | (h[1] & 0xff)) % 10000;
            return String.format(java.util.Locale.ROOT, "%04d", v);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Het id uit een stuk (rk1.<id>.…), of null. */
    static String stukId(String stuk) {
        if (stuk == null || !stuk.startsWith("rk1.")) return null;
        int e = stuk.indexOf('.', 4);
        return e < 0 ? null : stuk.substring(4, e);
    }

    private static final SecureRandom RND = new SecureRandom();

    static String nieuwId() { byte[] b = new byte[9]; RND.nextBytes(b); return b64(b); }

    static String versleutel(byte[] sleutel, String tekst) throws Exception {
        byte[] n = new byte[12]; RND.nextBytes(n);
        return versleutel(sleutel, n, tekst);
    }

    static String versleutel(byte[] sleutel, byte[] nonce, String tekst) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(sleutel, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(AAD.getBytes(StandardCharsets.US_ASCII));
        byte[] ct = c.doFinal(tekst.getBytes(StandardCharsets.UTF_8));
        byte[] uit = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, uit, 0, 12);
        System.arraycopy(ct, 0, uit, 12, ct.length);
        return b64(uit);
    }

    /** Null als het niet met deze sleutel versleuteld is of veranderd is onderweg. */
    static String ontsleutel(byte[] sleutel, String data) {
        try {
            byte[] b = b64(data);
            if (b == null || b.length < 12 + 16) return null;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sleutel, "AES"), new GCMParameterSpec(128, b, 0, 12));
            c.updateAAD(AAD.getBytes(StandardCharsets.US_ASCII));
            return new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    /** Een bericht (envelop) als stukken. */
    static List<String> stukken(String id, String data) {
        List<String> uit = new ArrayList<>();
        int n = Math.max(1, (data.length() + STUK - 1) / STUK);
        for (int i = 0; i < n; i++) uit.add("rk1." + id + "." + i + "." + n + "." + data.substring(i * STUK, Math.min(data.length(), (i + 1) * STUK)));
        return uit;
    }

    /** Speling voor een klok die op het andere apparaat afwijkt (ruim: een te strenge grens zou elke tekst weggooien). */
    static final long SPELING_MS = 15 * 60_000L;

    /** Een tekst van vóór het begin van deze sessie (min de speling) telt niet: een oud bericht met dezelfde sleutel. */
    static boolean teOud(long t, long begin) { return t <= 0 || t < begin - SPELING_MS; }

    /** De envelop: {v, van, soort (tekst/hallo/ontvangen/weg), id, tekst, gevoelig, ref, antwoord, t}. */
    static JSONObject envelop(String van, String soort, String id) throws Exception {
        return new JSONObject().put("v", 1).put("van", van).put("soort", soort).put("id", id).put("t", System.currentTimeMillis());
    }

    /** Zet stukken weer in elkaar (in volgorde van binnenkomst); geeft de hele versleutelde tekst als een bericht af is. */
    static final class Samensteller {
        private static final class Open { String[] delen; int binnen; long sinds; }
        private final Map<String, Open> open = new LinkedHashMap<>();
        private final java.util.Set<String> klaar = new java.util.LinkedHashSet<>();

        /** De hele tekst, of null (nog niet compleet, al gezien of geen geldig stuk). */
        synchronized String erbij(String stuk, long nu) {
            if (stuk == null || stuk.length() > STUK + 64 || !stuk.startsWith("rk1.")) return null;
            String[] d = stuk.split("\\.", -1);
            if (d.length != 5 || !B64URL.matcher(d[1]).matches() || d[1].length() > 24 || !d[2].matches("\\d{1,2}") || !d[3].matches("\\d{1,2}")) return null;
            int i = Integer.parseInt(d[2]), n = Integer.parseInt(d[3]);
            if (n < 1 || n > MAX_STUKKEN || i >= n || (!d[4].isEmpty() && !B64URL.matcher(d[4]).matches())) return null;
            String id = d[1];
            if (klaar.contains(id)) return null;
            for (Iterator<Map.Entry<String, Open>> it = open.entrySet().iterator(); it.hasNext(); )
                if (nu - it.next().getValue().sinds > OPEN_MS) it.remove();
            Open o = open.get(id);
            if (o == null) {
                if (open.size() >= MAX_OPEN) { Iterator<String> it = open.keySet().iterator(); it.next(); it.remove(); }
                o = new Open(); o.delen = new String[n]; o.sinds = nu; open.put(id, o);
            }
            if (o.delen.length != n || o.delen[i] != null) return null;
            o.delen[i] = d[4]; o.binnen++;
            if (o.binnen < n) return null;
            open.remove(id);
            klaar.add(id);
            if (klaar.size() > 2000) { Iterator<String> it = klaar.iterator(); it.next(); it.remove(); }
            StringBuilder sb = new StringBuilder();
            for (String x : o.delen) sb.append(x);
            return sb.toString();
        }
    }

    // ----- base64url zonder java.util.Base64 (minSdk 24) en zonder android.util (zuiver, voor de tests) -----
    private static final char[] T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();

    static String b64(byte[] b) {
        StringBuilder sb = new StringBuilder((b.length * 4 + 2) / 3);
        int i = 0;
        for (; i + 2 < b.length; i += 3) {
            int v = (b[i] & 255) << 16 | (b[i + 1] & 255) << 8 | (b[i + 2] & 255);
            sb.append(T[v >> 18]).append(T[v >> 12 & 63]).append(T[v >> 6 & 63]).append(T[v & 63]);
        }
        if (b.length - i == 1) { int v = (b[i] & 255) << 16; sb.append(T[v >> 18]).append(T[v >> 12 & 63]); }
        else if (b.length - i == 2) { int v = (b[i] & 255) << 16 | (b[i + 1] & 255) << 8; sb.append(T[v >> 18]).append(T[v >> 12 & 63]).append(T[v >> 6 & 63]); }
        return sb.toString();
    }

    /** Null bij een ongeldige tekst. */
    static byte[] b64(String s) {
        if (s == null || s.length() % 4 == 1 || !(s.isEmpty() || B64URL.matcher(s).matches())) return null;
        byte[] uit = new byte[s.length() * 3 / 4];
        int o = 0, buf = 0, n = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            int v = ch >= 'A' && ch <= 'Z' ? ch - 'A' : ch >= 'a' && ch <= 'z' ? ch - 'a' + 26 : ch >= '0' && ch <= '9' ? ch - '0' + 52 : ch == '-' ? 62 : 63;
            buf = buf << 6 | v;
            if (++n == 4) { uit[o++] = (byte) (buf >> 16); uit[o++] = (byte) (buf >> 8); uit[o++] = (byte) buf; buf = 0; n = 0; }
        }
        if (n == 3) { uit[o++] = (byte) (buf >> 10); uit[o++] = (byte) (buf >> 2); }
        else if (n == 2) uit[o++] = (byte) (buf >> 4);
        return o == uit.length ? uit : java.util.Arrays.copyOf(uit, o);
    }
}
