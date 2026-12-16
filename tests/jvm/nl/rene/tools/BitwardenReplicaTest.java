package nl.rene.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public final class BitwardenReplicaTest {
    private static final UUID ACCOUNT = id(1), ITEM = id(2), OTHER = id(3), ORG = id(4), TRASH = id(5),
            ARCHIVED = id(6), NOTE = id(7), DELETE = id(8);
    private static final String ENCRYPTED = "2.AAAAAAAAAAAAAAAAAAAAAA==|AAAAAAAAAAAAAAAAAAAAAA==|AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private static UUID id(int n) { return new UUID(0, n); }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static JSONObject row(UUID id) throws Exception {
        return new JSONObject().put("id", id.toString()).put("organizationId", JSONObject.NULL)
                .put("deletedDate", JSONObject.NULL).put("type", 1).put("name", ENCRYPTED)
                .put("notes", ENCRYPTED).put("attachments", new JSONArray().put("weglaten"))
                .put("login", new JSONObject().put("username", ENCRYPTED).put("password", ENCRYPTED)
                        .put("totp", "weglaten").put("passkeys", new JSONArray().put("weglaten"))
                        .put("uris", new JSONArray().put(new JSONObject().put("uri", ENCRYPTED).put("uriChecksum", "weglaten"))));
    }
    private static JSONObject unlock() throws Exception {
        return new JSONObject().put("masterPasswordUnlock", new JSONObject().put("salt", "iemand@voorbeeld.test")
                .put("masterKeyEncryptedUserKey", ENCRYPTED)
                .put("kdf", new JSONObject().put("kdfType", 1).put("iterations", 3).put("memory", 64).put("parallelism", 4)));
    }
    private static JSONObject response(JSONArray rows, UUID account) throws Exception {
        return new JSONObject().put("profile", new JSONObject().put("id", account.toString()).put("email", "weglaten")
                        .put("privateKey", ENCRYPTED).put("organizations", new JSONArray()
                                .put(new JSONObject().put("id", ORG.toString()).put("key", "4." + new String(new char[344]).replace('\0', 'A')))))
                .put("ciphers", rows).put("collections", new JSONArray().put("weglaten")).put("userDecryption", unlock());
    }
    private static JSONObject sync(JSONObject value) throws Exception {
        return BitwardenReplica.fetch((cloud, token) -> {
            check(cloud == BitwardenReplica.Cloud.EU && "testsessie".equals(token));
            return value.toString().getBytes(StandardCharsets.UTF_8);
        }, BitwardenReplica.Cloud.EU, "testsessie", ACCOUNT);
    }
    private interface Step { void run() throws Exception; }
    private static void refuses(Step task) throws Exception { refuses(task, null); }
    private static void refuses(Step task, String reden) throws Exception {
        try { task.run(); throw new AssertionError("Had de kopie moeten weigeren"); }
        catch (IOException expected) {
            check(!expected.getMessage().contains("weglaten"));
            if (reden != null) check(reden.equals(BitwardenReplica.reden(expected)));
        }
    }

    public static void main(String[] args) throws Exception {
        JSONArray rows = new JSONArray().put(row(ITEM).put("data", "{\"totp\":\"weglaten\"}"))
                .put(row(OTHER).put("organizationId", ORG.toString()))
                .put(row(TRASH).put("deletedDate", "datum")).put(row(ARCHIVED).put("archivedDate", "datum"))
                .put(row(NOTE).put("type", 2)).put(row(DELETE).put("name", "weglaten"));
        JSONObject zonderLogin = row(id(9)); zonderLogin.remove("login");
        rows.put(zonderLogin);
        JSONObject snapshot = sync(response(rows, ACCOUNT));
        JSONArray items = snapshot.getJSONArray("items");
        // Het veld "data" dat de server altijd meestuurt, laat de sync niet meer mislukken (en gaat niet mee).
        // Logins en notities (type 2, zonder loginvelden) gaan mee.
        check(items.length() == 3 && ITEM.toString().equals(items.getJSONObject(0).getString("id")));
        JSONObject notitie = items.getJSONObject(2);
        check(NOTE.toString().equals(notitie.getString("id")) && notitie.getInt("type") == 2 && !notitie.has("login")
                && ENCRYPTED.equals(notitie.getString("notes")));
        // Mappen: alleen versleutelde namen met een geldige id; "folders" zegt dat deze kopie mappen en notities kent.
        check(snapshot.getJSONObject("folders").length() == 0);
        JSONObject metMap = row(ITEM).put("folderId", OTHER.toString()).put("favorite", true);
        JSONObject r2 = response(new JSONArray().put(metMap), ACCOUNT).put("folders", new JSONArray()
                .put(new JSONObject().put("id", OTHER.toString()).put("name", ENCRYPTED))
                .put(new JSONObject().put("id", "geen-id").put("name", ENCRYPTED))
                .put(new JSONObject().put("id", ARCHIVED.toString()).put("name", "weglaten")));
        JSONObject s2 = sync(r2);
        check(s2.getJSONObject("folders").length() == 1 && ENCRYPTED.equals(s2.getJSONObject("folders").getString(OTHER.toString())));
        JSONObject i2 = s2.getJSONArray("items").getJSONObject(0);
        check(OTHER.toString().equals(i2.getString("folder")) && i2.getBoolean("fav"));
        check(!s2.toString().contains("weglaten") && !s2.toString().contains("geen-id"));
        check(ORG.toString().equals(items.getJSONObject(1).getString("org")) && !items.getJSONObject(0).has("org"));
        check(ENCRYPTED.equals(items.getJSONObject(0).getJSONObject("login").getString("password")));
        check(snapshot.getInt("skipped") == 2);
        check(!snapshot.toString().contains("weglaten") && !snapshot.toString().contains("testsessie"));
        JSONObject u = snapshot.getJSONObject("unlock");
        check(u.getString("key").equals(ENCRYPTED) && u.getJSONObject("kdf").getInt("type") == 1 && u.getJSONObject("kdf").getInt("memory") == 64);
        check(snapshot.getString("privateKey").equals(ENCRYPTED) && snapshot.getJSONObject("orgs").has(ORG.toString()));
        check(sync(response(new JSONArray(), ACCOUNT)).getJSONArray("items").length() == 0);
        // De 2FA-sleutel gaat versleuteld mee; in een onbekend formaat zonder, het item blijft.
        JSONObject metTotp = row(ITEM);
        metTotp.getJSONObject("login").put("totp", ENCRYPTED);
        JSONObject l = sync(response(new JSONArray().put(metTotp), ACCOUNT)).getJSONArray("items").getJSONObject(0).getJSONObject("login");
        check(ENCRYPTED.equals(l.getString("totp")));
        check(!items.getJSONObject(0).getJSONObject("login").has("totp"));

        refuses(() -> sync(response(rows, OTHER)), "andere-kluis");
        refuses(() -> sync(new JSONObject().put("profile", new JSONObject().put("id", ACCOUNT.toString()))));
        refuses(() -> sync(response(new JSONArray().put(row(ITEM)).put(row(ITEM)), ACCOUNT)), "formaat");
        JSONObject sso = response(new JSONArray(), ACCOUNT);
        sso.put("userDecryption", new JSONObject());
        refuses(() -> sync(sso), "geen-hoofdwachtwoord");
        check("inloggen".equals(BitwardenReplica.status(400, true)) && "inloggen".equals(BitwardenReplica.status(401, false))
                && "te-vaak".equals(BitwardenReplica.status(429, false)) && "server".equals(BitwardenReplica.status(500, false)));
        check("verbinding".equals(BitwardenReplica.reden(new java.net.UnknownHostException("x"))));
        refuses(() -> BitwardenReplica.download(BitwardenReplica.Cloud.EU, "token\r\nweglaten"));
        String form = BitwardenReplica.identityForm("user." + ACCOUNT, "abcdefghijk+12=", OTHER);
        check(form.contains("grant_type=client_credentials&scope=api") && form.contains("client_secret=abcdefghijk%2B12%3D") && form.contains("deviceType=0"));
        try { BitwardenReplica.personalAccount("organization." + ACCOUNT); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { }
        check("https://identity.bitwarden.eu/connect/token".equals(BitwardenReplica.Cloud.EU.identityUrl().toString()));
        check("https://identity.bitwarden.com/connect/token".equals(BitwardenReplica.Cloud.VS.identityUrl().toString()));
        check("https://api.bitwarden.eu/sync".equals(BitwardenReplica.Cloud.EU.syncUrl().toString()));
        check("https://api.bitwarden.com/sync".equals(BitwardenReplica.Cloud.VS.syncUrl().toString()));
    }
}
