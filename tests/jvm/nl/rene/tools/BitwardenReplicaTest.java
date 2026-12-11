package nl.rene.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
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
                .put("notes", "weglaten").put("attachments", new JSONArray().put("weglaten"))
                .put("login", new JSONObject().put("username", ENCRYPTED).put("password", ENCRYPTED)
                        .put("totp", "weglaten").put("passkeys", new JSONArray().put("weglaten"))
                        .put("uris", new JSONArray().put(new JSONObject().put("uri", ENCRYPTED).put("uriChecksum", "weglaten"))));
    }
    private static JSONObject response(JSONArray rows, UUID account) throws Exception {
        return new JSONObject().put("profile", new JSONObject().put("id", account.toString()).put("email", "weglaten"))
                .put("ciphers", rows).put("collections", new JSONArray().put("weglaten"));
    }
    private static JSONObject sync(JSONObject value, Set<UUID> select) throws Exception {
        return BitwardenReplica.fetch((cloud, token) -> {
            check(cloud == BitwardenReplica.Cloud.EU && "testsessie".equals(token));
            return value.toString().getBytes(StandardCharsets.UTF_8);
        }, BitwardenReplica.Cloud.EU, "testsessie", ACCOUNT, select);
    }
    private interface Step { void run() throws Exception; }
    private static void refuses(Step task) throws Exception {
        try { task.run(); throw new AssertionError("Had de kopie moeten weigeren"); }
        catch (IOException expected) { check(!expected.getMessage().contains("weglaten")); }
    }

    public static void main(String[] args) throws Exception {
        Set<UUID> selection = new HashSet<>(Arrays.asList(ITEM, ORG, TRASH, ARCHIVED, NOTE, DELETE));
        JSONArray rows = new JSONArray().put(row(ITEM)).put(row(OTHER))
                .put(row(ORG).put("organizationId", id(99).toString())).put(row(TRASH).put("deletedDate", "datum"))
                .put(row(ARCHIVED).put("archivedDate", "datum")).put(row(NOTE).put("type", 2));
        JSONObject snapshot = sync(response(rows, ACCOUNT), selection);
        JSONArray items = snapshot.getJSONArray("items");
        check(items.length() == 1 && ITEM.toString().equals(items.getJSONObject(0).getString("id")));
        check(ENCRYPTED.equals(items.getJSONObject(0).getJSONObject("login").getString("password")));
        check(!snapshot.toString().contains("weglaten") && !snapshot.toString().contains("testsessie"));
        check(sync(response(new JSONArray(), ACCOUNT), selection).getJSONArray("items").length() == 0);

        refuses(() -> sync(response(rows, OTHER), selection));
        refuses(() -> sync(new JSONObject().put("profile", new JSONObject().put("id", ACCOUNT.toString())), selection));
        refuses(() -> sync(response(new JSONArray().put(row(ITEM)).put(row(ITEM)), ACCOUNT), selection));
        refuses(() -> sync(response(new JSONArray().put(row(ITEM).put("name", "weglaten")), ACCOUNT), selection));
        refuses(() -> sync(response(new JSONArray().put(row(ITEM).put("data", ENCRYPTED)), ACCOUNT), selection));
        refuses(() -> {
            JSONObject missingScope = row(ITEM); missingScope.remove("organizationId");
            sync(response(new JSONArray().put(missingScope), ACCOUNT), selection);
        });
        refuses(() -> BitwardenReplica.download(BitwardenReplica.Cloud.EU, "token\r\nweglaten"));
        check(BitwardenReplica.selections(ITEM + ", " + OTHER + "; " + ITEM).size() == 2);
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
