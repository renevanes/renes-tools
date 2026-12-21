package nl.rene.tools;

import nl.rene.kern.Regio;
import org.json.JSONObject;

/**
 * Een vast moment per dag, week of maand (velden schema, tijd, dag, weekdag, opnieuw), voor elke module die op
 * een schema iets ophaalt (Facturen, Toiletten). Zuiver: getest in FacturenTest, RegioTest en ToilettenTest.
 */
final class Planning {
    private Planning() { }

    /** Hoe vaak: de keuzes. */
    static final String[] SCHEMA = {"dag", "week", "maand", "uit"};

    /** De wandklok uur:min op de kalenderdag van c, in zone tz (Regio: de eerste keer bij de wintertijd, mee met de sprong bij de zomertijd). */
    private static long op(java.util.TimeZone tz, java.util.Calendar c, int uur, int min) {
        return Regio.toMillis(tz, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH), uur, min, 0);
    }

    /** Het geplande moment op of vóór nu (volgende = false) of erna (true). Long.MAX_VALUE bij "uit". */
    static long gepland(JSONObject lev, long nu, boolean volgende, java.util.TimeZone tz) {
        String schema = lev.optString("schema", "maand");
        if ("uit".equals(schema)) return volgende ? Long.MAX_VALUE : Long.MIN_VALUE;
        String[] hm = lev.optString("tijd", "08:00").split(":");
        int uur = Integer.parseInt(hm[0]), min = Integer.parseInt(hm[1]);
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.setTimeInMillis(nu);
        // c rekent alleen met de kalenderdag (12:00); het moment zelf via Regio.toMillis (zomer-/wintertijd zoals overal)
        c.set(java.util.Calendar.HOUR_OF_DAY, 12); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        int veld;
        if ("maand".equals(schema)) {
            // Dag 29–31 in een kortere maand: de laatste dag. Per maand opnieuw bepalen.
            int dag = lev.optInt("dag", 5);
            c.set(java.util.Calendar.DAY_OF_MONTH, 1);
            c.set(java.util.Calendar.DAY_OF_MONTH, Math.min(dag, c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)));
            if (volgende) { while (op(tz, c, uur, min) <= nu) { c.set(java.util.Calendar.DAY_OF_MONTH, 1); c.add(java.util.Calendar.MONTH, 1); c.set(java.util.Calendar.DAY_OF_MONTH, Math.min(dag, c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH))); } }
            else { while (op(tz, c, uur, min) > nu) { c.set(java.util.Calendar.DAY_OF_MONTH, 1); c.add(java.util.Calendar.MONTH, -1); c.set(java.util.Calendar.DAY_OF_MONTH, Math.min(dag, c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH))); } }
            return op(tz, c, uur, min);
        }
        else if ("week".equals(schema)) {
            int wd = lev.optInt("weekdag", 1); // 1 = maandag … 7 = zondag
            int nuWd = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
            c.add(java.util.Calendar.DAY_OF_MONTH, wd - nuWd);
            veld = java.util.Calendar.WEEK_OF_YEAR;
        } else veld = java.util.Calendar.DAY_OF_MONTH;
        // c is nu het moment in deze periode; schuif naar de juiste kant van "nu"
        if (volgende) { while (op(tz, c, uur, min) <= nu) c.add(veld, 1); }
        else { while (op(tz, c, uur, min) > nu) c.add(veld, -1); }
        return op(tz, c, uur, min);
    }

    /**
     * Aan de beurt: het laatste geplande moment is voorbij en sindsdien is er nog niet gelukt.
     * Mislukt na het geplande moment: na "opnieuw" uur opnieuw (melding alleen bij de eerste fout van de periode).
     */
    static boolean aanDeBeurt(JSONObject lev, long lastOk, long lastTry, long nu, java.util.TimeZone tz) {
        if ("uit".equals(lev.optString("schema", "maand"))) return false;
        long g = gepland(lev, nu, false, tz);
        if (lastOk >= g) return false;
        return !(lastTry >= g && nu - lastTry < lev.optInt("opnieuw", 3) * 3_600_000L);
    }
}
