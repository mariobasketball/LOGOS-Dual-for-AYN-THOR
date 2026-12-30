package app.logosduo;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/**
 * What the two screens do together: which window is where, saved tabs, and verse linking. Each screen is a
 * process of its own with its own copy of this class; Link carries what one tells the other.
 */
final class Hub {
    static final int TOP = 0, BOTTOM = 1;
    static final String HOST = "https://app.logos.com";

    /** This process's screen, while it is open. */
    static PaneActivity pane;
    /** The screen the user touched last. Only that one leads when the screens are linked. */
    static int leader = TOP;
    private static long led; // when that was, for two thumbs at the same moment
    /** Where the user last read, such as "John 3:16". */
    static String verse;
    /** While locked: where the first screen's text ends and the second one's begins, as pages.js reports it. While linked: the verse. */
    static String place;
    /** The top screen's pages are on the bottom one, because that is the left or upper one as the device is held. */
    static boolean crossed;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    private Hub() {}

    static int other(int which) { return 1 - which; }

    static String name(int which) { return which == TOP ? "top" : "bottom"; }

    // -------------------------------------------------------------- settings

    /** Each process has a file of its own, because Android does not let two of them write one safely. */
    static SharedPreferences prefs(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(Duo.bottom ? "duo_bottom" : "duo", Context.MODE_PRIVATE);
        if (Duo.bottom && !p.getBoolean("own", false)) moveIn(p);
        return p;
    }

    /** Before Beta 1.5 both screens kept their settings in one file. The bottom one takes its own along, once. */
    private static void moveIn(SharedPreferences p) {
        Bundle b = Link.knock("settings", null);
        String s = b == null ? null : b.getString("settings");
        if (s == null) return; // next time
        SharedPreferences.Editor e = p.edit().putBoolean("own", true);
        try {
            JSONObject o = new JSONObject(s);
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                Object v = o.get(k);
                if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
                else if (v instanceof Integer) e.putInt(k, (Integer) v);
                else if (v instanceof String) e.putString(k, (String) v);
            }
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        e.commit();
    }

