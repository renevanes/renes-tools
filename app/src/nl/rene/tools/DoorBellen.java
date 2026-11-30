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
    static final int DOOR = 0, PAUZEER = 1, HERVAT = 2, GEEN_BEL = 3, KLAAR = 4;
    /** Geluid helemaal kwijt zonder teken van een oproep: zo lang nog afwachten (dan nam een andere app het over). */
    static final long WACHT_MS = 2500;
    /** Een stand moet zo lang normaal zijn voordat het overgaan of het gesprek voorbij telt (geen geflikker). */
    static final long RUST_MS = 1000;
    /** Overgaan duurt nooit zo lang: daarna niet meer volgen. Een gesprek wel: dan pas na MAX_GESPREK_MS. */
    static final long MAX_MS = 10 * 60_000L, MAX_GESPREK_MS = 6 * 3600_000L;
    static final long TIK_MS = 400;

    /** Wat de speler doet; de speler voert het uit op zijn eigen draad. */
    interface Doel {
        void pauzeer();   // opgenomen: pauzeren en straks verder (zoals bij een gesprek altijd)
        void hervat();    // gesprek voorbij: verder spelen
        void geenBel();   // toch geen oproep (een andere app nam het geluid over): pauzeren zoals altijd
        void klaar();     // overgaan voorbij zonder gesprek: het geluid weer vragen
    }

    /** Zuiver: de stand van het geluid van Android. Onbekende standen tellen als normaal. */
    static int stand(int mode) {
        if (mode == AudioManager.MODE_RINGTONE) return OVERGAAN;
        // IN_CALL, IN_COMMUNICATION (WhatsApp e.d.), CALL_SCREENING (API 30), CALL_REDIRECT en COMMUNICATION_REDIRECT (API 33)
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == 4 || mode == 5 || mode == 6) return GESPREK;
        return NORMAAL;
    }

    /** Zuiver: volgt één onderbreking, van het verlies van het geluid tot het overgaan of gesprek voorbij is. */
    static final class Volg {
        boolean permanent;
        final long sinds;
        boolean belGezien, gepauzeerd;
        long normaalSinds = -1;

        Volg(boolean permanent, int stand, long nu) {
            this.permanent = permanent;
            this.sinds = nu;
            belGezien = stand != NORMAAL;
        }

        int stap(int stand, long nu) {
            if (stand == NORMAAL) { if (normaalSinds < 0) normaalSinds = nu; }
            else normaalSinds = -1;
            boolean rustig = normaalSinds >= 0 && nu - normaalSinds >= RUST_MS;
            if (gepauzeerd) {
                if (rustig) return HERVAT;
                return nu - sinds > MAX_GESPREK_MS ? KLAAR : DOOR;
            }
            if (stand == GESPREK) { gepauzeerd = true; return PAUZEER; }
            if (stand == OVERGAAN) { belGezien = true; return nu - sinds > MAX_MS ? KLAAR : DOOR; }
            // Normaal: het overgaan is voorbij (niet opgenomen), of er was nooit een oproep
            if (belGezien) return rustig ? KLAAR : DOOR;
            if (permanent) return nu - sinds >= WACHT_MS ? GEEN_BEL : DOOR;
            // Even kwijt zonder teken van een oproep (sommige apps zetten de stand pas bij opnemen): doorspelen tot
            // Android het geluid teruggeeft, een gesprek begint of het te lang duurt
            return nu - sinds > MAX_MS ? KLAAR : DOOR;
        }
    }

    private final Context c;
    private final AudioManager am;
    private final Handler h;
    private final Doel doel;
    private volatile boolean aan;
    private Volg volg;
    private final Runnable tik = this::tik;

    DoorBellen(Context c, AudioManager am, Handler h, Doel doel) { this.c = c; this.am = am; this.h = h; this.doel = doel; }

    boolean aan() { return aan; }

    void zet(boolean aan) { if (aan) this.aan = true; else uit(); }

    /** Gestopt of gepauzeerd door Rene (of het geluid echt kwijt): weer gewoon pauzeren bij bellen. */
    void uit() {
        aan = false;
        volg = null;
        h.removeCallbacks(tik);
    }

    /** Het geluid kwijt terwijl het speelt. true = doorspelen; DoorBellen houdt de oproep in de gaten. */
    boolean verlies(boolean permanent) {
        if (!aan) return false;
        int s = nu();
        if (s == GESPREK) return false; // al in gesprek: pauzeren zoals altijd
        if (volg == null) volg = new Volg(permanent, s, SystemClock.elapsedRealtime());
        else volg.permanent |= permanent; // eerst even, daarna helemaal kwijt: dan komt het geluid niet vanzelf terug
        h.removeCallbacks(tik);
        h.postDelayed(tik, TIK_MS);
        return true;
    }

    /** Android gaf het geluid terug: niets meer te volgen (verder spelen doet de speler zelf). */
    void terug() { volg = null; h.removeCallbacks(tik); }

    private void tik() {
        Volg v = volg;
        if (v == null || !aan) return;
        int r = v.stap(nu(), SystemClock.elapsedRealtime());
        if (r == DOOR || r == PAUZEER) {
            if (r == PAUZEER) doel.pauzeer();
            h.postDelayed(tik, v.gepauzeerd ? 1000 : TIK_MS); // tijdens het gesprek rustiger kijken
            return;
        }
        volg = null;
        if (r == HERVAT) doel.hervat();
        else if (r == GEEN_BEL) doel.geenBel();
        else doel.klaar();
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
