package id.satirr.tekken5native;

/** Host test for PerfStats (stage 6). Run with android.jar on the
 *  classpath (Armsx2Core constants only; no Android API is called):
 *    javac -cp android.jar -d /tmp/classes \
 *      app/src/main/java/id/satirr/tekken5native/{Armsx2Core,PerfStats}.java \
 *      tests/PerfStatsTest.java
 *    java -cp /tmp/classes:android.jar id.satirr.tekken5native.PerfStatsTest
 *  Native sample lines use the v0.5 phone-log values (frame 68,
 *  presents 60, swaps 60, GS dropped 7) as illustrative input. */
public class PerfStatsTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) {
        // Frame skipping (v0.10): Off/1..5, default 1; old seeded
        // "Auto" maps to 1.
        check(PerfStats.frameSkipValue("Off") == 0, "skip Off=0");
        check(PerfStats.frameSkipValue(null) == 1, "skip null=1");
        check(PerfStats.frameSkipValue("bogus") == 1, "skip bogus=1");
        check(PerfStats.frameSkipValue("Auto") == 1, "skip Auto=1");
        check(PerfStats.frameSkipValue("1") == 1, "skip 1");
        check(PerfStats.frameSkipValue("2") == 2, "skip 2");
        check(PerfStats.frameSkipValue("5") == 5, "skip 5");
        check("Off".equals(PerfStats.frameSkipLabel("Off")), "skip label Off");
        check("1".equals(PerfStats.frameSkipLabel("Auto")), "skip label Auto=1");
        check("off".equals(PerfStats.frameSkipJson("Off")), "json off");
        check("1".equals(PerfStats.frameSkipJson("Auto")), "json auto=1");
        check("3".equals(PerfStats.frameSkipJson("3")), "json 3");

        // Target FPS (v0.13): Off default, 30/45 cap, 60 native
        // (no cap), 90/120 LSFG x2; explicit target forces frame
        // skipping Off.
        check(PerfStats.targetFpsValue(null) == 0, "target null=Off");
        check(PerfStats.targetFpsValue("Off") == 0, "target Off");
        check(PerfStats.targetFpsValue("bogus") == 0, "target bogus=Off");
        check(PerfStats.targetFpsValue("30") == 30, "target 30");
        check(PerfStats.targetFpsValue("45") == 45, "target 45");
        check(PerfStats.targetFpsValue(PerfStats.TARGET_FPS_60) == 60, "target 60 native");
        check(PerfStats.targetFpsValue(PerfStats.TARGET_FPS_90) == 90, "target 90 fg");
        check(PerfStats.targetFpsValue(PerfStats.TARGET_FPS_120) == 120, "target 120 fg");
        check(PerfStats.targetFpsLimit("30") == 30, "fpsLimit 30");
        check(PerfStats.targetFpsLimit("45") == 45, "fpsLimit 45");
        check(PerfStats.targetFpsLimit(PerfStats.TARGET_FPS_60) == 60, "fpsLimit 60=60 v0.15");
        check(PerfStats.targetFpsLimit(PerfStats.TARGET_FPS_90) == 0, "fpsLimit 90=0");
        check(PerfStats.targetFpsLimit("Off") == 0, "fpsLimit Off=0");
        check(!PerfStats.targetFpsFrameGen("45"), "45 not framegen");
        check(PerfStats.targetFpsFrameGen(PerfStats.TARGET_FPS_90), "90 framegen");
        check(PerfStats.targetFpsLsfgRate(PerfStats.TARGET_FPS_120) == 120, "lsfg rate 120");
        check(PerfStats.targetFpsLsfgRate("30") == 0, "lsfg rate 30=0");
        check(PerfStats.targetFpsLsfgMultiplier(PerfStats.TARGET_FPS_90) == 2, "lsfg x2");
        check(PerfStats.targetFpsLsfgMultiplier("Off") == 0, "lsfg mult Off=0");
        check(PerfStats.effectiveFrameSkip("Off", "1") == 1, "skip kept when target Off");
        check(PerfStats.effectiveFrameSkip("30", "1") == 1, "v0.17 skip kept at 30");
        check(PerfStats.effectiveFrameSkip("45", "2") == 2, "v0.17 skip kept at 45");
        check(PerfStats.effectiveFrameSkip(PerfStats.TARGET_FPS_60, "3") == 3, "v0.17 skip kept at 60");
        check(PerfStats.effectiveFrameSkip(PerfStats.TARGET_FPS_90, "1") == 0, "skip forced Off at 90 LSFG");
        check(PerfStats.effectiveFrameSkip(PerfStats.TARGET_FPS_120, "1") == 0, "skip forced Off at 120 LSFG");
        check(PerfStats.isMaliLowPreset("Mali low-end"), "mali low preset");
        check(!PerfStats.isMaliLowPreset("Balanced"), "balanced not mali low");
        check("mali-low".equals(PerfStats.perfPresetJson("Mali low-end")), "preset json mali-low");
        check("balanced".equals(PerfStats.perfPresetJson(null)), "preset json default balanced");
        check(PerfStats.TARGET_FPS_OPTIONS.length == 6
            && PerfStats.TARGET_FPS_OFF.equals(PerfStats.TARGET_FPS_OPTIONS[0]),
            "target options Off first");

