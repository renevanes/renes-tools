package nl.rene.tools;

import nl.rene.kern.LijstPagina;
import nl.rene.kern.Doorwerken;
import nl.rene.kern.Regio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;
import android.graphics.pdf.PdfDocument;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * De Authenticator (wens van Rene, 23-12-2026: "een authenticator-app, met herstelcodes voor als je je telefoon kwijt bent",
 * en "integreren met de wachtwoordkluis"): de schermen in {@link WachtwoordenActivity} met alle eenmalige codes bij elkaar.
 * De codes horen bij de items van dezelfde kluis ({@link WachtwoordKluis}); er is geen tweede lijst. Hier ook: accounts
 * toevoegen (QR-code, foto, sleutel, overzetten uit een andere authenticator), de herstelcodes van websites, en de eigen
 * herstelcodes met het versleutelde herstelbestand ({@link WachtwoordHerstel}, {@link WachtwoordHerstelMap}).
 */
final class WachtwoordAuth {
    private final WachtwoordenActivity a;
    WachtwoordAuth(WachtwoordenActivity a) { this.a = a; }

    /** Vanuit de Wachtwoordkluis geopend: terug gaat daarheen in plaats van te sluiten. */
    boolean vanuitKluis;
    private String zoek = "";
    private int pag, codesPag, controlePag, itemPag;
    private String codesVan = "";
    /** De nieuwe herstelcodes die nu op het scherm staan (nog niet geldig); alleen in het geheugen. */
    private List<String> nieuw;
    /** Welk scherm er staat (alleen om een uitkomst van een draad niet over een ander scherm te zetten). */
    private int scherm;

    private String tr(String nl, String engels) { return a.tr(nl, engels); }
    private Context app() { return a.getApplicationContext(); }

    /** Terwijl Rene de herstelcodes overschrijft gaat het venster niet na een paar minuten op slot. */
    int minMin() { return nieuw != null ? 15 : 0; }

    void nieuwScherm() {
        scherm++;
        nieuw = null;
        a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    void vergeet() { nieuw = null; zoek = ""; pag = 0; WachtwoordScanActivity.neem(); }

    private boolean open() { if (a.nogOpen()) return true; a.finish(); return false; }

    private static RippleDrawable rimpel() { return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null); }

    private String naam(WachtwoordKluis.Item i) { return i.titel.isEmpty() ? tr("Zonder titel", "Untitled") : WachtwoordLijst.kort(i.titel, 160); }

    // ---------- de lijst ----------

    /** Alle items met een eenmalige code, in de gekozen volgorde (de kluis staat al op naam). */
    static List<WachtwoordKluis.Item> metCode(WachtwoordKluis k, String zoek, int volgorde) {
        List<WachtwoordKluis.Item> l = new ArrayList<>();
        for (WachtwoordKluis.Item i : k.items) if (!i.totp.isEmpty() && WachtwoordKluis.past(i, zoek)) l.add(i);
        if (volgorde == 1) Collections.sort(l, (x, y) -> Boolean.compare(y.favoriet, x.favoriet));
        else if (volgorde == 2) Collections.sort(l, (x, y) -> Long.compare(y.gemaakt, x.gemaakt));
        return l;
    }

