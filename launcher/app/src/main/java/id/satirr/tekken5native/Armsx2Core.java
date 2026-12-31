package id.satirr.tekken5native;

import android.view.Surface;

/**
 * Shell-to-core interface for the ARMSX2 core (stage 8, v0.8).
 *
 * User decision 31 Dec 2026: the previous in-house engine is thrown
 * away and must not be packaged in the v0.8 APK. This launcher is a
 * shell only: PES6-style home, DualShock 2 touch overlay, Settings
 * and Diagnostics in English, ISO import slot (no verification) and
 * BIOS import slot. Emulation is the ARMSX2 core's job, integrated
 * by a separate worker against launcher/ARMSX2-CORE-CONTRACT.md.
 *
 * Until that worker proves a core build, LOADED is false, Play
 * shows the honest "core not installed in this shell build" state,
 * and nothing here claims the game runs. There is no fallback to
 * the old engine.
 *
 * Core library slot: libarmsx2core.so in lib/arm64-v8a/ (see
 * build-apk.sh TEKKEN5_CORE_SO). If the integration worker ships a
 * differently named library, change CORE_LIBRARY here and the
 * packaging name in build-apk.sh together; the JNI symbol names
 * below are the contract.
 */
public final class Armsx2Core {
    private Armsx2Core() {}

    public static final String CORE_LIBRARY = "armsx2core";
    public static final boolean LOADED;
    public static final String LOAD_ERROR;
    static {
        boolean ok = false;
        String err = null;
        try {
            System.loadLibrary(CORE_LIBRARY);
            ok = true;
        } catch (Throwable t) {
            err = String.valueOf(t);
        }
        LOADED = ok;
        LOAD_ERROR = err;
    }

    // Status codes (nativeStatus / nativeInit return value).
    public static final int STATUS_UNINITIALIZED = 0;
    public static final int STATUS_WAITING_ISO = 1;
    public static final int STATUS_WAITING_BIOS = 2;
    public static final int STATUS_ERROR = 3;
    public static final int STATUS_GENERATING = 4;
    public static final int STATUS_READY = 5;
    public static final int STATUS_RUNNING = 6;
    public static final int STATUS_PAUSED = 7;

    // Button codes (nativeKey) - DualShock 2 order.
    // Tekken: LP=SQUARE, RP=TRIANGLE, LK=CROSS, RK=CIRCLE.
    public static final int BTN_SELECT = 0, BTN_L3 = 1, BTN_R3 = 2, BTN_START = 3;
    public static final int BTN_UP = 4, BTN_RIGHT = 5, BTN_DOWN = 6, BTN_LEFT = 7;
    public static final int BTN_L2 = 8, BTN_R2 = 9, BTN_L1 = 10, BTN_R1 = 11;
    public static final int BTN_TRIANGLE = 12, BTN_CIRCLE = 13, BTN_CROSS = 14, BTN_SQUARE = 15;

    // Axis indices (nativeAxis): 0=LX, 1=LY, 2=RX, 3=RY,
    // values -1.0..1.0 (right/down positive).
    public static final int AXIS_LX = 0, AXIS_LY = 1, AXIS_RX = 2, AXIS_RY = 3;

    // Performance settings forwarded to the core.
    public static final int FRAME_SKIP_OFF = 0;
    public static final int FRAME_SKIP_AUTO = 1;
    public static final int FRAME_SKIP_1 = 2;
    public static final int FRAME_SKIP_2 = 3;
    public static final int PERF_BALANCED = 0;
    public static final int PERF_FAST = 1;

    // Graphics settings forwarded to the core. The core maps these
    // to its own renderer choices (PCSX2-family: Vulkan/OpenGL).
    public static final int RENDERER_AUTO = 0;
    public static final int RENDERER_VULKAN = 1;
    public static final int RENDERER_OPENGL = 2;
    public static final int INTERNAL_AUTO = 0;
    public static final int INTERNAL_HALF = 1;  // 0.5x
    public static final int INTERNAL_FULL = 2;  // 1x

    // EE cycle scale percent forwarded to the core (100 = neutral).
    public static final int EE_CYCLE_100 = 100;
    public static final int EE_CYCLE_75 = 75;
    public static final int EE_CYCLE_50 = 50;

