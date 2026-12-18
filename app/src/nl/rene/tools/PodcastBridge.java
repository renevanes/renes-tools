package nl.rene.tools;

import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Brugfuncties voor Podcasts. Zit tussen AiBridge en MainActivity.Bridge, zodat de interface ze gewoon als
 * Android.podXxx ziet. Netwerkwerk gebeurt op een eigen thread; het antwoord komt terug via een js-functie.
 */
public class PodcastBridge extends AiBridge {

    PodcastBridge(MainActivity act) { super(act); }

    private static String err(Exception e, String fallback) {
        String m = e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException ? "Geen internetverbinding"
                : e.getMessage() == null ? fallback : e.getMessage();
        return m;
    }

    private void bg(String name, Runnable r) { new Thread(App.veilig(r), name).start(); }

    /** Zoeken; antwoord via onPodSearch({q, results} of {q, error}). */
    @JavascriptInterface public void podSearch(final String q) {
        bg("pod-search", () -> {
            JSONObject o = new JSONObject();
            try { o.put("q", q); o.put("results", Podcasts.search(q == null ? "" : q)); }
            catch (Exception e) { try { o.put("error", err(e, "Zoeken lukt niet")); } catch (Exception ignored) { } }
            a.js("onPodSearch", o.toString());
        });
    }

    /** Populair in Nederland; antwoord via onPodTop. */
    @JavascriptInterface public void podTop() {
        bg("pod-top", () -> {
            JSONObject o = new JSONObject();
            try { o.put("results", Podcasts.top(ctx)); }
            catch (Exception e) { try { o.put("error", err(e, "Laden lukt niet")); } catch (Exception ignored) { } }
            a.js("onPodTop", o.toString());
        });
    }

    /** Een podcast openen: info en afleveringen (met waar je was); antwoord via onPodFeed. */
    @JavascriptInterface public void podOpen(final String feedUrl, final boolean force) {
        bg("pod-feed", () -> {
            JSONObject o;
            try { o = Podcasts.withProgress(ctx, Podcasts.feed(ctx, feedUrl, force)); o.put("feedUrl", feedUrl); }
            catch (Exception e) {
                o = new JSONObject();
                try { o.put("feedUrl", feedUrl).put("error", err(e, "Deze podcast kan niet worden geladen")); } catch (Exception ignored) { }
            }
            a.js("onPodFeed", o.toString());
        });
    }

    @JavascriptInterface public String podSubscribe(String podJson) {
        try {
            Podcasts.subscribe(ctx, new JSONObject(podJson));
            PodcastDownloadJob.schedule(ctx); // doet hij mee met vanzelf downloaden (alle podcasts), dan staat de taak klaar
            return "";
        } catch (Exception e) { return err(e, "Abonneren lukt niet"); }
    }

    @JavascriptInterface public void podUnsubscribe(String id) { try { Podcasts.unsubscribe(ctx, id); } catch (Exception ignored) { } PodcastDownloadJob.schedule(ctx); }

