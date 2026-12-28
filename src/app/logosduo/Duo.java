package app.logosduo;

import android.app.Application;
import android.webkit.WebView;

/**
 * Each screen runs in a process of its own. Logos' book engine will not start twice in one process on every
 * device, so with both screens in one, only the screen that opened a book first would show it.
 */
public class Duo extends Application {
    static Duo app;
    /** Whether this is the bottom screen's process. */
    static boolean bottom;

    @Override public void onCreate() {
        super.onCreate();
        app = this;
        bottom = getProcessName().endsWith(":bottom");
        // Two processes cannot share one web viewer folder. Has to come before anything else about the web viewer.
        if (bottom) WebView.setDataDirectorySuffix("bottom");
    }

    static int here() { return bottom ? Hub.BOTTOM : Hub.TOP; }
}
