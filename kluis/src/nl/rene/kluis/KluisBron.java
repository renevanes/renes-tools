package nl.rene.kluis;

import org.json.JSONObject;

/** Een provider haalt alleen op. Kopie, planning en vergrendeling blijven van René Kluis. */
interface KluisBron {
    String id();
    JSONObject ophalen(JSONObject instellingen) throws Exception;

    static KluisBron voor(String id) {
        if (BitwardenCloud.INSTANCE.id().equals(id)) return BitwardenCloud.INSTANCE;
        throw new IllegalArgumentException("Onbekende kluisbron");
    }
}
