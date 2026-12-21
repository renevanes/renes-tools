package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;

/** Bestanden: paden binnen de opslag, namen, kopiëren/verplaatsen en de prullenbak. Alles in een tijdelijke map. */
public class BestandenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }
    static boolean fout(Runnable r) { try { r.run(); return false; } catch (RuntimeException e) { return e.getCause() instanceof Bestanden.Fout; } }
    static File binnen(File root, String p) { try { return Bestanden.binnen(root, p); } catch (Bestanden.Fout e) { throw new RuntimeException(e); } }
    static String naam(String n) { try { return Bestanden.naam(n); } catch (Bestanden.Fout e) { throw new RuntimeException(e); } }
    static void schrijf(File f, String s) throws IOException { f.getParentFile().mkdirs(); try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } }
    static File buitenMap(File root) { return new File(root.getParentFile(), root.getName() + "-buiten"); }
    static String lees(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("bestanden").toFile().getCanonicalFile();
        try { tests(root); } finally { Bestanden.wis(root); Bestanden.wis(buitenMap(root)); }
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }

    static void tests(File root) throws Exception {
        schrijf(new File(root, "Download/brief.pdf"), "brief");
        schrijf(new File(root, "Download/foto.jpg"), "foto");
        schrijf(new File(root, "Documents/a/b.txt"), "b");
        File buiten = new File(root.getParentFile(), root.getName() + "-buiten");
        schrijf(new File(buiten, "geheim.txt"), "x");

        // ---------- paden ----------
        check(binnen(root, "").equals(root) && binnen(root, "/").equals(root), "leeg pad = de plek zelf");
        check(binnen(root, "Download/brief.pdf").equals(new File(root, "Download/brief.pdf")), "pad in de plek");
        check(fout(() -> binnen(root, "../" + root.getName() + "-buiten/geheim.txt")), "pad met .. naar buiten: geweigerd");
        check(fout(() -> binnen(root, "Download/../../x")), "pad dat via .. naar buiten gaat: geweigerd");
        check(binnen(root, "Download/../Documents").equals(new File(root, "Documents")), ".. binnen de plek: mag");
        check(fout(() -> binnen(root, Bestanden.PRUL)) && fout(() -> binnen(root, Bestanden.PRUL + "/" + Bestanden.INDEX)), "de prullenbak zelf: geweigerd");
        check(fout(() -> binnen(root, "a\0b")), "nul-teken: geweigerd");
        try {
            File link = new File(root, "link");
            Files.createSymbolicLink(link.toPath(), buiten.toPath());
            check(fout(() -> binnen(root, "link/geheim.txt")), "symbolische link naar buiten: geweigerd");
            link.delete();
        } catch (UnsupportedOperationException | IOException e) { System.out.println("· symbolische links kunnen hier niet"); }
        check(Bestanden.rel(root, new File(root, "Download/brief.pdf")).equals("Download/brief.pdf") && Bestanden.rel(root, root).isEmpty(), "rel");

        // ---------- namen ----------
        check("Nieuwe map".equals(naam("  Nieuwe map ")), "naam: spaties eraf");
        check(fout(() -> naam("")) && fout(() -> naam("..")) && fout(() -> naam("a/b")) && fout(() -> naam("a\\b")) && fout(() -> naam("a\nb")), "naam: leeg, .., schuine streep en stuurtekens geweigerd");
        check(fout(() -> naam(Bestanden.PRUL)) && fout(() -> naam(new String(new char[300]).replace('\0', 'x'))), "naam: prullenbak en te lang geweigerd");
        check(Bestanden.vrij(new File(root, "Download"), "brief.pdf").getName().equals("brief (2).pdf"), "vrije naam: brief (2).pdf");
        check(Bestanden.vrij(new File(root, "Download"), "nieuw.pdf").getName().equals("nieuw.pdf"), "vrije naam: bestaat nog niet");

        // ---------- lijst ----------
        JSONObject l = Bestanden.lijst(root, new File(root, "Download"));
        check(l.getJSONArray("items").length() == 2 && "Download".equals(l.getString("pad")), "lijst van een map");

        // ---------- kopiëren en verplaatsen ----------
        Bestanden.kopieer(new File(root, "Documents"), new File(root, "Download/Documents"), Bestanden.GEEN);
        check("b".equals(lees(new File(root, "Download/Documents/a/b.txt"))) && new File(root, "Documents/a/b.txt").exists(), "map kopiëren met alles erin");
        boolean geweigerd = false;
        try { Bestanden.kopieer(new File(root, "Download"), new File(root, "Download/Documents/kopie"), Bestanden.GEEN); } catch (Bestanden.Fout e) { geweigerd = true; }
        check(geweigerd, "een map in zichzelf kopiëren: geweigerd");
        Bestanden.verplaats(new File(root, "Download/foto.jpg"), new File(root, "Documents/foto.jpg"), Bestanden.GEEN);
        check(!new File(root, "Download/foto.jpg").exists() && "foto".equals(lees(new File(root, "Documents/foto.jpg"))), "verplaatsen");
        File[] rest = new File(root, "Download").listFiles();
        boolean part = false; if (rest != null) for (File f : rest) if (f.getName().endsWith(".part")) part = true;
        check(!part, "geen .part-bestanden achtergebleven");

        // ---------- prullenbak ----------
        long nu = 1_800_000_000_000L;
        JSONObject r = Bestanden.naarPrul(root, new File(root, "Download/brief.pdf"), nu);
        check(!new File(root, "Download/brief.pdf").exists() && Bestanden.prulLees(root).length() == 1, "naar de prullenbak");
        check(new File(Bestanden.prulMap(root), ".nomedia").exists(), "prullenbak heeft .nomedia");
        JSONObject l2 = Bestanden.lijst(root, root);
        boolean ziet = false; JSONArray it = l2.getJSONArray("items");
        for (int i = 0; i < it.length(); i++) if (Bestanden.PRUL.equals(it.getJSONObject(i).getString("n"))) ziet = true;
        check(!ziet, "prullenbak niet in de lijst");
        schrijf(new File(root, "Download/brief.pdf"), "nieuw");
        String pad = Bestanden.terug(root, r.getString("id"), nu);
        check("Download/brief (2).pdf".equals(pad) && "brief".equals(lees(new File(root, pad))) && Bestanden.prulLees(root).length() == 0, "terugzetten naast een nieuw bestand met dezelfde naam");
        Bestanden.wis(new File(root, "Download/brief.pdf"));
        Bestanden.naarPrul(root, new File(root, pad), nu);
        // map met alles erin, en terug naar een map die intussen weg is
        JSONObject m = Bestanden.naarPrul(root, new File(root, "Download/Documents/a"), nu);
        Bestanden.wis(new File(root, "Download/Documents"));
        String p2 = Bestanden.terug(root, m.getString("id"), nu);
        check("Download/Documents/a".equals(p2) && new File(root, "Download/Documents/a/b.txt").exists(), "map terugzetten, ook als de map erboven weg was");

        // opruimen
        check(Bestanden.opruimen(root, 30, nu + 29 * Bestanden.DAG) == 0, "opruimen: na 29 dagen nog niet");
        check(Bestanden.opruimen(root, 30, nu - Bestanden.DAG) == 0, "opruimen: klok terug haalt niets weg");
        check(Bestanden.opruimen(root, 30, nu + 30 * Bestanden.DAG) == 1 && Bestanden.prulLees(root).length() == 0, "opruimen: na 30 dagen weg");

        // definitief
        JSONObject x1 = Bestanden.naarPrul(root, new File(root, "Documents/foto.jpg"), nu);
        Bestanden.naarPrul(root, new File(root, "Documents/a"), nu);
        check(Bestanden.definitief(root, new HashSet<>(Collections.singletonList(x1.getString("id")))) == 1 && Bestanden.prulLees(root).length() == 1, "één voorgoed verwijderen");
        new File(Bestanden.prulMap(root), "0123456789abcdef0000").mkdirs(); // wees: zonder regel
        check(Bestanden.definitief(root, null) == 1 && Bestanden.prulLees(root).length() == 0, "prullenbak leegmaken");
        String[] over = Bestanden.prulMap(root).list();
        boolean schoon = true; if (over != null) for (String s : over) if (!s.equals(Bestanden.INDEX) && !s.equals(".nomedia")) schoon = false;
        check(schoon, "leegmaken ruimt ook wezen op");
        // Iets in de prullenbakmap dat de prullenbak niet zelf maakte, blijft staan
        schrijf(new File(Bestanden.prulMap(root), "foto.jpg"), "f");
        Bestanden.definitief(root, null);
        check(new File(Bestanden.prulMap(root), "foto.jpg").exists(), "leegmaken laat een vreemd bestand staan");
        new File(Bestanden.prulMap(root), "foto.jpg").delete();
        // Een map met de naam van de prullenbak krijgt bij kopiëren of verplaatsen een andere naam
        check(!Bestanden.vrij(root, Bestanden.PRUL).getName().equalsIgnoreCase(Bestanden.PRUL)
                && !Bestanden.vrij(root, Bestanden.PRUL.toUpperCase()).getName().equalsIgnoreCase(Bestanden.PRUL), "vrije naam: nooit die van de prullenbak");
        // een kapotte index: leest leeg om te tonen, maar weggooien overschrijft hem niet (dan raken items zoek)
        schrijf(new File(Bestanden.prulMap(root), Bestanden.INDEX), "{kapot");
        check(Bestanden.prulLees(root).length() == 0, "kapotte index: leeg om te tonen");
        schrijf(new File(root, "Download/c.txt"), "c");
        boolean kapot = false;
        try { Bestanden.naarPrul(root, new File(root, "Download/c.txt"), nu); } catch (Bestanden.Fout e) { kapot = true; }
        check(kapot && new File(root, "Download/c.txt").exists() && "{kapot".equals(lees(new File(Bestanden.prulMap(root), Bestanden.INDEX))), "kapotte index: weggooien weigert en laat alles staan");
        check(Bestanden.definitief(root, null) == 0 && Bestanden.prulLees(root).length() == 0, "kapotte index: leegmaken kan nog");

        // index.json op gedeelde opslag kan door een andere app veranderd zijn: terugzetten blijft binnen de plek
        File id = new File(Bestanden.prulMap(root), "abcdef0123456789abcd");
        schrijf(id, "x");
        for (String slecht : new String[]{"", "/", ".", "Download/.."}) {
            schrijf(new File(Bestanden.prulMap(root), Bestanden.INDEX), new JSONObject().put("format", 1).put("items", new JSONArray().put(new JSONObject().put("id", id.getName()).put("naam", "x").put("pad", slecht).put("t", nu))).toString());
            boolean geweigerd2 = false;
            try { Bestanden.terug(root, id.getName(), nu); } catch (Bestanden.Fout e) { geweigerd2 = true; }
            check(geweigerd2 && id.exists(), "terugzetten naar de plek zelf (\"" + slecht + "\"): geweigerd");
        }
        Bestanden.definitief(root, null);

        // de prullenbak met andere hoofdletters (gedeelde opslag kent dat verschil niet)
        check(fout(() -> binnen(root, Bestanden.PRUL.toUpperCase())) && fout(() -> binnen(root, Bestanden.PRUL.toLowerCase() + "/" + Bestanden.INDEX)), "prullenbak met andere hoofdletters: geweigerd");

        // symbolische links gaan niet mee bij kopiëren (ze kunnen buiten de plek wijzen)
        try {
            File map = new File(root, "Met link"); map.mkdirs();
            schrijf(new File(map, "echt.txt"), "e");
            Files.createSymbolicLink(new File(map, "naar-buiten").toPath(), new File(buitenMap(root), "geheim.txt").toPath());
            Bestanden.kopieer(map, new File(root, "Kopie"), Bestanden.GEEN);
            check(new File(root, "Kopie/echt.txt").exists() && !new File(root, "Kopie/naar-buiten").exists(), "kopiëren slaat een symbolische link over");
        } catch (UnsupportedOperationException | IOException e) { System.out.println("· symbolische links kunnen hier niet"); }

        // ---------- instellingen en soort ----------
        check(Bestanden.dagen(30) == 30 && Bestanden.dagen(7) == 7 && Bestanden.dagen(5) == Bestanden.STANDAARD_DAGEN && Bestanden.dagen(-1) == Bestanden.STANDAARD_DAGEN, "dagen: alleen vaste keuzes");
        check("pdf".equals(Bestanden.openMet("A.PDF")) && "beeld".equals(Bestanden.openMet("x.heic")) && "lezer".equals(Bestanden.openMet("v.docx"))
                && "media".equals(Bestanden.openMet("m.mp3")) && "elders".equals(Bestanden.openMet("app.apk")) && "elders".equals(Bestanden.openMet("geenpunt")), "openMet per soort");
        boolean teVeel = false;
        try { Bestanden.paden("[\"a\",\"b\"]", 1); } catch (Bestanden.Fout e) { teVeel = true; }
        check(teVeel && Bestanden.paden("[\"a\"]", 1).size() == 1, "paden: begrensd");

        // ---------- zoeken in alle mappen ----------
        File zk = new File(root, "Zoek"); zk.mkdirs();
        schrijf(new File(zk, "Jaarverslag 2026.pdf"), "j");
        schrijf(new File(zk, "diep/dieper/verslag jaar.docx"), "v");
        schrijf(new File(zk, ".verborgen/verslag.txt"), "h");
        schrijf(new File(zk, "anders.txt"), "a");
        new File(zk, "Verslagen").mkdirs();
        Bestanden.naarPrul(root, new File(zk, "anders.txt"), nu); // in de prullenbak: niet vinden
        Bestanden.Treffers t = Bestanden.zoek(root, zk, "verslag JAAR", false, 100, System.currentTimeMillis() + 5000, null);
        java.util.Set<String> namen = new java.util.HashSet<>();
        for (int i = 0; i < t.items.length(); i++) namen.add(t.items.getJSONObject(i).getString("p") + "|" + t.items.getJSONObject(i).getString("n"));
        check(namen.contains("Zoek|Jaarverslag 2026.pdf") && namen.contains("Zoek/diep/dieper|verslag jaar.docx") && namen.size() == 2 && !t.afgekapt,
                "zoeken: alle woorden, elke volgorde, ook in diepe mappen (" + namen + ")");
        Bestanden.Treffers t2 = Bestanden.zoek(root, zk, "verslag", true, 100, System.currentTimeMillis() + 5000, null);
        boolean verb = false, map = false;
        for (int i = 0; i < t2.items.length(); i++) { JSONObject o = t2.items.getJSONObject(i); if (o.getString("p").endsWith(".verborgen")) verb = true; if (o.getBoolean("d") && "Verslagen".equals(o.getString("n"))) map = true; }
        check(verb && map, "zoeken: verborgen alleen als dat aan staat, mappen tellen ook");
        Bestanden.Treffers t3 = Bestanden.zoek(root, root, "verslag", true, 2, System.currentTimeMillis() + 5000, null);
        check(t3.items.length() == 2 && t3.afgekapt, "zoeken: begrensd in aantal");
        Bestanden.Treffers t4 = Bestanden.zoek(root, root, "verslag", true, 100, System.currentTimeMillis() + 5000, () -> true);
        check(t4.items.length() == 0 && t4.afgekapt, "zoeken: stopt als een nieuwere vraag komt");
        check(Bestanden.zoek(root, root, "   ", true, 100, System.currentTimeMillis() + 5000, null).items.length() == 0, "zoeken: lege vraag vindt niets");
        boolean prulGevonden = false;
        Bestanden.Treffers t5 = Bestanden.zoek(root, root, "anders", true, 100, System.currentTimeMillis() + 5000, null);
        for (int i = 0; i < t5.items.length(); i++) if (t5.items.getJSONObject(i).getString("p").toLowerCase(java.util.Locale.ROOT).contains("prullenbak")) prulGevonden = true;
        check(!prulGevonden, "zoeken: niet in de prullenbak");
        try {
            Files.createSymbolicLink(new File(zk, "rondje").toPath(), zk.toPath());
            Bestanden.Treffers t6 = Bestanden.zoek(root, zk, "jaarverslag", false, 100, System.currentTimeMillis() + 5000, null);
            check(t6.items.length() == 1, "zoeken: niet door een symbolische link (geen rondjes)");
        } catch (UnsupportedOperationException | IOException e) { System.out.println("· symbolische links kunnen hier niet"); }

        // ---------- een reeks foto's (vorige en volgende) ----------
        check(Bestanden.beeldNamen(java.util.Arrays.asList("a.jpg", "b.pdf", "c.PNG", "../d.jpg", "a.jpg", "e.heic"), 10).equals(java.util.Arrays.asList("a.jpg", "c.PNG", "e.heic")),
                "reeks: alleen foto's met een geldige naam, zonder dubbele");
        File f1 = new File(zk, "1.jpg"), f2 = new File(zk, "2.jpg"), f3 = new File(zk, "3.jpg");
        schrijf(f1, "1"); schrijf(f2, "2"); schrijf(f3, "3");
        long k = 1_000_000;
        String tok = BeeldReeks.maak(java.util.Arrays.asList(f1, f2, f3), zk, 0, k);
        check(tok != null && tok.matches("[0-9a-f]{2,40}"), "reeks: een token");
        check(!BeeldReeks.kan(tok, -1, k) && BeeldReeks.kan(tok, 1, k), "reeks: aan het begin geen vorige");
        f2.delete();
        check(BeeldReeks.stap(tok, 1, k) == 2, "reeks: een weggehaalde foto slaat hij over");
        check(BeeldReeks.stap(tok, 1, k) == -1 && BeeldReeks.neem(tok, k).at == 2, "reeks: aan het eind blijft hij staan");
        check(BeeldReeks.stap(tok, -1, k) == 0, "reeks: terug");
        check(BeeldReeks.neem(tok, k + BeeldReeks.GELDIG_MS + 1) == null && BeeldReeks.stap(tok, 1, k + BeeldReeks.GELDIG_MS + 1) == -1, "reeks: vervalt");
        check(BeeldReeks.maak(new java.util.ArrayList<>(), zk, 0, k) == null && BeeldReeks.neem("onbekend", k) == null, "reeks: leeg of onbekend");
        String[] veel = new String[BeeldReeks.MAX + 1];
        for (int i = 0; i < veel.length; i++) veel[i] = BeeldReeks.maak(java.util.Arrays.asList(f1), zk, 0, k);
        check(BeeldReeks.neem(veel[0], k) == null && BeeldReeks.neem(veel[veel.length - 1], k) != null, "reeks: hooguit MAX tegelijk");
    }
}
