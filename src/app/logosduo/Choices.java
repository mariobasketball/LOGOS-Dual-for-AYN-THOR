package app.logosduo;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** What is in a menu. PaneActivity draws it, so that it looks the same everywhere and is turned like the rest. */
final class Choices {
    static final class Item {
        String name, state;   // a switch also says how it is now
        Runnable run;
        Runnable less, more;  // or two buttons, which leave the menu open
    }

    private final PaneActivity a;
    final View anchor;
    /** Null is a line between two groups. */
    final List<Item> items = new ArrayList<>();

    Choices(PaneActivity a, View anchor) {
        this.a = a;
        this.anchor = anchor;
    }

    Choices add(String name, Runnable r) { return add(name, null, r); }

    Choices add(String name, String state, Runnable r) {
        Item i = new Item();
        i.name = name;
        i.state = state;
        i.run = r;
        items.add(i);
        return this;
    }

    Choices steps(String name, Runnable less, Runnable more) {
        Item i = new Item();
        i.name = name;
        i.less = less;
        i.more = more;
        items.add(i);
        return this;
    }

    Choices line() {
        items.add(null);
        return this;
    }

    void show() { a.showSheet(this); }
}
