package id.satirr.tekken5native;

import android.content.SharedPreferences;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;

/**
 * Reads GL_RENDERER / GL_VENDOR / GL_VERSION through a throwaway EGL
 * pbuffer context (stage 7), so Settings can show the detected GPU and
 * pick tier defaults before Play starts the core presenter.
 *
 * A GLES2 context is enough for the identity strings and exists on
 * every device that could run the GLES3 baseline; the ARMSX2 core
 * re-probes from its real GLES3 context and its report wins in
 * Diagnostics. Any failure returns empty strings (tier unknown, safe
 * defaults) instead of guessing a GPU name. The result is cached for
 * the process; the probe runs on the calling thread and restores the
 * previous EGL state, so it is safe from the UI thread.
 */
public final class GpuProbe {
    private GpuProbe() {}

    public static final class Result {
        public final String renderer;
        public final String vendor;
        public final String version;
        Result(String renderer, String vendor, String version) {
            this.renderer = renderer == null ? "" : renderer;
            this.vendor = vendor == null ? "" : vendor;
            this.version = version == null ? "" : version;
        }
        public boolean detected() { return !renderer.isEmpty(); }
        public int tier() { return GpuTier.tier(renderer, vendor); }
    }

    /**
     * Seeding of tier-based Settings defaults (stage 7, hardened in
     * stage 8). Runs from Settings and from Play, so a user who never
     * opens Settings still gets the low-tier defaults.
     *
     * Stage-8 safeguard: a value that is already stored is NEVER
     * overwritten here. The v0.7 seeding could rewrite frame skip
     * Off -> Auto and internal resolution 1x -> Auto once, which is
     * exactly the kind of silent between-session change that makes a
     * frame-rate regression impossible to attribute. Now only absent
     * keys are filled with their tier default (materialising the
     * default that would apply anyway), and what was filled is
     * recorded in "gpu_defaults_seeded" for Diagnostics. The old
     * gpu_defaults_v7 flag is still written for compatibility but no
     * longer gates anything: absent-only filling is idempotent.
     */
    public static void applyTierDefaults(SharedPreferences prefs) {
        Result gpu = probe();
        int tier = gpu.tier();
        SharedPreferences.Editor ed = prefs.edit()
            .putString("gpu_renderer_detected", gpu.renderer)
            .putString("gpu_tier_detected", GpuTier.tierName(tier));
        // v0.10: the user's own settings are the defaults for every
        // tier (Vulkan, 1x upscale, EE 50% = EECycleRate -3,
        // frame skipping 1). Tier seeding only materialises those
        // defaults for absent keys; stored values are never touched.
        StringBuilder seeded = new StringBuilder();
        if (!prefs.contains("frame_skip")) {
            ed.putString("frame_skip", "1");
            seeded.append("frame_skip=1 ");
        }
        if (!prefs.contains("internal_res")) {
            ed.putString("internal_res", "1x");
            seeded.append("internal_res=1x ");
        }
        if (!prefs.contains("performance_mode")) {
            String v = GpuTier.defaultPerformanceMode(tier);
            ed.putString("performance_mode", v);
            seeded.append("performance_mode=").append(v).append(' ');
        }
        if (!prefs.contains("renderer")) {
            ed.putString("renderer", "Vulkan");
            seeded.append("renderer=Vulkan ");
        }
        if (!prefs.contains("ee_cycle_scale")) {
            ed.putString("ee_cycle_scale", "50%");
            seeded.append("ee_cycle_scale=50% ");
        }
        if (!prefs.contains("aspect_ratio")) {
            ed.putString("aspect_ratio", PerfStats.ASPECT_STRETCH);
            seeded.append("aspect_ratio=Stretch ");
        }
        if (seeded.length() > 0)
            ed.putString("gpu_defaults_seeded",
                seeded.toString().trim() + " (tier "
                    + GpuTier.tierName(tier) + ", absent keys only)");
        ed.putBoolean("gpu_defaults_v7", true);
        ed.apply();
    }

    private static Result cached;

    public static synchronized Result probe() {
        if (cached != null) return cached;
        cached = probeUncached();
        return cached;
    }

    private static Result probeUncached() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY) return new Result("", "", "");
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1))
            return new Result("", "", "");
        EGLContext context = EGL14.EGL_NO_CONTEXT;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        try {
            int[] configAttribs = {
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!EGL14.eglChooseConfig(display, configAttribs, 0,
                    configs, 0, 1, numConfigs, 0) || numConfigs[0] < 1)
                return new Result("", "", "");
            int[] contextAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            context = EGL14.eglCreateContext(display, configs[0],
                    EGL14.EGL_NO_CONTEXT, contextAttribs, 0);
            if (context == EGL14.EGL_NO_CONTEXT) return new Result("", "", "");
            int[] surfaceAttribs = {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE};
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0);
            if (surface == EGL14.EGL_NO_SURFACE) return new Result("", "", "");
            if (!EGL14.eglMakeCurrent(display, surface, surface, context))
                return new Result("", "", "");
            return new Result(
                GLES20.glGetString(GLES20.GL_RENDERER),
                GLES20.glGetString(GLES20.GL_VENDOR),
                GLES20.glGetString(GLES20.GL_VERSION));
        } catch (Throwable t) {
            return new Result("", "", "");
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
        }
    }
}
