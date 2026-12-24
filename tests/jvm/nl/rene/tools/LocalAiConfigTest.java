package nl.rene.tools;

/** Instellingen van de assistent: geldige waarden, tekst opschonen, wat elke keuze betekent, en de instructie voor het model. */
public class LocalAiConfigTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static boolean aangeboden(String sha) {
        for (LocalAi.Model m : LocalAi.MODELS) if (m.sha.equals(sha)) return true;
        return false;
    }

    public static void main(String[] a) {
        check("kort".equals(LocalAi.cfgValid("style", "kort")) && LocalAi.cfgValid("style", "lang") == null, "lengte: alleen bekende waarden");
        check(LocalAi.cfgValid("onbekend", "x") == null && LocalAi.cfgValid("power", "max") != null && LocalAi.cfgValid("idle", "15") != null, "onbekende instelling geweigerd");
        check("normaal".equals(LocalAi.cfgDefault("style")) && "app".equals(LocalAi.cfgDefault("lang")) && "24".equals(LocalAi.cfgDefault("history")) && "4".equals(LocalAi.cfgDefault("idle")), "standaardwaarden");
        check("normaal".equals(LocalAi.cfg(null, "creative")), "zonder telefoon: de standaard");
        check("a\nb".equals(LocalAi.cleanText("  a\u0000\nb\u001b  ", 100)), "tekst: stuurtekens weg, witruimte rondom weg, regels blijven");
        String lang = new String(new char[3000]).replace('\0', 'x');
        check(LocalAi.cleanText(lang, LocalAi.TEXT_MAX).length() == 1000 && LocalAi.cfgValid("about", lang).length() == 1000, "tekst: hooguit 1000 tekens");
        check(LocalAi.maxTokens("kort") < LocalAi.maxTokens("normaal") && LocalAi.maxTokens("normaal") < LocalAi.maxTokens("uitgebreid"), "lengte: meer ruimte bij uitgebreid");
        check(LocalAi.temperature("precies") < LocalAi.temperature("normaal") && LocalAi.temperature("normaal") < LocalAi.temperature("creatief"), "creativiteit: temperatuur oplopend");
        check(LocalAi.historyFor("8") == 8 && LocalAi.historyFor("48") == 48 && LocalAi.historyFor("x") == 24, "gespreksgeheugen");
        check(LocalAi.idleMs("1") == 60_000L && LocalAi.idleMs("15") == 900_000L && LocalAi.idleMs("99") == 240_000L, "vrijgeven na");
        check(LocalAi.threadsFor("zuinig", 8) == 2 && LocalAi.threadsFor("normaal", 8) == 4 && LocalAi.threadsFor("max", 8) == 6 && LocalAi.threadsFor("max", 4) == 2 && LocalAi.threadsFor("max", 12) == 6 && LocalAi.threadsFor("normaal", 2) == 2, "rekenkracht: aantal kernen");
        String s = LocalAi.buildSystem("vrijdag 23 oktober 2026", "normaal", "nl", "", "");
        check(s.contains("Nederlands") && s.contains("vrijdag 23 oktober 2026") && !s.contains("Over de gebruiker"), "standaard: Nederlands, datum, niets persoonlijks");
        check(LocalAi.buildSystem("d", "kort", "en", "", "").contains("Engels") && LocalAi.buildSystem("d", "kort", "en", "", "").contains("kort"), "kort en Engels");
        check(LocalAi.buildSystem("d", "uitgebreid", "auto", "", "").contains("dezelfde taal als de vraag") && LocalAi.buildSystem("d", "uitgebreid", "auto", "", "").contains("uitgebreide"), "uitgebreid en zelfde taal");
        String p = LocalAi.buildSystem("d", "normaal", "nl", "Ik woon in Rotterdam.", "Spreek me aan met je.");
        check(p.contains("Over de gebruiker") && p.contains("Ik woon in Rotterdam.") && p.contains("Spreek me aan met je.") && p.indexOf("verzin geen feiten") < p.indexOf("Over de gebruiker"), "persoonlijk achteraan, vaste regels blijven");
        // Oude modelbestanden (na een update met een nieuwer model)
        check(!LocalAi.orphan(LocalAi.SMALL.file, LocalAi.MODELS) && !LocalAi.orphan(LocalAi.LARGE.file + ".tmp", LocalAi.MODELS) && !LocalAi.orphan(LocalAi.EMBED.file + ".download", LocalAi.MODELS), "huidige modellen: geen oud bestand");
        check(LocalAi.orphan("Qwen2-1.5B-Q4_K_M.gguf", LocalAi.MODELS) && LocalAi.orphan("oud.gguf.download", LocalAi.MODELS) && !LocalAi.orphan("chats.json", LocalAi.MODELS), "oude modellen herkend, andere bestanden niet");
        check(LocalAi.SMALL.replaces.isEmpty() && new LocalAi.Model("x", "X", "", "r", "c", "f.gguf", 1, "s", 4096, false).replaces("klein", "Beter").replaces.equals("klein"), "nieuw model kan een ouder vervangen");
        // Qwen3.5 als opvolgers: eigen id en bestand, vervangt het oude, het oude bestand blijft bruikbaar
        check(LocalAi.model("klein35") == LocalAi.SMALL35 && LocalAi.SMALL35.replaces.equals("klein") && !LocalAi.SMALL35.news.isEmpty()
                && LocalAi.model("groot35") == LocalAi.LARGE35 && LocalAi.LARGE35.replaces.equals("groot") && !LocalAi.LARGE35.news.isEmpty(), "Qwen3.5 vervangt klein en groot");
        java.util.Set<String> ids = new java.util.HashSet<>(), files = new java.util.HashSet<>();
        boolean uniq = true;
        for (LocalAi.Model m : LocalAi.MODELS) { uniq &= ids.add(m.id) && files.add(m.file); if (!m.replaces.isEmpty()) uniq &= LocalAi.model(m.replaces) != null && !LocalAi.model(m.replaces).embed; }
        check(uniq, "elk model een eigen id en bestand; vervangt een bestaand taalmodel");
        // De gedeelde lijst (kern/ai-modellen.json) en de app zeggen hetzelfde over wie wie opvolgt
        boolean gelijk = true;
        for (LocalAi.Model m : LocalAi.MODELS) for (String[] x : AiLijst.ALLE) if (x[5].equals(m.sha)) {
            String oud = m.replaces.isEmpty() ? "" : LocalAi.model(m.replaces).sha;
            String eerder = x[6]; // een opvolger die Tools niet aanbiedt, wordt overgeslagen
            while (!eerder.isEmpty() && !aangeboden(AiLijst.van(eerder)[5])) eerder = AiLijst.van(eerder)[6];
            gelijk &= x[3].equals(m.file) && Long.parseLong(x[4]) == m.size && oud.equals(eerder.isEmpty() ? "" : AiLijst.van(eerder)[5]);
        }
        check(gelijk && LocalAi.SMALL.sha.startsWith("72c5c3cb") && LocalAi.SMALL.size == 1_282_439_584L && LocalAi.EMBED.sha.startsWith("06507c7b"), "opvolgers gelijk aan de gedeelde lijst van de kern");
        check(LocalAi.LARGE.big() && LocalAi.LARGE35.big() && !LocalAi.SMALL.big() && !LocalAi.SMALL35.big() && !LocalAi.EMBED.big(), "grote modellen: geheugen aangeraden");
        check(!LocalAi.orphan(LocalAi.SMALL35.file, LocalAi.MODELS) && !LocalAi.orphan(LocalAi.LARGE.file, LocalAi.MODELS), "oude en nieuwe modellen naast elkaar: geen oud bestand");
        // Resten van een vervangen model dat je niet hebt (en niet downloadt): ook op te ruimen; van een model in gebruik of bezig niet
        java.util.Set<String> none = new java.util.HashSet<>(), klaar = new java.util.HashSet<>(java.util.Arrays.asList("klein", "groot"));
        check(LocalAi.leftover(LocalAi.LARGE.file + ".download", LocalAi.MODELS, none) && LocalAi.leftover(LocalAi.SMALL.file + ".tmp", LocalAi.MODELS, none) && LocalAi.leftover(LocalAi.SMALL.file, LocalAi.MODELS, none), "resten van een vervangen model: opruimen");
        check(!LocalAi.leftover(LocalAi.LARGE.file + ".download", LocalAi.MODELS, klaar) && !LocalAi.leftover(LocalAi.SMALL.file, LocalAi.MODELS, klaar), "vervangen model dat klaar of bezig is: blijft");
        check(!LocalAi.leftover(LocalAi.SMALL35.file + ".download", LocalAi.MODELS, none) && !LocalAi.leftover(LocalAi.EMBED.file + ".tmp", LocalAi.MODELS, none) && !LocalAi.leftover("chats.json", LocalAi.MODELS, none) && LocalAi.leftover("oud.gguf", LocalAi.MODELS, none), "nieuwste modellen en andere bestanden: blijven");
        // Past in het geheugen van het model
        String k1000 = new String(new char[1000]).replace('\0', 'a'), k500 = new String(new char[500]).replace('\0', 'b');
        String[] f = LocalAi.persFit(k1000, k1000, 4096);
        check(f[0].length() == 1000 && f[1].length() == 1000, "groot geheugen: persoonlijke teksten heel");
        f = LocalAi.persFit(k1000, k500, 3072);
        check(f[0].length() + f[1].length() <= 1200 && f[0].length() == 800 && f[1].length() == 400, "kleiner geheugen: naar verhouding ingekort");
        f = LocalAi.persFit("kort", "", 2048);
        check("kort".equals(f[0]) && "".equals(f[1]), "korte tekst blijft heel");
        check(LocalAi.cut("ab\uD83D\uDE00", 3).equals("ab"), "inkorten knipt geen emoji doormidden");
        check(LocalAi.maxFor(4096, "uitgebreid", 900) == 2048 && LocalAi.maxFor(3072, "uitgebreid", 4000) <= 3072 - 4000 / 3 - 700, "antwoordlengte laat ruimte voor de vraag");
        check(LocalAi.maxFor(4096, "kort", 900) == 400 && LocalAi.maxFor(1024, "normaal", 5000) == 256, "antwoordlengte: keuze, en altijd minstens 256");
        if (fails > 0) { System.out.println(fails + " fout(en)"); System.exit(1); }
        System.out.println("alles goed");
        System.exit(0);
    }
}
