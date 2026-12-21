package nl.rene.tools;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Een stroom die na {@code max} bytes een fout geeft (basis: feeds, pagina's, downloads van onbekende grootte). */
final class Begrensd extends FilterInputStream {
    private long left;
    Begrensd(InputStream in, long max) { super(in); left = max; }
    @Override public int read() throws IOException { if (left <= 0) throw new IOException("Feed is te groot"); int r = super.read(); if (r >= 0) left--; return r; }
    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (left <= 0) throw new IOException("Feed is te groot");
        int r = super.read(b, off, (int) Math.min(len, left));
        if (r > 0) left -= r;
        return r;
    }

    /** Leest een stroom helemaal in, hooguit max bytes (meer = een fout). */
    static byte[] lees(InputStream in, long max) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n; long tot = 0;
        while ((n = in.read(b)) != -1) { tot += n; if (tot > max) throw new Exception("Bestand te groot"); o.write(b, 0, n); }
        return o.toByteArray();
    }
}
