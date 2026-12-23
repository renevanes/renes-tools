package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Wat er in een QR-code van een authenticator staat (zuiver, {@code WachtwoordOtpTest}): een gewone 2FA-code van een website
 * ({@code otpauth://totp/…}) of een export van Google Authenticator ({@code otpauth-migration://offline?data=…}, eventueel
 * over meer QR-codes verdeeld). Alles hieruit is tekst van buiten: begrensd en alleen als gegevens gebruikt.
 */
final class WachtwoordOtp {
    static final int MAX_TEKST = 8192, MAX_ACCOUNTS = 500, MAX_NAAM = 200, MAX_DELEN = 50;

    private WachtwoordOtp() { }

    /** Eén account uit een QR-code. */
    static final class Account {
        String naam = "", gebruiker = "", totp = "";
    }

    /** Wat er in één QR-code stond. */
    static final class Gelezen {
        final List<Account> accounts = new ArrayList<>();
        /** Accounts die Tools niet kan (codes met een teller, of een onbekende soort). */
        int kanNiet;
        /** Een export over meer QR-codes: welke dit is en hoeveel er zijn (anders 0 en 1). */
        int deel, delen = 1, reeks;
        boolean export;
    }

    /** Verzamelt de QR-codes van een export die over meer codes verdeeld is. */
    static final class Reeks {
        private final TreeMap<Integer, Gelezen> stukken = new TreeMap<>();
        private int id, delen;

        /** Voegt een deel toe; een deel van een andere export begint opnieuw. Geeft of het nieuw was. */
        boolean erbij(Gelezen g) {
            if (stukken.isEmpty() || g.reeks != id || g.delen != delen) { stukken.clear(); id = g.reeks; delen = g.delen; }
            return stukken.put(g.deel, g) == null;
        }
        int binnen() { return stukken.size(); }
        int delen() { return delen; }
        boolean klaar() { return !stukken.isEmpty() && stukken.size() >= delen; }
        List<Account> accounts() {
            List<Account> uit = new ArrayList<>();
            for (Gelezen g : stukken.values()) uit.addAll(g.accounts);
            return uit;
        }
        int kanNiet() { int n = 0; for (Gelezen g : stukken.values()) n += g.kanNiet; return n; }
    }

    /** null = geen QR-code van een authenticator. */
    static Gelezen lees(String tekst) {
        if (tekst == null) return null;
        String t = tekst.trim();
        if (t.isEmpty() || t.length() > MAX_TEKST) return null;
        try {
            if (t.regionMatches(true, 0, "otpauth-migration://", 0, 20)) return export(t);
            if (!t.regionMatches(true, 0, "otpauth://", 0, 10)) return null;
            Gelezen g = new Gelezen();
            if (t.regionMatches(true, 0, "otpauth://hotp/", 0, 15)) { g.kanNiet = 1; return g; }
            Account a = adres(t);
            if (a == null) return null;
            g.accounts.add(a);
            return g;
        } catch (Exception e) { return null; }
    }

    /** Een otpauth-adres met naam en gebruikersnaam. */
    private static Account adres(String t) throws Exception {
        Totp.Sleutel k = Totp.lees(t);
        if (k == null) return null;
        int q = t.indexOf('?');
        String label = ontcijfer(t.substring(15, q)), uitgever = "";
        for (String deel : t.substring(q + 1).split("&"))
            if (deel.regionMatches(true, 0, "issuer=", 0, 7)) uitgever = URLDecoder.decode(deel.substring(7), "UTF-8");
        return account(uitgever, label, k);
    }

    /** Het pad van een adres: een + is daar een gewone plus (e-mailadressen als naam+iets@…). */
    private static String ontcijfer(String s) throws Exception { return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); }

    private static Account account(String uitgever, String label, Totp.Sleutel k) {
        Account a = new Account();
        a.naam = net(uitgever);
        String l = net(label);
        int dp = l.indexOf(':');
        if (dp >= 0) {
            String voor = l.substring(0, dp).trim(), na = l.substring(dp + 1).trim();
            if (a.naam.isEmpty()) a.naam = voor;
            l = na.isEmpty() && !voor.equalsIgnoreCase(a.naam) ? voor : na;
        }
        a.gebruiker = l;
        if (a.naam.isEmpty()) { a.naam = a.gebruiker; a.gebruiker = ""; }
        a.totp = bewaarvorm(k);
        return a.totp.isEmpty() ? null : a;
    }

    /** Eén regel zonder stuurtekens of onzichtbare richtingstekens, begrensd. */
    static String net(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < MAX_NAAM; i++) {
            char c = s.charAt(i);
            int t = Character.getType(c);
            b.append(t == Character.CONTROL || t == Character.FORMAT || Character.isWhitespace(c) ? ' ' : c);
        }
        return b.toString().replaceAll(" {2,}", " ").trim();
    }

    /** Zo staat een sleutel in de kluis: een otpauth-adres zonder naam. */
    static String bewaarvorm(Totp.Sleutel k) { return Totp.adres(k.geheim, k.cijfers, k.periode, k.alg); }

    /** Zelfde sleutel (ook als de een als adres en de ander als losse tekens bewaard is)? */
    static boolean zelfde(String a, String b) {
        Totp.Sleutel x = Totp.lees(a), y = Totp.lees(b);
        return x != null && y != null && Arrays.equals(x.geheim, y.geheim) && x.cijfers == y.cijfers && x.periode == y.periode && x.alg.equals(y.alg);
    }

    /** Het adres voor een QR-code waarmee een andere authenticator dit account overneemt. */
    static String metNaam(String naam, String gebruiker, String totp) {
        Totp.Sleutel k = Totp.lees(totp);
        if (k == null) return "";
        String kaal = bewaarvorm(k);
        String n = net(naam).replace(':', ' '), g = net(gebruiker).replace(':', ' ');
        String label = n.isEmpty() ? g : g.isEmpty() ? n : n + ":" + g;
        String uit = "otpauth://totp/" + codeer(label).replace("%3A", ":") + kaal.substring("otpauth://totp/".length());
        return n.isEmpty() ? uit : uit + "&issuer=" + codeer(n);
    }

    private static String codeer(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ---------- export van Google Authenticator (protobuf) ----------

    /** Leest protobuf-velden; alles buiten de grenzen is een fout. */
    private static final class Proto {
        final byte[] b; int p; final int eind;
        int veld, soort; long getal; int van, tot;
        Proto(byte[] b, int p, int eind) { this.b = b; this.p = p; this.eind = eind; }

        long varint() throws Exception {
            long r = 0;
            for (int s = 0; s < 64; s += 7) {
                if (p >= eind) throw new Exception("kort");
                byte x = b[p++];
                r |= (long) (x & 0x7f) << s;
                if (x >= 0) return r;
            }
            throw new Exception("getal");
        }
        boolean volgende() throws Exception {
            if (p >= eind) return false;
            long k = varint();
            veld = (int) (k >>> 3); soort = (int) (k & 7);
            if (soort == 0) getal = varint();
            else {
                long n = soort == 2 ? varint() : soort == 1 ? 8 : soort == 5 ? 4 : -1;
                if (n < 0 || n > eind - p) throw new Exception("lengte");
                van = p; tot = p + (int) n; p = tot;
            }
            return true;
        }
        String tekst() { return new String(b, van, tot - van, StandardCharsets.UTF_8); }
    }

    private static Gelezen export(String t) throws Exception {
        int q = t.indexOf('?');
        String data = null;
        if (q >= 0) for (String deel : t.substring(q + 1).split("&"))
            if (deel.startsWith("data=")) data = ontcijfer(deel.substring(5)); // een + hoort bij base64
        byte[] b = data == null ? null : base64(data);
        if (b == null) return null;
        Gelezen g = new Gelezen();
        g.export = true;
        Proto p = new Proto(b, 0, b.length);
        while (p.volgende()) {
            if (p.veld == 1 && p.soort == 2) {
                if (g.accounts.size() + g.kanNiet >= MAX_ACCOUNTS) return null;
                Account a = exportAccount(b, p.van, p.tot);
                if (a == null) g.kanNiet++; else g.accounts.add(a);
            } else if (p.soort == 0 && p.veld == 3) g.delen = (int) p.getal;
            else if (p.soort == 0 && p.veld == 4) g.deel = (int) p.getal;
            else if (p.soort == 0 && p.veld == 5) g.reeks = (int) p.getal;
        }
        if (g.delen < 1) g.delen = 1;
        if (g.delen > MAX_DELEN || g.deel < 0 || g.deel >= g.delen) return null;
        return g.accounts.isEmpty() && g.kanNiet == 0 ? null : g;
    }

    /** Eén account uit de export; null = kan Tools niet (teller, MD5 of een onbruikbare sleutel). */
    private static Account exportAccount(byte[] b, int van, int tot) throws Exception {
        Proto p = new Proto(b, van, tot);
        Totp.Sleutel k = new Totp.Sleutel();
        String label = "", uitgever = "";
        long alg = 1, cijfers = 1, soort = 2;
        while (p.volgende()) {
            if (p.soort == 2) {
                if (p.veld == 1) k.geheim = Arrays.copyOfRange(b, p.van, p.tot);
                else if (p.veld == 2) label = p.tekst();
                else if (p.veld == 3) uitgever = p.tekst();
            } else if (p.soort == 0) {
                if (p.veld == 4) alg = p.getal;
                else if (p.veld == 5) cijfers = p.getal;
                else if (p.veld == 6) soort = p.getal;
            }
        }
        if (soort != 0 && soort != 2 || alg < 0 || alg > 3 || cijfers < 0 || cijfers > 2 || k.geheim == null) return null;
        k.alg = alg == 2 ? "SHA256" : alg == 3 ? "SHA512" : "SHA1";
        k.cijfers = cijfers == 2 ? 8 : 6;
        return account(uitgever, label, k);
    }

    /** Base64 (gewoon of url-vorm); java.util.Base64 is er pas vanaf Android 8. null = klopt niet. */
    static byte[] base64(String s) {
        ByteArrayOutputStream uit = new ByteArrayOutputStream();
        int buf = 0, n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int v;
            if (c >= 'A' && c <= 'Z') v = c - 'A';
            else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
            else if (c >= '0' && c <= '9') v = c - '0' + 52;
            else if (c == '+' || c == '-') v = 62;
            else if (c == '/' || c == '_') v = 63;
            else if (c == '=' || c == ' ' || c == '\n' || c == '\r') continue;
            else return null;
            buf = (buf << 6) | v; n += 6;
            if (n >= 8) { n -= 8; uit.write((buf >> n) & 255); }
        }
        return uit.toByteArray();
    }

    static String base64(byte[] b) {
        final String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder s = new StringBuilder((b.length + 2) / 3 * 4);
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 255) << 16 | (i + 1 < b.length ? (b[i + 1] & 255) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 255 : 0);
            s.append(a.charAt(n >> 18)).append(a.charAt(n >> 12 & 63))
                    .append(i + 1 < b.length ? a.charAt(n >> 6 & 63) : '=').append(i + 2 < b.length ? a.charAt(n & 63) : '=');
        }
        return s.toString();
    }

    // ---------- toevoegen aan de kluis ----------

    /** Wat er met een account gebeurt: nieuw item, bij een bestaand item (id), of het staat er al. */
    static final class Voorstel {
        final Account a;
        /** Id van het item waar de sleutel bij komt; "" = een nieuw item. */
        String bij = "";
        boolean alEr, mee = true;
        Voorstel(Account a) { this.a = a; }
    }

    /** Stelt per account voor wat ermee gebeurt. Bij een bestaand item alleen als het precies één keer past en nog geen 2FA heeft. */
    static List<Voorstel> voorstel(WachtwoordKluis k, List<Account> accounts) {
        List<Voorstel> uit = new ArrayList<>();
        java.util.Set<String> bezet = new java.util.HashSet<>();
        for (Account a : accounts) {
            Voorstel v = new Voorstel(a);
            for (WachtwoordKluis.Item i : k.items) if (!i.totp.isEmpty() && zelfde(i.totp, a.totp)) { v.alEr = true; v.bij = i.id; }
            for (Voorstel w : uit) if (!v.alEr && zelfde(w.a.totp, a.totp)) v.alEr = true;
            if (!v.alEr) {
                List<WachtwoordKluis.Item> past = passend(k, a, true);
                if (past.size() == 1 && bezet.add(past.get(0).id)) v.bij = past.get(0).id;
            }
            v.mee = !v.alEr;
            uit.add(v);
        }
        return uit;
    }

    /** Logins zonder 2FA waar dit account bij kan horen; {@code precies}: ook dezelfde gebruikersnaam. */
    static List<WachtwoordKluis.Item> passend(WachtwoordKluis k, Account a, boolean precies) {
        List<WachtwoordKluis.Item> uit = new ArrayList<>();
        String n = letters(a.naam);
        if (n.length() < 2) return uit;
        for (WachtwoordKluis.Item i : k.items) {
            if (!i.totp.isEmpty() || !WachtwoordKluis.LOGIN.equals(i.soort)) continue;
            boolean naam = letters(i.titel).equals(n);
            for (String w : i.websites) if (letters(site(w)).equals(n)) naam = true;
            if (!naam) continue;
            if (precies && (a.gebruiker.isEmpty() || !a.gebruiker.equalsIgnoreCase(i.gebruiker.trim()))) continue;
            uit.add(i);
        }
        return uit;
    }

    /** De naam van een website zonder www. en de extensie ("https://www.voorbeeld.nl/x" → "voorbeeld"). */
    private static String site(String w) {
        String s = w.replaceFirst("(?i)^[a-z]+://", "");
        int e = s.indexOf('/');
        if (e >= 0) s = s.substring(0, e);
        String[] d = s.split("\\.");
        return d.length < 2 ? s : d[d.length - 2];
    }

    private static String letters(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(c)) b.append(c);
        return b.toString();
    }

    /** Voert de voorstellen uit; geeft {nieuw, bij een bestaand item, overgeslagen}. */
    static int[] voegToe(WachtwoordKluis k, List<Voorstel> l, long nu) {
        int[] n = new int[3];
        for (Voorstel v : l) {
            if (!v.mee || v.alEr) { n[2]++; continue; }
            WachtwoordKluis.Item bij = v.bij.isEmpty() ? null : k.zoek(v.bij);
            if (bij != null && bij.totp.isEmpty()) {
                WachtwoordKluis.Item i = bij.kopie();
                i.totp = v.a.totp;
                k.bewaar(i, nu);
                n[1]++;
            } else {
                if (k.items.size() >= WachtwoordKluis.MAX_ITEMS) { n[2]++; continue; }
                WachtwoordKluis.Item i = new WachtwoordKluis.Item();
                i.titel = v.a.naam; i.gebruiker = v.a.gebruiker; i.totp = v.a.totp;
                k.bewaar(i, nu);
                n[0]++;
            }
        }
        return n;
    }
}
