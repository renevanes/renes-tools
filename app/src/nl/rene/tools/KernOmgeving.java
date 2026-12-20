package nl.rene.tools;

import android.content.Context;

import nl.rene.kern.Kern;

import org.json.JSONObject;

/**
 * Wat de kern van Tools nodig heeft voor het foutlogboek, de statistieken, Diagnose en Melden (zie kern/LEESMIJ.md):
 * de Play-regels, het logboek van App.log, de accu, de taak (Care), de sleutel van deze installatie en wat de tools
 * aan een melding meegeven. Gezet in App.onCreate.
 */
final class KernOmgeving implements Kern.Omgeving {
    @Override public String naam() { return "Tools"; }
    @Override public String pakket() { String n = App.class.getName(); return n.substring(0, n.lastIndexOf('.') + 1); }
    @Override public boolean mag(Context c, String functie) { return PlayPolicy.allows(c, functie); }
    @Override public String nietHier(Context c) { return PlayPolicy.unavailable(c); }
    /** Lezen terwijl niemand schrijft (App.log is synchronized op App.class): nooit een halve melding. */
    @Override public String logboek(Context c) throws Exception {
        synchronized (App.class) { return App.file(c).isFile() ? TekstBestand.lees(App.file(c), false) : ""; }
    }
    @Override public long logboekTijd(Context c) { java.io.File f = App.file(c); return f.isFile() ? f.lastModified() : 0; }
    @Override public boolean accuBeperkt(Context c) { return Care.batteryProblem(c) != null; }
    @Override public Class<? extends android.app.Service> taken() { return Care.class; }
    @Override public javax.crypto.SecretKey sleutel() throws Exception { return Secure.deviceKey(); }
    @Override public String meldingTool(Context c, String tool, String soort, String wat) {
        switch (tool) {
            case "facturen": return FacturenMelding.voor(c, soort, wat);
            default: return "";
        }
    }
    @Override public String meldingScherm(String scherm, JSONObject gegevens) {
        return "idcopy".equals(scherm) ? IdKopieMelding.voor(gegevens) : null;
    }
}
