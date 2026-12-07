package nl.rene.tools;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.SystemClock;

/**
 * Doorspelen als er gebeld wordt (wens van Rene, 30-11-2026). Met de hand aan te zetten in het menu ⋯ van de speler
 * (podcasts en radio), tot hij stopt of pauzeert. Terwijl de telefoon overgaat (gewone oproep, WhatsApp en andere apps)
 * speelt het geluid gewoon door, even hard. Wordt er opgenomen, dan pauzeert de speler zoals altijd en gaat na het gesprek
 * verder. Herkend aan de stand van het geluid van Android (AudioManager.getMode) en, voor apps die bellen via Android,
 * TelecomManager.isInCall. Er wordt niets over de oproep bewaard of gelogd.
 */
final class DoorBellen {

    static final int NORMAAL = 0, OVERGAAN = 1, GESPREK = 2;
    /** Uitkomst van een stap. */
    static final int DOOR = 0, PAUZEER = 1, HERVAT = 2, GEEN_BEL = 3, KLAAR = 4, HERSTART = 5;
    /** Uitkomst van verlies(): gewoon (niet aan), doorspelen, of al in gesprek (pauzeren en daarna verder). */
    static final int NEE = 0, SPEEL_DOOR = 1, PAUZE = 2;
    /** Het geluid kwijt zonder teken van een oproep: zo lang nog afwachten, daarna gewoon pauzeren (een andere app). */
    static final long WACHT_MS = 2500;
    /** Een stand moet zo lang normaal zijn voordat het overgaan of het gesprek voorbij telt (geen geflikker). */
    static final long RUST_MS = 1000;
    /** Overgaan duurt nooit zo lang: daarna niet meer volgen. Een gesprek wel: dan pas na MAX_GESPREK_MS. */
    static final long MAX_MS = 10 * 60_000L, MAX_GESPREK_MS = 6 * 3600_000L;
    static final long TIK_MS = 400;
    /** Na een gesprek (geluid helemaal kwijt geweest): zo vaak, eens per seconde, het geluid opnieuw vragen. */
    static final int HERVAT_POGINGEN = 30;

    /** Wat de speler doet; de speler voert het uit op zijn eigen draad. */
    interface Doel {
        void pauzeer();                   // opgenomen: pauzeren en straks verder (zoals bij een gesprek altijd)
        boolean hervat();                 // gesprek voorbij en het geluid kwam niet vanzelf terug: zelf verder; false = (nog) niet gelukt
        void geenBel(boolean permanent);  // toch geen oproep: doen wat de speler altijd doet bij dit verlies
        void klaar(boolean permanent);    // overgaan voorbij zonder gesprek: helemaal kwijt = het geluid weer vragen (even kwijt: Android geeft het terug)
        void herstart();                  // het gaat over: de speler opnieuw starten, anders zet Android hem op stil
    }

