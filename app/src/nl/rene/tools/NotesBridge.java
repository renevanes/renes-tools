package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

/** Brugfuncties voor Notities ({@link BrugDeel}). */
public class NotesBridge extends BrugDeel {
    NotesBridge(MainActivity act) { super(act); }

    // ----- Notities -----

    @JavascriptInterface public String notesLoad() { return Notes.load(ctx); }

    /** Opslaan alleen als niemand anders (de widget) intussen iets veranderde: {ok, ver} of {conflict} of {err}. */
    @JavascriptInterface public String notesSaveIf(String json, double expected) {
        try {
            // Alleen een gewoon geheel versienummer: NaN (zou de controle overslaan) of iets buiten bereik weigeren
            if (!(expected >= 0 && expected <= 9_007_199_254_740_992.0) || expected != Math.floor(expected)) return "{\"err\":\"Opslaan lukt niet\"}";
            Notes.SaveResult r = Notes.saveIf(ctx, json, (long) expected);
            if (r.conflict) return new JSONObject().put("conflict", true).toString();
            if (!r.error.isEmpty()) return new JSONObject().put("err", r.error).toString();
            return new JSONObject().put("ok", true).put("ver", r.version).toString();
        } catch (Exception e) { return "{\"err\":\"Opslaan lukt niet\"}"; }
    }
    @JavascriptInterface public long notesVersion() { return Notes.version(ctx); }

    @JavascriptInterface public String notesExport() {
        try { return "ok:" + Notes.export(ctx); } catch (Exception e) { return e.getMessage() != null ? e.getMessage() : "Mislukt"; }
    }

    // ----- Notities: herinneringen, delen, ontvangen -----


    @JavascriptInterface public String noteReminders() { return Reminders.all(ctx); }

    @JavascriptInterface public void noteShare(String title, String text) {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            if (title != null && !title.isEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, title);
            try { a.startActivity(Intent.createChooser(i, "Notitie delen")); }
            catch (Exception e) { Toast.makeText(a, Taal.tx(a, "Delen lukt niet"), Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Snelkoppeling naar één notitie op het startscherm van de telefoon. */
    @JavascriptInterface public String shortcutPinNote(String id, String title) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) return "Onbekende notitie";
        String label = title == null || title.trim().isEmpty() ? "Notitie" : title.trim();
        return Shortcuts.pin(ctx, "note-" + id, label, "note:" + id, null, "#E67E22", "📝");
    }
    @JavascriptInterface public String notePins(String where) { return Notes.pinned(ctx, where).toString(); }
    @JavascriptInterface public void notePinSet(String where, String id, boolean on) { Notes.setPinned(ctx, where, id, on); }

    @JavascriptInterface public String noteRemindAdd(String note, String title, String time, String rep) {
        try { return Reminders.add(ctx, note, title, Long.parseLong(time), rep); } catch (Exception e) { return ""; }
    }
    @JavascriptInterface public String noteRemindList(String note) { return note == null ? "[]" : Reminders.forNote(ctx, note); }
    @JavascriptInterface public void noteRemindDel(String rid) { if (rid != null) Reminders.remove(ctx, rid); }
    @JavascriptInterface public void noteRemindClear(String note) {
        if (note == null) return;
        try { org.json.JSONArray l = new org.json.JSONArray(Reminders.forNote(ctx, note)); for (int i = 0; i < l.length(); i++) Reminders.remove(ctx, l.getJSONObject(i).getString("id")); } catch (Exception ignored) { }
    }
    @JavascriptInterface public void noteRemindRetitle(String note, String title) { if (note != null && title != null) Reminders.retitle(ctx, note, title); }
    @JavascriptInterface public String voiceStart() { return VoiceNote.start(ctx, r -> a.js("onVoiceNote", r)); }
    @JavascriptInterface public void voiceStop() { VoiceNote.stop(ctx, r -> a.js("onVoiceNote", r)); }
    @JavascriptInterface public void voiceCancel() { VoiceNote.cancel(); }
    @JavascriptInterface public long voiceElapsed() { return VoiceNote.elapsed(); }
}
