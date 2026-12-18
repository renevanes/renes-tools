package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ID-kopie: herkennen in vaste stappen (wens van Rene, 17-12-2026). Eerst het houvast (de strook met controlecijfers en het
 * gezicht), dan de stand (welke kant is boven), het soort document, de vorm (kaart, pagina, opengeklapt paspoort), de zijde,
 * en pas dan de velden. Elke stap komt in een verslag met alleen vaste woorden en getallen: voor het foutlogboek (soort
 * IDKOPIE) en voor Melden. Nooit tekens uit de strook, gelezen tekst of de foto. Zuiver (IdStappenTest).
 */
final class IdStappen {
    private IdStappen() { }

    /** Wat van een strooklezing (MrzOcr) telt: alleen formaat, aantal kloppende controlecijfers, stand en plek. */
    static final class Strook {
        final String formaat; final int controle, kwart; final boolean bruikbaar; final String soort;
        /** links, boven, rechts, onder als deel van het beeld */
        final double[] vlak;
        Strook(String formaat, int controle, int kwart, boolean bruikbaar, String soort, double[] vlak) {
            this.formaat = formaat; this.controle = controle; this.kwart = Math.floorMod(kwart, 4); this.bruikbaar = bruikbaar; this.soort = soort; this.vlak = vlak;
        }
    }

    /** null als er geen strook is om op te vertrouwen (minstens twee controlecijfers, of helemaal bruikbaar). */
    static Strook van(Mrz.Result r) {
        if (r == null || !r.anker() || r.vlak == null || r.kwart < 0) return null;
        char code = r.text.length > 0 && r.text[0].length > 0 ? r.text[0][0] : '?';
        return new Strook(r.format.name, r.valid(), r.kwart, r.usable(), soortVan(r.format.name, code), r.vlak.clone());
    }
    /**
     * Waar de strook nog kan liggen als hij op de hele foto niet te lezen is (links, boven, breedte, hoogte als deel van de
     * foto), de kansrijkste eerst: bij een staande foto (een opengeklapt paspoort) de onderste en de bovenste helft, bij een
     * liggende de rechter- en de linkerhelft (op zijn kant), anders niets. Ruim, met overlap: de strook mag niet op de rand vallen.
     */
    static double[][] delen(int w, int h) {
        if (w <= 0 || h <= 0) return new double[0][];
        if (h > w * 1.15) return new double[][] { { 0, .4, 1, .6 }, { 0, 0, 1, .6 } };
        if (w > h * 1.15) return new double[][] { { .4, 0, .6, 1 }, { 0, 0, .6, 1 } };
        return new double[0][];
    }
    /** Een vlak (links, boven, rechts, onder) uit een deel van de foto terug naar de hele foto. */
    static double[] uitDeel(double[] v, double ox, double oy, double fw, double fh) {
        return new double[] { ox + v[0] * fw, oy + v[1] * fh, ox + v[2] * fw, oy + v[3] * fh };
    }
    /** TD3 = paspoort; TD1 = identiteitskaart (ook een verblijfsdocument heeft die vorm); TD2 zegt te weinig. */
    static String soortVan(String formaat, char code) {
        if ("TD3".equals(formaat)) return code == 'P' ? "paspoort" : "";
        if ("TD1".equals(formaat)) return "idkaart";
        return "";
    }

    /**
     * Hoeveel kwartslagen met de klok mee: de strook gaat voor het gezicht (die is zekerder). Een strook die niet helemaal bruikbaar is, draait de pagina alleen als er rechtop geen gezicht te zien is: een staand
     * gezicht zegt dan meer dan een half gelezen strook.
     */
    static int draai(Strook s, int gezicht, int gezichten) {
        if (s != null && (s.bruikbaar || s.kwart == 0 || gezichten == 0)) return s.kwart;
        return Math.floorMod(gezicht, 4);
    }
    /** Volgt de stand de strook? */
    static boolean volgtStrook(Strook s, int gezichten) { return s != null && (s.bruikbaar || s.kwart == 0 || gezichten == 0); }
    static String standBron(Strook s, int gezicht, int gezichten) {
        if (volgtStrook(s, gezichten)) return s.kwart == 0 && gezichten > 0 ? "beide" : "strook";
        if (Math.floorMod(gezicht, 4) != 0 || gezichten > 0) return "gezicht";
        return "geen";
    }

