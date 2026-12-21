package nl.rene.tools;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * De terugkeer van de browser na het koppelen (Spotify, Google Drive; InlogTerug): alleen /callback met de juiste state telt,
 * en verbindingen die niets of heel traag sturen houden het wachten niet op.
 */
public class InlogTerugTest {
    static int failed = 0;
    static void check(String what, boolean ok) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) failed++; }

    public static void main(String[] a) throws Exception {
        // 1. Een trage verbinding (één byte per seconde), daarna de echte browser: de code komt toch op tijd binnen
        try (ServerSocket ss = server()) {
            int poort = ss.getLocalPort();
            Thread traag = new Thread(() -> {
                try (Socket s = new Socket("127.0.0.1", poort)) {
                    OutputStream o = s.getOutputStream();
                    for (int i = 0; i < 60; i++) { o.write('G'); o.flush(); Thread.sleep(1000); }
                } catch (Exception ignored) { }
            });
            traag.setDaemon(true);
            traag.start();
            Thread.sleep(200);
            Thread echt = new Thread(() -> {
                try { Thread.sleep(300); vraag(poort, "/callback?code=abc%2B1&state=st8"); } catch (Exception ignored) { }
            });
            echt.setDaemon(true);
            echt.start();
            long t0 = System.currentTimeMillis();
            Object[] got = InlogTerug.wacht(ss, "st8", t0 + 30_000, "Spotify");
            long duur = System.currentTimeMillis() - t0;
            check("code komt binnen ondanks een trage verbinding", "abc+1".equals(got[0]));
            check("een trage verbinding houdt hooguit één termijn op (" + duur + " ms)", duur < InlogTerug.PER_VERBINDING_MS + 3000);
            ((Socket) got[1]).close();
        }

        // 2. Verkeerde state of ander pad: verder wachten, daarna de juiste
        try (ServerSocket ss = server()) {
            int poort = ss.getLocalPort();
            final String[] antw = new String[2];
            Thread t = new Thread(() -> {
                try {
                    antw[0] = vraag(poort, "/callback?code=x&state=fout");
                    antw[1] = vraag(poort, "/favicon.ico");
                    vraag(poort, "/callback?state=goed&code=juist");
                } catch (Exception ignored) { }
            });
            t.setDaemon(true);
            t.start();
            Object[] got = InlogTerug.wacht(ss, "goed", System.currentTimeMillis() + 20_000, "Spotify");
            check("verkeerde state telt niet", antw[0] != null && antw[0].startsWith("HTTP/1.1 400"));
            check("ander pad telt niet", antw[1] != null && antw[1].startsWith("HTTP/1.1 404"));
            check("daarna de juiste code", "juist".equals(got[0]));
            ((Socket) got[1]).close();
        }

        // 3. Het geheel stopt op tijd, ook als er steeds iets binnenkomt
        try (ServerSocket ss = server()) {
            int poort = ss.getLocalPort();
            Thread t = new Thread(() -> {
                for (int i = 0; i < 40; i++) {
                    try (Socket s = new Socket("127.0.0.1", poort)) { s.getOutputStream().write('G'); Thread.sleep(400); } catch (Exception ignored) { }
                }
            });
            t.setDaemon(true);
            t.start();
            long t0 = System.currentTimeMillis();
            boolean stop = false;
            try { InlogTerug.wacht(ss, "s", t0 + 2000, "Spotify"); } catch (java.net.SocketTimeoutException e) { stop = true; }
            long duur = System.currentTimeMillis() - t0;
            check("stopt na de eindtijd (" + duur + " ms)", stop && duur < 5000);
        }

        // 4. Geweigerd door de gebruiker: een duidelijke fout
        try (ServerSocket ss = server()) {
            int poort = ss.getLocalPort();
            Thread t = new Thread(() -> { try { vraag(poort, "/callback?error=access_denied&state=s1"); } catch (Exception ignored) { } });
            t.setDaemon(true);
            t.start();
            String fout = null;
            try { InlogTerug.wacht(ss, "s1", System.currentTimeMillis() + 10_000, "Spotify"); } catch (Exception e) { fout = e.getMessage(); }
            check("geweigerd geeft een melding", "Je hebt het koppelen geweigerd".equals(fout));
        }

        System.out.println(failed == 0 ? "Alle tests voor de terugkeer na het koppelen geslaagd" : failed + " test(s) mislukt");
        System.exit(failed == 0 ? 0 : 1);
    }

    static ServerSocket server() throws Exception {
        ServerSocket ss = new ServerSocket();
        ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 4);
        return ss;
    }

    /** Een GET zoals de browser; geeft de eerste regel van het antwoord (of null). */
    static String vraag(int poort, String pad) throws Exception {
        try (Socket s = new Socket("127.0.0.1", poort)) {
            s.setSoTimeout(10_000);
            s.getOutputStream().write(("GET " + pad + " HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            InputStream in = s.getInputStream();
            StringBuilder b = new StringBuilder();
            int c;
            while ((c = in.read()) >= 0 && c != '\r' && b.length() < 200) b.append((char) c);
            return b.length() == 0 ? null : b.toString();
        }
    }
}
