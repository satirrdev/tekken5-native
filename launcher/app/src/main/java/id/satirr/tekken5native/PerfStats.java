package id.satirr.tekken5native;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Honest performance numbers for the Diagnostics panel (stage 6, v0.6).
 *
 * Pure Java (no Android imports) so it is host-testable
 * (launcher/tests/PerfStatsTest.java). Two kinds of numbers live here and
 * are never mixed up in the UI labels:
 *
 * - Guest numbers come from the native runtime: the guest frame count
 *   (core frame count) and the counters the runtime prints in its
 *   diagnostics text (presents/swaps/status redraws, GS observer dropped).
 *   The native lines are always shown verbatim next to the parsed values,
 *   so a parse mistake can never hide the real report.
 * - Wall-clock numbers come from the launcher: how long ago Play was
 *   pressed (recorded by the launcher in prefs). The average guest
 *   frame rate is guest frames divided by wall-clock seconds. It includes
 *   boot/loading time, so it is a session average, not a benchmark, and
 *   the UI says so.
 *
 * Nothing here invents a value: a counter the runtime did not report
 * stays -1 and the UI prints "not reported yet".
 */
public final class PerfStats {
    private PerfStats() {}

    // ----- Settings values (prefs strings <-> native codes) -----
    // Frame skipping pref "frame_skip" (v0.10, real core setting
    // FrameLimitSettings.frameSkip -> NativeApp.setFrameSkip):
    // "Off" / "1".."5", default "1" (present 1 of every 2 frames).
    // The old seeded "Auto" value (pre-v0.10 tier seeding, never a
    // user choice in Settings) maps to the new default 1.
    // Performance mode pref "performance_mode": Balanced (default) / Fast.

    /** Core frame-skip value 0..5 for a pref string. */
    public static int frameSkipValue(String pref) {
        if (pref == null) return 1;
        switch (pref.trim()) {
            case "Off": case "0": return 0;
            case "1": return 1;
            case "2": return 2;
            case "3": return 3;
            case "4": return 4;
            case "5": return 5;
            default: return 1; // "Auto" (old seed) and anything unknown
        }
    }

    public static String frameSkipLabel(String pref) {
        int v = frameSkipValue(pref);
        return v == 0 ? "Off" : String.valueOf(v);
    }

    /** Legacy code kept for old Diagnostics snapshots. */
    public static int frameSkipCode(String pref) {
        switch (frameSkipValue(pref)) {
            case 0: return Armsx2Core.FRAME_SKIP_OFF;
            case 1: return Armsx2Core.FRAME_SKIP_1;
            default: return Armsx2Core.FRAME_SKIP_2;
        }
    }

    /** Shell value for the frame-skip setting. */
    public static String frameSkipJson(String pref) {
        int v = frameSkipValue(pref);
        return v == 0 ? "off" : String.valueOf(v);
    }

    // Target FPS pref "target_fps" (v0.13). Off is the default and
    // keeps every v0.12 behaviour (frame skipping as chosen, no
    // presented-FPS cap, no frame generation). Since v0.17 an
    // explicit 30/45/60 cap and the user's frame skipping work
    // together (cap = presented ceiling, skipping = fewer
    // presents to compose); only LSFG frame generation (90/120)
    // forces skipping Off, because it interpolates between
    // presented frames.
    //   30 / 45  -> FrameLimitSettings.fpsLimit cap (presented FPS
    //               cap; emulation speed/NominalScalar untouched,
    //               so Normal Speed 105% stays exactly as locked)
    //   60       -> "60 (Native)": fpsLimit = 0 (no cap; the game
    //               already targets ~60), frame skipping Off
    //   90 / 120 -> Experimental Frame Generation: LSFG in the
    //               Vulkan present path, target rate = the target,
    //               multiplier x2, fpsLimit = 0. Needs the user's
    //               own Lossless.dll (imported in Settings) and a
    //               supported GPU (Adreno 7xx+, Adreno 6xx on
    //               Turnip, or Mali on malisx2; stock Mali is not
    //               supported) and a panel that can show it (a
    //               60 Hz panel cannot display 90/120). Without
    //               those the core says so on its LSFG OSD line
    //               and in Diagnostics; nothing is faked.
    public static final String TARGET_FPS_OFF = "Off";
    public static final String TARGET_FPS_60 = "60 (Native)";
    public static final String TARGET_FPS_90 =
        "90 (Experimental Frame Generation)";
    public static final String TARGET_FPS_120 =
        "120 (Experimental Frame Generation)";
    public static final String[] TARGET_FPS_OPTIONS = {
        TARGET_FPS_OFF, "30", "45", TARGET_FPS_60,
        TARGET_FPS_90, TARGET_FPS_120,
    };

