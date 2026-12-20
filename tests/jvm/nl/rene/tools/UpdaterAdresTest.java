package nl.rene.tools;

import nl.rene.kern.Updater;

import org.json.JSONObject;

import java.util.List;

/**
 * Waar de telefoon de nieuwe app ophaalt (Updater.apkAdressen): eerst de bijlage in de release "app" van deze
 * repository, dan het bestand in update/ als reserve. Alleen die vaste plekken; het controlegetal uit de ondertekende
 * lijst blijft de echte controle.
 */
public class UpdaterAdresTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        nl.rene.kern.Updater.app(App.updateGegevens()); // zoals App.onCreate
        String rel = "https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools-314-e0a93c6b9140.apk";
        String base = "https://raw.githubusercontent.com/renevanes/renes-tools/0123456789abcdef0123456789abcdef01234567/update/";

        // Merk en map van een andere app (Spelletjes): eigen tekens in de handtekening, en geen merk = geweigerd
        check(Updater.sigMessage2("renes-spelletjes", 5, 2, "AA", "", "bb").startsWith("renes-spelletjes-web2\n5\n2\naa\n\nbb\n"), "handtekening met het merk van de app");
        for (String fout : new String[]{null, "", "Renes", "a/b", "-x", "a b"}) {
            boolean geweigerd = false;
            try { new Updater.AppGegevens(1, "1.0", 1, "renevanes/x", "https://raw.githubusercontent.com/renevanes/x/main/update/", "X", fout, null, null, null); }
            catch (IllegalArgumentException e) { geweigerd = true; }
            check(geweigerd, "merk geweigerd: " + fout);
        }
        check(Updater.apkUrlOk(rel), "bijlage van de eigen release: goed");
        check(!Updater.apkUrlOk("http://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools-314-e0a93c6b9140.apk"), "http: geweigerd");
        check(!Updater.apkUrlOk("https://github.com/iemand/renes-tools/releases/download/app/Renes-Tools-314-e0a93c6b9140.apk"), "andere repository: geweigerd");
        check(!Updater.apkUrlOk("https://github.com/renevanes/renes-tools/releases/download/andere/Renes-Tools-314-e0a93c6b9140.apk"), "andere release: geweigerd");
        check(!Updater.apkUrlOk("https://github.com/renevanes/renes-tools/releases/download/app/../x/Renes-Tools-314-e0a93c6b9140.apk"), "pad met ..: geweigerd");
        check(!Updater.apkUrlOk("https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools.apk"), "vaste kopie zonder controlegetal: niet voor updates");
        check(!Updater.apkUrlOk("https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools-314-e0a93c6b9140.apk?x=@evil.example"), "iets erachter: geweigerd");
        check(!Updater.apkUrlOk("https://github.com.evil.example/renevanes/renes-tools/releases/download/app/Renes-Tools-314-e0a93c6b9140.apk"), "andere server: geweigerd");
        check(!Updater.apkUrlOk(null) && !Updater.apkUrlOk(""), "leeg: geweigerd");

        JSONObject m = new JSONObject().put("versionCode", 314).put("_base", base).put("apk", "Renes-Tools.apk").put("apkUrl", rel);
        List<String> l = Updater.apkAdressen(m);
        check(l.size() == 2 && l.get(0).equals(rel) && l.get(1).equals(base + "Renes-Tools.apk?v=314"), "eerst de release, dan update/ als reserve");

        List<String> zonderReserve = Updater.apkAdressen(new JSONObject(m.toString()).put("apkUrl", rel).put("apk", ""));
        check(zonderReserve.size() == 1 && zonderReserve.get(0).equals(rel), "lijst zonder apk (na de overstap): alleen de release");
        JSONObject zonderApk = new JSONObject(m.toString()); zonderApk.remove("apk");
        check(Updater.apkAdressen(zonderApk).size() == 1, "apk ontbreekt naast apkUrl: geen gok naar update/");

        JSONObject oud = new JSONObject().put("versionCode", 300).put("_base", base).put("apk", "Renes-Tools.apk");
        check(Updater.apkAdressen(oud).equals(java.util.Collections.singletonList(base + "Renes-Tools.apk?v=300")), "oudere lijst: zoals altijd uit update/");
        JSONObject heelOud = new JSONObject().put("versionCode", 200).put("_base", base);
        check(Updater.apkAdressen(heelOud).equals(java.util.Collections.singletonList(base + "Renes-Tools.apk?v=200")), "lijst zonder apk en apkUrl: de oude standaardnaam");

        List<String> vreemd = Updater.apkAdressen(new JSONObject(m.toString()).put("apkUrl", "https://evil.example/x.apk").put("apk", "../x.apk"));
        check(vreemd.isEmpty(), "vreemd adres en pad: niets downloaden");
        check(Updater.apkAdressen(new JSONObject(m.toString()).put("apkUrl", "https://evil.example/x.apk")).equals(
                java.util.Collections.singletonList(base + "Renes-Tools.apk?v=314")), "vreemd adres: alleen de reserve");

        check(Updater.downloadReden(new Exception("HTTP 404")).equals("HTTP 404"), "reden: HTTP-code");
        check(Updater.downloadReden(new java.net.UnknownHostException("github.com")).equals("UnknownHostException"), "reden: soort fout, zonder adres");
        check(Updater.downloadReden(new Exception("https://x/y")).equals("Exception"), "reden: nooit de tekst met een adres");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
