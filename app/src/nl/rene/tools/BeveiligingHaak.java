package nl.rene.tools;

import android.content.Context;

/** Haken van de Beveiligingscheck in de basis ({@link ModuleHaak}): de Servercontrole (een VPN op de telefoon). */
final class BeveiligingHaak extends ModuleHaak {
    /** Eerst de Servercontrole (stond hij aan?): na een herstart mag een dienst maar kort op de voorgrond starten. */
    @Override void naHerstart(Context c) { if (Modules.aan(c, id)) DnsWacht.naHerstart(c); }

    /** Elke dag: de lijst met bekende stalkerware (eens per week, alleen via wifi, uit te zetten), de Servercontrole weer
     *  aan als hij aan stond maar niet draait (bijv. door Android gestopt), en het scanrapport (als Rene dat aanzette). */
    @Override void dagelijks(Context c) {
        if (!Modules.aan(c, id)) return;
        try { BeveiligingScan.lijstVanzelf(c); } catch (Throwable t) { App.log(c, "VEILIG", "lijst vanzelf mislukt (" + t.getClass().getSimpleName() + ")"); }
        try { DnsWacht.naHerstart(c); } catch (Throwable t) { App.log(c, "VEILIG", "servercontrole na onderhoud mislukt (" + t.getClass().getSimpleName() + ")"); }
        try { BeveiligingRapport.dagelijks(c); } catch (Throwable t) { App.log(c, "VEILIG", "scanrapport mislukt (" + t.getClass().getSimpleName() + ")"); }
    }

    /** Uit: de Servercontrole stopt en blijft uit. */
    @Override void naWissel(Context c) {
        if (Modules.aan(c, id) || !DnsWacht.aan(c)) return;
        DnsWacht.zet(c, false, "toepassing");
        if (VpnSvc.dnsModus()) Vpn.stop(c, "toepassing");
        App.log(c, "VEILIG", "servercontrole uit: toepassing uitgezet");
    }
}