    /** De pagina met de gegevens uit de plek van de strook (alleen als hij rechtop staat). */
    static IdVelden.Pagina pagina(Strook s, double verhouding) {
        if (s == null || s.kwart != 0 || s.soort.isEmpty()) return null;
        return IdVelden.pagina(s.vlak[0], s.vlak[2], s.vlak[3], 1, s.soort, verhouding);
    }

    /** Het veld van de strook, ruim: de rand van de tekens erbij en onderaan tot de rand van de foto. */
    static IdVelden.Veld strookVeld(Strook s) {
        if (s == null || s.kwart != 0) return null;
        double h = s.vlak[3] - s.vlak[1], regels = "TD1".equals(s.formaat) ? 3 : 2, m = h / regels * 0.6;
        return new IdVelden.Veld(IdVelden.STROOK, 0, s.vlak[1] - m, 1, s.vlak[3] > 0.55 ? 1 : s.vlak[3] + m);
    }

    /** De strook uit de strooklezer vervangt die uit de tekst; de pasfoto mag er niet overheen. */
    static void zetStrook(List<IdVelden.Veld> velden, IdVelden.Veld strook) {
        if (strook == null) return;
        velden.removeIf(v -> IdVelden.STROOK.equals(v.veld));
        for (int i = 0; i < velden.size(); i++) {
            IdVelden.Veld v = velden.get(i);
            // alleen inkorten als er dan nog een pasfoto overblijft (liever te veel zwart dan te weinig)
            if (IdVelden.FOTO.equals(v.veld) && v.y + v.h > strook.y && strook.y > v.y + 0.02) velden.set(i, new IdVelden.Veld(IdVelden.FOTO, v.x, v.y, v.x + v.w, Math.max(v.y, strook.y)));
        }
        velden.add(0, strook);
    }

    /** Boven de pagina met de gegevens is nog zoveel van een pagina te zien: dan is het een opengeklapt paspoort. */
    static final double OPEN = 0.75;
    /** kaart, pagina (één paspoortpagina), opengeklapt (twee pagina's) of onbekend. */
    static String vorm(IdVelden.Pagina pg, String soort) {
        if (pg == null) return soort.isEmpty() ? "onbekend" : "paspoort".equals(soort) ? "pagina" : "kaart";
        if ("paspoort".equals(pg.soort)) return pg.y >= OPEN * pg.h ? "opengeklapt" : "pagina";
        return "kaart";
    }
    /** front, back of leeg: een kaart met strook is de achterkant, met alleen een gezicht de voorkant; een paspoort heeft één gegevenspagina. */
    static String zijde(String soort, boolean strook, int gezichten) {
        if ("paspoort".equals(soort)) return "front";
        if ("idkaart".equals(soort)) return strook ? "back" : gezichten > 0 ? "front" : "";
        if ("rijbewijs".equals(soort)) return gezichten > 0 ? "front" : "";
        return "";
    }

    /** Het verslag als JSON (voor de interface en Melden). */
    static JSONObject verslag(Strook s, int gezichten, int gezichtDraai, String soort, String soortBron, String vorm, String zijde, long msStrook, long msGezicht, long msTekst) throws org.json.JSONException {
        JSONObject st = new JSONObject().put("gevonden", s != null);
        if (s != null) st.put("formaat", s.formaat).put("controle", s.controle).put("bruikbaar", s.bruikbaar).put("kwart", s.kwart)
                .put("vlak", new JSONArray().put(s.vlak[0]).put(s.vlak[1]).put(s.vlak[2] - s.vlak[0]).put(s.vlak[3] - s.vlak[1]));
        return new JSONObject().put("strook", st)
                .put("gezicht", new JSONObject().put("aantal", gezichten).put("kwart", Math.floorMod(gezichtDraai, 4)))
                .put("stand", new JSONObject().put("kwart", draai(s, gezichtDraai, gezichten)).put("bron", standBron(s, gezichtDraai, gezichten)))
                .put("soort", new JSONObject().put("waarde", soort).put("bron", soortBron))
                .put("vorm", vorm).put("zijde", zijde)
                .put("ms", new JSONObject().put("strook", msStrook).put("gezicht", msGezicht).put("tekst", msTekst));
    }