    /** The settings about one screen, and those about both. */
    static String settingsFor(Context c, int which) {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
                String k = e.getKey();
                if (k.matches("(pane|width|turn|base|way)" + which + "|fixed" + which + "\\d|linked|locked|fullFirst")) o.put(k, e.getValue());
            }
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        return o.toString();
    }

    /**
     * Two switches, each with a job of its own. Linked: a verse that the user goes to on one screen opens on both. Locked:
     * both screens scroll together; as one long page, or linked with two different books by verse. Unlocked, each always
     * scrolls by itself.
     */
    static final int LINKED = 1, LOCKED = 2;

    static int mode(Context c) {
        return (prefs(c).getBoolean("linked", false) ? LINKED : 0) + (prefs(c).getBoolean("locked", false) ? LOCKED : 0);
    }

    static boolean linked(Context c) { return (mode(c) & LINKED) != 0; }

    static boolean locked(Context c) { return (mode(c) & LOCKED) != 0; }

    static boolean together(Context c) { return mode(c) != 0; }

    static void setMode(Context c, int mode) {
        keepMode(c, mode);
        sendMode(mode);
    }

    private static void keepMode(Context c, int mode) {
        if (mode != mode(c)) place = null; // it means something else now
        prefs(c).edit().putBoolean("linked", (mode & LINKED) != 0).putBoolean("locked", (mode & LOCKED) != 0).apply();
        if (pane != null) { pane.refreshBar(); pane.pair(); }
        arrange();
    }

    /** Dark mode is one switch for both screens. */
    static void setDark(Context c, boolean on) {
        sendDark(on);
        keepDark(c, on);
    }

    private static void keepDark(Context c, boolean on) {
        prefs(c).edit().putBoolean("dark", on).apply();
        boolean other = Look.dark != on;
        Look.dark = on;
        if (other && pane != null) pane.recolour();
    }

    private static void sendDark(boolean on) {
        Bundle b = Link.say("dark");
        b.putBoolean("on", on);
        Link.send(b);
    }

    private static void sendMode(int mode) {
        Bundle b = Link.say("mode");
        b.putInt("mode", mode);
        Link.send(b);
    }

    // --------------------------------------------------------------- windows

    /** Built-in second screen first (the Thor's lower one), then any other real screen. */
    static Display secondDisplay(Context c) {
        DisplayManager dm = c.getSystemService(DisplayManager.class);
        Display fallback = null;
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY) continue;
            if ((d.getFlags() & Display.FLAG_PRIVATE) != 0) continue;
            if ((d.getFlags() & Display.FLAG_PRESENTATION) != 0) return d;
            if (fallback == null) fallback = d;
        }
        return fallback;
    }

    static int displayFor(Context c, int which) {
        if (which == TOP) return Display.DEFAULT_DISPLAY;
        Display d = secondDisplay(c);
        return d == null ? Display.INVALID_DISPLAY : d.getDisplayId();
    }

    static boolean open(Context c, int which) { return open(c, which, null, null, false); }

    /** With an address, the screen also opens that in a new tab. */
    private static boolean open(Context c, int which, String url, String title, boolean back) {
        int id = displayFor(c, which);
        if (id == Display.INVALID_DISPLAY) return false;
        Intent i = new Intent(c, which == TOP ? TopActivity.class : BottomActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (url != null) i.putExtra("url", url).putExtra("title", title).putExtra("back", back);
        try {
            c.startActivity(i, ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle());
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ tabs

    /** Opens an address as a new tab on the other screen, starting that screen if it is closed. With back, it remembers what it had. */
    static boolean addTab(Activity from, String url, String title, boolean back) {
        if (!Link.open) return open(from, other(Duo.here()), url, title, back);
        Bundle b = Link.say("tab");
        b.putString("url", url);
        b.putString("title", title);
        b.putBoolean("back", back);
        return Link.send(b);
    }

    static JSONObject load(Context c) throws JSONException {
        String s = prefs(c).getString("pane" + Duo.here(), null);
        if (s != null) {
            JSONObject o = new JSONObject(s);
            if (o.getJSONArray("tabs").length() > 0) return o;
        }
        JSONObject first = Duo.here() == TOP
                ? new JSONObject().put("url", HOST + "/").put("title", "Logos")
                : new JSONObject().put("url", HOST + "/library?layout=one").put("title", "Library");
        return new JSONObject().put("active", 0).put("tabs", new JSONArray().put(first));
    }

    static void save(Context c, String tabs) {
        prefs(c).edit().putString("pane" + Duo.here(), tabs).apply();
    }

    /** Beta 1.2 changed screens to the limited view by itself. Both start in full view again, once. */
    static void fullViewFirst(Context c) {
        if (prefs(c).getBoolean("fullFirst", false)) return;
        SharedPreferences.Editor e = prefs(c).edit().putBoolean("fullFirst", true);
        if (Check.LIMITED.equals(prefs(c).getString("way" + Duo.here(), ""))) e.remove("way" + Duo.here());
        e.apply();
    }

    /** Hands this screen's tabs over; the other screen answers with its own. */
    static void swap(PaneActivity from) {
        if (!Link.open) from.toast("Open Logos Duo on the " + name(other(from.which())) + " screen first");
        else giveTabs("swap");
    }

    private static void giveTabs(String what) {
        pane.saveTabs();
        Bundle b = Link.say(what);
        b.putString("tabs", prefs(pane).getString("pane" + Duo.here(), null));
        Link.send(b);
    }

    /**
     * While locked, the pages go by how the device is held: the left or upper screen has the top screen's. The top one's
     * process sees to that for both. Unlocking leaves the pages where they are until the device is held normally again.
     */
    static void arrange() {
        if (Duo.bottom) return; // the other process has heard of it
        ui.removeCallbacks(arranging);
        ui.postDelayed(arranging, 600);
    }

    private static final Runnable arranging = () -> {
        PaneActivity p = pane;
        if (p == null || !p.started || !Link.open || !Link.started || p.turn() != Link.turn) return;
        boolean want = p.turn() >= 2 && (crossed || locked(p));
        if (want == crossed) return;
        crossed = want;
        prefs(p).edit().putBoolean("crossed", want).apply();
        p.pair();
        sendState();
        swap(p);
    };

    // -------------------------------------------------------------- together

    static void lead() {
        if (leader == Duo.here()) return;
        leader = Duo.here();
        led = SystemClock.uptimeMillis();
        Bundle b = Link.say("lead");
        b.putLong("at", led);
        Link.send(b);
    }

    /** This screen's book is another one now, so its place comes from the other screen, which leads from here on. */
    static void askForPlace() {
        leader = other(Duo.here());
        Link.send("line");
    }

    /** The border between the screens has moved, or the verse for both has changed. The other one may follow, but only the screen in use. */
    static void placeChanged(PaneActivity from, String to, boolean follow) {
        if (from.which() != leader) return;
        place = to;
        Bundle b = Link.say("place");
        b.putString("place", to);
        b.putBoolean("follow", follow);
        Link.send(b);
    }

    /** The screen in use is moving, and the other one moves along. A list of numbers and names, see pages.js. */
    static void glide(String to) {
        try { to = new JSONArray(to).toString(); } catch (JSONException x) { return; }
        Bundle b = Link.say("glide");
        b.putString("to", to);
        Link.send(b);
    }

    /** A place of which only the verse is known. */
    static String placeOf(String verse) {
        try { return new JSONObject().put("label", verse).put("exact", true).toString(); }
        catch (JSONException x) { throw new IllegalStateException(x); }
    }

    /** Both screens remember the last verse, for a book that is opened later. */
    static void verseChanged(PaneActivity from, String ref) {
        if (from.which() != leader) return;
        verse = ref;
        Bundle b = Link.say("verse");
        b.putString("ref", ref);
        Link.send(b);
    }

    /** One sign-in covers every tab on both screens. */
    static void signedIn(PaneActivity from) {
        from.dropOthers();
        Own.sync(true);
    }

    static void sendState() {
        Bundle b = Link.say("state");
        b.putBoolean("open", pane != null);
        b.putBoolean("started", pane != null && pane.started);
        b.putBoolean("lent", pane != null && pane.lent);
        b.putBoolean("keyboard", pane != null && pane.keyboard);
        b.putInt("turn", pane == null ? 0 : pane.turn());
        b.putBoolean("manual", pane != null && pane.manual);
        if (pane != null) b.putBoolean("auto", pane.auto());
        b.putBoolean("crossed", crossed);
        b.putBoolean("home", pane == null || pane.home());
        b.putString("book", pane == null ? "" : pane.book());
        b.putLong("stopped", pane == null ? 0 : pane.stopped); // counts from when the device started, so the same for both
        Link.send(b);
    }

    /** Which side is up while the device is held normally, or that this has to be found out again. */
    static void sendNormal(int side, boolean again) {
        Bundle b = Link.say("normal");
        b.putInt("side", side);
        b.putBoolean("again", again);
        Link.send(b);
    }

    /** The two processes have just met. */
    static void introduce() {
        sendState();
        if (Duo.bottom) Own.sync(false);
        else {
            sendMode(mode(Duo.app));
            sendDark(prefs(Duo.app).getBoolean("dark", false));
            if (pane != null) sendNormal(pane.normal(), false);
        }
    }

    /** Something the other screen sent. */
    static void receive(Bundle b) {
        String what = b.getString("what", "");
        switch (what) { // these do not need this screen to be open
            case "state":
                Link.open = b.getBoolean("open");
                Link.started = b.getBoolean("started");
                Link.lent = b.getBoolean("lent");
                Link.keyboard = b.getBoolean("keyboard");
                Link.stopped = b.getLong("stopped");
                Link.turn = b.getInt("turn");
                Link.manual = b.getBoolean("manual");
                if (Link.home != b.getBoolean("home")) {
                    Link.home = !Link.home;
                    if (pane != null) pane.showArrow();
                }
                if (!Link.book.equals(b.getString("book", ""))) {
                    Link.book = b.getString("book", "");
                    if (pane != null) pane.booksChanged(false);
                }
                if (pane != null && Link.open) {
                    if (!Duo.bottom) pane.sameTurn();
                    else if (b.getBoolean("auto") != pane.auto()) pane.auto(b.getBoolean("auto"));
                }
                if (Duo.bottom && crossed != b.getBoolean("crossed")) {
                    crossed = !crossed;
                    if (pane != null) pane.pair();
                }
                arrange();
                return;
            case "mode": keepMode(Duo.app, b.getInt("mode")); return;
            case "dark": keepDark(Duo.app, b.getBoolean("on")); return;
            case "lead":
                if (leader == Duo.here() && (led > b.getLong("at") || (led == b.getLong("at") && Duo.bottom))) return; // touched later
                leader = other(Duo.here());
                return;
            case "jar?": case "jar": case "put": Own.receive(what, b); return;
        }
        if (what.equals("verse")) { verse = b.getString("ref"); return; }
        if (what.equals("place")) { if (!together(Duo.app)) return; place = b.getString("place"); }
        PaneActivity p = pane;
        if (p == null) return;
        switch (what) {
            case "place": if (b.getBoolean("follow")) p.goToPlace(place); break;
            case "line": leader = Duo.here(); led = SystemClock.uptimeMillis(); p.lineUp(4); break;
            case "glide": if (locked(p) && leader != Duo.here() && b.getString("to") != null) p.glide(b.getString("to")); break;
            case "tab": p.takeTab(b.getString("url"), b.getString("title"), b.getBoolean("back")); break;
            case "goBack": p.goBack(); break;
            case "swap": giveTabs("swapped"); // and take theirs
            case "swapped": save(p, b.getString("tabs")); p.restoreTabs(); p.rejoin(); break;
            case "step": p.stepTab(b.getInt("by")); break;
            case "wheel": p.wheel(b.getFloat("by")); break;
            case "turn": p.setTurn(b.getInt("quarters"), b.getBoolean("again")); break;
            case "normal": p.learnNormal(b.getInt("side"), b.getBoolean("again")); break;
            case "auto": p.auto(b.getBoolean("on")); break;
            case "manualEnd": p.hidePanel(); break;
            case "picture": p.setPictureOnly(b.getBoolean("on")); break;
            case "park": p.park(); break;
            case "back": p.backToTabs(); break;
            case "close": p.finishAndRemoveTask(); break;
            case "type": p.typing.show(b); break;
            case "typeStop": p.typing.hide(); break;
            case "typed": p.typing.write(b.getString("text")); break;
            case "enter": p.typing.pressEnter(); break;
            case "typeEnd": p.typing.ended(true); break;
            case "typeLeft": p.typing.ended(false); break;
        }
    }
}
