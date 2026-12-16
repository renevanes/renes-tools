package nl.rene.tools;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/** Reisverzoek ondertekenen: zoekvraag, antwoordkoppen en het verzoek voor een concept in Gmail. Alle adressen zijn verzonnen. */
public class ReisVerzoekTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // ---------- zoekvraag ----------
        String q = ReisVerzoek.zoekvraag(7, "", "");
        check(q.startsWith("has:attachment filename:pdf newer_than:7d ("), "standaard: PDF-bijlage, de laatste 7 dagen");
        check(q.contains("\"reizen met minderjarige\"") && q.contains("toestemming OR filename:toestemming"), "standaard zoekwoorden, met bestandsnaam");
        check(!q.contains("from:"), "zonder afzenders: van iedereen");
        check(ReisVerzoek.zoekvraag(0, "", "").contains("newer_than:7d"), "0 dagen = standaard 7");
        check(ReisVerzoek.zoekvraag(5000, "", "").contains("newer_than:365d"), "hooguit een jaar");
        q = ReisVerzoek.zoekvraag(14, "reis; vakantie\nparijs", "ouder@example.com, \"Ouder Twee\"");
        check(q.contains("newer_than:14d") && q.contains("(reis OR filename:reis OR vakantie OR filename:vakantie OR parijs OR filename:parijs)"), "eigen zoekwoorden");
        check(q.endsWith(" from:(ouder@example.com OR \"Ouder Twee\")"), "alleen van gekozen afzenders");
        check(!ReisVerzoek.zoekvraag(7, "a) OR (in:anywhere", "").contains("(in:anywhere"), "haakjes en aanhalingstekens uit de invoer gaan weg");
        check(ReisVerzoek.delen("x,,  ,y").size() == 2, "lege stukken tellen niet");

        // ---------- koppen ----------
        check("Re: Toestemming reis".equals(ReisVerzoek.antwoordOnderwerp("Toestemming reis")), "onderwerp krijgt Re:");
        check("RE: Toestemming".equals(ReisVerzoek.antwoordOnderwerp("RE: Toestemming")), "Re: niet dubbel");
        check("Re: a b".equals(ReisVerzoek.antwoordOnderwerp("a\r\nb")), "geen regeleinde in het onderwerp");
        check(ReisVerzoek.antwoordOnderwerp("").startsWith("Re: "), "leeg onderwerp: een vast onderwerp");
        check("ouder.twee@example.com".equals(ReisVerzoek.adres("\"Ouder Twee\" <ouder.twee@example.com>")), "adres uit Naam <adres>");
        check("x@example.nl".equals(ReisVerzoek.adres(" x@example.nl ")), "kaal adres");
        check("".equals(ReisVerzoek.adres("Ouder Twee")) && "".equals(ReisVerzoek.adres("a@b.nl\r\nBcc: c@d.nl")) && "".equals(ReisVerzoek.adres(null)), "geen adres = leeg");
        check("a@b.nl".equals(ReisVerzoek.adres("x <a@b.nl>\r\nBcc: c@d.nl")), "alleen het adres tussen < >, niets erachter");
        check("b@y.nl".equals(ReisVerzoek.adres("Ouder <geen>, b@y.nl")), "Reply-To met meer adressen: het eerste geldige");
        check("<abc@mail.example.com>".equals(ReisVerzoek.messageId(" <abc@mail.example.com> ")), "Message-ID");
        check("".equals(ReisVerzoek.messageId("geen id")), "geen Message-ID");
        check("<1@x> <2@x>".equals(ReisVerzoek.referenties("<1@x>", "<2@x>")), "References: bestaand plus deze mail");
        check("<1@x>".equals(ReisVerzoek.referenties("<1@x>", "<1@x>")), "References niet dubbel");
        StringBuilder veel = new StringBuilder();
        for (int i = 0; i < 30; i++) veel.append("<").append(i).append("@x> ");
        String r = ReisVerzoek.referenties(veel.toString(), "<nieuw@x>");
        check(r.split(" ").length == 20 && r.startsWith("<0@x>") && r.endsWith("<nieuw@x>"), "hooguit 20 References, begin en eind blijven");
        check(ReisVerzoek.gmailId("18c0a1b2c3d4e5f6") && !ReisVerzoek.gmailId("../x") && !ReisVerzoek.gmailId(""), "alleen geldige Gmail-id's");

        // ---------- de mail en het concept ----------
        FacturenEmail.Bericht b = new FacturenEmail.Bericht();
        b.van = "ik@example.nl"; b.aan.add("ouder.twee@example.com"); b.onderwerp = "Re: Toestemming reis"; b.tekst = "Hallo,\n\nHierbij.";
        b.bijlagen.add(new FacturenEmail.Bijlage("toestemming.pdf", "application/pdf", "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII)));
        String m = new String(ReisVerzoek.mime(b, "<abc@mail.example.com>", "<0@x> <abc@mail.example.com>", 1_700_000_000_000L), StandardCharsets.US_ASCII);
        check(m.startsWith("In-Reply-To: <abc@mail.example.com>\r\nReferences: <0@x>\r\n <abc@mail.example.com>\r\nFrom: <ik@example.nl>\r\n"), "antwoordkoppen vooraan, References gevouwen");
        check(m.contains("To: ouder.twee@example.com\r\n") && m.contains("filename=\"toestemming.pdf\""), "aan de afzender, met bijlage");
        check(new String(ReisVerzoek.mime(b, "", "", 1L), StandardCharsets.US_ASCII).startsWith("From: "), "zonder Message-ID: een gewone mail");
        boolean geweigerd = false;
        try { ReisVerzoek.mime(b, "<a@x>\r\nBcc: c@d.nl", "", 1L); } catch (IllegalArgumentException e) { geweigerd = true; }
        check(geweigerd, "geen regeleinde in de antwoordkoppen");
        String body = new String(ReisVerzoek.conceptBody("GRENS", "18c0a1b2c3d4e5f6", "MAIL".getBytes(StandardCharsets.US_ASCII)), StandardCharsets.UTF_8);
        String json = body.substring(body.indexOf("\r\n\r\n") + 4, body.indexOf("\r\n--GRENS\r\n"));
        check(body.startsWith("--GRENS\r\nContent-Type: application/json") && "18c0a1b2c3d4e5f6".equals(new JSONObject(json).getJSONObject("message").getString("threadId")), "concept in dezelfde draad");
        check(body.contains("Content-Type: message/rfc822\r\n\r\nMAIL\r\n--GRENS--\r\n"), "de mail als tweede deel");
        body = new String(ReisVerzoek.conceptBody("G", "../x", new byte[0]), StandardCharsets.UTF_8);
        check(body.contains("{\"message\":{}}"), "een vreemde draad gaat niet mee");

        // Het recht gmail.compose kan ook versturen: Tools gebruikt het alleen voor concepten
        StringBuilder alles = new StringBuilder();
        java.io.File[] bron = new java.io.File("app/src/nl/rene/tools").listFiles();
        for (java.io.File f : bron == null ? new java.io.File[0] : bron)
            if (f.getName().endsWith(".java")) alles.append(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        check(alles.length() > 0 && !alles.toString().contains("drafts/send") && !alles.toString().contains("/drafts/") , "geen concept versturen vanuit Tools");
        check(alles.toString().contains("users/me/drafts?uploadType=multipart"), "alleen concepten maken");

        if (fails > 0) { System.out.println(fails + " mislukt"); System.exit(1); }
    }
}
