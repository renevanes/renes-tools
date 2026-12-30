package nl.rene.tools;

import nl.rene.kern.Regio;
import nl.rene.kern.Taal;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * WhatsApp-assistent: je eigen WhatsApp-gesprekken van de afgelopen dagen, live gelezen uit de meldingen
 * ({@link WaLiveLezer}) en 's nachts aangevuld uit de leesbare WhatsApp-backup ({@link WaChats#recent}). Het taalmodel
 * op de telefoon ({@link WaLiveAi}) maakt er per chat een samenvatting van en zegt of er op antwoord gewacht wordt.
 * Keuze van Rene (30-12-2026, kaart): geen gekoppeld apparaat (niet officieel, kans op een geblokkeerd account).
 *
 * Eén bestand per chat in walive/. Alles blijft op de telefoon; in het logboek (soort WHATSAPP) alleen aantallen en
 * vaste woorden. De functies zonder Context zijn zuiver (WaLiveTest).
 */
final class WaLive {
    static final String DIR = "walive", PREFS = "walive", WA = "com.whatsapp", WA_ZAKELIJK = "com.whatsapp.w4b";
    static final int MAX_CHATS = 150, MAX_BERICHTEN = 200, MAX_TEKST = 4000, MAX_PUNTEN = 40;
    static final long MIN = 60_000L, DAG = 86_400_000L;
    /** Na hoeveel minuten nieuwe berichten geanalyseerd worden (0 = alleen als Rene erom vraagt), en hoeveel dagen bewaren. */
    static final int[] BUNDEL = {0, 1, 5, 15, 60}, BEWAAR = {2, 7, 14, 30};

    private WaLive() { }

    static final class Fout extends Exception { Fout(String nl) { super(nl); } }

    // ---------------------------------------------------------------- instellingen

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static boolean aan(Context c) { return prefs(c).getBoolean("aan", false) && !ModuleHaak.play(c) && Modules.aan(c, "walive"); }

    static int uit(int[] keuzes, int v, int anders) { for (int k : keuzes) if (k == v) return v; return anders; }

    static JSONObject inst(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        return new JSONObject().put("aan", p.getBoolean("aan", false)).put("groepen", p.getBoolean("groepen", true))
                .put("bundel", uit(BUNDEL, p.getInt("bundel", 5), 5)).put("laden", p.getBoolean("laden", false))
                .put("bewaar", uit(BEWAAR, p.getInt("bewaar", 7), 7));
    }

