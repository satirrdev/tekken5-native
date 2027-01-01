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

    // v0.12 editable layout. In the game (":core" process) the style
    // arrives via intent extras (setControlStyle) because
    // SharedPreferences caches are per-process and would go stale;
    // in the launcher (preview/editor) prefs are read directly.
    ControlLayout.Layout layout = new ControlLayout.Layout();
    int styleSizePct = -1, styleOpacityPct = -1; // -1 = read prefs
    boolean editMode;          // layout editor: drag units, no game input
    boolean editSingle;        // false = drag groups, true = single buttons
    String editSelected;       // unit being edited (for the size slider)
    public interface LayoutEditListener {
        void onLayoutEdited(String serialized);
        void onEditSelectionChanged(String unit, int scalePermille);
    }
    LayoutEditListener editListener;
    int editPointerId = -1;
    String editDragUnit;
    float editGrabDx, editGrabDy; // finger offset from unit centre, px
    int editStartDx, editStartDy; // unit offset at drag start (cancel)

    // Layout (recomputed in layoutControls()).
    final Map<String, RectF> rects = new LinkedHashMap<>();
    final Set<String> circleButtons = new HashSet<>();
    float leftStickX, leftStickY, rightStickX, rightStickY, stickBaseR, stickKnobR;
    float leftBaseR, rightBaseR; // per-stick radius after layout scale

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
    public void setPreviewMode(boolean p) { previewMode = p; reloadLayout(); }
    public void setLayoutEditListener(LayoutEditListener l) { editListener = l; }

    /** Style forwarded from the launcher at Play (intent extras). */
    public void setControlStyle(int sizePct, int opacityPct, String layoutString) {
        styleSizePct = sizePct;
        styleOpacityPct = opacityPct;
        layout = ControlLayout.parse(layoutString);
        invalidate();
    }

    /** Re-read the saved layout from prefs (launcher preview/editor). */
    public void reloadLayout() {
        if (styleSizePct < 0)
            layout = ControlLayout.parse(prefs.getString(ControlLayout.PREF_KEY, ""));
        invalidate();
    }

    public void setEditMode(boolean edit, boolean single) {
        editMode = edit;
        editSingle = single;
        if (edit) releaseAll();
        invalidate();
    }
    public void setEditSingle(boolean single) { editSingle = single; invalidate(); }
    public boolean isEditMode() { return editMode; }
    public String editSelectedUnit() { return editSelected; }
    public String serializedLayout() { return ControlLayout.serialize(layout); }
    public void resetLayout() {
        layout = new ControlLayout.Layout();
        editSelected = null;
        invalidate();
        if (editListener != null) editListener.onLayoutEdited("");
    }
    /** Size slider in the editor: scale of the selected unit. */
    public void setSelectedScale(int scalePermille) {
        if (editSelected == null) return;
        ControlLayout.Unit u = layout.get(editSelected);
        layout.set(editSelected, u.dx, u.dy, scalePermille);
        invalidate();
        if (editListener != null)
            editListener.onLayoutEdited(serializedLayout());
    }
    public int selectedScale() {
        return editSelected == null ? 1000 : layout.get(editSelected).scale;
    }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

    float scale() {
        int pct = styleSizePct >= 0 ? styleSizePct : prefs.getInt("ctl_size", 100);
        float user = Math.max(0.7f, Math.min(1.6f, pct / 100f));
        return user * (previewMode ? 0.66f : 1f);
    }
    int opacityAlpha() {
        int pct = styleOpacityPct >= 0 ? styleOpacityPct
            : prefs.getInt("ctl_opacity", 60);
        return (int) (255 * Math.max(0.15f, Math.min(1f, pct / 100f)));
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
        leftBaseR = rightBaseR = stickBaseR;
        applyLayoutOffsets(w, h);
    }

    /**
     * Apply the editable layout (v0.12) over the default anchors:
     * each element centre moves by its effective per-mille offset
     * (group + single) and its size scales around that centre; a
     * group scale also spreads its members from the group centre.
     * With an empty layout this is an exact no-op, so the default
     * positions are identical to v0.11. Centres are clamped so the
     * element stays inside the view.
     */
    void applyLayoutOffsets(float w, float h) {
        if (!layout.isCustom() || w <= 0 || h <= 0) return;
        // Group centres from the default anchors, before any move.
        Map<String, float[]> groupCentre = new HashMap<>();
        for (String g : ControlLayout.GROUPS) {
            float[] c = defaultGroupCentre(g);
            if (c != null) groupCentre.put(g, c);
        }
        for (Map.Entry<String, RectF> e : rects.entrySet()) {
            String name = e.getKey();
            RectF r = e.getValue();
            int[] eff = ControlLayout.effective(layout, name);
            String group = ControlLayout.groupOf(name);
            ControlLayout.Unit gu = group != null
                ? layout.get(group) : new ControlLayout.Unit();
            float cx = r.centerX(), cy = r.centerY();
            float[] gc = group != null ? groupCentre.get(group) : null;
            if (gc != null && gu.scale != 1000) {
                float gs = gu.scale / 1000f;
                cx = gc[0] + (cx - gc[0]) * gs;
                cy = gc[1] + (cy - gc[1]) * gs;
            }
            cx += eff[0] / 1000f * w;
            cy += eff[1] / 1000f * h;
            float sc = eff[2] / 1000f;
            float hw = r.width() / 2f * sc, hh = r.height() / 2f * sc;
            cx = clampCentre(cx, hw, w);
            cy = clampCentre(cy, hh, h);
            r.set(cx - hw, cy - hh, cx + hw, cy + hh);
        }
        int[] le = ControlLayout.effectiveStick(layout, true);
        int[] re = ControlLayout.effectiveStick(layout, false);
        leftBaseR = stickBaseR * le[2] / 1000f;
        rightBaseR = stickBaseR * re[2] / 1000f;
        leftStickX = clampCentre(leftStickX + le[0] / 1000f * w, leftBaseR, w);
        leftStickY = clampCentre(leftStickY + le[1] / 1000f * h, leftBaseR, h);
        rightStickX = clampCentre(rightStickX + re[0] / 1000f * w, rightBaseR, w);
        rightStickY = clampCentre(rightStickY + re[1] / 1000f * h, rightBaseR, h);
    }
    float clampCentre(float c, float half, float size) {
        float margin = dp(4);
        if (half * 2 + margin * 2 >= size) return size / 2f;
        return Math.max(half + margin, Math.min(size - half - margin, c));
    }
    /** Default centre of a group unit, or null for sticks. */
    float[] defaultGroupCentre(String group) {
        float sx = 0, sy = 0; int n = 0;
        for (Map.Entry<String, RectF> e : rects.entrySet()) {
            if (!group.equals(ControlLayout.groupOf(e.getKey()))) continue;
            if (e.getKey().equals("CENTER")) continue;
            sx += e.getValue().centerX(); sy += e.getValue().centerY(); n++;
        }
        return n == 0 ? null : new float[]{sx / n, sy / n};
    }
    /** Current centre of an editable unit (after layout offsets). */
    float[] unitCentre(String unit) {
        if (unit.equals("LSTICK")) return new float[]{leftStickX, leftStickY};
        if (unit.equals("RSTICK")) return new float[]{rightStickX, rightStickY};
        RectF r = rects.get(unit);
        if (r != null) return new float[]{r.centerX(), r.centerY()};
        return defaultGroupCentre(unit);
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
        int alpha = editMode ? 235 : opacityAlpha();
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
            pressed.contains("L3"), alpha, s, leftBaseR);
        drawStick(c, rightStickX, rightStickY, knobRX, knobRY, "R3",
            pressed.contains("R3"), alpha, s, rightBaseR);
        if (editMode) drawEditGuides(c);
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
                   String clickLabel, boolean clickOn, int alpha, float s,
                   float baseR) {
        fill.setColor(0xFF222226);
        fill.setAlpha(alpha);
        stroke.setAlpha(alpha);
        c.drawCircle(cx, cy, baseR, fill);
        c.drawCircle(cx, cy, baseR, stroke);
        // Crosshair guides inside the base.
        stroke.setAlpha(alpha / 2);
        c.drawLine(cx - baseR * 0.8f, cy, cx + baseR * 0.8f, cy, stroke);
        c.drawLine(cx, cy - baseR * 0.8f, cx, cy + baseR * 0.8f, stroke);
        fill.setColor(clickOn ? ACCENT : 0xFF3A3A40);
        fill.setAlpha(clickOn ? 255 : Math.min(255, alpha + 60));
        stroke.setAlpha(255);
        c.drawCircle(cx + kx, cy + ky, stickKnobR, fill);
        c.drawCircle(cx + kx, cy + ky, stickKnobR, stroke);
        text.setAlpha(200);
        text.setTextSize(dp(10) * s);
        c.drawText(clickLabel, cx, cy + baseR + dp(13) * s, text);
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
        if (editMode) return onEditTouch(ev);
        int action = ev.getActionMasked();
        int index = ev.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = ev.getPointerId(index);
                float x = ev.getX(index), y = ev.getY(index);
                String stick = stickAt(x, y);
                if (stick != null && !pointerStick.containsValue(stick)) {
                    pointerStick.put(id, stick);
                    logStickGrab(stick, x, y);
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
                    int pid = ev.getPointerId(i);
                    String stick = pointerStick.get(pid);
                    if (stick == null) {
                        // v0.16 drag-in grab: a finger that starts
                        // outside the base and slides onto a stick
                        // grabs it (previously only a touch-down
                        // inside the base ever grabbed, so a thumb
                        // landing wide of the left stick and sliding
                        // in moved nothing). One pointer per stick.
                        String at = stickAt(ev.getX(i), ev.getY(i));
                        if (at != null && !pointerStick.containsValue(at)) {
                            pointerStick.put(pid, at);
                            stick = at;
                            logStickGrab(at, ev.getX(i), ev.getY(i));
                        }
                    }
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
        float gl = leftBaseR * 1.6f, gr = rightBaseR * 1.6f;
        if (dist2(x, y, leftStickX, leftStickY) <= gl * gl) return "L";
        if (dist2(x, y, rightStickX, rightStickY) <= gr * gr) return "R";
        return null;
    }
    static float dist2(float x, float y, float cx, float cy) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy;
    }

    private boolean loggedGrabL, loggedGrabR;
    /** v0.16: prove in emulog that a finger actually grabbed each
     *  stick (first grab per stick per view), so COPY LOG separates
     *  "touch never grabbed" from "core/game ignored it". */
    void logStickGrab(String stick, float x, float y) {
        if (previewMode) return;
        if (stick.equals("L")) { if (loggedGrabL) return; loggedGrabL = true; }
        else { if (loggedGrabR) return; loggedGrabR = true; }
        String line = "@@SHELLPAD@@ stick-grab " + stick
            + " x=" + Math.round(x) + " y=" + Math.round(y)
            + " view=" + getWidth() + "x" + getHeight()
            + " leftCentre=" + Math.round(leftStickX) + "," + Math.round(leftStickY)
            + " rightCentre=" + Math.round(rightStickX) + "," + Math.round(rightStickY);
        try { kr.co.iefriends.pcsx2.NativeApp.emulog(line); }
        catch (Throwable ignored) {}
    }

    void moveStick(String stick, float x, float y) {
        float cx = stick.equals("L") ? leftStickX : rightStickX;
        float cy = stick.equals("L") ? leftStickY : rightStickY;
        float dx = x - cx, dy = y - cy;
        float baseR = stick.equals("L") ? leftBaseR : rightBaseR;
        float max = baseR - stickKnobR * 0.35f;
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
        float[] l = PadMapping.stickValues(knobLX, knobLY,
            leftBaseR - stickKnobR * 0.35f);
        float[] r = PadMapping.stickValues(knobRX, knobRY,
            rightBaseR - stickKnobR * 0.35f);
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

    // ---------- Layout editor (v0.12) ----------
    /** Units the editor can drag in the current mode, hit-test order. */
    String[] editUnits() {
        if (!editSingle)
            return new String[]{"SYS", "FACE", "LTRIG", "RTRIG",
                "DPAD", "LSTICK", "RSTICK"};
        return new String[]{"SELECT", "START", "TRIANGLE", "CIRCLE",
            "CROSS", "SQUARE", "L2", "L1", "R1", "R2",
            "DPAD", "LSTICK", "RSTICK"};
    }
    /** Bounding box of a unit (members union, stick base circle). */
    RectF unitBounds(String unit) {
        if (unit.equals("LSTICK"))
            return new RectF(leftStickX - leftBaseR, leftStickY - leftBaseR,
                leftStickX + leftBaseR, leftStickY + leftBaseR);
        if (unit.equals("RSTICK"))
            return new RectF(rightStickX - rightBaseR, rightStickY - rightBaseR,
                rightStickX + rightBaseR, rightStickY + rightBaseR);
        RectF r = rects.get(unit);
        if (r != null) return new RectF(r);
        RectF u = null;
        for (Map.Entry<String, RectF> e : rects.entrySet()) {
            if (!unit.equals(ControlLayout.groupOf(e.getKey()))) continue;
            if (u == null) u = new RectF(e.getValue());
            else u.union(e.getValue());
        }
        return u;
    }
    String unitAt(float x, float y) {
        float minHit = dp(24); // expand small targets to ~48dp
        for (String unit : editUnits()) {
            RectF b = unitBounds(unit);
            if (b == null) continue;
            float ex = Math.max(0, minHit - b.width() / 2f);
            float ey = Math.max(0, minHit - b.height() / 2f);
            if (x >= b.left - ex && x <= b.right + ex
                    && y >= b.top - ey && y <= b.bottom + ey)
                return unit;
        }
        return null;
    }
    boolean onEditTouch(MotionEvent ev) {
        int action = ev.getActionMasked();
        int index = ev.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                float x = ev.getX(index), y = ev.getY(index);
                String unit = unitAt(x, y);
                editPointerId = ev.getPointerId(index);
                editDragUnit = unit;
                if (unit != null) {
                    editSelected = unit;
                    float[] c = unitCentre(unit);
                    editGrabDx = x - c[0];
                    editGrabDy = y - c[1];
                    ControlLayout.Unit u = layout.get(unit);
                    editStartDx = u.dx; editStartDy = u.dy;
                    if (editListener != null)
                        editListener.onEditSelectionChanged(unit, u.scale);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (editDragUnit == null) break;
                for (int i = 0; i < ev.getPointerCount(); i++) {
                    if (ev.getPointerId(i) != editPointerId) continue;
                    float x = ev.getX(i) - editGrabDx;
                    float y = ev.getY(i) - editGrabDy;
                    // Offset is relative to the default anchor: the
                    // current centre minus the stored offset is the
                    // anchor (group composition included for singles
                    // via effective()).
                    float[] c = unitCentre(editDragUnit);
                    int[] eff = editDragUnit.equals("LSTICK")
                            || editDragUnit.equals("RSTICK")
                        ? ControlLayout.effectiveStick(layout,
                            editDragUnit.equals("LSTICK"))
                        : ControlLayout.effective(layout, editDragUnit);
                    float anchorX = c[0] - eff[0] / 1000f * getWidth();
                    float anchorY = c[1] - eff[1] / 1000f * getHeight();
                    ControlLayout.Unit u = layout.get(editDragUnit);
                    // For a single button the group offset is part of
                    // eff; store only this unit's share.
                    int groupDx = eff[0] - u.dx, groupDy = eff[1] - u.dy;
                    int ndx = Math.round((x - anchorX) / getWidth() * 1000f)
                        - groupDx;
                    int ndy = Math.round((y - anchorY) / getHeight() * 1000f)
                        - groupDy;
                    layout.set(editDragUnit, ndx, ndy, u.scale);
                    layoutControls();
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                if (ev.getPointerId(index) == editPointerId) {
                    if (editDragUnit != null) nudgeOutOfPauseZone(editDragUnit);
                    editDragUnit = null;
                    editPointerId = -1;
                    layoutControls();
                    if (editListener != null)
                        editListener.onLayoutEdited(serializedLayout());
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                if (editDragUnit != null) {
                    ControlLayout.Unit u = layout.get(editDragUnit);
                    layout.set(editDragUnit, editStartDx, editStartDy, u.scale);
                }
                editDragUnit = null;
                editPointerId = -1;
                layoutControls();
                break;
            }
        }
        invalidate();
        return true;
    }
    /** The pause button sits top-centre in game; a unit dropped
     *  under it could never be pressed, so push it below the zone. */
    void nudgeOutOfPauseZone(String unit) {
        RectF b = unitBounds(unit);
        if (b == null) return;
        float zoneHalfW = dp(34), zoneBottom = dp(62);
        float cx = getWidth() / 2f;
        if (b.bottom > 0 && b.top < zoneBottom
                && b.right > cx - zoneHalfW && b.left < cx + zoneHalfW) {
            ControlLayout.Unit u = layout.get(unit);
            int push = Math.round((zoneBottom - b.top) / getHeight() * 1000f) + 4;
            layout.set(unit, u.dx, u.dy + push, u.scale);
        }
    }
    void drawEditGuides(Canvas c) {
        Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
        guide.setStyle(Paint.Style.STROKE);
        guide.setStrokeWidth(dp(2));
        // Ghost of the in-game pause button zone.
        guide.setColor(0x88FFFFFF);
        float cx = getWidth() / 2f;
        c.drawRect(cx - dp(28), dp(10), cx + dp(28), dp(54), guide);
        text.setAlpha(220);
        text.setTextSize(dp(10));
        c.drawText("Pause", cx, dp(68), text);
        for (String unit : editUnits()) {
            RectF b = unitBounds(unit);
            if (b == null) continue;
            boolean sel = unit.equals(editSelected);
            guide.setColor(sel ? ACCENT : 0x99FFFFFF);
            guide.setStrokeWidth(sel ? dp(3) : dp(1));
            RectF box = new RectF(b);
            box.inset(-dp(4), -dp(4));
            c.drawRoundRect(box, dp(8), dp(8), guide);
            text.setAlpha(255);
            text.setTextSize(dp(10));
            c.drawText(unit, box.centerX(), box.top - dp(4), text);
        }
    }
}
