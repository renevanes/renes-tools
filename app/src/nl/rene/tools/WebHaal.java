package nl.rene.tools;

import nl.rene.kern.Taal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Een adres op internet ophalen (basis, gedeeld door Nieuws, Signalen, Podcasts, Radio, Beveiliging, …): alleen https naar
 * openbare sites ({@link NetAdres}), ook bij elke doorverwijzing, begrensd in grootte en met één eindtijd voor het geheel
 * (een wachter verbreekt de verbinding). Wat een toepassing extra nodig heeft (cookies, doorverwijzingen binnen een site,
 * alleen de kop van een pagina) geeft ze mee in {@link Opties}.
 */
final class WebHaal {
    private WebHaal() { }

    /** De naam waarmee Tools zich meldt als een toepassing niets anders kiest. */
    static final String UA = "Mozilla/5.0 (Linux; Android) Nieuwslezer/1.0";
    static final int MAX = 4 * 1024 * 1024, MAX_HOPS = 6;

    /** Een fout met een Nederlandse tekst voor Rene (de brug vertaalt hem). */
    static class Fout extends Exception { Fout(String nl) { super(nl); } }

    /** De site is niet klaar vóór de afgesproken tijd. */
    static final class TeTraag extends Fout { TeTraag() { super(Taal.T("De nieuwssite reageert te traag")); } }

    /** De site antwoordt met een andere code dan 200. */
    static final class HttpFout extends Fout {
        final int code;
        HttpFout(int code) { super(Taal.fill(Taal.T("De nieuwssite antwoordt met {code}"), "code", code)); this.code = code; }
    }

    static final class Antwoord {
        byte[] data = new byte[0];
        String url = "", charset;
    }

    /** De cookies die bij een adres horen, of null. */
    interface Koek { String voor(String url); }
    /** Na het antwoord van een adres waar cookies heen gingen ({@code ck}): wat de site terugstuurt verwerken. */
    interface Terug { void na(String url, int code, Map<String, List<String>> koppen, String ck); }
    /** Waar een doorverwijzing heen mag ({@code loc} vanaf {@code huidig}); een fout = niet. */
    interface Volgende { String naar(String adres, String huidig, String loc) throws Exception; }
    /** Het eindadres na de doorverwijzingen nakijken; een fout = niet gebruiken. */
    interface Eind { void controleer(String adres, String eind) throws Exception; }
    /** Is genoeg gelezen (bijvoorbeeld de kop van een pagina)? {@code z} = het laatste stuk met de staart van het vorige. */
    interface Klaar { boolean klaar(byte[] z, int n); }

