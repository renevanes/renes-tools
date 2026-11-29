package nl.rene.tools;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;

/** Het echte adres van een aflevering vooraf opzoeken (PodcastUrl.follow): doorverwijzingen, grenzen en fouten. */
public class PodcastUrlTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String[] lastRange = {null};
        srv.createContext("/", x -> {
            String p = x.getRequestURI().getPath();
            lastRange[0] = x.getRequestHeaders().getFirst("Range");
            int port = srv.getAddress().getPort();
            if (p.equals("/teller")) { x.getResponseHeaders().add("Location", "/cdn/aflevering.mp3?x=1"); x.sendResponseHeaders(302, -1); }
            else if (p.equals("/abs")) { x.getResponseHeaders().add("Location", "http://127.0.0.1:" + port + "/teller"); x.sendResponseHeaders(301, -1); }
            else if (p.equals("/lus")) { x.getResponseHeaders().add("Location", "/lus"); x.sendResponseHeaders(302, -1); }
            else if (p.equals("/ftp")) { x.getResponseHeaders().add("Location", "ftp://127.0.0.1/x"); x.sendResponseHeaders(302, -1); }
            else if (p.equals("/geen")) { x.sendResponseHeaders(403, -1); }
            else if (p.equals("/traag")) { try { Thread.sleep(3000); } catch (InterruptedException ignored) { } x.sendResponseHeaders(200, -1); }
            else if (p.startsWith("/cdn/")) { byte[] b = new byte[100]; x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); }
            else x.sendResponseHeaders(404, -1);
            x.close();
        });
        srv.start();
        String base = "http://127.0.0.1:" + srv.getAddress().getPort();
        long far = System.currentTimeMillis() + 10_000;
        try {
            check((base + "/cdn/aflevering.mp3?x=1").equals(PodcastUrl.follow(base + "/teller", "Tools-test", far)), "relatieve doorverwijzing naar het bestand");
            check(lastRange[0] == null, "gewone GET zonder Range-kop (tellers zien een gewone luisterbeurt)");
            check((base + "/cdn/aflevering.mp3?x=1").equals(PodcastUrl.follow(base + "/abs", "Tools-test", far)), "twee stappen, ook een volledig adres");
            check(PodcastUrl.follow(base + "/lus", "Tools-test", far) == null, "eindeloze lus: niets (gewone adres)");
            check(PodcastUrl.follow(base + "/ftp", "Tools-test", far) == null, "alleen http(s)");
            check(PodcastUrl.follow(base + "/geen", "Tools-test", far) == null, "403: niets");
            check(PodcastUrl.follow("file:///etc/passwd", "Tools-test", far) == null, "geen bestanden");
            long t0 = System.currentTimeMillis();
            check(PodcastUrl.follow(base + "/traag", "Tools-test", t0 + 800) == null && System.currentTimeMillis() - t0 < 2500, "eindtijd: wacht niet op een trage server");
            // Bewaren over het herstarten heen: alleen wat gelukt is en geen vervaltijd heeft
            java.io.File bf = java.io.File.createTempFile("adres", ".json"); bf.delete();
            PodcastUrl.bewaarIn(bf, null); PodcastUrl.laad();
            long nu = System.currentTimeMillis();
            PodcastUrl.zet("https://a.test/1", "https://cdn.test/1.mp3", true, nu);
            PodcastUrl.zet("https://a.test/2", "https://cdn.test/2.mp3?Expires=1&Signature=2", true, nu);
            PodcastUrl.zet("https://a.test/3", "https://a.test/3", false, nu);
            check("https://cdn.test/1.mp3".equals(PodcastUrl.cached("https://a.test/1")) && PodcastUrl.cached("https://a.test/3") != null, "onthouden in het geheugen");
            String json = new String(java.nio.file.Files.readAllBytes(bf.toPath()), "UTF-8");
            org.json.JSONObject jo = new org.json.JSONObject(json);
            check(jo.length() == 1 && "https://cdn.test/1.mp3".equals(jo.getJSONArray("https://a.test/1").getString(0)), "in het bestand alleen het gelukte adres zonder vervaltijd");
            PodcastUrl.forget("https://a.test/1"); PodcastUrl.forget("https://a.test/2"); PodcastUrl.forget("https://a.test/3");
            check(new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(bf.toPath()), "UTF-8")).length() == 0, "vergeten haalt het ook uit het bestand");
            PodcastUrl.uitJson(json, nu + 1000);
            check("https://cdn.test/1.mp3".equals(PodcastUrl.cached("https://a.test/1")), "na het herstarten weer bekend");
            PodcastUrl.forget("https://a.test/1");
            PodcastUrl.uitJson(json, nu + PodcastUrl.KEEP_OK_MS + 1);
            PodcastUrl.uitJson("{\"file:///x\":[\"https://cdn.test/x.mp3\"," + (nu + 5000) + "],\"https://a.test/9\":[\"file:///etc/passwd\"," + (nu + 5000) + "],\"https://a.test/8\":[\"https://cdn.test/8.mp3\"," + (nu + 3 * PodcastUrl.KEEP_OK_MS) + "]}", nu);
            check(PodcastUrl.cached("https://a.test/1") == null && PodcastUrl.cached("https://a.test/9") == null && PodcastUrl.cached("https://a.test/8") == null && PodcastUrl.cached("file:///x") == null, "verlopen, geen http(s) of te ver vooruit: niet ingelezen");
            // Vol: niet alles weg, alleen wat het eerst verloopt
            for (int i = 0; i < PodcastUrl.MAX + 5; i++) PodcastUrl.zet("https://vol.test/" + i, "https://cdn.test/v" + i + ".mp3", true, nu + i);
            check(PodcastUrl.cached("https://vol.test/" + (PodcastUrl.MAX + 4)) != null && PodcastUrl.cached("https://vol.test/" + (PodcastUrl.MAX - 2)) != null && PodcastUrl.cached("https://vol.test/0") == null, "vol: de oudste eruit, de rest blijft");
            for (int i = 0; i < PodcastUrl.MAX + 5; i++) PodcastUrl.forget("https://vol.test/" + i);
            PodcastUrl.bewaarIn(null, null); bf.delete();
            check(PodcastUrl.signed("https://cdn.x/a.mp3?Expires=1&Signature=2") && PodcastUrl.signed("https://cdn.x/a.mp3?X-Amz-Date=1") && !PodcastUrl.signed("https://cdn.x/a.mp3") && !PodcastUrl.signed("https://cdn.x/token=a/b.mp3"), "ondertekende adressen herkend (alleen in de query)");
        } finally { srv.stop(0); }

        if (fails > 0) { System.out.println(fails + " fout(en)"); System.exit(1); }
        System.out.println("alles goed");
    }
}
