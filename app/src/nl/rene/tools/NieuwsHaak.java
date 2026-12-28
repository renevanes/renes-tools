package nl.rene.tools;

import android.content.Context;
import android.webkit.CookieManager;

import java.util.Collection;

/** Haken van Nieuws in de basis ({@link ModuleHaak}). */
final class NieuwsHaak extends ModuleHaak {
    /** De inlog bij nieuwssites blijft: anders was je na elk bezoek aan de bank ook daar uitgelogd. */
    @Override boolean sessiesWissen(Context c, CookieManager cm, Collection<String> sites) {
        Nieuws.wisSessiesBehalveInlog(c, cm, sites);
        return true;
    }
}
