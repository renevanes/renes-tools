package nl.rene.kern;

import android.app.Activity;
import android.os.SystemClock;
import android.webkit.WebView;

/**
 * Reageert het weergaveproces van de WebView niet meer (Android 10+): een regel in het logboek (soort WEERGAVE), en
 * blijft het zo terwijl dit venster in beeld is en de focus heeft, dan na HERSTART_MS opnieuw starten (daarna bouwt
 * het venster zich opnieuw op, onRenderProcessGone: zie {@link Weergave#gestopt}). Kern, sinds 2.5.0. Een eigen klasse,
 * zodat een venster op Android 7–9 niets hoeft te laden wat daar niet bestaat: roep {@link #zet} alleen vanaf Android 10 aan.
 */
public final class WeergaveBewaking {
    private WeergaveBewaking() { }

    /** Ruim: een lange brugaanroep (exporteren) houdt de pagina ook even vast; dat is geen vastloper. */
    public static final long HERSTART_MS = 30_000;

    public static void zet(WebView web, Activity a) {
        try { web.setWebViewRenderProcessClient(new Klant(a)); } catch (Throwable ignored) { }
    }

    @android.annotation.TargetApi(29)
    static final class Klant extends android.webkit.WebViewRenderProcessClient {
        private final Activity a;
        private long sinds;
        private boolean gemeld;
        Klant(Activity a) { this.a = a; }

        @Override public void onRenderProcessUnresponsive(WebView v, android.webkit.WebViewRenderProcess r) {
            long nu = SystemClock.elapsedRealtime();
            if (sinds == 0) sinds = nu;
            boolean inBeeld = a.hasWindowFocus();
            if (!gemeld) { gemeld = true; Kern.log(a, "WEERGAVE", "weergave reageert niet meer (vastgelopen), " + (inBeeld ? "in beeld" : "niet in beeld")); }
            if (nu - sinds >= HERSTART_MS && inBeeld && r != null && !a.isFinishing()) {
                Kern.log(a, "WEERGAVE", "weergave vastgelopen: opnieuw gestart na " + (nu - sinds) / 1000 + " s");
                sinds = 0; gemeld = false;
                try { r.terminate(); } catch (Throwable ignored) { }
            }
        }

        @Override public void onRenderProcessResponsive(WebView v, android.webkit.WebViewRenderProcess r) {
            if (gemeld) Kern.log(a, "WEERGAVE", "weergave reageert weer na " + (SystemClock.elapsedRealtime() - sinds) / 1000 + " s");
            sinds = 0; gemeld = false;
        }
    }
}
