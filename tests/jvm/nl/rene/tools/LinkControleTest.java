package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Veilig openen: links uit een tekst halen, lezen zoals een browser en op de telefoon nakijken (LinkControle). */
public class LinkControleTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static LinkControle.Lijst L;

    static JSONObject c(String url) { return LinkControle.controleer(url, L); }

    static List<String> soorten(JSONObject r) {
        List<String> s = new ArrayList<>();
        JSONArray b = r.optJSONArray("bevindingen");
        if (b != null) for (int i = 0; i < b.length(); i++) s.add(b.optJSONObject(i).optString("soort"));
        return s;
    }

    static JSONObject bev(JSONObject r, String soort) {
        JSONArray b = r.optJSONArray("bevindingen");
        if (b != null) for (int i = 0; i < b.length(); i++) if (soort.equals(b.optJSONObject(i).optString("soort"))) return b.optJSONObject(i);
        return null;
    }

    static void heeft(String url, String soort, String ernst) {
        JSONObject r = c(url);
        JSONObject b = bev(r, soort);
        check(b != null && (ernst == null || ernst.equals(b.optString("ernst"))), url + " → " + soort + (ernst == null ? "" : " (" + ernst + ")") + "  " + soorten(r));
    }

    static void niet(String url, String soort) {
        JSONObject r = c(url);
        check(bev(r, soort) == null, url + " zonder " + soort + "  " + soorten(r));
    }

    static void schoon(String url) {
        JSONObject r = c(url);
        check(r.optBoolean("ok") && "geen".equals(r.optString("oordeel")), url + " zonder bevindingen  " + soorten(r));
    }

    public static void main(String[] a) throws Exception {
        L = LinkControle.Lijst.lees(new String(Files.readAllBytes(Paths.get("web/veilig-openen.json")), StandardCharsets.UTF_8));
        check(L.merken.size() >= 40 && L.verkorters.contains("bit.ly") && L.platforms.contains("github.io"), "de lijst wordt gelezen");
        lijst();
        zoeken();
        lezen();
        officieel();
        merken();
        trucs();
        snel();
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }

    /** De lijst zelf: elk merk heeft een naam, een domein en woorden in kleine letters; geen dubbele domeinen. */
    static void lijst() {
        java.util.Set<String> al = new java.util.HashSet<>();
        boolean goed = true;
        for (LinkControle.Merk m : L.merken) {
            if (m.naam.isEmpty() || m.domeinen.isEmpty() || m.woorden.isEmpty()) goed = false;
            for (String d : m.domeinen) if (!d.matches("[a-z0-9\\-]+(\\.[a-z0-9\\-]+)+") || !al.add(d)) { goed = false; System.out.println("  domein: " + d); }
            for (String w : m.woorden) if (!w.matches("[a-z0-9]+")) { goed = false; System.out.println("  woord: " + w); }
        }
        check(goed, "merken: namen, domeinen en woorden kloppen, elk domein één keer");
        LinkControle.Lijst leeg = LinkControle.Lijst.lees("niet te lezen");
        check(leeg.merken.isEmpty() && LinkControle.controleer("https://example.org", leeg).optBoolean("ok"), "een onleesbare lijst: nakijken werkt nog, zonder merken");
    }

    static void zoeken() {
        List<String> z = LinkControle.zoek("Uw pakket ligt klaar: https://postnl-bezorging.top/track?id=12. Groet, PostNL");
        check(z.size() == 1 && z.get(0).equals("https://postnl-bezorging.top/track?id=12"), "link uit een sms, zonder de punt erachter: " + z);
        z = LinkControle.zoek("Ga naar rabo-veilig.nl/inloggen en bevestig je pas.");
        check(z.size() == 1 && z.get(0).equals("rabo-veilig.nl/inloggen"), "naam zonder https: " + z);
        z = LinkControle.zoek("Log in op rabobank.nl.pas-check.example/nu.");
        check(z.size() == 1 && z.get(0).equals("rabobank.nl.pas-check.example/nu"), "de hele naam, ook met een onbekende extensie erachter: " + z);
        z = LinkControle.zoek("zie (https://nl.wikipedia.org/wiki/Phishing_(fraude)) en www.ing.nl, of mijn.ing.nl");
        check(z.size() == 3 && z.get(0).endsWith("Phishing_(fraude)") && z.contains("www.ing.nl") && z.contains("mijn.ing.nl"), "haakjes, www. en een naam zonder schema: " + z);
        z = LinkControle.zoek("Om 10.30 uur bijv.dit, factuur.pdf en jan@voorbeeld.nl");
        check(z.isEmpty(), "tijden, afkortingen, bestandsnamen en e-mailadressen zijn geen link: " + z);
        z = LinkControle.zoek("https://a.nl https://a.nl https://b.nl");
        check(z.size() == 2, "elke link één keer");
        StringBuilder veel = new StringBuilder();
        for (int i = 0; i < 30; i++) veel.append("https://x").append(i).append(".nl ");
        check(LinkControle.zoek(veel.toString()).size() == LinkControle.MAX_LINKS, "hooguit MAX_LINKS links");
        check(LinkControle.zoek("bit.ly/3abc").size() == 1, "alleen een verkorte link");
        check(LinkControle.zoek("").isEmpty() && LinkControle.zoek(null).isEmpty(), "lege tekst");
    }

    static void lezen() {
        LinkControle.Adres d = LinkControle.ontleed("  HTTPS://WWW.Rabobank.NL./inloggen?x=1#y ");
        check(d.fout == null && d.ascii.equals("www.rabobank.nl") && d.pad.equals("/inloggen") && d.query.equals("?x=1") && d.fragment.equals("#y"), "hoofdletters, punt aan het eind, spaties");
        check(LinkControle.ontleed("javascript:alert(1)").fout.equals("geen-web"), "javascript: is geen website");
        check(LinkControle.ontleed("intent://scan/#Intent;scheme=zxing;end").fout.equals("geen-web"), "intent: is geen website");
        check(LinkControle.ontleed("data:text/html,hoi").fout.equals("geen-web"), "data: is geen website");
        check("ongeldig".equals(LinkControle.ontleed("https://").fout), "zonder naam: ongeldig");
        check("ongeldig".equals(LinkControle.ontleed("https://a b.nl/").fout), "spatie in de naam: ongeldig");
        d = LinkControle.ontleed("rabobank.nl:443/x");
        check(d.fout == null && d.schema.equals("https") && d.ascii.equals("rabobank.nl") && d.poort == -1, "naam met poort is geen schema");
        d = LinkControle.ontleed("https://www.ing.nl@evil.example/");
        check(d.ascii.equals("evil.example") && d.userinfo.equals("www.ing.nl") && d.url().equals("https://evil.example/"), "wat vóór @ staat is niet de site");
        d = LinkControle.ontleed("https:\\\\evil.example\\pad");
        check(d.ascii.equals("evil.example") && d.schuin && d.pad.equals("/pad"), "schuine strepen andersom");
        check("192.168.0.1".equals(LinkControle.ipv4("3232235521")) && "127.0.0.1".equals(LinkControle.ipv4("0x7f.1")) && "127.0.0.1".equals(LinkControle.ipv4("0177.0.0.1")), "verstopte IPv4-adressen");
        check(LinkControle.ipv4("rabobank.nl") == null && "".equals(LinkControle.ipv4("1.2.3.4.5")) && "".equals(LinkControle.ipv4("1..2")), "geen of een ongeldig IPv4-adres");
        d = LinkControle.ontleed("https://ex%61mple.org/");
        check(d.ascii.equals("example.org") && d.procent, "procenttekens in de naam");
        d = LinkControle.ontleed("https://xn--pple-43d.com/");
        check(d.unicode.equals("\u0430pple.com"), "punycode als letters");
        d = LinkControle.ontleed("https://example.org/a b<\"c\">");
        check(d.pad.equals("/a%20b%3C%22c%22%3E"), "vreemde tekens in het pad gecodeerd: " + d.pad);
        d = LinkControle.ontleed("https://example.org:8443/");
        check(d.poort == 8443 && d.url().equals("https://example.org:8443/"), "andere poort blijft");
        d = LinkControle.ontleed("http://[::1]:80/");
        check(d.fout == null && d.ipv6 && d.poort == -1, "IPv6");
    }

    static void officieel() {
        for (String u : new String[]{ "https://www.rabobank.nl/particulieren", "https://mijn.ing.nl/login", "https://www.belastingdienst.nl/", "https://www.google.be/",
                "https://www.bol.com/nl/nl/", "https://login.microsoftonline.com/", "https://www.postnl.nl/track-and-trace/", "https://wetten.overheid.nl/" })
            schoon(u);
        check("Rabobank".equals(c("https://www.rabobank.nl/").optString("officieel")), "officieel: Rabobank");
        check(!c("https://rabobank.github.io/").has("officieel"), "een pagina op een platform is niet officieel");
        schoon("https://www.dhl.fr/");
        schoon("https://nl.wikipedia.org/wiki/Phishing");
        niet("https://www.revolution.com/", "merknaam");
        niet("https://www.revolution.com/", "lijkt");
        niet("https://live.nl/", "lijkt");
        niet("https://boi.com/", "lijkt");
        niet("https://www.abnormal.nl/", "merknaam");
    }

    static void merken() {
        heeft("https://rabobank.nl.secure-login.com/", "merkvoor", "hoog");
        heeft("https://www.ing.nl.evil.example/", "merkvoor", "hoog");
        heeft("https://rab0bank.nl/", "lijkt", "hoog");
        heeft("https://rabobank.xyz/", "lijkt", "hoog");
        heeft("https://raboban.nl/", "lijkt", null);
        heeft("https://paypa1.com/", "lijkt", "hoog");
        heeft("https://rnenzis.nl/", "lijkt", "hoog");
        heeft("https://finance.com/", "lijkt", "midden");
        heeft("https://paypallogin.com/", "merknaam", "hoog");
        heeft("https://mijn-rabo-veilig.nl/", "merknaam", "hoog");
        heeft("https://postnl-bezorging.top/", "merknaam", "hoog");
        heeft("https://ideal-living.com/", "merknaam", "midden");
        heeft("https://rabobankhulp.nl/", "merknaam", "hoog");
        heeft("https://dhl-pakket.web.app/", "merknaam", "hoog");
        heeft("https://p0stnl-pakket.nl/", "merklijkt", "hoog");
        JSONObject r = c("https://rabobank.nl.secure-login.com/");
        JSONObject m = bev(r, "merkvoor");
        check(m != null && "Rabobank".equals(m.optString("merk")) && "rabobank.nl".equals(m.optString("echt")) && "secure-login.com".equals(m.optString("domein")), "merk, echt domein en het domein zelf");
        check("hoog".equals(r.optString("oordeel")), "oordeel = de ernstigste bevinding");
    }

    static void trucs() {
        heeft("https://www.rabobank.nl@evil.example/", "apenstaart", "hoog");
        heeft("http://3232235777/", "ipverstopt", "hoog");
        heeft("http://192.168.1.1/", "ipintern", "midden");
        heeft("http://8.8.8.8/", "ip", "midden");
        heeft("http://example.org/", "http", "midden");
        heeft("https://example.org:8443/", "poort", "midden");
        heeft("https://bit.ly/3abcd", "verkorter", "midden");
        heeft("https://iemand.github.io/inloggen", "platform", "laag");
        heeft("https://example.top/", "extensie", "laag");
        heeft("https://setup.zip/", "bestandsnaam", "midden");
        heeft("https://example.org/app/update.apk", "app", "hoog");
        heeft("https://example.org/Factuur.exe", "programma", "midden");
        heeft("https://example.org/foto.zip", "archief", "laag");
        heeft("https://example.org/r?url=https://evil.example/x", "doorsturen", "midden");
        niet("https://example.org/r?url=https://www.example.org/x", "doorsturen");
        heeft("https://xn--pple-43d.com/", "alfabet", "hoog");
        heeft("https://xn--mnchen-3ya.de/", "internationaal", "laag");
        heeft("https://exa\u200bmple.org/", "onzichtbaar", "hoog");
        heeft("https://ex%61mple.org/", "procent", "hoog");
        heeft("https://a.b.c.d.e.example.org/", "lang", "midden");
        heeft("https://router.local/", "lokaal", "midden");
        heeft("https://inloggen-bank.nl/", "lokwoord", "laag");
        heeft("https:\\\\example.org\\x", "schuin", "midden");
        JSONObject r = c("javascript:alert(1)");
        check(!r.optBoolean("ok") && "geen-web".equals(r.optString("reden")) && "javascript".equals(r.optString("schema")), "javascript: wordt niet nagekeken");
        r = c("rabo-veilig.nl/inloggen");
        check(r.optBoolean("ok") && r.optBoolean("zonderSchema") && r.optString("url").equals("https://rabo-veilig.nl/inloggen"), "zonder schema: https");
        check(LinkControle.intern("10.0.0.1") && LinkControle.intern("172.16.5.5") && LinkControle.intern("[::1]") && LinkControle.intern("[fd00::1]") && !LinkControle.intern("8.8.8.8"), "interne adressen");
        check(LinkControle.skelet("\u0440\u0430ypal").equals(LinkControle.skelet("paypal")), "skelet: Cyrillische letters");
        check(LinkControle.alfabet("\u0430pple") && !LinkControle.alfabet("apple") && !LinkControle.alfabet("москва"), "alfabet: gemengd wel, alleen Cyrillisch niet");
        check(LinkControle.afstand("rabobank", "raboabnk") == 1 && LinkControle.afstand("abc", "abc") == 0, "afstand met verwisselen");
        JSONObject al = LinkControle.alles("Klik op https://bit.ly/x of rabobank.nl.evil.example", L);
        check(al.optJSONArray("links").length() == 2, "alles: twee links nagekeken");
    }

    /** Lange of vreemde invoer blijft snel (Android kan een zoekopdracht niet afbreken). */
    static void snel() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 20_000; i++) s.append(i % 3 == 0 ? "a." : i % 3 == 1 ? "-" : "b");
        long t = System.nanoTime();
        LinkControle.zoek(s.toString());
        LinkControle.zoek(s.toString().replace('.', ' '));
        StringBuilder u = new StringBuilder("https://");
        for (int i = 0; i < 2000; i++) u.append("ab.");
        u.append("nl/").append(new String(new char[5000]).replace('\0', 'x'));
        LinkControle.controleer(u.toString(), L);
        StringBuilder q = new StringBuilder("https://e.org/?");
        for (int i = 0; i < 3000; i++) q.append("http:");
        LinkControle.controleer(q.toString(), L);
        long ms = (System.nanoTime() - t) / 1_000_000;
        check(ms < 3000, "lange invoer binnen 3 s (" + ms + " ms)");
    }
}
