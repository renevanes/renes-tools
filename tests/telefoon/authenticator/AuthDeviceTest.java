package nl.rene.tools;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.util.List;
import org.json.JSONObject;

/**
 * De Authenticator en de Wachtwoordkluis op een echt Android (tests/telefoon/authenticator-test.sh zet eerst een pincode):
 * ontgrendelen, de schermen langs met verzonnen gegevens, importeren, herstelcodes, het herstelbestand en de scanner.
 * Van elk scherm komt een afbeelding (zelf getekend: het venster staat schermafbeeldingen niet toe) in de uitvoer van CI.
 */
public final class AuthDeviceTest extends Instrumentation {
    private static final String QR = "data:image/png;base64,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";
    private Context c;
    private WachtwoordenActivity a;
    private WachtwoordAuth auth;
    private File uit;

    interface Werk { void doe() throws Exception; }
    interface Vraag { boolean ja() throws Exception; }

    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    @Override public void onStart() {
        Bundle r = new Bundle();
        try {
            c = getTargetContext();
            alles();
            r.putString("authenticator", "ok");
            finish(Activity.RESULT_OK, r);
        } catch (Throwable e) {
            try { if (a != null) beeld("fout"); } catch (Throwable ignored) { }
            r.putString("authenticator", "failed: " + android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, r);
        }
    }

    private void op(Werk w) throws Exception {
        Throwable[] fout = {null};
        runOnMainSync(() -> { try { w.doe(); } catch (Throwable e) { fout[0] = e; } });
        if (fout[0] != null) throw new Exception(fout[0]);
    }

    private void wacht(String wat, long ms, Vraag v) throws Exception {
        long tot = System.currentTimeMillis() + ms;
        boolean[] ja = {false};
        while (true) {
            op(() -> ja[0] = v.ja());
            if (ja[0]) return;
            if (System.currentTimeMillis() > tot) throw new AssertionError("te lang: " + wat + "; op het scherm: " + (a == null ? "" : tekst()) + "; vooraan: " + vooraan() + pogingen);
            Thread.sleep(200);
        }
    }

    private void shell(String s) throws Exception {
        try (ParcelFileDescriptor p = getUiAutomation().executeShellCommand(s); FileInputStream in = new FileInputStream(p.getFileDescriptor())) {
            byte[] b = new byte[4096];
            while (in.read(b) > 0) { }
        }
    }

    /** Per poging om te ontgrendelen wat er vooraan stond (alleen in de fout). */
    private final StringBuilder pogingen = new StringBuilder();

