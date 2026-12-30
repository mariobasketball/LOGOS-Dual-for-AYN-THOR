package app.logosduo;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Opens a book on one screen in several ways and shows which of them work. The result is only shown
 * on the screen: it is not saved and not sent anywhere.
 */
final class Check {
    /** Ways to open and draw books. A screen can keep one, in the setting "way" and its number. */
    static final String FRESH = "fresh", LAYER = "layer", PLAIN = "plain", LIMITED = "limited";

    /** Collects the page's own errors, and counts how often it gets to draw. */
    static final String WATCH =
            "(function(){if(window.__duoLog)return;var L=window.__duoLog=[];window.__duoF=0;"
            + "(function f(){window.__duoF++;requestAnimationFrame(f)})();"
            + "function add(s){s=String(s).slice(0,120);if(L.length<8&&L.indexOf(s)<0)L.push(s)}"
            + "addEventListener('error',function(e){add(e.message||((e.target&&e.target.tagName)+' did not load'))},true);"
            + "addEventListener('unhandledrejection',function(e){add(e.reason&&e.reason.message||e.reason)});"
            + "addEventListener('webglcontextlost',function(){add('graphics were taken away')},true);"
            + "addEventListener('webglcontextcreationerror',function(e){add('no graphics: '+e.statusMessage)},true);"
            + "})();";

    /** The first book in the Library list: where it is on the page and its address. */
    private static final String FIRST_BOOK =
            "(function(){var r=[].slice.call(document.querySelectorAll('[role=feed] li')).filter(function(l){"
            + "return !l.closest('.resourcetext')&&l.querySelector('a[href^=\"/books/\"]')})[0];"
            + "if(!r)return JSON.stringify({links:document.querySelectorAll('a[href^=\"/books/\"]').length});"
            + "var a=r.querySelector('a[href^=\"/books/\"]'),b=r.getBoundingClientRect();"
            + "return JSON.stringify({x:b.left+b.width*.7,y:b.top+b.height/2,w:innerWidth,book:a.pathname})})()";

    private static final String STATE =
            "(function(){var p=[].slice.call(document.querySelectorAll('.panel-container.selected')).filter(function(e){"
            + "return e.offsetParent&&(!e.querySelector('[role=feed]')||e.querySelector('.resourcetext'))})[0],o={book:location.pathname.indexOf('/books/')===0,w:innerWidth,"
            + "dpr:devicePixelRatio,seen:document.visibilityState,frames:window.__duoF||0,errors:window.__duoLog||[]};"
            + "if(p){o.box=!!p.querySelector('input[data-amplitude-id=\"resource-navigation-input\"]');"
            + "o.loaded=!!p.querySelector('.sinaix-loaded,.resourcetext');o.spin=!!p.querySelector('[class*=pinner]');"
            + "var c=p.querySelector('canvas');if(c)o.canvas=c.width+'x'+c.height;c=c||p.querySelector('[class*=resourceViewer]');"
            + "if(c){var b=c.getBoundingClientRect();o.at=[b.left,b.top,b.right,b.bottom]}"
            + "var m=/An error has occurred|requires WebGL/.exec(p.innerText);if(m)o.errors.push('Logos says: '+m[0])}"
            + "return JSON.stringify(o)})()";

    private static final String GRAPHICS =
            "(function(){try{var g=document.createElement('canvas').getContext('webgl'),e=g.getExtension('WEBGL_debug_renderer_info'),"
            + "n=g.getParameter(e?e.UNMASKED_RENDERER_WEBGL:g.RENDERER),l=g.getExtension('WEBGL_lose_context');if(l)l.loseContext();"
            + "return n}catch(e){return 'none: '+e.message}})()";

    private static final int LIST_LIMIT = 15000, BOOK_LIMIT = 15000, TICK = 150;

    private static final class Step {
        final String name, way;
        final boolean direct, alone;
        boolean ok;
        String result = "";
        Bitmap picture;
        Step(String name, String way, boolean direct, boolean alone) {
            this.name = name; this.way = way; this.direct = direct; this.alone = alone;
        }
    }

    static void note(PaneActivity.Tab t, String s) {
        s = s.length() > 120 ? s.substring(0, 120) : s;
        if (t.log.size() < 8 && !t.log.contains(s)) t.log.add(s);
    }

    /** Host and last part only: the rest of an address can say who is signed in. */
    static String brief(Uri u) { return u.getHost() + " …/" + u.getLastPathSegment(); }

    static void start(PaneActivity a) { new Check(a).run(); }

