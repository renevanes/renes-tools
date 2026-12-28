package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Notification;
import android.app.Service;
import android.content.pm.ServiceInfo;
import android.os.Build;

/**
 * Voorgronddienst starten zonder de hele app te laten crashen als Android het weigert
 * (Android 15+: dataSync maximaal 6 uur per dag; vanaf de achtergrond soms helemaal niet).
 */
final class Fg {
    private Fg() { }

    /** Het soort "bijzonder gebruik" bestaat pas vanaf Android 14; daarvoor zonder soort. */
    static final int SPECIAAL = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE;

    /** type = ServiceInfo.FOREGROUND_SERVICE_TYPE_*. Geeft false als Android het niet toestaat. */
    static boolean start(Service s, int id, Notification n, int type) {
        try {
            s.startForeground(id, Taal.n(s, n), type);
            Afsluiting.loopt(s, true); // stopt het proces nu, dan is te zien wat er afgebroken werd (onDestroy meldt het af)
            return true;
        } catch (Exception e) {
            App.log(s, "APP", "voorgronddienst geweigerd: " + s.getClass().getSimpleName() + " (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }
}
