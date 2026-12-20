package nl.rene.tools;

import nl.rene.kern.Diagnose;
import nl.rene.kern.FoutInstellingen;
import nl.rene.kern.Statistiek;

import nl.rene.kern.Taal;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/** Scanrapporten voor trends. Alleen eigen vaste velden en aantallen gaan naar de privé-repository. */
final class BeveiligingRapport {
    private BeveiligingRapport() { }

    private static final AtomicBoolean BEZIG = new AtomicBoolean();
    private static final String[] SOORTEN = {"stalkerware", "verborgen", "eigenaar", "admin", "a11y", "meldingen", "toetsenbord",
            "buiten", "slot", "root", "ca", "proxy", "adbwifi", "adb", "vpn", "dns", "versleuteld", "bootloader", "playprotect", "onbekend", "patch",
            "wifi", "ontwikkelaar", "automatischeTijd", "schermtijd", "scanMeldingen", "achtergrondscan", "achtergrondlocatie"};
    private static final String[] STATUS = {"gecontroleerd", "bevinding", "onbekend", "zelf", "nvt"};

    static JSONObject maak(JSONObject scan) throws Exception {
        if (scan == null || scan.optLong("t") <= 0) return new JSONObject();
        JSONObject controles = new JSONObject(), gelezen = scan.optJSONObject("controles");
        for (String id : Beveiliging.CONTROLES) {
            String status = gelezen == null ? "" : gelezen.optString(id);
            controles.put(id, java.util.Arrays.asList(STATUS).contains(status) ? status : "onbekend");
        }
        JSONObject groepen = new JSONObject();
        JSONObject telling = new JSONObject().put("hoog", 0).put("midden", 0).put("laag", 0).put("vertrouwd", 0);
        JSONArray bev = scan.optJSONArray("bevindingen");
        for (int i = 0; bev != null && i < bev.length(); i++) {
            JSONObject b = bev.optJSONObject(i);
            if (b == null) continue;
            String soort = b.optString("soort");
            if (!java.util.Arrays.asList(SOORTEN).contains(soort)) soort = "overig";
            String ernst = b.optBoolean("vertrouwd") ? "vertrouwd" : b.optString("ernst");
            if (!telling.has(ernst)) ernst = "laag";
            telling.put(ernst, telling.optInt(ernst) + 1);
            JSONObject groep = groepen.optJSONObject(soort);
            if (groep == null) {
                groep = new JSONObject();
                groepen.put(soort, groep);
            }
            groep.put(ernst, groep.optInt(ernst) + 1);
        }
        JSONObject veranderd = new JSONObject(), wijzig = scan.optJSONObject("veranderd");
        for (String id : new String[]{"erbij", "weg", "gewijzigd"}) {
            JSONArray a = wijzig == null ? null : wijzig.optJSONArray(id);
            veranderd.put(id, a == null ? 0 : a.length());
        }
        JSONObject toestel = scan.optJSONObject("toestel");
        JSONObject lijst = new JSONObject().put("pakketten", scan.optInt("lijstAantal"));
        String revisie = scan.optString("lijstRevisie"), bron = scan.optString("lijstBron");
        if (revisie.matches("[0-9a-f]{64}")) lijst.put("sha256", revisie);
        if ("meegeleverd".equals(bron) || "opgehaald".equals(bron)) lijst.put("bron", bron);
        String versie = scan.optString("tools");
        return new JSONObject().put("schema", 1).put("scantijd", Statistiek.iso(scan.optLong("t")))
                .put("tools", versie.matches("[0-9]+(\\.[0-9]+){1,2}") ? versie : "onbekend").put("androidApi", toestel == null ? 0 : toestel.optInt("sdk"))
                .put("scan", scan.has("hand") ? (scan.optBoolean("hand") ? "handmatig" : "bewaking") : "onbekend")
                .put("zichtbareApps", scan.optInt("aantalApps")).put("lijst", lijst)
                .put("controles", controles).put("telling", telling).put("bevindingenPerSoort", groepen).put("appWijzigingen", veranderd);
    }

