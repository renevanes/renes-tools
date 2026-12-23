package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Herstelcodes en het herstelbestand van de authenticator (wens van Rene, 22-12-2026: "met herstelcodes voor als je je
 * telefoon kwijt bent"). Zuiver, {@code WachtwoordHerstelTest}; het bewaren in de backup-map doet {@link WachtwoordHerstelMap}.
 *
 * Een set herstelcodes heeft één willekeurige sleutel (32 bytes) waarmee het herstelbestand versleuteld is (AES-256-GCM).
 * Van die sleutel staat per code een versleutelde kopie in het bestand: elke code opent dus het hele bestand, en Tools kan
 * het bijwerken zonder de codes te kennen. De codes zelf worden nergens bewaard: Rene schrijft ze op. In de kluis staat
 * alleen {@code herstel}: {v, t, sleutel, zout, iter, codes: [{iv, ct}]}. Nieuwe codes = een nieuwe sleutel; een oude kopie
 * van het bestand blijft met de oude codes te openen.
 *
 * Het bestand is een webpagina (web/herstelbestand.html) die zonder internet en zonder Tools werkt: code intikken, en de
 * 2FA-codes, sleutels en herstelcodes van de websites staan er. Er staan geen wachtwoorden in. Verander je het formaat, dan
 * ook de pagina en de vaste test (tests/ui/herstelbestand.test.js).
 */
final class WachtwoordHerstel {
    static final int VERSIE = 1, ITER = 20_000, VAK = 4096, MAX_BESTAND = 24 * 1024 * 1024;
    static final String BEGIN = "<script type=\"application/json\" id=\"herstel-data\">", EIND = "</script>";
    private static final String TEKENS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // zonder I, L, O en U
    /** 24 tekens: 23 willekeurig (115 bits) en één controleteken. */
    static final int LENGTE = 24;
    private static final byte[] AAD_SLEUTEL = "rt-herstel-sleutel-1".getBytes(StandardCharsets.US_ASCII),
            AAD_INHOUD = "rt-herstel-inhoud-1".getBytes(StandardCharsets.US_ASCII);

    private WachtwoordHerstel() { }

    // ---------- de codes ----------

    static List<String> nieuweCodes(int aantal, SecureRandom r) {
        List<String> uit = new ArrayList<>();
        for (int n = 0; n < aantal; n++) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < LENGTE - 1; i++) b.append(TEKENS.charAt(r.nextInt(32)));
            uit.add(mooi(b.append(controle(b.toString())).toString()));
        }
        return uit;
    }

    private static char controle(String s) {
        return TEKENS.charAt(sha(("rt-herstel-check:" + s).getBytes(StandardCharsets.US_ASCII))[0] & 31);
    }

    /** In groepjes van vier: ABCD-EFGH-…. */
    static String mooi(String code) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < code.length(); i++) { if (i > 0 && i % 4 == 0) b.append('-'); b.append(code.charAt(i)); }
        return b.toString();
    }

    /** Zoals iemand hem overtikt: spaties en streepjes weg, O is 0, I en L zijn 1. */
    static String net(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : (s == null ? "" : s).toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == 'O') c = '0'; else if (c == 'I' || c == 'L') c = '1';
            if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }

    /** Is dit een herstelcode zonder tikfout (lengte, tekens en controleteken)? */
    static boolean goed(String code) {
        String c = net(code);
        if (c.length() != LENGTE) return false;
        for (int i = 0; i < c.length(); i++) if (TEKENS.indexOf(c.charAt(i)) < 0) return false;
        return controle(c.substring(0, LENGTE - 1)) == c.charAt(LENGTE - 1);
    }

    // ---------- de sleutel ----------

    /** Wat er in de kluis komt voor een nieuwe set codes. */
    static JSONObject staat(List<String> codes, long nu, SecureRandom r) throws Exception {
        byte[] sleutel = willekeurig(32, r), zout = willekeurig(16, r);
        JSONArray a = new JSONArray();
        for (String c : codes) {
            byte[] k = uitCode(c, zout, ITER);
            a.put(dicht(k, sleutel, AAD_SLEUTEL, r));
            Arrays.fill(k, (byte) 0);
        }
        JSONObject o = new JSONObject().put("v", VERSIE).put("t", nu).put("sleutel", b64(sleutel)).put("zout", b64(zout)).put("iter", ITER).put("codes", a);
        Arrays.fill(sleutel, (byte) 0);
        return o;
    }

    static boolean goedeStaat(JSONObject o) {
        if (o == null || o.optInt("v") != VERSIE) return false;
        byte[] s = WachtwoordOtp.base64(o.optString("sleutel"));
        JSONArray a = o.optJSONArray("codes");
        return s != null && s.length == 32 && a != null && a.length() > 0 && slotGoed(o);
    }

    private static boolean slotGoed(JSONObject o) {
        byte[] z = WachtwoordOtp.base64(o.optString("zout"));
        int i = o.optInt("iter");
        JSONArray a = o.optJSONArray("codes");
        return z != null && z.length >= 8 && z.length <= 64 && i >= 1 && i <= 1_000_000 && a != null && a.length() <= 50;
    }

    static int aantal(JSONObject staat) { return staat == null ? 0 : staat.optJSONArray("codes").length(); }

    private static byte[] uitCode(String code, byte[] zout, int iter) throws Exception {
        return BitwardenKluis.pbkdf2(net(code).getBytes(StandardCharsets.US_ASCII), zout, iter);
    }

    /** Welke code (0 …) dit is, of -1: past niet bij deze set. */
    static int welke(JSONObject o, String code) {
        byte[] s = sleutel(o, code);
        if (s == null) return -1;
        Arrays.fill(s, 1, 32, (byte) 0);
        return s[0];
    }

    /** De sleutel (32 bytes) met vóór zich het nummer van de code; null = de code past niet. */
    private static byte[] sleutel(JSONObject o, String code) {
        if (!goed(code) || !slotGoed(o)) return null;
        JSONArray a = o.optJSONArray("codes");
        try {
            byte[] k = uitCode(code, WachtwoordOtp.base64(o.optString("zout")), o.optInt("iter"));
            for (int i = 0; i < a.length(); i++) {
                byte[] s = open(k, a.optJSONObject(i), AAD_SLEUTEL);
                if (s == null || s.length != 32) continue;
                byte[] uit = new byte[33];
                uit[0] = (byte) i;
                System.arraycopy(s, 0, uit, 1, 32);
                Arrays.fill(s, (byte) 0); Arrays.fill(k, (byte) 0);
                return uit;
            }
            Arrays.fill(k, (byte) 0);
        } catch (Exception ignored) { }
        return null;
    }

    // ---------- het bestand ----------

    /** Wat erin komt: elk item met een 2FA-sleutel of herstelcodes van de website. Nooit wachtwoorden of notities. */
    static JSONArray inhoud(WachtwoordKluis k) throws JSONException {
        List<WachtwoordKluis.Item> l = new ArrayList<>();
        for (WachtwoordKluis.Item i : k.items) if (!i.totp.isEmpty() || !i.codes.isEmpty()) l.add(i);
        java.util.Collections.sort(l, (x, y) -> {
            int c = x.titel.toLowerCase(Locale.ROOT).compareTo(y.titel.toLowerCase(Locale.ROOT));
            return c != 0 ? c : x.id.compareTo(y.id);
        });
        JSONArray a = new JSONArray();
        for (WachtwoordKluis.Item i : l) {
            JSONObject o = new JSONObject().put("naam", i.titel).put("gebruiker", i.gebruiker).put("sites", new JSONArray(i.websites));
            Totp.Sleutel s = Totp.lees(i.totp);
            // Een sleutel die Tools niet kan lezen (bijv. van Steam) gaat mee zoals hij is: weglaten zou hem stil verliezen.
            if (s != null) o.put("otp", WachtwoordOtp.metNaam(i.titel, i.gebruiker, i.totp));
            else if (!i.totp.isEmpty()) o.put("ruw", i.totp);
            if (!i.codes.isEmpty()) o.put("codes", i.codes);
            a.put(o);
        }
        return a;
    }

    /** Verandert als de inhoud of de set codes verandert; zegt zelf niets over de inhoud (HMAC met de sleutel van de set). */
    static String vinger(JSONObject staat, JSONArray inhoud) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(WachtwoordOtp.base64(staat.getString("sleutel")), "HmacSHA256"));
        return b64(m.doFinal((VERSIE + "|" + inhoud).getBytes(StandardCharsets.UTF_8)));
    }

    /** De versleutelde gegevens van het bestand. */
    static JSONObject gegevens(JSONObject staat, JSONArray inhoud, long nu, SecureRandom r) throws Exception {
        byte[] p = new JSONObject().put("t", nu).put("items", inhoud).toString().getBytes(StandardCharsets.UTF_8);
        // Aangevuld met spaties tot een vast vak: de grootte verraadt niet hoeveel accounts erin staan.
        byte[] vol = Arrays.copyOf(p, (p.length / VAK + 1) * VAK);
        Arrays.fill(vol, p.length, vol.length, (byte) ' ');
        byte[] s = WachtwoordOtp.base64(staat.getString("sleutel"));
        JSONObject d = dicht(s, vol, AAD_INHOUD, r);
        Arrays.fill(s, (byte) 0); Arrays.fill(p, (byte) 0); Arrays.fill(vol, (byte) 0);
        return new JSONObject().put("v", VERSIE).put("zout", staat.getString("zout")).put("iter", staat.getInt("iter"))
                .put("codes", staat.getJSONArray("codes")).put("inhoud", d);
    }

    /** De hele pagina. {@code sjabloon} = web/herstelbestand.html, {@code qr} = vendor/qrcode.js. */
    static String pagina(String sjabloon, String qr, JSONObject gegevens) {
        String leeg = BEGIN + "{}" + EIND;
        if (!sjabloon.contains(leeg) || !sjabloon.contains("/*QRCODE*/") || qr.contains("</script")) throw new IllegalStateException("sjabloon");
        // In de gegevens staan alleen base64, getallen en vaste namen; json schrijft / soms als \/, dat leest elke browser.
        return sjabloon.replace("/*QRCODE*/", qr).replace(leeg, BEGIN + gegevens + EIND);
    }

    /** De versleutelde gegevens uit een herstelbestand; null = dat is het niet. */
    static JSONObject uitPagina(String tekst) {
        int a = tekst.indexOf(BEGIN), e = a < 0 ? -1 : tekst.indexOf(EIND, a);
        if (e < 0) return null;
        try {
            JSONObject o = new JSONObject(tekst.substring(a + BEGIN.length(), e));
            return o.optInt("v") >= 1 && o.optJSONObject("inhoud") != null && slotGoed(o) ? o : null;
        } catch (JSONException x) { return null; }
    }

    /** Is het bestand van een nieuwere Tools? */
    static boolean nieuwer(JSONObject gegevens) { return gegevens.optInt("v") > VERSIE; }

    /** Opent het bestand met een herstelcode: {t, items}; null = de code past niet of het bestand is beschadigd. */
    static JSONObject open(JSONObject gegevens, String code) {
        byte[] s = sleutel(gegevens, code);
        if (s == null) return null;
        try {
            byte[] k = Arrays.copyOfRange(s, 1, 33), p = open(k, gegevens.optJSONObject("inhoud"), AAD_INHOUD);
            Arrays.fill(s, (byte) 0); Arrays.fill(k, (byte) 0);
            if (p == null) return null;
            JSONObject o = new JSONObject(new String(p, StandardCharsets.UTF_8));
            Arrays.fill(p, (byte) 0);
            return o.optJSONArray("items") == null ? null : o;
        } catch (Exception e) { return null; }
    }

    /**
     * Mag dit herstelbestand vervangen worden? Alleen als het bij dezelfde set codes hoort en er niets in staat wat er nu
     * niet in komt: na het terugzetten van een oudere backup kan het bestand nieuwer zijn dan de kluis.
     */
    static boolean magWeg(JSONObject gegevens, JSONObject staat, JSONArray inhoud) {
        if (gegevens == null || nieuwer(gegevens) || !staat.optString("zout").equals(gegevens.optString("zout"))) return false;
        byte[] k = WachtwoordOtp.base64(staat.optString("sleutel")), p = open(k, gegevens.optJSONObject("inhoud"), AAD_INHOUD);
        Arrays.fill(k, (byte) 0);
        if (p == null) return false;
        try { return bevat(inhoud, new JSONObject(new String(p, StandardCharsets.UTF_8)).getJSONArray("items")); }
        catch (JSONException e) { return false; }
        finally { Arrays.fill(p, (byte) 0); }
    }

    /** Staat elke 2FA-sleutel en elke herstelcode uit {@code oud} ook in {@code nu}? */
    private static boolean bevat(JSONArray nu, JSONArray oud) {
        java.util.Set<String> codes = new java.util.HashSet<>();
        for (int i = 0; i < nu.length(); i++) codes.addAll(kaal(nu.optJSONObject(i)));
        for (int i = 0; i < oud.length(); i++) {
            JSONObject o = oud.optJSONObject(i);
            if (o == null) return false;
            if (!codes.containsAll(kaal(o))) return false;
            String otp = o.optString("otp"), ruw = o.optString("ruw");
            boolean er = otp.isEmpty() && ruw.isEmpty();
            for (int j = 0; j < nu.length() && !er; j++) {
                JSONObject n = nu.optJSONObject(j);
                er = otp.isEmpty() ? ruw.equals(n.optString("ruw")) : WachtwoordOtp.zelfde(otp, n.optString("otp"));
            }
            if (!er) return false;
        }
        return true;
    }

    /** De herstelcodes van een item, zonder het teken voor gebruikt. */
    private static List<String> kaal(JSONObject o) { return kaal(o.optString("codes")); }

    private static List<String> kaal(String codes) {
        List<String> uit = new ArrayList<>();
        for (String r : WachtwoordKluis.codeRegels(codes)) uit.add(r.startsWith(WachtwoordKluis.GEBRUIKT) ? r.substring(WachtwoordKluis.GEBRUIKT.length()) : r);
        return uit;
    }

    /** {@code nu} met de herstelcodes uit {@code erbij} die er nog niet in staan (achteraan); null = dat past niet. */
    static String codesErbij(String nu, String erbij) {
        List<String> al = kaal(nu);
        StringBuilder b = new StringBuilder(nu);
        int n = al.size();
        for (String r : WachtwoordKluis.codeRegels(erbij)) {
            String c = kaal(r).get(0);
            if (al.contains(c)) continue;
            al.add(c); n++;
            b.append(b.length() > 0 ? "\n" : "").append(r);
        }
        String uit = WachtwoordKluis.schoneCodes(b.toString());
        return WachtwoordKluis.codeRegels(uit).size() == n ? uit : null;
    }

    /**
     * Zet de inhoud van een herstelbestand terug: een sleutel die er al is blijft zoals hij is (alleen ontbrekende
     * herstelcodes komen erbij), de rest wordt een nieuw item of komt bij het login waar het bij hoort. Geeft
     * {nieuw, aangevuld, al aanwezig, past er niet meer bij}.
     */
    static int[] terug(WachtwoordKluis k, JSONArray items, long nu) {
        int[] n = new int[4];
        for (int x = 0; x < items.length(); x++) {
            JSONObject o = items.optJSONObject(x);
            if (o == null) continue;
            WachtwoordOtp.Account a = new WachtwoordOtp.Account();
            a.naam = WachtwoordOtp.net(o.optString("naam")); a.gebruiker = WachtwoordOtp.net(o.optString("gebruiker"));
            Totp.Sleutel s = Totp.lees(o.optString("otp"));
            a.totp = s != null ? WachtwoordOtp.bewaarvorm(s) : kort(o.optString("ruw"));
            String codes = WachtwoordKluis.schoneCodes(o.optString("codes"));
            if (a.totp.isEmpty() && codes.isEmpty()) continue;
            WachtwoordKluis.Item er = null;
            for (WachtwoordKluis.Item i : k.items) {
                boolean zelfde = a.totp.isEmpty() ? i.titel.equalsIgnoreCase(a.naam) && i.gebruiker.equalsIgnoreCase(a.gebruiker) && i.soort.equals(WachtwoordKluis.LOGIN)
                        : s != null ? WachtwoordOtp.zelfde(i.totp, a.totp) : i.totp.equals(a.totp);
                if (zelfde) { er = i; break; }
            }
            if (er == null && !a.totp.isEmpty()) {
                List<WachtwoordKluis.Item> past = WachtwoordOtp.passend(k, a, true);
                if (past.size() == 1) er = past.get(0);
            }
            if (er != null) {
                WachtwoordKluis.Item i = er.kopie();
                if (i.totp.isEmpty()) i.totp = a.totp;
                String samen = codesErbij(i.codes, codes);
                if (samen == null) n[3]++; else i.codes = samen;
                if (!WachtwoordKluis.gelijk(er, i)) { k.bewaar(i, nu); n[1]++; } else if (samen != null) n[2]++;
                continue;
            }
            if (k.items.size() >= WachtwoordKluis.MAX_ITEMS) { n[3]++; continue; }
            WachtwoordKluis.Item i = new WachtwoordKluis.Item();
            i.titel = a.naam; i.gebruiker = a.gebruiker; i.totp = a.totp; i.codes = codes;
            JSONArray w = o.optJSONArray("sites");
            for (int j = 0; w != null && j < w.length() && i.websites.size() < WachtwoordKluis.MAX_SITES; j++) {
                String site = kort(w.optString(j).trim());
                if (!site.isEmpty()) i.websites.add(site);
            }
            k.bewaar(i, nu);
            n[0]++;
        }
        return n;
    }

    private static String kort(String s) { return s.length() > Totp.MAX_TEKST ? "" : s; }

    // ---------- versleutelen ----------

    private static JSONObject dicht(byte[] sleutel, byte[] tekst, byte[] aad, SecureRandom r) throws Exception {
        byte[] iv = willekeurig(12, r);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(sleutel, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(aad);
        return new JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(tekst)));
    }

    private static byte[] open(byte[] sleutel, JSONObject o, byte[] aad) {
        try {
            byte[] iv = WachtwoordOtp.base64(o.getString("iv"));
            if (iv.length != 12) return null;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sleutel, "AES"), new GCMParameterSpec(128, iv));
            c.updateAAD(aad);
            return c.doFinal(WachtwoordOtp.base64(o.getString("ct")));
        } catch (Exception e) { return null; }
    }

    private static byte[] willekeurig(int n, SecureRandom r) { byte[] b = new byte[n]; r.nextBytes(b); return b; }

    private static String b64(byte[] b) { return WachtwoordOtp.base64(b); }

    private static byte[] sha(byte[] b) {
        try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
