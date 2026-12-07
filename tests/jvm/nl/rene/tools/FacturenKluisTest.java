package nl.rene.tools;

import org.json.JSONArray;
import org.json.JSONObject;

/** Facturen in de documentenkluis: map, herkomst, eigenschappen, plek in het dossier en de lijsten voor het scherm. */
public class FacturenKluisTest {
    static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }

    public static void main(String[] args) throws Exception {
        // map: Facturen/<leverancier>, zonder schuine strepen of stuurtekens, begrensd
        check("Facturen/KPN Zakelijk".equals(FacturenKluis.map(" KPN Zakelijk ")), "map per leverancier");
        check("Facturen/A-B-C".equals(FacturenKluis.map("A/B\\C")), "geen submappen uit een naam");
        check("Facturen/ab".equals(FacturenKluis.map("a\u0000b\n")), "geen stuurtekens");
        check("Facturen".equals(FacturenKluis.map("")) && "Facturen".equals(FacturenKluis.map(null)), "zonder naam: de map Facturen");
        String lang = FacturenKluis.map(new String(new char[200]).replace('\0', 'x'));
        check(lang.length() <= 60 && lang.startsWith("Facturen/"), "hooguit 60 tekens");

        // extra: herkomst factuur en een koppeling die KluisIndex.meta accepteert
        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        JSONObject ex = FacturenKluis.extra(sha, "KPN", "2026-10-28");
        JSONObject m = KluisIndex.meta(ex);
        check("factuur".equals(m.optString("source")), "herkomst factuur");
        check("factuur".equals(m.getJSONObject("link").optString("kind")) && sha.equals(m.getJSONObject("link").optString("ref")), "koppeling met het dossier");
        check(!FacturenKluis.extra(sha, "KPN", "28-10-2026").getJSONObject("link").has("datum"), "alleen een ISO-datum");

        // bedragen: zoals het dossier ze bewaart → zoals de kluis ze bewaart
        check("1234.56".equals(FacturenKluis.bedragPunt("1.234,56")), "met duizendtallen");
        check("48.37".equals(FacturenKluis.bedragPunt("48,37")), "met komma");
        check("12".equals(FacturenKluis.bedragPunt("€ 12")), "heel bedrag");
        check("".equals(FacturenKluis.bedragPunt("veel")) && "".equals(FacturenKluis.bedragPunt(null)), "geen bedrag");

        // props: soort, partij, datum, bedrag (en niets anders, zoals een factuurnummer)
        JSONObject stuk = new JSONObject().put("sha", sha).put("leverancier", "kpn").put("leverancierNaam", "KPN Zakelijk").put("naam", "Factuur okt.pdf")
                .put("meta", new JSONObject().put("nummer", "F-1001").put("datum", "2026-10-28").put("bedrag", "54,45"));
        JSONObject p = FacturenKluis.props(stuk);
        check("Factuur".equals(p.optString("soort")) && "KPN Zakelijk".equals(p.optString("partij")), "soort en partij");
        check("2026-10-28".equals(p.optString("datum")) && "54.45".equals(p.optString("bedrag")), "datum en bedrag");
        check(!p.has("nummer"), "geen factuurnummer in de kluisindex");
        for (java.util.Iterator<String> it = p.keys(); it.hasNext(); ) check(KluisIndex.FACTUUR_PROPS.contains(it.next()), "alleen de velden die een factuur zet");

        // plek in het dossier: kluis of nog een oud bestand
        JSONObject inKluis = new JSONObject(stuk.toString()).put("plekken", new JSONObject().put("app", FacturenKluis.plek("k1abcdef", 5)));
        JSONObject oud = new JSONObject(stuk.toString()).put("sha", sha.replace('0', 'f')).put("plekken", new JSONObject().put("app", new JSONObject().put("pad", "/x/a.pdf").put("t", 4)));
        JSONObject weg = new JSONObject(stuk.toString()).put("sha", sha.replace('1', 'e')).put("plekken", new JSONObject().put("app", new JSONObject().put("kluis", "k2abcdef").put("t", 3).put("weg", 6)));
        JSONObject vreemd = new JSONObject(stuk.toString()).put("sha", sha.replace('2', 'd')).put("plekken", new JSONObject().put("app", new JSONObject().put("kluis", "../x").put("t", 3)));
        check("k1abcdef".equals(FacturenKluis.kluisId(inKluis)) && !FacturenKluis.omTeZetten(inKluis), "in de kluis");
        check(FacturenKluis.kluisId(oud) == null && FacturenKluis.omTeZetten(oud), "oud bestand: omzetten");
        check(FacturenKluis.kluisId(weg) == null && !FacturenKluis.omTeZetten(weg), "weggehaald: niets");
        check(FacturenKluis.kluisId(vreemd) == null, "alleen een geldig kluis-id");
        check(FacturenKluis.kluisId(new JSONObject()) == null && !FacturenKluis.omTeZetten(new JSONObject()), "zonder plek");

        // lijsten voor het scherm Facturen
        JSONObject dos = new JSONObject().put("a", inKluis.put("opgehaald", 20)).put("b", oud.put("opgehaald", 10)).put("c", weg.put("opgehaald", 30))
                .put("d", new JSONObject(stuk.toString()).put("leverancier", "host").put("plekken", new JSONObject().put("app", FacturenKluis.plek("k3abcdef", 1))));
        java.util.Map<String, Integer> n = Facturen.aantallen(dos);
        check(n.get("kpn") == 2 && n.get("host") == 1, "aantal per leverancier, zonder wat weg is");
        JSONArray l = Facturen.bestanden(dos, "kpn");
        check(l.length() == 2, "twee documenten");
        check("k1abcdef".equals(l.getJSONObject(0).optString("kluis")) && !l.getJSONObject(1).has("kluis"), "nieuwste eerst, met het kluis-id");
        check(!l.getJSONObject(1).has("pad") && !l.getJSONObject(0).has("pad"), "geen paden naar de interface");
        System.out.println("FacturenKluisTest: ok");
    }
}
