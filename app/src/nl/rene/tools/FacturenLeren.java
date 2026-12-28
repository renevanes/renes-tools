package nl.rene.tools;

import nl.rene.kern.JsonFileStore;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wat Tools leert van Rene's correcties, per leverancier (facturen/leren.json; gaat mee in Alle appgegevens).
 * - Velden: past Rene een factuurnummer, datum, bedrag of btw aan, dan zoekt Tools die waarde in de tekst van de PDF en
 *   onthoudt het woord ervoor ("Notanr.", "Rekening"): de volgende factuur van die leverancier leest hij daar eerst.
 * - Soort: zegt Rene "geen factuur" of "wel een factuur", dan onthoudt Tools de vorm van de naam van de bijlage en het
 *   onderwerp (cijfers als #, FacturenSoort.patroon), zodat dezelfde soort mail de volgende keer goed gaat.
 * Het logboek (soort FACTUURHERKEN) krijgt alleen vaste woorden, aantallen en een gehashte leverancier (met een eigen zout
 * van deze gegevens: niet terug te rekenen naar een naam); nooit bedragen, nummers, namen of tekst uit de mail of PDF.
 * Zuiver deel (labelVan, vind, pasToe, leerLabel, leerSoort, logregels) getest in FacturenSoortTest.
 */
final class FacturenLeren {
    private FacturenLeren() { }

    static final String LOG = "FACTUURHERKEN";
    static final String[] VELDEN = {"nummer", "datum", "vervaldatum", "bedrag", "btw"};
    static final int MAX_LABELS = 4, MAX_SOORT = 30, MAX_LEV = 400;

    static File file(Context c) { return new File(Facturen.dir(c), "leren.json"); }

    /** Leveranciers waar geen eigen kennis bij hoort (daar staan facturen van allerlei afzenders samen). */
    static boolean leert(String lev) {
        return lev != null && !lev.isEmpty() && !"@".equals(lev) && !FacturenDossier.HANDMATIG.equals(lev) && !Bonnetjes.BON.equals(lev) && !FacturenHerken.NIET_HERKEND.equals(lev);
    }

    static JSONObject alles(Context c) {
        synchronized (Facturen.LOCK) {
            JSONObject in = null;
            File f = file(c);
            if (f.isFile()) {
                try { in = new JSONObject(JsonFileStore.read(f, t -> new JSONObject(t))); }
                catch (Exception e) { return normaal(null); } // onleesbaar: niet overschrijven
            }
            JSONObject d = normaal(in);
            // Een nieuw zout meteen bewaren: anders krijgt dezelfde leverancier elke keer een ander kenmerk in het logboek.
            if (in == null || !d.optString("zout").equals(in.optString("zout"))) { try { bewaar(c, d); } catch (Exception e) { App.misLog(c, "FACTUREN", "kenmerk bewaren", e); } }
            return d;
        }
    }

    private static void bewaar(Context c, JSONObject d) throws Exception {
        File dir = Facturen.dir(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("Opslagmap maken lukt niet");
        JsonFileStore.write(file(c), d.toString(), t -> new JSONObject(t));
    }

    /** Opbouw controleren (ook na terugzetten): bekende velden, begrensd. Zout erbij als het er nog niet is. (zonder Android) */
    static JSONObject normaal(JSONObject in) {
        JSONObject o = new JSONObject();
        try {
            String zout = in == null ? "" : in.optString("zout");
            if (!zout.matches("[0-9a-f]{16,64}")) {
                byte[] b = new byte[16];
                new java.security.SecureRandom().nextBytes(b);
                StringBuilder s = new StringBuilder();
                for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x));
                zout = s.toString();
            }
            o.put("v", 1).put("zout", zout);
            JSONObject lev = new JSONObject(), li = in == null ? null : in.optJSONObject("lev");
            int n = 0;
            for (Iterator<String> it = li == null ? null : li.keys(); it != null && it.hasNext() && n < MAX_LEV; ) {
                String id = it.next();
                JSONObject x = li.optJSONObject(id);
                if (x == null || id.length() > 80) continue;
                lev.put(id, levNormaal(x));
                n++;
            }
            o.put("lev", lev);
        } catch (Exception ignored) { }
        return o;
    }

    private static JSONObject levNormaal(JSONObject x) throws Exception {
        JSONObject o = new JSONObject(), labels = new JSONObject(), li = x.optJSONObject("labels");
        for (String v : VELDEN) {
            JSONArray a = li == null ? null : li.optJSONArray(v), b = new JSONArray();
            for (int i = 0; a != null && i < a.length() && b.length() < MAX_LABELS; i++) { String l = a.optString(i); if (labelOk(l)) b.put(l); }
            if (b.length() > 0) labels.put(v, b);
        }
        o.put("labels", labels);
        for (String k : new String[]{"geen", "wel"}) {
            JSONArray a = x.optJSONArray(k), b = new JSONArray();
            for (int i = 0; a != null && i < a.length() && b.length() < MAX_SOORT; i++) {
                JSONObject p = a.optJSONObject(i);
                if (p == null) continue;
                String pb = cap(p.optString("b"), 60), po = cap(p.optString("o"), 60);
                if (!pb.isEmpty() || !po.isEmpty()) b.put(new JSONObject().put("b", pb).put("o", po).put("t", p.optLong("t")));
            }
            o.put(k, b);
        }
        return o;
    }

    private static String cap(String s, int n) { String v = s == null ? "" : s.trim(); return v.length() > n ? v.substring(0, n) : v; }

    /** Een label: alleen letters, spaties en een punt, 3–30 tekens, hooguit 3 woorden. */
    static boolean labelOk(String l) {
        return l != null && l.matches("[\\p{L}][\\p{L} .]{1,28}[\\p{L}.]") && l.trim().split("\\s+").length <= 3;
    }

    /** De kennis van één leverancier (of null). */
    static JSONObject voor(Context c, String lev) { return leert(lev) ? alles(c).optJSONObject("lev").optJSONObject(lev) : null; }

    /** Kort, niet terug te rekenen kenmerk van een leverancier voor het logboek. */
    static String levHash(String zout, String lev) {
        if (lev == null || lev.isEmpty()) return "-";
        if (!leert(lev)) return lev.equals(Bonnetjes.BON) ? "bon" : lev.equals(FacturenDossier.HANDMATIG) ? "hand" : "nh";
        if (lev.startsWith("@")) { try { return "A" + AppData.sha256((zout + "|" + lev).getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 6); } catch (Exception e) { return "?"; } }
        try { return "L" + AppData.sha256((zout + "|" + lev).getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 6); }
        catch (Exception e) { return "?"; }
    }

    static String levHash(Context c, String lev) { return levHash(alles(c).optString("zout"), lev); }

    // ================= velden: het woord voor de waarde =================

    private static final Pattern DATUM_IN_TEKST = Pattern.compile("(?iu)" + FacturenDossier.DATUM_RUIM);
    private static final Pattern BEDRAG_IN_TEKST = Pattern.compile("(?iu)(-?\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|-?\\d+[.,]\\d{2})(?![\\d]|[.,]\\d)");

    /**
     * Het woord (of de woorden) vlak voor waarde in de tekst: op dezelfde regel, of de regel erboven als die alleen dat woord
     * is. "" als de waarde niet in de tekst staat of er geen bruikbaar woord voor staat. (zonder Android)
     */
    static String labelVan(String tekst, String veld, String waarde) {
        if (tekst == null || waarde == null || waarde.trim().isEmpty()) return "";
        String t = tekst.replace(' ', ' ').replace('\t', ' ');
        Matcher m;
        if ("nummer".equals(veld)) m = Pattern.compile("(?i)(?<![A-Za-z0-9])" + Pattern.quote(waarde.trim()) + "(?![A-Za-z0-9])").matcher(t);
        else if ("datum".equals(veld) || "vervaldatum".equals(veld)) m = DATUM_IN_TEKST.matcher(t);
        else if ("bedrag".equals(veld) || "btw".equals(veld)) m = BEDRAG_IN_TEKST.matcher(t);
        else return "";
        String doel = "bedrag".equals(veld) || "btw".equals(veld) ? FacturenDossier.bedrag(waarde) : waarde.trim();
        int n = 0;
        while (m.find() && n++ < 200) {
            String gevonden = m.group();
            boolean zelfde = "nummer".equals(veld) ? true : "bedrag".equals(veld) || "btw".equals(veld) ? doel != null && doel.equals(FacturenDossier.bedrag(gevonden)) : doel.equals(FacturenDossier.datum(gevonden));
            if (!zelfde) continue;
            String l = labelVoor(t, m.start());
            if (!l.isEmpty()) return l;
        }
        return "";
    }

    private static String labelVoor(String t, int pos) {
        int bol = t.lastIndexOf('\n', pos - 1) + 1;
        // Hooguit de laatste 80 tekens: een label is kort (labelOk), en zo blijft het zoekpatroon hieronder lineair,
        // ook bij een lange regel zonder scheidingstekens in een PDF van buiten.
        String voor = t.substring(Math.max(bol, pos - 80), pos);
        // Vlak voor de waarde: hooguit wat scheidingstekens (":", "#", "€", "nr."), daarvoor de woorden
        Matcher x = Pattern.compile("(?iu)((?:[\\p{L}]+\\.?\\s+){0,2}[\\p{L}]+\\.?)[\\s:#€=-]{0,8}(?:eur\\s*)?$").matcher(voor);
        if (x.find()) {
            String l = netjes(x.group(1));
            if (labelOk(l) && !l.matches("(?i)eur|euro|€")) return l;
        }
        if (!t.substring(bol, pos).trim().isEmpty()) return ""; // er staat iets anders voor (een andere waarde): niet raden
        // De waarde staat vooraan: het woord op de regel erboven (alleen als die regel niets anders bevat)
        int eind = bol - 1;
        if (eind <= 0) return "";
        int begin = t.lastIndexOf('\n', eind - 1) + 1;
        if (eind - begin > 200) return ""; // een label is kort; een lange regel erboven is geen label (en blijft zo snel)
        String boven = netjes(t.substring(begin, eind).replaceAll("[:#]+\\s*$", ""));
        return labelOk(boven) ? boven : "";
    }

    private static String netjes(String s) { return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT); }

    /** De waarde achter een geleerd label, genormaliseerd zoals herken() het bewaart; null als niet gevonden. (zonder Android) */
    static String vind(String tekst, String veld, String label) {
        if (tekst == null || !labelOk(label)) return null;
        String t = tekst.replace(' ', ' ').replace('\t', ' ');
        String l = "(?<![\\p{L}])" + Pattern.quote(label).replace(" ", "\\E\\s+\\Q") + "[\\s:#€=-]{0,8}(?:eur\\s*)?";
        String w;
        if ("nummer".equals(veld)) w = "([A-Z0-9][A-Z0-9./-]{2,30})";
        else if ("datum".equals(veld) || "vervaldatum".equals(veld)) w = "(" + FacturenDossier.DATUM_RUIM + ")";
        else w = "(-?\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|-?\\d+[.,]\\d{2})(?![\\d]|[.,]\\d)";
        Matcher m = Pattern.compile("(?iu)" + l + "(?:\\n\\s*)?" + w).matcher(t);
        String laatste = null;
        while (m.find()) {
            String v = m.group(1);
            if ("nummer".equals(veld)) { v = v.replaceAll("[./-]+$", ""); if (FacturenDossier.geldigNummer(v)) return v; }
            else if ("datum".equals(veld) || "vervaldatum".equals(veld)) { String d = FacturenDossier.datum(v); if (d != null) return d; }
            else { String b = FacturenDossier.bedrag(v); if (b != null) laatste = b; } // een bedrag: het laatste (het eindtotaal staat onderaan)
        }
        return laatste;
    }

    /** Hetzelfde als de waarde die Rene invulde (zoals herken() het bewaart). (zonder Android) */
    static boolean zelfdeWaarde(String veld, String a, String b) {
        if (a == null || b == null) return false;
        if ("nummer".equals(veld)) return a.trim().equalsIgnoreCase(b.trim());
        if ("datum".equals(veld) || "vervaldatum".equals(veld)) { String x = FacturenDossier.datum(a), y = FacturenDossier.datum(b); return x != null && x.equals(y); }
        String x = FacturenDossier.bedrag(a), y = FacturenDossier.bedrag(b);
        return x != null && x.equals(y);
    }

    /**
     * Een label dat al vast bij een ander veld hoort ("datum" bij de vervaldatum, "subtotaal" of "totaal" bij de btw) leert
     * Tools niet: dat zou bij de volgende factuur het verkeerde veld vullen. (zonder Android)
     */
    static boolean labelBotst(String veld, String label) {
        String l = label == null ? "" : label.trim().toLowerCase(Locale.ROOT);
        String[][] vast = {
                {"nummer", FacturenDossier.L_NUMMER}, {"datum", FacturenDossier.L_DATUM}, {"vervaldatum", FacturenDossier.L_VERVAL},
                {"bedrag", FacturenDossier.L_BEDRAG}, {"btw", "btw|totaal btw|btw[- ]?bedrag|bedrag btw|omzetbelasting"}, {"", FacturenDossier.L_ANDERS}};
        boolean eigen = false;
        for (String[] x : vast) if (x[0].equals(veld) && l.matches("(?iu)(?:" + x[1] + ")\\.?")) eigen = true;
        if (eigen) return false;
        for (String[] x : vast) if (!x[0].equals(veld) && l.matches("(?iu)(?:" + x[1] + ")\\.?")) return true;
        return false;
    }

    /** Geleerde labels toepassen: wat via een geleerd label gevonden wordt, gaat voor. hoe krijgt "geleerd". (zonder Android) */
    static void pasToe(JSONObject meta, String tekst, JSONObject geleerd, JSONObject hoe) {
        JSONObject labels = geleerd == null ? null : geleerd.optJSONObject("labels");
        if (labels == null || tekst == null) return;
        for (String v : VELDEN) {
            JSONArray a = labels.optJSONArray(v);
            for (int i = 0; a != null && i < a.length(); i++) {
                String w = vind(tekst, v, a.optString(i));
                if (w == null) continue;
                try { meta.put(v, w); if (hoe != null) hoe.put(v, "geleerd"); } catch (Exception ignored) { }
                break;
            }
        }
    }

    /** Een label bovenaan de lijst van dit veld zetten (nieuwste eerst, hooguit MAX_LABELS). Geeft true als er iets veranderde. (zonder Android) */
    static boolean leerLabel(JSONObject lev, String veld, String label) throws Exception {
        if (!labelOk(label)) return false;
        JSONObject labels = lev.optJSONObject("labels");
        if (labels == null) { labels = new JSONObject(); lev.put("labels", labels); }
        JSONArray a = labels.optJSONArray(veld), b = new JSONArray().put(label);
        if (a != null && a.length() > 0 && label.equals(a.optString(0))) return false;
        for (int i = 0; a != null && i < a.length() && b.length() < MAX_LABELS; i++) if (!label.equals(a.optString(i))) b.put(a.optString(i));
        labels.put(veld, b);
        return true;
    }

    /** "geen" of "wel" onthouden voor deze vorm van bijlage en onderwerp; haalt dezelfde vorm uit de andere lijst. (zonder Android) */
    static void leerSoort(JSONObject lev, boolean geen, String bijlage, String onderwerp, long nu) throws Exception {
        String pb = FacturenSoort.patroon(bijlage), po = FacturenSoort.patroon(onderwerp);
        // Alleen vormen met een echt woord: "#" of "scan #" zou op elke bijlage passen.
        if (!FacturenSoort.leerbaar(pb)) pb = "";
        if (!FacturenSoort.leerbaar(po)) po = "";
        if (pb.isEmpty() && po.isEmpty()) return;
        String in = geen ? "geen" : "wel", uit = geen ? "wel" : "geen";
        JSONArray weg = lev.optJSONArray(uit), w2 = new JSONArray();
        for (int i = 0; weg != null && i < weg.length(); i++) { JSONObject p = weg.optJSONObject(i); if (p != null && !(pb.isEmpty() ? po.equals(p.optString("o")) && p.optString("b").isEmpty() : pb.equals(p.optString("b")))) w2.put(p); }
        lev.put(uit, w2);
        JSONArray a = lev.optJSONArray(in), b = new JSONArray().put(new JSONObject().put("b", pb).put("o", po).put("t", nu));
        for (int i = 0; a != null && i < a.length() && b.length() < MAX_SOORT; i++) {
            JSONObject p = a.optJSONObject(i);
            if (p != null && !(pb.equals(p.optString("b")) && po.equals(p.optString("o")))) b.put(p);
        }
        lev.put(in, b);
    }

    private static JSONObject levVan(JSONObject d, String id) throws Exception {
        JSONObject l = d.getJSONObject("lev"), x = l.optJSONObject(id);
        if (x == null) { x = levNormaal(new JSONObject()); l.put(id, x); }
        return x;
    }

    // ================= logboek (vaste woorden, geen gegevens) =================

    /** Eén regel over een nieuw (of opnieuw gelezen) document. (zonder Android) */
    static String logDocument(String wanneer, String bron, JSONObject meta, JSONObject hoe, JSONObject soort, boolean tekst, String lev) {
        StringBuilder b = new StringBuilder(wanneer).append(": bron=").append(bron == null || bron.isEmpty() ? "-" : bron);
        if (soort != null && soort.length() > 0) b.append(" soort=").append(soort.optString("soort")).append(" score=").append(soort.optInt("score"));
        b.append(" tekst=").append(tekst ? "ja" : "nee");
        for (String v : VELDEN) {
            String k = "vervaldatum".equals(v) ? "verval" : v;
            boolean ja = meta != null && !meta.optString(v).isEmpty();
            String h = hoe == null ? "ja" : hoe.optString(v, "ja");
            b.append(' ').append(k).append('=').append(ja ? (FacturenSoort.code(h) ? h : "ja") : "-");
        }
        if (soort != null && soort.length() > 0) b.append(" redenen=").append(FacturenSoort.redenen(soort));
        return b.append(" lev=").append(lev).toString();
    }

    // ================= met Android =================

    /** Een nieuw document: velden herkennen (met wat geleerd is), en bij een bijlage uit de mail beoordelen of het een factuur is. */
    static JSONObject herkenning(Context c, String lev, String tekst, String naam, JSONObject bron, boolean mail, JSONObject meta, JSONObject hoe) {
        JSONObject geleerd = voor(c, lev); // de velden zijn al met deze kennis gelezen (FacturenDossier.herken)
        JSONObject soort = mail ? FacturenSoort.beoordeel(tekst, meta, bron == null ? naam : bron.optString("bijlage", naam), bron == null ? "" : bron.optString("onderwerp"), geleerd) : new JSONObject();
        try {
            JSONObject h = new JSONObject().put("hoe", hoe).put("t", System.currentTimeMillis()).put("versie", FacturenDossier.HERKEN_VERSIE);
            if (soort.length() > 0) h.put("soort", soort.optString("soort")).put("score", soort.optInt("score")).put("redenen", soort.optJSONArray("redenen"));
            return h;
        } catch (Exception e) { return new JSONObject(); }
    }

    static void log(Context c, String regel) { try { App.log(c, LOG, regel); } catch (Throwable ignored) { } }

    /**
     * Rene paste de gegevens aan (FacturenDossier.meta): per veld noteren wat de herkenning deed, en het woord voor de juiste
     * waarde onthouden. Daarna de andere facturen van deze leverancier opnieuw lezen. Op een eigen draad (leest de PDF).
     */
    static void naCorrectie(Context c, String sha, JSONObject oud, JSONObject nieuw) {
        try {
            JSONObject s = FacturenDossier.alle(c).optJSONObject(sha);
            if (s == null || oud == null) return;
            String lev = s.optString("leverancier");
            JSONObject h = s.optJSONObject("herkenning"), hoe = h == null ? null : h.optJSONObject("hoe");
            String tekst = null;
            int geleerd = 0;
            JSONObject d = alles(c);
            String zout = d.optString("zout"), lh = levHash(zout, lev);
            for (String v : VELDEN) {
                String was = oud.optString(v), nu = nieuw.optString(v);
                if (was.equals(nu)) continue;
                String hoeWas = was.isEmpty() ? "-" : hoe == null ? "?" : hoe.optString(v, "?");
                if (!FacturenSoort.code(hoeWas) && !"?".equals(hoeWas)) hoeWas = "?";
                String wat = nu.isEmpty() ? "leeg" : was.isEmpty() ? "ingevuld" : "anders";
                boolean ok = false;
                if (!nu.isEmpty() && leert(lev)) {
                    if (tekst == null) {
                        try (FacturenKluis.Stuk st = FacturenKluis.open(c, s)) { tekst = st == null ? "" : FacturenDossier.tekst(st.f); }
                    }
                    String label = labelVan(tekst, v, nu);
                    // Alleen leren als dat label bij een volgende factuur ook echt deze waarde zou geven.
                    if (!label.isEmpty() && !labelBotst(v, label) && zelfdeWaarde(v, nu, vind(tekst, v, label))) {
                        synchronized (Facturen.LOCK) {
                            JSONObject d2 = alles(c);
                            if (leerLabel(levVan(d2, lev), v, label)) { bewaar(c, d2); ok = true; geleerd++; }
                        }
                    }
                }
                log(c, "correctie: veld=" + ("vervaldatum".equals(v) ? "verval" : v) + " was=" + hoeWas + " nu=" + wat + " eerst=" + (FacturenDossier.zelfVeld(oud, v) ? "zelf" : "herkend")
                        + " geleerd=" + (ok ? "ja" : "nee") + " lev=" + lh);
            }
            if (geleerd > 0) opnieuwLeverancier(c, lev, sha);
        } catch (Throwable e) { log(c, "correctie: leren lukte niet (" + e.getClass().getSimpleName() + ")"); }
    }

    /** Na iets nieuws geleerd: de andere facturen van deze leverancier (niet zelf ingevuld) opnieuw lezen. */
    static void opnieuwLeverancier(Context c, String lev, String behalve) {
        JSONObject geleerd = voor(c, lev);
        if (geleerd == null || !PdfDoc.canText()) return;
        java.util.List<JSONObject> lees = new java.util.ArrayList<>();
        JSONObject all = FacturenDossier.alle(c);
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            JSONObject s = all.optJSONObject(it.next());
            if (s == null || !lev.equals(s.optString("leverancier")) || s.optString("sha").equals(behalve)) continue;
            JSONObject m = s.optJSONObject("meta");
            if (FacturenDossier.alleZelf(m)) continue;
            lees.add(s);
            if (lees.size() >= 200) break;
        }
        java.util.Map<String, JSONObject[]> nieuw = new java.util.LinkedHashMap<>();
        for (JSONObject s : lees) {
            String tekst;
            try (FacturenKluis.Stuk st = FacturenKluis.open(c, s)) { tekst = st == null ? "" : FacturenDossier.tekst(st.f); } catch (Throwable e) { continue; }
            if (tekst.isEmpty()) continue;
            JSONObject hoe = new JSONObject();
            JSONObject m = FacturenDossier.herken(tekst + "\n" + FacturenDossier.naamZonderSha(s.optString("origineel"), s.optString("sha")), geleerd, hoe);
            nieuw.put(s.optString("sha"), new JSONObject[]{m, hoe});
        }
        int beter = 0, anders = 0;
        try {
            synchronized (Facturen.LOCK) {
                JSONObject a2 = FacturenDossier.alle(c);
                for (java.util.Map.Entry<String, JSONObject[]> e : nieuw.entrySet()) {
                    JSONObject s = a2.optJSONObject(e.getKey());
                    if (s == null) continue;
                    JSONObject oud = s.optJSONObject("meta");
                    if (FacturenDossier.alleZelf(oud)) continue; // intussen helemaal met de hand ingevuld (zelf ingevulde velden houdt aanvullen)
                    JSONObject m = FacturenDossier.aanvullen(oud, e.getValue()[0]);
                    for (String v : VELDEN) if (!m.optString(v).equals(oud == null ? "" : oud.optString(v))) { anders++; break; }
                    if (FacturenDossier.gevuld(m) > FacturenDossier.gevuld(oud)) beter++;
                    s.put("meta", m);
                    JSONObject h = s.optJSONObject("herkenning");
                    if (h == null) { h = new JSONObject(); s.put("herkenning", h); }
                    h.put("hoe", e.getValue()[1]);
                }
                FacturenDossier.bewaar(c, a2);
                for (String sha : nieuw.keySet()) { JSONObject s = a2.optJSONObject(sha); if (s != null) FacturenKluis.bijwerken(c, s); }
            }
        } catch (Throwable e) { log(c, "opnieuw lezen na leren lukte niet (" + e.getClass().getSimpleName() + ")"); return; }
        log(c, "opnieuw gelezen na leren: " + nieuw.size() + " documenten, " + anders + " anders, " + beter + " vollediger lev=" + levHash(c, lev));
    }

    /** Rene: dit document uit het dossier is geen factuur. Uit het dossier (en de kluis) en onthouden voor deze vorm van bijlage. */
    static void geenFactuur(Context c, String sha) throws Exception {
        JSONObject s = FacturenDossier.alle(c).optJSONObject(sha);
        if (s == null) throw new Exception("Factuur niet gevonden in het dossier");
        String lev = s.optString("leverancier");
        JSONObject bron = s.optJSONObject("bron"), h = s.optJSONObject("herkenning");
        FacturenDossier.verwijder(c, sha, false); // eerst weg: lukt dat niet, dan ook niets leren
        if (leert(lev) && bron != null) {
            synchronized (Facturen.LOCK) {
                JSONObject d = alles(c);
                leerSoort(levVan(d, lev), true, bron.optString("bijlage", s.optString("origineel")), bron.optString("onderwerp"), System.currentTimeMillis());
                bewaar(c, d);
            }
        }
        log(c, "oordeel: geen factuur (zelf) bron=" + (bron == null ? "-" : FacturenSoort.code(bron.optString("soort")) ? bron.optString("soort") : "-")
                + " score=" + (h == null || !h.has("score") ? "-" : String.valueOf(h.optInt("score")))
                + " redenen=" + FacturenSoort.redenen(h) + " lev=" + levHash(c, lev));
    }

    // ================= overgeslagen: geen factuur (keuze van Rene: meteen overslaan, met een lijst om te herstellen) =================

    static final int MAX_OVER = 300, MAX_TOCH = 500;

    static File overFile(Context c) { return new File(Facturen.dir(c), "overgeslagen.json"); }

    /** De sleutel van de afzender als er (nog) geen leverancier bij hoort: "@" + domein of adres. (zonder Android) */
    static String afzenderSleutel(JSONObject km) {
        if (km == null) return "";
        String v = "domein".equals(km.optString("soort")) && !km.optString("domein").isEmpty() ? km.optString("domein") : km.optString("adres");
        v = v.toLowerCase(Locale.ROOT).trim();
        return v.isEmpty() || v.length() > 78 ? "" : "@" + v;
    }

    /** Wat er geleerd is over de soort voor deze sleutels samen (leverancier en afzender): {labels, geen, wel}. (zonder Android) */
    static JSONObject samen(JSONObject d, String... sleutels) {
        JSONObject uit = null;
        JSONObject l = d == null ? null : d.optJSONObject("lev");
        for (String k : sleutels) {
            JSONObject x = k == null || k.isEmpty() || l == null ? null : l.optJSONObject(k);
            if (x == null) continue;
            try {
                if (uit == null) { uit = new JSONObject(x.toString()); continue; }
                for (String w : new String[]{"geen", "wel"}) {
                    JSONArray a = uit.optJSONArray(w), b = x.optJSONArray(w);
                    if (a == null) { a = new JSONArray(); uit.put(w, a); }
                    for (int i = 0; b != null && i < b.length(); i++) a.put(b.get(i));
                }
            } catch (Exception ignored) { }
        }
        return uit;
    }

    static JSONObject overgeslagen(Context c) {
        synchronized (Facturen.LOCK) {
            try { return new JSONObject(JsonFileStore.read(overFile(c), t -> new JSONObject(t))); } catch (Exception e) { return new JSONObject(); }
        }
    }

    /** Een bijlage die geen factuur leek: niet bewaard, wel in de lijst (afzender, onderwerp, naam, datum), nieuwste eerst. */
    static void overslaan(Context c, String mailbron, Facturen.Pdf p, String sleutel, JSONObject soort) {
        try {
            JSONObject b = p.bron == null ? new JSONObject() : p.bron;
            JSONObject x = new JSONObject().put("sha", p.sha).put("mailbron", mailbron).put("sleutel", sleutel)
                    .put("afzender", cap(b.optString("afzenderNaam", b.optString("afzender")), 120)).put("onderwerp", cap(b.optString("onderwerp"), 200))
                    .put("bijlage", cap(b.optString("bijlage", p.naam), 200)).put("maildatum", b.optLong("maildatum")).put("t", System.currentTimeMillis())
                    .put("score", soort.optInt("score")).put("redenen", soort.optJSONArray("redenen"));
            synchronized (Facturen.LOCK) {
                JSONObject o = overgeslagen(c);
                JSONArray a = o.optJSONArray("lijst"), n = new JSONArray().put(x);
                for (int i = 0; a != null && i < a.length() && n.length() < MAX_OVER; i++) { JSONObject y = a.optJSONObject(i); if (y != null && !p.sha.equals(y.optString("sha"))) n.put(y); }
                o.put("v", 1).put("lijst", n);
                File dir = Facturen.dir(c);
                if (!dir.isDirectory() && !dir.mkdirs()) return;
                JsonFileStore.write(overFile(c), o.toString(), t -> new JSONObject(t));
            }
        } catch (Throwable ignored) { }
    }

    /**
     * Rene: dit overgeslagen document is toch een factuur. Onthouden ("wel"), uit de lijst, en de mailbron haalt die mail de
     * volgende keer opnieuw op (vanaf die mail; wat al binnen is, slaat hij over).
     */
    static void tochFactuur(Context c, String sha) throws Exception {
        JSONObject x = null;
        synchronized (Facturen.LOCK) {
            JSONObject o = overgeslagen(c);
            JSONArray a = o.optJSONArray("lijst"), n = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) { JSONObject y = a.optJSONObject(i); if (y == null) continue; if (sha.equals(y.optString("sha"))) x = y; else n.put(y); }
            if (x == null) throw new Exception("Niet meer in de lijst");
            String sl = x.optString("sleutel");
            if (leert(sl)) {
                JSONObject d = alles(c);
                leerSoort(levVan(d, sl), false, x.optString("bijlage"), x.optString("onderwerp"), System.currentTimeMillis());
                bewaar(c, d);
            }
            String mb = x.optString("mailbron");
            JSONObject t = Facturen.toestand(c, mb), vw = t.optJSONObject("verwerkt");
            if (vw != null) vw.remove(sha);
            JSONObject w = new JSONObject();
            if (vw != null) w.put("verwerkt", vw);
            long md = x.optLong("maildatum");
            long al = t.optLong("mailSinds");
            if (md > 0 && (al <= 0 || md < al)) w.put("mailSinds", md).put("mailMeer", true); // binnen het uur opnieuw (FacturenJob)
            Facturen.werkBij(c, mb, w);
            // Deze bijlage nooit meer overslaan, ook niet als hij er nog steeds niet als factuur uitziet
            JSONArray toch = o.optJSONArray("toch"), t2 = new JSONArray().put(sha);
            for (int i = 0; toch != null && i < toch.length() && t2.length() < MAX_TOCH; i++) if (!sha.equals(toch.optString(i))) t2.put(toch.optString(i));
            o.put("lijst", n).put("toch", t2);
            JsonFileStore.write(overFile(c), o.toString(), q -> new JSONObject(q));
        }
        log(c, "oordeel: wel factuur (zelf, was overgeslagen) score=" + x.optInt("score") + " redenen=" + FacturenSoort.redenen(x) + " lev=" + levHash(c, x.optString("sleutel")));
    }

    /** Zei Rene bij deze bijlage al "toch een factuur"? Dan nooit overslaan. */
    static boolean toch(JSONObject over, String sha) {
        JSONArray a = over == null ? null : over.optJSONArray("toch");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optString(i).equals(sha)) return true;
        return false;
    }

    /** Uit de lijst halen zonder iets te doen (Klopt: geen factuur). */
    static void overgeslagenWeg(Context c, String sha) throws Exception {
        synchronized (Facturen.LOCK) {
            JSONObject o = overgeslagen(c);
            JSONArray a = o.optJSONArray("lijst"), n = new JSONArray();
            for (int i = 0; a != null && i < a.length(); i++) { JSONObject y = a.optJSONObject(i); if (y != null && (sha.isEmpty() ? false : !sha.equals(y.optString("sha")))) n.put(y); }
            o.put("lijst", n);
            JsonFileStore.write(overFile(c), o.toString(), q -> new JSONObject(q));
        }
    }

    /** Leveranciers samengevoegd: wat bij van geleerd is, komt bij naar. */
    static void samenvoegen(Context c, String van, String naar) {
        try {
            synchronized (Facturen.LOCK) {
                JSONObject d = alles(c), l = d.getJSONObject("lev"), a = l.optJSONObject(van);
                if (a == null || !leert(naar)) return;
                JSONObject b = levVan(d, naar);
                JSONObject la = a.optJSONObject("labels");
                for (String v : VELDEN) {
                    JSONArray x = la == null ? null : la.optJSONArray(v);
                    for (int i = x == null ? -1 : x.length() - 1; i >= 0; i--) {
                        JSONObject bl = b.optJSONObject("labels"); JSONArray bv = bl == null ? null : bl.optJSONArray(v);
                        boolean al = false;
                        for (int j = 0; bv != null && j < bv.length(); j++) if (x.optString(i).equals(bv.optString(j))) al = true;
                        if (!al && (bv == null || bv.length() < MAX_LABELS)) leerLabel(b, v, x.optString(i));
                    }
                }
                for (String k : new String[]{"geen", "wel"}) {
                    JSONArray x = a.optJSONArray(k), y = b.optJSONArray(k);
                    for (int i = 0; x != null && y != null && i < x.length() && y.length() < MAX_SOORT; i++) y.put(x.get(i));
                }
                l.remove(van);
                bewaar(c, d);
            }
        } catch (Throwable ignored) { }
    }
}
