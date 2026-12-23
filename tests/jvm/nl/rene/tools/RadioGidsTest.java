package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/** Radiogids: zenders herkennen, de opnamebuffer en de uitzendingen van Omny. */
public final class RadioGidsTest {
    private static int checks;
    private static void check(boolean c, String t) { checks++; if (!c) throw new AssertionError(t); }

    public static void main(String[] args) throws Exception {
        herkennen();
        buffer();
        omny();
        npo();
        oorboekje();
        dagen();
        System.out.println("RadioGidsTest: " + checks + " controles in orde");
    }

    static void herkennen() {
        check(RadioGids.bronVoor("BNR Nieuwsradio", "").equals("bnr"), "naam BNR");
        check(RadioGids.bronVoor("bnr", "").equals("bnr"), "korte naam");
        check(RadioGids.bronVoor("Radio X", "https://stream.voorbeeld.nl/bnr_mp3_128_20").equals("bnr"), "stream-adres BNR");
        check(RadioGids.bronVoor("BNR Business Beats", "https://stream.voorbeeld.nl/beats").isEmpty(), "andere zender van BNR is geen BNR Nieuwsradio");
        check(RadioGids.bronVoor("Radio 538", "https://stream.voorbeeld.nl/538").isEmpty(), "onbekende zender");
        {   // Een heel lang adres uit de zenderlijst: snel klaar (begrensd vóór de zoekpatronen)
            StringBuilder lang = new StringBuilder("https://");
            for (int i = 0; i < 40_000; i++) lang.append("npo");
            long t0 = System.nanoTime();
            check(RadioGids.bronVoor("x", lang.toString()).isEmpty(), "lang adres: geen soort");
            check(RadioGids.bronVoor(lang.toString(), lang.toString()).isEmpty(), "lange naam en adres: geen soort");
            check(System.nanoTime() - t0 < 2_000_000_000L, "lang adres: binnen 2 s");
        }
        check(RadioGids.bronVoor(null, null).isEmpty(), "niets");
        check(RadioGids.omnyOrg("bnr").matches(RadioGids.UUID) && RadioGids.omnyOrg("").isEmpty(), "Omny-organisatie alleen voor BNR");
        check(RadioGids.bronVoor("NPO Radio 1", "").equals("npo1") && RadioGids.bronVoor("NPO Radio 1 (AAC)", "").equals("npo1"), "naam NPO Radio 1");
        check(RadioGids.bronVoor("Radio1", "https://icecast.omroep.nl/radio1-bb-mp3").equals("npo1"), "stream-adres NPO Radio 1");
        check(RadioGids.bronVoor("Radio 1", "https://stream.voorbeeld.be/radio1").isEmpty(), "een andere Radio 1 is geen NPO Radio 1");
        check(RadioGids.bronVoor("Radio 10", "https://stream.voorbeeld.nl/radio10").isEmpty() && RadioGids.bronVoor("NPO Radio 2", "https://icecast.omroep.nl/radio2-bb-mp3").isEmpty(), "Radio 10 en Radio 2 zijn geen Radio 1");
        check(RadioGids.npoSite("npo1").startsWith("https://") && RadioGids.npoSite("bnr").isEmpty(), "gids van de NPO alleen voor NPO Radio 1");
    }

    static void buffer() {
        check(RadioGids.bufferMin(120) == 120 && RadioGids.bufferMin(7) == RadioGids.BUFFER_STANDAARD, "alleen vaste keuzes");
        int uur = RadioGids.bufferBytes(60, 128);
        check(uur > 57_000_000 && uur < 59_000_000, "een uur 128 kbps ≈ 58 MB: " + uur);
        check(RadioGids.bufferBytes(180, 320) == 400 << 20, "bovengrens 400 MB");
        check(RadioGids.bufferBytes(60, 0) == RadioGids.bufferBytes(60, 192) && RadioGids.bufferBytes(1, 32) == 16 << 20, "onbekende bitrate = 192 kbps, ondergrens 16 MB");
        check(RadioGids.bufferPast(100 << 20, 0) == 100 << 20, "vrije ruimte onbekend: zoals gekozen");
        check(RadioGids.bufferPast(100 << 20, 120L << 20) == 60 << 20, "hooguit de helft van wat vrij is");
        check(RadioGids.bufferPast(100 << 20, 4L << 20) == 16 << 20, "minstens 16 MB");
    }