    // ---------- downloaden voor offline ----------
    /** Downloaden starten: {ep, pod}. Geeft "" of een melding. */
    @JavascriptInterface public String podDlStart(String json) {
        try { JSONObject o = new JSONObject(json); return PodcastDownloads.start(ctx, o.getJSONObject("ep"), o.optJSONObject("pod"), false); }
        catch (Exception e) { return "Downloaden lukt niet"; }
    }
    @JavascriptInterface public void podDlRemove(String key) { if (Podcasts.validKey(key)) PodcastDownloads.remove(ctx, key); }
    @JavascriptInterface public void podDlClear() { PodcastDownloads.removeAll(ctx); }
    @JavascriptInterface public String podDlList() { return PodcastDownloads.list(ctx).toString(); }
    @JavascriptInterface public String podDlPrefs() {
        try {
            return new JSONObject().put("wifiOnly", PodcastDownloads.wifiOnly(ctx)).put("autoDelete", PodcastDownloads.autoDelete(ctx))
                    .put("periode", PodcastDownloads.periode(ctx)).put("periodeWelke", PodcastDownloads.periodeAlle(ctx) ? "alle" : "gekozen")
                    .put("periodeDagen", PodcastDownloads.periodeDagen(ctx)).put("bewaarDagen", PodcastDownloads.bewaarDagen(ctx))
                    .put("maxMb", PodcastDownloads.maxMb(ctx)).put("bijwerkenUur", PodcastDownloads.bijwerkenUur(ctx))
                    .put("auto", PodcastDownloads.anyAuto(ctx)).toString();
        }
        catch (Exception e) { return "{}"; }
    }
    @JavascriptInterface public void podDlPref(String name, boolean on) {
        if (!"wifiOnly".equals(name) && !"autoDelete".equals(name)) return;
        PodcastDownloads.prefs(ctx).edit().putBoolean(name, on).apply();
        PodcastDownloadJob.schedule(ctx);
        if ("wifiOnly".equals(name) && !on) new Thread(() -> { try { if (PodcastDownloads.requeueWaiting(ctx) > 0) a.js("onPodDl", ""); } catch (Throwable ignored) { } }, "podcast-dl-requeue").start();
    }
    /** Vanzelf downloaden over een periode: {periode, periodeWelke, periodeDagen, bewaarDagen, maxMb, bijwerkenUur}; daarna meteen bijwerken. */
    @JavascriptInterface public String podDlPeriode(String json) {
        final boolean aan, alleenUur;
        try {
            JSONObject o = new JSONObject(json);
            aan = o.optBoolean("periode") && !PodcastDownloads.periode(ctx);
            alleenUur = o.length() == 1 && o.has("bijwerkenUur");
            android.content.SharedPreferences.Editor e = PodcastDownloads.prefs(ctx).edit();
            PodcastDownloads.zetPeriode(e, o);
            e.commit(); // meteen: de draad hieronder leest het
        } catch (Exception x) { return "Bewaren lukt niet"; }
        PodcastDownloadJob.schedule(ctx);
        if (alleenUur) return "";
        // Net aangezet: eerst de feeds bijwerken (dat downloadt daarna vanzelf); anders alleen opnieuw kiezen en opruimen
        new Thread(App.veilig(() -> { if (!aan || Podcasts.refreshAll(ctx) < 0) PodcastDownloads.autoQueue(ctx); a.js("onPodDl", ""); }), "podcast-periode").start();
        return "";
    }

    /** Nieuwe afleveringen van deze (gevolgde) podcast vanzelf downloaden. */
    @JavascriptInterface public String podAutoDl(String podId, boolean on) {
        if (podId == null || !Podcasts.isSub(ctx, podId)) return "Volg de podcast eerst";
        try { PodcastDownloads.setAuto(ctx, podId, on); } catch (Exception e) { return "Instellen lukt niet"; }
        if (on) new Thread(() -> { try { PodcastDownloads.autoQueue(ctx); } catch (Throwable ignored) { } a.js("onPodDl", ""); }, "podcast-auto-dl").start();
        return "";
    }

    /** Ook: "Nieuwe afleveringen" alvast op de achtergrond inlezen (de tegel op Home vraagt dit al op). */
    @JavascriptInterface public String podSubs() {
        JSONArray a = Podcasts.subs(ctx);
        if (a.length() > 0) try { Podcasts.warmLatestSoon(ctx); } catch (Throwable ignored) { }
        return a.toString();
    }

    /** Nieuwste nog niet beluisterde afleveringen van alles wat je volgt: [{ep, pod}]. Alleen uit de bewaarde feeds, zonder netwerk. */
    @JavascriptInterface public String podLatest(int limit) {
        try { return Podcasts.latest(ctx, limit).toString(); } catch (Throwable e) { return "[]"; }
    }

    /** Uit "Nieuwe afleveringen" halen (komt daar niet terug). */
    @JavascriptInterface public void podLatestHide(String key) { try { Podcasts.hideLatest(ctx, key); } catch (Throwable ignored) { } }

    /** Beschrijving van een aflevering uit de bewaarde feed (de lijst Nieuwe afleveringen heeft die niet bij zich). */
    @JavascriptInterface public String podEpDesc(String podId, String key) {
        try { return Podcasts.epDesc(ctx, podId, key); } catch (Throwable e) { return ""; }
    }

    @JavascriptInterface public void podSeen(String id) { try { Podcasts.seen(ctx, id); } catch (Exception ignored) { } }

    /** Alle abonnementen bijwerken; antwoord via onPodRefreshed({fresh}). */
    @JavascriptInterface public void podRefresh() {
        bg("pod-refresh", () -> {
            int n = Podcasts.refreshAll(ctx);
            a.js("onPodRefreshed", "{\"fresh\":" + n + "}");
        });
    }

