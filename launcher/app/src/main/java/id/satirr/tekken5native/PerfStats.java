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
 *   pressed (recorded by RuntimeActivity in prefs). The average guest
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
    // Frame skip pref "frame_skip": Off (default) / Auto / 1 / 2.
    // Performance mode pref "performance_mode": Balanced (default) / Fast.
    // The codes are the Armsx2Core.FRAME_SKIP_* / PERF_* JNI codes.

    public static int frameSkipCode(String pref) {
        if ("Auto".equals(pref)) return Armsx2Core.FRAME_SKIP_AUTO;
        if ("1".equals(pref)) return Armsx2Core.FRAME_SKIP_1;
        if ("2".equals(pref)) return Armsx2Core.FRAME_SKIP_2;
        return Armsx2Core.FRAME_SKIP_OFF; // "Off" and anything unknown
    }

    public static String frameSkipLabel(String pref) {
        switch (frameSkipCode(pref)) {
            case Armsx2Core.FRAME_SKIP_AUTO: return "Auto";
            case Armsx2Core.FRAME_SKIP_1: return "1";
            case Armsx2Core.FRAME_SKIP_2: return "2";
            default: return "Off";
        }
    }

    /** settingsJson value for the frame-skip setting. */
    public static String frameSkipJson(String pref) {
        switch (frameSkipCode(pref)) {
            case Armsx2Core.FRAME_SKIP_AUTO: return "auto";
            case Armsx2Core.FRAME_SKIP_1: return "1";
            case Armsx2Core.FRAME_SKIP_2: return "2";
            default: return "off";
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

    /** settingsJson value for the performance-mode setting. */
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

    /** settingsJson value for the renderer setting. */
    public static String rendererJson(String pref) {
        switch (rendererCode(pref)) {
            case Armsx2Core.RENDERER_VULKAN: return "vulkan";
            case Armsx2Core.RENDERER_OPENGL: return "opengl";
            default: return "auto";
        }
    }

    // Internal resolution pref "internal_res": Auto (default; adaptive
    // 0.5x/1x by GPU tier + guest fps) / 0.5x / 1x. The old
    // 1.25x/1.5x/2x values were never implemented natively; they now
    // map to Auto instead of pretending to upscale.
    public static int internalResolutionCode(String pref) {
        if ("0.5x".equals(pref)) return Armsx2Core.INTERNAL_HALF;
        if ("1x".equals(pref)) return Armsx2Core.INTERNAL_FULL;
        return Armsx2Core.INTERNAL_AUTO;
    }

    public static String internalResolutionLabel(String pref) {
        switch (internalResolutionCode(pref)) {
            case Armsx2Core.INTERNAL_HALF: return "0.5x";
            case Armsx2Core.INTERNAL_FULL: return "1x";
            default: return "Auto";
        }
    }

    /** settingsJson value for the internal-resolution setting. */
    public static String internalResolutionJson(String pref) {
        switch (internalResolutionCode(pref)) {
            case Armsx2Core.INTERNAL_HALF: return "0.5x";
            case Armsx2Core.INTERNAL_FULL: return "1x";
            default: return "auto";
        }
    }

    /** Legacy internalResPermille companion value (0 = Auto). */
    public static int internalResolutionPermille(String pref) {
        switch (internalResolutionCode(pref)) {
            case Armsx2Core.INTERNAL_HALF: return 500;
            case Armsx2Core.INTERNAL_FULL: return 1000;
            default: return 0;
        }
    }

    // EE cycle scale pref "ee_cycle_scale" (stage 8): 100% (default,
    // neutral) / 75% / 50%, forwarded to the ARMSX2 core in
    // settingsJson + nativeSetEeCycleScale. The shell does not apply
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
    // RuntimeActivity records one sample about every 5 s of Play:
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
