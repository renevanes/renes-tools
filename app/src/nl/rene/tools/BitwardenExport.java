package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Leest een export van Bitwarden (JSON) voor de eigen wachtwoordkluis (wens van Rene, 16-12-2026: eenmalig importeren,
 * daarna bijhouden vanuit Bitwarden Cloud). Drie soorten: gewoon (leesbaar), met een eigen wachtwoord versleuteld, of
 * versleuteld met het account (dan de gebruikerssleutel van Bitwarden). Zuiver, zonder Android; alles alleen in het geheugen.
 * Logins en notities (zoals de cloudkopie), met map, 2FA-sleutel, websites en favoriet; de id is die van Bitwarden zelf,
 * dus de latere sync vindt dezelfde items terug. Kaarten, identiteiten en SSH-sleutels tellen als overgeslagen.
 */
final class BitwardenExport {
    static final int MAX_BYTES = 16 * 1024 * 1024, MAX_ITEMS = 20_000, MAX_MAPPEN = 2000, MAX_SITES = 20;
    static final String GEWOON = "gewoon", WACHTWOORD = "wachtwoord", ACCOUNT = "account";
    private static final String CONTROLE = "encKeyValidation_DO_NOT_EDIT";

    private BitwardenExport() {}

    /** Vaste reden: formaat, csv, te-groot, wachtwoord, sleutel (account-export met een andere sleutel), instelling, geheugen. */
    static final class Fout extends Exception {
        final String reden;
        Fout(String reden) { super(reden); this.reden = reden; }
    }

    static final class Uitkomst {
        final List<WachtwoordLijst.Item> items = new ArrayList<>();
        /** Kaarten, identiteiten, SSH-sleutels, items zonder id of die niet te lezen waren. */
        int overgeslagen;
        int mappen;
    }

    /** Het bestand als JSON; "csv" als het een CSV-export is (die heeft geen id's, dus later dubbel). */
    static JSONObject ontleed(byte[] raw) throws Fout {
        if (raw == null || raw.length == 0) throw new Fout("formaat");
        if (raw.length > MAX_BYTES) throw new Fout("te-groot");
        String t = new String(raw, StandardCharsets.UTF_8);
        if (t.startsWith("\uFEFF")) t = t.substring(1);
        t = t.trim();
        if (!t.startsWith("{")) {
            String eerste = t.split("\n", 2)[0].toLowerCase(java.util.Locale.ROOT);
            throw new Fout(eerste.contains("login_uri") || eerste.contains("login_password") ? "csv" : "formaat");
        }
        try { return new JSONObject(t); }
        catch (Exception e) { throw new Fout("formaat"); }
    }

    /** Welk soort export, zonder iets te ontsleutelen. */
    static String soort(JSONObject root) throws Fout {
        if (root == null) throw new Fout("formaat");
        if (!root.optBoolean("encrypted")) {
            if (root.optJSONArray("items") == null) throw new Fout("formaat");
            return GEWOON;
        }
        if (root.optBoolean("passwordProtected")) {
            if (root.optString("data", "").isEmpty() || root.optString("salt", "").isEmpty()) throw new Fout("formaat");
            return WACHTWOORD;
        }
        if (root.optJSONArray("items") == null || root.optString(CONTROLE, "").isEmpty()) throw new Fout("formaat");
        return ACCOUNT;
    }

    /** Leest de export: {@code wachtwoord} voor een export met een eigen wachtwoord, {@code gebruiker} voor een account-export. */
    static Uitkomst lees(JSONObject root, char[] wachtwoord, byte[] gebruiker) throws Fout {
        String soort = soort(root);
        if (GEWOON.equals(soort)) return items(root, null);
        if (ACCOUNT.equals(soort)) {
            if (gebruiker == null || gebruiker.length != 64) throw new Fout("sleutel");
            controleer(root, gebruiker, "sleutel");
            return items(root, gebruiker);
        }
        if (wachtwoord == null || wachtwoord.length == 0) throw new Fout("wachtwoord");
        byte[] sleutel = sleutel(root, wachtwoord);
        byte[] data = null;
        try {
            controleer(root, sleutel, "wachtwoord");
            data = open(root.optString("data", ""), sleutel, "wachtwoord");
            JSONObject binnen;
            try { binnen = new JSONObject(new String(data, StandardCharsets.UTF_8)); }
            catch (Exception e) { throw new Fout("formaat"); }
            if (binnen.optBoolean("encrypted")) throw new Fout("formaat");
            return items(binnen, null);
        } finally {
            Arrays.fill(sleutel, (byte) 0);
            if (data != null) Arrays.fill(data, (byte) 0);
        }
    }

