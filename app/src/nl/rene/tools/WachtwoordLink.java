package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

/**
 * Eén gedeelde link en het formaat van Veilig delen (wens van Rene, 29-12-2026: "een soort eigen Bitwarden Send"). Zuiver, zonder Android en zonder
 * netwerk. De telefoon versleutelt, de browser van de ontvanger ontsleutelt; de plek ertussen krijgt alleen onleesbare tekst.
 *
 * Geheim van de link: 32 willekeurige bytes, alleen in het deel van het adres achter # (dat stuurt een browser nooit mee).
 * stam     = HMAC-SHA256("rt-geheim-1", geheim ‖ PBKDF2-SHA256(code, geheim, RONDEN)), zonder code alleen het geheim
 * sleutel  = HMAC-SHA256(stam, "sleutel" ‖ 1): AES-256-GCM, nonce 12 bytes vooraan, extra gegevens "rt-geheim-1"
 * bewijs   = HMAC-SHA256(stam, "bewijs" ‖ 1): hiermee vraagt de ontvanger de inhoud op. De server bewaart daar alleen de SHA-256
 *            van, en telt een poging met een verkeerd bewijs (verkeerde code) niet als openen.
 * inhoud   = JSON {naam, tekst}, met spaties aangevuld tot een veelvoud van VULLING: de lengte van een wachtwoord valt niet af te lezen.
 */
final class WachtwoordLink {
    static final String FORMAAT = "rt-geheim-1";
    static final int RONDEN = 200_000, VULLING = 256, GEHEIM = 32;
    /** Ruim genoeg voor een lange RSA-sleutel. */
    static final int MAX_TEKST = 20_000, MAX_NAAM = 100;
    /** Zonder tekens die op elkaar lijken: de code wordt soms voorgelezen. */
    private static final String CODE_TEKENS = "abcdefghjkmnpqrstuvwxyz23456789";
    static final int CODE_LENGTE = 8;
    /** Hooguit zoveel links in de kluis; verlopen links gaan er vanzelf uit. */
    static final int MAX_LINKS = 200;

    // ---------- een gemaakte link, zoals hij in de kluis staat (zonder de gedeelde inhoud) ----------

    /** Door de telefoon gekozen: 16 willekeurige bytes, dus opnieuw proberen maakt nooit een tweede link. */
    final String id;
    /** Het geheim achter #, in base64url. */
    final String geheim;
    final String naam, code;
    /** De plek waar de link naar wijst (https, zonder / aan het eind). */
    final String plek;
    final long gemaakt, tot;
    /** Hoe vaak hij te openen is; 0 = zo vaak als nodig. */
    final int keer;

    WachtwoordLink(String id, String geheim, String naam, String code, String plek, long gemaakt, long tot, int keer) {
        this.id = id; this.geheim = geheim; this.naam = naam; this.code = code; this.plek = plek;
        this.gemaakt = gemaakt; this.tot = tot; this.keer = keer;
    }

    /** Het adres voor de ontvanger; het deel achter # blijft in diens browser. */
    String adres() { return plek + "/d/geheim/" + id + "#" + geheim; }

    JSONObject json() throws org.json.JSONException {
        return new JSONObject().put("id", id).put("g", geheim).put("naam", naam).put("code", code).put("plek", plek)
                .put("gemaakt", gemaakt).put("tot", tot).put("keer", keer);
    }

    static WachtwoordLink lees(JSONObject o) {
        if (o == null) return null;
        String id = o.optString("id"), g = o.optString("g"), plek = o.optString("plek"), code = o.optString("code");
        if (!id.matches("[A-Za-z0-9_-]{22}") || !g.matches("[A-Za-z0-9_-]{43}") || !goedePlek(plek) || !code.matches("[a-z0-9]{0,32}")) return null;
        return new WachtwoordLink(id, g, korteNaam(o.optString("naam")), code, plek, o.optLong("gemaakt"), o.optLong("tot"), Math.max(0, o.optInt("keer")));
    }

    static boolean goedePlek(String plek) { return plek.matches("https://[A-Za-z0-9.-]{1,253}(:[0-9]{1,5})?"); }

    /** Zuiver: alleen het begin (https://naam:poort) van een adres. */
    static String plekVan(String url) { return url.replaceAll("^(?i:https)://([^/?#]+).*$", "https://$1"); }

