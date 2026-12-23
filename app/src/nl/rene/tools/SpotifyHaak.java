package nl.rene.tools;

import android.content.Context;

/** Haken van Spotify in de basis ({@link ModuleHaak}). */
final class SpotifyHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { SpotifyJob.schedule(c); }
}
