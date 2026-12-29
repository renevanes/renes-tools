package nl.rene.kern;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

/** Een geheime tekst achter een link: de vaste voorbeelden (kern/tests/geheimlink.json, gemaakt met WebCrypto) en heen en terug. */
public final class GeheimlinkTest {
    private static final SecureRandom R = new SecureRandom();

    private static void ok(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }
    private interface Stap { void doe() throws Exception; }
    private static void weigert(Stap s, String wat) {
        try { s.doe(); } catch (java.security.GeneralSecurityException | IllegalArgumentException e) { return; } catch (Exception e) { throw new AssertionError(wat, e); }
        throw new AssertionError("had moeten weigeren: " + wat);
    }

    public static void main(String[] a) throws Exception {
        voorbeelden();
        heenEnTerug();
        System.out.println("GeheimlinkTest geslaagd");
    }

    static void voorbeelden() throws Exception {
        JSONArray l = new JSONObject(new String(Files.readAllBytes(Paths.get("kern/tests/geheimlink.json")), StandardCharsets.UTF_8)).getJSONArray("voorbeelden");
        ok(l.length() == 3, "drie voorbeelden");
        for (int n = 0; n < l.length(); n++) {
            JSONObject v = l.getJSONObject(n);
            String naam = v.getString("naam"), ww = v.getString("wachtwoord");
            byte[] sleutel = Base64.getUrlDecoder().decode(v.getString("sleutel"));
            ok(v.getString("bewijs").equals(Geheimlink.bewijs(sleutel, ww)), "bewijs: " + naam);
            JSONObject o = Geheimlink.open(v.getString("kop"), ww, sleutel);
            ok(o.length() == 2 && v.getString("tekst").equals(o.getString("tekst")) && v.getBoolean("verberg") == o.getBoolean("verberg"), "lezen: " + naam);
            weigert(() -> Geheimlink.open(v.getString("kop"), ww + "x", sleutel), "verkeerd wachtwoord: " + naam);
            if (!ww.isEmpty()) weigert(() -> Geheimlink.open(v.getString("kop"), "", sleutel), "zonder wachtwoord: " + naam);
        }
    }

    static void heenEnTerug() throws Exception {
        byte[] s = Geheimlink.nieuweSleutel(R);
        String tekst = "Wachtwoord: p@ss \"/\\ 🔑\nregel 2";
        Geheimlink g = Geheimlink.dicht(tekst, true, "abcd2345", s, R);
        JSONObject o = Geheimlink.open(g.kop, " abcd2345\u00a0", s);
        ok(tekst.equals(o.getString("tekst")) && o.getBoolean("verberg"), "terug te lezen");
        ok(g.bewijs.equals(Geheimlink.bewijs(s, "abcd2345")) && !g.bewijs.equals(Geheimlink.bewijs(s, "")) && g.bewijs.length() == 43, "bewijs hoort bij het wachtwoord");
        ok(!g.kop.equals(Geheimlink.dicht(tekst, true, "abcd2345", s, R).kop), "elke keer een andere nonce");
        ok(!(g.kop + g.bewijs).contains(Geheimlink.b64(s)), "de sleutel gaat niet mee");
        weigert(() -> Geheimlink.open(g.kop, "ABCD2345", s), "hoofdletters tellen");
        weigert(() -> Geheimlink.open(g.kop, "abcd2345", Geheimlink.nieuweSleutel(R)), "andere sleutel");
        weigert(() -> Geheimlink.open("AAAA", "", s), "te kort");
        weigert(() -> Geheimlink.open("*", "", s), "geen base64");
        weigert(() -> Geheimlink.dicht("x", false, "", new byte[16], R), "korte sleutel");
        // De lengte van een wachtwoord is niet te zien.
        ok(Geheimlink.dicht("kort", false, "", s, R).kop.length() == Geheimlink.dicht("een veel langer wachtwoord", false, "", s, R).kop.length(), "aangevuld");
        char[] vol = new char[Geheimlink.MAX_TEKST];
        Arrays.fill(vol, 'x');
        String lang = new String(vol);
        ok(lang.equals(Geheimlink.open(Geheimlink.dicht(lang, false, "", s, R).kop, "", s).getString("tekst")), "lange tekst");
        weigert(() -> Geheimlink.dicht(lang + "x", false, "", s, R), "te lang");
    }
}
