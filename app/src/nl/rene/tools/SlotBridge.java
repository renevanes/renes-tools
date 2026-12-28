package nl.rene.tools;

import nl.rene.kern.Lock;
import nl.rene.kern.Taal;

import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/** Brugfuncties voor het app-slot, Extra ontgrendelen en losse apps ({@link BrugDeel}). */
public class SlotBridge extends BrugDeel {
    SlotBridge(MainActivity act) { super(act); }

    /** Losse app: welke tool ("" in de gewone app). */
    @JavascriptInterface public String soloTool() { return a.solo == null ? "" : a.solo; }
    /** Welke tools als losse app mogen. */
    @JavascriptInterface public String soloList() { return new org.json.JSONArray(Solo.list(ctx)).toString(); }
    @JavascriptInterface public void soloSet(String tool, boolean on) { if (!a.isSolo()) Solo.set(ctx, tool, on); }
    @JavascriptInterface public String soloPin(String tool, String label, String color, String glyph) {
        if (a.isSolo()) return "Kan alleen vanuit de gewone app";
        return Solo.pin(ctx, tool, label, color, glyph);
    }

    @JavascriptInterface public String lockState() { return staat(a); }
    static String staat(MainActivity a) {
        final Context ctx = a.getApplicationContext();
        if (a.isSolo()) return "{\"on\":false,\"locked\":false}"; // losse app: zonder app-slot
        try {
            return new JSONObject().put("on", Lock.enabled(ctx)).put("locked", Lock.locked(ctx))
                    .put("timeout", Lock.timeout(ctx)).put("secure", Lock.deviceSecure(ctx))
                    .put("code", Lock.hasCode(ctx)).put("decoy", Lock.decoy(ctx)).put("bio", Lock.bioWithCode(ctx) && Lock.deviceSecure(ctx))
                    .put("codeBio", Lock.bioWithCode(ctx)).put("wait", Lock.waitSeconds(ctx)).toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void lockUnlock() {
        if (a.isSolo()) return; // losse app: het slot van de app niet aanraken
        if (Lock.hasCode(ctx)) { lockBio(); return; } // met app-code: alleen vingerafdruk/gezicht, nooit de pincode van de telefoon
        a.h.post(() -> Lock.prompt(a, "Tools ontgrendelen", (ok, msg) -> {
            if (ok) { Lock.unlocked = true; a.js("onUnlocked", ""); }
            else a.js("onLockFail", JSONObject.quote(msg == null ? "" : msg));
        }));
    }

    /** Vingerafdruk/gezicht naast de app-code (als dat aan staat). */
    @JavascriptInterface public void lockBio() {
        if (a.isSolo()) return; // losse app: het slot van de app niet aanraken
        if (!Lock.hasCode(ctx) || !Lock.bioWithCode(ctx) || !Lock.deviceSecure(ctx)) return;
        a.h.post(() -> Lock.promptBio(a, (ok, msg) -> {
            if (ok) { Lock.unlocked = true; a.js("onUnlocked", ""); }
            else if (msg != null) a.js("onLockFail", JSONObject.quote(msg));
        }));
    }

    /**
     * App-code proberen. Geeft "" (open), "neutral" (de neutrale versie gaat open) of een melding. Met de neutrale
     * versie aan gaat elke verkeerde code (en tijdens een wachttijd ook de juiste) zonder melding naar de neutrale versie.
     */
    @JavascriptInterface public void lockTryCode(String code) {
        if (a.isSolo()) return;
        final String cd = code == null ? "" : code;
        new Thread(App.veilig(() -> { // het rekenwerk (PBKDF2) duurt even: niet de pagina laten wachten
            String r;
            if (!Lock.hasCode(ctx)) r = "Er is geen app-code ingesteld";
            else {
                int t = Lock.tryCode(ctx, cd);
                if (t == Lock.OK) { Lock.unlocked = true; r = ""; a.js("onUnlocked", ""); }
                else if (Lock.decoy(ctx)) {
                    r = "neutral";
                    a.h.post(() -> {
                        Lock.unlocked = false;
                        try { a.startActivity(new Intent(a, NeutralActivity.class)); } catch (Exception ignored) { }
                        a.finish();
                        a.overridePendingTransition(0, 0);
                    });
                } else {
                    long w = Lock.waitSeconds(ctx);
                    r = w > 0 ? "Te vaak een verkeerde code. Probeer het over " + (w >= 120 ? (w + 59) / 60 + " minuten" : w + " seconden") + " opnieuw." : "Verkeerde code";
                }
            }
            a.js("onLockResult", JSONObject.quote(r));
        }, () -> a.js("onLockResult", JSONObject.quote("Er ging iets mis"))), "lock-code").start(); // anders blijft het slotscherm wachten
    }

    /**
     * App-code instellen of wijzigen. Eerst bevestigen met de schermvergrendeling van de telefoon (als die er is),
     * anders met de huidige app-code (old). Antwoord via onSettingsChanged.
     */
    @JavascriptInterface public void lockCodeSet(String code, String old) {
        if (!Lock.validCode(code)) { a.js("onSettingsChanged", JSONObject.quote("Gebruik 4 tot 12 cijfers")); return; }
        confirmThen(old, "App-code instellen", () -> {
            try { Lock.setCode(ctx, code); return ""; } catch (Exception e) { return e.getMessage() == null ? "Instellen lukt niet" : e.getMessage(); }
        });
    }

    @JavascriptInterface public void lockCodeClear(String old) {
        confirmThen(old, "App-code verwijderen", () -> { Lock.clearCode(ctx); return ""; });
    }

    @JavascriptInterface public void lockDecoySet(boolean on) {
        if (!Lock.hasCode(ctx)) return;
        Lock.prefs(ctx).edit().putBoolean("decoy", on).apply();
    }

    @JavascriptInterface public void lockCodeBio(boolean on) {
        String r = Lock.enableBio(ctx, on);
        a.js("onSettingsChanged", JSONObject.quote(r.isEmpty() ? (on ? "Vingerafdruk aan (komt er een vingerafdruk bij, dan eerst één keer je app-code)" : "Vingerafdruk uit") : r));
    }

    interface Change { String run(); }

    /** Na bevestiging (schermvergrendeling, of de huidige app-code als de telefoon geen vergrendeling heeft) iets wijzigen. */
    private void confirmThen(String old, String title, Change ch) {
        if (Lock.deviceSecure(ctx)) {
            a.h.post(() -> Lock.prompt(a, title, (ok, msg) -> {
                if (!ok) { a.js("onSettingsChanged", JSONObject.quote(msg == null ? "Niet bevestigd" : msg)); return; }
                Lock.unlocked = true;
                new Thread(App.veilig(() -> a.js("onSettingsChanged", JSONObject.quote(ch.run()))), "lock-set").start(); // rekenwerk niet op de hoofdthread
            }));
            return;
        }
        new Thread(App.veilig(() -> {
            String r;
            if (Lock.hasCode(ctx) && Lock.tryCode(ctx, old == null ? "" : old) != Lock.OK) r = "De huidige app-code klopt niet (of even wachten na te vaak fout)";
            else r = ch.run();
            a.js("onSettingsChanged", JSONObject.quote(r));
        }), "lock-set").start();
    }

    /** App-slot aan/uit op een telefoon zonder schermvergrendeling: bevestigen met de app-code. */
    @JavascriptInterface public void lockSetCode(boolean on, String code) {
        if (Lock.deviceSecure(ctx)) { lockSet(on); return; }
        new Thread(App.veilig(() -> { // rekenwerk niet op de brug
            if (!Lock.hasCode(ctx) || Lock.tryCode(ctx, code == null ? "" : code) != Lock.OK) { a.js("onSettingsChanged", JSONObject.quote("De app-code klopt niet (of even wachten na te vaak fout)")); return; }
            Lock.prefs(ctx).edit().putBoolean("on", on).apply();
            Lock.unlocked = true;
            a.h.post(a::applySecure);
            a.js("onSettingsChanged", JSONObject.quote(""));
        }), "lock-set").start();
    }

    /** App-slot aan- of uitzetten; vraagt eerst de schermvergrendeling ter bevestiging. */
    @JavascriptInterface public void lockSet(boolean on) {
        a.h.post(() -> Lock.prompt(a, on ? "App-slot aanzetten" : "App-slot uitzetten", (ok, msg) -> {
            if (ok) {
                Lock.prefs(ctx).edit().putBoolean("on", on).apply();
                Lock.unlocked = true;
                a.applySecure();
                // Widgets tonen met app-slot minder: meteen bijwerken
                HomeWidgets.refresh(ctx, HomeWidgets.Overview.class);
                HomeWidgets.refresh(ctx, HomeWidgets.Agenda.class);
            }
            a.js("onSettingsChanged", JSONObject.quote(ok ? "" : (msg == null ? "Niet bevestigd" : msg)));
        }));
    }

    @JavascriptInterface public void lockTimeout(String ms) {
        try {
            long v = Long.parseLong(ms);
            if (v >= 0 && v <= 3_600_000L) Lock.prefs(ctx).edit().putLong("timeout", v).apply();
        } catch (Exception ignored) { }
    }

    // ----- Extra ontgrendelen per tool -----

    /** Welke tools extra ontgrendelen vragen, en of de telefoon een schermvergrendeling heeft (zonder werkt het niet). */
    @JavascriptInterface public String toolSlotState() {
        try {
            // Losse app van Alles back-uppen of Automatiseringen: met het app-slot aan altijd eerst ontgrendelen (ToolSlot.LOS_SLOT)
            java.util.Set<String> aan = ToolSlot.voorVenster(ToolSlot.aan(ctx), a.isSolo() ? a.solo : null, Lock.active(ctx));
            return new JSONObject().put("aan", new JSONArray(aan)).put("secure", Lock.deviceSecure(ctx)).toString();
        }
        catch (Exception e) { return "{\"aan\":[],\"secure\":false}"; }
    }

    /** Aanzetten kan meteen (met schermvergrendeling); uitzetten pas na bevestigen. Antwoord via onToolSlot. */
    @JavascriptInterface public void toolSlotSet(String tool, boolean on, String naam) {
        final String id = tool == null ? "" : tool;
        if (!Solo.known(id)) { toolSlotAntwoord(id, on ? "aan" : "uit", false, "Onbekende tool"); return; }
        if (on) {
            if (!Lock.deviceSecure(ctx)) { toolSlotAntwoord(id, "aan", false, "Stel eerst een schermvergrendeling in op je telefoon (pincode, patroon of vingerafdruk)"); return; }
            ToolSlot.zet(ctx, id, true);
            // Wat zonder vraag open was, gaat nu op slot (in alle vensters): de volgende keer vraagt hij het weer
            if ("kluis".equals(id)) Kluis.close(ctx);
            if ("bank".equals(id)) { synchronized (MainActivity.ALL) { for (MainActivity m : MainActivity.ALL) synchronized (m.bankAuth) { m.bankAuth.cancel(); } } Bank.handDicht(); }
            if ("masterdata".equals(id)) synchronized (MainActivity.ALL) { for (MainActivity m : MainActivity.ALL) m.h.post(() -> m.suspendMaster(false)); }
            toolSlotAntwoord(id, "aan", true, null);
            return;
        }
        if (!ToolSlot.aan(ctx).contains(id)) { toolSlotAntwoord(id, "uit", true, null); return; }
        if (!Lock.deviceSecure(ctx)) { ToolSlot.zet(ctx, id, false); toolSlotAntwoord(id, "uit", true, null); return; } // zonder schermvergrendeling werkt het slot toch niet
        final String titel = Taal.t(ctx, "{naam}: extra ontgrendelen uitzetten", "naam", ToolSlot.naam(naam));
        a.h.post(() -> Lock.prompt(a, titel, (ok, msg) -> {
            if (ok) ToolSlot.zet(ctx, id, false);
            toolSlotAntwoord(id, "uit", ok, ok ? null : msg == null ? "Niet bevestigd" : msg);
        }));
    }

    /**
     * Een tool ontgrendelen met de schermvergrendeling van de telefoon: het enige slotscherm, ook voor Kluis,
     * Bankzaken en Stamgegevens (die openen daarna met toolSlotNeem). Antwoord via onToolSlot, als de app weer vooraan staat.
     */
    @JavascriptInterface public void toolSlotUnlock(String tool, String naam) {
        final String id = tool == null ? "" : tool;
        if (!Solo.known(id)) return;
        final String titel = Taal.t(ctx, "{naam} ontgrendelen", "naam", ToolSlot.naam(naam));
        a.h.post(() -> Lock.prompt(a, titel, (ok, msg) -> {
            if (ok) a.toolSlotNet(id);
            a.toolSlotNa(() -> toolSlotAntwoord(id, "open", ok, ok ? null : msg == null ? "Niet ontgrendeld" : msg));
        }));
    }

    /** Een tool met extra ontgrendelen in beeld: geen voorbeeld in "recente apps" (onder Android 13 ook geen schermafdrukken). */
    @JavascriptInterface public void toolSlotScherm(boolean on) {
        a.h.post(() -> { if (a.toolScreen != on) { a.toolScreen = on; a.applySecure(); } });
    }

    private void toolSlotAntwoord(String tool, String soort, boolean ok, String msg) {
        try {
            JSONObject o = new JSONObject().put("tool", tool).put("soort", soort).put("ok", ok);
            if (msg != null) o.put("msg", msg);
            a.js("onToolSlot", o.toString());
        } catch (Exception ignored) { }
    }
}
