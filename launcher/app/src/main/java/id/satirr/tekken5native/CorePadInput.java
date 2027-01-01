package id.satirr.tekken5native;

import android.util.Log;
import android.view.KeyEvent;
import java.util.HashSet;
import java.util.Set;
import kr.co.iefriends.pcsx2.NativeApp;

/**
 * Forwards our DualShock 2 touch overlay (TouchControlsView) into the
 * ARMSX2 core's real pad input: NativeApp.setPadButtonForPort, the
 * same JNI entry the core's own touch controls end at
 * (TouchControls.outputs -> setPadButtonForPort).
 *
 * Button codes are the Android KeyEvent codes the core maps to the
 * DualShock 2 (see com.armsx2.ui.touch.TouchButtonId):
 *   Triangle=KEYCODE_BUTTON_Y(100), Circle=KEYCODE_BUTTON_B(97),
 *   Cross=KEYCODE_BUTTON_A(96), Square=KEYCODE_BUTTON_X(99),
 *   L1/L2/R1/R2=102/104/103/105, Start=108, Select=109,
 *   L3=106, R3=107, D-pad=19/20/21/22.
 * Analog sticks use the core's half-axis codes (TouchControlsOverlay
 * StickCodes): left stick up/right/down/left = 110/111/112/113,
 * right stick = 120/121/122/123, each 0..32767.
 * A full digital press is range 32767 (the core's full-press value;
 * range 0 with pressed=false is the release).
 *
 * Only changed outputs are sent, so holding a button does not spam
 * the JNI bridge on every touch move event.
 *
 * v0.12: writes go through the core's merge layer
 * (TouchControls.shellPadSet -> PadOutputs, owner "shell-touch")
 * instead of raw JNI, so another source releasing a button (the
 * boot-hold, a physical pad) can never release one this overlay
 * is holding. Failures are logged, never swallowed silently: the
 * v0.11 overlay "did not work" on the user's phone with no trace
 * anywhere, because the shell also never forced Pad1 to
 * DualShock2 (see ShellMode.applyNativeDefaults).
 */
public final class CorePadInput implements TouchControlsView.Listener {
    private static final int PORT = 0; // Player 1
    private static final int FULL = 32767;

    private final Set<String> prevPressed = new HashSet<>();
    private final int[] prevAxes = new int[8]; // LX+,LX-,LY+,LY-,RX+,RX-,RY+,RY-
    private final Set<Integer> prevDigitalL = new HashSet<>();
    private final Set<Integer> prevDigitalR = new HashSet<>();
    private boolean loggedFirstPress;
    // v0.16: first-axis is logged per stick+mode+code, not once
    // per stick - the user reported the left stick still dead in
    // v0.15 and a single early line could not prove which
    // directions/codes ever reached the core.
    private final Set<String> loggedAxisKeys = new HashSet<>();
    // v0.15 ARMSX2 stick modes; v0.16 default is pure Analog on
    // both sticks (user instruction), with D-Pad / Face Buttons
    // still selectable in Settings. Tekken 5 may ignore pure
    // analog for movement - the Settings note says so.
    private String leftMode = "analog";
    private String rightMode = "analog";
    // Last-input status for Diagnostics (read via ShellMode log).
    public static volatile String lastInput = "none yet";
    public static volatile String lastAxes = "LX 0.00 LY 0.00 RX 0.00 RY 0.00";
    public static volatile String peakAxes = "LX 0.00 LY 0.00 RX 0.00 RY 0.00";
    private float peakLX, peakLY, peakRX, peakRY;
    public static volatile String stickModes = "left=analog right=analog";
    public static volatile long inputEvents = 0;

    public void setStickModes(String left, String right) {
        String l = normMode(left, "analog");
        String r = normMode(right, "analog");
        if (!l.equals(leftMode) || !r.equals(rightMode)) {
            releaseStick(true); releaseStick(false);
            leftMode = l; rightMode = r;
            loggedAxisKeys.clear();
        }
        stickModes = "left=" + leftMode + " right=" + rightMode;
    }
    private static String normMode(String m, String def) {
        return ("analog".equals(m) || "dpad".equals(m) || "face".equals(m)) ? m : def;
    }

