package nl.rene.tools;

import nl.rene.kern.Taal;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Brugfuncties voor de ene speler (radio en podcasts samen): wat er speelt, volgende/vorige, de kleur van de hoes
 * en Hierna.
 */
public class PlayerBridge extends BrugDeel {

    PlayerBridge(MainActivity act) { super(act); }

    /** "radio", "podcast" of "" (wat het laatst speelde). */
    @JavascriptInterface public String playerSrc() { return Player.src(ctx); }

    /** Slaaptimer: hoe lang het geluid aan het eind langzaam zachter wordt, in seconden (0 = uit). Geldt voor podcast en
     *  radio, ook voor een timer die al loopt. */
    @JavascriptInterface public int sleepFade() { return (int) (SleepFade.gekozen(ctx) / 1000); }
    /** Welke keuzes deze app kent en wat de standaard is (seconden): {"keuzes":[…],"standaard":n}. De interface werkt
     *  zichzelf eerder bij dan de app; zo toont hij alleen wat de geïnstalleerde app ook echt kan. */
    @JavascriptInterface public String sleepFadeKeuzes() { return SleepFade.keuzesJson(); }
    /** Alleen een van de vaste keuzes (0, 15, 20, 30, 60, 120, 180 s); geeft false bij iets anders. */
    @JavascriptInterface public boolean sleepFadeSet(int sec) { return SleepFade.kies(ctx, sec); }

    /** Doorspelen bij bellen en naast andere apps (DoorBellen), voor podcasts en radio samen; altijd in te stellen, ook als er
     *  niets speelt: {over, gesprek, start, meld, apps, gelijk, pctOver, pctGesprek, procent:[…]}. */
    @JavascriptInterface public String bellenStaat() { return DoorBellen.staat(ctx); }
    /** Een of meer van die keuzes veranderen; geldt meteen, ook midden in een oproep. Geeft de nieuwe stand. */
    @JavascriptInterface public String bellenZet(String json) {
        try { DoorBellen.zet(ctx, new JSONObject(json)); } catch (Throwable ignored) { }
        return DoorBellen.staat(ctx);
    }
    /** "Nu toch afspelen" terwijl er gebeld wordt, alleen deze keer: src = radio of podcast. */
    @JavascriptInterface public void bellenToch(String src) {
        if (Player.RADIO.equals(src)) RadioService.send(ctx, RadioService.RESUME, RadioService.TOCH);
        else PodcastService.send(ctx, PodcastService.RESUME, PodcastService.TOCH);
    }