    @JavascriptInterface public long podRefreshedAt() { return Podcasts.prefs(ctx).getLong("refreshedAt", 0); }

    /** Zacht beginnen (PodcastZacht): de instelling, met het volume van nu als percentage. */
    @JavascriptInterface public String podZacht() { try { return PodcastZacht.staat(ctx).toString(); } catch (Throwable e) { return "{}"; } }
    @JavascriptInterface public void podZachtZet(String json) { try { PodcastZacht.zet(ctx, new JSONObject(json)); } catch (Throwable ignored) { } }
    /** Volume per podcast en het hoogste volume voor de avond (PodcastVolume). */
    @JavascriptInterface public String podVolume() { try { return PodcastVolume.staat(ctx).toString(); } catch (Throwable e) { return "{}"; } }
    @JavascriptInterface public void podVolumeZet(String json) { try { PodcastVolume.zetten(ctx, new JSONObject(json)); } catch (Throwable ignored) { } }
    /** Een aflevering is klaargezet: het begin van de beurt al nu (zacht beginnen, avondmodus). Antwoord: onPodZachtVooraf(true|false). */
    @JavascriptInterface public void podZachtVooraf() {
        a.h.post(() -> { boolean z = false; try { z = PodcastZacht.vooraf(ctx); } catch (Throwable ignored) { } a.js("onPodZachtVooraf", z ? "true" : "false"); });
    }

    /** Wat er eerder gespeeld is (ook wat al beluisterd is), nieuwste eerst, zonder wat nu speelt: [{ep, pod, t, done}]. */
    @JavascriptInterface public String podEerder() {
        try {
            JSONArray a = Podcasts.recent(ctx), out = new JSONArray();
            String nu = PodcastService.ep == null ? "" : new JSONObject(PodcastService.ep).optString("key");
            for (int i = 0; i < a.length() && out.length() < 15; i++) {
                JSONObject r = a.optJSONObject(i), e = r == null ? null : r.optJSONObject("ep");
                if (e == null || e.optString("key").equals(nu)) continue;
                JSONObject p = Podcasts.progressOf(ctx, e.optString("key"));
                out.put(r.put("done", p != null && p.optBoolean("done")));
            }
            return out.toString();
        } catch (Throwable e) { return "[]"; }
    }

    @JavascriptInterface public String podContinue() {
        try { return Podcasts.continueList(ctx).toString(); } catch (Exception e) { return "[]"; }
    }

    /** Uit Verder luisteren halen; dan ook niet in Nieuwe afleveringen laten opduiken. */
    @JavascriptInterface public void podForget(String key) { Podcasts.removeRecent(ctx, key); try { Podcasts.hideLatest(ctx, key); } catch (Throwable ignored) { } }

    @JavascriptInterface public void podMarkPlayed(String key, boolean played) {
        if (key == null || !key.matches("e[0-9a-f]{16}")) return;
        Podcasts.saveProgress(ctx, key, 0, 0, played);
    }

    /** Afspelen: {ep, pod, fromStart?, plek? (ms, vooraf gekozen), at?, nav?}. */
    @JavascriptInterface public String podPlay(String json) {
        try {
            JSONObject o = new JSONObject(json), e = o.getJSONObject("ep");
            if (!Podcasts.httpUrl(e.optString("url"))) return "Deze aflevering heeft geen geldig adres";
            if (!Podcasts.validKey(e.optString("key"))) e.put("key", Podcasts.epKey(e.optString("url")));
            Podcasts.queueRemove(ctx, e.optString("key")); // speelt nu: meteen uit Hierna (de lijst klopt dan direct)
            if (Cast.active()) { // er wordt gecast: daar afspelen
                final JSONObject ep = e, pod = o.optJSONObject("pod");
                final boolean fromStart = o.optBoolean("fromStart");
                final long plek = o.has("plek") ? Math.max(0, o.optLong("plek")) : -1; // vooraf met de schuif gekozen
                new Thread(App.veilig(() -> { Cast.Item it = Cast.fromEpisode(ctx, ep, pod, fromStart); if (plek >= 0) it.startMs = plek; Cast.load(it); }), "cast-load").start();
                return "";
            }
            PodcastService.send(ctx, PodcastService.PLAY, o.toString());
            return "";
        } catch (Exception e) { return "Afspelen lukt niet"; }
    }

