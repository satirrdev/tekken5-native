package id.satirr.tekken5native;

import android.content.Context;
import java.io.File;

/**
 * Shell-side facts about the ARMSX2 core packaged in this APK (v0.9).
 *
 * The core is the real ARMSX2 emulation engine: libemucore.so plus
 * its activity com.armsx2.Main, which runs in the ":core" process
 * behind our launcher (see ShellContract). Our launcher process
 * never loads the native library itself; it only checks that the
 * library is packaged, prepares the ISO/BIOS files, and starts the
 * core activity in shell mode. Input from our touch overlay is
 * forwarded inside the core process by CorePadInput.
 *
 * The setting codes below are the shell's own encoding for the
 * Settings screen and Diagnostics labels (PerfStats); the values
 * actually sent to the core are translated in MainActivity.onPlay
 * via ShellContract extras.
 */
public final class Armsx2Core {
    private Armsx2Core() {}

    /** Native core library packaged in lib/arm64-v8a/. */
    public static final String CORE_LIBRARY_FILE = "libemucore.so";

    /** True when the ARMSX2 core library is packaged in this APK. */
    public static boolean coreInstalled(Context ctx) {
        try {
            String dir = ctx.getApplicationInfo().nativeLibraryDir;
            return dir != null && new File(dir, CORE_LIBRARY_FILE).isFile();
        } catch (Exception e) {
            return false;
        }
    }

    public static String statusText(Context ctx) {
        return coreInstalled(ctx)
            ? "ARMSX2 core installed (libemucore.so, runs in the :core process)"
            : "ARMSX2 core library (libemucore.so) is missing from this APK";
    }

    // Button codes (DualShock 2 order) for the overlay mask; the
    // core receives KeyEvent codes via CorePadInput instead.
    // Tekken: LP=SQUARE, RP=TRIANGLE, LK=CROSS, RK=CIRCLE.
    public static final int BTN_SELECT = 0, BTN_L3 = 1, BTN_R3 = 2, BTN_START = 3;
    public static final int BTN_UP = 4, BTN_RIGHT = 5, BTN_DOWN = 6, BTN_LEFT = 7;
    public static final int BTN_L2 = 8, BTN_R2 = 9, BTN_L1 = 10, BTN_R1 = 11;
    public static final int BTN_TRIANGLE = 12, BTN_CIRCLE = 13, BTN_CROSS = 14, BTN_SQUARE = 15;

    // Axis indices: 0=LX, 1=LY, 2=RX, 3=RY, values -1.0..1.0.
    public static final int AXIS_LX = 0, AXIS_LY = 1, AXIS_RX = 2, AXIS_RY = 3;

    // Legacy shell setting codes (Diagnostics labels only; frame skip
    // and performance mode have no equivalent in the ARMSX2 core and
    // are no longer offered in Settings).
    public static final int FRAME_SKIP_OFF = 0;
    public static final int FRAME_SKIP_AUTO = 1;
    public static final int FRAME_SKIP_1 = 2;
    public static final int FRAME_SKIP_2 = 3;
    public static final int PERF_BALANCED = 0;
    public static final int PERF_FAST = 1;

    // Renderer choices offered in Settings, mapped to the core's
    // "auto"/"vulkan"/"opengl" renderer setting at Play.
    public static final int RENDERER_AUTO = 0;
    public static final int RENDERER_VULKAN = 1;
    public static final int RENDERER_OPENGL = 2;
    public static final int INTERNAL_AUTO = 0;
    public static final int INTERNAL_HALF = 1;  // 0.5x
    public static final int INTERNAL_FULL = 2;  // 1x

    // EE cycle scale percent offered in Settings (100 = neutral),
    // mapped to the core's EECycleRate steps at Play.
    public static final int EE_CYCLE_100 = 100;
    public static final int EE_CYCLE_75 = 75;
    public static final int EE_CYCLE_50 = 50;
}
