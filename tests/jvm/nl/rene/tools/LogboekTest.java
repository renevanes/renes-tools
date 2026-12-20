package nl.rene.tools;

import nl.rene.kern.Logboek;

import java.util.List;

/** Foutlogboek meesturen: alleen nieuwe meldingen, en opgeschoond (geen e-mail, nummers, rekeningen, sleutels, adressen, paden). */
public final class LogboekTest {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    static String rep(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }

    static String melding(String tijd, String soort, String tekst) { return tijd + " [" + soort + "] v1.245 (1245)\n" + tekst + "\n\n"; }

    public static void main(String[] args) {
        nl.rene.kern.Updater.app(App.updateGegevens()); nl.rene.kern.Kern.omgeving(new KernOmgeving()); // zoals App.onCreate
        String a = melding("2026-11-24 10:00:00", "STAMGEGEVENS", "beide zijden (pdf): niet gelukt, reden beelden");
        String b = melding("2026-11-24 10:05:00", "CRASH", "thread main\njava.lang.IllegalStateException: x\n\tat nl.rene.tools.Podcasts.open(Podcasts.java:72)");
        String c = melding("2026-11-24 10:05:00", "JS", "fout @x.js:12");
        String log = a + b + c;

        List<String> m = Logboek.meldingen(log);
        check(m.size() == 3 && m.get(1).contains("Podcasts.java:72"), "drie meldingen, stapel blijft bij de melding: " + m.size());
        check(Logboek.meldingen("los tekstje zonder kop\n").isEmpty(), "tekst zonder kopregel telt niet");

        // De eerste keer alles; daarna alleen wat nieuw is
        String[] eerst = Logboek.nieuw(log, "");
        check(eerst[0].contains("STAMGEGEVENS") && eerst[0].contains("[JS]") && eerst[1].equals(Logboek.merk(m.get(2))), "eerste keer: alles");
        check(Logboek.nieuw(log, eerst[1])[0].isEmpty(), "niets nieuw");
        String d = melding("2026-11-24 11:00:00", "BACKUP", "klaar");
        String[] daarna = Logboek.nieuw(log + d, eerst[1]);
        check(daarna[0].contains("[BACKUP]") && !daarna[0].contains("[JS]") && !daarna[0].contains("STAMGEGEVENS"), "alleen de nieuwe melding");
        // Twee meldingen in dezelfde seconde: de tweede gaat niet verloren
        String[] tot2 = Logboek.nieuw(a + b, "");
        String[] na2 = Logboek.nieuw(log, tot2[1]);
        check(na2[0].contains("[JS]") && !na2[0].contains("[CRASH]"), "zelfde seconde, na de laatst verstuurde");
        // Logboek ingekort (de laatst verstuurde staat er niet meer): alles vanaf dat tijdstip
        String[] kort = Logboek.nieuw(c + d, Logboek.merk(m.get(1)));
        check(kort[0].contains("[JS]") && kort[0].contains("[BACKUP]"), "na inkorten: vanaf het tijdstip");
        // Hooguit MAX tekens: de nieuwste
        StringBuilder groot = new StringBuilder();
        for (int i = 0; i < 3000; i++) groot.append(melding(String.format("2026-11-24 %02d:%02d:%02d", i / 3600, (i / 60) % 60, i % 60), "JS", "fout nummer " + i + " met wat extra tekst"));
        String[] veel = Logboek.nieuw(groot.toString(), "");
        check(veel[0].length() <= Logboek.MAX + 100 && veel[0].contains("fout nummer 2999") && !veel[0].contains("fout nummer 0 "), "begrensd, de nieuwste blijven");

        // Opschonen
        String vies = "mail rene@example.nl, bel 06-12345678 of +31 6 1234 5678, IBAN NL91 ABNA 0417 1643 00 en NL91ABNA0417164300,"
                + " bsn 123456782, sleutel github_pat_ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789, link https://voorbeeld.nl/pad?x=1,"
                + " content://com.android.providers/document/42, pad /storage/emulated/0/Download/paspoort.pdf,"
                + " tijd 2026-11-24 10:00:00, versie 1.245 (1245), at nl.rene.tools.Podcasts.open(Podcasts.java:72)";
        String schoon = Logboek.schoon(vies);
        for (String weg : new String[]{"rene@example.nl", "12345678", "1234 5678", "NL91", "0417", "123456782", "github_pat_", "voorbeeld.nl", "content://", "paspoort.pdf", "/storage"})
            check(!schoon.contains(weg), "weg: " + weg + " in " + schoon);
        for (String blijft : new String[]{"2026-11-24 10:00:00", "1.245 (1245)", "Podcasts.java:72", "nl.rene.tools.Podcasts.open"})
            check(schoon.contains(blijft), "blijft: " + blijft + " in " + schoon);
        // Inhoud uit een kapot JSON-bestand (Android zet de hele tekst in de foutmelding)
        String json = melding("2026-11-24 12:00:00", "CHECKIN", "vragen kapot, apart gezet: org.json.JSONException: Unterminated string at character 31 of {\"vraag\":\"Hoe slaap je\",\"antwoord\":\"slecht door de buren\"}")
                + melding("2026-11-24 12:00:01", "CRASH", "thread x\norg.json.JSONException: End of input at character 5 of {\"a\":\n\tat org.json.JSONTokener.syntaxError(JSONTokener.java:449)");
        String js = Logboek.schoon(json);
        check(!js.contains("buren") && !js.contains("Hoe slaap") && js.contains("at character 31 of [inhoud]") && js.contains("JSONTokener.java:449"), "JSON-inhoud weg, stapel blijft: " + js);
        // Meer soorten: paden met spaties, losse bestandsnamen, kleine letters, IP, postcode, andere adressen
        String meer = Logboek.schoon("open /storage/emulated/0/Documents/Paspoort Rene van Es.pdf (No such file)\n"
                + "kon Huurcontract Jansen.pdf niet lezen\nnl91 abna 0417 1643 00\nvpn 192.168.1.20 en fe80::1c2b:3a4d en 2001:db8:85a3:0:0:8a2e:370:7334\n"
                + "adres 3011 AB Rotterdam\nwww.mijnbank.nl/login en bank.nl/inloggen wss://x.y/z intent://scan#Intent;end\n"
                + "Podcasts.java:72 toestand.json app.js:12 nl.rene.tools.App.log(App.java:150)");
        for (String weg : new String[]{"Paspoort", "Rene van Es", "Huurcontract", "Jansen", "abna", "0417", "192.168", "fe80", "2001:db8", "3011 AB", "mijnbank", "bank.nl", "x.y", "intent://"})
            check(!meer.contains(weg), "weg: " + weg + " in " + meer);
        for (String blijft : new String[]{"(No such file)", "Podcasts.java:72", "toestand.json", "app.js:12", "nl.rene.tools.App.log(App.java:150)"})
            check(meer.contains(blijft), "blijft: " + blijft + " in " + meer);
        // Stapel van JavaScript: het eigen adres gaat eruit, regel en kolom blijven
        String jsStapel = Logboek.schoon("belofte: TypeError: x is null\n    at f (https://app.renes-tools.local/:1234:56)");
        check(jsStapel.contains("at f (:1234:56)"), "JS-stapel houdt regel en kolom: " + jsStapel);
        String anderMerk = Logboek.schoon("at g (https://app.renes-spelletjes.local/:7:8)");
        check(anderMerk.contains("at g (:7:8)"), "ook het eigen adres van een andere app: " + anderMerk);
        // Een lange regel (geen stapelregel) wordt ingekort
        StringBuilder lang = new StringBuilder("tekst ");
        for (int i = 0; i < 100; i++) lang.append("woord ");
        check(Logboek.schoon(lang.toString()).length() <= Logboek.MAX_REGEL + 20, "lange regel ingekort");

        // Dezelfde melding twee keer in dezelfde seconde: de tweede gaat niet verloren
        String dubbel = melding("2026-11-24 13:00:00", "JS", "zelfde");
        String[] een = Logboek.nieuw(dubbel, "");
        String[] twee = Logboek.nieuw(dubbel + dubbel, een[1]);
        check(twee[0].contains("zelfde") && !twee[1].equals(een[1]), "tweede gelijke melding is nieuw: " + twee[1]);
        check(Logboek.nieuw(dubbel + dubbel, twee[1])[0].isEmpty(), "daarna niets nieuws");
        // Ingekort: de markering staat erboven, ook bij een achterstand na eerder versturen
        String[] achter = Logboek.nieuw(groot.toString(), Logboek.merk(Logboek.meldingen(groot.toString()).get(0)));
        check(veel[0].startsWith("…(oudere meldingen weggelaten)") && achter[0].startsWith("…(oudere meldingen weggelaten)"), "markering bij inkorten");

        // Hooguit eens per uur (behalve na een vastloper, dat regelt plan)
        long nu = 1_800_000_000_000L;
        check(Logboek.wachtTijd(0, nu, false) == Logboek.WACHT_MS && Logboek.wachtTijd(nu - 2 * Logboek.UUR, nu, false) == Logboek.WACHT_MS, "lang geleden: na een paar minuten");
        check(Logboek.wachtTijd(nu - 10 * 60_000L, nu, false) == Logboek.UUR - 10 * 60_000L && Logboek.wachtTijd(nu + 60_000L, nu, false) == Logboek.WACHT_MS, "net verstuurd: wacht tot het uur om is (klok terug: gewoon)");
        // Iets wat misging: hooguit eens per kwartier, nooit sneller dan een paar minuten
        check(Logboek.wachtTijd(nu - 10 * 60_000L, nu, true) == Logboek.WACHT_MS && Logboek.wachtTijd(nu - 2 * 60_000L, nu, true) == Logboek.KWARTIER - 2 * 60_000L
                && Logboek.wachtTijd(0, nu, true) == Logboek.WACHT_MS, "probleem: per kwartier");
        // Plannen: nooit een wachtende of lopende verzending steeds verder vooruit schuiven (dan gaat er nooit iets weg)
        long w5 = Logboek.WACHT_MS;
        check(Logboek.besluit(nu, 0, false, w5, false) == w5 && Logboek.besluit(nu, nu - 60_000, false, w5, false) == w5, "niets gepland (of de vorige is klaar): plannen");
        check(Logboek.besluit(nu, nu + 3 * 60_000, true, w5, false) == -1, "taak komt nog op tijd: niets doen");
        check(Logboek.besluit(nu, nu - 10 * 60_000, true, w5, false) == -1 && Logboek.besluit(nu, nu - 10 * 60_000, true, w5, true) == -1,
                "taak is aan de beurt, wacht op internet of loopt: niet opnieuw plannen (ook niet na een vastloper)");
        check(Logboek.besluit(nu, nu + 50 * 60_000, true, w5, false) == w5, "taak pas over 50 minuten en er ging iets mis: vervroegen");
        check(Logboek.besluit(nu, nu + 50 * 60_000, true, 50 * 60_000, false) == -1, "gewone melding: gaat met de taak van het uur mee");
        check(Logboek.besluit(nu, 0, true, w5, false) == -1 && Logboek.besluit(nu, 0, true, w5, true) == w5, "onbekend wanneer: laten, behalve na een vastloper");
        // Een stroom meldingen (elke 20 s) met een taak die steeds net te laat start: de taak blijft staan en gaat weg
        long op = 0, t = nu;
        boolean weg = false;
        for (int i = 0; i < 360 && !weg; i++, t += 20_000) {
            long bs = Logboek.besluit(t, op, op != 0, w5, false);
            if (bs >= 0) op = t + bs;
            if (op != 0 && t >= op + 40_000) weg = true; // de taak start 40 s na zijn tijd
        }
        check(weg && op <= nu + w5 + 60_000, "stroom van meldingen houdt het versturen niet tegen");
        check(Logboek.probleem("STAMGEGEVENS", "document (pdf): niet herkend, 2 van 2 pagina's") && Logboek.probleem("FACTUREN", "ophalen mislukt (website)")
                && Logboek.probleem("DRAAD", "") && Logboek.probleem("CRASH", null) && Logboek.probleem("TOILET", "scan mislukt: Exception")
                && Logboek.probleem("PODCAST", "speler: opnieuw verbinden (vastgelopen)"), "probleem herkend");
        check(!Logboek.probleem("NIEUWS", "bijgewerkt: 5 van 5 bronnen") && !Logboek.probleem("BACKUP", "backup-map gecontroleerd: 17 punten, 0 fouten")
                && !Logboek.probleem("PODCAST", "vanzelf downloaden (periode): 1") && !Logboek.probleem("SIGNAAL", null), "gewone melding is geen probleem");
        check(Logboek.probleemIn(melding("2026-11-24 13:00:00", "NIEUWS", "bijgewerkt: 5 van 5 bronnen") + melding("2026-11-24 13:01:00", "FACTUREN", "ophalen mislukt (website)"))
                && !Logboek.probleemIn(melding("2026-11-24 13:00:00", "NIEUWS", "bijgewerkt: 5 van 5 bronnen")) && !Logboek.probleemIn(""), "probleem in een stuk logboek");
        // Het pad mag van Statistiek.zet
        check(Logboek.pad(nu, "ab12cd34").matches("(?:diagnose|logboek)/[A-Za-z0-9T_-]{1,120}\\.txt"), "pad: " + Logboek.pad(nu, "ab12cd34"));
        // Meer soorten foutmeldingen met inhoud; mooi opgemaakte JSON met een lege regel
        String waarde = Logboek.schoon("org.json.JSONException: Value {\"naam\":\"Jan Jansen\"} of type org.json.JSONObject cannot be converted to JSONArray\n"
                + "java.lang.NumberFormatException: For input string: \"Jansen 12\"\n"
                + "org.json.JSONException: Unterminated object at character 3 of {\n\n  \"naam\": \"Piet Pietersen\"\n}");
        check(!waarde.contains("Jan Jansen") && !waarde.contains("Jansen 12") && !waarde.contains("Pietersen") && waarde.contains("of type org.json.JSONObject cannot be converted"), "inhoud uit Value/For input string/opgemaakte JSON weg: " + waarde);
        String tekstFout = Logboek.schoon("org.json.JSONException: Value Jan Jansen woont op de Kade of type java.lang.String cannot be converted to JSONObject\n"
                + "org.json.JSONException: Value {\"a\":\"x Value y\",\"naam\":\"Klaas\"} at naam of type org.json.JSONObject cannot be converted to JSONArray\n"
                + "ab12 NL91 ABNA 0417 1643 00 en ComponentInfo{nl.rene.tools/nl.rene.tools.App}");
        check(!tekstFout.contains("Jansen") && !tekstFout.contains("Kade") && !tekstFout.contains("Klaas") && !tekstFout.contains("x Value") && !tekstFout.contains("ABNA")
                && tekstFout.contains("of type java.lang.String cannot be converted") && tekstFout.contains("nl.rene.tools.App}"), "tekst als JSON, Value in de waarde, IBAN na een woord: " + tekstFout);
        check(Logboek.schoon(json + melding("2026-11-24 12:00:02", "BACKUP", "klaar")).contains("[BACKUP]"), "de volgende melding blijft staan");
        // Geen valse treffers: eenheden, hashes en het woord erna blijven
        String vals = Logboek.schoon("model 2048 MB vrij, cache 1024 KB, scherm 1080 HD, hash ab12cd34ef56ab78 en sha, BE68539007547034 test");
        for (String blijft : new String[]{"2048 MB", "1024 KB", "1080 HD", "ab12cd34ef56ab78 en sha", " test"})
            check(vals.contains(blijft), "blijft: " + blijft + " in " + vals);
        check(!vals.contains("BE68539007547034") && Logboek.ibanOk("NL91 ABNA 0417 1643 00") && !Logboek.ibanOk("NL91 ABNA 0417 1643 01"), "IBAN met controlegetal: " + vals);
        check(Logboek.schoon("open Mijnbank.nl/login en Api.GitHub.com").equals("open [adres] en [adres]") && Logboek.schoon("at nl.rene.tools.App$Visible.x(App.java:3)").contains("nl.rene.tools.App$Visible"), "domeinen in hoofdletters weg, klassennamen blijven");

        // Opschonen blijft lineair: ook lange, rare tekst gaat snel (Android kan een zoekopdracht niet afbreken)
        for (String rare : new String[]{rep("a", 100_000), rep("a.", 50_000), rep("1.", 50_000), rep(". ", 50_000), rep(":", 100_000), rep("ab12 ", 20_000), rep("Value ", 20_000), rep("NL91 ", 20_000), rep(" of type org.json.JSONObject cannot be converted", 3_000), rep("ab12 ", 20_000), rep("Value x at y of type z cannot be converted ", 2_000)}) {
            long t0 = System.nanoTime();
            Logboek.schoon(rare);
            check((System.nanoTime() - t0) / 1_000_000 < 5_000, "opschonen te traag op rare tekst");
        }
        System.out.println("LogboekTest ok");
    }
}
