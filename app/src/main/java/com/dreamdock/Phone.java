package com.dreamdock;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;
import com.dreamdock.core.Host;
import com.dreamdock.core.Paint2D;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Installed apps and 360° photos, read in the background. */
final class Phone {
    private final Context context;
    volatile List<Host.App> apps;
    volatile List<Host.Photo> photos;
    private volatile Paint2D picture;
    private volatile boolean stopped;

    Phone(Context c) { context = c.getApplicationContext(); }

    void load() {
        new Thread("apps") { @Override public void run() { readApps(); } }.start();
        new Thread("photos") { @Override public void run() { readPhotos(); } }.start();
    }
    void stop() { stopped = true; }

    /** Apps whose website does much the same. */
    private static final String[] SITES = {
        "com.google.android.youtube", "www.youtube.com", "com.google.android.apps.youtube.music", "music.youtube.com",
        "com.google.android.gm", "mail.google.com", "com.google.android.apps.maps", "www.google.com/maps",
        "com.google.android.apps.photos", "photos.google.com", "com.google.android.calendar", "calendar.google.com",
        "com.google.android.apps.docs", "drive.google.com", "com.google.android.apps.docs.editors.docs", "docs.google.com/document",
        "com.google.android.apps.docs.editors.sheets", "docs.google.com/spreadsheets", "com.google.android.apps.docs.editors.slides", "docs.google.com/presentation",
        "com.google.android.keep", "keep.google.com", "com.google.android.apps.magazines", "news.google.com",
        "com.google.android.apps.bard", "gemini.google.com", "com.google.android.apps.tachyon", "meet.google.com",
        "com.openai.chatgpt", "chatgpt.com", "com.anthropic.claude", "claude.ai",
        "com.spotify.music", "open.spotify.com", "com.soundcloud.android", "soundcloud.com", "tv.twitch.android.app", "www.twitch.tv",
        "com.instagram.android", "www.instagram.com", "com.instagram.barcelona", "www.threads.com", "com.facebook.katana", "www.facebook.com",
        "com.twitter.android", "x.com", "com.reddit.frontpage", "www.reddit.com", "com.zhiliaoapp.musically", "www.tiktok.com",
        "com.pinterest", "www.pinterest.com", "com.linkedin.android", "www.linkedin.com", "com.tumblr", "www.tumblr.com", "xyz.blueskyweb.app", "bsky.app",
        "com.whatsapp", "web.whatsapp.com", "org.telegram.messenger", "web.telegram.org", "com.discord", "discord.com/app", "com.Slack", "app.slack.com",
        "com.microsoft.teams", "teams.microsoft.com", "com.microsoft.office.outlook", "outlook.live.com", "com.microsoft.skydrive", "onedrive.live.com",
        "notion.id", "www.notion.so", "com.todoist", "app.todoist.com", "com.trello", "trello.com", "com.figma.mirror", "www.figma.com",
        "com.amazon.mShop.android.shopping", "www.amazon.com", "com.ebay.mobile", "www.ebay.com", "org.wikipedia", "en.wikipedia.org",
        "com.medium.reader", "medium.com", "com.duolingo", "www.duolingo.com", "com.imdb.mobile", "www.imdb.com", "com.github.android", "github.com"};

    private static String site(String name) {
        for (int i = 0; i < SITES.length; i += 2) if (SITES[i].equals(name)) return "https://" + SITES[i + 1];
        return null;
    }

    private void readApps() {
        PackageManager pm = context.getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<Host.App> out = new ArrayList<>();
        List<ResolveInfo> kept = new ArrayList<>();
        for (ResolveInfo r : found) if (!r.activityInfo.packageName.equals(context.getPackageName())) kept.add(r);
        final PackageManager p = pm;
        Collections.sort(kept, new ResolveInfo.DisplayNameComparator(p));
        for (ResolveInfo r : kept) out.add(new Host.App(r.activityInfo.packageName + "/" + r.activityInfo.name, r.loadLabel(pm).toString()));
        for (Host.App a : out) a.web = site(a.id.substring(0, a.id.indexOf('/')));
        if (Build.VERSION.SDK_INT >= 29) out.add(0, new Host.App("", "Desktop"));
        int shift = out.size() - kept.size();
        for (int i = 0; i < kept.size() && !stopped; i++) {
            try {
                Drawable d = kept.get(i).loadIcon(pm);
                Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                if (d instanceof AdaptiveIconDrawable) {
                    // Icons are drawn half as large again as the part that is meant to be seen.
                    AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
                    for (Drawable layer : new Drawable[]{a.getBackground(), a.getForeground()}) if (layer != null) {
                        layer.setBounds(-48, -48, 240, 240);
                        layer.draw(c);
                    }
                } else {
                    c.drawColor(0xFFF2F3F5);
                    d.setBounds(34, 34, 158, 158);
                    d.draw(c);
                }
                out.get(i + shift).icon = b;
            } catch (RuntimeException | OutOfMemoryError ignored) { }
        }
        apps = out;                              // only once complete, so the home screen is built once
    }

    static boolean photosAllowed(Context c) {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
        return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
                || Build.VERSION.SDK_INT >= 34 && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
    }

    private static Uri uri(String id) { return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Long.parseLong(id)); }

    private void readPhotos() {
        List<Host.Photo> out = new ArrayList<>();
        if (photosAllowed(context)) {
            String[] cols = {MediaStore.Images.Media._ID, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT};
            try (Cursor q = context.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, MediaStore.Images.Media.WIDTH + ">=2000", null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                while (q != null && q.moveToNext() && out.size() < 60) {
                    float r = q.getInt(1)/(float) Math.max(1, q.getInt(2));
                    if (r > 1.94f && r < 2.06f) out.add(new Host.Photo(String.valueOf(q.getLong(0))));
                }
            } catch (RuntimeException ignored) { }
        }
        photos = out;
        for (Host.Photo p : out) {
            if (stopped) return;
            try {
                Bitmap b = Build.VERSION.SDK_INT >= 29 ? context.getContentResolver().loadThumbnail(uri(p.id), new Size(400, 300), null) : decode(p.id, 400);
                if (b != null && b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false);
                p.thumb = b;
            } catch (Exception ignored) { }
        }
    }

    private Bitmap decode(String id, int most) throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri(id))) { BitmapFactory.decodeStream(in, null, o); }
        o.inJustDecodeBounds = false;
        for (o.inSampleSize = 1; o.outWidth/o.inSampleSize > most; ) o.inSampleSize *= 2;
        try (InputStream in = context.getContentResolver().openInputStream(uri(id))) { return BitmapFactory.decodeStream(in, null, o); }
    }

    void loadPhoto(final String id) {
        new Thread("photo") { @Override public void run() {
            try { Bitmap b = decode(id, 4096); if (b != null) picture = new CanvasPaint(b); } catch (Exception | OutOfMemoryError ignored) { }
        } }.start();
    }

    Paint2D takePhoto() { Paint2D p = picture; if (p != null) picture = null; return p; }
}
