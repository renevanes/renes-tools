package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import nl.rene.kern.Taal;

import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Brug voor de Beveiligingscheck (Android.bv…): scannen, de laatste uitkomst, een bevinding als in orde markeren, de
 * lijst met bekende stalkerware bijwerken, dataverbruik per app en het juiste scherm van Android openen. De brug
 * verandert niets aan de telefoon en haalt geen apps weg: dat doet Rene zelf in de instellingen van Android.
 */
public class BeveiligingBridge extends CpapBridge {

    BeveiligingBridge(MainActivity act) { super(act); }

    @JavascriptInterface public void bitwardenTestOpen(boolean en) {
        a.h.post(() -> {
            if (!PlayPolicy.allows(ctx, "wachtwoordkluis")) return;
            // "kluis" houdt de bestaande brug bereikbaar voor oudere webversies.
            if (a.isSolo() && !"wachtwoordkluis".equals(a.solo) && !"kluis".equals(a.solo)) return;
            a.startActivity(new Intent(a, BitwardenTestActivity.class).putExtra("en", en));
        });
    }

    @JavascriptInterface public void keepassOpen(boolean en) {
        a.h.post(() -> {
            if (!PlayPolicy.allows(ctx, "wachtwoordkluis")) return;
            if (a.isSolo() && !"wachtwoordkluis".equals(a.solo)) return;
            if (Build.VERSION.SDK_INT < 26) {
                Toast.makeText(a, en ? "KeePass requires Android 8 or later." : "KeePass vereist Android 8 of nieuwer.", Toast.LENGTH_LONG).show();
                return;
            }
            a.startActivity(new Intent(a, KeePassActivity.class).putExtra("en", en));
        });
    }

    /**
     * De wachtwoordmanager (eigen venster, FLAG_SECURE, eerst de schermvergrendeling); de tegel Wachtwoordkluis opent hem
     * meteen. Geeft true als het venster opengaat (dan toont de interface zijn eigen scherm niet), anders false.
     */
    @JavascriptInterface public boolean wachtwoordenOpen(boolean en) {
        if (!PlayPolicy.allows(ctx, "wachtwoordkluis")) return false;
        if (a.isSolo() && !"wachtwoordkluis".equals(a.solo)) return false;
        return manager(en, false);
    }

    /** De Authenticator: hetzelfde venster en dezelfde kluis, met alleen de eenmalige codes. Uitkomst zoals bij wachtwoordenOpen. */
    @JavascriptInterface public boolean authenticatorOpen(boolean en) {
        if (!PlayPolicy.allows(ctx, "wachtwoordkluis")) return false;
        if (a.isSolo() && !"authenticator".equals(a.solo)) return false;
        return manager(en, true);
    }

    private boolean manager(boolean en, boolean auth) {
        a.h.post(() -> {
            if (Build.VERSION.SDK_INT < 26) {
                Toast.makeText(a, auth ? (en ? "Authenticator requires Android 8 or later." : "Authenticator vereist Android 8 of nieuwer.")
                        : en ? "Passwords requires Android 8 or later." : "Wachtwoorden vereist Android 8 of nieuwer.", Toast.LENGTH_LONG).show();
                return;
            }
            if (a.losVenster()) return; // losse app (net aangezet bij Toepassingen): alleen dat venster blijft over
            a.startActivity(new Intent(a, WachtwoordenActivity.class).putExtra("en", en).putExtra("auth", auth));
        });
        return Build.VERSION.SDK_INT >= 26;
    }

    private boolean mag() { return PlayPolicy.allows(ctx, "veilig"); }

