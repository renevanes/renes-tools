package nl.rene.tools;

import nl.rene.kern.BeeldControle;
import nl.rene.kern.Diagnose;
import nl.rene.kern.Weergave;
import nl.rene.kern.WeergaveBewaking;

import nl.rene.kern.Lock;

import nl.rene.kern.Bijwerken;
import nl.rene.kern.Updater;
import nl.rene.kern.WebStart;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Voortgang;

import nl.rene.kern.Taal;

import nl.rene.kern.Opstart;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity implements Voortgang.Uit {

    static final String ACTION_INSTALL_STATUS = "nl.rene.tools.INSTALL_STATUS";
    private static final int REQ_PERMS = 11;
    private static final int REQ_CONTACT = 12;
    private static final int REQ_TREE = 13;
    static final int REQ_CONTACTS = 15;
    static final int REQ_LOCATION = 16;
    static final int REQ_SMS = 17;
    static final int REQ_CALLS = 18;
    static final int REQ_CONTACTS_RW = 19;
    static final int REQ_TR = 20;
    static final int REQ_NOTIF = 41;
    static final int REQ_HERSTEL_TREE = 44;
    static final int REQ_RECTREE = 21;
    static final int REQ_MIC = 22;
    static final int REQ_SETTINGS = 23;
    static final int REQ_IMPORT = 24;
    static final int REQ_HOME = 25;
    static final int REQ_AUTO = 26;
    static final int REQ_KLUIS = 27;
    static final int REQ_FACT_TREE = 46;
    static final int REQ_GOOGLE_ACC = 49;
    static final int REQ_FACT_PDF = 50;
    /** Bij "Factuur toevoegen": voor welke leverancier (id of eigen naam). */
    String factLevId = "", factLevNaam = "";

    /** Een PDF kiezen om zelf aan het dossier van Facturen toe te voegen. */
    void kiesFactuurPdf(String levId, String levNaam) {
        factLevId = levId == null ? "" : levId; factLevNaam = levNaam == null ? "" : levNaam;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf");
        try { startActivityForResult(i, REQ_FACT_PDF); }
        catch (ActivityNotFoundException e) { js("onFacturenToegevoegd", "{\"error\":\"Bestanden kiezen lukt niet op deze telefoon\"}"); }
    }
    /** Welke rechten (gmail, drive, gmailsend, gmailconcept) bij het kiezen van het Google-account op de telefoon. */
    String googleRechten = "";

    /** Google koppelen met een account op de telefoon: eerst kiezen, dan vraagt Android toestemming. */
    void kiesGoogleAccount(String rechten) {
        googleRechten = rechten;
        Facturen.prefs(this).edit().putString("gdRechtenKeuze", rechten).apply(); // ook als Android de app intussen stopt
        try { startActivityForResult(FacturenGoogleToestel.kiesIntent(), REQ_GOOGLE_ACC); }
        catch (Exception e) { js("onFacturenDrive", "{\"error\":\"Accounts kiezen lukt niet op deze telefoon\"}"); }
    }
    static final int REQ_PDF_IMG = 28, REQ_PDF_FILE = 29, REQ_PDF_SAVE = 30, REQ_PDF_DOC = 31, REQ_PDF_VIEW = 32;
    static final int REQ_ID_COPY = 65;
    static final int REQ_CMP = 74, REQ_KLUIS_SAVE = 75;
    /** OPML (abonnementen van Podcasts, bronnen van Nieuws): bestand kiezen om te lezen of een plek om te bewaren. */
    static final int REQ_OPML_OPEN = 76, REQ_OPML_SAVE = 77, REQ_CHECKIN_SAVE = 78;
    byte[] checkinKlaar;
    int checkinAantal;
    String opmlSoort;
    byte[] opmlKlaar;
    /** Podcasts: de feeds uit een gelezen OPML-bestand, tot Rene na het aantal zegt of ze erbij moeten (opmlToevoegen). Alleen in het geheugen. */
    java.util.List<Opml.Regel> opmlRegels;
    /** Opslaan als… vanuit de kluis: welk document en welke versie (0 = huidige) wachten op de gekozen plek. */
    volatile String kluisSaveId = "";
    volatile int kluisSaveVersion;
    /** Documenten vergelijken: de twee gekozen documenten (cache, weg bij sluiten) en voor welke kant de kiezer open staat. */
    volatile PdfCompare cmp = new PdfCompare();
    volatile int cmpPickSlot;
    static final int REQ_SIG_IMG = 33;
    volatile IdCopy idCopy = new IdCopy();
    volatile IdCopy idPickStore;
    /** Kaartfoto's uit Stamgegevens voor ID-kopie afschermen: alleen in het geheugen, hooguit een minuut (zie masterIdCopySource). */
    private java.util.List<byte[]> idMaster;
    private long idMasterUntil;
    private final Runnable idMasterExpiry = this::idMasterClear;
    synchronized void idMasterTake(java.util.List<byte[]> images) {
        idMasterClear(); idMaster = images; idMasterUntil = android.os.SystemClock.elapsedRealtime() + 60_000L;
        h.removeCallbacks(idMasterExpiry); h.postDelayed(idMasterExpiry, 61_000L); // ook zonder ophalen na een minuut gewist
    }
    synchronized java.util.List<byte[]> idMasterPop() {
        java.util.List<byte[]> r = android.os.SystemClock.elapsedRealtime() < idMasterUntil ? idMaster : null;
        if (r == null) idMasterClear(); else idMaster = null;
        return r;
    }
    synchronized void idMasterClear() { if (idMaster != null) for (byte[] b : idMaster) java.util.Arrays.fill(b, (byte) 0); idMaster = null; }
    volatile String idSession = "", idPickSession = "";
    final java.util.concurrent.atomic.AtomicLong idSecurityGeneration = new java.util.concurrent.atomic.AtomicLong();
    volatile boolean idScreen;
    final java.util.concurrent.ConcurrentHashMap<String,String> masterGrants=new java.util.concurrent.ConcurrentHashMap<>();
    final MasterSession masterSession=new MasterSession();
    final PdfFormAi pdfFormAi=new PdfFormAi(this);
    final MasterPhotos masterPhotos=new MasterPhotos(this);
    final java.util.concurrent.atomic.AtomicLong masterAuthSerial=new java.util.concurrent.atomic.AtomicLong(),masterSecurityGeneration=new java.util.concurrent.atomic.AtomicLong();
    volatile boolean masterForeground,masterAuthPending,masterWanted,masterScreen,masterCover,masterFormBound,masterIdBound;
    volatile String masterView="";
    /**
     * Kaartfoto kiezen uit Stamgegevens: de kiezer gaat even over de app heen. Tot dit moment (elapsedRealtime, hooguit
     * 2 minuten) blijft de ontgrendeling staan, net als bij bestanden kiezen in Bankzaken. Komt de keuze op tijd terug, dan
     * gaat het zonder opnieuw ontgrendelen verder; kom je op een andere manier terug in de app, dan gaat hij alsnog op slot.
     * Tijdens het kiezen weigert de brug alles (masterForeground is dan false).
     */
    volatile long masterPickUntil;volatile boolean masterPickReturned;
    /** Wat er gekozen wordt: "photo" (kaartfoto), "contact" (contact koppelen), "perm" (toegang tot Contacten vragen) of "sig" (handtekening uit een foto). */
    volatile String masterPickKind="";
    final MasterContacts.Pick masterContacts=new MasterContacts.Pick(this);
    static final long MASTER_PICK_MS=120_000L;
    boolean masterPicking(){return masterPickUntil!=0&&android.os.SystemClock.elapsedRealtime()<=masterPickUntil&&masterSession.isOpen();}
    /** De 2 minuten zijn om terwijl de app nog uit beeld is (kiezer open gelaten, andere app, scherm uit): nu op slot. */
    void masterPickExpired(){if(!isDestroyed()&&masterPickUntil!=0&&!masterForeground&&!masterPicking()){masterPickUntil=0;masterPickReturned=false;suspendMaster(false);}}
    private Runnable masterAfterAuth;
    void afterMasterAuth(Runnable task){long due=android.os.SystemClock.elapsedRealtime()+5000;masterAfterAuth=()->{if(android.os.SystemClock.elapsedRealtime()>due)masterAuthSerial.incrementAndGet();task.run();};if(masterForeground)h.post(this::runMasterAfterAuth);}
    void runMasterAfterAuth(){Runnable task=masterAfterAuth;masterAfterAuth=null;if(task!=null)task.run();}
    private final Runnable masterExpiry=()->{if(masterSession.isOpen())scheduleMasterExpiry();else suspendMaster(false);};

    volatile String pdfSaveName = null;
    volatile String importKind = null;
    String pendingShare = null;
    volatile Uri pendingArchive = null;
    private static final String BASE_URL = "https://app.renes-tools.local/";
    /** De app staat op het scherm (dan mag een voorgronddienst met locatie altijd starten). */
    static volatile boolean visible;

    WebView web;
    /** De pagina heeft zichzelf getekend (met app-slot: het slotscherm staat er al). Tot dan blijft de WebView verborgen. */
    boolean uiReady = false;
    private View cover;
    private long coverSeq = 0;
    /** De app zoals hij nu draait (voor meldingen van buitenaf, bijv. de widget). */
    static volatile MainActivity live;
    /** Het venster dat het laatst in beeld kwam (ook een losse app): voor de uitkomst van een update als live er niet is. */
    private static volatile java.lang.ref.WeakReference<MainActivity> laatst = new java.lang.ref.WeakReference<>(null);
    /** Alle open vensters van de app: de gewone app en losse apps (SoloActivity). */
    static final java.util.Set<MainActivity> ALL = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<MainActivity, Boolean>());
    /** Losse app: welke tool (anders null). Dan geen app-slot en alleen de schermen van die tool. */
    String solo;
    /** Documentlezer geopend via "Openen met" van een andere app (DocOpenActivity): als losse app, ook als Rene die losse
     *  app niet aanzette (wens van Rene, 19-12-2026: niet eerst de rest van Tools of Wat is er nieuw). Alleen Tools zelf
     *  kan dit zetten: SoloActivity is niet geëxporteerd. */
    boolean soloExtern;
    /** Losse kluis: met welke ontgrendeling (Kluis.gen) dit venster de kluis zelf opende; -1 = nog niet. */
    volatile int kluisGen = -1;
    volatile long bankGen = -1;
    final Bank.Unlock bankAuth = new Bank.Unlock();

    /** Bankzaken staat in beeld (schermbeveiliging aan) / de gekozen afschriften na inlezen verwijderen. */
    volatile boolean bankScreen = false, bankWis = false;
    /** Een tool met extra ontgrendelen staat in beeld (ToolSlot). */
    volatile boolean toolScreen = false;
    /**
     * Extra ontgrendelen: net ontgrendeld op het slotscherm (welke tool, en wanneer: elapsedRealtime). Kluis, Bankzaken en
     * Stamgegevens openen daarmee één keer zonder vraag van zichzelf; de sleutels van Bankzaken en Stamgegevens werken
     * dan ook (dezelfde ontgrendeling). Weg na een minuut en zodra de app uit beeld gaat.
     */
    private final Object slotNetLock = new Object();
    private String slotNet = "";
    private long slotNetOp;
    private Runnable slotAntwoord;
    static final long SLOT_NET_MS = 60_000L;
    /**
     * Diagnose (Foutrapport en statistieken): het stuk van een tool met extra ontgrendelen dat Rene net op het slotscherm
     * vrijgaf (Diagnose.dicht). Weg zodra de app uit beeld gaat.
     */
    volatile String diagVrij = "";
    void toolSlotNet(String tool) { synchronized (slotNetLock) { slotNet = tool; slotNetOp = android.os.SystemClock.elapsedRealtime(); } }
    /** Het moment van die ontgrendeling als hij voor deze tool was (één keer te gebruiken), anders -1. */
    long toolSlotNeem(String tool) {
        synchronized (slotNetLock) {
            long op = slotNetOp, nu = android.os.SystemClock.elapsedRealtime();
            if (tool == null || !tool.equals(slotNet) || nu < op || nu - op > SLOT_NET_MS) return -1;
            slotNet = "";
            return op;
        }
    }
    /** Het antwoord van het slotscherm pas als de app weer vooraan staat: dan kan de tool er meteen mee openen. */
    void toolSlotNa(Runnable r) { if (masterForeground) h.post(r); else synchronized (slotNetLock) { slotAntwoord = r; } }
    private void toolSlotVergeet() { synchronized (slotNetLock) { slotNet = ""; slotAntwoord = null; } }
    private void runToolSlotNa() { Runnable r; synchronized (slotNetLock) { r = slotAntwoord; slotAntwoord = null; } if (r != null) r.run(); }
    /** Extra ontgrendelen: de app opende zelf een scherm (kiezer, PDF-viewer); weg = tijdstip van uit beeld gaan. */
    private boolean eigenScherm, wegIntern, slotCover;
    private long wegOp;
    boolean isSoloKluis() { return isSolo() && "kluis".equals(solo); }
    /** Losse app (zonder app-slot): de kluis telt alleen als open als dit venster hem zelf met vingerafdruk opende. */
    boolean kluisMine() { return !isSolo() || kluisGen == Kluis.gen; }
    /** De kluis is open én mag door dit venster gebruikt worden. */
    boolean kluisOk() { return Kluis.isOpen() && kluisMine(); }
    /** Een losse bank-app kan niet meeliften op de ontgrendeling van een ander venster. */
    boolean bankOk() { return (!isSolo() || "bank".equals(solo)) && Bank.session(bankGen); }

    final String speechOwner=java.util.UUID.randomUUID().toString();
    boolean isSolo() { return this instanceof SoloActivity; }
    /** Documentlezer: staat er nog een ander venster (de app of de losse app Documentlezer) dat hetzelfde document kan tonen?
     *  Dan niet wissen (ook niet als dit venster pas laat dicht gaat terwijl er al een nieuw bestand open is). */
    private boolean andereLezer() {
        synchronized (ALL) {
            for (MainActivity x : ALL) if (x != this && !x.isFinishing() && (!x.isSolo() || "doclezer".equals(x.solo))) return true;
        }
        return false;
    }

    /** Losse app die intussen is uitgezet: naar de gewone app (met app-slot) en dit venster sluiten. */
    boolean soloRevoked() {
        if (!isSolo() || soloExtern || (Solo.allowed(this, solo) && !ToolSlot.losGeweigerd(solo, Lock.active(this), Lock.deviceSecure(this)))) return false;
        Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Solo.known(solo)) i.putExtra("open", solo);
        try { startActivity(i); } catch (Exception ignored) { }
        finishAndRemoveTask();
        return true;
    }

    /**
     * Losse app van een tool met een eigen venster (ModuleHaak.losVenster): dat venster openen en dit meteen sluiten. Zo is
     * er nooit een scherm van Tools te zien, ook niet onder dat venster of nadat het dicht is (wens van Rene, 27-12-2026).
     */
    boolean losVenster() {
        if (!isSolo() || soloExtern) return false;
        if (isFinishing()) return true; // al geopend (twee keer getikt)
        for (ModuleHaak m : ModuleHaak.alle()) {
            boolean open;
            try { open = m.losVenster(this, solo); }
            catch (Throwable e) { App.log(this, "START", "losse app met eigen venster: " + e.getClass().getSimpleName()); open = false; }
            if (!open) continue;
            coverOn();
            finish();
            overridePendingTransition(0, 0);
            return true;
        }
        return false;
    }

    /** Losse apps van deze tool sluiten (uitgezet in Instellingen). */
    static void closeSolo(String tool) {
        MainActivity[] list;
        synchronized (ALL) { list = ALL.toArray(new MainActivity[0]); }
        for (MainActivity m : list) if (m != null && m.isSolo() && !m.soloExtern && tool.equals(m.solo)) m.h.post(m::finishAndRemoveTask);
    }

    /** JavaScript in elk open venster uitvoeren (gewone app en losse apps). */
    static void jsAll(String fn, String arg) {
        MainActivity[] list;
        synchronized (ALL) { list = ALL.toArray(new MainActivity[0]); }
        for (MainActivity m : list) if (m != null) m.js(fn, arg);
    }
    /** VPN: welke tunnel aan moet na de toestemming van Android; mag de pagina nu de camera (QR-code scannen)? */
    String vpnPending;
    volatile boolean camAllowed;

    /** Inhoud afdekken (app gaat uit beeld of start nog). */
    void coverOn() { if (cover != null) { coverSeq++; cover.setVisibility(View.VISIBLE); } }

    /**
     * Afdekking weg: eerst (als het moet) het slotscherm tonen, en pas als de WebView dat echt getekend heeft
     * de laag weghalen. Zo is er nooit een flits van de inhoud. Vangnet: na 1,5 s in elk geval weg.
     */
    void coverOff(boolean lock) { coverOff(lock, false); }
    /** wachten: geen app-slot, maar wel eerst laten tekenen (een tool met extra ontgrendelen ging net op slot, of een losse app start). */
    void coverOff(boolean lock, boolean wachten) {
        if (cover == null || web == null || masterCover) return;
        final long seq = ++coverSeq;
        Runnable off = () -> { if (seq == coverSeq && cover != null && !masterCover) afdekWeg(); };
        if (!lock && !wachten) { afdekWeg(); return; }
        web.evaluateJavascript(lock ? "window.onLock&&window.onLock();true" : "true", v -> {
            if (web == null) return;
            try { web.postVisualStateCallback(seq, new Drawn(off)); } catch (Throwable t) { off.run(); }
        });
        h.postDelayed(off, 1500);
    }

    /** De laag weg. Het pictogram van een losse app blijft tot dit moment staan; daarna is het weer een gewone afdeklaag. */
    private void afdekWeg() {
        cover.setVisibility(View.GONE);
        if (soloIcoon != null && uiReady) { soloIcoon = null; coverKleur(Thema.bg(this)); }
    }

    static final class Drawn extends WebView.VisualStateCallback {
        private final Runnable r;
        Drawn(Runnable r) { this.r = r; }
        @Override public void onComplete(long id) { r.run(); }
    }
    private View topBar, bottomBar;
    final Handler h = new Handler(Looper.getMainLooper());
    String pendingOpen = null;

    @Override
    protected void onCreate(Bundle b) {
        opstart = Opstart.nu();
        final long voorAf = Math.max(0, android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()); // proces en App.onCreate
        final boolean eersteScherm; synchronized (ALL) { eersteScherm = ALL.isEmpty(); } // proces= alleen bij een koude start
        super.onCreate(b);
        // Meteen in de kleur van het gekozen thema (ook automatisch 's avonds donker): geen witte flits bij het opstarten
        final int bg0 = Thema.bg(this);
        final String bgHex = Thema.hex(bg0);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg0));
        if (!isSolo() && b == null && !andereLezer()) DocLezerBridge.naAfsluiten(this, null, getIntent() == null ? null : getIntent().getStringExtra("open")); // Documentlezer: niets van een vorige keer
        if (isSolo()) {
            String t = getIntent() == null ? null : getIntent().getStringExtra("solo");
            soloExtern = Solo.extern(getIntent());
            // Weer geopend uit recente apps (niet net via Openen met): geen document van een eerdere keer tonen
            if (soloExtern && b == null && DocLezerBridge.wacht == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0)
                DocLezerBridge.naAfsluiten(this, t, null);
            if (!soloExtern && !Solo.allowed(this, t)) {
                // Uitgezet (of onbekend): gewoon de app openen, met app-slot, bij die tool
                Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (Solo.known(t)) i.putExtra("open", t);
                try { startActivity(i); } catch (Exception ignored) { }
                finish();
                return;
            }
            solo = t;
            if (losVenster()) return; // de Wachtwoordkluis en de Authenticator: meteen hun eigen venster
            if (b == null && !andereLezer()) DocLezerBridge.naAfsluiten(this, t, getIntent().getStringExtra("open")); // Documentlezer: niets van een vorige keer
            if ("kluis".equals(t)) Kluis.close(this); // de kluis opnieuw laten openen met vingerafdruk, ook als hij in de app nog open stond
            // Bij het opstarten het pictogram van deze tool (niet dat van Tools): op de afdeklaag tot de tool getekend is
            soloIcoon = Solo.inRecent(this, getIntent());
            // Het opstartscherm van Android (zonder pictogram) meteen weg zodra er getekend is, zonder uitfaden:
            // anders ligt het nog over de afdeklaag met het pictogram van de tool en zie je alleen een leeg scherm
            try { getSplashScreen().setOnExitAnimationListener(v -> { try { v.remove(); } catch (Throwable ignored) { } }); }
            catch (Throwable ignored) { }
        } else live = this;
        synchronized (ALL) { ALL.add(this); }
        // Een terugzetten dat halverwege stopte (ook als de app vóór het ontgrendelen startte): eerst afmaken of terugdraaien
        if (!isSolo() || "backup".equals(solo)) AppBackup.recoverIfNeeded(getApplicationContext());
        // De interface (±3,5 MB) alvast lezen en controleren terwijl hieronder de WebView gemaakt wordt (Prestaties)
        htmlVooraf = new java.util.concurrent.FutureTask<>(() -> leesInterface());
        new Thread(App.veilig(htmlVooraf), "interface-lezen").start();
        IdCopy.cleanStale(getApplicationContext());
        PdfCompare.cleanStale(getApplicationContext());
        Kluis.cleanTmp(getApplicationContext());
        FacturenKluis.ruimWerkOp(getApplicationContext()); // werkkopieën van facturen van een afgebroken keer
        { Context app = getApplicationContext(); new Thread(App.veilig(() -> VeiligOpenenActivity.ruimOp(app)), "veilig-opruimen").start(); }
        { Context app = getApplicationContext(); new Thread(() -> { try { PdfTools.opruimKluisIn(app); } catch (Throwable ignored) { } }, "pdf-kluis-oud").start(); }
        PlayPolicy.sanitizePreferences(getApplicationContext());
        opstart.stap("opruimen");
        if (!Updater.viaPlay(this)) {
            RedialService.createChannel(this);
            WaBackupService.createChannel(this);
            // Taken en meldingskanalen nalopen (elk een paar vragen aan Android): op een eigen draad, de hoofdthread tekent nu het scherm
            final Context appT = getApplicationContext();
            new Thread(App.veilig(() -> startTaken(appT)), "start-taken").start();
            // Automatiseringen: plekken opnieuw instellen als Android ze kwijt kan zijn (bijv. na geforceerd stoppen op Oppo)
            if (System.currentTimeMillis() - Auto.prefs(this).getLong("armedAt", 0) > 6 * 3600_000L) Auto.armPlaces(this, true);
        }
        PodcastDownloads.warm(this);
        final Context appCtx = getApplicationContext();
        Podcasts.IO.execute(() -> { try { PodcastDownloadJob.schedule(appCtx); } catch (Throwable e) { App.misLog(appCtx, "PODCAST", "downloads plannen", e); } }); // leest de downloadlijst: niet op de hoofdthread
        // Net teruggezet na een herinstallatie: alles opnieuw inplannen en de modellen weer downloaden
        if (!isSolo() && !Updater.viaPlay(this)) {
            final Context app = getApplicationContext();
            new Thread(() -> { try { Herstel.afterRestart(app); Herstel.resumeModels(app); } catch (Throwable t) { App.log(app, "HERSTEL", "na start: " + t); } }, "herstel-start").start();
        }
        opstart.stap("taken");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        topBar = new View(this);
        bottomBar = new View(this);
        web = new PrivWeb(this);
        opstart.stap("webview");
        root.addView(topBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        // De WebView met daarover een dichte laag: met app-slot blijft die liggen tot het slotscherm echt getekend is.
        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        holder.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        cover = new View(this);
        coverKleur(bg0);
        cover.setClickable(true); // aanrakingen niet doorlaten naar de inhoud eronder
        cover.setVisibility(View.GONE);
        holder.addView(cover, new android.widget.FrameLayout.LayoutParams(-1, -1));
        laadRondje = maakLaadRondje(holder);
        root.addView(holder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(bottomBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        setContentView(root);
        setBars(bgHex, bgHex, bg0 == Thema.BG_LIGHT);

        if (Build.VERSION.SDK_INT >= 35) {
            // Android 15+: app tekent achter de systeembalken; wij houden ruimte vrij.
            root.setOnApplyWindowInsetsListener((v, ins) -> {
                android.graphics.Insets sb = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = ins.getInsets(WindowInsets.Type.ime());
                topBar.getLayoutParams().height = sb.top;
                bottomBar.getLayoutParams().height = Math.max(sb.bottom, ime.bottom);
                v.setPadding(sb.left, 0, sb.right, 0);
                topBar.requestLayout();
                bottomBar.requestLayout();
                return WindowInsets.CONSUMED;
            });
        }

        WebSettings s = Weergave.eigenPagina(web); // kern: JavaScript en opslag aan, geen file:// of content://
        s.setTextZoom(textZoom(this));
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        web.setWebViewClient(new MediaClient(this));
        web.setWebChromeClient(new Chrome(this));
        // Reageert de weergave niet meer (vastgelopen), dan in het logboek, en na WeergaveBewaking.HERSTART_MS in beeld opnieuw starten
        WeergaveBewaking.zet(web, this, () -> schermNu + (LocalAi.busy() ? " taalmodel-bezig" : ""));
        web.addJavascriptInterface(new ModuleBrug(this), "Android");
        web.setBackgroundColor(bg0);
        opstart.stap("scherm");

        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, (OnBackInvokedCallback) this::handleBack);

        pendingOpen = openExtra(this, getIntent());
        boolean fromHistory = getIntent() != null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (b == null && !fromHistory && takeShare(getIntent())) pendingOpen = "share";
        if (Updater.viaPlay(this)) Shortcuts.refreshPinned(this); // anders in startTaken
        if (!Kluis.isOpen()) Kluis.clearViews(this); // tijdelijk ontsleutelde documenten van een eerdere keer opruimen
        if (b == null && !fromHistory) playFromShortcut(getIntent()); // niet opnieuw afspelen bij terugkomen via Recents
        if (b == null && !fromHistory) RedialPlan.startMissed(this, getIntent());
        // Met app-slot: niets van de inhoud laten zien voordat het slotscherm er staat (anders flitst het startscherm).
        if (isSolo() || Lock.active(this)) { // losse app: afdekken tot zijn eigen tool getekend is
            coverOn(); // vangnet als de pagina het niet meldt: startVangnet (loadUi)
        }
        opstart.stap("overig");
        loadUi();
        laadRondjeStraks();
        Opstart.log(opstart.regel("onCreate") + (eersteScherm ? " proces=" + voorAf : " warm"));
    }

    /** Het scherm dat open is (de naam uit de interface), alleen voor de regel als de weergave vastloopt. */
    volatile String schermNu = "start";

    /** Opstarttijden (alleen getallen, logcat; zie Opstart): tot de pagina zich meldt, daarna weg. */
    Opstart opstart;

    /**
     * Bij het openen van de app nagelopen (Prestaties: niet op de hoofdthread). Elk apart, zodat één fout de rest niet
     * overslaat. Alles hier mocht al vanaf een andere draad (de brug en Herstel doen het ook).
     */
    static void startTaken(Context c) {
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); } catch (Throwable ignored) { }
        try { WaBackupJob.ensureScheduled(c); } catch (Throwable e) { App.log(c, "START", "nachtelijke backup inplannen: " + e.getClass().getSimpleName()); } // houdt de nachtelijke backup gepland
        try { Care.ensureScheduled(c); } catch (Throwable e) { App.log(c, "START", "onderhoud inplannen: " + e.getClass().getSimpleName()); } // dagelijks onderhoud: backup-controle (maandelijks) en batterij (wekelijks)
        try { NotifCenter.ensureAll(c); } catch (Throwable e) { App.log(c, "START", "meldingskanalen: " + e.getClass().getSimpleName()); } // alle soorten meldingen met nette namen in Android
        try { AllBackupJob.ensureScheduled(c); } catch (Throwable e) { App.log(c, "START", "backup inplannen: " + e.getClass().getSimpleName()); }
        try { TranscribeJob.ensureScheduled(c); } catch (Throwable e) { App.log(c, "START", "uitschrijven inplannen: " + e.getClass().getSimpleName()); }
        try { ApparatenJob.ensure(c, false); } catch (Throwable e) { App.log(c, "START", "apparaten inplannen: " + e.getClass().getSimpleName()); } // Apparaten op de achtergrond (alleen als dat aan staat)
        try { Shortcuts.refreshPinned(c); } catch (Throwable e) { App.log(c, "START", "snelkoppelingen: " + e.getClass().getSimpleName()); }
    }

    /** De interface die geladen wordt, met de HTML al gelezen (en bij een gedownloade versie gecontroleerd). */
    static final class Interface {
        final Updater.Web w; final String html;
        Interface(Updater.Web w, String html) { this.w = w; this.html = html; }
    }

    /** Alvast gelezen bij het openen (onCreate); alleen de eerste keer laden gebruikt hem. */
    private java.util.concurrent.FutureTask<Interface> htmlVooraf;

    private Interface leesInterface() {
        Updater.Web w = Updater.geladen(this);
        return new Interface(w, w == null ? readAsset("index.html") : w.html);
    }

    /** Wat interface-lezen al klaarzette (wacht zo nodig); null = zelf lezen (geen of mislukt). */
    private Interface neemVooraf() {
        java.util.concurrent.FutureTask<Interface> f = htmlVooraf;
        htmlVooraf = null;
        if (f == null) return null;
        f.run(); // nog niet begonnen: nu hier (zoals vroeger); loopt hij al, dan keert dit meteen terug
        try { return f.get(); } // alleen wachten op wat de draad nog moet doen
        catch (Throwable e) { return null; }
    }

    /** Pagina klaar (slotscherm al getekend als de app op slot is): nu pas tonen. */
    void showUi() {
        uiReady = true;
        if (laadRondje != null) laadRondje.setVisibility(View.GONE);
        if (web == null) return;
        // Losse app: pas weg als de WebView de tool echt getekend heeft; anders is even het beeld van daarvoor te zien
        coverOff(!isSolo() && Lock.locked(this), isSolo());
        leegKijkStraks(); // na het opstarten: staat er echt iets op het scherm?
    }

    /**
     * Startbewaking (WebStart): versiecode van de gedownloade interface die nu laadt (0 = de meegeleverde), de hoeveelste
     * keer laden dit is, of de pagina zich meldde en of de app intussen uit beeld was. Alleen de hoofdthread schrijft
     * webGeladen en webRonde; de brug (eigen thread) zet alleen webGemeld.
     */
    int webGeladen;
    private int webRonde;
    volatile boolean webGemeld;
    private boolean webUitBeeld;

    void loadUi() {
        Interface i = neemVooraf();
        if (i == null) i = leesInterface();
        Updater.Web w = i.w;
        webGeladen = w == null ? 0 : w.code;
        webGemeld = false; webUitBeeld = false;
        final int ronde = ++webRonde;
        String html = i.html;
        if (opstart != null) opstart.stap("html");
        web.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null);
        if (opstart != null) opstart.stap("laden");
        if (webGeladen > 0 && !isSolo()) h.postDelayed(() -> webNietGestart(ronde), WebStart.WACHT_MS);
        h.postDelayed(() -> startVangnet(ronde), START_VANGNET_MS);
    }

    /**
     * Meldt de pagina zich niet, dan gaat de afdeklaag na zoveel tijd toch weg. Ruim: een trage start (veel aan de hand op de
     * telefoon) duurt soms langer dan een paar tellen, en wie dan te vroeg kijkt ziet een half geladen pagina.
     */
    static final long START_VANGNET_MS = 15_000L;
    private void startVangnet(int ronde) {
        if (uiReady || web == null || isFinishing() || isDestroyed() || ronde != webRonde) return; // een nieuwere keer laden heeft zijn eigen vangnet
        if (cover != null && cover.getVisibility() == View.VISIBLE) App.log(this, "WEERGAVE", "pagina meldde zich niet na " + START_VANGNET_MS / 1000 + " s: afdeklaag weg" + (isSolo() ? " (losse app)" : ""));
        showUi();
    }

    /** De gedownloade interface meldde zich niet: één keer opnieuw laden; lukt het weer niet, dan terug naar de vorige versie. */
    private void webNietGestart(int ronde) {
        if (web == null || isFinishing() || webGemeld || ronde != webRonde) return; // een nieuwere keer laden heeft zijn eigen wachter
        if (webUitBeeld || !hasWindowFocus()) return; // uit beeld (geweest) telt niet: de pagina stond dan stil
        if (WebStart.eerderGoed(this, webGeladen)) return; // deze versie startte hier al eens goed: het ligt niet aan de versie
        boolean terug = WebStart.nietGestart(getApplicationContext(), webGeladen);
        if (terug) Toast.makeText(this, Taal.tx(this, "De nieuwe versie startte niet. Tools gebruikt de vorige versie tot er een nieuwere is."), Toast.LENGTH_LONG).show();
        coverOn(); uiReady = false;
        loadUi();
        laadRondjeStraks();
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return new String(Updater.readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<h1>Fout bij laden</h1>";
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (isSolo()) {
            // Een nieuw document via "Openen met" terwijl de lezer al open stond: dat document tonen
            if (Solo.extern(i) && "doclezer".equals(solo)) { js("openTool", "\"doclezer\""); return; } // een vastgezette losse app blijft gewoon een losse app
            soloRevoked(); return; // losse app: gewoon verder waar je was (tenzij intussen uitgezet)
        }
        if (i == null) return;
        if (ACTION_INSTALL_STATUS.equals(i.getAction())) {
            if (!App.tokenOk(this, i)) return; // niet van onze eigen installatiesessie
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) { js("onUpdateStatus", jsonErr("Installeren kon niet starten")); return; }
                if (!systemInstaller(confirm)) { js("onUpdateStatus", jsonErr("Installeren kon niet starten (onbekend installatiescherm)")); return; }
                js("onUpdateStatus", "{\"state\":\"confirm\",\"kind\":\"apk\"}"); // Android vraagt om te bevestigen
                try { startActivity(confirm); } catch (Exception e) { js("onUpdateStatus", "{\"state\":\"error\",\"kind\":\"apk\",\"error\":\"Installeren kon niet starten\"}"); }
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                // De download blijft bewaard: Installeren hoeft alleen nog te installeren. Kan dezelfde app nooit
                // lukken (ongeldig, past niet bij deze telefoon, botst met wat er staat), dan de download weg.
                if (st == PackageInstaller.STATUS_FAILURE_INVALID || st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                        || st == PackageInstaller.STATUS_FAILURE_CONFLICT) Updater.klaarWeg(this);
                JSONObject klaar = Updater.klaar(this);
                try {
                    JSONObject o = new JSONObject(jsonErr(st == PackageInstaller.STATUS_FAILURE_ABORTED ? "Installatie geannuleerd"
                            : "Installatie afgebroken" + (msg != null ? ": " + msg : ""))).put("kind", "apk");
                    if (klaar != null) o.put("klaar", klaar.optString("versionName"));
                    js("onUpdateStatus", o.toString());
                } catch (Exception e) { js("onUpdateStatus", jsonErr("Installatie afgebroken")); }
            }
            return;
        }
        playFromShortcut(i);
        RedialPlan.startMissed(this, i);
        if (takeShare(i)) { js("openTool", "\"share\""); return; }
        String open = openExtra(this, i);
        if (open != null) js("openTool", JSONObject.quote(open));
    }

    /**
     * Welke tool openen. "music-now" begint meteen op te nemen en stuurt geluid naar AudD: alleen vanuit eigen
     * knoppen (met het geheim van deze installatie). Een andere app krijgt gewoon het muziekscherm.
     */
    static String openExtra(Context c, Intent i) {
        String open = i == null ? null : i.getStringExtra("open");
        if ("music-now".equals(open) && !App.tokenOk(c, i)) return "music";
        // Opdracht geven (de microfoon meteen aan): alleen vanuit eigen knoppen; een andere app krijgt gewoon de assistent
        if (Opdracht.OPEN.equals(open) && !App.tokenOk(c, i)) return "ai";
        return open;
    }

    /** Alleen het installatiescherm van Android zelf starten, zonder doorgegeven bestandsrechten. */
    @SuppressWarnings("deprecation")
    private boolean systemInstaller(Intent confirm) {
        try {
            confirm.setFlags(confirm.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(confirm, 0);
            if (ri == null || ri.activityInfo == null) return false;
            String pkg = ri.activityInfo.packageName;
            if (getPackageName().equals(pkg)) return false;
            // Het installatiescherm is altijd een systeemapp (de naam verschilt per merk, bijv. bij Oppo)
            return (ri.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (Exception e) { return false; }
    }

    /** Gedeelde tekst uit een andere app bewaren voor een nieuwe notitie. */
    private boolean takeShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return false;
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null) return false;
        try {
            String subj = i.getStringExtra(Intent.EXTRA_SUBJECT);
            String text = t.toString();
            if (text.length() > 20_000) text = text.substring(0, 20_000);
            pendingShare = new JSONObject().put("title", subj == null ? "" : subj).put("text", text).toString();
        } catch (Exception ignored) { }
        i.setAction(Intent.ACTION_MAIN); // niet nog eens verwerken
        return pendingShare != null;
    }

    /** Snelkoppeling naar een radiozender: meteen afspelen. */
    private void playFromShortcut(Intent i) {
        String play = i == null ? null : i.getStringExtra("play");
        if (play == null) return;
        try {
            JSONObject s = new JSONObject(play);
            // VPN aan/uit (alleen onze eigen snelkoppeling)
            if (s.has("vpn")) {
                if (App.tokenOk(this, i) && "toggle".equals(s.optString("vpn"))) {
                    boolean wasOn = VpnSvc.on();
                    String r = Vpn.toggle(getApplicationContext(), "snelkoppeling");
                    if (r.equals(Vpn.NEED_CONSENT)) {
                        vpnPending = "";
                        try { startActivityForResult(android.net.VpnService.prepare(this), VpnBridge.REQ_VPN); } catch (Exception ignored) { }
                    } else if (r.isEmpty()) Toast.makeText(this, Taal.tx(this, wasOn ? "VPN uit" : "VPN gaat aan…"), Toast.LENGTH_SHORT).show();
                }
                i.removeExtra("play");
                return;
            }
            // Speler-snelkoppelingen (alleen onze eigen, met het geheim van deze installatie)
            if (s.has("pod") || s.optBoolean("resume")) {
                if (App.tokenOk(this, i)) {
                    final Context app = getApplicationContext();
                    if (s.optBoolean("resume")) new Thread(App.veilig(() -> { Player.Now n = Player.now(app); if (n != null && !n.playing) Player.playPause(app); }), "resume").start();
                    else {
                        final JSONObject pod = s.getJSONObject("pod");
                        new Thread(App.veilig(() -> { String err = Podcasts.playFromShortcut(app, pod); if (err != null) js("toast", JSONObject.quote(err)); }), "pod-shortcut").start();
                    }
                }
                i.removeExtra("play");
                return;
            }
            String url = s.optString("url").toLowerCase();
            if (!url.startsWith("http://") && !url.startsWith("https://")) return;
            // Alleen onze eigen snelkoppelingen, of (oude snelkoppelingen) een zender uit je favorieten
            if (!App.tokenOk(this, i) && !Radio.isFavoriteUrl(this, s.optString("url"))) { i.removeExtra("play"); return; }
            Radio.prefs(this).edit().putString("last", play).apply();
            RadioService.send(this, RadioService.PLAY, play);
        } catch (Exception ignored) { }
        i.removeExtra("play"); // niet opnieuw starten bij draaien van het scherm
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (soloRevoked()) return;
        // Losse kluis zonder app-slot: niet meeliften op een kluis die in de app (of eerder) is geopend.
        if (isSoloKluis() && Kluis.isOpen() && !kluisMine()) Kluis.close(this);
        applySecure();
        if (cmp != null) cmp.blijf(); // terug vóór een lopende vergelijking klaar was: de kluisdocumenten mogen blijven
        if (web == null) return;
        boolean slot = slotCover;
        if (ToolSlot.teLang(wegIntern, wegOp, android.os.SystemClock.elapsedRealtime())) {
            js("onToolSlotWeg", "");
            diagVrij = ""; // te lang weg (ook via een eigen scherm): een vrijgegeven diagnose weer op slot
            if (toolScreen) { coverOn(); slot = true; }
        }
        wegIntern = false; eigenScherm = false; slotCover = false;
        boolean lock = !isSolo() && Lock.onShown(this); // losse app: geen app-slot (en het slot van de app blijft zoals het was)
        Notes.applyRepeats(this); // terugkerende lijstjes die weer leeg moeten
        if (uiReady) js("onNotesMaybeChanged", ""); // misschien afgestreept in de widget
        themeChanged(); // automatisch thema kan intussen gewisseld zijn: afdeklaag en achtergrond in de kleur van nu
        // eerste keer: showUi() toont hem zodra de pagina klaar is (met slotscherm; een losse app met zijn tool, tot dan zijn pictogram)
        if (!uiReady && (isSolo() || Lock.active(this))) return;
        coverOff(lock, slot); // eerst het slotscherm tekenen, dan pas de afdekking weg (geen flits van de inhoud)
        leegKijkStraks(); // terug in beeld: staat er echt iets op het scherm?
    }

    @Override
    protected void onStop() {
        naStop = true; // bij terugkomen nakijken of er echt weer beeld is (beeldKijk)
        webUitBeeld = true; // startbewaking: een pagina die uit beeld laadt, hoeft zich niet op tijd te melden
        // Extra ontgrendelen: uit beeld = tools weer op slot, behalve voor een eigen scherm of de vraag om te ontgrendelen
        // (die laatste alleen met het scherm aan; de interface beslist of die vraag de open tool openhoudt)
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean vraag = !eigenScherm && Lock.busy() && (pm == null || pm.isInteractive());
        wegIntern = eigenScherm || vraag;
        wegOp = android.os.SystemClock.elapsedRealtime();
        toolSlotVergeet();
        if (!eigenScherm) js("onToolSlotWeg", vraag ? "'vraag'" : "");
        if (!wegIntern && toolScreen && web != null) { themeChanged(); coverOn(); slotCover = true; } // bij terugkomen geen flits van de tool
        if (!wegIntern) {
            // Uit de app: ontsleutelde kluisdocumenten bij Vergelijken en klaargezette kaartfoto's niet laten liggen
            // (loopt er een vergelijking, dan maakt die het eerst af, ook met het scherm uit; daarna gaan ze alsnog weg)
            final PdfCompare c = cmp;
            Runnable meld = () -> { try { if (c == cmp) js("onCmp", c.info().put("kluisWeg", true).toString()); } catch (Exception ignored) { } };
            if (c.dropKluis(meld)) meld.run();
            idMasterClear();
            diagVrij = ""; // een vrijgegeven diagnose gaat weer op slot
            bronWacht = null; Bron.vergeetKluis(); // klaargezette kluisdocumenten niet meer te lezen
            if (!PdfTools.inKluis.isEmpty()) { // een kluisdocument in de PDF-bewerker: de leesbare kopie ook weg
                Context app = getApplicationContext();
                new Thread(() -> { try { PdfTools.dropKluisIn(app, null); } catch (Throwable ignored) { } }, "pdf-kluis-weg").start();
                js("onPdfKluisWeg", "");
            }
        }
        if (!isSolo()) {
            Lock.onHidden();
            // Met app-slot de inhoud alvast verbergen; bij terugkomen beslist onStart of hij op slot moet.
            if (web != null && Lock.active(this) && !Lock.internalNav && !Lock.busy()) { themeChanged(); coverOn(); }
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        synchronized (ALL) { ALL.remove(this); }
        if (isFinishing() && !isSolo()) for (ModuleHaak k : ModuleHaak.alle()) try { k.appDicht(this); } catch (Throwable ignored) { }
        if (isFinishing() && DocLezerBridge.wacht == null && (soloExtern || !andereLezer())) DocLezerBridge.naAfsluiten(this, isSolo() ? (solo == null ? "" : solo) : null, null); // Documentlezer: weg na afsluiten
        bankAuth.cancel();toolSlotVergeet();
        masterSession.close();masterAfterAuth=null;masterAuthSerial.incrementAndGet();h.removeCallbacks(masterExpiry);
        masterPhotos.cancel("venster dicht"); // een herkende foto die op ontgrendelen wachtte: weg met het venster
        final IdCopy closingId = idCopy; final PdfCompare closingCmp = cmp;
        idMasterClear();
        new Thread(() -> { try { closingId.clear(); } catch (Throwable ignored) { } try { closingCmp.clear(); } catch (Throwable ignored) { } }, "id-copy-close").start();
        super.onDestroy();
    }

    /** Elk scherm dat de app zelf opent (behalve links naar andere apps) telt als "binnen de app". */
    @Override
    public void startActivityForResult(Intent intent, int requestCode, android.os.Bundle options) {
        // Een bestand uit de app zelf (Bron: kluis, Gemaakt, facturendossier) in plaats van de bestandskiezer van Android
        if (intent != null && Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) {
            Bron.Wacht w = bronWacht; bronWacht = null; // één keer, en alleen voor de kiezer waarvoor het klaarstaat
            if (w != null && w.req == requestCode && android.os.SystemClock.elapsedRealtime() <= w.tot) { bronGeef(requestCode, intent, w); return; }
            if (w != null) Bron.vergeet(w.bestanden);
        }
        boolean external = intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null
                && ("http".equals(intent.getData().getScheme()) || "https".equals(intent.getData().getScheme()));
        // De eigen PDF-viewer is ook "binnen de app", ook met startActivity (-1); hij houdt het app-slot zelf bij
        boolean viewer = !isSolo() && intent != null && intent.getComponent() != null && getPackageName().equals(intent.getComponent().getPackageName())
                && PdfViewActivity.class.getName().equals(intent.getComponent().getClassName());
        if (viewer) intent.putExtra(PdfViewActivity.EXTRA_IN_APP, PdfViewActivity.TOKEN);
        if (!external && (requestCode >= 0 || viewer) && !isSolo()) Lock.internalNav = true; // startActivity naar een andere app (delen) heeft -1: dat is weggaan
        boolean wasEigen = eigenScherm;
        if (requestCode == Lock.REQ_CONFIRM) bevestigOpen = true;
        if (!external && (requestCode >= 0 || viewer) && requestCode != Lock.REQ_CONFIRM) eigenScherm = true; // de vraag om te ontgrendelen: zie onStop
        try { super.startActivityForResult(intent, requestCode, options); }
        catch (RuntimeException e) { eigenScherm = wasEigen; if (requestCode == Lock.REQ_CONFIRM) bevestigOpen = false; throw e; }
    }
    /** Het scherm van Android om te ontgrendelen (Lock.REQ_CONFIRM) staat open: zie onPause (kluis kiezen vanuit Stamgegevens). */
    volatile boolean bevestigOpen;

    /** Wat de volgende bestandskiezer van dit venster krijgt (Bron.bronVolgende); null = de kiezer van Android. */
    volatile Bron.Wacht bronWacht;
    /**
     * De kiezers die een bestand uit de app zelf mogen krijgen (Bron), op naam. Wens van Rene: overal dezelfde keuze, ook bij
     * Stamgegevens (kaartfoto's en ID-bewijs uit een document) en de handtekening; niet bij Bankzaken en back-ups.
     */
    static int bronReq(String kiezer) {
        switch (kiezer == null ? "" : kiezer) {
            case "pdfbeeld": return REQ_PDF_IMG;
            case "pdf": return REQ_PDF_FILE;
            case "pdfdoc": return REQ_PDF_DOC;
            case "pdfview": return REQ_PDF_VIEW;
            case "idkopie": return REQ_ID_COPY;
            case "vergelijken": return REQ_CMP;
            case "kluis": return REQ_KLUIS;
            case "factuur": return REQ_FACT_PDF;
            case "boek": return EreaderBridge.REQ_BOOK;
            case "betalen": return BetalenBridge.REQ_BESTAND;
            case "stamgegevens": return MasterPhotos.REQUEST;
            case "handtekening": return REQ_SIG_IMG;
            case "foto": return FotoBridge.REQ_FOTO;
            case "doclezer": return DocLezerBridge.REQ_DOC;
            default: return -1;
        }
    }
    /** De tool het klaargezette bestand geven alsof het gekozen was; past het niet bij de kiezer: onBron({error}) en geannuleerd. */
    private void bronGeef(int req, Intent vraag, Bron.Wacht w) {
        final String type = vraag.getType(); final String[] mimes = vraag.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        final boolean meer = vraag.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        Intent data = null; String fout = null;
        java.util.List<Bron.Bestand> l = meer ? w.bestanden : w.bestanden.subList(0, 1);
        for (Bron.Bestand b : l) if (!Bron.past(b.mime, type, mimes)) fout = "Dit bestand past hier niet";
        if (fout == null) {
            data = new Intent().setData(PdfProvider.bronUri(l.get(0))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (l.size() > 1) {
                android.content.ClipData cd = android.content.ClipData.newRawUri("", PdfProvider.bronUri(l.get(0)));
                for (int i = 1; i < l.size(); i++) cd.addItem(new android.content.ClipData.Item(PdfProvider.bronUri(l.get(i))));
                data.setClipData(cd);
            }
        } else Bron.vergeet(w.bestanden);
        final Intent d = data; final String f = fout;
        h.post(() -> {
            if (isDestroyed()) return;
            if (f != null) { try { js("onBron", new JSONObject().put("error", f).toString()); } catch (Exception ignored) { } }
            onActivityResult(req, d != null ? RESULT_OK : RESULT_CANCELED, d);
            // Er was geen kiezer van Android (geen onResume): het venster van Stamgegevens om open te blijven nu sluiten,
            // anders blijft Stamgegevens nog even open als je de app verlaat
            if (masterPickUntil != 0 && !"kluis".equals(masterPickKind)) { masterPickUntil = 0; masterPickReturned = false; masterPickKind = ""; if (!masterForeground) suspendMaster(false); }
        });
    }

    /** Bankzaken in beeld: geen automatisch invullen (Autofill-diensten) en het toetsenbord leert niets van wat je typt. */
    void bankPrive(boolean on) {
        if (web instanceof PrivWeb) ((PrivWeb) web).prive = on;
        if (web != null) web.setImportantForAutofill(on ? View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS : View.IMPORTANT_FOR_AUTOFILL_AUTO);
        if (web != null) try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).restartInput(web); } catch (Throwable ignored) { }
    }

    /** De WebView van de app; met prive aan vraagt hij het toetsenbord niets te leren (incognito-toetsenbord). */
    static final class PrivWeb extends WebView {
        volatile boolean prive = false;
        PrivWeb(Context c) { super(c); }
        @Override public android.view.inputmethod.InputConnection onCreateInputConnection(android.view.inputmethod.EditorInfo out) {
            android.view.inputmethod.InputConnection ic = super.onCreateInputConnection(out);
            if (prive && out != null) out.imeOptions |= android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            return ic;
        }
    }

    void scheduleMasterExpiry(){h.removeCallbacks(masterExpiry);long left=masterSession.remaining();if(left>0)h.postDelayed(masterExpiry,left);}
    void suspendMaster(boolean explicit){
        masterContacts.cancel();
        pdfFormAi.cancel(null);
        synchronized(masterSession){masterSession.close();masterGrants.clear();if(explicit||!masterAuthPending)masterAuthSerial.incrementAndGet();}
        if(explicit)masterPhotos.cancel("slot");else masterPhotos.cancelReview();
        h.removeCallbacks(masterExpiry);
        long generation;
        synchronized(masterSecurityGeneration){generation=masterSecurityGeneration.incrementAndGet();if(masterScreen){masterCover=true;coverOn();}}
        js("onMasterLocked",Long.toString(generation));
    }
    static void appIdentityChanged(String json){synchronized(ALL){for(MainActivity a:ALL)a.js("onAppIdentity",json);}}
    static void masterResetAll(boolean complete){appIdentityChanged("{}");synchronized(ALL){for(MainActivity a:ALL)a.h.post(()->{a.suspendMaster(true);if(complete)a.js("onMasterReset","");});}}
    void masterSafeFrame(String view,long generation){if(web!=null&&generation==masterSecurityGeneration.get())web.postVisualStateCallback(generation,new MasterDrawn(this,view,generation,false));}
    void finishMasterScreen(long generation){
        synchronized(masterSecurityGeneration){if(isDestroyed()||generation!=masterSecurityGeneration.get()||masterWanted)return;}
        if(web!=null)web.postVisualStateCallback(generation,new MasterDrawn(this,"",generation,true));
    }
    static final class MasterDrawn extends WebView.VisualStateCallback{
        final java.lang.ref.WeakReference<MainActivity> owner;final String view;final long generation;final boolean hide;
        MasterDrawn(MainActivity a,String view,long generation,boolean hide){owner=new java.lang.ref.WeakReference<>(a);this.view=view;this.generation=generation;this.hide=hide;}
        @Override public void onComplete(long request){MainActivity a=owner.get();if(a==null||a.isDestroyed())return;
            synchronized(a.masterSecurityGeneration){
                if(generation!=a.masterSecurityGeneration.get())return;
                if(hide){if(a.masterWanted)return;a.masterScreen=false;a.applySecure();a.bankPrive(a.bankScreen||a.idScreen);}
                else{if(!view.equals(a.masterView))return;if(!a.masterWanted){a.masterScreen=false;a.applySecure();a.bankPrive(a.bankScreen||a.idScreen);}}
                a.masterCover=false;a.coverOff(!a.isSolo()&&Lock.locked(a));
            }
        }
    }

    /** Houd de bescherming vast totdat de verborgen ID-pagina ook uit het getekende frame verdwenen is. */
    void finishIdScreen(long generation) {
        synchronized (idSecurityGeneration) {
            if (isDestroyed() || generation != idSecurityGeneration.get()) return;
            if (web == null) { if (idSession.isEmpty()) { idScreen = false; applySecure(); bankPrive(bankScreen || masterScreen); } return; }
        }
        web.postVisualStateCallback(System.nanoTime(), new IdHidden(this, generation));
    }

    static final class IdHidden extends WebView.VisualStateCallback {
        final java.lang.ref.WeakReference<MainActivity> owner;
        final long generation;
        IdHidden(MainActivity a, long generation) { owner = new java.lang.ref.WeakReference<>(a); this.generation = generation; }
        @Override public void onComplete(long request) {
            MainActivity a = owner.get();
            if (a != null) synchronized (a.idSecurityGeneration) {
                if (!a.isDestroyed() && a.idSession.isEmpty() && a.idSecurityGeneration.get() == generation) { a.idScreen = false; a.applySecure(); a.bankPrive(a.bankScreen || a.masterScreen); }
            }
        }
    }

    /** Met app-slot of een gevoelige pagina: inhoud niet tonen in recente apps of schermafdrukken. */
    void applySecure() {
        // losse app: zonder slot, dus ook zichtbaar in "recente apps"; behalve de losse kluis (documentnamen)
        // De lezer via Openen met volgt het app-slot: een document van een andere app niet leesbaar in recente apps
        boolean on = (isSolo() ? isSoloKluis() || (soloExtern && Lock.enabled(this)) : Lock.enabled(this)) || toolScreen;
        // Bankzaken, ID-kopie, Stamgegevens in beeld: geen schermafdrukken of schermopnames (FLAG_SECURE), tenzij Rene het daar toestaat (vanaf Android 13)
        // Schermafbeeldingen per onderdeel toe te staan (Instellingen → Schermafbeeldingen, Schermafdruk; vanaf Android 13); recente apps blijft afgeschermd
        boolean block = Schermafdruk.blokkeer(bankScreen, Schermafdruk.mag(this, "bank"), idScreen, Schermafdruk.mag(this, "idkopie"),
                masterScreen, Schermafdruk.mag(this, "stamgegevens"));
        setRecentsScreenshotEnabled(!on && !bankScreen && !idScreen && !masterScreen);
        if (block) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }

    // ---------- beeld na terugkomen (wens van Rene, 03-12-2026: na ontgrendelen soms een zwarte speler tot een tik) ----------

    private boolean naStop;
    private int beeldSeq;
    /** Zo lang mag het eerste beeld na terugkomen duren; daarna opnieuw tekenen (en het in het logboek zetten). */
    static final long BEELD_WACHT_MS = 2500;

    /** Pas met de focus is het venster echt in beeld (na het ontgrendelen); onResume komt soms al eerder. */
    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && naStop && web != null) { naStop = false; beeldKijk(); }
        if (focus && uiReady) leegKijkStraks();
    }

    /**
     * Na terugkomen: laten hertekenen en nakijken of de weergave een beeld maakt. Komt er niet op tijd een beeld terwijl
     * de pagina wel reageert (dus niet gewoon druk), dan een stevigere schop (de WebView even onzichtbaar en weer
     * zichtbaar: Chromium tekent dan opnieuw) en een regel in het logboek, zodat te zien is wat er gebeurde. Een
     * afdeklaag die dan nog ligt terwijl de pagina net getekend heeft, gaat weg (via coverOff, met het slotscherm).
     */
    private void beeldKijk() {
        final WebView w = web;
        if (w == null) return;
        final int seq = ++beeldSeq;
        final long t0 = android.os.SystemClock.elapsedRealtime();
        final boolean[] kwam = {false};
        w.invalidate();
        js("onWeergaveTerug", "");
        try { w.postVisualStateCallback(seq, new Drawn(() -> kwam[0] = true)); } catch (Throwable t) { return; }
        h.postDelayed(() -> {
            if (seq != beeldSeq || web != w || !hasWindowFocus() || isFinishing()) return;
            if (kwam[0]) { afdeklaagWeg(); return; } // de pagina tekende wat er nu is (ook een slotscherm): de laag mag weg
            // Reageert de pagina wel? (Druk met rekenen is geen fout: dan komt het beeld vanzelf.)
            w.evaluateJavascript("1", v -> {
                if (seq != beeldSeq || web != w || kwam[0]) return;
                final boolean[] nu = {false};
                try { w.postVisualStateCallback(seq, new Drawn(() -> nu[0] = true)); } catch (Throwable t) { return; }
                h.postDelayed(() -> {
                    if (seq != beeldSeq || web != w || kwam[0] || nu[0] || !hasWindowFocus()) { if (seq == beeldSeq && web == w && (kwam[0] || nu[0])) afdeklaagWeg(); return; }
                    App.log(this, "WEERGAVE", "geen beeld na terugkomen (pagina reageert wel): opnieuw tekenen" + (isSolo() ? " (losse app)" : "") + ", scherm " + schermNu);
                    w.setVisibility(View.INVISIBLE);
                    h.post(() -> {
                        if (web != w) return;
                        w.setVisibility(View.VISIBLE);
                        w.invalidate();
                        final boolean[] daarna = {false};
                        try { w.postVisualStateCallback(seq, new Drawn(() -> {
                            daarna[0] = true;
                            App.log(this, "WEERGAVE", "beeld terug na " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms");
                            if (seq == beeldSeq && web == w) afdeklaagWeg();
                        })); } catch (Throwable ignored) { }
                        h.postDelayed(() -> { if (!daarna[0] && web == w && hasWindowFocus()) App.log(this, "WEERGAVE", "nog steeds geen beeld na opnieuw tekenen (vastgelopen)"); }, BEELD_WACHT_MS);
                    });
                }, BEELD_NU_MS);
            });
        }, BEELD_WACHT_MS);
    }
    /** De pagina reageert: binnen zoveel moet er dan een beeld zijn. */
    static final long BEELD_NU_MS = 700;

    /** Ligt de afdeklaag nog terwijl de pagina klaar is en net getekend heeft? Dan alsnog de gewone weg (met slotscherm). */
    private void afdeklaagWeg() {
        if (!uiReady || masterCover || cover == null || cover.getVisibility() != View.VISIBLE) return;
        App.log(this, "WEERGAVE", "afdeklaag bleef liggen na terugkomen: weggehaald" + (isSolo() ? " (losse app)" : ""));
        coverOff(!isSolo() && Lock.locked(this));
    }

    // ---------- leeg scherm (wens van Rene, 04-12-2026: de losse app Podcasts bleef na opnieuw openen soms helemaal zwart) ----------
    // beeldKijk ziet alleen of de pagina een beeld klaarzette; dat kwam wel, maar het scherm bleef zwart. Daarom kijkt de
    // app nu wat er echt op het scherm staat (BeeldControle). Is dat overal één kleur terwijl de pagina wel
    // tekst toont, dan eerst opnieuw tekenen, en helpt dat niet, het venster opnieuw opbouwen (hooguit eens per
    // LEEG_HERBOUW_PAUZE_MS). Wat er gebeurde komt in het logboek (soort WEERGAVE, vaste woorden).

    private int leegSeq;
    /** Zo lang na terugkomen of opstarten kijken: na de afdeklaag (uiterlijk 1,5 s) en na beeldKijk (2,5 + 0,7 s). */
    static final long LEEG_WACHT_MS = 3500;
    /** Na opnieuw tekenen zo lang wachten voor de tweede blik. */
    static final long LEEG_OPNIEUW_MS = 1500;
    /** Niet vaker het venster opnieuw opbouwen dan zo (geen lus als het telkens leeg blijft), per losse app en de app zelf. */
    static final long LEEG_HERBOUW_PAUZE_MS = 10 * 60_000L;
    private static final java.util.HashMap<String, Long> LEEG_HERBOUWD = new java.util.HashMap<>();
    /**
     * Toont de pagina zichtbare tekst (het slotscherm, de grote speler of het open scherm), en geen video of camerabeeld? Een scherm dat niet
     * getekend wordt (het startscherm in een losse app) telt niet: innerText geeft dan toch tekst.
     */
    static final String LEEG_TEKST_JS = "(function(){try{var el=null,k=['#toolslot.on','#player.on','.screen.on','#tp-los'];"
            + "for(var j=0;j<k.length&&!el;j++){var e=document.querySelector(k[j]);if(e&&e.getClientRects().length)el=e;}"
            + "if(!el)return false;"
            + "var v=document.querySelectorAll('video');for(var i=0;i<v.length;i++)if(v[i].offsetParent!==null)return false;"
            + "return (el.innerText||'').trim().length>20;}catch(e){return false}})()";

    /**
     * Hoe zichtbaar de pagina het open scherm zelf tekent (dekking, of het infaden bleef hangen, zichtbaar), voor de regel in het logboek: zo is
     * te zien of een leeg scherm in de pagina zit of erbuiten. Alleen deze vaste vorm telt ({@link #leegStand}).
     */
    static final String LEEG_STAND_JS = "(function(){try{var p=document.getElementById('player');"
            + "var el=(p&&p.classList.contains('on'))?p:document.querySelector('.screen.on');if(!el)return '';"
            + "var d=1;for(var e=el;e&&e.nodeType===1;e=e.parentElement)d*=parseFloat(getComputedStyle(e).opacity);"
            + "var h=typeof schermHing!=='undefined'&&schermHing;"
            + "return 'dekking '+Math.round(d*100)+'%, infaden '+(h?'hing':'klaar')+', pagina '+(document.visibilityState==='visible'?'zichtbaar':'verborgen');"
            + "}catch(e){return ''}})()";

    /** Het antwoord van {@link #LEEG_STAND_JS} (JSON-tekst), alleen in de vaste vorm; iets anders = niets. */
    static String leegStand(String v) {
        if (v == null) return "";
        String s = v.length() > 1 && v.startsWith("\"") && v.endsWith("\"") ? v.substring(1, v.length() - 1) : v;
        return s.matches("dekking \\d{1,3}%, infaden (hing|klaar), pagina (zichtbaar|verborgen)") ? " (" + s + ")" : "";
    }

    void leegKijkStraks() {
        if (web == null) return;
        final int seq = ++leegSeq;
        h.postDelayed(() -> leegKijk(seq, 0, false), LEEG_WACHT_MS);
    }

    private boolean leegMagKijken() {
        if (web == null || isFinishing() || !uiReady || masterCover || !hasWindowFocus()) return false;
        if ((getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0) return false; // Bankzaken e.d.: niet aankomen
        if (bankScreen || idScreen || masterScreen) return false; // ook als schermafbeeldingen daar mogen (Schermafdruk): niet aankomen
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    /** Loopt er werk dat met het venster verdwijnt (Wat Rene start, maakt het af)? Dan niet opnieuw opbouwen. */
    private boolean leegWerkLoopt() {
        return Doorwerken.bezig() > 0 || masterSession.isOpen() || Kluis.isOpen();
    }

    /** stap 0 = eerste blik, 1 = na opnieuw tekenen; laag = de afdeklaag is al eens weggehaald. */
    private void leegKijk(final int seq, final int stap, final boolean laag) {
        if (seq != leegSeq || !leegMagKijken()) return;
        final WebView w = web;
        BeeldControle.kijk(this, w, h, (soort, kleur) -> {
            if (seq != leegSeq || web != w || !leegMagKijken()) return;
            boolean leeg = soort != BeeldControle.INHOUD;
            String los = (isSolo() ? " (losse app)" : "") + ", scherm " + schermNu + ", "
                    + (soort == BeeldControle.GEEN_BEELD ? "geen beeld" : "effen " + BeeldControle.kleurSoort(kleur, Thema.bg(this)));
            if (!leeg) {
                los = isSolo() ? " (losse app)" : "";
                if (stap > 0 || laag) App.log(this, "WEERGAVE", "leeg scherm opgelost" + los);
                return;
            }
            if (!laag && cover != null && cover.getVisibility() == View.VISIBLE) {
                App.log(this, "WEERGAVE", "leeg scherm: afdeklaag bleef liggen, weggehaald" + los);
                coverOff(!isSolo() && Lock.locked(this));
                h.postDelayed(() -> leegKijk(seq, stap, true), LEEG_OPNIEUW_MS);
                return;
            }
            final String wat = los;
            final String[] stand = {""}; // eerst gevraagd, dus er is al antwoord als dat van LEEG_TEKST_JS komt
            if (stap == 0) w.evaluateJavascript(LEEG_STAND_JS, v -> stand[0] = leegStand(v));
            w.evaluateJavascript(LEEG_TEKST_JS, v -> {
                if (seq != leegSeq || web != w || !leegMagKijken()) return;
                String los2 = wat;
                if (!"true".equals(v)) return; // de pagina toont zelf (bijna) niets of een video: leeg kan dan kloppen
                if (stap == 0) {
                    App.log(this, "WEERGAVE", "leeg scherm terwijl de pagina inhoud heeft: opnieuw tekenen" + los2 + stand[0]);
                    w.setVisibility(View.INVISIBLE);
                    h.post(() -> {
                        if (web != w) return;
                        w.setVisibility(View.VISIBLE); // altijd weer zichtbaar, ook als er intussen iets veranderde
                        if (!leegMagKijken()) return;
                        w.requestLayout();
                        w.invalidate();
                        getWindow().getDecorView().invalidate();
                        js("onWeergaveTerug", "");
                    });
                    h.postDelayed(() -> leegKijk(seq, 1, laag), LEEG_OPNIEUW_MS);
                    return;
                }
                long nu = android.os.SystemClock.elapsedRealtime();
                String sleutel = isSolo() ? solo : "";
                Long vorige;
                synchronized (LEEG_HERBOUWD) { vorige = LEEG_HERBOUWD.get(sleutel); }
                if (leegWerkLoopt()) {
                    App.log(this, "WEERGAVE", "nog steeds leeg scherm na opnieuw tekenen, niet opnieuw opgebouwd: werk loopt" + los2);
                    return;
                }
                if (vorige != null && nu - vorige < LEEG_HERBOUW_PAUZE_MS) {
                    App.log(this, "WEERGAVE", "nog steeds leeg scherm na opnieuw tekenen (net al opnieuw opgebouwd)" + los2);
                    return;
                }
                synchronized (LEEG_HERBOUWD) { LEEG_HERBOUWD.put(sleutel, nu); }
                App.log(this, "WEERGAVE", "nog steeds leeg scherm na opnieuw tekenen: venster opnieuw opgebouwd" + los2);
                recreate();
            });
        });
    }

    /** Weinig geheugen: een warme, ongebruikte voorleesmotor (±60 MB) en Parakeet (ruim 1 GB) sluiten. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) { ReadAloud.dropEngine(); Transcribe.geheugenVrij(); }
        // Documentlezer: uit beeld of bij geheugennood de JSON weg (komt terug bij openen); de hele stapel alleen bij
        // TRIM_MEMORY_COMPLETE (de app gaat bijna weg; vanaf Android 14 komt die niet meer, de stapel blijft dan tot Sluiten)
        if (level >= TRIM_MEMORY_COMPLETE) { final Context app = getApplicationContext(); new Thread(App.veilig(() -> DocLezerBridge.minderGeheugen(app, true)), "doclezer-geheugen").start(); }
        else if (level >= TRIM_MEMORY_RUNNING_LOW) DocLezerBridge.minderGeheugen(this, false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Een bestand uit de kluis kiezen: alleen het scherm van Android om te ontgrendelen (pincode, patroon) mag Stamgegevens
        // open laten; de vingerafdrukvraag laat de app niet uit beeld gaan, dus elke andere onPause is de app verlaten.
        if("kluis".equals(masterPickKind)&&masterPicking()){if(bevestigOpen&&Lock.busy())masterPickReturned=true;else{masterPickUntil=0;masterPickKind="";masterPickReturned=false;}}
        visible = false; zichtbaar = false; volAfgevangen = false; masterForeground=false; if(!masterPicking())suspendMaster(false);
        // Bankzaken gaat op slot zodra de app uit beeld gaat (niet tijdens bestanden kiezen of de vraag om te ontgrendelen)
        synchronized (bankAuth) {
            bankAuth.pause(Lock.authBusy);
            if (!Bank.kiest() && !Bank.linking && !Lock.authBusy && Bank.isOpen()) Bank.close();
        }
        if ("recording".equals(VoiceNote.state)) VoiceNote.cancel(); // inspreken alleen met de app open
        ReadAloud.leaving(speechOwner); // een bewust gestart boek mag in de voorgronddienst verdergaan
        SystemSpeech.release(); // terugvalstem van de assistent: alleen met de app open
        AiTalk.bargeStop(); // gesprek met de assistent: niet doorluisteren
        try { getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable ignored) { }
        js("onPauseApp", "");
    }

    @Override
    protected void onResume() {
        super.onResume();
        laatst = new java.lang.ref.WeakReference<>(this);
        try { PodcastService.wakkerTeken(); } catch (Throwable ignored) { } // Tools geopend: een teken dat Rene wakker is (misschien gemist)
        visible = true; zichtbaar = true; masterForeground=true; eigenScherm = false; // een doorzichtig eigen scherm (zonder onStop) telt daarna niet meer
        if(masterPickUntil!=0){
            String kind=masterPickKind;
            // Terug uit de kiezer, of van de vraag om de kluis te ontgrendelen (onPause tijdens Lock.authBusy)
            boolean back=masterPickReturned&&masterPicking();masterPickUntil=0;masterPickReturned=false;masterPickKind="";
            if(!back){masterContacts.cancel();suspendMaster(false);}
            else if("contact".equals(kind)||"perm".equals(kind))masterContacts.continueAfterPick();
            else if(!"sig".equals(kind)&&!"kluis".equals(kind))masterPhotos.continueAfterPick();
        }
        runMasterAfterAuth();bankAuth.resume();runToolSlotNa();
        js("onResumeApp", "");
        try { GebruikLive.start(getApplicationContext()); } catch (Throwable ignored) { }
        if (isSolo()) return; // updates regelt de gewone app
        // Automatisch op updates controleren, hooguit eens per 30 minuten (de Play-versie krijgt ze via Google Play).
        Bijwerken.kijkVanzelf(this);
        // Een onderbroken download van een AI-model vanzelf laten verdergaan (als het netwerk nu mag)
        final Context appCtx = getApplicationContext();
        new Thread(() -> { try { LocalAi.resumeDownloads(appCtx); } catch (Throwable ignored) { } }, "ai-resume").start();
    }

    void checkUpdates(final boolean manual) { Bijwerken.controleer(this, manual); }

    /** Tekstgrootte: zelf gekozen percentage, of (0) die van de telefoon volgen. */
    static int textZoom(Context c) {
        int z = c.getSharedPreferences("ui", MODE_PRIVATE).getInt("textZoom", 0);
        if (z >= 80 && z <= 200) return z;
        float fs = c.getResources().getConfiguration().fontScale;
        return Math.max(85, Math.min(200, Math.round(fs * 100)));
    }

    /** Een map op de telefoon kiezen voor Facturen (begint in Documenten). */
    void pickFacturenFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"));
        try { startActivityForResult(i, REQ_FACT_TREE); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, Taal.tx(this, "Mappenkiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
    }

    /** Voortgang (kern) stuurt de balk onderin hierheen. */
    @Override public void stuur(String json) { js("onVoortgang", json); }

    /** Roept window[fn](arg) aan in de pagina als die functie bestaat. */
    void js(String fn, String arg) {
        if (web == null) return;
        String code = "window." + fn + "&&window." + fn + "(" + arg + ")";
        h.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    /** Uitkomst van een update naar de app zoals hij nu draait. */
    static void updateStatus(String json) { MainActivity m = live; if (m == null) m = laatst.get(); if (m != null) m.js("onUpdateStatus", json); }

    /** Volume veranderd (buiten dispatchKeyEvent, bijv. koptelefoon, Android-schuif of VolumeProvider): meteen naar elke zichtbare interface (ook losse apps). */
    static void volumeStatus(int n, int max) {
        if (max <= 0) return;
        String arg = n + "," + max + ",1";
        synchronized (ALL) {
            for (MainActivity m : ALL) if (m.zichtbaar && !m.isFinishing()) m.js("onFijnVolume", arg);
        }
    }

    private static String jsonErr(String m) {
        return "{\"state\":\"error\",\"error\":" + JSONObject.quote(m) + "}";
    }

    private void handleBack() {
        if (web == null) { finish(); return; }
        web.evaluateJavascript("window.goBack?window.goBack():false", v -> {
            if ("true".equals(v)) return;
            if (soloExtern) finishAndRemoveTask(); // lezer via Openen met: klaar = dicht, niet in "recente apps"
            else if (isSolo()) moveTaskToBack(true); else finish(); // losse app: blijft in "recente apps" staan
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }

    /** E-reader: volumeknoppen bladeren (alleen terwijl een boek open is; tijdens voorlezen zet de interface dit uit: dan zijn ze voor het volume). */
    volatile boolean ereaderKeys;
    /** Grote speler open: zo werken ingestelde volumestappen en directe weergave ook gepauzeerd of klaargezet. */
    volatile boolean spelerOpen;
    /** Dit specifieke venster (gewone app of losse app) is nu zichtbaar. */
    private volatile boolean zichtbaar;
    private boolean volAfgevangen;
    private final Runnable volumeZelf = () -> PodcastZacht.zelfGezet(this);

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e == null ? 0 : e.getKeyCode();
        if (ereaderKeys && visible && (k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || k == android.view.KeyEvent.KEYCODE_VOLUME_UP)) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) js("onEreaderKey", k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN ? "1" : "-1");
            return true;
        }
        // Fijner volume terwijl Tools in beeld is (buiten Tools via de mediasessie, zie FijnVolume)
        if (visible && (k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || k == android.view.KeyEvent.KEYCODE_VOLUME_UP)) {
            int dir = k == android.view.KeyEvent.KEYCODE_VOLUME_UP ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER;
            FijnVolume f = FijnVolume.speler();
            if (f != null) {
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    f.stapje(dir, e.getRepeatCount() > 0); // vasthouden: snelle stap
                    PodcastZacht.zelfGezet(this);
                    js("onFijnVolume", f.niveau() + "," + f.hoogste());
                }
                return true;
            }
            if (spelerOpen && !Cast.active() && FijnVolume.aan(this)) {
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    int[] v = FijnVolume.stapLos(this, dir, e.getRepeatCount() > 0);
                    volAfgevangen = v != null && v[1] > 0;
                    if (volAfgevangen) PodcastZacht.zelfGezet(this);
                    if (volAfgevangen) { js("onFijnVolume", v[0] + "," + v[1]); return true; }
                } else if (volAfgevangen) {
                    if (e.getAction() == android.view.KeyEvent.ACTION_UP) volAfgevangen = false;
                    return true;
                }
            }
            boolean r = super.dispatchKeyEvent(e);
            if (!Cast.active()) { // Android voert de knop zelf uit, iets later: dan pas lezen wat Rene koos
                PodcastZacht.knop();
                h.removeCallbacks(volumeZelf); h.postDelayed(volumeZelf, PodcastZacht.KNOP_LEES_MS);
            }
            if (spelerOpen && !Cast.active() && e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                h.post(() -> { int[] v = FijnVolume.schuif(this); if (v[1] > 0) js("onFijnVolume", v[0] + "," + v[1] + ",1"); });
            }
            return r;
        }
        return super.dispatchKeyEvent(e);
    }

    /** E-reader: lezen op het volle scherm, scherm aan en eigen helderheid; alles terug zodra het boek dicht gaat. */
    @SuppressWarnings("deprecation")
    void ereaderWindow(boolean full, boolean awake, double bright) {
        Window w = getWindow();
        if (awake) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        float b = Double.isNaN(bright) || bright < 0 ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : (float) Math.max(0.01, Math.min(1, bright));
        if (lp.screenBrightness != b) { lp.screenBrightness = b; w.setAttributes(lp); }
        WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            // Vegen vanaf de rand laat de balken even zien; de inhoud blijft buiten de inkeping (cutout)
            if (full) { c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
            else c.show(WindowInsets.Type.systemBars());
        }
        ereaderCutout(full);
    }

    /** Volle scherm boven een inkeping: Android 9–14 laat anders een zwarte strook; nu tekent het papier tot de rand
     *  en houden de balkjes (in de kleur van het papier) de tekst buiten de inkeping. Vanaf 15 doet de insets-listener dit al. */
    private boolean ereaderFull;
    private int barTop;
    void ereaderCutout(boolean full) {
        if (Build.VERSION.SDK_INT >= 35 || topBar == null || full == ereaderFull) return;
        ereaderFull = full;
        Window w = getWindow();
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = full ? android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                : android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        w.setAttributes(lp);
        View root = (View) topBar.getParent();
        if (full) {
            root.setBackgroundColor(barTop);
            root.setOnApplyWindowInsetsListener((v, ins) -> {
                android.view.DisplayCutout c = ins.getDisplayCutout();
                topBar.getLayoutParams().height = c == null ? 0 : c.getSafeInsetTop();
                bottomBar.getLayoutParams().height = c == null ? 0 : c.getSafeInsetBottom();
                v.setPadding(c == null ? 0 : c.getSafeInsetLeft(), 0, c == null ? 0 : c.getSafeInsetRight(), 0);
                topBar.requestLayout(); bottomBar.requestLayout();
                return ins;
            });
        } else {
            root.setOnApplyWindowInsetsListener(null);
            root.setBackground(null);
            topBar.getLayoutParams().height = 0; bottomBar.getLayoutParams().height = 0;
            root.setPadding(0, 0, 0, 0);
            topBar.requestLayout(); bottomBar.requestLayout();
        }
        root.requestApplyInsets();
    }

    /** Thema gewisseld (in de interface): achtergrond van venster, WebView en afdeklaag mee (op de hoofdthread). */
    void themeChanged() {
        int c = Thema.bg(this);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(c));
        if (web != null) web.setBackgroundColor(c);
        coverKleur(c);
    }

    /** Nachtstand gewisseld (de telefoon, of ThemaNacht): bij Systeem hangt de achtergrond daarvan af. */
    @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        try { themeChanged(); } catch (Throwable ignored) { }
    }

    /**
     * Laadanimatie bij het opstarten en opnieuw laden (wens van Rene, 17-12-2026): een draaiend rondje in de kleur van het
     * thema boven de WebView, pas na LAAD_RONDJE_MS (een snelle start toont niets) en weg zodra de pagina klaar is (showUi).
     * Bij een losse app onder zijn pictogram. Vangt geen aanrakingen.
     */
    static final long LAAD_RONDJE_MS = 400;
    private android.widget.ProgressBar laadRondje;

    private android.widget.ProgressBar maakLaadRondje(android.widget.FrameLayout holder) {
        android.widget.ProgressBar p = new android.widget.ProgressBar(this);
        p.setIndeterminate(true);
        p.setClickable(false); p.setFocusable(false);
        p.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        p.setContentDescription(Taal.t(this, "Laden…"));
        p.setVisibility(View.GONE);
        int maat = Math.round(44 * getResources().getDisplayMetrics().density);
        holder.addView(p, new android.widget.FrameLayout.LayoutParams(maat, maat, android.view.Gravity.CENTER));
        return p;
    }

    /** Het rondje tonen als de pagina er na LAAD_RONDJE_MS nog niet is. */
    void laadRondjeStraks() {
        if (laadRondje == null) return;
        h.postDelayed(() -> {
            if (uiReady || laadRondje == null || isFinishing()) return;
            try { laadRondje.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Thema.dark(this) ? 0xFF8CD6C3 : 0xFF185D52)); } catch (Throwable ignored) { }
            android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) laadRondje.getLayoutParams();
            lp.topMargin = soloIcoon != null ? Math.round(100 * getResources().getDisplayMetrics().density) : 0; // onder het pictogram
            laadRondje.setLayoutParams(lp);
            laadRondje.setVisibility(View.VISIBLE);
        }, LAAD_RONDJE_MS);
    }

    /** Pictogram van de losse app bij het opstarten (Solo.taskIcon), tot de tool getekend is; daarna null. */
    private android.graphics.Bitmap soloIcoon;

    /** De afdeklaag in de kleur van het thema; bij het opstarten van een losse app met diens pictogram in het midden. */
    private void coverKleur(int c) {
        if (cover == null) return;
        if (soloIcoon != null) cover.setBackground(Solo.achtergrond(this, c, soloIcoon));
        else cover.setBackgroundColor(c);
    }

    void setBars(String top, String bottom, boolean lightBottom) {
        int t = Color.parseColor(top), b = Color.parseColor(bottom);
        barTop = t;
        if (ereaderFull && topBar.getParent() instanceof View) ((View) topBar.getParent()).setBackgroundColor(t); // zijkanten bij de inkeping
        topBar.setBackgroundColor(t);
        bottomBar.setBackgroundColor(b);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT < 35) {
            w.setStatusBarColor(t);
            w.setNavigationBarColor(b);
        }
        WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            int val = (lightBottom ? WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0)
                    | (isLight(t) ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS : 0);
            c.setSystemBarsAppearance(val, mask);
        }
    }

    private static boolean isLight(int c) {
        return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 160;
    }

    // ---------- toestemmingen & contact kiezen ----------

    String permissionState() {
        try {
            JSONObject o = new JSONObject();
            o.put("call", granted(Manifest.permission.CALL_PHONE));
            o.put("phoneState", granted(Manifest.permission.READ_PHONE_STATE));
            o.put("callLog", granted(Manifest.permission.READ_CALL_LOG));
            o.put("notifications", granted(Manifest.permission.POST_NOTIFICATIONS));
            o.put("installUpdates", getPackageManager().canRequestPackageInstalls());
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    void requestRedialPermissions() {
        if (!PlayPolicy.allows(this, "redial")) return;
        java.util.ArrayList<String> l = new java.util.ArrayList<>();
        l.add(Manifest.permission.CALL_PHONE);
        l.add(Manifest.permission.READ_PHONE_STATE);
        l.add(Manifest.permission.READ_CALL_LOG);
        l.add(Manifest.permission.POST_NOTIFICATIONS);
        java.util.ArrayList<String> need = new java.util.ArrayList<>();
        for (String p : l) if (!granted(p)) need.add(p);
        if (need.isEmpty()) { js("onPermissions", permissionState()); return; }
        requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == MasterContacts.PERMISSION) { masterPickReturned = masterPickUntil != 0 && "perm".equals(masterPickKind); masterContacts.permissionResult(res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED); return; }
        if (req == REQ_CONTACTS) js("onWaChanged", "");
        if (req == REQ_SMS) js("onSmsChanged", "");
        if (req == REQ_CALLS) js("onCallsChanged", "");
        if (req == REQ_CONTACTS_RW) js("onContactsChanged", "");
        if (req == REQ_TR) js("onTrChanged", "");
        if (req == REQ_NOTIF) js("onSettingsChanged", "");
        if (req == REQ_MIC) js("onMusicChanged", "");
        if (req == REQ_SETTINGS) js("onSettingsChanged", "\"\"");
        if (req == REQ_PERMS) js("onPermissions", permissionState());
        if (req == ApparatenBridge.REQ_PERM) { ApparatenJob.ensure(this); js("onApChanged", ""); }
        if (req == REQ_AUTO) { Auto.armPlaces(this); Vpn.armAuto(this); js("onAutoChanged", ""); js("onVpnChanged", ""); }
        if (req == BetalenBridge.REQ_CAM) {
            camAllowed = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            js("onBetalenCamera", camAllowed ? "true" : "false");
        }
        if (req == FacturenBridge.REQ_BON_CAM) {
            camAllowed = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            js("onFacturenBonCamera", camAllowed ? "true" : "false");
        }
        if (req == FeatureBridge.REQ_SCAN_CAM) {
            camAllowed = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED && kluisOk();
            js("onKluisScanCamera", camAllowed ? "true" : "false");
        }
        if (req == VpnBridge.REQ_CAM) {
            camAllowed = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            js("onVpnCamera", camAllowed ? "true" : "false");
        }
        if (req == KlembordBridge.REQ_CAM) {
            camAllowed = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            js("onKlembordCamera", camAllowed ? "true" : "false");
        }
    }

    /** WebView: alleen camera (voor de QR-code van de VPN) en alleen als de app daar net zelf om vroeg. */
    static final class Chrome extends WebChromeClient {
        private final MainActivity a;
        Chrome(MainActivity a) { this.a = a; }
        @Override public void onPermissionRequest(android.webkit.PermissionRequest r) {
            boolean ours = r.getOrigin() != null && "app.renes-tools.local".equals(r.getOrigin().getHost());
            boolean onlyVideo = true;
            for (String res : r.getResources()) onlyVideo &= android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res);
            if (ours && onlyVideo && a.camAllowed) r.grant(new String[]{android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            else r.deny();
        }
    }

    void pickContact() {
        Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try { startActivityForResult(i, REQ_CONTACT); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, Taal.tx(this, "Geen contacten-app gevonden"), Toast.LENGTH_SHORT).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if(req==MasterPhotos.REQUEST){masterPickReturned=masterPickUntil!=0&&res==RESULT_OK&&data!=null&&data.getData()!=null;masterPhotos.result(res,data);return;}
        if(req==MasterContacts.REQUEST){masterPickReturned=masterPickUntil!=0&&"contact".equals(masterPickKind)&&masterContacts.result(res,data);return;}
        if (req == VeiligOpenenBridge.REQ_VEILIG) {
            // het afgeschermde venster is dicht: zodra zijn proces weg is, ook zijn map (cookies, cache, websitegegevens)
            final Context app = getApplicationContext();
            h.postDelayed(() -> new Thread(App.veilig(() -> VeiligOpenenActivity.ruimOp(app)), "veilig-opruimen").start(), 2000);
            return;
        }
        if (req == CpapBridge.REQ_MYAIR) {
            final Uri uri = res == RESULT_OK && data != null ? data.getData() : null;
            if (uri == null) {
                js("onCpapImport", "{\"cancelled\":true}");
                return;
            }
            new Thread(Doorwerken.door("myair-import", () -> {
                try {
                    java.io.InputStream input = getContentResolver().openInputStream(uri);
                    if (input == null) throw new java.io.IOException();
                    JSONObject imported = MyAirImport.read(input);
                    js("onCpapImport", CpapLog.importNights(getApplicationContext(), imported).toString());
                } catch (Throwable e) {
                    js("onCpapImport", "{\"error\":true}");
                }
            }), "myair-import").start();
            return;
        }
        if (req == REQ_SIG_IMG) {
            // Terug uit de eigen kiezer (ook bij annuleren): Stamgegevens hoeft dan niet op slot.
            if ("sig".equals(masterPickKind)) masterPickReturned = masterPickUntil != 0;
            final Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) { js("onSignatureImage", "{\"cancelled\":true}"); return; }
            new Thread(Doorwerken.door("sig-image", () -> {
                String r;
                try (Voortgang v = Voortgang.van(this, "handtekening", 1)) { r = new JSONObject().put("image", PdfSignatureImage.load(this, u, v)).toString(); }
                catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(e instanceof PdfSignatureImage.Fout ? e.getMessage() : "Deze afbeelding kan niet worden geopend") + "}"; }
                js("onSignatureImage", r);
            }), "sig-image").start();
            return;
        }
        if (req == DocLezerBridge.REQ_DOC) { DocLezerBridge.opGekozen(this, res == RESULT_OK && data != null ? data.getData() : null); return; }
        if (req == FotoBridge.REQ_FOTO) { FotoBridge.opGekozen(this, res == RESULT_OK && data != null ? data.getData() : null); return; }
        if (req == FacturenBridge.REQ_BON_IMPORT) {
            java.util.List<Uri> l = new java.util.ArrayList<>();
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) { Uri x = data.getClipData().getItemAt(i).getUri(); if (x != null) l.add(x); }
                else if (data.getData() != null) l.add(data.getData());
            }
            FacturenBridge.bonGekozen(this, l);
            return;
        }
        if (req == BetalenBridge.REQ_BESTAND) { BetalenBridge.opBestand(this, res == RESULT_OK && data != null ? data.getData() : null); return; }
        if (req == REQ_FACT_PDF) {
            final Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) { js("onFacturenToegevoegd", "{\"error\":\"\"}"); return; }
            final String levId = factLevId, levNaam = factLevNaam;
            new Thread(Doorwerken.door("facturen-toevoegen", () -> {
                String r;
                try {
                    String naam = "";
                    try (android.database.Cursor cu = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (cu != null && cu.moveToFirst()) naam = cu.getString(0);
                        if (naam == null) naam = "";
                    } catch (Exception ignored) { }
                    byte[] b;
                    try (Voortgang v = Voortgang.van(this, "factuur", 1)) {
                        try (java.io.InputStream in = v.open(this, u)) { b = Begrensd.lees(in, Facturen.MAX_PDF); }
                        v.stap("verwerken", 0, 0);
                        r = new org.json.JSONObject().put("sha", FacturenDossier.voegToe(this, b, naam, levId, levNaam)).toString();
                    }
                } catch (Throwable e) { r = "{\"error\":" + org.json.JSONObject.quote(WebHaal.kort(e)) + "}"; }
                js("onFacturenToegevoegd", r);
            }), "facturen-toevoegen").start();
            return;
        }
        if (req == REQ_GOOGLE_ACC) {
            String naam = res == RESULT_OK && data != null ? data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME) : null;
            if (naam == null || naam.isEmpty()) { js("onFacturenDrive", "{\"error\":\"Geen account gekozen\"}"); return; }
            FacturenGoogleToestel.koppel(this, naam, googleRechten, (err, wie) -> {
                try { js("onFacturenDrive", (err != null ? new org.json.JSONObject().put("error", err) : new org.json.JSONObject().put("naam", wie)).toString()); } catch (Exception ignored) { }
            });
            return;
        }
        if (req == REQ_FACT_TREE) {
            String fout = "";
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try {
                    getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    Uri oud = Facturen.lokaleMap(this);
                    Facturen.prefs(this).edit().putString("lokaal", data.getData().toString()).apply();
                    if (oud != null && !oud.equals(data.getData())) Facturen.laatMapLos(this, oud);
                } catch (Exception e) { fout = "Deze map kan niet worden gebruikt"; }
            } else fout = "geen";
            js("onFacturenMap", JSONObject.quote(fout));
            return;
        }
        if (req == REQ_TREE || req == REQ_HERSTEL_TREE) {
            final boolean herstel = req == REQ_HERSTEL_TREE;
            if (res == RESULT_OK && data != null && data.getData() != null) {
                String fout = DoelMap.kies(this, data.getData());
                if (!fout.isEmpty()) Toast.makeText(this, Taal.tx(this, fout), Toast.LENGTH_LONG).show();
            }
            js(herstel ? "onHerstelFolder" : "onWaChanged", "");
            return;
        }
        if (req == Lock.REQ_CONFIRM) { bevestigOpen = false; Lock.onConfirmResult(res == RESULT_OK); return; }
        if (req == VpnBridge.REQ_VPN) {
            if (res == RESULT_OK) {
                String r = Vpn.start(getApplicationContext(), vpnPending, "app");
                js("onVpnChanged", r.isEmpty() ? "" : JSONObject.quote(r.equals(Vpn.NO_TUNNEL) ? "Stel eerst een tunnel in" : "Starten lukt niet"));
            } else {
                if (DnsWacht.ID.equals(vpnPending)) DnsWacht.zet(this, false, "geweigerd"); // Servercontrole: zonder toestemming blijft hij uit
                js("onVpnChanged", JSONObject.quote("Zonder toestemming van Android kan de VPN niet aan"));
            }
            return;
        }
        if (req == VpnBridge.REQ_VPN_FILE || req == VpnBridge.REQ_VPN_IMG) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            if (req == VpnBridge.REQ_VPN_FILE) VpnBridge.onFile(this, data.getData()); else VpnBridge.onImage(this, data.getData());
            return;
        }
        if (req == REQ_HOME) { js("onHomeRole", ""); return; }
        if (req == REQ_CHECKIN_SAVE) {
            final byte[] klaar = checkinKlaar; final int n = checkinAantal; checkinKlaar = null;
            final Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            final Context c = getApplicationContext();
            if (u == null) return; // kiezer weggetikt
            if (klaar == null) { js("onCheckinExport", CheckinStore.err(Taal.tx(c, Taal.T("Dat lukte niet. Probeer het nog een keer."))).toString()); return; }
            new Thread(() -> {
                String r;
                try (java.io.OutputStream out = c.getContentResolver().openOutputStream(u, "wt")) {
                    if (out == null) throw new java.io.IOException("geen uitvoer");
                    out.write(klaar); out.flush();
                    App.log(c, "CHECKIN", "csv: " + n);
                    r = "{\"n\":" + n + "}";
                } catch (Throwable e) { App.log(c, "CHECKIN", "csv mislukt: " + e.getClass().getSimpleName()); r = CheckinStore.err(Taal.tx(c, Taal.T("Opslaan lukt niet"))).toString(); }
                js("onCheckinExport", r);
            }, "checkin-csv").start();
            return;
        }
        if (req == REQ_OPML_OPEN || req == REQ_OPML_SAVE) {
            final String soort = opmlSoort; final byte[] klaar = opmlKlaar; opmlKlaar = null;
            final Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            final boolean lezen = req == REQ_OPML_OPEN;
            final Context c = getApplicationContext();
            if (u == null) { js("onOpml", OpmlWerk.antwoord(soort, lezen, 0, 0, 0, "geannuleerd")); return; }
            // het venster is tijdens het kiezen opnieuw gemaakt: niet stil blijven
            if (soort == null || (!lezen && klaar == null)) { js("onOpml", OpmlWerk.antwoord(soort, lezen, 0, 0, 0, Taal.tx(c, Taal.T("Dat lukte niet. Probeer het nog een keer.")))); return; }
            if (lezen) js("onOpmlBezig", JSONObject.quote(soort));
            if (lezen && "podcasts".equals(soort)) { // eerst het aantal tonen, pas na een ja toevoegen
                opmlRegels = null;
                new Thread(Doorwerken.door("opml", () -> {
                    try {
                        final java.util.List<Opml.Regel> regels = OpmlWerk.inlezen(c, u);
                        final int[] n = OpmlWerk.telPodcasts(c, regels);
                        final String v = OpmlWerk.voorbeeld(soort, n), niets = OpmlWerk.antwoord(soort, true, 0, n[1], 0, null);
                        h.post(() -> {
                            MainActivity m = live != null ? live : this;
                            if (n[0] > 0) { m.opmlRegels = regels; m.js("onOpmlVoorbeeld", v); }
                            else m.js("onOpml", niets); // niets nieuws: meteen de uitkomst
                        });
                    } catch (Throwable e) { (live != null ? live : this).js("onOpml", OpmlWerk.antwoord(soort, true, 0, 0, 0, Taal.tx(c, OpmlWerk.melding(e, Taal.T("Het bestand is niet te lezen"))))); }
                }), "opml").start();
                return;
            }
            new Thread(Doorwerken.door("opml", () -> {
                String r;
                try { r = lezen ? OpmlWerk.lees(c, soort, u) : OpmlWerk.bewaar(c, soort, u, klaar); }
                catch (Throwable e) { r = OpmlWerk.antwoord(soort, lezen, 0, 0, 0, Taal.tx(c, OpmlWerk.melding(e, lezen ? Taal.T("Het bestand is niet te lezen") : Taal.T("Opslaan lukt niet")))); }
                js("onOpml", r);
            }), "opml").start();
            return;
        }
        if (req == REQ_IMPORT) {
            final String kind = importKind;
            if (res != RESULT_OK || data == null || data.getData() == null || kind == null) return;
            final Uri u = data.getData();
            if ("archive".equals(kind)) { pendingArchive = u; Secure.forget(); js("onArchivePicked", ""); return; }
            new Thread(Doorwerken.door("restore-preview", () -> {
                String r;
                try (Voortgang v = Voortgang.van(this, "terugzetten", 1)) {
                    if (HerstelLos.BUSY.get()) throw new Exception("Er wordt al teruggezet; even geduld");
                    v.stap("verwerken", 0, 0);
                    r = Restore.preview(getApplicationContext(), kind, u).toString();
                }
                catch (Throwable e) {
                    try { r = new JSONObject().put("error", e.getMessage() == null ? "Bestand niet te lezen" : e.getMessage()).toString(); }
                    catch (Exception e2) { r = "{\"error\":\"Bestand niet te lezen\"}"; }
                }
                js("onRestorePreview", r);
            }), "restore-preview").start();
            return;
        }
        if (req == REQ_PDF_VIEW) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            try { startActivity(new Intent(this, PdfViewActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { }
            return;
        }
        if (req == REQ_KLUIS_SAVE) {
            final String id = kluisSaveId; final int version = kluisSaveVersion; kluisSaveId = "";
            if (res != RESULT_OK || data == null || data.getData() == null || id.isEmpty()) return;
            final Uri to = data.getData();
            new Thread(Doorwerken.door("kluis-opslaan", () -> {
                String r = "✓ Opgeslagen";
                java.io.File tmp = new java.io.File(getCacheDir(), "kluistmp-" + Kluis.newId() + ".tmp"); // niet in de kijkmap (die kan intussen leeg)
                try {
                    if (!kluisOk()) throw new Exception("De kluis is weer op slot");
                    Kluis.decryptTo(getApplicationContext(), id, version, tmp);
                    try (java.io.InputStream in = new java.io.FileInputStream(tmp); java.io.OutputStream o = getContentResolver().openOutputStream(to, "w")) {
                        if (o == null) throw new Exception("Opslaan lukt niet");
                        byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
                    }
                } catch (Throwable e) { r = e.getMessage() == null ? "Opslaan lukt niet" : e.getMessage(); }
                finally { tmp.delete(); }
                js("onKluisChanged", org.json.JSONObject.quote(r));
            }), "kluis-opslaan").start();
            return;
        }
        if (req == REQ_CMP) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            final Uri u = data.getData(); final int slot = cmpPickSlot; final PdfCompare store = cmp;
            new Thread(Doorwerken.door("vergelijken-kiezen", () -> {
                String r;
                try (Voortgang v = Voortgang.van(this, "vergelijken", 1)) {
                    java.io.File f = store.work(getApplicationContext());
                    v.stap("lezen", 0, 0);
                    PdfTools.copy(getApplicationContext(), u, f, PdfCompare.MAX_BYTES);
                    r = store.set(slot, f, PdfTools.base(PdfTools.displayName(getApplicationContext(), u)), "", 0).put("slot", slot).toString();
                } catch (Throwable e) { r = PdfTools.err(e); }
                if (store == cmp) js("onCmp", r);
            }), "vergelijken-kiezen").start();
            return;
        }
        if (req == REQ_ID_COPY) {
            final IdCopy store = idPickStore; final String session = idPickSession; idPickStore = null;
            if (store == null || store != idCopy || !idScreen) return;
            final java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount() && i <= IdCopy.MAX_PAGES; i++) uris.add(data.getClipData().getItemAt(i).getUri());
                else if (data.getData() != null) uris.add(data.getData());
            }
            new Thread(Doorwerken.door("id-copy-pick", () -> {
                String result;
                try (Voortgang v = Voortgang.van(this, "idkopie", uris.size())) { result = store.add(getApplicationContext(), uris, v).put("session", session).toString(); }
                catch (Throwable e) { result = PdfTools.err(e); }
                try { result = new org.json.JSONObject(result).put("session", session).toString(); } catch (Exception ignored) { }
                if (store == idCopy && idScreen) js("onIdCopyPicked", result);
            }), "id-copy-pick").start();
            return;
        }
        if (req == REQ_PDF_IMG || req == REQ_PDF_FILE || req == REQ_PDF_SAVE || req == REQ_PDF_DOC) {
            if (res != RESULT_OK || data == null) return;
            final java.util.ArrayList<Uri> us = new java.util.ArrayList<>();
            if (data.getClipData() != null) for (int k = 0; k < data.getClipData().getItemCount(); k++) us.add(data.getClipData().getItemAt(k).getUri());
            else if (data.getData() != null) us.add(data.getData());
            if (us.isEmpty()) return;
            final Context app = getApplicationContext();
            final String saveName = pdfSaveName != null ? pdfSaveName : getSharedPreferences("pdf", MODE_PRIVATE).getString("saveName", null);
            new Thread(Doorwerken.door("pdf-pick", () -> {
                // Opslaan als schrijft alleen weg; bij toevoegen de balk onderin (bestand 2 van 5 …).
                try (Voortgang v = req == REQ_PDF_SAVE ? Voortgang.GEEN : Voortgang.van(this, "pdf", us.size())) { js("onPdf", FeatureBridge.pdfResult(app, req, us, saveName, v)); }
                catch (Throwable e) { js("onPdf", PdfTools.err(e)); }
            }), "pdf-pick").start();
            return;
        }
        if (req == EreaderBridge.REQ_BOOK) {
            if (res == RESULT_OK && data != null && data.getData() != null) EreaderBridge.picked(this, data.getData());
            else js("onEreaderImport", "{\"cancelled\":true}");
            return;
        }
        if (req == BankBridge.REQ_BANK) {
            Bank.picking = false;
            java.util.List<Uri> us = new java.util.ArrayList<>();
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount() && i < 50; i++) us.add(data.getClipData().getItemAt(i).getUri());
                else if (data.getData() != null) us.add(data.getData());
            }
            if (us.isEmpty()) { js("onBankImport", "{\"cancelled\":true}"); return; }
            BankBridge.onPicked(this, us, bankWis);
            return;
        }
        if (req == REQ_KLUIS) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            final Uri u = data.getData();
            new Thread(Doorwerken.door("kluis-add", () -> {
                String r;
                try (Voortgang v = Voortgang.van(this, "kluis", 1)) { if (!kluisOk()) throw new Exception("De kluis is weer op slot"); Kluis.add(getApplicationContext(), u, v); r = "ok"; }
                catch (Throwable e) { r = e instanceof OutOfMemoryError ? "Bestand is te groot" : e.getMessage() == null ? "Toevoegen lukt niet" : e.getMessage(); }
                js("onKluisChanged", JSONObject.quote(r));
            }), "kluis-add").start();
            return;
        }
        if (req == REQ_RECTREE) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                // Boommap omzetten naar een gewoon pad (de app heeft toegang tot alle bestanden).
                try {
                    if (!"com.android.externalstorage.documents".equals(data.getData().getAuthority()))
                        throw new Exception("geen gewone map");
                    String tid = DocumentsContract.getTreeDocumentId(data.getData());
                    int c = tid.indexOf(':');
                    String vol = c < 0 ? tid : tid.substring(0, c), rel = c < 0 ? "" : tid.substring(c + 1);
                    File base = "primary".equals(vol) ? android.os.Environment.getExternalStorageDirectory() : new File("/storage/" + vol);
                    File dir = rel.isEmpty() ? base : new File(base, rel);
                    if (dir.isDirectory()) Transcribe.prefs(this).edit().putString("folder", dir.getAbsolutePath()).apply();
                    else Toast.makeText(this, Taal.tx(this, "Deze map kan niet worden gebruikt"), Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(this, Taal.tx(this, "Deze map kan niet worden gebruikt"), Toast.LENGTH_LONG).show();
                }
            }
            js("onTrChanged", "");
            return;
        }
        if (req != REQ_CONTACT || res != RESULT_OK || data == null || data.getData() == null) return;
        try (Cursor c = getContentResolver().query(data.getData(), new String[]{
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                JSONObject o = new JSONObject();
                o.put("number", c.getString(0));
                o.put("name", c.getString(1));
                js("onContactPicked", o.toString());
            }
        } catch (Exception e) {
            Toast.makeText(this, Taal.tx(this, "Contact lezen lukt niet"), Toast.LENGTH_SHORT).show();
        }
    }

    static boolean hasFilesAccess(Context c) {
        return android.os.Environment.isExternalStorageManager();
    }

    void requestFilesAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    void pickBackupFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try { startActivityForResult(i, REQ_TREE); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, Taal.tx(this, "Mappenkiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
    }

    void openAppSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    void openInstallSettings() {
        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
    }

    /** Serveert foto's uit de WhatsApp-map en de meegeleverde kaartbibliotheek aan de WebView. */
    static final class MediaClient extends WebViewClient {
        private final Context ctx;
        private final Activity act;
        MediaClient(Activity c) { act = c; ctx = c.getApplicationContext(); }

        /** Weergaveproces gestopt (vastgelopen of door Android opgeruimd): scherm opnieuw opbouwen i.p.v. de hele app (en de radio) te laten vallen. */
        @Override
        public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
            if (act instanceof MainActivity) ((MainActivity) act).web = null;
            return Weergave.gestopt(act, v, d, "APP"); // kern: logregel, WebView weg, venster opnieuw opbouwen
        }

        /** De app-pagina mag nooit naar een andere site: die zou de Android-brug krijgen. Externe links gaan naar de browser. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (u != null && "app.renes-tools.local".equals(u.getHost()) && "https".equals(u.getScheme())) return false;
            if (u != null && req.isForMainFrame() && ("https".equals(u.getScheme()) || "http".equals(u.getScheme()))) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
            }
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (u == null || !"app.renes-tools.local".equals(u.getHost()) || u.getPath() == null) return null;
            String path = u.getPath();
            // Kaartbibliotheek (Leaflet) uit de meegeleverde assets
            if (path.startsWith("/vendor/")) {
                String name = path.substring("/vendor/".length());
                if (name.contains("/") || name.contains("..")) return notFound();
                try {
                    String mime = name.endsWith(".css") ? "text/css" : name.endsWith(".js") ? "application/javascript" : "application/octet-stream";
                    return new WebResourceResponse(mime, "utf-8", ctx.getAssets().open("vendor/" + name));
                } catch (Exception e) { return notFound(); }
            }
            if ("/art".equals(path)) return art(u.getQueryParameter("u"));
            if (!path.startsWith("/wa-media/")) return null;
            try {
                File root = null;
                for (WaBackup.Source s : WaBackup.sources()) if ("WhatsApp".equals(s.name) && s.dir != null) root = s.dir;
                if (root == null) return notFound();
                File media = new File(root, "Media").getCanonicalFile();
                File f = new File(root, Uri.decode(u.getPath().substring("/wa-media/".length()))).getCanonicalFile();
                if (!f.getPath().startsWith(media.getPath() + File.separator) || !f.isFile()) return notFound();
                String ext = MimeTypeMap.getFileExtensionFromUrl(f.getName());
                String mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(java.util.Locale.ROOT));
                // Alleen plaatjes (geen svg): een html-bestand uit WhatsApp mag nooit als pagina met de app-brug openen
                if (mime == null || !mime.startsWith("image/") || mime.contains("svg")) return notFound();
                WebResourceResponse r = new WebResourceResponse(mime, null, new java.io.FileInputStream(f));
                java.util.Map<String, String> hd = new java.util.HashMap<>();
                hd.put("X-Content-Type-Options", "nosniff");
                hd.put("Content-Security-Policy", "default-src 'none'; sandbox");
                r.setResponseHeaders(hd);
                return r;
            } catch (Exception e) {
                return notFound();
            }
        }

        /** Hoesjes en logo's voor de speler uit de eigen cache van Art (verkleind, op de telefoon): hier geen netwerk. Is het
         *  er nog niet, dan 404; de interface vraagt het dan op met playerArt en probeert het daarna nog eens. Alleen wat
         *  Art zelf schreef (PNG of JPEG; het bestand heet naar de hash van het adres, dus geen pad van buitenaf). */
        private WebResourceResponse art(String url) {
            try {
                File f = Art.file(ctx, url);
                if (f == null) return notFound();
                byte[] head = new byte[4];
                int n;
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { n = in.read(head); }
                String mime = ArtBestand.mime(head, n);
                if (mime == null) return notFound();
                WebResourceResponse r = new WebResourceResponse(mime, null, new java.io.FileInputStream(f));
                java.util.Map<String, String> hd = new java.util.HashMap<>();
                hd.put("X-Content-Type-Options", "nosniff");
                hd.put("Content-Security-Policy", "default-src 'none'; sandbox");
                r.setResponseHeaders(hd);
                return r;
            } catch (Exception e) {
                return notFound();
            }
        }

        private static WebResourceResponse notFound() {
            WebResourceResponse r = new WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
            r.setStatusCodeAndReasonPhrase(404, "Not found");
            return r;
        }
    }
}
