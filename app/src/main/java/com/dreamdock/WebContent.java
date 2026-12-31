package com.dreamdock;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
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
import com.dreamdock.core.World;
import org.json.JSONObject;

/** A web page inside a window, drawn on a private virtual display. */
final class WebContent extends SurfaceContent implements Content.Web {
    private static final int DPI = 200;
    private static final String TYPE = "(function(t){var e=document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(e)document.execCommand('insertText',false,t);})(";
    private static final String FIELD = "(function(){var e=document.activeElement;while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "if(!e)return false;if(e.isContentEditable||e.tagName=='TEXTAREA')return true;"
            + "return e.tagName=='INPUT'&&!/^(button|submit|reset|checkbox|radio|range|color|file|image|hidden)$/.test(e.type);})()";

    private final Activity activity;
    private VirtualDisplay display;              // main thread from here
    private Presentation window;
    private FrameLayout root, stage;             // the stage is the part of the display in use
    private WebView web;
    private View full;
    private WebChromeClient.CustomViewCallback leaveFull;
    private long down;

    private volatile String url, title = "", problem;
    private volatile boolean canBack, wantsKeys;
    private boolean pressed;                     // GL thread
    private float lastX, lastY;

    private volatile boolean desktop;
    private volatile int textPercent;
    private String usual;                        // main thread: the browser's own description of itself

