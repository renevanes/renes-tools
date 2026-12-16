package nl.rene.tools;

import app.keemobile.kotpass.cryptography.engines.Argon2Engine;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Ontgrendelt de versleutelde Bitwarden-kopie met het hoofdwachtwoord, alleen in het geheugen (zuiver, zonder Android).
 * Hoofdsleutel (PBKDF2-SHA256 of Argon2id) → HKDF-uitbreiding (enc, mac) → gebruikerssleutel → per item eventueel een
 * eigen sleutel → velden (AES-256-CBC met HMAC-SHA256, EncString type 2). Organisaties: privésleutel (RSA, type 2) en per
 * organisatie een sleutel (RSA-OAEP, type 4). Er wordt niets bewaard; een fout zegt alleen een vaste reden.
 */
final class BitwardenKluis {
    static final int PBKDF2 = 0, ARGON2ID = 1;
    /** Grenzen tegen een kopie die de telefoon te veel laat rekenen of geheugen kost: wat Bitwarden zelf toestaat. */
    static final int MAX_PBKDF2 = 2_000_000, MAX_ARGON_MB = 1024, MAX_ARGON_T = 10, MAX_ARGON_P = 16;

    private BitwardenKluis() {}

    static final class Fout extends Exception {
        final String reden;
        Fout(String reden) { super(reden); this.reden = reden; }
    }

    /** Eén login, ontsleuteld, alleen in het geheugen. */
    static final class Regel {
        final String titel, gebruiker, wachtwoord, notitie;
        final List<String> websites;
        /** Id van het item bij Bitwarden (leeg als de kopie er geen had). */
        String id = "";
        /** 2FA-sleutel (otpauth-adres of geheime sleutel), of leeg. */
        String totp = "";
        /** Map in Bitwarden (submappen met /), of leeg; null = deze kopie kent nog geen mappen. */
        String map = "";
        /** Favoriet in Bitwarden (alleen voor een nieuw item). */
        boolean favoriet;
        Regel(String titel, String gebruiker, String wachtwoord, String notitie, List<String> websites) {
            this.titel = titel; this.gebruiker = gebruiker; this.wachtwoord = wachtwoord; this.notitie = notitie;
            this.websites = websites;
        }
    }

    /** Hoofdsleutel volgens de instellingen van het account. */
    static byte[] hoofdsleutel(char[] wachtwoord, String salt, JSONObject kdf) throws Fout {
        if (salt == null || salt.trim().isEmpty() || kdf == null) throw new Fout("formaat");
        // zoals Bitwarden: het e-mailadres zonder spaties, in kleine letters
        return afleiden(wachtwoord, salt.trim().toLowerCase(Locale.ROOT), kdf);
    }

    /** Sleutel uit een wachtwoord met het zout zoals het er staat (ook een export met een wachtwoord). */
    static byte[] afleiden(char[] wachtwoord, String salt, JSONObject kdf) throws Fout {
        if (salt == null || salt.isEmpty() || kdf == null) throw new Fout("formaat");
        byte[] pw = utf8(wachtwoord);
        try {
            int type = kdf.optInt("type", -1), iter = kdf.optInt("iterations", 0);
            if (type == PBKDF2) {
                if (iter < 5000 || iter > MAX_PBKDF2) throw new Fout("instelling");
                return pbkdf2(pw, salt.getBytes(StandardCharsets.UTF_8), iter);
            }
            if (type == ARGON2ID) {
                int mb = kdf.optInt("memory", 0), p = kdf.optInt("parallelism", 0);
                if (iter < 2 || iter > MAX_ARGON_T || mb < 16 || mb > MAX_ARGON_MB || p < 1 || p > MAX_ARGON_P)
                    throw new Fout("instelling");
                long vrij = Runtime.getRuntime().maxMemory() - (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
                if ((long) mb * 1024 * 1024 * 13 / 10 > vrij) throw new Fout("geheugen");
                byte[] zout = MessageDigest.getInstance("SHA-256").digest(salt.getBytes(StandardCharsets.UTF_8));
                byte[] uit = new byte[32];
                new Argon2Engine(Argon2Engine.Variant.Argon2id, Argon2Engine.Version.Ver13, zout, null, null, iter, p, mb * 1024)
                        .generateBytes(pw, uit, 0, 32);
                return uit;
            }
            throw new Fout("instelling");
        } catch (Fout e) { throw e; }
        catch (OutOfMemoryError e) { throw new Fout("geheugen"); }
        catch (Exception e) { throw new Fout("formaat"); }
        finally { Arrays.fill(pw, (byte) 0); }
    }

    /** PBKDF2-HMAC-SHA256, één blok van 32 bytes (zelf: de fabriek van Android kent SHA-256 pas vanaf API 26). */
    static byte[] pbkdf2(byte[] pw, byte[] zout, int iter) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        // Een leeg wachtwoord mag niet als sleutel; HMAC met een lege sleutel is wel gelijk aan een sleutel van nullen.
        mac.init(new SecretKeySpec(pw.length == 0 ? new byte[1] : pw, "HmacSHA256"));
        mac.update(zout);
        mac.update(new byte[]{0, 0, 0, 1});
        byte[] u = mac.doFinal(), uit = u.clone();
        for (int i = 1; i < iter; i++) {
            u = mac.doFinal(u);
            for (int j = 0; j < uit.length; j++) uit[j] ^= u[j];
        }
        Arrays.fill(u, (byte) 0);
        return uit;
    }

