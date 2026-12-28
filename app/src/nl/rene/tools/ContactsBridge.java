package nl.rene.tools;

import nl.rene.kern.Taal;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

/** Brugfuncties voor Contacten ({@link BrugDeel}). */
public class ContactsBridge extends BrugDeel {
    ContactsBridge(MainActivity act) { super(act); }

    private static final int REQ_CONTACTS_RW = 19;

    // ----- Contacten -----

    private boolean contactsRead() {
        return ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface public String contactsInfo() {
        try {
            JSONObject o = new JSONObject();
            o.put("perm", contactsRead());
            o.put("write", ctx.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED);
            o.put("dest", DoelMap.destUri(ctx) != null);
            o.put("lastCheck", ctx.getSharedPreferences("contacts", Context.MODE_PRIVATE).getLong("lastCheck", 0));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void contactsRequestPermission() {
        a.h.post(() -> a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS}, REQ_CONTACTS_RW));
    }

    /** Legt een nieuwe versie vast als er iets veranderd is; geeft het versienummer of 0. */
    @JavascriptInterface public String contactsSnapshot() {
        if (!contactsRead()) return "{\"error\":\"Geen toegang tot contacten\"}";
        try {
            ContactsJob.ensureScheduled(ctx);
            return new JSONObject().put("v", Contacts.snapshot(ctx)).toString();
        } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String contactsList(String q) {
        try { return Contacts.listJson(ctx, q); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String contactsDetail(String key, String id) {
        try { return Contacts.detailJson(ctx, key, id == null || id.isEmpty() ? -1 : Long.parseLong(id)); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String contactsVersions() {
        try { return Contacts.versionsJson(ctx); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String contactsVersion(String v) {
        try { return Contacts.versionJson(ctx, Integer.parseInt(v)); } catch (Exception e) { return errJson(e); }
    }

    @JavascriptInterface public String contactsRestore(String v, String key) {
        if (ctx.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return "Geef eerst toestemming om contacten te wijzigen";
        try {
            String n = Contacts.restoreRemoved(ctx, Integer.parseInt(v), key);
            Contacts.snapshot(ctx);
            return "ok:" + n;
        } catch (Exception e) { return e.getMessage() != null ? e.getMessage() : "Terugzetten mislukt"; }
    }

    @JavascriptInterface public String contactsExport(String v) {
        try { return "ok:" + Contacts.export(ctx, Integer.parseInt(v)); }
        catch (Exception e) { return e.getMessage() != null ? e.getMessage() : "Exporteren mislukt"; }
    }

    /** Opent de contacten-app met een nieuw contact waarin dit nummer al is ingevuld. */
    @JavascriptInterface public void contactsAddNumber(String number) {
        a.h.post(() -> {
            try {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.ContactsContract.Contacts.CONTENT_URI);
                i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number);
                a.startActivity(i);
            } catch (Exception e) {
                Toast.makeText(a, Taal.tx(a, "Contacten-app openen lukt niet"), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Opent de contacten-app om een contact te bewerken (key) of een nieuw contact te maken (leeg). */
    @JavascriptInterface public void contactsEdit(String key, String id) {
        a.h.post(() -> {
            try {
                android.content.Intent i;
                if (key == null || key.isEmpty()) {
                    i = new android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.ContactsContract.Contacts.CONTENT_URI);
                } else {
                    android.net.Uri u = android.provider.ContactsContract.Contacts.getLookupUri(Long.parseLong(id), key);
                    i = new android.content.Intent(android.content.Intent.ACTION_EDIT).setDataAndType(u, android.provider.ContactsContract.Contacts.CONTENT_ITEM_TYPE);
                    i.putExtra("finishActivityOnSaveCompleted", true);
                }
                a.startActivity(i);
            } catch (Exception e) {
                Toast.makeText(a, Taal.tx(a, "Contacten-app openen lukt niet"), Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override void toestemming(int req, boolean ja) { if (req == REQ_CONTACTS_RW) a.js("onContactsChanged", ""); }
}
