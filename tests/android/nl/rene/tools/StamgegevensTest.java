package nl.rene.tools;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * De versleutelde opslag van Stamgegevens: bewaren, samenhang (adres, verwijzingen, foto's), logboek en schade. De test op
 * een echt toestel (tests/telefoon/masterdata) doet daarnaast de tekstherkenning en de beveiligde vensters.
 */
public final class StamgegevensTest extends Toestel {
    private SecretKey sleutel;
    private final MasterSession sessie = new MasterSession();
    private String token;

    @Before public void open() throws Exception {
        KeyGenerator g = KeyGenerator.getInstance("AES");
        g.init(256);
        sleutel = g.generateKey();
        token = sessie.open();
    }

    private static JSONObject f(String... kv) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < kv.length; i += 2) o.put(kv[i], kv[i + 1]);
        return o;
    }

    private JSONObject bewaar(String soort, String naam, JSONObject velden) throws Exception {
        return MasterStore.save(c, sleutel, sessie, token, new JSONObject().put("type", soort).put("label", naam).put("fields", velden)).getJSONObject("record");
    }

    private JSONObject lees(String id) throws Exception { return MasterStore.read(c, sleutel, sessie, token, id, "masterdata", "").getJSONObject("record"); }

    private JSONArray lijst() throws Exception { return MasterStore.list(c, sleutel, sessie, token, "masterdata", "").getJSONArray("records"); }

    private JSONObject wijzig(String id, String... kv) throws Exception {
        JSONObject r = lees(id), v = r.getJSONObject("fields");
        for (int i = 0; i < kv.length; i += 2) v.put(kv[i], kv[i + 1]);
        return MasterStore.save(c, sleutel, sessie, token, new JSONObject().put("id", id).put("revision", r.getLong("revision")).put("type", r.getString("type"))
                .put("label", r.getString("label")).put("fields", v)).getJSONObject("record");
    }

    private byte[] db() throws Exception { return lees(MasterStore.file(c)); }

    @Test public void bewaartVersleuteldEnLeestTerug() throws Exception {
        String id = bewaar("persoon", "Proefpersoon", f("naam", "Proefnaam", "bsn", "123456782")).getString("id");
        assertEquals("123456782", lees(id).getJSONObject("fields").getString("bsn"));
        for (File b : kinderen(MasterStore.file(c).getParentFile())) {
            String t = new String(lees(b), StandardCharsets.ISO_8859_1);
            assertFalse(b.getName(), t.contains("Proefnaam") || t.contains("Proefpersoon") || t.contains("123456782"));
        }
        assertEquals(2, wijzig(id, "naam", "Andere naam").getLong("revision"));
        assertEquals("Andere naam", lees(id).getJSONObject("fields").getString("naam"));
        assertTrue(mislukt(() -> MasterStore.delete(c, sleutel, sessie, token, id, 1)).contains("intussen gewijzigd"));
        MasterStore.delete(c, sleutel, sessie, token, id, 2);
        assertEquals(0, lijst().length());
        assertTrue(mislukt(() -> lees(id)).contains("bestaan niet meer"));
    }

    @Test public void alleenMetEenOpenSessie() throws Exception {
        bewaar("persoon", "Proef", f("naam", "Proef"));
        sessie.close();
        assertTrue(mislukt(this::lijst).contains("Ontgrendel"));
        String oud = token;
        token = sessie.open();
        assertEquals(1, lijst().length());
        token = oud;
        mislukt(this::lijst);
    }

    /** Zelfde adres = één adres in Adressen; een wijziging daar komt bij iedereen die er woont. */
    @Test public void adresStaatEenKeer() throws Exception {
        String a = bewaar("persoon", "A", f("naam", "A", "adres", "Proefstraat 1", "postcode", "1234 AB", "plaats", "Proefstad")).getString("id");
        String b = bewaar("persoon", "B", f("naam", "B", "adres", "Proefstraat 1", "postcode", "1234AB", "plaats", "Proefstad")).getString("id");
        String adres = lees(a).getJSONObject("fields").getString("woonadres");
        assertEquals(adres, lees(b).getJSONObject("fields").getString("woonadres"));
        assertEquals("twee personen en één adres", 3, lijst().length());
        wijzig(adres, "adres", "Nieuwestraat 2");
        assertEquals("Nieuwestraat 2", lees(a).getJSONObject("fields").getString("adres"));
        assertEquals("Nieuwestraat 2", lees(b).getJSONObject("fields").getString("adres"));
        assertTrue(mislukt(() -> MasterStore.delete(c, sleutel, sessie, token, adres, lees(adres).getLong("revision"))).contains("woont nog iemand"));
    }

    private String foto(int kleur) throws Exception {
        Bitmap b = Bitmap.createBitmap(900, 560, Bitmap.Config.ARGB_8888);
        b.eraseColor(kleur);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 90, o);
        return MasterPhotos.normalize(new ByteArrayInputStream(o.toByteArray()));
    }

    /** Kaartfoto bewerken, een eerdere versie terugzetten en omwisselen: er gaat nooit een foto verloren. */
    @Test public void eerdereVersiesVanEenKaartfoto() throws Exception {
        String p = bewaar("persoon", "P", f("naam", "P")).getString("id");
        String id = bewaar("identiteit", "Document", f("persoon", p, "document", "DOC1")).getString("id");
        assertTrue(mislukt(() -> MasterStore.delete(c, sleutel, sessie, token, p, 1)).length() > 0);
        String voor = foto(0xff204080);
        long rev = MasterStore.photo(c, sleutel, sessie, token, id, 1, "front", voor, false).getLong("revision");
        FotoOps draai = FotoOps.lees("{\"draai\":90}");
        for (int i = 0; i < MasterStore.MAX_OUD + 2; i++) rev = MasterStore.photoEdit(c, sleutel, sessie, token, id, rev, "front", draai).getLong("revision");
        JSONArray oud = MasterStore.photoVersions(c, sleutel, sessie, token, id).getJSONArray("front");
        assertEquals(MasterStore.MAX_OUD, oud.length());
        String nu = MasterStore.photo(c, sleutel, sessie, token, id, rev, "front", null, true).getString("image");
        long n = oud.getJSONObject(0).getLong("n");
        String eerder = MasterStore.photoVersion(c, sleutel, sessie, token, id, "front", n).getString("image");
        assertFalse(nu.equals(eerder));
        rev = MasterStore.photoRestore(c, sleutel, sessie, token, id, rev, "front", n).getLong("revision");
        assertEquals(eerder, MasterStore.photo(c, sleutel, sessie, token, id, rev, "front", null, true).getString("image"));
        long nieuwste = MasterStore.photoVersions(c, sleutel, sessie, token, id).getJSONArray("front").getJSONObject(0).getLong("n");
        assertEquals("ook dit is terug te draaien", nu, MasterStore.photoVersion(c, sleutel, sessie, token, id, "front", nieuwste).getString("image"));
        rev = MasterStore.photoSwap(c, sleutel, sessie, token, id, rev).getLong("revision");
        assertEquals(eerder, MasterStore.photo(c, sleutel, sessie, token, id, rev, "back", null, true).getString("image"));
        assertEquals("versies wisselen mee", MasterStore.MAX_OUD, MasterStore.photoVersions(c, sleutel, sessie, token, id).getJSONArray("back").length());
        assertFalse("foto's versleuteld", new String(db(), StandardCharsets.ISO_8859_1).contains(eerder.substring(40, 120)));
        wijzig(id, "document", "DOC2");
        MasterStore.photo(c, sleutel, sessie, token, id, rev + 1, "back", null, false);
        assertEquals("foto weg: ook de eerdere versies", 0, MasterStore.photoVersions(c, sleutel, sessie, token, id).getJSONArray("back").length());
    }

    /** Gaat er halverwege iets mis, dan verandert er niets (ook het logboek niet). */
    @Test public void allesOfNiets() throws Exception {
        String id = bewaar("persoon", "P", f("naam", "Eerst")).getString("id");
        int regels = logboek().length();
        mislukt(() -> MasterStore.transaction(c, sleutel, sessie, token, (d, k, h) -> {
            d.execSQL("DELETE FROM records");
            throw new Exception("omgevallen");
        }));
        // Wel klaar, maar het laatste stapje erbuiten mislukt
        mislukt(() -> MasterStore.scanCreate(c, sleutel, sessie, token, id, "paspoort", new JSONObject(), () -> { throw new Exception("bewaren mislukt"); }));
        assertEquals(1, lijst().length());
        assertEquals("Eerst", lees(id).getJSONObject("fields").getString("naam"));
        assertEquals("alleen de regels van lezen en bekijken erbij", regels + 3, logboek().length());
    }

    private JSONArray logboek() throws Exception { return MasterStore.audit(c, sleutel, sessie, token, 0).getJSONArray("events"); }

    @Test public void logboekZonderWaarden() throws Exception {
        String id = bewaar("persoon", "P", f("naam", "Geheimenaam", "bsn", "123456782")).getString("id");
        wijzig(id, "naam", "Andergeheim");
        String l = logboek().toString();
        assertTrue(l.contains("\"create\"") && l.contains("\"update\"") && l.contains("\"naam\""));
        assertFalse(l, l.contains("Geheimenaam") || l.contains("Andergeheim") || l.contains("123456782"));
    }

    /** Veranderd buiten de app om, of beschadigd: een melding, en het bestand blijft zoals het is. */
    @Test public void schadeWordtHerkendEnNietOverschreven() throws Exception {
        bewaar("persoon", "A", f("naam", "A"));
        bewaar("persoon", "B", f("naam", "B"));
        byte[] goed = db();
        for (String sql : new String[]{"UPDATE records SET rev=rev+1", "DELETE FROM records WHERE rowid=1", "DELETE FROM events WHERE seq=1", "DELETE FROM events", "UPDATE control SET body=x'00'",
                "DELETE FROM control", "CREATE TABLE extra(x)", "UPDATE records SET body=(SELECT body FROM records ORDER BY id LIMIT 1)"}) {
            try (SQLiteDatabase d = SQLiteDatabase.openDatabase(MasterStore.file(c).getPath(), null, SQLiteDatabase.OPEN_READWRITE)) { d.execSQL(sql); }
            byte[] kapot = db();
            mislukt(this::lijst);
            mislukt(() -> bewaar("persoon", "C", f("naam", "C")));
            assertArrayEquals(sql, kapot, db());
            schrijf(MasterStore.file(c), goed);
        }
        byte[] geenDatabase = "geen database".getBytes(StandardCharsets.UTF_8);
        schrijf(MasterStore.file(c), geenDatabase);
        mislukt(this::lijst);
        assertArrayEquals(geenDatabase, db());
        schrijf(MasterStore.file(c), goed);
        SecretKey echt = sleutel;
        open();
        mislukt(this::lijst); // een andere sleutel
        sleutel = echt;
        assertEquals(2, lijst().length());
        MasterStore.reset(c);
        assertFalse(MasterStore.exists(c));
        assertTrue("sessie dicht na wissen", mislukt(this::lijst).contains("Ontgrendel"));
    }
}
