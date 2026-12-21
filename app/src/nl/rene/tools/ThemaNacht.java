package nl.rene.tools;

import nl.rene.kern.Nachtstand;

import android.content.Context;

/**
 * Het opstartscherm van Android volgt het thema van de app (wens van Rene, 30-11-2026). De techniek staat in de kern
 * ({@link Nachtstand}); Tools geeft alleen de ontvanger van de wekker voor de volgende wissel (AlarmReceiver, met ACTION).
 */
final class ThemaNacht {

    private ThemaNacht() { }

    static final String ACTION = "nl.rene.tools.THEMA_NACHT";

    /** De nachtstand van de app gelijk zetten met het thema, en de wekker voor de volgende wissel. Mag vaker. */
    static void pas(Context c) { Nachtstand.pas(c, AlarmReceiver.class, ACTION); }
}
