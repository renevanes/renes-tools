package nl.rene.tools;

import nl.rene.kern.Regio;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;

/** Persoonlijke API-sleutel komt alleen op dit native scherm, nooit in de WebView. */
public final class BitwardenTestActivity extends Activity {
    private static final int CONFIRM = 137;
    private LinearLayout panel, content;
    private int bg, card, ink, muted, line, primary, onPrimary, tonal;
    private TextView message;
    private EditText secret, password;
    private WachtwoordLijst lijst;
    private static final long SESSION_MS = 5 * 60_000;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean en, confirmed, working;
    /** Geopend vanuit de wachtwoordmanager: zegt bij sluiten of Rene gewoon terugging (dan daar niet opnieuw ontgrendelen). */
    private boolean terugOk;
    private final java.util.List<View> controls = new java.util.ArrayList<>();

    private String tr(String nl, String engels) { return en ? engels : nl; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        // Vanuit de wachtwoordmanager (die net ontgrendelde): niet nog een keer de schermvergrendeling.
        if (WachtwoordVrijgave.neem(getIntent().getStringExtra("pas"), SystemClock.elapsedRealtime()) && km != null && km.isDeviceSecure() && !km.isDeviceLocked()) {
            terugOk = true;
            confirmed = true;
            draw("");
            return;
        }
        Intent confirm = km == null ? null : km.createConfirmDeviceCredentialIntent("Bitwarden", tr("Ontgrendel je telefoon voor Bitwarden", "Unlock your phone for Bitwarden"));
        if (confirm == null) {
            BitwardenSyncJob.schedule(this, false);
            new AlertDialog.Builder(this).setTitle("Bitwarden")
                    .setMessage(tr("Stel eerst een schermvergrendeling in. Je kunt wel de bestaande koppeling en lokale kopie wissen.",
                                   "Set up a screen lock first. You can still clear an existing connection and local copy."))
                    .setPositiveButton("OK", (d, w) -> finish())
                    .setNeutralButton(tr("Lokaal wissen", "Clear local data"), (d, w) -> new AlertDialog.Builder(this)
                            .setTitle(tr("Bitwarden op dit toestel wissen?", "Clear Bitwarden on this device?"))
                            .setNegativeButton(tr("Annuleren", "Cancel"), (d2, w2) -> finish())
                            .setPositiveButton(tr("Wissen", "Clear"), (d2, w2) -> {
                                try { BitwardenLocal.unlink(this); finish(); }
                                catch (Exception e) {
                                    new AlertDialog.Builder(this).setMessage(tr("Wissen niet gelukt.", "Could not clear the data."))
                                            .setPositiveButton("OK", (d3, w3) -> finish()).show();
                                }
                            }).setOnCancelListener(d2 -> finish()).show())
                    .setOnCancelListener(d -> finish()).show();
        } else startActivityForResult(confirm, CONFIRM);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode != CONFIRM) return;
        if (resultCode != RESULT_OK) { finish(); return; }
        confirmed = true;
        draw("");
    }

    @Override protected void onStop() {
        super.onStop();
        // Bevestig opnieuw als je dit scherm verlaat. De Android-taak mag apart doorlopen.
        if (confirmed) {
            if (!isFinishing()) terugOk = false; // weggegaan, niet teruggegaan
            if (secret != null) secret.getText().clear();
            if (password != null) password.getText().clear();
            if (lijst != null) { lijst.wis(); lijst = null; }
            finish();
        }
    }

    @Override public void finish() {
        setResult(terugOk ? RESULT_OK : RESULT_CANCELED);
        if (!terugOk) WachtwoordVrijgave.verlaten(); // de manager sluit meteen, niet pas als Rene terugkomt
        super.finish();
    }

    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        if (stroke != 0) result.setStroke(dp(1), stroke);
        return result;
    }

    private void palette() {
        boolean dark = Thema.dark(this);
        bg = dark ? (Thema.amoled(this) ? Color.BLACK : Thema.BG_DARK) : Thema.BG_LIGHT;
        card = dark ? 0xFF192024 : Color.WHITE;
        ink = dark ? 0xFFE7ECEF : 0xFF1C2428;
        muted = dark ? 0xFFB1BCC3 : 0xFF576169;
        line = dark ? 0xFF74828C : 0xFF7B858C;
        primary = dark ? 0xFF8CD6C3 : 0xFF185D52;
        onPrimary = dark ? 0xFF073C31 : Color.WHITE;
        tonal = dark ? 0xFF213D37 : 0xFFE8F1EE;
    }

    private void card(String title) {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(16));
        panel.setBackground(shape(card, 12, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        content.addView(panel, lp);
        label(title, true);
    }

    private TextView label(String s, boolean heading) {
        TextView text = new TextView(this);
        text.setText(s);
        text.setTextColor(heading ? primary : muted);
        text.setTextSize(heading ? 15 : 14);
        text.setPadding(0, dp(5), 0, dp(5));
        if (heading) {
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            if (Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
        }
        panel.addView(text);
        return text;
    }

    private EditText input(String description, int inputType) {
        TextView label = label(description, false);
        label.setTextColor(ink);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        field.setInputType(inputType);
        field.setSaveEnabled(false);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setTextColor(ink);
        field.setTextSize(16);
        field.setMinHeight(dp(48));
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_focused}, shape(card, 8, primary));
        outline.addState(new int[0], shape(card, 8, line));
        field.setBackground(outline);
        // Een geheim veld krijgt een oogje om het te tonen (wens van Rene, 14-12-2026).
        if ((inputType & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_PASSWORD)
            panel.addView(WachtwoordLijst.metOogje(this, field, ink, en), new LinearLayout.LayoutParams(-1, -2));
        else panel.addView(field, new LinearLayout.LayoutParams(-1, -2));
        controls.add(field);
        return field;
    }

    private Button styledButton(String text, int surface, int foreground, Runnable click) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                                         new int[]{muted, foreground}));
        b.setTextSize(14);
        b.setMinHeight(dp(48));
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setBackgroundTintList(null);
        b.setStateListAnimator(null);
        StateListDrawable fill = new StateListDrawable();
        fill.addState(new int[]{-android.R.attr.state_enabled}, shape(card, 8, line));
        fill.addState(new int[]{android.R.attr.state_focused}, shape(surface, 8, line));
        fill.addState(new int[0], shape(surface, 8, 0));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x267F7F7F), fill, shape(Color.WHITE, 8, 0)));
        if (click != null) b.setOnClickListener(v -> click.run());
        return b;
    }

    private Button button(String text, boolean main, Runnable click) {
        Button b = styledButton(text, main ? primary : tonal, main ? onPrimary : ink, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        panel.addView(b, lp);
        controls.add(b);
        return b;
    }

    private void help() {
        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setVisibility(View.GONE);
        String show = tr("Waar vind ik deze gegevens?", "Where do I find these details?");
        String hide = tr("Instructies verbergen", "Hide instructions");
        Button toggle = styledButton(show, tonal, ink, null);
        toggle.setOnClickListener(v -> {
            boolean open = steps.getVisibility() != View.VISIBLE;
            steps.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? hide : show);
        });
        controls.add(toggle);
        panel.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout current = panel;
        panel = steps;
        label(tr("1. Open je kluis in de browser", "1. Open your vault in a browser"), true);
        label(tr("Gebruik vault.bitwarden.eu (EU) of vault.bitwarden.com (VS). Kies in Tools dezelfde regio.",
                 "Use vault.bitwarden.eu (EU) or vault.bitwarden.com (US). Choose the same region in Tools."), false);
        label(tr("2. Vind je persoonlijke API-sleutel", "2. Find your personal API key"), true);
        label(tr("In de webkluis: Instellingen → Beveiliging → Sleutels → API-sleutel bekijken (Settings → Security → Keys → View API key). Bevestig in Bitwarden. Vul client_id (begint met user.) en client_secret hieronder in. Deel de sleutel niet via chat of screenshots.",
                 "In the web vault: Settings → Security → Keys → View API key. Confirm in Bitwarden. Enter client_id (starts with user.) and client_secret below. Don’t share the key in chat or screenshots."), false);
        label(tr("3. Open de kluis in Tools", "3. Open the vault in Tools"), true);
        label(tr("Na het koppelen opent je hoofdwachtwoord de kluis in Tools: zoeken, bekijken en kopiëren. Er gaat niets terug naar Bitwarden.",
                 "After connecting, your master password opens the vault in Tools: search, view and copy. Nothing is sent back to Bitwarden."), false);
        label(tr("Houd de webkluis op een tweede vertrouwd scherm open of gebruik gesplitst scherm als je telefoon dat ondersteunt. Als je dit beveiligde scherm helemaal verlaat, moet je de niet-opgeslagen gegevens opnieuw invoeren.",
                 "Keep the web vault open on a second trusted screen or use split screen if your phone supports it. If you leave this protected screen, you’ll need to re-enter any unsaved details."), false);
        panel = current;
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (lijst != null) { lijst.wis(); lijst = null; }
        super.onDestroy();
    }

    private void draw(String note) {
        controls.clear();
        secret = null;
        password = null;
        palette();
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackgroundColor(bg);
        ScrollView root = new ScrollView(this);
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets edges = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return android.view.WindowInsets.CONSUMED;
            }
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        getWindow().getDecorView(); // eerst het venster maken: anders gaf getInsetsController() op sommige telefoons een NullPointerException
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                     | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(Thema.dark(this) ? 0 : mask, mask);
        } else {
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(bg);
            getWindow().getDecorView().setSystemUiVisibility(Thema.dark(this) ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
        Button back = styledButton("‹", Color.TRANSPARENT, ink, this::finish);
        back.setTextSize(30);
        back.setMinimumWidth(dp(48));
        back.setMinWidth(dp(48));
        back.setContentDescription(tr("Terug", "Back"));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        backLp.gravity = Gravity.START;
        frame.addView(back, backLp);
        frame.addView(root, new LinearLayout.LayoutParams(-1, 0, 1));
        root.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), 0, dp(16), dp(24));
        content.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 26) content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.addView(content, new ScrollView.LayoutParams(-1, -2));
        setContentView(frame);
        content.requestFocus();
        frame.requestApplyInsets();

        panel = content;
        TextView title = label("Bitwarden Cloud", true);
        title.setTextSize(32);
        title.setTextColor(ink);
        title.setTypeface(Typeface.DEFAULT);
        label(tr("Versleutelde kopie · alleen lezen", "Encrypted copy · read-only"), false)
                .setPadding(0, dp(2), 0, dp(12));
        panel = content;
        message = label(note, false);
        message.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        JSONObject status;
        try { status = BitwardenLocal.status(this); }
        catch (Exception e) {
            setMessage(tr("De lokale koppeling is niet leesbaar. Ontkoppel om opnieuw te beginnen.", "The local connection cannot be read. Disconnect to start over."));
            button(tr("Ontkoppelen", "Disconnect"), false, this::askUnlink);
            return;
        }
        if (status.optBoolean("linked")) {
            int found = status.optInt("count"), skipped = status.optInt("skipped");
            long updated = status.optLong("updated");
            card(tr("Gekoppeld", "Connected") + " · " + status.optString("cloud"));
            if (updated > 0) {
                label((found == 1 ? tr("1 item", "1 item") : found + tr(" items", " items"))
                        + tr(" in de versleutelde kopie", " in the encrypted copy"), false);
                label(tr("Laatst bijgewerkt: ", "Last updated: ") + Regio.fmt(this, "d-M-yyyy HH:mm", updated), false);
                if (skipped > 0) label(skipped + tr(" items in een onbekend formaat overgeslagen.", " items in an unknown format skipped."), false);
            } else label(tr("Nog geen kopie. Synchroniseer om je kluis op te halen.", "No copy yet. Sync to retrieve your vault."), false);
            String fout = status.optString("fout");
            if (!fout.isEmpty()) label(tr("Laatste poging niet gelukt: ", "Last attempt failed: ") + reden(fout), false);
            if (status.optBoolean("unlock")) {
                password = input(tr("Hoofdwachtwoord van Bitwarden", "Bitwarden master password"),
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                password.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});
                button(tr("Kluis openen", "Open vault"), true, this::unlock);
                label(tr("Tools bewaart je hoofdwachtwoord niet. De kluis is alleen open zolang je in dit scherm bent, hooguit 5 minuten.",
                         "Tools does not save your master password. The vault stays open only while you are on this screen, up to 5 minutes."), false);
            }
            button(tr("Nu synchroniseren", "Sync now"), !status.optBoolean("unlock"),
                    () -> run(() -> BitwardenLocal.sync(this, false, () -> true), tr("Bijgewerkt.", "Updated.")));
            card(tr("Achtergrondsync", "Background sync"));
            boolean auto = status.optBoolean("auto");
            if (auto && !BitwardenSyncJob.schedule(this, true)) setMessage(tr("De achtergrondtaak kon niet worden gepland.", "Could not schedule the background task."));
            int min = WachtwoordInstellingen.bwMin(this);
            String elke = min < 60 ? tr("elke ", "every ") + min + tr(" minuten", " minutes") : min == 60 ? tr("elk uur", "every hour")
                    : min < 1440 ? tr("elke ", "every ") + (min / 60) + tr(" uur", " hours") : tr("elke dag", "every day");
            label(auto ? tr("Staat aan: Tools haalt je kluis ongeveer ", "On: Tools retrieves your vault about ") + elke
                         + (WachtwoordInstellingen.bwWifi(this) ? tr(", alleen via wifi", ", Wi-Fi only") : "")
                         + tr(". Android bepaalt wanneer precies. Hoe vaak kies je in de wachtwoorden bij ⋯ → Instellingen.",
                              ". Android chooses the exact time. Choose how often in your passwords under ⋯ → Settings.")
                       : tr("Achtergrondsync staat uit.", "Background sync is off."), false);
            button(auto ? tr("Achtergrondsync uitzetten", "Turn off background sync") : tr("Achtergrondsync aanzetten", "Turn on background sync"), false, () ->
                run(() -> {
                    if (auto) { BitwardenLocal.setAuto(this, false); return BitwardenSyncJob.schedule(this, false); }
                    if (!BitwardenSyncJob.schedule(this, true)) return false;
                    try { if (BitwardenLocal.setAuto(this, true)) return true; }
                    catch (Exception e) { BitwardenSyncJob.schedule(this, false); throw e; }
                    BitwardenSyncJob.schedule(this, false);
                    return false;
                }, tr("Instelling is bewaard.", "Setting saved.")));
            card(tr("Koppeling beheren", "Manage connection"));
            button(tr("Ontkoppelen en lokale kopie wissen", "Disconnect and clear local copy"), false, this::askUnlink);
        } else {
            card(tr("Bitwarden koppelen", "Connect Bitwarden"));
            help();
            TextView regionLabel = label(tr("Regio van je kluis", "Vault region"), false);
            regionLabel.setTextColor(ink);
            Spinner regions = new Spinner(new android.view.ContextThemeWrapper(this, Thema.dark(this)
                    ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar));
            regions.setId(View.generateViewId());
            regionLabel.setLabelFor(regions.getId());
            regions.setMinimumHeight(dp(48));
            ArrayAdapter<String> adapter = new ArrayAdapter<>(regions.getContext(), android.R.layout.simple_spinner_item, new String[]{"EU · vault.bitwarden.eu", "VS / US · vault.bitwarden.com"});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            regions.setAdapter(adapter);
            panel.addView(regions);
            controls.add(regions);
            EditText client = input(tr("Client-ID (user.…)", "Client ID (user.…)"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            secret = input(tr("Persoonlijke API-sleutel (client_secret)", "Personal API key (client_secret)"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            label(tr("Met de API-sleutel haalt Tools je kluis op zoals Bitwarden hem bewaart: versleuteld. Tools bewaart de sleutel versleuteld; hij gaat alleen mee in de versleutelde back-up Alle appgegevens. Je hoofdwachtwoord vraagt Tools pas als je de kluis opent, en bewaart het nooit.",
                     "With the API key Tools retrieves your vault as Bitwarden stores it: encrypted. Tools keeps the key encrypted; it is included only in the encrypted All app data backup. Tools asks for your master password only when you open the vault, and never saves it."), false);
            button(tr("Koppel en haal de kluis op", "Connect and retrieve vault"), true, () -> {
                String id = client.getText().toString().trim(), key = secret.getText().toString().trim();
                BitwardenReplica.Cloud cloud = regions.getSelectedItemPosition() == 0 ? BitwardenReplica.Cloud.EU : BitwardenReplica.Cloud.VS;
                try { BitwardenReplica.identityForm(id, key, UUID.randomUUID()); }
                catch (Exception ignored) {
                    setMessage(tr("Controleer regio, client-ID en API-sleutel.", "Check the region, client ID and API key."));
                    return;
                }
                secret.getText().clear();
                run(() -> BitwardenLocal.link(this, cloud, id, key), tr("Je kluis is opgehaald. Open hem met je hoofdwachtwoord.", "Your vault was retrieved. Open it with your master password."));
            });
        }

    }

    /** Vaste reden (BitwardenReplica/BitwardenKluis) als zin. */
    private String reden(String r) {
        switch (r) {
            case "inloggen": return tr("Bitwarden weigert de API-sleutel. Ontkoppel en koppel opnieuw met een nieuwe sleutel.", "Bitwarden refuses the API key. Disconnect and connect again with a new key.");
            case "verbinding": return tr("geen verbinding met Bitwarden.", "no connection to Bitwarden.");
            case "te-vaak": return tr("Bitwarden vraagt even te wachten.", "Bitwarden asks you to wait a while.");
            case "server": return tr("Bitwarden gaf een fout.", "Bitwarden returned an error.");
            case "andere-kluis": return tr("deze sleutel hoort bij een ander account.", "this key belongs to another account.");
            case "geen-hoofdwachtwoord": return tr("dit account heeft geen hoofdwachtwoord (bijvoorbeeld inloggen via je werk); dat kan Tools niet openen.", "this account has no master password (for example work sign-in); Tools cannot open that.");
            case "te-groot": return tr("de kluis is te groot.", "the vault is too large.");
            case "versie": return tr("dit soort kluis kan Tools nog niet openen.", "Tools cannot open this kind of vault yet.");
            default: return tr("het antwoord van Bitwarden was niet te lezen.", "Bitwarden's reply could not be read.");
        }
    }

    private void unlock() {
        if (working || password == null) return;
        if (password.length() == 0) { setMessage(tr("Vul je hoofdwachtwoord in.", "Enter your master password.")); return; }
        char[] chars = new char[password.length()];
        android.text.TextUtils.getChars(password.getText(), 0, chars.length, chars, 0);
        password.getText().clear();
        working = true;
        for (View control : controls) control.setEnabled(false);
        setMessage(tr("Kluis wordt geopend…", "Opening the vault…"));
        new Thread(() -> {
            List<WachtwoordLijst.Item> items = null;
            String fout = "formaat";
            int[] over = new int[1];
            try {
                JSONObject copy = BitwardenLocal.kopie(this);
                if (copy == null) fout = "geen";
                else {
                    items = new java.util.ArrayList<>();
                    for (BitwardenKluis.Regel r : BitwardenKluis.ontgrendel(copy, chars, over))
                        items.add(new WachtwoordLijst.Item(r.titel, r.gebruiker, r.wachtwoord, r.notitie, r.websites));
                }
            } catch (BitwardenKluis.Fout e) { fout = e.reden; items = null; }
            catch (OutOfMemoryError e) { fout = "geheugen"; items = null; }
            catch (Throwable ignored) { items = null; }
            finally { java.util.Arrays.fill(chars, '\0'); }
            if (items != null) App.log(this, "BITWARDEN", "kluis geopend" + (over[0] > 0 ? ", " + over[0] + " niet te openen" : ""));
            else if (!"wachtwoord".equals(fout)) App.log(this, "BITWARDEN", "kluis openen niet gelukt (" + fout + ")");
            final List<WachtwoordLijst.Item> klaar = items;
            final String reden = fout;
            final int niet = over[0];
            runOnUiThread(() -> {
                working = false;
                if (isFinishing() || isDestroyed()) return;
                if (klaar == null) {
                    for (View control : controls) control.setEnabled(true);
                    setMessage(openFout(reden));
                    return;
                }
                openLijst(klaar, niet);
            });
        }, "bitwarden-open").start();
    }

    private String openFout(String r) {
        switch (r) {
            case "wachtwoord": return tr("Dit hoofdwachtwoord opent de kluis niet.", "This master password does not open the vault.");
            case "geheugen": return tr("Te weinig geheugen om de kluis te openen. Sluit andere apps en probeer opnieuw.", "Not enough memory to open the vault. Close other apps and try again.");
            case "instelling": return tr("De beveiligingsinstellingen van je account (KDF) zijn buiten wat Tools op een telefoon aankan.", "Your account's security settings (KDF) are beyond what Tools can handle on a phone.");
            case "versie": return tr("Dit soort kluis kan Tools nog niet openen.", "Tools cannot open this kind of vault yet.");
            case "geen": return tr("Synchroniseer eerst.", "Sync first.");
            default: return tr("De kluis kon niet worden geopend. Synchroniseer en probeer opnieuw.", "The vault could not be opened. Sync and try again.");
        }
    }

    private void openLijst(List<WachtwoordLijst.Item> items, int niet) {
        controls.clear();
        palette();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets edges = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return android.view.WindowInsets.CONSUMED;
            }
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        if (Build.VERSION.SDK_INT >= 26) root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        setContentView(root);
        root.requestApplyInsets();
        lijst = new WachtwoordLijst(this, new WachtwoordLijst.Stijl(ink, muted, card, primary, onPrimary, en), "Bitwarden",
                items, this::finish);
        lijst.lijst(root);
        if (niet > 0) Toast.makeText(this, niet + tr(" logins konden niet worden geopend.", " logins could not be opened."), Toast.LENGTH_LONG).show();
        h.removeCallbacksAndMessages(null);
        h.postDelayed(() -> { terugOk = false; finish(); }, SESSION_MS); // de wachtwoordmanager vraagt dan zelf opnieuw
    }

    private void setMessage(String note) {
        message.setText(note);
        message.setVisibility(View.VISIBLE);
        TextView current = message;
        current.post(() -> {
            if (current == message && !isFinishing()) {
                current.requestRectangleOnScreen(new Rect(0, 0, current.getWidth(), current.getHeight()), false);
            }
        });
    }

    private void askUnlink() {
        new AlertDialog.Builder(this).setTitle(tr("Bitwarden ontkoppelen?", "Disconnect Bitwarden?"))
                .setMessage(tr("Tools wist de lokale kopie en sleutel en stopt de taak. In Bitwarden verandert niets.",
                               "Tools clears the local copy and key and stops the task. Nothing changes in Bitwarden."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Ontkoppelen", "Disconnect"), (d, w) -> run(() -> {
                    BitwardenLocal.unlink(this); BitwardenSyncJob.schedule(this, false); return true;
                }, tr("Ontkoppeld.", "Disconnected."))).show();
    }

    private interface Request { boolean run() throws Exception; }
    private void run(Request work, String success) {
        if (working) return;
        working = true;
        for (View control : controls) control.setEnabled(false);
        setMessage(tr("Even geduld…", "Please wait…"));
        final long sinds = System.currentTimeMillis();
        new Thread(() -> {
            boolean ok = false;
            try { ok = work.run(); } catch (Throwable ignored) { /* Geen gegevens of servertekst in meldingen of logs. */ }
            final boolean complete = ok;
            final String fout = complete ? "" : BitwardenLocal.foutSinds(this, sinds);
            runOnUiThread(() -> {
                working = false;
                if (isFinishing() || isDestroyed()) return;
                if (complete) draw(success);
                else {
                    for (View control : controls) control.setEnabled(true);
                    setMessage(fout.isEmpty() ? tr("Niet gelukt. Probeer het opnieuw.", "Did not work. Try again.")
                            : tr("Niet gelukt: ", "Failed: ") + reden(fout) + tr(" De laatste kopie blijft staan.", " The previous copy is kept."));
                }
            });
        }, "bitwarden-sync").start();
    }
}
