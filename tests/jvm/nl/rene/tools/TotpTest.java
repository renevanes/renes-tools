package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** 2FA-codes: de testwaarden van RFC 6238, otpauth-adressen en de velden van KeePass. */
public class TotpTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    static Totp.Sleutel k(String ascii, String alg) {
        Totp.Sleutel k = new Totp.Sleutel();
        k.geheim = ascii.getBytes(StandardCharsets.US_ASCII); k.cijfers = 8; k.alg = alg;
        return k;
    }

    public static void main(String[] a) {
        String s20 = "12345678901234567890", s32 = s20 + "123456789012", s64 = s20 + s20 + s20 + "1234";
        long[] t = {59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L};
        String[] sha1 = {"94287082", "07081804", "14050471", "89005924", "69279037", "65353130"};
        String[] sha256 = {"46119246", "68084774", "67062674", "91819424", "90698825", "77737706"};
        String[] sha512 = {"90693936", "25091201", "99943326", "93441116", "38618901", "47863826"};
        for (int i = 0; i < t.length; i++) {
            check(Totp.code(k(s20, "SHA1"), t[i] * 1000).equals(sha1[i]), "sha1 " + t[i]);
            check(Totp.code(k(s32, "SHA256"), t[i] * 1000).equals(sha256[i]), "sha256 " + t[i]);
            check(Totp.code(k(s64, "SHA512"), t[i] * 1000).equals(sha512[i]), "sha512 " + t[i]);
        }
        // Base32 van "12345678901234567890" = GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
        String b32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        Totp.Sleutel kaal = Totp.lees("gezd gnbv gy3t qojq gezd gnbv gy3t qojq");
        check(kaal != null && kaal.cijfers == 6 && kaal.periode == 30 && Totp.code(kaal, 59_000).equals("287082"), "kale sleutel");
        Totp.Sleutel uri = Totp.lees("otpauth://totp/Voorbeeld:iemand%40voorbeeld.test?secret=" + b32 + "&issuer=Voorbeeld&digits=8&period=30&algorithm=SHA1");
        check(uri != null && Totp.code(uri, 59_000).equals("94287082"), "otpauth");
        check(Totp.over(uri, 59_000) == 1 && Totp.over(uri, 60_000) == 30, "resterende tijd");
        for (String fout : new String[]{null, "", "otpauth://hotp/x?secret=" + b32, "otpauth://totp/x", "geen base32 1!",
                "otpauth://totp/x?secret=" + b32 + "&digits=4", "otpauth://totp/x?secret=" + b32 + "&algorithm=MD5", "AB"})
            check(Totp.lees(fout) == null, "weigert " + fout);
        check(Totp.leesbaar("123456").equals("123 456"), "leesbaar");
        // KeePass-velden
        Map<String, String> v = new HashMap<>();
        check(Totp.uitKeePass(v).isEmpty(), "geen otp");
        v.put("otp", "otpauth://totp/x?secret=" + b32);
        check(Totp.uitKeePass(v).equals("otpauth://totp/x?secret=" + b32), "KeePassXC");
        v.clear();
        v.put("TimeOtp-Secret-Base32", b32); v.put("TimeOtp-Length", "8"); v.put("TimeOtp-Algorithm", "HMAC-SHA-1");
        check(Totp.code(Totp.lees(Totp.uitKeePass(v)), 59_000).equals("94287082"), "KeePass 2.47");
        v.clear();
        v.put("TimeOtp-Secret", s32); v.put("TimeOtp-Length", "8"); v.put("TimeOtp-Algorithm", "HMAC-SHA-256");
        check(Totp.code(Totp.lees(Totp.uitKeePass(v)), 59_000).equals("46119246"), "KeePass tekstgeheim sha256");
        v.clear();
        v.put("TOTP Seed", b32); v.put("TOTP Settings", "30;8");
        check(Totp.code(Totp.lees(Totp.uitKeePass(v)), 59_000).equals("94287082"), "TrayTOTP");
        System.out.println("TotpTest OK");
    }
}