    /** Target FPS value 0 (Off) / 30 / 45 / 60 / 90 / 120. */
    public static int targetFpsValue(String pref) {
        if (pref == null) return 0;
        switch (pref.trim()) {
            case "30": return 30;
            case "45": return 45;
            case TARGET_FPS_60: case "60": return 60;
            case TARGET_FPS_90: case "90": return 90;
            case TARGET_FPS_120: case "120": return 120;
            default: return 0; // Off and anything unknown
        }
    }

    public static String targetFpsLabel(String pref) {
        switch (targetFpsValue(pref)) {
            case 30: return "30";
            case 45: return "45";
            case 60: return TARGET_FPS_60;
            case 90: return TARGET_FPS_90;
            case 120: return TARGET_FPS_120;
            default: return TARGET_FPS_OFF;
        }
    }

    /** Presented-FPS cap for a target: 30/45/60 cap (v0.15: 60
     *  is a real cap too - Normal Speed 105% presents ~63, so
     *  uncapped "60 Native" never showed 60), 90/120 LSFG = 0. */
    public static int targetFpsLimit(String pref) {
        int t = targetFpsValue(pref);
        return (t == 30 || t == 45 || t == 60) ? t : 0;
    }

    /** True for the LSFG frame-generation targets (90/120). */
    public static boolean targetFpsFrameGen(String pref) {
        int t = targetFpsValue(pref);
        return t == 90 || t == 120;
    }

    /** LSFG target output rate: the target for 90/120, else 0. */
    public static int targetFpsLsfgRate(String pref) {
        return targetFpsFrameGen(pref) ? targetFpsValue(pref) : 0;
    }

    /** LSFG multiplier: x2 for frame generation, else 0 (off). */
    public static int targetFpsLsfgMultiplier(String pref) {
        return targetFpsFrameGen(pref) ? 2 : 0;
    }

    /**
     * Effective frame skipping for a target (v0.17): the user's
     * frame-skip choice is kept for Off and for the 30/45/60
     * presented caps; only LSFG frame generation (90/120) forces
     * Off (0), and the launcher keeps the choice even then when
     * no Lossless.dll is imported (LSFG cannot run).
     */
    public static int effectiveFrameSkip(String targetPref,
            String frameSkipPref) {
        return targetFpsFrameGen(targetPref)
            ? 0 : frameSkipValue(frameSkipPref);
    }

    // Performance preset pref "performance_preset" (v0.17):
    // "Balanced" (locked defaults) / "Mali low-end" (one-tap
    // bundle: 360p, frame skipping 1, EE 50%, renderer Auto in
    // the launcher; Minimum blending, mipmap off, Partial
    // texture preloading in the core via EXTRA_PERF_PRESET).
    public static final String PERF_PRESET_BALANCED = "Balanced";
    public static final String PERF_PRESET_MALI_LOW = "Mali low-end";
    public static final String[] PERF_PRESET_OPTIONS = {
        PERF_PRESET_BALANCED, PERF_PRESET_MALI_LOW,
    };

    public static boolean isMaliLowPreset(String pref) {
        return PERF_PRESET_MALI_LOW.equals(pref);
    }

