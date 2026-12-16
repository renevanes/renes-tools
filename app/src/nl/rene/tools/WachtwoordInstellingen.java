package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Instellingen van de wachtwoordmanager (wens van Rene, 15-12-2026: "zoveel mogelijk configuraties in de app"), in het
 * instellingenbestand {@code wachtwoorden} (gaat mee in backups). Alleen vaste keuzes; een onbekende waarde = de standaard.
 */
final class WachtwoordInstellingen {
    private WachtwoordInstellingen() { }

    static final String PREFS = "wachtwoorden";
    /** Dagen in de prullenbak voordat een item vanzelf definitief weggaat. */
    static final int[] DAGEN = {7, 14, 30, 60, 90, 180, 365};
    static final int DAGEN_STD = 30;
    /** Eerdere versies per item (0 = geen). */
    static final int[] VERSIES = {0, 3, 5, 10, 20, 50};
    static final int VERSIES_STD = 10;
    /** Op slot na zoveel minuten niets doen. */
    static final int[] SLOT_MIN = {1, 2, 5, 10, 15, 30};
    static final int SLOT_STD = 5;
    /** Klembord leegmaken na zoveel seconden. */
    static final int[] KLEMBORD_SEC = {15, 30, 45, 60, 120};
    static final int KLEMBORD_STD = 45;
    /** Een wachtwoord zoveel seconden tonen. */
    static final int[] TOON_SEC = {5, 10, 15, 30, 60};
    static final int TOON_STD = 15;

    /** Bitwarden Cloud ophalen elke zoveel minuten (0 = uit, alleen in de keuzelijst; Android kent minstens 15). */
    static final int[] BW_KEUZES = {0, 15, 30, 60, 180, 360, 720, 1440};
    static final int[] BW_MIN = {15, 30, 60, 180, 360, 720, 1440};
    static final int BW_STD = 60;
    /** Bitwarden alleen via wifi (of een ander netwerk zonder datalimiet): 1 = ja. */
    static final int[] JA_NEE = {0, 1};

    /** De waarde als hij een van de keuzes is, anders de standaard. */
    static int kies(int waarde, int[] keuzes, int std) {
        for (int k : keuzes) if (k == waarde) return waarde;
        return std;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static int dagen(Context c) { return kies(prefs(c).getInt("prullenbakDagen", DAGEN_STD), DAGEN, DAGEN_STD); }
    static int versies(Context c) { return kies(prefs(c).getInt("versies", VERSIES_STD), VERSIES, VERSIES_STD); }
    static int slotMin(Context c) { return kies(prefs(c).getInt("slotMin", SLOT_STD), SLOT_MIN, SLOT_STD); }
    static int klembordSec(Context c) { return kies(prefs(c).getInt("klembordSec", KLEMBORD_STD), KLEMBORD_SEC, KLEMBORD_STD); }
    static int toonSec(Context c) { return kies(prefs(c).getInt("toonSec", TOON_STD), TOON_SEC, TOON_STD); }

    static int bwMin(Context c) { return kies(prefs(c).getInt("bwMin", BW_STD), BW_MIN, BW_STD); }
    static boolean bwWifi(Context c) { return prefs(c).getInt("bwWifi", 0) == 1; }

    static void zet(Context c, String sleutel, int waarde) { prefs(c).edit().putInt(sleutel, waarde).apply(); }
}
