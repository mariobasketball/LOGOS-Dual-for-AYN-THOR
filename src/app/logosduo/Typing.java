package app.logosduo;

import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Typing on one screen with the keyboard of the other. A device can be set to show its keyboard on one screen
 * only, and it may then not come up for a text box on the other one. When that happens, the other screen shows
 * a line of its own to type in, and what is typed there goes straight into the text box. It is not kept.
 */
final class Typing {
    /** The text box in use, or null. "one": a single line, which is replaced as a whole; otherwise text goes in at the cursor. */
    private static final String BOX =
            "(function(){var e=document.activeElement;while(e&&e.tagName==='IFRAME'){try{e=e.contentDocument.activeElement}catch(x){return null}}"
            + "if(!e)return null;var one=e.tagName==='INPUT';if(!one&&e.tagName!=='TEXTAREA'&&!e.isContentEditable)return null;"
            + "if(e.readOnly||e.disabled||(one&&/^(button|checkbox|radio|submit|reset|file|range|color|image)$/.test(e.type)))return null;"
            + "window.__duoBox=e;return {one:one,type:!one?'':e.type!=='password'&&/mail|user/i.test([e.type,e.name,e.autocomplete,e.placeholder])?'email':e.type,text:one&&e.type!=='password'?e.value:'',"
            + "all:one&&!!e.value&&e.selectionStart===0&&e.selectionEnd===e.value.length,"
            + "hint:e.placeholder||e.getAttribute('aria-label')||''}})()";
    private static final String WRITE =
            "(function(whole,del,text){var e=window.__duoBox;if(!e||!e.isConnected)return 'gone';var d=e.ownerDocument;if(d.activeElement!==e)e.focus();"
            + "if(whole){e.select();del=text?0:1}while(del-->0)d.execCommand('delete');if(text)d.execCommand('insertText',false,text)})";

    /** The user types on a real keyboard, so none on the screen is not a fault. */
    private static boolean keys;
    /** The first keyboard after the start takes about a second to come up, later ones less than half of that. */
    private static boolean warm;

    private final PaneActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinearLayout bar;
    private final TextView whose;
    private final EditText line;
    private boolean one, filling; // about the line this screen shows for the other one
    private boolean helped, whole; // about this screen's own text box: the other screen types for it
    private boolean used;
    private String sent = "";
    private int looks;

