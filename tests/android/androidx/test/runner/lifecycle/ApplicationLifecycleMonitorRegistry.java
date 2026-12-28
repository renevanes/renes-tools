// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.runner.lifecycle;

public final class ApplicationLifecycleMonitorRegistry {
    private static volatile ApplicationLifecycleMonitor instance;
    private ApplicationLifecycleMonitorRegistry() { }
    public static void registerInstance(ApplicationLifecycleMonitor x) { instance = x; }
    public static ApplicationLifecycleMonitor getInstance() {
        if (instance == null) throw new IllegalStateException("Niets aangemeld");
        return instance;
    }
    public static boolean isLoaded() { return instance != null; }
}
