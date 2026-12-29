package nl.rene.tools;

import nl.rene.kern.Geheimlink;

import java.security.SecureRandom;
import org.json.JSONObject;

/**
 * Eén gedeelde link van Veilig delen (wens van Rene, 29-12-2026: "een soort eigen Bitwarden Send"), zoals hij in de kluis staat: zonder de
 * gedeelde inhoud. Zuiver, zonder Android en zonder netwerk. Het formaat van wat er verstuurd wordt staat in {@link Geheimlink} (kern).
 */
final class WachtwoordLink {
    /** Ruim genoeg voor een lange RSA-sleutel. */
    static final int MAX_TEKST = 20_000, MAX_NAAM = 100;
    /** Zonder tekens die op elkaar lijken: de code wordt soms voorgelezen. */
    private static final String CODE_TEKENS = "abcdefghjkmnpqrstuvwxyz23456789";
    static final int CODE_LENGTE = 8;
    /** Hooguit zoveel links in de kluis (en in Eigen Cloud); verlopen links gaan er vanzelf uit. */
    static final int MAX_LINKS = 100;

    /** Het nummer in Eigen Cloud (een UUID), om op te vragen en in te trekken. */
    final String id;
    /** Het nummer in de link: 16 willekeurige bytes. Eigen Cloud bewaart daar alleen de hash van. */
    final String token;
    /** De sleutel achter #, in base64url; gaat nooit naar Eigen Cloud. */
    final String geheim;
    /** Alleen voor Rene zelf: de ontvanger en Eigen Cloud zien hem niet. */
    final String naam;
    final String code;
    /** De plek waar de link naar wijst (https, zonder / aan het eind). */
    final String plek;
    /** Het account waar hij bij hoort ({@link CloudKoppeling#bij}): alleen daar is hij in te trekken. */
    final String bij;
    final long gemaakt, tot;
    /** Hoe vaak hij te openen is; 0 = zo vaak als nodig. */
    final int keer;

    WachtwoordLink(String id, String token, String geheim, String naam, String code, String plek, String bij, long gemaakt, long tot, int keer) {
        this.id = id; this.token = token; this.geheim = geheim; this.naam = naam; this.code = code; this.plek = plek; this.bij = bij;
        this.gemaakt = gemaakt; this.tot = tot; this.keer = keer;
    }

    /** Het adres voor de ontvanger; het deel achter # blijft in diens browser. */
    String adres() { return plek + "/d/geheim/" + token + "#" + geheim; }

    JSONObject json() throws org.json.JSONException {
        return new JSONObject().put("id", id).put("t", token).put("g", geheim).put("naam", naam).put("code", code).put("plek", plek).put("bij", bij)
                .put("gemaakt", gemaakt).put("tot", tot).put("keer", keer);
    }

    static WachtwoordLink lees(JSONObject o) {
        if (o == null) return null;
        String id = o.optString("id"), t = o.optString("t"), g = o.optString("g"), plek = o.optString("plek"), code = o.optString("code");
        if (!id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") || !t.matches("[A-Za-z0-9_-]{22}") || !g.matches("[A-Za-z0-9_-]{43}")
                || !goedePlek(plek) || !code.matches("[a-z0-9]{0,32}")) return null;
        return new WachtwoordLink(id, t, g, korteNaam(o.optString("naam")), code, plek, o.optString("bij"), o.optLong("gemaakt"), o.optLong("tot"), Math.max(0, o.optInt("keer")));
    }

    static boolean goedePlek(String plek) { return plek.matches("https://[A-Za-z0-9.-]{1,253}(:[0-9]{1,5})?"); }

    /** Zuiver: alleen het begin (https://naam:poort) van een adres. */
    static String plekVan(String url) { return url.replaceAll("^(?i:https)://([^/?#]+).*$", "https://$1"); }

    static String nieuwToken(SecureRandom r) { byte[] b = new byte[16]; r.nextBytes(b); return Geheimlink.b64(b); }

    static String nieuweCode(SecureRandom r) {
        StringBuilder s = new StringBuilder(CODE_LENGTE);
        for (int n = 0; n < CODE_LENGTE; n++) s.append(CODE_TEKENS.charAt(r.nextInt(CODE_TEKENS.length())));
        return s.toString();
    }

    /** De naam zo kort dat hij past, zonder een teken doormidden te knippen. */
    static String korteNaam(String naam) {
        String n = naam.trim();
        if (n.length() > MAX_NAAM) n = n.substring(0, Character.isHighSurrogate(n.charAt(MAX_NAAM - 1)) ? MAX_NAAM - 1 : MAX_NAAM);
        return n;
    }
}
