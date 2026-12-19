package nl.rene.tools;

import nl.rene.kern.Taal;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * De Documentlezer: herkent een bestand (aan de inhoud, anders aan de naam) en zet het om naar een DocModel. Word, Excel,
 * PowerPoint (ook 97–2003), OpenDocument, RTF, tekst, Markdown, CSV/TSV, JSON, XML, HTML, e-mail (.eml/.msg) en zip
 * (de lijst; een bestand eruit opent weer hier). PDF, plaatjes, audio, video en e-boeken krijgt de interface als soort
 * terug: die gaan naar de viewer, de speler of de e-reader. Zuiver Java (DocLezerTest).
 */
final class DocLezer {
    private DocLezer() { }

    static final long MAX_BESTAND = 48L * 1024 * 1024;

    /** Wat een bestand is: "docx", "xlsx", …, of "pdf"/"beeld"/"media"/"epub" (elders), of "" (onbekend). */
    static String soort(String naam, byte[] b) {
        String n = naam == null ? "" : naam.toLowerCase(Locale.ROOT);
        String ext = n.lastIndexOf('.') >= 0 ? n.substring(n.lastIndexOf('.') + 1) : "";
        int len = b == null ? 0 : b.length;
        if (len >= 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4) return zipSoort(b, ext);
        if (len >= 512 && DocCfb.is(b)) {
            try {
                DocCfb f = new DocCfb(b);
                if (f.heeft("EncryptionInfo") || f.heeft("EncryptedPackage")) return "beveiligd";
                if (f.heeft("WordDocument")) return "doc";
                if (f.heeft("Workbook") || f.heeft("Book")) return "xls";
                if (f.heeft("PowerPoint Document")) return "ppt";
                if (f.heeft("__substg1.0_0037001F") || f.heeft("__substg1.0_0037001E") || f.heeft("__properties_version1.0")) return "msg";
            } catch (Exception ignored) { }
            return "";
        }
        if (len >= 5 && new String(b, 0, Math.min(len, 1024), StandardCharsets.ISO_8859_1).contains("%PDF-")) return "pdf";
        if (len >= 5 && b[0] == '{' && b[1] == '\\' && b[2] == 'r' && b[3] == 't' && b[4] == 'f') return "rtf";
        if (beeld(b) != null) return "beeld";
        if (isMedia(b, ext)) return "media";
        switch (ext) {
            case "md": case "markdown": return "md";
            case "csv": return "csv";
            case "tsv": case "tab": return "tsv";
            case "json": case "geojson": return "json";
            case "htm": case "html": case "xhtml": return "html";
            case "eml": return "eml";
            case "svg": return "svg";
            case "xml": case "plist": case "gpx": case "kml": return "xml";
            default: break;
        }
        if (len > 0 && DocTekst.isTekst(b)) {
            String kop = new String(b, 0, Math.min(len, 2048), StandardCharsets.ISO_8859_1).trim().toLowerCase(Locale.ROOT);
            if (kop.startsWith("<!doctype html") || kop.startsWith("<html")) return "html";
            if (kop.startsWith("<?xml") || kop.startsWith("<svg")) return kop.contains("<svg") ? "svg" : "xml";
            if (isMail(kop)) return "eml";
            if ((kop.startsWith("{") || kop.startsWith("[")) && ("json".equals(ext) || kop.contains("\":"))) return "json";
            return "txt";
        }
        return "";
    }

    /** Het soort plaatje aan de inhoud: png, jpg, gif, webp, bmp, heic; anders null. */
    static String beeld(byte[] b) {
        if (b == null || b.length < 12) return null;
        int a = b[0] & 0xff, c = b[1] & 0xff;
        if (a == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (a == 0xFF && c == 0xD8) return "jpg";
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b[0] == 'B' && b[1] == 'M') return "bmp";
        String k = new String(b, 0, 12, StandardCharsets.ISO_8859_1);
        if (k.startsWith("RIFF") && k.substring(8).equals("WEBP")) return "webp";
        if (k.substring(4, 8).equals("ftyp")) { String merk = k.substring(8, 12); if (merk.startsWith("hei") || merk.startsWith("hev") || merk.equals("mif1") || merk.equals("msf1") || merk.startsWith("avif")) return "heic"; }
        return null;
    }

    static boolean isMail(String kop) {
        int velden = 0;
        for (String w : new String[]{"\nfrom:", "\nto:", "\nsubject:", "\ndate:", "\nmime-version:", "\nreceived:", "\nmessage-id:"}) if (("\n" + kop).contains(w)) velden++;
        return velden >= 3;
    }

    private static String zipSoort(byte[] b, String ext) {
        try {
            byte[] mt = null;
            List<String[]> lijst = DocXml.inhoud(b, 400);
            boolean word = false, excel = false, pp = false, epub = false;
            for (String[] e : lijst) {
                String n = e[0];
                if ("word/document.xml".equals(n)) word = true;
                else if ("xl/workbook.xml".equals(n)) excel = true;
                else if ("ppt/presentation.xml".equals(n)) pp = true;
                else if ("META-INF/container.xml".equals(n)) epub = true;
                else if ("mimetype".equals(n)) mt = DocXml.zip(b, x -> "mimetype".equals(x), 200, 200).get("mimetype");
            }
            String m = mt == null ? "" : new String(mt, StandardCharsets.US_ASCII).trim();
            if (word) return "docx";
            if (excel) return "xlsx";
            if (pp) return "pptx";
            if (m.startsWith("application/epub") || epub && "epub".equals(ext)) return "epub";
            if (m.startsWith("application/vnd.oasis.opendocument.text")) return "odt";
            if (m.startsWith("application/vnd.oasis.opendocument.spreadsheet")) return "ods";
            if (m.startsWith("application/vnd.oasis.opendocument.presentation")) return "odp";
            if (m.startsWith("application/vnd.oasis.opendocument")) return "odt";
        } catch (Exception ignored) { }
        return "zip";
    }

