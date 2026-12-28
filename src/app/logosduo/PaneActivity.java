package app.logosduo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** One screen: a thin tab bar with a Logos page under it. */
abstract class PaneActivity extends Activity {
    abstract int which();

    /** On screen now; left by the user; given to another app from the menu. */
    boolean started, lent;
    /** An on-screen keyboard covers part of this screen. */
    boolean keyboard;
    Typing typing;
    private boolean left;
    long stopped;
    private static final int LIVE_TABS = 3; // older tabs are reloaded from their address when shown
    private static final int BAR = 0xFF1B2433, TAB = 0xFF2A3548, TAB_ON = 0xFFF4F1EA, ACCENT = 0xFFE0A93B;
    private static final String[][] PLACES = {
            {"Home (last layout)", "/"},
            {"Library", "/library?layout=one"},
            {"Bible", "/books/LLS%3A1.0.710?layout=one"},
            {"Search", "/search?layout=one"},
            {"Factbook", "/tools/factbook?layout=one"},
            {"Notes", "/tools/notes?layout=one"},
    };

    /** What a book is known by on its page: its panel and its name. */
    private static final String BOOK_KEY =
            "function(i){var p=i.closest('.panel-container'),t=p&&document.getElementById(p.getAttribute('aria-labelledby'));"
            + "return (p?p.id:'')+'|'+(t?t.getAttribute('aria-label'):'')}";

    /**
     * Notes in which open books without a verse (at a title page) the user has done something. The next verse there is the
     * user's choice, not the book finding its place while it opens.
     */
    private static final String TOUCHED =
            "(function(){if(window.__duoHand)return;window.__duoHand={};var key=" + BOOK_KEY + ",note=function(e){if(!e.isTrusted)return;"
            + "document.querySelectorAll('input[data-amplitude-id=\"resource-navigation-input\"]').forEach(function(i){"
            + "if(!i.offsetParent||i.value)return;var p=i.closest('.panel-container'),f=i.closest('form');"
            + "if((p&&p.querySelector('.sinaix-loaded,.resourcetext'))||(f&&f.contains(e.target)))window.__duoHand[key(i)]=1})};"
            + "['pointerdown','keydown','wheel'].forEach(function(k){window.addEventListener(k,note,{capture:true,passive:true})})})();";

    /**
     * Reports what happened since the last call as "kind|verse". "moved": an open book went to that
     * verse. "blank": a book was just opened with no verse yet. "loaded": a book that was still
     * opening has now reached its first verse. "wait": still opening, ask again. "": nothing to act on, which includes
     * a book opened at a verse of its own (from a link, say), so that it stays where it was sent.
     * Logos empties the box for a moment on the way to another verse, so a book keeps the last verse it had.
     */
    private static final String READ_VERSE =
            "(function(){var q='input[data-amplitude-id=\"resource-navigation-input\"]',o=window.__duo||{},h=window.__duoHand||{},n={},r='',"
            + "seen=0,empty=0,key=" + BOOK_KEY + ";document.querySelectorAll(q).forEach(function(i){if(!i.offsetParent)return;"
            + "var k=key(i),v=i.value,had=o[k]||'',hand=h[k];seen++;if(!v)empty++;else delete h[k];n[k]=v||had;if(r)return;"
            + "if(v&&v!==had&&(had||hand))r='moved|'+v;"
            + "else if(!(k in o)){if(!v&&location.pathname.indexOf('/references/')<0)r='blank|';}"
            + "else if(v&&v!==had)r='loaded|'+v;"
            + "});for(var k in h)if(!(k in n))delete h[k];window.__duo=n;"
            + "if(!r&&/^\\/books\\//.test(location.pathname)&&(!seen||(location.pathname.indexOf('/references/')>0&&empty)))r='wait|';return r;})()";

    /** Answers null while the book is still opening: a verse sent that early breaks into Logos' start-up and is lost. */
    private static final String GO_TO_VERSE =
            "(function(v){var q='input[data-amplitude-id=\"resource-navigation-input\"]',"
            + "i=[].slice.call(document.querySelectorAll(q)).filter(function(e){return e.offsetParent})[0];"
            + "if(!i)return null;var p=i.closest('.panel-container');if(p&&!p.querySelector('.sinaix-loaded,.resourcetext'))return null;"
            // The limited view only goes to the chapter, but its text has a marker at each verse. Logos
            // scrolls to the chapter a little after showing it, so this holds the verse for a moment.
            + "if(p&&p.querySelector('.resourcetext')){var n=0,k=0,to=function(){var a=[].slice.call(p.querySelectorAll('a[data-reference]'))"
            + ".filter(function(e){return e.getAttribute('data-reference')===v})[0];if(a)a.scrollIntoView();return a};"
            + "clearInterval(window.__duoTo);if(to())return v;"
            + "window.__duoTo=setInterval(function(){if((to()&&++k>7)||++n>40)clearInterval(window.__duoTo)},200);}"
            + "var was=i.value;if(was===v)return was;"
            + "Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(i,v);"
            + "i.dispatchEvent(new Event('input',{bubbles:true}));"
            + "setTimeout(function(){i.closest('form').requestSubmit()},60);return was;})(%s)";

    private static final String CURRENT_VERSE =
            "(function(){var i=[].slice.call(document.querySelectorAll('input[data-amplitude-id=\"resource-navigation-input\"]'))"
            + ".filter(function(e){return e.offsetParent})[0];return i?i.value:null})()";

    /**
     * Logos draws book text on a canvas and asks for a depth buffer, which flat text never uses. With a
     * book on each screen the browser engine mixes those buffers up, and the larger book is drawn only
     * in part, with garbage or another book around it. Without a depth buffer that cannot happen.
     */
    private static final String WHOLE_BOOKS =
            "(function(){var P=HTMLCanvasElement.prototype,g=P.getContext;if(P.__duoWhole)return;P.__duoWhole=1;"
            + "P.getContext=function(t,o){if(/webgl/.test(t))o=Object.assign({},o,{depth:false,stencil:false});"
            + "return g.call(this,t,o)}})();";

