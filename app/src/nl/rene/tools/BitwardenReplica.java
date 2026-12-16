package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Haalt de hele persoonlijke Bitwarden Cloud-kluis op (logins, notities en mappen), alleen lezen. De sync krijgt nooit een ontsleutelsleutel: de
 * kopie blijft versleuteld zoals Bitwarden hem geeft; ontgrendelen doet alleen BitwardenKluis met het hoofdwachtwoord.
 */
final class BitwardenReplica {
    private static final int MAX_BYTES = 16 * 1024 * 1024, MAX_ITEMS = 20_000, MAX_FIELD = 256 * 1024, MAX_FOLDERS = 2000;
    /** EncString type 2: AES-256-CBC met HMAC-SHA256 (iv | data | mac). */
    static final String ENC = "2\\.[A-Za-z0-9+/]{22}==\\|[A-Za-z0-9+/]+={0,2}\\|[A-Za-z0-9+/]{43}=";

    enum Cloud {
        EU("bitwarden.eu"), VS("bitwarden.com");
        private final String host;
        Cloud(String host) { this.host = host; }
        URL identityUrl() throws IOException { return new URL("https", "identity." + host, "/connect/token"); }
        URL syncUrl() throws IOException { return new URL("https", "api." + host, "/sync"); }
    }

    /** Fout met een vaste reden (zonder gegevens van de server), voor het scherm en het logboek. */
    static final class Fout extends IOException {
        final String reden;
        Fout(String reden) { super("Bitwarden: " + reden); this.reden = reden; }
    }

    /** Vaste reden van een mislukte poging; netwerkfouten zonder eigen reden zijn "verbinding". */
    static String reden(Throwable e) {
        if (e instanceof Fout) return ((Fout) e).reden;
        if (e instanceof IOException) return "verbinding";
        return "onbekend";
    }

    interface Transport {
        byte[] fetch(Cloud cloud, String accessToken) throws IOException;
    }

    private BitwardenReplica() {}

    static UUID personalAccount(String clientId) {
        if (clientId == null || !clientId.startsWith("user.")) throw new IllegalArgumentException();
        return id(clientId.substring(5));
    }

    static void checkCredentials(String clientId, String secret) {
        personalAccount(clientId);
        if (secret == null || secret.length() < 12 || secret.length() > 256 || !secret.matches("[A-Za-z0-9._~+/-]+={0,2}"))
            throw new IllegalArgumentException();
    }

    static String identityForm(String clientId, String secret, UUID device) throws IOException {
        checkCredentials(clientId, secret);
        return "grant_type=client_credentials&scope=api&client_id=" + URLEncoder.encode(clientId, "UTF-8")
                + "&client_secret=" + URLEncoder.encode(secret, "UTF-8")
                + "&deviceIdentifier=" + device + "&deviceType=0&deviceName=Rene%20Tools";
    }

    static String token(Cloud cloud, String clientId, String secret, UUID device) throws IOException {
        byte[] body = identityForm(clientId, secret, device).getBytes(StandardCharsets.UTF_8);
        try {
            JSONObject reply = new JSONObject(new String(request(cloud.identityUrl(), null, body, 65536), StandardCharsets.UTF_8));
            if (!"bearer".equalsIgnoreCase(reply.getString("token_type"))) throw new Fout("inloggen");
            String token = reply.getString("access_token");
            bearer(token);
            return token;
        } catch (JSONException ignored) { throw new Fout("inloggen"); }
        finally { java.util.Arrays.fill(body, (byte) 0); }
    }

    private static void bearer(String s) throws IOException {
        if (s == null || !s.matches("[a-zA-Z0-9._~+/-]{1,8192}={0,2}")) throw new Fout("inloggen");
    }

    static byte[] download(Cloud cloud, String accessToken) throws IOException {
        bearer(accessToken);
        return request(cloud.syncUrl(), accessToken, null, MAX_BYTES);
    }

