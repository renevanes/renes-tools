package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Beveiligingscheck: de lijst met bekende stalkerware lezen, bevindingen afleiden en de bron voor Signalen. Alle gegevens zijn verzonnen. */
public final class BeveiligingTest {
    private static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    private static final long NU = 1_796_000_000_000L; // eind november 2026
    private static final String CERT = "31A6ECECD97CF39BC4126B8745CD94A7C30BF81C";

    private static JSONObject app(String pkg, String naam) throws Exception {
        return new JSONObject().put("pkg", pkg).put("naam", naam).put("systeem", false).put("installer", "com.android.vending").put("icoon", true)
                .put("rechten", new JSONArray()).put("vraagt", new JSONArray()).put("certs", new JSONArray());
    }

    private static JSONArray rechten(String... r) { JSONArray a = new JSONArray(); for (String x : r) a.put(x); return a; }

    private static JSONObject vind(JSONArray bev, String id) {
        for (int i = 0; i < bev.length(); i++) if (id.equals(bev.optJSONObject(i).optString("id"))) return bev.optJSONObject(i);
        return null;
    }

    private static Beveiliging.Lijst lijst() {
        StringBuilder y = new StringBuilder("# kopregel\n- name: TheTruthSpy\n  names:\n  - Copy9\n  type: stalkerware\n  packages:\n  - com.systemservice\n  - com.fone\n  certificates:\n  - " + CERT
                + "\n  websites:\n  - copy9.com\n  c2:\n    ips:\n    - 69.64.74.239\n    domains:\n    - media-sync-a.copy9.com\n");
        for (int i = 0; i < 45; i++) {
            y.append("- name: Voorbeeld").append(i).append("\n  type: stalkerware\n  packages:\n");
            for (int j = 0; j < 4; j++) y.append("  - com.voorbeeld").append(i).append(".app").append(j).append('\n');
        }
        return Beveiliging.leesLijst(y.toString());
    }

