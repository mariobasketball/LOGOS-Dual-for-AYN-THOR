package app.logosduo;

import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;

import java.util.ArrayDeque;

/**
 * Logos' own "limited view" shows a book as plain text, without the graphics that the full view needs.
 * Logos decides which one a page gets from a cookie, at the moment the page loads. The check tries pages of
 * both kinds, so the cookie is there only while such a page loads, and pages take turns loading.
 */
final class Limited {
    static final String COOKIE = "cookie-flag-isSinaiXDisabled";
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final ArrayDeque<Object[]> waiting = new ArrayDeque<>();
    private static PaneActivity.Tab busy;
    private static final Runnable late = () -> loaded(busy);

    private Limited() {}

    static boolean is(PaneActivity.Tab t) { return t.way.equals(Check.LIMITED); }

    /** Runs "go", which loads a page of Logos in t, once t's kind of view is what Logos will see. */
    static void load(PaneActivity a, PaneActivity.Tab t, Runnable go) {
        boolean turns = is(t) || busy != null;
        turns |= Check.LIMITED.equals(Hub.prefs(a).getString("way" + a.which(), ""));
        if (!turns && Own.ready()) { go.run(); return; }
        waiting.add(new Object[]{t, go});
        next();
    }

    /** The page in t is about to go to another address of its own accord. */
    static void leaving(PaneActivity.Tab t) {
        if (!is(t)) return;
        if (busy == null) hold(t);
        set(true);
    }

    static void next() {
        while (Own.ready() && busy == null && !waiting.isEmpty()) {
            Object[] job = waiting.poll();
            PaneActivity.Tab t = (PaneActivity.Tab) job[0];
            if (t.web == null) continue; // closed while it waited
            set(is(t));
            hold(t);
            ((Runnable) job[1]).run();
        }
    }

    private static void hold(PaneActivity.Tab t) {
        busy = t;
        ui.removeCallbacks(late);
        ui.postDelayed(late, 8000);
    }

    /** t has its page now, or will not get it. */
    static void loaded(PaneActivity.Tab t) {
        if (t == null || busy != t) return;
        ui.removeCallbacks(late);
        busy = null;
        set(false);
        next();
    }

    /**
     * Logos' page has links of its own to turn the limited view on and off. Returns what such a link has
     * just chosen, or null. The choice is then kept for one screen, so the cookie goes.
     */
    static Boolean chosen() {
        if (busy != null) return null;
        String all = CookieManager.getInstance().getCookie(Hub.HOST);
        if (all == null || !all.contains(COOKIE + "=")) return null;
        boolean on = all.contains(COOKIE + "=true");
        set(false);
        return on;
    }

    private static void set(boolean on) {
        CookieManager.getInstance().setCookie(Hub.HOST, COOKIE + (on ? "=true; Path=/" : "=; Max-Age=0; Path=/"));
    }
}