    /**
     * Start the core. isoPath/biosPath are the user's imported files
     * (null/empty when not imported; the shell never verifies them).
     * settingsJson keys: language, video (ntsc60|480p|pal50),
     * cacheDir, cacheKey, region, serial, bootFile, volume,
     * frameSkip (off|auto|1|2), performanceMode (balanced|fast),
     * renderer (auto|vulkan|opengl), internalResolution
     * (auto|0.5x|1x), eeCycleScalePercent (100|75|50), sessionNumber,
     * gpuRenderer, gpuTier, isoPath, biosPath.
     *
     * Lifecycle contract (second-session bug): nativeShutdown must
     * stop emulation completely, and a later nativeInit in the same
     * process must start cleanly at full speed. The shell keeps no
     * stale session state between Play presses.
     */
    public static native int nativeInit(String isoPath, String biosPath,
        String memcardPath, String settingsJson);
    public static native void nativeSurfaceCreated(Surface surface);
    public static native void nativeSurfaceChanged(int width, int height);
    public static native void nativeSurfaceDestroyed();
    public static native void nativeKey(int button, boolean down);
    public static native void nativeAxis(int axis, float value);
    public static native void nativePause();
    public static native void nativeResume();
    public static native int nativeStatus();
    public static native String nativeStatusText();
    public static native long nativeFrameCount();
    public static native void nativeShutdown();
    /** Multi-line English core diagnostics, shown verbatim. */
    public static native String nativeDiagnostics();
    /** Optional English boot diagnostics; null when not provided. */
    public static native String nativeBootDiagnostics();
    /** Safe to call any time; also carried in settingsJson. */
    public static native void nativeSetPerformance(int frameSkipMode, int performanceMode);
    public static native void nativeSetGraphics(int rendererMode, int internalMode);
    public static native void nativeSetEeCycleScale(int percent);

    // --- Safe wrappers: never throw UnsatisfiedLinkError into the UI. ---
    public static int init(String iso, String bios, String memcard, String settingsJson) {
        if (!LOADED) return STATUS_UNINITIALIZED;
        try { return nativeInit(iso, bios, memcard, settingsJson); }
        catch (Throwable t) { return STATUS_ERROR; }
    }
    public static void surfaceCreated(Surface s) {
        if (LOADED) try { nativeSurfaceCreated(s); } catch (Throwable ignored) {}
    }
    public static void surfaceChanged(int w, int h) {
        if (LOADED) try { nativeSurfaceChanged(w, h); } catch (Throwable ignored) {}
    }
    public static void surfaceDestroyed() {
        if (LOADED) try { nativeSurfaceDestroyed(); } catch (Throwable ignored) {}
    }
    public static void key(int button, boolean down) {
        if (button < 0 || button > 15) return;
        if (LOADED) try { nativeKey(button, down); } catch (Throwable ignored) {}
    }
    public static void axis(int axis, float value) {
        if (axis < 0 || axis > 3) return;
        float v = value < -1f ? -1f : value > 1f ? 1f : value;
        if (LOADED) try { nativeAxis(axis, v); } catch (Throwable ignored) {}
    }
    public static void pause() {
        if (LOADED) try { nativePause(); } catch (Throwable ignored) {}
    }
    public static void resume() {
        if (LOADED) try { nativeResume(); } catch (Throwable ignored) {}
    }
    public static void shutdown() {
        if (LOADED) try { nativeShutdown(); } catch (Throwable ignored) {}
    }
    public static int statusCode() {
        if (!LOADED) return STATUS_UNINITIALIZED;
        try { return nativeStatus(); } catch (Throwable t) { return STATUS_ERROR; }
    }
    public static String statusText() {
        if (!LOADED) return "ARMSX2 core not installed in this shell build yet";
        try {
            String s = nativeStatusText();
            return s != null ? s : "";
        } catch (Throwable t) {
            return "nativeStatusText failed: " + t;
        }
    }
    public static long frameCount() {
        if (!LOADED) return 0;
        try { return nativeFrameCount(); } catch (Throwable t) { return 0; }
    }
    public static String bootDiagnostics() {
        if (!LOADED) return null;
        try {
            String s = nativeBootDiagnostics();
            return (s != null && !s.trim().isEmpty()) ? s : null;
        } catch (Throwable t) {
            return null;
        }
    }
    public static boolean setPerformance(int frameSkipMode, int performanceMode) {
        if (!LOADED) return false;
        try {
            nativeSetPerformance(frameSkipMode, performanceMode);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
    public static boolean setGraphics(int rendererMode, int internalMode) {
        if (!LOADED) return false;
        try {
            nativeSetGraphics(rendererMode, internalMode);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
    public static boolean setEeCycleScale(int percent) {
        if (!LOADED) return false;
        int p = percent == EE_CYCLE_75 || percent == EE_CYCLE_50
            ? percent : EE_CYCLE_100;
        try {
            nativeSetEeCycleScale(p);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
    public static String diagnostics() {
        if (!LOADED)
            return "ARMSX2 core not installed in this shell build yet; "
                + "no core diagnostics to report.";
        try {
            String s = nativeDiagnostics();
            return (s != null && !s.trim().isEmpty()) ? s
                : "Core diagnostics unavailable in this build.";
        } catch (UnsatisfiedLinkError e) {
            return "Core diagnostics unavailable in this build.";
        }
    }
}