    static final Set<String> FORMATEN = new HashSet<>(Arrays.asList("TD1", "TD2", "TD3"));
    static final Set<String> SOORTEN = new HashSet<>(Arrays.asList("paspoort", "idkaart", "rijbewijs"));
    static final Set<String> SOORT_BRON = new HashSet<>(Arrays.asList("strook", "tekst", "stamgegevens", "geen"));
    static final Set<String> STAND_BRON = new HashSet<>(Arrays.asList("strook", "gezicht", "beide", "geen"));
    static final Set<String> VORMEN = new HashSet<>(Arrays.asList("kaart", "pagina", "opengeklapt", "onbekend"));
    static final Set<String> ZIJDEN = new HashSet<>(Arrays.asList("front", "back"));

    /** Een begrensd getal als tekst, of "-" als het geen getal is. */
    private static String n(Object o, long max) { long v = getal(o, max); return v < 0 ? "-" : String.valueOf(v); }
    private static String kies(Set<String> lijst, String s) { String t = s == null ? "" : s; return lijst.contains(t) ? t : "-"; }
    private static long getal(Object o, long max) {
        if (!(o instanceof Number)) return -1;
        double d = ((Number) o).doubleValue(); if (Double.isNaN(d) || d < 0) return -1;
        return Math.min(max, Math.round(d));
    }

    /**
     * Het verslag als één regel, opnieuw opgebouwd uit vaste woorden en begrensde getallen: wat er ook binnenkomt (ook uit de
     * interface, voor Melden), er komt nooit iets anders uit. Leeg als er geen verslag is.
     */
    static String regel(JSONObject v) {
        if (v == null) return "";
        StringBuilder b = new StringBuilder();
        JSONObject st = v.optJSONObject("strook");
        if (st != null && st.optBoolean("gevonden")) {
            b.append("strook ").append(kies(FORMATEN, st.optString("formaat"))).append(" controle ").append(n(st.opt("controle"), 4)).append("/4")
                    .append(st.optBoolean("bruikbaar") ? " bruikbaar" : " alleen plek").append(" kwart ").append(n(st.opt("kwart"), 3));
            JSONArray r = st.optJSONArray("vlak");
            if (r != null && r.length() == 4) b.append(" vlak ").append(IdKopieMelding.vlak(r));
        } else b.append("strook niet gevonden");
        JSONObject g = v.optJSONObject("gezicht");
        if (g != null) b.append("; gezicht ").append(n(g.opt("aantal"), 9)).append(" kwart ").append(n(g.opt("kwart"), 3));
        JSONObject sd = v.optJSONObject("stand");
        if (sd != null) b.append("; stand kwart ").append(n(sd.opt("kwart"), 3)).append(" via ").append(kies(STAND_BRON, sd.optString("bron")));
        JSONObject so = v.optJSONObject("soort");
        if (so != null) b.append("; soort ").append(kies(SOORTEN, so.optString("waarde"))).append(" via ").append(kies(SOORT_BRON, so.optString("bron")));
        b.append("; vorm ").append(kies(VORMEN, v.optString("vorm"))).append("; zijde ").append(kies(ZIJDEN, v.optString("zijde")));
        JSONObject ms = v.optJSONObject("ms");
        if (ms != null) {
            StringBuilder t = new StringBuilder();
            for (String k : new String[] { "strook", "gezicht", "tekst" }) { long n = getal(ms.opt(k), 600_000); if (n >= 0) t.append(t.length() == 0 ? "" : ", ").append(k).append(' ').append(n); }
            if (t.length() > 0) b.append("; ms ").append(t);
        }
        return b.toString();
    }
}
