package nl.rene.tools;

import org.json.JSONObject;

/** Veilig openen: de weg van een link volgen (LinkVolgen). Zonder internet: alleen wat Tools zelf beslist. */
public class LinkVolgenTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static LinkVolgen.Stap pagina(String html, boolean kort) {
        LinkVolgen.Stap s = new LinkVolgen.Stap();
        LinkVolgen.pagina(s, html, kort);
        return s;
    }

    public static void main(String[] a) throws Exception {
        LinkVolgen.Stap s = pagina("<html><head><meta http-equiv=\"refresh\" content=\"0; url=https://b.example/x?a=1&amp;b=2\"></head></html>", false);
        check("https://b.example/x?a=1&b=2".equals(s.volgende) && "pagina".equals(s.soort), "meta refresh: " + s.volgende);
        s = pagina("<META CONTENT='5;URL=/verder' HTTP-EQUIV='Refresh'>", false);
        check("/verder".equals(s.volgende), "meta refresh andersom en relatief: " + s.volgende);
        s = pagina("<meta http-equiv = \" refresh\" content=\"0;url=/a\"><meta http-equiv=refresh content=0;url=/b>", false);
        check("/a".equals(s.volgende), "meta refresh met spaties: " + s.volgende);
        s = pagina("<meta http-equiv=refresh content=0;url=/b>", false);
        check("/b".equals(s.volgende), "meta refresh zonder aanhalingstekens: " + s.volgende);
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < 20000; i++) lang.append("<meta http-equiv=").append(new String(new char[580]).replace('\0', '\t')).append('>');
        long t0 = System.nanoTime();
        s = pagina(lang.toString(), false);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(s.volgende == null && ms < 3000, "veel witruimte in meta blijft snel: " + ms + " ms");
        s = pagina("<meta name=\"description\" content=\"url=https://niet.example/\">", false);
        check(s.volgende == null, "een gewone meta is geen doorverwijzing");
        s = pagina("<script>window.location.href = \"https:\\/\\/c.example\\/d\";</script>", true);
        check("https://c.example/d".equals(s.volgende) && "script".equals(s.soort), "script op een korte pagina: " + s.volgende);
        s = pagina("<script>location.replace('/e')</script>", true);
        check("/e".equals(s.volgende), "location.replace");
        s = pagina("<script>window.location.href = \"https://c.example/d\";</script>", false);
        check(s.volgende == null, "script op een lange pagina telt niet");
        s = pagina("<script>location = 'javascript:alert(1)'</script>", true);
        check(s.volgende == null, "een script naar javascript: telt niet");
        check(LinkVolgen.tekst("  Inloggen &amp;\n\t bevestigen&nbsp; ").equals("Inloggen & bevestigen"), "titel als gewone tekst");

        String b = "https://a.example/map/pagina?x=1";
        check("https://b.example/c".equals(LinkVolgen.naar(b, "https://b.example/c")), "volgend adres: gewoon");
        check("https://a.example/map/verder".equals(LinkVolgen.naar(b, "verder")), "volgend adres: relatief");
        check("https://b.example/c".equals(LinkVolgen.naar(b, "//b.example/c")), "volgend adres: zonder schema");
        check("https://b.example/c?d=\\e".equals(LinkVolgen.naar(b, "\\\\b.example\\c?d=\\e")), "volgend adres: \\ als / (niet in het zoekdeel): " + LinkVolgen.naar(b, "\\\\b.example\\c?d=\\e"));
        check("https://b.example/c".equals(LinkVolgen.naar(b, "https:\\\\b.example\\c")), "volgend adres: https:\\\\ als https://");
        check("https://b.example/c".equals(LinkVolgen.naar(b, "ht\ntps://b.exa\tmple/c\r\n")), "volgend adres: tabs en regeleinden weg");
        check("https://a.example/map/verder".equals(LinkVolgen.naar(b, "https:verder")), "volgend adres: https:pad = relatief bij hetzelfde schema");
        check("http://b.example/c".equals(LinkVolgen.naar(b, "http:b.example/c")), "volgend adres: http:naam bij een ander schema = die site");
        check("intent://x#Intent;end".equals(LinkVolgen.naar(b, "intent://x#Intent;end")), "volgend adres: ander schema blijft staan");

        JSONObject r = LinkVolgen.volg("javascript:alert(1)");
        check("geen-web".equals(r.optString("reden")) && r.optJSONArray("stappen").length() == 1, "javascript: wordt niet gevolgd");
        r = LinkVolgen.volg("http://127.0.0.1/");
        check("intern".equals(r.optString("reden")), "het toestel zelf: niet gevolgd (" + r.optString("reden") + ")");
        r = LinkVolgen.volg("http://192.168.1.1/");
        check("intern".equals(r.optString("reden")), "het thuisnetwerk: niet gevolgd");
        r = LinkVolgen.volg("http://0x7f.1/");
        check("intern".equals(r.optString("reden")), "een verstopt IP-adres van het toestel: niet gevolgd");
        r = LinkVolgen.volg("http://[::1]/");
        check("intern".equals(r.optString("reden")), "IPv6 van het toestel: niet gevolgd");
        check(!LinkVolgen.UA.contains("wv") && !LinkVolgen.UA.matches(".*Android 1[0-9]; [A-Z0-9]{2,}.*"), "browsernaam zonder model van de telefoon");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
        System.out.println("alles goed");
    }
}
