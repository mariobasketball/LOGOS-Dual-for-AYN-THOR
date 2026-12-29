package app.logosduo;

import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;

import java.util.function.IntConsumer;

/**
 * Auto Rotate: turns both screens when the device is turned. On until the user switches it off. The motion sensor is
 * used for nothing else, and what it says stays on the device. Android has a listener for this too, but that one says
 * nothing while the half with the sensor is held rather flat, which is how a folding handheld is often held.
 *
 * It needs to know which side the sensor calls the upper one while the device is held normally. By Android's rules that
 * follows from how the display is turned then, but how the sensor sits in a handheld differs. So when the first reading
 * does not agree, the device is taken to be held normally at that moment, for now, and for good when the next start says
 * the same. Fix rotation can also ask the user to put the device down, and then the first side seen after that counts.
 */
final class Held implements SensorEventListener {
    /** What side() says when the device is lying flat or in between two sides, and when there is no reading at all. */
    static final int UNSURE = -1, NONE = -2;
    private static final String ON = "auto", NORMAL = "autoAt", GUESS = "autoGuess", LEARN = "autoLearn";
    private static final float SLOPE = 2.4f, STEEP = 4.9f; // of 9.8: about 14 and 30 degrees from lying flat

    private final PaneActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper()), once = new Handler(Looper.getMainLooper());
    private final SensorManager sensors;
    private final Sensor sensor;
    private float x, y;
    private boolean reading, listening;
    private int next = -1;    // the turn that is about to be made
    private int normal;       // the side that is up when the device is held normally, in quarters; -1 when not known
    private int first = -1;
    private boolean learning; // the device was put down: the first side after that is the normal one

    Held(PaneActivity a) {
        this.a = a;
        sensors = a.getSystemService(SensorManager.class);
        sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        normal = prefs().getInt(NORMAL, -1);
        learning = prefs().getBoolean(LEARN, false);
    }

    private SharedPreferences prefs() { return Hub.prefs(a); }

    boolean possible() { return sensor != null; }

    boolean on() { return possible() && prefs().getBoolean(ON, true); }

    void set(boolean on) {
        prefs().edit().putBoolean(ON, on).apply();
        listen(a.started);
    }

    void listen(boolean yes) {
        ui.removeCallbacksAndMessages(null);
        next = first = -1;
        boolean want = yes && (on() || (learning && possible()));
        if (want == listening) return;
        listening = want;
        if (want) start();
        else sensors.unregisterListener(this);
    }

    private void start() {
        reading = false;
        sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
    }

    /** Which side is up now, also while Auto Rotate is off. */
    void look(IntConsumer then) {
        if (!possible()) { then.accept(NONE); return; }
        if (!listening) start();
        once.removeCallbacksAndMessages(null);
        once.postDelayed(() -> {
            int side = side();
            if (!listening) sensors.unregisterListener(this);
            then.accept(side);
        }, 800);
    }

    /** Android has turned the display by the same sensor, so its rules do hold on this device. */
    void trust(int side) { if (normal < 0 && !learning) normal = side; }

    /** How the picture has to be turned for that side; -1 when that cannot be told. */
    int turnFor(int side) { return side < 0 || normal < 0 ? -1 : (normal - side + 4) % 4; } // against the device

    int normal() { return normal; }

    /** What the other screen's process found out, so that both turn alike. */
    void learn(int side, boolean again) {
        if (again) { forget(); return; }
        if (side < 0) return;
        normal = side;
        learning = false;
        if (a.which() == Hub.TOP) prefs().edit().putInt(NORMAL, side).remove(GUESS).remove(LEARN).apply();
        listen(a.started);
    }

    /** The device was put down. The next side that is seen for a moment is the normal one. */
    void forget() {
        normal = -1;
        learning = true;
        prefs().edit().remove(NORMAL).remove(GUESS).putBoolean(LEARN, true).apply();
        listen(false);
        listen(a.started);
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) { }

    @Override public void onSensorChanged(SensorEvent e) {
        float k = reading ? 0.3f : 1; // evens out bumps
        reading = true;
        x += (e.values[0] - x) * k;
        y += (e.values[1] - y) * k;
        if (listening) follow(side());
    }

    private int side() {
        if (!reading) return NONE;
        if (Math.hypot(x, y) < SLOPE) return UNSURE;
        double up = Math.toDegrees(Math.atan2(-x, y)); // 0 when the side is up that the sensor calls the upper one
        int q = (int) Math.round(up / 90);
        return Math.abs(up - q * 90) > 30 ? UNSURE : (q + 4) % 4;
    }

    private void follow(int side) {
        if (side < 0) return;
        if (normal < 0) { find(side); return; }
        int want = turnFor(side);
        if (want == a.turn() || !on()) {
            if (next >= 0) ui.removeCallbacksAndMessages(null);
            next = -1;
            return;
        }
        if (want == next || (want == 2 && Math.hypot(x, y) < STEEP)) return; // tipped back a little is not upside down
        next = want;
        ui.removeCallbacksAndMessages(null);
        ui.postDelayed(() -> { next = -1; a.turnBoth(want, false); }, want == 2 ? 900 : 450);
    }

    private void find(int side) {
        if (learning) {
            if (side == first) return;
            first = side;
            ui.removeCallbacksAndMessages(null);
            ui.postDelayed(() -> know(side), 800);
            return;
        }
        if (a.which() != Hub.TOP) return; // that one finds out for both
        if (side == a.normalSide()) { know(side); return; }
        if (a.turn() != 0 || side == first) return;
        first = side;
        ui.removeCallbacksAndMessages(null);
        ui.postDelayed(() -> { // held still like that for a moment
            if (a.turn() != 0) return;
            if (prefs().getInt(GUESS, -1) == side) { know(side); return; }
            normal = side;
            prefs().edit().putInt(GUESS, side).apply();
            Hub.sendNormal(side, false);
        }, 1500);
    }

    private void know(int side) {
        ui.removeCallbacksAndMessages(null);
        normal = side;
        learning = false;
        prefs().edit().putInt(NORMAL, side).remove(GUESS).remove(LEARN).apply();
        Hub.sendNormal(side, false);
        if (!on()) listen(false);
    }
}
