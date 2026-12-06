package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Podcasts: zoeken (Apple Podcasts-zoekdienst, zonder account), populair in Nederland, abonnementen,
 * afleveringen uit de feed van de maker, en per aflevering waar je was. Alles blijft op de telefoon.
 */
final class Podcasts {
    private Podcasts() { }

    static final int MAX_EPISODES = 500;
    static final long FEED_MAX = 25L * 1024 * 1024;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("podcast", Context.MODE_PRIVATE); }
    static File dir(Context c) { File d = new File(c.getFilesDir(), "podcasts"); d.mkdirs(); return d; }

    static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format(java.util.Locale.ROOT, "%02x", h[i]));
            return b.toString();
        } catch (Exception e) { return Integer.toHexString(s.hashCode()); }
    }

    static String podId(String feedUrl) { return "p" + hash(feedUrl.trim()); }
    static String epKey(String url) { return "e" + hash(url.trim()); }
    /** Sleutel van een aflevering: podcast + guid (blijft gelijk als het audio-adres wisselt), anders het adres. */
    static String epKey(String feedUrl, PodcastFeed.Episode e) {
        return e.guid.isEmpty() || e.guid.equals(e.url) ? epKey(e.url) : "e" + hash(feedUrl.trim() + "|" + e.guid.trim());
    }
    static boolean validKey(String k) { return k != null && k.matches("e[0-9a-f]{16}"); }

    /** Eén schrijf-thread voor de podcastbestanden (niet op de hoofdthread, en nooit twee tegelijk). */
    static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(App.veilig(r), "podcast-io"));
    /** Alvast inlezen (alleen lezen) op een eigen draad: houdt het schrijven van voortgang op IO niet op. */
    static final java.util.concurrent.ExecutorService WARM = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(App.veilig(r), "podcast-warm"); t.setPriority(Thread.MIN_PRIORITY); return t; });
    /** Eén slot per feed (een bijwerkronde en het openen van dezelfde podcast mogen niet door elkaar schrijven). */
    static final java.util.concurrent.ConcurrentHashMap<String, Object> FEED_LOCKS = new java.util.concurrent.ConcurrentHashMap<>();
    static final java.util.concurrent.atomic.AtomicBoolean REFRESHING = new java.util.concurrent.atomic.AtomicBoolean();

    static boolean httpUrl(String u) { return u != null && (u.startsWith("https://") || u.startsWith("http://")); }

    // ---------- netwerk ----------

    /** GET met de eigen User-Agent; volgt doorverwijzingen (ook http ↔ https, wat Java zelf niet doet). */
    static HttpURLConnection open(String url, int timeout) throws Exception {
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            if (!httpUrl(u)) throw new Exception("Ongeldig adres");
            HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(timeout);
            h.setReadTimeout(timeout);
            h.setRequestProperty("User-Agent", Radio.UA);
            h.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, application/json, */*");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                h.disconnect();
                if (loc == null) throw new Exception("HTTP " + code);
                u = new URL(new URL(u), loc).toString();
                continue;
            }
            if (code != 200) { h.disconnect(); throw new Exception(code == 404 ? "Niet (meer) gevonden" : "HTTP " + code); }
            return h;
        }
        throw new Exception("Te veel doorverwijzingen");
    }

    static String getText(String url, int timeout, int max) throws Exception {
        HttpURLConnection h = open(url, timeout);
        try (InputStream in = new PodcastFeed.Limited(h.getInputStream(), max)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } finally { h.disconnect(); }
    }

    // ---------- zoeken ----------

    static JSONObject slimResult(JSONObject r) throws Exception {
        String art = r.optString("artworkUrl600", r.optString("artworkUrl100", ""));
        return new JSONObject().put("feed", r.optString("feedUrl")).put("title", r.optString("collectionName", r.optString("trackName")))
                .put("author", r.optString("artistName")).put("image", art).put("genre", r.optString("primaryGenreName"))
                .put("count", r.optInt("trackCount")).put("id", podId(r.optString("feedUrl")));
    }

    static JSONArray search(String q) throws Exception {
        String url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=40&country=NL&term=" + URLEncoder.encode(q.trim(), "UTF-8");
        JSONArray in = new JSONObject(getText(url, 15000, 3_000_000)).optJSONArray("results"), out = new JSONArray();
        if (in != null) for (int i = 0; i < in.length(); i++) {
            JSONObject r = in.optJSONObject(i);
            if (r != null && httpUrl(r.optString("feedUrl"))) out.put(slimResult(r));
        }
        return out;
    }

    /** Populaire podcasts in Nederland (twaalf uur bewaard). */
    static JSONArray top(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        if (System.currentTimeMillis() - p.getLong("topAt", 0) < 12 * 3600_000L) {
            try { return new JSONArray(p.getString("top", "[]")); } catch (Exception ignored) { }
        }
        JSONArray chart = new JSONObject(getText("https://rss.applemarketingtools.com/api/v2/nl/podcasts/top/40/podcasts.json", 15000, 2_000_000))
                .getJSONObject("feed").getJSONArray("results");
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < chart.length(); i++) { String id = chart.getJSONObject(i).optString("id"); if (id.matches("\\d+")) ids.append(ids.length() > 0 ? "," : "").append(id); }
        JSONArray look = new JSONObject(getText("https://itunes.apple.com/lookup?entity=podcast&country=NL&id=" + ids, 15000, 3_000_000)).optJSONArray("results");
        java.util.Map<String, JSONObject> byId = new java.util.HashMap<>();
        if (look != null) for (int i = 0; i < look.length(); i++) { JSONObject r = look.optJSONObject(i); if (r != null) byId.put(String.valueOf(r.optLong("collectionId")), r); }
        JSONArray out = new JSONArray();
        for (int i = 0; i < chart.length(); i++) {
            JSONObject r = byId.get(chart.getJSONObject(i).optString("id"));
            if (r != null && httpUrl(r.optString("feedUrl"))) out.put(slimResult(r));
        }
        if (out.length() > 0) p.edit().putString("top", out.toString()).putLong("topAt", System.currentTimeMillis()).apply();
        return out;
    }

    // ---------- feeds ----------

    static File cacheFile(Context c, String id) { return new File(dir(c), Restore.safeId(id, "p") + ".json"); }

    static JSONObject readJson(File f) { try { return f.isFile() ? new JSONObject(Contacts.readText(f, false)) : null; } catch (Exception e) { return null; } }

    static JSONObject epJsonKey(String key, PodcastFeed.Episode e) throws Exception {
        return new JSONObject().put("key", key).put("guid", e.guid).put("title", e.title).put("url", e.url).put("type", e.type)
                .put("date", e.date).put("dur", e.dur).put("image", e.image).put("desc", e.desc).put("n", e.number).put("s", e.season).put("ch", e.chapters).put("size", e.size);
    }

    /** Feed ophalen en bewaren. Geeft {pod:{…}, items:[…], t}. */
    static JSONObject fetch(Context c, String feedUrl) throws Exception { // niet synchronized: netwerk mag andere aanroepen niet ophouden
        if (!httpUrl(feedUrl)) throw new Exception("Ongeldig feed-adres");
        String id0 = podId(feedUrl);
        Object lock = FEED_LOCKS.computeIfAbsent(id0, k -> new Object());
        synchronized (lock) { return fetchLocked(c, feedUrl); }
    }

    private static JSONObject fetchLocked(Context c, String feedUrl) throws Exception {
        VERGETEN.remove(podId(feedUrl)); // een ontvolging van vóór deze fetch is al verwerkt
        HttpURLConnection h = open(feedUrl, 20000);
        PodcastFeed.Feed f;
        String ct = h.getContentType(), cs = null;
        if (ct != null) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)charset=\\s*\"?([A-Za-z0-9._-]+)").matcher(ct); if (m.find()) cs = m.group(1); }
        // Ruim lezen en daarna de nieuwste houden: sommige feeds staan met de oudste bovenaan
        try (InputStream in = new PodcastFeed.Limited(h.getInputStream(), FEED_MAX)) { f = PodcastFeed.parse(in, MAX_EPISODES * 4, cs); }
        finally { h.disconnect(); }
        String id = podId(feedUrl);
        JSONObject pod = new JSONObject().put("id", id).put("feed", feedUrl).put("title", f.title.isEmpty() ? "Podcast" : f.title).put("author", f.author)
                .put("image", f.image).put("desc", f.desc).put("link", f.link);
        JSONArray items = new JSONArray();
        List<PodcastFeed.Episode> l = new ArrayList<>(f.items);
        Collections.sort(l, (x, y) -> Long.compare(y.date, x.date)); // nieuwste eerst
        // Sommige feeds geven meerdere afleveringen dezelfde guid: die krijgen allemaal het audio-adres als sleutel
        // (anders delen ze hun plek, en schuift de sleutel door naar elke nieuwe aflevering)
        java.util.Map<String, Integer> guidCount = new java.util.HashMap<>();
        for (PodcastFeed.Episode e : l) { Integer k = guidCount.get(e.guid); guidCount.put(e.guid, k == null ? 1 : k + 1); }
        java.util.Set<String> used = new java.util.HashSet<>();
        JSONObject lang = new JSONObject(); // de hele beschrijving van de nieuwste afleveringen waar de lijst alleen het begin van heeft
        for (PodcastFeed.Episode e : l) {
            if (!httpUrl(e.url)) continue;
            if (e.image.isEmpty()) e.image = f.image;
            String key = guidCount.get(e.guid) > 1 ? epKey(e.url) : epKey(feedUrl, e);
            if (!used.add(key)) continue; // twee keer hetzelfde bestand: één keer tonen
            items.put(epJsonKey(key, e));
            if (lang.length() < LANG_MAX && e.full.length() > e.desc.length()) lang.put(key, e.full);
            if (items.length() >= MAX_EPISODES) break;
        }
        bewaarLang(c, id, lang);
        long now = System.currentTimeMillis();
        JSONObject o = new JSONObject().put("pod", pod).put("items", items).put("t", now);
        File cf = cacheFile(c, id);
        String sum = hash(pod.toString() + "\n" + items.toString());
        Object[] w = WRITTEN.get(id);
        if (w != null && sum.equals(w[0]) && cf.isFile() && (Long) w[1] == cf.lastModified() && (Long) w[2] == cf.length()) {
            FETCHED.put(id, now); // niets veranderd: het bestand (en wat daaruit gelezen is) blijft staan
        } else {
            Contacts.writeText(cf, o.toString(), false);
            WRITTEN.put(id, new Object[] { sum, cf.lastModified(), cf.length() });
            FETCHED.remove(id);
            LATEST.put(id, cf, latestFeed(pod, items)); // al in het geheugen: niet opnieuw lezen
        }
        naFetch(id);
        updateSub(c, pod, items);
        return o;
    }

    /** Wat fetch het laatst schreef: {hash van pod+items, lastModified, lengte}; zo wordt een ongewijzigde feed niet herschreven. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Object[]> WRITTEN = new java.util.concurrent.ConcurrentHashMap<>();
    /** Opgehaald maar ongewijzigd (dus niet herschreven): wanneer, voor "vers genoeg". */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> FETCHED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Uit de cache als die vers genoeg is (of het ophalen mislukt); anders opnieuw ophalen. */
    static JSONObject feed(Context c, String feedUrl, boolean force) throws Exception {
        String id = podId(feedUrl);
        JSONObject cached = readJson(cacheFile(c, id));
        Long fetched = FETCHED.get(id);
        long t = Math.max(cached == null ? 0 : cached.optLong("t"), fetched == null ? 0 : fetched);
        if (cached != null && fetched != null) cached.put("t", t);
        if (!force && cached != null && System.currentTimeMillis() - t < 30 * 60_000L) return cached;
        try { return fetch(c, feedUrl); }
        catch (Exception e) {
            if (cached == null) throw e;
            return cached.put("stale", e.getMessage() == null ? "Bijwerken lukt niet" : e.getMessage());
        }
    }

    /** Afleveringen met voortgang erbij (voor het scherm). */
    static JSONObject withProgress(Context c, JSONObject feed) throws Exception {
        JSONArray items = feed.optJSONArray("items");
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject e = items.getJSONObject(i), p = progressOf(c, e.optString("key"));
            if (p != null) e.put("pos", p.optLong("p")).put("done", p.optBoolean("done")).put("pd", p.optLong("d"));
        }
        JSONObject pod = feed.optJSONObject("pod");
        if (pod != null) feed.put("subscribed", isSub(c, pod.optString("id")));
        return feed;
    }

    // ---------- abonnementen ----------

    static File subsFile(Context c) { return new File(dir(c), "abonnementen.json"); }

    static synchronized JSONArray subs(Context c) {
        try { File f = subsFile(c); return f.isFile() ? new JSONArray(Contacts.readText(f, false)) : new JSONArray(); }
        catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void saveSubs(Context c, JSONArray a) throws Exception { Contacts.writeText(subsFile(c), a.toString(), false); }

    static boolean isSub(Context c, String id) {
        JSONArray a = subs(c);
        for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return true;
        return false;
    }

    static synchronized void subscribe(Context c, JSONObject pod) throws Exception {
        String feed = pod.optString("feed");
        if (!httpUrl(feed)) throw new Exception("Ongeldig feed-adres");
        String id = podId(feed);
        if (isSub(c, id)) return;
        JSONArray a = subs(c);
        JSONObject cached = readJson(cacheFile(c, id));
        long newest = 0;
        JSONArray items = cached == null ? null : cached.optJSONArray("items");
        if (items != null && items.length() > 0) newest = items.getJSONObject(0).optLong("date");
        a.put(new JSONObject().put("id", id).put("feed", feed).put("title", FeedText.clip(pod.optString("title"), 300)).put("author", FeedText.clip(pod.optString("author"), 200))
                .put("image", pod.optString("image")).put("added", System.currentTimeMillis()).put("seen", newest).put("newest", newest));
        saveSubs(c, a);
    }

    // Niet synchronized: vergeten neemt het slot van de feed, en fetch houdt dat slot vast terwijl hij updateSub (klasseslot) aanroept.
    static void unsubscribe(Context c, String id) throws Exception {
        synchronized (Podcasts.class) {
            JSONArray a = subs(c), out = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) out.put(a.get(i));
            saveSubs(c, out);
        }
        forgetFetched(id);
    }

    /** Ontvolgd terwijl er misschien een fetch liep: die vergeet de feed aan het eind (naFetch), nog binnen zijn slot. */
    private static final java.util.Set<String> VERGETEN = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /**
     * Niet meer gevolgd: wat fetch over deze feed onthield, hoeft niet in het geheugen te blijven. Wacht niet op een fetch die
     * tegelijk loopt (de brug zou dan stilstaan), maar laat die het aan het eind vergeten, zodat hij het niet weer terugzet.
     */
    static void forgetFetched(String id) {
        if (id == null) return;
        if (FEED_LOCKS.containsKey(id)) VERGETEN.add(id);
        WRITTEN.remove(id); FETCHED.remove(id); LANG_GESCHREVEN.remove(id);
    }

    /** Aan het eind van een fetch (binnen het slot van de feed): is hij intussen ontvolgd, dan niets onthouden. */
    static void naFetch(String id) { if (VERGETEN.remove(id)) { WRITTEN.remove(id); FETCHED.remove(id); LANG_GESCHREVEN.remove(id); } }

    /**
     * Alleen onthouden voor gevolgde feeds (zoals LATEST.retain): feeds die alleen bekeken zijn, gaan weer uit het geheugen,
     * behalve zolang ze net (binnen het half uur van feed) zonder wijziging opgehaald zijn; anders haalt het scherm ze meteen opnieuw.
     */
    static void retainFetched(java.util.Set<String> ids, long now) {
        java.util.Set<String> keys = new java.util.HashSet<>(WRITTEN.keySet());
        keys.addAll(FETCHED.keySet());
        for (String id : keys) {
            if (ids.contains(id)) continue;
            Long t = FETCHED.get(id);
            if (t != null && now - t < 30 * 60_000L) continue;
            WRITTEN.remove(id); FETCHED.remove(id);
        }
    }
    static boolean remembersFetch(String id) { return WRITTEN.containsKey(id) || FETCHED.containsKey(id); }

    /** Na ophalen: titel, plaatje en nieuwste aflevering van het abonnement bijwerken. */
    static synchronized void updateSub(Context c, JSONObject pod, JSONArray items) throws Exception {
        JSONArray a = subs(c);
        boolean changed = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i);
            if (!s.optString("id").equals(pod.optString("id"))) continue;
            s.put("title", pod.optString("title")).put("author", pod.optString("author")).put("image", pod.optString("image"));
            long newest = items.length() > 0 ? items.getJSONObject(0).optLong("date") : 0;
            // Nog nooit bijgewerkt (gevolgd vóór het laden, of na terugzetten): alles wat er nu is, telt niet als nieuw
            if (!s.has("checked") && s.optLong("seen") == 0) s.put("seen", newest);
            int fresh = 0;
            for (int k = 0; k < items.length(); k++) if (items.getJSONObject(k).optLong("date") > s.optLong("seen")) fresh++;
            s.put("newest", newest).put("fresh", fresh).put("checked", System.currentTimeMillis());
            // Reclame overslaan kan alleen met hoofdstukken: hoeveel van de nieuwste afleveringen die meegeven (voor het schaartje)
            int van = Math.min(items.length(), 10), hs = 0;
            for (int k = 0; k < van; k++) if (!items.getJSONObject(k).optString("ch").isEmpty()) hs++;
            s.put("hs", hs).put("hsVan", van);
            changed = true;
        }
        if (changed) saveSubs(c, a);
    }

    /** Afleveringen van deze podcast gezien: de teller "nieuw" op nul. */
    static synchronized void seen(Context c, String id) throws Exception {
        JSONArray a = subs(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i);
            if (s.optString("id").equals(id)) s.put("seen", Math.max(s.optLong("newest"), s.optLong("seen"))).put("fresh", 0);
        }
        saveSubs(c, a);
    }

    // ---------- nieuwe afleveringen van alles wat je volgt ----------

    /** De omgezette feeds (zonder beschrijvingen) per podcast; bijgehouden door fetch, anders gelezen als het bestand veranderde. */
    static final PodcastLatest.Cache LATEST = new PodcastLatest.Cache();

    /** Een bewaarde feed omzetten naar wat "Nieuwe afleveringen" nodig heeft: de nieuwste PER_POD, zonder beschrijving. */
    static PodcastLatest.Feed latestFeed(JSONObject pod, JSONArray items) {
        List<PodcastLatest.Ep> eps = new ArrayList<>();
        if (items != null) for (int i = 0; i < items.length() && eps.size() < PodcastLatest.PER_POD; i++) {
            JSONObject e = items.optJSONObject(i);
            if (e == null || !validKey(e.optString("key")) || !httpUrl(e.optString("url"))) continue;
            eps.add(new PodcastLatest.Ep(e.optString("key"), e.optString("guid"), FeedText.clip(e.optString("title"), 400), e.optString("url"), e.optString("type"),
                    e.optString("image"), e.optLong("date"), e.optLong("dur")));
        }
        JSONObject p = pod == null ? new JSONObject() : pod;
        return new PodcastLatest.Feed(p.optString("title"), p.optString("author"), p.optString("image"), p.optString("link"), eps);
    }

    static PodcastLatest.Feed loadLatest(File f) {
        JSONObject o = readJson(f);
        return o == null ? null : latestFeed(o.optJSONObject("pod"), o.optJSONArray("items"));
    }

    private static PodcastLatest.Feed latestOf(Context c, String id) { return LATEST.get(id, cacheFile(c, id), Podcasts::loadLatest); }

    private static List<PodcastLatest.Sub> latestSubs(Context c) {
        JSONArray a = subs(c);
        List<PodcastLatest.Sub> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (s != null) out.add(new PodcastLatest.Sub(s.optString("id"), s.optString("feed"), s.optString("title"), s.optString("author"), s.optString("image"), s.optLong("seen")));
        }
        return out;
    }

    /** Afleveringen die je uit "Nieuwe afleveringen" (of Verder luisteren) haalde: die komen daar niet terug. */
    static synchronized java.util.Set<String> latestHidden(Context c) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String k : prefs(c).getString("latestHidden", "").split(",")) if (validKey(k)) out.add(k);
        return out;
    }

    static synchronized void hideLatest(Context c, String key) {
        if (!validKey(key)) return;
        List<String> l = new ArrayList<>();
        for (String k : prefs(c).getString("latestHidden", "").split(",")) if (validKey(k) && !k.equals(key)) l.add(k);
        l.add(key);
        while (l.size() > 400) l.remove(0); // de oudste gaan eruit (die zijn dan toch al te oud voor "nieuw")
        prefs(c).edit().putString("latestHidden", android.text.TextUtils.join(",", l)).apply();
    }

    /**
     * De nieuwste afleveringen die je nog niet beluisterde, van alle podcasts die je volgt: [{ep, pod}], nieuwste eerst.
     * Alleen uit de bewaarde feeds (geen netwerk); bijwerken doet refreshAll op de achtergrond. Zie PodcastLatest.pick.
     */
    static JSONArray latest(Context c, int limit) {
        List<PodcastLatest.Sub> subs = latestSubs(c);
        final Context app = c;
        List<PodcastLatest.Pick> picks = PodcastLatest.pick(subs, id -> latestOf(app, id), key -> {
            JSONObject p = progressOf(app, key);
            return p == null ? null : new PodcastLatest.Prog(p.optLong("p"), p.optLong("d"), p.optBoolean("done"));
        }, latestHidden(c), System.currentTimeMillis(), Math.max(1, Math.min(100, limit)));
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (PodcastLatest.Sub s : subs) ids.add(s.id);
        LATEST.retain(ids); // niet meer gevolgd: uit het geheugen
        retainFetched(ids, System.currentTimeMillis());
        JSONArray out = new JSONArray();
        for (PodcastLatest.Pick p : picks) {
            try {
                PodcastLatest.Ep e = p.ep;
                JSONObject ep = new JSONObject().put("key", e.key).put("guid", e.guid).put("title", e.title).put("url", e.url).put("type", e.type)
                        .put("image", e.image).put("date", e.date).put("dur", e.dur).put("isNew", p.isNew);
                if (p.prog != null) ep.put("pos", p.prog.pos).put("pd", p.prog.dur);
                JSONObject pod = new JSONObject().put("id", p.sub.id).put("feed", p.sub.feed).put("title", p.title()).put("author", p.author())
                        .put("image", PodcastLatest.first(p.sub.image, p.feed.image, "")).put("link", p.feed.link);
                out.put(new JSONObject().put("ep", ep).put("pod", pod));
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Hele beschrijvingen per podcast (sleutel → tekst), alleen van de nieuwste LANG_MAX afleveringen die langer zijn dan de lijst
     *  bewaart. In de cache: af te leiden, komt bij het volgende ophalen terug. */
    static final int LANG_MAX = 100;
    static File langFile(Context c, String id) {
        File d = new File(c.getCacheDir(), "podcast-beschrijving"); d.mkdirs();
        return new File(d, Restore.safeId(id, "p") + ".json");
    }
    /** Wat bewaarLang het laatst schreef (hash), zodat een ongewijzigde feed het bestand niet steeds herschrijft. */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> LANG_GESCHREVEN = new java.util.concurrent.ConcurrentHashMap<>();
    static void bewaarLang(Context c, String id, JSONObject lang) {
        try {
            File f = langFile(c, id);
            if (lang.length() == 0) { f.delete(); LANG_GESCHREVEN.remove(id); return; }
            String tekst = lang.toString(), sum = hash(tekst);
            if (sum.equals(LANG_GESCHREVEN.get(id)) && f.isFile()) return;
            Contacts.writeText(f, tekst, false);
            LANG_GESCHREVEN.put(id, sum);
        } catch (Throwable e) { App.log(c, "PODCAST", "beschrijving bewaren mislukt: " + e.getClass().getSimpleName()); }
    }

    /** Beschrijving van één aflevering: de hele tekst als die er is, anders het begin uit de bewaarde feed
     *  (pas als je erom vraagt; de lijst Nieuwe afleveringen heeft hem niet bij zich). */
    static String epDesc(Context c, String podId, String key) {
        if (podId == null || podId.isEmpty() || !validKey(key)) return "";
        JSONObject heel = readJson(langFile(c, podId));
        if (heel != null && !heel.optString(key).isEmpty()) return FeedText.clip(heel.optString(key), PodcastFeed.LANG);
        JSONObject o = readJson(cacheFile(c, podId));
        JSONArray items = o == null ? null : o.optJSONArray("items");
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject e = items.optJSONObject(i);
            if (e != null && key.equals(e.optString("key"))) return FeedText.clip(e.optString("desc"), PodcastFeed.LANG);
        }
        return "";
    }

    private static volatile long warmedAt;

    /** Alvast inlezen (op de achtergrond), zodat Podcasts openen niet op het lezen van grote feeds hoeft te wachten. */
    static void warmLatestSoon(Context c) {
        long now = System.currentTimeMillis();
        if (now - warmedAt < 60_000L) return;
        warmedAt = now;
        final Context app = c.getApplicationContext();
        WARM.execute(() -> {
            try { for (PodcastLatest.Sub s : latestSubs(app)) latestOf(app, s.id); }
            catch (Throwable t) { App.log(app, "PODCAST", "alvast inlezen: " + t.getMessage()); }
        });
    }

    /** Alle abonnementen bijwerken (oudste controle eerst). Geeft het aantal nieuwe afleveringen. */
    static int refreshAll(Context c) {
        if (!REFRESHING.compareAndSet(false, true)) return -1; // loopt al
        try {
            prefs(c).edit().putLong("refreshedAt", System.currentTimeMillis()).apply(); // meteen: niet opnieuw starten bij elke keer openen
            java.util.Map<String, Long> voor = PodcastMelding.stand(subs(c));
            int n = refreshAllLocked(c);
            if (!MainActivity.visible) PodcastMelding.meld(c, voor); // met de app open zie je het al
            try { PodcastDownloads.autoQueue(c); } catch (Exception e) { App.log(c, "PODCAST", "vanzelf downloaden: " + e.getMessage()); }
            return n;
        } finally { REFRESHING.set(false); }
    }

    private static int refreshAllLocked(Context c) {
        JSONArray a = subs(c);
        int fresh = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (s == null) continue;
            try { fetch(c, s.optString("feed")); } catch (Exception e) { App.log(c, "PODCAST", "bijwerken mislukt: " + AppData.safeMsg(e, e.getClass().getSimpleName())); }
        }
        JSONArray b = subs(c);
        for (int i = 0; i < b.length(); i++) fresh += b.optJSONObject(i).optInt("fresh");
        return fresh;
    }

    // ---------- voortgang en verder luisteren ----------

    static File progressFile(Context c) { return new File(dir(c), "voortgang.json"); }
    static File recentFile(Context c) { return new File(dir(c), "verder.json"); }

    /** Voortgang in het geheugen; schrijven gebeurt op de achtergrond (hooguit om de paar seconden). */
    private static JSONObject progCache;
    private static boolean progDirty;
    private static final Object PROG = new Object();

    private static JSONObject progLoaded(Context c) {
        if (progCache == null) {
            try { File f = progressFile(c); progCache = f.isFile() ? new JSONObject(Contacts.readText(f, false)) : new JSONObject(); }
            catch (Exception e) { progCache = new JSONObject(); }
        }
        return progCache;
    }

    /** Kopie van alles (voor backup). */
    static JSONObject progress(Context c) {
        synchronized (PROG) { try { return new JSONObject(progLoaded(c).toString()); } catch (Exception e) { return new JSONObject(); } }
    }

    /** Eén aflevering (kopie), of null. */
    static JSONObject progressOf(Context c, String key) {
        synchronized (PROG) {
            JSONObject p = progLoaded(c).optJSONObject(key == null ? "" : key);
            try { return p == null ? null : new JSONObject(p.toString()); } catch (Exception e) { return null; }
        }
    }

    /** Plek bewaren (ms). done = helemaal beluisterd. Snel: het bestand wordt op de achtergrond geschreven. */
    static void saveProgress(Context c, String key, long pos, long dur, boolean done) {
        if (!validKey(key)) return;
        synchronized (PROG) {
            JSONObject p = progLoaded(c);
            try { put(p, key, pos, dur, done, System.currentTimeMillis()); trim(p); } catch (Exception ignored) { }
        }
        scheduleWrite(c);
        if (done) wisDownload(c, key); // beluisterd: download weg (als dat zo is ingesteld)
    }

    /**
     * Beluisterd door de drempel (PodcastAf): telt als beluisterd, maar de plek blijft bewaard in "af" (verder met de
     * mediaknop of de widget gaat daar verder). wis = de download mag weg (Rene liet de aflevering los: stoppen, iets
     * anders); bij een pauze nog niet, want hij kan hem hervatten.
     */
    static void saveAf(Context c, String key, long pos, long dur, boolean wis) {
        if (!validKey(key)) return;
        synchronized (PROG) {
            JSONObject p = progLoaded(c);
            try { put(p, key, 0, dur, true, System.currentTimeMillis()); p.getJSONObject(key).put("af", Math.max(0, pos)); trim(p); } catch (Exception ignored) { }
        }
        scheduleWrite(c);
        if (wis) wisDownload(c, key);
    }

    /** Beluisterd: de download weg (als dat zo is ingesteld en hij niet speelt). */
    static void wisDownload(Context c, String key) {
        final Context app = c.getApplicationContext();
        IO.execute(() -> { try { if (PodcastDownloads.played(app, key)) MainActivity.jsAll("onPodDl", ""); } catch (Throwable ignored) { } });
    }

    /** Waar verder luisteren begint: de bewaarde plek; beluisterd door de drempel = daar ("af"), anders vooraan. Zuiver. */
    static long startVan(JSONObject saved) {
        if (saved == null) return 0;
        return Math.max(0, saved.optBoolean("done") ? saved.optLong("af") : saved.optLong("p"));
    }

    private static void put(JSONObject p, String key, long pos, long dur, boolean done, long t) throws Exception {
        p.put(key, new JSONObject().put("p", done ? 0 : Math.max(0, pos)).put("d", Math.max(0, dur)).put("done", done).put("t", t));
    }

    /** Hooguit 3000 bewaren: de oudste gaan weg. */
    private static void trim(JSONObject p) {
        if (p.length() <= 3000) return;
        List<String> keys = new ArrayList<>();
        for (Iterator<String> it = p.keys(); it.hasNext(); ) keys.add(it.next());
        final JSONObject pp = p;
        Collections.sort(keys, (x, y) -> Long.compare(pp.optJSONObject(x) == null ? 0 : pp.optJSONObject(x).optLong("t"), pp.optJSONObject(y) == null ? 0 : pp.optJSONObject(y).optLong("t")));
        int drop = Math.min(keys.size(), p.length() - 2500);
        for (int i = 0; i < drop; i++) p.remove(keys.get(i));
    }

    private static void scheduleWrite(Context c) {
        synchronized (PROG) {
            if (progDirty) return; // er staat al een schrijfbeurt klaar
            progDirty = true;
        }
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) { } // wijzigingen even verzamelen
            String snap;
            synchronized (PROG) { progDirty = false; snap = progCache == null ? null : progCache.toString(); }
            if (snap != null) try { Contacts.writeText(progressFile(app), snap, false); } catch (Exception ignored) { }
        });
    }

    static synchronized JSONArray recent(Context c) {
        try { File f = recentFile(c); return f.isFile() ? new JSONArray(Contacts.readText(f, false)) : new JSONArray(); }
        catch (Exception e) { return new JSONArray(); }
    }

    /** Bovenaan "Verder luisteren" zetten. */
    /** Op de achtergrond (schrijft een bestand). */
    static void touchRecent(Context c, JSONObject ep, JSONObject pod) {
        final Context app = c.getApplicationContext();
        IO.execute(() -> touchRecentNow(app, ep, pod));
    }

    static synchronized void touchRecentNow(Context c, JSONObject ep, JSONObject pod) {
        try {
            JSONArray a = recent(c), out = new JSONArray();
            String key = ep.optString("key");
            out.put(new JSONObject().put("ep", ep).put("pod", pod).put("t", System.currentTimeMillis()));
            for (int i = 0; i < a.length() && out.length() < 30; i++) {
                JSONObject r = a.optJSONObject(i);
                if (r != null && !key.equals(r.optJSONObject("ep") == null ? "" : r.optJSONObject("ep").optString("key"))) out.put(r);
            }
            Contacts.writeText(recentFile(c), out.toString(), false);
        } catch (Exception ignored) { }
    }

    static synchronized void removeRecent(Context c, String key) {
        try {
            JSONArray a = recent(c), out = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = a.optJSONObject(i);
                if (r != null && !key.equals(r.optJSONObject("ep") == null ? "" : r.optJSONObject("ep").optString("key"))) out.put(r);
            }
            Contacts.writeText(recentFile(c), out.toString(), false);
        } catch (Exception ignored) { }
    }

    /** Verder luisteren: recent gestarte afleveringen die nog niet af zijn, met hun plek. */
    static JSONArray continueList(Context c) throws Exception {
        JSONArray a = recent(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject r = a.getJSONObject(i), ep = r.optJSONObject("ep");
            if (ep == null) continue;
            JSONObject p = progressOf(c, ep.optString("key"));
            if (p != null && p.optBoolean("done")) continue;
            ep.put("pos", p == null ? 0 : p.optLong("p")).put("pd", p == null ? 0 : p.optLong("d"));
            out.put(r);
        }
        return out;
    }

    // ---------- Hierna (wachtrij) ----------

    static File queueFile(Context c) { return new File(dir(c), "hierna.json"); }

    static synchronized JSONArray queue(Context c) {
        try { File f = queueFile(c); return f.isFile() ? new JSONArray(Contacts.readText(f, false)) : new JSONArray(); }
        catch (Exception e) { return new JSONArray(); }
    }

    private static synchronized void saveQueue(Context c, JSONArray a) {
        try { Contacts.writeText(queueFile(c), a.toString(), false); } catch (Exception ignored) { }
    }

    private static String keyOf(JSONObject r) { JSONObject e = r == null ? null : r.optJSONObject("ep"); return e == null ? "" : e.optString("key"); }

    /** Toevoegen (achteraan, of vooraan = "als volgende"). Staat hij er al, dan verplaatst hij. Hooguit 200. */
    static synchronized int queueAdd(Context c, JSONObject ep, JSONObject pod, boolean next) throws Exception {
        String key = ep.optString("key");
        if (!validKey(key) || !httpUrl(ep.optString("url"))) throw new Exception("Deze aflevering kan niet in Hierna");
        JSONArray a = queue(c), out = new JSONArray();
        JSONObject item = new JSONObject().put("ep", ep).put("pod", pod == null ? new JSONObject() : pod);
        if (next) out.put(item);
        for (int i = 0; i < a.length(); i++) { JSONObject r = a.optJSONObject(i); if (r != null && !key.equals(keyOf(r))) out.put(r); }
        if (!next) out.put(item);
        while (out.length() > 200) out.remove(out.length() - 1);
        saveQueue(c, out);
        return out.length();
    }

    static synchronized void queueRemove(Context c, String key) {
        if (key == null) return;
        JSONArray a = queue(c), out = new JSONArray();
        boolean hit = false;
        for (int i = 0; i < a.length(); i++) { JSONObject r = a.optJSONObject(i); if (r != null && !key.equals(keyOf(r))) out.put(r); else hit = true; }
        if (hit) saveQueue(c, out);
    }

    static synchronized void queueMove(Context c, int from, int to) {
        JSONArray a = queue(c);
        if (from < 0 || from >= a.length()) return;
        to = Math.max(0, Math.min(a.length() - 1, to));
        java.util.List<Object> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.opt(i));
        l.add(to, l.remove(from));
        saveQueue(c, new JSONArray(l));
    }

    static synchronized void queueMoveKey(Context c, String key, int to) {
        JSONArray a = queue(c);
        for (int i = 0; i < a.length(); i++) if (keyOf(a.optJSONObject(i)).equals(key)) { queueMove(c, i, to); return; }
    }

    static synchronized void queueClear(Context c) { saveQueue(c, new JSONArray()); }

    /**
     * Volgende aflevering (vegen op de hoes, ⏭): eerst Hierna; anders de volgende van dezelfde podcast. {ep, pod} of null.
     */
    static JSONObject next(Context c, JSONObject ep, JSONObject pod) { return nextFor(c, PodcastNa.PODCAST, ep, pod, true, true); }

    /**
     * Wat er na deze aflevering komt, volgens de instelling (PodcastNa): Hierna, dan (bij "podcast" en "nieuw") een
     * aflevering van dezelfde podcast en (bij "nieuw") daarna een van een andere podcast; welke staat in PodcastVolgende.
     * take = uit Hierna halen (afspelen); anders alleen kijken (voor "Daarna" in de speler). {ep, pod, via} of null.
     */
    static JSONObject nextFor(Context c, String mode, JSONObject ep, JSONObject pod, boolean take) { return nextFor(c, mode, ep, pod, take, false); }

    /** zelf = Rene drukt op ⏭: ook als er niet vanzelf in dezelfde podcast verder gaat, de volgende van die podcast. */
    private static JSONObject nextFor(Context c, String mode, JSONObject ep, JSONObject pod, boolean take, boolean zelf) {
        mode = PodcastNa.norm(mode);
        if (PodcastNa.STOP.equals(mode)) return null;
        String cur = ep == null ? "" : ep.optString("key");
        try {
            JSONObject q = take ? queuePopExcept(c, cur) : queuePeekExcept(c, cur);
            if (q != null) return q.put("via", PodcastNa.HIERNA);
            if (PodcastNa.HIERNA.equals(mode)) return null;
            JSONObject inst = PodcastOverslaan.lees(c);
            String ingesteld = PodcastNa.norm(prefs(c).getString("na", PodcastNa.STANDAARD));
            boolean doorTimer = zelf || !PodcastNa.PODCAST.equals(ingesteld) && !PodcastNa.NIEUW.equals(ingesteld);
            String andere = PodcastVolgende.andereVoor(mode, inst), podId = podIdVan(pod);
            Grens g = new Grens(c, inst, cur);
            JSONObject r = inPodcast(c, ep, pod, PodcastVolgende.binnenVoor(inst, podId, doorTimer), PodcastVolgende.STOP.equals(andere), g);
            if (r != null) return r.put("via", PodcastNa.PODCAST);
            if (PodcastVolgende.STOP.equals(andere)) return null;
            r = andere(c, andere, inst, podId, cur, g);
            if (r != null) return r.put("via", PodcastNa.NIEUW);
        } catch (Exception ignored) { }
        return null;
    }

    private static String podIdVan(JSONObject pod) { return pod == null ? "" : pod.optString("id", podId(pod.optString("feed"))); }

    /** Wat de speler nooit vanzelf kiest: beluisterd, zonder bruikbaar adres, de huidige, te oud, of zonder internet niet gedownload. */
    static final class Grens {
        private final Context c;
        private final String cur;
        private final int oudDagen;
        private final boolean alleenGedownload;
        private final long nu = System.currentTimeMillis();

        Grens(Context c, JSONObject inst, String cur) {
            this.c = c; this.cur = cur == null ? "" : cur;
            oudDagen = PodcastVolgende.oudDagen(inst == null ? 0 : inst.optInt("naOudDagen", 0));
            alleenGedownload = inst != null && inst.optBoolean("naOffline", false) && !ModelDownloadService.online(c);
        }

        boolean mag(JSONObject e) {
            if (e == null || cur.equals(e.optString("key")) || !httpUrl(e.optString("url"))) return false;
            if (PodcastVolgende.teOud(e.optLong("date"), nu, oudDagen)) return false;
            JSONObject p = progressOf(c, e.optString("key"));
            if (p != null && p.optBoolean("done")) return false;
            return !alleenGedownload || PodcastDownloads.localPath(c, e.optString("key")) != null;
        }
    }

    /** Een aflevering van een andere podcast (niet de huidige, en niet een die je per podcast uitzette). */
    private static JSONObject andere(Context c, String andere, JSONObject inst, String podId, String cur, Grens g) throws Exception {
        if (PodcastVolgende.RIJ.equals(andere)) return volgendeInRij(c, inst, podId, g);
        if (PodcastVolgende.VERDER.equals(andere)) {
            JSONArray a = continueList(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = a.optJSONObject(i);
                if (r != null && magVanAndere(inst, r.optJSONObject("pod"), podId) && g.mag(r.optJSONObject("ep"))) return r;
            }
        }
        boolean los = PodcastVolgende.WILLEKEURIG.equals(andere);
        JSONArray a = latest(c, los ? PodcastVolgende.WILLEKEURIG_UIT + 1 : 30);
        List<JSONObject> kan = new ArrayList<>();
        for (int i = 0; i < a.length() && kan.size() < PodcastVolgende.WILLEKEURIG_UIT; i++) {
            JSONObject r = a.optJSONObject(i);
            if (r == null || !magVanAndere(inst, r.optJSONObject("pod"), podId) || !g.mag(r.optJSONObject("ep"))) continue;
            if (!los) return r;
            kan.add(r);
        }
        int i = PodcastVolgende.willekeurig(kan.size(), cur);
        return i < 0 ? null : kan.get(i);
    }

    private static boolean magVanAndere(JSONObject inst, JSONObject pod, String podId) {
        String id = podIdVan(pod);
        return !id.isEmpty() && !id.equals(podId) && PodcastVolgende.vanzelf(inst, id);
    }

    /** De volgende podcast in de volgorde waarin je ze volgt: daar de nieuwste die je nog niet hoorde (bij "vanaf de oudste" de oudste). */
    private static JSONObject volgendeInRij(Context c, JSONObject inst, String podId, Grens g) throws Exception {
        JSONArray subs = subs(c);
        int at = -1;
        for (int i = 0; i < subs.length(); i++) if (podId.equals(subs.optJSONObject(i).optString("id"))) { at = i; break; }
        for (int i : PodcastVolgende.rij(subs.length(), at)) {
            JSONObject s = subs.optJSONObject(i);
            String id = s == null ? "" : s.optString("id");
            if (id.isEmpty() || !PodcastVolgende.vanzelf(inst, id)) continue;
            JSONObject feed = readJson(cacheFile(c, id));
            final JSONArray items = feed == null ? null : feed.optJSONArray("items");
            if (items == null) continue;
            int k = PodcastVolgende.beginIndex(items.length(), PodcastVolgende.binnenVoor(inst, id, false), n -> g.mag(items.optJSONObject(n)));
            if (k < 0) continue;
            JSONObject fp = feed.optJSONObject("pod"), pod = new JSONObject();
            for (String x : new String[]{"id", "feed", "title", "author", "image", "link"}) {
                String v = s.optString(x, "");
                if (v.isEmpty() && fp != null) v = fp.optString(x, "");
                if (!v.isEmpty()) pod.put(x, v);
            }
            return new JSONObject().put("ep", items.getJSONObject(k)).put("pod", pod);
        }
        return null;
    }

    /** Eerste uit Hierna die niet de huidige is (die hoort er niet meer in): weghalen en teruggeven. */
    private static synchronized JSONObject queuePopExcept(Context c, String cur) {
        JSONArray a = queue(c);
        while (a.length() > 0) {
            JSONObject r = a.optJSONObject(0);
            a.remove(0);
            if (r != null && r.optJSONObject("ep") != null && !keyOf(r).equals(cur)) { saveQueue(c, a); return r; }
        }
        saveQueue(c, a);
        return null;
    }

    private static synchronized JSONObject queuePeekExcept(Context c, String cur) throws Exception {
        JSONArray a = queue(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject r = a.optJSONObject(i);
            if (r != null && r.optJSONObject("ep") != null && !keyOf(r).equals(cur)) return new JSONObject(r.toString());
        }
        return null;
    }

    /**
     * Een aflevering van dezelfde podcast, zoals binnen zegt (PodcastVolgende); terugval = ook de andere kant op.
     * Uit de bewaarde lijst (geen netwerk).
     */
    private static JSONObject inPodcast(Context c, JSONObject ep, JSONObject pod, String binnen, boolean terugval, Grens g) throws Exception {
        if (ep == null || pod == null || PodcastVolgende.NIET.equals(binnen)) return null;
        JSONObject feed = readJson(cacheFile(c, podIdVan(pod)));
        final JSONArray items = feed == null ? null : feed.optJSONArray("items");
        if (items == null) return null;
        String key = ep.optString("key");
        int at = -1;
        for (int i = 0; i < items.length(); i++) if (key.equals(items.getJSONObject(i).optString("key"))) { at = i; break; }
        int i = PodcastVolgende.binnenIndex(items.length(), at, binnen, terugval, k -> g.mag(items.optJSONObject(k)));
        return i < 0 ? null : new JSONObject().put("ep", items.getJSONObject(i)).put("pod", pod);
    }

    // ---------- snelkoppeling naar een podcast ----------

    /**
     * Tik op een podcast-snelkoppeling: de aflevering waar je in bezig was (uit Verder luisteren), anders de
     * nieuwste die je nog niet hebt beluisterd (uit de bewaarde lijst, of even ophalen), anders de nieuwste.
     */
    static String playFromShortcut(Context c, JSONObject pod) {
        try {
            String feed = pod.optString("feed");
            if (!httpUrl(feed)) return "Deze snelkoppeling werkt niet meer";
            JSONArray r = continueList(c);
            for (int i = 0; i < r.length(); i++) {
                JSONObject e = r.getJSONObject(i), p = e.optJSONObject("pod");
                if (p != null && feed.equals(p.optString("feed")) && e.optJSONObject("ep") != null) return startFromShortcut(c, e.getJSONObject("ep"), p);
            }
            JSONObject f = feed(c, feed, false);
            JSONArray items = f.optJSONArray("items");
            if (items == null || items.length() == 0) return "Geen afleveringen gevonden";
            JSONObject pick = items.getJSONObject(0);
            for (int i = 0; i < items.length(); i++) {
                JSONObject e = items.getJSONObject(i), p = progressOf(c, e.optString("key"));
                if (p == null || !p.optBoolean("done")) { pick = e; break; }
            }
            return startFromShortcut(c, pick, f.optJSONObject("pod") == null ? pod : f.getJSONObject("pod"));
        } catch (java.io.IOException e) {
            return "Podcast laden lukt niet (geen internet?)";
        } catch (Exception e) {
            return e.getMessage() == null ? "Afspelen lukt niet" : "Afspelen lukt niet: " + e.getMessage();
        }
    }

    /** Zoals podPlay in de brug: geldige sleutel, uit Hierna, op de Chromecast als er gecast wordt; speelt hij al, dan niets. */
    private static String startFromShortcut(Context c, JSONObject ep, JSONObject podIn) throws Exception {
        if (!httpUrl(ep.optString("url"))) return "Deze aflevering heeft geen geldig adres";
        if (!validKey(ep.optString("key"))) ep.put("key", epKey(ep.optString("url")));
        JSONObject pod = new JSONObject(); // klein houden (geen beschrijving in "laatst" en de recente lijst)
        for (String k : new String[]{"id", "feed", "title", "author", "image", "link"}) if (podIn.has(k)) pod.put(k, podIn.opt(k));
        String key = ep.optString("key");
        if (Cast.active()) {
            Player.Now now = Cast.now();
            if (now != null && now.playing && key.equals(now.key)) return null;
            queueRemove(c, key);
            Cast.load(Cast.fromEpisode(c, ep, pod, false));
            return null;
        }
        String cur = PodcastService.ep, st = PodcastService.status;
        if (cur != null && ("playing".equals(st) || "connecting".equals(st))) {
            try { if (key.equals(new JSONObject(cur).optString("key"))) return null; } catch (Exception ignored) { }
        }
        queueRemove(c, key);
        PodcastService.send(c, PodcastService.PLAY, new JSONObject().put("ep", ep).put("pod", pod).toString());
        return null;
    }

    // ---------- backup ----------

    /**
     * Voor Alles back-uppen (instellingen): abonnementen (met vanzelf downloaden), voortgang en wat je beluisterde,
     * Verder luisteren, Hierna, weggehaalde nieuwe afleveringen, de laatst gespeelde aflevering, snelheid en de
     * downloadinstellingen.
     */
    static JSONObject backupJson(Context c) throws Exception {
        JSONObject o = new JSONObject().put("subs", subs(c)).put("progress", progress(c)).put("speed", prefs(c).getFloat("speed", 1f))
                .put("recent", recent(c)).put("queue", queue(c)).put("hidden", prefs(c).getString("latestHidden", ""))
                .put("dl", new JSONObject().put("wifiOnly", PodcastDownloads.wifiOnly(c)).put("autoDelete", PodcastDownloads.autoDelete(c))
                        .put("periode", PodcastDownloads.periode(c)).put("periodeWelke", PodcastDownloads.periodeAlle(c) ? "alle" : "gekozen")
                        .put("periodeDagen", PodcastDownloads.periodeDagen(c)).put("bewaarDagen", PodcastDownloads.bewaarDagen(c)).put("maxMb", PodcastDownloads.maxMb(c))
                        .put("bijwerkenUur", PodcastDownloads.bijwerkenUur(c)));
        String last = prefs(c).getString("last", null);
        if (last != null) o.put("last", last);
        if (PodcastOverslaan.bestand(c).isFile()) o.put("overslaan", PodcastOverslaan.lees(c)); // reclame, begin en einde overslaan
        return o;
    }

    /** Een aflevering uit een backup: alleen bekende velden van het juiste soort (dit gaat later het scherm in). */
    static JSONObject cleanEp(JSONObject e) {
        try {
            if (e == null || !validKey(e.optString("key")) || !httpUrl(e.optString("url"))) return null;
            JSONObject o = new JSONObject();
            for (String k : new String[]{"key", "guid", "title", "url", "type", "image", "desc"}) if (e.has(k)) o.put(k, FeedText.clip(e.optString(k), "desc".equals(k) ? 1500 : 2000));
            for (String k : new String[]{"date", "dur", "n", "s"}) if (e.opt(k) instanceof Number) o.put(k, ((Number) e.opt(k)).longValue());
            if (!o.optString("image").isEmpty() && !httpUrl(o.optString("image"))) o.put("image", "");
            return o;
        } catch (Exception ex) { return null; }
    }

    static JSONObject cleanPod(JSONObject p) {
        try {
            JSONObject o = new JSONObject();
            if (p == null) return o;
            for (String k : new String[]{"id", "feed", "title", "author", "image", "link"}) if (p.has(k)) o.put(k, FeedText.clip(p.optString(k), 2000));
            for (String k : new String[]{"feed", "image", "link"}) if (!o.optString(k).isEmpty() && !httpUrl(o.optString(k))) o.remove(k);
            if (o.has("id") && !o.optString("id").matches("p[0-9a-f]{16}")) o.remove("id");
            return o;
        } catch (Exception ex) { return new JSONObject(); }
    }

    /** Lijst [{ep, pod, t?}] uit een backup, opgeschoond; hooguit max. */
    static JSONArray cleanList(JSONArray in, int max) {
        JSONArray out = new JSONArray();
        if (in == null) return out;
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int i = 0; i < in.length() && out.length() < max; i++) {
            JSONObject r = in.optJSONObject(i);
            JSONObject ep = cleanEp(r == null ? null : r.optJSONObject("ep"));
            if (ep == null || !keys.add(ep.optString("key"))) continue;
            try {
                JSONObject x = new JSONObject().put("ep", ep).put("pod", cleanPod(r.optJSONObject("pod")));
                if (r.opt("t") instanceof Number) x.put("t", ((Number) r.opt("t")).longValue());
                out.put(x);
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Terugzetten: abonnementen samenvoegen (bestaande blijven), voortgang alleen waar die nog niet bekend is. */
    static synchronized int restore(Context c, JSONObject o) throws Exception {
        if (o == null) return 0;
        int n = 0;
        JSONArray in = o.optJSONArray("subs");
        if (in != null) for (int i = 0; i < in.length(); i++) {
            JSONObject s = in.optJSONObject(i);
            if (s == null || !httpUrl(s.optString("feed"))) continue;
            if (!isSub(c, podId(s.optString("feed")))) {
                subscribe(c, new JSONObject().put("feed", s.optString("feed")).put("title", s.optString("title")).put("author", s.optString("author"))
                        .put("image", httpUrl(s.optString("image")) ? s.optString("image") : ""));
                if (s.optBoolean("dl")) try { PodcastDownloads.setAuto(c, podId(s.optString("feed")), true); } catch (Exception ignored) { } // vanzelf downloaden
                else if (s.optBoolean("dlUit")) try { PodcastDownloads.setAuto(c, podId(s.optString("feed")), false); } catch (Exception ignored) { } // bewust niet
                n++;
            }
        }
        // Verder luisteren en Hierna: alleen als die hier nog leeg zijn (niets wat je al deed overschrijven)
        JSONArray rec = cleanList(o.optJSONArray("recent"), 30);
        if (rec.length() > 0 && recent(c).length() == 0) { Contacts.writeText(recentFile(c), rec.toString(), false); n += rec.length(); }
        JSONArray q = cleanList(o.optJSONArray("queue"), 200);
        if (q.length() > 0 && queue(c).length() == 0) { saveQueue(c, q); n += q.length(); }
        // Weggehaalde nieuwe afleveringen samenvoegen
        String hid = o.optString("hidden", "");
        if (!hid.isEmpty()) {
            List<String> l = new ArrayList<>();
            for (String k : prefs(c).getString("latestHidden", "").split(",")) if (validKey(k) && !l.contains(k)) l.add(k);
            List<String> old = new ArrayList<>();
            for (String k : hid.split(",")) if (validKey(k) && !l.contains(k) && !old.contains(k)) old.add(k);
            l.addAll(0, old); // de teruggezette vooraan (= het oudste eind), in hun eigen volgorde
            while (l.size() > 400) l.remove(0);
            prefs(c).edit().putString("latestHidden", android.text.TextUtils.join(",", l)).apply();
        }
        SharedPreferences.Editor pe = prefs(c).edit();
        boolean pch = false;
        if (o.has("speed") && !prefs(c).contains("speed")) {
            double sp = o.optDouble("speed", 1);
            if (sp >= 0.5 && sp <= 3) { pe.putFloat("speed", (float) sp); pch = true; }
        }
        String last = o.optString("last", "");
        if (!last.isEmpty() && !prefs(c).contains("last")) {
            try {
                JSONObject l = new JSONObject(last), ep = cleanEp(l.optJSONObject("ep"));
                if (ep != null) { pe.putString("last", new JSONObject().put("ep", ep).put("pod", cleanPod(l.optJSONObject("pod"))).toString()); pch = true; }
            } catch (Exception ignored) { }
        }
        if (pch) pe.apply();
        JSONObject dl = o.optJSONObject("dl");
        if (dl != null) {
            SharedPreferences dp = PodcastDownloads.prefs(c);
            SharedPreferences.Editor de = dp.edit();
            if (dl.has("wifiOnly") && !dp.contains("wifiOnly")) de.putBoolean("wifiOnly", dl.optBoolean("wifiOnly", true));
            if (dl.has("autoDelete") && !dp.contains("autoDelete")) de.putBoolean("autoDelete", dl.optBoolean("autoDelete", true));
            // Vanzelf downloaden over een periode: per instelling, alleen wat hier nog niet gekozen is
            JSONObject per = new JSONObject();
            for (String k : new String[]{"periode", "periodeWelke", "periodeDagen", "bewaarDagen", "maxMb", "bijwerkenUur"}) if (dl.has(k) && !dp.contains(k)) try { per.put(k, dl.get(k)); } catch (Exception ignored) { }
            PodcastDownloads.zetPeriode(de, per);
            de.apply();
        }
        // Overslaan (reclame, begin en einde): alleen als hier nog niets ingesteld is
        JSONObject ov = o.optJSONObject("overslaan");
        if (ov != null && !PodcastOverslaan.bestand(c).isFile()) try { PodcastOverslaan.bewaar(c, ov); PodcastService.instellingenGewijzigd(); } catch (Exception ignored) { }
        JSONObject pr = o.optJSONObject("progress");
        if (pr != null) {
            long now = System.currentTimeMillis();
            synchronized (PROG) {
                JSONObject p = progLoaded(c);
                for (Iterator<String> it = pr.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject v = pr.optJSONObject(k);
                    if (!validKey(k) || v == null || p.has(k)) continue;
                    long t = v.optLong("t"); // de oorspronkelijke datum houden, zodat het opruimen de juiste weggooit
                    put(p, k, v.optLong("p"), v.optLong("d"), v.optBoolean("done"), t > 0 && t <= now ? t : now - 1);
                }
                trim(p);
            }
            scheduleWrite(c);
        }
        return n;
    }

    /** Kleine tekst-hulp (geen eigen bestand waard). */
    static final class FeedText {
        static String clip(String s, int max) { return s == null ? "" : s.length() > max ? s.substring(0, max) : s; }
    }
}
