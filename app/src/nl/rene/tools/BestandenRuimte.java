package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Ruimte vrijmaken in Bestanden (wens van Rene, 23-12-2026): het zuivere deel, zonder Android. Eén ronde langs de opslag
 * geeft de grootste bestanden, dubbele bestanden (precies dezelfde inhoud: eerst op grootte, dan SHA-256) en oude bestanden
 * in Download en in de mediamappen van berichtenapps. Niet in Android/data en Android/obb (van andere apps), niet in de
 * prullenbak, niet door symbolische links en niet in de backup-map van Tools (daar horen dubbele en grote bestanden).
 *
 * Een ronde staat alleen in het geheugen. De interface noemt een bestand met zijn nummer in de ronde; vóór het weghalen
 * kijkt {@link #bestand} of het nog hetzelfde bestand is, en van dubbele bestanden blijft er altijd één over.
 */
final class BestandenRuimte {
    static final int MAX_GROOT = 100, MAX_GROEPEN = 300, MAX_PER_GROEP = 50, MAX_TOON = 3000;
    static final int MAX_MAPPEN = 100_000, MAX_STUKKEN = 100_000;
    /** Ouder dan zoveel maanden (keuzes), en dezelfde grenzen in dagen. */
    static final int[] MAANDEN = {1, 3, 6, 12, 24};
    static final int[] MAAND_DAGEN = {30, 91, 182, 365, 730};
    static final int STANDAARD_MAANDEN = 6;
    /** Vanaf welke grootte dubbele bestanden meedoen (kB). */
    static final int[] MIN_KB = {100, 1000, 10_000, 100_000};
    static final int STANDAARD_MIN_KB = 1000;
    /** Vanaf zoveel bestanden tegelijk één regel in de prullenbak in plaats van een regel per bestand. */
    static final int SAMEN_VANAF = 40;
    private static final int KOP = 64 * 1024;
    /** Zo lang telt een ronde; daarna eerst opnieuw zoeken. */
    static final long GELDIG_MS = Bestanden.DAG;

    private BestandenRuimte() { }

    static int maanden(int m) { for (int x : MAANDEN) if (x == m) return m; return STANDAARD_MAANDEN; }
    static int minKb(int k) { for (int x : MIN_KB) if (x == k) return k; return STANDAARD_MIN_KB; }

    /** Een opslag om langs te gaan; buiten = mappen die niet meedoen (de backup-map). */
    static final class Plek {
        final String id; final File root; final List<File> buiten;
        Plek(String id, File root, List<File> buiten) { this.id = id; this.root = root; this.buiten = buiten; }
    }

    /** Eén gevonden bestand: de plek (nummer in de lijst), het pad daarbinnen, grootte en datum. */
    static final class Stuk {
        final int plek; final String pad; final long s, t;
        int nr = -1; boolean weg;
        Stuk(int plek, String pad, long s, long t) { this.plek = plek; this.pad = pad; this.s = s; this.t = t; }
    }

    /** Oude bestanden bij elkaar: Download, of een mediamap van een berichtenapp. */
    static final class Groep {
        final int plek; final String map, soort; final List<Stuk> stukken = new ArrayList<>();
        Groep(int plek, String map, String soort) { this.plek = plek; this.map = map; this.soort = soort; }
    }

    /** Wat er onderweg te melden is: zoeken (aantal bekeken, 0) en vergelijken (bytes, totaal). */
    interface Kijk { void stap(String naam, long gedaan, long totaal); boolean stop(); }

    static final class Ronde {
        final List<Plek> plekken; final long nu;
        /** Zet de brug vóór de ronde in gebruik gaat, zodat nummer, onderdelen en bestanden altijd bij elkaar horen. */
        int nummer; JSONArray tools = new JSONArray();
        final List<Stuk> stukken = new ArrayList<>(); // alles wat in een lijst staat; het nummer is de plek in deze lijst
        final List<Stuk> groot = new ArrayList<>();
        final List<List<Stuk>> dubbel = new ArrayList<>();
        final List<Groep> oud = new ArrayList<>();
        long bestanden, bytes;
        boolean afgekapt, dubbelAfgekapt, gestopt;
        Ronde(List<Plek> plekken, long nu) { this.plekken = plekken; this.nu = nu; }

        private void noem(Stuk k) { if (k.nr < 0) { k.nr = stukken.size(); stukken.add(k); } }
        synchronized Stuk stuk(int nr) { return nr < 0 || nr >= stukken.size() ? null : stukken.get(nr); }
        synchronized void weg(Collection<Stuk> l) { for (Stuk k : l) k.weg = true; }

        private JSONObject json(Stuk k) throws org.json.JSONException {
            int p = k.pad.lastIndexOf('/');
            return new JSONObject().put("i", k.nr).put("plek", plekken.get(k.plek).id).put("n", k.pad.substring(p + 1))
                    .put("p", p < 0 ? "" : k.pad.substring(0, p)).put("d", false).put("s", k.s).put("t", k.t);
        }

        /** Voor de interface: wat er nu nog staat (zonder wat al weggehaald is). */
        synchronized JSONObject json() throws org.json.JSONException {
            JSONArray g = new JSONArray(), d = new JSONArray(), o = new JSONArray(), mnd = new JSONArray();
            for (int m : MAANDEN) mnd.put(m);
            for (Stuk k : groot) if (!k.weg) g.put(json(k));
            long winst = 0; int groepen = 0;
            for (int i = 0; i < dubbel.size(); i++) {
                List<Stuk> l = over(dubbel.get(i));
                if (l.size() < 2) continue;
                groepen++; winst += l.get(0).s * (l.size() - 1);
                if (d.length() >= MAX_GROEPEN) continue;
                JSONArray st = new JSONArray();
                for (Stuk k : l) st.put(json(k));
                d.put(new JSONObject().put("g", i).put("s", l.get(0).s).put("n", l.size()).put("stukken", st));
            }
            for (int i = 0; i < oud.size(); i++) {
                Groep gr = oud.get(i);
                JSONArray per = new JSONArray(); boolean iets = false;
                for (int m = 0; m < MAANDEN.length; m++) {
                    long n = 0, s = 0;
                    for (Stuk k : gr.stukken) if (!k.weg && ouder(k, m)) { n++; s += k.s; }
                    if (n > 0) iets = true;
                    per.put(new JSONArray().put(n).put(s));
                }
                if (iets) o.put(new JSONObject().put("g", i).put("plek", plekken.get(gr.plek).id).put("map", gr.map).put("soort", gr.soort).put("per", per));
            }
            return new JSONObject().put("t", nu).put("groot", g).put("dubbel", d).put("dubbelN", groepen).put("dubbelS", winst).put("oud", o)
                    .put("maanden", mnd).put("bestanden", bestanden).put("bytes", bytes)
                    .put("afgekapt", afgekapt).put("gestopt", gestopt).put("dubbelAfgekapt", dubbelAfgekapt);
        }
        private boolean ouder(Stuk k, int m) { return k.t > 0 && k.t <= nu - MAAND_DAGEN[m] * Bestanden.DAG; }

        /** De bestanden van een groep die ouder zijn dan zoveel maanden, de grootste eerst. */
        synchronized List<Stuk> oud(int g, int maanden) {
            List<Stuk> l = new ArrayList<>();
            if (g < 0 || g >= oud.size()) return l;
            int m = 0; for (int i = 0; i < MAANDEN.length; i++) if (MAANDEN[i] == maanden(maanden)) m = i;
            for (Stuk k : oud.get(g).stukken) if (!k.weg && ouder(k, m)) l.add(k);
            Collections.sort(l, GROOTSTE);
            return l;
        }
        synchronized JSONObject oudJson(int g, int maanden) throws org.json.JSONException {
            List<Stuk> l = oud(g, maanden);
            JSONArray a = new JSONArray(); long s = 0;
            for (Stuk k : l) { s += k.s; if (a.length() < MAX_TOON) a.put(json(k)); }
            return new JSONObject().put("items", a).put("n", l.size()).put("s", s);
        }

        /**
         * Wat er weg mag van een groep dubbele bestanden als houd blijft: alle andere, elk met het bestand dat blijft. Alleen als
         * houd in deze groep zit en er nog precies zo staat; anders niets (er blijft altijd één exemplaar over).
         */
        synchronized Map<Stuk, Stuk> dubbelWeg(int g, int houd) {
            Map<Stuk, Stuk> uit = new LinkedHashMap<>();
            if (g < 0 || g >= dubbel.size()) return uit;
            Stuk h = null;
            for (Stuk k : dubbel.get(g)) if (k.nr == houd && !k.weg) h = k;
            if (h == null || bestand(this, h) == null) return uit;
            for (Stuk k : dubbel.get(g)) if (k != h && !k.weg) uit.put(k, h);
            return uit;
        }
        /** Het hele verzoek [{g, houd}]: elke groep telt één keer, ook als hij er vaker in staat met een ander bestand dat blijft. */
        Map<Stuk, Stuk> dubbelWeg(JSONArray d) {
            Map<Stuk, Stuk> uit = new LinkedHashMap<>();
            java.util.Set<Integer> al = new java.util.HashSet<>();
            for (int i = 0; i < d.length() && uit.size() < MAX_TOON; i++) {
                JSONObject o = d.optJSONObject(i);
                if (o != null && al.add(o.optInt("g", -1))) uit.putAll(dubbelWeg(o.optInt("g", -1), o.optInt("houd", -1)));
            }
            return uit;
        }
    }

    private static List<Stuk> over(List<Stuk> l) { List<Stuk> r = new ArrayList<>(); for (Stuk k : l) if (!k.weg) r.add(k); return r; }

    static final Comparator<Stuk> GROOTSTE = (a, b) -> a.s != b.s ? Long.compare(b.s, a.s) : a.pad.compareTo(b.pad);
    private static final Comparator<Stuk> KLEINSTE = (a, b) -> Long.compare(a.s, b.s);
    /** De oudste eerst (een onbekende datum achteraan). */
    static final Comparator<Stuk> OUDSTE = (a, b) -> {
        long x = a.t > 0 ? a.t : Long.MAX_VALUE, y = b.t > 0 ? b.t : Long.MAX_VALUE;
        return x != y ? Long.compare(x, y) : a.pad.compareTo(b.pad);
    };

    /**
     * Het bestand van een stuk, als het er nog precies zo staat (zelfde grootte en datum); anders null. Ook null bij een
     * symbolische link: twee namen voor hetzelfde bestand zijn geen dubbel bestand.
     */
    static File bestand(Ronde r, Stuk k) {
        try {
            File root = r.plekken.get(k.plek).root, f = Bestanden.binnen(root, k.pad);
            return f.equals(new File(root.getCanonicalFile(), k.pad)) && f.isFile() && f.length() == k.s && f.lastModified() == k.t ? f : null;
        } catch (Bestanden.Fout | IOException e) { return null; }
    }

    // ---------- de ronde ----------

    /** Eén ronde langs alle plekken. zoekTot en vergelijkMs begrenzen de tijd (wandklok); minBytes = vanaf waar dubbele tellen. */
    static Ronde zoek(List<Plek> alle, long minBytes, boolean verborgen, long nu, long zoekTot, long vergelijkMs, Kijk kijk) {
        List<Plek> plekken = los(alle);
        Ronde r = new Ronde(plekken, nu);
        PriorityQueue<Stuk> groot = new PriorityQueue<>(MAX_GROOT + 1, KLEINSTE);
        Map<Long, List<Stuk>> maat = new HashMap<>();
        Map<String, Groep> oud = new LinkedHashMap<>();
        int mappen = 0, bewaard = 0;
        for (int p = 0; p < plekken.size() && !r.afgekapt; p++) {
            File root = plekken.get(p).root;
            ArrayDeque<File> rij = new ArrayDeque<>();
            rij.add(root);
            while (!rij.isEmpty()) {
                if (kijk.stop()) { r.gestopt = r.afgekapt = true; break; }
                if (mappen >= MAX_MAPPEN || bewaard >= MAX_STUKKEN || System.currentTimeMillis() > zoekTot) { r.afgekapt = true; break; }
                File map = rij.poll();
                mappen++;
                File[] fs = map.listFiles();
                if (fs == null) continue;
                String waar = Bestanden.rel(root, map);
                int hier = 0;
                for (File f : fs) {
                    if ((++hier & 511) == 0 && (kijk.stop() || System.currentTimeMillis() > zoekTot)) { r.gestopt |= kijk.stop(); r.afgekapt = true; rij.clear(); break; }
                    String n = f.getName(), pad = waar.isEmpty() ? n : waar + "/" + n;
                    if (!verborgen && n.startsWith(".")) continue;
                    if (f.isDirectory()) { if (mag(plekken.get(p), pad, f) && !Bestanden.isLink(f)) rij.add(f); continue; }
                    long s = f.length(), t = f.lastModified();
                    r.bestanden++; r.bytes += s;
                    if ((r.bestanden & 511) == 0) kijk.stap("zoeken", r.bestanden, 0);
                    if (s <= 0) continue;
                    Stuk k = null;
                    if (groot.size() < MAX_GROOT || s > groot.peek().s) { k = new Stuk(p, pad, s, t); groot.add(k); if (groot.size() > MAX_GROOT) groot.poll(); }
                    if (s >= minBytes) {
                        if (k == null) k = new Stuk(p, pad, s, t);
                        List<Stuk> l = maat.get(s);
                        if (l == null) { l = new ArrayList<>(1); maat.put(s, l); }
                        l.add(k); bewaard++;
                    }
                    String[] g = t > 0 && t <= nu - MAAND_DAGEN[0] * Bestanden.DAG ? oudeMap(pad) : null;
                    if (g != null) {
                        if (k == null) k = new Stuk(p, pad, s, t);
                        String sleutel = p + "|" + g[0].toLowerCase(Locale.ROOT);
                        Groep gr = oud.get(sleutel);
                        if (gr == null) { gr = new Groep(p, g[0], g[1]); oud.put(sleutel, gr); }
                        gr.stukken.add(k); bewaard++;
                    }
                }
            }
        }
        r.groot.addAll(groot);
        Collections.sort(r.groot, GROOTSTE);
        r.oud.addAll(oud.values());
        if (!r.gestopt) dubbelen(r, maat, vergelijkMs, kijk);
        for (Stuk k : r.groot) r.noem(k);
        for (List<Stuk> l : r.dubbel) for (Stuk k : l) r.noem(k);
        for (Groep g : r.oud) for (Stuk k : g.stukken) r.noem(k);
        return r;
    }

    /** Elke opslag één keer: een plek die gelijk is aan een andere, of erin ligt, zou een bestand tot zijn eigen dubbele maken. */
    static List<Plek> los(List<Plek> alle) {
        List<Plek> uit = new ArrayList<>();
        for (Plek p : alle) {
            boolean al = false;
            for (Plek q : alle) if (q != p) {
                String a = p.root.getPath(), b = q.root.getPath();
                if (a.equals(b) ? uit.contains(q) : a.startsWith(b + "/")) al = true;
            }
            if (!al) uit.add(p);
        }
        return uit;
    }

    /** Of de ronde in deze map mag: niet de prullenbak, Android/data en Android/obb, de backup-map of grote stukken van een backup. */
    static boolean mag(Plek p, String pad, File f) {
        String s = pad.toLowerCase(Locale.ROOT);
        if (s.equals(Bestanden.PRUL.toLowerCase(Locale.ROOT))) return false;
        if (s.startsWith("android/") && !s.equals("android/media") && !s.startsWith("android/media/")) return false;
        if (s.equals(BLOKKEN) || s.endsWith("/" + BLOKKEN)) return false;
        for (File b : p.buiten) if (f.getPath().equalsIgnoreCase(b.getPath())) return false;
        return true;
    }
    /** De map waarin een versleutelde backup zijn grote bestanden bewaart: daar iets weghalen maakt de backup kapot. */
    private static final String BLOKKEN = (Secure.DIR + "/" + Blokken.DIR).toLowerCase(Locale.ROOT);

    /** Bij welke groep oude bestanden een pad hoort: {map, download|berichten}, of null. */
    static String[] oudeMap(String pad) {
        String[] d = pad.split("/");
        if (d.length < 2) return null;
        String a = d[0].toLowerCase(Locale.ROOT);
        if (a.equals("download") || a.equals("downloads")) return new String[]{d[0], "download"};
        // De map van de app zelf: bovenaan de opslag of in Android/media, niet een eigen map die toevallig zo heet
        for (int i = 0; i + 1 < d.length && (i == 0 || a.equals("android")); i++) {
            String s = d[i].toLowerCase(Locale.ROOT);
            // WhatsApp/Media/WhatsApp Images/…: per soort media (alleen Media: Databases zijn de eigen backups van WhatsApp)
            if (s.equals("whatsapp") || s.equals("whatsapp business")) return d[i + 1].equalsIgnoreCase("media") && i + 3 < d.length ? new String[]{samen(d, i + 3), "berichten"} : null;
            if (s.equals("telegram")) return new String[]{samen(d, i + 2 < d.length ? i + 2 : i + 1), "berichten"};
        }
        if (a.equals("android") && d.length > 3 && BERICHTEN.contains(d[2].toLowerCase(Locale.ROOT))) return new String[]{samen(d, 3), "berichten"};
        return null;
    }
    private static final List<String> BERICHTEN = Arrays.asList("org.thoughtcrime.securesms", "com.facebook.orca", "com.viber.voip", "com.discord", "com.instagram.android", "com.google.android.apps.messaging");
    private static String samen(String[] d, int n) { StringBuilder b = new StringBuilder(d[0]); for (int i = 1; i < n; i++) b.append('/').append(d[i]); return b.toString(); }

    /** Groepen met precies dezelfde inhoud; waar het meeste te winnen is eerst, zodat een afgekapte ronde het belangrijkste heeft. */
    private static void dubbelen(Ronde r, Map<Long, List<Stuk>> maat, long ms, Kijk kijk) {
        List<List<Stuk>> l = new ArrayList<>();
        long totaal = 0, gedaan = 0, tot = System.currentTimeMillis() + ms;
        for (List<Stuk> g : maat.values()) if (g.size() > 1) { l.add(g); totaal += g.get(0).s * g.size(); }
        Collections.sort(l, WINST);
        for (List<Stuk> g : l) {
            if (kijk.stop() || System.currentTimeMillis() > tot) { r.dubbelAfgekapt = true; r.gestopt |= kijk.stop(); break; }
            for (List<Stuk> zelfde : perHash(r, g, true, kijk, gedaan, totaal, tot)) {
                boolean heel = zelfde.get(0).s <= 2L * KOP; // het begin en het eind samen waren al het hele bestand
                for (List<Stuk> echt : heel ? Collections.singletonList(zelfde) : perHash(r, zelfde, false, kijk, gedaan, totaal, tot)) {
                    Collections.sort(echt, OUDSTE);
                    if (echt.size() > MAX_PER_GROEP) { echt = kort(echt); r.dubbelAfgekapt = true; }
                    r.dubbel.add(echt);
                }
            }
            gedaan += g.get(0).s * g.size();
            kijk.stap("vergelijken", gedaan, totaal);
        }
        Collections.sort(r.dubbel, WINST);
    }
    /** Heel veel exemplaren: alleen wat het scherm ook laat zien doet mee (de oudste en de nieuwste); de rest komt bij opnieuw zoeken. */
    private static List<Stuk> kort(List<Stuk> l) {
        Stuk nieuwste = l.get(0);
        for (Stuk k : l) if (k.t > nieuwste.t) nieuwste = k;
        List<Stuk> uit = new ArrayList<>(l.subList(0, MAX_PER_GROEP));
        if (!uit.contains(nieuwste)) uit.set(MAX_PER_GROEP - 1, nieuwste);
        return uit;
    }
    private static final Comparator<List<Stuk>> WINST = (a, b) -> {
        long x = a.get(0).s * (a.size() - 1), y = b.get(0).s * (b.size() - 1);
        return x != y ? Long.compare(y, x) : a.get(0).pad.compareTo(b.get(0).pad);
    };

    private static List<List<Stuk>> perHash(Ronde r, List<Stuk> g, boolean kop, Kijk kijk, long gedaan, long totaal, long tot) {
        Map<String, List<Stuk>> m = new LinkedHashMap<>();
        for (Stuk k : g) {
            File f = bestand(r, k); // ook: geen link naar buiten, en niet veranderd sinds het zoeken
            if (f == null) continue;
            String h;
            try { h = kop ? kopHash(f) : hash(f, kijk, gedaan, totaal, tot); } catch (IOException e) { h = null; }
            if (!kop) gedaan += k.s;
            if (h == null) { if (System.currentTimeMillis() > tot || kijk.stop()) r.dubbelAfgekapt = true; continue; }
            List<Stuk> l = m.get(h);
            if (l == null) { l = new ArrayList<>(); m.put(h, l); }
            l.add(k);
        }
        List<List<Stuk>> uit = new ArrayList<>();
        for (List<Stuk> l : m.values()) if (l.size() > 1) uit.add(l);
        return uit;
    }

    private static MessageDigest sha() { try { return MessageDigest.getInstance("SHA-256"); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    /** Het begin en het eind (samen het hele bestand als het klein is): de meeste even grote bestanden vallen hier al af. */
    static String kopHash(File f) throws IOException {
        MessageDigest d = sha();
        try (RandomAccessFile a = new RandomAccessFile(f, "r")) {
            long n = a.length();
            byte[] b = new byte[(int) Math.min(n, KOP)];
            a.readFully(b); d.update(b);
            if (n > KOP) { byte[] c = new byte[(int) Math.min(n - KOP, KOP)]; a.seek(n - c.length); a.readFully(c); d.update(c); }
        }
        return hex(d.digest());
    }
    /** SHA-256 van het hele bestand; null als het gestopt of te laat is. */
    static String hash(File f, Kijk kijk, long gedaan, long totaal, long tot) throws IOException {
        MessageDigest d = sha();
        byte[] b = new byte[256 * 1024];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(b)) > 0) {
                if (kijk.stop() || System.currentTimeMillis() > tot) return null;
                d.update(b, 0, n); gedaan += n;
                kijk.stap("vergelijken", gedaan, totaal);
            }
        }
        return hex(d.digest());
    }

    // ---------- weghalen ----------

    /** Wat er gebeurde: hoeveel weg (en hoeveel bytes), niet gelukt, en overgeslagen omdat het intussen veranderde of weg was. */
    static final class Uitkomst { int n, mis, anders; long s; String fout = ""; }

    /** De stukken met deze nummers (Groot en Oud); wat al weg is telt niet mee. */
    static List<Stuk> kies(Ronde r, JSONArray nrs) {
        List<Stuk> l = new ArrayList<>();
        java.util.Set<Integer> al = new java.util.HashSet<>();
        for (int i = 0; i < nrs.length() && l.size() < MAX_TOON; i++) {
            int nr = nrs.optInt(i, -1); Stuk k = r.stuk(nr);
            if (k != null && !k.weg && al.add(nr)) l.add(k);
        }
        return l;
    }

    /**
     * Haalt de stukken weg: naar de prullenbak (veel tegelijk als één regel) of voorgoed. Alleen wat er nog precies zo staat
     * als toen het gevonden werd. blijft (dubbele bestanden) = per stuk het bestand dat blijft: dat moet er vlak voor het weghalen
     * nog staan, en als er geen prullenbak is ook echt nog dezelfde inhoud hebben.
     */
    static Uitkomst haalWeg(Ronde r, List<Stuk> stukken, Map<Stuk, Stuk> blijft, boolean prul, long nu, Kijk kijk) {
        Uitkomst u = new Uitkomst();
        int bezig = 0;
        java.util.Set<Stuk> vast = new java.util.HashSet<>(blijft.values()); // wat blijft, gaat nooit zelf weg
        for (int p = 0; p < r.plekken.size(); p++) {
            File root;
            try { root = r.plekken.get(p).root.getCanonicalFile(); } catch (IOException e) { root = r.plekken.get(p).root; }
            Map<File, Stuk> l = new LinkedHashMap<>();
            for (Stuk k : stukken) if (k.plek == p && !k.weg && !vast.contains(k)) { File f = bestand(r, k); if (f == null || !magWeg(r, f, blijft.get(k), false)) u.anders++; else l.put(f, k); }
            List<Stuk> weg = new ArrayList<>();
            if (prul && l.size() >= SAMEN_VANAF) {
                try { for (File f : Bestanden.samenNaarPrul(root, new ArrayList<>(l.keySet()), nu)) weg.add(l.get(f)); }
                catch (Exception e) { if (e instanceof Bestanden.Fout) u.fout = e.getMessage(); }
                u.mis += l.size() - weg.size();
            } else for (Map.Entry<File, Stuk> e : l.entrySet()) {
                try {
                    Stuk h = blijft.get(e.getValue());
                    if (h != null && !magWeg(r, e.getKey(), h, !prul)) { u.anders++; continue; }
                    if (prul) Bestanden.naarPrul(root, e.getKey(), nu); else if (!e.getKey().delete()) throw new IOException("wissen");
                    weg.add(e.getValue());
                } catch (Exception x) { u.mis++; if (x instanceof Bestanden.Fout) u.fout = x.getMessage(); }
                kijk.stap("verwijderen", ++bezig, stukken.size());
            }
            for (Stuk k : weg) { u.n++; u.s += k.s; }
            r.weg(weg);
        }
        return u;
    }

    /** Of f weg mag nu h blijft (null = geen dubbel bestand): h staat er nog en is een ander bestand; inhoud = ook byte voor byte gelijk. */
    private static boolean magWeg(Ronde r, File f, Stuk h, boolean inhoud) {
        if (h == null) return true;
        File b = bestand(r, h);
        if (b == null) return false;
        try { return !b.getCanonicalFile().equals(f.getCanonicalFile()) && (!inhoud || gelijk(f, b)); } catch (IOException e) { return false; }
    }
    static boolean gelijk(File a, File b) throws IOException {
        if (a.length() != b.length()) return false;
        byte[] x = new byte[256 * 1024], y = new byte[x.length];
        try (java.io.DataInputStream i = new java.io.DataInputStream(new FileInputStream(a)); java.io.DataInputStream j = new java.io.DataInputStream(new FileInputStream(b))) {
            for (long over = a.length(); over > 0; ) {
                int n = (int) Math.min(over, x.length);
                i.readFully(x, 0, n); j.readFully(y, 0, n);
                if (n < x.length) { Arrays.fill(x, n, x.length, (byte) 0); Arrays.fill(y, n, y.length, (byte) 0); }
                if (!Arrays.equals(x, y)) return false;
                over -= n;
            }
        }
        return true;
    }

    // ---------- wat Tools zelf gebruikt ----------

    /**
     * Bij welk onderdeel een map van Tools hoort (de interface kent dezelfde namen); waar = files (privé), buiten (de eigen map
     * op de gedeelde opslag) of apart (zonder backup).
     */
    static String onderdeel(String waar, String naam) {
        switch (waar + "/" + naam) {
            case "files/ai-models": case "files/whisper": case "buiten/ai": case "apart/voorleesmodellen": return "modellen";
            case "buiten/Podcasts": case "files/podcasts": return "podcasts";
            case "files/kluis": return "kluis";
            case "files/call-recordings": return "opnames";
            case "files/sleep": return "slaappraat";
            case "files/ereader": return "ereader";
            case "files/wa": return "whatsapp";
            default: return "overig";
        }
    }
}