    private static void lijstTests() throws Exception {
        Beveiliging.Lijst l = lijst();
        check(l.bruikbaar() && l.apps == 46 && l.pakketten.size() == 182, "lijst gelezen: " + l.apps + " apps, " + l.pakketten.size() + " pakketten");
        check("TheTruthSpy".equals(l.pakketten.get("com.systemservice")) && "TheTruthSpy".equals(l.certificaten.get(CERT)), "pakket en certificaat horen bij de naam");
        check(!l.pakketten.containsKey("copy9.com") && !l.pakketten.containsKey("media-sync-a.copy9.com") && !l.pakketten.containsKey("Copy9"), "websites, servers en namen zijn geen pakketten");
        Beveiliging.Lijst groter = new Beveiliging.Lijst();
        for (int i = 0; i < 400; i++) groter.pakketten.put("a.b" + i, "x");
        check(l.bruikbaarNaast(null) && l.bruikbaarNaast(l) && !l.bruikbaarNaast(groter), "een download die veel kleiner is dan de meegeleverde lijst telt niet");
        check(!Beveiliging.leesLijst("").bruikbaar() && !Beveiliging.leesLijst(null).bruikbaar() && !Beveiliging.leesLijst("<html>404</html>").bruikbaar(), "een lege of verkeerde download is niet bruikbaar");
        Beveiliging.Lijst raar = Beveiliging.leesLijst("- name: \"Met aanhaling\" # opmerking\n  packages:\n  - 'com.met.aanhaling'\n  - geen pakket\n  - ../../etc/passwd\n  - <script>\n  certificates:\n  - abc\n  - " + CERT.toLowerCase() + "\r\n");
        check(raar.pakketten.size() == 1 && "Met aanhaling".equals(raar.pakketten.get("com.met.aanhaling")) && raar.certificaten.containsKey(CERT), "aanhalingstekens weg, onzin overgeslagen, certificaat in hoofdletters");
        // de lijst die met de app meekomt
        File f = new File("web/beveiliging-stalkerware.yaml");
        check(f.isFile(), "de meegeleverde lijst bestaat");
        Beveiliging.Lijst echt = Beveiliging.leesLijst(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        check(echt.bruikbaar() && echt.apps > 100 && echt.pakketten.size() > 400 && echt.certificaten.size() > 300, "de meegeleverde lijst is bruikbaar: " + echt.apps + "/" + echt.pakketten.size() + "/" + echt.certificaten.size());
        for (String p : echt.pakketten.keySet()) check(p.matches("[A-Za-z0-9_.]+") && !echt.pakketten.get(p).isEmpty(), "pakketnaam is een pakketnaam: " + p);
        // een heel groot of vreemd bestand houdt de telefoon niet bezig
        StringBuilder groot = new StringBuilder();
        while (groot.length() < 3_000_000) groot.append("  - ").append("a.".repeat(140)).append("b\n");
        long t = System.nanoTime();
        Beveiliging.leesLijst(groot.toString());
        Beveiliging.leesLijst("x".repeat(Beveiliging.MAX_LIJST + 1));
        check((System.nanoTime() - t) / 1_000_000 < 5000, "lezen blijft snel");
    }

    private static void bevindingTests() throws Exception {
        Beveiliging.Lijst l = lijst();
        JSONArray apps = new JSONArray();
        apps.put(app("com.systemservice", "System Service").put("installer", "").put("icoon", false).put("a11y", true));
        apps.put(app("com.andere.naam", "Onschuldig").put("certs", new JSONArray().put(CERT.toLowerCase())));
        apps.put(app("com.fabrikant.hulp", "Hulp van de fabrikant").put("systeem", true).put("a11y", true).put("admin", true));
        apps.put(app("nl.rene.tools", "Tools").put("installer", "").put("a11y", true).put("admin", true).put("meldingen", true));
        apps.put(app("com.verstopt", "Verstopt").put("installer", "com.google.android.packageinstaller").put("icoon", false).put("rechten", rechten("sms", "locatie")));
        apps.put(app("com.winkel.verstopt", "Uit de winkel, verstopt").put("icoon", false).put("rechten", rechten("mic", "locatie")));
        apps.put(app("com.uitgezet", "Uitgeschakeld").put("installer", "com.google.android.packageinstaller").put("icoon", false).put("aan", false).put("rechten", rechten("mic", "locatie")));
        apps.put(app("com.overgezet", "Overgezet van de oude telefoon").put("installer", "com.coloros.backuprestore").put("rechten", rechten("mic", "camera")));
        apps.put(app("com.onderdeel", "Onderdeel").put("icoon", false).put("rechten", rechten("locatie")));
        apps.put(app("com.wachtwoorden", "Wachtwoorden").put("a11y", true));
        apps.put(app("com.los.a11y", "Los geïnstalleerd").put("installer", "com.google.android.packageinstaller").put("a11y", true));
        apps.put(app("com.horloge", "Horloge").put("meldingen", true));
        apps.put(app("com.werk", "Werk").put("eigenaar", true).put("admin", true));
        apps.put(app("com.vind", "Vind mijn apparaat").put("admin", true));
        apps.put(app("com.toetsen", "Toetsen").put("toets", true));
        apps.put(app("nl.eigen.app", "Eigen app").put("installer", "com.google.android.packageinstaller").put("rechten", rechten("locatie")));
        apps.put(app("nl.eigen.veel", "Eigen app met veel").put("installer", "org.voorbeeld.browser").put("rechten", rechten("mic", "camera", "contacten")));
        apps.put(app("org.fdroid.app", "Uit F-Droid").put("installer", "org.fdroid.fdroid").put("rechten", rechten("mic", "camera")));
        apps.put(app("com.gewoon", "Gewoon").put("rechten", rechten("mic", "camera", "locatie", "contacten")));
        JSONObject toestel = new JSONObject().put("patch", "2025-01-05").put("slot", false).put("adb", true).put("adbWifi", true)
                .put("root", new JSONArray().put("su")).put("ca", new JSONArray().put(new JSONObject().put("id", "AAAA000011112222").put("naam", "CN=Proxy")).put(new JSONObject().put("id", "BBBB000011112222").put("naam", "CN=Tweede"))).put("proxy", "10.0.0.1:8080").put("vpn", true).put("vpnEigen", false)
                .put("dns", "dns.voorbeeld.nl").put("versleuteld", false).put("bootloader", "open").put("playProtect", 0).put("onbekendeBronnen", true);
        JSONObject stand = new JSONObject().put("apps", apps).put("toestel", toestel);
        JSONArray b = Beveiliging.bevindingen(stand, l, "nl.rene.tools", null, NU);
        JSONObject s = vind(b, "stalkerware:com.systemservice");
        check(s != null && "hoog".equals(s.optString("ernst")) && "TheTruthSpy".equals(s.optString("bekend")) && !s.optBoolean("zeker"), "bekende stalkerware op pakketnaam");
        check(vind(b, "a11y:com.systemservice") == null && vind(b, "verborgen:com.systemservice") == null, "bekende stalkerware is één bevinding");
        JSONObject c = vind(b, "stalkerware:com.andere.naam");
        check(c != null && c.optBoolean("zeker") && "TheTruthSpy".equals(c.optString("bekend")), "bekende stalkerware onder een andere naam, herkend aan het certificaat");
        for (int i = 0; i < b.length(); i++) check(!b.getJSONObject(i).optString("pkg").equals("nl.rene.tools") && !b.getJSONObject(i).optString("pkg").equals("com.fabrikant.hulp"), "Tools zelf en apps van het systeem tellen niet mee");
        check("hoog".equals(vind(b, "verborgen:com.verstopt").optString("ernst")) && vind(b, "verborgen:com.onderdeel") == null, "verborgen telt alleen met toegang om mee te kijken");
        check("midden".equals(vind(b, "verborgen:com.winkel.verstopt").optString("ernst")) && vind(b, "verborgen:com.uitgezet") == null, "verborgen uit een winkel met alleen toestemmingen: let op; zelf uitgeschakeld telt niet");
        check("midden".equals(vind(b, "a11y:com.wachtwoorden").optString("ernst")) && "hoog".equals(vind(b, "a11y:com.los.a11y").optString("ernst")), "toegankelijkheid: uit de winkel let op, los geïnstalleerd ernstig");
        check("midden".equals(vind(b, "meldingen:com.horloge").optString("ernst")) && "hoog".equals(vind(b, "eigenaar:com.werk").optString("ernst")) && vind(b, "admin:com.werk") == null
                && "midden".equals(vind(b, "admin:com.vind").optString("ernst")) && "laag".equals(vind(b, "toetsenbord:com.toetsen").optString("ernst")), "meldingen, beheerder, apparaatbeheer en toetsenbord");
        check("laag".equals(vind(b, "buiten:nl.eigen.app").optString("ernst")) && "midden".equals(vind(b, "buiten:nl.eigen.veel").optString("ernst"))
                && vind(b, "buiten:org.fdroid.app") == null && vind(b, "buiten:com.overgezet") == null && vind(b, "buiten:com.uitgezet") != null && vind(b, "buiten:com.gewoon") == null && vind(b, "buiten:com.los.a11y") == null, "niet uit een winkel: ter info, met veel toegang let op; een winkel telt niet");
        for (String id : new String[]{"slot", "root", "ca:AAAA000011112222", "ca:BBBB000011112222", "proxy:10.0.0.1:8080", "adbwifi", "versleuteld"}) check("hoog".equals(vind(b, id).optString("ernst")), id + " is ernstig");
        for (String id : new String[]{"adb", "vpn", "bootloader", "playprotect", "onbekend", "patch"}) check("midden".equals(vind(b, id).optString("ernst")), id + " is let op");
        check("laag".equals(vind(b, "dns:dns.voorbeeld.nl").optString("ernst")) && "CN=Tweede".equals(vind(b, "ca:BBBB000011112222").optString("certnaam")) && vind(b, "patch").optInt("dagen") > 600, "eigen DNS ter info; de patch is oud");
        // zwaarste eerst
        int vorige = 3;
        for (int i = 0; i < b.length(); i++) { int r = Beveiliging.rang(b.getJSONObject(i).optString("ernst")); check(r <= vorige, "zwaarste eerst"); vorige = r; }
        JSONObject tel = Beveiliging.telling(b);
        check(tel.optInt("hoog") + tel.optInt("midden") + tel.optInt("laag") == b.length() && tel.optInt("vertrouwd") == 0 && "hoog".equals(Beveiliging.ergste(b)), "telling klopt");
        // in orde gemarkeerd: telt niet meer mee, staat achteraan
        JSONObject ok = new JSONObject();
        for (int i = 0; i < b.length(); i++) if ("hoog".equals(b.getJSONObject(i).optString("ernst"))) ok.put(b.getJSONObject(i).optString("id"), 1);
        JSONArray b2 = Beveiliging.bevindingen(stand, l, "nl.rene.tools", ok, NU);
        JSONObject tel2 = Beveiliging.telling(b2);
        check(tel2.optInt("hoog") == 0 && tel2.optInt("vertrouwd") == tel.optInt("hoog") && "midden".equals(Beveiliging.ergste(b2)) && b2.getJSONObject(b2.length() - 1).optBoolean("vertrouwd") && !b2.getJSONObject(0).optBoolean("vertrouwd"), "in orde telt niet mee en staat achteraan");
        // een schone telefoon
        JSONObject schoon = new JSONObject().put("apps", new JSONArray().put(app("com.gewoon", "Gewoon")).put(app("nl.rene.tools", "Tools").put("a11y", true)))
                .put("toestel", new JSONObject().put("patch", "2026-10-01").put("slot", true).put("adb", false).put("root", new JSONArray()).put("ca", new JSONArray()).put("vpn", true).put("vpnEigen", true).put("versleuteld", true).put("bootloader", "dicht").put("playProtect", 1));
        JSONArray niets = Beveiliging.bevindingen(schoon, l, "nl.rene.tools", null, NU);
        check(niets.length() == 0 && Beveiliging.ergste(niets).isEmpty(), "een schone telefoon geeft niets (de eigen VPN telt niet): " + niets);
        check(Beveiliging.bevindingen(null, null, "x", null, NU).length() == 0 && Beveiliging.bevindingen(new JSONObject(), l, "x", null, NU).length() == 0, "zonder gegevens geen bevindingen en geen fout");
        // wat Android niet laat zien, geeft geen bevinding
        check(Beveiliging.bevindingen(new JSONObject().put("toestel", new JSONObject()), l, "x", null, NU).length() == 0, "een leeg toestel geeft niets");
        check(Beveiliging.patchDagen("2026-11-01", NU) >= 28 && Beveiliging.patchDagen("2026-11-01", NU) <= 31 && Beveiliging.patchDagen("", NU) == -1 && Beveiliging.patchDagen("onzin", NU) == -1 && Beveiliging.patchDagen("2030-01-01", NU) == 0, "leeftijd van de beveiligingsupdate");
        // elke soort heeft een titel, ook zonder context
        for (int i = 0; i < b.length(); i++) { String t = Beveiliging.titel(null, b.getJSONObject(i)); check(!t.isEmpty() && !"Bevinding".equals(t) && !t.contains("{"), "titel voor " + b.getJSONObject(i).optString("soort") + ": " + t); }
        // "in orde" voor het ene certificaat geldt niet voor het volgende
        JSONArray b3 = Beveiliging.bevindingen(stand, l, "nl.rene.tools", new JSONObject().put("ca:AAAA000011112222", 1), NU);
        check(vind(b3, "ca:AAAA000011112222").optBoolean("vertrouwd") && !vind(b3, "ca:BBBB000011112222").optBoolean("vertrouwd"), "in orde geldt per certificaat");
        // sinds: overgenomen van de vorige scan; weg en terug is een nieuwe
        Beveiliging.sinds(b, null, NU);
        check(vind(b, "adb").optLong("sinds") == NU, "nieuw: sinds nu");
        JSONArray later = Beveiliging.bevindingen(stand, l, "nl.rene.tools", null, NU + 5000);
        Beveiliging.sinds(later, b, NU + 5000);
        check(vind(later, "adb").optLong("sinds") == NU, "er nog steeds: sinds blijft");
        JSONArray zonder = new JSONArray();
        for (int i = 0; i < b.length(); i++) if (!"adb".equals(b.getJSONObject(i).optString("id"))) zonder.put(b.getJSONObject(i));
        JSONArray terug = Beveiliging.bevindingen(stand, l, "nl.rene.tools", null, NU + 9000);
        Beveiliging.sinds(terug, zonder, NU + 9000);
        check(vind(terug, "adb").optLong("sinds") == NU + 9000 && vind(terug, "slot").optLong("sinds") == NU, "weg en terug: een nieuwe bevinding, de rest blijft");
        // in orde vergeten als de bevinding lang weg is
        JSONObject keuzes = new JSONObject().put("vertrouwd", new JSONObject().put("adb", 1).put("slot", 1));
        check(Beveiliging.ruimVertrouwd(keuzes, zonder, NU) && keuzes.getJSONObject("vertrouwd").has("adb") && keuzes.getJSONObject("afwezig").optLong("adb") == NU && !keuzes.getJSONObject("afwezig").has("slot"), "weg: onthouden sinds wanneer");
        check(!Beveiliging.ruimVertrouwd(keuzes, zonder, NU + Beveiliging.DAG) && keuzes.getJSONObject("vertrouwd").has("adb"), "kort weg: blijft in orde");
        check(Beveiliging.ruimVertrouwd(keuzes, b, NU + 2 * Beveiliging.DAG) && !keuzes.getJSONObject("afwezig").has("adb") && keuzes.getJSONObject("vertrouwd").has("adb"), "weer terug binnen de tijd: blijft in orde");
        Beveiliging.ruimVertrouwd(keuzes, zonder, NU + 3 * Beveiliging.DAG);
        check(Beveiliging.ruimVertrouwd(keuzes, zonder, NU + 3 * Beveiliging.DAG + Beveiliging.VERGEET_NA) && !keuzes.getJSONObject("vertrouwd").has("adb") && keuzes.getJSONObject("vertrouwd").has("slot"), "lang weg: niet meer in orde");
    }

    private static void veranderdTests() throws Exception {
        JSONArray apps = new JSONArray().put(app("a.b", "A")).put(app("c.d", "C")).put(app("s.y", "Systeem").put("systeem", true));
        JSONObject bekend = Beveiliging.bekendeApps(apps);
        check(bekend.length() == 2 && "A".equals(bekend.optString("a.b")) && !bekend.has("s.y"), "bekende apps zonder het systeem");
        JSONObject eerste = Beveiliging.veranderd(null, apps);
        check(eerste.getJSONArray("erbij").length() == 0 && eerste.getJSONArray("weg").length() == 0, "de eerste scan heeft niets veranderd");
        JSONObject v = Beveiliging.veranderd(new JSONObject().put("a.b", "A").put("x.y", "Verdwenen"), apps);
        check(v.getJSONArray("erbij").length() == 1 && "c.d".equals(v.getJSONArray("erbij").getJSONObject(0).optString("pkg"))
                && v.getJSONArray("weg").length() == 1 && "Verdwenen".equals(v.getJSONArray("weg").getJSONObject(0).optString("naam")), "erbij en weg sinds de vorige scan");
    }

    private static void verbruikTests() throws Exception {
        List<JSONObject> r = new ArrayList<>();
        r.add(new JSONObject().put("pkg", "a").put("naam", "A").put("tx", 10).put("rx", 100));
        r.add(new JSONObject().put("pkg", "b").put("naam", "B").put("tx", 500).put("rx", 1));
        r.add(new JSONObject().put("pkg", "a").put("naam", "A").put("tx", 600).put("rx", 5)); // wifi en mobiel samen
        r.add(new JSONObject().put("pkg", "c").put("naam", "C").put("tx", 0).put("rx", 0));
        r.add(new JSONObject().put("pkg", "").put("tx", 9));
        JSONArray u = Beveiliging.verbruik(r, 60);
        check(u.length() == 2 && "a".equals(u.getJSONObject(0).optString("pkg")) && u.getJSONObject(0).optLong("tx") == 610 && u.getJSONObject(0).optLong("rx") == 105 && "b".equals(u.getJSONObject(1).optString("pkg")), "verbruik samengevoegd, meeste verstuurd eerst, zonder nul");
        check(Beveiliging.verbruik(r, 1).length() == 1, "hooguit het gevraagde aantal");
    }

    private static void signalenTests() throws Exception {
        check(Signalen.lokaal("beveiliging") && Signalen.eersteStil("beveiliging") && "veilig".equals(Signalen.tool("beveiliging")), "de bron heeft geen internet nodig en meldt de eerste keer niets");
        JSONObject bron = Signalen.normaal(new JSONObject().put("soort", "beveiliging").put("melden", "direct").put("belangrijk", true));
        check("beveiliging".equals(bron.optString("soort")) && "Beveiligingscheck".equals(bron.optString("naam")) && bron.optInt("elke") == 6 && !bron.optBoolean("wifi") && bron.optBoolean("belangrijk"), "de bron wordt bewaard zoals bedoeld: " + bron);
        JSONArray bev = new JSONArray()
                .put(new JSONObject().put("id", "stalkerware:x.y").put("soort", "stalkerware").put("ernst", "hoog").put("naam", "X").put("sinds", NU))
                .put(new JSONObject().put("id", "adb").put("soort", "adb").put("ernst", "midden").put("sinds", NU))
                .put(new JSONObject().put("id", "buiten:a.b").put("soort", "buiten").put("ernst", "laag").put("naam", "A"))
                .put(new JSONObject().put("id", "ca").put("soort", "ca").put("ernst", "hoog").put("vertrouwd", true));
        List<JSONObject> items = SignalenIntern.beveiliging(null, bev, bron.put("id", "s12345678"), NU);
        check(items.size() == 2 && !items.get(0).optString("titel").contains("X") && "veilig".equals(items.get(0).optString("open")) && "veilig".equals(items.get(0).optString("tool"))
                && items.get(0).optLong("gevonden") > items.get(1).optLong("gevonden"), "alleen ernstig en let op, niet wat in orde is; zwaarste bovenaan");
        List<JSONObject> weer = SignalenIntern.beveiliging(null, bev, bron, NU + 1000);
        check(items.get(0).optString("id").equals(weer.get(0).optString("id")) && !items.get(0).optString("id").equals(items.get(1).optString("id")), "dezelfde bevinding is hetzelfde bericht");
        bev.getJSONObject(1).put("sinds", NU + 5000); // uit geweest en weer aan
        List<JSONObject> terug = SignalenIntern.beveiliging(null, bev, bron, NU + 6000);
        check(!terug.get(1).optString("id").equals(items.get(1).optString("id")) && terug.get(0).optString("id").equals(items.get(0).optString("id")), "een bevinding die weg was en terugkomt, is een nieuw bericht");
        check(SignalenIntern.beveiliging(null, null, bron, NU).isEmpty(), "zonder bevindingen geen berichten");
    }

    private static void vervolgTests() throws Exception {
        JSONObject app = app("voorbeeld.app", "Gevoelige naam").put("installer", "").put("eerst", 5)
                .put("rechten", rechten("camera", "mic")).put("a11y", true);
        check("onbekend".equals(Beveiliging.herkomst(app)) && !Beveiliging.buiten(app), "onbekende bron is geen bevestigde installatie buiten de winkel");
        JSONArray apps = new JSONArray().put(app);
        JSONObject vertrek = Beveiliging.appStand(apps, "");
        app.put("bij", 8).put("rechten", rechten("mic", "locatie"));
        JSONObject nu = Beveiliging.appStand(apps, "");
        JSONArray veranderd = Beveiliging.appWijzigingen(vertrek, nu, Beveiliging.bekendeApps(apps));
        check(veranderd.length() == 1 && veranderd.getJSONObject(0).optJSONArray("reden").toString().contains("toegang"), "nieuwe toegang valt op");
        JSONArray eerder = new JSONArray().put(new JSONObject().put("id", "a11y:voorbeeld.app").put("pkg", "voorbeeld.app").put("ernst", "midden"));
        JSONArray nuBev = new JSONArray(eerder.toString());
        Beveiliging.versies(eerder, vertrek, apps);
        Beveiliging.versies(nuBev, nu, apps);
        String id = "a11y:voorbeeld.app", oud = eerder.getJSONObject(0).optString("versie");
        JSONObject keuzes = new JSONObject().put("vertrouwd", new JSONObject().put(id, NU)).put("versies", new JSONObject().put(id, oud));
        keuzes.put("tijdelijk", new JSONObject().put(id, NU + Beveiliging.DAG));
        Beveiliging.pasVertrouwd(eerder, keuzes, NU + Beveiliging.DAG);
        check(!eerder.getJSONObject(0).optBoolean("vertrouwd"), "24 uur negeren loopt vanzelf af");
        Beveiliging.pasVertrouwd(eerder, keuzes, NU);
        Beveiliging.pasVertrouwd(nuBev, keuzes, NU);
        check(eerder.getJSONObject(0).optBoolean("vertrouwd") && !nuBev.getJSONObject(0).optBoolean("vertrouwd"), "meer toegang zet In orde terug");
        check(Beveiliging.ruimVertrouwd(keuzes, nuBev, NU) && !keuzes.getJSONObject("vertrouwd").has(id), "veranderde keuze wordt opgeruimd");
        JSONObject toestel = new JSONObject().put("slot", true).put("sdk", 36);
        JSONObject dekking = Beveiliging.controles(toestel, 100, false, new JSONArray(), NU);
        check("gecontroleerd".equals(dekking.optString("slot")) && "onbekend".equals(dekking.optString("playprotect"))
                && "zelf".equals(dekking.optString("onbekend")) && "onbekend".equals(dekking.optString("lijst")), "ontbrekende gegevens blijven onbekend");
        JSONObject scan = new JSONObject().put("t", NU).put("tools", "1.290").put("hand", true).put("aantalApps", 100).put("apps", apps)
                .put("toestel", toestel.put("proxy", "192.0.2.1")).put("controles", dekking.put("vreemde", "Gevoelige naam"))
                .put("bevindingen", new JSONArray().put(nuBev.getJSONObject(0).put("soort", "a11y").put("naam", "Gevoelige naam"))
                        .put(new JSONObject().put("soort", "Gevoelige naam").put("ernst", "ander")));
        JSONObject r = BeveiligingRapport.maak(scan);
        String json = r.toString();
        check(r.getJSONObject("bevindingenPerSoort").getJSONObject("a11y").optInt("midden") == 1 && r.optInt("zichtbareApps") == 100
                && "handmatig".equals(r.optString("scan")), "rapport is bruikbaar voor trends");
        check(!json.contains("Gevoelige naam") && !json.contains("voorbeeld.app") && !json.contains("192.0.2.1") && !json.contains(oud),
                "rapport bevat geen persoonsgegevens of afdrukken van apps");
    }

    private static void extraControlesTests() throws Exception {
        JSONObject toestel = new JSONObject().put("wifi", "open").put("ontwikkelaar", true).put("automatischeTijd", false)
                .put("schermtijd", 600_000).put("scanMeldingen", "kanaal").put("achtergrondscan", "beperkt");
        JSONArray apps = new JSONArray()
                .put(app("voorbeeld.los", "Voorbeeld").put("installer", "com.android.packageinstaller").put("rechten", rechten("locatie", "locatieAltijd")))
                .put(app("voorbeeld.winkel", "Winkelapp").put("rechten", rechten("locatie", "locatieAltijd")))
                .put(app("voorbeeld.uit", "Uitgeschakeld").put("installer", "com.android.packageinstaller").put("aan", false).put("rechten", rechten("locatie", "locatieAltijd")));
        JSONObject stand = new JSONObject().put("toestel", toestel).put("apps", apps);
        JSONArray bev = Beveiliging.bevindingen(stand, null, "", null, NU);
        for (String id : new String[]{"wifi:open", "ontwikkelaar", "automatischeTijd", "schermtijd", "scanMeldingen:kanaal", "achtergrondscan", "achtergrondlocatie:voorbeeld.los"}) {
            JSONObject b = vind(bev, id);
            check(b != null && !"Bevinding".equals(Beveiliging.titel(null, b)), "nieuwe controle werkt: " + id);
        }
        check(vind(bev, "buiten:voorbeeld.los") == null && vind(bev, "achtergrondlocatie:voorbeeld.winkel") == null
                && vind(bev, "achtergrondlocatie:voorbeeld.uit") == null, "achtergrondlocatie alleen bij ingeschakelde apps van buiten een winkel");
        JSONObject dekking = Beveiliging.controles(toestel, 3, true, bev, NU);
        JSONObject rapport = BeveiligingRapport.maak(new JSONObject().put("t", NU).put("controles", dekking).put("bevindingen", bev));
        check("bevinding".equals(rapport.getJSONObject("controles").optString("scanMeldingen"))
                && rapport.getJSONObject("bevindingenPerSoort").has("achtergrondlocatie") && !rapport.toString().contains("voorbeeld.los"), "rapport neemt nieuwe categorieën zonder pakketten mee");
        toestel.put("wifi", "nvt").put("scanMeldingen", "nvt").put("achtergrondscan", "nvt").put("schermtijd", 300_000).put("adb", true);
        bev = Beveiliging.bevindingen(stand, null, "", null, NU);
        dekking = Beveiliging.controles(toestel, 3, true, bev, NU);
        for (String id : new String[]{"wifi", "scanMeldingen", "achtergrondscan"})
            check("nvt".equals(dekking.optString(id)), id + " is niet van toepassing");
        check(vind(bev, "schermtijd") == null && vind(bev, "ontwikkelaar") == null, "grens van schermtime-out en geen dubbele melding met USB-foutopsporing");
    }

    /** Servers en websites uit de stalkerware-lijst, spyware-apps, servers per app, doorschakelen en de SIM (07-12-2026). */
    private static void uitbreidingTests() throws Exception {
        Beveiliging.Lijst y = Beveiliging.leesLijst("- name: Voorbeeld\n  packages:\n  - com.voorbeeld.stalk\n  websites:\n  - www.maker-voorbeeld.example\n  - google.com\n  c2:\n    ips:\n    - 192.0.2.1\n    domains:\n    - c2.voorbeeld.example\n    - 1.2.3.4\n");
        check("Voorbeeld".equals(y.servers.get("c2.voorbeeld.example")) && y.servers.size() == 1, "c2-domeinen gelezen, geen IP-adressen: " + y.servers);
        check(y.websites.containsKey("www.maker-voorbeeld.example") && !y.websites.containsKey("google.com"), "websites gelezen, zonder grote gewone domeinen");
        check(y.pakketten.containsKey("com.voorbeeld.stalk"), "pakketten blijven gewoon gelezen");
        Beveiliging.Lijst echt = Beveiliging.leesLijst(new String(Files.readAllBytes(new File("web/beveiliging-stalkerware.yaml").toPath()), StandardCharsets.UTF_8));
        check(echt.servers.size() > 50 && echt.websites.size() > 50, "de meegeleverde lijst heeft servers en websites: " + echt.servers.size() + "/" + echt.websites.size());

        Beveiliging.Lijst l = new Beveiliging.Lijst();
        l.spyware.put("com.voorbeeld.spion", "Spyware X");
        JSONArray apps = new JSONArray().put(app("com.voorbeeld.spion", "Spion")).put(app("com.voorbeeld.app", "Gewone app")).put(app("nl.rene.tools", "Tools"));
        JSONArray servers = new JSONArray()
                .put(new JSONObject().put("pkg", "com.voorbeeld.app").put("soort", "server").put("bron", "Spyware X").put("namen", new JSONArray().put("c2.voorbeeld.example")))
                .put(new JSONObject().put("pkg", "android").put("soort", "website").put("bron", "Stalker Y").put("namen", new JSONArray().put("maker.example")))
                .put(new JSONObject().put("pkg", "nl.rene.tools").put("soort", "server").put("bron", "X").put("namen", new JSONArray().put("x.example")));
        JSONObject toestel = new JSONObject().put("doorschakel", true).put("sim", "ja").put("simWissel", "provider").put("simId", "abcd").put("servercontrole", true);
        JSONObject stand = new JSONObject().put("apps", apps).put("toestel", toestel).put("servers", servers);
        JSONArray bev = Beveiliging.bevindingen(stand, l, "nl.rene.tools", null, NU);
        JSONObject spy = vind(bev, "spyware:com.voorbeeld.spion");
        check(spy != null && Beveiliging.HOOG.equals(spy.optString("ernst")) && "Spyware X".equals(spy.optString("bekend")), "een app op een spywarelijst is ernstig");
        JSONObject srv = vind(bev, "server:com.voorbeeld.app");
        check(srv != null && Beveiliging.HOOG.equals(srv.optString("ernst")) && "Gewone app".equals(srv.optString("naam")) && srv.getJSONArray("namen").length() == 1, "een server van spyware is ernstig, met de naam van de app");
        JSONObject web = vind(bev, "server:android");
        check(web != null && Beveiliging.MIDDEN.equals(web.optString("ernst")) && web.optBoolean("website"), "een website van een maker is let op");
        check(vind(bev, "server:nl.rene.tools") == null, "Tools zelf telt niet");
        check(vind(bev, "doorschakel") != null && Beveiliging.MIDDEN.equals(vind(bev, "doorschakel").optString("ernst")), "doorschakelen is let op");
        JSONObject sim = vind(bev, "sim:abcd");
        check(sim != null && "provider".equals(sim.optString("wat")), "SIM gewisseld, met wat er veranderde");
        for (int i = 0; i < bev.length(); i++) check(!Beveiliging.titel(null, bev.getJSONObject(i)).equals("Bevinding"), "elke nieuwe soort heeft een titel: " + bev.getJSONObject(i).optString("soort"));
        JSONObject dekking = Beveiliging.controles(toestel, 3, true, bev, NU);
        check("bevinding".equals(dekking.optString("doorschakel")) && "bevinding".equals(dekking.optString("sim")) && "bevinding".equals(dekking.optString("server")), "dekking: doorschakelen, SIM en servers");
        JSONObject rustig = Beveiliging.controles(new JSONObject().put("doorschakel", false).put("sim", "ja"), 3, true, new JSONArray(), NU);
        check("gecontroleerd".equals(rustig.optString("doorschakel")) && "gecontroleerd".equals(rustig.optString("sim")) && "onbekend".equals(rustig.optString("server")), "dekking zonder bevindingen; servers onbekend als de Servercontrole uit staat");

        String ijk = "aaa111bbb222:204-08:f";
        check("".equals(TelefoonStand.nieuweSim(ijk, ijk)), "dezelfde SIM: niets");
        check("".equals(TelefoonStand.nieuweSim("aaa111bbb222:204-08:f,ccc:204-16:f", ijk)), "een SIM eruit of uit (dual-SIM): niets");
        check("esim".equals(TelefoonStand.nieuweSim(ijk, ijk + ",ddd:204-16:e")), "er kwam een eSIM bij");
        check("provider".equals(TelefoonStand.nieuweSim(ijk, "eee:204-16:f")), "een SIM van een andere provider");
        check("sim".equals(TelefoonStand.nieuweSim(ijk, "fff:204-08:f")), "zelfde provider, ander abonnement: een andere SIM");
        String samen = TelefoonStand.samen(ijk, "fff:204-08:f");
        check(samen.contains("aaa111bbb222") && samen.contains("fff") && "".equals(TelefoonStand.nieuweSim(samen, ijk)), "na een eigen scan: oud en nieuw tellen allebei als bekend");
        check("".equals(TelefoonStand.nieuweSim(ijk, "")), "geen SIM: niets");
        // "in orde" bij een server geldt voor die servers: een andere server van dezelfde app is weer nieuw
        JSONArray a1 = new JSONArray().put(new JSONObject().put("id", "server:android").put("soort", "server").put("pkg", "android").put("bekend", "X").put("namen", new JSONArray().put("c2.a.example")));
        JSONArray a2 = new JSONArray().put(new JSONObject().put("id", "server:android").put("soort", "server").put("pkg", "android").put("bekend", "X").put("namen", new JSONArray().put("c2.b.example")));
        Beveiliging.versies(a1, new JSONObject(), new JSONArray()); Beveiliging.versies(a2, new JSONObject(), new JSONArray());
        String v1 = a1.getJSONObject(0).optString("versie"), v2 = a2.getJSONObject(0).optString("versie");
        check(!v1.isEmpty() && !v1.equals(v2), "server: de keuze hoort bij de servers");
    }

    public static void main(String[] args) throws Exception {
        lijstTests();
        bevindingTests();
        veranderdTests();
        verbruikTests();
        signalenTests();
        vervolgTests();
        extraControlesTests();
        uitbreidingTests();
        System.out.println("BeveiligingTest: in orde");
    }
}
