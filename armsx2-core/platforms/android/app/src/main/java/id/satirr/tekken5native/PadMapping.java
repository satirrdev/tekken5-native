package id.satirr.tekken5native;

import java.util.Set;

/**
 * Pure DualShock 2 pad mapping for the touch overlay (v0.3). No Android
 * dependencies, so the host test (launcher/tests/PadMappingTest.java) can
 * verify every bit without a device.
 *
 * Button codes are the DualShock 2 poll order and match the runtime JNI
 * contract (Armsx2Core.BTN_* and runtime-arm64/JNI-CONTRACT.md) exactly:
 *   0 SELECT, 1 L3, 2 R3, 3 START,
 *   4 UP, 5 RIGHT, 6 DOWN, 7 LEFT,
 *   8 L2, 9 R2, 10 L1, 11 R1,
 *   12 TRIANGLE, 13 CIRCLE, 14 CROSS, 15 SQUARE.
 * The core receives this mask order unchanged from the shell.
 * active-low as two poll bytes (~buttons low byte, then high byte), which
 * is the real DualShock 2 byte order (SELECT/L3/R3/START/UP/RIGHT/DOWN/
 * LEFT, then L2/R2/L1/R1/TRIANGLE/CIRCLE/CROSS/SQUARE), and its pressure
 * byte order uses the same bit numbers. Tekken mapping: SQUARE = LP,
 * TRIANGLE = RP, CROSS = LK, CIRCLE = RK.
 *
 * Axis indices follow the core contract: 0 = LX, 1 = LY, 2 = RX, 3 = RY,
 * values -1.0..1.0 (right/down positive). The ARMSX2 core maps these
 * to its pad axes; the shell keeps this documented order.
 */
public final class PadMapping {
    private PadMapping() {}

    public static final int BTN_SELECT = 0, BTN_L3 = 1, BTN_R3 = 2, BTN_START = 3;
    public static final int BTN_UP = 4, BTN_RIGHT = 5, BTN_DOWN = 6, BTN_LEFT = 7;
    public static final int BTN_L2 = 8, BTN_R2 = 9, BTN_L1 = 10, BTN_R1 = 11;
    public static final int BTN_TRIANGLE = 12, BTN_CIRCLE = 13, BTN_CROSS = 14, BTN_SQUARE = 15;

    public static final int AXIS_LX = 0, AXIS_LY = 1, AXIS_RX = 2, AXIS_RY = 3;

    /** Radial deadzone: ARMSX2 pad default (ControllerMappings
     *  stickDeadzone default 0.05), v0.15. */
    public static final float DEADZONE = 0.05f;

    /** Button name (overlay element) -> BTN_* code, or -1 when unknown. */
    public static int buttonCode(String name) {
        switch (name) {
            case "SELECT": return BTN_SELECT;
            case "L3": return BTN_L3;
            case "R3": return BTN_R3;
            case "START": return BTN_START;
            case "UP": return BTN_UP;
            case "RIGHT": return BTN_RIGHT;
            case "DOWN": return BTN_DOWN;
            case "LEFT": return BTN_LEFT;
            case "L2": return BTN_L2;
            case "R2": return BTN_R2;
            case "L1": return BTN_L1;
            case "R1": return BTN_R1;
            case "TRIANGLE": return BTN_TRIANGLE;
            case "CIRCLE": return BTN_CIRCLE;
            case "CROSS": return BTN_CROSS;
            case "SQUARE": return BTN_SQUARE;
            default: return -1;
        }
    }

    /** Pressed button names -> 16-bit DualShock 2 mask (bit = BTN_* code). */
    public static int maskFor(Set<String> names) {
        int mask = 0;
        for (String name : names) {
            int code = buttonCode(name);
            if (code >= 0) mask |= 1 << code;
        }
        return mask;
    }

    /**
     * Stick offset in pixels -> axis values {x, y} in -1.0..1.0.
     * Magnitude is clamped to the stick radius, the radial deadzone is
     * removed and the remaining travel rescaled to full range, so a small
     * resting offset reads exactly 0 and full deflection reads exactly 1.
     */
    public static float[] stickValues(float dx, float dy, float radius) {
        if (radius <= 0f) return new float[]{0f, 0f};
        float x = dx / radius, y = dy / radius;
        float mag = (float) Math.sqrt(x * x + y * y);
        if (mag <= DEADZONE) return new float[]{0f, 0f};
        float scaled = Math.min(1f, (mag - DEADZONE) / (1f - DEADZONE));
        float k = scaled / mag;
        return new float[]{clamp(x * k), clamp(y * k)};
    }

    static float clamp(float v) {
        return v < -1f ? -1f : v > 1f ? 1f : v;
    }
}
