package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;

/** Bewaren lukt niet (opslag vol of kapot): dat staat één keer in het foutlogboek, zonder namen of paden. */
public final class MisLogTest extends Toestel {

    private String logboek() throws Exception { File f = App.file(c); return f.isFile() ? new String(lees(f), StandardCharsets.UTF_8) : ""; }

    @Test public void eenKeerEnZonderNamen() throws Exception {
        // Een map op de plek van het bestand: bewaren kan dan niet
        appBestand("facturen", "geen map");
        for (int i = 0; i < 3; i++) Facturen.werkBij(c, "geheime-leverancier", new JSONObject().put("t", i));
        String l = logboek();
        assertEquals(l, 2, l.split("toestand bewaren lukt niet", -1).length);
        assertTrue(l, l.contains("[FACTUREN]"));
        assertFalse(l, l.contains("geheime-leverancier") || l.contains(c.getFilesDir().getPath()));
        App.misLog(c, "PROEF", "proef", new java.io.IOException("write failed: ENOSPC (No space left on device)"));
        assertTrue(logboek().contains("proef lukt niet: geen ruimte"));
    }

    /** Is ook het logboek niet te schrijven, dan komt de melding er later alsnog in. */
    @Test public void logboekZelfVol() throws Exception {
        assertTrue(App.file(c).mkdirs());
        App.misLog(c, "PROEF", "later", new java.io.IOException("x"));
        assertTrue(App.file(c).delete());
        App.misLog(c, "PROEF", "later", new java.io.IOException("x"));
        assertTrue(logboek().contains("later lukt niet: IOException"));
    }
}
