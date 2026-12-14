package nl.rene.tools;

import java.lang.ref.WeakReference;
import java.security.SecureRandom;

/**
 * Een vrijgave van de wachtwoordmanager voor een bronvenster dat hij zelf opent (KeePass kiezen, Bitwarden koppelen):
 * dat venster vraagt dan niet nog eens de schermvergrendeling. Alleen in het geheugen van dit proces, één keer te
 * gebruiken (ook een verkeerde poging maakt hem op) en hooguit GELDIG_MS geldig. Daarnaast de weg terug: verlaat Rene
 * het bronvenster (andere app, scherm uit, verlopen), dan sluit de manager meteen en vergeet hij de kluis.
 */
final class WachtwoordVrijgave {
    static final long GELDIG_MS = 15_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static String pas;
    private static long tot;
    private static WeakReference<Runnable> sluit;

    private WachtwoordVrijgave() { }

    static synchronized String geef(long nu) {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder(32);
        for (byte x : b) { sb.append(Character.forDigit((x >> 4) & 15, 16)); sb.append(Character.forDigit(x & 15, 16)); }
        pas = sb.toString();
        tot = nu + GELDIG_MS;
        return pas;
    }

    /** Klopt deze vrijgave en is hij nog geldig? Daarna is hij weg, ook als hij niet klopte. */
    static synchronized boolean neem(String p, long nu) {
        boolean ok = p != null && pas != null && p.equals(pas) && nu < tot;
        pas = null;
        tot = 0;
        return ok;
    }

    /** De manager meldt hoe hij sluit zolang een bronvenster open is (null = geen meer). */
    static synchronized void bijVerlaten(Runnable r) { sluit = r == null ? null : new WeakReference<>(r); }

    /** Het bronvenster is verlaten (niet gewoon teruggegaan): de manager sluit meteen. */
    static void verlaten() {
        Runnable r;
        synchronized (WachtwoordVrijgave.class) { r = sluit == null ? null : sluit.get(); sluit = null; }
        if (r != null) r.run();
    }
}
