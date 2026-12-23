package nl.rene.tools;

import nl.rene.kern.Logboek;

/** Waarom de app stopte (ApplicationExitInfo): vaste woorden, en uit een ANR alleen de plek in de code. */
public class AfsluitingTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        nl.rene.kern.Updater.app(App.updateGegevens()); nl.rene.kern.Kern.omgeving(new KernOmgeving()); // zoals App.onCreate
        check(Afsluiting.reden(Afsluiting.ANR).contains("vastgelopen"), "ANR: vastgelopen (telt als probleem)");
        check(Logboek.probleem("AFSLUITING", "vorige keer gestopt: " + Afsluiting.reden(Afsluiting.CRASH_NATIVE)), "buiten Java vastgelopen: probleem");
        check(Afsluiting.vastloper(Afsluiting.ANR, 100), "ANR in beeld = vastloper");
        check(!Afsluiting.vastloper(Afsluiting.ANR, 400), "ANR op de achtergrond: geen vastloper");
        check(Afsluiting.vastloper(Afsluiting.CRASH_NATIVE, 400), "vastgelopen buiten Java = vastloper");
        check(!Afsluiting.vastloper(Afsluiting.CRASH, 100), "Java-vastloper heeft al zijn eigen CRASH-regel");
        check(Afsluiting.opgeruimd(Afsluiting.LOW_MEMORY, 400), "weinig geheugen op de achtergrond: samengevat");
        check(!Afsluiting.opgeruimd(Afsluiting.LOW_MEMORY, 100), "weinig geheugen in beeld: een eigen regel");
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
