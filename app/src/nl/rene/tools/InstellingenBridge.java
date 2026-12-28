package nl.rene.tools;

import nl.rene.kern.Regio;
import nl.rene.kern.Taal;
import nl.rene.kern.Updater;
import nl.rene.kern.WeergaveBewaking;

import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Instellingen: toepassingen, thema, scherm 's avonds, regio en taal, schermafbeeldingen, en een bestand uit de app zelf kiezen ({@link BrugDeel}). */
public class InstellingenBridge extends BrugDeel {
    InstellingenBridge(MainActivity act) { super(act); }

    /** {"uit": [id, …], "kan": true}: welke toepassingen uit staan. */
    @JavascriptInterface public String modulesStaat() { return Modules.staat(ctx).toString(); }
    /** Eén toepassing aan of uit (alleen een geldig id); daarna plant Java alles opnieuw. Geeft de nieuwe stand. */
    @JavascriptInterface public String modulesZet(String id, boolean aan) { return Modules.zet(ctx, id, aan).toString(); }

    /** De interface geeft de gekozen stand door (zie Thema): voor de achtergrond bij het opstarten en de Telefoon-skin. */
    @JavascriptInterface public void themeSet(String json) {
        if (Thema.save(ctx, json)) { a.h.post(a::themeChanged); ThemaNacht.pas(ctx); Helderheid.pas(ctx); } // ook het opstartscherm van Android en het scherm 's avonds
    }

