package nl.rene.tools;

import nl.rene.kern.Melding;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bonnetjes (kassabonnen van een diner, een losse aankoop): een foto of een bestand wordt een PDF in het facturendossier
 * (versleuteld in de documentenkluis, map Facturen/Bonnetjes), met winkel, datum, totaal, btw per tarief, betaalwijze en
 * categorie. De tekst komt uit de tekstherkenning op de telefoon (RijbewijsOcr, niets naar buiten); herken() maakt er een
 * voorstel van, dat Rene controleert. Daarna gaat hij (als de ontvanger dat wil: bonnen "direct") meteen naar de boekhouder.
 * Het zuivere deel (herkennen, velden controleren) is zonder Android te testen (BonnetjesTest).
 */
final class Bonnetjes {
    /** Een melding voor Rene in vaste woorden (alleen die komen op het scherm; andere fouten worden een vaste tekst). */
    static final class Melding extends Exception { Melding(String m) { super(m); } }

    private Bonnetjes() { }

    /** Leverancier-id van alle bonnetjes in het dossier (de winkel staat in leverancierNaam). */
    static final String BON = "bonnetjes";
    /** Map in de documentenkluis (onder Facturen). */
    static final String MAP = "Bonnetjes";
    /** Hooguit zoveel bestanden in één keer importeren, en zo groot per bestand. */
    static final int MAX_IMPORT = 40, MAX_BESTAND = 30 * 1024 * 1024;
    /** Betaalwijzen (de sleutel gaat in het dossier, de naam in de mail en de CSV). */
    static final String[][] BETAALWIJZE = {{"pin", "Pin"}, {"contant", "Contant"}, {"creditcard", "Creditcard"}, {"ideal", "iDEAL"}, {"anders", "Anders"}};

    static boolean isBon(JSONObject stuk) { return stuk != null && BON.equals(stuk.optString("leverancier")); }

    static String betaalNaam(String k) {
        for (String[] b : BETAALWIJZE) if (b[0].equals(k)) return b[1];
        return k == null ? "" : k;
    }

    // ================= de pagina's van de bon die nu gemaakt wordt (alleen in het geheugen) =================

    private static final List<KluisScan.Pagina> PAGINAS = new ArrayList<>();
    static final int MAX_PAGINAS = 8;

    static void wis() { synchronized (PAGINAS) { PAGINAS.clear(); } }
    static int aantal() { synchronized (PAGINAS) { return PAGINAS.size(); } }

    /** Een gescande pagina (JPEG) erbij; "" als het lukte, anders de reden (Nederlands). */
    static String voegToe(byte[] jpeg) {
        KluisScan.Pagina p = KluisScan.pagina(jpeg);
        if (p == null) return Taal.T("Deze foto is niet te lezen");
        synchronized (PAGINAS) {
            if (PAGINAS.size() >= MAX_PAGINAS) return Taal.T("Te veel foto's voor één bonnetje");
            PAGINAS.add(p);
        }
        return "";
    }

    static List<KluisScan.Pagina> paginas() { synchronized (PAGINAS) { return new ArrayList<>(PAGINAS); } }

    // ================= geïmporteerde bestanden (in de cache, tot ze bewaard of weggegooid zijn) =================

    static File werkMap(Context c) { File d = new File(c.getCacheDir(), "bonnetjes-werk"); d.mkdirs(); return d; }

    /** Het bestand bij een token (alleen letters en cijfers: nooit een pad), of null. */
    static File werkBestand(Context c, String token) {
        if (token == null || !token.matches("[a-z0-9]{8,40}")) return null;
        File[] fs = werkMap(c).listFiles();
        if (fs != null) for (File f : fs) if (f.getName().startsWith(token + ".")) return f;
        return null;
    }

    static void ruimOp(Context c) { try { File[] fs = werkMap(c).listFiles(); if (fs != null) for (File f : fs) f.delete(); } catch (Throwable ignored) { } wis(); }

    // ================= velden controleren (zonder Android) =================

