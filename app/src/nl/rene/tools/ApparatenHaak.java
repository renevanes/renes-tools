package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van Apparaten in de basis ({@link ModuleHaak}). */
final class ApparatenHaak extends ModuleHaak {
    @Override void naWissel(Context c) { ApparatenJob.ensure(c, false); }

    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("nearby", ApparatenScan.btPerm(c)); }
}
