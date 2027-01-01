package id.satirr.tekken5native;

/**
 * Intent contract between our launcher (main process) and the ARMSX2
 * core activity (com.armsx2.Main, running in the ":core" process).
 *
 * v0.9 architecture: this launcher is the only entry point. The core
 * is only the emulation engine (libemucore.so) behind it; its own
 * frontend/library/setup wizard never shows. Play starts the core
 * activity with EXTRA_SHELL=true plus the ISO path in "path" (the
 * core's existing external-launch extra), the prepared BIOS path,
 * and the effective Settings values. The core side reads these in
 * com.armsx2.shell.ShellMode and applies them to its real config
 * (ConfigStore global settings) before booting, so every value here
 * is a setting the core actually honours:
 *   renderer       "auto" | "vulkan" | "opengl"  (OutputSettings.renderer)
 *   fastBoot       skip BIOS startup animation   (EmuCoreSettings.enableFastBoot)
 *   upscaleFloat   internal resolution multiplier (OutputSettings.upscaleFloat)
 *   eeCycleRate    -3..0 EE underclock steps      (CpuSettings.eeCycleRate)
 *   fpsCounter     native OSD FPS                 (OsdSettings.osdShowFps)
 *   muted          audio mute                     (AudioSettings.audioMuted)
 *   frameSkip      0..5, present 1 of every N+1 frames
 *                  (FrameLimitSettings.frameSkip -> NativeApp.setFrameSkip)
 *   aspectRatio    0 Stretch / 1 Auto / 2 4:3 / 3 16:9
 *                  (OutputSettings.aspectRatio)
 *   targetFps      0/30/45/60/90/120 (see EXTRA_TARGET_FPS)
 *   lsfgDllPath    imported Lossless.dll path or ""
 *   startupVideo   preload overlay in the core activity (v0.13)
 *   sessionToken   unique per Play press; lets the core tell a fresh
 *                  Play apart from Android restoring the previous
 *                  session's intent after Exit (v0.10 exit fix).
 * Settings with no real core equivalent are not sent and are not
 * shown as connected in our Settings screen.
 */
public final class ShellContract {
    private ShellContract() {}

    /** Core activity class (com.armsx2.Main extends MainActivityRuntime). */
    public static final String CORE_ACTIVITY = "com.armsx2.Main";