        // Upscale (v0.10): 0.25x..8x, default 1x; old "Auto" = 1x.
        check(PerfStats.upscaleValue("0.25x") == 0.25f, "upscale 0.25");
        check(PerfStats.upscaleValue("1.25x") == 1.25f, "upscale 1.25");
        check(PerfStats.upscaleValue("8x") == 8.0f, "upscale 8");
        check(PerfStats.upscaleValue("Auto") == 1.0f, "upscale Auto=1");
        check(PerfStats.upscaleValue(null) == 1.0f, "upscale null=1");
        check(PerfStats.upscaleValue("bogus") == 1.0f, "upscale bogus=1");
        check(PerfStats.upscaleValue("99x") == 8.0f, "upscale clamp 8");
        check(PerfStats.upscaleValue("0.1x") == 0.25f, "upscale clamp 0.25");
        check("1x".equals(PerfStats.upscaleLabel("Auto")), "upscale label Auto");
        check("2x".equals(PerfStats.upscaleLabel("2x")), "upscale label 2x");
        check("0.5x".equals(PerfStats.internalResolutionLabel("0.5x")), "internal label 0.5x");

        // Aspect ratio (v0.10): Stretch default / 16:9 / 4:3 / Auto.
        check(PerfStats.aspectRatioCode(PerfStats.ASPECT_STRETCH) == 0, "aspect stretch=0");
        check(PerfStats.aspectRatioCode("16:9") == 3, "aspect 16:9=3");
        check(PerfStats.aspectRatioCode("4:3") == 2, "aspect 4:3=2");
        check(PerfStats.aspectRatioCode("Auto") == 1, "aspect auto=1");
        check(PerfStats.aspectRatioCode(null) == 0, "aspect null=stretch");
        check(PerfStats.performanceModeCode("Balanced") == Armsx2Core.PERF_BALANCED, "Balanced");
        check(PerfStats.performanceModeCode(null) == Armsx2Core.PERF_BALANCED, "null=Balanced");
        check(PerfStats.performanceModeCode("Fast") == Armsx2Core.PERF_FAST, "Fast");
        check("balanced".equals(PerfStats.performanceModeJson("Balanced")), "json balanced");
        check("fast".equals(PerfStats.performanceModeJson("Fast")), "json fast");

        // Renderer forwarded to the ARMSX2 core; legacy GLES3 = OpenGL.
        check(PerfStats.rendererCode("Auto") == Armsx2Core.RENDERER_AUTO, "renderer Auto");
        check(PerfStats.rendererCode(null) == Armsx2Core.RENDERER_AUTO, "renderer null=Auto");
        check(PerfStats.rendererCode("Vulkan") == Armsx2Core.RENDERER_VULKAN, "renderer Vulkan");
        check(PerfStats.rendererCode("OpenGL") == Armsx2Core.RENDERER_OPENGL, "renderer OpenGL");
        check(PerfStats.rendererCode("GLES3") == Armsx2Core.RENDERER_OPENGL, "renderer legacy GLES3=OpenGL");
        check("vulkan".equals(PerfStats.rendererJson("Vulkan")), "renderer json vulkan");
        check("opengl".equals(PerfStats.rendererJson("GLES3")), "renderer json legacy opengl");
        check("auto".equals(PerfStats.rendererJson("bogus")), "renderer json bogus=auto");

        // Core counter parsing (v0.5 phone-log shaped lines).
        String corpus =
            "GS observer (GLES3): frames 68, fallback frames 61, dropped 7\n"
            + "Primitives: drawable 159, fallback 0\n"
            + "presents: 60 swaps: 60 status redraws: 8 present mode: GLES3 presenter active\n"
            + "presents skipped: 12\n";
        PerfStats.CorePerf np = PerfStats.parseCore(corpus);
        check(np.presents == 60 && np.swaps == 60 && np.statusRedraws == 8, "presents parsed");
        check(np.gsFrames == 68 && np.gsDropped == 7, "gs parsed");
        check(np.presentsSkipped == 12, "skipped parsed");
        check(np.presentsLine != null && np.presentsLine.startsWith("presents: 60"), "presents verbatim");
        check(np.gsLine != null && np.gsLine.contains("dropped 7"), "gs verbatim");

        PerfStats.CorePerf none = PerfStats.parseCore("nothing here\n");
        check(none.presents == -1 && none.gsDropped == -1
            && none.presentsLine == null && none.gsLine == null, "missing stays -1/null");
        check(PerfStats.parseCore(null).presents == -1, "null corpus safe");