    @JavascriptInterface public void podPause() { if (Cast.active()) castBg(() -> Cast.setPlaying(false)); else PodcastService.send(ctx, PodcastService.PAUSE, null); }
    @JavascriptInterface public void podResume() { if (Cast.active()) castBg(() -> Cast.setPlaying(true)); else PodcastService.send(ctx, PodcastService.RESUME, null); }
    @JavascriptInterface public void podStop() { if (Cast.active()) castBg(Cast::stop); else PodcastService.send(ctx, PodcastService.STOP, null); }

    /** Chromecast-opdrachten gaan over het netwerk: niet op de brugthread laten wachten. */
    static void castBg(Runnable r) { new Thread(App.veilig(r), "cast-cmd").start(); }
    @JavascriptInterface public void podSeek(long ms) { Player.podSeek(ctx, Math.max(0, ms)); } // ook als er niets speelt (dan bewaard)
    @JavascriptInterface public void podSkip(int sec) {
        if (Cast.active()) { castBg(() -> Cast.seekBy(Math.max(-600, Math.min(600, sec)))); return; }
        if (PodcastService.inst == null) { try { JSONObject st = new JSONObject(podState()); podSeek(Math.max(0, st.optLong("pos") + sec * 1000L)); } catch (Exception ignored) { } return; }
        PodcastService.send(ctx, PodcastService.SKIP, String.valueOf(Math.max(-600, Math.min(600, sec))));
    }
    @JavascriptInterface public void podSpeed(String v) {
        boolean cast = Cast.active();
        Cast.Session cs = cast ? Cast.session() : null;
        // Op de Chromecast, of niets geladen (de laatste aflevering staat klaar): de eigen snelheid van die podcast bijwerken
        JSONObject eigenPod = cs != null && cs.item != null && !cs.item.live ? cs.item.pod : !cast && toontLaatste() ? laatstePod() : null;
        boolean eigen = false;
        try { eigen = eigenPod != null && PodcastEigen.zetSnelheid(ctx, eigenPod, PodcastService.clampSpeed(Float.parseFloat(v))); } catch (Exception ignored) { }
        if (!eigen) PodcastService.send(ctx, PodcastService.SPEED, v);
        if (Cast.active()) try { final double r = PodcastService.clampSpeed(Float.parseFloat(v)); castBg(() -> Cast.setRate(r)); } catch (Exception ignored) { }
    }
    /** Of podState de laatste aflevering toont (geen aflevering in de speler: na herstarten of gestopt van buiten de app). */
    private static boolean toontLaatste() { return PodcastService.ep == null && (PodcastService.inst == null || "stopped".equals(PodcastService.status)); }

