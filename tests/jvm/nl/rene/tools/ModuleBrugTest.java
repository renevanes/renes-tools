package nl.rene.tools;

import android.webkit.JavascriptInterface;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * De brug naar de interface: ModuleBrug (gemaakt door tools/modules-brug.py) geeft precies de functies van alle brugdelen door,
 * en laat verder niets zien aan een website of de interface.
 */
public class ModuleBrugTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static Map<String, String> functies(Class<?> k) {
        Map<String, String> uit = new TreeMap<>();
        for (Method m : k.getDeclaredMethods())
            if (m.isAnnotationPresent(JavascriptInterface.class)) uit.put(m.getName(), m.getReturnType() + Arrays.toString(m.getParameterTypes()));
        return uit;
    }

    public static void main(String[] x) {
        Map<String, String> brug = functies(ModuleBrug.class), delen = new TreeMap<>();
        int n = 0, dubbel = 0;
        for (Field f : ModuleBrug.class.getDeclaredFields()) {
            check(BrugDeel.class.isAssignableFrom(f.getType()) && f.getType().getSuperclass() == BrugDeel.class, f.getType().getSimpleName() + " is een los brugdeel");
            n++;
            for (Map.Entry<String, String> e : functies(f.getType()).entrySet()) if (delen.put(e.getKey(), e.getValue()) != null) dubbel++;
        }
        check(n >= 30 && dubbel == 0, n + " brugdelen, geen dubbele functies");
        check(delen.size() > 900 && brug.equals(delen), brug.size() + " functies, gelijk aan die van de delen (" + delen.size() + ")");
        int open = 0;
        for (Method m : ModuleBrug.class.getDeclaredMethods()) if (!m.isSynthetic() && !m.isAnnotationPresent(JavascriptInterface.class) && !(m.getName().equals("delen") && !java.lang.reflect.Modifier.isPublic(m.getModifiers()))) open++;
        check(open == 0, "de brug heeft verder geen functies");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
