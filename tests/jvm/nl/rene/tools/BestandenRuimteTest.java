package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Ruimte vrijmaken: wat een ronde vindt en overslaat, en dat weghalen nooit meer of iets anders weghaalt dan gevonden is. */
public class BestandenRuimteTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }
    static final long DAG = Bestanden.DAG;

    static final class Stil implements BestandenRuimte.Kijk {
        boolean stop; long stappen;
        public void stap(String naam, long gedaan, long totaal) { stappen++; }
        public boolean stop() { return stop; }
    }

    /** Een bestand van n bytes; vul bepaalt de inhoud, mid zet één andere byte in het midden. */
    static File maak(File f, int n, int vul, boolean mid, long t) throws IOException {
        f.getParentFile().mkdirs();
        byte[] b = new byte[n]; Arrays.fill(b, (byte) vul); if (mid) b[n / 2] = 99;
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
        f.setLastModified(t);
        return f;
    }
    static BestandenRuimte.Ronde zoek(File root, File buiten, long min, boolean verborgen, long nu) throws IOException {
        List<File> weg = buiten == null ? new ArrayList<>() : Collections.singletonList(buiten);
        return BestandenRuimte.zoek(Collections.singletonList(new BestandenRuimte.Plek("0", root, weg)), min, verborgen, nu, System.currentTimeMillis() + 60_000, 60_000, new Stil());
    }
    static List<String> paden(List<BestandenRuimte.Stuk> l) { List<String> r = new ArrayList<>(); for (BestandenRuimte.Stuk k : l) r.add(k.pad); Collections.sort(r); return r; }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("ruimte").toFile().getCanonicalFile();
        try { tests(root); } finally { Bestanden.wis(root); }
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }

    static void tests(File root) throws Exception {
        long nu = System.currentTimeMillis() / 1000 * 1000, oud = nu - 200 * DAG;
        int k300 = 300_000;
        maak(new File(root, "DCIM/Camera/a.jpg"), k300, 1, false, nu - 10 * DAG);
        maak(new File(root, "Download/a (1).jpg"), k300, 1, false, nu - 5 * DAG);
        maak(new File(root, "Pictures/a.jpg"), k300, 1, false, nu - 20 * DAG);
        maak(new File(root, "Pictures/anders.jpg"), k300, 1, true, nu); // zelfde grootte, begin en eind; alleen het midden anders
        maak(new File(root, "Documents/klein.txt"), 900, 3, false, nu);
        maak(new File(root, "Documents/klein2.txt"), 900, 3, false, nu);
        maak(new File(root, "Movies/film.mp4"), 900_000, 4, false, nu);
        maak(new File(root, "Download/oud.zip"), 50_000, 5, false, oud);
        maak(new File(root, "Download/map/ouder.zip"), 60_000, 6, false, nu - 800 * DAG);
        maak(new File(root, "Download/geendatum.zip"), 10, 6, false, 0);
        maak(new File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/x.jpg"), 40_000, 7, false, oud);
        maak(new File(root, "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db"), 70_000, 7, false, oud);
        maak(new File(root, "Android/data/com.app/groot.bin"), 950_000, 8, false, oud);
        maak(new File(root, "Backup/Tools/b1.bin"), 960_000, 9, false, oud);
        maak(new File(root, "Backup/Tools/b2.bin"), 960_000, 9, false, oud);
        maak(new File(root, "Kopie/Versleuteld/Grote bestanden/c.bin"), 970_000, 9, false, oud);
        maak(new File(root, ".verborgen/d.bin"), 980_000, 9, false, oud);
        maak(new File(root, Bestanden.PRUL + "/0123456789abcdef/e.bin"), 990_000, 9, false, oud);
        boolean links = true;
        try {
            Files.createSymbolicLink(new File(root, "Movies/link.mp4").toPath(), new File(root, "Movies/film.mp4").toPath());
            Files.createSymbolicLink(new File(root, "Movies/rondje").toPath(), root.toPath());
        } catch (UnsupportedOperationException | IOException e) { links = false; }

        BestandenRuimte.Ronde r = zoek(root, new File(root, "Backup/Tools"), 100_000, false, nu);
        List<String> groot = paden(r.groot);
        check("Movies/film.mp4".equals(r.groot.get(0).pad) || "Movies/link.mp4".equals(r.groot.get(0).pad), "groot: de grootste eerst");
        check(!String.join("|", groot).matches(".*(Android/data|Backup/Tools|Grote bestanden|verborgen|prullenbak).*"), "niet in Android/data, de backup-map, grote stukken van een backup, verborgen mappen of de prullenbak");
        check(r.dubbel.size() == 1 && paden(r.dubbel.get(0)).equals(Arrays.asList("DCIM/Camera/a.jpg", "Download/a (1).jpg", "Pictures/a.jpg")), "dubbel: alleen precies dezelfde inhoud (niet: alleen het midden anders, een link of te klein)");
        check("Pictures/a.jpg".equals(r.dubbel.get(0).get(0).pad), "dubbel: de oudste eerst");
        check(zoek(root, null, 500, false, nu).dubbel.size() == 3, "dubbel: een kleinere grens vindt meer (en zonder backup-map ook die)");
        check(String.join("|", paden(zoek(root, null, 500, true, nu).groot)).contains(".verborgen/d.bin"), "verborgen bestanden alleen als dat aan staat");
        check(!links || r.bestanden < 30, "niet door een symbolische link (geen rondjes)");

        // Oude bestanden
        JSONObject j = r.json();
        check(r.oud.size() == 2, "oud: Download en de media van WhatsApp, niet de databases");
        int dl = "Download".equals(r.oud.get(0).map) ? 0 : 1;
        check("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images".equals(r.oud.get(1 - dl).map) && "berichten".equals(r.oud.get(1 - dl).soort), "oud: per mediamap van een berichtenapp");
        check(paden(r.oud(dl, 6)).equals(Arrays.asList("Download/map/ouder.zip", "Download/oud.zip")) && paden(r.oud(dl, 24)).equals(Arrays.asList("Download/map/ouder.zip")), "oud: per grens (zonder datum telt niet als oud)");
        JSONArray per = j.getJSONArray("oud").getJSONObject(dl).getJSONArray("per");
        check(per.getJSONArray(2).getInt(0) == 2 && per.getJSONArray(4).getLong(1) == 60_000 && j.getJSONArray("dubbel").getJSONObject(0).getInt("n") == 3 && j.getLong("dubbelS") == 2L * k300, "de tellingen kloppen");
        check(BestandenRuimte.oudeMap("Telegram/Telegram Video/x.mp4")[0].equals("Telegram/Telegram Video") && BestandenRuimte.oudeMap("WhatsApp/Media/WhatsApp Video/x.mp4")[0].equals("WhatsApp/Media/WhatsApp Video") && BestandenRuimte.oudeMap("Music/x.mp3") == null && BestandenRuimte.oudeMap("x.mp3") == null, "oud: welke mappen");

        // Dubbel weghalen: houd blijft, en alleen als die er nog precies zo staat
        List<BestandenRuimte.Stuk> g = r.dubbel.get(0);
        check(r.dubbelWeg(0, -1).isEmpty() && r.dubbelWeg(0, r.groot.get(0).nr).isEmpty() && r.dubbelWeg(9, g.get(0).nr).isEmpty(), "zonder een geldig bestand dat blijft gaat er niets weg");
        File houd = new File(root, g.get(0).pad); long was = houd.lastModified();
        houd.setLastModified(was + 5000);
        check(r.dubbelWeg(0, g.get(0).nr).isEmpty(), "het bestand dat blijft is veranderd: niets weg");
        houd.setLastModified(was);
        List<BestandenRuimte.Stuk> weg = r.dubbelWeg(0, g.get(0).nr);
        maak(new File(root, "Download/a (1).jpg"), k300, 2, false, nu); // intussen een ander bestand op die plek
        BestandenRuimte.Uitkomst u = BestandenRuimte.haalWeg(r, weg, true, nu, new Stil());
        check(weg.size() == 2 && u.n == 1 && u.anders == 1 && u.mis == 0 && u.s == k300, "een intussen veranderd bestand blijft staan");
        check(houd.exists() && new File(root, "Download/a (1).jpg").exists() && !new File(root, "DCIM/Camera/a.jpg").exists(), "één exemplaar blijft, de rest is weg");
        check(BestandenRuimte.kies(r, new JSONArray().put(weg.get(0).weg ? weg.get(0).nr : weg.get(1).nr).put(-1).put(99999)).isEmpty(), "wat weg is of niet bestaat, is niet meer te kiezen");
        JSONArray prul = Bestanden.prulLees(root);
        check(prul.length() == 1 && "DCIM/Camera/a.jpg".equals(prul.getJSONObject(0).getString("pad")), "in de prullenbak met zijn oude plek");

        // Voorgoed weg als de prullenbak uit staat
        BestandenRuimte.Stuk film = null; for (BestandenRuimte.Stuk s : r.groot) if (s.pad.equals("Movies/film.mp4")) film = s;
        u = BestandenRuimte.haalWeg(r, BestandenRuimte.kies(r, new JSONArray().put(film.nr).put(film.nr)), false, nu, new Stil());
        check(u.n == 1 && !new File(root, "Movies/film.mp4").exists() && Bestanden.prulLees(root).length() == 1, "prullenbak uit: voorgoed weg");

        // Veel tegelijk: één regel in de prullenbak, en samen weer terug
        int veel = BestandenRuimte.SAMEN_VANAF + 5;
        for (int i = 0; i < veel; i++) maak(new File(root, "Download/veel/" + (i % 3) + "/f" + i + ".bin"), 2000 + i, i, false, oud);
        r = zoek(root, new File(root, "Backup/Tools"), 100_000, false, nu);
        dl = "Download".equals(r.oud.get(0).map) ? 0 : 1;
        List<BestandenRuimte.Stuk> l = new ArrayList<>(); for (BestandenRuimte.Stuk s : r.oud(dl, 6)) if (s.pad.startsWith("Download/veel/")) l.add(s);
        u = BestandenRuimte.haalWeg(r, l, true, nu + 1, new Stil());
        prul = Bestanden.prulLees(root);
        JSONObject regel = prul.getJSONObject(0);
        check(l.size() == veel && u.n == veel && u.mis == 0 && prul.length() == 2 && regel.getInt("samen") == veel, "veel tegelijk is één regel in de prullenbak");
        check(!new File(root, "Download/veel/0/f0.bin").exists() && r.oud(dl, 6).size() == 2, "ze zijn weg uit de map en uit de lijst");
        maak(new File(root, "Download/veel/0/f0.bin"), 5, 1, false, nu); // er staat intussen iets anders
        Bestanden.terug(root, regel.getString("id"), nu);
        check(new File(root, "Download/veel/0/f0.bin").length() == 5 && new File(root, "Download/veel/0/f0 (2).bin").length() == 2000 && new File(root, "Download/veel/2/f2.bin").exists(), "samen terug op hun eigen plek, zonder iets te overschrijven");
        check(Bestanden.prulLees(root).length() == 1 && !new File(Bestanden.prulMap(root), regel.getString("id")).exists(), "de regel is weg uit de prullenbak");

        // Een regel waarvan een map niet terug kan: de rest blijft staan
        l.clear(); r = zoek(root, null, 100_000, false, nu); dl = "Download".equals(r.oud.get(0).map) ? 0 : 1;
        for (BestandenRuimte.Stuk s : r.oud(dl, 6)) if (s.pad.startsWith("Download/veel/")) l.add(s);
        BestandenRuimte.haalWeg(r, l, true, nu + 2, new Stil());
        regel = Bestanden.prulLees(root).getJSONObject(0);
        Bestanden.wis(new File(root, "Download/veel/1")); maak(new File(root, "Download/veel/1"), 5, 1, false, nu); // nu een bestand op de plek van de map
        boolean fout = false; try { Bestanden.terug(root, regel.getString("id"), nu); } catch (Bestanden.Fout e) { fout = true; }
        JSONObject over = Bestanden.prulLees(root).getJSONObject(0);
        check(fout && over.getString("id").equals(regel.getString("id")) && over.getInt("samen") == 15 && new File(root, "Download/veel/2/f2.bin").exists(), "wat niet terug kan, blijft in de prullenbak");

        // Stoppen en grenzen
        Stil st = new Stil(); st.stop = true;
        r = BestandenRuimte.zoek(Collections.singletonList(new BestandenRuimte.Plek("0", root, new ArrayList<>())), 1000, false, nu, Long.MAX_VALUE, 1000, st);
        check(r.gestopt && r.afgekapt && r.groot.isEmpty(), "stoppen");
        r = BestandenRuimte.zoek(Collections.singletonList(new BestandenRuimte.Plek("0", root, new ArrayList<>())), 1000, false, nu, 0, 1000, new Stil());
        check(r.afgekapt && !r.gestopt, "tijd op: niet alles bekeken, en dat zegt hij");
        check(BestandenRuimte.minKb(7) == BestandenRuimte.STANDAARD_MIN_KB && BestandenRuimte.minKb(100) == 100 && BestandenRuimte.maanden(5) == 6, "alleen vaste keuzes");
        check("modellen".equals(BestandenRuimte.onderdeel("files", "ai-models")) && "podcasts".equals(BestandenRuimte.onderdeel("buiten", "Podcasts")) && "overig".equals(BestandenRuimte.onderdeel("files", "Podcasts")), "onderdelen van Tools");
    }
}
