package nl.rene.tools;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

/**
 * Klembord delen met de gewone camera (wens van Rene, 19-12-2026): de QR-code van de pagina is een link naar
 * {@link Klembord#PAGINA}. Mag Tools die link openen (Android 12+: eenmalig aanzetten in Android, Standaard openen), dan
 * komt hij hier binnen. Die instelling beschermt niets: elke app op de telefoon kan dit venster starten, met een sleutel van
 * zichzelf. De bescherming is de vraag in de interface (kbLink): met de controlecode vooraf, en nooit terwijl er al een
 * sessie loopt. De code wacht hooguit {@link #GELDIG_MS} in het geheugen.
 */
public class KlembordLinkActivity extends Activity {
    static final long GELDIG_MS = 120_000;
    static final String HOST = "renevanes.github.io";
    private static String code;
    private static long tijd;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { neem(getIntent()); } catch (Throwable ignored) { } // een vreemde intent van een andere app laat Tools niet stoppen
        finish();
    }

    private void neem(Intent i) {
        if (i == null || !Intent.ACTION_VIEW.equals(i.getAction()) || !PlayPolicy.allows(this, "klembord")) return;
        String c = Klembord.linkCode(i.getDataString());
        if (c == null) return;
        zet(c);
        App.log(this, "KLEMBORD", c.isEmpty() ? "link geopend zonder code" : "link met code geopend");
        startActivity(new Intent(this, MainActivity.class).putExtra("open", "klembord-link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    static synchronized void zet(String c) {
        code = c;
        tijd = SystemClock.elapsedRealtime();
        try { new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(KlembordLinkActivity::vergeet, GELDIG_MS + 1000); } catch (Throwable ignored) { }
    }

    /** Een code die niemand ophaalde, niet langer in het geheugen houden dan nodig. */
    static synchronized void vergeet() { if (code != null && !geldig(SystemClock.elapsedRealtime(), tijd)) { code = null; tijd = 0; } }

    /** De code één keer: "" als er geen is of als hij te oud is. */
    static synchronized String neemCode() {
        String c = code;
        long t = tijd;
        code = null;
        tijd = 0;
        return c == null || !geldig(SystemClock.elapsedRealtime(), t) ? "" : c;
    }

    /** Nog geldig: gezet (t > 0) en hooguit {@link #GELDIG_MS} geleden (zuiver, KlembordTest). */
    static boolean geldig(long nu, long t) { return t > 0 && nu >= t && nu - t <= GELDIG_MS; }

    /** Mag Tools de link openen? 1 = ja, 0 = nee (zelf aanzetten), -1 = Android vraagt het zelf (ouder dan 12) of onbekend. */
    static int stand(Context c) {
        if (Build.VERSION.SDK_INT < 31) return -1;
        try {
            android.content.pm.verify.domain.DomainVerificationManager m = c.getSystemService(android.content.pm.verify.domain.DomainVerificationManager.class);
            android.content.pm.verify.domain.DomainVerificationUserState u = m == null ? null : m.getDomainVerificationUserState(c.getPackageName());
            if (u == null) return -1;
            if (!u.isLinkHandlingAllowed()) return 0;
            Integer s = u.getHostToStateMap().get(HOST);
            if (s == null) return 0; // Android 12+ opent een link die niet aan staat in de browser
            return s == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_NONE ? 0 : 1;
        } catch (Throwable t) { return -1; }
    }

    /** Het scherm van Android waar Rene de link aanzet (Standaard openen van Tools). */
    static void instellen(Activity a) {
        Intent i = Build.VERSION.SDK_INT >= 31
                ? new Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName()))
                : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName()));
        try { a.startActivity(i); }
        catch (Exception e) {
            try { a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName()))); }
            catch (Exception ignored) { }
        }
    }
}
