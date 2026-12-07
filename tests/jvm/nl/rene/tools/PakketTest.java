package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TimeZone;

/** Pakketten: codes herkennen, de antwoorden van de vervoerders lezen, momenten en planning. Alle codes zijn verzonnen. */
public class PakketTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static PakketCode.Gevonden een(String tekst) { List<PakketCode.Gevonden> l = PakketCode.uit(tekst); return l.isEmpty() ? null : l.get(0); }

    public static void main(String[] a) throws Exception {
        TimeZone nl = TimeZone.getTimeZone("Europe/Amsterdam");

        // ---------- codes herkennen ----------
        PakketCode.Gevonden g = een("Volg je pakket: https://my.dhlecommerce.nl/go-track-trace?role=consumer-receiver&tc=JVGL01234567890123456789&utm_source=x");
        check(g != null && "dhl".equals(g.vervoerder) && "JVGL01234567890123456789".equals(g.code), "DHL: code uit de link (tc)");
        String binnen = "https://my.dhlecommerce.nl/go-track-trace?role=consumer-receiver&src=dhl-notification-email&tc=JVGL09999999999999999999&utm_medium=email";
        String verpakt = DocTekst.base64(binnen.getBytes(StandardCharsets.UTF_8)).replace('+', '-').replace('/', '_').replace("=", "");
        g = een("Klik hier https://secure.dhlecommerce.nl/lnk/AVoAAKoRmtIAAAAA/1/abcdefXYZ/" + verpakt + " voor de status");
        check(g != null && "dhl".equals(g.vervoerder) && "JVGL09999999999999999999".equals(g.code), "DHL: doorverwijslink uit de mail uitgepakt");
        g = een("https://www.dhlparcel.nl/nl/volg-uw-zending-0?tt=3SDHL1234567890&pc=1234ab");
        check(g != null && "dhl".equals(g.vervoerder) && "1234AB".equals(g.postcode), "DHL: postcode uit de link");
        g = een("https://jouw.postnl.nl/track-and-trace/3SABCD1234567-NL-3011AA");
        check(g != null && "postnl".equals(g.vervoerder) && "3SABCD1234567".equals(g.code) && "3011AA".equals(g.postcode) && "NL".equals(g.land), "PostNL: code, land en postcode uit het pad");
        g = een("https://postnl.nl/tracktrace/?B=3SXYZW7654321&P=1011AB&D=NL&T=C");
        check(g != null && "postnl".equals(g.vervoerder) && "3SXYZW7654321".equals(g.code) && "1011AB".equals(g.postcode), "PostNL: oude link met B= en P=");
        g = een("https://www.dpdgroup.com/nl/mydpd/my-parcels/search?lang=nl&parcelNumber=05221234567890");
        check(g != null && "dpd".equals(g.vervoerder) && "05221234567890".equals(g.code), "DPD: code uit de link");
        g = een("https://www.gls-info.nl/tracking/12345678901/1234AB");
        check(g != null && "gls".equals(g.vervoerder) && "12345678901".equals(g.code) && "1234AB".equals(g.postcode), "GLS: code en postcode uit het pad");
        check(een("Bestelnummer 05221234567890, bel 0612345678") == null, "losse cijfers zonder vervoerder: geen code");
        g = een("Je pakket gaat met DPD, zendingnummer 05221234567890.");
        check(g != null && "dpd".equals(g.vervoerder), "losse cijfers met DPD ervoor: wel");
        g = een("Verzonden met PostNL, barcode 3SABCD1234567");
        check(g != null && "postnl".equals(g.vervoerder), "losse PostNL-barcode");
        g = een("code JVGL01234567890123456789 komt morgen");
        check(g != null && "dhl".equals(g.vervoerder), "losse DHL-code");
        check(PakketCode.uit("https://jouw.postnl.nl/track-and-trace/3SABCD1234567-NL-3011AA en nog eens https://jouw.postnl.nl/track-and-trace/3SABCD1234567-NL-3011AA").size() == 1, "dezelfde code één keer");
        check(een("https://example.com/track?tc=JVGL01234567890123456789") != null && "dhl".equals(een("https://example.com/track?tc=JVGL01234567890123456789").vervoerder), "link van een andere site: de losse code telt nog");
        check(PakketCode.code("3sab cd-1234567").equals("3SABCD1234567") && PakketCode.code("<script>").isEmpty(), "code: netjes, alleen letters en cijfers");
        check(PakketCode.postcode("3011 aa").equals("3011AA") && PakketCode.postcode("abc'd").isEmpty(), "postcode netjes");
        check(PakketCode.webadres("postnl", "3SABCD1234567", "3011AA", "NL").equals("https://jouw.postnl.nl/track-and-trace/3SABCD1234567-NL-3011AA"), "adres bij PostNL");
        check(PakketStand.vraagAdres("postnl", "3SABCD1234567", "", "NL").isEmpty() && !PakketStand.vraagAdres("dhl", "JVGL0123456789012345", "", "NL").isEmpty(), "PostNL zonder postcode: niet vragen; DHL wel");
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < 50_000; i++) lang.append("https://x");
        long t0 = System.currentTimeMillis();
        PakketCode.uit(lang.toString());
        check(System.currentTimeMillis() - t0 < 3000, "lange tekst vol links is snel");

        // ---------- DHL ----------
        String dhl = "[{\"barcode\":\"JVGL01234567890123456789\",\"events\":["
                + "{\"category\":\"DATA RECEIVED\",\"status\":\"PRENOTIFICATION_RECEIVED\",\"timestamp\":\"2026-12-01T09:00:00Z\"},"
                + "{\"category\":\"UNDERWAY\",\"status\":\"DELIVERY_PLANNED_IN_ROUTE\",\"localTimestamp\":\"2026-12-02T07:00:00.000+01:00\",\"plannedDeliveryTimeframe\":\"2026-12-03T08:00:00.000+01:00/2026-12-03T12:00:00.000+01:00\"}]}]";
        JSONObject s = PakketStand.lees("dhl", dhl, "JVGL01234567890123456789");
        check("onderweg".equals(s.optString("fase")) && s.optJSONObject("eta") != null && s.optJSONObject("eta").optLong("tot") - s.optJSONObject("eta").optLong("van") == 4 * 3_600_000L, "DHL: onderweg met bezorgmoment (4 uur)");
        check(s.optJSONArray("gebeurtenissen").length() == 2 && s.optJSONArray("gebeurtenissen").optJSONObject(0).optLong("t") > s.optJSONArray("gebeurtenissen").optJSONObject(1).optLong("t"), "DHL: gebeurtenissen nieuwste eerst");
        String dhl2 = dhl.replace("]}]", ",{\"category\":\"IN DELIVERY\",\"status\":\"OUT_FOR_DELIVERY\",\"timestamp\":\"2026-12-03T07:10:00Z\"}]}]");
        JSONObject s2 = PakketStand.lees("dhl", dhl2, "JVGL01234567890123456789");
        check("bezorger".equals(s2.optString("fase")), "DHL: de bezorger is onderweg");
        String dhl3 = dhl2.replace("]}]", ",{\"category\":\"DELIVERED\",\"status\":\"DELIVERED\",\"timestamp\":\"2026-12-03T09:15:00Z\"}],\"deliveredAt\":\"2026-12-03T10:15:00.000+01:00\"}]");
        JSONObject s3 = PakketStand.lees("dhl", dhl3, "JVGL01234567890123456789");
        check("bezorgd".equals(s3.optString("fase")) && s3.optLong("bezorgd") == PakketStand.tijd("2026-12-03T09:15:00Z") && s3.optJSONObject("eta") == null, "DHL: bezorgd, tijd uit deliveredAt");
        check("afhaalpunt".equals(PakketStand.dhlFase("DELIVERED", "DELIVERED_AT_PARCELSHOP")), "DHL: bij een ServicePoint = afhaalpunt");
        {
            String langeStatus = new String(new char[200_000]).replace("\0", "PS_") + "\nX";
            long t1 = System.nanoTime();
            PakketStand.dhlFase("TRANSIT", langeStatus);
            check((System.nanoTime() - t1) / 1_000_000 < 1000, "DHL: lange status blijft snel");
            check("afhaalpunt".equals(PakketStand.dhlFase("DELIVERED", "DELIVERED\nAT_PARCELSHOP")), "DHL: status over twee regels");
        }
        boolean leeg = false;
        try { PakketStand.lees("dhl", "[]", "X"); } catch (PakketStand.Fout e) { leeg = true; }
        check(leeg, "DHL: onbekende code = nette fout");

        // ---------- PostNL ----------
        String postnl = "{\"colli\":{\"3SABCD1234567\":{\"statusPhase\":{\"index\":3,\"message\":\"Pakket is onderweg naar je toe\"},\"eta\":{\"type\":\"Window\",\"start\":\"2026-12-03T13:00:00\",\"end\":\"2026-12-03T15:30:00\"},"
                + "\"observations\":[{\"observationDate\":\"2026-12-02T20:00:00\",\"observationCode\":\"B01\",\"description\":\"Zending is gesorteerd\"},{\"observationDate\":\"2026-12-03T08:00:00\",\"observationCode\":\"J01\",\"description\":\"Zending is bij de bezorger\"}],\"isDelivered\":false}}}";
        s = PakketStand.lees("postnl", postnl, "3SABCD1234567");
        check("bezorger".equals(s.optString("fase")) && "Pakket is onderweg naar je toe".equals(s.optString("tekst")) && !s.optBoolean("vast"), "PostNL: fase en tekst van PostNL");
        check(s.optJSONObject("eta").optLong("van") == PakketStand.tijd("2026-12-03T13:00:00+01:00"), "PostNL: tijd zonder zone = Nederlandse tijd");
        s = PakketStand.lees("postnl", postnl.replace("\"isDelivered\":false", "\"isDelivered\":true,\"deliveryDate\":\"2026-12-03T14:02:00\""), "3SABCD1234567");
        check("bezorgd".equals(s.optString("fase")) && s.optLong("bezorgd") > 0, "PostNL: bezorgd");
        s = PakketStand.lees("postnl", "{\"colli\":{\"3SABCD1234567\":{\"analyticsInfo\":{\"allObservations\":[{\"observationDate\":\"2026-12-03T10:00:00\",\"description\":\"Je pakket ligt klaar bij het PostNL-punt\"}]}}}}", "3SABCD1234567");
        check("afhaalpunt".equals(s.optString("fase")), "PostNL: ligt klaar bij een PostNL-punt");

        // ---------- DPD ----------
        String dpd = "{\"parcellifecycleResponse\":{\"parcelLifeCycleData\":{\"statusInfo\":["
                + "{\"status\":\"ACCEPTED\",\"label\":\"Aangemeld\",\"statusHasBeenReached\":true,\"isCurrentStatus\":false,\"location\":\"Oirschot\",\"date\":\"01-12-2026, 18:00\"},"
                + "{\"status\":\"OUT_FOR_DELIVERY\",\"label\":\"Onderweg naar jou\",\"statusHasBeenReached\":true,\"isCurrentStatus\":true,\"location\":\"Rotterdam\",\"date\":\"03.12.2026, 07:45\"},"
                + "{\"status\":\"DELIVERED\",\"label\":\"Bezorgd\",\"statusHasBeenReached\":false,\"isCurrentStatus\":false}]}}}";
        s = PakketStand.lees("dpd", dpd, "05221234567890");
        check("bezorger".equals(s.optString("fase")) && s.optJSONArray("gebeurtenissen").length() == 2 && "Rotterdam".equals(s.optJSONArray("gebeurtenissen").optJSONObject(0).optString("plek")), "DPD: huidige stand, plek en alleen bereikte stappen");
        check(PakketStand.dagTijd("03.12.2026, 07:45") == PakketStand.tijd("2026-12-03T07:45:00+01:00"), "DPD: datum met punten");

        // ---------- GLS ----------
        String gls = "{\"state\":4,\"subState\":3,\"scans\":[{\"dateTime\":\"2026-12-02T08:00:00\",\"eventReasonDescr\":\"Pakket in depot\",\"depotName\":\"Utrecht\",\"countryName\":\"Nederland\"},{\"dateTime\":\"2026-12-03T11:00:00\",\"eventReasonDescr\":\"Afgeleverd in ParcelShop\",\"depotName\":\"-\"}]}";
        s = PakketStand.lees("gls", gls, "12345678901");
        check("afhaalpunt".equals(s.optString("fase")) && "Afgeleverd in ParcelShop".equals(s.optString("tekst")) && "".equals(s.optJSONArray("gebeurtenissen").optJSONObject(0).optString("plek")), "GLS: bij een ParcelShop = afhaalpunt");
        boolean kapot = false;
        try { PakketStand.lees("gls", "<html>", "1"); } catch (Exception e) { kapot = true; }
        check(kapot, "een antwoord dat geen JSON is = fout");

        // ---------- momenten ----------
        JSONObject oud = PakketStand.lees("dhl", dhl, "JVGL01234567890123456789");
        List<String> m = PakketStand.momenten(null, oud, nl);
        check(m.size() == 1 && m.get(0).startsWith("eta:2026-12-03"), "eerste stand met bezorgmoment = één moment");
        check(PakketStand.momenten(oud, oud, nl).isEmpty(), "niets veranderd = geen moment");
        m = PakketStand.momenten(oud, s2, nl);
        check(m.contains("bezorger") && m.size() == 1, "bezorger onderweg = moment (bezorgmoment gelijk: niet nog eens)");
        m = PakketStand.momenten(s2, s3, nl);
        check(m.size() == 1 && m.get(0).equals("bezorgd"), "bezorgd = moment");
        JSONObject verschoven = new JSONObject(oud.toString());
        verschoven.getJSONObject("eta").put("van", oud.getJSONObject("eta").optLong("van") + 86_400_000L);
        check(PakketStand.momenten(oud, verschoven, nl).size() == 1, "bezorgmoment een dag later = nieuw moment");

        // ---------- planning ----------
        JSONObject inst = Pakketten.standaard(new JSONObject());
        long nu = PakketStand.tijd("2026-12-03T09:00:00+01:00");
        JSONObject z = new JSONObject().put("vervoerder", "dhl").put("toegevoegd", nu - 86_400_000L).put("gecontroleerd", nu - 30 * 60_000L).put("stand", oud);
        check(Pakketten.aanDeBeurt(z, inst, nu, nl) == z.optLong("gecontroleerd") + 20 * 60_000L, "bezorgmoment vandaag: elke 20 minuten");
        z.put("stand", s3);
        check(Pakketten.aanDeBeurt(z, inst, nu, nl) == Long.MAX_VALUE, "bezorgd: niet meer nakijken");
        z.put("vervoerder", "postnl").remove("stand");
        check(Pakketten.aanDeBeurt(z, inst, nu, nl) == Long.MAX_VALUE, "PostNL zonder postcode: wacht op de postcode");
        z.put("postcode", "3011AA").put("fouten", 2);
        check(Pakketten.aanDeBeurt(z, inst, nu, nl) == z.optLong("gecontroleerd") + 2 * 3_600_000L, "na fouten: langer wachten");
        z.put("toegevoegd", nu - 50L * 86_400_000L);
        check(Pakketten.aanDeBeurt(z, inst, nu, nl) == Long.MAX_VALUE, "na 45 dagen niet meer vanzelf");
        JSONObject d = Pakketten.leeg().put("instellingen", Pakketten.standaard(new JSONObject().put("bewaarDagen", 7)));
        d.getJSONArray("zendingen").put(new JSONObject().put("vervoerder", "dhl").put("code", "A1").put("stand", new JSONObject().put("bezorgd", nu - 8 * 86_400_000L)))
                .put(new JSONObject().put("vervoerder", "dhl").put("code", "B2").put("stand", new JSONObject().put("bezorgd", nu - 86_400_000L)));
        check(Pakketten.opruimen(d, nu) && d.getJSONArray("zendingen").length() == 1 && "dhl:A1".equals(d.getJSONArray("weg").optString(0)), "bezorgd en ouder dan de bewaartijd: weg (en komt niet terug uit de mail)");
        check(Pakketten.standaard(new JSONObject().put("bewaarDagen", 5).put("postcode", "x")).optInt("bewaarDagen") == 14 && Pakketten.standaard(new JSONObject()).optString("postcode").isEmpty(), "instellingen: onbekende waarden naar de standaard");

        // ---------- Signalen ----------
        JSONObject bron = new JSONObject().put("id", "s0123456789").put("soort", "pakketten").put("naam", "Pakketten");
        JSONObject zz = new JSONObject().put("id", "p1").put("vervoerder", "dhl").put("naam", "Nieuwe schoenen").put("stand", s2)
                .put("momenten", new JSONArray().put(new JSONObject().put("s", "bezorger").put("t", System.currentTimeMillis())).put(new JSONObject().put("s", "eta:x").put("t", System.currentTimeMillis() - 5 * 86_400_000L)));
        List<org.json.JSONObject> items = SignalenIntern.pakketten(null, new JSONArray().put(zz), bron, System.currentTimeMillis(), nl);
        check(items.size() == 1 && items.get(0).optString("titel").equals("Nieuwe schoenen: de bezorger is onderweg") && "pakketten".equals(items.get(0).optString("open")) && "pakketten".equals(items.get(0).optString("tool")), "Signalen: bericht per moment (alleen de afgelopen dagen)");
        check(SignalenIntern.wanneer(null, nu + 3_600_000L, nu + 3 * 3_600_000L, nl).contains("tussen") , "Signalen: bezorgvenster in woorden");

        // ---------- mail ----------
        String html = "<a href=\"https://jouw.postnl.nl/track-and-trace/3SABCD1234567-NL-3011AA?x=1&amp;y=2\">Volg</a>";
        JSONObject payload = new JSONObject().put("headers", new JSONArray().put(new JSONObject().put("name", "Subject").put("value", "Je bestelling is verzonden")))
                .put("mimeType", "multipart/alternative").put("parts", new JSONArray().put(new JSONObject().put("mimeType", "text/html")
                        .put("body", new JSONObject().put("data", DocTekst.base64(html.getBytes(StandardCharsets.UTF_8)).replace('+', '-').replace('/', '_')))));
        String t = PakketMail.tekst(payload);
        check(t.startsWith("Je bestelling is verzonden") && PakketCode.uit(t).size() == 1 && "postnl".equals(PakketCode.uit(t).get(0).vervoerder), "mail: de link uit de html gevonden");
        check(PakketMail.zoekvraag().contains("newer_than:14d") && PakketMail.zoekvraag().contains("-in:spam"), "mail: alleen de laatste twee weken, geen spam");

        // ---------- review: postcode, doorsturen, retour, DPD, losse cijfers ----------
        JSONObject instPc = Pakketten.standaard(new JSONObject().put("postcode", "3011AA"));
        check(Pakketten.postcodeVan(new JSONObject().put("vervoerder", "dhl"), instPc).isEmpty() && "3011AA".equals(Pakketten.postcodeVan(new JSONObject().put("vervoerder", "gls"), instPc))
                && "1234AB".equals(Pakketten.postcodeVan(new JSONObject().put("vervoerder", "dhl").put("postcode", "1234AB"), instPc)), "de postcode uit de instellingen gaat alleen naar PostNL en GLS");
        check(Pakketten.basisDomein("api-gw.dhlparcel.nl").equals("dhlparcel.nl") && Pakketten.basisDomein("WWW.DHLPARCEL.NL").equals("dhlparcel.nl") && !Pakketten.basisDomein("dhlparcel.nl.example.com").equals("dhlparcel.nl"), "doorsturen: alleen binnen de site van de vervoerder");
        for (String raar : new String[] { "../../x?y", "AB/CD1234", "ABC%2F1234", "ABCD#1234" })
            check(PakketStand.vraagAdres("dpd", raar, "", "NL").isEmpty() || !PakketStand.vraagAdres("dpd", raar, "", "NL").replace("https://tracking.dpd.de/rest/plc/nl_NL/", "").matches(".*[/?#%.].*"), "vraagAdres: geen vreemde tekens in het adres (" + raar + ")");
        check(PakketStand.vraagAdres("gls", "12345678901", "30'11", "NL").isEmpty(), "vraagAdres: geen rare postcode");
        JSONObject retour = new JSONObject().put("fase", "retour").put("bezorgd", 0).put("gebeurtenissen", new JSONArray().put(new JSONObject().put("t", nu - 10L * 86_400_000L)));
        JSONObject zr = new JSONObject().put("vervoerder", "dhl").put("toegevoegd", nu - 12L * 86_400_000L).put("gecontroleerd", nu - 3_600_000L).put("stand", retour);
        check(Pakketten.aanDeBeurt(zr, inst, nu, nl) == Long.MAX_VALUE && Pakketten.klaarSinds(zr, nu) == nu - 10L * 86_400_000L, "retour dat een week stil is: klaar");
        retour.getJSONArray("gebeurtenissen").getJSONObject(0).put("t", nu - 86_400_000L);
        check(Pakketten.aanDeBeurt(zr, inst, nu, nl) != Long.MAX_VALUE && Pakketten.klaarSinds(zr, nu) == 0, "retour van gisteren: nog volgen");
        JSONObject d2 = Pakketten.leeg().put("instellingen", Pakketten.standaard(new JSONObject().put("bewaarDagen", 7)));
        d2.getJSONArray("zendingen").put(new JSONObject().put("vervoerder", "dhl").put("code", "AR1").put("archief", true).put("archiefT", nu - 9L * 86_400_000L))
                .put(new JSONObject().put("vervoerder", "gls").put("code", "OP1").put("toegevoegd", nu - 60L * 86_400_000L))
                .put(new JSONObject().put("vervoerder", "dpd").put("code", "NU1").put("toegevoegd", nu - 86_400_000L));
        check(Pakketten.opruimen(d2, nu) && d2.getJSONArray("zendingen").length() == 1 && "NU1".equals(d2.getJSONArray("zendingen").getJSONObject(0).optString("code")), "opruimen: ook zelf naar Bezorgd gezet en opgegeven");
        String dpdGeenHuidig = "{\"parcellifecycleResponse\":{\"parcelLifeCycleData\":{\"statusInfo\":["
                + "{\"status\":\"ACCEPTED\",\"label\":\"Aangemeld\",\"statusHasBeenReached\":true,\"date\":\"01.12.2026, 18:00\"},"
                + "{\"status\":\"ON_THE_ROAD\",\"label\":\"Onderweg\",\"statusHasBeenReached\":true,\"date\":\"02.12.2026, 08:00\"},"
                + "{\"status\":\"OUT_FOR_DELIVERY\",\"label\":\"Onderweg naar jou\",\"statusHasBeenReached\":true,\"date\":\"03.12.2026, 07:45\"},"
                + "{\"status\":\"DELIVERED\",\"label\":\"Bezorgd\",\"statusHasBeenReached\":false}]}}}";
        check("bezorger".equals(PakketStand.lees("dpd", dpdGeenHuidig, "05221234567890").optString("fase")), "DPD zonder huidige stap: de laatst bereikte telt");
        check(PakketCode.uit("Verzenden met GLS. KvK 12345678, ordernummer 123456789012").isEmpty(), "GLS met een KvK- of ordernummer erachter: geen code");
        check(PakketCode.uit("Je pakket gaat met DPD, zendingnummer 05221234567890.", false).isEmpty() && !PakketCode.uit("https://www.dpdgroup.com/nl/mydpd/my-parcels/search?parcelNumber=05221234567890", false).isEmpty(), "uit een mail van een ander: alleen links, geen losse cijfers");
        check(PakketMail.vanVervoerder("DPD Nederland <noreply@dpd.nl>") && PakketMail.vanVervoerder("x@mail.gls-info.nl") && !PakketMail.vanVervoerder("Winkel <info@winkel.nl>") && !PakketMail.vanVervoerder("dpd@winkel.nl"), "afzender is een vervoerder");
        {
            long t2 = System.nanoTime();
            boolean v = PakketMail.vanVervoerder("x@b (" + new String(new char[100_000]).replace('\0', '(') + "\nx)");
            check(!v && (System.nanoTime() - t2) / 1_000_000 < 1000, "afzender: lange kop blijft snel");
            check(!PakketMail.vanVervoerder("x@" + new String(new char[300]).replace('\0', 'a') + ".dpd.nl"), "afzender: te lang domein telt niet");
            check(PakketCode.link("https://" + new String(new char[300]).replace('\0', 'a') + ".dhl.nl/?tc=JVGL1234567890", 0) == null, "link: te lange hostnaam telt niet");
        }
        String postnlPunt = "{\"colli\":{\"3SABCD1234567\":{\"statusPhase\":{\"index\":4,\"message\":\"\"},\"isDelivered\":false,"
                + "\"observations\":[{\"observationDate\":\"2026-12-03T10:00:00\",\"description\":\"Je pakket ligt klaar bij het PostNL-punt\"}]}}}";
        check("afhaalpunt".equals(PakketStand.lees("postnl", postnlPunt, "3SABCD1234567").optString("fase")), "PostNL: klaar bij een PostNL-punt is geen bezorging");

        // ---------- postcode uit Stamgegevens ----------
        JSONObject st = Pakketten.standaard(new JSONObject().put("stamPostcode", "3011 ab"));
        check(st.optBoolean("stamgegevens") && "3011AB".equals(st.optString("stamPostcode")) && "3011AB".equals(Pakketten.eigenPostcode(st)), "postcode uit Stamgegevens: standaard aan");
        check("3011AB".equals(Pakketten.postcodeVan(new JSONObject().put("vervoerder", "postnl"), st)) && Pakketten.postcodeVan(new JSONObject().put("vervoerder", "dhl"), st).isEmpty(), "die postcode alleen naar PostNL en GLS");
        st.put("postcode", "1234AB");
        check("1234AB".equals(Pakketten.eigenPostcode(st)), "zelf ingevuld gaat voor Stamgegevens");
        JSONObject uit = Pakketten.standaard(new JSONObject().put("stamgegevens", false).put("stamPostcode", "3011AB"));
        check(uit.optString("stamPostcode").isEmpty() && Pakketten.eigenPostcode(uit).isEmpty(), "uit: niets uit Stamgegevens");
        JSONArray recs = new JSONArray()
                .put(new JSONObject().put("id", "p1").put("type", "persoon").put("label", "Ik").put("fields", new JSONObject().put("postcode", "3011 AB")))
                .put(new JSONObject().put("id", "p2").put("type", "persoon").put("label", "Ander").put("fields", new JSONObject().put("postcode", "9999 ZZ")))
                .put(new JSONObject().put("id", "x1").put("type", "profiel").put("label", "Profiel").put("fields", new JSONObject().put("persoon", "p1")));
        check("3011 AB".equals(MasterIdentity.eigenPostcode(recs)), "Stamgegevens: de postcode van jezelf (app-profiel)");
        check(MasterIdentity.eigenPostcode(new JSONArray().put(recs.get(1))).isEmpty(), "Stamgegevens zonder app-profiel: geen postcode");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
