package nl.rene.tools;

import nl.rene.kern.Statistiek;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Waarom stopte de app de vorige keer? (wens van Rene, 03-12-2026: "de podcastspeler crashte vannacht" en het foutlogboek
 * wist van niets). Het logboek ziet alleen fouten in de eigen Java-code (CRASH, DRAAD); Android houdt daarnaast zelf bij
 * waarom een proces stopte (ApplicationExitInfo, vanaf Android 11): niet meer reageren (ANR), een vastloper buiten Java,
 * weinig geheugen, door Android of de fabrikant gestopt. Bij elke start zet Tools wat er sinds de vorige keer bij kwam in
 * het logboek, alleen met vaste woorden, de woorden waarmee Android het zelf noemt ({@link #toelichting}), tijden, geheugen
 * in MB en bij niet meer reageren de plek in de code van de
 * hoofddraad (namen van klassen en methoden, geen gegevens).
 * Vastlopers en niet meer reageren met de app in beeld krijgen soort CRASH (die gaan meteen mee); de rest één regel AFSLUITING.
 * Stoppen op de achtergrond door Android komt vaak voor (zeker op toestellen die apps streng opruimen, op sommige dagen
 * tientallen keren): dat telt Tools op en komt hooguit eens per {@link #SAMEN_MS} in één regel.
 * Of Tools toen stil stond, zegt Tools zelf: het geeft Android steeds de stand mee ({@link Stand}: in beeld of niet en
 * sinds wanneer, en wat er liep: {@link #LOOPT}) en die staat na het stoppen bij de reden.
 */
final class Afsluiting {
    private Afsluiting() { }

    /** Eerste keer (nog niets bijgehouden): zo ver terugkijken, zodat ook de vastloper van vlak vóór de update meekomt. */
    static final long EERSTE_KEER_MS = 3L * 24 * 60 * 60_000L;
    static final int MAX = 16;
    /** Hooguit zoveel van de trace van een ANR lezen (de hoofddraad staat vooraan). */
    static final int MAX_TRACE = 512 * 1024;
    /** Hooguit zo vaak een regel over wat op de achtergrond opgeruimd werd; ertussen telt Tools op. */
    static final long SAMEN_MS = 6L * 60 * 60_000L;
    private static final String SLEUTEL = "afsluitingTot", WACHT = "afsluitingWacht", REGEL = "afsluitingRegel";

    // De nummers van ApplicationExitInfo (vast in Android; hier als getal, zodat de test ze zonder toestel kent)
    static final int EXIT_SELF = 1, SIGNALED = 2, LOW_MEMORY = 3, CRASH = 4, CRASH_NATIVE = 5, ANR = 6,
            INITIALIZATION_FAILURE = 7, PERMISSION_CHANGE = 8, EXCESSIVE_RESOURCE_USAGE = 9, USER_REQUESTED = 10,
            USER_STOPPED = 11, DEPENDENCY_DIED = 12, OTHER = 13, FREEZER = 14, PACKAGE_STATE_CHANGE = 15, PACKAGE_UPDATED = 16;

    /** Waarom, in vaste woorden. */
    static String reden(int r) {
        switch (r) {
            case EXIT_SELF: return "zelf gestopt";
            case SIGNALED: return "gestopt door Android (signaal)";
            case LOW_MEMORY: return "weinig geheugen";
            case CRASH: return "vastgelopen in Java";
            case CRASH_NATIVE: return "vastgelopen buiten Java";
            case ANR: return "reageerde niet (vastgelopen)";
            case INITIALIZATION_FAILURE: return "starten mislukt";
            case PERMISSION_CHANGE: return "toestemming veranderd";
            case EXCESSIVE_RESOURCE_USAGE: return "te veel gebruik (accu of processor)";
            case USER_REQUESTED: return "door jou gestopt (weggeveegd of geforceerd)";
            case USER_STOPPED: return "door jou gestopt";
            case DEPENDENCY_DIED: return "onderdeel waarvan de app afhing stopte";
            case OTHER: return "andere reden van Android";
            case FREEZER: return "bevroren door Android";
            case PACKAGE_STATE_CHANGE: return "app uitgezet of gewijzigd";
            case PACKAGE_UPDATED: return "bijgewerkt";
            default: return "onbekende reden";
        }
    }

    /** Hoe zichtbaar de app was (ActivityManager.RunningAppProcessInfo.IMPORTANCE_*). */
    static String belang(int i) {
        if (i <= 100) return "in beeld";
        if (i <= 125) return "voorgronddienst of gekoppelde dienst"; // ook met alleen de meldingenlezer of toegankelijkheid aan
        if (i <= 200) return "zichtbaar";
        if (i <= 230) return "merkbaar (bijv. afspelen)";
        if (i <= 325) return "dienst op de achtergrond";
        return "achtergrond";
    }

    /**
     * Telt dit als vastloper (soort CRASH)? Een vastloper in Java heeft al zijn eigen CRASH-regel. Niet meer reageren telt
     * alleen als Rene er iets van kon merken: in beeld of met iets wat liep (zonder stand: naar het belang van Android).
     */
    static boolean vastloper(int reden, int belang, Stand s) {
        return reden == CRASH_NATIVE || reden == INITIALIZATION_FAILURE || (reden == ANR && (s == null ? belang <= 230 : belang <= 100 || !s.stil()));
    }

    /**
     * Hoort het bij de samenvatting van wat Android op de achtergrond opruimde? Met de stand die Tools zelf meegaf: uit
     * beeld, zonder iets uit {@link #LOOPT}. Het belang van Android zegt dat niet: door de meldingenlezer telt
     * Tools ook uit beeld als "voorgronddienst". telefoon = {@link #doorTelefoon}. Zonder stand (nog niet meegegeven) beslist dat belang wel.
     */
    static boolean opgeruimd(int reden, int belang, Stand s, boolean telefoon) {
        boolean stil = s == null ? belang > 230 : belang > 100 && s.stil();
        return stil && (telefoon || reden == SIGNALED || reden == LOW_MEMORY || reden == FREEZER || reden == OTHER || reden == EXCESSIVE_RESOURCE_USAGE);
    }

    // ---------- de stand die Tools aan Android meegeeft ----------

    /**
     * Wat er kan lopen: letter in de stand, de klasse die het meldt ({@link #loopt}) en het woord in het logboek. Een nieuwe
     * voorgronddienst hoort hier ook in (AfsluitingTest bewaakt dat): anders lijkt afgebroken werk op gewoon opruimen.
     */
    static final String[][] LOOPT = {
            {"w", "DoorwerkDienst", "werk"}, {"p", "podcast", "podcast"}, {"r", "radio", "radio"}, {"s", "SleepService", "slaappraat"},
            {"g", "CallRecorderService", "opname"}, {"t", "TracksService", "route"}, {"v", "VpnSvc", "vpn"}, {"h", "WaBackupService", "whatsapp-backup"},
            {"b", "AllBackupJob", "backup"}, {"u", "TranscribeService", "uitschrijven"}, {"m", "ModelDownloadService", "model downloaden"},
            {"d", "PodcastDownloadJob", "podcasts ophalen"}, {"l", "ReadAloudService", "voorlezen"}, {"c", "CastService", "casten"},
            {"a", "RedialService", "opnieuw bellen"}, {"k", "MockLocSvc", "locatie kiezen"},
            {"e", "WaBackupJob", "whatsapp-backup (taak)"}, {"f", "FacturenJob", "facturen"}};

    /** Wat Tools deed, in een vaste vorm (geen gegevens): "2;b, u of n;sinds;letters uit LOOPT". */
    static final class Stand {
        /** b = in beeld, u = uit beeld, n = niet in beeld geweest sinds het starten (een wekker, taak of melding startte Tools). */
        final char waar;
        final long sinds;
        final String loopt;
        Stand(char waar, long sinds, String loopt) { this.waar = waar; this.sinds = sinds; this.loopt = loopt; }
        private static final Pattern VORM = Pattern.compile("2;([bun]);(\\d{1,15});([a-z]{0,26})");

        String tekst() { return "2;" + waar + ";" + Math.max(0, sinds) + ";" + loopt; }

        /** null = niets (bruikbaars) meegegeven. */
        static Stand lees(byte[] b) {
            if (b == null || b.length > 128) return null;
            Matcher m = VORM.matcher(new String(b, StandardCharsets.US_ASCII));
            return m.matches() ? new Stand(m.group(1).charAt(0), Long.parseLong(m.group(2)), m.group(3)) : null;
        }

        /** Was Tools uit beeld zonder iets wat afgebroken kon worden? Een VPN loopt altijd door en telt apart in de samenvatting. */
        boolean stil() { return waar != 'b' && loopt.replace("v", "").isEmpty(); }
        boolean vpn() { return loopt.indexOf('v') >= 0; }

        /** Voor de regel in het logboek: hoe lang uit beeld, en wat er liep. */
        String woorden(long gestopt) {
            String d = duur(gestopt - sinds);
            StringBuilder s = new StringBuilder(waar == 'b' ? "Tools in beeld" : waar == 'u' ? d + " uit beeld" : d + " na starten op de achtergrond");
            String sep = ", bezig: ";
            for (String[] l : LOOPT) if (loopt.contains(l[0])) { s.append(sep).append(l[2]); sep = ", "; }
            return s.toString();
        }
    }

    static String duur(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s < 120 ? s + " s" : s < 7200 ? s / 60 + " min" : s / 3600 + " uur";
    }

    private static final Object SLOT = new Object();
    private static Context app; // onder SLOT, net als wat hieronder staat; null = nog niet begonnen of een ander proces
    private static char waar = 'n';
    private static final java.util.TreeSet<String> NU = new java.util.TreeSet<>();
    private static long sinds;
    private static String gegeven = "";
    /** Eigen draad: moet snel gaan (de telefoon stopt Tools soms seconden nadat het uit beeld ging), dus niet achter App.plannen. */
    private static final java.util.concurrent.ExecutorService GEEF = java.util.concurrent.Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(App.veilig(r), "stand"); t.setDaemon(true); return t; });

    /** Bij het starten van het hoofdproces: nog niet in beeld. */
    static void begin(Context c) {
        synchronized (SLOT) { app = c.getApplicationContext(); sinds = System.currentTimeMillis(); geef(); }
    }
    static void inBeeld(boolean aan) {
        synchronized (SLOT) { waar = aan ? 'b' : 'u'; sinds = System.currentTimeMillis(); }
        loopt("DoorwerkDienst", nl.rene.kern.Doorwerken.bezig() > 0); // ook werk waarvoor Android de dienst weigerde
    }
    /** Een dienst op de voorgrond begint of stopt. */
    static void loopt(android.app.Service s, boolean aan) { loopt(s.getClass().getSimpleName(), aan); }
    /** Iets uit {@link #LOOPT} begint of stopt. */
    static void loopt(String wat, boolean aan) {
        for (String[] l : LOOPT) if (l[1].equals(wat)) {
            synchronized (SLOT) { if (aan) NU.add(l[0]); else NU.remove(l[0]); geef(); }
            return;
        }
    }

    /** De stand van de speler van podcasts of radio: speelt hij, of gaat hij vanzelf verder (verbinden, onderbroken door een gesprek)? */
    static boolean speelt(String status) { return "playing".equals(status) || "connecting".equals(status) || "interrupted".equals(status); }

    /** Onder SLOT: op volgorde naar de eigen draad, zodat een oudere stand nooit na een nieuwere komt. */
    private static void geef() {
        if (Build.VERSION.SDK_INT < 30 || app == null) return;
        final Context c = app;
        StringBuilder l = new StringBuilder();
        for (String x : NU) l.append(x);
        final String t = new Stand(waar, sinds, l.toString()).tekst();
        if (t.equals(gegeven)) return;
        gegeven = t;
        GEEF.execute(() -> {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            for (int poging = 0; poging < 3; poging++) { // Android mag een aanroep weigeren als er te veel achter elkaar komen
                try { am.setProcessStateSummary(t.getBytes(StandardCharsets.US_ASCII)); return; }
                catch (RuntimeException e) { try { Thread.sleep(2000); } catch (InterruptedException i) { return; } }
                synchronized (SLOT) { if (!t.equals(gegeven)) return; } // er staat al een nieuwere klaar
            }
            synchronized (SLOT) { if (t.equals(gegeven)) gegeven = ""; } // niet gelukt: bij de volgende melding opnieuw
        });
    }

    /** Niet in het logboek: gewone eigen stops en bijwerken. */
    static boolean overslaan(int reden) {
        return reden == EXIT_SELF || reden == PACKAGE_UPDATED;
    }

    private static final Pattern FRAME = Pattern.compile("^\\s*at ([\\w$.<>]{1,200})\\(([\\w$]{1,80}\\.java|Native Method|Unknown Source)(?::(\\d{1,6}))?\\)");
    private static final Pattern KOP = Pattern.compile("^\"main\" .*?\\b(Runnable|Native|Blocked|Waiting|TimedWaiting|Sleeping|Suspended|Monitor|WaitingForGcToComplete)\\b");

    /**
     * De hoofddraad uit de trace van een ANR: in welke stand hij stond, de bovenste plekken en de eerste plekken in de
     * eigen code (zo staat er wat vastzat). Alleen namen van klassen en methoden en regelnummers.
     */
    static String hoofddraad(String trace) {
        if (trace == null) return "";
        String[] regels = trace.split("\n");
        int i = 0;
        String stand = "";
        for (; i < regels.length; i++) {
            Matcher k = KOP.matcher(regels[i]);
            if (regels[i].startsWith("\"main\" ")) { if (k.find()) stand = k.group(1); i++; break; }
        }
        if (i >= regels.length) return "";
        List<String> boven = new ArrayList<>(), eigen = new ArrayList<>();
        for (; i < regels.length; i++) {
            String r = regels[i];
            if (r.trim().isEmpty() || r.startsWith("\"")) break;
            Matcher f = FRAME.matcher(r);
            if (!f.find()) continue;
            String plek = "  at " + f.group(1) + "(" + f.group(2) + (f.group(3) != null ? ":" + f.group(3) : "") + ")";
            if (boven.size() < 3) boven.add(plek);
            if ((f.group(1).startsWith("nl.rene.tools.") || f.group(1).startsWith("nl.rene.kern.")) && eigen.size() < 3 && !boven.contains(plek)) eigen.add(plek);
        }
        StringBuilder b = new StringBuilder("hoofddraad" + (stand.isEmpty() ? "" : " (" + stand + ")") + ":");
        for (String s : eigen) b.append('\n').append(s); // eerst de eigen code: daarop groepeert het nalopen
        if (!boven.isEmpty()) b.append("\nbovenaan:");
        for (String s : boven) b.append('\n').append(s);
        return boven.isEmpty() && eigen.isEmpty() ? "" : b.toString();
    }

    /** Het deel achter de dubbele punt van de procesnaam (":herstart"), anders leeg: de naam van de app zelf niet. */
    static String proces(String naam, String pakket) {
        if (naam == null || pakket == null || !naam.startsWith(pakket)) return "";
        String rest = naam.substring(pakket.length());
        return rest.matches(":[\\w.]{1,40}") ? " proces " + rest : "";
    }

    private static final Pattern FABRIKANT = Pattern.compile("(?<![\\w.-])(o-(?:kill|stop))\\((\\d{1,4})\\)");
    private static final Pattern ONDERREDEN = Pattern.compile("\\bsubreason=\\d{1,4} \\(([A-Z][A-Z _]{1,60})\\)");

    /**
     * Wat Android zelf bij het stoppen schreef, zoals "too many cached" of "remove task": de onderreden (die staat alleen in
     * toString) en anders de omschrijving. Alleen losse woorden van letters: wat een pakketnaam, pad, nummer of kenmerk kan
     * zijn (een punt, cijfer, dubbele punt of ander teken erin) valt weg. "" = niets bruikbaars. Eén vaste vorm mag een
     * nummer hebben: "o-kill(40)" of "o-stop(40)", waarmee de telefoon (OPPO, ColorOS) zegt dat hij de app zelf opruimde.
     */
    static String toelichting(String alles, String omschrijving) {
        Matcher k = FABRIKANT.matcher(kort(omschrijving));
        if (k.find()) return " [" + k.group(1) + " " + k.group(2) + "]";
        Matcher m = ONDERREDEN.matcher(alles == null ? "" : alles);
        String s = m.find() ? woorden(m.group(1)) : "";
        if (s.isEmpty() || s.equals("unknown")) s = woorden(omschrijving);
        return s.isEmpty() ? "" : " [" + s + "]";
    }
    private static String kort(String s) { return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s; }

    /** Ruimde de telefoon (de fabrikant) de app zelf op? Android geeft daarvoor wisselende redenen, ook "door jou gestopt". */
    static boolean doorTelefoon(String omschrijving) { return FABRIKANT.matcher(kort(omschrijving)).find(); }

    /** Waarom, in vaste woorden, met wat Android erbij schreef. */
    static String waarom(int reden, String alles, String omschrijving) {
        return (doorTelefoon(omschrijving) ? "opgeruimd door de telefoon" : reden(reden)) + toelichting(alles, omschrijving);
    }
    private static String woorden(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (String w : kort(s).trim().split("[\\s_\\[\\]]+")) {
            if (!w.matches("[A-Za-z]{2,20}")) continue;
            if (b.length() + w.length() > 60) break;
            if (b.length() > 0) b.append(' ');
            b.append(w.toLowerCase(Locale.US));
        }
        return b.toString();
    }

    static String tijd(long t) { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(t)); }

    /** Bij het starten van de app (alleen het hoofdproces): wat er sinds de vorige keer bij kwam in het logboek. */
    static void meld(Context c) {
        if (Build.VERSION.SDK_INT < 30) return;
        SharedPreferences p = Statistiek.prefs(c); // toestand van deze installatie, gaat niet mee in backups
        long tot = p.getLong(SLEUTEL, 0);
        long nu = System.currentTimeMillis();
        if (tot <= 0) tot = nu - EERSTE_KEER_MS;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        List<ApplicationExitInfo> lijst = am.getHistoricalProcessExitReasons(c.getPackageName(), 0, MAX);
        long nieuwste = tot;
        JSONObject wacht = null;
        // nieuwste eerst; in het logboek de oudste eerst
        for (int i = lijst.size() - 1; i >= 0; i--) {
            ApplicationExitInfo e = lijst.get(i);
            long t = e.getTimestamp();
            if (t <= tot) continue;
            nieuwste = Math.max(nieuwste, t);
            int r = e.getReason(), b = e.getImportance();
            if (overslaan(r)) continue;
            Stand stand = Stand.lees(e.getProcessStateSummary());
            String waarom = waarom(r, e.toString(), e.getDescription());
            if (opgeruimd(r, b, stand, doorTelefoon(e.getDescription()))) {
                if (wacht == null) wacht = wachtend(p);
                erbij(wacht, waarom, t, stand);
                continue;
            }
            StringBuilder s = new StringBuilder("vorige keer gestopt: ").append(waarom).append(", ").append(belang(b))
                    .append(proces(e.getProcessName(), c.getPackageName()));
            if (stand != null) s.append(", ").append(stand.woorden(t));
            s.append(", om ").append(tijd(t));
            long mb = e.getPss() / 1024;
            if (mb > 0) s.append(", geheugen ").append(mb).append(" MB");
            if (r == ANR) {
                String d = "";
                try (InputStream in = e.getTraceInputStream()) { if (in != null) d = hoofddraad(lees(in)); }
                catch (Throwable ignored) { }
                if (!d.isEmpty()) s.append('\n').append(d);
            }
            if (r == CRASH) s.append(" (de fout zelf staat bij CRASH)");
            App.log(c, vastloper(r, b, stand) ? "CRASH" : "AFSLUITING", s.toString());
        }
        SharedPreferences.Editor ed = p.edit().putLong(SLEUTEL, Math.max(nieuwste, tot));
        if (wacht == null) wacht = wachtend(p);
        if (wacht.optInt("n") > 0 && tijdVoorRegel(p.getLong(REGEL, 0), nu)) {
            App.log(c, "AFSLUITING", samenvatting(wacht, Care.beperking(c)));
            ed.remove(WACHT).putLong(REGEL, nu);
        } else if (wacht.optInt("n") > 0) ed.putString(WACHT, wacht.toString());
        ed.apply();
    }

    // ---------- samen in één regel ----------

    private static JSONObject wachtend(SharedPreferences p) {
        try { return new JSONObject(p.getString(WACHT, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Is het tijd voor een regel? Ook als de klok teruggezet is. */
    static boolean tijdVoorRegel(long vorige, long nu) { return nu < vorige || nu - vorige >= SAMEN_MS; }

    /** Eén keer opgeruimd erbij tellen (stand null = onbekend). */
    static void erbij(JSONObject w, String waarom, long t, Stand stand) {
        try {
            w.put("n", w.optInt("n") + 1);
            if (!w.has("eerste")) w.put("eerste", t);
            w.put("laatste", t);
            JSONObject r = w.optJSONObject("redenen");
            if (r == null) w.put("redenen", r = new JSONObject());
            r.put(waarom, r.optInt(waarom) + 1);
            long na = stand == null ? 0 : t - stand.sinds;
            String vak = stand == null ? "onbekend" : stand.waar == 'n' ? "achtergrond" : na < 60_000L ? "kort" : na < 10 * 60_000L ? "midden" : "lang";
            w.put(vak, w.optInt(vak) + 1);
            if (stand != null && stand.vpn()) w.put("vpn", w.optInt("vpn") + 1);
        } catch (org.json.JSONException ignored) { }
    }

    private static final String[][] VAKKEN = {{"kort", "binnen een minuut uit beeld"}, {"midden", "binnen tien minuten uit beeld"}, {"lang", "langer uit beeld"},
            {"achtergrond", "op de achtergrond gestart"}, {"onbekend", "niet bekend"}};
    /** Zoveel verschillende redenen in de regel; de rest samen (de regel past dan in Logboek.MAX_REGEL). */
    static final int MAX_REDENEN = 3;

    /** De regel: hoe vaak, wanneer, wat Tools toen deed, of Android Tools beperkt, en als laatste de redenen (de vaakste eerst). */
    static String samenvatting(JSONObject w, String beperking) {
        StringBuilder s = new StringBuilder("op de achtergrond opgeruimd, geen werk gemeld: ").append(w.optInt("n")).append("×")
                .append(", ").append(tijd(w.optLong("eerste"))).append(" tot ").append(tijd(w.optLong("laatste")));
        String sep = "; ";
        for (String[] v : VAKKEN) if (w.optInt(v[0]) > 0) { s.append(sep).append(v[1]).append(' ').append(w.optInt(v[0])); sep = ", "; }
        if (w.optInt("vpn") > 0) s.append("; met vpn ").append(w.optInt("vpn"));
        s.append("; beperking volgens Android: ").append(beperking);
        final JSONObject r = w.optJSONObject("redenen") == null ? new JSONObject() : w.optJSONObject("redenen");
        List<String> namen = new ArrayList<>();
        for (java.util.Iterator<String> i = r.keys(); i.hasNext(); ) namen.add(i.next());
        java.util.Collections.sort(namen, (x, y) -> r.optInt(x) != r.optInt(y) ? r.optInt(y) - r.optInt(x) : x.compareTo(y));
        sep = "; reden: ";
        int rest = 0;
        for (int i = 0; i < namen.size(); i++) {
            if (i >= MAX_REDENEN) { rest += r.optInt(namen.get(i)); continue; }
            s.append(sep).append(namen.get(i)).append(' ').append(r.optInt(namen.get(i)));
            sep = ", ";
        }
        if (rest > 0) s.append(", overig ").append(rest);
        return s.toString();
    }

    private static String lees(InputStream in) throws java.io.IOException {
        byte[] buf = new byte[MAX_TRACE];
        int n = 0, r;
        while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
        return new String(buf, 0, n, StandardCharsets.UTF_8);
    }
}
