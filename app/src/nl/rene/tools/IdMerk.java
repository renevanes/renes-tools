package nl.rene.tools;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Het watermerk van een ID-kopie (wens van Rene, 17-12-2026: aan of uit, en kleur, dikte, grootte, plek en richting).
 * Zuiver: alleen de keuzes en de meetkunde; IdCopy tekent het, de interface (idCopyMerkTeken in 67-id-kopie.js) rekent
 * het voorbeeld op dezelfde manier. Alleen vaste keuzes; een onbekende waarde weigert de hele kopie. Test: IdMerkTest.
 */
final class IdMerk {
    static final String[] KLEUREN = { "rood", "zwart", "grijs", "blauw", "wit" };
    static final int[][] RGB = { { 160, 25, 25 }, { 0, 0, 0 }, { 110, 110, 110 }, { 25, 60, 170 }, { 255, 255, 255 } };
    static final int[] DEKKINGEN = { 30, 50, 80 };
    static final String[] GROOTTES = { "klein", "normaal", "groot" };
    static final float[] FACTOR = { .7f, 1f, 1.4f };
    static final String[] DIKTES = { "dun", "normaal", "vet" };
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
    static IdMerk standaard() { return new IdMerk(true, 0, 80, 1, 2, 0, 0); }

    /** Uit het plan van de interface; zonder (een oudere interface) de standaard. */
    static IdMerk lees(JSONObject o) throws Exception {
        if (o == null) return standaard();
        boolean aan = o.optBoolean("aan", true);
        int dekking = o.optInt("dekking", 80); boolean ok = false; for (int d : DEKKINGEN) ok |= d == dekking;
        if (!ok) throw new Exception(Taal.T("Ongeldig watermerk"));
        return new IdMerk(aan, index(KLEUREN, o.optString("kleur", "rood")), dekking, index(GROOTTES, o.optString("grootte", "normaal")),
                index(DIKTES, o.optString("dikte", "vet")), index(PLEKKEN, o.optString("plek", "midden")), index(RICHTINGEN, o.optString("richting", "omhoog")));
    }

    private static int index(String[] lijst, String s) throws Exception {
        for (int i = 0; i < lijst.length; i++) if (lijst[i].equals(s)) return i;
        throw new Exception(Taal.T("Ongeldig watermerk"));
    }

    int argb() { int[] c = RGB[kleur]; return (Math.round(dekking * 2.55f) << 24) | (c[0] << 16) | (c[1] << 8) | c[2]; }
    float hoek() { return HOEK[richting]; }
    boolean herhaald() { return plek == 3; }

    /** De lettergrootte vóór het passen op de pagina. */
    float basis(int w, int h) { return Math.min(w, h) * .045f * FACTOR[grootte]; }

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
