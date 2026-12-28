package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * Meekijken bij Facturen ophalen: dezelfde robot als op de achtergrond, maar in beeld. Handig de eerste keer, of als
 * de website iets vraagt wat de app niet weet (zelf inloggen, een code overtypen); daarna gaat de app zelf verder en
 * onthoudt de website je inlog meestal een tijd.
 */
public class FacturenActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView wv;
    private TextView status;
    private Button knop;
    private FacturenRun run;
    private boolean klaar;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        String id = getIntent().getStringExtra("id");
        JSONObject lev = id == null ? null : Facturen.leverancier(this, id);
        if (lev == null) { finish(); return; }

        SiteVenster.Balk balk = new SiteVenster.Balk(this, Taal.t(this, "Facturen · {naam}", "naam", lev.optString("naam")), Taal.t(this, "Starten…"));
        status = balk.status;
        knop = balk.knop(Taal.t(this, "Stoppen"), v -> { if (klaar || run == null) finish(); else run.stoppen(); });
        wv = new WebView(this);
        SiteVenster.toon(this, balk.wortel, wv);

        String err = FacturenRun.begin(this, id, wv, r -> h.post(() -> afgelopen(r)));
        if (!err.isEmpty()) { Toast.makeText(this, Taal.tx(this, err), Toast.LENGTH_LONG).show(); finish(); return; }
        run = FacturenRun.LOPEND.get();
        h.post(this::bijwerken);
    }

    private void bijwerken() {
        if (klaar || run == null) return;
        status.setText(run.voortgang);
        h.postDelayed(this::bijwerken, 500);
    }

    private void afgelopen(JSONObject r) {
        if (isFinishing() || isDestroyed()) return;
        klaar = true;
        status.setText((r.optBoolean("ok") ? "✓ " : "") + r.optString("msg"));
        knop.setText(Taal.t(this, "Sluiten"));
        if (r.optBoolean("ok")) h.postDelayed(this::finish, 2500);
    }

    @Override
    public void onBackPressed() {
        if (!klaar && run != null) run.stoppen();
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (!klaar && run != null) run.stoppen();
        if (wv != null) {
            ViewGroup p = (ViewGroup) wv.getParent();
            if (p != null) p.removeView(wv);
            // Pas opruimen als de robot klaar is met deze WebView
            WebView w = wv;
            new Handler(Looper.getMainLooper()).postDelayed(w::destroy, 1500);
        }
        super.onDestroy();
    }
}
