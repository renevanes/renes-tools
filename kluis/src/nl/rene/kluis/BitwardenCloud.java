package nl.rene.kluis;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Eén afzonderlijke persoonlijke testkluis, alleen lezen. */
final class BitwardenCloud implements KluisBron {
    static final BitwardenCloud INSTANCE = new BitwardenCloud();
    private BitwardenCloud() {}
    @Override public String id() { return "bitwarden-cloud"; }

    static JSONObject instellingen(BitwardenReplica.Cloud cloud, String client, String secret, Set<UUID> selection) throws Exception {
        UUID device = UUID.randomUUID();
        BitwardenReplica.identityForm(client, secret, device);
        JSONArray items = new JSONArray();
        for (UUID id : selection) items.put(id.toString());
        if (items.length() < 1 || items.length() > 100) throw new IllegalArgumentException("Onjuiste selectie");
        return new JSONObject().put("cloud", cloud.name()).put("client", client).put("secret", secret)
                .put("device", device.toString()).put("selected", items);
    }

    @Override public JSONObject ophalen(JSONObject cfg) throws Exception {
        BitwardenReplica.Cloud cloud = BitwardenReplica.Cloud.valueOf(cfg.getString("cloud"));
        String client = cfg.getString("client");
        UUID account = BitwardenReplica.personalAccount(client);
        JSONArray raw = cfg.getJSONArray("selected");
        Set<UUID> selected = new LinkedHashSet<>();
        for (int i = 0; i < raw.length(); i++) selected.add(UUID.fromString(raw.getString(i)));
        String bearer = BitwardenReplica.token(cloud, client, cfg.getString("secret"), UUID.fromString(cfg.getString("device")));
        return BitwardenReplica.fetch(BitwardenReplica::download, cloud, bearer, account, selected);
    }
}