    /** Zuiver: de stand van het geluid van Android. Onbekende standen tellen als normaal. */
    static int stand(int mode) {
        if (mode == AudioManager.MODE_RINGTONE) return OVERGAAN;
        // IN_CALL, IN_COMMUNICATION (WhatsApp e.d.), CALL_SCREENING (API 30), CALL_REDIRECT en COMMUNICATION_REDIRECT (API 33)
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == 4 || mode == 5 || mode == 6) return GESPREK;
        return NORMAAL;
    }

    /**
     * Zuiver: volgt één onderbreking, van het verlies van het geluid tot het overgaan of gesprek voorbij is.
     * Android 12+ zet een speler die doorspeelt op stil zodra een oproep binnenkomt; een speler die daarna (opnieuw)
     * begint niet. Daarom eenmaal HERSTART zodra de oproep te zien is.
     */
    static final class Volg {
        boolean permanent;
        final long sinds;
        boolean belGezien, gepauzeerd, herstart;
        long normaalSinds = -1;

        Volg(boolean permanent, int stand, long nu) {
            this.permanent = permanent;
            this.sinds = nu;
            belGezien = stand != NORMAAL;
            gepauzeerd = stand == GESPREK;
        }

        int stap(int stand, long nu) {
            if (stand == NORMAAL) { if (normaalSinds < 0) normaalSinds = nu; }
            else normaalSinds = -1;
            boolean rustig = normaalSinds >= 0 && nu - normaalSinds >= RUST_MS;
            if (gepauzeerd) {
                // Even kwijt: Android geeft het geluid na het gesprek vanzelf terug (de speler gaat dan verder);
                // helemaal kwijt: zelf verder
                if (rustig) return permanent ? HERVAT : KLAAR;
                return nu - sinds > MAX_GESPREK_MS ? KLAAR : DOOR;
            }
            if (stand == GESPREK) { gepauzeerd = true; return PAUZEER; }
            if (stand == OVERGAAN) {
                belGezien = true;
                if (!herstart) { herstart = true; return HERSTART; }
                return nu - sinds > MAX_MS ? KLAAR : DOOR;
            }
            // Normaal: het overgaan is voorbij (niet opgenomen), of er was geen oproep
            if (belGezien) return rustig ? KLAAR : DOOR;
            return nu - sinds >= WACHT_MS ? GEEN_BEL : DOOR;
        }
    }

    private final Context c;
    private final AudioManager am;
    private final Handler h;
    private final Doel doel;
    private volatile boolean aan;
    private Volg volg;
    private int pogingen;
    private final Runnable tik = this::tik;

    DoorBellen(Context c, AudioManager am, Handler h, Doel doel) { this.c = c; this.am = am; this.h = h; this.doel = doel; }

    boolean aan() { return aan; }

    /** Volgt nu een oproep (dan vraagt de speler het geluid niet opnieuw: dat zou de oproep storen of mislukken). */
    boolean volgt() { return volg != null; }

    void zet(boolean aan) { if (aan) this.aan = true; else uit(); }

    /**
     * Uit (gestopt, gepauzeerd, of door Rene uitgezet). Geeft wat er gevolgd werd (of null), zodat de speler alsnog
     * kan doen wat hij bij dat verlies altijd doet.
     */
    Volg uit() {
        Volg v = volg;
        aan = false;
        volg = null;
        h.removeCallbacks(tik);
        return v;
    }

    /** Het geluid kwijt terwijl het speelt (niet bij "even zachter"). */
    int verlies(boolean permanent) {
        if (!aan) return NEE;
        int s = nu();
        if (volg == null) { volg = new Volg(permanent, s, SystemClock.elapsedRealtime()); pogingen = 0; }
        else volg.permanent |= permanent; // eerst even, daarna helemaal kwijt: dan komt het geluid niet vanzelf terug
        h.removeCallbacks(tik);
        h.postDelayed(tik, TIK_MS);
        return volg.gepauzeerd ? PAUZE : SPEEL_DOOR;
    }

    /** Android gaf het geluid terug: niets meer te volgen (verder spelen doet de speler zelf). */
    void terug() { volg = null; h.removeCallbacks(tik); }

    private void tik() {
        Volg v = volg;
        if (v == null || !aan) return;
        int r = v.stap(nu(), SystemClock.elapsedRealtime());
        if (r == DOOR || r == PAUZEER || r == HERSTART) {
            if (r == PAUZEER) doel.pauzeer();
            else if (r == HERSTART) doel.herstart();
            if (volg == v) h.postDelayed(tik, v.gepauzeerd ? 1000 : TIK_MS); // tijdens het gesprek rustiger kijken
            return;
        }
        if (r == HERVAT) {
            if (doel.hervat()) { volg = null; return; }
            if (++pogingen < HERVAT_POGINGEN) { h.postDelayed(tik, 1000); return; } // het geluid is nog niet vrij
            volg = null;
            doel.geenBel(true);
            return;
        }
        volg = null;
        if (r == GEEN_BEL) doel.geenBel(v.permanent);
        else doel.klaar(v.permanent);
    }

    private int nu() {
        int s;
        try { s = stand(am.getMode()); } catch (Throwable t) { s = NORMAAL; }
        if (s == NORMAAL && inGesprekViaAndroid()) s = OVERGAAN; // een app die via Android belt, nog niet opgenomen
        return s;
    }

    private boolean inGesprekViaAndroid() {
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            return tm != null && tm.isInCall();
        } catch (Throwable t) { return false; } // geen toestemming: alleen de stand van het geluid
    }
}
