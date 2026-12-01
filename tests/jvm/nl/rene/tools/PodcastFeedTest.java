package nl.rene.tools;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;

/** Podcast-feeds lezen (zonder Android). */
public class PodcastFeedTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        PodcastFeed.Feed f;
        try (InputStream in = new FileInputStream("tests/jvm/podcast/feed.xml")) { f = PodcastFeed.parse(in, 100); }
        check("De Test Podcast".equals(f.title), "titel: " + f.title);
        check("Rene & Co".equals(f.author), "maker met &: " + f.author);
        check("https://example.org/groot.jpg".equals(f.image), "itunes:image wint: " + f.image);
        check(f.desc.startsWith("Elke week een gesprek.") && f.desc.contains("Met & zonder gasten – altijd leuk."), "beschrijving zonder HTML: " + f.desc.replace("\n", " | "));
        check(f.items.size() == 3, "3 afleveringen met audio (zonder audio overgeslagen): " + f.items.size());
        PodcastFeed.Episode e2 = f.items.get(0);
        check("Aflevering 2: Over <HTML>".equals(e2.title), "titel met tekens: " + e2.title);
        check("ep-2".equals(e2.guid) && "https://cdn.example.org/ep2.mp3".equals(e2.url) && e2.size == 12345678L && "audio/mpeg".equals(e2.type), "enclosure");
        check(e2.dur == 3723, "duur 1:02:03 = 3723 s: " + e2.dur);
        check(e2.number == 2, "afleveringnummer");
        check(e2.desc.startsWith("Een veel langere beschrijving") && !e2.desc.contains("<"), "lange beschrijving zonder tags: " + e2.desc);
        check("https://example.org/ep2.jpg".equals(e2.image), "eigen plaatje");
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(e2.date);
        check(cal.get(java.util.Calendar.YEAR) == 2025 && cal.get(java.util.Calendar.MONTH) == 9 && cal.get(java.util.Calendar.DAY_OF_MONTH) == 7 && cal.get(java.util.Calendar.HOUR_OF_DAY) == 4, "datum met tijdzone");
        PodcastFeed.Episode e1 = f.items.get(1);
        check(e1.guid.equals(e1.url) && e1.dur == 3723 && e1.date > 0, "zonder guid: adres als id; duur in seconden; GMT-datum");
        PodcastFeed.Episode e0 = f.items.get(2);
        check("https://cdn.example.org/ep0.mp3".equals(e0.url) && e0.dur == 2730 && e0.date > 0, "media:content en ISO-datum");
        // Latin-1 volgens de xml-kop
        try (InputStream in = new FileInputStream("tests/jvm/podcast/latin1.xml")) { f = PodcastFeed.parse(in, 10); }
        check("Café Gesprekken".equals(f.title) && "Crème brûlée".equals(f.items.get(0).title), "latin-1 feed: " + f.title + " / " + f.items.get(0).title);
        // Eigen entiteiten worden geweigerd
        boolean ent = false;
        try (InputStream in = new FileInputStream("tests/jvm/podcast/entiteit.xml")) { PodcastFeed.parse(in, 10); } catch (Exception x) { ent = x.getMessage().contains("onveilig"); }
        check(ent, "feed met eigen entiteiten geweigerd");
        // Ook als de declaratie pas na een lang commentaar komt
        StringBuilder pad = new StringBuilder("<?xml version=\"1.0\"?><!--");
        for (int i = 0; i < 600; i++) pad.append("opvulling ");
        String laat = pad + "--><!DOCTYPE rss [<!ENTITY a \"aaaa\">]><rss version=\"2.0\"><channel><title>&a;</title><item><title>x</title><enclosure url=\"https://x/a.mp3\"/></item></channel></rss>";
        ent = false;
        try { PodcastFeed.parse(new java.io.ByteArrayInputStream(laat.getBytes("UTF-8")), 10); } catch (Exception x) { ent = x.getMessage() != null && x.getMessage().contains("onveilig"); }
        check(ent, "entiteit na 4 KB commentaar ook geweigerd");
        // De bewaker zelf (op Android geeft de parser declaraties niet door)
        String[] fout = { pad + "--><!DOCTYPE rss [<!ENTITY a \"x\">]><rss/>", "<!-- <rss> --><!DOCTYPE rss [<!ENTITY a \"x\">]><rss/>", "<!DOCTYPE rss SYSTEM \"<!--\" [<!ENTITY a \"x\">]><rss/>",
            // Een "<a" in een <?…?> of in de DOCTYPE is nog niet het hoofdelement
            "<!DOCTYPE rss [<?x <a?><!ENTITY a \"x\">]><rss/>", "<!DOCTYPE rss SYSTEM \"<a\" [<!ENTITY a \"x\">]><rss/>", "<?x <a?><!DOCTYPE rss [<!ENTITY a \"x\">]><rss/>",
            "<!DOCTYPE rss SYSTEM 'a>b' [<!ENTITY a \"x\">]><rss/>", "<!DOCTYPE rss [ ]><rss/>",
            // "<!-->" en "<!--->" openen een opmerking die pas bij een latere --> sluit
            "<!--><a --><!DOCTYPE rss [<!ENTITY a \"x\">]><rss>&a;</rss>", "<!---><a --><!DOCTYPE rss [<!ENTITY a \"x\">]><rss/>", "<?x?><!--><b --><!DOCTYPE rss [<!ENTITY a \"x\">]><rss/>" };
        for (String x : fout) {
            boolean g = false;
            try (java.io.Reader r = new PodcastFeed.EntityGuard(new java.io.StringReader(x))) { char[] buf = new char[100]; while (r.read(buf, 0, buf.length) > 0) { } }
            catch (java.io.IOException io) { g = io.getMessage().contains("onveilig"); }
            check(g, "bewaker weigert: " + x.substring(Math.max(0, x.length() - 40)));
        }
        String goed = "<?xml version=\"1.0\"?><!----><!-- opmerking --><!DOCTYPE rss SYSTEM \"http://my.netscape.com/publish/formats/rss-0.91.dtd\"><rss version=\"0.91\"><channel><title>T</title>"
                + "<item><title>Over &lt;!ENTITY&gt;</title><description><![CDATA[Zo schrijf je <!ENTITY x \"y\"> in XML]]></description><enclosure url=\"https://x/a.mp3\"/></item></channel></rss>";
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(goed.getBytes("UTF-8")), 10);
        check("T".equals(f.title) && f.items.size() == 1, "RSS 0.91 met DOCTYPE en de tekst <!ENTITY in een beschrijving: gewoon gelezen");
        // Dubbel gecodeerde tekens (zo zet een nieuwsmaker ze in titel en beschrijving): na het lezen gewoon de letters
        String dubbel = "<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>Caf&amp;eacute; Weekend</title>"
                + "<item><title>Oekra&amp;iuml;ense slagkracht | Trump roept Ol&amp;eacute; | Baltische alarmbellen</title>"
                + "<description>Oekra&amp;iuml;ne voert de druk op &amp;ndash; met &amp;#233;&amp;#xE9;n stap &amp;euro;&amp;nbsp;5, &amp;onbekend; blijft</description>"
                + "<enclosure url=\"https://x/a.mp3\"/></item></channel></rss>";
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(dubbel.getBytes("UTF-8")), 10);
        check("Café Weekend".equals(f.title), "podcasttitel met &eacute;: " + f.title);
        check("Oekraïense slagkracht | Trump roept Olé | Baltische alarmbellen".equals(f.items.get(0).title), "titel met &iuml; en &eacute;: " + f.items.get(0).title);
        check("Oekraïne voert de druk op – met één stap € 5, &onbekend; blijft".equals(f.items.get(0).desc), "beschrijving: namen, nummers, &nbsp; en een onbekende naam blijft: " + f.items.get(0).desc);
        check("Europa zoekt één stem".equals(PodcastFeed.tekens("Europa zoekt &amp;eacute;&amp;eacute;n stem")), "twee keer gecodeerd: &amp;eacute; wordt é");
        check("é".equals(PodcastFeed.tekens("&amp;amp;eacute;")) && "één".equals(PodcastFeed.tekens("&amp;#233;&#xE9;n")), "drie keer gecodeerd en nummers");
        check("De Russische verliezen in Oekraï".equals(PodcastFeed.tekens("De Russische verliezen in Oekra&iuml")), "afgekapt aan het eind: Oekra&iuml wordt Oekraï");
        check("Tom &Jerry".equals(PodcastFeed.tekens("Tom &Jerry")) && "AT&T".equals(PodcastFeed.tekens("AT&T")), "geen bekende naam aan het eind: blijft");
        check("A&B < C".equals(PodcastFeed.tekens("A&amp;B &lt; C")) && "&amp;".equals(PodcastFeed.tekens("&amp;amp;")), "in één keer: &amp;amp; wordt &amp; (niet nog eens)");
        // De hele beschrijving: de langste van description/content:encoded/itunes:summary, ook als de korte eerst staat en langer is dan 40 tekens
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < 300; i++) lang.append("Zin ").append(i).append(" over het onderwerp. ");
        lang.append("EINDE");
        String langFeed = "<?xml version=\"1.0\"?><rss version=\"2.0\" xmlns:content=\"http://purl.org/rss/1.0/modules/content/\"><channel><title>L</title>"
                + "<description>Korte samenvatting van de podcast, langer dan veertig tekens.</description><itunes:summary>Korte samenvatting van de podcast, langer dan veertig tekens. En dan nog meer over de podcast.</itunes:summary>"
                + "<item><title>a</title><description>Een korte samenvatting die langer is dan veertig tekens …</description>"
                + "<content:encoded><![CDATA[<p>" + lang + "</p>]]></content:encoded><enclosure url=\"https://x/a.mp3\"/></item></channel></rss>";
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(langFeed.getBytes("UTF-8")), 10);
        PodcastFeed.Episode el = f.items.get(0);
        check(el.full.endsWith("EINDE") && el.full.startsWith("Zin 0"), "hele beschrijving uit content:encoded, ook na een korte description: " + el.full.length());
        check(el.desc.length() == PodcastFeed.KORT && el.full.startsWith(el.desc), "lijst houdt het begin (" + el.desc.length() + ")");
        check(f.desc.endsWith("En dan nog meer over de podcast."), "podcast: de langste beschrijving: " + f.desc);
        // Grote feed: samen hooguit HEEL_BUDGET aan hele beschrijvingen; de nieuwste houden de hele tekst, de oudste alleen het begin
        StringBuilder blok = new StringBuilder();
        for (int i = 0; i < 1000; i++) blok.append("Tekst over de aflevering. ");
        StringBuilder groot = new StringBuilder("<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>G</title>");
        java.text.SimpleDateFormat rfc = new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", java.util.Locale.US);
        int nGroot = (int) (PodcastFeed.HEEL_BUDGET / blok.length()) + 40;
        for (int i = 0; i < nGroot; i++) groot.append("<item><title>a").append(i).append("</title><pubDate>").append(rfc.format(new java.util.Date(1_760_000_000_000L + i * 3_600_000L))).append("</pubDate>")
                .append("<description>").append(blok).append(i).append("</description><enclosure url=\"https://x/").append(i).append(".mp3\"/></item>");
        groot.append("</channel></rss>");
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(groot.toString().getBytes("UTF-8")), 10000);
        long som = 0; int heel = 0;
        for (PodcastFeed.Episode e : f.items) { som += e.full.length(); if (e.full.length() > e.desc.length()) heel++; }
        check(f.items.size() == nGroot && som <= PodcastFeed.HEEL_BUDGET + 2L * nGroot * PodcastFeed.KORT, "grote feed: hele beschrijvingen samen begrensd (" + som + ")");
        check(heel >= 100 && heel < nGroot, "grote feed: " + heel + " van " + nGroot + " met de hele tekst");
        PodcastFeed.Episode nieuwste = f.items.get(0), oudste = f.items.get(0);
        for (PodcastFeed.Episode e : f.items) { if (e.date > nieuwste.date) nieuwste = e; if (e.date < oudste.date) oudste = e; }
        check(nieuwste.full.length() > nieuwste.desc.length() && oudste.full.length() == oudste.desc.length(), "grote feed: de nieuwste heel, de oudste alleen het begin");
        // BOM vooraan (UTF-8 en UTF-16)
        String bomFeed = "<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>Bóm</title><item><title>x</title><enclosure url=\"https://x/a.mp3\"/></item></channel></rss>";
        byte[] u8 = bomFeed.getBytes("UTF-8"), b8 = new byte[u8.length + 3];
        b8[0] = (byte) 0xEF; b8[1] = (byte) 0xBB; b8[2] = (byte) 0xBF; System.arraycopy(u8, 0, b8, 3, u8.length);
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(b8), 10);
        check("Bóm".equals(f.title) && f.items.size() == 1, "UTF-8 met BOM");
        f = PodcastFeed.parse(new java.io.ByteArrayInputStream(("﻿" + bomFeed.replace("version=\"1.0\"", "version=\"1.0\" encoding=\"UTF-16\"")).getBytes("UTF-16LE")), 10);
        check("Bóm".equals(f.title) && f.items.size() == 1, "UTF-16LE met BOM");
        check(PodcastFeed.charset("x".getBytes(), 1, "windows-1252").name().equals("windows-1252"), "tekenset van de server als de xml-kop niets zegt");
        // Maximum
        try (InputStream in = new FileInputStream("tests/jvm/podcast/feed.xml")) { f = PodcastFeed.parse(in, 1); }
        check(f.items.size() == 1 && f.truncated, "na het maximum gestopt");
        // Te groot
        boolean big = false;
        try (InputStream in = new PodcastFeed.Limited(new FileInputStream("tests/jvm/podcast/feed.xml"), 300)) { PodcastFeed.parse(in, 100); } catch (Exception x) { big = true; }
        check(big, "te grote feed geweigerd");
        // Geen feed
        boolean notFeed = false;
        try { PodcastFeed.parse(new ByteArrayInputStream("<html><body>hoi</body></html>".getBytes("UTF-8")), 10); } catch (Exception x) { notFeed = true; }
        check(notFeed, "gewone webpagina is geen feed");
        check(PodcastFeed.parseDuration("45:30") == 2730 && PodcastFeed.parseDuration("12.7") == 12 && PodcastFeed.parseDuration("x") == 0 && PodcastFeed.parseDuration("") == 0, "duur-varianten");
        check(PodcastFeed.parseDate("Wed, 8 Oct 2025 10:00:00 +0000") > 0 && PodcastFeed.parseDate("8 Oct 2025 10:00:00 GMT") > 0 && PodcastFeed.parseDate("onzin") == 0, "datum-varianten");
        System.out.println(fails == 0 ? "Alle podcast-tests geslaagd" : fails + " podcast-tests mislukt");
        System.exit(fails == 0 ? 0 : 1);
    }
}
