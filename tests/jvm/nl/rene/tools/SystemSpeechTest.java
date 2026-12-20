package nl.rene.tools;

import nl.rene.kern.Voorlezen;

/** Terugvalstem van de assistent: de foutcodes van Voorlezen (kern) worden de teksten van Tools. */
public class SystemSpeechTest {
    static int fails = 0;
    static void check(boolean ok, String msg) { if (!ok) { fails++; System.out.println("FOUT: " + msg); } }
    public static void main(String[] args) {
        check(SystemSpeech.tekst(Voorlezen.GEEN_STEM).equals(SystemSpeech.NO_ENGINE), "geen stem: wijst naar Instellingen → Spraak");
        check(SystemSpeech.tekst(Voorlezen.GELUID_BEZIG).equals(SystemSpeech.BUSY_AUDIO), "geluid bezig");
        check(SystemSpeech.tekst(Voorlezen.MISLUKT).equals(SystemSpeech.FAILED) && SystemSpeech.tekst("iets") .equals(SystemSpeech.FAILED), "anders: lukte niet");
        System.out.println(fails == 0 ? "Alles goed" : fails + " fout(en)");
        if (fails > 0) System.exit(1);
    }
}
