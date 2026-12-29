package nl.rene.tools;

import nl.rene.kern.Geheimlink;
import nl.rene.kern.LijstPagina;
import nl.rene.kern.Regio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Veilig delen (wens van Rene, 29-12-2026): een wachtwoord of ander geheim aan iemand anders geven met een link die vanzelf
 * verloopt, "een soort eigen Bitwarden Send". De schermen in {@link WachtwoordenActivity}; versleutelen in {@link Geheimlink}
 * (kern). De versleutelde tekst staat op Rene's Eigen Cloud ({@link CloudKoppeling}), in het onderdeel Geheim versturen: die kan hem
 * niet lezen, laat de links verlopen en telt hoe vaak ze geopend zijn. Link en code staan in de kluis zelf, de gedeelde inhoud niet.
 */
final class WachtwoordDelen {
    private static final String PAD = "/api/kluis/geheimlinks";
    private final WachtwoordenActivity a;
    WachtwoordDelen(WachtwoordenActivity a) { this.a = a; }

    /** Hoe vaak elke link geopend is, volgens de cloud (id → aantal); null = niet opgehaald. */
    private Map<String, Integer> geopend;
    private int pag, scherm;
    private boolean bezig;

    private String tr(String nl, String engels) { return a.tr(nl, engels); }
    private Context app() { return a.getApplicationContext(); }
    private boolean open() { if (a.nogOpen()) return true; a.finish(); return false; }

    void nieuwScherm() { scherm++; bezig = false; }

    void vergeet() {
        geopend = null; pag = 0;
    }

    /** Wat er van dit item te delen is (de 2FA-sleutel bewust niet: daarmee kan een ander voor altijd codes maken). */
    static boolean kan(WachtwoordKluis.Item i) { return !i.gebruiker.isEmpty() || !i.wachtwoord.isEmpty() || !i.notitie.isEmpty(); }

    /** Zuiver: de tekst voor de ontvanger. Eén veld = alleen de waarde (makkelijk te kopiëren), anders met de naam ervoor. */
    static String tekst(List<String> namen, List<String> waarden) {
        if (waarden.size() == 1) return waarden.get(0);
        StringBuilder s = new StringBuilder();
        for (int n = 0; n < waarden.size(); n++) {
            if (n > 0) s.append('\n');
            String w = waarden.get(n);
            s.append(namen.get(n)).append(w.indexOf('\n') >= 0 ? ":\n" : ": ").append(w);
        }
        return s.toString();
    }

    // ---------- eerst: Eigen Cloud ----------

    /** Voert {@code verder} uit als Eigen Cloud gekoppeld is; anders eerst het scherm om dat te doen. */
    private void klaarVoor(Runnable weg, Runnable verder) {
        if (!open()) return;
        if (CloudKoppeling.gekoppeld(app())) verder.run(); else koppelen(weg, verder);
    }

