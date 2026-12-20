package nl.rene.tools;

import android.content.Context;

import java.util.List;

import nl.rene.kern.Embedden;

/**
 * Het zoekmodel van Slim zoeken ook voor Renes andere apps (keuze van Rene, 20-12-2026: één model op de telefoon in
 * plaats van één per app). De kern doet de controle (EmbedAanbieder); hier staat welk model en welke apps mogen.
 * Uit te zetten bij Assistent → Instellingen → Slim zoeken (localai → "delen").
 */
final class EmbedVoorApps {
    private EmbedVoorApps() { }

    /** Pakket en SHA-256 van het ondertekeningscertificaat (openbaar: staat in elke APK). Nieuwe app = een regel erbij. */
    static final String[][] APPS = {
        {"nl.rene.spelletjes", "B2:4D:F5:D0:5E:3C:3C:87:82:58:FA:3E:DD:5E:4D:DB:01:FD:3B:2E:EC:F7:3C:44:C3:DA:E9:B0:E7:32:2E:0B"},
        {"nl.eigencloud.app", "B9:31:CE:CE:07:6A:99:C2:AB:9D:48:88:98:ED:A5:4F:64:98:34:4F:0D:EC:2F:37:41:ED:0B:28:6F:62:5B:24"},
    };

    static boolean aan(Context c) { return LocalAi.prefs(c).getBoolean("delen", true); }

    static void aanbieden() {
        for (String[] a : APPS) Embedden.toestaan(a[0], a[1]);
        Embedden.aanbieden(new Motor(), EmbedVoorApps::aan);
    }

    static final class Motor implements Embedden.Motor {
        @Override public String model(Context c) { return LocalAi.EMBED.id + ":" + LocalAi.EMBED.sha.substring(0, 12); }

        @Override public List<float[]> embed(Context c, List<String> teksten, int dims) throws Exception {
            if (!LocalAi.ready(c, LocalAi.EMBED)) throw new Embedden.Fout(Embedden.GEEN_MODEL);
            List<float[]> v = LocalAi.embedVoorAnder(c, teksten, dims);
            if (v == null) throw new Embedden.Fout(Embedden.BEZIG); // de assistent of de zoekindex gaat voor
            return v;
        }
    }
}
