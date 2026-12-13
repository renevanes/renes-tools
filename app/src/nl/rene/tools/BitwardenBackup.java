package nl.rene.tools;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Draagbare Bitwarden-toestand, alleen in het versleutelde onderdeel Alle appgegevens. Geen netwerk. */
final class BitwardenBackup {
    static final String FIELD = "bitwarden";
    static final String READY = "_bitwarden";
    private static final String FORMAT = "rt-bitwarden-backup";
    private static final int MAX_COPY_CHARS = 12 * 1024 * 1024;

    private BitwardenBackup() {}

    static JSONObject snapshot(JSONObject config, JSONObject copy) throws Exception {
        JSONObject out = new JSONObject().put("format", FORMAT).put("version", 1).put("linked", config != null);
        if (config != null) {
            out.put("config", config);
            if (copy != null && config.optString("device").equals(copy.optString("device"))) out.put("copy", copy);
        }
        return clean(out, null);
    }

    /** Bij terugzetten een nieuwe installatie-identificatie en geen automatische verbinding. */
    static JSONObject clean(JSONObject in, UUID newDevice) throws IOException {
        try {
            if (in == null || !FORMAT.equals(in.optString("format")) || in.getInt("version") != 1
                    || !(in.opt("linked") instanceof Boolean)) throw invalid();
            boolean linked = in.getBoolean("linked");
            JSONObject out = new JSONObject().put("format", FORMAT).put("version", 1).put("linked", linked);
            if (!linked) return out;
            JSONObject c = in.getJSONObject("config");
            String client = c.getString("client"), secret = c.getString("secret");
            UUID account = BitwardenReplica.personalAccount(client);
            UUID oldDevice = BitwardenReplica.id(c.getString("device"));
            UUID device = newDevice == null ? oldDevice : newDevice;
            BitwardenReplica.checkCredentials(client, secret);
            BitwardenReplica.Cloud cloud = BitwardenReplica.Cloud.valueOf(c.getString("cloud"));
            JSONArray selected = c.getJSONArray("selected");
            if (selected.length() < 1 || selected.length() > 100) throw invalid();
            Set<UUID> wanted = new HashSet<>();
            JSONArray ids = new JSONArray();
            for (int i = 0; i < selected.length(); i++) {
                UUID id = BitwardenReplica.id(selected.getString(i));
                if (!wanted.add(id)) throw invalid();
                ids.put(id.toString());
            }
            out.put("config", new JSONObject().put("client", client).put("secret", secret).put("cloud", cloud.name())
                    .put("device", device.toString()).put("selected", ids).put("auto", newDevice == null && c.optBoolean("auto")));
            if (!in.has("copy")) return out;
            JSONObject copy = in.getJSONObject("copy");
            if (!oldDevice.equals(BitwardenReplica.id(copy.getString("device")))
                    || !account.equals(BitwardenReplica.id(copy.getString("accountId")))
                    || copy.toString().length() > MAX_COPY_CHARS) throw invalid();
            JSONArray items = copy.getJSONArray("items"), clean = new JSONArray();
            if (items.length() > wanted.size()) throw invalid();
            Set<UUID> seen = new HashSet<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                UUID id = BitwardenReplica.id(item.getString("id"));
                if (!wanted.contains(id) || !seen.add(id)) throw invalid();
                JSONObject login = item.getJSONObject("login");
                JSONObject cleanLogin = new JSONObject(), cleaned = new JSONObject().put("id", id.toString());
                BitwardenReplica.encryptedField(item, cleaned, "name");
                BitwardenReplica.encryptedField(item, cleaned, "key");
                BitwardenReplica.encryptedField(login, cleanLogin, "username");
                BitwardenReplica.encryptedField(login, cleanLogin, "password");
                JSONArray uris = login.optJSONArray("uris");
                if (uris != null) {
                    JSONArray cleanUris = new JSONArray();
                    for (int k = 0; k < uris.length(); k++) {
                        JSONObject uri = new JSONObject();
                        BitwardenReplica.encryptedField(uris.getJSONObject(k), uri, "uri");
                        cleanUris.put(uri);
                    }
                    cleanLogin.put("uris", cleanUris);
                }
                clean.put(cleaned.put("login", cleanLogin));
            }
            long updated = copy.getLong("updated");
            if (updated < 0) throw invalid();
            return out.put("copy", new JSONObject().put("accountId", account.toString()).put("device", device.toString())
                    .put("updated", updated).put("items", clean));
        } catch (Exception ignored) {
            // Geen gegevens, sleutels of aangeleverde JSON in een foutmelding.
            throw invalid();
        }
    }

    private static IOException invalid() { return new IOException("De Bitwarden-koppeling in de backup is niet te lezen"); }
}
