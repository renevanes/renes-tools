// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.runner.intent;

public final class IntentStubberRegistry {
    private static volatile IntentStubber instance;
    private IntentStubberRegistry() { }
    public static void registerInstance(IntentStubber x) { instance = x; }
    public static IntentStubber getInstance() {
        if (instance == null) throw new IllegalStateException("Niets aangemeld");
        return instance;
    }
    public static boolean isLoaded() { return instance != null; }
}
