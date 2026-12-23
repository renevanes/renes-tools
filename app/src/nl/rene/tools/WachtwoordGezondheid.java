package nl.rene.tools;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gezondheidscheck van de kluis, alleen op de telefoon (keuze van Rene, 14-12-2026: geen datalekcontrole via internet):
 * zwakke wachtwoorden, hetzelfde wachtwoord bij meer items, en wachtwoorden die al lang niet veranderden.
 */
final class WachtwoordGezondheid {
    static final String ZWAK = "zwak", DUBBEL = "dubbel", OUD = "oud";
    /** Ouder dan dit = "al lang niet veranderd" (alleen als Tools weet sinds wanneer). */
    static final long OUD_MS = 365L * 24 * 3600 * 1000;

    private WachtwoordGezondheid() { }

    static Map<String, List<WachtwoordKluis.Item>> check(List<WachtwoordKluis.Item> items, long nu) { return check(items, nu, 1, true, OUD_MS); }

    /** Met wat Rene instelde (WachtwoordInstellingen: gzZwak, gzDubbel, gzOudDagen). */
    static Map<String, List<WachtwoordKluis.Item>> check(android.content.Context c, List<WachtwoordKluis.Item> items, long nu) {
        return check(items, nu, WachtwoordInstellingen.lees(c, WachtwoordInstellingen.GZ_ZWAK),
                WachtwoordInstellingen.aan(c, WachtwoordInstellingen.GZ_DUBBEL),
                WachtwoordInstellingen.lees(c, WachtwoordInstellingen.GZ_OUD) * 24L * 3600 * 1000);
    }

    /** Per soort de items (in de volgorde van de kluis); een item kan bij meer soorten staan. {@code zwakTot} = de hoogste
     *  score die nog zwak heet (-1 = niet nakijken), {@code oudMs} 0 = niet nakijken. */
    static Map<String, List<WachtwoordKluis.Item>> check(List<WachtwoordKluis.Item> items, long nu, int zwakTot, boolean dubbel, long oudMs) {
        Map<String, List<WachtwoordKluis.Item>> uit = new LinkedHashMap<>();
        uit.put(ZWAK, new ArrayList<>()); uit.put(DUBBEL, new ArrayList<>()); uit.put(OUD, new ArrayList<>());
        // Hergebruikt = hetzelfde wachtwoord bij verschillende accounts. Hetzelfde account uit twee bronnen
        // (KeePass en Bitwarden: zelfde titel en gebruikersnaam) telt één keer.
        Map<String, java.util.Set<String>> tel = new HashMap<>();
        for (WachtwoordKluis.Item i : items) {
            if (!telt(i)) continue;
            java.util.Set<String> acc = tel.get(i.wachtwoord);
            if (acc == null) tel.put(i.wachtwoord, acc = new java.util.HashSet<>());
            acc.add(account(i));
        }
        for (WachtwoordKluis.Item i : items) {
            if (!telt(i)) continue;
            if (zwakTot >= 0 && WachtwoordSterkte.score(i.wachtwoord) <= zwakTot) uit.get(ZWAK).add(i);
            if (dubbel && tel.get(i.wachtwoord).size() > 1) uit.get(DUBBEL).add(i);
            if (oudMs > 0 && i.wwSinds > 0 && nu - i.wwSinds > oudMs) uit.get(OUD).add(i);
        }
        return uit;
    }

    static String account(WachtwoordKluis.Item i) {
        String t = i.titel == null ? "" : i.titel.trim().toLowerCase(java.util.Locale.ROOT);
        String g = i.gebruiker == null ? "" : i.gebruiker.trim().toLowerCase(java.util.Locale.ROOT);
        return t + "\n" + g;
    }

    /** Hoeveel items minstens één probleem hebben. */
    static int aantal(Map<String, List<WachtwoordKluis.Item>> c) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (List<WachtwoordKluis.Item> l : c.values()) for (WachtwoordKluis.Item i : l) ids.add(i.id);
        return ids.size();
    }

    private static boolean telt(WachtwoordKluis.Item i) {
        return WachtwoordKluis.LOGIN.equals(i.soort) && !i.wachtwoord.isEmpty();
    }
}
