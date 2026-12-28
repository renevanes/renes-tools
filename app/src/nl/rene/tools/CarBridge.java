package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/** Brugfuncties voor Mijn auto ({@link BrugDeel}). */
public class CarBridge extends BrugDeel {
    CarBridge(MainActivity act) { super(act); }

    @JavascriptInterface public String carState() { return Car.stateJson(ctx); }
    @JavascriptInterface public void carSet(String addr, String name, boolean trips, String defType) { Car.setCar(ctx, addr, name, trips, defType); }
    @JavascriptInterface public void carParkNow() {
        Auto.locate(ctx, 20_000, loc -> { Car.park(ctx, loc, "hand"); a.js("onCarChanged", loc == null ? "\"noloc\"" : "\"ok\""); });
    }
    @JavascriptInterface public void carLeft() { Car.closePark(ctx); }
    @JavascriptInterface public String carTripSet(String id, String type, String note) { return Car.setTrip(ctx, id, type, note); }
    @JavascriptInterface public String carTripDelete(String id) { return Car.deleteTrip(ctx, id); }
    @JavascriptInterface public void carExport(String month) {
        new Thread(Doorwerken.door("car-export", App.veilig(() -> {
            String r;
            try { r = "ok:" + Car.exportMonth(ctx, month); } catch (Exception e) { r = e.getMessage() == null ? "Exporteren lukt niet" : e.getMessage(); }
            a.js("onCarExport", JSONObject.quote(r));
        })), "car-export").start();
    }
    @JavascriptInterface public void carTripStart() { Car.startTrip(ctx); }
    @JavascriptInterface public void carTripStop() { Car.stopTrip(ctx); }
}
