package nl.rene.tools;

import nl.rene.kern.Taal;

import org.xml.sax.Attributes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenDocument (LibreOffice) in de Documentlezer: tekst (.odt), rekenblad (.ods) en presentatie (.odp). Leest content.xml:
 * koppen, alinea's met vet/cursief/onderstreept uit de automatische stijlen, lijsten, tabellen, links en plaatjes.
 * Herhaalde rijen en kolommen (number-rows/columns-repeated) worden begrensd. Zuiver Java (DocLezerTest).
 */
final class DocOdf {
    private DocOdf() { }

    static final int MAX_HERHAAL = 200;

    static void lees(byte[] data, DocModel m) throws Exception {
        Map<String, byte[]> z = DocXml.zip(data, n -> "content.xml".equals(n) || "styles.xml".equals(n) || n.startsWith("Pictures/"), DocOoxml.PER_STUK, DocOoxml.SAMEN);
        byte[] c = z.get("content.xml");
        if (c == null) throw new DocXml.Fout(Taal.T("Dit document is beschadigd"));
        Map<String, int[]> stijl = new HashMap<>(); // naam → {vet, cursief, onderstreept, doorgestreept}
        byte[] st = z.get("styles.xml");
        if (st != null) DocXml.lees(st, new StijlLezer(stijl));
        DocXml.lees(c, new StijlLezer(stijl)); // automatische stijlen staan in content.xml zelf
        DocXml.lees(c, new InhoudLezer(m, z, stijl));
    }

    static final class StijlLezer extends DocXml.Lezer {
        final Map<String, int[]> stijl; String naam, ouder;
        StijlLezer(Map<String, int[]> s) { stijl = s; }
        @Override void begin(String n, Attributes a) {
            if ("style".equals(n)) {
                naam = DocXml.attr(a, "name"); ouder = DocXml.attr(a, "parent-style-name");
                int[] o = stijl.get(ouder);
                stijl.put(naam, o == null ? new int[4] : o.clone());
            } else if ("text-properties".equals(n) && naam != null) {
                int[] v = stijl.get(naam);
                String fw = DocXml.attr(a, "font-weight"), fs = DocXml.attr(a, "font-style"), u = DocXml.attr(a, "text-underline-style"), lt = DocXml.attr(a, "text-line-through-style");
                if (!fw.isEmpty()) v[0] = "bold".equals(fw) || fw.matches("[6-9]00") ? 1 : 0;
                if (!fs.isEmpty()) v[1] = "italic".equals(fs) || "oblique".equals(fs) ? 1 : 0;
                if (!u.isEmpty()) v[2] = "none".equals(u) ? 0 : 1;
                if (!lt.isEmpty()) v[3] = "none".equals(lt) ? 0 : 1;
            }
        }
        @Override void eind(String n) { if ("style".equals(n)) naam = null; }
    }

    static final class InhoudLezer extends DocXml.Lezer {
        final DocModel m; final Map<String, byte[]> z; final Map<String, int[]> stijl;
        final Deque<int[]> opmaak = new ArrayDeque<>();
        final Deque<List<DocModel.Run>> alineas = new ArrayDeque<>();
        final Deque<Integer> kopNiveau = new ArrayDeque<>();
        final Deque<DocOoxml.Tabel> tabellen = new ArrayDeque<>();
        int lijstDiepte, notitie; boolean inBody, dia, titelVak; String link = "";
        int celHerhaal = 1, rijHerhaal = 1;

        InhoudLezer(DocModel m, Map<String, byte[]> z, Map<String, int[]> stijl) { this.m = m; this.z = z; this.stijl = stijl; }

        private int[] nu() { return opmaak.isEmpty() ? new int[4] : opmaak.peek(); }

        private void erbij(String x) {
            List<DocModel.Run> p = alineas.peek();
            if (p == null || x.isEmpty() || notitie > 0) return;
            int[] o = nu();
            p.add(new DocModel.Run(x, o[0] == 1, o[1] == 1, o[2] == 1, o[3] == 1, link));
        }

        private void stijlErin(Attributes a) {
            int[] s = stijl.get(DocXml.attr(a, "style-name"));
            int[] o = nu().clone();
            if (s != null) for (int i = 0; i < 4; i++) if (s[i] == 1) o[i] = 1;
            opmaak.push(o);
        }

