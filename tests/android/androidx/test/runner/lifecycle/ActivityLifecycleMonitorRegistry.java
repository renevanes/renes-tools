// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.runner.lifecycle;

public final class ActivityLifecycleMonitorRegistry {
    private static volatile ActivityLifecycleMonitor instance;
    private ActivityLifecycleMonitorRegistry() { }
    public static void registerInstance(ActivityLifecycleMonitor x) { instance = x; }
    public static ActivityLifecycleMonitor getInstance() {
        if (instance == null) throw new IllegalStateException("Niets aangemeld");
        return instance;
    }
    public static boolean isLoaded() { return instance != null; }
}
