package nl.rene.tools;

import java.io.IOException;
import java.util.UUID;
import org.json.JSONObject;

/**
 * Draagbare Bitwarden-koppeling, alleen in het versleutelde onderdeel Alle appgegevens. Geen netwerk. Gaat mee: de
 * koppeling (API-sleutel, regio, vanzelf ophalen) en, als Rene "vanzelf bijwerken" aanzette, de gebruikerssleutel van
 * Bitwarden (keuze van Rene, 16-12-2026: na terugzetten werkt het meteen weer; de wachtwoorden zelf staan al in dezelfde
 * versleutelde back-up). De kopie van de kluis gaat niet mee: die is opnieuw op te halen.
 */
final class BitwardenBackup {
    static final String FIELD = "bitwarden";
    static final String READY = "_bitwarden";
    private static final String FORMAT = "rt-bitwarden-backup";
    static final int VERSIE = 3;

    private BitwardenBackup() {}

    /** {@code sleutel}: de gebruikerssleutel als 128 hexcijfers, of null. */
    static JSONObject snapshot(JSONObject config, String sleutel) throws Exception {
        JSONObject out = new JSONObject().put("format", FORMAT).put("version", VERSIE).put("linked", config != null);
        if (config != null) out.put("config", config);
        if (config != null && sleutel != null) out.put("sleutel", sleutel);
        return clean(out, null);
    }

    /** Bij terugzetten een nieuwe installatie-identificatie; een oudere back-up (versie 1 of 2) levert alleen de koppeling. */
    static JSONObject clean(JSONObject in, UUID newDevice) throws IOException {
        try {
            int version = in == null ? 0 : in.optInt("version");
            if (in == null || !FORMAT.equals(in.optString("format")) || version < 1 || version > VERSIE
                    || !(in.opt("linked") instanceof Boolean)) throw invalid();
            boolean linked = in.getBoolean("linked");
            JSONObject out = new JSONObject().put("format", FORMAT).put("version", VERSIE).put("linked", linked);
            if (!linked) return out;
            JSONObject c = in.getJSONObject("config");
            String client = c.getString("client"), secret = c.getString("secret");
            UUID oldDevice = BitwardenReplica.id(c.getString("device"));
            UUID device = newDevice == null ? oldDevice : newDevice;
            BitwardenReplica.checkCredentials(client, secret);
            BitwardenReplica.Cloud cloud = BitwardenReplica.Cloud.valueOf(c.getString("cloud"));
            // Versie 3 houdt "vanzelf ophalen" aan; een oudere back-up zette het bij terugzetten uit.
            boolean auto = c.optBoolean("auto") && (newDevice == null || version >= 3);
            out.put("config", new JSONObject().put("client", client).put("secret", secret).put("cloud", cloud.name())
                    .put("device", device.toString()).put("auto", auto));
            if (version >= 3 && in.has("sleutel")) {
                String k = in.getString("sleutel");
                if (!k.matches("[0-9a-f]{128}")) throw invalid();
                out.put("sleutel", k);
            }
            return out;
        } catch (Exception ignored) {
            // Geen gegevens, sleutels of aangeleverde JSON in een foutmelding.
            throw invalid();
        }
    }

    private static IOException invalid() { return new IOException("De Bitwarden-koppeling in de backup is niet te lezen"); }
}
