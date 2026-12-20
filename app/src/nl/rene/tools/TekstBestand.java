package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Tekstbestanden lezen en veilig schrijven (eventueel gzip): een gedeeld hulpje van de basis, voor elke module. */
final class TekstBestand {
    private TekstBestand() {}

    static String lees(File f, boolean gz) throws Exception {
        try (InputStream in = gz ? new GZIPInputStream(new FileInputStream(f)) : new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Schrijft eerst naar een tijdelijk bestand en hernoemt dan, zodat een onderbreking niets kapotmaakt. */
    static void schrijf(File f, String s, boolean gz) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        try {
            if (gz) {
                GZIPOutputStream g = new GZIPOutputStream(fo);
                try { g.write(s.getBytes(StandardCharsets.UTF_8)); g.finish(); fo.getFD().sync(); }
                finally { g.close(); } // sluit ook fo en geeft de Deflater vrij
            } else {
                fo.write(s.getBytes(StandardCharsets.UTF_8));
                fo.getFD().sync();
            }
        } finally { fo.close(); }
        if (!tmp.renameTo(f)) throw new Exception("Opslaan lukt niet: " + f.getName());
    }
}
