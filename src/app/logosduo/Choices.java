package app.logosduo;

import android.view.View;
import android.widget.PopupMenu;

import java.util.ArrayList;
import java.util.List;

/** A menu. Android's own one does not turn along when the app has turned the picture itself, so then the app draws it. */
final class Choices {
    private final PaneActivity a;
    private final View anchor;
    final List<String> names = new ArrayList<>();
    final List<Runnable> runs = new ArrayList<>();

    Choices(PaneActivity a, View anchor) {
        this.a = a;
        this.anchor = anchor;
    }

    Choices add(String name, Runnable r) {
        names.add(name);
        runs.add(r);
        return this;
    }

    void show() {
        if (a.turnedByUs()) {
            a.showSheet(this);
            return;
        }
        PopupMenu m = new PopupMenu(a, anchor);
        for (int i = 0; i < names.size(); i++) {
            Runnable r = runs.get(i);
            m.getMenu().add(names.get(i)).setOnMenuItemClickListener(q -> { r.run(); return true; });
        }
        m.show();
    }
}
