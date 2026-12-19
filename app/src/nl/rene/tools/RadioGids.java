package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Radiogids: wat een zender wanneer uitzendt, en welke eerdere uitzendingen terug te luisteren zijn.
 * Er is geen bron die voor alle zenders werkt; daarom heeft elke soort zender (omroep) een eigen {@link Bron}.
 * Een zender krijgt een bron op naam of stream-adres ({@link #bronVoor}); zonder bron heeft hij (nog) geen gids.
 * Zuiver deel (herkennen, gegevens netjes maken) zonder Android, zodat het op een gewone JVM getest kan worden.
 */
final class RadioGids {

    private RadioGids() { }

    /** Een bron levert de uitzendingen van één dag (JJJJ-MM-DD, wandklok in Nederland). */
    interface Bron {
        /** Ruwe uitzendingen; {@link #netjes} maakt ze daarna op dezelfde manier op. */
        JSONArray dag(String datum) throws Exception;
    }

    /** Vaste soorten zenders: id, naam en waaraan de zender te herkennen is (naam of stream-adres). */
    static final String[][] SOORTEN = {
            // id, weergavenaam, patroon op de genormaliseerde naam, patroon op het stream-adres
            {"bnr", "BNR Nieuwsradio", "^bnr(nieuwsradio)?$|^bnrnieuws", "(^|[./])bnr\\.|/bnr[-_]?(nieuwsradio)?[-_./]|bnrnieuwsradio"},
    };

    static final int MAX_PER_DAG = 200, MAX_TITEL = 200, MAX_TEKST = 600;

    /** De soort van een zender ("" = geen gids). */
    static String bronVoor(String naam, String url) {
        String n = naam == null ? "" : naam.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        for (String[] s : SOORTEN) {
            if (!n.isEmpty() && n.matches(".*(" + s[2] + ").*")) return s[0];
            if (!u.isEmpty() && java.util.regex.Pattern.compile(s[3]).matcher(u).find()) return s[0];
        }
        return "";
    }

    static boolean datumOk(String d) { return d != null && d.matches("\\d{4}-\\d{2}-\\d{2}"); }

    /**
     * Maakt de uitzendingen van een bron netjes: alleen bekende velden, tijden in ms, op volgorde, adressen alleen https.
     * Velden: titel, start, eind, tekst, beeld, audio (een eerdere uitzending om terug te luisteren), id.
     */
    static JSONArray netjes(JSONArray ruw) throws Exception {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        for (int i = 0; ruw != null && i < ruw.length() && l.size() < MAX_PER_DAG; i++) {
            JSONObject r = ruw.optJSONObject(i);
            if (r == null) continue;
            String titel = kort(r.optString("titel"), MAX_TITEL);
            long start = r.optLong("start"), eind = r.optLong("eind");
            if (titel.isEmpty() || start <= 0) continue;
            if (eind <= start) eind = 0;
            JSONObject o = new JSONObject().put("titel", titel).put("start", start);
            if (eind > 0) o.put("eind", eind);
            String tekst = kort(r.optString("tekst"), MAX_TEKST);
            if (!tekst.isEmpty()) o.put("tekst", tekst);
            if (https(r.optString("beeld"))) o.put("beeld", r.optString("beeld"));
            if (https(r.optString("audio"))) o.put("audio", r.optString("audio"));
            String id = r.optString("id");
            o.put("id", id.matches("[A-Za-z0-9._:-]{1,80}") ? id : (start + ":" + Integer.toHexString(titel.hashCode())));
            l.add(o);
        }
        java.util.Collections.sort(l, (a, b) -> Long.compare(a.optLong("start"), b.optLong("start")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    static boolean https(String u) { return u != null && u.length() < 2000 && u.matches("(?i)https://[a-z0-9.-]+(:\\d+)?(/\\S*)?"); }

    static String kort(String s, int max) {
        if (s == null) return "";
        s = s.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").replaceAll("[ \\t]+", " ").trim();
        return s.length() > max ? s.substring(0, max - 1).trim() + "…" : s;
    }

    /** De bron bij een soort; null als die (nog) niet gebouwd is. */
    static Bron bron(String soort) {
        return null; // BNR volgt zodra bekend is hoe bnr.nl en Omny de gids en uitzendingen leveren
    }

    /** Antwoord voor de interface: {soort, naam, datum, items} of {fout}. */
    static JSONObject gids(String naam, String url, String datum) throws Exception {
        JSONObject r = new JSONObject();
        String soort = bronVoor(naam, url);
        r.put("soort", soort).put("datum", datum == null ? "" : datum);
        if (soort.isEmpty()) return r.put("fout", "Voor deze zender is er (nog) geen gids");
        if (!datumOk(datum)) return r.put("fout", "Ongeldige datum");
        for (String[] s : SOORTEN) if (s[0].equals(soort)) r.put("naam", s[1]);
        Bron b = bron(soort);
        if (b == null) return r.put("fout", "De gids voor deze zender komt nog");
        return r.put("items", netjes(b.dag(datum)));
    }
}
