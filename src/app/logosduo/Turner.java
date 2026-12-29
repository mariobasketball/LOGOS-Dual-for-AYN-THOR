package app.logosduo;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Holds the whole screen and can draw it turned by quarters, for a display that Android will not turn itself. */
final class Turner extends ViewGroup {
    private int quarters; // clockwise

    Turner(Context c) { super(c); }

    boolean turned() { return quarters != 0; }

    int quarters() { return quarters; }

    void turn(int q) {
        if (quarters == q) return;
        quarters = q;
        requestLayout();
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        int iw = w - getPaddingLeft() - getPaddingRight(), ih = h - getPaddingTop() - getPaddingBottom();
        boolean side = quarters % 2 != 0;
        getChildAt(0).measure(MeasureSpec.makeMeasureSpec(side ? ih : iw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(side ? iw : ih, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        View v = getChildAt(0);
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        float x = getPaddingLeft() + (r - l - getPaddingLeft() - getPaddingRight() - w) / 2f;
        float y = getPaddingTop() + (b - t - getPaddingTop() - getPaddingBottom() - h) / 2f;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        v.layout(ix, iy, ix + w, iy + h);
        v.setTranslationX(x - ix);
        v.setTranslationY(y - iy);
        v.setPivotX(w / 2f);
        v.setPivotY(h / 2f);
        v.setRotation(quarters * 90);
    }
}
