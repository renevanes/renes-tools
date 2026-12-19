package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * Onzichtbare tussenstap voor de knop "Starten" in een melding van Automatiseringen.
 * Android staat niet toe dat een ontvanger na een tik op een melding een app opent, een activiteit wel.
 */
public class AutoRunActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent() == null ? null : getIntent().getStringExtra("id");
        boolean doRun = getIntent() != null && getIntent().getBooleanExtra("run", false);
        JSONObject r = id == null ? null : Auto.rule(this, id);
        if (id != null) Auto.cancel(this, Auto.notifId(id));
        AutoA11y.clearPending(); // niet nog een keer na het ontgrendelen
        if (r != null && AutoActions.internal(r)) {
            if (doRun) { boolean ok = AutoActions.run(this, r); Auto.log(this, r, ok ? Taal.t(this, "Gestart vanuit de melding: {wat}", "wat", AutoActions.label(r)) : Taal.t(this, "Starten lukte niet: {wat}", "wat", AutoActions.label(r))); }
            finish();
            return;
        }
        if (r != null) {
            boolean hasSteps = r.optJSONArray("steps") != null && r.optJSONArray("steps").length() > 0;
            if (doRun && hasSteps && AutoA11y.ready()) {
                Auto.log(this, r, Taal.t(this, "Gestart vanuit de melding"));
                HomeWidgets.parkMark(this, r);
                AutoA11y.run(this, r);
            } else {
                if (!Auto.openApp(this, r)) Toast.makeText(this, Taal.tx(this, "De app is niet gevonden"), Toast.LENGTH_LONG).show();
                else if (doRun) {
                    HomeWidgets.parkMark(this, r);
                    if (hasSteps) Toast.makeText(this, Taal.tx(this, "Automatisch tikken staat uit: druk zelf op de knoppen"), Toast.LENGTH_LONG).show();
                }
                if (doRun) Auto.log(this, r, "App geopend vanuit de melding");
            }
        }
        finish();
    }
}
