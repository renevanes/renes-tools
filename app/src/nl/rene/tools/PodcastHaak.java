package nl.rene.tools;

import android.content.Context;

/** Haken van Podcasts in de basis ({@link ModuleHaak}). */
final class PodcastHaak extends ModuleHaak {
    @Override void plannen(Context c, boolean naHerstel) { PodcastDownloadJob.schedule(c); }
}
