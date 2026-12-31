package com.dreamdock;

import android.os.Build;
import android.webkit.WebView;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.chromium.support_lib_boundary.WebViewProviderBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewProviderFactoryBoundaryInterface;

/**
 * Mutes a whole page, embedded players included. Android's own classes have no call for it; WebView offers it to
 * the androidx.webkit library, and this asks in the same way. Browsers without it are muted from inside the page.
 */
final class WebSound {
    private WebSound() {}

    /** False once asking has failed. */
    static volatile boolean works = true;
    private static WebViewProviderFactoryBoundaryInterface factory;

    /** Main thread. */
    static boolean mute(WebView v, boolean on) {
        if (!works) return false;
        try {
            if (factory == null) {
                if (Build.VERSION.SDK_INT < 28) { works = false; return false; }
                Method make = Class.forName("org.chromium.support_lib_glue.SupportLibReflectionUtil", false, WebView.getWebViewClassLoader()).getDeclaredMethod("createWebViewProviderFactory");
                factory = as(WebViewProviderFactoryBoundaryInterface.class, make.invoke(null));
            }
            as(WebViewProviderBoundaryInterface.class, factory.createWebView(v)).setAudioMuted(on);
            return true;
        } catch (Exception | LinkageError e) {
            android.util.Log.w("DreamDock", "mute", e);
            works = false;
            return false;
        }
    }

    private static <T> T as(Class<T> type, Object handler) { return type.cast(Proxy.newProxyInstance(WebSound.class.getClassLoader(), new Class<?>[]{type}, (InvocationHandler) handler)); }
}
