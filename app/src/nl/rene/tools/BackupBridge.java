package nl.rene.tools;

import nl.rene.kern.Doorwerken;
import nl.rene.kern.Taal;
import nl.rene.kern.Voortgang;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

/** Brugfuncties voor Backups en terugzetten ({@link BrugDeel}). */
public class BackupBridge extends BrugDeel {
    BackupBridge(MainActivity act) { super(act); }

    private static final int REQ_IMPORT = 24, REQ_HERSTEL_TREE = 44;
    /** Wat er met het gekozen bestand moet gebeuren (restorePick, of "archive"), en het gekozen versleutelde archief. */
    private volatile String importKind;
    private volatile Uri pendingArchive;

    @JavascriptInterface public String backupCheckLast() { return Care.prefs(ctx).getString("check", "{}"); }
    @JavascriptInterface public void backupCheckRun() {
        new Thread(App.veilig(() -> a.js("onBackupCheck", AllBackup.controle(ctx).toString())), "backup-check").start();
    }

    @JavascriptInterface public String backupState(boolean full) { return AllBackup.stateJson(ctx, full); }

    // ----- Versleutelen, opruimen, ruimtegebruik -----
    /** Wachtwoord instellen (sleutel afleiden duurt even); uitkomst via onSecure("" of foutmelding). */
    @JavascriptInterface public void backupSetPassword(String pw) {
        new Thread(App.veilig(() -> {
            String r = "";
            try { Secure.setPassword(ctx, pw); AllBackupJob.ensureScheduled(ctx); } // (elke nacht: standaard aan met versleutelen)
            catch (Exception e) { r = e.getMessage() != null ? e.getMessage() : Taal.t(ctx, "Instellen mislukt"); App.log(ctx, "SECURE", "wachtwoord: " + e.getClass().getSimpleName()); }
            a.js("onSecure", JSONObject.quote(r));
        }, () -> a.js("onSecure", JSONObject.quote(Taal.t(ctx, "Instellen mislukt")))), "secure").start();
    }

    /** Versleutelen uit: de privé-onderdelen (assistent, Slaappraat, Check-in) gaan dan ook uit; weer aanzetten vraagt eerst. */
    @JavascriptInterface public void backupEncryptOff() {
        Secure.off(ctx);
        try { AllBackupJob.ensureScheduled(ctx); } catch (Exception ignored) { }
        android.content.SharedPreferences.Editor e = AllBackup.prefs(ctx).edit();
        for (String p : AllBackup.PRIVATE) { e.putBoolean("part_" + p, false); AllBackup.setPlain(ctx, p, false); }
        e.apply();
    }

    @JavascriptInterface public void backupSetRotate(boolean on) {
        // Vastleggen hoeveel er blijven, zodat aanzetten nooit ongemerkt een andere regel kiest
        AllBackup.prefs(ctx).edit().putInt("keep", AllBackup.keep(ctx)).putBoolean("rotate", on).apply();
    }
    /** Hoeveel volledige backups er blijven bij opruimen (0 = de laatste 14 dagen en de nieuwste per maand). */
    @JavascriptInterface public void backupSetKeep(int n) { AllBackup.prefs(ctx).edit().putInt("keep", Rotate.keep(n)).apply(); }

    /** Opruimen (dry = alleen tellen); uitkomst via onRotate({count, bytes} of {error}). */
    @JavascriptInterface public void backupRotate(boolean dry) {
        new Thread(Doorwerken.door("rotate", () -> {
            String r;
            try {
                org.json.JSONObject o = Secure.rotate(ctx, dry).put("dry", dry);
                // Daarna ook de grote bestanden die geen archief meer gebruikt (alleen als er geen backup loopt)
                if (!dry && Secure.on(ctx) && AllBackup.tryBegin()) {
                    Vault.Key k = null;
                    try {
                        k = Secure.key(ctx);
                        org.json.JSONObject g = BlokOpslag.opruimen(ctx, k);
                        o.put("count", o.optInt("count") + g.optInt("count")).put("bytes", o.optLong("bytes") + g.optLong("bytes"));
                        if (g.has("later")) o.put("later", g.get("later"));
                    }
                    catch (Exception e) { App.log(ctx, "BACKUP", "grote bestanden opruimen: " + AppData.safeMsg(e, "mislukt")); }
                    finally { if (k != null) java.util.Arrays.fill(k.key, (byte) 0); AllBackup.end(); }
                }
                r = o.toString();
            }
            catch (Exception e) { r = errJson(e); }
            a.js("onRotate", r);
        }), "rotate").start();
    }