    /** HKDF-Expand (RFC 5869) met de hoofdsleutel als PRK: 32 bytes "enc" en 32 bytes "mac". */
    static byte[] oprekken(byte[] hoofd) throws Fout {
        byte[] uit = new byte[64], enc = expand(hoofd, "enc"), mac = expand(hoofd, "mac");
        System.arraycopy(enc, 0, uit, 0, 32);
        System.arraycopy(mac, 0, uit, 32, 32);
        Arrays.fill(enc, (byte) 0);
        Arrays.fill(mac, (byte) 0);
        return uit;
    }

    private static byte[] expand(byte[] prk, String info) throws Fout {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            mac.update(info.getBytes(StandardCharsets.US_ASCII));
            mac.update((byte) 1);
            return mac.doFinal();
        } catch (Exception e) { throw new Fout("formaat"); }
    }

    /** EncString type 2 ("2.iv|data|mac") met een sleutel van 64 bytes (enc ‖ mac). Een verkeerde sleutel = "wachtwoord". */
    static byte[] open(String enc, byte[] sleutel) throws Fout {
        if (enc == null || sleutel == null || sleutel.length != 64) throw new Fout("formaat");
        if (!enc.startsWith("2.")) throw new Fout("formaat");
        String[] d = enc.substring(2).split("\\|");
        if (d.length != 3) throw new Fout("formaat");
        try {
            byte[] iv = b64(d[0]), data = b64(d[1]), mac = b64(d[2]);
            if (iv.length != 16 || mac.length != 32 || data.length == 0 || data.length % 16 != 0) throw new Fout("formaat");
            Mac h = Mac.getInstance("HmacSHA256");
            h.init(new SecretKeySpec(sleutel, 32, 32, "HmacSHA256"));
            h.update(iv);
            if (!MessageDigest.isEqual(h.doFinal(data), mac)) throw new Fout("wachtwoord");
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sleutel, 0, 32, "AES"), new IvParameterSpec(iv));
            return c.doFinal(data);
        } catch (Fout e) { throw e; }
        catch (Exception e) { throw new Fout("formaat"); }
    }

    static String tekst(String enc, byte[] sleutel) throws Fout {
        if (enc == null || enc.isEmpty()) return "";
        byte[] b = open(enc, sleutel);
        try { return new String(b, StandardCharsets.UTF_8); } finally { Arrays.fill(b, (byte) 0); }
    }

    /** Gebruikerssleutel (64 bytes) uit de kopie; "wachtwoord" als het hoofdwachtwoord niet klopt. */
    static byte[] gebruikerssleutel(JSONObject unlock, char[] wachtwoord) throws Fout {
        if (unlock == null) throw new Fout("formaat");
        byte[] hoofd = hoofdsleutel(wachtwoord, unlock.optString("salt"), unlock.optJSONObject("kdf"));
        byte[] rek = oprekken(hoofd);
        Arrays.fill(hoofd, (byte) 0);
        try {
            byte[] sleutel = open(unlock.optString("key"), rek);
            if (sleutel.length != 64) { Arrays.fill(sleutel, (byte) 0); throw new Fout("versie"); }
            return sleutel;
        } finally { Arrays.fill(rek, (byte) 0); }
    }

    /** Sleutels van organisaties: id → 64 bytes. Lukt het niet, dan zonder (de items van die organisatie vallen weg). */
    static Map<String, byte[]> organisaties(JSONObject kopie, byte[] gebruiker) {
        Map<String, byte[]> uit = new HashMap<>();
        JSONObject orgs = kopie.optJSONObject("orgs");
        String prive = kopie.optString("privateKey", "");
        if (orgs == null || orgs.length() == 0 || prive.isEmpty()) return uit;
        byte[] der = null;
        try {
            der = open(prive, gebruiker);
            PrivateKey pk = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
            for (java.util.Iterator<String> it = orgs.keys(); it.hasNext();) {
                String id = it.next();
                String enc = orgs.optString(id);
                try {
                    if (!enc.startsWith("4.")) continue;
                    Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
                    c.init(Cipher.DECRYPT_MODE, pk);
                    byte[] k = c.doFinal(b64(enc.substring(2)));
                    if (k.length == 64) uit.put(id, k); else Arrays.fill(k, (byte) 0);
                } catch (Exception ignored) { /* deze organisatie overslaan */ }
            }
        } catch (Exception ignored) { /* zonder organisaties */ }
        finally { if (der != null) Arrays.fill(der, (byte) 0); }
        return uit;
    }

    /** Ontsleutelt alle logins; een item dat niet te openen is telt in overgeslagen[0]. Gesorteerd op titel. */
    static List<Regel> regels(JSONObject kopie, byte[] gebruiker, int[] overgeslagen) throws Fout {
        JSONArray items = kopie.optJSONArray("items");
        if (items == null) throw new Fout("formaat");
        Map<String, byte[]> orgs = organisaties(kopie, gebruiker);
        Map<String, String> mappen = mappen(kopie, gebruiker);
        List<Regel> uit = new ArrayList<>();
        try {
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                byte[] eigen = null;
                try {
                    if (it == null) throw new Fout("formaat");
                    String org = it.optString("org", "");
                    byte[] basis = org.isEmpty() ? gebruiker : orgs.get(org);
                    if (basis == null) throw new Fout("organisatie");
                    byte[] sleutel = basis;
                    if (!it.optString("key", "").isEmpty()) {
                        eigen = open(it.getString("key"), basis);
                        if (eigen.length != 64) throw new Fout("formaat");
                        sleutel = eigen;
                    }
                    JSONObject login = it.optJSONObject("login");
                    if (login == null) login = new JSONObject();
                    List<String> sites = new ArrayList<>();
                    JSONArray uris = login.optJSONArray("uris");
                    for (int j = 0; uris != null && j < uris.length() && j < 20; j++) {
                        String u = tekst(uris.getJSONObject(j).optString("uri", ""), sleutel);
                        if (!u.isEmpty()) sites.add(u);
                    }
                    Regel r = new Regel(tekst(it.optString("name", ""), sleutel), tekst(login.optString("username", ""), sleutel),
                            tekst(login.optString("password", ""), sleutel), tekst(it.optString("notes", ""), sleutel),
                            Collections.unmodifiableList(sites));
                    r.id = it.optString("id", "");
                    r.map = mappen == null ? null : mappen.containsKey(it.optString("folder", "")) ? mappen.get(it.optString("folder", "")) : "";
                    r.favoriet = it.optBoolean("fav");
                    try { r.totp = tekst(login.optString("totp", ""), sleutel); } catch (Exception e) { r.totp = ""; }
                    uit.add(r);
                } catch (Exception e) {
                    if (overgeslagen != null && overgeslagen.length > 0) overgeslagen[0]++;
                } finally { if (eigen != null) Arrays.fill(eigen, (byte) 0); }
            }
        } finally { for (byte[] k : orgs.values()) Arrays.fill(k, (byte) 0); }
        Collections.sort(uit, (a, b) -> a.titel.toLowerCase(Locale.ROOT).compareTo(b.titel.toLowerCase(Locale.ROOT)));
        return uit;
    }

    /**
     * Namen van de mappen (id → naam, submappen met /), versleuteld met de gebruikerssleutel. null = een kopie van vóór de
     * mappen (dan laat samenvoegen de mappen zoals ze zijn). Een naam die niet te openen is = null: die items houden hun map.
     */
    static Map<String, String> mappen(JSONObject kopie, byte[] gebruiker) {
        JSONObject f = kopie.optJSONObject("folders");
        if (f == null) return null;
        Map<String, String> uit = new HashMap<>();
        for (java.util.Iterator<String> it = f.keys(); it.hasNext();) {
            String id = it.next();
            try { uit.put(id, tekst(f.optString(id, ""), gebruiker)); } catch (Exception e) { uit.put(id, null); /* map laten zoals hij is */ }
        }
        return uit;
    }

    /**
     * Opent de gebruikerssleutel de eigen (niet-organisatie) items nog? Geen eigen items = ja (dan valt het niet te zeggen).
     * Zo vergeet Tools een bewaarde sleutel alleen als het hoofdwachtwoord echt veranderde.
     */
    static boolean sleutelPast(JSONObject kopie, byte[] gebruiker) {
        JSONArray items = kopie == null ? null : kopie.optJSONArray("items");
        int geprobeerd = 0;
        for (int i = 0; items != null && i < items.length() && geprobeerd < 10; i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null || !it.optString("org", "").isEmpty()) continue;
            String enc = !it.optString("key", "").isEmpty() ? it.optString("key") : it.optString("name", "");
            if (enc.isEmpty()) continue;
            geprobeerd++;
            try { byte[] b = open(enc, gebruiker); Arrays.fill(b, (byte) 0); return true; }
            catch (Exception e) { /* volgende proberen */ }
        }
        return geprobeerd == 0;
    }

    /** Alles in één: hoofdwachtwoord → logins. De gebruikerssleutel wordt na afloop gewist. */
    static List<Regel> ontgrendel(JSONObject kopie, char[] wachtwoord, int[] overgeslagen) throws Fout {
        byte[] gebruiker = gebruikerssleutel(kopie.optJSONObject("unlock"), wachtwoord);
        try { return regels(kopie, gebruiker, overgeslagen); }
        finally { Arrays.fill(gebruiker, (byte) 0); }
    }

    private static byte[] utf8(char[] c) {
        ByteBuffer b = StandardCharsets.UTF_8.encode(CharBuffer.wrap(c));
        byte[] out = new byte[b.remaining()];
        b.get(out);
        if (b.hasArray()) Arrays.fill(b.array(), (byte) 0);
        return out;
    }

    /** Base64 zonder java.util.Base64 (minSdk 24). */
    static byte[] b64(String s) throws Fout {
        if (s == null || !s.matches("[A-Za-z0-9+/]*={0,2}") || s.length() % 4 != 0) throw new Fout("formaat");
        int pad = s.endsWith("==") ? 2 : s.endsWith("=") ? 1 : 0;
        byte[] out = new byte[s.length() / 4 * 3 - pad];
        int o = 0, buf = 0, n = 0;
        for (int i = 0; i < s.length() - pad; i++) {
            char ch = s.charAt(i);
            int v = ch >= 'A' && ch <= 'Z' ? ch - 'A' : ch >= 'a' && ch <= 'z' ? ch - 'a' + 26
                    : ch >= '0' && ch <= '9' ? ch - '0' + 52 : ch == '+' ? 62 : 63;
            buf = (buf << 6) | v;
            if (++n == 4) { out[o++] = (byte) (buf >> 16); out[o++] = (byte) (buf >> 8); out[o++] = (byte) buf; buf = 0; n = 0; }
        }
        if (n == 3) { out[o++] = (byte) (buf >> 10); out[o++] = (byte) (buf >> 2); }
        else if (n == 2) { out[o++] = (byte) (buf >> 4); }
        if (o != out.length) throw new Fout("formaat");
        return out;
    }
}
