package nl.rene.tools;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** Het versleutelde archief in de backup-map: maken, storingen, controleren, uitpakken en oude backups opruimen. */
public final class ArchiefTest extends BackupProef {

    private File map() { return new File(backups, Secure.DIR); }

    private String[] archieven(String einde) {
        String[] l = map().list((d, n) -> n.endsWith(einde));
        if (l == null) return new String[0];
        Arrays.sort(l);
        return l;
    }

    @Test public void sleutelHoortBijDezeTelefoon() throws Exception {
        assertFalse(Secure.on(c));
        assertTrue(mislukt(() -> Secure.setPassword(c, "kort")).contains("minstens 8"));
        Secure.setPassword(c, WACHTWOORD);
        assertTrue(Secure.on(c));
        assertFalse(Secure.broken(c));
        byte[] sleutel = Secure.key(c).key;
        for (Object v : prefs("secure").getAll().values()) assertFalse("sleutel niet leesbaar bewaard", String.valueOf(v).contains(Secure.b64(sleutel)));
        ProefSleutels.leeg();
        assertTrue("andere telefoon: onbruikbaar", Secure.broken(c));
        assertTrue(mislukt(() -> Secure.key(c)).contains("niet meer bruikbaar"));
        Secure.off(c);
        assertFalse(Secure.on(c));
        assertFalse(Secure.broken(c));
    }

