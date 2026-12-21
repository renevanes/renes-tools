# Privacybeleid — Rene's Tools voor Google Play

Bijgewerkt: 21 december 2026. Dit beleid geldt voor `nl.rene.tools.play` (basisversie) van Rene van Es, Rotterdam. De volledige GitHub-versie heeft een [eigen privacybeleid](privacybeleid.md).

## Gegevens op je telefoon

Notities, lijstjes, gekozen radiozenders, podcastabonnementen, afspeelvoortgang en herinneringen staan in de privéopslag van de app. PDF's en foto's open je via de Android-bestandskiezer, door een document te delen of met Openen met → Tools; ze worden alleen op de telefoon getoond. De app vraagt geen toegang tot al je bestanden, contacten, sms, oproepen, microfoon of locatie. De Play-basis bevat geen telefoonopname, lokale AI, VPN, advertenties of advertentie- en analyse-SDK's. Er is geen account bij Rene's Tools nodig.

## Internet en andere diensten

Voor radio gebruikt de app Radio Browser en de stream en informatie van de gekozen zender. Voor podcasts gebruikt zij Apple Podcasts voor zoeken en de gekozen uitgevers voor feeds, afbeeldingen, hoofdstukken (om reclame over te slaan), afleveringen en downloads (van de podcasts die je volgt standaard vanzelf, de afgelopen twee weken, alleen via wifi tenzij je dat uitzet). Die diensten ontvangen je zoekopdracht of het gevraagde adres en je IP-adres, zoals bij een normale internetverbinding. Hun eigen privacybeleid geldt ook. Sommige zenders en uitgevers gebruiken nog onversleutelde HTTP-adressen; gebruik alleen bronnen die je vertrouwt. De app bouwt geen advertentieprofiel op.

Als je een externe link opent, geldt het privacybeleid van die website. Als je zelf cast naar een apparaat op je netwerk, stuurt de app de gekozen media-informatie naar dat apparaat. Er gaat geen gebruiksrapport naar de ontwikkelaar in de Play-basis. Technische foutmeldingen blijven lokaal; stuur alleen zelf informatie door die je wilt delen.

## Rechten en meldingen

Meldingen zijn optioneel voor de speler, herinneringen en, als je dat aanzet, nieuwe afleveringen van podcasts die je volgt. Je geeft afzonderlijk toestemming voor precieze wekkers en eventueel een zwevende speler boven andere apps. De speler kan doorgaan als je de app sluit; de Android-mediabediening laat zien wat speelt en laat je stoppen. De zwevende speler leest geen scherminhoud. Er is geen toegankelijkheidsdienst of apparaatbeheer in de Play-basis.

## Back-ups en delen

Met Backup maken bij Notities kies je via Android een map en maak je zelf een kopie. Gebruik je een cloudmap of deel je een document met een andere app, dan ontvangt die bestemming de door jou gekozen gegevens. Bescherm die kopieën zelf.

Android kan, afhankelijk van je systeeminstellingen, notities, radio-instellingen en wekkers, podcastabonnementen en voortgang en notitieherinneringen meenemen in een systeemback-up of toesteloverdracht. Cloudback-up vanaf Android 12 is alleen toegestaan als Android de vereiste versleuteling ondersteunt. Gedownloade podcastaudio, PDF's, sleutels, foutlogboeken en thuis- of werklocaties vallen buiten deze back-up. Google en de toestelfabrikant beheren de systeemfunctie; je kunt deze bij Android uitschakelen.

## Bewaren en verwijderen

Verwijder notities, downloads of abonnementen in de app, of wis de appgegevens via Android om de privéopslag te wissen. Verwijderen van de app wist de privéopslag; zelf geëxporteerde bestanden en systeemback-ups verwijder je afzonderlijk bij de gekozen bestemming. Rene's Tools beheert geen serveraccount of centrale kopie van je notities.

## Contact en wijzigingen

