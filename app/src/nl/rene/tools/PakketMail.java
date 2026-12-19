package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pakketten uit Gmail: met de Google-koppeling van Facturen (alleen lezen, gmail.readonly) zoekt Tools in de mails van de
 * afgelopen twee weken naar links en codes van vervoerders, en zet die als zending in Pakketten. Alleen als Rene het
 * aanzet. Tools wijzigt niets in Gmail; van een mail bewaart het alleen het onderwerp, de afzender en de datum (als naam).
 */
final class PakketMail {
    private PakketMail() { }

    static final int MAX_MAILS = 40, MAX_GEZIEN = 500;
    static final long ELKE = 3 * Pakketten.UUR;

    /** De zoekopdracht voor Gmail (zuiver, getest). */
    static String zoekvraag() {
        return "newer_than:14d -in:spam -in:trash (dhl OR postnl OR dpd OR gls OR \"track\" OR \"trace\" OR \"volg je\" OR \"volg uw\" OR verzonden OR verzending OR zending OR pakket OR bezorging OR onderweg)";
    }

    static boolean kan(Context c) {
        try { return FacturenDrive.gekoppeld(c) && FacturenDrive.heeftRecht(c, "gmail"); } catch (Throwable t) { return false; }
    }

    /** Alle tekst van een mail om in te zoeken: onderwerp, platte tekst, html en de adressen van de links. Hooguit 300.000 tekens. */
    static String tekst(JSONObject payload) {
        StringBuilder b = new StringBuilder();
        b.append(FacturenGmail.kop(payload, "Subject")).append('\n');
        delen(payload, b, 0);
        return b.length() > 300_000 ? b.substring(0, 300_000) : b.toString();
    }

    private static void delen(JSONObject deel, StringBuilder b, int diepte) {
        if (deel == null || diepte > 8 || b.length() > 300_000) return;
        String mime = deel.optString("mimeType").toLowerCase(java.util.Locale.ROOT);
        JSONObject body = deel.optJSONObject("body");
        if ((mime.equals("text/plain") || mime.equals("text/html")) && deel.optString("filename", "").isEmpty() && body != null && !body.optString("data").isEmpty()) {
            try {
                String s = new String(DocTekst.base64(body.optString("data")), StandardCharsets.UTF_8);
                // in html staan de links in href="…": die met &amp; netjes (PakketCode leest ze uit de tekst)
                b.append(s.replace("&amp;", "&").replace("&#x3D;", "=").replace("&#61;", "=")).append('\n');
            } catch (Throwable ignored) { }
        }
        JSONArray parts = deel.optJSONArray("parts");
        for (int i = 0; parts != null && i < parts.length(); i++) delen(parts.optJSONObject(i), b, diepte + 1);
    }

    /** Wanneer de mail weer aan de beurt is (Long.MAX_VALUE = staat uit of kan niet). */
    static long aanDeBeurt(JSONObject d) {
        JSONObject inst = d.optJSONObject("instellingen"), m = d.optJSONObject("mail");
        if (inst == null || !inst.optBoolean("mail")) return Long.MAX_VALUE;
        long laatst = m == null ? 0 : m.optLong("laatst");
        int fouten = m == null ? 0 : m.optInt("fouten");
        return laatst + (fouten > 0 ? Math.min(24 * Pakketten.UUR, ELKE << Math.min(fouten, 3)) : ELKE);
    }

    /** Gmail doorzoeken. Geeft {ok, nieuw, bekeken} of gooit een fout met een Nederlandse zin. */
    static final java.util.concurrent.atomic.AtomicBoolean BEZIG = new java.util.concurrent.atomic.AtomicBoolean();

