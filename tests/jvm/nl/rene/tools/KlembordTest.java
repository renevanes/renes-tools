package nl.rene.tools;

import org.json.JSONObject;

import java.util.List;

/** Klembord delen: de QR-code lezen, versleutelen zoals de pagina (WebCrypto), stukken en weer in elkaar zetten. */
public class KlembordTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    static String fout(String tekst) {
        try { Klembord.lees(tekst == null || tekst.contains("#") || tekst.isEmpty() || tekst.startsWith("http") ? tekst : Klembord.PAGINA + "#" + tekst); return ""; } catch (Klembord.Fout f) { return f.getMessage(); }
    }

    public static void main(String[] args) throws Exception {
        // Vaste waarden uit de pagina (WebCrypto in de browser): sleutel 0..31, nonce A0..AB
        String sleutel = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8";
        byte[] k = Klembord.b64(sleutel);
        check(k != null && k.length == 32 && k[31] == 31 && Klembord.b64(k).equals(sleutel), "base64url heen en terug");
        String pagina = "oKGio6SlpqeoqaqrnToKD3_6Lp0UBOnxPVi3uxKOdTLh2C0e6CwcpAvOHnKmVGvdxkZxB339ZqsrVqGNInA1PEDqOBaC92cyy1Dy1cbZ6QsQVXt0ZcDTOuirutWoZ8LD5_vtCJsQQzQ5Yx185TlP3TAc3DT4XBY";
        String plat = "{\"v\":1,\"van\":\"web\",\"soort\":\"tekst\",\"id\":\"abc\",\"tekst\":\"h\u00e9llo wereld \uD83D\uDD11\",\"gevoelig\":true}";
        check(plat.equals(Klembord.ontsleutel(k, pagina)), "ontsleutelt wat de pagina versleutelde");
        byte[] nonce = new byte[12];
        for (int i = 0; i < 12; i++) nonce[i] = (byte) (0xA0 + i);
        check(pagina.equals(Klembord.versleutel(k, nonce, plat)), "versleutelt precies zoals de pagina");
        check(Klembord.onderwerp(k).equals("SCcBTM8ghg_p3E7wjleT-vyo"), "onderwerp zoals de pagina");
        // Een ander teken in de tekst, een andere sleutel: niet te lezen
        char[] c = pagina.toCharArray(); c[40] = c[40] == 'A' ? 'B' : 'A';
        check(Klembord.ontsleutel(k, new String(c)) == null, "veranderd onderweg: geweigerd");
        byte[] k2 = k.clone(); k2[0] = 9;
        check(Klembord.ontsleutel(k2, pagina) == null, "andere sleutel: geweigerd");
        check(Klembord.ontsleutel(k, "kort") == null && Klembord.ontsleutel(k, "!!!") == null, "onzin: geweigerd");

        // De QR-code
        Klembord.Koppel n = Klembord.lees(Klembord.PAGINA + "#1n~" + sleutel);
        check("n".equals(n.modus) && n.dienst.equals("ntfy.sh") && n.sleutel.length == 32, "via de dienst");
        Klembord.Koppel e = Klembord.lees(Klembord.PAGINA + "#1n~" + sleutel + "~ntfy.voorbeeld.nl");
        check("ntfy.voorbeeld.nl".equals(e.dienst), "een andere ntfy-server uit de QR-code");
        check("push.thuis.nl:8443".equals(Klembord.lees(Klembord.PAGINA + "#1n~" + sleutel + "~push.thuis.nl:8443").dienst), "server met poort");
        check(fout("1n~" + sleutel + "~192.168.1.1").equals("ongeldig") && fout("1n~" + sleutel + "~x~y").equals("ongeldig")
                && fout("1n~" + sleutel + "~localhost").equals("ongeldig") && fout("1n~" + sleutel + "~Ntfy.SH").equals("ongeldig")
                && fout("1n~" + sleutel + "~evil.nl/pad").equals("ongeldig") && fout("1n~" + sleutel + "~a@b.nl").equals("ongeldig")
                && fout("1n~" + sleutel + "~x.nl:0").equals("ongeldig") && fout("1n~" + sleutel + "~x.nl:70000").equals("ongeldig")
                && fout("1n~" + sleutel + "~").equals("ongeldig") && fout("1n~" + sleutel + "~-x.nl").equals("ongeldig"), "rare server geweigerd");
        check(fout("https://evil.example/#1n~" + sleutel).equals("andere-pagina") && fout("http://renevanes.github.io/renes-tools/klembord/#1n~" + sleutel).equals("andere-pagina")
                && fout("https://renevanes.github.io/renes-tools/klembord/x#1n~" + sleutel).equals("andere-pagina")
                && fout("1n~" + sleutel).equals("") && fout("#1n~" + sleutel).equals("andere-pagina"), "alleen de eigen pagina");
        // De link van de pagina via de gewone camera (KlembordLinkActivity)
        check(KlembordLinkActivity.geldig(5_000, 1_000) && KlembordLinkActivity.geldig(1_000 + KlembordLinkActivity.GELDIG_MS, 1_000)
                && !KlembordLinkActivity.geldig(1_001 + KlembordLinkActivity.GELDIG_MS, 1_000) && !KlembordLinkActivity.geldig(5_000_000, 0)
                && !KlembordLinkActivity.geldig(500, 1_000), "de code geldt twee minuten");
        String P = Klembord.PAGINA;
        check((P + "#1n~" + sleutel).equals(Klembord.linkCode(P + "#1n~" + sleutel)), "link met code");
        check((P + "#1n~" + sleutel).equals(Klembord.linkCode(P.substring(0, P.length() - 1) + "#1n~" + sleutel)), "zonder / aan het eind");
        check((P + "#1d~" + sleutel + "~a+b/c~x").equals(Klembord.linkCode(P + "index.html?x=1#1d~" + sleutel + "~a+b/c~x")), "index.html en een vraag");
        check((P + "#1n~" + sleutel + "~ntfy.voorbeeld.nl").equals(Klembord.linkCode(P + "#1n%7E" + sleutel + "%7entfy.voorbeeld.nl")), "~ als %7E, met een server");
        check("".equals(Klembord.linkCode(P)) && "".equals(Klembord.linkCode(P + "#")) && "".equals(Klembord.linkCode(P + "#iets")), "de pagina zonder code: alleen het scherm");
        check(Klembord.linkCode("https://renevanes.github.io/renes-tools/klembordx/#1n~" + sleutel) == null
                && Klembord.linkCode("https://evil.example/renes-tools/klembord/#1n~" + sleutel) == null
                && Klembord.linkCode("http://renevanes.github.io/renes-tools/klembord/#1n~" + sleutel) == null
                && Klembord.linkCode("https://renevanes.github.io/renes-tools/klembord/x/#1n~" + sleutel) == null
                && Klembord.linkCode(null) == null, "een ander adres: niet");
        check(Klembord.controle(k).matches("\\d{4}") && !Klembord.controle(k).equals(Klembord.controle(k2)), "controlecode: vier cijfers per sleutel");
        check(Klembord.controle(k).equals("2823"), "controlecode zoals de pagina");
        check("id1".equals(Klembord.stukId("rk1.id1.0.1.AAAA")) && Klembord.stukId("x") == null && Klembord.stukId("rk1.") == null, "id uit een stuk");
        check(fout("1n~kort").equals("ongeldig") && fout("1n~").equals("ongeldig"), "sleutel te kort");
        check(fout("https://example.com/").equals("geen-code") && fout("").equals("geen-code") && fout(null).equals("geen-code"), "andere QR-code");
        check(fout("2n~" + sleutel).equals("versie") && fout("1x~" + sleutel).equals("geen-code"), "nieuwere versie");
        String fp = Klembord.b64(new byte[32]);
        Klembord.Koppel d = Klembord.lees(Klembord.PAGINA + "#1d~" + sleutel + "~abcd~0123456789abcdefABCDEF~" + fp + "~h,9f0e1d2c-1111-2222-3333-444455556666.local,51234~s,203.0.113.7,40000~h,fe80::1,5000");
        check("d".equals(d.modus) && d.aanbod.getString("ufrag").equals("abcd") && d.aanbod.getJSONArray("kandidaten").length() == 3
                && d.aanbod.getJSONArray("kandidaten").getJSONObject(1).getInt("p") == 40000, "rechtstreeks: het aanbod");
        String basis = "1d~" + sleutel + "~abcd~0123456789abcdefABCDEF~" + fp;
        check(fout(basis).equals("ongeldig"), "zonder kandidaat geweigerd");
        check(fout(basis + "~x,1.2.3.4,5").equals("ongeldig") && fout(basis + "~h,<script>,5").equals("ongeldig")
                && fout(basis + "~h,1.2.3.4,70000").equals("ongeldig") && fout(basis + "~h,1.2.3.4").equals("ongeldig"), "rare kandidaat geweigerd");
        check(!fout("1d~" + sleutel + "~ab\nc~0123456789abcdefABCDEF~" + fp + "~h,1.2.3.4,5").isEmpty(), "ice-tekens met een regeleinde geweigerd");
        StringBuilder veel = new StringBuilder(basis);
        for (int i = 0; i < 9; i++) veel.append("~h,1.2.3.").append(i).append(",5");
        check(fout(veel.toString()).equals("ongeldig"), "te veel kandidaten");

        // Stukken en weer in elkaar
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < Klembord.MAX_TEKST; i++) lang.append((char) ('a' + i % 26));
        String data = Klembord.versleutel(k, new JSONObject().put("tekst", lang.toString()).toString());
        List<String> st = Klembord.stukken("id1", data);
        check(st.size() > 1 && st.size() <= Klembord.MAX_STUKKEN, "lange tekst in stukken");
        for (String s : st) check(s.length() <= Klembord.STUK + 30, "stuk past bij de dienst");
        Klembord.Samensteller sam = new Klembord.Samensteller();
        String heel = null;
        for (int i = st.size() - 1; i >= 0; i--) { String r = sam.erbij(st.get(i), 1000); if (r != null) heel = r; }
        check(data.equals(heel), "in elkaar gezet, ook in een andere volgorde");
        check(sam.erbij(st.get(0), 1000) == null, "hetzelfde bericht niet twee keer");
        check(new JSONObject(Klembord.ontsleutel(k, heel)).getString("tekst").length() == Klembord.MAX_TEKST, "de hele tekst terug");
        // Half binnen en te oud: weg
        List<String> st2 = Klembord.stukken("id2", data);
        check(sam.erbij(st2.get(0), 0) == null, "eerste stuk");
        for (int i = 1; i < st2.size(); i++) check(sam.erbij(st2.get(i), Klembord.OPEN_MS + 10) == null, "te laat: telt niet");
        for (String slecht : new String[]{null, "", "rk2.a.0.1.AA", "rk1.a.1.1.AA", "rk1.a.0.0.AA", "rk1.a.0.99.AA", "rk1.a b.0.1.AA", "rk1.a.0.1.A A", "rk1.a.0.1"})
            check(sam.erbij(slecht, 0) == null, "geweigerd: " + slecht);
        // Een bericht van vóór de sessie (dezelfde sleutel opnieuw gescand) telt niet; een klok die iets afwijkt wel
        long begin = 1_800_000_000_000L;
        check(!Klembord.teOud(begin + 1000, begin), "bericht na het begin telt");
        check(!Klembord.teOud(begin - 14 * 60_000L, begin), "klok 14 minuten achter: telt nog");
        check(Klembord.teOud(begin - 16 * 60_000L, begin), "bericht van 16 minuten vóór de sessie: telt niet");
        check(Klembord.teOud(begin - 24 * 3_600_000L, begin), "bericht van gisteren: telt niet");
        check(Klembord.teOud(0, begin), "bericht zonder tijd: telt niet");
        System.out.println("KlembordTest: alles goed");
    }
}
