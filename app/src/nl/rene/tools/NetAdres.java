package nl.rene.tools;

import java.net.InetAddress;

/** Is een adres openbaar? Een gedeeld hulpje van de basis (Nieuws, Signalen, Pakketten, Veilig openen, WebHaal, …). */
final class NetAdres {
    private NetAdres() { }

    /** Het toestel zelf, het thuisnetwerk of een ander niet-openbaar adres (ook achter een naam als 127.0.0.1.nip.io). */
    static boolean intern(InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int o = b[0] & 0xff, o2 = b[1] & 0xff;
            // 0/8, 240/4 en hoger, 100.64/10 (provider-NAT), 198.18/15 (testnetwerken), 192.0.0/24 (IETF-protocollen)
            return o == 0 || o >= 240 || (o == 100 && (o2 & 0xc0) == 64) || (o == 198 && (o2 & 0xfe) == 18) || (o == 192 && o2 == 0 && b[2] == 0);
        }
        if (b.length != 16) return true;
        // Een IPv4-adres in IPv6: ::ffff:a.b.c.d en ::a.b.c.d (eerste 10 of 12 bytes nul), 64:ff9b::a.b.c.d (NAT64)
        boolean nul = true;
        for (int i = 0; i < 10 && nul; i++) nul = b[i] == 0;
        boolean v4 = nul && ((b[10] == (byte) 0xff && b[11] == (byte) 0xff) || (b[10] == 0 && b[11] == 0));
        boolean nat64 = b[0] == 0 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b;
        for (int i = 4; i < 12 && nat64; i++) nat64 = b[i] == 0;
        if (v4 || nat64) return intern4(java.util.Arrays.copyOfRange(b, 12, 16));
        // 64:ff9b:1::/48 (NAT64 voor eigen gebruik): niet openbaar
        if (b[0] == 0 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b && b[4] == 0 && b[5] == 1) return true;
        // ::ffff:0:a.b.c.d (SIIT), 100::/64 (weggooien), 2001::/32 (Teredo) en 2001:db8::/32 (voorbeelden): geen nieuwssites
        boolean acht = true; // de eerste 8 bytes na het begin (0 of 01 00) nul?
        for (int i = 1; i < 8 && acht; i++) acht = b[i] == 0;
        if (acht && b[0] == 0 && b[8] == (byte) 0xff && b[9] == (byte) 0xff && b[10] == 0 && b[11] == 0) return true;
        if (acht && b[0] == 0x01) return true;
        if (b[0] == 0x20 && b[1] == 0x01 && ((b[2] == 0 && b[3] == 0) || (b[2] == 0x0d && b[3] == (byte) 0xb8))) return true;
        // 2002::/16 (6to4): het IPv4-adres staat in byte 2 t/m 5
        if (b[0] == 0x20 && b[1] == 0x02) return intern4(java.util.Arrays.copyOfRange(b, 2, 6));
        return (b[0] & 0xfe) == 0xfc;
    }

    private static boolean intern4(byte[] v4) {
        try { return intern(InetAddress.getByAddress(v4)); } catch (Exception e) { return true; }
    }

    /** Een adres naar een gewone site op internet: geen eigen apparaat, thuisnetwerk of lokale naam. */
    static boolean openbaar(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty() || !h.contains(".") || h.startsWith("[") || h.contains(":")) return false;
        if (h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return false;
        java.util.regex.Matcher m = IPV4.matcher(h);
        if (!m.matches()) {
            // "127.1", "0x7f.0.0.1": het toestel leest dat als IP-adres; een echte naam eindigt nooit op cijfers
            String laatste = h.substring(h.lastIndexOf('.') + 1);
            return !laatste.matches("[0-9]+|0x[0-9a-f]*");
        }
        for (int i = 1; i <= 4; i++) { String o = m.group(i); if ((o.length() > 1 && o.charAt(0) == '0') || Integer.parseInt(o) > 255) return false; }
        int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
        return !(a == 0 || a == 10 || a == 127 || a >= 224 || (a == 169 && b == 254) || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && b == 168) || (a == 100 && b >= 64 && b <= 127));
    }
    private static final java.util.regex.Pattern IPV4 = java.util.regex.Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");

    /** Een https-adres naar een openbare site (zonder inloggegevens in het adres). */
    static boolean httpsOpenbaar(String u) {
        if (u == null || u.length() > 2000 || !u.regionMatches(true, 0, "https://", 0, 8)) return false;
        // een backslash vóór het pad: Chromium leest daar het einde van de naam, Java niet (dan nooit hetzelfde adres)
        int eind = 8;
        while (eind < u.length() && "/?#".indexOf(u.charAt(eind)) < 0) eind++;
        if (u.substring(8, eind).indexOf('\\') >= 0) return false;
        try { java.net.URL x = new java.net.URL(u); return openbaar(x.getHost()) && x.getUserInfo() == null; }
        catch (Exception e) { return false; }
    }

    /** De hostnaam van een adres, in kleine letters, zonder gebruikersnaam, poort of punt aan het eind ("" als er geen is).
     *  Een backslash sluit de naam af, zoals de WebView (Chromium) een http(s)-adres leest; de aanroepers geven http(s). */
    static String host(String url) {
        if (url == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^[a-z][a-z0-9+.-]*://(?:[^/@?#\\\\]*@)?([^/:?#\\\\]+)").matcher(url.trim());
        return m.find() ? m.group(1).toLowerCase(java.util.Locale.ROOT).replaceAll("\\.$", "") : "";
    }
}
