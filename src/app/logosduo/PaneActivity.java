package app.logosduo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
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
import android.view.MotionEvent;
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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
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
     * Reports what happened since the last call as "kind|verse". "moved": an open book was scrolled to that
     * verse. "went": it was sent there. "blank": a book was just opened with no verse yet. "loaded": a book that was still
     * opening has now reached its first verse. "wait": still opening, ask again. "": nothing to act on, which includes
     * a book opened at a verse of its own (from a link, say), so that it stays where it was sent.
     * Logos empties the box for a moment on the way to another verse, so a book keeps the last verse it had.
     */
    private static final String READ_VERSE =
            "(function(){var q='input[data-amplitude-id=\"resource-navigation-input\"]',o=window.__duo||{},h=window.__duoHand||{},n={},r='',"
            + "seen=0,empty=0,key=" + BOOK_KEY + ";document.querySelectorAll(q).forEach(function(i){if(!i.offsetParent)return;"
            + "var k=key(i),v=i.value,had=o[k]||'',hand=h[k];seen++;if(!v)empty++;else delete h[k];n[k]=v||had;if(r)return;"
            + "if(v&&v!==had&&(had||hand))r=(window.__duoPages&&__duoPages.meant?'went|':'moved|')+v;"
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

    /** The one verse of a book on this screen: "" at a title page, null without a book. */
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
            "(function(){var home=document.querySelector('#main-workspace .home-container,.home-container');"
            + "if(/[?&]homePage=true/.test(location.search)&&home&&home.offsetParent)return '';" // Logos' own start page covers the book
            + "if(!navigator.onLine)return '';var b=0,w=0;"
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

    private static String pages;

    /** The script that makes both screens read like one long page. */
    private String pages() {
        if (pages == null) try (java.io.InputStream in = getResources().openRawResource(getResources().getIdentifier("pages", "raw", getPackageName()))) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            pages = all.toString("UTF-8");
        } catch (java.io.IOException x) { throw new IllegalStateException(x); }
        return pages;
    }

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
        boolean moved;    // since it was opened, so its address is of a new place
        boolean exact;    // its page says where the text on the screen begins and ends, see pages.js
    }

    /** What this screen had when the arrow was tapped, here or on the other screen. Tapping it again brings that back on both. */
    private static final class Before {
        Tab tab, copy;    // the one that was open, and the one that the arrow opened here; either may be gone by now
        String url, title, copyUrl;
        int mode;         // linked, locked or neither
    }

    private final List<Tab> tabs = new ArrayList<>();
    private Before before;
    private boolean atHome = true; // what the other screen was last told
    private String toldBook = "";
    private boolean byVerse;       // the screens show the same verse, not one long page
    private int active;
    private int pageWidth; // width the page is laid out at, in CSS pixels
    private LinearLayout strip;
    private HorizontalScrollView stripScroll;
    private TextView errorView;
    private ImageView linkButton, lockButton, otherButton;
    private LinearLayout root, bar;
    private View aimed;        // the button that this touch is meant for
    private FrameLayout stage;
    private ProgressBar progress;
    private Turner turner;
    private FrameLayout frame;  // everything on this screen, and a menu over it
    private View sheet;         // that menu, while it is open
    private final List<View> rows = new ArrayList<>(); // what can be chosen in it
    private int row;            // the one the D-pad is at, or -1
    private TextView note;      // a short message at the bottom
    private Held held;
    private int turn, base;    // quarters clockwise from normal; how Android had the display when it was normal
    private boolean wide;      // whether the screen was wider than high then
    private boolean flipped;   // this display counts the quarters the other way round
    private boolean reversed;  // and this one has its normal way as the "reverse" one
    private View panel;        // a message in the middle of the screen, such as Manual rotate
    boolean manual;            // that is what it is
    private long manualAt, fixedAt = -200000;
    private int fixes, hat;
    private boolean triedOther;
    private final boolean[] refuses = new boolean[4]; // the turns that Android would not make, asked again after a restart
    private int waited, fits;
    private boolean asked;     // Android, to turn the display
    private long turnedAt;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private float stickLeft, stickRight;
    private boolean scrolling, leftDown, rightDown;
    private Runnable retry;
    private boolean follow;    // the user switched tabs: bring that book to the shared place
    private int waits;
    private boolean following; // on its way there
    private int chase;         // tells an old answer from the current one
    private String gliding;    // how far the other screen has moved, while this page is busy
    private long glideBusy;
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
        Look.read(this);
        if (which() == Hub.TOP) Hub.crossed = Hub.prefs(this).getBoolean("crossed", false);
        Link.connect();
        pageWidth = Hub.prefs(this).getInt("width" + which(), which() == Hub.TOP ? 860 : 520);

        bar = new LinearLayout(this);
        root = new LinearLayout(this) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) { return super.dispatchTouchEvent(aim(e)); }
        };
        root.setOrientation(LinearLayout.VERTICAL);

        bar.setGravity(Gravity.CENTER_VERTICAL);
        strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.addView(strip);
        bar.addView(stripScroll, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(button("plus", "New tab", this::showNewTab));
        otherButton = button("arrow_down", "", v -> {
            if (canGoBack()) bothBack(); else openOnBoth();
        });
        bar.addView(otherButton);
        bar.addView(button("rotate", "Rotate", this::showRotate));
        linkButton = button("link_off", "", v -> {
            Hub.setMode(this, Hub.mode(this) ^ Hub.LINKED);
            boolean on = Hub.linked(this), locked = Hub.locked(this);
            if (on || locked) lineUp(4);
            toast(locked ? lockedHow() : on ? "Link on: a verse you go to opens on both screens" : "Link off: each screen keeps its own place");
        });
        bar.addView(linkButton);
        lockButton = button("lock_off", "", v -> {
            Hub.setMode(this, Hub.mode(this) ^ Hub.LOCKED);
            boolean on = Hub.locked(this);
            if (on) lineUp(4); // unlocking moves nothing
            toast(on ? lockedHow() : "Unlocked: each screen scrolls by itself");
        });
        bar.addView(lockButton);
        bar.addView(button("more", "Menu", this::showMenu));
        root.addView(bar, new LinearLayout.LayoutParams(-1, dp(44)));

        stage = new FrameLayout(this);
        errorView = new TextView(this);
        errorView.setGravity(Gravity.CENTER);
        errorView.setTextSize(16);
        errorView.setPadding(dp(24), dp(24), dp(24), dp(24));
        errorView.setOnClickListener(v -> reload());
        stage.addView(errorView, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(Look.GOLD));
        stage.addView(progress, new FrameLayout.LayoutParams(-1, dp(4), Gravity.TOP));
        stage.addOnLayoutChangeListener((v, l, t, r, m, ol, ot, or, om) -> {
            if (r - l != or - ol) for (Tab x : tabs) if (x.web != null) applyWidth(x.web);
        });
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        offer = new LinearLayout(this);
        offer.setGravity(Gravity.CENTER_VERTICAL);
        offer.setPadding(dp(14), 0, dp(6), 0);
        says = label("", Look.CREAM);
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
        TextView whose = label("", Look.GOLD);
        whose.setPadding(0, 0, dp(12), 0);
        line.addView(whose);
        TextView enter = Look.pill(this, "Enter", 0xFF46546E, Look.CREAM, null);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.leftMargin = dp(8);
        line.addView(enter, gap);
        ImageView shut = button("close", "Close", null);
        line.addView(shut);
        typing = new Typing(this, line, whose, enter, shut);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(52)));

        // Full screen, but make room for the on-screen keyboard.
        turner = new Turner(this);
        frame = new FrameLayout(this) {
            // After a touch Android swallows the first press of the D-pad, unless it is taken here already.
            @Override public boolean dispatchKeyEventPreIme(KeyEvent e) {
                return manualKey(e) || sheetKey(e) || super.dispatchKeyEventPreIme(e);
            }
        };
        frame.setDefaultFocusHighlightEnabled(false);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        turner.addView(frame);
        turner.setOnApplyWindowInsetsListener((v, in) -> {
            int kb = android.os.Build.VERSION.SDK_INT >= 30
                    ? in.getInsets(WindowInsets.Type.ime()).bottom : 0;
            v.setPadding(0, 0, 0, kb);
            // Android also calls a keyboard visible that takes up no room at all.
            if (kb > 0 != keyboard) { keyboard = kb > 0; Hub.sendState(); }
            return in;
        });
        paint();
        setContentView(turner);
        held = new Held(this);
        turn = Hub.prefs(this).getInt("turn" + which(), 0);
        Display d = getWindowManager().getDefaultDisplay();
        Point size = new Point();
        d.getRealSize(size);
        // The display may be on its side at the moment, because Android has turned it. With two screens, wide is normal.
        boolean shape = size.x >= size.y;
        wide = Hub.prefs(this).getBoolean("wide" + which(), shape || Hub.secondDisplay(this) != null);
        base = turn == 0 && shape == wide ? d.getRotation()
                : Hub.prefs(this).getInt("base" + which(), shape == wide ? 0 : (d.getRotation() + 1) % 2);
        if (turn == 0 && shape != wide && which() == Hub.TOP) held.trust(normalSide());
        flipped = Hub.prefs(this).getBoolean("flipped" + which(), false);
        reversed = Hub.prefs(this).getBoolean("reversed" + which(), false);
        applyTurn();
        turner.addOnLayoutChangeListener((v, l, t, r, m, ol, ot, or, om) -> {
            if (r - l == or - ol && m - t == om - ot) return;
            ui.post(this::fitPicture);
            ui.removeCallbacks(checkFrame);
            if (asked) ui.postDelayed(checkFrame, 250);
        });
        getSystemService(DisplayManager.class).registerDisplayListener(displays, ui);
        Blocker.clearTracking();
        Hub.fullViewFirst(this);
        restoreTabs();
        if (b == null) takeTab(getIntent());
        if (which() == Hub.TOP && b == null) Updater.check(this, false);
    }

    /** The other screen may have started this one to show something in it. */
    private void takeTab(Intent i) {
        if (i.getStringExtra("url") != null) takeTab(i.getStringExtra("url"), i.getStringExtra("title"), i.getBooleanExtra("back", false));
    }

    void takeTab(String url, String title, boolean back) {
        if (back) remember();
        newTab(url, title);
        if (!back) return;
        before.copy = tab();
        before.copyUrl = url;
        saveTabs();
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
        held.listen(true);
        Hub.sendState();
        Hub.arrange();
    }

    @Override protected void onStop() {
        super.onStop();
        started = false;
        held.listen(false);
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
        getSystemService(DisplayManager.class).unregisterDisplayListener(displays);
        ui.removeCallbacksAndMessages(null);
        for (Tab t : tabs) dropWeb(t);
        // Swiping the card away closes both screens.
        if (which() == Hub.TOP && isFinishing()) Link.send("close");
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (sheet != null) { hideSheet(); return; }
        if (panel != null) { hidePanel(); return; }
        if (leave != null) { Runnable r = leave; leave = null; r.run(); return; }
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
        before = null;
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
            JSONObject was = o.optJSONObject("before");
            if (was != null) {
                before = new Before();
                before.tab = tabAt(was.optInt("tab", -1));
                before.copy = tabAt(was.optInt("copy", -1));
                before.url = was.getString("url");
                before.title = was.optString("title", "Logos");
                before.copyUrl = was.optString("copyUrl");
                before.mode = was.optInt("mode");
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        show(active);
    }

    /** These pages were on the other screen until now. */
    void rejoin() { follow = Hub.locked(this); }

    void saveTabs() {
        try {
            JSONArray a = new JSONArray();
            for (Tab t : tabs) a.put(new JSONObject().put("url", t.url).put("title", t.title));
            JSONObject o = new JSONObject().put("active", active).put("tabs", a);
            if (before != null)
                o.put("before", new JSONObject().put("tab", tabs.indexOf(before.tab)).put("copy", tabs.indexOf(before.copy))
                        .put("url", before.url).put("title", before.title).put("copyUrl", before.copyUrl).put("mode", before.mode));
            Hub.save(this, o.toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private Tab tabAt(int i) { return i < 0 || i >= tabs.size() ? null : tabs.get(i); }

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
            t.moved = false;
            Limited.load(t, () -> t.web.loadUrl(t.url));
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
        showArrow(); // first, because it notices when another book changes what the pair is
        pair();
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
        follow = true;
        show(i);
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
                    Limited.load(t, () -> t.web.evaluateJavascript("location.replace('" + LIBRARY + "')", null));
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

    private TextView choice(String text, Runnable r) {
        TextView b = Look.pill(this, text, 0xFF46546E, Look.CREAM, () -> { offer.setVisibility(View.GONE); r.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(6), 0, 0, 0);
        b.setLayoutParams(lp);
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
        t.moved = false;
        Limited.load(t, () -> t.web.reload());
        show(active);
    }

    // ---------------------------------------------------- the arrow, and back

    /** The arrow: this page on the other screen too. Both remember what they had. */
    private void openOnBoth() {
        Tab t = tab();
        if (!Hub.addTab(this, t.url, t.title, true)) {
            toast("No second screen found");
            return;
        }
        remember();
        Link.home = false; // it will say so itself in a moment
        saveTabs();
        refreshBar();
        toast("Now on both screens. Tap the gold arrow to bring back what each screen had.");
    }

    private void remember() {
        Tab t = tab();
        before = new Before();
        before.tab = t;
        before.url = t.url;
        before.title = t.title;
        before.mode = Hub.mode(this);
    }

    /** This screen shows what it had before the arrow, or the arrow was not used. */
    boolean home() { return before == null || tab() == before.tab && same(before.url, tab().url); }

    private boolean canGoBack() { return before != null && !(home() && Link.home); }

    /** The same book, wherever in it, or the same page of Logos. */
    private static boolean same(String a, String b) { return whatIs(a).equals(whatIs(b)); }

    private static String whatIs(String url) {
        List<String> path = Uri.parse(url).getPathSegments();
        return path.size() > 1 && path.get(0).equals("books") ? path.get(1) : isVacant(url) ? "nothing" : "/" + String.join("/", path);
    }

    private void bothBack() {
        int mode = before.mode;
        if (mode != Hub.mode(this)) Hub.setMode(this, mode); // first, or the lock would move the page that comes back
        Link.send("goBack");
        goBack();
        toast("Each screen is back to what it had");
    }

    /** Only the arrow's own copy goes. Whatever was opened since then stays in the bar. */
    void goBack() {
        Before b = before;
        before = null;
        if (b == null) { refreshBar(); return; }
        Tab was = tab();
        int at = tabs.indexOf(b.tab);
        if (at < 0 || !same(b.url, b.tab.url)) {
            Tab t = new Tab();
            t.url = b.url;
            t.title = b.title;
            at = at < 0 ? active : at;
            tabs.add(at, t);
        }
        Tab back = tabs.get(at);
        if (b.copy != back && tabs.contains(b.copy) && same(b.copyUrl, b.copy.url)) {
            tabs.remove(b.copy);
            dropWeb(b.copy);
        }
        active = tabs.indexOf(back);
        if (back == was) { refreshBar(); saveTabs(); return; }
        follow = Hub.locked(this);
        show(active);
        readSoon();
    }

    /** Where the other screen is; or the way back, while the two do not show what they had before. */
    void showArrow() {
        boolean another = !toldBook.equals(book());
        if (another || atHome != home()) {
            toldBook = book();
            atHome = home();
            Hub.sendState();
        }
        if (another) booksChanged(true);
        boolean back = canGoBack();
        otherButton.setImageDrawable(Look.icon(this, back ? "back" : "arrow_" + new String[]{"down", "right", "up", "left"}[(turn + (which() == Hub.TOP ? 0 : 2)) % 4],
                back ? Look.GOLD : Look.CREAM));
        otherButton.setContentDescription(back ? "Bring back what each screen had" : "Open this on the other screen");
    }

    private void sendToOther(Tab t, boolean move) {
        if (!Hub.addTab(this, t.url, t.title, false)) {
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
            chip.setBackground(Look.press(0x44FFFFFF, Look.round(sel ? Look.tabOn() : Look.tab(), dp(9))));
            TextView name = label(t.title, sel ? Look.tabOnText() : Look.tabText());
            if (sel) name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setMaxWidth(dp(130));
            name.setPadding(dp(12), 0, dp(4), 0);
            chip.addView(name, new LinearLayout.LayoutParams(-2, -1));
            ImageView x = new ImageView(this);
            x.setImageDrawable(Look.icon(this, "close", sel ? Look.tabOnText() : Look.tabText()));
            x.setContentDescription("Close " + t.title);
            x.setPadding(dp(5), 0, dp(9), 0);
            x.setOnClickListener(v -> closeTab(n));
            chip.addView(x, new LinearLayout.LayoutParams(dp(31), -1));
            chip.setOnClickListener(v -> switchTo(n));
            chip.setOnLongClickListener(v -> {
                new Choices(this, v).add("Move to other screen", () -> sendToOther(t, true))
                        .add("Also open on other screen", () -> sendToOther(t, false))
                        .add("Close", () -> closeTab(tabs.indexOf(t))).show();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(32));
            lp.setMargins(dp(4), 0, 0, 0);
            strip.addView(chip, lp);
            if (sel) on = chip;
        }
        boolean linked = Hub.linked(this), locked = Hub.locked(this);
        linkButton.setImageDrawable(Look.icon(this, linked ? "link_on" : "link_off", linked ? Look.GOLD : Look.off()));
        linkButton.setContentDescription(linked ? "Link on: a verse you go to opens on both screens" : "Link off");
        lockButton.setImageDrawable(Look.icon(this, locked ? "lock_on" : "lock_off", locked ? Look.GOLD : Look.off()));
        lockButton.setContentDescription(locked ? "Locked: both screens scroll together" : "Unlocked: each screen scrolls by itself");
        showArrow();
        final View target = on;
        if (target != null) stripScroll.post(() -> {
            int l = target.getLeft(), r = target.getRight(), sx = stripScroll.getScrollX();
            if (l < sx || r > sx + stripScroll.getWidth())
                stripScroll.smoothScrollTo(Math.max(0, r - stripScroll.getWidth() + dp(4)), 0);
        });
    }

    private void showNewTab(View anchor) {
        Choices m = new Choices(this, anchor);
        for (String[] p : PLACES) m.add(p[0], () -> newTab(Hub.HOST + p[1], p[0]));
        m.line().add("Copy of this tab", () -> newTab(tab().url, tab().title)).show();
    }

    private void showMenu(View anchor) {
        Choices m = new Choices(this, anchor);
        if (canGoBack()) m.add("Open this on the other screen", this::openOnBoth); // the arrow means something else now
        m.add("Move tab to other screen", () -> sendToOther(tab(), true));
        m.add("Swap screens", () -> Hub.swap(this));
        if (!Link.started)
            m.add("Bring Logos Duo back to the other screen", () -> { if (!Hub.open(this, Hub.other(which()))) toast("No second screen found"); });
        m.add("Another app on this screen…", () -> Apps.pick(this));
        m.line();
        m.add("Dark mode", Look.dark ? "On" : "Off", () -> Hub.setDark(this, !Look.dark));
        m.steps("Text size", () -> setPageWidth(pageWidth * 10 / 9), () -> setPageWidth(pageWidth * 9 / 10));
        boolean limited = Limited.is(tab());
        m.add(limited ? "Full view on this screen" : "Limited view on this screen", () -> useWay(limited ? "" : Check.LIMITED));
        m.add("Rotate…", () -> showRotate(anchor));
        if (Link.started) m.add("Type here from the other screen", () -> typing.ask(true));
        m.add("Reload", this::reload);
        m.line();
        m.add("Books won't open? Check this screen", () -> Check.start(this));
        m.add("Check for updates", () -> Updater.check(this, true));
        m.add("Controls and help", this::showHelp);
        m.add("Close both screens", () -> {
            Link.send("close");
            finishAndRemoveTask();
        });
        m.show();
    }

    /** Opens a menu under what was tapped. The app draws it itself, so that it is turned like the rest. */
    void showSheet(Choices m) {
        hideSheet();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(6), 0, dp(6));
        list.setMinimumWidth(dp(200));
        for (Choices.Item i : m.items) {
            if (i == null) {
                View line = new FrameLayout(this); // a plain View would make the menu as wide as the screen
                line.setBackgroundColor(Look.line());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
                lp.setMargins(dp(18), dp(5), dp(18), dp(5));
                list.addView(line, lp);
                continue;
            }
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(18), 0, dp(i.less == null ? 18 : 8), 0);
            r.setBackground(ripple());
            TextView name = label(i.name, Look.text());
            name.setTextSize(15);
            name.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
            if (i.state != null) {
                TextView state = label(i.state, Look.soft());
                state.setTextSize(15);
                state.setPadding(dp(22), 0, 0, 0);
                r.addView(state);
            }
            if (i.less != null) {
                r.addView(step("−", "Smaller text", i.less));
                r.addView(step("+", "Larger text", i.more));
            } else {
                r.setContentDescription(i.state == null ? i.name : i.name + ": " + i.state);
                r.setOnClickListener(q -> { hideSheet(); i.run.run(); });
            }
            r.setTag(i);
            rows.add(r);
            list.addView(r, new LinearLayout.LayoutParams(-1, dp(43)));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(Look.round(Look.paper(), dp(14)));
        scroll.setClipToOutline(true);
        scroll.setElevation(dp(8));
        scroll.setScrollbarFadingEnabled(false); // shows that there is more below
        scroll.addView(list);
        FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(Look.dark ? 0x77000000 : 0x55000000);
        shade.setOnClickListener(q -> hideSheet());

        Rect at = new Rect(0, 0, m.anchor.getWidth(), m.anchor.getHeight());
        if (m.anchor.isAttachedToWindow()) frame.offsetDescendantRectToMyCoords(m.anchor, at);
        int w = frame.getWidth(), top = Math.min(at.bottom, dp(44)) + dp(3);
        scroll.measure(View.MeasureSpec.makeMeasureSpec(w - dp(16), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(Math.max(dp(90), frame.getHeight() - top - dp(8)), View.MeasureSpec.AT_MOST));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(scroll.getMeasuredWidth(), -2, Gravity.TOP | Gravity.LEFT);
        lp.setMargins(Math.max(dp(8), Math.min(at.left, w - scroll.getMeasuredWidth() - dp(8))), top, 0, dp(8));
        shade.addView(scroll, lp);
        frame.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        shade.setAlpha(0);
        shade.animate().alpha(1).setDuration(110);
        sheet = shade;
        row = -1;
        holdKeys();
    }

    /** A round button in a menu that stays open. */
    private TextView step(String sign, String description, Runnable r) {
        TextView v = label(sign, Look.text());
        v.setTextSize(19);
        v.setContentDescription(description);
        v.setBackground(Look.press(0x33888888, Look.round(Look.key(), dp(17))));
        v.setOnClickListener(q -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(34));
        lp.leftMargin = dp(8);
        v.setLayoutParams(lp);
        return v;
    }

    /** The D-pad and A choose in an open menu, B closes it. */
    private boolean sheetKey(KeyEvent e) {
        if (sheet == null) return false;
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        Choices.Item at = row < 0 ? null : (Choices.Item) rows.get(row).getTag();
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: if (down) goToRow(row <= 0 ? rows.size() - 1 : row - 1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (down) goToRow((row + 1) % rows.size()); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (down && at != null && at.less != null) at.less.run(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (down && at != null && at.more != null) at.more.run(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (!down && at != null) rows.get(row).performClick();
                return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_B:
                if (!down) hideSheet();
                return true;
        }
        return false;
    }

    private void goToRow(int i) {
        if (row >= 0) rows.get(row).setForeground(null);
        row = i;
        View v = rows.get(i);
        v.setForeground(new ColorDrawable(0x33E0A93B));
        v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()));
    }

    private void hideSheet() {
        if (sheet != null) frame.removeView(sheet);
        sheet = null;
        rows.clear();
        holdKeys();
    }

    /** A press of a button only comes by the frame if something in it has the focus. */
    private void holdKeys() {
        if (sheet == null && panel == null) {
            if (frame.isFocused()) frame.clearFocus();
            frame.setFocusable(false);
        } else if (frame.findFocus() == null) {
            frame.setFocusableInTouchMode(true);
            frame.requestFocus();
        }
    }

    // --------------------------------------------------------- light and dark

    /** Dark mode was switched, here or on the other screen. */
    void recolour() {
        hideSheet();
        hidePanel();
        paint();
        refreshBar();
        for (Tab t : tabs) if (t.web != null) {
            Look.apply(t.web);
            if (isApp(t.web.getUrl())) t.web.evaluateJavascript(Look.script(), null);
        }
    }

    private void paint() {
        root.setBackgroundColor(Look.bar());
        turner.setBackgroundColor(Look.bar());
        stage.setBackgroundColor(Look.page());
        errorView.setBackgroundColor(Look.page());
        errorView.setTextColor(Look.text());
        typing.paint();
    }

    // -------------------------------------------------------------- rotation

    /** Both screens always turn together. */
    private void showRotate(View anchor) {
        boolean auto = held.on();
        new Choices(this, anchor)
                .add("Auto Rotate", auto ? "On" : "Off", () -> {
                    if (!held.possible()) { toast("This device cannot tell how it is held. Use Manual rotate."); return; }
                    setAuto(!auto);
                    toast(auto ? "Auto Rotate is off: both screens stay as they are now" : "Auto Rotate is on: both screens turn when you turn the device");
                })
                .add("Fix rotation", this::fixRotation)
                .add("Manual rotate…", this::showManual)
                .show();
    }

    private void setAuto(boolean on) {
        tell("auto", on);
        held.set(on);
    }

    /** Both screens do this, each in its own process. */
    private void tell(String what, boolean on) {
        android.os.Bundle b = Link.say(what);
        b.putBoolean("on", on);
        Link.send(b);
    }

    void auto(boolean on) {
        if (held.on() != on) held.set(on);
        Hub.sendState();
    }

    boolean auto() { return held.on(); }

    void turnBoth(int quarters, boolean again) {
        tellTurn(quarters, again);
        setTurn(quarters, again);
    }

    private void tellTurn(int quarters, boolean again) {
        android.os.Bundle b = Link.say("turn");
        b.putInt("quarters", quarters);
        b.putBoolean("again", again);
        Link.send(b);
    }

    /** The top screen's word goes, should the other one ever be turned differently. */
    void sameTurn() {
        if (Link.turn != turn && SystemClock.uptimeMillis() - turnedAt > 1500) tellTurn(turn, false);
    }

    /**
     * Turns both screens to how the device is held, from scratch. When that cannot be told, or it was still wrong, the
     * device has to be put down once to show what normal is. After that there is only Android left to doubt.
     */
    private void fixRotation() {
        long now = SystemClock.elapsedRealtime();
        int step = fixes = now - fixedAt < 180000 ? (fixes + 1) % 3 : 0;
        fixedAt = now;
        if (step == 2) {
            boolean own = !pictureOnly();
            tell("picture", own);
            setPictureOnly(own);
            toast("The screens are turned in another way now. Still wrong? Use Manual rotate.");
            return;
        }
        held.look(side -> {
            if (side == Held.NONE) {
                turnBoth(0, true);
                toast("This device cannot tell how it is held, so both screens are back to normal");
                return;
            }
            int want = held.turnFor(side);
            if (step == 1 || want < 0) { putDown(); return; }
            turnBoth(want, true);
            toast("Both screens now match how you hold the device. Still wrong? Choose Fix rotation again.");
        });
    }

    private void putDown() {
        fixes = 0; // cancelled, it asks for the same thing again
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(big("Cancel", null, "Cancel", this::hidePanel));
        row.addView(big("Done", null, "Done", () -> {
            hidePanel();
            fixes = 1;
            fixedAt = SystemClock.elapsedRealtime();
            turnBoth(0, true);
            held.forget();
            Hub.sendNormal(-1, true);
            toast("Fixed. Now pick it up the normal way.");
        }));
        showPanel("Put the device down on a table, the normal way: top screen at the top, bottom screen towards you.\n\nThen tap Done.", row);
    }

    private void showManual() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(big(null, "arrow_left", "Turn both screens left", () -> manualTurn(-1)));
        row.addView(big("Done", null, "Done", this::hidePanel));
        row.addView(big(null, "arrow_right", "Turn both screens right", () -> manualTurn(1)));
        showPanel("Turn both screens with ← and →, here or on the D-pad."
                + (held.on() ? "\nThis switches Auto Rotate off." : ""), row);
        manual = true;
        Hub.sendState();
    }

    private void manualTurn(int by) {
        long now = SystemClock.uptimeMillis();
        if (now - manualAt < 120) return; // the D-pad may arrive both as a key and as an axis
        manualAt = now;
        if (held.on()) setAuto(false);
        turnBoth((turn + by + 4) % 4, false);
    }

    /** While Manual rotate is open on either screen, the buttons work it. */
    private boolean manualKey(KeyEvent e) {
        if (!manual && !Link.manual) return false;
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (down) manualTurn(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (down) manualTurn(1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER:
                if (e.getAction() == KeyEvent.ACTION_UP) { if (manual) hidePanel(); else Link.send("manualEnd"); }
                return true;
        }
        return false;
    }

    /** A message with buttons in the middle of the screen. It is part of the picture, so it turns along. */
    private void showPanel(String text, View buttons) {
        hidePanel();
        TextView v = label(text, Look.text());
        v.setSingleLine(false);
        v.setTextSize(16);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(14));
        card.setBackground(Look.round(Look.paper(), dp(14)));
        card.setElevation(dp(8));
        card.setClickable(true);
        card.addView(v, new LinearLayout.LayoutParams(dp(300), -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(300), -2);
        lp.topMargin = dp(14);
        card.addView(buttons, lp);
        FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(Look.dark ? 0x77000000 : 0x55000000);
        shade.setClickable(true);
        shade.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        frame.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        panel = shade;
        holdKeys();
    }

    void hidePanel() {
        if (panel != null) frame.removeView(panel);
        panel = null;
        holdKeys();
        if (!manual) return;
        manual = false;
        Hub.sendState();
    }

    private View big(String text, String icon, String description, Runnable r) {
        View v;
        if (icon == null) {
            v = label(text, Look.text());
            ((TextView) v).setTextSize(16);
        } else {
            v = new ImageView(this);
            ((ImageView) v).setImageDrawable(Look.icon(this, icon, Look.text()));
            ((ImageView) v).setScaleType(ImageView.ScaleType.CENTER);
        }
        v.setContentDescription(description);
        v.setBackground(Look.press(0x33888888, Look.round(Look.key(), dp(10))));
        v.setOnClickListener(q -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(88), dp(56));
        lp.setMargins(dp(5), 0, dp(5), 0);
        v.setLayoutParams(lp);
        return v;
    }

    int turn() { return turn; }

    /** Which side the sensor should call the upper one while the device is held normally, going by Android's rules. */
    int normalSide() { return (4 - base) % 4; }

    void learnNormal(int side, boolean again) { held.learn(side, again); }

    int normal() { return held.normal(); }

    /** Again: also when it is turned like that already, and forgetting what Android refused before. */
    void setTurn(int quarters, boolean again) {
        if (quarters == turn && !again) return;
        turnedAt = SystemClock.uptimeMillis();
        turn = quarters;
        triedOther = false;
        if (again) java.util.Arrays.fill(refuses, false);
        Hub.prefs(this).edit().putInt("turn" + which(), turn).putInt("base" + which(), base).putBoolean("wide" + which(), wide).apply();
        hideSheet();
        applyTurn();
        refreshBar();
        Hub.sendState();
        Hub.arrange();
    }

    /** For a device on which Android says that it turned the display, but did not. */
    private boolean pictureOnly() { return Hub.prefs(this).getBoolean("pictureOnly", false); }

    void setPictureOnly(boolean on) {
        Hub.prefs(this).edit().putBoolean("pictureOnly", on).apply();
        java.util.Arrays.fill(refuses, false);
        triedOther = false;
        applyTurn();
    }

    /**
     * Android is asked to turn the display, so that its keyboard and messages turn too. Until it has, and wherever it
     * will not, the app turns the picture by whatever is missing.
     */
    void applyTurn() {
        ui.removeCallbacks(checkTurn);
        waited = 0;
        boolean ask = !refuses[turn];
        int to = pictureOnly() ? 0 : turn; // then Android only has to keep the display as it is
        setRequestedOrientation(ask ? orientation(base + to + ((to % 2 == 1 ? flipped : reversed) ? 2 : 0))
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        fitPicture();
        fitSoon();
        if (ask && !pictureOnly()) ui.postDelayed(checkTurn, 900);
        asked = ask && !pictureOnly() && turn != 0;
    }

    /** Half a turn leaves the window's shape as it was, and Android's word of it can come before the turn itself. */
    private final Runnable fitAgain = new Runnable() {
        @Override public void run() {
            fitPicture();
            if (++fits < 10) ui.postDelayed(this, 300);
        }
    };

    private void fitSoon() {
        fits = 0;
        ui.removeCallbacks(fitAgain);
        ui.post(fitAgain);
    }

    private void fitPicture() {
        int q = pictureOnly() ? turn : (turn - got() + 4) % 4;
        if (q != turner.quarters()) hideSheet();
        turner.turn(q);
    }

    /** How far Android has turned the display. A quarter counts once the window has changed its shape as well. */
    private int got() {
        int q = (getWindowManager().getDefaultDisplay().getRotation() - base + 4) % 4, w = turner.getWidth(), h = turner.getHeight();
        return q % 2 == 1 && w > 0 && (w >= h) == wide ? 0 : q;
    }

    private final DisplayManager.DisplayListener displays = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) { }
        @Override public void onDisplayChanged(int id) { if (id == displayId()) { fitPicture(); fitSoon(); } }
    };

    private final Runnable checkTurn = () -> {
        int got = got();
        if (got == turn) return;
        if (!triedOther && turn % 2 == 1 && got == (turn + 2) % 4) {
            triedOther = true;
            flipped = !flipped;
            Hub.prefs(this).edit().putBoolean("flipped" + which(), flipped).apply();
            applyTurn();
        } else if (!triedOther && turn == 0 && got == 2 && waited > 2) { // "landscape" is the other way up here
            triedOther = true;
            reversed = !reversed;
            Hub.prefs(this).edit().putBoolean("reversed" + which(), reversed).apply();
            applyTurn();
        } else if (++waited < 4) {
            ui.postDelayed(this.checkTurn, 500);
        } else {
            refused();
        }
    };

    private void refused() {
        refuses[turn] = true;
        applyTurn();
    }

    /** Some devices leave the display as it is and put the app in a narrow frame on it instead. */
    private final Runnable checkFrame = () -> {
        int q = (getWindowManager().getDefaultDisplay().getRotation() - base + 4) % 4;
        if (asked && q == 0 && turn % 2 == 1 && (turner.getWidth() >= turner.getHeight()) != wide) refused();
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
        new AlertDialog.Builder(this, Look.dialog()).setTitle("Logos Duo " + Updater.installedName(this))
                .setMessage(android.text.Html.fromHtml(HELP.replaceAll("\\{(\\w+)\\}", "<img src='$1'>"), 0, name -> {
                    Drawable d = Look.icon(this, name, name.endsWith("_on") || name.equals("back") ? Look.GOLD : Look.text());
                    d.setBounds(0, 0, dp(18), dp(18));
                    return d;
                }, null))
                .setPositiveButton("OK", null).show();
    }

    /** {name} is the picture of a button. */
    private static final String HELP = "<b>1. Sign in once</b><br>Use your Logos email and password on either screen. The other screen follows. Google does not allow its sign-in button inside apps like this one.<br><br>"
            + "<b>2. Open a book</b><br>{plus} opens a new tab on that screen: Library, Bible, Search and more. In the Library, tap anywhere on a book.<br><br>"
            + "<b>3. Tabs</b><br>Every tab stays in the dark bar at the top of its screen. Tap a tab to go back to it, {close} closes it. Swipe the bar sideways to see more tabs. Hold a tab to move it to the other screen.<br><br>"
            + "<b>4. The arrow: this page on the other screen too</b><br>{arrow_down} opens this page on the other screen, in a new tab. Nothing is removed there: the page you had is still in that screen's dark bar.<br>The arrow is now {back} on both screens. Tap it to bring back what each screen had, even after you opened other books in the meantime. Those stay in the dark bar, and the chain and the lock go back to how they were too.<br>To send another page while {back} shows: {more}, then Open this on the other screen.<br><br>"
            + "<b>5. The chain and the lock</b><br>Two switches, each with a job of its own. Gold is on.<br><b>The lock is for scrolling.</b> {lock_off} Unlocked: each screen scrolls by itself. {lock_on} Locked: both scroll together, whichever one you move.<br><b>The chain is for verses.</b> {link_on} Whole: a verse you go to on one screen, typed or tapped, opens on the other one too. {link_off} Broken: each screen keeps its own place.<br>What you see while locked: the same book on both reads like one long page, and the bottom screen goes on where the top one ends. Two different Bibles do that too, or stay on the same verse if the chain is whole.<br>For one book across both screens, tap the arrow first and then the lock. A line that is cut off at the end of one screen shows again on the other. Books without Bible verses in common stay separate.<br><br>"
            + "<b>6. Turn the screens</b><br>Turn the device, and both screens turn with it. {rotate} has three choices:<br>Auto Rotate: On or Off.<br>Fix rotation, if the picture is the wrong way: it matches both screens to how you hold the device. If that does not help, choose it again and put the device down on a table when it asks.<br>Manual rotate: turn both screens with ← and →, on the screen or on the D-pad.<br>While locked, the left screen comes first when sideways, otherwise the upper one.<br><br>"
            + "<b>7. More, in {more}</b><br>Dark mode, for both screens at once.<br>Text size, for each screen by itself.<br>Swap screens, and Another app on this screen.<br>Limited view shows books as plain text on that screen, Full view changes it back. If a book does not appear, the app offers that switch.<br><br>"
            + "<b>8. Typing</b><br>If no keyboard comes up for a text box, the other screen shows a line to type in. {more}, Type here from the other screen, opens it too.<br><br>"
            + "<b>9. Buttons</b><br>Left stick scrolls the top (or left) screen, right stick the other one. L1 and R1 change tabs on the top screen, L2 and R2 on the bottom one. In a menu of the app: D-pad to choose, A to open, B to close.<br><br>"
            + "<b>10. Updates and privacy</b><br>The app offers new versions when it opens, or in {more}, Check for updates. It collects nothing and does not track you.<br>It is an unofficial app. The regular Logos app keeps its own sign-in, because Android does not let apps share one.";

    // ------------------------------------------------------------------ page

    @SuppressWarnings({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private WebView makeWeb(Tab t) {
        WebView w = new WebView(this);
        Look.apply(w);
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
        if (Limited.is(t)) Own.early(w, Limited.SCRIPT);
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
        Limited.load(t, () -> t.web.loadUrl(t.url));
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

    /** What Back does while the check or its result covers the page. */
    Runnable leave;

    /** For looking into a problem with a cable: adb shell dumpsys activity app.logosduo */
    @Override public void dump(String prefix, java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        super.dump(prefix, fd, out, args);
        out.println(prefix + "Logos Duo " + Hub.name(which()) + ": " + facts());
    }

    String facts() {
        int live = 0;
        for (Tab t : tabs) if (t.web != null) live++;
        return "tabs " + tabs.size() + " (" + live + " loaded), page width " + cssWidth() + ", turned " + turn + " (Android " + got() + " from " + base
                + ", picture " + turner.quarters() + (flipped ? ", other way round" : "") + (pictureOnly() ? ", picture only" : "") + (held.on() ? ", auto" : "") + (reversed ? ", reversed" : "") + ")"
                + (Look.dark ? ", dark" : "") + ", own process" + (Link.up() ? ", in touch with the other screen" : ", no answer from the other screen");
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

    private String lockedHow() {
        return sameVerse() ? "Locked: both screens scroll together, on the same verse"
                : "Locked: the " + (turn % 2 == 0 ? "lower" : "right") + " screen continues where the other one ends";
    }

    /** The book that is open on this screen, or "". */
    String book() {
        if (tabs.isEmpty()) return "";
        String s = whatIs(tab().url);
        return s.startsWith("/") || s.equals("nothing") ? "" : s;
    }

    /** Linked and locked, two different books keep to the same verse. The same one would show the same text twice, so it stays one long page. */
    private boolean sameVerse() {
        if (!Hub.linked(this) || !Hub.locked(this)) return Hub.linked(this);
        return book().isEmpty() || Link.book.isEmpty() ? byVerse : !book().equals(Link.book);
    }

    /** Another book is open, here or on the other screen. What the last place meant may be over with that. */
    void booksChanged(boolean here) {
        if (!Hub.linked(this) || !Hub.locked(this) || sameVerse() == byVerse) return;
        Hub.place = null;
        pair();
        if (here && (follow || Hub.leader != which())) Hub.askForPlace();
    }

    /**
     * The screens were just linked or locked here: brings the other one to its place right away. As one long page that is
     * where this one's text ends (or begins). A
     * book at its title page has no verse, so that one goes to the last place instead. The box that shows the verse is
     * also empty for a moment on the way to one.
     */
    void lineUp(int looks) {
        WebView w = tab().web;
        if (w == null) return;
        stopFollowing();
        int mine = chase;
        w.evaluateJavascript(CURRENT_VERSE, v -> {
            if (mine != chase || !Hub.together(this) || v == null || v.equals("null")) return; // or no book here
            if (v.equals("\"\"") && looks > 1) {
                ui.postDelayed(() -> { if (mine == chase && tab().web == w) lineUp(looks - 1); }, 500);
                return;
            }
            if (v.equals("\"\"") && Hub.verse != null) { goToPlace(Hub.placeOf(Hub.verse)); return; }
            // Where Logos shows no book of its own kind, the page answers "no" and the verse in the box is all that counts.
            w.evaluateJavascript("window.__duoPages?__duoPages.tell():'no'", told -> {
                if (mine != chase || "\"ok\"".equals(told)) return; // the page will say where it is
                if ("\"wait\"".equals(told) && looks > 1)
                    ui.postDelayed(() -> { if (mine == chase && tab().web == w) lineUp(looks - 1); }, 700);
                else if (!v.equals("\"\"")) try { Hub.placeChanged(this, Hub.placeOf(new JSONArray("[" + v + "]").getString(0)), true); }
                catch (JSONException x) { throw new IllegalStateException(x); }
            });
        });
    }

    /** What the page of a book reports, see pages.js. */
    private void heard(Tab t, String message) {
        if (t != tab()) return;
        if (message.startsWith("~")) { // for every picture while the book moves
            if (Hub.leader == which() && Hub.locked(this) && !following) Hub.glide(message.substring(1));
            return;
        }
        try {
            JSONObject o = new JSONObject(message);
            if (o.has("ready")) t.exact = true;
            if (!Hub.together(this)) return;
            boolean leads = Hub.leader == which();
            if (o.has("ready")) {
                if (following) return; // it is being brought to its place already
                boolean sent = o.optBoolean("sent");
                if (sent && !Hub.locked(this) && !follow && !t.moved) return; // only opened again where it was, as after a restart
                if (leads && !follow && (sent || Hub.place == null)) lineUp(4);
                else if (Hub.place != null) { follow = false; goToPlace(Hub.place); }
            } else if (o.has("resized")) {
                if (keyboard || !Hub.locked(this)) return; // until it is gone
                if (leads) { if (!sameVerse()) lineUp(1); }
                else if (Hub.place != null) goToPlace(Hub.place);
            } else if (!following) Hub.placeChanged(this, o.toString(), Hub.locked(this) || o.optBoolean("went"));
        } catch (JSONException x) { /* not from pages.js after all */ }
    }

    /** The other screen is being scrolled. When this one is behind, only the latest position counts. */
    void glide(String to) {
        gliding = to;
        tab().moved = true;
        long now = SystemClock.uptimeMillis();
        WebView w = tab().web;
        if (w == null || now < glideBusy) return;
        glideBusy = now + 500; // or until it answers
        gliding = null;
        w.evaluateJavascript("window.__duoPages&&__duoPages.glide(" + to + ")", x -> {
            glideBusy = 0;
            if (gliding != null) glide(gliding);
        });
    }

    /** Tells the page whether it is the first or the second one of two, shows the same verse as the other, or is by itself. */
    void pair() {
        byVerse = sameVerse();
        WebView w = tab().web;
        if (w != null) w.evaluateJavascript("window.__duoPages&&(" + side() + ")", null);
    }

    private String side() {
        return "__duoPages.loose=" + !Hub.locked(this) + ",__duoPages.side='" + (!Hub.together(this) ? "" : byVerse ? "same"
                : Hub.crossed == (which() == Hub.BOTTOM) ? "first" : "second") + "'";
    }

    /** Puts this screen's book where the other one's text ends or begins. */
    void goToPlace(String place) {
        stopFollowing();
        tab().moved = true;
        try {
            JSONObject o = new JSONObject(place);
            boolean exact = o.optBoolean("exact");
            following = exact;
            toPlace(o.toString(), exact ? o.optString("label") : null, 40, 0);
        } catch (JSONException x) { throw new IllegalStateException(x); }
    }

    /**
     * Waits for a book that is still opening. A verse that is not loaded there yet goes through Logos' own box, once,
     * and then the place is tried again. With no verse this is only a step on the way: one try.
     */
    private void toPlace(String place, String verse, int patience, int sent) {
        WebView w = tab().web;
        if (w == null) { following = false; return; }
        int mine = chase;
        w.evaluateJavascript("window.__duoPages?__duoPages.go(" + place + "):document.readyState=='complete'?'no':'wait'", is -> {
            if (mine != chase || verse == null) return;
            boolean ask = "\"verse\"".equals(is), wait = "\"wait\"".equals(is) || "null".equals(is);
            if ((!ask && !wait) || patience == 0 || sent > 5) { following = false; return; }
            if (ask && sent == 0) bringToVerse(verse, 6, 40);
            ui.postDelayed(() -> {
                if (mine == chase && tab().web == w) toPlace(place, verse, patience - 1, ask ? sent + 1 : sent);
            }, ask ? 900 : 500);
        });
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
            if (was.equals(JSONObject.quote(ref)) || tries <= 1) return;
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
                    if (follow || r.startsWith("blank|")) {
                        follow = false;
                        stopFollowing();
                        if (!Hub.together(PaneActivity.this)) return;
                        if (Hub.place != null) goToPlace(Hub.place);
                        else if (Hub.verse != null) goToPlace(Hub.placeOf(Hub.verse));
                    } else if ((r.startsWith("moved|") || r.startsWith("went|")) && !following) { // else it arrived; that is not the user moving
                        String to = r.substring(r.indexOf('|') + 1);
                        Hub.verseChanged(PaneActivity.this, to);
                        if (Hub.together(PaneActivity.this) && !tab().exact)
                            Hub.placeChanged(PaneActivity.this, Hub.placeOf(to), Hub.locked(PaneActivity.this) || r.startsWith("went|"));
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
            if ("http".equals(scheme) || "https".equals(scheme)) return false;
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
            t.exact = false;
            logosCheck(v, url);
            if (url.startsWith("https://auth.faithlife.com/")) t.auth = true;
            if (url.startsWith("https://accounts.google.com/"))
                toast("Google blocks its sign-in here. Go back and use your email and password.");
        }

        /** Harmless to repeat on the same page. */
        private void prepare(WebView v, String url) {
            if (isApp(url)) v.evaluateJavascript((Limited.is(t) ? Limited.SCRIPT : "") + (t.log == null ? "" : Check.WATCH) + (t.way.equals(Check.PLAIN) ? "" : WHOLE_BOOKS)
                    + (t.way.equals(Check.FRESH) ? FRESH_PAGE : "") + BOOK_ROWS + TOUCHED + Look.script() + pages() + side(), null);
        }

        @Override public void onPageCommitVisible(WebView v, String url) {
            applyWidth(v);
            prepare(v, url);
        }

        @Override public void onPageFinished(WebView v, String url) {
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
            // A line that begins with the end of the verse before goes by that one's name. Taking it over would move the
            // book back by a verse each time its tab is opened again.
            if (isApp(url) && (t.moved || !same(t.url, url))) t.url = url;
            showArrow();
            Boolean on = t == tab() ? Limited.chosen() : null;
            if (on != null && on != Limited.is(t)) ui.post(() -> { if (t == tab()) useWay(on ? Check.LIMITED : ""); });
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
            t.failed = "Logos could not be reached.\n" + e.getDescription()
                    + "\n\nThis app needs an internet connection. For downloaded books, use ⋮ then \"Another app on this screen\" and pick Logos."
                    + "\n\nTap to try again.";
            if (t == tab()) show(active);
        }

        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            if (t.log != null) Check.note(t, d.didCrash() ? "the page viewer crashed" : "Android stopped the page viewer to free memory");
            dropWeb(t);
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
            if (m.message().startsWith("duo-pages ")) { heard(t, m.message().substring(10)); return true; }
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
                    if (!isApp(url) || !Hub.addTab(PaneActivity.this, url, "Logos", false))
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

    /**
     * The bar is thin and a thumb is not: a touch that comes down a little below a button is meant for it, and one that
     * slides off a little still is. Without this the page under the bar gets the touch, and the button seems dead.
     */
    private MotionEvent aim(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            aimed = null;
            for (int i = 1; i < bar.getChildCount() && y < bar.getHeight() + dp(14); i++) { // the first one holds the tabs
                View v = bar.getChildAt(i);
                if (v.getVisibility() == View.VISIBLE && x >= v.getLeft() && x < v.getRight()) aimed = v;
            }
        }
        if (aimed == null || y > bar.getHeight() + dp(36) || x < aimed.getLeft() - dp(24) || x > aimed.getRight() + dp(24)) return e;
        MotionEvent to = MotionEvent.obtain(e);
        to.setLocation(Math.max(aimed.getLeft() + 1, Math.min(aimed.getRight() - 2, x)), Math.max(1, Math.min(bar.getHeight() - 2, y)));
        return to;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { Hub.lead(); stopFollowing(); tab().moved = true; }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) typing.touched();
        return super.dispatchTouchEvent(e);
    }

    /** Buttons reach whichever screen has focus, so each one names the screen it works on. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (manualKey(e) || sheetKey(e)) return true;
        int code = e.getKeyCode(), pane, step;
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_L1: pane = Hub.TOP; step = -1; break;
            case KeyEvent.KEYCODE_BUTTON_R1: pane = Hub.TOP; step = 1; break;
            case KeyEvent.KEYCODE_BUTTON_L2: pane = Hub.BOTTOM; step = -1; break;
            case KeyEvent.KEYCODE_BUTTON_R2: pane = Hub.BOTTOM; step = 1; break;
            default:
                Typing.key(e);
                tab().moved = true;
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
        if (Hub.crossed) pane = Hub.other(pane);
        if (pane == which()) { stepTab(step); return; }
        android.os.Bundle b = Link.say("step");
        b.putInt("by", step);
        Link.send(b);
    }

    void stepTab(int step) { switchTo((active + step + tabs.size()) % tabs.size()); }

    private void wheel(int pane, float amount) {
        if (amount == 0) return;
        if (Hub.crossed) pane = Hub.other(pane);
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
            int side = Math.round(e.getAxisValue(MotionEvent.AXIS_HAT_X));
            if (manual || Link.manual) {
                if (side != 0 && side != hat) manualTurn(side);
                hat = side;
                return true;
            }
            hat = side;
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
        tab().moved = true;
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

    private static Drawable ripple() { return Look.press(0x55999999, null); }

    private ImageView button(String icon, String description, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageDrawable(Look.icon(this, icon, Look.CREAM));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setBackground(ripple());
        v.setContentDescription(description);
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    /**
     * A short message at the bottom of this screen, in place of the one before. Android's own ones are cut off after two
     * lines and do not turn with the picture, so they are only for when another app has this screen.
     */
    void toast(String s) {
        if (toast != null) toast.cancel();
        if (!started || lent) {
            toast = Toast.makeText(this, s, Toast.LENGTH_LONG);
            toast.show();
            return;
        }
        hideNote();
        TextView v = label(s, Look.CREAM);
        v.setSingleLine(false);
        v.setTextSize(14);
        v.setMaxWidth(Math.min(dp(440), frame.getWidth() - dp(32)));
        v.setPadding(dp(18), dp(10), dp(18), dp(10));
        v.setBackground(Look.round(Look.dark ? 0xFF46546E : Look.NAVY, dp(20)));
        v.setElevation(dp(10));
        v.setOnClickListener(q -> hideNote());
        v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(58); // above Logos' own bar
        frame.addView(v, lp);
        v.setAlpha(0);
        v.animate().alpha(1).setDuration(140);
        note = v;
        ui.postDelayed(fadeNote, Math.min(7000, 2200 + 45 * s.length()));
    }

    private final Runnable fadeNote = () -> { if (note != null) note.animate().alpha(0).setDuration(250).withEndAction(this::hideNote); };

    private void hideNote() {
        ui.removeCallbacks(fadeNote);
        if (note == null) return;
        TextView v = note;
        note = null;
        v.animate().cancel();
        frame.removeView(v);
    }

    private static Toast toast;

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
