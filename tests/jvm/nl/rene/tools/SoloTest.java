package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import org.json.JSONArray;

/** Het native register volgt het tooloverzicht; een los bankvenster moet zelf ontgrendeld zijn. */
public class SoloTest {
    static void check(boolean yes, String text) { if (!yes) throw new AssertionError(text); }
    public static void main(String[] args) throws Exception {
        Process p = new ProcessBuilder("node", "tools/tool-register.js", "--json").redirectErrorStream(true).start();
        String raw = new String(Begrensd.lees(p.getInputStream(), 100_000), StandardCharsets.UTF_8);
        check(p.waitFor() == 0, "toolregister lezen");
        JSONArray ids = new JSONArray(raw);
        check(Solo.TOOLS.size() == ids.length(), "native en interface ondersteunen dezelfde tools");
        for (int i = 0; i < ids.length(); i++) check(Solo.known(ids.getString(i)), "tool kan los draaien: " + ids.getString(i));
        check(Solo.known("wc") && Solo.known("bank") && Solo.known("masterdata") && Solo.known("ereader") && Solo.known("backup") && Solo.known("auto") && Solo.known("player"), "ontbrekende tools zijn toegevoegd");
        check(!Solo.known(null) && !Solo.known("../home") && !Solo.known("settings"), "alleen echte tools mogen los starten");
        // Een tool met een eigen venster (Wachtwoordkluis, Authenticator): dat opent vóór er iets van de interface gemaakt wordt
        String main = new String(java.nio.file.Files.readAllBytes(BronCode.van("MainActivity").toPath()), StandardCharsets.UTF_8);
        int eigen = main.indexOf("if (losVenster()) return;");
        check(eigen > 0 && eigen < main.indexOf("htmlVooraf = new") && eigen < main.indexOf("web = new PrivWeb(this)"), "eigen venster zonder interface eronder");
        String haak = new String(java.nio.file.Files.readAllBytes(BronCode.van("WachtwoordHaak").toPath()), StandardCharsets.UTF_8);
        for (String t : new String[]{"wachtwoordkluis", "authenticator"}) check(Solo.known(t) && haak.contains("\"" + t + "\".equals(tool)"), "eigen venster: " + t);
        Bank.close();
        check(!Bank.session(-1), "nieuw venster erft geen banksessie");
        long first = Bank.open();
        check(Bank.session(first), "eigen ontgrendeling werkt");
        long second = Bank.open();
        check(!Bank.session(first) && Bank.session(second), "ander venster of nieuwe ontgrendeling maakt de vorige vrijgave ongeldig");
        Bank.close();
        check(!Bank.session(second), "sluiten trekt een vrijgave in");
        Bank.open();
        check(!Bank.session(second), "een latere ontgrendeling maakt een oude vrijgave niet opnieuw geldig");
        Bank.close();
        Bank.Unlock auth = new Bank.Unlock();
        check(auth.begin() < 0, "verborgen venster kan geen ontgrendeling starten");
        auth.resume(); long request = auth.begin(); auth.pause(true);
        check(auth.authenticated(request, 100), "systeemvraag mag antwoorden tijdens hervatten");
        check(!auth.claim(request, 101), "antwoord opent niet zolang venster verborgen is");
        auth.resume(); check(auth.claim(request, 102), "eigen antwoord opent bij hervatten");
        check(!auth.claim(request, 103), "antwoord kan maar eenmaal worden gebruikt");
        request = auth.begin(); auth.pause(true); auth.authenticated(request, 200); auth.pause(false); auth.resume();
        check(!auth.claim(request, 201), "vertrek na antwoord trekt het in");
        request = auth.begin(); auth.pause(false);
        check(!auth.authenticated(request, 300), "vertraagd antwoord na vertrek wordt geweigerd");
        auth.resume(); request = auth.begin(); auth.authenticated(request, 400); auth.cancel();
        check(!auth.claim(request, 401), "sluiten of verlaten van bankscherm trekt antwoord in");
        request = auth.begin(); auth.authenticated(request, 500);
        check(!auth.claim(request, 5501), "te laat hervatten vraagt opnieuw ontgrendeling");
        // Zonder vraag openen (extra ontgrendelen uit): een lopende vraag blijft van zichzelf, een oude kan een nieuwe niet afbreken
        long oud = auth.begin();
        check(auth.bezig(600), "vraag loopt: niet ook nog zonder vraag openen");
        long nieuw = auth.begin();
        check(!auth.cancel(oud) && auth.bezig(601), "een oude poging breekt de nieuwe niet af");
        check(auth.authenticated(nieuw, 602) && auth.bezig(603) && !auth.bezig(5603), "net bevestigd en nog niet geopend telt als bezig, tot het te laat is");
        check(auth.claim(nieuw, 604) && !auth.bezig(605), "geopend: niets meer bezig");
        long mislukt = auth.begin();
        check(auth.cancel(mislukt) && !auth.bezig(700) && !auth.claim(mislukt, 701), "zonder vraag lukt het niet: afgebroken, niets geopend");
        check(Bank.open(60_000L) > 0 && Bank.remaining() <= 60_000L && Bank.remaining() > 50_000L, "zonder vraag geopend: Bankzaken stopt vóór de sleutel");
        Bank.close();
        System.out.println("Register en venstergebonden bankontgrendeling geslaagd");
    }
}
