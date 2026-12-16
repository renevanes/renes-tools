package nl.rene.tools;

import org.json.JSONObject;

/** Concepten van een ontvangen reisverzoek: id, geldigheid, wat er bewaard mag worden en wanneer een concept verloopt. */
public class ReisConceptTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // ---------- id ----------
        check("abc123-0".equals(ReisConcept.id(new JSONObject().put("id", "abc123").put("index", 0))), "id = Gmail-id en de bijlage");
        check("".equals(ReisConcept.id(new JSONObject().put("id", "../x").put("index", 0))), "geen pad in het id");
        check("".equals(ReisConcept.id(new JSONObject().put("id", "abc"))), "zonder bijlage geen id");
        check("".equals(ReisConcept.id(null)), "zonder mail geen id");
        check(ReisConcept.geldig("abc-1") && ReisConcept.geldig("A_b-c-12"), "geldige id's");
        check(!ReisConcept.geldig("abc") && !ReisConcept.geldig("a/b-1") && !ReisConcept.geldig("abc-123") && !ReisConcept.geldig(null), "ongeldige id's");

        // ---------- staat: alleen bekende velden ----------
        StringBuilder lang = new StringBuilder();
        for (int i = 0; i < 500; i++) lang.append('x');
        JSONObject in = new JSONObject().put("wie", "gever1").put("plaats", "Rotterdam").put("sig", true).put("klaar", false)
                .put("bsn", "123456782").put("geheim", "ja").put("datum", lang.toString())
                .put("kopieLink", new JSONObject().put("kind", "id").put("ref", "r1").put("nummer", "XY123"))
                .put("waarden", new JSONObject().put("kind-naam", "Jansen").put("../x", "nee").put("getal", 5).put("lang", lang.toString()));
        JSONObject s = ReisConcept.staat(in);
        check("gever1".equals(s.optString("wie")) && "Rotterdam".equals(s.optString("plaats")) && s.optBoolean("sig"), "bekende velden blijven");
        check(!s.has("bsn") && !s.has("geheim"), "onbekende velden gaan weg");
        check(s.optString("datum").length() == 200, "korte tekst: hooguit 200 tekens");
        check(s.getJSONObject("kopieLink").has("ref") && !s.getJSONObject("kopieLink").has("nummer"), "koppeling van de kopie: geen nummers");
        JSONObject w = s.getJSONObject("waarden");
        check("Jansen".equals(w.optString("kind-naam")) && !w.has("../x") && !w.has("getal") && w.optString("lang").length() == 400, "waarden: alleen tekst met een nette naam, hooguit 400 tekens");
        check(ReisConcept.staat(new JSONObject()).getJSONObject("waarden").length() == 0, "lege staat kan");

        // ---------- verlopen ----------
        long dag = 86_400_000L, nu = 1_800_000_000_000L;
        check(!ReisConcept.verlopen(nu - 29 * dag, nu, 30), "na 29 dagen nog bewaard (30)");
        check(ReisConcept.verlopen(nu - 30 * dag, nu, 30), "na 30 dagen weg");
        check(ReisConcept.verlopen(nu - 2 * dag, nu, 1) && !ReisConcept.verlopen(nu - dag / 2, nu, 0), "minstens één dag");
        check(ReisConcept.verlopen(nu + 2 * dag, nu, 30), "klok ver terug: weg");
        check(!ReisConcept.verlopen(nu + dag / 2, nu, 30), "klok iets terug: blijft");
        check(ReisConcept.verlopen(0, nu, 30), "zonder tijd: weg");
        check(ReisConcept.volgende() < ReisConcept.volgende(), "vragen op volgorde");

        // ---------- ingevulde tekst naar punten vanaf linksboven ----------
        byte[] pdf = PdfPlatTest.pdf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>");
        org.json.JSONArray tk = ReisVerzoek.teksten(new PdfSplit(pdf), java.util.Arrays.asList(
                new PdfPlat.Tekst(0, new double[]{100, 600, 300, 620}, "Jansen"), new PdfPlat.Tekst(3, new double[]{0, 0, 1, 1}, "x")));
        JSONObject t0 = tk.getJSONObject(0);
        check(tk.length() == 1 && t0.getDouble("x") == 100 && t0.getDouble("y") == 222 && t0.getDouble("w") == 200 && t0.getDouble("h") == 20 && "Jansen".equals(t0.getString("t")),
                "tekst op zijn plek vanaf linksboven; een pagina die er niet is telt niet");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
