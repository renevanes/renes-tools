package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 2FA-codes (TOTP, RFC 6238) in de wachtwoordmanager (keuze van Rene, 14-12-2026). Zuiver: een sleutel lezen (een
 * otpauth://totp/-adres of een kale base32-sleutel), de code van dit moment en hoe lang die nog geldt. Ook de
 * velden die KeePass en KeePassXC gebruiken worden een otpauth-adres. HOTP en Steam-codes kent Tools niet.
 */
final class Totp {
    private Totp() { }

    static final int MAX_TEKST = 2048;

    /** Een gelezen sleutel. */
    static final class Sleutel {
        byte[] geheim;
        int cijfers = 6, periode = 30;
        String alg = "SHA1";
    }

    /** null = geen (bruikbare) TOTP-sleutel. */
    static Sleutel lees(String tekst) {
        if (tekst == null) return null;
        String t = tekst.trim();
        if (t.isEmpty() || t.length() > MAX_TEKST) return null;
        Sleutel k = new Sleutel();
        if (t.regionMatches(true, 0, "otpauth://", 0, 10)) {
            if (!t.regionMatches(true, 0, "otpauth://totp/", 0, 15)) return null;
            int q = t.indexOf('?');
            if (q < 0) return null;
            String geheim = null;
            for (String deel : t.substring(q + 1).split("&")) {
                int is = deel.indexOf('=');
                if (is <= 0) continue;
                String naam = deel.substring(0, is).toLowerCase(Locale.ROOT), w;
                try { w = URLDecoder.decode(deel.substring(is + 1), "UTF-8"); } catch (Exception e) { return null; }
                switch (naam) {
                    case "secret": geheim = w; break;
                    case "digits": k.cijfers = getal(w); break;
                    case "period": k.periode = getal(w); break;
                    case "algorithm": k.alg = w.toUpperCase(Locale.ROOT).replace("-", "").replace("HMAC", ""); break;
                    default: break; // issuer, image, …: niet nodig
                }
            }
            k.geheim = base32(geheim);
        } else k.geheim = base32(t);
        if (k.geheim == null || k.geheim.length < 5 || k.geheim.length > 128) return null;
        if (k.cijfers < 6 || k.cijfers > 8 || k.periode < 10 || k.periode > 300) return null;
        if (!k.alg.equals("SHA1") && !k.alg.equals("SHA256") && !k.alg.equals("SHA512")) return null;
        return k;
    }

    private static int getal(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return -1; }
    }

    /** RFC 4648 base32, hoofd- en kleine letters, spaties en '=' worden genegeerd. */
    static byte[] base32(String s) {
        if (s == null) return null;
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buf = 0, n = 0, tekens = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toUpperCase(s.charAt(i));
            if (c == ' ' || c == '-' || c == '=') continue;
            int v = a.indexOf(c);
            if (v < 0) return null;
            buf = (buf << 5) | v; n += 5; tekens++;
            if (n >= 8) { out.write((buf >> (n - 8)) & 255); n -= 8; }
        }
        return tekens == 0 ? null : out.toByteArray();
    }

    /** De code op tijdstip {@code ms} (milliseconden sinds 1970). */
    static String code(Sleutel k, long ms) {
        long teller = Math.floorDiv(ms / 1000, (long) k.periode);
        byte[] bericht = new byte[8];
        for (int i = 7; i >= 0; i--) { bericht[i] = (byte) teller; teller >>>= 8; }
        try {
            Mac mac = Mac.getInstance("Hmac" + k.alg);
            mac.init(new SecretKeySpec(k.geheim, "Hmac" + k.alg));
            byte[] h = mac.doFinal(bericht);
            int o = h[h.length - 1] & 15;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 255) << 16) | ((h[o + 2] & 255) << 8) | (h[o + 3] & 255);
            int mod = 1;
            for (int i = 0; i < k.cijfers; i++) mod *= 10;
            String s = Integer.toString(bin % mod);
            while (s.length() < k.cijfers) s = "0" + s;
            return s;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Seconden dat de code van nu nog geldt (1 … periode). */
    static int over(Sleutel k, long ms) {
        long s = ms / 1000;
        return (int) (k.periode - Math.floorMod(s, (long) k.periode));
    }

    /** Code in twee helften om te lezen (123 456). */
    static String leesbaar(String code) {
        int h = code.length() / 2;
        return code.substring(0, h) + " " + code.substring(h);
    }

    /**
     * De TOTP-sleutel uit de velden van een KeePass-item: KeePassXC ("otp", een otpauth-adres), KeePass 2.47+
     * ("TimeOtp-Secret-Base32" e.d.) en de oude plug-ins ("TOTP Seed" met "TOTP Settings" = "30;6"). Leeg als er geen is.
     */
    static String uitKeePass(Map<String, String> v) {
        String otp = v.get("otp");
        if (otp != null && lees(otp) != null) return otp.trim();
        String b32 = v.get("TimeOtp-Secret-Base32");
        byte[] geheim = null;
        if (b32 != null) geheim = base32(b32);
        else if (v.get("TimeOtp-Secret-Hex") != null) geheim = hex(v.get("TimeOtp-Secret-Hex"));
        else if (v.get("TimeOtp-Secret") != null) geheim = v.get("TimeOtp-Secret").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (geheim != null) {
            String alg = v.get("TimeOtp-Algorithm");
            String a = alg == null ? "SHA1" : alg.toUpperCase(Locale.ROOT).replace("HMAC-", "").replace("-", "");
            return adres(geheim, getalOf(v.get("TimeOtp-Length"), 6), getalOf(v.get("TimeOtp-Period"), 30), a);
        }
        String seed = v.get("TOTP Seed");
        if (seed != null && base32(seed) != null) {
            int periode = 30, cijfers = 6;
            String inst = v.get("TOTP Settings");
            if (inst != null) {
                String[] d = inst.split(";");
                if (d.length > 0) periode = getalOf(d[0], 30);
                if (d.length > 1) cijfers = getalOf(d[1], 6);
            }
            return adres(base32(seed), cijfers, periode, "SHA1");
        }
        return "";
    }

    private static int getalOf(String s, int anders) { int n = s == null ? -1 : getal(s); return n > 0 ? n : anders; }

    private static byte[] hex(String s) {
        String t = s.replaceAll("\\s", "");
        if (t.isEmpty() || t.length() % 2 != 0 || !t.matches("[0-9A-Fa-f]+")) return null;
        byte[] b = new byte[t.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(t.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    /** Een otpauth-adres zonder naam (die staat al in het item). Leeg als het geen bruikbare sleutel wordt. */
    static String adres(byte[] geheim, int cijfers, int periode, String alg) {
        if (geheim == null || geheim.length == 0) return "";
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder s = new StringBuilder();
        int buf = 0, n = 0;
        for (byte x : geheim) {
            buf = (buf << 8) | (x & 255); n += 8;
            while (n >= 5) { s.append(a.charAt((buf >> (n - 5)) & 31)); n -= 5; }
        }
        if (n > 0) s.append(a.charAt((buf << (5 - n)) & 31));
        String uri = "otpauth://totp/?secret=" + s + "&digits=" + cijfers + "&period=" + periode + "&algorithm=" + alg;
        return lees(uri) == null ? "" : uri;
    }
}
