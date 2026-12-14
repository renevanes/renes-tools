package nl.rene.tools;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/**
 * Alle wachtwoorden in één lijst (wens van Rene, 14-12-2026): de lokale KeePass-kopie en de Bitwarden-kopie samen
 * ontgrendelen en doorzoeken. Alleen lezen; alles alleen in het geheugen van dit venster, hooguit 5 minuten.
 */
public final class WachtwoordenActivity extends Activity {
    private static final int CONFIRM = 151;
    private static final long SESSION_MS = 5 * 60_000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean en, confirmed, busy;
    private long opened;
    private CheckBox kpAan;
    private EditText kpVeld, bwVeld;
    private TextView message;
    private Button knop;
    private WachtwoordLijst lijst;
    private int bg, card, ink, muted, primary, onPrimary;
    private String tr(String nl, String engels) { return en ? engels : nl; }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null || !km.isDeviceSecure() ? null
                : km.createConfirmDeviceCredentialIntent(tr("Wachtwoorden", "Passwords"), tr("Ontgrendel je telefoon voor je wachtwoorden", "Unlock your phone for your passwords"));
        if (confirm == null) { android.widget.Toast.makeText(this, tr("Stel eerst een schermvergrendeling in.", "Set up a screen lock first."), android.widget.Toast.LENGTH_LONG).show(); finish(); return; }
        startActivityForResult(confirm, CONFIRM);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CONFIRM) return;
        if (resultCode != RESULT_OK) { finish(); return; }
        if (!secure()) { finish(); return; }
        confirmed = true;
        opened = SystemClock.elapsedRealtime();
        home("");
        h.postDelayed(this::finish, SESSION_MS);
    }

    @Override protected void onStop() {
        super.onStop();
        if (!confirmed) return;
        wis();
        finish();
    }

    @Override public void finish() {
        h.removeCallbacksAndMessages(null);
        wis();
        super.finish();
    }

    private boolean secure() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure() && !km.isDeviceLocked();
    }

    private boolean nogGeldig() { return confirmed && secure() && SystemClock.elapsedRealtime() - opened < SESSION_MS; }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        wis();
        super.onDestroy();
    }

    private void wis() {
        if (kpVeld != null) kpVeld.getText().clear();
        if (bwVeld != null) bwVeld.getText().clear();
        if (lijst != null) { lijst.wis(); lijst = null; }
    }

    private File kpBestand() { return new File(getFilesDir(), KeePassBestand.PAD); }

    private Uri kpSleutel() {
        String u = getSharedPreferences(KeePassActivity.PREFS, MODE_PRIVATE).getString("uri", null);
        return u == null ? null : Uri.parse(u);
    }

    private boolean heeftBitwarden() {
        try { return BitwardenLocal.status(this).optBoolean("unlock"); } catch (Exception e) { return false; }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void palette() {
        boolean dark = Thema.dark(this);
        bg = dark ? (Thema.amoled(this) ? Color.BLACK : Thema.BG_DARK) : Thema.BG_LIGHT;
        card = dark ? 0xFF192024 : Color.WHITE;
        ink = dark ? 0xFFE7ECEF : 0xFF1C2428;
        muted = dark ? 0xFFB1BCC3 : 0xFF576169;
        primary = dark ? 0xFF8CD6C3 : 0xFF185D52;
        onPrimary = dark ? 0xFF073C31 : Color.WHITE;
    }

    private LinearLayout shell() {
        palette();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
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
        boolean dark = Thema.dark(this);
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                     | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
        } else {
            getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        setContentView(root);
        root.requestApplyInsets();
        return root;
    }

    private TextView label(LinearLayout p, String t, int sp, int kleur) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(kleur);
        v.setPadding(0, dp(5), 0, dp(5));
        p.addView(v);
        return v;
    }

    private GradientDrawable vlak(int kleur) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(8)); d.setColor(kleur);
        return d;
    }

    private Button actie(LinearLayout p, String t, boolean hoofd, Runnable klik) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(hoofd ? onPrimary : ink); b.setMinHeight(dp(48));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x267F7F7F), vlak(hoofd ? primary : card), vlak(0xFFFFFFFF)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        p.addView(b, lp);
        b.setOnClickListener(v -> klik.run());
        return b;
    }

    private EditText veld(LinearLayout p, String omschrijving) {
        TextView l = label(p, omschrijving, 14, ink);
        EditText e = new EditText(this);
        e.setId(View.generateViewId());
        l.setLabelFor(e.getId());
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
        e.setTextColor(ink);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        p.addView(WachtwoordLijst.metOogje(this, e, ink, en), new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private void home(String note) {
        LinearLayout root = shell();
        ScrollView scroll = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(p);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        label(p, tr("Alle wachtwoorden", "All passwords"), 28, ink);
        label(p, tr("Ontgrendel je kluizen hier samen; je ziet dan alle items in één lijst. Laat een veld leeg om die kluis over te slaan. Tools bewaart je wachtwoorden niet.",
                "Unlock your vaults together here to see all items in one list. Leave a field empty to skip that vault. Tools does not save your passwords."), 14, muted);
        boolean kp = kpBestand().isFile(), bw = heeftBitwarden();
        kpVeld = bwVeld = null;
        kpAan = null;
        if (kp) {
            boolean sleutel = kpSleutel() != null;
            if (sleutel) {
                kpAan = new CheckBox(this);
                kpAan.setText(tr("KeePass openen (met je sleutelbestand)", "Open KeePass (with your key file)"));
                kpAan.setTextColor(ink);
                kpAan.setChecked(true);
                kpAan.setMinHeight(dp(48));
                p.addView(kpAan);
            }
            kpVeld = veld(p, sleutel ? tr("Hoofdwachtwoord van KeePass (leeg als je alleen het sleutelbestand gebruikt)",
                    "KeePass master password (empty if you only use the key file)") : tr("Hoofdwachtwoord van KeePass", "KeePass master password"));
        }
        if (bw) bwVeld = veld(p, tr("Hoofdwachtwoord van Bitwarden", "Bitwarden master password"));
        if (!kp && !bw) label(p, tr("Er is nog geen kluis. Importeer een KeePass-bestand of koppel Bitwarden bij Wachtwoordkluis.",
                "There is no vault yet. Import a KeePass file or connect Bitwarden under Password vault."), 15, ink);
        message = label(p, note, 14, muted);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (kp || bw) knop = actie(p, tr("Ontgrendelen", "Unlock"), true, this::open);
        actie(p, tr("Sluiten", "Close"), false, this::finish);
    }

    private static char[] neem(EditText e) {
        if (e == null) return null;
        char[] c = new char[e.length()];
        TextUtils.getChars(e.getText(), 0, c.length, c, 0);
        e.getText().clear();
        return c;
    }

    /** Ontgrendelt wat ingevuld is (KeePass ook met alleen het sleutelbestand), op een eigen draad. */
    private void open() {
        if (busy) return;
        final Uri sleutel = kpSleutel();
        if (!nogGeldig()) { finish(); return; }
        final boolean kpMee = kpVeld != null && (kpAan != null ? kpAan.isChecked() : kpVeld.length() > 0);
        final boolean bwMee = bwVeld != null && bwVeld.length() > 0;
        if (!kpMee && !bwMee) { message.setText(tr("Vul minstens één hoofdwachtwoord in.", "Enter at least one master password.")); return; }
        final android.content.Context app = getApplicationContext();
        final char[] kpPw = kpMee ? neem(kpVeld) : null, bwPw = bwMee ? neem(bwVeld) : null;
        if (!kpMee && kpVeld != null) kpVeld.getText().clear();
        busy = true;
        if (knop != null) knop.setEnabled(false);
        message.setText(tr("Kluizen worden geopend… Dit kan even duren.", "Opening the vaults… This can take a while."));
        new Thread(App.veilig(() -> {
            List<WachtwoordLijst.Item> alles = new ArrayList<>();
            List<String> fouten = new ArrayList<>();
            int gelukt = 0;
            if (kpPw != null) {
                byte[] raw = null, key = null;
                KeePassInvoer.Kop kop = new KeePassInvoer.Kop();
                String reden = null;
                int n = 0;
                try {
                    try (InputStream in = new FileInputStream(kpBestand())) { raw = KeePassInvoer.bestand(in); }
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
                    for (WachtwoordLijst.Item i : KeePassInvoer.open(raw, kpPw, key, kop)) { i.bron = "KeePass"; alles.add(i); n++; }
                    gelukt++;
                } catch (KeePassInvoer.Ongeldig e) { reden = e.reden; }
                catch (OutOfMemoryError e) { reden = "geheugen"; }
                catch (Throwable e) { reden = "bestand: " + e.getClass().getSimpleName(); }
                finally {
                    Arrays.fill(kpPw, '\0');
                    if (raw != null) Arrays.fill(raw, (byte) 0);
                    if (key != null) Arrays.fill(key, (byte) 0);
                }
                boolean tik = "wachtwoord".equals(reden) || "sleutelbestand".equals(reden);
                App.log(app, "KEEPASS", "samen openen: " + (reden == null ? "gelukt, " + n + " items"
                        : (tik ? "niet geopend (" : "niet gelukt (") + reden + ")") + " [" + kop.tekst() + "]");
                if ("sleutelbestand-weg".equals(reden)) fouten.add(tr("KeePass: je sleutelbestand is niet meer te lezen. Kies het opnieuw bij KeePass.",
                        "KeePass: your key file can no longer be read. Choose it again under KeePass."));
                else if (reden != null) fouten.add(tik ? tr("KeePass: wachtwoord of sleutelbestand klopt niet.", "KeePass: the password or key file is wrong.")
                        : tr("KeePass kon niet worden geopend.", "KeePass could not be opened."));
            }
            if (bwPw != null) {
                String reden = null;
                int[] over = new int[1];
                try {
                    JSONObject kopie = BitwardenLocal.kopie(app);
                    if (kopie == null) reden = "geen";
                    else for (BitwardenKluis.Regel r : BitwardenKluis.ontgrendel(kopie, bwPw, over)) {
                        WachtwoordLijst.Item i = new WachtwoordLijst.Item(r.titel, r.gebruiker, r.wachtwoord, r.notitie, r.websites);
                        i.bron = "Bitwarden";
                        alles.add(i);
                    }
                    if (reden == null) gelukt++;
                } catch (BitwardenKluis.Fout e) { reden = e.reden; }
                catch (OutOfMemoryError e) { reden = "geheugen"; }
                catch (Throwable e) { reden = "formaat"; }
                finally { Arrays.fill(bwPw, '\0'); }
                if (reden == null) App.log(app, "BITWARDEN", "kluis samen geopend" + (over[0] > 0 ? ", " + over[0] + " niet te openen" : ""));
                else if (!"wachtwoord".equals(reden)) App.log(app, "BITWARDEN", "kluis samen openen niet gelukt (" + reden + ")");
                if ("geen".equals(reden)) fouten.add(tr("Bitwarden: haal de kluis eerst op bij Bitwarden Cloud.", "Bitwarden: fetch the vault first under Bitwarden Cloud."));
                else if (reden != null) fouten.add("wachtwoord".equals(reden) ? tr("Bitwarden: dit hoofdwachtwoord klopt niet.", "Bitwarden: this master password is wrong.")
                        : tr("Bitwarden kon niet worden geopend.", "Bitwarden could not be opened."));
            }
            Collections.sort(alles, (x, y) -> x.titel.toLowerCase(Locale.ROOT).compareTo(y.titel.toLowerCase(Locale.ROOT)));
            final boolean iets = gelukt > 0;
            final String melding = TextUtils.join(" ", fouten);
            h.post(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                if (!nogGeldig()) { finish(); return; }
                if (!iets) { home(melding); return; }
                LinearLayout root = shell();
                lijst = new WachtwoordLijst(this, new WachtwoordLijst.Stijl(ink, muted, card, primary, onPrimary, en),
                        tr("Alle wachtwoorden", "All passwords"), alles, this::finish);
                lijst.lijst(root);
                if (!melding.isEmpty()) android.widget.Toast.makeText(this, melding, android.widget.Toast.LENGTH_LONG).show();
            });
        }), "wachtwoorden-open").start();
    }
}
