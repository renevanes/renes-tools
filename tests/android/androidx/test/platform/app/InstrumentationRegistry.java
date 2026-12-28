// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.platform.app;

import android.app.Instrumentation;
import android.os.Bundle;

public final class InstrumentationRegistry {
    private static volatile Instrumentation instance;
    private InstrumentationRegistry() { }
    public static void registerInstance(Instrumentation i, Bundle arguments) { instance = i; }
    public static Instrumentation getInstrumentation() {
        if (instance == null) throw new IllegalStateException("Geen instrumentatie aangemeld");
        return instance;
    }
}
