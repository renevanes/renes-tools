package nl.rene.tools;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Het wachtwoord wordt alleen hier gevraagd; de app bewaart uitsluitend de oorspronkelijk versleutelde kopie. */
public final class KeePassActivity extends Activity {
    private static final String DIR = "keepass";

    private static final int CREDENTIAL = 141, PICK = 142, KEYPICK = 143;
    /** Alleen de verwijzing naar het sleutelbestand (met leesrecht van Android), nooit de inhoud. */
    static final String PREFS = "keepass_sleutel";
    private static final long SESSION_MS = 5 * 60_000;
    private static final Object IMPORT_SLOT = new Object();
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean en, unlocked, busy;
    /** Geopend vanuit de wachtwoordmanager: zegt bij sluiten of Rene gewoon terugging (dan daar niet opnieuw ontgrendelen). */
    private boolean terugOk;
    private volatile int generation;
    private int waiting;
    private long opened;
    private Uri selected, keyUri;
    private EditText password;
    private TextView message;
    private WachtwoordLijst lijst;
    private LinearLayout panel;
    private List<WachtwoordLijst.Item> entries = Collections.emptyList();
    private int bg, card, ink, muted, primary, onPrimary;
    private String tr(String nl, String english) { return en ? english : nl; }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        keyUri = onthouden();
        // Vanuit de wachtwoordmanager (die net ontgrendelde): niet nog een keer de schermvergrendeling.
        if (WachtwoordVrijgave.neem(getIntent().getStringExtra("pas"), SystemClock.elapsedRealtime()) && secure()) { terugOk = true; ontgrendeld(); }
        else confirm();
    }

    private File vault() { return new File(new File(getFilesDir(), DIR), KeePassBestand.NAAM); }

    private boolean hasVault() { return vault().isFile(); }

    private boolean secure() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        return keyguard != null && keyguard.isDeviceSecure() && !keyguard.isDeviceLocked();
    }

    private void confirm() {
        unlocked = false;
        KeyguardManager manager = getSystemService(KeyguardManager.class);
        Intent i = manager == null ? null : manager.createConfirmDeviceCredentialIntent("KeePass",
                tr("Ontgrendel je telefoon voor KeePass", "Unlock your phone to use KeePass"));
        if (i == null) {
            new AlertDialog.Builder(this).setTitle("KeePass")
                    .setMessage(tr("Stel eerst een schermvergrendeling in.", "Set up a screen lock first."))
                    .setPositiveButton("OK", (d, w) -> verlopen()).setOnCancelListener(d -> verlopen()).show();
            return;
        }
        waiting = CREDENTIAL;
        startActivityForResult(i, CREDENTIAL);
    }

    private Uri onthouden() {
        String u = getSharedPreferences(PREFS, MODE_PRIVATE).getString("uri", null);
        return u == null ? null : Uri.parse(u);
    }

    /** Na een geslaagde ontgrendeling: dit sleutelbestand (of geen) hoort voortaan bij de kopie op de telefoon. */
    private void onthoud(Uri key) {
        Uri oud = onthouden();
        if (key != null && key.equals(oud)) return;
        if (key != null) {
            try { getContentResolver().takePersistableUriPermission(key, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (Exception e) { key = null; } // dan de volgende keer opnieuw kiezen
        }
        if (oud != null) {
            try { getContentResolver().releasePersistableUriPermission(oud, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (Exception ignored) { }
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("uri", key == null ? null : key.toString()).apply();
    }

    private void chooseKey() {
        if (busy) return;
        wipeView();
        shell();
        waiting = KEYPICK;
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), KEYPICK);
        } catch (Exception e) {
            waiting = 0;
            home(tr("De bestandskiezer kan niet worden geopend.", "Could not open the file picker."));
        }
    }

    private void choose() {
        if (busy) return;
        wipeView();
        selected = null;
        keyUri = null; // een ander bestand heeft misschien een ander (of geen) sleutelbestand
        shell();
        waiting = PICK;
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), PICK);
        } catch (Exception e) {
            waiting = 0;
            home(tr("De bestandskiezer kan niet worden geopend.", "Could not open the file picker."));
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent i) {
        super.onActivityResult(requestCode, resultCode, i);
        if (requestCode != waiting || isFinishing()) return;
        waiting = 0;
        if (requestCode == PICK) {
            selected = resultCode == RESULT_OK && i != null && i.getData() != null
                    && "content".equals(i.getData().getScheme()) ? i.getData() : null;
            if (selected == null) keyUri = onthouden(); // geannuleerd: de kopie houdt haar sleutelbestand
            confirm(); // nieuw controleren na de bestandskiezer; die heeft nooit het kluiswachtwoord
        } else if (requestCode == KEYPICK) {
            if (resultCode == RESULT_OK && i != null && i.getData() != null && "content".equals(i.getData().getScheme())) keyUri = i.getData();
            confirm();
        } else if (resultCode != RESULT_OK || !secure()) {
            terugOk = false;
            finish();
        } else ontgrendeld();
    }

    private void ontgrendeld() {
        unlocked = true;
        opened = SystemClock.elapsedRealtime();
        h.removeCallbacksAndMessages(null);
        h.postDelayed(this::verlopen, SESSION_MS);
        home("");
    }

    /** Op slot na SESSION_MS: de wachtwoordmanager vraagt dan zelf opnieuw. */
    private void verlopen() { terugOk = false; finish(); }

    @Override protected void onStop() {
        super.onStop();
        wipeView();
        if (waiting == 0) {
            if (!isFinishing()) terugOk = false; // weggegaan, niet teruggegaan
            selected = null; keyUri = null; finish();
        }
    }

    @Override public void finish() {
        setResult(terugOk ? RESULT_OK : RESULT_CANCELED);
        if (!terugOk) WachtwoordVrijgave.verlaten(); // de manager sluit meteen, niet pas als Rene terugkomt
        h.removeCallbacksAndMessages(null);
        waiting = 0;
        unlocked = false;
        selected = null;
        keyUri = null;
        wipeView();
        super.finish();
    }

    private void wipeView() {
        generation++;
        if (lijst != null) { lijst.wis(); lijst = null; }
        if (password != null) { password.getText().clear(); password = null; }
        entries = Collections.emptyList();
        if (panel != null) panel.removeAllViews();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private android.graphics.drawable.GradientDrawable surface(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setCornerRadius(dp(radius)); d.setColor(color);
        return d;
    }

    private LinearLayout shell() {
        boolean dark = Thema.dark(this);
        bg = Thema.bg(this); card = dark ? 0xFF192024 : 0xFFFFFFFF;
        ink = dark ? 0xFFE7ECEF : 0xFF1C2428; muted = dark ? 0xFFB1BCC3 : 0xFF576169;
        primary = dark ? 0xFF8CD6C3 : 0xFF185D52; onPrimary = dark ? 0xFF073C31 : 0xFFFFFFFF;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setFocusableInTouchMode(true);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 29) root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets e = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(e.left, e.top, e.right, e.bottom);
                return android.view.WindowInsets.CONSUMED;
            }
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        getWindow().getDecorView(); // eerst het venster maken: anders gaf getInsetsController() op sommige telefoons een NullPointerException
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                     | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
        } else {
            getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        setContentView(root); root.requestFocus(); root.requestApplyInsets();
        return root;
    }

    private void page(String title) {
        LinearLayout root = shell();
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        label(panel, title, 30, ink);
    }

    private TextView label(LinearLayout target, String text, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(sp); t.setTextColor(color);
        t.setPadding(0, dp(5), 0, dp(6)); target.addView(t);
        return t;
    }

    private Button action(LinearLayout target, String text, boolean main, Runnable onClick) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextColor(main ? onPrimary : ink); b.setMinHeight(dp(48));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x267F7F7F), surface(main ? primary : card, 8), surface(0xFFFFFFFF, 8)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8); target.addView(b, lp);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private void home(String note) {
        page("KeePass");
        label(panel, tr("De kopie blijft versleuteld op deze telefoon en gaat mee in Alles back-uppen → Alle appgegevens. Tools bewaart je KeePass-wachtwoord niet en verandert je originele bestand niet.",
                "The copy stays encrypted on this phone and is included in Back up everything → All app data. Tools does not save your KeePass password or modify the original file."), 14, muted);
        final boolean importing = selected != null;
        if (importing || hasVault()) {
            label(panel, keyUri == null ? tr("Sleutelbestand: geen", "Key file: none")
                    : tr("Sleutelbestand: gekozen", "Key file: selected"), 14, ink);
            if (keyUri == null) action(panel, tr("Sleutelbestand kiezen (alleen als je kluis er een heeft)",
                    "Choose key file (only if your vault uses one)"), false, this::chooseKey);
            else action(panel, tr("Geen sleutelbestand gebruiken", "Don't use a key file"), false, () -> {
                if (busy) return;
                keyUri = null; wipeView(); home("");
            });
            TextView desc = label(panel, keyUri == null ? tr("Hoofdwachtwoord van KeePass", "KeePass master password")
                    : tr("Hoofdwachtwoord van KeePass (leeg laten als je kluis alleen het sleutelbestand gebruikt)",
                    "KeePass master password (leave empty if your vault only uses the key file)"), 14, ink);
            password = new EditText(this);
            password.setId(View.generateViewId());
            desc.setLabelFor(password.getId());
            password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            password.setSaveEnabled(false);
            password.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
            password.setTextColor(ink);
            password.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            panel.addView(WachtwoordLijst.metOogje(this, password, ink, en), new LinearLayout.LayoutParams(-1, -2));
            message = label(panel, note, 14, muted);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            action(panel, importing ? tr("Ontgrendel en importeer", "Unlock and import") : tr("Open geïmporteerde kluis", "Open imported vault"),
                    true, this::openVault);
        } else {
            message = label(panel, note, 14, muted);
        }
        if (!importing) {
            boolean replace = hasVault();
            action(panel, replace ? tr("Kopie vervangen", "Replace copy") : tr("Kies een KeePass-bestand (.kdbx of .kdb)", "Choose a KeePass file (.kdbx or .kdb)"), !replace, () -> {
                if (!replace) choose();
                else new AlertDialog.Builder(this).setTitle(tr("Lokale KeePass-kopie vervangen?", "Replace local KeePass copy?"))
                        .setMessage(tr("Pas als je een ander bestand kunt ontgrendelen, wordt de lokale kopie vervangen.",
                                "The local copy is only replaced after you unlock another file."))
                        .setNegativeButton(tr("Annuleren", "Cancel"), null)
                        .setPositiveButton(tr("Bestand kiezen", "Choose file"), (d, w) -> choose()).show();
            });
            if (replace) action(panel, tr("Lokale kopie wissen", "Delete local copy"), false, this::askRemove);
        } else {
            action(panel, tr("Import annuleren", "Cancel import"), false, () -> {
                if (busy) return;
                wipeView(); selected = null; keyUri = onthouden(); home("");
            });
        }
        label(panel, tr("Ondersteund: KeePass 2 (KDBX 3.1, 4 en 4.1) en KeePass 1 (.kdb), maximaal 8 MB, met een hoofdwachtwoord, een sleutelbestand of allebei.",
                "Supported: KeePass 2 (KDBX 3.1, 4 and 4.1) and KeePass 1 (.kdb), up to 8 MB, with a master password, a key file or both."), 14, muted);
        action(panel, tr("Sluiten", "Close"), false, this::finish);
    }

    private void askRemove() {
        if (busy) return;
        new AlertDialog.Builder(this).setTitle(tr("Lokale KeePass-kopie wissen?", "Delete local KeePass copy?"))
                .setMessage(tr("Het originele KeePass-bestand blijft staan. Eerdere versleutelde back-ups veranderen niet.",
                        "The original KeePass file and earlier encrypted backups are unchanged."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Wissen", "Delete"), (d, w) -> {
                    vault().delete();
                    wipeView(); home(hasVault() ? tr("Wissen niet gelukt.", "Could not delete the copy.") : "");
                }).show();
    }

    private boolean current(int expected) {
        return generation == expected && !Thread.currentThread().isInterrupted();
    }

    private void openVault() {
        if (busy || !unlocked || !secure() || password == null) return;
        if (password.length() == 0 && keyUri == null) { message.setText(tr("Vul je KeePass-hoofdwachtwoord in.", "Enter your KeePass master password.")); return; }
        final int run = generation;
        char[] chars = new char[password.length()];
        TextUtils.getChars(password.getText(), 0, chars.length, chars, 0);
        password.getText().clear();
        password.setEnabled(false);
        final Uri source = selected, key = keyUri;
        final android.content.Context app = getApplicationContext();
        busy = true;
        message.setText(tr("Kluis wordt gecontroleerd… Bij zware beveiligingsinstellingen kan dit even duren.", "Checking the vault… With strong security settings this can take a while."));
        new Thread(() -> {
            String error = "bestand";
            List<WachtwoordLijst.Item> found = null;
            byte[] raw = null, keyData = null;
            KeePassInvoer.Kop kop = new KeePassInvoer.Kop();
            long begin = SystemClock.elapsedRealtime();
            try {
                synchronized (IMPORT_SLOT) {
                    if (!current(run)) return;
                    try (InputStream in = source != null ? getContentResolver().openInputStream(source) : new FileInputStream(vault())) {
                        raw = KeePassInvoer.bestand(in);
                    }
                    if (key != null) {
                        try (InputStream in = getContentResolver().openInputStream(key)) { keyData = KeePassInvoer.sleutel(in); }
                        catch (KeePassInvoer.Ongeldig e) { throw e; }
                        catch (Exception e) {
                            boolean weg = e instanceof FileNotFoundException || e instanceof SecurityException;
                            if (weg && key.equals(onthouden())) h.post(() -> { onthoud(null); keyUri = null; }); // weg of geen recht meer
                            throw new KeePassInvoer.Ongeldig("sleutelbestand");
                        }
                    }
                    List<WachtwoordLijst.Item> decoded = KeePassInvoer.open(raw, chars, keyData, kop);
                    if (!current(run) || !secure()) return;
                    // De uiteindelijke kopie wordt pas na een geslaagde ontgrendeling vervangen.
                    if (source != null && !KeePassBestand.bewaar(vault(), raw, () -> current(run) && secure())) return;
                    found = decoded;
                }
            } catch (KeePassInvoer.Ongeldig e) { error = e.reden; }
            catch (FileNotFoundException e) { error = "openen"; }
            catch (OutOfMemoryError e) { error = "geheugen"; }
            catch (Throwable e) { error = "bestand: " + e.getClass().getSimpleName(); /* nooit pad, tekst of accountgegevens */ }
            finally {
                Arrays.fill(chars, '\0');
                if (raw != null) Arrays.fill(raw, (byte) 0);
                if (keyData != null) Arrays.fill(keyData, (byte) 0);
            }
            if (current(run)) {
                // Alleen vaste woorden, het formaat en de sleutelafleiding; nooit namen, paden of inhoud.
                App.log(app, "KEEPASS", (source != null ? "importeren" : "openen") + ": "
                        + (found != null ? "gelukt, " + found.size() + " items"
                            // Een tikfout in het wachtwoord is geen fout van de app: niet als probleem melden (Logboek.MIS).
                            : ("wachtwoord".equals(error) || "sleutelbestand".equals(error) ? "niet geopend (" : "niet gelukt (") + error + ")")
                        + " [" + kop.tekst() + (key != null ? ", met sleutelbestand" : "") + ", "
                        + (SystemClock.elapsedRealtime() - begin) / 1000 + " s]");
            }
            if (error.startsWith("bestand")) error = "bestand";
            if ("wachtwoord".equals(error) && kop.major == 1) error = "wachtwoord-kdb";
            final String result = error;
            final List<WachtwoordLijst.Item> list = found;
            h.post(() -> {
                busy = false;
                if (!current(run) || !unlocked || isFinishing() || isDestroyed()) return;
                if (!secure() || SystemClock.elapsedRealtime() - opened >= SESSION_MS) { verlopen(); return; }
                if (list == null) {
                    if (password != null) password.setEnabled(true);
                    if (key != null && keyUri == null) { wipeView(); home(errorText(result, true)); return; } // sleutelbestand vergeten
                    message.setText(errorText(result, key != null)); return;
                }
                onthoud(key);
                selected = null;
                password = null;
                entries = list;
                list();
            });
        }, "keepass-invoer").start();
    }

    private String errorText(String error, boolean metSleutel) {
        // KeePass 1 heeft geen eigen controle op beschadiging: een kapot bestand lijkt op een verkeerd wachtwoord.
        if ("wachtwoord-kdb".equals(error)) return errorText("wachtwoord", metSleutel)
                + tr(" Of het bestand is beschadigd.", " Or the file is damaged.");
        switch (error) {
            case "versie": return tr("Deze versie van het KeePass-bestand kent Tools niet. Gebruik KDBX 3.1, 4 of 4.1, of KeePass 1 (.kdb).",
                    "Tools does not know this version of the KeePass file. Use KDBX 3.1, 4 or 4.1, or KeePass 1 (.kdb).");
            case "versleuteling": return tr("Deze versleuteling van KeePass 1 kent Tools niet (alleen AES en Twofish).",
                    "Tools does not know this KeePass 1 encryption (only AES and Twofish).");
            case "wachtwoord": return !metSleutel
                    ? tr("Dit wachtwoord opent de kluis niet. Gebruikt je kluis een sleutelbestand? Kies het dan ook.",
                        "This password did not unlock the vault. Does your vault use a key file? Then choose it too.")
                    : tr("Dit wachtwoord en sleutelbestand openen de kluis niet.", "This password and key file did not unlock the vault.");
            case "sleutelbestand": return tr("Het sleutelbestand kan niet worden gelezen. Kies het opnieuw.", "Could not read the key file. Choose it again.");
            case "grootte": return tr("Dit bestand is te groot voor de import.", "This file is too large to import.");
            case "kdf": case "geheugen": return tr("Deze KeePass-beveiligingsinstellingen zijn niet geschikt voor deze telefoon.", "These KeePass security settings cannot be used on this phone.");
            case "openen": return tr("Kan dit bestand niet openen. Kies het opnieuw.", "Could not open this file. Select it again.");
            default: return tr("Dit bestand kon niet veilig worden geopend. Je bestaande kopie blijft staan.",
                    "Could not safely open this file. Your existing copy is unchanged.");
        }
    }

    private void list() {
        LinearLayout root = shell();
        lijst = new WachtwoordLijst(this, new WachtwoordLijst.Stijl(ink, muted, card, primary, onPrimary, en), "KeePass",
                entries, this::finish);
        entries = Collections.emptyList();
        lijst.lijst(root);
    }
}
