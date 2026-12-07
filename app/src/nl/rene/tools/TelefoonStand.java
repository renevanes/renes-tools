package nl.rene.tools;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.telephony.PhoneStateListener;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Inbraak op je nummer (wens van Rene, 07-12-2026): worden al je oproepen doorgeschakeld, en zit er een andere SIM in dan
 * eerst? Alleen wat Android laat zien (met de toestemming Telefoonstatus, die Tools al heeft). Geen nummers, geen
 * SIM-nummers: alleen een vingerafdruk (SHA-256) van welke abonnementen erin zitten, om te zien of dat veranderde.
 */
final class TelefoonStand {
    private TelefoonStand() { }

    /**
     * Staat "alle oproepen doorschakelen" aan? Android geeft dat door als het netwerk het meldt (niet bij elke provider).
     * null = niet te lezen. Wacht hooguit {@code ms} op het antwoord.
     */
    static Boolean doorschakel(Context c, long ms) {
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null || c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
            final Boolean[] uit = {null};
            final CountDownLatch klaar = new CountDownLatch(1);
            HandlerThread ht = new HandlerThread("telefoonstand");
            ht.start();
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    Nieuw cb = new Nieuw(uit, klaar);
                    tm.registerTelephonyCallback(new Handler(ht.getLooper())::post, cb);
                    klaar.await(ms, TimeUnit.MILLISECONDS);
                    tm.unregisterTelephonyCallback(cb);
                } else {
                    final Oud[] l = {null};
                    new Handler(ht.getLooper()).post(() -> { try { l[0] = new Oud(uit, klaar); tm.listen(l[0], PhoneStateListener.LISTEN_CALL_FORWARDING_INDICATOR); } catch (Throwable t) { klaar.countDown(); } });
                    klaar.await(ms, TimeUnit.MILLISECONDS);
                    if (l[0] != null) new Handler(ht.getLooper()).post(() -> { try { tm.listen(l[0], PhoneStateListener.LISTEN_NONE); } catch (Throwable ignored) { } });
                }
            } finally { ht.quitSafely(); }
            return uit[0];
        } catch (Throwable t) { return null; }
    }

    @TargetApi(31)
    static final class Nieuw extends TelephonyCallback implements TelephonyCallback.CallForwardingIndicatorListener {
        private final Boolean[] uit; private final CountDownLatch klaar;
        Nieuw(Boolean[] uit, CountDownLatch klaar) { this.uit = uit; this.klaar = klaar; }
        @Override public void onCallForwardingIndicatorChanged(boolean aan) { uit[0] = aan; klaar.countDown(); }
    }

    @SuppressWarnings("deprecation")
    static final class Oud extends PhoneStateListener {
        private final Boolean[] uit; private final CountDownLatch klaar;
        Oud(Boolean[] uit, CountDownLatch klaar) { this.uit = uit; this.klaar = klaar; }
        @Override public void onCallForwardingIndicatorChanged(boolean aan) { uit[0] = aan; klaar.countDown(); }
    }

    /**
     * De SIM's en abonnementen die er nu in zitten, als lijst "kenmerk:provider:e|f" (gesorteerd, met komma's). Het
     * kenmerk is een afgeleide code (nooit een nummer) van het abonnement bij Android: een nieuwe SIM of eSIM krijgt een
     * nieuw kenmerk. null = niet te lezen (geen toestemming), "" = geen SIM.
     */
    static String simVingerafdruk(Context c) {
        try {
            if (c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
            SubscriptionManager sm = (SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) return null;
            List<SubscriptionInfo> l = sm.getActiveSubscriptionInfoList();
            List<String> delen = new ArrayList<>();
            if (l != null) for (SubscriptionInfo s : l) {
                String mccmnc = Build.VERSION.SDK_INT >= 29 ? s.getMccString() + "-" + s.getMncString() : s.getMcc() + "-" + s.getMnc();
                boolean e = Build.VERSION.SDK_INT >= 28 && s.isEmbedded();
                String code = Beveiliging.sha256((s.getSubscriptionId() + "|" + mccmnc + "|" + (e ? "e" : "f")).getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 12);
                delen.add(code + ":" + mccmnc.replace(":", "").replace(",", "") + ":" + (e ? "e" : "f"));
            }
            Collections.sort(delen);
            return android.text.TextUtils.join(",", delen);
        } catch (Throwable t) { return null; }
    }

    /**
     * Wat er nieuw is ten opzichte van het ijkpunt (alles wat sinds de vorige eigen scans ooit in de telefoon zat), in
     * vaste woorden: "esim" (er kwam een eSIM bij), "provider" (een SIM van een provider die er niet was), "sim" (een
     * andere SIM of een ander abonnement), of "" (niets nieuws; een SIM die eruit ging of uit staat telt niet).
     * Zuiver, getest in BeveiligingTest.
     */
    static String nieuweSim(String ijk, String nu) {
        if (ijk == null || nu == null || nu.isEmpty()) return "";
        java.util.Set<String> codes = new java.util.HashSet<>(), providers = new java.util.HashSet<>();
        for (String d : ijk.split(",")) { String[] x = d.split(":"); if (x.length >= 2) { codes.add(x[0]); providers.add(x[1]); } }
        String wat = "";
        for (String d : nu.split(",")) {
            String[] x = d.split(":");
            if (x.length < 3 || codes.contains(x[0])) continue;
            String w = "e".equals(x[2]) ? "esim" : !providers.contains(x[1]) ? "provider" : "sim";
            if (wat.isEmpty() || "esim".equals(w) || ("provider".equals(w) && "sim".equals(wat))) wat = w;
        }
        return wat;
    }

    /** Het nieuwe ijkpunt: wat er was plus wat er nu is (hooguit 20, nieuwste erbij). */
    static String samen(String ijk, String nu) {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        for (String bron : new String[]{ijk, nu}) if (bron != null) for (String d : bron.split(",")) {
            String[] x = d.split(":");
            if (x.length >= 3) { m.remove(x[0]); m.put(x[0], d); }
        }
        List<String> l = new ArrayList<>(m.values());
        while (l.size() > 20) l.remove(0);
        StringBuilder sb = new StringBuilder(); // geen TextUtils: zuiver, ook op de JVM te testen
        for (String d : l) { if (sb.length() > 0) sb.append(','); sb.append(d); }
        return sb.toString();
    }
}
