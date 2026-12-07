package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Servercontrole: pakketten lezen en maken, per app bijhouden, treffers, microfoon/camera en het vangnet. */
public class DnsWachtTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    /** Een DNS-vraag voor {@code naam} (type A) met nummer 0x1234. */
    static byte[] dns(String naam) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(0x12); o.write(0x34); o.write(0x01); o.write(0x00); o.write(0); o.write(1); for (int i = 0; i < 6; i++) o.write(0);
        for (String l : naam.split("\\.")) { o.write(l.length()); for (char c : l.toCharArray()) o.write(c); }
        o.write(0); o.write(0); o.write(1); o.write(0); o.write(1);
        return o.toByteArray();
    }

    /** IPv4/UDP van 10.111.222.1:40000 naar 10.111.222.2:53 met deze inhoud. */
    static byte[] pakket(byte[] d, int doelPoort) {
        byte[] p = new byte[28 + d.length];
        p[0] = 0x45; p[2] = (byte) (p.length >> 8); p[3] = (byte) p.length; p[8] = 64; p[9] = 17;
        p[12] = 10; p[13] = 111; p[14] = (byte) 222; p[15] = 1; p[16] = 10; p[17] = 111; p[18] = (byte) 222; p[19] = 2;
        p[20] = (byte) (40000 >> 8); p[21] = (byte) 40000; p[22] = (byte) (doelPoort >> 8); p[23] = (byte) doelPoort;
        int ul = 8 + d.length; p[24] = (byte) (ul >> 8); p[25] = (byte) ul;
        System.arraycopy(d, 0, p, 28, d.length);
        return p;
    }

    public static void main(String[] a) throws Exception {
        byte[] p = pakket(dns("Api.Voorbeeld.example"), 53);
        DnsWacht.Vraag v = DnsWacht.lees(p, p.length);
        check(v != null && "api.voorbeeld.example".equals(v.naam) && v.type == 1, "vraag gelezen: " + (v == null ? null : v.naam));
        check(v.bronPoort == 40000 && v.doelPoort == 53 && v.dnsVan == 28, "poorten en begin van de vraag");
        check(DnsWacht.lees(pakket(dns("a.example"), 443), 41) == null, "geen poort 53 = niet voor ons");
        byte[] kapot = pakket(dns("a.example"), 53); kapot[9] = 6;
        check(DnsWacht.lees(kapot, kapot.length) == null, "TCP telt niet");
        check(DnsWacht.lees(p, 20) == null, "te kort");
        byte[] stuk = pakket(dns("a.example"), 53); stuk[6] = 0x20;
        check(DnsWacht.lees(stuk, stuk.length) == null, "een stukje van een groter pakket telt niet");
        byte[] verwijzing = dns("a.example"); verwijzing[12] = (byte) 0xC0;
        byte[] pv = pakket(verwijzing, 53);
        DnsWacht.Vraag vv = DnsWacht.lees(pv, pv.length);
        check(vv != null && vv.naam == null, "een verwijzing in de vraag: geen naam, wel doorsturen");

        // Antwoord terug: bron en doel omgedraaid, controlegetal klopt
        byte[] antw = dns("api.voorbeeld.example"); antw[2] = (byte) 0x81; antw[3] = (byte) 0x80;
        byte[] uit = new byte[DnsWacht.MTU + 100];
        int n = DnsWacht.antwoord(v, antw, antw.length, uit);
        check(n == 28 + antw.length, "lengte van het antwoord");
        check(uit[12] == 10 && uit[15] == 2 && uit[19] == 1, "van de DNS naar de app");
        check(((uit[20] & 0xFF) << 8 | (uit[21] & 0xFF)) == 53 && ((uit[22] & 0xFF) << 8 | (uit[23] & 0xFF)) == 40000, "poorten omgedraaid");
        check(DnsWacht.controle(uit, 0, 20) == 0, "controlegetal van de kop klopt");
        // Te groot: alleen de vraag met TC
        byte[] groot = new byte[DnsWacht.MAX_ANTWOORD + 500];
        System.arraycopy(antw, 0, groot, 0, antw.length);
        n = DnsWacht.antwoord(v, groot, groot.length, uit);
        check(n > 0 && n < 100 && (uit[28 + 2] & 0x02) != 0, "te groot: afgekapt antwoord met TC (" + n + ")");
        byte[] fout = DnsWacht.mislukt(dns("a.example"), dns("a.example").length);
        check(fout != null && (fout[3] & 0x0F) == 2 && (fout[2] & 0x80) != 0 && fout[0] == 0x12 && fout[1] == 0x34, "SERVFAIL met het nummer van de vraag");

        check(DnsWacht.overslaan("4.3.2.1.in-addr.arpa") && DnsWacht.overslaan("printer.local") && DnsWacht.overslaan("localhost"), "omgekeerd en lokaal overslaan");

        // Per app bijhouden
        DnsWacht.Logboek l = new DnsWacht.Logboek();
        l.zie("com.voorbeeld.app", "api.voorbeeld.example", 1000);
        l.zie("com.voorbeeld.app", "api.voorbeeld.example", 2000);
        l.zie("com.voorbeeld.app", "x.arpa", 2000);
        l.zie("com.ander", "c2.spion-voorbeeld.example", 3000);
        l.zie("com.ander", "maker-voorbeeld.example", 3500);
        check(l.apps.size() == 2 && l.apps.get("com.voorbeeld.app").get("api.voorbeeld.example")[0] == 2, "geteld per app en naam");
        check(l.apps.get("com.voorbeeld.app").get("api.voorbeeld.example")[1] == 1000 && l.apps.get("com.voorbeeld.app").get("api.voorbeeld.example")[2] == 2000, "eerste en laatste keer");
        Map<String, String> servers = new HashMap<>(), websites = new HashMap<>();
        servers.put("spion-voorbeeld.example", "Spyware X");
        websites.put("maker-voorbeeld.example", "Stalker Y");
        JSONArray tr = l.treffers(servers, websites);
        check(tr.length() == 1 && "com.ander".equals(tr.getJSONObject(0).optString("pkg")) && "server".equals(tr.getJSONObject(0).optString("soort")) && "Spyware X".equals(tr.getJSONObject(0).optString("bron")), "treffer: een server gaat voor een website");
        check(tr.getJSONObject(0).getJSONArray("namen").length() == 2, "beide namen erbij");
        DnsWacht.Logboek t = DnsWacht.Logboek.uit(new JSONObject(l.json().toString()));
        check(t.apps.size() == 2 && t.aantalNamen() == 3, "bewaren en teruglezen");
        t.ruim(3000 + DnsWacht.BEWAAR_MS, DnsWacht.BEWAAR_MS);
        check(t.apps.size() == 1 && t.apps.containsKey("com.ander"), "ouder dan de bewaartijd weg");
        DnsWacht.Logboek vol = new DnsWacht.Logboek();
        for (int i = 0; i < DnsWacht.MAX_PER_APP + 50; i++) vol.zie("app", "n" + i + ".example", i);
        check(vol.apps.get("app").size() == DnsWacht.MAX_PER_APP && !vol.apps.get("app").containsKey("n0.example"), "vol: de oudste naam gaat weg");

        // Microfoon en camera
        DnsWacht.Gebruik g = new DnsWacht.Gebruik();
        long nu = 10 * DnsWacht.DAG;
        g.begin("mic", nu, false, false, "");
        g.begin("camera", nu + 5, true, false, "com.voorbeeld.app");
        g.eind("mic", nu + 60_000);
        check(g.lijst.get(0).optLong("tot") == nu + 60_000 && g.lijst.get(1).optLong("tot") == 0, "alleen de microfoon gestopt");
        g.sluitAlles(nu + 70_000);
        check(g.lijst.get(1).optBoolean("onzeker") && g.lijst.get(1).optLong("tot") == nu + 70_000, "na stoppen: wat liep eindigt (onzeker)");
        int[] tel = g.telling(nu + 80_000);
        check(tel[0] == 1 && tel[1] == 2, "één keer met het scherm uit, twee keer samen");
        DnsWacht.Gebruik h = DnsWacht.Gebruik.uit(new JSONObject(g.json().toString()));
        check(h.lijst.size() == 2, "bewaren en teruglezen");
        h.ruim(nu + DnsWacht.GEBRUIK_BEWAAR_MS + 100_000);
        check(h.lijst.isEmpty(), "na twee weken weg");

        // Vangnet
        check(!DnsWacht.vangnet(DnsWacht.MAX_FOUTEN, 0, 0, DnsWacht.VANGNET_MS - 1, true), "niet binnen de wachttijd");
        check(DnsWacht.vangnet(DnsWacht.MAX_FOUTEN, 0, 0, DnsWacht.VANGNET_MS, true), "na genoeg fouten en de wachttijd: uit");
        check(!DnsWacht.vangnet(DnsWacht.MAX_FOUTEN, 0, 0, DnsWacht.VANGNET_MS, false), "zonder netwerk nooit (dan werkt het toch niet)");
        check(!DnsWacht.vangnet(DnsWacht.MAX_FOUTEN - 1, 0, 0, 10 * DnsWacht.VANGNET_MS, true), "te weinig fouten achter elkaar");
        check(!DnsWacht.vangnet(DnsWacht.MAX_FOUTEN, 50_000, 0, 50_000 + DnsWacht.VANGNET_MS - 1, true), "kort geleden nog gelukt");

        check(DnsWacht.MAX_FOUTEN <= 5 && DnsWacht.VANGNET_MS <= 60_000 && DnsWacht.PROEF_MS <= 20_000, "het vangnet grijpt snel in");

        // TCP naar de DNS: meteen weigeren (RST), met een kloppend controlegetal
        byte[] syn = new byte[40];
        syn[0] = 0x45; syn[3] = 40; syn[8] = 64; syn[9] = 6;
        syn[12] = 10; syn[13] = 111; syn[14] = (byte) 222; syn[15] = 1; syn[16] = 10; syn[17] = 111; syn[18] = (byte) 222; syn[19] = 2;
        syn[20] = (byte) 0x9c; syn[21] = 0x40; syn[22] = 0; syn[23] = 53; syn[24] = 0; syn[25] = 0; syn[26] = 0x10; syn[27] = 0; // seq 4096
        syn[32] = 0x50; syn[33] = 0x02; // SYN
        byte[] rst = new byte[40];
        int rn = DnsWacht.tcpWeiger(syn, 40, rst);
        check(rn == 40 && (rst[33] & 0x04) != 0 && (rst[33] & 0x10) != 0, "SYN: RST+ACK terug");
        check(rst[12] == 10 && rst[15] == 2 && rst[19] == 1 && rst[21] == 53 && (rst[22] & 0xFF) == 0x9c, "adressen en poorten omgedraaid");
        check(((rst[28] & 0xFF) << 24 | (rst[29] & 0xFF) << 16 | (rst[30] & 0xFF) << 8 | (rst[31] & 0xFF)) == 4097, "ack = seq + 1");
        check(DnsWacht.controle(rst, 0, 20) == 0 && DnsWacht.tcpControle(rst, 20, 20) == 0, "controlegetallen van IP en TCP kloppen");
        byte[] r2 = rst.clone();
        check(DnsWacht.tcpWeiger(r2, 40, new byte[40]) == 0, "op een RST nooit antwoorden");
        byte[] ander = syn.clone(); ander[19] = 9;
        check(DnsWacht.tcpWeiger(ander, 40, new byte[40]) == 0, "TCP naar een ander adres: niet voor ons");
        check(DnsWacht.tcpWeiger(p, p.length, new byte[40]) == 0, "UDP: niet hier");
        byte[] pv2 = DnsWacht.proefVraag(0x5a17, DnsWacht.PROEF_NAAM);
        check(DnsWacht.vraagEinde(pv2, pv2.length) == pv2.length && DnsWacht.PROEF_NAAM.equals(DnsWacht.naam(pv2, 0, pv2.length, null)), "proefvraag is een geldige vraag");

        // Nooit "altijd betaald" (dan wachten updates en taken alleen-via-wifi op de hele telefoon)
        String bron = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/nl/rene/tools/DnsWachtTunnel.java")), "UTF-8");
        check(!bron.contains("setMetered(true)"), "de Servercontrole maakt het netwerk niet betaald");
        // Het lezen hangt niet aan een slot of de hoofddraad
        check(!bron.contains("logboek(s).zie(") && !bron.contains("getMainLooper"), "doorsturen wacht niet op het logboek of de hoofddraad");

        System.out.println(fails == 0 ? "DnsWachtTest: alles goed" : fails + " mislukt");
        if (fails > 0) System.exit(1);
    }
}
