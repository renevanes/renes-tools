package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Radiogids (wens van Rene, 19-12-2026): terug in de eigen opname ({@link Timeshift}) en bij een soort zender met een
 * officiële bron (BNR: hun podcasts op Omny) de eerdere uitzendingen om terug te luisteren. Een weekschema is er
 * bewust niet (keuze van Rene, 19-12-2026: zelf invullen wilde hij niet, en bnr.nl lezen verbieden de voorwaarden van BNR).
 * Zuiver deel zonder Android, zodat het op een gewone JVM getest kan worden.
 */
final class RadioGids {

    private RadioGids() { }

    /** Vaste soorten zenders: id, naam, patroon op de genormaliseerde naam, patroon op het stream-adres, Omny-organisatie. */
    static final String[][] SOORTEN = {
            {"bnr", "BNR Nieuwsradio", "^bnr(nieuwsradio)?$|^bnrnieuws", "(^|[./])bnr\\.|/bnr[-_]?(nieuwsradio)?[-_./]|bnrnieuwsradio",
                    "8257a063-6be9-42fa-b892-acd4013b1255"},
    };

    static final int MAX_TITEL = 120, MAX_TEKST = 600, MAX_CLIPS = 100, MAX_PROGRAMMAS = 200;
    /** Keuzes voor de opnamebuffer (minuten); standaard een uur. */
    static final int[] BUFFER_MIN = {30, 60, 120, 180};
    static final int BUFFER_STANDAARD = 60;
    static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    /** De soort van een zender ("" = geen vaste soort). */
    static String bronVoor(String naam, String url) {
        String n = naam == null ? "" : naam.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        for (String[] s : SOORTEN) {
            if (!n.isEmpty() && n.matches(".*(" + s[2] + ").*")) return s[0];
            if (!u.isEmpty() && java.util.regex.Pattern.compile(s[3]).matcher(u).find()) return s[0];
        }
        return "";
    }

    static String naamVan(String soort) {
        for (String[] s : SOORTEN) if (s[0].equals(soort)) return s[1];
        return "";
    }

    static String omnyOrg(String soort) {
        for (String[] s : SOORTEN) if (s[0].equals(soort)) return s[4];
        return "";
    }

    /** Hoe groot de opnamebuffer wordt: minuten × de bitrate (128–512 kbps, onbekend 192), tussen 16 en 400 MB. */
    static int bufferBytes(int minuten, int kbps) {
        long rate = (kbps > 0 ? Math.max(128, Math.min(512, kbps)) : 192) * 125L; // onbekend: 192 kbps, liever iets te groot
        long b = minuten * 60L * rate + 512 * 1024;
        return (int) Math.max(16L << 20, Math.min(400L << 20, b));
    }

    /** Niet meer dan de helft van wat vrij is in de cache (minstens 16 MB). */
    static int bufferPast(int gewenst, long vrij) {
        if (vrij <= 0) return gewenst;
        return (int) Math.max(16L << 20, Math.min(gewenst, vrij / 2));
    }

    static int bufferMin(int gekozen) {
        for (int m : BUFFER_MIN) if (m == gekozen) return m;
        return BUFFER_STANDAARD;
    }

    /* ---------- Omny (officiële podcasts van BNR) ---------- */

    static String omnyProgrammasUrl(String org) { return "https://api.omny.fm/orgs/" + org + "/programs"; }

    static String omnyClipsUrl(String org, String programma, int n) {
        return "https://api.omny.fm/orgs/" + org + "/programs/" + programma + "/clips?pageSize=" + Math.max(1, Math.min(MAX_CLIPS, n));
    }

    /** De radioprogramma's van een organisatie: alleen het netwerk "… Live opgenomen" (hele uitzendingen en delen ervan). */
    static JSONArray omnyProgrammas(JSONObject r) throws Exception {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        JSONArray a = r == null ? null : r.optJSONArray("Programs");
        for (int i = 0; a != null && i < a.length() && l.size() < MAX_PROGRAMMAS; i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null || p.optBoolean("Hidden")) continue;
            String id = p.optString("Id").toLowerCase(Locale.ROOT), net = p.optString("Network").toLowerCase(Locale.ROOT);
            if (!id.matches(UUID) || !net.contains("live opgenomen")) continue;
            String naam = kort(p.optString("Name"), MAX_TITEL).replace('\n', ' ');
            if (naam.isEmpty()) continue;
            JSONObject o = new JSONObject().put("id", id).put("naam", naam);
            if (https(p.optString("ArtworkUrl"))) o.put("beeld", p.optString("ArtworkUrl"));
            l.add(o);
        }
        java.util.Collections.sort(l, (x, y) -> x.optString("naam").compareToIgnoreCase(y.optString("naam")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    /** Uitzendingen van een programma, nieuwste eerst: id, titel, start (ms), dur (s), audio, beeld, tekst. */
    static JSONArray omnyClips(JSONObject r) throws Exception {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        JSONArray a = r == null ? null : r.optJSONArray("Clips");
        for (int i = 0; a != null && i < a.length() && l.size() < MAX_CLIPS; i++) {
            JSONObject c = a.optJSONObject(i);
            if (c == null) continue;
            String audio = c.optString("AudioUrl"), id = c.optString("Id").toLowerCase(Locale.ROOT);
            long start = isoMs(c.optString("PublishedUtc"));
            String titel = kort(c.optString("Title"), MAX_TITEL).replace('\n', ' ');
            if (!https(audio) || !id.matches(UUID) || start <= 0 || titel.isEmpty()) continue;
            if (!"Public".equalsIgnoreCase(c.optString("Visibility", "Public"))) continue;
            JSONObject o = new JSONObject().put("id", id).put("titel", titel).put("start", start).put("audio", audio)
                    .put("dur", Math.max(0, Math.round(c.optDouble("DurationSeconds", 0))));
            if (https(c.optString("ImageUrl"))) o.put("beeld", c.optString("ImageUrl"));
            String tekst = kort(c.optString("Description"), MAX_TEKST);
            if (!tekst.isEmpty()) o.put("tekst", tekst);
            l.add(o);
        }
        java.util.Collections.sort(l, (x, y) -> Long.compare(y.optLong("start"), x.optLong("start")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    /** ISO-tijd van Omny ("2026-12-18T05:49:34.243Z", ook zonder of met meer cijfers achter de komma) naar ms; 0 = onleesbaar. */
    static long isoMs(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})(?:\\.(\\d{1,9}))?Z").matcher(s == null ? "" : s.trim());
        if (!m.matches()) return 0;
        java.util.GregorianCalendar c = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
        long ms = c.getTimeInMillis();
        if (m.group(7) != null) ms += Integer.parseInt((m.group(7) + "00").substring(0, 3));
        return ms;
    }

    static boolean https(String u) { return u != null && u.length() < 2000 && u.matches("(?i)https://[a-z0-9.-]+(:\\d+)?(/\\S*)?"); }

    static String kort(String s, int max) {
        if (s == null) return "";
        s = s.replaceAll("<[^>]{0,200}>", " ").replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").replaceAll("[ \\t]+", " ").trim();
        return s.length() > max ? s.substring(0, max - 1).trim() + "…" : s;
    }
}