    /** De velden zoals Rene ze bewaart, gecontroleerd: {winkel, datum, totaal, btw21, btw9, btw0, betaalwijze, categorie, notitie}. */
    static JSONObject velden(JSONObject in) throws Exception {
        JSONObject o = new JSONObject();
        String winkel = in.optString("winkel", "").trim();
        if (winkel.isEmpty()) throw new Melding(Taal.T("Vul de winkel of het restaurant in"));
        if (winkel.length() > 80) throw new Melding(Taal.T("De naam van de winkel is te lang"));
        for (char ch : winkel.toCharArray()) if (Character.isISOControl(ch)) throw new Melding(Taal.T("De naam van de winkel bevat ongeldige tekens"));
        o.put("winkel", winkel);
        String d = in.optString("datum", "").trim();
        if (!d.matches("(19|20|21)\\d{2}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])")) throw new Melding(Taal.T("Vul de datum van het bonnetje in"));
        o.put("datum", d);
        String tot = FacturenDossier.bedrag(in.optString("totaal", ""));
        if (tot == null) throw new Melding(Taal.T("Vul het totaalbedrag in, bijv. 12,50"));
        o.put("totaal", tot);
        double som = 0;
        for (String k : new String[]{"btw21", "btw9", "btw0"}) {
            String v = in.optString(k, "").trim();
            if (v.isEmpty()) { o.put(k, ""); continue; }
            String b = FacturenDossier.bedrag(v);
            if (b == null) throw new Melding(Taal.T("Btw als 1,23"));
            o.put(k, b);
            som += getal(b);
        }
        if (Math.abs(som) > Math.abs(getal(tot)) + 0.005) throw new Melding(Taal.T("De btw is hoger dan het totaal"));
        String bw = in.optString("betaalwijze", "");
        boolean ok = bw.isEmpty();
        for (String[] b : BETAALWIJZE) if (b[0].equals(bw)) ok = true;
        if (!ok) throw new Melding(Taal.T("Kies hoe je betaald hebt"));
        o.put("betaalwijze", bw);
        String cat = in.optString("categorie", "").trim(), not = in.optString("notitie", "").trim();
        if (cat.length() > 80) throw new Melding(Taal.T("De categorie is te lang"));
        if (not.length() > 1000) throw new Melding(Taal.T("De notitie is te lang"));
        o.put("categorie", cat).put("notitie", not);
        return o;
    }

    /** "12,34" → 12.34 (0 als het niet lukt). */
    static double getal(String nl) {
        try { return Double.parseDouble(nl.replace(".", "").replace(',', '.')); } catch (Exception e) { return 0; }
    }

    static String nl(double v) { return String.format(Locale.ROOT, "%.2f", v).replace('.', ','); }

    /** De meta voor het dossier (zelfde velden als een factuur, plus btw per tarief en de betaalwijze). */
    static JSONObject meta(JSONObject v) throws Exception {
        double btw = 0; boolean iets = false;
        for (String k : new String[]{"btw21", "btw9", "btw0"}) if (!v.optString(k).isEmpty()) { btw += getal(v.optString(k)); iets = true; }
        return new JSONObject().put("nummer", "").put("datum", v.optString("datum")).put("bedrag", v.optString("totaal"))
                .put("btw", iets ? nl(btw) : "").put("btw21", v.optString("btw21")).put("btw9", v.optString("btw9")).put("btw0", v.optString("btw0"))
                .put("betaalwijze", v.optString("betaalwijze")).put("categorie", v.optString("categorie")).put("notitie", v.optString("notitie"))
                .put("vervaldatum", "").put("betaald", v.optString("betaalwijze").isEmpty() ? "" : v.optString("datum")).put("bron", "zelf");
    }

    // ================= herkennen (zonder Android: getest in BonnetjesTest) =================

