package com.dreamdock;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Build;
import android.os.Message;
import android.os.SystemClock;
import android.view.ActionMode;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import com.dreamdock.core.Content;
import com.dreamdock.core.Spatial;
import com.dreamdock.core.World;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A web page inside a window, drawn on a private virtual display. */
final class WebContent extends SurfaceContent implements Content.Web {
    private static final int DPI = 200;
    private static final String TYPE = "(function(t){var e=document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(e)document.execCommand('insertText',false,t);})(";
    private static final String FIELD = "(function(){var e=document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(!e)return false;if(e.isContentEditable||e.tagName=='TEXTAREA')return true;"
            + "return e.tagName=='INPUT'&&!/^(button|submit|reset|checkbox|radio|range|color|file|image|hidden)$/.test(e.type);})()";

    /** True in a text field or with something selected, so copying or pasting makes sense. */
    private static final String PICKED = "(function(){var e=document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(e&&(e.isContentEditable||e.tagName=='TEXTAREA'||e.tagName=='INPUT'&&!/^(button|submit|reset|checkbox|radio|range|color|file|image|hidden)$/.test(e.type)))return true;"
            + "return String(window.getSelection()).length>0;})()";
    private static final int MAX_TABS = 8;
    /** A hand is never quite still. Smaller movements than this don't turn a hold into a drag. */
    static final float HOLD = 26;

    /** One page. All tabs share the window's display; only the chosen one is visible. */
    private final class Tab {
        final WebView web;                       // main thread
        volatile String url, title = "", problem;
        volatile boolean canBack;
        boolean gone;
        Tab(WebView w, String address) { web = w; url = address; }
    }

    private final Activity activity;
    private VirtualDisplay display;              // main thread from here
    private Presentation window;
    private FrameLayout root, stage;             // the stage is the part of the display in use
    private WebView web;                         // the visible tab's
    private View full;
    private WebChromeClient.CustomViewCallback leaveFull;
    private long down;
    private ActionMode choosing;                 // Android's own copy and paste mode, with its menu hidden
    private boolean revealed;

    private volatile List<Tab> tabs = new ArrayList<>();     // replaced, never changed
    private volatile Tab tab;
    private volatile String first, startProblem;
    private volatile boolean wantsKeys, picked, choosingNow, muted, dark;
    private boolean pressed, dragging;           // GL thread
    private float lastX, lastY, startX, startY;

    private volatile boolean desktop;
    private volatile int textPercent;
    private String usual;                        // main thread: the browser's own description of itself

    WebContent(Activity a, String address, int w, int h, boolean desktop, int textPercent) {
        super(World.WEB_MAX_W, World.WEB_MAX_H);
        width = w; height = h;
        activity = a; first = address;
        this.desktop = desktop; this.textPercent = textPercent;
    }

    @Override public float[] used() { return new float[]{width/(float) bufferWidth, height/(float) bufferHeight}; }

