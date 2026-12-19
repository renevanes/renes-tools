package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Beveiligingscheck: het zuivere deel (getest in BeveiligingTest). BeveiligingScan verzamelt de stand van de telefoon
 * (apps met hun toegang, instellingen); hier wordt daar een lijst bevindingen van gemaakt, en de lijst met bekende
 * stalkerware gelezen. Alles gebeurt op de telefoon. Een bevinding is een aanwijzing, geen bewijs: een app op de
 * telefoon zelf kan niet aantonen dat die telefoon schoon is, en dat zegt het scherm ook.
 */
final class Beveiliging {
    private Beveiliging() { }

    static final int FORMAAT = 1;
    static final String HOOG = "hoog", MIDDEN = "midden", LAAG = "laag";
    static final long DAG = 86_400_000L;
    /** De lijst telt alleen als hij op de echte lijst lijkt (een kapotte of lege download vervangt de vorige niet). */
    static final int MIN_APPS = 40, MIN_PAKKETTEN = 150;
    /** Een opgehaalde lijst moet ook minstens dit deel van de meegeleverde lijst hebben (een halve download telt niet). */
    static final int MIN_PROCENT = 80;
    static final int MAX_LIJST = 4 * 1024 * 1024, MAX_REGEL = 300;
    /** Toegang die veel over iemand zegt; twee of meer bij een verborgen app of een app van buiten de winkel valt op. */
    static final List<String> GEVOELIG = Arrays.asList("mic", "camera", "locatie", "sms", "oproepen", "contacten");
    /** App-winkels: een app die hiervandaan komt, is niet "van buiten de winkel". */
    static final Set<String> WINKELS = new HashSet<>(Arrays.asList(
            "com.android.vending", "com.google.android.feedback", "com.oppo.market", "com.heytap.market", "com.oplus.market",
            "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.mipicks", "com.xiaomi.market",
            "com.amazon.venezia", "org.fdroid.fdroid", "org.fdroid.basic", "com.aurora.store", "dev.imranr.obtainium",
            // installers van de fabrikant en van het overzetten van een oude telefoon: de app kwam oorspronkelijk uit een winkel
            "com.google.android.setupwizard", "com.google.android.apps.restore", "com.facebook.system", "com.samsung.android.app.omcagent",
            "com.sec.android.easyMover", "com.coloros.backuprestore", "com.oplus.backuprestore", "com.oneplus.backuprestore"));

    // ---------------------------------------------------------------- de lijst met bekende stalkerware

    /** Pakketnamen en vingerafdrukken (SHA-1 van het certificaat, hoofdletters) van bekende stalkerware, met de naam erbij. */
    static final class Lijst {
        final Map<String, String> pakketten = new HashMap<>(), certificaten = new HashMap<>();
        /** Servers waar de app gegevens heen stuurt (c2) en websites van de makers, domein → naam (Servercontrole). */
        final Map<String, String> servers = new HashMap<>(), websites = new HashMap<>();
        /** Pakketnamen van bekende spyware uit de lijsten van onderzoekers (Spionlijst), pakket → naam van de bron. */
        final Map<String, String> spyware = new HashMap<>();
        int apps;
        long opgehaald;
        String revisie = "";
        boolean bruikbaar() { return apps >= MIN_APPS && pakketten.size() >= MIN_PAKKETTEN; }
        /** Bruikbaar, en niet veel kleiner dan de lijst die met de app meekwam. */
        boolean bruikbaarNaast(Lijst mee) { return bruikbaar() && (mee == null || pakketten.size() * 100L >= mee.pakketten.size() * (long) MIN_PROCENT); }
    }

    private static String waarde(String s) {
        String v = s.trim();
        int h = v.indexOf(" #");
        if (h >= 0) v = v.substring(0, h).trim();
        if (v.length() >= 2 && (v.charAt(0) == '"' || v.charAt(0) == '\'') && v.charAt(v.length() - 1) == v.charAt(0)) v = v.substring(1, v.length() - 1);
        return v.trim();
    }