    /** Fijner volume met de volumeknoppen (podcasts, radio, voorlezen): {"aan":bool,"fijn":n,"keuzes":[1.25,…,4],"stappen":15,"groot":1,"stapPct":0,"snelPct":7,"snelNa":2,"spelerPct":0,"maxPct":100}. */
    @JavascriptInterface public String fijnVolume() {
        try {
            org.json.JSONArray k = new org.json.JSONArray();
            for (double x : FijnVolume.KEUZES) k.put(x);
            int m = 15;
            try { m = ((android.media.AudioManager) ctx.getSystemService(android.content.Context.AUDIO_SERVICE)).getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC); } catch (Throwable ignored) { }
            return new JSONObject().put("aan", FijnVolume.aan(ctx)).put("fijn", FijnVolume.fijn(ctx)).put("keuzes", k).put("stappen", m).put("groot", FijnVolume.groteStap(m))
                    .put("perDruk", FijnVolume.perDruk(ctx)).put("drukken", new org.json.JSONArray(java.util.Arrays.asList(FijnVolume.DRUKKEN)))
                    .put("stapPct", FijnVolume.stapPct(ctx)).put("snelPct", FijnVolume.snelPct(ctx)).put("snelNa", FijnVolume.snelNa(ctx))
                    .put("spelerPct", FijnVolume.spelerPct(ctx)).put("maxPct", FijnVolume.maxPct(ctx)).toString();
        } catch (Exception e) { return "{}"; }
    }
    /** Aan of uit en hoe fijn (alleen een van de keuzes; anders de standaard). Geldt meteen, ook voor wat nu speelt. */
    @JavascriptInterface public void fijnVolumeSet(boolean aan, double fijn) { FijnVolume.zet(ctx, aan, fijn); }
    /** Hoe groot één druk op de volumeknop is: klein, gemiddeld of groot (FijnVolume.DRUKKEN). */
    @JavascriptInterface public void fijnVolumeDruk(String w) { try { FijnVolume.perDrukZet(ctx, w); } catch (Throwable ignored) { } }
    /** Eigen volume-opties: {stapPct, snelPct, snelNa, spelerPct, maxPct}. Geldt meteen. */
    @JavascriptInterface public void fijnVolumeOpties(String json) {
        try { FijnVolume.zetOpties(ctx, new JSONObject(json)); } catch (Throwable ignored) { }
    }

    /** Volume van de telefoon voor de schuif in de speler: {"n":niveau,"max":hoogste,"fijn":bool,"maxPct":100}. */
    @JavascriptInterface public String telefoonVolume() {
        try { int[] v = FijnVolume.schuif(ctx); return new JSONObject().put("n", v[0]).put("max", v[1]).put("fijn", v[2] == 1).put("maxPct", FijnVolume.maxPct(ctx)).toString(); }
        catch (Exception e) { return "{}"; }
    }
    /** Eén ingestelde stap zachter (-1) of harder (+1) vanuit de spelerknoppen; werkt meteen en stuurt de nieuwe stand terug. */
    @JavascriptInterface public void telefoonVolumeStap(int dir) {
        a.h.post(() -> {
            try {
                int[] v = FijnVolume.knopStap(ctx, dir);
                PodcastZacht.zelfGezet(ctx);
                if (v[1] > 0) a.js("onFijnVolume", v[0] + "," + v[1] + ",1");
            } catch (Throwable ignored) { }
        });
    }
    /** Grote speler open of dicht: zo werken volumeknoppen en directe terugkoppeling ook gepauzeerd of klaargezet. */
    @JavascriptInterface public void spelerOpenZet(boolean open) { a.spelerOpen = open; }
    /** Schuif verschoven: alleen het mediavolume. n op de schaal 0..max die de schuif toonde (Java rekent om als die
     *  intussen anders is); klaar = losgelaten. Tijdens schuiven telt alleen de laatste stand (één taak tegelijk). */
    @JavascriptInterface public void telefoonVolumeZet(int n, int max, boolean klaar) {
        synchronized (VOL) { volN = n; volMax = max; volKlaar |= klaar; if (volBezig) return; volBezig = true; }
        a.h.post(() -> {
            int vn, vm; boolean vk;
            synchronized (VOL) { vn = volN; vm = volMax; vk = volKlaar; volKlaar = false; volBezig = false; }
            try { FijnVolume.schuifNaar(ctx, vn, vm, vk); PodcastZacht.zelfGezet(ctx); } catch (Throwable ignored) { }
        });
    }
    private static final Object VOL = new Object();
    private static int volN, volMax; private static boolean volKlaar, volBezig;

    /** "1": deze app geeft hoesjes uit zijn eigen cache aan de interface (https://app.renes-tools.local/art?u=…). */
    @JavascriptInterface public String artLokaal() { return "1"; }

    /** Kleur van een hoes, en de hoes zelf in de cache (voor /art); antwoord altijd via onPlayerArt({url, color})
     *  (color "" = geen plaatje of het lukte niet). */
    @JavascriptInterface public void playerArt(final String url) {
        if (!Art.usable(url)) return;
        new Thread(() -> {
            int c = -1;
            try {
                if (Art.file(ctx, url) == null) Art.load(ctx, url); // de kleur kan al bekend zijn terwijl het bestand ontbreekt
                c = Art.color(ctx, url);
            } catch (Throwable ignored) { }
            try { a.js("onPlayerArt", new JSONObject().put("url", url).put("color", c < 0 ? "" : ArtColor.hex(c)).toString()); } catch (Throwable ignored) { }
        }, "player-art").start();
    }

    /** Volgende zender of aflevering (src = wat de speler toont: "radio" of "podcast"). Geeft "" of een melding. */
    @JavascriptInterface public String playerNext(String src) { return Player.step(ctx, src, 1); }

    /** Vorige: bij een podcast wat hiervoor speelde (PodcastTerug). Geeft "" of een melding. */
    @JavascriptInterface public String playerPrev(String src) { return Player.step(ctx, src, -1); }

    // ---------- Hierna ----------

    @JavascriptInterface public String podQueue() { return Podcasts.queue(ctx).toString(); }

    /** {ep, pod}; next = als volgende. Geeft "" of een melding. */
    @JavascriptInterface public String podQueueAdd(String json, boolean next) {
        try {
            JSONObject o = new JSONObject(json), e = o.getJSONObject("ep");
            if (!Podcasts.validKey(e.optString("key"))) e.put("key", Podcasts.epKey(e.optString("url")));
            JSONObject cur = PodcastService.ep == null ? null : new JSONObject(PodcastService.ep);
            if (cur != null && cur.optString("key").equals(e.optString("key")) && !"ended".equals(PodcastService.status)) return "Deze aflevering speelt al";
            Podcasts.queueAdd(ctx, e, o.optJSONObject("pod"), next);
            return "";
        } catch (Exception e) { return e.getMessage() == null ? "Toevoegen lukt niet" : e.getMessage(); }
    }

    @JavascriptInterface public void podQueueRemove(String key) { Podcasts.queueRemove(ctx, key); }

    /** Verplaatsen op sleutel (een index kan intussen verschoven zijn). */
    @JavascriptInterface public void podQueueMove(String key, int to) { Podcasts.queueMoveKey(ctx, key, to); }

    @JavascriptInterface public void podQueueClear() { Podcasts.queueClear(ctx); }

    /** Een aflevering uit Hierna nu afspelen (op sleutel). */
    @JavascriptInterface public String podQueuePlay(String key) {
        JSONArray q = Podcasts.queue(ctx);
        for (int i = 0; i < q.length(); i++) {
            JSONObject r = q.optJSONObject(i), e = r == null ? null : r.optJSONObject("ep");
            if (e != null && e.optString("key").equals(key)) return PodcastBridge.speel(ctx, r.toString()); // haalt hem ook uit Hierna
        }
        return "Staat niet meer in Hierna";
    }

    // ---------- waar het speelt: telefoon, Bluetooth (via Android) of Chromecast ----------

    /** Afspelen/pauze van wat er nu in de speler staat (ook op een Chromecast). */
    @JavascriptInterface public void playerPlayPause() {
        // Pas op zijn beurt kijken of er gecast wordt: net "terug naar deze telefoon" gekozen = dan speelt de telefoon al
        Cast.opdracht(() -> { if (Cast.active()) Cast.playPause(); else Player.playPause(ctx); });
    }

    /** Chromecasts zoeken (ca. 4 s); antwoord via onCastDevices({devices:[{id,name,model}]}). */
    @JavascriptInterface public void castScan() {
        Cast.discover(ctx, 4000, () -> {
            try { a.js("onCastDevices", new JSONObject().put("devices", Cast.devicesJson()).toString()); } catch (Exception ignored) { }
        });
    }

    /** Wat er nu op de telefoon in de speler staat, naar dit apparaat. Geeft "" of een melding. */
    @JavascriptInterface public String castStart(String id) {
        try {
            Player.Now n = Player.now(ctx);
            if (n == null) return "Kies eerst een zender of aflevering";
            Cast.Item it;
            if (Player.RADIO.equals(n.src)) it = Cast.fromStation(n.station);
            else {
                it = Cast.fromEpisode(ctx, n.ep, n.pod, false);
                boolean atEnd = "ended".equals(n.status) || (n.dur > 0 && n.pos > n.dur - 5000);
                if (n.pos > 0 && !atEnd) it.startMs = n.pos; // de plek van nu (net nog op de telefoon)
                if (atEnd) it.startMs = 0;
            }
            return Cast.start(ctx, id, it);
        } catch (Exception e) { return "Casten lukt niet"; }
    }

    /** Stoppen met casten; local = op de telefoon verder (waar het was). */
    @JavascriptInterface public void castStop(boolean local) {
        final Player.Now n = Cast.now();
        Cast.opdracht(() -> {
            Cast.stop();
            if (!local || n == null) return;
            try {
                if (Player.RADIO.equals(n.src) && n.station != null) RadioService.send(ctx, RadioService.PLAY, n.station.toString());
                else if (n.ep != null) {
                    // Precies waar de Chromecast was (net bewaard bij het stoppen)
                    if (n.pos > 0 && n.dur > 0 && n.pos < n.dur - 5000) Podcasts.saveProgress(ctx, n.ep.optString("key"), n.pos, n.dur, false);
                    PodcastService.send(ctx, PodcastService.PLAY, new JSONObject().put("ep", n.ep).put("pod", n.pod).toString());
                }
            } catch (Exception ignored) { }
        });
    }

    /** {active, device, status, error, …} van de Chromecast-sessie (ook na een verbroken verbinding, tot castForget). */
    @JavascriptInterface public String castState() {
        try {
            Cast.Session s = Cast.cur;
            if (s == null) return "{\"active\":false}";
            Player.Now n = Cast.now();
            JSONObject o = new JSONObject().put("active", !s.closed).put("id", s.id).put("device", s.dev.name).put("status", n.status).put("playing", n.playing)
                    .put("src", n.src).put("title", n.title).put("sub", n.sub).put("art", n.art).put("key", n.key)
                    .put("pos", n.pos).put("dur", n.dur).put("sleepAt", n.sleepAt).put("sleepEnd", n.sleepEnd).put("volume", n.volume).put("rate", n.rate);
            if (s.error != null) o.put("error", s.error);
            if (n.ep != null) o.put("ep", n.ep);
            if (n.pod != null) o.put("pod", n.pod);
            if (n.station != null) o.put("station", n.station);
            return o.toString();
        } catch (Exception e) { return "{\"active\":false}"; }
    }

    @JavascriptInterface public void castForget() { Cast.forget(); }

    @JavascriptInterface public void castVolume(double level) { Cast.opdracht(() -> Cast.setVolume(level)); }

    /** De keuze van Android (Bluetooth, koptelefoon, speaker). Geeft "" of een melding. */
    @JavascriptInterface public String outputSwitcher() {
        a.h.post(() -> {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 34 && android.media.MediaRouter2.getInstance(ctx).showSystemOutputSwitcher()) return;
            } catch (Throwable ignored) { }
            try { // oudere Android-versies: het mediavenster van het systeem
                ctx.sendBroadcast(new android.content.Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                        .setPackage("com.android.systemui").putExtra("package_name", ctx.getPackageName()));
                return;
            } catch (Throwable ignored) { }
            try { a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Exception ignored) { }
        });
        return "";
    }

    // ---------- zwevende speler ----------

    /** {on, allowed}: aan gezet, en mag hij van Android boven andere apps staan. */
    @JavascriptInterface public String floatState() {
        try { return new JSONObject().put("on", FloatPlayer.enabled(ctx)).put("allowed", FloatPlayer.allowed(ctx)).toString(); }
        catch (Exception e) { return "{}"; }
    }

    /** Aan/uit. Geeft "perm" als je eerst toestemming moet geven (dan gaat het systeemscherm open). */
    @JavascriptInterface public String floatSet(boolean on) {
        FloatPlayer.setEnabled(ctx, on);
        if (on && !FloatPlayer.allowed(ctx)) {
            a.h.post(() -> { try { a.startActivity(FloatPlayer.permissionIntent(ctx)); } catch (Exception ignored) { } });
            return "perm";
        }
        return "";
    }

    /** Radio: naar een plek in de buffer (seconden achter live). */
    @JavascriptInterface public void radioShiftTo(int behindSec) { RadioService.send(ctx, RadioService.TO, String.valueOf(Math.max(0, behindSec))); }

    /* ---------- Radiogids (RadioGids): opnamebuffer en uitzendingen van Omny ---------- */

    /** De gids van een zender: {soort, naam, omny, gids (radioGidsDag kan), buffer, keuzes}. */
    @JavascriptInterface public String radioGids(String naam, String url, String id) {
        try {
            if (!PlayPolicy.allows(ctx, "radiogids")) return "{}";
            String soort = RadioGids.bronVoor(naam, url);
            android.content.SharedPreferences p = Radio.prefs(ctx);
            if (p.contains("gids")) p.edit().remove("gids").apply(); // het weekschema is weg (keuze van Rene, 19-12-2026)
            JSONArray keuzes = new JSONArray();
            for (int m : RadioGids.BUFFER_MIN) keuzes.put(m);
            return new JSONObject().put("soort", soort).put("naam", RadioGids.naamVan(soort))
                    .put("omny", !RadioGids.omnyOrg(soort).isEmpty()).put("gids", true)
                    .put("buffer", RadioGids.bufferMin(p.getInt("bufferMin", RadioGids.BUFFER_STANDAARD))).put("keuzes", keuzes).toString();
        } catch (Throwable e) { return "{}"; }
    }

    /** Hoe lang de radio terug kan (minuten): een van RadioGids.BUFFER_MIN; geldt vanaf de volgende zender. */
    @JavascriptInterface public boolean radioBufferZet(int min) {
        if (RadioGids.bufferMin(min) != min) return false;
        Radio.prefs(ctx).edit().putInt("bufferMin", min).apply();
        return true;
    }

    /**
     * Uitzendingen van Omny (alleen soorten met een Omny-organisatie, alleen api.omny.fm via https): zonder programma de
     * lijst radioprogramma's, met programma de uitzendingen. Antwoord via onRadioGidsOmny({vraag, programmas|items} of
     * {vraag, error}); een kopie blijft 20 minuten in de cache.
     */
    @JavascriptInterface public void radioGidsOmny(String soort, String programma, int vraag) {
        new Thread(App.veilig(() -> {
            String r;
            try {
                if (!PlayPolicy.allows(ctx, "radiogids")) throw new WebHaal.Fout(PlayPolicy.UNAVAILABLE);
                String org = RadioGids.omnyOrg(soort == null ? "" : soort), p = programma == null ? "" : programma.toLowerCase(java.util.Locale.ROOT);
                if (org.isEmpty() || (!p.isEmpty() && !p.matches(RadioGids.UUID))) throw new WebHaal.Fout(Taal.T("Voor deze zender zijn geen uitzendingen"));
                String url = p.isEmpty() ? RadioGids.omnyProgrammasUrl(org) : RadioGids.omnyClipsUrl(org, p, 40);
                java.io.File dir = new java.io.File(ctx.getCacheDir(), "radiogids");
                java.io.File f = new java.io.File(dir, (p.isEmpty() ? org : p) + ".json");
                JSONArray lijst = null;
                if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 20 * 60_000L)
                    try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { lijst = new JSONArray(new String(SelfTest.readAll(in), "UTF-8")); } catch (Exception ignored) { }
                if (lijst == null) {
                    WebHaal.Antwoord an = WebHaal.haal(url, System.currentTimeMillis() + 15_000);
                    JSONObject o = new JSONObject(new String(an.data, "UTF-8"));
                    lijst = p.isEmpty() ? RadioGids.omnyProgrammas(o) : RadioGids.omnyClips(o);
                    if (dir.isDirectory() || dir.mkdirs()) try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) { out.write(lijst.toString().getBytes("UTF-8")); }
                }
                JSONObject uit = new JSONObject().put("vraag", vraag).put("programma", p).put(p.isEmpty() ? "programmas" : "items", lijst);
                r = uit.toString();
            } catch (Throwable e) {
                String m = e instanceof WebHaal.Fout ? Taal.tx(ctx, e.getMessage()) : Taal.t(ctx, "Uitzendingen ophalen lukt niet");
                App.log(ctx, "RADIO", "gids: uitzendingen ophalen mislukt (" + e.getClass().getSimpleName() + ")");
                try { r = new JSONObject().put("vraag", vraag).put("error", m).toString(); } catch (Exception f) { r = "{}"; }
            }
            a.js("onRadioGidsOmny", r);
        }), "radiogids-omny").start();
    }

    /**
     * Welke dagen radioGidsDatum geeft voor deze zender: ["jjjj-mm-dd", …] voor terug 0 tot RadioGids.DAGEN_TERUG (zonder
     * internet; een dag van Oorboekje begint om 06:00, die van de NPO om 00:00). Zo noemt de interface de dag die Java ophaalt.
     */
    @JavascriptInterface public String radioGidsDagen(String naam, String url) {
        try {
            if (!PlayPolicy.allows(ctx, "radiogids")) return "[]";
            int van = RadioGids.npoSite(RadioGids.bronVoor(naam, url)).isEmpty() ? 6 : 0;
            long nu = System.currentTimeMillis();
            JSONArray a = new JSONArray();
            for (int i = 0; i <= RadioGids.DAGEN_TERUG; i++) a.put(RadioGids.iso(RadioGids.gidsDag(nu, i, van)));
            return a.toString();
        } catch (Throwable e) { return "[]"; }
    }

    /** Wat er vandaag op een zender is (zie radioGidsDatum, terug 0); voor een interface die nog geen dagen kent. */
    @JavascriptInterface public void radioGidsDag(String naam, String url, int vraag) { radioGidsDatum(naam, url, 0, vraag); }

    /**
     * Wat er op een zender is, terug dagen vóór vandaag (0 tot RadioGids.DAGEN_TERUG). NPO Radio 1: de gids van
     * nporadio1.nl (met hele uitzendingen; vandaag 10 minuten in de cache, een eerdere dag 6 uur); andere zenders:
     * Oorboekje (keuze van Rene, 19-12-2026), vandaag hooguit eens per dag per zender tenzij de gids al voorbij is, een
     * eerdere dag één keer (verandert niet meer). Antwoord via onRadioGidsDag({vraag, terug, datum, bron, items: [{van, tot,
     * naam, wie, tekst, beeld, pad}]}, {vraag, terug, geen: true} als de zender er niet in staat, of {vraag, terug, error}).
     */
    @JavascriptInterface public void radioGidsDatum(String naam, String url, int terug, int vraag) {
        new Thread(App.veilig(() -> {
            String r;
            try {
                if (!PlayPolicy.allows(ctx, "radiogids")) throw new WebHaal.Fout(PlayPolicy.UNAVAILABLE);
                if (terug < 0 || terug > RadioGids.DAGEN_TERUG) throw new WebHaal.Fout(Taal.T("Zo ver terug kan de gids niet"));
                java.io.File dir = new java.io.File(ctx.getCacheDir(), "radiogids");
                String soort = RadioGids.bronVoor(naam, url), site = RadioGids.npoSite(soort);
                long nu = System.currentTimeMillis();
                int[] dag = RadioGids.gidsDag(nu, terug, site.isEmpty() ? 6 : 0);
                String iso = RadioGids.iso(dag), stempel = iso.replace("-", "");
                JSONObject uit = new JSONObject().put("vraag", vraag).put("terug", terug).put("datum", iso);
                // Per site één tegelijk (veel favorieten tegelijk = anders veel vragen aan de site), de cache opnieuw lezen
                // binnen het slot; vraagt deze zender al, of mislukte de site net, dan meteen terug (geen wachtrij van draden)
                String sleutel = (naam == null ? "" : naam) + "|" + (url == null ? "" : url) + "|" + terug;
                if (!GIDS_WACHT.add(sleutel)) return;
                try {
                if (nu < (site.isEmpty() ? oorFoutTot : npoFoutTot)) throw new WebHaal.Fout(Taal.T("De gids ophalen lukt niet"));
                synchronized (site.isEmpty() ? OOR_SLOT : NPO_SLOT) {
                    if (!site.isEmpty()) {
                        String naamF = terug == 0 ? soort + "-dag.json" : soort + "-" + stempel + ".json";
                        JSONArray lijst = gidsCache(new java.io.File(dir, naamF), terug == 0 ? 10 * 60_000L : 6 * 3600_000L);
                        if (lijst == null) lijst = gidsBewaar(dir, naamF, RadioGids.npoGids(haalTekst(site + (terug == 0 ? "/gids" : RadioGids.npoDagPad(dag)))));
                        r = uit.put("bron", "npo").put("soort", soort).put("items", lijst).toString();
                    } else {
                        JSONArray zenders = gidsCache(new java.io.File(dir, "oor-zenders.json"), 24 * 3600_000L);
                        if (zenders == null) zenders = gidsBewaar(dir, "oor-zenders.json", RadioGids.oorZenders(haalTekst(RadioGids.OOR + "/")));
                        String slug = RadioGids.oorKies(zenders, naam);
                        if (slug.isEmpty() && !soort.isEmpty()) slug = RadioGids.oorKies(zenders, RadioGids.naamVan(soort)); // BNR = BNR Nieuwsradio
                        if (slug.isEmpty()) r = uit.put("geen", true).toString();
                        else if (terug > 0) {
                            // Een eerdere dag verandert niet meer: één keer ophalen en een week bewaren
                            String naamF = "oor-" + slug + "-" + stempel + ".json";
                            JSONArray lijst = gidsCache(new java.io.File(dir, naamF), (RadioGids.DAGEN_TERUG + 1) * 24 * 3600_000L);
                            if (lijst == null) lijst = gidsBewaar(dir, naamF, RadioGids.oorDag(haalTekst(RadioGids.OOR + RadioGids.oorDagPad(slug, dag))));
                            r = uit.put("bron", "oorboekje").put("slug", slug).put("items", lijst).toString();
                        } else {
                            java.io.File f = new java.io.File(dir, "oor-" + slug + ".json");
                            JSONArray lijst = gidsCache(f, 24 * 3600_000L);
                            // Hooguit eens per dag, tenzij de gids op raakt; en dan nog niet vaker dan eens per uur
                            if (lijst != null && Math.abs(nu - f.lastModified()) > 3600_000L
                                    && (lijst.length() == 0 || lijst.getJSONObject(lijst.length() - 1).optLong("tot") < nu + 3600_000L)) lijst = null;
                            if (lijst == null) lijst = gidsBewaar(dir, f.getName(), RadioGids.oorDag(haalTekst(RadioGids.OOR + "/" + slug)));
                            r = uit.put("bron", "oorboekje").put("slug", slug).put("items", lijst).toString();
                        }
                    }
                    gidsOpruimen(dir, nu);
                }
                } catch (WebHaal.Fout e) {
                    throw e;
                } catch (Exception e) {
                    // Onbereikbaar of te traag: deze site een paar minuten niet opnieuw proberen
                    if (site.isEmpty()) oorFoutTot = System.currentTimeMillis() + GIDS_PAUZE_MS; else npoFoutTot = System.currentTimeMillis() + GIDS_PAUZE_MS;
                    throw e;
                } finally {
                    GIDS_WACHT.remove(sleutel);
                }
            } catch (Throwable e) {
                String m = e instanceof WebHaal.Fout ? Taal.tx(ctx, e.getMessage()) : Taal.t(ctx, "De gids ophalen lukt niet");
                App.log(ctx, "RADIO", "gids: dag ophalen mislukt (" + e.getClass().getSimpleName() + ")");
                try { r = new JSONObject().put("vraag", vraag).put("terug", terug).put("error", m).toString(); } catch (Exception f) { r = "{}"; }
            }
            a.js("onRadioGidsDag", r);
        }), "radiogids-dag").start();
    }

    /** Gidsen van eerdere dagen (naam met een datum) die langer dan een week niet gebruikt zijn, weg; hooguit eens per uur. */
    private static void gidsOpruimen(java.io.File dir, long nu) {
        if (Math.abs(nu - opgeruimd) < 3600_000L) return;
        opgeruimd = nu;
        java.io.File[] fs = dir.listFiles();
        for (int i = 0; fs != null && i < fs.length; i++)
            if (fs[i].getName().matches(".*-\\d{8}\\.json") && Math.abs(nu - fs[i].lastModified()) > (RadioGids.DAGEN_TERUG + 1) * 24 * 3600_000L) fs[i].delete();
    }
    private static volatile long opgeruimd;

    private static final Object OOR_SLOT = new Object(), NPO_SLOT = new Object();
    private static final java.util.Set<String> GIDS_WACHT = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static final long GIDS_PAUZE_MS = 3 * 60_000L;
    private static volatile long oorFoutTot, npoFoutTot;

    private static String haalTekst(String adres) throws Exception {
        return new String(WebHaal.haal(adres, System.currentTimeMillis() + 15_000).data, "UTF-8");
    }

    /** Een lijst uit de cache als hij jonger is dan ms; null = er niet of te oud. */
    private static JSONArray gidsCache(java.io.File f, long ms) {
        if (!f.isFile() || Math.abs(System.currentTimeMillis() - f.lastModified()) >= ms) return null;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { return new JSONArray(new String(SelfTest.readAll(in), "UTF-8")); } catch (Exception e) { return null; }
    }

    /** Eerst naar een .tmp-bestand en dan hernoemen: wie tegelijk leest, ziet nooit een half bestand. */
    private static JSONArray gidsBewaar(java.io.File dir, String naam, JSONArray lijst) {
        if (!dir.isDirectory() && !dir.mkdirs()) return lijst;
        java.io.File tmp = new java.io.File(dir, naam + ".tmp"), f = new java.io.File(dir, naam);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) { out.write(lijst.toString().getBytes("UTF-8")); } catch (Exception e) { tmp.delete(); return lijst; }
        if (!tmp.renameTo(f)) tmp.delete();
        return lijst;
    }

    /**
     * Een hele uitzending uit de gids van de NPO (pad uit radioGidsDag). Antwoord via onRadioGidsUitzending({vraag,
     * titel, audio, start, dur, beeld, tekst} of {vraag, error}).
     */
    @JavascriptInterface public void radioGidsUitzending(String soort, String pad, int vraag) {
        new Thread(App.veilig(() -> {
            String r;
            try {
                if (!PlayPolicy.allows(ctx, "radiogids")) throw new WebHaal.Fout(PlayPolicy.UNAVAILABLE);
                String site = RadioGids.npoSite(soort == null ? "" : soort);
                if (site.isEmpty() || !RadioGids.npoPadOk(pad)) throw new WebHaal.Fout(Taal.T("Deze uitzending is niet terug te luisteren"));
                WebHaal.Antwoord an = WebHaal.haal(site + pad, System.currentTimeMillis() + 15_000);
                JSONObject o = RadioGids.npoUitzending(new String(an.data, "UTF-8"));
                if (o == null) throw new WebHaal.Fout(Taal.T("Deze uitzending staat nog niet online"));
                r = o.put("vraag", vraag).toString();
            } catch (Throwable e) {
                String m = e instanceof WebHaal.Fout ? Taal.tx(ctx, e.getMessage()) : Taal.t(ctx, "De uitzending ophalen lukt niet");
                App.log(ctx, "RADIO", "gids: uitzending ophalen mislukt (" + e.getClass().getSimpleName() + ")");
                try { r = new JSONObject().put("vraag", vraag).put("error", m).toString(); } catch (Exception f) { r = "{}"; }
            }
            a.js("onRadioGidsUitzending", r);
        }), "radiogids-uitzending").start();
    }

    /** "Verder luisteren" op het startscherm: wat het laatst speelde (radio of podcast) gaat verder. */
    @JavascriptInterface public String shortcutPinPlayer() {
        return Shortcuts.pin(ctx, "player", "Verder luisteren", "player", "{\"resume\":true}", "#6C3483", "▶");
    }
}