    /** Grote bestanden één keer bewaren aan of uit (Versleuteld/Grote bestanden). */
    @JavascriptInterface public void backupSetBlokken(boolean on) { AllBackup.prefs(ctx).edit().putBoolean("blokken", on).apply(); }

    /** Oude, volledige backups (van vóór de grote bestanden apart) weghalen; dry = tellen. Uitkomst via onOudeBackups. */
    @JavascriptInterface public void backupOudeOpruimen(boolean dry) {
        new Thread(Doorwerken.door("oude-backups", App.veilig(() -> {
            String r;
            if (!AllBackup.tryBegin()) r = "{\"error\":" + JSONObject.quote(Taal.t(ctx, "Er loopt een backup; probeer het straks opnieuw")) + "}";
            else try {
                org.json.JSONObject o = BlokOpslag.oudeArchieven(ctx, dry).put("dry", dry);
                if (!dry) AllBackup.prefs(ctx).edit().putString("oud", BlokOpslag.oudeArchieven(ctx, true).put("t", System.currentTimeMillis()).toString()).apply();
                r = o.toString();
            } catch (Exception e) { r = errJson(e); }
            finally { AllBackup.end(); }
            a.js("onOudeBackups", r);
        })), "oude-backups").start();
    }

    @JavascriptInterface public void backupSpace() {
        new Thread(App.veilig(() -> {
            String r;
            try { r = Secure.space(ctx).toString(); }
            catch (Exception e) { r = errJson(e); }
            a.js("onSpace", r);
        }), "space").start();
    }

    /** Versleutelde backup openen: eerst kiezen (onArchivePicked), dan openen met of zonder wachtwoord (onArchive). */
    @JavascriptInterface public void archivePick() {
        importKind = "archive";
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { a.startActivityForResult(i, REQ_IMPORT); }
            catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Bestandskiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }

    @JavascriptInterface public void archiveOpen(String pw) {
        final Uri u = pendingArchive;
        new Thread(Doorwerken.door("archive", App.veilig(() -> {
            String r;
            try { r = Secure.open(ctx, u, pw).toString(); }
            catch (Exception e) { r = errJson(e); }
            a.js("onArchive", r);
        })), "archive").start();
    }

    /** Contacten of notities uit het geopende archief: daarna hetzelfde overzicht als bij gewoon terugzetten. */
    @JavascriptInterface public void archiveRestore(String kind, String entry) {
        if (!java.util.Arrays.asList("contacts", "notes", "launcher", "settings", "tooldata", "transcripts", "music", "ai", "sleep", "checkin").contains(kind)) return;
        new Thread(Doorwerken.door("archive-restore", () -> {
            String r;
            try {
                if (HerstelLos.BUSY.get()) throw new Exception("Er wordt al teruggezet; even geduld");
                String text = Secure.readEntry(ctx, entry);
                // Slaappraat: het geluid komt ook uit het archief (nu, want daarna is de sleutel weg)
                r = ("sleep".equals(kind) ? Restore.previewSleepArchive(ctx, text) : Restore.previewText(ctx, kind, text)).toString();
            }
            catch (OutOfMemoryError e) { r = "{\"error\":\"Dit onderdeel is te groot voor deze telefoon\"}"; }
            catch (Exception e) { r = errJson(e); }
            catch (Throwable e) { r = "{\"error\":\"Terugzetten mislukt\"}"; }
            finally { Secure.forget(); pendingArchive = null; } // sleutel niet langer in het geheugen dan nodig
            a.js("onRestorePreview", r);
        }), "archive-restore").start();
    }

    @JavascriptInterface public void archiveUnpack() {
        new Thread(Doorwerken.door("archive-unpack", App.veilig(() -> {
            String r;
            try {
                int n = Secure.unpack(ctx);
                r = Secure.ontbrak == 0 ? "ok:" + n : Taal.fill(Taal.t(ctx, "{n} bestanden uitgepakt naar Uitgepakt/; {m} grote bestanden ontbraken of waren beschadigd"), "n", n, "m", Secure.ontbrak);
            }
            catch (Exception e) { r = e.getMessage() != null ? e.getMessage() : "Uitpakken mislukt"; App.log(ctx, "SECURE", "uitpakken: " + e.getClass().getSimpleName()); }
            finally { Secure.forget(); pendingArchive = null; }
            a.js("onArchiveUnpacked", JSONObject.quote(r));
        })), "archive-unpack").start();
    }

