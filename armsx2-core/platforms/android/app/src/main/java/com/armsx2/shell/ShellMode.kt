// SPDX-FileCopyrightText: 2026 Satirr Dev
// SPDX-License-Identifier: GPL-3.0+

package com.armsx2.shell

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.edit
import com.armsx2.EmuState
import com.armsx2.config.ConfigStore
import com.armsx2.runtime.MainActivityRuntime
import id.satirr.tekken5native.CorePadInput
import id.satirr.tekken5native.ShellContract
import id.satirr.tekken5native.TouchControlsView
import kr.co.iefriends.pcsx2.NativeApp
import org.json.JSONObject

/**
 * Tekken 5 Native shell mode (v0.13).
 *
 * Our launcher (id.satirr.tekken5native.MainActivity, main process)
 * is the app's only entry point. This activity (com.armsx2.Main)
 * runs in the ":core" process purely as the emulation engine: when
 * launched with ShellContract.EXTRA_SHELL, the ARMSX2 frontend
 * (library, setup wizard, in-game overlay, built-in touch controls)
 * never shows. Instead our DualShock 2 touch overlay is attached
 * over the game, Back / the pause button opens our small pause
 * dialog, and leaving the game finishes only this activity, which
 * kills only the ":core" process (MainActivityRuntime.onDestroy)
 * and returns to the launcher underneath in the same task.
 *
 * The launcher prepares the ISO/BIOS files and passes the effective
 * Settings as intent extras; [applyIntent] writes them into the
 * core's real config (ConfigStore global settings) before boot, in
 * this process, so no cross-process SharedPreferences writes happen.
 *
 * v0.10: the user's own settings are the locked defaults, written
 * to the global config on every Play (see [applyIntent]) with
 * per-game overrides of the same keys stripped, so nothing left in
 * a per-game blob can silently outrank them. The four values that
 * have no Settings-model field (host VSync, Warn About Unsafe
 * Settings, Turbo/Slow-Motion scalars) are written straight to the
 * native base layer in [applyNativeDefaults], called at boot from
 * MainActivityRuntime.applyRendererPrefs (after native init, so
 * the INI load cannot overwrite them). Exit goes through
 * [exitToLauncher] + the shell branch of
 * MainActivityRuntime.finishApp (finish() of this activity only,
 * never finishAndRemoveTask, which destroyed the whole task
 * including our launcher).
 */
object ShellMode {
    /** True when this process was launched by our launcher. */
    @Volatile
    var active: Boolean = false
        private set

    /**
     * True once the user has chosen Exit (pause dialog, boot-stuck
     * dialog, or the game stopping on its own) in this process.
     * While set, a restored/stale launch intent must not boot the
     * game again; only a fresh Play (new session token) clears it.
     */
    @Volatile
    var shellExited: Boolean = false
        private set

    /** Session token of the current Play press (0 = none/legacy). */
    @Volatile
    private var sessionToken: Long = 0L

    private var padInput: CorePadInput? = null
    private var pauseDialog: AlertDialog? = null

    // v0.12: overlay style/layout forwarded by intent extras from
    // the launcher (SharedPreferences caches are per-process, so
    // reading ctl_* prefs here could serve a stale layout after
    // an edit). Applied in attachOverlay and re-applied when a
    // fresh Play arrives via onNewIntent on the living activity.
    @Volatile private var ctlLayout: String = ""
    @Volatile private var ctlSize: Int = 100
    @Volatile private var ctlOpacity: Int = 60
    // v0.15 ARMSX2 stick modes for the shell overlay.
    @Volatile private var leftStickMode: String = "analog"
    @Volatile private var rightStickMode: String = "analog"
    @Volatile private var outputResolution: String = "auto"
    private var controlsView: TouchControlsView? = null
    private var pauseButton: Button? = null

    // v0.13 Target FPS + LSFG + startup-video preload state.
    @Volatile private var targetFps: Int = 0
    @Volatile private var lsfgDllPath: String = ""
    @Volatile private var startupVideo: Boolean = false
    @Volatile private var userMuted: Boolean = false
    @Volatile private var videoPlaying: Boolean = false
    @Volatile private var videoEnded: Boolean = false
    @Volatile private var videoToken: Long = 0L
    @Volatile private var hostPaused: Boolean = false
    // v0.13 cheats (launcher Cheats menu -> core PNACH system).
    @Volatile private var cheatsEnabled: Boolean = false
    @Volatile private var cheatNames: Array<String> = emptyArray()
    @Volatile private var cheatEnabledNames: Array<String> = emptyArray()
    @Volatile private var bundledNames: Array<String> = emptyArray()
    @Volatile private var bundledEnabledNames: Array<String> = emptyArray()
    private var videoView: FrameLayout? = null
    private var videoSurface: SurfaceView? = null
    private var videoPlayer: MediaPlayer? = null
    private var videoPrepared: Boolean = false
    private var videoPositionMs: Int = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private var videoWatchdog: Runnable? = null

    /** One @@SHELLPAD@@ line to logcat AND emulog (COPY LOG). */
    fun shellPadLog(line: String) {
        android.util.Log.i("Tekken5Native", line)
        runCatching { NativeApp.emulog(line) }
    }

