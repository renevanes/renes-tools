package nl.rene.tools;

import android.os.SystemClock;
import android.webkit.WebView;

/**
 * Reageert het weergaveproces van de WebView niet meer (Android 10+): een regel in het logboek (soort WEERGAVE), en
 * blijft het zo terwijl dit venster in beeld is en de focus heeft, dan na HERSTART_MS opnieuw starten (daarna bouwt
 * MainActivity het scherm opnieuw op, onRenderProcessGone). Een eigen klasse, zodat MainActivity op Android 7–9 niets
 * hoeft te laden wat daar niet bestaat: alleen {@link #zet} wordt aangeroepen, en dat alleen vanaf Android 10.
 */
final class WeergaveBewaking {
    private WeergaveBewaking() { }

    /** Ruim: een lange brugaanroep (exporteren) houdt de pagina ook even vast; dat is geen vastloper. */
    static final long HERSTART_MS = 30_000;

    static void zet(WebView web, MainActivity a) {
        try { web.setWebViewRenderProcessClient(new Klant(a)); } catch (Throwable ignored) { }
    }

    @android.annotation.TargetApi(29)
    static final class Klant extends android.webkit.WebViewRenderProcessClient {
        private final MainActivity a;
        private long sinds;
        private boolean gemeld;
        Klant(MainActivity a) { this.a = a; }

        @Override public void onRenderProcessUnresponsive(WebView v, android.webkit.WebViewRenderProcess r) {
            long nu = SystemClock.elapsedRealtime();
            if (sinds == 0) sinds = nu;
            boolean inBeeld = a.hasWindowFocus();
            if (!gemeld) { gemeld = true; App.log(a, "WEERGAVE", "weergave reageert niet meer (vastgelopen), " + (inBeeld ? "in beeld" : "niet in beeld")); }
            if (nu - sinds >= HERSTART_MS && inBeeld && r != null && !a.isFinishing()) {
                App.log(a, "WEERGAVE", "weergave vastgelopen: opnieuw gestart na " + (nu - sinds) / 1000 + " s");
                sinds = 0; gemeld = false;
                try { r.terminate(); } catch (Throwable ignored) { }
            }
        }

        @Override public void onRenderProcessResponsive(WebView v, android.webkit.WebViewRenderProcess r) {
            if (gemeld) App.log(a, "WEERGAVE", "weergave reageert weer na " + (SystemClock.elapsedRealtime() - sinds) / 1000 + " s");
            sinds = 0; gemeld = false;
        }
    }
}
