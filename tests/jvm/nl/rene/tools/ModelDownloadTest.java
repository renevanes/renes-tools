package nl.rene.tools;

import nl.rene.kern.Download;

import java.io.File;
import java.nio.file.Files;

/** AI-modellen downloaden: de foutmeldingen in gewone taal en een half bestand overnemen (het downloaden zelf: DownloadTest van de kern). */
public class ModelDownloadTest {
    static boolean all = true;
    static void ok(boolean c, String m) { System.out.println((c ? "✓ " : "✗ ") + m); if (!c) all = false; }

    public static void main(String[] a) throws Exception {
        java.io.IOException vol = new java.io.IOException("write failed: ENOSPC (No space left on device)");
        ok(ModelDownloadService.why(new Download.Fataal("Download mislukt (HTTP 404)", 404)).contains("404"), "een fout van de server");
        ok(ModelDownloadService.why(vol).equals("Te weinig opslag") && ModelDownloadService.why(new Download.GeenRuimte(vol)).equals("Te weinig opslag"), "opslag vol");
        ok(ModelDownloadService.why(new Download.Offline(new java.net.UnknownHostException("x"))).equals("Geen verbinding; tik op Verder om door te gaan"), "geen verbinding: Verder");
        ok(ModelDownloadService.why(new java.net.UnknownHostException("Unable to resolve host")).startsWith("Downloaden mislukt"), "iets anders: opnieuw proberen");

        // Een vooraf op volle grootte gezet bestand (zoals de DownloadManager): alleen het echte stuk houden
        File f = File.createTempFile("model", ".download");
        try {
            Files.write(f.toPath(), new byte[300_000]);
            ok(!LocalAi.keepPart(f, 300_001) && !LocalAi.keepPart(f, -1), "onbekend of te veel: niet houden");
            Files.write(f.toPath(), new byte[300_000]);
            ok(LocalAi.keepPart(f, 120_000) && f.length() == 120_000, "vooraf gereserveerd bestand: ingekort tot wat binnen is");
        } finally { f.delete(); }
        System.out.println(all ? "Alles goed" : "Mislukt");
        System.exit(all ? 0 : 1);
    }
}
