package nl.rene.tools;

import com.k2fsa.sherpa.onnx.*;
import java.io.File;

/** Dezelfde CPU-spraakmotor voor alle onderdelen. Alleen op ReadAloud.SYNTH openen, gebruiken en sluiten. */
final class VoiceEngine implements AutoCloseable {
    static final String MOTOR="sherpa-onnx 1.13.8",ENGINE=MOTOR+" · Piper VITS";
    private static boolean loaded;
    private final OfflineTts tts;
    final int rate;
    static synchronized void load(){if(!loaded){LibraryLoader.setAutoLoadEnabled(false);System.loadLibrary("onnxruntime");System.loadLibrary("sherpa-onnx-jni");loaded=true;}}
    VoiceEngine(File dir,VoiceModels.Voice voice){
        load();
        OfflineTtsVitsModelConfig vits=OfflineTtsVitsModelConfig.builder().setModel(new File(dir,voice.model).getPath()).setTokens(new File(dir,"tokens.txt").getPath()).setDataDir(new File(dir,"espeak-ng-data").getPath()).build();
        OfflineTtsModelConfig model=OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(2).setProvider("cpu").setDebug(false).build();
        tts=new OfflineTts(OfflineTtsConfig.builder().setModel(model).setMaxNumSentences(1).build());
        rate=tts.getSampleRate();
    }
    float[] generate(String text,float speed){return tts.generate(text,0,speed).getSamples();}
    @Override public void close(){tts.release();}
}
