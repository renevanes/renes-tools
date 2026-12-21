package nl.rene.tools;

/** Haken van Gesprekken opnemen in de basis ({@link ModuleHaak}). */
final class CallRecorderHaak extends ModuleHaak {
    @Override void bezig(java.util.List<String> wat) { if (CallRecorderService.busy || CallRecorderService.recording) wat.add("een gespreksopname"); }
}
