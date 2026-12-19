package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pakketten: wat een vervoerder over een zending zegt, omgezet in één vorm. Zuiver (getest in PakketTest). De vervoerders
 * hebben geen gezamenlijke dienst: DHL heeft een openbare volgdienst, PostNL, DPD en GLS geven wat hun eigen volgpagina
 * gebruikt. Verandert een vervoerder dat, dan geeft het lezen een fout met een vaste reden (te zien in het foutlogboek) en
 * blijft "Bekijk bij de vervoerder" werken.
 *
 * Een stand: {fase, tekst, vast, eta:{van, tot}, bezorgd, gebeurtenissen:[{t, tekst, plek, vast}]} (nieuwste eerst).
 * {@code vast} = een tekst van Tools zelf (de interface vertaalt hem); anders is het de tekst van de vervoerder (gegevens).
 */
final class PakketStand {
    private PakketStand() { }

    static final String VOORGEMELD = "voorgemeld", ONDERWEG = "onderweg", BEZORGER = "bezorger", AFHAALPUNT = "afhaalpunt",
            BEZORGD = "bezorgd", PROBLEEM = "probleem", RETOUR = "retour", ONBEKEND = "onbekend";
    static final String[] FASES = {VOORGEMELD, ONDERWEG, BEZORGER, AFHAALPUNT, BEZORGD, PROBLEEM, RETOUR, ONBEKEND};
    static final int MAX_GEBEURTENISSEN = 40;
    static final TimeZone NL = TimeZone.getTimeZone("Europe/Amsterdam");

    static final class Fout extends Exception {
        Fout(String m) { super(m); }
    }

    /** Het adres waar Tools de stand vraagt (zonder sleutel of account). "" als het niet kan (bijv. zonder postcode). */
    static String vraagAdres(String v, String code, String postcode, String land) {
        String c = PakketCode.code(code), pc = PakketCode.postcode(postcode), l = PakketCode.land(land).isEmpty() ? "NL" : PakketCode.land(land);
        if (c.isEmpty()) return "";
        switch (v == null ? "" : v) {
            case "dhl": return "https://api-gw.dhlparcel.nl/track-trace?key=" + c + (pc.isEmpty() ? "" : "%2B" + pc);
            case "postnl": return pc.isEmpty() ? "" : "https://jouw.postnl.nl/track-and-trace/api/trackAndTrace/" + c + "-" + l + "-" + pc + "?language=nl";
            case "dpd": return "https://tracking.dpd.de/rest/plc/nl_NL/" + c;
            case "gls": return pc.isEmpty() ? "" : "https://apm.gls.nl/api/tracktrace/v1/" + c + "/postalcode/" + pc + "/details/nl-NL";
            default: return "";
        }
    }

    /** Het antwoord van de vervoerder lezen. */
    static JSONObject lees(String v, String json, String code) throws Exception {
        if (json == null || json.trim().isEmpty()) throw new Fout(Taal.T("De vervoerder gaf geen antwoord"));
        switch (v == null ? "" : v) {
            case "dhl": return dhl(json, code);
            case "postnl": return postnl(json, code);
            case "dpd": return dpd(json);
            case "gls": return gls(json);
            default: throw new Fout(Taal.T("Deze vervoerder kent Tools niet"));
        }
    }

    // ---------------------------------------------------------------- tijden

