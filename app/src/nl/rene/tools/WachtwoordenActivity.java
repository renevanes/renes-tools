package nl.rene.tools;

import nl.rene.kern.LijstPagina;
import nl.rene.kern.Regio;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.Gravity;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.AutoCompleteTextView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/**
 * De wachtwoordmanager van Tools (wens van Rene, 14-12-2026: "een normale wachtwoordmanager" onder de tegel
 * Wachtwoordkluis). Opent met de schermvergrendeling (keuze van Rene) en toont de eigen kluis ({@link WachtwoordKluis}):
 * zoeken, bekijken, kopiëren, 2FA-codes, toevoegen, bewerken en weghalen, met een wachtwoordgenerator. KeePass en
 * Bitwarden vullen de kluis aan (Importeren); Bitwarden ook vanzelf na elke sync als Rene dat aanzet. De tegel Wachtwoordkluis
 * opent dit venster meteen; KeePass kiezen en Bitwarden koppelen gaan vanuit Importeren naar hun eigen venster (BRON),
 * zonder nog een keer de schermvergrendeling (WachtwoordVrijgave).
 * FLAG_SECURE, geen autofill of contentcapture; alles alleen in het geheugen van dit venster, op slot na 5 minuten niets
 * doen of zodra het uit beeld gaat (beide in te stellen bij Beveiliging, {@link WachtwoordInstellingen}).
 */
