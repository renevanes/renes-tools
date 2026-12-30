package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Toepassingen aan of uit (Modules): de bewaarde lijst, en in de broncode dat elke taak van een toepassing kijkt of
 * die aan staat, met het id van zijn eigen moduleblad.
 */
public class ModulesTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static String lees(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** Per moduleblad: id → soort, en de java-patronen. Eenvoudig gelezen (vaste opmaak van de bladen). */
    static final Map<String, String> SOORT = new HashMap<>();
    static final Map<String, List<String>> JAVA = new HashMap<>();

    static void bladen() throws Exception {
        File[] fs = new File("modules").listFiles((d, n) -> n.endsWith(".json") && !n.equals("bekend.json"));
        if (fs == null) return;
        for (File f : fs) {
            String s = lees(f);
            Matcher id = Pattern.compile("\"id\"\\s*:\\s*\"([a-z0-9]+)\"").matcher(s), so = Pattern.compile("\"soort\"\\s*:\\s*\"([a-z]+)\"").matcher(s);
            Matcher ja = Pattern.compile("\"java\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(s);
            if (!id.find() || !so.find()) continue;
            SOORT.put(id.group(1), so.group(1));
            List<String> pat = new ArrayList<>();
            if (ja.find()) { Matcher q = Pattern.compile("\"([^\"]+)\"").matcher(ja.group(1)); while (q.find()) pat.add(q.group(1)); }
            JAVA.put(id.group(1), pat);
        }
    }

    static String moduleVan(String klasse) {
        for (Map.Entry<String, List<String>> e : JAVA.entrySet())
            for (String p : e.getValue()) if (klasse.matches(p.replace("*", ".*"))) return e.getKey();
        return null;
    }

    public static void main(String[] a) throws Exception {
        // De bewaarde lijst
        check(Modules.geldig("podcasts") && Modules.geldig("a1") && !Modules.geldig("") && !Modules.geldig(null) && !Modules.geldig("Podcasts")
                && !Modules.geldig("1a") && !Modules.geldig("../x") && !Modules.geldig("a-b") && !Modules.geldig("abcdefghijabcdefghijabcdefghijabc"), "alleen een id van kleine letters en cijfers");
        check(Modules.lees("[\"spotify\",\"podcasts\",\"../x\",5,\"podcasts\"]").toString().equals("[podcasts, spotify]"), "lezen: geldige id's, gesorteerd, zonder dubbele");
        check(Modules.lees("kapot").isEmpty() && Modules.lees("").isEmpty() && Modules.lees(null).isEmpty() && Modules.lees("{\"uit\":1}").isEmpty(), "kapot of leeg = alles aan");
        StringBuilder veel = new StringBuilder("[");
        for (int i = 0; i < 500; i++) veel.append(i == 0 ? "" : ",").append("\"m").append(i).append('"');
        check(Modules.lees(veel.append(']').toString()).size() == Modules.MAX, "hooguit MAX id's");
        Set<String> s = new LinkedHashSet<>(); s.add("radio"); s.add("agenda");
        check(Modules.schrijf(s).equals("[\"agenda\",\"radio\"]") && Modules.lees(Modules.schrijf(s)).equals(new java.util.TreeSet<>(s)), "schrijven en weer lezen");

        // In de bron: elke taak en elk gebruik met een bestaand id van een toepassing
        bladen();
        check(SOORT.size() > 40 && "toepassing".equals(SOORT.get("podcasts")) && "basis".equals(SOORT.get("basis")), "modulebladen gelezen");
        File[] bron = BronCode.java();
        check(bron != null, "broncode gevonden");
        Pattern gebruik = Pattern.compile("Modules\\.(?:aan|taakUit)\\((?:[^;\"()]|\\([^;\"()]*\\))*\"([^\"]*)\"");
        int taken = 0;
        for (File f : bron) {
            String klasse = f.getName().replace(".java", ""), t = lees(f), eigen = moduleVan(klasse);
            if (klasse.equals("Modules")) continue;
            Matcher m = gebruik.matcher(t);
            while (m.find()) {
                String id = m.group(1);
                check("toepassing".equals(SOORT.get(id)), klasse + ": " + id + " is een toepassing");
                if (!"basis".equals(eigen)) check(id.equals(eigen), klasse + ": " + id + " is zijn eigen module (" + eigen + ")");
            }
            if (t.contains("extends JobService") && !"basis".equals(eigen) && "toepassing".equals(SOORT.get(eigen))) {
                taken++;
                check(t.contains("Modules.taakUit(this, ") && t.indexOf("Modules.taakUit(") > t.indexOf("onStartJob("), klasse + ": kijkt in onStartJob of " + eigen + " aan staat");
            }
        }
        // Wekkers, plekken, scans en dagelijkse taken van een toepassing die uit staat
        String[][] moet = {{"Auto", "Modules.aan(c, \"automatiseringen\")"}, {"AutoActions", "Auto.actief(c)"}, {"RadioAlarm", "Modules.aan(c, \"radio\")"},
                {"ApparatenJob", "Modules.aan(c, \"apparaten\")"}, {"Vpn", "Modules.aan(c, \"vpn\")"}, {"BeveiligingHaak", "Modules.aan(c, id)"},
                {"AllBackupHaak", "Modules.aan(c, id)"}, {"BestandenHaak", "Modules.aan(c, id)"}, {"SignalenScan", "Modules.bronAan("},
                {"GebruikStore", "Modules.aan(c, \"gebruik\")"}, {"RadioHaak", "Modules.aan(c, id)"}, {"NotesHaak", "Modules.aan(c, id)"}, {"HistoryListener", "Modules.aan(this, \"meldingen\")"}};
        for (String[] m2 : moet) check(lees(BronCode.van(m2[0])).contains(m2[1]), m2[0] + " kijkt: " + m2[1]);
        // Haken: de lijst die bij het bouwen uit de modulebladen komt (ModuleHaken), elk met het id van zijn eigen module
        ModuleHaak[] haken = ModuleHaak.alle();
        Set<String> hids = new java.util.HashSet<>();
        for (ModuleHaak h : haken) {
            String k = h.getClass().getSimpleName();
            check(h.id != null && SOORT.containsKey(h.id) && !"basis".equals(SOORT.get(h.id)) && h.id.equals(moduleVan(k)) && hids.add(h.id), k + ": haak van " + h.id);
        }
        // Wie een haak weghaalt (ook uit het blad), moet hem hier ook weghalen: anders vallen wekkers of taken stil weg
        String[] moetHaak = {"agenda", "apparaten", "assistent", "automatiseringen", "backup", "bestanden", "beveiliging", "checkin", "contacten", "facturen", "gebruik", "locatie", "meldingen", "notities", "opnemen", "pakketten", "podcasts", "radio", "redial", "routes", "signalen", "skin", "slaappraat", "speler", "spotify", "stem", "toiletten", "vpn", "wachtwoordkluis", "walive", "whatsapp"};
        for (String id : moetHaak) check(hids.contains(id), "haak van " + id + " staat in de lijst");
        haken[0] = null;
        check(ModuleHaak.alle()[0] != null, "de lijst van haken is niet van buiten te veranderen");
        // De basis noemt bij wekkers, terugzetten en het dagelijkse onderhoud geen toepassing meer: dat doen hun haken
        for (String k : new String[]{"AlarmReceiver", "Herstel", "Care"}) {
            String t = lees(BronCode.van(k));
            check(!t.contains("Modules.aan(") && t.contains("ModuleHaak.alle()"), k + " loopt de haken langs");
        }
        check(taken >= 14, "alle taken van toepassingen nagekeken (" + taken + ")");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("ModulesTest: alles goed");
    }
}
