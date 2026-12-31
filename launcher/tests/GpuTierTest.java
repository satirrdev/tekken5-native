package id.satirr.tekken5native;

/** Host test for GpuTier + the stage-7 PerfStats graphics mappings.
 *  Pure Java, no android.jar needed for GpuTier itself; PerfStats
 *  references Armsx2Core constants, so compile with android.jar:
 *    javac -cp android.jar -d /tmp/classes \
 *      app/src/main/java/id/satirr/tekken5native/{Armsx2Core,PerfStats,GpuTier}.java \
 *      tests/GpuTierTest.java
 *    java -cp /tmp/classes:android.jar id.satirr.tekken5native.GpuTierTest
 *  Renderer strings are synthetic examples of each vendor's format;
 *  only the Mali-G57 class is the user's real GPU. Tier expectations
 *  must match runtime-arm64/tests/gpu_caps_test.cpp exactly. */
public class GpuTierTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    static void tier(String renderer, String vendor, int want, String name) {
        int got = GpuTier.tier(renderer, vendor);
        if (got != want)
            System.out.println("     " + renderer + " -> " + GpuTier.tierName(got)
                + " (want " + GpuTier.tierName(want) + ")");
        check(got == want, name);
    }

    public static void main(String[] args) {
        tier("Mali-G57", "ARM", GpuTier.TIER_LOW, "user Mali-G57 low");
        tier("Mali-G57 MC2", "ARM", GpuTier.TIER_LOW, "Mali-G57 MC2 low");
        tier("Mali-G52", "ARM", GpuTier.TIER_LOW, "Mali-G52 low");
        tier("Mali-G610", "ARM", GpuTier.TIER_LOW, "Mali-G610 low");
        tier("Mali-G68", "ARM", GpuTier.TIER_MEDIUM, "Mali-G68 medium");
        tier("Mali-G78", "ARM", GpuTier.TIER_MEDIUM, "Mali-G78 medium");
        tier("Mali-G710", "ARM", GpuTier.TIER_MEDIUM, "Mali-G710 medium");
        tier("Mali-G715", "ARM", GpuTier.TIER_HIGH, "Mali-G715 high");
        tier("Immortalis-G715", "ARM", GpuTier.TIER_HIGH, "Immortalis high");
        tier("Mali-T720", "ARM", GpuTier.TIER_LOW, "Mali-T720 low");
        tier("Adreno (TM) 306", "Qualcomm", GpuTier.TIER_LOW, "Adreno 306 low");
        tier("Adreno (TM) 610", "Qualcomm", GpuTier.TIER_LOW, "Adreno 610 low");
        tier("Adreno (TM) 619", "Qualcomm", GpuTier.TIER_LOW, "Adreno 619 low");
        tier("Adreno (TM) 640", "Qualcomm", GpuTier.TIER_MEDIUM, "Adreno 640 medium");
        tier("Adreno (TM) 720", "Qualcomm", GpuTier.TIER_MEDIUM, "Adreno 720 medium");
        tier("Adreno (TM) 730", "Qualcomm", GpuTier.TIER_HIGH, "Adreno 730 high");
        tier("PowerVR Rogue GE8320", "Imagination Technologies",
            GpuTier.TIER_LOW, "PowerVR GE8320 low");
        tier("PowerVR BXM-8-256", "Imagination Technologies",
            GpuTier.TIER_MEDIUM, "PowerVR BXM medium");
        tier("Samsung Xclipse 920", "Samsung", GpuTier.TIER_MEDIUM, "Xclipse 920 medium");
        tier("Samsung Xclipse 950", "Samsung", GpuTier.TIER_HIGH, "Xclipse 950 high");
        tier("SwiftShader Device", "Google", GpuTier.TIER_LOW, "SwiftShader low");
        tier("Some Future GPU 9000", "Acme", GpuTier.TIER_UNKNOWN, "unknown stays unknown");
        tier("", "", GpuTier.TIER_UNKNOWN, "empty unknown");
        tier(null, null, GpuTier.TIER_UNKNOWN, "null unknown");

        check("Mali".equals(GpuTier.family("Mali-G57", "ARM")), "family Mali");
        check("Adreno".equals(GpuTier.family("Adreno (TM) 610", "Qualcomm")),
            "family Adreno");
        check("low".equals(GpuTier.tierName(GpuTier.TIER_LOW)), "tier name low");
        check(GpuTier.tierFromName("medium") == GpuTier.TIER_MEDIUM, "tier from name");

        // Tier defaults.
        check("Auto".equals(GpuTier.defaultFrameSkip(GpuTier.TIER_LOW)),
            "low default frame skip Auto");
        check("Off".equals(GpuTier.defaultFrameSkip(GpuTier.TIER_HIGH)),
            "high default frame skip Off");
        check("Balanced".equals(GpuTier.defaultPerformanceMode(GpuTier.TIER_LOW)),
            "low default Balanced (no forced tearing)");
        check("Auto".equals(GpuTier.defaultInternalResolution(GpuTier.TIER_LOW)),
            "low default internal Auto");
        check(GpuTier.initialPermille(GpuTier.TIER_LOW) == 500, "low starts 0.5x");
        check(GpuTier.initialPermille(GpuTier.TIER_MEDIUM) == 1000, "medium starts 1x");
        check(GpuTier.initialPermille(GpuTier.TIER_UNKNOWN) == 1000, "unknown starts 1x");

        // Stage-7 PerfStats mappings.
        check(PerfStats.rendererCode("Auto") == Armsx2Core.RENDERER_AUTO,
            "renderer Auto");
        check(PerfStats.rendererCode("GLES3") == Armsx2Core.RENDERER_OPENGL,
            "renderer legacy GLES3 maps to OpenGL");
        check(PerfStats.rendererCode("Vulkan") == Armsx2Core.RENDERER_VULKAN,
            "renderer Vulkan forwarded to ARMSX2 core");
        check(PerfStats.rendererCode("OpenGL") == Armsx2Core.RENDERER_OPENGL,
            "renderer OpenGL");
        check(PerfStats.rendererCode(null) == Armsx2Core.RENDERER_AUTO,
            "renderer null=Auto");
        check("opengl".equals(PerfStats.rendererJson("GLES3")), "renderer json legacy opengl");
        check(PerfStats.internalResolutionCode("Auto") == Armsx2Core.INTERNAL_AUTO,
            "internal Auto");
        check(PerfStats.internalResolutionCode("0.5x") == Armsx2Core.INTERNAL_HALF,
            "internal 0.5x");
        check(PerfStats.internalResolutionCode("1x") == Armsx2Core.INTERNAL_FULL,
            "internal 1x");
        check(PerfStats.internalResolutionCode("1.5x") == Armsx2Core.INTERNAL_AUTO,
            "old 1.5x maps to Auto (was never implemented)");
        check(PerfStats.internalResolutionCode(null) == Armsx2Core.INTERNAL_AUTO,
            "internal null=Auto");
        check("0.5x".equals(PerfStats.internalResolutionJson("0.5x")),
            "internal json 0.5x");
        check(PerfStats.internalResolutionPermille("0.5x") == 500, "permille 500");
        check(PerfStats.internalResolutionPermille("Auto") == 0, "permille auto 0");

        System.out.println("GpuTierTest pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
