package nl.rene.tools;

import nl.rene.kern.Taal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

/**
 * Audio en video uit de Documentlezer afspelen (een bestand dat je koos, uit "Openen met", uit een zip of een bijlage).
 * Niet geëxporteerd: alleen de app zelf opent dit. Een bestand van een andere app krijgt het leesrecht dat die app gaf
 * (doorgegeven door DocOpenActivity); een bestand uit een zip of bijlage staat tijdelijk in de cache van de lezer.
 */
public class MediaKijkActivity extends Activity {
    static final String EXTRA_NAAM = "naam";

    static void start(Context c, Uri u, String naam, boolean leesrecht) {
        Intent i = new Intent(c, MediaKijkActivity.class).setData(u).putExtra(EXTRA_NAAM, naam == null ? "" : naam);
        if (leesrecht) i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private VideoView video;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri u = getIntent() == null ? null : getIntent().getData();
        if (u == null || !toegestaan(u)) { Toast.makeText(this, Taal.tx(this, "Dit bestand kan niet worden geopend"), Toast.LENGTH_LONG).show(); finish(); return; }
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        f.addView(video, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        TextView naam = new TextView(this);
        naam.setTextColor(Color.WHITE);
        naam.setPadding(32, 48, 32, 16);
        naam.setText(getIntent().getStringExtra(EXTRA_NAAM));
        f.addView(naam, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        setContentView(f);
        setTitle(Taal.t(this, "Afspelen"));
        MediaController mc = new MediaController(this);
        mc.setAnchorView(video);
        video.setMediaController(mc);
        video.setOnPreparedListener(mp -> { mc.show(0); video.start(); });
        video.setOnErrorListener((mp, w, x) -> { Toast.makeText(this, Taal.tx(this, "Dit bestand kan niet worden afgespeeld"), Toast.LENGTH_LONG).show(); finish(); return true; });
        video.setVideoURI(u);
    }

    /** Alleen een bestand van een andere app (content, met doorgegeven leesrecht), uit de eigen werkmap van de lezer of van Bestanden. */
    private boolean toegestaan(Uri u) {
        if ("file".equals(u.getScheme())) {
            try {
                java.io.File f = new java.io.File(u.getPath()).getCanonicalFile(), d = DocLezerBridge.werkMap(this).getCanonicalFile();
                return d.equals(f.getParentFile()) && f.isFile();
            } catch (Exception e) { return false; }
        }
        if ("content".equals(u.getScheme()) && PdfProvider.AUTH.equals(u.getAuthority())) { // een bestand dat Bestanden zelf klaarzette
            Bron.Bestand b = PdfProvider.bronVan(u);
            return b != null && "bestand".equals(b.bron) && b.bestand != null && b.bestand.isFile();
        }
        if (!"content".equals(u.getScheme())) return false;
        try { PdfTools.checkUri(this, u); return true; } catch (Exception e) { return false; }
    }

    @Override protected void onPause() { super.onPause(); if (video != null && video.isPlaying()) video.pause(); }
    @Override protected void onDestroy() { if (video != null) video.stopPlayback(); super.onDestroy(); }
}
