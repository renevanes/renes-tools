package nl.rene.tools;

import android.content.Context;

/** Haken van Gesprekken opnemen in de basis ({@link ModuleHaak}). */
final class CallRecorderHaak extends ModuleHaak {
    @Override void bezig(java.util.List<String> wat) { if (CallRecorderService.busy || CallRecorderService.recording) wat.add("een gespreksopname"); }
    @Override boolean klinkt() { return RecorderBridge.speelt(); }
    @Override void appDicht(Context c) { RecorderBridge.stopRecordingPlayback(c); } // een opname niet zonder app laten doorspelen
}
