package nl.rene.kern;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;

/**
 * Een geheime tekst voor achter een link (sinds 3.1.0), in het vaste formaat {@code eigen-geheim-1}: het toestel van de afzender versleutelt,
 * de browser van de ontvanger ontsleutelt, en de server ertussen kan niets lezen. Zuiver: geen netwerk en geen Android.
 *
 * <pre>
 *   sleutel  32 willekeurige bytes, in de link achter het hekje (base64url, 43 tekens); dat stuk stuurt een browser nooit mee
 *   hoofd    de sleutel, en met een wachtwoord daarachter PBKDF2-SHA256(wachtwoord (NFC, zonder spaties eromheen), HKDF(sleutel, "zout"), 600.000 rondes)
 *   kop      JSON {tekst, verberg}, met spaties aangevuld tot een veelvoud van 256 bytes; [nonce 12][AES-256-GCM met HKDF(hoofd, "kop")], base64url
 *   bewijs   HKDF(hoofd, "bewijs"), base64url: hiermee vraagt de ontvanger de kop op. De server bewaart er alleen de hash van
 *   HKDF     SHA-256, leeg zout, info "eigen-geheim-1 " + doel, 32 bytes
 * </pre>
 *
 * De vaste voorbeelden in {@code kern/tests/geheimlink.json} horen bij dit formaat: elke implementatie (Java, JavaScript) moet ze kunnen
 * lezen en hetzelfde bewijs uitrekenen. Een ander formaat krijgt een andere naam, en nieuwe voorbeelden.
 */
public final class Geheimlink {
    public static final int SLEUTEL = 32, RONDES = 600_000, BLOK = 256;
    /** In bytes UTF-8; een server mag een lagere grens hebben. */
    public static final int MAX_TEKST = 140_000;
    private static final String FORMAAT = "eigen-geheim-1 ";

    /** Wat er naar de server gaat. */
    public final String kop, bewijs;
    private Geheimlink(String kop, String bewijs) { this.kop = kop; this.bewijs = bewijs; }

    public static byte[] nieuweSleutel(SecureRandom r) { byte[] b = new byte[SLEUTEL]; r.nextBytes(b); return b; }

    public static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    /**
     * Versleutelen. {@code wachtwoord} leeg = alleen de link is genoeg; {@code verberg}: de ontvanger ziet de tekst pas na nog een tik.
     * Duurt met een wachtwoord een tel: niet op de hoofddraad.
     */
    public static Geheimlink dicht(String tekst, boolean verberg, String wachtwoord, byte[] sleutel, SecureRandom r) throws GeneralSecurityException {
        if (utf8(tekst).length > MAX_TEKST) throw new IllegalArgumentException("Tekst is te lang");
        byte[] nonce = new byte[12], hoofd = hoofd(sleutel, wachtwoord), k = hkdf(hoofd, "kop"), data = json(tekst, verberg);
        r.nextBytes(nonce);
        byte[] vol = Arrays.copyOf(data, (data.length + BLOK - 1) / BLOK * BLOK);
        Arrays.fill(vol, data.length, vol.length, (byte) ' ');
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, nonce));
            byte[] ct = c.doFinal(vol), uit = Arrays.copyOf(nonce, 12 + ct.length);
            System.arraycopy(ct, 0, uit, 12, ct.length);
            return new Geheimlink(b64(uit), b64(hkdf(hoofd, "bewijs")));
        } finally { wis(hoofd, k, data, vol); }
    }

    /** Openen, zoals de ontvanger het doet: {tekst, verberg}. Een verkeerde sleutel of een verkeerd wachtwoord geeft een GeneralSecurityException. */
    public static JSONObject open(String kop, String wachtwoord, byte[] sleutel) throws GeneralSecurityException {
        byte[] b, hoofd = hoofd(sleutel, wachtwoord), k = hkdf(hoofd, "kop"), data = null;
        try {
            b = Base64.getUrlDecoder().decode(kop);
            if (b.length < 12 + 16) throw new GeneralSecurityException("Te kort");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, b, 0, 12));
            data = c.doFinal(b, 12, b.length - 12);
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | org.json.JSONException e) { throw new GeneralSecurityException("Geen geldig geheim");
        } finally { wis(hoofd, k, data); }
    }

    /** Het bewijs bij een sleutel en een wachtwoord. */
    public static String bewijs(byte[] sleutel, String wachtwoord) throws GeneralSecurityException {
        byte[] hoofd = hoofd(sleutel, wachtwoord);
        try { return b64(hkdf(hoofd, "bewijs")); } finally { wis(hoofd); }
    }

    // ---------- zuiver ----------

    private static byte[] json(String tekst, boolean verberg) {
        try { return utf8(new JSONObject().put("tekst", tekst).put("verberg", verberg).toString()); }
        catch (org.json.JSONException e) { throw new IllegalArgumentException("Tekst"); }
    }

    private static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static void wis(byte[]... l) { for (byte[] b : l) if (b != null) Arrays.fill(b, (byte) 0); }

    /** De sleutel, met een wachtwoord erachter wat daaruit komt: je hebt dan allebei nodig. */
    private static byte[] hoofd(byte[] sleutel, String wachtwoord) throws GeneralSecurityException {
        if (sleutel == null || sleutel.length != SLEUTEL) throw new GeneralSecurityException("Sleutel");
        String ww = kaal(Normalizer.normalize(wachtwoord == null ? "" : wachtwoord, Normalizer.Form.NFC));
        if (ww.isEmpty()) return sleutel.clone();
        char[] pw = ww.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(pw, hkdf(sleutel, "zout"), RONDES, 256);
        byte[] rek = null;
        try {
            rek = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            byte[] uit = Arrays.copyOf(sleutel, 64);
            System.arraycopy(rek, 0, uit, 32, 32);
            return uit;
        } finally { spec.clearPassword(); Arrays.fill(pw, '\0'); wis(rek); }
    }

    /** Zonder witruimte eromheen, precies zoals trim() in een browser (dus ook een harde spatie, maar geen stuurtekens). */
    private static String kaal(String s) {
        int van = 0, tot = s.length();
        while (van < tot && wit(s.charAt(van))) van++;
        while (tot > van && wit(s.charAt(tot - 1))) tot--;
        return s.substring(van, tot);
    }

    private static boolean wit(char c) {
        return c >= 9 && c <= 13 || c == 0xFEFF || c == 0x2028 || c == 0x2029 || Character.getType(c) == Character.SPACE_SEPARATOR;
    }

    /** HKDF-SHA256 met leeg zout, één blok. */
    private static byte[] hkdf(byte[] raw, String doel) throws GeneralSecurityException {
        byte[] prk = hmac(new byte[32], raw);
        try { return hmac(prk, utf8(FORMAAT + doel + '\u0001')); } finally { wis(prk); }
    }

    private static byte[] hmac(byte[] sleutel, byte[] data) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(sleutel, "HmacSHA256"));
        return m.doFinal(data);
    }
}
