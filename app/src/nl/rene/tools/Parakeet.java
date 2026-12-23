package nl.rene.tools;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import nl.rene.kern.Taal;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.RandomAccessFile;

/**
 * Uitschrijven met Parakeet (NVIDIA, 25 Europese talen; herkent de taal zelf), met sherpa-onnx: dezelfde motor als het
 * voorlezen ({@link VoiceEngine}). Geeft dezelfde uitvoer als whisper ({transcription: [{text, offsets}]}), dus de rest
 * van de app merkt geen verschil. Anders dan whisper draait hij in de app zelf: laden duurt een paar tellen en kost ruim
 * 1 GB geheugen, dus het model blijft nog {@link #RUST_MS} staan en gaat dan weg. Alleen aangeroepen door
 * {@link Transcribe#whisper} (één tegelijk, achter dat slot).
 */
final class Parakeet {

    private Parakeet() { }

    static final int RATE = 16000;
    /** Hooguit zoveel geluid in één keer (het geheugen groeit mee); geknipt op een stil moment in het laatste stuk. */
    static final int STUK = 20 * RATE, ZOEK = 8 * RATE;
    /** Zo lang blijft het model na het laatste gebruik in het geheugen. */
    static final long RUST_MS = 60_000L;
    /** Zoveel moet er vrij zijn om te laden: het model zelf en wat het rekenen kost. */
    static final long NODIG = 1_300_000_000L;
    /** Een pauze in het praten die lang genoeg is om een nieuwe regel te beginnen (seconden). */
    static final float PAUZE_S = 1.2f;

    private static final Object SLOT = new Object();
    private static OfflineRecognizer motor;
    private static int motorDraden;
    private static long laatst; // elapsedRealtime
    /** Staat het model in het geheugen? (Ook te lezen zonder op het slot te wachten.) */
    private static volatile boolean klaar;
    /** Net geladen en nog niets mee gedaan: tot het eerste stuk gelukt is, telt een app die stopt mee ({@link #MIS}). */
    private static boolean proef;
    /** De draad die nu uitschrijft (null = niemand), en of die moet stoppen. */
    static volatile Thread eigenaar;
    private static volatile boolean stop;

    /** Het uitschrijven van deze draad afbreken (na het stuk waar hij mee bezig is). */
    static void stopVan(Thread t) { if (t != null && eigenaar == t) stop = true; }

    /**
     * Telt hoe vaak de app stopte bij het laden of het eerste stuk (de motor draait in de app zelf); na MAX_MIS niet meer
     * proberen, tot het model opnieuw gedownload is of er een nieuwe app staat. Bewaard als "aantal@wanneer de app geïnstalleerd is".
     */
    static final String MIS = "parakeetMis";
    static final int MAX_MIS = 2;

    /** Waarom Parakeet het nu niet kan doen (vaste tekst), of null als het kan. */
    static String nietNu(Context c) {
        if (Transcribe.luistert) return Taal.T("Parakeet schrijft pas uit als Slaappraat klaar is met luisteren");
        if (klaar) return null;
        if (mis(Transcribe.prefs(c).getString(MIS, ""), app(c)) >= MAX_MIS) return Taal.T("De app stopte twee keer bij het starten van Parakeet; verwijder het model en download het opnieuw, of kies een ander spraakmodel");
        return past(c) ? null : Taal.T("Te weinig vrij werkgeheugen voor Parakeet; sluit andere apps of kies een ander spraakmodel");
    }

    /** Is er genoeg geheugen vrij om te laden? */
    private static boolean past(Context c) {
        try {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
            return !mi.lowMemory && mi.availMem >= NODIG;
        } catch (Throwable t) { return true; }
    }

