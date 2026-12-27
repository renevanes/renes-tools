package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Losse apps: een tool als eigen app op het startscherm, met een eigen plek in "recente apps", zonder app-slot en
 * zonder verwijzingen naar de andere tools. Welke tools dat mogen, kies je in Instellingen (staat standaard uit).
 */
final class Solo {

    private Solo() { }

    /** Alle schermtools uit het centrale tooloverzicht. De telefoon-skin heeft zijn eigen HomeActivity. */
    static final Set<String> TOOLS = ToolRegister.SOLO;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("solo", Context.MODE_PRIVATE); }

    static boolean known(String tool) { return tool != null && TOOLS.contains(tool); }

    /** Mag deze tool als losse app draaien? */
    static boolean allowed(Context c, String tool) {
        return known(tool) && prefs(c).getStringSet("tools", Collections.<String>emptySet()).contains(tool);
    }

    static Set<String> list(Context c) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : prefs(c).getStringSet("tools", Collections.<String>emptySet())) if (known(t)) out.add(t);
        return out;
    }

    /** Aan of uit. Uit: een al vastgezette losse app werkt niet meer (het startscherm toont hem grijs). */
    static void set(Context c, String tool, boolean on) {
        if (!known(tool)) return;
        Set<String> s = new LinkedHashSet<>(list(c));
        if (on) s.add(tool); else s.remove(tool);
        prefs(c).edit().putStringSet("tools", s).apply();
        if (!on) MainActivity.closeSolo(tool);
        if (Build.VERSION.SDK_INT >= 25) {
            try {
                ShortcutManager sm = c.getSystemService(ShortcutManager.class);
                if (sm != null) {
                    if (on) sm.enableShortcuts(Collections.singletonList("solo-" + tool));
                    else sm.disableShortcuts(Collections.singletonList("solo-" + tool), "Deze losse app staat uit (Tools → Instellingen)");
                }
            } catch (Exception ignored) { }
        }
    }

    static Intent intent(Context c, String tool, String label, String color, String glyph) {
        return new Intent(c, SoloActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse("tools-solo://" + tool)) // eigen taak per tool (documentLaunchMode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("solo", tool).putExtra("open", tool).putExtra("label", label).putExtra("color", color).putExtra("glyph", glyph);
    }

    /**
     * De Documentlezer voor "Openen met" (DocOpenActivity): als losse app, ook als die niet aan staat. Zo opent alleen
     * het document, zonder het startscherm, het app-slot of Wat is er nieuw (wens van Rene, 19-12-2026). Het document
     * komt van de andere app en de stapel van de lezer bevat dan alleen dat document.
     */
    static Intent lezer(Context c) {
        return intent(c, "doclezer", Taal.tx(c, "Documentlezer"), "#455A64", "\uD83D\uDCD1").putExtra("extern", true);
    }

    /** Is dit de Documentlezer voor "Openen met"? (SoloActivity is niet geëxporteerd: alleen Tools zelf zet dit.) */
    static boolean extern(Intent i) {
        return i != null && i.getBooleanExtra("extern", false) && "doclezer".equals(i.getStringExtra("solo"));
    }

    /** Losse app op het startscherm zetten. Geeft "" bij succes, anders een melding. */
    static String pin(Context c, String tool, String label, String color, String glyph) {
        if (!allowed(c, tool)) return "Zet deze losse app eerst aan bij Instellingen";
        if (Build.VERSION.SDK_INT < 26) return "Losse apps op het startscherm kan vanaf Android 8";
        ShortcutManager sm = c.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) return "Je startscherm ondersteunt geen snelkoppelingen";
        String l = label == null || label.isEmpty() ? "Tool" : label;
        try {
            ShortcutInfo si = new ShortcutInfo.Builder(c, "solo-" + tool).setShortLabel(l.length() > 20 ? l.substring(0, 20) : l)
                    .setLongLabel(l).setIcon(Shortcuts.icon(color, glyph)).setIntent(intent(c, tool, l, color, glyph)).build();
            try { sm.enableShortcuts(Collections.singletonList("solo-" + tool)); } catch (Exception ignored) { }
            sm.requestPinShortcut(si, null);
            return "";
        } catch (Exception e) {
            return "Losse app maken lukt niet";
        }
    }

    /** Naam en pictogram van de tool uit de intent van een losse app: in "recente apps", en terug als pictogram voor het
     *  opstarten (null = lukt niet). */
    static Bitmap inRecent(Activity a, Intent i) {
        String label = i.getStringExtra("label"), color = i.getStringExtra("color"), glyph = i.getStringExtra("glyph");
        if (label == null || label.isEmpty() || label.length() > 40) label = "Tools";
        if (glyph != null && glyph.length() > 4) glyph = null;
        try { a.setTaskDescription(new android.app.ActivityManager.TaskDescription(label, taskIcon(color, glyph), color(color))); }
        catch (Exception ignored) { }
        try { return taskIcon(color, glyph, Math.round(112 * a.getResources().getDisplayMetrics().density)); }
        catch (Throwable e) { return null; }
    }

    /** De achtergrond bij het opstarten van een losse app: effen, met het pictogram van de tool in het midden. */
    static Drawable achtergrond(Context c, int kleur, Bitmap icoon) {
        if (icoon == null) return new ColorDrawable(kleur);
        BitmapDrawable ic = new BitmapDrawable(c.getResources(), icoon);
        ic.setGravity(android.view.Gravity.CENTER);
        return new LayerDrawable(new Drawable[]{ new ColorDrawable(kleur), ic });
    }

    /** Pictogram voor "recente apps": rond, in de kleur van de tool, met het symbool erin. */
    static Bitmap taskIcon(String color, String glyph) { return taskIcon(color, glyph, 192); }

    /** Hetzelfde pictogram in een eigen grootte (px), ook voor het opstarten van de losse app (MainActivity). */
    static Bitmap taskIcon(String color, String glyph, int size) {
        size = Math.max(48, Math.min(size, 1024));
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color(color));
        cv.drawCircle(size / 2f, size / 2f, size / 2f, p);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTextAlign(Paint.Align.CENTER);
        String g = glyph == null || glyph.isEmpty() ? "★" : glyph;
        t.setTextSize(size * 0.5f);
        Rect r = new Rect();
        t.getTextBounds(g, 0, g.length(), r);
        cv.drawText(g, size / 2f, size / 2f - r.exactCenterY(), t);
        return b;
    }

    static int color(String s) {
        try { return Color.parseColor(s); } catch (Exception e) { return Color.parseColor("#2F5DA6"); }
    }
}
