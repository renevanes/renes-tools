package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ontgrendelen van een Bitwarden-kopie: vaste waarden uit de Bitwarden-SDK en een verzonnen kluis heen en terug. */
public final class BitwardenKluisTest {
    private static final SecureRandom RND = new SecureRandom();

    private static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    private static byte[] bytes(int... v) {
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) b[i] = (byte) v[i];
        return b;
    }

    static String b64(byte[] b) {
        // Zonder java.util.Base64 in de app, maar de test mag het wel (JVM).
        return java.util.Base64.getEncoder().encodeToString(b);
    }

    /** EncString type 2 zoals Bitwarden hem maakt. */
    static String enc(byte[] plain, byte[] key) throws Exception {
        byte[] iv = new byte[16];
        RND.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, 0, 32, "AES"), new IvParameterSpec(iv));
        byte[] data = c.doFinal(plain);
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, 32, 32, "HmacSHA256"));
        m.update(iv);
        return "2." + b64(iv) + "|" + b64(data) + "|" + b64(m.doFinal(data));
    }

    static String enc(String plain, byte[] key) throws Exception { return enc(plain.getBytes(StandardCharsets.UTF_8), key); }

    static byte[] sleutel() { byte[] k = new byte[64]; RND.nextBytes(k); return k; }

    static final String WACHTWOORD = "verzonnen hoofdwachtwoord ✓";
    static final String EMAIL = "Iemand@Voorbeeld.test ";

    /** Een verzonnen kopie met een persoonlijke login, een met eigen sleutel en een van een organisatie. */
    static JSONObject kopie() throws Exception {
        JSONObject kdf = new JSONObject().put("type", 0).put("iterations", 5000).put("memory", 0).put("parallelism", 0);
        byte[] hoofd = BitwardenKluis.hoofdsleutel(WACHTWOORD.toCharArray(), EMAIL, kdf);
        byte[] gebruiker = sleutel(), eigen = sleutel(), org = sleutel();
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair rsa = g.generateKeyPair();
        Cipher oaep = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        oaep.init(Cipher.ENCRYPT_MODE, rsa.getPublic());
        String orgId = "aaaaaaaa-0000-4000-8000-000000000001";
        JSONArray items = new JSONArray()
                .put(new JSONObject().put("id", "x1").put("name", enc("Zebra bank", gebruiker))
                        .put("login", new JSONObject().put("username", enc("rene", gebruiker)).put("password", enc("geheim-1", gebruiker))
                                .put("uris", new JSONArray().put(new JSONObject().put("uri", enc("https://bank.voorbeeld.test", gebruiker))))))
                .put(new JSONObject().put("id", "x2").put("key", enc(eigen, gebruiker)).put("name", enc("appel", eigen))
                        .put("notes", enc("notitie", eigen)).put("login", new JSONObject().put("password", enc("geheim-2", eigen))))
                .put(new JSONObject().put("id", "x3").put("org", orgId).put("name", enc("Mail werk", org))
                        .put("login", new JSONObject().put("username", enc("werk", org))))
                .put(new JSONObject().put("id", "x4").put("name", enc("kapot", sleutel())).put("login", new JSONObject()));
        return new JSONObject().put("unlock", new JSONObject().put("salt", EMAIL).put("kdf", kdf)
                        .put("key", enc(gebruiker, BitwardenKluis.oprekken(hoofd))))
                .put("privateKey", enc(rsa.getPrivate().getEncoded(), gebruiker))
                .put("orgs", new JSONObject().put(orgId, "4." + b64(oaep.doFinal(org))))
                .put("items", items);
    }

    public static void main(String[] args) throws Exception {
        // Vaste waarden uit de Bitwarden-SDK (sdk-internal, crates/bitwarden-crypto/src/keys/kdf.rs).
        check(Arrays.equals(BitwardenKluis.hoofdsleutel("67t9b5g67$%Dh89n".toCharArray(), "test_key",
                new JSONObject().put("type", 0).put("iterations", 10000)),
                bytes(31, 79, 104, 226, 150, 71, 177, 90, 194, 80, 172, 209, 17, 129, 132, 81, 138, 167,
                        69, 167, 254, 149, 2, 27, 39, 197, 64, 42, 22, 195, 86, 75)), "PBKDF2");
        check(Arrays.equals(BitwardenKluis.hoofdsleutel("67t9b5g67$%Dh89n".toCharArray(), "test_key",
                new JSONObject().put("type", 1).put("iterations", 4).put("memory", 32).put("parallelism", 2)),
                bytes(207, 240, 225, 177, 162, 19, 163, 76, 98, 106, 179, 175, 224, 9, 17, 240, 20, 147,
                        237, 47, 246, 150, 141, 184, 62, 225, 131, 242, 51, 53, 225, 242)), "Argon2id");
        // Het e-mailadres telt zonder spaties en in kleine letters.
        JSONObject p = new JSONObject().put("type", 0).put("iterations", 5000);
        check(Arrays.equals(BitwardenKluis.hoofdsleutel("x".toCharArray(), " A@B.test", p),
                BitwardenKluis.hoofdsleutel("x".toCharArray(), "a@b.test", p)), "zout");
        // Grenzen: te weinig of te veel rekenwerk weigert.
        weigert(() -> BitwardenKluis.hoofdsleutel("x".toCharArray(), "a", new JSONObject().put("type", 0).put("iterations", 100)), "instelling");
        weigert(() -> BitwardenKluis.hoofdsleutel("x".toCharArray(), "a", new JSONObject().put("type", 1).put("iterations", 3)
                .put("memory", 4096).put("parallelism", 4)), "instelling");
        weigert(() -> BitwardenKluis.hoofdsleutel("x".toCharArray(), "a", new JSONObject().put("type", 7).put("iterations", 3)), "instelling");

        JSONObject k = kopie();
        int[] over = new int[1];
        List<BitwardenKluis.Regel> r = BitwardenKluis.ontgrendel(k, WACHTWOORD.toCharArray(), over);
        check(r.size() == 3 && over[0] == 1, "aantal");
        check(r.get(0).titel.equals("appel") && r.get(0).wachtwoord.equals("geheim-2") && r.get(0).notitie.equals("notitie"), "eigen sleutel");
        check(r.get(1).titel.equals("Mail werk") && r.get(1).gebruiker.equals("werk"), "organisatie");
        check(r.get(2).titel.equals("Zebra bank") && r.get(2).wachtwoord.equals("geheim-1")
                && r.get(2).websites.get(0).equals("https://bank.voorbeeld.test"), "persoonlijk");
        weigert(() -> BitwardenKluis.ontgrendel(k, "fout".toCharArray(), null), "wachtwoord");
        // Zonder privésleutel vallen alleen de logins van de organisatie weg.
        JSONObject zonder = new JSONObject(k.toString());
        zonder.remove("privateKey");
        over[0] = 0;
        check(BitwardenKluis.ontgrendel(zonder, WACHTWOORD.toCharArray(), over).size() == 2 && over[0] == 2, "zonder organisatie");
        // Een gemanipuleerde mac geeft nooit tekst.
        String goed = enc("x", sleutel());
        weigert(() -> BitwardenKluis.open(goed, sleutel()), "wachtwoord");
        weigert(() -> BitwardenKluis.open("0." + goed.substring(2), sleutel()), "formaat");
        check(Arrays.equals(BitwardenKluis.b64("AAECAwQ="), bytes(0, 1, 2, 3, 4)) && BitwardenKluis.b64("").length == 0, "b64");
        weigert(() -> BitwardenKluis.b64("A"), "formaat");

        // De zoekfunctie van de weergave.
        WachtwoordLijst.Item i = new WachtwoordLijst.Item("Zebra Bank", "rene", "x", "", java.util.Collections.singletonList("https://bank.test"));
        check(WachtwoordLijst.past(i, "") && WachtwoordLijst.past(i, "zebra") && WachtwoordLijst.past(i, "bank rene")
                && WachtwoordLijst.past(i, "bank.test") && !WachtwoordLijst.past(i, "zebra piet"), "zoeken");
        check(!WachtwoordLijst.past(i, "x"), "wachtwoord telt niet bij zoeken");
        int verborgen = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        int getoond = WachtwoordLijst.wissel(verborgen);
        check(!WachtwoordLijst.zichtbaar(verborgen) && WachtwoordLijst.zichtbaar(getoond), "oogje: tonen");
        check((getoond & android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
                && (getoond & android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT, "oogje: zonder suggesties");
        check(WachtwoordLijst.wissel(getoond) == verborgen, "oogje: weer verbergen");
        System.out.println("BitwardenKluisTest geslaagd");
    }

    private interface Stap { void doe() throws Exception; }
    private static void weigert(Stap s, String reden) throws Exception {
        try { s.doe(); throw new AssertionError("had moeten weigeren: " + reden); }
        catch (BitwardenKluis.Fout e) { check(reden.equals(e.reden), "reden " + e.reden + " i.p.v. " + reden); }
    }
}
