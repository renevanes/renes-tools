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
}