    private JSONObject laatstePod() {
        try { String l = Podcasts.prefs(ctx).getString("last", null); return l == null ? null : new JSONObject(l).optJSONObject("pod"); } catch (Exception e) { return null; }
    }
    /** minuten > 0, -1 = einde van de aflevering, 0 = uit. */
    /** Geeft "" of een melding (de slaaptimer hoort bij wat er nu speelt). */
    @JavascriptInterface public String podSleep(int minutes) {
        if (Cast.active()) { Cast.sleep(Math.max(-1, Math.min(24 * 60, minutes))); return ""; }
        // Speelt er nog niets: de timer wacht en begint zodra er iets speelt (de speler toont hem al)
        if (PodcastService.inst == null) { PodcastService.zetWacht(Math.max(-1, Math.min(24 * 60, minutes))); if (minutes <= 0) PodcastService.sleepHerhaal = false; return ""; }
        PodcastService.send(ctx, PodcastService.SLEEP, String.valueOf(Math.max(-1, Math.min(24 * 60, minutes))));
        return "";
    }
    /** Doorspelen als er gebeld wordt (tot stoppen of pauzeren). Geeft "" of een melding. */
    @JavascriptInterface public String podBellen(boolean aan) {
        if (Cast.active()) return "Op een Chromecast speelt het al door als er gebeld wordt";
        String st = PodcastService.status;
        if (aan && (PodcastService.inst == null || !("playing".equals(st) || "connecting".equals(st)))) return "Start eerst een aflevering";
        if (PodcastService.inst != null) PodcastService.send(ctx, PodcastService.BELLEN, aan ? "1" : "0");
        return "";
    }
    /** Herhalen aan (deze aflevering steeds) of uit. Voor een oudere interface; nu podHerhaalZet. Geeft "" of een melding. */
    @JavascriptInterface public String podHerhaal(boolean aan) {
        try { return podHerhaalZet(new JSONObject().put("wijze", aan ? PodcastHerhaal.STEEDS : PodcastHerhaal.UIT).toString()); } catch (Exception e) { return ""; }
    }
    /**
     * Herhalen kiezen: {wijze: ""|steeds|keer|lus, n, ep?, pod?}. Zonder ep: wat er speelt, of de laatste aflevering
     * (losgelaten). Met ep: een klaargezette aflevering (geldt pas als die speelt). Geeft "" of een melding.
     */
    @JavascriptInterface public String podHerhaalZet(String json) {
        try {
            if (Cast.active()) return "Herhalen kan niet op een Chromecast";
            JSONObject o = new JSONObject(json);
            String w = PodcastHerhaal.wijze(o.optString("wijze"));
            if (PodcastHerhaal.UIT.equals(w)) { PodcastHerhaal.uit(); }
            else {
                JSONObject ep = o.optJSONObject("ep"), pod = o.optJSONObject("pod");
                if (ep == null && PodcastService.ep != null) { ep = new JSONObject(PodcastService.ep); pod = PodcastService.pod == null ? null : new JSONObject(PodcastService.pod); }
                if (ep == null) {
                    String last = Podcasts.prefs(ctx).getString("last", null);
                    if (last != null) { JSONObject l = new JSONObject(last); ep = l.optJSONObject("ep"); pod = l.optJSONObject("pod"); }
                }
                if (ep == null || ep.optString("key").isEmpty()) return "Kies eerst een aflevering";
                int n = PodcastHerhaal.n(w, o.optInt("n"));
                if (PodcastHerhaal.LUS.equals(w)) {
                    JSONArray lus = PodcastHerhaal.lus(Podcasts.afleveringen(ctx, pod), pod, n);
                    if (lus.length() < PodcastHerhaal.MIN_LUS) return "Van deze podcast zijn te weinig afleveringen bekend";
                    PodcastHerhaal.zet(new PodcastHerhaal.Keuze(w, lus.length(), ep.optString("key"), lus));
                } else PodcastHerhaal.zet(new PodcastHerhaal.Keuze(w, n, ep.optString("key"), null));
            }
            if (PodcastService.inst != null) PodcastService.send(ctx, PodcastService.HERHAAL, null);
            return "";
        } catch (Throwable e) { return "Herhalen lukt nu niet"; }
    }

    /** Avondmodus op afroep: {aan, tot, kan, scherm, herhaal, n}. */
    @JavascriptInterface public String avondmodus() { try { return Avondmodus.stand(ctx).toString(); } catch (Throwable e) { return "{}"; } }
    @JavascriptInterface public void avondmodusZet(boolean aan) { try { Avondmodus.zet(ctx, aan); AvondTile.ververs(ctx); } catch (Throwable ignored) { } }
    /** De herhaalkeuze van de avondmodus (wijze, n). */
    @JavascriptInterface public void avondHerhaalZet(String wijze, int n) { try { Avondmodus.herhaalKeuze(ctx, wijze, n); } catch (Throwable ignored) { } }
    /** Slaaptimer met herhalen: is de aflevering af terwijl de timer loopt, dan begint hij opnieuw. Geeft "" of een melding. */
    @JavascriptInterface public String podSleepHerhaal(boolean aan) {
        if (Cast.active()) return "Herhalen kan niet op een Chromecast";
        if (PodcastService.inst == null) { PodcastService.sleepHerhaal = aan; return ""; } // wacht op afspelen, net als de timer
        PodcastService.sleepHerhaal = aan && !PodcastService.sleepEnd; // meteen (sluiten van het venster leest het direct)
        PodcastService.send(ctx, PodcastService.SLEEP_HERHAAL, aan ? "1" : "0");
        return "";
    }
    @JavascriptInterface public String podSleepAdd(int minutes) {
        if (Cast.active()) { Player.Now n = Cast.now(); long base = n != null && n.sleepAt > System.currentTimeMillis() ? n.sleepAt : System.currentTimeMillis();
            Cast.sleep((int) Math.max(1, (base - System.currentTimeMillis()) / 60_000 + minutes)); return ""; }
        if (PodcastService.inst == null) { int w = PodcastService.wacht(); PodcastService.zetWacht(Math.min(24 * 60, Math.max(0, w) + Math.max(1, Math.min(240, minutes)))); return ""; }
        PodcastService.send(ctx, PodcastService.SLEEP_ADD, String.valueOf(Math.max(1, Math.min(240, minutes))));
        return "";
    }

