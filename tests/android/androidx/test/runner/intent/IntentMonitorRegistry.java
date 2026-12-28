// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.runner.intent;

public final class IntentMonitorRegistry {
    private static volatile IntentMonitor instance;
    private IntentMonitorRegistry() { }
    public static void registerInstance(IntentMonitor x) { instance = x; }
    public static IntentMonitor getInstance() {
        if (instance == null) throw new IllegalStateException("Niets aangemeld");
        return instance;
    }
    public static boolean isLoaded() { return instance != null; }
}
