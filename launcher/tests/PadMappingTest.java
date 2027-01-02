import id.satirr.tekken5native.PadMapping;
import java.util.*;

/**
 * Host test for the DualShock 2 touch-overlay mapping (v0.3).
 * Expected bit order is the DualShock 2 poll order, verified against
 * ps2-web-recomp sio2.cpp (active-low poll bytes) and the runtime JNI
 * contract BTN_* constants. Also checks stick deadzone/clamp behaviour.
 * No Android device needed: PadMapping is pure Java.
 */
public class PadMappingTest {
    static int checks = 0, failures = 0;
    static void check(String name, boolean cond, String detail) {
        checks++;
        System.out.println((cond ? "ok   " : "FAIL ") + name + " :: " + detail);
        if (!cond) failures++;
    }
    static boolean close(float a, float b) { return Math.abs(a - b) < 1e-4f; }

    public static void main(String[] args) {
        // Every DualShock 2 button: name -> code -> single-bit mask.
        Object[][] buttons = {
            {"SELECT", 0}, {"L3", 1}, {"R3", 2}, {"START", 3},
            {"UP", 4}, {"RIGHT", 5}, {"DOWN", 6}, {"LEFT", 7},
            {"L2", 8}, {"R2", 9}, {"L1", 10}, {"R1", 11},
            {"TRIANGLE", 12}, {"CIRCLE", 13}, {"CROSS", 14}, {"SQUARE", 15},
        };
        for (Object[] b : buttons) {
            String name = (String) b[0];
            int code = (Integer) b[1];
            check("code " + name, PadMapping.buttonCode(name) == code,
                  "code=" + PadMapping.buttonCode(name) + " want=" + code);
            int mask = PadMapping.maskFor(Set.of(name));
            check("mask " + name, mask == (1 << code),
                  "mask=0x" + Integer.toHexString(mask) + " want=0x" + Integer.toHexString(1 << code));
        }
        check("unknown button", PadMapping.buttonCode("LP") == -1
              && PadMapping.maskFor(Set.of("LP", "RP", "LK", "RK")) == 0,
              "old LP/RP/LK/RK names map to nothing (overlay uses face symbols)");
        check("empty mask", PadMapping.maskFor(Set.of()) == 0, "mask=0");

        // Multi-touch combinations the user asked for.
        int combo1 = PadMapping.maskFor(Set.of("UP", "SQUARE", "TRIANGLE"));
        check("direction + two face buttons", combo1 == ((1 << 4) | (1 << 15) | (1 << 12)),
              "mask=0x" + Integer.toHexString(combo1));
        int combo2 = PadMapping.maskFor(Set.of("R1", "CIRCLE"));
        check("trigger + face button", combo2 == ((1 << 11) | (1 << 13)),
              "mask=0x" + Integer.toHexString(combo2));
        int combo3 = PadMapping.maskFor(Set.of("L2", "L1", "R1", "R2", "SELECT", "START", "L3", "R3"));
        check("all triggers + select/start + L3/R3",
              combo3 == ((1 << 8) | (1 << 10) | (1 << 11) | (1 << 9)
                      | (1 << 0) | (1 << 3) | (1 << 1) | (1 << 2)),
              "mask=0x" + Integer.toHexString(combo3));
        int all = PadMapping.maskFor(Set.of("SELECT", "L3", "R3", "START", "UP", "RIGHT",
            "DOWN", "LEFT", "L2", "R2", "L1", "R1", "TRIANGLE", "CIRCLE", "CROSS", "SQUARE"));
        check("all 16 buttons", all == 0xFFFF, "mask=0x" + Integer.toHexString(all));
        // Poll bytes as the guest sees them (active-low, sio2.cpp): pressing
        // SQUARE+UP clears bit 7 of byte 2 and bit 4 of byte 1.
        int pressed = PadMapping.maskFor(Set.of("SQUARE", "UP"));
        int raw = (~pressed) & 0xFFFF;
        check("guest poll bytes active-low", (raw & 0xFF) == 0xEF && (raw >> 8) == 0x7F,
              "bytes=" + Integer.toHexString(raw & 0xFF) + "," + Integer.toHexString(raw >> 8));

        // Tekken mapping sanity (documented in Settings, not on overlay).
        check("Tekken Square=LP Triangle=RP Cross=LK Circle=RK",
              PadMapping.BTN_SQUARE == 15 && PadMapping.BTN_TRIANGLE == 12
              && PadMapping.BTN_CROSS == 14 && PadMapping.BTN_CIRCLE == 13, "bits 15/12/14/13");

        // Axis indices per JNI contract.
        check("axis indices LX,LY,RX,RY",
              PadMapping.AXIS_LX == 0 && PadMapping.AXIS_LY == 1
              && PadMapping.AXIS_RX == 2 && PadMapping.AXIS_RY == 3, "0,1,2,3");

        // Stick values: centre, deadzone, full deflection, clamp, diagonal.
        float[] v = PadMapping.stickValues(0f, 0f, 100f);
        check("stick centre", v[0] == 0f && v[1] == 0f, Arrays.toString(v));
        v = PadMapping.stickValues(4f, 0f, 100f); // inside 0.05 ARMSX2 deadzone
        check("stick deadzone", v[0] == 0f && v[1] == 0f, Arrays.toString(v));
        v = PadMapping.stickValues(100f, 0f, 100f);
        check("stick full right", close(v[0], 1f) && v[1] == 0f, Arrays.toString(v));
        v = PadMapping.stickValues(0f, -250f, 100f); // beyond radius clamps
        check("stick full up clamped", v[0] == 0f && close(v[1], -1f), Arrays.toString(v));
        v = PadMapping.stickValues(100f, 100f, 100f); // diagonal magnitude 1
        float mag = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1]);
        check("stick diagonal magnitude 1", close(mag, 1f) && close(v[0], v[1]),
              Arrays.toString(v) + " mag=" + mag);
        v = PadMapping.stickValues(52.5f, 0f, 100f); // (0.525-0.05)/0.95 = 0.5
        check("stick half travel after deadzone rescale", close(v[0], 0.5f), Arrays.toString(v));
        v = PadMapping.stickValues(50f, 50f, 0f); // degenerate radius
        check("stick zero radius safe", v[0] == 0f && v[1] == 0f, Arrays.toString(v));

        // v0.19 Hybrid left pad: analog axes AND D-pad codes together.
        check("hybrid analog out", PadMapping.stickAnalogOut("hybrid"), "hybrid");
        check("hybrid digital out", PadMapping.stickDigitalOut("hybrid"), "hybrid");
        check("analog no digital", !PadMapping.stickDigitalOut("analog"), "analog");
        check("dpad no analog", !PadMapping.stickAnalogOut("dpad"), "dpad");
        int[] hc = PadMapping.stickDigitalCodes("hybrid", true, 0.9f, -0.9f);
        check("hybrid diagonal two dpad codes",
              hc.length == 2 && hc[0] == PadMapping.CODE_DPAD_UP
              && hc[1] == PadMapping.CODE_DPAD_RIGHT, Arrays.toString(hc));
        int[] hv = PadMapping.stickAnalogHalfValues(0.9f, -0.9f);
        check("hybrid analog half values same event",
              hv[0] > 29000 && hv[3] > 29000 && hv[1] == 0 && hv[2] == 0,
              Arrays.toString(hv));
        check("hybrid below threshold no digital",
              PadMapping.stickDigitalCodes("hybrid", true, 0.49f, 0f).length == 0,
              "0.49");
        check("hybrid at threshold digital",
              PadMapping.stickDigitalCodes("hybrid", true, 0.5f, 0f).length == 1,
              "0.5");
        check("hybrid centre nothing",
              PadMapping.stickDigitalCodes("hybrid", true, 0f, 0f).length == 0
              && PadMapping.stickAnalogHalfValues(0f, 0f)[0] == 0, "centre");
        int[] fc = PadMapping.stickDigitalCodes("face", true, 0f, -1f);
        check("face up is Triangle", fc.length == 1
              && fc[0] == PadMapping.CODE_TRIANGLE, Arrays.toString(fc));

        System.out.println("checks=" + checks + " failures=" + failures);
        if (failures > 0) System.exit(1);
    }
}
