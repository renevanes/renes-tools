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
     * Welke abonnementen zitten erin, als vingerafdruk: per abonnement het volgnummer van Android (een nieuwe SIM krijgt
     * een nieuw nummer), de provider (land- en netwerkcode) en of het een eSIM is. "" = geen SIM, null = niet te lezen.
     * Daarnaast in {@code soort[0]} de providers en in {@code soort[1]} het aantal eSIMs (om te zeggen wat er veranderde).
     */
    static String simVingerafdruk(Context c, String[] soort) {
        try {
            if (c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
            SubscriptionManager sm = (SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) return null;
            List<SubscriptionInfo> l = sm.getActiveSubscriptionInfoList();
            List<String> delen = new ArrayList<>(), providers = new ArrayList<>();
            int esim = 0;
            if (l != null) for (SubscriptionInfo s : l) {
                String mccmnc = Build.VERSION.SDK_INT >= 29 ? s.getMccString() + "-" + s.getMncString() : s.getMcc() + "-" + s.getMnc();
                boolean e = Build.VERSION.SDK_INT >= 28 && s.isEmbedded();
                if (e) esim++;
                delen.add(s.getSubscriptionId() + "|" + mccmnc + "|" + (e ? "e" : "f"));
                providers.add(mccmnc);
            }
            Collections.sort(delen); Collections.sort(providers);
            if (soort != null && soort.length >= 2) { soort[0] = android.text.TextUtils.join(",", providers); soort[1] = String.valueOf(esim); }
            return delen.isEmpty() ? "" : Beveiliging.sha256(android.text.TextUtils.join(";", delen).getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 16);
        } catch (Throwable t) { return null; }
    }

    /**
     * Wat er veranderde, in vaste woorden: "provider" (een andere provider), "esim" (er kwam een eSIM bij), anders "sim"
     * (een andere SIM of een ander abonnement). Zuiver, getest in BeveiligingTest.
     */
    static String watVeranderde(String oudeProviders, String nieuweProviders, int oudEsim, int nieuwEsim) {
        if (nieuwEsim > oudEsim) return "esim";
        if (oudeProviders != null && nieuweProviders != null && !oudeProviders.equals(nieuweProviders)) return "provider";
        return "sim";
    }
}
