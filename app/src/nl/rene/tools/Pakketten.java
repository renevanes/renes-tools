package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Pakketten: zendingen volgen bij DHL, PostNL, DPD en GLS (wens van Rene, 02-12-2026). Opslag in
 * {@code pakketten/pakketten.json} (gaat mee in "Alle appgegevens"): de zendingen met hun laatste stand, de instellingen en
 * wat de mail al bekeek. Tools vraagt de stand alleen bij de vervoerder zelf (https, de code en waar nodig de postcode); er
 * gaat niets naar een andere dienst. Belangrijke momenten (bezorgmoment bekend, bezorger onderweg, afhaalpunt, bezorgd,
 * probleem, retour) komen via de Signalen-bron "pakketten" als melding.
 */
final class Pakketten {
    private Pakketten() { }

    static final String DIR = "pakketten";
    static final int VERSIE = 1, MAX = 100, MAX_MOMENTEN = 12, MAX_WEG = 300;
    static final long MIN = 60_000L, UUR = 3_600_000L, DAG = 86_400_000L;
    /** Na zoveel dagen zonder bezorging kijkt Tools niet meer vanzelf (een code die nooit iets doet). */
    static final long OPGEVEN = 45 * DAG;
    static final int[] BEWAAR = {0, 3, 7, 14, 30};

    static class Fout extends Exception {
        Fout(String m) { super(m); }
    }

    // ---------------------------------------------------------------- opslag

