package nl.rene.tools;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;

/**
 * Het geluidseffect achter Volume gelijk houden (PodcastGelijk): DynamicsProcessing van Android 9+ aan de audiosessie
 * van de speler, met één compressorband over alle tonen (langzaam gelijktrekken, stiltes niet opblazen, versterking
 * erna) en een begrenzer voor pieken. Een eigen klasse, zodat PodcastService op Android 7 en 8 niets laadt wat daar niet
 * bestaat: alleen {@link #maak} en {@link #zet} worden aangeroepen, en dat alleen vanaf Android 9.
 */
@android.annotation.TargetApi(28)
final class PodcastGelijkEffect {
    private PodcastGelijkEffect() { }

    static final int KANALEN = 2;
    /** De begrenzer: snel, hoge verhouding, zodat pieken onder de grens blijven. */
    static final float PIEK_AANSLAG = 1f, PIEK_LOSLATEN = 60f, PIEK_VERHOUDING = 10f;

    /** Een nieuw effect voor deze audiosessie, al ingesteld en aan. Gooit een fout als het niet kan. */
    static AudioEffect maak(int sessie, PodcastGelijk.Waarden w) {
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
                KANALEN, false, 0, true, 1, false, 0, true).build();
        DynamicsProcessing dp = new DynamicsProcessing(0, sessie, cfg);
        try {
            zet(dp, w);
            dp.setEnabled(true);
        } catch (RuntimeException e) {
            try { dp.release(); } catch (Throwable ignored) { }
            throw e;
        }
        return dp;
    }

    /** Andere waarden in een bestaand effect zetten (terwijl hij speelt). */
    static void zet(AudioEffect e, PodcastGelijk.Waarden w) {
        DynamicsProcessing dp = (DynamicsProcessing) e;
        dp.setMbcBandAllChannelsTo(0, new DynamicsProcessing.MbcBand(true, 20000f, w.aanslag, w.loslaten, w.verhouding, w.drempel,
                w.knie, w.stilte, PodcastGelijk.STILTE_VERHOUDING, 0f, w.versterking));
        dp.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, true, 0, PIEK_AANSLAG, PIEK_LOSLATEN, PIEK_VERHOUDING, w.piek, 0f));
    }
}
