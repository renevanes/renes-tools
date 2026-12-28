// Stand-in voor androidx.test (alleen wat Robolectric aanroept): die bibliotheek staat alleen bij Google Maven, dat niet
// overal bereikbaar is. Zie tests/android/LEESMIJ.md.
package androidx.test.internal.runner.lifecycle;

import android.app.Activity;

import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitor;
import androidx.test.runner.lifecycle.Stage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ActivityLifecycleMonitorImpl implements ActivityLifecycleMonitor {
    private final Map<Activity, Stage> stages = new WeakHashMap<>();
    private final List<ActivityLifecycleCallback> callbacks = new CopyOnWriteArrayList<>();

    @Override public void addLifecycleCallback(ActivityLifecycleCallback c) { callbacks.add(c); }
    @Override public void removeLifecycleCallback(ActivityLifecycleCallback c) { callbacks.remove(c); }

    @Override public synchronized Stage getLifecycleStageOf(Activity a) {
        Stage s = stages.get(a);
        return s == null ? Stage.PRE_ON_CREATE : s;
    }

    @Override public synchronized Collection<Activity> getActivitiesInStage(Stage stage) {
        List<Activity> l = new ArrayList<>();
        for (Map.Entry<Activity, Stage> e : stages.entrySet()) if (e.getValue() == stage) l.add(e.getKey());
        return l;
    }

    public void signalLifecycleChange(Stage stage, Activity a) {
        synchronized (this) { stages.put(a, stage); }
        for (ActivityLifecycleCallback c : callbacks) c.onActivityLifecycleChanged(a, stage);
    }
}