Vragen of een verzoek: [ondersteuning op GitHub](https://github.com/renevanes/renes-tools/issues). Plaats geen persoonlijke gegevens in een openbaar issue. Wijzigingen in dit beleid worden op deze pagina gepubliceerd. De broncode is openbaar onder GPL-3.0-or-later.

## ID-kopie afschermen

Bij PDF kun je zelf gekozen ID-foto's of PDF's lokaal afschermen en van een watermerk voorzien. De app stelt op het toestel zelf voor welke velden je afschermt (strook, burgerservicenummer, documentnummer, pasfoto), met de tekstherkenning en gezichtsherkenning van de telefoon; alleen de plekken worden gebruikt, de gelezen tekst wordt niet bewaard en niets gaat naar een server. Het blijft een voorstel: je bevestigt elke pagina zelf. Tijdelijke bronnen staan in privé-cache, buiten back-ups, en worden bij export of verlaten verwijderd. Bij een verwijderfout wordt de fout gemeld en opnieuw geprobeerd; na een onderbroken proces volgt opruimen bij de volgende start. Afgeschermde kopieën bevatten uitsluitend opnieuw getekende afbeeldingen en worden alleen op jouw verzoek opgeslagen of gedeeld. Zichtbaar gelaten gegevens blijven leesbaar. Zie de [gebruiksaanwijzing](id-kopie.md). ID-kopie afschermen en Stamgegevens laten standaard geen schermafbeelding toe. Vanaf Android 13 kun je dat per onderdeel toestaan (Instellingen → Schermafbeeldingen); een schermafbeelding komt dan in je galerij en eventueel in een backup van je foto's.

## Centrale stamgegevens

Optioneel bewaar je personen, organisaties, adressen, reizen, relaties, een eigen profiel en identiteitsdocumentgegevens met voor- en achterkant lokaal in een versleutelde kluis met toestelontgrendeling. Kaartfoto’s worden op het toestel verkleind en zonder fotometadata opgeslagen; het origineel bij de gekozen bron blijft bestaan. Een lokaal versleuteld activiteitenlog bevat tijdstip, onderdeel, weergavenaam en veldnamen, zonder veldwaarden. Alleen expliciet geselecteerde gegevens gaan naar een ander onderdeel; identiteitsvelden vereisen extra bevestiging. Bewerk je een kaartfoto, dan bewaart de kluis de vorige versie versleuteld (hooguit vijf per kant), zodat je kunt terugzetten. Deze gegevens, sleutels en activiteiten zijn uitgesloten van back-ups, zoekindex en statistieken. Met delen aan (Stamgegevens → Wat weet de assistent?) gebruikt de app een beperkte, apart versleutelde momentopname op het toestel, ook buiten het slot van de kluis, bijvoorbeeld je naam op het startscherm: namen en relaties van jou en de personen die je per persoon aanzet, een korte toelichting en, per vinkje, de status van relaties, geboortedatum en leeftijd, soort en geldigheid van documenten en woonplaats. BSN, documentnummers, foto’s, adressen en telefoonnummers gaan nooit mee. Deze context staat buiten back-ups; je ziet de inhoud en kunt elk onderdeel of delen helemaal uitzetten. De Play-versie heeft geen toegang tot Contacten; Bellen en Bericht openen alleen de telefoon- of berichten-app met het nummer uit Stamgegevens. Bestaande gesprekken en zelf opgeslagen herinneringen blijven bestaan; profielcontext wordt niet automatisch tot een AI-herinnering verwerkt. Ze zijn bij sleutel- of toestelverlies niet herstelbaar. Tijdelijke exportwerkbestanden worden opgeruimd; zelf gemaakte of gedeelde documenten beheer je afzonderlijk. Je kunt centrale gegevens en activiteiten wissen na een nieuwe toestelbevestiging. Zie [Stamgegevens](stamgegevens.md) voor bewaargedrag en beveiligingsgrenzen.

## Lokaal voorlezen

Boeken, notities en antwoorden van de assistent kunnen op het toestel worden voorgelezen met een lokaal stemmodel. Tekst en geproduceerde spraak blijven in het geheugen en worden niet naar een server gestuurd of als audiobestand bewaard. Alleen na je keuze downloadt Tools een stem via GitHub; de download bevat geen persoonlijke gegevens. Stemmodellen gaan niet mee in backups, de gekozen stem en snelheid wel. Boeken kunnen met het scherm uit verdergaan als je die instelling aanzet, met pauze- en stopbediening in de mediamelding. De melding bevat geen boektitel of boektekst.
