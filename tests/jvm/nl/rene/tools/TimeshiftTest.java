package nl.rene.tools;

import com.sun.net.httpserver.HttpServer;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URL;

/** Timeshift: opnemen van een (test)stream in de ringbuffer en afspelen vanaf een gekozen plek, ook na het rondgaan. */
public class TimeshiftTest {
    static int failed = 0;
    static void check(String what, boolean ok) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) failed++; }

    static byte at(long i) { return (byte) (i * 31 + 7); }

    public static void main(String[] a) throws Exception {
        HttpServer hs = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        hs.createContext("/mp3", x -> {
            x.getResponseHeaders().add("Content-Type", "audio/mpeg");
            x.getResponseHeaders().add("icy-br", "128");
            x.sendResponseHeaders(200, 0);
            try (OutputStream o = x.getResponseBody()) {
                byte[] b = new byte[4000];
                for (long i = 0; i < 200_000; i += b.length) {
                    for (int k = 0; k < b.length; k++) b[k] = at(i + k);
                    o.write(b); o.flush();
                    Thread.sleep(2);
                }
            } catch (Exception ignored) { }
        });
        hs.createContext("/ogg", x -> { x.getResponseHeaders().add("Content-Type", "application/ogg"); x.sendResponseHeaders(200, 0); x.getResponseBody().write(new byte[100]); x.close(); });
        hs.start();
        String base = "http://127.0.0.1:" + hs.getAddress().getPort();

        java.io.File f = java.io.File.createTempFile("tsbuf", ".bin");
        Timeshift ts = new Timeshift(f, base + "/mp3", "test", 0, 64 * 1024);
        final boolean[] ok = {false};
        final Object w = new Object();
        ts.begin((good, why) -> { synchronized (w) { ok[0] = good; w.notifyAll(); } });
        synchronized (w) { w.wait(5000); }
        check("mp3-stream wordt geaccepteerd", ok[0]);
        check("bitrate uit icy-br", ts.rate() == 16000);
        // Wachten tot de hele stream binnen is: anders schuift het oudste punt tijdens het lezen nog op (wankel onder belasting)
        long until = System.currentTimeMillis() + 30_000;
        while (ts.live() < 200_000 && !ts.dead && System.currentTimeMillis() < until) Thread.sleep(20);
        long live = ts.live();
        long from = ts.oldest() + 1000;
        byte[] got = read(ts.url(from), 5000);
        boolean same = got.length == 5000;
        for (int i = 0; same && i < got.length; i++) if (got[i] != at(from + i)) same = false;
        check("afspelen vanaf een oude plek na rondgaan van de buffer klopt byte voor byte", same);
        long tooOld = 10;
        byte[] g2 = read(ts.url(tooOld), 100);
        check("te oude plek levert gewoon audio (vanaf het oudste dat er nog is)", g2.length == 100);
        check("buffer niet groter dan het maximum", f.length() <= 64 * 1024);
        check("oldest ligt binnen de buffer", ts.live() - ts.oldest() <= 64 * 1024);
        // Alleen de eigen speler: zonder het onraadbare deel van het adres geen audio (elke app kan 127.0.0.1 bereiken)
        String eigen = ts.url(from);
        String kaal = "http://127.0.0.1:" + new URL(eigen).getPort() + "/s?pos=" + from;
        check("zonder het eigen adres geen audio", status(kaal) == 404 && read(kaal, 100).length == 0);
        String ander = eigen.replaceFirst("/[0-9a-f]{32}\\?", "/" + "0123456789abcdef0123456789abcdef" + "?");
        check("met een verkeerd token geen audio", !ander.equals(eigen) && status(ander) == 404);
        check("het eigen adres heeft een token van 32 tekens", eigen.matches("http://127\\.0\\.0\\.1:\\d+/[0-9a-f]{32}\\?pos=\\d+&r=\\d+"));
        // Verbindingen die niets sturen houden de speler niet tegen
        java.util.List<java.net.Socket> stil = new java.util.ArrayList<>();
        for (int i = 0; i < Timeshift.MAX_WACHTEND + 4; i++) stil.add(new java.net.Socket("127.0.0.1", new URL(eigen).getPort()));
        long t0 = System.currentTimeMillis();
        byte[] g3 = read(ts.url(ts.oldest() + 2000), 100);
        check("de speler komt erdoor terwijl andere verbindingen niets sturen", g3.length == 100 && System.currentTimeMillis() - t0 < Timeshift.VRAAG_MS + 2000);
        for (java.net.Socket x : stil) x.close();
        check("vanSpeler: alleen precies het eigen pad", !ts.vanSpeler(null) && !ts.vanSpeler("GET") && !ts.vanSpeler("GET /s?pos=1 HTTP/1.1")
                && ts.vanSpeler("GET " + new URL(eigen).getFile() + " HTTP/1.1") && !ts.vanSpeler("GET " + new URL(eigen).getPath() + "x HTTP/1.1"));
        java.io.ByteArrayOutputStream clip = new java.io.ByteArrayOutputStream();
        long cTo = ts.live(), cFrom = cTo - 20_000;
        long cn = ts.copy(cFrom, cTo, clip);
        byte[] cb = clip.toByteArray();
        boolean clipOk = cn == 20_000 && cb.length == 20_000;
        for (int i = 0; clipOk && i < cb.length; i++) if (cb[i] != at(cFrom + i)) clipOk = false;
        check("fragment bewaren: laatste 20 kB byte voor byte", clipOk);
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        check("fragment van vóór de buffer begint bij het oudste", ts.copy(0, ts.live(), all) == ts.live() - ts.oldest());
        ts.close();
        check("na sluiten is het bestand weg", !f.exists());

        java.io.File f2 = java.io.File.createTempFile("tsbuf", ".bin");
        Timeshift t2 = new Timeshift(f2, base + "/ogg", "test", 0, 64 * 1024);
        final String[] res = {null};
        t2.begin((good, why) -> { synchronized (w) { res[0] = good + ":" + why; w.notifyAll(); } });
        synchronized (w) { w.wait(5000); }
        check("ogg wordt geweigerd (terugval op direct afspelen)", res[0] != null && res[0].startsWith("false"));
        hs.stop(0);
        System.out.println(failed == 0 ? "Alle timeshift-tests geslaagd" : failed + " test(s) mislukt");
        System.exit(failed == 0 ? 0 : 1);
    }

    static int status(String u) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new URL(u).openConnection();
        try { h.setReadTimeout(5000); return h.getResponseCode(); } finally { h.disconnect(); }
    }

    static byte[] read(String u, int n) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new URL(u).openConnection();
        h.setReadTimeout(5000);
        if (h.getResponseCode() != 200) { h.disconnect(); return new byte[0]; }
        try (InputStream in = h.getInputStream()) {
            byte[] b = new byte[n];
            int off = 0, r;
            while (off < n && (r = in.read(b, off, n - off)) > 0) off += r;
            return java.util.Arrays.copyOf(b, off);
        }
    }
}
