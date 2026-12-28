package app.logosduo;

import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

/** Keeps the cookie prompt, ad and tracking services out. Logos' own sign-in cookie is left alone. */
final class Blocker {
    private static final String[] HOSTS = {
            "privacy-center.org", "didomi.io",                       // the cookie prompt
            "telemetryapi.logos.com",                                 // Logos' own usage reporting
            "google-analytics.com", "googletagmanager.com", "doubleclick.net", "googleadservices.com",
            "optimize.google.com", "optimizely.com", "amplitude.com", "omappapi.com", "opmnstr.com",
            "fonts.googleapis.com", "fonts.gstatic.com", "typography.com", // menu lettering; the Thor has its own
            "raygun.io", "facebook.net", "facebook.com", "hotjar.com", "bat.bing.com", "clarity.ms",
    };
    static final String TRACKING = "(?i)(_ga|_gid|_gat|_gcl|_fbp|_uet|_hj|amp_|amplitude|optimizely|didomi|euconsent|om-|_om|ominSess).*";

    private Blocker() {}

    static boolean blocks(Uri u) {
        String h = u.getHost();
        if (h == null) return false;
        for (String b : HOSTS) if (h.equals(b) || h.endsWith("." + b)) return true;
        return false;
    }

    /**
     * An empty answer that looks like success. Nothing is sent anywhere. A refusal would make Logos'
     * page try again every second or two and raise errors while it is busy opening a book.
     */
    static WebResourceResponse nothing(WebResourceRequest r) {
        String path = String.valueOf(r.getUrl().getPath()), type = "application/json", body = "{\"code\":200}";
        if (path.endsWith(".js") || path.endsWith("/js")) { type = "application/javascript"; body = ""; }
        else if (path.endsWith(".css") || path.endsWith("/css")) { type = "text/css"; body = ""; }
        Map<String, String> in = r.getRequestHeaders(), out = new HashMap<>();
        String origin = in.get("Origin"), asks = in.get("Access-Control-Request-Headers");
        out.put("Access-Control-Allow-Origin", origin == null ? "*" : origin);
        if (origin != null) out.put("Access-Control-Allow-Credentials", "true");
        out.put("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS");
        out.put("Access-Control-Allow-Headers", asks == null ? "Content-Type, Authorization" : asks);
        out.put("Access-Control-Max-Age", "86400");
        return new WebResourceResponse(type, "utf-8", 200, "OK", out, new ByteArrayInputStream(body.getBytes()));
    }

    /** Wipes the ID cookies that the tracker built into Logos' page keeps writing. */
    static void clearTracking() {
        CookieManager cm = CookieManager.getInstance();
        String all = cm.getCookie(Hub.HOST);
        if (all == null) return;
        for (String c : all.split(";")) {
            String name = c.split("=", 2)[0].trim();
            if (!name.matches(TRACKING)) continue;
            cm.setCookie(Hub.HOST, name + "=; Max-Age=0; Path=/");
            cm.setCookie(Hub.HOST, name + "=; Max-Age=0; Path=/; Domain=.logos.com");
        }
    }
}