    public static String perfPresetLabel(String pref) {
        return isMaliLowPreset(pref)
            ? PERF_PRESET_MALI_LOW : PERF_PRESET_BALANCED;
    }

    /** Shell value for the performance-preset setting. */
    public static String perfPresetJson(String pref) {
        return isMaliLowPreset(pref) ? "mali-low" : "balanced";
    }

    // Aspect ratio pref "aspect_ratio" (v0.10): labels below map to
    // OutputSettings.aspectRatio codes (0 Stretch, 1 Auto, 2 4:3,
    // 3 16:9). Default Stretch (Fill Screen).
    public static final String ASPECT_STRETCH = "Stretch (Fill Screen)";
    public static final String ASPECT_16_9 = "16:9";
    public static final String ASPECT_4_3 = "4:3";
    public static final String ASPECT_AUTO = "Auto";

    public static int aspectRatioCode(String pref) {
        if (ASPECT_16_9.equals(pref)) return 3;
        if (ASPECT_4_3.equals(pref)) return 2;
        if (ASPECT_AUTO.equals(pref)) return 1;
        return 0; // Stretch (default) and anything unknown
    }

    public static String aspectRatioLabel(String pref) {
        switch (aspectRatioCode(pref)) {
            case 3: return ASPECT_16_9;
            case 2: return ASPECT_4_3;
            case 1: return ASPECT_AUTO;
            default: return ASPECT_STRETCH;
        }
    }

    public static int performanceModeCode(String pref) {
        return "Fast".equals(pref)
            ? Armsx2Core.PERF_FAST : Armsx2Core.PERF_BALANCED;
    }

    public static String performanceModeLabel(String pref) {
        return performanceModeCode(pref) == Armsx2Core.PERF_FAST
            ? "Fast" : "Balanced";
    }

    /** Shell value for the performance-mode setting. */
    public static String performanceModeJson(String pref) {
        return performanceModeCode(pref) == Armsx2Core.PERF_FAST
            ? "fast" : "balanced";
    }

    // Renderer pref "renderer": Auto (default) / Vulkan / OpenGL,
    // forwarded to the ARMSX2 core. The old shell's "GLES3" value
    // maps to OpenGL so an upgraded install keeps a sane choice.
    public static int rendererCode(String pref) {
        if ("Vulkan".equals(pref)) return Armsx2Core.RENDERER_VULKAN;
        if ("OpenGL".equals(pref) || "GLES3".equals(pref))
            return Armsx2Core.RENDERER_OPENGL;
        return Armsx2Core.RENDERER_AUTO;
    }

    public static String rendererLabel(String pref) {
        switch (rendererCode(pref)) {
            case Armsx2Core.RENDERER_VULKAN: return "Vulkan";
            case Armsx2Core.RENDERER_OPENGL: return "OpenGL";
            default: return "Auto";
        }
    }

    /** Shell value for the renderer setting. */
    public static String rendererJson(String pref) {
        switch (rendererCode(pref)) {
            case Armsx2Core.RENDERER_VULKAN: return "vulkan";
            case Armsx2Core.RENDERER_OPENGL: return "opengl";
            default: return "auto";
        }
    }

    // Internal resolution / upscale pref "internal_res" (v0.10):
    // "0.25x" .. "8x", default "1x", forwarded as the core's
    // OutputSettings.upscaleFloat. The old "Auto" value (pre-v0.10
    // default/seed) maps to the new default 1x; explicit old
    // 0.5x/1x choices keep their value. Anything unparseable also
    // falls back to 1x instead of silently becoming Auto.
    public static final float DEFAULT_UPSCALE = 1.0f;
    public static final String[] UPSCALE_OPTIONS = {
        "0.25x", "0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x",
        "2.5x", "3x", "4x", "5x", "6x", "7x", "8x",
    };

