package nl.rene.tools;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** De eigen wachtwoordkluis: formaat, bewerken, samenvoegen met KeePass en Bitwarden, generator. Alleen verzonnen gegevens. */
public class WachtwoordKluisTest {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static void check(boolean ok, String wat) { if (!ok) throw new AssertionError(wat); }

    static WachtwoordLijst.Item bron(String id, String titel, String gebruiker, String pw) {
        WachtwoordLijst.Item i = new WachtwoordLijst.Item(titel, gebruiker, pw, "", Collections.singletonList("voorbeeld.nl"));
        i.bronId = id;
        return i;
    }

    static WachtwoordKluis.Item vind(WachtwoordKluis k, String titel) {
        for (WachtwoordKluis.Item i : k.items) if (i.titel.equals(titel)) return i;
        return null;
    }

    public static void main(String[] a) throws Exception {
        formaat();
        momentopname();
        bewerken();
        samenvoegen();
        importVoorbeeld();
        verschil();
        weggehaald();
        verdwenen();
        nietTeLezen();
        bitwarden();
        generator();
        mappen();
        opschonen();
        herkomst();
        mappenBeheren();
        bronMapHernoemd();
        backup();
        prullenbak();
        versies();
        instellingen();
        authenticatorLijst();
        codesVol();
        weergave();
        authenticator();
        System.out.println("WachtwoordKluisTest OK");
    }

