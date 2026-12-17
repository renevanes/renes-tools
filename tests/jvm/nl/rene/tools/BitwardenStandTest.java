package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * De stand van de Bitwarden-koppeling komt uit een kleine samenvatting, zodat het scherm niet op de hoofddraad de hele
 * kopie ontsleutelt (Prestaties en stabiliteit, 17-12-2026). Alleen verzonnen gegevens.
 */
public final class BitwardenStandTest {
    private static void check(boolean ok, String wat) {
        if (!ok) throw new AssertionError(wat);
    }

    private static JSONObject item(String id, String naam) throws Exception {
        return new JSONObject().put("id", id).put("type", 1).put("name", naam);
    }

    public static void main(String[] a) throws Exception {
        JSONObject copy = new JSONObject().put("device", "bbbbbbbb-2222-4333-8444-555555555555").put("skipped", 2)
                .put("updated", 1_700_000_000_000L).put("unlock", new JSONObject().put("kdf", 0))
                .put("items", new JSONArray().put(item("a", "2.AAA|BBB|CCC")).put(item("b", "2.DDD|EEE|FFF")));
        JSONObject s = BitwardenLocal.samenvatting(copy);
        check(s.getInt("count") == 2 && s.getInt("skipped") == 2 && s.getBoolean("unlock"), "aantallen");
        check(s.getLong("updated") == 1_700_000_000_000L && s.getString("device").equals(copy.getString("device")), "tijd en toestel");
        check(s.getString("fingerprint").matches("[0-9a-f]{8}"), "vingerafdruk");
        // Dezelfde items in een andere volgorde: dezelfde vingerafdruk; een ander item: een andere
        JSONObject omgekeerd = new JSONObject(copy.toString()).put("items", new JSONArray().put(item("b", "2.DDD|EEE|FFF")).put(item("a", "2.AAA|BBB|CCC")));
        check(BitwardenLocal.samenvatting(omgekeerd).getString("fingerprint").equals(s.getString("fingerprint")), "volgorde telt niet");
        JSONObject anders = new JSONObject(copy.toString()).put("items", new JSONArray().put(item("a", "2.XXX|BBB|CCC")));
        check(!BitwardenLocal.samenvatting(anders).getString("fingerprint").equals(s.getString("fingerprint")), "ander item");
        // De samenvatting bevat geen inhoud van items
        check(!s.toString().contains("AAA") && !s.has("items") && s.opt("unlock") instanceof Boolean, "geen inhoud");
        // Zonder ontgrendelgegevens of items
        JSONObject leeg = BitwardenLocal.samenvatting(new JSONObject().put("device", "x"));
        check(leeg.getInt("count") == 0 && !leeg.getBoolean("unlock"), "lege kopie");

        // Een bewaarde samenvatting telt alleen zolang het bestand van de kopie precies zo op schijf staat
        JSONObject info = new JSONObject(s.toString()).put("len", 4096).put("mtime", 1234L);
        check(BitwardenLocal.infoPast(info, 4096, 1234L), "past");
        check(!BitwardenLocal.infoPast(info, 4097, 1234L), "andere lengte");
        check(!BitwardenLocal.infoPast(info, 4096, 1235L), "later geschreven");
        check(!BitwardenLocal.infoPast(info, 0, 0), "geen kopie");
        check(!BitwardenLocal.infoPast(null, 4096, 1234L), "geen samenvatting");
        check(!BitwardenLocal.infoPast(new JSONObject(s.toString()), 4096, 1234L), "samenvatting zonder stempel");
        System.out.println("BitwardenStandTest geslaagd");
    }
}
