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
 * weer; na een paar dagen komt er een melding. Een herstelbestand van een andere installatie wordt nooit overschreven.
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
            MELD = "herstelMeld", GROOTTE = "herstelGrootte", LOS = "herstelLos";

    /** Na een wijziging van de kluis: straks nakijken (een paar wijzigingen vlak na elkaar samen). */
    static void straks(Context c) {
        if (WACHT.getAndSet(true)) return;
        final Context app = c.getApplicationContext();
        try {
            new Thread(Doorwerken.door("herstelbestand", () -> {
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                WACHT.set(false);
                bijwerken(app, false);
            }), "herstelbestand").start();
        } catch (Throwable e) { WACHT.set(false); }
    }

    /** Eens per dag: staat het bestand er nog, en is het van nu? Een melding als het al dagen niet lukt. */
    static void dagelijks(Context c) {
        bijwerken(c, true);
        SharedPreferences p = WachtwoordInstellingen.prefs(c);
        long vuil = p.getLong(VUIL, 0), nu = System.currentTimeMillis();
        if (vuil > 0 && nu - vuil > MELD_NA && nu - p.getLong(MELD, 0) > 7 * MELD_NA / 3) {
            p.edit().putLong(MELD, nu).apply();
            Care.notify(c, MELDING, Taal.t(c, "Herstelbestand niet bijgewerkt"),
                    Taal.t(c, "Het herstelbestand van je Authenticator kan al een paar dagen niet in je backup-map worden bewaard. Tik om te zien waarom."), "authenticator");
        }
    }

    /**
     * Schrijft het bestand als dat nodig is; {@code kijk} = ook nakijken of het er nog staat. true = het bestand in de map
     * is van nu (of er zijn geen herstelcodes).
     */
    static boolean bijwerken(Context c, boolean kijk) {
        synchronized (BEZIG) {
            SharedPreferences p = WachtwoordInstellingen.prefs(c);
            JSONObject staat;
            JSONArray inhoud;
            try {
                byte[] b = WachtwoordKluis.ontsleuteld(c);
                if (b == null) return true;
                WachtwoordKluis k;
                try { k = WachtwoordKluis.lees(new String(b, StandardCharsets.UTF_8)); }
                finally { java.util.Arrays.fill(b, (byte) 0); }
                staat = k.herstel;
                inhoud = staat == null ? null : WachtwoordHerstel.inhoud(k);
            } catch (Throwable e) {
                App.log(c, "WACHTWOORDEN", "herstelbestand: kluis niet te lezen (" + e.getClass().getSimpleName() + ")");
                return false;
            }
            Uri map = DoelMap.destUri(c);
            if (staat == null) { if (p.getLong(T, 0) > 0) weg(c, map); return true; }
            try {
                String vinger = WachtwoordHerstel.vinger(staat, inhoud), waar = map == null ? "" : kort(map.toString());
                boolean zelfde = vinger.equals(p.getString(VINGER, "")) && waar.equals(p.getString(MAP, ""));
                if (zelfde && !kijk) { if (p.getLong(VUIL, 0) > 0) p.edit().remove(VUIL).remove(FOUT).apply(); return true; }
                if (!zelfde && p.getLong(VUIL, 0) == 0) p.edit().putLong(VUIL, System.currentTimeMillis()).apply();
                if (map == null) throw new Fout("map");
                DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), map);
                DoelMap.DestDir dir = dest.dir(DIR, true);
                DoelMap.Child staatEr = dir.kids.get(NAAM);
                if (zelfde && staatEr != null && !staatEr.dir && (staatEr.size < 0 || staatEr.size == p.getLong(GROOTTE, -1))) {
                    p.edit().remove(VUIL).remove(FOUT).apply();
                    return true;
                }
                if (staatEr != null && !staatEr.dir && !waar.equals(p.getString(MAP, ""))) bewaarOud(c, dest, dir, staatEr, staat);
                long nu = System.currentTimeMillis();
                String html = pagina(c, staat, inhoud, nu);
                DoelMap.schrijf(dest, dir, NAAM, "text/html", html);
                p.edit().putLong(T, nu).putString(VINGER, vinger).putString(MAP, waar)
                        .putLong(GROOTTE, html.getBytes(StandardCharsets.UTF_8).length).remove(VUIL).remove(FOUT).remove(MELD).apply();
                App.log(c, "WACHTWOORDEN", "herstelbestand: bewaard");
                return true;
            } catch (Throwable e) {
                String reden = e instanceof Fout ? e.getMessage() : e instanceof Exception && DoelMap.accessErr((Exception) e) ? "toegang" : "schrijven";
                SharedPreferences.Editor ed = p.edit().putString(FOUT, reden);
                if (p.getLong(VUIL, 0) == 0) ed.putLong(VUIL, System.currentTimeMillis());
                ed.apply();
                App.log(c, "WACHTWOORDEN", "herstelbestand: niet gelukt (" + reden + ("schrijven".equals(reden) ? ", " + e.getClass().getSimpleName() : "") + ")");
                return false;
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

    /**
     * Er staat een herstelbestand dat deze installatie er niet zette (bijvoorbeeld van de telefoon die kwijt is): hetzelfde
     * bestand (zelfde herstelcodes) mag vervangen worden, een ander krijgt een andere naam.
     */
    private static void bewaarOud(Context c, DoelMap.Dest dest, DoelMap.DestDir dir, DoelMap.Child er, JSONObject staat) throws Exception {
        Uri u = DocumentsContract.buildDocumentUriUsingTree(dest.tree, er.docId);
        JSONObject g = null;
        if (er.size <= WachtwoordHerstel.MAX_BESTAND) try (InputStream in = dest.cr.openInputStream(u)) {
            if (in != null) g = WachtwoordHerstel.uitPagina(new String(leesMax(in), StandardCharsets.UTF_8));
        }
        if (g != null && staat.getString("zout").equals(g.optString("zout"))) return;
        String naam = oudeNaam(dir.kids.keySet(), nl.rene.kern.Regio.dayKey(c, System.currentTimeMillis()));
        Uri nieuw = DoelMap.renameVerified(dest, dir.uri, u, naam);
        if (nieuw == null) throw new Fout("oud");
        dir.kids.remove(NAAM);
        dir.kids.put(naam, new DoelMap.Child(DocumentsContract.getDocumentId(nieuw), er.size, er.mod, false));
        App.log(c, "WACHTWOORDEN", "herstelbestand: een ander bestand opzij gezet");
    }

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

    /** Herstelcodes uitgezet: het bestand dat deze installatie schreef gaat ook weg. */
    private static void weg(Context c, Uri map) {
        SharedPreferences p = WachtwoordInstellingen.prefs(c);
        try {
            if (map != null && kort(map.toString()).equals(p.getString(MAP, ""))) {
                DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), map);
                DoelMap.DestDir dir = dest.dir(DIR, false);
                DoelMap.Child er = dir == null ? null : dir.kids.get(NAAM);
                if (er != null && !er.dir && !DocumentsContract.deleteDocument(dest.cr, DocumentsContract.buildDocumentUriUsingTree(dest.tree, er.docId)))
                    throw new Fout("weg");
            }
            SharedPreferences.Editor e = p.edit();
            for (String k : new String[]{T, VINGER, MAP, FOUT, VUIL, MELD, GROOTTE, LOS}) e.remove(k);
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

    /** Is de backup-map een opslag via internet (dus ook te bereiken als de telefoon weg is)? */
    static boolean online(Context c) {
        Uri u = DoelMap.destUri(c);
        return u != null && DoelMap.cloud(u.getAuthority());
    }

    private static String kort(String s) throws Exception {
        return WachtwoordOtp.base64(java.util.Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)), 12));
    }
}