    private static boolean pakketnaam(String s) { return s.length() <= 200 && s.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"); }

    /**
     * Leest ioc.yaml van het project stalkerware-indicators (Echap, CC BY 4.0): per app een naam, pakketnamen en
     * certificaten. Bewust geen volledige YAML-lezer: regel voor regel, alleen de vorm die dat bestand heeft, en alles wat
     * er niet op lijkt wordt overgeslagen. Eén doorloop, geen zoekpatronen die lang kunnen duren.
     */
    static Lijst leesLijst(String yaml) {
        Lijst l = new Lijst();
        if (yaml == null || yaml.length() > MAX_LIJST) return l;
        String naam = "", deel = "";
        int van = 0, n = yaml.length();
        while (van < n) {
            int tot = yaml.indexOf('\n', van);
            if (tot < 0) tot = n;
            String regel = yaml.substring(van, tot);
            van = tot + 1;
            if (regel.length() > MAX_REGEL) continue;
            if (regel.endsWith("\r")) regel = regel.substring(0, regel.length() - 1);
            if (regel.startsWith("- name:")) {
                naam = waarde(regel.substring(7));
                if (naam.length() > 60) naam = naam.substring(0, 60);
                deel = "";
                if (!naam.isEmpty()) l.apps++;
                continue;
            }
            String t = regel.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            if (!t.startsWith("- ")) { // een sleutel: "  packages:" of "    domains:"
                int d = t.indexOf(':');
                deel = d > 0 && d == t.length() - 1 ? t.substring(0, d) : "";
                continue;
            }
            if (naam.isEmpty()) continue;
            String v = waarde(t.substring(2));
            if ("packages".equals(deel)) { if (pakketnaam(v) && !l.pakketten.containsKey(v)) l.pakketten.put(v, naam); }
            else if ("domains".equals(deel) || "websites".equals(deel)) {
                String d = Spionlijst.domein(v);
                Map<String, String> m = "domains".equals(deel) ? l.servers : l.websites;
                if (d != null && !Spionlijst.wijdverbreid(d) && !m.containsKey(d) && m.size() < 20_000) m.put(d, naam);
            }
            else if ("certificates".equals(deel)) {
                String c = v.toUpperCase(Locale.ROOT);
                if (c.matches("[0-9A-F]{40}") && !l.certificaten.containsKey(c)) l.certificaten.put(c, naam);
            }
        }
        return l;
    }

    // ---------------------------------------------------------------- bevindingen

    private static boolean heeft(JSONArray a, String s) {
        for (int i = 0; a != null && i < a.length(); i++) if (s.equals(a.optString(i))) return true;
        return false;
    }

    static int gevoelig(JSONObject app) {
        int n = 0;
        JSONArray r = app.optJSONArray("rechten");
        for (String g : GEVOELIG) if (heeft(r, g)) n++;
        return n;
    }

    static String herkomst(JSONObject app) {
        if (app.optBoolean("systeem")) return "systeem";
        String bron = app.optString("installer");
        if (bron.isEmpty()) return "onbekend";
        return WINKELS.contains(bron) ? "winkel" : "buiten";
    }

    static boolean buiten(JSONObject app) { return "buiten".equals(herkomst(app)); }

    static final String[] CONTROLES = {"apps", "lijst", "slot", "root", "ca", "proxy", "vpn", "dns", "adb", "adbwifi",
            "versleuteld", "bootloader", "playprotect", "onbekend", "patch", "wifi", "ontwikkelaar", "automatischeTijd", "schermtijd",
            "scanMeldingen", "achtergrondscan", "doorschakel", "sim", "server"};

    static JSONObject controles(JSONObject toestel, int aantalApps, boolean bruikbareLijst, JSONArray bev, long nu) throws Exception {
        JSONObject uit = new JSONObject();
        for (String id : CONTROLES) uit.put(id, "onbekend");
        if (aantalApps > 0) uit.put("apps", "gecontroleerd");
        if (bruikbareLijst) uit.put("lijst", "gecontroleerd");
        for (String id : new String[]{"slot", "root", "ca", "proxy", "vpn", "dns", "adb", "versleuteld", "bootloader",
                "wifi", "ontwikkelaar", "automatischeTijd", "schermtijd", "scanMeldingen", "achtergrondscan"})
            if (toestel.has(id)) uit.put(id, "nvt".equals(toestel.optString(id)) ? "nvt" : "gecontroleerd");
        if (toestel.has("adbWifi")) uit.put("adbwifi", "gecontroleerd");
        if (toestel.has("doorschakel")) uit.put("doorschakel", "gecontroleerd");
        if (toestel.has("sim")) uit.put("sim", "gecontroleerd");
        if (toestel.optBoolean("servercontrole")) uit.put("server", "gecontroleerd");
        if (toestel.has("playProtect")) uit.put("playprotect", "gecontroleerd");
        if (toestel.has("onbekendeBronnen")) uit.put("onbekend", "gecontroleerd");
        else if (toestel.optInt("sdk") >= 26) uit.put("onbekend", "zelf");
        if (patchDagen(toestel.optString("patch"), nu) >= 0) uit.put("patch", "gecontroleerd");
        for (int i = 0; i < bev.length(); i++) {
            JSONObject b = bev.optJSONObject(i);
            if (b == null) continue;
            String id = b.optString("soort");
            if (uit.has(id)) uit.put(id, "bevinding");
            else if (!b.optString("pkg").isEmpty()) uit.put("apps", "bevinding");
        }
        return uit;
    }

    private static JSONArray gesorteerd(JSONArray waarden) {
        Set<String> uit = new java.util.TreeSet<>();
        for (int i = 0; waarden != null && i < waarden.length(); i++) uit.add(waarden.optString(i));
        return new JSONArray(uit);
    }

    /** Ondertekening, installatie en feitelijke toegang, zonder de appnaam of veranderlijke weergavetekst. */
    static JSONObject appStand(JSONObject a) throws Exception {
        JSONObject stand = new JSONObject().put("eerst", a.optLong("eerst")).put("bij", a.optLong("bij"))
                .put("certs", sha256(gesorteerd(a.optJSONArray("certs")).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .put("rechten", gesorteerd(a.optJSONArray("rechten")))
                .put("herkomst", herkomst(a));
        for (String recht : new String[]{"a11y", "admin", "eigenaar", "meldingen", "toets"}) stand.put(recht, a.optBoolean(recht));
        return stand;
    }

    static JSONObject appStand(JSONArray apps, String eigen) throws Exception {
        JSONObject uit = new JSONObject();
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null || a.optBoolean("systeem") || eigen.equals(a.optString("pkg"))) continue;
            uit.put(a.optString("pkg"), appStand(a));
        }
        return uit;
    }

    private static boolean andereToegang(JSONObject vóór, JSONObject nu) {
        for (String veld : new String[]{"a11y", "admin", "eigenaar", "meldingen", "toets", "rechten"})
            if (!vóór.optString(veld).equals(nu.optString(veld))) return true;
        return false;
    }

    static JSONArray appWijzigingen(JSONObject oud, JSONObject nu, JSONObject namen) throws Exception {
        JSONArray uit = new JSONArray();
        if (oud == null) return uit;
        for (java.util.Iterator<String> it = nu.keys(); it.hasNext();) {
            String pkg = it.next();
            JSONObject vóór = oud.optJSONObject(pkg), na = nu.getJSONObject(pkg);
            if (vóór == null) continue;
            JSONArray reden = new JSONArray();
            if (vóór.optLong("eerst") != na.optLong("eerst")) reden.put("installatie");
            if (vóór.optLong("bij") != na.optLong("bij")) reden.put("update");
            if (!vóór.optString("certs").equals(na.optString("certs"))) reden.put("certificaat");
            if (andereToegang(vóór, na)) reden.put("toegang");
            if (!vóór.optString("herkomst").equals(na.optString("herkomst"))) reden.put("herkomst");
            if (reden.length() > 0) uit.put(new JSONObject().put("pkg", pkg).put("naam", namen.optString(pkg, pkg)).put("reden", reden));
        }
        return uit;
    }

    /** Een eerdere keuze geldt alleen voor dezelfde installatie, toegang en reden. */
    static void versies(JSONArray bev, JSONObject appStand, JSONArray apps) throws Exception {
        Set<String> afwijkendSysteem = new HashSet<>();
        for (int i = 0; i < bev.length(); i++) {
            String pkg = bev.getJSONObject(i).optString("pkg");
            if (!pkg.isEmpty() && !appStand.has(pkg)) afwijkendSysteem.add(pkg);
        }
        JSONObject systeem = new JSONObject();
        for (int i = 0; !afwijkendSysteem.isEmpty() && i < apps.length(); i++) {
            JSONObject a = apps.getJSONObject(i);
            String pkg = a.optString("pkg");
            if (afwijkendSysteem.remove(pkg)) systeem.put(pkg, appStand(a));
        }
        for (int i = 0; i < bev.length(); i++) {
            JSONObject b = bev.getJSONObject(i);
            String pkg = b.optString("pkg");
            JSONObject a = appStand.optJSONObject(pkg);
            if (a == null) a = systeem.optJSONObject(pkg);
            // Servercontrole: "in orde" geldt voor deze servers en deze lijst; een andere server van dezelfde app is nieuw
            String extra = "";
            if ("server".equals(b.optString("soort"))) {
                java.util.List<String> n = new java.util.ArrayList<>();
                JSONArray na = b.optJSONArray("namen");
                for (int k = 0; na != null && k < na.length(); k++) n.add(na.optString(k));
                java.util.Collections.sort(n);
                extra = "|" + b.optString("bekend") + "|" + n + "|" + b.optString("kenmerk"); // kenmerk = alle geraakte servers
            }
            if (a == null) {
                if (!extra.isEmpty()) b.put("versie", sha256(extra.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                continue;
            }
            JSONObject identiteit = new JSONObject(a.toString());
            identiteit.remove("bij"); // gewone app-updates met dezelfde toegang melden we alleen in de tijdlijn
            String basis = identiteit.toString() + "|" + b.optString("ernst") + "|" + b.optBoolean("zeker") + "|" + b.optBoolean("pakketMatch") + extra;
            b.put("versie", sha256(basis.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
    }

    /** Laatste tien handmatige scans, als aantallen. De laatst gescande details blijven apart. */
    static JSONArray historie(JSONArray oud, JSONObject wijzig, long tijd) throws Exception {
        JSONArray uit = new JSONArray();
        if (tijd > 0) {
            JSONObject item = new JSONObject().put("t", tijd);
            for (String id : new String[]{"erbij", "weg", "gewijzigd"}) {
                JSONArray lijst = wijzig.optJSONArray(id);
                item.put(id, lijst == null ? 0 : lijst.length());
            }
            uit.put(item);
        }
        for (int i = 0; oud != null && i < oud.length() && uit.length() < 10; i++) {
            JSONObject item = oud.optJSONObject(i);
            if (item != null) uit.put(item);
        }
        return uit;
    }

    static String sha256(byte[] bytes) throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder uit = new StringBuilder(64);
        for (byte b : digest) uit.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
        return uit.toString();
    }

    static void pasVertrouwd(JSONArray bev, JSONObject keuzes, long nu) throws Exception {
        JSONObject v = keuzes == null ? null : keuzes.optJSONObject("vertrouwd");
        JSONObject versies = keuzes == null ? null : keuzes.optJSONObject("versies");
        JSONObject tijdelijk = keuzes == null ? null : keuzes.optJSONObject("tijdelijk");
        for (int i = 0; bev != null && i < bev.length(); i++) {
            JSONObject b = bev.getJSONObject(i);
            String id = b.optString("id"), versie = b.optString("versie");
            b.remove("vertrouwd");
            if (v != null && v.has(id) && (versie.isEmpty() || (versies != null && versie.equals(versies.optString(id))))
                    && (tijdelijk == null || !tijdelijk.has(id) || tijdelijk.optLong(id) > nu)) b.put("vertrouwd", true);
        }
    }

    /** Heeft de app toegang waarmee hij kan meekijken of de telefoon kan besturen? */
    static boolean bijzonder(JSONObject app) {
        return app.optBoolean("a11y") || app.optBoolean("admin") || app.optBoolean("eigenaar") || app.optBoolean("meldingen");
    }

    private static JSONObject bev(String soort, String sleutel, String ernst, String pkg, String naam) throws Exception {
        return new JSONObject().put("id", soort + (sleutel.isEmpty() ? "" : ":" + sleutel)).put("soort", soort).put("ernst", ernst).put("pkg", pkg).put("naam", naam);
    }

    private static String zwaarder(String a, String b) { return rang(a) >= rang(b) ? a : b; }

    static int rang(String ernst) { return HOOG.equals(ernst) ? 3 : MIDDEN.equals(ernst) ? 2 : LAAG.equals(ernst) ? 1 : 0; }

    /** Hoe oud de beveiligingsupdate is, in dagen; -1 als de datum niet te lezen is. */
    static int patchDagen(String patch, long nu) {
        if (patch == null || !patch.matches("\\d{4}-\\d{2}-\\d{2}")) return -1;
        java.util.GregorianCalendar g = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
        g.clear();
        g.set(Integer.parseInt(patch.substring(0, 4)), Integer.parseInt(patch.substring(5, 7)) - 1, Integer.parseInt(patch.substring(8, 10)));
        long d = (nu - g.getTimeInMillis()) / DAG;
        return d < 0 ? 0 : d > 36_500 ? -1 : (int) d;
    }

    /**
     * Van de stand ({apps:[…], toestel:{…}}, zie BeveiligingScan.stand) naar bevindingen: {id, soort, ernst, pkg, naam, …}.
     * {@code eigen} is het pakket van Tools zelf: dat heeft bewust veel toegang en telt niet mee (het scherm zegt dat).
     * {@code vertrouwd} zijn de id's die Rene zelf als in orde heeft gemarkeerd: die krijgen {@code vertrouwd: true}.
     * Zwaarste eerst, daarna op naam.
     */
    static JSONArray bevindingen(JSONObject stand, Lijst lijst, String eigen, JSONObject vertrouwd, long nu) throws Exception {
        List<JSONObject> uit = new ArrayList<>();
        JSONArray apps = stand == null ? null : stand.optJSONArray("apps");
        for (int i = 0; apps != null && i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null) continue;
            String pkg = a.optString("pkg"), naam = a.optString("naam", pkg);
            if (pkg.isEmpty() || pkg.equals(eigen)) continue;
            boolean systeem = a.optBoolean("systeem");
            // 1. bekende stalkerware: op pakketnaam of op het certificaat waarmee de app ondertekend is
            String bekend = lijst == null ? null : lijst.pakketten.get(pkg);
            boolean opCert = false, opPakket = bekend != null;
            JSONArray certs = a.optJSONArray("certs");
            for (int j = 0; lijst != null && certs != null && j < certs.length(); j++) {
                String hit = lijst.certificaten.get(certs.optString(j).toUpperCase(Locale.ROOT));
                if (hit != null) { bekend = hit; opCert = true; }
            }
            if (bekend != null) { uit.add(bev("stalkerware", pkg, HOOG, pkg, naam).put("bekend", bekend).put("zeker", opCert).put("pakketMatch", opPakket)); continue; }
            String spy = lijst == null ? null : lijst.spyware.get(pkg);
            if (spy != null) { uit.add(bev("spyware", pkg, HOOG, pkg, naam).put("bekend", spy)); continue; }
            if (systeem) continue; // wat bij het systeem hoort, komt van de fabrikant
            boolean buiten = buiten(a), icoon = a.optBoolean("icoon", true);
            int gev = gevoelig(a);
            // 2. geen pictogram en toch meekijken: zo verstopt stalkerware zich
            // (een app die Rene zelf uitschakelde heeft ook geen pictogram en doet niets: die telt hier niet)
            if (!icoon && a.optBoolean("aan", true) && (bijzonder(a) || gev >= 2)) {
                uit.add(bev("verborgen", pkg, buiten || bijzonder(a) ? HOOG : MIDDEN, pkg, naam).put("buiten", buiten));
                continue;
            }
            // 3. bijzondere toegang
            if (a.optBoolean("eigenaar")) uit.add(bev("eigenaar", pkg, HOOG, pkg, naam));
            else if (a.optBoolean("admin")) uit.add(bev("admin", pkg, buiten ? HOOG : MIDDEN, pkg, naam).put("buiten", buiten));
            if (a.optBoolean("a11y")) uit.add(bev("a11y", pkg, buiten ? HOOG : MIDDEN, pkg, naam).put("buiten", buiten));
            if (a.optBoolean("meldingen")) uit.add(bev("meldingen", pkg, buiten ? HOOG : MIDDEN, pkg, naam).put("buiten", buiten));
            if (a.optBoolean("toets")) uit.add(bev("toetsenbord", pkg, buiten ? MIDDEN : LAAG, pkg, naam).put("buiten", buiten));
            // Achtergrondlocatie van een los geïnstalleerde app, ook als hij herkenbaar in de app-lijst staat.
            boolean locatieOpAchtergrond = buiten && a.optBoolean("aan", true) && heeft(a.optJSONArray("rechten"), "locatieAltijd");
            if (locatieOpAchtergrond) uit.add(bev("achtergrondlocatie", pkg, MIDDEN, pkg, naam));
            // De installatiebron staat dan al in de toelichting van de locatiebevinding.
            if (buiten && !bijzonder(a) && !locatieOpAchtergrond) uit.add(bev("buiten", pkg, gev >= 2 ? MIDDEN : LAAG, pkg, naam).put("gevoelig", gev));
        }
        // Servercontrole: apps die een server van bekende spyware of stalkerware opzochten
        JSONArray servers = stand == null ? null : stand.optJSONArray("servers");
        Map<String, String> namen = new HashMap<>();
        for (int i = 0; apps != null && i < apps.length(); i++) { JSONObject a = apps.optJSONObject(i); if (a != null) namen.put(a.optString("pkg"), a.optString("naam", a.optString("pkg"))); }
        for (int i = 0; servers != null && i < servers.length(); i++) {
            JSONObject r = servers.optJSONObject(i);
            if (r == null || r.optString("pkg").isEmpty() || r.optString("pkg").equals(eigen)) continue;
            String pkg = r.optString("pkg"), naam = "android".equals(pkg) ? "Android" : namen.containsKey(pkg) ? namen.get(pkg) : pkg;
            boolean website = "website".equals(r.optString("soort"));
            uit.add(bev("server", pkg, website ? MIDDEN : HOOG, pkg, naam).put("website", website).put("bekend", r.optString("bron"))
                    .put("namen", r.optJSONArray("namen") == null ? new JSONArray() : r.optJSONArray("namen")).put("laatst", r.optLong("laatst"))
                    .put("kenmerk", r.optString("kenmerk")));
        }
        JSONObject t = stand == null ? null : stand.optJSONObject("toestel");
        if (t != null) {
            if (t.optBoolean("doorschakel")) uit.add(bev("doorschakel", "", MIDDEN, "", ""));
            if (!t.optString("simWissel").isEmpty()) uit.add(bev("sim", t.optString("simId"), MIDDEN, "", "").put("wat", t.optString("simWissel")));
            if (t.has("slot") && !t.optBoolean("slot")) uit.add(bev("slot", "", HOOG, "", ""));
            JSONArray root = t.optJSONArray("root");
            if (root != null && root.length() > 0) uit.add(bev("root", "", HOOG, "", "").put("n", root.length()));
            JSONArray ca = t.optJSONArray("ca");
            // per certificaat een bevinding: "in orde" voor het ene certificaat geldt niet voor een volgend
            for (int i = 0; ca != null && i < ca.length(); i++) {
                JSONObject cert = ca.optJSONObject(i);
                if (cert != null && !cert.optString("id").isEmpty()) uit.add(bev("ca", cert.optString("id"), HOOG, "", "").put("certnaam", cert.optString("naam")));
            }
            if (!t.optString("proxy").isEmpty()) uit.add(bev("proxy", t.optString("proxy"), HOOG, "", "").put("adres", t.optString("proxy")));
            if (t.optBoolean("adbWifi")) uit.add(bev("adbwifi", "", HOOG, "", ""));
            if (t.optBoolean("adb")) uit.add(bev("adb", "", MIDDEN, "", ""));
            if (t.optBoolean("vpn") && !t.optBoolean("vpnEigen")) uit.add(bev("vpn", "", MIDDEN, "", ""));
            if (!t.optString("dns").isEmpty()) uit.add(bev("dns", t.optString("dns"), LAAG, "", "").put("adres", t.optString("dns")));
            if (t.has("versleuteld") && !t.optBoolean("versleuteld")) uit.add(bev("versleuteld", "", HOOG, "", ""));
            if ("open".equals(t.optString("bootloader"))) uit.add(bev("bootloader", "", MIDDEN, "", ""));
            if (t.optInt("playProtect", 1) == 0) uit.add(bev("playprotect", "", MIDDEN, "", ""));
            if (t.optBoolean("onbekendeBronnen")) uit.add(bev("onbekend", "", MIDDEN, "", ""));
            String wifi = t.optString("wifi");
            if ("open".equals(wifi) || "wep".equals(wifi)) uit.add(bev("wifi", wifi, MIDDEN, "", "").put("wifi", wifi));
            if (t.optBoolean("ontwikkelaar") && !t.optBoolean("adb") && !t.optBoolean("adbWifi"))
                uit.add(bev("ontwikkelaar", "", LAAG, "", ""));
            if (t.has("automatischeTijd") && !t.optBoolean("automatischeTijd")) uit.add(bev("automatischeTijd", "", LAAG, "", ""));
            if (t.optLong("schermtijd") > 5 * 60_000L) uit.add(bev("schermtijd", "", LAAG, "", ""));
            String meldingen = t.optString("scanMeldingen");
            if ("stil".equals(meldingen) || "app".equals(meldingen) || "kanaal".equals(meldingen))
                uit.add(bev("scanMeldingen", meldingen, MIDDEN, "", "").put("reden", meldingen));
            if ("beperkt".equals(t.optString("achtergrondscan"))) uit.add(bev("achtergrondscan", "", MIDDEN, "", ""));
            int oud = patchDagen(t.optString("patch"), nu);
            if (oud > 180) uit.add(bev("patch", "", oud > 730 ? HOOG : MIDDEN, "", "").put("dagen", oud).put("datum", t.optString("patch")));
        }
        for (JSONObject b : uit) if (vertrouwd != null && vertrouwd.has(b.optString("id"))) b.put("vertrouwd", true);
        java.util.Collections.sort(uit, (x, y) -> {
            int v = Boolean.compare(x.optBoolean("vertrouwd"), y.optBoolean("vertrouwd"));
            if (v != 0) return v;
            int r = rang(y.optString("ernst")) - rang(x.optString("ernst"));
            if (r != 0) return r;
            int s = x.optString("naam").compareToIgnoreCase(y.optString("naam"));
            return s != 0 ? s : x.optString("id").compareTo(y.optString("id"));
        });
        return new JSONArray(uit);
    }

    /** Aantallen per ernst, zonder wat Rene als in orde heeft gemarkeerd: {hoog, midden, laag, vertrouwd}. */
    static JSONObject telling(JSONArray bevindingen) throws Exception {
        int h = 0, m = 0, l = 0, v = 0;
        for (int i = 0; bevindingen != null && i < bevindingen.length(); i++) {
            JSONObject b = bevindingen.optJSONObject(i);
            if (b == null) continue;
            if (b.optBoolean("vertrouwd")) v++;
            else if (HOOG.equals(b.optString("ernst"))) h++;
            else if (MIDDEN.equals(b.optString("ernst"))) m++;
            else l++;
        }
        return new JSONObject().put("hoog", h).put("midden", m).put("laag", l).put("vertrouwd", v);
    }

    /** De zwaarste ernst die nog open staat ("" = niets gevonden). */
    static String ergste(JSONArray bevindingen) {
        String e = "";
        for (int i = 0; bevindingen != null && i < bevindingen.length(); i++) {
            JSONObject b = bevindingen.optJSONObject(i);
            if (b != null && !b.optBoolean("vertrouwd")) e = e.isEmpty() ? b.optString("ernst") : zwaarder(e, b.optString("ernst"));
        }
        return e;
    }

    /**
     * Wat er sinds de vorige scan veranderde aan apps die niet bij het systeem horen: {erbij:[{pkg, naam}], weg:[{pkg, naam}]}.
     * {@code oud} is de lijst {pkg: naam} van toen (null = eerste scan: dan is er niets "veranderd").
     */
    static JSONObject veranderd(JSONObject oud, JSONArray apps) throws Exception {
        JSONArray erbij = new JSONArray(), weg = new JSONArray();
        if (oud != null) {
            Set<String> nu = new HashSet<>();
            for (int i = 0; apps != null && i < apps.length(); i++) {
                JSONObject a = apps.optJSONObject(i);
                if (a == null || a.optBoolean("systeem")) continue;
                nu.add(a.optString("pkg"));
                if (!oud.has(a.optString("pkg"))) erbij.put(new JSONObject().put("pkg", a.optString("pkg")).put("naam", a.optString("naam")));
            }
            for (java.util.Iterator<String> k = oud.keys(); k.hasNext(); ) {
                String p = k.next();
                if (!nu.contains(p)) weg.put(new JSONObject().put("pkg", p).put("naam", oud.optString(p)));
            }
        }
        return new JSONObject().put("erbij", erbij).put("weg", weg);
    }

    /** {pkg: naam} van de apps die niet bij het systeem horen: om de volgende keer mee te vergelijken. */
    static JSONObject bekendeApps(JSONArray apps) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; apps != null && i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a != null && !a.optBoolean("systeem") && !a.optString("pkg").isEmpty()) o.put(a.optString("pkg"), a.optString("naam"));
        }
        return o;
    }

    // ---------------------------------------------------------------- teksten (voor het scherm en voor Signalen)

    /** Korte titel van een bevinding, in de taal van de app ({@code c} mag null zijn: dan Nederlands). */
    static String titel(Context c, JSONObject b) {
        String naam = b.optString("naam");
        switch (b.optString("soort")) {
            case "stalkerware": return Taal.t(c, "{naam} staat op de lijst met bekende stalkerware", "naam", naam);
            case "spyware": return Taal.t(c, "{naam} staat op een lijst met bekende spyware", "naam", naam);
            case "server": return b.optBoolean("website") ? Taal.t(c, "{naam} zocht de website van een maker van stalkerware op", "naam", naam)
                    : Taal.t(c, "{naam} zocht een server van bekende spyware op", "naam", naam);
            case "doorschakel": return Taal.t(c, "Al je oproepen worden doorgeschakeld");
            case "sim": return Taal.t(c, "Er zit een andere SIM of provider in dan bij je vorige eigen scan");
            case "verborgen": return Taal.t(c, "{naam} is verborgen en kan meekijken", "naam", naam);
            case "eigenaar": return Taal.t(c, "{naam} beheert deze telefoon", "naam", naam);
            case "admin": return Taal.t(c, "{naam} is apparaatbeheerder", "naam", naam);
            case "a11y": return Taal.t(c, "{naam} kan je scherm lezen en bedienen", "naam", naam);
            case "meldingen": return Taal.t(c, "{naam} leest al je meldingen", "naam", naam);
            case "toetsenbord": return Taal.t(c, "{naam} is een toetsenbord dat aan staat", "naam", naam);
            case "buiten": return Taal.t(c, "{naam} komt niet uit een app-winkel", "naam", naam);
            case "slot": return Taal.t(c, "Je telefoon heeft geen schermvergrendeling");
            case "root": return Taal.t(c, "Er zijn sporen van root-toegang");
            case "ca": return Taal.t(c, "Er is een eigen certificaat geïnstalleerd");
            case "proxy": return Taal.t(c, "Je internetverkeer loopt via een proxy");
            case "adbwifi": return Taal.t(c, "Draadloze foutopsporing staat aan");
            case "adb": return Taal.t(c, "USB-foutopsporing staat aan");
            case "vpn": return Taal.t(c, "Er loopt een VPN van een andere app");
            case "dns": return Taal.t(c, "Er is een eigen DNS-server ingesteld");
            case "versleuteld": return Taal.t(c, "De opslag van je telefoon is niet versleuteld");
            case "bootloader": return Taal.t(c, "De bootloader is ontgrendeld");
            case "playprotect": return Taal.t(c, "Play Protect lijkt uit te staan");
            case "onbekend": return Taal.t(c, "Apps van onbekende bronnen installeren staat aan");
            case "patch": return Taal.t(c, "De beveiligingsupdate is oud");
            case "wifi": return Taal.t(c, "Je wifi-verbinding gebruikt zwakke of geen beveiliging");
            case "ontwikkelaar": return Taal.t(c, "Opties voor ontwikkelaars staan aan");
            case "automatischeTijd": return Taal.t(c, "Datum en tijd worden handmatig ingesteld");
            case "schermtijd": return Taal.t(c, "Het scherm blijft bij inactiviteit langer dan vijf minuten aan");
            case "scanMeldingen": return Taal.t(c, "Android of Tools houdt meldingen van de bewaking tegen");
            case "achtergrondscan": return Taal.t(c, "Android beperkt de bewaking op de achtergrond");
            case "achtergrondlocatie": return Taal.t(c, "{naam} heeft toegang tot je locatie op de achtergrond", "naam", naam);
            default: return Taal.t(c, "Bevinding");
        }
    }

    /**
     * Sinds wanneer elke bevinding er (onafgebroken) is: overgenomen van de vorige scan, anders nu. Verdwijnt een bevinding
     * en komt hij later terug, dan is dat een nieuwe (en wordt hij opnieuw gemeld).
     */
    static void sinds(JSONArray bevindingen, JSONArray vorige, long nu) throws Exception {
        Map<String, Long> was = new HashMap<>();
        for (int i = 0; vorige != null && i < vorige.length(); i++) {
            JSONObject b = vorige.optJSONObject(i);
            if (b != null && b.optLong("sinds") > 0) was.put(b.optString("id") + "|" + b.optString("versie"), b.optLong("sinds"));
        }
        for (int i = 0; bevindingen != null && i < bevindingen.length(); i++) {
            JSONObject b = bevindingen.optJSONObject(i);
            if (b == null) continue;
            Long s = was.get(b.optString("id") + "|" + b.optString("versie"));
            b.put("sinds", s == null ? nu : s);
        }
    }

    static final long VERGEET_NA = 30 * DAG;
    static final int MAX_VERTROUWD = 500;

    /**
     * Wat Rene als in orde markeerde, bijhouden: een bevinding die {@link #VERGEET_NA} lang weg is, is niet meer "in orde"
     * als hij daarna terugkomt (een app die weg was en opnieuw geplaatst wordt, hoort weer op te vallen).
     * {@code keuzes}: {vertrouwd:{id: tijd}, afwezig:{id: sinds wanneer weg}}. Geeft waar als er iets veranderde.
     */
    static boolean ruimVertrouwd(JSONObject keuzes, JSONArray bevindingen, long nu) throws Exception {
        JSONObject v = keuzes.optJSONObject("vertrouwd");
        if (v == null || v.length() == 0) return false;
        JSONObject weg = keuzes.optJSONObject("afwezig");
        JSONObject versies = keuzes.optJSONObject("versies"), tijdelijk = keuzes.optJSONObject("tijdelijk");
        if (weg == null) weg = new JSONObject();
        Map<String, String> er = new HashMap<>();
        for (int i = 0; bevindingen != null && i < bevindingen.length(); i++) {
            JSONObject b = bevindingen.optJSONObject(i);
            if (b != null) er.put(b.optString("id"), b.optString("versie"));
        }
        boolean anders = false;
        List<String> ids = new ArrayList<>();
        for (java.util.Iterator<String> k = v.keys(); k.hasNext(); ) ids.add(k.next());
        for (String id : ids) {
            String versie = er.get(id);
            if ((weg.has(id) && nu - weg.optLong(id) >= VERGEET_NA)
                    || (tijdelijk != null && tijdelijk.has(id) && tijdelijk.optLong(id) <= nu)
                    || (versie != null && !versie.isEmpty() && (versies == null || !versie.equals(versies.optString(id))))) {
                v.remove(id);
                weg.remove(id);
                if (versies != null) versies.remove(id);
                if (tijdelijk != null) tijdelijk.remove(id);
                anders = true;
            } else if (versie != null) {
                if (weg.has(id)) { weg.remove(id); anders = true; }
            } else if (!weg.has(id)) { weg.put(id, nu); anders = true; }
        }
        if (anders) keuzes.put("vertrouwd", v).put("afwezig", weg);
        return anders;
    }

    /** Berichten voor Signalen: wat nog open staat en ernstig genoeg is om te melden (hoog en midden), zwaarste eerst. */
    static List<JSONObject> teMelden(JSONArray bevindingen) {
        List<JSONObject> uit = new ArrayList<>();
        for (int i = 0; bevindingen != null && i < bevindingen.length(); i++) {
            JSONObject b = bevindingen.optJSONObject(i);
            if (b != null && !b.optBoolean("vertrouwd") && rang(b.optString("ernst")) >= 2) uit.add(b);
        }
        return uit;
    }

    // ---------------------------------------------------------------- dataverbruik

    /**
     * Dataverbruik per app samenvoegen en sorteren op wat er verstuurd is (meeste eerst): een app die veel verstuurt
     * zonder dat je hem gebruikt, valt zo op. {@code rijen}: {pkg, naam, systeem, tx, rx}; hooguit {@code max} terug.
     */
    static JSONArray verbruik(List<JSONObject> rijen, int max) throws Exception {
        Map<String, JSONObject> per = new HashMap<>();
        for (JSONObject r : rijen) {
            if (r == null || r.optString("pkg").isEmpty()) continue;
            JSONObject al = per.get(r.optString("pkg"));
            if (al == null) per.put(r.optString("pkg"), new JSONObject(r.toString()));
            else for (String veld : new String[]{"tx", "rx", "wifiTx", "wifiRx", "mobielTx", "mobielRx"})
                al.put(veld, al.optLong(veld) + r.optLong(veld));
        }
        List<JSONObject> l = new ArrayList<>(per.values());
        java.util.Collections.sort(l, (x, y) -> {
            int v = Long.compare(y.optLong("tx"), x.optLong("tx"));
            return v != 0 ? v : x.optString("pkg").compareTo(y.optString("pkg"));
        });
        JSONArray uit = new JSONArray();
        for (JSONObject o : l) { if (o.optLong("tx") + o.optLong("rx") <= 0) continue; if (uit.length() >= max) break; uit.put(o); }
        return uit;
    }
}
