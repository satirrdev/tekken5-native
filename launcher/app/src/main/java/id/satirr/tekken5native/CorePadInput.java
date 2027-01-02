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
    private final Set<String> loggedHybridKeys = new HashSet<>();
    private boolean loggedFirstPress;
    // v0.16: first-axis is logged per stick+mode+code, not once
    // per stick - the user reported the left stick still dead in
    // v0.15 and a single early line could not prove which
    // directions/codes ever reached the core.
    private final Set<String> loggedAxisKeys = new HashSet<>();
    // v0.19: one left pad only (no separate D-pad, no right
    // stick). Default Hybrid (user instruction 2 Jan): true
    // analog axes AND D-pad translation together, because the
    // Tekken 5 fight reads D-pad while Starblade reads analog -
    // proven on a real PS2 emulator by the user. Analog / D-Pad /
    // Face Buttons remain selectable in Settings.
    private String leftMode = "hybrid";
    // Last-input status for Diagnostics (read via ShellMode log).
    public static volatile String lastInput = "none yet";
    public static volatile String lastAxes = "LX 0.00 LY 0.00 RX 0.00 RY 0.00";
    public static volatile String peakAxes = "LX 0.00 LY 0.00 RX 0.00 RY 0.00";
    private float peakLX, peakLY, peakRX, peakRY;
    public static volatile String stickModes = "left=hybrid";
    public static volatile long inputEvents = 0;

    /** Right argument kept for call-site compatibility; there is
     *  no right stick since v0.19 and it is ignored. */
    public void setStickModes(String left, String right) {
        String l = normMode(left, "hybrid");
        if (!l.equals(leftMode)) {
            releaseStick(true);
            leftMode = l;
            loggedAxisKeys.clear();
            loggedHybridKeys.clear();
        }
        stickModes = "left=" + leftMode;
    }
    private static String normMode(String m, String def) {
        return ("hybrid".equals(m) || "analog".equals(m)
            || "dpad".equals(m) || "face".equals(m)) ? m : def;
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
    }

    private void processStick(boolean left, float x, float y) {
        // v0.19 owners are split analog vs digital
        // ("shell-stick-l" / "shell-stick-l-dig") so neither side
        // can release or de-dupe-swallow the other, and both stay
        // separate from overlay buttons ("shell-touch"): holding
        // a face button + left pad, or releasing one, never
        // touches the other.
        String mode = leftMode;
        String analogOwner = "shell-stick-l";
        String digitalOwner = "shell-stick-l-dig";
        if (PadMapping.stickAnalogOut(mode)) {
            int[] vals = PadMapping.stickAnalogHalfValues(x, y);
            for (int i = 0; i < 4; i++) {
                // v0.16 re-emit: send every half-axis on every touch
                // event, not only on change. A first emit dropped
                // natively (VM/pad not ready, pad re-init) was
                // swallowed by the merge-layer de-dupe and a held
                // stick then never landed - the left-stick-dead
                // class. shellPadSetOwner forces past the de-dupe.
                prevAxes[i] = vals[i];
                sendAxis(analogOwner, AXIS_CODES[i], vals[i], left, mode, x, y);
            }
        } else {
            for (int i = 0; i < 4; i++) {
                if (prevAxes[i] != 0) {
                    prevAxes[i] = 0;
                    sendAxis(analogOwner, AXIS_CODES[i], 0, left, mode, x, y);
                }
            }
        }
        if (!PadMapping.stickDigitalOut(mode)) {
            releaseDigital(left, digitalOwner);
            return;
        }
        // ARMSX2 threshold 0.5 per direction (PadMapping);
        // diagonals emit two codes at once. Hybrid reaches here
        // with the analog axes above already sent in the same
        // event - that simultaneity is the whole point.
        Set<Integer> next = new HashSet<>();
        for (int code : PadMapping.stickDigitalCodes(mode, left, x, y))
            next.add(code);
        for (int code : prevDigitalL)
            if (!next.contains(code))
                sendDigital(digitalOwner, code, false, left, mode, x, y);
        // v0.16 re-emit held digital codes on every touch event
        // (see analog branch): a dropped first press must not be
        // de-duped away for the whole hold.
        for (int code : next) {
            sendDigital(digitalOwner, code, true, left, mode, x, y);
            if ("hybrid".equals(mode)) noteHybrid(code, x, y);
        }
        prevDigitalL.clear(); prevDigitalL.addAll(next);
    }

    /** v0.19 proof line: analog axis and digital code left in the
     *  same touch event, once per digital code. */
    private void noteHybrid(int digitalCode, float x, float y) {
        if (!loggedHybridKeys.add("hybrid:" + digitalCode)) return;
        int[] vals = PadMapping.stickAnalogHalfValues(x, y);
        int analogCode = -1, analogValue = 0;
        for (int i = 0; i < 4; i++)
            if (vals[i] > analogValue) { analogValue = vals[i]; analogCode = AXIS_CODES[i]; }
        String line = "@@SHELLPAD@@ hybrid L analogCode=" + analogCode
            + " analogValue=" + analogValue
            + " digitalCode=" + digitalCode
            + String.format(java.util.Locale.US, " x=%.2f y=%.2f", x, y)
            + " hasActiveVM=" + NativeApp.hasActiveVM();
        Log.i("Tekken5Native", line);
        try { NativeApp.emulog(line); } catch (Throwable ignored) {}
    }

    private void releaseDigital(boolean left, String owner) {
        for (int code : prevDigitalL)
            sendDigital(owner, code, false, left, leftMode, 0f, 0f);
        prevDigitalL.clear();
    }

    private void releaseStick(boolean left) {
        for (int i = 0; i < 4; i++) {
            if (prevAxes[i] != 0) {
                prevAxes[i] = 0;
                sendAxis("shell-stick-l", AXIS_CODES[i], 0, left,
                    "release", 0f, 0f);
            }
        }
        releaseDigital(left, "shell-stick-l-dig");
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
                lastInput = (left ? "Left pad" : "Left pad") + " " + mode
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
        lastInput = (left ? "Left pad" : "Left pad") + " " + mode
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
