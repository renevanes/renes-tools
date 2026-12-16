package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Export van Bitwarden lezen (gewoon, met een eigen wachtwoord, met het account versleuteld) en daarna de cloudkopie:
 * dezelfde items, geen dubbele, mappen en notities blijven. Alleen verzonnen gegevens.
 */
public final class BitwardenExportTest {
    private static final String MAP = "11111111-0000-4000-8000-000000000001", SUB = "11111111-0000-4000-8000-000000000002";
    private static final String LOGIN = "22222222-0000-4000-8000-000000000001", NOTITIE = "22222222-0000-4000-8000-000000000002",
            KAART = "22222222-0000-4000-8000-000000000003", LOS = "22222222-0000-4000-8000-000000000004";

    private static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    private interface Stap { void run() throws Exception; }

    private static void weigert(Stap s, String reden) throws Exception {
        try { s.run(); throw new AssertionError("had moeten weigeren: " + reden); }
        catch (BitwardenExport.Fout f) { check(reden.equals(f.reden), "reden " + f.reden + " i.p.v. " + reden); }
    }

    /** Een gewone export zoals Bitwarden hem maakt (verzonnen inhoud). */
    static JSONObject gewoon() throws Exception {
        JSONArray folders = new JSONArray()
                .put(new JSONObject().put("id", MAP).put("name", "Werk"))
                .put(new JSONObject().put("id", SUB).put("name", "Werk/Klanten"));
        JSONArray items = new JSONArray()
                .put(new JSONObject().put("id", LOGIN).put("organizationId", JSONObject.NULL).put("folderId", SUB).put("type", 1)
                        .put("name", "Fietsclub").put("notes", "lidnummer in de kast").put("favorite", true)
                        .put("fields", new JSONArray().put(new JSONObject().put("name", "extra").put("value", "x")))
                        .put("login", new JSONObject().put("username", "lid@voorbeeld.nl").put("password", "geheim-één")
                                .put("totp", "JBSWY3DPEHPK3PXP")
                                .put("uris", new JSONArray().put(new JSONObject().put("match", JSONObject.NULL).put("uri", "https://fietsclub.voorbeeld"))
                                        .put(new JSONObject().put("uri", JSONObject.NULL)))))
                .put(new JSONObject().put("id", NOTITIE).put("folderId", MAP).put("type", 2).put("name", "Alarmcode")
                        .put("notes", "1234 (verzonnen)").put("secureNote", new JSONObject().put("type", 0)))
                .put(new JSONObject().put("id", KAART).put("type", 3).put("name", "Pas").put("card", new JSONObject().put("number", "0000")))
                .put(new JSONObject().put("id", LOS).put("folderId", JSONObject.NULL).put("type", 1).put("name", "Bibliotheek")
                        .put("login", new JSONObject().put("username", "boekenwurm").put("password", "pw")))
                .put(new JSONObject().put("id", "geen-id").put("type", 1).put("name", "Kapot"))
                .put(new JSONObject().put("id", LOS).put("type", 1).put("name", "Dubbel"))
                .put(new JSONObject().put("id", "33333333-0000-4000-8000-000000000001").put("type", 1).put("name", "Oud")
                        .put("archivedDate", "2026-01-01T00:00:00Z"));
        return new JSONObject().put("encrypted", false).put("folders", folders).put("items", items);
    }

    private static WachtwoordLijst.Item vind(List<WachtwoordLijst.Item> l, String id) {
        for (WachtwoordLijst.Item i : l) if (id.equals(i.bronId)) return i;
        return null;
    }

