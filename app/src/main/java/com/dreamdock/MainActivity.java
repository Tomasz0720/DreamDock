package com.dreamdock;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.dreamdock.core.Host;
import java.util.List;
import java.util.Locale;
import rikka.shizuku.Shizuku;

/** Setup screen. While it is open, putting the phone in the headset starts VR. */
public final class MainActivity extends Activity implements HeadsetWatcher.Listener {
    /** Set when VR was left with the phone still in the headset: stay out until it has been taken out. */
    static boolean waitForRemoval;

    private static final int TEXT = 0xFFFFFFFF, SOFT = 0xB3FFFFFF, GOOD = 0xFF7BE0A8, WAIT = 0x59FFFFFF, FILL = 0x1FFFFFFF;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private HeadsetWatcher watcher;
    private ControllerLink controller;
    private TextView headline, detail, gapText;
    private Button nfcButton;
    private Row remote, xbox, auto, apps, music, media, voice;
    private LinearLayout computers;
    private ControllerTestView test;
    private boolean dialogUp;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        watcher = new HeadsetWatcher(this, this);
        controller = ControllerLink.get(this);
        setContentView(build());
    }

    @Override protected void onStart() { super.onStart(); controller.acquire(); }
    @Override protected void onStop() { super.onStop(); controller.release(); }

    @Override protected void onResume() {
        super.onResume();
        watcher.resume(false);
        // If the phone is no longer in the headset, no tag turns up and the wait is over.
        if (waitForRemoval) main.postDelayed(released, 2500);
        refresh();
        poll.run();
    }

    @Override protected void onPause() { super.onPause(); watcher.pause(); main.removeCallbacks(poll); main.removeCallbacks(released); }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            test.show(controller.packet());
            String s = controller.status();
            if (!s.contentEquals(remote.sub.getText())) { remote.sub.setText(s); remote.good(controller.packet() != null); }
            main.postDelayed(this, 16);
        }
    };

    // ------------------------------------------------------------ headset

    @Override public void onHeadsetIn() {
        main.removeCallbacks(released);
        if (!waitForRemoval) startVr(true);
    }

    @Override public void onHeadsetOut() { main.postDelayed(released, 1500); }

    private final Runnable released = new Runnable() { @Override public void run() { waitForRemoval = false; refresh(); } };

    @Override public void onOtherTag(final String id) {
        if (dialogUp) return;
        dialogUp = true;
        new AlertDialog.Builder(this).setTitle("Is this your headset?")
                .setMessage("The phone found an NFC tag it doesn't recognise. If it's in your headset, DreamDock can remember it and start VR when it sees it. This works while DreamDock is open.")
                .setPositiveButton("Remember it", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { prefs.tag(id); refresh(); }
                })
                .setNegativeButton("Not my headset", null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface d) { dialogUp = false; } })
                .show();
    }

    private void startVr(boolean headset) { waitForRemoval = false; startActivity(new Intent(this, VrActivity.class).putExtra(VrActivity.FROM_HEADSET, headset)); }

    // ------------------------------------------------------------ starting by itself

    private ComponentName alias() { return new ComponentName(this, "com.dreamdock.HeadsetLaunch"); }

    private boolean aliasOn() { return getPackageManager().getComponentEnabledSetting(alias()) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED; }

    /** True when Android would hand the headset's link to us without asking. */
    private boolean autoReady() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_VIEW, StoreLinkActivity.HEADSET_LINK), PackageManager.MATCH_DEFAULT_ONLY);
        return aliasOn() && r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private boolean googleVrActive() {
        try {
            ApplicationInfo a = getPackageManager().getApplicationInfo(StoreLinkActivity.VR_SERVICES, 0);
            return a.enabled;
        } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private void setUpAuto() {
        if (googleVrActive()) {
            new AlertDialog.Builder(this).setTitle("Google VR Services is in the way")
                    .setMessage("Your headset opens Google's own VR app first, and it can also take over the controller. Disable or uninstall Google VR Services on the next screen, then come back here.")
                    .setPositiveButton("Open its settings", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + StoreLinkActivity.VR_SERVICES)));
                        }
                    }).setNegativeButton("Cancel", null).show();
            return;
        }
        if (aliasOn() && autoReady()) {
            getPackageManager().setComponentEnabledSetting(alias(), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            refresh();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Start VR by itself")
                .setMessage("The headset's tag asks the Play Store for Google's discontinued VR app. DreamDock can answer instead.\n\n"
                        + "On the next screen choose “DreamDock (start VR)”, then Always.\n\n"
                        + "Links to other apps in the Play Store will pass through DreamDock and open in the Play Store as usual. You can turn this off here.")
                .setPositiveButton("Continue", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        getPackageManager().setComponentEnabledSetting(alias(), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
                        // Give the package manager a moment to publish the change.
                        main.postDelayed(new Runnable() { @Override public void run() {
                            StoreLinkActivity.settingUpSince = SystemClock.elapsedRealtime();
                            open(new Intent(Intent.ACTION_VIEW, StoreLinkActivity.HEADSET_LINK));
                        } }, 600);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void open(Intent i) { try { startActivity(i); } catch (ActivityNotFoundException e) { StoreLinkActivity.settingUpSince = -1; } }

    // ------------------------------------------------------------ phone apps

    private final Shizuku.OnRequestPermissionResultListener answered = new Shizuku.OnRequestPermissionResultListener() {
        @Override public void onRequestPermissionResult(int code, int result) { refresh(); }
    };
    private final Shizuku.OnBinderReceivedListener started = new Shizuku.OnBinderReceivedListener() { @Override public void onBinderReceived() { refresh(); } };

    private void setUpApps() {
        if (AppHost.allowed()) return;
        if (AppHost.running()) {
            try {
                if (Shizuku.shouldShowRequestPermissionRationale()) openShizuku();       // refused for good earlier; change it there
                else Shizuku.requestPermission(AppHost.ASK);
            } catch (RuntimeException e) { openShizuku(); }
            return;
        }
        if (AppHost.installed(this)) {
            new AlertDialog.Builder(this).setTitle("Start Shizuku")
                    .setMessage("In Shizuku, choose “Start via Wireless debugging” and follow its steps, then come back and tap Allow.\n\nMost phones need this again after a restart.")
                    .setPositiveButton("Open Shizuku", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) { openShizuku(); } })
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Run phone apps in VR")
                .setMessage("Android doesn't let one app show another inside it. Shizuku, a free app by another developer, can grant that right.\n\n"
                        + (Build.VERSION.SDK_INT >= 37 ? "The original Shizuku has problems on Android 17, so this opens a version by another developer that supports it. If you have the original installed, remove it first.\n\n" : "")
                        + "It needs Android's developer options turned on, and some banking apps won't open while they are. Without it, popular apps open as websites instead.\n\nIt gives the apps you approve powerful access to your phone, so only approve apps you trust. DreamDock uses it to open apps in windows and send them your clicks and typing.")
                .setPositiveButton("Get Shizuku", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (Build.VERSION.SDK_INT >= 37) { open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/thedjchi/Shizuku/releases"))); return; }
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + AppHost.SHIZUKU)).setPackage("com.android.vending")); }
                        catch (ActivityNotFoundException e) { open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))); }
                    }
                }).setNegativeButton("Not now", null).show();
    }

    private void openShizuku() {
        Intent i = getPackageManager().getLaunchIntentForPackage(AppHost.SHIZUKU);
        if (i != null) open(i);
    }

    // ------------------------------------------------------------ computers

    private void editComputer(final int index) {
        final List<Host.Computer> l = prefs.computers();
        Host.Computer c = index < l.size() ? l.get(index) : new Host.Computer("", "", "");
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), 0);
        final EditText name = field(form, "Name, such as Desk PC", c.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText address = field(form, "Address, such as 192.168.1.20", c.address, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText password = field(form, "VNC password", c.password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(index < l.size() ? "Edit computer" : "Add a computer").setView(form)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String a = address.getText().toString().trim(), n = name.getText().toString().trim();
                        if (a.isEmpty()) return;
                        Host.Computer made = new Host.Computer(n.isEmpty() ? a : n, a, password.getText().toString());
                        if (index < l.size()) l.set(index, made); else l.add(made);
                        prefs.computers(l);
                        refresh();
                    }
                }).setNegativeButton("Cancel", null);
        if (index < l.size()) b.setNeutralButton("Remove", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { l.remove(index); prefs.computers(l); refresh(); }
        });
        b.show();
    }

    private EditText field(LinearLayout form, String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setText(value);
        e.setMinHeight(dp(52));
        form.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    // ------------------------------------------------------------ screen

    private void refresh() {
        boolean nfc = watcher.available(), nfcOff = nfc && !watcher.enabled();
        headline.setText(!nfc ? "Start VR, then put your phone in" : nfcOff ? "Turn on NFC" : waitForRemoval ? "Take your phone out" : "Put your phone in the headset");
        detail.setText(!nfc ? "This phone has no NFC, so it can't feel the headset." : nfcOff ? "The phone feels the headset through NFC."
                : waitForRemoval ? "You left VR. Next time you put the phone in, VR starts again." : "Lay it on the open flap, screen facing up.");
        nfcButton.setVisibility(nfcOff ? View.VISIBLE : View.GONE);

        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        remote.button(!controller.allowed() ? "Allow" : bt != null && !bt.isEnabled() ? "Turn on" : "Bluetooth");

        android.view.InputDevice pad = VrActivity.findPad();
        xbox.set(pad != null, pad != null ? pad.getName() + " is ready" : "Hold its pair button, then add it in Bluetooth", "Bluetooth");

        boolean google = googleVrActive(), on = autoReady() && !google;
        auto.set(on, google ? "Google VR Services answers your headset right now" : on ? "Starts from any screen while the phone is unlocked"
                : aliasOn() ? "Choose DreamDock, then Always" : "Opens VR even when DreamDock is closed", on ? "Turn off" : "Set up");
        auto.view.setVisibility(nfc ? View.VISIBLE : View.GONE);

        boolean old = Build.VERSION.SDK_INT < 29, allowed = AppHost.allowed(), running = AppHost.running();
        apps.set(allowed && !old, old ? "Needs Android 10 or newer" : allowed ? "Any app can open in a window" : running ? "Shizuku is running. One more tap."
                : AppHost.installed(this) ? "Shizuku isn't running" : "Popular apps open as websites. Real apps need developer mode.", allowed || old ? null : running ? "Allow" : AppHost.installed(this) ? "Start" : "Set up");

        boolean notes = Notices.allowed(this);
        music.set(notes, notes ? "Shown on the VR home screen" : "Show them on the VR home screen", notes ? null : "Allow");
        boolean v = VideoLibrary.allowed(this) && Phone.photosAllowed(this);
        media.set(v, v ? "Ready for the cinema and your own places" : "For the cinema and 360° places", v ? null : "Allow");
        boolean mic = Voice.allowed(this);
        voice.set(mic, mic ? "Use the microphone key on the VR keyboard" : "Uses the microphone only after you press its key. Your phone's speech service turns it into text and may use the internet.", mic ? null : "Allow");

        computers.removeAllViews();
        List<Host.Computer> l = prefs.computers();
        for (int i = 0; i < l.size(); i++) {
            final int k = i;
            Row r = new Row(l.get(i).name, new Runnable() { @Override public void run() { editComputer(k); } });
            r.set(true, l.get(i).address, "Edit");
            computers.addView(r.view);
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        Shizuku.removeRequestPermissionResultListener(answered);
        Shizuku.removeBinderReceivedListener(started);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        boolean denied = r.length > 0;
        for (int x : r) if (x == PackageManager.PERMISSION_GRANTED) denied = false;
        if (code == 1) controller.restart();
        // After two refusals Android no longer asks, so offer the settings page instead.
        if (denied && p.length > 0 && !shouldShowRequestPermissionRationale(p[0])) {
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
        refresh();
    }

    private View build() {
        Shizuku.addRequestPermissionResultListener(answered);
        Shizuku.addBinderReceivedListener(started);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(40), dp(20), dp(48));

        headline = text("", 34, TEXT, true);
        headline.setLineSpacing(0, 1.02f);
        detail = text("", 17, SOFT, false);
        page.addView(headline);
        page.addView(gap(detail, 10));
        nfcButton = button("Turn on NFC", false, new Runnable() { @Override public void run() { open(new Intent(Settings.ACTION_NFC_SETTINGS)); } });
        page.addView(gap(nfcButton, 20));
        page.addView(gap(button("Start VR now", true, new Runnable() { @Override public void run() { startVr(false); } }), 20));

        LinearLayout c = card(page, null);
        remote = new Row("Controller", new Runnable() { @Override public void run() {
            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (!controller.allowed()) requestPermissions(ControllerLink.permissions(), 1);
            else if (bt != null && !bt.isEnabled()) open(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            else open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } });
        c.addView(remote.view);
        test = new ControllerTestView(this);
        test.pointer.invertYaw = prefs.is(Prefs.INVERT_X);
        test.pointer.invertPitch = prefs.is(Prefs.INVERT_Y);
        c.addView(gap(test, 12));
        xbox = new Row("Xbox controller", new Runnable() { @Override public void run() { open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); } });
        c.addView(gap(xbox.view, 6));
        c.addView(toggle("I'm left-handed", Prefs.LEFT, null));
        c.addView(toggle("Flip pointer sideways", Prefs.INVERT_X, new Runnable() { @Override public void run() { test.pointer.invertYaw = prefs.is(Prefs.INVERT_X); prefs.setLook("flipX", prefs.is(Prefs.INVERT_X) ? 1 : 0); } }));
        c.addView(toggle("Flip pointer up and down", Prefs.INVERT_Y, new Runnable() { @Override public void run() { test.pointer.invertPitch = prefs.is(Prefs.INVERT_Y); prefs.setLook("flipY", prefs.is(Prefs.INVERT_Y) ? 1 : 0); } }));

        LinearLayout a = card(page, "In VR");
        auto = new Row("Start by itself", new Runnable() { @Override public void run() { setUpAuto(); } });
        apps = new Row("Phone apps", new Runnable() { @Override public void run() { setUpApps(); } });
        music = new Row("Music and notifications", new Runnable() { @Override public void run() { open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } });
        media = new Row("Videos and photos", new Runnable() { @Override public void run() { requestPermissions(VideoLibrary.permissions(), 2); } });
        voice = new Row("Voice typing", new Runnable() { @Override public void run() { requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 3); } });
        for (Row r : new Row[]{auto, apps, music, media, voice}) a.addView(r.view);
        a.addView(toggle("Leave VR when I take the phone out", Prefs.LEAVE, null));

        LinearLayout p = card(page, "Computer");
        p.addView(gap(text("See and control your computer in VR over your home Wi-Fi. Turn on screen sharing (VNC) there first: Screen Sharing on a Mac with a VNC password set, or a VNC server such as TightVNC on Windows. VNC isn't encrypted, so use it only on networks you trust.", 15, SOFT, false), 4));
        computers = column();
        p.addView(gap(computers, 6));
        p.addView(gap(button("Add a computer", false, new Runnable() { @Override public void run() { editComputer(Integer.MAX_VALUE); } }), 10));

        LinearLayout l = card(page, "Lenses");
        l.addView(toggle("My headset is the 2017 model", Prefs.MODEL_2017, null));
        l.addView(gap(text("The 2017 model came in charcoal, fog or coral. The 2016 one came in slate, snow or crimson.", 14, SOFT, false), 2));
        gapText = text("", 16, TEXT, false);
        l.addView(gap(gapText, 18));
        SeekBar bar = new SeekBar(this);
        bar.setMax(120);
        bar.setContentDescription("Distance between the two pictures");
        bar.setProgress(Math.round((prefs.lensGap() - 58)*10));
        bar.setMinimumHeight(dp(48));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) prefs.lensGap(58 + v/10f); showGap(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        l.addView(bar);
        l.addView(text("If you see double in VR, move this a little and try again.", 14, SOFT, false));
        showGap();
        l.addView(gap(button("Copy display details", false, new Runnable() { @Override public void run() {
            String s = Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", DreamDock 2.8.1\n" + prefs.report() + "\n" + controller.status();
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("DreamDock", s));
            Toast.makeText(MainActivity.this, "Copied", Toast.LENGTH_SHORT).show();
        } }), 18));
        l.addView(gap(text("If one side is black or something looks wrong, start VR for a few seconds, then copy this and send it along.", 14, SOFT, false), 8));

        ScrollView s = new ScrollView(this);
        s.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF24406E, 0xFF1B2547, 0xFF141A2E, 0xFF23365A}));
        s.setVerticalScrollBarEnabled(false);
        s.addView(page);
        getWindow().setStatusBarColor(0xFF24406E);
        getWindow().setNavigationBarColor(0xFF1E2C4C);
        return s;
    }

    private void showGap() { gapText.setText(String.format(Locale.getDefault(), "Picture spacing: %.1f mm", prefs.lensGap())); }

    /** Name, one line of explanation, a dot that turns green, and a button. */
    private final class Row {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final TextView sub;
        private final View dot = new View(MainActivity.this);
        private final Button button;

        Row(String title, Runnable action) {
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setMinimumHeight(dp(72));
            LinearLayout.LayoutParams d = new LinearLayout.LayoutParams(dp(10), dp(10));
            d.rightMargin = dp(14);
            view.addView(dot, d);
            LinearLayout words = column();
            words.addView(text(title, 17, TEXT, true));
            sub = text("", 14, SOFT, false);
            words.addView(sub);
            view.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            button = MainActivity.this.button("", false, action);
            button.setTextSize(15);
            button.setMinWidth(0); button.setMinimumWidth(0);
            button.setMinHeight(dp(48)); button.setMinimumHeight(dp(48));
            button.setPadding(dp(18), 0, dp(18), 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48));
            p.leftMargin = dp(12);
            view.addView(button, p);
            good(false);
        }
        void good(boolean on) { dot.setBackground(shape(on ? GOOD : WAIT, 5)); }
        void button(String label) { button.setVisibility(label == null ? View.GONE : View.VISIBLE); button.setText(label); }
        void set(boolean on, String text, String label) { good(on); sub.setText(text); button(label); }
    }

    private int dp(float v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private View gap(View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        v.setLayoutParams(p);
        return v;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.12f);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private GradientDrawable shape(int color, int radius) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g; }

    private LinearLayout card(LinearLayout page, String title) {
        LinearLayout c = column();
        GradientDrawable g = shape(FILL, 30);
        g.setStroke(Math.max(1, dp(.8f)), 0x26FFFFFF);
        c.setBackground(g);
        c.setPadding(dp(20), dp(title == null ? 10 : 20), dp(20), dp(18));
        if (title != null) c.addView(text(title, 21, TEXT, true));
        page.addView(gap(c, 20));
        return c;
    }

    private Button button(String label, boolean strong, final Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(strong ? 0xFF16203A : TEXT);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(56));
        b.setGravity(Gravity.CENTER);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(strong ? 0x30000000 : 0x40FFFFFF), shape(strong ? 0xFFFFFFFF : 0x2EFFFFFF, 28), null));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { action.run(); } });
        return b;
    }

    private Switch toggle(String label, final String key, final Runnable changed) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(TEXT);
        s.setMinHeight(dp(54));
        s.setChecked(prefs.is(key));
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) { prefs.set(key, on); if (changed != null) changed.run(); }
        });
        return s;
    }
}
