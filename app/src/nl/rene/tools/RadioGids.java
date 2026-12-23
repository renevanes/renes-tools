package nl.rene.tools;

import nl.rene.kern.Taal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Radiogids (wens van Rene, 19-12-2026): per zender wat er vandaag was, nu is en hierna komt, terug in de eigen opname
 * ({@link Timeshift}) en bij een soort zender met een officiële bron de eerdere uitzendingen om terug te luisteren
 * (BNR: hun podcasts op Omny; NPO Radio 1: de gids en hele uitzendingen van nporadio1.nl). Zelf een weekschema
 * invullen wilde Rene niet, en bnr.nl lezen verbieden de voorwaarden van BNR.
 * Zuiver deel zonder Android, zodat het op een gewone JVM getest kan worden.
 */
final class RadioGids {

    private RadioGids() { }

    /**
     * Vaste soorten zenders: id, naam, patroon op de genormaliseerde naam, patroon op het stream-adres, Omny-organisatie,
     * site met een gids van de NPO ("" = geen gids van de zender zelf).
     */
    static final String[][] SOORTEN = {
            {"bnr", "BNR Nieuwsradio", "^bnr(nieuwsradio)?$|^bnrnieuws", "(^|[./])bnr\\.|/bnr[-_]?(nieuwsradio)?[-_./]|bnrnieuwsradio",
                    "8257a063-6be9-42fa-b892-acd4013b1255", ""},
            {"npo1", "NPO Radio 1", "^nporadio1(?![0-9])", "(omroep\\.nl|npo[a-z0-9.-]*)/(.*/)?radio1(?![0-9])", "", "https://www.nporadio1.nl"},
    };

    static final int MAX_TITEL = 120, MAX_TEKST = 600, MAX_CLIPS = 100, MAX_PROGRAMMAS = 200;
    /** Keuzes voor de opnamebuffer (minuten); standaard een uur. */
    static final int[] BUFFER_MIN = {30, 60, 120, 180};
    static final int BUFFER_STANDAARD = 60;
    /** Hoeveel van de naam en het adres van een zender meetellen bij het herkennen (een echt adres is veel korter). */
    static final int MAX_NAAM = 200, MAX_ADRES = 2048;
    static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    /** De soort van een zender ("" = geen vaste soort). */
    static String bronVoor(String naam, String url) {
        // Begrensd vóór de zoekpatronen: een adres uit de zenderlijst heeft geen vaste lengte
        String n = naam == null ? "" : Tekst.kap(naam, MAX_NAAM).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String u = url == null ? "" : Tekst.kap(url, MAX_ADRES).toLowerCase(Locale.ROOT);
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

    /** De site met de gids van de NPO voor deze soort ("" = geen). */
    static String npoSite(String soort) {
        for (String[] s : SOORTEN) if (s[0].equals(soort)) return s[5];
        return "";
    }

    /* ---------- Gids van de NPO (nporadio1.nl: de gegevens staan in de pagina, __NEXT_DATA__) ---------- */

    static final int MAX_DAG = 60;
    /** Hoeveel dagen de gids terug kan (wens van Rene, 22-12-2026: minstens gisteren, liefst een week) */
    static final int DAGEN_TERUG = 7;

    /**
     * De dag van de gids, terug dagen vóór vandaag, als {jaar, maand, dag} in Nederland. Een dag van Oorboekje loopt van
     * 06:00 tot 06:00 (vanUur 6): om 03:00 is "vandaag" dus nog de dag ervoor; de NPO rekent van 00:00 (vanUur 0).
     */
    static int[] gidsDag(long nu, int terug, int vanUur) {
        java.util.GregorianCalendar c = new java.util.GregorianCalendar(NL, Locale.ROOT);
        c.setTimeInMillis(nu);
        // Wandklok, niet verstreken tijd: op de dag van de zomer- of wintertijd begint de dag ook om 06:00
        if (c.get(java.util.Calendar.HOUR_OF_DAY) < vanUur) c.add(java.util.Calendar.DATE, -1);
        c.add(java.util.Calendar.DATE, -Math.max(0, Math.min(DAGEN_TERUG, terug)));
        return new int[]{c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH)};
    }

