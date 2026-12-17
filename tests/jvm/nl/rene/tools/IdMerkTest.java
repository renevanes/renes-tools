package nl.rene.tools;

import org.json.JSONObject;

/** Het watermerk van een ID-kopie (IdMerk): keuzes, aan of uit, en waar de tekst komt. */
public class IdMerkTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }
    static boolean weigert(String json) { try { IdMerk.lees(new JSONObject(json)); return false; } catch (Exception e) { return true; } }

    public static void main(String[] a) throws Exception {
        IdMerk std = IdMerk.lees(null);
        check(std.aan && std.hoek() == -25 && !std.herhaald(), "zonder keuzes het oude watermerk: aan, schuin omhoog, in het midden");
        check(std.argb() == ((204 << 24) | (160 << 16) | (25 << 8) | 25), "rood met 80% dekking");
        check(Math.abs(std.basis(1000, 600) - 27f) < 1e-3, "lettergrootte zoals altijd (4,5% van de korte kant)");
        IdMerk m = IdMerk.lees(new JSONObject("{\"aan\":false,\"kleur\":\"blauw\",\"dekking\":30,\"grootte\":\"groot\",\"dikte\":\"dun\",\"plek\":\"onder\",\"richting\":\"verticaal\"}"));
        check(!m.aan, "uit gezet");
        check(m.hoek() == -90 && m.dikte == 0, "verticaal en dun");
        check((m.argb() >>> 24) == 77 && (m.argb() & 0xffffff) == ((25 << 16) | (60 << 8) | 170), "blauw met 30% dekking");
        check(Math.abs(m.basis(1000, 600) - 27f * 1.4f) < 1e-3, "groot = 1,4 keer");
        float[][] onder = m.plekken(1000, 600, 300, 60);
        check(onder.length == 1 && onder[0][0] == 500 && Math.abs(onder[0][1] - 480) < 1e-3, "onder: midden onderaan");
        check(weigert("{\"kleur\":\"paars\"}"), "onbekende kleur geweigerd");
        check(weigert("{\"dekking\":100}"), "onbekende dekking geweigerd");
        check(weigert("{\"plek\":\"links\"}"), "onbekende plek geweigerd");
        check(weigert("{\"richting\":\"<script>\"}"), "onbekende richting geweigerd");
        // verticaal: de tekst moet in de hoogte passen, niet in de breedte
        check(Math.abs(m.pas(30, 1000, 1000, 600) - 30 * 600 * .9f / 1000) < 1e-3, "verticaal past in de hoogte");
        check(Math.abs(std.pas(30, 1000, 1000, 600) - 30 * 1000 * .9f / 1000) < 1e-3, "schuin past in de breedte");
        check(std.pas(30, 100, 1000, 600) == 30, "korte tekst wordt niet groter");
        // herhaald: de pagina vol, binnen de grens, en elk blok in de buurt van de pagina
        IdMerk h = IdMerk.lees(new JSONObject("{\"plek\":\"herhaald\"}"));
        float[][] p = h.plekken(1000, 600, 300, 60);
        check(p.length >= 6 && p.length <= IdMerk.MAX_HERHAALD, "herhaald: meer keer over de pagina (" + p.length + ")");
        boolean binnen = true; for (float[] q : p) binnen &= q[0] >= -150 && q[0] <= 1150 && q[1] >= -150 && q[1] <= 750;
        check(binnen, "herhaald: alles op of vlak bij de pagina");
        boolean midden = false; for (float[] q : p) midden |= Math.abs(q[0] - 500) < 1 && Math.abs(q[1] - 300) < 1;
        check(midden, "herhaald: ook in het midden");
        check(h.plekken(4000, 4000, 2, 2).length == IdMerk.MAX_HERHAALD, "herhaald: nooit meer dan de grens");
        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
