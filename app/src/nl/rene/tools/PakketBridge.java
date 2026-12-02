package nl.rene.tools;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Brug voor Pakketten (Android.pakket…). Toevoegen, wijzigen en weghalen gaan meteen; nakijken bij de vervoerder en Gmail
 * doorzoeken lopen op een draad en melden zich met onPakketten / onPakketMail. Niet in de Play-versie.
 */
public class PakketBridge extends FeatureBridge {
    PakketBridge(MainActivity act) { super(act); }

    /** Gedeelde tekst uit een andere app (PakketDeelActivity), voor de interface als die opent. */
    static volatile String gedeeld;

    private boolean mag() { return PlayPolicy.allows(ctx, "pakketten"); }

    private String fout(Throwable e) {
        String m = (e instanceof Pakketten.Fout || e instanceof PakketStand.Fout) && e.getMessage() != null ? e.getMessage() : Taal.T("Opslaan lukte niet.");
        try { return new JSONObject().put("ok", false).put("fout", Taal.tx(ctx, m)).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
    }

    /** Alles voor het scherm: de zendingen met hun stand, de instellingen en of meldingen en Gmail aan staan. */
    @JavascriptInterface public String pakketten() {
        if (!mag()) return "{\"ok\":false}";
        try { return Pakketten.overzicht(ctx).toString(); } catch (Throwable e) { return fout(e); }
    }

    /** Volgcodes in een tekst (geplakt of gedeeld): [{vervoerder, code, postcode, land}]. Een losse code zonder herkende vervoerder: vervoerder "". */
    @JavascriptInterface public String pakketHerken(String tekst) {
        if (!mag()) return "[]";
        return herken(tekst).toString();
    }

    static JSONArray herken(String tekst) {
        JSONArray a = new JSONArray();
        try {
            for (PakketCode.Gevonden g : PakketCode.uit(tekst))
                a.put(new JSONObject().put("vervoerder", g.vervoerder).put("code", g.code).put("postcode", g.postcode).put("land", g.land));
            if (a.length() == 0 && tekst != null && tekst.trim().length() <= 60) {
                String c = PakketCode.code(tekst);
                if (!c.isEmpty()) a.put(new JSONObject().put("vervoerder", PakketCode.raad(c)).put("code", c).put("postcode", "").put("land", "NL"));
            }
        } catch (Exception ignored) { }
        return a;
    }

    /** Wat er gedeeld werd (één keer): {tekst, gevonden} of "". */
    @JavascriptInterface public String pakketDeelWacht() {
        String g = gedeeld;
        gedeeld = null;
        if (g == null) return "";
        try { return new JSONObject().put("tekst", g.length() > 20_000 ? g.substring(0, 20_000) : g).put("gevonden", herken(g)).toString(); } catch (Exception e) { return ""; }
    }

    /** {vervoerder, code, postcode, naam} → {ok, id, al} of {ok:false, fout}. Daarna meteen nakijken (onPakketten). */
    @JavascriptInterface public String pakketToevoegen(String json) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject in = new JSONObject(json);
            JSONObject z = Pakketten.toevoegen(ctx, in.optString("vervoerder"), in.optString("code"), in.optString("postcode"), in.optString("land"), in.optString("naam"), "gedeeld".equals(in.optString("bron")) ? "gedeeld" : "hand", null);
            final String id = z.optString("id");
            new Thread(App.veilig(() -> {
                try {
                    JSONObject d = Pakketten.lees(ctx);
                    if (d != null && d.optJSONObject("instellingen").optBoolean("meldingen") && Pakketten.signalenBron(ctx) == null) Pakketten.meldingen(ctx, true);
                } catch (Throwable ignored) { }
                nakijken(id);
            }), "pakket-nieuw").start();
            return new JSONObject().put("ok", true).put("id", id).put("al", z.optBoolean("al")).toString();
        } catch (Throwable e) { return fout(e); }
    }

    private void nakijken(String id) {
        String r;
        try {
            JSONObject u = Pakketten.bijwerken(ctx, id, false);
            if (u.optBoolean("bezig")) { Thread.sleep(3000); u = Pakketten.bijwerken(ctx, id, false); }
            r = u.put("ok", true).toString();
            Pakketten.meldNu(ctx);
        } catch (Throwable e) { r = fout(e); }
        a.js("onPakketten", r);
        a.h.post(() -> { try { PakkettenJob.schedule(ctx); } catch (Throwable ignored) { } });
    }

    /** Nakijken bij de vervoerder: id = die ene, "" = alle die nog gevolgd worden. Antwoord onPakketten. */
    @JavascriptInterface public void pakketBijwerken(String id) {
        if (!mag()) return;
        final String i = id == null ? "" : id;
        new Thread(Doorwerken.door("pakketten", () -> {
            if (!i.isEmpty()) { nakijken(i); return; }
            String r;
            try {
                JSONObject u = Pakketten.bijwerken(ctx, "", true);
                r = u.toString();
                Pakketten.meldNu(ctx);
            } catch (Throwable e) { r = fout(e); }
            a.js("onPakketten", r);
            a.h.post(() -> { try { PakkettenJob.schedule(ctx); } catch (Throwable ignored) { } });
        }), "pakket-bijwerken").start();
    }

    /** {id, naam?, postcode?, vervoerder?, archief?} → {ok} of {ok:false, fout}. Een andere postcode of vervoerder: opnieuw nakijken. */
    @JavascriptInterface public String pakketWijzig(String json) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject z = Pakketten.wijzig(ctx, new JSONObject(json));
            boolean kijk = z.optJSONObject("stand") == null && !z.optBoolean("archief");
            if (kijk) {
                final String id = z.optString("id");
                new Thread(App.veilig(() -> nakijken(id)), "pakket-wijzig").start();
            } else a.h.post(() -> { try { PakkettenJob.schedule(ctx); } catch (Throwable ignored) { } });
            return new JSONObject().put("ok", true).put("nakijken", kijk).toString(); // nakijken: dan komt er nog een onPakketten
        } catch (Throwable e) { return fout(e); }
    }

    /** De volgcode van een pakket naar het klembord (alleen de code). */
    @JavascriptInterface public boolean pakketKopieer(String id) {
        if (!mag()) return false;
        try {
            JSONObject d = Pakketten.lees(ctx), z = d == null ? null : Pakketten.perId(d, id == null ? "" : id);
            if (z == null) return false;
            final String code = z.optString("code");
            a.runOnUiThread(() -> {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Pakket", code));
                } catch (Throwable ignored) { }
            });
            return true;
        } catch (Throwable e) { return false; }
    }

    @JavascriptInterface public String pakketWeg(String id) {
        if (!mag()) return "{\"ok\":false}";
        try { Pakketten.weg(ctx, id == null ? "" : id); return "{\"ok\":true}"; } catch (Throwable e) { return fout(e); }
    }

    /** {postcode?, meldingen?, mail?, bewaarDagen?} → {ok, instellingen} of {ok:false, fout}. */
    @JavascriptInterface public String pakketInstellen(String json) {
        if (!mag()) return "{\"ok\":false}";
        try {
            JSONObject in = new JSONObject(json);
            JSONObject n = Pakketten.instellen(ctx, in);
            if (in.has("meldingen")) Pakketten.meldingen(ctx, n.optBoolean("meldingen"));
            a.h.post(() -> { try { PakkettenJob.schedule(ctx); } catch (Throwable ignored) { } });
            return new JSONObject().put("ok", true).put("instellingen", n).toString();
        } catch (Throwable e) { return fout(e); }
    }

    /** Gmail nu doorzoeken. Antwoord onPakketMail {ok, nieuw, bekeken} of {ok:false, fout}. */
    @JavascriptInterface public void pakketMail() {
        if (!mag()) return;
        new Thread(Doorwerken.door("pakketten", () -> {
            String r;
            try {
                r = PakketMail.zoek(ctx).toString();
                Pakketten.bijwerken(ctx, "", false);
                Pakketten.meldNu(ctx);
            } catch (Throwable e) { r = fout(e); }
            a.js("onPakketMail", r);
            a.h.post(() -> { try { PakkettenJob.schedule(ctx); } catch (Throwable ignored) { } });
        }), "pakket-mail").start();
    }
}