    static JSONObject schrijf(Context c, File wav, Transcribe.Model m, Transcribe.Progress p, boolean voice, int draden) throws Exception {
        if (!VoiceModels.supported(c)) throw new Transcribe.NuNiet(Taal.T("De spraakmotor ontbreekt in deze app-versie"));
        stop = false;
        eigenaar = Thread.currentThread();
        try {
            p.step("transcribe", 0);
            JSONArray uit = new JSONArray();
            synchronized (SLOT) {
                try (RandomAccessFile f = new RandomAccessFile(wav, "r")) {
                    OfflineRecognizer r = laad(c, m, draden);
                    long totaal = (f.length() - 44) / 2, van = 0;
                    while (van < totaal) {
                        if (stop || !voice && Transcribe.cancel) throw new Exception("Gestopt");
                        if (Transcribe.luistert) throw new Transcribe.NuNiet(Taal.T("Parakeet schrijft pas uit als Slaappraat klaar is met luisteren"));
                        short[] pcm = lees(f, van, (int) Math.min(STUK, totaal - van));
                        int n = van + pcm.length >= totaal ? pcm.length : knip(pcm, ZOEK);
                        for (JSONObject o : regels(herken(r, pcm, n), van * 1000 / RATE, (van + n) * 1000 / RATE)) uit.put(o);
                        if (proef) { proef = false; telMis(c, 0); }
                        van += n;
                        p.step("transcribe", (int) (van * 100 / totaal));
                    }
                } finally {
                    // Een gewone fout of Stoppen: de app stopte niet, dus dat telt niet
                    if (proef) { proef = false; telMis(c, mis(Transcribe.prefs(c).getString(MIS, ""), app(c)) - 1); }
                    laatst = SystemClock.elapsedRealtime();
                }
            }
            return new JSONObject().put("transcription", uit);
        } finally {
            eigenaar = null;
            new Handler(Looper.getMainLooper()).postDelayed(() -> opruimen(RUST_MS), RUST_MS + 500);
        }
    }

    private static OfflineRecognizer laad(Context c, Transcribe.Model m, int draden) throws Exception {
        if (motor != null && motorDraden == draden) return motor;
        weg();
        // De motor stopt de hele app als een bestand ontbreekt of afgekapt is: vooraf nakijken
        for (Transcribe.Deel d : m.delen) if (Transcribe.deelFile(c, d).length() != d.size) throw new Transcribe.NuNiet(Taal.T("Het spraakmodel is niet compleet; verwijder het en download het opnieuw"));
        proef = true;
        telMis(c, mis(Transcribe.prefs(c).getString(MIS, ""), app(c)) + 1); // vóór het laden op schijf: stopt de app hier, dan telt het
        try { motor = open(c, m, draden); } catch (Exception | LinkageError e) {
            App.log(c, "SPRAAK", "Parakeet laden mislukt: " + e.getClass().getSimpleName());
            throw new Transcribe.NuNiet(Taal.T("Parakeet starten lukt niet; kies een ander spraakmodel"));
        }
        motorDraden = draden;
        klaar = true;
        return motor;
    }

    private static OfflineRecognizer open(Context c, Transcribe.Model m, int draden) throws Exception {
        VoiceEngine.load();
        OfflineTransducerModelConfig t = OfflineTransducerModelConfig.builder()
                .setEncoder(pad(c, m, "encoder")).setDecoder(pad(c, m, "decoder")).setJoiner(pad(c, m, "joiner")).build();
        OfflineModelConfig model = OfflineModelConfig.builder().setTransducer(t).setTokens(pad(c, m, "tokens"))
                .setModelType("nemo_transducer").setNumThreads(draden).setProvider("cpu").setDebug(false).build();
        return new OfflineRecognizer(OfflineRecognizerConfig.builder().setOfflineModelConfig(model).setDecodingMethod("greedy_search").build());
    }