    /** Keuzes en stand: kan (niet in de Play-versie), mag (toestemming), toegepast, avond, volgende. */
    @JavascriptInterface public String helderheid() { return Helderheid.stand(ctx).toString(); }
    /** Meteen bewaren (alleen bekende velden, gecontroleerd), toepassen op een eigen draad. "{}" = alleen opnieuw kijken. */
    @JavascriptInterface public void helderheidZet(String json) {
        try { Helderheid.bewaar(ctx, new org.json.JSONObject(json)); new Thread(App.veilig(() -> Helderheid.pas(ctx)), "helderheid").start(); }
        catch (Exception ignored) { }
    }
    /** De instellingen van Android openen om "Systeeminstellingen wijzigen" voor Tools aan te zetten. */
    @JavascriptInterface public void helderheidToestemming() {
        if (Updater.viaPlay(ctx)) return;
        a.h.post(() -> {
            try { a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + ctx.getPackageName()))); }
            catch (Exception e) { try { a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS)); } catch (Exception ignored) { } }
        });
    }
    /** Een paar tellen laten zien hoe zacht het wordt; false = (nog) geen toestemming of loopt al. */
    @JavascriptInterface public boolean helderheidProef() { return Helderheid.proef(ctx, a.h); }

    /** Donker of licht volgens het thema, nu (voor de stand vóór de eerste weergave als de onthouden stand verlopen is). */
    @JavascriptInterface public boolean themeDark() { return Thema.dark(ctx); }

    /** Laatst bekende plek, grof ("51.92,4.48"), of "" zonder toestemming; voor zonsopkomst en -ondergang. */
    @JavascriptInterface public String themeLocation() { return Thema.lastLocation(ctx); }

    /** De interface geeft de keuze van Regio en taal door (zie Regio): meldingen, widgets en de skin schrijven dan hetzelfde. */
    @JavascriptInterface public void regioSet(String json) {
        Regio.Cfg before = Regio.cfg(ctx);
        String was = Regio.json(ctx);
        if (!Regio.save(ctx, json) || Regio.json(ctx).equals(was)) return;
        regioChanged(before);
    }

    /** Kent deze telefoon de tijdzone precies zo (Regio.tzOk)? De interface biedt alleen zones aan die Java ook kent. */
    @JavascriptInterface public boolean regioTzOk(String id) { return Regio.tzOk(id); }

    /** Thuis en werk ({home, work}): alleen hier bewaard (regio.xml, niet in de Android-backup). */
    @JavascriptInterface public String regioSpots() { return Regio.spots(ctx); }

    @JavascriptInterface public boolean regioSpotsSet(String json) {
        Regio.Cfg before = Regio.cfg(ctx);
        String was = Regio.spots(ctx);
        if (!Regio.saveSpots(ctx, json)) return false;
        if (!Regio.spots(ctx).equals(was)) regioChanged(before);
        return true;
    }

    /** Na een andere keuze: widgets opnieuw, en bij een andere plek het weer opnieuw ophalen. */
    private void regioChanged(Regio.Cfg before) {
        Regio.Cfg after = Regio.cfg(ctx);
        boolean taal = !before.lang.equals(after.lang);
        new Thread(() -> {
            try {
                // Andere taal: namen van meldingskanalen, snelkoppelingen en alle widgets in de nieuwe taal
                if (taal) { Taal.channels(ctx); RadioWidget.refresh(ctx); NoteWidget.refresh(ctx); MusicWidget.refresh(ctx); OpdrachtWidget.refresh(ctx); }
                if (!java.util.Arrays.equals(Regio.place(before), Regio.place(after)) || !java.util.Arrays.equals(before.home(), after.home()))
                    Launcher.prefs(ctx).edit().remove("weather").apply();
                // Andere tijdzone: alle wekkers, herinneringen en planningen opnieuw (de tijden zijn wandklok in de app-zone)
                java.util.TimeZone from = Regio.zone(before), to = Regio.zone(after);
                if (!from.getID().equals(to.getID())) {
                    RedialPlan.rezone(ctx);
                    Reminders.rezone(ctx, from, to);
                    AlarmReceiver.rearmTimes(ctx);
                    App.log(ctx, "REGIO", "tijdzone: wekkers en planningen opnieuw gezet");
                }
                for (Class<?> w : new Class<?>[]{HomeWidgets.Agenda.class, HomeWidgets.Weather.class, HomeWidgets.Overview.class, HomeWidgets.Park.class}) HomeWidgets.refresh(ctx, w);
            } catch (Throwable t) { App.log(ctx, "REGIO", String.valueOf(t)); }
        }, "regio").start();
    }
    /** Schermafbeeldingen per gevoelig onderdeel (Schermafdruk): {idkopie, stamgegevens, bank}. */
    @JavascriptInterface public String schermafdruk() { return Schermafdruk.json(ctx); }
    @JavascriptInterface public boolean schermafdrukZet(String soort, boolean aan) {
        if (!Schermafdruk.zet(ctx, soort, aan)) return false;
        a.h.post(() -> { if (!a.isDestroyed()) a.applySecure(); });
        return true;
    }
    /** Welk scherm er open is, alleen voor de logregel als de weergave vastloopt (WeergaveBewaking). */
    @JavascriptInterface public void schermNu(String naam) { a.schermNu = naam != null && naam.matches("[a-z0-9-]{1,24}") ? naam : "onbekend"; }


    /** Interface-instellingen (localStorage) bewaren voor Alles back-uppen. */
    @JavascriptInterface public void webStoreSave(String json) {
        if (json == null || json.length() > 300_000) return;
        ctx.getSharedPreferences("webstore", Context.MODE_PRIVATE).edit().putString("all", json).apply();
    }
    /** Na terugzetten: eenmalig de bewaarde interface-instellingen teruggeven. */
    @JavascriptInterface public String webStorePending() {
        android.content.SharedPreferences p = ctx.getSharedPreferences("webstore", Context.MODE_PRIVATE);
        if (!p.getBoolean("pending", false)) return "";
        String r = p.getString("restoreAll", "");
        boolean replace = p.getBoolean("replace", false);
        p.edit().remove("pending").remove("restoreAll").remove("replace").apply();
        // Na terugzetten van alle appgegevens: de interface-instellingen vervangen (niet alleen aanvullen)
        if (replace) try { return new JSONObject(r).put("__replace", "1").toString(); } catch (Exception e) { return ""; }
        return r;
    }
    /** De app-eigen schakelaar: alle meldingen van Tools uit (true) of weer aan. */
    @JavascriptInterface public void notifMute(boolean on) { NotifCenter.setMuted(ctx, on); }
    /**
     * Een bestand uit de app zelf klaarzetten voor de volgende bestandskiezer van een tool (Bron): json = [{bron, id, versie}],
     * kiezer = welke kiezer (BrugDeel.kiezer). Leeg = niets klaarzetten (de kiezer van Android). Een kluisdocument alleen
     * als de kluis nu open is; het wordt nu ingeschreven en pas bij het lezen ontsleuteld. Antwoord: "" of een foutmelding.
     */
    @JavascriptInterface public String bronVolgende(String json, String kiezer) {
        java.util.List<Bron.Bestand> klaar = new java.util.ArrayList<>();
        try {
            Bron.Wacht oud = a.bronWacht; a.bronWacht = null; if (oud != null) Bron.vergeet(oud.bestanden);
            if (json == null || json.isEmpty()) return "";
            int req = a.kiezer(kiezer);
            if (req < 0) return Taal.T("Onbekend bestand");
            java.util.List<Bron.Item> items = Bron.lees(json);
            long nu = android.os.SystemClock.elapsedRealtime();
            for (Bron.Item it : items) {
                if ("kluis".equals(it.bron) && (!PlayPolicy.allows(ctx, "kluis") || !a.kluisOk())) throw new Exception(Taal.T("De kluis is op slot"));
                if ("factuur".equals(it.bron) && !PlayPolicy.allows(ctx, "facturen")) throw new Exception(Taal.T("Onbekend bestand"));
                klaar.add(Bron.inschrijven(ctx, it, nu));
            }
            a.bronWacht = new Bron.Wacht(klaar, req, nu + Bron.GELDIG_MS);
            return "";
        } catch (Exception e) {
            Bron.vergeet(klaar);
            String m = e.getMessage();
            return m != null && (m.equals(Taal.T("De kluis is op slot")) || m.equals(Taal.T("Document niet gevonden")) || m.equals(Taal.T("Onbekend bestand"))
                    || m.equals(Taal.T("Kies een bestand")) || m.equals(Taal.T("Deze factuur staat niet meer in de app"))) ? m : Taal.T("Openen lukt niet");
        }
    }
}
