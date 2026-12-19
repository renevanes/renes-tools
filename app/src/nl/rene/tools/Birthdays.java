package nl.rene.tools;

import nl.rene.kern.Taal;

import nl.rene.kern.Regio;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Event;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Verjaardagen uit je eigen contacten (het veld Verjaardag): voor Vandaag op de telefoon-skin, de agenda Verjaardagen
 * in Agenda (alleen weergave, niet opgeslagen en niet naar Google) en de bron Verjaardagen van Signalen.
 * De functies die met een lijst rekenen zijn zuiver (getest in Stage4Test en AgendaTest).
 */
final class Birthdays {

    private Birthdays() { }

    /** Kleur van de agenda Verjaardagen. */
    static final String KLEUR = "#D81B60";
    static final String KALENDER = "verjaardagen";

    /** Eén jarige: naam, sleutel van het contact, geboortedatum (jaar 0 = onbekend). */
    static final class Jarig {
        final String naam, lookup;
        final int jaar, maand, dag;
        Jarig(String naam, String lookup, int jaar, int maand, int dag) {
            this.naam = naam == null ? "" : naam; this.lookup = lookup == null ? "" : lookup;
            this.jaar = jaar; this.maand = maand; this.dag = dag;
        }
    }

    private static volatile List<Jarig> alleCache;
    private static volatile long alleAt;
    private static volatile String cache;
    private static volatile long cacheAt;
    private static volatile String cacheDay = "";

    static boolean mag(Context c) { return c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED; }

