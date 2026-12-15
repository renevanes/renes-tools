package nl.rene.tools;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Documentlezer: elk formaat met een klein voorbeeld (verzonnen inhoud), herkennen, grenzen en veilig JSON. */
public class DocLezerTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static byte[] zip(String... namenEnInhoud) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (int i = 0; i + 1 < namenEnInhoud.length; i += 2) { z.putNextEntry(new ZipEntry(namenEnInhoud[i])); z.write(namenEnInhoud[i + 1].getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
        }
        return b.toByteArray();
    }
    static byte[] zipB(Map<String, byte[]> m) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) { for (Map.Entry<String, byte[]> e : m.entrySet()) { z.putNextEntry(new ZipEntry(e.getKey())); z.write(e.getValue()); z.closeEntry(); } }
        return b.toByteArray();
    }

    static String json(DocLezer.Uitkomst u) { return u.model.json((d, mime) -> "data:" + mime + ";base64," + DocTekst.base64(d)); }
    static String plat(DocLezer.Uitkomst u) { return u.model.platteTekst(); }
    static long tel(DocLezer.Uitkomst u, String soort) { return u.model.blokken.stream().filter(b -> b.soort.equals(soort)).count(); }

    static DocLezerBridge.Niveau niveau(String naam, int n) throws Exception {
        byte[] b = new byte[n]; java.util.Arrays.fill(b, (byte) 'a');
        return new DocLezerBridge.Niveau(naam, b, DocLezer.lees(naam, b));
    }

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R', 0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0};

    public static void main(String[] a) throws Exception {
        // ---------- Word ----------
        String W = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"";
        Map<String, byte[]> docx = new LinkedHashMap<>();
        docx.put("[Content_Types].xml", "<Types/>".getBytes(StandardCharsets.UTF_8));
        docx.put("word/document.xml", ("<w:document " + W + "><w:body>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Kop1\"/></w:pPr><w:r><w:t>Jaarplan 2027</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t xml:space=\"preserve\">Gewone tekst en </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>vet</w:t></w:r><w:r><w:rPr><w:b w:val=\"0\"/><w:i/></w:rPr><w:t> cursief</w:t></w:r></w:p>"
                + "<w:p><w:hyperlink r:id=\"rIdL\"><w:r><w:t>de website</w:t></w:r></w:hyperlink><w:hyperlink r:id=\"rIdJ\"><w:r><w:t>kwaad</w:t></w:r></w:hyperlink></w:p>"
                + "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr><w:r><w:t>Eerste punt</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"1\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr><w:r><w:t>Dieper punt</w:t></w:r></w:p>"
                + "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>A1</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>B1</w:t></w:r></w:p></w:tc></w:tr>"
                + "<w:tr><w:tc><w:p><w:r><w:t>A2</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>B2</w:t></w:r></w:p><w:p><w:r><w:t>regel 2</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
                + "<w:p><w:r><w:drawing><a:blip xmlns:a=\"x\" r:embed=\"rIdP\"/></w:drawing></w:r></w:p>"
                + "<w:p><w:del><w:r><w:delText>weg</w:delText></w:r></w:del><w:r><w:t>Na de wijziging</w:t></w:r></w:p>"
                + "</w:body></w:document>").getBytes(StandardCharsets.UTF_8));
        docx.put("word/styles.xml", ("<w:styles " + W + "><w:style w:styleId=\"Kop1\"><w:name w:val=\"heading 1\"/></w:style></w:styles>").getBytes(StandardCharsets.UTF_8));
        docx.put("word/numbering.xml", ("<w:numbering " + W + "><w:abstractNum w:abstractNumId=\"0\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"decimal\"/></w:lvl><w:lvl w:ilvl=\"1\"><w:numFmt w:val=\"bullet\"/></w:lvl></w:abstractNum><w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num></w:numbering>").getBytes(StandardCharsets.UTF_8));
        docx.put("word/_rels/document.xml.rels", ("<Relationships><Relationship Id=\"rIdL\" Target=\"https://voorbeeld.nl/info\" TargetMode=\"External\"/>"
                + "<Relationship Id=\"rIdJ\" Target=\"javascript:alert(1)\" TargetMode=\"External\"/><Relationship Id=\"rIdP\" Target=\"media/image1.png\"/></Relationships>").getBytes(StandardCharsets.UTF_8));
        docx.put("word/media/image1.png", PNG);
        DocLezer.Uitkomst u = DocLezer.lees("plan.docx", zipB(docx));
        String j = json(u);
        check("docx".equals(u.model.soort), "Word herkend aan de inhoud");
        check(u.model.blokken.get(0).soort.equals("kop") && u.model.blokken.get(0).n == 1 && DocModel.plat(u.model.blokken.get(0).runs).equals("Jaarplan 2027"), "Kop 1 uit de stijl");
        check(j.contains("{\"x\":\"vet\",\"b\":1}") && j.contains("{\"x\":\" cursief\",\"i\":1}"), "vet en cursief (b w:val=0 = uit): " + j.substring(0, Math.min(400, j.length())));
        check(j.contains("\"a\":\"https://voorbeeld.nl/info\"") && !j.contains("javascript"), "link alleen https, javascript: nooit");
        check(j.contains("{\"s\":\"li\",\"n\":0,\"o\":true") && j.contains("{\"s\":\"li\",\"n\":1,\"o\":false"), "lijst: genummerd en opsomming per niveau");
        check(tel(u, "tabel") == 1 && plat(u).contains("A1\tB1") && plat(u).contains("B2\nregel 2"), "tabel met twee alinea's in een cel");
        check(tel(u, "beeld") == 1 && j.contains("data:image/png;base64,"), "plaatje mee");
        check(!plat(u).contains("weg") && plat(u).contains("Na de wijziging"), "verwijderde tekst niet");

        // Opmaak van Word (wens van Rene, 14-12-2026: niet alleen de tekst, ook hoe het eruitziet)
        Map<String, byte[]> op = new LinkedHashMap<>();
        op.put("word/document.xml", ("<w:document " + W + " xmlns:mc=\"m\" xmlns:wp=\"p\"><w:body>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Titel\"/><w:jc w:val=\"center\"/></w:pPr><w:r><w:t>Nieuwsbrief</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/><w:spacing w:before=\"240\" w:after=\"0\"/><w:shd w:fill=\"EEEEEE\"/><w:rPr><w:sz w:val=\"80\"/></w:rPr></w:pPr>"
                + "<w:r><w:rPr><w:color w:val=\"C00000\"/><w:sz w:val=\"28\"/></w:rPr><w:t>rood groot</w:t></w:r>"
                + "<w:r><w:rPr><w:highlight w:val=\"yellow\"/><w:vertAlign w:val=\"superscript\"/></w:rPr><w:t>geel</w:t></w:r>"
                + "<w:r><w:rPr><w:color w:val=\"auto\"/><w:rFonts w:ascii=\"Courier New\"/></w:rPr><w:t>vast</w:t></w:r>"
                + "<w:r><w:rPr><w:color w:val=\"zz&quot;;x\"/></w:rPr><w:t>boos</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Lijst\"/><w:pPrChange><w:pPr><w:pStyle w:val=\"Titel\"/><w:jc w:val=\"right\"/></w:pPr></w:pPrChange></w:pPr><w:r><w:rPr><w:color w:val=\"00B050\"/><w:rPrChange><w:rPr><w:color w:val=\"7030A0\"/></w:rPr></w:rPrChange></w:rPr><w:t>punt een</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Lijst\"/></w:pPr><w:r><w:t>punt twee</w:t></w:r></w:p>"
                + "<w:p/><w:p/><w:p/><w:p/>"
                + "<w:p><w:r><mc:AlternateContent><mc:Choice><w:drawing><wp:inline><wp:extent cx=\"1270000\" cy=\"10\"/><a:blip xmlns:a=\"x\" r:embed=\"rIdP\"/></wp:inline></w:drawing></mc:Choice>"
                + "<mc:Fallback><w:pict><w:txbxContent><w:p><w:r><w:t>dubbel</w:t></w:r></w:p></w:txbxContent></w:pict></mc:Fallback></mc:AlternateContent></w:r></w:p>"
                + "<w:tbl><w:tr><w:tc><w:tcPr><w:shd w:fill=\"1F4E79\"/></w:tcPr><w:p><w:r><w:rPr><w:color w:val=\"FFFFFF\"/></w:rPr><w:t>Wit op blauw</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
                + "<w:sectPr><w:pgSz w:w=\"11906\"/><w:pgMar w:left=\"1440\" w:right=\"1440\"/></w:sectPr></w:body></w:document>").getBytes(StandardCharsets.UTF_8));
        op.put("word/styles.xml", ("<w:styles " + W + "><w:docDefaults><w:rPrDefault><w:rPr><w:sz w:val=\"22\"/><w:rFonts w:ascii=\"Calibri\"/></w:rPr></w:rPrDefault>"
                + "<w:pPrDefault><w:pPr><w:spacing w:after=\"160\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Standaard\"><w:name w:val=\"Normal\"/></w:style>"
                + "<w:style w:type=\"paragraph\" w:styleId=\"Titel\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Standaard\"/><w:rPr><w:sz w:val=\"56\"/><w:color w:val=\"2F5496\"/></w:rPr></w:style>"
                + "<w:style w:type=\"paragraph\" w:styleId=\"Lijst\"><w:basedOn w:val=\"Standaard\"/><w:pPr><w:contextualSpacing/></w:pPr></w:style>"
                + "<w:style w:type=\"paragraph\" w:styleId=\"Kring\"><w:basedOn w:val=\"Kring\"/></w:style></w:styles>").getBytes(StandardCharsets.UTF_8));
        op.put("word/_rels/document.xml.rels", "<Relationships><Relationship Id=\"rIdP\" Target=\"media/image1.png\"/></Relationships>".getBytes(StandardCharsets.UTF_8));
        op.put("word/media/image1.png", PNG);
        u = DocLezer.lees("brief.docx", zipB(op));
        j = json(u);
        check(j.contains("\"pagina\":true,\"basis\":11,\"breedte\":451.5"), "Word: als pagina, gewone tekst 11 pt, tekstbreedte uit de pagina: " + j.substring(0, Math.min(200, j.length())));
        check(j.contains("{\"s\":\"kop\",\"n\":1,\"t\":[{\"x\":\"Nieuwsbrief\",\"z\":28,\"c\":\"2F5496\"}],\"j\":\"c\",\"na\":8}"), "titel: grootte en kleur uit de stijl (met basedOn), gecentreerd: " + j);
        check(j.contains("{\"x\":\"rood groot\",\"z\":14,\"c\":\"C00000\"}") && j.contains("{\"x\":\"geel\",\"h\":\"FFFF00\",\"v\":1}")
                && j.contains("{\"x\":\"vast\",\"f\":\"mono\"}") && j.contains("\"boos\"") && !j.contains("zz"), "kleur, grootte, markering, hoog gezet, letter; een rare kleur valt weg");
        check(j.contains("\"il\":36,\"fi\":-18,\"vb\":12,\"bg\":\"EEEEEE\""), "inspringen, ruimte ervoor (erna 0) en achtergrond van de alinea: " + j);
        check(j.contains("{\"s\":\"p\",\"t\":[{\"x\":\"punt een\",\"c\":\"00B050\"}]}") && j.contains("{\"s\":\"p\",\"t\":[\"punt twee\"],\"na\":8}") && !j.contains("7030A0"),
                "bijgehouden wijziging: de opmaak van nu, niet die van ervoor; tussen alinea's met dezelfde stijl (contextualSpacing) geen ruimte: " + j);
        check(tel(u, "wit") == 2, "lege alinea's: hooguit twee witregels");
        check(!plat(u).contains("dubbel") && j.contains("\"w\":100"), "AlternateContent: alleen de eerste keuze; plaatje met zijn breedte");
        check(j.contains("\"bg\":[[\"1F4E79\"]]") && j.contains("{\"x\":\"Wit op blauw\",\"c\":\"FFFFFF\"}"), "tabelcel met achtergrond");

        // Een DOCTYPE met eigen entiteiten wordt nooit gelezen
        Map<String, byte[]> boos = new LinkedHashMap<>(docx);
        boos.put("word/document.xml", "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY a \"aaaa\"><!ENTITY b \"&a;&a;&a;&a;\">]><w:document><w:body><w:p><w:r><w:t>&b;</w:t></w:r></w:p></w:body></w:document>".getBytes(StandardCharsets.UTF_8));
        boolean geweigerd = false;
        try { DocLezer.lees("x.docx", zipB(boos)); } catch (Exception e) { geweigerd = true; }
        check(geweigerd, "DOCTYPE met entiteiten geweigerd");

        // ---------- Excel ----------
        Map<String, byte[]> xlsx = new LinkedHashMap<>();
        xlsx.put("xl/workbook.xml", "<workbook><workbookPr/><sheets><sheet name=\"Uitgaven\" sheetId=\"1\" r:id=\"rId1\"/><sheet name=\"Geheim\" sheetId=\"2\" state=\"hidden\" r:id=\"rId2\"/><sheet name=\"Tweede\" sheetId=\"3\" r:id=\"rId3\"/></sheets></workbook>".getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Target=\"worksheets/sheet2.xml\"/><Relationship Id=\"rId3\" Target=\"/xl/worksheets/sheet3.xml\"/></Relationships>".getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/sharedStrings.xml", "<sst><si><t>Datum</t></si><si><r><t>Be</t></r><r><t>drag</t></r><rPh><t>X</t></rPh></si></sst>".getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/styles.xml", "<styleSheet><numFmts><numFmt numFmtId=\"164\" formatCode=\"[Red]&quot;dag&quot; d-m-yyyy\"/></numFmts><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/><xf numFmtId=\"164\"/></cellXfs></styleSheet>".getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/worksheets/sheet1.xml", ("<worksheet><sheetData>"
                + "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row>"
                + "<row r=\"2\"><c r=\"A2\" s=\"1\"><v>46387</v></c><c r=\"B2\"><v>12.300000000000001</v></c><c r=\"D2\" t=\"b\"><v>1</v></c></row>"
                + "<row r=\"3\"><c r=\"A3\" s=\"2\"><v>46388.5</v></c><c r=\"B3\" t=\"inlineStr\"><is><t>los</t></is></c></row>"
                + "</sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/worksheets/sheet2.xml", "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>verborgen</t></is></c></row></sheetData></worksheet>".getBytes(StandardCharsets.UTF_8));
        xlsx.put("xl/worksheets/sheet3.xml", "<worksheet><sheetData><row r=\"5\"><c r=\"C5\"><v>7</v></c></row></sheetData></worksheet>".getBytes(StandardCharsets.UTF_8));
        u = DocLezer.lees("budget.xlsx", zipB(xlsx));
        String p = plat(u);
        check("xlsx".equals(u.model.soort) && p.contains("Uitgaven") && p.contains("Tweede"), "Excel: bladen als kopjes: " + p);
        check(p.contains("Datum\tBedrag") && p.contains("2026-12-31\t12.3\t\tWAAR"), "gedeelde teksten, datum, getal netjes, waar/onwaar: " + p);
        check(p.contains("2027-01-01 12:00\tlos"), "eigen datumnotatie met tijd, tekst in de cel");
        check(!p.contains("verborgen"), "verborgen blad niet");
        check(DocOoxml.kolom("AB12") == 27 && DocOoxml.getal("0.1000000000000000055") .equals("0.1") && DocOoxml.getal("1E+3").equals("1000"), "kolommen en getallen");

        // ---------- PowerPoint ----------
        Map<String, byte[]> pptx = new LinkedHashMap<>();
        pptx.put("ppt/presentation.xml", "<p:presentation><p:sldIdLst><p:sldId r:id=\"rId2\"/><p:sldId r:id=\"rId1\"/></p:sldIdLst></p:presentation>".getBytes(StandardCharsets.UTF_8));
        pptx.put("ppt/_rels/presentation.xml.rels", "<Relationships><Relationship Id=\"rId1\" Target=\"slides/slide2.xml\"/><Relationship Id=\"rId2\" Target=\"slides/slide1.xml\"/></Relationships>".getBytes(StandardCharsets.UTF_8));
        pptx.put("ppt/slides/slide1.xml", "<p:sld><p:sp><p:nvSpPr><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Welkom</a:t></a:r></a:p></p:txBody></p:sp><p:sp><p:txBody><a:p><a:pPr lvl=\"1\"/><a:r><a:rPr b=\"1\"/><a:t>Belangrijk punt</a:t></a:r></a:p></p:txBody></p:sp></p:sld>".getBytes(StandardCharsets.UTF_8));
        pptx.put("ppt/slides/_rels/slide1.xml.rels", "<Relationships><Relationship Id=\"rN\" Target=\"../notesSlides/notesSlide1.xml\"/></Relationships>".getBytes(StandardCharsets.UTF_8));
        pptx.put("ppt/notesSlides/notesSlide1.xml", "<p:notes><p:sp><p:nvSpPr><p:nvPr><p:ph type=\"sldImg\"/></p:nvPr></p:nvSpPr></p:sp><p:sp><p:nvSpPr><p:nvPr><p:ph type=\"body\"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Niet vergeten</a:t></a:r></a:p></p:txBody></p:sp></p:notes>".getBytes(StandardCharsets.UTF_8));
        pptx.put("ppt/slides/slide2.xml", "<p:sld><p:sp><p:txBody><a:p><a:r><a:t>Tweede dia</a:t></a:r></a:p></p:txBody></p:sp></p:sld>".getBytes(StandardCharsets.UTF_8));
        u = DocLezer.lees("praatje.pptx", zipB(pptx));
        p = plat(u);
        check(p.indexOf("Dia 1") < p.indexOf("Welkom") && p.indexOf("Welkom") < p.indexOf("Dia 2") && p.indexOf("Dia 2") < p.indexOf("Tweede dia"), "dia's in de volgorde van de presentatie: " + p);
        check(u.model.blokken.stream().anyMatch(b -> b.soort.equals("kop") && DocModel.plat(b.runs).equals("Welkom")), "titel = kop");
        check(p.contains("Notities: Niet vergeten"), "notities bij de dia");

        // ---------- OpenDocument ----------
        String odt = "<office:document-content><office:automatic-styles><style:style style:name=\"T1\"><style:text-properties fo:font-weight=\"bold\"/></style:style></office:automatic-styles>"
                + "<office:body><office:text><text:h text:outline-level=\"2\">Hoofdstuk</text:h><text:p>Een <text:span text:style-name=\"T1\">vet</text:span> woord<text:s text:c=\"2\"/>en <text:a xlink:href=\"https://odf.example/\">link</text:a></text:p>"
                + "<text:list><text:list-item><text:p>Punt een</text:p></text:list-item></text:list>"
                + "<table:table table:name=\"T\"><table:table-row><table:table-cell><text:p>x</text:p></table:table-cell><table:table-cell table:number-columns-repeated=\"3\"><text:p>y</text:p></table:table-cell></table:table-row>"
                + "<table:table-row table:number-rows-repeated=\"1048000\"><table:table-cell table:number-columns-repeated=\"16384\"/></table:table-row></table:table>"
                + "</office:text></office:body></office:document-content>";
        u = DocLezer.lees("brief.odt", zip("mimetype", "application/vnd.oasis.opendocument.text", "content.xml", odt));
        j = json(u); p = plat(u);
        check("odt".equals(u.model.soort) && j.contains("{\"s\":\"kop\",\"n\":2,\"t\":[\"Hoofdstuk\"]}"), "ODT: kop met niveau");
        check(j.contains("{\"x\":\"vet\",\"b\":1}") && p.contains("woord  en link") && j.contains("\"a\":\"https://odf.example/\""), "vet uit de automatische stijl, spaties, link: " + p);
        check(j.contains("{\"s\":\"li\"") && p.contains("x\ty\ty\ty"), "lijst en herhaalde cellen (begrensd, lege rijen weg): " + p);
        String ods = "<office:document-content><office:body><office:spreadsheet><table:table table:name=\"Blad A\"><table:table-row><table:table-cell office:value-type=\"float\"><text:p>3</text:p></table:table-cell></table:table-row></table:table></office:spreadsheet></office:body></office:document-content>";
        u = DocLezer.lees("som.ods", zip("mimetype", "application/vnd.oasis.opendocument.spreadsheet", "content.xml", ods));
        check(plat(u).startsWith("Blad A") && plat(u).contains("3"), "ODS: blad met naam");

        // ---------- RTF ----------
        String rtf = "{\\rtf1\\ansi\\ansicpg1252{\\fonttbl{\\f0 Arial;}}{\\colortbl;\\red0\\green0\\blue0;}{\\*\\generator Iets;}\\pard Caf\\'e9 {\\b vet} en {\\i cursief}\\par Tweede \\u8364? regel\\line nieuw\\par"
                + "\\trowd\\intbl een\\cell twee\\cell\\row\\pard Na de tabel\\par}";
        u = DocLezer.lees("oud.rtf", rtf.getBytes(StandardCharsets.ISO_8859_1));
        j = json(u); p = plat(u);
        check("rtf".equals(u.model.soort) && p.startsWith("Café vet en cursief"), "RTF: tekens uit de codepagina, lettertypen weg: " + p);
        check(j.contains("{\"x\":\"vet\",\"b\":1}") && j.contains("{\"x\":\"cursief\",\"i\":1}"), "RTF: vet en cursief");
        check(p.contains("Tweede € regel\nnieuw") && !p.contains("Iets") && !p.contains("Arial"), "RTF: \\u, regels, bestemmingen overgeslagen");
        check(p.contains("een\ttwee") && p.indexOf("een\ttwee") < p.indexOf("Na de tabel"), "RTF: tabel voor de tekst erna: " + p);

        // ---------- tekst ----------
        u = DocLezer.lees("lees.md", "# Titel\n\nTekst met **vet** en *schuin* en [link](https://md.example) en [boos](javascript:x)\n\n- een\n  - twee\n1. eerste\n\n```\ncode  blijft\n```\n\n| a | b |\n|---|---|\n| 1 | 2 |\n".getBytes(StandardCharsets.UTF_8));
        j = json(u); p = plat(u);
        check(j.contains("{\"s\":\"kop\",\"n\":1,\"t\":[\"Titel\"]}") && j.contains("{\"x\":\"vet\",\"b\":1}") && j.contains("{\"x\":\"schuin\",\"i\":1}"), "Markdown: kop, vet, cursief");
        check(j.contains("\"a\":\"https://md.example\"") && !j.contains("javascript"), "Markdown: alleen veilige links");
        check(j.contains("{\"s\":\"li\",\"n\":1,\"o\":false") && j.contains("\"o\":true") && j.contains("{\"s\":\"pre\",\"x\":\"code  blijft\"}") && p.contains("1\t2"), "Markdown: lijsten, code en tabel");
        u = DocLezer.lees("lijst.csv", "naam;bedrag\n\"de Vries; Jan\";\"12,50\"\n\"met \"\"aanhalingstekens\"\"\";3\n".getBytes(StandardCharsets.UTF_8));
        p = plat(u);
        check(p.contains("naam\tbedrag") && p.contains("de Vries; Jan\t12,50") && p.contains("met \"aanhalingstekens\"\t3"), "CSV met puntkomma en aanhalingstekens: " + p);
        u = DocLezer.lees("gegevens.json", "{\"a\":[1,2],\"b\":{\"c\":\"x,y\"}}".getBytes(StandardCharsets.UTF_8));
        check(plat(u).contains("\"a\": [\n    1,\n    2\n  ]") && plat(u).contains("\"c\": \"x,y\""), "JSON ingesprongen: " + plat(u));
        u = DocLezer.lees("oud.txt", "Café in Windows".getBytes("windows-1252"));
        check(plat(u).equals("Café in Windows"), "tekst in Windows-1252 herkend");
        u = DocLezer.lees("pagina.html", ("<html><head><title>T</title><style>p{color:red}</style><script>alert('x')</script></head><body><h2>Kop</h2><p>Een <b>vet</b> <a href=\"javascript:x\">boos</a> <a href=\"https://ok.example\">goed</a></p>"
                + "<img src=\"https://spion.example/p.gif\" alt=\"pixel\"><ul><li>a</li><li>b<ol><li>c</li></ol></li></ul><table><tr><th>k1</th><th>k2</th></tr><tr><td>v1</td><td>v2</td></tr></table><p>&eacute;&amp;&lt;</p></body></html>").getBytes(StandardCharsets.UTF_8));
        j = json(u); p = plat(u);
        check(!p.contains("alert") && !p.contains("color") && !j.contains("javascript") && j.contains("\"a\":\"https://ok.example\""), "HTML: geen script of stijl, alleen veilige links");
        check(!j.contains("spion.example") && p.contains("[pixel]"), "HTML: geen plaatjes van internet");
        check(p.contains("k1\tk2") && p.contains("v1\tv2") && p.contains("é&<") && j.contains("\"n\":1,\"o\":true"), "HTML: tabel, tekens, lijst in een lijst: " + p);
        check(j.contains("\\u003c") && !j.contains("é&<"), "JSON zonder < > & (veilig in de pagina)");

        // ---------- e-mail ----------
        String eml = "From: =?UTF-8?B?Sm9zw6k=?= <jose@voorbeeld.nl>\r\nTo: rene@voorbeeld.nl\r\nSubject: =?iso-8859-1?Q?Caf=E9_morgen?=\r\nDate: Tue, 1 Dec 2026 10:00:00 +0100\r\nMIME-Version: 1.0\r\n"
                + "Content-Type: multipart/mixed; boundary=\"XX\"\r\n\r\npreambule\r\n--XX\r\nContent-Type: multipart/alternative; boundary=\"YY\"\r\n\r\n--YY\r\nContent-Type: text/plain; charset=utf-8\r\n\r\nPlatte versie\r\n--YY\r\n"
                + "Content-Type: text/html; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n<p>Hallo <b>Ren=C3=A9</b>, tot =\r\nmorgen</p><img src=3D\"cid:logo1\">\r\n--YY--\r\n--XX\r\nContent-Type: image/png\r\nContent-ID: <logo1>\r\nContent-Transfer-Encoding: base64\r\n\r\n" + DocTekst.base64(PNG) + "\r\n"
                + "--XX\r\nContent-Type: application/pdf; name=\"factuur.pdf\"\r\nContent-Disposition: attachment; filename=\"factuur.pdf\"\r\nContent-Transfer-Encoding: base64\r\n\r\n" + DocTekst.base64("%PDF-1.4 x".getBytes(StandardCharsets.UTF_8)) + "\r\n--XX--\r\n";
        u = DocLezer.lees("bericht.eml", eml.getBytes(StandardCharsets.ISO_8859_1));
        j = json(u); p = plat(u);
        check("eml".equals(u.model.soort) && "Café morgen".equals(u.model.titel) && p.contains("Van: José <jose@voorbeeld.nl>"), "e-mail: koppen gedecodeerd: " + p);
        check(p.contains("Hallo René, tot morgen") && !p.contains("Platte versie"), "e-mail: html-versie, quoted-printable");
        check(tel(u, "beeld") == 1 && u.bijlagen.size() == 1 && "factuur.pdf".equals(u.bijlagen.get(0).naam) && new String(u.bijlagen.get(0).data, StandardCharsets.UTF_8).startsWith("%PDF"), "e-mail: cid-plaatje en bijlage");
        check("eml".equals(DocLezer.soort("zonder-naam", ("Received: x\nFrom: a\nTo: b\nSubject: c\n\nhoi").getBytes(StandardCharsets.UTF_8))), "e-mail herkend zonder .eml");

        // ---------- zip ----------
        byte[] z = zip("map/een.txt", "inhoud een", "twee.md", "# twee");
        u = DocLezer.lees("archief.zip", z);
        check("zip".equals(u.model.soort) && tel(u, "bestand") == 2 && "inhoud een".equals(new String(DocXml.item(z, 0, 1000), StandardCharsets.UTF_8)), "zip: lijst en een bestand eruit");
        check(DocXml.item(z, 0, 3) == null, "zip: te groot bestand niet uitgepakt");
        byte[] nullen = new byte[3_000_000];
        Map<String, byte[]> bom = new LinkedHashMap<>(); bom.put("word/document.xml", nullen); bom.put("[Content_Types].xml", new byte[1]);
        Map<String, byte[]> uit = DocXml.zip(zipB(bom), n -> true, 1_000_000, 10_000_000);
        check(!uit.containsKey("word/document.xml"), "zip-bom: te groot item valt weg");
        geweigerd = false;
        try { DocXml.zip(zipB(bom), n -> true, 5_000_000, 1_000_000); } catch (DocXml.Fout e) { geweigerd = true; }
        check(geweigerd, "zip-bom: samen te groot = stoppen");
        check(DocXml.inhoud(zipB(bom), 100, 4_000_000).size() == 2, "zip: overgeslagen bestanden tellen binnen de grens");
        check(DocXml.inhoud(zipB(bom), 100, 1_000_000).size() == 1, "zip: lijst stopt bij de grens (ook wat overgeslagen wordt telt mee)");
        geweigerd = false;
        try { DocXml.item(zipB(bom), 1, 1_000_000); } catch (DocXml.Fout e) { geweigerd = true; }
        check(DocXml.MAX_DOORLOOP >= 100_000_000 && !geweigerd, "zip: een gewoon archief past ruim binnen de grens");
        {
            // een tekst die doorloopt in een leeg stuk aan het eind van het bestand
            byte[] b = {5, 0, 0, 'a', 'b'};
            List<int[]> stukken = new ArrayList<>(); stukken.add(new int[]{0, 5}); stukken.add(new int[]{5, 5});
            List<String> sst = new ArrayList<>();
            boolean ok = true;
            try { DocOud.sstLezen(b, stukken, 1, sst); } catch (RuntimeException e) { ok = false; }
            check(ok && sst.size() == 1 && "ab".equals(sst.get(0)), "Excel 97: tekst die doorloopt in een leeg stuk aan het eind");
        }

        // ---------- oude Office-bestanden (CFB) ----------
        Cfb c = new Cfb();
        String woord = "Titel\rTweede alinea\rcel1\u0007cel2\u0007\u0007Na tabel\r\u0013 HYPERLINK x \u0014zichtbaar\u0015\r";
        byte[] wd = new byte[0x800 + woord.length() * 2];
        put16(wd, 0, 0xA5EC); put16(wd, 0x0A, 0x0200); put32(wd, 0x4C, woord.length()); put32(wd, 0x1A2, 0); put32(wd, 0x1A6, 21);
        for (int k = 0; k < woord.length(); k++) put16(wd, 0x800 + k * 2, woord.charAt(k));
        byte[] tbl = new byte[21];
        tbl[0] = 2; put32(tbl, 1, 16); put32(tbl, 5, 0); put32(tbl, 9, woord.length()); put16(tbl, 13, 0); put32(tbl, 15, 0x800);
        c.stroom("WordDocument", wd); c.stroom("1Table", tbl);
        u = DocLezer.lees("oud.doc", c.bytes());
        p = plat(u);
        check("doc".equals(u.model.soort) && p.startsWith("Titel\n\nTweede alinea") && p.contains("cel1\tcel2") && p.contains("Na tabel") && p.contains("zichtbaar") && !p.contains("HYPERLINK"), "Word 97: alinea's, tabel, velden: " + p.replace("\n", "|"));

        ByteArrayOutputStream wb = new ByteArrayOutputStream();
        rec(wb, 0x0809, new byte[16]);
        byte[] bs = new byte[8 + 5]; bs[6] = 5; bs[7] = 0; System.arraycopy("Blad1".getBytes(StandardCharsets.ISO_8859_1), 0, bs, 8, 5); rec(wb, 0x0085, bs);
        // SST: "Naam" en "Lange tekst" die in een CONTINUE doorloopt (daar 16-bits verder)
        ByteArrayOutputStream sst = new ByteArrayOutputStream();
        sst.write(new byte[]{2, 0, 0, 0, 2, 0, 0, 0});
        sst.write(new byte[]{4, 0, 0}); sst.write("Naam".getBytes(StandardCharsets.ISO_8859_1));
        sst.write(new byte[]{11, 0, 0}); sst.write("Lange".getBytes(StandardCharsets.ISO_8859_1));
        rec(wb, 0x00FC, sst.toByteArray());
        ByteArrayOutputStream cont = new ByteArrayOutputStream(); cont.write(1); for (char ch : " tëkst".toCharArray()) { cont.write(ch & 0xff); cont.write(ch >> 8); }
        rec(wb, 0x003C, cont.toByteArray());
        rec(wb, 0x000A, new byte[0]);
        rec(wb, 0x0809, new byte[16]);
        byte[] ls = new byte[10]; put16(ls, 0, 0); put16(ls, 2, 0); put32(ls, 6, 1); rec(wb, 0x00FD, ls);
        byte[] nr = new byte[14]; put16(nr, 0, 0); put16(nr, 2, 1); long bits = Double.doubleToLongBits(3.5); put32(nr, 6, (int) bits); put32(nr, 10, (int) (bits >>> 32)); rec(wb, 0x0203, nr);
        byte[] rk = new byte[10]; put16(rk, 0, 1); put16(rk, 2, 0); put32(rk, 6, (42 << 2) | 2); rec(wb, 0x027E, rk);
        rec(wb, 0x000A, new byte[0]);
        c = new Cfb(); c.stroom("Workbook", wb.toByteArray());
        u = DocLezer.lees("oud.xls", c.bytes());
        p = plat(u);
        check("xls".equals(u.model.soort) && p.contains("Lange tëkst\t3.5") && p.contains("42"), "Excel 97: gedeelde tekst over CONTINUE heen, getal, RK: " + p.replace("\n", "|"));

        ByteArrayOutputStream pp = new ByteArrayOutputStream();
        ByteArrayOutputStream lijst = new ByteArrayOutputStream();
        atom(lijst, 0, 0x03F3, new byte[20]);
        atom(lijst, 0, 0x0F9F, new byte[]{0, 0, 0, 0});
        atom(lijst, 0, 0x0FA0, "Titel dia".getBytes(StandardCharsets.UTF_16LE));
        atom(lijst, 0, 0x0F9F, new byte[]{1, 0, 0, 0});
        atom(lijst, 0, 0x0FA8, "Inhoud\rregel".getBytes(StandardCharsets.ISO_8859_1));
        atom(pp, 0x0F, 0x0FF0, lijst.toByteArray());
        c = new Cfb(); c.stroom("PowerPoint Document", pp.toByteArray());
        u = DocLezer.lees("oud.ppt", c.bytes());
        p = plat(u);
        check("ppt".equals(u.model.soort) && p.startsWith("Dia 1\n\nTitel dia\n\nInhoud\nregel"), "PowerPoint 97: dia, titel en tekst: " + p.replace("\n", "|"));

        c = new Cfb();
        c.stroom("__substg1.0_0037001F", "Overleg dinsdag".getBytes(StandardCharsets.UTF_16LE));
        c.stroom("__substg1.0_0C1A001F", "Jan Jansen".getBytes(StandardCharsets.UTF_16LE));
        c.stroom("__substg1.0_1000001F", "Tot dan.\n\nGroet".getBytes(StandardCharsets.UTF_16LE));
        c.map("__attach_version1.0_#00000000");
        c.stroom("__attach_version1.0_#00000000/__substg1.0_3707001F", "agenda.txt".getBytes(StandardCharsets.UTF_16LE));
        c.stroom("__attach_version1.0_#00000000/__substg1.0_37010102", "punt 1".getBytes(StandardCharsets.UTF_8));
        u = DocLezer.lees("bericht.msg", c.bytes());
        p = plat(u);
        check("msg".equals(u.model.soort) && "Overleg dinsdag".equals(u.model.titel) && p.contains("Van: Jan Jansen") && p.contains("Tot dan."), "Outlook .msg: onderwerp, afzender, tekst: " + p.replace("\n", "|"));
        check(u.bijlagen.size() == 1 && "agenda.txt".equals(u.bijlagen.get(0).naam) && "punt 1".equals(new String(u.bijlagen.get(0).data, StandardCharsets.UTF_8)), "Outlook .msg: bijlage (kleine streams uit de ministroom)");

        // ---------- herkennen ----------
        check("pdf".equals(DocLezer.soort("x.bin", "%PDF-1.7".getBytes(StandardCharsets.ISO_8859_1))) && "beeld".equals(DocLezer.soort("foto", PNG)), "PDF en plaatje gaan naar de viewer");
        check("media".equals(DocLezer.soort("lied.mp3", new byte[20])) && "media".equals(DocLezer.soort("x", "ID3\u0004\0\0\0\0\0\0\0\0".getBytes(StandardCharsets.ISO_8859_1))), "audio herkend");
        check("".equals(DocLezer.soort("x.exe", new byte[]{'M', 'Z', 0, 0, 1, 2, 3, 0})), "onbekend binair = niet te openen");
        geweigerd = false;
        try { DocLezer.lees("x.exe", new byte[]{'M', 'Z', 0, 0, 1, 2, 3, 0}); } catch (DocXml.Fout e) { geweigerd = true; }
        check(geweigerd, "onbekend: nette melding");
        check(DocModel.link("JavaScript:alert(1)").isEmpty() && DocModel.link("https://a.nl/x").equals("https://a.nl/x") && DocModel.link("data:text/html,x").isEmpty(), "links: alleen http(s) en mailto");

        // ---------- grenzen ----------
        StringBuilder groot = new StringBuilder();
        for (int k = 0; k < 70_000; k++) groot.append("regel ").append(k).append("\n\n");
        u = DocLezer.lees("lang.txt", groot.toString().getBytes(StandardCharsets.UTF_8));
        check(u.model.blokken.size() <= DocModel.MAX_BLOKKEN, "hooguit " + DocModel.MAX_BLOKKEN + " blokken");

        // ---------- kwaadaardige of kapotte invoer: snel klaar, binnen de grenzen ----------
        long t0 = System.currentTimeMillis();
        byte[] wd2 = new byte[0x900]; put16(wd2, 0, 0xA5EC); put16(wd2, 0x0A, 0x0200); put32(wd2, 0x4C, 0x7FFFFFFF); put32(wd2, 0x1A2, 0); put32(wd2, 0x1A6, 21);
        byte[] tbl2 = new byte[21]; tbl2[0] = 2; put32(tbl2, 1, 16); put32(tbl2, 5, 0); put32(tbl2, 9, 0x7FFFFFFF); put32(tbl2, 15, 0x80000800);
        c = new Cfb(); c.stroom("WordDocument", wd2); c.stroom("1Table", tbl2);
        try { u = DocLezer.lees("raar.doc", c.bytes()); check(u.model.tekens <= DocModel.MAX_TEKENS, "Word: stukje met een negatieve plek blijft binnen de grens"); }
        catch (DocXml.Fout e) { check(true, "Word: stukje met een negatieve plek = nette melding"); }
        check(System.currentTimeMillis() - t0 < 3000, "Word: stukje met een negatieve plek is snel klaar");

        byte[] diep = new byte[0];
        for (int k = 0; k < 7_000; k++) { ByteArrayOutputStream o = new ByteArrayOutputStream(); atom(o, 0x0F, 0x0FF0, diep); diep = o.toByteArray(); }
        c = new Cfb(); c.stroom("PowerPoint Document", diep);
        boolean netjes = true;
        try { DocLezer.lees("diep.ppt", c.bytes()); } catch (DocXml.Fout e) { /* goed */ } catch (StackOverflowError e) { netjes = false; }
        check(netjes, "PowerPoint: diep geneste lijsten geven geen stack overflow");

        StringBuilder md = new StringBuilder("# x\n\n");
        for (int k = 0; k < 150_000; k++) md.append('[');
        for (int k = 0; k < 150_000; k++) md.append('`');
        for (int k = 0; k < 150_000; k++) md.append("<http");
        t0 = System.currentTimeMillis();
        DocLezer.lees("lang.md", md.toString().getBytes(StandardCharsets.UTF_8));
        check(System.currentTimeMillis() - t0 < 3000, "Markdown: een lange regel vol [ ` en <http zonder afsluiting is snel (" + (System.currentTimeMillis() - t0) + " ms)");

        StringBuilder rtf2 = new StringBuilder("{\\rtf1 ");
        for (int k = 0; k < 4_000_000; k++) rtf2.append('a');
        rtf2.append("}");
        t0 = System.currentTimeMillis();
        u = DocLezer.lees("lang.rtf", rtf2.toString().getBytes(StandardCharsets.ISO_8859_1));
        check(u.model.tekens <= DocModel.MAX_TEKENS && u.model.afgekapt && System.currentTimeMillis() - t0 < 5000, "RTF: een eindeloze alinea wordt afgekapt");

        DocModel dm = new DocModel();
        java.util.TreeMap<Integer, java.util.TreeMap<Integer, String>> blad = new java.util.TreeMap<>();
        blad.computeIfAbsent(0, x -> new java.util.TreeMap<>()).put(0, "A1");
        blad.computeIfAbsent(4999, x -> new java.util.TreeMap<>()).put(199, "ver");
        blad.computeIfAbsent(4000, x -> new java.util.TreeMap<>()).put(5, "midden");
        dm.blad(blad);
        check(dm.blokken.size() == 1 && dm.blokken.get(0).rijen.size() == 7 && dm.platteTekst().contains("ver"), "blad: lange lege stukken ingekort, ver weg blijft zichtbaar");

        Cfb cy = new Cfb(); byte[] grote = new byte[20_000]; java.util.Arrays.fill(grote, (byte) 'x'); cy.stroom("WordDocument", grote);
        byte[] kring = cy.bytes();
        int laatste = -1; for (int k = 0; k < 128; k++) if (DocCfb.i32(kring, 512 + k * 4) == -2) laatste = k;
        put32(kring, 512 + laatste * 4, laatste); // het laatste stuk wijst naar zichzelf
        t0 = System.currentTimeMillis();
        try { DocLezer.lees("kring.doc", kring); } catch (DocXml.Fout e) { /* goed */ }
        check(System.currentTimeMillis() - t0 < 3000, "CFB: een kring in de FAT loopt niet eindeloos");

        // ---------- Openen met: lukt het niet, dan een melding en terug naar de andere app (DocLezerBridge.foutUit) ----------
        check(DocLezerBridge.foutUit("{\"ok\":true}") == null, "openen met: gelukt = geen fout (de lezer opent)");
        check("Te groot".equals(DocLezerBridge.foutUit("{\"error\":\"Te groot\"}")), "openen met: de foutmelding komt mee");
        check("".equals(DocLezerBridge.foutUit("{\"error\":\"\"}")), "openen met: een lege melding is nog steeds een fout");
        check(DocLezerBridge.foutUit(null) == null && DocLezerBridge.foutUit("") == null, "openen met: niets = geen fout");

        // ---------- De stapel in het geheugen (DocLezerBridge.erop) ----------
        java.util.Deque<DocLezerBridge.Niveau> st = new java.util.ArrayDeque<>();
        DocLezerBridge.Niveau n1 = niveau("a.txt", 10), n2 = niveau("b.txt", 10);
        n1.json = "{\"x\":1}"; n2.json = "{\"y\":2}";
        DocLezerBridge.erop(st, n1, false);
        DocLezerBridge.erop(st, n2, true);
        check(st.size() == 2 && st.peek() == n2 && n2.json != null && n1.json != null, "stapel: het niveau direct eronder houdt zijn JSON (Terug meteen klaar)");
        DocLezerBridge.Niveau n3 = niveau("d.txt", 10); n3.json = "{}";
        DocLezerBridge.erop(st, n3, true);
        check(st.size() == 3 && n2.json != null && n1.json == null, "stapel: dieper gaat de JSON weg");
        st.remove(n3);
        check(n2.gewicht() == 10 + 2L * n2.json.length(), "stapel: het gewicht telt het bestand en de JSON");
        DocLezerBridge.Niveau zwaar = niveau("c.txt", 1000);
        zwaar.json = new String(new char[(int) ((DocLezerBridge.MAX_SAMEN - 1030) / 2)]); // met de JSON eronder net te veel, zonder past het
        DocLezerBridge.erop(st, zwaar, true);
        check(st.size() == 3 && st.peek() == zwaar && n2.json == null, "stapel: te veel samen, dan eerst de JSON eronder weg (" + st.size() + ")");
        st.clear(); n2.json = "{\"y\":2}"; DocLezerBridge.erop(st, n1, false); DocLezerBridge.erop(st, n2, true);
        zwaar.json = new String(new char[(int) ((DocLezerBridge.MAX_SAMEN - 1015) / 2)]);
        DocLezerBridge.erop(st, zwaar, true);
        check(st.size() == 2 && st.peek() == zwaar && st.peekLast() == n2, "stapel: telt de JSON mee in de grens, het onderste gaat eraf (" + st.size() + ")");
        st.clear();
        for (int k = 0; k < DocLezerBridge.MAX_STAPEL + 2; k++) DocLezerBridge.erop(st, niveau("n" + k + ".txt", 5), true);
        check(st.size() == DocLezerBridge.MAX_STAPEL, "stapel: hooguit MAX_STAPEL niveaus");
        DocLezerBridge.erop(st, n1, false);
        check(st.size() == 1 && st.peek() == n1, "stapel: een nieuw bestand (niet erbij) is het enige");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }

    // ---------- hulp: een klein CFB-bestand schrijven (512-bytes sectoren, ministroom voor kleine streams) ----------

    static void put16(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); }
    static void put32(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); b[o + 2] = (byte) (v >> 16); b[o + 3] = (byte) (v >> 24); }
    static void rec(ByteArrayOutputStream o, int type, byte[] d) { byte[] k = new byte[4]; put16(k, 0, type); put16(k, 2, d.length); o.write(k, 0, 4); o.write(d, 0, d.length); }
    static void atom(ByteArrayOutputStream o, int ver, int type, byte[] d) { byte[] k = new byte[8]; put16(k, 0, ver); put16(k, 2, type); put32(k, 4, d.length); o.write(k, 0, 8); o.write(d, 0, d.length); }

    static final class Cfb {
        final List<String> paden = new ArrayList<>(); final List<byte[]> data = new ArrayList<>(); final List<Boolean> mappen = new ArrayList<>();
        void stroom(String pad, byte[] d) { paden.add(pad); data.add(d); mappen.add(false); }
        void map(String pad) { paden.add(pad); data.add(new byte[0]); mappen.add(true); }

        byte[] bytes() {
            int n = paden.size();
            // ministroom: streams < 4096
            ByteArrayOutputStream mini = new ByteArrayOutputStream(); List<Integer> miniFat = new ArrayList<>(); int[] start = new int[n]; long[] grootte = new long[n];
            List<byte[]> groot = new ArrayList<>(); List<Integer> grootIdx = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                grootte[i] = data.get(i).length;
                if (mappen.get(i)) { start[i] = 0; continue; }
                if (data.get(i).length < 4096) {
                    int s = mini.size() / 64, sec = Math.max(1, (data.get(i).length + 63) / 64);
                    start[i] = data.get(i).length == 0 ? -2 : s;
                    if (data.get(i).length == 0) continue;
                    byte[] pad = java.util.Arrays.copyOf(data.get(i), sec * 64); mini.write(pad, 0, pad.length);
                    for (int k = 0; k < sec; k++) miniFat.add(k == sec - 1 ? -2 : s + k + 1);
                } else { groot.add(data.get(i)); grootIdx.add(i); }
            }
            // sectoren: [FAT 1][map][minifat][ministroom][grote streams]
            List<byte[]> sec = new ArrayList<>(); List<Integer> fat = new ArrayList<>();
            sec.add(new byte[512]); fat.add(-3); // FAT-sector zelf
            int mapSectoren = (n + 1 + 3) / 4, mapStart = sec.size();
            for (int k = 0; k < mapSectoren; k++) { sec.add(new byte[512]); fat.add(k == mapSectoren - 1 ? -2 : sec.size()); }
            byte[] mf = new byte[Math.max(512, ((miniFat.size() * 4 + 511) / 512) * 512)];
            for (int k = 0; k < mf.length / 4; k++) put32(mf, k * 4, k < miniFat.size() ? miniFat.get(k) : -1);
            int mfStart = sec.size();
            for (int k = 0; k < mf.length / 512; k++) { sec.add(java.util.Arrays.copyOfRange(mf, k * 512, k * 512 + 512)); fat.add(k == mf.length / 512 - 1 ? -2 : sec.size()); }
            byte[] ms = java.util.Arrays.copyOf(mini.toByteArray(), Math.max(512, ((mini.size() + 511) / 512) * 512));
            int msStart = sec.size();
            for (int k = 0; k < ms.length / 512; k++) { sec.add(java.util.Arrays.copyOfRange(ms, k * 512, k * 512 + 512)); fat.add(k == ms.length / 512 - 1 ? -2 : sec.size()); }
            for (int g = 0; g < groot.size(); g++) {
                byte[] d = groot.get(g); int s0 = sec.size(), aantal = (d.length + 511) / 512;
                start[grootIdx.get(g)] = s0;
                for (int k = 0; k < aantal; k++) { sec.add(java.util.Arrays.copyOfRange(d, k * 512, k * 512 + 512)); fat.add(k == aantal - 1 ? -2 : sec.size()); }
            }
            if (fat.size() > 128) throw new IllegalStateException("te groot voor dit testje");
            for (int k = 0; k < 128; k++) put32(sec.get(0), k * 4, k < fat.size() ? fat.get(k) : -1);
            // mappen: 0 = wortel; kinderen als rechter-ketting onder hun ouder
            byte[] map = new byte[mapSectoren * 512];
            String[] namen = new String[n + 1]; int[] soort = new int[n + 1]; int[] kind = new int[n + 1]; int[] rechts = new int[n + 1];
            java.util.Arrays.fill(kind, -1); java.util.Arrays.fill(rechts, -1);
            namen[0] = "Root Entry"; soort[0] = 5;
            Map<String, Integer> laatste = new LinkedHashMap<>();
            for (int i = 0; i < n; i++) {
                String pad = paden.get(i); int sl = pad.lastIndexOf('/');
                String ouder = sl < 0 ? "" : pad.substring(0, sl);
                namen[i + 1] = pad.substring(sl + 1); soort[i + 1] = mappen.get(i) ? 1 : 2;
                int ou = ouder.isEmpty() ? 0 : paden.indexOf(ouder) + 1;
                Integer vorig = laatste.get(ouder);
                if (vorig == null) kind[ou] = i + 1; else rechts[vorig] = i + 1;
                laatste.put(ouder, i + 1);
            }
            for (int e = 0; e <= n; e++) {
                int o = e * 128;
                byte[] nm = (namen[e]).getBytes(StandardCharsets.UTF_16LE);
                System.arraycopy(nm, 0, map, o, Math.min(nm.length, 62));
                put16(map, o + 0x40, Math.min(nm.length, 62) + 2);
                map[o + 0x42] = (byte) soort[e];
                put32(map, o + 0x44, -1); put32(map, o + 0x48, rechts[e]); put32(map, o + 0x4C, kind[e]);
                if (e == 0) { put32(map, o + 0x74, msStart); put32(map, o + 0x78, ms.length); }
                else { put32(map, o + 0x74, start[e - 1]); put32(map, o + 0x78, (int) grootte[e - 1]); }
            }
            for (int e = n + 1; e < mapSectoren * 4; e++) { put32(map, e * 128 + 0x44, -1); put32(map, e * 128 + 0x48, -1); put32(map, e * 128 + 0x4C, -1); }
            for (int k = 0; k < mapSectoren; k++) sec.set(mapStart + k, java.util.Arrays.copyOfRange(map, k * 512, k * 512 + 512));
            byte[] kop = new byte[512];
            byte[] sig = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
            System.arraycopy(sig, 0, kop, 0, 8);
            put16(kop, 0x1A, 3); put16(kop, 0x1C, 0xFFFE); put16(kop, 0x1E, 9); put16(kop, 0x20, 6);
            put32(kop, 0x2C, 1); put32(kop, 0x30, mapStart); put32(kop, 0x38, 4096); put32(kop, 0x3C, mfStart); put32(kop, 0x40, mf.length / 512);
            put32(kop, 0x44, -2); put32(kop, 0x48, 0);
            for (int k = 0; k < 109; k++) put32(kop, 0x4C + k * 4, k == 0 ? 0 : -1);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            o.write(kop, 0, 512);
            for (byte[] s : sec) o.write(s, 0, 512);
            return o.toByteArray();
        }
    }
}