    @JavascriptInterface public void archiveClose() {
        Secure.forget(); pendingArchive = null;
        new Thread(() -> { try { AiSleepBackup.cancelStaged(ctx); } catch (Throwable ignored) { } }, "archive-close").start();
    }

    // ----- Gegevens terugzetten na herinstallatie -----

    /** {state, pending, after, hasData}: nieuwe installatie (welkom), of net teruggezet (lijstje). */
    @JavascriptInterface public String herstelState() {
        try {
            String st = Herstel.state(ctx);
            String bl = Herstel.blocked(ctx);
            return new JSONObject().put("state", st).put("pending", Herstel.NEW.equals(st)).put("after", Herstel.showList(ctx))
                    .put("dest", DoelMap.destUri(ctx) != null).put("hasData", AppBackup.hasLocalData(ctx)).put("blocked", bl == null ? "" : bl).toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void herstelSkip() {
        if (Herstel.NEW.equals(Herstel.state(ctx))) Herstel.setState(ctx, Herstel.SKIPPED);
        AllBackupJob.ensureScheduled(ctx);
    }

    /** De oude backup-map kiezen (wordt ook weer de backup-map); daarna onHerstelFolder. */
    @JavascriptInterface public void herstelPickFolder() {
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            try { a.startActivityForResult(i, REQ_HERSTEL_TREE); }
            catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Mappenkiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Versleutelde backups in de backup-map; uitkomst via onHerstelScan. */
    @JavascriptInterface public void herstelScan() {
        new Thread(Doorwerken.door("herstel-scan", () -> {
            String r;
            try { r = Herstel.scan(ctx).toString(); } catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(DoelMap.folderMsg(ctx, e instanceof Exception ? (Exception) e : new Exception("Map niet te lezen"))) + "}"; }
            a.js("onHerstelScan", r);
        }), "herstel-scan").start();
    }

    // ----- Backup-map controleren en opruimen -----

    @JavascriptInterface public String backupMapState() { return BackupMap.stateJson(ctx); }

    @JavascriptInterface public void backupMapAuto(boolean on) { BackupMap.prefs(ctx).edit().putBoolean("auto", on).apply(); }

    @JavascriptInterface public void backupMapStop() { BackupMap.stop = true; }

    /** Controleren (repair false) of opruimen (true); uitkomst via onBackupMap. */
    @JavascriptInterface public void backupMapRun(boolean repair) {
        // Doorwerken: ook met het scherm uit gaat het door (anders legt Android de app stil en stopt het halverwege)
        new Thread(Doorwerken.door("backupmap", () -> {
            String r;
            try { r = BackupMap.run(ctx, repair, false).toString(); }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(e instanceof Exception && DoelMap.accessErr((Exception) e) ? DoelMap.folderMsg(ctx, (Exception) e) : AppData.safeMsg(e, "Controleren mislukt")) + "}"; }
            a.js("onBackupMap", r);
        }), "backupmap").start();
    }

    /** Alle gewone onderdelen in de backup-map opzoeken en tellen wat er nieuw is (er verandert niets); uitkomst via onHerstelLosScan. */
    @JavascriptInterface public void herstelLosScan() {
        new Thread(() -> {
            String r;
            try { r = HerstelLos.scan(ctx).toString(); }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(e instanceof Exception && DoelMap.accessErr((Exception) e) ? DoelMap.folderMsg(ctx, (Exception) e) : AppData.safeMsg(e, "Map niet te lezen")) + "}"; }
            a.js("onHerstelLosScan", r);
        }, "herstel-los-scan").start();
    }

