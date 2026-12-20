package nl.rene.tools;

import nl.rene.kern.Updater;

import nl.rene.kern.Taal;

import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Beveiligingscheck: de stand van de telefoon verzamelen (apps met hun toegang, instellingen), de lijst met bekende
 * stalkerware beheren en de uitkomst bewaren. Alles blijft op de telefoon: de lijst wordt in zijn geheel opgehaald en
 * hier vergeleken; er gaat niets over de apps van Rene naar buiten. In het logboek (soort VEILIG) alleen aantallen en
 * vaste woorden, nooit namen van apps.
 */
final class BeveiligingScan {
    private BeveiligingScan() { }

    static final String MAP = "beveiliging", ASSET = "beveiliging-stalkerware.yaml", PREFS = "beveiliging";
    /** De lijst van Echap (CC BY 4.0). Het bestand wordt in zijn geheel opgehaald; er gaat niets van de telefoon mee. */
    static final String LIJST_URL = "https://raw.githubusercontent.com/AssoEchap/stalkerware-indicators/master/ioc.yaml";
    static final long LIJST_ELKE = 7 * Beveiliging.DAG;
    static final AtomicBoolean BEZIG = new AtomicBoolean(false), LIJST_BEZIG = new AtomicBoolean(false);

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static File map(Context c) { File d = new File(c.getFilesDir(), MAP); if (!d.isDirectory()) d.mkdirs(); return d; }

    private static File lijstBestand(Context c) { return new File(new File(c.getCacheDir(), MAP), "ioc.yaml"); }

    // ---------------------------------------------------------------- opslag

    private static JSONObject lees(Context c, String naam) {
        File f = new File(map(c), naam);
        if (!f.isFile()) return new JSONObject();
        try {
            JSONObject o = new JSONObject(Contacts.readText(f, false));
            return o.optInt("format", Beveiliging.FORMAAT) > Beveiliging.FORMAAT ? null : o;
        } catch (Exception e) { return null; }
    }

    private static void schrijf(Context c, String naam, JSONObject o) throws Exception {
        o.put("format", Beveiliging.FORMAAT);
        Contacts.writeText(new File(map(c), naam), o.toString(), false); // schrijft eerst een .tmp en hernoemt dan
    }

    /** Het oorspronkelijke scanmoment voor rapporten, met keuzes zoals die bij de scan golden. */
    static synchronized JSONObject bewaardeScan(Context c) { return lees(c, "scan.json"); }

    /** De laatste uitkomst ({} = nog niet gescand, null = niet leesbaar). */
    static synchronized JSONObject uitkomst(Context c) throws Exception {
        JSONObject u = lees(c, "scan.json");
        JSONArray bev = u == null ? null : u.optJSONArray("bevindingen");
        if (bev != null) {
            Beveiliging.pasVertrouwd(bev, lees(c, "keuzes.json"), System.currentTimeMillis());
            u.put("telling", Beveiliging.telling(bev)).put("ergste", Beveiliging.ergste(bev));
        }
        return u;
    }

    static synchronized boolean keuzesOnleesbaar(Context c) { return lees(c, "keuzes.json") == null; }

    /** Een beschadigd bestand alleen na een bewuste keuze overschrijven. */
    static synchronized boolean herstelKeuzes(Context c) {
        try {
            if (!keuzesOnleesbaar(c)) return false;
            schrijf(c, "keuzes.json", new JSONObject());
            return true;
        } catch (Exception e) { return false; }
    }

    static synchronized boolean vertrouw(Context c, String id, String actie, String versie) {
        try {
            if (id == null || id.isEmpty() || id.length() > 300 || !("0".equals(actie) || "1".equals(actie) || "dag".equals(actie))) return false;
            boolean aan = !"0".equals(actie);
            JSONObject k = lees(c, "keuzes.json");
            if (k == null) return false;
            JSONObject v = onderdeel(k, "vertrouwd"), versies = onderdeel(k, "versies"), tijdelijk = onderdeel(k, "tijdelijk");
            JSONObject u = lees(c, "scan.json"), b = null;
            JSONArray bev = u == null ? null : u.optJSONArray("bevindingen");
            for (int i = 0; bev != null && i < bev.length(); i++) {
                JSONObject gevonden = bev.optJSONObject(i);
                if (gevonden != null && id.equals(gevonden.optString("id"))) { b = gevonden; break; }
            }
            if (aan && (b == null || !b.optString("versie").equals(versie) || (!v.has(id) && v.length() >= Beveiliging.MAX_VERTROUWD))) return false;
            if (aan && "wifi".equals(b.optString("soort")) && !"dag".equals(actie)) return false;
            tijdelijk.remove(id);
            if (aan) {
                long nu = System.currentTimeMillis();
                v.put(id, nu);
                versies.put(id, b.optString("versie"));
                if ("dag".equals(actie)) tijdelijk.put(id, nu + Beveiliging.DAG);
            } else {
                v.remove(id);
                versies.remove(id);
            }
            if (k.optJSONObject("afwezig") != null) k.optJSONObject("afwezig").remove(id);
            schrijf(c, "keuzes.json", k);
            return true;
        } catch (Exception e) { return false; }
    }

    private static JSONObject onderdeel(JSONObject o, String sleutel) throws Exception {
        JSONObject deel = o.optJSONObject(sleutel);
        if (deel != null) return deel;
        deel = new JSONObject();
        o.put(sleutel, deel);
        return deel;
    }

