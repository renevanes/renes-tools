package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Taal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Het herstelbestand van de authenticator ({@link WachtwoordHerstel}) in de backup-map: {@code Authenticator/herstelbestand.html}
 * (keuze van Rene, 23-12-2026: "Backup-map, vanzelf bijgewerkt"). Na elke wijziging van de kluis kijkt hij of er iets
 * veranderde dat in het bestand hoort en schrijft het dan opnieuw. Lukt dat niet, dan probeert het dagelijkse onderhoud het
 * weer; na een paar dagen komt er een melding. Vóór vervangen of weghalen leest hij wat er staat: alleen het bestand dat
 * deze installatie zelf schreef, of een bestand met niets erin wat de kluis niet heeft, mag weg. De rest (van een andere
 * telefoon, of nieuwer dan een teruggezette backup) gaat opzij onder een andere naam. Vervangt een andere telefoon steeds
 * dit bestand (twee telefoons met dezelfde map), dan krijgt deze installatie een eigen bestandsnaam ({@link #naam}).
 */
final class WachtwoordHerstelMap {
    private WachtwoordHerstelMap() { }

    static final String DIR = "Authenticator", NAAM = "herstelbestand.html";
    static final long MELD_NA = 3L * 24 * 3600 * 1000;
    private static final int MELDING = 4313;
    private static final Object BEZIG = new Object();
    private static final AtomicBoolean WACHT = new AtomicBoolean();

    /** De stand in het instellingenbestand; geen namen of geheimen, en niet in backups (AppData.KEY_SKIP). */
    static final String T = "herstelT", VINGER = "herstelVinger", MAP = "herstelMap", FOUT = "herstelFout", VUIL = "herstelVuil",
            MELD = "herstelMeld", LOS = "herstelLos",
            /** Controlegetal van het bestand zoals deze installatie het schreef. */
            EIGEN = "herstelEigen",
            /** Hetzelfde voor het bestand dat nu geschreven wordt (stopt de app halverwege, dan is het toch van ons). */
            STRAKS = "herstelStraks",
            /** Bij welke set herstelcodes het bestand in de map hoort (controlegetal van het zout). */
            SET = "herstelSet",
            /** De naam van een ander herstelbestand dat opzij gezet is en waar Rene nog naar moet kijken. */
            OPZIJ = "herstelOpzij",
            /** Een eigen bestandsnaam, als een andere telefoon het gewone bestand bijhoudt. */
            BESTAND = "herstelBestand",
            /** Rene moet nog zien dat het bestand een andere naam kreeg. */
            HERNOEMD = "herstelHernoemd",
            /** Rene zette deze set herstelcodes zelf uit ({@link #set}): alleen dan mag het bestand weg. */
            UIT = "herstelUit";
    static final int GOED = 0, GEEN = 1, MISLUKT = 2, NIET_BEWAARD = 3;

    /** Hoe het herstelbestand van deze installatie heet. */
    static String naam(Context c) {
        String n = WachtwoordInstellingen.prefs(c).getString(BESTAND, "");
        return n.isEmpty() ? NAAM : n;
    }

    /**
     * Na een wijziging van de kluis: straks nakijken (een paar wijzigingen vlak na elkaar samen). {@code codes} = de kluis
     * kan herstelcodes hebben; zonder (en niet zelf uitgezet: dan valt er niets weg te halen) blijft alles stil. Eerst
     * wachten en pas dan {@link Doorwerken}: anders zou elke wijziging de voorgronddienst starten.
     */
    static void straks(Context c, boolean codes) {
        final Context app = c.getApplicationContext();
        if (!codes && WachtwoordInstellingen.prefs(app).getString(UIT, "").isEmpty()) return;
        if (WACHT.getAndSet(true)) return;
        try {
            new Thread(App.veilig(() -> {
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                WACHT.set(false);
                Doorwerken.door("herstelbestand", () -> bijwerken(app, false, null)).run();
            }), "herstelbestand").start();
        } catch (Throwable e) { WACHT.set(false); }
    }

    /** Na het terugzetten van een backup kan het bestand in de map nieuwer zijn dan de kluis: niet meer als eigen bestand zien. */
    static void naTerugzetten(Context c) {
        synchronized (BEZIG) { WachtwoordInstellingen.prefs(c).edit().remove(VINGER).remove(EIGEN).remove(STRAKS).remove(UIT).commit(); }
    }

    /** Eens per dag: staat het bestand er nog, en is het van nu? Een melding als het al dagen niet lukt. */
    static void dagelijks(Context c) {
        bijwerken(c, true, null);
        SharedPreferences p = WachtwoordInstellingen.prefs(c);
        long vuil = p.getLong(VUIL, 0), nu = System.currentTimeMillis();
        if (vuil > 0 && nu - vuil > MELD_NA && nu - p.getLong(MELD, 0) > 7 * MELD_NA / 3) {
            p.edit().putLong(MELD, nu).apply();
            Care.notify(c, MELDING, Taal.t(c, "Herstelbestand niet bijgewerkt"),
                    Taal.t(c, "Het herstelbestand van je Authenticator kan al een paar dagen niet in je backup-map worden bewaard. Tik om te zien waarom."), "authenticator");
        }
    }

    /**
     * Schrijft het bestand als dat nodig is; {@code kijk} = ook nakijken of het er nog staat zoals het hoort.
     * {@link #GOED} = het bestand in de map is van nu, {@link #GEEN} = geen kluis of geen herstelcodes, {@link #MISLUKT}
     * (de reden in {@link #FOUT}), {@link #NIET_BEWAARD} = de kluis op schijf heeft niet de set codes {@code zout}.
     */
    static int bijwerken(Context c, boolean kijk, String zout) {
        synchronized (BEZIG) {
            SharedPreferences p = WachtwoordInstellingen.prefs(c);
            JSONObject staat;
            JSONArray inhoud;
            try {
                byte[] b = WachtwoordKluis.ontsleuteld(c);
                if (b == null) return zout == null ? GEEN : NIET_BEWAARD;
                WachtwoordKluis k;
                try { k = WachtwoordKluis.lees(new String(b, StandardCharsets.UTF_8)); }
                finally { java.util.Arrays.fill(b, (byte) 0); }
                staat = k.herstel;
                inhoud = staat == null ? null : WachtwoordHerstel.inhoud(k);
            } catch (Throwable e) {
                App.log(c, "WACHTWOORDEN", "herstelbestand: kluis niet te lezen (" + e.getClass().getSimpleName() + ")");
                return MISLUKT;
            }
            if (zout != null && (staat == null || !zout.equals(staat.optString("zout")))) return NIET_BEWAARD;
            Uri map = DoelMap.destUri(c);
            // Geen codes in de kluis: alleen weghalen als Rene ze zelf uitzette, niet na het terugzetten van een oudere backup.
            if (staat == null) { if (!p.getString(UIT, "").isEmpty()) weg(c, map); return GEEN; }
            try {
                String uit = p.getString(UIT, "");
                if (!uit.isEmpty() && !uit.equals(set(staat))) p.edit().remove(UIT).apply(); // er zijn weer nieuwe codes
                String vinger = WachtwoordHerstel.vinger(staat, inhoud), waar = map == null ? "" : kort(map.toString());
                boolean zelfde = vinger.equals(p.getString(VINGER, "")) && waar.equals(p.getString(MAP, ""));
                if (zelfde && !kijk) { if (p.getLong(VUIL, 0) > 0) p.edit().remove(VUIL).remove(FOUT).apply(); return GOED; }
                if (!zelfde && p.getLong(VUIL, 0) == 0) p.edit().putLong(VUIL, System.currentTimeMillis()).apply();
                if (map == null) throw new Fout("map");
                DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), map);
                DoelMap.DestDir dir = dest.dir(DIR, true);
                String naam = naam(c);
                DoelMap.Child er = dir.kids.get(naam);
                if (er != null && !er.dir) {
                    String tekst = lees(dest, er);
                    boolean eigen = vanOns(p, tekst);
                    if (zelfde && eigen) { p.edit().remove(VUIL).remove(FOUT).apply(); return GOED; }
                    if (!eigen && (tekst == null || !WachtwoordHerstel.magWeg(WachtwoordHerstel.uitPagina(tekst), staat, inhoud))) {
                        // Stond hier eerder ons eigen bestand, dan houdt een andere telefoon het nu bij: zelf een andere naam.
                        boolean stond = !p.getString(EIGEN, "").isEmpty() && waar.equals(p.getString(MAP, ""));
                        if (!stond || !naam.equals(NAAM)) opzij(c, dest, dir, er, naam);
                        else {
                            SecureRandom r = new SecureRandom();
                            do naam = eigenNaam(r); while (dir.kids.containsKey(naam));
                            p.edit().putString(BESTAND, naam).putBoolean(HERNOEMD, true).apply();
                            App.log(c, "WACHTWOORDEN", "herstelbestand: eigen naam, een andere telefoon gebruikt dezelfde map");
                        }
                    }
                }
                long nu = System.currentTimeMillis();
                String html = pagina(c, staat, inhoud, nu);
                p.edit().putString(STRAKS, kort(html)).commit();
                DoelMap.schrijf(dest, dir, naam, "text/html", html);
                p.edit().putLong(T, nu).putString(VINGER, vinger).putString(MAP, waar)
                        .putString(EIGEN, kort(html)).putString(SET, set(staat)).remove(STRAKS).remove(VUIL).remove(FOUT).remove(MELD).apply();
                App.log(c, "WACHTWOORDEN", "herstelbestand: bewaard");
                return GOED;
            } catch (Throwable e) {
                String reden = e instanceof Fout ? e.getMessage() : e instanceof Exception && DoelMap.accessErr((Exception) e) ? "toegang" : "schrijven";
                SharedPreferences.Editor ed = p.edit().putString(FOUT, reden).remove(VINGER); // ook zonder wijziging opnieuw proberen
                if (p.getLong(VUIL, 0) == 0) ed.putLong(VUIL, System.currentTimeMillis());
                ed.apply();
                App.log(c, "WACHTWOORDEN", "herstelbestand: niet gelukt (" + reden + ("schrijven".equals(reden) ? ", " + e.getClass().getSimpleName() : "") + ")");
                return MISLUKT;
            }
        }
    }

    /** Een vaste reden (map = geen backup-map gekozen, oud = een ander herstelbestand kon niet opzij). */
    static final class Fout extends Exception { Fout(String reden) { super(reden); } }

    /** De pagina met de gegevens van nu, ook voor "Ergens anders bewaren". */
    static String pagina(Context c, JSONObject staat, JSONArray inhoud, long nu) throws Exception {
        return WachtwoordHerstel.pagina(asset(c, NAAM), asset(c, "vendor/qrcode.js"),
                WachtwoordHerstel.gegevens(staat, inhoud, nu, new SecureRandom()));
    }

    static String asset(Context c, String naam) throws Exception {
        try (InputStream in = c.getAssets().open(naam)) { return new String(SelfTest.readAll(in), StandardCharsets.UTF_8); }
    }

    /** Het bestand dat er nu staat; null = te groot voor een herstelbestand. */
    private static String lees(DoelMap.Dest dest, DoelMap.Child er) throws Exception {
        if (er.size > WachtwoordHerstel.MAX_BESTAND) return null;
        try (InputStream in = dest.cr.openInputStream(DocumentsContract.buildDocumentUriUsingTree(dest.tree, er.docId))) {
            if (in == null) throw new java.io.IOException("leeg");
            String tekst = new String(leesMax(in), StandardCharsets.UTF_8);
            dest.nogDaar(); // een half gelezen bestand lijkt anders dat van een ander
            return tekst;
        }
    }

    /** Een bestand met iets erin wat deze kluis niet heeft (of dat niet te openen is) krijgt een andere naam. */
    private static void opzij(Context c, DoelMap.Dest dest, DoelMap.DestDir dir, DoelMap.Child er, String van) throws Exception {
        String naam = oudeNaam(dir.kids.keySet(), nl.rene.kern.Regio.dayKey(c, System.currentTimeMillis()));
        Uri nieuw = DoelMap.renameVerified(dest, dir.uri, DocumentsContract.buildDocumentUriUsingTree(dest.tree, er.docId), naam);
        if (nieuw == null) throw new Fout("oud");
        dir.kids.remove(van);
        dir.kids.put(naam, new DoelMap.Child(DocumentsContract.getDocumentId(nieuw), er.size, er.mod, false));
        WachtwoordInstellingen.prefs(c).edit().putString(OPZIJ, naam).apply();
        App.log(c, "WACHTWOORDEN", "herstelbestand: een ander bestand opzij gezet");
    }

    /** Hoort het bestand in de map nog bij een vorige set herstelcodes? */
    static boolean vorigeSet(Context c, JSONObject staat) {
        String s = WachtwoordInstellingen.prefs(c).getString(SET, "");
        try { return !s.isEmpty() && !s.equals(set(staat)); } catch (Exception e) { return false; }
    }

    /** Schreef deze installatie precies dit bestand? */
    private static boolean vanOns(SharedPreferences p, String tekst) throws Exception {
        if (tekst == null) return false;
        String k = kort(tekst);
        return k.equals(p.getString(EIGEN, "")) || k.equals(p.getString(STRAKS, ""));
    }

    static String set(JSONObject staat) throws Exception { return kort(staat.getString("zout")); }

    /** Zuiver: een naam die alleen deze installatie gebruikt. */
    static String eigenNaam(SecureRandom r) { return "herstelbestand " + String.format(java.util.Locale.ROOT, "%04x", r.nextInt(0x10000)) + ".html"; }

    /** Zuiver: een vrije naam voor een ouder herstelbestand. */
    static String oudeNaam(java.util.Set<String> bezet, String dag) {
        String basis = "herstelbestand ouder " + dag;
        for (int n = 1; ; n++) {
            String s = basis + (n == 1 ? "" : " (" + n + ")") + ".html";
            if (!bezet.contains(s)) return s;
        }
    }

    /** Leest hooguit {@link WachtwoordHerstel#MAX_BESTAND} bytes; meer = een fout. */
    static byte[] leesMax(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) {
            o.write(b, 0, n);
            if (o.size() > WachtwoordHerstel.MAX_BESTAND) throw new java.io.IOException("te groot");
        }
        return o.toByteArray();
    }

    /** Herstelcodes uitgezet: het bestand dat deze installatie schreef gaat ook weg (een ander bestand blijft staan). */
    private static void weg(Context c, Uri map) {
        SharedPreferences p = WachtwoordInstellingen.prefs(c);
        try {
            if (map != null && kort(map.toString()).equals(p.getString(MAP, ""))) {
                DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), map);
                DoelMap.DestDir dir = dest.dir(DIR, false);
                DoelMap.Child er = dir == null ? null : dir.kids.get(naam(c));
                String tekst = er == null || er.dir ? null : lees(dest, er);
                if (vanOns(p, tekst) && !DocumentsContract.deleteDocument(dest.cr, DocumentsContract.buildDocumentUriUsingTree(dest.tree, er.docId)))
                    throw new Fout("weg");
            }
            SharedPreferences.Editor e = p.edit();
            for (String k : new String[]{T, VINGER, MAP, FOUT, VUIL, MELD, LOS, EIGEN, STRAKS, SET, BESTAND, HERNOEMD, UIT}) e.remove(k); // OPZIJ blijft: dat bestand staat er nog
            e.apply();
            App.log(c, "WACHTWOORDEN", "herstelbestand: weggehaald");
        } catch (Throwable e) { App.log(c, "WACHTWOORDEN", "herstelbestand: weghalen niet gelukt (" + e.getClass().getSimpleName() + ")"); }
    }

    /** Waarom het bestand niet van nu is, in gewone taal; "" = er is niets mis. */
    static String waarom(Context c) {
        switch (WachtwoordInstellingen.prefs(c).getString(FOUT, "")) {
            case "": return "";
            case "map": return Taal.t(c, "Er is nog geen backup-map gekozen.");
            case "toegang": return Taal.t(c, "Tools kan niet meer bij je backup-map. Kies de map opnieuw.");
            case "oud": return Taal.t(c, "Er staat een ander herstelbestand in de map dat niet opzij gezet kon worden.");
            default: return Taal.t(c, "Schrijven in je backup-map lukte niet. Tools probeert het vanzelf opnieuw.");
        }
    }

    /** Staat precies deze kluis in het bestand dat het laatst bewaard is? */
    static boolean vanNu(Context c, WachtwoordKluis k) {
        try { return WachtwoordHerstel.vinger(k.herstel, WachtwoordHerstel.inhoud(k)).equals(WachtwoordInstellingen.prefs(c).getString(VINGER, "")); }
        catch (Exception e) { return false; }
    }

    /** Is de backup-map een opslag via internet (dus ook te bereiken als de telefoon weg is)? */
    static boolean online(Context c) {
        Uri u = DoelMap.destUri(c);
        return u != null && DoelMap.cloud(u.getAuthority());
    }

    private static String kort(String s) throws Exception {
        return WachtwoordOtp.base64(java.util.Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)), 12));
    }
}
