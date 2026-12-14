package nl.rene.tools;

import java.io.IOException;
import java.util.UUID;
import org.json.JSONObject;

/**
 * Draagbare Bitwarden-koppeling, alleen in het versleutelde onderdeel Alle appgegevens. Geen netwerk. De kopie van de kluis
 * gaat niet mee: die is opnieuw op te halen (Nu synchroniseren of de achtergrondtaak).
 */
final class BitwardenBackup {
    static final String FIELD = "bitwarden";
    static final String READY = "_bitwarden";
    private static final String FORMAT = "rt-bitwarden-backup";

    private BitwardenBackup() {}

    static JSONObject snapshot(JSONObject config, JSONObject copy) throws Exception {
        JSONObject out = new JSONObject().put("format", FORMAT).put("version", 2).put("linked", config != null);
        if (config != null) out.put("config", config);
        return clean(out, null);
    }

    /** Bij terugzetten een nieuwe installatie-identificatie; een oudere back-up (versie 1) levert alleen de koppeling. */
    static JSONObject clean(JSONObject in, UUID newDevice) throws IOException {
        try {
            int version = in == null ? 0 : in.optInt("version");
            if (in == null || !FORMAT.equals(in.optString("format")) || (version != 1 && version != 2)
                    || !(in.opt("linked") instanceof Boolean)) throw invalid();
            boolean linked = in.getBoolean("linked");
            JSONObject out = new JSONObject().put("format", FORMAT).put("version", 2).put("linked", linked);
            if (!linked) return out;
            JSONObject c = in.getJSONObject("config");
            String client = c.getString("client"), secret = c.getString("secret");
            UUID oldDevice = BitwardenReplica.id(c.getString("device"));
            UUID device = newDevice == null ? oldDevice : newDevice;
            BitwardenReplica.checkCredentials(client, secret);
            BitwardenReplica.Cloud cloud = BitwardenReplica.Cloud.valueOf(c.getString("cloud"));
            return out.put("config", new JSONObject().put("client", client).put("secret", secret).put("cloud", cloud.name())
                    .put("device", device.toString()).put("auto", newDevice == null && c.optBoolean("auto")));
        } catch (Exception ignored) {
            // Geen gegevens, sleutels of aangeleverde JSON in een foutmelding.
            throw invalid();
        }
    }

    private static IOException invalid() { return new IOException("De Bitwarden-koppeling in de backup is niet te lezen"); }
}