    /** Alles voor het scherm: de laatste uitkomst (zonder opnieuw te scannen), de lijst en of de bewaking via Signalen aan staat. */
    @JavascriptInterface public String bvStaat() {
        if (!mag()) return "{}";
        try {
            JSONObject u = BeveiligingScan.uitkomst(ctx);
            if (u != null) {
                u.remove("appStand");
                u.remove("bekend");
                JSONArray bev = u.optJSONArray("bevindingen");
                for (int i = 0; bev != null && i < bev.length(); i++) {
                    JSONObject b = bev.getJSONObject(i);
                    b.put("titel", Beveiliging.titel(ctx, b));
                }
            }
            JSONObject o = new JSONObject().put("onleesbaar", u == null).put("scan", u == null ? new JSONObject() : u)
                    .put("keuzesOnleesbaar", BeveiligingScan.keuzesOnleesbaar(ctx)).put("rapport", BeveiligingRapport.staat(ctx))
                    .put("lijst", BeveiligingScan.lijstStand(ctx)).put("bezig", BeveiligingScan.BEZIG.get())
                    .put("gebruik", GebruikStore.usageAccess(ctx)).put("sdk", Build.VERSION.SDK_INT);
            JSONArray bronnen = Signalen.bronnen(ctx);
            for (int i = 0; i < bronnen.length(); i++) {
                JSONObject b = bronnen.optJSONObject(i);
                if (b != null && "beveiliging".equals(b.optString("soort"))) o.put("bewaking", new JSONObject().put("id", b.optString("id")).put("aan", b.optBoolean("aan", true)).put("elke", b.optInt("elke", 6)));
            }
            return o.toString();
        } catch (Throwable t) {
            App.log(ctx, "VEILIG", "staat: " + t.getClass().getSimpleName());
            return "{}";
        }
    }

    /** Nu scannen. Het antwoord komt via onBvScan({ok}); de uitkomst staat daarna in bvStaat. */
    @JavascriptInterface public boolean bvScan() {
        if (!mag() || BeveiligingScan.BEZIG.get()) return false;
        new Thread(Doorwerken.door("beveiliging-scan", () -> {
            boolean ok = false;
            try { BeveiligingScan.scan(ctx, true); ok = true; }
            catch (IllegalStateException bezig) { ok = true; } // er liep net al een scan (de bewaking): die uitkomst komt zo
            catch (Throwable t) { App.log(ctx, "VEILIG", "scan mislukt (" + t.getClass().getSimpleName() + ")"); }
            a.js("onBvScan", ok ? "{\"ok\":true}" : "{\"ok\":false}");
        }), "beveiliging-scan").start();
        return true;
    }

    /** Een bevinding als in orde markeren ("1") of dat terugdraaien. */
    @JavascriptInterface public boolean bvVertrouw(String id, String aan) {
        return mag() && BeveiligingScan.vertrouw(ctx, id, aan, "");
    }

    @JavascriptInterface public boolean bvVertrouwVersie(String id, String aan, String versie) {
        return mag() && BeveiligingScan.vertrouw(ctx, id, aan, versie);
    }

    @JavascriptInterface public boolean bvHerstelKeuzes() {
        return mag() && BeveiligingScan.herstelKeuzes(ctx);
    }

