package nl.rene.tools;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** HTML-tekens terugzetten (&amp;amp;, &amp;#233;, &amp;eacute; …): gedeeld door de basis, Nieuws, Podcasts, Signalen, de Documentlezer, … */
final class HtmlTekens {
    private HtmlTekens() { }

    private static final Map<String, String> NAMEN = new HashMap<>();
    static {
        String[] p = {"nbsp", "\u00a0", "amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "hellip", "…", "mdash", "—", "ndash", "–",
                "lsquo", "‘", "rsquo", "’", "sbquo", "‚", "ldquo", "“", "rdquo", "”", "bdquo", "„", "laquo", "«", "raquo", "»", "euro", "€",
                "copy", "©", "reg", "®", "trade", "™", "deg", "°", "middot", "·", "bull", "•", "times", "×", "shy", "", "zwnj", "", "zwj", "",
                "eacute", "é", "egrave", "è", "ecirc", "ê", "euml", "ë", "aacute", "á", "agrave", "à", "acirc", "â", "auml", "ä", "aring", "å",
                "iacute", "í", "igrave", "ì", "icirc", "î", "iuml", "ï", "oacute", "ó", "ograve", "ò", "ocirc", "ô", "ouml", "ö", "oslash", "ø",
                "uacute", "ú", "ugrave", "ù", "ucirc", "û", "uuml", "ü", "ccedil", "ç", "ntilde", "ñ", "szlig", "ß", "Eacute", "É", "Euml", "Ë",
                "Auml", "Ä", "Ouml", "Ö", "Uuml", "Ü", "Iuml", "Ï", "Ccedil", "Ç", "pound", "£", "sect", "§", "para", "¶", "frac12", "½", "frac14", "¼"};
        for (int i = 0; i + 1 < p.length; i += 2) NAMEN.put(p[i], p[i + 1]);
    }
    private static final Pattern ENT = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[A-Za-z][A-Za-z0-9]{1,10});");

    /** Een teken als &amp;eacute; dat na één keer terugzetten nog staat (de feed codeerde het twee of drie keer). */
    private static final Pattern NOG = Pattern.compile("&(?:amp;)*(?!(?:amp|lt|gt|quot|apos);)(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[A-Za-z][A-Za-z0-9]{1,10});");
    /** Een naam zonder ; aan het eind: de feed (of een oude kopie) kapte de tekst midden in een teken af. */
    private static final Pattern STAART = Pattern.compile("&([A-Za-z][A-Za-z0-9]{1,10})$");

    /**
     * Zoals ontsnap, maar ook tekens die de feed dubbel of driedubbel codeerde (&amp;amp;eacute; wordt é) en een bekende naam
     * die aan het eind zonder ; is afgekapt (Oekra&amp;iuml wordt Oekraï). &amp;amp; alleen wordt &amp;, niet nog eens.
     */
    static String ontsnapDiep(String s) {
        String r = ontsnap(s);
        for (int i = 0; i < 3 && r.indexOf('&') >= 0 && NOG.matcher(r).find(); i++) {
            String v = ontsnap(r);
            if (v.equals(r)) break;
            r = v;
        }
        Matcher m = STAART.matcher(r);
        if (m.find()) {
            String n = m.group(1), v = NAMEN.get(n); // alleen de gangbare (accenten, aanhalingstekens): "Toen&Nu" blijft
            if (v != null && n.length() >= 4) r = r.substring(0, m.start()) + v;
        }
        return r;
    }

    /** HTML-tekens terug (&amp;, &#233;, &eacute; …); onbekende namen blijven staan. */
    static String ontsnap(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = ENT.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String e = m.group(1), v;
            if (e.charAt(0) == '#') {
                int cp;
                try { cp = e.charAt(1) == 'x' || e.charAt(1) == 'X' ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1)); } catch (Exception x) { cp = -1; }
                v = cp > 0 && Character.isValidCodePoint(cp) && (cp >= 0x20 || cp == '\n' || cp == '\t') ? new String(Character.toChars(cp)) : "";
            } else if (NAMEN.containsKey(e)) v = NAMEN.get(e);
            else { String t = HtmlNamen.teken(e); v = t != null ? t : m.group(); } // de andere namen uit HTML 4
            m.appendReplacement(b, Matcher.quoteReplacement(v));
        }
        m.appendTail(b);
        return b.toString();
    }
}