    /** Alles uit de gewone onderdelen terugzetten (alleen wat ontbreekt); voortgang via onHerstelLosStep, uitkomst via onHerstelLosDone. */
    @JavascriptInterface public void herstelLosApply() {
        new Thread(Doorwerken.door("herstel-los", () -> {
            String r;
            try {
                r = HerstelLos.apply(ctx, (kind, done, total) -> a.js("onHerstelLosStep", JSONObject.quote(kind + "," + done + "," + total))).toString();
            }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(AppData.safeMsg(e, "Terugzetten mislukt")) + "}"; }
            a.js("onHerstelLosDone", r);
        }), "herstel-los").start();
    }

    /** Backup openen, helemaal controleren en klaarzetten (er verandert nog niets); voortgang via onHerstelProgress, uitkomst via onHerstelOpened. */
    @JavascriptInterface public void herstelOpen(String name, String pw) {
        new Thread(Doorwerken.door("herstel-open", () -> {
            String r;
            try {
                final long[] last = {0};
                r = Herstel.open(ctx, name, pw, (done, total, step) -> {
                    long now = System.currentTimeMillis();
                    if (now - last[0] < 400) return;
                    last[0] = now;
                    a.js("onHerstelProgress", JSONObject.quote(done + "," + total + "," + step));
                }).toString();
            }
            catch (OutOfMemoryError e) { r = "{\"error\":\"Te weinig geheugen om deze backup te openen\"}"; }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(AppData.safeMsg(e, "Openen mislukt: de backup is niet te lezen")) + "}"; }
            a.js("onHerstelOpened", r);
        }), "herstel-open").start();
    }

    /** Losse onderdelen uit een backup zonder appgegevens (de bestaande manier, alleen toevoegen). */
    @JavascriptInterface public void herstelOldArchive(String name, String pw) {
        new Thread(() -> {
            String r;
            try { Uri u = Herstel.archiveUri(ctx, name); pendingArchive = u; r = Secure.open(ctx, u, pw).toString(); }
            catch (Throwable e) { r = "{\"error\":" + JSONObject.quote(AppData.safeMsg(e, "Openen mislukt: de backup is niet te lezen")) + "}"; }
            a.js("onArchive", r);
        }, "herstel-old").start();
    }

    /** Alles terugzetten (vervangt wat er staat) en de app opnieuw starten; bij een fout onHerstelDone(melding). */
    @JavascriptInterface public void herstelApply() {
        new Thread(Doorwerken.door("herstel-apply", () -> {
            String r = Herstel.busyReason();
            boolean restart = false;
            if (r != null) { a.js("onHerstelDone", JSONObject.quote(r)); return; }
            r = "";
            if (!AllBackup.tryBegin()) r = "Er loopt een backup; probeer het zo opnieuw";
            else try { String w = AppBackup.apply(ctx); restart = true; if (!w.isEmpty()) a.js("toast", JSONObject.quote(w)); }
            catch (Throwable e) { r = AppData.safeMsg(e, "Terugzetten mislukt; er is niets veranderd"); App.log(ctx, "HERSTEL", "terugzetten: " + r); }
            finally { AllBackup.running.set(false); AllBackup.busy = false; } // (hoort bij de try: alleen na een gelukte tryBegin)
            a.js("onHerstelDone", JSONObject.quote(r));
            if (restart) a.h.postDelayed(() -> Herstel.restart(a), 1200);
        }), "herstel-apply").start();
    }

    @JavascriptInterface public void herstelCancel() {
        new Thread(() -> { try { AppBackup.cancel(ctx); } catch (Throwable ignored) { } }, "herstel-cancel").start();
    }

    /** Wat je na terugzetten opnieuw moet toestaan (en de modellen die weer binnenkomen). */
    @JavascriptInterface public String herstelChecklist() {
        try { return Herstel.checklist(ctx).toString(); } catch (Throwable e) { return "{\"items\":[]}"; }
    }

    @JavascriptInterface public void herstelChecklistDone() { Herstel.checklistDone(ctx); }

    /** Na terugzetten zonder backup-sleutel: bewust zonder versleutelen verder (na de vraag in de interface). */
    @JavascriptInterface public void herstelPlainOk() { Herstel.plainOk(ctx); }

    /** Een knop in het lijstje: de juiste instelling van Android openen. */
    @JavascriptInterface public void herstelFix(String id) {
        if (id == null) return;
        switch (id) {
            case "battery": Rechten.accu(a); return;
            case "exact": Rechten.exacteWekker(a); return;
            case "a11y": Rechten.toegankelijkheid(a); return;
            case "home": Rechten.startscherm(a); return;
            case "overlay":
                a.h.post(() -> { try { a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.getPackageName()))); } catch (Exception e) { a.openAppSettings(); } });
                return;
            default: Rechten.vraag(a, id);
        }
    }

    @JavascriptInterface public void backupSetPart(String part, boolean on) {
        if ("sleepAudio".equals(part)) { AllBackup.prefs(ctx).edit().putBoolean("sleep_audio", on).apply(); return; }
        // Toestemming voor onversleuteld (alleen na "Onversleuteld meenemen?"); uitvinken trekt hem weer in
        if (part != null && part.startsWith("plain:") && AllBackup.priv(part.substring(6))) { AllBackup.setPlain(ctx, part.substring(6), on); return; }
        if (!on && AllBackup.priv(part)) AllBackup.setPlain(ctx, part, false);
        for (String p : AllBackup.PARTS) if (p.equals(part)) AllBackup.prefs(ctx).edit().putBoolean("part_" + p, on).apply();
    }

    @JavascriptInterface public void backupSetAuto(boolean auto, boolean charging) {
        AllBackup.prefs(ctx).edit().putBoolean("auto", auto).putBoolean("charging", charging).apply();
        AllBackupJob.schedule(ctx, 0);
    }

    /** Start alles nu; met withWa ook de WhatsApp-backup (die loopt in zijn eigen service). */
    @JavascriptInterface public String backupStart(boolean withWa) {
        if (DoelMap.destUri(ctx) == null) return "Kies eerst een backup-map";
        if (!AllBackup.tryBegin()) return "Er loopt al een backup";
        new Thread(Doorwerken.door("allbackup", App.veilig(() -> {
            org.json.JSONObject r = AllBackup.run(ctx, false);
            a.js("onBackupDone", r.toString());
        })), "allbackup").start();
        if (withWa) {
            String w = WaBackupService.start(ctx, "all", WaBackup.ALL);
            if (!w.isEmpty()) return "WhatsApp: " + w;
        }
        return "";
    }

    /** Kies een backupbestand om terug te zetten (contacts = vCard, notes = notities.json). */
    @JavascriptInterface public void restorePick(String kind) {
        if (!java.util.Arrays.asList("contacts", "notes", "launcher", "settings", "tooldata", "transcripts", "music", "route", "ai", "sleep", "checkin").contains(kind)) return;
        importKind = kind;
        a.h.post(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            if ("contacts".equals(kind)) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/x-vcard", "text/vcard", "text/directory", "application/octet-stream", "text/plain"});
            else if ("route".equals(kind)) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/gpx+xml", "application/xml", "text/xml", "application/octet-stream"});
            else i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "application/octet-stream", "text/plain"});
            try { a.startActivityForResult(i, REQ_IMPORT); }
            catch (ActivityNotFoundException e) { Toast.makeText(a, Taal.tx(a, "Bestandskiezer niet beschikbaar"), Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Overzicht van terugzetten weggetikt: niets meer klaar laten staan (en ontsleuteld geluid uit de cache weg). */
    @JavascriptInterface public void restoreCancel() {
        Restore.clear();
        CheckinStore.cancel();
        new Thread(() -> { try { AiSleepBackup.cancel(ctx); } catch (Throwable ignored) { } }, "restore-cancel").start();
    }

    /** Terugzetten op de achtergrond; uitkomst via window.onRestoreDone("ok:N" of foutmelding). */
    @JavascriptInterface public String restoreApply() {
        if (HerstelLos.BUSY.get()) return "Er wordt al teruggezet; even geduld";
        if ("contacts".equals(Restore.pendingKind) && ctx.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return "Geef eerst toestemming om contacten te wijzigen";
        new Thread(Doorwerken.door("restore", () -> {
            String r;
            try { r = "ok:" + Restore.apply(ctx); }
            catch (Throwable e) { r = e instanceof OutOfMemoryError ? "Bestand is te groot voor deze telefoon" : e.getMessage() != null ? e.getMessage() : "Terugzetten mislukt"; }
            a.js("onRestoreDone", JSONObject.quote(r));
        }), "restore").start();
        return "";
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req == REQ_HERSTEL_TREE) {
            DoelMap.gekozen(a, gekozen(res, data));
            a.js("onHerstelFolder", "");
            return true;
        }
        if (req == REQ_IMPORT) {
            final String kind = importKind;
            if (res != Activity.RESULT_OK || data == null || data.getData() == null || kind == null) return true;
            final Uri u = data.getData();
            if ("archive".equals(kind)) { pendingArchive = u; Secure.forget(); a.js("onArchivePicked", ""); return true; }
            new Thread(Doorwerken.door("restore-preview", () -> {
                String r;
                try (Voortgang v = Voortgang.van(a, "terugzetten", 1)) {
                    if (HerstelLos.BUSY.get()) throw new Exception("Er wordt al teruggezet; even geduld");
                    v.stap("verwerken", 0, 0);
                    r = Restore.preview(ctx, kind, u).toString();
                }
                catch (Throwable e) {
                    try { r = new JSONObject().put("error", e.getMessage() == null ? "Bestand niet te lezen" : e.getMessage()).toString(); }
                    catch (Exception e2) { r = "{\"error\":\"Bestand niet te lezen\"}"; }
                }
                a.js("onRestorePreview", r);
            }), "restore-preview").start();
            return true;
        }
        return false;
    }
}
