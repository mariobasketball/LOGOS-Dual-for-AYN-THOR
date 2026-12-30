package app.logosduo;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebView;

import org.chromium.support_lib_boundary.ProfileStoreBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewCookieManagerBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewProviderBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewProviderFactoryBoundaryInterface;
import org.chromium.support_lib_boundary.WebkitToCompatConverterBoundaryInterface;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Each screen has cookies of its own, because each is a process of its own. This keeps the ones of Logos and its
 * sign-in the same on both, so that one sign-in covers both screens. They stay on the device and are only sent
 * to the sites they came from.
 *
 * The top screen decides. The bottom one sends it a full list ("jar"), the top one compares that with its own and
 * with what both had last time, and answers with what the bottom one should change ("put"). The top screen
 * asks for a list ("jar?") when something changed there.
 */
final class Own {
    private static final String MARKS = "cookiesBoth";
    /** True for one screen only: what it had open last, and whether its process has stored the book engine. */
    private static final String LOCAL = "lastLayout.*|SinaiX_.*";
    /** Pages of Logos and its sign-in, whose cookies both screens need. */
    private static final Set<String> PAGES = new LinkedHashSet<>(Arrays.asList("https://app.logos.com/", "https://www.logos.com/",
            "https://auth.faithlife.com/", "https://auth.faithlife.com/v1/users/credentials", "https://www.faithlife.com/", "https://faithlife.com/"));

    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static WebViewProviderFactoryBoundaryInterface glue;
    private static boolean tried, info, first;
    private static int puts;          // how many changes the top screen has sent; the bottom one: how many it has made
    private static boolean settled;   // the bottom screen has had its first answer
    private static boolean waiting;
    private static final int TRIES = 10;

    private Own() {}

    // ----------------------------------------------------------- when to load

    /** The bottom screen loads nothing until it has the sign-in, or has waited long enough. */
    static boolean ready() {
        if (!Duo.bottom || settled) return true;
        if (!waiting) {
            waiting = true;
            ui.postDelayed(Own::settle, 4000);
        }
        return false;
    }

    private static void settle() {
        if (settled) return;
        settled = true;
        Limited.next();
    }

    // -------------------------------------------------------------- exchange

    /** Something may have changed on this screen. "signedIn": the user just signed in here. */
    static void sync(boolean signedIn) {
        if (Duo.bottom) sendJar(Hub.BOTTOM, signedIn);
        else ask(Hub.TOP, signedIn);
    }

    private static void ask(int lead, boolean signedIn) {
        Bundle b = Link.say("jar?");
        b.putInt("lead", lead);
        b.putBoolean("signedIn", signedIn);
        b.putInt("puts", puts);
        b.putStringArray("pages", PAGES.toArray(new String[0]));
        Link.send(b);
    }

    private static void sendJar(int lead, boolean signedIn) { sendJar(lead, signedIn, 0); }

    private static void sendJar(int lead, boolean signedIn, int tries) {
        if (!Link.up()) return;
        Map<String, String[]> jar = read(tries == TRIES);
        if (jar == null) {
            if (tries < TRIES) ui.postDelayed(() -> sendJar(lead, signedIn, tries + 1), 300);
            return;
        }
        Bundle b = Link.say("jar");
        b.putInt("lead", lead);
        b.putBoolean("signedIn", signedIn);
        b.putInt("puts", puts);
        b.putBoolean("fresh", !Hub.prefs(Duo.app).getBoolean("cookiesFilled", false));
        b.putStringArray("pages", PAGES.toArray(new String[0]));
        b.putString("jar", pack(jar));
        Link.send(b);
    }

