package nl.rene.tools;

import nl.rene.kern.Melding;
import nl.rene.kern.MeldingIssue;

import org.json.JSONArray;
import org.json.JSONObject;

/** Probleem melden: de tekst bevat alleen kenmerken (geen namen, adressen, domeinen, nummers), en Facturen laat zien wat er niet klopt. */
public class MeldingTest {
    static void check(boolean ok, String m) { if (!ok) throw new AssertionError(m); System.out.println("✓ " + m); }

    static JSONObject km(String adres, String naam, String... iban) throws Exception {
        String domein = adres.substring(adres.indexOf('@') + 1);
        JSONArray i = new JSONArray(); for (String x : iban) i.put(x);
        return new JSONObject().put("adres", adres).put("domein", domein).put("naam", naam).put("soort", "domein").put("btw", new JSONArray()).put("kvk", new JSONArray()).put("iban", i);
    }

    static JSONObject factuur(String sha, String lev, String maand, JSONObject km, String mailId) throws Exception {
        return new JSONObject().put("sha", sha).put("leverancier", lev).put("leverancierNaam", "Energie Jansen").put("opgehaald", 1000)
                .put("bron", new JSONObject().put("soort", "mail").put("mailId", mailId).put("afzender", "Jansen <" + km.optString("adres") + ">"))
                .put("via", "gmail").put("kenmerken", km).put("meta", new JSONObject().put("datum", maand + "-03").put("bedrag", "12,50").put("nummer", "F2026-001"));
    }

