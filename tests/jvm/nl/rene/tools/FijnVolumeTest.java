package nl.rene.tools;

/** Fijner volume met de knoppen: welke stap van Android en hoeveel zachter daarbinnen. */
public class FijnVolumeTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-4; }

    public static void main(String[] a) {
        // Keuzes
        check(FijnVolume.norm(1.5) == 1.5 && FijnVolume.norm(2) == 2 && FijnVolume.norm(3) == 3 && FijnVolume.norm(4) == 4, "geldige keuzes");
        check(FijnVolume.norm(0) == FijnVolume.STANDAARD && FijnVolume.norm(7) == FijnVolume.STANDAARD && FijnVolume.norm(1.4) == FijnVolume.STANDAARD && FijnVolume.STANDAARD == 3, "onbekend = standaard (3 keer zo fijn)");
        check(FijnVolume.norm(1.5f) == 1.5 && FijnVolume.norm(3f) == 3, "ook als float bewaard");
        check(FijnVolume.raster(2) == 2 && FijnVolume.druk(2) == 1 && FijnVolume.raster(3) == 3 && FijnVolume.druk(3) == 1 && FijnVolume.raster(4) == 4 && FijnVolume.druk(4) == 1, "hele keuzes: één eenheid per druk");
        check(FijnVolume.raster(1.5) == 3 && FijnVolume.druk(1.5) == 2, "1,5 keer zo fijn: raster van 3, twee eenheden per druk");

        // Stap van Android: naar boven afgerond, binnen min..max
        check(FijnVolume.stap(0, 3, 0, 15) == 0, "niveau 0 = stil");
        check(FijnVolume.stap(1, 3, 0, 15) == 1 && FijnVolume.stap(3, 3, 0, 15) == 1 && FijnVolume.stap(4, 3, 0, 15) == 2, "afronden naar boven");
        check(FijnVolume.stap(45, 3, 0, 15) == 15 && FijnVolume.stap(99, 3, 0, 15) == 15, "niet boven het hoogste");
        check(FijnVolume.stap(0, 3, 1, 15) == 1, "niet onder het laagste van het toestel");

        // Precies op een stap van Android: gewoon vol (geen eigen versterking)
        check(FijnVolume.gain(9, 3, 3, -30, -27) == 1f, "op een stap: 1");
        // Tussen twee stappen: in dB ertussen (stap van 3 dB, 1 en 2 fijne stappen eronder)
        check(near(FijnVolume.gain(8, 3, 3, -30, -27), Math.pow(10, -1.0 / 20)), "1/3 stap lager = 1 dB zachter");
        check(near(FijnVolume.gain(7, 3, 3, -30, -27), Math.pow(10, -2.0 / 20)), "2/3 stap lager = 2 dB zachter");
        // Elke fijne stap klinkt zachter dan de vorige, en geen sprong bij de grens
        float vorige = 2f; boolean dalend = true;
        for (int v = 9; v >= 4; v--) { int s = FijnVolume.stap(v, 3, 0, 15); float g = FijnVolume.gain(v, 3, s, -27 - 3 * (3 - s + 1), -27 - 3 * (3 - s));
            double db = -27 - 3 * (3 - s) + 20 * Math.log10(g); if (db >= vorige) dalend = false; vorige = (float) db; }
        check(dalend, "van niveau 9 naar 4: telkens zachter");
        // Onbekende of vreemde dB: een vaste stap
        check(near(FijnVolume.gain(8, 3, 3, Double.NaN, -27), Math.pow(10, -FijnVolume.STAP_DB / 3 / 20)), "onbekend: vaste stap van 2,5 dB");
        check(near(FijnVolume.gain(8, 3, 3, -27, -27), Math.pow(10, -FijnVolume.STAP_DB / 3 / 20)), "Bluetooth (geen verschil in dB): vaste stap");
        // Van stilte naar stap 1: rechtlijnig
        check(near(FijnVolume.gain(1, 3, 1, Double.NEGATIVE_INFINITY, -50), 1.0 / 3) && near(FijnVolume.gain(2, 4, 1, Double.NEGATIVE_INFINITY, -50), 0.5), "onderste stap: deel van stap 1");
        check(FijnVolume.gain(5, 1, 5, -20, -18) == 1f, "fijn 1: niets eigens");

        // Een druk: één fijne stap; snel achter elkaar of vasthouden: naar de volgende hele stap van Android
        check(FijnVolume.doel(9, 3, 1, -1, false) == 8 && FijnVolume.doel(9, 3, 1, 1, false) == 10, "losse druk: één fijne stap");
        check(FijnVolume.doel(9, 3, 1, -1, true) == 6 && FijnVolume.doel(8, 3, 1, -1, true) == 6 && FijnVolume.doel(7, 3, 1, -1, true) == 6, "snel omlaag: naar de hele stap eronder");
        check(FijnVolume.doel(9, 3, 1, 1, true) == 12 && FijnVolume.doel(10, 3, 1, 1, true) == 12 && FijnVolume.doel(11, 3, 1, 1, true) == 12, "snel omhoog: naar de hele stap erboven");
        check(FijnVolume.doel(2, 3, 1, -1, true) == 0 && FijnVolume.doel(0, 3, 1, -1, true) == 0, "snel omlaag: niet onder 0");
        check(FijnVolume.doel(5, 1, 1, -1, true) == 4, "fijn 1: gewoon één stap");
        // Van heel hard (45) naar zacht (15) met vasthouden: net zo veel drukken als zonder fijn volume (10)
        int v = 45, n = 0; while (v > 15) { v = FijnVolume.doel(v, 3, 1, -1, true); n++; }
        check(n == 10, "vasthouden: 10 drukken van stap 15 naar 5 (" + n + ")");

        // 1,5 keer zo fijn: elke druk tweederde stap van Android, gelijkmatig, en het hoogste wordt precies bereikt
        int k15 = FijnVolume.raster(1.5), d15 = FijnVolume.druk(1.5);
        check(FijnVolume.doel(9, k15, d15, 1, false) == 11 && FijnVolume.doel(9, k15, d15, -1, false) == 7, "1,5: een losse druk = twee eenheden");
        check(FijnVolume.doel(9, k15, d15, 1, true) == 12 && FijnVolume.doel(11, k15, d15, -1, true) == 9, "1,5: snel = naar de hele stap van Android");
        v = 0; n = 0; while (v < 45) { v = Math.min(45, FijnVolume.doel(v, k15, d15, 1, false)); n++; }
        check(n == 23, "1,5: 23 drukken van stil naar het hoogste bij 15 stappen (" + n + ")");
        boolean gelijk = true; double vorigePos = 0;
        for (int w = 2; w <= 44; w += 2) { int s = FijnVolume.stap(w, k15, 0, 15); float g = FijnVolume.gain(w, k15, s, -27 - 2.5 * (15 - s + 1), -27 - 2.5 * (15 - s));
            double pos = s - (s <= 1 ? 1 - g : -20 * Math.log10(g) / 2.5); if (Math.abs(pos - vorigePos - 2.0 / 3) > 1e-3) gelijk = false; vorigePos = pos; }
        check(gelijk, "1,5: elke druk precies tweederde stap van Android harder");
        v = 45; n = 0; while (v > 15) { v = FijnVolume.doel(v, k15, d15, -1, true); n++; }
        check(n == 10, "1,5: vasthouden net zo vlot als zonder fijn volume (" + n + ")");
        // Wanneer telt een druk als snel
        check(FijnVolume.reeks(0, 100, true) == 1 && FijnVolume.reeks(1, 200, true) == 2, "snel achter elkaar telt op");
        check(FijnVolume.reeks(0, 450, true) == 1 && FijnVolume.reeks(0, FijnVolume.SNEL_MS, true) == 0, "de eerste herhaling bij vasthouden (±450 ms) telt al als snel");
        check(FijnVolume.doel(45, 3, 1, 1, true) == 48 && FijnVolume.stap(48, 3, 0, 15) == 15, "boven het hoogste: de stap blijft het hoogste (naar() kapt af)");
        check(FijnVolume.stap(FijnVolume.doel(3, 3, 1, -1, true), 3, 1, 15) == 1, "laagste stap van het toestel 1: blijft 1");
        check(FijnVolume.reeks(3, 900, true) == 0 && FijnVolume.reeks(3, 100, false) == 0 && FijnVolume.reeks(3, -1, true) == 0, "te laat, andere richting of eerste druk: opnieuw");
        // Eén druk op de knop (wens van Rene, 15-12-2026): klein, gemiddeld of groot; snel drukken blijft zoals het was
        check(FijnVolume.perDruk("groot").equals("groot") && FijnVolume.perDruk("raar").equals("klein") && FijnVolume.perDruk((String) null).equals("klein"), "onbekende keuze: klein");
        check(FijnVolume.hele("klein", false) == 0 && FijnVolume.hele("klein", true) == 1, "klein: een fijne stap, snel een hele");
        check(FijnVolume.hele("gemiddeld", false) == 1 && FijnVolume.hele("gemiddeld", true) == 1, "gemiddeld: altijd een hele stap");
        check(FijnVolume.hele("groot", false) == 2 && FijnVolume.hele("groot", true) == 2, "groot: twee hele stappen, ook snel");
        check(FijnVolume.doel(9, 3, 1, 1, 0) == 10 && FijnVolume.doel(10, 3, 1, 1, 1) == 12 && FijnVolume.doel(10, 3, 1, 1, 2) == 15 && FijnVolume.doel(10, 3, 1, -1, 2) == 6, "hele stappen vanaf een fijn niveau: eerst naar de hele stap");
        check(FijnVolume.doel(2, 3, 1, -1, 2) == 0, "twee hele stappen omlaag: niet onder 0");
        v = 45; n = 0; while (v > 3) { v = FijnVolume.doel(v, 3, 1, -1, FijnVolume.hele("groot", false)); n++; }
        check(n == 7, "groot: 7 losse drukken van stap 15 naar stap 1 (" + n + ")");
        // Tussenstapjes voor de schuif (wens van Rene, 15-12-2026) en een grote stap op telefoons met veel stappen
        check(FijnVolume.norm(1.25) == 1.25 && FijnVolume.norm(1.75) == 1.75 && FijnVolume.norm(2.5) == 2.5, "tussenstapjes zijn geldig");
        check(FijnVolume.raster(1.25) == 5 && FijnVolume.druk(1.25) == 4 && FijnVolume.raster(1.75) == 7 && FijnVolume.druk(1.75) == 4
                && FijnVolume.raster(2.5) == 5 && FijnVolume.druk(2.5) == 2, "raster en druk van de tussenstapjes");
        double eerder = 1;
        for (double x : FijnVolume.KEUZES) { check(x > eerder, "keuzes oplopend"); eerder = x; }
        check(FijnVolume.groteStap(15) == 1 && FijnVolume.groteStap(25) == 2 && FijnVolume.groteStap(160) == 11 && FijnVolume.groteStap(0) == 1 && FijnVolume.groteStap(7) == 1, "grote stap: zo'n vijftiende");
        // 160 stappen (OPPO), 1,5 keer zo fijn: raster 3, 480 eenheden; groot = 22 stappen van Android per druk
        int r16 = FijnVolume.raster(1.5), d16 = FijnVolume.druk(1.5), g = FijnVolume.groteStap(160);
        v = 160 * r16; n = 0; while (v > 0) { v = FijnVolume.doel(v, r16, d16, -1, FijnVolume.hele("groot", false) * g); n++; }
        check(n == 8, "160 stappen, groot: 8 drukken van vol naar stil (" + n + ")");
        v = 160 * r16; n = 0; while (v > 0) { v = FijnVolume.doel(v, r16, d16, -1, FijnVolume.hele("gemiddeld", false) * g); n++; }
        check(n == 15, "160 stappen, gemiddeld: 15 drukken van vol naar stil (" + n + ")");
        check(FijnVolume.doel(0, r16, d16, 1, FijnVolume.hele("klein", false) * g) == d16, "klein blijft een fijn stapje");

        // Configureerbare stapgroottes (%), vasthouden/snel drukken, spelerstap en maximumvolume (wens van Rene, 18-12-2026)
        check(FijnVolume.stapPct(-3) == 0 && FijnVolume.stapPct(5) == 5 && FijnVolume.stapPct(99) == FijnVolume.STAP_MAX, "stapPct begrensd");
        check(FijnVolume.snelPct(-1) == 0 && FijnVolume.snelPct(10) == 10 && FijnVolume.snelPct(50) == FijnVolume.STAP_MAX, "snelPct begrensd");
        check(FijnVolume.snelNa(-1) == 0 && FijnVolume.snelNa(2) == 2 && FijnVolume.snelNa(9) == FijnVolume.SNEL_NA_MAX, "snelNa begrensd");
        check(FijnVolume.spelerPct(-1) == -1 && FijnVolume.spelerPct(0) == 0 && FijnVolume.spelerPct(-5) == 0 && FijnVolume.spelerPct(8) == 8 && FijnVolume.spelerPct(99) == FijnVolume.STAP_MAX, "spelerPct genormaliseerd");
        check(FijnVolume.maxPct(0) == 100 && FijnVolume.maxPct(100) == 100 && FijnVolume.maxPct(150) == 100 && FijnVolume.maxPct(5) == FijnVolume.MAX_MIN && FijnVolume.maxPct(75) == 75, "maxPct begrensd");
        check(FijnVolume.laagste(100, 0) == 100 && FijnVolume.laagste(60, 30) == 30 && FijnVolume.laagste(40, 70) == 40 && FijnVolume.laagste(100, 10) == 10, "avondgrens: de laagste geldt");
        check(FijnVolume.bovengrens(100, 10) == 10, "avondgrens mag onder het minimum van het maximumvolume");
        check(FijnVolume.bovengrens(45, 100) == 45 && FijnVolume.bovengrens(45, 60) == 27 && FijnVolume.bovengrens(160, 50) == 80, "bovengrens op schaal");
        check(FijnVolume.stapPctVanDruk("klein") == 0 && FijnVolume.stapPctVanDruk("gemiddeld") == 7 && FijnVolume.stapPctVanDruk("groot") == 13, "legacy druk naar procent");
        check(FijnVolume.drukVanStapPct(0).equals("klein") && FijnVolume.drukVanStapPct(5).equals("gemiddeld") && FijnVolume.drukVanStapPct(12).equals("groot"), "procent naar legacy druk");

        // Hele Android-stappen: op 160-staps telefoon (OPPO) pakt elk heel percentage (1..25) hele Android-stappen (geen gain-vertraging)
        boolean alleHeel160 = true;
        for (int p = 1; p <= 25; p++) if (FijnVolume.heleAndroidStap(160, p) <= 0) alleHeel160 = false;
        check(alleHeel160 && FijnVolume.heleAndroidStap(160, 5) == 8 && FijnVolume.heleAndroidStap(160, 10) == 16, "160 stappen: 1..25% altijd hele Android-stappen");
        check(FijnVolume.heleAndroidStap(15, 2) == 0 && FijnVolume.heleAndroidStap(15, 5) == 0 && FijnVolume.heleAndroidStap(15, 7) == 1 && FijnVolume.heleAndroidStap(15, 13) == 2 && FijnVolume.heleAndroidStap(15, 20) == 3, "15 stappen: 2%/5% fijn, 7%/13%/20% heel");

        // kiesPct en spelerKiesPct
        check(FijnVolume.kiesPct(0, 7, 2, 0, false) == 0 && FijnVolume.kiesPct(0, 7, 2, 1, false) == 0 && FijnVolume.kiesPct(0, 7, 2, 2, false) == 7 && FijnVolume.kiesPct(0, 7, 2, 0, true) == 7, "standaard kiesPct");
        check(FijnVolume.kiesPct(3, 10, 1, 0, false) == 3 && FijnVolume.kiesPct(3, 10, 1, 1, false) == 10, "snel vanaf 2e druk");
        check(FijnVolume.kiesPct(3, 10, 0, 5, false) == 3 && FijnVolume.kiesPct(3, 10, 0, 0, true) == 10, "snelNa 0: alleen bij vasthouden");
        check(FijnVolume.kiesPct(4, 0, 1, 5, true) == 4, "snelPct 0: altijd dezelfde stap");
        check(FijnVolume.spelerKiesPct(0, 5) == 5 && FijnVolume.spelerKiesPct(-1, 5) == FijnVolume.ECHT_FIJN && FijnVolume.spelerKiesPct(2, 5) == 2, "spelerKiesPct");

        // hoorbaarDoel: elke druk minstens zo'n 1 dB
        double[] c160 = new double[161]; for (int i = 1; i <= 160; i++) c160[i] = -60 + i * 0.375; // 0,375 dB per stap
        int n160 = 35 * 4;
        int op = FijnVolume.hoorbaarDoel(n160, 4, 1, 1, 160, c160, 11), neer = FijnVolume.hoorbaarDoel(n160, 4, 1, -1, 160, c160, 11);
        check(op == 38 * 4 && neer == 32 * 4, "160 stappen van 0,375 dB: drie hele stappen per druk (" + op + ", " + neer + ")");
        double[] c15 = new double[16]; for (int i = 1; i <= 15; i++) c15[i] = -45 + i * 3; // 3 dB per stap
        check(FijnVolume.hoorbaarDoel(30, 3, 1, 1, 15, c15, 1) == 31 && FijnVolume.hoorbaarDoel(30, 3, 1, -1, 15, c15, 1) == 29, "15 stappen van 3 dB: één fijn stapje (1 dB) blijft");
        double[] c15b = new double[16]; for (int i = 1; i <= 15; i++) c15b[i] = -30 + i * 2; // 2 dB per stap, vier keer zo fijn
        check(FijnVolume.hoorbaarDoel(40, 4, 1, 1, 15, c15b, 1) == 42, "2 dB per stap, 4x fijn: twee fijne stapjes");
        check(FijnVolume.hoorbaarDoel(n160, 4, 1, 1, 160, (double[]) null, 11) == n160 + 2, "onbekende curve: STAP_DB per stap");
        check(FijnVolume.hoorbaarDoel(n160 + 6, 4, 1, -1, 160, c160, 11) == 34 * 4, "tussen twee stappen omlaag: eerst naar de stap eronder, dan verder");
        check(FijnVolume.hoorbaarDoel(640, 4, 1, 1, 160, c160, 11) == 640 && FijnVolume.hoorbaarDoel(637, 4, 1, 1, 160, c160, 11) == 640 && FijnVolume.hoorbaarDoel(4, 4, 1, -1, 160, c160, 11) == 3, "aan de rand: bovenaan meteen naar het hoogste, van stap 1 naar stil fijn");
        double[] cKlein = new double[161]; for (int i = 1; i <= 160; i++) cKlein[i] = -20 + i * 0.06; // bijna vlak: hooguit cap stappen
        check(FijnVolume.hoorbaarDoel(n160, 4, 1, 1, 160, cKlein, 11) == (35 + 11) * 4, "bijna vlakke curve: hooguit een grote stap");
        check(FijnVolume.binnenGrens(38 * 4, 35 * 4, 640, 1, 20) == 35 * 4 && FijnVolume.binnenGrens(20, 10, 640, 1, 100) == 20, "binnenGrens");
        double[] cMini = new double[161]; for (int i = 1; i <= 160; i++) cMini[i] = -20 + i * 0.01;
        check(FijnVolume.hoorbaarDoel(n160, 4, 1, 1, 160, cMini, 11) == (35 + 11) * 4, "heel kleine stappen: hele stappen, hooguit een grote stap");
        int[] gevraagd = {0};
        FijnVolume.hoorbaarDoel(n160, 4, 1, 1, 160, (FijnVolume.Curve) i -> { gevraagd[0]++; return c160[i]; }, 11);
        check(gevraagd[0] <= 12, "alleen de nodige stappen opgevraagd (" + gevraagd[0] + ")");

        // doelStap: fijn, procentueel op 15 en 160 stappen, en maximumvolume
        check(FijnVolume.doelStap(9, 15, 3, 1, 1, 0, 100) == 10 && FijnVolume.doelStap(9, 15, 3, 1, -1, 0, 100) == 8, "doelStap fijn");
        check(FijnVolume.doelStap(15, 15, 3, 1, 1, 5, 100) == 17, "doelStap 15 stappen, 5% = 2 fijne eenheden");
        check(FijnVolume.doelStap(15, 15, 3, 1, 1, 7, 100) == 18, "doelStap 15 stappen, 7% = 1 hele stap (gain 1)");
        check(FijnVolume.doelStap(90, 160, 3, 1, 1, 5, 100) == 114 && FijnVolume.doelStap(90, 160, 3, 1, -1, 5, 100) == 66, "doelStap 160 stappen, 5% = 8 Android-stappen (24 eenheden, gain 1)");
        check(FijnVolume.doelStap(25, 15, 3, 1, 1, 10, 60) == 27, "maximumvolume 60% (27 van 45) kapt harder af");
        check(FijnVolume.doelStap(36, 15, 3, 1, 1, 10, 60) == 36, "al boven maximumvolume: harder verandert niets");
        check(FijnVolume.doelStap(36, 15, 3, 1, -1, 10, 60) == 31, "al boven maximumvolume: zachter werkt gewoon");

        // Spoor voor het logboek: per druk een vaste letter
        check(FijnVolume.letter(true, 9, 10, 4, 4, false, false) == 'F', "letter: alleen fijn volume");
        check(FijnVolume.letter(true, 9, 12, 4, 5, false, false) == 'S', "letter: andere stap van Android");
        check(FijnVolume.letter(true, 27, 27, 9, 9, false, true) == 'G', "letter: tegengehouden door de grens");
        check(FijnVolume.letter(true, 45, 45, 15, 15, false, false) == 'R', "letter: al op het hoogste");
        check(FijnVolume.letter(true, 21, 21, 7, 7, true, false) == 'W', "letter: Android weigerde");
        check(FijnVolume.letter(false, 0, 0, 0, 0, false, false) == 'N', "letter: niet uitgevoerd");
        FijnVolume.spoorTekst(); // leeg beginnen
        check(FijnVolume.spoorTekst() == null, "spoor: niets = null");
        FijnVolume.spoor('k', 1, 'S'); FijnVolume.spoor('k', 1, 'F'); FijnVolume.spoor('t', -1, 'F');
        String sp = FijnVolume.spoorTekst();
        check("volumedrukken 3: S1 F2; laatste: k+S k+F t-F".equals(sp), "spoor als vaste tekst (" + sp + ")");
        check(FijnVolume.spoorTekst() == null, "spoor daarna leeg");
        for (int i = 0; i < FijnVolume.SPOOR_MAX + 5; i++) FijnVolume.spoor('k', 1, 'F');
        sp = FijnVolume.spoorTekst();
        check(sp.startsWith("volumedrukken " + (FijnVolume.SPOOR_MAX + 5) + ": F" + (FijnVolume.SPOOR_MAX + 5)) && (sp.length() - sp.replace("k+F", "").length()) / 3 == FijnVolume.SPOOR_MAX, "spoor: hooguit SPOOR_MAX drukken, telling compleet");

        if (fails > 0) { System.out.println(fails + " fout(en)"); System.exit(1); }
        System.out.println("alles goed");
    }
}
