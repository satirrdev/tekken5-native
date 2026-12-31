package id.satirr.tekken5native;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.util.*;

/**
 * DualShock 2 style touch-control overlay (v0.3, user correction 31 Dec):
 * D-pad + left analog stick on the left, Triangle/Circle/Cross/Square
 * diamond + right analog stick on the right, L2/L1 and R1/R2 shoulder
 * triggers along the top edge, small Select/Start in the middle. The face
 * symbols are drawn by this code (own vector shapes, classic colours); no
 * Sony assets/logos are used. Tekken mapping: Square = LP, Triangle = RP,
 * Cross = LK, Circle = RK (explained in Settings > Controls, not printed
 * on the overlay).
 *
 * True multi-touch: every pointer is tracked by id. A pointer that lands
 * on an analog stick captures that stick (knob follows the finger inside
 * the base radius, axis values go to the listener, knob recentres on
 * release); other pointers press whichever buttons they cover, so holding
 * a direction + two face buttons, a trigger + a face button, or a stick +
 * buttons all work at once. Double-tapping a stick knob holds L3/R3 while
 * the second tap stays down. Shared by the Settings preview and the
 * in-game overlay over the core. Opacity/size follow ctl_opacity/ctl_size.
 * All labels are in English.
 */
public class TouchControlsView extends View {
    public interface Listener {
        void onButtonsChanged(int mask, Set<String> pressed);
        /** Axis values -1.0..1.0 (right/down positive), deadzone applied. */
        default void onAxesChanged(float lx, float ly, float rx, float ry) {}
    }

    static final int ACCENT = 0xFFD81E28;
    // Classic face-symbol colours (own drawing, no official artwork).
    static final int COL_TRIANGLE = 0xFF2ECC71;
    static final int COL_CIRCLE = 0xFFFF5252;
    static final int COL_CROSS = 0xFF4DA3FF;
    static final int COL_SQUARE = 0xFFFF7AC6;

    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint symbol = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final SharedPreferences prefs;
    Listener listener;
    boolean previewMode; // Settings preview: smaller, inside a panel

    // Layout (recomputed in layoutControls()).
    final Map<String, RectF> rects = new LinkedHashMap<>();
    final Set<String> circleButtons = new HashSet<>();
    float leftStickX, leftStickY, rightStickX, rightStickY, stickBaseR, stickKnobR;

    // Touch state, keyed by pointer id.
    final Set<String> pressed = new HashSet<>();
    final Map<Integer, String> pointerStick = new HashMap<>(); // id -> "L"/"R"
    final Map<Integer, String> pointerClick = new HashMap<>(); // id -> "L3"/"R3"
    float knobLX, knobLY, knobRX, knobRY; // knob offsets in px, 0 = centred
    float axisLX, axisLY, axisRX, axisRY;
    long lastTapL, lastTapR;