    public static void main(String[] a) throws Exception {
        // Gewoon
        byte[] raw = ("\uFEFF" + gewoon().toString()).getBytes(StandardCharsets.UTF_8);
        JSONObject root = BitwardenExport.ontleed(raw);
        check(BitwardenExport.GEWOON.equals(BitwardenExport.soort(root)), "soort gewoon");
        BitwardenExport.Uitkomst u = BitwardenExport.lees(root, null, null);
        check(u.items.size() == 3 && u.overgeslagen == 4 && u.mappen == 2, "aantallen " + u.items.size() + "/" + u.overgeslagen);
        WachtwoordLijst.Item l = vind(u.items, LOGIN);
        check(l.titel.equals("Fietsclub") && l.gebruiker.equals("lid@voorbeeld.nl") && l.wachtwoord.equals("geheim-één")
                && l.totp.equals("JBSWY3DPEHPK3PXP") && l.websites.size() == 1 && l.map.equals("Werk/Klanten") && l.favoriet, "login");
        WachtwoordLijst.Item n = vind(u.items, NOTITIE);
        check(n.notitie.equals("1234 (verzonnen)") && n.wachtwoord.isEmpty() && n.map.equals("Werk"), "notitie");
        check(vind(u.items, LOS).map.isEmpty() && vind(u.items, LOS).titel.equals("Bibliotheek"), "zonder map, eerste telt");

        // CSV en rommel
        weigert(() -> BitwardenExport.ontleed("folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n,,login,a,,,,,,,"
                .getBytes(StandardCharsets.UTF_8)), "csv");
        weigert(() -> BitwardenExport.ontleed("hallo".getBytes(StandardCharsets.UTF_8)), "formaat");
        weigert(() -> BitwardenExport.soort(new JSONObject().put("encrypted", false)), "formaat");
        weigert(() -> BitwardenExport.ontleed(new byte[0]), "formaat");

        // Met een eigen wachtwoord (PBKDF2, zout zoals het er staat: met hoofdletters)
        char[] pw = "export wachtwoord ✓".toCharArray();
        String zout = "AbCdEfGhIjKlMnOp==";
        JSONObject kdf = new JSONObject().put("type", 0).put("iterations", 5000).put("memory", 0).put("parallelism", 0);
        byte[] sleutel = BitwardenKluis.oprekken(BitwardenKluis.afleiden(pw, zout, kdf));
        JSONObject beschermd = new JSONObject().put("encrypted", true).put("passwordProtected", true).put("salt", zout)
                .put("kdfType", 0).put("kdfIterations", 5000).put("kdfMemory", JSONObject.NULL).put("kdfParallelism", JSONObject.NULL)
                .put("encKeyValidation_DO_NOT_EDIT", BitwardenKluisTest.enc("aaaaaaaa-0000-4000-8000-000000000000", sleutel))
                .put("data", BitwardenKluisTest.enc(gewoon().toString(), sleutel));
        JSONObject br = BitwardenExport.ontleed(beschermd.toString().getBytes(StandardCharsets.UTF_8));
        check(BitwardenExport.WACHTWOORD.equals(BitwardenExport.soort(br)), "soort wachtwoord");
        BitwardenExport.Uitkomst u2 = BitwardenExport.lees(br, pw, null);
        check(u2.items.size() == 3 && vind(u2.items, LOGIN).wachtwoord.equals("geheim-één"), "beschermd gelezen");
        weigert(() -> BitwardenExport.lees(br, "fout".toCharArray(), null), "wachtwoord");
        weigert(() -> BitwardenExport.lees(br, new char[0], null), "wachtwoord");
        // Een export met het zout in kleine letters is een andere sleutel (geen e-mailadres): dus niet verlagen.
        check(!java.util.Arrays.equals(sleutel, BitwardenKluis.oprekken(BitwardenKluis.afleiden(pw, zout.toLowerCase(), kdf))), "zout zoals het staat");

        // Versleuteld met het account (de gebruikerssleutel), met een eigen sleutel per item
        byte[] gebruiker = BitwardenKluisTest.sleutel(), item = BitwardenKluisTest.sleutel();
        JSONObject acc = new JSONObject().put("encrypted", true).put("encKeyValidation_DO_NOT_EDIT", BitwardenKluisTest.enc("x", gebruiker))
                .put("folders", new JSONArray().put(new JSONObject().put("id", MAP).put("name", BitwardenKluisTest.enc("Thuis", gebruiker))))
                .put("items", new JSONArray()
                        .put(new JSONObject().put("id", LOGIN).put("type", 1).put("folderId", MAP)
                                .put("key", BitwardenKluisTest.enc(item, gebruiker))
                                .put("name", BitwardenKluisTest.enc("Router", item)).put("notes", JSONObject.NULL)
                                .put("login", new JSONObject().put("username", BitwardenKluisTest.enc("beheer", item))
                                        .put("password", BitwardenKluisTest.enc("p@ss", item))))
                        .put(new JSONObject().put("id", NOTITIE).put("type", 2).put("organizationId", MAP).put("name", "org")));
        check(BitwardenExport.ACCOUNT.equals(BitwardenExport.soort(acc)), "soort account");
        BitwardenExport.Uitkomst u3 = BitwardenExport.lees(acc, null, gebruiker);
        check(u3.items.size() == 1 && u3.overgeslagen == 1 && vind(u3.items, LOGIN).gebruiker.equals("beheer")
                && vind(u3.items, LOGIN).map.equals("Thuis"), "account gelezen");
        weigert(() -> BitwardenExport.lees(acc, null, BitwardenKluisTest.sleutel()), "sleutel");
        weigert(() -> BitwardenExport.lees(acc, null, null), "sleutel");

        samenMetCloud(u, gebruiker);
        System.out.println("BitwardenExportTest OK");
    }

