package nl.rene.tools;

import nl.rene.kern.Statistiek;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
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
 * Stoppen op de achtergrond door Android komt vaak voor (zeker op toestellen die apps streng opruimen): samen één regel.
 */
final class Afsluiting {
    private Afsluiting() { }

    /** Eerste keer (nog niets bijgehouden): zo ver terugkijken, zodat ook de vastloper van vlak vóór de update meekomt. */
    static final long EERSTE_KEER_MS = 3L * 24 * 60 * 60_000L;
    static final int MAX = 16;
    /** Hooguit zoveel van de trace van een ANR lezen (de hoofddraad staat vooraan). */
    static final int MAX_TRACE = 512 * 1024;
    private static final String SLEUTEL = "afsluitingTot";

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
        if (i <= 125) return "voorgronddienst";
        if (i <= 200) return "zichtbaar";
        if (i <= 230) return "merkbaar (bijv. afspelen)";
        if (i <= 325) return "dienst op de achtergrond";
        return "achtergrond";
    }

    /** Telt dit als vastloper (soort CRASH)? Een vastloper in Java heeft al zijn eigen CRASH-regel. */
    static boolean vastloper(int reden, int belang) {
        return reden == CRASH_NATIVE || reden == INITIALIZATION_FAILURE || (reden == ANR && belang <= 230);
    }

    /** Hoort het bij de samenvatting van wat Android op de achtergrond opruimde? */
    static boolean opgeruimd(int reden, int belang) {
        return belang > 230 && (reden == SIGNALED || reden == LOW_MEMORY || reden == FREEZER || reden == OTHER || reden == EXCESSIVE_RESOURCE_USAGE);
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

    private static final Pattern ONDERREDEN = Pattern.compile("\\bsubreason=\\d{1,4} \\(([A-Z][A-Z _]{1,60})\\)");

    /**
     * Wat Android zelf bij het stoppen schreef, zoals "too many cached" of "remove task": de onderreden (die staat alleen in
     * toString) en anders de omschrijving. Alleen losse woorden van letters: wat een pakketnaam, pad, nummer of kenmerk kan
     * zijn (een punt, cijfer, dubbele punt of ander teken erin) valt weg. "" = niets bruikbaars.
     */
    static String toelichting(String alles, String omschrijving) {
        Matcher m = ONDERREDEN.matcher(alles == null ? "" : alles);
        String s = m.find() ? woorden(m.group(1)) : "";
        if (s.isEmpty() || s.equals("unknown")) s = woorden(omschrijving);
        return s.isEmpty() ? "" : " [" + s + "]";
    }
    private static String woorden(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (String w : (s.length() > 300 ? s.substring(0, 300) : s).trim().split("[\\s_\\[\\]]+")) {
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
        Map<String, Integer> opgeruimd = new TreeMap<>();
        int aantalOpgeruimd = 0;
        long eerste = 0, laatste = 0;
        // nieuwste eerst; in het logboek de oudste eerst
        for (int i = lijst.size() - 1; i >= 0; i--) {
            ApplicationExitInfo e = lijst.get(i);
            long t = e.getTimestamp();
            if (t <= tot) continue;
            nieuwste = Math.max(nieuwste, t);
            int r = e.getReason(), b = e.getImportance();
            if (overslaan(r)) continue;
            if (opgeruimd(r, b)) {
                String w = reden(r) + toelichting(e.toString(), e.getDescription());
                Integer al = opgeruimd.get(w);
                opgeruimd.put(w, al == null ? 1 : al + 1);
                aantalOpgeruimd++;
                if (eerste == 0) eerste = t;
                laatste = t;
                continue;
            }
            StringBuilder s = new StringBuilder("vorige keer gestopt: ").append(reden(r)).append(toelichting(e.toString(), e.getDescription())).append(", ").append(belang(b))
                    .append(proces(e.getProcessName(), c.getPackageName())).append(", om ").append(tijd(t));
            long mb = e.getPss() / 1024;
            if (mb > 0) s.append(", geheugen ").append(mb).append(" MB");
            if (r == ANR) {
                String d = "";
                try (InputStream in = e.getTraceInputStream()) { if (in != null) d = hoofddraad(lees(in)); }
                catch (Throwable ignored) { }
                if (!d.isEmpty()) s.append('\n').append(d);
            }
            if (r == CRASH) s.append(" (de fout zelf staat bij CRASH)");
            App.log(c, vastloper(r, b) ? "CRASH" : "AFSLUITING", s.toString());
        }
        if (aantalOpgeruimd > 0) {
            StringBuilder s = new StringBuilder("op de achtergrond gestopt door Android: ").append(aantalOpgeruimd).append("×");
            String sep = " (";
            for (Map.Entry<String, Integer> x : opgeruimd.entrySet()) { s.append(sep).append(x.getKey()).append(' ').append(x.getValue()); sep = ", "; }
            s.append("), tussen ").append(tijd(eerste)).append(" en ").append(tijd(laatste));
            App.log(c, "AFSLUITING", s.toString());
        }
        p.edit().putLong(SLEUTEL, Math.max(nieuwste, tot)).apply();
    }

    private static String lees(InputStream in) throws java.io.IOException {
        byte[] buf = new byte[MAX_TRACE];
        int n = 0, r;
        while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
        return new String(buf, 0, n, StandardCharsets.UTF_8);
    }
}
