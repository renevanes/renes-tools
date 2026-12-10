package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Taken plannen gebeurt buiten de hoofdthread (App.plannen): plannen leest en ontleedt bestanden (Signalen, Pakketten,
 * Facturen, Toiletten) en liet de interface anders haperen. Taak Prestaties en stabiliteit, 03-12-2026.
 */
public class PlannenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] args) throws Exception {
        // 1. Op volgorde, en een fout houdt de volgende niet tegen
        final List<Integer> volgorde = Collections.synchronizedList(new ArrayList<>());
        final List<String> draad = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch klaar = new CountDownLatch(1);
        for (int i = 0; i < 20; i++) { final int n = i; App.plannen(() -> volgorde.add(n)); }
        App.plannen(() -> { throw new IllegalStateException("proef"); });
        App.plannen(() -> { draad.add(Thread.currentThread().getName()); klaar.countDown(); });
        check(klaar.await(10, TimeUnit.SECONDS), "na een fout gaat het volgende plannen gewoon door");
        boolean opVolgorde = volgorde.size() == 20;
        for (int i = 0; i < volgorde.size(); i++) opVolgorde &= volgorde.get(i) == i;
        check(opVolgorde, "plannen gebeurt op volgorde, één tegelijk (" + volgorde + ")");
        check(draad.size() == 1 && "plannen".equals(draad.get(0)) && !draad.get(0).equals(Thread.currentThread().getName()),
                "op een eigen draad, niet op de draad die vraagt (" + draad + ")");

        // 2. Geen enkele taak meer plannen via de hoofdthread (a.h.post / h.post met schedule)
        Pattern p = Pattern.compile("\\bh\\.post\\(\\s*\\(\\)\\s*->\\s*\\{?\\s*(?:try\\s*\\{\\s*)?(?:(\\w+Job)\\.)?schedule\\(");
        List<String> fout = new ArrayList<>();
        File[] files = new File("app/src/nl/rene/tools").listFiles((d, n) -> n.endsWith(".java"));
        check(files != null && files.length > 100, "broncode gevonden");
        if (files != null) for (File f : files) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String naam = f.getName().replace(".java", "");
            boolean isJob = naam.endsWith("Job");
            Matcher m = p.matcher(s);
            while (m.find()) {
                String job = m.group(1);
                if (job == null && !isJob) continue;
                if ((job != null ? job : naam).matches("SignalenJob|PakkettenJob|FacturenJob|ToilettenJob|AgendaSyncJob")) fout.add(naam);
            }
        }
        check(fout.isEmpty(), "Signalen, Pakketten, Facturen en Toiletten plannen via App.plannen, niet op de hoofdthread " + fout);

        // 2b. Een taak die in onStartJob zichzelf herplant en false teruggeeft, plant pas daarna (plannenNa)
        for (String f : new String[]{"ToilettenJob"}) {
            String s = new String(Files.readAllBytes(new File("app/src/nl/rene/tools/" + f + ".java").toPath()), StandardCharsets.UTF_8);
            check(!Pattern.compile("App\\.plannen\\([^;]*schedule\\(ctx\\)\\);\\s*return false").matcher(s).find()
                    && s.contains("App.plannenNa("), f + ": herplannen vóór return false gaat via plannenNa");
        }

        // 2c. FacturenJob kiest op een eigen draad: kijken wat aan de beurt is leest en ontsleutelt het dossier en wacht op
        //     Facturen.LOCK (dat ophalen of omzetten lang vasthoudt); op de hoofdthread kon dat Tools laten vastlopen (ANR)
        String fj = new String(Files.readAllBytes(new File("app/src/nl/rene/tools/FacturenJob.java").toPath()), StandardCharsets.UTF_8);
        int s0 = fj.indexOf("public boolean onStartJob("), s1 = s0 < 0 ? -1 : fj.indexOf("return true;", s0);
        String start = s0 < 0 || s1 < 0 ? "" : fj.substring(s0, s1);
        check(!start.isEmpty() && start.contains("new Thread(App.veilig(") && !start.contains("aanDeBeurt(") && !start.contains("FacturenKluis.")
                && !start.contains("FacturenIndeling.") && !start.contains("FacturenRun.begin"), "FacturenJob.onStartJob kiest op een eigen draad, niet op de hoofdthread");
        check(fj.contains("new Handler(Looper.getMainLooper()).post(") && fj.contains("FacturenRun.begin("), "FacturenJob: ophalen (WebView) begint op de hoofdthread");

        // 3. SignalenJob.schedule leest bronnen en items één keer
        String sj = new String(Files.readAllBytes(new File("app/src/nl/rene/tools/SignalenJob.java").toPath()), StandardCharsets.UTF_8);
        int i0 = sj.indexOf("static void schedule(Context c)");
        String body = i0 < 0 ? "" : sj.substring(i0);
        int n = 0; Matcher mi = Pattern.compile("Signalen\\.items\\(c\\)").matcher(body); while (mi.find()) n++;
        check(i0 >= 0 && n == 1, "SignalenJob.schedule leest items.json één keer (" + n + "×)");

        // 4. De ontvanger van wekkers, herstart en tijdzone doet zijn werk op een eigen draad (goAsync), niet op de hoofdthread
        String ar = new String(Files.readAllBytes(new File("app/src/nl/rene/tools/AlarmReceiver.java").toPath()), StandardCharsets.UTF_8);
        int r0 = ar.indexOf("public void onReceive("), r1 = ar.indexOf("static synchronized void rearmAll(");
        String ontvang = r0 < 0 || r1 < r0 ? "" : ar.substring(r0, r1);
        check(!ontvang.isEmpty() && !Pattern.compile("\\b(rearmAll|ThemaNacht\\.pas|Helderheid\\.pas)\\(c\\)").matcher(ontvang).find()
                && ontvang.contains("goAsync()") && ontvang.contains("opDraad(\"wekkers\""),
                "AlarmReceiver: wekkers, thema en helderheid opnieuw zetten via goAsync op een eigen draad");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.exit(0);
    }
}