    static void omny() throws Exception {
        String org = RadioGids.omnyOrg("bnr");
        check(RadioGids.omnyProgrammasUrl(org).equals("https://api.omny.fm/orgs/" + org + "/programs"), "adres programma's");
        check(RadioGids.omnyClipsUrl(org, "abc", 999).endsWith("/programs/abc/clips?pageSize=" + RadioGids.MAX_CLIPS), "hooguit MAX_CLIPS per vraag");
        JSONObject p = new JSONObject().put("Programs", new JSONArray()
                .put(new JSONObject().put("Id", "5545a5c7-1fba-4b30-83b6-ace500d94314").put("Name", "Zakendoen").put("Network", "BNR Nieuwsradio Live opgenomen").put("ArtworkUrl", "https://www.omnycontent.com/a.jpg"))
                .put(new JSONObject().put("Id", "55089e94-39d9-4a6f-89ce-ace6008225d3").put("Name", "BNR's Big Five").put("Network", "BNR Nieuwsradio Live opgenomen").put("ArtworkUrl", "http://onveilig.nl/a.jpg"))
                .put(new JSONObject().put("Id", "a920e74e-f70d-4476-b52b-acee00f6ca82").put("Name", "Verborgen").put("Network", "BNR Nieuwsradio Live opgenomen").put("Hidden", true))
                .put(new JSONObject().put("Id", "efaf124b-4e0d-44af-97a9-acdb00e38c99").put("Name", "Een podcast").put("Network", "BNR Podcasts en Specials"))
                .put(new JSONObject().put("Id", "geen-uuid").put("Name", "Kapot").put("Network", "BNR Nieuwsradio Live opgenomen")));
        JSONArray l = RadioGids.omnyProgrammas(p);
        check(l.length() == 2, "alleen zichtbare radioprogramma's: " + l);
        check(l.getJSONObject(0).getString("naam").equals("BNR's Big Five") && !l.getJSONObject(0).has("beeld"), "op naam, plaatje alleen via https");
        check(l.getJSONObject(1).getString("beeld").startsWith("https://"), "https-plaatje blijft");

        JSONObject c = new JSONObject().put("Clips", new JSONArray()
                .put(new JSONObject().put("Id", "11111111-1111-1111-1111-111111111111").put("Title", "Oud").put("PublishedUtc", "2026-12-10T10:00:00Z").put("DurationSeconds", 3599.6).put("AudioUrl", "https://traffic.omny.fm/d/clips/a.mp3").put("Visibility", "Public"))
                .put(new JSONObject().put("Id", "22222222-2222-2222-2222-222222222222").put("Title", "Nieuw\nmet regel").put("PublishedUtc", "2026-12-18T05:49:34.243Z").put("DurationSeconds", 1506.8).put("AudioUrl", "https://traffic.omny.fm/d/clips/b.mp3").put("Description", "<p>Het nieuws</p>"))
                .put(new JSONObject().put("Id", "33333333-3333-3333-3333-333333333333").put("Title", "Geen https").put("PublishedUtc", "2026-12-18T05:49:34Z").put("AudioUrl", "http://traffic.omny.fm/x.mp3"))
                .put(new JSONObject().put("Id", "44444444-4444-4444-4444-444444444444").put("Title", "Privé").put("PublishedUtc", "2026-12-18T05:49:34Z").put("AudioUrl", "https://traffic.omny.fm/x.mp3").put("Visibility", "Private"))
                .put(new JSONObject().put("Id", "55555555-5555-5555-5555-555555555555").put("Title", "Geen tijd").put("PublishedUtc", "gisteren").put("AudioUrl", "https://traffic.omny.fm/x.mp3")));
        JSONArray k = RadioGids.omnyClips(c);
        check(k.length() == 2, "alleen bruikbare uitzendingen: " + k);
        JSONObject n = k.getJSONObject(0);
        check(n.getString("titel").equals("Nieuw met regel") && n.getLong("dur") == 1507 && n.getString("tekst").equals("Het nieuws"), "nieuwste eerst, netjes");
        check(n.getLong("start") == 1797572974243L, "tijd uit Omny: " + n.getLong("start"));
        check(RadioGids.isoMs("2026-12-10T10:00:00Z") == 1796896800000L && RadioGids.isoMs("2026-12-10T10:00:00.1Z") == 1796896800100L, "iso met en zonder ms");
        check(RadioGids.isoMs("x") == 0 && RadioGids.isoMs(null) == 0, "onleesbaar = 0");
        check(RadioGids.omnyClips(new JSONObject()).length() == 0 && RadioGids.omnyProgrammas(null).length() == 0, "leeg antwoord");
    }

