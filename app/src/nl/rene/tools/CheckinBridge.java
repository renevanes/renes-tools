package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Regio;
import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/**
 * Brugfuncties voor Check-in (Android.checkinXxx). Tussen ApparatenBridge en SleepBridge. Opslag en rekenwerk staan in
 * CheckinStore en Checkin, de meldingen in CheckinNotify. Alles blijft op de telefoon.
 */
public class CheckinBridge extends BrugDeel {

    CheckinBridge(MainActivity act) { super(act); }

    private static final int REQ_CHECKIN_SAVE = 78;
    /** Exporteren: het bestand dat op de gekozen plek wacht, en het aantal regels. */
    private byte[] klaar;
    private int klaarN;

    private static String errJson(Throwable e) { return CheckinStore.err(e.getMessage() != null ? e.getMessage() : "Dat lukt niet").toString(); }

    /** Alles voor het hoofdscherm en de tegel: de vragen met de periode van nu, de reeks en de volgende melding. */
    @JavascriptInterface public String checkinState() {
        try {
            JSONObject o = CheckinStore.state(ctx, System.currentTimeMillis());
            Transcribe.Model m = Transcribe.voiceModel(ctx);
            o.put("notifOk", NotifCenter.permissionOk(ctx)).put("muted", NotifCenter.muted(ctx)).put("calOk", CheckinStore.calendarOk(ctx))
                    .put("model", m == null ? "" : m.label);
            return o.toString();
        } catch (Throwable e) { App.log(ctx, "CHECKIN", "stand: " + e); return "{}"; }
    }

    /** Een vraag bewaren (nieuw zonder id). Geeft {id} of {error}. */
    @JavascriptInterface public String checkinSave(String json) {
        try {
            String id = CheckinStore.save(ctx, new JSONObject(json));
            CheckinNotify.changed(ctx, id);
            return new JSONObject().put("id", id).toString();
        } catch (Throwable e) { return errJson(e); }
    }

    /** Vraag met alle antwoorden weg. */
    @JavascriptInterface public String checkinDelete(String id) {
        try { CheckinStore.delete(ctx, id); CheckinNotify.changed(ctx, id); return ""; }
        catch (Throwable e) { return e.getMessage() != null ? e.getMessage() : "Verwijderen lukt niet"; }
    }

    @JavascriptInterface public void checkinMove(String id, int dir) {
        try { CheckinStore.move(ctx, id, dir); } catch (Throwable e) { App.log(ctx, "CHECKIN", "verplaatsen: " + e); }
    }

    /** Kopie (staat uit). Geeft {id} of {error}. */
    @JavascriptInterface public String checkinDuplicate(String id) {
        try { return new JSONObject().put("id", CheckinStore.duplicate(ctx, id)).toString(); } catch (Throwable e) { return errJson(e); }
    }

    /** Antwoorden of een antwoord aanvullen: zie CheckinStore.answer. */
    @JavascriptInterface public String checkinAnswer(String json) {
        try {
            JSONObject r = CheckinStore.answer(ctx, new JSONObject(json), System.currentTimeMillis());
            if (r.optBoolean("ok")) CheckinNotify.dismiss(ctx, new JSONObject(json).optString("q"), r.optString("key"));
            return r.toString();
        } catch (Throwable e) { return errJson(e); }
    }

    @JavascriptInterface public String checkinDeleteAnswer(String id) {
        try { return CheckinStore.deleteAnswer(ctx, id); } catch (Throwable e) { return "Wissen lukt niet"; }
    }

    /** Een opmerking bij een periode plaatsen of wijzigen (los van het antwoord): zie CheckinStore.remark. Geeft {ok, id, key} of {error}. */
    @JavascriptInterface public String checkinRemark(String json) {
        try { return CheckinStore.remark(ctx, new JSONObject(json), System.currentTimeMillis()).toString(); } catch (Throwable e) { return errJson(e); }
    }

