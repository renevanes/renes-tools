package nl.rene.tools;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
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
    private LinearLayout panel;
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

    private void label(String s, boolean heading) {
        TextView text = new TextView(this);
        text.setText(s);
        text.setTextSize(heading ? 24 : 16);
        text.setPadding(0, dp(7), 0, dp(7));
        if (heading && Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
        panel.addView(text);
    }

    private EditText input(String description, int inputType) {
        TextView label = new TextView(this);
        label.setText(description);
        panel.addView(label);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        field.setInputType(inputType);
        field.setSaveEnabled(false);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        panel.addView(field);
        controls.add(field);
        return field;
    }

    private Button button(String text, Runnable click) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> click.run());
        panel.addView(b);
        controls.add(b);
        return b;
    }

    private void draw(String note) {
        controls.clear();
        secret = null;
        ScrollView root = new ScrollView(this);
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
        root.setFillViewport(true);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(12), dp(20), dp(28));
        panel.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 26) panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.addView(panel);
        setContentView(root);
        panel.requestFocus();

        label(tr("Bitwarden · testversie", "Bitwarden · test version"), true);
        label(tr("Gebruik alleen een aparte Bitwarden-testkluis met verzonnen logins. Tools bewaart nog geen leesbare wachtwoorden: je test het ophalen en lokaal bewaren van versleutelde gegevens.",
                 "Use only a separate Bitwarden test vault with test logins. Tools does not show passwords: this tests fetching and storing encrypted data locally."), false);
        message = new TextView(this);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(message);
        message.setText(note);
        JSONObject status;
        try { status = BitwardenLocal.status(this); }
        catch (Exception e) {
            message.setText(tr("De lokale testkoppeling is niet leesbaar. Ontkoppel om opnieuw te beginnen.", "The local test link cannot be read. Disconnect to start over."));
            button(tr("Ontkoppelen", "Disconnect"), this::askUnlink);
            return;
        }
        if (status.optBoolean("linked")) {
            int found = status.optInt("count"), selected = status.optInt("selected");
            long updated = status.optLong("updated");
            label(tr("Gekoppeld aan Bitwarden Cloud", "Connected to Bitwarden Cloud") + " · " + status.optString("cloud"), true);
            label(found + " / " + selected + tr(" gekozen logins in de versleutelde kopie", " selected logins in the encrypted copy"), false);
            if (updated > 0) label(tr("Laatst bijgewerkt: ", "Last updated: ") + DateFormat.getDateTimeInstance().format(new Date(updated)), false);
            String fingerprint = status.optString("fingerprint");
            if (!fingerprint.isEmpty()) label(tr("Controlecode van de kopie: ", "Replica checksum: ") + fingerprint, false);
            button(tr("Nu synchroniseren", "Sync now"), () -> run(() -> BitwardenLocal.sync(this, false, () -> true), tr("Bijgewerkt.", "Updated.")));
            boolean auto = status.optBoolean("auto");
            if (auto && !BitwardenSyncJob.schedule(this, true)) message.setText(tr("De achtergrondtaak kon niet worden gepland.", "Could not schedule the background task."));
            label(auto ? tr("Achtergrondsync staat aan. Android bepaalt wanneer de taak draait.", "Background sync is on. Android chooses when the task runs.")
                       : tr("Achtergrondsync staat uit.", "Background sync is off."), false);
            button(auto ? tr("Achtergrondsync uitzetten", "Turn off background sync") : tr("Achtergrondsync aanzetten", "Turn on background sync"), () ->
                run(() -> {
                    if (auto) { BitwardenLocal.setAuto(this, false); return BitwardenSyncJob.schedule(this, false); }
                    if (!BitwardenSyncJob.schedule(this, true)) return false;
                    try { if (BitwardenLocal.setAuto(this, true)) return true; }
                    catch (Exception e) { BitwardenSyncJob.schedule(this, false); throw e; }
                    BitwardenSyncJob.schedule(this, false);
                    return false;
                }, tr("Instelling is bewaard.", "Setting saved.")));
            button(tr("Ontkoppelen en lokale kopie wissen", "Disconnect and clear local copy"), this::askUnlink);
        } else {
            label(tr("Regio van je testkluis", "Test vault region"), false);
            Spinner regions = new Spinner(this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, new String[]{"EU · vault.bitwarden.eu", "VS / US · vault.bitwarden.com"});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            regions.setAdapter(adapter);
            panel.addView(regions);
            controls.add(regions);
            EditText client = input(tr("Client-ID (user.…)", "Client ID (user.…)"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            secret = input(tr("Persoonlijke API-sleutel (client_secret)", "Personal API key (client_secret)"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            EditText ids = input(tr("ID’s van de gekozen testlogins, gescheiden door spaties of komma’s", "IDs of selected test logins, separated by spaces or commas"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            label(tr("De API-sleutel geeft toegang tot de versleutelde kluis. Tools bewaart de sleutel alleen op dit toestel, buiten back-ups. Je hoofdwachtwoord is niet nodig.",
                     "The API key grants access to the encrypted vault. Tools keeps it only on this device, outside backups. Your master password is not needed."), false);
            CheckBox permit = new CheckBox(this);
            permit.setText(tr("Dit is een aparte kluis met testgegevens", "This is a separate vault with test data"));
            panel.addView(permit);
            controls.add(permit);
            button(tr("Koppel en haal de testkopie op", "Connect and retrieve test copy"), () -> {
                if (!permit.isChecked()) { message.setText(tr("Gebruik voor deze proef alleen een testkluis.", "Use only a test vault for this test.")); return; }
                String id = client.getText().toString().trim(), key = secret.getText().toString().trim();
                Set<UUID> selection;
                BitwardenReplica.Cloud cloud = regions.getSelectedItemPosition() == 0 ? BitwardenReplica.Cloud.EU : BitwardenReplica.Cloud.VS;
                try {
                    selection = BitwardenReplica.selections(ids.getText().toString());
                    BitwardenReplica.identityForm(id, key, UUID.randomUUID());
                } catch (Exception ignored) {
                    message.setText(tr("Controleer regio, client-ID, API-sleutel en de item-ID’s.", "Check the region, client ID, API key and item IDs."));
                    return;
                }
                secret.getText().clear();
                run(() -> BitwardenLocal.link(this, cloud, id, key, selection), tr("De versleutelde testkopie is opgehaald.", "The encrypted test copy was retrieved."));
            });
        }
        button(tr("Sluiten", "Close"), this::finish);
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
        message.setText(tr("Even geduld…", "Please wait…"));
        new Thread(() -> {
            boolean ok = false;
            try { ok = work.run(); } catch (Exception ignored) { /* Geen gegevens of servertekst in meldingen of logs. */ }
            final boolean complete = ok;
            runOnUiThread(() -> {
                working = false;
                if (isFinishing() || isDestroyed()) return;
                if (complete) draw(success);
                else {
                    for (View control : controls) control.setEnabled(true);
                    message.setText(tr("Niet gelukt. Controleer je verbinding, regio en testkluis. Bij een onbekend kluisformaat blijft de laatste kopie staan.",
                            "Could not complete the request. Check the connection, region and test vault. An unrecognized vault format does not replace the previous copy."));
                }
            });
        }, "bitwarden-test").start();
    }
}
