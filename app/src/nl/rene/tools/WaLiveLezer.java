package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

import java.util.List;

/**
 * WhatsApp-assistent: berichten lezen uit de meldingen van WhatsApp, en antwoorden via de antwoordknop van zo'n melding
 * (dezelfde knop die Rene in het meldingenpaneel ziet). Er gaat alleen iets weg vanuit {@link #antwoord}, en die roept
 * alleen {@link WaLiveBridge} aan, na een tik op Versturen.
 */
final class WaLiveLezer {
    private WaLiveLezer() { }

    static boolean vanWhatsApp(String pakket) { return WaLive.WA.equals(pakket) || WaLive.WA_ZAKELIJK.equals(pakket); }

    /** De chat en berichten in deze melding, of null als het geen gesprek is (een oproep, een backup, de samenvatting). */
    static WaLive.Melding lees(StatusBarNotification sbn) throws Exception {
        if (sbn == null || !vanWhatsApp(sbn.getPackageName()) || !android.os.Process.myUserHandle().equals(sbn.getUser())) return null; // een kloon of werkprofiel is een andere WhatsApp
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null || (n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT)) != 0) return null;
        Bundle e = n.extras;
        Parcelable[] rij = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (rij == null || rij.length == 0) return null; // zonder losse berichten is niet te zien wie wat zei: 's nachts uit de backup
        WaLive.Melding m = new WaLive.Melding();
        m.app = sbn.getPackageName();
        m.jid = WaLive.jid(n.getShortcutId());
        String gesprek = WaLive.naamSchoon(tekst(e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)));
        m.groep = e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) || m.jid.endsWith("@g.us") || (m.jid.isEmpty() && !gesprek.isEmpty());
        m.naam = gesprek.isEmpty() ? WaLive.naamSchoon(tekst(e.getCharSequence(Notification.EXTRA_TITLE))) : gesprek;
        android.app.Person mij = e.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
        String ander = "";
        List<Notification.MessagingStyle.Message> l = Notification.MessagingStyle.Message.getMessagesFromBundleArray(rij);
        for (Notification.MessagingStyle.Message b : l) {
            if (b == null || b.getText() == null) continue;
            android.app.Person p = b.getSenderPerson();
            boolean ik = p == null || ik(p, mij); // zonder afzender zet Android je eigen antwoord in een gesprek
            if (!ik && p.getName() != null) ander = WaLive.naamSchoon(p.getName().toString());
            m.berichten.add(WaLive.bericht(b.getTimestamp(), ik || !m.groep || p.getName() == null ? "" : p.getName().toString(), b.getText().toString(), ik));
        }
        // staat er boven een gesprek met één persoon mijn eigen naam (ik zei als laatste iets), dan heet de chat naar de ander
        if (!m.groep && gesprek.isEmpty() && mij != null && mij.getName() != null && m.naam.equals(WaLive.naamSchoon(mij.getName().toString()))) m.naam = ander;
        return m.naam.isEmpty() || m.berichten.isEmpty() ? null : m;
    }

    /** Is deze afzender Rene zelf? Op de sleutel als allebei die hebben, anders op naam. */
    private static boolean ik(android.app.Person p, android.app.Person mij) {
        if (mij == null) return false;
        if (p.getKey() != null && mij.getKey() != null) return p.getKey().equals(mij.getKey());
        return p.getName() != null && mij.getName() != null && p.getName().toString().contentEquals(mij.getName());
    }

    private static String tekst(CharSequence s) { return s == null ? "" : s.toString(); }

    /** De antwoordknop van een melding: de actie met een vrij tekstveld. */
    static Notification.Action knop(Notification n) {
        if (n == null || n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            if (a == null || a.actionIntent == null || a.getRemoteInputs() == null) continue;
            for (RemoteInput r : a.getRemoteInputs()) if (r.getAllowFreeFormInput()) return a;
        }
        return null;
    }

    /**
     * De antwoordknop bij deze chat, uit de meldingen die nu op de telefoon staan. Null als er geen is, of als er twijfel is
     * (twee meldingen die bij dezelfde chat uitkomen): dan opent Tools WhatsApp, zodat Rene ziet aan wie het gaat.
     */
    static Notification.Action knopVoor(Context c, JSONObject chat) {
        HistoryListener l = HistoryListener.inst;
        if (l == null) return null;
        Notification.Action uit = null;
        try {
            boolean opNaam = WaLive.naamUniek(c, chat);
            StatusBarNotification[] nu = l.getActiveNotifications();
            int zelfdeNaam = 0;
            for (int i = 0; nu != null && i < nu.length; i++) {
                // twee gesprekken zonder adres met deze naam: dan zegt ook het laatste bericht niet zeker genoeg wie het is
                WaLive.Melding m = lees(nu[i]);
                if (m != null && m.jid.isEmpty() && m.app.equals(chat.optString("app")) && m.groep == chat.optBoolean("groep") && WaLive.vouw(m.naam).equals(WaLive.vouw(chat.optString("naam"))) && ++zelfdeNaam > 1) return null;
                if (!past(nu[i], chat, opNaam)) continue;
                Notification.Action a = knop(nu[i].getNotification());
                if (a == null) continue;
                if (uit != null) return null;
                uit = a;
            }
        } catch (Throwable t) { App.misLog(c, "WHATSAPP", "antwoordknop zoeken", t); return null; }
        return uit;
    }

    /**
     * Hoort deze melding zeker bij deze chat? Heeft een van beide een adres, dan telt alleen het adres: Tools kent niet elke
     * naamgenoot. Hebben ze dat allebei niet, dan op naam, als er maar één chat zo heet ({@code opNaam}) en het laatste bericht dat
     * Rene in de chat ziet ook in de melding staat. Bij twijfel nee: een antwoord bij de verkeerde is niet terug te halen.
     */
    static boolean past(StatusBarNotification sbn, JSONObject chat, boolean opNaam) throws Exception {
        WaLive.Melding m = lees(sbn);
        if (m == null || !m.app.equals(chat.optString("app")) || m.groep != chat.optBoolean("groep")) return false;
        if (!m.jid.isEmpty() || !chat.optString("jid").isEmpty()) return WaLive.zelfdeAdres(chat, m.jid);
        if (!opNaam || !WaLive.vouw(m.naam).equals(WaLive.vouw(chat.optString("naam")))) return false;
        JSONObject laatst = null;
        for (JSONObject b : WaLive.lijst(chat.optJSONArray("berichten"))) if (!b.optBoolean("ik")) laatst = b;
        if (laatst != null) for (JSONObject b : m.berichten) if (WaLive.zelfde(laatst, b)) return true;
        return false;
    }

    /** Het antwoord aan WhatsApp geven via de knop van de melding. False = die is er niet (meer). */
    static boolean antwoord(Context c, JSONObject chat, String tekst) {
        Notification.Action a = knopVoor(c, chat);
        if (a == null) return false;
        try {
            RemoteInput[] velden = a.getRemoteInputs();
            Bundle in = new Bundle();
            for (RemoteInput r : velden) if (r.getAllowFreeFormInput()) in.putCharSequence(r.getResultKey(), tekst);
            Intent i = new Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            RemoteInput.addResultsToIntent(velden, i, in);
            RemoteInput.setResultsSource(i, RemoteInput.SOURCE_FREE_FORM_INPUT);
            a.actionIntent.send(c, 0, i);
            App.log(c, "WHATSAPP", "antwoord doorgegeven via de melding");
            return true;
        } catch (PendingIntent.CanceledException e) {
            App.log(c, "WHATSAPP", "de melding werkt niet meer");
            return false;
        } catch (Throwable t) { App.misLog(c, "WHATSAPP", "antwoord doorgeven", t); return false; }
    }

    /** WhatsApp openen met de tekst klaar (leeg = alleen de chat). Bij een groep of zonder nummer kiest Rene in WhatsApp de chat. */
    static Intent open(JSONObject chat, String tekst) {
        String nr = chat.optString("nr").isEmpty() ? WaLive.nummer(chat.optString("jid")) : chat.optString("nr"), app = chat.optString("app");
        Intent i;
        if (!chat.optBoolean("groep") && nr.matches("[0-9]{6,15}")) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + nr + (tekst.isEmpty() ? "" : "?text=" + Uri.encode(tekst))));
        else if (!tekst.isEmpty()) i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tekst);
        else i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        return i.setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static String nietOpen() { return Taal.T("WhatsApp kon niet geopend worden."); }
}