    /** Sleutel van een export met een eigen wachtwoord: KDF zoals het account, het zout zoals het er staat, dan oprekken. */
    static byte[] sleutel(JSONObject root, char[] wachtwoord) throws Fout {
        JSONObject kdf;
        try {
            kdf = new JSONObject().put("type", root.optInt("kdfType", -1)).put("iterations", root.optInt("kdfIterations", 0))
                    .put("memory", root.optInt("kdfMemory", 0)).put("parallelism", root.optInt("kdfParallelism", 0));
        } catch (Exception e) { throw new Fout("formaat"); }
        byte[] hoofd;
        try { hoofd = BitwardenKluis.afleiden(wachtwoord, root.optString("salt", ""), kdf); }
        catch (BitwardenKluis.Fout e) { throw new Fout(e.reden); }
        try { return BitwardenKluis.oprekken(hoofd); }
        catch (BitwardenKluis.Fout e) { throw new Fout("formaat"); }
        finally { Arrays.fill(hoofd, (byte) 0); }
    }

    private static void controleer(JSONObject root, byte[] sleutel, String fout) throws Fout {
        byte[] b = open(root.optString(CONTROLE, ""), sleutel, fout);
        Arrays.fill(b, (byte) 0);
    }

    private static byte[] open(String enc, byte[] sleutel, String fout) throws Fout {
        try { return BitwardenKluis.open(enc, sleutel); }
        catch (BitwardenKluis.Fout e) { throw new Fout("wachtwoord".equals(e.reden) ? fout : "formaat"); }
    }

    /** Tekst van een veld: leesbaar, of versleuteld met {@code sleutel} (account-export). */
    private static String veld(JSONObject o, String naam, byte[] sleutel) throws Fout {
        Object v = o == null ? null : o.opt(naam);
        if (!(v instanceof String)) return "";
        String s = (String) v;
        if (sleutel == null) return s;
        if (s.isEmpty()) return "";
        try { return BitwardenKluis.tekst(s, sleutel); }
        catch (BitwardenKluis.Fout e) { throw new Fout("formaat"); }
    }

    /** De id zoals de cloudkopie hem schrijft (UUID in kleine letters), of null. */
    static String id(Object v) {
        if (!(v instanceof String)) return null;
        try {
            UUID u = UUID.fromString((String) v);
            return u.toString().equalsIgnoreCase((String) v) ? u.toString() : null;
        } catch (IllegalArgumentException e) { return null; }
    }

    private static Uitkomst items(JSONObject root, byte[] sleutel) throws Fout {
        Uitkomst u = new Uitkomst();
        Map<String, String> mappen = new HashMap<>();
        JSONArray f = root.optJSONArray("folders");
        for (int i = 0; f != null && i < f.length() && mappen.size() < MAX_MAPPEN; i++) {
            JSONObject m = f.optJSONObject(i);
            String id = m == null ? null : id(m.opt("id"));
            if (id == null) continue;
            String naam;
            try { naam = veld(m, "name", sleutel); } catch (Fout e) { naam = ""; }
            mappen.put(id, naam);
        }
        u.mappen = mappen.size();
        JSONArray a = root.optJSONArray("items");
        if (a == null) throw new Fout("formaat");
        Set<String> gezien = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject it = a.optJSONObject(i);
            String id = it == null ? null : id(it.opt("id"));
            int type = it == null ? 0 : it.optInt("type");
            if (id == null || (type != 1 && type != 2) || u.items.size() >= MAX_ITEMS || !gezien.add(id)) { u.overgeslagen++; continue; }
            // Zoals de cloudkopie: geen verwijderde of gearchiveerde items (anders gaan ze bij de sync heen en weer).
            if ((it.has("deletedDate") && !it.isNull("deletedDate")) || (it.has("archivedDate") && !it.isNull("archivedDate"))) {
                u.overgeslagen++; continue;
            }
            byte[] eigen = null;
            try {
                byte[] s = sleutel;
                if (sleutel != null) {
                    // Een account-export: items van een organisatie zijn met een andere sleutel versleuteld.
                    if (it.has("organizationId") && !it.isNull("organizationId")) { u.overgeslagen++; continue; }
                    String k = it.optString("key", "");
                    if (!k.isEmpty() && !"null".equals(k)) {
                        eigen = open(k, sleutel, "formaat");
                        if (eigen.length != 64) throw new Fout("formaat");
                        s = eigen;
                    }
                }
                JSONObject login = type == 1 ? it.optJSONObject("login") : null;
                List<String> sites = new ArrayList<>();
                JSONArray uris = login == null ? null : login.optJSONArray("uris");
                for (int j = 0; uris != null && j < uris.length() && sites.size() < MAX_SITES; j++) {
                    String uri = veld(uris.optJSONObject(j), "uri", s);
                    if (!uri.isEmpty()) sites.add(uri);
                }
                WachtwoordLijst.Item w = new WachtwoordLijst.Item(veld(it, "name", s), veld(login, "username", s),
                        veld(login, "password", s), veld(it, "notes", s), java.util.Collections.unmodifiableList(sites));
                w.bronId = id;
                w.totp = veld(login, "totp", s);
                String map = id(it.opt("folderId"));
                w.map = map != null && mappen.containsKey(map) ? mappen.get(map) : "";
                w.favoriet = it.optBoolean("favorite");
                u.items.add(w);
            } catch (Fout e) {
                u.overgeslagen++;
            } finally { if (eigen != null) Arrays.fill(eigen, (byte) 0); }
        }
        return u;
    }
}
