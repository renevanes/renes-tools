package nl.rene.tools;

import nl.rene.kern.Lock;
import nl.rene.kern.Updater;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

import org.json.JSONObject;

/** Toestemmingen vragen en de instellingen van Android daarvoor openen; gebruikt door meerdere brugdelen. */
final class Rechten {
    private Rechten() { }

    /** Codes van vragen die meer onderdelen aangaan; de antwoorden komen in BrugDeel.toestemming en BrugDeel.resultaat. */
    static final int REQ_SETTINGS = 23, REQ_HOME = 25, REQ_ACHTERGROND = 26;

    /** Vraagt Android om de app niet te beperken op de achtergrond (belangrijk op Oppo). */
    static void accu(MainActivity a) {
        final Context ctx = a.getApplicationContext();
        a.h.post(() -> {
            try {
                android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                // Al uitgezonderd, maar nog beperkt (achtergrondgebruik van de telefoon zelf): dat staat bij de app-info
                if (pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName())) { a.openAppSettings(); return; }
                a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.getPackageName())));
            } catch (Exception e) {
                try { a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception e2) { a.openAppSettings(); }
            }
        });
    }

    /** Een toestemming vragen (id uit de instellingen, settingsInfo), of de instelling ervoor openen. */
    static void vraag(MainActivity a, String id) {
        final Context ctx = a.getApplicationContext();
        if (Updater.viaPlay(ctx) && !"notif".equals(id)) return;
        a.h.post(() -> {
            String[] p = null;
            switch (id == null ? "" : id) {
                case "phone": p = new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE}; break;
                case "calllog": p = new String[]{Manifest.permission.READ_CALL_LOG}; break;
                case "contacts": p = new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS}; break;
                case "contactsread": p = new String[]{Manifest.permission.READ_CONTACTS}; break; // alleen lezen (lokale AI)
                case "history": meldingentoegang(a); return;
                case "sms": p = new String[]{Manifest.permission.READ_SMS}; break;
                case "location": p = new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}; break;
                case "mic": p = new String[]{Manifest.permission.RECORD_AUDIO}; break;
                case "camera": p = new String[]{Manifest.permission.CAMERA}; break; // Gebruik: foto bij ontgrendelen; QR-code scannen
                case "notif": p = new String[]{Manifest.permission.POST_NOTIFICATIONS}; break;
                case "calendar": p = new String[]{Manifest.permission.READ_CALENDAR}; break; // alleen lezen (Check-in)
                case "agendasync": p = new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR}; break; // Agenda: lezen en in een eigen agenda zetten
                case "nearby": p = ApparatenBridge.nearby(); break; // Apparaten: Bluetooth en wifi in de buurt
                case "files": a.requestFilesAccess(); return;
                case "install": a.openInstallSettings(); return;
                default: a.openAppSettings(); return;
            }
            if (p == null) return;
            // Al eens geweigerd met "niet meer vragen": Android toont geen vraag meer, dus naar de app-instellingen.
            android.content.SharedPreferences sp = ctx.getSharedPreferences("perm", Context.MODE_PRIVATE);
            if (sp.getBoolean(id, false) && !a.shouldShowRequestPermissionRationale(p[0])
                    && ctx.checkSelfPermission(p[0]) != PackageManager.PERMISSION_GRANTED) { a.openAppSettings(); return; }
            sp.edit().putBoolean(id, true).apply();
            a.requestPermissions(p, REQ_SETTINGS);
        });
    }

    /** Vraagt Android om Tools als startscherm te gebruiken (of opent de instelling ervoor). */
    static void startscherm(MainActivity a) {
        a.h.post(() -> {
            try {
                android.app.role.RoleManager rm = a.getSystemService(android.app.role.RoleManager.class);
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    a.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME);
                    return;
                }
            } catch (Exception ignored) { }
            kiesStartscherm(a);
        });
    }

    /** De toegankelijkheidsdiensten van Android (Automatiseringen). */
    static void toegankelijkheid(MainActivity a) {
        a.h.post(() -> {
            try { a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { a.openAppSettings(); }
        });
    }

    /** Precies op tijd wekken en plannen toestaan. */
    static void exacteWekker(MainActivity a) {
        final Context ctx = a.getApplicationContext();
        a.h.post(() -> {
            try { a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.getPackageName()))); }
            catch (Exception e) { a.openAppSettings(); }
        });
    }

    /** Toegang tot de meldingen van andere apps (Meldingsgeschiedenis). */
    static void meldingentoegang(MainActivity a) {
        a.h.post(() -> {
            try { a.startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
            catch (Exception e) { a.js("toast", JSONObject.quote("Meldingentoegang openen lukt niet")); }
        });
    }

    /** Naar de Android-instelling voor het standaard-startscherm (bijv. om terug te gaan naar dat van Oppo). */
    static void kiesStartscherm(MainActivity a) {
        try { a.startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS)); }
        catch (Exception e) { try { a.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
        Lock.internalNav = false; // je verlaat de app: het app-slot blijft gelden
    }
}
