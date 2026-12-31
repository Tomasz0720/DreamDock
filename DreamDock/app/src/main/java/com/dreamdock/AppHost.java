package com.dreamdock;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import rikka.shizuku.Shizuku;

/** Keeps the connection to {@link ShellService}. Main thread, except shell() and notice(). */
final class AppHost {
    static final String SHIZUKU = "moe.shizuku.privileged.api";
    static final int ASK = 71;

    private final Context context;
    private final Shizuku.UserServiceArgs args;
    /** One at a time for all apps, so a display is always gone before the next one is made. */
    final java.util.concurrent.ExecutorService calls = java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile IShell shell;
    private boolean bound;

    AppHost(Context c) {
        context = c.getApplicationContext();
        args = new Shizuku.UserServiceArgs(new ComponentName(context.getPackageName(), ShellService.class.getName()))
                .daemon(false).processNameSuffix("apps").tag("apps").version(3);
    }

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(SHIZUKU, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }
    static boolean running() { try { return Shizuku.pingBinder() && !Shizuku.isPreV11(); } catch (RuntimeException e) { return false; } }
    static boolean allowed() { try { return running() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; } catch (RuntimeException e) { return false; } }

    /** What is still missing before phone apps can open, or null. */
    static String notice(Context c) {
        if (Build.VERSION.SDK_INT < 29) return "Phone apps in windows need Android 10 or newer";
        if (allowed()) return null;
        if (!installed(c)) return "Set up phone apps in DreamDock on your phone first";
        return running() ? "Allow phone apps in DreamDock on your phone first" : "Start Shizuku on your phone to open phone apps";
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) { if (b != null && b.pingBinder()) shell = IShell.Stub.asInterface(b); }
        @Override public void onServiceDisconnected(ComponentName n) { shell = null; bound = false; }
    };

    private final Shizuku.OnBinderReceivedListener arrived = new Shizuku.OnBinderReceivedListener() { @Override public void onBinderReceived() { bind(); } };

    void start() { Shizuku.addBinderReceivedListenerSticky(arrived); }

    private void bind() {
        if (bound || !allowed() || Build.VERSION.SDK_INT < 29) return;
        try { Shizuku.bindUserService(args, connection); bound = true; } catch (RuntimeException ignored) { }
    }

    /** Closes whatever is still open first. */
    void stop() {
        calls.execute(new Runnable() { @Override public void run() { new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { @Override public void run() { unbind(); } }); } });
        calls.shutdown();
    }

    private void unbind() {
        Shizuku.removeBinderReceivedListener(arrived);
        if (bound) try { Shizuku.unbindUserService(args, connection, true); } catch (RuntimeException ignored) { }
        bound = false; shell = null;
    }

    IShell shell() { return shell; }
}
