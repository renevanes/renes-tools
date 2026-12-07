package nl.rene.tools;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * "Delen → Link nakijken": gedeelde tekst (een sms, een mail, een link) gaat naar Veilig openen, dat de links eruit haalt en
 * op de telefoon nakijkt. Alleen tekst; er wordt niets geopend of bewaard.
 */
public class VeiligDeelActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { neem(getIntent()); } catch (Throwable ignored) { } // een vreemde intent van een andere app laat Tools niet stoppen
        finish();
    }

    private void neem(Intent i) {
        CharSequence t = i == null || !Intent.ACTION_SEND.equals(i.getAction()) ? null : i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t != null && PlayPolicy.allows(this, "veiligopenen")) {
            String s = t.toString();
            VeiligOpenenBridge.gedeeld = s.length() > LinkControle.MAX_INVOER ? s.substring(0, LinkControle.MAX_INVOER) : s;
            startActivity(new Intent(this, MainActivity.class).putExtra("open", "veiligopenen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
    }
}
