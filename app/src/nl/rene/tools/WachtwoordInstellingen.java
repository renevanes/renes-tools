package nl.rene.tools;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.List;

/**
 * Instellingen van de wachtwoordmanager (wens van Rene, 15-12-2026: "zoveel mogelijk configuraties in de app"), in het
 * instellingenbestand {@code wachtwoorden} (gaat mee in Alle appgegevens, niet in de Android-backup). Alleen vaste keuzes; een onbekende waarde = de standaard.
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
    static final int[] SLOT_MIN = {1, 2, 5, 10, 15, 30, 60};
    static final int SLOT_STD = 5;
    /** Klembord leegmaken na zoveel seconden. */
    static final int[] KLEMBORD_SEC = {10, 15, 30, 45, 60, 120, 180, 300};
    static final int KLEMBORD_STD = 45;
    /** Een wachtwoord zoveel seconden tonen. */
    static final int[] TOON_SEC = {5, 10, 15, 30, 60, 120};
    static final int TOON_STD = 15;

    /** Bitwarden Cloud ophalen elke zoveel minuten (0 = uit, alleen in de keuzelijst; Android kent minstens 15). */
    static final int[] BW_KEUZES = {0, 15, 30, 60, 180, 360, 720, 1440};
    static final int[] BW_MIN = {15, 30, 60, 180, 360, 720, 1440};
    static final int BW_STD = 60;
    /** Bitwarden alleen via wifi (of een ander netwerk zonder datalimiet): 1 = ja. */
    static final int[] JA_NEE = {0, 1};

    /** Eén instelling: de sleutel, wat er te kiezen is en de standaard (altijd hoe het zonder instelling werkte). */
    static final class Keuze {
        final String sleutel;
        final int[] waarden;
        final int std;
        Keuze(String sleutel, int std, int... waarden) { this.sleutel = sleutel; this.std = std; this.waarden = waarden; }
    }

    // ---------- weergave (wens van Rene, 22-12-2026: "meer instellingen, ook weergave-instellingen") ----------

    /** Volgorde van de lijst. */
    static final int NAAM = 0, NAAM_OM = 1, GEWIJZIGD = 2, NIEUWSTE = 3, WW_OUDSTE = 4;
    static final Keuze SORTEER = new Keuze("sorteer", NAAM, NAAM, NAAM_OM, GEWIJZIGD, NIEUWSTE, WW_OUDSTE);
    static final Keuze FAV_BOVEN = new Keuze("favBoven", 1, 0, 1);
    /** Waarmee de lijst opent: alles, favorieten, logins, notities of 2FA (plek in {@link #FILTERS}). */
    static final Keuze OPENT_OP = new Keuze("opentOp", 0, 0, 1, 2, 3, 4);
    static final String[] FILTERS = {"alles", "fav", "login", "notitie", "2fa"};
    static final Keuze FILTERKNOPPEN = new Keuze("filterknoppen", 1, 0, 1);
    /** Rijen per pagina; 0 = zoals in de rest van de app (LijstPagina). */
    static final Keuze PER_PAGINA = new Keuze("perPagina", 0, 0, 10, 15, 20, 25);

    /** Hoogte van een rij: 0 compact, 1 normaal, 2 ruim. */
    static final Keuze RIJHOOGTE = new Keuze("rijhoogte", 1, 0, 1, 2);
    /** Tekstgrootte in procenten. */
    static final Keuze TEKST = new Keuze("tekst", 100, 85, 100, 115, 130, 150);
    /** Pictogram vooraan: 0 letter in kleur, 1 letter zonder kleur, 2 geen. */
    static final Keuze PICTOGRAM = new Keuze("pictogram", 0, 0, 1, 2);
    /** Onder de naam: 0 gebruikersnaam, 1 website, 2 allebei, 3 niets. */
    static final Keuze ONDER = new Keuze("onderNaam", 0, 0, 1, 2, 3);
    /** De knop rechts kopieert: 0 wachtwoord, 1 gebruikersnaam, 2 2FA-code, 3 geen knop. */
    static final Keuze KOPIEERKNOP = new Keuze("kopieerknop", 0, 0, 1, 2, 3);
    /** Een tik op een item: 0 openen, 1 wachtwoord kopiëren, 2 het menu. */
    static final Keuze TIK = new Keuze("tik", 0, 0, 1, 2);
    static final Keuze HERKOMST = new Keuze("herkomst", 1, 0, 1);

    /** Een geopend item. */
    static final Keuze METEEN_TONEN = new Keuze("meteenTonen", 0, 0, 1);
    static final Keuze KLEUR = new Keuze("kleurTekens", 0, 0, 1);
    static final Keuze METER = new Keuze("sterktemeter", 1, 0, 1);
    static final Keuze NOTITIE_DICHT = new Keuze("notitieDicht", 0, 0, 1);
    static final Keuze DATUMS = new Keuze("datums", 1, 0, 1);
    static final Keuze ONDERKNOPPEN = new Keuze("onderknoppen", 1, 0, 1);

    /** Alles van Weergave (Standaardweergave zet precies deze terug, en de weergave van mappen). */
    static final Keuze[] WEERGAVE = {SORTEER, FAV_BOVEN, OPENT_OP, FILTERKNOPPEN, PER_PAGINA, RIJHOOGTE, TEKST, PICTOGRAM, ONDER,
            KOPIEERKNOP, TIK, HERKOMST, METEEN_TONEN, KLEUR, METER, NOTITIE_DICHT, DATUMS, ONDERKNOPPEN};

    // ---------- nieuw item en wachtwoord maken ----------

    /** Een nieuw item begint als: 0 login, 1 notitie. */
    static final Keuze NIEUW = new Keuze("nieuwSoort", 0, 0, 1);
    static final Keuze GEN_LENGTE = new Keuze("genLengte", 20, 8, 12, 16, 20, 24, 32, 40, 48, 64);
    static final Keuze GEN_CIJFERS = new Keuze("genCijfers", 1, 0, 1);
    /** Leestekens: 0 geen, 1 alle, 2 alleen wat bijna elke website aanneemt. */
    static final Keuze GEN_TEKENS = new Keuze("genTekens", 1, 0, 1, 2);
    /** Ook tekens die op elkaar lijken (0 en O, 1, l en I). */
    static final Keuze GEN_LIJKEND = new Keuze("genLijkend", 0, 0, 1);

    // ---------- beveiliging ----------

    /** Zoveel seconden even naar een andere app zonder opnieuw te ontgrendelen; 0 = meteen op slot. */
    static final Keuze EVEN_WEG = new Keuze("evenWegSec", 0, 0, 30, 60, 120, 300);

    // ---------- gezondheid ----------

    /** Zwak is een score tot en met deze waarde (WachtwoordSterkte): 0 heel zwak, 1 ook zwak, 2 ook redelijk; -1 = niet nakijken. */
    static final Keuze GZ_ZWAK = new Keuze("gzZwak", 1, -1, 0, 1, 2);
    static final Keuze GZ_DUBBEL = new Keuze("gzDubbel", 1, 0, 1);
    /** Oud na zoveel dagen hetzelfde; 0 = niet nakijken. */
    static final Keuze GZ_OUD = new Keuze("gzOudDagen", 365, 0, 90, 180, 365, 730, 1095);
    /** "let op" in de rij en het filter Let op in de lijst. */
    static final Keuze GZ_LIJST = new Keuze("gzLijst", 1, 0, 1);

    // ---------- authenticator (23-12-2026) ----------

    /** Een tik op een code: 0 kopiëren, 1 het item openen. */
    static final Keuze AUTH_TIK = new Keuze("authTik", 0, 0, 1);
    /** Codes verborgen tot je erop tikt (een tik toont en kopieert). */
    static final Keuze AUTH_VERBERG = new Keuze("authVerberg", 0, 0, 1);
    /** De volgende code erbij: 0 nooit, 1 in de laatste tien seconden, 2 altijd. */
    static final Keuze AUTH_VOLGENDE = new Keuze("authVolgende", 1, 0, 1, 2);
    /** Volgorde: 0 naam, 1 favorieten eerst, 2 nieuwste eerst. */
    static final Keuze AUTH_VOLGORDE = new Keuze("authVolgorde", 1, 0, 1, 2);
    /** Hoeveel herstelcodes een nieuwe set heeft. */
    static final Keuze AUTH_CODES = new Keuze("authCodes", 5, 3, 5, 8, 10);

    // ---------- veilig delen (29-12-2026) ----------

    /** Zoveel uur werkt een nieuwe link (Eigen Cloud mag een kortere grens hebben). */
    static final Keuze DEEL_UREN = new Keuze("deelUren", 24, 1, 24, 72, 168, 336, 720, 2160);
    /** Zo vaak is een nieuwe link te openen; 0 = zo vaak als nodig. */
    static final Keuze DEEL_KEER = new Keuze("deelKeer", 1, 1, 3, 10, 0);
    static final Keuze DEEL_CODE = new Keuze("deelCode", 1, 0, 1);
    /** De ontvanger ziet van wie het komt; en de tekst pas na nog een tik. */
    static final Keuze DEEL_NAAM = new Keuze("deelNaam", 1, 0, 1), DEEL_VERBERG = new Keuze("deelVerberg", 0, 0, 1);

    static final Keuze[] GEDRAG = {DEEL_UREN, DEEL_KEER, DEEL_CODE, DEEL_NAAM, DEEL_VERBERG, AUTH_TIK, AUTH_VERBERG, AUTH_VOLGENDE, AUTH_VOLGORDE, AUTH_CODES, NIEUW, GEN_LENGTE, GEN_CIJFERS, GEN_TEKENS, GEN_LIJKEND, EVEN_WEG, GZ_ZWAK, GZ_DUBBEL, GZ_OUD, GZ_LIJST};

    static int lees(Context c, Keuze k) { return kies(prefs(c).getInt(k.sleutel, k.std), k.waarden, k.std); }
    static boolean aan(Context c, Keuze k) { return lees(c, k) == 1; }

    /** Zet alleen de weergave terug naar de standaard; de rest van de instellingen blijft staan. */
    static void standaardWeergave(Context c) {
        SharedPreferences.Editor e = prefs(c).edit().remove("weergave");
        for (Keuze k : WEERGAVE) e.remove(k.sleutel);
        e.apply();
    }

    /** Zuiver: zet de items (op naam, zoals de kluis ze bewaart) in de gekozen volgorde; onbekende tijden achteraan. */
    static void sorteer(List<WachtwoordKluis.Item> l, int soort, boolean favBoven) {
        if (soort == NAAM_OM) Collections.reverse(l);
        else if (soort == GEWIJZIGD) Collections.sort(l, (x, y) -> Long.compare(y.gewijzigd, x.gewijzigd));
        else if (soort == NIEUWSTE) Collections.sort(l, (x, y) -> Long.compare(y.gemaakt, x.gemaakt));
        else if (soort == WW_OUDSTE) Collections.sort(l, (x, y) -> Long.compare(x.wwSinds > 0 ? x.wwSinds : Long.MAX_VALUE,
                y.wwSinds > 0 ? y.wwSinds : Long.MAX_VALUE));
        if (favBoven) Collections.sort(l, (x, y) -> Boolean.compare(y.favoriet, x.favoriet));
    }

    /** Zuiver: is Rene op tijd terug om zonder ontgrendelen verder te gaan? {@code tot} = 0: nee (tijden: elapsedRealtime). */
    static boolean opTijdTerug(long tot, long nu) { return tot > 0 && nu <= tot; }

    /** Zuiver: hoe lang (ms) het venster verborgen mag blijven staan als Rene weggaat; 0 = meteen op slot. {@code mag} = de
     *  lijst, een geopend of half bewerkt item; {@code bezig} = er loopt een import; {@code aan} = scherm aan en ontgrendeld. */
    static long evenWeg(boolean mag, boolean bezig, boolean aan, int sec) { return mag && !bezig && aan && sec > 0 ? sec * 1000L : 0; }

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
