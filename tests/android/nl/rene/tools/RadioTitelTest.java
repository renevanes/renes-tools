package nl.rene.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** De titel op de radio: een laat antwoord van de vorige zender, of van vóór een pauze, telt niet meer. */
public class RadioTitelTest extends Toestel {
    private ServiceController<RadioService> dienst;
    private RadioService s;
    private Zender oud, nieuw;

    /** Een zender op deze computer die zijn titel (ICY) pas geeft als het mag. */
    static final class Zender {
        final ServerSocket ss;
        final CountDownLatch gevraagd = new CountDownLatch(1), mag = new CountDownLatch(1), klaar = new CountDownLatch(1);
        final String titel;
        Zender(String titel) throws Exception {
            this.titel = titel;
            ss = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(this::dien, "proef-zender");
            t.setDaemon(true);
            t.start();
        }
        void dien() {
            try (Socket k = ss.accept()) {
                byte[] b = new byte[4096];
                k.getInputStream().read(b);
                gevraagd.countDown();
                mag.await(20, TimeUnit.SECONDS);
                byte[] meta = ("StreamTitle='" + titel + "';").getBytes(StandardCharsets.UTF_8);
                int blok = (meta.length + 15) / 16;
                ByteArrayOutputStream uit = new ByteArrayOutputStream();
                uit.write(("HTTP/1.0 200 OK\r\nicy-metaint: 16\r\nContent-Type: audio/mpeg\r\nContent-Length: " + (17 + blok * 16) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                uit.write(new byte[16]);
                uit.write(blok);
                uit.write(java.util.Arrays.copyOf(meta, blok * 16));
                OutputStream o = k.getOutputStream();
                o.write(uit.toByteArray());
                o.flush();
            } catch (Exception ignored) {
            } finally { klaar.countDown(); }
        }
        String json() throws Exception { return new JSONObject().put("name", titel).put("url", "http://127.0.0.1:" + ss.getLocalPort() + "/r").toString(); }
    }

    @Before public void radioKlaar() throws Exception {
        oud = new Zender("Oud - Liedje");
        nieuw = new Zender("Nieuw - Liedje");
        dienst = Robolectric.buildService(RadioService.class).create();
        s = dienst.get();
        synchronized (RadioService.recent) { RadioService.recent.clear(); }
        RadioService.title = "";
        RadioService.info = "{}";
    }

    @After public void radioWeg() throws Exception {
        oud.mag.countDown(); nieuw.mag.countDown();
        dienst.destroy();
        oud.ss.close(); nieuw.ss.close();
        RadioService.station = null; RadioService.status = "stopped"; RadioService.title = "";
        synchronized (RadioService.recent) { RadioService.recent.clear(); }
    }

    private void speelt(Zender z) throws Exception { RadioService.station = z.json(); RadioService.status = "playing"; s.startMeta(); }

    /** Tot de titel er is (of de tijd om is). */
    private static void wacht(String titel) throws Exception {
        for (int i = 0; i < 200 && !titel.equals(RadioService.title); i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20); }
    }

    /** Een antwoord dat er niet door mag komen de tijd geven om er toch te komen. */
    private static void even(Zender z) throws Exception {
        assertTrue(z.klaar.await(10, TimeUnit.SECONDS));
        for (int i = 0; i < 25; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20); }
    }

    @Test public void deTitelVanDeZender() throws Exception {
        nieuw.mag.countDown();
        speelt(nieuw);
        wacht("Nieuw - Liedje");
        assertEquals("Nieuw - Liedje", RadioService.title);
        assertEquals("Liedje", new JSONObject(RadioService.info).getString("song"));
        assertEquals(1, RadioService.recent.size());
    }

    @Test public void eenLaatAntwoordVanDeVorigeZenderTeltNiet() throws Exception {
        speelt(oud);
        assertTrue(oud.gevraagd.await(10, TimeUnit.SECONDS));
        Radio.prefs(c).edit().putBoolean("timeshift", false).commit();
        s.handle(RadioService.PLAY, nieuw.json()); // een andere zender
        assertEquals("connecting", RadioService.status);
        oud.mag.countDown(); // het antwoord van de vorige komt pas nu
        even(oud);
        assertEquals("", RadioService.title);
        nieuw.mag.countDown();
        speelt(nieuw);
        wacht("Nieuw - Liedje");
        assertEquals("Nieuw - Liedje", RadioService.title);
        assertEquals(1, RadioService.recent.size());
    }

    @Test public void naEenPauzeKomtErGeenTitelMeerBij() throws Exception {
        speelt(oud);
        assertTrue(oud.gevraagd.await(10, TimeUnit.SECONDS));
        RadioService.status = "connecting"; // zonder echte speler zou pauzeren anders stoppen
        s.handle(RadioService.PAUSE, null);
        assertEquals("paused", RadioService.status);
        oud.mag.countDown();
        even(oud);
        assertEquals("", RadioService.title);
        assertEquals("{}", RadioService.info);
    }
}
