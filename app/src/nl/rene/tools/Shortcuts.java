package nl.rene.tools;

import nl.rene.kern.Snelkoppeling;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * Snelkoppelingen: een tool (of een radiozender) als eigen icoon op het startscherm, en
 * snelle keuzes als je het app-icoon lang ingedrukt houdt. Het icoon wordt getekend met de
 * kleur en het symbool van de tegel in de app.
 */
final class Shortcuts {

    private Shortcuts() { }

    static Intent intent(Context c, String tool, String play) {
        Intent i = new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("open", tool).putExtra("tok", App.token(c));
        if (play != null) i.putExtra("play", play).putExtra("tok", App.token(c));
        return i;
    }

    /** Een getekend icoon (kern): gekleurde achtergrond met een symbool. */
    static Icon icon(String color, String glyph) { return Snelkoppeling.getekend(color, glyph); }

    static ShortcutInfo info(Context c, String id, String label, String tool, String play, String color, String glyph, int rank) {
        return Snelkoppeling.info(c, id, label, intent(c, tool, play), icon(color, glyph), rank);
    }

    /** Vraagt het startscherm om een snelkoppeling. Geeft "" bij succes, anders een melding. */
    static String pin(Context c, String id, String label, String tool, String play, String color, String glyph) {
        if (Build.VERSION.SDK_INT < 26) return melding(Snelkoppeling.OUD); // ShortcutInfo bestaat pas vanaf Android 7.1
        try { return melding(Snelkoppeling.vastzetten(c, info(c, id, label, tool, play, color, glyph, 0))); }
        catch (Throwable e) { return melding(Snelkoppeling.MISLUKT); }
    }
    /** De melding bij een antwoord van {@link Snelkoppeling#vastzetten} (zuiver). */
    static String melding(String code) {
        if (code == null || code.isEmpty()) return "";
        if (Snelkoppeling.OUD.equals(code)) return "Snelkoppelingen vastzetten kan vanaf Android 8";
        if (Snelkoppeling.GEEN_STEUN.equals(code)) return "Je startscherm ondersteunt geen snelkoppelingen";
        return "Snelkoppeling maken lukt niet";
    }

    /**
     * Snelkoppelingen die al op het startscherm staan (van vóór versie 1.51) krijgen eenmalig het installatiegeheim,
     * zodat zenderknoppen blijven afspelen. Icoon en naam blijven zoals ze zijn.
     */
    static void refreshPinned(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        android.content.SharedPreferences p = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
        if (p.getBoolean("pinTok", false)) return;
        try {
            ShortcutManager sm = c.getSystemService(ShortcutManager.class);
            if (sm == null) return;
            List<ShortcutInfo> up = new ArrayList<>();
            for (ShortcutInfo s : sm.getPinnedShortcuts()) {
                Intent old = s.getIntent();
                if (old == null || old.getStringExtra("play") == null) continue;
                ShortcutInfo.Builder b = new ShortcutInfo.Builder(c, s.getId()).setIntent(intent(c, old.getStringExtra("open"), old.getStringExtra("play")));
                if (s.getShortLabel() != null) b.setShortLabel(s.getShortLabel());
                up.add(b.build());
            }
            if (!up.isEmpty()) sm.updateShortcuts(up);
            p.edit().putBoolean("pinTok", true).apply();
        } catch (Exception ignored) { }
    }

    /** Snelle keuzes bij lang indrukken van het app-icoon (max. 4). */
    static void dynamic(Context c, String[][] items) {
        if (Build.VERSION.SDK_INT < 25) return;
        try {
            List<ShortcutInfo> l = new ArrayList<>();
            for (String[] it : items) {
                if (l.size() >= Snelkoppeling.MAX_SNEL) break;
                l.add(info(c, "dyn-" + it[0], it[1], it[0], "player".equals(it[0]) ? "{\"resume\":true}" : null, it[2], it[3], l.size())); // Verder luisteren: meteen afspelen
            }
            Snelkoppeling.snel(c, l);
        } catch (Exception ignored) { }
    }
}
