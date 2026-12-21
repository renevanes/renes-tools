package nl.rene.tools;

import android.content.Context;

/** Haken van de Beveiligingscheck in de basis ({@link ModuleHaak}): de Servercontrole (een VPN op de telefoon). */
final class BeveiligingHaak extends ModuleHaak {
    /** Eerst de Servercontrole (stond hij aan?): na een herstart mag een dienst maar kort op de voorgrond starten. */
    @Override void naHerstart(Context c) { if (Modules.aan(c, id)) DnsWacht.naHerstart(c); }

    /** Uit: de Servercontrole stopt en blijft uit. */
    @Override void naWissel(Context c) {
        if (Modules.aan(c, id) || !DnsWacht.aan(c)) return;
        DnsWacht.zet(c, false, "toepassing");
        if (VpnSvc.dnsModus()) Vpn.stop(c, "toepassing");
        App.log(c, "VEILIG", "servercontrole uit: toepassing uitgezet");
    }
}
