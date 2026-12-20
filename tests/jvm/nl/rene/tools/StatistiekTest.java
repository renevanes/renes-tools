package nl.rene.tools;

import nl.rene.kern.Statistiek;

import org.json.JSONArray;
import org.json.JSONObject;

/** Statistieken: alleen tellingen en de plek van een vastloper, nooit foutteksten of gegevens. */
public class StatistiekTest {
    static void check(boolean ok, String m) { if (!ok) throw new AssertionError(m); System.out.println("✓ " + m); }

    public static void main(String[] a) throws Exception {
        nl.rene.kern.Updater.app(App.updateGegevens()); nl.rene.kern.Kern.omgeving(new KernOmgeving()); // zoals App.onCreate
        Throwable cause = new java.io.FileNotFoundException("/storage/emulated/0/Jan de Vries.pdf");
        cause.setStackTrace(new StackTraceElement[]{ new StackTraceElement("java.io.File", "open", "File.java", 1),
                new StackTraceElement("nl.rene.tools.PdfTools", "copy", "PdfTools.java", 91) });
        IllegalStateException top = new IllegalStateException("sms van Jan 0612345678 over het feest", cause);
        top.setStackTrace(new StackTraceElement[]{ new StackTraceElement("android.os.Handler", "dispatch", "Handler.java", 10),
                new StackTraceElement("nl.rene.tools.Podcasts", "open", "Podcasts.java", 72) });
        String k = Statistiek.crashKey(top);
        check(k.equals("java.io.FileNotFoundException | PdfTools.copy:91"), "vastloper: soort en plek van de oorzaak (" + k + ")");
        check(!k.contains("Jan") && !k.contains("0612") && !k.contains("storage"), "geen fouttekst, naam, nummer of pad");
        Error oom = new OutOfMemoryError("geheim 123");
        oom.setStackTrace(new StackTraceElement[]{ new StackTraceElement("java.util.Arrays", "copyOf", "Arrays.java", 1) });
        check(Statistiek.crashKey(oom).equals("java.lang.OutOfMemoryError | buiten de app"), "fout buiten de eigen code");
        Throwable noOwn = new IllegalStateException("x", new RuntimeException("y"));
        noOwn.setStackTrace(new StackTraceElement[]{ new StackTraceElement("nl.rene.tools.Outer$Inner", "run", "Outer.java", 5) });
        noOwn.getCause().setStackTrace(new StackTraceElement[0]);
        check(Statistiek.crashKey(noOwn).equals("java.lang.RuntimeException | Outer.run:5"), "oorzaak zonder eigen code: plek van hoger; geneste class: buitenste naam");
        check(Statistiek.crashKey(null).equals("onbekend | buiten de app"), "leeg");
        Throwable inKern = new IllegalArgumentException("x");
        inKern.setStackTrace(new StackTraceElement[]{ new StackTraceElement("java.util.HashMap", "get", "HashMap.java", 1), new StackTraceElement("nl.rene.kern.Taal", "dict", "Taal.java", 9) });
        check(Statistiek.crashKey(inKern).equals("java.lang.IllegalArgumentException | Taal.dict:9"), "fout in de kern (nl.rene.kern) telt als eigen code");

        check(Statistiek.tag("BACKUP").equals("BACKUP") && Statistiek.tag("Jan belde").equals("ANDERS") && Statistiek.tag(null).equals("ANDERS")
                && Statistiek.tag("0612345678").equals("ANDERS"), "alleen vaste namen als soort logregel");
        boolean toiletLog = Statistiek.tag("TOILET").equals("TOILET");
        for (String f : new String[]{"Toiletten", "ToilettenScan", "ToilettenSamen", "ToilettenOsm", "ToilettenBridge", "ToilettenJob"}) {
            String src = new String(java.nio.file.Files.readAllBytes(BronCode.van(f).toPath()), java.nio.charset.StandardCharsets.UTF_8);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("App\\.log\\(\\w+, \"(\\w+)\", (.*?)\\);").matcher(src);
            while (m.find()) toiletLog &= m.group(1).equals("TOILET") && m.group(2).replaceAll("\"[^\"]*\"", "").replaceAll("e\\.getClass\\(\\)\\.getSimpleName\\(\\)|t\\.optInt\\(\"?\\w*\"?\\)|[ +]", "").isEmpty();
        }
        check(toiletLog, "Toiletten: logsoort TOILET (telt mee als aantal), regels zonder namen, plekken of adressen");

        check(Statistiek.validRepo("renevanes/renes-tools-statistiek") && !Statistiek.validRepo("renevanes") && !Statistiek.validRepo("a/../b")
                && !Statistiek.validRepo("evil.com/x") && !Statistiek.validRepo("a/b?x=1") && !Statistiek.validRepo("a/b/c"), "repository: alleen eigenaar/naam");
        check(Statistiek.validToken("github_pat_11ABCDEFG0123456789_abcdefghijklmnopqrstuvwxyz") && !Statistiek.validToken("kort")
                && !Statistiek.validToken("ghp_abcdefghijklmnopqrstuvwxyz0123456789") && !Statistiek.validToken("github_pat_abc def ghi jkl mno pqr"),
                "sleutel: alleen een fine-grained sleutel");
        check(!Statistiek.validRepo("renevanes/.") && !Statistiek.validRepo("renevanes/..."), "repository: niet alleen punten");

        check(Statistiek.delivered(201, false) && Statistiek.delivered(200, true) && !Statistiek.delivered(422, false)
                && Statistiek.delivered(422, true) && !Statistiek.delivered(401, true) && !Statistiek.delivered(500, false),
                "aangekomen: 200/201; 422 alleen bij opnieuw versturen van hetzelfde rapport");
        check(Statistiek.path(0L, "a1b2c3d4").equals("statistiek/1970-01-01T000000Z-a1b2c3d4.json")
                && !Statistiek.path(1000L, "x").equals(Statistiek.path(2000L, "x")), "bestandsnaam: tot op de seconde, nooit dezelfde");
        JSONObject tags = new JSONObject().put("BACKUP", 3).put("PODCAST", 1).put("Jan de Vries", 2);
        JSONObject crashes = new JSONObject().put(k, 2);
        JSONObject r = Statistiek.report(tags, crashes, 0L, 7 * 86_400_000L, "1.118", 119, 105, 36, "Fabrikant Model", "a1b2c3d4", false);
        check(r.getJSONObject("logregels").optInt("BACKUP") == 3 && !r.getJSONObject("logregels").has("Jan de Vries"), "rapport: tellingen, geen vreemde namen");
        JSONArray v = r.getJSONArray("vastlopers");
        check(v.length() == 1 && v.getJSONObject(0).getString("plek").equals("PdfTools.copy:91") && v.getJSONObject(0).getInt("aantal") == 2, "rapport: vastlopers met plek en aantal");
        check(r.getString("van").equals("1970-01-01T00:00Z") && r.getInt("native") == 105 && r.getString("installatie").equals("a1b2c3d4"), "rapport: periode, versie, installatie");
        String all = r.toString();
        check(!all.contains("Jan") && !all.contains("0612") && !all.contains("feest") && !all.contains("storage"), "rapport: niets uit de foutteksten");
    }
}