    /** Existing core external-launch extra: path/URI of the game image. */
    public static final String EXTRA_PATH = "path";
    /** Marks a launch from our launcher: shell mode, no ARMSX2 frontend. */
    public static final String EXTRA_SHELL = "id.satirr.tekken5native.SHELL";
    /** Absolute path of the prepared BIOS file in the core BIOS folder. */
    public static final String EXTRA_BIOS_PATH = "id.satirr.tekken5native.BIOS_PATH";
    public static final String EXTRA_RENDERER = "id.satirr.tekken5native.RENDERER";
    public static final String EXTRA_FAST_BOOT = "id.satirr.tekken5native.FAST_BOOT";
    public static final String EXTRA_UPSCALE = "id.satirr.tekken5native.UPSCALE";
    public static final String EXTRA_EE_CYCLE_RATE = "id.satirr.tekken5native.EE_CYCLE_RATE";
    public static final String EXTRA_FPS_COUNTER = "id.satirr.tekken5native.FPS_COUNTER";
    public static final String EXTRA_MUTED = "id.satirr.tekken5native.MUTED";
    /** Frame skipping 0..5 (0 = Off, N = present 1 of every N+1 frames). */
    public static final String EXTRA_FRAME_SKIP = "id.satirr.tekken5native.FRAME_SKIP";
    /** Aspect ratio code: 0 Stretch, 1 Auto, 2 4:3, 3 16:9. */
    public static final String EXTRA_ASPECT_RATIO = "id.satirr.tekken5native.ASPECT_RATIO";
    /** Unique token for this Play press (long). */
    public static final String EXTRA_SESSION_TOKEN = "id.satirr.tekken5native.SESSION_TOKEN";
    /** Present-surface cap for the resolution preset: "auto" or
     *  "WxH" (OutputSettings.screenResOverride, v0.12). Below the
     *  panel height the hardware composer does the final upscale
     *  instead of a full-panel GPU present pass. */
    public static final String EXTRA_OUTPUT_RESOLUTION =
        "id.satirr.tekken5native.OUTPUT_RESOLUTION";
    /** Editable button layout string (ControlLayout, "" = default).
     *  Sent by intent because SharedPreferences caches are
     *  per-process: the ":core" overlay would otherwise read a
     *  stale layout/size/opacity after an edit in the launcher. */
    public static final String EXTRA_CTL_LAYOUT =
        "id.satirr.tekken5native.CTL_LAYOUT";
    public static final String EXTRA_CTL_SIZE =
        "id.satirr.tekken5native.CTL_SIZE";
    public static final String EXTRA_CTL_OPACITY =
        "id.satirr.tekken5native.CTL_OPACITY";
    /** Target FPS (v0.13): 0 Off (default) / 30 / 45 / 60 Native /
     *  90 / 120 Experimental Frame Generation. 30/45 cap presented
     *  FPS (FrameLimitSettings.fpsLimit), 60 sets fpsLimit=0,
     *  90/120 run LSFG (target rate + x2 multiplier, Vulkan).
     *  Any explicit target forces effective frame skipping Off. */
    public static final String EXTRA_TARGET_FPS =
        "id.satirr.tekken5native.TARGET_FPS";
    /** Absolute path of the user's imported Lossless.dll in app
     *  storage ("" = none imported). LSFG reads its shaders from
     *  this file; nothing proprietary ships in the APK. */
    public static final String EXTRA_LSFG_DLL_PATH =
        "id.satirr.tekken5native.LSFG_DLL_PATH";
    /** Startup video preload (v0.13): true = the core activity
     *  shows assets/startup.mp4 as an overlay while the game
     *  boots behind it (game muted until the video ends/skips),
     *  instead of the old serial video activity. */
    public static final String EXTRA_STARTUP_VIDEO =
        "id.satirr.tekken5native.STARTUP_VIDEO";
    /** Cheats master switch (v0.13): EmuCore/EnableCheats. */
    public static final String EXTRA_CHEATS_ENABLED =
        "id.satirr.tekken5native.CHEATS_ENABLED";
    /** String[]: every cheat [Section] name in the user's
     *  imported .pnach files (core "cheats" folder). */
    public static final String EXTRA_CHEAT_NAMES =
        "id.satirr.tekken5native.CHEAT_NAMES";
    /** String[]: subset of EXTRA_CHEAT_NAMES switched ON; written
     *  to the per-game [Cheats] Enable list at Play. */
    public static final String EXTRA_CHEAT_ENABLED_NAMES =
        "id.satirr.tekken5native.CHEAT_ENABLED_NAMES";
    /** String[]: bundled core patch names for this serial (from
     *  the cache the core writes after Play), and the ON subset
     *  for the per-game [Patches] Enable list. */
    public static final String EXTRA_BUNDLED_PATCH_NAMES =
        "id.satirr.tekken5native.BUNDLED_PATCH_NAMES";
    public static final String EXTRA_BUNDLED_PATCH_ENABLED_NAMES =
        "id.satirr.tekken5native.BUNDLED_PATCH_ENABLED_NAMES";
    /** Stick modes (v0.15, ARMSX2 pad settings): "analog" |
     *  "dpad" | "face" per stick. v0.16 default: pure analog on
     *  both sticks (D-Pad / Face Buttons remain selectable). */
    public static final String EXTRA_LEFT_STICK_MODE =
        "id.satirr.tekken5native.LEFT_STICK_MODE";
    public static final String EXTRA_RIGHT_STICK_MODE =
        "id.satirr.tekken5native.RIGHT_STICK_MODE";
    /** Performance preset (v0.17): "balanced" | "mali-low". */
    public static final String EXTRA_PERF_PRESET =
        "id.satirr.tekken5native.PERF_PRESET";
}