    static JSONObject staat(Context c) throws Exception {
        SharedPreferences p = Statistiek.prefs(c);
        String repo = p.getString("repo", "");
        boolean kan = Statistiek.validRepo(repo) && !p.getString("token", "").isEmpty();
        boolean laatsteHier = repo.equals(p.getString("bvLaatsteRepo", ""));
        return new JSONObject().put("repo", repo).put("kan", kan).put("auto", kan && repo.equals(p.getString("bvAutoRepo", "")))
                .put("laatsteScan", laatsteHier ? p.getLong("bvLaatsteScan", 0) : 0)
                .put("laatste", laatsteHier ? p.getLong("bvLaatsteVerstuurd", 0) : 0)
                .put("fout", repo.equals(p.getString("bvPogingRepo", "")) ? Taal.tx(c, p.getString("bvPogingFout", "")) : "");
    }

    static boolean auto(Context c, boolean aan, String repo) throws Exception {
        SharedPreferences p = Statistiek.prefs(c);
        if (!aan) { p.edit().remove("bvAutoRepo").apply(); return true; }
        JSONObject s = staat(c);
        if (!s.optBoolean("kan") || !s.optString("repo").equals(repo)) return false;
        p.edit().putString("bvAutoRepo", repo).apply();
        return true;
    }

    static String bewijs(String json) throws Exception { return Beveiliging.sha256(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    static void dagelijks(Context c) throws Exception {
        JSONObject s = staat(c);
        if (!s.optBoolean("auto") || !FoutInstellingen.netOk(c) || !PlayPolicy.allows(c, "veilig")) return;
        verstuur(c, 0, s.optString("repo"), "", true);
    }

    /** Handmatig delen blijft aan de getoonde scan en bestemming gebonden. */
    static String verstuur(Context c, long scanTijd, String repo, String bewijs, boolean auto) throws Exception {
        if (!BEZIG.compareAndSet(false, true)) return Taal.T("Er wordt al verstuurd");
        try {
            JSONObject s = staat(c);
            if (!s.optBoolean("kan") || !s.optString("repo").equals(repo) || (auto && !s.optBoolean("auto")))
                return Taal.T("Stel eerst de repository en de sleutel in");
            JSONObject scan = BeveiligingScan.bewaardeScan(c);
            long t = scan == null ? 0 : scan.optLong("t");
            if (t <= 0 || (!auto && t != scanTijd)) return Taal.T("De scan is gewijzigd. Open het rapport opnieuw.");
            if (s.optLong("laatsteScan") == t || (auto && System.currentTimeMillis() - s.optLong("laatste") < Beveiliging.DAG)) return "";
            String json = maak(scan).toString(2);
            if (!auto && !bewijs(json).equals(bewijs)) return Taal.T("De scan is gewijzigd. Open het rapport opnieuw.");
            String inhoud = json + "\n";
            String standaard = Statistiek.path(t, Statistiek.installId(c));
            String naam = standaard.substring(standaard.lastIndexOf('/') + 1, standaard.length() - 5);
            String fout = Statistiek.zet(c, "beveiligingscheck/" + naam + "-" + t + ".json", inhoud, "Scanrapport Beveiligingscheck", repo, auto);
            long nu = System.currentTimeMillis();
            SharedPreferences p = Statistiek.prefs(c);
            if (repo.equals(p.getString("repo", ""))) {
                SharedPreferences.Editor e = p.edit().putString("bvPogingRepo", repo).putString("bvPogingFout", fout);
                if (fout.isEmpty()) e.putString("bvLaatsteRepo", repo).putLong("bvLaatsteScan", t).putLong("bvLaatsteVerstuurd", nu);
                e.apply();
            }
            if (fout.isEmpty()) Diagnose.noteer(c, nu, "veilig", inhoud.length());
            return fout;
        } finally { BEZIG.set(false); }
    }
}
