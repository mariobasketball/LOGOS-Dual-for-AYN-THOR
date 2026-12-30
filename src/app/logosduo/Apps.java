package app.logosduo;

import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Puts another app on one screen while Logos Duo stays on the other. The list of apps never leaves the device. */
final class Apps {
    private static final String LOGOS_APP = "com.logos.androidlogos";

    private static final class App {
        final String name;
        final ResolveInfo info; // null: the home screen
        App(String name, ResolveInfo info) { this.name = name; this.info = info; }
        @Override public String toString() { return name; }
        private int rank() { return info.activityInfo.packageName.equals(LOGOS_APP) ? 0 : 1; }
    }

    private Apps() {}

    static void pick(PaneActivity a) {
        PackageManager pm = a.getPackageManager();
        new Thread(() -> {
            List<App> apps = new ArrayList<>();
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
                if (!r.activityInfo.packageName.equals(a.getPackageName())) apps.add(new App(r.loadLabel(pm).toString(), r));
            apps.sort((x, y) -> x.rank() != y.rank() ? x.rank() - y.rank() : x.name.compareToIgnoreCase(y.name));
            apps.add(0, new App("Home screen", null));
            a.runOnUiThread(() -> { if (!a.isFinishing() && !a.isDestroyed()) show(a, pm, apps); });
        }).start();
    }

    private static void show(PaneActivity a, PackageManager pm, List<App> apps) {
        int px = Math.round(a.getResources().getDisplayMetrics().density * 32);
        ArrayAdapter<App> list = new ArrayAdapter<App>(new android.view.ContextThemeWrapper(a, Look.dialog()), android.R.layout.simple_list_item_1, apps) {
            @Override public View getView(int i, View old, ViewGroup parent) {
                TextView v = (TextView) super.getView(i, old, parent);
                ResolveInfo r = getItem(i).info;
                android.graphics.drawable.Drawable d = r == null ? a.getDrawable(android.R.drawable.ic_menu_revert) : r.loadIcon(pm);
                d.setBounds(0, 0, px, px);
                v.setCompoundDrawablesRelative(d, null, null, null);
                v.setCompoundDrawablePadding(px / 2);
                v.setGravity(Gravity.CENTER_VERTICAL);
                return v;
            }
        };
        new AlertDialog.Builder(a, Look.dialog()).setTitle("Use another app on the " + Hub.name(a.which()) + " screen")
                .setAdapter(list, (d, i) -> open(a, apps.get(i).info))
                .setNegativeButton("Cancel", null).show();
    }

    private static void open(PaneActivity a, ResolveInfo r) {
        Intent i = new Intent(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (r != null) i.addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                .setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
        else i.addCategory(a.which() == Hub.TOP ? Intent.CATEGORY_HOME : "android.intent.category.SECONDARY_HOME");
        try {
            a.startActivity(i, ActivityOptions.makeBasic().setLaunchDisplayId(a.displayId()).toBundle());
        } catch (SecurityException | ActivityNotFoundException e) {
            if (r != null) {
                a.toast("That app cannot be opened on this screen");
                return;
            }
            a.moveTaskToBack(true);
        }
        a.lend();
        a.toast("Logos Duo stays on the " + Hub.name(Hub.other(a.which())) + " screen. To bring this one back, use ⋮ there.");
    }
}