    /** Bekende winkels en ketens, met de categorie die er meestal bij hoort ("" = geen voorstel). Volgorde: langste eerst. */
    static final String[][] KETENS = {
            {"albert heijn", "Albert Heijn", ""}, {"jumbo", "Jumbo", ""}, {"lidl", "Lidl", ""}, {"aldi", "Aldi", ""}, {"plus", "PLUS", ""},
            {"dirk van den broek", "Dirk", ""}, {"dekamarkt", "DekaMarkt", ""}, {"vomar", "Vomar", ""}, {"hoogvliet", "Hoogvliet", ""}, {"spar", "Spar", ""},
            {"coop", "Coop", ""}, {"hema", "HEMA", ""}, {"action", "Action", ""}, {"kruidvat", "Kruidvat", ""}, {"etos", "Etos", ""},
            {"blokker", "Blokker", ""}, {"xenos", "Xenos", ""}, {"ikea", "IKEA", ""},
            {"bruna", "Bruna", "Kantoorartikelen"}, {"staples", "Staples", "Kantoorartikelen"}, {"office centre", "Office Centre", "Kantoorartikelen"}, {"primera", "Primera", ""},
            {"mediamarkt", "MediaMarkt", "Computer en elektronica"}, {"media markt", "MediaMarkt", "Computer en elektronica"}, {"coolblue", "Coolblue", "Computer en elektronica"},
            {"gamma", "GAMMA", "Gereedschap en materiaal"}, {"praxis", "Praxis", "Gereedschap en materiaal"}, {"karwei", "Karwei", "Gereedschap en materiaal"}, {"hornbach", "Hornbach", "Gereedschap en materiaal"},
            {"shell", "Shell", "Brandstof"}, {"esso", "Esso", "Brandstof"}, {"totalenergies", "TotalEnergies", "Brandstof"}, {"tango", "Tango", "Brandstof"}, {"tinq", "TinQ", "Brandstof"},
            {"texaco", "Texaco", "Brandstof"}, {"avia", "Avia", "Brandstof"}, {"argos", "Argos", "Brandstof"}, {"gulf", "Gulf", "Brandstof"}, {"bp", "BP", "Brandstof"}, {"q8", "Q8", "Brandstof"},
            {"q-park", "Q-Park", "Parkeren"}, {"interparking", "Interparking", "Parkeren"}, {"apcoa", "APCOA", "Parkeren"}, {"p1 parking", "P1", "Parkeren"},
            {"nederlandse spoorwegen", "NS", "Reiskosten"}, {"ns reizigers", "NS", "Reiskosten"}, {"ret", "RET", "Reiskosten"}, {"gvb", "GVB", "Reiskosten"}, {"uber", "Uber", "Reiskosten"},
            {"starbucks", "Starbucks", "Lunch en koffie"}, {"mcdonald", "McDonald's", "Lunch en koffie"}, {"burger king", "Burger King", "Lunch en koffie"},
            {"la place", "La Place", "Lunch en koffie"}, {"bagels & beans", "Bagels & Beans", "Lunch en koffie"}, {"kiosk", "Kiosk", "Lunch en koffie"},
    };

    private static final Pattern BEDRAG = Pattern.compile("(?<![\\d,.])-?\\d{1,3}(?:\\.\\d{3})*[,.]\\d{2}(?![\\d])|(?<![\\d,.])-?\\d+[,.]\\d{2}(?![\\d])");
    private static final Pattern DATUM = Pattern.compile("(?<!\\d)(\\d{1,2}[-/.]\\d{1,2}[-/.](?:\\d{4}|\\d{2}))(?!\\d)|(\\d{4}-\\d{2}-\\d{2})|(\\d{1,2} (?:jan|feb|mrt|maa|apr|mei|jun|jul|aug|sep|okt|oct|nov|dec)[a-z]*\\.? \\d{4})");
    private static final Pattern PROCENT = Pattern.compile("(?<![\\d,.])(21|9|0)(?:[,.]0{1,2})?\\s?%");

    /** Een voorstel uit de tekst van een bonnetje: {winkel, datum, totaal, btw21, btw9, btw0, betaalwijze, categorie}. Wat niet gevonden is, ontbreekt. */
    static JSONObject herken(String tekst) {
        JSONObject o = new JSONObject();
        try {
            String t = tekst == null ? "" : tekst.length() > 30_000 ? tekst.substring(0, 30_000) : tekst;
            List<String> regels = new ArrayList<>();
            for (String r : t.split("\r?\n")) { String x = r.replaceAll("[\\t ]+", " ").trim(); if (!x.isEmpty()) regels.add(x); }
            String laag = t.toLowerCase(Locale.ROOT);
            // Winkel: een bekende keten, anders de eerste regel met een naam
            String[] keten = keten(laag);
            if (keten != null) { o.put("winkel", keten[1]); if (!keten[2].isEmpty()) o.put("categorie", keten[2]); }
            else { String w = eersteNaam(regels); if (w != null) o.put("winkel", w); }
            if (!o.has("categorie")) { String c = categorie(laag); if (c != null) o.put("categorie", c); }
            // Datum: de eerste geldige datum
            for (String r : regels) {
                Matcher m = DATUM.matcher(r.toLowerCase(Locale.ROOT));
                String d = null;
                while (d == null && m.find()) d = FacturenDossier.datum(m.group());
                if (d != null) { o.put("datum", d); break; }
            }
            String totaal = totaal(regels);
            if (totaal != null) o.put("totaal", totaal);
            btw(regels, totaal == null ? 0 : getal(totaal), o);
            String bw = betaalwijze(laag);
            if (bw != null) o.put("betaalwijze", bw);
        } catch (Exception ignored) { }
        return o;
    }

