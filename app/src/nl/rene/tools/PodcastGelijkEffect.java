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
    static final float PIEK_AANSLAG = 1f, PIEK_LOSLATEN = 60f;

    /** Heeft dit toestel het effect (Android 9+, en de fabrikant heeft het niet weggelaten)? */
    static boolean beschikbaar() {
        try {
            for (AudioEffect.Descriptor d : AudioEffect.queryEffects()) if (AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING.equals(d.type)) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** Een nieuw effect voor deze audiosessie, al ingesteld en aan. Gooit een fout als het niet kan. */
    static AudioEffect maak(int sessie, PodcastGelijk.Waarden w, float naDb) {
        if (sessie == 0) throw new IllegalStateException("geen eigen audiosessie"); // nooit aan het geluid van de hele telefoon
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
                KANALEN, false, 0, true, 1, false, 0, true).build();
        DynamicsProcessing dp = new DynamicsProcessing(0, sessie, cfg);
        try {
            zet(dp, w, naDb);
            if (dp.setEnabled(true) != AudioEffect.SUCCESS) throw new IllegalStateException("niet aan te zetten");
            if (!dp.hasControl()) throw new IllegalStateException("een andere app bestuurt het effect");
        } catch (RuntimeException e) {
            try { dp.release(); } catch (Throwable ignored) { }
            throw e;
        }
        return dp;
    }

    /** Andere waarden in een bestaand effect zetten (terwijl hij speelt). */
    static void zet(AudioEffect e, PodcastGelijk.Waarden w) { zet(e, w, 0f); }

    /** Als zet, met het eigen volume (fijn volume, slaaptimer) in dB ná de gelijkmaker: zo trekt die het niet weer
     *  gelijk (wens van Rene, 21-12-2026: de volumeknoppen reageerden niet altijd). */
    static void zet(AudioEffect e, PodcastGelijk.Waarden w, float naDb) {
        DynamicsProcessing dp = (DynamicsProcessing) e;
        zetNa(dp, w, naDb);
        dp.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, true, 0, PIEK_AANSLAG, PIEK_LOSLATEN, PodcastGelijk.PIEK_VERHOUDING, w.piek, 0f));
    }

    /** Alleen het eigen volume (de compressorband) bijwerken: bij elke druk en elke stap van de slaaptimer. Gooit een
     *  fout als het niet lukt of als een andere app het effect bestuurt. */
    static void zetNa(AudioEffect e, PodcastGelijk.Waarden w, float naDb) {
        DynamicsProcessing dp = (DynamicsProcessing) e;
        if (!dp.hasControl()) throw new IllegalStateException("een andere app bestuurt het effect");
        dp.setMbcBandAllChannelsTo(0, new DynamicsProcessing.MbcBand(true, 20000f, w.aanslag, w.loslaten, w.verhouding, w.drempel,
                w.knie, w.stilte, PodcastGelijk.STILTE_VERHOUDING, 0f, w.versterking + naDb));
    }
}
