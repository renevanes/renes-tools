package nl.rene.tools;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Een telefoon vol gegevens, een backup daarvan, en de stand om te vergelijken. */
public abstract class BackupProef extends Toestel {

    static JSONObject backup(android.content.Context c) {
        assertTrue(AllBackup.tryBegin());
        return AllBackup.run(c, false);
    }

    void vul() throws Exception {
        Kluis.ontgrendeld(c);
        Herstel.setState(c, Herstel.EXISTING);
        prefs("webstore").edit().putString("all", "{\"thema\":\"donker\"}").putBoolean("pending", true).commit();
        prefs("nieuwetool").edit().putInt("i", 7).putLong("l", 1L << 40).putFloat("f", 1.5f).putBoolean("b", true)
                .putStringSet("s", new java.util.HashSet<>(java.util.Arrays.asList("één", "twee"))).commit();
        prefs("vpn").edit().putString("tunnels", new JSONArray().put(new JSONObject().put("id", "t1").put("name", "Thuis")
                .put("conf", AppData.seal(Secure.deviceKey(), "geheime tunnel"))).toString()).commit();
        prefs("spotify").edit().putString("refresh", AppData.seal(Secure.deviceKey(), "ververs-sleutel")).commit();
        Secure.geheimZet(prefs("wabackup"), "waKey", "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff");
        Secure.geheimZet(prefs("music"), "token", "audd-proefsleutel");
        prefs("lock").edit().putString("codeHash", "hash").putBoolean("codeBio", true).commit();
        appBestand("notes.json", "[{\"id\":\"1\",\"text\":\"boodschappen\"}]");
        appBestand("eentoolvanlater/diep/er/bestand.txt", "gaat vanzelf mee");
        appBestand("leeg.txt", "");
        appBestand("call-recordings/groot.m4a", ruis(1, 200_000));
        appBestand("call-recordings/kopie.m4a", ruis(1, 200_000));
        new File(c.getFilesDir(), "call-recordings/groot.m4a").setLastModified(1_700_000_000_000L);
        JSONObject d = Kluis.addStream(c, new ByteArrayInputStream(ruis(2, 90_000)), "paspoort.pdf", "application/pdf", "Persoonlijk", null);
        Kluis.addVersion(c, d.getString("id"), new ByteArrayInputStream(ruis(3, 70_000)), "nieuw");
        Kluis.addStream(c, new ByteArrayInputStream("kort".getBytes(StandardCharsets.UTF_8)), "brief.txt", "text/plain", "Overig", null);
        AllBackup.prefs(c).edit().putBoolean("part_notifications", true).commit();
        prefs("notification_history").edit().putBoolean("enabled", true).commit();
        NotificationHistory.record(c, "sleutel-1", System.currentTimeMillis() - 200_000, "nl.proef.app", "Proef", "Titel", "Tekst met é");
        NotificationHistory.record(c, "sleutel-2", System.currentTimeMillis() - 100_000, "nl.proef.app", "Proef", "Nog een", "Bericht");
    }

    /** Alles wat terug moet komen, leesbaar (de sleutels van de telefoon verschillen immers). */
    Map<String, String> stand() throws Exception {
        Map<String, String> m = new TreeMap<>();
        for (Map.Entry<String, String> e : inhoud(c.getFilesDir()).entrySet())
            if (!e.getKey().startsWith("kluis/") && AppData.fileRule(e.getKey()) == null) m.put(e.getKey(), e.getValue());
        JSONArray l = Kluis.list(c);
        for (int i = 0; i < l.length(); i++) for (String b : Kluis.blobs(l.getJSONObject(i))) {
            ByteArrayOutputStream uit = new ByteArrayOutputStream();
            Kluis.decrypt(new ByteArrayInputStream(lees(new File(Kluis.dir(c), b + ".bin"))), uit);
            m.put("kluis " + l.getJSONObject(i).getString("name") + " " + b, AppData.hex(AppData.sha256().digest(uit.toByteArray())));
        }
        JSONObject geheim = new JSONObject();
        JSONObject p = AppBackup.prefsSnapshot(c, geheim, new AppData.Manifest()).getJSONObject("files");
        for (java.util.Iterator<String> it = p.keys(); it.hasNext(); ) {
            String f = it.next();
            for (java.util.Iterator<String> k = p.getJSONObject(f).keys(); k.hasNext(); ) { String s = k.next(); m.put("instelling " + f + "/" + s, p.getJSONObject(f).get(s).toString()); }
        }
        m.put("geheim", geheim.toString());
        java.io.StringWriter w = new java.io.StringWriter();
        NotificationHistory.dumpRows(c, w);
        m.put("meldingen", w.toString());
        return m;
    }

    /** Wat er na terugzetten bewust anders is: de vingerafdruk staat uit, en de uitkomst van de laatste backup. */
    static Map<String, String> vergelijkbaar(Map<String, String> m) {
        Map<String, String> r = new TreeMap<>(m);
        for (String k : m.keySet()) if (k.startsWith("instelling allbackup/") || "instelling lock/codeBio".equals(k)) r.remove(k);
        return r;
    }

    Uri archief(JSONObject uitkomst) throws Exception { return adres(Secure.DIR + "/" + uitkomst.getString("archive")); }

    void opgeruimd() {
        assertFalse("klaargezette map weg", AppBackup.stageDir(c).exists());
        assertFalse("opzij gezette map weg", AppBackup.oldDir(c).exists());
        assertFalse("logboek van terugzetten weg", AppBackup.journal(c).exists());
    }

    /** Backup openen en klaarzetten, zoals op het scherm Terugzetten. */
    void klaarzetten(Uri u) throws Exception {
        Secure.open(c, u, WACHTWOORD);
        AppBackup.stage(c, Secure.openUri, Secure.openKey, 0, null);
    }

    /** Een andere stand dan in de backup: zo is te zien of er echt alles vervangen of juist niets veranderd is. */
    void andereGegevens() throws Exception {
        Kluis.ontgrendeld(c);
        Herstel.setState(c, Herstel.EXISTING);
        appBestand("notes.json", "[{\"id\":\"9\",\"text\":\"ander\"}]");
        appBestand("alleenhier/x.txt", "alleen op deze telefoon");
        prefs("nieuwetool").edit().putInt("i", 99).putString("extra", "alleen hier").commit();
        Kluis.addStream(c, new ByteArrayInputStream("ander document".getBytes(StandardCharsets.UTF_8)), "ander.txt", "text/plain", "Overig", null);
    }
}
