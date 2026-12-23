package nl.rene.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Herstelcodes en het herstelbestand van de authenticator. tests/herstel/voorbeeld.json (verzonnen gegevens) wordt hier én
 * in een echte browser geopend (tests/ui/herstelbestand.test.js): zo lezen Java en de pagina bewezen hetzelfde formaat.
 * Opnieuw maken na een bewuste wijziging: java -Dmaken=1 … WachtwoordHerstelTest.
 */
public class WachtwoordHerstelTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    static WachtwoordKluis.Item item(String titel, String gebruiker, String totp, String codes) {
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = titel; i.gebruiker = gebruiker; i.totp = totp; i.codes = codes;
        return i;
    }

    /** Een vreemd herstelbestand opzij: een vrije naam; en nooit meer lezen dan een herstelbestand groot kan zijn. */
    static void bestand() throws Exception {
        HashSet<String> bezet = new HashSet<>();
        for (int n = 1; n <= 3; n++) {
            String naam = WachtwoordHerstelMap.oudeNaam(bezet, "2026-12-23");
            check(naam.equals("herstelbestand ouder 2026-12-23" + (n == 1 ? "" : " (" + n + ")") + ".html") && bezet.add(naam), naam);
        }
        check(WachtwoordHerstelMap.leesMax(new java.io.ByteArrayInputStream(new byte[70_000])).length == 70_000, "lezen");
        boolean fout = false;
        try { WachtwoordHerstelMap.leesMax(new java.io.ByteArrayInputStream(new byte[WachtwoordHerstel.MAX_BESTAND + 1])); }
        catch (java.io.IOException e) { fout = true; }
        check(fout, "te groot");
    }

    static WachtwoordKluis kluis() {
        WachtwoordKluis k = new WachtwoordKluis();
        String s20 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", s32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA";
        String s64 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA";
        WachtwoordKluis.Item a = item("Voorbeeldwinkel", "iemand+winkel@voorbeeld.test", s20, "aaaa-1111\n✓ bbbb-2222");
        a.wachtwoord = "nietindebestand"; a.notitie = "ook niet mee"; a.websites.add("https://voorbeeld.test/inloggen");
        k.bewaar(a, 1000);
        k.bewaar(item("Écht: \"thee\" & <b>koffie</b> </script>", "", "otpauth://totp/?secret=" + s32 + "&digits=8&period=30&algorithm=SHA256", ""), 1000);
        k.bewaar(item("Zeldzaam 512", "x", "otpauth://totp/?secret=" + s64 + "&digits=8&period=30&algorithm=SHA512", ""), 1000);
        k.bewaar(item("Alleen codes", "y", "", "cccc-3333"), 1000);
        k.bewaar(item("Andere soort", "z", "steam://ABCDEFGH", ""), 1000);
        WachtwoordKluis.Item geen = item("Zonder 2FA", "q", "", "");
        geen.wachtwoord = "geheim";
        k.bewaar(geen, 1000);
        return k;
    }

    public static void main(String[] arg) throws Exception {
        bestand();
        SecureRandom r = new SecureRandom();
        // De codes: goed te typen, met een controleteken
        List<String> codes = WachtwoordHerstel.nieuweCodes(5, r);
        check(new HashSet<>(codes).size() == 5, "vijf verschillende");
        for (String c : codes) {
            check(c.matches("([0-9A-HJKMNP-TV-Z]{4}-){5}[0-9A-HJKMNP-TV-Z]{4}"), "vorm " + c.length());
            check(WachtwoordHerstel.goed(c) && WachtwoordHerstel.goed(c.toLowerCase().replace("-", " ").replace('0', 'o').replace('1', 'l')), "overtypen");
        }
        int gemist = 0;
        for (int n = 0; n < 3200; n++) {
            char[] t = WachtwoordHerstel.nieuweCodes(1, r).get(0).toCharArray();
            t[0] = t[0] == 'A' ? 'B' : 'A';
            if (WachtwoordHerstel.goed(new String(t))) gemist++;
        }
        check(gemist < 200, "een tikfout valt bijna altijd op: " + gemist);
        check(!WachtwoordHerstel.goed("") && !WachtwoordHerstel.goed(null) && !WachtwoordHerstel.goed(codes.get(0) + "A"), "lengte");

        // De staat in de kluis: nooit de codes zelf, elke code opent
        JSONObject staat = WachtwoordHerstel.staat(codes, 5000, r);
        check(WachtwoordHerstel.goedeStaat(staat) && WachtwoordHerstel.aantal(staat) == 5, "staat");
        for (String c : codes) check(!staat.toString().contains(c) && !staat.toString().contains(WachtwoordHerstel.net(c)), "geen code in de staat");
        for (int i = 0; i < 5; i++) check(WachtwoordHerstel.welke(staat, codes.get(i)) == i, "code " + i);
        check(WachtwoordHerstel.welke(staat, WachtwoordHerstel.nieuweCodes(1, r).get(0)) == -1, "andere code");
        check(!WachtwoordHerstel.goedeStaat(null) && !WachtwoordHerstel.goedeStaat(new JSONObject()) && !WachtwoordHerstel.goedeStaat(new JSONObject(staat.toString()).put("iter", 2_000_000_000)), "slechte staat");

        // Bewaren in de kluis, en de kopie voor een import houdt hem
        WachtwoordKluis k = kluis();
        k.herstel = staat;
        WachtwoordKluis l = WachtwoordKluis.lees(k.json());
        check(WachtwoordHerstel.welke(l.herstel, codes.get(2)) == 2 && l.kopieVoorImport().herstel == l.herstel, "in de kluis");
        check(l.zoek(k.items.get(0).id).codes.equals("aaaa-1111\n✓ bbbb-2222"), "codes van de website");
        check(WachtwoordKluis.lees(new JSONObject(k.json()).put("herstel", new JSONObject()).toString()).herstel == null, "onzin telt als geen codes");

        // De inhoud: alleen items met 2FA of herstelcodes, zonder wachtwoorden en notities
        JSONArray in = WachtwoordHerstel.inhoud(k);
        check(in.length() == 5, "vijf items");
        for (String s : new String[]{"nietindebestand", "ook niet mee", "geheim", "Zonder 2FA"}) check(!in.toString().contains(s), "niet erin: " + s);
        String v = WachtwoordHerstel.vinger(staat, in);
        check(v.equals(WachtwoordHerstel.vinger(l.herstel, WachtwoordHerstel.inhoud(l))), "zelfde inhoud, zelfde vinger");
        check(!v.equals(WachtwoordHerstel.vinger(WachtwoordHerstel.staat(codes, 5000, r), in)), "nieuwe codes, andere vinger");
        k.zoek(k.items.get(0).id).wachtwoord = "ander";
        check(v.equals(WachtwoordHerstel.vinger(staat, WachtwoordHerstel.inhoud(k))), "een wachtwoord verandert het bestand niet");
        k.codeGebruikt(k.items.get(0).id, 0, true);
        check(!v.equals(WachtwoordHerstel.vinger(staat, WachtwoordHerstel.inhoud(k))), "een gebruikte code wel");
        k = WachtwoordKluis.lees(l.json());

        // De pagina: heen en terug
        String sjabloon = new String(Files.readAllBytes(new File("web/herstelbestand.html").toPath()), StandardCharsets.UTF_8);
        String qr = new String(Files.readAllBytes(new File("web/vendor/qrcode.js").toPath()), StandardCharsets.UTF_8);
        JSONObject g = WachtwoordHerstel.gegevens(staat, in, 1_800_000_000_000L, r);
        String pagina = WachtwoordHerstel.pagina(sjabloon, qr, g);
        check(!pagina.contains("Voorbeeldwinkel") && !pagina.contains(staat.getString("sleutel")) && !pagina.contains("GEZDGNBV"), "niets leesbaar");
        check(!pagina.contains("/*QRCODE*/") && !pagina.matches("(?s).*(src|href)=[\"']?(https?:)?//.*"), "niets van buiten");
        JSONObject terug = WachtwoordHerstel.uitPagina(pagina);
        for (String c : codes) {
            JSONObject o = WachtwoordHerstel.open(terug, c);
            check(o != null && o.getLong("t") == 1_800_000_000_000L && o.getJSONArray("items").toString().equals(in.toString()), "elke code opent");
        }
        check(WachtwoordHerstel.open(terug, WachtwoordHerstel.nieuweCodes(1, r).get(0)) == null, "vreemde code");
        check(WachtwoordHerstel.uitPagina(sjabloon) == null && WachtwoordHerstel.uitPagina("<html>") == null && WachtwoordHerstel.uitPagina("") == null, "geen herstelbestand");
        JSONObject kapot = new JSONObject(terug.toString());
        String ct = kapot.getJSONObject("inhoud").getString("ct");
        kapot.getJSONObject("inhoud").put("ct", (ct.charAt(40) == 'A' ? 'B' : 'A') + ct.substring(1, 40) + (ct.charAt(40) == 'A' ? 'B' : 'A') + ct.substring(41));
        check(WachtwoordHerstel.open(kapot, codes.get(0)) == null, "beschadigd valt op");
        // De grootte verraadt niet hoeveel accounts erin staan
        check(WachtwoordOtp.base64(ct).length == WachtwoordHerstel.VAK + 16, "vast vak");

        // Terugzetten op een nieuwe telefoon
        WachtwoordKluis nieuw = new WachtwoordKluis();
        JSONArray items = WachtwoordHerstel.open(terug, codes.get(4)).getJSONArray("items");
        check(Arrays.equals(WachtwoordHerstel.terug(nieuw, items, 9000), new int[]{5, 0, 0, 0}), "alles nieuw");
        for (WachtwoordKluis.Item i : l.items) {
            if (i.totp.isEmpty() && i.codes.isEmpty()) continue;
            WachtwoordKluis.Item n = null;
            for (WachtwoordKluis.Item x : nieuw.items) if (x.titel.equals(i.titel)) n = x;
            check(n != null && n.gebruiker.equals(i.gebruiker) && n.codes.equals(i.codes) && n.websites.equals(i.websites) && n.wachtwoord.isEmpty()
                    && (i.totp.equals(n.totp) || WachtwoordOtp.zelfde(i.totp, n.totp)), "terug: " + i.titel);
        }
        check(Arrays.equals(WachtwoordHerstel.terug(nieuw, items, 9000), new int[]{0, 0, 5, 0}) && nieuw.items.size() == 5, "nog een keer: niets dubbel");
        // Een login zonder 2FA (uit Bitwarden) krijgt zijn sleutel terug in plaats van een dubbel item
        WachtwoordKluis half = new WachtwoordKluis();
        half.bewaar(item("Voorbeeldwinkel", "iemand+winkel@voorbeeld.test", "", ""), 1);
        check(Arrays.equals(WachtwoordHerstel.terug(half, items, 9000), new int[]{4, 1, 0, 0}) && !half.items.get(0).totp.isEmpty(), "aangevuld");

        // Vervangen mag alleen als er niets in het bestand staat wat de kluis niet heeft (een teruggezette oudere backup).
        check(WachtwoordHerstel.magWeg(terug, staat, in), "zelfde inhoud mag weg");
        WachtwoordKluis meer = WachtwoordKluis.lees(l.json());
        meer.bewaar(item("Nieuwe dienst", "ik", "KRSXG5CTKRSXG5CT", ""), 9500);
        check(WachtwoordHerstel.magWeg(terug, staat, WachtwoordHerstel.inhoud(meer)), "de kluis heeft meer: mag weg");
        JSONObject nieuwer = WachtwoordHerstel.gegevens(staat, WachtwoordHerstel.inhoud(meer), 1_900_000_000_000L, r);
        check(!WachtwoordHerstel.magWeg(nieuwer, staat, in), "het bestand heeft een sleutel die de kluis mist: blijft");
        WachtwoordKluis gebruikt = WachtwoordKluis.lees(l.json()), minder = WachtwoordKluis.lees(l.json());
        WachtwoordKluis.Item met = null;
        for (WachtwoordKluis.Item i : l.items) if (WachtwoordKluis.codeRegels(i.codes).size() > 1) met = i;
        check(met != null, "voorbeeld met codes van een website");
        gebruikt.codeGebruikt(met.id, 0, !met.codes.startsWith(WachtwoordKluis.GEBRUIKT));
        check(WachtwoordHerstel.magWeg(terug, staat, WachtwoordHerstel.inhoud(gebruikt)), "een afgevinkte code is dezelfde code");
        minder.zetCodes(met.id, WachtwoordKluis.codeRegels(met.codes).get(0), 9600);
        check(!WachtwoordHerstel.magWeg(terug, staat, WachtwoordHerstel.inhoud(minder)), "een code die de kluis mist: blijft");
        JSONObject ander = WachtwoordHerstel.staat(WachtwoordHerstel.nieuweCodes(3, r), 1, r);
        check(!WachtwoordHerstel.magWeg(terug, ander, in) && !WachtwoordHerstel.magWeg(null, staat, in) && !WachtwoordHerstel.magWeg(kapot, staat, in), "andere set, geen herstelbestand of beschadigd: blijft");
        // Nieuwere herstelcodes van een website komen bij de codes die er al staan, elk één keer
        check(WachtwoordHerstel.codesErbij("aaa\n✓ bbb", "✓ aaa\nccc\n✓ ddd").equals("aaa\n✓ bbb\nccc\n✓ ddd"), "codes erbij");
        check(WachtwoordHerstel.codesErbij("", "aaa").equals("aaa") && WachtwoordHerstel.codesErbij("aaa", "").equals("aaa"), "codes erbij, leeg");
        StringBuilder veel = new StringBuilder("aaa");
        while (veel.length() < WachtwoordKluis.MAX_CODES) veel.append("\nabcdefgh").append(veel.length());
        check(WachtwoordHerstel.codesErbij(WachtwoordKluis.schoneCodes(veel.toString()), "z123456789z123456789z123456789") == null, "past niet");
        WachtwoordKluis ouder = kluis();
        ouder.items.get(0).codes = "oud-1";
        WachtwoordHerstel.terug(ouder, items, 9000);
        check(ouder.items.get(0).codes.startsWith("oud-1\naaaa-1111"), "aangevuld " + ouder.items.get(0).codes);
        check(WachtwoordHerstelMap.eigenNaam(new SecureRandom()).matches("herstelbestand [0-9a-f]{4}\\.html"), "eigen naam");

        // Vol: zegt hoeveel er niet meer bij past
        WachtwoordKluis vol = new WachtwoordKluis();
        for (int i = 0; i < WachtwoordKluis.MAX_ITEMS - 2; i++) { WachtwoordKluis.Item y = item("Vol " + i, "", "", ""); y.id = "vol" + i; vol.items.add(y); }
        int[] nv = WachtwoordHerstel.terug(vol, items, 9000);
        check(Arrays.equals(nv, new int[]{2, 0, 0, 3}), "volle kluis " + Arrays.toString(nv));

        // Het vaste voorbeeld (ook voor de browsertest)
        File f = new File("tests/herstel/voorbeeld.json");
        if (System.getProperty("maken") != null) {
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), new JSONObject().put("uitleg", "verzonnen gegevens, zie WachtwoordHerstelTest").put("codes", new JSONArray(codes)).put("gegevens", g).toString().getBytes(StandardCharsets.UTF_8));
        }
        JSONObject vb = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        JSONObject vast = WachtwoordHerstel.uitPagina(WachtwoordHerstel.pagina(sjabloon, qr, vb.getJSONObject("gegevens")));
        for (int i = 0; i < 5; i++) {
            JSONObject o = WachtwoordHerstel.open(vast, vb.getJSONArray("codes").getString(i));
            check(o != null && o.getJSONArray("items").length() == 5, "vast voorbeeld " + i);
        }
        check(vast.getInt("v") == g.getInt("v") && vast.getInt("iter") == g.getInt("iter"), "voorbeeld is van dit formaat (opnieuw maken: -Dmaken=1)");
        System.out.println("WachtwoordHerstelTest OK");
    }
}