    static String pagina(String json) { return "<html><head></head><body><script id=\"__NEXT_DATA__\" type=\"application/json\">" + json + "</script></body></html>"; }

    static void npo() throws Exception {
        String uuid = "019d6710-1818-737e-8c77-ea290b6cd79e";
        JSONArray pr = new JSONArray()
                .put(new JSONObject().put("fromToTime", "23:00 - 00:00").put("name", "Laat programma").put("url", "/uitzendingen/laat/" + uuid + "/2026-03-29-laat"))
                .put(new JSONObject().put("fromToTime", "00:00 - 01:00").put("name", "Nacht <b>show</b>").put("presenters", "Iemand Verzonnen")
                        .put("imageUrl", "https://beeld.voorbeeld.nl/a.jpg").put("url", "/uitzendingen/nacht/" + uuid + "/2026-03-29-nacht"))
                .put(new JSONObject().put("fromToTime", "02:00 - 04:00").put("name", "Over de zomertijd").put("imageUrl", "http://onveilig.voorbeeld.nl/a.jpg").put("url", "javascript:alert(1)"))
                .put(new JSONObject().put("fromToTime", "kapot").put("name", "Kapot"));
        String html = pagina(new JSONObject().put("props", new JSONObject().put("pageProps", new JSONObject().put("todayString", "29-03-2026").put("programmes", pr))).toString());
        JSONArray g = RadioGids.npoGids(html);
        check(g.length() == 3, "drie leesbare programma's: " + g);
        JSONObject a = g.getJSONObject(0), b = g.getJSONObject(1), c = g.getJSONObject(2);
        check(a.getString("naam").equals("Nacht show") && a.getString("wie").equals("Iemand Verzonnen") && a.getString("beeld").startsWith("https://"), "naam zonder opmaak, wie, beeld");
        check(a.getString("pad").equals("/uitzendingen/nacht/" + uuid + "/2026-03-29-nacht"), "pad van de uitzending");
        check(a.getLong("van") == RadioGids.npoTijd("2026-03-29 00:00:00") && a.getLong("tot") - a.getLong("van") == 3600_000L, "middernacht, een uur");
        // 29 maart 2026: om 02:00 gaat de klok naar 03:00, dus 02:00–04:00 duurt een uur
        check(b.getString("naam").equals("Over de zomertijd") && !b.has("beeld") && !b.has("pad") && b.getLong("tot") - b.getLong("van") == 3600_000L, "zomertijd, geen http-beeld of ander pad");
        check(c.getString("naam").equals("Laat programma") && c.getLong("tot") - c.getLong("van") == 3600_000L && c.getLong("tot") == RadioGids.npoTijd("2026-03-30 00:00:00"), "eindigt om middernacht = de volgende dag");
        check(RadioGids.npoTijd("2026-12-19 01:00:00") == RadioGids.isoMs("2026-12-19T00:00:00Z"), "wintertijd: een uur voor op UTC");
        boolean fout = false;
        try { RadioGids.npoGids("<html>geen gids</html>"); } catch (WebHaal.Fout e) { fout = true; }
        check(fout, "pagina zonder gids: fout");
        check(!RadioGids.npoPadOk("/uitzendingen/../" + uuid + "/x") && !RadioGids.npoPadOk("https://ander.nl/uitzendingen/a/" + uuid + "/b"), "alleen een eigen pad");

        JSONObject speler = new JSONObject().put("parameters", new JSONArray()
                .put(new JSONObject().put("name", "hls").put("value", "https://audio.voorbeeld.nl/a.m3u8"))
                .put(new JSONObject().put("name", "progressive").put("value", "https://audio.voorbeeld.nl/a.mp3")));
        JSONObject rb = new JSONObject().put("name", "VINK").put("from", "2026-12-19 01:00:00").put("until", "2026-12-19 02:00:00")
                .put("description", "<p>Over podcasts</p>").put("imageUrl", "https://beeld.voorbeeld.nl/v.jpg")
                .put("showAssets", new JSONArray().put(new JSONObject().put("player", speler)));
        JSONObject u = RadioGids.npoUitzending(pagina(new JSONObject().put("props", new JSONObject().put("pageProps", new JSONObject().put("radioBroadcast", rb))).toString()));
        check(u != null && u.getString("audio").equals("https://audio.voorbeeld.nl/a.mp3") && u.getLong("dur") == 3600 && u.getString("tekst").equals("Over podcasts"), "uitzending: mp3, duur, tekst");
        rb.put("showAssets", new JSONArray());
        check(RadioGids.npoUitzending(pagina(new JSONObject().put("props", new JSONObject().put("pageProps", new JSONObject().put("radioBroadcast", rb))).toString())) == null, "nog niet online");
        speler.put("parameters", new JSONArray().put(new JSONObject().put("name", "progressive").put("value", "http://audio.voorbeeld.nl/a.mp3")));
        rb.put("showAssets", new JSONArray().put(new JSONObject().put("player", speler)));
        check(RadioGids.npoUitzending(pagina(new JSONObject().put("props", new JSONObject().put("pageProps", new JSONObject().put("radioBroadcast", rb))).toString())) == null, "alleen https");
    }

