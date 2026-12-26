package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * De WebView-techniek uit de kern (nl.rene.kern.Weergave, sinds kern 2.5.0): elk venster met de brug Android zet zijn
 * WebView met Weergave.eigenPagina neer (geen file:// of content://), en nergens zet de app die toegang weer aan.
 */
public class WeergaveTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static final java.util.regex.Pattern BRUG = java.util.regex.Pattern.compile("addJavascriptInterface\\([^;]*\"Android\"\\)");

    static String lees(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        String stand = "dekking 0%, infaden hing, pagina zichtbaar";
        check(MainActivity.leegStand("\"" + stand + "\"").equals(" (" + stand + ")"), "leeg scherm: de stand van de pagina in de logregel");
        check(MainActivity.leegStand("\"dekking 0% van iemand\"").isEmpty() && MainActivity.leegStand("null").isEmpty() && MainActivity.leegStand(null).isEmpty(), "leeg scherm: iets anders van de pagina komt niet in het logboek");
        String kern = lees(BronCode.van("Weergave"));
        check(kern.contains("setAllowFileAccess(false)") && kern.contains("setAllowContentAccess(false)"),
                "Weergave.eigenPagina: geen file:// of content://");
        File[] bron = BronCode.java();
        check(bron != null && bron.length > 100, "broncode gevonden");
        int brug = 0;
        for (File f : bron) {
            String s = lees(f);
            if (s.contains("setAllowFileAccess(true)") || s.contains("setAllowContentAccess(true)"))
                check(false, f.getName() + ": zet file:// of content:// aan");
            if (BRUG.matcher(s).find()) {
                brug++;
                check(s.contains("Weergave.eigenPagina("), f.getName() + ": WebView met de brug via Weergave.eigenPagina");
            }
        }
        // Leeg scherm (Tools, met BeeldControle uit de kern): de pagina moet echt tekst tonen voordat de app ingrijpt
        String js = MainActivity.LEEG_TEKST_JS;
        check(js.contains("#toolslot.on") && js.contains("#player.on") && js.contains(".screen.on") && js.contains("video"), "controle kijkt naar het slotscherm, de speler, het open scherm en video");
        check(MainActivity.LEEG_HERBOUW_PAUZE_MS >= 5 * 60_000L, "venster hooguit eens per vijf minuten opnieuw opbouwen");
        // Losse app starten (Rene, 26-12-2026: even het overzicht van alle tools te zien): afgedekt tot de tool getekend is
        String ma = lees(BronCode.van("MainActivity"));
        check(ma.contains("coverOff(!isSolo() && Lock.locked(this), isSolo());"), "losse app: de afdeklaag wacht tot de tool getekend is");
        check(MainActivity.START_VANGNET_MS >= 10_000L && !ma.contains("showUi(); }, 4000)"), "een trage start haalt de afdeklaag niet te vroeg weg");
        check(brug >= 2, "vensters met de brug gevonden (" + brug + ")");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("WeergaveTest: alles goed");
    }
}
