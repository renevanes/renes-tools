package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Alles back-uppen, een nieuwe telefoon, terugzetten: komt alles precies terug? */
public final class BackupHeenEnWeerTest extends BackupProef {

    @Test public void allesKomtTerugOpEenNieuweTelefoon() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> voor = stand();
        JSONObject r = backup(c);
        assertTrue(r.toString(), r.has("app") && r.getJSONObject("app").getBoolean("ok"));
        assertTrue(r.toString(), r.has("archive"));
        nieuweTelefoon();
        assertEquals("nieuwe telefoon is leeg", 0, Kluis.list(c).length());
        JSONObject vraag = Secure.open(c, archief(r), null);
        assertTrue("een nieuwe telefoon maakt nog geen (lege) backup", backup(c).getJSONObject("all").getString("msg").startsWith("Nog niet"));
        assertTrue("vraagt het wachtwoord", vraag.getBoolean("needPw"));
        mislukt(() -> Secure.open(c, archief(r), "verkeerd-wachtwoord"));
        Secure.open(c, archief(r), WACHTWOORD);
        AppBackup.Staged s = AppBackup.stage(c, Secure.openUri, Secure.openKey, 0, null);
        AppBackup.staged = s;
        assertEquals("", AppBackup.apply(c));
        gelijk(vergelijkbaar(voor), vergelijkbaar(stand()));
        assertEquals("oude tijd terug", 1_700_000_000_000L, new File(c.getFilesDir(), "call-recordings/groot.m4a").lastModified());
        assertEquals("vingerafdruk opnieuw aanzetten", false, prefs("lock").getBoolean("codeBio", true));
        assertEquals("interface opnieuw vullen", "{\"thema\":\"donker\"}", prefs("webstore").getString("restoreAll", ""));
        assertTrue("backups lopen door met hetzelfde wachtwoord", Secure.on(c) && !Secure.broken(c));
        opgeruimd();
    }

    /** Sleutels in de instellingen staan versleuteld, gaan mee in de backup en komen versleuteld terug; ook uit een oude backup. */
    @Test public void geheimenAltijdVersleuteld() throws Exception {
        vul();
        String wa = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";
        for (String[] g : AppData.VERZEGELD) {
            String v = prefs(g[0]).getString(g[1], "");
            assertTrue("versleuteld bewaard: " + g[0], v.contains(":") && !v.contains("proef") && !v.contains("0011") && !v.contains("ververs"));
        }
        assertEquals(wa, WaChats.key(c));
        assertEquals("audd-proefsleutel", Music.token(c));
        Secure.setPassword(c, WACHTWOORD);
        Uri u = archief(backup(c));
        nieuweTelefoon();
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        assertEquals("WhatsApp-sleutel terug", wa, WaChats.key(c));
        assertEquals("AudD-sleutel terug", "audd-proefsleutel", Music.token(c));
        assertFalse("na terugzetten weer versleuteld", prefs("wabackup").getString("waKey", "").contains("0011"));
        // Een backup van vóór 28-12-2026: de sleutels stonden als gewone instelling in het (versleutelde) archief
        JSONObject oud = new JSONObject().put("format", AppData.FORMAT + "-prefs").put("version", 1).put("files", new JSONObject()
                .put("wabackup", new JSONObject().put("waKey", new JSONObject().put("t", "s").put("v", wa)))
                .put("music", new JSONObject().put("token", new JSONObject().put("t", "s").put("v", "oude-sleutel"))));
        JSONObject klaar = AppBackup.readyPrefs(oud.toString().getBytes(StandardCharsets.UTF_8), null);
        String verz = klaar.getJSONObject("wabackup").getJSONObject("waKey").getString("v");
        assertTrue("oude backup: versleuteld klaargezet", verz.contains(":") && !verz.contains("0011"));
        assertEquals(wa, Secure.geheimOpen(verz));
        assertEquals("oude-sleutel", Secure.geheimOpen(klaar.getJSONObject("music").getJSONObject("token").getString("v")));
        // Nog leesbaar op de telefoon (oudere versie): bij de start versleuteld, en blijft te lezen
        prefs("music").edit().putString("token", "leesbaar").commit();
        prefs("wabackup").edit().putString("waKey", "").commit();
        Secure.verzegelOud(c);
        assertTrue(prefs("music").getString("token", "").contains(":"));
        assertEquals("leesbaar", Music.token(c));
        assertFalse("leeg telt niet als sleutel", prefs("wabackup").contains("waKey"));
    }

    @Test public void vervangtAllesWatErStond() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> voor = stand();
        Uri u = archief(backup(c));
        nieuweTelefoon();
        andereGegevens();
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        gelijk(vergelijkbaar(voor), vergelijkbaar(stand()));
    }

    /** Een beschadigd, afgekapt of onvolledig archief: een melding, en er verandert niets. */
    @Test public void beschadigdArchiefVerandertNiets() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        JSONObject r = backup(c);
        File f = new File(backups, Secure.DIR + "/" + r.getString("archive"));
        byte[] goed = lees(f);
        nieuweTelefoon();
        andereGegevens();
        Map<String, String> voor = stand();
        for (int deel = 1; deel <= 9; deel++) {
            byte[] kapot = goed.clone();
            kapot[(int) ((long) goed.length * deel / 10)] ^= 1;
            schrijf(f, kapot);
            mislukt(() -> klaarzetten(archief(r)));
            schrijf(f, java.util.Arrays.copyOf(goed, goed.length * deel / 10));
            mislukt(() -> klaarzetten(archief(r)));
            assertFalse(AppBackup.stageDir(c).exists());
        }
        gelijk(voor, stand());
        schrijf(f, goed);
        klaarzetten(archief(r));
        vrij(100);
        assertTrue(mislukt(() -> klaarzetten(archief(r))).contains("Te weinig ruimte"));
        gelijk(voor, stand());
    }

    /** Een groot bestand (apart in Versleuteld/Grote bestanden) ontbreekt: dat ene blijft zoals het was, de rest komt terug. */
    @Test public void ontbrekendGrootBestand() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> voor = stand();
        Uri u = archief(backup(c));
        File[] groot = new File(backups, Secure.DIR + "/" + Blokken.DIR).listFiles((d, n) -> n.endsWith(".blok"));
        File opname = null;
        for (File f : groot) if (f.length() > 200_000) opname = f; // de opname; de kopie ervan staat er niet dubbel
        assertTrue(opname != null && opname.delete());
        nieuweTelefoon();
        appBestand("call-recordings/groot.m4a", "de versie van deze telefoon");
        klaarzetten(u);
        assertTrue(AppBackup.staged.missing.toString(), AppBackup.staged.missing.toString().contains("grote bestanden die ontbraken"));
        assertEquals("", AppBackup.apply(c));
        Map<String, String> nu = vergelijkbaar(stand()), wil = vergelijkbaar(voor);
        assertEquals("de versie van deze telefoon", new String(lees(new File(c.getFilesDir(), "call-recordings/groot.m4a")), StandardCharsets.UTF_8));
        for (Map<String, String> m : java.util.Arrays.asList(nu, wil)) { m.remove("call-recordings/groot.m4a"); m.remove("call-recordings/kopie.m4a"); }
        gelijk(wil, nu);
    }

    /** De kluis was bij het maken niet te lezen: dan blijft bij terugzetten de huidige kluis staan. */
    @Test public void onleesbareKluisHoudtDeHuidige() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        java.security.Key k = ProefSleutels.SLEUTELS.remove(Kluis.ALIAS);
        assertTrue(k != null);
        JSONObject r = backup(c);
        assertTrue("de backup van de rest lukt gewoon", r.getJSONObject("app").getBoolean("ok"));
        assertFalse("en telt niet als helemaal gelukt", r.getJSONObject("kluis").getBoolean("ok"));
        nieuweTelefoon();
        andereGegevens();
        klaarzetten(archief(r));
        assertTrue(AppBackup.staged.missing.toString().contains("je huidige kluis blijft"));
        assertEquals("", AppBackup.apply(c));
        assertEquals("ander.txt", Kluis.list(c).getJSONObject(0).getString("name"));
        assertEquals(1, Kluis.list(c).length());
    }

    /** Geen documenten in de backup: die van de telefoon blijven, en dat staat erbij. */
    @Test public void backupZonderDocumentenWistDeKluisNiet() throws Exception {
        Herstel.setState(c, Herstel.EXISTING);
        appBestand("notes.json", "[]");
        Secure.setPassword(c, WACHTWOORD);
        Uri u = archief(backup(c));
        nieuweTelefoon();
        andereGegevens();
        klaarzetten(u);
        assertTrue(AppBackup.staged.missing.toString().contains("die zaten niet in deze backup"));
        assertEquals("", AppBackup.apply(c));
        assertEquals("ander.txt", Kluis.list(c).getJSONObject(0).getString("name"));
        opgeruimd();
    }

    /**
     * Eén document was bij het maken niet te lezen: samenvoegen met de kluis op de telefoon. Alleen hier of hier nieuwer
     * blijft; wat hier weg is of ouder, komt uit de backup.
     */
    @Test public void deelsLeesbareKluisVoegtSamen() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        String kapot = document("kapot.txt", "eerst goed"), nieuwer = document("nieuwer.txt", "oud"), weg = document("weg.txt", "terug");
        String ouder = document("ouder.txt", "eerst");
        File ouderBin = new File(Kluis.dir(c), ouder + ".bin"), index = new File(Kluis.dir(c), "index.bin");
        byte[] ouderToen = lees(ouderBin);
        JSONArray toen = Kluis.list(c);
        later();
        Kluis.addVersion(c, ouder, new ByteArrayInputStream("daarna".getBytes(StandardCharsets.UTF_8)), "");
        File bin = new File(Kluis.dir(c), kapot + ".bin");
        byte[] goed = lees(bin);
        schrijf(bin, new byte[]{1, 2, 3});
        Uri u = archief(backup(c));
        // De telefoon loopt bij dit document achter op de backup
        schrijf(bin, goed);
        schrijf(ouderBin, ouderToen);
        Kluis.writeEncrypted(index, toen.toString().getBytes(StandardCharsets.UTF_8));
        later();
        Kluis.addVersion(c, nieuwer, new ByteArrayInputStream("nieuw".getBytes(StandardCharsets.UTF_8)), "");
        Kluis.delete(c, weg);
        String alleenHier = document("alleenhier.txt", "hier");
        klaarzetten(u);
        String melding = AppBackup.staged.missing.toString();
        assertTrue(melding, melding.contains("een deel van de kluis") && melding.contains("alleen op deze telefoon staat of daar nieuwer is, blijft"));
        byte[] heel = lees(index);
        schrijf(index, new byte[]{1});
        klaarzetten(u);
        melding = AppBackup.staged.missing.toString();
        assertTrue(melding, melding.contains("niet te lezen en wordt vervangen") && !melding.contains(", blijft"));
        schrijf(index, heel);
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        assertEquals("eerst goed", tekst(kapot));
        assertEquals("nieuw", tekst(nieuwer));
        assertEquals("terug", tekst(weg));
        assertEquals("daarna", tekst(ouder));
        assertEquals("hier", tekst(alleenHier));
        assertEquals("elk document één keer", 7, Kluis.list(c).length());
        kluisHeel(10);
        opgeruimd();
    }

    /**
     * Van een document met een oudere versie ontbreekt één groot bestand in de backup. Op dezelfde telefoon blijven dan het
     * document en zijn versie zoals ze waren, en de rest komt gewoon terug.
     */
    @Test public void ontbrekendKluisbestandOpDezelfdeTelefoon() throws Exception { ontbreekt(70_000); }

    @Test public void ontbrekendeOudereVersieOpDezelfdeTelefoon() throws Exception { ontbreekt(90_000); }

    private void ontbreekt(int grootte) throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> voor = stand();
        Uri u = archief(backup(c));
        int weg = 0;
        for (File f : new File(backups, Secure.DIR + "/" + Blokken.DIR).listFiles((d, n) -> n.endsWith(".blok")))
            if (f.length() >= grootte && f.length() < grootte + 1000 && f.delete()) weg++;
        assertEquals(1, weg);
        appBestand("notes.json", "veranderd");
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        gelijk(vergelijkbaar(voor), vergelijkbaar(stand()));
        kluisHeel(3);
        opgeruimd();
    }

    /** Bij elk document en elke versie hoort precies één bestand, en er ligt niets los. */
    private void kluisHeel(int bestanden) throws Exception {
        java.util.Set<String> horen = new java.util.TreeSet<>(), er = new java.util.TreeSet<>();
        for (int i = 0; i < Kluis.list(c).length(); i++) for (String b : Kluis.blobs(Kluis.list(c).getJSONObject(i))) horen.add(b + ".bin");
        for (String n : Kluis.dir(c).list()) if (!"index.bin".equals(n)) er.add(n);
        assertEquals(horen, er);
        assertEquals(bestanden, er.size());
    }

    /** Een gewoon bestand met precies dezelfde inhoud als een kluisdocument: het ene leesbaar, het andere versleuteld terug. */
    @Test public void zelfdeInhoudInEnBuitenDeKluis() throws Exception {
        vul();
        appBestand("aaa/zelfde.pdf", ruis(2, 90_000));
        appBestand("zzz/zelfde.pdf", ruis(3, 70_000));
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> voor = stand();
        Uri u = archief(backup(c));
        nieuweTelefoon();
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        gelijk(vergelijkbaar(voor), vergelijkbaar(stand()));
    }

    private String document(String naam, String tekst) throws Exception {
        return Kluis.addStream(c, new ByteArrayInputStream(tekst.getBytes(StandardCharsets.UTF_8)), naam, "text/plain", "Overig", null).getString("id");
    }

    private String tekst(String id) throws Exception {
        ByteArrayOutputStream uit = new ByteArrayOutputStream();
        Kluis.decrypt(new ByteArrayInputStream(lees(new File(Kluis.dir(c), id + ".bin"))), uit);
        return new String(uit.toByteArray(), StandardCharsets.UTF_8);
    }
}
