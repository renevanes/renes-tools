package nl.rene.tools;

import nl.rene.kern.Doorwerken;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.io.File;

/** Brugfuncties voor Gesprekken opnemen ({@link BrugDeel}). */
public class RecorderBridge extends BrugDeel {
    RecorderBridge(MainActivity act) { super(act); }

    // ----- Handmatige microfoonopname -----
    @JavascriptInterface public String recorderState() { return CallRecordings.state(ctx); }
    @JavascriptInterface public void recorderCallAccessSettings() {
        a.h.post(() -> {
            try { a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception e) { a.openAppSettings(); }
        });
    }
    @JavascriptInterface public void recorderRequestPermissions() {
        a.h.post(() -> {
            java.util.ArrayList<String> permissions = new java.util.ArrayList<>();
            permissions.add(Manifest.permission.RECORD_AUDIO);
            permissions.add(Manifest.permission.READ_PHONE_STATE);
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            a.requestPermissions(permissions.toArray(new String[0]), MainActivity.REQ_MIC);
        });
    }
    @JavascriptInterface public String recorderSetAuto(boolean on) { return AutoCallRecording.setEnabled(ctx, on); }
    @JavascriptInterface public void recorderStart() {
        if (!PlayPolicy.allows(ctx, "recorder")) { a.js("onRecorderMessage", JSONObject.quote(PlayPolicy.unavailable(ctx))); return; }
        a.h.post(() -> {
            if (!a.hasWindowFocus()) { a.js("onRecorderMessage", JSONObject.quote("Start de opname vanuit het geopende opnamescherm")); return; }
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
                    (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
                a.js("onRecorderMessage", JSONObject.quote("Geef eerst toestemming voor de microfoon en opnamemelding")); return;
            }
            if ("recording".equals(Music.state)) { a.js("onRecorderMessage", JSONObject.quote("Stop eerst muziekherkenning via de microfoon")); return; }
            for (ModuleHaak k : ModuleHaak.alle()) {
                String bezet = k.microfoonBezet();
                if (bezet != null) { a.js("onRecorderMessage", JSONObject.quote(bezet)); return; }
            }
            if (!CallRecorderService.reserve()) { a.js("onRecorderMessage", JSONObject.quote("Er loopt al een opname")); return; }
            recorderStopPlayback();
            try {
                Intent intent = new Intent(a, CallRecorderService.class);
                a.startForegroundService(intent);
            } catch (Exception e) {
                CallRecorderService.busy = false;
                a.js("onRecorderMessage", JSONObject.quote("Android kon de opnameservice niet starten. Open de app en probeer opnieuw."));
            }
        });
    }
    @JavascriptInterface public void recorderStop() {
        a.h.post(() -> { if (CallRecorderService.busy) {
            try { a.startService(new Intent(a, CallRecorderService.class).setAction("stop")); }
            catch (Exception e) { a.js("onRecorderMessage", JSONObject.quote("Stop via de opnamemelding of open de app opnieuw")); }
        } });
    }
    private static volatile android.media.MediaPlayer recordingPlayer; // volatile: speelt() leest hem op een andere thread
    @JavascriptInterface public String recorderPlay(String id) {
        synchronized (RecorderBridge.class) {
            recorderStopPlayback();
            if (CallRecorderService.busy) return "Stop eerst de opname";
            try {
                File file = CallRecordings.resolve(ctx, id);
                recordingPlayer = new android.media.MediaPlayer();
                recordingPlayer.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
                recordingPlayer.setDataSource(file.getPath()); recordingPlayer.prepare();
                // Even voorrang op ander geluid (de radio pauzeert en gaat daarna verder); klaar = alles weer vrijgeven
                android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    // Gesprek of andere app neemt het geluid over: stoppen
                    recFocus = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setOnAudioFocusChangeListener(ch -> { if (ch == android.media.AudioManager.AUDIOFOCUS_LOSS || ch == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopRecordingPlayback(ctx); }).build();
                    am.requestAudioFocus(recFocus);
                }
                recordingPlayer.setOnCompletionListener(mp -> recorderStopPlayback());
                if (recNoisy == null) {
                    recNoisy = new NoisyStop();
                    android.content.IntentFilter f = new android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                    ctx.registerReceiver(recNoisy, f, Context.RECEIVER_NOT_EXPORTED);
                }
                recordingPlayer.start(); return "";
            } catch (Exception e) { recorderStopPlayback(); return "Afspelen lukt niet"; }
        }
    }
    private static android.media.AudioFocusRequest recFocus;
    private static NoisyStop recNoisy;
    /** Koptelefoon eruit: stoppen in plaats van ineens over de luidspreker. */
    static final class NoisyStop extends android.content.BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { stopRecordingPlayback(c); }
    }
    @JavascriptInterface public void recorderStopPlayback() { stopRecordingPlayback(ctx); }

    static boolean speelt() { return recordingPlayer != null; }
    static void stopRecordingPlayback(Context c) {
        synchronized (RecorderBridge.class) {
            if (recordingPlayer != null) { try { recordingPlayer.release(); } catch (Exception ignored) { } recordingPlayer = null; }
            android.media.AudioManager am = (android.media.AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
            if (recFocus != null && am != null) am.abandonAudioFocusRequest(recFocus);
            recFocus = null;
            if (recNoisy != null) { try { c.getApplicationContext().unregisterReceiver(recNoisy); } catch (Exception ignored) { } recNoisy = null; }
        }
    }
    @JavascriptInterface public void recorderShare(String id) {
        a.h.post(() -> { try {
            CallRecordings.resolve(ctx, id);
            Uri uri = new Uri.Builder().scheme("content").authority("nl.rene.tools.recordings").appendPath(id).build();
            Intent share = new Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(android.content.ClipData.newUri(ctx.getContentResolver(), "Gespreksopname", uri));
            a.startActivity(Intent.createChooser(share, "Opname delen"));
        } catch (Exception e) { a.js("onRecorderMessage", JSONObject.quote("Delen lukt niet")); } });
    }
    @JavascriptInterface public String recorderDelete(String id) {
        try { recorderStopPlayback(); if (!CallRecordings.resolve(ctx, id).delete()) return "Opname verwijderen lukt niet"; return ""; }
        catch (Exception e) { return "Opname niet gevonden"; }
    }
    @JavascriptInterface public String recorderExport(String id) {
        try { CallRecordings.resolve(ctx, id); } catch (Exception e) { return "Opname niet gevonden"; }
        if (DoelMap.destUri(ctx) == null) return "Kies eerst een backup-map";
        new Thread(Doorwerken.door("recording-export", App.veilig(() -> {
            String result;
            try { CallRecordings.export(ctx, id); result = "✓ Opname geëxporteerd naar Gespreksopnames"; }
            catch (Exception e) { result = "Opname exporteren mislukt; controleer de backup-map"; }
            a.js("onRecorderMessage", JSONObject.quote(result));
        })), "recording-export").start();
        return "";
    }
}