    static void oorboekje() throws Exception {
        String home = "<A href=\"/NPO-Radio-1\" title=\"x\" class=\"pnZender pnZendernaamLogoEnNaam\" style=\"a\">\n\t<H3 class=\"kopZendernaam\">NPO Radio 1</H3></A>"
                + "<A href=\"/Radio-10\" class=\"pnZender\"><H3 class=\"kopZendernaam\">Radio 10</H3></A>"
                + "<A href=\"/BNR-Nieuwsradio\" class=\"pnZender\"><H3 class=\"kopZendernaam\">BNR Nieuwsradio</H3></A>"
                + "<A href=\"/Qmusic\" class=\"pnZender\"><H3 class=\"kopZendernaam\">Qmusic</H3></A>"
                + "<A href=\"/Qmusic-Limburg\" class=\"pnZender\"><H3 class=\"kopZendernaam\">Qmusic Limburg</H3></A>"
                + "<A href=\"/javascript:x\" class=\"pnZender\"><H3 class=\"kopZendernaam\">Kapot &amp; raar</H3></A>";
        JSONArray z = RadioGids.oorZenders(home);
        check(z.length() == 5, "vijf zenders (geen adres met een dubbele punt): " + z);
        check(RadioGids.oorKies(z, "BNR Nieuwsradio").equals("BNR-Nieuwsradio") && RadioGids.oorKies(z, "bnr nieuwsradio").equals("BNR-Nieuwsradio"), "BNR gevonden");
        check(RadioGids.oorKies(z, "NPO Radio 1 (AAC)").equals("NPO-Radio-1") && RadioGids.oorKies(z, "Radio 10").equals("Radio-10"), "Radio 1 en Radio 10 apart");
        check(RadioGids.oorKies(z, "NPO Radio 10").isEmpty() && RadioGids.oorKies(z, "Sky Radio").isEmpty(), "geen verkeerde zender");
        check(RadioGids.oorKies(z, "Qmusic Limburg").equals("Qmusic-Limburg") && RadioGids.oorKies(z, "Qmusic Non-stop").isEmpty(), "langste naam; een themakanaal is een andere zender");
        check(RadioGids.oorKies(z, "Qmusic AAC 128").equals("Qmusic") && RadioGids.oorKies(z, "Radio 10 [mp3]").equals("Radio-10"), "formaat en bitrate achter de naam");
        String dag = "<DIV class=\"pgProgramma\" id=\"BNR-za-06:00\" data-begin=\"1797656400\" data-eind=\"1797658200\">\n<H4 class=\"pgProgTijdEnTitel\">\n06:00 Wereld &amp; Zaken&nbsp;<IMG src=\"/herhaling.gif\" alt=\"Herhaling\" class=\"kenmerken\">\n</H4>\n<P class=\"pgProgOmschrijving\">\nIemand Verzonnen praat <b>met</b> gasten.\n</P>\n</DIV>"
                + "<DIV class=\"pgProgramma\" id=\"BNR-za-05:30\" data-begin=\"1797654600\" data-eind=\"1797656400\">\n<H4 class=\"pgProgTijdEnTitel\">05:30 - 06:00 Nacht</H4></DIV>"
                + "<DIV class=\"pgProgramma\" id=\"x\" data-begin=\"1797658200\" data-eind=\"1797658200\"><H4>leeg</H4></DIV>";
        JSONArray d = RadioGids.oorDag(dag);
        check(d.length() == 2, "twee programma's (geen zonder duur): " + d);
        JSONObject a = d.getJSONObject(0), b = d.getJSONObject(1);
        check(a.getString("naam").equals("Nacht") && a.getLong("van") == 1797654600000L && !a.has("tekst"), "op volgorde, tijd weg uit de naam");
        check(b.getString("naam").equals("Wereld & Zaken") && b.getString("tekst").equals("Iemand Verzonnen praat met gasten.") && b.getBoolean("herhaling")
                && b.getLong("tot") - b.getLong("van") == 1800_000L, "naam, tekst zonder opmaak, herhaling, duur");
        boolean fout = false;
        try { RadioGids.oorDag("<html></html>"); } catch (WebHaal.Fout e) { fout = true; }
        check(fout, "geen programma's: fout");
        check(RadioGids.ontsnap("a&#39;b&#x26;c&nbsp;d&#0;").equals("a'b&c d"), "HTML-tekens");
    }

