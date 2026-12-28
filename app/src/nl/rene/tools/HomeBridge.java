package nl.rene.tools;

import nl.rene.kern.Lock;

import android.content.Intent;
import android.webkit.JavascriptInterface;

/** Brugfuncties voor de Telefoon-skin als startscherm ({@link BrugDeel}). */
public class HomeBridge extends BrugDeel {
    HomeBridge(MainActivity act) { super(act); }

    @JavascriptInterface public boolean homeIsDefault() { return Launcher.isDefaultHome(ctx); }
    /** Vraagt Android om Tools als startscherm te gebruiken (of opent de instelling ervoor). */
    @JavascriptInterface public void homeMakeDefault() { Rechten.startscherm(a); }
    /** Naar de Android-instelling voor het standaard-startscherm (bijv. om terug te gaan naar dat van Oppo). */
    @JavascriptInterface public void homeSettings() { Rechten.kiesStartscherm(a); }
    /** De skin openen om te bekijken. */
    @JavascriptInterface public void homeOpen() {
        try { a.startActivity(new Intent(ctx, HomeActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        Lock.internalNav = false;
    }

    @Override boolean resultaat(int req, int res, Intent data) {
        if (req != Rechten.REQ_HOME) return false;
        a.js("onHomeRole", "");
        return true;
    }
}
