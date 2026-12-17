package nl.rene.tools;

import java.util.ArrayList;
import java.util.List;

/** Zoeken in gelezen woorden (de viewer, bij een scan of op Android ouder dan 15). Verzonnen tekst. */
public class PdfZoekTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static List<OcrIndeling.Woord> pagina() {
        List<OcrIndeling.Woord> ws = new ArrayList<>();
        // regel 1: "Factuur voor Café De Hoek,"
        ws.add(new OcrIndeling.Woord("Factuur", 10, 10, 80, 30, 1));
        ws.add(new OcrIndeling.Woord("voor", 90, 10, 130, 30, 1));
        ws.add(new OcrIndeling.Woord("Café", 140, 10, 190, 30, 1));
        ws.add(new OcrIndeling.Woord("De", 200, 10, 220, 30, 1));
        ws.add(new OcrIndeling.Woord("Hoek,", 230, 10, 280, 30, 1));
        // regel 2: "Hoek 12 betalen voor 1-1"
        ws.add(new OcrIndeling.Woord("Hoek", 10, 40, 60, 60, 2));
        ws.add(new OcrIndeling.Woord("12", 70, 40, 90, 60, 2));
        ws.add(new OcrIndeling.Woord("betalen", 100, 40, 170, 60, 2));
        ws.add(new OcrIndeling.Woord("voor", 180, 40, 220, 60, 2));
        return ws;
    }

    public static void main(String[] args) {
        List<OcrIndeling.Woord> p = pagina();
        check(PdfZoek.zoek(p, "cafe").size() == 1, "accenten en hoofdletters tellen niet mee");
        check(PdfZoek.zoek(p, "hoek").size() == 2, "leestekens tellen niet mee: twee keer Hoek");
        check(PdfZoek.zoek(p, "voor").size() == 2, "een woord op twee regels");
        check(PdfZoek.zoek(p, "oek").size() == 2, "een deel van een woord");
        List<PdfZoek.Treffer> t = PdfZoek.zoek(p, "de hoek hoek 12");
        check(t.size() == 1 && t.get(0).vlakken.size() == 2, "over de regel heen: één treffer met twee vlakken");
        int[] a = t.get(0).vlakken.get(0), b = t.get(0).vlakken.get(1);
        check(a[0] == 200 && a[2] == 280 && a[1] == 10 && b[0] == 10 && b[2] == 90 && b[1] == 40, "de vlakken omvatten precies de woorden");
        check(PdfZoek.zoek(p, "  Café   De ").size() == 1, "extra spaties in de vraag");
        check(PdfZoek.zoek(p, "hoek12").isEmpty(), "niet over de grens van twee woorden zonder spatie");
        check(PdfZoek.zoek(p, "").isEmpty() && PdfZoek.zoek(p, ",.").isEmpty(), "lege vraag of alleen leestekens: niets");
        check(PdfZoek.zoek(null, "x").isEmpty() && PdfZoek.zoek(new ArrayList<>(), "x").isEmpty(), "geen woorden: niets");
        List<OcrIndeling.Woord> veel = new ArrayList<>();
        for (int i = 0; i < 2000; i++) veel.add(new OcrIndeling.Woord("aa", i, 0, i + 1, 1, i / 10));
        check(PdfZoek.zoek(veel, "a").size() == PdfZoek.MAX_TREFFERS, "begrensd aantal treffers");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