    /** Na een aflevering (PodcastNa): de instelling, wat er nu echt gebeurt (slaaptimer) en wat er als volgende komt. */
    @JavascriptInterface public String podNa() {
        try {
            android.content.SharedPreferences pr = Podcasts.prefs(ctx);
            // Op de Chromecast: zijn aflevering en slaaptimer
            Player.Now cn = Cast.active() ? Cast.now() : null;
            boolean podCast = cn != null && Player.PODCAST.equals(cn.src);
            String mode = podCast ? PodcastService.naMode(ctx, cn.sleepAt > 0, cn.sleepEnd) : PodcastService.naMode(ctx);
            boolean timer = podCast ? PodcastService.doorTimer(ctx, cn.sleepAt > 0, cn.sleepEnd) : PodcastService.doorTimer(ctx);
            JSONObject o = new JSONObject().put("na", PodcastNa.norm(pr.getString("na", PodcastNa.STANDAARD))).put("naSlaap", pr.getBoolean("naSlaap", true)).put("nu", mode);
            JSONObject st = podCast ? null : new JSONObject(podState()), ep = podCast ? cn.ep : st.optJSONObject("ep"), pod = podCast ? cn.pod : st.optJSONObject("pod");
            if (ep != null && !PodcastNa.STOP.equals(mode)) {
                JSONObject nx = Podcasts.nextFor(ctx, mode, ep, pod == null ? new JSONObject() : pod, false, timer);
                if (nx != null) o.put("next", nx);
            }
            return o.toString();
        } catch (Throwable t) { return "{}"; }
    }
    @JavascriptInterface public void podNaSet(String na, boolean naSlaap) {
        Podcasts.prefs(ctx).edit().putString("na", PodcastNa.norm(na)).putBoolean("naSlaap", naSlaap).apply();
    }

    @JavascriptInterface public String podState() {
        String s = PodcastService.stateJson();
        if (toontLaatste()) {
            // Na herstarten van de app, of gestopt van buiten de app (LOS): de laatste aflevering tonen (gepauzeerd), zodat je verder kunt
            String last = Podcasts.prefs(ctx).getString("last", null);
            if (last != null) try {
                JSONObject o = new JSONObject(last), e = o.getJSONObject("ep");
                JSONObject p = Podcasts.progressOf(ctx, e.optString("key"));
                if (p != null && p.optBoolean("done")) return s;
                JSONObject pod = o.optJSONObject("pod"), inst = PodcastOverslaan.lees(ctx);
                String id = PodcastOverslaan.podId(pod);
                float eigen = PodcastEigen.snelheid(inst, id);
                int[] sp = PodcastEigen.spoel(inst, id);
                return new JSONObject().put("status", "idle").put("ep", e).put("pod", pod)
                        .put("pos", p == null ? 0 : p.optLong("p")).put("dur", p == null ? e.optLong("dur") * 1000 : p.optLong("d"))
                        .put("speed", Float.isNaN(eigen) ? PodcastService.clampSpeed(Podcasts.prefs(ctx).getFloat("speed", 1f)) : eigen)
                        .put("speedEigen", !Float.isNaN(eigen)).put("spoelTerug", sp[0]).put("spoelVooruit", sp[1])
                        .put("sleepWacht", PodcastService.wacht()).put("sleepHerhaal", PodcastService.sleepHerhaal).put("herhaal", PodcastHerhaal.bij(e.optString("key"))).put("herhaalKeuze", PodcastHerhaal.json()).toString();
            } catch (Exception ignored) { }
        }
        return s;
    }

    /** Overslaan (reclame, intro, einde): de instellingen {versie, reclame, woorden, per:{podId:{reclame, intro, outro}}}. */
    @JavascriptInterface public String podOverslaan() { return PodcastOverslaan.lees(ctx).toString(); }

