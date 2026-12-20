package nl.rene.tools;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;

/**
 * Eén keer na een nieuwe versie: titels en beschrijvingen die de app al bewaarde (gevolgde podcasts, Verder luisteren,
 * Hierna, downloads, de slaaptimer en de opgehaalde feeds) met de verbeterde PodcastFeed.tekens opnieuw netjes maken,
 * zodat &amp;eacute; en een afgekapt Oekra&amp;iuml ook in oude kopieën goed staan. Elk bestand onder het slot van wie het
 * schrijft. De keer staat in de prefs van Podcasts ("tekens", niet in backups): na terugzetten gebeurt het opnieuw.
 */
final class PodcastTekens {
    private PodcastTekens() { }

    static final int VERSIE = 2;
    private static final String[] VELDEN = {"title", "author", "desc", "podTitle"};

    static void herstel(Context c) {
        try {
            if (Podcasts.prefs(c).getInt("tekens", 0) >= VERSIE) return;
            int n = 0;
            synchronized (Podcasts.class) {
                for (String naam : new String[]{"abonnementen.json", "verder.json", "hierna.json"}) n += bestand(new File(Podcasts.dir(c), naam));
            }
            synchronized (PodcastDownloads.class) { n += bestand(PodcastDownloads.indexFile(c)); }
            synchronized (PodcastSlaap.LOCK) { n += bestand(PodcastSlaap.bestand(c)); }
            File[] fs = Podcasts.dir(c).listFiles();
            if (fs != null) for (File f : fs) {
                String nm = f.getName();
                if (!nm.endsWith(".json")) continue; // alleen de opgehaalde feeds (Podcasts.cacheFile: pod en items)
                JSONObject o = Podcasts.readJson(f);
                JSONObject pod = o == null ? null : o.optJSONObject("pod");
                if (pod == null || o.optJSONArray("items") == null) continue;
                Object slot = Podcasts.FEED_LOCKS.computeIfAbsent(pod.optString("id"), k -> new Object());
                synchronized (slot) { n += bestand(f); }
            }
            // De hele beschrijvingen staan in de cache en komen bij het volgende ophalen terug: met oude tekens weg
            File[] lang = new File(c.getCacheDir(), "podcast-beschrijving").listFiles();
            if (lang != null) for (File f : lang) {
                try { if (TekstBestand.lees(f, false).indexOf('&') >= 0 && f.delete()) n++; } catch (Exception ignored) { }
            }
            // De laatst gespeelde aflevering (speler na een herstart)
            String last = Podcasts.prefs(c).getString("last", null);
            if (last != null && last.indexOf('&') >= 0) {
                try { JSONObject l = new JSONObject(last); if (loop(l, 0)) { Podcasts.prefs(c).edit().putString("last", l.toString()).apply(); n++; } } catch (Exception ignored) { }
            }
            Podcasts.prefs(c).edit().putInt("tekens", VERSIE).apply();
            if (n > 0) App.log(c, "PODCAST", "tekens hersteld in " + n + " bestanden");
        } catch (Throwable t) {
            App.log(c, "PODCAST", "tekens herstellen mislukt: " + t.getClass().getSimpleName());
        }
    }

    /** 1 als het bestand veranderde. */
    private static int bestand(File f) {
        try {
            if (!f.isFile()) return 0;
            String tekst = TekstBestand.lees(f, false);
            if (tekst.indexOf('&') < 0) return 0;
            Object o = tekst.trim().startsWith("[") ? new JSONArray(tekst) : new JSONObject(tekst);
            if (!loop(o, 0)) return 0;
            TekstBestand.schrijf(f, o.toString(), false);
            return 1;
        } catch (Exception e) { return 0; }
    }

    /** Alle titels en beschrijvingen in het object (ook dieper) netjes maken; true = er veranderde iets. */
    private static boolean loop(Object o, int diepte) throws Exception {
        if (diepte > 6) return false;
        boolean anders = false;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) anders |= loop(a.opt(i), diepte + 1);
        } else if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            for (String v : VELDEN) {
                Object w = j.opt(v);
                if (w instanceof String && ((String) w).indexOf('&') >= 0) {
                    String n = PodcastFeed.tekens((String) w);
                    if (!n.equals(w)) { j.put(v, n); anders = true; }
                }
            }
            Iterator<String> it = j.keys();
            java.util.List<String> ks = new java.util.ArrayList<>();
            while (it.hasNext()) ks.add(it.next());
            for (String k : ks) { Object w = j.opt(k); if (w instanceof JSONObject || w instanceof JSONArray) anders |= loop(w, diepte + 1); }
        }
        return anders;
    }
}