    /** Een opmerking wissen. "" of een melding. */
    @JavascriptInterface public String checkinDeleteRemark(String id) {
        try { return CheckinStore.deleteRemark(ctx, id); } catch (Throwable e) { return "Wissen lukt niet"; }
    }

    /** Terugkijken: periodes van [from, to) met antwoorden, opmerkingen en een samenvatting. */
    @JavascriptInterface public String checkinHistory(String id, String from, String to) {
        try { return CheckinStore.history(ctx, id, from, to, System.currentTimeMillis()).toString(); } catch (Throwable e) { return errJson(e); }
    }

    /** Per dag de nacht (Slaappraat) en de agenda (alleen lezen, alleen met toestemming). */
    @JavascriptInterface public String checkinDays(String from, String to) {
        try { return CheckinStore.days(ctx, from, to).toString(); } catch (Throwable e) { return errJson(e); }
    }

    /** De melding nu proberen. "" of een melding ("notif" = eerst toestemming). */
    @JavascriptInterface public String checkinPreview(String id) {
        try { return CheckinNotify.preview(ctx, id); } catch (Throwable e) { return "Dat lukt niet"; }
    }

    /** Check-in als leesbaar CSV-bestand bewaren op een plek die Rene kiest (de interface waarschuwt vooraf). Antwoord via onCheckinExport: {n} of {error}. */
    @JavascriptInterface public void checkinExport() {
        new Thread(Doorwerken.door("checkin-csv-maak", () -> {
            try {
                org.json.JSONArray qs, as, rs;
                synchronized (CheckinStore.class) { qs = CheckinStore.questions(ctx); as = CheckinStore.answers(ctx); rs = CheckinStore.remarks(ctx); }
                final int n = CheckinCsv.aantal(as, rs);
                if (n == 0) { a.js("onCheckinExport", CheckinStore.err(Taal.tx(ctx, Taal.T("Er is nog niets om te exporteren"))).toString()); return; }
                final byte[] csv = CheckinCsv.csv(qs, as, rs, Regio.zone(ctx)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                final Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv")
                        .putExtra(Intent.EXTRA_TITLE, "check-in-" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date()) + ".csv");
                a.h.post(() -> {
                    klaar = csv; klaarN = n;
                    try { a.startActivityForResult(i, REQ_CHECKIN_SAVE); }
                    catch (Exception e) { klaar = null; a.js("onCheckinExport", CheckinStore.err(Taal.tx(ctx, Taal.T("Bestandskiezer niet beschikbaar"))).toString()); }
                });
            } catch (Throwable e) { App.log(ctx, "CHECKIN", "csv maken: " + e.getClass().getSimpleName()); a.js("onCheckinExport", CheckinStore.err(Taal.tx(ctx, Taal.T("Exporteren lukt niet"))).toString()); }
        }), "checkin-csv-maak").start();
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != REQ_CHECKIN_SAVE) return false;
        final byte[] csv = klaar; final int n = klaarN; klaar = null;
        final Uri u = gekozen(res, data);
        final Context c = ctx;
        if (u == null) return true; // kiezer weggetikt
        if (csv == null) { a.js("onCheckinExport", CheckinStore.err(Taal.tx(c, Taal.T("Dat lukte niet. Probeer het nog een keer."))).toString()); return true; }
        new Thread(() -> {
            String r;
            try (java.io.OutputStream out = c.getContentResolver().openOutputStream(u, "wt")) {
                if (out == null) throw new java.io.IOException("geen uitvoer");
                out.write(csv); out.flush();
                App.log(c, "CHECKIN", "csv: " + n);
                r = "{\"n\":" + n + "}";
            } catch (Throwable e) { App.log(c, "CHECKIN", "csv mislukt: " + e.getClass().getSimpleName()); r = CheckinStore.err(Taal.tx(c, Taal.T("Opslaan lukt niet"))).toString(); }
            a.js("onCheckinExport", r);
        }, "checkin-csv").start();
        return true;
    }
}
