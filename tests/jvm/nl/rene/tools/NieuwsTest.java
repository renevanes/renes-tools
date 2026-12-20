package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Nieuws: bronnen, cache, gelezen en bewaard (in tijdelijke mappen), adressen en de backupregels. Zonder netwerk. */
public class NieuwsTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static File tmp(String naam) throws Exception { return Files.createTempDirectory("nieuws-" + naam).toFile(); }
    static NieuwsFeed.Feed rss() throws Exception { try (InputStream in = new FileInputStream("tests/jvm/nieuws/rss.xml")) { return NieuwsFeed.parse(in, null); } }
    static JSONObject bron(JSONArray bs, String id) { for (int i = 0; i < bs.length(); i++) if (bs.optJSONObject(i).optString("id").equals(id)) return bs.optJSONObject(i); return null; }
    static JSONObject art(JSONArray as, String titel) { for (int i = 0; i < as.length(); i++) if (as.optJSONObject(i).optString("titel").startsWith(titel)) return as.optJSONObject(i); return null; }
    interface Doe { void doe() throws Exception; }
    static boolean geeftFout(Doe d) { try { d.doe(); return false; } catch (WebHaal.Fout e) { return true; } catch (Exception e) { return false; } }
    /** Vier artikelen zoals bij Tweakers: twee gewone, een met een afbeelding in de feed en een met een link naar een andere site. */
    static NieuwsFeed.Feed tweakers() {
        NieuwsFeed.Feed f = new NieuwsFeed.Feed();
        String[][] as = {{"een", "https://tweakers.net/nieuws/1/een.html", ""}, {"twee", "/nieuws/2/twee.html", ""},
                {"drie", "https://tweakers.net/nieuws/3/drie.html", "https://tweakers.net/i/al.jpg"}, {"vier", "https://ander.example.org/nieuws/4/vier.html", ""}};
        for (String[] s : as) { NieuwsFeed.Artikel x = new NieuwsFeed.Artikel(); x.titel = s[0]; x.link = s[1]; x.sleutel = s[1]; x.beeld = s[2]; f.artikelen.add(x); }
        return f;
    }
    static boolean bevat(JSONArray a, String s) { for (int i = 0; i < a.length(); i++) if (a.optString(i).equals(s)) return true; return false; }

    public static void main(String[] a) throws Exception {
        File dir = tmp("dir"), cache = tmp("cache");
        long nu = 1_794_000_000_000L;

        // Bronnen: de bekende staan klaar, NOS en Rijnmond aan
        JSONArray bs = Nieuws.bronnen(dir);
        check(bs.length() == Nieuws.STANDAARD.length, "alle bekende bronnen: " + bs.length());
        check(bron(bs, "nos").optBoolean("aan") && bron(bs, "rijnmond").optBoolean("aan") && !bron(bs, "nu").optBoolean("aan"), "standaard aan: NOS en Rijnmond");
        for (String[] s : Nieuws.STANDAARD) check(Nieuws.https(s[2]) && s[0].matches("[a-z0-9-]+") && !s[4].isEmpty(), "bekende bron " + s[0] + ": https, geldige id en een site");
        for (String[] s : Nieuws.STANDAARD) {
            String al = Nieuws.alleen(s[0]);
            boolean vanDeSite = al.isEmpty();
            for (String site : s[4].split(" ")) vanDeSite |= al.startsWith(site + "/");
            check(al.isEmpty() || (al.endsWith("/") && vanDeSite), "bekende bron " + s[0] + ": alleen-links horen bij de eigen site");
        }
        // Tweakers mengt nieuws met downloads, reviews en aanbiedingen: alleen het nieuws blijft
        check("tweakers.net/nieuws/".equals(Nieuws.alleen("tweakers")) && Nieuws.alleen("nos").isEmpty() && Nieuws.alleen("e1234").isEmpty(), "alleen nieuws bij Tweakers");
        check("tweakers".equals(Nieuws.bekendeSite("https://tweakers.net/nieuws/")) && "tweakers".equals(Nieuws.bekendeSite("tweakers.net")), "tweakers.net/nieuws intikken: de bekende bron");
        NieuwsFeed.Feed gemengd = new NieuwsFeed.Feed();
        for (String l : new String[]{"https://tweakers.net/nieuws/1/een.html", "https://tweakers.net/downloads/2/twee.html", "https://tweakers.net/reviews/3/drie.html",
                "/nieuws/4/vier.html", "https://www.tweakers.net/nieuws/5/vijf.html", "https://tweakers.net/nieuws", "https://ander.example.org/tweakers.net/nieuws/6", "https://tweakers.net/plan/7/zeven.html", "", "https://tweakers.net/nieuws/../downloads/8/acht.html"}) {
            NieuwsFeed.Artikel x = new NieuwsFeed.Artikel();
            x.link = l; x.titel = l;
            gemengd.artikelen.add(x);
        }
        Nieuws.filter("tweakers", "https://tweakers.net/feeds/mixed.xml", gemengd);
        StringBuilder over = new StringBuilder();
        for (NieuwsFeed.Artikel x : gemengd.artikelen) over.append(x.link).append(' ');
        check("https://tweakers.net/nieuws/1/een.html /nieuws/4/vier.html https://www.tweakers.net/nieuws/5/vijf.html ".equals(over.toString()), "Tweakers: alleen nieuwsartikelen: " + over);
        NieuwsFeed.Feed alles = new NieuwsFeed.Feed();
        for (String l : new String[]{"https://nos.nl/l/1", "https://nos.nl/video/2"}) { NieuwsFeed.Artikel x = new NieuwsFeed.Artikel(); x.link = l; alles.artikelen.add(x); }
        Nieuws.filter("nos", "https://feeds.nos.nl/nosnieuwsalgemeen", alles);
        check(alles.artikelen.size() == 2, "andere bronnen: alles blijft");
        NieuwsFeed.Feed geenNieuws = new NieuwsFeed.Feed();
        NieuwsFeed.Artikel dl = new NieuwsFeed.Artikel(); dl.link = "https://tweakers.net/downloads/9/negen.html"; geenNieuws.artikelen.add(dl);
        String geen = "";
        try { Nieuws.filter("tweakers", "https://tweakers.net/feeds/mixed.xml", geenNieuws); } catch (WebHaal.Fout e) { geen = e.getMessage(); }
        check("In deze feed staat nu geen nieuws".equals(geen), "Tweakers zonder nieuws: een melding, de vorige artikelen blijven");
        NieuwsFeed.Feed leeg = new NieuwsFeed.Feed();
        Nieuws.filter("tweakers", "https://tweakers.net/feeds/mixed.xml", leeg);
        check(leeg.artikelen.isEmpty(), "lege feed: geen extra melding");

        // Tweakers zet geen afbeeldingen in de feed: die komt van de artikelpagina (og:image)
        String pag = "https://tweakers.net/nieuws/1/een.html";
        check("https://tweakers.net/i/abc=/1280x400/i/1.jpeg?f=fpa".equals(Nieuws.paginaBeeld("<html><head><meta property=\"og:title\" content=\"x\">"
                + "<meta property=\"og:image\" content=\"https://tweakers.net/i/abc=/1280x400/i/1.jpeg?f=fpa\"></head>", pag)), "og:image van de pagina");
        check("https://cdn.example.org/a.jpg?b=1&c=2".equals(Nieuws.paginaBeeld("<meta content='https://cdn.example.org/a.jpg?b=1&amp;c=2' property='og:image'>", pag)), "content eerst, enkele aanhalingstekens, &amp;");
        check("https://tweakers.net/i/2.jpg".equals(Nieuws.paginaBeeld("<meta property=\"og:image\" content=\"/i/2.jpg\">", pag)), "relatief: tegen de pagina");
        check("".equals(Nieuws.paginaBeeld("<meta property=\"og:image\" content=\"http://tweakers.net/i/3.jpg\">", pag))
                && "".equals(Nieuws.paginaBeeld("<meta property=\"og:image\" content=\"https://127.0.0.1/i/4.jpg\">", pag))
                && "".equals(Nieuws.paginaBeeld("<meta property=\"og:image\" content=\"https://localhost/i/5.jpg\">", pag)), "alleen https naar een openbare site");
        check("https://x.example.org/tw.jpg".equals(Nieuws.paginaBeeld("<meta name=\"twitter:image\" content=\"https://x.example.org/tw.jpg\">", pag))
                && "https://x.example.org/og.jpg".equals(Nieuws.paginaBeeld("<meta name=\"twitter:image\" content=\"https://x.example.org/tw.jpg\"><meta property=\"og:image\" content=\"https://x.example.org/og.jpg\">", pag)), "twitter:image alleen als er geen og:image is");
        check("https://x.example.org/b.jpg".equals(Nieuws.paginaBeeld("<meta property=\"og:image\" data-content=\"https://x.example.org/a.jpg\" content=\"https://x.example.org/b.jpg\">", pag)), "data-content telt niet als content");
        check("https://x.example.org/c.jpg".equals(Nieuws.paginaBeeld("<meta name=\"description\" content=\" > Lees meer\"><meta property=\"og:image\" content=\"https://x.example.org/c.jpg\">", pag)), "een > in een andere meta-tag: geen fout, de afbeelding erna telt");
        StringBuilder lang = new StringBuilder("<html><head>");
        while (lang.length() < Nieuws.MAX_PAGINA) lang.append("<!-- vulling -->");
        check("".equals(Nieuws.paginaBeeld(lang + "<meta property=\"og:image\" content=\"https://x.example.org/laat.jpg\">", pag)) && "".equals(Nieuws.paginaBeeld("<p>geen kop</p>", pag)), "alleen het begin van de pagina; geen afbeelding = leeg");

        java.util.List<String> gehaald = new java.util.ArrayList<>();
        Nieuws.Pagina site = (url, tot) -> {
            gehaald.add(url);
            return url.contains("/2/") ? "<head><meta property=\"og:title\" content=\"zonder\"></head>" : "<meta property=\"og:image\" content=\"https://tweakers.net/i/" + url.replaceAll("\\D", "") + ".jpg\">";
        };
        NieuwsFeed.Feed tf = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf, null, System.currentTimeMillis() + 60_000, site);
        check(gehaald.size() == 2 && gehaald.get(0).endsWith("/nieuws/1/een.html") && gehaald.get(1).endsWith("/nieuws/2/twee.html"), "alleen pagina's van de site zelf, niet als de feed al een afbeelding heeft: " + gehaald);
        check("https://tweakers.net/i/1.jpg".equals(tf.artikelen.get(0).beeld) && tf.artikelen.get(1).beeld.isEmpty() && tf.artikelen.get(1).zonderBeeld
                && "https://tweakers.net/i/al.jpg".equals(tf.artikelen.get(2).beeld) && tf.artikelen.get(3).beeld.isEmpty() && !tf.artikelen.get(3).zonderBeeld, "afbeelding gevonden, pagina zonder afbeelding onthouden, andere site overgeslagen");
        check("ok".equals(tf.beeldStand), "stand: ok");
        File tc = tmp("tweakers");
        Nieuws.bewaarFeed(tc, "tweakers", "https://tweakers.net/feeds/mixed.xml", tf, nu);
        JSONObject tcache = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(tc, "tweakers").toPath()), StandardCharsets.UTF_8));
        check(art(tcache.getJSONArray("artikelen"), "een").optString("beeld").endsWith("/i/1.jpg") && art(tcache.getJSONArray("artikelen"), "twee").optBoolean("zonderBeeld")
                && !Nieuws.kort(art(tcache.getJSONArray("artikelen"), "twee")).has("zonderBeeld"), "in de cache: afbeelding en zonderBeeld (niet in de lijst)");
        check("ok".equals(tcache.optString("beeldStand")), "stand in de cache");
        gehaald.clear();
        NieuwsFeed.Feed tf2 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf2, tcache, System.currentTimeMillis() + 60_000, site);
        check(gehaald.isEmpty() && "https://tweakers.net/i/1.jpg".equals(tf2.artikelen.get(0).beeld) && tf2.artikelen.get(1).zonderBeeld, "volgende ronde: uit de cache, geen pagina's opnieuw");
        check("ok".equals(tf2.beeldStand), "niets opgehaald: de vorige stand blijft");
        File td = tmp("tweakers-dir");
        Nieuws.zetAan(td, "tweakers", true);
        JSONObject tl = Nieuws.lijst(td, tc);
        check(bron(tl.getJSONArray("bronnen"), "tweakers").optBoolean("cookiekeuze") && "ok".equals(bron(tl.getJSONArray("bronnen"), "tweakers").optString("beeldStand"))
                && !bron(tl.getJSONArray("bronnen"), "nos").optBoolean("cookiekeuze") && !bron(tl.getJSONArray("bronnen"), "nos").has("beeldStand"), "in de lijst: cookiekeuze en stand, alleen bij Tweakers");

        // De toestemmingspagina: de site stuurt naar een andere site (DPG Media); dan stoppen en de cookiekeuze vragen
        gehaald.clear();
        NieuwsFeed.Feed td1 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", td1, tcache, System.currentTimeMillis() + 60_000, (url, tot) -> {
            gehaald.add(url); throw new Nieuws.Doorverwezen(); });
        NieuwsFeed.Feed td2 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", td2, null, System.currentTimeMillis() + 60_000, (url, tot) -> {
            gehaald.add(url); throw new Nieuws.Doorverwezen(); });
        check(gehaald.size() == 1 && "ok".equals(td1.beeldStand) && "cookiekeuze".equals(td2.beeldStand) && !td2.artikelen.get(0).zonderBeeld && !td2.artikelen.get(1).zonderBeeld,
                "doorverwezen: na één pagina stoppen, stand cookiekeuze, niets onthouden (uit de cache: niets opgehaald)");
        gehaald.clear();
        NieuwsFeed.Feed muur = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", muur, null, System.currentTimeMillis() + 60_000, (url, tot) -> {
            gehaald.add(url); return "<html><body><h1>Kies je cookies</h1></body></html>"; });
        check(gehaald.size() == 1 && "fout".equals(muur.beeldStand) && "geenkop".equals(muur.beeldReden) && !muur.artikelen.get(0).zonderBeeld, "een pagina zonder og:-gegevens (een muur): stoppen, niet als zonder afbeelding onthouden");
        for (String[] pg : new String[][]{
                {"<html><head><script>var x = 'twitter:card';</script></head><body>Kies je cookies</body></html>", "og: alleen als tekst in een script"},
                {"<html><head><meta property=\"og:title\" content=\"x\"><link rel=\"stylesheet\" href=\"/a.css\">", "kop niet helemaal gelezen"}}) {
            gehaald.clear();
            NieuwsFeed.Feed half = tweakers();
            Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", half, null, System.currentTimeMillis() + 60_000, (url, tot) -> { gehaald.add(url); return pg[0]; });
            check(gehaald.size() == 1 && "fout".equals(half.beeldStand) && !half.artikelen.get(0).zonderBeeld, pg[1] + ": stoppen, niet als zonder afbeelding onthouden");
        }
        check(Nieuws.artikelKop("<head><meta name='twitter:card' content='x'></head>") && Nieuws.artikelKop("<meta property=og:title content=x><body>")
                && !Nieuws.artikelKop("<head><meta name=\"description\" content=\"og: twitter:\"></head>") && !Nieuws.artikelKop("<meta property=\"og:title\" content=\"x\">"), "artikelKop: echte og:-gegevens en een hele kop");
        gehaald.clear();
        NieuwsFeed.Feed weg = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", weg, null, System.currentTimeMillis() + 60_000, (url, tot) -> {
            if (url.contains("/1/")) { gehaald.add(url); throw new WebHaal.HttpFout(404); }
            return site.haal(url, tot);
        });
        check(gehaald.size() == 2 && !weg.artikelen.get(0).zonderBeeld && "".equals(weg.artikelen.get(0).beeld) && weg.artikelen.get(1).zonderBeeld && "ok".equals(weg.beeldStand),
                "404 (misschien net gepubliceerd): overslaan zonder iets te onthouden, en verder");
        gehaald.clear();
        NieuwsFeed.Feed gone = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", gone, null, System.currentTimeMillis() + 60_000, (url, tot) -> {
            if (url.contains("/1/")) { gehaald.add(url); throw new WebHaal.HttpFout(410); }
            return site.haal(url, tot);
        });
        check(gehaald.size() == 2 && gone.artikelen.get(0).zonderBeeld && "".equals(gone.artikelen.get(0).beeld) && "ok".equals(gone.beeldStand), "410 (blijvend weg): onthouden als zonder afbeelding, en verder");
        gehaald.clear();
        NieuwsFeed.Feed elders = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", elders, null, System.currentTimeMillis() + 60_000, (url, tot) -> {
            if (url.contains("/1/")) { gehaald.add(url); throw new Nieuws.Elders(); }
            return site.haal(url, tot);
        });
        check(gehaald.size() == 2 && elders.artikelen.get(0).zonderBeeld && "".equals(elders.artikelen.get(0).beeld) && "ok".equals(elders.beeldStand),
                "naar een andere pagina op de site (verplaatst, inloggen): zonder afbeelding onthouden, geen cookiekeuze vragen, en verder");
        check("".equals(Nieuws.koekjesNamen(null)) && "".equals(Nieuws.koekjesNamen("")) && "a;b".equals(Nieuws.koekjesNamen("b=2; a=1"))
                && Nieuws.koekjesNamen("ak_bmsc=1; bm_sv=2").equals(Nieuws.koekjesNamen("bm_sv=3; ak_bmsc=4"))
                && !Nieuws.koekjesNamen("ak_bmsc=1").equals(Nieuws.koekjesNamen("ak_bmsc=1; pg_consent=x")) && "a".equals(Nieuws.koekjesNamen("a=1; a=2; ;")),
                "cookienamen: nieuwe waarden tellen niet, een nieuwe naam wel");

        // Doorverwijzing binnen de site: alleen de titel in het adres mag anders, een andere pagina is een muur
        check(Nieuws.zelfdeArtikel(pag, pag) && Nieuws.zelfdeArtikel(pag, "https://tweakers.net/nieuws/1/een-nieuwe-titel.html") && Nieuws.zelfdeArtikel(pag, "https://www.tweakers.net/nieuws/1/een.html?x=1")
                && !Nieuws.zelfdeArtikel(pag, "https://tweakers.net/privacy-gate/?returnUrl=x") && !Nieuws.zelfdeArtikel(pag, "https://tweakers.net/nieuws/12/een.html")
                && !Nieuws.zelfdeArtikel(pag, "https://tweakers.net/my.tnet/login/"), "zelfde artikel: alleen een andere titel");

        // Cookies gaan alleen mee naar de site zelf van een bron met afbeeldingen van de pagina
        check(Nieuws.koekjesNaar("https://tweakers.net/nieuws/1/een.html") && Nieuws.koekjesNaar("https://www.tweakers.net/nieuws/")
                && !Nieuws.koekjesNaar("https://myprivacy.dpgmedia.nl/consent") && !Nieuws.koekjesNaar("https://pg.tweakers.net/x") && !Nieuws.koekjesNaar("https://mijn.kpn.com/facturen")
                && !Nieuws.koekjesNaar("http://tweakers.net/") && !Nieuws.koekjesNaar("https://nos.nl/") && !Nieuws.koekjesNaar(null), "cookies alleen naar tweakers.net");

        // Doorverwijzingen bij het ophalen: een artikelpagina blijft op de eigen site en op https
        check("https://tweakers.net/nieuws/1/b.html".equals(Nieuws.volgende(pag, pag, "/nieuws/1/b.html", true))
                && "https://www.tweakers.net/nieuws/1/een.html".equals(Nieuws.volgende(pag, pag, "https://www.tweakers.net/nieuws/1/een.html", true))
                && "https://cdn.example.org/feed.xml".equals(Nieuws.volgende("https://x.example.org/rss", "https://x.example.org/rss", "https://cdn.example.org/feed.xml", false)), "doorverwijzing: relatief, www en (bij een feed) een andere site");
        String dv = "";
        try { Nieuws.volgende(pag, pag, "https://myprivacy.dpgmedia.nl/consent?siteKey=kzz6o4y8ybwvpkea&callbackUrl=https://tweakers.net/privacy-gate/store/", true); } catch (Nieuws.Doorverwezen e) { dv = "doorverwezen"; }
        check("doorverwezen".equals(dv) && geeftFout(() -> Nieuws.volgende(pag, pag, "http://tweakers.net/nieuws/1/een.html", true))
                && geeftFout(() -> Nieuws.volgende("https://x.example.org/rss", "https://x.example.org/rss", "http://x.example.org/rss", false)), "artikelpagina naar een andere site: doorverwezen; naar http: fout");
        check(Nieuws.weg(pag, "https://tweakers.net/nieuws/") && Nieuws.weg(pag, "https://tweakers.net/") && !Nieuws.weg(pag, pag) && !Nieuws.weg(pag, "https://tweakers.net/nieuws/1/een-nieuwe-titel.html")
                && !Nieuws.weg(pag, pag + "?x=1") && !Nieuws.weg("https://tweakers.net/nieuws/1/een", "https://tweakers.net/nieuws/1/een/"), "naar een pagina erboven = het artikel is weg; een nieuwe titel niet");
        gehaald.clear();
        NieuwsFeed.Feed dubbel = tweakers();
        NieuwsFeed.Artikel kopie = new NieuwsFeed.Artikel();
        kopie.titel = "een (kopie)"; kopie.link = dubbel.artikelen.get(0).link; kopie.sleutel = dubbel.artikelen.get(0).sleutel;
        dubbel.artikelen.add(1, kopie);
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", dubbel, null, System.currentTimeMillis() + 60_000, site);
        check(gehaald.size() == 2 && "https://tweakers.net/i/1.jpg".equals(dubbel.artikelen.get(1).beeld), "hetzelfde artikel twee keer in de feed: één keer ophalen: " + gehaald);

        // Het venster voor de cookiekeuze: alleen https en alleen de hosts van de bron
        check(Nieuws.cookieAdres("tweakers", "https://tweakers.net/nieuws/") && Nieuws.cookieAdres("tweakers", "https://pg.tweakers.net/api/x")
                && Nieuws.cookieAdres("tweakers", "https://myprivacy.dpgmedia.nl/consent?siteKey=a") && Nieuws.cookieAdres("tweakers", "https://myprivacy-static.dpgmedia.net/consent.js")
                && Nieuws.cookieAdres("tweakers", "https://pg.dpgmedia.nl/api/x") && Nieuws.cookieAdres("tweakers", "https://tweakimg.net/g/x.png") && Nieuws.cookieAdres("tweakers", "https://ic.tweakimg.net/a.jpg"),
                "toegestaan: Tweakers en de toestemmingspagina van DPG Media");
        check(!Nieuws.cookieAdres("tweakers", "http://tweakers.net/") && !Nieuws.cookieAdres("tweakers", "https://eviltweakers.net/") && !Nieuws.cookieAdres("tweakers", "https://tweakers.net.example.org/")
                && !Nieuws.cookieAdres("tweakers", "https://www.google-analytics.com/a.js") && !Nieuws.cookieAdres("nos", "https://nos.nl/") && !Nieuws.cookieAdres("tweakers", null)
                && !Nieuws.cookieAdres("tweakers", "javascript:alert(1)") && !Nieuws.cookieAdres("tweakers", "intent://tweakers.net/#Intent;end"), "geblokkeerd: andere sites, http en andere soorten adressen");
        check(!Nieuws.cookieAdres("tweakers", "https://sp.dpgmedia.net/sp.js") && !Nieuws.cookieAdres("tweakers", "https://c.dpgmedia.net/a/b") && !Nieuws.cookieAdres("tweakers", "https://pg.dpgmedia.net/api/metrics")
                && !Nieuws.cookieAdres("tweakers", "https://account.dpgmedia.nl/login") && !Nieuws.cookieAdres("tweakers", "https://dpgmedia.nl/"), "geblokkeerd: de meetdiensten en het inloggen van DPG Media");
        // De echte stroom: tweakers.net → myprivacy.dpgmedia.nl → tweakers.net/privacy-gate/store/ (bewaart) → tweakers.net
        String keuze = "https://myprivacy.dpgmedia.nl/consent?siteKey=kzz6o4y8ybwvpkea&callbackUrl=https://tweakers.net/privacy-gate/store/?returnUrl=https%3A%2F%2Ftweakers.net%2Fnieuws%2F";
        check("site".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/nieuws/")) && "keuze".equals(Nieuws.cookieStap("tweakers", keuze))
                && "bewaar".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/privacy-gate/store/?returnUrl=https%3A%2F%2Ftweakers.net%2Fnieuws%2F"))
                && "bewaar".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/privacygate-confirm?redirectUri=x")) && "site".equals(Nieuws.cookieStap("tweakers", "https://www.tweakers.net/"))
                && "site".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/nieuws")) && "keuze".equals(Nieuws.cookieStap("tweakers", "https://pg.dpgmedia.nl/x"))
                && "".equals(Nieuws.cookieStap("tweakers", "https://www.google.com/")) && "".equals(Nieuws.cookieStap("nos", "https://nos.nl/")), "stappen van het venster: site, keuze, bewaar");
        check("".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/my.tnet/login/")) && "".equals(Nieuws.cookieStap("tweakers", "https://tweakers.net/nieuws/245678/titel.html"))
                && "".equals(Nieuws.cookieStap("tweakers", "https://pg.tweakers.net/api/")) && "".equals(Nieuws.cookieStap("tweakers", "https://tweakimg.net/g/x.png"))
                && "".equals(Nieuws.cookieStap("tweakers", "https://myprivacy-static.dpgmedia.net/consent.js")), "als pagina geblokkeerd: inloggen, artikelen en wat alleen onderdeel van een pagina is");
        // Wat het venster zegt (keuzeGezien, bewaard, fout, cookies veranderd)
        String start = "https://tweakers.net/nieuws/", bewaar = "https://tweakers.net/privacy-gate/store/?returnUrl=x";
        check("al".equals(Nieuws.cookieVenster("tweakers", start, false, false, false, false)), "keuze was er al: site meteen");
        check("kiezen".equals(Nieuws.cookieVenster("tweakers", keuze, true, false, false, false)) && "".equals(Nieuws.cookieVenster("tweakers", bewaar, true, true, false, true))
                && "klaar".equals(Nieuws.cookieVenster("tweakers", start, true, true, false, true)), "keuze → bewaren → site met nieuwe cookies: klaar");
        check("nagaan".equals(Nieuws.cookieVenster("tweakers", start, true, true, false, false)) && "nagaan".equals(Nieuws.cookieVenster("tweakers", start, true, false, false, true)),
                "bewaren zonder nieuwe cookies, of zonder bewaren terug op de site: niet vanzelf klaar");
        check("al".equals(Nieuws.cookieVenster("tweakers", start, false, true, false, true)), "bewaren zonder de toestemmingspagina: niet vanzelf klaar");
        check("".equals(Nieuws.cookieVenster("tweakers", start, true, true, true, true)) && "".equals(Nieuws.cookieVenster("tweakers", keuze, true, false, true, false)),
                "een foutpagina (ook een 5xx op de site na het bewaren): niets veranderen");
        check("".equals(Nieuws.cookieVenster("tweakers", "https://tweakers.net/my.tnet/login/", true, true, false, true)) && "".equals(Nieuws.cookieVenster("nos", "https://nos.nl/", true, true, false, true)),
                "geblokkeerde pagina of andere bron: niets");
        gehaald.clear();
        NieuwsFeed.Feed tf3 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf3, tcache, System.currentTimeMillis() + 60_000, null);
        NieuwsFeed.Feed tf4 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf4, null, System.currentTimeMillis() + 60_000, null);
        check("https://tweakers.net/i/1.jpg".equals(tf3.artikelen.get(0).beeld) && tf4.artikelen.get(0).beeld.isEmpty() && !tf4.artikelen.get(0).zonderBeeld && gehaald.isEmpty(), "afbeeldingen uit: geen pagina's, wel wat de cache al had");
        Nieuws.Pagina weigert = (url, tot) -> { gehaald.add(url); throw new WebHaal.HttpFout(403); };
        NieuwsFeed.Feed tf5 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf5, null, System.currentTimeMillis() + 60_000, weigert);
        check(gehaald.size() == 1 && !tf5.artikelen.get(0).zonderBeeld && !tf5.artikelen.get(1).zonderBeeld && "fout".equals(tf5.beeldStand), "de site weigert: na één pagina stoppen, niets als zonder afbeelding onthouden");
        check("403".equals(tf5.beeldReden), "de reden: de HTTP-code");
        File tc5 = tmp("tweakers-reden");
        Nieuws.bewaarFeed(tc5, "tweakers", "https://tweakers.net/feeds/mixed.xml", tf5, nu);
        JSONObject c5 = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(tc5, "tweakers").toPath()), StandardCharsets.UTF_8));
        File td5 = tmp("tweakers-reden-dir");
        Nieuws.zetAan(td5, "tweakers", true);
        check("403".equals(c5.optString("beeldReden")) && "403".equals(bron(Nieuws.lijst(td5, tc5).getJSONArray("bronnen"), "tweakers").optString("beeldReden")), "de reden in de cache en in de lijst");
        gehaald.clear();
        NieuwsFeed.Feed tf6 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf6, c5, System.currentTimeMillis() + 60_000, site);
        check("ok".equals(tf6.beeldStand) && "".equals(tf6.beeldReden), "daarna lukt het: de reden is weg");
        NieuwsFeed.Feed tf7 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf7, c5, System.currentTimeMillis() + 60_000, null);
        check("fout".equals(tf7.beeldStand) && "403".equals(tf7.beeldReden), "afbeeldingen uit (niets opgehaald): stand en reden blijven");
        Nieuws.bewaarFeed(tc5, "tweakers", "https://tweakers.net/feeds/mixed.xml", tf6, nu);
        JSONObject c6 = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(tc5, "tweakers").toPath()), StandardCharsets.UTF_8));
        check(!c6.has("beeldReden") && !bron(Nieuws.lijst(td5, tc5).getJSONArray("bronnen"), "tweakers").has("beeldReden"), "geen reden: ook niet in de cache of de lijst");
        c6.put("beeldStand", "fout").put("beeldReden", "403");
        gehaald.clear();
        NieuwsFeed.Feed tf8 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf8, c6, System.currentTimeMillis() + 60_000, site);
        check(gehaald.isEmpty() && "fout".equals(tf8.beeldStand) && "403".equals(tf8.beeldReden), "alles al bekend (niets opgehaald): stand en reden blijven");
        NieuwsFeed.Feed tf9 = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tf9, c5, System.currentTimeMillis() + 60_000, (url, tot) -> { throw new Nieuws.Doorverwezen(); });
        check("cookiekeuze".equals(tf9.beeldStand) && "".equals(tf9.beeldReden), "cookiekeuze: de reden van de fout is weg");
        NieuwsFeed.Feed tfa = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tfa, c6, System.currentTimeMillis() + 3_000, (url, tot) -> { throw new WebHaal.TeTraag(); });
        NieuwsFeed.Feed tfb = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", tfb, null, System.currentTimeMillis() + 60_000, (url, tot) -> { throw new WebHaal.TeTraag(); });
        check("fout".equals(tfa.beeldStand) && "403".equals(tfa.beeldReden) && "fout".equals(tfb.beeldStand) && "traag".equals(tfb.beeldReden),
                "te traag: alleen een fout als de pagina zelf te lang duurde, niet als de tijd voor de hele bron op was");
        check(Nieuws.beeldLog("ok", "", false).equals("afbeeldingen van de pagina: ok") && Nieuws.beeldLog("ok", "", true).equals("afbeeldingen van de pagina: ok (als Tools)")
                && Nieuws.beeldLog("fout", "403", true).equals("afbeeldingen van de pagina: fout (403)") && Nieuws.beeldLog("fout", "", false).equals("afbeeldingen van de pagina: fout")
                && Nieuws.beeldLog("cookiekeuze", "", true).equals("afbeeldingen van de pagina: cookiekeuze") && Nieuws.beeldLog("", "403", true).isEmpty() && Nieuws.beeldLog(null, null, false).isEmpty(),
                "logregel: vaste woorden en de code, niets als er geen stand is");
        check(Nieuws.talen("nl-NL,en-US").equals("nl-NL,nl;q=0.9,en-US;q=0.8,en;q=0.7") && Nieuws.talen("en-GB").equals("en-GB,en;q=0.9")
                && Nieuws.talen("nl").equals("nl") && Nieuws.talen("nl-NL,nl,en").equals("nl-NL,nl;q=0.9,en;q=0.8")
                && Nieuws.talen(null).equals("nl-NL,nl;q=0.9,en;q=0.8") && Nieuws.talen("").equals("nl-NL,nl;q=0.9,en;q=0.8")
                && Nieuws.talen("nl-NL\r\nCookie: x,en").equals("en") && Nieuws.talen("a,b-c,ü-NL").equals("nl-NL,nl;q=0.9,en;q=0.8")
                && Nieuws.talen("de,fr,it,es,pt,pl,sv,da,fi,no,cs").split(",").length == 8
                && Nieuws.talen("nl-NL-u-mu-celsius,en-US").equals("nl-NL,nl;q=0.9,en-US;q=0.8,en;q=0.7") && Nieuws.talen("nl-NL-u-mu-celsius").equals("nl-NL,nl;q=0.9")
                && Nieuws.talen("zh-Hant-TW,NL-nl").equals("zh-TW,zh;q=0.9,nl-NL;q=0.8,nl;q=0.7") && Nieuws.talen("es-419").equals("es-419,es;q=0.9")
                && Nieuws.talen("de-DE,fr-FR,it-IT,es-ES,pt-PT").equals("de-DE,de;q=0.9,fr-FR;q=0.8,fr;q=0.7,it-IT;q=0.6,it;q=0.5,es-ES;q=0.4,es;q=0.3"),
                "Accept-Language uit de talen van de telefoon, zoals de WebView: alleen geldige taalcodes, hooguit acht");
        check("traag".equals(Nieuws.reden(new java.net.SocketTimeoutException())) && "traag".equals(Nieuws.reden(new WebHaal.TeTraag()))
                && "verbinding".equals(Nieuws.reden(new java.net.UnknownHostException("x"))) && "verbinding".equals(Nieuws.reden(new java.net.ConnectException()))
                && "beveiliging".equals(Nieuws.reden(new javax.net.ssl.SSLHandshakeException("x"))) && "anders".equals(Nieuws.reden(new RuntimeException("geheim: tweakers.net/nieuws/1"))),
                "reden: alleen vaste woorden, nooit de fouttekst");
        // Artikelpagina's met de User-Agent van de WebView (de cookies horen bij die browser)
        String wvUa = "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/AP2A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.0.0 Mobile Safari/537.36";
        check(wvUa.equals(Nieuws.paginaUa(wvUa)) && wvUa.equals(Nieuws.paginaUa(" " + wvUa + " ")) && Nieuws.UA.equals(Nieuws.paginaUa(null)) && Nieuws.UA.equals(Nieuws.paginaUa(""))
                && Nieuws.UA.equals(Nieuws.paginaUa("Mozilla\r\nCookie: x=1")) && Nieuws.UA.equals(Nieuws.paginaUa("Mozilla/5.0 (Linux; Android 14; Ünïcode)"))
                && Nieuws.UA.equals(Nieuws.paginaUa(new String(new char[600]).replace('\0', 'a'))), "User-Agent van de WebView, anders de eigen naam (en nooit iets wat de kopregel breekt)");
        List<String> namen = new ArrayList<>();
        Nieuws.WebPagina alsTools = new Nieuws.WebPagina((url, tot, ua) -> { namen.add(ua); if (!Nieuws.UA.equals(ua)) throw new WebHaal.HttpFout(403); WebHaal.Antwoord ant = new WebHaal.Antwoord(); ant.data = "<head></head>".getBytes(StandardCharsets.UTF_8); return ant; }, wvUa);
        alsTools.haal("https://tweakers.net/nieuws/1/een.html", nu + 60_000);
        alsTools.haal("https://tweakers.net/nieuws/2/twee.html", nu + 60_000);
        check(namen.equals(Arrays.asList(wvUa, Nieuws.UA, Nieuws.UA)) && alsTools.alsTools(), "weigert de site de WebView-naam: die pagina nog eens als Tools, de rest van de ronde ook: " + namen);
        namen.clear();
        Nieuws.WebPagina alsWv = new Nieuws.WebPagina((url, tot, ua) -> { namen.add(ua); WebHaal.Antwoord ant = new WebHaal.Antwoord(); ant.data = "<head></head>".getBytes(StandardCharsets.UTF_8); return ant; }, wvUa);
        alsWv.haal("https://tweakers.net/nieuws/1/een.html", nu + 60_000);
        alsWv.haal("https://tweakers.net/nieuws/2/twee.html", nu + 60_000);
        check(namen.equals(Arrays.asList(wvUa, wvUa)) && !alsWv.alsTools(), "lukt het met de WebView-naam: geen tweede poging");
        for (int code : new int[]{403, 404, 503}) {
            namen.clear();
            String fout = null;
            try {
                new Nieuws.WebPagina((url, tot, ua) -> { namen.add(ua); throw new WebHaal.HttpFout(code); }, code == 403 ? null : wvUa).haal("https://tweakers.net/nieuws/1/een.html", nu + 60_000);
            } catch (WebHaal.HttpFout e) { fout = String.valueOf(e.code); }
            check(String.valueOf(code).equals(fout) && namen.size() == 1, code + ": geen tweede poging (403 als het al de eigen naam was), de fout gaat door");
        }
        namen.clear();
        try {
            new Nieuws.WebPagina((url, tot, ua) -> { namen.add(ua); throw new WebHaal.HttpFout(403); }, wvUa).haal("https://tweakers.net/nieuws/1/een.html", nu + 60_000);
            check(false, "beide namen geweigerd: een fout");
        } catch (WebHaal.HttpFout e) { check(e.code == 403 && namen.size() == 2, "beide namen geweigerd: 403, twee pogingen"); }
        gehaald.clear();
        NieuwsFeed.Feed nosf = tweakers();
        Nieuws.beelden("nos", "https://feeds.nos.nl/nosnieuwsalgemeen", nosf, null, System.currentTimeMillis() + 60_000, site);
        NieuwsFeed.Feed veel = new NieuwsFeed.Feed();
        for (int i = 0; i < 30; i++) { NieuwsFeed.Artikel x = new NieuwsFeed.Artikel(); x.link = "https://tweakers.net/nieuws/" + (100 + i) + "/x.html"; x.sleutel = x.link; x.titel = "x" + i; veel.artikelen.add(x); }
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", veel, null, System.currentTimeMillis() + 60_000, site);
        check(gehaald.size() == Nieuws.MAX_PAGINAS && veel.artikelen.get(0).beeld.endsWith("/i/100.jpg") && veel.artikelen.get(29).beeld.isEmpty(), "andere bronnen niet; hooguit " + Nieuws.MAX_PAGINAS + " pagina's per ronde: " + gehaald.size());
        gehaald.clear();
        NieuwsFeed.Feed traag = tweakers();
        Nieuws.beelden("tweakers", "https://tweakers.net/feeds/mixed.xml", traag, null, System.currentTimeMillis() - 1, (url, tot) -> {
            gehaald.add(url);
            if (System.currentTimeMillis() >= tot) throw new WebHaal.TeTraag();
            return "";
        });
        check(gehaald.isEmpty() && traag.artikelen.get(0).beeld.isEmpty() && !traag.artikelen.get(0).zonderBeeld, "geen tijd meer: geen pagina's, niets onthouden");
        Nieuws.zetAan(dir, "nu", true);
        Nieuws.zetAan(dir, "rijnmond", false);
        bs = Nieuws.bronnen(dir);
        check(bron(bs, "nu").optBoolean("aan") && !bron(bs, "rijnmond").optBoolean("aan"), "aan- en uitzetten bewaard");
        check(geeftFout(() -> Nieuws.zetAan(dir, "bestaat-niet", true)), "onbekende bron: fout");
        check(Nieuws.cacheBestand(cache, "nos").equals(new File(cache, "nos.json")) && Nieuws.cacheBestand(cache, "e0123456789abcdef").getParentFile().equals(cache), "cachebestand van een bron staat in de cachemap");
        for (int i = 0; i < bs.length(); i++) Nieuws.cacheBestand(cache, bs.getJSONObject(i).getString("id")); // elke bron (ook de vaste) heeft een geldig id
        for (String slecht : new String[]{"../dir/bronnen", "a/b", "", "NOS", null}) {
            boolean geweigerd;
            try { Nieuws.cacheBestand(cache, slecht); geweigerd = false; } catch (IllegalArgumentException x) { geweigerd = true; }
            check(geweigerd, "geen bron-id, geen cachebestand: " + slecht);
        }

        // Eigen bronnen
        JSONObject e = Nieuws.voegToe(dir, "https://blog.example.org/feed", "Mijn <b>blog</b> &amp; meer");
        check(e.getString("id").matches("e[0-9a-f]{16}") && e.optBoolean("eigen") && e.optBoolean("aan"), "eigen bron: id e…, aan: " + e);
        check("Mijn blog & meer".equals(e.getString("naam")), "naam als tekst: " + e.getString("naam"));
        JSONObject al = Nieuws.voegToe(dir, "https://www.blog.example.org/feed/", "Anders");
        check(al.optBoolean("al") && al.getString("id").equals(e.getString("id")), "zelfde feed (www., /) niet dubbel");
        JSONObject nos = Nieuws.voegToe(dir, "http://feeds.nos.nl/nosnieuwsalgemeen", "NOS");
        check(nos.optBoolean("al") && "nos".equals(nos.getString("id")), "adres van een bekende bron: die bron");
        Nieuws.zetAan(dir, "tweakers", false);
        check(Nieuws.voegToe(dir, "https://tweakers.net/feeds/mixed.xml", "").optBoolean("al") && bron(Nieuws.bronnen(dir), "tweakers").optBoolean("aan"), "bekende bron die uit stond: weer aan");
        check("x.example.org".equals(Nieuws.voegToe(dir, "https://www.x.example.org/rss", "  ").getString("naam")), "zonder titel: de site als naam");
        File vol = tmp("vol");
        for (int i = 0; i < Nieuws.MAX_EIGEN; i++) Nieuws.voegToe(vol, "https://site" + i + ".example.org/rss", "Site " + i);
        check(geeftFout(() -> Nieuws.voegToe(vol, "https://nog.example.org/rss", "Te veel")), "hooguit " + Nieuws.MAX_EIGEN + " eigen bronnen");

        // Verwijderen: alleen eigen bronnen, met de cache
        File cf = new File(cache, e.getString("id") + ".json");
        Nieuws.bewaarFeed(cache, e.getString("id"), "https://blog.example.org/feed", rss(), nu);
        check(cf.isFile(), "cache van de eigen bron");
        Nieuws.verwijder(dir, cache, e.getString("id"));
        check(bron(Nieuws.bronnen(dir), e.getString("id")) == null && !cf.exists(), "eigen bron en zijn cache weg");
        check(geeftFout(() -> Nieuws.verwijder(dir, cache, "nos")), "een bekende bron kan niet weg (alleen uit)");

        // Onleesbaar bestand: niet overschreven maar opzij gezet
        File kapot = tmp("kapot");
        Files.write(new File(kapot, "bronnen.json").toPath(), "{kapot".getBytes(StandardCharsets.UTF_8));
        check(Nieuws.bronnen(kapot).length() == Nieuws.STANDAARD.length, "onleesbare bronnen: de standaard");
        Nieuws.zetAan(kapot, "nu", true);
        check(new File(kapot, "bronnen-onleesbaar.json").isFile() && bron(Nieuws.bronnen(kapot), "nu").optBoolean("aan"), "onleesbaar bestand opzij gezet, nieuw bestand werkt");
        Files.write(new File(kapot, "bronnen.json").toPath(), ("{\"standaard\":{},\"eigen\":[{\"id\":\"e../../x\",\"url\":\"https://a.example.org/\"},"
                + "{\"id\":\"eabc\",\"url\":\"http://a.example.org/\"},{\"id\":\"eabd\",\"naam\":\"<i>Goed</i>\",\"url\":\"https://b.example.org/rss\"}]}").getBytes(StandardCharsets.UTF_8));
        JSONArray kb = Nieuws.bronnen(kapot);
        check(kb.length() == Nieuws.STANDAARD.length + 1 && "Goed".equals(bron(kb, "eabd").getString("naam")), "eigen bronnen met een rare id of zonder https genegeerd");

        // Cache en overzicht
        Nieuws.zetAan(dir, "nu", false);
        int nieuw = Nieuws.bewaarFeed(cache, "nos", "https://nieuws.example.org/rss.xml", rss(), nu);
        check(nieuw == 0, "eerste keer: niets 'nieuw' (alles is nieuw)");
        JSONObject l = Nieuws.lijst(dir, cache);
        JSONArray as = l.getJSONArray("artikelen");
        check(as.length() == 4, "4 artikelen in het overzicht: " + as.length());
        JSONObject zonder = art(as, "Zonder datum");
        check(zonder != null && zonder.getLong("datum") == nu, "zonder datum: het moment van ophalen");
        check(as.getJSONObject(0).getLong("datum") >= as.getJSONObject(as.length() - 1).getLong("datum"), "nieuwste eerst");
        JSONObject brug = art(as, "Brug");
        check("https://nieuws.example.org/artikel/1?id=7#top".equals(brug.getString("link")), "volgparameters uit de link: " + brug.getString("link"));
        check("https://nieuws.example.org/relatief/3".equals(zonder.getString("link")), "relatieve link afgemaakt: " + zonder.getString("link"));
        check(brug.getString("sam").startsWith("Eerste alinea") && !brug.has("blokken") && brug.getInt("lang") > 50, "overzicht: samenvatting, zonder de hele tekst");
        check(brug.getString("id").matches("n[0-9a-f]{16}") && "nos".equals(brug.getString("bron")), "artikel-id en bron");
        check(bron(l.getJSONArray("bronnen"), "nos").getInt("aantal") == 4 && bron(l.getJSONArray("bronnen"), "nos").getLong("t") == nu, "bron: aantal en tijd");
        check(!l.optBoolean("bezig"), "niet bezig");
        // Tweede keer: oud artikel houdt zijn tijd, een nieuw artikel telt
        NieuwsFeed.Feed meer = rss();
        NieuwsFeed.Artikel extra = new NieuwsFeed.Artikel();
        extra.titel = "Net binnen"; extra.sleutel = "extra-1"; extra.datum = nu + 3_000_000L;
        meer.artikelen.add(extra);
        NieuwsFeed.Artikel toekomst = new NieuwsFeed.Artikel();
        toekomst.titel = "Uit de toekomst"; toekomst.sleutel = "toekomst"; toekomst.datum = nu + 100L * 86_400_000L;
        meer.artikelen.add(toekomst);
        nieuw = Nieuws.bewaarFeed(cache, "nos", "https://nieuws.example.org/rss.xml", meer, nu + 3_600_000L);
        as = Nieuws.lijst(dir, cache).getJSONArray("artikelen");
        check(nieuw == 2 && as.length() == 6, "tweede keer: 2 nieuw: " + nieuw);
        check(art(as, "Zonder datum").getLong("datum") == nu, "zonder datum: houdt de eerste tijd");
        check(art(as, "Uit de toekomst").getLong("datum") == nu + 3_600_000L, "datum in de toekomst: het moment van ophalen");
        // Mislukt: oude artikelen blijven, met de fout
        Nieuws.bewaarFout(cache, "nos", "Geen verbinding", nu + 7_200_000L);
        l = Nieuws.lijst(dir, cache);
        JSONObject nb = bron(l.getJSONArray("bronnen"), "nos");
        check(l.getJSONArray("artikelen").length() == 6 && "Geen verbinding".equals(nb.optString("fout")) && nb.getLong("poging") == nu + 7_200_000L, "mislukt: artikelen blijven, fout erbij");
        // Een ronde die pas klaar is na een nieuwere (een trage site): overschrijft niets
        check(Nieuws.bewaarFeed(cache, "nos", "https://nieuws.example.org/rss.xml", rss(), nu + 1_800_000L) == 0, "oudere ronde: niets nieuws");
        Nieuws.bewaarFout(cache, "nos", "Oud", nu + 1_800_000L);
        l = Nieuws.lijst(dir, cache);
        nb = bron(l.getJSONArray("bronnen"), "nos");
        check(l.getJSONArray("artikelen").length() == 6 && "Geen verbinding".equals(nb.optString("fout")) && nb.getLong("poging") == nu + 7_200_000L, "oudere ronde overschrijft de nieuwere niet");
        // Klok teruggezet: een bewaarde tijd in de toekomst houdt bijwerken niet tegen
        File dk = tmp("klok-dir"), ck = tmp("klok-cache");
        long morgen = System.currentTimeMillis() + 86_400_000L;
        Nieuws.bewaarFout(ck, "nos", "Geen verbinding", morgen);
        Nieuws.bewaarFeed(ck, "nos", "https://x.example.org/", rss(), nu);
        l = Nieuws.lijst(dk, ck);
        check(l.getJSONArray("artikelen").length() > 0 && bron(l.getJSONArray("bronnen"), "nos").getLong("t") == nu, "tijd in de toekomst (klok teruggezet): toch bijgewerkt");
        Nieuws.bewaarFeed(ck, "nos", "https://x.example.org/", rss(), morgen);
        Nieuws.bewaarFout(ck, "nos", "Geen verbinding", morgen);
        boolean nosTeDoen = false;
        for (String[] b : Nieuws.teDoen(dk, ck, false, nu)) nosTeDoen |= "nos".equals(b[0]);
        check(nosTeDoen, "bijgewerkt of mislukt 'morgen' (klok teruggezet): vanzelf weer bijwerken");
        // Bron uit: niet in het overzicht
        Nieuws.zetAan(dir, "nos", false);
        l = Nieuws.lijst(dir, cache);
        check(l.getJSONArray("artikelen").length() == 0 && bron(l.getJSONArray("bronnen"), "nos").getInt("aantal") == 0, "bron uit: geen artikelen");
        Nieuws.zetAan(dir, "nos", true);
        // Teveel per bron
        NieuwsFeed.Feed groot = new NieuwsFeed.Feed();
        for (int i = 0; i < 90; i++) { NieuwsFeed.Artikel x = new NieuwsFeed.Artikel(); x.titel = "Bericht " + i; x.sleutel = "g" + i; x.datum = nu - i * 60_000L; groot.artikelen.add(x); }
        Nieuws.bewaarFeed(cache, "rijnmond", "https://rijnmond.example.org/", groot, nu);
        Nieuws.zetAan(dir, "rijnmond", true);
        as = Nieuws.lijst(dir, cache).getJSONArray("artikelen");
        check(as.length() == 6 + Nieuws.MAX_PER_BRON && art(as, "Bericht 89") == null && art(as, "Bericht 59") != null, "hooguit " + Nieuws.MAX_PER_BRON + " per bron, de nieuwste: " + as.length());
        Nieuws.zetAan(dir, "rijnmond", false);

        // Een artikel lezen
        String id = brug.getString("id");
        JSONObject heel = Nieuws.artikel(dir, cache, id);
        check(heel.getJSONArray("blokken").length() >= 5 && "NOS Nieuws".equals(heel.getString("bronnaam")) && !heel.getBoolean("isBewaard") && !heel.getBoolean("gelezen"), "artikel met de hele tekst en de naam van de bron");
        check(heel.getJSONArray("blokken").getJSONObject(1).optInt("k") == 1, "tussenkop gemarkeerd");
        check(geeftFout(() -> Nieuws.artikel(dir, cache, "../bronnen")) && geeftFout(() -> Nieuws.artikel(dir, cache, "n0000000000000000")), "onbekend of raar id: fout");

        // Gelezen
        Nieuws.gelezen(dir, new JSONArray().put(id).put("../x").put(art(as, "Tweede").getString("id")), true, nu);
        JSONArray gl = Nieuws.lijst(dir, cache).getJSONArray("gelezen");
        check(gl.length() == 2 && bevat(gl, id), "gelezen (rare id genegeerd): " + gl);
        check(Nieuws.artikel(dir, cache, id).getBoolean("gelezen"), "artikel weet dat het gelezen is");
        Nieuws.gelezen(dir, new JSONArray().put(art(as, "Tweede").getString("id")), false, nu);
        check(Nieuws.lijst(dir, cache).getJSONArray("gelezen").length() == 1, "weer ongelezen");

        // Bewaren
        Nieuws.bewaar(dir, cache, id, true, nu + 1);
        JSONArray bw = Nieuws.lijst(dir, cache).getJSONArray("bewaard");
        check(bw.length() == 1 && bw.getJSONObject(0).getString("id").equals(id) && bw.getJSONObject(0).getLong("bewaard") == nu + 1 && "NOS Nieuws".equals(bw.getJSONObject(0).getString("bronnaam")), "bewaard, met tijd en bronnaam");
        Nieuws.bewaar(dir, cache, id, true, nu + 2);
        check(Nieuws.lijst(dir, cache).getJSONArray("bewaard").length() == 1, "twee keer bewaren = één keer");
        check(new File(cache, "nos.json").delete(), "cache weg (bijv. Android ruimt op)");
        heel = Nieuws.artikel(dir, cache, id);
        check(heel.getBoolean("isBewaard") && heel.getJSONArray("blokken").length() >= 5, "bewaard artikel blijft leesbaar zonder cache");
        check(geeftFout(() -> Nieuws.bewaar(dir, cache, "n00000000000000ff", true, nu)), "bewaren van iets wat er niet is: fout");
        // Gelezen van een bewaard artikel blijft, ook na 60 dagen; de rest valt weg
        long later = nu + Nieuws.GELEZEN_BEWAREN + 86_400_000L;
        Nieuws.gelezen(dir, new JSONArray().put("n00000000000000aa"), true, nu);
        Nieuws.gelezen(dir, new JSONArray(), true, later);
        gl = Nieuws.lijst(dir, cache).getJSONArray("gelezen");
        check(gl.length() == 1 && bevat(gl, id), "na 60 dagen: alleen het bewaarde artikel nog gelezen: " + gl);
        Nieuws.bewaar(dir, cache, id, false, later);
        check(Nieuws.lijst(dir, cache).getJSONArray("bewaard").length() == 0, "niet meer bewaard");
        Nieuws.bewaar(dir, cache, id, true, later + 1);
        bw = Nieuws.lijst(dir, cache).getJSONArray("bewaard");
        check(bw.length() == 1 && bw.getJSONObject(0).getString("id").equals(id) && Nieuws.artikel(dir, cache, id).getJSONArray("blokken").length() >= 5,
                "per ongeluk niet meer bewaard: opnieuw bewaren kan, ook als het niet meer in de feed staat");
        Nieuws.bewaar(dir, cache, id, false, later + 2);

        // Wat bijgewerkt moet worden
        File d2 = tmp("todo-dir"), c2 = tmp("todo-cache");
        check(Nieuws.teDoen(d2, c2, false, nu).size() == 3, "zonder cache: de drie bronnen die aan staan (NOS, Rijnmond, AI Report)");
        Nieuws.bewaarFeed(c2, "nos", "https://x.example.org/", rss(), nu);
        Nieuws.bewaarFeed(c2, "aireport", "https://x.example.org/", rss(), nu);
        Nieuws.bewaarFout(c2, "rijnmond", "Geen verbinding", nu);
        check(Nieuws.teDoen(d2, c2, false, nu + 60_000L).isEmpty(), "net bijgewerkt of net mislukt: niets");
        check(Nieuws.teDoen(d2, c2, true, nu + 60_000L).size() == 3, "met de hand: alles wat aan staat");
        check(Nieuws.teDoen(d2, c2, false, nu + Nieuws.VERS + 1).size() == 3, "na een kwartier: weer bijwerken");
        Files.write(new File(c2, "weg.json").toPath(), "{}".getBytes(StandardCharsets.UTF_8));
        Nieuws.ruimOp(d2, c2);
        check(!new File(c2, "weg.json").exists() && new File(c2, "nos.json").isFile(), "opruimen: cache van onbekende bronnen weg");

        // Adressen
        check("https://nos.nl".equals(Nieuws.adres(" nos.nl ")), "nos.nl → https://nos.nl");
        check("https://x.example.org/feed".equals(Nieuws.adres("http://x.example.org/feed")), "http → https");
        check("https://x.example.org/rss".equals(Nieuws.adres("feed://x.example.org/rss")), "feed:// → https");
        check(geeftFout(() -> Nieuws.adres("")) && geeftFout(() -> Nieuws.adres("ftp://x.example.org/")) && geeftFout(() -> Nieuws.adres("geen adres.nl"))
                && geeftFout(() -> Nieuws.adres("localhost")) && geeftFout(() -> Nieuws.adres("https://user:pw@x.example.org/")), "ongeldige adressen geweigerd");
        check(!Nieuws.https("http://x.example.org/") && Nieuws.https("https://x.example.org/a?b=c"), "alleen https");
        check(!Nieuws.https("https://192.168.1.1/feed") && !Nieuws.https("https://localhost./rss") && geeftFout(() -> Nieuws.adres("10.0.0.2/rss")) && geeftFout(() -> Nieuws.adres("http://[::1]/"))
                && geeftFout(() -> Nieuws.adres("nas.local/feed")), "geen adressen op het toestel of in het thuisnetwerk");
        for (String ip : new String[]{"127.0.0.1", "10.0.0.8", "192.168.2.1", "172.20.1.1", "169.254.3.4", "100.100.1.1", "0.0.0.0", "224.0.0.1", "240.0.0.1", "255.255.255.255", "::1", "fe80::1", "fd12:3456::1", "::ffff:127.0.0.1", "::ffff:192.168.1.1"})
            check(NetAdres.intern(InetAddress.getByName(ip)), "naam die naar " + ip + " wijst: niet ophalen");
        byte[] mapped = new byte[16];
        mapped[10] = (byte) 0xff; mapped[11] = (byte) 0xff; mapped[12] = 10; mapped[15] = 1;
        check(NetAdres.intern(Inet6Address.getByAddress(null, mapped, -1)), "IPv6-vorm van 10.0.0.1: niet ophalen");
        mapped[12] = 8; mapped[13] = 8; mapped[14] = 8; mapped[15] = 8;
        check(!NetAdres.intern(Inet6Address.getByAddress(null, mapped, -1)), "IPv6-vorm van 8.8.8.8: openbaar");
        for (String ip : new String[]{"198.18.0.1", "198.19.255.254", "192.0.0.8", "64:ff9b::7f00:1", "64:ff9b::c0a8:101", "64:ff9b:1::808:808", "2002:7f00:1::1", "2002:c0a8:101::1", "2002:a00:1::", "::127.0.0.1", "::10.0.0.1", "::ffff:0:808:808", "100::1", "2001:0:4136:e378::1", "2001:db8::1"})
            check(NetAdres.intern(InetAddress.getByName(ip)), "niet openbaar (testnet, NAT64, 6to4 of ingebed IPv4): " + ip);
        for (String ip : new String[]{"145.58.29.30", "8.8.8.8", "2a00:1450::1", "100.128.0.1", "198.20.0.1", "198.17.255.1", "64:ff9b::808:808", "2001:4860::8888", "2606:4700::1111", "100:1::1", "2002:808:808::1"}) check(!NetAdres.intern(InetAddress.getByName(ip)), "openbaar adres " + ip);
        check("nu".equals(Nieuws.bekendeSite("https://www.nu.nl/")) && "nos-sport".equals(Nieuws.bekendeSite("https://nos.nl/sport")) && Nieuws.bekendeSite("https://nu.nl/rss/Sport") == null, "bekende sites");
        check("https://a.example.org/x?id=1&b=2#k".equals(Nieuws.schoon("https://a.example.org/x?utm_source=rss&id=1&at_medium=RSS&b=2&fbclid=z#k")), "volgparameters weg, de rest blijft");
        check("https://a.example.org/x".equals(Nieuws.schoon("https://a.example.org/x?utm_campaign=y")), "alleen volgparameters: geen ? meer");
        check("".equals(Nieuws.link("javascript:alert(1)", "https://a.example.org/")) && "".equals(Nieuws.link("data:text/html,x", "https://a.example.org/")), "link: alleen http(s)");

        // Feed op een webpagina
        String html = new String(Files.readAllBytes(Paths.get("tests/jvm/nieuws/pagina.html")), StandardCharsets.UTF_8);
        check("https://site.example.org/feed.xml?soort=alles&taal=nl".equals(Nieuws.zoekFeed(html, "https://site.example.org/nieuws/")), "feed op de pagina gevonden (https, relatief): " + Nieuws.zoekFeed(html, "https://site.example.org/nieuws/"));
        check(Nieuws.zoekFeed("<link rel=\"alternate\" type=\"application/rss+xml\" href=\"http://x.example.org/rss\">", "https://x.example.org/") == null, "feed via http: niet");
        check(Nieuws.zoekFeed("<link rel=\"stylesheet\" type=\"application/rss+xml\" href=\"/rss\">", "https://x.example.org/") == null, "geen alternate: niet");
        check(Nieuws.zoekFeed("<link rel=\"alternate\" type=\"application/rss+xml\" href=\">", "https://x.example.org/") == null, "een losse \" in een link-tag: geen fout");

        // Fouten voor Rene
        check("Geen verbinding".equals(Nieuws.kort(new java.net.UnknownHostException("x"))) && "Geen verbinding".equals(Nieuws.kort(new java.net.SocketTimeoutException())), "geen netwerk");
        check("Geen veilige verbinding met de nieuwssite".equals(Nieuws.kort(new javax.net.ssl.SSLHandshakeException("cert"))), "certificaat");
        check("Feed is te groot".equals(Nieuws.kort(new java.io.IOException("Feed is te groot"))), "te groot");
        check("Bijwerken lukt niet".equals(Nieuws.kort(new RuntimeException("NullPointer at x.y"))), "onbekende fout: geen technische tekst");
        check("Deze feed is niet goed leesbaar".equals(Nieuws.kort(new org.xml.sax.SAXParseException("x", null))), "kapotte XML");
        check("Deze feed wordt niet gelezen (onveilige opbouw)".equals(Nieuws.kort(new NieuwsFeed.Onveilig())), "onveilige opbouw: eigen tekst");
        check("Toevoegen lukt niet".equals(Nieuws.kort(new RuntimeException("x"), "Toevoegen lukt niet")) && "Geen verbinding".equals(Nieuws.kort(new java.net.UnknownHostException("x"), "Toevoegen lukt niet")),
                "toevoegen: eigen tekst bij een onbekende fout");

        // Backup: nieuws/ gaat mee in Alle appgegevens, niet in de Android-backup
        check(AppData.FILE_KNOWN.contains("nieuws") && !AppData.FILE_SKIP.containsKey("nieuws"), "Alle appgegevens: nieuws/ gaat mee");
        String br = new String(Files.readAllBytes(Paths.get("app/res/xml/backup_rules.xml")), StandardCharsets.UTF_8);
        String dr = new String(Files.readAllBytes(Paths.get("app/res/xml/data_rules.xml")), StandardCharsets.UTF_8);
        String ex = "<exclude domain=\"file\" path=\"nieuws/\" />";
        int cb = dr.indexOf("<cloud-backup>"), dt = dr.indexOf("<device-transfer>");
        check(br.contains(ex) && cb >= 0 && dt > cb && dr.substring(cb, dt).contains(ex) && dr.substring(dt).contains(ex), "Android-backup en overzetten: nieuws/ uitgesloten");
        for (String c : new String[]{"app_webview/Cookies", "app_webview/Cookies-journal", "app_webview/Cookies-wal", "app_webview/Cookies-shm", "app_webview/Default/Cookies",
                "app_webview/Default/Cookies-journal", "app_webview/Default/Cookies-wal", "app_webview/Default/Cookies-shm", "app_webview/Default/Network/"}) {
            String wv = "<exclude domain=\"root\" path=\"" + c + "\" />";
            check(br.contains(wv) && dr.substring(cb, dt).contains(wv) && dr.substring(dt).contains(wv), "Android-backup en overzetten: cookies van de WebView uitgesloten: " + c);
        }
        String heelWv = "path=\"app_webview/\"";
        check(!br.contains(heelWv) && !dr.contains(heelWv), "de rest van app_webview/ (localStorage met de instellingen van de interface) gaat wel mee");

        instellingen();
        sitemap();

        System.out.println(fails == 0 ? "alles goed" : fails + " fout(en)");
        System.exit(fails == 0 ? 0 : 1);
    }

    /** Instellingen per bron: voor elke bron hetzelfde (ook inloggen), opslaan, terugzetten, en wat er bij het ophalen meegaat. */
    static void instellingen() throws Exception {
        File dir = tmp("inst"), cache = tmp("inst-cache");
        JSONArray bs = Nieuws.bronnen(dir);
        // AI Report: een bekende bron, standaard aan, inloggen standaard aan (lezen in Tools), de feed zoekt Tools op de site
        JSONObject ai = bron(bs, "aireport");
        check(ai != null && ai.optBoolean("aan") && ai.optBoolean("inlog") && "app".equals(ai.optString("lezen")) && "https://www.aireport.nl/".equals(ai.optString("inlogStart"))
                && "aireport.nl *.aireport.nl *.beehiiv.com".equals(ai.optString("inlogSites")) && !ai.optBoolean("aangepast"), "AI Report: bekende bron, aan, inloggen aan: " + ai);
        check("aireport".equals(Nieuws.bekendeSite("https://www.aireport.nl/")) && "aireport".equals(Nieuws.bekendeSite("aireport.nl")), "aireport.nl intikken: de bekende bron");
        // Zelf al op de (latere) standaard gezet: werkt, en telt niet als aangepast; een andere waarde wel
        File dirZelf = tmp("inst-zelf");
        java.nio.file.Files.write(new File(dirZelf, "bronnen.json").toPath(), new JSONObject().put("v", 2).put("instellingen",
                new JSONObject().put("aireport", new JSONObject().put("alleen", "aireport.nl/artikel/"))).toString().getBytes(StandardCharsets.UTF_8));
        JSONObject zelf = bron(Nieuws.bronnen(dirZelf), "aireport");
        check("aireport.nl/artikel/".equals(zelf.optString("alleen")) && !zelf.optBoolean("aangepast"), "alleen gelijk aan de standaard: niet aangepast: " + zelf);
        java.nio.file.Files.write(new File(dirZelf, "bronnen.json").toPath(), new JSONObject().put("v", 2).put("instellingen",
                new JSONObject().put("aireport", new JSONObject().put("alleen", "aireport.nl/p/"))).toString().getBytes(StandardCharsets.UTF_8));
        zelf = bron(Nieuws.bronnen(dirZelf), "aireport");
        check("aireport.nl/p/".equals(zelf.optString("alleen")) && zelf.optBoolean("aangepast"), "een andere alleen: aangepast");
        for (String[] il : Nieuws.INLOG_STANDAARD) check(Nieuws.standaard(il[0]) != null && Nieuws.siteMag(il[2], il[1]) && il[2].equals(geen(() -> Nieuws.sitesNetjes(il[2]))), "inlog " + il[0] + ": bekende bron, inlogpagina bij de sites");
        // Elke bron heeft dezelfde velden
        for (int i = 0; i < bs.length(); i++) {
            JSONObject b = bs.getJSONObject(i);
            boolean alles = true;
            for (String k : new String[]{"id", "naam", "url", "aan", "eigen", "alleen", "pagina", "cookiekeuze", "inlog", "inlogStart", "inlogSites", "lezen", "derden", "aangepast"}) alles &= b.has(k);
            check(alles && Nieuws.siteMag(b.optString("inlogSites"), b.optString("inlogStart")), "bron " + b.optString("id") + ": alle instellingen, inlogpagina hoort bij de sites");
        }
        check("https://nos.nl/".equals(bron(bs, "nos").optString("inlogStart")) && "nos.nl *.nos.nl".equals(bron(bs, "nos").optString("inlogSites")) && !bron(bs, "nos").optBoolean("inlog")
                && "browser".equals(bron(bs, "nos").optString("lezen")), "NOS: inloggen uit, begin bij de site van de bron");
        check(bron(bs, "tweakers").optBoolean("pagina") && bron(bs, "tweakers").optBoolean("cookiekeuze") && "tweakers.net/nieuws/".equals(bron(bs, "tweakers").optString("alleen")), "Tweakers: afbeeldingen van de pagina en alleen nieuws, zoals voorheen");

        // Sites
        check("aireport.nl *.beehiiv.com".equals(geen(() -> Nieuws.sitesNetjes(" https://www.AIreport.nl/login, *.beehiiv.com aireport.nl "))), "sites netjes: zonder https://, www. en pad, geen dubbele");
        for (String fout : new String[]{"", "*.com", "localhost", "192.168.1.1", "a b.c/ *.", "voor beeld", "x..nl", "-a.nl"}) check(geeftFout(() -> Nieuws.sitesNetjes(fout)), "ongeldige sites geweigerd: '" + fout + "'");
        check("https://www.aireport.nl/?token=a1&x=2".equals(Nieuws.httpsVersie("aireport.nl *.beehiiv.com", "http://www.aireport.nl/?token=a1&x=2"))
                && "https://aireport.nl/".equals(Nieuws.httpsVersie("aireport.nl", "HTTP://AIREPORT.NL"))
                && "https://aireport.nl/p/x".equals(Nieuws.httpsVersie("aireport.nl", "http://aireport.nl:80/p/x")), "inlog: http op een toegestane site wordt https");
        check(Nieuws.httpsVersie("aireport.nl", "http://example.org/") == null && Nieuws.httpsVersie("aireport.nl", "http://aireport.nl:8080/") == null
                && Nieuws.httpsVersie("aireport.nl", "http://u:p@aireport.nl/") == null && Nieuws.httpsVersie("aireport.nl", "https://aireport.nl/") == null
                && Nieuws.httpsVersie("aireport.nl", "ftp://aireport.nl/") == null && Nieuws.httpsVersie("aireport.nl", null) == null, "inlog: geen https van een andere site, poort of gebruiker");
        check("https://www.aireport.nl/?a={x}|y^z".equals(Nieuws.httpsVersie("aireport.nl", "http://www.aireport.nl/?a={x}|y^z"))
                && "https://link.mail.beehiiv.com/ss/c/1".equals(Nieuws.httpsVersie("aireport.nl *.beehiiv.com", "http://link.mail.beehiiv.com/ss/c/1"))
                && Nieuws.httpsVersie("aireport.nl", "http://aireport.nl.example.org/") == null
                && "https://aireport.nl/?x=1".equals(Nieuws.httpsVersie("aireport.nl", "http://aireport.nl?x=1")), "inlog: http met bijzondere tekens, subdomein en zonder pad");
        java.util.ArrayDeque<Long> tijden = new java.util.ArrayDeque<>();
        boolean grens = true;
        for (int i = 0; i < 5; i++) grens &= Nieuws.binnenGrens(tijden, 1000 + i, 5, 60_000);
        check(grens && !Nieuws.binnenGrens(tijden, 2000, 5, 60_000) && Nieuws.binnenGrens(tijden, 61_001, 5, 60_000), "inlog: hooguit 5 keer per minuut omzetten (tegen een lus)");
        check(Nieuws.siteMag("aireport.nl *.beehiiv.com", "https://www.aireport.nl/p/x") && Nieuws.siteMag("aireport.nl", "https://aireport.nl/")
                && Nieuws.siteMag("*.beehiiv.com", "https://link.mail.beehiiv.com/ss/c/1") && !Nieuws.siteMag("aireport.nl", "https://login.aireport.nl/")
                && !Nieuws.siteMag("aireport.nl", "http://aireport.nl/") && !Nieuws.siteMag("aireport.nl", "https://aireport.nl.example.org/")
                && !Nieuws.siteMag("*.beehiiv.com", "https://beehiiv.com.example.org/") && !Nieuws.siteMag("*.aireport.nl", "https://xaireport.nl/"), "siteMag: alleen https naar de sites zelf");
        List<String> uit = Nieuws.uitlogAdressen("aireport.nl *.beehiiv.com", "https://login.aireport.nl/start");
        check(uit.contains("https://login.aireport.nl/") && uit.contains("https://aireport.nl/") && uit.contains("https://www.aireport.nl/") && uit.contains("https://beehiiv.com/"), "uitloggen: de inlogpagina en de sites: " + uit);
        // Inlogvenster: wat een pagina mag laden
        check(Nieuws.ladenMag("https://challenges.cloudflare.com/x") && Nieuws.ladenMag("blob:https://www.aireport.nl/1-2") && Nieuws.ladenMag("data:image/png;base64,AA")
                && Nieuws.ladenMag("about:blank") && Nieuws.ladenMag("wss://x.example.org/") && !Nieuws.ladenMag("http://x.example.org/") && !Nieuws.ladenMag("file:///sdcard/a")
                && !Nieuws.ladenMag("content://x/y") && !Nieuws.ladenMag("javascript:alert(1)") && !Nieuws.ladenMag("intent://x") && !Nieuws.ladenMag(null), "inlogvenster: https, wss, blob, data en about wel; http, bestanden en apps niet");
        check("tweakers.net/nieuws/".equals(geen(() -> Nieuws.alleenNetjes(" https://www.Tweakers.net/nieuws/ "))) && "".equals(geen(() -> Nieuws.alleenNetjes(""))) && geeftFout(() -> Nieuws.alleenNetjes("a b")), "begin van de link netjes");
        check(Nieuws.kandidaten("https://www.aireport.nl/").contains("https://www.aireport.nl/feed") && Nieuws.kandidaten("https://www.aireport.nl/").contains("https://www.aireport.nl/rss")
                && Nieuws.kandidaten("https://www.aireport.nl/nieuws/").get(0).equals("https://www.aireport.nl/feed") && Nieuws.kandidaten("http://x.example.org/").isEmpty(), "gangbare feedadressen op dezelfde site");

        // Instellen: een bekende bron
        JSONObject nos = Nieuws.instellen(dir, cache, "nos", new JSONObject().put("naam", "Nieuws van de NOS").put("alleen", "nos.nl/artikel/").put("pagina", true), null);
        check("Nieuws van de NOS".equals(nos.optString("naam")) && "nos.nl/artikel/".equals(nos.optString("alleen")) && nos.optBoolean("pagina") && nos.optBoolean("aangepast")
                && "NOS Nieuws".equals(nos.optString("standaardNaam")), "NOS aangepast: naam, alleen, afbeeldingen van de pagina");
        Nieuws.zetAan(dir, "nos", false);
        check("Nieuws van de NOS".equals(bron(Nieuws.bronnen(dir), "nos").optString("naam")), "aan/uit laat de instellingen staan");
        Nieuws.zetAan(dir, "nos", true);
        new File(cache, "nos.json").createNewFile();
        nos = Nieuws.instellen(dir, cache, "nos", new JSONObject().put("url", "x"), "https://feeds.nos.nl/nosnieuwsbinnenland");
        check("https://feeds.nos.nl/nosnieuwsbinnenland".equals(nos.optString("url")) && !new File(cache, "nos.json").exists(), "ander feedadres: bewaard, oude artikelen weg");
        check(geeftFout(() -> Nieuws.instellen(dir, cache, "nos", new JSONObject().put("url", "x"), "https://www.rijnmond.nl/rss/index.xml")), "feed die al bij een andere bron staat: geweigerd");
        // Inloggen bij een bron die het nog niet had
        nos = Nieuws.instellen(dir, cache, "nos", new JSONObject().put("inlog", true).put("inlogStart", "https://mijn.nos.nl/login").put("inlogSites", "nos.nl *.nos.nl"), null);
        check(nos.optBoolean("inlog") && "app".equals(nos.optString("lezen")) && "https://mijn.nos.nl/login".equals(nos.optString("inlogStart")), "inloggen aan: inlogpagina, lezen in Tools");
        check(geeftFout(() -> Nieuws.instellen(dir, cache, "nos", new JSONObject().put("inlogStart", "https://login.example.org/"), null))
                && "https://mijn.nos.nl/login".equals(bron(Nieuws.bronnen(dir), "nos").optString("inlogStart")), "inlogpagina buiten de sites: geweigerd, niets veranderd");
        check(geeftFout(() -> Nieuws.instellen(dir, cache, "nos", new JSONObject().put("inlogSites", "*.com"), null)), "ongeldige sites: geweigerd");
        check(geeftFout(() -> Nieuws.instellen(dir, cache, "nos", new JSONObject().put("lezen", "ergens"), null)), "lezen: alleen app of browser");
        nos = Nieuws.instellen(dir, cache, "nos", new JSONObject().put("lezen", "browser"), null);
        check("browser".equals(nos.optString("lezen")) && nos.optBoolean("inlog"), "lezen in de browser, inlog blijft");
        // Bestand: alleen afwijkingen, en een oude app (v1) leest standaard/eigen nog
        JSONObject f = new JSONObject(new String(Files.readAllBytes(new File(dir, "bronnen.json").toPath()), StandardCharsets.UTF_8));
        check(f.optInt("v") == 2 && f.optJSONObject("standaard").has("nos") && f.optJSONObject("instellingen").has("nos") && !f.optJSONObject("instellingen").has("rijnmond"), "bronnen.json: v2, alleen afwijkingen");
        // Standaard terugzetten
        nos = Nieuws.instellen(dir, cache, "nos", new JSONObject().put("standaard", true), null);
        check("NOS Nieuws".equals(nos.optString("naam")) && "https://feeds.nos.nl/nosnieuwsalgemeen".equals(nos.optString("url")) && !nos.optBoolean("inlog") && !nos.optBoolean("pagina")
                && nos.optString("alleen").isEmpty() && !nos.optBoolean("aangepast") && nos.optBoolean("aan"), "standaard terugzetten: alles terug, aan blijft aan");
        // Standaardwaarden expliciet kiezen = geen afwijking
        JSONObject tw = Nieuws.instellen(dir, cache, "tweakers", new JSONObject().put("naam", "Tweakers Nieuws").put("alleen", "tweakers.net/nieuws/").put("pagina", true), null);
        check(!tw.optBoolean("aangepast"), "standaardwaarden opslaan: niets aangepast");
        tw = Nieuws.instellen(dir, cache, "tweakers", new JSONObject().put("alleen", ""), null);
        check(tw.optString("alleen").isEmpty() && tw.optBoolean("aangepast"), "Tweakers: alles uit de feed (leeg begin) kan ook");
        // AI Report: inloggen uit kan (en blijft uit)
        ai = Nieuws.instellen(dir, cache, "aireport", new JSONObject().put("inlog", false), null);
        check(!ai.optBoolean("inlog") && "browser".equals(ai.optString("lezen")) && ai.optBoolean("aangepast"), "AI Report: inloggen uit");
        ai = Nieuws.instellen(dir, cache, "aireport", new JSONObject().put("inlog", true), null);
        check(ai.optBoolean("inlog") && !ai.optBoolean("aangepast"), "AI Report: inloggen weer aan = standaard");
        // Cookies van andere sites in het inlogvenster: bij AI Report standaard aan (beehiiv), elders uit; per bron in te stellen
        check(ai.optBoolean("derden") && !bron(Nieuws.bronnen(dir), "nu").optBoolean("derden"), "cookies van andere sites: AI Report aan, de rest uit");
        ai = Nieuws.instellen(dir, cache, "aireport", new JSONObject().put("derden", false), null);
        check(!ai.optBoolean("derden") && ai.optBoolean("aangepast"), "AI Report: cookies van andere sites uit kan");
        ai = Nieuws.instellen(dir, cache, "aireport", new JSONObject().put("derden", true), null);
        check(ai.optBoolean("derden") && !ai.optBoolean("aangepast"), "weer aan = standaard");

        // Een eigen bron: dezelfde instellingen; naam en adres staan bij de eigen bron
        JSONObject e = Nieuws.voegToe(dir, "https://feeds.example.org/blog.xml", "Blog");
        String eid = e.getString("id");
        check("https://example.org/".equals(e.optString("inlogStart")) && "example.org *.example.org".equals(e.optString("inlogSites")), "eigen bron: inloggen begint bij de site, niet bij feeds.: " + e.optString("inlogStart"));
        e = Nieuws.instellen(dir, cache, eid, new JSONObject().put("naam", "Mijn blog").put("inlog", true), null);
        check("Mijn blog".equals(e.optString("naam")) && e.optBoolean("inlog") && e.optBoolean("eigen"), "eigen bron: naam en inloggen");
        e = Nieuws.instellen(dir, cache, eid, new JSONObject().put("url", "x"), "https://example.org/rss");
        check("https://example.org/rss".equals(e.optString("url")) && eid.equals(e.optString("id")), "eigen bron: ander adres, zelfde id");
        e = Nieuws.instellen(dir, cache, eid, new JSONObject().put("standaard", true), null);
        check("Mijn blog".equals(e.optString("naam")) && !e.optBoolean("inlog") && !e.optBoolean("aangepast"), "eigen bron terugzetten: naam en adres blijven, de rest terug");
        Nieuws.instellen(dir, cache, eid, new JSONObject().put("pagina", true), null);
        Nieuws.verwijder(dir, cache, eid);
        f = new JSONObject(new String(Files.readAllBytes(new File(dir, "bronnen.json").toPath()), StandardCharsets.UTF_8));
        check(!f.optJSONObject("instellingen").has(eid), "eigen bron weg: zijn instellingen ook");
        check(geeftFout(() -> Nieuws.instellen(dir, cache, "bestaat-niet", new JSONObject(), null)), "onbekende bron: fout");
        // Na een ander adres: dezelfde oude feed opnieuw toevoegen geeft een nieuwe bron (geen botsend id)
        JSONObject e1 = Nieuws.voegToe(dir, "https://oud.example.org/rss", "Oud");
        Nieuws.instellen(dir, cache, e1.getString("id"), new JSONObject().put("url", "x"), "https://nieuw.example.org/rss");
        JSONObject e2 = Nieuws.voegToe(dir, "https://oud.example.org/rss", "Oud");
        check(!e2.getString("id").equals(e1.getString("id")) && bron(Nieuws.bronnen(dir), e2.getString("id")) != null && !e2.optBoolean("al"), "oud adres opnieuw toevoegen: een eigen, nieuwe bron");
        // Een eigen bron op een site met een IDN-naam: hernoemen lukt (de standaardsites zijn punycode)
        JSONObject idn = Nieuws.voegToe(dir, "https://xn--bcher-kva.example/feed", "Bücher");
        check("xn--bcher-kva.example *.xn--bcher-kva.example".equals(Nieuws.standaardSites("https://bücher.example/")), "standaardsites in punycode");
        check(!geeftFout(() -> Nieuws.instellen(dir, cache, idn.getString("id"), new JSONObject().put("naam", "Boeken"), null)), "IDN-site: hernoemen lukt");
        // Opslaan met de standaardwaarden van inloggen: niets aangepast
        JSONObject ai2 = Nieuws.instellen(dir, cache, "aireport", new JSONObject().put("naam", "AI Report").put("url", "x").put("inlogStart", "https://www.aireport.nl/")
                .put("inlogSites", "aireport.nl *.aireport.nl *.beehiiv.com").put("lezen", "app"), null);
        check(!ai2.optBoolean("aangepast"), "opslaan zonder wijziging: geen afwijking bewaard");
        check(geeftFout(() -> Nieuws.sitesNetjes("*.co.uk")) && geeftFout(() -> Nieuws.sitesNetjes("*.github.io")) && !geeftFout(() -> Nieuws.sitesNetjes("bbc.co.uk")), "algemene achtervoegsels geweigerd, een echte site niet");

        // Een bron met een andere feed dan het opgegeven adres: de volgende keer meteen die feed
        NieuwsFeed.Feed rf = rss();
        Nieuws.bewaarFeed(cache, "aireport", "https://www.aireport.nl/feed", rf, 1_794_000_000_000L);
        JSONObject c = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(cache, "aireport").toPath()), StandardCharsets.UTF_8));
        check("https://www.aireport.nl/feed".equals(c.optString("feed")), "cache onthoudt het echte feedadres");

        // Beelden: alleen als het per bron aan staat
        NieuwsFeed.Feed t1 = tweakers();
        int[] gehaald = {0};
        Nieuws.beelden("nos", "https://tweakers.net/feeds/mixed.xml", t1, null, System.currentTimeMillis() + 10_000, (u, tot) -> { gehaald[0]++; return ""; }, false);
        check(gehaald[0] == 0, "afbeeldingen van de pagina uit: niets opgehaald");
        Nieuws.beelden("nos", "https://tweakers.net/feeds/mixed.xml", t1, null, System.currentTimeMillis() + 10_000,
                (u, tot) -> { gehaald[0]++; return "<head><meta property=\"og:image\" content=\"https://tweakers.net/i/x.jpg\"></head>"; }, true);
        check(gehaald[0] == 2 && "https://tweakers.net/i/x.jpg".equals(t1.artikelen.get(0).beeld), "afbeeldingen van de pagina aan bij een andere bron: werkt hetzelfde (" + gehaald[0] + ")");
    }

    static InputStream tekst(String s) { return new java.io.ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }

    /** Een site zonder feed (AI Report, beehiiv): de sitemap als bron, aangevuld met de kop van de artikelpagina's. */
    static void sitemap() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\" xmlns:news=\"http://www.google.com/schemas/sitemap-news/0.9\">"
                + "<url><loc>https://www.aireport.nl/</loc><lastmod>2026-11-12</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/p/oud</loc><lastmod>2026-11-07</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/p/nieuw</loc><lastmod>2026-11-12T08:30:00+01:00</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/podcast/s/x/aflevering</loc><lastmod>2026-11-11</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/p/nieuws</loc><news:news><news:publication_date>2026-11-10T10:00:00Z</news:publication_date><news:title>Nieuws &amp; meer</news:title></news:news></url>"
                + "<url><loc>https://www.aireport.nl/p/zonder-datum</loc></url>"
                + "<url><loc>http://www.aireport.nl/p/http</loc><lastmod>2026-11-12</lastmod></url>"
                + "</urlset>";
        NieuwsFeed.Sitemap k = NieuwsFeed.sitemap(tekst(xml), null);
        check(!k.index && k.urls.size() == 7, "sitemap gelezen: " + k.urls.size());
        check(geeftGeenFeed(() -> NieuwsFeed.sitemap(tekst("<html><body>x</body></html>"), null)) && geeftGeenFeed(() -> NieuwsFeed.sitemap(tekst("<rss><channel/></rss>"), null)), "geen sitemap: GeenFeed");
        boolean onveilig = false;
        try { NieuwsFeed.sitemap(tekst("<?xml version=\"1.0\"?><!DOCTYPE u [<!ENTITY x \"y\">]><urlset><url><loc>&x;</loc></url></urlset>"), null); }
        catch (Exception e) { onveilig = true; }
        check(onveilig, "sitemap met eigen entiteiten: geweigerd");
        check(NieuwsFeed.kaartDatum("2026-11-12") == java.time.Instant.parse("2026-11-12T12:00:00Z").toEpochMilli(), "alleen een dag: 12:00 UTC");

        NieuwsFeed.Feed f = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        StringBuilder volg = new StringBuilder();
        for (NieuwsFeed.Artikel a : f.artikelen) volg.append(a.link.replace("https://www.aireport.nl", "")).append(' ');
        check(f.uitSitemap && "/p/nieuw /podcast/s/x/aflevering /p/nieuws /p/oud /p/zonder-datum ".equals(volg.toString()), "uit de sitemap: nieuwste eerst, zonder voorpagina en http: " + volg);
        check("Nieuws & meer".equals(f.artikelen.get(2).titel), "news:title wordt de titel");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", f);
        check(f.artikelen.size() == 4, "alleen /p/: de podcast valt weg");
        check("aireport.nl/artikel/".equals(Nieuws.alleen("aireport")) && "https://www.aireport.nl/sitemap.xml".equals(Nieuws.standaard("aireport")[2]), "AI Report: de sitemap, alleen de artikelen");
        // De nieuwe site van AI Report (nov. 2026): artikelen onder /artikel/, daarnaast podcast, masterclasses en rubrieken
        NieuwsFeed.Feed nieuweSite = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst("<urlset>"
                + "<url><loc>https://www.aireport.nl/podcast/aflevering-x</loc><lastmod>2026-11-27</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/artikel/claude-getest</loc><lastmod>2026-11-26</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/masterclasses/thema/prompten</loc><lastmod>2026-11-26</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/nieuws/anthropic</loc></url>"
                + "<url><loc>https://www.aireport.nl/artikel/gemini-in-de-praktijk</loc><lastmod>2026-11-24</lastmod></url></urlset>"), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp(Nieuws.alleen("aireport"), "https://www.aireport.nl/sitemap.xml", nieuweSite);
        check(nieuweSite.artikelen.size() == 2 && nieuweSite.artikelen.get(0).link.endsWith("/artikel/claude-getest"), "AI Report nieuwe site: alleen /artikel/ (" + nieuweSite.artikelen.size() + ")");
        // Veel recent bijgewerkte pagina's van een ander soort bovenaan de sitemap: de artikelen blijven (eerst filteren, dan inkorten)
        StringBuilder groot = new StringBuilder("<urlset>");
        for (int i = 0; i < 300; i++) groot.append("<url><loc>https://www.aireport.nl/podcast/s/a/").append(i).append("</loc><lastmod>2026-11-26</lastmod></url>");
        for (int i = 0; i < 250; i++) groot.append("<url><loc>https://www.aireport.nl/p/artikel-").append(i).append("</loc><lastmod>2026-10-").append(10 + i % 20).append("</lastmod></url>");
        NieuwsFeed.Feed vol = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst(groot.append("</urlset>").toString()), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", vol);
        boolean alleP = true;
        for (NieuwsFeed.Artikel x : vol.artikelen) alleP &= x.link.contains("/p/");
        check(vol.artikelen.size() == NieuwsFeed.MAX_ITEMS && alleP, "300 nieuwere podcastpagina's verdringen de artikelen niet: " + vol.artikelen.size());
        NieuwsFeed.Feed zonder = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst(groot.toString()), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("", "https://www.aireport.nl/sitemap.xml", zonder);
        check(zonder.artikelen.size() == NieuwsFeed.MAX_ITEMS, "zonder filter: ook hooguit " + NieuwsFeed.MAX_ITEMS);
        // Het logboek: welke bron en waarom, in vaste woorden (nooit een adres of naam)
        check("http 403".equals(Nieuws.logReden(new WebHaal.HttpFout(403))) && "te traag".equals(Nieuws.logReden(new WebHaal.TeTraag()))
                && "geen artikelen na het filter".equals(Nieuws.logReden(new WebHaal.Fout("In deze feed staat nu geen nieuws")))
                && "geen feed".equals(Nieuws.logReden(new NieuwsFeed.GeenFeed())) && "geen verbinding".equals(Nieuws.logReden(new java.net.UnknownHostException("www.aireport.nl"))), "reden voor het logboek");
        check("fout Fout".equals(Nieuws.logReden(new WebHaal.Fout("Deze feed staat er al als Mijn geheime bron"))) && "fout IllegalStateException".equals(Nieuws.logReden(new IllegalStateException("https://x.example.org/geheim"))), "onbekende tekst: alleen de soort fout");
        check("artikelpagina's niet te lezen".equals(Nieuws.logReden(new WebHaal.Fout("De artikelpagina's van deze site zijn niet te lezen")))
                && "doorverwezen naar http".equals(Nieuws.logReden(new WebHaal.Fout("Alleen https-adressen")))
                && "te veel doorverwijzingen".equals(Nieuws.logReden(new WebHaal.Fout("Te veel doorverwijzingen")))
                && "te groot".equals(Nieuws.logReden(new java.io.IOException("Feed is te groot")))
                && "onveilige opbouw".equals(Nieuws.logReden(new NieuwsFeed.Onveilig()))
                && "fout IOException".equals(Nieuws.logReden(new java.io.IOException("Connection reset by https://x.example.org/"))), "bekende fouten in vaste woorden, ook zonder het soort Fout");
        // Dezelfde regel hooguit eens per LOG_OPNIEUW; een andere reden of weer gelukt: meteen
        long t0l = 1_000_000L;
        check(Nieuws.logNu("tst", "tst (http 403)", t0l) && !Nieuws.logNu("tst", "tst (http 403)", t0l + 60_000)
                && Nieuws.logNu("tst", "tst (te traag)", t0l + 120_000) && Nieuws.logNu("tst", "tst (te traag)", t0l + 120_000 + Nieuws.LOG_OPNIEUW)
                && !Nieuws.logNu("tst", null, t0l + 200_000) && Nieuws.logNu("tst", "tst (te traag)", t0l + 300_000 + Nieuws.LOG_OPNIEUW), "logboek: niet elk kwartier dezelfde regel");
        check("aireport".equals(Nieuws.logBron("aireport")) && "eigen bron".equals(Nieuws.logBron("e123abc")), "bron in het logboek: vaste id of eigen bron");

        // Afbeeldingen in de sitemap (Yoast): image:loc en image:title zijn niet het artikel
        NieuwsFeed.Sitemap img = NieuwsFeed.sitemap(tekst("<urlset xmlns:image=\"http://www.google.com/schemas/sitemap-image/1.1\"><url><loc>https://ex.example.org/post/a/</loc><lastmod>2026-11-01</lastmod>"
                + "<image:image><image:loc>https://ex.example.org/wp-content/a.jpg</image:loc><image:title>Foto</image:title></image:image></url></urlset>"), null);
        check(img.urls.size() == 1 && "https://ex.example.org/post/a/".equals(img.urls.get(0)[0]) && "".equals(img.urls.get(0)[2]), "image:loc en image:title tellen niet: " + img.urls.get(0)[0]);
        NieuwsFeed.Feed ander = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst("<urlset><url><loc>https://ander.example.org/p/x</loc><lastmod>2026-11-12</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/p/y</loc><lastmod>2026-11-11</lastmod></url></urlset>"), null), "https://www.aireport.nl/sitemap.xml");
        check(ander.artikelen.size() == 1 && ander.artikelen.get(0).link.endsWith("/p/y"), "alleen pagina's van de site zelf");
        // Lineair: een lange, rare kop is snel klaar
        StringBuilder raar = new StringBuilder("<head>");
        while (raar.length() < Nieuws.MAX_PAGINA) raar.append("<title <meta property=og:title content=\"");
        long t0 = System.nanoTime();
        Nieuws.paginaKop(raar.toString(), "https://x.example.org/");
        StringBuilder post = new StringBuilder("https://x.example.org/");
        while (post.length() < 2000) post.append("pos");
        Nieuws.deelkaarten(NieuwsFeed.sitemap(tekst("<sitemapindex><sitemap><loc>" + post + "</loc></sitemap></sitemapindex>"), null), "https://x.example.org/");
        check((System.nanoTime() - t0) / 1_000_000 < 2000, "kop en sitemapindex: lineair (" + (System.nanoTime() - t0) / 1_000_000 + " ms)");

        // Sitemapindex: de nieuwsachtige delen van dezelfde site eerst
        NieuwsFeed.Sitemap idx = NieuwsFeed.sitemap(tekst("<sitemapindex><sitemap><loc>https://x.example.org/pages.xml</loc><lastmod>2026-11-12</lastmod></sitemap>"
                + "<sitemap><loc>https://x.example.org/post-sitemap.xml</loc><lastmod>2026-11-01</lastmod></sitemap>"
                + "<sitemap><loc>https://ander.example.org/news.xml</loc></sitemap></sitemapindex>"), null);
        List<String> delen = Nieuws.deelkaarten(idx, "https://x.example.org/sitemap_index.xml");
        check(idx.index && delen.size() == 2 && delen.get(0).endsWith("post-sitemap.xml") && !String.join(" ", delen).contains("ander."), "sitemapindex: nieuws eerst, alleen dezelfde site: " + delen);
        check(Nieuws.sitemaps("https://www.aireport.nl/iets").get(0).equals("https://www.aireport.nl/sitemap.xml"), "sitemap op dezelfde site");

        // De kop van een artikelpagina
        String kop = "<html><head><title>Titel uit title | AI Report</title><meta property=\"og:title\" content=\"Claude &amp; prompts\">"
                + "<meta name=\"description\" content=\"Korte omschrijving\"><meta property=\"og:description\" content=\"Wat je moet weten.\">"
                + "<meta property=\"og:image\" content=\"https://media.beehiiv.com/x.png\"><meta property=\"article:published_time\" content=\"2026-11-12T07:00:00Z\">"
                + "<meta name=\"author\" content=\"Alexander\"></head><body></body></html>";
        Nieuws.Kop pk = Nieuws.paginaKop(kop, "https://www.aireport.nl/p/a");
        check("Claude & prompts".equals(pk.titel) && "Wat je moet weten.".equals(pk.tekst) && "https://media.beehiiv.com/x.png".equals(pk.beeld) && "Alexander".equals(pk.auteur)
                && pk.datum == java.time.Instant.parse("2026-11-12T07:00:00Z").toEpochMilli(), "kop: og-titel, -tekst, -beeld, auteur en datum");
        check("Alleen title".equals(Nieuws.paginaKop("<head><title>Alleen title</title></head>", "https://x.example.org/a").titel), "zonder og:title: de title");

        // Aanvullen: pagina's ophalen, de cache hergebruiken, hooguit MAX_PAGINAS per ronde
        File cache = tmp("kaart-cache");
        NieuwsFeed.Feed g = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", g);
        List<String> opgehaald = new ArrayList<>();
        Nieuws.aanvullen("aireport", g, null, System.currentTimeMillis() + 10_000, (u, tot) -> {
            opgehaald.add(u);
            if (u.endsWith("/oud")) return "<head><meta name=\"robots\" content=\"x\"></head>"; // geen titel: de titel uit het adres
            return "<head><meta property=\"og:title\" content=\"Over " + u.substring(u.lastIndexOf('/') + 1) + "\"><meta property=\"og:description\" content=\"Begin.\"></head>";
        });
        NieuwsFeed.Artikel oudA = null;
        for (NieuwsFeed.Artikel x : g.artikelen) if (x.link.endsWith("/oud")) oudA = x;
        check(opgehaald.size() == 4 && g.artikelen.size() == 4 && "Over nieuw".equals(g.artikelen.get(0).titel) && g.artikelen.get(0).ingekort && !g.artikelen.get(0).titelUitAdres
                && "Begin.".equals(g.artikelen.get(0).blokken.get(0).tekst), "aangevuld: titel en begin (" + g.artikelen.size() + ")");
        check(oudA != null && "Oud".equals(oudA.titel) && oudA.titelUitAdres && g.paginaLog.startsWith("3 van 4 gelezen (geen titel in de kop: 1)"), "pagina zonder titel: de titel uit het adres, en het logboek telt het: " + g.paginaLog);
        Nieuws.bewaarFeed(cache, "aireport", "https://www.aireport.nl/sitemap.xml", g, System.currentTimeMillis());
        JSONObject oud = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(cache, "aireport").toPath()), StandardCharsets.UTF_8));
        NieuwsFeed.Feed h0 = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", h0);
        opgehaald.clear();
        Nieuws.aanvullen("aireport", h0, oud, System.currentTimeMillis() + 10_000, (u, tot) -> { opgehaald.add(u); return "<head></head>"; });
        check(opgehaald.isEmpty() && h0.artikelen.size() == 4, "net geprobeerd: de pagina pas na ADRES_WACHT opnieuw");
        // een poging van lang geleden: nu wel opnieuw
        JSONArray oa = oud.getJSONArray("artikelen");
        for (int i = 0; i < oa.length(); i++) if (oa.getJSONObject(i).optBoolean("titelUitAdres")) oa.getJSONObject(i).put("poging", System.currentTimeMillis() - Nieuws.ADRES_WACHT - 1000);
        NieuwsFeed.Feed h = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", h);
        opgehaald.clear();
        Nieuws.aanvullen("aireport", h, oud, System.currentTimeMillis() + 10_000, (u, tot) -> { opgehaald.add(u); return "<head></head>"; });
        check(opgehaald.size() == 1 && opgehaald.get(0).endsWith("/oud") && h.artikelen.size() == 4 && "Over nieuw".equals(h.artikelen.get(0).titel), "volgende ronde: bekende pagina's uit de cache, een titel uit het adres opnieuw proberen");
        NieuwsFeed.Artikel oudH = null;
        for (NieuwsFeed.Artikel x : h.artikelen) if (x.link.endsWith("/oud")) oudH = x;
        check(oudH != null && oudH.pogingen == 2 && oudH.titelUitAdres, "weer niet gelukt: een poging erbij (" + (oudH == null ? -1 : oudH.pogingen) + ")");
        Nieuws.bewaarFeed(cache, "aireport", "https://www.aireport.nl/sitemap.xml", h, System.currentTimeMillis());
        JSONObject oud2 = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(cache, "aireport").toPath()), StandardCharsets.UTF_8));
        JSONArray oa2 = oud2.getJSONArray("artikelen");
        for (int i = 0; i < oa2.length(); i++) if (oa2.getJSONObject(i).optBoolean("titelUitAdres")) oa2.getJSONObject(i).put("poging", 1L);
        // na ADRES_POGINGEN keer niet meer
        JSONObject klaar = new JSONObject(oud2.toString());
        JSONArray ka = klaar.getJSONArray("artikelen");
        for (int i = 0; i < ka.length(); i++) if (ka.getJSONObject(i).optBoolean("titelUitAdres")) ka.getJSONObject(i).put("pogingen", Nieuws.ADRES_POGINGEN);
        NieuwsFeed.Feed hk = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", hk);
        opgehaald.clear();
        Nieuws.aanvullen("aireport", hk, klaar, System.currentTimeMillis() + 10_000, (u, tot) -> { opgehaald.add(u); return "<head></head>"; });
        check(opgehaald.isEmpty() && hk.artikelen.size() == 4, "na " + Nieuws.ADRES_POGINGEN + " pogingen: niet meer ophalen, wel tonen");
        NieuwsFeed.Feed h2 = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        Nieuws.filterOp("aireport.nl/p/", "https://www.aireport.nl/sitemap.xml", h2);
        Nieuws.aanvullen("aireport", h2, oud2, System.currentTimeMillis() + 10_000, (u, tot) -> "<head><meta property=\"og:title\" content=\"Toch gelezen\"></head>");
        NieuwsFeed.Artikel oudB = null;
        for (NieuwsFeed.Artikel x : h2.artikelen) if (x.link.endsWith("/oud")) oudB = x;
        check(oudB != null && "Toch gelezen".equals(oudB.titel) && !oudB.titelUitAdres, "lukt de pagina later wel: de echte titel");
        // De datum van de pagina blijft, ook als de sitemap later een nieuwere lastmod geeft (een bewerking)
        NieuwsFeed.Feed met = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst("<urlset><url><loc>https://www.aireport.nl/p/a</loc><lastmod>2026-11-01</lastmod></url></urlset>"), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.aanvullen("e9", met, null, System.currentTimeMillis() + 10_000, (u, tot) -> "<head><meta property=\"og:title\" content=\"A\"><meta property=\"article:published_time\" content=\"2026-10-30T09:00:00Z\"></head>");
        File c9 = tmp("kaart-datum");
        Nieuws.bewaarFeed(c9, "e9", "https://www.aireport.nl/sitemap.xml", met, System.currentTimeMillis());
        JSONObject o9 = new JSONObject(new String(Files.readAllBytes(Nieuws.cacheBestand(c9, "e9").toPath()), StandardCharsets.UTF_8));
        NieuwsFeed.Feed later = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst("<urlset><url><loc>https://www.aireport.nl/p/a</loc><lastmod>2026-11-12</lastmod></url></urlset>"), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.aanvullen("e9", later, o9, System.currentTimeMillis() + 10_000, (u, tot) -> { throw new AssertionError("uit de cache"); });
        check(later.artikelen.get(0).datum == java.time.Instant.parse("2026-10-30T09:00:00Z").toEpochMilli(), "bewerkt artikel: de datum van de pagina blijft");
        // Oudere artikelen die er in een latere ronde bij komen, tellen niet als nieuw
        NieuwsFeed.Feed erbij = Nieuws.uitKaart(NieuwsFeed.sitemap(tekst("<urlset><url><loc>https://www.aireport.nl/p/a</loc><lastmod>2026-11-12</lastmod></url>"
                + "<url><loc>https://www.aireport.nl/p/ouder</loc><lastmod>2026-09-01</lastmod></url><url><loc>https://www.aireport.nl/p/vers</loc><lastmod>2026-11-12T10:00:00Z</lastmod></url></urlset>"), null), "https://www.aireport.nl/sitemap.xml");
        Nieuws.aanvullen("e9", erbij, o9, System.currentTimeMillis() + 10_000, (u, tot) -> "<head><title>T</title></head>");
        check(Nieuws.bewaarFeed(c9, "e9", "https://www.aireport.nl/sitemap.xml", erbij, System.currentTimeMillis()) == 1, "alleen het echt nieuwe artikel telt als nieuw");
        NieuwsFeed.Feed veel = new NieuwsFeed.Feed();
        veel.uitSitemap = true;
        for (int i = 0; i < 50; i++) { NieuwsFeed.Artikel a = new NieuwsFeed.Artikel(); a.link = "https://x.example.org/p/" + i; a.sleutel = a.link; veel.artikelen.add(a); }
        int[] n = {0};
        Nieuws.aanvullen("e1", veel, null, System.currentTimeMillis() + 10_000, (u, tot) -> { n[0]++; return "<head><title>T</title></head>"; });
        check(n[0] == Nieuws.MAX_PAGINAS && veel.artikelen.size() == Nieuws.MAX_PAGINAS, "hooguit " + Nieuws.MAX_PAGINAS + " pagina's per ronde");
        NieuwsFeed.Feed muur = Nieuws.uitKaart(k, "https://www.aireport.nl/sitemap.xml");
        muur.artikelen.removeIf(a -> !a.titel.isEmpty());
        Nieuws.aanvullen("aireport", muur, null, System.currentTimeMillis() + 10_000, (u, tot) -> { throw new WebHaal.HttpFout(403); });
        boolean allemaalAdres = !muur.artikelen.isEmpty();
        for (NieuwsFeed.Artikel x : muur.artikelen) allemaalAdres &= x.titelUitAdres && !x.titel.isEmpty();
        check(allemaalAdres && muur.paginaLog.startsWith("0 van ") && muur.paginaLog.contains("http 403"), "geen enkele pagina te lezen: toch de artikelen, met de titel uit het adres; het logboek zegt waarom: " + muur.paginaLog);
        NieuwsFeed.Feed cijfers = new NieuwsFeed.Feed();
        cijfers.uitSitemap = true;
        for (int i = 0; i < 3; i++) { NieuwsFeed.Artikel a = new NieuwsFeed.Artikel(); a.link = "https://x.example.org/p/" + i; a.sleutel = a.link; cijfers.artikelen.add(a); }
        check(geeftFout(() -> Nieuws.aanvullen("e1", cijfers, null, System.currentTimeMillis() + 10_000, (u, tot) -> { throw new WebHaal.HttpFout(403); })), "geen pagina te lezen en geen bruikbaar adres: een fout bij de bron");
        // Titel uit het adres
        check("Claude whiteboards getest zo brainstorm je visueel met ai".equals(Nieuws.titelUitAdres("https://www.aireport.nl/artikel/claude-whiteboards-getest-zo-brainstorm-je-visueel-met-ai"))
                && "Openai lanceert gpt 5".equals(Nieuws.titelUitAdres("https://www.aireport.nl/artikel/openai-lanceert-gpt-5/"))
                && "Over ai".equals(Nieuws.titelUitAdres("https://x.example.org/over-ai.html"))
                && "Café open".equals(Nieuws.titelUitAdres("https://x.example.org/artikel/caf%C3%A9-open")) && "".equals(Nieuws.titelUitAdres("https://x.example.org/p/12"))
                && "".equals(Nieuws.titelUitAdres("geen adres")), "titel uit het adres");
        // Van een artikelpagina alleen de kop: klaar bij </head>
        byte[] stuk = "<html><head><title>x</title></HEAD><body>".getBytes(StandardCharsets.UTF_8);
        check(Nieuws.kopKlaar(stuk, stuk.length) && !Nieuws.kopKlaar("<html><head><title>x".getBytes(StandardCharsets.UTF_8), 20)
                && Nieuws.kopKlaar("<title>x</title><body class=a>".getBytes(StandardCharsets.UTF_8), 30) && !Nieuws.kopKlaar("<title>x</title><bodyguard>".getBytes(StandardCharsets.UTF_8), 27), "kop klaar bij </head> of <body");
        // Een pagina die weg is (404): geen artikel
        NieuwsFeed.Feed weg = new NieuwsFeed.Feed();
        weg.uitSitemap = true;
        for (String l : new String[]{"https://x.example.org/artikel/bestaat-niet-meer", "https://x.example.org/artikel/wel-een-artikel"}) { NieuwsFeed.Artikel a = new NieuwsFeed.Artikel(); a.link = l; a.sleutel = l; weg.artikelen.add(a); }
        Nieuws.aanvullen("e1", weg, null, System.currentTimeMillis() + 10_000, (u, tot) -> { if (u.contains("niet-meer")) throw new WebHaal.HttpFout(404); return "<head><title>Wel</title></head>"; });
        check(weg.artikelen.size() == 1 && "Wel".equals(weg.artikelen.get(0).titel), "404: weg, geen titel uit het adres");
        // Een titel uit de sitemap (news:title) gaat voor de titel uit het adres
        NieuwsFeed.Artikel nt = new NieuwsFeed.Artikel(); nt.link = "https://x.example.org/artikel/kort-adres"; nt.titel = "Echte titel uit de sitemap";
        check(Nieuws.uitAdres(nt) && "Echte titel uit de sitemap".equals(nt.titel) && nt.titelUitAdres, "news:title gaat voor");
        // Het logboek: andere aantallen = dezelfde regel
        check(Nieuws.logNu("tst2", "x (3 van 20 gelezen)", 5_000_000L) && !Nieuws.logNu("tst2", "x (4 van 20 gelezen)", 5_060_000L), "logboek: andere aantallen tellen niet als een nieuwe regel");
        NieuwsFeed.Feed rssFeed = rss();
        int voor = rssFeed.artikelen.size();
        Nieuws.aanvullen("nos", rssFeed, null, System.currentTimeMillis() + 10_000, (u, tot) -> { throw new AssertionError("niet ophalen"); });
        check(rssFeed.artikelen.size() == voor, "een gewone feed: niets aangevuld");
        inlogTests();
        ouderTests();
    }

    /** Oudere berichten: wat uit de feed verdwijnt gaat het archief in, en is daar terug te lezen en te openen. */
    static void ouderTests() throws Exception {
        java.io.File tmp = java.nio.file.Files.createTempDirectory("nwouder").toFile();
        java.io.File dir = new java.io.File(tmp, "nieuws"), cache = new java.io.File(tmp, "cache");
        dir.mkdirs(); cache.mkdirs();
        long nu = System.currentTimeMillis();
        NieuwsFeed.Feed eerst = new NieuwsFeed.Feed();
        for (int i = 0; i < 70; i++) eerst.artikelen.add(art("https://feeds.nos.nl/a/" + i, "Eerste " + i, nu - i * 60_000L));
        Nieuws.bewaarFeed(cache, "nos", "https://feeds.nos.nl/nosnieuwsalgemeen", eerst, nu);
        org.json.JSONObject arch = Nieuws.leesObject(Nieuws.oudBestand(cache, "nos"));
        check(Nieuws.leesObject(Nieuws.cacheBestand(cache, "nos")).getJSONArray("artikelen").length() == Nieuws.MAX_PER_BRON
                && arch != null && arch.getJSONArray("artikelen").length() == 10, "wat niet meer in de cache past gaat het archief in");
        NieuwsFeed.Feed later = new NieuwsFeed.Feed();
        for (int i = 0; i < 20; i++) later.artikelen.add(art("https://feeds.nos.nl/b/" + i, "Later " + i, nu + 60_000L + i * 1000L));
        later.artikelen.add(art("https://feeds.nos.nl/a/65", "Eerste 65", nu - 65 * 60_000L)); // staat weer in de feed
        Nieuws.bewaarFeed(cache, "nos", "https://feeds.nos.nl/nosnieuwsalgemeen", later, nu + 120_000L);
        org.json.JSONArray oa = Nieuws.leesObject(Nieuws.oudBestand(cache, "nos")).getJSONArray("artikelen");
        boolean dubbel = false; java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < oa.length(); i++) if (!ids.add(oa.getJSONObject(i).getString("id"))) dubbel = true;
        String terugId = Nieuws.artikelId("nos", "https://feeds.nos.nl/a/65");
        check(oa.length() == 69 && !dubbel && !ids.contains(terugId), "uit de feed verdwenen: in het archief, elk één keer, niet wat weer in de feed staat (" + oa.length() + ")");
        boolean nieuwsteEerst = true;
        for (int i = 1; i < oa.length(); i++) if (oa.getJSONObject(i).getLong("datum") > oa.getJSONObject(i - 1).getLong("datum")) nieuwsteEerst = false;
        check(nieuwsteEerst, "het archief: nieuwste eerst");
        // bron aan zetten zodat Nieuws.ouder hem leest (nos staat standaard aan)
        java.util.Set<String> al = new java.util.HashSet<>();
        org.json.JSONObject r = Nieuws.ouder(dir, cache, "", al, 25);
        org.json.JSONArray ra = r.getJSONArray("artikelen");
        check(ra.length() == 25 && r.getBoolean("meer") && !ra.getJSONObject(0).has("blokken"), "ouder: het nieuwste stuk uit het archief, zonder de hele tekst, en er is meer");
        for (int i = 0; i < ra.length(); i++) al.add(ra.getJSONObject(i).getString("id"));
        org.json.JSONArray rb = Nieuws.ouder(dir, cache, "", al, 100).getJSONArray("artikelen");
        boolean geenDubbel = true;
        for (int i = 0; i < rb.length(); i++) if (al.contains(rb.getJSONObject(i).getString("id"))) geenDubbel = false;
        check(rb.length() == 69 - 25 && geenDubbel, "ouder: het volgende stuk sluit aan, niets dubbel en niets overgeslagen");
        check(Nieuws.ouder(dir, cache, "rijnmond", new java.util.HashSet<>(), 25).getJSONArray("artikelen").length() == 0, "ouder: alleen van de gekozen bron");
        // gelijke datums over de grens van een stuk: niets valt weg
        NieuwsFeed.Feed rij = new NieuwsFeed.Feed();
        for (int i = 0; i < 70; i++) rij.artikelen.add(art("https://www.rijnmond.nl/x/" + i, "Rij " + i, nu - 86_400_000L));
        Nieuws.bewaarFeed(cache, "rijnmond", "https://www.rijnmond.nl/rss/index.xml", rij, nu);
        java.util.Set<String> al2 = new java.util.HashSet<>();
        int samen = 0;
        for (int k = 0; k < 5; k++) {
            org.json.JSONArray s = Nieuws.ouder(dir, cache, "rijnmond", al2, 3).getJSONArray("artikelen");
            for (int i = 0; i < s.length(); i++) al2.add(s.getJSONObject(i).getString("id"));
            samen += s.length();
        }
        check(samen == 10 && al2.size() == 10, "gelijke datums: in stukjes van 3 komen alle 10 langs");
        // niets veranderd: het archief wordt niet opnieuw geschreven
        java.util.List<org.json.JSONObject> zelfde = new java.util.ArrayList<>();
        org.json.JSONArray hu = Nieuws.leesObject(Nieuws.oudBestand(cache, "rijnmond")).getJSONArray("artikelen");
        for (int i = 0; i < hu.length(); i++) zelfde.add(hu.getJSONObject(i));
        check(Nieuws.naarArchief(cache, "rijnmond", zelfde, new java.util.HashSet<>(), Nieuws.MAX_OUD) == 0, "niets nieuw: niets geschreven");
        // het archief vol: wat niet past telt niet als erbij
        java.util.List<org.json.JSONObject> oudjes = new java.util.ArrayList<>();
        oudjes.add(Nieuws.json(art("https://www.rijnmond.nl/heel-oud", "Heel oud", 1000), "rijnmond", 1000, "https://www.rijnmond.nl/"));
        check(Nieuws.naarArchief(cache, "rijnmond", oudjes, new java.util.HashSet<>(), 10) == 0, "vol archief: wat niet past telt niet");
        check("Eerste 50".equals(Nieuws.artikel(dir, cache, Nieuws.artikelId("nos", "https://feeds.nos.nl/a/50")).optString("titel")), "een artikel uit het archief is te openen");
        check(!Nieuws.ouder(dir, cache, "", new java.util.HashSet<>(), 5).getBoolean("halen"), "een gewone feed kan niet verder terug op de site");
        // een sitemap: de volgende artikelen die Tools nog niet kent
        NieuwsFeed.Feed kaart = new NieuwsFeed.Feed();
        java.util.Set<String> bekend = new java.util.HashSet<>();
        for (int i = 0; i < 50; i++) {
            NieuwsFeed.Artikel a = art("https://www.aireport.nl/artikel/" + i, "", 0);
            kaart.artikelen.add(a);
            if (i < 10) bekend.add(Nieuws.artikelId("aireport", a.sleutel));
        }
        NieuwsFeed.Feed deel = Nieuws.volgende("aireport", kaart, bekend);
        check(deel.uitSitemap && deel.artikelen.size() == Nieuws.MAX_PAGINAS && deel.artikelen.get(0).link.endsWith("/artikel/10"), "sitemap: de volgende 20 die nog niet bekend zijn");
        // pagina's die weg bleken: onthouden, en het archief houdt ze bij het bijschrijven
        Nieuws.wegErbij(cache, "rijnmond", java.util.Arrays.asList("n0000000000000001"));
        Nieuws.naarArchief(cache, "rijnmond", java.util.Arrays.asList(Nieuws.json(art("https://www.rijnmond.nl/nieuw", "Nieuw", nu - 1000), "rijnmond", nu - 1000, "https://www.rijnmond.nl/")), new java.util.HashSet<>(), Nieuws.MAX_OUD);
        org.json.JSONObject ar = Nieuws.leesObject(Nieuws.oudBestand(cache, "rijnmond"));
        check(ar.getJSONArray("weg").length() == 1 && ar.getJSONArray("artikelen").length() == 11, "weg-lijst blijft bij het bijschrijven");
        // cache en archief samen weg
        Nieuws.wisCache(cache, "nos");
        check(!Nieuws.oudBestand(cache, "nos").exists() && !Nieuws.cacheBestand(cache, "nos").exists(), "cache en archief samen weg");
    }

    static NieuwsFeed.Artikel art(String link, String titel, long datum) {
        NieuwsFeed.Artikel a = new NieuwsFeed.Artikel();
        a.link = link; a.sleutel = link; a.titel = titel; a.datum = datum;
        a.blokken.add(new NieuwsFeed.Blok("Tekst van " + titel, false));
        return a;
    }

    static void inlogTests() throws Exception {
        // Na de bank: alleen wat er ontbreekt komt terug, één keer per naam, HttpOnly; op site.nl én www = een cookie van het domein
        java.util.Map<String, String> voor = new java.util.LinkedHashMap<>(), na = new java.util.HashMap<>();
        voor.put("https://www.aireport.nl/", "sid=abc; pref=1; sid=abc; csrftoken=t; alleenwww=1");
        voor.put("https://aireport.nl/", "sid=abc; pref=1");
        na.put("https://www.aireport.nl/", "pref=1"); na.put("https://aireport.nl/", "pref=1");
        java.util.List<String[]> terug = Nieuws.terugZetten(voor, na);
        java.util.List<String> tz = new java.util.ArrayList<>();
        for (String[] t : terug) tz.add(t[0] + " " + t[1]);
        check(tz.equals(java.util.Arrays.asList(
                "https://aireport.nl/ sid=abc; Path=/; Secure; HttpOnly; Domain=aireport.nl",
                "https://www.aireport.nl/ csrftoken=t; Path=/; Secure",
                "https://www.aireport.nl/ alleenwww=1; Path=/; Secure; HttpOnly")), "na de bank: de weggehaalde inlog komt terug, met de juiste soort cookie " + tz);
        java.util.Map<String, String> zelfde = new java.util.HashMap<>(); zelfde.put("https://x.nl/", "a=1");
        check(Nieuws.terugZetten(zelfde, zelfde).isEmpty() && Nieuws.terugZetten(null, null).isEmpty(), "na de bank: niets dubbel");
        java.util.List<String> bank = java.util.Arrays.asList("www.rabobank.nl", "rabobank.nl");
        check(Nieuws.bankSite("https://bankieren.rabobank.nl/", bank) && Nieuws.bankSite("https://rabobank.nl/", bank)
                && !Nieuws.bankSite("https://www.aireport.nl/", bank) && !Nieuws.bankSite("https://nietrabobank.nl/", bank)
                && Nieuws.bankSite("geen adres", bank), "na de bank: op de sites van de bank komt niets terug");
        // Uitgelogd herkennen aan de pagina's: niets gelezen en zeker de helft stuurde door of weigerde
        NieuwsFeed.Feed f = new NieuwsFeed.Feed();
        f.paginaGehaald = 4; f.paginaGelezen = 0; f.paginaRedenen.put("naar een andere pagina", 2); f.paginaRedenen.put("te traag", 2);
        check(Nieuws.paginasUitgelogd(f), "uitgelogd: de pagina's sturen door");
        f.paginaGelezen = 1;
        check(!Nieuws.paginasUitgelogd(f), "uitgelogd: niet als er een pagina gelezen is");
        f.paginaGelezen = 0; f.paginaRedenen.clear(); f.paginaRedenen.put("te traag", 4);
        check(!Nieuws.paginasUitgelogd(f), "uitgelogd: niet bij een trage site");
        f.paginaGehaald = 1; f.paginaRedenen.clear(); f.paginaRedenen.put("http 403", 1);
        check(!Nieuws.paginasUitgelogd(f) && !Nieuws.paginasUitgelogd(null), "uitgelogd: niet op één pagina");
        // De stand: pas uitgelogd als Tools de bron eerder ingelogd zag; één omslag, weer weg als het lukt
        java.io.File cache = java.nio.file.Files.createTempDirectory("nwinlog").toFile();
        java.io.File cf = Nieuws.cacheBestand(cache, "aireport");
        cf.getParentFile().mkdirs();
        java.nio.file.Files.write(cf.toPath(), "{\"t\":1,\"artikelen\":[]}".getBytes("UTF-8"));
        check(!Nieuws.inlogStand(cache, "aireport", true) && !Nieuws.leesObject(cf).optBoolean("uitgelogd"), "uitgelogd: niet als je nooit ingelogd was");
        check(!Nieuws.inlogStand(cache, "aireport", false) && Nieuws.leesObject(cf).optBoolean("ingelogdGezien"), "ingelogd gezien");
        check(Nieuws.inlogStand(cache, "aireport", true) && Nieuws.leesObject(cf).optBoolean("uitgelogd"), "uitgelogd: de omslag telt");
        check(!Nieuws.inlogStand(cache, "aireport", true), "uitgelogd: maar één melding");
        NieuwsFeed.Feed leeg = new NieuwsFeed.Feed();
        Nieuws.bewaarFeed(cache, "aireport", "https://www.aireport.nl/sitemap.xml", leeg, System.currentTimeMillis());
        check(Nieuws.leesObject(cf).optBoolean("uitgelogd"), "uitgelogd: blijft na bijwerken");
        check(!Nieuws.inlogStand(cache, "aireport", false) && !Nieuws.leesObject(cf).optBoolean("uitgelogd"), "weer ingelogd: de stand gaat weg");
        // de pagina's: zeker ingelogd alleen met een gelezen pagina; uitloggen met de hand vergeet alles
        check(!Nieuws.wissen(), "geen wis bezig");
        check(Nieuws.inlogStand(cache, "aireport", true), "weer uitgelogd");
        Nieuws.inlogVergeet(cache, "aireport", false);
        check(!Nieuws.leesObject(cf).optBoolean("uitgelogd") && Nieuws.leesObject(cf).optBoolean("ingelogdGezien"), "opnieuw inloggen: de balk weg, ingelogd blijft gezien");
        Nieuws.inlogVergeet(cache, "aireport", true);
        check(!Nieuws.leesObject(cf).has("ingelogdGezien") && !Nieuws.inlogStand(cache, "aireport", true), "zelf uitgelogd: geen melding");
        // Het besluit per ronde: alleen met bewijs, nooit tijdens een wis of als de tijd op was
        check(Nieuws.inlogBesluit(true, null, false, null) == Boolean.TRUE && Nieuws.inlogBesluit(false, "uit", false, "http 500") == Boolean.TRUE
                && Nieuws.inlogBesluit(false, "in", false, null) == Boolean.FALSE, "besluit: uitgelogd of ingelogd met bewijs");
        check(Nieuws.inlogBesluit(false, null, false, null) == null && Nieuws.inlogBesluit(false, null, false, "Geen verbinding") == null
                && Nieuws.inlogBesluit(true, "uit", true, null) == null && Nieuws.inlogBesluit(true, "uit", false, "tijd op") == null, "besluit: een rustige ronde, geen verbinding, een wis of tijd op zegt niets");
        NieuwsFeed.Feed half = new NieuwsFeed.Feed();
        half.paginaGehaald = 3; half.paginaGelezen = 1; half.paginaRedenen.put("naar een andere pagina", 2);
        check(!Nieuws.paginasIngelogd(half) && !Nieuws.paginasIngelogd(new NieuwsFeed.Feed()), "ingelogd: niet als er ook pagina's doorsturen");
        half.paginaRedenen.clear(); half.paginaRedenen.put("te traag", 2);
        check(Nieuws.paginasIngelogd(half), "ingelogd: een gelezen pagina, de rest alleen traag");
    }

    static boolean geeftGeenFeed(Doe d) { try { d.doe(); return false; } catch (NieuwsFeed.GeenFeed e) { return true; } catch (Exception e) { return false; } }

    interface Geef { String geef() throws Exception; }
    static String geen(Geef g) { try { return g.geef(); } catch (Exception e) { return "FOUT: " + e.getMessage(); } }
}
