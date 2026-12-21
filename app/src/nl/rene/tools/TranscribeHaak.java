package nl.rene.tools;

import android.content.Context;

/** Haken van Spraak (uitschrijven, modellen) in de basis ({@link ModuleHaak}). */
final class TranscribeHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) TranscribeJob.ensureScheduled(c); }

    @Override void plannen(Context c, boolean naHerstel) { TranscribeJob.ensureScheduled(c); }

    @Override void bezig(java.util.List<String> wat) {
        if (TranscribeService.busy) wat.add("gesprekken uitschrijven of een spraakmodel downloaden");
        if (!ModelDownloadService.RUN.isEmpty() || !ModelDownloadService.QUEUED.isEmpty()) wat.add("het downloaden van een model");
    }
}