    /**
     * v0.13: ARMSX2 frontend audio (library/pause music, menu SFX,
     * PS2-mode music/sounds) must never load or play in shell
     * mode - it leaked over the game. Enabled flags are forced
     * off in memory only (the user's frontend prefs are not
     * rewritten) and anything already playing is stopped.
     */
    fun stopFrontendAudio() {
        if (!active) return
        runCatching {
            com.armsx2.LibraryMusic.enabled.value = false
            MainActivityRuntime.instance?.let {
                com.armsx2.LibraryMusic.stop(it)
            }
        }
        runCatching {
            com.armsx2.PauseMusic.enabled.value = false
            com.armsx2.PauseMusic.stop()
        }
        runCatching { com.armsx2.MenuSfx.enabled.value = false }
        runCatching {
            com.armsx2.ui.ps2.Ps2Music.enabled.value = false
            com.armsx2.ui.ps2.Ps2Music.stop()
        }
        runCatching { com.armsx2.ui.ps2.Ps2CdAudio.stop() }
    }

    /**
     * Settings keys our launcher owns; per-game overrides of these
     * are dropped on every Play. Names are the flat JSON keys of
     * com.armsx2.config.Settings (field names), verified against
     * Settings.toJson / the per-game diff writer.
     */
    private val SHELL_MANAGED_KEYS = listOf(
        // Launcher Settings choices (user's pick wins, per-game cannot)
        "renderer", "upscaleFloat", "enableFastBoot", "eeCycleRate",
        "osdShowFps", "audioMuted", "orientation", "frameSkip",
        "aspectRatio",
        // Locked v0.10 defaults (the user's settings)
        "textureFiltering", "hwMipmap", "triFilter", "maxAnisotropy",
        "accurateBlendingUnit", "texturePreloading", "fmvAspectRatio",
        "displayBilinear", "enableWideScreenPatches",
        "enableNoInterlacingPatches", "stretchY",
        "eeCycleSkip", "vu1ThreadChoice", "vu1Instant", "fastCDVD",
        "frameLimitEnable", "nominalSpeedPercent",
        // v0.12 resolution preset surface cap (hwScaler forced 0)
        "hwScaler", "screenResOverride",
        // v0.13: boot-hold must never re-arm from an inherited
        // per-game/global value in shell mode.
        "autoProgressiveScan",
        // v0.13 Target FPS / LSFG (shell-owned every Play)
        "fpsLimit", "lsfgEnabled", "lsfgMultiplier", "lsfgDllPath",
        "lsfgTargetRate",
        // v0.13 vertical-line fixes (locked, see applyIntent)
        "enableGameFixes", "manualUserHacks", "alignSprite",
        "enableCheats",
        "halfPixelOffset", "nativeScaling", "textureInsideRt",
    )

