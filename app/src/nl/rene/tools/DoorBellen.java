package nl.rene.tools;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Doorspelen als er gebeld wordt, tijdens een gesprek en naast andere apps (wens van Rene, 30-11-2026 en 23-12-2026). Elke
 * keuze (Keuze) staat los aan of uit, geldt voor podcasts en radio samen en blijft bewaard: altijd in te stellen, of er nu
 * iets speelt, gebeld wordt of niet. De speler wordt nooit opnieuw gestart (geen hapering): hij heeft een soort gebruik
 * (GEBRUIK) dat Android bij een oproep niet op stil zet. De stand komt van het geluid van Android (AudioManager.getMode) en,
 * voor apps die bellen via Android, van TelecomManager.isInCall. Er wordt niets over de oproep bewaard of gelogd.
 */
final class DoorBellen {

    /**
     * Het soort gebruik van de speler. Android 12+ zet spelers met USAGE_MEDIA en USAGE_GAME op stil zodra het belt (en laat
     * ze wegzakken als een andere app het geluid overneemt); een speler zonder opgegeven gebruik niet. Voor de rest is het
     * gelijk aan media: hetzelfde volume (STREAM_MUSIC) en dezelfde uitgang. Vast, ook als alles uit staat: zo werkt een
     * schakelaar die Rene midden in een oproep aanzet meteen, zonder de speler opnieuw te starten.
     */
    static final int GEBRUIK = AudioAttributes.USAGE_UNKNOWN;

    static final int NORMAAL = 0, OVERGAAN = 1, GESPREK = 2;
    /** Uitkomst van een stap: zo laten, pauzeren (straks verder), nu verder, zelf verder na het gesprek, geen oproep, voorbij, opgegeven. */
    static final int DOOR = 0, PAUZEER = 1, VERDER = 2, HERVAT = 3, GEEN_BEL = 4, KLAAR = 5, OP = 6;
    /** Uitkomst van verlies(): gewoon (doen wat de speler altijd doet), doorspelen, of pauzeren en straks verder. */
    static final int NEE = 0, SPEEL_DOOR = 1, PAUZE = 2;
    /** Het geluid kwijt zonder teken van een oproep: zo lang nog afwachten, daarna is het een andere app. */
    static final long WACHT_MS = 2500;
    /** Een stand moet zo lang normaal zijn voordat het overgaan of het gesprek voorbij telt (geen geflikker). */
    static final long RUST_MS = 1000;
    /** Gepauzeerd voor een gesprek: na zo lang niet meer volgen. */
    static final long MAX_GESPREK_MS = 6 * 3600_000L;
    static final long TIK_MS = 400, RUSTIG_MS = 1000;
    /** Na een gesprek (geluid helemaal kwijt geweest): zo vaak, eens per seconde, het geluid opnieuw vragen. */
    static final int POGINGEN = 30;
    /** Zo vaak kijken of een andere app na het gesprek blijft spelen; daarna blijft de speler gewoon gepauzeerd. */
    static final int POGINGEN_ANDER = 5;
    /** "Nu toch afspelen" geldt zo lang (de opdracht komt meteen). */
    private static final long TOCH_MS = 10_000;
    /** Hoe hard tijdens overgaan of een gesprek, in procenten van het gewone volume (als Zelfde volume uit staat). */
    static final int[] PROCENT = {100, 70, 50, 30, 20, 10};

    /** Wat Rene koos. Zuiver; bewaard als JSON in de instellingen van de speler. */
    static final class Keuze {
        static final String KEY = "bellen";
        /** Doorspelen: terwijl het overgaat, tijdens een gesprek, bij korte geluiden van andere apps, naast een andere app. */
        boolean over, gesprek, meld, apps;
        /** Afspelen mag ook beginnen terwijl er gebeld wordt. */
        boolean start;
        /** Steeds hetzelfde volume; uit = pctOver en pctGesprek. */
        boolean gelijk = true;
        int pctOver = 30, pctGesprek = 30;

        boolean mag(int stand) { return stand == OVERGAAN ? over : stand == GESPREK ? gesprek : true; }

        float factor(int stand) { return gelijk || stand == NORMAAL ? 1f : (stand == OVERGAAN ? pctOver : pctGesprek) / 100f; }

        static int pct(int v, int anders) { for (int p : PROCENT) if (p == v) return v; return anders; }