        @Override void begin(String n, Attributes a) {
            if ("body".equals(n)) { inBody = true; return; }
            if (!inBody || m.vol()) return;
            switch (n) {
                case "h": stijlErin(a); alineas.push(new ArrayList<>()); { int l = 1; try { l = Integer.parseInt(DocXml.attr(a, "outline-level")); } catch (Exception ignored) { } kopNiveau.push(Math.max(1, Math.min(6, l))); } break;
                case "p": stijlErin(a); alineas.push(new ArrayList<>()); kopNiveau.push(titelVak ? 2 : 0); break;
                case "span": stijlErin(a); break;
                case "a": link = DocModel.link(DocXml.attrQ(a, "xlink:href")); break;
                case "s": { int c = 1; try { c = Math.min(100, Integer.parseInt(DocXml.attr(a, "c"))); } catch (Exception ignored) { } StringBuilder sb = new StringBuilder(); for (int i = 0; i < c; i++) sb.append(' '); erbij(sb.toString()); break; }
                case "tab": erbij("\t"); break;
                case "line-break": erbij("\n"); break;
                case "note": notitie++; break;
                case "list": lijstDiepte++; break;
                case "image": { String h = DocXml.attrQ(a, "xlink:href"); if (!h.isEmpty() && !h.contains(":")) DocOoxml.plaatje(m, z, DocOoxml.pad("", h), ""); break; }
                case "spreadsheet": rekenblad = true; break;
                case "table": tabelDiepte++; if (tabelDiepte == 1) { tabellen.push(new DocOoxml.Tabel()); if (rekenblad && !DocXml.attr(a, "name").isEmpty()) m.sectie(DocXml.attr(a, "name")); } break;
                case "table-row": if (tabelDiepte == 1 && !tabellen.isEmpty()) { tabellen.peek().rij = new ArrayList<>(); rijHerhaal = herhaal(a, "number-rows-repeated"); } break;
                case "table-cell": case "covered-table-cell": if (tabelDiepte == 1 && !tabellen.isEmpty()) { tabellen.peek().cel = new ArrayList<>(); celHerhaal = herhaal(a, "number-columns-repeated"); } break;
                case "page": if (dia) m.sectie(DocXml.attr(a, "name").isEmpty() ? Taal.T("Dia") : DocXml.attr(a, "name")); break;
                case "presentation": dia = true; break;
                case "frame": titelVak = "title".equals(DocXml.attr(a, "class")); break;
                default: break;
            }
        }

        boolean rekenblad; int tabelDiepte;

        static int herhaal(Attributes a, String naam) { try { return Math.max(1, Math.min(100_000, Integer.parseInt(DocXml.attr(a, naam)))); } catch (Exception e) { return 1; } }

        @Override void tekst(char[] c, int s, int n) { if (!alineas.isEmpty()) { List<DocModel.Run> p = alineas.peek(); if (p.size() < 100_000) erbij(new String(c, s, n)); } }

        @Override void eind(String n) {
            switch (n) {
                case "spreadsheet": rekenblad = false; break;
                case "span": if (!opmaak.isEmpty()) opmaak.pop(); break;
                case "a": link = ""; break;
                case "note": notitie = Math.max(0, notitie - 1); break;
                case "list": lijstDiepte = Math.max(0, lijstDiepte - 1); break;
                case "frame": titelVak = false; break;
                case "h": case "p": {
                    if (!opmaak.isEmpty()) opmaak.pop();
                    List<DocModel.Run> p = alineas.isEmpty() ? null : alineas.pop();
                    int kop = kopNiveau.isEmpty() ? 0 : kopNiveau.pop();
                    if (p == null || m.vol()) break;
                    if (!alineas.isEmpty()) { // een alinea in een alinea (bijv. een tekstvak): in de alinea erboven
                        alineas.peek().addAll(p); break;
                    }
                    DocOoxml.Tabel t = tabellen.peek();
                    if (t != null && t.cel != null) { if (!t.cel.isEmpty() && !p.isEmpty()) t.cel.add(new DocModel.Run("\n", false, false, false, false, "")); t.cel.addAll(p); break; }
                    if (t != null) break;
                    if (kop > 0) m.kop(kop, p);
                    else if (lijstDiepte > 0) m.punt(lijstDiepte - 1, false, p);
                    else m.alinea(p);
                    break;
                }
                case "table-cell": case "covered-table-cell": {
                    DocOoxml.Tabel t = tabelDiepte == 1 ? tabellen.peek() : null;
                    if (t == null || t.rij == null || t.cel == null) break;
                    int keer = t.cel.isEmpty() ? Math.min(celHerhaal, MAX_HERHAAL) : Math.min(celHerhaal, 20);
                    for (int i = 0; i < keer && t.rij.size() < DocOoxml.MAX_KOLOMMEN; i++) t.rij.add(t.cel);
                    t.cel = null; celHerhaal = 1;
                    break;
                }
                case "table-row": {
                    DocOoxml.Tabel t = tabelDiepte == 1 ? tabellen.peek() : null;
                    if (t == null || t.rij == null) break;
                    boolean leeg = true; for (List<DocModel.Run> c : t.rij) if (!c.isEmpty()) { leeg = false; break; }
                    int keer = leeg ? Math.min(rijHerhaal, MAX_HERHAAL) : Math.min(rijHerhaal, 50);
                    for (int i = 0; i < keer; i++) { if (t.rijen.size() >= DocOoxml.MAX_RIJEN) { if (!leeg) m.afgekapt = true; break; } t.rijen.add(t.rij); }
                    t.rij = null; rijHerhaal = 1;
                    break;
                }
                case "table": {
                    if (tabelDiepte == 1 && !tabellen.isEmpty()) { DocOoxml.Tabel t = tabellen.pop(); m.tabel(t.rijen, false); }
                    tabelDiepte = Math.max(0, tabelDiepte - 1);
                    break;
                }
                default: break;
            }
        }

    }
}
