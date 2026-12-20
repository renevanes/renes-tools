package nl.rene.tools;

import nl.rene.kern.Taal;
import nl.rene.kern.Voorlezen;

import android.content.Context;
import org.json.JSONObject;

/**
 * Terugval voor de assistent zolang er geen lokale stem (Ronnie/LJ Speech) gedownload is: de stem van Android via
 * {@link Voorlezen} (kern), alleen een stem die op de telefoon zelf werkt. Is er een lokale stem, dan gebruikt de
 * assistent altijd ReadAloud. De interface hoort het via onAiSpeak({state: start|done|stop|error, id, error, system: true}).
 */
final class SystemSpeech {
    private SystemSpeech() { }
    interface Sink { void event(JSONObject o); }
    static final String NO_ENGINE = Taal.T("Je telefoon heeft geen voorleesstem die zonder internet werkt. Download een lokale stem bij Instellingen → Spraak.");
    static final String BUSY_AUDIO = Taal.T("Voorlezen kan nu niet: er is iets anders bezig met geluid (bijvoorbeeld een gesprek).");
    static final String FAILED = Taal.T("Voorlezen lukte niet");

    /** De tekst bij een foutcode van de kern (zuiver). */
    static String tekst(String code) {
        return Voorlezen.GEEN_STEM.equals(code) ? NO_ENGINE : Voorlezen.GELUID_BEZIG.equals(code) ? BUSY_AUDIO : FAILED;
    }

    static final class Naar implements Voorlezen.Luisteraar {
        private final Context app; private final Sink sink;
        Naar(Context app, Sink sink) { this.app = app; this.sink = sink; }
        private void send(String state, String id, String code) {
            try {
                JSONObject o = new JSONObject().put("state", state).put("id", id == null ? "" : id).put("system", true);
                if (code != null) o.put("error", Taal.t(app, tekst(code))).put("code", Voorlezen.GEEN_STEM.equals(code) ? "voice_missing" : "speech_error");
                sink.event(o);
            } catch (Throwable ignored) { }
        }
        @Override public void start(String id) { send("start", id, null); }
        @Override public void klaar(String id) { send("done", id, null); }
        @Override public void gestopt(String id) { send("stop", id, null); }
        @Override public void fout(String id, String code) { send("error", id, code); }
    }

    static boolean active() { return Voorlezen.bezig(); }
    /** Voorlezen (het vorige stopt), alleen met de app in beeld. */
    static void speak(Context c, String text, String id, Sink s) {
        Voorlezen.magNu(() -> MainActivity.visible);
        Context app = c.getApplicationContext();
        Voorlezen.spreek(app, text, id, Voorlezen.Opties.standaard(Taal.en(app) ? "en" : "nl"), new Naar(app, s));
    }
    static void stop() { Voorlezen.stop(); }
    static void release() { Voorlezen.vrijgeven(); }
}