    /** Dezelfde gegevens als bij verzenden, zonder technische appgegevens. */
    @JavascriptInterface public String bvRapport() {
        if (!mag()) return "{}";
        try {
            JSONObject scan = BeveiligingScan.bewaardeScan(ctx), rapport = BeveiligingRapport.maak(scan);
            String json = rapport.toString(2);
            return new JSONObject().put("t", scan == null ? 0 : scan.optLong("t")).put("rapport", json)
                    .put("bewijs", BeveiligingRapport.bewijs(json)).toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public boolean bvRapportAuto(boolean aan, String repo) {
        try { return mag() && BeveiligingRapport.auto(ctx, aan, repo); }
        catch (Exception e) { return false; }
    }

    @JavascriptInterface public void bvRapportStuur(long t, String repo, String bewijs) {
        if (!mag()) return;
        new Thread(Doorwerken.door("beveiliging-rapport", () -> {
            String fout = Taal.T("Versturen lukte niet");
            try { fout = BeveiligingRapport.verstuur(ctx, t, repo, bewijs, false); } catch (Throwable ignored) { }
            a.js("onBvRapport", JSONObject.quote(Taal.tx(ctx, fout)));
        }), "beveiliging-rapport").start();
    }

    /** De lijst met bekende stalkerware nu ophalen. Antwoord via onBvLijst({ok, fout}). */
    @JavascriptInterface public boolean bvLijstBijwerken() {
        if (!mag() || BeveiligingScan.LIJST_BEZIG.get()) return false;
        new Thread(Doorwerken.door("beveiliging-lijst", () -> {
            String fout = BeveiligingScan.lijstBijwerken(ctx), r = "{\"ok\":false}";
            try { r = new JSONObject().put("ok", fout.isEmpty()).put("fout", Taal.tx(ctx, fout)).toString(); } catch (Throwable ignored) { }
            a.js("onBvLijst", r);
        }), "beveiliging-lijst").start();
        return true;
    }

    /** De lijst elke week vanzelf bijwerken (alleen via wifi) aan of uit. */
    @JavascriptInterface public void bvLijstVanzelf(boolean aan) {
        if (mag()) BeveiligingScan.prefs(ctx).edit().putBoolean("lijstVanzelf", aan).apply();
    }

    /** Dataverbruik per app over een aantal dagen. Antwoord via onBvVerbruik({toegang, apps}). */
    @JavascriptInterface public void bvVerbruik(final int dagen) {
        if (!mag()) return;
        new Thread(App.veilig(() -> {
            String r = "{\"fout\":true,\"dagen\":" + dagen + "}";
            try { r = BeveiligingScan.verbruik(ctx, dagen).toString(); }
            catch (Throwable t) { App.log(ctx, "VEILIG", "verbruik mislukt (" + t.getClass().getSimpleName() + ")"); }
            a.js("onBvVerbruik", r);
        }), "beveiliging-verbruik").start();
    }

    private void start(Intent i, Intent anders, String nl) {
        a.h.post(() -> {
            try { a.startActivity(i); }
            catch (Throwable e) {
                try { if (anders == null) throw e; a.startActivity(anders); }
                catch (Throwable x) { Toast.makeText(a, Taal.tx(a, nl), Toast.LENGTH_LONG).show(); }
            }
        });
    }

    /**
     * Het scherm van Android openen waar Rene zelf iets kan nakijken of veranderen. Alleen deze vaste schermen;
     * {@code pkg} telt alleen bij "app" en moet een geïnstalleerde app zijn. De codes bij "bel21" en "bel002" zijn vast en
     * openen alleen de kiezer: bellen doet Rene zelf.
     */
    @JavascriptInterface public void bvOpen(String wat, String pkg) {
        if (!mag() || wat == null) return;
        Intent beveiliging = new Intent(Settings.ACTION_SECURITY_SETTINGS);
        String zelf = Taal.T("Dat scherm kon niet geopend worden. Zoek het op in de instellingen van je telefoon.");
        switch (wat) {
            case "app":
                try { ctx.getPackageManager().getPackageInfo(pkg == null ? "" : pkg, 0); } catch (Throwable t) { a.h.post(() -> Toast.makeText(a, Taal.tx(a, Taal.T("Die app staat niet meer op je telefoon.")), Toast.LENGTH_LONG).show()); return; }
                start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)), null, zelf); break;
            case "a11y": start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), null, zelf); break;
            case "admin": start(new Intent().setComponent(new ComponentName("com.android.settings", "com.android.settings.DeviceAdminSettings")), beveiliging, zelf); break;
            case "meldingen": start(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), null, zelf); break;
            case "toetsenbord": start(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS), null, zelf); break;
            case "ontwikkelaar": start(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), new Intent(Settings.ACTION_SETTINGS), zelf); break;
            case "ca": start(new Intent("com.android.settings.TRUSTED_CREDENTIALS_USER"), beveiliging, zelf); break;
            case "netwerk": start(new Intent(Settings.ACTION_WIRELESS_SETTINGS), new Intent(Settings.ACTION_SETTINGS), zelf); break;
            case "vpn": start(new Intent(Settings.ACTION_VPN_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS), zelf); break;
            case "update": start(new Intent("android.settings.SYSTEM_UPDATE_SETTINGS"), new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), zelf); break;
            case "playprotect": start(new Intent("com.google.android.gms.settings.VERIFY_APPS_SETTINGS").setPackage("com.google.android.gms"), beveiliging, zelf); break;
            case "privacy": start(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.ACTION_PRIVACY_SETTINGS) : beveiliging, beveiliging, zelf); break;
            case "installeren": start(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES), beveiliging, zelf); break;
            case "wifi": start(new Intent(Settings.ACTION_WIFI_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS), zelf); break;
            case "tijd": start(new Intent(Settings.ACTION_DATE_SETTINGS), new Intent(Settings.ACTION_SETTINGS), zelf); break;
            case "scherm": start(new Intent(Settings.ACTION_DISPLAY_SETTINGS), new Intent(Settings.ACTION_SETTINGS), zelf); break;
            case "scanmeldingen": start(NotifCenter.settingsIntent(ctx, ""), null, zelf); break;
            case "scankanaal": start(NotifCenter.settingsIntent(ctx, Signalen.CHANNEL), NotifCenter.settingsIntent(ctx, ""), zelf); break;
            case "achtergrond": start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.getPackageName(), null)), null, zelf); break;
            case "gebruik": start(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), null, zelf); break;
            case "bel21": start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "*#21#", null)), null, zelf); break;
            case "bel002": start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "##002#", null)), null, zelf); break;
            default: start(beveiliging, null, zelf);
        }
    }

    /**
     * De bewaking: een bron van Signalen (soort beveiliging) die op de achtergrond scant en meldt wat er nieuw is.
     * {@code aan} zet hem aan (maakt hem zo nodig) of uit. Geeft {ok} of {ok:false, fout}.
     */
    @JavascriptInterface public String bvBewaking(boolean aan) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONArray bronnen = Signalen.bronnen(ctx);
            JSONObject b = null;
            for (int i = 0; i < bronnen.length(); i++) if ("beveiliging".equals(bronnen.optJSONObject(i).optString("soort"))) b = new JSONObject(bronnen.optJSONObject(i).toString());
            if (b == null && !aan) return "{\"ok\":true}";
            if (b == null) b = new JSONObject().put("soort", "beveiliging").put("melden", "direct").put("belangrijk", true);
            Signalen.bewaarBron(ctx, b.put("aan", aan));
            App.plannen(() -> SignalenJob.schedule(ctx));
            return "{\"ok\":true}";
        } catch (Throwable e) {
            String m = e instanceof Signalen.Fout && e.getMessage() != null ? e.getMessage() : Taal.T("Opslaan lukte niet.");
            try { return new JSONObject().put("ok", false).put("fout", Taal.tx(ctx, m)).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
        }
    }

    // ---------------------------------------------------------------- Servercontrole (lokale VPN) en microfoon/camera

    /** De stand van de Servercontrole voor het scherm. Geen VpnService.prepare(): dat zet stilletjes de VPN van een andere app uit. */
    @JavascriptInterface public String bvDns() {
        try {
            JSONObject o = new JSONObject().put("kan", Build.VERSION.SDK_INT >= 29 && mag());
            if (Build.VERSION.SDK_INT < 29 || !mag()) return o.toString();
            boolean draait = VpnSvc.dnsModus();
            DnsWacht.Logboek log = DnsWachtTunnel.logboek(ctx);
            android.content.SharedPreferences p = DnsWacht.prefs(ctx);
            o.put("aan", DnsWacht.aan(ctx)).put("draait", draait).put("tunnel", VpnSvc.on() && !draait).put("status", VpnSvc.status == null ? "" : VpnSvc.status)
                    .put("vragen", DnsWachtTunnel.vragen).put("fouten", DnsWachtTunnel.fouten).put("laatsteOk", DnsWachtTunnel.laatsteOk)
                    .put("sinds", draait ? DnsWachtTunnel.begonnen : 0).put("uitReden", p.getString("uitReden", "")).put("uitT", p.getLong("uitT", 0))
                    .put("namen", log.aantalNamen());
            synchronized (log) { o.put("apps", log.apps.size()); }
            String naam = vastePriveDns();
            o.put("privedns", naam == null ? "" : Tekst.kap(naam, 120));
            int[] g = DnsWachtTunnel.gebruik(ctx).telling(System.currentTimeMillis());
            o.put("gebruik", new JSONArray().put(g[0]).put(g[1]));
            return o.toString();
        } catch (Throwable t) { return "{}"; }
    }

    /**
     * Staat Privé-DNS vast op een aanbieder? Dan gaan de vragen niet via de Servercontrole. Eerst de instelling zelf
     * (het actieve netwerk is de VPN van Tools, daar staat het niet bij), anders het gewone netwerk.
     */
    private String vastePriveDns() {
        try {
            String modus = android.provider.Settings.Global.getString(ctx.getContentResolver(), "private_dns_mode");
            if ("hostname".equals(modus)) {
                String naam = android.provider.Settings.Global.getString(ctx.getContentResolver(), "private_dns_specifier");
                if (naam != null && !naam.isEmpty()) return naam;
            }
        } catch (Throwable ignored) { }
        try {
            android.net.ConnectivityManager cm = ctx.getSystemService(android.net.ConnectivityManager.class);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc == null || nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) continue;
                android.net.LinkProperties lp = cm.getLinkProperties(n);
                String naam = lp == null ? null : lp.getPrivateDnsServerName();
                if (naam != null && !naam.isEmpty()) return naam;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /**
     * Aan of uit. Aan: eerst toestemming van Android als dat nodig is (antwoord "consent"; daarna onVpnChanged).
     * Uit: meteen, en hij blijft uit tot Rene hem weer aanzet. Geeft "" of een zin.
     */
    @JavascriptInterface public String bvDnsZet(boolean aan) {
        if (!mag() || Build.VERSION.SDK_INT < 29) return Taal.tx(ctx, "De Servercontrole werkt vanaf Android 10");
        if (!aan) {
            DnsWacht.zet(ctx, false, "app");
            if (VpnSvc.dnsModus()) Vpn.stop(ctx, "app");
            return "";
        }
        DnsWacht.zet(ctx, true, null);
        String r = Vpn.start(ctx, DnsWacht.ID, "app");
        if (Vpn.NEED_CONSENT.equals(r)) { askConsent(DnsWacht.ID); return "consent"; }
        if (Vpn.BACKGROUND.equals(r)) return Taal.tx(ctx, "Android liet de VPN nu niet starten; probeer het nog eens");
        if (!r.isEmpty()) { DnsWacht.zet(ctx, false, "mislukt"); return Taal.tx(ctx, r); }
        return "";
    }

    /** Per app: hoeveel namen, hoe vaak, wanneer het laatst, en of er een naam van een lijst bij zat. */
    @JavascriptInterface public String bvDnsApps() {
        if (!mag() || Build.VERSION.SDK_INT < 29) return "[]";
        try {
            DnsWacht.Logboek log = DnsWachtTunnel.logboek(ctx);
            java.util.Set<String> met = new java.util.HashSet<>();
            JSONArray tr = treffers(log);
            for (int i = 0; i < tr.length(); i++) met.add(tr.getJSONObject(i).optString("pkg"));
            java.util.List<JSONObject> rijen = new java.util.ArrayList<>();
            synchronized (log) {
                for (java.util.Map.Entry<String, java.util.Map<String, long[]>> e : log.apps.entrySet()) {
                    long vragen = 0, laatst = 0;
                    for (long[] r : e.getValue().values()) { vragen += r[0]; laatst = Math.max(laatst, r[2]); }
                    rijen.add(new JSONObject().put("pkg", e.getKey()).put("namen", e.getValue().size()).put("vragen", vragen).put("laatst", laatst).put("treffer", met.contains(e.getKey())));
                }
            }
            for (JSONObject r : rijen) r.put("naam", DnsWachtTunnel.label(ctx, r.optString("pkg")));
            java.util.Collections.sort(rijen, (x, y) -> {
                int t = Boolean.compare(y.optBoolean("treffer"), x.optBoolean("treffer"));
                return t != 0 ? t : Long.compare(y.optLong("laatst"), x.optLong("laatst"));
            });
            return new JSONArray(rijen).toString();
        } catch (Throwable t) { return "[]"; }
    }

    private JSONArray treffers(DnsWacht.Logboek log) throws Exception {
        Beveiliging.Lijst l = BeveiligingScan.lijst(ctx);
        java.util.Map<String, String> srv = new java.util.HashMap<>(BeveiligingScan.spion(ctx).domeinen);
        srv.putAll(l.servers);
        return log.treffers(srv, l.websites);
    }

    /** De namen die één app opzocht, nieuwste eerst, met de bron als hij op een lijst staat. */
    @JavascriptInterface public String bvDnsApp(String pkg) {
        if (!mag() || Build.VERSION.SDK_INT < 29 || pkg == null) return "{}";
        try {
            DnsWacht.Logboek log = DnsWachtTunnel.logboek(ctx);
            Beveiliging.Lijst l = BeveiligingScan.lijst(ctx);
            java.util.Map<String, String> srv = new java.util.HashMap<>(BeveiligingScan.spion(ctx).domeinen);
            srv.putAll(l.servers);
            java.util.List<JSONObject> rijen = new java.util.ArrayList<>();
            synchronized (log) {
                java.util.Map<String, long[]> m = log.apps.get(pkg);
                if (m != null) for (java.util.Map.Entry<String, long[]> e : m.entrySet()) {
                    String b = Spionlijst.treffer(srv, e.getKey()), w = b == null ? Spionlijst.treffer(l.websites, e.getKey()) : null;
                    JSONObject r = new JSONObject().put("n", e.getKey()).put("aantal", e.getValue()[0]).put("eerst", e.getValue()[1]).put("laatst", e.getValue()[2]);
                    if (b != null) r.put("bron", b).put("soort", "server"); else if (w != null) r.put("bron", w).put("soort", "website");
                    rijen.add(r);
                }
            }
            java.util.Collections.sort(rijen, (x, y) -> {
                int t = Boolean.compare(y.has("bron"), x.has("bron"));
                return t != 0 ? t : Long.compare(y.optLong("laatst"), x.optLong("laatst"));
            });
            return new JSONObject().put("pkg", pkg).put("naam", DnsWachtTunnel.label(ctx, pkg)).put("namen", new JSONArray(rijen)).toString();
        } catch (Throwable t) { return "{}"; }
    }

    /** Alles wat de Servercontrole bijhield wissen (de instelling blijft). */
    @JavascriptInterface public void bvDnsWis() {
        if (!mag() || Build.VERSION.SDK_INT < 29) return;
        DnsWachtTunnel.logboek(ctx).wis();
        new Thread(App.veilig(() -> DnsWachtTunnel.bewaar(ctx)), "beveiliging-dns-wis").start();
    }

    /** Overzicht van microfoon- en cameragebruik, nieuwste eerst (alleen tonen, niet melden). */
    @JavascriptInterface public String bvGebruik() {
        if (!mag() || Build.VERSION.SDK_INT < 29) return "{}";
        try {
            DnsWacht.Gebruik g = DnsWachtTunnel.gebruik(ctx);
            JSONArray l = new JSONArray();
            java.util.Map<String, String> namen = new java.util.HashMap<>();
            synchronized (g) {
                for (int i = g.lijst.size() - 1; i >= 0; i--) l.put(new JSONObject(g.lijst.get(i).toString()));
            }
            for (int i = 0; i < l.length(); i++) {
                JSONObject r = l.getJSONObject(i);
                String app = r.optString("app");
                if (app.isEmpty()) continue;
                if (!namen.containsKey(app)) namen.put(app, ctx.getPackageName().equals(app) ? "Tools" : DnsWachtTunnel.label(ctx, app));
                r.put("appNaam", namen.get(app));
            }
            int[] t = g.telling(System.currentTimeMillis());
            return new JSONObject().put("lijst", l).put("telling", new JSONArray().put(t[0]).put(t[1])).put("loopt", VpnSvc.dnsModus())
                    .put("toegang", GebruikStore.usageAccess(ctx)).toString();
        } catch (Throwable t) { return "{}"; }
    }

    @JavascriptInterface public void bvGebruikWis() {
        if (!mag() || Build.VERSION.SDK_INT < 29) return;
        DnsWachtTunnel.gebruik(ctx).wis();
        new Thread(App.veilig(() -> DnsWachtTunnel.bewaar(ctx)), "beveiliging-gebruik-wis").start();
    }
}
