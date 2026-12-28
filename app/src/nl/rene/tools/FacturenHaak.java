package nl.rene.tools;

import android.content.Context;

/** Haken van Facturen in de basis ({@link ModuleHaak}). */
final class FacturenHaak extends ModuleHaak {
    @Override void tijdzone(Context c) { if (!play(c)) FacturenJob.schedule(c); }

    @Override void naWissel(Context c) { FacturenJob.schedule(c); }

    /** Een leverancier is ingelogd: die heeft zijn sessiecookies nog nodig. */
    @Override boolean websiteBezig() { return FacturenRun.LOPEND.get() != null; }

    /** Het dossier weet dat de factuur niet meer in de kluis staat. */
    @Override void kluisWeg(Context c, String soort, String id) throws Exception { if ("factuur".equals(soort)) FacturenKluis.kluisWeg(c, id); }
}