    /** Core upscale multiplier for a pref string, clamped 0.25..8. */
    public static float upscaleValue(String pref) {
        if (pref != null) {
            String s = pref.trim().toLowerCase(Locale.US);
            if (s.endsWith("x")) s = s.substring(0, s.length() - 1);
            try {
                float v = Float.parseFloat(s);
                if (v > 0) return Math.max(0.25f, Math.min(8.0f, v));
            } catch (NumberFormatException ignored) {}
        }
        return DEFAULT_UPSCALE;
    }

    /** Canonical "1x" label for a pref string. */
    public static String upscaleLabel(String pref) {
        float v = upscaleValue(pref);
        String s = String.format(Locale.US, "%.2f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith(".")))
            s = s.substring(0, s.length() - 1);
        return s + "x";
    }

    public static int internalResolutionCode(String pref) {
        float v = upscaleValue(pref);
        if (v == 0.5f) return Armsx2Core.INTERNAL_HALF;
        if (v == 1.0f) return Armsx2Core.INTERNAL_FULL;
        return Armsx2Core.INTERNAL_AUTO;
    }

    public static String internalResolutionLabel(String pref) {
        return upscaleLabel(pref);
    }

    /** Shell value for the internal-resolution setting. */
    public static String internalResolutionJson(String pref) {
        return upscaleLabel(pref);
    }

    /** Legacy internalResPermille companion value. */
    public static int internalResolutionPermille(String pref) {
        return Math.round(upscaleValue(pref) * 1000f);
    }

    // Resolution presets (v0.12): the user asked for device-native
    // and 144p..4K choices because on a low-end phone rendering at
    // one size and letting the GPU upscale to the panel is work
    // done twice. The core has no absolute render resolution: the
    // render target is the PS2 native resolution times one scalar
    // (upscaleFloat), and the present surface can be capped with
    // OutputSettings.screenResOverride ("auto" or "WxH"), which
    // hands the final upscale to the hardware composer. A preset
    // therefore sets BOTH: multiplier = presetHeight / 448 (the
    // NTSC interlaced native height; Tekken 5 USA basis, nominal
    // labels) and, below the panel height, a surface override at
    // the preset height keeping the panel aspect. "Native device"
    // = render height equals the panel's short side and the
    // surface is the panel itself; on a 1528x720 panel that is
    // ~1028x720 render (the PS2 picture is not square-pixel, so
    // 1:1 on both axes is impossible with one scalar). Default
    // stays the old 1x equivalent, "Native PS2 (448p)", whose
    // smaller present surface already removes the full-panel
    // upscale pass; 360p/240p/144p render fewer pixels for fps.
    public static final String RES_NATIVE_PS2 = "Native PS2 (448p)";
    public static final String RES_NATIVE_DEVICE = "Native device";
    public static final String[] RESOLUTION_OPTIONS = {
        "144p", "240p", "360p", RES_NATIVE_PS2, "480p", "720p",
        "1080p", "1440p", "4K (2160p)", RES_NATIVE_DEVICE,
    };
    public static final int NATIVE_PS2_HEIGHT = 448;

    /** Preset render height in px, or -1 for Native device/unknown. */
    public static int resolutionPresetHeight(String pref) {
        if (pref == null) return NATIVE_PS2_HEIGHT;
        switch (pref.trim()) {
            case "144p": return 144;
            case "240p": return 240;
            case "360p": return 360;
            case RES_NATIVE_PS2: return NATIVE_PS2_HEIGHT;
            case "480p": return 480;
            case "720p": return 720;
            case "1080p": return 1080;
            case "1440p": return 1440;
            case "4K (2160p)": return 2160;
            case RES_NATIVE_DEVICE: return -1;
            default: return NATIVE_PS2_HEIGHT;
        }
    }

    public static boolean isResolutionPreset(String pref) {
        if (pref == null) return false;
        for (String o : RESOLUTION_OPTIONS) if (o.equals(pref.trim())) return true;
        return false;
    }

    /** Canonical preset label (unknown values fall back to 448p). */
    public static String resolutionPresetLabel(String pref) {
        return isResolutionPreset(pref) ? pref.trim() : RES_NATIVE_PS2;
    }

    /**
     * Core upscale multiplier for a preset on a panel whose short
     * side is panelShortPx. Native device matches the panel height.
     */
    public static float resolutionUpscale(String pref, int panelShortPx) {
        int h = resolutionPresetHeight(pref);
        if (h < 0) h = Math.max(144, panelShortPx);
        return Math.max(0.25f, Math.min(8.0f, h / (float) NATIVE_PS2_HEIGHT));
    }

    /**
     * Present-surface override for a preset: below the panel
     * height, "WxH" at the preset height keeping the panel aspect
     * (the hardware composer upscales the last step); at or above
     * the panel, "auto" (the panel itself, one present pass).
     */
    public static String resolutionOutputOverride(String pref,
            int panelW, int panelH) {
        int h = resolutionPresetHeight(pref);
        if (h < 0 || panelW <= 0 || panelH <= 0 || h >= panelH) return "auto";
        int w = Math.max(64, Math.round(panelW * (h / (float) panelH)));
        return w + "x" + h;
    }

    /** Migrate a v0.10/v0.11 upscale pref ("0.25x".."8x") to the
     *  nearest preset with an equivalent render height. */
    public static String migrateResolutionPreset(String internalResPref) {
        float target = upscaleValue(internalResPref) * NATIVE_PS2_HEIGHT;
        String best = RES_NATIVE_PS2;
        float bestDiff = Float.MAX_VALUE;
        for (String o : RESOLUTION_OPTIONS) {
            int h = resolutionPresetHeight(o);
            if (h < 0) continue;
            float diff = Math.abs(h - target);
            if (diff < bestDiff) { bestDiff = diff; best = o; }
        }
        return best;
    }

    // EE cycle scale pref "ee_cycle_scale" (stage 8): 100% (default,
    // neutral) / 75% / 50%, forwarded to the ARMSX2 core in
    // the core EECycleRate step at Play. The shell does not apply
    // it itself; the core decides how it maps to EE cycle rate.
    public static int eeCycleScalePercent(String pref) {
        if ("75%".equals(pref)) return 75;
        if ("50%".equals(pref)) return 50;
        return 100; // "100%" and anything unknown: neutral default
    }

    public static String eeCycleScaleLabel(String pref) {
        return eeCycleScalePercent(pref) + "%";
    }

    // ----- Android thermal status (PowerManager, API 29+) -----
    // Read without any permission via getCurrentThermalStatus();
    // -1 = not available (old Android / no PowerManager). Labels are
    // the platform THERMAL_STATUS_* names, lower-case for the log.
    public static String thermalLabel(int status) {
        switch (status) {
            case 0: return "none";
            case 1: return "light";
            case 2: return "moderate";
            case 3: return "severe";
            case 4: return "critical";
            case 5: return "emergency";
            case 6: return "shutdown";
            default: return "not available";
        }
    }

    // ----- Play-session settings snapshot (stage 8) -----
    // Canonical "key=value;key=value" string of every performance
    // setting that can change the frame rate, recorded at Play for
    // the current session and kept for the previous one, so one
    // COPY LOG shows whether a setting changed between sessions
    // (the v0.7 report: ~10 fps first session, ~1 fps after leaving
    // and playing again). Values are the effective labels, so a
    // missing pref records its real default, never a blank.
    public static String settingsSnapshot(String renderer, String internalRes,
            String frameSkip, String performanceMode,
            String eeCycleScale, String videoMode) {
        return "renderer=" + rendererLabel(renderer)
            + ";internal=" + internalResolutionLabel(internalRes)
            + ";frame_skip=" + frameSkipLabel(frameSkip)
            + ";performance=" + performanceModeLabel(performanceMode)
            + ";ee_cycle_scale=" + eeCycleScaleLabel(eeCycleScale)
            + ";video=" + (videoMode == null || videoMode.isEmpty()
                ? "NTSC 60Hz" : videoMode);
    }

    /**
     * Human list of snapshot fields that differ between the previous
     * and current session ("frame_skip Auto -> Off"), or "" when the
     * snapshots are identical / either is missing. This is how the
     * log proves a setting did or did not change silently.
     */
    public static String settingsChanges(String previous, String current) {
        if (previous == null || previous.isEmpty()
                || current == null || current.isEmpty()) return "";
        java.util.Map<String, String> prev = parseSnapshot(previous);
        java.util.Map<String, String> cur = parseSnapshot(current);
        StringBuilder out = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
            String was = prev.get(e.getKey());
            if (was != null && !was.equals(e.getValue())) {
                if (out.length() > 0) out.append(", ");
                out.append(e.getKey()).append(' ').append(was)
                   .append(" -> ").append(e.getValue());
            }
        }
        return out.toString();
    }

