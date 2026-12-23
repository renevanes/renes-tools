package nl.rene.tools;

import android.content.Context;

import org.json.JSONObject;

/** Haken van VPN in de basis ({@link ModuleHaak}); niet in de Play-versie. */
final class VpnHaak extends ModuleHaak {
    @Override void wekkers(Context c) { if (!play(c)) Vpn.armAuto(c); }

    /** VPN uit: een lopende tunnel van Tools stopt (niet de Servercontrole: die hoort bij Beveiligingscheck). */
    @Override void naWissel(Context c) { if (!Modules.aan(c, id) && VpnSvc.on() && !VpnSvc.dnsModus()) Vpn.stop(c, "toepassing"); }

    /** Aan als er geen tunnels zijn of Android ze al toestond. */
    @Override void toestemmingen(Context c, JSONObject o) throws Exception { o.put("vpn", Vpn.tunnels(c).length() == 0 || !Vpn.needsConsent(c)); }
}