    /** Het adres van een eerdere dag: NPO /gids/jjjj/mm/dd, Oorboekje /<zender>/dd-mm-jjjj. */
    static String npoDagPad(int[] d) { return String.format(Locale.ROOT, "/gids/%04d/%02d/%02d", d[0], d[1], d[2]); }
    static String oorDagPad(String slug, int[] d) { return String.format(Locale.ROOT, "/%s/%02d-%02d-%04d", slug, d[2], d[1], d[0]); }
    static String iso(int[] d) { return String.format(Locale.ROOT, "%04d-%02d-%02d", d[0], d[1], d[2]); }
    static final java.util.TimeZone NL = java.util.TimeZone.getTimeZone("Europe/Amsterdam");
    /** Pad van een hele uitzending: /uitzendingen/<programma>/<uuid>/<naam> */
    static final String NPO_PAD = "/uitzendingen/[a-z0-9-]{1,80}/" + UUID + "/[a-z0-9-]{1,120}";

    static boolean npoPadOk(String pad) { return pad != null && pad.matches(NPO_PAD); }

    /** De JSON in &lt;script id="__NEXT_DATA__"&gt; van een pagina van de NPO; null = niet gevonden. */
    static JSONObject nextData(String html) {
        if (html == null) return null;
        int i = html.indexOf("id=\"__NEXT_DATA__\"");
        if (i < 0) return null;
        int b = html.indexOf('>', i), e = b < 0 ? -1 : html.indexOf("</script>", b);
        if (e < 0) return null;
        try { return new JSONObject(html.substring(b + 1, e)); } catch (Exception x) { return null; }
    }

    /** Wandklok in Nederland (d-m-jjjj en uu:mm) naar ms; -1 = onleesbaar. Dag 32 = de eerste van de volgende maand. */
    static long nlMs(int j, int m, int d, int u, int min) {
        if (m < 1 || m > 12 || d < 1 || d > 32 || u < 0 || u > 24 || min < 0 || min > 59) return -1;
        java.util.GregorianCalendar c = new java.util.GregorianCalendar(NL, Locale.ROOT);
        c.clear();
        c.set(j, m - 1, d, 0, 0, 0);
        c.set(java.util.Calendar.HOUR_OF_DAY, u == 24 ? 0 : u);
        c.set(java.util.Calendar.MINUTE, min);
        if (u == 24) c.add(java.util.Calendar.DATE, 1);
        return c.getTimeInMillis();
    }

