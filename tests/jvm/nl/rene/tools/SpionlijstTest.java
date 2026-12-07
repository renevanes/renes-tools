package nl.rene.tools;

import org.json.JSONObject;

import java.util.List;

/** Lijsten met bekende spyware: het overzicht van het MVT-project, STIX2-bestanden, vergelijken en bewaren. Verzonnen voorbeelden. */
public class SpionlijstTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        String index = "indicators:\n"
                + "  -\n    type: github\n    name: Voorbeeld Spyware Indicators\n    sources:\n      - Amnesty International\n"
                + "    references:\n      - https://voorbeeld.org/rapport\n    github:\n      owner: AmnestyTech\n      repo: investigations\n      branch: master\n      path: 2021-07-18_x/x.stix2\n\n"
                + "  -\n    type: github\n    name: Onbekende eigenaar\n    github:\n      owner: iemand\n      repo: r\n      branch: main\n      path: a.stix2\n"
                + "  -\n    type: github\n    name: Pad met puntjes\n    github:\n      owner: mvt-project\n      repo: mvt-indicators\n      branch: main\n      path: ../a.stix2\n"
                + "  -\n    type: github\n    name: Geen stix\n    github:\n      owner: mvt-project\n      repo: mvt-indicators\n      branch: main\n      path: a.txt\n"
                + "- type: github\n  name: Ander formaat\n  github:\n    owner: mvt-project\n    repo: mvt-indicators\n    branch: main\n    path: b/c.stix2\n";
        List<Spionlijst.Bestand> l = Spionlijst.leesIndex(index);
        check(l.size() == 2, "alleen bekende eigenaren en .stix2-paden (" + l.size() + ")");
        check(l.get(0).naam.equals("Voorbeeld Spyware Indicators") && l.get(0).url.equals("https://raw.githubusercontent.com/AmnestyTech/investigations/master/2021-07-18_x/x.stix2"), "adres gemaakt van owner/repo/branch/path");
        check(l.get(1).url.endsWith("/mvt-project/mvt-indicators/main/b/c.stix2"), "ook een item dat met '- ' begint");
        check(Spionlijst.leesIndex(null).isEmpty(), "niets = niets");

        // De echte bestanden (als ze lokaal zijn opgehaald, alleen om het formaat te controleren)
        java.io.File echt = new java.io.File("/tmp/ioc/indicators.yaml");
        if (echt.isFile()) check(Spionlijst.leesIndex(new String(java.nio.file.Files.readAllBytes(echt.toPath()), "UTF-8")).size() >= 10, "het echte overzicht levert bestanden op");

        String stix = "{\"objects\":[{\"type\":\"indicator\",\"pattern\":\"[domain-name:value='spion-voorbeeld.example']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[domain-name:value = 'API.Tweede-Voorbeeld.example.']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[domain-name:value='1.2.3.4']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[domain-name:value='google.com']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[app:id='com.voorbeeld.spion']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[app:id='geen pakket']\"},"
                + "{\"type\":\"indicator\",\"pattern\":\"[email-addr:value='a@b.example']\"}]}";
        Spionlijst.Lijst s = new Spionlijst.Lijst();
        Spionlijst.leesStix(stix, "Bron A", s);
        check(s.domeinen.size() == 2, "twee domeinen (geen IP-adres, geen groot gewoon domein): " + s.domeinen.keySet());
        check("Bron A".equals(s.domeinen.get("api.tweede-voorbeeld.example")), "kleine letters, zonder punt aan het eind");
        check(s.pakketten.size() == 1 && s.pakketten.containsKey("com.voorbeeld.spion"), "alleen een echte pakketnaam");

        check("Bron A".equals(Spionlijst.treffer(s.domeinen, "cdn.spion-voorbeeld.example")), "een subdomein telt");
        check("Bron A".equals(Spionlijst.treffer(s.domeinen, "SPION-voorbeeld.example.")), "hoofdletters en punt aan het eind");
        check(Spionlijst.treffer(s.domeinen, "example") == null, "een topdomein alleen telt nooit");
        check(Spionlijst.treffer(s.domeinen, "tweede-voorbeeld.example") == null, "een domein boven een treffer telt niet");
        check(Spionlijst.treffer(s.domeinen, "ander.example") == null, "een ander domein telt niet");

        s.bronnen.add("Bron A"); s.opgehaald = 123;
        Spionlijst.Lijst t = Spionlijst.uit(new JSONObject(Spionlijst.json(s).toString()));
        check(t.domeinen.equals(s.domeinen) && t.pakketten.equals(s.pakketten) && t.opgehaald == 123, "bewaren en teruglezen");
        check(Spionlijst.uit(new JSONObject("{\"v\":2}")).leeg(), "een onbekend formaat is leeg");

        // Een groot bestand: lineair (geen zoekpatronen)
        StringBuilder sb = new StringBuilder("{\"objects\":[");
        for (int i = 0; i < 50_000; i++) sb.append("{\"pattern\":\"[domain-name:value='d").append(i).append(".voorbeeld.example']\"},");
        sb.append("{}]}");
        long t0 = System.nanoTime();
        Spionlijst.Lijst g = new Spionlijst.Lijst();
        Spionlijst.leesStix(sb.toString(), "Groot", g);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(g.domeinen.size() == 50_000 && ms < 3000, "50.000 domeinen in " + ms + " ms");
        check(Spionlijst.domein("a.b") == null && Spionlijst.domein("ab.cd") != null, "een domein heeft minstens vier tekens");

        System.out.println(fails == 0 ? "SpionlijstTest: alles goed" : fails + " mislukt");
        if (fails > 0) System.exit(1);
    }
}
