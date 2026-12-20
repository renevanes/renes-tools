package nl.rene.tools;

import nl.rene.kern.Logboek;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Servercontrole van de Beveiligingscheck (wens van Rene, 07-12-2026): een lokale VPN die alleen de opzoekvragen (DNS)
 * van apps ziet, zodat Tools per app bijhoudt welke servers hij opzoekt en dat kan vergelijken met lijsten van bekende
 * spyware. Er is geen server: de VPN bestaat alleen op de telefoon, het gewone verkeer gaat er buitenom, en de vragen gaan
 * via het gewone netwerk door naar de DNS van dat netwerk ({@code VpnBackend.Dns}).
 *
 * Deze klasse is het zuivere deel (getest in {@code DnsWachtTest}): pakketten lezen en maken, de lijst per app en het
 * overzicht van microfoon en camera, plus de instelling. Alles blijft op de telefoon ({@code beveiliging/dns.json} en
 * {@code gebruik.json}, niet in backups: {@code AppData.PATH_SKIP}).
 */
final class DnsWacht {
    private DnsWacht() { }

    /** Het "tunnel"-id van de Servercontrole in {@code VpnSvc} (geen echte tunnel). */
    static final String ID = "dnswacht";
    static final String PREFS = "dnswacht";
    /** Eigen adres van de VPN en het nep-adres van de DNS-server: alleen dat ene adres gaat door de VPN. */
    static final byte[] TUN_ADRES = {10, 111, (byte) 222, 1}, DNS_ADRES = {10, 111, (byte) 222, 2};
    /** Alleen DNS gaat door de VPN: een ruime MTU, zodat ook grote antwoorden (DNSSEC, veel adressen) in één pakket passen. */
    static final int MTU = 4096, MAX_ANTWOORD = MTU - 28;
    static final int MAX_APPS = 300, MAX_PER_APP = 400, MAX_GEBRUIK = 400;
    static final long DAG = 86_400_000L, BEWAAR_MS = 30 * DAG, GEBRUIK_BEWAAR_MS = 14 * DAG;

    // ---------------------------------------------------------------- instelling

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static boolean aan(Context c) { return prefs(c).getBoolean("aan", false); }

    /**
     * Na een herstart of een nieuwe versie van Tools: stond hij aan, dan weer aan. Niet als er al een VPN draait (van
     * Tools of van een andere app): Android zou de VPN van die andere app dan stil uitzetten. Lukt het niet, dan zegt het
     * scherm het. Staat hier (niet in DnsWachtTunnel), zodat Android 7-9 niets laadt wat daar niet bestaat.
     */
    static void naHerstart(Context c) {
        try {
            // Alleen als hij draaide toen de telefoon of Tools stopte ("draait" bleef staan): stond hij aan maar draaide hij
            // niet (bijv. een andere VPN-app nam het over zonder dat Android het meldde), dan niet vanzelf
            if (android.os.Build.VERSION.SDK_INT < 29 || !aan(c) || !prefs(c).getBoolean("draait", false) || VpnSvc.on() || andereVpn(c)) return;
            String r = Vpn.start(c, ID, "herstart");
            if (!r.isEmpty()) App.log(c, "VEILIG", "servercontrole: weer aanzetten lukt niet (" + (Vpn.NEED_CONSENT.equals(r) ? "toestemming" : Vpn.BACKGROUND.equals(r) ? "achtergrond" : "anders") + ")");
        } catch (Throwable t) { App.log(c, "VEILIG", "servercontrole: weer aanzetten mislukt (" + t.getClass().getSimpleName() + ")"); }
    }

    /** Draait er een VPN die niet van Tools is? (Bij twijfel ja: dan liever niet vanzelf aanzetten.) */
    static boolean andereVpn(Context c) {
        try {
            if (VpnSvc.on()) return false;
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
            return false;
        } catch (Throwable t) { return true; }
    }

    /** Aan of uit zetten (uit: met de reden in vaste woorden, zodat het scherm kan zeggen wie hem uitzette). */
    static void zet(Context c, boolean aan, String reden) {
        SharedPreferences.Editor e = prefs(c).edit().putBoolean("aan", aan);
        if (aan) e.remove("uitReden").remove("uitT");
        else e.putString("uitReden", reden == null ? "" : reden).putLong("uitT", System.currentTimeMillis());
        e.commit();
    }

    // ---------------------------------------------------------------- pakketten