    private final PaneActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Step> steps = new ArrayList<>();
    private final LinearLayout cover;
    private final TextView label;
    private int at = -1;
    private PaneActivity.Tab t;
    private String book = "/books/LLS%3A1.0.710", graphics = "?";
    private long began, listAt, tapAt, boxAt;
    private boolean tapMissed, over;

    private Check(PaneActivity a) {
        this.a = a;
        String now = LIMITED.equals(way(a)) ? "" : way(a);
        steps.add(new Step("Full view, from the Library", now, false, false));
        steps.add(new Step("On a page of its own", now, true, false));
        steps.add(new Step("With nothing open on the other screen", now, false, true));
        steps.add(new Step("Drawn as a separate layer", LAYER, false, false));
        steps.add(new Step("With Logos' own graphics settings", PLAIN, false, false));
        steps.add(new Step("Logos' limited view", LIMITED, false, false));

        cover = new LinearLayout(a); // keeps stray touches off the page while the check runs
        cover.setClickable(true);
        cover.setGravity(Gravity.BOTTOM);
        LinearLayout strip = new LinearLayout(a);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundColor(Look.bar());
        strip.setPadding(dp(14), 0, dp(6), 0);
        label = text("", 14, Look.CREAM);
        strip.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        strip.addView(button("Stop", this::stop));
        cover.addView(strip, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    // ------------------------------------------------------------- the steps

    private static String way(PaneActivity a) { return Hub.prefs(a).getString("way" + a.which(), ""); }

    private void run() {
        if (a.checking) return;
        a.checking = true;
        a.leave = this::stop;
        a.stage().addView(cover, new FrameLayout.LayoutParams(-1, -1));
        next();
    }

    private void next() {
        if (t != null) a.endProbe(t);
        if (at >= 0 && steps.get(at).alone) Link.send("back");
        at++;
        // Nothing to look for when both ordinary ways work.
        if (at == steps.size() || at == 2 && steps.get(0).ok && steps.get(1).ok) { report(); return; }
        Step s = steps.get(at);
        label.setText("Checking this screen, " + (at + 1) + " of up to " + steps.size() + ": " + s.name + "…");
        if (s.alone) Link.send("park");
        t = new PaneActivity.Tab();
        t.log = new ArrayList<>();
        t.way = s.way;
        t.title = "";
        t.url = Hub.HOST + (s.direct ? book : "/library") + "?layout=one";
        listAt = tapAt = boxAt = 0;
        tapMissed = false;
        began = SystemClock.elapsedRealtime();
        a.probe(t);
        cover.bringToFront();
        if (s.direct) tapAt = began;
        ui.postDelayed(s.direct ? this::watchBook : this::watchList, TICK);
    }

    private boolean stopped() {
        if (a.isDestroyed()) finish();
        return over;
    }

    private void ask(String script, java.util.function.Consumer<JSONObject> then) {
        WebView w = t.web;
        if (w == null) { // the page viewer went away
            done(false, "the page went away", null);
            return;
        }
        int mine = at;
        w.evaluateJavascript(script, v -> {
            if (stopped() || mine != at) return;
            JSONObject o = new JSONObject();
            try {
                String s = new JSONArray("[" + v + "]").optString(0, "");
                if (s.startsWith("{")) o = new JSONObject(s);
            } catch (JSONException ignored) { /* page is between addresses */ }
            then.accept(o);
        });
    }

    private void watchList() {
        if (stopped()) return;
        ask(FIRST_BOOK, o -> {
            long now = SystemClock.elapsedRealtime();
            if (o.has("x")) {
                if (listAt == 0) { // let the list settle, as a person would
                    listAt = now;
                    ui.postDelayed(this::watchList, 1000);
                    return;
                }
                if (at == 0) book = o.optString("book", book);
                tapAt = now;
                tapOn(t.web, o);
                ui.postDelayed(this::watchBook, TICK);
            } else if (now - began > LIST_LIMIT) {
                done(false, "the Library list never came (" + o.optInt("links") + " book links seen)", null);
            } else ui.postDelayed(this::watchList, TICK);
        });
    }

    /** A real touch, so this goes the same way as a finger. */
    private static void tapOn(WebView w, JSONObject o) {
        float k = w.getWidth() / (float) Math.max(1, o.optInt("w", 1));
        float x = (float) o.optDouble("x") * k, y = (float) o.optDouble("y") * k;
        long now = SystemClock.uptimeMillis();
        for (int act : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(now, now + (act == MotionEvent.ACTION_UP ? 60 : 0), act, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            w.dispatchTouchEvent(e);
            e.recycle();
        }
    }

    private void watchBook() {
        if (stopped()) return;
        ask(STATE, o -> {
            long now = SystemClock.elapsedRealtime();
            if (!tapMissed && !steps.get(at).direct && !o.optBoolean("book") && now - tapAt > 3000) {
                tapMissed = true;
                t.web.evaluateJavascript("(function(){var a=document.querySelector('[role=feed] li a[href^=\"/books/\"]');if(a)a.click()})()", null);
            }
            if (boxAt == 0 && o.optBoolean("box")) boxAt = now;
            boolean drawn = o.optBoolean("loaded") && !o.optBoolean("spin");
            if (!drawn && now - tapAt < BOOK_LIMIT) {
                ui.postDelayed(this::watchBook, TICK);
                return;
            }
            // "Loaded" is what the page thinks. Look at the screen a moment later to see if it is true.
            ui.postDelayed(() -> { if (!stopped()) look(o, drawn, now); }, 1200);
        });
    }

    private void look(JSONObject o, boolean drawn, long now) {
        int mine = at;
        look(a, t.web, dp(48), (ink, b) -> {
            if (stopped() || mine != at) return;
            StringBuilder s = new StringBuilder();
            s.append(drawn ? "ready after " + sec(now - tapAt) : "not ready after " + sec(now - tapAt));
            if (listAt > 0) s.append(", list after ").append(sec(listAt - began));
            if (tapMissed) s.append(", the tap did nothing");
            s.append(boxAt > 0 ? ", bar after " + sec(boxAt - tapAt) : ", no bar");
            if (o.optBoolean("spin")) s.append(", still turning");
            s.append(o.has("canvas") ? ", canvas " + o.optString("canvas") : ", no canvas");
            s.append(ink < 0 ? ", picture not measured" : ", " + ink / 10f + "% ink");
            s.append(", ").append(Math.round(o.optInt("frames") * 1000f / Math.max(1, now - began))).append(" frames/s");
            if (!"visible".equals(o.optString("seen", "visible"))) s.append(", page thinks it is hidden");
            JSONArray e = o.optJSONArray("errors");
            for (int i = 0; e != null && i < e.length(); i++) note(t, e.optString(i));
            if (graphics.equals("?") && t.web != null) {
                t.web.evaluateJavascript(GRAPHICS, g -> {
                    graphics = g;
                    if (!stopped() && mine == at) done(drawn && ink != 0, s.toString(), b);
                });
            } else done(drawn && ink != 0, s.toString(), b);
        });
    }

    interface Seen { void seen(int ink, Bitmap picture); }

    /**
     * Takes a picture of the screen at half size and measures how much of the book's area is not plain
     * paper, in tenths of a percent, or -1 if that cannot be told. The picture stays in memory only.
     */
    static void look(PaneActivity a, WebView w, int covered, Seen then) {
        View d = a.getWindow().getDecorView();
        if (w == null || d.getWidth() == 0 || a.isDestroyed()) { then.seen(-1, null); return; }
        w.evaluateJavascript(STATE, v -> {
            JSONObject o = new JSONObject();
            try {
                o = new JSONObject(new JSONArray("[" + v + "]").optString(0, "{}"));
            } catch (JSONException ignored) { /* page is between addresses */ }
            final JSONObject state = o;
            Bitmap b = Bitmap.createBitmap(Math.max(1, d.getWidth() / 2), Math.max(1, d.getHeight() / 2), Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(a.getWindow(), b, r -> then.seen(r == PixelCopy.SUCCESS && !a.turnedByUs()
                        ? ink(b, w, state, covered / 2) : -1, b), new Handler(Looper.getMainLooper()));
            } catch (IllegalArgumentException e) { // nothing on screen to copy
                then.seen(-1, null);
            }
        });
    }

    private static String sec(long ms) { return String.format(Locale.US, "%.1f s", ms / 1000f); }

    private static int ink(Bitmap b, WebView w, JSONObject o, int covered) {
        JSONArray at = o.optJSONArray("at");
        if (at == null || w.getWidth() == 0) return -1;
        int[] p = new int[2];
        w.getLocationInWindow(p);
        float k = w.getWidth() / (float) Math.max(1, o.optInt("w", 1));
        Rect r = new Rect(Math.round((p[0] + (float) at.optDouble(0) * k) / 2), Math.round((p[1] + (float) at.optDouble(1) * k) / 2),
                Math.round((p[0] + (float) at.optDouble(2) * k) / 2), Math.round((p[1] + (float) at.optDouble(3) * k) / 2));
        int edge = Math.round(24 * k / 2); // the scroll bar is not part of the book
        r.inset(edge, edge / 2);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight() - covered)) return -1;
        Map<Integer, Integer> seen = new HashMap<>();
        int all = 0, most = 0;
        for (int y = r.top; y < r.bottom; y += 2) for (int x = r.left; x < r.right; x += 2) {
            int n = seen.merge(b.getPixel(x, y) & 0xF0F0F0, 1, Integer::sum);
            most = Math.max(most, n);
            all++;
        }
        return all == 0 ? -1 : (int) Math.ceil((all - most) * 1000f / all);
    }

    private void done(boolean ok, String result, Bitmap picture) {
        Step s = steps.get(at);
        s.ok = ok;
        s.result = result + (t.log.isEmpty() ? "" : "\n     " + String.join("\n     ", t.log));
        s.picture = picture;
        next();
    }

    private void stop() { finish(); a.backToTabs(); }

    private void finish() {
        if (over) return;
        over = true;
        a.checking = false;
        ui.removeCallbacksAndMessages(null);
        if (t != null) a.endProbe(t);
        if (at >= 0 && at < steps.size() && steps.get(at).alone) Link.send("back");
        a.stage().removeView(cover);
        a.leave = null;
    }

    // ------------------------------------------------------------ the result

    private void report() {
        String now = way(a);
        finish();
        a.backToTabs();

        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(10), dp(16), dp(16));
        list.setBackgroundColor(Look.page());
        ScrollView page = new ScrollView(a);
        page.setFillViewport(true);
        page.setClickable(true);
        page.addView(list);
        Runnable shut = () -> { a.leave = null; a.stage().removeView(page); };

        boolean fine = steps.get(0).ok && steps.get(1).ok;
        String better = null, name = null;
        if (LIMITED.equals(now) && steps.get(0).ok) { better = ""; name = "full view"; }
        else if (!steps.get(0).ok) for (Step s : steps) {
            String w = s.direct ? FRESH : s.way;
            if (s.ok && !s.alone && !w.equals(now)) { better = w; name = s.name; break; }
        }
        list.addView(text(fine ? "Books open on the " + Hub.name(a.which()) + " screen"
                : "Check of the " + Hub.name(a.which()) + " screen", 18, Look.text()));

        LinearLayout buttons = new LinearLayout(a);
        if (better != null) {
            final String use = better;
            list.addView(text("This way worked: " + name.toLowerCase(Locale.US) + ".", 14, Look.text()));
            buttons.addView(button("Use what worked", () -> { shut.run(); a.useWay(use); }));
        }
        if (!now.isEmpty() && !"".equals(better)) buttons.addView(button("Back to the usual way", () -> { shut.run(); a.useWay(""); }));
        buttons.addView(button("Close", shut));
        list.addView(buttons);

        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.result.isEmpty()) continue;
            LinearLayout row = new LinearLayout(a);
            row.setPadding(0, dp(4), 0, 0);
            row.addView(text((s.ok ? "✓ " : "✗ ") + (i + 1) + ". " + s.name + "\n     " + s.result, 12, s.ok ? Look.good() : Look.bad()),
                    new LinearLayout.LayoutParams(0, -2, 1));
            if (s.picture != null) {
                ImageView v = new ImageView(a);
                v.setImageBitmap(s.picture);
                v.setAdjustViewBounds(true);
                v.setBackgroundColor(0xFF8D98AB);
                v.setPadding(1, 1, 1, 1);
                row.addView(v, new LinearLayout.LayoutParams(dp(85), -2));
            }
            list.addView(row);
        }
        list.addView(text(device() + "\nThis stays on your device. To get help, show someone a photo of this page.", 11, Look.soft()));
        a.leave = shut;
        a.stage().addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    private String device() {
        Display d = a.getWindowManager().getDefaultDisplay();
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        android.content.pm.PackageInfo v = WebView.getCurrentWebViewPackage();
        String way = way(a);
        return "Logos Duo " + Updater.installedName(a) + ", " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                + ", page viewer " + (v == null ? "?" : v.versionName) + "\nscreen " + m.widthPixels + "x" + m.heightPixels
                + " at " + m.densityDpi + ", " + Math.round(d.getRefreshRate()) + " Hz, " + a.facts()
                + (way.isEmpty() ? "" : ", way " + way) + "\n" + graphics;
    }

    private TextView text(String s, int size, int color) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private TextView button(String s, Runnable r) {
        TextView b = Look.pill(a, s, 0xFF46546E, Look.CREAM, r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, dp(6), dp(8), dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
}