    /** Alleen de velden die in {@code in} staan veranderen. */
    static void instellen(Context c, JSONObject in) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : new String[]{"aan", "groepen", "laden"}) if (in.has(k)) e.putBoolean(k, in.optBoolean(k));
        if (in.has("bundel")) e.putInt("bundel", uit(BUNDEL, in.optInt("bundel"), 5));
        if (in.has("bewaar")) e.putInt("bewaar", uit(BEWAAR, in.optInt("bewaar"), 7));
        e.apply();
    }

    // ---------------------------------------------------------------- een chat (zuiver)

    static String vouw(String s) { return HistoryText.fold(s == null ? "" : s).replaceAll("\\s+", " ").trim(); }

    static JSONObject bericht(long t, String van, String tekst, boolean ik) throws Exception {
        return new JSONObject().put("t", t).put("van", ik ? "" : regel(van, 120)).put("tekst", HistoryText.clean(tekst, MAX_TEKST).trim()).put("ik", ik);
    }

    static JSONObject nieuweChat(String app, String jid, String naam, boolean groep) throws Exception {
        String sleutel = app + "|" + (groep ? "g" : "p") + "|" + (jid.isEmpty() ? "n:" + vouw(naam) : jid);
        return new JSONObject().put("format", 1).put("id", "c" + Signalen.itemId(sleutel).substring(1)).put("app", app).put("jid", jid).put("naam", naam)
                .put("groep", groep).put("volgt", true).put("klaarTot", 0).put("berichten", new JSONArray()).put("punten", new JSONArray());
    }

    /** Een id zoals {@link #nieuweChat} het maakt: het is ook de bestandsnaam, dus nooit iets anders. */
    static boolean idOk(String id) { return id != null && id.matches("c[0-9a-f]{16}"); }

    /**
     * De chat die bij deze melding of deze chat uit de backup hoort: eerst op het WhatsApp-adres, anders op naam. Twee
     * chats met dezelfde naam en een ander adres zijn verschillende chats. Heet er meer dan één chat zo, dan geen (liever
     * een chat erbij dan een bericht, of een antwoord, bij de verkeerde).
     */
    static JSONObject zoek(Collection<JSONObject> chats, String app, String jid, String naam, boolean groep) {
        for (JSONObject c : chats) if (app.equals(c.optString("app")) && groep == c.optBoolean("groep") && zelfdeAdres(c, jid)) return c;
        JSONObject c = enigeMetNaam(chats, app, naam, groep);
        return c == null || (!jid.isEmpty() && !c.optString("jid").isEmpty()) ? null : c;
    }

    /** Is dit een adres van deze chat? Een chat heeft er soms twee: met het nummer, en een zonder nummer ("lid"). */
    static boolean zelfdeAdres(JSONObject c, String jid) {
        if (jid.isEmpty()) return false;
        return jid.equals(c.optString("jid")) || jid.equals(c.optString("lid")) || (!nummer(jid).isEmpty() && nummer(jid).equals(c.optString("nr")));
    }

    /** De chat met deze naam, of null als er geen is of als er meer zo heten (dan zegt een naam niet wie het is). */
    static JSONObject enigeMetNaam(Collection<JSONObject> chats, String app, String naam, boolean groep) {
        JSONObject uit = null;
        String v = vouw(naam);
        for (JSONObject c : chats) {
            if (v.isEmpty() || !app.equals(c.optString("app")) || groep != c.optBoolean("groep") || !v.equals(vouw(c.optString("naam")))) continue;
            if (uit != null) return null;
            uit = c;
        }
        return uit;
    }

    /** Heet er in WhatsApp op deze telefoon maar één gesprek zo? Alleen dan mag een antwoord op naam. */
    static synchronized boolean naamUniek(Context c, JSONObject chat) {
        return !vaker(c, chat.optBoolean("groep"), chat.optString("naam")) && enigeMetNaam(chats(c).values(), chat.optString("app"), chat.optString("naam"), chat.optBoolean("groep")) != null;
    }

    /** Staat dit bericht er al? WhatsApp zet bij elke nieuwe melding de vorige berichten er weer bij. */
    static boolean zelfde(JSONObject a, JSONObject b) {
        if (a.optBoolean("ik") != b.optBoolean("ik") || !a.optString("tekst").equals(b.optString("tekst"))) return false;
        long d = Math.abs(a.optLong("t") - b.optLong("t"));
        // een eigen antwoord noteert Tools op het moment van versturen; WhatsApp geeft het even later een eigen tijd
        if (a.optBoolean("ik")) return d <= 2 * MIN;
        // dezelfde vraag even later nog eens is een nieuw bericht; in een groep kan een afzender in de backup anders heten dan in de melding
        return d <= (a.optString("van").equals(b.optString("van")) ? 2000L : 1000L);
    }

    /** Berichten toevoegen op volgorde van tijd, zonder dubbele. Geeft hoeveel er echt bij kwamen. */
    static int voegToe(JSONObject chat, List<JSONObject> nieuw) throws Exception {
        List<JSONObject> l = lijst(chat.optJSONArray("berichten"));
        int n = 0;
        Set<JSONObject> al = eigen();
        for (JSONObject b : nieuw) {
            if (b.optString("tekst").isEmpty() || b.optLong("t") <= 0 || paar(l, b, al) != null) continue;
            opTijd(l, b);
            al.add(b);
            n++;
        }
        if (n > 0) chat.put("berichten", naar(l, MAX_BERICHTEN));
        return n;
    }

    private static Set<JSONObject> eigen() { return java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()); }

    /** Het bericht dat hetzelfde is, elk hooguit één keer ({@code al}): zeggen twee groepsleden tegelijk "Ik!", dan zijn dat er twee. */
    private static JSONObject paar(List<JSONObject> l, JSONObject b, Set<JSONObject> al) {
        JSONObject uit = null;
        long best = Long.MAX_VALUE;
        for (JSONObject x : l) {
            if (al.contains(x) || !zelfde(x, b)) continue;
            long d = Math.abs(x.optLong("t") - b.optLong("t")) + (x.optString("van").equals(b.optString("van")) ? 0 : 10_000L);
            if (d < best) { best = d; uit = x; }
        }
        if (uit != null) al.add(uit);
        return uit;
    }

    private static void opTijd(List<JSONObject> l, JSONObject b) {
        int plek = l.size();
        while (plek > 0 && l.get(plek - 1).optLong("t") > b.optLong("t")) plek--;
        l.add(plek, b);
    }

    /**
     * Aanvullen uit de backup: tot en met {@code tot} (het laatste bericht in de backup) is de backup volledig, dus die
     * vervangt wat live gelezen was. Wat daarna live binnenkwam blijft staan. Geeft of er iets veranderde.
     */
    static boolean vulAan(JSONObject chat, List<JSONObject> uitBackup, long tot) throws Exception {
        String was = String.valueOf(chat.optJSONArray("berichten"));
        List<JSONObject> l = new ArrayList<>(), live = lijst(chat.optJSONArray("berichten"));
        Set<JSONObject> al = eigen();
        for (JSONObject b : uitBackup) {
            if (b.optString("tekst").isEmpty() || b.optLong("t") <= 0) continue;
            // de tijd van de melding blijft: anders lijkt een al gelezen of afgehandeld bericht na de backup weer nieuw
            JSONObject x = b.optBoolean("ik") ? null : paar(live, b, al);
            if (x != null) b.put("t", x.optLong("t")).put("van", x.optString("van"));
            l.add(b);
        }
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.optLong("t"), y.optLong("t")));
        chat.put("berichten", naar(l, MAX_BERICHTEN));
        List<JSONObject> na = new ArrayList<>();
        for (JSONObject b : live) if (b.optLong("t") > tot) na.add(b);
        voegToe(chat, na);
        return !was.equals(String.valueOf(chat.optJSONArray("berichten")));
    }

    static List<JSONObject> lijst(JSONArray a) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) l.add(o); }
        return l;
    }

    /** De laatste {@code max} als JSON. */
    private static JSONArray naar(List<JSONObject> l, int max) {
        JSONArray a = new JSONArray();
        for (int i = Math.max(0, l.size() - max); i < l.size(); i++) a.put(l.get(i));
        return a;
    }

    /** Het tijdstip van het laatste bericht: van mij, van een ander, of (null) van wie dan ook. */
    static long laatste(JSONObject chat, Boolean ik) {
        JSONArray a = chat.optJSONArray("berichten");
        for (int i = a == null ? -1 : a.length() - 1; i >= 0; i--) {
            JSONObject b = a.optJSONObject(i);
            if (b != null && (ik == null || ik == b.optBoolean("ik"))) return b.optLong("t");
        }
        return 0;
    }

    /**
     * Is de chat veranderd sinds {@code gezien} ("millis|adres", zoals hij was toen Rene aan het antwoord begon)? Heeft hij een adres, dan
     * telt alleen of dat toen hetzelfde was; zonder adres of er iets bij kwam. Het kan anders van een naamgenoot zijn.
     */
    static boolean nieuwerDan(JSONObject chat, String gezien) {
        String[] s = (gezien == null ? "" : gezien).split("\\|", 2);
        String jid = chat.optString("jid");
        if (!jid.isEmpty()) return s.length != 2 || !jid.equals(s[1]);
        long g = 0;
        try { g = Long.parseLong(s[0]); } catch (NumberFormatException ignored) { } // onbekend: dan eerst kijken
        return laatste(chat, false) > g;
    }

    /** Is er iets nieuws van een ander om te analyseren? Heb ik zelf als laatste iets gezegd, dan is er ook iets veranderd. */
    static boolean teDoen(JSONObject chat, boolean groepen) {
        if (!chat.optBoolean("volgt", true) || (chat.optBoolean("groep") && !groepen)) return false;
        JSONObject a = chat.optJSONObject("analyse");
        long t = laatste(chat, false);
        return t > (a == null ? 0 : a.optLong("tot")) && !mislukt(chat);
    }

    /** Hoe vaak het taalmodel het bij dezelfde berichten vanzelf probeert. */
    static final int POGINGEN = 2;

    /** Kwam het taalmodel er bij deze berichten niet uit? Dan vanzelf niet meer, tot er iets nieuws komt of Rene erom vraagt. */
    static boolean mislukt(JSONObject chat) {
        JSONObject a = chat.optJSONObject("analyse");
        return a != null && a.optInt("pogingen") >= POGINGEN && a.optLong("misTot") >= laatste(chat, false) && laatste(chat, false) > a.optLong("tot");
    }

    /** Wacht er nog iemand op antwoord? Volgens de laatste analyse, en alleen zolang ik daarna niets zei of het afhandelde. */
    static boolean wacht(JSONObject chat) {
        JSONObject a = chat.optJSONObject("analyse");
        if (a == null || !a.optBoolean("wacht") || !chat.optBoolean("volgt", true)) return false;
        long tot = a.optLong("tot");
        return laatste(chat, true) <= tot && chat.optLong("klaarTot") < tot;
    }

    /** Een afspraak of taak zonder datum blijft een maand staan, ook als de berichten zelf eerder weggaan. */
    static final long PUNT_BEWAAR = 30 * DAG;

    /** Berichten ouder dan de grens weg, en punten waar niets meer mee hoeft. Geeft false als er niets van de chat overblijft. */
    static boolean snoei(JSONObject chat, long grens, long puntGrens, String vandaag) throws Exception {
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject b : lijst(chat.optJSONArray("berichten"))) if (b.optLong("t") >= grens) l.add(b);
        chat.put("berichten", naar(l, MAX_BERICHTEN));
        JSONArray p = new JSONArray();
        boolean open = false;
        for (JSONObject x : lijst(chat.optJSONArray("punten"))) {
            boolean voorbij = !x.optString("dag").isEmpty() ? x.optString("dag").compareTo(vandaag) < 0 : x.optLong("t") < puntGrens;
            if (voorbij) continue;
            p.put(x);
            open |= "open".equals(x.optString("st"));
        }
        chat.put("punten", p);
        if (l.isEmpty()) chat.remove("analyse"); // de samenvatting gaat niet langer mee dan de berichten
        // een chat die Rene niet wil volgen blijft staan: anders begint het volgen vanzelf weer
        return !l.isEmpty() || open || !chat.optBoolean("volgt", true);
    }

    // ---------------------------------------------------------------- afspraken en taken bijhouden (zuiver)

    private static Set<String> woorden(String s) {
        Set<String> w = new HashSet<>();
        for (String x : vouw(s).split("[^\\p{L}\\p{N}]+")) if (x.length() >= 3) w.add(x);
        return w;
    }

    /** Gaat het over hetzelfde? Het taalmodel zegt het elke keer in iets andere woorden. */
    static boolean lijkt(JSONObject a, JSONObject b) {
        if (!a.optString("soort").equals(b.optString("soort"))) return false;
        String da = a.optString("dag"), db = b.optString("dag");
        if (!da.isEmpty() && !db.isEmpty()) {
            if (!da.equals(db)) return false;
            if (!a.optString("tijd").isEmpty() && a.optString("tijd").equals(b.optString("tijd"))) return true;
        }
        Set<String> x = woorden(a.optString("wat")), y = woorden(b.optString("wat"));
        if (x.isEmpty() || y.isEmpty()) return vouw(a.optString("wat")).equals(vouw(b.optString("wat")));
        int samen = 0;
        for (String w : x) if (y.contains(w)) samen++;
        return samen * 2 >= Math.min(x.size(), y.size()) && samen > 0;
    }

    /** Nieuwe punten bij de bestaande: wat er al stond (ook wat Rene afhandelde) komt er niet nog eens bij. */
    static JSONArray punten(JSONArray oud, List<JSONObject> nieuw, String chatId, long nu) throws Exception {
        List<JSONObject> l = lijst(oud);
        for (JSONObject n : nieuw) {
            JSONObject al = null;
            for (JSONObject o : l) if (lijkt(o, n)) { al = o; break; }
            if (al != null) {
                if (al.optString("dag").isEmpty() && !n.optString("dag").isEmpty()) al.put("dag", n.optString("dag")).put("tijd", n.optString("tijd"));
                continue;
            }
            l.add(new JSONObject(n.toString()).put("id", "p" + Signalen.itemId(chatId + "|" + n.optString("soort") + "|" + n.optString("wat") + "|" + nu + "|" + l.size()).substring(1)).put("t", nu).put("st", "open"));
        }
        return naar(l, MAX_PUNTEN);
    }

    // ---------------------------------------------------------------- opslag

    private static Map<String, JSONObject> cache;

    static File map(Context c) { File d = new File(c.getFilesDir(), DIR); d.mkdirs(); return d; }

    /** Na terugzetten uit een backup: opnieuw van schijf lezen. */
    static synchronized void vergeet() { cache = null; }

    /** Alle chats, van schijf of uit het geheugen. Alleen gebruiken met het slot op deze klasse. */
    static synchronized Map<String, JSONObject> chats(Context c) {
        if (cache != null) return cache;
        Map<String, JSONObject> m = new LinkedHashMap<>();
        File[] fs = map(c).listFiles();
        int mis = 0;
        if (fs != null) for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".json") || !idOk(n.substring(0, n.length() - 5))) continue;
            try {
                JSONObject o = new JSONObject(TekstBestand.lees(f, false));
                String id = n.substring(0, n.length() - 5), app = o.optString("app");
                if (!WA.equals(app) && !WA_ZAKELIJK.equals(app)) continue; // hier gaat straks een antwoord heen: niets anders
                m.put(id, o.put("id", id));
            } catch (Exception e) { mis++; }
        }
        if (mis > 0) App.log(c, "WHATSAPP", "chats onleesbaar: " + mis);
        cache = m;
        return m;
    }

    static synchronized void bewaar(Context c, JSONObject chat) throws Exception {
        String id = chat.optString("id");
        if (!idOk(id)) throw new Fout(Taal.T("Deze chat staat er niet meer."));
        TekstBestand.schrijf(new File(map(c), id + ".json"), chat.toString(), false);
        chats(c).put(id, chat);
    }

    static synchronized void weg(Context c, String id) {
        if (!idOk(id)) return;
        chats(c).remove(id);
        new File(map(c), id + ".json").delete();
    }

    /** Alles wat gelezen en geanalyseerd is weg, ook in Signalen (de instellingen, welke chats niet gelezen worden en WhatsApp zelf blijven). */
    static synchronized void wis(Context c) {
        Map<String, JSONObject> m = chats(c);
        for (JSONObject x : new ArrayList<>(m.values())) if (x.optBoolean("volgt", true)) weg(c, x.optString("id"));
        File[] fs = map(c).listFiles();
        if (fs != null) for (File f : fs) { String n = f.getName(); if (!n.endsWith(".json") || !m.containsKey(n.substring(0, n.length() - 5))) f.delete(); }
        Signalen.wisItems(c, it -> "whatsapp".equals(it.optString("soort")));
    }

    /** Oude berichten en lege chats weg; bij te veel chats de langst stille. */
    static synchronized void ruimOp(Context c) {
        long nu = System.currentTimeMillis();
        long grens = nu - uit(BEWAAR, prefs(c).getInt("bewaar", 7), 7) * DAG, puntGrens = Math.min(grens, nu - PUNT_BEWAAR);
        String vandaag = Regio.dayKey(Regio.zone(c), nu);
        List<JSONObject> over = new ArrayList<>();
        for (JSONObject x : new ArrayList<>(chats(c).values())) {
            try {
                String was = x.toString();
                if (!snoei(x, grens, puntGrens, vandaag)) { weg(c, x.optString("id")); continue; }
                if (!was.equals(x.toString())) bewaar(c, x);
                if (x.optBoolean("volgt", true)) over.add(x); // welke chats Rene niet laat lezen, blijft altijd onthouden
            } catch (Exception e) { App.misLog(c, "WHATSAPP", "opruimen", e); }
        }
        java.util.Collections.sort(over, (a, b) -> Long.compare(laatste(b, null), laatste(a, null)));
        for (int i = MAX_CHATS; i < over.size(); i++) weg(c, over.get(i).optString("id"));
        try { gelijk(c); } catch (Exception e) { App.misLog(c, "WHATSAPP", "Signalen bijwerken", e); } // wat hier weg is, ook daar
    }

    // ---------------------------------------------------------------- binnenkomende berichten

    /** Een gelezen melding: van welke chat, en de berichten erin (de vorige staan er vaak nog bij). */
    static final class Melding {
        String app = "", jid = "", naam = "";
        boolean groep;
        final List<JSONObject> berichten = new ArrayList<>();
    }

    private static final Pattern AANTAL = Pattern.compile("\\s*\\(\\d+\\s+\\p{L}[\\p{L} ]{0,30}\\)\\s*:?\\s*$");

    /** "Familie (3 berichten)" → "Familie": WhatsApp zet het aantal ongelezen berichten achter de naam. */
    static String naamSchoon(String s) { return AANTAL.matcher(regel(s, 200)).replaceFirst("").trim(); }

    /** Het adres van een chat in WhatsApp (nummer of groep), of leeg als dit iets anders is. */
    static String jid(String s) { return s != null && s.matches("[0-9][0-9-]{3,40}@(s\\.whatsapp\\.net|g\\.us|lid)") ? s : ""; }

    /** Het telefoonnummer in een adres, of leeg (een groep, of een adres zonder nummer). */
    static String nummer(String jid) { return jid.matches("[0-9]{6,15}@s\\.whatsapp\\.net") ? jid.substring(0, jid.indexOf('@')) : ""; }

    /** Op één regel: namen en onderwerpen komen van anderen. */
    static String regel(String s, int max) { return HistoryText.clean(s == null ? "" : s, max).replaceAll("\\s+", " ").trim(); }

    /** Een melding verwerken. Geeft de chat als er een nieuw bericht bij kwam, anders null. */
    static synchronized JSONObject binnen(Context c, Melding m) throws Exception {
        if (m.naam.isEmpty() || m.berichten.isEmpty() || (m.groep && !prefs(c).getBoolean("groepen", true))) return null;
        JSONObject chat = van(c, m.app, m.jid, m.naam, m.groep);
        if (!chat.optBoolean("volgt", true)) return null; // deze chat leest Tools niet
        String wachtte = wacht(chat) ? wachtSleutel(chat) : "";
        boolean adres = chat.optString("jid").isEmpty() && !m.jid.isEmpty();
        if (adres) chat.put("jid", m.jid);
        if (zelfdeAdres(chat, m.jid) && !m.naam.equals(chat.optString("naam"))) { chat.put("naam", m.naam); adres = true; } // contact opgeslagen, groep hernoemd
        long grens = System.currentTimeMillis() - uit(BEWAAR, prefs(c).getInt("bewaar", 7), 7) * DAG;
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject b : m.berichten) if (b.optLong("t") >= grens) l.add(b);
        int n = voegToe(chat, l);
        if (n == 0 && !adres) return null;
        bewaar(c, chat);
        if (!wachtte.isEmpty() && !wacht(chat)) signaalKlaar(c, wachtte);
        return n > 0 ? chat : null;
    }

    /** De bestaande chat bij deze melding, of een nieuwe (nog niet bewaard). */
    private static JSONObject van(Context c, String app, String jid, String naam, boolean groep) throws Exception {
        JSONObject chat = zoek(chats(c).values(), app, jid, naam, groep);
        // weet maar een van beide een adres, dan niet op naam als er in WhatsApp nog iemand zo heet, ook al staat die hier (nog) niet
        if (chat != null && jid.isEmpty() != chat.optString("jid").isEmpty() && vaker(c, groep, naam)) chat = null;
        return chat != null ? chat : nieuw(c, app, jid, naam, groep);
    }

    /** Heten er volgens de laatste backup meer chats zo? */
    private static boolean vaker(Context c, boolean groep, String naam) { return prefs(c).getStringSet("dubbel", new HashSet<>()).contains(naamCode(groep, naam)); }

    /** Een naam die bij meer chats hoort, onthouden als code (geen namen in de instellingen). */
    private static String naamCode(boolean groep, String naam) { return Signalen.itemId("naam|" + groep + vouw(naam)); }

    /** Een nieuwe chat. Zonder adres en met een naam die bij meer chats past: steeds dezelfde losse chat, nooit een die intussen een adres heeft. */
    private static JSONObject nieuw(Context c, String app, String jid, String naam, boolean groep) throws Exception {
        JSONObject chat = nieuweChat(app, jid, naam, groep), al = chats(c).get(chat.optString("id"));
        if (al != null && jid.isEmpty() && !al.optString("jid").isEmpty()) {
            chat.put("id", "c" + Signalen.itemId("los|" + app + "|" + groep + "|" + vouw(naam)).substring(1));
            al = chats(c).get(chat.optString("id"));
        }
        if (al != null) return al;
        // liet Rene een chat met deze naam niet lezen en is van een van beide geen adres bekend, dan kan het deze zijn: niet lezen
        for (JSONObject x : chats(c).values()) if (!x.optBoolean("volgt", true) && (jid.isEmpty() || x.optString("jid").isEmpty()) && app.equals(x.optString("app")) && groep == x.optBoolean("groep") && vouw(naam).equals(vouw(x.optString("naam")))) chat.put("volgt", false);
        return chat;
    }

    /**
     * De chat bij een chat uit de backup: op een van de twee adressen, en op naam alleen als er in de backup ook maar één zo
     * heet. Stond hij er onder allebei de adressen los in (de melding gaf het ene, de vorige backup het andere), dan wordt het er één.
     */
    private static JSONObject vanBackup(Context c, String jid, String lid, String naam, boolean groep, boolean opNaam) throws Exception {
        JSONObject chat = null, dubbel = null;
        for (JSONObject x : chats(c).values()) {
            if (!WA.equals(x.optString("app")) || groep != x.optBoolean("groep") || !(zelfdeAdres(x, jid) || zelfdeAdres(x, lid))) continue;
            if (chat == null) chat = x; else dubbel = x;
        }
        if (dubbel != null) {
            if (!dubbel.optBoolean("volgt", true) || !chat.optBoolean("volgt", true)) leeg(c, chat).put("volgt", false);
            else {
                voegToe(chat, lijst(dubbel.optJSONArray("berichten")));
                List<JSONObject> p = lijst(chat.optJSONArray("punten"));
                p.addAll(lijst(dubbel.optJSONArray("punten")));
                chat.put("punten", naar(p, MAX_PUNTEN)).put("klaarTot", Math.max(chat.optLong("klaarTot"), dubbel.optLong("klaarTot")));
                JSONObject a = chat.optJSONObject("analyse"), b = dubbel.optJSONObject("analyse");
                if (b != null && (a == null || b.optLong("tot") > a.optLong("tot"))) chat.put("analyse", b);
            }
            bewaar(c, chat); // eerst het geheel op schijf, dan pas het deel weg
            uitSignalen(c, dubbel.optString("id"));
            weg(c, dubbel.optString("id"));
        }
        if (chat == null && opNaam) chat = zoek(chats(c).values(), WA, jid, naam, groep);
        return chat != null ? chat : nieuw(c, WA, jid, naam, groep);
    }

    /** 's Nachts: de laatste dagen uit de leesbare backup erbij, ook van gedempte chats en mijn eigen berichten. */
    static int uitBackup(Context c) throws Exception {
        long grens = System.currentTimeMillis() - uit(BEWAAR, prefs(c).getInt("bewaar", 7), 7) * DAG;
        JSONObject r = WaChats.recent(c, grens, MAX_CHATS, MAX_BERICHTEN);
        long tot = r.optLong("tot");
        boolean groepen = prefs(c).getBoolean("groepen", true);
        int n = 0;
        Set<String> gezien = new HashSet<>(), dubbel = new HashSet<>();
        Set<String> adressen = new HashSet<>(); // iemand die er met en zonder nummer in staat is geen naamgenoot van zichzelf
        for (JSONObject x : lijst(r.optJSONArray("namen"))) { if (!adressen.add(x.optString("jid"))) continue; String k = naamCode(x.optBoolean("groep"), x.optString("naam")); if (!gezien.add(k)) dubbel.add(k); }
        Map<String, JSONObject> perAdres = new LinkedHashMap<>(); // staat iemand er met en zonder nummer in, dan is dat één chat
        for (JSONObject b : lijst(r.optJSONArray("chats"))) {
            JSONObject al = perAdres.putIfAbsent(b.optString("jid"), b);
            if (al == null) continue;
            for (JSONObject x : lijst(b.optJSONArray("berichten"))) al.optJSONArray("berichten").put(x);
            if (al.optString("lid").isEmpty()) al.put("lid", b.optString("lid"));
        }
        synchronized (WaLive.class) {
            prefs(c).edit().putStringSet("dubbel", dubbel).apply();
            for (JSONObject b : perAdres.values()) {
                boolean groep = b.optBoolean("groep");
                if (groep && !groepen) continue;
                String jid = jid(b.optString("jid")), naam = regel(b.optString("naam"), 200);
                if (naam.isEmpty()) continue;
                String lid = jid(b.optString("lid")), nr = nummer(jid);
                JSONObject chat = vanBackup(c, jid, lid, naam, groep, !dubbel.contains(naamCode(groep, naam)));
                String was = chat.optString("jid") + chat.optString("lid") + chat.optString("nr") + chat.optString("naam");
                if (!nr.isEmpty()) chat.put("nr", nr); // ook als de melding een adres zonder nummer gaf
                if (!lid.isEmpty()) chat.put("lid", lid);
                if (chat.optString("jid").isEmpty()) chat.put("jid", jid);
                if (chat.optString("naam").matches("[+0-9 ()-]+")) chat.put("naam", naam); // was nog een nummer
                boolean adres = !was.equals(chat.optString("jid") + chat.optString("lid") + chat.optString("nr") + chat.optString("naam"));
                if (!chat.optBoolean("volgt", true)) { if (adres) bewaar(c, chat); continue; }
                String wachtte = wacht(chat) ? wachtSleutel(chat) : "";
                if (!vulAan(chat, lijst(b.optJSONArray("berichten")), tot) && !adres) continue;
                bewaar(c, chat);
                if (!wachtte.isEmpty() && !wacht(chat)) signaalKlaar(c, wachtte); // intussen in WhatsApp zelf beantwoord
                n++;
            }
            prefs(c).edit().putLong("aangevuldAt", System.currentTimeMillis()).apply();
        }
        ruimOp(c);
        App.log(c, "WHATSAPP", "aangevuld uit de backup: " + n + " chats");
        return n;
    }

    /** Een antwoord dat Tools net aan WhatsApp doorgaf, erbij zetten (WhatsApp zet het vaak zelf ook in de melding). */
    static synchronized void ikZei(Context c, String id, String tekst) throws Exception {
        JSONObject chat = chats(c).get(id);
        if (chat == null) return;
        List<JSONObject> l = lijst(chat.optJSONArray("berichten"));
        String wachtte = wacht(chat) ? wachtSleutel(chat) : "";
        // altijd erbij, ook als Rene kort geleden precies hetzelfde zei; altijd na wat er al staat
        opTijd(l, bericht(Math.max(System.currentTimeMillis(), laatste(chat, null) + 1), "", tekst, true));
        bewaar(c, chat.put("berichten", naar(l, MAX_BERICHTEN)));
        if (!wachtte.isEmpty()) signaalKlaar(c, wachtte);
    }

    // ---------------------------------------------------------------- wat Rene ermee doet

    private static JSONObject moet(Context c, String id) throws Exception {
        JSONObject chat = idOk(id) ? chats(c).get(id) : null;
        if (chat == null) throw new Fout(Taal.T("Deze chat staat er niet meer."));
        return chat;
    }

    /** Hier hoeft geen antwoord meer op (tot er weer iets nieuws komt). */
    static synchronized void klaar(Context c, String id) throws Exception {
        JSONObject chat = moet(c, id);
        String wachtte = wacht(chat) ? wachtSleutel(chat) : "";
        JSONObject a = chat.optJSONObject("analyse");
        bewaar(c, chat.put("klaarTot", a == null ? laatste(chat, null) : a.optLong("tot")));
        if (!wachtte.isEmpty()) signaalKlaar(c, wachtte);
    }

    /** Een afspraak of taak afhandelen of terugzetten. */
    static synchronized void punt(Context c, String id, String punt, boolean klaar) throws Exception {
        JSONObject chat = moet(c, id);
        for (JSONObject p : lijst(chat.optJSONArray("punten"))) if (p.optString("id").equals(punt)) {
            p.put("st", klaar ? "klaar" : "open");
            bewaar(c, chat);
            if (klaar) signaalKlaar(c, puntSleutel(chat, p));
            return;
        }
        throw new Fout(Taal.T("Dat staat er niet meer."));
    }

    /** Een chat niet (meer) volgen: wat er van bewaard is gaat meteen weg, alleen de naam blijft (om het te onthouden). */
    static synchronized void volg(Context c, String id, boolean aan) throws Exception {
        JSONObject chat = moet(c, id);
        if (!aan) leeg(c, chat);
        bewaar(c, chat.put("volgt", aan));
        // een losse chat zonder adres met dezelfde naam kan dezelfde persoon zijn: die ook niet meer lezen
        if (!aan) for (JSONObject x : new ArrayList<>(chats(c).values())) {
            if (x != chat && x.optBoolean("volgt", true) && x.optString("jid").isEmpty() && x.optString("app").equals(chat.optString("app"))
                    && x.optBoolean("groep") == chat.optBoolean("groep") && vouw(x.optString("naam")).equals(vouw(chat.optString("naam")))) bewaar(c, leeg(c, x).put("volgt", false));
        }
    }

    /** Wat er van een chat gelezen en geanalyseerd is weg, ook uit Signalen (nog niet bewaard). */
    private static JSONObject leeg(Context c, JSONObject chat) throws Exception {
        uitSignalen(c, chat.optString("id"));
        chat.remove("analyse");
        return chat.put("berichten", new JSONArray()).put("punten", new JSONArray()).put("klaarTot", 0);
    }

    private static void uitSignalen(Context c, String id) { Signalen.wisItems(c, it -> (DIR + ":" + id).equals(it.optString("open"))); }

    // ---------------------------------------------------------------- voor de interface

    /** Alle chats kort (zonder berichten), nieuwste eerst, met wie er wacht en de open punten. */
    static synchronized JSONArray kort(Context c) throws Exception {
        List<JSONObject> l = new ArrayList<>(chats(c).values());
        java.util.Collections.sort(l, (a, b) -> Long.compare(laatste(b, null), laatste(a, null)));
        JSONArray uit = new JSONArray();
        boolean groepen = prefs(c).getBoolean("groepen", true);
        for (JSONObject x : l) {
            JSONArray b = x.optJSONArray("berichten");
            JSONObject laatste = b == null || b.length() == 0 ? null : b.optJSONObject(b.length() - 1), a = x.optJSONObject("analyse");
            JSONArray p = new JSONArray();
            for (JSONObject y : lijst(x.optJSONArray("punten"))) if ("open".equals(y.optString("st"))) p.put(y);
            uit.put(new JSONObject().put("id", x.optString("id")).put("naam", x.optString("naam")).put("groep", x.optBoolean("groep")).put("volgt", x.optBoolean("volgt", true))
                    .put("t", laatste(x, null)).put("laatst", laatste == null ? "" : Tekst.kap(laatste.optString("tekst"), 160)).put("laatstIk", laatste != null && laatste.optBoolean("ik"))
                    .put("wacht", wacht(x)).put("vraag", a == null ? "" : a.optString("vraag")).put("samenvatting", a == null ? "" : a.optString("samenvatting"))
                    .put("teDoen", teDoen(x, groepen)).put("mislukt", mislukt(x)).put("punten", p));
        }
        return uit;
    }

    static synchronized JSONObject chat(Context c, String id) throws Exception {
        JSONObject x = idOk(id) ? chats(c).get(id) : null;
        return x == null ? null : new JSONObject(x.toString()).put("wacht", wacht(x)).put("teDoen", teDoen(x, true)).put("mislukt", mislukt(x));
    }

    // ---------------------------------------------------------------- voor Signalen

    static String wachtSleutel(JSONObject chat) {
        JSONObject a = chat.optJSONObject("analyse");
        return "wacht|" + chat.optString("id") + "|" + (a == null ? 0 : a.optLong("tot"));
    }

    static String puntSleutel(JSONObject chat, JSONObject punt) { return "punt|" + chat.optString("id") + "|" + punt.optString("id"); }

    /** Het id van het bericht in Signalen bij een sleutel van hierboven. */
    static String signaalId(String sleutel) { return Signalen.itemId("whatsapp:" + sleutel); }

    /** Wat er nu te melden is: wie wacht er op antwoord, en welke afspraken en taken staan er open. */
    static List<JSONObject> signalen(Context c, Collection<JSONObject> chats, JSONObject bron, long nu, TimeZone tz) throws Exception {
        List<JSONObject> uit = new ArrayList<>();
        for (JSONObject x : chats) {
            if (!x.optBoolean("volgt", true)) continue;
            String naam = x.optString("naam"), open = DIR + ":" + x.optString("id");
            JSONObject a = x.optJSONObject("analyse");
            if (wacht(x)) {
                String v = a.optString("vraag"), s = a.optString("samenvatting");
                uit.add(SignalenIntern.item(bron, wachtSleutel(x), Taal.t(c, "{naam} wacht op antwoord", "naam", naam), v.isEmpty() ? s : s.isEmpty() ? v : v + "\n\n" + s, a.optLong("tot")).put("open", open));
            }
            for (JSONObject p : lijst(x.optJSONArray("punten"))) {
                if (!"open".equals(p.optString("st"))) continue;
                String dag = p.optString("dag"), tijd = p.optString("tijd");
                JSONObject it = SignalenIntern.item(bron, puntSleutel(x, p), p.optString("wat"), Taal.t(c, "Uit het gesprek met {naam}. Gelezen door het taalmodel: kijk in het gesprek of het klopt.", "naam", naam), p.optLong("t"))
                        .put("open", open).put("dag", dag).put("tijd", tijd);
                if (!dag.isEmpty()) it.put("verloopt", tijd.isEmpty() ? Regio.toMillis(tz, Regio.dayAdd(dag, 1), "00:00") : Regio.toMillis(tz, dag, tijd));
                uit.add(it);
            }
        }
        java.util.Collections.sort(uit, (x, y) -> Long.compare(y.optLong("gevonden"), x.optLong("gevonden")));
        return uit;
    }

    static JSONObject signalenBron(Context c) {
        for (JSONObject b : lijst(Signalen.bronnen(c))) if ("whatsapp".equals(b.optString("soort"))) return b;
        return null;
    }

    /** Ook in Signalen aan of uit; maakt de bron zo nodig (standaard in het dagoverzicht: WhatsApp meldt zelf al elk bericht). */
    static void signalenZet(Context c, boolean aan) throws Exception {
        JSONObject b = signalenBron(c);
        if (b == null && !aan) return;
        b = b == null ? new JSONObject().put("soort", "whatsapp").put("melden", "overzicht").put("elke", 1) : new JSONObject(b.toString());
        Signalen.bewaarBron(c, b.put("aan", aan));
        App.plannen(() -> SignalenJob.schedule(c));
    }

    /** Na een analyse: wat nieuw is meteen in Signalen. */
    static void naarSignalen(Context c) {
        try {
            JSONObject b = signalenBron(c);
            if (b == null || !b.optBoolean("aan", true) || SignalenScan.BEZIG.get()) return;
            SignalenScan.scan(c, b.optString("id"), false, false, false);
            gelijk(c);
            SignalenScan.meld(c);
            App.plannen(() -> SignalenJob.schedule(c));
        } catch (Throwable e) { App.misLog(c, "WHATSAPP", "naar Signalen", e); }
    }

    /** Antwoordde Rene, wiste hij iets of zette hij een chat uit terwijl de scan liep, dan klopt wat er net in Signalen kwam niet meer. */
    static void gelijk(Context c) throws Exception {
        synchronized (WaLive.class) {
            Set<String> geldig = new HashSet<>(), chats = new HashSet<>();
            for (JSONObject x : chats(c).values()) {
                if (!x.optBoolean("volgt", true)) continue;
                chats.add(DIR + ":" + x.optString("id"));
                if (wacht(x)) geldig.add(signaalId(wachtSleutel(x)));
                for (JSONObject p : lijst(x.optJSONArray("punten"))) if ("open".equals(p.optString("st"))) geldig.add(signaalId(puntSleutel(x, p)));
            }
            Signalen.wisItems(c, it -> "whatsapp".equals(it.optString("soort")) && !chats.contains(it.optString("open")));
            for (JSONObject it : lijst(Signalen.items(c))) {
                if ("whatsapp".equals(it.optString("soort")) && !"klaar".equals(it.optString("status")) && !geldig.contains(it.optString("id")) && Signalen.itemActie(c, it.optString("id"), "klaar", 0)) SignalenScan.meldingWeg(c, it.optString("id"));
            }
        }
    }

    /** Beantwoord of afgehandeld: het bericht in Signalen ook. */
    static void signaalKlaar(Context c, String sleutel) {
        try { if (Signalen.itemActie(c, signaalId(sleutel), "klaar", 0)) SignalenScan.meldingWeg(c, signaalId(sleutel)); } catch (Throwable ignored) { }
    }

    static String minuut(int min) { return String.format(Locale.ROOT, "%02d:%02d", min / 60, min % 60); }
}