    /**
     * Read the shell extras and apply them. Call from
     * MainActivityRuntime.onCreate (and onNewIntent for a fresh
     * Play delivered to the still-alive singleTop activity) right
     * after prefs are initialised and before setup/BIOS/config
     * state is read.
     */
    fun applyIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(ShellContract.EXTRA_SHELL, false) != true) return
        active = true
        // v0.13: frontend audio off+stopped, and tell the native
        // side shell mode is on so the per-game INI strip (Pad
        // sections + InputProfileName) runs even when no staged
        // settings exist for this boot.
        stopFrontendAudio()
        runCatching { NativeApp.setShellMode(true) }
        val token = intent.getLongExtra(ShellContract.EXTRA_SESSION_TOKEN, 0L)
        if (token != 0L && token != sessionToken) {
            // A fresh Play press: this is a new session, not a
            // restore of the exited one.
            sessionToken = token
            shellExited = false
        }

        targetFps = intent.getIntExtra(ShellContract.EXTRA_TARGET_FPS, 0)
            .takeIf { it == 30 || it == 45 || it == 60 || it == 90 || it == 120 }
            ?: 0
        lsfgDllPath = intent.getStringExtra(ShellContract.EXTRA_LSFG_DLL_PATH) ?: ""
        startupVideo = intent.getBooleanExtra(
            ShellContract.EXTRA_STARTUP_VIDEO, false)
        userMuted = intent.getBooleanExtra(ShellContract.EXTRA_MUTED, false)
        cheatsEnabled = intent.getBooleanExtra(
            ShellContract.EXTRA_CHEATS_ENABLED, false)
        cheatNames = intent.getStringArrayExtra(
            ShellContract.EXTRA_CHEAT_NAMES) ?: emptyArray()
        cheatEnabledNames = intent.getStringArrayExtra(
            ShellContract.EXTRA_CHEAT_ENABLED_NAMES) ?: emptyArray()
        bundledNames = intent.getStringArrayExtra(
            ShellContract.EXTRA_BUNDLED_PATCH_NAMES) ?: emptyArray()
        bundledEnabledNames = intent.getStringArrayExtra(
            ShellContract.EXTRA_BUNDLED_PATCH_ENABLED_NAMES)
            ?: emptyArray()
        if (token != 0L && token != videoToken) {
            // Fresh Play: any video from the previous session is
            // stale; tear it down before the new overlay attaches.
            teardownVideo(restoreAudio = false)
            videoEnded = false
            videoToken = token
        }
        ctlLayout = intent.getStringExtra(ShellContract.EXTRA_CTL_LAYOUT) ?: ""
        ctlSize = intent.getIntExtra(ShellContract.EXTRA_CTL_SIZE, 100)
        ctlOpacity = intent.getIntExtra(ShellContract.EXTRA_CTL_OPACITY, 60)
        leftStickMode = intent.getStringExtra(
            ShellContract.EXTRA_LEFT_STICK_MODE)
            ?.takeIf { it == "analog" || it == "dpad" || it == "face" } ?: "analog"
        rightStickMode = intent.getStringExtra(
            ShellContract.EXTRA_RIGHT_STICK_MODE)
            ?.takeIf { it == "analog" || it == "dpad" || it == "face" } ?: "analog"
        // Mirror into the real ARMSX2 pad settings (the user's
        // request: use ARMSX2 pad settings) + ARMSX2 deadzone
        // default 0.05 on both sticks.
        runCatching {
            val cm = com.armsx2.input.ControllerMappings
            cm.setLeftStickMode(when (leftStickMode) {
                "analog" -> com.armsx2.input.ControllerMappings.StickMode.ANALOG
                "face" -> com.armsx2.input.ControllerMappings.StickMode.FACE
                else -> com.armsx2.input.ControllerMappings.StickMode.DPAD
            })
            cm.setRightStickMode(when (rightStickMode) {
                "analog" -> com.armsx2.input.ControllerMappings.StickMode.ANALOG
                "face" -> com.armsx2.input.ControllerMappings.StickMode.FACE
                else -> com.armsx2.input.ControllerMappings.StickMode.DPAD
            })
            cm.setStickDeadzone(true, 0.05f)
            cm.setStickDeadzone(false, 0.05f)
        }
        padInput?.setStickModes(leftStickMode, rightStickMode)
        outputResolution = intent.getStringExtra(
            ShellContract.EXTRA_OUTPUT_RESOLUTION)
            ?.takeIf { it == "auto" || it.matches(Regex("[0-9]{2,4}x[0-9]{2,4}")) }
            ?: "auto"
        // A fresh Play on the still-alive activity must restyle the
        // already-attached overlay, not keep the previous session's.
        controlsView?.setControlStyle(ctlSize, ctlOpacity, ctlLayout)

        // The launcher prepared the BIOS file and the game image, so
        // setup is complete by construction; the wizard must never run.
        val biosPath = intent.getStringExtra(ShellContract.EXTRA_BIOS_PATH)
        MainActivityRuntime.prefs.edit(commit = true) {
            if (!biosPath.isNullOrEmpty()) putString("bios", biosPath)
            putBoolean("setupComplete", true)
            // Shell mode owns the data folder; there is no reused-folder
            // recovery to wait for. Marking it done lets ConfigStore
            // persist our settings on the very first Play (its
            // fresh-install guard otherwise refuses the first save).
            putBoolean("config.migrated.folderReconcile", true)
        }
        MainActivityRuntime.setupComplete.value = true

        // Apply the launcher's Settings plus the locked v0.10
        // defaults to the core's real global config. Values the
        // user can change in our Settings (renderer, upscale, EE
        // cycle rate, frame skipping, aspect ratio, fast boot, FPS
        // counter, mute) come from the intent extras; everything
        // else below is written exactly as the user's settings
        // screenshot on every Play.
        runCatching {
            val g = ConfigStore.loadGlobal()
            val frameGen = targetFps == 90 || targetFps == 120
            // v0.15 gate: without the user's Lossless.dll LSFG
            // cannot run, so do not pay its side effects (forced
            // Vulkan on stock Mali + frame skipping off). The
            // LSFG config below stays enabled so the OSD/log
            // states the unavailable reason honestly.
            val frameGenActive = frameGen &&
                lsfgDllPath.isNotEmpty() &&
                java.io.File(lsfgDllPath).isFile()
            // v0.17 Mali low-end preset: cheapest safe GS levers
            // (same set as the core lowEndPreset snapshot).
            val maliLow = intent.getStringExtra(
                ShellContract.EXTRA_PERF_PRESET) == "mali-low"
            // LSFG lives in the Vulkan present path only.
            val renderer = if (frameGenActive) "vulkan" else
                intent.getStringExtra(ShellContract.EXTRA_RENDERER)
                    ?.takeIf { it == "auto" || it == "vulkan" || it == "opengl" }
                    ?: "vulkan"
            val updated = g.copy(
                cpu = g.cpu.copy(
                    eeCycleRate = intent.getIntExtra(
                        ShellContract.EXTRA_EE_CYCLE_RATE, -3,
                    ).coerceIn(-3, 0),
                    eeCycleSkip = 3,
                    vu1ThreadChoice = 1, // THREAD_ON (MTVU forced on)
                    vu1Instant = true,
                    fastCDVD = false,
                ),
                frameLimit = g.frameLimit.copy(
                    frameLimitEnable = true,
                    // Normal Speed 105% stays exactly as locked;
                    // Target FPS never touches NominalScalar.
                    nominalSpeedPercent = 105,
                    // v0.17: Target FPS 30/45/60 and the user's
                    // frame skipping work together (cap = ceiling,
                    // skipping = fewer presents). Only active
                    // LSFG frame generation forces skipping Off.
                    frameSkip = if (frameGenActive) 0 else
                        intent.getIntExtra(
                            ShellContract.EXTRA_FRAME_SKIP, 1,
                        ).coerceIn(0, 5),
                    // 30/45/60 cap presented FPS (v0.15: 60 is a
                    // real cap; Normal Speed 105% otherwise
                    // presents ~63). 90/120 LSFG run uncapped.
                    fpsLimit = if (targetFps == 30 || targetFps == 45 ||
                        targetFps == 60) targetFps else 0,
                ),
                audio = g.audio.copy(
                    // Startup-video preload: game muted while the
                    // video plays, restored to the user's mute
                    // choice when it ends/skips (endVideo).
                    audioMuted = userMuted ||
                        (startupVideo && !videoEnded),
                ),
                emuCore = g.emuCore.copy(
                    enableFastBoot = intent.getBooleanExtra(
                        ShellContract.EXTRA_FAST_BOOT, true,
                    ),
                    enableWideScreenPatches = false,
                    enableNoInterlacingPatches = false,
                    // v0.13 vertical lines: GameDB fixes on.
                    enableGameFixes = true,
                    // v0.13 cheats master (launcher Cheats menu).
                    enableCheats = cheatsEnabled,
                ),
                graphics = g.graphics.copy(
                    // v0.13 vertical lines: PS2 texture filtering
                    // (2), not Bilinear Forced (1).
                    textureFiltering = 2, // PS2
                    hwMipmap = !maliLow,
                    accurateBlendingUnit = if (maliLow) 0 else 1,
                    texturePreloading = if (maliLow) 1 else 2,
                    displayBilinear = 1, // Smooth
                    // v0.13 LSFG: only for 90/120, x2, target rate
                    // = target. Enabled even without a DLL so the
                    // core's LSFG OSD line states the reason
                    // (unavailable) instead of staying silent; the
                    // shell log below names the exact cause.
                    lsfgEnabled = frameGen,
                    lsfgMultiplier = if (frameGen) 2 else g.graphics.lsfgMultiplier,
                    lsfgDllPath = lsfgDllPath,
                    lsfgTargetRate = if (frameGen) targetFps else 0,
                ),
                hwFixes = g.hwFixes.copy(
                    triFilter = 0, // Off
                    maxAnisotropy = 0, // Off
                    // v0.13 vertical-line fixes, locked. Manual
                    // user hacks stay off; Android individual
                    // hardware fixes apply these regardless
                    // (AndroidIndividualHardwareFixes in applyTo).
                    manualUserHacks = false,
                    alignSprite = true,
                    halfPixelOffset = 4, // Native
                    nativeScaling = 1,
                    textureInsideRt = 1,
                    gpuPaletteConversion = false,
                ),
                display = g.display.copy(
                    hwRov = false,
                ),
                output = g.output.copy(
                    renderer = renderer,
                    upscaleFloat = intent.getFloatExtra(
                        ShellContract.EXTRA_UPSCALE, 1.0f,
                    ).coerceIn(0.25f, 8.0f),
                    aspectRatio = intent.getIntExtra(
                        ShellContract.EXTRA_ASPECT_RATIO, 0,
                    ).coerceIn(0, 3), // 0 Stretch / 1 Auto / 2 4:3 / 3 16:9
                    fmvAspectRatio = 0, // Off
                    stretchY = 100,
                    orientation = 1, // landscape, like our launcher
                    // No Triangle+Cross boot-hold in shell mode.
                    autoProgressiveScan = false,
                    // v0.12 resolution preset: cap the present
                    // surface at the preset height (hardware
                    // composer upscales the last step) instead of
                    // a full-panel GPU present pass. hwScaler is
                    // forced 0 so the two output levers never stack.
                    hwScaler = 0,
                    screenResOverride = outputResolution,
                ),
                osd = g.osd.copy(
                    // Presented-FPS OSD: explicit Target FPS forces
                    // the counter on (LSFG line shows the presented
                    // rate for 90/120; cap annotation for 30/45).
                    osdShowFps = targetFps != 0 || intent.getBooleanExtra(
                        ShellContract.EXTRA_FPS_COUNTER, g.osd.osdShowFps,
                    ),
                ),
            )
            ConfigStore.saveGlobal(updated)
            stripPerGameOverrides()
        }.onFailure {
            android.util.Log.w("Tekken5Native", "shell settings apply failed", it)
        }
        android.util.Log.i(
            "Tekken5Native",
            "shell mode: launcher launch, bios=$biosPath " +
                "renderer=${intent.getStringExtra(ShellContract.EXTRA_RENDERER)} " +
                "upscale=${intent.getFloatExtra(ShellContract.EXTRA_UPSCALE, 1.0f)} " +
                "frameSkip=${intent.getIntExtra(ShellContract.EXTRA_FRAME_SKIP, 1)} " +
                "aspect=${intent.getIntExtra(ShellContract.EXTRA_ASPECT_RATIO, 0)} " +
                "fastBoot=${intent.getBooleanExtra(ShellContract.EXTRA_FAST_BOOT, true)} " +
                "outputRes=$outputResolution ctlLayout=" +
                (if (ctlLayout.isEmpty()) "default" else "custom") +
                " ctlSize=$ctlSize ctlOpacity=$ctlOpacity" +
                " targetFps=$targetFps startupVideo=$startupVideo" +
                " userMuted=$userMuted",
        )
        shellPadLog(
            "@@SHELLPAD@@ apply-intent targetFps=$targetFps " +
                "frameSkipEffective=" +
                intent.getIntExtra(ShellContract.EXTRA_FRAME_SKIP, 1) +
                " perfPreset=" +
                (intent.getStringExtra(ShellContract.EXTRA_PERF_PRESET)
                    ?: "balanced") +
                " fpsLimit=" +
                (if (targetFps == 30 || targetFps == 45 ||
                    targetFps == 60) targetFps else 0) +
                " lsfg=" + (targetFps == 90 || targetFps == 120) +
                " lsfgDll=" + when {
                    lsfgDllPath.isEmpty() -> "none-imported"
                    java.io.File(lsfgDllPath).isFile() -> "imported"
                    else -> "missing-file"
                } +
                " textureFiltering=2 alignSprite=true halfPixelOffset=4" +
                " nativeScaling=1 textureInsideRt=1 manualUserHacks=false" +
                " enableGameFixes=true blending=1 autoProgressiveScan=false" +
                " startupVideo=$startupVideo token=$sessionToken" +
                " cheats=$cheatsEnabled cheatNames=${cheatNames.size}" +
                " cheatOn=${cheatEnabledNames.size}" +
                " bundledOn=${bundledEnabledNames.size}",
        )
    }

    /**
     * Locked defaults with no Settings-model field, written to the
     * native base layer: Host VSync OFF (EmuCore/GS/VsyncEnable —
     * deliberately not DisplaySettings.panelSync, a different
     * setting), Warn About Unsafe Settings ON, Turbo scalar 2.0,
     * Slow-Motion scalar 1.0 (native default is 0.5, so this must
     * be written). Call at boot after native init and after
     * Settings.applyTo (MainActivityRuntime.applyRendererPrefs);
     * applyTo never writes these keys, so they stand.
     *
     * Note: "Affinity Performance Cores" from the user's settings
     * has no key in this core (affinityMode is retired, see
     * ConfigStore RETIRED_GAME_FIELDS); no fake setting is written.
     */
    fun applyNativeDefaults() {
        if (!active) return
        runCatching {
            NativeApp.setSetting("EmuCore/GS", "VsyncEnable", "bool", "false")
            NativeApp.setSetting("EmuCore", "WarnAboutUnsafeSettings", "bool", "true")
            NativeApp.setSetting("Framerate", "TurboScalar", "float", "2.0")
            NativeApp.setSetting("Framerate", "SlomoScalar", "float", "1.0")
            // v0.12 input fix: force controller port 1 to a
            // DualShock2 with multitap off, every Play, before the
            // VM boots. The shell never wrote Pad1 before, so an
            // inherited INI (e.g. from the v0.8 frontend era)
            // storing Pad1/Type=None made every overlay press fall
            // into a pad the game never reads: buttons showed and
            // lit up, nothing reached the game. Pad2..Pad8 were
            // already forced by the runtime; port 0 was the hole.
            NativeApp.setSetting("Pad1", "Type", "string", "DualShock2")
            NativeApp.setSetting("Pad1", "AxisScale", "float", "1.33")
            NativeApp.setSetting("Pad1", "ButtonDeadzone", "float", "0")
            NativeApp.setSetting("Pad1", "Deadzone", "float", "0")
            // v0.13: BASE layer alone was not enough - the per-game
            // GAME layer and an InputProfileName INPUT layer sat
            // above it. Those are stripped natively before load
            // (OWNED_GAME_INI_SECTIONS + shell strip); here every
            // other slot is forced off in BASE too, multitap
            // included, whatever inherited prefs say.
            for (slot in 2..8) {
                NativeApp.setSetting("Pad$slot", "Type", "string", "None")
                NativeApp.setSetting("Pad$slot", "Deadzone", "float", "0")
                NativeApp.setSetting("Pad$slot", "AxisScale", "float", "1.33")
                NativeApp.setSetting("Pad$slot", "ButtonDeadzone", "float", "0")
            }
            NativeApp.setSetting("Pad", "MultitapPort1", "bool", "false")
            NativeApp.setSetting("Pad", "MultitapPort2", "bool", "false")
            NativeApp.commitSettings()
            // Startup-video mute race: applyTo just pushed the
            // global mute; re-assert the video state on top.
            if (startupVideo) {
                runCatching {
                    NativeApp.setAudioMuted(!videoEnded || userMuted)
                }
            }
            // v0.15 Target FPS: re-assert cap + frame skip directly
            // on the native present path after applyTo, so no later
            // settings reload can silently drop them, and log the
            // effective values for Diagnostics/COPY LOG.
            val effFpsLimit = if (targetFps == 30 || targetFps == 45 ||
                targetFps == 60) targetFps else 0
            val effFrameSkip = ConfigStore.loadGlobal().frameLimit.frameSkip
            runCatching { NativeApp.setFpsCap(effFpsLimit) }
            runCatching { NativeApp.setFrameSkip(effFrameSkip) }
            shellPadLog(
                "@@SHELLPAD@@ target-fps-effective target=$targetFps" +
                    " fpsLimit=$effFpsLimit frameSkip=$effFrameSkip" +
                    " nominalSpeedPercent=105 lsfg=" +
                    (targetFps == 90 || targetFps == 120) +
                    " lsfgDll=" + when {
                        lsfgDllPath.isEmpty() -> "none-imported"
                        java.io.File(lsfgDllPath).isFile() -> "imported"
                        else -> "missing-file"
                    },
            )
            shellPadLog(
                "@@SHELLPAD@@ apply-native-defaults Pad1=DualShock2 " +
                    "Pad2-8=None multitap=off touchPlayer=0 " +
                    "stickModes=" + CorePadInput.stickModes +
                    " lastAxes=" + CorePadInput.lastAxes +
                    " peakAxes=" + CorePadInput.peakAxes +
                    " lastInput=" + CorePadInput.lastInput +
                    " events=" + CorePadInput.inputEvents +
                    " videoPlaying=$videoPlaying videoEnded=$videoEnded",
            )
        }.onFailure {
            android.util.Log.w("Tekken5Native", "shell native defaults failed", it)
        }
    }

    /**
     * Whether a launch intent must be ignored instead of booting:
     * after Exit, Android can recreate this activity with the
     * previous session's intent (same session token, still carrying
     * the game path); booting from it is the "exit returns to the
     * game" bug. A fresh Play carries a new token and is let
     * through (and clears [shellExited] in [applyIntent]).
     */
    fun shouldIgnoreLaunch(intent: Intent?): Boolean {
        if (!active || !shellExited) return false
        val token = intent?.getLongExtra(ShellContract.EXTRA_SESSION_TOKEN, 0L) ?: 0L
        return token == 0L || token == sessionToken
    }

    /**
     * The one shell exit route (pause dialog, boot-stuck dialog,
     * game stopped on its own): latch [shellExited] so no stale
     * intent can reboot the game, drop the game path from this
     * activity's intent so a recreation has nothing to boot, then
     * stop the VM cleanly via MainActivityRuntime.exitApp, whose
     * shell finish path finishes only this activity and reveals
     * our launcher underneath.
     */
    fun exitToLauncher(activity: Activity) {
        if (!active) {
            MainActivityRuntime.exitApp()
            return
        }
        shellExited = true
        teardownVideo(restoreAudio = false)
        padInput?.releaseAll()
        runCatching {
            val clean = Intent(activity.intent)
            clean.removeExtra(ShellContract.EXTRA_PATH)
            clean.removeExtra("game")
            clean.removeExtra("rom")
            clean.removeExtra("uri")
            activity.intent = clean
        }
        MainActivityRuntime.exitApp()
    }

    /**
     * Drop shell-managed keys from every per-game settings blob, so a
     * per-game override left by the old frontend cannot silently
     * outrank the launcher's Settings.
     */
    private fun stripPerGameOverrides() {
        val prefs = MainActivityRuntime.prefs
        val edits = mutableMapOf<String, String>()
        for ((key, value) in prefs.all) {
            if (!key.startsWith("config.game.") || value !is String) continue
            runCatching {
                val blob = JSONObject(value)
                var changed = false
                for (managed in SHELL_MANAGED_KEYS) {
                    if (blob.has(managed)) {
                        blob.remove(managed)
                        changed = true
                    }
                }
                if (changed) edits[key] = blob.toString()
            }
        }
        if (edits.isNotEmpty()) {
            prefs.edit(commit = true) {
                for ((key, value) in edits) putString(key, value)
            }
        }
        shellPadLog(
            "@@SHELLPAD@@ strip-per-game-json blobs=" + edits.size +
                " keys=" + SHELL_MANAGED_KEYS.size,
        )
    }

    /**
     * v0.13 cheats: once the VM is up (serial/CRC known), write
     * the launcher's per-cheat ON/OFF choices into the per-game
     * [Cheats]/[Patches] Enable lists through the core's own
     * setEnabledPatches, reload patches, and log the active
     * count. Also cache the bundled patches database names for
     * this serial so the launcher Cheats menu can list them.
     * Called from the runtime boot path; runs on its own thread
     * because reloadPatches blocks on the CPU thread.
     */
    fun applyCheatsAsync() {
        if (!active) return
        val token = sessionToken
        Thread {
            var waited = 0L
            while (!NativeApp.hasActiveVM() && waited < 60_000L) {
                Thread.sleep(250)
                waited += 250
            }
            if (!NativeApp.hasActiveVM() || token != sessionToken) {
                shellPadLog("@@SHELLPAD@@ cheats skipped vm-not-valid")
                return@Thread
            }
            runCatching {
                val serial = NativeApp.getGameSerial()
                val crc = NativeApp.getGameCRC()
                // v0.14: never reloadPatches mid-boot when there is
                // nothing to apply. v0.13 did this every Play even
                // with cheats off/empty, racing the boot thread's
                // own ApplySettings. Bundled names are still cached
                // for the launcher menu.
                if (!cheatsEnabled && cheatNames.isEmpty() &&
                    bundledNames.isEmpty()) {
                    shellPadLog(
                        "@@SHELLPAD@@ cheats skipped nothing-to-apply" +
                            " serial=$serial crc=$crc")
                    cacheBundledPatchNames(serial)
                    return@runCatching
                }
                if (token != sessionToken || !NativeApp.hasActiveVM()) {
                    shellPadLog("@@SHELLPAD@@ cheats skipped session-ended")
                    return@runCatching
                }
                val okCheats = NativeApp.setEnabledPatches(
                    true, cheatNames, cheatEnabledNames,
                    emptyArray(), serial, crc)
                val okBundled = if (bundledNames.isEmpty()) true else
                    NativeApp.setEnabledPatches(
                        false, bundledNames, bundledEnabledNames,
                        emptyArray(), serial, crc)
                val activeCount = NativeApp.reloadPatches()
                shellPadLog(
                    "@@SHELLPAD@@ cheats applied master=$cheatsEnabled" +
                        " serial=$serial crc=$crc" +
                        " names=${cheatNames.size}" +
                        " on=${cheatEnabledNames.joinToString(",")}" +
                        " bundledOn=${bundledEnabledNames.size}" +
                        " writeOk=$okCheats/$okBundled" +
                        " activeCheats=$activeCount")
                cacheBundledPatchNames(serial)
            }.onFailure {
                shellPadLog("@@SHELLPAD@@ cheats failed ${it.message}")
            }
        }.start()
    }

    private fun cacheBundledPatchNames(serial: String?) {
        if (serial.isNullOrBlank()) return
        runCatching {
            val pairs = NativeApp.getBundledPnachFiles(serial)
                ?: return
            val names = LinkedHashSet<String>()
            var i = 1
            while (i < pairs.size) {
                val text = String(pairs[i], Charsets.UTF_8)
                for (line in text.lineSequence()) {
                    val t = line.trim()
                    if (t.length > 2 && t.startsWith("[") &&
                        t.endsWith("]")) {
                        names.add(t.substring(1, t.length - 1).trim())
                    }
                }
                i += 2
            }
            val activity = MainActivityRuntime.instance ?: return
            val ext = activity.getExternalFilesDir(null) ?: return
            java.io.File(ext, "tekken5-bundled-patches.txt")
                .writeText(names.joinToString("\n"))
            shellPadLog(
                "@@SHELLPAD@@ bundled-patches serial=$serial" +
                    " names=${names.size}")
        }
    }

    /**
     * Attach our DualShock 2 touch overlay (plus a small pause
     * button, plus the startup-video preload overlay when
     * enabled) over the game surface. Call after setContent so
     * the overlay sits on top of the Compose content.
     *
     * v0.13 parent-aware: on activity recreate the views can
     * still be parented to the dead activity; the old code saw
     * controlsView != null, brought it to front in the dead
     * window, and the new activity had no overlay at all. Any
     * view whose parent is not this activity's content is
     * detached and re-added here.
     */
    fun attachOverlay(activity: Activity) {
        if (!active) return
        val content = activity.findViewById<ViewGroup>(
            android.R.id.content)
        fun ensureAttached(view: View, lp: FrameLayout.LayoutParams) {
            val parent = view.parent as? ViewGroup
            if (parent === content) {
                view.bringToFront()
                return
            }
            parent?.removeView(view)
            activity.addContentView(view, lp)
        }
        val full = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        var controls = controlsView
        if (controls == null) {
            val input = CorePadInput()
            input.setStickModes(leftStickMode, rightStickMode)
            padInput = input
            controls = TouchControlsView(activity)
            controls.setListener(input)
            controls.isClickable = true
            controlsView = controls
        }
        controls.setControlStyle(ctlSize, ctlOpacity, ctlLayout)
        ensureAttached(controls, full)
        val density = activity.resources.displayMetrics.density
        var pause = pauseButton
        if (pause == null) {
            pause = Button(activity)
            pause.text = "\u275A\u275A"
            pause.setTextColor(Color.WHITE)
            pause.textSize = 15f
            pause.setBackgroundColor(0x66000000)
            pauseButton = pause
        }
        pause.setOnClickListener { showPauseDialog(activity) }
        val lp = FrameLayout.LayoutParams(
            (56 * density).toInt(), (44 * density).toInt(),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        )
        lp.topMargin = (10 * density).toInt()
        ensureAttached(pause, lp)
        controls.bringToFront()
        pause.bringToFront()
        shellPadLog(
            "@@SHELLPAD@@ attach-overlay parent-ok=" +
                (controls.parent === content) +
                " startupVideo=$startupVideo videoEnded=$videoEnded",
        )
        // Startup video preloads over the booting game; controls
        // stay hidden until it ends/skips.
        if (startupVideo && !videoEnded && !shellExited) {
            attachVideoOverlay(activity, content)
        } else {
            setControlsVisible(true)
        }
    }

    private fun setControlsVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        controlsView?.visibility = v
        pauseButton?.visibility = v
    }

    // ---- Startup video preload (v0.13) ----
    // The core activity boots the game behind this overlay; the
    // game is muted while the video plays and unmuted to the
    // user's choice when it finishes/skips, landing straight
    // in-game. Tap skips, Back exits (showPauseDialog), a 15 s
    // watchdog and any playback error end the video, never the
    // game. Callbacks carry the session token so a stale video
    // from a previous Play can never touch the new session.

    private fun attachVideoOverlay(activity: Activity, content: ViewGroup) {
        var root = videoView
        if (root == null) {
            root = FrameLayout(activity)
            root.setBackgroundColor(Color.BLACK)
            val surface = SurfaceView(activity)
            videoSurface = surface
            root.addView(surface, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER,
            ))
            val hint = TextView(activity)
            hint.text = "Tap to skip"
            hint.setTextColor(0xAAFFFFFF.toInt())
            hint.textSize = 13f
            val density = activity.resources.displayMetrics.density
            val hintLp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            )
            hintLp.setMargins(0, 0, (20 * density).toInt(),
                (16 * density).toInt())
            root.addView(hint, hintLp)
            videoView = root
            surface.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    startVideoPlayback(activity, holder)
                }
                override fun surfaceChanged(holder: SurfaceHolder,
                    format: Int, width: Int, height: Int) {}
                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    runCatching { videoPlayer?.setSurface(null) }
                }
            })
        }
        val token = videoToken
        root.setOnClickListener { endVideo(token, "skip") }
        val parent = root.parent as? ViewGroup
        if (parent !== content) {
            parent?.removeView(root)
            activity.addContentView(root, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        root.bringToFront()
        setControlsVisible(false)
        videoPlaying = true
        // v0.14 hotfix: do NOT call NativeApp.setAudioMuted here.
        // attachOverlay runs synchronously in onCreate, before the
        // async native init installs the base settings layer;
        // setAudioMuted -> Host::SetBaseBoolSettingValue dereferenced
        // that null layer and SIGSEGV'd the :core process (v0.13
        // Play -> black screen -> force close on the user's phone).
        // The mute is already declared in config (applyIntent) and
        // re-asserted in applyNativeDefaults once native is ready;
        // the game makes no sound before boot anyway.
        videoWatchdog?.let { mainHandler.removeCallbacks(it) }
        val watchdog = Runnable { endVideo(token, "watchdog") }
        videoWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 15_000)
        shellPadLog("@@SHELLPAD@@ startup-video overlay token=$token")
        // Surface may already exist (recreate re-attach).
        val holder = videoSurface?.holder
        if (holder?.surface?.isValid == true && videoPlayer == null) {
            startVideoPlayback(activity, holder)
        }
    }

    private fun startVideoPlayback(activity: Activity,
            holder: SurfaceHolder) {
        if (!videoPlaying || shellExited || videoPlayer != null) return
        val token = videoToken
        runCatching {
            val player = MediaPlayer()
            videoPlayer = player
            activity.assets.openFd("startup.mp4").use { afd ->
                player.setDataSource(afd.fileDescriptor,
                    afd.startOffset, afd.length)
            }
            player.setSurface(holder.surface)
            player.setOnPreparedListener { mp ->
                videoPrepared = true
                fitVideoSurface(activity, mp.videoWidth, mp.videoHeight)
                if (videoPositionMs > 0) {
                    runCatching { mp.seekTo(videoPositionMs) }
                }
                if (videoPlaying && !hostPaused && token == videoToken) {
                    runCatching { mp.start() }
                }
            }
            player.setOnCompletionListener { endVideo(token, "complete") }
            player.setOnErrorListener { _, _, _ ->
                endVideo(token, "error")
                true
            }
            player.prepareAsync()
        }.onFailure { endVideo(token, "error") }
    }

    private fun fitVideoSurface(activity: Activity,
            videoW: Int, videoH: Int) {
        val surface = videoSurface ?: return
        if (videoW <= 0 || videoH <= 0) return
        val dm = activity.resources.displayMetrics
        val scale = maxOf(dm.widthPixels.toFloat() / videoW,
            dm.heightPixels.toFloat() / videoH)
        surface.layoutParams = FrameLayout.LayoutParams(
            Math.round(videoW * scale), Math.round(videoH * scale),
            Gravity.CENTER,
        )
    }

    /** Video finished/skipped/failed: reveal the game, unmute. */
    private fun endVideo(token: Long, why: String) {
        if (token != videoToken || videoEnded) return
        videoEnded = true
        teardownVideo(restoreAudio = true)
        setControlsVisible(true)
        shellPadLog("@@SHELLPAD@@ startup-video end why=$why " +
            "userMuted=$userMuted")
    }

    private fun teardownVideo(restoreAudio: Boolean) {
        videoWatchdog?.let { mainHandler.removeCallbacks(it) }
        videoWatchdog = null
        videoPlaying = false
        videoPrepared = false
        videoPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    videoPositionMs = player.currentPosition
                }
            }
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        videoPlayer = null
        videoView?.let { root ->
            (root.parent as? ViewGroup)?.removeView(root)
        }
        videoView = null
        videoSurface = null
        if (restoreAudio) {
            // Gate on native readiness: an early tap-skip/player
            // error can end the video before native init finishes,
            // and setAudioMuted pre-init was the v0.13 crash.
            // applyNativeDefaults re-asserts from videoEnded.
            if (MainActivityRuntime.nativeReady.value) {
                runCatching { NativeApp.setAudioMuted(userMuted) }
            } else {
                shellPadLog("@@SHELLPAD@@ startup-video unmute deferred native-not-ready")
            }
            // Keep the persisted global in step so a later settings
            // reload cannot re-mute a game the video already freed.
            runCatching {
                val g = ConfigStore.loadGlobal()
                if (g.audio.audioMuted != userMuted) {
                    ConfigStore.saveGlobal(
                        g.copy(audio = g.audio.copy(audioMuted = userMuted)))
                }
            }
        }
    }

    /** Host paused (Home/sleep): pause the video with the game. */
    fun onHostPause() {
        if (!active) return
        hostPaused = true
        if (videoPlaying && videoPrepared) {
            runCatching {
                videoPlayer?.let {
                    if (it.isPlaying) {
                        videoPositionMs = it.currentPosition
                        it.pause()
                    }
                }
            }
        }
        stopFrontendAudio()
    }

    /** Host resumed: video continues; frontend audio stays off. */
    fun onHostResume() {
        if (!active) return
        hostPaused = false
        stopFrontendAudio()
        if (videoPlaying && videoPrepared && !shellExited) {
            runCatching { videoPlayer?.start() }
        }
        // Held buttons across a Home/sleep cycle re-assert too.
        runCatching {
            com.armsx2.ui.touch.TouchControls.shellReassertHeld()
        }
    }

    /**
     * Our pause dialog: Resume, or Exit back to the launcher.
     * Exit goes through [exitToLauncher], which stops the VM
     * cleanly (memcard/savestate flush) and finishes only this
     * activity; onDestroy then kills only the ":core" process and
     * our launcher underneath is revealed.
     */
    fun showPauseDialog(activity: Activity) {
        if (!active || activity.isFinishing) return
        // Back during the startup video exits to the launcher.
        if (videoPlaying) {
            exitToLauncher(activity)
            return
        }
        if (shellExited) {
            exitToLauncher(activity)
            return
        }
        if (pauseDialog?.isShowing == true) return
        padInput?.releaseAll()
        val wasRunning = MainActivityRuntime.eState.value == EmuState.RUNNING
        if (wasRunning) {
            MainActivityRuntime.userHeldPause.value = true
            MainActivityRuntime.pauseForOverlay()
        }
        pauseDialog = AlertDialog.Builder(activity)
            .setTitle("Tekken 5 Native")
            .setMessage("Game paused.")
            .setPositiveButton("Resume") { _, _ ->
                if (wasRunning && !shellExited) MainActivityRuntime.resume()
            }
            .setNegativeButton("Exit to launcher") { _, _ ->
                exitToLauncher(activity)
            }
            .setOnCancelListener {
                if (wasRunning && !shellExited) MainActivityRuntime.resume()
            }
            .show()
    }

    /**
     * The game has not started after a long wait (boot failure, bad
     * BIOS/ISO, or a very slow first init). Offer a way back to the
     * launcher instead of an endless "Starting" screen; waiting
     * longer is also possible.
     */
    fun showBootStuckDialog(activity: Activity) {
        if (!active || activity.isFinishing) return
        if (shellExited) {
            exitToLauncher(activity)
            return
        }
        if (pauseDialog?.isShowing == true) return
        pauseDialog = AlertDialog.Builder(activity)
            .setTitle("Tekken 5 Native")
            .setMessage(
                "The game has not started yet. This can happen with an " +
                    "incompatible BIOS or ISO, or a very slow first start. " +
                    "You can keep waiting, or go back to the launcher and " +
                    "check Settings > Diagnostics (core log).",
            )
            .setPositiveButton("Keep waiting", null)
            .setNegativeButton("Exit to launcher") { _, _ ->
                exitToLauncher(activity)
            }
            .show()
    }
}
