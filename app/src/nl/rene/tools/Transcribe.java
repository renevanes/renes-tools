package nl.rene.tools;

import nl.rene.kern.Download;
import nl.rene.kern.Taal;

import nl.rene.kern.Regio;
import nl.rene.kern.ZoekWoorden;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Gesprekken uitschrijven. Android laat gewone apps het geluid van een telefoongesprek meestal niet rechtstreeks
 * opnemen; deze tool gebruikt eigen microfoonopnames en opnames die de telefoon-app zelf maakt
 * (bij Oppo: ODialer), zet ze om naar 16 kHz mono WAV en laat ze uitschrijven door whisper.cpp,
 * dat als programma in de app zit (lib/arm64-v8a/libwhisper.so) en helemaal op de telefoon draait.
 * Met het model Parakeet doet sherpa-onnx dat in de app zelf ({@link Parakeet}).
 * Het spraakmodel wordt eenmalig gedownload. Er gaat geen geluid of tekst de telefoon uit.
 */
final class Transcribe {

    private Transcribe() { }

    static final String DIR = "Gesprekken";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("transcribe", Context.MODE_PRIVATE); }

    // ---------- model ----------

    /** Eén bestand van een model: plek in de modelmap, adres, grootte en SHA-256 (een ander bestand wordt nooit gebruikt). */
    static final class Deel {
        final String file, url, sha256;
        final long size;
        Deel(String file, String url, long size, String sha256) { this.file = file; this.url = url; this.size = size; this.sha256 = sha256; }
    }

    static final class Model {
        /** label = de naam met de grootte erachter; versie = wat het precies is, voor Modellen beheren. */
        final String id, file, label, versie;
        final long size;
        /** De bestanden; het laatste komt er als laatste, dus staat dat er, dan is het model compleet. */
        final Deel[] delen;
        /** Eén regel over dit model bij het kiezen; "" = geen. */
        String uitleg = "";
        /** Werkgeheugen van de telefoon waaronder het traag kan zijn of niet past; 0 = overal goed. */
        long ram;
        /** Te traag om op te wachten na het inspreken: dan liever een ander model ({@link #voorInspreken}). */
        boolean traag;
        /** Draait met sherpa-onnx ({@link Parakeet}) in plaats van met whisper.cpp. */
        boolean parakeet;
        Model(String id, String label, String versie, Deel... delen) {
            this.id = id; this.label = label; this.versie = versie; this.delen = delen;
            this.file = delen[delen.length - 1].file;
            long n = 0;
            for (Deel d : delen) n += d.size;
            this.size = n;
        }
        Model uitleg(String u) { uitleg = u; return this; }
        Model ram(long r) { ram = r; return this; }
        Model traag() { traag = true; return this; }
        Model parakeet() { parakeet = true; return this; }
        /** Zo groot dat hij alleen via wifi mag als Rene dat bij Modellen koos. */
        boolean groot() { return size >= GROOT; }
    }

    static final long GROOT = 300_000_000L;

    /** De uitschrijfmotor in de app (app/lib/arm64-v8a/README.txt; EngineVersionTest houdt die twee gelijk). */
    static final String ENGINE = "whisper.cpp 1.9.6";

    private static final String WHISPER_BRON = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/";
    private static final String PARAKEET_BRON = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/47ae16ffe8296c615b38407145d645adf5f9e8c0/";
    private static final String PARAKEET_MAP = "parakeet-tdt-0.6b-v3/";

    static final Model[] MODELS = {
            // Controlegetallen van Hugging Face (LFS-oid = SHA-256); een ander bestand wordt nooit gebruikt
            new Model("base", Taal.T("Snel (57 MB)"), "Whisper base, OpenAI 2022",
                    new Deel("ggml-base-q5_1.bin", WHISPER_BRON + "ggml-base-q5_1.bin", 59_707_625L, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898")),
            new Model("small", Taal.T("Nauwkeurig (181 MB)"), "Whisper small, OpenAI 2022",
                    new Deel("ggml-small-q5_1.bin", WHISPER_BRON + "ggml-small-q5_1.bin", 190_085_487L, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb")),
            // Keuze van Rene (22-12-2026). Gemeten op dezelfde 14 s Nederlands (4 kernen): Snel 1,9 s, Nauwkeurig 6,4 s, Parakeet 0,9 s, Turbo 25 s
            new Model("parakeet", Taal.T("Parakeet (672 MB)"), "Parakeet TDT 0.6B v3, NVIDIA 2025 (CC BY 4.0)",
                    new Deel(PARAKEET_MAP + "tokens.txt", PARAKEET_BRON + "tokens.txt", 93_939L, "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
                    new Deel(PARAKEET_MAP + "joiner.int8.onnx", PARAKEET_BRON + "joiner.int8.onnx", 6_355_277L, "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98"),
                    new Deel(PARAKEET_MAP + "decoder.int8.onnx", PARAKEET_BRON + "decoder.int8.onnx", 11_845_274L, "0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5"),
                    new Deel(PARAKEET_MAP + "encoder.int8.onnx", PARAKEET_BRON + "encoder.int8.onnx", 653_312_901L, "269c3819b33395c9a85b68afa6378d76cb52ccb2f38cb9e657285c23e0a1ebe8"))
                    .uitleg(Taal.T("Weinig fouten en toch snel; herkent de taal zelf. Vraagt ruim 1 GB werkgeheugen.")).ram(5_000_000_000L).parakeet(),
            new Model("turbo", Taal.T("Whisper Turbo (574 MB)"), "Whisper large-v3-turbo, OpenAI 2024",
                    new Deel("ggml-large-v3-turbo-q5_0.bin", WHISPER_BRON + "ggml-large-v3-turbo-q5_0.bin", 574_041_195L, "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"))
                    .uitleg(Taal.T("Weinig fouten, maar traag: ongeveer 4 keer zo lang als Nauwkeurig. Inspreken gebruikt daarom een sneller model als dat er is.")).ram(5_000_000_000L).traag(),
    };

    static Model model(String id) { for (Model m : MODELS) if (m.id.equals(id)) return m; return null; }

    static File modelDir(Context c) { File d = new File(c.getFilesDir(), "whisper"); d.mkdirs(); return d; }

    /** Het bestand dat er als laatste komt: bestaat het, dan is het model compleet. */
    static File modelFile(Context c, Model m) { return new File(modelDir(c), m.file); }

    static File deelFile(Context c, Deel d) { return new File(modelDir(c), d.file); }

    /** Een model helemaal weghalen, ook wat er half van staat. */
    static void wis(Context c, Model m) {
        for (int i = m.delen.length - 1; i >= 0; i--) { File f = deelFile(c, m.delen[i]); f.delete(); part(f).delete(); }
        File map = modelFile(c, m).getParentFile();
        if (!map.equals(modelDir(c))) map.delete();
        if (m.parakeet) { prefs(c).edit().remove(Parakeet.MIS).apply(); Parakeet.opruimen(0); }
    }

    private static File part(File f) { return new File(f.getPath() + ".part"); }

    /** Het model dat gebruikt wordt: het gekozen model als dat geïnstalleerd is, anders een ander geïnstalleerd model. */
    static Model activeModel(Context c) {
        Model pref = model(prefs(c).getString("model", "base"));
        if (pref != null && modelFile(c, pref).isFile()) return pref;
        for (Model m : MODELS) if (modelFile(c, m).isFile()) return m;
        return null;
    }

    /** Het model voor inspreken (assistent, spraaknotities, Check-in): het gebruikte model, behalve als dat te traag is om op te wachten. */
    static Model voiceModel(Context c) {
        Model m = activeModel(c);
        if (m == null || !m.traag) return m;
        return model(voorInspreken(m.id, geinstalleerd(c)));
    }

    /** Welk model na het inspreken uitschrijft; er = wat er op de telefoon staat. Zuiver (getest). */
    static String voorInspreken(String gekozen, Set<String> er) {
        Model g = model(gekozen);
        if (g == null || !g.traag) return gekozen;
        for (String id : new String[]{"parakeet", "small", "base"}) if (er.contains(id)) return id;
        return gekozen;
    }

    /** Is er nu iets aan het uitschrijven (whisper of Parakeet)? */
    static boolean bezig() { return nu != null || proc != null || Parakeet.eigenaar != null; }

    /** Schrijft er nu een traag model uit (Turbo voor Slaappraat)? Dan duurt het te lang om er met inspreken op te wachten. */
    static boolean traagBezig() { Model m = nu; return m != null && m.traag; }
    private static volatile Model nu;

    /**
     * Slaappraat luistert nu met de microfoon. Parakeet draait in de app zelf en vraagt veel geheugen: ging er iets mis, dan
     * stopte ook het luisteren. Whisper is een los proces; dat kan dan wel.
     */
    static volatile boolean luistert;

    /** Zit de motor voor dit model in deze app? (Of whisper echt start, kijkt de zelftest na.) */
    static boolean motorEr(Context c, Model m) { return !m.parakeet || VoiceModels.supported(c); }

    /** Geheugen vrijmaken: Parakeet weg als niemand hem gebruikt. */
    static void geheugenVrij() { Parakeet.opruimen(0); }

    /** Het model dat het nu kan doen: m zelf, of een ander als m er niet (meer) is of Parakeet nu niet kan; null = geen. */
    static Model bruikbaar(Context c, Model m, boolean voice) {
        if (modelFile(c, m).isFile() && (!m.parakeet || Parakeet.nietNu(c) == null)) return m;
        String id = reserve(m.id, geinstalleerd(c), voice);
        return id == null ? null : model(id);
    }

    /** Welk whisper-model het overneemt; Turbo is te traag om na het inspreken op te wachten. Zuiver (getest). */
    static String reserve(String niet, Set<String> er, boolean voice) {
        for (String id : voice ? new String[]{"small", "base"} : new String[]{"small", "base", "turbo"}) if (!id.equals(niet) && er.contains(id)) return id;
        return null;
    }

    /** Hooguit eens per tien minuten in het logboek dat Parakeet niet kon (tussentekst en Slaappraat vragen het vaak). */
    static void meldNiet(Context c, String waarom) {
        long t = android.os.SystemClock.elapsedRealtime();
        if (nietGemeld != 0 && t - nietGemeld < 600_000L) return;
        nietGemeld = t;
        App.log(c, "SPRAAK", "Parakeet kan nu niet: " + waarom);
    }
    private static long nietGemeld;

    interface Progress { void step(String phase, int pct); }

    static volatile boolean cancel = false;
    /** Stopte Android het (tijdslimiet) en niet Rene? Dan blijft een halve download staan. */
    static volatile boolean doorAndroid;
    static volatile Process proc;
    /** Hoort het lopende whisper-proces bij een spraaknotitie? (Stoppen bij gesprekken mag die niet afbreken.) */
    static volatile boolean procVoice;
    /** Welke thread het lopende whisper-proces startte (Slaappraat stopt alleen zijn eigen proces). */
    static volatile Thread procOwner;
    static void stopOwnedBy(Thread t) { Process p = proc; if (p != null && t != null && procOwner == t) p.destroy(); Parakeet.stopVan(t); }
    /** Eén whisper tegelijk: twee tegelijk vreten geheugen en zaten elkaars werkbestanden in de weg. */
    private static final Object WHISPER = new Object();

    /** "Stoppen" bij Gesprekken uitschrijven: alleen dat werk, niet een spraaknotitie die net loopt. */
    static void stopCalls() {
        cancel = true;
        Process p = proc;
        if (p != null && !procVoice) p.destroy();
        // Parakeet kijkt zelf naar cancel (na het stuk waar hij mee bezig is)
    }

    /**
     * Downloadt een model, bestand voor bestand: eerst naar .part, pas na het controlegetal hernoemen. Valt de verbinding
     * weg, dan blijft het halve bestand staan en gaat een volgende keer daar verder; Stoppen gooit het weg.
     */
    static void download(Context c, Model m, Progress p) throws Exception {
        long klaar = 0, nodig = 0;
        for (Deel d : m.delen) { File f = deelFile(c, d); if (f.length() != d.size) nodig += Math.max(0, d.size - part(f).length()); }
        long vrij = modelDir(c).getUsableSpace();
        if (vrij > 0 && vrij < nodig + RUIMTE_OVER) throw new Exception(Taal.T("Te weinig vrije ruimte op je telefoon voor dit spraakmodel"));
        String[] net = {null};
        long[] keek = {0};
        java.util.function.BooleanSupplier stop = () -> {
            if (cancel) return true;
            long nu = System.currentTimeMillis();
            // Een groot model volgt Alleen via wifi (Modellen), ook als wifi onderweg wegvalt
            if (nu - keek[0] > 2000) {
                net[0] = netNiet(c, m);
                if (net[0] != null) net[0] = wachtOpNet(c, m);
                keek[0] = System.currentTimeMillis();
            }
            return cancel || net[0] != null;
        };
        p.step("download", 0);
        for (Deel d : m.delen) {
            File out = deelFile(c, d), part = part(out);
            out.getParentFile().mkdirs();
            if (out.length() == d.size) { klaar += d.size; continue; } // stond er al (gecontroleerd voor het hernoemen)
            final long voor = klaar;
            final int[] last = {-1};
            try {
                Download.haal(d.url, part, d.size, 0, (done, total) -> {
                    int pct = (int) ((voor + done) * 100 / m.size);
                    if (pct != last[0]) { p.step("download", pct); last[0] = pct; }
                }, stop);
            } catch (Download.Gestopt e) {
                if (cancel || net[0] == null) { if (!doorAndroid) wis(c, m); throw new Exception("Gestopt"); }
                throw new Exception(net[0]);
            } catch (Download.Offline e) {
                throw new Exception(Taal.T("Geen verbinding; download het opnieuw om verder te gaan waar hij was"));
            } catch (Download.GeenRuimte e) {
                throw new Exception(Taal.T("Te weinig vrije ruimte op je telefoon voor dit spraakmodel"));
            } catch (Download.Fataal e) { part.delete(); throw e; }
            if (!Download.sha256(part).equals(d.sha256)) { part.delete(); throw new Exception(Taal.T("Controlegetal van het spraakmodel klopt niet; niet geïnstalleerd")); }
            if (cancel) { if (!doorAndroid) wis(c, m); throw new Exception("Gestopt"); }
            if (!part.renameTo(out)) throw new Exception("Model opslaan lukt niet");
            klaar += d.size;
        }
    }

    /** Waarop het downloaden nu wacht (wifi die even weg is), of null. */
    static volatile String wachtNet;

    /** Wifi even weg: hooguit 20 minuten wachten tot het weer mag (zoals bij de andere modellen); geeft de reden als dat niet gebeurt. */
    private static String wachtOpNet(Context c, Model m) {
        long tot = System.currentTimeMillis() + 20 * 60_000L;
        String niet = netNiet(c, m);
        try {
            while (niet != null && !cancel && System.currentTimeMillis() < tot) {
                wachtNet = niet;
                Thread.sleep(2000);
                niet = netNiet(c, m);
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        finally { wachtNet = null; }
        return niet;
    }

    /** Hoeveel er van een model al binnen is (een onderbroken download gaat daar verder). */
    static long binnen(Context c, Model m) {
        long n = 0;
        for (Deel d : m.delen) { File f = deelFile(c, d); n += f.length() == d.size ? d.size : Math.min(d.size, part(f).length()); }
        return n;
    }

    /** Waarom een groot model nu niet via dit netwerk mag (Alleen via wifi, roaming), of null als het mag. */
    static String netNiet(Context c, Model m) {
        if (!m.groot() || ModelDownloadService.netBlocked(c) == null) return null;
        return LocalAi.wifiOnly(c) ? Taal.T("Dit model is groot en gaat alleen via wifi; probeer het op wifi, of zet Alleen via wifi uit bij Modellen")
                : Taal.T("In het buitenland (roaming) downloadt de app geen modellen.");
    }

    /** Zoveel blijft er minstens vrij na het downloaden van een spraakmodel. */
    private static final long RUIMTE_OVER = 100_000_000L;

    // ---------- opnames vinden ----------

    static final String[] AUDIO = {".m4a", ".mp3", ".amr", ".aac", ".wav", ".ogg", ".opus", ".3gp", ".awb", ".3ga"};

    /** Mappen waar telefoon-apps (Oppo/ColorOS, OnePlus, Realme, Xiaomi, Samsung ...) gespreksopnames zetten. */
    static final String[] FOLDERS = {
            "Music/Recordings/Call Recordings", "Recordings/Call Recordings", "Recordings/Call", "Recordings/call",
            "Music/Recordings/Call", "Documents/Recordings/Call Recordings", "Call Recordings", "CallRecordings",
            "Call", "Record/Call", "Record/PhoneRecord", "PhoneRecord", "Sounds/CallRecord", "MIUI/sound_recorder/call_rec",
            "Music/Recordings/Call recordings"};

    /**
     * Mag dit pad uitgeschreven of afgespeeld worden? Alleen geluidsbestanden: de eigen opnamemap, of buiten de
     * privémap van de app (gedeelde opslag). Zo kan een vreemd pad (bijv. uit een teruggezette backup) geen
     * privébestanden van de app laten lezen.
     */
    static boolean allowedRecording(Context c, String path) { return allowedRecording(c, path, true); }

    /** mustExist = false: alleen de vorm van het pad (bij terugzetten staat de opname er misschien nog niet). */
    static boolean allowedRecording(Context c, String path, boolean mustExist) {
        if (path == null || path.isEmpty() || !isAudio(path)) return false;
        try {
            File f = new File(path).getCanonicalFile();
            if (mustExist && !f.isFile()) return false;
            File own = CallRecordings.dir(c).getCanonicalFile();
            if (own.equals(f.getParentFile())) return true;
            String p = f.getPath();
            String data = c.getApplicationInfo().dataDir == null ? "" : new File(c.getApplicationInfo().dataDir).getCanonicalPath();
            if (!data.isEmpty() && (p.equals(data) || p.startsWith(data + "/"))) return false;
            return !(p.startsWith("/data/") || p.startsWith("/proc/") || p.startsWith("/dev/") || p.startsWith("/sys/"));
        } catch (Exception e) { return false; }
    }

    static boolean isAudio(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String e : AUDIO) if (n.endsWith(e)) return true;
        return false;
    }

    /** Een opname die nog geschreven wordt (lopend gesprek) overslaan. */
    static boolean recent(File f) { return System.currentTimeMillis() - f.lastModified() < 15_000L; }

    static void scan(File d, int depth, Set<String> out) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (f.isDirectory()) { if (depth > 0 && !f.getName().startsWith(".")) scan(f, depth - 1, out); }
            else if (isAudio(f.getName()) && f.length() > 2000 && !recent(f)) out.add(f.getAbsolutePath());
        }
    }

    /** Alle gevonden opnames (paden), uit de bekende mappen, een zelf gekozen map en MediaStore. */
    static List<File> findRecordings(Context c) {
        Set<String> paths = new HashSet<>();
        File[] own = CallRecordings.dir(c).listFiles((d, name) -> RecordingFiles.validName(name));
        if (own != null) for (File f : own) paths.add(f.getAbsolutePath());
        if (!MainActivity.hasFilesAccess(c)) {
            List<File> local = new ArrayList<>();
            for (String p : paths) local.add(new File(p));
            local.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            return local;
        }
        File root = Environment.getExternalStorageDirectory();
        for (String f : FOLDERS) scan(new File(root, f), 2, paths);
        String extra = prefs(c).getString("folder", "");
        if (!extra.isEmpty()) scan(new File(extra), 3, paths);
        if (Build.VERSION.SDK_INT >= 29) {
            String[] cols = {MediaStore.Audio.Media.DATA};
            String sel = MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ?";
            try (Cursor cur = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, sel,
                    new String[]{"%Call%", "%call%"}, null)) {
                if (cur != null) while (cur.moveToNext()) {
                    String p = cur.getString(0);
                    if (p != null && isAudio(p) && new File(p).isFile() && !recent(new File(p))) paths.add(p);
                }
            } catch (Exception ignored) { }
        }
        List<File> out = new ArrayList<>();
        for (String p : paths) out.add(new File(p));
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    private static final Map<String, Long> durCache = new HashMap<>();

    /** Duur van een opname; onthouden (ook na herstart), want MediaMetadataRetriever is traag. */
    static synchronized long durationMs(Context c, File f) {
        String k = f.getPath() + ":" + f.lastModified() + ":" + f.length();
        Long d = durCache.get(k);
        if (d != null) return d;
        SharedPreferences dp = c.getSharedPreferences("txdur", Context.MODE_PRIVATE);
        if (dp.contains(k)) { d = dp.getLong(k, 0); durCache.put(k, d); return d; }
        long ms = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            String s = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            ms = s == null ? 0 : Long.parseLong(s);
        } catch (Exception ignored) {
        } finally { try { r.release(); } catch (Exception ignored) { } }
        durCache.put(k, ms);
        dp.edit().putLong(k, ms).apply();
        return ms;
    }

    static String id(File f) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest((f.getAbsolutePath() + ":" + f.length()).getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 10; i++) b.append(String.format(Locale.US, "%02x", h[i]));
            return b.toString();
        } catch (Exception e) { return String.valueOf(f.getAbsolutePath().hashCode()); }
    }

    static File transcriptDir(Context c) { File d = new File(c.getFilesDir(), "transcripts"); d.mkdirs(); return d; }

    static File transcriptFile(Context c, String id) { return new File(transcriptDir(c), id + ".json"); }

    // ---------- koppelen aan de oproepgeschiedenis ----------

    /** Zoekt de oproep bij een opname: nummer in de bestandsnaam en/of tijdstip en duur. */
    static Calls.Call matchCall(File f, long durMs, List<Calls.Call> calls) {
        long end = f.lastModified(), start = end - durMs;
        String digits = f.getName().replaceAll("[^0-9]", " ");
        Calls.Call best = null;
        long bestScore = Long.MAX_VALUE;
        for (Calls.Call k : calls) {
            if (k.date > end + 60_000L) continue;
            if (k.date < start - 30 * 60_000L) break; // lijst is nieuwste eerst
            long callEnd = k.date + k.duration * 1000L;
            long diff = Math.min(Math.abs(callEnd - end), Math.abs(k.date - start));
            if (diff > 3 * 60_000L) continue;
            long score = diff;
            String num = k.number == null ? "" : k.number.replaceAll("[^0-9]", "");
            if (num.length() >= 6 && digits.contains(num.substring(num.length() - 6))) score -= 10 * 60_000L;
            if (score < bestScore) { bestScore = score; best = k; }
        }
        return best;
    }

    // ---------- omzetten naar 16 kHz mono WAV ----------

    static void writeWavHeader(RandomAccessFile w, int dataLen) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + dataLen).put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes("US-ASCII")).putInt(dataLen);
        w.seek(0);
        w.write(b.array());
    }

    /** Decodeert een audiobestand met de decoders van Android en schrijft 16 kHz mono 16-bit WAV. */
    static void toWav(File in, File out, long durMs, Progress p) throws Exception { toWav(in, out, durMs, p, false); }

    /** voice = voor een spraaknotitie: "Stoppen" bij gesprekken uitschrijven geldt daar niet. */
    static void toWav(File in, File out, long durMs, Progress p, boolean voice) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try (RandomAccessFile w = new RandomAccessFile(out, "rw")) {
            w.setLength(0);
            writeWavHeader(w, 0);
            ex.setDataSource(in.getPath());
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new Exception("Geen geluid gevonden in " + in.getName());
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            boolean isFloat = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            double pos = 0;               // positie in de bronsamples voor het herbemonsteren
            long srcIndex = 0;            // aantal verwerkte bron(mono)samples
            short prev = 0;
            int dataLen = 0, lastPct = -1;
            ByteBuffer ob = ByteBuffer.allocate(1 << 16).order(ByteOrder.LITTLE_ENDIAN);
            double step = rate / 16000.0;
            while (!outDone) {
                if (!voice && cancel) throw new Exception("Gestopt");
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    step = rate / 16000.0;
                    int enc = of.containsKey("pcm-encoding") ? of.getInteger("pcm-encoding") : 2; // 2 = 16-bit, 4 = float
                    if (enc != 2 && enc != 4) throw new Exception("Audioformaat wordt niet ondersteund");
                    isFloat = enc == 4;
                } else if (oi >= 0) {
                    ByteBuffer bb = codec.getOutputBuffer(oi);
                    if (bb != null && info.size > 0) {
                        bb.position(info.offset).limit(info.offset + info.size);
                        bb.order(ByteOrder.nativeOrder());
                        java.nio.ShortBuffer sb = isFloat ? null : bb.asShortBuffer();
                        java.nio.FloatBuffer fb = isFloat ? bb.asFloatBuffer() : null;
                        int frames = (isFloat ? fb.remaining() : sb.remaining()) / Math.max(1, ch);
                        for (int f = 0; f < frames; f++) {
                            int sum = 0;
                            for (int k = 0; k < ch; k++) {
                                if (isFloat) sum += (int) Math.max(-32768, Math.min(32767, fb.get(f * ch + k) * 32767f));
                                else sum += sb.get(f * ch + k);
                            }
                            short cur = (short) (sum / Math.max(1, ch));
                            // Lineair herbemonsteren naar 16 kHz (ruim voldoende voor spraak).
                            while (pos <= srcIndex) {
                                double frac = pos - (srcIndex - 1);
                                short v = (short) (prev + (cur - prev) * Math.max(0, Math.min(1, frac)));
                                ob.putShort(v);
                                if (!ob.hasRemaining()) { w.write(ob.array(), 0, ob.position()); dataLen += ob.position(); ob.clear(); }
                                pos += step;
                            }
                            prev = cur;
                            srcIndex++;
                        }
                        if (durMs > 0) {
                            int pct = (int) Math.min(100, info.presentationTimeUs / 10 / durMs);
                            if (pct != lastPct) { p.step("decode", pct); lastPct = pct; }
                        }
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            if (ob.position() > 0) { w.write(ob.array(), 0, ob.position()); dataLen += ob.position(); }
            writeWavHeader(w, dataLen);
        } finally {
            if (codec != null) { try { codec.stop(); } catch (Exception ignored) { } codec.release(); }
            ex.release();
        }
    }

    // ---------- whisper.cpp uitvoeren ----------

    /** Alleen digitale stilte overslaan; ook heel zachte samples blijven naar het spraakmodel gaan.
     * Dit is het vaste WAV-formaat van toWav, SleepTalk en VoiceNote, geen willekeurig bronbestand. */
    static boolean silentWav(File wav) throws java.io.IOException { return silentWav(wav, false); }

    static boolean silentWav(File wav, boolean cancellable) throws java.io.IOException {
        try (RandomAccessFile r = new RandomAccessFile(wav, "r")) {
            byte[] header = new byte[44];
            r.readFully(header);
            ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            int bytes = h.getInt(40);
            if (!"RIFF".equals(new String(header, 0, 4, "US-ASCII"))
                    || !"WAVEfmt ".equals(new String(header, 8, 8, "US-ASCII"))
                    || !"data".equals(new String(header, 36, 4, "US-ASCII"))
                    || h.getInt(16) != 16 || h.getShort(20) != 1 || h.getShort(22) != 1
                    || h.getInt(24) != 16000 || h.getInt(28) != 32000 || h.getShort(32) != 2 || h.getShort(34) != 16
                    || bytes < 0 || (bytes & 1) != 0 || r.length() != 44L + bytes || h.getInt(4) != 36L + bytes)
                throw new java.io.IOException("De voorbereide opname is onvolledig of heeft een ongeldig audioformaat");
            byte[] block = new byte[65536];
            int n;
            while ((n = r.read(block)) != -1) {
                if (cancellable && cancel) throw new java.io.IOException("Gestopt");
                for (int i = 0; i < n; i++) if (block[i] != 0) return false;
            }
            if (cancellable && cancel) throw new java.io.IOException("Gestopt");
            return true;
        }
    }

    static File binary(Context c, boolean generic) {
        return new File(c.getApplicationInfo().nativeLibraryDir, generic ? "libwhisper_generic.so" : "libwhisper.so");
    }

    static boolean supported() {
        for (String a : Build.SUPPORTED_64_BIT_ABIS) if ("arm64-v8a".equals(a)) return true;
        return false;
    }

    /** Draait whisper; geeft de JSON-uitvoer. Valt terug op de algemene versie als de snelle niet draait op deze processor. */
    static JSONObject whisper(Context c, File wav, Model m, Progress p) throws Exception { return whisper(c, wav, m, p, false); }

    /** voice = voor een spraaknotitie (los van "Stoppen" bij gesprekken uitschrijven). */
    static JSONObject whisper(Context c, File wav, Model m, Progress p, boolean voice) throws Exception { return whisper(c, wav, m, p, voice, 0); }

    /** maxThreads > 0: hooguit zoveel rekenkernen (Slaappraat 's nachts: rustig aan, minder warm). 0 = zoals altijd. */
    static JSONObject whisper(Context c, File wav, Model m, Progress p, boolean voice, int maxThreads) throws Exception {
        synchronized (WHISPER) {
            Model kan = bruikbaar(c, m, voice);
            if (kan != m) {
                String niet = m.parakeet ? Parakeet.nietNu(c) : null;
                if (niet != null) meldNiet(c, (luistert ? "Slaappraat luistert" : niet.startsWith("Te weinig") ? "te weinig vrij geheugen" : "stopte eerder de app") + (kan == null ? "" : ", nu " + kan.id));
                if (kan == null) throw niet != null ? new NuNiet(niet) : new Exception(Taal.T("Download eerst een spraakmodel"));
                m = kan;
            }
            nu = m;
            // De uitkomst zegt met welk model het echt gebeurde
            try { return met(c, wav, m, p, voice, maxThreads).put("model", m.id); }
            catch (NuNiet e) {
                // Parakeet start niet, of Slaappraat begon net te luisteren: een ander model als dat er is
                String id = reserve(m.id, geinstalleerd(c), voice);
                if (id == null) throw e;
                nu = m = model(id);
                return met(c, wav, m, p, voice, maxThreads).put("model", m.id);
            } finally { nu = null; }
        }
    }

    /** Uitschrijven kan nu even niet, maar aan de opname ligt het niet: later opnieuw proberen. */
    static final class NuNiet extends Exception { NuNiet(String m) { super(m); } }

    /** Waarom inspreken nu niets zou opleveren (Parakeet past niet en er is geen ander), of null: vóór het opnemen te vragen. */
    static String inspreekNiet(Context c) {
        Model m = voiceModel(c);
        return m == null || bruikbaar(c, m, true) != null ? null : m.parakeet ? Parakeet.nietNu(c) : null;
    }

    private static Set<String> geinstalleerd(Context c) {
        Set<String> er = new HashSet<>();
        for (Model x : MODELS) if (modelFile(c, x).isFile()) er.add(x.id);
        return er;
    }

    private static JSONObject met(Context c, File wav, Model m, Progress p, boolean voice, int maxThreads) throws Exception {
        ModelUse.touch(c, "spraak:" + m.id);
        if (m.parakeet) {
            if (!voice && cancel) throw new Exception("Gestopt");
            if (silentWav(wav, !voice)) { p.step("transcribe", 100); return new JSONObject().put("transcription", new JSONArray()); }
            return Parakeet.schrijf(c, wav, m, p, voice, draden(maxThreads));
        }
        boolean generic = prefs(c).getBoolean("generic", false);
        try {
            return runWhisper(c, wav, m, generic, p, voice, maxThreads);
        } catch (IllegalStateException e) {
            if (generic) throw new Exception(e.getMessage());
            prefs(c).edit().putBoolean("generic", true).apply();
            return runWhisper(c, wav, m, true, p, voice, maxThreads);
        }
    }

    private static int draden(int max) {
        int n = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 2));
        return max > 0 ? Math.min(n, max) : n;
    }

    private static JSONObject runWhisper(Context c, File wav, Model m, boolean generic, Progress p, boolean voice, int maxThreads) throws Exception {
        if (!voice && cancel) throw new Exception("Gestopt");
        if (silentWav(wav, !voice)) {
            p.step("transcribe", 100);
            if (!voice && cancel) throw new Exception("Gestopt");
            return new JSONObject().put("transcription", new JSONArray());
        }
        File bin = binary(c, generic);
        if (!bin.isFile()) throw new Exception("Het uitschrijfprogramma ontbreekt in deze app-versie");
        File outBase = new File(c.getCacheDir(), "whisper-out-" + System.nanoTime()); // eigen werkbestand per keer
        File[] stale = c.getCacheDir().listFiles((d, n) -> n.startsWith("whisper-out"));
        if (stale != null) for (File f : stale) if (System.currentTimeMillis() - f.lastModified() > 3_600_000L) f.delete();
        File json = new File(outBase.getPath() + ".json");
        json.delete();
        int threads = draden(maxThreads);
        List<String> cmd = new ArrayList<>();
        cmd.add(bin.getPath());
        cmd.add("-m"); cmd.add(modelFile(c, m).getPath());
        cmd.add("-f"); cmd.add(wav.getPath());
        // Ingesproken (assistent, spraaknotities): in de taal van de app; gesprekken: de taal die bij Gesprekken uitschrijven gekozen is
        cmd.add("-l"); cmd.add(voice && Taal.en(c) ? "en" : prefs(c).getString("lang", "nl"));
        cmd.add("-t"); cmd.add(String.valueOf(threads));
        cmd.add("-pp");
        cmd.add("-oj");
        cmd.add("-of"); cmd.add(outBase.getPath());
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().put("HOME", c.getFilesDir().getPath());
        Process pr = pb.start();
        procVoice = voice;
        procOwner = Thread.currentThread();
        proc = pr;
        if (!voice && cancel) pr.destroy();
        StringBuilder tail = new StringBuilder();
        int code;
        try {
        // Meteen één keer melden (zelfde als bij het begin): wie wil stoppen, kan dat zo al voor het eerste venster van 30 s
        p.step("transcribe", 0);
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(pr.getInputStream(), "UTF-8"))) {
            String line;
            java.util.regex.Pattern prog = java.util.regex.Pattern.compile("progress\\s*=\\s*(\\d+)%");
            while ((line = r.readLine()) != null) {
                java.util.regex.Matcher mt = prog.matcher(line);
                if (mt.find()) p.step("transcribe", Integer.parseInt(mt.group(1)));
                tail.append(line).append('\n');
                if (tail.length() > 4000) tail.delete(0, tail.length() - 4000);
            }
        }
        code = pr.waitFor();
        } finally { proc = null; procVoice = false; procOwner = null; pr.destroy(); /* nooit een los proces laten doorlopen */ }
        if (!voice && cancel) { json.delete(); throw new Exception("Gestopt"); }
        // 132 = SIGILL: processor kent een instructie van de snelle versie niet.
        if (code == 132 || code == 128 + 4 || tail.indexOf("Illegal instruction") >= 0)
            throw new IllegalStateException("Processor wordt niet ondersteund");
        if (code != 0 || !json.isFile()) {
            String t = tail.toString().trim();
            if (t.length() > 300) t = t.substring(t.length() - 300);
            json.delete();
            throw new Exception("Uitschrijven mislukt (code " + code + ")" + (t.isEmpty() ? "" : ": " + t));
        }
        try { return new JSONObject(TekstBestand.lees(json, false)); }
        finally { json.delete(); } // ook als lezen mislukt: geen uitgeschreven tekst laten staan
    }

    // ---------- uitschrijven en opslaan ----------

    /** Schrijft één opname uit en bewaart het transcript. */
    static void transcribeOne(Context c, File f, Progress p) throws Exception {
        // Een spraaknotitie gebruikt hetzelfde spraakmodel en dezelfde werkbestanden: eerst die laten afmaken
        for (int i = 0; i < 600 && "working".equals(VoiceNote.state); i++) Thread.sleep(500);
        Model m = activeModel(c);
        if (m == null) throw new Exception("Download eerst een spraakmodel");
        long dur = durationMs(c, f);
        File wav = new File(c.getCacheDir(), "rec.wav");
        try {
            p.step("decode", 0);
            toWav(f, wav, dur, p);
            p.step("transcribe", 0);
            JSONObject out = whisper(c, wav, m, p);
            JSONArray segs = new JSONArray();
            JSONArray tr = out.optJSONArray("transcription");
            StringBuilder all = new StringBuilder();
            if (tr != null) for (int i = 0; i < tr.length(); i++) {
                JSONObject s = tr.getJSONObject(i);
                String text = SpeechText.segment(s.optString("text"));
                if (text.isEmpty()) continue;
                JSONObject off = s.optJSONObject("offsets");
                segs.put(new JSONObject().put("from", off == null ? 0 : off.optLong("from"))
                        .put("to", off == null ? 0 : off.optLong("to")).put("text", text));
                all.append(text).append(' ');
            }
            JSONObject t = new JSONObject();
            t.put("id", id(f)).put("path", f.getAbsolutePath()).put("file", f.getName())
                    .put("size", f.length()).put("mtime", f.lastModified()).put("duration", dur)
                    .put("model", out.optString("model", m.id)).put("lang", prefs(c).getString("lang", "nl"))
                    .put("created", System.currentTimeMillis()).put("segments", segs).put("text", all.toString().trim());
            Calls.Call k = c.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ? matchCall(f, dur, Calls.read(c, 3000)) : null;
            if (k != null) {
                t.put("number", k.number == null ? "" : k.number).put("name", Calls.name(c, k))
                        .put("callDate", k.date).put("kind", Calls.kind(k.type));
            }
            TekstBestand.schrijf(transcriptFile(c, t.getString("id")), t.toString(), false);
            saveMeta(c, t);
        } finally {
            wav.delete();
        }
    }

    /** Korte samenvatting per transcript, zodat de lijst niet elk volledig transcript hoeft te lezen. */
    static void saveMeta(Context c, JSONObject t) throws Exception {
        String text = t.optString("text");
        JSONObject m = new JSONObject().put("file", t.optString("file")).put("mtime", t.optLong("mtime"))
                .put("duration", t.optLong("duration")).put("preview", text.length() > 140 ? text.substring(0, 140) + "…" : text);
        if (t.has("name")) m.put("name", t.optString("name")).put("number", t.optString("number")).put("kind", t.optString("kind"));
        c.getSharedPreferences("txmeta", Context.MODE_PRIVATE).edit().putString(t.optString("id"), m.toString()).apply();
    }

    static JSONObject meta(Context c, String id) {
        String s = c.getSharedPreferences("txmeta", Context.MODE_PRIVATE).getString(id, null);
        try {
            if (s != null) return new JSONObject(s);
            JSONObject t = loadTranscript(c, id);
            if (t == null) return null;
            saveMeta(c, t);
            return new JSONObject(c.getSharedPreferences("txmeta", Context.MODE_PRIVATE).getString(id, "{}"));
        } catch (Exception e) { return null; }
    }

    static void delete(Context c, String id) {
        transcriptFile(c, id).delete();
        c.getSharedPreferences("txmeta", Context.MODE_PRIVATE).edit().remove(id).apply();
    }

    static JSONObject loadTranscript(Context c, String id) {
        File f = transcriptFile(c, id);
        try { return f.isFile() ? new JSONObject(TekstBestand.lees(f, false)) : null; } catch (Exception e) { return null; }
    }

    /** Opnames met (indien gevonden) de bijbehorende oproep en of ze al uitgeschreven zijn. */
    static String listJson(Context c) throws Exception {
        List<File> recs = findRecordings(c);
        boolean callPerm = c.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        List<Calls.Call> calls = callPerm ? Calls.read(c, 3000) : new ArrayList<>();
        JSONArray arr = new JSONArray();
        Set<String> seen = new HashSet<>();
        int n = 0;
        for (File f : recs) {
            if (n++ >= 400) break;
            String id = id(f);
            seen.add(id);
            JSONObject o = new JSONObject().put("id", id).put("file", f.getName()).put("path", f.getAbsolutePath())
                    .put("mtime", f.lastModified()).put("size", f.length());
            JSONObject t = transcriptFile(c, id).isFile() ? meta(c, id) : null;
            if (t != null) {
                o.put("done", true).put("duration", t.optLong("duration")).put("preview", t.optString("preview"));
                if (t.has("name")) o.put("name", t.optString("name")).put("number", t.optString("number")).put("kind", t.optString("kind"));
            } else {
                long dur = durationMs(c, f);
                o.put("done", false).put("duration", dur);
                Calls.Call k = matchCall(f, dur, calls);
                if (k != null) o.put("name", Calls.name(c, k)).put("number", k.number == null ? "" : k.number).put("kind", Calls.kind(k.type));
            }
            arr.put(o);
        }
        // Transcripten waarvan de opname intussen weg is, blijven zichtbaar.
        File[] ts = transcriptDir(c).listFiles();
        if (ts != null) for (File tf : ts) {
            String id = tf.getName().replace(".json", "");
            if (seen.contains(id) || !tf.getName().endsWith(".json")) continue;
            JSONObject t = meta(c, id);
            if (t == null) continue;
            JSONObject o = new JSONObject().put("id", id).put("file", t.optString("file")).put("mtime", t.optLong("mtime"))
                    .put("done", true).put("gone", true).put("duration", t.optLong("duration")).put("preview", t.optString("preview"));
            if (t.has("name")) o.put("name", t.optString("name")).put("number", t.optString("number")).put("kind", t.optString("kind"));
            arr.put(o);
        }
        return new JSONObject().put("recordings", arr).toString();
    }

    static String searchJson(Context c, String q) throws Exception {
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        JSONArray out = new JSONArray();
        File[] ts = transcriptDir(c).listFiles();
        if (ts != null && needle.length() >= 2) for (File tf : ts) {
            if (!tf.getName().endsWith(".json")) continue;
            JSONObject t = loadTranscript(c, tf.getName().replace(".json", ""));
            if (t == null) continue;
            JSONArray segs = t.optJSONArray("segments");
            String naam = t.optString("name");
            boolean nameHit = ZoekWoorden.past(naam, needle);
            if (segs != null) for (int i = 0; i < segs.length() && out.length() < 300; i++) {
                JSONObject s = segs.getJSONObject(i);
                if (nameHit && i > 0) break;
                if (nameHit || ZoekWoorden.past(naam + "\n" + s.optString("text"), needle)) {
                    out.put(new JSONObject().put("id", t.optString("id")).put("name", t.optString("name", t.optString("file")))
                            .put("mtime", t.optLong("mtime")).put("from", s.optLong("from")).put("text", s.optString("text")));
                }
            }
        }
        return new JSONObject().put("results", out).toString();
    }

    static String fmtTime(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** Zet transcripten als tekstbestand in de backup-map (Gesprekken/). id leeg = allemaal. */
    static int export(Context c, String onlyId) throws Exception {
        android.net.Uri tree = DoelMap.destUri(c);
        if (tree == null) throw new Exception("Kies eerst een backup-map (Instellingen)");
        DoelMap.Dest dest = new DoelMap.Dest(c.getContentResolver(), tree);
        DoelMap.DestDir dir = dest.dir(DIR, true);
        java.text.SimpleDateFormat fn = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US);
        java.text.SimpleDateFormat df = Regio.df(c, "EEEE d MMMM yyyy HH:mm");
        int n = 0;
        File[] ts = transcriptDir(c).listFiles();
        // Eerst alle namen bepalen: twee gesprekken in dezelfde minuut met dezelfde persoon (of twee zonder naam)
        // krijgen anders dezelfde bestandsnaam en overschrijven elkaar. Vaste regel (op id), dus ook bij één export.
        java.util.TreeMap<String, String> names = new java.util.TreeMap<>(); // id → naam
        Map<String, Integer> seen = new HashMap<>();
        if (ts != null) {
            java.util.Arrays.sort(ts, (x, y) -> x.getName().compareTo(y.getName()));
            for (File tf : ts) {
                if (!tf.getName().endsWith(".json")) continue;
                String id = tf.getName().replace(".json", "");
                JSONObject t = loadTranscript(c, id);
                if (t == null) continue;
                long when = t.optLong("callDate", t.optLong("mtime"));
                String who = t.optString("name", "");
                String base = fn.format(new java.util.Date(when)) + "_" + Sms.safeName(who.isEmpty() ? "gesprek" : who);
                int k = seen.merge(base.toLowerCase(Locale.ROOT), 1, Integer::sum);
                names.put(id, (k == 1 ? base : base + " (" + k + ")") + ".txt");
            }
        }
        if (ts != null) for (File tf : ts) {
            if (!tf.getName().endsWith(".json")) continue;
            String id = tf.getName().replace(".json", "");
            if (onlyId != null && !onlyId.isEmpty() && !onlyId.equals(id)) continue;
            JSONObject t = loadTranscript(c, id);
            if (t == null || !names.containsKey(id)) continue;
            long when = t.optLong("callDate", t.optLong("mtime"));
            String who = t.optString("name", "");
            String name = names.get(id);
            try (Sms.Out w = Sms.open(dest, dir, name, "text/plain")) {
                w.write("Gesprek" + (who.isEmpty() ? "" : " met " + who) + (t.optString("number").isEmpty() || who.equals(t.optString("number")) ? "" : " (" + t.optString("number") + ")") + "\r\n");
                w.write(df.format(new java.util.Date(when)) + " · duur " + fmtTime(t.optLong("duration")) + "\r\n");
                w.write("Opname: " + t.optString("file") + " · uitgeschreven door Tools (Whisper " + t.optString("model") + ", op de telefoon)\r\n\r\n");
                JSONArray segs = t.optJSONArray("segments");
                if (segs != null) for (int i = 0; i < segs.length(); i++) {
                    JSONObject s = segs.getJSONObject(i);
                    w.write("[" + fmtTime(s.optLong("from")) + "] " + s.optString("text") + "\r\n");
                }
                w.done(); // pas nu vervangt het nieuwe bestand het oude
            }
            n++;
        }
        if (n == 0) throw new Exception("Nog geen uitgeschreven gesprekken");
        return n;
    }
}
