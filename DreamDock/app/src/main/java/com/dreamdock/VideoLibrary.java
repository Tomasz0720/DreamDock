package com.dreamdock;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;
import com.dreamdock.core.Video;
import java.util.ArrayList;
import java.util.List;

/** Newest videos on the phone, read in the background. */
final class VideoLibrary {
    private static final int LIMIT = 120;
    volatile List<Video> videos;
    private volatile boolean stopped;

    static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) return new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED};
        if (Build.VERSION.SDK_INT >= 33) return new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    /** On Android 14 and later, access to a hand-picked selection also counts. */
    static boolean allowed(Context c) {
        String video = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return c.checkSelfPermission(video) == PackageManager.PERMISSION_GRANTED
                || Build.VERSION.SDK_INT >= 34 && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
    }

    static Uri uri(Video v) { return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(v.id)); }

    void load(final Context c) {
        if (!allowed(c)) return;
        new Thread("videos") { @Override public void run() { read(c.getApplicationContext()); } }.start();
    }

    void stop() { stopped = true; }

    private void read(Context c) {
        List<Video> out = new ArrayList<>();
        String[] cols = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT};
        try (Cursor q = c.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            while (q != null && q.moveToNext() && out.size() < LIMIT) {
                String name = q.getString(1);
                out.add(new Video(String.valueOf(q.getLong(0)), name == null ? "Video" : name, q.getInt(2), q.getInt(3), q.getInt(4)));
            }
        } catch (RuntimeException e) {
            // An unreadable library shows up as empty rather than ending VR.
        }
        videos = out;
        for (Video v : out) {
            if (stopped) return;
            try {
                Bitmap b = Build.VERSION.SDK_INT >= 29 ? c.getContentResolver().loadThumbnail(uri(v), new Size(320, 180), null)
                        : MediaStore.Video.Thumbnails.getThumbnail(c.getContentResolver(), Long.parseLong(v.id), MediaStore.Video.Thumbnails.MINI_KIND, null);
                if (b != null && b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false);
                v.thumb = b;
            } catch (Exception ignored) { }
        }
    }
}
