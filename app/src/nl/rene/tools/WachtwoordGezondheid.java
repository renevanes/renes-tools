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

    /** Per soort de items (in de volgorde van de kluis); een item kan bij meer soorten staan. */
    static Map<String, List<WachtwoordKluis.Item>> check(List<WachtwoordKluis.Item> items, long nu) {
        Map<String, List<WachtwoordKluis.Item>> uit = new LinkedHashMap<>();
        uit.put(ZWAK, new ArrayList<>()); uit.put(DUBBEL, new ArrayList<>()); uit.put(OUD, new ArrayList<>());
        Map<String, Integer> tel = new HashMap<>();
        for (WachtwoordKluis.Item i : items)
            if (telt(i)) tel.put(i.wachtwoord, tel.containsKey(i.wachtwoord) ? tel.get(i.wachtwoord) + 1 : 1);
        for (WachtwoordKluis.Item i : items) {
            if (!telt(i)) continue;
            if (WachtwoordSterkte.score(i.wachtwoord) <= 1) uit.get(ZWAK).add(i);
            if (tel.get(i.wachtwoord) > 1) uit.get(DUBBEL).add(i);
            if (i.wwSinds > 0 && nu - i.wwSinds > OUD_MS) uit.get(OUD).add(i);
        }
        return uit;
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