    /** "waiting" while a book on this page has not been drawn yet, or Logos says that it cannot be. */
    private static final String STUCK =
            "(function(){if(!navigator.onLine)return '';var b=0,w=0;"
            + "[].slice.call(document.querySelectorAll('.panel-container.selected')).forEach(function(p){"
            + "if(!p.offsetParent||!p.querySelector('input[data-amplitude-id=\"resource-navigation-input\"]'))return;b++;"
            + "var c=p.querySelector('canvas'),r=c&&c.getBoundingClientRect();"
            + "if(!p.querySelector('.sinaix-loaded,.resourcetext')||(r&&[].slice.call(p.querySelectorAll('[class*=pinner]')).some(function(s){"
            + "var q=s.getBoundingClientRect(),x=(q.left+q.right)/2,y=(q.top+q.bottom)/2;"
            + "return q.width&&x>r.left&&x<r.right&&y>r.top&&y<r.bottom})))w++});"
            + "return w||(!b&&location.pathname.indexOf('/books/')===0)?'waiting':b?'drawn':''})()";

    /**
     * With no book open, Logos shows an empty page. "empty": this is one. "maybe": it is, unless the
     * last layout is still on its way. "busy": cannot tell yet, or a menu is open. "": something else.
     */
    private static final String VACANT =
            "(function(){if([].slice.call(document.querySelectorAll('.panel-container')).some(function(e){return e.offsetParent})){"
            + "window.__duoUsed=1;return ''}"
            + "if(location.pathname!=='/')return '';var m=document.getElementById('main-workspace'),h=m&&m.querySelector('.home-container'),"
            + "f=document.activeElement;if(/[?&]homePage=true/.test(location.search)||(h&&!h.classList.contains('hidden')))return '';"
            + "if(!m||document.readyState!=='complete'||!navigator.onLine||/[?&]activeMenu=[^&]/.test(location.search)"
            + "||(f&&/^(INPUT|TEXTAREA|SELECT)$/.test(f.tagName))||[].slice.call(document.querySelectorAll('[role=dialog]')).some("
            + "function(e){return e.offsetParent}))return 'busy';"
            + "return window.__duoUsed||/[?&]layout=one/.test(location.search)?'empty':'maybe'})()";
    private static final String LIBRARY = "/library?layout=one";

    /**
     * In the Library, Logos opens a book only from the thin line of its title; a tap anywhere else on
     * the row just highlights it. This passes such a tap on to the title.
     */
    private static final String BOOK_ROWS =
            "(function(){if(window.__duoRows)return;window.__duoRows=1;document.addEventListener('click',function(e){"
            + "if(!e.isTrusted||e.button||e.ctrlKey||e.metaKey||e.shiftKey||!e.target.closest)return;"
            + "var row=e.target.closest('[role=feed] li');if(!row||row.closest('.resourcetext'))return;"
            + "var c=e.target.closest('button,input,select,label,a,[role=button],[role=menuitem],[role=checkbox]');"
            + "if(c&&row.contains(c))return;"
            + "var l=row.querySelectorAll('a[href]'),a=l[l.length-1];if(a)a.click();"
            + "})})();";

    /** Another way in, for a screen where that does not work: the book gets a fresh page of its own. */
    private static final String FRESH_PAGE =
            "(function(){if(window.__duoFresh)return;window.__duoFresh=1;document.addEventListener('click',function(e){"
            + "if(!e.isTrusted||e.button||!e.target.closest)return;var row=e.target.closest('[role=feed] li');if(!row||row.closest('.resourcetext'))return;"
            + "var c=e.target.closest('button,input,select,label,a,[role=button],[role=menuitem],[role=checkbox]'),"
            + "l=row.querySelectorAll('a[href]'),a=l[l.length-1];if(!a||(c&&c!==a&&row.contains(c)))return;"
            + "if(a.pathname.indexOf('/books/')!==0)return;e.preventDefault();e.stopPropagation();"
            + "location.assign(a.pathname+'?layout=one');"
            + "},true)})();";

    static final class Tab {
        String url, title;
        WebView web;
        long used;
        boolean auth;     // went through the sign-in page
        String failed;    // message shown in place of a page that did not load
        String way = "";  // how books are drawn, see Check; empty is the usual way
        List<String> log; // what went wrong, only while the check runs
        String fault;     // what kept Logos' book engine from starting, for the offer to say
        long filled;      // when an empty page was last replaced by the Library
    }

    private final List<Tab> tabs = new ArrayList<>();
    private int active;
    private int pageWidth; // width the page is laid out at, in CSS pixels
    private LinearLayout strip;
    private HorizontalScrollView stripScroll;
    private TextView linkButton, errorView;
    private FrameLayout stage;
    private ProgressBar progress;
    private Turner turner;
    private int turn, base;    // quarters clockwise from normal; how Android had the display when it was normal
    private boolean flipped;
    private int waited;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private float stickLeft, stickRight;
    private boolean scrolling, leftDown, rightDown;
    private Runnable retry;
    private boolean follow;    // the user switched tabs: bring that book to the shared verse
    private int waits;
    private boolean following; // on its way there
    private final java.util.Set<String> lately = new java.util.HashSet<>(); // verses the other screen sent in quick succession
    private long sentAt;
    private int chase;         // tells an old answer from the current one
    private int stuck, blank;  // how often the book on show was still missing, or empty
    private int vacant;        // how often the page was seen without any book
    private LinearLayout offer;
    private TextView says;     // what the offer tells
    private String waitFor;    // the book the user chose to wait for
    boolean checking;
    private static long lastTrigger;

