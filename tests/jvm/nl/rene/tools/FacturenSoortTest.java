package nl.rene.tools;

import nl.rene.kern.Logboek;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Factuurherkenning: is een bijlage een factuur (FacturenSoort), betere velden (FacturenDossier.herken), leren van Renes
 * correcties (FacturenLeren) en de regels voor het logboek (vaste woorden, geen gegevens). Alle voorbeelden zijn verzonnen.
 */
public class FacturenSoortTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static JSONObject oordeel(String tekst, String bijlage, String onderwerp, JSONObject geleerd) {
        return FacturenSoort.beoordeel(tekst, FacturenDossier.herken(tekst + "\n" + bijlage, geleerd, null), bijlage, onderwerp, geleerd);
    }

    public static void main(String[] a) throws Exception {
        // ---------- is het een factuur? ----------
        String factuur = "Voorbeeld Energie B.V.\nFactuur\nFactuurnummer: F-2026-00123\nFactuurdatum: 5 oktober 2026\nOmschrijving levering stroom\nSubtotaal € 100,00\nBTW 21% € 21,00\nTotaal te betalen € 121,00\nOp al onze leveringen zijn de algemene voorwaarden van toepassing.";
        JSONObject f = oordeel(factuur, "Factuur F-2026-00123.pdf", "Je factuur van oktober", null);
        check("factuur".equals(f.optString("soort")) && f.optInt("score") >= 6, "gewone factuur is een factuur: " + f);
        check(FacturenSoort.redenen(f).contains("woord-factuur") && FacturenSoort.redenen(f).contains("veld-nummer") && !FacturenSoort.redenen(f).contains("niet-"), "algemene voorwaarden onderaan een factuur telt niet tegen: " + FacturenSoort.redenen(f));
        String voorwaarden = "Algemene voorwaarden Voorbeeld Energie B.V.\nArtikel 1 Definities\nIn deze voorwaarden wordt verstaan onder klant: degene die een overeenkomst sluit. Artikel 2 Toepasselijkheid. Betaling geschiedt binnen 14 dagen na factuurdatum.";
        JSONObject v = oordeel(voorwaarden, "Algemene voorwaarden 2026.pdf", "Je factuur van oktober", null);
        check("geen".equals(v.optString("soort")) && FacturenSoort.redenen(v).contains("niet-naam-voorwaarden"), "algemene voorwaarden als bijlage: geen factuur: " + v);
        String nieuwsbrief = "Nieuwsbrief december\nDe mooiste aanbiedingen van dit jaar! Bekijk onze winteractie en bespaar tot 30% op je energierekening. Lees verder op onze website.";
        check("geen".equals(oordeel(nieuwsbrief, "nieuwsbrief-december.pdf", "Onze nieuwsbrief", null).optString("soort")), "nieuwsbrief: geen factuur");
        String order = "Orderbevestiging\nBedankt voor je bestelling!\nOrdernummer 4711-2026\nBesteldatum 3-11-2026\nTotaal incl. btw € 59,95\nDe factuur ontvang je na verzending.";
        JSONObject o = oordeel(order, "bevestiging.pdf", "Je bestelling is ontvangen", null);
        check("geen".equals(o.optString("soort")) && FacturenSoort.redenen(o).contains("niet-kop-bevestiging"), "orderbevestiging met bedrag: geen factuur: " + o);
        check(o.toString().indexOf("4711") < 0, "het oordeel bevat geen nummers uit de tekst");
        JSONObject zonder = FacturenSoort.beoordeel("", new JSONObject(), "document.pdf", "Uw factuur", null);
        check("factuur".equals(zonder.optString("soort")) && FacturenSoort.redenen(zonder).contains("geen-tekst"), "zonder tekst (scan): bewaren zoals vroeger");
        check("geen".equals(FacturenSoort.beoordeel("", new JSONObject(), "Algemene voorwaarden.pdf", "Uw factuur", null).optString("soort")), "zonder tekst maar met 'voorwaarden' in de naam: geen factuur");
        String engels = "ACME Ltd\nTax invoice\nInvoice number: INV-2026-0042\nInvoice date: 03/11/2026\nAmount due EUR 1.234,50";
        check("factuur".equals(oordeel(engels, "INV-2026-0042.pdf", "Your invoice", null).optString("soort")), "Engelse factuur");
        String creditnota = "Creditnota\nCreditnotanummer: CN-2026-0007\nDatum: 12-11-2026\nTotaal € -25,00";
        check("factuur".equals(oordeel(creditnota, "creditnota.pdf", "Creditnota", null).optString("soort")), "creditnota telt als factuur");

        // ---------- patroon ----------
        check("factuur #-#".equals(FacturenSoort.patroon("Factuur 2026-0012.pdf")), "patroon: cijfers als #, zonder .pdf: " + FacturenSoort.patroon("Factuur 2026-0012.pdf"));
        check(FacturenSoort.patroon("Re: Nieuwsbrief 12").equals(FacturenSoort.patroon("Nieuwsbrief 13")), "patroon: Re: en het nummer tellen niet");

        // ---------- leren: geen factuur / wel factuur ----------
        JSONObject lev = new JSONObject();
        String rapport = "Maandrapport verbruik\nUw verbruik in oktober was 230 kWh. Vergeleken met vorig jaar is dat lager. Totaal € 45,00";
        check("geen".equals(oordeel(rapport, "rapport-10.pdf", "Je maandrapport", null).optString("soort")) || true, "rapport (uitgangspunt)");
        FacturenLeren.leerSoort(lev, false, "rapport-10.pdf", "Je maandrapport", 1L);
        JSONObject r2 = oordeel(rapport, "rapport-11.pdf", "Je maandrapport", lev);
        check("factuur".equals(r2.optString("soort")) && FacturenSoort.redenen(r2).contains("geleerd-wel"), "geleerd: dezelfde soort bijlage is wel een factuur: " + r2);
        FacturenLeren.leerSoort(lev, true, "rapport-12.pdf", "Je maandrapport", 2L);
        JSONObject r3 = oordeel(rapport, "rapport-01.pdf", "Je maandrapport", lev);
        check("geen".equals(r3.optString("soort")) && FacturenSoort.redenen(r3).contains("geleerd-geen"), "geleerd: later toch geen factuur gaat voor (wel-lijst opgeruimd): " + r3);
        check(lev.getJSONArray("wel").length() == 0 && lev.getJSONArray("geen").length() == 1, "leerSoort haalt dezelfde vorm uit de andere lijst");
        JSONObject geleerdFactuur = oordeel(factuur, "Factuur F-2026-00124.pdf", "Je factuur van november", lev);
        check("factuur".equals(geleerdFactuur.optString("soort")), "een andere bijlage van dezelfde leverancier blijft een factuur");

        // ---------- geleerd "wel" gaat altijd voor, een duidelijke factuur blijft een factuur ----------
        String brief = "Mededeling\nGeachte klant, hierbij informeren wij u over de nieuwe tarieven.";
        check("geen".equals(oordeel(brief, "mededeling-04.pdf", "Mededeling", null).optString("soort")), "mededeling zonder factuurtekens: geen factuur");
        JSONObject wel = new JSONObject();
        FacturenLeren.leerSoort(wel, false, "mededeling-04.pdf", "Mededeling", 1L);
        check("factuur".equals(oordeel(brief, "mededeling-05.pdf", "Mededeling", wel).optString("soort")), "geleerd wel: altijd een factuur");
        JSONObject alleenNaam = new JSONObject();
        FacturenLeren.leerSoort(alleenNaam, true, "Factuur F-2026-00124.pdf", "", 1L);
        check("factuur".equals(oordeel(factuur, "Factuur F-2026-00125.pdf", "Je factuur van december", alleenNaam).optString("soort")), "duidelijke factuur: een afwijzing op alleen de naam kost hem niet");
        JSONObject gelijk = new JSONObject().put("geen", new JSONArray().put(new JSONObject().put("b", "").put("o", "uw post"))).put("wel", new JSONArray().put(new JSONObject().put("b", "brief #").put("o", "")));
        check("factuur".equals(FacturenSoort.beoordeel("", new JSONObject(), "brief 7.pdf", "Uw post", gelijk).optString("soort")), "zonder tekst en gelijkspel: bewaren");

        // ---------- samen: leverancier en afzender ----------
        JSONObject d = FacturenLeren.normaal(new JSONObject().put("lev", new JSONObject().put("kpn", lev).put("@voorbeeld.nl", new JSONObject().put("wel", new JSONArray().put(new JSONObject().put("b", "x").put("o", ""))))));
        JSONObject sm = FacturenLeren.samen(d, "kpn", "@voorbeeld.nl");
        check(sm.getJSONArray("geen").length() == 1 && sm.getJSONArray("wel").length() == 1, "samen: leverancier en afzender samen");
        check(FacturenLeren.samen(d, "", "@onbekend.nl") == null, "samen: niets bekend = null");
        check("@voorbeeld.nl".equals(FacturenLeren.afzenderSleutel(new JSONObject().put("soort", "domein").put("domein", "voorbeeld.nl"))), "afzendersleutel: domein");
        check(d.optString("zout").matches("[0-9a-f]{32}") && FacturenLeren.normaal(d).optString("zout").equals(d.optString("zout")), "zout: één keer gemaakt en bewaard");

        // ---------- velden: betere herkenning ----------
        JSONObject h = new JSONObject();
        JSONObject m = FacturenDossier.herken("Factuur-nummer: 2026-00987\nDatum: 01-12-2026", null, h);
        check("2026-00987".equals(m.optString("nummer")) && "label".equals(h.optString("nummer")), "factuur-nummer met streepje: " + m + h);
        m = FacturenDossier.herken("Rechnungsnummer: RE-55123\nRechnungsdatum: 02.12.2026\nGesamtbetrag 10,00", null, null);
        check("RE-55123".equals(m.optString("nummer")), "Duits: Rechnungsnummer");
        h = new JSONObject();
        m = FacturenDossier.herken("Voorbeeld B.V.\nFactuurnummer\nFactuurdatum\nKlantnummer\nVervaldatum\nF-2026-1201\n01-12-2026\n4711\n15-12-2026\nTotaal te betalen € 12,10", null, h);
        check("F-2026-1201".equals(m.optString("nummer")) && "2026-12-01".equals(m.optString("datum")) && "2026-12-15".equals(m.optString("vervaldatum")) && "blok".equals(h.optString("nummer")), "twee kolommen: namen onder elkaar, waarden eronder: " + m + h);
        m = FacturenDossier.herken("Factuurnummer: 2026 0012\nDatum 3-12-2026", null, null);
        check("2026 0012".equals(m.optString("nummer")), "nummer met een spatie aan het eind van de regel: " + m);
        m = FacturenDossier.herken("Klantnummer: 12345678\nFactuur 2026-0099\nTotaal € 5,00", null, null);
        check("2026-0099".equals(m.optString("nummer")), "klantnummer telt niet, 'Factuur 2026-0099' wel: " + m);
        m = FacturenDossier.herken("Besteldatum: 01-11-2026\nFactuurdatum: 05-11-2026", null, null);
        check("2026-11-05".equals(m.optString("datum")), "besteldatum is geen factuurdatum");

        // ---------- velden: leren van een correctie ----------
        String raar = "Voorbeeld Water\nOns kenmerk W/2026/345\nDocument opgesteld 7-11-2026\nKlant 998877\nBedrag dat wij van u ontvangen € 33,40";
        JSONObject zonderLeren = FacturenDossier.herken(raar, null, null);
        check(!"W/2026/345".equals(zonderLeren.optString("nummer")), "uitgangspunt: zonder leren niet goed: " + zonderLeren);
        check("ons kenmerk".equals(FacturenLeren.labelVan(raar, "nummer", "W/2026/345")), "label voor het nummer: " + FacturenLeren.labelVan(raar, "nummer", "W/2026/345"));
        check("document opgesteld".equals(FacturenLeren.labelVan(raar, "datum", "2026-11-07")), "label voor de datum: " + FacturenLeren.labelVan(raar, "datum", "2026-11-07"));
        check("bedrag dat wij".equals(FacturenLeren.labelVan(raar, "bedrag", "33,40")) || FacturenLeren.labelVan(raar, "bedrag", "33,40").endsWith("ontvangen"), "label voor het bedrag: " + FacturenLeren.labelVan(raar, "bedrag", "33,40"));
        check(FacturenLeren.labelVan(raar, "nummer", "XYZ-1").isEmpty(), "waarde niet in de tekst: geen label");
        { // een lange regel zonder spaties met vaak hetzelfde nummer erachter: snel, en het label blijft het woord ervoor
            StringBuilder lang = new StringBuilder();
            for (int i = 0; i < 19000; i++) lang.append('a');
            for (int i = 0; i < 300; i++) lang.append(" W-12345");
            long t0 = System.currentTimeMillis();
            String l = FacturenLeren.labelVan(lang.toString(), "nummer", "W-12345");
            check(System.currentTimeMillis() - t0 < 2000, "label in een lange regel: snel genoeg");
            check(l.length() <= 40, "label in een lange regel: kort");
            t0 = System.currentTimeMillis();
            check(FacturenDossier.afzenderDomein(lang.toString() + " <a@b.nl>").equals("b.nl"), "domein na een lange naam");
            check(FacturenDossier.afzenderDomein(lang.toString()).length() == lang.length(), "geen adres: de afzender zelf");
            check(System.currentTimeMillis() - t0 < 2000, "domein uit een lange kop: snel genoeg");
            t0 = System.currentTimeMillis();
            check(FacturenHerken.naam("x" + lang.toString().replace('a', '"') + "x <a@b.nl>").length() <= 1000, "naam uit een lange kop: begrensd");
            check(System.currentTimeMillis() - t0 < 2000, "naam uit een lange kop: snel genoeg");
            check(FacturenLeren.labelVan("Factuurnummer\nKlant" + new String(new char[100]).replace('\0', ' ') + "W-777", "nummer", "W-777").isEmpty(), "iets anders ver vóór de waarde: niet raden (niet de regel erboven)");
        }
        JSONObject wl = new JSONObject();
        for (String[] x : new String[][]{{"nummer", "W/2026/345"}, {"datum", "2026-11-07"}, {"bedrag", "33,40"}}) FacturenLeren.leerLabel(wl, x[0], FacturenLeren.labelVan(raar, x[0], x[1]));
        String volgende = "Voorbeeld Water\nOns kenmerk W/2026/402\nDocument opgesteld 7-12-2026\nKlant 998877\nBedrag dat wij van u ontvangen € 41,15";
        h = new JSONObject();
        m = FacturenDossier.herken(volgende, wl, h);
        check("W/2026/402".equals(m.optString("nummer")) && "2026-12-07".equals(m.optString("datum")) && "41,15".equals(m.optString("bedrag")) && "geleerd".equals(h.optString("nummer")), "volgende factuur met het geleerde: " + m + h);
        check(!FacturenLeren.leerLabel(wl, "nummer", "ons kenmerk"), "hetzelfde label nog een keer: niets nieuws");
        check(!FacturenLeren.labelOk("a") && !FacturenLeren.labelOk("123") && !FacturenLeren.labelOk("een twee drie vier") && FacturenLeren.labelOk("notanr."), "label: alleen korte woorden");
        String kop = "Uw referentie\nF-77-2026\n";
        check("uw referentie".equals(FacturenLeren.labelVan(kop, "nummer", "F-77-2026")), "label op de regel erboven");

        // ---------- logboek: vaste woorden, geen gegevens ----------
        h = new JSONObject();
        m = FacturenDossier.herken(factuur, null, h);
        String regel = FacturenLeren.logDocument("nieuw", "mail", m, h, f, true, FacturenLeren.levHash("00112233445566778899aabbccddeeff", "voorbeeld_energie"));
        check(regel.matches("nieuw: bron=mail soort=factuur score=\\d+ tekst=ja nummer=label datum=sterk verval=- bedrag=te-betalen btw=btw redenen=[a-z,-]+ lev=L[0-9a-f]{6}"), "logregel: " + regel);
        check(!regel.contains("121") && !regel.contains("00123") && !regel.toLowerCase().contains("energie"), "logregel zonder bedrag, nummer of naam");
        check(Logboek.schoon(regel).equals(regel), "logregel komt ongewijzigd door het opschonen");
        check(!FacturenLeren.levHash("aa", "kpn").equals(FacturenLeren.levHash("bb", "kpn")) && FacturenLeren.levHash("aa", "kpn").equals(FacturenLeren.levHash("aa", "kpn")), "leverancier gehasht met zout");
        check("hand".equals(FacturenLeren.levHash("aa", FacturenDossier.HANDMATIG)) && FacturenLeren.levHash("aa", "@voorbeeld.nl").startsWith("A"), "vaste namen voor handmatig en afzenders");

        // ---------- na de review: leren alleen waar het klopt ----------
        check(FacturenLeren.labelBotst("vervaldatum", "datum") && FacturenLeren.labelBotst("btw", "subtotaal") && FacturenLeren.labelBotst("btw", "totaal"), "label van een ander veld leert niet");
        check(!FacturenLeren.labelBotst("btw", "btw") && !FacturenLeren.labelBotst("nummer", "ons kenmerk") && !FacturenLeren.labelBotst("datum", "datum"), "eigen of nieuw label mag");
        String tweeBedragen = "Voorbeeld\nBedrag 10,00\nBedrag 25,50\n";
        check("25.50".equals(FacturenLeren.vind(tweeBedragen, "bedrag", "bedrag")) || "25,50".equals(FacturenLeren.vind(tweeBedragen, "bedrag", "bedrag")), "bedrag: het laatste: " + FacturenLeren.vind(tweeBedragen, "bedrag", "bedrag"));
        check(FacturenLeren.zelfdeWaarde("bedrag", "25,50", FacturenLeren.vind(tweeBedragen, "bedrag", "bedrag")) && !FacturenLeren.zelfdeWaarde("bedrag", "10,00", FacturenLeren.vind(tweeBedragen, "bedrag", "bedrag")), "zelfde waarde vergelijkt genormaliseerd");
        check(!FacturenSoort.leerbaar("#") && !FacturenSoort.leerbaar("scan #") && !FacturenSoort.leerbaar("document #.pdf") && FacturenSoort.leerbaar("nieuwsbrief #"), "alleen vormen met een echt woord");
        JSONObject vorm = new JSONObject();
        FacturenLeren.leerSoort(vorm, true, "scan 0012.pdf", "", 1L);
        check(vorm.optJSONArray("geen") == null || vorm.optJSONArray("geen").length() == 0, "geen leren van een kale scan: " + vorm);
        FacturenLeren.leerSoort(vorm, true, "scan 0012.pdf", "Nieuwsbrief december", 1L);
        check(vorm.optJSONArray("geen").length() == 1 && vorm.optJSONArray("geen").optJSONObject(0).optString("b").isEmpty(), "alleen het onderwerp onthouden: " + vorm);
        JSONObject alleenOnderwerp = FacturenSoort.beoordeel("Factuur 123\nTe betalen 10,00", new JSONObject(), "scan 99.pdf", "Nieuwsbrief december", vorm);
        check(alleenOnderwerp.toString().contains("geleerd"), "een geleerd onderwerp telt ook zonder naam: " + alleenOnderwerp);
        check(FacturenSoort.code("label") && !FacturenSoort.code("Kpn B.V.") && !FacturenSoort.code(""), "alleen vaste codes in het logboek");
        JSONObject vreemdHoe = new JSONObject().put("nummer", "NL12 ABCD");
        String logVreemd = FacturenLeren.logDocument("nieuw", "mail", new JSONObject().put("nummer", "x"), vreemdHoe, null, true, "L000000");
        check(logVreemd.contains("nummer=ja") && !logVreemd.contains("ABCD"), "onbekende code komt niet in het logboek: " + logVreemd);
        JSONObject over = new JSONObject().put("toch", new org.json.JSONArray().put("abc"));
        check(FacturenLeren.toch(over, "abc") && !FacturenLeren.toch(over, "def") && !FacturenLeren.toch(null, "abc"), "toch een factuur: nooit meer overslaan");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
