package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;

/** Facturen ophalen: instellingen controleren, sjablonen, inlogcode vinden, bestandsnamen en wanneer het aan de beurt is. */
public class FacturenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }
    static String fout(JSONObject o) { try { Facturen.normaal(o); return ""; } catch (Exception e) { return e.getMessage(); } }

    public static void main(String[] a) throws Exception {
        // Waarom ophalen mislukte: alleen vaste woorden in het foutlogboek, nooit tekst van de website
        check(FacturenRun.reden("Er is geen wachtwoord ingevuld. Kijk één keer mee om zelf in te loggen.", true).equals("inloggen: geen wachtwoord")
                && FacturenRun.reden("De website zegt: Beste Jan, uw account is geblokkeerd", true).equals("inloggen: geweigerd")
                && FacturenRun.reden("De website vraagt een inlogcode. Kijk één keer mee om zelf in te loggen.", true).equals("inloggen: code")
                && FacturenRun.reden("Inloggen duurde te lang", true).equals("inloggen: tijd om")
                && FacturenRun.reden("Gestopt", false).equals("gestopt")
                && FacturenRun.reden("Kan de facturenpagina niet vinden. Vul bij Geavanceerd het adres van de facturenpagina in.", false).equals("facturenpagina niet gevonden")
                && FacturenRun.reden("Op de downloadknoppen kwam geen PDF terug", false).equals("geen pdf")
                && FacturenRun.reden("De website heeft binnen 30 seconden geen factuurlijst geladen. De periode is nog niet volledig opgehaald.", false).equals("factuurlijst laadt niet")
                && FacturenRun.reden("Het ophalen duurde te lang", false).equals("tijd om")
                && FacturenRun.reden("De website liep vast", false).equals("website reageert niet")
                && FacturenRun.reden("Onverwachte fout: Jan Jansen 0612345678", false).equals("onverwachte fout")
                && FacturenRun.reden("Iets heel anders van Jan", false).equals("anders") && FacturenRun.reden(null, false).equals("onbekend"), "reden van mislukt ophalen in vaste woorden");
        // ---------- sjablonen ----------
        JSONObject sj = new JSONObject(new String(Files.readAllBytes(Paths.get("web/facturen-leveranciers.json")), StandardCharsets.UTF_8));
        JSONArray lijst = sj.getJSONArray("sjablonen");
        check(lijst.length() >= 2 && lijst.getJSONObject(0).getString("sjabloon").equals("kpn-zakelijk"), "eerste sjabloon is KPN Zakelijk");
        HashSet<String> ids = new HashSet<>();
        for (int i = 0; i < lijst.length(); i++) {
            JSONObject s = lijst.getJSONObject(i);
            check(ids.add(s.getString("sjabloon")), "sjabloon uniek: " + s.getString("sjabloon"));
            JSONObject t = new JSONObject(s.toString());
            if (t.optString("naam").isEmpty()) t.put("naam", "Test");
            if (t.optString("startUrl").isEmpty()) t.put("startUrl", "https://voorbeeld.nl/login");
            check(fout(t).isEmpty(), "sjabloon geldig: " + s.getString("sjabloon") + " " + fout(t));
        }
        JSONObject kpn = Facturen.normaal(lijst.getJSONObject(0));
        check(kpn.getString("id").equals("kpn-zakelijk") && kpn.getJSONObject("code").getString("bron").equals("sms"), "KPN: id en code per sms");
        check(kpn.getString("schema").equals("maand") && kpn.getInt("dag") == 5 && kpn.getString("tijd").equals("08:00") && kpn.getBoolean("map") && !kpn.getBoolean("eigenCloud"), "KPN: elke maand op de 5e om 08:00, backup-map aan, Eigen Cloud uit");
        check(!kpn.getBoolean("lokaal") && !kpn.getBoolean("drive"), "map op de telefoon en Google Drive staan standaard uit");
        check(FacturenDrive.geldigeClientId("1234567890-abc123def.apps.googleusercontent.com") && !FacturenDrive.geldigeClientId("abc") && !FacturenDrive.geldigeClientId(null), "Client ID van Google herkennen");
        check(FacturenDrive.q("Rene's facturen").equals("Rene\\'s facturen"), "naam veilig in een Drive-zoekvraag");
        check(kpn.getString("submap").equals("KPN Zakelijk"), "mapnaam = naam");
        JSONObject ziggo = null, fi = null;
        for (int i = 0; i < lijst.length(); i++) { String zj = lijst.getJSONObject(i).getString("sjabloon"); if (zj.equals("ziggo-zakelijk")) ziggo = Facturen.normaal(lijst.getJSONObject(i)); if (zj.equals("ziggo-factuurinzicht")) fi = Facturen.normaal(lijst.getJSONObject(i)); }
        check(ziggo != null && ziggo.getString("id").equals("ziggo-zakelijk") && ziggo.getJSONObject("code").getString("bron").equals("sms") && ziggo.getJSONObject("code").getString("afzender").equals("Ziggo"), "Ziggo Zakelijk: code per sms van Ziggo");
        check(ziggo != null && Facturen.eigenSite("https://www.ziggo.nl/mijn-ziggo/facturen/factuur.pdf", Facturen.domein(ziggo.getString("startUrl"))), "Ziggo: downloads van ziggo.nl horen bij de leverancier");
        check(fi != null && Facturen.domein(fi.getString("startUrl")).equals("ziggo.nl"), "Ziggo Factuurinzicht: domein ziggo.nl");
        check(ziggo != null && "vodafone.nl, vodafoneziggo.nl".equals(ziggo.optString("domeinen")), "Ziggo: inloggen via vodafone.nl hoort erbij");
        // ---------- welke facturen: periode ----------
        java.util.TimeZone ams = java.util.TimeZone.getTimeZone("Europe/Amsterdam");
        java.util.Calendar cal = java.util.Calendar.getInstance(ams); cal.clear(); cal.set(2026, 10, 4, 13, 0); long nov4 = cal.getTimeInMillis();
        cal.clear(); cal.set(2026, 0, 1, 0, 0); long jan1 = cal.getTimeInMillis();
        check(kpn.getJSONObject("periode").getString("soort").equals("jaar") && kpn.getInt("max") == 50, "standaard: dit jaar, hooguit 50 per keer");
        check(Facturen.vanaf(kpn, nov4, ams) == jan1, "dit jaar = vanaf 1 januari");
        check(Facturen.vanaf(new JSONObject(), nov4, ams) == jan1, "zonder keuze (oudere leverancier): ook dit jaar");
        cal.clear(); cal.set(2026, 4, 4, 0, 0);
        check(Facturen.vanaf(new JSONObject().put("periode", new JSONObject().put("soort", "maanden").put("maanden", 6)), nov4, ams) == cal.getTimeInMillis(), "laatste 6 maanden");
        cal.clear(); cal.set(2025, 2, 15, 0, 0);
        check(Facturen.vanaf(new JSONObject().put("periode", Facturen.periode(new JSONObject().put("soort", "vanaf").put("vanaf", "2025-03-15"))), nov4, ams) == cal.getTimeInMillis(), "vanaf een datum");
        check(Facturen.vanaf(new JSONObject().put("periode", new JSONObject().put("soort", "alles")), nov4, ams) == 0, "alles");
        boolean slechtePeriode = false;
        try { Facturen.periode(new JSONObject().put("soort", "vanaf").put("vanaf", "gisteren")); } catch (Exception e) { slechtePeriode = true; }
        check(slechtePeriode && fout(new JSONObject(lijst.getJSONObject(0).toString()).put("periode", new JSONObject().put("soort", "ooit"))).contains("periode"), "ongeldige periode geweigerd");
        check(FacturenMail.sinds(kpn, 0, 0, nov4, ams) == jan1 && FacturenMail.sinds(kpn, nov4 - 86_400_000L, 0, nov4, ams) == nov4 - 3 * 86_400_000L, "mail: de eerste keer vanaf de periode, daarna sinds de vorige keer");
        cal.clear(); cal.set(2026, 0, 5, 9, 0); long jan5 = cal.getTimeInMillis(); cal.clear(); cal.set(2025, 11, 5, 9, 0); long dec5 = cal.getTimeInMillis();
        check(FacturenMail.sinds(kpn, dec5, 0, jan5, ams) == dec5 - 2 * 86_400_000L, "jaarwisseling (mail): ook de mails van eind december");
        check(Facturen.grens(kpn, dec5, jan5, ams) == dec5 - 45 * 86_400_000L && Facturen.grens(kpn, 0, jan5, ams) < jan5 && Facturen.grens(kpn, 0, nov4, ams) == jan1, "jaarwisseling (website): facturen van december blijven; de eerste keer vanaf 1 januari");
        check(Facturen.normaal(new JSONObject(lijst.getJSONObject(0).toString()).put("max", 500)).getInt("max") == 200 && kpn.optString("meer").contains("toon meer"), "hooguit 200; standaard op Toon meer klikken");
        JSONObject metPw = Facturen.normaal(new JSONObject(lijst.getJSONObject(0).toString()).put("wachtwoord", "geheim123").put("code", new JSONObject().put("bron", "sms").put("wachtwoord", "x")));
        check(!metPw.toString().contains("geheim123") && !metPw.has("wachtwoord"), "wachtwoord komt nooit in de instellingen (alleen versleuteld apart)");
        String[] zd = Facturen.domeinen(null, ziggo);
        check(zd.length == 3 && Facturen.eigenSite("https://www.vodafone.nl/inloggen", zd) && Facturen.eigenSite("https://www.ziggo.nl/x", zd) && !Facturen.eigenSite("https://vodafone.nl.boos.com/x", zd) && !Facturen.eigenSite("http://www.vodafone.nl/x", zd), "Ziggo: ziggo.nl en vodafone.nl, niets anders en alleen https");
        check("vodafone.nl, ziggo.nl".equals(Facturen.extraDomeinen("https://Vodafone.nl/login; *.ziggo.nl vodafone.nl")), "andere domeinen normaliseren");
        for (String slecht : new String[]{"nl", "co.uk", "evil..nl", "a b", "<x>.nl", "1.2.3.4", "3.4", "github.io", "vercel.app", "-x.nl", "x-.nl"}) {
            boolean geweigerd = false;
            try { Facturen.extraDomeinen(slecht); } catch (Exception e) { geweigerd = true; }
            check(geweigerd, "geen geldig domein: " + slecht);
        }
        check(Facturen.domeinen(null, new JSONObject().put("startUrl", "https://mijn.kpn.com")).length == 1, "zonder andere domeinen: alleen dat van de inlogpagina");
        check("482913".equals(Facturen.vindCode("Je Ziggo verificatiecode is 482913. Deel deze code met niemand.", "")) && Facturen.komtVan("Ziggo", "x", "Ziggo"), "Ziggo: sms-code van 6 cijfers herkend");

        // ---------- opgeslagen lijst ----------
        check(Facturen.lijstUit("{}").length() == 0, "nog niets opgeslagen = lege lijst (knop Leverancier toevoegen werkt)");
        check(Facturen.lijstUit("{\"lijst\":[{\"id\":\"a\"}]}").length() == 1, "opgeslagen lijst lezen");
        boolean fout = false; try { Facturen.lijstUit("{\"x\":1}"); } catch (Exception e) { fout = true; }
        check(fout, "echt onleesbaar blijft onleesbaar");

        // ---------- controleren ----------
        JSONObject basis = new JSONObject().put("naam", "Ziggo").put("startUrl", "https://www.ziggo.nl/mijn-ziggo");
        check(fout(basis).isEmpty(), "naam + https-adres is genoeg");
        check(fout(new JSONObject(basis.toString()).put("naam", "")).contains("naam"), "naam verplicht");
        check(fout(new JSONObject(basis.toString()).put("startUrl", "http://ziggo.nl")).contains("https://"), "alleen https");
        check(fout(new JSONObject(basis.toString()).put("startUrl", "javascript:alert(1)")).contains("https://"), "geen javascript:-adres");
        check(fout(new JSONObject(basis.toString()).put("facturenUrl", "file:///sdcard/x")).contains("https://"), "facturenpagina ook https");
        check(fout(new JSONObject(basis.toString()).put("knoppen", "download(")).contains("geen geldig zoekpatroon"), "kapot patroon geweigerd");
        check(fout(new JSONObject(basis.toString()).put("schema", "uur")).contains("hoe vaak"), "onbekend schema geweigerd");
        check(fout(new JSONObject(basis.toString()).put("code", new JSONObject().put("bron", "telepathie"))).contains("bron"), "onbekende codebron geweigerd");
        check(fout(new JSONObject(basis.toString()).put("velden", new JSONObject().put("knop", "button{color:red}"))).contains("veldaanwijzing"), "rare veldaanwijzing geweigerd");
        JSONObject n = Facturen.normaal(new JSONObject(basis.toString()).put("max", 500).put("submap", "a/b:c").put("id", "Mijn Ziggo!!"));
        check(n.getInt("max") == 200, "hooguit 200 per keer");
        check(n.getString("submap").equals("a_b_c"), "mapnaam veilig: " + n.getString("submap"));
        check(n.getString("id").equals("mijn-ziggo"), "id veilig: " + n.getString("id"));
        check(Facturen.normaal(new JSONObject(basis.toString()).put("knoppen", "")).getString("knoppen").contains("download"), "leeg patroon: standaard");
        check(Facturen.uniekId("KPN Zakelijk", new HashSet<>(Arrays.asList("kpn-zakelijk", "kpn-zakelijk-2"))).equals("kpn-zakelijk-3"), "tweede en derde KPN-account");
        check(Tekst.veiligId("").equals("leverancier") && Tekst.veiligId("---").equals("leverancier"), "lege id");

        // ---------- inlogcode ----------
        check("482913".equals(Facturen.vindCode("Je KPN verificatiecode is: 482913. Deel deze code met niemand.", "")), "code uit KPN-sms");
        check("7731".equals(Facturen.vindCode("Toegangscode 7731 (geldig 10 min) voor klantnummer 12345678", "")), "korte code bij het woord code, niet het klantnummer");
        check("123456".equals(Facturen.vindCode("Gebruik 123456 om in te loggen", "")), "losse 6 cijfers");
        check(Facturen.vindCode("Je factuur staat klaar", "") == null, "geen code");
        check("AB12CD".equals(Facturen.vindCode("Code: AB12CD", "Code: ([A-Z0-9]{6})")), "eigen patroon met groep");
        check("9999".equals(Facturen.vindCode("x 9999 y", "\\d{4}")), "eigen patroon zonder groep");
        check(Facturen.vindCode("code 123456", "(") == null, "kapot patroon: geen code, geen crash");
        check(Facturen.komtVan("KPN", "x", "kpn") && Facturen.komtVan("+316", "Uw KPN code", "KPN") && !Facturen.komtVan("Bank", "code 1234", "KPN") && Facturen.komtVan("x", "y", ""), "afzender herkennen");

        // ---------- bestandsnamen ----------
        check(WebHaal.naamUitDisposition("attachment; filename=\"Factuur 2026-10.pdf\"").equals("Factuur 2026-10.pdf"), "filename=\"…\"");
        check(WebHaal.naamUitDisposition("attachment; filename*=UTF-8''Factuur%20oktober%20%E2%82%AC.pdf; filename=\"x.pdf\"").equals("Factuur oktober €.pdf"), "filename* gaat voor");
        check(WebHaal.naamUitDisposition("inline; filename=F123.pdf").equals("F123.pdf"), "zonder aanhalingstekens");
        check(WebHaal.naamUitDisposition(null).isEmpty(), "geen kop");
        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        check(Facturen.bestandsnaam("Factuur 2026-10.pdf", null, "KPN Zakelijk", sha).equals("KPN Zakelijk Factuur 2026-10.pdf"), "naam van de leverancier ervoor");
        check(Facturen.bestandsnaam("KPN_factuur_123.pdf", null, "KPN Zakelijk", sha).equals("KPN_factuur_123.pdf"), "begint al met KPN: zo laten");
        check(Facturen.bestandsnaam("", "https://x.nl/api/invoices/F-2026-0042.pdf?token=abc", "Ziggo", sha).equals("Ziggo F-2026-0042.pdf"), "naam uit het adres");
        check(Facturen.bestandsnaam("", "https://x.nl/download/3f2a9c1e-77aa-4b1c-9d2e-0a1b2c3d4e5f", "Ziggo", sha).equals("Ziggo factuur 01234567.pdf"), "nietszeggend adres: factuur + code");
        check(Facturen.bestandsnaam("../../geheim.pdf", null, "X", sha).equals("X .._.._geheim.pdf"), "geen mappen in de naam: " + Facturen.bestandsnaam("../../geheim.pdf", null, "X", sha));
        check(!Facturen.bestandsnaam("a:b*c?.pdf", null, "", sha).matches(".*[:*?].*"), "FAT-veilig");

        // ---------- alleen op de eigen website van de leverancier ----------
        check(Facturen.domein("https://mijnkpnzakelijk.kpn.com").equals("kpn.com"), "domein van KPN Zakelijk");
        check(Facturen.domein("https://login.example.co.uk/x").equals("example.co.uk") && Facturen.domein("https://kpn.com").equals("kpn.com"), "domein bij .co.uk en kort adres");
        check(Facturen.eigenSite("https://id.kpn.com/login?x=1", "kpn.com"), "id.kpn.com hoort bij kpn.com");
        check(!Facturen.eigenSite("http://id.kpn.com/login", "kpn.com"), "zonder https: niet");
        check(!Facturen.eigenSite("https://kpn.com.aanvaller.nl/login", "kpn.com") && !Facturen.eigenSite("https://nepkpn.com/", "kpn.com"), "lijkt op kpn.com maar is het niet");
        check(!Facturen.eigenSite("https://kpn.com@aanvaller.nl/", "kpn.com"), "gebruikersnaam-truc in het adres");
        check(NetAdres.host("https://user@ID.KPN.com:443/a").equals("id.kpn.com") && NetAdres.host("javascript:x").isEmpty(), "host lezen");
        // Een backslash sluit de naam af, zoals in de WebView: de controle leest dezelfde site als de WebView laadt
        check(NetAdres.host("https://andere.nl\\@id.kpn.com/").equals("andere.nl") && !Facturen.eigenSite("https://andere.nl\\@id.kpn.com/", "kpn.com")
                && NetAdres.host("https://andere.nl\\.kpn.com/").equals("andere.nl"), "backslash in het adres: de naam ervoor telt");
        check(!NetAdres.httpsOpenbaar("https://andere.nl\\.aireport.nl/") && !Nieuws.siteMag("*.aireport.nl aireport.nl", "https://andere.nl\\.www.aireport.nl/")
                && NetAdres.httpsOpenbaar("https://www.aireport.nl/a\\b") && Nieuws.siteMag("aireport.nl", "https://www.aireport.nl/p/x"), "backslash vóór het pad: geen toegestane site");
        // Invullen alleen op de site die Java net nakeek (in dezelfde stap, met location.origin)
        String vj = FacturenRun.vulJs("wachtwoord", "ge'heim\"</script>", "{}", "https://id.kpn.com/login?x=1#a");
        String vjs = vj.replace("\\/", "/"); // org.json mag / als \/ schrijven (in JavaScript dezelfde tekst)
        check(vjs.startsWith("(location.origin===\"https://id.kpn.com\"?__fr.vul(\"wachtwoord\",") && vjs.endsWith(":\"andere website\")")
                && vj.contains("<\\/script>") && !vj.contains("</"), "invullen met de site als voorwaarde: " + vj);
        check(FacturenRun.herkomst("https://Rene@ID.KPN.com:8443/x").equals("https://id.kpn.com:8443") && FacturenRun.herkomst("http://id.kpn.com/") == null
                && FacturenRun.vulJs("code", "1", "{}", null).equals("\"andere website\"") && FacturenRun.vulJs("code", "1", "{}", "about:blank").equals("\"andere website\""), "site van een adres");
        String bronRun = new String(Files.readAllBytes(Paths.get("app/src/nl/rene/tools/FacturenRun.java")), StandardCharsets.UTF_8);
        check(bronRun.split("__fr\\.vul\\(", -1).length == 2, "FacturenRun vult alleen via vulJs in");
        check(Facturen.uniekeNaam("KPN Zakelijk Factuur 2026-10.pdf") && Facturen.uniekeNaam("F-123-45.pdf") && !Facturen.uniekeNaam("KPN Zakelijk factuur.pdf") && !Facturen.uniekeNaam("KPN factuur 0123abcd.pdf"), "naam die één factuur aanwijst");

        // ---------- PDF herkennen ----------
        check(Facturen.isPdf("%PDF-1.7\n...".getBytes(StandardCharsets.UTF_8)), "PDF");
        check(Facturen.isPdf(("\n\n%PDF-1.4").getBytes(StandardCharsets.UTF_8)), "PDF met wat ervoor");
        check(!Facturen.isPdf("<!doctype html><html>".getBytes(StandardCharsets.UTF_8)) && !Facturen.isPdf(null) && !Facturen.isPdf(new byte[2]), "geen PDF");

        // ---------- facturen uit de mail (Gmail) ----------
        JSONObject gmail = null;
        for (int i = 0; i < lijst.length(); i++) if ("gmail".equals(lijst.getJSONObject(i).optString("sjabloon"))) gmail = Facturen.normaal(lijst.getJSONObject(i));
        check(gmail != null && gmail.getString("soort").equals("mail") && gmail.getString("startUrl").isEmpty() && gmail.getJSONObject("mail").getString("bron").equals("gmail"), "sjabloon Gmail: soort mail, geen inlogpagina nodig");
        check(fout(new JSONObject().put("naam", "X").put("soort", "fax")).contains("soort"), "onbekende soort geweigerd");
        check(fout(new JSONObject().put("naam", "X").put("soort", "mail").put("mail", new JSONObject().put("bron", "duifpost"))).contains("mailbron"), "onbekende mailbron geweigerd");
        check(fout(new JSONObject().put("naam", "X")).contains("inlogpagina"), "website zonder inlogpagina: geweigerd");
        // leverancier uit de mail (soort uitmail): geen website, geen eigen planning, wel herkenning en opslag
        JSONObject um = Facturen.normaal(new JSONObject().put("naam", "Vattenfall").put("soort", "uitmail").put("schema", "dag").put("startUrl", "https://x.nl")
                .put("herken", new JSONObject().put("domeinen", "vattenfall.nl").put("kvk", "3333 3333")).put("nieuw", true).put("voorstel", "KPN Zakelijk")
                .put("bronnen", new JSONArray().put("facturen-in-gmail")).put("drive", true));
        check(um.getString("soort").equals("uitmail") && um.getString("schema").equals("uit") && um.getString("startUrl").isEmpty() && um.getBoolean("nieuw") && !um.getBoolean("overslaan"), "uit de mail: geen website, nooit zelf gepland");
        check(um.getJSONObject("herken").getJSONArray("domeinen").getString(0).equals("vattenfall.nl") && um.getJSONObject("herken").getJSONArray("kvk").getString(0).equals("33333333"), "uit de mail: herkenning genormaliseerd");
        check(um.getString("voorstel").equals("kpn-zakelijk") && um.getJSONArray("bronnen").getString(0).equals("facturen-in-gmail") && um.getBoolean("drive") && um.getString("submap").equals("Vattenfall"), "uit de mail: voorstel, bron, opslag en map");
        check(!Planning.aanDeBeurt(um, 0, 0, System.currentTimeMillis(), java.util.TimeZone.getTimeZone("UTC")) && Facturen.uitMail(um) && !Facturen.uitMail(kpn), "uit de mail: nooit zelf aan de beurt");
        check(fout(new JSONObject().put("naam", "X").put("soort", "uitmail").put("herken", new JSONObject().put("iban", "NL00 GEEN"))).contains("IBAN"), "uit de mail: fout in de herkenning geweigerd");
        JSONObject kpnH = Facturen.normaal(new JSONObject(lijst.getJSONObject(0).toString()).put("herken", new JSONObject().put("afzenders", "kpn.com")));
        check(kpnH.getJSONObject("herken").getJSONArray("afzenders").getString(0).equals("kpn.com") && !kpn.has("herken"), "website met herkenning uit de mail (Hoort bij): blijft bewaard");
        JSONObject mm = FacturenMail.normaal(new JSONObject().put("woorden", "factuur; invoice,  factuur ,\"(x)\"").put("afzenders", "kpn.com, Ziggo NL").put("dagen", 5000).put("max", 0));
        check(mm.getString("woorden").equals("factuur, invoice, x"), "zoekwoorden opgeschoond: " + mm.getString("woorden"));
        check(mm.getInt("dagen") == 730 && mm.getInt("max") == 1 && !mm.has("perAfzender"), "grenzen; geen mappen per afzender meer (elke leverancier een eigen rij)");
        String q = FacturenGmail.zoekvraag(mm.put("negeer", "nieuws@winkel.nl").put("extra", "-in:spam"), 1_700_000_000_000L);
        check(q.equals("has:attachment filename:pdf (factuur OR filename:factuur OR invoice OR filename:invoice OR x OR filename:x) from:(kpn.com OR \"Ziggo NL\") -from:nieuws@winkel.nl -in:spam after:1700000000"), "Gmail-zoekopdracht: " + q);
        check(FacturenGmail.zoekvraag(new JSONObject().put("woorden", "").put("afzenders", ""), 0).equals("has:attachment filename:pdf"), "zonder woorden: alleen PDF-bijlagen");
        check(FacturenMail.sinds(mm, 0, 100 * 86_400_000L) == 100 * 86_400_000L - 730 * 86_400_000L, "eerste keer: dagen terug");
        check(FacturenMail.sinds(mm, 50 * 86_400_000L, 100 * 86_400_000L) == 48 * 86_400_000L, "daarna: sinds de vorige keer, 2 dagen overlap");
        check(FacturenMail.sinds(mm, 50 * 86_400_000L, 60 * 86_400_000L, 100 * 86_400_000L) == 60 * 86_400_000L - 1000, "meer dan max: verder vanaf de laatst opgehaalde mail");
        check(FacturenMail.afzenderNaam("KPN Zakelijk <noreply@kpn.com>").equals("KPN Zakelijk"), "afzender met naam");
        check(FacturenMail.afzenderNaam("\"Vattenfall\" <facturen@vattenfall.nl>").equals("Vattenfall"), "afzender met aanhalingstekens");
        check(FacturenMail.afzenderNaam("facturen@Ziggo.NL").equals("ziggo.nl") && FacturenMail.afzenderNaam("<x@kpn.com>").equals("kpn.com"), "zonder naam: het domein");
        check(FacturenMail.afzenderNaam("A/B: Bedrijf <a@b.nl>").equals("A_B_ Bedrijf"), "afzender veilig als mapnaam: " + FacturenMail.afzenderNaam("A/B: Bedrijf <a@b.nl>"));
        JSONObject bericht = new JSONObject("{\"mimeType\":\"multipart/mixed\",\"parts\":[{\"mimeType\":\"text/plain\",\"body\":{\"size\":10}},"
                + "{\"mimeType\":\"multipart/alternative\",\"parts\":[{\"filename\":\"Factuur 2026-10.pdf\",\"mimeType\":\"application/pdf\",\"body\":{\"attachmentId\":\"ANGjdJ8\",\"size\":81234}}]},"
                + "{\"filename\":\"logo.png\",\"mimeType\":\"image/png\",\"body\":{\"attachmentId\":\"x\"}},{\"filename\":\"SPEC.PDF\",\"mimeType\":\"application/octet-stream\",\"body\":{\"data\":\"JVBERi0\"}}]}");
        java.util.List<JSONObject> bij = FacturenGmail.bijlagen(bericht, null);
        check(bij.size() == 2 && bij.get(0).getString("naam").equals("Factuur 2026-10.pdf") && bij.get(0).getString("id").equals("ANGjdJ8") && bij.get(1).getString("data").equals("JVBERi0"), "PDF-bijlagen ook diep in het bericht, geen plaatjes");
        check(FacturenGmail.kop(new JSONObject("{\"headers\":[{\"name\":\"from\",\"value\":\"KPN <a@kpn.com>\"}]}"), "From").equals("KPN <a@kpn.com>"), "kop lezen");
        check(new Facturen.Pdf(new byte[0], "x.pdf", "s", "KPN: Zakelijk").sub.equals("KPN_ Zakelijk") && new Facturen.Pdf(new byte[0], "x.pdf", "s", " ").sub == null, "eigen submap per bestand (veilig)");
        check(FacturenDrive.scopes("gmail").equals(FacturenGmail.SCOPE) && FacturenDrive.scopes("drive,gmail").equals(FacturenDrive.SCOPE + " " + FacturenGmail.SCOPE) && FacturenDrive.scopes(null).equals(FacturenDrive.SCOPE), "Google-rechten → scopes");

        // ---------- planning: vast moment ----------
        ams = java.util.TimeZone.getTimeZone("Europe/Amsterdam");
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm"); f.setTimeZone(ams);
        long nu = f.parse("2026-11-02 19:30").getTime();
        JSONObject m5 = Facturen.normaal(new JSONObject(basis.toString()).put("schema", "maand").put("dag", 5).put("tijd", "08:00"));
        check(f.format(new java.util.Date(Planning.gepland(m5, nu, true, ams))).equals("2026-11-05 08:00"), "maand: volgende 5 nov 08:00");
        check(f.format(new java.util.Date(Planning.gepland(m5, nu, false, ams))).equals("2026-10-05 08:00"), "maand: vorige 5 okt 08:00");
        JSONObject m31 = Facturen.normaal(new JSONObject(m5.toString()).put("dag", 31));
        check(f.format(new java.util.Date(Planning.gepland(m31, nu, true, ams))).equals("2026-11-30 08:00"), "laatste dag: 30 nov");
        check(f.format(new java.util.Date(Planning.gepland(m31, f.parse("2027-02-01 09:00").getTime(), true, ams))).equals("2027-02-28 08:00"), "laatste dag in februari");
        // Inloggen nodig: niet elke paar uur opnieuw, hooguit eens per dag (of na aanpassen: de vlag is dan weg)
        long poging = f.parse("2026-10-06 10:00").getTime(), later = f.parse("2026-10-06 19:00").getTime();
        JSONObject vast = new JSONObject().put("lastTry", poging).put("ok", false).put("inlogNodig", true);
        check(Facturen.wachtOpRene(m5, vast, later, ams), "inloggen nodig: wacht op Rene binnen de periode");
        check(Planning.aanDeBeurt(m5, 0, poging, later, ams), "zonder de vlag zou hij na drie uur opnieuw proberen");
        check(!Facturen.wachtOpRene(m5, vast, f.parse("2026-11-05 08:30").getTime(), ams), "volgende vaste moment: weer één poging");
        check(!Facturen.wachtOpRene(m5, vast, f.parse("2026-10-07 10:30").getTime(), ams), "na een dag weer één poging (een late sms-code komt zo toch goed)");
        check(!Facturen.wachtOpRene(m5, new JSONObject(vast.toString()).put("inlogNodig", false), later, ams), "na aanpassen (vlag weg): gewoon opnieuw");
        check(!Facturen.wachtOpRene(m5, new JSONObject().put("lastTry", poging).put("ok", false), later, ams) && !Facturen.wachtOpRene(m5, null, later, ams), "een gewone fout: zoals voorheen");
        JSONObject w = Facturen.normaal(new JSONObject(basis.toString()).put("schema", "week").put("weekdag", 5).put("tijd", "7:15"));
        check(w.getString("tijd").equals("07:15"), "tijd netjes: 07:15");
        check(f.format(new java.util.Date(Planning.gepland(w, nu, true, ams))).equals("2026-11-06 07:15"), "week: vrijdag 6 nov 07:15");
        JSONObject d = Facturen.normaal(new JSONObject(basis.toString()).put("schema", "dag").put("tijd", "20:00"));
        check(f.format(new java.util.Date(Planning.gepland(d, nu, true, ams))).equals("2026-11-02 20:00"), "dag: vanavond 20:00");
        check(fout(new JSONObject(basis.toString()).put("tijd", "25:00")).contains("tijd"), "ongeldige tijd geweigerd");
        check(m5.getInt("opnieuw") == 3 && !m5.getBoolean("wifi") && m5.getBoolean("meldNieuw") && m5.getBoolean("meldFout"), "standaard: na 3 uur opnieuw, ook mobiel, beide meldingen");
        long okt5 = f.parse("2026-10-05 08:00").getTime(), nov5 = f.parse("2026-11-05 08:00").getTime(), uur = 3_600_000L;
        check(!Planning.aanDeBeurt(m5, okt5 + uur, okt5 + uur, nu, ams), "oktober al opgehaald: nu niet");
        check(Planning.aanDeBeurt(m5, okt5 - uur, 0, nu, ams), "oktober gemist: inhalen");
        check(Planning.aanDeBeurt(m5, okt5 + uur, okt5 + uur, nov5 + 60_000, ams), "5 nov net na 08:00: aan de beurt");
        check(!Planning.aanDeBeurt(m5, okt5 + uur, nov5 + 60_000, nov5 + 2 * uur, ams), "net mislukt: nog niet opnieuw");
        check(Planning.aanDeBeurt(m5, okt5 + uur, nov5 + 60_000, nov5 + 4 * uur, ams), "na 3 uur opnieuw");
        JSONObject m5b = Facturen.normaal(new JSONObject(m5.toString()).put("opnieuw", 12));
        check(!Planning.aanDeBeurt(m5b, okt5 + uur, nov5 + 60_000, nov5 + 4 * uur, ams), "opnieuw na 12 uur: na 4 uur nog niet");
        check(!Planning.aanDeBeurt(Facturen.normaal(new JSONObject(basis.toString()).put("schema", "uit")), 0, 0, nu, ams), "uit: nooit vanzelf");

        // ---------- evaluateJavascript-uitkomst ----------
        check(FacturenRun.str("\"{\\\"a\\\":1}\"").equals("{\"a\":1}") && FacturenRun.str("null").isEmpty() && FacturenRun.str(null).isEmpty() && FacturenRun.str("12").equals("12"), "uitkomst van de robot lezen");

        // ---------- hele periode inhalen ----------
        {
            java.util.TimeZone tz = java.util.TimeZone.getTimeZone("Europe/Amsterdam");
            long nuP = 1793000000000L; // nov 2026
            JSONObject levJaar = new JSONObject().put("soort", "mail").put("periode", new JSONObject().put("soort", "jaar"));
            long jan = Facturen.vanaf(levJaar, nuP, tz);
            check(Facturen.heelPeriode(levJaar, new JSONObject(), nuP, tz), "eerste keer: hele periode");
            check(Facturen.heelPeriode(levJaar, new JSONObject().put("lastOk", nuP - 86_400_000L), nuP, tz), "al eens opgehaald maar nooit de hele periode (oude versie): hele periode inhalen");
            check(!Facturen.heelPeriode(levJaar, new JSONObject().put("lastOk", nuP - 86_400_000L).put("gedekt", jan), nuP, tz), "hele periode al gedekt: alleen het nieuwe");
            long juni = jan + 150L * 86_400_000L;
            check(Facturen.heelPeriode(levJaar, new JSONObject().put("lastOk", nuP - 86_400_000L).put("gedekt", juni), nuP, tz), "gedekt vanaf juni, periode vanaf januari: inhalen");
            JSONObject levAlles = new JSONObject().put("soort", "mail").put("periode", new JSONObject().put("soort", "alles"));
            check(Facturen.heelPeriode(levAlles, new JSONObject().put("lastOk", 1).put("gedekt", jan), nuP, tz) && !Facturen.heelPeriode(levAlles, new JSONObject().put("lastOk", 1).put("gedekt", 0), nuP, tz), "periode alles: inhalen tot alles gedekt is");
            JSONObject t = new JSONObject().put("lastOk", nuP - 86_400_000L).put("lastTry", nuP - 3_600_000L);
            check(!Facturen.inhalen(levJaar.put("opnieuw", 3), t, nuP, tz) && Facturen.inhalen(levJaar, t.put("lastTry", nuP - 4 * 3_600_000L), nuP, tz), "inhalen hooguit om de paar uur");
            check(!Facturen.inhalen(new JSONObject(levJaar.toString()).put("schema", "uit"), t, nuP, tz), "met de hand: niet vanzelf inhalen");
            check(!Facturen.heelPeriode(levJaar, new JSONObject().put("lastOk", 1).put("heelPogingen", 3), nuP, tz), "drie keer niet gelukt: niet meer vanzelf inhalen");
            JSONObject website = new JSONObject(levJaar.toString()).put("soort", "website");
            JSONObject oud = new JSONObject().put("lastOk", nuP - 86_400_000L).put("gedekt", jan).put("heelPogingen", 3);
            check(Facturen.heelPeriode(website, oud, nuP, tz), "oude website-dekking opnieuw controleren, ook na drie oude mislukte pogingen");
            oud.put("lijstPogingVersie", Facturen.LIJST_VERSIE).put("heelPogingen", 0);
            check(Facturen.heelPeriode(website, oud, nuP, tz), "onvolledig ophalen bevestigt oude dekking niet");
            oud.put("lijstVersie", Facturen.LIJST_VERSIE);
            check(!Facturen.heelPeriode(website, oud, nuP, tz), "na bewezen lijstcontrole is de website-periode gedekt");
            check(Facturen.heelPeriode(new JSONObject(website.toString()).put("periode", new JSONObject().put("soort", "alles")), oud, nuP, tz), "ruimere periode blijft opnieuw opgehaald worden");
            oud.put("lijstVersie", 0).put("heelPogingen", 3);
            check(!Facturen.heelPeriode(website, oud, nuP, tz), "na drie nieuwe herstelpogingen kan Rene handmatig opnieuw proberen");
            JSONObject levM = new JSONObject().put("periode", new JSONObject().put("soort", "jaar"));
            long lo = nuP - 330L * 86_400_000L; // vorige keer eind vorig jaar
            check(FacturenMail.sindsHeel(levM, lo, 0, nuP, tz) == lo - 2 * 86_400_000L && FacturenMail.sindsHeel(levM, 0, 0, nuP, tz) == Facturen.vanaf(levM, nuP, tz), "inhalen houdt de marge over de jaarwisseling");
        }

        // ---------- documenten per factuur en overzicht per maand ----------
        {
            JSONObject items = new JSONObject();
            items.put("a", new JSONObject().put("sha", "a").put("leverancier", "kpn").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("soort", "website"))
                    .put("meta", new JSONObject().put("nummer", "7001").put("datum", "2026-01-05").put("bedrag", "40,00")));
            items.put("b", new JSONObject().put("sha", "b").put("leverancier", "kpn").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("soort", "website"))
                    .put("meta", new JSONObject().put("nummer", "7001").put("datum", "2026-01-05").put("bedrag", "12,00")));
            items.put("c", new JSONObject().put("sha", "c").put("leverancier", "kpn").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("soort", "website"))
                    .put("meta", new JSONObject().put("nummer", "7002").put("datum", "2026-02-05").put("bedrag", "40,00")));
            items.put("m1", new JSONObject().put("sha", "m1").put("leverancier", "gm").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("mailId", "x1").put("afzender", "K"))
                    .put("meta", new JSONObject().put("nummer", "55").put("datum", "2026-03-10").put("bedrag", "9,95")));
            items.put("m2", new JSONObject().put("sha", "m2").put("leverancier", "gm").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("mailId", "x1").put("afzender", "K")).put("meta", new JSONObject()));
            items.put("m3", new JSONObject().put("sha", "m3").put("leverancier", "gm").put("opgehaald", 1_790_000_000_000L).put("bron", new JSONObject().put("mailId", "x2").put("afzender", "K").put("maildatum", 1_776_000_000_000L)).put("meta", new JSONObject()));
            java.util.Map<String, String> g = FacturenDossier.groepen(items);
            check(g.get("a").equals(g.get("b")) && !g.get("a").equals(g.get("c")), "zelfde nummer = één factuur (ook als de specificatie een ander bedrag noemt)");
            check(g.get("m1").equals(g.get("m2")) && !g.get("m3").equals(g.get("m1")), "bijlage zonder nummer uit dezelfde mail hoort bij de factuur");
            check(FacturenDossier.aantalVan(items, "kpn") == 2 && FacturenDossier.aantalVan(items, "gm") == 2, "aantal facturen, niet documenten");
            check(FacturenDossier.aantal(items, Arrays.asList("a", "b", "m2")) == 2, "nieuwe documenten tellen als facturen");
            // Zelfde "nummer" in een andere maand (bijv. een klantnummer): aparte facturen
            JSONObject items2 = new JSONObject(items.toString());
            items2.put("d", new JSONObject().put("sha", "d").put("leverancier", "kpn").put("bron", new JSONObject()).put("meta", new JSONObject().put("nummer", "7001").put("datum", "2026-03-05").put("bedrag", "41,00")));
            items2.put("e", new JSONObject().put("sha", "e").put("leverancier", "kpn").put("bron", new JSONObject()).put("meta", new JSONObject().put("nummer", "7001")));
            java.util.Map<String, String> g2 = FacturenDossier.groepen(items2);
            check(!g2.get("d").equals(g2.get("a")) && g2.get("e") != null && (g2.get("e").equals(g2.get("a")) || g2.get("e").equals(g2.get("d"))), "zelfde nummer in een andere maand: aparte factuur; zonder datum hoort hij bij een ervan");
            // Dubbele facturen (melding van Rene): dezelfde factuur uit twee mails, of van een afzender met een andere naam
            JSONObject items3 = new JSONObject();
            items3.put("p1", new JSONObject().put("sha", "p1").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y1").put("afzender", "Energie Jansen <factuur@energie-jansen.nl>"))
                    .put("meta", new JSONObject().put("nummer", "INV-77").put("datum", "2026-05-01").put("bedrag", "80,00")));
            items3.put("p2", new JSONObject().put("sha", "p2").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y2").put("afzender", "Jansen Energie <noreply@energie-jansen.nl>"))
                    .put("meta", new JSONObject().put("nummer", "INV-77").put("datum", "2026-05-01").put("bedrag", "80,00")));
            items3.put("q1", new JSONObject().put("sha", "q1").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y3"))
                    .put("meta", new JSONObject().put("datum", "2026-06-01").put("bedrag", "€ 80,00")));
            items3.put("q2", new JSONObject().put("sha", "q2").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y4"))
                    .put("meta", new JSONObject().put("datum", "2026-06-01").put("bedrag", "80,00")));
            items3.put("q3", new JSONObject().put("sha", "q3").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y4")).put("meta", new JSONObject()));
            items3.put("r1", new JSONObject().put("sha", "r1").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y5"))
                    .put("meta", new JSONObject().put("nummer", "INV-90").put("datum", "2026-07-01").put("bedrag", "80,00")));
            items3.put("r2", new JSONObject().put("sha", "r2").put("leverancier", "lv").put("bron", new JSONObject().put("mailId", "y6"))
                    .put("meta", new JSONObject().put("nummer", "INV-91").put("datum", "2026-07-01").put("bedrag", "80,00")));
            items3.put("r3", new JSONObject().put("sha", "r3").put("leverancier", "ander").put("bron", new JSONObject().put("mailId", "y7"))
                    .put("meta", new JSONObject().put("datum", "2026-06-01").put("bedrag", "80,00")));
            for (String b : new String[]{"b1", "b2"}) items3.put(b, new JSONObject().put("sha", b).put("leverancier", "bonnetjes").put("leverancierNaam", b).put("bron", new JSONObject().put("soort", "bon"))
                    .put("meta", new JSONObject().put("datum", "2026-06-01").put("bedrag", "3,50")));
            java.util.Map<String, String> g3 = FacturenDossier.groepen(items3);
            check(!g3.get("b1").equals(g3.get("b2")), "twee bonnetjes op dezelfde dag met hetzelfde bedrag blijven apart");
            check(g3.get("p1").equals(g3.get("p2")), "zelfde nummer van hetzelfde domein, andere afzendernaam: één factuur");
            check(g3.get("q1").equals(g3.get("q2")) && g3.get("q3").equals(g3.get("q1")), "zonder nummer, zelfde datum en bedrag uit twee mails: één factuur (met de bijlage)");
            check(!g3.get("r1").equals(g3.get("r2")), "zelfde datum en bedrag maar een ander nummer: aparte facturen");
            check(!g3.get("r3").equals(g3.get("q1")) && !g3.get("q1").equals(g3.get("p1")), "andere leverancier of datum: apart");
            check(FacturenDossier.aantalVan(items3, "lv") == 4, "vier facturen van lv");
            check(FacturenDossier.aantalNieuw(items, Arrays.asList("b")) == 0 && FacturenDossier.aantalNieuw(items, Arrays.asList("c", "m3")) == 2, "extra bijlage bij een bestaande factuur is geen nieuwe factuur");
            JSONObject mk = FacturenDossier.maanden(items, "kpn");
            check(mk.optInt("2026-01") == 1 && mk.optInt("2026-02") == 1 && mk.length() == 2, "overzicht per maand op factuurdatum: " + mk);
            JSONObject mg = FacturenDossier.maanden(items, "gm");
            check(mg.optInt("2026-03") == 1 && mg.optInt("2026-04") == 1 && mg.length() == 2, "mail zonder herkende datum: datum van de mail: " + mg);
            java.util.Map<String, JSONObject> per = FacturenDossier.perLeverancier(items2);
            boolean gelijk = per.size() == 2;
            for (String lev : new String[]{"kpn", "gm"}) {
                JSONObject p = per.get(lev);
                gelijk &= p != null && p.optInt("facturen") == FacturenDossier.aantalVan(items2, lev)
                        && p.getJSONObject("maanden").toString().length() == FacturenDossier.maanden(items2, lev).toString().length();
                for (String m : new String[]{"2026-01", "2026-02", "2026-03", "2026-04"}) gelijk &= p != null && p.getJSONObject("maanden").optInt(m) == FacturenDossier.maanden(items2, lev).optInt(m);
            }
            check(gelijk && per.get("kpn").optLong("laatste") == 1_790_000_000_000L, "overzicht in één keer telt hetzelfde als per leverancier: " + per);
        }

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