    /** Wanneer deze app geïnstalleerd of bijgewerkt is: een nieuwe app probeert het weer. */
    private static long app(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime; } catch (Exception e) { return 0; }
    }

    private static void telMis(Context c, int n) {
        SharedPreferences.Editor e = Transcribe.prefs(c).edit();
        (n > 0 ? e.putString(MIS, n + "@" + app(c)) : e.remove(MIS)).commit();
    }

    private static String pad(Context c, Transcribe.Model m, String begin) throws Exception {
        for (Transcribe.Deel d : m.delen) if (new File(d.file).getName().startsWith(begin)) return Transcribe.deelFile(c, d).getPath();
        throw new Exception("Onbekend model");
    }

    private static OfflineRecognizerResult herken(OfflineRecognizer r, short[] pcm, int n) {
        float[] f = new float[Math.max(n, RATE)]; // een heel kort laatste stukje: aangevuld met stilte
        for (int i = 0; i < n; i++) f[i] = pcm[i] / 32768f;
        OfflineStream s = r.createStream();
        try { s.acceptWaveform(f, RATE); r.decode(s); return r.getResult(s); } finally { s.release(); }
    }

    private static short[] lees(RandomAccessFile f, long van, int n) throws Exception {
        byte[] b = new byte[n * 2];
        f.seek(44 + van * 2);
        f.readFully(b);
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[2 * i] & 255) | b[2 * i + 1] << 8);
        return s;
    }

    /** Het model uit het geheugen als het al zo lang niet gebruikt is (0 = nu); nooit terwijl er iemand mee bezig is. */
    static void opruimen(long rust) {
        if (eigenaar != null) return;
        new Thread(App.veilig(() -> {
            synchronized (SLOT) { if (motor != null && SystemClock.elapsedRealtime() - laatst >= rust) weg(); }
        }), "spraak-opruimen").start();
    }

    private static void weg() { if (motor != null) { OfflineRecognizer r = motor; motor = null; klaar = false; r.release(); } }

    // ---------- zuiver (getest) ----------

    /** Hoe vaak de app stopte volgens de bewaarde tekst; van een vorige app telt niet. */
    static int mis(String s, long app) {
        int i = s == null ? -1 : s.indexOf('@');
        if (i < 1 || !s.substring(i + 1).equals(String.valueOf(app))) return 0;
        try { return Math.max(0, Integer.parseInt(s.substring(0, i))); } catch (NumberFormatException e) { return 0; }
    }

    private static final int BLOK = RATE / 20; // 50 ms

    /**
     * Waar een vol stuk geluid geknipt wordt: midden in het stilste moment (150 ms) van de laatste zoek samples, zodat er geen woord
     * doormidden gaat. Bij gelijke stilte het laatste moment. Is het stuk korter dan zoek, dan het hele stuk.
     */
    static int knip(short[] pcm, int zoek) {
        int n = pcm.length, begin = n - zoek;
        if (begin <= 0) return n;
        int blokken = zoek / BLOK;
        double[] e = new double[blokken];
        for (int k = 0; k < blokken; k++) for (int i = 0; i < BLOK; i++) { double x = pcm[begin + k * BLOK + i]; e[k] += x * x; }
        int best = -1;
        double min = Double.MAX_VALUE;
        for (int k = 1; k < blokken - 1; k++) {
            double som = e[k - 1] + e[k] + e[k + 1];
            if (som <= min) { min = som; best = k; }
        }
        return best < 0 ? n : begin + best * BLOK + BLOK / 2;
    }

    private static java.util.List<JSONObject> regels(OfflineRecognizerResult r, long vanMs, long totMs) throws Exception {
        return regels(r.getTokens(), r.getTimestamps(), r.getDurations(), vanMs, totMs);
    }

    /** Woorddelen met hun tijd (seconden in dit stuk) worden regels: een nieuwe na het einde van een zin of een pauze. */
    static java.util.List<JSONObject> regels(String[] delen, float[] tijd, float[] duur, long vanMs, long totMs) throws Exception {
        java.util.List<JSONObject> uit = new java.util.ArrayList<>();
        if (delen == null) return uit;
        StringBuilder b = new StringBuilder();
        float begin = 0, eind = 0;
        for (int i = 0; i < delen.length; i++) {
            float t = tijd != null && i < tijd.length ? tijd[i] : eind;
            boolean woord = delen[i].startsWith(" ") || delen[i].startsWith("\u2581");
            if (b.length() > 0 && woord && (zinKlaar(b, delen[i]) || t - eind > PAUZE_S)) { voeg(uit, b, begin, eind, vanMs, totMs); b.setLength(0); }
            if (b.length() == 0) begin = t;
            b.append(delen[i].replace('\u2581', ' '));
            eind = t + (duur != null && i < duur.length ? Math.max(0, duur[i]) : 0.08f);
        }
        voeg(uit, b, begin, eind, vanMs, totMs);
        return uit;
    }

    /** Eindigt de tekst op . ? of !, en is het geen losse letter of afkorting als "dr." of "m."? Na een getal telt het als er een hoofdletter volgt. */
    private static boolean zinKlaar(CharSequence b, String volgende) {
        String s = b.toString().trim();
        if (s.isEmpty()) return false;
        char c = s.charAt(s.length() - 1);
        if (c == '?' || c == '!') return true;
        if (c != '.') return false;
        String woord = s.substring(s.lastIndexOf(' ') + 1, s.length() - 1);
        return woord.length() > 2 || woord.matches("\\d+") && volgende.length() > 1 && Character.isUpperCase(volgende.charAt(1));
    }

    private static void voeg(java.util.List<JSONObject> uit, StringBuilder b, float begin, float eind, long vanMs, long totMs) throws Exception {
        String s = b.toString().replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) return;
        long van = Math.min(totMs, vanMs + Math.round(begin * 1000.0)), tot = Math.max(van, Math.min(totMs, vanMs + Math.round(eind * 1000.0)));
        uit.add(new JSONObject().put("text", s).put("offsets", new JSONObject().put("from", van).put("to", tot)));
    }
}
