// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.runner.lifecycle;

public enum ApplicationStage { PRE_ON_CREATE, CREATED }