    private static java.util.Map<String, String> parseSnapshot(String s) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) map.put(part.substring(0, eq), part.substring(eq + 1));
        }
        return map;
    }

    // ----- fps-over-time samples (stage 8) -----
    // The shell recorded one sample about every 5 s of Play:
    // "tSec:fps:thermal" joined by commas (fps over the window since
    // the previous sample, thermal = PowerManager status or -1).
    // The shape separates an instant collapse at session start
    // (lifecycle/contention) from a gradual decay (thermal).

    /** Append one sample, keeping at most maxSamples newest. */
    public static String appendSample(String samples, long tSec, double fps,
            int thermal, int maxSamples) {
        String one = tSec + ":"
            + String.format(Locale.US, "%.1f", fps < 0 ? 0 : fps)
            + ":" + thermal;
        String joined = (samples == null || samples.isEmpty())
            ? one : samples + "," + one;
        String[] parts = joined.split(",");
        if (parts.length <= maxSamples) return joined;
        StringBuilder out = new StringBuilder();
        for (int i = parts.length - maxSamples; i < parts.length; i++) {
            if (out.length() > 0) out.append(',');
            out.append(parts[i]);
        }
        return out.toString();
    }

    /**
     * One-line summary of the samples for Diagnostics, or
     * "not recorded yet". Includes first/last/min/max fps and the
     * thermal status range so the raw string stays readable.
     */
    public static String summarizeSamples(String samples) {
        if (samples == null || samples.isEmpty()) return "not recorded yet";
        String[] parts = samples.split(",");
        double first = -1, last = -1, min = Double.MAX_VALUE, max = -1;
        int thermalMin = Integer.MAX_VALUE, thermalMax = -1, counted = 0;
        for (String part : parts) {
            String[] f = part.split(":");
            if (f.length < 2) continue;
            double fps;
            try { fps = Double.parseDouble(f[1]); }
            catch (Exception e) { continue; }
            if (first < 0) first = fps;
            last = fps;
            min = Math.min(min, fps);
            max = Math.max(max, fps);
            counted++;
            if (f.length >= 3) {
                try {
                    int t = Integer.parseInt(f[2]);
                    if (t >= 0) {
                        thermalMin = Math.min(thermalMin, t);
                        thermalMax = Math.max(thermalMax, t);
                    }
                } catch (Exception ignored) {}
            }
        }
        if (counted == 0) return "not recorded yet";
        StringBuilder out = new StringBuilder();
        out.append(counted).append(" samples (about every 5 s): first ")
           .append(String.format(Locale.US, "%.1f", first))
           .append(" fps, last ")
           .append(String.format(Locale.US, "%.1f", last))
           .append(" fps, min ")
           .append(String.format(Locale.US, "%.1f", min))
           .append(", max ")
           .append(String.format(Locale.US, "%.1f", max));
        if (thermalMax >= 0)
            out.append("; thermal ").append(thermalLabel(thermalMin))
               .append(" to ").append(thermalLabel(thermalMax));
        else
            out.append("; thermal not available");
        out.append("; raw tSec:fps:thermal = ").append(samples);
        return out.toString();
    }

    // ----- Counters parsed out of the core diagnostics text -----

    /** Counters copied from core diagnostics lines; -1 = not reported. */
    public static final class CorePerf {
        public long presents = -1;       // present-gate presents (guest + status)
        public long swaps = -1;          // eglSwapBuffers + software swaps
        public long statusRedraws = -1;  // status frame redraws
        public long presentsSkipped = -1; // guest presents withheld by frame skip
        public long gsFrames = -1;       // GS observer finished frames
        public long gsDropped = -1;      // GS observer queue-full drops (oldest)
        public String presentsLine;      // verbatim native line, or null
        public String gsLine;            // verbatim native line, or null
    }

    private static final Pattern PRESENTS = Pattern.compile(
        "presents:\\s*(\\d+)\\s+swaps:\\s*(\\d+)\\s+status redraws:\\s*(\\d+)");
    private static final Pattern PRESENTS_SKIPPED = Pattern.compile(
        "presents skipped:\\s*(\\d+)");
    private static final Pattern GS_FRAMES = Pattern.compile(
        "GS observer[^\\n]*?frames\\s+(\\d+)");
    private static final Pattern GS_DROPPED = Pattern.compile(
        "GS observer[^\\n]*?dropped\\s+(\\d+)");

    /** Parse the present/GS counters out of a core diagnostics report. */
    public static CorePerf parseCore(String corpus) {
        CorePerf p = new CorePerf();
        if (corpus == null) return p;
        for (String line : corpus.split("\n")) {
            String t = line.trim();
            if (p.presentsLine == null) {
                Matcher m = PRESENTS.matcher(t);
                if (m.find()) {
                    p.presents = parseLong(m.group(1));
                    p.swaps = parseLong(m.group(2));
                    p.statusRedraws = parseLong(m.group(3));
                    p.presentsLine = t;
                }
            }
            if (p.presentsSkipped < 0) {
                Matcher m = PRESENTS_SKIPPED.matcher(t);
                if (m.find()) p.presentsSkipped = parseLong(m.group(1));
            }
            if (p.gsLine == null && t.contains("GS observer")) {
                Matcher mf = GS_FRAMES.matcher(t);
                Matcher md = GS_DROPPED.matcher(t);
                if (mf.find()) p.gsFrames = parseLong(mf.group(1));
                if (md.find()) p.gsDropped = parseLong(md.group(1));
                if (p.gsFrames >= 0 || p.gsDropped >= 0) p.gsLine = t;
            }
        }
        return p;
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s); } catch (Exception e) { return -1; }
    }

    // ----- Wall-clock session math -----

    /**
     * Average guest frames per wall-clock second, or -1 when there is not
     * enough data yet (under a second, or no guest frames). The caller
     * must label this as a session average including boot/loading.
     */
    public static double averageGuestFps(long guestFrames, long elapsedMs) {
        if (guestFrames <= 0 || elapsedMs < 1000) return -1;
        return guestFrames * 1000.0 / elapsedMs;
    }

    /** "12.3 s" under a minute, "2 min 05 s" above it. */
    public static String formatDuration(long ms) {
        if (ms < 0) return "unknown";
        if (ms < 60_000)
            return String.format(Locale.US, "%.1f s", ms / 1000.0);
        long totalSec = ms / 1000;
        return String.format(Locale.US, "%d min %02d s",
            totalSec / 60, totalSec % 60);
    }

    public static String formatFps(double fps) {
        if (fps < 0) return "not enough data yet";
        return String.format(Locale.US, "%.1f fps", fps);
    }

    /**
     * Guest frames produced in a Play session. The native frame counter
     * can reset when the guest reboots, so an end count below the start
     * count means "frames since the counter reset", reported as the end
     * count itself instead of a negative number.
     */
    public static long sessionGuestFrames(long startFrame, long endFrame) {
        if (endFrame < 0) return -1;
        if (startFrame < 0 || endFrame < startFrame) return endFrame;
        return endFrame - startFrame;
    }
}