    static String nieuwId(SecureRandom r) { byte[] b = new byte[16]; r.nextBytes(b); return url64(b); }

    // ---------- versleutelen ----------

    /** Wat er naar de plek gaat waar de link naar wijst: het bewijs (als SHA-256) en de versleutelde inhoud. */
    static final class Pakket {
        final String bewijsHash, inhoud;
        Pakket(String bewijsHash, String inhoud) { this.bewijsHash = bewijsHash; this.inhoud = inhoud; }
    }

    static byte[] nieuwGeheim(SecureRandom r) { byte[] g = new byte[GEHEIM]; r.nextBytes(g); return g; }

    static String nieuweCode(SecureRandom r) {
        StringBuilder s = new StringBuilder(CODE_LENGTE);
        for (int n = 0; n < CODE_LENGTE; n++) s.append(CODE_TEKENS.charAt(r.nextInt(CODE_TEKENS.length())));
        return s.toString();
    }

    /** De code zoals de ontvanger hem mag typen: hoofdletters, spaties en streepjes maken niet uit. */
    static String schoneCode(String code) { return code.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    /** De naam zo kort dat hij past, zonder een teken doormidden te knippen. */
    static String korteNaam(String naam) {
        String n = naam.trim();
        if (n.length() > MAX_NAAM) n = n.substring(0, Character.isHighSurrogate(n.charAt(MAX_NAAM - 1)) ? MAX_NAAM - 1 : MAX_NAAM);
        return n;
    }

    static String url64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    private static byte[] hmac(byte[] sleutel, byte[]... delen) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(sleutel, "HmacSHA256"));
        for (byte[] d : delen) m.update(d);
        return m.doFinal();
    }

    private static byte[] tekst(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** {sleutel, bewijs} bij een geheim en een code (leeg = zonder code). */
    static byte[][] sleutels(byte[] geheim, String code) throws Exception {
        if (geheim.length != GEHEIM) throw new GeneralSecurityException("geheim");
        String c = schoneCode(code);
        if (c.isEmpty() && !code.isEmpty()) throw new GeneralSecurityException("code");
        byte[] extra = c.isEmpty() ? new byte[0] : BitwardenKluis.pbkdf2(tekst(c), geheim, RONDEN);
        byte[] stam = hmac(tekst(FORMAAT), geheim, extra);
        try { return new byte[][]{hmac(stam, tekst("sleutel"), new byte[]{1}), hmac(stam, tekst("bewijs"), new byte[]{1})}; }
        finally { Arrays.fill(stam, (byte) 0); Arrays.fill(extra, (byte) 0); }
    }

    static Pakket dicht(String naam, String tekst, String code, byte[] geheim, SecureRandom r) throws Exception {
        if (tekst.isEmpty() || tekst.length() > MAX_TEKST) throw new IllegalArgumentException("lengte");
        byte[] kaal = tekst(new JSONObject().put("naam", korteNaam(naam)).put("tekst", tekst).toString());
        byte[] vol = Arrays.copyOf(kaal, (kaal.length / VULLING + 1) * VULLING);
        Arrays.fill(vol, kaal.length, vol.length, (byte) ' ');
        byte[][] s = sleutels(geheim, code);
        try {
            byte[] nonce = new byte[12];
            r.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(s[0], "AES"), new GCMParameterSpec(128, nonce));
            c.updateAAD(tekst(FORMAAT));
            byte[] data = c.doFinal(vol), uit = new byte[12 + data.length];
            System.arraycopy(nonce, 0, uit, 0, 12);
            System.arraycopy(data, 0, uit, 12, data.length);
            return new Pakket(url64(MessageDigest.getInstance("SHA-256").digest(s[1])), url64(uit));
        } finally {
            Arrays.fill(s[0], (byte) 0); Arrays.fill(s[1], (byte) 0);
            Arrays.fill(kaal, (byte) 0); Arrays.fill(vol, (byte) 0);
        }
    }

    /** Zoals de pagina van de ontvanger het doet (voor de test: de telefoon zelf hoeft nooit iets te openen). */
    static JSONObject open(String inhoud, String code, byte[] geheim) throws Exception {
        byte[] b = Base64.getUrlDecoder().decode(inhoud);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sleutels(geheim, code)[0], "AES"), new GCMParameterSpec(128, b, 0, 12));
        c.updateAAD(tekst(FORMAAT));
        return new JSONObject(new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8));
    }
}
