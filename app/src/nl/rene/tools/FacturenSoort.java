package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Is een PDF uit de mail een factuur? Zuiver (zonder Android, getest in FacturenSoortTest). Telt punten uit de tekst van de
 * PDF (een woord als factuur, de gevonden velden, te betalen), de naam van de bijlage en het onderwerp, en wat Rene eerder
 * bij deze leverancier zei (FacturenLeren: "geen factuur" of "wel een factuur" voor dezelfde soort bijlage).
 * Uitkomst: {soort: factuur|geen, score, redenen: [vaste codes]}. De codes zijn vaste woorden: ze mogen in het logboek
 * (nooit tekst uit de factuur of de mail zelf).
 */
final class FacturenSoort {
    private FacturenSoort() { }

    /** Vanaf zoveel punten is het een factuur (met tekst uit de PDF). */
    static final int GRENS = 3;

    private static final Pattern FACTUURWOORD = Pattern.compile("(?iu)(?<![\\p{L}])(?:factuur|facturen|invoice|nota|creditnota|creditfactuur|rekening|afrekening|jaarafrekening|eindafrekening|tussentijdse afrekening|betalingsherinnering|herinnering|aanmaning|bill|rechnung|faktura|factura|facture|tax invoice|receipt|kwitantie)(?![\\p{L}])");
    private static final Pattern FACTUURWOORD_NAAM = Pattern.compile("(?iu)(?:factuur|invoice|nota|rekening|afrekening|herinnering|aanmaning|rechnung|faktura|factura|facture|receipt|kwitantie|fact[_ .-]?\\d)");
    private static final Pattern TE_BETALEN = Pattern.compile("(?iu)(?<![\\p{L}])(?:te betalen|totaal te voldoen|amount due|total due|balance due|zu zahlen|totaal incl|totaalbedrag|factuurbedrag)(?![\\p{L}])");
    // Soorten documenten die geen factuur zijn: alleen geteld in de naam van de bijlage, het onderwerp of de kop van de PDF
    // (een factuur noemt onderaan vaak "algemene voorwaarden"). Code = vaste naam voor het logboek.
    private static final String[][] NIET = {
            {"voorwaarden", "algemene voorwaarden|leveringsvoorwaarden|gebruiksvoorwaarden|voorwaarden|terms and conditions|terms of service|agb|allgemeine geschäftsbedingungen"},
            {"privacy", "privacyverklaring|privacybeleid|privacy statement|privacy policy|cookieverklaring|datenschutz"},
            {"offerte", "offerte|quotation|quote|angebot|prijsopgave"},
            {"bevestiging", "orderbevestiging|bestelbevestiging|opdrachtbevestiging|order confirmation|reserveringsbevestiging|boekingsbevestiging|bevestiging van je bestelling|bevestiging van uw bestelling|bestellingsbevestiging|auftragsbestätigung"},
            {"verzending", "verzendbevestiging|pakbon|packing slip|leverbon|afleverbon|lieferschein|track ?& ?trace|verzendlabel|retourlabel|shipping label"},
            {"nieuws", "nieuwsbrief|newsletter|brochure|folder|magazine|catalogus|catalogue|actie|aanbieding|promotie"},
            {"handleiding", "handleiding|manual|gebruiksaanwijzing|instructies|installatiegids|quick start"},
            {"overeenkomst", "overeenkomst|contract|polisblad|polisvoorwaarden|verzekeringsbewijs|aanvraagformulier|machtiging|herroepingsformulier|retourformulier|garantiebewijs|garantiecertificaat"},
            {"tarieven", "tarievenoverzicht|tarievenkaart|prijslijst|price list|tarieven"},
            {"overzicht", "jaaropgaaf|jaaropgave|rekeningafschrift|statement of account"},
            {"ticket", "e-ticket|ticket|boarding pass|instapkaart|toegangsbewijs|voucher|cadeaubon|tegoedbon"},
    };
    private static final Pattern[] NIET_P = new Pattern[NIET.length];
    static {
        for (int i = 0; i < NIET.length; i++) NIET_P[i] = Pattern.compile("(?iu)(?<![\\p{L}])(?:" + NIET[i][1] + ")(?![\\p{L}])");
    }

