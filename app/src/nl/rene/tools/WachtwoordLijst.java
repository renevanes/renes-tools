package nl.rene.tools;

import nl.rene.kern.LijstPagina;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Gedeelde weergave van een ontgrendelde wachtwoordkluis (KeePass en Bitwarden): zoeken, bekijken en kopiëren.
 * Alleen in het geheugen van het venster; het klembord wordt na de ingestelde tijd (WachtwoordInstellingen) weer leeggemaakt.
 */
final class WachtwoordLijst {
    private static Handler h;
    private static final Object KLEMBORD = new Object();
    private static long gekopieerd;

    /** Pas bij gebruik (zo blijft de zoekfunctie zonder Android te testen). */
    private static synchronized Handler H() {
        if (h == null) h = new Handler(Looper.getMainLooper());
        return h;
    }

    /** Eén login in het geheugen. */
    static final class Item {
        final String titel, gebruiker, wachtwoord, notitie;
        final List<String> websites;
        /** Waar het item vandaan komt (KeePass of Bitwarden), alleen in de gezamenlijke lijst; anders leeg. */
        String bron = "";
        /** Vaste id van het item in de bron (KeePass-UUID of Bitwarden-id), om bij bijwerken hetzelfde item terug te vinden. */
        String bronId = "";
        /** 2FA-sleutel (otpauth-adres of geheime sleutel), of leeg. */
        String totp = "";
        /** Map in de bron (groepen van KeePass, mappen van Bitwarden, met / ertussen), of leeg. */
        String map = "";
        /** Weet de bron de map? Een oudere Bitwarden-kopie niet: dan blijft de map zoals hij is. */
        boolean mapBekend = true;
        /** Favoriet in de bron (alleen voor een nieuw item). */
        boolean favoriet;
        Item(String titel, String gebruiker, String wachtwoord, String notitie, List<String> websites) {
            this.titel = titel == null ? "" : titel; this.gebruiker = gebruiker == null ? "" : gebruiker;
            this.wachtwoord = wachtwoord == null ? "" : wachtwoord; this.notitie = notitie == null ? "" : notitie;
            this.websites = websites == null ? Collections.<String>emptyList() : websites;
        }
    }

    /** Kleuren en teksten van het venster dat de lijst toont. */
    static final class Stijl {
        final int ink, muted, card, primary, onPrimary;
        final boolean en;
        Stijl(int ink, int muted, int card, int primary, int onPrimary, boolean en) {
            this.ink = ink; this.muted = muted; this.card = card; this.primary = primary; this.onPrimary = onPrimary; this.en = en;
        }
        String tr(String nl, String engels) { return en ? engels : nl; }
    }

    private final Activity a;
    private final Stijl s;
    private final String kop;
    private final Runnable vergrendel;
    private final List<Item> items;
    private final List<Item> zichtbaar = new ArrayList<>();
    private ViewGroup root;
    private String zoek = "";
    private TextView getoond;
    private int lijstPositie;
    /** De pagina (wens van Rene, 18-12-2026: geen lange lijsten; {@link LijstPagina}). */
    private int pag;

    WachtwoordLijst(Activity a, Stijl s, String kop, List<Item> items, Runnable vergrendel) {
        this.a = a; this.s = s; this.kop = kop; this.items = items; this.vergrendel = vergrendel;
    }

    /** Zuiver: zoeken in titel, gebruikersnaam en websites; meer woorden = alle woorden. */
    static boolean past(Item i, String vraag) {
        if (vraag == null || vraag.trim().isEmpty()) return true;
        StringBuilder b = new StringBuilder(i.titel).append('\n').append(i.gebruiker);
        for (String w : i.websites) b.append('\n').append(w);
        String hooi = b.toString().toLowerCase(Locale.ROOT);
        for (String woord : vraag.trim().toLowerCase(Locale.ROOT).split("\\s+")) if (!hooi.contains(woord)) return false;
        return true;
    }

