package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import org.json.JSONObject;
import org.junit.Test;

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
        assertTrue(k != null);
    }
}