    static File bestand(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.isDirectory()) d.mkdirs();
        return new File(d, "pakketten.json");
    }

    static JSONObject leeg() throws Exception {
        return new JSONObject().put("versie", VERSIE).put("zendingen", new JSONArray())
                .put("instellingen", standaard(new JSONObject())).put("mail", new JSONObject()).put("weg", new JSONArray());
    }

    /** De instellingen met wat ontbreekt aangevuld. */
    static JSONObject standaard(JSONObject in) throws Exception {
        JSONObject i = new JSONObject();
        i.put("postcode", PakketCode.postcode(in.optString("postcode")));
        // de postcode van jezelf uit Stamgegevens (app-profiel); bijgewerkt als Stamgegevens opent of bewaart
        i.put("stamgegevens", in.optBoolean("stamgegevens", true));
        i.put("stamPostcode", i.optBoolean("stamgegevens") ? PakketCode.postcode(in.optString("stamPostcode")) : "");
        i.put("meldingen", in.optBoolean("meldingen", true));
        i.put("mail", in.optBoolean("mail", false));
        int b = in.optInt("bewaarDagen", 14);
        boolean ok = false;
        for (int x : BEWAAR) ok |= x == b;
        i.put("bewaarDagen", ok ? b : 14);
        return i;
    }

    /** Alles lezen; null = het bestand is er wel maar niet te lezen (dan schrijft Tools er ook niet overheen). */
    static synchronized JSONObject lees(Context c) {
        File f = bestand(c);
        try {
            if (!f.exists()) return leeg();
            byte[] b = PdfTools.readAll(f, 20_000_000L);
            JSONObject d = new JSONObject(new String(b, StandardCharsets.UTF_8));
            if (d.optJSONArray("zendingen") == null) d.put("zendingen", new JSONArray());
            JSONObject in = d.optJSONObject("instellingen") == null ? new JSONObject() : d.optJSONObject("instellingen");
            d.put("instellingen", standaard(in.put("stamPostcode", leesStam(c))));
            if (d.optJSONObject("mail") == null) d.put("mail", new JSONObject());
            if (d.optJSONArray("weg") == null) d.put("weg", new JSONArray());
            return d;
        } catch (Throwable e) {
            return null;
        }
    }

    static synchronized void bewaar(Context c, JSONObject d) throws Exception {
        File f = bestand(c), tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        // de postcode uit Stamgegevens staat apart (stamBestand) en gaat nooit in dit bestand
        JSONObject uit = new JSONObject(d.put("versie", VERSIE).toString());
        if (uit.optJSONObject("instellingen") != null) uit.optJSONObject("instellingen").remove("stamPostcode");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(uit.toString().getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new Fout(Taal.T("Opslaan lukte niet.")); }
    }

    static JSONObject leesOfFout(Context c) throws Fout {
        JSONObject d = lees(c);
        if (d == null) throw new Fout(Taal.T("De gegevens van Pakketten zijn niet leesbaar."));
        return d;
    }

    static JSONObject perId(JSONObject d, String id) {
        JSONArray z = d.optJSONArray("zendingen");
        for (int i = 0; z != null && i < z.length(); i++) if (id.equals(z.optJSONObject(i).optString("id"))) return z.optJSONObject(i);
        return null;
    }

    static JSONObject perCode(JSONObject d, String v, String code) {
        JSONArray z = d.optJSONArray("zendingen");
        for (int i = 0; z != null && i < z.length(); i++) {
            JSONObject o = z.optJSONObject(i);
            if (v.equals(o.optString("vervoerder")) && code.equals(o.optString("code"))) return o;
        }
        return null;
    }

    private static String nieuwId() {
        byte[] b = new byte[6];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder("p");
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x));
        return s.toString();
    }

    static String naam(String s) { return Tekst.kap(PakketStand.schoon(s), 80); }

    // ---------------------------------------------------------------- toevoegen, wijzigen, weg

    /**
     * Een zending toevoegen (of de bestaande met dezelfde code teruggeven). {@code bron}: hand, gedeeld of mail. Een zending
     * die Rene weghaalde, komt niet vanzelf terug uit de mail. Geeft de zending, met "al": true als hij er al stond.
     */
    static JSONObject toevoegen(Context c, String v, String code, String postcode, String land, String naam, String bron, JSONObject mail) throws Exception {
        if (!PakketCode.vervoerder(v)) throw new Fout(Taal.T("Kies de vervoerder."));
        String cd = PakketCode.code(code);
        if (cd.isEmpty()) throw new Fout(Taal.T("Dit is geen volgcode: alleen letters en cijfers, 6 tot 40 tekens."));
        String pc = PakketCode.postcode(postcode);
        if (!postcode.trim().isEmpty() && pc.isEmpty()) throw new Fout(Taal.T("Dit is geen postcode."));
        synchronized (Pakketten.class) {
            JSONObject d = leesOfFout(c);
            JSONObject al = perCode(d, v, cd);
            if (al != null) {
                // weer volgen alleen als Rene hem zelf opnieuw toevoegt; een mail haalt hem niet terug uit Bezorgd
                if (al.optBoolean("archief") && !"mail".equals(bron)) { al.put("archief", false).remove("archiefT"); bewaar(c, d); }
                return new JSONObject(al.toString()).put("al", true);
            }
            if ("mail".equals(bron)) {
                JSONArray weg = d.optJSONArray("weg");
                for (int i = 0; i < weg.length(); i++) if ((v + ":" + cd).equals(weg.optString(i))) return null;
            }
            JSONArray z = d.optJSONArray("zendingen");
            if (z.length() >= MAX) throw new Fout(Taal.T("Er staan al 100 pakketten in de lijst: haal er eerst een paar weg."));
            JSONObject n = new JSONObject().put("id", nieuwId()).put("vervoerder", v).put("code", cd).put("postcode", pc)
                    .put("land", PakketCode.land(land).isEmpty() ? "NL" : PakketCode.land(land)).put("naam", naam(naam)).put("bron", bron)
                    .put("toegevoegd", System.currentTimeMillis()).put("gecontroleerd", 0).put("fout", "").put("fouten", 0)
                    .put("momenten", new JSONArray()).put("archief", false);
            if (mail != null) n.put("mail", mail);
            z.put(n);
            bewaar(c, d);
            App.log(c, "PAKKET", "toegevoegd: " + v + " (" + bron + ")");
            return n;
        }
    }

    /** Naam, postcode of vervoerder aanpassen. Een andere postcode of vervoerder = de stand opnieuw vragen. */
    static JSONObject wijzig(Context c, JSONObject in) throws Exception {
        synchronized (Pakketten.class) {
            JSONObject d = leesOfFout(c);
            JSONObject z = perId(d, in.optString("id"));
            if (z == null) throw new Fout(Taal.T("Dit pakket staat er niet meer."));
            if (in.has("naam")) z.put("naam", naam(in.optString("naam")));
            boolean opnieuw = false;
            if (in.has("postcode")) {
                String pc = PakketCode.postcode(in.optString("postcode"));
                if (!in.optString("postcode").trim().isEmpty() && pc.isEmpty()) throw new Fout(Taal.T("Dit is geen postcode."));
                opnieuw |= !pc.equals(z.optString("postcode"));
                z.put("postcode", pc);
            }
            if (in.has("vervoerder") && PakketCode.vervoerder(in.optString("vervoerder")) && !in.optString("vervoerder").equals(z.optString("vervoerder"))) {
                if (perCode(d, in.optString("vervoerder"), z.optString("code")) != null) throw new Fout(Taal.T("Dit pakket staat er al."));
                z.put("vervoerder", in.optString("vervoerder"));
                opnieuw = true;
            }
            if (in.has("archief")) {
                z.put("archief", in.optBoolean("archief"));
                if (in.optBoolean("archief")) z.put("archiefT", System.currentTimeMillis()); else z.remove("archiefT");
            }
            if (opnieuw) z.remove("stand");
            if (opnieuw) z.put("gecontroleerd", 0).put("fout", "").put("fouten", 0);
            bewaar(c, d);
            return z;
        }
    }

    static void weg(Context c, String id) throws Exception {
        synchronized (Pakketten.class) {
            JSONObject d = leesOfFout(c);
            JSONArray z = d.optJSONArray("zendingen"), nieuw = new JSONArray();
            for (int i = 0; i < z.length(); i++) {
                JSONObject o = z.optJSONObject(i);
                if (id.equals(o.optString("id"))) onthoudWeg(d, o.optString("vervoerder") + ":" + o.optString("code"));
                else nieuw.put(o);
            }
            d.put("zendingen", nieuw);
            bewaar(c, d);
        }
    }

    private static void onthoudWeg(JSONObject d, String k) throws Exception {
        JSONArray w = d.optJSONArray("weg"), n = new JSONArray().put(k);
        for (int i = 0; i < w.length() && n.length() < MAX_WEG; i++) if (!k.equals(w.optString(i))) n.put(w.optString(i));
        d.put("weg", n);
    }

    static JSONObject instellen(Context c, JSONObject in) throws Exception {
        synchronized (Pakketten.class) {
            JSONObject d = leesOfFout(c);
            JSONObject oud = d.optJSONObject("instellingen"), n = new JSONObject(oud.toString());
            if (in.has("postcode")) {
                String pc = PakketCode.postcode(in.optString("postcode"));
                if (!in.optString("postcode").trim().isEmpty() && pc.isEmpty()) throw new Fout(Taal.T("Dit is geen postcode."));
                n.put("postcode", pc);
            }
            for (String k : new String[]{"meldingen", "mail", "stamgegevens"}) if (in.has(k)) n.put(k, in.optBoolean(k));
            if (in.has("bewaarDagen")) n.put("bewaarDagen", in.optInt("bewaarDagen"));
            n = standaard(n);
            if (!n.optBoolean("stamgegevens")) zetStam(c, "");
            d.put("instellingen", n);
            // een andere postcode: wat zonder eigen postcode niet lukte, opnieuw proberen
            if (!eigenPostcode(n).equals(eigenPostcode(oud))) {
                JSONArray z = d.optJSONArray("zendingen");
                for (int i = 0; i < z.length(); i++) if (z.optJSONObject(i).optString("postcode").isEmpty()) z.optJSONObject(i).put("gecontroleerd", 0).put("fouten", 0);
            }
            bewaar(c, d);
            return n;
        }
    }

    // ---------------------------------------------------------------- wanneer kijken

    /** De postcode die mee mag: die van het pakket zelf; die uit de instellingen alleen bij een vervoerder die hem nodig heeft (PostNL, GLS). */
    static String postcodeVan(JSONObject z, JSONObject inst) {
        String pc = z.optString("postcode");
        return pc.isEmpty() && PakketCode.postcodeNodig(z.optString("vervoerder")) ? eigenPostcode(inst) : pc;
    }

    /** De postcode uit de instellingen: zelf ingevuld gaat voor, anders die uit Stamgegevens (als dat aan staat). */
    static String eigenPostcode(JSONObject inst) {
        String pc = inst.optString("postcode");
        return !pc.isEmpty() ? pc : inst.optBoolean("stamgegevens", true) ? inst.optString("stamPostcode") : "";
    }

    /**
     * Stamgegevens opende of bewaarde: de postcode van jezelf (app-profiel → persoon) overnemen, als dat aan staat. Alleen
     * de postcode; leeg = niet (meer) bekend. Wat zonder postcode niet lukte, probeert Tools daarna opnieuw.
     */
    static boolean uitStamgegevens(Context c, String postcode) throws Exception {
        String pc = PakketCode.postcode(postcode);
        synchronized (Pakketten.class) {
            // alleen als Pakketten al in gebruik is: anders komt je postcode niet in een bestand van een tool die je niet gebruikt
            if (!new File(new File(c.getFilesDir(), DIR), "pakketten.json").exists()) return false;
            JSONObject d = lees(c);
            if (d == null) return false;
            JSONObject inst = d.optJSONObject("instellingen");
            if (!inst.optBoolean("stamgegevens", true)) { zetStam(c, ""); return false; }
            if (pc.equals(inst.optString("stamPostcode"))) return false;
            String voor = eigenPostcode(inst);
            zetStam(c, pc);
            inst.put("stamPostcode", pc);
            boolean anders = !eigenPostcode(inst).equals(voor);
            if (anders) {
                JSONArray z = d.optJSONArray("zendingen");
                for (int i = 0; i < z.length(); i++) if (z.optJSONObject(i).optString("postcode").isEmpty()) z.optJSONObject(i).put("gecontroleerd", 0).put("fouten", 0);
                bewaar(c, d);
            }
            App.log(c, "PAKKET", pc.isEmpty() ? "postcode uit stamgegevens: geen" : "postcode uit stamgegevens bijgewerkt");
            return anders;
        }
    }

    /**
     * De kopie van de postcode uit Stamgegevens staat in een eigen bestand dat nergens mee gaat (AppData.PATH_SKIP), net als
     * Stamgegevens zelf alleen op deze telefoon staat; na terugzetten komt hij terug zodra Stamgegevens weer opent.
     */
    static File stamBestand(Context c) { return new File(new File(c.getFilesDir(), DIR), STAM); }
    static final String STAM = "stamgegevens.json";

    static String leesStam(Context c) {
        try {
            File f = stamBestand(c);
            if (!f.isFile() || f.length() > 1000) return "";
            return PakketCode.postcode(new JSONObject(new String(PdfTools.readAll(f, 1000), StandardCharsets.UTF_8)).optString("postcode"));
        } catch (Throwable e) { return ""; }
    }

    static void zetStam(Context c, String pc) throws Exception {
        File f = stamBestand(c);
        if (pc.isEmpty()) { if (f.exists() && !f.delete()) throw new Fout(Taal.T("Opslaan lukte niet.")); return; }
        File tmp = new File(f.getParentFile(), STAM + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(new JSONObject().put("postcode", pc).toString().getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new Fout(Taal.T("Opslaan lukte niet.")); }
    }

    /** Stamgegevens is gewist: de kopie van de postcode ook weg. */
    static void stamWeg(Context c) {
        synchronized (Pakketten.class) { try { File f = stamBestand(c); if (f.exists()) f.delete(); } catch (Throwable ignored) { } }
    }

    /** Wanneer deze zending weer aan de beurt is (Long.MAX_VALUE = niet meer vanzelf). */
    static long aanDeBeurt(JSONObject z, JSONObject inst, long nu, TimeZone tz) {
        if (z.optBoolean("archief")) return Long.MAX_VALUE;
        JSONObject s = z.optJSONObject("stand");
        String fase = s == null ? "" : s.optString("fase");
        if (PakketStand.BEZORGD.equals(fase)) return Long.MAX_VALUE;
        if (PakketStand.RETOUR.equals(fase) && nu - laatsteGebeurtenis(s) > RETOUR_STIL) return Long.MAX_VALUE; // een retour: tot het een week stil is
        if (nu - z.optLong("toegevoegd") > OPGEVEN) return Long.MAX_VALUE;
        if (PakketCode.postcodeNodig(z.optString("vervoerder")) && postcodeVan(z, inst).isEmpty()) return Long.MAX_VALUE;
        long laatst = z.optLong("gecontroleerd");
        int fouten = z.optInt("fouten");
        if (fouten > 0) return laatst + Math.min(6 * UUR, UUR << Math.min(fouten - 1, 3));
        long elke;
        JSONObject eta = s == null ? null : s.optJSONObject("eta");
        boolean vandaag = eta != null && Regio.dayKey(tz, eta.optLong("van")).equals(Regio.dayKey(tz, nu));
        if (PakketStand.BEZORGER.equals(fase) || vandaag) elke = 20 * MIN;
        else if (PakketStand.VOORGEMELD.equals(fase) || PakketStand.AFHAALPUNT.equals(fase)) elke = 3 * UUR;
        else elke = UUR;
        return laatst + elke;
    }

    static long volgende(JSONObject d, long nu, TimeZone tz) {
        long v = Long.MAX_VALUE;
        JSONArray z = d.optJSONArray("zendingen");
        JSONObject inst = d.optJSONObject("instellingen");
        for (int i = 0; z != null && i < z.length(); i++) v = Math.min(v, aanDeBeurt(z.optJSONObject(i), inst, nu, tz));
        return v;
    }

    /** Bezorgde (of teruggestuurde) zendingen na het aantal dagen uit de instellingen weg (0 = nooit). */
    static final long RETOUR_STIL = 7 * DAG;

    /** Het tijdstip van de nieuwste gebeurtenis van de vervoerder (0 = geen). */
    static long laatsteGebeurtenis(JSONObject s) {
        JSONArray g = s == null ? null : s.optJSONArray("gebeurtenissen");
        long t = 0;
        for (int i = 0; g != null && i < g.length(); i++) t = Math.max(t, g.optJSONObject(i) == null ? 0 : g.optJSONObject(i).optLong("t"));
        return t;
    }

    /** Sinds wanneer een zending klaar is (bezorgd, zelf naar Bezorgd gezet, retour dat stil is, of opgegeven); 0 = nog niet. */
    static long klaarSinds(JSONObject o, long nu) {
        JSONObject s = o.optJSONObject("stand");
        long b = s == null ? 0 : s.optLong("bezorgd");
        if (b > 0) return b;
        if (o.optBoolean("archief")) return o.optLong("archiefT", o.optLong("gecontroleerd", o.optLong("toegevoegd")));
        if (s != null && PakketStand.RETOUR.equals(s.optString("fase"))) { long l = laatsteGebeurtenis(s); if (l > 0 && nu - l > RETOUR_STIL) return l; }
        if (nu - o.optLong("toegevoegd") > OPGEVEN) return o.optLong("toegevoegd") + OPGEVEN;
        return 0;
    }

    static boolean opruimen(JSONObject d, long nu) throws Exception {
        int dagen = d.optJSONObject("instellingen").optInt("bewaarDagen", 14);
        if (dagen <= 0) return false;
        JSONArray z = d.optJSONArray("zendingen"), n = new JSONArray();
        boolean weg = false;
        for (int i = 0; i < z.length(); i++) {
            JSONObject o = z.optJSONObject(i);
            long b = klaarSinds(o, nu);
            if (b > 0 && nu - b > dagen * DAG) { weg = true; onthoudWeg(d, o.optString("vervoerder") + ":" + o.optString("code")); }
            else n.put(o);
        }
        if (weg) d.put("zendingen", n);
        return weg;
    }

    // ---------------------------------------------------------------- bijwerken

    static final java.util.concurrent.atomic.AtomicBoolean BEZIG = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Zendingen bij de vervoerder nakijken: {@code id} = alleen die (ook als hij niet aan de beurt is), leeg + {@code alles}
     * = alle zendingen die nog gevolgd worden, leeg zonder {@code alles} = wie aan de beurt is. Geeft {ok, bekeken, fouten, momenten}.
     */
    static JSONObject bijwerken(Context c, String id, boolean alles) throws Exception {
        JSONObject uit = new JSONObject().put("ok", true).put("bekeken", 0).put("fouten", 0).put("momenten", 0);
        if (!BEZIG.compareAndSet(false, true)) return uit.put("bezig", true);
        try {
            JSONObject d = leesOfFout(c);
            JSONObject inst = d.optJSONObject("instellingen");
            TimeZone tz = Regio.zone(c);
            long nu = System.currentTimeMillis();
            List<JSONObject> lijst = new ArrayList<>();
            JSONArray z = d.optJSONArray("zendingen");
            for (int i = 0; i < z.length(); i++) {
                JSONObject o = z.optJSONObject(i);
                boolean dit = id != null && !id.isEmpty() ? id.equals(o.optString("id"))
                        : alles ? aanDeBeurt(o, inst, nu, tz) != Long.MAX_VALUE : aanDeBeurt(o, inst, nu, tz) <= nu;
                if (dit) lijst.add(o);
            }
            int bekeken = 0, fouten = 0, momenten = 0;
            for (JSONObject o : lijst) {
                JSONObject stand = null;
                String fout = "";
                String v = o.optString("vervoerder"), pc = postcodeVan(o, inst);
                try {
                    String adres = PakketStand.vraagAdres(v, o.optString("code"), pc, o.optString("land"));
                    if (adres.isEmpty()) throw new Fout(Taal.fill(Taal.T("Vul je postcode in: {vervoerder} geeft anders niets."), "vervoerder", PakketCode.naam(v)));
                    stand = PakketStand.lees(v, haal(c, adres, System.currentTimeMillis() + 25_000L), o.optString("code"));
                } catch (Throwable e) {
                    fout = e instanceof Fout || e instanceof PakketStand.Fout ? e.getMessage() : Taal.T("Geen verbinding met de vervoerder");
                    App.log(c, "PAKKET", "bijwerken mislukt: " + v + " " + reden(e));
                }
                bekeken++;
                synchronized (Pakketten.class) { // intussen kan er iets veranderd zijn: per zending terugschrijven
                    JSONObject nu2 = leesOfFout(c), w = perId(nu2, o.optString("id"));
                    if (w == null || !v.equals(w.optString("vervoerder"))) continue;
                    w.put("gecontroleerd", System.currentTimeMillis());
                    if (stand != null) {
                        List<String> m = PakketStand.momenten(w.optJSONObject("stand"), stand, tz);
                        // de allereerste stand meldt alleen wat er echt toe doet (bezorger, afhaalpunt, probleem), geen oude bezorging
                        if (w.optJSONObject("stand") == null) m.remove(PakketStand.BEZORGD);
                        JSONArray mo = w.optJSONArray("momenten") == null ? new JSONArray() : w.optJSONArray("momenten"), mn = new JSONArray();
                        for (String s : m) { mn.put(new JSONObject().put("s", s).put("t", System.currentTimeMillis()).put("fase", stand.optString("fase"))); momenten++; }
                        for (int k = 0; k < mo.length() && mn.length() < MAX_MOMENTEN; k++) mn.put(mo.optJSONObject(k));
                        w.put("stand", stand).put("momenten", mn).put("fout", "").put("fouten", 0);
                    } else {
                        fouten++;
                        w.put("fout", fout).put("fouten", w.optInt("fouten") + 1);
                    }
                    bewaar(c, nu2);
                }
            }
            synchronized (Pakketten.class) {
                JSONObject nu3 = lees(c);
                if (nu3 != null && opruimen(nu3, System.currentTimeMillis())) bewaar(c, nu3);
            }
            if (bekeken > 0) App.log(c, "PAKKET", "bijgewerkt: " + bekeken + " bekeken, " + fouten + " mislukt, " + momenten + " momenten");
            return uit.put("ok", fouten == 0 || fouten < bekeken).put("bekeken", bekeken).put("fouten", fouten).put("momenten", momenten);
        } finally { BEZIG.set(false); }
    }

    /** Een vaste reden voor het foutlogboek (geen codes of adressen). */
    static String reden(Throwable e) {
        if (e instanceof HttpFout) return "antwoord " + ((HttpFout) e).code;
        if (e instanceof PakketStand.Fout) return "niet te lezen";
        if (e instanceof Fout) {
            String m = String.valueOf(e.getMessage());
            if (m.startsWith("Vul je postcode in")) return "geen postcode";
            if (m.equals(Taal.T("Alleen https-adressen"))) return "geen https";
            if (m.equals(Taal.T("Dit adres is niet van een site op internet"))) return "niet openbaar";
            if (m.equals(Taal.T("De vervoerder stuurt steeds door"))) return "te vaak doorgestuurd";
            if (m.equals(Taal.T("De vervoerder stuurt door naar een andere site"))) return "doorgestuurd naar andere site";
            if (m.equals(Taal.T("Het antwoord van de vervoerder is te groot"))) return "te groot";
            return "geweigerd";
        }
        if (e instanceof org.json.JSONException) return "onbekend antwoord";
        if (e instanceof java.net.SocketTimeoutException) return "te traag";
        if (e instanceof java.io.IOException) return "geen verbinding";
        return e.getClass().getSimpleName();
    }

    static final class HttpFout extends Fout {
        final int code;
        HttpFout(int code, String m) { super(m); this.code = code; }
    }

    static final int MAX_ANTWOORD = 2_000_000;
    static final String UA = "Mozilla/5.0 (Linux; Android) Tools/1.0";

    /** De laatste twee delen van een hostnaam (api-gw.dhlparcel.nl → dhlparcel.nl), in kleine letters. */
    static String basisDomein(String host) {
        String h = host == null ? "" : host.toLowerCase(java.util.Locale.ROOT);
        int a = h.lastIndexOf('.'), b = a <= 0 ? -1 : h.lastIndexOf('.', a - 1);
        return b < 0 ? h : h.substring(b + 1);
    }

    /** Het antwoord van de vervoerder ophalen: alleen https, alleen openbare adressen, begrensd in tijd en grootte. */
    static String haal(Context c, String adres, long tot) throws Exception {
        String u = adres;
        final String basis = basisDomein(new URL(adres).getHost());
        for (int hop = 0; hop < 4; hop++) {
            if (!u.startsWith("https://")) throw new Fout(Taal.T("Alleen https-adressen"));
            // doorsturen alleen binnen de site van de vervoerder: de volgcode en postcode gaan niet naar een andere partij
            if (!basisDomein(new URL(u).getHost()).equals(basis)) throw new Fout(Taal.T("De vervoerder stuurt door naar een andere site"));
            for (InetAddress ia : InetAddress.getAllByName(IDN.toASCII(new URL(u).getHost()))) if (NetAdres.intern(ia)) throw new Fout(Taal.T("Dit adres is niet van een site op internet"));
            HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
            try {
                int rest = (int) Math.max(1000, Math.min(20_000, tot - System.currentTimeMillis()));
                h.setInstanceFollowRedirects(false);
                h.setConnectTimeout(rest);
                h.setReadTimeout(rest);
                h.setUseCaches(false);
                h.setRequestProperty("User-Agent", UA); // vast: zonder het merk of model van de telefoon
                h.setRequestProperty("Accept", "application/json, text/plain;q=0.8, */*;q=0.5");
                h.setRequestProperty("Accept-Language", "nl-NL,nl;q=0.9,en;q=0.5");
                int code = h.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = h.getHeaderField("Location");
                    if (loc == null) throw new HttpFout(code, Taal.T("De vervoerder gaf geen antwoord"));
                    u = new URL(new URL(u), loc.trim()).toString();
                    continue;
                }
                if (code == 404 || code == 400 || code == 204) throw new HttpFout(code, Taal.T("De vervoerder kent deze code (nog) niet"));
                if (code == 403 || code == 429) throw new HttpFout(code, Taal.T("De vervoerder weigert de vraag van Tools; probeer het later of bekijk het bij de vervoerder."));
                if (code != 200) throw new HttpFout(code, Taal.fill(Taal.T("De vervoerder antwoordt met {code}"), "code", String.valueOf(code)));
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n);
                        if (o.size() > MAX_ANTWOORD) throw new Fout(Taal.T("Het antwoord van de vervoerder is te groot"));
                        if (System.currentTimeMillis() > tot) throw new java.net.SocketTimeoutException();
                    }
                }
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            } finally { h.disconnect(); }
        }
        throw new Fout(Taal.T("De vervoerder stuurt steeds door"));
    }

    // ---------------------------------------------------------------- melden via Signalen

    /** De Signalen-bron voor Pakketten (null = er is er geen). */
    static JSONObject signalenBron(Context c) {
        JSONArray b = Signalen.bronnen(c);
        for (int i = 0; i < b.length(); i++) if ("pakketten".equals(b.optJSONObject(i).optString("soort"))) return b.optJSONObject(i);
        return null;
    }

    /** Meldingen aan of uit: maakt de Signalen-bron zo nodig (meteen een eerste ronde, zodat wat er al was niet gemeld wordt). */
    static void meldingen(Context c, boolean aan) throws Exception {
        JSONObject b = signalenBron(c);
        if (b == null && !aan) return;
        boolean nieuw = b == null;
        if (b == null) b = new JSONObject().put("soort", "pakketten").put("melden", "direct").put("elke", 1);
        else b = new JSONObject(b.toString());
        Signalen.bewaarBron(c, b.put("aan", aan));
        if (nieuw) { JSONObject n = signalenBron(c); if (n != null) SignalenScan.scan(c, n.optString("id"), false, false, false); }
        try { SignalenJob.schedule(c); } catch (Throwable e) { App.misLog(c, "PAKKET", "controle plannen", e); }
    }

    /** Na het bijwerken: nieuwe momenten meteen naar Signalen en melden (als de bron aan staat). */
    static void meldNu(Context c) {
        try {
            JSONObject b = signalenBron(c);
            if (b == null || !b.optBoolean("aan", true) || SignalenScan.BEZIG.get()) return;
            SignalenScan.scan(c, b.optString("id"), false, false, false);
            SignalenScan.meld(c);
        } catch (Throwable e) {
            App.log(c, "PAKKET", "melden mislukt: " + e.getClass().getSimpleName());
        }
    }

    /** Wat de interface nodig heeft: de zendingen (met het adres bij de vervoerder), de instellingen en de stand van de mail. */
    static JSONObject overzicht(Context c) throws Exception {
        JSONObject d = lees(c);
        if (d == null) return new JSONObject().put("onleesbaar", true);
        JSONObject inst = d.optJSONObject("instellingen");
        JSONArray z = d.optJSONArray("zendingen");
        TimeZone tz = Regio.zone(c);
        long nu = System.currentTimeMillis();
        for (int i = 0; i < z.length(); i++) {
            JSONObject o = z.optJSONObject(i);
            String pc = postcodeVan(o, inst);
            o.put("web", PakketCode.webadres(o.optString("vervoerder"), o.optString("code"), pc, o.optString("land")));
            o.put("postcodeNodig", PakketCode.postcodeNodig(o.optString("vervoerder")) && pc.isEmpty());
            o.put("volgt", aanDeBeurt(o, inst, nu, tz) != Long.MAX_VALUE);
            if (!o.optString("fout").isEmpty()) o.put("fout", Taal.tx(c, o.optString("fout"))); // bewaard in het Nederlands
            o.remove("momenten");
        }
        JSONObject m = d.optJSONObject("mail");
        if (m != null) {
            if (!m.optString("fout").isEmpty()) m.put("fout", Taal.tx(c, m.optString("fout")));
            m.remove("gezien");
        }
        JSONObject b = signalenBron(c);
        d.put("signalen", b != null && b.optBoolean("aan", true)).put("signalenBron", b != null);
        d.put("gmail", PakketMail.kan(c));
        d.remove("weg");
        return d;
    }
}