    /** Wist wat getoond wordt (bij vergrendelen of uit beeld). */
    void wis() {
        verberg();
        if (root != null) root.removeAllViews();
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    private GradientDrawable vlak(int kleur) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(8)); d.setColor(kleur);
        return d;
    }

    private TextView label(ViewGroup doel, String tekst, int sp, int kleur) {
        TextView t = new TextView(a);
        t.setText(tekst); t.setTextSize(sp); t.setTextColor(kleur);
        t.setPadding(0, dp(5), 0, dp(6));
        doel.addView(t);
        return t;
    }

    private Button knop(ViewGroup doel, String tekst, boolean hoofd, Runnable klik) {
        Button b = new Button(a);
        b.setText(tekst); b.setAllCaps(false); b.setTextColor(hoofd ? s.onPrimary : s.ink); b.setMinHeight(dp(48));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x267F7F7F),
                vlak(hoofd ? s.primary : s.card), vlak(0xFFFFFFFF)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        doel.addView(b, lp);
        b.setOnClickListener(v -> klik.run());
        return b;
    }

    /** De lijst met zoekveld in {@code root} (wordt geleegd). */
    void lijst(ViewGroup root) {
        this.root = root;
        verberg();
        root.removeAllViews();
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.addView(p, new LinearLayout.LayoutParams(-1, -1));
        label(p, kop, 30, s.ink);
        knop(p, s.tr("Vergrendel kluis", "Lock vault"), false, vergrendel);
        EditText veld = new EditText(a);
        veld.setHint(s.tr("Zoeken", "Search"));
        veld.setContentDescription(s.tr("Zoeken in titel, gebruikersnaam en website", "Search title, username and website"));
        veld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        veld.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_SEARCH);
        if (Build.VERSION.SDK_INT >= 26) veld.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        veld.setSaveEnabled(false);
        veld.setTextColor(s.ink);
        veld.setMinHeight(dp(48));
        veld.setText(zoek);
        p.addView(veld, new LinearLayout.LayoutParams(-1, -2));
        TextView telling = label(p, "", 14, s.muted);
        telling.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ListView lijst = new ListView(a);
        Titels adapter = new Titels(a, new ArrayList<>(), s.ink);
        LinearLayout voet = new LinearLayout(a);
        voet.setOrientation(LinearLayout.VERTICAL);
        lijst.addFooterView(voet, null, false);
        lijst.setAdapter(adapter);
        final List<Item> opPagina = new ArrayList<>();
        final Runnable[] opnieuw = new Runnable[1];
        lijst.setOnItemClickListener((parent, view, pos, id) -> {
            lijstPositie = lijst.getFirstVisiblePosition();
            if (pos >= 0 && pos < opPagina.size()) detail(opPagina.get(pos));
        });
        p.addView(lijst, new LinearLayout.LayoutParams(-1, 0, 1));
        final int g = LijstPagina.grootte(a);
        Runnable vul = () -> {
            zichtbaar.clear();
            for (Item i : items) if (past(i, zoek)) zichtbaar.add(i);
            pag = LijstPagina.klem(pag, zichtbaar.size(), g);
            opPagina.clear();
            opPagina.addAll(LijstPagina.deel(zichtbaar, pag, g));
            List<String> titels = new ArrayList<>();
            for (Item i : opPagina) {
                String t = kort(i.titel, 160);
                if (t.isEmpty()) t = s.tr("Zonder titel", "Untitled");
                String onder = kort(i.gebruiker, 160);
                if (!i.bron.isEmpty()) onder = onder.isEmpty() ? i.bron : onder + " · " + i.bron;
                titels.add(onder.isEmpty() ? t : t + "\n" + onder);
            }
            adapter.clear(); adapter.addAll(titels);
            voet.removeAllViews();
            View pb = LijstPagina.balk(a, pag, zichtbaar.size(), g, s.ink, s.muted, s.primary, s.onPrimary, s.en, nr -> {
                pag = nr; lijstPositie = 0;
                if (opnieuw[0] != null) opnieuw[0].run();
                lijst.setSelection(0);
            });
            if (pb != null) voet.addView(pb, new LinearLayout.LayoutParams(-1, -2));
            telling.setText(items.isEmpty() ? s.tr("Geen logins.", "No logins.")
                    : zoek.trim().isEmpty() ? (items.size() == 1 ? s.tr("1 login · alleen lezen", "1 login · read only")
                            : items.size() + s.tr(" logins · alleen lezen", " logins · read only"))
                    : zichtbaar.size() + s.tr(" gevonden", " found"));
        };
        opnieuw[0] = vul;
        veld.addTextChangedListener(new Zoeker(this, vul));
        vul.run();
        lijst.setSelection(Math.min(lijstPositie, Math.max(0, opPagina.size() - 1)));
    }

    static final class Zoeker implements TextWatcher {
        private final WachtwoordLijst l;
        private final Runnable vul;
        Zoeker(WachtwoordLijst l, Runnable vul) { this.l = l; this.vul = vul; }
        @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
        @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
        @Override public void afterTextChanged(Editable e) { l.zoek = e.toString(); l.pag = 0; l.lijstPositie = 0; vul.run(); }
    }

    static final class Titels extends ArrayAdapter<String> {
        final int kleur;
        Titels(Activity a, List<String> rijen, int kleur) { super(a, android.R.layout.simple_list_item_1, rijen); this.kleur = kleur; }
        @Override public View getView(int p, View v, ViewGroup parent) {
            TextView rij = (TextView) super.getView(p, v, parent);
            rij.setTextColor(kleur);
            rij.setMinHeight(Math.round(48 * rij.getResources().getDisplayMetrics().density));
            return rij;
        }
    }

    static String kort(String t, int max) { return t == null ? "" : t.length() <= max ? t : t.substring(0, max) + "…"; }

    private void detail(Item i) {
        verberg();
        root.removeAllViews();
        ScrollView scroll = new ScrollView(a);
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(p);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        label(p, i.titel.isEmpty() ? s.tr("Zonder titel", "Untitled") : kort(i.titel, 160), 26, s.ink);
        knop(p, s.tr("Terug naar de lijst", "Back to the list"), false, () -> lijst(root));
        if (!i.bron.isEmpty()) label(p, s.tr("Uit ", "From ") + i.bron, 14, s.muted);
        if (!i.gebruiker.isEmpty()) {
            label(p, s.tr("Gebruikersnaam", "Username"), 14, s.muted);
            label(p, kort(i.gebruiker, 1024), 16, s.ink);
            knop(p, s.tr("Gebruikersnaam kopiëren", "Copy username"), false, () -> kopieer(a, s, i.gebruiker, false));
        }
        if (!i.wachtwoord.isEmpty()) {
            label(p, s.tr("Wachtwoord", "Password"), 14, s.muted);
            TextView geheim = label(p, "••••••••", 16, s.ink);
            if (Build.VERSION.SDK_INT >= 34) geheim.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
            knop(p, s.tr("Wachtwoord kopiëren", "Copy password"), true, () -> kopieer(a, s, i.wachtwoord, true));
            int toon = WachtwoordInstellingen.toonSec(a);
            knop(p, s.tr("Toon wachtwoord " + toon + " seconden", "Show password for " + toon + " seconds"), false, () -> {
                verberg();
                getoond = geheim;
                geheim.setText(kort(i.wachtwoord, 4096));
                H().postAtTime(this::verberg, geheim, SystemClock.uptimeMillis() + toon * 1000L);
            });
        }
        for (String w : i.websites) {
            label(p, s.tr("Website", "Website"), 14, s.muted);
            label(p, kort(w, 1024), 16, s.ink);
            Uri u = webadres(w);
            if (u != null) knop(p, s.tr("Website openen", "Open website"), false, () -> {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (Exception e) { Toast.makeText(a, s.tr("Geen app om dit te openen.", "No app to open this."), Toast.LENGTH_SHORT).show(); }
            });
        }
        if (!i.notitie.isEmpty()) {
            label(p, s.tr("Notitie", "Note"), 14, s.muted);
            label(p, kort(i.notitie, 8192), 16, s.ink);
        }
    }

    /** Zuiver genoeg: alleen http(s) met een host; een kaal domein krijgt https. */
    static Uri webadres(String w) {
        if (w == null) return null;
        String t = w.trim();
        if (t.isEmpty() || t.length() > 2048 || t.matches("(?s).*[\\s<>\"].*")) return null;
        if (!t.matches("(?i)https?://.*")) {
            if (t.contains(":") || !t.matches("[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/.*)?")) return null;
            t = "https://" + t;
        }
        Uri u = Uri.parse(t);
        return u.getHost() == null || u.getHost().isEmpty() ? null : u;
    }

    private void verberg() {
        if (getoond == null) return;
        H().removeCallbacksAndMessages(getoond);
        getoond.setText("••••••••");
        getoond = null;
    }

    /** Zuiver: de naam van de eerste website voor in een rij (zonder https://, www. en het pad), of leeg. */
    static String siteNaam(List<String> websites) {
        for (String w : websites) {
            String t = w.trim();
            int p = t.indexOf("://");
            if (p >= 0) {
                String schema = t.substring(0, p).toLowerCase(Locale.ROOT);
                if (!"http".equals(schema) && !"https".equals(schema)) continue;
                t = t.substring(p + 3);
            }
            for (int n = 0; n < t.length(); n++) if ("/?#".indexOf(t.charAt(n)) >= 0) { t = t.substring(0, n); break; }
            t = t.substring(t.lastIndexOf('@') + 1);
            if (t.toLowerCase(Locale.ROOT).startsWith("www.")) t = t.substring(4);
            if (!t.isEmpty() && t.indexOf(' ') < 0) return kort(t, 100);
        }
        return "";
    }

    /** Kopieert als gevoelig (Android 13+: geen voorbeeld) en maakt het klembord na de ingestelde tijd weer leeg. */
    static void kopieer(Context c, Stijl s, String tekst, boolean geheim) {
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm == null) return;
        ClipData clip = ClipData.newPlainText("", tekst);
        if (geheim) {
            // Android 13+ toont dan geen voorbeeld; oudere toetsenborden kennen dezelfde sleutel ook.
            PersistableBundle extra = new PersistableBundle();
            extra.putBoolean(Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extra);
        }
        try { cm.setPrimaryClip(clip); } catch (Exception e) { return; }
        final long nu = SystemClock.elapsedRealtime();
        synchronized (KLEMBORD) { gekopieerd = nu; }
        Context app = c.getApplicationContext();
        H().removeCallbacksAndMessages(KLEMBORD);
        int sec = WachtwoordInstellingen.klembordSec(c);
        H().postAtTime(() -> leeg(app, nu), KLEMBORD, SystemClock.uptimeMillis() + sec * 1000L);
        // Android 13+ laat zelf zien dat er iets gekopieerd is.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, s.tr("Gekopieerd. Over " + sec + " seconden wordt het klembord leeggemaakt.",
                "Copied. The clipboard will be cleared in " + sec + " seconds."), Toast.LENGTH_SHORT).show();
    }

    /** Alleen als er sindsdien niet opnieuw iets uit de kluis gekopieerd is. Wat Rene intussen in een andere app kopieerde
     *  kan Android 10+ ons niet laten zien: dat gaat dan ook weg. Stopt de app binnen 45 s, dan blijft het staan. */
    static void leeg(Context c, long wanneer) {
        synchronized (KLEMBORD) { if (gekopieerd != wanneer) return; gekopieerd = 0; }
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            if (cm == null) return;
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
            else cm.setPrimaryClip(ClipData.newPlainText("", ""));
        } catch (Exception ignored) { /* klembord niet bereikbaar */ }
    }

    /**
     * Zet een wachtwoordveld in een rij met een oogje erachter: tik = het wachtwoord tonen of weer verbergen
     * (wens van Rene, 14-12-2026). Alleen het veld verandert van soort; de tekst en de cursor blijven staan.
     */
    static LinearLayout metOogje(Context c, EditText veld, int kleur, boolean en) {
        LinearLayout rij = new LinearLayout(c);
        rij.setOrientation(LinearLayout.HORIZONTAL);
        rij.setGravity(android.view.Gravity.CENTER_VERTICAL);
        rij.addView(veld, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.ImageButton oog = new android.widget.ImageButton(c);
        int px = Math.round(48 * c.getResources().getDisplayMetrics().density);
        oog.setMinimumWidth(px); oog.setMinimumHeight(px);
        oog.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        android.util.TypedValue tv = new android.util.TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) oog.setBackgroundResource(tv.resourceId);
        else oog.setBackgroundColor(0);
        final int eerst = veld.getInputType();
        oog.setImageTintList(android.content.res.ColorStateList.valueOf(kleur));
        Runnable stand = () -> {
            boolean zichtbaar = zichtbaar(veld.getInputType());
            oog.setImageResource(zichtbaar ? R.drawable.ic_oog_dicht : R.drawable.ic_oog);
            oog.setContentDescription(zichtbaar ? (en ? "Hide password" : "Wachtwoord verbergen")
                    : (en ? "Show password" : "Wachtwoord tonen"));
        };
        oog.setOnClickListener(v -> {
            int van = veld.getSelectionStart(), tot = veld.getSelectionEnd();
            veld.setInputType(zichtbaar(veld.getInputType()) ? eerst : wissel(eerst));
            if (van >= 0 && tot >= 0) veld.setSelection(van, tot);
            stand.run();
            oog.announceForAccessibility(zichtbaar(veld.getInputType()) ? (en ? "Password shown" : "Wachtwoord zichtbaar")
                    : (en ? "Password hidden" : "Wachtwoord verborgen"));
        });
        stand.run();
        rij.addView(oog, new LinearLayout.LayoutParams(px, px));
        return rij;
    }

    /** Zuiver: staat het wachtwoord zichtbaar? */
    static boolean zichtbaar(int soort) {
        return (soort & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    }

    /** Zuiver: verborgen wordt zichtbaar (zonder suggesties) en omgekeerd; terug zet {@link #metOogje} de oorspronkelijke soort. */
    static int wissel(int soort) {
        int rest = soort & ~InputType.TYPE_MASK_VARIATION;
        return zichtbaar(soort) ? (rest & ~InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : rest | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    }
}