    /** Een ISO-tijd: met zone (Z of +01:00) zoals hij is, zonder zone als Nederlandse tijd. 0 = niet te lezen. */
    static long tijd(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?(Z|[+-]\\d{2}:?\\d{2})?").matcher(s.trim());
        if (!m.find()) return 0;
        TimeZone tz = NL;
        String z = m.group(7);
        if (z != null) tz = TimeZone.getTimeZone("Z".equals(z) ? "UTC" : "GMT" + (z.contains(":") ? z : z.substring(0, 3) + ":" + z.substring(3)));
        return maak(tz, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), m.group(6) == null ? 0 : Integer.parseInt(m.group(6)));
    }

    /** "02-12-2026, 14:05", "02.12.2026 14:05" of "2-12-2026" (Nederlandse tijd). 0 = niet te lezen. */
    static long dagTijd(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("(\\d{1,2})[.\\-/](\\d{1,2})[.\\-/](\\d{4})(?:,?\\s+(\\d{1,2}):(\\d{2}))?").matcher(s);
        if (!m.find()) return tijd(s);
        return maak(NL, Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)),
                m.group(4) == null ? 0 : Integer.parseInt(m.group(4)), m.group(5) == null ? 0 : Integer.parseInt(m.group(5)), 0);
    }

    private static long maak(TimeZone tz, int j, int mnd, int d, int u, int min, int sec) {
        if (mnd < 1 || mnd > 12 || d < 1 || d > 31 || u > 23 || min > 59) return 0;
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.clear();
        c.set(j, mnd - 1, d, u, min, sec);
        return c.getTimeInMillis();
    }

    // ---------------------------------------------------------------- opbouwen

    private static JSONObject gebeurtenis(long t, String tekst, String plek, boolean vast) throws Exception {
        return new JSONObject().put("t", t).put("tekst", NieuwsFeed.cut(schoon(tekst), 300)).put("plek", NieuwsFeed.cut(schoon(plek), 120)).put("vast", vast);
    }

    static String schoon(String s) {
        if (s == null || "null".equals(s)) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 2000; i++) { char ch = s.charAt(i); b.append(ch < ' ' || ch == 127 ? ' ' : ch); }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    private static JSONObject stand(String fase, String tekst, boolean vast, long etaVan, long etaTot, long bezorgd, List<JSONObject> lijst) throws Exception {
        Collections.sort(lijst, (a, b) -> Long.compare(b.optLong("t"), a.optLong("t")));
        JSONArray g = new JSONArray();
        for (int i = 0; i < lijst.size() && i < MAX_GEBEURTENISSEN; i++) g.put(lijst.get(i));
        JSONObject s = new JSONObject().put("fase", fase).put("tekst", NieuwsFeed.cut(schoon(tekst), 300)).put("vast", vast).put("bezorgd", bezorgd).put("gebeurtenissen", g);
        if (etaVan > 0 && !BEZORGD.equals(fase)) s.put("eta", new JSONObject().put("van", etaVan).put("tot", etaTot > etaVan ? etaTot : 0));
        return s;
    }

    /** De tekst van een fase (vast, de interface vertaalt hem). */
    static String faseTekst(String fase) {
        switch (fase) {
            case VOORGEMELD: return Taal.T("Aangemeld bij de vervoerder");
            case ONDERWEG: return Taal.T("Onderweg");
            case BEZORGER: return Taal.T("De bezorger is onderweg naar je toe");
            case AFHAALPUNT: return Taal.T("Ligt klaar bij een afhaalpunt");
            case BEZORGD: return Taal.T("Bezorgd");
            case PROBLEEM: return Taal.T("Er is een probleem met de bezorging");
            case RETOUR: return Taal.T("Gaat terug naar de afzender");
            default: return Taal.T("Stand onbekend");
        }
    }

    // ---------------------------------------------------------------- DHL (api-gw.dhlparcel.nl/track-trace)

    static JSONObject dhl(String json, String code) throws Exception {
        String t = json.trim();
        JSONArray lijst = t.startsWith("[") ? new JSONArray(t) : new JSONArray().put(new JSONObject(t));
        JSONObject z = null;
        for (int i = 0; i < lijst.length(); i++) {
            JSONObject o = lijst.optJSONObject(i);
            if (o == null) continue;
            if (z == null || code.equalsIgnoreCase(o.optString("barcode"))) z = o;
        }
        if (z == null) throw new Fout(Taal.T("De vervoerder kent deze code (nog) niet"));
        JSONArray ev = z.optJSONArray("events");
        List<JSONObject> uit = new ArrayList<>();
        String fase = VOORGEMELD, tekst = faseTekst(VOORGEMELD);
        long laatst = Long.MIN_VALUE, etaVan = 0, etaTot = 0, etaT = Long.MIN_VALUE;
        for (int i = 0; ev != null && i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null) continue;
            long tt = tijd(e.optString("localTimestamp", e.optString("timestamp")));
            if (tt == 0) tt = tijd(e.optString("timestamp"));
            String cat = e.optString("category").toUpperCase(Locale.ROOT), st = e.optString("status").toUpperCase(Locale.ROOT);
            String f = dhlFase(cat, st);
            String tk = dhlTekst(cat, st, f);
            uit.add(gebeurtenis(tt, tk, "", true));
            if (tt >= laatst) { laatst = tt; fase = f; tekst = tk; }
            String plan = e.optString("plannedDeliveryTimeframe");
            if (plan.contains("/") && tt >= etaT) {
                long a = tijd(plan.substring(0, plan.indexOf('/'))), b = tijd(plan.substring(plan.indexOf('/') + 1));
                if (a > 0) { etaVan = a; etaTot = b; etaT = tt; }
            }
        }
        long bezorgd = tijd(z.optString("deliveredAt"));
        if (bezorgd > 0 && !AFHAALPUNT.equals(fase)) { fase = BEZORGD; tekst = faseTekst(BEZORGD); }
        if (ev == null || ev.length() == 0) tekst = faseTekst(VOORGEMELD);
        return stand(fase, tekst, true, etaVan, etaTot, BEZORGD.equals(fase) ? (bezorgd > 0 ? bezorgd : Math.max(0, laatst)) : 0, uit);
    }

    // Zoeken met find(), niet matches(".*(…).*"): de status komt van buiten en mag lang zijn.
    private static final java.util.regex.Pattern DHL_PUNT = java.util.regex.Pattern.compile("PARCELSHOP|PARCEL_SHOP|SERVICEPOINT|SERVICE_POINT|PICKUP_POINT|PICK_UP_POINT|LOCKER|PS_"),
            DHL_OPGEHAALD = java.util.regex.Pattern.compile("PICKED|COLLECTED|HANDED"),
            DHL_KLAAR = java.util.regex.Pattern.compile("READY|AVAILABLE|ARRIVED|AT_");

    static String dhlFase(String cat, String st) {
        boolean punt = DHL_PUNT.matcher(st).find();
        if (st.contains("RETURN")) return RETOUR;
        if (cat.startsWith("DELIVERED") || st.startsWith("DELIVERED")) return punt && !DHL_OPGEHAALD.matcher(st).find() ? AFHAALPUNT : BEZORGD;
        if (cat.equals("EXCEPTION") || cat.equals("PROBLEM")) return PROBLEEM;
        if (punt && DHL_KLAAR.matcher(st).find()) return AFHAALPUNT;
        if (st.contains("OUT_FOR_DELIVERY") || st.contains("IN_DELIVERY") || st.contains("ON_ROUTE") || st.contains("EN_ROUTE")) return BEZORGER;
        if (cat.startsWith("DATA") || cat.equals("LEG") || st.contains("PRENOTIFICATION")) return VOORGEMELD;
        if (cat.equals("UNKNOWN")) return ONBEKEND;
        return ONDERWEG;
    }

    private static String dhlTekst(String cat, String st, String fase) {
        if (cat.equals("CUSTOMS")) return Taal.T("Bij de douane");
        if (cat.equals("INTERVENTION")) return Taal.T("De bezorging is aangepast");
        if (cat.equals("UNDERWAY")) return Taal.T("Wordt gesorteerd");
        if (st.contains("NOT_HOME") || st.contains("NOBODY")) return Taal.T("Niemand thuis");
        return faseTekst(fase);
    }

    // ---------------------------------------------------------------- PostNL (jouw.postnl.nl)

    static JSONObject postnl(String json, String code) throws Exception {
        JSONObject r = new JSONObject(json.trim());
        JSONObject colli = r.optJSONObject("colli");
        if (colli == null || colli.length() == 0) throw new Fout(Taal.T("De vervoerder kent deze code (nog) niet"));
        JSONObject z = colli.optJSONObject(code);
        if (z == null) {
            java.util.Iterator<String> it = colli.keys();
            while (it.hasNext()) { String k = it.next(); if (z == null || k.equalsIgnoreCase(code)) z = colli.optJSONObject(k); }
        }
        if (z == null) throw new Fout(Taal.T("De vervoerder kent deze code (nog) niet"));
        JSONArray obs = z.optJSONArray("observations");
        JSONObject ai = z.optJSONObject("analyticsInfo");
        if ((obs == null || obs.length() == 0) && ai != null) obs = ai.optJSONArray("allObservations");
        List<JSONObject> uit = new ArrayList<>();
        long laatst = 0;
        String laatsteTekst = "";
        for (int i = 0; obs != null && i < obs.length(); i++) {
            JSONObject o = obs.optJSONObject(i);
            if (o == null) continue;
            String d = schoon(o.optString("description"));
            if (d.isEmpty()) continue;
            long tt = tijd(o.optString("observationDate"));
            uit.add(gebeurtenis(tt, d, "", false));
            if (tt >= laatst) { laatst = tt; laatsteTekst = d; }
        }
        JSONObject fs = z.optJSONObject("statusPhase");
        int fase = fs == null ? 0 : fs.optInt("index");
        String faseMsg = fs == null ? "" : schoon(fs.optString("message"));
        String f;
        String laag = laatsteTekst.toLowerCase(Locale.ROOT);
        if (z.optBoolean("isDelivered")) f = BEZORGD;
        else if (laag.contains("retour")) f = RETOUR;
        else if (laag.matches(".*(afhalen|ligt klaar|postnl-punt|pakketautomaat|pakketpunt).*")) f = AFHAALPUNT;
        else if (fase >= 4) f = BEZORGD;
        else if (laag.matches(".*(niet bezorgd|niet thuis|niemand thuis|probleem|vertraging|beschadigd).*")) f = PROBLEEM;
        else if (fase == 3) f = BEZORGER;
        else if (fase == 2) f = ONDERWEG;
        else if (fase == 1) f = VOORGEMELD;
        else f = uit.isEmpty() ? VOORGEMELD : ONDERWEG;
        JSONObject eta = z.optJSONObject("eta");
        long van = eta == null ? 0 : tijd(eta.optString("start")), tot = eta == null ? 0 : tijd(eta.optString("end"));
        long bezorgd = BEZORGD.equals(f) ? Math.max(tijd(z.optString("deliveryDate")), 0) : 0;
        if (BEZORGD.equals(f) && bezorgd == 0) bezorgd = laatst;
        String tekst = !faseMsg.isEmpty() ? faseMsg : laatsteTekst;
        boolean vast = tekst.isEmpty();
        return stand(f, vast ? faseTekst(f) : tekst, vast, van, tot, bezorgd, uit);
    }

    // ---------------------------------------------------------------- DPD (tracking.dpd.de)

    static JSONObject dpd(String json) throws Exception {
        JSONObject r = new JSONObject(json.trim());
        JSONObject plc = r.optJSONObject("parcellifecycleResponse");
        JSONObject data = plc == null ? null : plc.optJSONObject("parcelLifeCycleData");
        JSONArray info = data == null ? null : data.optJSONArray("statusInfo");
        if (info == null || info.length() == 0) throw new Fout(Taal.T("De vervoerder kent deze code (nog) niet"));
        List<JSONObject> uit = new ArrayList<>();
        String f = VOORGEMELD, tekst = "", huidig = "";
        long laatst = 0;
        boolean vastGezet = false; // een stap met isCurrentStatus gaat voor; anders de laatst bereikte
        for (int i = 0; i < info.length(); i++) {
            JSONObject s = info.optJSONObject(i);
            if (s == null || !s.optBoolean("statusHasBeenReached")) continue;
            String label = schoon(s.optString("label"));
            long tt = dagTijd(s.optString("date"));
            if (!label.isEmpty()) uit.add(gebeurtenis(tt, label, s.optString("location"), false));
            if (s.optBoolean("isCurrentStatus") || !vastGezet) { huidig = s.optString("status").toUpperCase(Locale.ROOT); tekst = label; laatst = tt; vastGezet = s.optBoolean("isCurrentStatus"); }
        }
        if (huidig.equals("DELIVERED")) f = BEZORGD;
        else if (huidig.contains("RETURN")) f = RETOUR;
        else if ((huidig.contains("PARCELSHOP") || huidig.contains("PICKUP_POINT") || huidig.contains("PICKUP_SHOP")) && !huidig.contains("CONSIGNOR")) f = AFHAALPUNT;
        else if (huidig.equals("OUT_FOR_DELIVERY")) f = BEZORGER;
        else if (huidig.equals("ACCEPTED") || huidig.isEmpty()) f = VOORGEMELD;
        else if (huidig.contains("PROBLEM") || huidig.contains("NOT_DELIVERED")) f = PROBLEEM;
        else f = ONDERWEG;
        boolean vast = tekst.isEmpty();
        return stand(f, vast ? faseTekst(f) : tekst, vast, 0, 0, BEZORGD.equals(f) ? laatst : 0, uit);
    }

    // ---------------------------------------------------------------- GLS (apm.gls.nl)

    static JSONObject gls(String json) throws Exception {
        JSONObject r = new JSONObject(json.trim());
        if (!r.has("state")) throw new Fout(Taal.T("De vervoerder kent deze code (nog) niet"));
        int state = r.optInt("state", -1), sub = r.optInt("subState", -1);
        JSONArray scans = r.optJSONArray("scans");
        List<JSONObject> uit = new ArrayList<>();
        long laatst = 0;
        String laatsteTekst = "";
        for (int i = 0; scans != null && i < scans.length(); i++) {
            JSONObject s = scans.optJSONObject(i);
            if (s == null) continue;
            String d = schoon(s.optString("eventReasonDescr"));
            if (d.isEmpty()) continue;
            String depot = schoon(s.optString("depotName"));
            if ("-".equals(depot)) depot = "";
            long tt = tijd(s.optString("dateTime"));
            uit.add(gebeurtenis(tt, d, depot, false));
            if (tt >= laatst) { laatst = tt; laatsteTekst = d; }
        }
        String f;
        switch (state) {
            case 0: f = VOORGEMELD; break;
            case 1: case 2: f = ONDERWEG; break;
            case 3: f = BEZORGER; break;
            case 4: f = sub == 3 || sub == 7 ? AFHAALPUNT : BEZORGD; break;
            case 5: f = PROBLEEM; break;
            case 6: f = RETOUR; break;
            case 7: f = AFHAALPUNT; break;
            default: f = ONBEKEND;
        }
        JSONObject ds = r.optJSONObject("deliveryStatus"), di = r.optJSONObject("deliveryScanInfo");
        long eta = ds == null ? 0 : tijd(ds.optString("etaTimestamp"));
        long bezorgd = BEZORGD.equals(f) ? (di == null ? 0 : tijd(di.optString("dateTime"))) : 0;
        if (BEZORGD.equals(f) && bezorgd == 0) bezorgd = laatst;
        boolean vast = laatsteTekst.isEmpty();
        return stand(f, vast ? faseTekst(f) : laatsteTekst, vast, eta, 0, bezorgd, uit);
    }

    // ---------------------------------------------------------------- wat er belangrijk veranderde

    /**
     * Belangrijke momenten tussen de vorige en de nieuwe stand: het bezorgmoment is bekend of verschoven (een andere dag of
     * meer dan een uur), de bezorger is onderweg, het ligt klaar bij een afhaalpunt, het is bezorgd, er is een probleem, of
     * het gaat terug. Elk moment heeft een sleutel; hetzelfde moment komt maar één keer.
     */
    static List<String> momenten(JSONObject oud, JSONObject nieuw, TimeZone tz) {
        List<String> uit = new ArrayList<>();
        if (nieuw == null) return uit;
        String f = nieuw.optString("fase"), fo = oud == null ? "" : oud.optString("fase");
        JSONObject e = nieuw.optJSONObject("eta"), eo = oud == null ? null : oud.optJSONObject("eta");
        if (e != null && e.optLong("van") > 0 && !BEZORGD.equals(f)) {
            long van = e.optLong("van"), vanOud = eo == null ? 0 : eo.optLong("van");
            if (vanOud == 0 || Math.abs(van - vanOud) > 3_600_000L || !Regio.dayKey(tz, van).equals(Regio.dayKey(tz, vanOud)))
                uit.add("eta:" + Regio.dayKey(tz, van) + ":" + (van / 3_600_000L));
        }
        if (!f.equals(fo)) {
            switch (f) {
                case BEZORGER: case AFHAALPUNT: case BEZORGD: case RETOUR: uit.add(f); break;
                case PROBLEEM: {
                    JSONArray g = nieuw.optJSONArray("gebeurtenissen");
                    JSONObject eerste = g == null ? null : g.optJSONObject(0);
                    uit.add(PROBLEEM + ":" + (eerste == null ? 0 : eerste.optLong("t")));
                    break;
                }
                default: break;
            }
        }
        return uit;
    }
}
