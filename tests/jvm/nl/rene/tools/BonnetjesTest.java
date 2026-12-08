package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Bonnetjes: herkennen uit de tekst (verzonnen bonnen), velden controleren, en hoe ze naar de boekhouder gaan. */
public class BonnetjesTest {
    static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }
    static void gelijk(Object a, Object b, String why) { if (a == null ? b != null : !a.equals(b)) throw new AssertionError(why + ": " + a + " ≠ " + b); }

    public static void main(String[] args) throws Exception {
        herkennen();
        velden();
        aanleveren();
        System.out.println("BonnetjesTest: alles goed");
    }

    static void herkennen() throws Exception {
        // Een restaurant: naam bovenaan, btw-tabel met tarief, bedrag en grondslag
        String diner = "*** Brasserie De Kade ***\nWillemskade 12 3016 DK Rotterdam\nTel 010-1234567\n\nDatum: 05-12-2026  Tijd 20:14\nTafel 7\n"
                + "2x Hoofdgerecht        49,00\n1x Fles wijn           32,50\n2x Koffie               6,40\n\nTOTAAL         EUR     87,90\n"
                + "BTW      Bedrag    Over\n9%        3,42     38,00\n21%       8,61     41,00\n\nBetaald PIN       87,90\nMaestro contactloos\n";
        JSONObject h = Bonnetjes.herken(diner);
        gelijk(h.optString("winkel"), "Brasserie De Kade", "naam van het restaurant");
        gelijk(h.optString("datum"), "2026-12-05", "datum");
        gelijk(h.optString("totaal"), "87,90", "totaal");
        gelijk(h.optString("btw9"), "3,42", "btw laag");
        gelijk(h.optString("btw21"), "8,61", "btw hoog");
        gelijk(h.optString("betaalwijze"), "pin", "pin");
        gelijk(h.optString("categorie"), "Zakelijk diner", "categorie uit de bon");

        // Een supermarkt (keten), subtotaal en totaal, btw over het bedrag met btw
        String ah = "Albert Heijn 1234\nWelkom!\nBANANEN 1,99\nKOFFIEBONEN 8,49\nPRINTPAPIER A4 6,99\nSUBTOTAAL 17,47\nBONUS -1,00\nTOTAAL 16,47\n"
                + "BETAALD MET PIN 16,47\nBTW OVER EUR 9%: 10,48 0,87\n21%: 5,99 1,04\n17-11-2026 12:03 KASSA 4\n";
        h = Bonnetjes.herken(ah);
        gelijk(h.optString("winkel"), "Albert Heijn", "keten");
        gelijk(h.optString("totaal"), "16,47", "totaal, niet het subtotaal");
        gelijk(h.optString("btw9"), "0,87", "btw 9% uit het bedrag met btw");
        gelijk(h.optString("btw21"), "1,04", "btw 21%");
        gelijk(h.optString("datum"), "2026-11-17", "datum onderaan");
        gelijk(h.optString("betaalwijze"), "pin", "pin");

        // Contant: het briefje dat je gaf telt niet als totaal; creditcard gaat voor pin
        String kiosk = "Kiosk Station\nKoffie 3,20\nBroodje 5,30\nTe betalen 8,50\nContant 20,00\nWisselgeld 11,50\n";
        h = Bonnetjes.herken(kiosk);
        gelijk(h.optString("totaal"), "8,50", "te betalen");
        gelijk(h.optString("betaalwijze"), "contant", "contant");
        gelijk(h.optString("categorie"), "Lunch en koffie", "categorie van de keten");
        gelijk(Bonnetjes.betaalwijze("betaald met visa **** 1234"), "creditcard", "visa");
        gelijk(Bonnetjes.betaalwijze("maestro pinbetaling"), "pin", "maestro");

        // Tankstation, Engelse schrijfwijze van bedragen, bedrag een regel lager
        String shell = "SHELL Rotterdam A20\nEuro 95 E10  pomp 4\n41,23 liter\nTotaal\n78.90\nBTW 21% 13.69\nVISA\n01/12/26\n";
        h = Bonnetjes.herken(shell);
        gelijk(h.optString("winkel"), "Shell", "tankstation");
        gelijk(h.optString("categorie"), "Brandstof", "brandstof");
        gelijk(h.optString("totaal"), "78,90", "totaal een regel lager");
        gelijk(h.optString("btw21"), "13,69", "btw met een punt");
        gelijk(h.optString("datum"), "2026-12-01", "korte datum");
        gelijk(h.optString("betaalwijze"), "creditcard", "visa");

        // Niets bruikbaars: geen velden verzonnen
        h = Bonnetjes.herken("~~ ## ~~\n\n");
        check(!h.has("totaal") && !h.has("datum") && !h.has("btw21"), "niets verzonnen: " + h);
        check(Bonnetjes.herken(null).length() == 0, "null");
        // Een percentage zonder btw in de buurt (korting) telt niet als btw
        h = Bonnetjes.herken("Winkel X\n10% korting 2,00\nTotaal 18,00\n");
        check(!h.has("btw21") && !h.has("btw9"), "korting is geen btw");
        // Lineair genoeg op een lange tekst
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < 2000; i++) lang.append("ARTIKEL ").append(i).append(" 1,99 21% btw\n");
        long t = System.nanoTime(); Bonnetjes.herken(lang.toString()); check(System.nanoTime() - t < 3_000_000_000L, "snel genoeg");
    }

    static void velden() throws Exception {
        JSONObject v = Bonnetjes.velden(new JSONObject().put("winkel", " Brasserie De Kade ").put("datum", "2026-12-05").put("totaal", "87.90")
                .put("btw21", "8,61").put("btw9", "3,42").put("betaalwijze", "pin").put("categorie", "Zakelijk diner"));
        gelijk(v.optString("winkel"), "Brasserie De Kade", "winkel getrimd");
        gelijk(v.optString("totaal"), "87,90", "bedrag als 87,90");
        JSONObject m = Bonnetjes.meta(v);
        gelijk(m.optString("bedrag"), "87,90", "bedrag in de meta");
        gelijk(m.optString("btw"), "12,03", "btw is de som per tarief");
        gelijk(m.optString("betaald"), "2026-12-05", "betaald op de dag van de bon");
        gelijk(m.optString("bron"), "zelf", "door Rene gecontroleerd");
        String[][] fout = {{"winkel", ""}, {"datum", "5-12-2026"}, {"totaal", "veel"}, {"btw21", "abc"}, {"betaalwijze", "bitcoin"}, {"btw21", "100,00"}};
        for (String[] f : fout) {
            JSONObject in = new JSONObject(v.toString()).put(f[0], f[1]);
            boolean mis = false;
            try { Bonnetjes.velden(in); } catch (Exception e) { mis = true; }
            check(mis, "geweigerd: " + f[0] + "=" + f[1]);
        }
    }

    static void aanleveren() throws Exception {
        JSONObject bon = new JSONObject().put("sha", "b1").put("leverancier", Bonnetjes.BON).put("leverancierNaam", "Brasserie De Kade").put("opgehaald", 2000L)
                .put("meta", new JSONObject().put("datum", "2020-01-05").put("bedrag", "87,90").put("btw21", "8,61").put("btw9", "3,42").put("betaalwijze", "pin").put("categorie", "Zakelijk diner"));
        JSONObject fact = new JSONObject().put("sha", "f1").put("leverancier", "kpn").put("leverancierNaam", "KPN").put("opgehaald", 2000L).put("naam", "kpn.pdf")
                .put("meta", new JSONObject().put("datum", "2026-12-01").put("bedrag", "30,00"));
        // Alleen KPN aangevinkt: het bonnetje gaat toch (de keuze bonnen telt), ook met een oude datum op de bon
        JSONObject ontv = new JSONObject().put("id", "boek").put("naam", "Boekhouder").put("vanaf", 1000L).put("leveranciers", new JSONArray().put("kpn"));
        check(FacturenAanlever.open(ontv, bon), "bonnetje open (standaard direct)");
        check(FacturenAanlever.open(ontv, fact), "factuur open");
        ontv.put("bonnen", "nee");
        check(!FacturenAanlever.open(ontv, bon), "bonnen nee");
        ontv.put("bonnen", "direct");
        bon.put("verzonden", new JSONObject().put("boek", new JSONObject().put("ok", true)));
        check(!FacturenAanlever.open(ontv, bon), "al verstuurd");
        bon.put("verzonden", new JSONObject());
        check(!FacturenAanlever.open(new JSONObject(ontv.toString()).put("vanaf", 5000L), bon), "van vóór de ontvanger");

        // Direct: meteen (niet na een recente fout), niet bij schema of een uitgezette ontvanger
        JSONObject t = new JSONObject();
        check(FacturenAanlever.bonDirect(ontv, t, true, 10_000_000L), "direct");
        check(!FacturenAanlever.bonDirect(ontv, t, false, 10_000_000L), "niets open");
        check(!FacturenAanlever.bonDirect(new JSONObject(ontv.toString()).put("bonnen", "schema"), t, true, 10_000_000L), "met de planning mee");
        check(!FacturenAanlever.bonDirect(new JSONObject(ontv.toString()).put("actief", false), t, true, 10_000_000L), "uit");
        check(!FacturenAanlever.bonDirect(new JSONObject(ontv.toString()).put("schema", "uit"), t, true, 10_000_000L), "ontvanger alleen met de hand: niet vanzelf");
        check(FacturenAanlever.bonDirect(ontv, new JSONObject().put("lastTry", 9_000_000L).put("ok", false), true, 10_000_000L), "een mislukte factuurzending houdt bonnetjes niet tegen");
        JSONObject mis = new JSONObject().put("bonTry", 9_000_000L).put("bonOk", false);
        check(!FacturenAanlever.bonDirect(ontv, mis, true, 10_000_000L), "net mislukt: wachten");
        check(FacturenAanlever.bonDirect(ontv, mis, true, 9_000_000L + 3 * 3_600_000L + 1), "na de wachttijd opnieuw");

        // Instellingen: standaard direct, alleen bekende keuzes
        JSONObject in = new JSONObject().put("naam", "Boekhouder").put("aan", "boek@example.nl").put("via", "smtp");
        gelijk(FacturenAanlever.normaal(in).optString("bonnen"), "direct", "standaard direct");
        gelijk(FacturenAanlever.normaal(new JSONObject(in.toString()).put("bonnen", "schema")).optString("bonnen"), "schema", "schema");
        boolean fout = false;
        try { FacturenAanlever.normaal(new JSONObject(in.toString()).put("bonnen", "soms")); } catch (Exception e) { fout = true; }
        check(fout, "onbekende keuze geweigerd");

        // De mail: één regel per bonnetje met btw, betaalwijze en categorie; onderwerp en aantal kloppen
        List<JSONObject> l = new ArrayList<>(Arrays.asList(bon));
        String regels = FacturenAanlever.regels(l);
        check(regels.contains("Bon Brasserie De Kade") && regels.contains("87,90") && regels.contains("21% € 8,61") && regels.contains("9% € 3,42") && regels.contains("pin") && regels.contains("Zakelijk diner"), regels);
        java.util.TimeZone tz = java.util.TimeZone.getTimeZone("Europe/Amsterdam");
        gelijk(FacturenAanlever.vul("Facturen {periode}", ontv, l, 0, tz), "Bonnetje januari 2020", "onderwerp bij alleen een bonnetje");
        gelijk(FacturenAanlever.vul("{aantal}", ontv, l, 0, tz), "1 bonnetje", "aantal");
        l.add(fact);
        gelijk(FacturenAanlever.vul("{aantal}", ontv, l, 0, tz), "1 factuur en 1 bonnetje", "samen");
        check(FacturenAanlever.vul("Facturen {periode}", ontv, l, 0, tz).startsWith("Facturen "), "gewoon onderwerp met een factuur erbij");
        check(Bonnetjes.isBon(bon) && !Bonnetjes.isBon(fact), "isBon");
        check(new HashSet<>(Arrays.asList(FacturenAanlever.BONNEN)).equals(new HashSet<>(Arrays.asList("direct", "schema", "nee"))), "keuzes");
    }
}