    /** Eerst de export, daarna de cloud: dezelfde items, geen dubbele; een oude kopie haalt niets weg en laat de mappen. */
    static void samenMetCloud(BitwardenExport.Uitkomst export, byte[] gebruiker) throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Uitkomst e = k.samenvoegen(WachtwoordKluis.BITWARDEN, export.items, null, 1000, true);
        check(e.nieuw == 3 && k.items.size() == 3, "export in de kluis");
        WachtwoordKluis.Item fiets = null;
        for (WachtwoordKluis.Item i : k.items) if (LOGIN.equals(i.bronId)) fiets = i;
        check(fiets != null && fiets.favoriet && fiets.map.equals("Werk/Klanten") && WachtwoordKluis.BITWARDEN.equals(fiets.herkomst), "export-item");
        // Nog eens dezelfde export: niets nieuws.
        check(k.samenvoegen(WachtwoordKluis.BITWARDEN, export.items, null, 1500, true).nieuw == 0 && k.items.size() == 3, "tweede keer");

        // Een nieuwe kopie die ouder is dan de export (opgehaald vóór het importeren): haalt de geïmporteerde items niet weg.
        JSONObject vroeg = kopie(gebruiker, true).put("updated", 500);
        WachtwoordKluis.Uitkomst v = k.bitwardenKopie(BitwardenKluis.regels(vroeg, gebruiker, new int[1]), vroeg, 1800);
        check(v.weg == 0 && k.items.size() == 3, "kopie van vóór de export: " + v.tekst());
        // Een map waarvan de naam niet te openen is: het item houdt zijn map.
        JSONObject kapot = kopie(gebruiker, true).put("updated", 500);
        kapot.getJSONObject("folders").put(SUB, BitwardenKluisTest.enc("x", BitwardenKluisTest.sleutel()));
        k.bitwardenKopie(BitwardenKluis.regels(kapot, gebruiker, new int[1]), kapot, 1900);
        check(fiets.map.equals("Werk/Klanten"), "onleesbare mapnaam");
        // Een oude cloudkopie (zonder "folders", alleen logins): niets weg, mappen blijven.
        JSONObject oud = kopie(gebruiker, false);
        List<BitwardenKluis.Regel> rOud = BitwardenKluis.regels(oud, gebruiker, new int[1]);
        WachtwoordKluis.Uitkomst o = k.bitwardenKopie(rOud, oud, 2000);
        check(o.weg == 0 && o.nieuw == 0 && k.items.size() == 3 && fiets.map.equals("Werk/Klanten"), "oude kopie: " + o.tekst() + " " + k.items.size() + " " + fiets.map + " " + fiets.bron);

        // De nieuwe cloudkopie met mappen en notities: alles gelijk, dus niets veranderd; de bibliotheek is uit de cloud.
        // Opgehaald na het importeren (updated 1200 > gemaakt 1000): wat niet in de cloud staat, gaat wel weg.
        JSONObject nieuw = kopie(gebruiker, true).put("updated", 1200);
        List<BitwardenKluis.Regel> rNieuw = BitwardenKluis.regels(nieuw, gebruiker, new int[1]);
        WachtwoordKluis.Uitkomst c = k.bitwardenKopie(rNieuw, nieuw, 3000);
        check(c.nieuw == 0 && c.bijgewerkt == 0 && c.weg == 1 && k.items.size() == 2, "nieuwe kopie: " + c.tekst());
        check(fiets.map.equals("Werk/Klanten") && fiets.versies.isEmpty(), "zelfde inhoud, geen versie");
    }

    /** Een cloudkopie (zoals BitwardenReplica hem bewaart) met Fietsclub en de notitie, versleuteld met de gebruikerssleutel. */
    static JSONObject kopie(byte[] g, boolean nieuw) throws Exception {
        JSONArray items = new JSONArray().put(new JSONObject().put("id", LOGIN).put("folder", SUB).put("fav", true)
                .put("name", BitwardenKluisTest.enc("Fietsclub", g)).put("notes", BitwardenKluisTest.enc("lidnummer in de kast", g))
                .put("login", new JSONObject().put("username", BitwardenKluisTest.enc("lid@voorbeeld.nl", g))
                        .put("password", BitwardenKluisTest.enc("geheim-één", g)).put("totp", BitwardenKluisTest.enc("JBSWY3DPEHPK3PXP", g))
                        .put("uris", new JSONArray().put(new JSONObject().put("uri", BitwardenKluisTest.enc("https://fietsclub.voorbeeld", g))))));
        JSONObject k = new JSONObject().put("items", items);
        if (nieuw) {
            items.put(new JSONObject().put("id", NOTITIE).put("type", 2).put("folder", MAP)
                    .put("name", BitwardenKluisTest.enc("Alarmcode", g)).put("notes", BitwardenKluisTest.enc("1234 (verzonnen)", g)));
            k.put("folders", new JSONObject().put(MAP, BitwardenKluisTest.enc("Werk", g)).put(SUB, BitwardenKluisTest.enc("Werk/Klanten", g)));
        }
        return k;
    }
}
