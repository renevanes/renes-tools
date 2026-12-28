package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** De uitkomst van een kiezer of toestemming komt bij het brugdeel dat hem vroeg, en maar bij één (BrugDeel, ModuleBrug.delen). */
public class BrugUitkomstTest extends Toestel {
    private MainActivity a;
    private BrugDeel[] delen;

    @Before public void maak() {
        a = Robolectric.buildActivity(MainActivity.class).get(); // zonder onCreate: alleen de brugdelen
        delen = new ModuleBrug(a).delen();
    }

    /** Een tool kan een bestand uit de app zelf kiezen (Bron): elke naam in de interface heeft precies één deel. */
    @Test public void elkeKiezerVanDeInterfaceHeeftEenDeel() throws Exception {
        Set<String> namen = new TreeSet<>();
        List<Path> js;
        try (Stream<Path> s = Files.walk(Paths.get("web/src/script"))) { js = s.filter(p -> p.toString().endsWith(".js")).collect(Collectors.toList()); }
        for (Path p : js) {
            Matcher m = Pattern.compile("kiezer: ?'([a-z]+)'").matcher(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            while (m.find()) namen.add(m.group(1));
        }
        assertTrue("genoeg kiezers gevonden: " + namen, namen.size() >= 14);
        Set<Integer> codes = new TreeSet<>();
        for (String n : namen) {
            int van = 0;
            for (BrugDeel d : delen) if (d.kiezer(n) >= 0) { van++; codes.add(d.kiezer(n)); }
            assertEquals("kiezer " + n, 1, van);
        }
        assertEquals("elke kiezer een eigen code", namen.size(), codes.size());
        for (BrugDeel d : delen) assertEquals(-1, d.kiezer("bankafschrift")); // bewust niet bij Bankzaken
    }

    /** Weggetikt (of een onbekende code): hooguit één deel zegt "van mij", en er gaat niets mis. */
    @Test public void eenUitkomstIsVanEenDeel() {
        int herkend = 0;
        for (int req = 0; req < 5000; req++) {
            int van = 0;
            for (BrugDeel d : delen) if (d.resultaat(req, Activity.RESULT_CANCELED, null)) van++;
            assertTrue("code " + req + " is van " + van + " delen", van <= 1);
            herkend += van;
        }
        assertTrue(herkend + " codes met een deel", herkend >= 30);
    }

    /** Elke code die een deel zelf gebruikt voor een kiezer van een bestand komt bij dat deel terug. */
    @Test public void kiezerEnUitkomstHorenBijElkaar() {
        for (String n : Arrays.asList("pdf", "pdfdoc", "pdfview", "pdfbeeld", "handtekening", "idkopie", "vergelijken", "kluis", "factuur", "boek", "betalen", "stamgegevens", "foto", "doclezer"))
            for (BrugDeel d : delen) if (d.kiezer(n) >= 0) assertTrue(n, d.resultaat(d.kiezer(n), Activity.RESULT_CANCELED, null));
    }

    @Test public void eenToestemmingGeeftDeCameraAlleenAlsHetMag() {
        for (int code : new int[]{BetalenBridge.REQ_CAM, VpnBridge.REQ_CAM, KlembordBridge.REQ_CAM, FacturenBridge.REQ_BON_CAM}) {
            for (BrugDeel d : delen) d.toestemming(code, true);
            assertTrue("camera na ja: " + code, a.camAllowed);
            for (BrugDeel d : delen) d.toestemming(code, false);
            assertFalse("geen camera na nee: " + code, a.camAllowed);
        }
        // Brief scannen: ook na een ja niet zolang de kluis op slot is
        for (BrugDeel d : delen) if (d instanceof KluisBridge) d.toestemming(83, true);
        assertFalse(a.camAllowed);
    }

    @Test public void gekozenBestanden() {
        Uri een = Uri.parse("content://proef/1"), twee = Uri.parse("content://proef/2");
        Intent i = new Intent().setData(een);
        assertEquals(een, BrugDeel.gekozen(Activity.RESULT_OK, i));
        assertEquals(null, BrugDeel.gekozen(Activity.RESULT_CANCELED, i));
        assertEquals(null, BrugDeel.gekozen(Activity.RESULT_OK, null));
        assertEquals(Arrays.asList(een), BrugDeel.alleGekozen(Activity.RESULT_OK, i));
        ClipData c = ClipData.newRawUri("", een);
        c.addItem(new ClipData.Item(twee));
        i.setClipData(c);
        assertEquals(Arrays.asList(een, twee), BrugDeel.alleGekozen(Activity.RESULT_OK, i));
        assertTrue(BrugDeel.alleGekozen(Activity.RESULT_CANCELED, i).isEmpty());
    }

    /** Vóór onCreate (of als het venster meteen weer dicht gaat) is er nog geen brug: dan gebeurt er niets. */
    @Test public void zonderBrugGebeurtErNiets() {
        a.onActivityResult(27, Activity.RESULT_OK, new Intent());
        a.onRequestPermissionsResult(41, new String[0], new int[0]);
        assertEquals(-1, a.kiezer("kluis"));
        assertEquals(null, a.deel(KluisBridge.class));
    }
}