    static void receive(String what, Bundle b) {
        if (!what.equals("put")) PAGES.addAll(Arrays.asList(b.getStringArray("pages")));
        switch (what) {
            case "jar?":
                puts = b.getInt("puts"); // messages come in order, so all changes sent before this one are made
                sendJar(b.getInt("lead"), b.getBoolean("signedIn"));
                break;
            case "jar": merge(b, 0); break;
            case "put":
                puts = b.getInt("puts");
                for (String[] c : unpack(b.getString("jar")).values()) put(c);
                Hub.prefs(Duo.app).edit().putBoolean("cookiesFilled", true).apply();
                CookieManager.getInstance().flush();
                settle();
                if (b.getBoolean("reload") && Hub.pane != null) Hub.pane.reloadAll();
        }
    }

    /**
     * Top screen: passes on what changed on either screen since the last time. If both changed the same cookie,
     * "lead" is right. Only a fingerprint of each cookie is kept to tell what changed, never the cookie.
     */
    private static void merge(Bundle b, int tries) {
        int lead = b.getInt("lead");
        boolean signedIn = b.getBoolean("signedIn");
        // Sent before the last change arrived there, or without looking at every page: ask again.
        if (b.getInt("puts") < puts || !Arrays.asList(b.getStringArray("pages")).containsAll(PAGES)) { ask(lead, signedIn); return; }
        Map<String, String[]> top = read(tries == TRIES), bottom = unpack(b.getString("jar")), out = new HashMap<>();
        if (top == null) {
            if (tries < TRIES) ui.postDelayed(() -> merge(b, tries + 1), 300);
            return;
        }
        Map<String, String> marks = b.getBoolean("fresh") ? new HashMap<>() : marks(), now = new HashMap<>();
        Set<String> all = new HashSet<>(top.keySet());
        all.addAll(bottom.keySet());
        for (String k : all) {
            String[] x = top.get(k), y = bottom.get(k), keep = x;
            String mx = mark(x), my = mark(y), old = marks.get(k);
            if (!same(mx, my)) {
                boolean topIsRight = lead == Hub.TOP ? !same(mx, old) || same(my, old) : same(my, old) && !same(mx, old);
                keep = topIsRight ? x : y;
                String[] change = keep != null ? keep : gone(topIsRight ? y : x);
                if (topIsRight) out.put(k, change); else put(change);
            }
            if (keep != null) now.put(k, mark(keep));
        }
        if (!now.equals(marks)) Hub.prefs(Duo.app).edit().putString(MARKS, new JSONObject(now).toString()).apply();
        if (!out.isEmpty()) puts++;
        Bundle r = Link.say("put");
        r.putInt("puts", puts);
        r.putString("jar", pack(out));
        r.putBoolean("reload", signedIn && lead == Hub.TOP);
        Link.send(r);
        if (signedIn) CookieManager.getInstance().flush();
        if (signedIn && lead == Hub.BOTTOM && Hub.pane != null) Hub.pane.reloadAll();
    }

    private static boolean same(String a, String b) { return a == null ? b == null : a.equals(b); }

    // --------------------------------------------------------------- cookies

    /** Remembers a page of Logos' sign-in, in case its cookies are only meant for that part of the site. */
    static void visited(String url) {
        String u = url.split("[?#]", 2)[0];
        if (PAGES.size() < 24 && u.matches("https://([a-z0-9-]+\\.)*(logos|faithlife)\\.com/.*")) PAGES.add(u);
    }

    private static void put(String[] c) { CookieManager.getInstance().setCookie(c[0], c[1]); }

    /** The same cookie, but set in a way that removes it. */
    private static String[] gone(String[] c) {
        String[] g = c.clone();
        g[1] = c[2] + "=; Max-Age=0; Path=" + c[4] + (c[3].startsWith(".") ? "; Domain=" + c[3] : "") + "; Secure";
        return g;
    }

