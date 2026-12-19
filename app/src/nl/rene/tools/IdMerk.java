package nl.rene.tools;

import nl.rene.kern.Taal;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Het watermerk van een ID-kopie (wens van Rene, 17-12-2026: aan of uit, en kleur, dikte, grootte, plek en richting).
 * Zuiver: alleen de keuzes en de meetkunde; IdCopy tekent het, de interface (idCopyMerkTeken in 67-id-kopie.js) rekent
 * het voorbeeld op dezelfde manier. Kleur, plek en richting zijn vaste keuzes; dekking, grootte en dikte een getal binnen
 * vaste grenzen (wens van Rene, 17-12-2026: "nog dikker, nog groter, met een redelijk maximum"). Een waarde daarbuiten
 * weigert de hele kopie. Test: IdMerkTest.
 */
final class IdMerk {
    static final String[] KLEUREN = { "rood", "zwart", "grijs", "blauw", "wit" };
    static final int[][] RGB = { { 160, 25, 25 }, { 0, 0, 0 }, { 110, 110, 110 }, { 25, 60, 170 }, { 255, 255, 255 } };
    /** Dekking in procenten. */
    static final int MIN_DEKKING = 10, MAX_DEKKING = 100;
    /** Grootte in procenten van de gewone grootte (4,5% van de korte kant). */
    static final int MIN_GROOTTE = 50, MAX_GROOTTE = 300;
    /** Dikte 1 (dun) tot 10: 1 dun, 2-3 gewoon, 4-5 vet, daarboven vet met een rand eromheen. */
    static final int MIN_DIKTE = 1, MAX_DIKTE = 10;
    /** De oude keuzes (een interface van 1.398) als getal. */
    static final String[] GROOTTES = { "klein", "normaal", "groot" }; static final int[] GROOTTE_PCT = { 70, 100, 140 };
    static final String[] DIKTES = { "dun", "normaal", "vet" }; static final int[] DIKTE_NR = { 1, 3, 5 };
    static final String[] PLEKKEN = { "midden", "boven", "onder", "herhaald" };
    static final String[] RICHTINGEN = { "omhoog", "horizontaal", "omlaag", "verticaal" };
    static final float[] HOEK = { -25, 0, 25, -90 };
    /** Hooguit zoveel keer de tekst bij "herhaald" (een grote pagina met kleine letters). */
    static final int MAX_HERHAALD = 200;

    final boolean aan; final int kleur, dekking, grootte, dikte, plek, richting;

    private IdMerk(boolean aan, int kleur, int dekking, int grootte, int dikte, int plek, int richting) {
        this.aan = aan; this.kleur = kleur; this.dekking = dekking; this.grootte = grootte; this.dikte = dikte; this.plek = plek; this.richting = richting;
    }

    /** Zoals het watermerk altijd was: rood, 80%, normaal, vet, in het midden, schuin omhoog. */
    static IdMerk standaard() { return new IdMerk(true, 0, 80, 100, 5, 0, 0); }

    /** Uit het plan van de interface; zonder (een oudere interface) de standaard. */
    static IdMerk lees(JSONObject o) throws Exception {
        if (o == null) return standaard();
        boolean aan = o.optBoolean("aan", true);
        int dekking = getal(o, "dekking", 80, MIN_DEKKING, MAX_DEKKING, null, null);
        int grootte = getal(o, "grootte", 100, MIN_GROOTTE, MAX_GROOTTE, GROOTTES, GROOTTE_PCT);
        int dikte = getal(o, "dikte", 5, MIN_DIKTE, MAX_DIKTE, DIKTES, DIKTE_NR);
        return new IdMerk(aan, index(KLEUREN, o.optString("kleur", "rood")), dekking, grootte, dikte,
                index(PLEKKEN, o.optString("plek", "midden")), index(RICHTINGEN, o.optString("richting", "omhoog")));
    }

    /** Een heel getal binnen de grenzen, of een van de oude woorden; anders geweigerd. */
    private static int getal(JSONObject o, String k, int std, int min, int max, String[] woorden, int[] waarden) throws Exception {
        Object v = o.opt(k); if (v == null) return std;
        if (v instanceof String && woorden != null) return waarden[index(woorden, (String) v)];
        if (!(v instanceof Number)) throw new Exception(Taal.T("Ongeldig watermerk"));
        double d = ((Number) v).doubleValue();
        if (d != Math.rint(d) || d < min || d > max) throw new Exception(Taal.T("Ongeldig watermerk"));
        return (int) d;
    }

    private static int index(String[] lijst, String s) throws Exception {
        for (int i = 0; i < lijst.length; i++) if (lijst[i].equals(s)) return i;
        throw new Exception(Taal.T("Ongeldig watermerk"));
    }

    int argb() { int[] c = RGB[kleur]; return (Math.round(dekking * 2.55f) << 24) | (c[0] << 16) | (c[1] << 8) | c[2]; }
    float hoek() { return HOEK[richting]; }
    boolean herhaald() { return plek == 3; }

    /** De lettergrootte vóór het passen op de pagina. */
    float basis(int w, int h) { return Math.min(w, h) * .045f * grootte / 100f; }
    /** 0 dun, 1 gewoon, 2 vet (het lettertype). */
    int gewicht() { return dikte <= 1 ? 0 : dikte <= 3 ? 1 : 2; }
    /** De rand om de letters bij dikte 6 tot 10, als deel van de lettergrootte (0 = geen rand). */
    float rand() { return dikte <= 5 ? 0f : (dikte - 5) * .02f; }

    /** Kleiner als de langste regel (gemeten op grootte size) niet past in de richting van de tekst. */
    float pas(float size, float langste, int w, int h) {
        float lengte = (Math.abs(hoek()) > 45 ? h : w) * (herhaald() ? .8f : .9f);
        return Math.min(size, size * lengte / Math.max(1f, langste));
    }

    /** Waar de tekst komt: per keer het midden van het blok (blok = breedte en hoogte van alle regels, ongedraaid). */
    float[][] plekken(int w, int h, float blokB, float blokH) {
        if (plek == 1) return new float[][] { { w / 2f, h * .2f } };
        if (plek == 2) return new float[][] { { w / 2f, h * .8f } };
        if (!herhaald()) return new float[][] { { w / 2f, h / 2f } };
        double a = Math.toRadians(hoek()), cos = Math.cos(a), sin = Math.sin(a);
        float su = Math.max(1f, blokB * 1.25f), sv = Math.max(1f, blokH * 2.2f);
        float d = (float) Math.hypot(w, h) / 2f + Math.max(blokB, blokH);
        int nu = (int) Math.ceil(d / su), nv = (int) Math.ceil(d / sv);
        List<float[]> uit = new ArrayList<>();
        for (int j = -nv; j <= nv && uit.size() < MAX_HERHAALD; j++) {
            float schuif = (j & 1) == 0 ? 0 : su / 2f;
            for (int i = -nu - 1; i <= nu && uit.size() < MAX_HERHAALD; i++) {
                float u = i * su + schuif, v = j * sv;
                float x = (float) (w / 2f + u * cos - v * sin), y = (float) (h / 2f + u * sin + v * cos);
                if (x >= -blokB / 2 && x <= w + blokB / 2 && y >= -blokB / 2 && y <= h + blokB / 2) uit.add(new float[] { x, y });
            }
        }
        return uit.toArray(new float[0][]);
    }
}