    /** Only the page's layout changes. The display behind it stays as it is. */
    @Override public void resize(int w, int h) {
        width = Math.min(w, bufferWidth); height = Math.min(h, bufferHeight);
        ui(new Runnable() { @Override public void run() { stage.setLayoutParams(new FrameLayout.LayoutParams(width, height)); } });
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override void begin() {
        try {
            DisplayManager dm = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
            display = dm.createVirtualDisplay("DreamDock web", bufferWidth, bufferHeight, DPI, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            // The page's display may have the input focus, so buttons that arrive here belong to VR.
            window = new Presentation(activity, display.getDisplay()) {
                @Override public boolean dispatchKeyEvent(KeyEvent e) { return activity.dispatchKeyEvent(e); }
                @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return activity.dispatchGenericMotionEvent(e) || super.dispatchGenericMotionEvent(e); }
            };
            // The phone's own keyboard must not open over the VR picture.
            window.getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
            root = new FrameLayout(window.getContext());
            root.setBackgroundColor(0xFF15171C);      // a white flash hurts in the dark
            stage = new FrameLayout(window.getContext());
            stage.setAlpha(0);
            root.addView(stage, new FrameLayout.LayoutParams(width, height));
            window.setContentView(root);
            window.show();
            add(first).web.loadUrl(first);
            main.postDelayed(new Runnable() { @Override public void run() { reveal(); } }, 5000);
        } catch (RuntimeException e) {           // for example WebView being updated right now
            android.util.Log.w("DreamDock", "web", e);
            startProblem = "The browser couldn't start. Try again in a moment.";
        }
    }

    /** Main thread. Shows the page once it has something to show. */
    private void reveal() { if (!revealed && stage != null) { revealed = true; stage.animate().alpha(1).setDuration(250); } }

    // ------------------------------------------------------------ tabs (main thread)

    @SuppressLint("SetJavaScriptEnabled")
    private Tab add(String address) {
        final WebView v = new WebView(window.getContext()) {
            @Override public ActionMode startActionMode(ActionMode.Callback c, int type) { return super.startActionMode(hideMenu(c), type); }
            @Override public ActionMode startActionMode(ActionMode.Callback c) { return super.startActionMode(hideMenu(c)); }
        };
        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(true);       // links made for a new window open a tab
        if (usual == null) usual = s.getUserAgentString();
        s.setUserAgentString(agent());
        s.setTextZoom(textPercent);
        if (Build.VERSION.SDK_INT >= 33) s.setAlgorithmicDarkeningAllowed(dark);
        CookieManager.getInstance().setAcceptThirdPartyCookies(v, true);      // many sign-ins need them
        Tab t = new Tab(v, address);
        v.setWebViewClient(new Client(t));
        v.setWebChromeClient(new Chrome(t));
        stage.addView(v, new FrameLayout.LayoutParams(-1, -1));
        List<Tab> l = new ArrayList<>(tabs);
        l.add(t);
        tabs = l;
        if (muted) silence(t);
        choose(t);
        return t;
    }

    private void choose(Tab t) {
        if (leaveFull != null) leaveFull.onCustomViewHidden();
        endChoosing();
        for (Tab o : tabs) o.web.setVisibility(o == t ? View.VISIBLE : View.GONE);
        tab = t; web = t.gone ? null : t.web;
        wantsKeys = false;
        t.web.requestFocus();
    }

    private void remove(Tab t) {
        List<Tab> l = new ArrayList<>(tabs);
        int i = l.indexOf(t);
        if (i < 0 || l.size() < 2) return;
        l.remove(i);
        tabs = l;
        if (tab == t) choose(l.get(Math.min(i, l.size()-1)));
        stage.removeView(t.web);
        if (!t.gone) { t.gone = true; t.web.stopLoading(); t.web.destroy(); }
    }

    @Override public String[][] tabs() {
        List<Tab> l = tabs;
        String[][] out = new String[l.size()][];
        for (int i = 0; i < out.length; i++) out[i] = new String[]{l.get(i).title, l.get(i).url};
        return out;
    }
    @Override public int tab() { return Math.max(0, tabs.indexOf(tab)); }
    @Override public boolean newTab(final String address) {
        if (tabs.size() >= MAX_TABS) return false;
        main.post(new Runnable() { @Override public void run() { if (window != null && !closed && !tabs.isEmpty()) add(address).web.loadUrl(address); } });
        return true;
    }
    @Override public void selectTab(int i) { final List<Tab> l = tabs; if (i < l.size()) { final Tab t = l.get(i); main.post(new Runnable() { @Override public void run() { if (tabs.contains(t) && tab != t) choose(t); } }); } }
    @Override public void closeTab(int i) { final List<Tab> l = tabs; if (i < l.size()) { final Tab t = l.get(i); main.post(new Runnable() { @Override public void run() { remove(t); } }); } }

    @Override void end() {
        CookieManager.getInstance().flush();     // stay signed in next time
        web = null;
        if (stage != null) stage.removeAllViews();
        for (Tab t : tabs) if (!t.gone) { t.gone = true; t.web.stopLoading(); t.web.loadUrl("about:blank"); t.web.destroy(); }
        if (window != null) try { window.dismiss(); } catch (RuntimeException ignored) { }
        if (display != null) display.release();
    }

    void pause(boolean on) {
        for (Tab t : tabs) if (!t.gone) { if (on) t.web.onPause(); else t.web.onResume(); }
        if (on) CookieManager.getInstance().flush();
    }

    private final class Client extends WebViewClient {
        private final Tab t;
        Client(Tab t) { this.t = t; }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String s = r.getUrl().getScheme();
            return !"http".equals(s) && !"https".equals(s);      // links that open other apps would leave VR
        }
        @Override public void onPageStarted(WebView v, String u, Bitmap icon) { t.url = u; t.problem = null; if (t == tab) { wantsKeys = false; endChoosing(); } }
        @Override public void onPageCommitVisible(WebView v, String u) { reveal(); }
        @Override public void onPageFinished(WebView v, String u) { reveal(); }
        @Override public void doUpdateVisitedHistory(WebView v, String u, boolean reload) { t.url = u; t.canBack = v.canGoBack(); }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (r.isForMainFrame()) t.problem = "Can't open " + r.getUrl().getHost() + ". Check the address and your connection.";
        }
        @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
            t.problem = "The page used too much memory. Close it and open it again.";
            if (!t.gone) { t.gone = true; if (v == web) web = null; stage.removeView(v); v.destroy(); }
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        private final Tab t;
        Chrome(Tab t) { this.t = t; }
        /** Only after a click, so pages can't open windows by themselves. */
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean clicked, Message result) {
            if (!clicked || tabs.size() >= MAX_TABS) return false;
            ((WebView.WebViewTransport) result.obj).setWebView(add("").web);
            result.sendToTarget();
            return true;
        }
        @Override public void onCloseWindow(WebView v) { remove(t); }
        /** Protected music and video may play; camera, microphone and the rest stay off. */
        @Override public void onPermissionRequest(PermissionRequest r) {
            for (String s : r.getResources()) if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(s)) { r.grant(new String[]{s}); return; }
            r.deny();
        }
        @Override public void onReceivedTitle(WebView v, String t) { this.t.title = t == null ? "" : t; }
        @Override public void onShowCustomView(View v, CustomViewCallback c) {
            if (full != null || t != tab) { c.onCustomViewHidden(); return; }
            full = v; leaveFull = c;
            v.setBackgroundColor(Color.BLACK);
            stage.addView(v, new FrameLayout.LayoutParams(-1, -1));
        }
        @Override public void onHideCustomView() { if (full != null) { stage.removeView(full); full = null; leaveFull = null; } }
    }

    // ------------------------------------------------------------ Content

    @Override public String url() { Tab t = tab; return t == null ? first : t.url; }
    @Override public String title() { Tab t = tab; return t == null ? "" : t.title; }
    @Override public String message() { Tab t = tab; return startProblem != null ? startProblem : t != null && t.problem != null ? t.problem : drawn ? null : "Opening the browser…"; }

    // ------------------------------------------------------------ copy and paste

    /**
     * Holding a finger on text starts Android's selection, whose menu opens in a window of its own that the
     * remote can't reach. The selection is kept, the menu stays empty and VR shows its own buttons.
     */
    private ActionMode.Callback hideMenu(final ActionMode.Callback c) {
        return new ActionMode.Callback2() {
            @Override public boolean onCreateActionMode(ActionMode m, Menu menu) {
                boolean ok = c.onCreateActionMode(m, menu);
                menu.clear();
                if (ok) { choosing = m; choosingNow = true; }
                return ok;
            }
            @Override public boolean onPrepareActionMode(ActionMode m, Menu menu) { c.onPrepareActionMode(m, menu); menu.clear(); return true; }
            @Override public boolean onActionItemClicked(ActionMode m, MenuItem i) { return c.onActionItemClicked(m, i); }
            @Override public void onDestroyActionMode(ActionMode m) { c.onDestroyActionMode(m); if (choosing == m) { choosing = null; choosingNow = false; } }
            @Override public void onGetContentRect(ActionMode m, View v, Rect r) { if (c instanceof ActionMode.Callback2) ((ActionMode.Callback2) c).onGetContentRect(m, v, r); else super.onGetContentRect(m, v, r); }
        };
    }

    private void endChoosing() { picked = false; ActionMode m = choosing; choosing = null; choosingNow = false; if (m != null) m.finish(); }

    @Override public boolean selecting() { return choosingNow || picked; }

    /** Finds the focused element, also inside frames the page may look into, and passes it on with its window. */
    private static final String FOCUSED = "(function g(w){var e=w.document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(e&&e.tagName=='IFRAME')return g(e.contentWindow);return f(w,e);})(window)";
    /** The selected text, or null when the page can't tell. */
    private static final String SELECTED = "(function(){try{var f=function(w,e){if(e&&e.type=='password')return '';"
            + "if(e&&/^(INPUT|TEXTAREA)$/.test(e.tagName)&&e.selectionEnd>e.selectionStart)return e.value.substring(e.selectionStart,e.selectionEnd);"
            + "return String(w.getSelection())||null;};return " + FOCUSED + ";}catch(x){return null;}})()";
    /** True when the text went in. */
    private static final String INSERT = "(function(t){try{var f=function(w,e){return !!e&&w.document.execCommand('insertText',false,t);};return " + FOCUSED + ";}catch(x){return false;}})(";

    @Override public void edit(final int what) {
        ui(new Runnable() { @Override public void run() {
            final String own = Clip.own();
            if (what == ALL) shortcut(KeyEvent.KEYCODE_A);
            else if (what == PASTE) {
                if (own == null) { shortcut(KeyEvent.KEYCODE_V); endSoon(); }
                else web.evaluateJavascript(INSERT + JSONObject.quote(own) + ")", new ValueCallback<String>() { @Override public void onReceiveValue(String r) {
                    if (web == null) return;
                    if (!"true".equals(r)) { new Clip(activity).share(); shortcut(KeyEvent.KEYCODE_V); }
                    endSoon();
                } });
            } else web.evaluateJavascript(SELECTED, new ValueCallback<String>() { @Override public void onReceiveValue(String r) {
                if (web == null) return;
                String s = null;
                try { JSONArray a = new JSONArray("[" + r + "]"); if (!a.isNull(0)) s = a.getString(0); } catch (JSONException ignored) { }
                // Frames from other sites and pages that draw their own text still go through Android's clipboard.
                if (s == null) shortcut(what == CUT ? KeyEvent.KEYCODE_X : KeyEvent.KEYCODE_C);
                else if (!s.isEmpty()) { Clip.keep(s); if (what == CUT) press(KeyEvent.KEYCODE_DEL, 0); }
                endSoon();
            } });
        } });
    }
    /** The same shortcuts as on a computer, which work in every part of a page. */
    private void shortcut(int code) { press(code, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON); }
    private void press(int code, int with) {
        long t = SystemClock.uptimeMillis();
        for (int a = KeyEvent.ACTION_DOWN; a <= KeyEvent.ACTION_UP; a++) web.dispatchKeyEvent(new KeyEvent(t, t, a, code, 0, with, KeyCharacterMap.VIRTUAL_KEYBOARD, 0));
    }
    private void endSoon() { main.postDelayed(new Runnable() { @Override public void run() { endChoosing(); } }, 250); }

    // ------------------------------------------------------------ sound

    /**
     * Routes a page's own players through a level and a treble control for each ear. Skips anything that would
     * fall silent: protected media, and files from other sites that don't allow it. Nothing is made louder than it
     * was, which would distort, and the browser may keep a longer reserve of sound, so a busy moment doesn't crackle.
     */
    private static final String SPATIAL = "(function(v){try{var D=window.__dreamdock||(window.__dreamdock={l:[]});"
            + "document.querySelectorAll('video,audio').forEach(function(e){if(e.__dreamdock||e.paused||e.mediaKeys||e.readyState<2)return;var s=e.currentSrc||'';"
            + "if(s.indexOf('blob:')!=0&&new URL(s,location.href).origin!=location.origin)return;"
            + "if(!D.c)D.c=new AudioContext({latencyHint:'playback'});if(D.c.state!='running'){D.c.resume();return;}"
            + "e.__dreamdock=1;var c=D.c,n=c.createMediaElementSource(e),u=c.createGain(),p=c.createChannelSplitter(2),m=c.createChannelMerger(2),k={g:[],f:[]};"
            + "u.channelCount=2;u.channelCountMode='explicit';n.connect(u);u.connect(p);"
            + "for(var i=0;i<2;i++){var f=c.createBiquadFilter(),g=c.createGain();f.type='highshelf';f.frequency.value=1600;f.gain.value=0;p.connect(f,i);f.connect(g);g.connect(m,0,i);k.f.push(f);k.g.push(g);}"
            + "m.connect(c.destination);D.l.push(k);});"
            + "if(D.l.length&&String(v)!=D.v){D.v=String(v);var t=D.c.currentTime;D.l.forEach(function(k){for(var i=0;i<2;i++){"
            + "[[k.g[i].gain,v[i]],[k.f[i].gain,-v[i+2]]].forEach(function(q){q[0].cancelScheduledValues(t);q[0].setTargetAtTime(q[1],t,.12);});}});}"
            + "}catch(e){}})(";
    private static final String MUTE = "document.querySelectorAll('video,audio').forEach(function(e){e.muted=";
    private float lastAzimuth = 9;               // GL thread
    private boolean lastSpatial;
    private long lastHear;

    @Override public void hear(final float azimuth, final boolean spatial) {
        long now = SystemClock.uptimeMillis();
        boolean moved = Math.abs(azimuth - lastAzimuth) > .035f || spatial != lastSpatial;
        if (now - lastHear < (moved ? 120 : 1500)) return;     // also looks for new players now and then
        // Pages are left alone until the feature is wanted.
        if (!spatial && !lastSpatial && !muted) return;
        final boolean place = spatial || lastSpatial;
        lastHear = now; lastAzimuth = azimuth; lastSpatial = spatial;
        float[] e = Spatial.ears(spatial ? azimuth : 0);
        final String js = String.format(java.util.Locale.ROOT, "%s[%.3f,%.3f,%.1f,%.1f])", SPATIAL, e[0], e[1], e[2], e[3]);
        ui(new Runnable() { @Override public void run() {
            for (Tab t : tabs) if (!t.gone) {
                if (place) t.web.evaluateJavascript(js, null);
                if (muted && !WebSound.works) t.web.evaluateJavascript(MUTE + "true;})", null);
            }
        } });
    }

    @Override public boolean canMute() { return true; }
    @Override public boolean muted() { return muted; }
    @Override public void mute(boolean on) {
        muted = on;
        ui(new Runnable() { @Override public void run() { for (Tab t : tabs) if (!t.gone) silence(t); } });
    }
    private void silence(Tab t) { if (!WebSound.mute(t.web, muted)) t.web.evaluateJavascript(MUTE + muted + ";})", null); }

    /** Main thread: a game controller event for the page. */
    void controller(android.view.InputEvent e) {
        if (web == null) return;
        if (e instanceof KeyEvent) web.dispatchKeyEvent((KeyEvent) e); else if (e instanceof MotionEvent) web.dispatchGenericMotionEvent((MotionEvent) e);
    }

    private void ui(final Runnable r) { main.post(new Runnable() { @Override public void run() { if (web != null) r.run(); } }); }

    @Override public void open(final String a) {
        Tab t = tab;
        if (t != null) { t.url = a; t.title = ""; t.problem = null; }
        ui(new Runnable() { @Override public void run() { web.loadUrl(a); } });
    }
    /** Sites choose their layout by this text. */
    private String agent() {
        if (!desktop) return usual.replace("; wv", "").replaceFirst(" Version/\\S+", "").replace(" Mobile", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/(\\d+)").matcher(usual);
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + (m.find() ? m.group(1) : "140") + ".0.0.0 Safari/537.36";
    }

    @Override public boolean isDesktop() { return desktop; }
    @Override public void desktop(boolean on) {
        desktop = on;
        ui(new Runnable() { @Override public void run() { for (Tab t : tabs) if (!t.gone) t.web.getSettings().setUserAgentString(agent()); web.reload(); } });
    }
    @Override public void textSize(final int percent) {
        textPercent = percent;
        ui(new Runnable() { @Override public void run() { for (Tab t : tabs) if (!t.gone) t.web.getSettings().setTextZoom(percent); } });
    }

    @Override public void dark(final boolean on) {
        dark = on;
        ui(new Runnable() { @Override public void run() { if (Build.VERSION.SDK_INT >= 33) for (Tab t : tabs) if (!t.gone) t.web.getSettings().setAlgorithmicDarkeningAllowed(on); } });
    }

    @Override public void reload() { Tab t = tab; if (t != null) t.problem = null; ui(new Runnable() { @Override public void run() { web.reload(); } }); }
    @Override public void forward() { ui(new Runnable() { @Override public void run() { web.goForward(); } }); }

    @Override public boolean back() {
        Tab t = tab;
        if (full == null && (t == null || !t.canBack)) return false;
        ui(new Runnable() { @Override public void run() { if (leaveFull != null) leaveFull.onCustomViewHidden(); else web.goBack(); } });
        return true;
    }

    @Override public void pointer(final int action, float u, float v) {
        final float x = u*width, y = v*height;
        if (action == DOWN) { pressed = true; dragging = false; startX = x; startY = y; picked = false; }
        else if (action == MOVE && !dragging && Math.hypot(x-startX, y-startY) < HOLD) return;
        else if (action == MOVE) dragging = true;
        if (!pressed || action == MOVE && Math.abs(x-lastX) + Math.abs(y-lastY) < 1.5f) return;
        if (action == UP) pressed = false;
        lastX = x; lastY = y;
        final boolean still = !dragging;
        ui(new Runnable() { @Override public void run() {
            long now = SystemClock.uptimeMillis();
            if (action == DOWN) down = now;
            MotionEvent e = MotionEvent.obtain(down, now, action == DOWN ? MotionEvent.ACTION_DOWN : action == UP ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            root.dispatchTouchEvent(e);
            e.recycle();
            if (action == UP) main.postDelayed(new Runnable() { @Override public void run() { askField(); } }, 300);
            if (action == UP && still && now - down > 450) web.evaluateJavascript(PICKED, new ValueCallback<String>() { @Override public void onReceiveValue(String r) { picked = "true".equals(r); } });
        } });
    }

    private void askField() {
        if (web != null) web.evaluateJavascript(FIELD, new ValueCallback<String>() { @Override public void onReceiveValue(String r) { if ("true".equals(r)) wantsKeys = true; } });
    }
    @Override public boolean takeKeyboardRequest() { boolean w = wantsKeys; wantsKeys = false; return w; }

    @Override public void scroll(final float u, final float v, final float dx, final float dy) {
        ui(new Runnable() { @Override public void run() {
            MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
            p.id = 0; p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
            MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
            float k = height/(64f*DPI/160f);
            c.x = u*width; c.y = v*height;
            c.setAxisValue(MotionEvent.AXIS_HSCROLL, dx*k); c.setAxisValue(MotionEvent.AXIS_VSCROLL, -dy*k);
            long t = SystemClock.uptimeMillis();
            MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, 1, new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c}, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
            root.dispatchGenericMotionEvent(e);
            e.recycle();
        } });
    }

    @Override public void text(final String s) { ui(new Runnable() { @Override public void run() { web.evaluateJavascript(TYPE + JSONObject.quote(s) + ")", null); } }); }

    @Override public void key(final int k) {
        final int code = AppContent.code(k);
        ui(new Runnable() { @Override public void run() {
            if (k == ESCAPE && leaveFull != null) { leaveFull.onCustomViewHidden(); return; }
            long t = SystemClock.uptimeMillis();
            for (int a = KeyEvent.ACTION_DOWN; a <= KeyEvent.ACTION_UP; a++) web.dispatchKeyEvent(new KeyEvent(t, t, a, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0));
        } });
    }
}