    /** Welk venster vooraan staat (ook van Android zelf) en wat erop staat: anders is niet te zien waarop de test wacht. */
    private String vooraan() {
        StringBuilder s = new StringBuilder();
        try (ParcelFileDescriptor p = getUiAutomation().executeShellCommand("dumpsys window displays");
             BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(p.getFileDescriptor()), "UTF-8"))) {
            for (String r; (r = in.readLine()) != null; ) if (r.contains("mCurrentFocus") || r.contains("mFocusedApp")) s.append(r.trim()).append(' ');
        } catch (Throwable e) { s.append(e.getClass().getSimpleName()); }
        try { knopen(getUiAutomation().getRootInActiveWindow(), s); } catch (Throwable e) { s.append(e.getClass().getSimpleName()); }
        return s.toString();
    }

    private static void knopen(AccessibilityNodeInfo n, StringBuilder s) {
        if (n == null || s.length() > 3000) return;
        if (n.getText() != null) s.append('[').append(n.getText()).append(']');
        for (int i = 0; i < n.getChildCount(); i++) knopen(n.getChild(i), s);
    }

    private static void teksten(View v, StringBuilder s) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) s.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) teksten(((ViewGroup) v).getChildAt(i), s);
    }

    private String tekst() throws Exception {
        StringBuilder s = new StringBuilder();
        runOnMainSync(() -> teksten(a.getWindow().getDecorView(), s));
        return s.toString();
    }

    private static View vind(View v, String t, Class<?> soort) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (soort.isInstance(v) && (t == null || v instanceof TextView && ((TextView) v).getText().toString().contains(t))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View x = vind(((ViewGroup) v).getChildAt(i), t, soort);
            if (x != null) return x;
        }
        return null;
    }

    private View vind(String t, Class<?> soort) {
        View v = vind(a.getWindow().getDecorView(), t, soort);
        check(v != null, "niet op het scherm: " + (t == null ? soort.getSimpleName() : t));
        return v;
    }

    private void tik(String t) throws Exception {
        op(() -> {
            View v = vind(t, TextView.class);
            while (v != null && !v.isClickable()) v = v.getParent() instanceof View ? (View) v.getParent() : null;
            check(v != null && v.isEnabled(), "niet aan te tikken: " + t);
            v.performClick();
        });
        waitForIdleSync();
    }

    /** Een scherm vastleggen en nakijken dat het niet te lang is (hooguit anderhalf keer de hoogte). */
    private void beeld(String naam) throws Exception {
        waitForIdleSync();
        Thread.sleep(300);
        op(() -> {
            View d = a.getWindow().getDecorView();
            Bitmap b = Bitmap.createBitmap(d.getWidth(), d.getHeight(), Bitmap.Config.ARGB_8888);
            d.draw(new Canvas(b));
            try (FileOutputStream o = new FileOutputStream(new File(uit, naam + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            Bitmap k = Bitmap.createScaledBitmap(b, b.getWidth() / 3, b.getHeight() / 3, true);
            try (FileOutputStream o = new FileOutputStream(new File(uit, naam + ".klein.jpg"))) { k.compress(Bitmap.CompressFormat.JPEG, 55, o); }
            k.recycle(); b.recycle();
            ScrollView s = (ScrollView) vind(d, null, ScrollView.class);
            if (s != null && s.getChildCount() > 0 && !naam.equals("fout") && !naam.startsWith("pagina"))
                check(s.getChildAt(0).getHeight() <= s.getHeight() * 3 / 2, "te lang scherm: " + naam + " (" + s.getChildAt(0).getHeight() + " in " + s.getHeight() + ")");
        });
    }

    private static Object veld(Object o, String naam) throws Exception {
        Field f = o.getClass().getDeclaredField(naam);
        f.setAccessible(true);
        return f.get(o);
    }

    private static byte[] stuk(int veld, byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(veld << 3 | 2); o.write(b.length); o.write(b, 0, b.length);
        return o.toByteArray();
    }

    /** Een export zoals Google Authenticator hem maakt. */
    private static String export(String... namen) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < namen.length; i++) {
            String[] n = namen[i].split("\\|");
            ByteArrayOutputStream x = new ByteArrayOutputStream();
            x.write(stuk(1, ("12345678901234567" + (char) ('a' + i % 26) + (char) ('a' + i / 26) + "0").getBytes("US-ASCII")));
            x.write(stuk(2, n[1].getBytes("UTF-8")));
            x.write(stuk(3, n[0].getBytes("UTF-8")));
            x.write(new byte[]{4 << 3, 1, 5 << 3, 1, 6 << 3, 2});
            o.write(stuk(1, x.toByteArray()));
        }
        return "otpauth-migration://offline?data=" + URLEncoder.encode(WachtwoordOtp.base64(o.toByteArray()), "UTF-8");
    }

    private void open(boolean en, boolean metAuth) throws Exception {
        open(new Intent(c, WachtwoordenActivity.class).putExtra("en", en).putExtra("auth", metAuth).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null);
    }

    /** Start het venster en ontgrendelt het met de pincode; {@code vooraf} = een afbeelding van vóór het ontgrendelen. */
    private void open(Intent start, String vooraf) throws Exception {
        ActivityMonitor m = addMonitor(WachtwoordenActivity.class.getName(), null, false);
        c.startActivity(start);
        a = (WachtwoordenActivity) waitForMonitorWithTimeout(m, 30_000);
        removeMonitor(m);
        check(a != null, "het venster opent");
        auth = (WachtwoordAuth) veld(a, "auth");
        boolean[] maat = {false};
        op(() -> maat[0] = a.getWindow().getDecorView().getWidth() > 0); // oudere Android: de vraag om te ontgrendelen is een vol scherm
        if (vooraf != null && maat[0]) beeld(vooraf);
        for (int i = 0; i < 15 && a.kluis == null; i++) {
            Thread.sleep(3000);
            if (a.kluis != null) break;
            pogingen.append("\npoging ").append(i + 1).append(": ").append(vooraan());
            shell("input text 1234");
            shell("input keyevent 66");
        }
        wacht("ontgrendelen", 20_000, () -> a.nogOpen());
        pogingen.setLength(0);
        waitForIdleSync();
    }

    private void alles() throws Exception {
        uit = new File(c.getExternalFilesDir(null), "authenticator");
        uit.mkdirs();
        open(false, true);
        op(() -> { a.kluis.items.clear(); a.kluis.herstel = null; auth.lijst(""); });
        check(tekst().contains("Overzetten uit Google Authenticator"), "lege lijst wijst de weg");
        beeld("01-leeg");

        // Een bestaande login krijgt de code erbij; de rest wordt nieuw.
        op(() -> {
            WachtwoordKluis.Item i = new WachtwoordKluis.Item();
            i.titel = "Voorbeeldwinkel"; i.gebruiker = "ik@voorbeeld.test"; i.wachtwoord = "Verzonnen-wachtwoord-12"; i.websites.add("https://voorbeeldwinkel.test");
            a.kluis.bewaar(i, System.currentTimeMillis());
            WachtwoordOtp.Gelezen g = WachtwoordOtp.lees(export("Voorbeeldwinkel|ik@voorbeeld.test", "Voorbeeldmail|ik", "Verzonnen dienst met een heel lange naam|iemand.met.een.lang.adres@voorbeeld.test"));
            check(g != null && g.accounts.size() == 3, "export gelezen");
            doe("gelezen", g);
        });
        check(tekst().contains("Bij je login Voorbeeldwinkel") && tekst().contains("Nieuw item"), "voorstel per account");
        beeld("02-controle");
        tik("3 accounts toevoegen");
        check(a.kluis.items.size() == 3, "drie items");
        WachtwoordKluis.Item winkel = null;
        for (WachtwoordKluis.Item i : a.kluis.items) if (i.titel.equals("Voorbeeldwinkel")) winkel = i;
        check(winkel != null && !winkel.totp.isEmpty() && winkel.wachtwoord.length() > 5, "code bij de bestaande login");
        final WachtwoordKluis.Item w = winkel;
        wacht("de code in de lijst", 5000, () -> { StringBuilder s = new StringBuilder(); teksten(a.getWindow().getDecorView(), s);
            return s.toString().contains(Totp.leesbaar(Totp.code(Totp.lees(w.totp), System.currentTimeMillis()))); });
        check(tekst().contains("Maak herstelcodes"), "wijst op de herstelcodes");
        beeld("03-lijst");
        tik("Voorbeeldmail"); // kopieert de code

        // Bij het item in de Wachtwoordkluis.
        op(() -> { a.kluis.zetCodes(w.id, "aaaa-1111\nbbbb-2222\ncccc-3333", System.currentTimeMillis()); a.detail(w.id); });
        check(tekst().contains("3 van 3 nog te gebruiken"), "herstelcodes van de website bij het item");
        beeld("pagina-04-item");
        tik("Herstelcodes van de website");
        op(() -> ((CheckBox) vind("Gebruikt", CheckBox.class)).setChecked(true));
        wacht("code afgestreept", 5000, () -> WachtwoordKluis.codesOver(a.kluis.zoek(w.id).codes) == 2);
        beeld("05-websitecodes");
        tik("Aanpassen of nieuwe plakken");
        beeld("06-websitecodes-bewerken");
        op(() -> a.bewerk(w.id));
        check(tekst().contains("QR-code van de website scannen"), "scannen vanuit bewerken");
        beeld("pagina-07-bewerken");
        op(() -> {
            WachtwoordKluis.Item i = new WachtwoordKluis.Item();
            i.titel = "Zonder 2FA"; i.wachtwoord = "x";
            a.kluis.bewaar(i, System.currentTimeMillis());
            for (WachtwoordKluis.Item x : a.kluis.items) if (x.titel.equals("Zonder 2FA")) { a.detail(x.id); break; }
        });
        check(tekst().contains("2FA toevoegen"), "2FA toevoegen bij een login zonder");
        beeld("pagina-08-item-zonder");

        // Eigen herstelcodes.
        op(() -> auth.herstel(""));
        beeld("09-herstel-uitleg");
        tik("Herstelcodes maken");
        List<?> codes = (List<?>) veld(auth, "nieuw");
        check(codes != null && codes.size() == 5, "vijf nieuwe codes");
        op(() -> check(!vind("Klaar", android.widget.Button.class).isEnabled() && a.kluis.herstel == null, "nog niet geldig"));
        beeld("10-herstelcodes");
        final String code = String.valueOf(codes.get(1));
        op(() -> ((CheckBox) vind("op papier", CheckBox.class)).setChecked(true));
        tik("Klaar");
        wacht("codes ingesteld", 60_000, () -> a.kluis.herstel != null);
        wacht("stand van het herstelbestand", 60_000, () -> vind(a.getWindow().getDecorView(), "Een code controleren", TextView.class) != null);
        check(tekst().contains("Er is nog geen backup-map gekozen"), "zegt dat er nog geen map is");
        beeld("11-herstel-stand");
        check(WachtwoordHerstel.welke(a.kluis.herstel, code) == 1, "code herkend op Android");
        tik("Een code controleren");
        op(() -> ((EditText) vind(null, EditText.class)).setText(code.toLowerCase(java.util.Locale.ROOT)));
        tik("Controleren");
        wacht("code klopt", 30_000, () -> vind(a.getWindow().getDecorView(), "dit is code 2", TextView.class) != null);
        beeld("12-code-controleren");

        // Het herstelbestand zelf: met de echte bestanden uit de app maken, openen en terugzetten.
        String html = WachtwoordHerstelMap.pagina(c, a.kluis.herstel, WachtwoordHerstel.inhoud(a.kluis), System.currentTimeMillis());
        check(!html.contains("Verzonnen-wachtwoord-12") && !html.contains("Voorbeeldmail"), "niets leesbaars in het bestand");
        JSONObject open = WachtwoordHerstel.open(WachtwoordHerstel.uitPagina(html), code);
        check(open != null && WachtwoordHerstel.open(WachtwoordHerstel.uitPagina(html), WachtwoordHerstel.nieuweCodes(1, new java.security.SecureRandom()).get(0)) == null, "alleen met een goede code");
        WachtwoordKluis leeg = new WachtwoordKluis();
        check(WachtwoordHerstel.terug(leeg, open.getJSONArray("items"), 1)[0] == 3, "drie accounts terug");
        op(() -> doe("vraagCode", WachtwoordHerstel.uitPagina(html), ""));
        beeld("13-herstelbestand-openen");

        // Een ander bestand gevonden, en een bestand dat nog bij de vorige codes hoort.
        op(() -> { WachtwoordInstellingen.prefs(c).edit().putString(WachtwoordHerstelMap.OPZIJ, "herstelbestand ouder 2026-12-23.html")
                .putString(WachtwoordHerstelMap.SET, "vorige").commit(); auth.herstel(""); });
        check(tekst().contains("vorige herstelcodes") && tekst().contains("Ander herstelbestand gevonden"), "waarschuwt voor het andere bestand");
        beeld("13b-herstel-letop");
        op(() -> WachtwoordInstellingen.prefs(c).edit().remove(WachtwoordHerstelMap.OPZIJ).remove(WachtwoordHerstelMap.SET).commit());

        // Overige schermen.
        op(() -> doe("overzetten"));
        beeld("14-overzetten");
        op(() -> doe("sleutel", ""));
        op(() -> {
            java.util.ArrayList<EditText> v = new java.util.ArrayList<>();
            velden(a.getWindow().getDecorView(), v);
            v.get(0).setText("Met de hand"); v.get(2).setText("jbsw y3dp ehpk 3pxp");
        });
        beeld("15-sleutel");
        tik("Toevoegen");
        tik("Toevoegen");
        check(tekst().contains("Account toegevoegd"), "met de hand toegevoegd");
        op(() -> auth.instellingen(() -> auth.lijst("")));
        beeld("16-instellingen");
        op(() -> {
            String[] veel = new String[20];
            for (int i = 0; i < veel.length; i++) veel[i] = "Dienst " + (i + 10) + "|account" + i;
            for (int i = 0; i < 2; i++) WachtwoordOtp.voegToe(a.kluis, WachtwoordOtp.voorstel(a.kluis, WachtwoordOtp.lees(export(veel)).accounts), System.currentTimeMillis());
            auth.lijst("");
        });
        beeld("pagina-17-veel");

        // De scanner: de QR-code uit een foto, door de echte pagina gelezen.
        WachtwoordOtp.Gelezen[] kreeg = {null};
        ActivityMonitor m = addMonitor(WachtwoordScanActivity.class.getName(), null, false);
        op(() -> auth.scan(false, g -> kreeg[0] = g));
        WachtwoordScanActivity s = (WachtwoordScanActivity) waitForMonitorWithTimeout(m, 30_000);
        check(s != null, "scanner opent");
        wacht("scanner geladen", 30_000, () -> (Boolean) veld(s, "geladen"));
        op(() -> s.js("foto('" + QR + "')"));
        wacht("QR-code gelezen", 30_000, () -> kreeg[0] != null);
        check(kreeg[0].accounts.size() == 1 && kreeg[0].accounts.get(0).naam.equals("Scanproef"), "account uit de QR-code");
        check(a.nogOpen(), "de manager is nog open");

        // Engels, met de weg terug naar de Wachtwoordkluis.
        op(() -> { a.en = true; auth.lijst(""); });
        beeld("pagina-18-engels");
        op(() -> auth.herstel(""));
        beeld("19-engels-herstel");
        op(() -> { a.kluis.items.clear(); a.kluis.herstel = null; a.opslaan(); });
        wacht("bewaard", 20_000, () -> !a.bewaart());
        op(() -> a.finish());
        waitForIdleSync();
        losseApp("wachtwoordkluis", "Wachtwoordkluis", "#12605F", "\uD83D\uDD11", false);
        losseApp("authenticator", "Authenticator", "#3B5BA9", "\uD83D\uDD10", true);
    }

    /** De losse app opent meteen dit venster, zonder WebView van Tools ervoor of eronder; ook een tweede keer. */
    private void losseApp(String tool, String naam, String kleur, String teken, boolean metAuth) throws Exception {
        op(() -> Solo.set(c, tool, true));
        for (int keer = 0; keer < 2; keer++) {
            ActivityMonitor los = addMonitor(SoloActivity.class.getName(), null, false);
            open(Solo.intent(c, tool, naam, kleur, teken), keer == 0 ? "20-los-" + tool : null);
            SoloActivity s = (SoloActivity) waitForMonitorWithTimeout(los, 5000);
            removeMonitor(los);
            java.lang.reflect.Field web = MainActivity.class.getDeclaredField("web");
            web.setAccessible(true);
            check(s != null && web.get(s) == null, "de losse app laadt de interface niet: " + tool);
            wacht("losse app zelf dicht", 10_000, s::isDestroyed);
            check(a.isTaskRoot(), "alleen dit venster blijft over: " + tool);
            check(a.authNu == metAuth, "het goede venster: " + tool);
            wacht("lijst in beeld", 20_000, () -> veld(a, "inhoud") != null);
            op(() -> a.finish());
            waitForIdleSync();
        }
        op(() -> Solo.set(c, tool, false));
    }

    private static void velden(View v, List<EditText> l) {
        if (v instanceof EditText) l.add((EditText) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) velden(((ViewGroup) v).getChildAt(i), l);
    }

    /** Een eigen (private) scherm van de Authenticator openen. */
    private void doe(String naam, Object... args) throws Exception {
        for (java.lang.reflect.Method m : WachtwoordAuth.class.getDeclaredMethods())
            if (m.getName().equals(naam) && m.getParameterTypes().length == args.length) { m.setAccessible(true); m.invoke(auth, args); return; }
        throw new AssertionError("geen " + naam);
    }
}
