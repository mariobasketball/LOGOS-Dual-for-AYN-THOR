package app.logosduo;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Updates the app from inside itself. Android only accepts an update signed with the same key as
 * the installed app, so a swapped file on the server cannot replace it.
 */
final class Updater {
    private static final String BASE = "https://huggingface.co/mariobasketball/logos-duo/resolve/main/";
    private static final int MAX = 20 << 20;
    private static final String REOPEN = "reopen";
    static final int ASK_PERMISSION = 71, ASK_REOPEN = 72;

    private static JSONObject offered; // the update waiting for the user to come back from Settings
    private static boolean busy;

    private Updater() {}

    /** A file of its own, because an update may start on either screen, and each is a process of its own. */
    private static android.content.SharedPreferences prefs(Context c) { return c.getSharedPreferences("update", Context.MODE_PRIVATE); }

    static String installedName(Context c) { return info(c).versionName; }

    private static PackageInfo info(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Looks for a newer version. Stays quiet unless there is one, or the user asked. */
    static void check(Activity a, boolean asked) {
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject(new String(get(BASE + "latest.json?t=" + System.currentTimeMillis()), "UTF-8"));
                boolean newer = o.getLong("version") > info(a).getLongVersionCode();
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (newer) offer(a, o);
                    else if (asked) toast(a, "You have the newest version (" + installedName(a) + ")");
                });
            } catch (Exception e) {
                if (asked) a.runOnUiThread(() -> toast(a, "Could not check for updates. Is the Thor online?"));
            }
        }).start();
    }

    private static void offer(Activity a, JSONObject o) {
        new AlertDialog.Builder(a, Look.dialog())
                .setTitle("Update to version " + o.optString("name"))
                .setMessage(o.optString("notes") + "\n\nThe app closes for a moment while it updates. Your tabs and sign-in are kept.")
                .setPositiveButton("Update", (d, w) -> begin(a, o, true))
                .setNegativeButton("Later", null)
                .show();
    }

    private static void begin(Activity a, JSONObject o, boolean askReopen) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            offered = o;
            toast(a, "Turn on \"Allow from this source\", then go back");
            a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())), ASK_PERMISSION);
            return;
        }
        if (askReopen && !Settings.canDrawOverlays(a)) {
            askReopen(a, o);
            return;
        }
        if (busy) return;
        busy = true;
        toast(a, Settings.canDrawOverlays(a) ? "Updating…" : "Updating… Open Logos Duo again from its icon.");
        Context c = a.getApplicationContext();
        new Thread(() -> {
            try {
                byte[] apk = get(BASE + Uri.encode(o.getString("apk")));
                if (!sha256(apk).equalsIgnoreCase(o.getString("sha256"))) throw new IOException("The download was damaged");
                install(c, apk);
            } catch (Exception e) {
                a.runOnUiThread(() -> toast(c, "Update failed: " + e.getMessage()));
            } finally {
                busy = false;
            }
        }).start();
    }

    /** Android lets an app open itself only if the user has turned this on. */
    private static void askReopen(Activity a, JSONObject o) {
        new AlertDialog.Builder(a, Look.dialog())
                .setTitle("Reopen by itself after updates?")
                .setMessage("Android needs your OK for this once. On the next page, find Logos Duo, turn on "
                        + "\"Display over other apps\", then go back.\n\nLogos Duo uses it only to open itself again after an update.")
                .setPositiveButton("Turn on", (d, w) -> {
                    offered = o;
                    try {
                        a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + a.getPackageName())), ASK_REOPEN);
                    } catch (ActivityNotFoundException e) {
                        resume(a, ASK_REOPEN);
                    }
                })
                .setNegativeButton("Skip", (d, w) -> begin(a, o, false))
                .show();
    }

    /** Back from Settings. */
    static void resume(Activity a, int request) {
        JSONObject o = offered;
        offered = null;
        if (o != null && a.getPackageManager().canRequestPackageInstalls()) begin(a, o, request != ASK_REOPEN);
    }

    private static void install(Context c, byte[] apk) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream out = s.openWrite("app", 0, apk.length)) {
                out.write(apk);
                s.fsync(out);
            }
            // Written at once, because the update stops this process.
            prefs(c).edit().putLong(REOPEN, System.currentTimeMillis()).commit();
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class), flags).getIntentSender());
        }
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "LogosDuo"); // the default would name the device
        try {
            if (h.getResponseCode() != 200) throw new IOException("server said " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    if (out.size() > MAX) throw new IOException("file too large");
                }
                return out.toByteArray();
            }
        } finally {
            h.disconnect();
        }
    }

    private static String sha256(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static void toast(Context c, String s) {
        if (c instanceof PaneActivity) ((PaneActivity) c).toast(s);
        else Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    /** Android reports here: it may want the user to confirm, or say why it refused. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                prefs(c).edit().remove(REOPEN).apply();
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED)
                    toast(c, "Update failed: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
        }
    }

    /** The first thing the new version does: open both screens again, if the update was started in the app. */
    public static final class Reopen extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
            // Up to Beta 1.4 this was kept with the other settings.
            long asked = Math.max(prefs(c).getLong(REOPEN, 0), Hub.prefs(c).getLong(REOPEN, 0));
            prefs(c).edit().remove(REOPEN).apply();
            Hub.prefs(c).edit().remove(REOPEN).apply();
            if (System.currentTimeMillis() - asked < 600000 && Settings.canDrawOverlays(c))
                c.startActivity(new Intent(c, LaunchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }
}