    // ---------------------------------------------------------------- window

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Hub.pane = this;
        Link.connect();
        pageWidth = Hub.prefs(this).getInt("width" + which(), which() == Hub.TOP ? 860 : 520);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BAR);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.addView(strip);
        bar.addView(stripScroll, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(button("+", "New tab", this::showNewTab));
        bar.addView(button(which() == Hub.TOP ? "↓" : "↑", "Open this on the other screen",
                v -> sendToOther(tabs.get(active), false)));
        linkButton = button("Link", "Keep both screens on the same verse", v -> {
            boolean on = !Hub.linked(this);
            Hub.setLinked(this, on);
            toast(on ? "Screens linked: both follow the same verse" : "Screens unlinked");
        });
        bar.addView(linkButton);
        bar.addView(button("⋮", "Menu", this::showMenu));
        root.addView(bar, new LinearLayout.LayoutParams(-1, dp(40)));

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.WHITE);
        errorView = new TextView(this);
        errorView.setGravity(Gravity.CENTER);
        errorView.setTextColor(0xFF1B2433);
        errorView.setBackgroundColor(Color.WHITE);
        errorView.setTextSize(16);
        errorView.setPadding(dp(24), dp(24), dp(24), dp(24));
        errorView.setOnClickListener(v -> reload());
        stage.addView(errorView, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        stage.addView(progress, new FrameLayout.LayoutParams(-1, dp(4), Gravity.TOP));
        stage.addOnLayoutChangeListener((v, l, t, r, m, ol, ot, or, om) -> {
            if (r - l != or - ol) for (Tab x : tabs) if (x.web != null) applyWidth(x.web);
        });
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        offer = new LinearLayout(this);
        offer.setGravity(Gravity.CENTER_VERTICAL);
        offer.setPadding(dp(14), 0, dp(6), 0);
        says = label("", 0xFFF4F1EA);
        says.setSingleLine(false);
        says.setMaxLines(3);
        says.setGravity(Gravity.CENTER_VERTICAL);
        offer.addView(says, new LinearLayout.LayoutParams(0, -1, 1));
        offer.addView(choice("Limited view", () -> {
            useWay(Check.LIMITED);
            toast("Books are plain text on this screen now. To go back: ⋮, then Full view on this screen.");
        }));
        offer.addView(choice("Find out why", () -> Check.start(this)));
        offer.addView(choice("Keep waiting", () -> waitFor = bookOf(tab().url)));
        offer.setVisibility(View.GONE);
        root.addView(offer, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(14), dp(5), dp(6), dp(5));
        TextView whose = label("", ACCENT);
        whose.setPadding(0, 0, dp(12), 0);
        line.addView(whose);
        TextView enter = button("Enter", "Enter", null), shut = button("✕", "Close", null);
        line.addView(enter);
        line.addView(shut);
        typing = new Typing(this, line, whose, enter, shut);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(52)));

        // Full screen, but make room for the on-screen keyboard.
        turner = new Turner(this);
        turner.setBackgroundColor(BAR);
        turner.addView(root);
        turner.setOnApplyWindowInsetsListener((v, in) -> {
            int kb = android.os.Build.VERSION.SDK_INT >= 30
                    ? in.getInsets(WindowInsets.Type.ime()).bottom : 0;
            v.setPadding(0, 0, 0, kb);
            // Android also calls a keyboard visible that takes up no room at all.
            if (kb > 0 != keyboard) { keyboard = kb > 0; Hub.sendState(); }
            return in;
        });
        setContentView(turner);
        turn = Hub.prefs(this).getInt("turn" + which(), 0);
        base = Hub.prefs(this).getInt("base" + which(), 0);
        if (turn != 0) applyTurn();
        Blocker.clearTracking();
        Hub.fullViewFirst(this);
        restoreTabs();
        if (b == null) takeTab(getIntent());
        if (which() == Hub.TOP && b == null) Updater.check(this, false);
    }

    /** The other screen may have started this one to show something in it. */
    private void takeTab(Intent i) {
        if (i.getStringExtra("url") != null) newTab(i.getStringExtra("url"), i.getStringExtra("title"));
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        takeTab(i);
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) { hideBars(); typing.focus(); }
    }

    private void hideBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        hideBars(); // the bottom screen may never get focus, so do not wait for it
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Updater.ASK_PERMISSION || request == Updater.ASK_REOPEN) Updater.resume(this, request);
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        lent = false;
        if (left) ui.postDelayed(this::bringOther, 500);
        left = false;
        Hub.sendState();
    }

    @Override protected void onStop() {
        super.onStop();
        started = false;
        stopped = SystemClock.elapsedRealtime();
        // Turning the screen off is not leaving the app. A bottom screen that is in use by another
        // app stays with that app.
        left = which() == Hub.TOP && getSystemService(PowerManager.class).isInteractive()
                && Link.open && (Link.started || stopped - Link.stopped < 10000);
        Hub.sendState();
    }

    /** Coming back to the top screen brings the bottom one too, if both were left together. */
    private void bringOther() {
        if (!started || Link.open && (Link.started || Link.lent || Math.abs(stopped - Link.stopped) > 10000)) return;
        if (Hub.open(this, Hub.BOTTOM)) Hub.open(this, Hub.TOP); // keeps the buttons and keyboard on top
    }

    @Override protected void onPause() {
        super.onPause();
        saveTabs();
        Own.sync(false);
        CookieManager.getInstance().flush();
    }

    @Override protected void onDestroy() {
        if (Hub.pane == this) Hub.pane = null;
        Hub.sendState();
        ui.removeCallbacksAndMessages(null);
        for (Tab t : tabs) dropWeb(t);
        // Swiping the card away closes both screens.
        if (which() == Hub.TOP && isFinishing()) Link.send("close");
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (typing.showing()) { typing.hide(); Link.send("typeEnd"); return; }
        WebView w = tab().web;
        if (w != null && w.canGoBack()) w.goBack();
        else moveTaskToBack(true);
    }

    // ------------------------------------------------------------------ tabs

    private Tab tab() { return tabs.get(active); }

    WebView page() { return tabs.isEmpty() ? null : tab().web; }

    void restoreTabs() {
        for (Tab t : tabs) dropWeb(t);
        tabs.clear();
        try {
            JSONObject o = Hub.load(this);
            JSONArray a = o.getJSONArray("tabs");
            for (int i = 0; i < a.length(); i++) {
                Tab t = new Tab();
                t.url = a.getJSONObject(i).getString("url");
                t.title = a.getJSONObject(i).optString("title", "Logos");
                if (isVacant(t.url)) { t.url = Hub.HOST + LIBRARY; t.title = "Library"; }
                tabs.add(t);
            }
            active = Math.max(0, Math.min(o.optInt("active"), tabs.size() - 1));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        show(active);
    }

    void saveTabs() {
        try {
            JSONArray a = new JSONArray();
            for (Tab t : tabs) a.put(new JSONObject().put("url", t.url).put("title", t.title));
            Hub.save(this, new JSONObject().put("active", active).put("tabs", a).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void newTab(String url, String title) {
        Tab t = new Tab();
        t.url = url;
        t.title = title;
        tabs.add(t);
        show(tabs.size() - 1);
    }

    private void closeTab(int i) {
        dropWeb(tabs.remove(i));
        if (tabs.isEmpty()) {
            newTab(Hub.HOST + LIBRARY, "Library");
            return;
        }
        if (i < active) active--;
        show(Math.min(active, tabs.size() - 1));
    }

    private void show(int i) {
        active = i;
        typing.end();
        offer.setVisibility(View.GONE);
        Tab t = tabs.get(i);
        t.used = SystemClock.elapsedRealtime();
        if (t.web == null) {
            t.way = Hub.prefs(this).getString("way" + which(), "");
            t.web = makeWeb(t);
            Limited.load(this, t, () -> t.web.loadUrl(t.url));
        }
        for (Tab x : tabs) if (x.web != null) {
            x.web.setVisibility(x == t ? View.VISIBLE : View.GONE);
            if (x == t) x.web.onResume(); else x.web.onPause();
        }
        // A hidden book would keep its engine, and with it the room that the next book needs.
        for (Tab x : tabs) if (x != t && !Limited.is(x) && x.url.startsWith(Hub.HOST + "/books/")) dropWeb(x);
        errorView.setVisibility(t.failed == null ? View.GONE : View.VISIBLE);
        if (t.failed != null) {
            errorView.setText(t.failed);
            errorView.bringToFront();
        }
        showProgress();
        trimTabs();
        refreshBar();
        saveTabs();
    }

    private void showProgress() {
        Tab t = tab();
        int p = t.web == null || t.failed != null ? 100 : t.web.getProgress();
        progress.setProgress(Math.max(p, 8));
        progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        if (p < 100) progress.bringToFront();
    }

    private void switchTo(int i) {
        if (i == active) return;
        show(i);
        follow = true;
        readSoon();
    }

    private void readSoon() {
        if (!Limited.is(tab())) {
            ui.removeCallbacks(watch);
            stuck = blank = 0;
            ui.postDelayed(watch, 1000);
        }
        waits = 0;
        ui.removeCallbacks(readVerse);
        ui.postDelayed(readVerse, 300);
        vacant = 0;
        ui.removeCallbacks(fill);
        ui.postDelayed(fill, 700);
    }

    /** An address of Logos with no book in it, which would open as an empty page. */
    private static boolean isVacant(String url) {
        if (!isApp(url)) return false;
        Uri u = Uri.parse(url);
        String menu = u.getQueryParameter("activeMenu");
        return "/".equals(u.getPath()) && "one".equals(u.getQueryParameter("layout"))
                && !"true".equals(u.getQueryParameter("homePage")) && (menu == null || menu.isEmpty());
    }

    /** Opens the Library when Logos has nothing to show, such as after its last book was closed. */
    private final Runnable fill = new Runnable() {
        @Override public void run() {
            Tab t = tab();
            WebView w = t.web;
            if (w == null || t.failed != null) return;
            if (!started || checking) { ui.postDelayed(this, 3000); return; }
            w.evaluateJavascript(VACANT, v -> {
                if (t != tab() || t.web != w) return;
                if (v.equals("\"busy\"")) vacant = 0;
                else if (v.equals("\"empty\"") || v.equals("\"maybe\"")) vacant++;
                else return;
                long now = SystemClock.elapsedRealtime();
                if (vacant >= (v.equals("\"empty\"") ? 2 : 8) && (t.filled == 0 || now - t.filled > 15000)) {
                    t.filled = now;
                    Limited.load(PaneActivity.this, t, () -> t.web.evaluateJavascript("location.replace('" + LIBRARY + "')", null));
                    return;
                }
                ui.removeCallbacks(this);
                ui.postDelayed(this, 700);
            });
        }
    };

    /**
     * Some screens cannot draw Logos' full view. When a book has not appeared after a while, or its page
     * stays empty, this offers Logos' limited view, which shows the same book as plain text. The user decides.
     */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            Tab t = tab();
            WebView w = t.web;
            if (w == null || Limited.is(t) || !started || checking || t.failed != null) return;
            w.evaluateJavascript(STUCK, v -> {
                if (t != tab() || t.web != w || checking || !started) return;
                if (v.equals("\"waiting\"")) {
                    if (++stuck >= 15 && !ask(t)) return;
                    ui.postDelayed(this, 1000);
                } else if (v.equals("\"drawn\"")) {
                    Check.look(PaneActivity.this, w, 0, (ink, picture) -> {
                        if (t != tab() || t.web != w) return;
                        if (ink > 0) offer.setVisibility(View.GONE);
                        if (ink == 0 && (++blank < 4 || ask(t))) ui.postDelayed(this, 1500);
                    });
                } else {
                    offer.setVisibility(View.GONE);
                    waitFor = null;
                }
            });
        }
    };

    /** Shows the offer, unless the user has chosen to wait for this book. */
    private boolean ask(Tab t) {
        if (bookOf(t.url).equals(waitFor)) return false;
        android.content.pm.PackageInfo v = WebView.getCurrentWebViewPackage();
        says.setText("This book has not appeared. (" + Updater.installedName(this) + ", web viewer "
                + (v == null ? "?" : v.versionName.split("\\.")[0]) + ")\n" + (t.fault == null ? "Logos gave no reason." : t.fault));
        says.setTextSize(11);
        offer.setVisibility(View.VISIBLE);
        return true;
    }

    private static final Pattern ENGINE = Pattern.compile("abort|memory|wasm|webassembly|worker", Pattern.CASE_INSENSITIVE);

    private static String bookOf(String url) {
        List<String> path = Uri.parse(url).getPathSegments();
        return path.size() > 1 ? path.get(1) : url;
    }

    private Button choice(String text, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> { offer.setVisibility(View.GONE); r.run(); });
        return b;
    }

    /** Keeps memory in check by unloading the tabs that were looked at longest ago. */
    private void trimTabs() {
        while (true) {
            int live = 0;
            Tab oldest = null;
            for (Tab t : tabs) if (t.web != null) {
                live++;
                if (t != tab() && (oldest == null || t.used < oldest.used)) oldest = t;
            }
            if (live <= LIVE_TABS || oldest == null) return;
            dropWeb(oldest);
        }
    }

    private void dropWeb(Tab t) {
        if (t.web == null) return;
        WebView w = t.web;
        t.web = null;
        stage.removeView(w);
        w.destroy();
    }

    void dropOthers() {
        for (Tab t : tabs) if (t != tab()) dropWeb(t);
    }

    void reloadAll() {
        dropOthers();
        reload();
    }

    private void reload() {
        Tab t = tab();
        if (t.web == null) return;
        t.failed = null;
        Limited.load(this, t, () -> t.web.reload());
        show(active);
    }

    private void sendToOther(Tab t, boolean move) {
        if (!Hub.addTab(this, t.url, t.title)) {
            toast("No second screen found");
            return;
        }
        if (move) closeTab(tabs.indexOf(t));
    }

    // ------------------------------------------------------------------- bar

    void refreshBar() {
        strip.removeAllViews();
        View on = null;
        for (int i = 0; i < tabs.size(); i++) {
            final int n = i;
            final Tab t = tabs.get(i);
            boolean sel = i == active;
            LinearLayout chip = new LinearLayout(this);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(sel ? TAB_ON : TAB);
            bg.setCornerRadius(dp(8));
            chip.setBackground(bg);
            TextView name = label(t.title, sel ? BAR : 0xFFD5DBE6);
            name.setMaxWidth(dp(130));
            name.setPadding(dp(12), 0, dp(4), 0);
            chip.addView(name, new LinearLayout.LayoutParams(-2, -1));
            TextView x = label("×", sel ? BAR : 0xFFD5DBE6);
            x.setTextSize(18);
            x.setContentDescription("Close " + t.title);
            x.setPadding(dp(8), 0, dp(12), 0);
            x.setOnClickListener(v -> closeTab(n));
            chip.addView(x, new LinearLayout.LayoutParams(-2, -1));
            chip.setOnClickListener(v -> switchTo(n));
            chip.setOnLongClickListener(v -> {
                PopupMenu m = new PopupMenu(this, v);
                m.getMenu().add("Move to other screen").setOnMenuItemClickListener(q -> { sendToOther(t, true); return true; });
                m.getMenu().add("Also open on other screen").setOnMenuItemClickListener(q -> { sendToOther(t, false); return true; });
                m.getMenu().add("Close").setOnMenuItemClickListener(q -> { closeTab(tabs.indexOf(t)); return true; });
                m.show();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(32));
            lp.setMargins(dp(4), 0, 0, 0);
            strip.addView(chip, lp);
            if (sel) on = chip;
        }
        linkButton.setTextColor(Hub.linked(this) ? ACCENT : 0xFF8D98AB);
        final View target = on;
        if (target != null) stripScroll.post(() -> {
            int l = target.getLeft(), r = target.getRight(), sx = stripScroll.getScrollX();
            if (l < sx || r > sx + stripScroll.getWidth())
                stripScroll.smoothScrollTo(Math.max(0, r - stripScroll.getWidth() + dp(4)), 0);
        });
    }

    private void showNewTab(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        for (String[] p : PLACES)
            m.getMenu().add(p[0]).setOnMenuItemClickListener(q -> { newTab(Hub.HOST + p[1], p[0]); return true; });
        m.getMenu().add("Copy of this tab").setOnMenuItemClickListener(q -> { newTab(tab().url, tab().title); return true; });
        m.show();
    }

    private void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        item(m, "Move tab to other screen", () -> sendToOther(tab(), true));
        item(m, "Swap screens", () -> Hub.swap(this));
        SubMenu r = m.getMenu().addSubMenu("Rotate");
        item(r, "This screen: turn left", () -> setTurn(turn + 3));
        item(r, "This screen: turn right", () -> setTurn(turn + 1));
        item(r, "Both screens: turn left", () -> turnBoth(turn + 3));
        item(r, "Both screens: turn right", () -> turnBoth(turn + 1));
        item(r, "Both screens: back to normal", () -> turnBoth(0));
        if (Link.started) item(m, "Type here from the " + Hub.name(Hub.other(which())) + " screen", () -> typing.ask(true));
        item(m, "Larger text", () -> setPageWidth(pageWidth * 9 / 10));
        item(m, "Smaller text", () -> setPageWidth(pageWidth * 10 / 9));
        item(m, "Reload", this::reload);
        boolean limited = Limited.is(tab());
        item(m, limited ? "Full view on this screen" : "Limited view on this screen", () -> useWay(limited ? "" : Check.LIMITED));
        item(m, "Another app on this screen…", () -> Apps.pick(this));
        if (!Link.started)
            item(m, "Bring Logos Duo back to the " + Hub.name(Hub.other(which())) + " screen", () -> { if (!Hub.open(this, Hub.other(which()))) toast("No second screen found"); });
        item(m, "Books won't open? Check this screen", () -> Check.start(this));
        item(m, "Check for updates", () -> Updater.check(this, true));
        item(m, "Controls and help", this::showHelp);
        item(m, "Close both screens", () -> {
            Link.send("close");
            finishAndRemoveTask();
        });
        m.show();
    }

    private static void item(PopupMenu m, String text, Runnable r) { item(m.getMenu(), text, r); }

    private static void item(Menu m, String text, Runnable r) {
        m.add(text).setOnMenuItemClickListener(q -> { r.run(); return true; });
    }

    // -------------------------------------------------------------- rotation

    private void turnBoth(int quarters) {
        setTurn(quarters);
        android.os.Bundle b = Link.say("turn");
        b.putInt("quarters", quarters);
        Link.send(b);
    }

    void setTurn(int quarters) {
        Display d = getWindowManager().getDefaultDisplay();
        if (turn == 0) base = d.getRotation();
        turn = quarters % 4;
        Hub.prefs(this).edit().putInt("turn" + which(), turn).putInt("base" + which(), base).apply();
        applyTurn();
    }

    /** Lets Android turn the display, so the keyboard and menus turn too. If it will not, turns the picture instead. */
    private void applyTurn() {
        ui.removeCallbacks(checkTurn);
        flipped = false;
        waited = 0;
        if (turn == 0 || Hub.prefs(this).getBoolean("fixed" + which() + turn, false)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            turner.turn(turn);
            return;
        }
        setRequestedOrientation(orientation(base + turn));
        ui.postDelayed(checkTurn, 600);
    }

    private final Runnable checkTurn = () -> {
        int got = (getWindowManager().getDefaultDisplay().getRotation() - base + 4) % 4;
        if (got == turn) {
            turner.turn(0);
        } else if (++waited < 5) {
            ui.postDelayed(this.checkTurn, 600);
        } else if (!flipped && turn % 2 == 1 && got == (turn + 2) % 4) {
            flipped = true; // this display counts the other way round
            waited = 0;
            setRequestedOrientation(orientation(base + turn + 2));
            ui.postDelayed(this.checkTurn, 600);
        } else {
            Hub.prefs(this).edit().putBoolean("fixed" + which() + turn, true).apply();
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            turner.turn(turn);
        }
    };

    private int orientation(int rotation) {
        Display d = getWindowManager().getDefaultDisplay();
        Point p = new Point();
        d.getRealSize(p);
        boolean wide = (p.x > p.y) == (d.getRotation() % 2 == 0); // how the panel itself is built
        int q = rotation % 4;
        if (wide) return new int[]{ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT}[q];
        return new int[]{ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE}[q];
    }

    int displayId() { return getWindowManager().getDefaultDisplay().getDisplayId(); }

    /** Another app now has this screen, so coming back to the top one leaves it alone. */
    void lend() { lent = true; Hub.sendState(); }

    private void showHelp() {
        new AlertDialog.Builder(this).setTitle("Logos Duo " + Updater.installedName(this))
                .setMessage("+  opens a new tab on this screen.\n"
                        + "↓ / ↑  opens this page on the other screen too. Hold a tab to move it.\n"
                        + "Link  keeps both screens on the same verse. The screen you touch leads.\n\n"
                        + "In the Library, tap anywhere on a book to open it.\n"
                        + "⋮  has Rotate, for holding the Thor like a book, and Another app on this screen.\n"
                        + "⋮  also switches this screen between Logos' full view and limited view, which shows books as plain text. "
                        + "If a book does not appear, the app offers that switch.\n\n"
                        + "If no keyboard comes up for a text box, the other screen shows a line to type in. "
                        + "⋮, Type here from the other screen, opens it too.\n\n"
                        + "Left stick scrolls the top screen, right stick the bottom.\n"
                        + "L1 / R1 change tabs on top, L2 / R2 on the bottom.\n\n"
                        + "Sign in once, on either screen, with your Logos email and password. The other screen follows. "
                        + "Google does not allow its sign-in inside apps like this one.\n\n"
                        + "The regular Logos app keeps its own sign-in, because Android does not let apps share one.")
                .setPositiveButton("OK", null).show();
    }

    // ------------------------------------------------------------------ page

    @SuppressWarnings({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private WebView makeWeb(Tab t) {
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportMultipleWindows(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        logosCheck(w, t.url);
        if (t.way.equals(Check.LAYER)) w.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        w.setWebViewClient(new Client(t));
        w.setWebChromeClient(new Chrome(t));
        w.setOnTouchListener((v, e) -> { // takes the keyboard back from the line for the other screen
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && typing.showing()) v.requestFocus();
            return false;
        });
        stage.addView(w, new FrameLayout.LayoutParams(-1, -1));
        return w;
    }

    /** Logos pages ask Logos' own sign-in service who is signed in. Everywhere else, outside cookies stay off. */
    private static void logosCheck(WebView w, String url) {
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, isApp(url));
    }

    /** Lays the page out at a chosen width and lets the WebView scale it to fit, so text stays sharp. */
    private void applyWidth(WebView w) {
        w.evaluateJavascript("(function(){var m=document.querySelector('meta[name=viewport]');"
                + "if(!m){if(!document.head)return;m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}"
                + "var c='width=" + cssWidth() + ", user-scalable=no';if(m.content!==c)m.content=c;})()", null);
    }

    // ----------------------------------------------------- for the check only

    /** A page over the current tab, set up like any tab but not kept as one. */
    void probe(Tab t) {
        for (Tab x : tabs) if (x.web != null) { x.web.setVisibility(View.GONE); x.web.onPause(); }
        t.web = makeWeb(t);
        Limited.load(this, t, () -> t.web.loadUrl(t.url));
    }

    void endProbe(Tab t) { dropWeb(t); }

    void backToTabs() { show(active); }

    /** Unloads this screen's pages; backToTabs brings the current one back. */
    void park() { for (Tab t : tabs) dropWeb(t); }

    private void keepWay(String way) {
        Hub.prefs(this).edit().putString("way" + which(), way).apply();
        tab().way = way;
    }

    boolean turnedByUs() { return turner.turned(); }

    void useWay(String way) {
        keepWay(way);
        park();
        show(active);
    }

    FrameLayout stage() { return stage; }

    String facts() {
        int live = 0;
        for (Tab t : tabs) if (t.web != null) live++;
        return "tabs " + tabs.size() + " (" + live + " loaded), page width " + cssWidth() + ", turned " + turn
                + ", own process" + (Link.up() ? ", in touch with the other screen" : ", no answer from the other screen");
    }

    /** The chosen width is for a screen held the wide way. A narrower one shows less, at the same text size. */
    private int cssWidth() {
        Point p = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(p);
        int now = stage.getWidth();
        return now == 0 ? pageWidth : Math.max(320, Math.round(pageWidth * (float) now / Math.max(p.x, p.y)));
    }

    private void setPageWidth(int px) {
        pageWidth = Math.max(320, Math.min(1600, px));
        Hub.prefs(this).edit().putInt("width" + which(), pageWidth).apply();
        for (Tab t : tabs) if (t.web != null) applyWidth(t.web);
    }

    /** The other screen went to a verse. */
    void goToVerse(String ref) {
        long now = SystemClock.uptimeMillis();
        if (now - sentAt > 4000) lately.clear();
        sentAt = now;
        String to = JSONObject.quote(ref);
        lately.remove(to);
        follow(ref, 1);
        if (!lately.isEmpty()) settle(ref, 3);
        lately.add(to);
    }

    /**
     * Logos drops a verse that arrives while it is still on its way to the one before, so look again and repeat it.
     * The box can show the new verse first and fall back later: one good look is not enough.
     */
    private void settle(String ref, int looks) {
        WebView w = tab().web;
        int mine = chase;
        ui.postDelayed(() -> {
            if (mine != chase || w == null || tab().web != w) return;
            w.evaluateJavascript(CURRENT_VERSE, is -> {
                if (mine != chase) return;
                if (lately.contains(is) && !JSONObject.quote(ref).equals(is)) follow(ref, 1);
                if (looks > 1) settle(ref, looks - 1);
            });
        }, 1200);
    }

    private void follow(String ref, int tries) {
        stopFollowing();
        following = true;
        bringToVerse(ref, tries, 40);
    }

    /** Waits for a book that is still opening, then sends it to the verse until it responds. */
    private void bringToVerse(String ref, int tries, int patience) {
        WebView w = tab().web;
        if (w == null) return;
        int mine = chase;
        w.evaluateJavascript(String.format(GO_TO_VERSE, JSONObject.quote(ref)), was -> {
            if (mine != chase) return;
            if ("null".equals(was) && patience > 0) {
                retry = () -> { if (tab().web == w) bringToVerse(ref, tries, patience - 1); };
                ui.postDelayed(retry, 500);
                return;
            }
            if (was.equals(JSONObject.quote(ref)) || tries <= 1) { following = false; return; }
            retry = () -> {
                if (tab().web != w) return;
                w.evaluateJavascript(CURRENT_VERSE, is -> {
                    if (mine == chase && is.equals(was)) bringToVerse(ref, tries - 1, patience);
                });
            };
            ui.postDelayed(retry, 1500);
        });
    }

    private void stopFollowing() {
        chase++;
        following = false;
        if (retry != null) ui.removeCallbacks(retry);
        retry = null;
    }

    private final Runnable saver = () -> { saveTabs(); Blocker.clearTracking(); Own.sync(false); };

    private final Runnable readVerse = new Runnable() {
        @Override public void run() {
            WebView w = tab().web;
            if (w == null) return;
            w.evaluateJavascript(READ_VERSE, v -> {
                try {
                    String r = new JSONArray("[" + v + "]").optString(0, "");
                    if (r.equals("wait|") && waits++ < 20) {
                        ui.removeCallbacks(this);
                        ui.postDelayed(this, 700);
                        return;
                    }
                    if (follow && r.isEmpty() && w.getProgress() < 100) return;
                    if (follow || r.startsWith("blank|") || (following && r.startsWith("loaded|"))) {
                        follow = false;
                        stopFollowing();
                        if (Hub.verse != null && Hub.linked(PaneActivity.this)) follow(Hub.verse, 6);
                    } else if (r.startsWith("moved|")) {
                        if (following) stopFollowing(); // it arrived; that is not the user moving
                        else Hub.verseChanged(PaneActivity.this, r.substring(6));
                    }
                } catch (JSONException ignored) { /* page was mid-load */ }
            });
        }
    };

    private static boolean isApp(String url) { return url != null && url.startsWith(Hub.HOST + "/"); }

    private final class Client extends WebViewClient {
        private final Tab t;
        Client(Tab t) { this.t = t; }

        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String scheme = r.getUrl().getScheme();
            if ("http".equals(scheme) || "https".equals(scheme)) {
                if (r.isForMainFrame() && isApp(r.getUrl().toString())) Limited.leaving(t);
                return false;
            }
            if ("mailto".equals(scheme) || "tel".equals(scheme)) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                } catch (ActivityNotFoundException e) {
                    toast("No app can open that link");
                }
            }
            return true;
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            return Blocker.blocks(r.getUrl()) ? Blocker.nothing(r) : null;
        }

        @Override public void onPageStarted(WebView v, String url, Bitmap icon) {
            prepare(v, url);
            Own.visited(url);
            t.failed = null;
            t.fault = null;
            if (t == tab()) { waitFor = null; typing.end(); }
            logosCheck(v, url);
            if (url.startsWith("https://auth.faithlife.com/")) t.auth = true;
            if (url.startsWith("https://accounts.google.com/"))
                toast("Google blocks its sign-in here. Go back and use your email and password.");
        }

        /** Harmless to repeat on the same page. */
        private void prepare(WebView v, String url) {
            if (isApp(url)) v.evaluateJavascript((t.log == null ? "" : Check.WATCH) + (t.way.equals(Check.PLAIN) ? "" : WHOLE_BOOKS)
                    + (t.way.equals(Check.FRESH) ? FRESH_PAGE : "") + BOOK_ROWS + TOUCHED, null);
        }

        @Override public void onPageCommitVisible(WebView v, String url) {
            Limited.loaded(t);
            applyWidth(v);
            prepare(v, url);
        }

        @Override public void onPageFinished(WebView v, String url) {
            Limited.loaded(t);
            applyWidth(v);
            prepare(v, url);
            Blocker.clearTracking();
            if (t.failed == null && t == tab()) errorView.setVisibility(View.GONE);
            if (t == tab()) readSoon();
            if (t.auth && isApp(url)) {
                t.auth = false;
                Hub.signedIn(PaneActivity.this);
                CookieManager.getInstance().flush();
            } else if (isApp(url)) {
                Own.sync(false);
            }
        }

        // Logos rewrites its address as you move, which is the cue that the verse changed.
        @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            if (isApp(url)) t.url = url;
            Boolean on = t == tab() ? Limited.chosen() : null;
            if (on != null) keepWay(on ? Check.LIMITED : "");
            ui.removeCallbacks(saver);
            ui.postDelayed(saver, 1000);
            if (t == tab()) readSoon();
        }

        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse a) {
            if (t.log != null) Check.note(t, a.getStatusCode() + " " + Check.brief(r.getUrl()));
        }

        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (t.log != null) Check.note(t, e.getDescription() + " " + Check.brief(r.getUrl()));
            if (!r.isForMainFrame()) return;
            Limited.loaded(t);
            t.failed = "Logos could not be reached.\n" + e.getDescription()
                    + "\n\nThis app needs an internet connection. For downloaded books, use ⋮ then \"Another app on this screen\" and pick Logos."
                    + "\n\nTap to try again.";
            if (t == tab()) show(active);
        }

        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            if (t.log != null) Check.note(t, d.didCrash() ? "the page viewer crashed" : "Android stopped the page viewer to free memory");
            dropWeb(t);
            Limited.loaded(t);
            if (t == tab()) ui.post(() -> show(active));
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        private final Tab t;
        Chrome(Tab t) { this.t = t; }

        @Override public void onProgressChanged(WebView v, int p) { if (t == tab()) showProgress(); }

        @Override public void onReceivedTitle(WebView v, String title) {
            if (TextUtils.isEmpty(title) || t.failed != null) return;
            t.title = title.replace(" - Logos Bible Study", "");
            refreshBar();
        }

        @Override public boolean onConsoleMessage(ConsoleMessage m) {
            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                if (t.log != null) Check.note(t, m.message());
                if (ENGINE.matcher(m.message()).find()) t.fault = m.message().replaceFirst("^Uncaught ", "").split("\n", 2)[0];
            }
            return super.onConsoleMessage(m);
        }

        /** A page that Logos opens in a new window goes to the other screen. */
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
            if (!gesture) return false;
            WebView probe = new WebView(PaneActivity.this);
            probe.setWebViewClient(new WebViewClient() {
                private boolean done;
                private void take(String url) {
                    if (done || url == null || url.startsWith("about:")) return;
                    done = true;
                    Uri u = Uri.parse(url);
                    if (!"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) return;
                    if (!isApp(url) || !Hub.addTab(PaneActivity.this, url, "Logos"))
                        newTab(url, "Logos");
                    ui.post(probe::destroy);
                }
                @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                    take(r.getUrl().toString());
                    return true;
                }
                @Override public void onPageStarted(WebView w, String url, Bitmap icon) { take(url); }
            });
            ((WebView.WebViewTransport) msg.obj).setWebView(probe);
            msg.sendToTarget();
            return true;
        }
    }

    // -------------------------------------------------------------- controls

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { Hub.lead(); stopFollowing(); }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) typing.touched();
        return super.dispatchTouchEvent(e);
    }

    /** Buttons reach whichever screen has focus, so each one names the screen it works on. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode(), pane, step;
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_L1: pane = Hub.TOP; step = -1; break;
            case KeyEvent.KEYCODE_BUTTON_R1: pane = Hub.TOP; step = 1; break;
            case KeyEvent.KEYCODE_BUTTON_L2: pane = Hub.BOTTOM; step = -1; break;
            case KeyEvent.KEYCODE_BUTTON_R2: pane = Hub.BOTTOM; step = 1; break;
            default:
                Typing.key(e);
                if (e.getAction() == KeyEvent.ACTION_DOWN && code != KeyEvent.KEYCODE_BACK && !typing.showing()) Hub.lead();
                return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) stepTab(pane, step);
        return true;
    }

    /** L2 and R2 may arrive as a button, an analog trigger, or both; count one press once. */
    private void stepTab(int pane, int step) {
        long now = SystemClock.uptimeMillis();
        if (pane == Hub.BOTTOM) {
            if (now - lastTrigger < 250) return;
            lastTrigger = now;
        }
        if (pane == which()) { stepTab(step); return; }
        android.os.Bundle b = Link.say("step");
        b.putInt("by", step);
        Link.send(b);
    }

    void stepTab(int step) { switchTo((active + step + tabs.size()) % tabs.size()); }

    private void wheel(int pane, float amount) {
        if (amount == 0) return;
        if (pane == which()) { wheel(amount); return; }
        android.os.Bundle b = Link.say("wheel");
        b.putFloat("by", amount);
        Link.send(b);
    }

    private void trigger(MotionEvent e) {
        float l = Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE));
        float r = Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
        if (l > 0.5f && !leftDown) stepTab(Hub.BOTTOM, -1);
        if (r > 0.5f && !rightDown) stepTab(Hub.BOTTOM, 1);
        leftDown = l > 0.3f;
        rightDown = r > 0.3f;
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (e.isFromSource(InputDevice.SOURCE_JOYSTICK) && e.getAction() == MotionEvent.ACTION_MOVE) {
            trigger(e);
            stickLeft = dead(e.getAxisValue(MotionEvent.AXIS_Y));
            stickRight = dead(e.getAxisValue(MotionEvent.AXIS_RZ));
            if (!scrolling && (stickLeft != 0 || stickRight != 0)) {
                scrolling = true;
                ui.post(stickScroll);
            }
            // The D-pad arrives on the same event; let the system turn it into arrow keys.
            if (e.getAxisValue(MotionEvent.AXIS_HAT_X) == 0 && e.getAxisValue(MotionEvent.AXIS_HAT_Y) == 0
                    && scrolling) return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    private static float dead(float v) { return Math.abs(v) < 0.2f ? 0 : v; }

    private final Runnable stickScroll = new Runnable() {
        @Override public void run() {
            if ((stickLeft == 0 && stickRight == 0) || !hasWindowFocus()) {
                scrolling = false;
                return;
            }
            wheel(Hub.TOP, -stickLeft);
            wheel(Hub.BOTTOM, -stickRight);
            ui.postDelayed(this, 32);
        }
    };

    /** Logos scrolls inside its own panels, so send a mouse wheel over the reading area. */
    void wheel(float amount) {
        WebView w = tab().web;
        if (w == null || w.getWidth() == 0) return;
        Hub.lead();
        stopFollowing();
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = w.getWidth() * 0.25f;
        c.y = w.getHeight() * 0.7f;
        c.setAxisValue(MotionEvent.AXIS_VSCROLL, amount * 0.35f);
        MotionEvent e = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1,
                new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c},
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        w.dispatchGenericMotionEvent(e);
        e.recycle();
    }

    // --------------------------------------------------------------- helpers

    private TextView label(String text, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(13);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private TextView button(String text, String description, View.OnClickListener l) {
        TextView v = label(text, 0xFFF4F1EA);
        v.setTextSize(text.length() == 1 ? 20 : 13);
        v.setMinWidth(dp(44));
        v.setContentDescription(description);
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(-2, ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