    public TouchControlsView(Context ctx) {
        super(ctx);
        prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(Color.WHITE);
        symbol.setStyle(Paint.Style.STROKE);
        symbol.setStrokeCap(Paint.Cap.ROUND);
        symbol.setStrokeJoin(Paint.Join.ROUND);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void setListener(Listener l) { listener = l; }
    public void setPreviewMode(boolean p) { previewMode = p; }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

    float scale() {
        float user = Math.max(0.7f, Math.min(1.6f, prefs.getInt("ctl_size", 100) / 100f));
        return user * (previewMode ? 0.66f : 1f);
    }

    void layoutControls() {
        rects.clear(); circleButtons.clear();
        float w = getWidth(), h = getHeight();
        float s = scale();
        // Shoulder triggers along the top edge (below the runtime top bar).
        float trigW = dp(84) * s, trigH = dp(34) * s;
        float trigY = previewMode ? dp(6) : dp(70);
        float edge = dp(24) * s, gap = dp(8) * s;
        addRect("L2", edge, trigY, edge + trigW, trigY + trigH);
        addRect("L1", edge + trigW + gap, trigY, edge + 2 * trigW + gap, trigY + trigH);
        addRect("R1", w - edge - 2 * trigW - gap, trigY, w - edge - trigW - gap, trigY + trigH);
        addRect("R2", w - edge - trigW, trigY, w - edge, trigY + trigH);
        // D-pad, left.
        float dx = dp(110) * s, dy = h * 0.54f;
        float arm = dp(53) * s, half = dp(19) * s;
        addRect("UP", dx - half, dy - arm, dx + half, dy - half + dp(4) * s);
        addRect("DOWN", dx - half, dy + half - dp(4) * s, dx + half, dy + arm);
        addRect("LEFT", dx - arm, dy - half, dx - half + dp(4) * s, dy + half);
        addRect("RIGHT", dx + half - dp(4) * s, dy - half, dx + arm, dy + half);
        addRect("CENTER", dx - half, dy - half, dx + half, dy + half);
        // Face diamond, right: Triangle top, Circle right, Cross bottom,
        // Square left (DualShock positions).
        float cx = w - dp(110) * s, cy = h * 0.54f;
        float off = dp(54) * s, r = dp(30) * s;
        addCircle("TRIANGLE", cx, cy - off, r);
        addCircle("CIRCLE", cx + off, cy, r);
        addCircle("CROSS", cx, cy + off, r);
        addCircle("SQUARE", cx - off, cy, r);
        // Analog sticks, lower inner area like a DualShock 2.
        stickBaseR = dp(42) * s;
        stickKnobR = dp(24) * s;
        leftStickX = w * 0.30f; leftStickY = h * 0.82f;
        rightStickX = w * 0.70f; rightStickY = h * 0.82f;
        // Select/Start, small, middle.
        float pw = dp(64) * s, ph = dp(26) * s, py = h * 0.68f;
        addRect("SELECT", w / 2f - pw - dp(8) * s, py - ph / 2, w / 2f - dp(8) * s, py + ph / 2);
        addRect("START", w / 2f + dp(8) * s, py - ph / 2, w / 2f + pw + dp(8) * s, py + ph / 2);
    }
    void addCircle(String name, float cx, float cy, float r) {
        rects.put(name, new RectF(cx - r, cy - r, cx + r, cy + r));
        circleButtons.add(name);
    }
    void addRect(String name, float l, float t, float r, float b) {
        rects.put(name, new RectF(l, t, r, b));
    }

    // ---------- Drawing ----------
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        layoutControls();
        float s = scale();
        int alpha = (int) (255 * Math.max(0.15f,
            Math.min(1f, prefs.getInt("ctl_opacity", 60) / 100f)));
        stroke.setStrokeWidth(dp(2));
        for (Map.Entry<String, RectF> e : rects.entrySet()) {
            String name = e.getKey();
            RectF r = e.getValue();
            boolean on = pressed.contains(name);
            fill.setColor(on ? ACCENT : 0xFF222226);
            fill.setAlpha(on ? 235 : alpha);
            stroke.setAlpha(on ? 255 : alpha);
            if (circleButtons.contains(name)) {
                c.drawOval(r, fill);
                c.drawOval(r, stroke);
                drawFaceSymbol(c, name, r.centerX(), r.centerY(), r.width() * 0.26f, on);
            } else {
                float rad = name.equals("SELECT") || name.equals("START")
                    ? r.height() / 2f : dp(7) * s;
                c.drawRoundRect(r, rad, rad, fill);
                c.drawRoundRect(r, rad, rad, stroke);
                String label = labelFor(name);
                if (label != null) {
                    text.setAlpha(255);
                    text.setTextSize(dp(name.length() > 2 ? 11 : 14) * s);
                    Paint.FontMetrics fm = text.getFontMetrics();
                    c.drawText(label, r.centerX(),
                        r.centerY() - (fm.ascent + fm.descent) / 2f, text);
                }
            }
        }
        drawStick(c, leftStickX, leftStickY, knobLX, knobLY, "L3",
            pressed.contains("L3"), alpha, s);
        drawStick(c, rightStickX, rightStickY, knobRX, knobRY, "R3",
            pressed.contains("R3"), alpha, s);
    }

