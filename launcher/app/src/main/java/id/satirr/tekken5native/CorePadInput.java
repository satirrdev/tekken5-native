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
    private boolean loggedFirstPress;
    // Last-input status for Diagnostics (read via ShellMode log).
    public static volatile String lastInput = "none yet";
    public static volatile long inputEvents = 0;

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
        int[] next = {
            half(lx), half(-lx), half(ly), half(-ly),
            half(rx), half(-rx), half(ry), half(-ry),
        };
        for (int i = 0; i < next.length; i++) {
            if (next[i] == prevAxes[i]) continue;
            prevAxes[i] = next[i];
            try {
                com.armsx2.ui.touch.TouchControls.INSTANCE
                    .shellPadSet(AXIS_CODES[i], next[i] > 0, next[i]);
            } catch (Throwable t) {
                Log.w("Tekken5Native", "pad axis write failed: code="
                    + AXIS_CODES[i] + " value=" + next[i], t);
                try {
                    NativeApp.emulog("@@SHELLPAD@@ axis-write-failed code="
                        + AXIS_CODES[i] + " value=" + next[i] + " err=" + t);
                } catch (Throwable ignored) {}
            }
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
