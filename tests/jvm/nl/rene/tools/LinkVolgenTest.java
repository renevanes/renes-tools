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