    /** Own vector drawing of the four face symbols. */
    void drawFaceSymbol(Canvas c, String name, float cx, float cy, float r, boolean on) {
        symbol.setStrokeWidth(Math.max(2f, dp(3) * scale()));
        switch (name) {
            case "TRIANGLE": {
                symbol.setColor(on ? Color.WHITE : COL_TRIANGLE);
                Path p = new Path();
                p.moveTo(cx, cy - r);
                p.lineTo(cx + r * 0.92f, cy + r * 0.72f);
                p.lineTo(cx - r * 0.92f, cy + r * 0.72f);
                p.close();
                c.drawPath(p, symbol);
                break;
            }
            case "CIRCLE":
                symbol.setColor(on ? Color.WHITE : COL_CIRCLE);
                c.drawCircle(cx, cy, r * 0.88f, symbol);
                break;
            case "CROSS": {
                symbol.setColor(on ? Color.WHITE : COL_CROSS);
                float d = r * 0.78f;
                c.drawLine(cx - d, cy - d, cx + d, cy + d, symbol);
                c.drawLine(cx + d, cy - d, cx - d, cy + d, symbol);
                break;
            }
            case "SQUARE":
                symbol.setColor(on ? Color.WHITE : COL_SQUARE);
                float d = r * 0.82f;
                c.drawRect(cx - d, cy - d, cx + d, cy + d, symbol);
                break;
        }
    }

    void drawStick(Canvas c, float cx, float cy, float kx, float ky,
                   String clickLabel, boolean clickOn, int alpha, float s) {
        fill.setColor(0xFF222226);
        fill.setAlpha(alpha);
        stroke.setAlpha(alpha);
        c.drawCircle(cx, cy, stickBaseR, fill);
        c.drawCircle(cx, cy, stickBaseR, stroke);
        // Crosshair guides inside the base.
        stroke.setAlpha(alpha / 2);
        c.drawLine(cx - stickBaseR * 0.8f, cy, cx + stickBaseR * 0.8f, cy, stroke);
        c.drawLine(cx, cy - stickBaseR * 0.8f, cx, cy + stickBaseR * 0.8f, stroke);
        fill.setColor(clickOn ? ACCENT : 0xFF3A3A40);
        fill.setAlpha(clickOn ? 255 : Math.min(255, alpha + 60));
        stroke.setAlpha(255);
        c.drawCircle(cx + kx, cy + ky, stickKnobR, fill);
        c.drawCircle(cx + kx, cy + ky, stickKnobR, stroke);
        text.setAlpha(200);
        text.setTextSize(dp(10) * s);
        c.drawText(clickLabel, cx, cy + stickBaseR + dp(13) * s, text);
    }

    String labelFor(String name) {
        switch (name) {
            case "UP": return "\u25B2";
            case "DOWN": return "\u25BC";
            case "LEFT": return "\u25C0";
            case "RIGHT": return "\u25B6";
            case "CENTER": return null;
            default: return name; // L1/L2/R1/R2/SELECT/START
        }
    }

