package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** QR-codes van een authenticator lezen (otpauth en de export van Google Authenticator) en toevoegen aan de kluis. */
public class WachtwoordOtpTest {
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }
    static final String B32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    static void varint(ByteArrayOutputStream o, long v) { while (v > 127) { o.write((int) (v & 127) | 128); v >>>= 7; } o.write((int) v); }
    static void getal(ByteArrayOutputStream o, int veld, long v) { varint(o, veld << 3); varint(o, v); }
    static void stuk(ByteArrayOutputStream o, int veld, byte[] b) { varint(o, veld << 3 | 2); varint(o, b.length); o.write(b, 0, b.length); }

    static byte[] account(String geheim, String naam, String uitgever, int alg, int cijfers, int soort) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        stuk(o, 1, geheim.getBytes(StandardCharsets.US_ASCII)); stuk(o, 2, naam.getBytes(StandardCharsets.UTF_8)); stuk(o, 3, uitgever.getBytes(StandardCharsets.UTF_8));
        getal(o, 4, alg); getal(o, 5, cijfers); getal(o, 6, soort);
        return o.toByteArray();
    }

    static String export(int delen, int deel, int id, byte[]... accounts) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] a : accounts) stuk(o, 1, a);
        getal(o, 2, 1); getal(o, 3, delen); getal(o, 4, deel); getal(o, 5, id);
        return "otpauth-migration://offline?data=" + URLEncoder.encode(WachtwoordOtp.base64(o.toByteArray()), "UTF-8");
    }

    static WachtwoordOtp.Account een(String s) {
        WachtwoordOtp.Gelezen g = WachtwoordOtp.lees(s);
        check(g != null && g.accounts.size() == 1, "één account: " + s);
        return g.accounts.get(0);
    }

    public static void main(String[] arg) throws Exception {
        for (int n = 0; n < 70; n++) {
            byte[] b = new byte[n];
            for (int i = 0; i < n; i++) b[i] = (byte) (i * 37 + n);
            check(Arrays.equals(WachtwoordOtp.base64(WachtwoordOtp.base64(b)), b) && WachtwoordOtp.base64(b).equals(java.util.Base64.getEncoder().encodeToString(b)), "base64 " + n);
        }
        WachtwoordOtp.Account a = een("otpauth://totp/Voorbeeld:naam+iets%40voorbeeld.test?secret=" + B32 + "&issuer=Voorbeeld");
        check(a.naam.equals("Voorbeeld") && a.gebruiker.equals("naam+iets@voorbeeld.test"), "naam en gebruiker: " + a.gebruiker);
        check(Totp.code(Totp.lees(a.totp), 59_000).equals("287082"), "code");
        a = een("otpauth://totp/Winkel%3A%20ik?secret=" + B32);
        check(a.naam.equals("Winkel") && a.gebruiker.equals("ik"), "uitgever uit het label");
        a = een("otpauth://totp/ik%40voorbeeld.test?secret=" + B32 + "&issuer=Goed%20Bedrijf&digits=8&algorithm=SHA256&period=60");
        check(a.naam.equals("Goed Bedrijf") && a.gebruiker.equals("ik@voorbeeld.test") && Totp.lees(a.totp).periode == 60 && Totp.lees(a.totp).cijfers == 8, "eigen instellingen");
        a = een("otpauth://totp/alleen?secret=" + B32);
        check(a.naam.equals("alleen") && a.gebruiker.isEmpty(), "alleen een naam");
        a = een("otpauth://totp/?secret=" + B32);
        check(a.naam.isEmpty() && a.gebruiker.isEmpty(), "zonder naam");
        a = een("otpauth://totp/a%0Ab%E2%80%AEc:" + new String(new char[500]).replace('\0', 'x') + "?secret=" + B32);
        check(a.naam.equals("a b c") && a.gebruiker.length() <= WachtwoordOtp.MAX_NAAM, "stuurtekens en lengte");
        check(WachtwoordOtp.lees("otpauth://hotp/x?secret=" + B32 + "&counter=1").kanNiet == 1, "teller kan niet");
        for (String fout : new String[]{null, "", "https://voorbeeld.test", "otpauth://totp/x?secret=1", "otpauth://totp/x", "otpauth://totp/%zz?secret=" + B32,
                "otpauth-migration://offline", "otpauth-migration://offline?data=", "otpauth-migration://offline?data=%%%", "otpauth-migration://offline?data=CgU", "WIFI:S:x;;"})
            check(WachtwoordOtp.lees(fout) == null, "weigert " + fout);

        // Heen en terug voor de QR-code van een account
        a = een(WachtwoordOtp.metNaam("Goed & Bedrijf: 2", "ik+jij@voorbeeld.test", B32));
        check(a.naam.equals("Goed & Bedrijf 2") && a.gebruiker.equals("ik+jij@voorbeeld.test") && WachtwoordOtp.zelfde(a.totp, B32), "metNaam: " + a.naam + "|" + a.gebruiker);
        check(WachtwoordOtp.metNaam("x", "y", "onzin").isEmpty() && !WachtwoordOtp.zelfde("onzin", "onzin"), "onbruikbaar");

        // Export van Google Authenticator, over twee QR-codes
        String e1 = export(2, 0, 77, account("12345678901234567890", "Voorbeeld:ik@voorbeeld.test", "Voorbeeld", 1, 1, 2), account("12345678901234567890", "teller", "Oud", 1, 1, 1));
        String e2 = export(2, 1, 77, account("abcdefghij", "jij", "Écht", 2, 2, 2));
        WachtwoordOtp.Gelezen g1 = WachtwoordOtp.lees(e1), g2 = WachtwoordOtp.lees(e2);
        check(g1.export && g1.accounts.size() == 1 && g1.kanNiet == 1 && g1.delen == 2 && g1.deel == 0, "deel 1");
        check(g1.accounts.get(0).naam.equals("Voorbeeld") && g1.accounts.get(0).gebruiker.equals("ik@voorbeeld.test") && WachtwoordOtp.zelfde(g1.accounts.get(0).totp, B32), "account 1");
        Totp.Sleutel k2 = Totp.lees(g2.accounts.get(0).totp);
        check(k2.alg.equals("SHA256") && k2.cijfers == 8 && g2.accounts.get(0).naam.equals("Écht"), "account 2");
        WachtwoordOtp.Reeks r = new WachtwoordOtp.Reeks();
        check(r.erbij(g2) && !r.klaar() && !r.erbij(g2) && r.binnen() == 1 && r.erbij(g1) && r.klaar(), "reeks");
        check(r.accounts().size() == 2 && r.kanNiet() == 1 && r.accounts().get(0).naam.equals("Voorbeeld"), "op volgorde");
        check(r.erbij(WachtwoordOtp.lees(export(1, 0, 78, account("abcdefghij", "x", "y", 1, 1, 2)))) && r.klaar() && r.accounts().size() == 1, "een andere export begint opnieuw");
        // Rommel mag nooit vastlopen
        java.util.Random rnd = new java.util.Random(4);
        for (int n = 0; n < 5000; n++) {
            byte[] b = new byte[rnd.nextInt(80)];
            rnd.nextBytes(b);
            WachtwoordOtp.lees("otpauth-migration://offline?data=" + URLEncoder.encode(WachtwoordOtp.base64(b), "UTF-8"));
        }

        // Toevoegen: bij een bestaand login alleen als het precies past
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = "Mijn winkel"; i.gebruiker = "ik@voorbeeld.test"; i.wachtwoord = "w"; i.websites.add("https://www.voorbeeld.nl/x");
        k.bewaar(i, 1);
        WachtwoordKluis.Item j = new WachtwoordKluis.Item();
        j.titel = "écht"; j.gebruiker = "iemand anders"; j.wachtwoord = "w";
        k.bewaar(j, 1);
        r = new WachtwoordOtp.Reeks(); r.erbij(g1); r.erbij(g2);
        List<WachtwoordOtp.Account> alle = r.accounts();
        alle.add(alle.get(0));
        List<WachtwoordOtp.Voorstel> v = WachtwoordOtp.voorstel(k, alle);
        check(v.get(0).bij.equals(i.id) && v.get(0).mee, "zelfde website en gebruiker");
        check(v.get(1).bij.isEmpty() && WachtwoordOtp.passend(k, alle.get(1), false).size() == 1, "andere gebruiker: nieuw, wel aan te bieden");
        check(v.get(2).alEr && !v.get(2).mee, "twee keer dezelfde");
        check(Arrays.equals(WachtwoordOtp.voegToe(k, v, 2), new int[]{1, 1, 1}) && k.items.size() == 3, "toegevoegd");
        check(WachtwoordOtp.zelfde(k.zoek(i.id).totp, B32) && k.zoek(i.id).wachtwoord.equals("w"), "sleutel bij het login");
        for (WachtwoordOtp.Voorstel x : WachtwoordOtp.voorstel(k, alle)) check(x.alEr, "nog een keer: alles staat er al");
        System.out.println("WachtwoordOtpTest OK");
    }
}
