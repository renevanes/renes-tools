package nl.rene.tools;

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
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import org.json.JSONObject;

/** Persoonlijke API-sleutel komt alleen op dit native scherm, nooit in de WebView. */
public final class BitwardenTestActivity extends Activity {
    private static final int CONFIRM = 137;
    private LinearLayout panel, content;
    private int bg, card, ink, muted, line, primary, onPrimary, tonal;
    private TextView message;
    private EditText secret;
    private boolean en, confirmed, working;
    private final java.util.List<View> controls = new java.util.ArrayList<>();

    private String tr(String nl, String engels) { return en ? engels : nl; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        en = getIntent().getBooleanExtra("en", false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        Intent confirm = km == null ? null : km.createConfirmDeviceCredentialIntent("Bitwarden", tr("Ontgrendel je telefoon voor de proef", "Unlock your phone for the test"));
        if (confirm == null) {
            BitwardenSyncJob.schedule(this, false);
            new AlertDialog.Builder(this).setTitle("Bitwarden")
                    .setMessage(tr("Stel eerst een schermvergrendeling in. Je kunt wel de bestaande testkoppeling en lokale kopie wissen.",
                                   "Set up a screen lock first. You can still clear an existing test link and local copy."))
                    .setPositiveButton("OK", (d, w) -> finish())
                    .setNeutralButton(tr("Lokaal wissen", "Clear local data"), (d, w) -> new AlertDialog.Builder(this)
                            .setTitle(tr("Testgegevens op dit toestel wissen?", "Clear test data on this device?"))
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
        if (confirmed) { if (secret != null) secret.getText().clear(); finish(); }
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
        panel.addView(field, new LinearLayout.LayoutParams(-1, -2));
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
        label(tr("1. Open je aparte testkluis in de browser", "1. Open your separate test vault in a browser"), true);
        label(tr("Gebruik vault.bitwarden.eu (EU) of vault.bitwarden.com (VS). Kies in Tools dezelfde regio. Maak in Bitwarden één verzonnen login in je persoonlijke kluis.",
                 "Use vault.bitwarden.eu (EU) or vault.bitwarden.com (US). Choose the same region in Tools. Create one test login in your personal Bitwarden vault."), false);
        label(tr("2. Vind je persoonlijke API-sleutel", "2. Find your personal API key"), true);
        label(tr("In de webkluis: Instellingen → Beveiliging → Sleutels → API-sleutel bekijken (Settings → Security → Keys → View API key). Bevestig met het hoofdwachtwoord van je testaccount, alleen in Bitwarden. Vul client_id (begint met user.) en client_secret hieronder in. Deel de sleutel niet via chat of screenshots.",
                 "In the web vault: Settings → Security → Keys → View API key. Confirm with your test account’s master password in Bitwarden only. Enter client_id (starts with user.) and client_secret below. Don’t share the key in chat or screenshots."), false);
        label(tr("3. Vind het ID van je testlogin", "3. Find your test login’s ID"), true);
        label(tr("Open de testlogin in de webkluis. Kopieer uit de adresbalk alleen de tekenreeks van 36 tekens met streepjes achter itemId=, tot het volgende &-teken of het einde. Plak die bij Item-ID’s, niet de hele link of het websiteadres van de login.",
                 "Open the test login in the web vault. From the address bar, copy only the 36-character string with hyphens after itemId=, up to the next & or the end. Paste it into Item IDs, not the full link or the login’s website address."), false);
        label(tr("Houd de webkluis op een tweede vertrouwd scherm open of gebruik gesplitst scherm als je telefoon dat ondersteunt. Als je dit beveiligde scherm helemaal verlaat, moet je de niet-opgeslagen gegevens opnieuw invoeren.",
                 "Keep the web vault open on a second trusted screen or use split screen if your phone supports it. If you leave this protected screen, you’ll need to re-enter any unsaved details."), false);
        panel = current;
    }

    private void draw(String note) {
        controls.clear();
        secret = null;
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
        label(tr("Testkoppeling · versleutelde kopie · alleen lezen", "Test connection · encrypted copy · read-only"), false)
                .setPadding(0, dp(2), 0, dp(12));
        card(tr("Testkluis", "Test vault"));
        label(tr("Gebruik alleen een aparte Bitwarden-testkluis met verzonnen logins. Je kunt in Tools nog geen wachtwoorden bekijken of invullen.",
                 "Use only a separate Bitwarden test vault with test logins. You can’t view or fill in passwords in Tools yet."), false);
        message = label(note, false);
        message.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        JSONObject status;
        try { status = BitwardenLocal.status(this); }
        catch (Exception e) {
            setMessage(tr("De lokale testkoppeling is niet leesbaar. Ontkoppel om opnieuw te beginnen.", "The local test link cannot be read. Disconnect to start over."));
            button(tr("Ontkoppelen", "Disconnect"), false, this::askUnlink);
            return;
        }
        if (status.optBoolean("linked")) {
            int found = status.optInt("count"), selected = status.optInt("selected");
            long updated = status.optLong("updated");
            card(tr("Gekoppeld", "Connected") + " · " + status.optString("cloud"));
            label(found + " / " + selected + tr(" gekozen logins in de versleutelde kopie", " selected logins in the encrypted copy"), false);
            if (updated > 0) label(tr("Laatst bijgewerkt: ", "Last updated: ") + DateFormat.getDateTimeInstance().format(new Date(updated)), false);
            String fingerprint = status.optString("fingerprint");
            if (!fingerprint.isEmpty()) label(tr("Controlecode van de kopie: ", "Replica checksum: ") + fingerprint, false);
            button(tr("Nu synchroniseren", "Sync now"), true, () -> run(() -> BitwardenLocal.sync(this, false, () -> true), tr("Bijgewerkt.", "Updated.")));
            card(tr("Achtergrondsync", "Background sync"));
            boolean auto = status.optBoolean("auto");
            if (auto && !BitwardenSyncJob.schedule(this, true)) setMessage(tr("De achtergrondtaak kon niet worden gepland.", "Could not schedule the background task."));
            label(auto ? tr("Achtergrondsync staat aan. Android bepaalt wanneer de taak draait.", "Background sync is on. Android chooses when the task runs.")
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
            TextView regionLabel = label(tr("Regio van je testkluis", "Test vault region"), false);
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
            EditText ids = input(tr("Item-ID’s van testlogins (spaties of komma’s)", "Item IDs of test logins (spaces or commas)"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            label(tr("De API-sleutel geeft toegang tot de versleutelde kluis. Tools bewaart de sleutel versleuteld. Die gaat alleen mee in de versleutelde back-up Alle appgegevens. Je hoofdwachtwoord is niet nodig.",
                     "The API key grants access to the encrypted vault. Tools keeps it encrypted. It is included only in the encrypted All app data backup. Your master password is not needed."), false);
            CheckBox permit = new CheckBox(this);
            permit.setTextColor(ink);
            permit.setMinHeight(dp(48));
            permit.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[0]},
                                                        new int[]{primary, muted}));
            permit.setText(tr("Dit is een aparte kluis met testgegevens", "This is a separate vault with test data"));
            panel.addView(permit);
            controls.add(permit);
            button(tr("Koppel en haal de testkopie op", "Connect and retrieve test copy"), true, () -> {
                if (!permit.isChecked()) { setMessage(tr("Gebruik voor deze proef alleen een testkluis.", "Use only a test vault for this test.")); return; }
                String id = client.getText().toString().trim(), key = secret.getText().toString().trim();
                Set<UUID> selection;
                BitwardenReplica.Cloud cloud = regions.getSelectedItemPosition() == 0 ? BitwardenReplica.Cloud.EU : BitwardenReplica.Cloud.VS;
                try {
                    selection = BitwardenReplica.selections(ids.getText().toString());
                    BitwardenReplica.identityForm(id, key, UUID.randomUUID());
                } catch (Exception ignored) {
                    setMessage(tr("Controleer regio, client-ID, API-sleutel en de item-ID’s.", "Check the region, client ID, API key and item IDs."));
                    return;
                }
                secret.getText().clear();
                run(() -> BitwardenLocal.link(this, cloud, id, key, selection), tr("De versleutelde testkopie is opgehaald.", "The encrypted test copy was retrieved."));
            });
        }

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
        new AlertDialog.Builder(this).setTitle(tr("Testkluis ontkoppelen?", "Disconnect test vault?"))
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
        new Thread(() -> {
            boolean ok = false;
            try { ok = work.run(); } catch (Throwable ignored) { /* Geen gegevens of servertekst in meldingen of logs. */ }
            final boolean complete = ok;
            runOnUiThread(() -> {
                working = false;
                if (isFinishing() || isDestroyed()) return;
                if (complete) draw(success);
                else {
                    for (View control : controls) control.setEnabled(true);
                    setMessage(tr("Niet gelukt. Controleer je verbinding, regio en testkluis. Bij een onbekend kluisformaat blijft de laatste kopie staan.",
                            "Could not complete the request. Check the connection, region and test vault. An unrecognized vault format does not replace the previous copy."));
                }
            });
        }, "bitwarden-test").start();
    }
}