    /** Een 2FA-sleutel en herstelcodes die in Tools bij een item uit een bron gezet zijn, gaan nooit verloren door die bron. */
    static void authenticator() {
        String t1 = "GEZDGNBVGY3TQOJQ", t2 = "MFRGGZDFMZTWQ2LK";
        WachtwoordKluis k = new WachtwoordKluis();
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Arrays.asList(bron("u1", "Mail", "rene", "p1"), bron("u2", "Bank", "rene", "p2")), 10);
        String id = k.items.get(0).id;
        WachtwoordKluis.Item i = k.zoek(id).kopie();
        i.totp = t1; i.codes = " aa-1 \n\n✓bb-2\r\n";
        check(!WachtwoordKluis.gelijk(k.zoek(id), i), "niet gelijk");
        k.bewaar(i, 20);
        i = k.zoek(id);
        check(i.codes.equals("aa-1\n✓ bb-2") && WachtwoordKluis.codesOver(i.codes) == 1, "codes netjes");
        check(!i.eigen && i.versies.size() == 1, "blijft de bron volgen");
        // De bron verandert het wachtwoord: dat komt binnen, zonder verschil, en de sleutel en codes blijven
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Arrays.asList(bron("u1", "Mail", "rene", "p3"), bron("u2", "Bank", "rene", "p2")), 30);
        check(u.bijgewerkt == 1 && u.conflict == 0 && k.zoek(id).wachtwoord.equals("p3") && k.zoek(id).totp.equals(t1) && k.zoek(id).codes.startsWith("aa-1"), "bron wist niets");
        // Zelf aangepast en dan de versie van de bron nemen: ook dan blijven ze
        i = k.zoek(id).kopie(); i.wachtwoord = "eigen"; k.bewaar(i, 40);
        check(k.zoek(id).eigen, "eigen");
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Arrays.asList(bron("u1", "Mail", "rene", "p4"), bron("u2", "Bank", "rene", "p2")), 50);
        check(k.zoek(id).conflict != null && k.neemOver(id, 60), "verschil");
        check(k.zoek(id).wachtwoord.equals("p4") && k.zoek(id).totp.equals(t1) && !k.zoek(id).codes.isEmpty() && !k.zoek(id).eigen, "neemOver houdt de sleutel");
        // Zegt de bron hetzelfde op de sleutel na, dan is er geen verschil
        i = k.zoek(id).kopie(); i.wachtwoord = "p5"; k.bewaar(i, 70);
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Arrays.asList(bron("u1", "Mail", "rene", "p5"), bron("u2", "Bank", "rene", "p2")), 80);
        check(k.zoek(id).conflict == null && !k.zoek(id).eigen && k.zoek(id).totp.equals(t1), "weer gelijk");
        // De bron krijgt zelf een sleutel: die geldt, de oude staat in de eerdere versies
        WachtwoordLijst.Item b = bron("u1", "Mail", "rene", "p5"); b.totp = t2;
        k.samenvoegen(WachtwoordKluis.BITWARDEN, java.util.Arrays.asList(b, bron("u2", "Bank", "rene", "p2")), 90);
        check(k.zoek(id).totp.equals(t2) && k.zoek(id).versies.get(0).inhoud.totp.equals(t1), "sleutel van de bron");
        // Weg uit de bron: met iets van Tools erin blijft het item (los), anders naar de prullenbak
        u = k.samenvoegen(WachtwoordKluis.BITWARDEN, Collections.singletonList(bron("u9", "Nieuw", "x", "y")), 100);
        check(u.losgemaakt == 1 && u.weg == 1 && k.zoek(id) != null && k.zoek(id).bron.isEmpty() && k.prullenbak.size() == 1, "nooit de 2FA kwijt");
        // Codes afstrepen en bewerken; een eerdere versie terugzetten neemt de codes mee
        int versies = k.zoek(id).versies.size();
        check(k.codeGebruikt(id, 0, true) && WachtwoordKluis.codesOver(k.zoek(id).codes) == 0 && !k.codeGebruikt(id, 0, true) && !k.codeGebruikt(id, 5, true), "afstrepen");
        check(k.codeGebruikt(id, 0, false) && k.zoek(id).codes.equals("aa-1\n✓ bb-2") && k.zoek(id).versies.size() == versies, "toch niet gebruikt");
        check(k.zetCodes(id, "cc-3", 110) && !k.zetCodes(id, "cc-3\n", 110) && k.zoek(id).versies.size() == versies + 1, "nieuwe codes");
        check(k.herstelVersie(id, 0, 120) && k.zoek(id).codes.equals("aa-1\n✓ bb-2"), "versie terug");
        StringBuilder lang = new StringBuilder();
        for (int n = 0; n < 2000; n++) lang.append("code-").append(n).append('\n');
        check(WachtwoordKluis.schoneCodes(lang.toString()).length() <= WachtwoordKluis.MAX_CODES, "begrensd");
    }

    static void importVoorbeeld() {
        for (String bron : Arrays.asList(WachtwoordKluis.KEEPASS, WachtwoordKluis.BITWARDEN)) {
            WachtwoordKluis k = new WachtwoordKluis();
            k.samenvoegen(bron, Arrays.asList(bron("a", "Mail", "oud", "oud-geheim"),
                    bron("b", "Weg", "oud", "oud-geheim"), bron("c", "Conflict", "oud", "oud-geheim")), 1);
            WachtwoordKluis.Item zelf = vind(k, "Conflict").kopie();
            zelf.wachtwoord = "lokaal-geheim"; k.bewaar(zelf, 2);
            String eerst = k.json();
            WachtwoordKluis kandidaat = k.kopieVoorImport();
            List<String> regels = new ArrayList<>();
            WachtwoordKluis.Uitkomst u = kandidaat.samenvoegen(bron,
                    Arrays.asList(bron("a", "Mail", "nieuw", "bron-geheim"),
                            bron("c", "Conflict", "nieuw", "bron-geheim"), bron("d", "Nieuw", "", "")),
                    null, 3, regels, false);
            check(k.json().equals(eerst), "het voorbeeld mag de huidige kluis niet wijzigen");
            check(u.nieuw == 1 && u.bijgewerkt == 1 && u.weg == 1 && u.conflict == 1);
            check(regels.size() == 2 && regels.get(0).contains("gebruikersnaam") && regels.get(1).contains("wachtwoord"));
            check(!regels.toString().contains("-geheim"));
            check(vind(kandidaat, "Weg") == null && kandidaat.prullenbak.size() == 1);
            check(vind(kandidaat, "Mail").wachtwoord.equals("bron-geheim"));
            check(vind(kandidaat, "Conflict").wachtwoord.equals("lokaal-geheim"));
        }
    }

    /** Bewaren zet de kluis op een eigen draad om naar JSON: de momentopname moet alles bevatten en los staan van de kluis. */
    static void momentopname() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = "Fietsclub"; i.gebruiker = "lid@voorbeeld.nl"; i.wachtwoord = "eerste"; i.map = "Hobby/Sport";
        k.bewaar(i, 1000);
        WachtwoordKluis.Item j = k.zoek(i.id).kopie(); j.wachtwoord = "tweede"; j.favoriet = true;
        k.bewaar(j, 2000);
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bibliotheek", "boekenwurm", "pw1")), 3000);
        k.verwijder(vind(k, "Bibliotheek").id, 4000);
        k.hernoemMap("Hobby", "Vrije tijd");
        k.sorteer();
        String eerst = k.json();
        WachtwoordKluis vast = k.kopieVoorImport();
        check(vast.json().equals(eerst), "momentopname gelijk aan de kluis");
        check(!vast.items.get(0).versies.isEmpty() && !vast.prullenbak.isEmpty(), "versies en prullenbak in de momentopname");
        WachtwoordKluis.Item later = k.zoek(i.id).kopie(); later.wachtwoord = "derde"; later.titel = "Anders";
        k.bewaar(later, 5000);
        k.verwijder(i.id, 6000);
        check(vast.json().equals(eerst), "momentopname verandert niet mee");
    }

    static void formaat() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = "Fietsclub"; i.gebruiker = "lid@voorbeeld.nl"; i.wachtwoord = "geheim-één"; i.websites = new ArrayList<>(Arrays.asList("fietsclub.voorbeeld"));
        i.notitie = "regel 1\nregel 2";
        k.bewaar(i, 1000);
        check(!i.id.isEmpty() && i.gemaakt == 1000 && i.bron.isEmpty());
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bibliotheek", "boekenwurm", "pw1")), 2000);
        k.verwijder(vind(k, "Bibliotheek").id);
        WachtwoordKluis terug = WachtwoordKluis.lees(k.json());
        check(terug.items.size() == 1 && terug.json().equals(k.json()), "rondgang");
        WachtwoordKluis.Item t = terug.items.get(0);
        check(t.titel.equals("Fietsclub") && t.wachtwoord.equals("geheim-één") && t.notitie.equals("regel 1\nregel 2"));
        check(terug.weg.contains("keepass:u1"));
        // Een nieuwer formaat of iets anders wordt geweigerd (nooit overschrijven).
        for (String fout : new String[]{"{\"format\":2,\"items\":[]}", "{\"items\":[]}", "[]", "{\"format\":1}"}) {
            try { WachtwoordKluis.lees(fout); throw new AssertionError("had moeten weigeren: " + fout); }
            catch (org.json.JSONException verwacht) { }
        }
        // Onbekende velden en een vreemde id: netjes gelezen, vreemde id vervangen, dubbele id's uniek.
        WachtwoordKluis v = WachtwoordKluis.lees("{\"format\":1,\"items\":[{\"id\":\"<x>\",\"titel\":\"A\",\"x\":1},"
                + "{\"id\":\"abcdef0123\",\"titel\":\"B\"},{\"id\":\"abcdef0123\",\"titel\":\"C\"}]}");
        check(v.items.size() == 3 && v.items.get(0).id.matches("[0-9a-f]{32}") && !v.items.get(1).id.equals(v.items.get(2).id));
        // Een bron zonder geldige soort telt als zelf gemaakt.
        WachtwoordKluis w = WachtwoordKluis.lees("{\"format\":1,\"items\":[{\"id\":\"abcdef0123\",\"titel\":\"A\",\"bron\":{\"s\":\"anders\",\"id\":\"1\"}}]}");
        check(w.items.get(0).bron.isEmpty());
    }

    static void bewerken() {
        WachtwoordKluis k = new WachtwoordKluis();
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Mail", "ik", "oud")), 1);
        WachtwoordKluis.Item i = vind(k, "Mail").kopie();
        k.bewaar(i, 2); // niets veranderd: blijft de bron volgen
        check(!vind(k, "Mail").eigen);
        i.wachtwoord = "nieuw";
        k.bewaar(i, 3);
        check(vind(k, "Mail").eigen && vind(k, "Mail").gewijzigd == 3 && k.items.size() == 1);
        check(k.verwijder(i.id) && k.items.isEmpty() && !k.verwijder(i.id));
        // Zelf gemaakt verwijderen onthoudt niets.
        WachtwoordKluis.Item z = new WachtwoordKluis.Item();
        z.titel = "Zelf";
        k.bewaar(z, 4);
        int weg = k.weg.size();
        k.verwijder(z.id);
        check(k.weg.size() == weg);
    }

    static void samenvoegen() {
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.KEEPASS,
                Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2"), bron("u2", "B dubbel", "b", "2")), 10);
        check(u.nieuw == 2 && u.overgeslagen == 1 && k.items.size() == 2);
        // Ongewijzigd: niets.
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2")), 11);
        check(u.nieuw + u.bijgewerkt + u.conflict + u.weg == 0);
        // De bron verandert, Rene paste niets aan: volgt de bron.
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1b"), bron("u2", "B", "b", "2")), 12);
        check(u.bijgewerkt == 1 && vind(k, "A").wachtwoord.equals("1b"));
        // Een andere bron raakt KeePass-items niet aan.
        u = k.samenvoegen(WachtwoordKluis.BITWARDEN, Collections.singletonList(bron("x", "A", "a", "1b")), 13);
        check(u.nieuw == 1 && k.items.size() == 3);
        // Notitie zonder gebruikersnaam, wachtwoord of website wordt een notitie.
        WachtwoordLijst.Item n = new WachtwoordLijst.Item("Code kluisje", "", "", "4711", null);
        n.bronId = "n1";
        k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1b"), bron("u2", "B", "b", "2"), n), 14);
        check(WachtwoordKluis.NOTITIE.equals(vind(k, "Code kluisje").soort));
        // Een nieuwe 2FA-sleutel in de bron werkt het item bij en gaat mee in het formaat.
        WachtwoordLijst.Item metCode = bron("u1", "A", "a", "1b");
        metCode.totp = "GEZDGNBVGY3TQOJQ";
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(metCode, bron("u2", "B", "b", "2"), n), 15);
        check(u.bijgewerkt == 1 && vind(k, "A").totp.equals("GEZDGNBVGY3TQOJQ"));
        try { check(WachtwoordKluis.lees(k.json()).json().equals(k.json())); } catch (Exception e) { throw new AssertionError(e); }
    }

    static void verschil() {
        WachtwoordKluis k = new WachtwoordKluis();
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "oud")), 1);
        WachtwoordKluis.Item e = vind(k, "Bank").kopie();
        e.wachtwoord = "van-mij";
        k.bewaar(e, 2);
        // Bron verandert ook: verschil, eigen versie blijft staan.
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "van-bron")), 3);
        WachtwoordKluis.Item i = vind(k, "Bank");
        check(u.conflict == 1 && i.wachtwoord.equals("van-mij") && i.conflict != null && i.conflict.wachtwoord.equals("van-bron"));
        check(k.conflicten() == 1);
        // Nog een keer hetzelfde: niet opnieuw geteld.
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "van-bron")), 4);
        check(u.conflict == 0 && i.conflict != null);
        // Eigen versie houden: weg tot de bron weer iets verandert.
        check(k.houdEigen(i.id) && i.conflict == null && i.eigen);
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "van-bron")), 5);
        check(u.conflict == 0 && i.conflict == null && i.wachtwoord.equals("van-mij"));
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "nog-anders")), 6);
        check(u.conflict == 1 && i.conflict != null);
        // Overnemen: de versie van de bron, daarna volgt het de bron weer.
        check(k.neemOver(i.id, 7) && i.wachtwoord.equals("nog-anders") && !i.eigen && i.conflict == null);
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "laatste")), 8);
        check(u.bijgewerkt == 1 && i.wachtwoord.equals("laatste"));
        // Zelf hetzelfde gemaakt als de bron: weer gelijk, geen verschil.
        WachtwoordKluis.Item e2 = i.kopie();
        e2.wachtwoord = "afgesproken";
        k.bewaar(e2, 9);
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Bank", "ik", "afgesproken")), 10);
        check(u.conflict == 0 && !i.eigen && i.conflict == null);
    }

    static void weggehaald() {
        WachtwoordKluis k = new WachtwoordKluis();
        List<WachtwoordLijst.Item> l = Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2"));
        k.samenvoegen(WachtwoordKluis.KEEPASS, l, 1);
        k.verwijder(vind(k, "A").id);
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.KEEPASS, l, 2);
        check(u.nieuw == 0 && vind(k, "A") == null && k.weg.contains("keepass:u1"));
        // Verdwijnt het ook uit de bron, dan hoeft het niet meer onthouden te worden.
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u2", "B", "b", "2")), 3);
        check(!k.weg.contains("keepass:u1"));
    }

    static void verdwenen() {
        WachtwoordKluis k = new WachtwoordKluis();
        k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2"), bron("u3", "C", "c", "3")), 1);
        WachtwoordKluis.Item b = vind(k, "B").kopie();
        b.notitie = "eigen aantekening";
        k.bewaar(b, 2);
        // Een lege bron (mislukte of lege import) haalt niets weg.
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.KEEPASS, new ArrayList<>(), 3);
        check(u.weg == 0 && k.items.size() == 3);
        // A en B verdwijnen: A gaat weg, B (aangepast) blijft als eigen item.
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u3", "C", "c", "3")), 4);
        check(u.weg == 1 && u.losgemaakt == 1 && vind(k, "A") == null);
        WachtwoordKluis.Item bb = vind(k, "B");
        check(bb != null && bb.bron.isEmpty() && !bb.eigen && bb.notitie.equals("eigen aantekening"));
    }

    static void nietTeLezen() {
        WachtwoordKluis k = new WachtwoordKluis();
        k.samenvoegen(WachtwoordKluis.BITWARDEN, Arrays.asList(bron("b1", "A", "a", "1"), bron("b2", "B", "b", "2")), 1);
        // b2 staat nog in de kopie maar was deze keer niet te lezen: blijft.
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.BITWARDEN, Collections.singletonList(bron("b1", "A", "a", "1")),
                new HashSet<>(Arrays.asList("b1", "b2")), 2);
        check(u.weg == 0 && vind(k, "B") != null);
    }

    static void bitwarden() throws Exception {
        BitwardenKluis.Regel r = new BitwardenKluis.Regel("Winkel", "klant", "pw", "", Collections.singletonList("winkel.voorbeeld"));
        r.id = "bw-1";
        List<WachtwoordLijst.Item> l = WachtwoordKluis.uitBitwarden(Collections.singletonList(r));
        check(l.size() == 1 && l.get(0).bronId.equals("bw-1"));
        org.json.JSONObject kopie = new org.json.JSONObject("{\"items\":[{\"id\":\"bw-1\"},{\"id\":\"bw-2\"},{\"name\":\"zonder id\"}]}");
        check(WachtwoordKluis.bitwardenIds(kopie).equals(new HashSet<>(Arrays.asList("bw-1", "bw-2"))));
        check(WachtwoordKluis.bitwardenIds(null).isEmpty());
        // Een bewaarde sleutel wordt alleen vergeten als hij eigen items echt niet opent.
        byte[] sleutel = new byte[64];
        check(BitwardenKluis.sleutelPast(null, sleutel) && BitwardenKluis.sleutelPast(new org.json.JSONObject("{\"items\":[{\"id\":\"a\"}]}"), sleutel), "zonder eigen versleutelde items: niet vergeten");
        check(BitwardenKluis.sleutelPast(new org.json.JSONObject("{\"items\":[{\"id\":\"o\",\"org\":\"x\",\"name\":\"2.a|b|c\"}]}"), sleutel), "alleen organisatie-items");
        check(!BitwardenKluis.sleutelPast(new org.json.JSONObject("{\"items\":[{\"id\":\"p\",\"name\":\"2.AAAAAAAAAAAAAAAAAAAAAA==|AAAAAAAAAAAAAAAAAAAAAA==|AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\"}]}"), sleutel), "eigen item opent niet");
    }

    /** Op de telefoon versleuteld; in Alle appgegevens apart en ontsleuteld in het versleutelde archief; nooit leesbaar. */
    static void backup() throws Exception {
        check("wachtwoorden/kluis.bin".equals(WachtwoordKluis.PAD));
        check(AppData.fileRule(WachtwoordKluis.PAD) != null, "het versleutelde bestand gaat niet als gewoon bestand mee");
        check(AppData.fileRule(WachtwoordKluis.PAD + ".writing") != null, "ook niet half geschreven");
        check("wachtwoorden".equals(AppData.target(AppData.WACHTWOORDEN)), "het archief herkent de kluis");
        check(AppData.WACHTWOORDEN.startsWith(AppData.SECRET_DIR + "/"), "bij de geheimen van het archief");
        check(!ToolData.keepFile(WachtwoordKluis.PAD) && !ToolData.keepFile("wachtwoorden/iets.json"), "nooit in de leesbare Toolgegevens");
        String br = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/xml/backup_rules.xml")), java.nio.charset.StandardCharsets.UTF_8);
        String dr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/xml/data_rules.xml")), java.nio.charset.StandardCharsets.UTF_8);
        String ex = "<exclude domain=\"file\" path=\"wachtwoorden/\" />";
        int cb = dr.indexOf("<cloud-backup>"), dt = dr.indexOf("<device-transfer>");
        check(br.contains(ex) && cb >= 0 && dt > cb && dr.substring(cb, dt).contains(ex) && dr.substring(dt).contains(ex),
                "Android-backup en overzetten: wachtwoorden/ uitgesloten (de sleutel blijft op de telefoon)");
        WachtwoordKluis.check("{\"format\":1,\"items\":[]}");
        try { WachtwoordKluis.check("{\"items\":[]}"); throw new AssertionError("geen kluis geaccepteerd"); } catch (org.json.JSONException verwacht) { }
    }

    static void generator() {
        Random r = new Random(42);
        for (int n = 0; n < 200; n++) {
            String pw = WachtwoordKluis.genereer(20, true, true, r);
            check(pw.length() == 20);
            check(pw.chars().anyMatch(c -> WachtwoordKluis.CIJFERS.indexOf(c) >= 0), "cijfer");
            check(pw.chars().anyMatch(c -> WachtwoordKluis.TEKENS.indexOf(c) >= 0), "teken");
            check(pw.chars().anyMatch(Character::isUpperCase) && pw.chars().anyMatch(Character::isLowerCase));
            check(pw.indexOf('0') < 0 && pw.indexOf('O') < 0 && pw.indexOf('l') < 0 && pw.indexOf('I') < 0 && pw.indexOf('1') < 0);
            String alleenLetters = WachtwoordKluis.genereer(12, false, false, r);
            check(alleenLetters.matches("[A-Za-z]{12}"));
        }
        check(WachtwoordKluis.genereer(3, true, true, r).length() == 8 && WachtwoordKluis.genereer(500, true, true, r).length() == 64);
        // Vingerafdruk: verandert bij elk veld, ook de volgorde van websites.
        String v = WachtwoordKluis.vinger("a", "b", "c", "d", Arrays.asList("x", "y"));
        check(!v.equals(WachtwoordKluis.vinger("a", "b", "c", "d", Arrays.asList("y", "x"))));
        check(!v.equals(WachtwoordKluis.vinger("a", "b", "c", "e", Arrays.asList("x", "y"))));
        check(!WachtwoordKluis.vinger("ab", "", "", "", null).equals(WachtwoordKluis.vinger("a", "b", "", "", null)));
    }

    /** Mappen: groepen van KeePass als pad, de map volgt de bron tot Rene zelf een andere kiest. */
    static void mappen() throws Exception {
        check(WachtwoordKluis.schoneMap(" Werk / /Klanten/ ").equals("Werk/Klanten"), "schoon pad");
        check(WachtwoordKluis.schoneMap("a/b/c/d/e/f/g/h/i/j").equals("a/b/c/d/e/f/g/h"), "hooguit 8 diep");
        check(WachtwoordKluis.schoneMap("x\nY").equals("x Y"), "één regel");
        check(WachtwoordKluis.inMap("Internet/Mail", "internet", true) && !WachtwoordKluis.inMap("Internet/Mail", "Internet", false));
        check(!WachtwoordKluis.inMap("Internetbank", "Internet", true), "geen voorvoegsel zonder /");
        check(WachtwoordKluis.mapNaam("a/b/c").equals("c") && WachtwoordKluis.mapOuder("a/b/c").equals("a/b") && WachtwoordKluis.mapOuder("a").isEmpty());

        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordLijst.Item a = bron("u1", "Mail", "rene", "pw1"); a.map = "Internet/Mail";
        WachtwoordLijst.Item b = bron("u2", "Bank", "rene", "pw2"); b.map = "Geld";
        WachtwoordLijst.Item c = bron("u3", "Los", "rene", "pw3");
        k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(a, b, c), 1000);
        check(vind(k, "Mail").map.equals("Internet/Mail") && vind(k, "Los").map.isEmpty(), "map uit de bron");
        java.util.List<String> m = k.mappen();
        check(m.equals(Arrays.asList("Geld", "Internet", "Internet/Mail")), "ook de map erboven: " + m);
        check(WachtwoordKluis.submappen(m, "").equals(Arrays.asList("Geld", "Internet")), "bovenaan");
        check(WachtwoordKluis.submappen(m, "internet").equals(Collections.singletonList("Internet/Mail")), "eronder");
        // Bewaard en weer gelezen
        WachtwoordKluis k2 = WachtwoordKluis.lees(k.json());
        check(vind(k2, "Mail").bronMap.equals("Internet/Mail"), "bronmap bewaard");
        // De bron verplaatst: volgt. Rene verplaatst zelf: blijft, ook als de bron daarna weer verplaatst.
        a.map = "Mail"; b.map = "Geld/Banken";
        WachtwoordKluis.Item bank = vind(k2, "Bank").kopie(); bank.map = "Privé"; k2.bewaar(bank, 1500);
        check(!vind(k2, "Bank").eigen, "map verzetten telt niet als aanpassing");
        WachtwoordKluis.Uitkomst u = k2.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(a, b, c), 2000);
        check(u.conflict == 0 && u.bijgewerkt == 0, "alleen een andere map is geen wijziging");
        check(u.verplaatst == 1, "één item naar een andere map (Bank koos Rene zelf)");
        // Een heel diepe of lange groepenboom blijft begrensd.
        String p = "";
        for (int n = 0; n < 10000; n++) p = KeePassInvoer.pad(p, "groep" + n);
        check(p.split("/").length == WachtwoordKluis.MAX_DIEPTE && p.length() <= WachtwoordKluis.MAX_MAP, "diepte begrensd");
        check(KeePassInvoer.pad("", new String(new char[5000]).replace((char) 0, 'x')).length() == WachtwoordKluis.MAX_NAAM, "naam begrensd");
        check(KeePassInvoer.pad("a", "x/y").equals("a/x-y"), "schuine streep in een naam");
        check(vind(k2, "Mail").map.equals("Mail"), "volgt de bron");
        check(vind(k2, "Bank").map.equals("Privé"), "eigen keuze blijft");
        // Eerder zonder map geïmporteerd (oudere versie): krijgt de map van de bron.
        WachtwoordKluis k3 = new WachtwoordKluis();
        WachtwoordLijst.Item d = bron("u9", "Oud", "rene", "pw"); k3.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(d), 1);
        d.map = "Werk"; k3.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(d), 2);
        check(vind(k3, "Oud").map.equals("Werk"), "oude import krijgt de map");
    }

    static void opschonen() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> kp = new java.util.ArrayList<>();
        kp.add(bron("a", "A", "u", "p1")); kp.add(bron("b", "B", "u", "p2")); kp.add(bron("c", "C", "u", "p3"));
        check(!k.kpZonderMappen(), "lege kluis: geen melding");
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 1);
        check(k.kpMappen && !k.kpZonderMappen(), "bijgewerkt met mappen");
        WachtwoordKluis.Item eigen = new WachtwoordKluis.Item(); eigen.titel = "Zelf"; eigen.id = "0123456789abcdef";
        k.items.add(eigen);
        check(k.aantalUit(WachtwoordKluis.KEEPASS) == 3 && k.aantalUit("") == 1, "aantallen per bron");
        // Meerdere kiezen: items uit een bron komen niet terug.
        java.util.List<String> ids = new java.util.ArrayList<>();
        ids.add(vind(k, "A").id); ids.add(vind(k, "B").id); ids.add("bestaatniet");
        check(k.verwijderAlle(ids) == 2, "twee verwijderd");
        check(k.weg.size() == 2, "onthouden als weggehaald");
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 2);
        check(k.aantalUit(WachtwoordKluis.KEEPASS) == 1, "gekozen items komen niet terug");
        // Opnieuw beginnen met de bron: alles weg, en bij bijwerken alles terug.
        vind(k, "C").map = "Eigen"; vind(k, "C").eigen = true;
        check(k.leegBron(WachtwoordKluis.KEEPASS) == 1, "bron leeg");
        check(k.weg.isEmpty() && k.aantalUit("") == 1 && !k.kpMappen, "weggehaald vergeten, eigen item blijft");
        kp.get(0).map = "Werk";
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 3);
        check(k.aantalUit(WachtwoordKluis.KEEPASS) == 3 && vind(k, "A").map.equals("Werk"), "alles terug met map");
        // Hele kluis leeg.
        check(k.leeg() == 4 && k.items.isEmpty() && k.weg.isEmpty(), "kluis leeg");
        // Oude kluis (zonder kpMappen) met KeePass-items: melding; bewaren en lezen houdt de vlag.
        WachtwoordKluis o = new WachtwoordKluis();
        o.samenvoegen(WachtwoordKluis.KEEPASS, kp, 4);
        o.kpMappen = false;
        check(WachtwoordKluis.lees(o.json()).kpZonderMappen(), "oude import: melding");
        o.samenvoegen(WachtwoordKluis.KEEPASS, kp, 5);
        check(!WachtwoordKluis.lees(o.json()).kpZonderMappen(), "na bijwerken geen melding");
        // Veel tegelijk: één doorloop, snel.
        WachtwoordKluis g = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> veel = new java.util.ArrayList<>();
        for (int n = 0; n < 20000; n++) veel.add(bron("v" + n, "T" + n, "u", "p"));
        g.samenvoegen(WachtwoordKluis.BITWARDEN, veel, 1);
        java.util.List<String> alleIds = new java.util.ArrayList<>();
        for (WachtwoordKluis.Item i : g.items) alleIds.add(i.id);
        long t0 = System.nanoTime();
        check(g.verwijderAlle(alleIds) == 20000 && g.items.isEmpty() && g.weg.size() == 20000, "veel verwijderd");
        check(System.nanoTime() - t0 < 2_000_000_000L, "veel verwijderen is snel");
        boolean fout = false;
        try { o.leegBron(""); } catch (IllegalArgumentException e) { fout = true; }
        check(fout, "alleen bekende bronnen");
    }

    static void mappenBeheren() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> kp = new java.util.ArrayList<>();
        WachtwoordLijst.Item a = bron("a", "A", "u", "p1"); a.map = "Internet"; kp.add(a);
        WachtwoordLijst.Item b = bron("b", "B", "u", "p2"); b.map = "Internet/Winkels"; kp.add(b);
        WachtwoordLijst.Item c = bron("c", "C", "u", "p3"); kp.add(c);
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 1);
        // Een lege map blijft bestaan en gaat mee in het bestand.
        check(k.maakMap("Werk/Klanten").equals("Werk/Klanten"), "map gemaakt");
        check(k.maakMap("werk/klanten").equals("Werk/Klanten"), "bestaat al (hoofdletters tellen niet)");
        check(k.maakMap(" / ").isEmpty(), "lege naam kan niet");
        check(k.mappen().equals(java.util.Arrays.asList("Internet", "Internet/Winkels", "Werk", "Werk/Klanten")), "mappen: " + k.mappen());
        WachtwoordKluis terug = WachtwoordKluis.lees(k.json());
        check(terug.mappen().contains("Werk/Klanten"), "lege map na lezen");
        check(WachtwoordKluis.submappen(k.mappen(), "").equals(java.util.Arrays.asList("Internet", "Werk")), "bovenste mappen");
        check(k.aantalIn("Internet") == 2 && k.aantalIn("Werk") == 0, "aantal in een map, ook dieper");
        // Verplaatsen: telt niet als aanpassing, en de map volgt de bron daarna niet meer.
        check(k.verplaats(java.util.Collections.singletonList(vind(k, "C").id), "Werk/Klanten") == 1, "verplaatst");
        check(!vind(k, "C").eigen && vind(k, "C").map.equals("Werk/Klanten"), "in de map, niet aangepast");
        check(k.verplaats(java.util.Collections.singletonList(vind(k, "C").id), "Werk/Klanten") == 0, "al daar");
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 2);
        check(vind(k, "C").map.equals("Werk/Klanten"), "bijwerken laat de eigen map staan");
        // Hernoemen: alles erin gaat mee, ook lege mappen en items dieper.
        check(k.hernoemMap("Internet", "Web") == null, "hernoemd");
        check(vind(k, "A").map.equals("Web") && vind(k, "B").map.equals("Web/Winkels"), "items mee: " + vind(k, "B").map);
        check(!k.mappen().contains("Internet"), "oude naam weg");
        check("in zichzelf".equals(k.hernoemMap("Web", "Web/Winkels/Web")), "niet in zichzelf");
        check("bestaat".equals(k.hernoemMap("Web", "Werk")), "niet over een andere map");
        check("naam".equals(k.hernoemMap("Web", "")), "lege naam");
        check(k.hernoemMap("Werk", "werk") == null && k.mappen().contains("werk") && vind(k, "C").map.equals("werk/Klanten"), "alleen hoofdletters");
        // Verplaatsen van een map = hernoemen naar een ander pad.
        check(k.hernoemMap("werk", "Web/werk") == null && vind(k, "C").map.equals("Web/werk/Klanten"), "map in een map gezet");
        check(k.mappen().contains("Web/werk/Klanten") && !k.mappen().contains("werk"), "lege map mee: " + k.mappen());
        // Te diep kan niet (en verandert niets).
        String diep = "a/b/c/d/e/f/g";
        check(!k.maakMap(diep).isEmpty(), "zeven diep kan");
        check("te lang".equals(k.hernoemMap("a", "Web/werk/a")), "dan te diep");
        check(k.mappen().contains(diep) && vind(k, "A").map.equals("Web"), "niets veranderd");
        check("naam".equals(k.hernoemMap("Bestaat/Niet", "Iets")), "een map die er niet is");
        // Map verwijderen: items en mappen erin gaan een map omhoog, er gaat niets weg.
        int n = k.items.size();
        check(k.verwijderMap("Web") == 3, "drie items omhoog");
        check(k.items.size() == n && vind(k, "A").map.isEmpty() && vind(k, "B").map.equals("Winkels") && vind(k, "C").map.equals("werk/Klanten"), "omhoog");
        check(k.mappen().contains("werk/Klanten") && !k.mappen().contains("Web"), "mappen omhoog: " + k.mappen());
        check(k.verwijderMap("a/b/c/d/e/f/g") == 0 && !k.mappen().contains(diep) && k.mappen().contains("a/b/c/d/e/f"), "lege map weg");
        // Een map die leeg raakt door verplaatsen blijft staan.
        k.verplaats(java.util.Collections.singletonList(vind(k, "B").id), "");
        check(vind(k, "B").map.isEmpty() && k.mappen().contains("Winkels"), "leeg geraakte map blijft");
        // Een map omhoog die samenvalt met een map die er al is (hoofdletters verschillen).
        WachtwoordKluis z = new WachtwoordKluis();
        z.maakMap("A/c"); z.maakMap("A/B/C");
        check(z.verwijderMap("A/B") == 0 && z.mappen().size() == 2 && z.mappen().get(1).equalsIgnoreCase("A/c"), "samengevallen: " + z.mappen());
        // Leeg maakt ook de mappen leeg.
        k.leeg();
        check(k.mappen().isEmpty(), "leeg: geen mappen");
        // Een kluis zonder het veld (ouder) leest gewoon.
        org.json.JSONObject o = new org.json.JSONObject(new WachtwoordKluis().json());
        o.remove("mappen");
        check(WachtwoordKluis.lees(o.toString()).eigenMappen.isEmpty(), "oudere kluis");
    }

    static void bronMapHernoemd() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> kp = new java.util.ArrayList<>();
        WachtwoordLijst.Item a = bron("a", "A", "u", "p1"); a.map = "Internet"; kp.add(a);
        WachtwoordLijst.Item b = bron("b", "B", "u", "p2"); b.map = "Internet/Winkels"; kp.add(b);
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 1);
        check(k.hernoemMap("Internet", "Web") == null, "hernoemd");
        // KeePass zet later iets in de oude groep, of in een nieuwe groep eronder: dat komt in de nieuwe map.
        WachtwoordLijst.Item c = bron("c", "C", "u", "p3"); c.map = "Internet"; kp.add(c);
        WachtwoordLijst.Item d = bron("d", "D", "u", "p4"); d.map = "Internet/Nieuw"; kp.add(d);
        k = WachtwoordKluis.lees(k.json()); // ook na opslaan
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 2);
        check(vind(k, "C").map.equals("Web") && vind(k, "D").map.equals("Web/Nieuw"), "nieuw in de nieuwe map: " + vind(k, "C").map);
        check(vind(k, "A").map.equals("Web") && vind(k, "B").map.equals("Web/Winkels"), "bestaande blijven");
        check(!k.mappen().contains("Internet"), "geen dubbele structuur: " + k.mappen());
        // Verhuist een item in KeePass, dan volgt het nog steeds (de map was alleen hernoemd).
        a.map = "Internet/Winkels";
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 3);
        check(vind(k, "A").map.equals("Web/Winkels"), "volgt de bron: " + vind(k, "A").map);
        // Nog een keer hernoemen: de eerste hernoeming gaat mee.
        check(k.hernoemMap("Web", "Online") == null, "opnieuw");
        c.map = "Internet/Winkels";
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 4);
        check(vind(k, "C").map.equals("Online/Winkels"), "twee keer hernoemd: " + vind(k, "C").map);
        // Map weg: wat KeePass daar zet, komt een map hoger.
        check(k.verwijderMap("Online/Winkels") == 3, "weg");
        WachtwoordLijst.Item e = bron("e", "E", "u", "p5"); e.map = "Internet/Winkels"; kp.add(e);
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 5);
        check(vind(k, "E").map.equals("Online"), "na verwijderen: " + vind(k, "E").map);
        // Een oude bronnaam opnieuw gebruikt: Internet→Web, dan Bank→Internet (eigen keuze) en een nieuw Bank-item.
        WachtwoordKluis q = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> qb = new java.util.ArrayList<>();
        WachtwoordLijst.Item q1 = bron("1", "Q1", "u", "p"); q1.map = "Internet"; qb.add(q1);
        WachtwoordLijst.Item q2 = bron("2", "Q2", "u", "p"); q2.map = "Bank"; qb.add(q2);
        q.samenvoegen(WachtwoordKluis.KEEPASS, qb, 1);
        check(q.hernoemMap("Internet", "Web") == null && q.hernoemMap("Bank", "Internet") == null, "twee hernoemingen");
        WachtwoordLijst.Item q3 = bron("3", "Q3", "u", "p"); q3.map = "Bank"; qb.add(q3);
        WachtwoordLijst.Item q4 = bron("4", "Q4", "u", "p"); q4.map = "Internet"; qb.add(q4);
        q.samenvoegen(WachtwoordKluis.KEEPASS, qb, 2);
        check(vind(q, "Q3").map.equals("Internet") && vind(q, "Q4").map.equals("Web"), "niet doorgeschoven: " + vind(q, "Q3").map + " " + vind(q, "Q4").map);
        // Een eigen map met een oude bronnaam hernoemen verandert de regel voor die bron niet.
        WachtwoordKluis r = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> rb = new java.util.ArrayList<>();
        WachtwoordLijst.Item r1 = bron("1", "R1", "u", "p"); r1.map = "Internet"; rb.add(r1);
        r.samenvoegen(WachtwoordKluis.KEEPASS, rb, 1);
        r.hernoemMap("Internet", "Web");
        r.maakMap("Internet");
        check(r.hernoemMap("Internet", "Prive") == null, "eigen map hernoemd");
        WachtwoordLijst.Item r2 = bron("2", "R2", "u", "p"); r2.map = "Internet"; rb.add(r2);
        r.samenvoegen(WachtwoordKluis.KEEPASS, rb, 2);
        check(vind(r, "R2").map.equals("Web"), "bron blijft naar Web: " + vind(r, "R2").map);
        // Een submap van een map die naar bovenaan ging, hernoemen.
        WachtwoordKluis t = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> tb = new java.util.ArrayList<>();
        WachtwoordLijst.Item t1 = bron("1", "T1", "u", "p"); t1.map = "Internet/Winkels"; tb.add(t1);
        t.samenvoegen(WachtwoordKluis.KEEPASS, tb, 1);
        t.verwijderMap("Internet");
        check(vind(t, "T1").map.equals("Winkels") && t.hernoemMap("Winkels", "Shop") == null, "omhoog en hernoemd");
        WachtwoordLijst.Item t2 = bron("2", "T2", "u", "p"); t2.map = "Internet/Winkels"; tb.add(t2);
        t.samenvoegen(WachtwoordKluis.KEEPASS, tb, 2);
        check(vind(t, "T2").map.equals("Shop"), "via bovenaan: " + vind(t, "T2").map);
        // Een preciezere regel blijft staan als een minder precieze erbij komt.
        WachtwoordKluis u = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> ub = new java.util.ArrayList<>();
        WachtwoordLijst.Item u1 = bron("1", "U1", "u", "p"); u1.map = "Internet/Mail"; ub.add(u1);
        WachtwoordLijst.Item u2 = bron("2", "U2", "u", "p"); u2.map = "Internet/Other"; ub.add(u2);
        u.samenvoegen(WachtwoordKluis.KEEPASS, ub, 1);
        u.maakMap("Mail");
        check(u.hernoemMap("Internet/Mail", "Mail/Sub") == null && u.verwijderMap("Internet") == 1 && u.hernoemMap("Mail", "Post") == null, "stappen");
        WachtwoordLijst.Item u3 = bron("3", "U3", "u", "p"); u3.map = "Internet/Mail"; ub.add(u3);
        u.samenvoegen(WachtwoordKluis.KEEPASS, ub, 2);
        check(vind(u, "U1").map.equals("Post/Sub") && vind(u, "U3").map.equals("Post/Sub"), "preciezer: " + vind(u, "U3").map);
        // Zelf verplaatst = volgt niet meer.
        k.verplaats(java.util.Collections.singletonList(vind(k, "E").id), "Eigen");
        e.map = "Internet/Nieuw";
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 6);
        check(vind(k, "E").map.equals("Eigen"), "eigen keuze blijft");
    }

    static void herkomst() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        java.util.List<WachtwoordLijst.Item> kp = new java.util.ArrayList<>();
        kp.add(bron("a", "A", "u", "p1")); kp.add(bron("b", "B", "u", "p2"));
        k.samenvoegen(WachtwoordKluis.KEEPASS, kp, 1);
        k.samenvoegen(WachtwoordKluis.BITWARDEN, Collections.singletonList(bron("x", "X", "u", "p3")), 1);
        WachtwoordKluis.Item zelf = new WachtwoordKluis.Item(); zelf.titel = "Zelf"; zelf.herkomst = WachtwoordKluis.KEEPASS;
        k.bewaar(zelf, 2);
        check(vind(k, "A").herkomst.equals(WachtwoordKluis.KEEPASS) && vind(k, "X").herkomst.equals(WachtwoordKluis.BITWARDEN), "herkomst uit de bron");
        check(vind(k, "Zelf").vandaan().isEmpty(), "zelf gemaakt");
        // Aangepast en daarna uit de bron verdwenen: los, maar de herkomst blijft.
        WachtwoordKluis.Item b = vind(k, "B").kopie(); b.notitie = "eigen"; k.bewaar(b, 3);
        k.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(kp.get(0)), 4);
        WachtwoordKluis.Item los = vind(k, "B");
        check(los.bron.isEmpty() && los.vandaan().equals(WachtwoordKluis.KEEPASS), "losgemaakt houdt herkomst");
        check(k.aantalHerkomst(WachtwoordKluis.KEEPASS) == 2 && k.aantalHerkomst(WachtwoordKluis.BITWARDEN) == 1 && k.aantalHerkomst("") == 1, "tellen per herkomst");
        WachtwoordKluis r = WachtwoordKluis.lees(k.json());
        check(vind(r, "B").vandaan().equals(WachtwoordKluis.KEEPASS) && vind(r, "Zelf").vandaan().isEmpty(), "bewaard en gelezen");
        // Oudere kluis zonder herkomst: uit de bron van nu.
        String oud = k.json().replace("\"herkomst\":\"keepass\",", "").replace(",\"herkomst\":\"keepass\"", "");
        check(!oud.contains("herkomst\":\"keepass"), "testopzet");
        check(WachtwoordKluis.lees(oud).aantalHerkomst(WachtwoordKluis.KEEPASS) == 1, "oude kluis: herkomst uit de bron");
    }

    static final long D = WachtwoordKluis.DAG;

    static void prullenbak() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        k.dagen = 30;
        List<WachtwoordLijst.Item> l = Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2"), bron("u3", "C", "c", "3"));
        k.samenvoegen(WachtwoordKluis.KEEPASS, l, 1);
        WachtwoordKluis.Item z = new WachtwoordKluis.Item();
        z.titel = "Zelf"; z.wachtwoord = "geheim"; z.map = "Werk";
        k.bewaar(z, 2);
        // Zelf verwijderen: naar de prullenbak, met tijd en reden; een bronitem komt niet terug bij bijwerken.
        check(k.verwijder(vind(k, "A").id, 10 * D) && k.verwijder(z.id, 10 * D));
        check(k.prullenbak.size() == 2 && k.items.size() == 2, "in de prullenbak");
        WachtwoordKluis.Item pa = null;
        for (WachtwoordKluis.Item i : k.prullenbak) if (i.titel.equals("A")) pa = i;
        check(pa != null && pa.verwijderd == 10 * D && WachtwoordKluis.REDEN_ZELF.equals(pa.reden));
        k.samenvoegen(WachtwoordKluis.KEEPASS, l, 11 * D);
        check(vind(k, "A") == null, "blijft weg");
        // Formaat: de prullenbak blijft bewaard.
        WachtwoordKluis k2 = WachtwoordKluis.lees(k.json());
        check(k2.prullenbak.size() == 2 && k2.inPrullenbak(pa.id) != null && k2.inPrullenbak(pa.id).verwijderd == 10 * D, "formaat");
        // Terugzetten: A volgt de bron weer (die heeft hem nog), Zelf komt terug in zijn map.
        WachtwoordKluis.Item ta = k.terugzetten(pa.id);
        check(ta != null && ta.bron.equals(WachtwoordKluis.KEEPASS) && !k.weg.contains("keepass:u1") && ta.verwijderd == 0, "terug met bron");
        WachtwoordKluis.Uitkomst u = k.samenvoegen(WachtwoordKluis.KEEPASS, l, 12 * D);
        check(u.nieuw == 0 && k.items.size() == 3, "niet dubbel");
        WachtwoordKluis.Item tz = k.terugzetten(z.id);
        check(tz != null && "Werk".equals(tz.map) && "geheim".equals(tz.wachtwoord) && k.prullenbak.isEmpty());
        // Uit de bron verdwenen: ook naar de prullenbak (reden bron); terugzetten = los van de bron.
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2")), 13 * D);
        check(u.weg == 1 && k.prullenbak.size() == 1 && WachtwoordKluis.REDEN_BRON.equals(k.prullenbak.get(0).reden), "verdwenen");
        WachtwoordKluis.Item tc = k.terugzetten(k.prullenbak.get(0).id);
        check(tc.bron.isEmpty() && WachtwoordKluis.KEEPASS.equals(tc.herkomst), "los");
        // Opruimen: pas na het aantal dagen definitief weg (minstens), niet eerder.
        k.verwijder(tc.id, 20 * D);
        check(k.opruimen(20 * D + 29 * D) == 0 && k.prullenbak.size() == 1, "nog niet");
        check(k.opruimen(20 * D + 30 * D) == 1 && k.prullenbak.isEmpty(), "na 30 dagen");
        // Een klok die terug ging haalt niets weg.
        k.verwijder(vind(k, "B").id, 100 * D);
        check(k.opruimen(50 * D) == 0 && k.prullenbak.size() == 1 && k.prullenbak.get(0).verwijderd == 100 * D && !k.tijdGezet, "klok terug");
        // Een bron opnieuw beginnen of de kluis leegmaken: alles naar de prullenbak.
        int n = k.items.size();
        check(k.leeg() == n && k.items.isEmpty() && k.prullenbak.size() == n + 1, "leeg");
        // Alles terug na leegmaken: bronitems volgen de bron weer, dus bijwerken maakt niets dubbel.
        check(k.allesTerug() == n + 1 && k.prullenbak.isEmpty() && k.items.size() == n + 1);
        u = k.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2")), 101 * D);
        check(u.nieuw == 0, "niet dubbel na leeg");
        // Zonder tijd of ver in de toekomst: vanaf nu tellen.
        k.verwijder(vind(k, "A").id, 101 * D);
        k.prullenbak.get(0).verwijderd = 0;
        check(k.opruimen(102 * D) == 0 && k.prullenbak.get(0).verwijderd == 102 * D);
        k.prullenbak.get(0).verwijderd = 102 * D + 400 * D;
        check(k.opruimen(103 * D) == 0 && k.prullenbak.get(0).verwijderd == 103 * D && k.tijdGezet, "ver in de toekomst");
        // Een bronitem dat al weer uit de bron kwam: terugzetten maakt geen tweede die de bron volgt.
        WachtwoordKluis k3 = new WachtwoordKluis();
        k3.samenvoegen(WachtwoordKluis.KEEPASS, l, 1);
        check(k3.leegBron(WachtwoordKluis.KEEPASS) == 3 && k3.prullenbak.size() == 3
                && WachtwoordKluis.REDEN_BRONLEEG.equals(k3.prullenbak.get(0).reden));
        k3.samenvoegen(WachtwoordKluis.KEEPASS, l, 2);
        WachtwoordKluis.Item t3 = k3.terugzetten(k3.prullenbak.get(0).id);
        int volgen = 0;
        for (WachtwoordKluis.Item i : k3.items) if (i.bronId.equals("u1") || i.bronId.equals(t3.bronId) && !t3.bronId.isEmpty()) volgen++;
        check(t3.bron.isEmpty() && k3.items.size() == 4 && volgen == 1, "geen dubbele bron");
        // Definitief en legen.
        check(k3.definitief(k3.prullenbak.get(0).id) && k3.prullenbak.size() == 1 && k3.leegPrullenbak() == 1 && k3.prullenbak.isEmpty());
        // Zelf verwijderd en daarna ook uit de bron verdwenen: terugzetten = los (anders ging het meteen weer weg).
        WachtwoordKluis k5 = new WachtwoordKluis();
        k5.samenvoegen(WachtwoordKluis.KEEPASS, l, 1);
        k5.verwijder(vind(k5, "C").id, 2);
        k5.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2")), 3);
        WachtwoordKluis.Item t5 = k5.terugzetten(k5.prullenbak.get(0).id);
        check(t5.bron.isEmpty() && k5.samenvoegen(WachtwoordKluis.KEEPASS, Arrays.asList(bron("u1", "A", "a", "1"), bron("u2", "B", "b", "2")), 4).weg == 0
                && vind(k5, "C") != null, "los na verdwijnen");
        // Een id dat intussen weer gebruikt wordt, krijgt een nieuw id bij terugzetten.
        WachtwoordKluis k4 = new WachtwoordKluis();
        WachtwoordKluis.Item x = new WachtwoordKluis.Item(); x.titel = "X"; k4.bewaar(x, 1);
        String id = x.id;
        k4.verwijder(id, 2);
        WachtwoordKluis.Item y = new WachtwoordKluis.Item(); y.titel = "Y"; y.id = id; k4.bewaar(y, 3);
        WachtwoordKluis.Item tx = k4.terugzetten(id);
        check(tx != null && !tx.id.equals(id) && k4.items.size() == 2);
    }

    static void versies() throws Exception {
        WachtwoordKluis k = new WachtwoordKluis();
        k.maxVersies = 3;
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = "Bank"; i.wachtwoord = "w0";
        k.bewaar(i, 1);
        for (int n = 1; n <= 5; n++) { WachtwoordKluis.Item e = k.zoek(i.id).kopie(); e.wachtwoord = "w" + n; k.bewaar(e, 1 + n); }
        WachtwoordKluis.Item nu = k.zoek(i.id);
        // Hooguit 3, nieuwste eerst; een versie weet sinds en tot wanneer.
        check(nu.versies.size() == 3 && "w4".equals(nu.versies.get(0).inhoud.wachtwoord) && "w2".equals(nu.versies.get(2).inhoud.wachtwoord), "versies");
        check(nu.versies.get(0).tot == 6 && nu.versies.get(0).inhoud.gewijzigd == 5 && WachtwoordKluis.DOOR_ZELF.equals(nu.versies.get(0).door));
        // Niets veranderd of alleen map/favoriet: geen versie.
        WachtwoordKluis.Item e = nu.kopie(); e.favoriet = true; e.map = "Geld"; k.bewaar(e, 7);
        check(k.zoek(i.id).versies.size() == 3);
        // Terugzetten: die versie wordt de inhoud, wat er stond wordt een versie.
        check(k.herstelVersie(i.id, 2, 8));
        nu = k.zoek(i.id);
        check("w2".equals(nu.wachtwoord) && "w5".equals(nu.versies.get(0).inhoud.wachtwoord)
                && WachtwoordKluis.DOOR_TERUG.equals(nu.versies.get(0).door) && nu.wwSinds == 8, "terugzetten");
        check(!k.herstelVersie(i.id, 9, 9) && !k.herstelVersie("onbekend", 0, 9));
        // Formaat.
        WachtwoordKluis k2 = WachtwoordKluis.lees(k.json());
        WachtwoordKluis.Item n2 = k2.zoek(i.id);
        check(n2.versies.size() == 3 && "w5".equals(n2.versies.get(0).inhoud.wachtwoord) && n2.versies.get(0).tot == 8
                && WachtwoordKluis.DOOR_TERUG.equals(n2.versies.get(0).door), "formaat versies");
        // Een bron die het item bijwerkt maakt ook een versie; de versie van de bron nemen ook.
        WachtwoordKluis b = new WachtwoordKluis();
        b.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Mail", "ik", "1")), 1);
        b.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Mail", "ik", "2")), 2);
        WachtwoordKluis.Item m = vind(b, "Mail");
        check(m.versies.size() == 1 && "1".equals(m.versies.get(0).inhoud.wachtwoord) && WachtwoordKluis.KEEPASS.equals(m.versies.get(0).door), "bron");
        WachtwoordKluis.Item me = m.kopie(); me.wachtwoord = "eigen"; b.bewaar(me, 3);
        b.samenvoegen(WachtwoordKluis.KEEPASS, Collections.singletonList(bron("u1", "Mail", "ik", "3")), 4);
        check(vind(b, "Mail").conflict != null && vind(b, "Mail").versies.size() == 2);
        check(b.neemOver(m.id, 5) && "3".equals(vind(b, "Mail").wachtwoord) && "eigen".equals(vind(b, "Mail").versies.get(0).inhoud.wachtwoord));
        // Een versie terugzetten bij een bronitem = zelf aangepast.
        check(b.herstelVersie(m.id, 0, 6) && vind(b, "Mail").eigen);
        // Versies gaan mee de prullenbak in en terug.
        int v = vind(b, "Mail").versies.size();
        b.verwijder(m.id, 7);
        check(b.inPrullenbak(m.id).versies.size() == v && b.terugzetten(m.id).versies.size() == v);
        // Minder versies ingesteld: de oudste vallen af bij opruimen; 0 = geen versies meer.
        k.maxVersies = 1;
        k.opruimen(10);
        check(k.ingekort && k.zoek(i.id).versies.size() == 1);
        k.maxVersies = 0;
        WachtwoordKluis.Item z = k.zoek(i.id).kopie(); z.wachtwoord = "x"; k.bewaar(z, 11);
        check(k.zoek(i.id).versies.isEmpty());
    }

    /** Zoveel codes als er passen: elke code moet daarna af te vinken zijn zonder dat er een wegvalt. */
    static void codesVol() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 2000; i++) b.append("code").append(i).append('\n');
        WachtwoordKluis k = new WachtwoordKluis();
        WachtwoordKluis.Item x = new WachtwoordKluis.Item();
        x.titel = "Codes"; x.codes = WachtwoordKluis.schoneCodes(b.toString());
        check(WachtwoordKluis.schoneCodes(x.codes).equals(x.codes), "nog een keer schoonmaken verandert niets");
        k.bewaar(x, 1);
        String id = k.items.get(0).id;
        int n = WachtwoordKluis.codeRegels(x.codes).size();
        check(n > 100, "veel codes");
        for (int i = 0; i < n; i++) check(k.codeGebruikt(id, i, true), "afvinken");
        check(WachtwoordKluis.codeRegels(k.zoek(id).codes).size() == n && WachtwoordKluis.codesOver(k.zoek(id).codes) == 0, "geen code weg");
    }

    /** De lijst van de Authenticator: alleen items met een sleutel, zoeken en de drie volgordes. */
    static void authenticatorLijst() {
        WachtwoordKluis k = new WachtwoordKluis();
        String s = "JBSWY3DPEHPK3PXP";
        for (int i = 0; i < 3; i++) {
            WachtwoordKluis.Item x = new WachtwoordKluis.Item();
            x.titel = "Dienst " + "abc".charAt(i); x.totp = s; x.favoriet = i == 2;
            k.bewaar(x, 1000 + i);
        }
        WachtwoordKluis.Item zonder = new WachtwoordKluis.Item();
        zonder.titel = "Dienst zonder"; zonder.wachtwoord = "x";
        k.bewaar(zonder, 5000);
        check(namen(WachtwoordAuth.metCode(k, "", 0)).equals("Dienst a,Dienst b,Dienst c"), "op naam");
        check(namen(WachtwoordAuth.metCode(k, "", 1)).equals("Dienst c,Dienst a,Dienst b"), "favorieten eerst");
        check(namen(WachtwoordAuth.metCode(k, "", 2)).equals("Dienst c,Dienst b,Dienst a"), "nieuwste eerst");
        check(namen(WachtwoordAuth.metCode(k, "b", 0)).contains("Dienst b") && WachtwoordAuth.metCode(k, "zonder", 0).isEmpty(), "zoeken");
    }

    private static String namen(List<WachtwoordKluis.Item> l) {
        StringBuilder b = new StringBuilder();
        for (WachtwoordKluis.Item i : l) b.append(b.length() > 0 ? "," : "").append(i.titel);
        return b.toString();
    }

    static void instellingen() {
        check(WachtwoordInstellingen.kies(30, WachtwoordInstellingen.DAGEN, 30) == 30);
        check(WachtwoordInstellingen.kies(3, WachtwoordInstellingen.DAGEN, 30) == 30, "onbekend = standaard");
        check(WachtwoordInstellingen.kies(0, WachtwoordInstellingen.VERSIES, 10) == 0);
        check(WachtwoordInstellingen.kies(-5, WachtwoordInstellingen.SLOT_MIN, 5) == 5);
        // De grootste keuze past binnen wat er gelezen wordt.
        int max = 0;
        for (int n : WachtwoordInstellingen.VERSIES) max = Math.max(max, n);
        check(max <= WachtwoordKluis.MAX_VERSIES);
        // Elke instelling: een eigen sleutel, de standaard is een van de keuzes, en geen dubbele keuzes.
        java.util.Set<String> sleutels = new java.util.HashSet<>(java.util.Arrays.asList("weergave", "prullenbakDagen", "versies", "slotMin",
                "klembordSec", "toonSec", "bwMin", "bwWifi"));
        List<WachtwoordInstellingen.Keuze> alle = new ArrayList<>(java.util.Arrays.asList(WachtwoordInstellingen.WEERGAVE));
        alle.addAll(java.util.Arrays.asList(WachtwoordInstellingen.GEDRAG));
        for (WachtwoordInstellingen.Keuze k : alle) {
            check(sleutels.add(k.sleutel), "dubbele sleutel " + k.sleutel);
            check(WachtwoordInstellingen.kies(k.std, k.waarden, Integer.MIN_VALUE) == k.std, k.sleutel);
            java.util.Set<Integer> w = new java.util.HashSet<>();
            for (int n : k.waarden) check(w.add(n), "dubbele keuze " + k.sleutel);
            check(WachtwoordInstellingen.kies(987654, k.waarden, k.std) == k.std, "onbekend = standaard " + k.sleutel);
        }
        // Zonder instelling blijft alles zoals het was; even weg = meteen op slot.
        check(WachtwoordInstellingen.EVEN_WEG.std == 0 && WachtwoordInstellingen.METEEN_TONEN.std == 0 && WachtwoordInstellingen.TIK.std == 0);
        check(WachtwoordInstellingen.OPENT_OP.waarden.length == WachtwoordInstellingen.FILTERS.length);
        check(!WachtwoordInstellingen.opTijdTerug(0, 5) && WachtwoordInstellingen.opTijdTerug(10, 10) && !WachtwoordInstellingen.opTijdTerug(10, 11), "even weg");
        check(WachtwoordInstellingen.evenWeg(true, false, true, 300) == 300_000L, "even weg: ingesteld");
        check(WachtwoordInstellingen.evenWeg(true, false, true, 0) == 0, "standaard meteen op slot");
        check(WachtwoordInstellingen.evenWeg(false, false, true, 300) == 0, "ander scherm (instellingen, importeren): op slot");
        check(WachtwoordInstellingen.evenWeg(true, true, true, 300) == 0, "er loopt een import: op slot");
        check(WachtwoordInstellingen.evenWeg(true, false, false, 300) == 0, "scherm uit of telefoon op slot: op slot");
        for (int n : WachtwoordInstellingen.GEN_LENGTE.waarden) check(n >= WachtwoordKluis.MIN_LENGTE && n <= WachtwoordKluis.MAX_LENGTE);
        for (int n : WachtwoordInstellingen.PER_PAGINA.waarden) check(n >= 0 && n <= 25, "geen lange lijst");
    }

    static WachtwoordKluis.Item sorteerItem(String titel, long gewijzigd, long gemaakt, long wwSinds, boolean fav) {
        WachtwoordKluis.Item i = new WachtwoordKluis.Item();
        i.titel = titel; i.gewijzigd = gewijzigd; i.gemaakt = gemaakt; i.wwSinds = wwSinds; i.favoriet = fav;
        return i;
    }

    static String volgorde(int soort, boolean fav) {
        List<WachtwoordKluis.Item> l = new ArrayList<>(java.util.Arrays.asList(sorteerItem("a", 1, 9, 0, false),
                sorteerItem("b", 3, 2, 50, false), sorteerItem("c", 2, 5, 10, true), sorteerItem("d", 3, 1, 30, true)));
        WachtwoordInstellingen.sorteer(l, soort, fav);
        StringBuilder b = new StringBuilder();
        for (WachtwoordKluis.Item i : l) b.append(i.titel);
        return b.toString();
    }

    static void weergave() {
        check("abcd".equals(volgorde(WachtwoordInstellingen.NAAM, false)) && "cdab".equals(volgorde(WachtwoordInstellingen.NAAM, true)), "naam");
        check("dcba".equals(volgorde(WachtwoordInstellingen.NAAM_OM, false)) && "dcba".equals(volgorde(WachtwoordInstellingen.NAAM_OM, true)), "omgekeerd");
        check("bdca".equals(volgorde(WachtwoordInstellingen.GEWIJZIGD, false)) && "dcba".equals(volgorde(WachtwoordInstellingen.GEWIJZIGD, true)), "gewijzigd");
        check("acbd".equals(volgorde(WachtwoordInstellingen.NIEUWSTE, false)), "nieuwste");
        check("cdba".equals(volgorde(WachtwoordInstellingen.WW_OUDSTE, false)), "oudste wachtwoord, onbekend achteraan");
        // De website onder de naam.
        check("winkel.nl".equals(site("https://www.winkel.nl/inloggen?x=1")) && "winkel.nl".equals(site("winkel.nl/pad")));
        check("winkel.nl:8443".equals(site("HTTPS://ik:geheim@winkel.nl:8443#a")), "geen inloggegevens uit het adres");
        check("".equals(site("androidapp://com.voorbeeld")) && "".equals(site("")) && "".equals(WachtwoordLijst.siteNaam(Collections.<String>emptyList())));
        check("b.nl".equals(WachtwoordLijst.siteNaam(java.util.Arrays.asList("androidapp://a", "http://b.nl"))));
        // De generator met de ingestelde tekens.
        Random r = new Random(7);
        boolean lijkend = false;
        for (int n = 0; n < 200; n++) {
            String w = WachtwoordKluis.genereer(16, true, WachtwoordKluis.TEKENS_EENVOUDIG, false, r);
            check(w.matches("[A-Za-z0-9._!-]{16}") && w.matches(".*[0-9].*") && w.matches(".*[._!-].*") && !w.matches(".*[lIO01].*"), "eenvoudig");
            if (WachtwoordKluis.genereer(16, true, "", true, r).matches(".*[lIO01].*")) lijkend = true;
        }
        for (int n = 0; n < 200; n++) check(WachtwoordKluis.genereer(16, false, "", true, r).matches("[A-Za-z]{16}"), "zonder cijfers, ook geen 0 of 1");
        check(lijkend, "ook tekens die op elkaar lijken");
    }

    static String site(String w) { return WachtwoordLijst.siteNaam(Collections.singletonList(w)); }
}
