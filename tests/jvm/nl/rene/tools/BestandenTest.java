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
    static String lees(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("bestanden").toFile().getCanonicalFile();
        try { tests(root); } finally { Bestanden.wis(root); }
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
        // een kapotte index: leest leeg, niets stuk
        schrijf(new File(Bestanden.prulMap(root), Bestanden.INDEX), "{kapot");
        check(Bestanden.prulLees(root).length() == 0, "kapotte index: leeg");

        // ---------- instellingen en soort ----------
        check(Bestanden.dagen(30) == 30 && Bestanden.dagen(7) == 7 && Bestanden.dagen(5) == Bestanden.STANDAARD_DAGEN && Bestanden.dagen(-1) == Bestanden.STANDAARD_DAGEN, "dagen: alleen vaste keuzes");
        check("pdf".equals(Bestanden.openMet("A.PDF")) && "beeld".equals(Bestanden.openMet("x.heic")) && "lezer".equals(Bestanden.openMet("v.docx"))
                && "media".equals(Bestanden.openMet("m.mp3")) && "elders".equals(Bestanden.openMet("app.apk")) && "elders".equals(Bestanden.openMet("geenpunt")), "openMet per soort");
        boolean teVeel = false;
        try { Bestanden.paden("[\"a\",\"b\"]", 1); } catch (Bestanden.Fout e) { teVeel = true; }
        check(teVeel && Bestanden.paden("[\"a\"]", 1).size() == 1, "paden: begrensd");
    }
}