    /**
     * By name, site and path: page it was found on, how to set it, name, site, path, value. Null if there is no
     * certain answer yet: a cookie that is only missing here for a moment would count as signed out on both screens.
     */
    private static Map<String, String[]> read(boolean last) {
        start();
        Map<String, String[]> out = new HashMap<>();
        CookieManager from = CookieManager.getInstance();
        if (info) {
            WebViewCookieManagerBoundaryInterface more = as(WebViewCookieManagerBoundaryInterface.class,
                    as(WebkitToCompatConverterBoundaryInterface.class, glue.getWebkitToCompatConverter()).convertCookieManager(from));
            for (String page : PAGES) for (String s : more.getCookieInfo(page)) add(out, page, s);
            return out;
        }
        from.flush();
        List<String[]> kept = stored();
        if (kept == null && last) {
            for (String page : PAGES) for (String one : now(page)) add(out, page, one + "; Path=/; Secure");
            return out;
        }
        if (kept == null) kept = new ArrayList<>();
        // The list on the device can be behind. What the web viewer itself says is right.
        Set<String> pages = new LinkedHashSet<>(PAGES), known = new HashSet<>(), there = new HashSet<>();
        for (String[] c : kept) pages.add(c[0]);
        Map<String, Set<String>> now = new HashMap<>();
        for (String page : pages) now.put(page, now(page));
        for (String[] c : kept) {
            String one = c[1].split("; ", 2)[0];
            if (now.get(c[0]).contains(one)) { add(out, c[0], c[1]); known.add(one); }
        }
        for (Set<String> some : now.values()) there.addAll(some);
        for (String one : there) {
            if (known.contains(one) || skip(one.split("=", 2)[0])) continue;
            return null;
        }
        return out;
    }

    /** The cookies the web viewer would send to a page, as name=value. */
    private static Set<String> now(String page) {
        String s = CookieManager.getInstance().getCookie(page);
        return s == null ? new HashSet<>() : new HashSet<>(Arrays.asList(s.split("; ")));
    }

    private static boolean skip(String name) {
        return name.isEmpty() || name.matches(Blocker.TRACKING) || name.matches(LOCAL) || name.equals(Limited.LINK);
    }

    /**
     * Older web viewers do not tell an app which site a cookie is for. Their own list on the device does; this
     * reads a copy of it. Null if that does not work.
     */
    private static List<String[]> stored() {
        File dir = new File(Duo.app.getDataDir(), Duo.bottom ? "app_webview_bottom" : "app_webview");
        File list = new File(dir, "Default/Cookies"), copy = new File(Duo.app.getCacheDir(), "list" + Duo.here());
        if (!list.exists()) list = new File(dir, "Cookies");
        if (!list.exists()) return null;
        List<String[]> out = new ArrayList<>();
        try {
            Files.copy(list.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(copy.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                 Cursor c = db.rawQuery("SELECT host_key, name, value, path, expires_utc, is_secure, is_httponly, samesite FROM cookies"
                         + " WHERE host_key LIKE '%logos.com' OR host_key LIKE '%faithlife.com'", null)) {
                while (c.moveToNext()) {
                    String site = c.getString(0), host = site.startsWith(".") ? site.substring(1) : site;
                    long ends = c.getLong(4) / 1000000 - 11644473600L - System.currentTimeMillis() / 1000; // counts from the year 1601
                    if (!host.matches("([a-z0-9-]+\\.)*(logos|faithlife)\\.com") || c.getLong(4) != 0 && ends <= 0) continue;
                    int cross = c.getInt(7);
                    out.add(new String[]{"https://" + host + c.getString(3), c.getString(1) + "=" + c.getString(2)
                            + (site.startsWith(".") ? "; Domain=" + site : "") + "; Path=" + c.getString(3)
                            + (c.getLong(4) == 0 ? "" : "; Max-Age=" + ends)
                            + (c.getInt(5) != 0 ? "; Secure" : "") + (c.getInt(6) != 0 ? "; HttpOnly" : "")
                            + (cross == 0 ? "; SameSite=None" : cross == 1 ? "; SameSite=Lax" : cross == 2 ? "; SameSite=Strict" : "")});
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            Log.w("LogosDuo", "cookie list: " + e);
            return null;
        } finally {
            copy.delete();
            new File(copy.getPath() + "-journal").delete();
        }
    }

    private static void add(Map<String, String[]> out, String page, String cookie) {
        String[] parts = cookie.split(";");
        String[] nv = parts[0].split("=", 2);
        String name = nv[0].trim(), site = "", path = "/";
        if (skip(name)) return;
        StringBuilder set = new StringBuilder(parts[0].trim());
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i].trim(), low = p.toLowerCase(Locale.US);
            if (low.startsWith("domain=")) {
                site = p.substring(7);
                if (!site.startsWith(".")) { site = ""; continue; } // for this one site only, which is said by leaving it out
            } else if (low.startsWith("path=")) path = p.substring(5);
            if (!p.isEmpty()) set.append("; ").append(p);
        }
        if (site.isEmpty()) site = Uri.parse(page).getHost();
        String key = name + "|" + site + "|" + path;
        if (!out.containsKey(key)) out.put(key, new String[]{page, set.toString(), name, site, path, nv.length > 1 ? nv[1] : ""});
    }

    private static String pack(Map<String, String[]> cookies) {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, String[]> e : cookies.entrySet()) o.put(e.getKey(), new JSONArray(e.getValue()));
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        return o.toString();
    }

