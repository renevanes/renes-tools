package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Proef voor één persoonlijke Bitwarden Cloud-kluis. Ook een lopende sync krijgt geen
 * ontsleutelsleutel. Dit contract is nog niet aangesloten op aanmelden, opslag of Android-taken.
 */
final class BitwardenReplica {
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    enum Cloud {
        EU("api.bitwarden.eu"), VS("api.bitwarden.com");
        private final String host;
        Cloud(String host) { this.host = host; }
        URL syncUrl() throws IOException { return new URL("https", host, "/sync"); }
    }

    interface Transport {
        byte[] fetch(Cloud cloud, String accessToken) throws IOException;
    }

    private BitwardenReplica() {}

    static byte[] download(Cloud cloud, String accessToken) throws IOException {
        if (accessToken == null || !accessToken.matches("[a-zA-Z0-9._~+/-]{1,8192}={0,2}"))
            throw new IOException("Ongeldige sessie");
        HttpsURLConnection http = (HttpsURLConnection) cloud.syncUrl().openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(15000);
            http.setReadTimeout(20000);
            http.setRequestMethod("GET");
            http.setRequestProperty("Accept", "application/json");
            http.setRequestProperty("Authorization", "Bearer " + accessToken);
            http.setUseCaches(false);
            if (http.getResponseCode() != 200) throw new IOException("Bitwarden-synchronisatie niet beschikbaar");
            try (InputStream input = http.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (output.size() + n > MAX_BYTES) throw new IOException("Bitwarden-antwoord te groot");
                    output.write(buffer, 0, n);
                }
                return output.toByteArray();
            }
        } finally { http.disconnect(); }
    }

    /**
     * Levert uitsluitend de nieuwe complete selectie op. Bewaar die pas na succes; een
     * transport- of formaatfout mag de voorgaande kopie niet overschrijven.
     */
    static JSONObject fetch(Transport transport, Cloud cloud, String accessToken, UUID expectedAccount,
                            Set<UUID> selected) throws IOException {
        if (expectedAccount == null || selected == null || selected.isEmpty() || selected.contains(null))
            throw new IOException("Geen kluis of selectie gekoppeld");
        Set<UUID> allowed = new HashSet<>(selected);
        byte[] raw = transport.fetch(cloud, accessToken);
        if (raw == null || raw.length == 0 || raw.length > MAX_BYTES) throw new IOException("Onbruikbaar Bitwarden-antwoord");
        try {
            JSONObject reply = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject profile = reply.getJSONObject("profile");
            if (!expectedAccount.equals(id(profile.getString("id")))) throw new IOException("Andere Bitwarden-kluis");
            JSONArray ciphers = reply.getJSONArray("ciphers");
            JSONArray items = new JSONArray();
            Set<UUID> seen = new HashSet<>();
            for (int i = 0; i < ciphers.length(); i++) {
                JSONObject cipher = ciphers.getJSONObject(i);
                UUID itemId = id(cipher.getString("id"));
                if (!allowed.contains(itemId)) continue;
                if (!seen.add(itemId)) throw new IOException("Dubbele Bitwarden-regel");
                if (!cipher.has("organizationId") || !cipher.has("deletedDate") || !cipher.has("type"))
                    throw new IOException("Onbekend Bitwarden-formaat");
                if (!cipher.isNull("organizationId") || !cipher.isNull("deletedDate")
                        || (cipher.has("archivedDate") && !cipher.isNull("archivedDate")) || cipher.getInt("type") != 1) continue;

                // V2 verpakt extra velden, waaronder mogelijk TOTP, in één ondoorzichtige blob.
                // Zonder ontsleuteling in deze taak kan die blob niet binnen de selectiegrens blijven.
                if (cipher.has("data") && !cipher.isNull("data"))
                    throw new IOException("Dit Bitwarden-formaat vereist een nieuwe adapter");
                JSONObject item = new JSONObject().put("id", itemId.toString());
                encryptedField(cipher, item, "name");
                encryptedField(cipher, item, "key");
                JSONObject login = cipher.getJSONObject("login");
                JSONObject copy = new JSONObject();
                encryptedField(login, copy, "username");
                encryptedField(login, copy, "password");
                JSONArray uris = login.optJSONArray("uris");
                if (uris != null) {
                    JSONArray allowedUris = new JSONArray();
                    for (int j = 0; j < uris.length(); j++) {
                        JSONObject uri = new JSONObject();
                        encryptedField(uris.getJSONObject(j), uri, "uri");
                        allowedUris.put(uri);
                    }
                    copy.put("uris", allowedUris);
                }
                item.put("login", copy);
                items.put(item);
            }
            return new JSONObject().put("accountId", expectedAccount.toString()).put("items", items);
        } catch (JSONException | IllegalArgumentException ignored) {
            // Geef het antwoord of eventuele persoonsgegevens nooit door in de fouttekst.
            throw new IOException("Onbekend Bitwarden-formaat");
        }
    }

    private static UUID id(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        return id;
    }

    private static void encryptedField(JSONObject from, JSONObject to, String key) throws IOException, JSONException {
        if (!from.has(key) || from.isNull(key)) return;
        String s = from.getString(key);
        if (!s.matches("2\\.[A-Za-z0-9+/]{22}==\\|[A-Za-z0-9+/]+={0,2}\\|[A-Za-z0-9+/]{43}="))
            throw new IOException("Onbekend Bitwarden-versleutelingsformaat");
        to.put(key, s);
    }
}
