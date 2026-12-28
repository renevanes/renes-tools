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

    @Test public void uitvallenOpElkMoment() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        Map<String, String> uitBackup = vergelijkbaar(stand());
        Uri u = archief(backup(c));
        int terug = 0, af = 0;
        for (int moment = 0; ; moment++) {
            assertTrue("er komt een eind aan", moment < 200);
            nieuweTelefoon();
            andereGegevens();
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
                else { gelijk(uitBackup, vergelijkbaar(nu)); af++; assertTrue("sleutel mee", Secure.on(c) && !Secure.broken(c)); }
                opgeruimd();
            } catch (AssertionError e) { throw new AssertionError("omgevallen op moment " + moment + ": " + e.getMessage(), e); }
        }
        assertTrue("teruggedraaid: " + terug + ", afgemaakt: " + af, terug >= 6 && af >= 3);
        gelijk(uitBackup, vergelijkbaar(stand()));
    }
}
