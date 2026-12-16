package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Formuliervelden en annotaties plat maken, zodat een ingevuld formulier ondertekend kan worden. Alle waarden zijn verzonnen. */
public final class PdfPlatTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    /** Een PDF uit losse objecten (1 = catalogus), met een gewone xref-tabel. */
    static byte[] pdf(String... objs) {
        StringBuilder b = new StringBuilder("%PDF-1.7\n");
        List<Integer> offs = new ArrayList<>();
        for (int i = 0; i < objs.length; i++) {
            offs.add(b.toString().getBytes(StandardCharsets.ISO_8859_1).length);
            b.append(i + 1).append(" 0 obj\n").append(objs[i]).append("\nendobj\n");
        }
        int xref = b.toString().getBytes(StandardCharsets.ISO_8859_1).length;
        b.append("xref\n0 ").append(objs.length + 1).append("\n0000000000 65535 f \n");
        for (int o : offs) b.append(String.format(Locale.ROOT, "%010d 00000 n \n", o));
        b.append("trailer\n<< /Size ").append(objs.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        return b.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
    static String stream(String dict, String data) { return "<< " + dict + " /Length " + data.length() + " >>\nstream\n" + data + "\nendstream"; }
    static String inhoud(PdfSplit p, Object o) throws Exception {
        Object r = p.resolve(o);
        return r instanceof PdfSplit.Stream ? new String(((PdfSplit.Stream) r).raw(), StandardCharsets.ISO_8859_1) : "";
    }

    public static void main(String[] a) throws Exception {
        // ---------- geen annotaties: dezelfde bytes ----------
        byte[] leeg = pdf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>", stream("", "0 0 m 10 10 l S"));
        PdfPlat.Uitkomst u0 = PdfPlat.plat(leeg);
        check(u0.pdf == leeg && !u0.veranderd(), "zonder annotaties blijft de PDF zoals hij is");

        // ---------- ingevuld formulier: tekstvak met uiterlijk, veld zonder uiterlijk, vinkje, verborgen ----------
        String naam = "þÿ"; // BOM, waarde volgt in hex
        byte[] form = pdf(
                "<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [6 0 R 8 0 R] /NeedAppearances true /DA (/Helv 0 Tf 0 g) /DR << /Font << /Helv << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> >> >> >> >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 /Resources << >> >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Annots [5 0 R 6 0 R 8 0 R 10 0 R 11 0 R 13 0 R] /AA << /O << /S /JavaScript /JS (app.alert(1)) >> >> >>",
                stream("", "BT /F1 12 Tf 50 800 Td (Toestemming) Tj ET"),
                // 5: tekstvak (FreeText), half doorzichtig, uiterlijk zonder eigen /Resources
                "<< /Type /Annot /Subtype /FreeText /Rect [100 700 300 720] /AP << /N 7 0 R >> /F 4 /CA 0.5 >>",
                // 6: tekstveld zonder uiterlijk, waarde in UTF-16 (naam met een trema)
                "<< /Type /Annot /Subtype /Widget /FT /Tx /T (naam) /V <FEFF004A006F00EB006C> /DA (/Helv 10 Tf 0 0 1 rg) /Rect [100 600 300 620] >>",
                stream("/Type /XObject /BBox [0 0 200 20]", "0 0 1 rg 0 0 200 20 re f"),
                // 8: vinkje met twee standen, aangevinkt
                "<< /Type /Annot /Subtype /Widget /FT /Btn /T (ja) /V /Ja /AS /Ja /Rect [100 500 112 512] /AP << /N << /Ja 9 0 R /Off 12 0 R >> >> >>",
                stream("/Type /XObject /Subtype /Form /BBox [0 0 12 12]", "0 g 2 2 8 8 re f"),
                // 10: verborgen notitie, 11: een veld zonder waarde en zonder uiterlijk
                "<< /Type /Annot /Subtype /Square /Rect [0 0 50 50] /F 2 /AP << /N 9 0 R >> >>",
                "<< /Type /Annot /Subtype /Widget /FT /Tx /T (leeg) /Rect [100 400 300 420] >>",
                stream("/Type /XObject /Subtype /Form /BBox [0 0 12 12]", ""),
                // 13: wachtwoordveld met een waarde: nooit leesbaar
                "<< /Type /Annot /Subtype /Widget /FT /Tx /Ff 8192 /T (pw) /V (geheim123) /Rect [100 300 300 320] >>");
        PdfSplit bron = new PdfSplit(form);
        check(PdfPlat.heeftAnnotaties(bron), "het formulier heeft annotaties");
        boolean geweigerd = false;
        try { PdfOverlay.editableBox(bron, 0); } catch (java.io.IOException e) { geweigerd = true; }
        check(geweigerd, "zonder plat maken weigert de bewerker hem (zoals de melding van Rene)");

        PdfPlat.Uitkomst u = PdfPlat.plat(form);
        check(u.veranderd() && u.getekend == 3 && u.weg == 3, "drie getekend (tekstvak, veld, vinkje), drie weggelaten (verborgen, leeg, wachtwoord): " + u.getekend + "/" + u.weg);
        check(u.teksten.size() == 1 && "Joël".equals(u.teksten.get(0).tekst) && u.teksten.get(0).pagina == 0
                && u.teksten.get(0).rect[0] == 100 && u.teksten.get(0).rect[3] == 620, "ingevulde tekst met zijn plek (voor verbeteren); geen wachtwoord, geen vinkje");
        PdfSplit plat = new PdfSplit(u.pdf);
        check(plat.pageCount() == 1 && !PdfPlat.heeftAnnotaties(plat), "platte PDF: zelfde pagina, geen annotaties meer");
        PdfSplit.Dict cat = (PdfSplit.Dict) plat.resolve(plat.trailer.get("Root"));
        check(cat.get("AcroForm") == null, "geen formulier meer in de catalogus");
        PdfOverlay.Box box = PdfOverlay.editableBox(plat, 0);
        check(Math.abs(box.width() - 595) < .01 && Math.abs(box.height() - 842) < .01, "paginaformaat blijft (ook overgeërfd)");
        PdfOverlay.previous(plat);
        check(true, "de platte PDF is veilig verder te bewerken");

        List<?> contents = (List<?>) plat.resolve(plat.pages.get(0).get("Contents"));
        check(contents.size() == 3 && "q\n".equals(inhoud(plat, contents.get(0))), "inhoud: q, de oude inhoud, dan de velden");
        check(inhoud(plat, contents.get(1)).contains("(Toestemming) Tj"), "de oude pagina-inhoud blijft");
        String na = inhoud(plat, contents.get(2));
        check(na.startsWith("\nQ\n") && na.contains("/RTPlat0 Do") && na.contains("/RTPlat1 Do") && na.contains("/RTPlat2 Do"), "velden staan bovenop de pagina");
        check(na.contains("q /RTPlatGs0 gs 1.000000 0.000000 0.000000 1.000000 100.000000 700.000000 cm /RTPlat0 Do Q"), "tekstvak precies op zijn plek, half doorzichtig");
        check(!new String(u.pdf, StandardCharsets.ISO_8859_1).contains("geheim123"), "een wachtwoordveld komt niet in de PDF");
        check(plat.pages.get(0).get("AA") == null && !new String(u.pdf, StandardCharsets.ISO_8859_1).contains("app.alert"), "paginaacties vallen weg");
        PdfSplit.Dict xo = (PdfSplit.Dict) plat.resolve(((PdfSplit.Dict) plat.resolve(plat.pages.get(0).get("Resources"))).get("XObject"));
        PdfSplit.Stream tv = (PdfSplit.Stream) plat.resolve(xo.get("RTPlat0"));
        check(new PdfSplit.Name("Form").equals(tv.dict.get("Subtype")), "een uiterlijk zonder /Subtype wordt een formulier-XObject");
        Object tvRes = plat.resolve(tv.dict.get("Resources"));
        check(tvRes instanceof PdfSplit.Dict && ((PdfSplit.Dict) tvRes).get("Font") != null, "uiterlijk zonder /Resources krijgt de lettertypen van het formulier (/DR)");
        PdfSplit.Dict gsd = (PdfSplit.Dict) plat.resolve(((PdfSplit.Dict) plat.resolve(plat.pages.get(0).get("Resources"))).get("ExtGState"));
        check(gsd != null && gsd.get("RTPlatGs0") != null, "doorzichtigheid (/CA) blijft");
        String veld = new String(((PdfSplit.Stream) plat.resolve(xo.get("RTPlat1"))).raw(), StandardCharsets.ISO_8859_1);
        check(veld.contains("(Jo\\353l) Tj") && veld.contains("/Helv 10.000 Tf") && veld.contains("0 0 1 rg"), "veld zonder uiterlijk: de waarde, grootte en kleur uit /DA");
        check(inhoud(plat, xo.get("RTPlat2")).contains("8 8 re f"), "vinkje: de gekozen stand (/AS)");

        // ---------- daarna ondertekenen kan ----------
        int w = 60, h = Math.max(1, (int) Math.round(w * 842.0 / 595));
        int[] px = new int[w * h]; px[0] = 0xFF000000;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfOverlay.write(plat, Collections.singletonMap(0, new PdfOverlay.Image(w, h, px)), out);
        check(new PdfSplit(out.toByteArray()).pageCount() == 1, "een tekenlaag op de platte PDF");
        new File("build").mkdirs();
        Files.write(new File("build/pdfplat-formulier.pdf").toPath(), u.pdf);

        // ---------- plaats: BBox met Matrix naar Rect ----------
        double[] cm = PdfPlat.plaats(new double[]{10, 20, 110, 70}, new double[]{0, 0, 50, 100}, new double[]{0, 1, -1, 0, 0, 0});
        check(cm != null && Math.abs(cm[0] - 1) < 1e-9 && Math.abs(cm[3] - 1) < 1e-9 && Math.abs(cm[4] - 110) < 1e-9 && Math.abs(cm[5] - 20) < 1e-9, "gedraaid uiterlijk past in zijn rechthoek");
        check(PdfPlat.plaats(new double[]{0, 0, 10, 10}, new double[]{0, 0, 0, 10}, null) == null, "lege BBox: niet tekenen");

        // ---------- tekst ----------
        check("Joël".equals(PdfPlat.tekst(new byte[]{(byte) 0xFE, (byte) 0xFF, 0, 'J', 0, 'o', 0, (byte) 0xEB, 0, 'l'})), "UTF-16 met BOM");
        byte[] wa = PdfPlat.winAnsi("€ 5 中");
        check(wa[0] == (byte) 0x80 && wa[wa.length - 1] == '?', "euro naar WinAnsi, onbekend teken wordt ?");

        // ---------- /DA van buiten: snel, ook als hij gek is ----------
        StringBuilder cijfers = new StringBuilder("(/Helv 9 Tf ");
        for (int i = 0; i < 50_000; i++) cijfers.append('7');
        byte[] gek = pdf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 100 100] /Annots [<< /Subtype /Widget /FT /Tx /V (x) /DA " + cijfers + " 0 0 1 rg) /Rect [0 0 50 20] >>] >>");
        long t0 = System.nanoTime();
        PdfPlat.Uitkomst ug = PdfPlat.plat(gek);
        check(ug.getekend == 1 && (System.nanoTime() - t0) < 2_000_000_000L, "lange /DA: binnen een tel klaar");
        // /Annots als dict in plaats van een lijst: ook plat maken (anders weigert de bewerker)
        byte[] dict = pdf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 100 100] /Annots << /Subtype /Square >> >>");
        PdfPlat.Uitkomst ud = PdfPlat.plat(dict);
        PdfOverlay.editableBox(new PdfSplit(ud.pdf), 0);
        check(ud.pdf != dict && ud.veranderd(), "/Annots die geen lijst is: toch plat, daarna te bewerken");

        // ---------- een kapotte annotatielijst of te veel ----------
        StringBuilder veel = new StringBuilder("[");
        for (int i = 0; i < PdfPlat.MAX_ANNOTATIES + 1; i++) veel.append("<< /Subtype /Square /Rect [0 0 1 1] >> ");
        byte[] te = pdf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 100 100] /Annots " + veel + "] >>");
        boolean grens = false;
        try { PdfPlat.plat(te); } catch (java.io.IOException e) { grens = true; }
        check(grens, "te veel annotaties: weigeren");

        System.out.println(fails == 0 ? "PdfPlatTest: alles goed" : "PdfPlatTest: " + fails + " fout");
        if (fails > 0) System.exit(1);
    }
}