    /** Hoe ophalen: zonder iets te zetten een gewone vraag van hooguit {@link #MAX} bytes als {@link #UA}. */
    static final class Opties {
        int max = MAX;
        /** Alleen het begin ({@code max} bytes, daarna stoppen) in plaats van een fout als het groter is. */
        boolean begin;
        String ua = UA, accept = "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, text/html;q=0.5, */*;q=0.2", taal;
        Koek koek;
        Terug terug;
        Volgende volgende;
        Eind eind;
        Klaar klaar;
    }

    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*\"?([A-Za-z0-9._:-]{1,40})");

    /** Verbreekt een verbinding die over zijn tijd gaat (ook als hij nog op het antwoord van de server wacht). */
    private static final ScheduledThreadPoolExecutor WACHTER = wachter();

    private static ScheduledThreadPoolExecutor wachter() {
        ScheduledThreadPoolExecutor w = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(App.veilig(r), "nieuws-wachter");
            t.setDaemon(true);
            return t;
        });
        w.setRemoveOnCancelPolicy(true);
        return w;
    }

    /** Hoeveel tijd er nog is tot {@code tot}; voorbij = de site is te traag. */
    static int rest(long tot) throws Fout {
        long r = tot - System.currentTimeMillis();
        if (r <= 0) throw new TeTraag();
        return (int) Math.max(1000, Math.min(r, 20_000));
    }

    /** Een adres ophalen: alleen https naar openbare sites, ook bij doorverwijzingen; hooguit MAX bytes, klaar vóór {@code tot}. */
    static Antwoord haal(String adres, long tot) throws Exception { return haal(adres, tot, new Opties()); }

    /** Standaard: een doorverwijzing mag naar elk https-adres op een openbare site. */
    static String volgende(String huidig, String loc) throws Exception {
        String u = new URL(new URL(huidig), loc.trim()).toString();
        if (!NetAdres.httpsOpenbaar(u)) throw new Fout(Taal.T("Alleen https-adressen"));
        return u;
    }

    static Antwoord haal(String adres, long tot, Opties o) throws Exception {
        String u = adres;
        int max = o.max;
        for (int hop = 0; hop < MAX_HOPS; hop++) {
            if (!NetAdres.httpsOpenbaar(u)) throw new Fout(Taal.T("Alleen https-adressen"));
            for (InetAddress ia : InetAddress.getAllByName(IDN.toASCII(new URL(u).getHost()))) if (NetAdres.intern(ia)) throw new Fout(Taal.T("Dit adres is niet van een site op internet"));
            HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
            AtomicBoolean teLaat = new AtomicBoolean();
            ScheduledFuture<?> wacht = WACHTER.schedule(() -> {
                teLaat.set(true);
                try { h.disconnect(); } catch (Throwable ignored) { }
            }, Math.max(1, tot - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            try {
                h.setInstanceFollowRedirects(false);
                h.setConnectTimeout(Math.min(15_000, rest(tot)));
                h.setReadTimeout(rest(tot));
                h.setUseCaches(false);
                h.setRequestProperty("User-Agent", o.ua);
                if (o.taal != null) h.setRequestProperty("Accept-Language", o.taal);
                h.setRequestProperty("Accept", o.accept);
                // de koek beslist per adres (ook na een doorverwijzing) of er cookies meegaan
                String ck = o.koek != null ? o.koek.voor(u) : null;
                if (ck != null && !ck.isEmpty()) h.setRequestProperty("Cookie", ck);
                int code = h.getResponseCode();
                if (o.terug != null && ck != null && !ck.isEmpty()) o.terug.na(u, code, h.getHeaderFields(), ck);
                if (code >= 300 && code < 400) {
                    String loc = h.getHeaderField("Location");
                    if (loc == null || loc.trim().isEmpty()) throw new HttpFout(code);
                    u = o.volgende != null ? o.volgende.naar(adres, u, loc) : volgende(u, loc);
                    continue;
                }
                if (code != 200) throw new HttpFout(code);
                if (o.eind != null) o.eind.controleer(adres, u);
                long lengte = h.getContentLengthLong();
                if (!o.begin && lengte > max) throw new Fout(Taal.T("Feed is te groot"));
                Antwoord a = new Antwoord();
                a.url = u;
                String ct = h.getContentType();
                Matcher m = CHARSET.matcher(ct == null ? "" : ct);
                if (m.find()) a.charset = m.group(1);
                ByteArrayOutputStream out = new ByteArrayOutputStream(lengte > 0 ? (int) Math.min(lengte, max) : 65536);
                try (InputStream in = new Begrensd(h.getInputStream(), max)) {
                    byte[] buf = new byte[16384], staart = new byte[0];
                    int n;
                    while ((!o.begin || out.size() < max) && (n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        rest(tot);
                        if (o.klaar != null) {
                            byte[] z = new byte[staart.length + n];
                            System.arraycopy(staart, 0, z, 0, staart.length);
                            System.arraycopy(buf, 0, z, staart.length, n);
                            if (o.klaar.klaar(z, z.length)) break;
                            staart = java.util.Arrays.copyOfRange(z, Math.max(0, z.length - 6), z.length); // een kenmerk over twee stukken
                        }
                    }
                }
                a.data = out.toByteArray();
                return a;
            } catch (IOException e) {
                if (teLaat.get() || System.currentTimeMillis() >= tot) throw new TeTraag();
                throw e;
            } finally { wacht.cancel(false); h.disconnect(); }
        }
        throw new Fout(Taal.T("Te veel doorverwijzingen"));
    }

    /** Bestandsnaam uit de Content-Disposition (filename* gaat voor). */
    static String naamUitDisposition(String cd) {
        if (cd == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)filename\\*\\s*=\\s*(?:UTF-8|ISO-8859-1)?'[^']*'([^;]+)").matcher(cd);
        if (m.find()) { try { return java.net.URLDecoder.decode(m.group(1).trim().replace("+", "%2B"), "UTF-8"); } catch (Exception ignored) { } }
        m = java.util.regex.Pattern.compile("(?i)filename\\s*=\\s*\"([^\"]*)\"").matcher(cd);
        if (m.find()) return m.group(1).trim();
        m = java.util.regex.Pattern.compile("(?i)filename\\s*=\\s*([^;]+)").matcher(cd);
        return m.find() ? m.group(1).trim() : "";
    }


    /** Een korte foutmelding (hooguit 200 tekens; geen verbinding als zodanig benoemd). */
    static String kort(Throwable e) {
        String m = e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException || e instanceof java.net.ConnectException
                ? "geen verbinding" : e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return m.length() > 200 ? m.substring(0, 200) + "…" : m;
    }
}
