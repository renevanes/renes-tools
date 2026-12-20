package nl.rene.tools;

import nl.rene.kern.Taal;

import java.io.IOException;

/** Veilig XML lezen (basis, gedeeld door feeds, OPML en documenten): geen eigen DTD, en de goede tekenset. */
final class XmlVeilig {
    private XmlVeilig() { }

    /**
     * Weigert een entiteit-declaratie waar die ook staat vóór het begin van het hoofdelement (alleen daar kan een
     * DTD staan). Nodig omdat de parser van Android declaraties niet doorgeeft en oudere versies geen grens hebben.
     */
    static final class EntityGuard extends java.io.FilterReader {
        private static final String BAD = "<!ENTITY", COM = "<!--", DOC = "<!DOCTYPE";
        private final StringBuilder tail = new StringBuilder();
        private boolean inComment, inPi, inDoctype, done;
        private char quote;
        EntityGuard(java.io.Reader r) { super(r); }

        /* Tot het hoofdelement begint: opmerkingen, <?…?> en de DOCTYPE (met aanhalingstekens) apart volgen, zodat een
         * "<a" daarbinnen niet voor het hoofdelement doorgaat. Een DOCTYPE met eigen declaraties ([…]) lezen we nooit. */
        private void see(char ch) throws IOException {
            if (done) return;
            char prev = tail.length() > 0 ? tail.charAt(tail.length() - 1) : 0;
            tail.append(ch);
            if (tail.length() > 9) tail.delete(0, tail.length() - 9);
            String t = tail.toString();
            if (t.endsWith(BAD)) throw new IOException(Taal.T("Deze feed wordt niet gelezen (onveilige opbouw)"));
            if (inComment) { if (t.endsWith("-->")) inComment = false; return; }
            if (inPi) { if (prev == '?' && ch == '>') inPi = false; return; }
            if (inDoctype) {
                if (quote != 0) { if (ch == quote) quote = 0; }
                else if (ch == '"' || ch == '\'') quote = ch;
                else if (ch == '[') throw new IOException(Taal.T("Deze feed wordt niet gelezen (onveilige opbouw)"));
                else if (ch == '>') inDoctype = false;
                return;
            }
            // Na het begin opnieuw tellen: "<!-->" sluit de opmerking niet (de streepjes van het begin tellen niet mee)
            if (t.endsWith(COM)) { inComment = true; tail.setLength(0); return; }
            if (t.endsWith(DOC)) { inDoctype = true; return; }
            if (prev == '<' && ch == '?') { inPi = true; tail.setLength(0); return; }
            if (prev == '<' && Character.isLetter(ch)) done = true; // het hoofdelement begint: verder geen DTD meer
        }

        @Override public int read() throws IOException { int c = super.read(); if (c >= 0) see((char) c); return c; }

        @Override public int read(char[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (!done) for (int i = 0; i < n; i++) see(b[off + i]);
            return n;
        }

        @Override public long skip(long n) throws IOException {
            if (n <= 0) return 0;
            int r = read(new char[(int) Math.min(n, 8192)], 0, (int) Math.min(n, 8192));
            return Math.max(r, 0);
        }
    }

    /** Tekenset: BOM, dan encoding="…" in de xml-kop, dan de kop van de server, anders UTF-8. */
    static java.nio.charset.Charset charset(byte[] b, int n, String http) {
        if (n >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) return java.nio.charset.StandardCharsets.UTF_8;
        if (n >= 2 && (b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF) return java.nio.charset.StandardCharsets.UTF_16BE;
        if (n >= 2 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE) return java.nio.charset.StandardCharsets.UTF_16LE;
        String h = new String(b, 0, Math.min(n, 300), java.nio.charset.StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*<\\?xml[^>]*encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']").matcher(h);
        String name = m.find() ? m.group(1) : http;
        try { if (name != null && !name.trim().isEmpty()) return java.nio.charset.Charset.forName(name.trim()); } catch (Exception ignored) { }
        return java.nio.charset.StandardCharsets.UTF_8;
    }
}