    /** Bewaart de instellingen voor overslaan (opgeschoond) en gebruikt ze meteen; "" of een melding. */
    @JavascriptInterface public String podOverslaanZet(String json) {
        try {
            PodcastOverslaan.bewaar(ctx, new JSONObject(json));
            PodcastService.instellingenGewijzigd();
            App.plannen(() -> PodcastDownloadJob.schedule(ctx)); // een melding bij nieuwe afleveringen heeft de taak nodig
            return "";
        } catch (Throwable t) { return "Bewaren lukt niet"; }
    }

    /** Volume gelijk houden: de voorinstellingen en de grenzen van elke waarde (PodcastGelijk), en of dit toestel het kan. */
    @JavascriptInterface public String podGelijkInfo() {
        try {
            JSONObject v = new JSONObject();
            for (String st : new String[]{PodcastGelijk.LICHT, PodcastGelijk.GEMIDDELD, PodcastGelijk.STERK}) v.put(st, PodcastGelijk.voorinstelling(st).json());
            JSONObject g = new JSONObject();
            for (int i = 0; i < PodcastGelijk.VELDEN.length; i++) g.put(PodcastGelijk.VELDEN[i], new org.json.JSONArray().put(PodcastGelijk.GRENZEN[i][0]).put(PodcastGelijk.GRENZEN[i][1]));
            boolean kan = android.os.Build.VERSION.SDK_INT >= 28 && PodcastGelijkEffect.beschikbaar();
            return new JSONObject().put("voor", v).put("grenzen", g).put("kan", kan)
                    .put("stilteVerhouding", PodcastGelijk.STILTE_VERHOUDING).put("piekVerhouding", PodcastGelijk.PIEK_VERHOUDING).toString();
        } catch (Throwable t) { return "{}"; }
    }

    /** Na "Reclame overgeslagen": terug naar het begin van dat stuk (en dat stuk deze keer laten spelen). */
    @JavascriptInterface public void podOverslaanTerug(String key, long van) {
        if (PodcastService.inst == null || Cast.active() || !Podcasts.validKey(key)) return;
        PodcastService.send(ctx, PodcastService.TERUG, key + "|" + Math.max(0, van));
    }

    /** Afgespeeld met de slaaptimer (PodcastSlaap): {wijze, plek, lijst} (lijst: oudste eerst). */
    @JavascriptInterface public String podSlaap() {
        try { return new JSONObject().put("wijze", PodcastSlaap.wijze(ctx)).put("plek", PodcastSlaap.plek(ctx)).put("lijst", PodcastSlaap.lijst(ctx)).put("lang", PodcastWakker.staat(ctx)).toString(); }
        catch (Throwable t) { return "{}"; }
    }
    /** Misschien gemist bij lang doorspelen 's nachts (PodcastWakker): {aan, drempel (minuten), van, tot (minuten na middernacht)}. */
    @JavascriptInterface public void podLangZet(String json) { try { PodcastWakker.zet(ctx, new JSONObject(json)); } catch (Throwable ignored) { } }
    /** Instellingen: wijze vragen/vanzelf/uit, plek wakker/begin. */
    @JavascriptInterface public void podSlaapZet(String wijze, String plek) { PodcastSlaap.zet(ctx, wijze, plek); }
    /** Oordeel over afleveringen uit de lijst: st = terug (niet beluisterd), gehoord of gezien. Geeft het aantal. */
    @JavascriptInterface public int podSlaapOordeel(String keysJson, String st) {
        try {
            JSONArray a = new JSONArray(keysJson);
            java.util.List<String> keys = new java.util.ArrayList<>();
            for (int i = 0; i < a.length() && keys.size() < PodcastSlaap.MAX; i++) if (Podcasts.validKey(a.optString(i))) keys.add(a.optString(i));
            return PodcastSlaap.oordeel(ctx, keys, st, false);
        } catch (Throwable t) { return 0; }
    }

    /** Deel de aflevering (titel + link naar de podcast of het audiobestand). */
    @JavascriptInterface public void podShare(String title, String link) {
        if (link == null || !Podcasts.httpUrl(link)) return;
        android.content.Intent s = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, (title == null || title.isEmpty() ? "" : title + "\n") + link);
        a.h.post(() -> { try { a.startActivity(android.content.Intent.createChooser(s, "Delen")); } catch (Exception ignored) { } });
    }
}
