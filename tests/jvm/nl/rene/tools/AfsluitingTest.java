package nl.rene.tools;

import nl.rene.kern.Logboek;

/** Waarom de app stopte (ApplicationExitInfo): vaste woorden, en uit een ANR alleen de plek in de code. */
public class AfsluitingTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static final long T = 1_766_000_000_000L;
    static Afsluiting.Stand st(char waar, String loopt) { return new Afsluiting.Stand(waar, T, loopt); }
    static Afsluiting.Stand lees(String s) { return Afsluiting.Stand.lees(s.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }

    /** De stand die Tools aan Android meegeeft: vaste vorm, en die beslist of er iets afgebroken werd. */
    static void stand() {
        Afsluiting.Stand uit = lees(st('u', "").tekst());
        check(uit != null && uit.waar == 'u' && uit.loopt.isEmpty() && uit.sinds == T, "stand heen en terug");
        StringBuilder alle = new StringBuilder(); java.util.Set<String> letters = new java.util.HashSet<>();
        for (String[] l : Afsluiting.LOOPT) { alle.append(l[0]); letters.add(l[0]); }
        check(letters.size() == Afsluiting.LOOPT.length, "elke letter één keer");
        String vol = new Afsluiting.Stand('b', 999_999_999_999_999L, alle.toString()).tekst();
        check(vol.length() <= 128 && lees(vol) != null && lees(vol).loopt.equals(alle.toString()), "alles tegelijk past in wat Android bewaart");
        check(Afsluiting.Stand.lees(null) == null && lees("") == null && lees("2;u;jan;") == null && lees("2;u;5;Jan") == null && lees("2;x;5;") == null, "iets anders: geen stand");
        check(Afsluiting.opgeruimd(Afsluiting.OTHER, 125, uit, false), "uit beeld, niets liep: samengevat, ook als Android het een voorgronddienst noemt (meldingenlezer)");
        check(Afsluiting.opgeruimd(Afsluiting.OTHER, 125, st('n', "v"), false), "alleen een VPN: samengevat (telt daar apart)");
        for (String[] l : Afsluiting.LOOPT) if (!l[0].equals("v"))
            check(!Afsluiting.opgeruimd(Afsluiting.OTHER, 125, st('u', l[0]), true), "bezig met " + l[2] + ": een eigen regel");
        check(!Afsluiting.opgeruimd(Afsluiting.OTHER, 125, st('b', ""), true), "in beeld: een eigen regel");
        check(!Afsluiting.opgeruimd(Afsluiting.OTHER, 100, uit, true), "volgens Android in beeld: een eigen regel");
        check(!Afsluiting.opgeruimd(Afsluiting.ANR, 125, uit, false) && !Afsluiting.opgeruimd(Afsluiting.CRASH_NATIVE, 125, uit, false), "een vastloper nooit in de samenvatting");
        check(!Afsluiting.opgeruimd(Afsluiting.USER_REQUESTED, 125, uit, false) && Afsluiting.opgeruimd(Afsluiting.USER_REQUESTED, 125, uit, true), "door Rene gestopt: een eigen regel; door de telefoon met dezelfde reden: samengevat");
        check(!Afsluiting.vastloper(Afsluiting.ANR, 125, uit) && Afsluiting.vastloper(Afsluiting.ANR, 125, st('b', "")) && Afsluiting.vastloper(Afsluiting.ANR, 125, st('u', "p")), "ANR: de stand beslist of het te merken was");
        check(uit.woorden(T + 35_000).equals("35 s uit beeld"), "hoe lang uit beeld");
        check(st('n', "").woorden(T + 35_000).equals("35 s na starten op de achtergrond"), "niet geopend geweest: geen 'uit beeld'");
        check(st('u', "psv").woorden(T + 600_000).equals("10 min uit beeld, bezig: podcast, slaappraat, vpn"), "wat er liep");
        check(Afsluiting.duur(-5).equals("0 s") && Afsluiting.duur(3 * 3600_000L).equals("3 uur"), "duur in woorden");
        check(Afsluiting.waarom(Afsluiting.USER_REQUESTED, null, "stop nl.rene.tools due to o-stop(40)").equals("opgeruimd door de telefoon [o-stop 40]"), "de telefoon stopte hem: niet 'door jou gestopt'");
        check(Afsluiting.waarom(Afsluiting.USER_REQUESTED, null, "remove task").equals("door jou gestopt (weggeveegd of geforceerd) [remove task]"), "weggeveegd: wel door jou");
        check(Afsluiting.speelt("playing") && Afsluiting.speelt("connecting") && Afsluiting.speelt("interrupted") && !Afsluiting.speelt("paused") && !Afsluiting.speelt("stopped") && !Afsluiting.speelt("ended"), "speler: wat als bezig telt");
    }

    /** Tientallen keren op een dag opgeruimd: één regel met de aantallen, hooguit eens per SAMEN_MS. */
    static void samen() {
        org.json.JSONObject w = new org.json.JSONObject();
        long t = T + 41 * 60_000L;
        for (int i = 0; i < 40; i++) Afsluiting.erbij(w, "opgeruimd door de telefoon [o-kill 40]", T + i * 60_000L, new Afsluiting.Stand(i < 5 ? 'n' : 'u', T + i * 60_000L - (i < 30 ? 20_000 : 5 * 60_000L), i < 3 ? "v" : ""));
        Afsluiting.erbij(w, "weinig geheugen", t, new Afsluiting.Stand('u', t - 3 * 3600_000L, ""));
        Afsluiting.erbij(w, "weinig geheugen", t, null);
        String s = Afsluiting.samenvatting(w, "geen");
        check(s.equals("op de achtergrond opgeruimd, geen werk gemeld: 42×, " + Afsluiting.tijd(T) + " tot " + Afsluiting.tijd(t)
                + "; binnen een minuut uit beeld 25, binnen tien minuten uit beeld 10, langer uit beeld 1, op de achtergrond gestart 5, niet bekend 1; met vpn 3"
                + "; beperking volgens Android: geen; reden: opgeruimd door de telefoon [o-kill 40] 40, weinig geheugen 2"), "de regel: " + s);
        String lang = "gestopt door Android (signaal) [een twee drie vier vijf zes zeven acht negen tien elf twaalf]";
        for (int i = 0; i < 6; i++) Afsluiting.erbij(w, lang + i, t, null);
        s = Afsluiting.samenvatting(w, "batterijoptimalisatie");
        check(s.endsWith(", overig 5") && s.contains("beperking volgens Android: batterijoptimalisatie"), "veel redenen: de rest samen, de beperking staat ervoor");
        check(s.indexOf("[o-kill 40] 40") < Logboek.MAX_REGEL, "de belangrijkste reden past in een regel van het logboek (" + s.length() + ")");
        s = Afsluiting.samenvatting(w, "geen").replaceAll("; reden: .*", "");
        check(Logboek.schoon(s).equals(s) && !Logboek.probleem("AFSLUITING", s), "gaat heel mee in het opgeschoonde logboek, niet als probleem");
        check(Afsluiting.tijdVoorRegel(0, t) && !Afsluiting.tijdVoorRegel(t, t + 60_000L) && Afsluiting.tijdVoorRegel(t, t + Afsluiting.SAMEN_MS), "hooguit eens per zes uur een regel");
        check(Afsluiting.tijdVoorRegel(t, t - 60_000L), "klok teruggezet: gewoon een regel");
    }

    /** Elke voorgronddienst meldt dat hij loopt en weer klaar is: anders lijkt afgebroken werk op gewoon opruimen. */
    static void elkeDienst() throws Exception {
        java.util.Set<String> bekend = new java.util.HashSet<>();
        for (String[] l : Afsluiting.LOOPT) bekend.add(l[1]);
        int n = 0;
        for (java.io.File f : BronCode.java()) {
            String s = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8), k = f.getName().replace(".java", "");
            if (k.equals("Fg") || !(s.contains("Fg.start(") || s.contains("startForeground("))) continue;
            n++;
            if (k.equals("PodcastService") || k.equals("RadioService")) continue; // via Player.changed, naar hun status
            boolean begin = s.contains("Fg.start(") || s.contains("Afsluiting.loopt(this, true)");
            boolean eind = s.replace(" ", "").contains("Afsluiting.loopt(this,false)") || k.equals("DoorwerkDienst");
            check(bekend.contains(k) && begin && eind, k + ": meldt dat hij loopt en klaar is (Afsluiting.LOOPT)");
        }
        check(n >= 13, "voorgronddiensten gevonden: " + n);
        for (String k : new String[]{"AllBackupJob", "PodcastDownloadJob", "WaBackupJob"}) {
            String s = new String(java.nio.file.Files.readAllBytes(BronCode.van(k).toPath()), java.nio.charset.StandardCharsets.UTF_8);
            check(bekend.contains(k) && s.contains("Afsluiting.loopt(\"" + k + "\", true)") && s.contains("Afsluiting.loopt(\"" + k + "\", false)"), k + ": idem");
        }
        // Facturen: meer taken kunnen tegelijk lopen, dus pas klaar als er geen meer bezig is
        String f = new String(java.nio.file.Files.readAllBytes(BronCode.van("FacturenJob").toPath()), java.nio.charset.StandardCharsets.UTF_8);
        check(bekend.contains("FacturenJob") && f.contains("Afsluiting.loopt(\"FacturenJob\", !ACTIEF.isEmpty())")
            && f.contains("bezig(params, true)") && f.contains("bezig(params, false)"), "FacturenJob: meldt per taak");
    }

    public static void main(String[] a) throws Exception {
        nl.rene.kern.Updater.app(App.updateGegevens()); nl.rene.kern.Kern.omgeving(new KernOmgeving()); // zoals App.onCreate
        check(Afsluiting.reden(Afsluiting.ANR).contains("vastgelopen"), "ANR: vastgelopen (telt als probleem)");
        check(Logboek.probleem("AFSLUITING", "vorige keer gestopt: " + Afsluiting.reden(Afsluiting.CRASH_NATIVE)), "buiten Java vastgelopen: probleem");
        check(Afsluiting.vastloper(Afsluiting.ANR, 100, null), "ANR in beeld = vastloper");
        check(!Afsluiting.vastloper(Afsluiting.ANR, 400, null), "ANR op de achtergrond: geen vastloper");
        check(Afsluiting.vastloper(Afsluiting.CRASH_NATIVE, 400, null), "vastgelopen buiten Java = vastloper");
        check(!Afsluiting.vastloper(Afsluiting.CRASH, 100, null), "Java-vastloper heeft al zijn eigen CRASH-regel");
        check(Afsluiting.opgeruimd(Afsluiting.LOW_MEMORY, 400, null, false), "weinig geheugen op de achtergrond: samengevat");
        check(!Afsluiting.opgeruimd(Afsluiting.LOW_MEMORY, 100, null, false), "weinig geheugen in beeld: een eigen regel");
        check(!Afsluiting.opgeruimd(Afsluiting.OTHER, 125, null, false), "zonder stand beslist het belang van Android");
        stand();
        samen();
        elkeDienst();
        check(Afsluiting.overslaan(Afsluiting.EXIT_SELF) && Afsluiting.overslaan(Afsluiting.PACKAGE_UPDATED), "zelf gestopt en bijwerken: niet loggen");
        for (int r = 0; r <= 16; r++) check(!Afsluiting.reden(r).isEmpty(), "reden " + r + " heeft vaste woorden");
        check(Afsluiting.reden(99).equals("onbekende reden"), "onbekend nummer");
        check(Afsluiting.belang(100).equals("in beeld") && Afsluiting.belang(400).equals("achtergrond"), "belang in vaste woorden");
        check(Afsluiting.proces("nl.rene.tools:herstart", "nl.rene.tools").equals(" proces :herstart"), "procesnaam: alleen het deel achter de dubbele punt");
        check(Afsluiting.proces("nl.rene.tools", "nl.rene.tools").isEmpty(), "hoofdproces: niets");
        check(Afsluiting.proces("com.ander.app", "nl.rene.tools").isEmpty(), "ander proces: niets");

        // Wat Android er zelf bij schreef: de onderreden uit toString, anders de omschrijving; nooit namen, nummers of paden
        String info = "ApplicationExitInfo(timestamp=23-12-2026 01:02 pid=4321 realUid=10234 process=nl.rene.tools reason=13 (OTHER KILLS BY SYSTEM) subreason=%s status=0 importance=125 pss=0.00 description=%s state=empty trace=null)";
        check(Afsluiting.toelichting(String.format(info, "2 (TOO MANY CACHED)", "null"), null).equals(" [too many cached]"), "onderreden van Android");
        check(Afsluiting.toelichting(String.format(info, "0 (UNKNOWN)", "x"), "stop nl.rene.tools due to from pid 4321").equals(" [stop due to from pid]"), "onbekend: de omschrijving, zonder pakket en nummer");
        check(Afsluiting.toelichting("iets anders", "kill com.voorbeeld.app /data/user/0/x u0a123 jan@voorbeeld.nl swipe_up clean").equals(" [kill swipe up clean]"), "pakket, pad, gebruiker en adres vallen weg");
        check(Afsluiting.toelichting(String.format(info, "33 (EXCESSIVE_OUTGOING_BROADCASTS_WHILE_CACHED)", "x"), null).equals(" [excessive outgoing broadcasts while cached]"), "een lange onderreden");
        check(Afsluiting.toelichting(null, "[TOO MANY EMPTY] bg").equals(" [too many empty bg]"), "haken in de omschrijving");
        check(Afsluiting.toelichting(String.format(info, "2040 (UNKNOWN)", "o-kill(40)"), "o-kill(40)").equals(" [o-kill 40]"), "de telefoon ruimde de app zelf op: met het nummer");
        check(Afsluiting.toelichting(String.format(info, "0 (UNKNOWN)", "x"), "stop nl.rene.tools due to o-stop(40)").equals(" [o-stop 40]"), "idem, geforceerd gestopt: zonder pakket");
        check(Afsluiting.toelichting(null, "com.foo-kill(40)").isEmpty() && !Afsluiting.toelichting(null, "o-kill(123456)").contains("1"), "alleen precies die vorm mag een nummer hebben");
        check(Afsluiting.toelichting(null, null).isEmpty() && Afsluiting.toelichting("", "12345 :x").isEmpty(), "niets bruikbaars: niets");
        StringBuilder lang = new StringBuilder(); for (int i = 0; i < 500; i++) lang.append("woord ");
        check(Afsluiting.toelichting(null, lang.toString()).length() <= 63, "hooguit 60 tekens");

        String trace = "----- pid 1234 at 2026-12-03 02:41:00 -----\n"
                + "Cmd line: nl.rene.tools\n\n"
                + "\"main\" prio=5 tid=1 Blocked\n"
                + "  | group=\"main\" sCount=1 ucsCount=0 flags=1 obj=0x72a3 self=0xb4\n"
                + "  at java.lang.Object.wait(Native Method)\n"
                + "  - waiting to lock <0x0c2a> (a java.lang.Object) held by thread 23\n"
                + "  at android.webkit.WebViewChromium.evaluateJavaScript(WebViewChromium.java:812)\n"
                + "  at android.os.Handler.handleCallback(Handler.java:959)\n"
                + "  at nl.rene.tools.MainActivity.coverOff(MainActivity.java:263)\n"
                + "  at nl.rene.tools.MainActivity.onStart(MainActivity.java:654)\n"
                + "\n"
                + "\"Thread-7\" prio=5 tid=23 Runnable\n"
                + "  at nl.rene.tools.Geheim.wachtwoord(Geheim.java:1)\n";
        String h = Afsluiting.hoofddraad(trace);
        check(h.startsWith("hoofddraad (Blocked):"), "stand van de hoofddraad: " + h.split("\n")[0]);
        check(h.contains("  at nl.rene.tools.MainActivity.coverOff(MainActivity.java:263)"), "eerste plek in de eigen code");
        check(h.contains("  at java.lang.Object.wait(Native Method)"), "bovenste plek");
        check(!h.contains("Thread-7") && !h.contains("Geheim"), "alleen de hoofddraad");
        check(!h.contains("pid") && !h.contains("0x"), "geen procesnummers of adressen");
        check(h.indexOf("MainActivity.coverOff") < h.indexOf("bovenaan:"), "eigen code eerst (daarop groepeert het nalopen)");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*at (nl\\.rene\\.tools\\.[\\w$.]+)\\(([\\w$]+\\.java):(\\d+)\\)", java.util.regex.Pattern.MULTILINE).matcher(h);
        check(m.find() && m.group(1).equals("nl.rene.tools.MainActivity.coverOff"), "het nalopen (STAPEL in analyse.py) vindt de eigen plek");
        check(Afsluiting.hoofddraad("niets bruikbaars").isEmpty() && Afsluiting.hoofddraad(null).isEmpty(), "geen trace: leeg");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("AfsluitingTest: alles goed");
    }
}