    // ---------------------------------------------------------------- de lijst met bekende stalkerware

    private static Beveiliging.Lijst leesLijst(byte[] bytes) throws Exception {
        Beveiliging.Lijst lijst = Beveiliging.leesLijst(new String(bytes, StandardCharsets.UTF_8));
        lijst.revisie = Beveiliging.sha256(bytes);
        return lijst;
    }

    /** De nieuwste bruikbare lijst: de opgehaalde, anders die met de app meekwam. */
    static Beveiliging.Lijst lijst(Context c) {
        File f = lijstBestand(c);
        if (f.isFile() && f.length() <= Beveiliging.MAX_LIJST) {
            try (InputStream in = new java.io.FileInputStream(f)) {
                Beveiliging.Lijst l = leesLijst(Facturen.lees(in, Beveiliging.MAX_LIJST));
                if (l.bruikbaarNaast(meegeleverd(c))) { l.opgehaald = prefs(c).getLong("lijstT", 0); return l; }
            } catch (Throwable ignored) { }
        }
        return meegeleverd(c);
    }

    /** De lijst die met de app meekwam. */
    static Beveiliging.Lijst meegeleverd(Context c) {
        try (InputStream in = c.getAssets().open(ASSET)) { return leesLijst(Facturen.lees(in, Beveiliging.MAX_LIJST)); }
        catch (Throwable e) { return new Beveiliging.Lijst(); }
    }

    /** {aantal, apps, van (tijdstip van ophalen, 0 = de lijst die met de app meekwam)}. */
    static JSONObject lijstStand(Context c) {
        try {
            Beveiliging.Lijst l = lijst(c);
            Spionlijst.Lijst sp = spion(c);
            return new JSONObject().put("aantal", l.apps).put("pakketten", l.pakketten.size()).put("van", l.opgehaald).put("revisie", l.revisie)
                    .put("servers", l.servers.size()).put("spionServers", sp.domeinen.size()).put("spionApps", sp.pakketten.size())
                    .put("spionBronnen", sp.bronnen.size()).put("spionVan", sp.opgehaald)
                    .put("vanzelf", prefs(c).getBoolean("lijstVanzelf", true)).put("bezig", LIJST_BEZIG.get());
        } catch (Exception e) { return new JSONObject(); }
    }