    /**
     * tekst = de tekst van de PDF ("" als die niet te lezen is), velden = wat FacturenDossier.herken vond, bijlage en
     * onderwerp = naam van de bijlage en onderwerp van de mail, geleerd = FacturenLeren.voor(…) van deze leverancier (of null).
     */
    static JSONObject beoordeel(String tekst, JSONObject velden, String bijlage, String onderwerp, JSONObject geleerd) {
        String t = tekst == null ? "" : tekst;
        String naam = bijlage == null ? "" : bijlage, ond = onderwerp == null ? "" : onderwerp;
        boolean heeftTekst = t.replaceAll("\\s+", "").length() >= 40;
        List<String> r = new ArrayList<>();
        int score = 0;
        // Wat Rene eerder zei over deze soort bijlage van deze leverancier gaat voor
        String pb = patroon(naam), po = patroon(ond);
        int geleerdGeen = treffer(geleerd == null ? null : geleerd.optJSONArray("geen"), pb, po);
        int geleerdWel = treffer(geleerd == null ? null : geleerd.optJSONArray("wel"), pb, po);
        if (geleerdWel > geleerdGeen) r.add("geleerd-wel"); // Rene zei bij deze soort bijlage: wel een factuur; dat gaat altijd voor
        else if (geleerdGeen > 0) { score -= 3 + geleerdGeen * 2; r.add("geleerd-geen"); }
        String kop = heeftTekst ? kop(t) : "";
        boolean woordInNaam = FACTUURWOORD_NAAM.matcher(naam).find();
        if (heeftTekst && FACTUURWOORD.matcher(t).find()) { score += 3; r.add("woord-factuur"); }
        if (woordInNaam) { score += 2; r.add("woord-naam"); }
        else if (FACTUURWOORD.matcher(ond).find()) { score += 1; r.add("woord-onderwerp"); }
        if (velden != null) {
            if (!velden.optString("nummer").isEmpty()) { score += 2; r.add("veld-nummer"); }
            if (!velden.optString("bedrag").isEmpty()) { score += 2; r.add("veld-bedrag"); }
            if (!velden.optString("btw").isEmpty()) { score += 1; r.add("veld-btw"); }
            if (!velden.optString("vervaldatum").isEmpty()) { score += 1; r.add("veld-verval"); }
        }
        if (heeftTekst && TE_BETALEN.matcher(t).find()) { score += 1; r.add("te-betalen"); }
        // Soorten documenten die geen factuur zijn: in de naam telt het zwaarst, dan de kop van de PDF, dan het onderwerp
        String niet = null;
        int min = 0;
        for (int i = 0; i < NIET.length && niet == null; i++) {
            if (NIET_P[i].matcher(naam).find() && !woordInNaam) { niet = NIET[i][0]; min = 6; r.add("niet-naam-" + niet); }
            else if (!kop.isEmpty() && NIET_P[i].matcher(kop).find() && !FACTUURWOORD.matcher(kop).find()) { niet = NIET[i][0]; min = 5; r.add("niet-kop-" + niet); }
        }
        if (niet == null) for (int i = 0; i < NIET.length && niet == null; i++)
            if (NIET_P[i].matcher(ond).find() && !FACTUURWOORD.matcher(ond).find()) { niet = NIET[i][0]; min = 2; r.add("niet-onderwerp-" + niet); }
        score -= min;
        String soort;
        // Een duidelijke factuur (het woord, een nummer en een bedrag) wijst Tools alleen af als Rene precies deze bijlage
        // met dit onderwerp eerder afwees: een afwijzing op alleen de naam mag geen echte facturen kosten
        boolean duidelijk = r.contains("woord-factuur") && r.contains("veld-nummer") && r.contains("veld-bedrag");
        if (geleerdWel > geleerdGeen) soort = "factuur";
        else if (!heeftTekst) { // geen tekst (een scan, of Android < 15): alleen afwijzen bij een duidelijk teken
            r.add("geen-tekst");
            soort = geleerdGeen > geleerdWel || (niet != null && min >= 5) ? "geen" : "factuur";
        } else if (duidelijk && geleerdGeen < 2 && niet == null) soort = "factuur";
        else soort = score >= GRENS ? "factuur" : "geen";
        try {
            JSONArray ra = new JSONArray();
            for (String x : r) ra.put(x);
            return new JSONObject().put("soort", soort).put("score", score).put("redenen", ra);
        } catch (Exception e) { return new JSONObject(); }
    }