        /** Alleen bekende velden; wat ontbreekt blijft zoals het was. */
        Keuze met(JSONObject o) {
            Keuze k = new Keuze();
            k.over = o.optBoolean("over", over); k.gesprek = o.optBoolean("gesprek", gesprek);
            k.start = o.optBoolean("start", start); k.meld = o.optBoolean("meld", meld);
            k.apps = o.optBoolean("apps", apps); k.gelijk = o.optBoolean("gelijk", gelijk);
            k.pctOver = pct(o.optInt("pctOver", pctOver), pctOver); k.pctGesprek = pct(o.optInt("pctGesprek", pctGesprek), pctGesprek);
            return k;
        }

        static Keuze lees(String json) {
            try { return new Keuze().met(new JSONObject(json)); } catch (Exception e) { return new Keuze(); }
        }

        JSONObject json() {
            try {
                return new JSONObject().put("over", over).put("gesprek", gesprek).put("start", start).put("meld", meld).put("apps", apps)
                        .put("gelijk", gelijk).put("pctOver", pctOver).put("pctGesprek", pctGesprek);
            } catch (Exception e) { return new JSONObject(); }
        }
    }

    static Keuze keuze(Context c) { String s = Player.prefs(c).getString(Keuze.KEY, null); return s == null ? new Keuze() : Keuze.lees(s); }

    /** De keuzes met de vaste percentages erbij, voor de interface. */
    static String staat(Context c) {
        try { JSONArray p = new JSONArray(); for (int x : PROCENT) p.put(x); return keuze(c).json().put("procent", p).toString(); }
        catch (Exception e) { return "{}"; }
    }

    /** Een of meer keuzes veranderen; geldt meteen, ook midden in een oproep. */
    static void zet(Context c, JSONObject o) {
        Player.prefs(c).edit().putString(Keuze.KEY, keuze(c).met(o).json().toString()).apply();
        new Handler(Looper.getMainLooper()).post(() -> {
            PodcastService p = PodcastService.inst;
            if (p != null) p.belGewijzigd();
            RadioService r = RadioService.inst;
            if (r != null) r.belGewijzigd();
        });
    }

    /** Wat de speler doet; de speler voert het uit op zijn eigen draad. */
    interface Doel {
        boolean speelt();                 // speelt of laadt
        boolean wacht();                  // gepauzeerd door ander geluid (gaat straks verder)
        void pauzeer();                   // pauzeren en straks verder
        void verder();                    // verder spelen tijdens de oproep
        boolean hervat();                 // gesprek voorbij en het geluid kwam niet vanzelf terug: zelf verder; false = (nog) niet gelukt
        void geenBel(boolean permanent);  // geen oproep: doen wat de speler altijd doet bij dit verlies
        boolean vraag();                  // het geluid vragen aan Android
        void volume();                    // het volume opnieuw zetten (factor veranderde)
        void houdSpelend();               // stil gezet zonder dat de speler het weet (door de telefoon zelf): weer starten
        void knoppen();                   // een oproep kan begonnen zijn: horen de volumeknoppen nu bij het gesprek (FijnVolume)?
    }

