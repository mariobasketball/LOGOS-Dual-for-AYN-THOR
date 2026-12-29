package app.logosduo;

import android.content.ContentProvider;
import android.content.ContentProviderClient;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/**
 * Carries messages between the two screens, which run in separate processes. Each has a "door" (a provider that
 * other apps cannot reach) where the other one knocks once; after that they talk directly.
 */
final class Link {
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final Messenger here = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message m) { Hub.receive(m.getData()); }
    });
    private static volatile Messenger there;

    // What the other screen last said about itself.
    static boolean open, started, lent, keyboard, manual;
    static long stopped;
    static int turn;
    static String book = "";    // the one that is open there, or ""
    static boolean home = true; // it shows what it had before the arrow was tapped, see PaneActivity.Before

    private Link() {}

    /** Finds the other screen's process, or starts it. */
    static void connect() {
        if (Hub.displayFor(Duo.app, Hub.BOTTOM) == android.view.Display.INVALID_DISPLAY) return;
        new Thread(() -> {
            Bundle b = new Bundle();
            b.putBinder("link", here.getBinder());
            Bundle r = knock("hello", b);
            if (r != null && r.getBinder("link") != null) meet(r.getBinder("link"));
        }).start();
    }

    /** Waits for the answer. Null if there is none. */
    static Bundle knock(String what, Bundle with) {
        try (ContentProviderClient p = Duo.app.getContentResolver()
                .acquireUnstableContentProviderClient("app.logosduo." + Hub.name(Hub.other(Duo.here())))) {
            return p == null ? null : p.call(what, null, with);
        } catch (RemoteException | RuntimeException e) {
            return null;
        }
    }

    private static void meet(IBinder b) {
        ui.post(() -> {
            if (there == null || there.getBinder() != b) {
                try {
                    b.linkToDeath(() -> ui.post(() -> {
                        if (there == null || there.getBinder() != b) return;
                        there = null;
                        open = started = lent = keyboard = manual = false;
                        if (Hub.pane != null) { Hub.pane.typing.hide(); Hub.pane.typing.ended(false); }
                    }), 0);
                } catch (RemoteException e) {
                    return; // gone already
                }
                there = new Messenger(b);
            }
            Hub.introduce();
        });
    }

    static boolean up() { return there != null; }

    static Bundle say(String what) {
        Bundle b = new Bundle();
        b.putString("what", what);
        return b;
    }

    static boolean send(String what) { return send(say(what)); }

    static boolean send(Bundle b) {
        Messenger to = there;
        if (to == null) return false;
        Message m = Message.obtain();
        m.setData(b);
        try {
            to.send(m);
            return true;
        } catch (RemoteException e) {
            return false;
        }
    }

    abstract static class Door extends ContentProvider {
        @Override public boolean onCreate() { return true; }

        @Override public Bundle call(String what, String arg, Bundle with) {
            Bundle r = new Bundle();
            if (what.equals("hello") && with != null && with.getBinder("link") != null) {
                meet(with.getBinder("link"));
                r.putBinder("link", here.getBinder());
            } else if (what.equals("settings")) {
                r.putString("settings", Hub.settingsFor(getContext(), Hub.BOTTOM));
            }
            return r;
        }

        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }

    public static final class TopDoor extends Door {}
    public static final class BottomDoor extends Door {}
}