    Typing(PaneActivity a, LinearLayout bar, TextView whose, View enter, View close) {
        this.a = a;
        this.bar = bar;
        this.whose = whose;
        line = new EditText(a);
        line.setTextSize(16);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setSaveEnabled(false);
        line.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        line.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int b, int c, int n) {}
            @Override public void onTextChanged(CharSequence s, int b, int c, int n) {}
            @Override public void afterTextChanged(Editable s) {
                if (filling) return;
                Bundle b = Link.say("typed");
                b.putString("text", s.toString());
                Link.send(b);
            }
        });
        line.setOnEditorActionListener((v, action, e) -> {
            if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) enter();
            return true;
        });
        enter.setOnClickListener(v -> enter());
        close.setOnClickListener(v -> { hide(); Link.send("typeEnd"); });
        int pad = Math.round(10 * a.getResources().getDisplayMetrics().density);
        line.setPadding(pad, 0, pad, 0);
        bar.addView(line, 1, new LinearLayout.LayoutParams(0, -1, 1));
        bar.setVisibility(View.GONE);
    }

    void paint() {
        line.setTextColor(Look.text());
        line.setHintTextColor(Look.soft());
        line.setBackground(Look.round(Look.dark ? Look.key() : Look.CREAM, Look.dp(a, 10)));
    }

    // ------------------------------------------- the screen with the text box

    /** The user touched this screen. If that was a text box, a keyboard should come up soon. */
    void touched() {
        ui.removeCallbacks(look);
        looks = 0;
        ui.postDelayed(look, warm ? 750 : 1500);
        warm = true;
    }

    /** It did not come up here the last time, so do not ask twice. */
    private boolean late() { return Hub.prefs(a).getBoolean("late" + a.which(), false); }

    /** The user closed the line without typing on it: something the app cannot see, such as a floating keyboard, is there. */
    private boolean unwanted() { return Hub.prefs(a).getBoolean("noLine" + a.which(), false); }

    private final Runnable look = new Runnable() {
        @Override public void run() {
            WebView w = a.page();
            if (showing() && w != null && w.hasFocus() && w.onCheckIsTextEditor()) { // on to a text box of this screen
                hide();
                Link.send("typeLeft");
            }
            if (w == null || a.checking || keys || unwanted() || !a.started || !Link.started || Build.VERSION.SDK_INT < 30) return;
            if (!w.onCheckIsTextEditor()) { end(); return; }
            InputMethodManager im = a.getSystemService(InputMethodManager.class);
            // One on the other screen may still be there from a text box over there.
            if (!helped && (a.keyboard || Link.keyboard && im.isActive(w))) {
                if (late()) Hub.prefs(a).edit().remove("late" + a.which()).apply();
                return;
            }
            if (!helped && !late() && looks++ == 0) { // asking once more may be enough
                im.showSoftInput(w, 0);
                ui.postDelayed(this, 700);
                return;
            }
            Hub.prefs(a).edit().putBoolean("late" + a.which(), true).apply();
            ask(false);
        }
    };

    /** Has the other screen type for the text box in use. */
    void ask(boolean byUser) {
        WebView w = a.page();
        if (w == null) return;
        w.evaluateJavascript(BOX, v -> {
            try {
                if (byUser) Hub.prefs(a).edit().remove("noLine" + a.which()).apply();
                if (v == null || v.equals("null")) {
                    if (byUser) a.toast("Tap a text box on this screen first");
                    return;
                }
                JSONObject o = new JSONObject(v);
                whole = o.getBoolean("one");
                sent = o.getString("text");
                helped = true;
                used = byUser;
                Bundle b = Link.say("type");
                b.putBoolean("one", whole);
                b.putString("kind", o.getString("type"));
                b.putString("text", sent);
                b.putString("hint", o.getString("hint"));
                b.putBoolean("all", o.getBoolean("all"));
                Link.send(b);
                Hub.open(a, Hub.other(a.which())); // a keyboard only comes up on the screen that is in use
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** The text box is not in use any more. */
    void end() {
        if (!helped) return;
        helped = false;
        sent = "";
        Link.send("typeStop");
    }

    /** "closed": by the user. */
    void ended(boolean closed) {
        if (closed && helped && !used) Hub.prefs(a).edit().putBoolean("noLine" + a.which(), true).apply();
        helped = false;
        sent = "";
    }

    void write(String text) {
        WebView w = a.page();
        if (w == null || !helped) return;
        used = true;
        Hub.lead();
        int same = 0, max = Math.min(sent.length(), text.length());
        while (same < max && sent.charAt(same) == text.charAt(same)) same++;
        if (same > 0 && Character.isHighSurrogate(text.charAt(same - 1))) same--; // half an emoji
        int del = sent.codePointCount(same, sent.length());
        w.evaluateJavascript(WRITE + "(" + whole + "," + del + "," + JSONObject.quote(whole ? text : text.substring(same)) + ")",
                v -> { if ("\"gone\"".equals(v)) end(); });
        sent = text;
    }

    void pressEnter() {
        WebView w = a.page();
        if (w == null || !helped) return;
        Hub.lead();
        w.evaluateJavascript("1", v -> { // after everything typed before it
            w.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            w.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        });
        sent = "";
        if (whole) helped = false;
    }

    // ---------------------------------------------- the screen that is typed on

    void show(Bundle b) {
        one = b.getBoolean("one");
        String kind = b.getString("kind"), hint = b.getString("hint");
        boolean secret = kind.equals("password");
        whose.setText(a.which() == Hub.TOP ? "↓ Bottom" : "↑ Top");
        filling = true;
        line.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : kind.equals("email") ? InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                : one ? 0 : InputType.TYPE_TEXT_FLAG_AUTO_CORRECT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)); // no corrections in a search
        line.setImeOptions((one ? EditorInfo.IME_ACTION_GO : EditorInfo.IME_ACTION_NONE) | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN | (secret ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : 0));
        line.setHint(hint.isEmpty() ? "Type for the " + Hub.name(Hub.other(a.which())) + " screen" : hint);
        line.setText(b.getString("text"));
        if (b.getBoolean("all")) line.selectAll(); else line.setSelection(line.length()); // as in the text box itself
        filling = false;
        bar.setVisibility(View.VISIBLE);
        focus();
    }

    /** Whether this screen shows the line, so that keys pressed are meant for the other one. */
    boolean showing() { return bar.getVisibility() == View.VISIBLE; }

    void focus() {
        if (!showing()) return;
        line.requestFocus();
        if (a.hasWindowFocus()) line.post(() -> a.getSystemService(InputMethodManager.class).showSoftInput(line, 0));
    }

    private void enter() {
        Link.send("enter");
        if (one) { hide(); return; }
        filling = true; // the next line starts empty
        line.setText("");
        filling = false;
    }

    void hide() {
        if (!showing()) return;
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(line.getWindowToken(), 0);
        filling = true;
        line.setText("");
        filling = false;
        line.clearFocus();
        bar.setVisibility(View.GONE);
    }

    static void key(KeyEvent e) {
        InputDevice d = e.getDevice();
        if (d != null && !d.isVirtual() && e.getUnicodeChar() > ' ') keys = true;
    }
}
