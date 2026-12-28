package nl.rene.tools;

import nl.rene.kern.Bijwerken;
import nl.rene.kern.Logboek;
import nl.rene.kern.Statistiek;

import nl.rene.kern.Updater;

import nl.rene.kern.Doorwerken;

import nl.rene.kern.Taal;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import nl.rene.kern.Kern;

/**
 * Applicatie: legt fouten vast in een foutlogboek (files/crash.log), ook als ze in een
 * achtergrondservice gebeuren, zodat ze gedeeld kunnen worden via Instellingen → Foutrapport.
 */
public class App extends Application {

    static final int MAX = 120_000;

    /** Geheim van deze installatie in eigen intents (snelkoppelingen, meldingen, installatie-status): andere apps kennen het niet. */
    static synchronized String token(android.content.Context c) {
        // Eigen bestand, buiten Android-backup en overzetten (zie data_rules.xml): het geheim hoort bij deze installatie
        android.content.SharedPreferences p = c.getSharedPreferences("intent_token", android.content.Context.MODE_PRIVATE);
        String t = p.getString("intentToken", null);
        if (t == null) {
            byte[] b = new byte[16]; new java.security.SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder(); for (byte x : b) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
            t = sb.toString(); p.edit().putString("intentToken", t).apply();
        }
        return t;
    }

