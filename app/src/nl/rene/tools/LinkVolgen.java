package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Veilig openen: waar een link echt heen gaat. Tools vraagt elke stap zelf op (alleen GET, zonder cookies, met een
 * algemene browsernaam zonder merk of model van de telefoon) en volgt doorverwijzingen van de server en van de pagina
 * (meta refresh, een korte pagina die alleen doorstuurt). Alleen naar openbare adressen (NetAdres.intern): nooit het toestel
 * of het thuisnetwerk. Begrensd in tijd, stappen en grootte; er wordt niets bewaard. De site ziet wel het IP-adres en
 * dat de link geopend is: dat staat op het scherm voordat Rene het kiest.
 */
final class LinkVolgen {
    private LinkVolgen() { }

    static final int MAX_STAPPEN = 10, MAX_LEZEN = 96 * 1024, KORTE_PAGINA = 6 * 1024;
    static final long MAX_MS = 25_000;
    static final String UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final ScheduledThreadPoolExecutor WACHTER = wachter();

    private static ScheduledThreadPoolExecutor wachter() {
        ScheduledThreadPoolExecutor w = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(App.veilig(r), "link-wachter");
            t.setDaemon(true);
            return t;
        });
        w.setRemoveOnCancelPolicy(true);
        return w;
    }

    private static final Pattern META = Pattern.compile("(?i)<meta\\b[^>]{0,600}>");
    private static final Pattern REFRESH = Pattern.compile("(?i)http-equiv\\s*=\\s*(?:[\"']\\s*)?refresh");
    private static final Pattern INHOUD = Pattern.compile("(?i)\\bcontent\\s*=\\s*(\"[^\"]{0,2000}\"|'[^']{0,2000}'|[^\\s>]{1,2000})");
    private static final Pattern REFRESH_URL = Pattern.compile("(?i)url\\s*=\\s*['\"]?([^'\"\\s>]{1,2000})");
    private static final Pattern SCRIPT = Pattern.compile("(?i)(?:window\\.|document\\.|top\\.|self\\.)?location(?:\\.href)?\\s*=\\s*[\"']([^\"'\\s]{1,2000})[\"']"
            + "|location\\.(?:replace|assign)\\(\\s*[\"']([^\"'\\s]{1,2000})[\"']");
    private static final Pattern TITEL = Pattern.compile("(?i)<title[^>]{0,200}>([^<]{0,400})");
    private static final Pattern ABSOLUUT = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.\\-]{0,30}:");
    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([a-z0-9._\\-]{1,40})");

    /** Waarom het stopte, in vaste woorden (de interface maakt er een zin van). */
    static final class Stop extends Exception {
        final String reden;
        Stop(String reden) { super(reden); this.reden = reden; }
    }

    /**
     * De weg van een link: {ok, stappen: [{url, code, soort: start/server/pagina/script}], eind, code, titel, type,
     * reden (als het eerder stopte: geen-web, intern, onbekend, tijd, certificaat, verbinding, rondje, teveel)}.
     */
    static JSONObject volg(String start) {
        JSONObject r = new JSONObject();
        JSONArray stappen = new JSONArray();
        long tot = System.currentTimeMillis() + MAX_MS;
        String u = start, soort = "start";
        Set<String> gezien = new HashSet<>();
        try {
            r.put("ok", true).put("stappen", stappen);
            for (int i = 0; i <= MAX_STAPPEN; i++) {
                LinkControle.Adres a = LinkControle.ontleed(u);
                JSONObject stap = new JSONObject().put("url", a.fout == null ? a.url() : kort(u)).put("soort", soort);
                stappen.put(stap);
                if (a.fout != null) throw new Stop("geen-web".equals(a.fout) ? "geen-web" : "ongeldig");
                u = a.url();
                if (!gezien.add(u)) throw new Stop("rondje");
                if (i == MAX_STAPPEN) throw new Stop("teveel");
                Stap s = stap(a, tot);
                stap.put("code", s.code);
                if (s.volgende == null) {
                    r.put("eind", u).put("code", s.code).put("titel", s.titel).put("type", s.type);
                    return r;
                }
                u = naar(u, s.volgende);
                soort = s.soort;
            }
        } catch (Stop s) {
            try { r.put("reden", s.reden); } catch (Exception ignored) { }
        } catch (Throwable e) {
            try { r.put("reden", "ongeldig"); } catch (Exception ignored) { }
        }
        return r;
    }

    /**
     * Het volgende adres zoals een browser het leest: tabs en regeleinden weg, \ als / vóór het zoekdeel, en "https:pad" bij
     * hetzelfde schema als een relatief adres. Een ander schema (intent:, market:, javascript:) blijft staan: de volgende
     * ronde stopt er netjes op.
     */
    static String naar(String basis, String doel) throws java.net.MalformedURLException {
        String d = doel.replaceAll("[\\t\\r\\n]", "").trim();
        int q = d.length();
        for (int i = 0; i < d.length(); i++) if (d.charAt(i) == '?' || d.charAt(i) == '#') { q = i; break; }
        Matcher m = ABSOLUUT.matcher(d);
        if (m.find()) {
            String schema = d.substring(0, m.end() - 1).toLowerCase(Locale.ROOT);
            if (!schema.equals("http") && !schema.equals("https")) return d;
            String rest = d.substring(m.end(), Math.max(m.end(), q)).replace('\\', '/') + d.substring(Math.max(m.end(), q));
            if (!rest.startsWith("//") && schema.equals(new URL(basis).getProtocol())) d = rest;
            else return schema + "://" + rest.replaceFirst("^/+", "");
        } else d = d.substring(0, q).replace('\\', '/') + d.substring(q);
        return new URL(new URL(basis), d).toString();
    }

    static final class Stap {
        int code;
        String volgende, soort, titel = "", type = "";
    }

    private static Stap stap(LinkControle.Adres a, long tot) throws Stop {
        String host = a.ipv6 ? a.ascii.substring(1, a.ascii.length() - 1) : a.ascii;
        try {
            InetAddress[] ips = InetAddress.getAllByName(host);
            if (ips.length == 0) throw new Stop("onbekend");
            for (InetAddress ia : ips) if (NetAdres.intern(ia)) throw new Stop("intern");
        } catch (UnknownHostException e) { throw new Stop("onbekend"); }
        rest(tot);
        HttpURLConnection h = null;
        AtomicBoolean teLaat = new AtomicBoolean();
        ScheduledFuture<?> wacht = null;
        try {
            h = (HttpURLConnection) new URL(a.url()).openConnection();
            final HttpURLConnection hh = h;
            wacht = WACHTER.schedule(() -> {
                teLaat.set(true);
                try { hh.disconnect(); } catch (Throwable ignored) { }
            }, Math.max(1, tot - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            h.setInstanceFollowRedirects(false);
            h.setUseCaches(false);
            h.setConnectTimeout(rest(tot));
            h.setReadTimeout(rest(tot));
            h.setRequestMethod("GET");
            h.setRequestProperty("User-Agent", UA);
            h.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            h.setRequestProperty("Accept-Language", "nl,en;q=0.8");
            Stap s = new Stap();
            s.code = h.getResponseCode();
            String ct = h.getContentType();
            s.type = ct == null ? "" : kort(ct.split(";")[0].trim().toLowerCase(Locale.ROOT));
            if (s.code >= 300 && s.code < 400) {
                String loc = h.getHeaderField("Location");
                if (loc != null && !loc.trim().isEmpty()) { s.volgende = loc.trim(); s.soort = "server"; }
                return s;
            }
            if (!s.type.contains("html")) return s;
            InputStream in = s.code >= 400 ? h.getErrorStream() : h.getInputStream();
            if (in == null) return s;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream i = in) {
                byte[] b = new byte[16384];
                int n;
                while (out.size() < MAX_LEZEN && (n = i.read(b, 0, Math.min(b.length, MAX_LEZEN - out.size()))) > 0) { out.write(b, 0, n); rest(tot); }
            }
            Charset cs = StandardCharsets.UTF_8;
            Matcher cm = CHARSET.matcher(ct == null ? "" : ct);
            if (cm.find()) { try { cs = Charset.forName(cm.group(1)); } catch (Exception ignored) { } }
            String html = new String(out.toByteArray(), cs);
            Matcher t = TITEL.matcher(html);
            if (t.find()) s.titel = kort(tekst(t.group(1)));
            if (s.code < 400) pagina(s, html, out.size() <= KORTE_PAGINA);
            return s;
        } catch (Stop e) {
            throw e;
        } catch (javax.net.ssl.SSLException e) {
            throw new Stop(teLaat.get() ? "tijd" : "certificaat");
        } catch (SocketTimeoutException e) {
            throw new Stop("tijd");
        } catch (UnknownHostException e) {
            throw new Stop("onbekend");
        } catch (IOException e) {
            throw new Stop(teLaat.get() || System.currentTimeMillis() >= tot ? "tijd" : certificaat(e) ? "certificaat" : "verbinding");
        } catch (Exception e) {
            throw new Stop("verbinding");
        } finally {
            if (wacht != null) wacht.cancel(false);
            if (h != null) h.disconnect();
        }
    }

    /** Stuurt de pagina zelf door? Meta refresh altijd; een script alleen bij een korte pagina die verder niets doet. */
    static void pagina(Stap s, String html, boolean kort) {
        Matcher m = META.matcher(html);
        while (m.find()) {
            String tag = m.group();
            if (!REFRESH.matcher(tag).find()) continue;
            Matcher c = INHOUD.matcher(tag);
            if (!c.find()) continue;
            String v = c.group(1);
            if (v.startsWith("\"") || v.startsWith("'")) v = v.substring(1, v.length() - 1);
            Matcher u = REFRESH_URL.matcher(v);
            if (u.find()) { s.volgende = entiteiten(u.group(1)); s.soort = "pagina"; return; }
        }
        if (!kort) return;
        Matcher j = SCRIPT.matcher(html);
        if (j.find()) {
            String v = j.group(1) != null ? j.group(1) : j.group(2);
            if (v != null && (v.startsWith("http") || v.startsWith("/"))) { s.volgende = v.replace("\\/", "/"); s.soort = "script"; }
        }
    }

    private static boolean certificaat(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof java.security.cert.CertificateException || t instanceof javax.net.ssl.SSLException) return true;
        return false;
    }

    private static int rest(long tot) throws Stop {
        long r = tot - System.currentTimeMillis();
        if (r <= 0) throw new Stop("tijd");
        return (int) Math.max(1000, Math.min(r, 10_000));
    }

    private static String entiteiten(String s) { return s.replace("&amp;", "&").replace("&#38;", "&").replace("&#x26;", "&"); }

    /** Een titel als gewone tekst: een paar entiteiten, witruimte samengevoegd. Tekst van buiten: de interface zet hem met textContent. */
    static String tekst(String s) {
        String t = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ");
        StringBuilder b = new StringBuilder(t.length());
        boolean wit = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c) || c < ' ') { if (!wit && b.length() > 0) b.append(' '); wit = true; }
            else { b.append(c); wit = false; }
        }
        return b.toString().trim();
    }

    private static String kort(String s) { return s.length() > 2000 ? s.substring(0, 2000) : s; }
}