    static String[] keten(String laag) {
        String[] beste = null; int plek = Integer.MAX_VALUE;
        String boven = laag.length() > 400 ? laag.substring(0, 400) : laag; // korte namen (plus, spar, bp) alleen bovenaan: elders zijn het gewone woorden
        for (String[] k : KETENS) {
            Matcher m = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(k[0]) + "(?![a-z0-9])").matcher(k[0].length() < 6 ? boven : laag);
            if (m.find() && m.start() < plek) { plek = m.start(); beste = k; } // de naam die het eerst staat (bovenaan de bon)
        }
        if (beste == null && Pattern.compile("(?<![a-z0-9])ah(?![a-z0-9])").matcher(laag.length() > 400 ? laag.substring(0, 400) : laag).find())
            return new String[]{"ah", "Albert Heijn", ""};
        return beste;
    }

    private static final Pattern GEEN_NAAM = Pattern.compile("(?i).*(kassabon|bon ?nr|bonnummer|welkom|datum|tijd|tel\\b|telefoon|www\\.|http|@|btw|kvk|filiaal|kassa|klant|omschrijving|aantal|prijs|bedrag|totaal|\\d{4} ?[a-z]{2}\\b).*");

    /** De eerste regel (van de bovenste acht) die op een naam lijkt: letters, niet te lang, geen adres, telefoon of kop. */
    static String eersteNaam(List<String> regels) {
        for (int i = 0; i < Math.min(8, regels.size()); i++) {
            String r = regels.get(i).replaceAll("[*=_~|#<>]+", " ").replaceAll("\\s+", " ").trim();
            int letters = 0, cijfers = 0;
            for (char ch : r.toCharArray()) { if (Character.isLetter(ch)) letters++; else if (Character.isDigit(ch)) cijfers++; }
            if (letters < 3 || cijfers > letters / 2 || r.length() > 40 || GEEN_NAAM.matcher(r).matches()) continue;
            if (r.matches("(?i).*\\b(straat|laan|weg|plein|kade|singel|gracht|dijk|markt)\\b.*\\d.*")) continue; // een adres
            return r;
        }
        return null;
    }

    static String categorie(String laag) {
        if (laag.matches("(?s).*\\b(restaurant|bistro|brasserie|eetcaf[eé]|grill|pizzeria|trattoria|steakhouse|sushi|diner|couvert|hoofdgerecht|voorgerecht|nagerecht|dessert|fooi|tafel ?\\d).*")) return "Zakelijk diner";
        if (laag.matches("(?s).*\\b(lunchroom|koffie|cappuccino|latte|espresso|broodje|tosti|lunch)\\b.*")) return "Lunch en koffie";
        if (laag.matches("(?s).*\\b(parkeren|parkeergarage|parkeerkosten|parking)\\b.*")) return "Parkeren";
        if (laag.matches("(?s).*\\b(euro ?95|e10|diesel|benzine|liter|pomp ?\\d|laadpaal|kwh)\\b.*")) return "Brandstof";
        if (laag.matches("(?s).*\\b(taxi|treinkaartje|ov-chipkaart|ritprijs)\\b.*")) return "Reiskosten";
        if (laag.matches("(?s).*\\b(printpapier|kopieerpapier|cartridge|toner|inktpatroon|pennen|nietjes|ordner|enveloppen)\\b.*")) return "Kantoorartikelen";
        return null;
    }

    /** Het totaal: het bedrag op de regel met totaal of te betalen (niet subtotaal), anders bij betaald/pin, anders het grootste. */
    static String totaal(List<String> regels) {
        String[][] stappen = {{"totaal|te betalen|total(?!e)|tot\\.|eindtotaal|totaalbedrag"}, {"betaald|pin|bankpas|maestro|v ?pay|debit|contactloos|visa|mastercard|bedrag"}};
        for (String[] stap : stappen) {
            Pattern p = Pattern.compile("(?i)(?<!sub)(?<!sub )(?<!sub-)\\b(" + stap[0] + ")");
            for (int i = 0; i < regels.size(); i++) {
                String r = regels.get(i);
                if (!p.matcher(r).find() || r.toLowerCase(Locale.ROOT).matches(".*\\b(btw|vat|excl|retour|wisselgeld|terug|korting|spaar|punten|statiegeld)\\b.*")) continue;
                String b = laatsteBedrag(r);
                if (b == null && i + 1 < regels.size() && !regels.get(i + 1).toLowerCase(Locale.ROOT).matches(".*\\b(btw|vat)\\b.*")) b = laatsteBedrag(regels.get(i + 1)); // het bedrag een regel lager (kolommen)
                if (b != null && getal(b) > 0) return b;
            }
        }
        double max = 0; String best = null;
        for (String r : regels) {
            if (r.toLowerCase(Locale.ROOT).matches(".*\\b(contant|cash|ontvangen|retour|wisselgeld|terug)\\b.*")) continue; // het briefje dat je gaf, niet het totaal
            Matcher m = BEDRAG.matcher(r);
            while (m.find()) { String b = bedragVan(m.group()); double v = b == null ? 0 : getal(b); if (v > max && v < 100_000) { max = v; best = b; } }
        }
        return best;
    }

    static String laatsteBedrag(String r) {
        Matcher m = BEDRAG.matcher(r);
        String laatst = null;
        while (m.find()) laatst = m.group();
        if (laatst == null) return null;
        return bedragVan(laatst);
    }

    /** Een gevonden bedrag ("12,34", "1.234,56" of "12.34") als "1234,56". */
    static String bedragVan(String s) {
        if (s == null) return null;
        if (s.matches("-?\\d+\\.\\d{2}")) s = s.replace('.', ','); // 12.34 (Engelse schrijfwijze)
        return FacturenDossier.bedrag(s);
    }

    /**
     * Btw per tarief (21%, 9%, 0%): op een regel met het percentage (en btw ergens in de buurt) staan vaak twee bedragen:
     * de btw en het bedrag waarover (met of zonder btw). Het bedrag dat er als btw bij past, telt.
     */
    static void btw(List<String> regels, double totaal, JSONObject o) throws Exception {
        int laatsteBtw = -100;
        for (int i = 0; i < regels.size(); i++) {
            String r = regels.get(i), laag = r.toLowerCase(Locale.ROOT);
            boolean btwHier = laag.matches(".*\\b(btw|b\\.t\\.w\\.?|vat|tarief|hoog|laag)\\b.*");
            if (btwHier) laatsteBtw = i;
            Matcher pm = PROCENT.matcher(laag);
            if (!pm.find() || i - laatsteBtw > 4) continue;
            String tarief = pm.group(1), sleutel = "btw" + tarief;
            if (o.has(sleutel)) continue;
            double pct = Double.parseDouble(tarief);
            List<Double> bedragen = new ArrayList<>();
            Matcher m = BEDRAG.matcher(r.substring(0, pm.start()) + " " + r.substring(pm.end()));
            while (m.find()) { String x = bedragVan(m.group()); if (x != null) bedragen.add(getal(x)); }
            if (pct == 0) { if (!bedragen.isEmpty()) o.put(sleutel, "0,00"); continue; }
            Double btw = null;
            for (double a : bedragen) for (double b : bedragen) {
                if (a >= b || a <= 0) continue;
                if (Math.abs(a - b * pct / 100) <= 0.02 || Math.abs(a - b * pct / (100 + pct)) <= 0.02) { btw = a; break; }
            }
            if (btw == null && bedragen.size() == 1 && bedragen.get(0) > 0 && (totaal <= 0 || bedragen.get(0) <= totaal * pct / (100 + pct) + 0.02)) btw = bedragen.get(0);
            if (btw != null) o.put(sleutel, nl(btw));
        }
    }

    static String betaalwijze(String laag) {
        if (laag.matches("(?s).*\\b(visa|mastercard|american express|amex|creditcard|credit card)\\b.*")) return "creditcard";
        if (laag.matches("(?s).*\\b(pin|pinnen|gepind|maestro|v ?pay|debit|bankpas|betaalpas|contactloos|apple pay|google pay|pinbetaling)\\b.*")) return "pin";
        if (laag.matches("(?s).*\\bideal\\b.*")) return "ideal";
        if (laag.matches("(?s).*\\b(contant|cash)\\b.*")) return "contant";
        return null;
    }

    /** Eén regel voor de mail aan de boekhouder. */
    static String regel(JSONObject s) {
        JSONObject m = s.optJSONObject("meta") == null ? new JSONObject() : s.optJSONObject("meta");
        StringBuilder b = new StringBuilder("- Bon ").append(s.optString("leverancierNaam"));
        if (!m.optString("datum").isEmpty()) b.append(", ").append(m.optString("datum"));
        if (!m.optString("bedrag").isEmpty()) b.append(", € ").append(m.optString("bedrag"));
        List<String> btw = new ArrayList<>();
        for (String k : new String[]{"21", "9", "0"}) if (!m.optString("btw" + k).isEmpty()) btw.add(k + "% € " + m.optString("btw" + k));
        if (!btw.isEmpty()) b.append(" (btw ").append(String.join(", ", btw)).append(')');
        if (!m.optString("betaalwijze").isEmpty()) b.append(", ").append(betaalNaam(m.optString("betaalwijze")).toLowerCase(Locale.ROOT));
        if (!m.optString("categorie").isEmpty()) b.append(", ").append(m.optString("categorie"));
        if (!m.optString("notitie").isEmpty()) b.append(" — ").append(m.optString("notitie").replaceAll("\\s+", " "));
        return b.toString();
    }
}