    /**
     * De programma's van vandaag uit de gids van de NPO: van, tot (ms), naam, wie, beeld, pad (de hele uitzending, als die
     * er is). Op volgorde; een programma dat na middernacht eindigt, eindigt de dag erna.
     */
    static JSONArray npoGids(String html) throws Exception {
        JSONObject d = nextData(html);
        JSONObject pp = d == null ? null : d.optJSONObject("props");
        pp = pp == null ? null : pp.optJSONObject("pageProps");
        JSONArray a = pp == null ? null : pp.optJSONArray("programmes");
        java.util.regex.Matcher dm = java.util.regex.Pattern.compile("(\\d{1,2})-(\\d{1,2})-(\\d{4})").matcher(pp == null ? "" : pp.optString("todayString"));
        if (a == null || !dm.matches()) throw new WebHaal.Fout(Taal.T("De gids is niet te lezen"));
        int dag = Integer.parseInt(dm.group(1)), maand = Integer.parseInt(dm.group(2)), jaar = Integer.parseInt(dm.group(3));
        java.util.regex.Pattern tijd = java.util.regex.Pattern.compile("\\s*(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})\\s*");
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        for (int i = 0; i < a.length() && l.size() < MAX_DAG; i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            java.util.regex.Matcher m = tijd.matcher(p.optString("fromToTime"));
            String naam = kort(p.optString("name"), MAX_TITEL).replace('\n', ' ');
            if (!m.matches() || naam.isEmpty()) continue;
            long van = nlMs(jaar, maand, dag, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            long tot = nlMs(jaar, maand, dag, Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
            if (van < 0 || tot < 0) continue;
            if (tot <= van) tot = nlMs(jaar, maand, dag + 1, Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
            if (tot <= van || tot - van > 24 * 3600_000L) continue;
            JSONObject o = new JSONObject().put("van", van).put("tot", tot).put("naam", naam);
            String wie = kort(p.optString("presenters"), MAX_TITEL).replace('\n', ' ');
            if (!wie.isEmpty()) o.put("wie", wie);
            if (https(p.optString("imageUrl"))) o.put("beeld", p.optString("imageUrl"));
            if (npoPadOk(p.optString("url"))) o.put("pad", p.optString("url"));
            l.add(o);
        }
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.optLong("van"), y.optLong("van")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    /** Een hele uitzending van de NPO: titel, audio (https), start (ms), dur (s), beeld, tekst; null = (nog) niet online. */
    static JSONObject npoUitzending(String html) throws Exception {
        JSONObject d = nextData(html);
        JSONObject pp = d == null ? null : d.optJSONObject("props");
        pp = pp == null ? null : pp.optJSONObject("pageProps");
        JSONObject rb = pp == null ? null : pp.optJSONObject("radioBroadcast");
        if (rb == null) throw new WebHaal.Fout(Taal.T("De gids is niet te lezen"));
        JSONArray as = rb.optJSONArray("showAssets");
        String audio = "";
        for (int i = 0; as != null && i < as.length() && audio.isEmpty(); i++) {
            JSONObject pl = as.optJSONObject(i) == null ? null : as.optJSONObject(i).optJSONObject("player");
            JSONArray ps = pl == null ? null : pl.optJSONArray("parameters");
            for (int k = 0; ps != null && k < ps.length(); k++) {
                JSONObject kv = ps.optJSONObject(k);
                if (kv != null && "progressive".equals(kv.optString("name")) && https(kv.optString("value"))) { audio = kv.optString("value"); break; }
            }
        }
        if (audio.isEmpty()) return null;
        long van = npoTijd(rb.optString("from")), tot = npoTijd(rb.optString("until"));
        JSONObject o = new JSONObject().put("titel", kort(rb.optString("name"), MAX_TITEL).replace('\n', ' ')).put("audio", audio)
                .put("start", Math.max(0, van)).put("dur", van > 0 && tot > van ? (tot - van) / 1000 : 0);
        if (https(rb.optString("imageUrl"))) o.put("beeld", rb.optString("imageUrl"));
        String tekst = kort(rb.optString("description"), MAX_TEKST);
        if (!tekst.isEmpty()) o.put("tekst", tekst);
        return o;
    }

    /** "2026-12-19 01:00:00" (wandklok in Nederland) naar ms; -1 = onleesbaar. */
    static long npoTijd(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})(:\\d{2})?").matcher(s == null ? "" : s.trim());
        if (!m.matches()) return -1;
        return nlMs(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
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

    /* ---------- Oorboekje (oorboekje.nl: programmering van alle Nederlandse zenders, door vrijwilligers bijgehouden) ---------- */

    static final String OOR = "https://www.oorboekje.nl";
    static final int MAX_ZENDERS = 200;

    /** De zenders van Oorboekje uit de startpagina: [{slug, naam}]. */
    static JSONArray oorZenders(String html) throws Exception {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "href=\"/([A-Za-z0-9-]{1,60})\"[^>]{0,300}class=\"pnZender[^\"]*\"[^>]{0,300}>\\s*<H3 class=\"kopZendernaam\">([^<]{1,80})</H3>",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html == null ? "" : html);
        JSONArray out = new JSONArray();
        java.util.Set<String> gezien = new java.util.HashSet<>();
        while (m.find() && out.length() < MAX_ZENDERS) {
            String naam = kort(ontsnap(m.group(2)), MAX_TITEL);
            if (naam.isEmpty() || !gezien.add(m.group(1))) continue;
            out.put(new JSONObject().put("slug", m.group(1)).put("naam", naam));
        }
        if (out.length() == 0) throw new WebHaal.Fout(Taal.T("De gids is niet te lezen"));
        return out;
    }

    static String normaal(String s) { return s == null ? "" : ontsnap(s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    /** Wat er achter een zendernaam mag staan zonder dat het een andere zender is: het formaat of de bitrate. */
    static final String NAAM_ACHTER = "(aac|mp3|hd|hq|fm|nl|live|stream|\\d{2,3}(kbps|k)?)+";

    /**
     * Welke zender van Oorboekje bij een zender hoort: dezelfde naam (zonder hoofdletters, spaties, tekens en wat tussen
     * haakjes staat), eventueel met alleen het formaat of de bitrate erachter (NPO Radio 1 AAC = NPO Radio 1). Een
     * themakanaal (Qmusic Non-stop, Sky Radio Lovesongs) is een andere zender. "" = geen.
     */
    static String oorKies(JSONArray zenders, String naam) {
        String n = normaal(naam == null ? "" : naam.replaceAll("\\([^)]{0,60}\\)|\\[[^\\]]{0,60}\\]", " ")), best = "";
        int lang = 0;
        for (int i = 0; zenders != null && i < zenders.length(); i++) {
            JSONObject z = zenders.optJSONObject(i);
            String o = z == null ? "" : normaal(z.optString("naam"));
            if (o.length() < 3 || !n.startsWith(o)) continue;
            String rest = n.substring(o.length());
            if (!rest.isEmpty() && (rest.length() > 20 || !rest.matches(NAAM_ACHTER) || (Character.isDigit(rest.charAt(0)) && Character.isDigit(o.charAt(o.length() - 1))))) continue;
            if (o.length() > lang) { lang = o.length(); best = z.optString("slug"); }
        }
        return best;
    }

    /** De programma's op de pagina van een zender: van, tot (ms), naam, tekst, herhaling; op volgorde. */
    static JSONArray oorDag(String html) throws Exception {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "<DIV class=\"pgProgramma\"[^>]{0,200}data-begin=\"(\\d{9,11})\" data-eind=\"(\\d{9,11})\"[^>]{0,50}>\\s*<H4[^>]{0,80}>(.{0,600}?)</H4>(\\s*<P[^>]{0,80}>(.{0,1500}?)</P>)?",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL).matcher(html == null ? "" : html);
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        java.util.Set<Long> gezien = new java.util.HashSet<>();
        while (m.find() && l.size() < MAX_DAG * 2) {
            long van = Long.parseLong(m.group(1)) * 1000, tot = Long.parseLong(m.group(2)) * 1000;
            if (tot <= van || tot - van > 24 * 3600_000L || !gezien.add(van)) continue;
            String kop = m.group(3);
            boolean herhaling = kop.toLowerCase(Locale.ROOT).contains("alt=\"herhaling\"");
            String naam = kort(ontsnap(kop.replaceAll("<[^>]{0,300}>", " ")), MAX_TITEL).replace('\n', ' ')
                    .replaceFirst("^\\d{1,2}:\\d{2}(\\s*-\\s*\\d{1,2}:\\d{2})?\\s+", "").trim();
            if (naam.isEmpty()) continue;
            JSONObject o = new JSONObject().put("van", van).put("tot", tot).put("naam", naam);
            String tekst = m.group(5) == null ? "" : kort(ontsnap(m.group(5).replaceAll("<[^>]{0,300}>", " ")), MAX_TEKST);
            if (!tekst.isEmpty()) o.put("tekst", tekst);
            if (herhaling) o.put("herhaling", true);
            l.add(o);
        }
        if (l.isEmpty()) throw new WebHaal.Fout(Taal.T("De gids is niet te lezen"));
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.optLong("van"), y.optLong("van")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    /** De gangbare HTML-tekens (&amp;nbsp; &amp;amp; &amp;#39; …) als tekst. */
    static String ontsnap(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        StringBuilder b = new StringBuilder();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("&(#\\d{1,6}|#x[0-9a-fA-F]{1,5}|nbsp|amp|lt|gt|quot|apos);").matcher(s);
        int i = 0;
        while (m.find()) {
            b.append(s, i, m.start());
            String e = m.group(1);
            int c = e.startsWith("#x") ? Integer.parseInt(e.substring(2), 16) : e.startsWith("#") ? Integer.parseInt(e.substring(1))
                    : e.equals("nbsp") ? ' ' : e.equals("amp") ? '&' : e.equals("lt") ? '<' : e.equals("gt") ? '>' : e.equals("quot") ? '"' : '\'';
            if (c > 0 && c < 0x110000 && !Character.isISOControl(c)) b.appendCodePoint(c == 0xa0 ? ' ' : c);
            i = m.end();
        }
        return b.append(s.substring(i)).toString();
    }
}