    /** Eerdere dagen: welke dag en welk adres (een dag van Oorboekje begint om 06:00). */
    static void dagen() {
        long ochtend = RadioGids.nlMs(2026, 12, 22, 9, 0), nacht = RadioGids.nlMs(2026, 12, 22, 3, 0);
        check(RadioGids.iso(RadioGids.gidsDag(ochtend, 0, 6)).equals("2026-12-22"), "vandaag");
        check(RadioGids.iso(RadioGids.gidsDag(ochtend, 1, 6)).equals("2026-12-21"), "gisteren");
        check(RadioGids.iso(RadioGids.gidsDag(nacht, 0, 6)).equals("2026-12-21"), "om 3 uur nog de dag ervoor");
        check(RadioGids.iso(RadioGids.gidsDag(nacht, 1, 0)).equals("2026-12-21"), "NPO rekent vanaf middernacht");
        check(RadioGids.iso(RadioGids.gidsDag(ochtend, 99, 0)).equals("2026-12-15"), "hooguit een week terug");
        check(RadioGids.iso(RadioGids.gidsDag(RadioGids.nlMs(2027, 1, 1, 9, 0), 1, 0)).equals("2026-12-31"), "over de jaargrens");
        check(RadioGids.iso(RadioGids.gidsDag(RadioGids.nlMs(2026, 3, 29, 12, 0), 1, 6)).equals("2026-03-28"), "zomertijd");
        check(RadioGids.iso(RadioGids.gidsDag(RadioGids.nlMs(2026, 3, 29, 6, 30), 0, 6)).equals("2026-03-29"), "zomertijd: om 06:30 begint de dag");
        check(RadioGids.iso(RadioGids.gidsDag(RadioGids.nlMs(2026, 10, 25, 5, 30), 0, 6)).equals("2026-10-24"), "wintertijd: om 05:30 nog de dag ervoor");
        int[] d = RadioGids.gidsDag(ochtend, 7, 0);
        check(RadioGids.npoDagPad(d).equals("/gids/2026/12/15"), "adres NPO");
        check(RadioGids.oorDagPad("BNR-Nieuwsradio", d).equals("/BNR-Nieuwsradio/15-12-2026"), "adres Oorboekje");
    }
}