    static boolean isMedia(byte[] b, String ext) {
        switch (ext) {
            case "mp3": case "m4a": case "aac": case "ogg": case "oga": case "opus": case "flac": case "wav": case "amr": case "3gp": case "mid": case "midi":
            case "mp4": case "m4v": case "mkv": case "webm": case "mov": case "avi": case "ts":
                return true;
            default: break;
        }
        if (b == null || b.length < 12) return false;
        String kop = new String(b, 0, 12, StandardCharsets.ISO_8859_1);
        return kop.startsWith("ID3") || kop.startsWith("fLaC") || kop.startsWith("OggS") || kop.startsWith("#!AMR")
                || (kop.startsWith("RIFF") && (kop.substring(8).startsWith("WAVE") || kop.substring(8).startsWith("AVI ")))
                || kop.substring(4, 8).equals("ftyp") || ((b[0] & 0xff) == 0xFF && (b[1] & 0xE0) == 0xE0 && "mp3".equals(ext))
                || ((b[0] & 0xff) == 0x1A && (b[1] & 0xff) == 0x45 && (b[2] & 0xff) == 0xDF && (b[3] & 0xff) == 0xA3);
    }

    /** De uitkomst: het model, en wat er in een archief of als bijlage in zat (om verder te openen). */
    static final class Uitkomst {
        final DocModel model = new DocModel();
        final List<DocMail.Bijlage> bijlagen = new ArrayList<>();
        byte[] archief; // een zip: de bestanden komen er pas bij het openen uit
        List<String[]> archiefInhoud;
    }

    /** Omzetten. Een Fout heeft een Nederlandse zin (de brug vertaalt hem). */
    static Uitkomst lees(String naam, byte[] b) throws Exception {
        Uitkomst u = new Uitkomst();
        DocModel m = u.model;
        String soort = soort(naam, b);
        m.soort = soort;
        m.titel = naam == null ? "" : naam;
        switch (soort) {
            case "docx": DocOoxml.docx(b, m); break;
            case "xlsx": DocOoxml.xlsx(b, m); break;
            case "pptx": DocOoxml.pptx(b, m); break;
            case "odt": case "ods": case "odp": DocOdf.lees(b, m); break;
            case "rtf": DocRtf.lees(b, m); break;
            case "doc": DocOud.doc(new DocCfb(b), m); break;
            case "xls": DocOud.xls(new DocCfb(b), m); break;
            case "ppt": DocOud.ppt(new DocCfb(b), m); break;
            case "msg": u.bijlagen.addAll(DocMail.msg(new DocCfb(b), m)); break;
            case "eml": u.bijlagen.addAll(DocMail.eml(b, m)); break;
            case "md": DocTekst.markdown(DocTekst.decodeer(b, null), m); break;
            case "csv": DocTekst.csv(DocTekst.decodeer(b, null), (char) 0, m); break;
            case "tsv": DocTekst.csv(DocTekst.decodeer(b, null), '\t', m); break;
            case "json": m.vast(DocTekst.jsonNetjes(DocTekst.decodeer(b, null))); break;
            case "xml": m.vast(DocTekst.decodeer(b, null)); break;
            case "svg": m.beeld(b, "image/svg+xml", naam); break;
            case "html": { String s = DocTekst.decodeer(b, htmlTekenset(b)); DocTekst.html(s, m, null); break; }
            case "txt": DocTekst.platteTekst(DocTekst.decodeer(b, null), m); break;
            case "zip": {
                u.archief = b;
                u.archiefInhoud = DocXml.inhoud(b, 5000);
                for (int i = 0; i < u.archiefInhoud.size(); i++) {
                    String[] e = u.archiefInhoud.get(i);
                    long g = -1; try { g = Long.parseLong(e[1]); } catch (Exception ignored) { }
                    m.bestand(e[0], g, i);
                }
                if (u.archiefInhoud.isEmpty()) m.alinea(Taal.T("Dit archief is leeg"));
                break;
            }
            case "beveiligd": throw new DocXml.Fout(Taal.T("Dit document is beveiligd met een wachtwoord"));
            case "beeld": m.beeld(b, "image/" + beeld(b), naam); break; // ook in de viewer te openen
            case "pdf": case "media": case "epub": break; // elders
            default: throw new DocXml.Fout(Taal.T("Dit soort bestand kan de Documentlezer niet openen"));
        }
        if (m.blokken.isEmpty() && !"pdf".equals(soort) && !"media".equals(soort) && !"epub".equals(soort)) m.alinea(Taal.T("In dit bestand staat geen tekst"));
        return u;
    }

    static String htmlTekenset(byte[] b) {
        String kop = new String(b, 0, Math.min(b.length, 4096), StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("(?i)charset=[\"']?([A-Za-z0-9._-]{1,40})").matcher(kop);
        return x.find() ? x.group(1) : null;
    }
}