    static boolean tokenOk(android.content.Context c, android.content.Intent i) {
        String t = i == null ? null : i.getStringExtra("tok");
        return t != null && java.security.MessageDigest.isEqual(t.getBytes(), token(c).getBytes());
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Kern.logboek(App::log); Kern.draden(App::veilig); Updater.app(updateGegevens()); Kern.omgeving(new KernOmgeving()); // de kern (nl.rene.kern) logt via het logboek van Tools
        Taal.kanalen = NotifCenter.KINDS;
        String proces = procesNaam();
        if (proces.endsWith(":herstart")) return; // het korte herstart-proces na terugzetten: verder niets
        if (proces.endsWith(VeiligOpenenActivity.PROCES)) { VeiligOpenenActivity.procesStart(this); return; } // het afgeschermde venster van Veilig openen: verder niets
        // Bijwerken (kern): de uitkomst naar de app zoals hij nu draait; geen recht om te installeren = de instellingen
        Bijwerken.melder(MainActivity::updateStatus);
        Bijwerken.rechtVragen(() -> { MainActivity m = MainActivity.live; if (m != null) m.openInstallSettings(); });
        EmbedVoorApps.aanbieden(); // het zoekmodel voor de andere apps (alleen het hoofdproces heeft de provider)
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        final Context c = getApplicationContext();
        logCtx = c;
        Doorwerken.init(c, DoorwerkDienst.class, DoorwerkDienst::klaar);
        Logboek.bijStart(c); // bijv. een vastloper vlak voor het stoppen: alsnog versturen
        try { KluisTekst.ruimWerk(c); } catch (Throwable e) { /* cache; ook als alleen een dienst het proces start */ }
        BetalenBridge.ruimWerk(c); // een rekening die net gelezen werd toen de app stopte
        try { Bonnetjes.ruimOp(c); } catch (Throwable e) { /* cache: geïmporteerde bonnetjes die nog niet bewaard waren */ }
        try { ReisVerzoek.ruimOp(c); } catch (Throwable e) { /* cache: tijdelijke kopie van een reisverzoek */ }
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                Statistiek.crash(c, e); // alleen soort fout en plek in de eigen code
                log(c, "CRASH", "thread " + t.getName() + "\n" + sw);
                c.getSharedPreferences("crash", MODE_PRIVATE).edit().putBoolean("new", true).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
            else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10); }
        });
        if (unlocked(c)) { try { IdCopy.cleanStale(c); } catch (Throwable ignored) { } }
        Afsluiting.begin(c); // vanaf nu weet Android wat Tools deed als het proces stopt
        registerActivityLifecycleCallbacks(new Visible(c));
        // Het opstartscherm van Android in de kleur van het thema van de app (ook 's avonds vanzelf donker): zie ThemaNacht
        if (unlocked(c)) new Thread(App.veilig(() -> { ThemaNacht.pas(c); Helderheid.pas(c); }), "thema-nacht").start();
        // Werkbestanden met ingesproken tekst van een vorige keer (app gestopt tijdens inspreken of uitschrijven): weg
        new Thread(() -> { try { VoiceNote.cleanTemp(c, -1, true); } catch (Throwable ignored) { } }, "spraak-opruimen").start();
        // Audio of video uit een zip of bijlage van de Documentlezer (de app stopte tijdens het afspelen): weg
        new Thread(App.veilig(() -> DocLezerBridge.opruimen(c)), "doclezer-opruimen").start();
        // Een terugzetten dat halverwege stopte (app omgevallen): eerst afmaken of terugdraaien, vóór iets anders de gegevens leest
        if (unlocked(c)) { try { AppBackup.recover(c); } catch (Throwable ignored) { } }
        if (unlocked(c)) PlayPolicy.sanitizePreferences(c);
        // Geheimen die nog leesbaar in de instellingen staan (WhatsApp-sleutel, AudD-sleutel): versleutelen, pas na recover
        if (unlocked(c)) new Thread(App.veilig(() -> Secure.verzegelOud(c)), "geheimen").start();
        // Eén keer: oude kopieën van podcasttitels met &amp;eacute; e.d. netjes maken (PodcastTekens), pas na recover
        if (unlocked(c)) new Thread(App.veilig(() -> PodcastTekens.herstel(c)), "podcast-tekens").start();
        // Waarom stopte de app de vorige keer (niet meer reageren, vastgelopen buiten Java, door Android opgeruimd)? In het logboek
        if (unlocked(c)) new Thread(App.veilig(() -> Afsluiting.meld(c)), "afsluiting").start();
        // Eén keer: afleveringen die al binnen de drempel voor beluisterd open stonden (PodcastAf)
        if (unlocked(c)) new Thread(App.veilig(() -> PodcastAf.eenmalig(c)), "podcast-drempel").start();
        // Na geforceerd stoppen zijn alle wekkers weg: bij de eerstvolgende start terugzetten
        new Thread(App.veilig(() -> AlarmReceiver.ensureArmed(c)), "rearm").start();
        // Ontsleuteld Slaappraat-geluid van een afgebroken terugzetten niet in de cache laten staan
        new Thread(() -> { try { AiSleepBackup.clearStage(c); } catch (Throwable ignored) { } }, "restore-stage").start();
        // De backup-map eenmalig opruimen na een update met een nieuwe indeling (dubbele mappen en bestanden)
        if (unlocked(c)) { try { BackupMap.startOnce(c); } catch (Throwable ignored) { } }
    }

    /** De naam van dit proces (":herstart" voor HerstartActivity, ":veilig" voor Veilig openen), of "". */
    static String procesNaam() {
        String n = null;
        try {
            n = Application.getProcessName();
        } catch (Throwable ignored) { }
        return n == null ? "" : n.replace("\0", "");
    }

    /** Staat er een scherm van de app in beeld? (Dan is de zwevende speler niet nodig.) */
    static final class Visible implements ActivityLifecycleCallbacks {
        private final Context c;
        private int started;
        Visible(Context c) { this.c = c; }
        @Override public void onActivityStarted(android.app.Activity a) { if (++started == 1) { Afsluiting.inBeeld(true); FloatPlayer.setAppVisible(c, true); } }
        @Override public void onActivityStopped(android.app.Activity a) { if (started > 0 && --started == 0) { Afsluiting.inBeeld(false); FloatPlayer.setAppVisible(c, false); } }
        @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
        @Override public void onActivityResumed(android.app.Activity a) { }
        @Override public void onActivityPaused(android.app.Activity a) { }
        @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
        @Override public void onActivityDestroyed(android.app.Activity a) { }
    }

    /** Is de telefoon na het opstarten al een keer ontgrendeld? (Daarvoor zijn de gewone instellingen onleesbaar.) */
    static boolean unlocked(Context c) {
        android.os.UserManager um = (android.os.UserManager) c.getSystemService(Context.USER_SERVICE);
        return um == null || um.isUserUnlocked();
    }

    /** Voor {@link #veilig}: het logboek heeft een Context nodig, de draad zelf vaak niet. */
    private static volatile Context logCtx;

    /** Wat de Updater (kern) over Tools moet weten: versie, waar de updates staan, en waar de uitkomst van een installatie heen gaat. */
    static Updater.AppGegevens updateGegevens() {
        return new Updater.AppGegevens(Version.CODE, Version.NAME, Version.NATIVE_LEVEL, "renevanes/renes-tools", Version.UPDATE_BASE,
                "Renes-Tools", "renes-tools", MainActivity.class, MainActivity.ACTION_INSTALL_STATUS, App::token);
    }

    /**
     * Werk voor een achtergronddraad ({@code new Thread(App.veilig(() -> …), "naam")}): een fout erin laat niet de
     * hele app stoppen (zie de foutafhandeling in onCreate), maar komt als soort DRAAD in het foutlogboek.
     * AGENTS.md: achtergrondthreads vangen Throwable; DraadVeiligTest bewaakt dat.
     */
    static Runnable veilig(Runnable r) { return veilig(r, null); }

    /**
     * Taken plannen buiten de hoofdthread: plannen leest en ontleedt bestanden (Signalen, Pakketten), en dat liet de
     * interface haperen als het op de hoofdthread gebeurde. Eén draad, op volgorde, zodat twee keer plannen niet door
     * elkaar loopt; een fout komt als DRAAD in het foutlogboek en houdt de volgende niet tegen.
     */
    private static final java.util.concurrent.ExecutorService PLANNEN = java.util.concurrent.Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(App.veilig(r), "plannen"); t.setDaemon(true); return t; });
    static void plannen(Runnable r) { PLANNEN.execute(veilig(r)); }
    /**
     * Zoals {@link #plannen}, maar pas nadat de hoofdthread klaar is met wat hij nu doet: voor een taak die in onStartJob
     * zichzelf herplant en dan false teruggeeft (een taak herplannen terwijl hij nog loopt, stopt hem).
     */
    static void plannenNa(Runnable r) { new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> plannen(r)); }

    /** Zoals {@link #veilig(Runnable)}; na een fout draait naFout (bijv. de interface laten weten dat het mislukte). */
    static Runnable veilig(Runnable r, Runnable naFout) {
        return () -> {
            try { r.run(); }
            catch (Throwable e) {
                draadFout(Thread.currentThread().getName(), e);
                if (naFout != null) try { naFout.run(); } catch (Throwable ignored) { }
            }
        };
    }

    /**
     * Een gevangen fout op een draad: in het foutlogboek (soort DRAAD) en in Statistiek als soort fout en plek in de
     * eigen code (Statistiek.crash, zoals een vastloper), zodat Onderhoud hem blijft zien. Geen vraag "De app is
     * vastgelopen" bij de volgende start (vlag crash/new): de app liep niet vast.
     */
    static void draadFout(String draad, Throwable e) {
        try {
            Context c = logCtx;
            if (c == null) return;
            Statistiek.crash(c, e);
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            log(c, "DRAAD", "thread " + draad + "\n" + sw);
        } catch (Throwable ignored) { }
    }

    static File file(Context c) { return new File(c.getFilesDir(), "crash.log"); }

    /** Voegt een regel toe aan het foutlogboek (bewaart de laatste ~120 kB). */
    static synchronized boolean log(Context c, String kind, String text) {
        boolean gelukt = false;
        try {
            File f = file(c);
            if (f.length() > MAX) {
                String old = TekstBestand.lees(f, false);
                String keep = old.substring(old.length() - MAX / 2);
                int cut = keep.indexOf("\n\n");
                TekstBestand.schrijf(f, cut >= 0 ? keep.substring(cut + 2) : keep, false); // op een hele melding beginnen
            }
            String head = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                    + " [" + kind + "] v" + Version.NAME + " (" + Version.CODE + ")\n";
            try (FileOutputStream o = new FileOutputStream(f, true)) {
                o.write((head + text.trim() + "\n\n").getBytes(StandardCharsets.UTF_8));
            }
            gelukt = true;
        } catch (Throwable ignored) { }
        Statistiek.count(c, kind); // alleen tellen per soort regel, nooit de tekst
        Logboek.plan(c, kind, text); // als Rene het logboek laat meesturen: over een paar minuten (opgeschoond) naar zijn privé repository
        return gelukt;
    }

    private static final java.util.Set<String> GEMIST = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /**
     * Iets bewaren of plannen lukte niet en de app gaat gewoon door: één regel per soort (tot de app opnieuw start), zodat
     * het niet ongemerkt blijft. wat = vaste woorden; van de fout alleen de soort (een melding kan een pad of naam bevatten).
     */
    static void misLog(Context c, String kind, String wat, Throwable e) {
        String m = String.valueOf(e.getMessage()), waarom = m.contains("ENOSPC") ? "geen ruimte" : e.getClass().getSimpleName();
        String regel = kind + "/" + wat + "/" + waarom;
        // Ook het logboek kan niet te schrijven zijn (opslag vol): dan de volgende keer opnieuw
        if (GEMIST.add(regel) && !log(c, kind, wat + " lukt niet: " + waarom)) GEMIST.remove(regel);
    }

    /** Het rapport om te delen: toestel, versie en het logboek. */
    static String report(Context c) {
        String log;
        try { log = file(c).isFile() ? TekstBestand.lees(file(c), false) : ""; } catch (Exception e) { log = ""; }
        if (log.length() > 60_000) log = "…(oudere meldingen weggelaten)\n" + log.substring(log.length() - 60_000);
        return "Foutrapport Tools\n"
                + "Versie: " + Version.NAME + " (" + Version.CODE + "), onderdeel " + Version.NATIVE_LEVEL + "\n"
                + "Toestel: " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Processor: " + java.util.Arrays.toString(Build.SUPPORTED_ABIS) + "\n\n"
                + selfTest(c)
                + (log.isEmpty() ? "Geen fouten vastgelegd.\n" : log);
    }

    /** Uitkomst van de laatste zelftest, voor in het rapport. */
    static String selfTest(Context c) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(c.getSharedPreferences("selftest", MODE_PRIVATE).getString("last", "{}"));
            org.json.JSONArray a = o.optJSONArray("items");
            if (a == null) return "";
            StringBuilder b = new StringBuilder("Zelftest " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(o.optLong("t"))) + ":\n");
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject x = a.getJSONObject(i);
                b.append("  [").append(x.optString("status")).append("] ").append(x.optString("name")).append(": ").append(x.optString("detail")).append('\n');
            }
            return b.append('\n').toString();
        } catch (Exception e) { return ""; }
    }

    static int count(Context c) {
        try {
            if (!file(c).isFile()) return 0;
            String s = TekstBestand.lees(file(c), false);
            int n = 0, i = 0;
            while ((i = s.indexOf("[CRASH] v", i)) >= 0) { n++; i += 9; }
            return n;
        } catch (Exception e) { return 0; }
    }
}
