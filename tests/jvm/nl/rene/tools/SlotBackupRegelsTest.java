package nl.rene.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Instellingen die met het slot of FLAG_SECURE te maken hebben, gaan niet mee in de Google-backup van Android en niet bij
 * het overzetten naar een andere telefoon: wie daar het slot of het afschermen versoepelde, doet dat op de nieuwe
 * telefoon bewust opnieuw (met de vraag die daarbij hoort).
 */
public class SlotBackupRegelsTest {
    static void check(boolean ok, String wat) { System.out.println((ok ? "✓ " : "✗ ") + wat); if (!ok) throw new AssertionError(wat); }

    public static void main(String[] a) throws Exception {
        String br = new String(Files.readAllBytes(Paths.get("app/res/xml/backup_rules.xml")), StandardCharsets.UTF_8);
        String dr = new String(Files.readAllBytes(Paths.get("app/res/xml/data_rules.xml")), StandardCharsets.UTF_8);
        int cb = dr.indexOf("<cloud-backup"), dt = dr.indexOf("<device-transfer");
        check(cb >= 0 && dt > cb, "data_rules heeft cloud-backup en device-transfer");
        for (String naam : new String[]{"lock", "toolslot", "schermafdruk", "wachtwoorden"}) {
            String ex = "<exclude domain=\"sharedpref\" path=\"" + naam + ".xml\" />";
            check(br.contains(ex), naam + ": niet in de Android-backup (tot Android 11)");
            check(dr.substring(cb, dt).contains(ex), naam + ": niet in de Google-backup");
            check(dr.substring(dt).contains(ex), naam + ": niet bij overzetten naar een andere telefoon");
        }
        System.out.println("SlotBackupRegelsTest: alles goed");
    }
}
