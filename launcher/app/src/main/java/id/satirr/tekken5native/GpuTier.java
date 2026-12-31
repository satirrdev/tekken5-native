package id.satirr.tekken5native;

import java.util.Locale;

/**
 * Universal GPU tier detection for Settings defaults (stage 7).
 *
 * Pure Java (no Android imports) so it is host-testable
 * (launcher/tests/GpuTierTest.java). The launcher needs a tier before
 * any native GL context exists -- Settings defaults are chosen in the
 * UI -- so GpuProbe reads the GL_RENDERER/GL_VENDOR strings through a
 * throwaway EGL context and this class classifies them. The native
 * runtime probes the same strings from its real GLES3 context and
 * classifies them with the identical tables in
 * runtime-arm64/src/gles/gpu_caps.hpp; keep the two in sync.
 *
 * The renderer is a strict GLES 3.0 baseline on every vendor (Mali,
 * Adreno, PowerVR, Xclipse): no vendor extensions are required, and
 * the fallback chain is GLES3 GS observer -> GLES3 presenter upload ->
 * software blit. Tier only chooses defaults (frame skip / internal
 * resolution starting scale); it never enables a vendor code path.
 * Only the user's Mali-G57 can be proven on a real device here;
 * Adreno/MediaTek/Snapdragon behaviour is untested until a log from
 * such a phone exists, which is why Diagnostics always prints the
 * detected GPU string verbatim.
 */
public final class GpuTier {
    private GpuTier() {}

    public static final int TIER_UNKNOWN = 0;
    public static final int TIER_LOW = 1;
    public static final int TIER_MEDIUM = 2;
    public static final int TIER_HIGH = 3;

    public static String tierName(int tier) {
        switch (tier) {
            case TIER_LOW: return "low";
            case TIER_MEDIUM: return "medium";
            case TIER_HIGH: return "high";
            default: return "unknown";
        }
    }

    public static int tierFromName(String name) {
        if ("low".equals(name)) return TIER_LOW;
        if ("medium".equals(name)) return TIER_MEDIUM;
        if ("high".equals(name)) return TIER_HIGH;
        return TIER_UNKNOWN;
    }

    /** GPU family label for Diagnostics ("Mali", "Adreno", ...). */
    public static String family(String renderer, String vendor) {
        String r = lower(renderer), v = lower(vendor);
        if (r.contains("swiftshader") || r.contains("llvmpipe")) return "SwiftShader";
        if (r.contains("immortalis") || r.contains("mali")) return "Mali";
        if (r.contains("adreno") || v.contains("qualcomm")) return "Adreno";
        if (r.contains("powervr") || v.contains("imagination")) return "PowerVR";
        if (r.contains("xclipse")) return "Xclipse";
        if (r.contains("vivante")) return "Vivante";
        return "unknown";
    }

    /**
     * Conservative tier for a GL_RENDERER/GL_VENDOR pair. Unlisted
     * models of a known family land in the nearest lower bucket, never
     * high: a wrong guess then costs a little sharpness (Auto internal
     * resolution starts lower and can step up), not frame rate.
     */
    public static int tier(String renderer, String vendor) {
        String r = lower(renderer), v = lower(vendor);
        if (r.contains("swiftshader") || r.contains("llvmpipe")
                || r.contains("software")) return TIER_LOW;
        if (r.contains("immortalis")) return TIER_HIGH;
        if (r.contains("mali") || (v.contains("arm") && r.contains("g"))) {
            int g = modelAfter(r, "-g");
            if (g > 0) {
                if (g >= 715 || g == 720 || g == 725 || g >= 900) return TIER_HIGH;
                if (g >= 68 && g != 610) return TIER_MEDIUM; // G68..G710, G615/G620
                return TIER_LOW; // G31/G51/G52/G57/G610 (user's Mali-G57)
            }
            if (r.contains("-t")) return TIER_LOW; // Mali-T6xx/T7xx/T8xx
            return TIER_UNKNOWN;
        }
        if (r.contains("adreno") || v.contains("qualcomm")) {
            int m = modelAfter(r, "adreno");
            if (m >= 730) return TIER_HIGH;
            if (m >= 620) return TIER_MEDIUM;
            if (m == 530 || m == 540) return TIER_MEDIUM;
            if (m > 0) return TIER_LOW; // 3xx/4xx/5xx/600..619
            return TIER_UNKNOWN;
        }
        if (r.contains("powervr") || r.contains("power vr")
                || v.contains("imagination")) {
            if (r.contains("bxt") || r.contains("dxt")) return TIER_HIGH;
            if (r.contains("bxm") || r.contains("bxs") || r.contains("gm9")
                    || r.contains("gt9")) return TIER_MEDIUM;
            if (r.contains("ge") || r.contains("gx") || r.contains("g6")
                    || r.contains("rogue")) return TIER_LOW; // GE8320 class
            return TIER_UNKNOWN;
        }
        if (r.contains("xclipse")) {
            int m = modelAfter(r, "xclipse");
            return m >= 950 ? TIER_HIGH : TIER_MEDIUM;
        }
        if (r.contains("vivante") || v.contains("vivante")) return TIER_LOW;
        return TIER_UNKNOWN;
    }

    // ----- Tier defaults (only seed preferences the user has not set) -----

    /** Default Frame skip pref label for the tier. Auto only withholds
     *  a present when the renderer is already behind, so it cannot add
     *  latency to a slow guest; high-tier GPUs default to Off. */
    public static String defaultFrameSkip(int tier) {
        return tier == TIER_HIGH ? "Off" : "Auto";
    }

    /** Default Performance mode pref label. Balanced (vsync) for every
     *  tier: Fast tearing stays a user choice after the flicker report. */
    public static String defaultPerformanceMode(int tier) {
        return "Balanced";
    }

    /** Default Internal resolution pref label: Auto for every tier
     *  (low tier starts at 0.5x, others at 1x, then adapts by fps). */
    public static String defaultInternalResolution(int tier) {
        return "Auto";
    }

    /** Auto internal-resolution starting scale in permille. */
    public static int initialPermille(int tier) {
        return tier == TIER_LOW ? 500 : 1000;
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }

    /** First integer after the needle, or -1 (mirrors gpu_caps.hpp). */
    static int modelAfter(String s, String needle) {
        int at = s.indexOf(needle);
        if (at < 0) return -1;
        int i = at + needle.length();
        while (i < s.length() && !Character.isDigit(s.charAt(i))) {
            if (s.charAt(i) == ',') return -1;
            if (s.charAt(i) == '(') { // skip "(TM)" in "Adreno (TM) 610"
                int close = s.indexOf(')', i);
                if (close < 0) return -1;
                i = close + 1;
                continue;
            }
            i++;
        }
        if (i >= s.length()) return -1;
        int v = 0;
        while (i < s.length() && Character.isDigit(s.charAt(i))) {
            v = v * 10 + (s.charAt(i) - '0');
            i++;
        }
        return v;
    }
}