    /** Alle verjaardagen uit Contacten (een paar minuten in het geheugen). Leeg zonder toestemming. */
    static List<Jarig> alle(Context c) {
        long now = System.currentTimeMillis();
        List<Jarig> l = alleCache;
        if (l != null && now - alleAt < 5 * 60_000L && now >= alleAt) return l;
        l = new ArrayList<>();
        if (!mag(c)) return l;
        try (Cursor cur = c.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.Data.DISPLAY_NAME, Event.START_DATE, ContactsContract.Data.LOOKUP_KEY},
                ContactsContract.Data.MIMETYPE + "=? AND " + Event.TYPE + "=?",
                new String[]{Event.CONTENT_ITEM_TYPE, String.valueOf(Event.TYPE_BIRTHDAY)}, null)) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            while (cur != null && cur.moveToNext() && l.size() < 5000) {
                String name = cur.getString(0), date = cur.getString(1), key = cur.getString(2);
                int[] ymd = parse(date);
                if (name == null || name.trim().isEmpty() || ymd == null || !seen.add(name + "|" + date)) continue;
                l.add(new Jarig(name.trim(), key, ymd[0], ymd[1], ymd[2]));
            }
        } catch (Exception e) {
            App.log(c, "AGENDA", "verjaardagen: " + e.getClass().getSimpleName());
            return l;
        }
        alleCache = l; alleAt = now;
        return l;
    }

    /** Wie er de komende 'days' dagen jarig is: [{name, lookup, days, age}] (age 0 = onbekend jaar). Een uur in het geheugen. */
    static String upcoming(Context c, int days) {
        long now = System.currentTimeMillis();
        // "Vandaag" in de app-zone (Regio en taal)
        java.util.TimeZone tz = Regio.zone(c);
        String day = tz.getID() + " " + Regio.dayKey(tz, now);
        if (cache != null && now - cacheAt < 60 * 60_000L && cacheDay.equals(day)) return cache;
        JSONArray out = new JSONArray();
        if (!mag(c)) return out.toString();
        List<JSONObject> l = new ArrayList<>();
        try {
            Calendar today = Regio.cal(tz, now);
            for (Jarig j : alle(c)) {
                int d = daysUntil(j.maand, j.dag, today);
                if (d < 0 || d > days) continue;
                int age = j.jaar > 0 ? today.get(Calendar.YEAR) + (d > 0 && passedThisYear(j.maand, j.dag, today) ? 1 : 0) - j.jaar : 0;
                l.add(new JSONObject().put("name", j.naam).put("lookup", j.lookup).put("days", d).put("age", age > 0 && age < 130 ? age : 0));
            }
        } catch (Exception ignored) { }
        java.util.Collections.sort(l, (a, b) -> a.optInt("days") - b.optInt("days"));
        for (JSONObject o : l) out.put(o);
        cache = out.toString(); cacheAt = now; cacheDay = day;
        return cache;
    }

    // ---------------------------------------------------------------- de agenda Verjaardagen (zuiver)

    /** De verjaardag in een bepaald jaar als JJJJ-MM-DD. 29 februari valt in een gewoon jaar op 28 februari. */
    static String opDag(int maand, int dag, int jaar) {
        if (maand < 1 || maand > 12 || dag < 1 || jaar < 1 || jaar > 9999) return null;
        boolean schrikkel = (jaar % 4 == 0 && jaar % 100 != 0) || jaar % 400 == 0;
        int max = maand == 2 ? (schrikkel ? 29 : 28) : (maand == 4 || maand == 6 || maand == 9 || maand == 11) ? 30 : 31;
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", jaar, maand, Math.min(dag, max));
    }

    /** Leeftijd op die verjaardag, 0 = onbekend. */
    static int leeftijd(Jarig j, int jaar) {
        int a = j.jaar > 0 ? jaar - j.jaar : 0;
        return a > 0 && a < 130 ? a : 0;
    }

    /** Titel in de agenda: "Jan jarig" of "Jan wordt 40". */
    static String titel(Context c, Jarig j, int jaar) {
        int a = leeftijd(j, jaar);
        return a > 0 ? Taal.t(c, "{naam} wordt {n}", "naam", j.naam, "n", a) : Taal.t(c, "{naam} jarig", "naam", j.naam);
    }

    static String id(Jarig j, String dag) {
        return "v" + Integer.toHexString((j.lookup.isEmpty() ? j.naam : j.lookup).hashCode() & 0x7fffffff) + "_" + dag.replace("-", "");
    }

    /**
     * Verjaardagen als afspraken van een hele dag (in de vorm van de agenda's op de telefoon) tussen van en tot.
     * Een lang bereik (zoeken) geeft per persoon alleen de eerstvolgende keer vanaf vandaag (of de laatste vóór tot).
     * Staat dezelfde verjaardag al in een agenda op de telefoon (een afspraak van een hele dag op die dag met de naam
     * in de titel, zoals de verjaardagsagenda van Google), dan niet nog een keer.
     */
    static JSONArray inAgenda(Context c, List<Jarig> jarigen, String van, String tot, String vandaag, JSONArray extern, String[] woorden) {
        JSONArray uit = new JSONArray();
        if (jarigen == null || !Agenda.dagOk(van) || !Agenda.dagOk(tot) || van.compareTo(tot) > 0) return uit;
        boolean lang = Agenda.verschil(van, tot) > 45;
        int j0 = Integer.parseInt(van.substring(0, 4)), j1 = Integer.parseInt(tot.substring(0, 4));
        String nu = Agenda.dagOk(vandaag) ? vandaag : van;
        for (Jarig j : jarigen) {
            if (j == null || j.naam.isEmpty() || uit.length() >= 2000) continue;
            List<String> dagen = new ArrayList<>();
            if (lang) {
                int jn = Integer.parseInt(nu.substring(0, 4));
                String d = opDag(j.maand, j.dag, jn);
                if (d != null && d.compareTo(nu) < 0) d = opDag(j.maand, j.dag, jn + 1);
                if (d != null && d.compareTo(tot) > 0) d = opDag(j.maand, j.dag, j1);
                if (d != null && d.compareTo(tot) > 0) d = opDag(j.maand, j.dag, j1 - 1);
                if (d != null && d.compareTo(van) < 0) d = opDag(j.maand, j.dag, j0); // een bereik helemaal na vandaag
                if (d != null && d.compareTo(van) < 0) d = opDag(j.maand, j.dag, j0 + 1);
                if (d != null && d.compareTo(van) >= 0 && d.compareTo(tot) <= 0) dagen.add(d);
            } else {
                for (int jaar = j0; jaar <= j1; jaar++) {
                    String d = opDag(j.maand, j.dag, jaar);
                    if (d != null && d.compareTo(van) >= 0 && d.compareTo(tot) <= 0) dagen.add(d);
                }
            }
            for (String d : dagen) {
                int jaar = Integer.parseInt(d.substring(0, 4));
                if (j.jaar > jaar) continue; // vóór de geboorte
                if (dubbel(j.naam, d, extern)) continue;
                try {
                    JSONObject o = new JSONObject().put("id", id(j, d)).put("titel", titel(c, j, jaar)).put("plek", "").put("notitie", "")
                            .put("dag", d).put("eind", d).put("van", "").put("tot", "").put("heleDag", true).put("herhaal", "").put("totDag", "")
                            .put("kalender", KALENDER).put("ext", 0).put("naam", Taal.t(c, "Verjaardagen")).put("kleur", KLEUR)
                            .put("verjaardag", true).put("lookup", j.lookup).put("persoon", j.naam).put("leeftijd", leeftijd(j, jaar));
                    if (woorden != null && woorden.length > 0 && !Agenda.past(Agenda.item(o), woorden)) continue;
                    uit.put(o);
                } catch (Exception ignored) { }
            }
        }
        return uit;
    }

    /** Staat deze verjaardag al in een agenda op de telefoon? */
    static boolean dubbel(String naam, String dag, JSONArray extern) {
        if (extern == null) return false;
        String n = woorden(naam);
        if (n.trim().length() < 3) return false; // een heel korte naam ("Ed") zou in elk woord kunnen staan
        for (int i = 0; i < extern.length(); i++) {
            JSONObject e = extern.optJSONObject(i);
            if (e == null || !e.optBoolean("heleDag") || Birthdays.KALENDER.equals(e.optString("kalender"))) continue;
            if (!dag.equals(e.optString("dag"))) continue;
            if (woorden(e.optString("titel")).contains(n)) return true;
        }
        return false;
    }

    /** " jan de vries " (kleine letters, zonder accenten, alleen hele woorden): de naam moet als hele woorden in de titel staan. */
    private static String woorden(String s) {
        return " " + Agenda.vouw(s).replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
    }

    /** Eén verjaardag uit de agenda terugvinden aan zijn id (voor agendaHaal). */
    static JSONObject vind(Context c, List<Jarig> jarigen, String id) {
        if (id == null || !id.matches("v[0-9a-f]{1,8}_\\d{8}")) return null;
        String raw = id.substring(id.indexOf('_') + 1);
        String dag = raw.substring(0, 4) + "-" + raw.substring(4, 6) + "-" + raw.substring(6, 8);
        if (!Agenda.dagOk(dag)) return null;
        JSONArray a = inAgenda(c, jarigen, dag, dag, dag, null, null);
        for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return a.optJSONObject(i);
        return null;
    }

    private static final java.util.regex.Pattern ZONDER_JAAR = java.util.regex.Pattern.compile("^--(\\d{2})-?(\\d{2})$"),
            JMD = java.util.regex.Pattern.compile("^(\\d{4})-?(\\d{2})-?(\\d{2})(?:[T ].*)?$"),
            DMJ = java.util.regex.Pattern.compile("^(\\d{1,2})[-./](\\d{1,2})[-./](\\d{4})$");

    /**
     * "1980-05-17", "--05-17", "--0517", "19800517", "17-05-1980", "17.05.1980" → {jaar (0 = onbekend), maand, dag}, of null.
     * Precies zoals rgVrijeDatum in de interface (kern/web/script/regio.js): wat het scherm Contacten als datum toont, telt hier ook mee.
     */
    static int[] parse(String s) {
        if (s == null) return null;
        s = s.trim();
        int y, m, d;
        java.util.regex.Matcher x;
        if ((x = ZONDER_JAAR.matcher(s)).matches()) { y = 0; m = Integer.parseInt(x.group(1)); d = Integer.parseInt(x.group(2)); }
        else if ((x = JMD.matcher(s)).matches()) { y = Integer.parseInt(x.group(1)); m = Integer.parseInt(x.group(2)); d = Integer.parseInt(x.group(3)); }
        else if ((x = DMJ.matcher(s)).matches()) { y = Integer.parseInt(x.group(3)); m = Integer.parseInt(x.group(2)); d = Integer.parseInt(x.group(1)); }
        else return null;
        if (y < 1800) y = 0;
        if (m < 1 || m > 12 || d < 1 || d > MAX_DAG[m - 1] || (m == 2 && d == 29 && y > 0 && !(y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)))) return null;
        return new int[]{y, m, d};
    }

    private static final int[] MAX_DAG = {31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    static boolean passedThisYear(int m, int d, Calendar now) {
        int cm = now.get(Calendar.MONTH) + 1, cd = now.get(Calendar.DAY_OF_MONTH);
        return m < cm || (m == cm && d < cd);
    }

    /** Dagen tot de volgende verjaardag (0 = vandaag). 29 februari valt in gewone jaren op 28 februari. */
    static int daysUntil(int m, int d, Calendar today) {
        Calendar t = (Calendar) today.clone();
        t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
        for (int add = 0; add < 2; add++) {
            Calendar b = (Calendar) t.clone();
            b.add(Calendar.YEAR, add);
            b.set(Calendar.DAY_OF_MONTH, 1);
            b.set(Calendar.MONTH, m - 1);
            b.set(Calendar.DAY_OF_MONTH, Math.min(d, b.getActualMaximum(Calendar.DAY_OF_MONTH)));
            long diff = b.getTimeInMillis() - t.getTimeInMillis();
            if (diff >= 0) return (int) Math.round(diff / 86_400_000.0);
        }
        return -1;
    }
}