        // Wall-clock math: honest averages, no invented numbers.
        check(PerfStats.averageGuestFps(68, 10_000) == 6.8, "avg fps 68/10s");
        check(PerfStats.averageGuestFps(0, 10_000) == -1, "no frames = no fps");
        check(PerfStats.averageGuestFps(68, 500) == -1, "under 1s = no fps");
        check("6.8 fps".equals(PerfStats.formatFps(6.8)), "format fps");
        check("not enough data yet".equals(PerfStats.formatFps(-1)), "format no fps");
        check("12.3 s".equals(PerfStats.formatDuration(12_300)), "duration s");
        check("2 min 05 s".equals(PerfStats.formatDuration(125_000)), "duration min");
        check(PerfStats.sessionGuestFrames(0, 68) == 68, "session frames");
        check(PerfStats.sessionGuestFrames(100, 168) == 68, "session frames offset");
        check(PerfStats.sessionGuestFrames(500, 68) == 68, "counter reset");
        check(PerfStats.sessionGuestFrames(0, -1) == -1, "no end frame");

        // Stage 8 EE cycle scale: neutral 100% default, stored only.
        check(PerfStats.eeCycleScalePercent("100%") == 100, "ee cycle 100");
        check(PerfStats.eeCycleScalePercent(null) == 100, "ee cycle null=100");
        check(PerfStats.eeCycleScalePercent("bogus") == 100, "ee cycle bogus=100");
        check(PerfStats.eeCycleScalePercent("75%") == 75, "ee cycle 75");
        check(PerfStats.eeCycleScalePercent("50%") == 50, "ee cycle 50");
        check("75%".equals(PerfStats.eeCycleScaleLabel("75%")), "ee cycle label");

        // Thermal labels (PowerManager THERMAL_STATUS_*).
        check("none".equals(PerfStats.thermalLabel(0)), "thermal none");
        check("light".equals(PerfStats.thermalLabel(1)), "thermal light");
        check("severe".equals(PerfStats.thermalLabel(3)), "thermal severe");
        check("shutdown".equals(PerfStats.thermalLabel(6)), "thermal shutdown");
        check("not available".equals(PerfStats.thermalLabel(-1)), "thermal n/a");

        // Two-session settings snapshot: identical sessions show no
        // change; a changed setting is named with old -> new. This
        // is the safeguard against silent between-session changes.
        String session1 = PerfStats.settingsSnapshot("Auto", "Auto", "Auto",
            "Balanced", "100%", "NTSC 60Hz");
        String session2Same = PerfStats.settingsSnapshot(null, null, "Auto",
            null, null, null);
        check(session1.equals(session2Same),
            "snapshot defaults equal explicit defaults");
        check("".equals(PerfStats.settingsChanges(session1, session2Same)),
            "no settings change between identical sessions");
        String session2Changed = PerfStats.settingsSnapshot("Vulkan", "2x",
            "Off", "Balanced", "100%", "NTSC 60Hz");
        String changes = PerfStats.settingsChanges(session1, session2Changed);
        check(changes.contains("internal 1x -> 2x"), "diff names internal");
        check(changes.contains("frame_skip 1 -> Off"), "diff names frame skip");
        check(changes.contains("renderer Auto -> Vulkan"),
            "diff names renderer");
        check("".equals(PerfStats.settingsChanges("", session1)),
            "missing previous snapshot = no diff claim");
        check("".equals(PerfStats.settingsChanges(session1, null)),
            "missing current snapshot = no diff claim");

        // fps-over-time samples: instant collapse vs thermal decay
        // shapes, cap, and summary.
        String samples = "";
        samples = PerfStats.appendSample(samples, 5, 10.0, 0, 120);
        samples = PerfStats.appendSample(samples, 10, 9.8, 1, 120);
        samples = PerfStats.appendSample(samples, 15, 1.0, 1, 120);
        String summary = PerfStats.summarizeSamples(samples);
        check(summary.contains("3 samples"), "sample count");
        check(summary.contains("first 10.0 fps"), "sample first fps");
        check(summary.contains("last 1.0 fps"), "sample last fps");
        check(summary.contains("thermal none to light"), "sample thermal range");
        check("not recorded yet".equals(PerfStats.summarizeSamples("")),
            "no samples summary");
        check("not recorded yet".equals(PerfStats.summarizeSamples(null)),
            "null samples summary");
        String capped = "";
        for (int i = 1; i <= 10; i++)
            capped = PerfStats.appendSample(capped, i * 5, i, -1, 3);
        check(capped.split(",").length == 3, "samples capped");
        check(capped.startsWith("40:"), "samples keep newest");
        check(PerfStats.summarizeSamples(capped)
                .contains("thermal not available"), "thermal n/a in summary");

        System.out.println("PerfStatsTest pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
