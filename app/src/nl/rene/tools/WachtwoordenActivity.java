package nl.rene.tools;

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
import android.widget.Button;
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
import org.json.JSONObject;

/**
 * De wachtwoordmanager van Tools (wens van Rene, 14-12-2026: "een normale wachtwoordmanager" onder de tegel
 * Wachtwoordkluis). Opent met de schermvergrendeling (keuze van Rene) en toont de eigen kluis ({@link WachtwoordKluis}):
 * zoeken, bekijken, kopiëren, 2FA-codes, toevoegen, bewerken en weghalen, met een wachtwoordgenerator. KeePass en
 * Bitwarden vullen de kluis aan (Importeren); Bitwarden ook vanzelf na elke sync als Rene dat aanzet. De tegel Wachtwoordkluis
 * opent dit venster meteen; KeePass kiezen en Bitwarden koppelen gaan vanuit Importeren naar hun eigen venster (BRON),
 * zonder nog een keer de schermvergrendeling (WachtwoordVrijgave).
 * FLAG_SECURE, geen autofill of contentcapture; alles alleen in het geheugen van dit venster, op slot na 5 minuten niets
 * doen of zodra het uit beeld gaat.
 */
public final class WachtwoordenActivity extends Activity {
    private static final int CONFIRM = 151;
    private static final long SESSION_MS = 5 * 60_000;
    private static final int[] LENGTES = {16, 20, 24, 32};
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable slot = this::finish;
    private final Object TIK = new Object();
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
    private String bronSoort;
    private long kpVoor;
    private TextView bronM;
    private boolean en, confirmed, busy, geteld, bewerken, gepauzeerd, vraagt, sluitNa;
    private int schrijvers;
    private View inhoud;
    private WachtwoordKluis kluis;
    private String zoek = "";
    private boolean alleenVerschil;
    private int lijstPositie;
    /** Wat terug doet op dit scherm (null = sluiten). */
    private Runnable terug;
    private TextView getoond;
    private int lengte = 20;
    private int bg, card, ink, muted, primary, onPrimary;
    private String tr(String nl, String engels) { return en ? engels : nl; }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) {
            setRecentsScreenshotEnabled(false);
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    (android.window.OnBackInvokedCallback) this::terugKnop);
        }
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null || !km.isDeviceSecure() ? null
                : km.createConfirmDeviceCredentialIntent(tr("Wachtwoorden", "Passwords"), tr("Ontgrendel je telefoon voor je wachtwoorden", "Unlock your phone for your passwords"));
        if (confirm == null) { Toast.makeText(this, tr("Stel eerst een schermvergrendeling in.", "Set up a screen lock first."), Toast.LENGTH_LONG).show(); finish(); return; }
        startActivityForResult(confirm, CONFIRM);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == BRON) {
            inBron = false;
            WachtwoordVrijgave.bijVerlaten(null);
            WachtwoordVrijgave.neem(null, 0); // niet gebruikt = weg
            if (resultCode == RESULT_OK && kluis != null && nogOpen()) {
                h.removeCallbacks(slot);
                if (inhoud != null) inhoud.setVisibility(View.VISIBLE);
                wacht();
                naBron();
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
            return;
        }
        if (requestCode != CONFIRM) return;
        if (resultCode != RESULT_OK || !secure()) { finish(); return; }
        confirmed = true;
        WachtwoordKluis.geopend(true);
        geteld = true;
        wacht();
        laden();
    }

    /** Op slot na SESSION_MS niets doen. */
    private void wacht() {
        h.removeCallbacks(slot);
        h.postDelayed(slot, SESSION_MS);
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

    @Override protected void onStop() {
        super.onStop();
        if (!confirmed || vraagt) return;
        if (inBron && kluis != null && !isFinishing()) {
            // Een bronvenster van dit venster ligt erover: verborgen laten staan tot het terugkomt.
            verberg();
            if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
            h.removeCallbacks(slot);
            h.postDelayed(slot, BRON_MS);
            return;
        }
        if (bewerken && kluis != null && !isFinishing()) {
            // Half bewerkt: verbergen en even laten staan; terug = eerst opnieuw ontgrendelen.
            gepauzeerd = true;
            if (inhoud != null) inhoud.setVisibility(View.INVISIBLE);
            h.removeCallbacks(slot);
            h.postDelayed(slot, BEWERK_PAUZE_MS);
            return;
        }
        finish();
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (inBron) return; // de uitkomst van het bronvenster beslist (onActivityResult)
        opnieuwVragen();
    }

    /** Na een pauze: eerst opnieuw de schermvergrendeling. */
    private void opnieuwVragen() {
        if (!gepauzeerd || vraagt) return;
        if (kluis == null) { finish(); return; }
        h.removeCallbacks(slot); // de vraag zelf mag de tijd kosten die hij kost
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null || !km.isDeviceSecure() ? null
                : km.createConfirmDeviceCredentialIntent(tr("Wachtwoorden", "Passwords"), tr("Ontgrendel je telefoon om verder te gaan", "Unlock your phone to continue"));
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

    private void dicht() {
        h.removeCallbacksAndMessages(null);
        verberg();
        kluis = null;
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

    private boolean nogOpen() { return confirmed && kluis != null && !isFinishing() && !isDestroyed() && secure(); }

    // ---------- opbouw ----------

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

    private WachtwoordLijst.Stijl stijl() { return new WachtwoordLijst.Stijl(ink, muted, card, primary, onPrimary, en); }

    private LinearLayout shell() {
        palette();
        verberg();
        h.removeCallbacksAndMessages(TIK);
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
        inhoud = root;
        bewerken = false;
        return root;
    }

    /** Een scherm dat kan scrollen. */
    private LinearLayout pagina() {
        LinearLayout root = shell();
        ScrollView scroll = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(p);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        return p;
    }

    private TextView label(LinearLayout p, String t, int sp, int kleur) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(kleur);
        v.setPadding(0, dp(5), 0, dp(5));
        p.addView(v);
        return v;
    }

    private TextView kop(LinearLayout p, String t) {
        TextView v = label(p, t, 18, ink);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(16), 0, dp(4));
        v.setAccessibilityHeading(true);
        return v;
    }

    private GradientDrawable vlak(int kleur) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(8)); d.setColor(kleur);
        return d;
    }

    private Button knop(String t, boolean hoofd, Runnable klik) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(hoofd ? onPrimary : ink); b.setMinHeight(dp(48));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x267F7F7F), vlak(hoofd ? primary : card), vlak(0xFFFFFFFF)));
        b.setOnClickListener(v -> klik.run());
        return b;
    }

    private Button actie(LinearLayout p, String t, boolean hoofd, Runnable klik) {
        Button b = knop(t, hoofd, klik);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        p.addView(b, lp);
        return b;
    }

    /** Twee knoppen naast elkaar. */
    private void rij(LinearLayout p, Button a, Button b) {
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
    private EditText invoer(LinearLayout p, String omschrijving, String waarde, int soort, boolean geheim, int max) {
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

    private EditText wachtwoordVeld(LinearLayout p, String omschrijving) {
        return invoer(p, omschrijving, "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, 2048);
    }

    private static char[] neem(EditText e) {
        if (e == null) return null;
        char[] c = new char[e.length()];
        TextUtils.getChars(e.getText(), 0, c.length, c, 0);
        e.getText().clear();
        return c;
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    private void verberg() {
        if (getoond == null) return;
        h.removeCallbacksAndMessages(getoond);
        getoond.setText("••••••••");
        getoond = null;
    }

    private String bronNaam(String b) { return WachtwoordKluis.KEEPASS.equals(b) ? "KeePass" : "Bitwarden"; }

    // ---------- laden en bewaren ----------

    private void laden() {
        LinearLayout p = pagina();
        label(p, tr("Wachtwoorden", "Passwords"), 28, ink);
        label(p, tr("Je wachtwoorden worden geopend…", "Opening your passwords…"), 15, muted);
        terug = null;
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
                        melding = tr("Bitwarden werkt niet meer vanzelf bij: vul je hoofdwachtwoord opnieuw in bij Importeren.",
                                "Bitwarden no longer updates by itself: enter your master password again under Import.");
                    } else {
                        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.BITWARDEN, WachtwoordKluis.uitBitwarden(regels),
                                WachtwoordKluis.bitwardenIds(kopie), System.currentTimeMillis());
                        if (u.nieuw + u.bijgewerkt + u.conflict + u.weg + u.losgemaakt > 0) {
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
            App.log(app, "WACHTWOORDEN", "geopend: " + k.items.size() + " items");
            final String m = melding;
            h.post(() -> {
                if (isFinishing() || isDestroyed() || !confirmed) return;
                if (!secure()) { finish(); return; }
                kluis = k;
                lijst(m);
            });
        }), "wachtwoorden-open").start();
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
    private void opslaan() {
        kluis.sorteer();
        final String json = kluis.json();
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
            try { WachtwoordKluis.schrijf(app, json, nr); }
            catch (Exception e) {
                App.log(app, "WACHTWOORDEN", "bewaren: niet gelukt (" + e.getClass().getSimpleName() + ")");
                h.post(() -> { if (!isFinishing()) toast(tr("Bewaren is niet gelukt.", "Saving failed.")); });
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
        return bronNaam(bron) + ": " + (d.isEmpty() ? tr("niets veranderd", "nothing changed") : TextUtils.join(", ", d)) + ".";
    }

    // ---------- lijst ----------

    private void lijst(String melding) {
        if (!nogOpen()) { finish(); return; }
        terug = null;
        LinearLayout root = shell();
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.addView(p, new LinearLayout.LayoutParams(-1, -1));
        label(p, tr("Wachtwoorden", "Passwords"), 28, ink);
        actie(p, tr("Nieuw item", "New item"), true, () -> bewerk(null));
        rij(p, knop(tr("Importeren", "Import"), false, this::bronnen), knop(tr("Vergrendelen", "Lock"), false, this::finish));
        if (melding != null && !melding.isEmpty()) {
            TextView m = label(p, melding, 14, ink);
            m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        int verschil = kluis.conflicten();
        if (verschil == 0) alleenVerschil = false;
        if (verschil > 0) actie(p, alleenVerschil ? tr("Alle items tonen", "Show all items")
                : verschil == 1 ? tr("1 item verschilt met KeePass of Bitwarden", "1 item differs from KeePass or Bitwarden")
                : verschil + tr(" items verschillen met KeePass of Bitwarden", " items differ from KeePass or Bitwarden"), false, () -> {
                    alleenVerschil = !alleenVerschil; lijstPositie = 0; lijst("");
                });
        EditText veld = new EditText(this);
        veld.setHint(tr("Zoeken", "Search"));
        veld.setContentDescription(tr("Zoeken in titel, gebruikersnaam en website", "Search title, username and website"));
        veld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        veld.setImeOptions(PRIVE_IME | EditorInfo.IME_ACTION_SEARCH);
        veld.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        veld.setSaveEnabled(false);
        veld.setTextColor(ink);
        veld.setMinHeight(dp(48));
        veld.setText(zoek);
        p.addView(veld, new LinearLayout.LayoutParams(-1, -2));
        TextView telling = label(p, "", 14, muted);
        telling.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ListView lijst = new ListView(this);
        WachtwoordLijst.Titels adapter = new WachtwoordLijst.Titels(this, new ArrayList<>(), ink);
        lijst.setAdapter(adapter);
        final List<WachtwoordKluis.Item> zichtbaar = new ArrayList<>();
        lijst.setOnItemClickListener((parent, view, pos, id) -> {
            lijstPositie = lijst.getFirstVisiblePosition();
            if (pos >= 0 && pos < zichtbaar.size()) detail(zichtbaar.get(pos).id);
        });
        p.addView(lijst, new LinearLayout.LayoutParams(-1, 0, 1));
        Runnable vul = () -> {
            if (kluis == null) return;
            zichtbaar.clear();
            for (WachtwoordKluis.Item i : kluis.items)
                if ((!alleenVerschil || i.conflict != null) && WachtwoordKluis.past(i, zoek)) zichtbaar.add(i);
            List<String> rijen = new ArrayList<>();
            for (WachtwoordKluis.Item i : zichtbaar) {
                String t = WachtwoordLijst.kort(i.titel, 160);
                if (t.isEmpty()) t = tr("Zonder titel", "Untitled");
                List<String> onder = new ArrayList<>();
                if (!i.gebruiker.isEmpty()) onder.add(WachtwoordLijst.kort(i.gebruiker, 160));
                else if (WachtwoordKluis.NOTITIE.equals(i.soort)) onder.add(tr("Notitie", "Note"));
                if (!i.totp.isEmpty()) onder.add("2FA");
                if (!i.bron.isEmpty()) onder.add(bronNaam(i.bron));
                if (i.conflict != null) onder.add(tr("verschil", "difference"));
                rijen.add(onder.isEmpty() ? t : t + "\n" + TextUtils.join(" · ", onder));
            }
            adapter.clear(); adapter.addAll(rijen);
            int n = kluis.items.size();
            telling.setText(n == 0 ? tr("Nog niets. Kies Nieuw item, of haal je wachtwoorden binnen bij Importeren.",
                    "Nothing yet. Choose New item, or bring in your passwords under Import.")
                    : zoek.trim().isEmpty() && !alleenVerschil ? (n == 1 ? tr("1 item", "1 item") : n + tr(" items", " items"))
                    : zichtbaar.size() + tr(" gevonden", " found"));
        };
        veld.addTextChangedListener(new Zoeker(this, vul));
        vul.run();
        lijst.setSelection(Math.min(lijstPositie, Math.max(0, zichtbaar.size() - 1)));
    }

    static final class Zoeker implements TextWatcher {
        private final WachtwoordenActivity a;
        private final Runnable vul;
        Zoeker(WachtwoordenActivity a, Runnable vul) { this.a = a; this.vul = vul; }
        @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
        @Override public void afterTextChanged(Editable e) { a.zoek = e.toString(); vul.run(); }
    }

    // ---------- één item ----------

    private void detail(String id) {
        if (!nogOpen()) { finish(); return; }
        WachtwoordKluis.Item i = kluis.zoek(id);
        if (i == null) { lijst(""); return; }
        LinearLayout p = pagina();
        terug = () -> lijst("");
        label(p, i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160), 26, ink);
        actie(p, tr("Terug naar de lijst", "Back to the list"), false, () -> lijst(""));
        String herkomst = i.bron.isEmpty() ? (WachtwoordKluis.NOTITIE.equals(i.soort) ? tr("Notitie", "Note") : "")
                : tr("Uit ", "From ") + bronNaam(i.bron) + (i.eigen ? tr(", zelf aangepast", ", edited here") : "");
        if (!herkomst.isEmpty()) label(p, herkomst, 14, muted);
        if (i.conflict != null) verschil(p, i);
        if (!i.gebruiker.isEmpty()) {
            label(p, tr("Gebruikersnaam", "Username"), 14, muted);
            label(p, WachtwoordLijst.kort(i.gebruiker, 1024), 16, ink);
            actie(p, tr("Gebruikersnaam kopiëren", "Copy username"), false, () -> WachtwoordLijst.kopieer(this, stijl(), i.gebruiker, false));
        }
        if (!i.wachtwoord.isEmpty()) {
            label(p, tr("Wachtwoord", "Password"), 14, muted);
            TextView geheim = label(p, "••••••••", 16, ink);
            if (Build.VERSION.SDK_INT >= 34) geheim.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
            actie(p, tr("Wachtwoord kopiëren", "Copy password"), true, () -> WachtwoordLijst.kopieer(this, stijl(), i.wachtwoord, true));
            actie(p, tr("Toon wachtwoord 15 seconden", "Show password for 15 seconds"), false, () -> {
                verberg();
                getoond = geheim;
                geheim.setText(WachtwoordLijst.kort(i.wachtwoord, 4096));
                h.postAtTime(this::verberg, geheim, SystemClock.uptimeMillis() + WachtwoordLijst.TOON_MS);
            });
        }
        if (!i.totp.isEmpty()) code(p, i.totp);
        for (String w : i.websites) {
            label(p, tr("Website", "Website"), 14, muted);
            label(p, WachtwoordLijst.kort(w, 1024), 16, ink);
            Uri u = WachtwoordLijst.webadres(w);
            if (u != null) actie(p, tr("Website openen", "Open website"), false, () -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (Exception e) { toast(tr("Geen app om dit te openen.", "No app to open this.")); }
            });
        }
        if (!i.notitie.isEmpty()) {
            label(p, tr("Notitie", "Note"), 14, muted);
            TextView n = label(p, WachtwoordLijst.kort(i.notitie, WachtwoordKluis.MAX_NOTITIE), 16, ink);
            n.setTextIsSelectable(false);
        }
        rij(p, knop(tr("Bewerken", "Edit"), false, () -> bewerk(i.id)), knop(tr("Verwijderen", "Delete"), false, () -> verwijder(i.id)));
    }

    /** De 2FA-code van nu, elke seconde bijgewerkt zolang dit scherm open is. */
    private void code(LinearLayout p, String totp) {
        label(p, tr("2FA-code", "2FA code"), 14, muted);
        Totp.Sleutel k = Totp.lees(totp);
        if (k == null) { label(p, tr("Deze 2FA-sleutel kan Tools niet lezen.", "Tools cannot read this 2FA key."), 15, ink); return; }
        TextView c = label(p, "", 30, ink);
        c.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 34) c.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        TextView rest = label(p, "", 14, muted);
        new Tikker(this, k, c, rest).run();
        actie(p, tr("Code kopiëren", "Copy code"), false, () -> WachtwoordLijst.kopieer(this, stijl(), Totp.code(k, System.currentTimeMillis()), true));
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
            if (kluis.neemOver(i.id, System.currentTimeMillis())) opslaan();
            detail(i.id);
        }), knop(tr("Mijn versie houden", "Keep my version"), false, () -> {
            if (kluis.houdEigen(i.id)) opslaan();
            detail(i.id);
        }));
    }

    private void verwijder(String id) {
        WachtwoordKluis.Item i = kluis == null ? null : kluis.zoek(id);
        if (i == null) return;
        String vraag = i.bron.isEmpty() ? tr("Dit kun je niet ongedaan maken.", "This cannot be undone.")
                : tr("Het komt niet terug als je bijwerkt uit ", "It will not come back when you update from ") + bronNaam(i.bron)
                + tr(". In ", ". In ") + bronNaam(i.bron) + tr(" zelf blijft het staan.", " itself it stays.");
        new AlertDialog.Builder(this)
                .setTitle(tr("Verwijderen?", "Delete?"))
                .setMessage(vraag)
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Verwijderen", "Delete"), (d, w) -> {
                    if (!nogOpen()) { finish(); return; }
                    if (kluis.verwijder(id)) opslaan();
                    lijst(tr("Verwijderd.", "Deleted."));
                }).show();
    }

    // ---------- bewerken ----------

    private void bewerk(String id) {
        if (!nogOpen()) { finish(); return; }
        if (busy) { toast(tr("Even wachten: het bijwerken is nog bezig.", "Please wait: the update is still running.")); return; }
        final WachtwoordKluis.Item oud = id == null ? null : kluis.zoek(id);
        if (id != null && oud == null) { lijst(""); return; }
        final WachtwoordKluis.Item begin = oud == null ? new WachtwoordKluis.Item() : oud.kopie();
        LinearLayout p = pagina();
        bewerken = true;
        label(p, oud == null ? tr("Nieuw item", "New item") : tr("Bewerken", "Edit"), 26, ink);
        RadioGroup soort = new RadioGroup(this);
        soort.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton login = new RadioButton(this), notitie = new RadioButton(this);
        login.setText(tr("Login", "Login")); notitie.setText(tr("Notitie", "Note"));
        for (RadioButton r : new RadioButton[]{login, notitie}) { r.setTextColor(ink); r.setMinHeight(dp(48)); r.setId(View.generateViewId()); soort.addView(r); }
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
        CheckBox tekens = new CheckBox(this);
        tekens.setText(tr("Met leestekens (!#$…)", "With symbols (!#$…)"));
        tekens.setTextColor(ink); tekens.setMinHeight(dp(48)); tekens.setChecked(true);
        Button lengteKnop = knop("", false, null);
        Runnable lengteTekst = () -> lengteKnop.setText(tr("Lengte: ", "Length: ") + lengte);
        lengteTekst.run();
        lengteKnop.setOnClickListener(v -> {
            int n = 0;
            while (n < LENGTES.length && LENGTES[n] != lengte) n++;
            lengte = LENGTES[(n + 1) % LENGTES.length];
            lengteTekst.run();
        });
        Button maak = knop(tr("Sterk wachtwoord maken", "Generate strong password"), false, () -> {
            wachtwoord.setText(WachtwoordKluis.genereer(lengte, true, tekens.isChecked(), new SecureRandom()));
            wachtwoord.announceForAccessibility(tr("Nieuw wachtwoord ingevuld", "New password filled in"));
            Toast.makeText(this, tr("Nieuw wachtwoord ingevuld. Tik op het oogje om het te zien.", "New password filled in. Tap the eye to see it."), Toast.LENGTH_SHORT).show();
        });
        rij(loginBlok, maak, lengteKnop);
        loginBlok.addView(tekens);
        EditText sites = invoer(loginBlok, tr("Websites (één per regel)", "Websites (one per line)"), TextUtils.join("\n", begin.websites),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, 8192);
        EditText totp = invoer(loginBlok, tr("2FA-sleutel (otpauth-adres of geheime sleutel, leeg = geen)", "2FA key (otpauth address or secret key, empty = none)"),
                begin.totp, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, Totp.MAX_TEKST);
        EditText notitieVeld = invoer(p, tr("Notitie", "Note"), begin.notitie,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, false, WachtwoordKluis.MAX_NOTITIE);
        notitieVeld.setMinLines(3);
        notitieVeld.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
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
            n.notitie = notitieVeld.getText().toString();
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
        terug = () -> {
            lees.run();
            if (WachtwoordKluis.gelijk(nu[0], basis)) { naarVorige.run(); return; }
            new AlertDialog.Builder(this).setMessage(tr("Je wijzigingen weggooien?", "Discard your changes?"))
                    .setNegativeButton(tr("Verder bewerken", "Keep editing"), null)
                    .setPositiveButton(tr("Weggooien", "Discard"), (d, x) -> naarVorige.run()).show();
        };
        actie(p, tr("Bewaren", "Save"), true, () -> {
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
        });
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
            actie(p, tr("Bijwerken uit KeePass", "Update from KeePass"), false, () -> keepass(pw, ms != null && ms.isChecked(), m));
            actie(p, tr("Ander KeePass-bestand kiezen", "Choose another KeePass file"), false, () -> naarBron(WachtwoordKluis.KEEPASS));
            label(p, tr("Kies je een ander bestand, werk daarna hier bij. Dan verdwijnen de KeePass-items die je hier niet aanpaste en niet in dat bestand staan.",
                    "If you choose another file, update here afterwards. KeePass items you did not edit here and that are not in that file then disappear."), 13, muted);
        } else {
            label(p, tr("Kies je KeePass-bestand (.kdbx of .kdb). Tools bewaart een kopie op deze telefoon; daarna werk je hier bij met je hoofdwachtwoord.",
                    "Choose your KeePass file (.kdbx or .kdb). Tools keeps a copy on this phone; then you update here with your master password."), 14, muted);
            actie(p, tr("KeePass-bestand kiezen", "Choose KeePass file"), false, () -> naarBron(WachtwoordKluis.KEEPASS));
        }

        kop(p, "Bitwarden");
        if (!heeftBitwarden()) {
            label(p, tr("Koppel Bitwarden Cloud met de API-sleutel van je account. Tools haalt je kluis versleuteld op; er gaat niets terug naar Bitwarden.",
                    "Connect Bitwarden Cloud with your account's API key. Tools fetches your vault encrypted; nothing goes back to Bitwarden."), 14, muted);
            actie(p, tr("Bitwarden Cloud koppelen", "Connect Bitwarden Cloud"), false, () -> naarBron(WachtwoordKluis.BITWARDEN));
        } else if (BitwardenLocal.heeftSleutel(this)) {
            label(p, tr("Werkt vanzelf bij: elke keer dat Tools je Bitwarden-kluis ophaalt (vanzelf elk uur, of met Synchroniseren) en als je hier opent.",
                    "Updates by itself: every time Tools fetches your Bitwarden vault (every hour, or with Sync) and when you open this."), 14, muted);
            actie(p, tr("Nu bijwerken uit Bitwarden", "Update from Bitwarden now"), false, () -> bitwarden(null, false, m));
            actie(p, tr("Niet meer vanzelf bijwerken", "Stop updating by itself"), false, () -> {
                BitwardenLocal.vergeetSleutel(getApplicationContext());
                App.log(getApplicationContext(), "WACHTWOORDEN", "bitwarden vanzelf: uitgezet");
                bronnen(tr("Bitwarden werkt niet meer vanzelf bij. Wat er al staat, blijft.", "Bitwarden no longer updates by itself. What is already here stays."));
            });
        } else {
            EditText pw = wachtwoordVeld(p, tr("Hoofdwachtwoord van Bitwarden", "Bitwarden master password"));
            CheckBox vanzelf = new CheckBox(this);
            vanzelf.setText(tr("Daarna vanzelf bijwerken (Tools bewaart de sleutel van je Bitwarden-kluis op deze telefoon, versleuteld met de sleutel van deze telefoon; je hoofdwachtwoord bewaart Tools niet)",
                    "Update by itself afterwards (Tools keeps your Bitwarden vault key on this phone, encrypted with this phone's key; Tools does not keep your master password)"));
            vanzelf.setTextColor(ink); vanzelf.setChecked(true); vanzelf.setMinHeight(dp(48));
            p.addView(vanzelf);
            actie(p, tr("Bijwerken uit Bitwarden", "Update from Bitwarden"), false, () -> bitwarden(pw, vanzelf.isChecked(), m));
        }
        if (heeftBitwarden()) actie(p, tr("Bitwarden Cloud: koppeling en synchroniseren", "Bitwarden Cloud: connection and sync"), false,
                () -> naarBron(WachtwoordKluis.BITWARDEN));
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

    /** Terug uit een bronvenster: de nieuwe stand tonen, en Bitwarden meteen samenvoegen als dat vanzelf mag. */
    private void naBron() {
        boolean nieuwKp = WachtwoordKluis.KEEPASS.equals(bronSoort) && kpBestand().isFile() && kpBestand().lastModified() != kpVoor;
        bronnen(nieuwKp ? tr("Je KeePass-bestand staat klaar. Vul je hoofdwachtwoord in en kies Bijwerken uit KeePass.",
                "Your KeePass file is ready. Enter your master password and choose Update from KeePass.") : "");
        if (WachtwoordKluis.BITWARDEN.equals(bronSoort) && heeftBitwarden() && BitwardenLocal.heeftSleutel(this) && bronM != null)
            bitwarden(null, false, bronM);
    }

    private boolean bezig(TextView m) {
        if (busy) return true;
        if (!nogOpen()) { finish(); return true; }
        busy = true;
        m.setText(tr("Bezig… Dit kan even duren.", "Working… This can take a while."));
        return false;
    }

    /** Ontgrendelt de KeePass-kopie op een eigen draad en voegt hem samen. */
    private void keepass(EditText veld, boolean metSleutel, TextView m) {
        if (bezig(m)) return;
        final Uri sleutel = metSleutel ? kpSleutel() : null;
        final char[] pw = neem(veld);
        if (pw.length == 0 && sleutel == null) { busy = false; m.setText(tr("Vul het hoofdwachtwoord in.", "Enter the master password.")); return; }
        final Context app = getApplicationContext();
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
                WachtwoordKluis.Uitkomst u = kluis.samenvoegen(WachtwoordKluis.KEEPASS, lijst, System.currentTimeMillis());
                App.log(app, "WACHTWOORDEN", "keepass: " + u.tekst());
                opslaan();
                if (bewerken) toast(uitkomst(WachtwoordKluis.KEEPASS, u));
                else lijst(uitkomst(WachtwoordKluis.KEEPASS, u));
            });
        }), "wachtwoorden-keepass").start();
    }

    /** Bitwarden-kopie in de kluis: met het hoofdwachtwoord (en eventueel de sleutel onthouden), of met de bewaarde sleutel. */
    private void bitwarden(EditText veld, boolean onthoud, TextView m) {
        if (bezig(m)) return;
        final char[] pw = veld == null ? null : neem(veld);
        if (pw != null && pw.length == 0) { busy = false; m.setText(tr("Vul het hoofdwachtwoord in.", "Enter the master password.")); return; }
        final Context app = getApplicationContext();
        new Thread(App.veilig(() -> {
            String reden = null;
            List<BitwardenKluis.Regel> regels = null;
            java.util.Set<String> ids = null;
            byte[] gebruiker = null;
            try {
                JSONObject kopie = BitwardenLocal.kopie(app);
                if (kopie == null) reden = "geen";
                else {
                    gebruiker = pw != null ? BitwardenKluis.gebruikerssleutel(kopie.optJSONObject("unlock"), pw) : BitwardenLocal.sleutel(app);
                    if (gebruiker == null) reden = "sleutel";
                    else {
                        int[] over = new int[1];
                        regels = BitwardenKluis.regels(kopie, gebruiker, over);
                        if (regels.isEmpty() && over[0] > 0 && !BitwardenKluis.sleutelPast(kopie, gebruiker)) {
                            reden = pw != null ? "wachtwoord" : "sleutel";
                            if (pw == null) BitwardenLocal.vergeetSleutel(app);
                        } else {
                            ids = WachtwoordKluis.bitwardenIds(kopie);
                            if (pw != null && onthoud) BitwardenLocal.bewaarSleutel(app, gebruiker);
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
            final java.util.Set<String> aanwezig = ids;
            h.post(() -> {
                busy = false;
                if (!nogOpen()) { finish(); return; }
                if (r != null && bewerken) { toast(tr("Bitwarden kon niet worden bijgewerkt.", "Bitwarden could not be updated.")); return; }
                if (r != null) {
                    bronnen("geen".equals(r) ? tr("Haal je kluis eerst op bij Bitwarden Cloud.", "Fetch your vault first under Bitwarden Cloud.")
                            : "wachtwoord".equals(r) ? tr("Dit hoofdwachtwoord klopt niet.", "This master password is wrong.")
                            : "sleutel".equals(r) ? tr("Vul je hoofdwachtwoord van Bitwarden opnieuw in.", "Enter your Bitwarden master password again.")
                            : tr("Bitwarden kon niet worden geopend.", "Bitwarden could not be opened."));
                    return;
                }
                WachtwoordKluis.Uitkomst u = kluis.samenvoegen(WachtwoordKluis.BITWARDEN, WachtwoordKluis.uitBitwarden(rg), aanwezig, System.currentTimeMillis());
                App.log(app, "WACHTWOORDEN", "bitwarden: " + u.tekst() + (pw != null && onthoud ? ", vanzelf aan" : ""));
                opslaan();
                if (bewerken) toast(uitkomst(WachtwoordKluis.BITWARDEN, u));
                else lijst(uitkomst(WachtwoordKluis.BITWARDEN, u));
            });
        }), "wachtwoorden-bitwarden").start();
    }
}