    public static void main(String[] a) throws Exception {
        nl.rene.kern.Updater.app(App.updateGegevens()); nl.rene.kern.Kern.omgeving(new KernOmgeving()); // zoals App.onCreate
        // ---- code en pad ----
        String code = Melding.nieuweCode();
        check(Melding.codeOk(code) && !Melding.codeOk("M-12") && !Melding.codeOk("../x") && !Melding.codeOk(null), "code M-XXXXX (" + code + ")");
        String pad = Melding.pad(1_800_000_000_000L, "ab12cd34", code);
        check(pad.matches("melding/2027-01-15T080000Z-ab12cd34-M-[A-Z0-9]{5}\\.txt") && pad.matches("(?:diagnose|logboek|verbinding|melding)/[A-Za-z0-9T_-]{1,120}\\.txt"), "pad in de map melding, door Statistiek.zet toegestaan (" + pad + ")");

        // ---- wat Rene schrijft wordt opgeschoond ----
        String o = Melding.omschrijving("Facturen van jansen@energie-jansen.nl staan bij KPN, IBAN NL91ABNA0417164300, bel 0612345678");
        check(!o.contains("jansen@") && !o.contains("NL91ABNA0417164300") && !o.contains("0612345678") && o.contains("staan bij"), "omschrijving zonder e-mail, IBAN en telefoon (" + o + ")");
        check(Melding.id("Fac<b>Stuk</b>/../x").equals("facbstukbx") && Melding.id(null).isEmpty(), "scherm- en tabnamen alleen letters en cijfers");

        // ---- de hele tekst ----
        JSONObject in = new JSONObject().put("tekst", "Factuur staat bij de verkeerde leverancier").put("tool", "facturen").put("scherm", "facstuk")
                .put("spoor", new JSONArray().put("home").put("facturen").put("facdos").put("facstuk")).put("tabs", new JSONArray().put("fd-tabs=facturen").put("x=<script>"));
        String tekst = Melding.tekst(code, in, 1_800_000_000_000L, "OPPO X · Android 16", "", "Gaat over: factuur Fabc123\n");
        check(tekst.startsWith("Melding " + code) && tekst.contains("Scherm: facstuk") && tekst.contains("home → facturen → facdos → facstuk")
                && tekst.contains("fd-tabs=facturen") && tekst.contains("x=script") && !tekst.contains("<script>") && tekst.contains("Gaat over: factuur Fabc123"), "kop, scherm, weg ernaartoe, tabbladen en de gegevens van de tool");
        check(tekst.contains("Soort: probleem") && tekst.contains("Wat er misgaat (Rene):"), "zonder soort: een probleem");
        String idee = Melding.tekst(code, new JSONObject(in.toString()).put("soort", "uitbreiding"), 1_800_000_000_000L, "x", "", "");
        check(idee.contains("Soort: uitbreiding") && idee.contains("Wat erbij moet (Rene):") && !idee.contains("Wat er misgaat"), "uitbreiding met een eigen kop");
        // ---- issue: titel, inhoud zonder de gegevens van de tool en het logboek, stand uit de labels ----
        check(MeldingIssue.titel("uitbreiding", "Ook facturen uit Outlook").equals("[Uitbreiding] Ook facturen uit Outlook"), "titel met soort");
        String ib = MeldingIssue.body(code, idee + "\n== Foutlogboek ==\nregel\n", "melding/x-" + code + ".txt");
        check(ib.contains("Wat erbij moet") && !ib.contains("== Foutlogboek") && ib.contains("melding/x-" + code + ".txt"), "issue zonder logboek, met verwijzing naar het bestand");
        JSONObject st = MeldingIssue.standen("[{\"number\":3,\"state\":\"closed\",\"labels\":[{\"name\":\"klaar\"},{\"name\":\"versie-1.350\"}]},"
                + "{\"number\":4,\"state\":\"open\",\"labels\":[{\"name\":\"bezig\"}]},{\"number\":5,\"state\":\"open\",\"labels\":[]},{\"number\":6,\"pull_request\":{}}]");
        check(st.getJSONObject("3").optString("stand").equals("klaar") && st.getJSONObject("3").optString("versie").equals("1.350")
                && st.getJSONObject("4").optString("stand").equals("bezig") && st.getJSONObject("5").optString("stand").equals("wacht") && !st.has("6"), "stand uit de labels " + st);
        check(Melding.soort("idee").equals("idee") && Melding.soort("<x>").equals("probleem") && Melding.soort(null).equals("probleem"), "onbekende soort = probleem");

        // ---- foutlogboek: alleen de laatste uren, opgeschoond ----
        String log = "2026-12-01 10:00:00 [FACTUREN] v1.300 (1300)\noud\n\n2026-12-10 09:00:00 [FACTUREN] v1.341 (1341)\nfout bij jansen@x.nl\n\n2026-12-11 08:00:00 [CRASH] v1.341 (1341)\nboem\n\n";
        String l = Melding.logVanaf(log, "2026-12-09 08:00:00");
        check(!l.contains("oud") && l.contains("boem") && l.contains("fout bij") && !l.contains("jansen@x.nl"), "logboek vanaf het moment, opgeschoond (" + l.replace('\n', '|') + ")");

        // ---- Facturen: A bij B ----
        JSONArray levs = new JSONArray()
                .put(new JSONObject().put("id", "levA").put("naam", "Energie Jansen").put("soort", "uitmail").put("herken", new JSONObject().put("domeinen", new JSONArray().put("energie-jansen.nl"))))
                .put(new JSONObject().put("id", "levB").put("naam", "Kapper Pietersen").put("soort", "uitmail").put("herken", new JSONObject().put("domeinen", new JSONArray().put("kapper-pietersen.nl"))))
                .put(new JSONObject().put("id", "levC").put("naam", "NL91ABNA0417164300").put("soort", "uitmail"));
        JSONObject items = new JSONObject()
                .put("s1", factuur("s1", "levA", "2026-11", km("factuur@energie-jansen.nl", "Energie Jansen"), "m1"))
                .put("s2", factuur("s2", "levB", "2026-11", km("info@kapper-pietersen.nl", "Kapper Pietersen"), "m2"))
                .put("s3", factuur("s3", "levB", "2026-12", km("factuur@energie-jansen.nl", "Energie Jansen", "NL91ABNA0417164300"), "m3"))
                .put("s4", factuur("s4", "levA", "2026-12", km("factuur@energie-jansen.nl", "Energie Jansen"), "m3"));
        FacturenHerken.Kennis k = FacturenHerken.kennis(null, null, items);
        String zout = "testzout";
        String f = FacturenMelding.bouw(levs, items, k, zout, "factuur", "s3");
        String lb = FacturenLeren.levHash(zout, "levB"), la = FacturenLeren.levHash(zout, "levA"), fs3 = FacturenMelding.k(zout, "F", "s3");
        check(f.contains("Gaat over: factuur " + fs3 + " bij leverancier " + lb), "gaat over de gekozen factuur, met het kenmerk van zijn leverancier");
        check(f.contains("Leverancier " + lb + " heeft facturen van 2 verschillende afzenders"), "opvallend: leverancier B heeft facturen van twee afzenders");
        check(f.contains("Factuur " + fs3 + " bij " + lb + ": de afzender spreekt"), "opvallend: de afzender van de factuur spreekt leverancier B tegen");
        check(f.contains("staat bij " + lb + ", de herkenning kiest nu " + la + " (domein)"), "opvallend: de herkenning kiest nu leverancier A");
        check(f.contains("Mail " + FacturenMelding.k(zout, "M", "m3") + " heeft facturen bij "), "opvallend: één mail met facturen bij twee leveranciers");
        check(f.contains(FacturenLeren.levHash(zout, "levC") + " soort=uitmail facturen=0 naam=nummer"), "een leverancier met een nummer als naam valt op (zonder het nummer)");
        String d1 = FacturenMelding.k(zout, "D", "energie-jansen.nl"), d2 = FacturenMelding.k(zout, "D", "ENERGIE-JANSEN.NL ");
        check(d1.equals(d2) && d1.matches("D[0-9a-f]{6}") && !d1.equals(FacturenMelding.k("ander", "D", "energie-jansen.nl")), "zelfde waarde = zelfde kenmerk; met een ander zout een ander kenmerk");
        for (String geheim : new String[]{"Jansen", "jansen", "Pietersen", "energie", "kapper", "NL91", "0417164300", "12,50", "F2026", "s1", "s3", "m3", "levA", "levB", "@"})
            check(!f.contains(geheim), "niets leesbaars in de melding: " + geheim);
        String zonder = FacturenMelding.bouw(levs, items, k, zout, "", "");
        check(zonder.contains("Nieuwste facturen:") && !zonder.contains("Gaat over"), "zonder item: de nieuwste facturen");
        check(zonder.contains("Mogelijk dubbel") && zonder.contains("Leverancier " + la + ", zelfde nummer " + FacturenMelding.k(zout, "R", "f2026-001") + ", 2 regels"), "mogelijk dubbel: zelfde nummer in twee regels, als kenmerk");
        int mailRegels = zonder.split("Mail " + FacturenMelding.k(zout, "M", "m3") + " heeft", -1).length - 1;
        check(mailRegels == 1, "dezelfde opvallende regel één keer (" + mailRegels + ")");
        check(FacturenDossier.afzenderDomein("KPN Zakelijk <NoReply@KPN.nl>").equals("kpn.nl") && FacturenDossier.afzenderDomein("factuur@x.nl").equals("x.nl") && FacturenDossier.afzenderDomein("K").equals("k"), "domein van de afzender");
        check(FacturenMelding.bouw(null, null, null, zout, "leverancier", "weg").contains("(bestaat niet meer)"), "leeg dossier en een verdwenen leverancier geven geen fout");

        // ---- ID-kopie: alleen plekken, vaste namen en tellingen (IdKopieMelding) ----
        JSONObject pg = new JSONObject().put("turn", 5).put("rechtop", "vanzelf").put("soort", "paspoort").put("zijde", "front").put("herken", "klaar").put("checked", false)
                .put("gelezen", true).put("gelezenSoort", "Jan Jansen").put("draai", 1)
                .put("tel", new JSONObject().put("woorden", 24).put("strookregels", 2).put("geheim", "NL91ABNA0417164300").put("ms", "1800"))
                .put("doc", new JSONArray().put(0.0213456).put(0.1).put(0.9).put(0.7))
                .put("pagina", new JSONObject().put("rect", new JSONArray().put(0).put(0.5).put(1).put(0.5)).put("soort", "idkaart"))
                .put("herkend", new JSONArray().put(new JSONObject().put("veld", "bsn").put("rect", new JSONArray().put(0.4).put(0.6).put(0.2).put(0.06))))
                .put("velden", new JSONArray()
                        .put(new JSONObject().put("veld", "strook").put("bron", "herkend").put("aan", true).put("zelf", true).put("rect", new JSONArray().put(0).put(0.8).put(1).put(0.2)))
                        .put(new JSONObject().put("veld", "123456782").put("bron", "<script>").put("aan", false).put("rect", new JSONArray().put("Jan").put(0).put(1).put(1)))
                        .put(new JSONObject().put("veld", "pasfoto").put("bron", "geschat").put("aan", true).put("rect", new JSONArray().put(1e9).put(-5).put(0.5).put(0.3))))
                .put("eigen", new JSONArray().put(new JSONArray().put(0.1).put(0.2).put(0.3).put(0.4)).put("Jan Jansen"));
        JSONObject idk = new JSONObject().put("open", 0).put("voorReis", true).put("uitStam", false).put("paginas", new JSONArray().put(pg));
        String idt = Melding.gegevens(null, new JSONObject().put("scherm", "idcopy").put("tool", "pdf").put("schermGegevens", idk));
        check(idt.startsWith("ID-kopie: plekken") && idt.contains("Pagina 1: gedraaid 1 kwartslag, rechtop vanzelf, soort paspoort, zijde front, herkennen klaar")
                && idt.contains("veld strook (herkend, aan, verschoven): 0.000 0.800 1.000 0.200") && idt.contains("herkend door de app: bsn 0.400 0.600 0.200 0.060")
                && idt.contains("document gevonden: 0.021 0.100 0.900 0.700") && idt.contains("pagina uit de strook: 0.000 0.500 1.000 0.500 (idkaart)")
                && idt.contains("eigen vlak: 0.100 0.200 0.300 0.400") && idt.contains("tellingen: woorden 24, strookregels 2") && idt.contains("voor een reisverzoek: ja"), "ID-kopie: plekken, vaste namen en tellingen (" + idt + ")");
        check(!idt.contains("Jan") && !idt.contains("123456782") && !idt.contains("script") && !idt.contains("NL91") && !idt.contains("geheim") && !idt.contains("1800")
                && idt.contains("veld - (-, uit): -") && idt.contains("soort volgens de app -") && idt.contains("eigen vlak: -") && idt.contains("veld pasfoto (geschat, aan): 2.000 -1.000 0.500 0.300"),
                "ID-kopie: onbekende namen, tekst en vreemde getallen vallen weg");
        check(Melding.gegevens(null, new JSONObject().put("scherm", "pdf").put("tool", "pdf").put("schermGegevens", idk)).isEmpty()
                && IdKopieMelding.voor(null).isEmpty() && IdKopieMelding.voor(new JSONObject()).isEmpty(), "ID-kopie alleen vanaf het scherm ID-kopie, en leeg zonder pagina's");
        java.util.List<IdVelden.Woord> ww = new java.util.ArrayList<>();
        ww.add(new IdVelden.Woord("Burgerservicenummer", .1, .5, .4, .52, 1)); ww.add(new IdVelden.Woord("123456782", .45, .5, .6, .52, 1));
        ww.add(new IdVelden.Woord("P<NLDJANSEN<<JAN<<<<<<<<<<<<<<<<<<<<<<<<<<<", 0, .85, 1, .88, 2));
        int[] tl = IdVelden.tel(ww);
        check(tl.length == 7 && tl[0] == 3 && tl[1] == 2 && tl[2] == 1 && tl[3] == 43 && tl[4] == 1 && tl[5] == 1 && tl[6] == 20, "IdVelden.tel geeft alleen tellingen " + java.util.Arrays.toString(tl));
    }
}