    /** Zuiver: de stand van het geluid van Android. Onbekende standen tellen als normaal. */
    static int stand(int mode) {
        if (mode == AudioManager.MODE_RINGTONE) return OVERGAAN;
        // IN_CALL, IN_COMMUNICATION (WhatsApp e.d.), CALL_SCREENING (API 30), CALL_REDIRECT en COMMUNICATION_REDIRECT (API 33)
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == 4 || mode == 5 || mode == 6) return GESPREK;
        return NORMAAL;
    }

    /** Zuiver: volgt één onderbreking, van het verlies van het geluid tot de oproep of het andere geluid voorbij is. */
    static final class Volg {
        /** Helemaal kwijt (of nooit gehad): Android geeft het geluid niet vanzelf terug. */
        boolean permanent;
        /** Zelf afspelen gekozen tijdens deze oproep: mag dan door, wat er ook aan staat. */
        boolean zelf;
        boolean belGezien, gepauzeerd;
        /** Gepauzeerd door iets van buiten (oortje, telefoon) terwijl er nog geen oproep te zien was: even kijken of die komt. */
        boolean buiten;
        /** Speelt door naast een andere app die het geluid overnam. */
        boolean naast;
        /** Tijdens een oproep de laatste stand daarvan (ook bij even geflikker), anders normaal. */
        int laatst = NORMAAL;
        long sinds, normaalSinds = -1;

        Volg(boolean permanent, long nu) { this.permanent = permanent; this.sinds = nu; }

        int stap(int stand, long nu, Keuze k) {
            if (stand != NORMAAL) {
                belGezien = true; normaalSinds = -1; laatst = stand;
                if (zelf || k.mag(stand)) {
                    if (!gepauzeerd) return DOOR;
                    gepauzeerd = false;
                    return VERDER;
                }
                if (!gepauzeerd) { gepauzeerd = true; sinds = nu; return PAUZEER; }
                return nu - sinds > MAX_GESPREK_MS ? OP : DOOR;
            }
            if (normaalSinds < 0) normaalSinds = nu;
            if (belGezien) {
                if (nu - normaalSinds < RUST_MS) return DOOR;
                laatst = NORMAAL; zelf = false;
                if (naast && k.apps) { // na de oproep weer gewoon naast die andere app
                    belGezien = false;
                    if (!gepauzeerd) return DOOR;
                    gepauzeerd = false;
                    return VERDER;
                }
                // Even kwijt: Android geeft het geluid na de oproep vanzelf terug. Helemaal kwijt: zelf weer vragen
                return gepauzeerd && permanent ? HERVAT : KLAAR;
            }
            // Geen oproep: een andere app
            if (!naast && nu - sinds < WACHT_MS && (k.over || k.gesprek)) return DOOR; // misschien komt er nog een oproep in beeld
            if (permanent ? k.apps : k.meld) { naast = permanent; return DOOR; }
            return GEEN_BEL;
        }
    }

    private final Context c;
    private final AudioManager am;
    private final Handler h;
    private final Doel doel;
    private Volg volg;
    /** De oproep is voorbij, het geluid is nog niet terug: speelt door en vraagt het elke seconde. */
    private boolean terugvragen;
    private int pogingen;
    private long tochTot;
    private float factor = 1f;
    /** Gepauzeerd voor eigen geluid van Tools, terwijl hij naast een andere app speelde. */
    private boolean eigenPauze;
    /** Android gaf het geluid terwijl deze stand (AudioManager.getMode) er al was, bijvoorbeeld omdat een app hem liet hangen:
     *  telt niet als oproep tot hij verandert. */
    private int negeer = AudioManager.MODE_NORMAL;
    private final Runnable negeerKijk = this::negeerKijk;
    /** Wanneer afspelen niet mocht omdat er gebeld wordt (wandklok, 0 = niet): de interface vraagt dan of het toch moet. */
    volatile long geweigerd;
    private final Runnable tik = this::tik;

    DoorBellen(Context c, AudioManager am, Handler h, Doel doel) { this.c = c; this.am = am; this.h = h; this.doel = doel; }

    /** Hoe hard, ten opzichte van het gewone volume. */
    float factor() { return factor; }

    /** Rene kiest "Nu toch afspelen": deze keer mag het, ook als Afspelen tijdens bellen uit staat. */
    void toch() { tochTot = SystemClock.elapsedRealtime() + TOCH_MS; }

    /** Gestopt of zelf gepauzeerd: niets meer te volgen. De keuzes blijven staan. */
    void los() {
        volg = null; terugvragen = false; pogingen = 0; eigenPauze = false;
        h.removeCallbacks(tik);
        bijwerken();
        doel.knoppen();
    }

    /** Helemaal gestopt: ook de vraag of het toch moet is voorbij. */
    void stop() { los(); geweigerd = 0; tochTot = 0; }

    /** Android gaf het geluid terug: niets meer te volgen (verder spelen doet de speler zelf). */
    void terug() { los(); }

    /**
     * Mag het afspelen nu beginnen (of doorgaan)? Zo nodig vraagt dit het geluid aan Android. Tijdens een oproep geeft
     * Android het niet; staat Afspelen tijdens bellen aan, dan speelt het zonder.
     */
    boolean start() {
        if (volg != null && !volg.gepauzeerd) return true;
        long t = SystemClock.elapsedRealtime();
        boolean mag = keuze(c).start || t < tochTot;
        int s = nu();
        if (s == NORMAAL || !mag) {
            if (doel.vraag()) { negeer = ruw(); negeerKijk(); tochTot = 0; geweigerd = 0; los(); return true; }
            if (!mag) { if (s != NORMAAL) geweigerd = System.currentTimeMillis(); return false; } // alleen vragen als er echt gebeld wordt
        }
        tochTot = 0; geweigerd = 0;
        boolean perm = volg == null || volg.permanent;
        volg = new Volg(perm, t);
        volg.zelf = true;
        volg.belGezien = true; // geweigerd zonder zichtbare stand: ook dan is er een oproep
        volg.laatst = s;
        terugvragen = false; pogingen = 0;
        bijwerken();
        doel.knoppen();
        straks();
        return true;
    }

    /** Het geluid kwijt terwijl het speelt (niet bij "even zachter"). */
    int verlies(boolean permanent) {
        if (eigen()) return NEE;
        Keuze k = keuze(c);
        long t = SystemClock.elapsedRealtime();
        int s = nu();
        if (volg == null) {
            // Alles uit en nog geen oproep te zien: gewoon doen wat de speler altijd doet
            if (s == NORMAAL && !k.over && !k.gesprek && !(permanent ? k.apps : k.meld)) return NEE;
            volg = new Volg(permanent, t);
        } else if (permanent && !volg.permanent) { volg.permanent = true; if (!volg.belGezien) volg.sinds = t; }
        terugvragen = false; pogingen = 0;
        int r = volg.stap(s, t, k);
        if (r == GEEN_BEL) { los(); return NEE; }
        if (!volg.gepauzeerd) bijwerken(); // bij pauzeren pas daarna: anders klinkt hij vlak ervoor even hard
        doel.knoppen();
        straks();
        return volg.gepauzeerd ? PAUZE : SPEEL_DOOR;
    }

    /**
     * Het geluid helemaal kwijt terwijl de speler al gepauzeerd wacht (opgenomen: de bel-app vraagt het geluid opnieuw). Bij
     * een oproep blijft hij wachten en gaat hij daarna zelf verder; false = geen oproep, dus een andere app.
     */
    boolean blijftWachten() {
        if (!doel.wacht()) return false;
        if (volg == null) {
            if (nu() == NORMAAL) return false;
            volg = new Volg(true, SystemClock.elapsedRealtime());
            volg.gepauzeerd = true; volg.belGezien = true;
        } else if (!volg.gepauzeerd || !volg.belGezien && !volg.buiten) return false;
        volg.permanent = true;
        straks();
        return true;
    }

    /**
     * Een pauze van buiten die Rene niet zelf gaf (PauzeBron): een oortje, de auto of de telefoon zelf zet de speler bij een
     * oproep soms op pauze. Mag hij dan doorspelen, dan telt die pauze niet (SPEEL_DOOR). Is er nog geen oproep te zien, dan
     * pauzeren en even kijken of die komt (PAUZE): dan gaat hij meteen verder. NEE = gewoon pauzeren.
     */
    int buiten() {
        Keuze k = keuze(c);
        long t = SystemClock.elapsedRealtime();
        int s = nu();
        Volg v = volg;
        if (s == NORMAAL && (v == null || !v.belGezien || terugvragen)) { // geen oproep (of net voorbij)
            if (terugvragen || !doel.speelt() || !k.over && !k.gesprek) return NEE;
            if (v == null) volg = v = new Volg(true, t); // anders: het geluid was al kwijt, de oproep is alleen nog niet te zien
            v.permanent = true; v.sinds = t;
            v.gepauzeerd = true; v.buiten = true;
            straks();
            return PAUZE;
        }
        if (doel.wacht()) return v != null || blijftWachten() ? SPEEL_DOOR : NEE; // wacht al tot het gesprek voorbij is: dat blijft zo
        if (!doel.speelt()) return NEE;
        if (s == NORMAAL) return SPEEL_DOOR; // even tussen overgaan en gesprek
        if (v == null) volg = v = new Volg(false, t);
        if (v.stap(s, t, k) == PAUZEER) v.permanent = true; // Android nam het geluid (nog) niet af: straks zelf weer vragen
        if (!v.gepauzeerd) bijwerken();
        doel.knoppen();
        straks();
        return v.gepauzeerd ? PAUZE : SPEEL_DOOR;
    }

    /** Is er nu een oproep te zien, of volgt de speler er een? */
    boolean inOproep() { return nu() != NORMAAL || volg != null && volg.belGezien && !terugvragen; }

    /** "Even zachter" (een melding, navigatie) overslaan: gewoon even hard doorspelen. */
    boolean negeerZachter() { return !eigen() && (volg != null && !volg.gepauzeerd || keuze(c).meld); }

    /** De keuzes zijn veranderd: meteen toepassen, ook midden in een oproep. */
    void gewijzigd() {
        if (volg == null && doel.wacht() && nu() != NORMAAL) { // gepauzeerd door deze oproep: vanaf nu volgen
            volg = new Volg(false, SystemClock.elapsedRealtime());
            volg.gepauzeerd = true;
        }
        if (volg != null) { h.removeCallbacks(tik); tik(); }
    }

    private void straks() {
        h.removeCallbacks(tik);
        Volg v = volg;
        if (v != null && v.buiten) h.postDelayed(tik, TIK_MS);
        else if (v != null) h.postDelayed(tik, terugvragen || v.gepauzeerd || v.naast || SystemClock.elapsedRealtime() - v.sinds > 60_000 ? RUSTIG_MS : TIK_MS);
    }

    private void bijwerken() {
        Volg v = volg;
        float f = v == null || v.gepauzeerd ? 1f : keuze(c).factor(v.laatst);
        if (f == factor) return;
        factor = f;
        doel.volume();
    }

    private void tik() {
        Volg v = volg;
        if (v == null) return;
        int s = nu();
        doel.knoppen();
        if (s != NORMAAL) { eigenPauze = false; v.buiten = false; }
        if (v.buiten) { // gepauzeerd van buiten: komt er een oproep? Zo niet, dan is het een gewone pauze
            if (SystemClock.elapsedRealtime() - v.sinds < WACHT_MS) straks(); else { los(); doel.geenBel(true); }
            return;
        }
        if (v.naast && s == NORMAAL && (eigenPauze || eigen())) { // naast een andere app: voor eigen geluid van Tools pauzeren
            if (!eigenPauze) { eigenPauze = true; v.gepauzeerd = true; doel.pauzeer(); }
            else if (!eigen()) { eigenPauze = false; v.gepauzeerd = false; doel.verder(); }
            if (volg == v) straks();
            return;
        }
        if (terugvragen) {
            if (s != NORMAAL) terugvragen = false; // er wordt alweer gebeld
            else if (!doel.speelt() || doel.vraag()) { los(); return; }
            else if (++pogingen < POGINGEN) { straks(); return; }
            else if (keuze(c).apps) { terugvragen = false; v.belGezien = false; v.naast = true; straks(); return; }
            else { los(); doel.geenBel(true); return; }
        }
        int r = v.stap(s, SystemClock.elapsedRealtime(), keuze(c));
        if (r != PAUZEER) bijwerken();
        switch (r) {
            case PAUZEER: doel.pauzeer(); bijwerken(); break;
            case VERDER: doel.verder(); break;
            case HERVAT:
                if (doel.wacht() && am.isMusicActive()) { // intussen speelt een andere app: niet afpakken
                    if (keuze(c).apps) { v.naast = true; v.belGezien = false; v.gepauzeerd = false; doel.verder(); break; }
                    if (++pogingen >= POGINGEN_ANDER) { los(); doel.geenBel(true); return; }
                    break; // misschien maar een kort geluid
                }
                if (doel.hervat()) { los(); return; }
                if (++pogingen >= POGINGEN) { los(); doel.geenBel(true); return; }
                break; // het geluid is nog niet vrij: straks opnieuw
            case KLAAR:
                if (!v.permanent || !doel.speelt()) { los(); return; }
                terugvragen = true; pogingen = 0;
                if (doel.vraag()) { los(); return; }
                break;
            case GEEN_BEL:
                // Speelde hij naast een andere app en gaat dat uit: het geluid zelf nemen, alleen pauzeren als dat niet mag
                boolean onsGeluid = v.naast && doel.speelt() && doel.vraag();
                los();
                if (!onsGeluid) doel.geenBel(v.permanent);
                return;
            case OP: los(); doel.geenBel(true); return;
            default: break;
        }
        if (s != NORMAAL && volg == v && !v.gepauzeerd) doel.houdSpelend();
        if (volg == v) straks();
    }

    /** Eigen geluid van Tools (voorlezen, een opname afluisteren): daar gewoon voor pauzeren. */
    private static boolean eigen() {
        try { return MainActivity.Bridge.eigenGeluid(); } catch (Throwable t) { return false; }
    }

    private int nu() {
        int m = ruw(), s = stand(m);
        if (m != negeer) negeer = AudioManager.MODE_NORMAL;
        boolean viaAndroid = (s == NORMAAL || m == negeer) && inGesprekViaAndroid();
        if (s == NORMAAL) return viaAndroid ? OVERGAAN : NORMAAL; // een app die via Android belt, nog niet opgenomen
        return m == negeer && !viaAndroid ? NORMAAL : s;
    }

    private int ruw() { try { return am.getMode(); } catch (Throwable t) { return AudioManager.MODE_NORMAL; } }

    /** Zolang een stand niet meetelt: kijken wanneer hij voorbij is, zodat een volgende oproep wel telt. */
    private void negeerKijk() {
        h.removeCallbacks(negeerKijk);
        if (negeer == AudioManager.MODE_NORMAL) return;
        if (ruw() != negeer) negeer = AudioManager.MODE_NORMAL; else h.postDelayed(negeerKijk, RUSTIG_MS);
    }

    private boolean inGesprekViaAndroid() {
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            return tm != null && tm.isInCall();
        } catch (Throwable t) { return false; } // geen toestemming: alleen de stand van het geluid
    }
}
