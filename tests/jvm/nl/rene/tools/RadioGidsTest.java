package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/** Radiogids: zenders herkennen, het eigen weekschema, de opnamebuffer en de uitzendingen van Omny. */
public final class RadioGidsTest {
    private static int checks;
    private static void check(boolean c, String t) { checks++; if (!c) throw new AssertionError(t); }

    public static void main(String[] args) throws Exception {
        herkennen();
        schema();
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
        check(RadioGids.sleutel("BNR Nieuwsradio", "", "").equals("bnr"), "BNR bewaart onder zijn soort");
        String a = RadioGids.sleutel("Radio 538", "https://stream.voorbeeld.nl/538", "abc"), b = RadioGids.sleutel("Radio 538 (andere naam)", "https://ander.nl/x", "abc");
        check(a.equals(b) && RadioGids.sleutelOk(a), "zelfde id = zelfde schema: " + a);
        check(!a.equals(RadioGids.sleutel("Radio 538", "https://stream.voorbeeld.nl/538", "")), "zonder id telt het adres");
        check(!RadioGids.sleutelOk("../x") && !RadioGids.sleutelOk("zzz") && !RadioGids.sleutelOk(null), "rare sleutels weigeren");
        check(RadioGids.omnyOrg("bnr").matches(RadioGids.UUID) && RadioGids.omnyOrg("").isEmpty(), "Omny-organisatie alleen voor BNR");
    }

    static void schema() throws Exception {
        JSONObject r = new JSONObject().put("naam", "BNR").put("items", new JSONArray()
                .put(new JSONObject().put("titel", "Zakendoen").put("dagen", "54321").put("van", "11:00").put("tot", "13:00").put("omny", "5545A5C7-1FBA-4B30-83B6-ACE500D94314"))
                .put(new JSONObject().put("titel", "De Ochtendspits").put("dagen", "12345").put("van", "06:00").put("tot", "09:00").put("id", "abc"))
                .put(new JSONObject().put("titel", "Nachtwerk").put("dagen", "7").put("van", "23:00").put("tot", "01:00"))
                .put(new JSONObject().put("titel", "Fout uur").put("dagen", "1").put("van", "25:00").put("tot", "26:00"))
                .put(new JSONObject().put("titel", "Geen dag").put("dagen", "89").put("van", "10:00").put("tot", "11:00"))
                .put(new JSONObject().put("titel", "Even lang").put("dagen", "1").put("van", "10:00").put("tot", "10:00"))
                .put(new JSONObject().put("titel", "Dubbel id").put("dagen", "6").put("van", "12:00").put("tot", "13:00").put("id", "abc"))
                .put(new JSONObject().put("titel", "Rare omny").put("dagen", "6").put("van", "14:00").put("tot", "15:00").put("omny", "../../x")));
        JSONObject s = RadioGids.schema(r);
        JSONArray it = s.getJSONArray("items");
        check(it.length() == 5, "drie foute weg: " + it);
        check(it.getJSONObject(0).getString("titel").equals("De Ochtendspits"), "op volgorde van begintijd");
        check(it.getJSONObject(1).getString("dagen").equals("12345") && it.getJSONObject(1).getString("omny").equals("5545a5c7-1fba-4b30-83b6-ace500d94314"), "dagen gesorteerd, Omny-id in kleine letters");
        check(it.getJSONObject(4).getString("van").equals("23:00") && it.getJSONObject(4).getString("tot").equals("01:00"), "over middernacht mag");
        check(!it.getJSONObject(3).has("omny"), "een vreemd Omny-id valt weg");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < it.length(); i++) check(ids.add(it.getJSONObject(i).getString("id")), "id's uniek");

        JSONObject alles = RadioGids.zet("", "bnr", r);
        check(alles.getJSONObject("zenders").getJSONObject("bnr").getJSONArray("items").length() == 5, "bewaard onder bnr");
        alles = RadioGids.zet(alles.toString(), "bnr", new JSONObject().put("items", new JSONArray()));
        check(!alles.getJSONObject("zenders").has("bnr"), "leeg schema = weg");
        check(RadioGids.alles("{kapot").getJSONObject("zenders").length() == 0, "onleesbaar = leeg");
        check(RadioGids.alles("{\"zenders\":{\"../x\":{\"items\":[{\"titel\":\"a\",\"dagen\":\"1\",\"van\":\"01:00\",\"tot\":\"02:00\"}]}}}").getJSONObject("zenders").length() == 0, "rare sleutel valt weg");
        try { RadioGids.zet("", "../x", r); check(false, "rare sleutel bij bewaren"); } catch (IllegalArgumentException ok) { checks++; }
        JSONArray veel = new JSONArray();
        for (int i = 0; i < 100; i++) veel.put(new JSONObject().put("titel", "P" + i).put("dagen", "1").put("van", "10:00").put("tot", "11:00"));
        check(RadioGids.schema(new JSONObject().put("items", veel)).getJSONArray("items").length() == RadioGids.MAX_ITEMS, "hooguit MAX_ITEMS");
        String lang = new String(new char[500]).replace('\0', 'x');
        check(RadioGids.item(new JSONObject().put("titel", "<b>" + lang).put("dagen", "1").put("van", "10:00").put("tot", "11:00")).getString("titel").length() <= RadioGids.MAX_TITEL, "titel ingekort, zonder opmaak");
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
