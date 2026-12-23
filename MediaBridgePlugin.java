package com.miniaturemusic.v2;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.widget.RemoteViews;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import androidx.core.content.ContextCompat;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.*;
import java.nio.charset.StandardCharsets;

@CapacitorPlugin(name = "MediaBridge")
public class MediaBridgePlugin extends Plugin {
    private MediaSession session;
    private OutputStream out;
    private Uri pending;
    private String title = "", artist = "";
    private Bitmap cover;
    private static final String TAP = "com.miniaturemusic.v2.CONTROL";
    private final BroadcastReceiver taps = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { send(i.getStringExtra("a"), 0); }
    };

    @Override
    public void load() {
        ContextCompat.registerReceiver(getContext(), taps, new IntentFilter(TAP),
            ContextCompat.RECEIVER_NOT_EXPORTED);
        session = new MediaSession(getContext(), "Miniature");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { send("play", 0); }
            @Override public void onPause() { send("pause", 0); }
            @Override public void onSkipToNext() { send("nexttrack", 0); }
            @Override public void onSkipToPrevious() { send("previoustrack", 0); }
            @Override public void onSeekTo(long ms) { send("seekto", ms / 1000.0); }
        });
    }

    private void send(String action, double time) {
        JSObject o = new JSObject();
        o.put("action", action);
        o.put("seekTime", time);
        notifyListeners("control", o);
    }

    // Song details that Bluetooth devices (car, scooter) read
    @PluginMethod
    public void metadata(PluginCall call) {
        MediaMetadata.Builder b = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, call.getString("title", ""))
            .putString(MediaMetadata.METADATA_KEY_ARTIST, call.getString("artist", ""))
            .putString(MediaMetadata.METADATA_KEY_ALBUM, call.getString("album", ""))
            .putLong(MediaMetadata.METADATA_KEY_DURATION, (long) (call.getDouble("duration", 0.0) * 1000));
        title = call.getString("title", "");
        artist = call.getString("artist", "");
        cover = null;
        String art = call.getString("art", "");
        if (art.startsWith("data:")) {
            byte[] raw = Base64.decode(art.substring(art.indexOf(',') + 1), Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            cover = bmp;
            if (bmp != null) b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp);
        }
        session.setMetadata(b.build());
        call.resolve();
    }

    @PluginMethod
    public void state(PluginCall call) {
        boolean playing = call.getBoolean("playing", false);
        long pos = (long) (call.getDouble("position", 0.0) * 1000);
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                pos, playing ? 1f : 0f)
            .build());
        session.setActive(true);
        show(playing);
        call.resolve();
    }

    private Notification.Action button(int icon, String label, String action, int id) {
        Intent i = new Intent(TAP).setPackage(getContext().getPackageName()).putExtra("a", action);
        PendingIntent p = PendingIntent.getBroadcast(getContext(), id, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(icon, label, p).build();
    }

    // The player card in the notification bar and on the lock screen
    private void show(boolean playing) {
        NotificationManager nm = (NotificationManager)
            getContext().getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder n;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                "miniature_player", "Player", NotificationManager.IMPORTANCE_LOW));
            n = new Notification.Builder(getContext(), "miniature_player");
        } else {
            n = new Notification.Builder(getContext());
        }
        Intent open = getContext().getPackageManager()
            .getLaunchIntentForPackage(getContext().getPackageName());
        n.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title).setContentText(artist).setLargeIcon(cover)
            .setContentIntent(PendingIntent.getActivity(getContext(), 0, open,
                PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true).setOngoing(playing)
            .addAction(button(android.R.drawable.ic_media_previous, "Previous", "previoustrack", 1))
            .addAction(button(playing ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play, playing ? "Pause" : "Play",
                playing ? "pause" : "play", 2))
            .addAction(button(android.R.drawable.ic_media_next, "Next", "nexttrack", 3))
            .setStyle(new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        nm.notify(77, n.build());
        widget(playing);
    }

    private void widget(boolean playing) {
        Context c = getContext();
        RemoteViews v = MiniWidget.base(c);
        v.setTextViewText(R.id.w_title, title);
        v.setTextViewText(R.id.w_artist, artist);
        v.setImageViewBitmap(R.id.w_art, cover == null ? null
            : Bitmap.createScaledBitmap(cover, 200, 200, true));
        v.setImageViewResource(R.id.w_play, playing
            ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        v.setOnClickPendingIntent(R.id.w_prev, tap("previoustrack", 1));
        v.setOnClickPendingIntent(R.id.w_play, tap(playing ? "pause" : "play", 2));
        v.setOnClickPendingIntent(R.id.w_next, tap("nexttrack", 3));
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, MiniWidget.class), v);
    }

    private PendingIntent tap(String action, int id) {
        Intent i = new Intent(TAP).setPackage(getContext().getPackageName()).putExtra("a", action);
        return PendingIntent.getBroadcast(getContext(), id, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // Backup is written in pieces so large libraries don't run out of memory
    @PluginMethod
    public void backupStart(PluginCall call) {
        try {
            String name = call.getString("name", "miniature-backup.jsonl");
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
                pending = getContext().getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = getContext().getContentResolver().openOutputStream(pending);
            } else {
                // Older Android: this folder is deleted on uninstall, so copy the file out
                File dir = getContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                out = new FileOutputStream(new File(dir, name));
            }
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void backupWrite(PluginCall call) {
        try {
            out.write(call.getString("text", "").getBytes(StandardCharsets.UTF_8));
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void backupEnd(PluginCall call) {
        try { out.close(); call.resolve(); }
        catch (Exception e) { call.reject(e.getMessage()); }
    }

    @Override
    protected void handleOnDestroy() { 
        AppWidgetManager.getInstance(getContext()).updateAppWidget(
            new ComponentName(getContext(), MiniWidget.class), MiniWidget.base(getContext()));
        getContext().unregisterReceiver(taps);
        ((NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE)).cancel(77);
        if (session != null) session.release();
    }
}
