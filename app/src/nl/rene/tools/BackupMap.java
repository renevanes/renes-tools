package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Onderhoud van de backup-map: controleert de hele map en ruimt op wat er niet hoort.
 * - Mappen met dezelfde naam (kan op Google Drive): samengevoegd tot één map; de lege komt weg.
 * - Bestanden met dezelfde naam: dezelfde inhoud → één blijft; andere inhoud → de nieuwste houdt de naam, de andere
 *   blijft als naam~jjjjmmdd (zoals de app oude versies al bewaart). Er gaat nooit iets weg wat nergens anders staat.
 * - Achtergebleven tijdelijke bestanden van een afgebroken backup (ouder dan een dag): weg, of terug op hun plek.
 * - Mappen die geen enkel onderdeel van de app maakt: alleen gemeld, nooit aangeraakt.
 * Draait op verzoek (Alles back-uppen → Backup-map controleren), eenmalig na de update en elke nacht na de backup.
 * Nieuw onderdeel dat in de backup-map schrijft = ook een regel in {@link #KNOWN} (BackupMapTest bewaakt dat).
 */
final class BackupMap {

    private BackupMap() { }

    static final String MARKER = "backup-map.json", FORMAT = "renes-tools-backup-map";
    /** Indeling van de backup-map. Verandert de indeling ooit, dan hier omhoog en in {@link #migrate} het overzetten. */
    static final int VERSION = 1;

    /** Alle mappen die de app bovenin de backup-map maakt: naam → onderdeel. */
    static final String[][] KNOWN = {
            {WaBackup.BACKUP_DIR, "WhatsApp backup"},
            {Sms.DIR, "SMS backup"},
            {Calls.DIR, "Oproepen"},
            {NotificationHistory.DIR, "Meldingsgeschiedenis"},
            {Contacts.DIR, "Contacten"},
            {Notes.DIR, "Notities"},
            {LauncherBackup.DIR, "Startscherm"},
            {Transcribe.DIR, "Uitgeschreven gesprekken"},
            {"Muziek", "Herkende muziek"},
            {SettingsBackup.DIR, "Instellingen"},
            {ToolData.DIR, "Toolgegevens"},
            {SettingsBackup.ROUTES_DIR, "Routes"},
            {AiSleepBackup.AI_DIR, "Assistent"},
            {AiSleepBackup.SLEEP_DIR, "Slaappraat"},
            {CheckinStore.DIR, "Check-in"},
            {"Kluis", "Kluis"},
            {"Authenticator", "Authenticator (herstelbestand)"},
            {Secure.DIR, "Versleutelde backups"},
            {"Uitgepakt", "Uitgepakte versleutelde backups"},
            {Spotify.DIR, "Spotify"},
            {Facturen.MAP, "Facturen"},
            {"PDF", "PDF"},
            {"Radio", "Radio (bewaarde fragmenten)"},
            {"Ritten", "Mijn auto (ritten)"},
            {"Gespreksopnames", "Gespreksopnames"},
    };

    static boolean known(String top) { for (String[] k : KNOWN) if (k[0].equals(top)) return true; return false; }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("backupmap", Context.MODE_PRIVATE); }

    /** Hoe ver het vanzelf opruimen is (al nagelopen mappen, laatste eenmalige poging): apart, niet in backups, niet bij het opstarten geladen. */
    static SharedPreferences voortgang(Context c) { return c.getSharedPreferences("backupmap_voortgang", Context.MODE_PRIVATE); }

    /** Elke nacht vanzelf opruimen (standaard aan). */
    static boolean auto(Context c) { return prefs(c).getBoolean("auto", true); }

    static final java.util.concurrent.atomic.AtomicBoolean RUNNING = new java.util.concurrent.atomic.AtomicBoolean(false);
    static volatile boolean stop = false;
    static volatile String current = "";

    static final long TEMP_AGE = 2L * 24 * 60 * 60 * 1000; // zoals Versleutelen: pas na twee dagen
    static final long HASH_MAX = 32L * 1024 * 1024;
    static final int MAX_ITEMS = 300, MAX_DEPTH = 14;

    /** Tijdelijke namen van de backup (in WaBackup, Sms, Secure, AiSleepBackup). */
    static boolean temp(String name) { return name.endsWith(".rt-tmp") || name.endsWith(".rt-part") || name.endsWith(".rtb.part"); }

    /** Iets anders schrijft nu in de backup-map? Dan wachten (opruimen kan anders iets half verplaatsen). */
    static String busy() {
        if (AllBackup.busy) return Taal.T("Er loopt een backup");
        if (WaBackup.busy) return Taal.T("De WhatsApp-backup loopt");
        if (Spotify.BUSY.get()) return Taal.T("De Spotify-backup loopt");
        if (FacturenRun.LOPEND.get() != null) return Taal.T("Er worden facturen opgehaald");
        if (HerstelLos.BUSY.get()) return Taal.T("Er wordt teruggezet");
        return null;
    }

    /** Zoals busy(), maar zonder onze eigen vlag (tijdens het opruimen staat AllBackup.busy voor ons aan). */
    static String busyOther() {
        if (WaBackup.busy) return "wa";
        if (Spotify.BUSY.get()) return "spotify";
        if (FacturenRun.LOPEND.get() != null) return "facturen";
        if (HerstelLos.BUSY.get()) return "herstel";
        return null;
    }

    /** Uitkomst. */
    static final class Report {
        int dirs, files, dupDirs, dupFiles, temps, merged, removed, renamed, cleaned, errors, overgeslagen;
        boolean repair, stopped, taak; // taak: binnen de nachtelijke taak (die Android kan stoppen)
        final JSONArray items = new JSONArray(), unknown = new JSONArray();
        long t = System.currentTimeMillis();
        /** Waarom het misging, in vaste woorden (voor het foutlogboek): reden → aantal. */
        final Map<String, Integer> redenen = new TreeMap<>();
        /** Waarom het stopte ("tijd op" of "gestopt") en in welke eigen map bovenin (vaste naam uit KNOWN). */
        String stopReden = "", stopMap = "";
        /** Mappen die deze ronde (over meer keren heen) al helemaal nagelopen zijn: de volgende keer overslaan. */
        Set<String> klaar = new HashSet<>();
        /** Sinds wanneer deze ronde loopt; vol = er past niets meer bij (de volgende keer weer vooraan). */
        long klaarSinds;
        boolean vol;
        /** Na afgeronde mappen: de voortgang bewaren (stopt Android de app, dan gaat de volgende keer verder). */
        Runnable bewaar;
        private int nietBewaard;
        private long bewaardOp;

        /** Een map is helemaal nagelopen. Bewaart de voortgang hooguit eens per 20 mappen of 15 seconden. */
        void mapKlaar(String p) {
            if (!klaarErbij(klaar, p)) { vol = true; return; }
            vol = false; // een bovenliggende map maakte weer ruimte
            long nu = System.currentTimeMillis();
            if (bewaar != null && (++nietBewaard >= 20 || nu - bewaardOp >= 15_000L)) { bewaar.run(); nietBewaard = 0; bewaardOp = nu; }
        }

        void fout(String waarom) { errors++; Integer n = redenen.get(waarom); redenen.put(waarom, n == null ? 1 : n + 1); }

        /** Eén regel voor het foutlogboek: aantallen en vaste woorden, nooit namen van bestanden of mappen van Rene. */
        String regel() {
            StringBuilder b = new StringBuilder("backup-map ").append(repair ? "opgeruimd" : "gecontroleerd").append(": ")
                    .append(problems()).append(" punten, ").append(errors).append(" fouten");
            if (!redenen.isEmpty()) {
                b.append(" (");
                boolean eerst = true;
                for (Map.Entry<String, Integer> e : redenen.entrySet()) { b.append(eerst ? "" : ", ").append(e.getValue()).append(' ').append(e.getKey()); eerst = false; }
                b.append(')');
            }
            if (overgeslagen > 0) b.append(", ").append(overgeslagen).append(" mappen al eerder nagelopen");
            if (stopped) b.append(", nog niet af (").append(stopReden.isEmpty() ? "tijd op of gestopt" : stopReden)
                    .append(stopMap.isEmpty() ? "" : ", in " + stopMap).append(')');
            return b.toString();
        }

        void item(String path, String what, boolean done) {
            if (items.length() >= MAX_ITEMS) return;
            try { items.put(new JSONObject().put("path", path).put("what", what).put("done", done)); } catch (Exception ignored) { }
        }

        int problems() { return dupDirs + dupFiles + temps; }

        JSONObject json() throws Exception {
            return new JSONObject().put("t", t).put("repair", repair).put("stopped", stopped).put("dirs", dirs).put("files", files).put("overgeslagen", overgeslagen)
                    .put("dupDirs", dupDirs).put("dupFiles", dupFiles).put("temps", temps).put("merged", merged).put("removed", removed)
                    .put("renamed", renamed).put("cleaned", cleaned).put("errors", errors).put("problems", problems())
                    .put("items", items).put("unknown", unknown);
        }
    }

    /** Controleren (repair = false: alleen kijken) of opruimen. */
    static JSONObject run(Context c, boolean repair, boolean auto) throws Exception { return run(c, repair, auto, 0); }

    /** Zelfde, maar uiterlijk klaar om tot (System.currentTimeMillis; 0 = de gewone tijd): binnen de tijd die Android de nachtelijke taak geeft. */
    static JSONObject run(Context c, boolean repair, boolean auto, long tot) throws Exception {
        Uri tree = DoelMap.destUri(c);
        if (tree == null) throw new Exception("Kies eerst een backup-map");
        if (!RUNNING.compareAndSet(false, true)) throw new Exception(Taal.T("De backup-map wordt al gecontroleerd"));
        boolean began = false, gezet = false;
        DoelMap.Dest dest = null;
        stop = false;
        try {
            if (repair) {
                if (busy() != null) throw new Exception(Taal.T("Er loopt nu iets anders in de backup-map; opruimen kan zo meteen"));
                if (!AllBackup.tryBegin()) throw new Exception(Taal.T("Er loopt nu iets anders in de backup-map; opruimen kan zo meteen"));
                began = true;
            }
            Report r = new Report();
            r.repair = repair;
            r.taak = tot > 0;
            // Vanzelf opruimen gaat verder waar de vorige keer stopte; een controle of opruimen met de hand loopt alles na
            // (wat Rene ziet bij een controle moet opruimen ook echt aanpakken)
            final String map = tree.toString();
            if (repair && auto) {
                long nu = System.currentTimeMillis();
                String oud = voortgang(c).getString("klaar", null);
                r.klaar = klaarLees(oud, map, nu);
                r.klaarSinds = r.klaar.isEmpty() ? nu : klaarSinds(oud, nu);
                final Report rr = r;
                r.bewaar = () -> voortgang(c).edit().putString("klaar", klaarJson(rr.klaar, map, rr.klaarSinds)).apply();
            }
            long deadline = System.currentTimeMillis() + (auto ? 15 : 60) * 60_000L;
            if (tot > 0) deadline = Math.min(deadline, tot);
            // Merkje zolang het loopt: stopt Android de app halverwege, dan staat dat de volgende keer in het logboek
            if (repair) {
                if (prefs(c).getLong("bezig", 0) > 0) App.log(c, "BACKUP", "backup-map opruimen vorige keer niet afgemaakt (app gestopt)");
                gezet = prefs(c).edit().putLong("bezig", System.currentTimeMillis()).commit();
            }
            dest = new DoelMap.Dest(c.getContentResolver(), tree);
            DoelMap.DestDir root = dest.root();
            walk(dest, root, "", 0, r, repair, deadline);
            for (Map.Entry<String, DoelMap.Child> e : root.kids.entrySet())
                if (e.getValue().dir && !known(e.getKey())) r.unknown.put(e.getKey());
            if (repair && !r.stopped) {
                migrate(c, dest, root, r);
                writeMarker(dest, root, r);
            }
            JSONObject o = r.json();
            SharedPreferences.Editor e = prefs(c).edit().putString("last", o.toString());
            // Helemaal nagelopen (ook met fouten: die probeert de nachtelijke ronde opnieuw): eenmalig is klaar, en de
            // volgende ronde begint weer vooraan
            String af = afloop(repair, auto, r.stopped, r.vol);
            if (repair && !r.stopped) e.putInt("doneVersion", VERSION);
            e.apply();
            if (af.equals("vooraan")) voortgang(c).edit().remove("klaar").apply();
            else if (af.equals("bewaar")) voortgang(c).edit().putString("klaar", klaarJson(r.klaar, map, r.klaarSinds)).apply();
            App.log(c, "BACKUP", r.regel());
            if (auto && repair) notifyChanged(c, r);
            return o;
        } finally {
            if (dest != null) dest.sluit();
            if (gezet) prefs(c).edit().remove("bezig").apply();
            current = "";
            stop = false; // een Stop geldt alleen voor deze keer
            if (began) { AllBackup.running.set(false); AllBackup.busy = false; }
            RUNNING.set(false);
        }
    }

    static boolean halt(Report r, long deadline) {
        if (r.stopped) return true;
        // AllBackup.stop telt alleen bij opruimen (dan zette tryBegin hem net terug); bij alleen controleren kan hij van een vorige nacht zijn
        boolean gestopt = stop || (r.repair && AllBackup.stop) || (r.taak && AllBackupJob.gestopt);
        if (gestopt || System.currentTimeMillis() > deadline) {
            r.stopped = true;
            r.stopReden = gestopt ? "gestopt" : "tijd op";
            r.stopMap = bovenMap(current);
            return true;
        }
        return false;
    }

    static final String MAPPEN_APP = "mappen-app gestopt";

    /** Na een fout: stopte de mappen-app, dan lukt de rest ook niet. De ronde telt dan als niet af en gaat de volgende keer verder. */
    static void bronWeg(DoelMap.Dest dest, Report r) {
        if (r.stopped || !dest.weg()) return;
        r.stopped = true;
        r.stopReden = MAPPEN_APP;
        r.stopMap = bovenMap(current);
    }

    /** De eigen map bovenin waar een pad in ligt (vaste naam uit KNOWN), of "" (nooit een naam van Rene). */
    static String bovenMap(String path) {
        if (path == null || path.isEmpty()) return "";
        int i = path.indexOf('/');
        String top = i < 0 ? path : path.substring(0, i);
        return known(top) ? top : "";
    }

    /**
     * Waarom iets niet lukte, in vaste woorden (de meldingen zelf kunnen een bestandsnaam bevatten). Zuiver.
     */
    static String soort(Throwable e) {
        if (e == null) return "onbekend";
        String m = String.valueOf(e.getMessage());
        if (m.startsWith("Verwijderen geweigerd")) return "verwijderen geweigerd";
        if (m.startsWith("Hernoemen lukt niet") || m.equals("hernoemen")) return "hernoemen lukt niet";
        if (m.startsWith("Kopie onvolledig")) return "kopie onvolledig";
        if (m.startsWith("Kopiëren lukt niet")) return "kopiëren lukt niet";
        if (m.startsWith("Map maken lukt niet")) return "map maken lukt niet";
        if (m.contains("nog aan het laden")) return "map laadt nog";
        if (m.startsWith("Kies eerst een backup-map")) return "geen backup-map";
        if (m.startsWith("De backup-map wordt al gecontroleerd")) return "loopt al";
        if (m.startsWith("Er loopt nu iets anders")) return "iets anders loopt";
        if (e instanceof MapBron.Gestopt) return MAPPEN_APP;
        if (e instanceof SecurityException) return "geen toegang";
        if (e instanceof java.io.FileNotFoundException) return "niet gevonden";
        if (e instanceof UnsupportedOperationException) return "niet ondersteund";
        if (e instanceof java.io.IOException) return "verbinding of opslag";
        String n = e.getClass().getSimpleName();
        return n.isEmpty() ? "onbekend" : n;
    }

    /** Logregel als opruimen niet kon beginnen: iets anders loopt of geen map = gewoon; de rest is mislukt (een probleem). Zuiver. */
    static String nietBegonnen(String wat, Throwable t) {
        String w = soort(t);
        boolean gewoon = w.equals("loopt al") || w.equals("iets anders loopt") || w.equals("geen backup-map");
        return wat + (gewoon ? " niet begonnen: " : " mislukt: ") + w;
    }

    /** Hoeveel nagelopen mappen hij hooguit onthoudt (daarna begint de ronde weer vooraan). */
    static final int MAX_KLAAR = 5000;

    /** Na zoveel dagen begint een ronde die maar niet afkomt toch weer vooraan (anders worden mappen nooit meer nagelopen). */
    static final long KLAAR_MAX_MS = 7L * 24 * 3_600_000L;

    /**
     * De al nagelopen mappen, alleen als ze bij deze backup-map horen (een andere gekozen map begint vooraan) en de ronde
     * niet te oud is. Zuiver.
     */
    static Set<String> klaarLees(String json, String map, long nu) {
        Set<String> s = new HashSet<>();
        if (json == null || json.isEmpty()) return s;
        try {
            JSONObject o = new JSONObject(json);
            long sinds = o.optLong("sinds", 0);
            if (!String.valueOf(map).equals(o.optString("map")) || sinds <= 0 || sinds > nu || nu - sinds > KLAAR_MAX_MS) return s;
            JSONArray a = o.getJSONArray("paden");
            for (int i = 0; i < a.length() && i < MAX_KLAAR; i++) s.add(a.getString(i));
        } catch (Exception ignored) { s.clear(); }
        return s;
    }

    static long klaarSinds(String json, long nu) {
        try { long v = new JSONObject(json).optLong("sinds", nu); return v > 0 && v <= nu ? v : nu; } catch (Exception e) { return nu; }
    }

    static String klaarJson(Set<String> s, String map, long sinds) {
        JSONArray a = new JSONArray();
        for (String p : s) { if (a.length() >= MAX_KLAAR) break; a.put(p); }
        try { return new JSONObject().put("map", String.valueOf(map)).put("sinds", sinds).put("paden", a).toString(); } catch (Exception e) { return "{}"; }
    }

    /**
     * Map p is helemaal nagelopen: erbij, en wat eronder lag eruit (p dekt dat al), zodat alleen de grens blijft.
     * false als er niets meer bij past. Zuiver.
     */
    static boolean klaarErbij(Set<String> s, String p) {
        String onder = p + "/";
        s.removeIf(x -> x.startsWith(onder));
        if (s.contains(p)) return true;
        if (s.size() >= MAX_KLAAR) return false;
        s.add(p);
        return true;
    }

    /**
     * Wat er na een ronde met de voortgang gebeurt: "vooraan" (af, of vol: de volgende keer vooraan), "bewaar" (vanzelf
     * opruimen kwam niet af: de volgende keer verder) of "niets" (controleren, of met de hand: laat de voortgang van het
     * vanzelf opruimen staan). Met de hand helemaal opgeruimd telt wel als af. Zuiver.
     */
    static String afloop(boolean repair, boolean auto, boolean stopped, boolean vol) {
        if (!repair) return "niets";
        if (!stopped) return "vooraan";
        if (!auto) return "niets";
        return vol ? "vooraan" : "bewaar";
    }

    static Uri doc(DoelMap.Dest dest, String id) { return DocumentsContract.buildDocumentUriUsingTree(dest.tree, id); }

    static DoelMap.DestDir sub(DoelMap.Dest dest, DoelMap.Child ch, String path) throws Exception {
        return sub(dest, ch, path, false);
    }

    private static DoelMap.DestDir sub(DoelMap.Dest dest, DoelMap.Child ch, String path, boolean auto) throws Exception {
        DoelMap.DestDir d = new DoelMap.DestDir();
        d.uri = doc(dest, ch.docId);
        d.path = path;
        // Een gewone automatische scan houdt tijd over voor andere mappen. Een onvolledige lijst wordt altijd geweigerd.
        if (auto) dest.list(d, 4); else dest.list(d);
        return d;
    }

    static String join(String a, String b) { return a.isEmpty() ? b : a + "/" + b; }

    /** Bovenin de backup-map alleen wat van de app is: eigen mappen en eigen bestanden. De rest wordt nooit aangeraakt. */
    static boolean ours(String path, String name) { return !path.isEmpty() || known(name) || MARKER.equals(name); }

    /** Een map loopt hij na (d is al ingelezen, door root() of sub()). */
    static void walk(DoelMap.Dest dest, DoelMap.DestDir d, String path, int depth, Report r, boolean repair, long deadline) throws Exception {
        if (halt(r, deadline) || depth > MAX_DEPTH) return;
        current = path;
        // 1. Dubbele namen
        boolean changed = false;
        for (Map.Entry<String, List<DoelMap.Child>> e : new ArrayList<>(d.dups.entrySet())) {
            String name = e.getKey(), p = join(path, name);
            if (!ours(path, name)) continue;
            DoelMap.Child keep = d.kids.get(name);
            for (DoelMap.Child x : e.getValue()) {
                if (x.docId.equals(keep.docId)) continue;
                if (halt(r, deadline)) return;
                try {
                    if (keep.dir && x.dir) {
                        r.dupDirs++;
                        boolean merged = false;
                        if (repair) {
                            DoelMap.FOLDER_LOCK.lock(); // niemand maakt intussen mappen in wat we samenvoegen
                            try { merged = mergeDir(dest, sub(dest, keep, p), x, p, r, deadline); if (merged) r.merged++; }
                            finally { DoelMap.FOLDER_LOCK.unlock(); }
                            changed = true;
                        }
                        r.item(p, Taal.T("Dubbele map"), merged);
                    } else if (!keep.dir && !x.dir) {
                        r.dupFiles++;
                        if (repair) {
                            if (blokGelijk(name, keep, x) || same(dest, keep, x)) { delete(dest, x); r.removed++; }
                            else { renameAside(dest, d, x, name); r.renamed++; }
                            changed = true;
                        }
                        r.item(p, Taal.T("Dubbel bestand"), repair);
                    } else {
                        // Een map en een bestand met dezelfde naam: de map blijft (die telt), het bestand krijgt een eigen naam
                        r.dupFiles++;
                        if (repair) { renameAside(dest, d, x.dir ? keep : x, name); r.renamed++; changed = true; }
                        r.item(p, Taal.T("Map en bestand met dezelfde naam"), repair);
                    }
                } catch (Exception ex) { r.fout(soort(ex)); r.item(p, Taal.T("Opruimen mislukt"), false); bronWeg(dest, r); if (r.stopped) return; }
            }
        }
        if (changed) dest.list(d);
        // 2. Achtergebleven tijdelijke bestanden (zoals Sms.open en WaBackup ze zelf zouden herstellen; nooit de laatste kopie weg)
        long old = System.currentTimeMillis() - TEMP_AGE;
        boolean tmpChanged = false;
        for (Map.Entry<String, DoelMap.Child> e : new ArrayList<>(d.kids.entrySet())) {
            String name = e.getKey();
            DoelMap.Child ch = e.getValue();
            if (ch.dir || !ours(path, name)) continue;
            String real = realName(name);
            if (real == null || ch.mod <= 0 || ch.mod > old) continue;
            if (d.kids.containsKey(real + ".rt-old") && d.kids.containsKey(real + ".rt-tmp")) continue; // herstelt de app zelf (zie fixTemp)
            try {
                r.temps++;
                boolean did = repair && fixTemp(dest, d, name, ch, real);
                if (did) { r.cleaned++; tmpChanged = true; }
                r.item(join(path, name), Taal.T(name.endsWith(".rt-old") ? "Oude versie van een afgebroken backup" : "Tijdelijk bestand van een afgebroken backup"), did);
            } catch (Exception ex) { r.fout("tijdelijk bestand: " + soort(ex)); bronWeg(dest, r); if (r.stopped) return; }
        }
        if (tmpChanged) dest.list(d);
        // 3. Verder naar binnen (bovenin alleen de eigen mappen). Lukt één map niet (Google Drive blijft laden), dan de
        //    rest gewoon wel: anders kwam het opruimen nooit verder dan die ene map.
        for (Map.Entry<String, DoelMap.Child> e : new ArrayList<>(d.kids.entrySet())) {
            DoelMap.Child ch = e.getValue();
            if (!ours(path, e.getKey())) continue;
            if (ch.dir) {
                r.dirs++;
                String p = join(path, e.getKey());
                // Deze ronde al helemaal nagelopen (een vorige keer die niet af kwam): overslaan
                if (r.klaar.contains(p)) { r.overgeslagen++; continue; }
                try {
                    int foutenVooraf = r.errors;
                    walk(dest, sub(dest, ch, p, r.bewaar != null), p, depth + 1, r, repair, deadline);
                    if (!r.stopped && r.bewaar != null && r.errors == foutenVooraf) r.mapKlaar(p);
                }
                catch (Exception ex) { r.fout("map niet te lezen: " + soort(ex)); r.item(p, Taal.T("Map niet te lezen"), false); bronWeg(dest, r); }
            }
            else r.files++;
            if (r.stopped) return;
        }
    }

    /** "x.json.rt-tmp" → "x.json"; null als het geen tijdelijke naam is. Archieven (.rtb.part) ruimt Versleutelen zelf op. */
    static String realName(String name) {
        for (String s : new String[]{".rt-tmp", ".rt-part", ".rt-old"}) if (name.endsWith(s) && name.length() > s.length()) return name.substring(0, name.length() - s.length());
        return null;
    }

    /**
     * Wat met een achtergebleven tijdelijk bestand gebeurt. Nooit iets weg dat de enige kopie kan zijn:
     * - x.rt-old terwijl ook x.rt-tmp er staat: de backup stopte midden in het vervangen; dan niets doen (de app herstelt
     *   dat zelf bij de volgende backup van dat onderdeel, Sms.open).
     * - x.rt-old zonder x: de oude terug onder de echte naam. Met x: bewaard als x~datum.
     * - x.rt-tmp / x.rt-part met x ernaast: x is de echte; het tijdelijke bestand weg. Zonder x: bewaard als x~datum
     *   (kan compleet zijn; de backup maakt x vanzelf opnieuw).
     */
    /** Geeft true als er echt iets veranderde. */
    static boolean fixTemp(DoelMap.Dest dest, DoelMap.DestDir d, String name, DoelMap.Child ch, String real) throws Exception {
        // x, x.rt-tmp en x.rt-old samen: de backup stopte midden in het vervangen. Dan niets aanraken; dat herstelt de
        // app zelf goed bij de volgende backup van dat onderdeel (Sms.open: het onvolledige x weg, het oude terug).
        if (d.kids.containsKey(real + ".rt-old") && d.kids.containsKey(real + ".rt-tmp")) return false;
        boolean hasReal = d.kids.containsKey(real) && !d.kids.get(real).dir;
        if (name.endsWith(".rt-old")) {
            if (!hasReal) { if (DoelMap.rename(dest, doc(dest, ch.docId), real) == null) throw new Exception("hernoemen"); }
            else renameAside(dest, d, ch, real);
            return true;
        }
        if (hasReal) delete(dest, ch);
        else renameAside(dest, d, ch, real);
        return true;
    }

    /** Alles uit de dubbele map 'from' naar 'into'; daarna de lege map weg. Geeft true als alles over is. */
    static boolean mergeDir(DoelMap.Dest dest, DoelMap.DestDir into, DoelMap.Child from, String path, Report r, long deadline) throws Exception {
        if (halt(r, deadline)) return false;
        DoelMap.DestDir src = sub(dest, from, path);
        List<DoelMap.Child> all = new ArrayList<>();
        for (Map.Entry<String, DoelMap.Child> e : src.kids.entrySet()) {
            List<DoelMap.Child> d = src.dups.get(e.getKey());
            if (d != null) all.addAll(d); else all.add(e.getValue());
        }
        int done = 0;
        for (DoelMap.Child x : all) {
            if (halt(r, deadline)) return false;
            String name = name(dest, x);
            if (name == null) continue;
            DoelMap.Child there = into.kids.get(name);
            String p = join(path, name);
            if (x.dir && there != null && there.dir) { if (mergeDir(dest, sub(dest, there, p), x, p, r, deadline)) done++; continue; }
            if (!x.dir && there != null && !there.dir && (blokGelijk(name, there, x) || same(dest, there, x))) { delete(dest, x); r.removed++; done++; continue; }
            String to = there == null ? name : WaBackup.versionName(name, into); // botst: als oude versie erbij
            Uri u = move(dest, x, src, into, to, p, r, deadline);
            if (u != null) { into.kids.put(to, new DoelMap.Child(DocumentsContract.getDocumentId(u), x.size, x.mod, x.dir)); done++; }
        }
        // Pas weg als hij echt leeg is: twee keer opnieuw ingelezen (Google Drive kan nog bezig zijn of achterlopen),
        // en alles wat erin stond is verwerkt. Anders blijft hij staan (de volgende keer verder).
        if (done < all.size()) return false;
        for (int i = 0; i < 2; i++) {
            if (i > 0) try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
            dest.list(src);
            if (!src.kids.isEmpty()) { r.fout("dubbele map niet leeg"); r.item(path, Taal.T("Dubbele map niet helemaal leeg te krijgen"), false); return false; }
        }
        // Begon intussen iets anders te schrijven? Dan de (lege) map laten staan; de volgende keer weg
        if (busyOther() != null) return false;
        delete(dest, from);
        return true;
    }

    static String name(DoelMap.Dest dest, DoelMap.Child x) {
        try (android.database.Cursor c = dest.vraag(doc(dest, x.docId), Document.COLUMN_DISPLAY_NAME)) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        } catch (Exception e) { return null; }
    }

    /** Verplaatsen; kan de mappen-app dat niet, dan kopiëren en daarna pas het origineel weg. Geeft het nieuwe adres (null = nog niet klaar). */
    static Uri move(DoelMap.Dest dest, DoelMap.Child x, DoelMap.DestDir from, DoelMap.DestDir into, String to, String path, Report r, long deadline) throws Exception {
        Uri moved = null;
        try { moved = DocumentsContract.moveDocument(dest.cr, doc(dest, x.docId), from.uri, into.uri); }
        catch (Exception ignored) { } // niet ondersteund
        if (moved != null) {
            moved = DoelMap.inTree(dest.tree, moved);
            String now = name(dest, new DoelMap.Child(DocumentsContract.getDocumentId(moved), 0, 0, x.dir));
            if (now != null && !now.equals(to)) { Uri rn = DoelMap.rename(dest, moved, to); if (rn != null) moved = rn; }
            return moved;
        }
        if (x.dir) {
            DoelMap.Child made = DoelMap.createDir(dest, into, to);
            if (made == null || !made.dir) throw new Exception("Map maken lukt niet: " + to);
            return mergeDir(dest, sub(dest, made, path), x, path, r, deadline) ? doc(dest, made.docId) : null;
        }
        Uri tmp = DoelMap.create(dest, into.uri, "application/octet-stream", to + ".rt-part");
        if (tmp == null) throw new Exception("Kopiëren lukt niet: " + to);
        long n = 0;
        Uri done;
        try {
            try (InputStream in = dest.cr.openInputStream(doc(dest, x.docId)); OutputStream o = dest.cr.openOutputStream(tmp, "w")) {
                if (in == null || o == null) throw new Exception("Kopiëren lukt niet: " + to);
                byte[] b = new byte[1 << 16];
                int k;
                while ((k = in.read(b)) > 0) { o.write(b, 0, k); n += k; }
            }
            if (x.size >= 0 && n != x.size) throw new Exception("Kopie onvolledig: " + to);
            done = DoelMap.rename(dest, tmp, to);
            if (done == null) throw new Exception("Hernoemen lukt niet: " + to);
        } catch (Exception e) {
            try { DocumentsContract.deleteDocument(dest.cr, tmp); } catch (Exception ignored) { }
            throw e;
        }
        delete(dest, x); // pas nu: de kopie staat er compleet
        return done;
    }

    static void delete(DoelMap.Dest dest, DoelMap.Child x) throws Exception {
        if (!DocumentsContract.deleteDocument(dest.cr, doc(dest, x.docId))) throw new Exception("Verwijderen geweigerd");
    }

    /** Een dubbel bestand (of de map naast een bestand) als oude versie ernaast: naam~jjjjmmdd. */
    static void renameAside(DoelMap.Dest dest, DoelMap.DestDir d, DoelMap.Child x, String name) throws Exception {
        String to = WaBackup.versionName(name, d);
        if (DoelMap.rename(dest, doc(dest, x.docId), to) == null) throw new Exception("Hernoemen lukt niet: " + name);
        d.kids.put(to, x);
    }

    /**
     * Twee keer hetzelfde grote bestand van de versleutelde backup (Versleuteld/Grote bestanden): de naam hangt af van de
     * inhoud, dus zelfde naam en zelfde grootte = dezelfde inhoud (de versleutelde bytes verschillen wel: eigen nonce).
     */
    static boolean blokGelijk(String name, DoelMap.Child a, DoelMap.Child b) {
        return Blokken.kid(name) != null && !a.dir && !b.dir && a.size > 0 && a.size == b.size;
    }

    /** Zelfde inhoud? Alleen bij gelijke grootte, en tot 32 MB echt nagelezen (anders voor de zekerheid: verschillend). */
    static boolean same(DoelMap.Dest dest, DoelMap.Child a, DoelMap.Child b) {
        if (a.dir || b.dir || a.size < 0 || a.size != b.size || a.size > HASH_MAX) return false;
        try { return MessageDigest.isEqual(sha(dest, a), sha(dest, b)); } catch (Exception e) { return false; }
    }

    static byte[] sha(DoelMap.Dest dest, DoelMap.Child x) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = dest.cr.openInputStream(doc(dest, x.docId))) {
            if (in == null) throw new Exception("niet te lezen");
            byte[] b = new byte[1 << 16];
            int k;
            long n = 0;
            while ((k = in.read(b)) > 0) { md.update(b, 0, k); n += k; if (n > HASH_MAX) throw new Exception("te groot"); }
        }
        return md.digest();
    }

    /**
     * Oudere indelingen omzetten naar de huidige. Versie 1 is de eerste: nog niets om te verplaatsen. Let op: doneVersion
     * wordt gezet zodra een ronde helemaal nagelopen is, ook met fouten. Krijgt dit echte inhoud, laat het dan teruggeven
     * of het lukte en zet doneVersion alleen dan.
     */
    static void migrate(Context c, DoelMap.Dest dest, DoelMap.DestDir root, Report r) {
        // Voorbeeld voor later: map "Oud" → "Nieuw": samenvoegen met mergeDir, dan VERSION omhoog.
    }

    /** backup-map.json bovenin: welke indeling, en wanneer er voor het laatst is opgeruimd. */
    static void writeMarker(DoelMap.Dest dest, DoelMap.DestDir root, Report r) {
        try {
            JSONArray parts = new JSONArray();
            for (String[] k : KNOWN) parts.put(new JSONObject().put("map", k[0]).put("onderdeel", k[1]));
            JSONObject o = new JSONObject().put("format", FORMAT).put("version", VERSION).put("app", Version.NAME)
                    .put("opgeruimd", r.t).put("mappen", parts);
            try (Sms.Out w = Sms.open(dest, root, MARKER, "application/json")) { w.write(o.toString(2)); w.done(); }
        } catch (Exception e) { r.fout("merkteken: " + soort(e)); }
    }

    // ---------- vanzelf ----------

    /** Na een automatische opruimronde waarin echt iets veranderde: een melding (tikken = het overzicht). */
    static void notifyChanged(Context c, Report r) {
        int n = r.merged + r.removed + r.renamed + r.cleaned;
        if (n == 0) return;
        try {
            WaBackupService.createChannel(c);
            android.app.Notification.Builder b = new android.app.Notification.Builder(c, NotifCenter.ch(c, WaBackupService.CHANNEL));
            android.content.Intent open = new android.content.Intent(c, MainActivity.class).putExtra("open", "bkmap")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
            NotifCenter.post(c, 4205, Taal.n(c, b.setSmallIcon(R.drawable.ic_backup).setContentTitle(Taal.t(c, "Backup-map opgeruimd"))
                    .setContentText(Taal.fill(Taal.t(c, "{n} dubbele of achtergebleven onderdelen opgeruimd"), "n", n)).setAutoCancel(true)
                    .setContentIntent(android.app.PendingIntent.getActivity(c, 25, open,
                            android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT)).build()));
        } catch (Throwable ignored) { }
    }

    /** Na de nachtelijke backup: opruimen als dat aan staat. */
    static void nightly(Context c, long tot) {
        if (!auto(c) || DoelMap.destUri(c) == null || Herstel.blocked(c) != null) return;
        if (tot > 0 && tot - System.currentTimeMillis() < 60_000L) return; // geen tijd meer: de volgende nacht
        try { run(c, true, true, tot); } catch (Throwable t) { App.log(c, "BACKUP", nietBegonnen("backup-map opruimen", t)); }
    }

    /** Hoe vaak het eenmalige opruimen na het opstarten hooguit begint (anders bij elke start van de app opnieuw). */
    static final long ONCE_PAUZE = 6L * 3_600_000L;

    /** Mag het eenmalige opruimen nu (weer) beginnen? Zuiver. */
    static boolean onceMag(long laatst, long nu) { return laatst <= 0 || laatst > nu || nu - laatst >= ONCE_PAUZE; }

    /** Eenmalig na een update met een nieuwe indeling (of de eerste keer): even na het opstarten, op de achtergrond. */
    static void startOnce(Context c) {
        if (prefs(c).getInt("doneVersion", 0) >= VERSION) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Thread.sleep(90_000); // het opstarten niet ophouden
                if (prefs(app).getInt("doneVersion", 0) >= VERSION) return;
                if (!onceMag(voortgang(app).getLong("onceTry", 0), System.currentTimeMillis())) return;
                if (!auto(app) || DoelMap.destUri(app) == null || Herstel.blocked(app) != null || busy() != null) return;
                voortgang(app).edit().putLong("onceTry", System.currentTimeMillis()).apply();
                run(app, true, true); // gaat 's nachts verder binnen de nachtelijke taak (AllBackupJob)
            } catch (Throwable t) { App.log(app, "BACKUP", nietBegonnen("backup-map eerste keer", t)); }
        }, "backupmap-once").start();
    }

    static String stateJson(Context c) {
        try {
            JSONObject o = new JSONObject().put("running", RUNNING.get()).put("current", current).put("auto", auto(c))
                    .put("dest", DoelMap.destUri(c) != null).put("version", VERSION).put("done", prefs(c).getInt("doneVersion", 0) >= VERSION);
            String last = prefs(c).getString("last", null);
            if (last != null) o.put("last", new JSONObject(last));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }
}
