package nl.rene.tools;

import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

/** Het gedeelde bankvenster ({@link BankVenster}) met een verzonnen bank, zonder robot. */
public final class ProefBank extends BankVenster {
    static boolean zonderBank = false;
    int vast = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (zonderBank) { finish(); return; }
        try {
            bank = new JSONObject().put("naam", "Proefbank").put("startUrl", "https://bank.example/")
                    .put("domeinen", new JSONArray().put("bank.example")).put("apps", new JSONArray().put("nl.proef.bank"));
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
        bouw("Proefbank", "Openen…", "Sluiten", new SiteVenster.Chrome());
        open();
    }

    @Override void vastgelopen() { vast++; }
}