public final class WachtwoordenActivity extends Activity {
    private static final int CONFIRM = 151;
    private static final long SESSION_MS = 5 * 60_000;
    final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable slot = this::finish;
    final Object TIK = new Object();
    private static final int OPNIEUW = 152;
    /** Hoe lang een half bewerkt item blijft staan als Rene even naar een andere app gaat (bijv. om een 2FA-sleutel te kopiëren). */
    private static final long BEWERK_PAUZE_MS = 3 * 60_000;
    /** Een bronvenster (KeePass kiezen, Bitwarden koppelen) dat dit venster zelf opent. */
    private static final int BRON = 153;
    /** Hoe lang dit venster (verborgen) blijft staan terwijl een bronvenster open is. */
    private static final long BRON_MS = SESSION_MS;
    /** Sluit dit venster als Rene een bronvenster verlaat (WachtwoordVrijgave.verlaten). */
    private final Runnable bronWeg = () -> h.post(() -> { if (this.inBron) finish(); });
    private boolean inBron;
    /** Een export van Bitwarden kiezen (de bestandskiezer van Android). */
    private static final int EXPORT = 154;
    /** Zo kort weg in de bestandskiezer en dan Annuleren: geen nieuwe schermvergrendeling nodig. */
    private static final long EXPORT_KORT_MS = 2 * 60_000;
    private long exportSinds;
    /** De gekozen export (nog versleuteld) terwijl Rene het wachtwoord invult; weg bij sluiten. */
    private JSONObject exportRoot;
    /** Gekozen export die wacht op de schermvergrendeling (de kiezer stond te lang open). */
    private Uri exportWacht;
    /** De meldingsregel van Importeren (voor het lezen van een export). */
    private TextView bronM;
    private String bronSoort;
    private long kpVoor;
    /** Duurt het openen van de kluis langer, dan zegt het venster waarop Rene wacht. */
    private static final long LAAD_TEKST_MS = 700;
    boolean en;
    private boolean confirmed, busy, geteld, bewerken, gepauzeerd, vraagt, sluitNa;
    /** Even naar een andere app (instelling evenWegSec): tot wanneer terugkomen zonder ontgrendelen mag (elapsedRealtime; 0 = niet). */
    private long evenTot;
    /** Mag dit scherm even verborgen blijven staan? Alleen de lijst en een geopend item (nooit een scherm met een wachtwoordvraag). */
    private boolean evenMag;
    private int schrijvers;
    private LinearLayout inhoud;
    WachtwoordKluis kluis;
    private String zoek = "";
    private int lijstPositie, lijstOffset;
    private AlertDialog wijzigingsVraag;
    /** Wat terug doet op dit scherm (null = sluiten). */
    Runnable terug;
    private TextView getoond;
    /** De Authenticator (zelfde kluis, eigen schermen); {@link #authNu} = de lijst is nu die van de Authenticator. */
    private final WachtwoordAuth auth = new WachtwoordAuth(this);
    boolean authNu;
    final WachtwoordDelen delen = new WachtwoordDelen(this);
    /** Het venster dat als laatste ontgrendeld is: een ouder, verborgen venster sluit dan (het zou een oude kluis kunnen bewaren). */
    private static java.lang.ref.WeakReference<WachtwoordenActivity> laatste;
    /** Een kiezer, de scanner of afdrukken vanuit dit venster (zie {@link #weg}). */
    private static final int KIEZER = 155;
    private java.util.function.Consumer<Intent> naKiezer;
    /** Wat er na de schermvergrendeling nog moet gebeuren (de kiezer stond te lang open). */
    private Runnable naOpnieuw;
    /** Uitkomsten van werk op een draad die binnenkwamen terwijl dit venster verborgen was (zie {@link #alsOpen}). */
    private final java.util.ArrayDeque<Runnable> wachtend = new java.util.ArrayDeque<>();
    /** Een import wordt bewaard: de kluis in het geheugen is zolang nog de oude. */
    private boolean importBewaart;
    private boolean afdrukken;
    private int lengte = 20;
    private boolean genCijfers = true, genTekens = true;
    private Runnable meterNu;
    int bg, card, ink, muted, primary, onPrimary;
    String tr(String nl, String engels) { return en ? engels : nl; }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) { finish(); return; }
        en = getIntent().getBooleanExtra("en", false);
        authNu = getIntent().getBooleanExtra("auth", false);
        // Tot de kluis er staat: de kleur van het thema, en als losse app het pictogram van de tool (wens van Rene, 27-12-2026:
        // nooit eerst een ander scherm)
        palette();
        getWindow().setBackgroundDrawable(Solo.achtergrond(this, bg, getIntent().getBooleanExtra("los", false) ? Solo.inRecent(this, getIntent()) : null));
        balken();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setRecentsScreenshotEnabled(false);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                (android.window.OnBackInvokedCallback) this::terugKnop);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null || !km.isDeviceSecure() ? null
                : km.createConfirmDeviceCredentialIntent(naam(), authNu ? tr("Ontgrendel je telefoon voor je codes", "Unlock your phone for your codes")
                        : tr("Ontgrendel je telefoon voor je wachtwoorden", "Unlock your phone for your passwords"));
        if (confirm == null) { Toast.makeText(this, tr("Stel eerst een schermvergrendeling in.", "Set up a screen lock first."), Toast.LENGTH_LONG).show(); finish(); return; }
        startActivityForResult(confirm, CONFIRM);
    }

    /**
     * De losse app (vanuit SoloActivity, die daarna sluit). Staat dit venster nog verborgen in dezelfde taak (even naar een
     * andere app, half bewerkt, een kiezer open), dan komt dat vanzelf terug; anders een nieuw venster in plaats van het oude.
     */
    static void openLos(Activity a, boolean auth) {
        WachtwoordenActivity w = laatste == null ? null : laatste.get();
        if (w != null && w.getTaskId() == a.getTaskId() && w.komtTerug()) return;
        Intent van = a.getIntent();
        a.startActivity(new Intent(a, WachtwoordenActivity.class).putExtra("en", nl.rene.kern.Taal.en(a)).putExtra("auth", auth).putExtra("los", true)
                .putExtra("label", van.getStringExtra("label")).putExtra("color", van.getStringExtra("color")).putExtra("glyph", van.getStringExtra("glyph"))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    /** Gaat dit verborgen venster gewoon verder als het weer in beeld komt (onRestart)? */
    private boolean komtTerug() {
        return confirmed && !vraagt && kluis != null && !isFinishing() && !isDestroyed()
                && (inBron || gepauzeerd || WachtwoordInstellingen.opTijdTerug(evenTot, SystemClock.elapsedRealtime()));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == KIEZER) { terugVanKiezer(resultCode == RESULT_OK ? data == null ? new Intent() : data : null); return; }
        if (requestCode == EXPORT) {
            inBron = false;
            Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            boolean kort = SystemClock.elapsedRealtime() - exportSinds < EXPORT_KORT_MS;
            if (kluis != null && nogOpen() && kort) {
                h.removeCallbacks(slot);
                if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
                wacht();
                if (uri != null) exportLezen(uri); else bronnen();
                weerOpen();
            } else {
                // Lang weg in de kiezer: eerst weer de schermvergrendeling, dan pas het bestand lezen.
                exportWacht = uri;
                gepauzeerd = true;
                opnieuwVragen();
            }
            return;
        }
        if (requestCode == BRON) {
            inBron = false;
            WachtwoordVrijgave.bijVerlaten(null);
            WachtwoordVrijgave.neem(null, 0); // niet gebruikt = weg
            if (resultCode == RESULT_OK && kluis != null && nogOpen()) {
                h.removeCallbacks(slot);
                if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
                wacht();
                naBron();
                weerOpen();
            } else {
                // Weggegaan uit het bronvenster (andere app, scherm uit): eerst weer de schermvergrendeling.
                gepauzeerd = true;
                opnieuwVragen();
            }
            return;
        }
        if (requestCode == OPNIEUW) {
            vraagt = false;
            if (resultCode != RESULT_OK || !secure() || kluis == null) { finish(); return; }
            gepauzeerd = false;
            h.removeCallbacks(slot);
            if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
            wacht();
            Uri bestand = exportWacht;
            exportWacht = null;
            Runnable na = naOpnieuw;
            naOpnieuw = null;
            if (bestand != null) exportLezen(bestand); else if (na != null) na.run();
            weerOpen();
            return;
        }
        if (requestCode != CONFIRM) return;
        if (resultCode != RESULT_OK || !secure()) { finish(); return; }
        confirmed = true;
        WachtwoordenActivity eerder = laatste == null ? null : laatste.get();
        if (eerder != null && eerder != this) eerder.finish();
        laatste = new java.lang.ref.WeakReference<>(this);
        WachtwoordKluis.geopend(true);
        geteld = true;
        wacht();
        laden();
    }

    /** Op slot na de ingestelde tijd niets doen (WachtwoordInstellingen.slotMin). */
    void wacht() {
        h.removeCallbacks(slot);
        h.postDelayed(slot, Math.max(auth.minMin(), WachtwoordInstellingen.slotMin(this)) * 60_000L);
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        if (confirmed) wacht();
    }

    @Override public void onBackPressed() { terugKnop(); }

    private void terugKnop() {
        if (terug != null) terug.run();
        else finish();
    }

    private AlertDialog importVenster;
    private byte[] importSleutel;
    private boolean importDicht;
    private long importSessie;

    private synchronized void wisImportSleutel() {
        if (importSleutel != null) Arrays.fill(importSleutel, (byte) 0);
        importSleutel = null;
    }

    private synchronized long importSessie() { return importSessie; }

    private synchronized void houdImportSleutel(byte[] sleutel, long sessie) {
        if (importDicht || importSessie != sessie) return;
        wisImportSleutel();
        importSleutel = sleutel.clone();
    }

    private synchronized void vervalImportSessie() {
        importSessie++;
        wisImportSleutel();
    }

    private void sluitImportVenster() {
        AlertDialog venster = importVenster;
        importVenster = null;
        if (venster != null) venster.dismiss();
        wisImportSleutel();
    }

    @Override protected void onStop() {
        super.onStop();
        sluitWijzigingsVraag();
        vervalImportSessie();
        sluitImportVenster();
        if (!confirmed || vraagt) return;
        if (inBron && kluis != null && !isFinishing()) {
            // Een bronvenster van dit venster ligt erover: verborgen laten staan tot het terugkomt.
            verberg();
            if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
            h.removeCallbacks(slot);
            h.postDelayed(slot, BRON_MS);
            return;
        }
        long even = evenWegMs();
        evenTot = even > 0 ? SystemClock.elapsedRealtime() + even : 0;
        if (bewerken && kluis != null && !isFinishing()) {
            // Half bewerkt: verbergen en even laten staan; terug = eerst opnieuw ontgrendelen.
            gepauzeerd = true;
            if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
            h.removeCallbacks(slot);
            h.postDelayed(slot, Math.max(BEWERK_PAUZE_MS, even));
            return;
        }
        if (evenTot > 0) {
            // Even naar een andere app (alleen als Rene dat instelde): verborgen, en na die tijd alsnog dicht.
            if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
            verberg();
            h.removeCallbacks(slot);
            h.postDelayed(slot, even);
            return;
        }
        finish();
    }

    /** Hoe lang dit venster nu verborgen mag blijven staan (ms); 0 = meteen op slot: niet ingesteld, een ander scherm, er loopt
     *  een import, of het scherm ging uit of op slot. */
    private long evenWegMs() {
        if (kluis == null || isFinishing()) return 0;
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        return WachtwoordInstellingen.evenWeg(evenMag || bewerken, busy, pm != null && pm.isInteractive() && secure(),
                WachtwoordInstellingen.lees(this, WachtwoordInstellingen.EVEN_WEG));
    }

    @Override protected void onResume() {
        super.onResume();
        // Het afdrukvenster kan doorzichtig zijn: dan is dit venster niet gestopt en komt er geen onRestart.
        if (afdrukken) { afdrukken = false; terugVanKiezer(null); }
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (afdrukken) { afdrukken = false; terugVanKiezer(null); return; } // afdrukken geeft geen uitkomst terug
        if (inBron) return; // de uitkomst van het bronvenster beslist (onActivityResult)
        long tot = evenTot;
        evenTot = 0;
        if (tot > 0 && !vraagt) {
            if (WachtwoordInstellingen.opTijdTerug(tot, SystemClock.elapsedRealtime()) && nogOpen()) {
                gepauzeerd = false;
                if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
                wacht();
                weerOpen();
                return;
            }
            if (!gepauzeerd) { finish(); return; }
        }
        opnieuwVragen();
    }

    private String naam() { return authNu ? "Authenticator" : tr("Wachtwoorden", "Passwords"); }

    /**
     * Opent een kiezer of de scanner vanuit dit venster: het blijft zolang verborgen staan (zoals bij een bronvenster) en
     * {@code daarna} krijgt de uitkomst (alleen als er iets gekozen is).
     */
    void weg(Intent i, java.util.function.Consumer<Intent> daarna) {
        if (busy || inBron || !nogOpen()) return;
        inBron = true;
        naKiezer = daarna;
        exportSinds = SystemClock.elapsedRealtime();
        WachtwoordVrijgave.bijVerlaten(bronWeg);
        try { startActivityForResult(i, KIEZER); }
        catch (Exception e) {
            inBron = false; naKiezer = null;
            WachtwoordVrijgave.bijVerlaten(null);
            toast(tr("Dat venster kan niet worden geopend.", "That window could not be opened."));
        }
    }

    /** Naar het afdrukvenster van Android; dat geeft geen uitkomst, dus terugkomen (onRestart) is genoeg. */
    boolean afdrukken() {
        if (busy || inBron || !nogOpen()) return false;
        inBron = true; afdrukken = true; naKiezer = null;
        exportSinds = SystemClock.elapsedRealtime();
        return true;
    }

    void afdrukkenMislukt() { inBron = false; afdrukken = false; weerOpen(); }

    /** Terug uit de kiezer, de scanner of het afdrukvenster ({@code data} = null: niets gekozen). */
    private void terugVanKiezer(Intent data) {
        inBron = false;
        WachtwoordVrijgave.bijVerlaten(null);
        java.util.function.Consumer<Intent> na = naKiezer;
        naKiezer = null;
        Runnable r = na == null || data == null ? null : () -> na.accept(data);
        if (kluis != null && nogOpen() && SystemClock.elapsedRealtime() - exportSinds < EXPORT_KORT_MS) {
            if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
            wacht();
            if (r != null) r.run();
            weerOpen();
            return;
        }
        // Lang weg: eerst weer de schermvergrendeling, daarna pas verder met wat er gekozen is.
        naOpnieuw = r;
        gepauzeerd = true;
        opnieuwVragen();
    }

    /**
     * De uitkomst van werk op een draad: meteen als dit venster open staat. Is het verborgen (even weg, of er wordt om de
     * schermvergrendeling gevraagd), dan pas na het ontgrendelen: een nieuw scherm zou anders al te zien zijn. Ook niet
     * terwijl een import bewaard wordt: dan ging de uitkomst in de oude kluis.
     */
    void alsOpen(Runnable r) {
        if (kluis == null || isFinishing() || isDestroyed()) return;
        wachtend.add(r);
        weerOpen();
    }

    /** Dit venster is weer te zien (of was dat al): wat er intussen klaar kwam, op volgorde. Als laatste, na een nieuw scherm. */
    private void weerOpen() {
        while (!wachtend.isEmpty() && !gepauzeerd && !vraagt && !inBron && evenTot == 0 && !importBewaart) {
            if (!nogOpen()) { finish(); return; }
            wachtend.poll().run();
        }
    }

    /** De lijst van de Authenticator: mag even verborgen blijven staan (instelling evenWegSec), net als de gewone lijst. */
    void magEvenWeg() { evenMag = true; }

    /** Een half ingevuld scherm van de Authenticator: even weg om iets te kopiëren kan, terug = opnieuw ontgrendelen. */
    void houdVast() { bewerken = true; }

    /** Er loopt nog een bewaren (dan staat de nieuwste kluis nog niet op schijf). */
    synchronized boolean bewaart() { return schrijvers > 0; }

    /** Na een pauze: eerst opnieuw de schermvergrendeling. */
    private void opnieuwVragen() {
        if (!gepauzeerd || vraagt) return;
        if (kluis == null) { finish(); return; }
        h.removeCallbacks(slot); // de vraag zelf mag de tijd kosten die hij kost
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null || !km.isDeviceSecure() ? null
                : km.createConfirmDeviceCredentialIntent(naam(), tr("Ontgrendel je telefoon om verder te gaan", "Unlock your phone to continue"));
        if (confirm == null) { finish(); return; }
        vraagt = true;
        startActivityForResult(confirm, OPNIEUW);
    }

    @Override public void finish() {
        dicht();
        super.finish();
    }

    @Override protected void onDestroy() {
        dicht();
        super.onDestroy();
    }

    private void sluitWijzigingsVraag() {
        if (wijzigingsVraag != null) {
            wijzigingsVraag.dismiss();
            wijzigingsVraag = null;
        }
    }

    private void dicht() {
        sluitWijzigingsVraag();
        gelijkeTitels.clear();
        zoek = ""; filter = "alles"; hier = ""; boomOpen.clear();
        resetLijstPositie();
        synchronized (this) { importDicht = true; }
        vervalImportSessie();
        sluitImportVenster();
        h.removeCallbacksAndMessages(null);
        verberg();
        kluis = null;
        WachtwoordScanActivity.neem(); // een gescande code die niemand meer ophaalt
        exportRoot = null;
        exportWacht = null;
        naOpnieuw = null; naKiezer = null;
        wachtend.clear();
        auth.vergeet();
        delen.vergeet();
        letOpVan = null; letOp = new java.util.HashSet<>();
        kies = null;
        if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
        synchronized (this) {
            if (!geteld) return;
            geteld = false;
            // Pas als het laatste bewaren klaar is mag de achtergrond weer samenvoegen.
            if (schrijvers > 0) sluitNa = true;
            else WachtwoordKluis.geopend(false);
        }
    }

    private boolean secure() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure() && !km.isDeviceLocked();
    }

    boolean nogOpen() { return confirmed && kluis != null && !isFinishing() && !isDestroyed() && secure(); }

    // ---------- opbouw ----------

    /** Een kop voor TalkBack. */
    static void kopje(View v) { v.setAccessibilityHeading(true); }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void palette() {
        boolean dark = Thema.dark(this);
        bg = dark ? (Thema.amoled(this) ? Color.BLACK : Thema.BG_DARK) : Thema.BG_LIGHT;
        card = dark ? 0xFF192024 : Color.WHITE;
        ink = dark ? 0xFFE7ECEF : 0xFF1C2428;
        muted = dark ? 0xFFB1BCC3 : 0xFF576169;
        primary = dark ? 0xFF8CD6C3 : 0xFF185D52;
        onPrimary = dark ? 0xFF073C31 : Color.WHITE;
    }

    WachtwoordLijst.Stijl stijl() { return new WachtwoordLijst.Stijl(ink, muted, card, primary, onPrimary, en); }

    /** De balken van Android in de kleur van het scherm. */
    private void balken() {
        boolean dark = Thema.dark(this);
        getWindow().getDecorView(); // eerst het venster maken: anders gaf getInsetsController() op sommige telefoons een NullPointerException
        if (getWindow().getInsetsController() != null) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                     | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
        } else {
            getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    LinearLayout shell() {
        palette();
        verberg();
        h.removeCallbacksAndMessages(TIK);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets e = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
            v.setPadding(e.left, e.top, e.right, e.bottom);
            return android.view.WindowInsets.CONSUMED;
        });
        balken();
        setContentView(root);
        root.requestApplyInsets();
        inhoud = root;
        auth.nieuwScherm();
        delen.nieuwScherm();
        bewerken = false;
        evenMag = false;
        weergaveLees();
        return root;
    }

    /** Een scherm dat kan scrollen. */
    LinearLayout pagina() {
        LinearLayout root = shell();
        ScrollView scroll = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(p);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return p;
    }

    TextView label(LinearLayout p, String t, int sp, int kleur) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(kleur);
        v.setPadding(0, dp(5), 0, dp(5));
        p.addView(v);
        return v;
    }

    TextView kop(LinearLayout p, String t) {
        TextView v = label(p, t, 18, ink);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(16), 0, dp(4));
        kopje(v);
        return v;
    }

    GradientDrawable vlak(int kleur) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(8)); d.setColor(kleur);
        return d;
    }

    Button knop(String t, boolean hoofd, Runnable klik) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(hoofd ? onPrimary : ink); b.setMinHeight(dp(48));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x267F7F7F), vlak(hoofd ? primary : card), vlak(0xFFFFFFFF)));
        b.setOnClickListener(v -> klik.run());
        return b;
    }

    Button actie(LinearLayout p, String t, boolean hoofd, Runnable klik) {
        Button b = knop(t, hoofd, klik);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        p.addView(b, lp);
        return b;
    }

    /** Twee knoppen naast elkaar. */
    void rij(LinearLayout p, Button a, Button b) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams la = new LinearLayout.LayoutParams(0, -2, 1f), lb = new LinearLayout.LayoutParams(0, -2, 1f);
        la.rightMargin = dp(4); lb.leftMargin = dp(4);
        r.addView(a, la); r.addView(b, lb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        p.addView(r, lp);
    }

    private static final int PRIVE_IME = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI;

    /** Invoerveld met label; {@code geheim} = wachtwoordveld met een oogje. */
    EditText invoer(LinearLayout p, String omschrijving, String waarde, int soort, boolean geheim, int max) {
        TextView l = label(p, omschrijving, 14, muted);
        EditText e = new EditText(this);
        e.setId(View.generateViewId());
        l.setLabelFor(e.getId());
        e.setInputType(soort);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        e.setTextColor(ink);
        e.setMinHeight(dp(48));
        e.setImeOptions(PRIVE_IME);
        e.setText(waarde == null ? "" : waarde);
        if (geheim) p.addView(WachtwoordLijst.metOogje(this, e, ink, en), new LinearLayout.LayoutParams(-1, -2));
        else p.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    EditText wachtwoordVeld(LinearLayout p, String omschrijving) {
        return invoer(p, omschrijving, "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, 2048);
    }

    private static char[] neem(EditText e) {
        if (e == null) return null;
        char[] c = new char[e.length()];
        TextUtils.getChars(e.getText(), 0, c.length, c, 0);
        e.getText().clear();
        return c;
    }

    // ---------- weergave (instellingen) ----------

    private int tekstPct = 100, rijhoogte = 1, pictogram, onderNaam, kopieerknop, tik;
    private boolean herkomstAan = true;

    /** Leest de weergave bij elk nieuw scherm (een rij vraagt het niet telkens op). */
    private void weergaveLees() {
        tekstPct = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.TEKST);
        rijhoogte = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.RIJHOOGTE);
        pictogram = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.PICTOGRAM);
        onderNaam = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.ONDER);
        kopieerknop = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.KOPIEERKNOP);
        tik = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.TIK);
        herkomstAan = WachtwoordInstellingen.aan(this, WachtwoordInstellingen.HERKOMST);
    }

    /** Een tekstmaat met de gekozen tekstgrootte (lijst en geopend item). */
    float maat(int sp) { return sp * tekstPct / 100f; }

    private int rijMin() { return dp(rijhoogte == 0 ? 52 : rijhoogte == 2 ? 80 : 64); }
    private int rijRand() { return dp(rijhoogte == 0 ? 2 : rijhoogte == 2 ? 12 : 6); }
    private int rijBeeld() { return rijhoogte == 0 ? 32 : rijhoogte == 2 ? 48 : 40; }

    /** Rijen per pagina in dit venster: eigen keuze, anders zoals in de rest van de app. */
    int perPagina() {
        int n = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.PER_PAGINA);
        return n > 0 ? n : LijstPagina.grootte(this);
    }

    void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    private void verberg() {
        if (getoond == null) return;
        h.removeCallbacksAndMessages(getoond);
        getoond.setText("••••••••");
        getoond = null;
    }

    private String bronNaam(String b) { return WachtwoordKluis.KEEPASS.equals(b) ? "KeePass" : "Bitwarden"; }

    /** Waar een item vandaan komt, kort: KeePass, Bitwarden of Zelf gemaakt. */
    String herkomstNaam(WachtwoordKluis.Item i) {
        String h = i.vandaan();
        return h.isEmpty() ? tr("Zelf gemaakt", "Made here") : bronNaam(h);
    }

    /** Uitgebreid, voor het detail: ook of het hier aangepast is of niet meer in de bron staat. */
    private String herkomstLang(WachtwoordKluis.Item i) {
        if (!i.bron.isEmpty()) return tr("Uit ", "From ") + bronNaam(i.bron) + (i.eigen ? tr(", hier aangepast", ", edited here") : "");
        if (!i.herkomst.isEmpty()) return tr("Uit ", "From ") + bronNaam(i.herkomst) + tr(", staat daar niet meer (je had het hier aangepast)", ", no longer there (you had edited it here)");
        return tr("Zelf gemaakt in Tools", "Made here in Tools");
    }

    // ---------- laden en bewaren ----------

    private void laden() {
        terug = null;
        // Meestal is de kluis er meteen: dan geen tussenscherm. Het volgende scherm haalt dit bericht weg (shell, TIK).
        h.postAtTime(() -> {
            if (kluis != null || isFinishing() || isDestroyed()) return;
            LinearLayout p = pagina();
            label(p, naam(), 28, ink);
            label(p, authNu ? tr("Je codes worden geopend…", "Opening your codes…") : tr("Je wachtwoorden worden geopend…", "Opening your passwords…"), 15, muted);
        }, TIK, SystemClock.uptimeMillis() + LAAD_TEKST_MS);
        final Context app = getApplicationContext();
        new Thread(App.veilig(() -> {
            WachtwoordKluis k;
            try { k = WachtwoordKluis.laad(app); }
            catch (Throwable e) {
                App.log(app, "WACHTWOORDEN", "openen: niet gelukt (" + e.getClass().getSimpleName() + ")");
                h.post(this::onleesbaar);
                return;
            }
            String melding = "";
            byte[] sleutel = null;
            try {
                sleutel = BitwardenLocal.sleutel(app);
                JSONObject kopie = sleutel == null ? null : BitwardenLocal.kopie(app);
                if (kopie != null) {
                    int[] over = new int[1];
                    List<BitwardenKluis.Regel> regels = BitwardenKluis.regels(kopie, sleutel, over);
                    if (regels.isEmpty() && over[0] > 0 && !BitwardenKluis.sleutelPast(kopie, sleutel)) {
                        BitwardenLocal.vergeetSleutel(app);
                        App.log(app, "WACHTWOORDEN", "bitwarden vanzelf: sleutel klopt niet meer, vergeten");
                        melding = tr("Bitwarden werkt niet meer vanzelf bij: vul je hoofdwachtwoord opnieuw in bij ⋯ → Importeren.",
                                "Bitwarden no longer updates by itself: enter your master password again under ⋯ → Import.");
                    } else {
                        WachtwoordKluis.Uitkomst u = k.bitwardenKopie(regels, kopie, System.currentTimeMillis());
                        if (u.nieuw + u.bijgewerkt + u.conflict + u.weg + u.losgemaakt + u.verplaatst > 0) {
                            k.sorteer();
                            WachtwoordKluis.schrijf(app, k.json(), WachtwoordKluis.volgende());
                            App.log(app, "WACHTWOORDEN", "bitwarden bij openen: " + u.tekst());
                            melding = uitkomst(WachtwoordKluis.BITWARDEN, u);
                        }
                    }
                }
            } catch (Throwable e) {
                App.log(app, "WACHTWOORDEN", "bitwarden bij openen: niet gelukt (" + e.getClass().getSimpleName() + ")");
            } finally { if (sleutel != null) Arrays.fill(sleutel, (byte) 0); }
            k.sorteer();
            if (k.opruimenBewaren()) {
                try {
                    WachtwoordKluis.schrijf(app, k.json(), WachtwoordKluis.volgende());
                    if (k.opgeruimd > 0) App.log(app, "WACHTWOORDEN", "prullenbak: " + k.opgeruimd + " definitief weg");
                } catch (Throwable e) { App.log(app, "WACHTWOORDEN", "opruimen: niet gelukt (" + e.getClass().getSimpleName() + ")"); }
                k.ingekort = false; k.tijdGezet = false;
            }
            App.log(app, "WACHTWOORDEN", "geopend: " + k.items.size() + " items");
            final String m = melding;
            h.post(() -> {
                if (isFinishing() || isDestroyed() || !confirmed) return;
                if (!secure()) { finish(); return; }
                kluis = k;
                beginKeuzes();
                lijst(m);
            });
        }), "wachtwoorden-open").start();
    }

    /** Waarmee het venster begint: het filter (alleen als daar iets in staat) en de keuzes van de generator. */
    private void beginKeuzes() {
        filter = WachtwoordInstellingen.FILTERS[WachtwoordInstellingen.lees(this, WachtwoordInstellingen.OPENT_OP)];
        boolean iets = false;
        for (WachtwoordKluis.Item i : kluis.items) if (pastFilter(i)) { iets = true; break; }
        if (!iets) filter = "alles";
        generatorBegin();
    }

    private void generatorBegin() {
        lengte = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GEN_LENGTE);
        genCijfers = WachtwoordInstellingen.aan(this, WachtwoordInstellingen.GEN_CIJFERS);
        genTekens = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GEN_TEKENS) != 0;
    }

    private void onleesbaar() {
        if (isFinishing() || isDestroyed()) return;
        LinearLayout p = pagina();
        label(p, tr("Wachtwoorden", "Passwords"), 28, ink);
        label(p, tr("Je wachtwoorden konden niet worden geopend. Er is niets veranderd. Probeer het later nog eens, of zet je back-up van Alle appgegevens terug.",
                "Your passwords could not be opened. Nothing was changed. Try again later, or restore your All app data backup."), 15, ink);
        actie(p, tr("Sluiten", "Close"), false, this::finish);
    }

    /** Bewaart de kluis op een eigen draad (een latere momentopname gaat altijd voor). */
    void opslaan() {
        versie++;
        kluis.sorteer();
        // Alleen een momentopname op de hoofddraad (de versies worden gedeeld, die veranderen nooit);
        // het omzetten naar JSON (alle items, de prullenbak en de versies: soms megabytes) op de eigen draad.
        final WachtwoordKluis vast = kluis.kopieVoorImport();
        final long nr = WachtwoordKluis.volgende();
        final Context app = getApplicationContext();
        synchronized (this) { schrijvers++; }
        Runnable klaar = () -> {
            synchronized (this) {
                schrijvers--;
                if (schrijvers == 0 && sluitNa) { sluitNa = false; WachtwoordKluis.geopend(false); }
            }
        };
        Thread t = new Thread(App.veilig(() -> {
            try { WachtwoordKluis.schrijf(app, vast.json(), nr); }
            catch (Exception | OutOfMemoryError e) {
                boolean groot = "te groot".equals(e.getMessage()) || e instanceof OutOfMemoryError;
                App.log(app, "WACHTWOORDEN", "bewaren: niet gelukt (" + (groot ? "te groot" : e.getClass().getSimpleName()) + ")");
                h.post(() -> { if (!isFinishing()) toast(groot ? tr("Bewaren is niet gelukt: je kluis is te groot. Leeg de prullenbak of kies minder eerdere versies (⋯ → Instellingen).",
                        "Saving failed: your vault is too large. Empty the bin or keep fewer earlier versions (⋯ → Settings).") : tr("Bewaren is niet gelukt.", "Saving failed.")); });
            } finally { klaar.run(); }
        }), "wachtwoorden-bewaar");
        try { t.start(); }
        catch (Throwable e) { klaar.run(); toast(tr("Bewaren is niet gelukt.", "Saving failed.")); }
    }

    private String uitkomst(String bron, WachtwoordKluis.Uitkomst u) {
        List<String> d = new ArrayList<>();
        if (u.nieuw > 0) d.add(u.nieuw + tr(" nieuw", " new"));
        if (u.bijgewerkt > 0) d.add(u.bijgewerkt + tr(" bijgewerkt", " updated"));
        if (u.weg > 0) d.add(u.weg + tr(" weg", " removed"));
        if (u.conflict > 0) d.add(u.conflict + tr(" met een verschil", " with a difference"));
        if (u.losgemaakt > 0) d.add(u.losgemaakt + tr(" alleen nog hier", " kept only here"));
        if (u.verplaatst > 0) d.add(u.verplaatst + tr(" in een andere map", " in another folder"));
        return bronNaam(bron) + ": " + (d.isEmpty() ? tr("niets veranderd", "nothing changed") : TextUtils.join(", ", d)) + ".";
    }

    // ---------- vormgeving (zoals andere wachtwoordmanagers) ----------

    private static final int[] AVATAR = {0xFF1E6F5C, 0xFF2F5D8A, 0xFF7A4E9A, 0xFF9A4E4E, 0xFF8A6A1E, 0xFF3E7A2E, 0xFF5A5F6B, 0xFFB0532A};

    /** De eerste letter of het eerste cijfer van de naam, als hoofdletter ("?" als er geen is). */
    static String letter(String t) {
        if (t == null) return "?";
        for (int n = 0; n < t.length(); ) {
            int c = t.codePointAt(n);
            if (Character.isLetterOrDigit(c)) return new String(Character.toChars(Character.toUpperCase(c)));
            n += Character.charCount(c);
        }
        return "?";
    }

    TextView avatar(String titel, int maat) {
        TextView a = new TextView(this);
        a.setText(letter(titel));
        boolean effen = pictogram != 0;
        a.setTextColor(effen ? ink : Color.WHITE);
        a.setTypeface(Typeface.DEFAULT_BOLD);
        a.setGravity(Gravity.CENTER);
        a.setTextSize(maat / 2.5f);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(effen ? 0x337F7F7F : AVATAR[Math.abs(titel.toLowerCase(Locale.ROOT).hashCode() % AVATAR.length)]);
        a.setBackground(d);
        a.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return a;
    }

    ImageButton icoon(int res, String uitleg, Runnable klik) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setColorFilter(ink);
        b.setContentDescription(uitleg);
        b.setTooltipText(uitleg);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
        b.setMinimumWidth(dp(48)); b.setMinimumHeight(dp(48));
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setOnClickListener(v -> klik.run());
        return b;
    }

    /** Een kaart (afgeronde achtergrond) waarin rijen komen. */
    LinearLayout kaart(LinearLayout p, String kop) {
        if (kop != null) {
            TextView k = label(p, kop, 14, primary);
            k.setTypeface(Typeface.DEFAULT_BOLD);
            k.setPadding(dp(4), dp(14), 0, dp(4));
            kopje(k);
        }
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(vlak(card));
        c.setPadding(dp(14), dp(4), dp(4), dp(4));
        p.addView(c, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    /** Een veld in een kaart: naam en waarde links, knoppen rechts. Geeft de waarde terug (om te tonen/verbergen). */
    TextView veld(LinearLayout c, String naam, String waarde, int sp, ImageButton... knoppen) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(56));
        LinearLayout kol = new LinearLayout(this);
        kol.setOrientation(LinearLayout.VERTICAL);
        kol.setPadding(0, dp(6), 0, dp(6));
        TextView n = new TextView(this);
        n.setText(naam); n.setTextSize(maat(12)); n.setTextColor(muted);
        TextView w = new TextView(this);
        w.setText(waarde); w.setTextSize(maat(sp)); w.setTextColor(ink);
        kol.addView(n); kol.addView(w);
        r.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        for (ImageButton b : knoppen) if (b != null) r.addView(b);
        c.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return w;
    }

    int sterkteKleur(int s) {
        boolean dark = Thema.dark(this);
        if (s <= 1) return dark ? 0xFFEF9A9A : 0xFFC62828;
        if (s == 2) return dark ? 0xFFFFB74D : 0xFFB85C00;
        return dark ? 0xFF81C784 : 0xFF2E7D32;
    }

    private String sterkteTekst(int s) {
        switch (s) {
            case 0: return tr("Heel zwak", "Very weak");
            case 1: return tr("Zwak", "Weak");
            case 2: return tr("Redelijk", "Fair");
            case 3: return tr("Sterk", "Strong");
            default: return tr("Heel sterk", "Very strong");
        }
    }

    /** De sterktemeter: vier streepjes en een woord. */
    private Runnable meter(LinearLayout p, java.util.function.Supplier<String> wachtwoord) {
        LinearLayout balk = new LinearLayout(this);
        balk.setOrientation(LinearLayout.HORIZONTAL);
        balk.setGravity(Gravity.CENTER_VERTICAL);
        View[] stukken = new View[4];
        for (int n = 0; n < 4; n++) {
            stukken[n] = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(6), 1);
            lp.rightMargin = dp(4);
            balk.addView(stukken[n], lp);
        }
        TextView woord = new TextView(this);
        woord.setTextSize(13);
        woord.setPadding(dp(8), 0, 0, 0);
        woord.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        balk.addView(woord, new LinearLayout.LayoutParams(dp(96), -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(2); lp.bottomMargin = dp(6);
        p.addView(balk, lp);
        Runnable zet = () -> {
            String w = wachtwoord.get();
            balk.setVisibility(w.isEmpty() ? View.GONE : View.VISIBLE);
            int s = WachtwoordSterkte.score(w);
            int k = sterkteKleur(s);
            for (int n = 0; n < 4; n++) stukken[n].setBackground(vlak(n < Math.max(1, s) ? k : 0x337F7F7F));
            woord.setText(sterkteTekst(s));
            woord.setTextColor(k);
            balk.setContentDescription(tr("Sterkte: ", "Strength: ") + sterkteTekst(s));
        };
        zet.run();
        return zet;
    }

    /** Vlak met een rand: een filterknop. */
    private TextView chip(LinearLayout rij, String tekst, boolean aan, Runnable klik) {
        TextView c = new TextView(this);
        c.setText(tekst);
        c.setTextSize(14);
        c.setTextColor(aan ? onPrimary : ink);
        c.setGravity(Gravity.CENTER);
        c.setMinHeight(dp(48));
        c.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(20));
        d.setColor(aan ? primary : card);
        d.setStroke(dp(1), aan ? primary : 0x557F7F7F);
        c.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), d, null));
        c.setSelected(aan);
        c.setOnClickListener(v -> klik.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8); lp.topMargin = dp(4); lp.bottomMargin = dp(4);
        rij.addView(c, lp);
        return c;
    }

    // ---------- lijst ----------

    /** Welke items de lijst toont: alles, fav, login, notitie, 2fa, letop, verschil of bron:<herkomst>. */
    private String filter = "alles";
    /** De map die open is ("" = bovenaan), als pad met /. */
    private String hier = "";
    /** Weergave van de mappen: als boom (in- en uitklappen) of als verkenner (map voor map). Instelling {@code weergave}. */
    private boolean boom;
    /** In de boom: welke mappen open zijn (kleine letters). Alleen in het geheugen. */
    private final java.util.Set<String> boomOpen = new java.util.HashSet<>();
    /** Bouwt de rijen van de lijst opnieuw op zonder het scherm opnieuw te maken (gezet door lijst()). */
    private Runnable herVul;
    static final String PREFS = "wachtwoorden";
    private java.util.Set<String> letOp = new java.util.HashSet<>();
    /** Voor welke kluis en welke versie letOp berekend is (opnieuw na elke wijziging: versie gaat omhoog in opslaan). */
    private WachtwoordKluis letOpVan;
    private int letOpVersie = -1, versie;

    private boolean pastFilter(WachtwoordKluis.Item i) {
        switch (filter) {
            case "fav": return i.favoriet;
            case "login": return WachtwoordKluis.LOGIN.equals(i.soort);
            case "notitie": return WachtwoordKluis.NOTITIE.equals(i.soort);
            case "2fa": return !i.totp.isEmpty();
            case "letop": return letOp.contains(i.id);
            case "verschil": return i.conflict != null;
            default:
                return !filter.startsWith("bron:") || filter.substring(5).equals(i.vandaan());
        }
    }

    /** De filters die nu te kiezen zijn: {code, tekst, uitleg voor TalkBack of null}. */
    private List<String[]> filterKeuzes(int verschil) {
        List<String[]> l = new ArrayList<>();
        l.add(new String[]{"alles", tr("Alles", "All"), null});
        l.add(new String[]{"fav", tr("Favorieten", "Favourites"), null});
        l.add(new String[]{"login", tr("Logins", "Logins"), null});
        l.add(new String[]{"notitie", tr("Notities", "Notes"), null});
        l.add(new String[]{"2fa", tr("2FA", "2FA"), null});
        if (!letOp.isEmpty()) l.add(new String[]{"letop", tr("Let op (", "Attention (") + letOp.size() + ")", null});
        if (verschil > 0) l.add(new String[]{"verschil", tr("Verschil (", "Difference (") + verschil + ")", null});
        // Waar items vandaan komen (alleen als er meer dan één herkomst is).
        String[][] herk = {{WachtwoordKluis.KEEPASS, "KeePass"}, {WachtwoordKluis.BITWARDEN, "Bitwarden"}, {"", tr("Zelf gemaakt", "Made here")}};
        boolean meer = soortenHerkomst() > 1;
        for (String[] k : herk) {
            String f = "bron:" + k[0];
            int n = kluis.aantalHerkomst(k[0]);
            if (!(meer && n > 0) && !f.equals(filter)) continue;
            l.add(new String[]{f, k[1] + " (" + n + ")", tr("Alleen ", "Only ") + k[1].toLowerCase(Locale.ROOT) + ", " + n});
        }
        return l;
    }

    /** Een filter kiezen uit een lijst (menu ⋯, als de filterknoppen uit staan). */
    private void filterKiezen() {
        List<String[]> l = filterKeuzes(kluis.conflicten());
        String[] namen = new String[l.size()];
        int nu = 0;
        for (int n = 0; n < namen.length; n++) { namen[n] = l.get(n)[1]; if (l.get(n)[0].equals(filter)) nu = n; }
        new AlertDialog.Builder(this).setTitle(tr("Wat wil je zien?", "What do you want to see?")).setSingleChoiceItems(namen, nu, (d, w) -> {
            d.dismiss();
            if (!nogOpen()) { finish(); return; }
            filter = l.get(w)[0]; resetLijstPositie(); lijst("");
        }).setNegativeButton(tr("Annuleren", "Cancel"), null).show();
    }

    private String sorteerTekst(int s) {
        switch (s) {
            case WachtwoordInstellingen.NAAM_OM: return tr("Naam, Z naar A", "Name, Z to A");
            case WachtwoordInstellingen.GEWIJZIGD: return tr("Laatst gewijzigd eerst", "Recently changed first");
            case WachtwoordInstellingen.NIEUWSTE: return tr("Nieuwste item eerst", "Newest item first");
            case WachtwoordInstellingen.WW_OUDSTE: return tr("Oudste wachtwoord eerst", "Oldest password first");
            default: return tr("Naam, A naar Z", "Name, A to Z");
        }
    }

    /** Kort, voor de regel boven de lijst: bij een grote letter moet het aantal items ernaast passen. */
    private String sorteerKort(int s) {
        switch (s) {
            case WachtwoordInstellingen.NAAM_OM: return "Z–A";
            case WachtwoordInstellingen.GEWIJZIGD: return tr("Gewijzigd", "Changed");
            case WachtwoordInstellingen.NIEUWSTE: return tr("Nieuwste", "Newest");
            case WachtwoordInstellingen.WW_OUDSTE: return tr("Oudste", "Oldest");
            default: return "A–Z";
        }
    }

    private void resetLijstPositie() { lijstPositie = 0; lijstOffset = 0; lijstPag = 0; }

    /** De pagina van de lijst (wens van Rene, 18-12-2026: geen lange lijsten; {@link LijstPagina}). */
    private int lijstPag;

    private void onthoudLijstPositie(ListView lijst) {
        lijstPositie = lijst.getFirstVisiblePosition();
        View eerste = lijst.getChildAt(0);
        lijstOffset = eerste == null ? 0 : eerste.getTop() - lijst.getPaddingTop();
    }

    void lijst(String melding) {
        if (!nogOpen()) { finish(); return; }
        if (authNu) { auth.lijst(melding); return; }
        terug = null;
        vanuitGezond = false;
        LinearLayout root = shell();
        evenMag = true;
        FrameLayout laag = new FrameLayout(this);
        root.addView(laag, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(6), dp(16), 0);
        laag.addView(p, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout kop = new LinearLayout(this);
        kop.setOrientation(LinearLayout.HORIZONTAL);
        kop.setGravity(Gravity.CENTER_VERTICAL);
        final boolean kiezen = kies != null;
        List<String> mappen = kluis.mappen();
        // De open map bestaat niet meer (hernoemd, weg): de dichtstbijzijnde map erboven.
        while (!hier.isEmpty() && !bevat(mappen, hier)) hier = WachtwoordKluis.mapOuder(hier);
        for (String m : mappen) if (m.equalsIgnoreCase(hier)) hier = m;
        boom = "boom".equals(getSharedPreferences(PREFS, MODE_PRIVATE).getString("weergave", "verkenner"));
        if (boom && !hier.isEmpty()) {
            // Van verkenner naar boom: de map die open was, staat open in de boom.
            for (String m = hier; !m.isEmpty(); m = WachtwoordKluis.mapOuder(m)) boomOpen.add(m.toLowerCase(Locale.ROOT));
            hier = "";
        }
        final String ouder = WachtwoordKluis.mapOuder(hier);
        Runnable omhoog = () -> { hier = ouder; resetLijstPositie(); lijst(""); };
        if (kiezen) {
            kies.retainAll(ids());
            terug = () -> { kies = null; lijst(""); };
            kop.addView(icoon(R.drawable.ic_close, tr("Stoppen met kiezen", "Stop selecting"), () -> { kies = null; lijst(""); }));
        } else if (!hier.isEmpty()) {
            terug = omhoog;
            kop.addView(icoon(R.drawable.ic_ww_terug, ouder.isEmpty() ? tr("Terug naar alle wachtwoorden", "Back to all passwords")
                    : tr("Terug naar map ", "Back to folder ") + WachtwoordKluis.mapNaam(ouder), omhoog));
        }
        TextView titel = new TextView(this);
        titel.setText(kiezen ? gekozenTekst() : hier.isEmpty() ? tr("Wachtwoorden", "Passwords") : WachtwoordKluis.mapNaam(hier));
        titel.setTextSize(kiezen ? 22 : 26); titel.setTextColor(ink); titel.setTypeface(Typeface.DEFAULT_BOLD);
        titel.setSingleLine(true); titel.setEllipsize(TextUtils.TruncateAt.END);
        titel.setAccessibilityLiveRegion(kiezen ? View.ACCESSIBILITY_LIVE_REGION_POLITE : View.ACCESSIBILITY_LIVE_REGION_NONE);
        kopje(titel);
        kop.addView(titel, new LinearLayout.LayoutParams(0, -2, 1));
        if (!kiezen) {
            kop.addView(icoon(R.drawable.ic_ww_gezond, tr("Gezondheid van je wachtwoorden", "Password health"), () -> { gzSoort = null; gzPag = 0; gezondheid(); }));
            kop.addView(icoon(R.drawable.ic_ww_slot, tr("Vergrendelen", "Lock"), this::finish));
            kop.addView(icoon(R.drawable.ic_ww_meer, tr("Meer: importeren en opschonen", "More: import and clean up"), this::meerMenu));
        }
        p.addView(kop, new LinearLayout.LayoutParams(-1, -2));
        if (melding != null && !melding.isEmpty()) {
            TextView m = label(p, melding, 14, ink);
            m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        if (!kiezen && kluis.kpZonderMappen()) {
            // Met terugwerkende kracht: KeePass-items van vóór de mappen krijgen hun map bij de eerste keer bijwerken.
            TextView kp = label(p, tr("Je KeePass-items staan misschien nog niet in hun mappen. Werk één keer bij uit KeePass ›",
                    "Your KeePass items may not be in their folders yet. Update from KeePass once ›"), 14, primary);
            kp.setMinHeight(dp(48)); kp.setGravity(Gravity.CENTER_VERTICAL);
            kp.setOnClickListener(v -> bronnen());
        }

        if (letOpVan != kluis || letOpVersie != versie) {
            java.util.Map<String, List<WachtwoordKluis.Item>> gz = WachtwoordInstellingen.aan(this, WachtwoordInstellingen.GZ_LIJST)
                    ? WachtwoordGezondheid.check(this, kluis.items, System.currentTimeMillis()) : new java.util.HashMap<>();
            letOp = new java.util.HashSet<>();
            for (List<WachtwoordKluis.Item> l : gz.values()) for (WachtwoordKluis.Item i : l) letOp.add(i.id);
            letOpVan = kluis; letOpVersie = versie;
        }
        int verschil = kluis.conflicten();
        if (("verschil".equals(filter) && verschil == 0) || ("letop".equals(filter) && letOp.isEmpty())) filter = "alles";

        // Het pad van de open map: elke map erin is aan te tikken.
        if (!hier.isEmpty()) {
            HorizontalScrollView ps = new HorizontalScrollView(this);
            ps.setHorizontalScrollBarEnabled(false);
            LinearLayout pad = new LinearLayout(this);
            pad.setOrientation(LinearLayout.HORIZONTAL);
            pad.setGravity(Gravity.CENTER_VERTICAL);
            ps.addView(pad);
            List<String> stappen = new ArrayList<>();
            stappen.add("");
            for (String m = hier; !m.isEmpty(); m = WachtwoordKluis.mapOuder(m)) stappen.add(1, m);
            for (int n = 0; n < stappen.size(); n++) {
                String m = stappen.get(n);
                boolean laatste = n == stappen.size() - 1;
                if (n > 0) { TextView sep = new TextView(this); sep.setText(" › "); sep.setTextColor(muted); sep.setTextSize(14);
                    sep.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); pad.addView(sep); }
                TextView st = new TextView(this);
                st.setText(m.isEmpty() ? tr("Wachtwoorden", "Passwords") : WachtwoordKluis.mapNaam(m));
                st.setTextSize(14);
                st.setTextColor(laatste ? ink : primary);
                if (laatste) st.setTypeface(Typeface.DEFAULT_BOLD);
                st.setMinHeight(dp(48)); st.setMinWidth(dp(48)); st.setGravity(Gravity.CENTER);
                st.setPadding(dp(8), 0, dp(8), 0);
                if (!laatste) {
                    st.setContentDescription(tr("Naar ", "Go to ") + (m.isEmpty() ? tr("alle wachtwoorden", "all passwords") : tr("map ", "folder ") + WachtwoordKluis.mapNaam(m)));
                    st.setOnClickListener(v -> { hier = m; resetLijstPositie(); lijst(""); });
                }
                pad.addView(st);
            }
            p.addView(ps, new LinearLayout.LayoutParams(-1, -2));
            ps.post(() -> ps.fullScroll(View.FOCUS_RIGHT));
        }

        EditText veld = new EditText(this);
        veld.setHint(tr("Zoek in je kluis", "Search your vault"));
        veld.setHintTextColor(muted);
        veld.setContentDescription(tr("Zoeken in naam, gebruikersnaam en website", "Search name, username and website"));
        veld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        veld.setImeOptions(PRIVE_IME | EditorInfo.IME_ACTION_SEARCH);
        veld.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        veld.setSaveEnabled(false);
        veld.setTextColor(ink);
        veld.setMinHeight(dp(48));
        veld.setSingleLine(true);
        GradientDrawable zv = new GradientDrawable();
        zv.setCornerRadius(dp(24)); zv.setColor(card);
        veld.setBackground(zv);
        veld.setPadding(dp(18), 0, dp(18), 0);
        veld.setText(zoek);
        LinearLayout.LayoutParams zl = new LinearLayout.LayoutParams(-1, dp(48));
        zl.topMargin = dp(4);
        p.addView(veld, zl);

        final List<String[]> filters = filterKeuzes(verschil);
        if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.FILTERKNOPPEN) || !"alles".equals(filter)) {
            boolean alle = WachtwoordInstellingen.aan(this, WachtwoordInstellingen.FILTERKNOPPEN);
            HorizontalScrollView schuif = new HorizontalScrollView(this);
            schuif.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            chips.setPadding(0, dp(4), 0, dp(2));
            schuif.addView(chips);
            p.addView(schuif, new LinearLayout.LayoutParams(-1, -2));
            for (String[] f : filters) {
                // Zonder filterknoppen: alleen het filter dat aan staat, en Alles om eruit te gaan.
                if (!alle && !f[0].equals(filter) && !"alles".equals(f[0])) continue;
                TextView c = chip(chips, f[1], f[0].equals(filter), () -> { filter = f[0]; resetLijstPositie(); lijst(""); });
                if (f[2] != null) c.setContentDescription(f[2]);
            }
        }
        LinearLayout regel = new LinearLayout(this);
        regel.setOrientation(LinearLayout.HORIZONTAL);
        regel.setGravity(Gravity.CENTER_VERTICAL);
        TextView telling = new TextView(this);
        telling.setTextSize(13); telling.setTextColor(muted);
        telling.setMaxLines(2); telling.setEllipsize(TextUtils.TruncateAt.END);
        telling.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        regel.addView(telling, new LinearLayout.LayoutParams(0, -2, 1));
        if (!kiezen) {
            TextView nm = new TextView(this);
            nm.setText(tr("+ Nieuwe map", "+ New folder"));
            nm.setTextSize(13); nm.setTextColor(primary);
            nm.setMinHeight(dp(48)); nm.setGravity(Gravity.CENTER_VERTICAL);
            nm.setPadding(dp(8), 0, dp(8), 0);
            nm.setContentDescription(hier.isEmpty() ? tr("Nieuwe map", "New folder") : tr("Nieuwe map in ", "New folder in ") + WachtwoordKluis.mapNaam(hier));
            nm.setOnClickListener(v -> nieuweMap(hier, m -> lijst(mapGemaakt(m)), false));
            regel.addView(nm);
        }
        final int sortering = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.SORTEER);
        TextView sorteer = new TextView(this);
        sorteer.setText(sorteerKort(sortering));
        sorteer.setSingleLine(true);
        sorteer.setTextSize(13); sorteer.setTextColor(primary);
        sorteer.setMinHeight(dp(48)); sorteer.setGravity(Gravity.CENTER_VERTICAL);
        sorteer.setPadding(dp(8), 0, dp(4), 0);
        sorteer.setContentDescription(tr("Sorteren: ", "Sort: ") + sorteerTekst(sortering));
        sorteer.setOnClickListener(v -> kiesWaarde(tr("Sorteren", "Sort"), WachtwoordInstellingen.SORTEER.waarden, sortering, this::sorteerTekst,
                WachtwoordInstellingen.SORTEER.sleutel, () -> { resetLijstPositie(); lijst(""); }));
        regel.addView(sorteer);
        p.addView(regel, new LinearLayout.LayoutParams(-1, -2));

        ListView lijst = new ListView(this);
        lijst.setDivider(null);
        lijst.setClipToPadding(false);
        lijst.setPadding(0, 0, 0, dp(88));
        // Rijen: eerst de mappen (String), dan de items; alle, en die van deze pagina (rijen).
        final List<Object> alleRijen = new ArrayList<>();
        final List<Object> rijen = new ArrayList<>();
        final List<WachtwoordKluis.Item> zichtbaar = new ArrayList<>();
        final java.util.Map<String, Integer> perMap = new java.util.HashMap<>();
        final java.util.Map<Object, Integer> diepte = new java.util.IdentityHashMap<>();
        Rijen adapter = new Rijen(this, rijen, perMap, diepte);
        // De paginabalk onder de rijen van deze pagina (scrolt mee, boven de knop +).
        LinearLayout voet = new LinearLayout(this);
        voet.setOrientation(LinearLayout.VERTICAL);
        lijst.addFooterView(voet, null, false);
        lijst.setAdapter(adapter);
        lijst.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos < 0 || pos >= rijen.size()) return;
            Object o = rijen.get(pos);
            if (o instanceof String && diepte.containsKey(o)) {
                // Boom: in- of uitklappen, de lijst blijft staan.
                String k = ((String) o).toLowerCase(Locale.ROOT);
                if (!boomOpen.remove(k)) boomOpen.add(k);
                if (herVul != null) herVul.run();
                return;
            }
            if (o instanceof String) { hier = (String) o; resetLijstPositie(); lijst(""); return; }
            onthoudLijstPositie(lijst);
            WachtwoordKluis.Item i = (WachtwoordKluis.Item) o;
            if (kies != null) wisselKeuze(i.id);
            else if (tik == 1 && !i.wachtwoord.isEmpty()) { if (nogOpen()) WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true); else finish(); }
            else if (tik == 2) snelMenu(i);
            else detail(i.id);
        });
        lijst.setOnItemLongClickListener((parent, view, pos, id) -> {
            if (pos < 0 || pos >= rijen.size()) return false;
            onthoudLijstPositie(lijst);
            Object o = rijen.get(pos);
            if (o instanceof String) {
                if (kies == null) mapMenu((String) o);
                else if (!diepte.containsKey(o)) { hier = (String) o; resetLijstPositie(); lijst(""); }
                return true;
            }
            WachtwoordKluis.Item i = (WachtwoordKluis.Item) o;
            if (kies != null) wisselKeuze(i.id);
            else snelMenu(i);
            return true;
        });
        p.addView(lijst, new LinearLayout.LayoutParams(-1, 0, 1));

        if (kiezen) {
            // Onderin: alles kiezen wat je ziet, niets, en verwijderen.
            Button alles = knop(tr("Alles kiezen", "Select all"), false, () -> {
                for (WachtwoordKluis.Item i : zichtbaar) kies.add(i.id);
                if (kiesBij != null) kiesBij.run();
            });
            Button niets = knop(tr("Niets", "None"), false, () -> { kies.clear(); if (kiesBij != null) kiesBij.run(); });
            LinearLayout onder = new LinearLayout(this);
            onder.setOrientation(LinearLayout.VERTICAL);
            onder.setPadding(0, dp(6), 0, dp(10));
            rij(onder, alles, niets);
            Button naar = knop(tr("Verplaatsen", "Move"), false, this::verplaatsGekozen);
            Button weg = knop("", true, this::verwijderGekozen);
            rij(onder, naar, weg);
            p.addView(onder, new LinearLayout.LayoutParams(-1, -2));
            lijst.setPadding(0, 0, 0, dp(8));
            // Een tik werkt alleen de titel, de knop en de vinkjes bij: de lijst blijft staan waar hij stond.
            kiesBij = () -> {
                if (kies == null) return;
                titel.setText(gekozenTekst());
                weg.setText(kies.isEmpty() ? tr("Verwijderen", "Delete") : tr("Verwijderen (", "Delete (") + kies.size() + ")");
                for (Button k : new Button[]{weg, naar}) { k.setEnabled(!kies.isEmpty()); k.setAlpha(kies.isEmpty() ? 0.5f : 1f); }
                adapter.notifyDataSetChanged();
            };
            kiesBij.run();
        } else kiesBij = null;

        ImageButton nieuw = new ImageButton(this);
        nieuw.setImageResource(R.drawable.ic_ww_plus);
        nieuw.setColorFilter(onPrimary);
        nieuw.setContentDescription(tr("Nieuw item", "New item"));
        nieuw.setTooltipText(tr("Nieuw item", "New item"));
        GradientDrawable fab = new GradientDrawable();
        fab.setCornerRadius(dp(16)); fab.setColor(primary);
        nieuw.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), fab, null));
        nieuw.setElevation(dp(6));
        nieuw.setOnClickListener(v -> bewerk(null));
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        fl.setMargins(0, 0, dp(20), dp(20));
        if (!kiezen) laag.addView(nieuw, fl);

        Button breder = actie(p, tr("Zoek in alle bronnen", "Search all sources"), false, () -> {
            filter = "alles"; hier = ""; resetLijstPositie(); lijst("");
        });
        p.removeView(breder);
        p.addView(breder, p.indexOfChild(lijst));
        final int g = perPagina();
        final boolean favBoven = WachtwoordInstellingen.aan(this, WachtwoordInstellingen.FAV_BOVEN);
        Runnable vul = () -> {
            if (kluis == null) return;
            toonHerkomst = soortenHerkomst() > 1;
            zichtbaar.clear();
            rijen.clear();
            alleRijen.clear();
            diepte.clear();
            boolean zoeken = !zoek.trim().isEmpty();
            // Zonder zoeken of filter: als een verkenner (mappen, dan wat precies in deze map staat). Anders alles in deze
            // map en de mappen eronder, met het pad in de rij.
            verkenner = !zoeken && "alles".equals(filter);
            List<String> sub = verkenner && !boom ? WachtwoordKluis.submappen(kluis.mappen(), hier) : new ArrayList<>();
            perMap.clear();
            gelijkeTitels.clear();
            mappenNu = kluis.mappen();
            for (WachtwoordKluis.Item i : kluis.items) {
                String sleutel = titelSleutel(i);
                Integer aantal = gelijkeTitels.get(sleutel);
                gelijkeTitels.put(sleutel, aantal == null ? 1 : aantal + 1);
                for (String m = i.map; !m.isEmpty(); m = WachtwoordKluis.mapOuder(m)) {
                    String k = m.toLowerCase(Locale.ROOT);
                    Integer t = perMap.get(k);
                    perMap.put(k, t == null ? 1 : t + 1);
                }
                if (!pastFilter(i) || !WachtwoordKluis.past(i, zoek)) continue;
                if (verkenner && !boom ? i.map.equalsIgnoreCase(hier) : hier.isEmpty() || WachtwoordKluis.inMap(i.map, hier, true)) zichtbaar.add(i);
            }
            // De kluis is al op naam. Favorieten bovenaan alleen zonder zoeken of filter (per map).
            WachtwoordInstellingen.sorteer(zichtbaar, sortering, verkenner && favBoven);
            if (verkenner && boom) {
                // De boom: per map de mappen erin (open of dicht), dan de items, ingesprongen.
                java.util.Map<String, List<WachtwoordKluis.Item>> perPad = new java.util.HashMap<>();
                for (WachtwoordKluis.Item i : zichtbaar) {
                    String k = i.map.toLowerCase(Locale.ROOT);
                    List<WachtwoordKluis.Item> l = perPad.get(k);
                    if (l == null) { l = new ArrayList<>(); perPad.put(k, l); }
                    l.add(i);
                }
                List<String> alle = kluis.mappen();
                boomOpen.retainAll(kleineLetters(alle));
                zichtbaar.clear();
                boomVul("", 0, alle, perPad, alleRijen, diepte, zichtbaar);
                sub = alle;
            } else {
                alleRijen.addAll(sub);
                alleRijen.addAll(zichtbaar);
            }
            int totaal = alleRijen.size();
            lijstPag = LijstPagina.klem(lijstPag, totaal, g);
            rijen.clear();
            rijen.addAll(LijstPagina.deel(alleRijen, lijstPag, g));
            alleRijen.clear();
            adapter.notifyDataSetChanged();
            voet.removeAllViews();
            View pb = LijstPagina.balk(this, lijstPag, totaal, g, ink, muted, primary, onPrimary, en, nr -> {
                lijstPag = nr; lijstPositie = 0; lijstOffset = 0;
                if (herVul != null) herVul.run();
                lijst.setSelection(0);
            });
            if (pb != null) voet.addView(pb, new LinearLayout.LayoutParams(-1, -2));
            int n = kluis.items.size();
            List<String> tel = new ArrayList<>();
            if (!sub.isEmpty()) tel.add(sub.size() == 1 ? tr("1 map", "1 folder") : sub.size() + tr(" mappen", " folders"));
            if (!zichtbaar.isEmpty()) tel.add(zichtbaar.size() == 1 ? tr("1 item", "1 item") : zichtbaar.size() + tr(" items", " items"));
            boolean beperk = zoeken && (!hier.isEmpty() || !"alles".equals(filter)) && zichtbaar.isEmpty();
            breder.setVisibility(beperk ? View.VISIBLE : View.GONE);
            String bereik = filter.startsWith("bron:") ? (filter.length() == 5 ? tr("Zelf gemaakt", "Made here") : bronNaam(filter.substring(5))) : "";
            if ("letop".equals(filter)) bereik = tr("Let op", "Attention");
            else if ("verschil".equals(filter)) bereik = tr("Verschil", "Difference");
            else if (bereik.isEmpty() && !"alles".equals(filter)) for (String[] f : filters) if (f[0].equals(filter)) bereik = f[1];
            if (!hier.isEmpty()) bereik = bereik.isEmpty() ? hier : bereik + " · " + hier;
            telling.setText(beperk ? tr("Niets gevonden binnen ", "Nothing found in ") + bereik : n == 0 && sub.isEmpty() && hier.isEmpty() ? tr("Nog niets. Tik op + voor een nieuw item, of haal je wachtwoorden binnen bij ⋯ → Importeren.",
                    "Nothing yet. Tap + for a new item, or bring in your passwords under ⋯ → Import.")
                    : verkenner && boom ? (n == 1 ? tr("1 item", "1 item") : n + tr(" items", " items"))
                            + (sub.isEmpty() ? "" : " · " + (sub.size() == 1 ? tr("1 map", "1 folder") : sub.size() + tr(" mappen", " folders")))
                    : verkenner ? (rijen.isEmpty() ? tr("Deze map is leeg. Zet er items in: lang drukken op een item → Verplaatsen naar map.",
                            "This folder is empty. Put items in it: long-press an item → Move to folder.") : TextUtils.join(" · ", tel))
                    : zichtbaar.isEmpty() ? tr("Niets gevonden", "Nothing found")
                    : zichtbaar.size() + tr(" gevonden", " found") + (hier.isEmpty() ? "" : tr(" in deze map", " in this folder")));
        };
        veld.addTextChangedListener(new Zoeker(this, vul));
        herVul = vul;
        vul.run();
        lijst.setSelectionFromTop(Math.min(lijstPositie, Math.max(0, rijen.size() - 1)), lijstOffset);
    }

    /** De mappen bij de laatste keer vullen van de lijst (voor de tellingen in de maprijen). */
    private List<String> mappenNu = new ArrayList<>();
    private final java.util.Map<String, Integer> gelijkeTitels = new java.util.HashMap<>();

    private static String titelSleutel(WachtwoordKluis.Item i) {
        return i.titel.trim().toLowerCase(Locale.ROOT);
    }

    /** Toont de lijst nu de mappen (geen zoekvraag of filter)? Dan als verkenner of als boom ({@link #boom}). */
    private boolean verkenner = true;

    private static java.util.Set<String> kleineLetters(List<String> l) {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (String x : l) s.add(x.toLowerCase(Locale.ROOT));
        return s;
    }

    /** Eén niveau van de boom: de mappen onder {@code ouder} (met wat erin staat als ze open zijn), dan de items daar. */
    private void boomVul(String ouder, int diep, List<String> alle, java.util.Map<String, List<WachtwoordKluis.Item>> perPad,
                         List<Object> rijen, java.util.Map<Object, Integer> diepte, List<WachtwoordKluis.Item> zichtbaar) {
        for (String m : WachtwoordKluis.submappen(alle, ouder)) {
            rijen.add(m);
            diepte.put(m, diep);
            if (boomOpen.contains(m.toLowerCase(Locale.ROOT))) boomVul(m, diep + 1, alle, perPad, rijen, diepte, zichtbaar);
        }
        List<WachtwoordKluis.Item> hierIn = perPad.get(ouder.toLowerCase(Locale.ROOT));
        if (hierIn != null) for (WachtwoordKluis.Item i : hierIn) { rijen.add(i); diepte.put(i, diep); zichtbaar.add(i); }
    }

    /** In de rij tonen waar een item vandaan komt (als er meer dan één herkomst in de kluis is). */
    private boolean toonHerkomst;

    private int soortenHerkomst() {
        int n = 0;
        for (String h : new String[]{WachtwoordKluis.KEEPASS, WachtwoordKluis.BITWARDEN, ""}) if (kluis.aantalHerkomst(h) > 0) n++;
        return n;
    }

    private static boolean bevat(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return true;
        return false;
    }

    /** Eén rij: letter, naam en gebruikersnaam, ster, en het wachtwoord meteen kopiëren. */
    private View rij(WachtwoordKluis.Item i) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(rijMin());
        r.setPadding(0, rijRand(), 0, rijRand());
        int maat = rijBeeld();
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(maat), dp(maat));
        al.rightMargin = dp(14);
        String naam = i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160);
        if (kies != null) {
            boolean aan = kies.contains(i.id);
            TextView v = new TextView(this);
            v.setText(aan ? "✓" : "");
            v.setGravity(Gravity.CENTER); v.setTextSize(20); v.setTypeface(Typeface.DEFAULT_BOLD);
            v.setTextColor(onPrimary);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(aan ? primary : 0);
            d.setStroke(dp(2), aan ? primary : muted);
            v.setBackground(d);
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(v, al);
            r.setContentDescription(naam);
            r.setAccessibilityDelegate(new Vinkje(aan));
        } else if (pictogram != 2) r.addView(avatar(naam, maat), al);
        LinearLayout kol = new LinearLayout(this);
        kol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(naam); t.setTextSize(maat(16)); t.setTextColor(ink); t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        List<String> onder = new ArrayList<>();
        String site = onderNaam == 1 || onderNaam == 2 ? WachtwoordLijst.siteNaam(i.websites) : "";
        if (!i.gebruiker.isEmpty() && (onderNaam == 0 || onderNaam == 2 || onderNaam == 1 && site.isEmpty())) onder.add(WachtwoordLijst.kort(i.gebruiker, 160));
        if (!site.isEmpty()) onder.add(site);
        if (onder.isEmpty() && onderNaam != 3 && WachtwoordKluis.NOTITIE.equals(i.soort)) onder.add(tr("Notitie", "Note"));
        if (onderNaam != 3 && !i.totp.isEmpty()) onder.add("2FA");
        Integer aantalZelfde = gelijkeTitels.get(titelSleutel(i));
        boolean zelfdeNaam = aantalZelfde != null && aantalZelfde > 1;
        if (!zelfdeNaam && !verkenner && !i.map.equalsIgnoreCase(hier)) {
            // In de resultaten: waar het staat, gezien vanaf de open map.
            String rel = hier.isEmpty() ? i.map : i.map.substring(Math.min(i.map.length(), hier.length() + 1));
            if (!rel.isEmpty()) onder.add("📁 " + rel.replace("/", " ▸ "));
        }
        if (toonHerkomst && herkomstAan && onderNaam != 3 && !filter.startsWith("bron:")) onder.add(herkomstNaam(i));
        if (i.conflict != null) onder.add(tr("verschil met ", "differs from ") + bronNaam(i.bron));
        else if (letOp.contains(i.id)) onder.add(tr("let op", "attention"));
        TextView o = new TextView(this);
        o.setText(TextUtils.join(" · ", onder)); o.setTextSize(maat(13)); o.setTextColor(muted); o.setSingleLine(true);
        o.setEllipsize(TextUtils.TruncateAt.END);
        kol.addView(t);
        if (!onder.isEmpty()) kol.addView(o);
        if (zelfdeNaam) {
            String map = i.map.isEmpty() ? tr("Geen map", "No folder") : i.map.replace("/", " ▸ ");
            TextView pad = label(kol, tr("Map: ", "Folder: ") + map, 13, muted);
            pad.setTextSize(maat(13)); pad.setSingleLine(true); pad.setEllipsize(TextUtils.TruncateAt.START);
            if (kies != null) r.setContentDescription(naam + " · " + TextUtils.join(" · ", onder) + " · " + pad.getText());
        }
        r.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        if (i.favoriet) {
            ImageView s = new ImageView(this);
            s.setImageResource(R.drawable.ic_ww_ster_vol);
            s.setColorFilter(Thema.dark(this) ? 0xFFFFD54F : 0xFFE0A800);
            s.setContentDescription(tr("Favoriet", "Favourite"));
            r.addView(s, new LinearLayout.LayoutParams(dp(20), dp(20)));
        }
        if (kies != null) {
            r.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(48)));
            for (int c = 0; c < r.getChildCount(); c++) r.getChildAt(c).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        else if (kopieerknop != 3) {
            ImageButton k = kopieerKnop(i, naam);
            if (k != null) { k.setFocusable(false); r.addView(k); }
            else r.addView(new View(this), new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        return r;
    }

    /** De kopieerknop van een rij (instelling kopieerknop), of null als het item dat veld niet heeft. */
    private ImageButton kopieerKnop(WachtwoordKluis.Item i, String naam) {
        if (kopieerknop == 1) return i.gebruiker.isEmpty() ? null : icoon(R.drawable.ic_ww_kopie, tr("Gebruikersnaam van ", "Copy username of ") + naam + tr(" kopiëren", ""),
                () -> WachtwoordLijst.kopieer(this, stijl(), i.gebruiker, false));
        if (kopieerknop == 2) {
            Totp.Sleutel k = i.totp.isEmpty() ? null : Totp.lees(i.totp);
            return k == null ? null : icoon(R.drawable.ic_ww_kopie, tr("2FA-code van ", "Copy 2FA code of ") + naam + tr(" kopiëren", ""),
                    () -> WachtwoordLijst.kopieer(this, stijl(), Totp.code(k, System.currentTimeMillis()), true));
        }
        return i.wachtwoord.isEmpty() ? null : icoon(R.drawable.ic_ww_kopie, tr("Wachtwoord van ", "Copy password of ") + naam + tr(" kopiëren", ""),
                () -> WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true));
    }

    /** Een rij in kiezen leest TalkBack voor als vinkvak (gekozen of niet). */
    static final class Vinkje extends View.AccessibilityDelegate {
        private final boolean aan;
        Vinkje(boolean aan) { this.aan = aan; }
        @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(v, info);
            info.setCheckable(true);
            info.setChecked(aan);
        }
    }

    /** De lijst zelf: maakt een rij pas als hij in beeld komt. Een String is een map, de rest items. */
    static final class Rijen extends BaseAdapter {
        private final WachtwoordenActivity a;
        private final List<Object> rijen;
        private final java.util.Map<String, Integer> perMap;
        private final java.util.Map<Object, Integer> diepte;
        Rijen(WachtwoordenActivity a, List<Object> rijen, java.util.Map<String, Integer> perMap, java.util.Map<Object, Integer> diepte) {
            this.a = a; this.rijen = rijen; this.perMap = perMap; this.diepte = diepte;
        }
        @Override public int getCount() { return rijen.size(); }
        @Override public Object getItem(int p) { return rijen.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int p, View oud, ViewGroup ouder) {
            Object o = rijen.get(p);
            if (o instanceof String) {
                Integer n = perMap.get(((String) o).toLowerCase(Locale.ROOT));
                Integer d = diepte.get(o);
                return a.mapRij((String) o, n == null ? 0 : n, d == null ? -1 : d);
            }
            View r = a.rij((WachtwoordKluis.Item) o);
            Integer d = diepte.get(o);
            if (d != null && d > 0) r.setPadding(a.inspring(d) + a.dp(24), r.getPaddingTop(), r.getPaddingRight(), r.getPaddingBottom());
            return r;
        }
    }

    /** Hoe ver een rij in de boom inspringt (begrensd, zodat diepe mappen op het scherm passen). */
    int inspring(int diep) { return dp(Math.min(diep, 6) * 20); }

    /** Een map in de lijst: pictogram, naam, hoeveel erin staat en een pijl. {@code diep} &ge; 0 = in de boom. */
    private View mapRij(String m, int aantal, int diep) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(rijMin());
        r.setPadding(diep > 0 ? inspring(diep) : 0, rijRand(), 0, rijRand());
        boolean open = diep >= 0 && boomOpen.contains(m.toLowerCase(Locale.ROOT));
        if (diep >= 0) {
            TextView klap = new TextView(this);
            klap.setText(open ? "▾" : "▸");
            klap.setTextSize(18); klap.setTextColor(muted); klap.setGravity(Gravity.CENTER);
            r.addView(klap, new LinearLayout.LayoutParams(dp(24), dp(40)));
        }
        FrameLayout vak = new FrameLayout(this);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(12));
        d.setColor((primary & 0x00FFFFFF) | 0x2E000000);
        vak.setBackground(d);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_ww_map);
        ic.setColorFilter(primary);
        vak.addView(ic, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(rijBeeld()), dp(rijBeeld()));
        al.rightMargin = dp(14);
        r.addView(vak, al);
        LinearLayout kol = new LinearLayout(this);
        kol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        String naam = WachtwoordKluis.mapNaam(m);
        t.setText(naam); t.setTextSize(maat(16)); t.setTextColor(ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        TextView o = new TextView(this);
        int sub = WachtwoordKluis.submappen(mappenNu, m).size();
        List<String> h = new ArrayList<>();
        if (sub > 0) h.add(sub == 1 ? tr("1 map", "1 folder") : sub + tr(" mappen", " folders"));
        if (aantal > 0) h.add(aantal == 1 ? tr("1 item", "1 item") : aantal + tr(" items", " items"));
        String hoeveel = h.isEmpty() ? tr("Leeg", "Empty") : TextUtils.join(" · ", h);
        o.setText(hoeveel); o.setTextSize(maat(13)); o.setTextColor(muted);
        kol.addView(t); kol.addView(o);
        r.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        if (diep < 0) {
            TextView pijl = new TextView(this);
            pijl.setText("›"); pijl.setTextSize(24); pijl.setTextColor(muted);
            pijl.setGravity(Gravity.CENTER);
            r.addView(pijl, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        r.setContentDescription(tr("Map ", "Folder ") + naam + ", " + hoeveel
                + (diep < 0 ? "" : open ? tr(", uitgeklapt", ", expanded") : tr(", ingeklapt", ", collapsed")));
        for (int c = 0; c < r.getChildCount(); c++) r.getChildAt(c).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return r;
    }

    // ---------- mappen ----------

    /** Vraagt de naam van een nieuwe map in {@code ouder} ("" = bovenaan) en maakt hem. */
    private void nieuweMap(String ouder, java.util.function.Consumer<String> klaar) {
        nieuweMap(ouder, klaar, true);
    }

    /** Het bericht na een nieuwe map, of dat hij al bestond. */
    private String mapGemaakt(String m) {
        return tr("Map ", "Folder ") + WachtwoordKluis.mapNaam(m) + (mapWasEr ? tr(" bestond al.", " already existed.") : tr(" gemaakt.", " created."));
    }

    /** Bestond de map bij de laatste nieuweMap al? */
    private boolean mapWasEr;

    private void nieuweMap(String ouder, java.util.function.Consumer<String> klaar, boolean melden) {
        if (!nogOpen()) { finish(); return; }
        naamVraag(tr("Nieuwe map", "New folder"), ouder.isEmpty() ? tr("Bovenaan, niet in een andere map.", "At the top, not inside another folder.")
                : tr("In de map ", "Inside the folder ") + ouder.replace("/", " › ") + ".", "", tr("Maken", "Create"), naam -> {
            String pad = ouder.isEmpty() ? naam : ouder + "/" + naam;
            if (!WachtwoordKluis.schoneMap(pad).equalsIgnoreCase(pad)) { toast(tr("Zo diep of lang kan een map niet zijn.", "A folder cannot be that deep or long.")); return; }
            boolean al = bevat(kluis.mappen(), pad);
            String m = kluis.maakMap(pad);
            if (m.isEmpty()) { toast(tr("Er zijn te veel mappen.", "There are too many folders.")); return; }
            mapWasEr = al;
            if (al && melden) toast(tr("Die map bestaat al.", "That folder already exists."));
            if (al) { klaar.accept(m); return; }
            opslaan();
            App.log(getApplicationContext(), "WACHTWOORDEN", "map gemaakt");
            klaar.accept(m);
        });
    }

    /** Een venster met één naamveld; de naam komt zonder schuine streep terug (die scheidt mappen). */
    private void naamVraag(String titel, String uitleg, String begin, String knop, java.util.function.Consumer<String> klaar) {
        EditText veld = new EditText(this);
        veld.setHint(tr("Naam van de map", "Folder name"));
        veld.setSingleLine(true);
        veld.setText(begin);
        veld.setSelection(veld.getText().length());
        veld.setFilters(new InputFilter[]{new InputFilter.LengthFilter(WachtwoordKluis.MAX_NAAM)});
        veld.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        veld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        veld.setImeOptions(PRIVE_IME);
        LinearLayout v = new LinearLayout(this);
        v.setPadding(dp(20), dp(4), dp(20), 0);
        v.addView(veld, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(titel).setMessage(uitleg).setView(v)
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(knop, (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    String naam = veld.getText().toString().replace('/', '-').trim();
                    if (!naam.isEmpty()) klaar.accept(naam);
                }).create();
        dlg.show();
        Button ja = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (ja != null) {
            ja.setEnabled(!begin.trim().isEmpty());
            veld.addTextChangedListener(new NaTypen(() -> ja.setEnabled(!veld.getText().toString().trim().isEmpty())));
        }
        veld.requestFocus();
        if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    /**
     * Een map kiezen: bovenaan, een bestaande map (ingesprongen zoals de boom) of een nieuwe. {@code niet}: deze map en
     * alles erin doen niet mee (een map verplaatsen naar zichzelf kan niet).
     */
    private void mapKiezer(String titel, String nu, String niet, java.util.function.Consumer<String> klaar) {
        if (!nogOpen()) { finish(); return; }
        List<String> paden = new ArrayList<>();
        List<String> namen = new ArrayList<>();
        paden.add(""); namen.add((nu.isEmpty() ? "✓ " : "") + tr("Bovenaan (geen map)", "Top (no folder)"));
        for (String m : kluis.mappen()) {
            if (niet != null && WachtwoordKluis.inMap(m, niet, true)) continue;
            int diep = m.split("/", -1).length - 1;
            StringBuilder b = new StringBuilder();
            for (int n = 0; n < diep; n++) b.append("    ");
            b.append(m.equalsIgnoreCase(nu) ? "✓ " : "").append("📁 ").append(WachtwoordKluis.mapNaam(m));
            paden.add(m); namen.add(b.toString());
        }
        paden.add(null); namen.add(tr("+ Nieuwe map…", "+ New folder…"));
        new AlertDialog.Builder(this).setTitle(titel)
                .setItems(namen.toArray(new String[0]), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    String m = paden.get(w);
                    if (m != null) { klaar.accept(m); return; }
                    // Een nieuwe map: in de map die open is (of bovenaan).
                    String in = niet != null && WachtwoordKluis.inMap(hier, niet, true) ? "" : hier;
                    nieuweMap(in, klaar);
                })
                .setNegativeButton(tr("Annuleren", "Cancel"), null).show();
    }

    /** Lang drukken op een map. */
    private void mapMenu(String m) {
        if (!nogOpen()) { finish(); return; }
        String naam = WachtwoordKluis.mapNaam(m);
        String[] namen = {boom ? tr("Openklappen", "Expand") : tr("Openen", "Open"), tr("Nieuwe map hierin", "New folder inside"), tr("Hernoemen", "Rename"),
                tr("Verplaatsen naar…", "Move to…"), tr("Map verwijderen", "Delete folder")};
        new AlertDialog.Builder(this).setTitle("📁 " + naam).setItems(namen, (d, w) -> {
            if (!nogOpen()) { finish(); return; }
            if (w == 0) { hier = m; resetLijstPositie(); lijst(""); }
            else if (w == 1) nieuweMap(m, n -> { hier = m; resetLijstPositie(); lijst(mapGemaakt(n)); }, false);
            else if (w == 2) naamVraag(tr("Map hernoemen", "Rename folder"), tr("Alles in de map gaat mee.", "Everything in the folder comes along."),
                    naam, tr("Hernoemen", "Rename"), nieuw -> mapNaar(m, WachtwoordKluis.mapOuder(m).isEmpty() ? nieuw : WachtwoordKluis.mapOuder(m) + "/" + nieuw));
            else if (w == 3) mapKiezer(tr("Map ", "Move folder ") + naam + tr(" verplaatsen naar", " to"), WachtwoordKluis.mapOuder(m), m,
                    doel -> mapNaar(m, doel.isEmpty() ? naam : doel + "/" + naam));
            else mapWegVraag(m);
        }).show();
    }

    /** Een map hernoemen of verplaatsen, met alles erin. */
    private void mapNaar(String oud, String nieuw) {
        if (!nogOpen()) { finish(); return; }
        String fout = kluis.hernoemMap(oud, nieuw);
        if (fout != null) {
            toast("bestaat".equals(fout) ? tr("Er is al een map met die naam.", "There is already a folder with that name.")
                    : "in zichzelf".equals(fout) ? tr("Een map kan niet in zichzelf.", "A folder cannot go inside itself.")
                    : tr("Zo diep of lang kan een map niet zijn.", "A folder cannot be that deep or long."));
            return;
        }
        opslaan();
        App.log(getApplicationContext(), "WACHTWOORDEN", "map hernoemd of verplaatst");
        if (WachtwoordKluis.inMap(hier, oud, true)) hier = WachtwoordKluis.schoneMap(nieuw) + hier.substring(oud.length());
        // In de boom blijft wat open was open, onder de nieuwe naam.
        String o = oud.toLowerCase(Locale.ROOT), nw = WachtwoordKluis.schoneMap(nieuw).toLowerCase(Locale.ROOT);
        java.util.Set<String> open = new java.util.HashSet<>();
        for (String k : boomOpen) open.add(WachtwoordKluis.inMap(k, o, true) ? nw + k.substring(o.length()) : k);
        boomOpen.clear(); boomOpen.addAll(open);
        lijst("");
    }

    private void mapWegVraag(String m) {
        int n = kluis.aantalIn(m);
        String ouder = WachtwoordKluis.mapOuder(m);
        String waar = ouder.isEmpty() ? tr("bovenaan", "the top") : tr("de map ", "the folder ") + WachtwoordKluis.mapNaam(ouder);
        new AlertDialog.Builder(this)
                .setTitle(tr("Map ", "Delete folder ") + WachtwoordKluis.mapNaam(m) + tr(" verwijderen?", "?"))
                .setMessage(n == 0 ? (WachtwoordKluis.submappen(kluis.mappen(), m).isEmpty() ? tr("De map is leeg.", "The folder is empty.")
                        : tr("Er staan geen items in; de mappen erin gaan naar ", "It has no items; the folders inside move to ") + waar + ".")
                        : (n == 1 ? tr("Het item erin gaat naar ", "The item in it moves to ") : n + tr(" items erin gaan naar ", " items in it move to "))
                        + waar + tr(", met de mappen erin. Er gaan geen items weg.", ", with the folders inside. No items are deleted."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Map verwijderen", "Delete folder"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    int weg = kluis.verwijderMap(m);
                    opslaan();
                    App.log(getApplicationContext(), "WACHTWOORDEN", "map verwijderd, " + weg + " items een map omhoog");
                    if (WachtwoordKluis.inMap(hier, m, true)) hier = ouder;
                    lijst(tr("Map verwijderd.", "Folder deleted."));
                }).show();
    }

    /** Items naar een map (los of de gekozen items). */
    private void verplaatsNaar(java.util.Collection<String> ids, String nu, Runnable daarna) {
        int n = ids.size();
        mapKiezer(n == 1 ? tr("Verplaatsen naar", "Move to") : tr(n + " items verplaatsen naar", "Move " + n + " items to"), nu, null, doel -> {
            int k = kluis.verplaats(ids, doel);
            if (k > 0) opslaan();
            App.log(getApplicationContext(), "WACHTWOORDEN", "verplaatst: " + k + " items");
            daarna.run();
            toast(doel.isEmpty() ? tr("Verplaatst naar bovenaan.", "Moved to the top.")
                    : tr("Verplaatst naar ", "Moved to ") + doel.replace("/", " › ") + ".");
        });
    }

    private void verplaatsGekozen() {
        if (kies == null || kies.isEmpty() || kluis == null) return;
        verplaatsNaar(new ArrayList<>(kies), hier, () -> { kies = null; lijst(""); });
    }

    /** Lang drukken op een rij: alles meteen bij de hand. */
    private void snelMenu(WachtwoordKluis.Item i) {
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        if (tik != 0) { namen.add(tr("Openen", "Open")); doe.add(() -> detail(i.id)); }
        if (!i.gebruiker.isEmpty()) { namen.add(tr("Gebruikersnaam kopiëren", "Copy username")); doe.add(() -> WachtwoordLijst.kopieer(this, stijl(), i.gebruiker, false)); }
        if (!i.wachtwoord.isEmpty()) { namen.add(tr("Wachtwoord kopiëren", "Copy password")); doe.add(() -> WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true)); }
        Totp.Sleutel k = i.totp.isEmpty() ? null : Totp.lees(i.totp);
        if (k != null) { namen.add(tr("2FA-code kopiëren", "Copy 2FA code")); doe.add(() -> WachtwoordLijst.kopieer(this, stijl(), Totp.code(k, System.currentTimeMillis()), true)); }
        if (WachtwoordDelen.kan(i)) { namen.add(tr("Veilig delen", "Share securely")); doe.add(() -> delen.item(i.id, () -> lijst(""))); }
        if (naarBrowserKan(i)) { namen.add(tr("Naar de browser sturen", "Send to the browser")); doe.add(() -> naarBrowser(i)); }
        Uri u = i.websites.isEmpty() ? null : WachtwoordLijst.webadres(i.websites.get(0));
        if (u != null) { namen.add(tr("Website openen", "Open website")); doe.add(() -> openWeb(u)); }
        namen.add(i.favoriet ? tr("Uit favorieten", "Remove from favourites") : tr("Favoriet maken", "Add to favourites"));
        doe.add(() -> { if (kluis != null && kluis.zetFavoriet(i.id, !i.favoriet)) opslaan(); lijst(""); });
        namen.add(tr("Bewerken", "Edit")); doe.add(() -> bewerk(i.id));
        namen.add(tr("Verplaatsen naar map", "Move to folder"));
        doe.add(() -> verplaatsNaar(java.util.Collections.singletonList(i.id), i.map, () -> lijst("")));
        namen.add(tr("Meer items kiezen", "Select more items")); doe.add(() -> { kies = new java.util.LinkedHashSet<>(); kies.add(i.id); lijst(""); });
        new AlertDialog.Builder(this).setTitle(i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 80))
                .setItems(namen.toArray(new String[0]), (d, w) -> { if (nogOpen()) doe.get(w).run(); else finish(); }).show();
    }

    // ---------- kiezen en opschonen ----------

    /** Gekozen items (null = niet aan het kiezen). Alleen in het geheugen van dit venster. */
    private java.util.Set<String> kies;

    private java.util.Set<String> ids() {
        java.util.Set<String> s = new java.util.HashSet<>();
        if (kluis != null) for (WachtwoordKluis.Item i : kluis.items) s.add(i.id);
        return s;
    }

    /** Werkt de keuze bij zonder de lijst opnieuw op te bouwen (gezet door lijst() in kiezen). */
    private Runnable kiesBij;

    private String gekozenTekst() {
        return kies.size() == 1 ? tr("1 gekozen", "1 selected") : kies.size() + tr(" gekozen", " selected");
    }

    private void wisselKeuze(String id) {
        if (kies == null) return;
        if (!kies.remove(id)) kies.add(id);
        if (kiesBij != null) kiesBij.run(); else lijst("");
    }

    /** Het menu ⋯ in de kop. */
    private void meerMenu() {
        if (!nogOpen()) { finish(); return; }
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        namen.add(tr("Authenticator (2FA-codes)", "Authenticator (2FA codes)"));
        doe.add(() -> { authNu = true; auth.vanuitKluis = true; lijst(""); });
        namen.add(tr("Nieuwe map", "New folder"));
        doe.add(() -> nieuweMap(hier, m -> lijst(mapGemaakt(m)), false));
        if (boom && !kluis.mappen().isEmpty()) {
            namen.add(tr("Alle mappen openklappen", "Expand all folders"));
            doe.add(() -> { boomOpen.addAll(kleineLetters(kluis.mappen())); lijst(""); });
            namen.add(tr("Alle mappen dichtklappen", "Collapse all folders"));
            doe.add(() -> { boomOpen.clear(); resetLijstPositie(); lijst(""); });
        }
        namen.add(tr("Meerdere items kiezen", "Select items"));
        doe.add(() -> { kies = new java.util.LinkedHashSet<>(); resetLijstPositie(); lijst(""); });
        if (!WachtwoordInstellingen.aan(this, WachtwoordInstellingen.FILTERKNOPPEN)) { namen.add(tr("Filteren", "Filter")); doe.add(this::filterKiezen); }
        namen.add(tr("Veilig delen", "Share securely")); doe.add(delen::overzicht);
        namen.add(tr("Importeren", "Import")); doe.add(this::bronnen);
        namen.add(tr("Opschonen", "Clean up")); doe.add(() -> opschonen(""));
        namen.add(tr("Prullenbak", "Bin") + (kluis.prullenbak.isEmpty() ? "" : " (" + kluis.prullenbak.size() + ")"));
        doe.add(() -> { pbPag = 0; prullenbak(""); });
        namen.add(tr("Instellingen", "Settings")); doe.add(this::instellingen);
        new AlertDialog.Builder(this).setItems(namen.toArray(new String[0]), (d, w) -> {
            if (!nogOpen()) { finish(); return; }
            doe.get(w).run();
        }).show();
    }

    /** Verkenner of boom (instelling, gaat mee in backups). */
    private void weergaveKiezen(Runnable daarna) {
        String[] namen = {tr("Verkenner: map voor map, met een pad bovenaan", "Explorer: folder by folder, with a path at the top"),
                tr("Boom: mappen in- en uitklappen in één lijst", "Tree: expand and collapse folders in one list")};
        new AlertDialog.Builder(this).setTitle(tr("Weergave van mappen", "Folder view"))
                .setSingleChoiceItems(namen, boom ? 1 : 0, (d, w) -> {
                    d.dismiss();
                    if (!nogOpen()) { finish(); return; }
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("weergave", w == 1 ? "boom" : "verkenner").apply();
                    boom = w == 1;
                    resetLijstPositie();
                    daarna.run();
                })
                .setNegativeButton(tr("Annuleren", "Cancel"), null).show();
    }

    private void verwijderGekozen() {
        if (kies == null || kies.isEmpty() || kluis == null) return;
        int uitBron = 0;
        for (WachtwoordKluis.Item i : kluis.items) if (!i.bron.isEmpty() && kies.contains(i.id)) uitBron++;
        int n = kies.size();
        String vraag = pbUitleg();
        if (uitBron > 0) vraag += " " + (uitBron == 1 ? tr("1 item komt uit KeePass of Bitwarden", "1 item comes from KeePass or Bitwarden")
                : uitBron + tr(" items komen uit KeePass of Bitwarden", " items come from KeePass or Bitwarden"))
                + tr(": die komen niet terug als je bijwerkt. In KeePass of Bitwarden zelf blijven ze staan.",
                ": they will not come back when you update. In KeePass or Bitwarden itself they stay.");
        new AlertDialog.Builder(this)
                .setTitle(n == 1 ? tr("1 item naar de prullenbak?", "Move 1 item to the bin?") : tr(n + " items naar de prullenbak?", "Move " + n + " items to the bin?"))
                .setMessage(vraag)
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Verwijderen", "Delete"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kies == null) return;
                    int weg = kluis.verwijderAlle(kies, System.currentTimeMillis());
                    if (weg > 0) opslaan();
                    App.log(getApplicationContext(), "WACHTWOORDEN", "verwijderd: " + weg + " gekozen items");
                    kies = null;
                    lijst(weg == 1 ? tr("1 item in de prullenbak gezet.", "1 item moved to the bin.") : weg + tr(" items in de prullenbak gezet.", " items moved to the bin."));
                }).show();
    }

    /** Opschonen: alles uit een bron weg (daarna opnieuw importeren), of de hele kluis leeg. */
    private void opschonen(String melding) {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = pagina();
        terug = () -> lijst("");
        LinearLayout kop = new LinearLayout(this);
        kop.setOrientation(LinearLayout.HORIZONTAL);
        kop.setGravity(Gravity.CENTER_VERTICAL);
        kop.addView(icoon(R.drawable.ic_ww_terug, tr("Terug", "Back"), () -> lijst("")));
        TextView t = new TextView(this);
        t.setText(tr("Opschonen", "Clean up")); t.setTextSize(24); t.setTextColor(ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        kopje(t);
        kop.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(kop);
        TextView m = label(p, melding, 15, ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int alle = kluis.items.size(), kp = kluis.aantalUit(WachtwoordKluis.KEEPASS), bw = kluis.aantalUit(WachtwoordKluis.BITWARDEN);
        label(p, alle == 1 ? tr("Er staat 1 item in je kluis.", "There is 1 item in your vault.")
                : tr("Er staan ", "There are ") + alle + tr(" items in je kluis.", " items in your vault."), 15, ink);

        kop(p, tr("Meerdere items", "Several items"));
        label(p, tr("Kies items in de lijst (zoeken en filters werken gewoon) en verwijder ze in één keer.",
                "Select items in the list (search and filters still work) and delete them at once."), 14, muted);
        actie(p, tr("Items kiezen", "Select items"), false, () -> { kies = new java.util.LinkedHashSet<>(); resetLijstPositie(); lijst(""); });

        if (kp > 0 || bw > 0) {
            kop(p, tr("Opnieuw beginnen met een bron", "Start over with a source"));
            label(p, tr("Haalt alles uit die bron hier weg, ook wat je aanpaste. Werk je daarna bij, dan komt alles uit die bron terug, zoals het nu in de bron staat, met de mappen. In KeePass of Bitwarden zelf verandert niets.",
                    "Removes everything from that source here, including what you edited. When you update afterwards, everything from that source comes back as it is in the source now, with its folders. Nothing changes in KeePass or Bitwarden itself."), 14, muted);
            if (kp > 0) actie(p, tr("Alles uit KeePass weghalen (", "Remove everything from KeePass (") + kp + ")", false,
                    () -> leegBronVraag(WachtwoordKluis.KEEPASS, kp));
            if (bw > 0) actie(p, tr("Alles uit Bitwarden weghalen (", "Remove everything from Bitwarden (") + bw + ")", false,
                    () -> leegBronVraag(WachtwoordKluis.BITWARDEN, bw));
        }

        int los = kluis.aantalHerkomst(WachtwoordKluis.KEEPASS) - kp + kluis.aantalHerkomst(WachtwoordKluis.BITWARDEN) - bw;
        if (los > 0) label(p, (los == 1 ? tr("1 item", "1 item") : los + tr(" items", " items"))
                + tr(" kwam uit KeePass of Bitwarden maar staat daar niet meer (je had het hier aangepast). Dat blijft staan; verwijder het met Items kiezen.",
                " came from KeePass or Bitwarden but is no longer there (you had edited it here). It stays; delete it with Select items."), 13, muted);
        if (alle > 0) {
            kop(p, tr("Hele kluis leegmaken", "Empty the whole vault"));
            label(p, tr("Alle items gaan weg, ook wat je zelf maakte. KeePass en Bitwarden blijven gekoppeld: werk je bij, dan komen hun items terug. Werkt Bitwarden vanzelf bij, dan komen zijn items vanzelf terug (bij de volgende sync of de volgende keer openen).",
                    "All items are removed, including what you made yourself. KeePass and Bitwarden stay connected: when you update, their items come back. If Bitwarden updates by itself, its items come back by themselves (at the next sync or the next time you open this)."), 14, muted);
            actie(p, tr("Hele kluis leegmaken", "Empty the whole vault"), false, () -> leegVraag(alle));
        }
    }

    private void leegBronVraag(String bron, int n) {
        new AlertDialog.Builder(this)
                .setTitle(tr("Alles uit ", "Remove everything from ") + bronNaam(bron) + tr(" weghalen?", "?"))
                .setMessage(n + tr(" items gaan naar de prullenbak, ook wat je aanpaste. Bijwerken haalt ze opnieuw uit ",
                        " items go to the bin, including what you edited. Updating brings them back from ") + bronNaam(bron)
                        + tr(", maar zonder de 2FA-sleutels en herstelcodes die je er zelf bij zette. Die staan dan alleen nog in de prullenbak en niet meer in je herstelbestand.",
                        ", but without the 2FA keys and recovery codes you added yourself. Those are then only in the bin and no longer in your recovery file."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Weghalen", "Remove"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    int weg = kluis.leegBron(bron);
                    opslaan();
                    App.log(getApplicationContext(), "WACHTWOORDEN", "opschonen: bron leeg, " + weg + " items");
                    bronnen(weg + tr(" items uit ", " items from ") + bronNaam(bron) + tr(" weggehaald. Werk hieronder bij om ze opnieuw te importeren.",
                            " removed. Update below to import them again."));
                }).show();
    }

    private void leegVraag(int n) {
        EditText veld = new EditText(this);
        veld.setHint(tr("Typ LEEG", "Type EMPTY"));
        veld.setSingleLine(true);
        veld.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        veld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        veld.setImeOptions(PRIVE_IME);
        LinearLayout v = new LinearLayout(this);
        v.setPadding(dp(20), dp(4), dp(20), 0);
        v.addView(veld, new LinearLayout.LayoutParams(-1, -2));
        String woord = tr("LEEG", "EMPTY");
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(tr("Hele kluis leegmaken?", "Empty the whole vault?"))
                .setMessage(n + tr(" items gaan naar de prullenbak (daar blijven ze ", " items go to the bin (they stay there for ") + dagenTekst(kluis.dagen)
                        + (WachtwoordHerstel.goedeStaat(kluis.herstel) ? tr("). Je 2FA-sleutels en herstelcodes van websites staan dan ook niet meer in je herstelbestand. Typ ",
                        "). Your 2FA keys and the recovery codes from websites are then no longer in your recovery file either. Type ") : tr("). Typ ", "). Type ")) + woord
                        + tr(" om het te bevestigen.", " to confirm."))
                .setView(v)
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Leegmaken", "Empty"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (!woord.equalsIgnoreCase(veld.getText().toString().trim())) return;
                    int weg = kluis.leeg();
                    opslaan();
                    App.log(getApplicationContext(), "WACHTWOORDEN", "opschonen: kluis leeg, " + weg + " items");
                    filter = "alles"; hier = ""; resetLijstPositie();
                    lijst(tr("Je kluis is leeg. Haal je wachtwoorden opnieuw binnen bij ⋯ → Importeren.", "Your vault is empty. Bring your passwords in again under ⋯ → Import."));
                }).create();
        dlg.show();
        Button ja = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (ja != null) {
            // Pas te kiezen als het woord klopt.
            ja.setEnabled(false);
            veld.addTextChangedListener(new NaTypen(() -> ja.setEnabled(woord.equalsIgnoreCase(veld.getText().toString().trim()))));
        }
    }

    private void openWeb(Uri u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (Exception e) { toast(tr("Geen app om dit te openen.", "No app to open this.")); }
    }

    // ---------- gezondheid ----------

    private boolean vanuitGezond;

    private void gezondheid() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = pagina();
        terug = () -> lijst("");
        vanuitGezond = false;
        LinearLayout kop = new LinearLayout(this);
        kop.setOrientation(LinearLayout.HORIZONTAL);
        kop.setGravity(Gravity.CENTER_VERTICAL);
        kop.addView(icoon(R.drawable.ic_ww_terug, tr("Terug", "Back"), () -> lijst("")));
        TextView t = new TextView(this);
        t.setText(tr("Gezondheid", "Health")); t.setTextSize(24); t.setTextColor(ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        kopje(t);
        kop.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(kop);
        java.util.Map<String, List<WachtwoordKluis.Item>> gz = WachtwoordGezondheid.check(this, kluis.items, System.currentTimeMillis());
        int logins = 0;
        for (WachtwoordKluis.Item i : kluis.items) if (WachtwoordKluis.LOGIN.equals(i.soort) && !i.wachtwoord.isEmpty()) logins++;
        int mis = WachtwoordGezondheid.aantal(gz);
        int oud = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GZ_OUD);
        List<String> niet = new ArrayList<>();
        if (WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GZ_ZWAK) < 0) niet.add(tr("zwakke wachtwoorden", "weak passwords"));
        if (!WachtwoordInstellingen.aan(this, WachtwoordInstellingen.GZ_DUBBEL)) niet.add(tr("dubbele wachtwoorden", "reused passwords"));
        if (oud == 0) niet.add(tr("oude wachtwoorden", "old passwords"));
        TextView stand = label(p, logins == 0 ? tr("Nog geen wachtwoorden om na te kijken.", "No passwords to check yet.")
                : mis == 0 ? (niet.isEmpty() ? tr("Al je wachtwoorden zijn in orde.", "All your passwords are fine.") : tr("Niets gevonden bij wat Tools nakijkt.", "Nothing found in what Tools checks."))
                : (logins - mis) + tr(" van ", " of ") + logins + tr(" wachtwoorden zijn in orde.", " passwords are fine."), 18, ink);
        stand.setTypeface(Typeface.DEFAULT_BOLD);
        label(p, tr("Tools kijkt alleen op deze telefoon; er gaat niets naar buiten. Een datalek ziet Tools dus niet.",
                "Tools only checks on this phone; nothing leaves it. So Tools cannot see data breaches."), 14, muted);
        if (!niet.isEmpty()) label(p, tr("Niet nagekeken (⋯ → Instellingen → Gezondheid): ", "Not checked (⋯ → Settings → Health): ") + TextUtils.join(", ", niet) + ".", 14, muted);
        boolean ookRedelijk = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GZ_ZWAK) == 2;
        String[][] soorten = {
                {WachtwoordGezondheid.ZWAK, ookRedelijk ? tr("Zwakke en redelijke wachtwoorden", "Weak and fair passwords") : tr("Zwakke wachtwoorden", "Weak passwords"),
                        ookRedelijk ? tr("Deze kunnen sterker. Maak bij Bewerken een sterk wachtwoord en pas het ook aan op de website.", "These could be stronger. Generate a strong one under Edit and change it on the website too.") : tr("Makkelijk te raden. Maak bij Bewerken een sterk wachtwoord en pas het ook aan op de website.", "Easy to guess. Generate a strong one under Edit and change it on the website too.")},
                {WachtwoordGezondheid.DUBBEL, tr("Hetzelfde wachtwoord bij meer items", "Reused passwords"), tr("Lekt één site, dan zijn de andere ook in gevaar. Geef elk item een eigen wachtwoord.", "If one site leaks, the others are at risk too. Give each item its own password.")},
                {WachtwoordGezondheid.OUD, tr("Langer dan ", "Unchanged for over ") + duurDagen(oud) + tr(" hetzelfde", ""), tr("Tools weet dit pas vanaf het moment dat het wachtwoord hier kwam of veranderde.", "Tools only knows this from when the password arrived here or changed.")}};
        // Eén soort tegelijk (wens van Rene, 18-12-2026: geen lange pagina's), in pagina's: een oude import kan honderden
        // zwakke of dubbele wachtwoorden hebben.
        List<String[]> met = new ArrayList<>();
        for (String[] s : soorten) if (!gz.get(s[0]).isEmpty()) met.add(s);
        if (met.isEmpty()) return;
        String[] gekozen = met.get(0);
        for (String[] s : met) if (s[0].equals(gzSoort)) gekozen = s;
        if (!gekozen[0].equals(gzSoort)) { gzSoort = gekozen[0]; gzPag = 0; }
        if (met.size() > 1) {
            HorizontalScrollView schuif = new HorizontalScrollView(this);
            schuif.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            schuif.addView(chips);
            p.addView(schuif, new LinearLayout.LayoutParams(-1, -2));
            String[] kortNaam = {tr("Zwak", "Weak"), tr("Dubbel", "Reused"), tr("Oud", "Old")};
            for (String[] s : met) {
                int nr = 0;
                for (int k = 0; k < soorten.length; k++) if (soorten[k][0].equals(s[0])) nr = k;
                TextView c = chip(chips, kortNaam[nr] + " (" + gz.get(s[0]).size() + ")", s[0].equals(gzSoort),
                        () -> { gzSoort = s[0]; gzPag = 0; gezondheid(); });
                c.setContentDescription(s[1] + ", " + gz.get(s[0]).size());
            }
        }
        List<WachtwoordKluis.Item> l = gz.get(gekozen[0]);
        LinearLayout c = kaart(p, gekozen[1] + " (" + l.size() + ")");
        TextView uitleg = new TextView(this);
        uitleg.setText(gekozen[2]); uitleg.setTextSize(13); uitleg.setTextColor(muted); uitleg.setPadding(0, dp(6), dp(10), dp(4));
        c.addView(uitleg);
        int g = perPagina();
        gzPag = LijstPagina.klem(gzPag, l.size(), g);
        for (WachtwoordKluis.Item i : LijstPagina.deel(l, gzPag, g)) {
            View r = rij(i);
            r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
            r.setOnClickListener(v -> { vanuitGezond = true; detail(i.id); });
            c.addView(r);
        }
        View pb = LijstPagina.balk(this, gzPag, l.size(), g, ink, muted, primary, onPrimary, en, nr -> { gzPag = nr; gezondheid(); });
        if (pb != null) c.addView(pb, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Welke soort de gezondheidscheck toont en op welke pagina (alleen in het geheugen). */
    private String gzSoort;
    private int gzPag;

    static final class Zoeker implements TextWatcher {
        private final WachtwoordenActivity a;
        private final Runnable vul;
        Zoeker(WachtwoordenActivity a, Runnable vul) { this.a = a; this.vul = vul; }
        @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void afterTextChanged(Editable e) { a.zoek = e.toString(); a.resetLijstPositie(); vul.run(); }
    }

    /** Roept iets aan na elke letter (de sterktemeter). */
    static final class NaTypen implements TextWatcher {
        private final Runnable r;
        NaTypen(Runnable r) { this.r = r; }
        @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void afterTextChanged(Editable e) { r.run(); }
    }

    /** De schuif van de lengte. */
    static final class Schuif implements SeekBar.OnSeekBarChangeListener {
        private final java.util.function.IntConsumer r;
        Schuif(java.util.function.IntConsumer r) { this.r = r; }
        @Override public void onProgressChanged(SeekBar s, int n, boolean zelf) { r.accept(n); }
        @Override public void onStartTrackingTouch(SeekBar s) { }
        @Override public void onStopTrackingTouch(SeekBar s) { }
    }

    // ---------- één item ----------

    void detail(String id) {
        if (!nogOpen()) { finish(); return; }
        WachtwoordKluis.Item i = kluis.zoek(id);
        if (i == null) { lijst(""); return; }
        LinearLayout p = pagina();
        evenMag = true;
        final boolean gezond = vanuitGezond;
        Runnable weg = () -> { if (gezond) gezondheid(); else lijst(""); };
        terug = weg;
        LinearLayout balk = new LinearLayout(this);
        balk.setOrientation(LinearLayout.HORIZONTAL);
        balk.setGravity(Gravity.CENTER_VERTICAL);
        balk.addView(icoon(R.drawable.ic_ww_terug, tr("Terug", "Back"), weg));
        balk.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        ImageButton ster = icoon(i.favoriet ? R.drawable.ic_ww_ster_vol : R.drawable.ic_ww_ster,
                i.favoriet ? tr("Uit favorieten", "Remove from favourites") : tr("Favoriet maken", "Add to favourites"), () -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kluis.zetFavoriet(i.id, !i.favoriet)) opslaan();
                    vanuitGezond = gezond;
                    detail(i.id);
                });
        if (i.favoriet) ster.setColorFilter(Thema.dark(this) ? 0xFFFFD54F : 0xFFE0A800);
        balk.addView(ster);
        balk.addView(icoon(R.drawable.ic_ww_bewerk, tr("Bewerken", "Edit"), () -> bewerk(i.id)));
        p.addView(balk);

        LinearLayout hoofd = new LinearLayout(this);
        hoofd.setOrientation(LinearLayout.HORIZONTAL);
        hoofd.setGravity(Gravity.CENTER_VERTICAL);
        hoofd.setPadding(dp(4), dp(4), 0, dp(8));
        String naam = i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(56), dp(56));
        al.rightMargin = dp(16);
        if (pictogram != 2) hoofd.addView(avatar(naam, 56), al);
        LinearLayout kol = new LinearLayout(this);
        kol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(naam); t.setTextSize(maat(22)); t.setTextColor(ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        kopje(t);
        kol.addView(t);
        List<String> onder = new ArrayList<>();
        onder.add(WachtwoordKluis.NOTITIE.equals(i.soort) ? tr("Notitie", "Note") : tr("Login", "Login"));
        if (!i.map.isEmpty()) onder.add(i.map.replace("/", " ▸ "));
        onder.add(herkomstLang(i));
        TextView o = new TextView(this);
        o.setText(TextUtils.join(" · ", onder)); o.setTextSize(14); o.setTextColor(muted);
        kol.addView(o);
        hoofd.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(hoofd);

        if (i.conflict != null) verschil(p, i);
        if (!i.gebruiker.isEmpty() || !i.wachtwoord.isEmpty() || !i.totp.isEmpty()) {
            LinearLayout c = kaart(p, tr("Inloggen", "Sign in"));
            if (!i.gebruiker.isEmpty()) veld(c, tr("Gebruikersnaam", "Username"), WachtwoordLijst.kort(i.gebruiker, 1024), 16,
                    icoon(R.drawable.ic_ww_kopie, tr("Gebruikersnaam kopiëren", "Copy username"), () -> WachtwoordLijst.kopieer(this, stijl(), i.gebruiker, false)));
            if (!i.wachtwoord.isEmpty()) {
                final TextView[] w = new TextView[1];
                int toon = WachtwoordInstellingen.toonSec(this);
                ImageButton oog = icoon(R.drawable.ic_oog, toonUitleg(toon), () -> {
                    if (getoond == w[0]) verberg(); else toon(w[0], i.wachtwoord, toon);
                });
                w[0] = veld(c, tr("Wachtwoord", "Password"), "••••••••", 16, oog,
                        icoon(R.drawable.ic_ww_kopie, tr("Wachtwoord kopiëren", "Copy password"), () -> WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true)));
                w[0].setTypeface(Typeface.MONOSPACE);
                if (Build.VERSION.SDK_INT >= 34) w[0].setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
                if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.METER)) {
                    LinearLayout m = new LinearLayout(this);
                    m.setOrientation(LinearLayout.VERTICAL);
                    m.setPadding(0, 0, dp(10), dp(4));
                    c.addView(m);
                    meter(m, () -> i.wachtwoord);
                }
                if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.METEEN_TONEN)) toon(w[0], i.wachtwoord, toon);
            }
            if (!i.totp.isEmpty()) code(c, i.totp);
        }
        if (WachtwoordKluis.LOGIN.equals(i.soort)) auth.bijItem(p, i);
        if (!i.websites.isEmpty()) {
            LinearLayout c = kaart(p, i.websites.size() == 1 ? tr("Website", "Website") : tr("Websites", "Websites"));
            for (String w : i.websites) {
                Uri u = WachtwoordLijst.webadres(w);
                veld(c, tr("Adres", "Address"), WachtwoordLijst.kort(w, 1024), 15,
                        u == null ? null : icoon(R.drawable.ic_ww_open, tr("Website openen", "Open website"), () -> openWeb(u)),
                        icoon(R.drawable.ic_ww_kopie, tr("Adres kopiëren", "Copy address"), () -> WachtwoordLijst.kopieer(this, stijl(), w, false)));
            }
        }
        if (!i.notitie.isEmpty()) {
            LinearLayout c = kaart(p, tr("Notitie", "Note"));
            TextView n = new TextView(this);
            n.setTextSize(maat(15)); n.setTextColor(ink);
            n.setPadding(0, dp(10), dp(10), dp(10));
            c.addView(n);
            Runnable lees = () -> n.setText(WachtwoordLijst.kort(i.notitie, WachtwoordKluis.MAX_NOTITIE));
            if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.NOTITIE_DICHT)) {
                n.setText(tr("Tik om de notitie te lezen", "Tap to read the note"));
                n.setTextColor(primary);
                n.setMinHeight(dp(48)); n.setGravity(Gravity.CENTER_VERTICAL);
                n.setOnClickListener(x -> { n.setTextColor(ink); lees.run(); n.setOnClickListener(null); n.setClickable(false); });
            } else lees.run();
        }
        List<String> tijden = new ArrayList<>();
        if (i.gewijzigd > 0) tijden.add(tr("Gewijzigd ", "Changed ") + Regio.fmt(this, "dd-MM-yyyy HH:mm", i.gewijzigd));
        if (i.wwSinds > 0) tijden.add(tr("Wachtwoord sinds ", "Password since ") + Regio.fmt(this, "dd-MM-yyyy", i.wwSinds));
        if (i.gemaakt > 0) tijden.add((i.vandaan().isEmpty() ? tr("Gemaakt ", "Created ") : tr("Geïmporteerd uit ", "Imported from ") + bronNaam(i.vandaan()) + " ")
                + Regio.fmt(this, "dd-MM-yyyy", i.gemaakt));
        if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.DATUMS)) {
            TextView tl = label(p, TextUtils.join("\n", tijden), 13, muted);
            tl.setPadding(dp(4), dp(14), 0, dp(4));
        }
        if (WachtwoordDelen.kan(i)) actie(p, tr("Veilig delen", "Share securely"), false, () -> delen.item(i.id, () -> detail(i.id)));
        if (naarBrowserKan(i)) actie(p, tr("Naar de browser sturen", "Send to the browser"), false, () -> naarBrowser(i));
        if (!i.versies.isEmpty()) actie(p, (i.versies.size() == 1 ? tr("1 eerdere versie", "1 earlier version")
                : i.versies.size() + tr(" eerdere versies", " earlier versions")), false, () -> versies(i.id));
        Button v = actie(p, tr("Naar de prullenbak", "Move to bin"), false, () -> verwijder(i.id));
        v.setTextColor(sterkteKleur(0));
        Totp.Sleutel snelCode = Totp.lees(i.totp);
        if (WachtwoordInstellingen.aan(this, WachtwoordInstellingen.ONDERKNOPPEN) && (!i.wachtwoord.isEmpty() || snelCode != null)) {
            LinearLayout snel = new LinearLayout(this);
            snel.setOrientation(LinearLayout.HORIZONTAL);
            snel.setPadding(dp(8), 0, dp(8), dp(4));
            if (!i.wachtwoord.isEmpty()) snel.addView(knop(tr("Kopieer wachtwoord", "Copy password"), true, () -> {
                if (nogOpen()) WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true);
            }), new LinearLayout.LayoutParams(0, -2, 1));
            if (snelCode != null) snel.addView(knop(tr("Kopieer 2FA-code", "Copy 2FA code"), false, () -> {
                if (nogOpen()) WachtwoordLijst.kopieer(this, stijl(), Totp.code(snelCode, System.currentTimeMillis()), true);
            }), new LinearLayout.LayoutParams(0, -2, 1));
            inhoud.addView(snel, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    // ---------- naar de browser (Klembord delen, wens van Rene #94) ----------

    /** Kan dit item naar de browser: Klembord delen bestaat in deze versie en er is een veld om te sturen. */
    private boolean naarBrowserKan(WachtwoordKluis.Item i) {
        return GevoeligDoorgeven.klembordKan(this) && (!i.gebruiker.isEmpty() || !i.wachtwoord.isEmpty() || Totp.lees(i.totp) != null);
    }

    /** Kiezen welk veld naar de browser gaat (één veld = meteen). Het veld gaat alleen in het geheugen naar Klembord delen
     *  (GevoeligDoorgeven), niet via het klembord van Android en niet door de WebView; daar verstuurt Rene het met een tik. */
    private void naarBrowser(WachtwoordKluis.Item i) {
        if (!nogOpen()) { finish(); return; }
        List<String> namen = new ArrayList<>();
        List<String> soorten = new ArrayList<>();
        if (!i.gebruiker.isEmpty()) { namen.add(tr("Gebruikersnaam", "Username")); soorten.add("gebruiker"); }
        if (!i.wachtwoord.isEmpty()) { namen.add(tr("Wachtwoord", "Password")); soorten.add("wachtwoord"); }
        if (Totp.lees(i.totp) != null) { namen.add(tr("2FA-code", "2FA code")); soorten.add("code"); }
        if (soorten.isEmpty()) return;
        if (soorten.size() == 1) { naarBrowser(i, soorten.get(0)); return; }
        new AlertDialog.Builder(this).setTitle(tr("Wat naar de browser sturen?", "What to send to the browser?"))
                .setItems(namen.toArray(new String[0]), (d, w) -> { if (nogOpen()) naarBrowser(i, soorten.get(w)); else finish(); }).show();
    }

    private void naarBrowser(WachtwoordKluis.Item i, String soort) {
        GevoeligDoorgeven.Waarde w;
        if ("gebruiker".equals(soort)) { final String g = i.gebruiker; w = () -> g; }
        else if ("wachtwoord".equals(soort)) { final String g = i.wachtwoord; w = () -> g; }
        else {
            final Totp.Sleutel k = Totp.lees(i.totp);
            if (k == null) return;
            w = () -> Totp.code(k, System.currentTimeMillis()); // pas bij versturen: dan is de code nog vers
        }
        if (!GevoeligDoorgeven.zet(GevoeligDoorgeven.KLEMBORD, soort, i.titel, w, SystemClock.elapsedRealtime())) return;
        App.log(this, "WACHTWOORDEN", "naar de browser klaargezet");
        // Ook als Klembord delen nooit opengaat (slot geweigerd, openen mislukt): na de geldigheidstijd echt uit het geheugen
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> GevoeligDoorgeven.kijk(GevoeligDoorgeven.KLEMBORD, SystemClock.elapsedRealtime()), GevoeligDoorgeven.GELDIG_MS + 1000);
        // Tools (singleTask) komt naar voren; dit venster gaat uit beeld en dus op slot
        try { startActivity(new Intent(this, MainActivity.class).putExtra("open", "klembord-ww").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { GevoeligDoorgeven.wis(GevoeligDoorgeven.KLEMBORD); toast(tr("Klembord delen openen lukte niet.", "Could not open Clipboard sharing.")); }
    }

    private String toonUitleg(int sec) { return tr("Wachtwoord tonen, ", "Show password for ") + duur(sec); }

    /** Toont een wachtwoord zoveel seconden in {@code w} (één tegelijk). */
    private void toon(TextView w, String wachtwoord, int sec) {
        verberg();
        getoond = w;
        w.setText(gekleurd(WachtwoordLijst.kort(wachtwoord, 4096)));
        h.postAtTime(this::verberg, w, SystemClock.uptimeMillis() + sec * 1000L);
    }

    /** Cijfers en leestekens in een eigen kleur (instelling), zodat een wachtwoord makkelijker over te typen is. */
    private CharSequence gekleurd(String t) {
        if (!WachtwoordInstellingen.aan(this, WachtwoordInstellingen.KLEUR)) return t;
        android.text.SpannableString s = new android.text.SpannableString(t);
        for (int n = 0; n < t.length(); ) {
            int c = t.codePointAt(n), e = n + Character.charCount(c);
            if (!Character.isLetter(c)) s.setSpan(new android.text.style.ForegroundColorSpan(Character.isDigit(c) ? primary : sterkteKleur(2)),
                    n, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            n = e;
        }
        return s;
    }

    /** De 2FA-code van nu, elke seconde bijgewerkt zolang dit scherm open is. */
    private void code(LinearLayout c, String totp) {
        Totp.Sleutel k = Totp.lees(totp);
        if (k == null) { veld(c, tr("2FA-code", "2FA code"), tr("Deze 2FA-sleutel kan Tools niet lezen.", "Tools cannot read this 2FA key."), 15); return; }
        TextView code = veld(c, tr("2FA-code", "2FA code"), "", 26,
                icoon(R.drawable.ic_ww_kopie, tr("Code kopiëren", "Copy code"), () -> WachtwoordLijst.kopieer(this, stijl(), Totp.code(k, System.currentTimeMillis()), true)));
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setTextColor(primary);
        if (Build.VERSION.SDK_INT >= 34) code.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        TextView rest = new TextView(this);
        rest.setTextSize(13); rest.setTextColor(muted); rest.setPadding(0, 0, 0, dp(8));
        c.addView(rest);
        new Tikker(this, k, code, rest).run();
    }

    /** Werkt de 2FA-code en de resterende tijd elke seconde bij (tot het scherm verandert: token TIK). */
    static final class Tikker implements Runnable {
        private final WachtwoordenActivity a;
        private final Totp.Sleutel k;
        private final TextView code, rest;
        Tikker(WachtwoordenActivity a, Totp.Sleutel k, TextView code, TextView rest) { this.a = a; this.k = k; this.code = code; this.rest = rest; }
        @Override public void run() {
            long t = System.currentTimeMillis();
            code.setText(Totp.leesbaar(Totp.code(k, t)));
            int s = Totp.over(k, t);
            rest.setText(s == 1 ? a.tr("Nog 1 seconde geldig", "Valid for 1 more second") : a.tr("Nog ", "Valid for ") + s + a.tr(" seconden geldig", " more seconds"));
            a.h.postAtTime(this, a.TIK, SystemClock.uptimeMillis() + 1000 - t % 1000);
        }
    }

    private void verschil(LinearLayout p, WachtwoordKluis.Item i) {
        WachtwoordKluis.Item c = i.conflict;
        String bron = bronNaam(i.bron);
        kop(p, tr("Veranderd in ", "Changed in ") + bron);
        List<String> anders = new ArrayList<>();
        if (!c.titel.equals(i.titel)) anders.add(tr("titel", "title"));
        if (!c.gebruiker.equals(i.gebruiker)) anders.add(tr("gebruikersnaam", "username"));
        if (!c.wachtwoord.equals(i.wachtwoord)) anders.add(tr("wachtwoord", "password"));
        if (!c.websites.equals(i.websites)) anders.add(tr("website", "website"));
        if (!c.totp.equals(i.totp)) anders.add(tr("2FA-sleutel", "2FA key"));
        if (!c.notitie.equals(i.notitie)) anders.add(tr("notitie", "note"));
        label(p, tr("Je hebt dit item hier aangepast, en in ", "You edited this item here, and in ") + bron
                + tr(" is het ook veranderd", " it changed too") + (anders.isEmpty() ? "." : " (" + TextUtils.join(", ", anders) + ")."), 15, ink);
        if (!c.gebruiker.equals(i.gebruiker)) label(p, tr("Gebruikersnaam in ", "Username in ") + bron + ": " + WachtwoordLijst.kort(c.gebruiker, 200), 14, muted);
        rij(p, knop(tr("Versie van ", "Use ") + bron + tr(" nemen", " version"), false, () -> {
            if (!nogOpen()) { finish(); return; }
            if (kluis.neemOver(i.id, System.currentTimeMillis())) opslaan();
            detail(i.id);
        }), knop(tr("Mijn versie houden", "Keep my version"), false, () -> {
            if (!nogOpen()) { finish(); return; }
            if (kluis.houdEigen(i.id)) opslaan();
            detail(i.id);
        }));
    }

    /** Wat verwijderen nu doet (de prullenbak, met het ingestelde aantal dagen). */
    private String pbUitleg() {
        return tr("Het gaat naar de prullenbak (⋯ → Prullenbak) en blijft daar ", "It goes to the bin (⋯ → Bin) and stays there for ")
                + dagenTekst(kluis.dagen) + tr("; daarna gaat het vanzelf definitief weg.", "; then it is removed for good by itself.");
    }

    private void verwijder(String id) {
        WachtwoordKluis.Item i = kluis == null ? null : kluis.zoek(id);
        if (i == null) return;
        String vraag = pbUitleg();
        if (!i.bron.isEmpty()) vraag += " " + tr("Het komt niet terug als je bijwerkt uit ", "It will not come back when you update from ") + bronNaam(i.bron)
                + tr(". In ", ". In ") + bronNaam(i.bron) + tr(" zelf blijft het staan.", " itself it stays.");
        new AlertDialog.Builder(this)
                .setTitle(tr("Naar de prullenbak?", "Move to bin?"))
                .setMessage(vraag)
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Verwijderen", "Delete"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kluis.verwijder(id, System.currentTimeMillis())) opslaan();
                    lijst(tr("In de prullenbak gezet.", "Moved to the bin."));
                }).show();
    }

    // ---------- prullenbak, versies en instellingen ----------

    /** Kop van een subscherm: terug, titel. */
    void kopBalk(LinearLayout p, String titel, Runnable weg) {
        terug = weg;
        LinearLayout kop = new LinearLayout(this);
        kop.setOrientation(LinearLayout.HORIZONTAL);
        kop.setGravity(Gravity.CENTER_VERTICAL);
        kop.addView(icoon(R.drawable.ic_ww_terug, tr("Terug", "Back"), weg));
        TextView t = new TextView(this);
        t.setText(titel); t.setTextSize(24); t.setTextColor(ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        kopje(t);
        kop.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(kop);
    }

    String datum(long t) { return Regio.fmt(this, "dd-MM-yyyy", t); }

    private String dagenTekst(int d) { return d == 1 ? tr("1 dag", "1 day") : d + tr(" dagen", " days"); }

    private String redenTekst(String r) {
        switch (r) {
            case WachtwoordKluis.REDEN_BRON: return tr("niet meer in de bron", "no longer in the source");
            case WachtwoordKluis.REDEN_BRONLEEG: return tr("bron opnieuw begonnen", "source started over");
            case WachtwoordKluis.REDEN_LEEG: return tr("kluis leeggemaakt", "vault emptied");
            default: return tr("zelf verwijderd", "deleted by you");
        }
    }

    /** De pagina van de prullenbak (alleen in het geheugen). */
    private int pbPag;

    /** De prullenbak: wat weggehaald is, met wanneer het vanzelf definitief weggaat. */
    private void prullenbak(String melding) {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = pagina();
        kopBalk(p, tr("Prullenbak", "Bin"), () -> { pbPag = 0; lijst(""); });
        TextView m = label(p, melding, 15, ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int n = kluis.prullenbak.size();
        label(p, tr("Wat je verwijdert blijft hier ", "What you delete stays here for ") + dagenTekst(kluis.dagen)
                + tr(" staan en gaat daarna vanzelf definitief weg. Hoe lang stel je in bij ⋯ → Instellingen.",
                ", then it is removed for good by itself. Set how long under ⋯ → Settings."), 14, muted);
        if (n == 0) { label(p, tr("De prullenbak is leeg.", "The bin is empty."), 16, ink); return; }
        LinearLayout c = kaart(p, n == 1 ? tr("1 item", "1 item") : n + tr(" items", " items"));
        int g = perPagina();
        pbPag = LijstPagina.klem(pbPag, n, g);
        for (WachtwoordKluis.Item i : LijstPagina.deel(kluis.prullenbak, pbPag, g)) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setMinimumHeight(dp(56));
            r.setPadding(0, dp(8), dp(10), dp(8));
            r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
            TextView t = new TextView(this);
            t.setText(i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160));
            t.setTextSize(16); t.setTextColor(ink); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
            TextView o = new TextView(this);
            o.setText(tr("Verwijderd ", "Deleted ") + datum(i.verwijderd) + " (" + redenTekst(i.reden) + ") · "
                    + tr("weg op ", "gone on ") + datum(kluis.wegOp(i)));
            o.setTextSize(13); o.setTextColor(muted);
            r.addView(t); r.addView(o);
            r.setOnClickListener(v -> pbItem(i.id));
            c.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        View pb = LijstPagina.balk(this, pbPag, n, g, ink, muted, primary, onPrimary, en, nr -> { pbPag = nr; prullenbak(""); });
        if (pb != null) c.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        rij(p, knop(tr("Alles terugzetten", "Restore all"), false, () -> new AlertDialog.Builder(this)
                        .setTitle(tr("Alles terugzetten?", "Restore all?"))
                        .setMessage(n + tr(" items komen terug in je kluis.", " items come back into your vault."))
                        .setNegativeButton(tr("Annuleren", "Cancel"), null)
                        .setPositiveButton(tr("Terugzetten", "Restore"), (d, w) -> {
                            if (!nogOpen()) { finish(); return; }
                            int terugN = kluis.allesTerug();
                            if (terugN > 0) opslaan();
                            App.log(getApplicationContext(), "WACHTWOORDEN", "prullenbak: " + terugN + " teruggezet");
                            prullenbak(terugN == 1 ? tr("1 item teruggezet.", "1 item restored.") : terugN + tr(" items teruggezet.", " items restored."));
                        }).show()),
                knop(tr("Prullenbak legen", "Empty bin"), false, () -> new AlertDialog.Builder(this)
                        .setTitle(tr("Prullenbak legen?", "Empty the bin?"))
                        .setMessage(n + tr(" items gaan definitief weg. Dit kun je niet ongedaan maken.", " items are removed for good. This cannot be undone."))
                        .setNegativeButton(tr("Annuleren", "Cancel"), null)
                        .setPositiveButton(tr("Legen", "Empty"), (d, w) -> {
                            if (!nogOpen()) { finish(); return; }
                            int weg = kluis.leegPrullenbak();
                            opslaan();
                            App.log(getApplicationContext(), "WACHTWOORDEN", "prullenbak: geleegd, " + weg + " definitief weg");
                            prullenbak(tr("De prullenbak is geleegd.", "The bin has been emptied."));
                        }).show()));
    }

    /** Eén item in de prullenbak: wat erin stond, terugzetten of definitief weg. */
    private void pbItem(String id) {
        if (!nogOpen()) { finish(); return; }
        WachtwoordKluis.Item i = kluis.inPrullenbak(id);
        if (i == null) { prullenbak(""); return; }
        LinearLayout p = pagina();
        kopBalk(p, i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160), () -> prullenbak(""));
        label(p, tr("Verwijderd op ", "Deleted on ") + datum(i.verwijderd) + " (" + redenTekst(i.reden) + "). "
                + tr("Gaat vanzelf definitief weg op ", "Removed for good by itself on ") + datum(kluis.wegOp(i)) + ".", 14, muted);
        inhoud(p, i, i.titel);
        actie(p, tr("Terugzetten", "Restore"), true, () -> {
            if (!nogOpen()) { finish(); return; }
            WachtwoordKluis.Item t = kluis.terugzetten(id);
            if (t == null) { prullenbak(tr("Terugzetten is niet gelukt (je kluis is vol).", "Restoring failed (your vault is full).")); return; }
            opslaan();
            App.log(getApplicationContext(), "WACHTWOORDEN", "prullenbak: 1 teruggezet");
            boolean los = t.bron.isEmpty() && !t.herkomst.isEmpty();
            prullenbak(tr("Teruggezet", "Restored") + (los ? tr(", los van ", ", separate from ") + bronNaam(t.herkomst) : "") + ".");
        });
        Button v = actie(p, tr("Definitief verwijderen", "Delete for good"), false, () -> new AlertDialog.Builder(this)
                .setTitle(tr("Definitief verwijderen?", "Delete for good?"))
                .setMessage(tr("Dit kun je niet ongedaan maken.", "This cannot be undone."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Verwijderen", "Delete"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kluis.definitief(id)) opslaan();
                    prullenbak(tr("Definitief verwijderd.", "Deleted for good."));
                }).show());
        v.setTextColor(sterkteKleur(0));
    }

    /** De inhoud van een item of eerdere versie, alleen bekijken: gebruikersnaam, wachtwoord (tonen), websites, notitie. */
    private void inhoud(LinearLayout p, WachtwoordKluis.Item v, String naam) {
        LinearLayout c = kaart(p, null);
        if (!v.titel.isEmpty()) veld(c, tr("Titel", "Title"), WachtwoordLijst.kort(v.titel, 1024), 16);
        if (!v.gebruiker.isEmpty()) veld(c, tr("Gebruikersnaam", "Username"), WachtwoordLijst.kort(v.gebruiker, 1024), 16,
                icoon(R.drawable.ic_ww_kopie, tr("Gebruikersnaam kopiëren", "Copy username"), () -> WachtwoordLijst.kopieer(this, stijl(), v.gebruiker, false)));
        if (!v.wachtwoord.isEmpty()) {
            final TextView[] w = new TextView[1];
            int toon = WachtwoordInstellingen.toonSec(this);
            ImageButton oog = icoon(R.drawable.ic_oog, toonUitleg(toon), () -> {
                if (getoond == w[0]) verberg(); else toon(w[0], v.wachtwoord, toon);
            });
            w[0] = veld(c, tr("Wachtwoord", "Password"), "••••••••", 16, oog,
                    icoon(R.drawable.ic_ww_kopie, tr("Wachtwoord kopiëren", "Copy password"), () -> WachtwoordLijst.kopieer(this, stijl(), v.wachtwoord, true)));
            w[0].setTypeface(Typeface.MONOSPACE);
            if (Build.VERSION.SDK_INT >= 34) w[0].setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        }
        if (!v.totp.isEmpty()) veld(c, tr("2FA-sleutel", "2FA key"), tr("ingesteld", "set"), 15);
        if (!v.codes.isEmpty()) veld(c, tr("Herstelcodes van de website", "Recovery codes from the website"), auth.codesTekst(v.codes), 15);
        for (String s : v.websites) veld(c, tr("Website", "Website"), WachtwoordLijst.kort(s, 1024), 15);
        if (!v.notitie.isEmpty()) veld(c, tr("Notitie", "Note"), WachtwoordLijst.kort(v.notitie, WachtwoordKluis.MAX_NOTITIE), 15);
    }

    /** Wat er in een versie anders is dan in het item van nu. */
    private String verschilTekst(WachtwoordKluis.Item v, WachtwoordKluis.Item nu) {
        List<String> anders = new ArrayList<>();
        if (!v.titel.equals(nu.titel)) anders.add(tr("titel", "title"));
        if (!v.gebruiker.equals(nu.gebruiker)) anders.add(tr("gebruikersnaam", "username"));
        if (!v.wachtwoord.equals(nu.wachtwoord)) anders.add(tr("wachtwoord", "password"));
        if (!v.websites.equals(nu.websites)) anders.add(tr("website", "website"));
        if (!v.totp.equals(nu.totp)) anders.add(tr("2FA-sleutel", "2FA key"));
        if (!v.codes.equals(nu.codes)) anders.add(tr("herstelcodes", "recovery codes"));
        if (!v.notitie.equals(nu.notitie)) anders.add(tr("notitie", "note"));
        if (!v.soort.equals(nu.soort)) anders.add(tr("soort", "type"));
        return anders.isEmpty() ? tr("gelijk aan nu", "same as now") : tr("anders: ", "differs: ") + TextUtils.join(", ", anders);
    }

    private String doorTekst(String door) {
        switch (door) {
            case WachtwoordKluis.DOOR_TERUG: return tr("vervangen bij terugzetten", "replaced when restoring");
            case WachtwoordKluis.KEEPASS: return tr("vervangen door KeePass", "replaced by KeePass");
            case WachtwoordKluis.BITWARDEN: return tr("vervangen door Bitwarden", "replaced by Bitwarden");
            default: return tr("vervangen door jou", "replaced by you");
        }
    }

    /** Eerdere versies van een item, nieuwste eerst. */
    private void versies(String id) {
        if (!nogOpen()) { finish(); return; }
        WachtwoordKluis.Item i = kluis.zoek(id);
        if (i == null) { lijst(""); return; }
        LinearLayout p = pagina();
        kopBalk(p, tr("Eerdere versies", "Earlier versions"), () -> detail(id));
        label(p, tr("Tools bewaart per item de laatste ", "Tools keeps the last ") + kluis.maxVersies
                + tr(" versies (in te stellen bij ⋯ → Instellingen). Tik op een versie om hem te bekijken of terug te zetten.",
                " versions per item (set under ⋯ → Settings). Tap a version to view or restore it."), 14, muted);
        if (i.versies.isEmpty()) { label(p, tr("Nog geen eerdere versies.", "No earlier versions yet."), 16, ink); return; }
        LinearLayout c = kaart(p, null);
        if (!id.equals(versiesVan)) { versiesVan = id; versiesPag = 0; }
        int g = perPagina();
        versiesPag = LijstPagina.klem(versiesPag, i.versies.size(), g);
        int van = versiesPag * g, tot = Math.min(i.versies.size(), van + g);
        for (int n = van; n < tot; n++) {
            WachtwoordKluis.Versie v = i.versies.get(n);
            final int nr = n;
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setMinimumHeight(dp(56));
            r.setPadding(0, dp(8), dp(10), dp(8));
            r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
            TextView t = new TextView(this);
            t.setText((v.inhoud.gewijzigd > 0 ? Regio.fmt(this, "dd-MM-yyyy HH:mm", v.inhoud.gewijzigd) + " – " : tr("Tot ", "Until "))
                    + Regio.fmt(this, "dd-MM-yyyy HH:mm", v.tot));
            t.setTextSize(16); t.setTextColor(ink);
            TextView o = new TextView(this);
            o.setText(doorTekst(v.door) + " · " + verschilTekst(v.inhoud, i));
            o.setTextSize(13); o.setTextColor(muted);
            r.addView(t); r.addView(o);
            r.setOnClickListener(x -> versie(id, nr));
            c.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        View pb = LijstPagina.balk(this, versiesPag, i.versies.size(), g, ink, muted, primary, onPrimary, en,
                pag -> { versiesPag = pag; versies(id); });
        if (pb != null) c.addView(pb, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Van welk item de versies open zijn en op welke pagina (alleen in het geheugen). */
    private String versiesVan;
    private int versiesPag;

    /** Eén eerdere versie: bekijken en terugzetten. */
    private void versie(String id, int nr) {
        if (!nogOpen()) { finish(); return; }
        WachtwoordKluis.Item i = kluis.zoek(id);
        if (i == null || nr < 0 || nr >= i.versies.size()) { versies(id); return; }
        WachtwoordKluis.Versie v = i.versies.get(nr);
        LinearLayout p = pagina();
        kopBalk(p, tr("Versie van ", "Version of ") + Regio.fmt(this, "dd-MM-yyyy HH:mm", v.tot), () -> versies(id));
        label(p, doorTekst(v.door) + " · " + verschilTekst(v.inhoud, i), 14, muted);
        inhoud(p, v.inhoud, i.titel);
        actie(p, tr("Deze versie terugzetten", "Restore this version"), true, () -> new AlertDialog.Builder(this)
                .setTitle(tr("Deze versie terugzetten?", "Restore this version?"))
                .setMessage(tr("Wat er nu staat wordt zelf een eerdere versie, dus je kunt altijd terug.", "What is there now becomes an earlier version itself, so you can always go back.")
                        + (i.bron.isEmpty() ? "" : " " + tr("Het item telt daarna als hier aangepast; een wijziging in ", "Afterwards the item counts as edited here; a change in ")
                        + bronNaam(i.bron) + tr(" zie je dan als verschil.", " then shows as a difference.")))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Terugzetten", "Restore"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kluis.herstelVersie(id, nr, System.currentTimeMillis())) {
                        opslaan();
                        App.log(getApplicationContext(), "WACHTWOORDEN", "versie teruggezet");
                    }
                    detail(id);
                }).show());
    }

    /** Een keuzelijst voor één instelling. */
    private void keuze(LinearLayout c, String naam, int[] keuzes, int nu, java.util.function.IntFunction<String> tekst, String sleutel, Runnable daarna) {
        TextView w = veld(c, naam, tekst.apply(nu), 16);
        View r = (View) w.getParent().getParent();
        r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
        r.setContentDescription(naam + ": " + tekst.apply(nu));
        r.setOnClickListener(x -> kiesWaarde(naam, keuzes, nu, tekst, sleutel, daarna));
    }

    void keuze(LinearLayout c, String naam, WachtwoordInstellingen.Keuze k, java.util.function.IntFunction<String> tekst, Runnable daarna) {
        keuze(c, naam, k.waarden, WachtwoordInstellingen.lees(this, k), tekst, k.sleutel, daarna);
    }

    /** Het venster met de keuzes van één instelling. */
    private void kiesWaarde(String naam, int[] keuzes, int nu, java.util.function.IntFunction<String> tekst, String sleutel, Runnable daarna) {
        String[] namen = new String[keuzes.length];
        int gekozen = 0;
        for (int k = 0; k < keuzes.length; k++) { namen[k] = tekst.apply(keuzes[k]); if (keuzes[k] == nu) gekozen = k; }
        new AlertDialog.Builder(this).setTitle(naam).setSingleChoiceItems(namen, gekozen, (d, k) -> {
            d.dismiss();
            if (!nogOpen()) { finish(); return; }
            WachtwoordInstellingen.zet(getApplicationContext(), sleutel, keuzes[k]);
            daarna.run();
        }).setNegativeButton(tr("Annuleren", "Cancel"), null).show();
    }

    /** Een schakelaar voor een instelling die aan of uit is; {@code uitleg} mag null zijn. */
    void schakel(LinearLayout c, String naam, String uitleg, WachtwoordInstellingen.Keuze k, Runnable daarna) {
        android.widget.Switch s = new android.widget.Switch(this);
        s.setText(uitleg == null ? naam : naam + "\n" + uitleg);
        if (uitleg != null) {
            android.text.SpannableString t = new android.text.SpannableString(naam + "\n" + uitleg);
            t.setSpan(new android.text.style.RelativeSizeSpan(0.8f), naam.length() + 1, t.length(), 0);
            t.setSpan(new android.text.style.ForegroundColorSpan(muted), naam.length() + 1, t.length(), 0);
            s.setText(t);
        }
        s.setTextSize(maat(16)); s.setTextColor(ink);
        s.setMinHeight(dp(56));
        s.setPadding(0, dp(6), dp(10), dp(6));
        int[][] standen = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new android.content.res.ColorStateList(standen, new int[]{primary, muted}));
        s.setTrackTintList(new android.content.res.ColorStateList(standen, new int[]{(primary & 0x00FFFFFF) | 0x80000000, 0x557F7F7F}));
        s.setChecked(WachtwoordInstellingen.aan(this, k));
        s.setOnCheckedChangeListener((v, aan) -> {
            if (!nogOpen()) { finish(); return; }
            WachtwoordInstellingen.zet(getApplicationContext(), k.sleutel, aan ? 1 : 0);
            if (daarna != null) daarna.run();
        });
        c.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Een rij naar een eigen scherm, met kort de stand. */
    void naarRij(LinearLayout c, String naam, String stand, Runnable open) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(60));
        r.setPadding(0, dp(6), 0, dp(6));
        LinearLayout kol = new LinearLayout(this);
        kol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(naam); t.setTextSize(maat(16)); t.setTextColor(ink);
        TextView o = new TextView(this);
        o.setText(stand); o.setTextSize(maat(13)); o.setTextColor(muted);
        kol.addView(t); kol.addView(o);
        r.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        TextView pijl = new TextView(this);
        pijl.setText("›"); pijl.setTextSize(24); pijl.setTextColor(muted); pijl.setGravity(Gravity.CENTER);
        pijl.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(pijl, new LinearLayout.LayoutParams(dp(40), dp(48)));
        r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
        r.setContentDescription(naam + ": " + stand);
        r.setOnClickListener(v -> { if (nogOpen()) open.run(); else finish(); });
        c.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Seconden als leesbare tijd: "45 seconden", "2 minuten". */
    private String duur(int sec) {
        if (sec % 60 != 0) return sec + tr(" seconden", " seconds");
        return sec == 60 ? tr("1 minuut", "1 minute") : sec / 60 + tr(" minuten", " minutes");
    }

    /** Dagen als leesbare tijd: "90 dagen", "1 jaar". */
    private String duurDagen(int d) {
        if (d < 365) return dagenTekst(d);
        return d == 365 ? tr("1 jaar", "1 year") : d / 365 + tr(" jaar", " years");
    }

    /** Na een andere keuze bij Bitwarden: de koppeling aan of uit en de achtergrondtaak opnieuw plannen. */
    private void bwPlannen(boolean aanUit) {
        final Context app = getApplicationContext();
        final int min = WachtwoordInstellingen.prefs(app).getInt("bwMin", WachtwoordInstellingen.BW_STD);
        new Thread(App.veilig(() -> {
            boolean ok;
            try {
                boolean aan = aanUit ? min > 0 : BitwardenLocal.status(app).optBoolean("auto");
                if (aanUit) BitwardenLocal.setAuto(app, aan);
                ok = BitwardenSyncJob.schedule(app, aan);
                App.log(app, "BITWARDEN", "instelling: " + (aan ? "ophalen elke " + WachtwoordInstellingen.bwMin(app) + " min"
                        + (WachtwoordInstellingen.bwWifi(app) ? ", alleen wifi" : "") : "ophalen uit"));
            } catch (Exception e) { ok = false; }
            final boolean gelukt = ok;
            h.post(() -> {
                if (!nogOpen()) return;
                if (!gelukt) toast(tr("De achtergrondtaak kon niet worden gepland.", "Could not schedule the background task."));
                if (instBw) instBitwarden();
            });
        }), "wachtwoorden-bitwarden-plan").start();
    }

    // ---------- instellingen: een overzicht met eigen schermen (geen lange pagina) ----------

    /** Staat het scherm Bitwarden Cloud van de instellingen open? (Een klaar geplande taak tekent alleen dat scherm opnieuw.) */
    private boolean instBw;

    LinearLayout instScherm(String titel, Runnable weg) {
        LinearLayout p = pagina();
        instBw = false;
        kopBalk(p, titel, weg);
        return p;
    }

    private JSONObject bwStand() {
        try { return BitwardenLocal.status(getApplicationContext()); } catch (Exception e) { return new JSONObject(); }
    }

    /** Instellingen van de wachtwoordmanager. */
    void instellingen() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Instellingen", "Settings"), () -> lijst(""));
        LinearLayout c = kaart(p, tr("Weergave", "View"));
        naarRij(c, tr("Lijst", "List"), (boom ? tr("Mappen als boom", "Folders as a tree") : tr("Mappen als verkenner", "Folders as an explorer")) + " · "
                + sorteerTekst(WachtwoordInstellingen.lees(this, WachtwoordInstellingen.SORTEER)), this::instLijst);
        naarRij(c, tr("Rijen", "Rows"), hoogteTekst(rijhoogte) + " · " + tr("tekst ", "text ") + tekstPct + "%", this::instRijen);
        naarRij(c, tr("Geopend item", "Opened item"), WachtwoordInstellingen.aan(this, WachtwoordInstellingen.METEEN_TONEN)
                ? tr("Wachtwoord meteen zichtbaar", "Password visible right away") : tr("Wachtwoord verborgen tot je tikt", "Password hidden until you tap"), this::instItem);

        c = kaart(p, tr("Gedrag", "Behaviour"));
        int even = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.EVEN_WEG);
        naarRij(c, tr("Beveiliging", "Security"), tr("Op slot na ", "Locks after ") + duur(WachtwoordInstellingen.slotMin(this) * 60)
                + (even == 0 ? tr(" en zodra je weggaat", " and as soon as you leave") : tr(", of ", ", or ") + duur(even) + tr(" weg", " away")), this::instVeilig);
        naarRij(c, tr("Nieuw item en wachtwoord maken", "New item and password generator"),
                WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GEN_LENGTE) + tr(" tekens", " characters"), this::instNieuw);
        int oud = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GZ_OUD);
        naarRij(c, "Authenticator", auth.instStand(), () -> auth.instellingen(this::instellingen));
        naarRij(c, tr("Veilig delen", "Share securely"), delen.instStand(), delen::instellingen);
        naarRij(c, tr("Gezondheid", "Health"), oud == 0 ? tr("Leeftijd niet nakijken", "Age not checked") : tr("Oud na ", "Old after ") + duurDagen(oud), this::instGezond);

        c = kaart(p, tr("Bewaren", "Storage"));
        naarRij(c, tr("Prullenbak en versies", "Bin and versions"), dagenTekst(WachtwoordInstellingen.dagen(this)) + " · "
                + WachtwoordInstellingen.versies(this) + tr(" versies", " versions"), this::instBewaren);
        JSONObject st = bwStand();
        naarRij(c, "Bitwarden Cloud", !st.optBoolean("linked") ? tr("Niet gekoppeld", "Not connected")
                : st.optBoolean("auto") ? bwTekst(WachtwoordInstellingen.bwMin(this)) : tr("Alleen met de hand", "Only by hand"), this::instBitwarden);
        naarRij(c, tr("Back-up", "Backup"), tr("Mee in Alle appgegevens", "Included in All app data"), this::instBackup);
    }

    private String hoogteTekst(int n) {
        return n == 0 ? tr("Compact", "Compact") : n == 2 ? tr("Ruim", "Spacious") : tr("Normaal", "Normal");
    }

    /** Weergave: de lijst (mappen, volgorde, filters). */
    private void instLijst() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Lijst", "List"), this::instellingen);
        LinearLayout c = kaart(p, null);
        TextView w = veld(c, tr("Weergave van mappen", "Folder view"), boom ? tr("Boom: mappen in- en uitklappen in één lijst", "Tree: expand and collapse folders in one list")
                : tr("Verkenner: map voor map, met een pad bovenaan", "Explorer: folder by folder, with a path at the top"), 16);
        View wr = (View) w.getParent().getParent();
        wr.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
        wr.setOnClickListener(x -> weergaveKiezen(this::instLijst));
        Runnable weer = () -> { resetLijstPositie(); instLijst(); };
        keuze(c, tr("Sorteren", "Sort"), WachtwoordInstellingen.SORTEER, this::sorteerTekst, weer);
        schakel(c, tr("Favorieten bovenaan", "Favourites on top"), tr("Niet bij zoeken of een filter", "Not when searching or filtering"), WachtwoordInstellingen.FAV_BOVEN, this::resetLijstPositie);
        String[] f = {tr("Alles", "All"), tr("Favorieten", "Favourites"), tr("Logins", "Logins"), tr("Notities", "Notes"), tr("Items met 2FA", "Items with 2FA")};
        keuze(c, tr("De kluis opent met", "The vault opens with"), WachtwoordInstellingen.OPENT_OP, n -> f[n], weer);
        schakel(c, tr("Filterknoppen boven de lijst", "Filter buttons above the list"), tr("Uit: filteren gaat via ⋯ → Filteren", "Off: filter using ⋯ → Filter"),
                WachtwoordInstellingen.FILTERKNOPPEN, null);
        keuze(c, tr("Rijen per pagina", "Rows per page"), WachtwoordInstellingen.PER_PAGINA,
                n -> n == 0 ? tr("Zoals in de rest van de app (", "Same as the rest of the app (") + LijstPagina.grootte(this) + ")" : String.valueOf(n), weer);
        actie(p, tr("Standaardweergave", "Default view"), false, () -> new AlertDialog.Builder(this)
                .setTitle(tr("Standaardweergave terugzetten?", "Restore the default view?"))
                .setMessage(tr("De instellingen van Lijst, Rijen en Geopend item gaan terug naar het begin. Je wachtwoorden en de andere instellingen blijven zoals ze zijn.",
                        "The settings of List, Rows and Opened item go back to the start. Your passwords and the other settings stay as they are."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Terugzetten", "Restore"), (d, x) -> {
                    if (!nogOpen()) { finish(); return; }
                    WachtwoordInstellingen.standaardWeergave(this);
                    boom = false;
                    resetLijstPositie();
                    instLijst();
                }).show());
    }

    /** Weergave: hoe een rij eruitziet en wat een tik doet, met een voorbeeld bovenaan. */
    private void instRijen() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Rijen", "Rows"), this::instellingen);
        LinearLayout v = kaart(p, tr("Voorbeeld", "Example"));
        voorbeeldRij(v);
        LinearLayout c = kaart(p, null);
        keuze(c, tr("Hoogte van een rij", "Row height"), WachtwoordInstellingen.RIJHOOGTE, this::hoogteTekst, this::instRijen);
        keuze(c, tr("Tekstgrootte", "Text size"), WachtwoordInstellingen.TEKST, n -> n + "%", this::instRijen);
        String[] pic = {tr("Letter in kleur", "Letter in colour"), tr("Letter zonder kleur", "Letter without colour"), tr("Geen", "None")};
        keuze(c, tr("Pictogram", "Icon"), WachtwoordInstellingen.PICTOGRAM, n -> pic[n], this::instRijen);
        String[] ond = {tr("Gebruikersnaam", "Username"), tr("Website", "Website"), tr("Gebruikersnaam en website", "Username and website"), tr("Niets", "Nothing")};
        keuze(c, tr("Onder de naam", "Below the name"), WachtwoordInstellingen.ONDER, n -> ond[n], this::instRijen);
        String[] kop = {tr("Wachtwoord", "Password"), tr("Gebruikersnaam", "Username"), tr("2FA-code", "2FA code"), tr("Geen knop", "No button")};
        keuze(c, tr("De knop rechts kopieert", "The button on the right copies"), WachtwoordInstellingen.KOPIEERKNOP, n -> kop[n], this::instRijen);
        String[] tikken = {tr("Openen", "Open it"), tr("Wachtwoord kopiëren", "Copy the password"), tr("Menu met alle acties", "Menu with all actions")};
        keuze(c, tr("Tik op een item", "Tap an item"), WachtwoordInstellingen.TIK, n -> tikken[n], this::instRijen);
        schakel(c, tr("Tonen waar een item vandaan komt", "Show where an item comes from"), tr("Als je meer dan één bron hebt", "If you have more than one source"),
                WachtwoordInstellingen.HERKOMST, this::instRijen);
        if (tik == 1) label(p, tr("Openen kan dan met lang drukken → Openen. Een item zonder wachtwoord opent gewoon met een tik.",
                "To open an item, long-press it → Open. An item without a password still opens with a tap."), 13, muted);
    }

    /** Een rij met verzonnen gegevens; niet aan te tikken. */
    private void voorbeeldRij(LinearLayout doel) {
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.id = "voorbeeld"; i.titel = tr("Webwinkel", "Web shop"); i.gebruiker = tr("naam@voorbeeld.nl", "name@example.com");
        i.wachtwoord = "voorbeeld"; i.totp = "JBSWY3DPEHPK3PXP"; i.favoriet = true;
        i.websites = new ArrayList<>(java.util.Collections.singletonList("https://www.voorbeeld.nl"));
        FrameLayout vak = new FrameLayout(this);
        View r = rij(i);
        r.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        vak.addView(r, new FrameLayout.LayoutParams(-1, -2));
        View dek = new View(this);
        dek.setClickable(true);
        dek.setFocusable(false);
        dek.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        vak.addView(dek, new FrameLayout.LayoutParams(-1, -1));
        doel.addView(vak, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Weergave: een geopend item. */
    private void instItem() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Geopend item", "Opened item"), this::instellingen);
        LinearLayout c = kaart(p, null);
        schakel(c, tr("Wachtwoord meteen tonen", "Show the password right away"), tr("Let op wie er meekijkt. Het gaat na ", "Mind who is watching. It hides again after ")
                + duur(WachtwoordInstellingen.toonSec(this)) + tr(" weer dicht", ""), WachtwoordInstellingen.METEEN_TONEN, null);
        schakel(c, tr("Cijfers en leestekens in kleur", "Digits and symbols in colour"), tr("Handig bij overtypen", "Handy when typing it over"), WachtwoordInstellingen.KLEUR, null);
        schakel(c, tr("Sterkte van het wachtwoord", "Password strength"), null, WachtwoordInstellingen.METER, null);
        schakel(c, tr("Notitie pas na een tik", "Note only after a tap"), null, WachtwoordInstellingen.NOTITIE_DICHT, null);
        schakel(c, tr("Datums (gewijzigd, gemaakt)", "Dates (changed, created)"), null, WachtwoordInstellingen.DATUMS, null);
        schakel(c, tr("Grote kopieerknoppen onderin", "Large copy buttons at the bottom"), null, WachtwoordInstellingen.ONDERKNOPPEN, null);
    }

    private void instVeilig() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Beveiliging", "Security"), this::instellingen);
        LinearLayout c = kaart(p, null);
        keuze(c, tr("Op slot na niets doen", "Lock after inactivity"), WachtwoordInstellingen.SLOT_MIN, WachtwoordInstellingen.slotMin(this),
                n -> duur(n * 60), "slotMin", () -> { wacht(); instVeilig(); });
        keuze(c, tr("Even naar een andere app", "Briefly switching to another app"), WachtwoordInstellingen.EVEN_WEG,
                n -> n == 0 ? tr("Meteen op slot", "Lock right away") : tr("Open houden: ", "Keep open: ") + duur(n), this::instVeilig);
        keuze(c, tr("Klembord leegmaken na", "Clear clipboard after"), WachtwoordInstellingen.KLEMBORD_SEC, WachtwoordInstellingen.klembordSec(this),
                this::duur, "klembordSec", this::instVeilig);
        keuze(c, tr("Wachtwoord tonen", "Show password for"), WachtwoordInstellingen.TOON_SEC, WachtwoordInstellingen.toonSec(this),
                this::duur, "toonSec", this::instVeilig);
        label(p, tr("Even naar een andere app: kies je een tijd, dan kun je bijvoorbeeld een wachtwoord plakken en binnen die tijd terugkomen voor de 2FA-code, zonder opnieuw te ontgrendelen. Ga terug via Recente apps; via het pictogram van Tools begin je opnieuw. Wie dan je ontgrendelde telefoon heeft, kan er ook in. Gaat het scherm uit terwijl de kluis in beeld is, dan gaat hij altijd meteen op slot.",
                "Briefly switching to another app: if you pick a time, you can for example paste a password and come back within that time for the 2FA code, without unlocking again. Go back using Recent apps; the Tools icon starts over. Anyone holding your unlocked phone can then get in too. If the screen turns off while the vault is showing, it always locks right away."), 13, muted);
    }

    private void instNieuw() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Nieuw item", "New item"), this::instellingen);
        LinearLayout c = kaart(p, null);
        keuze(c, tr("Een nieuw item is eerst een", "A new item starts as a"), WachtwoordInstellingen.NIEUW, n -> n == 1 ? tr("Notitie", "Note") : tr("Login", "Login"), this::instNieuw);
        c = kaart(p, tr("Wachtwoord maken begint met", "Generating a password starts with"));
        Runnable weer = () -> { generatorBegin(); instNieuw(); };
        keuze(c, tr("Lengte", "Length"), WachtwoordInstellingen.GEN_LENGTE, n -> n + tr(" tekens", " characters"), weer);
        String[] t = {tr("Geen", "None"), tr("Alle (", "All (") + WachtwoordKluis.TEKENS + ")", tr("Eenvoudig (", "Simple (") + WachtwoordKluis.TEKENS_EENVOUDIG + ")"};
        keuze(c, tr("Leestekens", "Symbols"), WachtwoordInstellingen.GEN_TEKENS, n -> t[n], weer);
        schakel(c, tr("Cijfers", "Digits"), null, WachtwoordInstellingen.GEN_CIJFERS, this::generatorBegin);
        schakel(c, tr("Ook tekens die op elkaar lijken", "Also characters that look alike"), tr("0 en O, 1, l en I", "0 and O, 1, l and I"), WachtwoordInstellingen.GEN_LIJKEND, null);
        label(p, tr("Bij het bewerken van een item kun je lengte, cijfers en leestekens nog per keer aanpassen. Eenvoudige leestekens neemt bijna elke website aan.",
                "When editing an item you can still change length, digits and symbols each time. Almost every website accepts the simple symbols."), 13, muted);
    }

    private void instGezond() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Gezondheid", "Health"), this::instellingen);
        LinearLayout c = kaart(p, null);
        Runnable opnieuw = () -> letOpVan = null; // de lijst rekent Let op opnieuw uit
        Runnable weer = () -> { opnieuw.run(); instGezond(); };
        keuze(c, tr("Zwak wachtwoord", "Weak password"), WachtwoordInstellingen.GZ_ZWAK, n -> n < 0 ? tr("Niet nakijken", "Do not check")
                : n == 0 ? tr("Alleen heel zwak", "Only very weak") : n == 2 ? tr("Zwak en redelijk", "Weak and fair") : tr("Zwak", "Weak"), weer);
        keuze(c, tr("Oud wachtwoord", "Old password"), WachtwoordInstellingen.GZ_OUD,
                n -> n == 0 ? tr("Niet nakijken", "Do not check") : tr("Langer dan ", "Unchanged for over ") + duurDagen(n) + tr(" hetzelfde", ""), weer);
        schakel(c, tr("Hetzelfde wachtwoord bij meer items", "Same password for several items"), null, WachtwoordInstellingen.GZ_DUBBEL, opnieuw);
        schakel(c, tr("Let op tonen in de lijst", "Show attention in the list"), tr("In de rij en als filter", "In the row and as a filter"), WachtwoordInstellingen.GZ_LIJST, opnieuw);
        label(p, tr("Het schildje boven de lijst toont wat er gevonden is. Tools kijkt alleen op deze telefoon.",
                "The shield above the list shows what was found. Tools only checks on this phone."), 13, muted);
    }

    private void instBewaren() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Prullenbak en versies", "Bin and versions"), this::instellingen);
        Context app = getApplicationContext();
        LinearLayout c = kaart(p, null);
        keuze(c, tr("Dagen in de prullenbak", "Days in the bin"), WachtwoordInstellingen.DAGEN, WachtwoordInstellingen.dagen(app),
                this::dagenTekst, "prullenbakDagen", () -> { kluis.dagen = WachtwoordInstellingen.dagen(app); instBewaren(); });
        keuze(c, tr("Eerdere versies per item", "Earlier versions per item"), WachtwoordInstellingen.VERSIES, WachtwoordInstellingen.versies(app),
                n -> n == 0 ? tr("Geen", "None") : String.valueOf(n), "versies", () -> {
                    kluis.maxVersies = WachtwoordInstellingen.versies(app);
                    kluis.opruimen(System.currentTimeMillis());
                    if (kluis.ingekort) { kluis.ingekort = false; opslaan(); }
                    instBewaren();
                });
        label(p, tr("Verwijderde items blijven minstens zo lang in de prullenbak en gaan daarna vanzelf definitief weg. Kies je minder versies, dan gaan de oudste meteen weg.",
                "Deleted items stay in the bin at least this long and are then removed for good by themselves. If you choose fewer versions, the oldest go right away."), 13, muted);
    }

    private void instBitwarden() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm("Bitwarden Cloud", this::instellingen);
        instBw = true;
        Context app = getApplicationContext();
        LinearLayout c = kaart(p, null);
        JSONObject st = bwStand();
        if (!st.optBoolean("linked")) {
            TextView n = new TextView(this);
            n.setText(tr("Nog niet gekoppeld. Dat doe je bij ⋯ → Importeren.", "Not connected yet. You do that under ⋯ → Import."));
            n.setTextSize(14); n.setTextColor(ink); n.setPadding(0, dp(10), dp(10), dp(10));
            c.addView(n);
            return;
        }
        boolean auto = st.optBoolean("auto");
        keuze(c, tr("Kluis ophalen", "Fetch vault"), WachtwoordInstellingen.BW_KEUZES, auto ? WachtwoordInstellingen.bwMin(app) : 0,
                n -> n == 0 ? tr("Uit (alleen met de hand)", "Off (only by hand)") : bwTekst(n), "bwMin", () -> bwPlannen(true));
        keuze(c, tr("Alleen via wifi", "Wi-Fi only"), WachtwoordInstellingen.JA_NEE, WachtwoordInstellingen.bwWifi(app) ? 1 : 0,
                n -> n == 1 ? tr("Ja, niet via mobiele data", "Yes, not over mobile data") : tr("Nee, elk netwerk", "No, any network"), "bwWifi", () -> bwPlannen(false));
        label(p, tr("Android kiest het precieze moment; vaker dan elke 15 minuten kan niet. Vanzelf bijwerken (de wachtwoorden zelf) zet je aan bij ⋯ → Importeren.",
                "Android picks the exact moment; more often than every 15 minutes is not possible. Updating by itself (the passwords themselves) is turned on under ⋯ → Import."), 13, muted);
    }

    private void instBackup() {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = instScherm(tr("Back-up", "Backup"), this::instellingen);
        LinearLayout c = kaart(p, null);
        TextView b = new TextView(this);
        b.setText(tr("Je wachtwoorden gaan mee in de versleutelde back-up Alle appgegevens (Alles back-uppen, onderdeel Alle appgegevens, ook de nachtelijke), met de prullenbak, de eerdere versies, deze instellingen en de koppeling met Bitwarden. Na terugzetten werkt Bitwarden meteen weer vanzelf bij. Niet in de gewone Android-back-up: de sleutel blijft op deze telefoon.",
                "Your passwords are included in the encrypted All app data backup (Back up everything, part All app data, also the nightly one), with the bin, earlier versions, these settings and the Bitwarden connection. After restoring, Bitwarden updates by itself again right away. Not in the regular Android backup: the key stays on this phone."));
        b.setTextSize(14); b.setTextColor(ink); b.setPadding(0, dp(10), dp(10), dp(10));
        c.addView(b);
    }

    // ---------- bewerken ----------

    void bewerk(String id) {
        if (!nogOpen()) { finish(); return; }
        if (busy) { toast(tr("Even wachten: het bijwerken is nog bezig.", "Please wait: the update is still running.")); return; }
        final WachtwoordKluis.Item oud = id == null ? null : kluis.zoek(id);
        if (id != null && oud == null) { lijst(""); return; }
        final WachtwoordKluis.Item begin = oud == null ? new WachtwoordKluis.Item() : oud.kopie();
        if (oud == null) begin.map = hier; // nieuw in de map die open is
        LinearLayout p = pagina();
        bewerken = true;
        label(p, oud == null ? tr("Nieuw item", "New item") : tr("Bewerken", "Edit"), 26, ink);
        RadioGroup soort = new RadioGroup(this);
        soort.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton login = new RadioButton(this), notitie = new RadioButton(this);
        login.setText(tr("Login", "Login")); notitie.setText(tr("Notitie", "Note"));
        for (RadioButton r : new RadioButton[]{login, notitie}) { r.setTextColor(ink); r.setMinHeight(dp(48)); r.setId(View.generateViewId()); soort.addView(r); }
        if (oud == null && WachtwoordInstellingen.lees(this, WachtwoordInstellingen.NIEUW) == 1) begin.soort = WachtwoordKluis.NOTITIE;
        soort.check(WachtwoordKluis.NOTITIE.equals(begin.soort) ? notitie.getId() : login.getId());
        p.addView(soort);
        int tekst = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        EditText titel = invoer(p, tr("Naam", "Name"), begin.titel, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, false, WachtwoordKluis.MAX_VELD);
        LinearLayout loginBlok = new LinearLayout(this);
        loginBlok.setOrientation(LinearLayout.VERTICAL);
        p.addView(loginBlok, new LinearLayout.LayoutParams(-1, -2));
        EditText gebruiker = invoer(loginBlok, tr("Gebruikersnaam of e-mail", "Username or email"), begin.gebruiker, tekst, false, WachtwoordKluis.MAX_VELD);
        EditText wachtwoord = invoer(loginBlok, tr("Wachtwoord", "Password"), begin.wachtwoord,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, WachtwoordKluis.MAX_VELD);
        meterNu = meter(loginBlok, () -> wachtwoord.getText().toString());
        wachtwoord.addTextChangedListener(new NaTypen(() -> { if (meterNu != null) meterNu.run(); }));
        // De generator: lengte met een schuif, cijfers en leestekens aan of uit.
        LinearLayout gen = kaart(loginBlok, tr("Wachtwoord maken", "Generate password"));
        TextView lengteTekst = new TextView(this);
        lengteTekst.setTextColor(ink); lengteTekst.setTextSize(14); lengteTekst.setPadding(0, dp(8), 0, 0);
        gen.addView(lengteTekst);
        SeekBar schuif = new SeekBar(this);
        schuif.setMax(WachtwoordKluis.MAX_LENGTE - WachtwoordKluis.MIN_LENGTE);
        schuif.setProgress(lengte - WachtwoordKluis.MIN_LENGTE);
        schuif.setMinimumHeight(dp(48));
        schuif.setContentDescription(tr("Lengte", "Length"));
        gen.addView(schuif, new LinearLayout.LayoutParams(-1, dp(48)));
        CheckBox cijfers = new CheckBox(this);
        cijfers.setText(tr("Met cijfers (0–9)", "With digits (0–9)"));
        cijfers.setTextColor(ink); cijfers.setMinHeight(dp(48)); cijfers.setChecked(genCijfers);
        gen.addView(cijfers);
        CheckBox tekens = new CheckBox(this);
        final int welke = WachtwoordInstellingen.lees(this, WachtwoordInstellingen.GEN_TEKENS);
        tekens.setText(welke == 2 ? tr("Met leestekens (- _ . !)", "With symbols (- _ . !)") : tr("Met leestekens (!#$…)", "With symbols (!#$…)"));
        tekens.setTextColor(ink); tekens.setMinHeight(dp(48)); tekens.setChecked(genTekens);
        gen.addView(tekens);
        Runnable maakNu = () -> {
            genCijfers = cijfers.isChecked(); genTekens = tekens.isChecked();
            wachtwoord.setText(WachtwoordKluis.genereer(lengte, genCijfers,
                    !genTekens ? "" : welke == 2 ? WachtwoordKluis.TEKENS_EENVOUDIG : WachtwoordKluis.TEKENS,
                    WachtwoordInstellingen.aan(this, WachtwoordInstellingen.GEN_LIJKEND), new SecureRandom()));
            wachtwoord.announceForAccessibility(tr("Nieuw wachtwoord ingevuld", "New password filled in"));
        };
        Runnable lengteZet = () -> lengteTekst.setText(tr("Lengte: ", "Length: ") + lengte + tr(" tekens", " characters"));
        lengteZet.run();
        schuif.setOnSeekBarChangeListener(new Schuif(n -> { lengte = WachtwoordKluis.MIN_LENGTE + n; lengteZet.run(); }));
        Button maak = knop(tr("Nieuw wachtwoord maken", "Generate new password"), false, () -> {
            maakNu.run();
            Toast.makeText(this, tr("Nieuw wachtwoord ingevuld. Tik op het oogje om het te zien.", "New password filled in. Tap the eye to see it."), Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.rightMargin = dp(10); ml.bottomMargin = dp(10); ml.topMargin = dp(4);
        gen.addView(maak, ml);
        EditText sites = invoer(loginBlok, tr("Websites (één per regel)", "Websites (one per line)"), TextUtils.join("\n", begin.websites),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, 8192);
        EditText totp = invoer(loginBlok, tr("2FA-sleutel (otpauth-adres of geheime sleutel, leeg = geen)", "2FA key (otpauth address or secret key, empty = none)"),
                begin.totp, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, Totp.MAX_TEKST);
        actie(loginBlok, tr("QR-code van de website scannen", "Scan the website's QR code"), false, () -> auth.scan(false, g -> {
            WachtwoordOtp.Account ac = auth.een(g);
            if (ac == null) return;
            totp.setText(ac.totp);
            if (titel.length() == 0) titel.setText(ac.naam);
            if (gebruiker.length() == 0) gebruiker.setText(ac.gebruiker);
            toast(tr("2FA-sleutel ingevuld. Vergeet niet te bewaren.", "2FA key filled in. Do not forget to save."));
        }));
        EditText codes = invoer(loginBlok, tr("Herstelcodes van de website (één per regel)", "Recovery codes from the website (one per line)"), begin.codes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                false, WachtwoordKluis.MAX_CODES);
        codes.setMaxLines(5);
        EditText notitieVeld = invoer(p, tr("Notitie", "Note"), begin.notitie,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, false, WachtwoordKluis.MAX_NOTITIE);
        notitieVeld.setMinLines(3);
        notitieVeld.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        // De map: kiezen uit de mappen (of een nieuwe maken), niet typen.
        label(p, tr("Map", "Folder"), 14, muted);
        final String[] map = {begin.map};
        Button mapKnop = knop("", false, () -> { });
        mapKnop.setAllCaps(false);
        mapKnop.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        Runnable mapTekst = () -> {
            mapKnop.setText(map[0].isEmpty() ? tr("Geen map (bovenaan)", "No folder (top)") : "📁 " + map[0].replace("/", " › "));
            mapKnop.setContentDescription(tr("Map: ", "Folder: ") + (map[0].isEmpty() ? tr("geen", "none") : map[0]) + tr(". Tik om te kiezen.", ". Tap to choose."));
        };
        mapTekst.run();
        mapKnop.setOnClickListener(v -> mapKiezer(tr("In welke map?", "Which folder?"), map[0], null, m -> { map[0] = m; mapTekst.run(); }));
        p.addView(mapKnop, new LinearLayout.LayoutParams(-1, -2));
        CheckBox fav = new CheckBox(this);
        fav.setText(tr("Favoriet", "Favourite"));
        fav.setTextColor(ink); fav.setMinHeight(dp(48)); fav.setChecked(begin.favoriet);
        p.addView(fav);
        Runnable zicht = () -> loginBlok.setVisibility(soort.getCheckedRadioButtonId() == notitie.getId() ? View.GONE : View.VISIBLE);
        soort.setOnCheckedChangeListener((g, c) -> zicht.run());
        zicht.run();
        TextView fout = label(p, "", 14, ink);
        fout.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        final WachtwoordKluis.Item[] nu = new WachtwoordKluis.Item[1];
        Runnable lees = () -> {
            WachtwoordKluis.Item n = begin.kopie();
            n.soort = soort.getCheckedRadioButtonId() == notitie.getId() ? WachtwoordKluis.NOTITIE : WachtwoordKluis.LOGIN;
            n.titel = titel.getText().toString().trim();
            n.gebruiker = gebruiker.getText().toString().trim();
            n.wachtwoord = wachtwoord.getText().toString();
            n.totp = totp.getText().toString().trim();
            n.codes = WachtwoordKluis.schoneCodes(codes.getText().toString());
            n.notitie = notitieVeld.getText().toString();
            n.map = WachtwoordKluis.schoneMap(map[0]);
            n.favoriet = fav.isChecked();
            List<String> w = new ArrayList<>();
            for (String r : sites.getText().toString().split("\n")) {
                String t = r.trim();
                if (!t.isEmpty() && w.size() < WachtwoordKluis.MAX_SITES) w.add(t);
            }
            n.websites = w;
            nu[0] = n;
        };
        Runnable naarVorige = () -> { if (oud == null) lijst(""); else detail(oud.id); };
        lees.run();
        final WachtwoordKluis.Item basis = nu[0];
        Runnable bewaar = () -> {
            if (gepauzeerd || vraagt) return;
            if (!nogOpen()) { finish(); return; }
            lees.run();
            WachtwoordKluis.Item n = nu[0];
            if (n.titel.isEmpty()) { fout.setText(tr("Geef het item een naam.", "Give the item a name.")); titel.requestFocus(); return; }
            if (!n.totp.isEmpty() && Totp.lees(n.totp) == null) {
                fout.setText(tr("Deze 2FA-sleutel kan Tools niet lezen. Plak het otpauth-adres of de geheime sleutel (letters A–Z en cijfers 2–7).",
                        "Tools cannot read this 2FA key. Paste the otpauth address or the secret key (letters A–Z and digits 2–7)."));
                totp.requestFocus();
                return;
            }
            if (oud == null) n.id = "";
            try { kluis.bewaar(n, System.currentTimeMillis()); }
            catch (IllegalStateException vol) { fout.setText(tr("De kluis is vol.", "The vault is full.")); return; }
            opslaan();
            detail(n.id);
        };
        terug = () -> {
            if (gepauzeerd || vraagt) return;
            if (!nogOpen()) { finish(); return; }
            lees.run();
            if (WachtwoordKluis.gelijk(nu[0], basis) && nu[0].map.equals(basis.map) && nu[0].favoriet == basis.favoriet) { naarVorige.run(); return; }
            sluitWijzigingsVraag();
            wijzigingsVraag = new AlertDialog.Builder(this).setMessage(tr("Wat wil je doen met je wijzigingen?", "What would you like to do with your changes?"))
                    .setPositiveButton(tr("Opslaan", "Save"), (d, x) -> bewaar.run())
                    .setNegativeButton(tr("Verder bewerken", "Keep editing"), null)
                    .setNeutralButton(tr("Verwerpen", "Discard"), (d, x) -> {
                        if (gepauzeerd || vraagt) return;
                        if (nogOpen()) naarVorige.run(); else finish();
                    }).show();
        };
        actie(p, tr("Bewaren", "Save"), true, bewaar);
        actie(p, tr("Annuleren", "Cancel"), false, () -> terug.run());
    }

    // ---------- bronnen ----------

    private File kpBestand() { return new File(getFilesDir(), KeePassBestand.PAD); }

    private Uri kpSleutel() {
        String u = getSharedPreferences(KeePassActivity.PREFS, MODE_PRIVATE).getString("uri", null);
        return u == null ? null : Uri.parse(u);
    }

    private boolean heeftBitwarden() {
        try { return BitwardenLocal.status(this).optBoolean("unlock"); } catch (Exception e) { return false; }
    }

    private void bronnen() { bronnen(""); }

    private void bronnen(String melding) {
        if (!nogOpen()) { finish(); return; }
        LinearLayout p = pagina();
        terug = () -> lijst("");
        label(p, tr("Importeren", "Import"), 26, ink);
        actie(p, tr("Terug naar de lijst", "Back to the list"), false, () -> lijst(""));
        label(p, tr("Tools vult je wachtwoorden aan met wat in KeePass en Bitwarden staat. Wat je hier zelf aanpast, blijft staan; verandert het ook in de bron, dan zie je dat bij het item en kies je zelf. Er gaat niets terug naar KeePass of Bitwarden.",
                "Tools adds what is in KeePass and Bitwarden to your passwords. What you edit here stays; if it also changes in the source, the item shows it and you choose. Nothing goes back to KeePass or Bitwarden."), 14, muted);
        TextView m = label(p, melding, 15, ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bronM = m;

        kop(p, "KeePass");
        if (kpBestand().isFile()) {
            boolean sleutel = kpSleutel() != null;
            CheckBox metSleutel = null;
            if (sleutel) {
                metSleutel = new CheckBox(this);
                metSleutel.setText(tr("Met je sleutelbestand", "With your key file"));
                metSleutel.setTextColor(ink); metSleutel.setChecked(true); metSleutel.setMinHeight(dp(48));
                p.addView(metSleutel);
            }
            EditText pw = wachtwoordVeld(p, sleutel ? tr("Hoofdwachtwoord van KeePass (leeg als je alleen het sleutelbestand gebruikt)",
                    "KeePass master password (empty if you only use the key file)") : tr("Hoofdwachtwoord van KeePass", "KeePass master password"));
            final CheckBox ms = metSleutel;
            actie(p, tr("Bekijk wijzigingen uit KeePass", "Review KeePass changes"), false, () -> keepass(pw, ms != null && ms.isChecked(), m));
            actie(p, tr("Ander KeePass-bestand kiezen", "Choose another KeePass file"), false, () -> naarBron(WachtwoordKluis.KEEPASS));
            label(p, tr("Kies je een ander bestand, werk daarna hier bij. Dan verdwijnen de KeePass-items die je hier niet aanpaste en niet in dat bestand staan.",
                    "If you choose another file, update here afterwards. KeePass items you did not edit here and that are not in that file then disappear."), 13, muted);
        } else {
            label(p, tr("Kies je KeePass-bestand (.kdbx of .kdb). Tools bewaart een kopie op deze telefoon; daarna werk je hier bij met je hoofdwachtwoord.",
                    "Choose your KeePass file (.kdbx or .kdb). Tools keeps a copy on this phone; then you update here with your master password."), 14, muted);
            actie(p, tr("KeePass-bestand kiezen", "Choose KeePass file"), false, () -> naarBron(WachtwoordKluis.KEEPASS));
        }

        kop(p, "Bitwarden");
        JSONObject st;
        try { st = BitwardenLocal.status(this); } catch (Exception e) { st = new JSONObject(); }
        boolean gekoppeld = heeftBitwarden(), vanzelf = gekoppeld && BitwardenLocal.heeftSleutel(this);
        int uitBw = kluis.aantalHerkomst(WachtwoordKluis.BITWARDEN);
        label(p, tr("Zo zet je Bitwarden over: één keer je export importeren, daarna houdt Tools alles bij vanuit Bitwarden Cloud. Alles gaat één kant op: van Bitwarden naar Tools.",
                "This is how you move Bitwarden over: import your export once, then Tools keeps everything up to date from Bitwarden Cloud. Everything goes one way: from Bitwarden to Tools."), 14, muted);

        label(p, tr("1 · Export importeren", "1 · Import an export") + (uitBw > 0 ? " ✓" : ""), 17, ink);
        label(p, uitBw > 0 ? (uitBw == 1 ? tr("1 item komt uit Bitwarden.", "1 item comes from Bitwarden.") : uitBw + tr(" items komen uit Bitwarden.", " items come from Bitwarden."))
                        + tr(" Opnieuw importeren mag: wat er al staat wordt bijgewerkt.", " Importing again is fine: what is already here gets updated.")
                : tr("Maak in Bitwarden een export: Instellingen (of Gereedschap) → Kluis exporteren, bestandsformaat .json, of .json (versleuteld) met een eigen wachtwoord. Kies dat bestand hier.",
                     "Make an export in Bitwarden: Settings (or Tools) → Export vault, file format .json, or .json (encrypted) with a password of your own. Choose that file here."), 14, muted);
        actie(p, tr("Export van Bitwarden kiezen", "Choose Bitwarden export"), !gekoppeld && uitBw == 0, this::exportKiezen);
        label(p, tr("Logins en notities gaan mee, met mappen, 2FA-codes, websites en favorieten; kaarten en identiteiten niet. Er verdwijnt niets. Gooi het exportbestand daarna weg: er staan je wachtwoorden in.",
                "Logins and notes come along, with folders, 2FA codes, websites and favourites; cards and identities do not. Nothing is removed. Delete the export file afterwards: it contains your passwords."), 13, muted);

        label(p, tr("2 · Bitwarden Cloud koppelen", "2 · Connect Bitwarden Cloud") + (gekoppeld ? " ✓" : ""), 17, ink);
        if (!gekoppeld) {
            label(p, tr("Koppel Bitwarden Cloud met de API-sleutel van je account. Tools haalt je kluis versleuteld op; er gaat niets terug naar Bitwarden.",
                    "Connect Bitwarden Cloud with your account's API key. Tools fetches your vault encrypted; nothing goes back to Bitwarden."), 14, muted);
            actie(p, tr("Bitwarden Cloud koppelen", "Connect Bitwarden Cloud"), uitBw > 0, () -> naarBron(WachtwoordKluis.BITWARDEN));
        } else {
            label(p, tr("Gekoppeld. Ophalen: ", "Connected. Fetching: ") + bwTekst(st.optBoolean("auto") ? WachtwoordInstellingen.bwMin(this) : 0)
                    + (st.optBoolean("auto") && WachtwoordInstellingen.bwWifi(this) ? tr(", alleen via wifi", ", Wi-Fi only") : "") + ".", 14, muted);
            actie(p, tr("Koppeling en synchroniseren", "Connection and sync"), false, () -> naarBron(WachtwoordKluis.BITWARDEN));
        }

        label(p, tr("3 · Vanzelf bijwerken", "3 · Update by itself") + (vanzelf ? " ✓" : ""), 17, ink);
        if (!gekoppeld) {
            label(p, tr("Kan na stap 2.", "Possible after step 2."), 14, muted);
        } else if (vanzelf) {
            label(p, tr("Werkt vanzelf bij: elke keer dat Tools je Bitwarden-kluis ophaalt, en als je de wachtwoorden opent.",
                    "Updates by itself: every time Tools fetches your Bitwarden vault, and when you open your passwords."), 14, muted);
            actie(p, tr("Bekijk wijzigingen uit Bitwarden", "Review Bitwarden changes"), false, () -> bitwarden(null, false, m));
            actie(p, tr("Niet meer vanzelf bijwerken", "Stop updating by itself"), false, () -> {
                BitwardenLocal.vergeetSleutel(getApplicationContext());
                App.log(getApplicationContext(), "WACHTWOORDEN", "bitwarden vanzelf: uitgezet");
                bronnen(tr("Bitwarden werkt niet meer vanzelf bij. Wat er al staat, blijft.", "Bitwarden no longer updates by itself. What is already here stays."));
            });
        } else {
            EditText pw = wachtwoordVeld(p, tr("Hoofdwachtwoord van Bitwarden", "Bitwarden master password"));
            CheckBox vz = new CheckBox(this);
            vz.setText(tr("Daarna vanzelf bijwerken (Tools bewaart de sleutel van je Bitwarden-kluis op deze telefoon, versleuteld met de sleutel van deze telefoon; je hoofdwachtwoord bewaart Tools niet)",
                    "Update by itself afterwards (Tools keeps your Bitwarden vault key on this phone, encrypted with this phone's key; Tools does not keep your master password)"));
            vz.setTextColor(ink); vz.setChecked(true); vz.setMinHeight(dp(48));
            p.addView(vz);
            actie(p, tr("Bekijk wijzigingen uit Bitwarden", "Review Bitwarden changes"), true, () -> bitwarden(pw, vz.isChecked(), m));
        }
        actie(p, tr("Hoe vaak en via welk netwerk", "How often and over which network"), false, this::instellingen);
    }

    /** Hoe vaak Bitwarden opgehaald wordt, als tekst (0 = uit). */
    private String bwTekst(int min) {
        if (min <= 0) return tr("uit", "off");
        if (min < 60) return tr("elke ", "every ") + min + tr(" minuten", " minutes");
        if (min == 60) return tr("elk uur", "every hour");
        if (min < 1440) return tr("elke ", "every ") + (min / 60) + tr(" uur", " hours");
        return tr("elke dag", "every day");
    }

    // ---------- export van Bitwarden ----------

    private void exportKiezen() {
        if (busy || inBron || !nogOpen()) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        inBron = true;
        exportSinds = SystemClock.elapsedRealtime();
        try { startActivityForResult(i, EXPORT); }
        catch (Exception e) { inBron = false; toast(tr("De bestandskiezer kan niet worden geopend.", "The file picker could not be opened.")); }
    }

    /** Leest het gekozen bestand op een eigen draad; daarna meteen importeren of eerst om een wachtwoord vragen. */
    private void exportLezen(Uri uri) {
        bronnen("");
        if (bronM == null || bezig(bronM)) return;
        final Context app = getApplicationContext();
        new Thread(App.veilig(() -> {
            String reden = null, soort = null;
            JSONObject root = null;
            BitwardenExport.Uitkomst e = null;
            byte[] raw = null, sleutel = null;
            try {
                try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new BitwardenExport.Fout("bestand");
                    java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) != -1;) {
                        if (b.size() + n > BitwardenExport.MAX_BYTES) throw new BitwardenExport.Fout("te-groot");
                        b.write(buf, 0, n);
                    }
                    raw = b.toByteArray();
                    Arrays.fill(buf, (byte) 0);
                }
                root = BitwardenExport.ontleed(raw);
                soort = BitwardenExport.soort(root);
                if (BitwardenExport.GEWOON.equals(soort)) e = BitwardenExport.lees(root, null, null);
                else if (BitwardenExport.ACCOUNT.equals(soort)) {
                    sleutel = BitwardenLocal.sleutel(app);
                    if (sleutel != null) {
                        try { e = BitwardenExport.lees(root, null, sleutel); }
                        catch (BitwardenExport.Fout f) { if (!"sleutel".equals(f.reden)) throw f; }
                    }
                }
            } catch (BitwardenExport.Fout f) { reden = f.reden; }
            catch (OutOfMemoryError f) { reden = "geheugen"; }
            catch (Throwable f) { reden = "bestand"; }
            finally {
                if (raw != null) Arrays.fill(raw, (byte) 0);
                if (sleutel != null) Arrays.fill(sleutel, (byte) 0);
            }
            if (reden != null) App.log(app, "WACHTWOORDEN", "bitwarden-export: niet gelukt (" + reden + ")");
            final String r = reden, so = soort;
            final JSONObject ro = root;
            final BitwardenExport.Uitkomst klaar = e;
            h.post(() -> {
                busy = false;
                if (!nogOpen()) { finish(); return; }
                if (r != null) { bronnen(exportFout(r)); return; }
                if (klaar != null) { exportKlaar(klaar, so); return; }
                exportRoot = ro;
                exportVraag(so, "");
            });
        }), "wachtwoorden-export").start();
    }

    private String exportFout(String r) {
        switch (r) {
            case "csv": return tr("Dit is een CSV-export. Die heeft geen vaste nummers, dus Tools kan de items later niet aan Bitwarden Cloud koppelen. Maak de export opnieuw als .json.",
                    "This is a CSV export. It has no fixed IDs, so Tools cannot link the items to Bitwarden Cloud later. Make the export again as .json.");
            case "te-groot": return tr("Dit bestand is te groot.", "This file is too large.");
            case "wachtwoord": return tr("Dit wachtwoord klopt niet.", "This password is wrong.");
            case "sleutel": return tr("Deze export is versleuteld met een ander Bitwarden-account, of je hoofdwachtwoord klopt niet.",
                    "This export is encrypted with another Bitwarden account, or your master password is wrong.");
            case "instelling": return tr("Deze export gebruikt instellingen die Tools niet kent.", "This export uses settings Tools does not know.");
            case "geheugen": return tr("Daar heeft de telefoon niet genoeg geheugen voor.", "The phone does not have enough memory for that.");
            case "bestand": return tr("Het bestand kon niet worden gelezen.", "The file could not be read.");
            default: return tr("Dit is geen export van Bitwarden in .json.", "This is not a Bitwarden export in .json.");
        }
    }

    /** Een versleutelde export: het wachtwoord van de export, of (versleuteld met het account) het hoofdwachtwoord. */
    private void exportVraag(String soort, String melding) {
        if (!nogOpen() || exportRoot == null) { bronnen(); return; }
        LinearLayout p = pagina();
        Runnable weg = () -> { exportRoot = null; bronnen(); };
        kopBalk(p, tr("Export van Bitwarden", "Bitwarden export"), weg);
        boolean account = BitwardenExport.ACCOUNT.equals(soort);
        // Alleen de stand (klein); de kopie zelf (bij veel items megabytes) leest de draad hieronder pas bij Importeren.
        boolean kanAccount;
        try { kanAccount = account && BitwardenLocal.status(this).optBoolean("unlock"); } catch (Exception e) { kanAccount = false; }
        if (account && !kanAccount) {
            label(p, tr("Deze export is versleuteld met je Bitwarden-account. Die kan Tools pas openen als Bitwarden Cloud gekoppeld is (stap 2). Of maak de export opnieuw als .json, of als .json (versleuteld) met een eigen wachtwoord.",
                    "This export is encrypted with your Bitwarden account. Tools can only open it once Bitwarden Cloud is connected (step 2). Or make the export again as .json, or as .json (encrypted) with a password of your own."), 15, ink);
            actie(p, tr("Terug naar Importeren", "Back to Import"), true, weg);
            return;
        }
        label(p, account ? tr("Deze export is versleuteld met je Bitwarden-account. Vul je hoofdwachtwoord van Bitwarden in.",
                        "This export is encrypted with your Bitwarden account. Enter your Bitwarden master password.")
                : tr("Deze export heeft een eigen wachtwoord. Vul het wachtwoord in dat je bij het exporteren koos.",
                        "This export has its own password. Enter the password you chose when exporting."), 15, ink);
        TextView m = label(p, melding, 15, ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        EditText pw = wachtwoordVeld(p, account ? tr("Hoofdwachtwoord van Bitwarden", "Bitwarden master password") : tr("Wachtwoord van de export", "Export password"));
        actie(p, tr("Importeren", "Import"), true, () -> {
            if (bezig(m)) return;
            final char[] w = neem(pw);
            if (w.length == 0) { busy = false; m.setText(tr("Vul het wachtwoord in.", "Enter the password.")); return; }
            final JSONObject root = exportRoot;
            final Context app = getApplicationContext();
            new Thread(App.veilig(() -> {
                String reden = null;
                BitwardenExport.Uitkomst e = null;
                byte[] gebruiker = null;
                try {
                    if (account) {
                        JSONObject kp;
                        try { kp = BitwardenLocal.kopie(app); } catch (Exception x) { kp = null; }
                        if (kp == null) throw new BitwardenExport.Fout("sleutel");
                        try { gebruiker = BitwardenKluis.gebruikerssleutel(kp.optJSONObject("unlock"), w); }
                        catch (BitwardenKluis.Fout f) { throw new BitwardenExport.Fout("wachtwoord".equals(f.reden) ? "wachtwoord" : f.reden); }
                        e = BitwardenExport.lees(root, null, gebruiker);
                    } else e = BitwardenExport.lees(root, w, null);
                } catch (BitwardenExport.Fout f) { reden = f.reden; }
                catch (OutOfMemoryError f) { reden = "geheugen"; }
                catch (Throwable f) { reden = "formaat"; }
                finally {
                    Arrays.fill(w, '\0');
                    if (gebruiker != null) Arrays.fill(gebruiker, (byte) 0);
                }
                if (reden != null && !"wachtwoord".equals(reden)) App.log(app, "WACHTWOORDEN", "bitwarden-export: niet gelukt (" + reden + ")");
                final String r = reden;
                final BitwardenExport.Uitkomst klaar = e;
                h.post(() -> {
                    busy = false;
                    if (!nogOpen()) { finish(); return; }
                    if (r == null) { exportKlaar(klaar, soort); return; }
                    if ("wachtwoord".equals(r) || "sleutel".equals(r)) exportVraag(soort, exportFout(r));
                    else { exportRoot = null; bronnen(exportFout(r)); }
                });
            }), "wachtwoorden-export").start();
        });
        actie(p, tr("Annuleren", "Cancel"), false, weg);
    }

    /** De gelezen export: eerst Bekijk wijzigingen, dan alleen aanvullen (nieuw en bijgewerkt, niets weg). */
    private void exportKlaar(BitwardenExport.Uitkomst e, String soort) {
        exportRoot = null;
        App.log(getApplicationContext(), "WACHTWOORDEN", "bitwarden-export (" + soort + "): " + e.items.size() + " gelezen, "
                + e.overgeslagen + " overgeslagen, " + e.mappen + " mappen");
        if (e.overgeslagen > 0) toast(e.overgeslagen + tr(" overgeslagen (kaarten, identiteiten of niet te lezen).", " skipped (cards, identities or unreadable)."));
        bekijkImport(WachtwoordKluis.BITWARDEN, e.items, null, true, getApplicationContext());
    }

    /** Opent het venster van een bron (KeePass-bestand kiezen, Bitwarden Cloud koppelen) met een vrijgave: daar niet nog eens ontgrendelen. */
    private void naarBron(String soort) {
        if (busy || inBron || !nogOpen()) return;
        Class<?> k = WachtwoordKluis.KEEPASS.equals(soort) ? KeePassActivity.class : BitwardenTestActivity.class;
        bronSoort = soort;
        kpVoor = kpBestand().lastModified();
        inBron = true;
        WachtwoordVrijgave.bijVerlaten(bronWeg);
        try {
            startActivityForResult(new Intent(this, k).putExtra("en", en)
                    .putExtra("pas", WachtwoordVrijgave.geef(SystemClock.elapsedRealtime())), BRON);
        } catch (Exception e) {
            inBron = false;
            WachtwoordVrijgave.bijVerlaten(null);
            WachtwoordVrijgave.neem(null, 0);
            toast(tr("Dat venster kan niet worden geopend.", "That window could not be opened."));
        }
    }

    /** Terug uit een bronvenster: eerst de stand tonen, zonder een handmatige import meteen toe te passen. */
    private void naBron() {
        boolean nieuwKp = WachtwoordKluis.KEEPASS.equals(bronSoort) && kpBestand().isFile() && kpBestand().lastModified() != kpVoor;
        bronnen(nieuwKp ? tr("Je KeePass-bestand staat klaar. Vul je hoofdwachtwoord in en kies Bekijk wijzigingen uit KeePass.",
                "Your KeePass file is ready. Enter your master password and choose Review KeePass changes.") : "");

    }

    private boolean bezig(TextView m) {
        if (busy) return true;
        if (!nogOpen()) { finish(); return true; }
        busy = true;
        m.setText(tr("Bezig… Dit kan even duren.", "Working… This can take a while."));
        return false;
    }

    /** Laat eerst een los berekende samenvoeging zien; bij annuleren blijft de huidige kluis intact. */
    private void bekijkImport(String bron, List<WachtwoordLijst.Item> items, java.util.Set<String> aanwezig, Context app) {
        bekijkImport(bron, items, aanwezig, false, app);
    }

    /** {@code alleenAanvullen}: niets weghalen (een export van Bitwarden, of een oude kopie zonder notities). */
    private void bekijkImport(String bron, List<WachtwoordLijst.Item> items, java.util.Set<String> aanwezig, boolean alleenAanvullen, Context app) {
        if (!nogOpen() || gepauzeerd || vraagt) { wisImportSleutel(); return; }
        WachtwoordKluis kandidaat;
        WachtwoordKluis.Uitkomst u;
        List<String> regels = new ArrayList<>();
        long moment = versie;
        try {
            kandidaat = kluis.kopieVoorImport();
            u = kandidaat.samenvoegen(bron, items, aanwezig, System.currentTimeMillis(), alleenAanvullen, regels, en);
        } catch (RuntimeException | OutOfMemoryError e) {
            wisImportSleutel();
            bronnen(tr("De wijzigingen kunnen niet worden getoond. Er is niets veranderd.",
                    "The changes could not be previewed. Nothing was changed."));
            return;
        }
        StringBuilder samenvatting = new StringBuilder(bronNaam(bron));
        samenvatting.append("\n\n").append(tr("Nieuw: ", "New: ")).append(u.nieuw)
                .append("\n").append(tr("Bijgewerkt: ", "Updated: ")).append(u.bijgewerkt)
                .append("\n").append(tr("Niet meer in de bron: ", "No longer in the source: ")).append(u.weg + u.losgemaakt)
                .append("\n").append(tr("Naar prullenbak: ", "Moved to bin: ")).append(u.weg)
                .append("\n").append(tr("Alleen lokaal behouden: ", "Kept locally: ")).append(u.losgemaakt)
                .append("\n").append(tr("Conflicten: ", "Conflicts: ")).append(u.conflict)
                .append("\n").append(tr("Verplaatst naar andere map: ", "Moved to another folder: ")).append(u.verplaatst);
        if (u.overgeslagen > 0) samenvatting.append("\n").append(tr("Overgeslagen: ", "Skipped: ")).append(u.overgeslagen);
        for (String regel : regels) samenvatting.append("\n\n").append(regel);
        if (u.conflict + u.bijgewerkt > regels.size())
            samenvatting.append("\n\n").append(tr("Er zijn meer wijzigingen dan hier worden getoond.",
                    "There are more changes than shown here."));
        samenvatting.append("\n\n").append(tr("Je bron verandert niet.", "Your source is not changed."));
        busy = true;
        importVenster = new AlertDialog.Builder(this).setTitle(tr("Bekijk wijzigingen", "Review changes"))
                .setMessage(samenvatting.toString())
                .setNegativeButton(tr("Annuleren", "Cancel"), (d, w) -> {})
                .setPositiveButton(tr("Toepassen", "Apply"), (d, w) -> {
                    if (!nogOpen() || gepauzeerd || vraagt) return;
                    if (moment != versie) {
                        bronnen(tr("De kluis is sinds dit overzicht gewijzigd. Bekijk de import opnieuw.",
                                "The vault changed after this preview. Review the import again."));
                        return;
                    }
                    pasImportToe(kandidaat, bron, u, app);
                }).create();
        importVenster.setOnDismissListener(d -> {
            boolean terugNaarBron = importVenster != null;
            importVenster = null; busy = false; wisImportSleutel();
            if (terugNaarBron && nogOpen() && !gepauzeerd && !vraagt && moment == versie) bronnen("");
        });
        importVenster.show();
    }

    /** Toont pas succes nadat de versleutelde momentopname daadwerkelijk is bewaard. */
    private void pasImportToe(WachtwoordKluis kandidaat, String bron, WachtwoordKluis.Uitkomst u, Context app) {
        final byte[] sleutel;
        synchronized (this) {
            sleutel = importSleutel;
            importSleutel = null;
            schrijvers++;
        }
        // Het sluitbericht mag de bevestigde bewerking niet als Annuleren behandelen.
        importVenster = null;
        versie++;
        importBewaart = true;
        LinearLayout p = pagina();
        label(p, tr("Wijzigingen opslaan…", "Saving changes…"), 18, ink);
        terug = this::finish;
        Runnable klaar = () -> {
            if (sleutel != null) Arrays.fill(sleutel, (byte) 0);
            synchronized (this) {
                schrijvers--;
                if (schrijvers == 0 && sluitNa) { sluitNa = false; WachtwoordKluis.geopend(false); }
            }
        };
        long nr = WachtwoordKluis.volgende();
        Thread draad = new Thread(App.veilig(() -> {
            boolean opgeslagen = false, automatisch = sleutel == null;
            try {
                kandidaat.sorteer();
                opgeslagen = WachtwoordKluis.schrijf(app, kandidaat.json(), nr);
                if (opgeslagen) {
                    if (sleutel != null) automatisch = BitwardenLocal.bewaarSleutel(app, sleutel);
                    App.log(app, "WACHTWOORDEN", bron + ": " + u.tekst());
                }
            } catch (Exception | OutOfMemoryError e) {
                App.log(app, "WACHTWOORDEN", "import bewaren: niet gelukt (" + e.getClass().getSimpleName() + ")");
            } finally { klaar.run(); }
            final boolean bewaard = opgeslagen, vanzelf = automatisch;
            h.post(() -> {
                importBewaart = false;
                if (bewaard && kluis != null) kluis = kandidaat; // ook als dit venster nu verborgen is: anders zet het volgende opslaan de oude terug
                weerOpen();
                if (!nogOpen() || gepauzeerd || vraagt) return;
                if (!bewaard) {
                    bronnen(tr("Opslaan is niet gelukt. Je bestaande wachtwoorden zijn niet gewijzigd.",
                            "Saving failed. Your existing passwords were not changed."));
                    return;
                }
                lijst(uitkomst(bron, u));
                if (!vanzelf) toast(tr("Automatisch bijwerken kon niet worden aangezet.", "Automatic updates could not be enabled."));
            });
        }), "wachtwoorden-import-bewaar");
        try { draad.start(); }
        catch (Throwable e) {
            klaar.run();
            importBewaart = false;
            bronnen(tr("Opslaan is niet gelukt. Je bestaande wachtwoorden zijn niet gewijzigd.",
                    "Saving failed. Your existing passwords were not changed."));
        }
    }

    /** Ontgrendelt de KeePass-kopie op een eigen draad en voegt hem samen. */
    private void keepass(EditText veld, boolean metSleutel, TextView m) {
        if (bezig(m)) return;
        final Uri sleutel = metSleutel ? kpSleutel() : null;
        final char[] pw = neem(veld);
        if (pw.length == 0 && sleutel == null) { busy = false; m.setText(tr("Vul het hoofdwachtwoord in.", "Enter the master password.")); return; }
        final Context app = getApplicationContext();
        final long sessie = importSessie();
        new Thread(App.veilig(() -> {
            byte[] raw = null, key = null;
            KeePassInvoer.Kop kop = new KeePassInvoer.Kop();
            String reden = null;
            List<WachtwoordLijst.Item> items = null;
            try {
                try (InputStream in = new FileInputStream(new File(app.getFilesDir(), KeePassBestand.PAD))) { raw = KeePassInvoer.bestand(in); }
                if (sleutel != null) {
                    try (InputStream in = app.getContentResolver().openInputStream(sleutel)) { key = KeePassInvoer.sleutel(in); }
                    catch (KeePassInvoer.Ongeldig e) { throw e; }
                    catch (FileNotFoundException | SecurityException e) {
                        android.content.SharedPreferences sp = app.getSharedPreferences(KeePassActivity.PREFS, MODE_PRIVATE);
                        if (sleutel.toString().equals(sp.getString("uri", null))) {
                            sp.edit().remove("uri").apply();
                            try { app.getContentResolver().releasePersistableUriPermission(sleutel, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                            catch (Exception ignored) { }
                        }
                        throw new KeePassInvoer.Ongeldig("sleutelbestand-weg");
                    }
                    catch (Exception e) { throw new KeePassInvoer.Ongeldig("sleutelbestand"); }
                }
                items = KeePassInvoer.open(raw, pw, key, kop);
            } catch (KeePassInvoer.Ongeldig e) { reden = e.reden; }
            catch (OutOfMemoryError e) { reden = "geheugen"; }
            catch (Throwable e) { reden = "bestand: " + e.getClass().getSimpleName(); }
            finally {
                Arrays.fill(pw, '\0');
                if (raw != null) Arrays.fill(raw, (byte) 0);
                if (key != null) Arrays.fill(key, (byte) 0);
            }
            boolean tik = "wachtwoord".equals(reden) || "sleutelbestand".equals(reden);
            App.log(app, "KEEPASS", "naar wachtwoorden: " + (reden == null ? "gelukt, " + items.size() + " items"
                    : (tik ? "niet geopend (" : "niet gelukt (") + reden + ")") + " [" + kop.tekst() + "]");
            final String r = reden;
            final List<WachtwoordLijst.Item> lijst = items;
            h.post(() -> {
                if (sessie != importSessie()) return;
                busy = false;
                if (!nogOpen()) { finish(); return; }
                if (r != null && bewerken) { toast(tr("KeePass kon niet worden bijgewerkt.", "KeePass could not be updated.")); return; }
                if (r != null) {
                    bronnen("sleutelbestand-weg".equals(r) ? tr("Je sleutelbestand is niet meer te lezen. Kies het opnieuw bij KeePass.",
                            "Your key file can no longer be read. Choose it again under KeePass.")
                            : "wachtwoord".equals(r) || "sleutelbestand".equals(r) ? tr("Het wachtwoord of sleutelbestand klopt niet.", "The password or key file is wrong.")
                            : tr("KeePass kon niet worden geopend.", "KeePass could not be opened."));
                    return;
                }
                bekijkImport(WachtwoordKluis.KEEPASS, lijst, null, app);
            });
        }), "wachtwoorden-keepass").start();
    }

    /** Bitwarden-kopie in de kluis: met het hoofdwachtwoord (en eventueel de sleutel onthouden), of met de bewaarde sleutel. */
    private void bitwarden(EditText veld, boolean onthoud, TextView m) {
        if (bezig(m)) return;
        final char[] pw = veld == null ? null : neem(veld);
        if (pw != null && pw.length == 0) { busy = false; m.setText(tr("Vul het hoofdwachtwoord in.", "Enter the master password.")); return; }
        final Context app = getApplicationContext();
        final long sessie = importSessie();
        new Thread(App.veilig(() -> {
            String reden = null;
            List<BitwardenKluis.Regel> regels = null;
            JSONObject kopie = null;
            byte[] gebruiker = null;
            try {
                kopie = BitwardenLocal.kopie(app);
                if (kopie == null) reden = "geen";
                else {
                    gebruiker = pw != null ? BitwardenKluis.gebruikerssleutel(kopie.optJSONObject("unlock"), pw) : BitwardenLocal.sleutel(app);
                    if (gebruiker == null) reden = "sleutel";
                    else {
                        int[] over = new int[1];
                        regels = BitwardenKluis.regels(kopie, gebruiker, over);
                        if (regels.isEmpty() && over[0] > 0 && !BitwardenKluis.sleutelPast(kopie, gebruiker)) {
                            reden = pw != null ? "wachtwoord" : "sleutel";
                        } else {
                            if (pw != null && onthoud) houdImportSleutel(gebruiker, sessie);
                        }
                    }
                }
            } catch (BitwardenKluis.Fout e) { reden = e.reden; }
            catch (OutOfMemoryError e) { reden = "geheugen"; }
            catch (Throwable e) { reden = "formaat"; }
            finally {
                if (pw != null) Arrays.fill(pw, '\0');
                if (gebruiker != null) Arrays.fill(gebruiker, (byte) 0);
            }
            if (reden != null && !"wachtwoord".equals(reden)) App.log(app, "WACHTWOORDEN", "bitwarden: niet gelukt (" + reden + ")");
            final String r = reden;
            final List<BitwardenKluis.Regel> rg = regels;
            final JSONObject kp = kopie;
            h.post(() -> {
                if (sessie != importSessie()) return;
                busy = false;
                if (!nogOpen()) { finish(); return; }
                if (r != null && bewerken) { toast(tr("Bitwarden kon niet worden bijgewerkt.", "Bitwarden could not be updated.")); return; }
                if (r != null) {
                    bronnen("geen".equals(r) ? tr("Haal je kluis eerst op bij Bitwarden Cloud.", "Fetch your vault first under Bitwarden Cloud.")
                            : "wachtwoord".equals(r) ? tr("Dit hoofdwachtwoord klopt niet.", "This master password is wrong.")
                            : "sleutel".equals(r) ? tr("Kies zo nodig Niet meer vanzelf bijwerken en vul je Bitwarden-hoofdwachtwoord opnieuw in.",
                                    "If needed, choose Stop updating by itself, then enter your Bitwarden master password again.")
                            : tr("Bitwarden kon niet worden geopend.", "Bitwarden could not be opened."));
                    return;
                }
                bekijkImport(WachtwoordKluis.BITWARDEN, WachtwoordKluis.uitBitwarden(rg), kluis.bitwardenAanwezig(kp),
                        !WachtwoordKluis.nieuweKopie(kp), app);
            });
        }), "wachtwoorden-bitwarden").start();
    }
}