    private void koppelen(Runnable weg, Runnable verder) {
        LinearLayout p = a.instScherm(tr("Veilig delen", "Share securely"), weg);
        a.houdVast(); // even naar je wachtwoord van Eigen Cloud kijken kan
        a.label(p, tr("Je deelt een geheim met een link die vanzelf verloopt. Het staat zolang versleuteld op je Eigen Cloud, die het zelf niet kan lezen. Koppel die één keer; Facturen gebruikt dezelfde koppeling. Een account met een tweede inlogcode werkt hier niet.",
                "You share a secret with a link that expires by itself. Until then it is stored encrypted on your Eigen Cloud, which cannot read it. Connect it once; Invoices uses the same connection. An account with a second login code does not work here."), 15, a.muted);
        final EditText url = a.invoer(p, tr("Adres van je Eigen Cloud", "Address of your Eigen Cloud"), "https://", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false, 300);
        final EditText wie = a.invoer(p, tr("Gebruikersnaam of mailadres", "Username or email address"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, false, 320);
        url.setSingleLine(true); wie.setSingleLine(true);
        final EditText veld = a.wachtwoordVeld(p, tr("Wachtwoord van Eigen Cloud", "Eigen Cloud password"));
        TextView m = melding(p, "");
        a.actie(p, tr("Koppelen", "Connect"), true, () -> {
            if (!open() || bezig) return;
            final String u = url.getText().toString().trim().replaceAll("/+$", ""), g = wie.getText().toString().trim(), pw = veld.getText().toString();
            if (!CloudKoppeling.goedAdres(u)) { m.setText(tr("Het adres moet beginnen met https://", "The address must start with https://")); return; }
            if (g.isEmpty() || pw.isEmpty()) { m.setText(tr("Vul je gebruikersnaam en wachtwoord in.", "Enter your username and password.")); return; }
            verbind(u, g, pw, m, verder);
        });
    }

    /** Inloggen als proef, en pas als dat lukt de koppeling bewaren. */
    void verbind(String url, String gebruiker, String wachtwoord, TextView m, Runnable verder) {
        m.setText(tr("Bezig…", "Working…"));
        final Context app = app();
        this.<Boolean>werk(KOPPELEN, () -> {
            try (CloudKoppeling ec = CloudKoppeling.login(url, gebruiker, wachtwoord)) { CloudKoppeling.bewaar(app, url, gebruiker, wachtwoord); }
            return true;
        }, x -> verder.run(), m::setText, null);
    }

    /**
     * Werk op een eigen draad. De uitkomst komt alleen op het scherm waar hij bij hoort, en pas als het venster weer
     * ontgrendeld is ({@link WachtwoordenActivity#alsOpen}). {@code elders}: wat er bij succes toch moet gebeuren als er intussen
     * een ander scherm staat (een fout komt dan als korte melding); null = dan is de uitkomst niet meer van belang.
     */
    private <T> void werk(String wat, Callable<T> w, Consumer<T> goed, Consumer<String> mis, Consumer<T> elders) {
        final int nr = scherm;
        final Context app = app();
        bezig = true;
        new Thread(App.veilig(() -> {
            T uit = null;
            String reden = null;
            try { uit = w.call(); }
            catch (Throwable e) { reden = fout(e, wat.equals(KOPPELEN)); App.log(app, "WACHTWOORDEN", "delen, " + wat + ": niet gelukt (" + soort(e) + ")"); }
            final T u = uit;
            final String r = reden;
            a.h.post(() -> {
                if (scherm == nr) bezig = false;
                a.alsOpen(() -> {
                    if (scherm == nr) { if (r == null) goed.accept(u); else mis.accept(r); }
                    else if (elders != null) {
                        if (r == null) elders.accept(u);
                        else a.toast(wat.equals(INTREKKEN) ? tr("Intrekken is niet gelukt. Kijk bij ⋯ → Veilig delen.", "Revoking failed. See ⋯ → Share securely.")
                                : tr("De link is niet gemaakt. Probeer het opnieuw.", "The link was not created. Try again."));
                    }
                });
            });
        }), "wachtwoorden-delen").start();
    }

    private static String soort(Throwable e) {
        return e instanceof CloudKoppeling.Fout ? "antwoord " + ((CloudKoppeling.Fout) e).code : e.getClass().getSimpleName();
    }

    private static final String KOPPELEN = "koppelen", INTREKKEN = "intrekken";

    private static final class AnderAccount extends Exception { }

    /** {@code koppelen}: op het koppelscherm zelf is de uitleg van de cloud (verkeerd wachtwoord, tweede inlogcode) de juiste. */
    private String fout(Throwable e, boolean koppelen) {
        if (e instanceof CloudKoppeling.Fout) {
            int code = ((CloudKoppeling.Fout) e).code;
            if (code == 0) return tr("Je Eigen Cloud stuurt door naar een ander adres. Controleer het adres.", "Your Eigen Cloud redirects to another address. Check the address.");
            if (code == 401 && !koppelen) return tr("Je Eigen Cloud neemt de koppeling niet meer aan. Koppel opnieuw bij ⋯ → Instellingen → Veilig delen.",
                    "Your Eigen Cloud no longer accepts the connection. Connect again under ⋯ → Settings → Share securely.");
            if (code == 404 && !koppelen && "Not Found".equals(e.getMessage())) return tr("Je Eigen Cloud kent Geheim versturen nog niet. Werk hem eerst bij.", // een adres dat er niet is
                    "Your Eigen Cloud does not have Send a secret yet. Update it first.");
            return tr("Je Eigen Cloud zegt: ", "Your Eigen Cloud says: ") + e.getMessage();
        }
        if (e instanceof AnderAccount) return tr("Deze link is gemaakt met een ander account van Eigen Cloud en werkt misschien nog. Trek hem daar in, of koppel dat account opnieuw.",
                "This link was made with another Eigen Cloud account and may still work. Revoke it there, or connect that account again.");
        if (e instanceof java.io.IOException) return tr("Geen verbinding met je Eigen Cloud. Probeer het opnieuw.", "No connection to your Eigen Cloud. Try again.");
        return tr("Dat is niet gelukt. Probeer het opnieuw.", "That did not work. Try again.");
    }

    private String teLang() {
        return tr("Dit is te lang voor één link. Kies minder velden of deel het in twee keer.", "This is too long for one link. Choose fewer fields or share it in two parts.");
    }

    private TextView melding(LinearLayout p, String t) {
        TextView m = a.label(p, t, 15, a.ink);
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return m;
    }

    // ---------- een link maken ----------

    /** Een item uit de kluis delen. */
    void item(String id, Runnable weg) { klaarVoor(weg, () -> formulier(id, weg)); }

    private void formulier(String id, Runnable weg) {
        if (!open()) return;
        final WachtwoordKluis.Item i = id == null ? null : a.kluis.zoek(id);
        if (id != null && i == null) { a.lijst(""); return; }
        LinearLayout p = a.instScherm(tr("Veilig delen", "Share securely"), weg);
        a.houdVast(); // even weg om iets te kopiëren kan; terug = opnieuw ontgrendelen
        final List<CheckBox> vinkjes = new ArrayList<>();
        final List<String> namen = new ArrayList<>(), waarden = new ArrayList<>();
        final EditText vrij;
        LinearLayout c;
        if (i != null) {
            c = a.kaart(p, tr("Wat deel je?", "What do you share?"));
            vinkje(c, vinkjes, namen, waarden, tr("Gebruikersnaam", "Username"), i.gebruiker, true);
            vinkje(c, vinkjes, namen, waarden, tr("Wachtwoord", "Password"), i.wachtwoord, true);
            vinkje(c, vinkjes, namen, waarden, tr("Website", "Website"), i.websites.isEmpty() ? "" : i.websites.get(0), false);
            vinkje(c, vinkjes, namen, waarden, tr("Notitie", "Note"), i.notitie, WachtwoordKluis.NOTITIE.equals(i.soort));
            vrij = null;
        } else {
            vrij = a.invoer(p, tr("Geheim (wachtwoord, sleutel, pincode…)", "Secret (password, key, PIN…)"), "", InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, false, WachtwoordLink.MAX_TEKST);
            vrij.setMaxLines(5);
        }
        final EditText naam = a.invoer(p, tr("Naam (alleen voor jou)", "Name (only for you)"),
                i == null ? "" : WachtwoordLink.korteNaam(i.titel), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, false, 100);
        naam.setSingleLine(true);

        c = a.kaart(p, tr("De link", "The link"));
        final int[] uren = {WachtwoordInstellingen.lees(a, WachtwoordInstellingen.DEEL_UREN)}, keer = {WachtwoordInstellingen.lees(a, WachtwoordInstellingen.DEEL_KEER)};
        keuze(c, tr("Werkt nog", "Works for"), WachtwoordInstellingen.DEEL_UREN.waarden, uren[0], this::urenTekst, n -> uren[0] = n);
        keuze(c, tr("Te openen", "Can be opened"), WachtwoordInstellingen.DEEL_KEER.waarden, keer[0], this::keerTekst, n -> keer[0] = n);
        final CheckBox metCode = vink(c, tr("Met een code die je apart doorgeeft", "With a code you pass on separately"), WachtwoordInstellingen.aan(a, WachtwoordInstellingen.DEEL_CODE));

        TextView m = melding(p, "");
        a.actie(p, tr("Link maken", "Create link"), true, () -> {
            if (!open() || bezig) return;
            String tekst;
            if (vrij != null) tekst = vrij.getText().toString().trim();
            else {
                List<String> n = new ArrayList<>(), w = new ArrayList<>();
                for (int k = 0; k < vinkjes.size(); k++) if (vinkjes.get(k).isChecked()) { n.add(namen.get(k)); w.add(waarden.get(k)); }
                tekst = tekst(n, w);
            }
            if (tekst.isEmpty()) { m.setText(vrij != null ? tr("Vul eerst in wat je wilt delen.", "Enter what you want to share first.") : tr("Kies minstens één veld.", "Choose at least one field.")); return; }
            if (tekst.length() > WachtwoordLink.MAX_TEKST) { m.setText(teLang()); return; }
            if (geldig().size() >= WachtwoordLink.MAX_LINKS) { m.setText(tr("Je hebt al heel veel links. Trek er eerst een in.", "You already have many links. Revoke one first.")); return; }
            String nm = naam.getText().toString().trim();
            maak(nm, tekst, metCode.isChecked(), uren[0], keer[0], m);
        });
        a.label(p, tr("Tools versleutelt dit op je telefoon. Je Eigen Cloud bewaart alleen onleesbare tekst; de sleutel zit in de link zelf.",
                "Tools encrypts this on your phone. Your Eigen Cloud only stores unreadable text; the key is in the link itself."), 13, a.muted);
    }

    private void vinkje(LinearLayout c, List<CheckBox> l, List<String> namen, List<String> waarden, String naam, String waarde, boolean aan) {
        if (waarde.isEmpty()) return;
        l.add(vink(c, naam, aan)); namen.add(naam); waarden.add(waarde);
    }

    private CheckBox vink(LinearLayout c, String naam, boolean aan) {
        CheckBox v = new CheckBox(a);
        v.setText(naam); v.setTextSize(16); v.setTextColor(a.ink); v.setChecked(aan); v.setMinHeight(a.dp(48));
        c.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    /** Een keuze voor alleen deze link (de standaard staat bij Instellingen). */
    private void keuze(LinearLayout c, String naam, int[] waarden, int begin, IntFunction<String> tekst, IntConsumer zet) {
        final int[] nu = {begin};
        TextView w = a.veld(c, naam, tekst.apply(begin), 16);
        View r = (View) w.getParent().getParent();
        r.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x337F7F7F), null, null));
        r.setContentDescription(naam + ": " + tekst.apply(begin));
        r.setOnClickListener(x -> {
            String[] namen = new String[waarden.length];
            int gekozen = 0;
            for (int k = 0; k < waarden.length; k++) { namen[k] = tekst.apply(waarden[k]); if (waarden[k] == nu[0]) gekozen = k; }
            new AlertDialog.Builder(a).setTitle(naam).setSingleChoiceItems(namen, gekozen, (d, k) -> {
                d.dismiss();
                if (!open()) return;
                nu[0] = waarden[k];
                zet.accept(waarden[k]);
                w.setText(namen[k]);
                r.setContentDescription(naam + ": " + namen[k]);
            }).setNegativeButton(tr("Annuleren", "Cancel"), null).show();
        });
    }

    String urenTekst(int u) {
        if (u < 24) return u == 1 ? tr("1 uur", "1 hour") : u + tr(" uur", " hours");
        return u == 24 ? tr("1 dag", "1 day") : u / 24 + tr(" dagen", " days");
    }

    String keerTekst(int n) {
        return n == 0 ? tr("Zo vaak als nodig", "As often as needed") : n == 1 ? tr("1 keer", "Once") : n + tr(" keer", " times");
    }

    private void maak(String naam, String tekst, boolean metCode, int uren, int keer, TextView m) {
        m.setText(tr("De link wordt gemaakt…", "Creating the link…"));
        final Context app = app();
        final boolean verberg = WachtwoordInstellingen.aan(a, WachtwoordInstellingen.DEEL_VERBERG), toon = WachtwoordInstellingen.aan(a, WachtwoordInstellingen.DEEL_NAAM);
        final String label = tr("Uit Tools", "From Tools"); // dit kan de cloud lezen, dus nooit de naam uit de kluis
        this.<WachtwoordLink>werk("link maken", () -> {
            SecureRandom r = new SecureRandom();
            String code = metCode ? WachtwoordLink.nieuweCode(r) : "", id = UUID.randomUUID().toString(), token = WachtwoordLink.nieuwToken(r);
            byte[] sleutel = Geheimlink.nieuweSleutel(r);
            WachtwoordLink l;
            try (CloudKoppeling ec = CloudKoppeling.open(app)) {
                Geheimlink g = Geheimlink.dicht(tekst, verberg, code, sleutel, r);
                JSONObject o = ec.vraag("POST", PAD, new JSONObject().put("id", id).put("token", token).put("soort", "tekst").put("naam", label)
                        .put("kop", g.kop).put("bewijs", g.bewijs).put("slot", metCode).put("toon", toon).put("delen", 0)
                        .put("uren", uren).put("keer", keer == 0 ? JSONObject.NULL : (Object) keer), null);
                String plek = WachtwoordLink.plekVan(o.optString("adres"));
                if (!WachtwoordLink.goedePlek(plek)) plek = WachtwoordLink.plekVan(ec.url);
                l = new WachtwoordLink(id, token, Geheimlink.b64(sleutel), WachtwoordLink.korteNaam(naam), code, plek, ec.bij, System.currentTimeMillis(), o.getLong("tot"), keer);
            } finally { Arrays.fill(sleutel, (byte) 0); }
            App.log(app, "WACHTWOORDEN", "delen: link gemaakt (" + uren + " uur, " + keer + " keer" + (metCode ? ", met code" : "") + ")");
            return l;
        }, l -> { bewaar(l); toon(l, true); }, m::setText,
                l -> { bewaar(l); a.toast(tr("Je link is klaar: ⋯ → Veilig delen.", "Your link is ready: ⋯ → Share securely.")); }); // mislukt: niemand kent het geheim, dus een link die toch bleef staan is waardeloos en verloopt
    }

    /** De links die nog niet verlopen zijn, nieuwste eerst; de rest gaat bij het eerstvolgende opslaan uit de kluis. */
    private List<WachtwoordLink> geldig() {
        long nu = System.currentTimeMillis();
        a.kluis.gedeeld.removeIf(l -> l.tot <= nu);
        return a.kluis.gedeeld;
    }

    private void bewaar(WachtwoordLink l) {
        geldig().add(0, l);
        if (geopend != null) geopend.put(l.id, 0); // het overzicht was al opgehaald, vóór deze link er was
        a.opslaan();
    }

    // ---------- één link ----------

    private void toon(WachtwoordLink l, boolean nieuw) {
        if (!open()) return;
        LinearLayout p = a.instScherm(nieuw ? tr("Je link is klaar", "Your link is ready") : l.naam.isEmpty() ? tr("Gedeelde link", "Shared link") : WachtwoordLijst.kort(l.naam, 80),
                () -> { if (nieuw) a.lijst(""); else tonen(""); });
        a.houdVast(); // na het versturen van de link terug voor de code: dan staat dit scherm er nog (na ontgrendelen)
        boolean werkt = werkt(l);
        a.label(p, stand(l), 15, a.muted);
        if (werkt) {
            LinearLayout c = a.kaart(p, !l.code.isEmpty() ? tr("1 · Stuur de link", "1 · Send the link") : tr("Stuur de link", "Send the link"));
            a.veld(c, tr("Link", "Link"), WachtwoordLijst.kort(l.adres(), 44), 14,
                    a.icoon(R.drawable.ic_ww_kopie, tr("Link kopiëren", "Copy link"), () -> { if (open()) WachtwoordLijst.kopieer(a, a.stijl(), l.adres(), true); }));
            a.actie(p, tr("Link delen", "Share link"), true, () -> deel(l.adres()));
            if (!l.code.isEmpty()) {
                c = a.kaart(p, tr("2 · Geef de code apart door", "2 · Pass on the code separately"));
                ImageButton kopie = a.icoon(R.drawable.ic_ww_kopie, tr("Code kopiëren", "Copy code"), () -> { if (open()) WachtwoordLijst.kopieer(a, a.stijl(), l.code, true); });
                TextView w = a.veld(c, tr("Code", "Code"), l.code, 24, kopie);
                w.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                if (Build.VERSION.SDK_INT >= 34) w.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
                a.label(p, tr("Liefst langs een andere weg: de link per mail of app, de code per telefoon. Zo heeft iemand die één bericht ziet er niets aan. Je vindt de code terug bij Gedeelde links.",
                        "Preferably another way: the link by mail or chat, the code by phone. Then someone who sees one message cannot use it. You can find the code again under Shared links."), 13, a.muted);
            }
        }
        TextView m = melding(p, "");
        Button w = a.knop(werkt ? tr("Intrekken", "Revoke") : tr("Verwijderen", "Delete"), false, () -> intrekken(l, werkt, m));
        w.setTextColor(a.sterkteKleur(0));
        if (nieuw) a.rij(p, a.knop(tr("Gedeelde links", "Shared links"), false, () -> overzicht()), w);
        else p.addView(w, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Of de link nog te openen is, voor zover bekend. */
    private boolean werkt(WachtwoordLink l) {
        if (l.tot <= System.currentTimeMillis()) return false;
        if (geopend == null) return true;
        Integer n = geopend.get(l.id);
        return n != null && (l.keer == 0 || n < l.keer);
    }

    private String stand(WachtwoordLink l) {
        long nu = System.currentTimeMillis();
        Integer n = geopend == null ? null : geopend.get(l.id);
        String eind = l.tot <= nu ? tr("verlopen", "expired") : werkt(l) ? tr("werkt tot ", "works until ") + Regio.fmt(a, "dd-MM-yyyy HH:mm", l.tot)
                : n == null && !l.bij.equals(CloudKoppeling.bij(app())) ? tr("hoort bij een ander account", "belongs to another account")
                : n == null ? tr("staat niet meer op je Eigen Cloud", "no longer on your Eigen Cloud") : tr("werkt niet meer", "no longer works");
        if (n == null) return geopend == null ? keerTekst(l.keer) + " · " + eind : eind;
        return (l.keer == 0 ? n + tr(" keer geopend", n == 1 ? " time opened" : " times opened")
                : n + tr(" van ", " of ") + l.keer + tr(" keer geopend", l.keer == 1 ? " time opened" : " times opened")) + " · " + eind;
    }

    /** Het deelvenster van Android. Alleen de link; de code gaat er bewust nooit bij. */
    private void deel(String adres) {
        if (!open()) return;
        try {
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, adres),
                    tr("Link delen", "Share link")));
        } catch (Exception e) { a.toast(tr("Delen lukte niet. Kopieer de link.", "Sharing failed. Copy the link.")); }
    }

    private void intrekken(WachtwoordLink l, boolean werkt, TextView m) {
        if (!open() || bezig) return;
        if (!werkt) { weg(l, m); return; }
        new AlertDialog.Builder(a).setTitle(tr("Link intrekken?", "Revoke link?"))
                .setMessage(tr("De link werkt daarna niet meer. Wie hem al opende, kan de inhoud wel bewaard hebben: verander dan ook het wachtwoord.",
                        "The link stops working. Someone who already opened it may have kept the contents: then change the password too."))
                .setNegativeButton(tr("Annuleren", "Cancel"), null)
                .setPositiveButton(tr("Intrekken", "Revoke"), (d, w) -> { if (open() && !bezig) weg(l, m); }).show();
    }

    private void weg(WachtwoordLink l, TextView m) {
        m.setText(tr("Bezig…", "Working…"));
        final Context app = app();
        this.<Boolean>werk(INTREKKEN, () -> {
            try (CloudKoppeling ec = CloudKoppeling.open(app)) {
                try { ec.vraag("DELETE", PAD + "/" + l.id, null, null); }
                catch (CloudKoppeling.Fout e) {
                    if (e.code != 404) throw e;
                    if (!ec.bij.equals(l.bij)) throw new AnderAccount();
                    ec.vraag("GET", PAD, null, null); // antwoordt de lijst wel, dan is hij echt weg; staat het onderdeel uit, dan geeft die de uitleg en blijft de link staan
                }
            }
            App.log(app, "WACHTWOORDEN", "delen: link ingetrokken");
            return true;
        }, x -> { uitKluis(l); tonen(tr("De link is weg.", "The link is gone.")); }, m::setText,
                x -> { uitKluis(l); a.toast(tr("De link is weg.", "The link is gone.")); });
    }

    private void uitKluis(WachtwoordLink l) { geldig().removeIf(o -> o.id.equals(l.id)); a.opslaan(); }

    // ---------- gedeelde links ----------

    void overzicht() { klaarVoor(() -> a.lijst(""), () -> {
        geopend = null;
        if (geldig().isEmpty()) { tonen(""); return; }
        tonen(tr("Kijken hoe vaak ze geopend zijn…", "Checking how often they were opened…"));
        final Context app = app();
        this.<Map<String, Integer>>werk("links ophalen", () -> {
            Map<String, Integer> m = new HashMap<>();
            try (CloudKoppeling ec = CloudKoppeling.open(app)) {
                JSONArray l = ec.vraag("GET", PAD, null, null).getJSONArray("items");
                for (int n = 0; n < l.length(); n++) m.put(l.getJSONObject(n).getString("id"), l.getJSONObject(n).optInt("geopend"));
            }
            return m;
        }, m -> { geopend = m; tonen(""); }, this::tonen, null);
    }); }

    private void tonen(String melding) {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Gedeelde links", "Shared links"), () -> { pag = 0; a.lijst(""); });
        a.actie(p, tr("Iets anders delen", "Share something else"), true, () -> formulier(null, () -> tonen("")));
        List<WachtwoordLink> links = geldig();
        if (!melding.isEmpty()) melding(p, melding);
        if (links.isEmpty()) {
            a.label(p, tr("Geen gedeelde links. Een wachtwoord uit je kluis deel je vanuit het item zelf met Veilig delen.",
                    "No shared links. Share a password from your vault from the item itself with Share securely."), 16, a.muted);
        } else {
            LinearLayout c = a.kaart(p, null);
            int g = a.perPagina();
            pag = LijstPagina.klem(pag, links.size(), g);
            for (WachtwoordLink l : LijstPagina.deel(links, pag, g))
                a.naarRij(c, l.naam.isEmpty() ? tr("Zonder naam", "Untitled") : WachtwoordLijst.kort(l.naam, 80), stand(l), () -> toon(l, false));
            View pb = LijstPagina.balk(a, pag, links.size(), g, a.ink, a.muted, a.primary, a.onPrimary, a.en, nr -> { pag = nr; tonen(""); });
            if (pb != null) p.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        }
        if (!links.isEmpty()) a.actie(p, tr("Vernieuwen", "Refresh"), false, () -> overzicht());
    }

    // ---------- instellingen ----------

    String instStand() {
        return urenTekst(WachtwoordInstellingen.lees(a, WachtwoordInstellingen.DEEL_UREN)) + " · " + keerTekst(WachtwoordInstellingen.lees(a, WachtwoordInstellingen.DEEL_KEER));
    }

    void instellingen() {
        if (!open()) return;
        LinearLayout p = a.instScherm(tr("Veilig delen", "Share securely"), a::instellingen);
        a.label(p, tr("Zo begint een nieuwe link. Hoe lang, hoe vaak en de code kies je bij het delen ook per link.", "This is how a new link starts. How long, how often and the code can also be chosen per link when sharing."), 14, a.muted);
        LinearLayout c = a.kaart(p, null);
        a.keuze(c, tr("Werkt nog", "Works for"), WachtwoordInstellingen.DEEL_UREN, this::urenTekst, this::instellingen);
        a.keuze(c, tr("Te openen", "Can be opened"), WachtwoordInstellingen.DEEL_KEER, this::keerTekst, this::instellingen);
        a.schakel(c, tr("Met een code", "With a code"), tr("De ontvanger moet ook een code invullen die je apart doorgeeft", "The recipient also has to enter a code you pass on separately"),
                WachtwoordInstellingen.DEEL_CODE, null);
        a.schakel(c, tr("Mijn naam laten zien", "Show my name"), tr("De ontvanger ziet van wie de link komt", "The recipient sees who the link is from"),
                WachtwoordInstellingen.DEEL_NAAM, null);
        a.schakel(c, tr("Tekst eerst verbergen", "Hide the text first"), tr("De ontvanger ziet hem pas na nog een tik", "The recipient only sees it after another tap"),
                WachtwoordInstellingen.DEEL_VERBERG, null);
        a.actie(p, CloudKoppeling.gekoppeld(app()) ? tr("Eigen Cloud opnieuw koppelen", "Connect Eigen Cloud again") : tr("Eigen Cloud koppelen", "Connect Eigen Cloud"), false,
                () -> koppelen(this::instellingen, () -> { a.toast(tr("Gekoppeld.", "Connected.")); instellingen(); }));
    }
}
