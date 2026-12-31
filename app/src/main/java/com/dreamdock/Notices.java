package com.dreamdock;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import com.dreamdock.core.Host;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Reads music and notifications for the home screen widget. Nothing is stored or sent anywhere. */
public final class Notices extends NotificationListenerService {
    private static Notices running;

    @Override public void onListenerConnected() { running = this; }
    @Override public void onListenerDisconnected() { running = null; }
    @Override public void onDestroy() { running = null; super.onDestroy(); }

    static boolean allowed(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(new ComponentName(c, Notices.class).flattenToString());
    }

    private static MediaController player(Context c) {
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> all = m.getActiveSessions(new ComponentName(c, Notices.class));
            for (MediaController p : all) if (playing(p)) return p;
            return all.isEmpty() ? null : all.get(0);
        } catch (SecurityException e) { return null; }
    }
    private static boolean playing(MediaController p) { PlaybackState s = p.getPlaybackState(); return s != null && s.getState() == PlaybackState.STATE_PLAYING; }

    /** Main thread. */
    static void command(Context c, int what) {
        MediaController p = allowed(c) ? player(c) : null;
        if (p == null) return;
        MediaController.TransportControls t = p.getTransportControls();
        if (what < 0) t.skipToPrevious(); else if (what > 0) t.skipToNext(); else if (playing(p)) t.pause(); else t.play();
    }

    /** Main thread. Returns the old object when nothing changed. */
    static Host.Today read(Context c, Host.Today old) {
        Host.Today t = new Host.Today();
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) t.battery = 100*b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)/Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        t.allowed = allowed(c);
        if (t.allowed) {
            MediaController p = player(c);
            MediaMetadata m = p == null ? null : p.getMetadata();
            if (m != null) {
                t.track = m.getString(MediaMetadata.METADATA_KEY_TITLE);
                t.artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
                t.playing = playing(p);
                if (t.track != null && t.track.equals(old.track) && old.art != null) t.art = old.art;
                else {
                    Bitmap a = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (a == null) a = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    if (a != null) try {
                        Bitmap s = a.getConfig() == Bitmap.Config.HARDWARE ? a.copy(Bitmap.Config.ARGB_8888, false) : a;
                        t.art = Bitmap.createScaledBitmap(s, 200, 200, true);
                    } catch (RuntimeException ignored) { }
                }
            }
            t.notes = running == null ? new String[0][] : running.notes();
        }
        boolean same = t.battery == old.battery && t.allowed == old.allowed && eq(t.track, old.track) && eq(t.artist, old.artist)
                && t.playing == old.playing && t.art == old.art && Arrays.deepEquals(t.notes, old.notes);
        if (same) return old;
        t.version = old.version + 1;
        return t;
    }
    private static boolean eq(Object a, Object b) { return a == null ? b == null : a.equals(b); }

    private String[][] notes() {
        StatusBarNotification[] all;
        try { all = getActiveNotifications(); } catch (RuntimeException e) { return new String[0][]; }
        if (all == null) return new String[0][];
        List<StatusBarNotification> l = new ArrayList<>(Arrays.asList(all));
        Collections.sort(l, new Comparator<StatusBarNotification>() { @Override public int compare(StatusBarNotification a, StatusBarNotification b) { return Long.compare(b.getPostTime(), a.getPostTime()); } });
        List<String[]> out = new ArrayList<>();
        for (StatusBarNotification n : l) {
            Notification f = n.getNotification();
            if (n.isOngoing() || (f.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || f.visibility == Notification.VISIBILITY_SECRET) continue;
            CharSequence title = f.extras.getCharSequence(Notification.EXTRA_TITLE), text = f.extras.getCharSequence(Notification.EXTRA_TEXT);
            String line = (title == null ? "" : title) + (title != null && text != null ? ": " : "") + (text == null ? "" : text);
            if (line.trim().isEmpty()) continue;
            String app = n.getPackageName();
            try { app = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString(); } catch (PackageManager.NameNotFoundException ignored) { }
            out.add(new String[]{app, line.replace('\n', ' ')});
            if (out.size() == 3) break;
        }
        return out.toArray(new String[0][]);
    }
}