    // ---------- Multi-touch ----------
    @Override public boolean onTouchEvent(MotionEvent ev) {
        layoutControls();
        int action = ev.getActionMasked();
        int index = ev.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = ev.getPointerId(index);
                float x = ev.getX(index), y = ev.getY(index);
                String stick = stickAt(x, y);
                if (stick != null) {
                    pointerStick.put(id, stick);
                    // Double-tap the knob = hold L3/R3 while it stays down.
                    long now = ev.getEventTime();
                    if (stick.equals("L")) {
                        if (now - lastTapL < 350) pointerClick.put(id, "L3");
                        lastTapL = now;
                    } else {
                        if (now - lastTapR < 350) pointerClick.put(id, "R3");
                        lastTapR = now;
                    }
                    moveStick(stick, x, y);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < ev.getPointerCount(); i++) {
                    String stick = pointerStick.get(ev.getPointerId(i));
                    if (stick != null) moveStick(stick, ev.getX(i), ev.getY(i));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (action == MotionEvent.ACTION_CANCEL) {
                    pointerStick.clear(); pointerClick.clear();
                    knobLX = knobLY = knobRX = knobRY = 0f;
                } else {
                    int id = ev.getPointerId(index);
                    String stick = pointerStick.remove(id);
                    pointerClick.remove(id);
                    if (stick != null && !pointerStick.containsValue(stick)) {
                        if (stick.equals("L")) { knobLX = 0f; knobLY = 0f; }
                        else { knobRX = 0f; knobRY = 0f; }
                    }
                }
                break;
            }
        }
        recomputePressed(ev, action, index);
        updateAxes();
        invalidate();
        if (listener != null) {
            listener.onButtonsChanged(PadMapping.maskFor(pressed), new HashSet<>(pressed));
            listener.onAxesChanged(axisLX, axisLY, axisRX, axisRY);
        }
        return true;
    }

    /** Which stick base (if any) a point grabs; generous grab radius. */
    String stickAt(float x, float y) {
        float grab = stickBaseR * 1.35f;
        if (dist2(x, y, leftStickX, leftStickY) <= grab * grab) return "L";
        if (dist2(x, y, rightStickX, rightStickY) <= grab * grab) return "R";
        return null;
    }
    static float dist2(float x, float y, float cx, float cy) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy;
    }

    void moveStick(String stick, float x, float y) {
        float cx = stick.equals("L") ? leftStickX : rightStickX;
        float cy = stick.equals("L") ? leftStickY : rightStickY;
        float dx = x - cx, dy = y - cy;
        float max = stickBaseR - stickKnobR * 0.35f;
        float mag = (float) Math.sqrt(dx * dx + dy * dy);
        if (mag > max && mag > 0f) { dx *= max / mag; dy *= max / mag; }
        if (stick.equals("L")) { knobLX = dx; knobLY = dy; }
        else { knobRX = dx; knobRY = dy; }
    }

    void recomputePressed(MotionEvent ev, int action, int upIndex) {
        pressed.clear();
        pressed.addAll(pointerClick.values());
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            return;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            if (action == MotionEvent.ACTION_POINTER_UP && i == upIndex) continue;
            int id = ev.getPointerId(i);
            if (pointerStick.containsKey(id)) continue; // stick fingers press no buttons
            float x = ev.getX(i), y = ev.getY(i);
            for (Map.Entry<String, RectF> e : rects.entrySet()) {
                if (e.getKey().equals("CENTER")) continue;
                RectF r = e.getValue();
                boolean inside = circleButtons.contains(e.getKey())
                    ? dist2(x, y, r.centerX(), r.centerY()) <= (r.width() / 2f) * (r.width() / 2f)
                    : r.contains(x, y);
                if (inside) pressed.add(e.getKey());
            }
        }
    }

    void updateAxes() {
        float radius = stickBaseR - stickKnobR * 0.35f;
        float[] l = PadMapping.stickValues(knobLX, knobLY, radius);
        float[] r = PadMapping.stickValues(knobRX, knobRY, radius);
        axisLX = l[0]; axisLY = l[1]; axisRX = r[0]; axisRY = r[1];
    }

    /** Release everything (e.g. when leaving the runtime screen). */
    public void releaseAll() {
        pointerStick.clear(); pointerClick.clear(); pressed.clear();
        knobLX = knobLY = knobRX = knobRY = 0f;
        axisLX = axisLY = axisRX = axisRY = 0f;
        invalidate();
        if (listener != null) {
            listener.onButtonsChanged(0, new HashSet<>());
            listener.onAxesChanged(0f, 0f, 0f, 0f);
        }
    }
}
