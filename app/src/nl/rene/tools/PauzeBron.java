package nl.rene.tools;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.os.Build;

/**
 * Waar een pauze vandaan komt die niet uit Tools zelf kwam (de mediasessie, of oordopjes die wegvielen). Een oortje, de auto
 * of de telefoon zelf zet bij een oproep soms de speler op pauze, los van het geluid dat Android dan afneemt: met doorspelen
 * bij bellen aan telt dat niet (DoorBellen.buiten). Alleen vaste woorden, nooit de naam van een app: die komen in het logboek.
 */
final class PauzeBron {
    static final String TOOLS = "Tools", MELDING = "melding of vergrendelscherm", AUTO = "autoscherm", ASSISTENT = "assistent",
            BLUETOOTH = "bluetooth", TELEFOON = "bel-app", SYSTEEM = "systeem", ANDERS = "andere app", ONBEKEND = "onbekend",
            OOR = "oortje los of uitgang gewisseld", KNOP = "knop op het oortje";

    private PauzeBron() { }

    /** Zuiver: wie stuurde de pauze. */
    static String van(String pakket, String zelf) {
        if (pakket == null || pakket.isEmpty()) return ONBEKEND;
        String p = pakket.toLowerCase(java.util.Locale.ROOT);
        if (p.equals(zelf)) return TOOLS;
        if (p.equals("com.android.systemui")) return MELDING;
        if (p.equals("com.google.android.projection.gearhead") || p.startsWith("com.android.car.")) return AUTO;
        if (p.equals("com.google.android.googlequicksearchbox") || p.equals("com.google.android.carassistant")) return ASSISTENT;
        if (p.contains("bluetooth")) return BLUETOOTH;
        if (p.contains("telecom") || p.contains("dialer") || p.contains("incallui") || p.contains("contacts") || p.equals("com.android.phone")) return TELEFOON;
        if (p.equals("android") || p.startsWith("com.android.") || p.startsWith("com.oplus.") || p.startsWith("com.coloros.")
                || p.startsWith("com.oppo.") || p.startsWith("com.heytap.")) return SYSTEEM;
        return ANDERS;
    }

    /** Zuiver: drukte Rene hier zelf op pauze? Dan pauzeert hij altijd, ook tijdens bellen. */
    static boolean zelf(String bron) {
        return TOOLS.equals(bron) || MELDING.equals(bron) || ASSISTENT.equals(bron) || KNOP.equals(bron);
    }

    /** Zuiver: de telefoon zelf (de bel-app of het systeem). */
    static boolean telefoon(String bron) { return TELEFOON.equals(bron) || SYSTEEM.equals(bron); }

    /** Wie de opdracht stuurt die de mediasessie nu verwerkt (alleen binnen de terugroep; Android 9+). */
    static String vanSessie(Context c, MediaSession s) {
        if (Build.VERSION.SDK_INT < 28 || s == null) return ONBEKEND;
        try {
            MediaSessionManager.RemoteUserInfo i = s.getCurrentControllerInfo();
            return van(i.getPackageName(), c.getPackageName());
        } catch (Exception e) { return ONBEKEND; }
    }

    /** Zit er nog iets op de oren, of ging het oortje echt los? */
    static boolean opOor(AudioManager am) {
        try {
            if (Build.VERSION.SDK_INT >= 33) { // waar de podcast nu echt heen gaat
                for (AudioDeviceInfo d : am.getAudioDevicesForAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())) if (opOor(d.getType())) return true;
                return false;
            }
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) // een horloge dat alleen kan bellen (SCO) telt niet
                if (d.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO && opOor(d.getType())) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** Zuiver: een koptelefoon, oortje, hoorapparaat of de handsfree van de auto. */
    static boolean opOor(int type) {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == 22 /* USB_HEADSET */ || type == 23 /* HEARING_AID */ || type == 26 /* BLE_HEADSET */;
    }

    /** De regel in het logboek als hij pauzeert omdat Android het geluid afnam. */
    static String geluid(boolean helemaal, boolean bellen) { return "pauze: geluid kwijt (" + (helemaal ? "helemaal" : "even") + ")" + (bellen ? ", tijdens bellen" : "") + (DoorBellen.eigen() ? ", door geluid van Tools zelf" : ""); }

    /** Zuiver: de regel in het logboek. stop = stoppen in plaats van pauzeren, uit = wat DoorBellen.buiten besloot. */
    static String regel(String bron, boolean stop, boolean bellen, int uit) {
        return (stop ? "stop" : "pauze") + (TOOLS.equals(bron) ? " in " : " van buiten: ") + bron + (bellen ? ", tijdens bellen" : "")
                + (uit == DoorBellen.SPEEL_DOOR ? ", telt niet" : uit == DoorBellen.PAUZE ? ", gepauzeerd en gaat misschien vanzelf verder" : stop ? ", gestopt" : ", gepauzeerd");
    }
}