    /** Overlay element name -> core pad code, or -1 when unknown. */
    static int coreCode(String name) {
        switch (name) {
            case "TRIANGLE": return KeyEvent.KEYCODE_BUTTON_Y;
            case "CIRCLE":   return KeyEvent.KEYCODE_BUTTON_B;
            case "CROSS":    return KeyEvent.KEYCODE_BUTTON_A;
            case "SQUARE":   return KeyEvent.KEYCODE_BUTTON_X;
            case "L1": return KeyEvent.KEYCODE_BUTTON_L1;
            case "R1": return KeyEvent.KEYCODE_BUTTON_R1;
            case "L2": return KeyEvent.KEYCODE_BUTTON_L2;
            case "R2": return KeyEvent.KEYCODE_BUTTON_R2;
            case "START":  return KeyEvent.KEYCODE_BUTTON_START;
            case "SELECT": return KeyEvent.KEYCODE_BUTTON_SELECT;
            case "L3": return KeyEvent.KEYCODE_BUTTON_THUMBL;
            case "R3": return KeyEvent.KEYCODE_BUTTON_THUMBR;
            case "UP":    return KeyEvent.KEYCODE_DPAD_UP;
            case "DOWN":  return KeyEvent.KEYCODE_DPAD_DOWN;
            case "LEFT":  return KeyEvent.KEYCODE_DPAD_LEFT;
            case "RIGHT": return KeyEvent.KEYCODE_DPAD_RIGHT;
            default: return -1;
        }
    }

    // Half-axis codes: [LX+, LX-, LY+, LY-, RX+, RX-, RY+, RY-].
    private static final int[] AXIS_CODES = {111, 113, 112, 110, 121, 123, 122, 120};

    @Override public void onButtonsChanged(int mask, Set<String> pressed) {
        for (String name : pressed) {
            if (!prevPressed.contains(name)) send(name, true);
        }
        for (String name : prevPressed) {
            if (!pressed.contains(name)) send(name, false);
        }
        prevPressed.clear();
        prevPressed.addAll(pressed);
    }

