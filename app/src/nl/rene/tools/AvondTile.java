package nl.rene.tools;

import nl.rene.kern.Updater;

import nl.rene.kern.Taal;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Tegel "Avondmodus" in de snelle instellingen: tikken = aan/uit (Avondmodus), ook zonder Tools te openen. */
public class AvondTile extends TileService {
    @Override public void onStartListening() {
        try { update(); } catch (Throwable e) { App.log(this, "AVOND", "tegel: " + e.getClass().getSimpleName()); }
    }

    @Override public void onClick() {
        try {
            Avondmodus.zet(this, !Avondmodus.aan(this)); // geen gegevens: ook op het vergrendelscherm
            update();
        } catch (Throwable e) { App.log(this, "AVOND", "tegel: " + e.getClass().getSimpleName()); }
    }

    private void update() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean aan = Avondmodus.aan(this);
        t.setState(Updater.viaPlay(this) ? Tile.STATE_UNAVAILABLE : aan ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(Taal.t(this, "Avondmodus"));
        t.setIcon(Icon.createWithResource(this, R.drawable.ic_bedtime));
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(aan ? Taal.t(this, "Volume en scherm zacht") : Taal.t(this, "Uit"));
        t.updateTile();
    }

    /** De app zette hem aan of uit: de tegel bijwerken (als hij in beeld is). */
    static void ververs(Context c) {
        try { TileService.requestListeningState(c, new ComponentName(c, AvondTile.class)); } catch (Throwable ignored) { }
    }
}
