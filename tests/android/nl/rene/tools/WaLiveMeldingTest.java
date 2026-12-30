package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.drawable.Icon;
import android.os.Process;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;

import java.util.List;

/** WhatsApp-assistent met echte meldingen van Android (MessagingStyle, antwoordknop) en een nagemaakte berichtendatabase. */
public final class WaLiveMeldingTest extends Toestel {
    private static final String KEES = "31600000001@s.whatsapp.net", GROEP = "120363000000000001@g.us", KNOP = "nl.rene.proef.ANTWOORD";
    private final WaLiveHaak haak = new WaLiveHaak();
    private HistoryListener luister;
    private long nu;

    @Before public void aan() throws Exception {
        nu = System.currentTimeMillis();
        WaLive.vergeet();
        WaChats.closeDb();
        WaLive.instellen(c, new JSONObject().put("aan", true));
        luister = Robolectric.setupService(HistoryListener.class);
        HistoryListener.inst = luister;
    }

    @After public void uit() { HistoryListener.inst = null; WaLive.vergeet(); WaChats.closeDb(); }

    private Notification.Builder melding(String adres, String groep, Object[]... berichten) {
        Notification.MessagingStyle s = new Notification.MessagingStyle(new Person.Builder().setName("Ik").build());
        if (groep != null) s.setConversationTitle(groep).setGroupConversation(true);
        for (Object[] b : berichten) s.addMessage((String) b[1], (Long) b[0], b[2] == null ? null : new Person.Builder().setName((String) b[2]).build());
        Notification.Builder n = new Notification.Builder(c, "chat").setSmallIcon(Icon.createWithResource(c, android.R.drawable.ic_dialog_email)).setStyle(s);
        if (adres != null) n.setShortcutId(adres);
        return n;
    }

    private Notification.Builder metKnop(Notification.Builder n, String actie) {
        PendingIntent p = PendingIntent.getBroadcast(c, actie.hashCode(), new Intent(actie).setPackage(c.getPackageName()), PendingIntent.FLAG_MUTABLE);
        return n.addAction(new Notification.Action.Builder(null, "Gelezen", p).build())
                .addAction(new Notification.Action.Builder(null, "Antwoorden", p).addRemoteInput(new RemoteInput.Builder("antwoord").setLabel("Antwoord").build()).build());
    }

    private StatusBarNotification sbn(String app, int id, Notification n) { return new StatusBarNotification(app, app, id, null, 10_000, 1, 0, n, Process.myUserHandle(), nu); }

    private static Object[] b(long t, String tekst, String van) { return new Object[]{t, tekst, van}; }

    private JSONObject enige() { assertEquals(1, WaLive.chats(c).size()); return WaLive.chats(c).values().iterator().next(); }

