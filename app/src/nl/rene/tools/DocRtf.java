package nl.rene.tools;

import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * RTF in de Documentlezer: tekst met vet, cursief, onderstreept en doorgestreept, alinea's (par), regels (line), tabs,
 * tabelcellen (cell, row) en tekens (hex-bytes in de codepagina van het document, unicode). Lettertypen, kleuren, plaatjes en
 * andere bestemmingen ({\* …}, \fonttbl, \colortbl, \stylesheet, \info, \pict) worden overgeslagen. Zuiver Java.
 */
final class DocRtf {
    private DocRtf() { }

    static final int MAX_DIEPTE = 200;

    static final class Staat implements Cloneable {
        boolean b, i, u, s, weg; int uc = 1;
        @Override public Staat clone() { try { return (Staat) super.clone(); } catch (CloneNotSupportedException e) { throw new IllegalStateException(e); } }
    }

    static void lees(byte[] data, DocModel m) {
        String in = new String(data, java.nio.charset.StandardCharsets.ISO_8859_1);
        Charset cp = Charset.forName("windows-1252");
        Deque<Staat> stapel = new ArrayDeque<>();
        Staat st = new Staat();
        List<DocModel.Run> alinea = new ArrayList<>();
        List<List<DocModel.Run>> rij = new ArrayList<>();
        List<List<List<DocModel.Run>>> tabel = new ArrayList<>();
        boolean inTabel = false;
        StringBuilder tekst = new StringBuilder();
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        int overslaanTekens = 0;
        int i = 0, n = in.length();
        while (i < n && !m.vol()) {
            if (tekst.length() + bytes.size() > 100_000 || alinea.size() > 5_000) { // een heel lange alinea: in stukken
                bewaar(bytes, tekst, cp, st, alinea); alineaKlaar(alinea, m, inTabel, rij); alinea = new ArrayList<>();
            }
            char c = in.charAt(i);
            if (c == '{') {
                if (stapel.size() < MAX_DIEPTE) stapel.push(st.clone());
                i++;
                // {\* \bestemming …} en bekende bestemmingen zonder tekst overslaan
                if (i + 1 < n && in.charAt(i) == '\\' && in.charAt(i + 1) == '*') st.weg = true;
                continue;
            }
            if (c == '}') {
                bewaar(bytes, tekst, cp, st, alinea);
                if (!stapel.isEmpty()) st = stapel.pop();
                i++; continue;
            }
            if (c == '\\' && i + 1 < n) {
                char d = in.charAt(i + 1);
                if (d == '\'' && i + 3 < n) { // \'hh: een byte in de codepagina
                    if (overslaanTekens > 0) overslaanTekens--;
                    else if (!st.weg) { try { bytes.write(Integer.parseInt(in.substring(i + 2, i + 4), 16)); } catch (Exception ignored) { } }
                    i += 4; continue;
                }
                if (!Character.isLetter(d)) { // \\ \{ \} \~ \- \_ enz.
                    if (!st.weg) {
                        if (d == '\\' || d == '{' || d == '}') { flushBytes(bytes, tekst, cp); tekst.append(d); }
                        else if (d == '~') { flushBytes(bytes, tekst, cp); tekst.append(' '); }
                        else if (d == '_') { flushBytes(bytes, tekst, cp); tekst.append('-'); }
                        else if (d == '\n' || d == '\r') { bewaar(bytes, tekst, cp, st, alinea); alineaKlaar(alinea, m, inTabel, rij); alinea = new ArrayList<>(); }
                    }
                    i += 2; continue;
                }
                int j = i + 1;
                while (j < n && j - i < 33 && Character.isLetter(in.charAt(j))) j++;
                String woord = in.substring(i + 1, j);
                int k = j; boolean heeftGetal = false; int getal = 0;
                if (k < n && (in.charAt(k) == '-' || Character.isDigit(in.charAt(k)))) {
                    int s0 = k; k++;
                    while (k < n && k - s0 < 11 && Character.isDigit(in.charAt(k))) k++;
                    try { getal = Integer.parseInt(in.substring(s0, k)); heeftGetal = true; } catch (Exception ignored) { }
                }
                if (k < n && in.charAt(k) == ' ') k++;
                i = k;
                switch (woord) {
                    case "fonttbl": case "colortbl": case "stylesheet": case "info": case "pict": case "object": case "header": case "footer":
                    case "headerl": case "headerr": case "footerl": case "footerr": case "listtable": case "listoverridetable": case "rsidtbl":
                    case "generator": case "xmlnstbl": case "themedata": case "colorschememapping": case "datastore": case "latentstyles":
                    case "fldinst": case "bkmkstart": case "bkmkend": case "footnote": case "pgdsctbl": case "filetbl": case "revtbl":
                        st.weg = true; break;
                    case "ansicpg": if (heeftGetal) { try { cp = Charset.forName("windows-" + getal); } catch (Exception ignored) { } } break;
                    case "b": bewaar(bytes, tekst, cp, st, alinea); st.b = !heeftGetal || getal != 0; break;
                    case "i": bewaar(bytes, tekst, cp, st, alinea); st.i = !heeftGetal || getal != 0; break;
                    case "ul": bewaar(bytes, tekst, cp, st, alinea); st.u = !heeftGetal || getal != 0; break;
                    case "ulnone": bewaar(bytes, tekst, cp, st, alinea); st.u = false; break;
                    case "strike": bewaar(bytes, tekst, cp, st, alinea); st.s = !heeftGetal || getal != 0; break;
                    case "plain": bewaar(bytes, tekst, cp, st, alinea); st.b = st.i = st.u = st.s = false; break;
                    case "uc": if (heeftGetal) st.uc = Math.max(0, Math.min(10, getal)); break;
                    case "u": if (heeftGetal && !st.weg) { flushBytes(bytes, tekst, cp); int cpnt = getal < 0 ? getal + 65536 : getal; tekst.append((char) cpnt); overslaanTekens = st.uc; } break;
                    case "par": case "sect": case "page":
                        if (!st.weg) { bewaar(bytes, tekst, cp, st, alinea); alineaKlaar(alinea, m, inTabel, rij); alinea = new ArrayList<>(); }
                        break;
                    case "line": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('\n'); } break;
                    case "tab": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('\t'); } break;
                    case "emdash": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('—'); } break;
                    case "endash": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('–'); } break;
                    case "bullet": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('•'); } break;
                    case "lquote": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('‘'); } break;
                    case "rquote": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('’'); } break;
                    case "ldblquote": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('“'); } break;
                    case "rdblquote": if (!st.weg) { flushBytes(bytes, tekst, cp); tekst.append('”'); } break;
                    case "intbl": inTabel = true; break;
                    case "cell": if (!st.weg) { bewaar(bytes, tekst, cp, st, alinea); if (rij.size() < DocOoxml.MAX_KOLOMMEN) rij.add(DocModel.netjes(alinea)); alinea = new ArrayList<>(); } break;
                    case "row": if (!st.weg) { bewaar(bytes, tekst, cp, st, alinea); if (!rij.isEmpty() && tabel.size() < DocOoxml.MAX_RIJEN) tabel.add(rij); rij = new ArrayList<>(); alinea = new ArrayList<>(); } break;
                    case "pard": if (inTabel && !tabel.isEmpty()) { /* blijft in de tabel tot een alinea zonder \intbl */ } inTabel = false; break;
                    default: break;
                }
                continue;
            }
            if (c == '\r' || c == '\n') { i++; continue; }
            if (overslaanTekens > 0) { overslaanTekens--; i++; continue; }
            if (!st.weg) {
                if (c >= 0x80) bytes.write(c); else { flushBytes(bytes, tekst, cp); tekst.append(c); }
            }
            i++;
            if (!inTabel && !tabel.isEmpty() && alinea.isEmpty() && tekst.length() > 0) { m.tabel(tabel, false); tabel = new ArrayList<>(); }
        }
        bewaar(bytes, tekst, cp, st, alinea);
        if (!tabel.isEmpty()) m.tabel(tabel, false);
        alineaKlaar(alinea, m, false, rij);
    }

    private static void flushBytes(java.io.ByteArrayOutputStream b, StringBuilder t, Charset cp) {
        if (b.size() == 0) return;
        t.append(new String(b.toByteArray(), cp));
        b.reset();
    }

    private static void bewaar(java.io.ByteArrayOutputStream b, StringBuilder t, Charset cp, Staat st, List<DocModel.Run> alinea) {
        flushBytes(b, t, cp);
        if (t.length() == 0) return;
        if (!st.weg) alinea.add(new DocModel.Run(t.toString(), st.b, st.i, st.u, st.s, ""));
        t.setLength(0);
    }

    private static void alineaKlaar(List<DocModel.Run> alinea, DocModel m, boolean inTabel, List<List<DocModel.Run>> rij) {
        if (alinea.isEmpty()) return;
        if (inTabel) { rij.add(DocModel.netjes(alinea)); return; }
        m.alinea(alinea);
    }
}