    /** Codes van alleen cijfers (DPD, GLS) alleen uit een mail van die vervoerder zelf: anders is het vaak een order- of klantnummer. */
    static boolean vanVervoerder(String from) {
        String f = from == null ? "" : from.toLowerCase(java.util.Locale.ROOT);
        int at = f.lastIndexOf('@');
        if (at < 0) return false;
        int e = at + 1; // het domein loopt tot het eerste teken dat er niet in hoort (één keer langs de tekst)
        while (e < f.length() && e - at <= 254) {
            char ch = f.charAt(e);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '-') e++; else break;
        }
        String dom = f.substring(at + 1, e);
        if (dom.length() > 253) return false;
        return dom.matches("(.*\\.)?(dpd|gls|gls-info|gls-group|dhl|dhlparcel|dhlecommerce|postnl)\\.[a-z]{2,4}");
    }

    static JSONObject zoek(Context c) throws Exception {
        if (!BEZIG.compareAndSet(false, true)) return new JSONObject().put("ok", true).put("nieuw", 0).put("bekeken", 0).put("bezig", true);
        try { return zoekNu(c); } finally { BEZIG.set(false); }
    }

    private static JSONObject zoekNu(Context c) throws Exception {
        if (!FacturenDrive.gekoppeld(c)) throw new Pakketten.Fout(Taal.T("Koppel eerst Google (Facturen → Koppelingen) en geef toegang tot Gmail"));
        if (!FacturenDrive.heeftRecht(c, "gmail")) throw new Pakketten.Fout(Taal.T("Geef Tools toegang tot Gmail (Facturen → Koppelingen → Google)"));
        JSONObject d = Pakketten.leesOfFout(c);
        JSONObject m = d.optJSONObject("mail");
        Set<String> gezien = new LinkedHashSet<>();
        JSONArray g = m.optJSONArray("gezien");
        for (int i = 0; g != null && i < g.length(); i++) gezien.add(g.optString(i));
        int nieuw = 0, bekeken = 0;
        String fout = "";
        List<String> klaar = new ArrayList<>();
        try {
            JSONObject r = FacturenDrive.api(c, "GET", FacturenGmail.API + "/messages?maxResults=" + MAX_MAILS + "&q=" + FacturenDrive.enc(zoekvraag()), null);
            JSONArray l = r.optJSONArray("messages");
            for (int i = 0; l != null && i < l.length(); i++) {
                String id = l.optJSONObject(i).optString("id");
                if (!id.matches("[A-Za-z0-9_-]{1,64}") || gezien.contains(id)) continue;
                try {
                    JSONObject msg = FacturenDrive.api(c, "GET", FacturenGmail.API + "/messages/" + id + "?format=full", null);
                    JSONObject payload = msg.optJSONObject("payload");
                    bekeken++;
                    String from = FacturenGmail.kop(payload, "From");
                    String onderwerp = FacturenGmail.kop(payload, "Subject"), van = FacturenMail.afzenderNaam(from);
                    for (PakketCode.Gevonden x : PakketCode.uit(tekst(payload), vanVervoerder(from))) {
                        String naam = onderwerp.isEmpty() ? van : van.isEmpty() ? onderwerp : van + ": " + onderwerp;
                        JSONObject info = new JSONObject().put("onderwerp", NieuwsFeed.cut(PakketStand.schoon(onderwerp), 200)).put("van", NieuwsFeed.cut(PakketStand.schoon(van), 120)).put("datum", msg.optLong("internalDate"));
                        JSONObject z = Pakketten.toevoegen(c, x.vervoerder, x.code, x.postcode, x.land, naam, "mail", info);
                        if (z != null && !z.optBoolean("al")) nieuw++;
                    }
                    klaar.add(id);
                } catch (Pakketten.Fout e) {
                    // een code die niet kan: niet steeds opnieuw; is de lijst vol, dan later nog eens (niets kwijt)
                    if (!Taal.T("Er staan al 100 pakketten in de lijst: haal er eerst een paar weg.").equals(e.getMessage())) klaar.add(id);
                } catch (Exception e) {
                    if (fout.isEmpty()) fout = Taal.T("Niet alle mails waren te lezen");
                }
            }
        } catch (Exception e) {
            String reden = e instanceof Pakketten.Fout ? e.getMessage() : Taal.T("Gmail was niet bereikbaar");
            synchronized (Pakketten.class) {
                JSONObject d2 = Pakketten.leesOfFout(c);
                JSONObject m2 = d2.optJSONObject("mail");
                m2.put("laatst", System.currentTimeMillis()).put("fout", reden).put("fouten", m2.optInt("fouten") + 1);
                Pakketten.bewaar(c, d2);
            }
            App.log(c, "PAKKET", "mail mislukt: " + Pakketten.reden(e));
            throw new Pakketten.Fout(reden);
        }
        synchronized (Pakketten.class) {
            JSONObject d2 = Pakketten.leesOfFout(c);
            JSONObject m2 = d2.optJSONObject("mail");
            JSONArray ng = new JSONArray();
            for (String id : klaar) ng.put(id);
            JSONArray oud = m2.optJSONArray("gezien");
            for (int i = 0; oud != null && i < oud.length() && ng.length() < MAX_GEZIEN; i++) if (!klaar.contains(oud.optString(i))) ng.put(oud.optString(i));
            m2.put("gezien", ng).put("laatst", System.currentTimeMillis()).put("fout", fout).put("fouten", 0).put("gevonden", nieuw);
            Pakketten.bewaar(c, d2);
        }
        App.log(c, "PAKKET", "mail: " + bekeken + " bekeken, " + nieuw + " nieuw");
        return new JSONObject().put("ok", true).put("nieuw", nieuw).put("bekeken", bekeken);
    }
}
