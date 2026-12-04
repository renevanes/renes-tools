package nl.rene.tools;

import android.content.Intent;
import android.os.Build;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/**
 * Brug voor Veilig openen (Android.veilig…): een link nakijken op de telefoon (LinkControle), de echte bestemming opzoeken
 * (LinkVolgen, op een draad, antwoord via onVeiligVolg) en de link openen in het afgeschermde venster (VeiligOpenenActivity,
 * een eigen proces zonder brug naar de app). Er wordt niets bewaard. Niet in de Play-versie.
 */
public class VeiligOpenenBridge extends PakketBridge {
    VeiligOpenenBridge(MainActivity act) { super(act); }

    static final int REQ_VEILIG = 86;

    /** Gedeelde tekst uit een andere app (VeiligDeelActivity), voor de interface als die opent. */
    static volatile String gedeeld;

    private boolean mag() { return PlayPolicy.allows(ctx, "veiligopenen"); }

    /** Wat er kan: het afgeschermde venster vraagt Android 9 of nieuwer (een eigen opslag per proces). */
    @JavascriptInterface public String veiligKan() {
        try { return new JSONObject().put("ok", mag()).put("venster", mag() && Build.VERSION.SDK_INT >= 28).toString(); }
        catch (Exception e) { return "{\"ok\":false}"; }
    }

    /** De links in een tekst nagekeken: {links: [{ok, url, host, weergave, domein, officieel, oordeel, bevindingen}]}. */
    @JavascriptInterface public String veiligControleer(String tekst) {
        if (!mag()) return "{\"links\":[]}";
        return LinkControle.alles(tekst, LinkControle.lijst(ctx)).toString();
    }

    /** De echte bestemming opzoeken (Tools vraagt de link zelf op, zonder cookies); antwoord via onVeiligVolg({id, …}). */
    @JavascriptInterface public void veiligVolg(String url, String id) {
        if (!mag() || url == null) return;
        final String u = url.length() > LinkControle.MAX_URL ? url.substring(0, LinkControle.MAX_URL) : url;
        final String nr = id == null ? "" : id.length() > 40 ? id.substring(0, 40) : id;
        new Thread(App.veilig(() -> {
            JSONObject r = LinkVolgen.volg(u);
            try {
                r.put("id", nr);
                String eind = r.optString("eind", "");
                if (!eind.isEmpty()) r.put("controle", LinkControle.controleer(eind, LinkControle.lijst(ctx)));
            } catch (Exception ignored) { }
            org.json.JSONArray st = r.optJSONArray("stappen");
            App.log(ctx, "VEILIG", "bestemming: " + (st == null ? 0 : st.length()) + " stappen" + (r.has("reden") ? ", gestopt: " + r.optString("reden") : ""));
            a.js("onVeiligVolg", r.toString());
        }), "veilig-volg").start();
    }

    /** De link openen in het afgeschermde venster; {ok} of {ok:false, reden: kan-niet/ongeldig}. */
    @JavascriptInterface public String veiligOpen(String url, boolean js) {
        try {
            if (!mag() || Build.VERSION.SDK_INT < 28) return new JSONObject().put("ok", false).put("reden", "kan-niet").toString();
            LinkControle.Adres ad = LinkControle.ontleed(url);
            if (ad.fout != null) return new JSONObject().put("ok", false).put("reden", "ongeldig").toString();
            final Intent i = new Intent(ctx, VeiligOpenenActivity.class).putExtra(VeiligOpenenActivity.EXTRA_URL, ad.url()).putExtra(VeiligOpenenActivity.EXTRA_JS, js);
            a.h.post(() -> {
                try { a.startActivityForResult(i, REQ_VEILIG); } catch (Throwable e) { App.log(ctx, "VEILIG", "venster: " + e.getClass().getSimpleName()); }
            });
            return new JSONObject().put("ok", true).toString();
        } catch (Exception e) { return "{\"ok\":false,\"reden\":\"ongeldig\"}"; }
    }

    /** De link (zoals Tools hem leest) op het klembord, alleen op Renes tik. */
    @JavascriptInterface public void veiligKopieer(String url) {
        if (!mag() || url == null || url.isEmpty() || url.length() > LinkControle.MAX_URL) return;
        a.h.post(() -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Link", url));
            } catch (Throwable ignored) { }
        });
    }

    /** Wat er gedeeld werd (één keer): {tekst} of "". */
    @JavascriptInterface public String veiligDeelWacht() {
        String g = gedeeld;
        gedeeld = null;
        if (g == null || !mag()) return "";
        try { return new JSONObject().put("tekst", g.length() > 20_000 ? g.substring(0, 20_000) : g).toString(); } catch (Exception e) { return ""; }
    }
}
