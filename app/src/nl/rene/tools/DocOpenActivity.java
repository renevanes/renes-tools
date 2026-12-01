package nl.rene.tools;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * "Openen met → Tools" voor documenten (Word, Excel, PowerPoint, OpenDocument, RTF, tekst, CSV, JSON, XML, HTML, e-mail,
 * zip, e-boeken) en audio/video. Leest het bestand meteen in het geheugen (het leesrecht van de andere app geldt alleen voor
 * deze activiteit), zet het klaar in de Documentlezer en opent die. Audio en video gaan zonder kopie naar de speler.
 * Alleen een bestand dat de andere app zelf mocht doorgeven (met leesrecht); niets wordt opgeslagen of verstuurd.
 */
public class DocOpenActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        final Uri u = i == null ? null : i.getData();
        if (u == null || !Intent.ACTION_VIEW.equals(i.getAction()) || !PdfTools.grantedBySender(i, java.util.Collections.singletonList(u))) { fout("Dit bestand kan niet worden geopend"); return; }
        try { PdfTools.checkUri(this, u); } catch (Exception e) { fout("Dit bestand kan niet worden geopend"); return; }
        if (eigen(u)) { fout("Dit bestand kan niet worden geopend"); return; } // bestanden van Tools zelf alleen vanuit Tools
        String type = i.getType() == null ? "" : i.getType();
        if (type.startsWith("audio/") || type.startsWith("video/")) {
            MediaKijkActivity.start(this, u, PdfTools.displayName(this, u), true);
            finish();
            return;
        }
        Toast.makeText(this, Taal.tx(this, "Openen…"), Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(Doorwerken.door("doclezer-openen", () -> {
            String r;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                if (in == null) throw new DocXml.Fout(Taal.T("Dit bestand kan niet worden geopend"));
                byte[] data = DocXml.lees(in, DocLezer.MAX_BESTAND);
                if (data == null) throw new DocXml.Fout(Taal.T("Dit bestand is te groot om te openen"));
                r = DocLezerBridge.zet(app, PdfTools.displayName(app, u), data);
            } catch (Throwable t) {
                r = "{\"error\":" + org.json.JSONObject.quote(Taal.tx(app, t instanceof DocXml.Fout && t.getMessage() != null ? t.getMessage() : Taal.T("Dit bestand kan niet worden geopend"))) + "}";
            }
            final String res = r;
            runOnUiThread(() -> {
                DocLezerBridge.wacht = res;
                startActivity(new Intent(this, MainActivity.class).putExtra("open", "doclezer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            });
        }), "doclezer-openen").start();
    }

    /** Een adres van Tools zelf (bijv. Gemaakt of de kluisweergave): een andere app mag die hier niet laten openen. */
    private boolean eigen(Uri u) {
        String auth = u.getAuthority();
        if (auth == null) return true;
        if (auth.contains("@")) auth = auth.substring(auth.indexOf('@') + 1);
        if (PdfProvider.AUTH.equals(auth) || auth.startsWith(getPackageName())) return true;
        try { android.content.pm.ProviderInfo pi = getPackageManager().resolveContentProvider(auth, 0); return pi != null && getPackageName().equals(pi.packageName); }
        catch (Exception e) { return true; }
    }

    private void fout(String m) { Toast.makeText(this, Taal.tx(this, m), Toast.LENGTH_LONG).show(); finish(); }
}