    private void send(String name, boolean down) {
        int code = coreCode(name);
        if (code < 0) return;
        inputEvents++;
        lastInput = name + (down ? " down" : " up")
            + " (code " + code + ", port " + PORT + ")";
        try {
            com.armsx2.ui.touch.TouchControls.INSTANCE
                .shellPadSet(code, down, down ? FULL : 0);
            if (down && !loggedFirstPress) {
                loggedFirstPress = true;
                // v0.13: emulog, not only logcat — the user sends
                // COPY LOG (emulog), never logcat, so every stage
                // of the pad path must land there (@@SHELLPAD@@).
                String line = "@@SHELLPAD@@ first-press " + name
                    + " code=" + code + " port=" + PORT
                    + " hasActiveVM=" + NativeApp.hasActiveVM()
                    + " events=" + inputEvents;
                Log.i("Tekken5Native", line);
                try { NativeApp.emulog(line); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            // Never silent again: a failed pad write must leave a
            // trace in the core log / Diagnostics.
            Log.w("Tekken5Native", "pad write failed: " + name
                + " code=" + code + " down=" + down, t);
            try {
                NativeApp.emulog("@@SHELLPAD@@ write-failed " + name
                    + " code=" + code + " down=" + down + " err=" + t);
            } catch (Throwable ignored) {}
        }
    }

    @Override public void onAxesChanged(float lx, float ly, float rx, float ry) {
        lastAxes = String.format(java.util.Locale.US,
            "LX %.2f LY %.2f RX %.2f RY %.2f", lx, ly, rx, ry);
        peakLX = Math.max(peakLX, Math.abs(lx));
        peakLY = Math.max(peakLY, Math.abs(ly));
        peakRX = Math.max(peakRX, Math.abs(rx));
        peakRY = Math.max(peakRY, Math.abs(ry));
        peakAxes = String.format(java.util.Locale.US,
            "LX %.2f LY %.2f RX %.2f RY %.2f", peakLX, peakLY, peakRX, peakRY);
        processStick(true, lx, ly);
        processStick(false, rx, ry);
    }

    private void processStick(boolean left, float x, float y) {
        String mode = left ? leftMode : rightMode;
        String owner = left ? "shell-stick-l" : "shell-stick-r";
        int base = left ? 0 : 4;
        if ("analog".equals(mode)) {
            releaseDigital(left, owner);
            int[] vals = {half(x), half(-x), half(y), half(-y)};
            for (int i = 0; i < 4; i++) {
                // v0.16 re-emit: send every half-axis on every touch
                // event, not only on change. A first emit dropped
                // natively (VM/pad not ready, pad re-init) was
                // swallowed by the merge-layer de-dupe and a held
                // stick then never landed - the left-stick-dead
                // class. shellPadSetOwner forces past the de-dupe.
                prevAxes[base + i] = vals[i];
                sendAxis(owner, AXIS_CODES[base + i], vals[i], left, mode, x, y);
            }
            return;
        }
        // Digital modes: release any analog half-axis first.
        for (int i = 0; i < 4; i++) {
            if (prevAxes[base + i] != 0) {
                prevAxes[base + i] = 0;
                sendAxis(owner, AXIS_CODES[base + i], 0, left, mode, x, y);
            }
        }
        // ARMSX2 STICK_DIGITAL_THRESHOLD = 0.5 per direction;
        // diagonals emit two codes at once.
        Set<Integer> next = new HashSet<>();
        boolean face = "face".equals(mode);
        if (y <= -0.5f) next.add(face ? KeyEvent.KEYCODE_BUTTON_Y : KeyEvent.KEYCODE_DPAD_UP);
        if (y >= 0.5f) next.add(face ? KeyEvent.KEYCODE_BUTTON_A : KeyEvent.KEYCODE_DPAD_DOWN);
        if (x <= -0.5f) next.add(face ? KeyEvent.KEYCODE_BUTTON_X : KeyEvent.KEYCODE_DPAD_LEFT);
        if (x >= 0.5f) next.add(face ? KeyEvent.KEYCODE_BUTTON_B : KeyEvent.KEYCODE_DPAD_RIGHT);
        Set<Integer> prev = left ? prevDigitalL : prevDigitalR;
        for (int code : prev) if (!next.contains(code)) sendDigital(owner, code, false, left, mode, x, y);
        // v0.16 re-emit held digital codes on every touch event
        // (see analog branch): a dropped first press must not be
        // de-duped away for the whole hold.
        for (int code : next) sendDigital(owner, code, true, left, mode, x, y);
        prev.clear(); prev.addAll(next);
    }

    private void releaseDigital(boolean left, String owner) {
        Set<Integer> prev = left ? prevDigitalL : prevDigitalR;
        for (int code : prev) sendDigital(owner, code, false, left, "analog", 0f, 0f);
        prev.clear();
    }

    private void releaseStick(boolean left) {
        String owner = left ? "shell-stick-l" : "shell-stick-r";
        int base = left ? 0 : 4;
        for (int i = 0; i < 4; i++) {
            if (prevAxes[base + i] != 0) {
                prevAxes[base + i] = 0;
                sendAxis(owner, AXIS_CODES[base + i], 0, left, "release", 0f, 0f);
            }
        }
        releaseDigital(left, owner);
    }

    private void noteFirstAxis(boolean left, String mode, int code, int value, float x, float y) {
        if (value <= 0) return;
        String key = (left ? "L" : "R") + ":" + mode + ":" + code;
        if (!loggedAxisKeys.add(key)) return;
        String line = "@@SHELLPAD@@ first-axis " + (left ? "L" : "R")
            + " mode=" + mode + " code=" + code + " value=" + value
            + String.format(java.util.Locale.US, " x=%.2f y=%.2f", x, y)
            + " hasActiveVM=" + NativeApp.hasActiveVM();
        Log.i("Tekken5Native", line);
        try { NativeApp.emulog(line); } catch (Throwable ignored) {}
    }

    private void sendAxis(String owner, int code, int value, boolean left, String mode, float x, float y) {
        try {
            com.armsx2.ui.touch.TouchControls.INSTANCE
                .shellPadSetOwner(owner, code, value > 0, value);
            if (value > 0) {
                lastInput = (left ? "Left stick" : "Right stick") + " " + mode
                    + " code " + code + " value " + value;
                noteFirstAxis(left, mode, code, value, x, y);
            }
        } catch (Throwable t) {
            Log.w("Tekken5Native", "pad axis write failed: code=" + code + " value=" + value, t);
            try { NativeApp.emulog("@@SHELLPAD@@ axis-write-failed code=" + code + " value=" + value + " err=" + t); }
            catch (Throwable ignored) {}
        }
    }

    private void sendDigital(String owner, int code, boolean down, boolean left, String mode, float x, float y) {
        inputEvents++;
        lastInput = (left ? "Left stick" : "Right stick") + " " + mode
            + " code " + code + (down ? " down" : " up");
        try {
            com.armsx2.ui.touch.TouchControls.INSTANCE
                .shellPadSetOwner(owner, code, down, down ? FULL : 0);
            if (down) noteFirstAxis(left, mode, code, FULL, x, y);
        } catch (Throwable t) {
            Log.w("Tekken5Native", "pad stick write failed: code=" + code + " down=" + down, t);
            try { NativeApp.emulog("@@SHELLPAD@@ stick-write-failed code=" + code + " down=" + down + " err=" + t); }
            catch (Throwable ignored) {}
        }
    }

    private static int half(float v) {
        if (v <= 0f) return 0;
        return Math.min(FULL, Math.round(v * FULL));
    }

    /** Release every button and axis (leaving the game / pause menu). */
    public void releaseAll() {
        onButtonsChanged(0, new HashSet<>());
        onAxesChanged(0f, 0f, 0f, 0f);
    }
}