    /** Een opzoekvraag die door de VPN binnenkwam (IPv4, UDP naar poort 53). */
    static final class Vraag {
        byte[] bron = new byte[4], doel = new byte[4];
        int bronPoort, doelPoort, dnsVan, dnsLen;
        String naam;
        int type;
    }

    private static int u16(byte[] b, int i) { return ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF); }
    private static void zet16(byte[] b, int i, int v) { b[i] = (byte) (v >> 8); b[i + 1] = (byte) v; }

    /** Leest een IPv4-pakket; alleen UDP naar poort 53 telt, anders null. De naam mag ontbreken (dan wordt hij toch doorgestuurd). */
    static Vraag lees(byte[] p, int len) {
        if (p == null || len < 28 || len > p.length || (p[0] >> 4 & 0xF) != 4) return null;
        int ihl = (p[0] & 0xF) * 4;
        if (ihl < 20 || len < ihl + 8 + 12 || (p[9] & 0xFF) != 17) return null;
        if ((u16(p, 6) & 0x3FFF) != 0) return null; // stukjes van een groter pakket: niet voor ons
        int tot = u16(p, 2);
        if (tot < ihl + 8 || tot > len) return null;
        Vraag v = new Vraag();
        System.arraycopy(p, 12, v.bron, 0, 4);
        System.arraycopy(p, 16, v.doel, 0, 4);
        v.bronPoort = u16(p, ihl);
        v.doelPoort = u16(p, ihl + 2);
        if (v.doelPoort != 53) return null;
        int udpLen = u16(p, ihl + 4);
        if (udpLen < 8 + 12 || ihl + udpLen > tot) return null;
        v.dnsVan = ihl + 8;
        v.dnsLen = udpLen - 8;
        if ((p[v.dnsVan + 2] & 0x80) != 0) return null; // een antwoord, geen vraag
        if (u16(p, v.dnsVan + 4) < 1) return null;
        int[] eind = new int[1];
        v.naam = naam(p, v.dnsVan, v.dnsLen, eind);
        if (v.naam != null && eind[0] + 4 <= v.dnsVan + v.dnsLen) v.type = u16(p, eind[0]);
        return v;
    }

    /**
     * De naam van de (eerste) vraag, in kleine letters zonder punt aan het eind; null als hij niet te lezen is.
     * {@code eind[0]} = waar de naam ophoudt (daarna type en klasse).
     */
    static String naam(byte[] d, int van, int len, int[] eind) {
        int i = van + 12, grens = van + len;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (i >= grens) return null;
            int l = d[i] & 0xFF;
            if (l == 0) { i++; break; }
            if ((l & 0xC0) != 0) return null; // een verwijzing hoort niet in een vraag
            if (i + 1 + l > grens || sb.length() + l + 1 > 253) return null;
            if (sb.length() > 0) sb.append('.');
            for (int k = 0; k < l; k++) {
                char c = (char) (d[i + 1 + k] & 0xFF);
                if (c < 0x21 || c > 0x7E) return null;
                sb.append(Character.toLowerCase(c));
            }
            i += 1 + l;
        }
        if (eind != null) eind[0] = i;
        return sb.toString();
    }

    /** Waar de vraag (naam, type, klasse) ophoudt, relatief aan het begin van het DNS-bericht; -1 als dat niet te lezen is. */
    static int vraagEinde(byte[] dns, int len) {
        int[] e = new int[1];
        if (naam(dns, 0, len, e) == null || e[0] + 4 > len) return -1;
        return e[0] + 4;
    }

    /**
     * Het antwoord als IPv4/UDP-pakket terug naar de app: bron en doel omgedraaid. Past het antwoord niet in één pakket,
     * dan alleen de kop en de vraag met "afgekapt" (TC): de app vraagt het dan anders. Geeft de lengte, of -1.
     */
    static int antwoord(Vraag v, byte[] dns, int len, byte[] uit) {
        if (dns == null || len < 12) return -1;
        byte[] d = dns;
        int n = len;
        if (n > MAX_ANTWOORD) {
            int q = vraagEinde(dns, len);
            if (q < 0) return -1;
            d = new byte[q];
            System.arraycopy(dns, 0, d, 0, q);
            d[2] |= 0x02; // TC
            zet16(d, 4, 1); zet16(d, 6, 0); zet16(d, 8, 0); zet16(d, 10, 0);
            n = q;
        }
        int tot = 20 + 8 + n;
        if (uit.length < tot) return -1;
        uit[0] = 0x45; uit[1] = 0; zet16(uit, 2, tot); zet16(uit, 4, 0); uit[6] = 0x40; uit[7] = 0; // niet in stukjes
        uit[8] = 64; uit[9] = 17; uit[10] = 0; uit[11] = 0;
        System.arraycopy(v.doel, 0, uit, 12, 4);
        System.arraycopy(v.bron, 0, uit, 16, 4);
        zet16(uit, 10, controle(uit, 0, 20));
        zet16(uit, 20, v.doelPoort); zet16(uit, 22, v.bronPoort); zet16(uit, 24, 8 + n); zet16(uit, 26, 0); // UDP zonder controlegetal mag bij IPv4
        System.arraycopy(d, 0, uit, 28, n);
        return tot;
    }

    /**
     * Een TCP-pakket naar het adres van de DNS (een app die na "afgekapt" via TCP vraagt, of een proef van Privé-DNS op
     * poort 853): meteen weigeren (RST), zodat de app niet tot zijn tijdslimiet wacht. Geeft de lengte, 0 als het geen
     * TCP-pakket voor ons is (of zelf een RST: daarop nooit antwoorden).
     */
    static int tcpWeiger(byte[] p, int len, byte[] uit) {
        if (p == null || len < 40 || len > p.length || (p[0] >> 4 & 0xF) != 4 || (p[9] & 0xFF) != 6) return 0;
        int ihl = (p[0] & 0xF) * 4;
        if (ihl < 20 || len < ihl + 20 || (u16(p, 6) & 0x3FFF) != 0) return 0;
        int tot = u16(p, 2);
        if (tot < ihl + 20 || tot > len) return 0;
        for (int i = 0; i < 4; i++) if (p[16 + i] != DNS_ADRES[i]) return 0;
        int flags = p[ihl + 13] & 0xFF;
        if ((flags & 0x04) != 0) return 0; // RST: nooit op antwoorden
        int doff = ((p[ihl + 12] & 0xFF) >> 4) * 4;
        if (doff < 20 || ihl + doff > tot) return 0;
        long seq = u32(p, ihl + 4), ack = u32(p, ihl + 8);
        long lengte = tot - ihl - doff + ((flags & 0x02) != 0 ? 1 : 0) + ((flags & 0x01) != 0 ? 1 : 0);
        if (uit == null || uit.length < 40) return 0;
        java.util.Arrays.fill(uit, 0, 40, (byte) 0);
        uit[0] = 0x45; zet16(uit, 2, 40); uit[6] = 0x40; uit[8] = 64; uit[9] = 6;
        System.arraycopy(p, 16, uit, 12, 4);
        System.arraycopy(p, 12, uit, 16, 4);
        zet16(uit, 10, controle(uit, 0, 20));
        zet16(uit, 20, u16(p, ihl + 2)); zet16(uit, 22, u16(p, ihl));
        boolean metAck = (flags & 0x10) != 0;
        zet32(uit, 24, metAck ? ack : 0);                 // RFC 793: op een ACK met zijn ack-nummer
        zet32(uit, 28, metAck ? 0 : (seq + lengte) & 0xFFFFFFFFL);
        uit[32] = 0x50; uit[33] = (byte) (metAck ? 0x04 : 0x14); // RST, of RST+ACK
        zet16(uit, 36, tcpControle(uit, 20, 20));
        return 40;
    }

    private static long u32(byte[] b, int i) { return ((long) u16(b, i) << 16) | u16(b, i + 2); }
    private static void zet32(byte[] b, int i, long v) { zet16(b, i, (int) (v >> 16) & 0xFFFF); zet16(b, i + 2, (int) v & 0xFFFF); }

    /** Controlegetal van een TCP-segment (met de pseudo-kop uit de IPv4-kop ervoor). */
    static int tcpControle(byte[] b, int van, int len) {
        long s = u16(b, 12) + u16(b, 14) + u16(b, 16) + u16(b, 18) + 6 + len;
        for (int i = van; i < van + len; i += 2) s += i + 1 < van + len ? u16(b, i) : (b[i] & 0xFF) << 8;
        while ((s >> 16) != 0) s = (s & 0xFFFF) + (s >> 16);
        return (int) (~s & 0xFFFF);
    }

    /** Een gewone opzoekvraag (type A) voor de proef bij het aanzetten. */
    static byte[] proefVraag(int nummer, String naam) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(nummer >> 8); o.write(nummer); o.write(0x01); o.write(0x00); o.write(0); o.write(1);
        for (int i = 0; i < 6; i++) o.write(0);
        for (String l : naam.split("\\.")) { o.write(l.length()); for (int i = 0; i < l.length(); i++) o.write(l.charAt(i)); }
        o.write(0); o.write(0); o.write(1); o.write(0); o.write(1);
        return o.toByteArray();
    }

    /** Controlegetal van de IPv4-kop. */
    static int controle(byte[] b, int van, int len) {
        long s = 0;
        for (int i = van; i < van + len; i += 2) s += u16(b, i);
        while ((s >> 16) != 0) s = (s & 0xFFFF) + (s >> 16);
        return (int) (~s & 0xFFFF);
    }

    /** "Lukt nu niet" (SERVFAIL) op een vraag, zodat de app niet blijft wachten; null als de vraag niet te lezen is. */
    static byte[] mislukt(byte[] vraag, int len) {
        int q = vraagEinde(vraag, len);
        if (q < 0) return null;
        byte[] d = new byte[q];
        System.arraycopy(vraag, 0, d, 0, q);
        d[2] = (byte) (0x80 | (vraag[2] & 0x79)); // antwoord, opcode en RD van de vraag
        d[3] = (byte) 0x82;                          // RA, SERVFAIL
        zet16(d, 4, 1); zet16(d, 6, 0); zet16(d, 8, 0); zet16(d, 10, 0);
        return d;
    }

    /** Namen die niets zeggen over waar een app heen gaat (omgekeerd opzoeken, lokaal). */
    static boolean overslaan(String naam) {
        return naam == null || naam.isEmpty() || naam.endsWith(".arpa") || naam.endsWith(".local") || naam.indexOf('.') < 0;
    }

    // ---------------------------------------------------------------- per app: welke servers

    /** Per app (pakketnaam) de opgezochte namen met {aantal, eerste keer, laatste keer}. */
    static final class Logboek {
        final Map<String, Map<String, long[]>> apps = new HashMap<>();
        boolean veranderd;

        synchronized void zie(String app, String naam, long nu) {
            if (app == null || app.isEmpty() || overslaan(naam)) return;
            Map<String, long[]> m = apps.get(app);
            if (m == null) {
                if (apps.size() >= MAX_APPS) weg(oudsteApp());
                m = new HashMap<>();
                apps.put(app, m);
            }
            long[] r = m.get(naam);
            if (r == null) {
                if (m.size() >= MAX_PER_APP) m.remove(oudste(m));
                m.put(naam, new long[]{1, nu, nu});
            } else { r[0]++; r[2] = nu; }
            veranderd = true;
        }

        private void weg(String app) { if (app != null) apps.remove(app); }

        private static String oudste(Map<String, long[]> m) {
            String o = null; long t = Long.MAX_VALUE;
            for (Map.Entry<String, long[]> e : m.entrySet()) if (e.getValue()[2] < t) { t = e.getValue()[2]; o = e.getKey(); }
            return o;
        }

        private String oudsteApp() {
            String o = null; long t = Long.MAX_VALUE;
            for (Map.Entry<String, Map<String, long[]>> a : apps.entrySet()) {
                long laatst = 0;
                for (long[] r : a.getValue().values()) laatst = Math.max(laatst, r[2]);
                if (laatst < t) { t = laatst; o = a.getKey(); }
            }
            return o;
        }

        /** Wat ouder is dan {@code bewaarMs}, weg. */
        synchronized void ruim(long nu, long bewaarMs) {
            for (Iterator<Map.Entry<String, Map<String, long[]>>> a = apps.entrySet().iterator(); a.hasNext(); ) {
                Map<String, long[]> m = a.next().getValue();
                for (Iterator<Map.Entry<String, long[]>> e = m.entrySet().iterator(); e.hasNext(); )
                    if (e.next().getValue()[2] < nu - bewaarMs) { e.remove(); veranderd = true; }
                if (m.isEmpty()) a.remove();
            }
        }

        synchronized void wis() { apps.clear(); veranderd = true; }

        synchronized int aantalNamen() { int n = 0; for (Map<String, long[]> m : apps.values()) n += m.size(); return n; }

        /** Een kopie (kort onder het slot), zodat bewaren het slot niet lang vasthoudt. */
        synchronized Logboek kopie() {
            Logboek k = new Logboek();
            for (Map.Entry<String, Map<String, long[]>> e : apps.entrySet()) {
                Map<String, long[]> m = new HashMap<>(e.getValue().size() * 2);
                for (Map.Entry<String, long[]> r : e.getValue().entrySet()) m.put(r.getKey(), r.getValue().clone());
                k.apps.put(e.getKey(), m);
            }
            return k;
        }

        synchronized JSONObject json() throws Exception {
            JSONObject a = new JSONObject();
            for (Map.Entry<String, Map<String, long[]>> e : apps.entrySet()) {
                JSONObject m = new JSONObject();
                for (Map.Entry<String, long[]> r : e.getValue().entrySet())
                    m.put(r.getKey(), new JSONArray().put(r.getValue()[0]).put(r.getValue()[1]).put(r.getValue()[2]));
                a.put(e.getKey(), m);
            }
            return new JSONObject().put("v", 1).put("apps", a);
        }

        static Logboek uit(JSONObject o) {
            Logboek l = new Logboek();
            JSONObject a = o == null || o.optInt("v") != 1 ? null : o.optJSONObject("apps");
            if (a == null) return l;
            for (Iterator<String> k = a.keys(); k.hasNext() && l.apps.size() < MAX_APPS; ) {
                String app = k.next();
                JSONObject m = a.optJSONObject(app);
                if (m == null || app.length() > 200) continue;
                Map<String, long[]> mm = new HashMap<>();
                for (Iterator<String> n = m.keys(); n.hasNext() && mm.size() < MAX_PER_APP; ) {
                    String naam = n.next();
                    JSONArray r = m.optJSONArray(naam);
                    if (r == null || r.length() < 3 || naam.length() > 253) continue;
                    mm.put(naam.toLowerCase(Locale.ROOT), new long[]{r.optLong(0), r.optLong(1), r.optLong(2)});
                }
                if (!mm.isEmpty()) l.apps.put(app, mm);
            }
            return l;
        }

        /**
         * Wat op een lijst staat: per app de namen met de bron en de soort ("server" = waar spyware gegevens heen stuurt,
         * "website" = de site van een maker van stalkerware). Zwaarste eerst.
         */
        synchronized JSONArray treffers(Map<String, String> servers, Map<String, String> websites) throws Exception {
            List<JSONObject> uit = new ArrayList<>();
            for (Map.Entry<String, Map<String, long[]>> a : apps.entrySet()) {
                List<String> geraakt = new ArrayList<>();
                String soort = "", bron = "";
                long laatst = 0;
                for (Map.Entry<String, long[]> r : a.getValue().entrySet()) {
                    String b = Spionlijst.treffer(servers, r.getKey()), s = "server";
                    if (b == null) { b = Spionlijst.treffer(websites, r.getKey()); s = "website"; }
                    if (b == null) continue;
                    geraakt.add(r.getKey());
                    if (soort.isEmpty() || "server".equals(s) && "website".equals(soort)) { soort = s; bron = b; }
                    laatst = Math.max(laatst, r.getValue()[2]);
                }
                if (geraakt.isEmpty()) continue;
                java.util.Collections.sort(geraakt); // vaste volgorde: "in orde" hangt ervan af
                JSONArray namen = new JSONArray();
                for (int i = 0; i < geraakt.size() && i < 10; i++) namen.put(geraakt.get(i));
                StringBuilder alle = new StringBuilder();
                for (String g : geraakt) alle.append(g).append(',');
                uit.add(new JSONObject().put("pkg", a.getKey()).put("soort", soort).put("bron", bron).put("namen", namen).put("aantal", geraakt.size())
                        .put("kenmerk", Beveiliging.sha256(alle.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 16)).put("laatst", laatst));
            }
            java.util.Collections.sort(uit, (x, y) -> {
                int s = Boolean.compare("website".equals(x.optString("soort")), "website".equals(y.optString("soort")));
                return s != 0 ? s : x.optString("pkg").compareTo(y.optString("pkg"));
            });
            return new JSONArray(uit);
        }
    }

    // ---------------------------------------------------------------- microfoon en camera

    /** Overzicht van wanneer de microfoon en camera in gebruik waren (alleen tonen, niet melden). */
    static final class Gebruik {
        final List<JSONObject> lijst = new ArrayList<>();
        boolean veranderd;

        /** Begint gebruik: {s, van, scherm (aan bij het begin), gesprek, app (in beeld, of "")}. Geeft de regel. */
        synchronized JSONObject begin(String soort, long nu, boolean schermAan, boolean gesprek, String app) throws Exception {
            JSONObject r = new JSONObject().put("s", soort).put("van", nu).put("tot", 0).put("scherm", schermAan).put("gesprek", gesprek).put("app", app == null ? "" : app);
            lijst.add(r);
            while (lijst.size() > MAX_GEBRUIK) lijst.remove(0);
            veranderd = true;
            return r;
        }

        /** Stopt het lopende gebruik van deze soort (het laatste zonder eind). */
        synchronized void eind(String soort, long nu) throws Exception {
            for (int i = lijst.size() - 1; i >= 0; i--) {
                JSONObject r = lijst.get(i);
                if (soort.equals(r.optString("s")) && r.optLong("tot") == 0) { r.put("tot", Math.max(nu, r.optLong("van"))); veranderd = true; return; }
            }
        }

        /** Na stoppen of opnieuw opstarten: wat nog liep, eindigt nu (we weten niet beter). */
        synchronized void sluitAlles(long nu) throws Exception {
            for (JSONObject r : lijst) if (r.optLong("tot") == 0) { r.put("tot", Math.max(nu, r.optLong("van"))).put("onzeker", true); veranderd = true; }
        }

        synchronized void ruim(long nu) {
            for (Iterator<JSONObject> i = lijst.iterator(); i.hasNext(); ) {
                JSONObject r = i.next();
                long eind = r.optLong("tot") == 0 ? nu : r.optLong("tot");
                if (eind < nu - GEBRUIK_BEWAAR_MS) { i.remove(); veranderd = true; }
            }
        }

        synchronized void wis() { lijst.clear(); veranderd = true; }

        synchronized JSONObject json() throws Exception {
            JSONArray a = new JSONArray();
            for (JSONObject r : lijst) a.put(r);
            return new JSONObject().put("v", 1).put("lijst", a);
        }

        static Gebruik uit(JSONObject o) {
            Gebruik g = new Gebruik();
            JSONArray a = o == null || o.optInt("v") != 1 ? null : o.optJSONArray("lijst");
            for (int i = 0; a != null && i < a.length() && g.lijst.size() < MAX_GEBRUIK; i++) {
                JSONObject r = a.optJSONObject(i);
                if (r != null && ("mic".equals(r.optString("s")) || "camera".equals(r.optString("s"))) && r.optLong("van") > 0) g.lijst.add(r);
            }
            return g;
        }

        /** Hoe vaak met het scherm uit, en hoe vaak in totaal (de laatste 7 dagen). */
        synchronized int[] telling(long nu) {
            int uit = 0, alles = 0;
            for (JSONObject r : lijst) {
                if (r.optLong("van") < nu - 7 * DAG) continue;
                alles++;
                if (!r.optBoolean("scherm", true) && !r.optBoolean("gesprek") && !r.optBoolean("tools")) uit++; // Tools' eigen opname telt niet
            }
            return new int[]{uit, alles};
        }
    }

    // ---------------------------------------------------------------- vangnet

    /**
     * Werkt het opzoeken nog? Na {@code MAX_FOUTEN} mislukte vragen achter elkaar, zonder één gelukte in de laatste
     * {@code VANGNET_MS}, terwijl er een netwerk met internet is (gevalideerd: niet in vliegtuigmodus of zonder bereik,
     * want dan werkt internet toch niet): dan zet Tools de Servercontrole uit (wens van Rene: als er iets
     * misgaat, moet internet gewoon weer werken).
     */
    static final int MAX_FOUTEN = 5;
    static final long VANGNET_MS = 60_000;
    /** Zo lang mag een vraag openstaan zonder antwoord (ook als de hoofddraad van Tools hapert): dan telt hij als mislukt. */
    static final long VRAAG_MS = 5_000;
    /** Proef bij het aanzetten: zonder één gelukte vraag binnen deze tijd (op een netwerk met internet) gaat hij weer uit. */
    static final long PROEF_MS = 15_000;
    /** De naam voor de proef: dezelfde die Android zelf opzoekt om te zien of er internet is. */
    static final String PROEF_NAAM = "connectivitycheck.gstatic.com";

    static boolean vangnet(int foutenAchterElkaar, long laatsteOk, long begonnen, long nu, boolean netwerk) {
        if (!netwerk || foutenAchterElkaar < MAX_FOUTEN) return false;
        long sinds = Math.max(laatsteOk, begonnen);
        return nu - sinds >= VANGNET_MS;
    }
}
