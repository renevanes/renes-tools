package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import org.junit.Test;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.io.File;
import java.util.Map;

/**
 * De telefoon valt uit midden in het terugzetten, op elk moment dat er iets in het logboek komt (net ervoor en net erna).
 * Na de volgende start moet alles van vóór het terugzetten er nog zijn, of alles uit de backup: nooit iets ertussenin.
 */
@Config(shadows = HerstelOmvallenTest.Omvallen.class, instrumentedPackages = "nl.rene.tools")
public final class HerstelOmvallenTest extends BackupProef {

    /** Geen Exception: die vangt de app af. Zo stopt alles meteen, zoals bij een lege accu. */
    static final class Uit extends Error { }

    @Implements(HerstelLog.class)
    public static final class Omvallen {
        static int nog = -1; // valt om bij regel nummer nog/2; even = net vóór de regel, oneven = net erna
        @Implementation protected static void line(File journal, String s) {
            if (nog == 0) { nog = -1; throw new Uit(); }
            Shadow.directlyOn(HerstelLog.class, "line", ClassParameter.from(File.class, journal), ClassParameter.from(String.class, s));
            if (nog == 1) { nog = -1; throw new Uit(); }
            if (nog > 1) nog -= 2;
        }
    }

    /** Zonder de willekeurige documentnummers: de documenten van andereGegevens() krijgen elke keer een ander. */
    static Map<String, String> zonderNummers(Map<String, String> m) {
        Map<String, String> r = new java.util.TreeMap<>();
        for (Map.Entry<String, String> e : m.entrySet())
            r.put(e.getKey().startsWith("kluis ") ? e.getKey().replaceAll(" [a-z0-9]+$", " ") + e.getValue() : e.getKey(), e.getValue());
        return r;
    }

    @Test public void uitvallenBijVervangen() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> uitBackup = stand();
        uitvallenOpElkMoment(archief(backup(c)), () -> { nieuweTelefoon(); andereGegevens(); }, zonderNummers(vergelijkbaar(uitBackup)));
    }

    /** Eén document niet te lezen bij het maken: de kluis van de telefoon en die uit de backup worden samengevoegd. */
    @Test public void uitvallenBijSamenvoegen() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        String kapot = Kluis.addStream(c, new java.io.ByteArrayInputStream(new byte[10]), "kapot.txt", "text/plain", "Overig", null).getString("id");
        schrijf(new File(Kluis.dir(c), kapot + ".bin"), new byte[]{1});
        Uri u = archief(backup(c));
        Begin begin = () -> {
            nieuweTelefoon();
            klaarzetten(u);
            assertEquals("", AppBackup.apply(c));
            andereGegevens();
            later();
            String id = "";
            for (int i = 0; i < Kluis.list(c).length(); i++) if (Kluis.list(c).getJSONObject(i).has("versions")) id = Kluis.list(c).getJSONObject(i).getString("id");
            Kluis.addVersion(c, id, new java.io.ByteArrayInputStream(new byte[20]), "");
        };
        begin.run();
        klaarzetten(u);
        assertEquals("", AppBackup.apply(c));
        assertEquals("paspoort, brief en het document van hier", 3, Kluis.list(c).length());
        uitvallenOpElkMoment(u, begin, zonderNummers(vergelijkbaar(stand())));
    }

    /** De stand van de telefoon vlak voor het terugzetten. */
    interface Begin { void run() throws Exception; }

    private void uitvallenOpElkMoment(Uri u, Begin begin, Map<String, String> daarna) throws Exception {
        int terug = 0, af = 0;
        for (int moment = 0; ; moment++) {
            assertTrue("er komt een eind aan", moment < 200);
            begin.run();
            Map<String, String> voor = stand();
            klaarzetten(u);
            Omvallen.nog = moment;
            boolean omgevallen = false;
            try { AppBackup.apply(c); } catch (Uit e) { omgevallen = true; }
            Omvallen.nog = -1;
            if (!omgevallen) break;
            // De app start opnieuw: niets meer in het geheugen
            AppBackup.staged = null;
            Secure.forget();
            AppBackup.recoverIfNeeded(c);
            Map<String, String> nu = stand();
            try {
                if (voor.equals(nu)) terug++;
                else { gelijk(daarna, zonderNummers(vergelijkbaar(nu))); af++; assertTrue("sleutel mee", Secure.on(c) && !Secure.broken(c)); }
                opgeruimd();
            } catch (AssertionError e) { throw new AssertionError("omgevallen op moment " + moment + ": " + e.getMessage(), e); }
        }
        assertTrue("teruggedraaid: " + terug + ", afgemaakt: " + af, terug >= 6 && af >= 3);
        gelijk(daarna, zonderNummers(vergelijkbaar(stand())));
    }
}
