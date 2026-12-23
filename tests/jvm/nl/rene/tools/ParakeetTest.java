package nl.rene.tools;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** Spraakmodellen: de gegevens per model, het model voor inspreken, en bij Parakeet het knippen en de regels met hun tijd. */
public final class ParakeetTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static String tekst(List<JSONObject> l) throws Exception {
        StringBuilder b = new StringBuilder();
        for (JSONObject o : l) b.append(o.getString("text")).append(" [").append(o.getJSONObject("offsets").getLong("from")).append('-').append(o.getJSONObject("offsets").getLong("to")).append("] ");
        return b.toString().trim();
    }

    /** Hard geluid (een blokgolf), met stilte van van tot tot (samples). */
    static short[] geluid(int n, int van, int tot) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = i >= van && i < tot ? 0 : (short) (i / 40 % 2 == 0 ? 8000 : -8000);
        return s;
    }

    public static void main(String[] a) throws Exception {
        modellen();
        inspreken();
        gestopt();
        knippen();
        regels();
        System.out.println(fails == 0 ? "Alles geslaagd" : fails + " mislukt");
        if (fails > 0) System.exit(1);
    }

    static void modellen() {
        HashSet<String> ids = new HashSet<>(), bestanden = new HashSet<>();
        for (Transcribe.Model m : Transcribe.MODELS) {
            long som = 0;
            boolean ok = m.delen.length > 0;
            for (Transcribe.Deel d : m.delen) {
                som += d.size;
                ok &= d.url.startsWith("https://huggingface.co/") && d.url.endsWith("/" + new java.io.File(d.file).getName()) && d.sha256.matches("[0-9a-f]{64}") && d.size > 0
                        && !d.file.contains("..") && bestanden.add(d.file);
            }
            check(ok && ids.add(m.id), m.id + ": bestanden met https-adres, grootte en controlegetal");
            check(som == m.size && m.file.equals(m.delen[m.delen.length - 1].file), m.id + ": grootte is de som, het laatste bestand telt als compleet");
            java.util.regex.Matcher mb = java.util.regex.Pattern.compile("\\((\\d+) MB\\)").matcher(m.label);
            check(mb.find() && (Math.abs(Integer.parseInt(mb.group(1)) - m.size / 1e6) < 1 || Math.abs(Integer.parseInt(mb.group(1)) - m.size / 1048576.0) < 1), m.id + ": de grootte in de naam klopt");
        }
        check(ids.containsAll(Arrays.asList("base", "small", "parakeet", "turbo")), "vier spraakmodellen");
        Transcribe.Model p = Transcribe.model("parakeet");
        long grootste = 0;
        for (Transcribe.Deel d : p.delen) grootste = Math.max(grootste, d.size);
        check(p.parakeet && p.delen.length == 4 && p.delen[3].size == grootste, "Parakeet: vier bestanden, het grote als laatste");
        for (Transcribe.Deel d : p.delen) check(d.url.matches(".*/resolve/[0-9a-f]{40}/.*"), "Parakeet: vaste versie van " + new java.io.File(d.file).getName());
        check(p.groot() && Transcribe.model("turbo").groot() && !Transcribe.model("base").groot() && !Transcribe.model("small").groot(), "alleen de grote modellen volgen Alleen via wifi");
    }

    static void inspreken() {
        HashSet<String> alles = new HashSet<>(Arrays.asList("base", "small", "parakeet", "turbo"));
        for (String id : new String[]{"base", "small", "parakeet"}) check(id.equals(Transcribe.voorInspreken(id, alles)), "inspreken met het gekozen model: " + id);
        check("parakeet".equals(Transcribe.voorInspreken("turbo", alles)), "Turbo gekozen: inspreken met Parakeet");
        check("small".equals(Transcribe.voorInspreken("turbo", new HashSet<>(Arrays.asList("base", "small", "turbo")))), "zonder Parakeet: Nauwkeurig");
        check("base".equals(Transcribe.voorInspreken("turbo", new HashSet<>(Arrays.asList("base", "turbo")))), "anders Snel");
        check("turbo".equals(Transcribe.voorInspreken("turbo", new HashSet<>(Collections.singletonList("turbo")))), "alleen Turbo: dan die");
        check("small".equals(Transcribe.reserve("parakeet", alles, false)) && "small".equals(Transcribe.reserve("parakeet", alles, true)), "Parakeet kan niet: Nauwkeurig neemt het over");
        HashSet<String> pt = new HashSet<>(Arrays.asList("parakeet", "turbo"));
        check("turbo".equals(Transcribe.reserve("parakeet", pt, false)) && Transcribe.reserve("parakeet", pt, true) == null, "alleen Turbo over: wel voor een gesprek, niet om bij het inspreken op te wachten");
        check("base".equals(Transcribe.reserve("small", new HashSet<>(Arrays.asList("small", "base")), true)), "een model dat weg is, vervangt zichzelf niet");
    }

    /** De app stopte bij het starten: geteld per geïnstalleerde app. */
    static void gestopt() {
        check(Parakeet.mis("2@17", 17) == 2 && Parakeet.mis("1@17", 17) == 1, "geteld");
        check(Parakeet.mis("2@17", 18) == 0, "een nieuwe app probeert het weer");
        for (String s : new String[]{null, "", "2", "@17", "x@17", "-3@17"}) check(Parakeet.mis(s, 17) == 0, "onleesbaar telt niet: " + s);
    }

    static void knippen() {
        int r = Parakeet.RATE, vol = Parakeet.STUK, zoek = Parakeet.ZOEK;
        int k = Parakeet.knip(geluid(vol, 14 * r, 14 * r + r / 2), zoek);
        check(k > 14 * r && k < 14 * r + r / 2, "geknipt in de stilte: " + k);
        k = Parakeet.knip(geluid(vol, 3 * r, 4 * r), zoek);
        check(k > vol - zoek && k <= vol, "stilte te vroeg: toch in het laatste stuk (nooit een heel kort stuk): " + k);
        k = Parakeet.knip(new short[vol], zoek);
        check(k > vol - r && k <= vol, "alles even stil: zo laat mogelijk: " + k);
        check(Parakeet.knip(new short[r], zoek) == r, "korter dan het zoekstuk: het hele stuk");
        check(vol <= 30 * r && zoek < vol, "stukken blijven kort genoeg voor het geheugen");
    }

    static void regels() throws Exception {
        String[] d = {" Go", "ed", "en", " dag", ".", " Hoe", " gaat", " het", "?"};
        float[] t = {0.2f, 0.4f, 0.5f, 0.8f, 1.0f, 1.2f, 1.5f, 1.7f, 1.9f}, l = {.1f, .1f, .1f, .1f, .1f, .1f, .1f, .1f, .1f};
        check("Goeden dag. [200-1100] Hoe gaat het? [1200-2000]".equals(tekst(Parakeet.regels(d, t, l, 0, 20000))), "zinnen worden regels: " + tekst(Parakeet.regels(d, t, l, 0, 20000)));
        check("Goeden dag. [20200-21100] Hoe gaat het? [21200-22000]".equals(tekst(Parakeet.regels(d, t, l, 20000, 40000))), "tijden tellen vanaf het begin van de opname");
        String s = tekst(Parakeet.regels(new String[]{" ja", " nee"}, new float[]{0, 3}, new float[]{.2f, .2f}, 0, 5000));
        check("ja [0-200] nee [3000-3200]".equals(s), "een lange pauze: nieuwe regel: " + s);
        s = tekst(Parakeet.regels(new String[]{" Het", " kost", " ", "4", ",", "5", "0", "."}, new float[]{0, .1f, .2f, .3f, .4f, 2.0f, 2.1f, 2.2f}, null, 0, 5000));
        check(s.startsWith("Het kost 4,50. ["), "een getal blijft heel, ook bij een pauze erin: " + s);
        s = tekst(Parakeet.regels(new String[]{" dr", ".", " Jansen", " belt", "."}, new float[]{0, .1f, .2f, .3f, .4f}, null, 0, 5000));
        check(s.startsWith("dr. Jansen belt."), "een afkorting breekt de zin niet: " + s);
        s = tekst(Parakeet.regels(new String[]{" kwart", " over", " 10", ".", " K", "unt", " u"}, new float[]{0, .1f, .2f, .3f, .4f, .5f, .6f}, null, 0, 5000));
        check(s.startsWith("kwart over 10. [") && s.contains("] Kunt u ["), "een getal aan het einde van een zin: nieuwe regel: " + s);
        check(Parakeet.regels(new String[]{" op", " 3", ".", " mei"}, new float[]{0, .1f, .2f, .3f}, null, 0, 5000).size() == 1, "een getal midden in een zin: één regel");
        check(Parakeet.regels(null, null, null, 0, 10).isEmpty() && Parakeet.regels(new String[0], null, null, 0, 10).isEmpty() && Parakeet.regels(new String[]{" "}, new float[]{0}, null, 0, 10).isEmpty(), "niets herkend: geen regels");
        s = tekst(Parakeet.regels(new String[]{"\u2581hallo", "\u2581daar"}, null, null, 100, 300));
        check(s.startsWith("hallo daar [100-") && Parakeet.regels(new String[]{" x"}, new float[]{9}, new float[]{9}, 0, 1000).get(0).getJSONObject("offsets").getLong("to") == 1000, "andere spatietekens en ontbrekende tijden; nooit voorbij het einde: " + s);
    }
}