    WebContent(Activity a, String address, int w, int h, boolean desktop, int textPercent) {
        super(World.WEB_MAX_W, World.WEB_MAX_H);
        width = w; height = h;
        activity = a; url = address;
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
            root.setBackgroundColor(Color.WHITE);
            web = new WebView(window.getContext());
            stage = new FrameLayout(window.getContext());
            stage.addView(web, new FrameLayout.LayoutParams(-1, -1));
            root.addView(stage, new FrameLayout.LayoutParams(width, height));
            window.setContentView(root);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            usual = s.getUserAgentString();
            s.setUserAgentString(agent());
            s.setTextZoom(textPercent);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);      // many sign-ins need them
            web.setWebViewClient(client);
            web.setWebChromeClient(chrome);
            window.show();
            web.requestFocus();
            web.loadUrl(url);
        } catch (RuntimeException e) {           // for example WebView being updated right now
            android.util.Log.w("DreamDock", "web", e);
            problem = "The browser couldn't start. Try again in a moment.";
        }
    }

    @Override void end() {
        CookieManager.getInstance().flush();     // stay signed in next time
        if (web != null) { web.stopLoading(); web.loadUrl("about:blank"); stage.removeAllViews(); web.destroy(); web = null; }
        if (window != null) try { window.dismiss(); } catch (RuntimeException ignored) { }
        if (display != null) display.release();
    }

    void pause(boolean on) { if (web != null) { if (on) { web.onPause(); CookieManager.getInstance().flush(); } else web.onResume(); } }

    private final WebViewClient client = new WebViewClient() {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String s = r.getUrl().getScheme();
            return !"http".equals(s) && !"https".equals(s);      // links that open other apps would leave VR
        }
        @Override public void onPageStarted(WebView v, String u, Bitmap icon) { url = u; problem = null; wantsKeys = false; }
        @Override public void doUpdateVisitedHistory(WebView v, String u, boolean reload) { url = u; canBack = v.canGoBack(); }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (r.isForMainFrame()) problem = "Can't open " + r.getUrl().getHost() + ". Check the address and your connection.";
        }
        @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
            problem = "The page used too much memory. Close this window and open it again.";
            if (v == web) { stage.removeAllViews(); web.destroy(); web = null; }
            return true;
        }
    };

    private final WebChromeClient chrome = new WebChromeClient() {
        /** Protected music and video may play; camera, microphone and the rest stay off. */
        @Override public void onPermissionRequest(PermissionRequest r) {
            for (String s : r.getResources()) if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(s)) { r.grant(new String[]{s}); return; }
            r.deny();
        }
        @Override public void onReceivedTitle(WebView v, String t) { title = t == null ? "" : t; }
        @Override public void onShowCustomView(View v, CustomViewCallback c) {
            if (full != null) { c.onCustomViewHidden(); return; }
            full = v; leaveFull = c;
            v.setBackgroundColor(Color.BLACK);
            stage.addView(v, new FrameLayout.LayoutParams(-1, -1));
        }
        @Override public void onHideCustomView() { if (full != null) { stage.removeView(full); full = null; leaveFull = null; } }
    };

    // ------------------------------------------------------------ Content

    @Override public String url() { return url; }
    @Override public String title() { return title; }
    @Override public String message() { return problem != null ? problem : drawn ? null : "Opening the browser…"; }

    // ------------------------------------------------------------ directional sound

    /**
     * Routes a page's own players through the browser's 3D sound. Skips anything that would fall silent:
     * protected media, and files from other sites that don't allow it.
     */
    private static final String SPATIAL = "(function(a,on){try{var D=window.__dreamdock||(window.__dreamdock={l:[]});"
            + "document.querySelectorAll('video,audio').forEach(function(e){if(e.__dreamdock||e.paused||e.mediaKeys||e.readyState<2)return;var s=e.currentSrc||'';"
            + "if(s.indexOf('blob:')!=0&&new URL(s,location.href).origin!=location.origin)return;"
            + "if(!D.c)D.c=new AudioContext();if(D.c.state!='running'){D.c.resume();return;}"
            + "e.__dreamdock=1;var c=D.c,n=c.createMediaElementSource(e),p=c.createChannelSplitter(2),o=[c.createPanner(),c.createPanner()],w=c.createGain(),d=c.createGain();"
            + "n.connect(p);o.forEach(function(x,i){x.panningModel='HRTF';x.distanceModel='linear';x.rolloffFactor=0;p.connect(x,i);x.connect(w);});n.connect(d);w.connect(c.destination);d.connect(c.destination);"
            + "D.l.push({o:o,w:w,d:d});});"
            + "D.l.forEach(function(k){var t=D.c.currentTime;k.w.gain.setTargetAtTime(on?1.25:0,t,.05);k.d.gain.setTargetAtTime(on?0:1,t,.05);"
            + "k.o.forEach(function(x,i){var b=a+(i?.45:-.45);x.positionX.setTargetAtTime(Math.sin(b),t,.03);x.positionZ.setTargetAtTime(-Math.cos(b),t,.03);});});"
            + "}catch(e){}})(";
    private float lastAzimuth = 9;               // GL thread
    private boolean lastSpatial;
    private long lastHear;

    @Override public void hear(final float azimuth, final boolean spatial) {
        long now = SystemClock.uptimeMillis();
        boolean moved = Math.abs(azimuth - lastAzimuth) > .02f || spatial != lastSpatial;
        if (now - lastHear < (moved ? 50 : 1500)) return;      // also looks for new players now and then
        // Pages are left alone until the feature is wanted.
        if (!spatial && !lastSpatial) return;
        lastHear = now; lastAzimuth = azimuth; lastSpatial = spatial;
        ui(new Runnable() { @Override public void run() { web.evaluateJavascript(SPATIAL + azimuth + "," + spatial + ")", null); } });
    }

    /** Main thread: a game controller event for the page. */
    void controller(android.view.InputEvent e) {
        if (web == null) return;
        if (e instanceof KeyEvent) web.dispatchKeyEvent((KeyEvent) e); else if (e instanceof MotionEvent) web.dispatchGenericMotionEvent((MotionEvent) e);
    }

    private void ui(final Runnable r) { main.post(new Runnable() { @Override public void run() { if (web != null) r.run(); } }); }

    @Override public void open(final String a) {
        url = a; title = ""; problem = null;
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
        ui(new Runnable() { @Override public void run() { web.getSettings().setUserAgentString(agent()); web.reload(); } });
    }
    @Override public void textSize(final int percent) {
        textPercent = percent;
        ui(new Runnable() { @Override public void run() { web.getSettings().setTextZoom(percent); } });
    }

    @Override public void reload() { problem = null; ui(new Runnable() { @Override public void run() { web.reload(); } }); }
    @Override public void forward() { ui(new Runnable() { @Override public void run() { web.goForward(); } }); }

    @Override public boolean back() {
        if (full == null && !canBack) return false;
        ui(new Runnable() { @Override public void run() { if (leaveFull != null) leaveFull.onCustomViewHidden(); else web.goBack(); } });
        return true;
    }

    @Override public void pointer(final int action, float u, float v) {
        final float x = u*width, y = v*height;
        if (action == DOWN) pressed = true;
        else if (!pressed || action == MOVE && Math.abs(x-lastX) + Math.abs(y-lastY) < 1.5f) return;
        if (action == UP) pressed = false;
        lastX = x; lastY = y;
        ui(new Runnable() { @Override public void run() {
            long now = SystemClock.uptimeMillis();
            if (action == DOWN) down = now;
            MotionEvent e = MotionEvent.obtain(down, now, action == DOWN ? MotionEvent.ACTION_DOWN : action == UP ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            root.dispatchTouchEvent(e);
            e.recycle();
            if (action == UP) main.postDelayed(new Runnable() { @Override public void run() { askField(); } }, 300);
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
