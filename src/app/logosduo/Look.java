package app.logosduo;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.TextView;

/** Light or dark, the same on both screens: the colours of the app's own parts, and what is done to a page. */
final class Look {
    static final int GOLD = 0xFFE0A93B, CREAM = 0xFFF4F1EA, NAVY = 0xFF1B2433;
    static boolean dark;

    private Look() {}

    static void read(Context c) { dark = Hub.prefs(c).getBoolean("dark", false); }

    // The bar is dark either way; in dark mode it is only a little darker.
    static int bar() { return dark ? 0xFF161B24 : NAVY; }
    static int tab() { return dark ? 0xFF222A37 : 0xFF2A3548; }
    static int tabText() { return dark ? 0xFFA6B0C1 : 0xFFD5DBE6; }
    static int tabOn() { return dark ? 0xFF46546E : CREAM; }
    static int tabOnText() { return dark ? CREAM : NAVY; }
    static int off() { return dark ? 0xFF7F8A9D : 0xFF8D98AB; } // a switch that is off

    // Menus and messages
    static int paper() { return dark ? 0xFF222935 : Color.WHITE; }
    static int text() { return dark ? 0xFFE9E6DF : NAVY; }
    static int soft() { return dark ? 0xFFA6B0C1 : 0xFF5B6678; }
    static int line() { return dark ? 0xFF384252 : 0xFFE6E2D9; }
    static int key() { return dark ? 0xFF3A4557 : 0xFFE9E4D8; }
    static int good() { return dark ? 0xFF7FCB95 : 0xFF1E6B34; }
    static int bad() { return dark ? 0xFFF09A9A : 0xFF9C1C1C; }

    /** Behind a page, for the moment before it is there. The dark one is what Android makes of white. */
    static int page() { return dark ? 0xFF121212 : Color.WHITE; }

    static int dialog() {
        return dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }

    static Drawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    /** Lights up when pressed. */
    static Drawable press(int light, Drawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(light), shape, shape == null ? new ColorDrawable(Color.WHITE) : null);
    }

    static Drawable icon(Context c, String name, int color) {
        Drawable d = c.getDrawable(c.getResources().getIdentifier(name, "drawable", c.getPackageName())).mutate();
        d.setTint(color);
        return d;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** A button with words on it. */
    static TextView pill(Context c, String text, int back, int front, Runnable r) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextSize(14);
        v.setTextColor(front);
        v.setSingleLine();
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        v.setMinHeight(dp(c, 36));
        v.setBackground(press(0x55FFFFFF, round(back, dp(c, 18))));
        v.setOnClickListener(q -> r.run());
        return v;
    }

    // ----------------------------------------------------------------- pages

    /** Android turns the colours of a page dark and leaves pictures, and what is dark already, as they are. Older versions cannot. */
    private static final boolean ANDROID_CAN = Build.VERSION.SDK_INT >= 33;
    private static final String TURNED = "{filter:invert(.93) hue-rotate(180deg)}"; // white becomes what page() is, red stays red

    static void apply(WebView w) {
        if (ANDROID_CAN) w.getSettings().setAlgorithmicDarkeningAllowed(dark);
        w.setBackgroundColor(page());
    }

    /** The text of a book is one picture to Android, so the page has to turn that dark itself. */
    static String script() {
        // A shadow does not show on a dark page, so Logos' own menus get an edge instead.
        String css = !dark ? "" : ANDROID_CAN ? "canvas.sinaix-display" + TURNED + "[class*=context-menu_],[class*=dropdownContent_],[role=dialog]{outline:1px solid rgba(128,140,160,.6)}"
                : "html" + TURNED + "img,video,[style*=background-image]{filter:invert(1) hue-rotate(180deg)}";
        return "(function(c){var d=document,s=window.__duoDark;if(!s){if(!c||!d.adoptedStyleSheets)return;s=window.__duoDark=new CSSStyleSheet();"
                + "d.adoptedStyleSheets=Array.from(d.adoptedStyleSheets).concat(s)}s.replaceSync(c)})('" + css + "');";
    }
}
