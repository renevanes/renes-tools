package nl.rene.tools;

/** Haken van Mijn routes in de basis ({@link ModuleHaak}). */
final class TracksHaak extends ModuleHaak {
    @Override void bezig(java.util.List<String> wat) { if (TracksService.running) wat.add("het opnemen van een route"); }
}
