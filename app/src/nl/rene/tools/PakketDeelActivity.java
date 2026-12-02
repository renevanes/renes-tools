package nl.rene.tools;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * "Delen → Pakket volgen": gedeelde tekst (een mail, een link van een vervoerder) gaat naar Pakketten, dat de volgcodes eruit
 * haalt en vraagt welke Rene wil volgen. Alleen tekst; er wordt niets bewaard voordat hij het in Pakketten bevestigt.
 */
public class PakketDeelActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { neem(getIntent()); } catch (Throwable ignored) { } // een vreemde intent van een andere app laat Tools niet stoppen
        finish();
    }

    private void neem(Intent i) {
        CharSequence t = i == null || !Intent.ACTION_SEND.equals(i.getAction()) ? null : i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t != null && PlayPolicy.allows(this, "pakketten")) {
            String s = t.toString();
            String onderwerp = i.getStringExtra(Intent.EXTRA_SUBJECT);
            if (onderwerp != null && !onderwerp.trim().isEmpty()) s = onderwerp.trim() + "\n" + s;
            PakketBridge.gedeeld = s.length() > 100_000 ? s.substring(0, 100_000) : s;
            startActivity(new Intent(this, MainActivity.class).putExtra("open", "pakketten").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
    }
}