    @Test public void leestEenGesprekEnZietEigenAntwoorden() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 60_000, "Kom je morgen?", "Kees")).build()));
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 60_000, "Kom je morgen?", "Kees"), b(nu - 30_000, "Ja", null), b(nu - 5_000, "Mooi", "Kees")).build()));
        JSONObject x = enige();
        JSONArray l = x.getJSONArray("berichten");
        assertEquals(KEES, x.getString("jid"));
        assertEquals("Kees", x.getString("naam"));
        assertFalse(x.getBoolean("groep"));
        assertEquals(3, l.length());
        assertTrue("een bericht zonder afzender is van Rene zelf", l.getJSONObject(1).getBoolean("ik"));
        assertFalse(l.getJSONObject(2).getBoolean("ik"));
        WaLive.vergeet(); // en het staat ook op schijf
        assertEquals(3, enige().getJSONArray("berichten").length());
    }

    @Test public void leestEenGroepMetWieHetZei() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 2, melding(GROEP, "Buurt (2 berichten)", b(nu - 9_000, "Wie heeft een ladder?", "Els"), b(nu - 8_000, "Ik niet", "Bo")).build()));
        JSONObject x = enige();
        assertEquals("Buurt", x.getString("naam"));
        assertTrue(x.getBoolean("groep"));
        assertEquals("Bo", x.getJSONArray("berichten").getJSONObject(1).getString("van"));
    }

    @Test public void andereAppsSamenvattingEnUitTellenNiet() throws Exception {
        haak.melding(c, sbn("com.example.chat", 1, melding(KEES, null, b(nu, "x", "Kees")).build()));
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu, "x", "Kees")).setGroup("g").setGroupSummary(true).build()));
        haak.melding(c, sbn(WaLive.WA, 1, new Notification.Builder(c, "x").setSmallIcon(Icon.createWithResource(c, android.R.drawable.ic_dialog_email)).setContentTitle("Backup").setContentText("bezig").build()));
        WaLive.instellen(c, new JSONObject().put("groepen", false));
        haak.melding(c, sbn(WaLive.WA, 2, melding(GROEP, "Buurt", b(nu, "x", "Els")).build()));
        WaLive.instellen(c, new JSONObject().put("aan", false));
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu, "x", "Kees")).build()));
        assertEquals(0, WaLive.chats(c).size());
    }

    @Test public void nietVolgenWistEnLeestNietMeer() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "geheimpje", "Kees")).build()));
        String id = enige().getString("id");
        WaLive.volg(c, id, false);
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu, "nog iets", "Kees")).build()));
        assertEquals(0, enige().getJSONArray("berichten").length());
        assertFalse(TekstBestand.lees(new java.io.File(WaLive.map(c), id + ".json"), false).contains("geheimpje"));
    }

    @Test public void antwoordGaatViaDeKnopVanDieChat() throws Exception {
        StatusBarNotification kees = sbn(WaLive.WA, 1, metKnop(melding(KEES, null, b(nu, "Kom je?", "Kees")), KNOP + ".KEES").build());
        StatusBarNotification els = sbn(WaLive.WA, 2, metKnop(melding("31600000002@s.whatsapp.net", null, b(nu, "Hoi", "Els")), KNOP + ".ELS").build());
        haak.melding(c, kees);
        haak.melding(c, els);
        shadowOf(luister).addActiveNotification(kees);
        shadowOf(luister).addActiveNotification(els);
        JSONObject x = null;
        for (JSONObject y : WaLive.chats(c).values()) if ("Els".equals(y.optString("naam"))) x = y;
        assertNotNull(WaLiveLezer.knopVoor(c, x));
        assertTrue(WaLiveLezer.antwoord(c, x, "Hoi Els"));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        List<Intent> uit = shadowOf((android.app.Application) c).getBroadcastIntents();
        assertEquals(1, uit.size());
        assertEquals(KNOP + ".ELS", uit.get(0).getAction());
        assertEquals("Hoi Els", String.valueOf(RemoteInput.getResultsFromIntent(uit.get(0)).getCharSequence("antwoord")));
    }

    @Test public void bijTwijfelOfZonderMeldingNietVanzelf() throws Exception {
        // twee mensen met dezelfde naam, zonder adres in de melding: geen gok
        StatusBarNotification een = sbn(WaLive.WA, 1, metKnop(melding(null, null, b(nu, "Hoi", "Kees")), KNOP + ".1").build());
        StatusBarNotification twee = sbn(WaLive.WA, 2, metKnop(melding(null, null, b(nu, "Hoi", "Kees")), KNOP + ".2").build());
        haak.melding(c, een);
        assertNull("geen melding meer", WaLiveLezer.knopVoor(c, enige()));
        shadowOf(luister).addActiveNotification(een);
        assertNotNull(WaLiveLezer.knopVoor(c, enige()));
        assertNull("het laatste bericht in beeld staat niet in de melding", WaLiveLezer.knopVoor(c, new JSONObject(enige().toString()).put("berichten", new JSONArray().put(WaLive.bericht(nu, "", "Iets anders", false)))));
        shadowOf(luister).addActiveNotification(twee);
        assertNull("twee meldingen passen", WaLiveLezer.knopVoor(c, enige()));
        assertFalse(WaLiveLezer.antwoord(c, enige(), "x"));
        assertTrue(shadowOf((android.app.Application) c).getBroadcastIntents().isEmpty());
        // een chat met een ander adres dan de melding, maar dezelfde naam
        JSONObject ander = WaLive.nieuweChat(WaLive.WA, KEES, "Bo", false);
        assertFalse(WaLiveLezer.past(sbn(WaLive.WA, 3, melding("31600000002@s.whatsapp.net", null, b(nu, "x", "Bo")).build()), ander, true));
    }

    @Test public void whatsappOpenenMetDeTekstKlaar() throws Exception {
        Intent i = WaLiveLezer.open(WaLive.nieuweChat(WaLive.WA, KEES, "Kees", false), "Ja & tot zo?");
        assertEquals("https://wa.me/31600000001?text=Ja%20%26%20tot%20zo%3F", i.getDataString());
        assertEquals(WaLive.WA, i.getPackage());
        i = WaLiveLezer.open(WaLive.nieuweChat(WaLive.WA_ZAKELIJK, GROEP, "Buurt", true), "Hoi");
        assertEquals(Intent.ACTION_SEND, i.getAction());
        assertEquals("Hoi", i.getStringExtra(Intent.EXTRA_TEXT));
        assertEquals(WaLive.WA_ZAKELIJK, i.getPackage());
    }

    private void database(boolean slot) {
        SQLiteDatabase d = SQLiteDatabase.openOrCreateDatabase(WaChats.dbFile(c), null);
        d.execSQL("CREATE TABLE jid (_id INTEGER PRIMARY KEY, user TEXT, server TEXT)");
        d.execSQL("CREATE TABLE jid_map (lid_row_id INTEGER, jid_row_id INTEGER)");
        d.execSQL("CREATE TABLE chat (_id INTEGER PRIMARY KEY, jid_row_id INTEGER, subject TEXT" + (slot ? ", chat_lock INTEGER" : "") + ")");
        d.execSQL("CREATE TABLE message (_id INTEGER PRIMARY KEY, chat_row_id INTEGER, from_me INTEGER, timestamp INTEGER, message_type INTEGER, text_data TEXT, sender_jid_row_id INTEGER)");
        d.execSQL("INSERT INTO jid VALUES (1,'31600000001','s.whatsapp.net'),(2,'120363000000000001','g.us'),(3,'99887766','lid'),(4,'31600000004','s.whatsapp.net'),(5,'120363000000000009','newsletter'),(6,'31600000006','s.whatsapp.net')");
        d.execSQL("INSERT INTO jid_map VALUES (3,4)");
        for (int i = 1; i <= 5; i++) d.execSQL("INSERT INTO chat VALUES (" + i + "," + (i == 4 ? 5 : i == 5 ? 6 : i) + "," + (i == 2 ? "'Buurt'" : "NULL") + (slot ? "," + (i == 5 ? 1 : 0) : "") + ")");
        long u = 3_600_000L;
        Object[][] m = {{1, 0, nu - 30 * WaLive.DAG, 0, "heel oud"}, {1, 0, nu - 5 * u, 0, "Kom je?"}, {1, 1, nu - 4 * u, 0, "Ja"}, {2, 0, nu - 3 * u, 1, null}, {3, 0, nu - 2 * u, 0, "Via een lid"}, {4, 0, nu - u, 0, "Kanaal"}, {5, 0, nu - 6 * u, 0, "Op slot"}};
        for (Object[] x : m) d.execSQL("INSERT INTO message (chat_row_id,from_me,timestamp,message_type,text_data,sender_jid_row_id) VALUES (?,?,?,?,?,?)", new Object[]{x[0], x[1], x[2], x[3], x[4], (Integer) x[1] == 1 ? 0 : 1});
        d.close();
    }

    @Test public void vultAanUitDeBackup() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 5 * 3_600_000L, "Kom je?", "Kees"), b(nu - 1000, "Ben je er al?", "Kees")).build()));
        haak.melding(c, sbn(WaLive.WA, 3, melding("99887766@lid", null, b(nu - 900, "Hoi", "Bo")).build()));
        database(true);
        haak.chatsLeesbaar(c);
        assertEquals("Kees, Buurt en Bo; geen kanaal en geen chat op slot", 3, WaLive.chats(c).size());
        for (JSONObject x : WaLive.chats(c).values()) {
            JSONArray l = x.getJSONArray("berichten");
            if (x.getString("naam").equals("Kees")) {
                assertEquals("Kom je? · Ja · Ben je er al?", 3, l.length());
                assertTrue(l.getJSONObject(1).getBoolean("ik"));
            } else if (x.getBoolean("groep")) {
                assertEquals("📷 Foto", l.getJSONObject(0).getString("tekst"));
                assertTrue(l.getJSONObject(0).getString("van").contains("600000001") || !l.getJSONObject(0).getString("van").isEmpty());
            } else {
                assertEquals("het adres zonder nummer hoort bij dezelfde chat", 2, l.length());
                assertEquals("31600000004", x.getString("nr"));
                assertTrue(WaLiveLezer.open(x, "").getDataString().startsWith("https://wa.me/31600000004"));
            }
        }
        assertEquals("nog een keer verandert niets", 0, WaLive.uitBackup(c));
    }

    @Test public void backupZonderKolomVoorSlot() throws Exception {
        database(false);
        haak.chatsLeesbaar(c);
        assertEquals(4, WaLive.chats(c).size());
    }

    @Test public void naarSignalenEnWeerWegNaEenAntwoord() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "Kom je morgen?", "Kees")).build()));
        String id = enige().getString("id");
        WaLiveAi.bewaar(c, id, new JSONObject().put("samenvatting", "Kees vraagt of je komt.").put("wacht", true).put("vraag", "Of je komt").put("concept", "Ja").put("punten", new JSONArray()), nu - 9_000, nu);
        WaLive.signalenZet(c, true);
        WaLive.naarSignalen(c);
        JSONArray items = Signalen.items(c);
        assertEquals(1, items.length());
        assertEquals("walive:" + id, items.getJSONObject(0).getString("open"));
        assertFalse("de eerste keer is geen oud nieuws", items.getJSONObject(0).optBoolean("eerste"));
        WaLive.ikZei(c, id, "Ja, tot morgen");
        assertEquals("klaar", Signalen.items(c).getJSONObject(0).getString("status"));
        assertFalse(WaLive.wacht(enige()));
    }

    /** Een andere naamgenoot dan die van de melding: het antwoord mag er niet heen. */
    @Test public void naamgenootKrijgtNooitHetAntwoord() throws Exception {
        WaLive.bewaar(c, WaLive.nieuweChat(WaLive.WA, KEES, "Kees", false));
        JSONObject ander = WaLive.nieuweChat(WaLive.WA, "31600000002@s.whatsapp.net", "Kees", false);
        WaLive.bewaar(c, ander);
        StatusBarNotification s = sbn(WaLive.WA, 1, metKnop(melding(null, null, b(nu, "Hoi", "Kees")), KNOP + ".KEES").build());
        shadowOf(luister).addActiveNotification(s);
        assertNull(WaLiveLezer.knopVoor(c, ander));
        assertFalse(WaLiveLezer.antwoord(c, ander, "voor de andere Kees"));
        assertTrue(shadowOf((android.app.Application) c).getBroadcastIntents().isEmpty());
        haak.melding(c, s);
        haak.melding(c, s);
        assertEquals("een losse chat erbij, niet bij een van beide", 3, WaLive.chats(c).size());
        assertEquals(0, ander.getJSONArray("berichten").length());
    }

    @Test public void eenLosseChatKrijgtNaEenAdresGeenBerichtenVanEenNaamgenoot() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu - 5000, "Hoi", "Kees")).build()));
        String id = enige().getString("id");
        WaLive.bewaar(c, enige().put("jid", KEES));
        WaLive.bewaar(c, WaLive.nieuweChat(WaLive.WA, "31600000002@s.whatsapp.net", "Kees", false));
        haak.melding(c, sbn(WaLive.WA, 2, melding(null, null, b(nu, "Van wie ben ik?", "Kees")).build()));
        assertEquals(1, WaLive.chats(c).get(id).getJSONArray("berichten").length());
        assertEquals(3, WaLive.chats(c).size());
    }

    @Test public void eigenBerichtMetAfzenderIsVanMij() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 5000, "Kom je?", "Kees"), b(nu, "Ja", "Ik")).build()));
        JSONObject x = enige();
        assertEquals("Kees", x.getString("naam"));
        assertTrue(x.getJSONArray("berichten").getJSONObject(1).getBoolean("ik"));
    }

    @Test public void eenKloonVanWhatsAppTeltNiet() throws Exception {
        Notification n = melding(KEES, null, b(nu, "x", "Kees")).build();
        assertNull(WaLiveLezer.lees(new StatusBarNotification(WaLive.WA, WaLive.WA, 1, null, 1_010_000, 1, 0, n, android.os.UserHandle.getUserHandleForUid(1_010_000), nu)));
    }

    @Test public void eenNieuweNaamKomtMee() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 5000, "Hoi", "+31 6 00000001")).build()));
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu, "Ben je er?", "Kees")).build()));
        assertEquals("Kees", enige().getString("naam"));
    }

    @Test public void tweeKeerHetzelfdeAntwoordTelt() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9000, "Kom je?", "Kees")).build()));
        String id = enige().getString("id");
        WaLive.ikZei(c, id, "Ja");
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu + 10, "Echt?", "Kees")).build()));
        WaLive.ikZei(c, id, "Ja");
        JSONArray l = enige().getJSONArray("berichten");
        assertEquals(4, l.length());
        assertTrue(l.getJSONObject(3).getBoolean("ik"));
    }

    private void metSignaal(String id) throws Exception {
        WaLiveAi.bewaar(c, id, new JSONObject().put("samenvatting", "geheimpje").put("wacht", true).put("vraag", "Of je komt").put("concept", "Ja").put("punten", new JSONArray()), nu - 9_000, nu);
        WaLive.signalenZet(c, true);
        WaLive.naarSignalen(c);
        assertEquals(1, Signalen.items(c).length());
    }

    @Test public void nietLezenEnWissenHalenHetOokUitSignalen() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "Kom je?", "Kees")).build()));
        String id = enige().getString("id");
        metSignaal(id);
        WaLive.volg(c, id, false);
        assertEquals(0, Signalen.items(c).length());
        haak.melding(c, sbn(WaLive.WA, 2, melding("31600000002@s.whatsapp.net", null, b(nu - 9_000, "Hoi?", "Els")).build()));
        for (JSONObject x : WaLive.chats(c).values()) if ("Els".equals(x.getString("naam"))) id = x.getString("id");
        metSignaal(id);
        WaLive.wis(c);
        assertEquals(0, Signalen.items(c).length());
        assertEquals("dat Kees niet gelezen wordt, blijft onthouden", "Kees", enige().getString("naam"));
        assertFalse(enige().getBoolean("volgt"));
        WaLive.vergeet();
        assertEquals(1, WaLive.chats(c).size());
    }

    @Test public void intussenBeantwoordBlijftNietInSignalenStaan() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "Kom je?", "Kees")).build()));
        String id = enige().getString("id");
        metSignaal(id);
        JSONArray items = Signalen.items(c);
        WaLive.ikZei(c, id, "Ja");
        items.getJSONObject(0).put("status", "nieuw"); // alsof de scan het er net na het antwoord nog bij zette
        Signalen.bewaarItems(c, items);
        WaLive.gelijk(c);
        assertEquals("klaar", Signalen.items(c).getJSONObject(0).getString("status"));
    }

    @Test public void metOfZonderNummerIsDezelfdeChat() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 3, melding("99887766@lid", null, b(nu - 900, "Hoi", "Bo")).build()));
        database(true);
        WaLive.uitBackup(c);
        int n = WaLive.chats(c).size();
        // dezelfde persoon meldt zich nu met het nummer in plaats van het adres zonder nummer
        haak.melding(c, sbn(WaLive.WA, 3, melding("31600000004@s.whatsapp.net", null, b(nu, "Nog iets", "Bo")).build()));
        assertEquals(n, WaLive.chats(c).size());
    }

    /** Tools kent maar één Kees (de ander is al lang stil), en de melding noemt geen adres: niet via de knop, en niet in zijn chat. */
    @Test public void naamgenootDieToolsNietKent() throws Exception {
        SQLiteDatabase d;
        database(false);
        d = SQLiteDatabase.openDatabase(WaChats.dbFile(c).getPath(), null, SQLiteDatabase.OPEN_READWRITE);
        d.execSQL("UPDATE chat SET subject='Kees' WHERE _id IN (1,5)");
        d.execSQL("UPDATE message SET timestamp=" + (nu - 90 * WaLive.DAG) + " WHERE chat_row_id=5");
        d.close();
        WaLive.uitBackup(c);
        JSONObject kees = null;
        for (JSONObject x : WaLive.chats(c).values()) if ("Kees".equals(x.getString("naam"))) { assertNull("maar één Kees bekend", kees); kees = x; }
        StatusBarNotification s = sbn(WaLive.WA, 1, metKnop(melding(null, null, b(nu, "Hoi van de ander", "Kees")), KNOP + ".ANDER").build());
        shadowOf(luister).addActiveNotification(s);
        haak.melding(c, s);
        assertFalse(kees.toString().contains("Hoi van de ander"));
        assertFalse(WaLiveLezer.antwoord(c, kees, "voor Kees"));
        assertTrue(shadowOf((android.app.Application) c).getBroadcastIntents().isEmpty());
        // ook zonder dat de backup het weet gaat er nooit iets via een melding zonder adres naar een chat met een adres
        WaLive.prefs(c).edit().remove("dubbel").commit();
        assertFalse(WaLiveLezer.past(s, kees, true));
    }

    @Test public void misluktLaatStaanWieErWacht() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "Kom je?", "Kees")).build()));
        String id = enige().getString("id");
        metSignaal(id);
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu, "?", "Kees")).build()));
        WaLiveAi.misluk(c, id, nu, false);
        assertTrue("wacht nog steeds", WaLive.wacht(enige()));
        assertEquals("nieuw", Signalen.items(c).getJSONObject(0).optString("status", "nieuw"));
        assertEquals("nog een keer proberen", 1, WaLiveAi.wachtrij(c, false).size());
        WaLiveAi.misluk(c, id, nu, false);
        assertEquals("daarna vanzelf niet meer", 0, WaLiveAi.wachtrij(c, false).size());
        assertEquals("wel als Rene erom vraagt", 1, WaLiveAi.wachtrij(c, true).size());
        assertTrue(WaLive.kort(c).getJSONObject(0).getBoolean("mislukt"));
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu + 5_000, "Hallo?", "Kees")).build()));
        assertEquals("iets nieuws: weer proberen", 1, WaLiveAi.wachtrij(c, false).size());
        WaLiveAi.misluk(c, id, nu + 5_000, true);
        assertEquals("duurde het te lang, dan niet nog eens", 0, WaLiveAi.wachtrij(c, false).size());
    }

    private JSONObject[] tweeAdressen() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding("99887766@lid", null, b(nu - 900, "geheim A", "Bo")).build()));
        haak.melding(c, sbn(WaLive.WA, 2, melding("31600000004@s.whatsapp.net", null, b(nu - 800, "geheim B", "Bo")).build()));
        assertEquals(2, WaLive.chats(c).size());
        return WaLive.chats(c).values().toArray(new JSONObject[0]);
    }

    private JSONObject bo() { JSONObject uit = null; for (JSONObject x : WaLive.chats(c).values()) if ("Bo".equals(x.optString("naam"))) { assertNull("één Bo", uit); uit = x; } return uit; }

    @Test public void samenvoegenBewaartTakenEnBerichten() throws Exception {
        for (JSONObject x : tweeAdressen()) WaLive.bewaar(c, x.put("punten", new JSONArray().put(new JSONObject().put("id", "p" + x.getString("jid").charAt(0)).put("soort", "taak").put("wat", "Iets").put("dag", "").put("t", nu).put("st", "open"))));
        database(false);
        WaLive.uitBackup(c);
        WaLive.vergeet();
        assertEquals(2, bo().getJSONArray("punten").length());
        assertTrue(bo().toString().contains("geheim A") && bo().toString().contains("geheim B"));
    }

    @Test public void samenvoegenMetEenChatDieNietGelezenWordt() throws Exception {
        for (int i = 0; i < 2; i++) {
            WaLive.wis(c); WaLive.vergeet();
            for (JSONObject x : WaLive.chats(c).values().toArray(new JSONObject[0])) WaLive.weg(c, x.getString("id"));
            JSONObject[] l = tweeAdressen();
            WaLive.volg(c, l[i].getString("id"), false);
            if (i == 0) database(false);
            WaLive.uitBackup(c);
            WaLive.vergeet();
            assertFalse(bo().getBoolean("volgt"));
            assertFalse("er blijft niets van bewaard", bo().toString().contains("geheim"));
        }
    }

    @Test public void eenGroepslidDatAndersHeetGeeftGeenDubbeleBerichten() throws Exception {
        Notification n = melding(GROEP, "Buurt", b(nu - 3 * 3_600_000L, "Wie heeft er een ladder?", "Els")).build();
        haak.melding(c, sbn(WaLive.WA, 1, n));
        JSONObject x = enige();
        WaLive.vulAan(x, java.util.Collections.singletonList(WaLive.bericht(nu - 3 * 3_600_000L, "+31600000006", "Wie heeft er een ladder?", false)), nu);
        haak.melding(c, sbn(WaLive.WA, 1, n));
        assertEquals(1, enige().getJSONArray("berichten").length());
        assertEquals("Els", enige().getJSONArray("berichten").getJSONObject(0).getString("van"));
    }

    private void naamgenoten(String naam) throws Exception { // twee oude chats met deze naam in de backup, geen van beide hier bekend
        database(false);
        SQLiteDatabase d = SQLiteDatabase.openDatabase(WaChats.dbFile(c).getPath(), null, SQLiteDatabase.OPEN_READWRITE);
        d.execSQL("UPDATE chat SET subject='" + naam + "' WHERE _id IN (1,5)");
        d.execSQL("UPDATE message SET timestamp=" + (nu - 90 * WaLive.DAG) + " WHERE chat_row_id IN (1,5)");
        d.close();
        WaLive.uitBackup(c);
    }

    private JSONObject met(String naam, String adres) { for (JSONObject x : WaLive.chats(c).values()) if (naam.equals(x.optString("naam")) && adres.equals(x.optString("jid"))) return x; return null; }

    @Test public void naamDieVakerVoorkomtKrijgtGeenAntwoordOpNaam() throws Exception {
        naamgenoten("Kees");
        StatusBarNotification a = sbn(WaLive.WA, 1, melding(null, null, b(nu - 1000, "Van A", "Kees")).build()), z = sbn(WaLive.WA, 2, metKnop(melding(null, null, b(nu, "Van B", "Kees")), KNOP + ".B").build());
        haak.melding(c, a);
        haak.melding(c, z);
        shadowOf(luister).addActiveNotification(z);
        assertNull(WaLiveLezer.knopVoor(c, met("Kees", "")));
        // zonder backup weet Tools het niet, maar twee meldingen met die naam zijn genoeg twijfel
        WaLive.prefs(c).edit().remove("dubbel").commit();
        assertNotNull(WaLiveLezer.knopVoor(c, met("Kees", "")));
        shadowOf(luister).addActiveNotification(a);
        assertNull(WaLiveLezer.knopVoor(c, met("Kees", "")));
    }

    @Test public void losseChatKrijgtNietHetAdresVanEenNaamgenoot() throws Exception {
        naamgenoten("Kees");
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu - 1000, "Van A", "Kees")).build()));
        haak.melding(c, sbn(WaLive.WA, 2, melding("31600000002@s.whatsapp.net", null, b(nu, "Van B", "Kees")).build()));
        assertFalse(met("Kees", "31600000002@s.whatsapp.net").toString().contains("Van A"));
        assertFalse(met("Kees", "").toString().contains("Van B"));
    }

    @Test public void nietLezenGeldtOokVoorEenBerichtZonderAdres() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 5000, "Hoi", "Kees")).build()));
        WaLive.volg(c, enige().getString("id"), false);
        naamgenoten("Kees");
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu, "geheimpje", "Kees")).build()));
        assertFalse(WaLive.chats(c).toString().contains("geheimpje"));
    }

    @Test public void tweeLedenZeggenTegelijkHetzelfde() throws Exception {
        for (int i = 0; i < 2; i++) haak.melding(c, sbn(WaLive.WA, 1, melding(GROEP, "Buurt", b(nu - 5000, "Wie komt er?", "Els"), b(nu - 1000, "Ik!", "Bo"), b(nu - 500, "Ik!", "Jan")).build()));
        assertEquals(3, enige().getJSONArray("berichten").length());
    }

    @Test public void opruimenHaaltHetOokUitSignalen() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(KEES, null, b(nu - 9_000, "Kom je?", "Kees")).build()));
        metSignaal(enige().getString("id"));
        enige().getJSONArray("berichten").getJSONObject(0).put("t", nu - 40 * WaLive.DAG);
        WaLive.ruimOp(c);
        assertEquals(0, WaLive.chats(c).size());
        assertEquals(0, Signalen.items(c).length());
    }

    @Test public void ietsNieuwsInEenChatZonderAdresEerstBekijken() throws Exception {
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu - 5000, "Van A", "Kees")).build()));
        assertFalse(WaLive.nieuwerDan(enige(), String.valueOf(nu - 5000)));
        haak.melding(c, sbn(WaLive.WA, 2, melding(null, null, b(nu, "Van B", "Kees")).build()));
        assertTrue(WaLive.nieuwerDan(enige(), String.valueOf(nu - 5000)));
        assertTrue("onbekend wat er in beeld was", WaLive.nieuwerDan(enige(), "undefined"));
        assertFalse("met een adres is het zeker dezelfde", WaLive.nieuwerDan(new JSONObject(enige().toString()).put("jid", KEES), "0|" + KEES));
        assertTrue("het adres kwam er onder het typen bij: dat kan van een ander zijn", WaLive.nieuwerDan(new JSONObject(enige().toString()).put("jid", KEES), (nu - 5000) + "|"));
        assertTrue("ook zonder nieuwer bericht", WaLive.nieuwerDan(new JSONObject(enige().toString()).put("jid", KEES), nu + "|"));
    }

    @Test public void nietLezenNeemtDeLosseChatMee() throws Exception {
        JSONObject een = WaLive.nieuweChat(WaLive.WA, KEES, "Kees", false);
        WaLive.bewaar(c, een);
        WaLive.bewaar(c, WaLive.nieuweChat(WaLive.WA, "31600000002@s.whatsapp.net", "Kees", false));
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu - 5000, "geheim een", "Kees")).build()));
        WaLive.volg(c, een.getString("id"), false);
        haak.melding(c, sbn(WaLive.WA, 1, melding(null, null, b(nu, "geheim twee", "Kees")).build()));
        assertFalse(WaLive.chats(c).toString().contains("geheim"));
    }
}
