package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import nl.rene.kern.Geheimlink;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/** Veilig delen in de wachtwoordmanager, met een nagebootste Eigen Cloud: maken, delen, terugzien en intrekken. */
public final class WachtwoordDelenTest extends Toestel {
    private HttpServer server;
    private final List<String> gevraagd = new CopyOnWriteArrayList<>();
    private volatile JSONObject bewaard;
    private volatile String uitleg = "{\"error\":\"Delen met een link staat uit.\"}";
    private volatile int geopend, weiger, login;
    private volatile boolean wisWeg;
    private ActivityController<WachtwoordenActivity> venster;
    private WachtwoordenActivity a;

    @Before public void klaar() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::antwoord);
        server.start();
        shadowOf((KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE)).setIsDeviceSecure(true);
        venster = Robolectric.buildActivity(WachtwoordenActivity.class).create();
        a = venster.get();
        a.kluis = new WachtwoordKluis();
        Field f = WachtwoordenActivity.class.getDeclaredField("confirmed");
        f.setAccessible(true);
        f.setBoolean(a, true);
        assertTrue(a.nogOpen());
    }

    @After public void dicht() { server.stop(0); }

    private void antwoord(HttpExchange x) throws java.io.IOException {
        String pad = x.getRequestMethod() + " " + x.getRequestURI(), uit = "{\"ok\":true}";
        int code = 200;
        String in = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        gevraagd.add(pad + " " + in);
        try {
            if (pad.equals("POST /api/login") && login > 0) { code = login; uit = "{\"error\":\"Onjuist adres of wachtwoord\"}"; }
            else if (pad.equals("POST /api/login")) uit = "{\"token\":\"t\"}";
            else if (pad.startsWith("POST /api/logout")) uit = "";
            else if (!"Bearer t".equals(x.getRequestHeaders().getFirst("Authorization"))) code = 401;
            else if (weiger > 0) { code = weiger; uit = uitleg; }
            else if (wisWeg && pad.startsWith("DELETE ")) { code = 404; uit = "{\"error\":\"Dit is al weg\"}"; }
            else if (pad.equals("POST /api/kluis/geheimlinks")) {
                bewaard = new JSONObject(in);
                uit = new JSONObject().put("id", bewaard.getString("id")).put("adres", "https://cloud.voorbeeld.test/d/geheim/").put("tot", System.currentTimeMillis() + bewaard.getInt("uren") * 3600_000L).toString();
            } else if (pad.equals("GET /api/kluis/geheimlinks"))
                uit = new JSONObject().put("items", bewaard == null ? new JSONArray() : new JSONArray().put(new JSONObject().put("id", bewaard.getString("id")).put("geopend", geopend))).toString();
        } catch (org.json.JSONException e) { code = 500; }
        byte[] b = uit.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    private void koppel() throws Exception { CloudKoppeling.bewaar(c, "http://127.0.0.1:" + server.getAddress().getPort(), "rene", "cloudwachtwoord"); }

    private static void alle(View v, List<View> uit) {
        uit.add(v);
        if (v instanceof ViewGroup) for (int n = 0; n < ((ViewGroup) v).getChildCount(); n++) alle(((ViewGroup) v).getChildAt(n), uit);
    }

    private List<View> alle() {
        List<View> l = new ArrayList<>();
        alle(a.findViewById(android.R.id.content), l);
        return l;
    }

    private TextView zoek(String tekst) {
        for (View v : alle()) if (v instanceof TextView && ((TextView) v).getText().toString().contains(tekst)) return (TextView) v;
        return null;
    }

    private void tik(String tekst) {
        View v = zoek(tekst);
        assertNotNull("niet gevonden: " + tekst, v);
        while (v != null && !v.hasOnClickListeners()) v = v.getParent() instanceof View ? (View) v.getParent() : null;
        assertNotNull(v);
        v.performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void wacht(String wat, BooleanSupplier klaar) throws Exception {
        for (int n = 0; n < 400; n++) {
            shadowOf(Looper.getMainLooper()).idle();
            if (klaar.getAsBoolean()) return;
            Thread.sleep(25);
        }
        throw new AssertionError("duurt te lang: " + wat);
    }

    private WachtwoordKluis.Item item() {
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = "Wifi"; i.gebruiker = "gast"; i.wachtwoord = "zomer-2026"; i.totp = "JBSWY3DPEHPK3PXP";
        a.kluis.items.add(i);
        return i;
    }

    @Test public void eenWachtwoordDelenEnIntrekken() throws Exception {
        koppel();
        a.delen.item(item().id, () -> { });
        assertNull("de 2FA-sleutel is niet te delen", zoek("2FA"));
        for (View v : alle()) if (v instanceof CheckBox && ((CheckBox) v).getText().toString().equals("Gebruikersnaam")) ((CheckBox) v).setChecked(false);
        tik("Link maken");
        wacht("link", () -> zoek("Je link is klaar") != null);
        WachtwoordLink l = a.kluis.gedeeld.get(0);
        assertEquals(8, l.code.length());
        assertEquals("https://cloud.voorbeeld.test/d/geheim/" + l.token + "#" + l.geheim, l.adres());
        assertNotNull(zoek(l.code));
        // Wat de ontvanger ermee te zien krijgt, en wat de cloud niet te zien krijgt.
        byte[] g = Base64.getUrlDecoder().decode(l.geheim);
        JSONObject o = Geheimlink.open(bewaard.getString("kop"), l.code, g);
        assertEquals("zomer-2026", o.getString("tekst"));
        assertFalse(o.getBoolean("verberg"));
        // Precies de velden die Eigen Cloud verwacht (src/geheimlink/index.ts); een ander veld of een ander type weigert hij.
        assertEquals(l.id, bewaard.getString("id"));
        assertEquals(4, java.util.UUID.fromString(l.id).version());
        assertEquals(l.token, bewaard.getString("token"));
        assertEquals("tekst", bewaard.getString("soort"));
        assertEquals("Uit Tools", bewaard.getString("naam"));
        assertEquals(Geheimlink.bewijs(g, l.code), bewaard.getString("bewijs"));
        assertTrue(bewaard.getBoolean("slot") && bewaard.getBoolean("toon") && bewaard.getInt("delen") == 0);
        assertTrue(bewaard.getInt("keer") == 1 && bewaard.getInt("uren") == 24 && bewaard.length() == 11);
        String alles = gevraagd.toString();
        for (String geheim : new String[]{l.geheim, l.code, "zomer-2026", "Wifi"}) assertFalse(alles.contains(geheim));
        assertTrue(gevraagd.get(gevraagd.size() - 1).startsWith("POST /api/logout"));

        tik("Link delen");
        Intent kies = shadowOf((Activity) a).getNextStartedActivity();
        String tekst = kies.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class).getStringExtra(Intent.EXTRA_TEXT);
        assertEquals("alleen de link, nooit de code erbij", l.adres(), tekst);

        geopend = 1;
        a.delen.overzicht();
        wacht("stand", () -> zoek("1 van 1 keer geopend") != null);
        assertNotNull(zoek("werkt niet meer"));
        geopend = 0;
        a.delen.overzicht();
        wacht("stand", () -> zoek("0 van 1 keer geopend") != null);
        tik("Wifi");
        assertNotNull(zoek(l.code));
        tik("Intrekken");
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        wacht("weg", () -> zoek("De link is weg") != null);
        assertTrue(a.kluis.gedeeld.isEmpty());
        assertTrue(gevraagd.toString().contains("DELETE /api/kluis/geheimlinks/" + l.id));
    }

    @Test public void zoVaakAlsNodigZonderCodeEnZonderNaam() throws Exception {
        koppel();
        c.getSharedPreferences("wachtwoorden", Context.MODE_PRIVATE).edit().putInt("deelKeer", 0).putInt("deelCode", 0).putInt("deelNaam", 0).putInt("deelVerberg", 1).apply();
        a.delen.item(item().id, () -> { });
        tik("Link maken");
        wacht("link", () -> zoek("Je link is klaar") != null);
        WachtwoordLink l = a.kluis.gedeeld.get(0);
        assertTrue(bewaard.has("keer") && bewaard.isNull("keer") && !bewaard.getBoolean("slot") && !bewaard.getBoolean("toon"));
        assertTrue(l.keer == 0 && l.code.isEmpty());
        assertTrue(Geheimlink.open(bewaard.getString("kop"), "", Base64.getUrlDecoder().decode(l.geheim)).getBoolean("verberg"));
    }

    @Test public void weigertDeCloudHetDanStaatDatErbij() throws Exception {
        koppel();
        weiger = 403;
        a.delen.item(item().id, () -> { });
        tik("Link maken");
        wacht("uitleg", () -> zoek("Delen met een link staat uit.") != null);
        assertTrue(a.kluis.gedeeld.isEmpty());
        weiger = 404;
        tik("Link maken");
        wacht("uitleg", () -> zoek("Delen met een link staat uit.") != null);
        uitleg = "{\"message\":\"Route POST:/api/kluis/geheimlinks not found\",\"error\":\"Not Found\",\"statusCode\":404}";
        tik("Link maken");
        wacht("uitleg", () -> zoek("kent Geheim versturen nog niet") != null);
    }

    @Test public void eerstKoppelenEnAlleenHttps() {
        a.delen.overzicht();
        assertNotNull(zoek("Koppel die één keer"));
        for (View v : alle()) if (v instanceof EditText) { ((EditText) v).setText("http://cloud.voorbeeld.test"); break; }
        tik("Koppelen");
        assertNotNull(zoek("moet beginnen met https://"));
        assertTrue(gevraagd.isEmpty());
        assertFalse(CloudKoppeling.gekoppeld(c));
    }

    @Test public void verlopenLinksGaanUitDeKluis() throws Exception {
        koppel();
        java.security.SecureRandom r = new java.security.SecureRandom();
        for (long tot : new long[]{System.currentTimeMillis() - 1, System.currentTimeMillis() + 3600_000L})
            a.kluis.gedeeld.add(new WachtwoordLink(java.util.UUID.randomUUID().toString(), WachtwoordLink.nieuwToken(r), Geheimlink.b64(Geheimlink.nieuweSleutel(r)), "Oud", "", "https://cloud.voorbeeld.test", CloudKoppeling.bij(c), 1, tot, 1));
        a.delen.overzicht();
        assertEquals(1, a.kluis.gedeeld.size());
        wacht("stand", () -> zoek("staat niet meer op je Eigen Cloud") != null);
    }

    private void trekIn() {
        a.delen.overzicht();
        tik("Wifi");
        tik("Intrekken");
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle(); // de knop van een venster werkt pas in de volgende beurt
    }

    @Test public void alleenWegAlsHijEchtWegIs() throws Exception {
        koppel();
        a.delen.item(item().id, () -> { });
        tik("Link maken");
        wacht("link", () -> zoek("Je link is klaar") != null);
        // Het onderdeel staat uit in de cloud: ook een 404, maar de link kan later weer werken.
        weiger = 404;
        uitleg = "{\"error\":\"Dit onderdeel staat uit in deze cloud.\"}";
        trekIn();
        wacht("uitleg", () -> zoek("Dit onderdeel staat uit") != null);
        assertEquals(1, a.kluis.gedeeld.size());
        // Intussen een ander account gekoppeld: daar is hij niet, maar hij werkt misschien nog.
        weiger = 0;
        wisWeg = true;
        CloudKoppeling.bewaar(c, "http://127.0.0.1:" + server.getAddress().getPort(), "ander", "cloudwachtwoord");
        trekIn();
        wacht("uitleg", () -> zoek("met een ander account") != null);
        assertEquals(1, a.kluis.gedeeld.size());
        // Mislukt het terwijl je al ergens anders bent, dan zie je dat toch.
        koppel();
        weiger = 403;
        uitleg = "{\"error\":\"Mag nu niet\"}";
        trekIn();
        a.delen.instellingen();
        wacht("melding", () -> String.valueOf(org.robolectric.shadows.ShadowToast.getTextOfLatestToast()).contains("Intrekken is niet gelukt"));
        assertEquals(1, a.kluis.gedeeld.size());
        // Echt al weg, en ook dat komt door na een schermwissel.
        weiger = 0;
        trekIn();
        a.delen.instellingen();
        wacht("weg", () -> a.kluis.gedeeld.isEmpty());
    }

    private Object veld(String naam, Object zet) throws Exception {
        Field f = WachtwoordenActivity.class.getDeclaredField(naam);
        f.setAccessible(true);
        if (zet != null) f.set(a, zet);
        return f.get(a);
    }

    @Test public void eenNieuweLinkNaHetOverzicht() throws Exception {
        koppel();
        item();
        a.delen.item(a.kluis.items.get(0).id, () -> { });
        tik("Link maken");
        wacht("eerste", () -> zoek("Je link is klaar") != null);
        a.delen.overzicht();
        wacht("stand", () -> zoek("0 van 1 keer geopend") != null);
        a.delen.item(a.kluis.items.get(0).id, () -> { });
        tik("Link maken");
        wacht("tweede", () -> zoek("Je link is klaar") != null);
        assertEquals(2, a.kluis.gedeeld.size());
        assertNotNull(zoek(a.kluis.gedeeld.get(0).code));
        assertNotNull(zoek("Link delen"));
    }

    @Test public void deLinkKomtBinnenTerwijlHetVensterVerborgenIs() throws Exception {
        koppel();
        a.delen.item(item().id, () -> { });
        tik("Link maken");
        a.weg(new Intent("proef.kiezer"), x -> { });
        assertEquals(true, veld("inBron", null));
        java.util.Collection<?> wachtend = (java.util.Collection<?>) veld("wachtend", null);
        wacht("binnen", () -> !wachtend.isEmpty());
        assertNull("niets te zien zolang hij verborgen is", zoek("Je link is klaar"));
        shadowOf(a).receiveResult(new Intent("proef.kiezer"), Activity.RESULT_CANCELED, null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, a.kluis.gedeeld.size());
        assertNotNull(zoek("Je link is klaar"));
        // Intussen naar een ander scherm, en er wordt net een import bewaard: pas daarna in de kluis.
        a.delen.item(a.kluis.items.get(0).id, () -> { });
        tik("Link maken");
        a.delen.instellingen();
        veld("importBewaart", true);
        wacht("binnen", () -> !wachtend.isEmpty());
        assertEquals(1, a.kluis.gedeeld.size());
        veld("importBewaart", false);
        a.alsOpen(() -> { });
        assertEquals(2, a.kluis.gedeeld.size());
    }

    @Test public void neemtDeCloudDeKoppelingNietMeerAan() throws Exception {
        koppel();
        weiger = 401;
        a.delen.item(item().id, () -> { });
        tik("Link maken");
        wacht("uitleg", () -> zoek("Koppel opnieuw bij") != null);
        a.delen.instellingen();
        tik("Eigen Cloud opnieuw koppelen");
        assertNotNull(zoek("Wachtwoord van Eigen Cloud"));
        // Een typefout bij opnieuw koppelen: de uitleg van de cloud zelf, en de oude koppeling blijft staan.
        login = 401;
        a.delen.verbind("http://127.0.0.1:" + server.getAddress().getPort(), "rene", "typefout", (TextView) zoek("Je deelt een geheim"), () -> { });
        wacht("uitleg", () -> zoek("Je Eigen Cloud zegt: ") != null); // de tekst zelf leest Java op de computer bij een 401 niet, Android wel
        assertNull(zoek("Koppel opnieuw bij"));
        login = 0;
        weiger = 0;
        a.delen.overzicht();
        a.delen.item(a.kluis.items.get(0).id, () -> { });
        tik("Link maken");
        wacht("link", () -> zoek("Je link is klaar") != null);
    }
}