    /**
     * De lijst ophalen en bewaren als hij bruikbaar is. Geeft "" bij succes, anders een Nederlandse zin (vaste woorden).
     * Alleen dit ene vaste adres; het antwoord is alleen gegevens (namen van apps), er wordt niets van uitgevoerd.
     */
    static String lijstBijwerken(Context c) {
        if (!LIJST_BEZIG.compareAndSet(false, true)) return Taal.T("De lijst wordt al opgehaald.");
        String spion = "";
        try { spion = spionBijwerken(c); } catch (Throwable ignored) { }
        try {
            Nieuws.Antwoord a = Nieuws.haal(LIJST_URL, System.currentTimeMillis() + 30_000);
            Beveiliging.Lijst l = Beveiliging.leesLijst(new String(a.data, StandardCharsets.UTF_8));
            if (!l.bruikbaarNaast(meegeleverd(c))) { App.log(c, "VEILIG", "lijst: niet bruikbaar (" + l.apps + " apps)"); return Taal.T("De opgehaalde lijst is niet bruikbaar. De vorige blijft staan."); }
            File f = lijstBestand(c), tmp = new File(f.getPath() + ".tmp");
            f.getParentFile().mkdirs();
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(a.data); }
            if (!tmp.renameTo(f)) { tmp.delete(); return Taal.T("De lijst kon niet bewaard worden."); }
            prefs(c).edit().putLong("lijstT", System.currentTimeMillis()).apply();
            App.log(c, "VEILIG", "lijst bijgewerkt: " + l.apps + " apps, " + l.pakketten.size() + " pakketten");
            return spion;
        } catch (Throwable t) {
            App.log(c, "VEILIG", "lijst ophalen mislukt (" + t.getClass().getSimpleName() + ")");
            return Taal.T("De lijst ophalen lukte niet. Probeer het later opnieuw.");
        } finally { LIJST_BEZIG.set(false); }
    }

    // ---------------------------------------------------------------- de lijsten met bekende spyware (Spionlijst)

    private static File spionBestand(Context c) { return new File(new File(c.getCacheDir(), MAP), "spyware.json"); }
    private static Spionlijst.Lijst spionLijst;
    private static long spionTijd = -1;

    /** De laatst opgehaalde spywarelijsten (leeg als ze nog nooit opgehaald zijn). */
    static synchronized Spionlijst.Lijst spion(Context c) {
        File f = spionBestand(c);
        long t = f.isFile() ? f.lastModified() : 0;
        if (spionLijst == null || t != spionTijd) {
            spionTijd = t;
            spionLijst = t == 0 ? new Spionlijst.Lijst() : Spionlijst.uit(lees(f));
        }
        return spionLijst;
    }

    private static JSONObject lees(File f) {
        if (f.length() > 20_000_000) return null;
        try (InputStream in = new java.io.FileInputStream(f)) { return new JSONObject(new String(Facturen.lees(in, 20_000_000), StandardCharsets.UTF_8)); }
        catch (Throwable t) { return null; }
    }

    /**
     * De verzameling van het MVT-project ophalen: eerst het overzicht (één vast adres), dan elk bestand daaruit van een
     * bekende onderzoeker op GitHub. Alleen wat gelukt is telt; lukt niets, dan blijft de vorige staan. "" = gelukt.
     */
    static String spionBijwerken(Context c) {
        try {
            long tot = System.currentTimeMillis() + 120_000;
            Nieuws.Antwoord idx = Nieuws.haal(Spionlijst.INDEX_URL, System.currentTimeMillis() + 30_000);
            java.util.List<Spionlijst.Bestand> bestanden = Spionlijst.leesIndex(new String(idx.data, StandardCharsets.UTF_8));
            Spionlijst.Lijst l = new Spionlijst.Lijst();
            int gelukt = 0, mislukt = 0;
            for (Spionlijst.Bestand b : bestanden) {
                if (System.currentTimeMillis() > tot) { mislukt++; continue; }
                try {
                    Nieuws.Antwoord a = Nieuws.haal(b.url, Math.min(tot, System.currentTimeMillis() + 45_000));
                    int voor = l.domeinen.size() + l.pakketten.size();
                    Spionlijst.leesStix(new String(a.data, StandardCharsets.UTF_8), b.naam, l);
                    if (l.domeinen.size() + l.pakketten.size() > voor) { l.bronnen.add(b.naam); gelukt++; }
                } catch (Throwable t) { mislukt++; }
            }
            if (l.leeg()) { App.log(c, "VEILIG", "spywarelijsten: niets bruikbaars (" + bestanden.size() + " bestanden, " + mislukt + " mislukt)"); return Taal.T("De lijsten met spyware ophalen lukte niet. De vorige blijven staan."); }
            l.opgehaald = System.currentTimeMillis();
            File f = spionBestand(c), tmp = new File(f.getPath() + ".tmp");
            f.getParentFile().mkdirs();
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(Spionlijst.json(l).toString().getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(f)) { tmp.delete(); return Taal.T("De lijsten met spyware konden niet bewaard worden."); }
            App.log(c, "VEILIG", "spywarelijsten bijgewerkt: " + gelukt + " bronnen, " + l.domeinen.size() + " servers, " + l.pakketten.size() + " apps" + (mislukt > 0 ? ", " + mislukt + " mislukt" : ""));
            return "";
        } catch (Throwable t) {
            App.log(c, "VEILIG", "spywarelijsten ophalen mislukt (" + t.getClass().getSimpleName() + ")");
            return Taal.T("De lijsten met spyware ophalen lukte niet. De vorige blijven staan.");
        }
    }

    /** Eens per week vanzelf (Care.daily), alleen via wifi en alleen als Rene dat niet uitzette. */
    static void lijstVanzelf(Context c) {
        SharedPreferences p = prefs(c);
        long nu = System.currentTimeMillis();
        if (!PlayPolicy.allows(c, "veilig") || !p.getBoolean("lijstVanzelf", true) || nu - p.getLong("lijstPoging", 0) < LIJST_ELKE) return;
        if (!Updater.heeftNet(c) || Updater.betaaldNet(c)) return;
        p.edit().putLong("lijstPoging", nu).apply();
        // mislukt: morgen opnieuw, niet pas over een week
        if (!lijstBijwerken(c).isEmpty()) p.edit().putLong("lijstPoging", nu - LIJST_ELKE + Beveiliging.DAG).apply();
    }

    // ---------------------------------------------------------------- de stand verzamelen

    private static final String[][] RECHTEN = {
            {"mic", "android.permission.RECORD_AUDIO"}, {"camera", "android.permission.CAMERA"},
            {"locatie", "android.permission.ACCESS_FINE_LOCATION"}, {"locatie", "android.permission.ACCESS_COARSE_LOCATION"},
            {"locatieAltijd", "android.permission.ACCESS_BACKGROUND_LOCATION"},
            {"sms", "android.permission.READ_SMS"}, {"sms", "android.permission.RECEIVE_SMS"},
            {"oproepen", "android.permission.READ_CALL_LOG"}, {"contacten", "android.permission.READ_CONTACTS"}};
    // Extra zicht op gegeven toegang, zonder oudere scanvergelijkingen of vertrouwenskeuzes te veranderen.
    private static final String[][] EXTRA_RECHTEN = {
            {"agenda", "android.permission.READ_CALENDAR"}, {"foto", "android.permission.READ_MEDIA_IMAGES"},
            {"video", "android.permission.READ_MEDIA_VIDEO"}, {"gekozenMedia", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"},
            {"audioBestanden", "android.permission.READ_MEDIA_AUDIO"}, {"gedeeldeBestanden", "android.permission.READ_EXTERNAL_STORAGE"}};
    /** Bijzondere toegang die een app kan vragen; of hij hem kreeg, laat Android een andere app niet zien. */
    private static final String[][] VRAAGT = {
            {"overlay", "android.permission.SYSTEM_ALERT_WINDOW"}, {"installeren", "android.permission.REQUEST_INSTALL_PACKAGES"},
            {"gebruik", "android.permission.PACKAGE_USAGE_STATS"}, {"bestanden", "android.permission.MANAGE_EXTERNAL_STORAGE"}};

    private static Set<String> pakketten(String lijst) {
        Set<String> s = new HashSet<>();
        if (lijst == null) return s;
        for (String x : lijst.split(":")) {
            int d = x.indexOf('/');
            String p = (d > 0 ? x.substring(0, d) : x).trim();
            if (!p.isEmpty()) s.add(p);
        }
        return s;
    }

    private static String sha1(byte[] b) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(b);
        StringBuilder s = new StringBuilder();
        for (byte x : d) s.append(String.format(java.util.Locale.ROOT, "%02X", x & 0xff));
        return s.toString();
    }

    @SuppressWarnings("deprecation")
    private static JSONArray certs(PackageManager pm, String pkg) {
        JSONArray uit = new JSONArray();
        try {
            Signature[] s;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                s = pi.signingInfo == null ? null : pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners() : pi.signingInfo.getSigningCertificateHistory();
            } else s = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            for (int i = 0; s != null && i < s.length && i < 8; i++) uit.put(sha1(s[i].toByteArray()));
        } catch (Throwable ignored) { }
        return uit;
    }

    @SuppressWarnings("deprecation")
    private static String installer(PackageManager pm, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) { String s = pm.getInstallSourceInfo(pkg).getInstallingPackageName(); return s == null ? "" : s; }
            String s = pm.getInstallerPackageName(pkg);
            return s == null ? "" : s;
        } catch (Throwable t) { return ""; }
    }

    private static String global(ContentResolver cr, String naam) {
        try { String s = Settings.Global.getString(cr, naam); return s == null ? "" : s; } catch (Throwable t) { return ""; }
    }

    private static void globaleSchakelaar(JSONObject toestel, ContentResolver cr, String veld, String naam) throws Exception {
        String waarde = global(cr, naam);
        if ("0".equals(waarde) || "1".equals(waarde)) toestel.put(veld, "1".equals(waarde));
    }

    /** Alleen het beveiligingstype van de zichtbare verbinding. Geen naam, BSSID of andere netwerkgegevens. */
    @SuppressWarnings("deprecation")
    private static void wifi(Context c, JSONObject t, ConnectivityManager cm) throws Exception {
        if (cm == null) return;
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null && !wm.isWifiEnabled()) { t.put("wifi", "nvt"); return; }
        boolean zichtbaar = false, alleBekend = true;
        for (Network netwerk : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(netwerk);
            if (nc == null) { alleBekend = false; continue; }
            if (!nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
            zichtbaar = true;
            if (Build.VERSION.SDK_INT < 31) { alleBekend = false; continue; }
            android.net.TransportInfo info = nc.getTransportInfo();
            if (!(info instanceof android.net.wifi.WifiInfo)) { alleBekend = false; continue; }
            int soort = ((android.net.wifi.WifiInfo) info).getCurrentSecurityType();
            if (soort == android.net.wifi.WifiInfo.SECURITY_TYPE_OPEN || soort == android.net.wifi.WifiInfo.SECURITY_TYPE_WEP) {
                t.put("wifi", soort == android.net.wifi.WifiInfo.SECURITY_TYPE_WEP ? "wep" : "open");
                return;
            }
            if (soort == android.net.wifi.WifiInfo.SECURITY_TYPE_UNKNOWN) alleBekend = false;
        }
        if (alleBekend) t.put("wifi", zichtbaar ? "beveiligd" : "nvt");
    }

    private static void bewaking(Context c, JSONObject t) throws Exception {
        JSONArray bronnen = Signalen.bronnen(c);
        JSONObject bron = null;
        for (int i = 0; i < bronnen.length(); i++) {
            JSONObject b = bronnen.optJSONObject(i);
            if (b != null && "beveiliging".equals(b.optString("soort")) && b.optBoolean("aan", true)) { bron = b; break; }
        }
        if (bron == null) {
            t.put("scanMeldingen", "nvt").put("achtergrondscan", "nvt");
            return;
        }
        if ("inbox".equals(bron.optString("melden"))) t.put("scanMeldingen", "nvt");
        else if (NotifCenter.muted(c)) t.put("scanMeldingen", "stil");
        else {
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) {
                if (!NotifCenter.permissionOk(c) || !nm.areNotificationsEnabled()) t.put("scanMeldingen", "app");
                else if (Build.VERSION.SDK_INT >= 26) {
                    android.app.NotificationChannel kanaal = nm.getNotificationChannel(Signalen.CHANNEL);
                    if (kanaal != null) t.put("scanMeldingen", kanaal.getImportance() == android.app.NotificationManager.IMPORTANCE_NONE ? "kanaal" : "aan");
                } else t.put("scanMeldingen", "aan");
            }
        }
        if (Build.VERSION.SDK_INT >= 28) {
            android.app.ActivityManager am = c.getSystemService(android.app.ActivityManager.class);
            if (am != null) t.put("achtergrondscan", am.isBackgroundRestricted() ? "beperkt" : "toegestaan");
        }
    }

    private static String prop(String naam) {
        if (Build.VERSION.SDK_INT < 26) return ""; // zonder tijdslimiet niet wachten op een ander proces
        Process p = null;
        try {
            p = new ProcessBuilder("/system/bin/getprop", naam).redirectErrorStream(true).start();
            if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) return ""; // blijft het hangen: geen antwoord (finally stopt het)
            byte[] b = Facturen.lees(p.getInputStream(), 200);
            return new String(b, StandardCharsets.UTF_8).trim();
        } catch (Throwable t) { return ""; }
        finally { if (p != null) try { p.destroy(); } catch (Throwable ignored) { } }
    }

    private static final String[] ROOT_BESTANDEN = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/app/Superuser.apk", "/system/bin/.ext/su", "/data/local/xbin/su", "/data/local/bin/su"};
    private static final String[] ROOT_APPS = {"com.topjohnwu.magisk", "eu.chainfire.supersu", "me.weishu.kernelsu", "com.koushikdutta.superuser", "com.noshufou.android.su", "me.bmax.apatch"};

    /** Apps met hun toegang: {pkg, naam, systeem, installer, icoon, eerst, bij, certs, rechten, vraagt, a11y, admin, eigenaar, meldingen, toets}. */
    @SuppressWarnings("deprecation")
    static JSONArray apps(Context c, Beveiliging.Lijst lijst) throws Exception {
        PackageManager pm = c.getPackageManager();
        ContentResolver cr = c.getContentResolver();
        Set<String> a11y = new HashSet<>(), admins = new HashSet<>(), luisteraars = new HashSet<>(), toetsen = new HashSet<>();
        try { a11y = pakketten(Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)); } catch (Throwable ignored) { }
        try { luisteraars = pakketten(Settings.Secure.getString(cr, "enabled_notification_listeners")); } catch (Throwable ignored) { }
        try { toetsen = pakketten(Settings.Secure.getString(cr, Settings.Secure.ENABLED_INPUT_METHODS)); } catch (Throwable ignored) { }
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        try { List<ComponentName> l = dpm == null ? null : dpm.getActiveAdmins(); if (l != null) for (ComponentName n : l) admins.add(n.getPackageName()); } catch (Throwable ignored) { }
        JSONArray uit = new JSONArray();
        List<PackageInfo> alle = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS);
        for (PackageInfo pi : alle) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || pi.packageName == null) continue;
            String pkg = pi.packageName;
            boolean systeem = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            JSONObject o = new JSONObject().put("pkg", pkg).put("systeem", systeem);
            String naam = pkg;
            try { CharSequence l = pm.getApplicationLabel(ai); if (l != null && l.length() > 0) naam = NieuwsFeed.cut(l.toString().replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim(), 60); } catch (Throwable ignored) { }
            o.put("naam", naam.isEmpty() ? pkg : naam);
            boolean relevantSysteem = systeem && lijst.pakketten.containsKey(pkg);
            if (!systeem || relevantSysteem) o.put("eerst", pi.firstInstallTime).put("bij", pi.lastUpdateTime);
            if (!systeem) {
                o.put("installer", installer(pm, pkg));
                boolean icoon = true;
                try { icoon = pm.getLaunchIntentForPackage(pkg) != null; } catch (Throwable ignored) { }
                o.put("icoon", icoon).put("aan", ai.enabled);
            }
            // Een app onder een andere naam herkennen. Bij systeemapps: ook de ondertekening controleren als de pakketnaam al past.
            if (!systeem || relevantSysteem) o.put("certs", certs(pm, pkg));
            JSONArray rechten = new JSONArray(), extra = new JSONArray(), vraagt = new JSONArray();
            Set<String> al = new HashSet<>();
            String[] rp = pi.requestedPermissions;
            int[] rf = pi.requestedPermissionsFlags;
            for (int i = 0; rp != null && i < rp.length; i++) {
                boolean kreeg = rf != null && i < rf.length && (rf[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                for (String[] r : RECHTEN) if (kreeg && r[1].equals(rp[i]) && al.add(r[0])) rechten.put(r[0]);
                for (String[] r : EXTRA_RECHTEN) if (kreeg && r[1].equals(rp[i])) extra.put(r[0]);
                for (String[] r : VRAAGT) if (r[1].equals(rp[i]) && al.add(r[0])) vraagt.put(r[0]);
            }
            o.put("rechten", rechten).put("extraRechten", extra).put("vraagt", vraagt);
            if (a11y.contains(pkg)) o.put("a11y", true);
            if (luisteraars.contains(pkg)) o.put("meldingen", true);
            if (toetsen.contains(pkg)) o.put("toets", true);
            if (admins.contains(pkg)) o.put("admin", true);
            // een eigenaar is altijd ook apparaatbeheerder: alleen daar vragen
            if (admins.contains(pkg)) try { if (dpm.isDeviceOwnerApp(pkg) || dpm.isProfileOwnerApp(pkg)) o.put("eigenaar", true); } catch (Throwable ignored) { }
            uit.put(o);
        }
        return uit;
    }

    /** Instellingen van de telefoon. Wat Android niet laat zien, ontbreekt (en geeft dan geen bevinding). */
    @SuppressWarnings("deprecation")
    static JSONObject toestel(Context c) throws Exception {
        JSONObject t = new JSONObject();
        ContentResolver cr = c.getContentResolver();
        PackageManager pm = c.getPackageManager();
        t.put("patch", Build.VERSION.SDK_INT >= 23 && Build.VERSION.SECURITY_PATCH != null ? Build.VERSION.SECURITY_PATCH : "").put("sdk", Build.VERSION.SDK_INT).put("android", String.valueOf(Build.VERSION.RELEASE));
        try { KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE); if (km != null) t.put("slot", km.isDeviceSecure()); } catch (Throwable ignored) { }
        globaleSchakelaar(t, cr, "adb", Settings.Global.ADB_ENABLED);
        globaleSchakelaar(t, cr, "adbWifi", "adb_wifi_enabled");
        globaleSchakelaar(t, cr, "ontwikkelaar", Settings.Global.DEVELOPMENT_SETTINGS_ENABLED);
        globaleSchakelaar(t, cr, "automatischeTijd", Settings.Global.AUTO_TIME);
        try {
            int ms = Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 0);
            if (ms > 0) t.put("schermtijd", ms);
        } catch (Throwable ignored) { }
        try { bewaking(c, t); } catch (Throwable ignored) { }
        try { wifi(c, t, c.getSystemService(ConnectivityManager.class)); } catch (Throwable ignored) { }
        // root: bestanden en apps die er alleen bij root-toegang zijn
        JSONArray root = new JSONArray();
        for (String f : ROOT_BESTANDEN) try { if (new File(f).exists()) root.put("su"); } catch (Throwable ignored) { }
        for (String p : ROOT_APPS) try { pm.getPackageInfo(p, 0); root.put("app"); } catch (Throwable ignored) { }
        if (Build.TAGS != null && Build.TAGS.contains("test-keys")) root.put("test-keys");
        t.put("root", root);
        // eigen certificaten: daarmee kan iemand versleuteld verkeer meelezen
        JSONArray ca = new JSONArray();
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidCAStore");
            ks.load(null);
            for (java.util.Enumeration<String> e = ks.aliases(); e.hasMoreElements() && ca.length() < 20; ) {
                String alias = e.nextElement();
                if (alias == null || !alias.startsWith("user:")) continue;
                String naam = "", id = "";
                try {
                    java.security.cert.Certificate cert = ks.getCertificate(alias);
                    if (cert instanceof java.security.cert.X509Certificate) naam = ((java.security.cert.X509Certificate) cert).getSubjectX500Principal().getName();
                    if (cert != null) id = sha1(cert.getEncoded()).substring(0, 16);
                } catch (Throwable ignored) { }
                if (id.isEmpty()) id = sha1(alias.getBytes(StandardCharsets.UTF_8)).substring(0, 16);
                ca.put(new JSONObject().put("id", id).put("naam", NieuwsFeed.cut(naam.replaceAll("[\\p{Cntrl}\\p{Cf}]", " "), 160)));
            }
            t.put("ca", ca);
        } catch (Throwable ignored) { }
        // netwerk: proxy, eigen DNS, VPN
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.ProxyInfo px = cm == null ? null : cm.getDefaultProxy();
            String host = px == null ? null : px.getHost();
            if (host != null && !host.isEmpty() && !"localhost".equals(host) && !"127.0.0.1".equals(host)) t.put("proxy", NieuwsFeed.cut(host, 100) + ":" + px.getPort());
            else if (px != null && px.getPacFileUrl() != null && !android.net.Uri.EMPTY.equals(px.getPacFileUrl())) {
                String pacHost = px.getPacFileUrl().getHost();
                t.put("proxy", pacHost == null ? "PAC" : NieuwsFeed.cut(pacHost, 100));
            } else if (cm != null) t.put("proxy", "");
            boolean vpn = false;
            if (cm != null) for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) vpn = true;
            }
            if (cm != null) t.put("vpn", vpn).put("vpnEigen", VpnSvc.on());
            if (Build.VERSION.SDK_INT >= 28 && cm != null && cm.getActiveNetwork() != null) {
                LinkProperties lp = cm.getLinkProperties(cm.getActiveNetwork());
                String dns = lp == null ? null : lp.getPrivateDnsServerName();
                if (lp != null) t.put("dns", dns == null ? "" : NieuwsFeed.cut(dns, 120));
            }
        } catch (Throwable ignored) { }
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
            int s = dpm == null ? -1 : dpm.getStorageEncryptionStatus();
            if (s == DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE) t.put("versleuteld", false);
            else if (s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE || s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY || s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER) t.put("versleuteld", true);
        } catch (Throwable ignored) { }
        String boot = prop("ro.boot.verifiedbootstate"), vast = prop("ro.boot.flash.locked");
        if ("orange".equals(boot) || "0".equals(vast)) t.put("bootloader", "open");
        else if ("green".equals(boot) || "1".equals(vast)) t.put("bootloader", "dicht");
        // Play Protect: alleen als Android het laat lezen
        try {
            String aan = global(cr, "package_verifier_enable"), keuze = global(cr, "package_verifier_user_consent");
            if ("0".equals(aan) || "-1".equals(keuze)) t.put("playProtect", 0);
            else if ("1".equals(keuze)) t.put("playProtect", 1);
        } catch (Throwable ignored) { }
        if (Build.VERSION.SDK_INT < 26) try { t.put("onbekendeBronnen", Settings.Secure.getInt(cr, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1); } catch (Throwable ignored) { }
        return t;
    }

    static JSONObject stand(Context c, Beveiliging.Lijst lijst) throws Exception {
        return new JSONObject().put("apps", apps(c, lijst)).put("toestel", toestel(c));
    }

    // ---------------------------------------------------------------- scannen

    /** Apps die het scherm moet kunnen tonen: wat niet bij het systeem hoort, zonder de certificaten. */
    private static JSONArray voorScherm(JSONArray apps, String eigen) throws Exception {
        JSONArray uit = new JSONArray();
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null || a.optBoolean("systeem") || eigen.equals(a.optString("pkg"))) continue;
            JSONObject k = new JSONObject(a.toString());
            k.remove("certs");
            k.put("buiten", Beveiliging.buiten(a)).put("herkomst", Beveiliging.herkomst(a));
            uit.put(k);
        }
        return uit;
    }

    /**
     * Scannen en de uitkomst bewaren: {t, bevindingen, telling, ergste, apps, toestel, veranderd, bekend}. Zonder
     * internet; de lijst is die van de laatste keer ophalen (of die met de app meekwam). {@code hand}: Rene scant zelf
     * (vanuit het scherm). Alleen dan verschuift het ijkpunt voor "sinds je vorige eigen scan"; een scan op de
     * achtergrond (Signalen) laat zien wat er sindsdien bij kwam of wegging, maar wist dat overzicht niet.
     */
    static JSONObject scan(Context c, boolean hand) throws Exception {
        if (!BEZIG.compareAndSet(false, true)) throw new IllegalStateException("bezig");
        try {
            long nu = System.currentTimeMillis();
            Beveiliging.Lijst lijst = lijst(c);
            Spionlijst.Lijst spy = spion(c);
            lijst.spyware.putAll(spy.pakketten);
            JSONObject stand = stand(c, lijst);
            telefoon(c, stand.getJSONObject("toestel"), hand);
            servers(c, stand, lijst, spy);
            JSONArray apps = stand.getJSONArray("apps");
            JSONObject uit;
            synchronized (BeveiligingScan.class) {
                String eigen = c.getPackageName();
                JSONObject appStand = Beveiliging.appStand(apps, eigen);
                JSONArray bev = Beveiliging.bevindingen(stand, lijst, eigen, null, nu);
                Beveiliging.versies(bev, appStand, apps);
                JSONObject keuzes = lees(c, "keuzes.json");
                if (keuzes != null && Beveiliging.ruimVertrouwd(keuzes, bev, nu)) schrijf(c, "keuzes.json", keuzes);
                Beveiliging.pasVertrouwd(bev, keuzes, nu);
                JSONObject vorige = lees(c, "scan.json");
                Beveiliging.sinds(bev, vorige == null ? null : vorige.optJSONArray("bevindingen"), nu);
                JSONObject oud = vorige == null ? null : vorige.optJSONObject("bekend");
                JSONObject ijkpunt = vorige == null ? null : vorige.optJSONObject("appStand");
                JSONArray schermApps = voorScherm(apps, eigen);
                JSONObject namen = Beveiliging.bekendeApps(schermApps);
                JSONObject gewijzigd = Beveiliging.veranderd(oud, schermApps).put("gewijzigd", Beveiliging.appWijzigingen(ijkpunt, appStand, namen));
                JSONObject toestel = stand.getJSONObject("toestel");
                long eersteHand = vorige == null ? 0 : vorige.optLong("handT");
                JSONArray historie = Beveiliging.historie(vorige == null ? null : vorige.optJSONArray("historie"), gewijzigd, hand ? nu : 0);
                uit = new JSONObject().put("t", nu).put("tools", Version.NAME).put("hand", hand).put("handT", hand ? nu : eersteHand)
                        .put("historie", historie)
                        .put("bewakingT", hand ? (vorige == null ? 0 : vorige.optLong("bewakingT")) : nu)
                        .put("bevindingen", bev).put("telling", Beveiliging.telling(bev)).put("ergste", Beveiliging.ergste(bev))
                        .put("apps", schermApps).put("toestel", toestel).put("veranderd", gewijzigd)
                        .put("bekend", hand || oud == null ? namen : oud).put("appStand", hand || ijkpunt == null ? appStand : ijkpunt)
                        .put("aantalApps", apps.length()).put("lijstAantal", lijst.pakketten.size())
                        .put("lijstBron", lijst.opgehaald > 0 ? "opgehaald" : "meegeleverd").put("lijstRevisie", lijst.revisie)
                        .put("controles", Beveiliging.controles(toestel, apps.length(), lijst.bruikbaar(), bev, nu));
                schrijf(c, "scan.json", uit);
            }
            JSONObject tel = uit.getJSONObject("telling");
            App.log(c, "VEILIG", "scan: " + apps.length() + " apps, " + tel.optInt("hoog") + " ernstig, " + tel.optInt("midden") + " let op, " + tel.optInt("laag") + " ter info");
            return uit;
        } finally { BEZIG.set(false); }
    }

    /**
     * Doorschakelen en SIM (TelefoonStand). De SIM vergelijkt met het ijkpunt van de vorige eigen scan; een eigen scan
     * meldt het nog één keer en zet daarna het ijkpunt (net als "Sinds je vorige eigen scan").
     */
    static void telefoon(Context c, JSONObject t, boolean hand) throws Exception {
        Boolean door = TelefoonStand.doorschakel(c, 1500);
        if (door != null) t.put("doorschakel", door.booleanValue());
        String sim = TelefoonStand.simVingerafdruk(c);
        if (sim == null) return;
        t.put("sim", sim.isEmpty() ? "geen" : "ja");
        // Het ijkpunt staat apart (telefoonstand): het hoort bij deze telefoon en gaat in geen enkele backup mee
        SharedPreferences p = c.getSharedPreferences(SIM_PREFS, Context.MODE_PRIVATE);
        String ijk = p.getString("simIjk", null);
        if (ijk == null || ijk.indexOf(':') < 0) { p.edit().putString("simIjk", sim).apply(); return; } // eerste keer (of het oude formaat): ijken
        String wat = TelefoonStand.nieuweSim(ijk, sim);
        if (!wat.isEmpty()) t.put("simWissel", wat).put("simId", Beveiliging.sha256(sim.getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 16));
        if (hand && !sim.isEmpty()) p.edit().putString("simIjk", TelefoonStand.samen(ijk, sim)).apply();
    }

    static final String SIM_PREFS = "telefoonstand";

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (Exception e) { return 0; } }

    /** Servercontrole: welke apps een server van een lijst opzochten (alleen als hij aan staat of gegevens heeft). */
    static void servers(Context c, JSONObject stand, Beveiliging.Lijst lijst, Spionlijst.Lijst spy) throws Exception {
        if (Build.VERSION.SDK_INT < 29) return;
        boolean aan = DnsWacht.aan(c);
        stand.getJSONObject("toestel").put("servercontrole", aan);
        java.util.Map<String, String> srv = new java.util.HashMap<>(spy.domeinen);
        srv.putAll(lijst.servers);
        stand.put("servers", DnsWachtTunnel.logboek(c).treffers(srv, lijst.websites));
    }

    // ---------------------------------------------------------------- dataverbruik per app

    /**
     * Dataverbruik per app over de afgelopen {@code dagen} dagen (wifi en mobiel samen), meeste verstuurd eerst. Nodig:
     * de bijzondere toegang "Toegang tot gebruik" (dezelfde als voor Gebruik). Geeft {toegang:false} zonder die toegang.
     */
    @SuppressWarnings("deprecation")
    static JSONObject verbruik(Context c, int dagen) throws Exception {
        if (!GebruikStore.usageAccess(c)) return new JSONObject().put("toegang", false).put("dagen", dagen);
        long nu = System.currentTimeMillis(), van = nu - Math.max(1, Math.min(dagen, 90)) * Beveiliging.DAG;
        android.app.usage.NetworkStatsManager nsm = (android.app.usage.NetworkStatsManager) c.getSystemService(Context.NETWORK_STATS_SERVICE);
        PackageManager pm = c.getPackageManager();
        List<JSONObject> rijen = new ArrayList<>();
        boolean mobiel = false, wifi = false;
        for (int soort : new int[]{ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE}) {
            android.app.usage.NetworkStats s = null;
            // vóór Android 10 geeft mobiel zonder abonnee-id stil niets: zeg dan dat het ontbreekt
            if (soort == ConnectivityManager.TYPE_MOBILE && Build.VERSION.SDK_INT < 29) continue;
            List<JSONObject> deel = new ArrayList<>();
            try {
                s = nsm.querySummary(soort, null, van, nu);
                android.app.usage.NetworkStats.Bucket b = new android.app.usage.NetworkStats.Bucket();
                while (s.hasNextBucket()) {
                    s.getNextBucket(b);
                    int uid = b.getUid();
                    String pkg, naam;
                    boolean systeem = uid < 10000;
                    String[] ps = uid >= 10000 ? pm.getPackagesForUid(uid) : null;
                    boolean gedeeld = ps != null && ps.length > 1;
                    if (gedeeld) { pkg = "uid:" + uid; naam = Taal.t(c, "Gedeeld door {n} apps", "n", ps.length); }
                    else if (ps != null && ps.length > 0) {
                        pkg = ps[0]; naam = pkg;
                        try { ApplicationInfo ai = pm.getApplicationInfo(pkg, 0); naam = NieuwsFeed.cut(String.valueOf(pm.getApplicationLabel(ai)).replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim(), 60); systeem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0; } catch (Throwable ignored) { }
                    } else if (uid == android.app.usage.NetworkStats.Bucket.UID_REMOVED) { pkg = "uid:verwijderd"; naam = Taal.t(c, "Verwijderde apps"); }
                    else if (uid == android.app.usage.NetworkStats.Bucket.UID_TETHERING) { pkg = "uid:hotspot"; naam = Taal.t(c, "Hotspot"); }
                    else if (uid >= 10000) { pkg = "uid:" + uid; naam = Taal.t(c, "Onbekende app"); }
                    else { pkg = "uid:systeem"; naam = Taal.t(c, "Android zelf"); systeem = true; }
                    boolean viaWifi = soort == ConnectivityManager.TYPE_WIFI;
                    JSONObject rij = new JSONObject().put("pkg", pkg).put("naam", naam).put("systeem", systeem).put("gedeeld", gedeeld)
                            .put("tx", b.getTxBytes()).put("rx", b.getRxBytes());
                    rij.put(viaWifi ? "wifiTx" : "mobielTx", b.getTxBytes()).put(viaWifi ? "wifiRx" : "mobielRx", b.getRxBytes());
                    deel.add(rij);
                }
                rijen.addAll(deel);
                if (soort == ConnectivityManager.TYPE_WIFI) wifi = true; else mobiel = true;
            } catch (Throwable ignored) { }
            finally { if (s != null) try { s.close(); } catch (Throwable ignored) { } }
        }
        return new JSONObject().put("toegang", true).put("dagen", dagen).put("mobiel", mobiel).put("wifi", wifi).put("fout", !mobiel && !wifi).put("apps", Beveiliging.verbruik(rijen, 60));
    }
}