    @Test public void nietsLeesbaarInDeBackupMap() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        JSONObject r = backup(c);
        assertEquals("[" + r.getString("archive") + "]", Arrays.toString(archieven(".rtb")));
        assertEquals("geen half archief", 0, archieven(".part").length);
        for (String pad : inhoud(backups).keySet()) {
            String t = new String(lees(new File(backups, pad)), StandardCharsets.ISO_8859_1);
            for (String geheim : new String[]{"boodschappen", "ververs-sleutel", "geheime tunnel", "paspoort.pdf"}) assertFalse(pad + " bevat " + geheim, t.contains(geheim));
        }
        for (String pad : inhoud(c.getCacheDir()).keySet())
            assertTrue("niets leesbaars achtergebleven in de cache: " + pad, pad.startsWith("proef-opslag/"));
        String[] v = Secure.verify(c, archief(r)).split("\\|");
        assertTrue(Integer.parseInt(v[0]) > 10);
        assertEquals("notities echt ingelezen", "1", v[1]);
    }

    /** Hernoemen lukt niet: dan kopiëren onder de goede naam. */
    @Test public void hernoemenLuktNiet() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        ProefMappen.storing = (actie, naam) -> "hernoemen".equals(actie) && naam.endsWith(".part");
        JSONObject r = backup(c);
        ProefMappen.storing = null;
        assertTrue(r.toString(), r.has("archive"));
        assertEquals(0, archieven(".part").length);
        assertTrue(Secure.verify(c, archief(r)).endsWith("|1"));
    }

    /** De map met grote bestanden doet het niet: alles gaat in het archief zelf en komt gewoon terug. */
    @Test public void groteBestandenNietApart() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        java.util.Map<String, String> voor = stand();
        ProefMappen.storing = (actie, naam) -> "maken".equals(actie) && naam.contains(".blok");
        JSONObject r = backup(c);
        ProefMappen.storing = null;
        assertTrue(r.toString(), r.getJSONObject("app").getBoolean("ok"));
        assertTrue("wordt gemeld", r.getJSONObject("blok").has("fout"));
        nieuweTelefoon();
        klaarzetten(archief(r));
        assertEquals("", AppBackup.apply(c));
        gelijk(vergelijkbaar(voor), vergelijkbaar(stand()));
    }

    /** De map is niet bereikbaar: een melding, geen half archief, en de volgende keer lukt het weer. */
    @Test public void mapNietBereikbaar() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        ProefMappen.storing = (actie, naam) -> "schrijven".equals(actie) && naam.startsWith("backup-");
        JSONObject r = backup(c);
        assertFalse(r.has("archive"));
        assertFalse(r.getJSONObject("all").getBoolean("ok"));
        ProefMappen.storing = null;
        assertEquals("geen half archief", 0, archieven(".part").length);
        assertTrue("slot weer vrij", backup(c).has("archive"));
    }

    /** Android stopt de nachtelijke taak: het archief heet …_deels en telt nooit als volledige backup. */
    @Test public void gestoptHalverwege() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        ProefMappen.storing = (actie, naam) -> { if ("maken".equals(actie) && naam.contains(".blok")) AllBackup.stop = true; return false; };
        JSONObject r = backup(c);
        ProefMappen.storing = null;
        AllBackup.stop = false;
        assertTrue(r.toString(), r.getBoolean("stopped"));
        if (r.has("archive")) assertTrue(r.getString("archive"), r.getString("archive").endsWith(Rotate.PARTIAL + ".rtb"));
        assertFalse("geen laatste volledige backup", AllBackup.prefs(c).contains("appLast"));
        JSONObject heel = backup(c);
        assertFalse(heel.toString(), heel.has("stopped"));
        assertEquals("de halve is weg zodra er een hele is", 0, archieven(Rotate.PARTIAL + ".rtb").length);
    }

    @Test public void uitpakkenZonderGeheimen() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        JSONObject r = backup(c);
        JSONObject o = Secure.open(c, archief(r), null);
        assertFalse("de eigen sleutel past", o.has("needPw"));
        assertTrue(Secure.readEntry(c, o.getString("notes")).contains("boodschappen"));
        int n = Secure.unpack(c);
        assertTrue(n > 5);
        assertEquals(0, Secure.ontbrak);
        File uit = new File(backups, "Uitgepakt/" + r.getString("archive").replace(".rtb", ""));
        assertArrayEquals("grote bestanden ook", ruis(1, 200_000), lees(new File(uit, "Appgegevens/bestanden/call-recordings/groot.m4a")));
        for (String pad : inhoud(uit).keySet()) {
            assertFalse(pad, pad.startsWith(AppData.SECRET_DIR) || pad.equals(AppData.PREFS));
            assertFalse(pad, new String(lees(new File(uit, pad)), StandardCharsets.ISO_8859_1).contains("ververs-sleutel"));
        }
        assertEquals("nog een keer uitpakken: niets dubbel", inhoud(uit).size(), n);
        Secure.unpack(c);
        assertEquals(n, inhoud(uit).size());
    }

    /** Opruimen bewaart de nieuwste backups en altijd de laatste met alle appgegevens. */
    @Test public void opruimenBewaartDeGoede() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        String nieuw = backup(c).getString("archive");
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US);
        for (int dag = 1; dag <= 30; dag++) schrijf(new File(map(), "backup-" + f.format(new Date(System.currentTimeMillis() - dag * 86_400_000L)) + ".rtb"), new byte[10]);
        schrijf(new File(map(), "eigen bestand.txt"), new byte[10]);
        int tel = Secure.rotate(c, true).getInt("count");
        assertTrue(tel > 0);
        assertEquals("proef haalt niets weg", 31, archieven(".rtb").length);
        assertEquals(tel, Secure.rotate(c, false).getInt("count"));
        assertEquals(31 - tel, archieven(".rtb").length);
        assertTrue(new File(map(), nieuw).isFile());
        assertTrue("van iemand anders blijft staan", new File(map(), "eigen bestand.txt").isFile());
        assertEquals(0, Secure.rotate(c, false).getInt("count"));
    }

    @Test public void ruimtegebruik() throws Exception {
        vul();
        Secure.setPassword(c, WACHTWOORD);
        backup(c);
        long echt = 0;
        for (String pad : inhoud(backups).keySet()) echt += new File(backups, pad).length();
        JSONObject o = Secure.space(c);
        assertEquals(echt, o.getLong("total"));
        JSONObject delen = o.getJSONArray("dirs").getJSONObject(0).getJSONObject("delen");
        assertEquals(1, delen.getJSONObject("backups").getInt("n"));
        assertTrue(delen.getJSONObject("groot").getLong("bytes") > 300_000);
    }
}