    /** De kop van de PDF: de eerste drie regels met tekst (hooguit 200 tekens), daar staat wat voor document het is. */
    static String kop(String t) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String r : t.split("\\n")) {
            if (r.trim().isEmpty()) continue;
            b.append(r.trim()).append('\n');
            if (++n >= 3 || b.length() >= 200) break;
        }
        return b.length() > 200 ? b.substring(0, 200) : b.toString();
    }

    /** Een vaste code (alleen kleine letters, cijfers en -): alleen zulke codes gaan het logboek in. */
    static boolean code(String c) { return c != null && c.matches("[a-z0-9-]{1,40}"); }

    /** Hoe vaak een eerder oordeel past: de naam van de bijlage (en het onderwerp erbij telt extra). */
    private static int treffer(JSONArray l, String pb, String po) {
        int best = 0;
        for (int i = 0; l != null && i < l.length(); i++) {
            JSONObject x = l.optJSONObject(i);
            if (x == null) continue;
            boolean b = !pb.isEmpty() && pb.equals(x.optString("b")), o = !po.isEmpty() && po.equals(x.optString("o"));
            int n = b && o ? 2 : b || (o && x.optString("b").isEmpty()) ? 1 : 0; // alleen het onderwerp geleerd (de naam zei niets) telt ook
            best = Math.max(best, n);
        }
        return best;
    }

    /** Een vorm waar Tools van mag leren: met minstens één echt woord (niet alleen "#", "document" of "scan"). */
    static boolean leerbaar(String patroon) {
        if (patroon == null) return false;
        String w = patroon.replaceAll("[^\\p{L} ]", " ").replaceAll("(?i)\\b(?:document|documents|doc|scan|bijlage|attachment|file|bestand|pdf|img|image|print|nr|no)\\b", " ").trim();
        return w.replaceAll("\\s", "").length() >= 3;
    }

    /**
     * De vorm van een naam of onderwerp zonder wat per keer verschilt: kleine letters, cijfers als #, zonder .pdf, hooguit
     * 60 tekens. "Factuur 2026-0012.pdf" → "factuur #-#". Zo past "geen factuur" voor "Nieuwsbrief 12" ook op "Nieuwsbrief 13".
     */
    static String patroon(String s) {
        if (s == null) return "";
        String v = s.toLowerCase(Locale.ROOT).replaceAll("(?i)\\.pdf$", "").replaceAll("\\d+", "#").replaceAll("[\\s_]+", " ")
                .replaceAll("^(?:re|fw|fwd|tr|aw|wg)\\s*:\\s*", "").trim();
        return v.length() > 60 ? v.substring(0, 60) : v;
    }

    /** Telt in het logboek: de codes van de redenen, met een komma. */
    static String redenen(JSONObject b) {
        JSONArray a = b == null ? null : b.optJSONArray("redenen");
        StringBuilder s = new StringBuilder();
        for (int i = 0; a != null && i < a.length() && i < 30; i++) if (code(a.optString(i))) s.append(s.length() > 0 ? "," : "").append(a.optString(i));
        return s.length() == 0 ? "-" : s.toString();
    }

}
