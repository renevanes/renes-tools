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
        System.out.println("RadioGidsTest: " + checks + " controles in orde");
    }

    static void herkennen() {
        check(RadioGids.bronVoor("BNR Nieuwsradio", "").equals("bnr"), "naam BNR");
        check(RadioGids.bronVoor("bnr", "").equals("bnr"), "korte naam");
        check(RadioGids.bronVoor("Radio X", "https://stream.voorbeeld.nl/bnr_mp3_128_20").equals("bnr"), "stream-adres BNR");
        check(RadioGids.bronVoor("BNR Business Beats", "https://stream.voorbeeld.nl/beats").isEmpty(), "andere zender van BNR is geen BNR Nieuwsradio");
        check(RadioGids.bronVoor("Radio 538", "https://stream.voorbeeld.nl/538").isEmpty(), "onbekende zender");
        check(RadioGids.bronVoor(null, null).isEmpty(), "niets");
        check(RadioGids.omnyOrg("bnr").matches(RadioGids.UUID) && RadioGids.omnyOrg("").isEmpty(), "Omny-organisatie alleen voor BNR");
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
}
