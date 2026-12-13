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
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import app.keemobile.kotpass.models.Entry;
import app.keemobile.kotpass.models.EntryValue;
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

    private static final int CREDENTIAL = 141, PICK = 142;
    private static final long VIEW_MS = 15_000, SESSION_MS = 3 * 60_000;
    private static final Object IMPORT_SLOT = new Object();
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean en, unlocked, busy;
    private volatile int generation;
    private int waiting;
    private long opened;
    private Uri selected;
    private EditText password;
    private TextView message, shownPassword;
    private LinearLayout panel;
    private List<Entry> entries = Collections.emptyList();
    private int bg, card, ink, muted, primary, onPrimary;
    private String tr(String nl, String english) { return en ? english : nl; }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        confirm();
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
                    .setPositiveButton("OK", (d, w) -> finish()).setOnCancelListener(d -> finish()).show();
            return;
        }
        waiting = CREDENTIAL;
        startActivityForResult(i, CREDENTIAL);
    }

    private void choose() {
        if (busy) return;
        wipeView();
        selected = null;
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
            confirm(); // nieuw controleren na de bestandskiezer; die heeft nooit het kluiswachtwoord
        } else if (resultCode != RESULT_OK || !secure()) {
            finish();
        } else {
            unlocked = true;
            opened = SystemClock.elapsedRealtime();
            h.removeCallbacksAndMessages(null);
            h.postDelayed(this::finish, SESSION_MS);
            home("");
        }
    }

    @Override protected void onStop() {
        super.onStop();
        wipeView();
        if (waiting == 0) { selected = null; finish(); }
    }

    @Override public void finish() {
        h.removeCallbacksAndMessages(null);
        waiting = 0;
        unlocked = false;
        selected = null;
        wipeView();
        super.finish();
    }

    private void hidePassword() {
        if (shownPassword == null) return;
        h.removeCallbacksAndMessages(shownPassword);
        shownPassword.setText("••••••••");
        shownPassword = null;
    }

    private void wipeView() {
        generation++;
        hidePassword();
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
        hidePassword();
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
            TextView desc = label(panel, tr("Hoofdwachtwoord van KeePass", "KeePass master password"), 14, ink);
            password = new EditText(this);
            password.setId(View.generateViewId());
            desc.setLabelFor(password.getId());
            password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            password.setSaveEnabled(false);
            password.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
            password.setTextColor(ink);
            password.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            panel.addView(password, new LinearLayout.LayoutParams(-1, -2));
            message = label(panel, note, 14, muted);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            action(panel, importing ? tr("Ontgrendel en importeer", "Unlock and import") : tr("Open geïmporteerde kluis", "Open imported vault"),
                    true, this::openVault);
        } else {
            message = label(panel, note, 14, muted);
        }
        if (!importing) {
            boolean replace = hasVault();
            action(panel, replace ? tr("Kopie vervangen", "Replace copy") : tr("Kies een .kdbx-bestand", "Choose a .kdbx file"), !replace, () -> {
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
                wipeView(); selected = null; home("");
            });
        }
        label(panel, tr("Ondersteund: KDBX 4 en 4.1 (maximaal 8 MB), beveiligd met alleen een hoofdwachtwoord.",
                "Supported: KDBX 4 and 4.1 (up to 8 MB), protected by a master password only."), 14, muted);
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
        if (password.length() == 0) { message.setText(tr("Vul je KeePass-hoofdwachtwoord in.", "Enter your KeePass master password.")); return; }
        final int run = generation;
        char[] chars = new char[password.length()];
        TextUtils.getChars(password.getText(), 0, chars.length, chars, 0);
        password.getText().clear();
        password.setEnabled(false);
        final Uri source = selected;
        busy = true;
        message.setText(tr("Kluis wordt gecontroleerd…", "Checking the vault…"));
        new Thread(() -> {
            String error = "bestand";
            List<Entry> found = null;
            byte[] raw = null;
            try {
                synchronized (IMPORT_SLOT) {
                    if (!current(run)) return;
                    try (InputStream in = source != null ? getContentResolver().openInputStream(source) : new FileInputStream(vault())) {
                        raw = KeePassInvoer.bestand(in);
                    }
                    List<Entry> decoded = KeePassInvoer.open(raw, chars);
                    if (!current(run) || !secure()) return;
                    // De uiteindelijke kopie wordt pas na een geslaagde ontgrendeling vervangen.
                    if (source != null && !KeePassBestand.bewaar(vault(), raw, () -> current(run) && secure())) return;
                    found = decoded;
                }
            } catch (KeePassInvoer.Ongeldig e) { error = e.reden; }
            catch (FileNotFoundException e) { error = "openen"; }
            catch (OutOfMemoryError e) { error = "geheugen"; }
            catch (Throwable ignored) { /* Nooit pad, accountgegevens of bibliotheekdetails loggen. */ }
            finally {
                Arrays.fill(chars, '\0');
                if (raw != null) Arrays.fill(raw, (byte) 0);
            }
            final String result = error;
            final List<Entry> list = found;
            h.post(() -> {
                busy = false;
                if (!current(run) || !unlocked || isFinishing() || isDestroyed()) return;
                if (!secure() || SystemClock.elapsedRealtime() - opened >= SESSION_MS) { finish(); return; }
                if (list == null) {
                    if (password != null) password.setEnabled(true);
                    message.setText(errorText(result)); return;
                }
                selected = null;
                password = null;
                entries = list;
                list();
            });
        }, "keepass-invoer").start();
    }

    private String errorText(String error) {
        switch (error) {
            case "versie": return tr("Gebruik een KeePass-bestand in KDBX 4- of 4.1-formaat.", "Use a KeePass file in KDBX 4 or 4.1 format.");
            case "wachtwoord": return tr("Dit wachtwoord opent de kluis niet. Een extra sleutelbestand wordt nog niet ondersteund.",
                    "This password did not unlock the vault. An additional key file is not supported yet.");
            case "grootte": return tr("Dit bestand is te groot voor de import.", "This file is too large to import.");
            case "kdf": case "geheugen": return tr("Deze KeePass-beveiligingsinstellingen zijn niet geschikt voor deze telefoon.", "These KeePass security settings cannot be used on this phone.");
            case "openen": return tr("Kan dit bestand niet openen. Kies het opnieuw.", "Could not open this file. Select it again.");
            default: return tr("Dit bestand kon niet veilig worden geopend. Je bestaande kopie blijft staan.",
                    "Could not safely open this file. Your existing copy is unchanged.");
        }
    }

    private static String value(EntryValue value) { return value == null ? "" : value.getContent(); }

    private static String bounded(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    private void list() {
        LinearLayout root = shell();
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.addView(panel, new LinearLayout.LayoutParams(-1, -1));
        label(panel, "KeePass", 30, ink);
        action(panel, tr("Vergrendel kluis", "Lock vault"), false, this::finish);
        label(panel, entries.isEmpty() ? tr("Geen vermeldingen.", "No entries.") : tr("Alleen lezen", "Read only"), 14, muted);
        ArrayList<String> titles = new ArrayList<>();
        for (Entry entry : entries) {
            String title = bounded(value(entry.getFields().getTitle()), 160);
            titles.add(title.isEmpty() ? tr("Zonder titel", "Untitled") : title);
        }
        ListView list = new ListView(this);
        list.setAdapter(new Titles(this, titles, ink));
        list.setOnItemClickListener((parent, view, position, id) -> detail(position));
        panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    static final class Titles extends ArrayAdapter<String> {
        final int color;
        Titles(Activity activity, List<String> rows, int color) {
            super(activity, android.R.layout.simple_list_item_1, rows); this.color = color;
        }
        @Override public View getView(int p, View view, android.view.ViewGroup parent) {
            TextView row = (TextView) super.getView(p, view, parent);
            row.setTextColor(color); return row;
        }
    }

    private void detail(int i) {
        if (!unlocked || i < 0 || i >= entries.size()) return;
        Entry entry = entries.get(i);
        page(bounded(value(entry.getFields().getTitle()), 160));
        action(panel, tr("Terug naar vermeldingen", "Back to entries"), false, this::list);
        label(panel, tr("Gebruikersnaam", "Username"), 14, muted);
        label(panel, bounded(value(entry.getFields().getUserName()), 1024), 16, ink);
        label(panel, tr("Website", "Website"), 14, muted);
        label(panel, bounded(value(entry.getFields().getUrl()), 1024), 16, ink);
        TextView secret = label(panel, "••••••••", 16, ink);
        if (Build.VERSION.SDK_INT >= 34) secret.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        action(panel, tr("Toon wachtwoord 15 seconden", "Show password for 15 seconds"), false, () -> {
            if (!unlocked || !secure()) { finish(); return; }
            shownPassword = secret;
            secret.setText(bounded(value(entry.getFields().getPassword()), 4096));
            h.removeCallbacksAndMessages(secret);
            h.postAtTime(this::hidePassword, secret, SystemClock.uptimeMillis() + VIEW_MS);
        });
    }
}
