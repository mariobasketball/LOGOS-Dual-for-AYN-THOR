package org.chromium.support_lib_boundary;

import android.webkit.WebView;

import java.lang.reflect.InvocationHandler;

/** Part of the public contract between apps and Android System WebView (as used by androidx.webkit). The names must stay as they are. */
public interface WebViewProviderFactoryBoundaryInterface {
    String[] getSupportedFeatures();
    InvocationHandler getWebkitToCompatConverter();
    InvocationHandler getProfileStore();
    InvocationHandler createWebView(WebView w);
}