    private static byte[] request(URL url, String token, byte[] form, int limit) throws IOException {
        HttpsURLConnection http = (HttpsURLConnection) url.openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(15000);
            http.setReadTimeout(20000);
            http.setRequestProperty("Accept", "application/json");
            http.setUseCaches(false);
            if (form == null) {
                http.setRequestMethod("GET");
                http.setRequestProperty("Authorization", "Bearer " + token);
            } else {
                http.setRequestMethod("POST");
                http.setDoOutput(true);
                http.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                http.setFixedLengthStreamingMode(form.length);
                try (java.io.OutputStream out = http.getOutputStream()) { out.write(form); }
            }
            int code = http.getResponseCode();
            if (code != 200) throw new Fout(status(code, form != null));
            try (InputStream input = http.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (output.size() + n > limit) throw new Fout("te-groot");
                    output.write(buffer, 0, n);
                }
                return output.toByteArray();
            }
        } finally { http.disconnect(); }
    }

    /** Zuiver: HTTP-status naar een vaste reden. */
    static String status(int code, boolean inloggen) {
        if (code == 429) return "te-vaak";
        if (inloggen && (code == 400 || code == 401)) return "inloggen";
        if (code == 401 || code == 403) return "inloggen";
        return "server";
    }

    /**
     * Levert de nieuwe complete kopie van alle logins (nog versleuteld) en wat nodig is om die met het hoofdwachtwoord
     * te ontgrendelen. Bewaar die pas na succes; een transport- of formaatfout overschrijft de vorige kopie niet.
     */
    static JSONObject fetch(Transport transport, Cloud cloud, String accessToken, UUID expectedAccount) throws IOException {
        if (expectedAccount == null) throw new Fout("instelling");
        byte[] raw = transport.fetch(cloud, accessToken);
        if (raw == null || raw.length == 0 || raw.length > MAX_BYTES) throw new Fout("formaat");
        try {
            JSONObject reply = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject profile = reply.getJSONObject("profile");
            if (!expectedAccount.equals(id(profile.getString("id")))) throw new Fout("andere-kluis");
            JSONObject out = new JSONObject().put("accountId", expectedAccount.toString()).put("unlock", unlock(reply));
            if (profile.has("privateKey") && !profile.isNull("privateKey")) encryptedField(profile, out, "privateKey");
            JSONObject orgs = new JSONObject();
            JSONArray profileOrgs = profile.optJSONArray("organizations");
            for (int i = 0; profileOrgs != null && i < profileOrgs.length() && i < 50; i++) {
                JSONObject org = profileOrgs.optJSONObject(i);
                if (org == null) continue;
                String key = org.optString("key", "");
                if (key.matches("4\\.[A-Za-z0-9+/]{100,4096}={0,2}")) orgs.put(id(org.getString("id")).toString(), key);
            }
            out.put("orgs", orgs);
            JSONArray ciphers = reply.getJSONArray("ciphers");
            JSONArray items = new JSONArray();
            Set<UUID> seen = new HashSet<>();
            int skipped = 0;
            for (int i = 0; i < ciphers.length(); i++) {
                JSONObject cipher = ciphers.getJSONObject(i);
                UUID itemId = id(cipher.getString("id"));
                if (!seen.add(itemId)) throw new Fout("formaat");
                int type = cipher.optInt("type");
                if ((type != 1 && type != 2) || (cipher.has("deletedDate") && !cipher.isNull("deletedDate"))
                        || (cipher.has("archivedDate") && !cipher.isNull("archivedDate"))) continue;
                if (items.length() >= MAX_ITEMS) { skipped++; continue; }
                // De server stuurt naast de losse velden ook "data" (dezelfde velden als één JSON-tekst). Die nemen
                // we bewust niet over: alleen de velden hieronder (de 2FA-sleutel uit login.totp, wens van Rene 14-12-2026).
                JSONObject item = item(cipher, itemId);
                if (item == null) { skipped++; continue; }
                items.put(item);
            }
            // Mappen (namen versleuteld met de gebruikerssleutel). Met "folders" weet samenvoegen dat deze kopie mappen
            // en notities kent; een oudere kopie zonder laat die zoals ze zijn.
            JSONObject folders = new JSONObject();
            JSONArray f = reply.optJSONArray("folders");
            for (int i = 0; f != null && i < f.length() && folders.length() < MAX_FOLDERS; i++) {
                JSONObject folder = f.optJSONObject(i);
                if (folder == null) continue;
                try {
                    String name = folder.optString("name", "");
                    if (name.length() <= MAX_FIELD && name.matches(ENC)) folders.put(id(folder.getString("id")).toString(), name);
                } catch (IllegalArgumentException | JSONException ignored) { /* deze map overslaan */ }
            }
            return out.put("items", items).put("skipped", skipped).put("folders", folders);
        } catch (JSONException | IllegalArgumentException ignored) {
            // Geef het antwoord of eventuele persoonsgegevens nooit door in de fouttekst.
            throw new Fout("formaat");
        }
    }

    /** Wat nodig is om met het hoofdwachtwoord te ontgrendelen (KDF, zout en de versleutelde gebruikerssleutel). */
    static JSONObject unlock(JSONObject reply) throws IOException, JSONException {
        JSONObject dec = reply.optJSONObject("userDecryption");
        JSONObject mp = dec == null ? null : dec.optJSONObject("masterPasswordUnlock");
        if (mp == null) throw new Fout("geen-hoofdwachtwoord");
        JSONObject kdf = mp.getJSONObject("kdf");
        int type = kdf.getInt("kdfType");
        if (type != BitwardenKluis.PBKDF2 && type != BitwardenKluis.ARGON2ID) throw new Fout("formaat");
        String salt = mp.getString("salt");
        if (salt.isEmpty() || salt.length() > 256) throw new Fout("formaat");
        JSONObject out = new JSONObject().put("salt", salt).put("kdf", new JSONObject().put("type", type)
                .put("iterations", kdf.getInt("iterations")).put("memory", kdf.optInt("memory", 0))
                .put("parallelism", kdf.optInt("parallelism", 0)));
        String key = mp.getString("masterKeyEncryptedUserKey");
        if (!key.matches(ENC)) throw new Fout("versie");
        return out.put("key", key);
    }

    /** Eén login met alleen deze versleutelde velden; null als die er niet (in een bekend formaat) zijn. */
    private static JSONObject item(JSONObject cipher, UUID itemId) {
        try {
            JSONObject login = cipher.optJSONObject("login");
            boolean notitie = cipher.optInt("type") == 2;
            if (login == null && !notitie) return null;
            JSONObject item = new JSONObject().put("id", itemId.toString());
            if (notitie) item.put("type", 2);
            Object folder = cipher.opt("folderId");
            if (folder instanceof String) {
                try { item.put("folder", id((String) folder).toString()); } catch (IllegalArgumentException ignored) { /* zonder map */ }
            }
            if (cipher.optBoolean("favorite")) item.put("fav", true);
            if (cipher.has("organizationId") && !cipher.isNull("organizationId"))
                item.put("org", id(cipher.getString("organizationId")).toString());
            encryptedField(cipher, item, "name");
            encryptedField(cipher, item, "key");
            encryptedField(cipher, item, "notes");
            if (notitie) return item;
            JSONObject copy = new JSONObject();
            encryptedField(login, copy, "username");
            encryptedField(login, copy, "password");
            // 2FA-sleutel: alleen versleuteld en in het bekende formaat; anders zonder, het item zelf blijft.
            Object totp = login.opt("totp");
            if (totp instanceof String && ((String) totp).length() <= MAX_FIELD && ((String) totp).matches(ENC)) copy.put("totp", totp);
            JSONArray uris = login.optJSONArray("uris");
            if (uris != null) {
                JSONArray allowedUris = new JSONArray();
                for (int j = 0; j < uris.length() && j < 20; j++) {
                    JSONObject uri = new JSONObject();
                    encryptedField(uris.getJSONObject(j), uri, "uri");
                    allowedUris.put(uri);
                }
                copy.put("uris", allowedUris);
            }
            return item.put("login", copy);
        } catch (IOException | JSONException | IllegalArgumentException e) { return null; }
    }

    static UUID id(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        return id;
    }

    static void encryptedField(JSONObject from, JSONObject to, String key) throws IOException, JSONException {
        if (!from.has(key) || from.isNull(key)) return;
        String s = from.getString(key);
        if (s.length() > MAX_FIELD || !s.matches(ENC))
            throw new Fout("formaat");
        to.put(key, s);
    }
}
