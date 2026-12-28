package org.chromium.support_lib_boundary;

import java.util.List;

/** Part of the public contract between apps and Android System WebView (as used by androidx.webkit). The names must stay as they are. */
public interface WebViewCookieManagerBoundaryInterface {
    List<String> getCookieInfo(String url);
}
