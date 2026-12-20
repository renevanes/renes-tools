package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.List;

/** Toiletten en douches: bronnen, zoeken dichtbij, de eigen laag en doorgeven aan OpenStreetMap. */
public class ToilettenBridge extends MasterBridge {
    ToilettenBridge(MainActivity act) { super(act); }

    /** De bewaarde fouten van een scan in de taal van de app (bewaard blijven ze Nederlands). */
    private JSONObject vertaald(JSONObject t) throws Exception {
        if (!t.optString("fout").isEmpty()) t.put("fout", Taal.tx(ctx, t.getString("fout")));
        JSONArray log = t.optJSONArray("log");
        for (int i = 0; log != null && i < log.length(); i++) {
            JSONObject x = log.optJSONObject(i);
            if (x != null && !x.optString("fout").isEmpty()) x.put("fout", Taal.tx(ctx, x.getString("fout")));
        }
        return t;
    }

    private String fout(Throwable e, String fb) {
        String m = Taal.tx(ctx, e.getMessage() == null ? fb : e.getMessage());
        try { return new JSONObject().put("error", m).toString(); } catch (Exception x) { return "{\"error\":\"\"}"; }
    }

    private void plan() { App.plannen(() -> ToilettenJob.schedule(ctx)); }

    /** Bron-id -> bron (voor namen, licenties en of het OpenStreetMap is). */
    private static JSONObject perId(JSONArray bronnen) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < bronnen.length(); i++) o.put(bronnen.getJSONObject(i).getString("id"), bronnen.getJSONObject(i));
        return o;
    }

    @JavascriptInterface public String wcState() {
        try {
            JSONArray bs = Toiletten.bronnen(ctx);
            JSONObject st = Toiletten.toestand(ctx), uit = new JSONObject();
            JSONArray lijst = new JSONArray();
            long laatste = 0;
            for (int i = 0; i < bs.length(); i++) {
                JSONObject b = new JSONObject(bs.getJSONObject(i).toString());
                JSONObject t = st.optJSONObject(b.getString("id"));
                b.put("toestand", t == null ? new JSONObject() : vertaald(t));
                b.put("volgende", "uit".equals(b.optString("schema")) || !b.optBoolean("aan", true) ? 0 : Facturen.gepland(b, System.currentTimeMillis(), true, Regio.zone(ctx)));
                if (t != null) laatste = Math.max(laatste, t.optLong("lastOk"));
                lijst.put(b);
            }
            JSONObject e = Toiletten.eigen(ctx);
            JSONObject g = ToilettenOsm.gedeeld(ctx);
            int open = 0;
            for (Iterator<String> it = g.keys(); it.hasNext(); ) { JSONObject o = g.optJSONObject(it.next()); if (o != null && "open".equals(o.optString("status"))) open++; }
            uit.put("ingesteld", Toiletten.ingesteld(ctx)).put("bezig", ToilettenScan.BEZIG.get()).put("bronnen", lijst).put("laatste", laatste)
                    .put("sjablonen", Toiletten.sjablonen(ctx))
                    .put("eigen", new JSONObject().put("aangepast", e == null ? 0 : e.optJSONObject("wijzig").length())
                            .put("afgewezen", e == null ? 0 : e.optJSONObject("afgewezen").length())
                            .put("toegevoegd", e == null ? 0 : e.optJSONObject("toegevoegd").length()).put("leesbaar", e != null))
                    .put("gedeeld", new JSONObject().put("aantal", g.length()).put("open", open));
            boolean data = false;
            for (int i = 0; i < bs.length(); i++) if (Toiletten.cacheFile(ctx, bs.getJSONObject(i).getString("id")).isFile()) data = true;
            uit.put("gegevens", data);
            return uit.toString();
        } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    /** De dichtstbijzijnde plekken (hooguit 25, binnen 50 km) die bij het filter passen. */
    @JavascriptInterface public String wcNear(double lat, double lon, String filters) {
        try {
            JSONObject f = filters == null || filters.isEmpty() ? new JSONObject() : new JSONObject(filters);
            ToilettenSamen.Index ix = ToilettenSamen.index(ctx);
            int max = Math.max(1, Math.min(50, f.optInt("max", 25)));
            List<ToilettenSamen.Treffer> l = ToilettenSamen.zoek(ix, lat, lon, f, max, 50_000);
            JSONArray a = new JSONArray();
            for (ToilettenSamen.Treffer t : l) a.put(ToilettenSamen.kort(t.p, t.d));
            return new JSONObject().put("plekken", a).put("totaal", ToilettenSamen.aantal(ix)).toString();
        } catch (Throwable e) { return fout(e, Taal.T("Zoeken lukt niet")); }
    }

    @JavascriptInterface public String wcPlek(String k) {
        try {
            ToilettenSamen.Index ix = ToilettenSamen.index(ctx);
            ToilettenSamen.Punt p = ix.opSleutel.get(k);
            if (p == null) return fout(new Exception(Taal.T("Deze plek staat er niet meer")), "");
            JSONObject o = ToilettenSamen.kort(p, -1).put("notitie", p.notitie);
            JSONObject bron = perId(Toiletten.bronnen(ctx));
            JSONArray bs = new JSONArray();
            String osm = "";
            for (String key : p.keys) {
                String id = ToilettenSamen.bronVan(key);
                JSONObject b = bron.optJSONObject(id);
                String ext = key.substring(key.indexOf(':') + 1);
                JSONObject x = new JSONObject().put("id", id).put("e", ext);
                if (b != null) {
                    x.put("naam", b.optString("naam")).put("licentie", b.optString("licentie")).put("info", b.optString("info"));
                    if ("tools".equals(b.optString("soort")) && osm.isEmpty()) osm = ToilettenOsm.osmUrl(ext);
                }
                if (!key.startsWith("eigen:")) bs.put(x);
            }
            o.put("bronnen", bs).put("osm", osm);
            if (p.uitBron != null) o.put("uitBron", p.uitBron);
            if (p.bronNu != null) o.put("bronNu", p.bronNu);
            JSONObject g = ToilettenOsm.gedeeld(ctx);
            JSONArray gd = new JSONArray();
            for (String s : sleutels(p, k)) for (String w : ToilettenOsm.WAT) {
                JSONObject x = g.optJSONObject(s + "|" + w);
                if (x != null) gd.put(new JSONObject(x.toString()).put("url", ToilettenOsm.notitieUrl(x.optLong("id"))).put("sleutel", s + "|" + w));
            }
            o.put("gedeeld", gd);
            JSONObject e = Toiletten.eigen(ctx);
            String af = p.afSleutel.isEmpty() ? k : p.afSleutel;
            if (e != null && e.optJSONObject("afgewezen").has(af)) o.put("afwijzing", e.optJSONObject("afgewezen").optJSONObject(af));
            return o.toString();
        } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    @JavascriptInterface public String wcBronBewaar(String json) {
        try {
            JSONObject b = Toiletten.bewaarBron(ctx, new JSONObject(json));
            ToilettenSamen.wis();
            plan();
            return b.toString();
        } catch (Throwable e) { return fout(e, Taal.T("Bewaren lukt niet")); }
    }

    @JavascriptInterface public String wcBronWeg(String id) {
        if (ToilettenScan.BEZIG.get()) return fout(new Exception(Taal.T("Even wachten: er loopt een scan")), "");
        try { Toiletten.verwijderBron(ctx, id); plan(); return ""; } catch (Throwable e) { return fout(e, Taal.T("Verwijderen lukt niet")); }
    }

    /** Nu scannen (id leeg = alle bronnen die aan staan); resultaat via onWcScan. */
    @JavascriptInterface public String wcScan(String id) {
        if (ToilettenScan.BEZIG.get()) return Taal.t(ctx, "Er loopt al een scan");
        new Thread(Doorwerken.door("toiletten-scan", () -> {
            String r;
            try {
                JSONArray l = ToilettenScan.scan(ctx, id == null ? "" : id, false);
                if (l != null) for (int i = 0; i < l.length(); i++) vertaald(l.getJSONObject(i));
                r = l == null ? new JSONObject().put("bezig", true).toString() : new JSONObject().put("id", id == null ? "" : id).put("resultaat", l).toString();
            } catch (Throwable e) { r = fout(e, Taal.T("Scannen lukt niet")); }
            a.js("onWcScan", r);
            plan();
        }), "toiletten-scan").start();
        return "";
    }

    // ================= eigen laag =================

    private JSONObject eigenOfFout() throws Exception {
        JSONObject e = Toiletten.eigen(ctx);
        if (e == null) throw new Exception(Taal.T("Je eigen wijzigingen zijn niet leesbaar; er is niets overschreven"));
        return e;
    }

    /** Wat een bron zegt over een plek (zonder jouw bewerking), om "was" te bewaren. */
    private static JSONObject bronWaarden(ToilettenSamen.Punt p) throws Exception {
        JSONObject o = p.uitBron != null ? new JSONObject(p.uitBron.toString()) : ToilettenSamen.waarden(p);
        return o.put("la", p.la).put("lo", p.lo);
    }

    @JavascriptInterface public String wcBewaar(String json) {
        try {
            JSONObject in = new JSONObject(json);
            String k;
            synchronized (Toiletten.LOCK) {
                JSONObject e = eigenOfFout();
                String key = in.optString("k", "");
                JSONObject bron = null;
                if (!key.isEmpty() && !key.startsWith("eigen:")) {
                    ToilettenSamen.Punt p = ToilettenSamen.index(ctx).opSleutel.get(key);
                    if (p != null) { bron = bronWaarden(p); if (!p.wijzigSleutel.isEmpty()) in.put("k", p.wijzigSleutel); }
                }
                k = Toiletten.bewaarPlek(e, in, bron, System.currentTimeMillis());
                Toiletten.bewaarEigen(ctx, e);
            }
            App.log(ctx, "TOILET", "eigen wijziging bewaard");
            return new JSONObject().put("k", k).toString();
        } catch (Throwable e) { return fout(e, Taal.T("Bewaren lukt niet")); }
    }

    @JavascriptInterface public String wcAfwijzen(String k, String reden, String tekst) {
        try {
            synchronized (Toiletten.LOCK) {
                JSONObject e = eigenOfFout();
                ToilettenSamen.Punt p = ToilettenSamen.index(ctx).opSleutel.get(k);
                Toiletten.afwijzen(e, p != null && !p.wijzigSleutel.isEmpty() ? p.wijzigSleutel : k, reden, tekst, p == null ? null : bronWaarden(p), System.currentTimeMillis());
                Toiletten.bewaarEigen(ctx, e);
            }
            App.log(ctx, "TOILET", "plek afgewezen");
            return "";
        } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    /** wat: wijzig (bewerking vergeten = de bron overnemen), afgewezen (terugzetten) of toegevoegd (eigen plek weghalen). */
    @JavascriptInterface public String wcTerug(String k, String wat) {
        try {
            synchronized (Toiletten.LOCK) {
                JSONObject e = eigenOfFout();
                ToilettenSamen.Punt p = ToilettenSamen.index(ctx).opSleutel.get(k);
                String key = k;
                if (p != null && "wijzig".equals(wat) && !p.wijzigSleutel.isEmpty()) key = p.wijzigSleutel;
                if (p != null && "afgewezen".equals(wat) && !p.afSleutel.isEmpty()) key = p.afSleutel;
                if (!Toiletten.terug(e, key, wat)) return fout(new Exception(Taal.T("Niets veranderd: dit stond er al niet meer")), "");
                Toiletten.bewaarEigen(ctx, e);
            }
            return "";
        } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    @JavascriptInterface public String wcEigen() {
        try {
            JSONObject e = eigenOfFout();
            ToilettenSamen.Index ix = ToilettenSamen.index(ctx);
            JSONArray aangepast = new JSONArray(), toegevoegd = new JSONArray(), afgewezen = new JSONArray();
            for (ToilettenSamen.Punt p : ix.punten) {
                if ("aangepast".equals(p.eigen)) aangepast.put(ToilettenSamen.kort(p, -1).put("t", e.optJSONObject("wijzig").optJSONObject(p.wijzigSleutel) == null ? 0 : e.optJSONObject("wijzig").optJSONObject(p.wijzigSleutel).optLong("t")));
                else if ("toegevoegd".equals(p.eigen)) toegevoegd.put(ToilettenSamen.kort(p, -1).put("t", e.optJSONObject("toegevoegd").optJSONObject(p.k) == null ? 0 : e.optJSONObject("toegevoegd").optJSONObject(p.k).optLong("t")));
            }
            for (JSONObject a2 : ix.afgewezen) afgewezen.put(a2);
            JSONArray gd = new JSONArray();
            JSONObject g = ToilettenOsm.gedeeld(ctx);
            for (Iterator<String> it = g.keys(); it.hasNext(); ) {
                String s = it.next();
                JSONObject x = g.optJSONObject(s);
                if (x != null) gd.put(new JSONObject(x.toString()).put("sleutel", s).put("url", ToilettenOsm.notitieUrl(x.optLong("id"))));
            }
            return new JSONObject().put("aangepast", aangepast).put("afgewezen", afgewezen).put("toegevoegd", toegevoegd).put("gedeeld", gd).toString();
        } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    // ================= gemeenschap (OpenStreetMap-notities) =================

    /** Alle sleutels van een plek (na samenvoegen kan de eerste een andere bron zijn dan toen hij werd doorgegeven). */
    private static java.util.Set<String> sleutels(ToilettenSamen.Punt p, String k) {
        java.util.Set<String> l = new java.util.LinkedHashSet<>();
        l.add(k);
        if (p != null) l.addAll(p.keys);
        return l;
    }

    /** De notitie zoals hij naar OpenStreetMap gaat (Rene ziet hem eerst); zie ToilettenOsm.notitie. */
    private JSONObject notitie(String k, String wat, String opmerking) throws Exception {
        JSONObject e = eigenOfFout();
        ToilettenSamen.Punt p = ToilettenSamen.index(ctx).opSleutel.get(k);
        JSONObject bron = perId(Toiletten.bronnen(ctx));
        String osm = "";
        if (p != null) for (String key : p.keys) {
            JSONObject b = bron.optJSONObject(ToilettenSamen.bronVan(key));
            if (b != null && "tools".equals(b.optString("soort"))) { osm = ToilettenOsm.osmUrl(key.substring(key.indexOf(':') + 1)); if (!osm.isEmpty()) break; }
        }
        JSONObject af = e.optJSONObject("afgewezen").optJSONObject(p != null && !p.afSleutel.isEmpty() ? p.afSleutel : k);
        JSONObject n = ToilettenOsm.notitie(p, "afwijzing".equals(wat) ? af : null, osm, wat, opmerking);
        JSONObject g = ToilettenOsm.gedeeld(ctx);
        for (String s : sleutels(p, k)) if (ToilettenOsm.open(g, s, n.getString("wat"))) throw new Exception(Taal.T("Dit staat al open bij OpenStreetMap"));
        return n;
    }

    @JavascriptInterface public String wcNotitie(String k, String wat, String opmerking) {
        try { return notitie(k, wat, opmerking).toString(); } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }

    /**
     * Na bevestiging: de notitie maken (resultaat via onWcGedeeld). getoond = de tekst die Rene zag; is de plek intussen
     * veranderd, dan gaat er niets en ziet hij de nieuwe tekst eerst. In een moderatiezone gaat de tekst naar het klembord.
     */
    @JavascriptInterface public String wcDoorgeven(String k, String wat, String opmerking, String getoond) {
        final JSONObject n;
        try { n = notitie(k, wat, opmerking); } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
        if (!n.optString("tekst").equals(getoond)) return fout(new Exception(Taal.T("De tekst is intussen veranderd: bekijk hem opnieuw")), "");
        if (n.optBoolean("leeg")) return fout(new Exception(Taal.T("Er is niets om door te geven: schrijf in de opmerking wat er niet klopt")), "");
        new Thread(() -> {
            String r;
            try {
                JSONObject o = ToilettenOsm.deel(ctx, k, n.optString("wat"), n.optDouble("la"), n.optDouble("lo"), n.optString("tekst"));
                if (o.optBoolean("zone")) {
                    String t = n.optString("tekst");
                    a.h.post(() -> {
                        try {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("OpenStreetMap", t));
                        } catch (Throwable ignored) { }
                    });
                }
                r = o.put("k", k).toString();
            } catch (Throwable e) { r = fout(e, Taal.T("Doorgeven lukt niet")); }
            a.js("onWcGedeeld", r);
        }, "toiletten-osm").start();
        return "";
    }

    @JavascriptInterface public String wcVergeet(String sleutel) {
        try { ToilettenOsm.vergeet(ctx, sleutel); return ""; } catch (Throwable e) { return fout(e, Taal.T("Lukt niet")); }
    }
}