    private static Map<String, String[]> unpack(String s) {
        Map<String, String[]> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(s);
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                JSONArray a = o.getJSONArray(k);
                String[] c = new String[a.length()];
                for (int n = 0; n < c.length; n++) c[n] = a.getString(n);
                out.put(k, c);
            }
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        return out;
    }

    private static String mark(String[] cookie) {
        if (cookie == null) return null;
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((cookie[2] + "=" + cookie[5]).getBytes("UTF-8"));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 12; i++) s.append(String.format("%02x", h[i]));
            return s.toString();
        } catch (java.security.GeneralSecurityException | java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> marks() {
        Map<String, String> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(Hub.prefs(Duo.app).getString(MARKS, "{}"));
            for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); out.put(k, o.getString(k)); }
        } catch (JSONException e) {
            return new HashMap<>();
        }
        return out;
    }

    // ------------------------------------------------------------ web viewer

    private static void start() {
        if (tried) return;
        tried = true;
        try {
            glue = as(WebViewProviderFactoryBoundaryInterface.class, Class.forName("org.chromium.support_lib_glue.SupportLibReflectionUtil", false,
                    WebView.getWebViewClassLoader()).getDeclaredMethod("createWebViewProviderFactory").invoke(null));
            List<String> can = Arrays.asList(glue.getSupportedFeatures());
            info = can.contains("GET_COOKIE_INFO");
            for (String c : can) if (c.startsWith("DOCUMENT_START_SCRIPT")) first = true;
            // Beta 1.4 kept the bottom screen's pages in a profile of the shared web viewer.
            if (!Duo.bottom && can.contains("MULTI_PROFILE"))
                as(ProfileStoreBoundaryInterface.class, glue.getProfileStore()).deleteProfile("bottom");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("LogosDuo", "web viewer extras: " + e);
        }
    }

    /** Has every page of Logos in w run this before anything of its own. Older web viewers cannot; there it runs as the page starts. */
    static void early(WebView w, String script) {
        start();
        if (!first) return;
        try {
            as(WebViewProviderBoundaryInterface.class, glue.createWebView(w)).addDocumentStartJavaScript(script, new String[]{Hub.HOST});
        } catch (RuntimeException | LinkageError e) {
            Log.w("LogosDuo", "first script: " + e);
        }
    }

    private static <T> T as(Class<T> kind, Object handler) {
        return kind.cast(Proxy.newProxyInstance(kind.getClassLoader(), new Class<?>[]{kind}, (InvocationHandler) handler));
    }
}