    void lijst(String melding) {
        if (!open()) return;
        LinearLayout root = a.shell();
        a.magEvenWeg();
        a.terug = vanuitKluis ? this::naarKluis : null;
        FrameLayout laag = new FrameLayout(a);
        root.addView(laag, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(a.dp(16), a.dp(6), a.dp(16), 0);
        laag.addView(p, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout kop = new LinearLayout(a);
        kop.setGravity(Gravity.CENTER_VERTICAL);
        if (vanuitKluis) kop.addView(a.icoon(R.drawable.ic_ww_terug, tr("Terug naar je wachtwoorden", "Back to your passwords"), this::naarKluis));
        TextView t = new TextView(a);
        t.setText("Authenticator"); t.setTextSize(26); t.setTextColor(a.ink); t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        WachtwoordenActivity.kopje(t);
        kop.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        kop.addView(a.icoon(R.drawable.ic_ww_slot, tr("Vergrendelen", "Lock"), a::finish));
        kop.addView(a.icoon(R.drawable.ic_ww_meer, tr("Meer: herstelcodes, importeren en instellingen", "More: recovery codes, import and settings"), this::menu));
        p.addView(kop, new LinearLayout.LayoutParams(-1, -2));
        if (melding != null && !melding.isEmpty()) a.label(p, melding, 14, a.ink).setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        int totaal = 0;
        for (WachtwoordKluis.Item i : a.kluis.items) if (!i.totp.isEmpty()) totaal++;
        String letOp = totaal == 0 ? "" : herstelLetOp();
        if (!letOp.isEmpty()) {
            LinearLayout c = a.kaart(p, null);
            c.setMinimumHeight(a.dp(56));
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
            c.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), a.vlak(a.card), null));
            TextView v = a.label(c, letOp + " ›", 15, a.sterkteKleur(2));
            v.setTypeface(Typeface.DEFAULT_BOLD);
            c.setOnClickListener(x -> herstel(""));
        }
        EditText veld = null;
        if (totaal > 5 || !zoek.isEmpty()) {
            veld = a.invoer(p, tr("Zoeken", "Search"), zoek, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, false, 100);
            veld.setSingleLine(true);
        } else zoek = "";
        ScrollView scroll = new ScrollView(a);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, a.dp(6), 0, a.dp(88));
        LinearLayout rijen = new LinearLayout(a);
        rijen.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rijen);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        ImageButton plus = new ImageButton(a);
        plus.setImageResource(R.drawable.ic_ww_plus);
        plus.setColorFilter(a.onPrimary);
        plus.setContentDescription(tr("Account toevoegen", "Add account"));
        plus.setTooltipText(tr("Account toevoegen", "Add account"));
        GradientDrawable fab = new GradientDrawable();
        fab.setCornerRadius(a.dp(16)); fab.setColor(a.primary);
        plus.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), fab, null));
        plus.setElevation(a.dp(6));
        plus.setOnClickListener(v -> toevoegen());
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(a.dp(56), a.dp(56), Gravity.BOTTOM | Gravity.END);
        fl.setMargins(0, 0, a.dp(20), a.dp(20));
        laag.addView(plus, fl);

        final int alles = totaal;
        Runnable vul = () -> vulLijst(rijen, scroll, alles);
        if (veld != null) {
            final EditText z = veld;
            z.addTextChangedListener(new WachtwoordenActivity.NaTypen(() -> { zoek = z.getText().toString(); pag = 0; vul.run(); }));
        }
        vul.run();
    }

    private void naarKluis() { a.authNu = false; vanuitKluis = false; zoek = ""; a.lijst(""); }

    private void vulLijst(LinearLayout rijen, ScrollView scroll, int totaal) {
        if (a.kluis == null) return;
        a.h.removeCallbacksAndMessages(a.TIK);
        rijen.removeAllViews();
        List<WachtwoordKluis.Item> l = metCode(a.kluis, zoek, WachtwoordInstellingen.lees(a, WachtwoordInstellingen.AUTH_VOLGORDE));
        if (l.isEmpty()) {
            a.label(rijen, totaal > 0 ? tr("Niets gevonden", "Nothing found")
                    : tr("Nog geen accounts. Zet bij een website tweestapsverificatie aan, kies daar voor een authenticator-app en scan de QR-code met +.",
                    "No accounts yet. Turn on two-step verification at a website, choose an authenticator app there and scan the QR code with +."), 16, a.muted);
            if (totaal == 0) {
                a.actie(rijen, tr("QR-code scannen", "Scan QR code"), true, () -> scan(false, this::gelezen));
                a.actie(rijen, tr("Overzetten uit Google Authenticator", "Move from Google Authenticator"), false, this::overzetten);
                a.actie(rijen, tr("Herstelbestand openen", "Open recovery file"), false, this::kiesHerstelbestand);
            }
            return;
        }
        int g = a.perPagina();
        pag = LijstPagina.klem(pag, l.size(), g);
        boolean dicht = WachtwoordInstellingen.aan(a, WachtwoordInstellingen.AUTH_VERBERG), tikOpent = WachtwoordInstellingen.lees(a, WachtwoordInstellingen.AUTH_TIK) == 1;
        int volgende = WachtwoordInstellingen.lees(a, WachtwoordInstellingen.AUTH_VOLGENDE);
        LinearLayout c = a.kaart(rijen, null);
        List<Rij> tik = new ArrayList<>();
        for (WachtwoordKluis.Item i : LijstPagina.deel(l, pag, g)) {
            Rij r = rij(c, i, dicht, volgende, tikOpent);
            if (r != null) tik.add(r);
        }
        View pb = LijstPagina.balk(a, pag, l.size(), g, a.ink, a.muted, a.primary, a.onPrimary, a.en, nr -> { pag = nr; vulLijst(rijen, scroll, totaal); scroll.scrollTo(0, 0); });
        if (pb != null) rijen.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        new Klok(a, tik).run();
    }

    private Rij rij(LinearLayout c, WachtwoordKluis.Item i, boolean dicht, int volgende, boolean tikOpent) {
        Totp.Sleutel k = Totp.lees(i.totp);
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(a.dp(76));
        r.setPadding(0, a.dp(6), a.dp(10), a.dp(6));
        r.setBackground(rimpel());
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(a.dp(40), a.dp(40));
        al.rightMargin = a.dp(12);
        r.addView(a.avatar(naam(i), 40), al);
        LinearLayout kol = new LinearLayout(a);
        kol.setOrientation(LinearLayout.VERTICAL);
        TextView n = new TextView(a);
        n.setText(i.gebruiker.isEmpty() ? naam(i) : naam(i) + " · " + WachtwoordLijst.kort(i.gebruiker, 120));
        n.setTextSize(a.maat(14)); n.setTextColor(a.muted); n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
        TextView code = new TextView(a);
        code.setTextSize(a.maat(26)); code.setTextColor(a.primary); code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setSingleLine(true);
        if (Build.VERSION.SDK_INT >= 34) code.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        TextView straks = new TextView(a);
        straks.setTextSize(a.maat(13)); straks.setTextColor(a.muted);
        kol.addView(n); kol.addView(code); kol.addView(straks);
        r.addView(kol, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(r, new LinearLayout.LayoutParams(-1, -2));
        r.setOnLongClickListener(v -> { if (open()) itemMenu(i, k); return true; });
        if (k == null) {
            code.setText("–");
            straks.setText(tr("Deze sleutel kan Tools niet lezen", "Tools cannot read this key"));
            r.setOnClickListener(v -> { if (open()) a.detail(i.id); });
            return null;
        }
        Ring ring = new Ring(a, a.primary, a.sterkteKleur(1), a.dp(3));
        r.addView(ring, new LinearLayout.LayoutParams(a.dp(36), a.dp(36)));
        Rij rij = new Rij(k, code, straks, ring, dicht, volgende);
        r.setContentDescription(naam(i) + (i.gebruiker.isEmpty() ? "" : ", " + i.gebruiker) + ". "
                + (tikOpent ? tr("Tik om te openen, houd vast voor meer", "Tap to open, hold for more") : tr("Tik om de code te kopiëren, houd vast voor meer", "Tap to copy the code, hold for more")));
        r.setOnClickListener(v -> {
            if (!open()) return;
            if (tikOpent) { a.detail(i.id); return; }
            kopieer(k);
            if (dicht) { rij.tot = SystemClock.uptimeMillis() + 15_000; rij.zet(a, System.currentTimeMillis()); }
        });
        return rij;
    }

    /** Kopieert de code van nu; loopt hij bijna af, dan zegt een melding hoe lang hij nog geldt. */
    private void kopieer(Totp.Sleutel k) {
        WachtwoordLijst.kopieer(a, a.stijl(), Totp.code(k, System.currentTimeMillis()), true);
        int s = Totp.over(k, System.currentTimeMillis());
        if (s <= 5) a.toast(s == 1 ? tr("Let op: deze code geldt nog 1 seconde.", "Note: this code is valid for 1 more second.")
                : tr("Let op: deze code geldt nog ", "Note: this code is valid for ") + s + tr(" seconden.", " more seconds."));
    }

    private void itemMenu(WachtwoordKluis.Item i, Totp.Sleutel k) {
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        if (k != null) {
            namen.add(tr("Code kopiëren", "Copy code")); doe.add(() -> kopieer(k));
            namen.add(tr("Volgende code kopiëren", "Copy next code"));
            doe.add(() -> WachtwoordLijst.kopieer(a, a.stijl(), Totp.code(k, System.currentTimeMillis() + k.periode * 1000L), true));
        }
        if (!i.wachtwoord.isEmpty()) { namen.add(tr("Wachtwoord kopiëren", "Copy password")); doe.add(() -> WachtwoordLijst.kopieer(a, a.stijl(), i.wachtwoord, true)); }
        namen.add(tr("Item openen", "Open item")); doe.add(() -> a.detail(i.id));
        namen.add(tr("Herstelcodes van de website", "Recovery codes from the website")); doe.add(() -> siteCodes(i.id, () -> a.lijst("")));
        namen.add(tr("Bewerken", "Edit")); doe.add(() -> a.bewerk(i.id));
        namen.add(i.favoriet ? tr("Uit favorieten", "Remove from favourites") : tr("Favoriet maken", "Add to favourites"));
        doe.add(() -> { if (a.kluis.zetFavoriet(i.id, !i.favoriet)) a.opslaan(); a.lijst(""); });
        namen.add(tr("2FA-sleutel weghalen", "Remove 2FA key")); doe.add(() -> weg(i));
        kiesUit(naam(i), namen, doe);
    }

    private void kiesUit(String titel, List<String> namen, List<Runnable> doe) {
        new AlertDialog.Builder(a).setTitle(titel).setItems(namen.toArray(new String[0]), (d, w) -> { if (open()) doe.get(w).run(); }).show();
    }

    private void weg(WachtwoordKluis.Item i) {
        new AlertDialog.Builder(a).setTitle(tr("2FA-sleutel weghalen?", "Remove the 2FA key?"))
                .setMessage(tr("Zet eerst bij de website zelf tweestapsverificatie uit: zonder deze sleutel kom je er anders misschien niet meer in. Het item blijft in je Wachtwoordkluis. ",
                        "First turn off two-step verification at the website itself: without this key you may not get in any more. The item stays in your Password vault. ")
                        + (a.kluis.maxVersies > 0 ? tr("De sleutel staat nog bij de eerdere versies.", "The key is still in the earlier versions.")
                        : tr("Je bewaart geen eerdere versies: de sleutel is dan voorgoed weg.", "You do not keep earlier versions: the key is then gone for good.")))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Weghalen", "Remove"), (d, w) -> {
                    if (!open()) return;
                    WachtwoordKluis.Item nu = a.kluis.zoek(i.id);
                    if (nu == null) { a.lijst(""); return; }
                    WachtwoordKluis.Item n = nu.kopie();
                    n.totp = "";
                    a.kluis.bewaar(n, System.currentTimeMillis());
                    a.opslaan();
                    a.lijst(tr("De 2FA-sleutel is weggehaald.", "The 2FA key has been removed."));
                }).show();
    }

    private void menu() {
        if (!open()) return;
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        namen.add(tr("Herstelcodes en herstelbestand", "Recovery codes and recovery file")); doe.add(() -> herstel(""));
        namen.add(tr("Overzetten uit een andere authenticator", "Move from another authenticator")); doe.add(this::overzetten);
        namen.add(tr("Alle wachtwoorden", "All passwords")); doe.add(this::naarKluis);
        namen.add(tr("Instellingen", "Settings")); doe.add(() -> instellingen(() -> a.lijst("")));
        kiesUit("Authenticator", namen, doe);
    }

    // ---------- toevoegen ----------

    private void toevoegen() {
        if (!open()) return;
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        namen.add(tr("QR-code scannen", "Scan QR code")); doe.add(() -> scan(false, this::gelezen));
        namen.add(tr("QR-code uit een foto of schermafbeelding", "QR code from a photo or screenshot")); doe.add(() -> scan(true, this::gelezen));
        namen.add(tr("Sleutel intypen of plakken", "Type or paste a key")); doe.add(() -> sleutel(""));
        namen.add(tr("Overzetten uit een andere authenticator", "Move from another authenticator")); doe.add(this::overzetten);
        namen.add(tr("Herstelbestand openen", "Open recovery file")); doe.add(this::kiesHerstelbestand);
        kiesUit(tr("Account toevoegen", "Add account"), namen, doe);
    }

    void scan(boolean foto, Consumer<WachtwoordOtp.Gelezen> daarna) {
        a.weg(new Intent(a, WachtwoordScanActivity.class).putExtra("en", a.en).putExtra("foto", foto), x -> {
            WachtwoordOtp.Gelezen g = WachtwoordScanActivity.neem();
            if (g != null) daarna.accept(g);
        });
    }

    /** Precies één account uit een QR-code (bij een item); anders een melding en null. */
    WachtwoordOtp.Account een(WachtwoordOtp.Gelezen g) {
        if (g.accounts.size() == 1) return g.accounts.get(0);
        a.toast(g.accounts.isEmpty() ? kanNietTekst(g) : tr("In deze QR-code staan meer accounts. Voeg ze samen toe in de Authenticator (⋯ → Overzetten).",
                "This QR code holds several accounts. Add them together in the Authenticator (⋯ → Move)."));
        return null;
    }

    private String kanNietTekst(WachtwoordOtp.Gelezen g) {
        return g.kanNiet > 0 ? tr("Deze code werkt met een teller in plaats van de tijd. Dat kan Tools niet.", "This code uses a counter instead of the time. Tools cannot do that.")
                : tr("In deze QR-code staan geen accounts.", "There are no accounts in this QR code.");
    }

    private void overzetten() {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Overzetten", "Move accounts"), () -> a.lijst(""));
        a.label(p, tr("Uit Google Authenticator: open die app op je andere telefoon, kies ☰ → Accounts overzetten → Accounts exporteren, en scan de QR-code. Zijn het er meer, scan ze dan na elkaar.",
                "From Google Authenticator: open that app on your other phone, choose ☰ → Transfer accounts → Export accounts, and scan the QR code. If there are several, scan them one after another."), 15, a.ink);
        a.label(p, tr("Staat Google Authenticator op deze telefoon? Maak dan met een ander toestel een foto van de QR-code en scan die foto. Gooi de foto daarna weg: je sleutels staan erin.",
                "Is Google Authenticator on this phone? Then take a photo of the QR code with another device and scan that photo. Delete the photo afterwards: your keys are in it."), 14, a.muted);
        a.actie(p, tr("QR-code scannen", "Scan QR code"), true, () -> scan(false, this::gelezen));
        a.actie(p, tr("QR-code uit een foto", "QR code from a photo"), false, () -> scan(true, this::gelezen));
        a.label(p, tr("Een andere app zonder export: laat elke website de QR-code opnieuw zien (tweestapsverificatie opnieuw instellen) en scan hem hier. Haal de oude app pas weg als de codes van Tools werken.",
                "Another app without an export: have each website show its QR code again (set up two-step verification again) and scan it here. Remove the old app only when the codes from Tools work."), 14, a.muted);
    }

    /** Een sleutel met de hand, of een geplakt otpauth-adres. */
    private void sleutel(String fout) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Sleutel intypen", "Enter a key"), () -> a.lijst(""));
        a.label(p, tr("Bij \"Kun je de code niet scannen?\" toont een website een geheime sleutel: letters A–Z en cijfers 2–7.",
                "Under \"Can't scan the code?\" a website shows a secret key: letters A–Z and digits 2–7."), 14, a.muted);
        int tekst = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        EditText naam = a.invoer(p, tr("Naam (bijvoorbeeld de website)", "Name (for example the website)"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, false, WachtwoordOtp.MAX_NAAM);
        EditText wie = a.invoer(p, tr("Gebruikersnaam of e-mail", "Username or email"), "", tekst, false, WachtwoordOtp.MAX_NAAM);
        EditText key = a.invoer(p, tr("Geheime sleutel", "Secret key"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true, Totp.MAX_TEKST);
        TextView m = a.label(p, fout, 14, a.sterkteKleur(0));
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        a.actie(p, tr("Toevoegen", "Add"), true, () -> {
            if (!open()) return;
            String s = key.getText().toString().trim(), n = WachtwoordOtp.net(naam.getText().toString());
            WachtwoordOtp.Gelezen g = WachtwoordOtp.lees(s);
            if (g == null) {
                Totp.Sleutel k = Totp.lees(s);
                if (k == null) { m.setText(tr("Deze sleutel kan Tools niet lezen. Kijk of alle letters en cijfers kloppen.", "Tools cannot read this key. Check that all letters and digits are right.")); return; }
                if (n.isEmpty()) { m.setText(tr("Geef het account een naam.", "Give the account a name.")); naam.requestFocus(); return; }
                WachtwoordOtp.Account ac = new WachtwoordOtp.Account();
                ac.naam = n;
                ac.gebruiker = WachtwoordOtp.net(wie.getText().toString());
                ac.totp = WachtwoordOtp.bewaarvorm(k);
                g = new WachtwoordOtp.Gelezen();
                g.accounts.add(ac);
            } else for (WachtwoordOtp.Account ac : g.accounts) {
                if (!n.isEmpty()) ac.naam = n;
                if (wie.length() > 0) ac.gebruiker = WachtwoordOtp.net(wie.getText().toString());
            }
            gelezen(g);
        });
    }

    private List<WachtwoordOtp.Voorstel> voorstellen;
    private int kanNiet;

    private void gelezen(WachtwoordOtp.Gelezen g) {
        if (!open()) return;
        if (g.accounts.isEmpty()) { a.lijst(kanNietTekst(g)); return; }
        voorstellen = WachtwoordOtp.voorstel(a.kluis, g.accounts);
        kanNiet = g.kanNiet;
        controlePag = 0;
        controle();
    }

    /** Wat er gebeurt met de accounts die gelezen zijn; per account aan te passen. */
    private void controle() {
        if (!open()) return;
        final List<WachtwoordOtp.Voorstel> l = voorstellen;
        LinearLayout p = a.instScherm(l.size() == 1 ? tr("Account toevoegen", "Add account") : l.size() + tr(" accounts gelezen", " accounts read"), () -> a.lijst(""));
        a.label(p, tr("Tik op een account om te kiezen waar de code bij komt.", "Tap an account to choose where the code goes."), 14, a.muted);
        if (kanNiet > 0) a.label(p, kanNiet + tr(" overgeslagen: die werken met een teller in plaats van de tijd. Laat ze in je andere app staan.",
                " skipped: those use a counter instead of the time. Keep them in your other app."), 14, a.sterkteKleur(2));
        LinearLayout c = a.kaart(p, null);
        int g = a.perPagina(), mee = 0;
        controlePag = LijstPagina.klem(controlePag, l.size(), g);
        for (WachtwoordOtp.Voorstel v : LijstPagina.deel(l, controlePag, g)) {
            WachtwoordKluis.Item bij = v.bij.isEmpty() ? null : a.kluis.zoek(v.bij);
            String wat = v.alEr ? tr("Staat er al, wordt overgeslagen", "Already there, will be skipped") : !v.mee ? tr("Overslaan", "Skip")
                    : bij == null ? tr("Nieuw item", "New item") : tr("Bij je login ", "To your login ") + naam(bij) + (bij.gebruiker.isEmpty() ? "" : " (" + WachtwoordLijst.kort(bij.gebruiker, 80) + ")");
            a.naarRij(c, WachtwoordLijst.kort(v.a.naam, 120) + (v.a.gebruiker.isEmpty() ? "" : " · " + WachtwoordLijst.kort(v.a.gebruiker, 120)), wat, () -> { if (!v.alEr) waarheen(v); });
        }
        for (WachtwoordOtp.Voorstel v : l) if (v.mee && !v.alEr) mee++;
        View pb = LijstPagina.balk(a, controlePag, l.size(), g, a.ink, a.muted, a.primary, a.onPrimary, a.en, nr -> { controlePag = nr; controle(); });
        if (pb != null) p.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        if (mee == 0) { a.actie(p, tr("Klaar", "Done"), true, () -> a.lijst("")); return; }
        a.actie(p, mee == 1 ? tr("Toevoegen", "Add") : tr(mee + " accounts toevoegen", "Add " + mee + " accounts"), true, () -> {
            if (!open()) return;
            int[] n = WachtwoordOtp.voegToe(a.kluis, l, System.currentTimeMillis());
            voorstellen = null;
            a.opslaan();
            App.log(app(), "WACHTWOORDEN", "authenticator: " + n[0] + " nieuw, " + n[1] + " bij een item, " + n[2] + " overgeslagen");
            int s = n[0] + n[1];
            a.lijst(s == 1 ? tr("Account toegevoegd. Vul de code in op de website om het af te maken.", "Account added. Enter the code on the website to finish.")
                    : s + tr(" accounts toegevoegd.", " accounts added."));
        });
    }

    private void waarheen(WachtwoordOtp.Voorstel v) {
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        namen.add(tr("Nieuw item maken", "Create a new item")); doe.add(() -> { v.mee = true; v.bij = ""; controle(); });
        List<WachtwoordKluis.Item> past = WachtwoordOtp.passend(a.kluis, v.a, false);
        for (WachtwoordKluis.Item i : past.subList(0, Math.min(5, past.size()))) {
            namen.add(tr("Bij ", "To ") + naam(i) + (i.gebruiker.isEmpty() ? "" : " (" + WachtwoordLijst.kort(i.gebruiker, 80) + ")"));
            doe.add(() -> { v.mee = true; v.bij = i.id; controle(); });
        }
        namen.add(tr("Bij een ander item…", "To another item…"));
        doe.add(() -> { itemPag = 0; kiesItem(v, ""); });
        namen.add(tr("Overslaan", "Skip")); doe.add(() -> { v.mee = false; controle(); });
        kiesUit(WachtwoordLijst.kort(v.a.naam, 80), namen, doe);
    }

    /** Een login zonder 2FA kiezen, met zoeken en in pagina's. */
    private void kiesItem(WachtwoordOtp.Voorstel v, String begin) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Bij welk item?", "Which item?"), this::controle);
        EditText z = a.invoer(p, tr("Zoeken", "Search"), begin, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, false, 100);
        z.setSingleLine(true);
        LinearLayout onder = new LinearLayout(a);
        onder.setOrientation(LinearLayout.VERTICAL);
        p.addView(onder, new LinearLayout.LayoutParams(-1, -2));
        Runnable[] vul = new Runnable[1];
        vul[0] = () -> {
            if (a.kluis == null) return;
            onder.removeAllViews();
            List<WachtwoordKluis.Item> l = new ArrayList<>();
            for (WachtwoordKluis.Item i : a.kluis.items)
                if (i.totp.isEmpty() && WachtwoordKluis.LOGIN.equals(i.soort) && WachtwoordKluis.past(i, z.getText().toString())) l.add(i);
            if (l.isEmpty()) { a.label(onder, tr("Geen logins zonder 2FA gevonden.", "No logins without 2FA found."), 15, a.muted); return; }
            int g = Math.min(10, a.perPagina());
            itemPag = LijstPagina.klem(itemPag, l.size(), g);
            LinearLayout c = a.kaart(onder, null);
            for (WachtwoordKluis.Item i : LijstPagina.deel(l, itemPag, g))
                a.naarRij(c, naam(i), i.gebruiker.isEmpty() ? tr("Zonder gebruikersnaam", "No username") : WachtwoordLijst.kort(i.gebruiker, 120), () -> { v.mee = true; v.bij = i.id; controle(); });
            View pb = LijstPagina.balk(a, itemPag, l.size(), g, a.ink, a.muted, a.primary, a.onPrimary, a.en, nr -> { itemPag = nr; vul[0].run(); });
            if (pb != null) onder.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        };
        z.addTextChangedListener(new WachtwoordenActivity.NaTypen(() -> { itemPag = 0; vul[0].run(); }));
        vul[0].run();
    }

    // ---------- bij een item in de Wachtwoordkluis ----------

    /** Onder de inloggegevens: 2FA toevoegen (als het er niet is) en de herstelcodes van de website. */
    void bijItem(LinearLayout p, WachtwoordKluis.Item i) {
        LinearLayout c = a.kaart(p, tr("Tweestapsverificatie", "Two-step verification"));
        if (i.totp.isEmpty()) a.naarRij(c, tr("2FA toevoegen", "Add 2FA"), tr("Scan de QR-code van de website", "Scan the website's QR code"), () -> toevoegenBij(i.id));
        a.naarRij(c, tr("Herstelcodes van de website", "Recovery codes from the website"), codesTekst(i.codes), () -> siteCodes(i.id, () -> a.detail(i.id)));
    }

    String codesTekst(String codes) {
        int n = WachtwoordKluis.codeRegels(codes).size(), over = WachtwoordKluis.codesOver(codes);
        return n == 0 ? tr("Nog niet bewaard", "Not saved yet") : over + tr(" van ", " of ") + n + tr(" nog te gebruiken", " left to use");
    }

    private void toevoegenBij(String id) {
        List<String> namen = new ArrayList<>();
        List<Runnable> doe = new ArrayList<>();
        namen.add(tr("QR-code scannen", "Scan QR code")); doe.add(() -> scan(false, g -> zetBij(id, g)));
        namen.add(tr("QR-code uit een foto of schermafbeelding", "QR code from a photo or screenshot")); doe.add(() -> scan(true, g -> zetBij(id, g)));
        namen.add(tr("Sleutel intypen of plakken", "Type or paste a key")); doe.add(() -> a.bewerk(id));
        kiesUit(tr("2FA toevoegen", "Add 2FA"), namen, doe);
    }

    private void zetBij(String id, WachtwoordOtp.Gelezen g) {
        if (!open()) return;
        WachtwoordOtp.Account ac = een(g);
        WachtwoordKluis.Item i = a.kluis.zoek(id);
        if (ac == null || i == null || !i.totp.isEmpty()) return;
        String ander = "";
        for (WachtwoordKluis.Item x : a.kluis.items) if (!x.totp.isEmpty() && WachtwoordOtp.zelfde(x.totp, ac.totp)) ander = naam(x);
        Runnable doe = () -> {
            if (!open()) return;
            WachtwoordKluis.Item nu = a.kluis.zoek(id);
            if (nu == null) { a.lijst(""); return; }
            WachtwoordKluis.Item n = nu.kopie();
            n.totp = ac.totp;
            if (n.gebruiker.isEmpty() && nu.bron.isEmpty()) n.gebruiker = ac.gebruiker;
            a.kluis.bewaar(n, System.currentTimeMillis());
            a.opslaan();
            a.detail(id);
            a.toast(tr("2FA toegevoegd. Vul de code in op de website om het af te maken.", "2FA added. Enter the code on the website to finish."));
        };
        boolean anderNaam = !ac.gebruiker.isEmpty() && !i.gebruiker.isEmpty() && !ac.gebruiker.equalsIgnoreCase(i.gebruiker.trim());
        if (ander.isEmpty() && !anderNaam) { doe.run(); return; }
        new AlertDialog.Builder(a).setTitle(tr("Hoort deze code bij ", "Does this code belong to ") + naam(i) + "?")
                .setMessage(!ander.isEmpty() ? tr("Deze sleutel staat al bij ", "This key is already with ") + ander + "."
                        : tr("De QR-code is voor ", "The QR code is for ") + WachtwoordLijst.kort(ac.naam, 120) + " (" + WachtwoordLijst.kort(ac.gebruiker, 120) + ")" + tr(", dit item voor ", ", this item for ") + WachtwoordLijst.kort(i.gebruiker, 120) + ".")
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Toch toevoegen", "Add anyway"), (d, w) -> doe.run()).show();
    }

    /** De herstelcodes die de website gaf: bekijken, kopiëren, afstrepen en aanpassen. */
    private void siteCodes(String id, Runnable terug) {
        if (!open()) return;
        WachtwoordKluis.Item i = a.kluis.zoek(id);
        if (i == null) { a.lijst(""); return; }
        LinearLayout p = a.instScherm(tr("Herstelcodes", "Recovery codes"), terug);
        a.label(p, naam(i), 16, a.ink).setTypeface(Typeface.DEFAULT_BOLD);
        List<String> l = WachtwoordKluis.codeRegels(i.codes);
        a.label(p, l.isEmpty() ? tr("Veel websites geven bij tweestapsverificatie eenmalige herstelcodes. Bewaar ze hier; ze gaan ook mee in je herstelbestand.",
                "Many websites give one-time recovery codes with two-step verification. Save them here; they are also included in your recovery file.")
                : tr("Tik op een code om hem te kopiëren; vink hem aan als je hem gebruikt hebt.", "Tap a code to copy it; tick it once you have used it."), 14, a.muted);
        if (!l.isEmpty()) {
            if (!id.equals(codesVan)) { codesVan = id; codesPag = 0; }
            int g = Math.min(10, a.perPagina());
            codesPag = LijstPagina.klem(codesPag, l.size(), g);
            LinearLayout c = a.kaart(p, codesTekst(i.codes));
            for (int n = codesPag * g; n < Math.min(l.size(), (codesPag + 1) * g); n++) {
                final int nr = n;
                boolean op = l.get(n).startsWith(WachtwoordKluis.GEBRUIKT);
                String code = op ? l.get(n).substring(WachtwoordKluis.GEBRUIKT.length()) : l.get(n);
                LinearLayout r = new LinearLayout(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setMinimumHeight(a.dp(48));
                TextView t = new TextView(a);
                t.setText(WachtwoordLijst.kort(code, 200));
                t.setTextSize(a.maat(17)); t.setTypeface(Typeface.MONOSPACE); t.setTextColor(op ? a.muted : a.ink);
                if (op) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                t.setMinHeight(a.dp(48)); t.setGravity(Gravity.CENTER_VERTICAL);
                t.setBackground(rimpel());
                if (Build.VERSION.SDK_INT >= 34) t.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
                t.setOnClickListener(v -> { if (open()) WachtwoordLijst.kopieer(a, a.stijl(), code, true); });
                r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                CheckBox v = new CheckBox(a);
                v.setText(tr("Gebruikt", "Used")); v.setTextColor(a.muted); v.setMinHeight(a.dp(48)); v.setChecked(op);
                v.setOnCheckedChangeListener((b, aan) -> {
                    if (!open()) return;
                    if (a.kluis.codeGebruikt(id, nr, aan)) a.opslaan();
                    a.h.post(() -> siteCodes(id, terug));
                });
                r.addView(v);
                c.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
            View pb = LijstPagina.balk(a, codesPag, l.size(), g, a.ink, a.muted, a.primary, a.onPrimary, a.en, nr -> { codesPag = nr; siteCodes(id, terug); });
            if (pb != null) p.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        }
        a.actie(p, l.isEmpty() ? tr("Herstelcodes invullen", "Enter recovery codes") : tr("Aanpassen of nieuwe plakken", "Edit or paste new ones"), l.isEmpty(), () -> siteCodesBewerk(id, terug));
    }

    private void siteCodesBewerk(String id, Runnable terug) {
        if (!open()) return;
        WachtwoordKluis.Item i = a.kluis.zoek(id);
        if (i == null) { a.lijst(""); return; }
        LinearLayout p = a.instScherm(tr("Herstelcodes", "Recovery codes"), () -> siteCodes(id, terug));
        a.houdVast();
        EditText e = a.invoer(p, tr("Plak de codes van de website, één per regel", "Paste the codes from the website, one per line"), i.codes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, false, WachtwoordKluis.MAX_CODES);
        e.setMinLines(6); e.setMaxLines(12); e.setGravity(Gravity.TOP | Gravity.START);
        a.label(p, tr("Een regel die met ✓ begint telt als gebruikt.", "A line starting with ✓ counts as used."), 13, a.muted);
        a.actie(p, tr("Bewaren", "Save"), true, () -> {
            if (!open()) return;
            if (a.kluis.zetCodes(id, e.getText().toString(), System.currentTimeMillis())) a.opslaan();
            siteCodes(id, terug);
        });
    }

    // ---------- eigen herstelcodes en het herstelbestand ----------

    private SharedPreferences prefs() { return WachtwoordInstellingen.prefs(a); }

    /** Eén regel boven de lijst als er iets te doen is voor als de telefoon weg is; "" = alles in orde. */
    private String herstelLetOp() {
        if (!WachtwoordHerstel.goedeStaat(a.kluis.herstel)) return tr("Telefoon kwijt? Maak herstelcodes, dan kom je altijd bij je codes", "Phone lost? Create recovery codes, so you can always get to your codes");
        SharedPreferences s = prefs();
        String fout = s.getString(WachtwoordHerstelMap.FOUT, "");
        long vuil = s.getLong(WachtwoordHerstelMap.VUIL, 0);
        if ("map".equals(fout) || "toegang".equals(fout) || !fout.isEmpty() && System.currentTimeMillis() - vuil > 24 * 3600_000L)
            return tr("Je herstelbestand is niet bijgewerkt", "Your recovery file is not up to date");
        if (!s.getString(WachtwoordHerstelMap.OPZIJ, "").isEmpty()) return tr("Er staat nog een ander herstelbestand in je backup-map", "There is another recovery file in your backup folder");
        if (s.getBoolean(WachtwoordHerstelMap.HERNOEMD, false)) return tr("Je herstelbestand heeft een andere naam gekregen", "Your recovery file has a new name");
        if (s.getLong(WachtwoordHerstelMap.T, 0) > 0 && !WachtwoordHerstelMap.online(a) && s.getLong(WachtwoordHerstelMap.LOS, 0) == 0)
            return tr("Je herstelbestand staat alleen op deze telefoon", "Your recovery file is only on this phone");
        return "";
    }

    void herstel(String melding) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Telefoon kwijt", "Phone lost"), () -> a.lijst(""));
        if (!melding.isEmpty()) a.label(p, melding, 15, a.ink).setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        boolean goed = WachtwoordHerstel.goedeStaat(a.kluis.herstel);
        boolean map = DoelMap.destUri(a) != null;
        String opzij = prefs().getString(WachtwoordHerstelMap.OPZIJ, "");
        if (!goed) {
            if (!opzij.isEmpty()) a.naarRij(a.kaart(p, null), tr("Ander herstelbestand gevonden", "Another recovery file found"), WachtwoordLijst.kort(opzij, 120), () -> anderBestand(opzij));
            if (prefs().getLong(WachtwoordHerstelMap.T, 0) > 0 && prefs().getString(WachtwoordHerstelMap.UIT, "").isEmpty())
                a.label(p, tr("Je herstelcodes staan niet meer in deze kluis, bijvoorbeeld na het terugzetten van een oudere back-up. Het herstelbestand in je backup-map is blijven staan, maar wordt niet meer bijgewerkt.",
                        "Your recovery codes are no longer in this vault, for example after restoring an older backup. The recovery file in your backup folder is still there, but is no longer updated."), 14, a.sterkteKleur(0));
            a.label(p, tr("Met herstelcodes kom je bij je eenmalige codes als je telefoon weg of kapot is:", "With recovery codes you can get to your one-time codes if your phone is lost or broken:"), 15, a.ink);
            a.label(p, tr("1. Je schrijft een paar herstelcodes op en bewaart ze thuis.\n2. Tools zet een versleuteld herstelbestand in je backup-map en houdt het vanzelf bij.\n3. Telefoon kwijt? Download dat bestand op een computer, open het in de browser en vul één herstelcode in.",
                    "1. You write down a few recovery codes and keep them at home.\n2. Tools puts an encrypted recovery file in your backup folder and keeps it up to date.\n3. Phone lost? Download that file on a computer, open it in the browser and enter one recovery code."), 15, a.ink);
            a.label(p, tr("In het bestand staan alleen je 2FA-sleutels, de herstelcodes van websites, en de namen erbij. Geen wachtwoorden.",
                    "The file only holds your 2FA keys, the recovery codes from websites, and their names. No passwords."), 14, a.muted);
            if (!map) a.label(p, tr("Er is nog geen backup-map. Kies er bij voorkeur een in Google Drive, OneDrive of Nextcloud: een map op deze telefoon ben je ook kwijt.",
                    "There is no backup folder yet. Preferably choose one in Google Drive, OneDrive or Nextcloud: a folder on this phone is lost too."), 14, a.sterkteKleur(2));
            if (!map) a.actie(p, tr("Backup-map kiezen", "Choose backup folder"), false, this::kiesMap);
            a.actie(p, tr("Herstelcodes maken", "Create recovery codes"), true, this::maakCodes);
            a.actie(p, tr("Een herstelbestand openen", "Open a recovery file"), false, this::kiesHerstelbestand);
            return;
        }
        SharedPreferences s = prefs();
        long t = s.getLong(WachtwoordHerstelMap.T, 0), los = s.getLong(WachtwoordHerstelMap.LOS, 0), vuil = s.getLong(WachtwoordHerstelMap.VUIL, 0);
        String waarom = WachtwoordHerstelMap.waarom(a);
        LinearLayout c = a.kaart(p, tr("Herstelbestand", "Recovery file"));
        TextView st = a.veld(c, tr("In je backup-map", "In your backup folder"), t == 0 ? tr("Nog niet bewaard", "Not saved yet")
                : tr("Bijgewerkt ", "Updated ") + Regio.fmt(a, "dd-MM-yyyy HH:mm", t) + (vuil > 0 ? tr(", er zijn nieuwere wijzigingen", ", there are newer changes") : ""), 16);
        if (t == 0 || vuil > 0) st.setTextColor(a.sterkteKleur(2));
        a.label(c, WachtwoordHerstelMap.DIR + "/" + WachtwoordHerstelMap.naam(a), 13, a.muted);
        if (WachtwoordHerstelMap.vorigeSet(a, a.kluis.herstel)) a.label(c, tr("Dit bestand gaat nog open met je vorige herstelcodes. Gooi die niet weg voordat het is bijgewerkt.",
                "This file still opens with your previous recovery codes. Do not throw those away until it has been updated."), 14, a.sterkteKleur(0));
        if (!waarom.isEmpty()) a.label(c, waarom, 14, a.sterkteKleur(0));
        else if (!WachtwoordHerstelMap.online(a)) a.label(c, los > 0 ? tr("Je backup-map staat op deze telefoon. Je bewaarde ook een kopie ergens anders op ", "Your backup folder is on this phone. You also saved a copy elsewhere on ") + a.datum(los) + "."
                : tr("Je backup-map staat op deze telefoon: ben je die kwijt, dan is het bestand ook weg. Kies een map in de cloud of bewaar ook ergens anders een kopie.",
                "Your backup folder is on this phone: if you lose it, the file is gone too. Choose a folder in the cloud or save a copy elsewhere."), 14, a.sterkteKleur(2));
        else a.label(c, tr("Zorg dat je zonder deze telefoon bij die map kunt: bewaar ook de herstelcodes van dat account op papier.",
                "Make sure you can reach that folder without this phone: keep the recovery codes of that account on paper too."), 14, a.muted);
        if (!map || !waarom.isEmpty()) a.naarRij(c, tr("Backup-map kiezen", "Choose backup folder"), map ? tr("De map opnieuw kiezen", "Choose the folder again") : tr("Nog geen map", "No folder yet"), this::kiesMap);
        if (!opzij.isEmpty()) a.naarRij(c, tr("Ander herstelbestand gevonden", "Another recovery file found"), WachtwoordLijst.kort(opzij, 120), () -> anderBestand(opzij));
        if (s.getBoolean(WachtwoordHerstelMap.HERNOEMD, false)) a.naarRij(c, tr("Nieuwe bestandsnaam", "New file name"), tr("Pas de naam op je papier aan", "Change the name on your paper"), this::nieuweNaam);
        a.naarRij(c, tr("Nu bijwerken", "Update now"), tr("Gaat vanzelf na elke wijziging", "Happens by itself after every change"), () -> nuBijwerken(null));
        a.naarRij(c, tr("Ook ergens anders bewaren", "Save a copy elsewhere"), los == 0 ? tr("Bijvoorbeeld op een USB-stick", "For example on a USB stick") : tr("Laatst op ", "Last on ") + a.datum(los), this::bewaarElders);
        c = a.kaart(p, tr("Herstelcodes", "Recovery codes"));
        int n = WachtwoordHerstel.aantal(a.kluis.herstel);
        a.naarRij(c, tr("Een code controleren", "Check a code"), n + tr(" codes, gemaakt op ", " codes, created on ") + a.datum(a.kluis.herstel.optLong("t")), () -> controleer(""));
        a.naarRij(c, tr("Nieuwe codes maken", "Create new codes"), tr("De oude gelden dan niet meer voor het nieuwe bestand", "The old ones no longer work for the new file"), this::maakCodes);
        a.naarRij(c, tr("Herstelbestand openen", "Open a recovery file"), tr("Accounts uit een bestand terugzetten", "Restore accounts from a file"), this::kiesHerstelbestand);
        a.naarRij(c, tr("Uitzetten", "Turn off"), tr("Codes ongeldig maken en het bestand weghalen", "Invalidate the codes and remove the file"), this::zetUit);
    }

    /** Twee telefoons met dezelfde backup-map: het bestand van deze telefoon heet nu anders dan op het papier staat. */
    private void nieuweNaam() {
        new AlertDialog.Builder(a).setTitle(tr("Nieuwe bestandsnaam", "New file name"))
                .setMessage(tr("Een andere telefoon bewaart zijn herstelbestand in dezelfde backup-map. Dat van deze telefoon heet nu \"", "Another phone saves its recovery file in the same backup folder. The file of this phone is now called \"")
                        + WachtwoordHerstelMap.naam(a) + tr("\". Schrijf die naam bij je herstelcodes. De codes zelf blijven gelden.", "\". Write that name next to your recovery codes. The codes themselves stay valid."))
                .setPositiveButton(tr("Opgeschreven", "Written down"), (d, w) -> { prefs().edit().remove(WachtwoordHerstelMap.HERNOEMD).apply(); herstel(""); })
                .setNegativeButton(tr("Later", "Later"), null).show();
    }

    /** Er stond een herstelbestand met iets wat deze kluis niet heeft: openen, of laten staan. */
    private void anderBestand(String naam) {
        new AlertDialog.Builder(a).setTitle(tr("Ander herstelbestand", "Another recovery file"))
                .setMessage(tr("In je backup-map stond een herstelbestand met accounts die niet in deze kluis staan, of van een andere telefoon. Tools heeft het bewaard als \"",
                        "Your backup folder held a recovery file with accounts that are not in this vault, or from another phone. Tools kept it as \"") + naam
                        + tr("\". Open het met een van de herstelcodes die erbij horen om die accounts toe te voegen.", "\". Open it with one of its recovery codes to add those accounts."))
                .setNegativeButton(tr("Niet nodig", "Not needed"), (d, w) -> { prefs().edit().remove(WachtwoordHerstelMap.OPZIJ).apply(); herstel(""); })
                .setPositiveButton(tr("Openen", "Open"), (d, w) -> { if (open()) kiesHerstelbestand(); }).show();
    }

    /** Nieuwe codes op het scherm; pas na bevestigen gelden ze (en vervalt de oude set). */
    private void maakCodes() {
        if (!open()) return;
        List<String> codes = WachtwoordHerstel.nieuweCodes(WachtwoordInstellingen.lees(a, WachtwoordInstellingen.AUTH_CODES), new SecureRandom());
        LinearLayout p = a.instScherm(tr("Schrijf deze codes op", "Write down these codes"), () -> nietBewaard());
        nieuw = codes;
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        a.wacht();
        a.label(p, tr("Eén code is genoeg om je herstelbestand te openen. Je ziet ze alleen nu. Bewaar ze op papier, niet op deze telefoon en niet bij het bestand.",
                "One code is enough to open your recovery file. You only see them now. Keep them on paper, not on this phone and not next to the file."), 15, a.ink);
        LinearLayout c = a.kaart(p, null);
        for (int i = 0; i < codes.size(); i++) {
            TextView t = a.label(c, (i + 1) + ".  " + codes.get(i), 16, a.ink);
            t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            t.setPadding(0, a.dp(7), 0, a.dp(7));
            if (Build.VERSION.SDK_INT >= 34) t.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        }
        a.rij(p, a.knop(tr("Afdrukken", "Print"), false, () -> druk(codes)), a.knop(tr("Kopiëren", "Copy"), false,
                () -> { if (open()) WachtwoordLijst.kopieer(a, a.stijl(), TextUtils.join("\n", codes), true); }));
        CheckBox v = new CheckBox(a);
        v.setText(tr("Ik heb de codes op papier", "I have the codes on paper"));
        v.setTextColor(a.ink); v.setTextSize(16); v.setMinHeight(a.dp(56));
        p.addView(v);
        Button klaar = a.actie(p, tr("Klaar", "Done"), true, () -> bewaarCodes(codes));
        klaar.setEnabled(false); klaar.setAlpha(0.5f);
        v.setOnCheckedChangeListener((b, aan) -> { klaar.setEnabled(aan); klaar.setAlpha(aan ? 1f : 0.5f); });
        a.label(p, a.kluis.herstel == null ? tr("De codes gelden pas als je op Klaar tikt.", "The codes only count once you tap Done.")
                : tr("Pas als je op Klaar tikt gelden deze codes. Gooi de vorige pas weg als Tools zegt dat je herstelbestand is bijgewerkt; oude kopieën blijven ermee te openen.",
                "Only when you tap Done do these codes count. Throw the previous ones away only once Tools says your recovery file is up to date; old copies can still be opened with them."), 13, a.muted);
    }

    private void nietBewaard() {
        new AlertDialog.Builder(a).setTitle(tr("Stoppen zonder deze codes?", "Stop without these codes?"))
                .setMessage(tr("De codes op dit scherm gaan dan niet gelden.", "The codes on this screen will then not count."))
                .setNegativeButton(tr("Verder opschrijven", "Keep writing"), null)
                .setPositiveButton(tr("Stoppen", "Stop"), (d, w) -> herstel("")).show();
    }

    private void bewaarCodes(List<String> codes) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Herstelcodes", "Recovery codes"), () -> { });
        a.label(p, tr("Even geduld, je herstelcodes worden ingesteld…", "One moment, setting up your recovery codes…"), 16, a.ink);
        final int nr = scherm;
        new Thread(App.veilig(() -> {
            final JSONObject s;
            try { s = WachtwoordHerstel.staat(codes, System.currentTimeMillis(), new SecureRandom()); }
            catch (Exception e) { throw new IllegalStateException(e.getClass().getSimpleName()); }
            a.h.post(() -> {
                if (scherm != nr || !open()) return;
                final JSONObject vorige = a.kluis.herstel;
                a.kluis.herstel = s;
                a.opslaan();
                App.log(app(), "WACHTWOORDEN", "herstelcodes: " + codes.size() + " gemaakt");
                nuBijwerken(() -> {
                    if (a.kluis.herstel != s) return; // intussen koos Rene al iets anders
                    a.kluis.herstel = vorige;
                    a.opslaan();
                    herstel(tr("De nieuwe herstelcodes gelden niet: je kluis kon niet worden bewaard. Gooi ze weg en houd je vorige codes.",
                            "The new recovery codes do not count: your vault could not be saved. Throw them away and keep your previous codes."));
                });
            });
        }, () -> a.h.post(() -> { if (scherm == nr) herstel(tr("Dat is niet gelukt. Probeer het opnieuw.", "That did not work. Try again.")); })), "herstelcodes").start();
    }

    /** Schrijft het herstelbestand nu en toont daarna de stand; {@code nietBewaard} = de kluis zelf kwam niet op schijf. */
    private void nuBijwerken(Runnable nietBewaard) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Telefoon kwijt", "Phone lost"), () -> a.lijst(""));
        a.label(p, tr("Het herstelbestand wordt bewaard…", "Saving the recovery file…"), 16, a.ink);
        final int nr = scherm;
        final Context app = app();
        final String zout = a.kluis.herstel == null ? null : a.kluis.herstel.optString("zout");
        new Thread(Doorwerken.door("herstelbestand", () -> {
            // Eerst moet de nieuwste kluis op schijf staan.
            for (int i = 0; i < 300 && a.bewaart(); i++) try { Thread.sleep(100); } catch (InterruptedException e) { break; }
            int uit = WachtwoordHerstelMap.MISLUKT;
            try { uit = WachtwoordHerstelMap.bijwerken(app, true, zout); } catch (Throwable e) { App.log(app, "WACHTWOORDEN", "herstelbestand: niet gelukt (" + e.getClass().getSimpleName() + ")"); }
            final int u = uit;
            a.h.post(() -> {
                if (u == WachtwoordHerstelMap.NIET_BEWAARD && nietBewaard != null && a.nogOpen()) { nietBewaard.run(); return; }
                if (scherm != nr) return;
                boolean bewaard = u != WachtwoordHerstelMap.NIET_BEWAARD && (u != WachtwoordHerstelMap.GOED || WachtwoordHerstelMap.vanNu(a, a.kluis));
                herstel(u == WachtwoordHerstelMap.GOED && bewaard ? tr("Je herstelbestand is van nu.", "Your recovery file is up to date.")
                        : !bewaard ? tr("Je laatste wijzigingen zijn nog niet bewaard en staan nog niet in het herstelbestand.", "Your latest changes have not been saved yet and are not in the recovery file yet.") : "");
            });
        }), "herstelbestand-nu").start();
    }

    private void controleer(String melding) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Code controleren", "Check a code"), () -> herstel(""));
        a.label(p, tr("Typ een van je opgeschreven codes over. Zo weet je dat hij klopt.", "Type one of the codes you wrote down. That way you know it is right."), 15, a.ink);
        EditText e = codeVeld(p);
        TextView m = a.label(p, melding, 15, a.ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        a.actie(p, tr("Controleren", "Check"), true, () -> {
            if (!open()) return;
            String code = e.getText().toString();
            if (!WachtwoordHerstel.goed(code)) { m.setText(tikfout()); return; }
            m.setText(tr("Even kijken…", "Checking…"));
            final JSONObject s = a.kluis.herstel;
            final int nr = scherm;
            new Thread(App.veilig(() -> {
                int n = WachtwoordHerstel.welke(s, code);
                a.h.post(() -> { if (scherm == nr) m.setText(n < 0 ? tr("Deze code hoort niet bij je huidige herstelcodes. Is het er een van een oudere lijst?", "This code is not one of your current recovery codes. Is it from an older list?")
                        : tr("Klopt: dit is code ", "Right: this is code ") + (n + 1) + "."); });
            }), "herstelcode").start();
        });
    }

    private String tikfout() { return tr("Er zit een tikfout in deze code. Hij heeft 24 letters en cijfers.", "There is a typo in this code. It has 24 letters and digits."); }

    private EditText codeVeld(LinearLayout p) {
        EditText e = a.invoer(p, tr("Herstelcode", "Recovery code"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, false, 60);
        e.setSingleLine(true);
        e.setTypeface(Typeface.MONOSPACE);
        e.setHint("XXXX-XXXX-XXXX-XXXX-XXXX-XXXX");
        e.setHintTextColor(a.muted);
        return e;
    }

    private void zetUit() {
        new AlertDialog.Builder(a).setTitle(tr("Herstelcodes uitzetten?", "Turn off recovery codes?"))
                .setMessage(tr("Tools haalt het herstelbestand uit je backup-map en houdt het niet meer bij. Kopieën die je zelf ergens anders bewaarde of die in een eerdere backup-map staan, blijven bestaan.",
                        "Tools removes the recovery file from your backup folder and no longer updates it. Copies you saved elsewhere or that are in an earlier backup folder remain."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Uitzetten", "Turn off"), (d, w) -> {
                    if (!open()) return;
                    String set = "";
                    try { set = WachtwoordHerstelMap.set(a.kluis.herstel); } catch (Exception ignored) { }
                    prefs().edit().putString(WachtwoordHerstelMap.UIT, set).commit(); // zeker op schijf vóór de kluis zonder codes: anders blijft het bestand na een herstart staan
                    a.kluis.herstel = null;
                    a.opslaan();
                    App.log(app(), "WACHTWOORDEN", "herstelcodes: uitgezet");
                    a.lijst(tr("Herstelcodes staan uit.", "Recovery codes are off."));
                }).show();
    }

    private void kiesMap() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        a.weg(i, x -> {
            if (x.getData() == null) return;
            String fout = DoelMap.kies(a, x.getData());
            if (!fout.isEmpty()) { herstel(nl.rene.kern.Taal.tx(a, fout)); return; }
            if (a.kluis.herstel == null) herstel(tr("Backup-map gekozen.", "Backup folder chosen.")); else nuBijwerken(null);
        });
    }

    private void bewaarElders() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/html").putExtra(Intent.EXTRA_TITLE, WachtwoordHerstelMap.NAAM);
        a.weg(i, x -> {
            final Uri u = x.getData();
            if (u == null || a.kluis.herstel == null) return;
            final JSONObject s = a.kluis.herstel;
            final JSONArray inhoud;
            try { inhoud = WachtwoordHerstel.inhoud(a.kluis); } catch (Exception e) { herstel(tr("Bewaren lukte niet.", "Saving failed.")); return; }
            final Context app = app();
            final int nr = scherm;
            new Thread(Doorwerken.door("herstelbestand", () -> {
                boolean ok = false;
                try (OutputStream o = app.getContentResolver().openOutputStream(u, "wt")) {
                    if (o != null) { o.write(WachtwoordHerstelMap.pagina(app, s, inhoud, System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8)); o.flush(); ok = true; }
                } catch (Throwable e) { App.log(app, "WACHTWOORDEN", "herstelbestand elders: niet gelukt (" + e.getClass().getSimpleName() + ")"); }
                if (ok) WachtwoordInstellingen.prefs(app).edit().putLong(WachtwoordHerstelMap.LOS, System.currentTimeMillis()).apply();
                final boolean goed = ok;
                a.h.post(() -> { if (scherm == nr) herstel(goed ? tr("Kopie bewaard. Deze kopie wordt niet vanzelf bijgewerkt.", "Copy saved. This copy is not updated by itself.") : tr("Bewaren lukte niet.", "Saving failed.")); });
            }), "herstelbestand-elders").start();
        });
    }

    // ---------- terugzetten uit een herstelbestand ----------

    private void kiesHerstelbestand() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/html", "application/xhtml+xml", "application/octet-stream", "text/plain"});
        Uri map = DoelMap.destUri(a);
        if (map != null) try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUriUsingTree(map, DocumentsContract.getTreeDocumentId(map))); } catch (Exception ignored) { }
        a.weg(i, x -> {
            final Uri u = x.getData();
            if (u == null) return;
            final String naam = bestandsnaam(u);
            LinearLayout p = a.instScherm(tr("Herstelbestand", "Recovery file"), () -> a.lijst(""));
            a.label(p, tr("Bestand lezen…", "Reading the file…"), 16, a.ink);
            final int nr = scherm;
            final Context app = app();
            new Thread(App.veilig(() -> {
                JSONObject g = null;
                try (InputStream in = app.getContentResolver().openInputStream(u)) {
                    if (in != null) g = WachtwoordHerstel.uitPagina(new String(WachtwoordHerstelMap.leesMax(in), StandardCharsets.UTF_8));
                } catch (Exception e) { App.log(app, "WACHTWOORDEN", "herstelbestand openen: niet gelukt (" + e.getClass().getSimpleName() + ")"); }
                final JSONObject ge = g;
                a.h.post(() -> { if (scherm == nr) vraagCode(ge, naam); });
            }, () -> a.h.post(() -> { if (scherm == nr) vraagCode(null, ""); })), "herstelbestand-lees").start();
        });
    }

    private String bestandsnaam(Uri u) {
        try (android.database.Cursor c = a.getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            return c != null && c.moveToFirst() && c.getString(0) != null ? c.getString(0) : "";
        } catch (Exception e) { return ""; }
    }

    private void vraagCode(JSONObject g, String naam) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Herstelbestand", "Recovery file"), () -> a.lijst(""));
        if (g == null || WachtwoordHerstel.nieuwer(g)) {
            a.label(p, g == null ? tr("Dit is geen herstelbestand van de Authenticator van Tools.", "This is not a recovery file from the Tools Authenticator.")
                    : tr("Dit herstelbestand is van een nieuwere versie van Tools. Werk Tools eerst bij.", "This recovery file is from a newer version of Tools. Update Tools first."), 16, a.ink);
            a.actie(p, tr("Ander bestand kiezen", "Choose another file"), true, this::kiesHerstelbestand);
            return;
        }
        a.houdVast();
        a.label(p, tr("Vul een van de herstelcodes in die je bij dit bestand opschreef. Je accounts komen erbij; wat er al staat blijft zoals het is.",
                "Enter one of the recovery codes you wrote down for this file. Your accounts are added; what is already there stays as it is."), 15, a.ink);
        EditText e = codeVeld(p);
        TextView m = a.label(p, "", 15, a.ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        a.actie(p, tr("Openen en terugzetten", "Open and restore"), true, () -> {
            if (!open()) return;
            String code = e.getText().toString();
            if (!WachtwoordHerstel.goed(code)) { m.setText(tikfout()); return; }
            m.setText(tr("Even kijken…", "Checking…"));
            final int nr = scherm;
            new Thread(App.veilig(() -> {
                final JSONObject o = WachtwoordHerstel.open(g, code);
                a.h.post(() -> {
                    if (scherm != nr || !open()) return;
                    if (o == null) { m.setText(tr("Deze code past niet bij dit bestand, of het bestand is beschadigd.", "This code does not fit this file, or the file is damaged.")); return; }
                    int[] n = WachtwoordHerstel.terug(a.kluis, o.optJSONArray("items"), System.currentTimeMillis());
                    if (n[0] + n[1] > 0) a.opslaan();
                    if (n[3] == 0 && naam.equals(prefs().getString(WachtwoordHerstelMap.OPZIJ, ""))) prefs().edit().remove(WachtwoordHerstelMap.OPZIJ).apply();
                    App.log(app(), "WACHTWOORDEN", "herstelbestand teruggezet: " + n[0] + " nieuw, " + n[1] + " aangevuld, " + n[2] + " al aanwezig");
                    a.lijst(n[0] + tr(" accounts teruggezet, ", " accounts restored, ") + n[1] + tr(" aangevuld, ", " completed, ") + n[2] + tr(" stonden er al.", " were already there.")
                            + (n[3] > 0 ? " " + n[3] + tr(" pasten er niet (helemaal) bij: er is geen ruimte meer.", " did not fit (completely): there is no room left.") : ""));
                });
            }, () -> a.h.post(() -> { if (scherm == nr) m.setText(tr("Dat is niet gelukt. Probeer het opnieuw.", "That did not work. Try again.")); })), "herstelbestand-open").start();
        });
    }

    // ---------- instellingen ----------

    String instStand() { return WachtwoordHerstel.goedeStaat(a.kluis.herstel) ? tr("Herstelcodes staan aan", "Recovery codes are on") : tr("Nog geen herstelcodes", "No recovery codes yet"); }

    void instellingen(Runnable terug) {
        if (!open()) return;
        LinearLayout p = a.instScherm("Authenticator", terug);
        Runnable weer = () -> instellingen(terug);
        LinearLayout c = a.kaart(p, tr("Lijst", "List"));
        String[] tik = {tr("Code kopiëren", "Copy the code"), tr("Item openen", "Open the item")};
        a.keuze(c, tr("Een tik op een account", "Tapping an account"), WachtwoordInstellingen.AUTH_TIK, n -> tik[n], weer);
        a.schakel(c, tr("Codes verbergen", "Hide codes"), tr("Een tik toont de code 15 seconden en kopieert hem", "A tap shows the code for 15 seconds and copies it"), WachtwoordInstellingen.AUTH_VERBERG, null);
        String[] volg = {tr("Nooit", "Never"), tr("In de laatste 10 seconden", "In the last 10 seconds"), tr("Altijd", "Always")};
        a.keuze(c, tr("Volgende code tonen", "Show the next code"), WachtwoordInstellingen.AUTH_VOLGENDE, n -> volg[n], weer);
        String[] vo = {tr("Op naam", "By name"), tr("Favorieten eerst, dan op naam", "Favourites first, then by name"), tr("Nieuwste eerst", "Newest first")};
        a.keuze(c, tr("Volgorde", "Order"), WachtwoordInstellingen.AUTH_VOLGORDE, n -> vo[n], weer);
        c = a.kaart(p, tr("Telefoon kwijt", "Phone lost"));
        a.keuze(c, tr("Aantal herstelcodes bij een nieuwe lijst", "Number of recovery codes in a new list"), WachtwoordInstellingen.AUTH_CODES, n -> n + tr(" codes", " codes"), weer);
        a.naarRij(c, tr("Herstelcodes en herstelbestand", "Recovery codes and recovery file"), instStand(), () -> herstel(""));
        a.label(p, tr("Rijen per pagina, tekstgrootte, pictogram, vergrendelen en het klembord gelden voor de hele Wachtwoordkluis: die staan bij ⋯ → Alle wachtwoorden → ⋯ → Instellingen.",
                "Rows per page, text size, icon, locking and the clipboard apply to the whole Password vault: find them under ⋯ → All passwords → ⋯ → Settings."), 13, a.muted);
    }

    // ---------- afdrukken ----------

    private void druk(List<String> codes) {
        if (!open()) return;
        PrintManager pm = a.getSystemService(PrintManager.class);
        if (pm == null || !a.afdrukken()) { a.toast(tr("Afdrukken kan niet op deze telefoon.", "Printing is not available on this phone.")); return; }
        List<String> l = new ArrayList<>();
        l.add(tr("Herstelcodes Authenticator (Tools)", "Recovery codes Authenticator (Tools)"));
        l.add(a.datum(System.currentTimeMillis()));
        l.add("");
        for (int i = 0; i < codes.size(); i++) l.add((i + 1) + ".  " + codes.get(i));
        l.add("");
        l.add(tr("Telefoon kwijt? Open Authenticator/", "Phone lost? Open Authenticator/") + WachtwoordHerstelMap.naam(a) + tr(" uit je", " from your"));
        l.add(tr("backup-map in een browser en vul een van deze codes in.", "backup folder in a browser and enter one of these codes."));
        l.add(tr("Bewaar dit papier niet bij het bestand.", "Do not keep this paper with the file."));
        try { pm.print("Authenticator", new Vel(app(), l), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()); }
        catch (Exception e) { a.afdrukkenMislukt(); a.toast(tr("Afdrukken lukte niet.", "Printing failed.")); }
    }

    /** Eén vel met de herstelcodes; de tekst staat alleen in het geheugen (Android maakt er zelf een afdruktaak van). */
    static final class Vel extends PrintDocumentAdapter {
        private final Context c;
        private final List<String> regels;
        private PrintAttributes hoe;
        Vel(Context c, List<String> regels) { this.c = c; this.regels = regels; }
        @Override public void onLayout(PrintAttributes oud, PrintAttributes nu, CancellationSignal cs, LayoutResultCallback cb, Bundle b) {
            hoe = nu;
            if (cs.isCanceled()) { cb.onLayoutCancelled(); return; }
            cb.onLayoutFinished(new PrintDocumentInfo.Builder("authenticator.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(), !nu.equals(oud));
        }
        @Override public void onWrite(PageRange[] range, ParcelFileDescriptor doel, CancellationSignal cs, WriteResultCallback cb) {
            PrintedPdfDocument d = new PrintedPdfDocument(c, hoe);
            try (FileOutputStream o = new FileOutputStream(doel.getFileDescriptor())) {
                PdfDocument.Page pg = d.startPage(1);
                Canvas k = pg.getCanvas();
                Paint v = new Paint(Paint.ANTI_ALIAS_FLAG);
                float y = pg.getInfo().getContentRect().top + 60, x = pg.getInfo().getContentRect().left + 40;
                for (int i = 0; i < regels.size(); i++) {
                    boolean code = regels.get(i).matches("\\d+\\.  .*");
                    v.setTypeface(code ? Typeface.MONOSPACE : i == 0 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    v.setTextSize(i == 0 ? 18 : code ? 15 : 12);
                    k.drawText(regels.get(i), x, y, v);
                    y += code ? 28 : 20;
                }
                d.finishPage(pg);
                d.writeTo(o);
                cb.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Exception e) { cb.onWriteFailed(null); }
            finally { d.close(); }
        }
    }

    // ---------- de klok ----------

    /** Eén rij met een code. */
    static final class Rij {
        final Totp.Sleutel k;
        final TextView code, straks;
        final Ring ring;
        final boolean dicht;
        final int volgende;
        /** Bij verborgen codes: tot wanneer hij zichtbaar is (uptimeMillis). */
        long tot;
        Rij(Totp.Sleutel k, TextView code, TextView straks, Ring ring, boolean dicht, int volgende) {
            this.k = k; this.code = code; this.straks = straks; this.ring = ring; this.dicht = dicht; this.volgende = volgende;
        }
        void zet(WachtwoordenActivity a, long t) {
            boolean weg = dicht && SystemClock.uptimeMillis() >= tot;
            int s = Totp.over(k, t);
            code.setText(weg ? "••• •••" : Totp.leesbaar(Totp.code(k, t)));
            boolean v = !weg && (volgende == 2 || volgende == 1 && s <= 10);
            straks.setVisibility(v ? View.VISIBLE : View.GONE);
            if (v) straks.setText(a.tr("Hierna ", "Next ") + Totp.leesbaar(Totp.code(k, t + k.periode * 1000L)));
            ring.zet(s, k.periode);
        }
    }

    /** Werkt elke seconde alle codes op het scherm bij (tot het scherm verandert: token TIK). */
    static final class Klok implements Runnable {
        private final WachtwoordenActivity a;
        private final List<Rij> rijen;
        Klok(WachtwoordenActivity a, List<Rij> rijen) { this.a = a; this.rijen = rijen; }
        @Override public void run() {
            long t = System.currentTimeMillis();
            for (Rij r : rijen) r.zet(a, t);
            a.h.postAtTime(this, a.TIK, SystemClock.uptimeMillis() + 1000 - t % 1000);
        }
    }

    /** Hoe lang de code nog geldt: een cirkel die leegloopt met de seconden erin. */
    static final class Ring extends View {
        private final Paint verf = new Paint(Paint.ANTI_ALIAS_FLAG), tekst = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF vak = new android.graphics.RectF();
        private final int gewoon, bijna;
        private int s, periode = 30;
        Ring(Context c, int gewoon, int bijna, int dik) {
            super(c);
            this.gewoon = gewoon; this.bijna = bijna;
            verf.setStyle(Paint.Style.STROKE); verf.setStrokeWidth(dik);
            tekst.setTextAlign(Paint.Align.CENTER);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void zet(int s, int periode) { this.s = s; this.periode = Math.max(1, periode); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float d = verf.getStrokeWidth(), m = Math.min(getWidth(), getHeight());
            vak.set(d, d, m - d, m - d);
            int kleur = s <= 5 ? bijna : gewoon;
            verf.setColor(0x337F7F7F);
            c.drawOval(vak, verf);
            verf.setColor(kleur);
            c.drawArc(vak, -90, 360f * s / periode, false, verf);
            tekst.setColor(kleur); tekst.setTextSize(m * 0.36f);
            c.drawText(String.valueOf(s), vak.centerX(), vak.centerY() - (tekst.ascent() + tekst.descent()) / 2, tekst);
        }
    }
}
