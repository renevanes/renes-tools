package nl.rene.tools;

import nl.rene.kern.ThemaKeuze;

import android.content.Context;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Thema van Tools. De keuze zelf (wat kern/web/script/thema.js doorgeeft, en donker of licht) staat in de kern
 * ({@link ThemaKeuze}); hier alleen de kleuren van Tools voor wat tekent vóórdat de interface draait (de achtergrond bij
 * het opstarten, native vensters) en de neutrale versie. Widgets en meldingen volgen gewoon de telefoon.
 */
final class Thema {

    private Thema() { }

    /** Achtergrond (--bg uit stijl.css) in licht, donker en zwart (AMOLED). */
    static final int BG_LIGHT = 0xFFF4F5F6, BG_DARK = 0xFF111619, BG_BLACK = 0xFF000000;

    static String get(Context c) { return ThemaKeuze.get(c); }

    /** Bewaren wat de interface doorgeeft, alleen als het klopt (zie ThemaKeuze.clean). */
    static boolean save(Context c, String json) { return ThemaKeuze.save(c, json); }

    static boolean dark(Context c) { return ThemaKeuze.dark(c); }

    static boolean amoled(Context c) { return ThemaKeuze.amoled(c); }

    /** Achtergrondkleur voor het opstarten. */
    static int bg(Context c) {
        if (!dark(c)) return BG_LIGHT;
        return amoled(c) ? BG_BLACK : BG_DARK;
    }

    static String hex(int color) { return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF); }

    private static final Pattern DARK_MEDIA = Pattern.compile("@media\\s*\\(\\s*prefers-color-scheme\\s*:\\s*dark\\s*\\)");

    /** Een pagina zonder eigen themacode (neutraal.html) vast op donker of licht zetten. */
    static String forceCss(String html, boolean dark) {
        return DARK_MEDIA.matcher(html).replaceAll(dark ? "@media all" : "@media not all");
    }

    /** De laatst bekende plek, grof (zie ThemaKeuze.lastLocation). */
    static String lastLocation(Context c) { return ThemaKeuze.lastLocation(c); }
}
