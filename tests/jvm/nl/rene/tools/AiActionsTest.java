package nl.rene.tools;

import java.util.Calendar;
import java.util.TimeZone;

/** Acties van de assistent: herkennen, de regel van het model lezen, datums en tijden uit gewone taal, en voorlezen. */
public class AiActionsTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "✓ " : "✗ ") + what); if (!ok) fails++; }

    static final TimeZone TZ = TimeZone.getTimeZone("Europe/Amsterdam");
    static long t(int y, int mo, int d, int h, int mi) { Calendar c = Calendar.getInstance(TZ); c.clear(); c.set(y, mo - 1, d, h, mi, 0); return c.getTimeInMillis(); }
    static String fmt(long ms) { Calendar c = Calendar.getInstance(TZ); c.setTimeInMillis(ms); return String.format("%04d-%02d-%02d %02d:%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)); }

    public static void main(String[] args) {
        // Zaterdag 24 oktober 2026, 14:05 (de nacht erna gaat de klok een uur terug)
        long now = t(2026, 10, 24, 14, 5);

        // Wanneer krijgt het model de opdracht mee
        check(AiActions.wanted("Herinner me morgen om 9 uur aan de vuilnis"), "herinner me … = actie");
        check(AiActions.wanted("Maak een notitie: boodschappen melk en brood") && AiActions.wanted("noteer even dat de monteur dinsdag komt"), "notitie / noteer = actie");
        check(AiActions.wanted("Zet de tandarts vrijdag om 10 uur in mijn agenda"), "agenda = actie");
        check(!AiActions.wanted("Wat is de hoofdstad van Frankrijk?") && !AiActions.wanted(null) && !AiActions.wanted(""), "gewone vraag: geen actie");
        check(!AiActions.wanted("Onthoud dat ik op dinsdag sport") && !AiActions.wanted("Vergeet dat ik in Delft woon"), "onthoud/vergeet = geheugen, geen actie");
        // Met een MCP-koppeling aan: een opdracht aan de app of het geheugen blijft op de telefoon, een vraag niet
        for (String s : new String[]{"Onthoud dat mijn pincode 1234 is", "Onthoud: de code is 1234", "Kun je onthouden dat ik op dinsdag sport?", "Vergeet dat ik in Delft woon", "Remember that my PIN is 1234", "Herinner me aan het cadeau voor Jos", "Kun je een afspraak maken met Jos?", "Zet de tandarts vrijdag om 10 uur in mijn agenda", "Noteer: melk en brood", "Remind me to call Jos",
                "Alsjeblieft onthoud dat mijn pincode 1234 is", "Alsjeblieft vergeet dat ik in Delft woon", "Kun je alsjeblieft onthouden dat mijn code 1234 is", "Kun je voor me onthouden dat de sleutel bij Jos ligt?", "Wil je even onthouden dat ik later kom", "En onthoud dat ik later kom", "De sleutel ligt bij Jos, onthoud dat", "Bewaar dat het nummer 4321 is",
                "Wanneer ik thuis ben, herinner me aan mijn medicijnen", "When I get home, remind me to call Jos", "Do remind me to call Jos", "Is het mogelijk om een afspraak te maken met dokter Jansen?", "Is er morgen plek in mijn agenda? Zet de tandarts om 10 uur erin",
                "Kun je Jos een bericht sturen dat ik later kom", "Kun je Jos appen dat ik in het ziekenhuis lig", "Mail Jos dat ik later kom", "Voeg melk toe aan mijn lijst", "Plan morgen om 10 uur de tandarts",
                "Don't forget that the door code is 4321", "Don’t forget the milk", "Make a note: door code 4321", "Save this note: door code 4321", "Can you please remember that I am late",
                "Mijn alarmcode is 4321", "Zet mijn wachtwoord op geheim123", "Wat staat er in mijn notities over mijn uitslag?",
                "Je moet onthouden dat ik later kom", "Ik wil dat je onthoudt dat ik later kom", "Laat me niet vergeten dat ik morgen weg moet", "Ik mag niet vergeten te bellen", "Schrijf even op: melk", "Schrijf voor me op dat ik later kom", "Sla dit op: melk", "Create an appointment with Jos",
                "Mijn code is 4321", "Wat was mijn laatste sms?", "Wie belde mij gisteren?"})
            check(AiActions.eigen(s), "blijft op de telefoon: " + s);
        for (String s : new String[]{"Wat schrijven ze over de AI-agenda van Europa?", "Welke modellen zijn er nu?", "Hoe maak je een goede notitie met AI?", "Vertel iets over AI-agents", "What is new in AI?", "Zoek naar de AI-agenda van Europa", "Vertel over de agenda van OpenAI", "Hoe onthouden taalmodellen een gesprek?", "Do language models take notes?", "Wat is een goede app om te leren programmeren?", "Is er een plan voor AI in Europa?", "Welke AI kan mijn code reviewen?", "Can AI write my code?", "Wat is de slag om AI-chips?", "", null})
            check(!AiActions.eigen(s), "geen eigen opdracht: " + s);
        { StringBuilder sp = new StringBuilder("schrijf"); for (int i = 0; i < 2000; i++) sp.append(' ');
          long t0 = System.nanoTime(); AiActions.eigen(sp.toString()); check(System.nanoTime() - t0 < 3_000_000_000L, "eigen blijft snel op een lange, rare zin"); }
        StringBuilder lang = new StringBuilder("Vat samen: ");
        for (int i = 0; i < 80; i++) lang.append("we hebben een afspraak in de agenda gezet. ");
        check(!AiActions.wanted(lang.toString()), "lange geplakte tekst: geen actie");

        String p = AiActions.prompt(now, TZ);
        check(p.contains("zaterdag 24 oktober 2026, 14:05") && p.contains("morgen zondag 2026-10-25") && p.contains("overmorgen maandag 2026-10-26") && p.contains("vrijdag 2026-10-30"), "opdracht met vandaag, morgen en de komende dagen");
        check(p.contains("[[herinnering: JJJJ-MM-DD UU:MM |") && p.contains("[[notitie:") && p.contains("[[agenda:"), "opdracht met de drie regels");

        // Datum en tijd uit gewone taal
        AiActions.When w = AiActions.when("morgen om 9 uur", now, TZ);
        check(w.day == t(2026, 10, 25, 0, 0) && w.min == 9 * 60, "morgen om 9 uur");
        check(AiActions.when("overmorgen om half 3", now, TZ).day == t(2026, 10, 26, 0, 0) && AiActions.when("overmorgen om half 3", now, TZ).min == 14 * 60 + 30, "overmorgen om half 3 = 14:30");
        check(AiActions.when("vanavond om 8", now, TZ).min == 20 * 60 && AiActions.when("vanavond om 8", now, TZ).day == t(2026, 10, 24, 0, 0), "vanavond om 8 = 20:00 vandaag");
        check(AiActions.when("om 7 uur 's ochtends", now, TZ).min == 7 * 60 && AiActions.when("om 8 uur 's avonds", now, TZ).min == 20 * 60, "'s ochtends en 's avonds");
        check(AiActions.when("kwart over 3", now, TZ).min == 15 * 60 + 15 && AiActions.when("kwart voor 9", now, TZ).min == 8 * 60 + 45, "kwart over / kwart voor (niet: over 3 uur)");
        check(AiActions.when("om 09:00", now, TZ).min == 9 * 60 && AiActions.when("14.30 uur", now, TZ).min == 14 * 60 + 30, "09:00 en 14.30 uur");
        check(AiActions.when("zaterdag", now, TZ).day == t(2026, 10, 31, 0, 0), "zaterdag op een zaterdag = volgende week");
        check(AiActions.when("dinsdag", now, TZ).day == t(2026, 10, 27, 0, 0) && AiActions.when("aanstaande vrijdag", now, TZ).day == t(2026, 10, 30, 0, 0), "dinsdag, aanstaande vrijdag");
        check(AiActions.when("volgende week dinsdag", now, TZ).day == t(2026, 10, 27, 0, 0), "volgende week dinsdag (op zaterdag: de week die maandag begint)");
        long mon = t(2026, 10, 26, 10, 0);
        check(AiActions.when("volgende week dinsdag", mon, TZ).day == t(2026, 11, 3, 0, 0) && AiActions.when("dinsdag", mon, TZ).day == t(2026, 10, 27, 0, 0), "op maandag: dinsdag = morgen, volgende week dinsdag = over 8 dagen");
        check(AiActions.when("25 okt", now, TZ).day == t(2026, 10, 25, 0, 0) && AiActions.when("3 januari", now, TZ).day == t(2027, 1, 3, 0, 0), "25 okt; 3 januari (voorbij: volgend jaar)");
        check(AiActions.when("op 2-11 om 10 uur", now, TZ).day == t(2026, 11, 2, 0, 0) && AiActions.when("2026-12-01", now, TZ).day == t(2026, 12, 1, 0, 0), "2-11 en 2026-12-01");
        check(AiActions.when("31-02", now, TZ).day < 0, "31 februari bestaat niet");
        check(AiActions.when("over 2 uur", now, TZ).abs == now + 2 * 3_600_000L && AiActions.when("over een kwartier", now, TZ).abs == now + 15 * 60_000L && AiActions.when("over een half uur", now, TZ).abs == now + 30 * 60_000L, "over 2 uur / een kwartier / een half uur");
        check(AiActions.when("over 3 dagen", now, TZ).day == t(2026, 10, 27, 0, 0), "over 3 dagen");
        check(AiActions.when("morgenochtend", now, TZ).sug == 9 * 60 && AiActions.when("morgenochtend", now, TZ).min < 0, "morgenochtend: dag, tijd nog kiezen (voorstel 9:00)");
        w = AiActions.when("morgen om 9 uur aan de vuilnis", now, TZ);
        check(w.rest.equals("aan de vuilnis"), "rest zonder datum en tijd: " + w.rest);
        check(!AiActions.when("wat is de hoofdstad van Frankrijk", now, TZ).any(), "geen datum in een gewone zin");
        // Bereiken en bedragen zijn geen datum of tijd
        w = AiActions.when("morgen tussen 9-10 uur", now, TZ);
        check(w.day == t(2026, 10, 25, 0, 0) && w.min == 9 * 60, "morgen tussen 9-10 uur = morgen 9:00, niet 9 oktober");
        w = AiActions.when("bel tussen 9-10", now, TZ);
        check(w.day < 0 && w.min == 9 * 60, "bel tussen 9-10 = 9:00 (geen datum)");
        w = AiActions.when("van 9-10 uur", now, TZ);
        check(w.day < 0 && w.min == 9 * 60, "9-10 uur = 9:00");
        check(AiActions.when("24/7 bereikbaar", now, TZ).day < 0, "24/7 is geen datum");
        check(AiActions.when("zaterdag 2-11", now, TZ).day == t(2026, 10, 31, 0, 0), "dagnaam gaat voor een dag-maand zonder jaar");
        check(AiActions.when("op 2-11-2026", now, TZ).day == t(2026, 11, 2, 0, 0), "dag-maand met jaar blijft een datum");
        w = AiActions.when("het kost 2.50 euro", now, TZ);
        check(w.min < 0, "2.50 euro is geen tijd");
        check(AiActions.when("€ 9.95 en om 14.30", now, TZ).min == 14 * 60 + 30, "bedrag overgeslagen, de tijd erna telt");
        // anderhalf
        check(AiActions.when("over anderhalf uur", now, TZ).abs == now + 90 * 60_000L, "over anderhalf uur = 90 minuten");
        check(AiActions.when("over anderhalve dag", now, TZ).abs == now + 36 * 3_600_000L, "over anderhalve dag = 36 uur");
        check(AiActions.when("over anderhalve week", now, TZ).day == t(2026, 11, 4, 0, 0), "over anderhalve week = over 11 dagen");
        check(AiActions.when("over een half uur", now, TZ).abs == now + 30 * 60_000L, "over een half uur blijft 30 minuten");
        // 's nachts
        check(AiActions.when("om 11 uur 's nachts", now, TZ).min == 23 * 60, "11 uur 's nachts = 23:00");
        check(AiActions.when("om 12 uur 's nachts", now, TZ).min == 0, "12 uur 's nachts = 00:00");
        check(AiActions.when("kwart voor 12 's nachts", now, TZ).min == 23 * 60 + 45, "kwart voor 12 's nachts = 23:45");
        check(AiActions.when("om 2 uur 's nachts", now, TZ).min == 2 * 60, "2 uur 's nachts = 02:00");
        w = AiActions.when("vannacht om 2 uur", now, TZ);
        check(w.day == t(2026, 10, 25, 0, 0) && w.min == 2 * 60, "vannacht om 2 uur ('s middags gevraagd) = morgen 02:00");
        // half en kwart voor: de middagregel op het uur zelf, net als "om 6"
        check(AiActions.when("om half 7", now, TZ).min == 18 * 60 + 30 && AiActions.when("om 6", now, TZ).min == 18 * 60, "half 7 = 18:30, om 6 = 18:00");
        check(AiActions.when("half 1", now, TZ).min == 12 * 60 + 30 && AiActions.when("half 10", now, TZ).min == 9 * 60 + 30, "half 1 = 12:30, half 10 = 9:30");
        check(AiActions.when("kwart voor 7", now, TZ).min == 18 * 60 + 45 && AiActions.when("half 8 's ochtends", now, TZ).min == 7 * 60 + 30, "kwart voor 7 = 18:45; half 8 's ochtends = 7:30");
        // Na de klokwissel (25 oktober): 9 uur blijft 9 uur
        check(fmt(AiActions.at(t(2026, 10, 25, 0, 0), 9 * 60, TZ)).equals("2026-10-25 09:00"), "klokwissel: 9:00 blijft 9:00");

        // De regel van het model
        String ans = "Prima, ik zet een herinnering voor je.\n[[herinnering: 2026-10-25 09:00 | Jos bellen]]";
        check(AiActions.strip(ans).equals("Prima, ik zet een herinnering voor je."), "regel uit het antwoord gehaald");
        AiActions.Act a = AiActions.parse(ans, "Herinner me eraan Jos te bellen", now, TZ);
        check(a != null && "herinnering".equals(a.type) && "Jos bellen".equals(a.title) && "2026-10-25 09:00".equals(fmt(a.at)) && a.need.isEmpty(), "herinnering met moment van het model");
        // Het model rekent fout, de vraag zegt "morgen om 9 uur": de vraag wint
        a = AiActions.parse("Goed.\n[[herinnering: 2026-10-26 10:00 | de vuilnis buiten zetten]]", "Herinner me morgen om 9 uur aan de vuilnis", now, TZ);
        check(a != null && "2026-10-25 09:00".equals(fmt(a.at)) && "De vuilnis buiten zetten".equals(a.title), "vraag gaat voor het model: " + (a == null ? "null" : fmt(a.at)));
        // Alleen een dag in de vraag, tijd van het model op dezelfde dag
        a = AiActions.parse("[[herinnering: 2026-10-27 08:30 | Pakket ophalen]]", "Herinner me dinsdag aan het pakket", now, TZ);
        check(a != null && "2026-10-27 08:30".equals(fmt(a.at)), "dag uit de vraag, tijd van het model");
        // Alleen een dag, model noemt een andere dag: tijd zelf kiezen
        a = AiActions.parse("[[herinnering: 2026-10-28 08:30 | Pakket ophalen]]", "Herinner me dinsdag aan het pakket", now, TZ);
        check(a != null && a.at == 0 && "tijd".equals(a.need) && a.day == t(2026, 10, 27, 0, 0), "andere dag van het model: tijd zelf kiezen");
        // Geen moment: kiezen
        a = AiActions.parse("[[herinnering:  | Jos bellen]]", "Herinner me eraan Jos te bellen", now, TZ);
        check(a != null && a.at == 0 && "datum".equals(a.need), "leeg moment: zelf kiezen");
        a = AiActions.parse("[[herinnering: JJJJ-MM-DD UU:MM | Jos bellen]]", "Herinner me eraan Jos te bellen", now, TZ);
        check(a != null && "datum".equals(a.need), "voorbeeldtekst als moment: zelf kiezen");
        // Voorbij of te ver weg
        a = AiActions.parse("[[herinnering: 2025-01-01 09:00 | Oud]]", "herinner me hieraan", now, TZ);
        check(a != null && a.at == 0 && "datum".equals(a.need), "voorbij: zelf kiezen");
        a = AiActions.parse("[[herinnering: 2031-01-01 09:00 | Ver]]", "herinner me hieraan", now, TZ);
        check(a != null && a.at == 0 && "datum".equals(a.need), "meer dan twee jaar vooruit: zelf kiezen");
        a = AiActions.parse("[[herinnering: 2026-10-24 09:00 | Vanochtend]]", "herinner me vandaag om 9 uur", now, TZ);
        check(a != null && a.at == 0 && "datum".equals(a.need), "vandaag 9:00 terwijl het al 14:05 is: zelf kiezen");
        // Alleen een tijd: vandaag als dat nog kan, anders morgen
        a = AiActions.parse("", "Herinner me om 16:00 aan de was", now, TZ);
        check(a != null && "2026-10-24 16:00".equals(fmt(a.at)) && "De was".equals(a.title) && "vraag".equals(a.src), "zonder regel: uit de vraag, vandaag 16:00");
        a = AiActions.parse("", "Herinner me om 10 uur aan de was", now, TZ);
        check(a != null && "2026-10-25 10:00".equals(fmt(a.at)), "10 uur is al voorbij: morgen");
        a = AiActions.parse("", "herinner me over 2 uur aan de oven", now, TZ);
        check(a != null && a.at == now + 2 * 3_600_000L && "De oven".equals(a.title), "over 2 uur");
        a = AiActions.parse("", "Kun je me eraan herinneren dat ik zaterdag om 10 uur naar de markt ga?", now, TZ);
        check(a != null && "2026-10-31 10:00".equals(fmt(a.at)) && a.title.startsWith("Ik") && a.title.contains("markt"), "kun je me eraan herinneren dat …: " + (a == null ? "null" : a.title));
        // Notities
        a = AiActions.parse("Hier is je notitie.\n[[notitie: Boodschappen | melk, brood en kaas]]", "Maak een notitie van de boodschappen: melk, brood en kaas", now, TZ);
        check(a != null && "notitie".equals(a.type) && "Boodschappen".equals(a.title) && "melk, brood en kaas".equals(a.text) && a.at == 0, "notitie met titel en tekst");
        a = AiActions.parse("", "Noteer: de monteur komt dinsdag", now, TZ);
        check(a != null && "notitie".equals(a.type) && "De monteur komt dinsdag".equals(a.title), "noteer zonder regel: uit de vraag");
        // Agenda
        a = AiActions.parse("[[agenda: 2026-10-30 10:00 | Tandarts]]", "Zet de tandarts vrijdag om 10 uur in mijn agenda", now, TZ);
        check(a != null && "agenda".equals(a.type) && "Tandarts".equals(a.title) && "2026-10-30 10:00".equals(fmt(a.at)) && !a.allDay, "agenda met tijd");
        a = AiActions.parse("[[agenda: 2026-10-30 | Verjaardag Daan]]", "Zet de verjaardag van Daan vrijdag in mijn agenda", now, TZ);
        check(a != null && a.allDay && a.day == t(2026, 10, 30, 0, 0) && a.need.isEmpty(), "agenda zonder tijd: hele dag");
        a = AiActions.parse("", "Zet de tandarts vrijdag om 10 uur in mijn agenda", now, TZ);
        check(a != null && "agenda".equals(a.type) && "De tandarts".equals(a.title) && "2026-10-30 10:00".equals(fmt(a.at)), "agenda uit de vraag: " + (a == null ? "null" : a.title));
        // Opdracht geven zonder taalmodel: meer manieren om een afspraak te maken
        String[][] ag = {
                {"Maak een afspraak in mijn agenda op 3 december om 14:00 met omschrijving tandarts", "Tandarts", "2026-12-03 14:00"},
                {"maak afspraak in mijn agenda voor 3 december 14:00 met omschrijving controle bij de tandarts", "Controle bij de tandarts", "2026-12-03 14:00"},
                {"Maak een afspraak morgen om 10 uur met Jos", "Afspraak met Jos", "2026-10-25 10:00"},
                {"Plan een nieuwe afspraak: vrijdag 9:30 overleg Sabaas", "Overleg Sabaas", "2026-10-30 09:30"},
                {"Kun je een afspraak maken voor dinsdag om half 3 bij de kapper?", "Afspraak bij de kapper", "2026-10-27 14:30"},
                {"Zet in mijn agenda: 2-11 om 10 uur APK auto", "APK auto", "2026-11-02 10:00"},
                {"Zet de huisarts maandag om 8:15 op mijn agenda", "De huisarts", "2026-10-26 08:15"},
                {"Afspraak morgen 10 uur kapper", "Kapper", "2026-10-25 10:00"},
                {"Agenda: volgende week dinsdag 11:00 lunch met Hans", "Lunch met Hans", "2026-10-27 11:00"},
                {"Plan vrijdag om 14 uur de jaarafsluiting in", "De jaarafsluiting", "2026-10-30 14:00"},
                {"Maak een afspraak op 3 december om 14:00 met als titel Gesprek Jos", "Gesprek Jos", "2026-12-03 14:00"},
        };
        for (String[] x : ag) {
            a = AiActions.fromQuestion(x[0], now, TZ);
            check(a != null && "agenda".equals(a.type) && x[1].equals(a.title) && x[2].equals(fmt(a.at)) && a.need.isEmpty(),
                    "afspraak: " + x[0] + " → " + (a == null ? "null" : a.title + " @ " + (a.at > 0 ? fmt(a.at) : "geen tijd") + " need=" + a.need));
        }
        a = AiActions.fromQuestion("Maak een afspraak met de notaris", now, TZ);
        check(a != null && "agenda".equals(a.type) && "Afspraak met de notaris".equals(a.title) && "datum".equals(a.need), "afspraak zonder moment: zelf kiezen");
        a = AiActions.fromQuestion("Maak een afspraak", now, TZ);
        check(a != null && "Afspraak".equals(a.title) && "datum".equals(a.need), "alleen 'maak een afspraak': titel Afspraak, moment kiezen");
        a = AiActions.fromQuestion("Maak een afspraak op 30 oktober voor de verjaardag van Daan", now, TZ);
        check(a != null && a.allDay && a.day == t(2026, 10, 30, 0, 0) && "De verjaardag van Daan".equals(a.title), "afspraak met alleen een datum: hele dag (" + (a == null ? "null" : a.title) + ")");
        check(AiActions.fromQuestion("Afspraak morgen?", now, TZ) == null, "vraag 'afspraak morgen?' is geen opdracht");
        check(AiActions.fromQuestion("Afspraak met de tandarts verzetten", now, TZ) == null, "'afspraak …' zonder moment is geen opdracht");
        check(AiActions.fromQuestion("Afspraakbevestiging morgen 10 uur", now, TZ) == null, "afspraakbevestiging is geen afspraak");
        check(AiActions.fromQuestion("Agenda morgen", now, TZ) == null, "'agenda morgen' is een vraag, geen afspraak");
        check(AiActions.fromQuestion("Hoe maak ik een afspraak in de agenda?", now, TZ) == null, "hoe-vraag is geen opdracht");
        check(AiActions.fromQuestion("Wat staat er morgen in mijn agenda?", now, TZ) == null, "wat-vraag is geen opdracht");
        check(AiActions.fromQuestion("Plan het in", now, TZ) == null, "'plan het in' zonder moment: geen opdracht");
        check(AiActions.wanted("Maak een afspraak met de notaris"), "afspraak = actie voor het taalmodel");
        // Geen opdracht: vragen, mededelingen en wijzigingen bij de losse vorm (review)
        for (String q : new String[]{"Afspraak morgen bij de tandarts, moet ik nuchter zijn", "Agenda: wat staat er morgen", "afspraak afzeggen morgen",
                "afspraak verzetten naar morgen", "afspraak vrijdag is nog niet bevestigd"})
            check(AiActions.fromQuestion(q, now, TZ, true) == null, "geen afspraak: " + q);
        // Vooraf (vóór het taalmodel): alleen duidelijke herinneringen en notities
        for (String q : new String[]{"Herinner je je wat ik gisteren zei?", "Remind me what the capital of France is", "Maak een notitie van dit gesprek",
                "Schrijf op wat je net zei", "Herinner me eraan Jos te bellen"})
            check(AiActions.fromQuestion(q, now, TZ, true) == null, "vooraf niet, dat doet het taalmodel: " + q);
        check(AiActions.fromQuestion("Maak een notitie van dit gesprek", now, TZ) != null, "als vangnet na het model blijft het wel werken");
        a = AiActions.fromQuestion("Zet een herinnering morgen om 8 uur voor de vuilnis", now, TZ, true);
        check(a != null && "herinnering".equals(a.type) && "2026-10-25 08:00".equals(fmt(a.at)), "vooraf: zet een herinnering met moment");
        a = AiActions.fromQuestion("Herinner me morgen om 9 uur aan de vuilnis", now, TZ, true);
        check(a != null && "De vuilnis".equals(a.title), "vooraf: herinner me met moment");
        a = AiActions.fromQuestion("Noteer: melk en brood", now, TZ, true);
        check(a != null && "notitie".equals(a.type), "vooraf: noteer");
        // Titels netjes
        check("De afspraak".equals(AiActions.fromQuestion("Zet de afspraak van morgen in mijn agenda", now, TZ, true).title), "titel zonder losse 'van' aan het eind");
        check("De huisarts, wat lastig".equals(AiActions.fromQuestion("Zet de huisarts vandaag, wat lastig, in mijn agenda", now, TZ, true).title), "geen spatie voor een komma");
        check("Afspraak".equals(AiActions.fromQuestion("Maak een afspraak morgen met omschrijving", now, TZ, true).title), "'met omschrijving' zonder tekst: Afspraak");
        // Een vraag over je agenda krijgt de agendafeiten, geen actie
        check(!LocalAi.actAllowed(false, false, null, null, "Hoe laat is mijn afspraak bij de tandarts morgen?") && LocalAi.actAllowed(false, false, null, null, "Maak een afspraak met de notaris"), "vraag over de agenda: geen actie; afspraak maken: wel");
        // Herinnering en notitie werken ook zonder model
        a = AiActions.fromQuestion("Herinner me morgen om 9 uur aan de vuilnis", now, TZ);
        check(a != null && "herinnering".equals(a.type) && "2026-10-25 09:00".equals(fmt(a.at)), "herinnering uit de vraag");
        a = AiActions.fromQuestion("Noteer: melk en brood", now, TZ);
        check(a != null && "notitie".equals(a.type), "notitie uit de vraag");
        // Rommelige regels van kleine modellen
        a = AiActions.parse("Oké!\n`[[Herinnering: 2026-10-25 09:00 Jos bellen]]`", "herinner me morgen om 9 uur aan Jos", now, TZ);
        check(a != null && "Jos bellen".equals(a.title) && "2026-10-25 09:00".equals(fmt(a.at)), "regel zonder | en met backticks");
        check(AiActions.strip("Oké!\n`[[Herinnering: 2026-10-25 09:00 Jos bellen]]`").equals("Oké!"), "ook die regel weg");
        a = AiActions.parse("[[herinnering: 2026-10-25 09:00 | Jos bellen]]\nTot morgen!", "herinner me morgen om 9 uur aan Jos", now, TZ);
        check(a != null && AiActions.strip("[[herinnering: 2026-10-25 09:00 | Jos bellen]]\nTot morgen!").equals("Tot morgen!"), "regel niet aan het eind");
        check(AiActions.parse("Gewoon een antwoord zonder regel.", "Wat is 2+2?", now, TZ) == null, "geen regel, geen opdracht: niets");
        check(AiActions.strip("Zie [1] en [2].").equals("Zie [1] en [2]."), "verwijzingen [1] blijven staan");
        check(AiActions.strip("Zie [notitie: x].").equals("Zie [notitie: x]."), "één blokhaak is geen actieregel");

        // Wanneer acties en leren mogen (LocalAi)
        check(LocalAi.actAllowed(false, false, null, null, "Herinner me morgen aan Jos"), "actie: gevraagd");
        check(!LocalAi.actAllowed(true, false, null, null, "Herinner me morgen aan Jos") && !LocalAi.actAllowed(false, true, null, null, "Herinner me morgen aan Jos"), "geen actie met noAct of in een gesprek met een bijlage (samenvatting)");
        check(!LocalAi.actAllowed(false, false, "x", null, "Herinner me aan x") && !LocalAi.actAllowed(false, false, null, null, "Wat is 2+2?"), "geen actie bij onthoud of een gewone vraag");
        String me = "Ik woon sinds kort in Rotterdam, wat is er leuk?";
        check(LocalAi.learnAllowed(true, false, false, false, null, null, "vragen", me), "leren: iets over jezelf");
        check(!LocalAi.learnAllowed(true, false, true, false, null, null, "vragen", me) && !LocalAi.learnAllowed(true, true, false, false, null, null, "vragen", me), "niet leren met berichten van anderen (bijlage of noLearn)");
        check(!LocalAi.learnAllowed(true, false, false, true, null, null, "vragen", me) && !LocalAi.learnAllowed(true, false, false, false, null, null, "uit", me) && !LocalAi.learnAllowed(false, false, false, false, null, null, "vragen", me), "niet leren bij een actie, leren uit of geheugen uit");
        // De bijlage passend maken: opdracht blijft, de nieuwste regels blijven
        StringBuilder att = new StringBuilder("Vat dit sms-gesprek samen.\n\nHet gesprek, van oud naar nieuw:\n");
        for (int i = 0; i < 500; i++) att.append("12:00 Jos: bericht ").append(i).append('\n');
        String fit = LocalAi.fitAttachment(att.toString().trim(), 3000);
        check(fit.length() <= 3000 && fit.startsWith("Vat dit sms-gesprek samen.\n\nHet gesprek, van oud naar nieuw:\n(het begin") && fit.endsWith("bericht 499") && !fit.contains("bericht 0\n") && fit.contains("\n12:00 Jos: bericht"), "bijlage ingekort: opdracht en de nieuwste berichten, op een regelgrens");
        check(LocalAi.fitAttachment("kort", 3000).equals("kort"), "past al: ongewijzigd");
        check(LocalAi.attBudget(4096, 700, 1500, 3) > 5000 && LocalAi.attBudget(3072, 700, 1500, 3) < LocalAi.attBudget(4096, 700, 1500, 3) && LocalAi.attBudget(1024, 700, 9000, 9) == 600, "ruimte voor de bijlage hangt af van model, antwoord en de rest");

        // Voorlezen: opmaak weg
        String sp = AiSpeech.plain("## Kop\n**Vet** en *schuin* met `code` [1].\n- Eén\n- Twee\n1. Drie");
        check(sp.equals("Kop.\nVet en schuin met code.\nEén.\nTwee.\nDrie."), "voorlezen zonder opmaak: " + sp.replace("\n", "⏎"));
        java.util.List<int[]> parts = ReadAloud.segments(new String(new char[9000]).replace('\0', 'a').replaceAll("(a{99})a", "$1. "), 0, 220);
        boolean small = true; for (int[] s : parts) if (s[1] - s[0] > 220) small = false;
        check(parts.size() >= 3 && small, "lange tekst in stukken voor de spraakmotor");

        System.out.println(fails == 0 ? "Alles goed" : fails + " fout(en)");
        if (fails > 0) System.exit(1);
    }
}
