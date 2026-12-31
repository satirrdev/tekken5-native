// SPDX-FileCopyrightText: 2026 Satirr Dev
// SPDX-License-Identifier: GPL-3.0+

package com.armsx2.shell

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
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
 * Tekken 5 Native shell mode (v0.10).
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
    @Volatile private var outputResolution: String = "auto"
    private var controlsView: TouchControlsView? = null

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
        val token = intent.getLongExtra(ShellContract.EXTRA_SESSION_TOKEN, 0L)
        if (token != 0L && token != sessionToken) {
            // A fresh Play press: this is a new session, not a
            // restore of the exited one.
            sessionToken = token
            shellExited = false
        }

        ctlLayout = intent.getStringExtra(ShellContract.EXTRA_CTL_LAYOUT) ?: ""
        ctlSize = intent.getIntExtra(ShellContract.EXTRA_CTL_SIZE, 100)
        ctlOpacity = intent.getIntExtra(ShellContract.EXTRA_CTL_OPACITY, 60)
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
            val renderer = intent.getStringExtra(ShellContract.EXTRA_RENDERER)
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
                    nominalSpeedPercent = 105,
                    frameSkip = intent.getIntExtra(
                        ShellContract.EXTRA_FRAME_SKIP, 1,
                    ).coerceIn(0, 5),
                ),
                audio = g.audio.copy(
                    audioMuted = intent.getBooleanExtra(
                        ShellContract.EXTRA_MUTED, g.audio.audioMuted,
                    ),
                ),
                emuCore = g.emuCore.copy(
                    enableFastBoot = intent.getBooleanExtra(
                        ShellContract.EXTRA_FAST_BOOT, true,
                    ),
                    enableWideScreenPatches = false,
                    enableNoInterlacingPatches = false,
                ),
                graphics = g.graphics.copy(
                    textureFiltering = 1, // Bilinear (Forced)
                    hwMipmap = true,
                    accurateBlendingUnit = 1, // Basic
                    texturePreloading = 2, // Full
                    displayBilinear = 1, // Smooth
                ),
                hwFixes = g.hwFixes.copy(
                    triFilter = 0, // Off
                    maxAnisotropy = 0, // Off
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
                    // v0.12 resolution preset: cap the present
                    // surface at the preset height (hardware
                    // composer upscales the last step) instead of
                    // a full-panel GPU present pass. hwScaler is
                    // forced 0 so the two output levers never stack.
                    hwScaler = 0,
                    screenResOverride = outputResolution,
                ),
                osd = g.osd.copy(
                    osdShowFps = intent.getBooleanExtra(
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
                " ctlSize=$ctlSize ctlOpacity=$ctlOpacity",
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
            NativeApp.setSetting("Pad", "MultitapPort1", "bool", "false")
            NativeApp.setSetting("Pad", "MultitapPort2", "bool", "false")
            NativeApp.commitSettings()
            android.util.Log.i(
                "Tekken5Native",
                "pad config forced: Pad1=DualShock2 multitap off; " +
                    "last overlay input: " + CorePadInput.lastInput +
                    " events=" + CorePadInput.inputEvents,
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
    }

    /**
     * Attach our DualShock 2 touch overlay (plus a small pause
     * button) over the game surface. Call after setContent so the
     * overlay sits on top of the Compose content.
     */
    fun attachOverlay(activity: Activity) {
        if (!active) return
        if (controlsView != null) {
            // Already attached (activity recreated in-process):
            // restyle and keep it on top instead of stacking a
            // second overlay.
            controlsView?.setControlStyle(ctlSize, ctlOpacity, ctlLayout)
            controlsView?.bringToFront()
            return
        }
        val input = CorePadInput()
        padInput = input
        val controls = TouchControlsView(activity)
        controls.setListener(input)
        controls.isClickable = true
        controls.setControlStyle(ctlSize, ctlOpacity, ctlLayout)
        controlsView = controls
        activity.addContentView(
            controls,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val density = activity.resources.displayMetrics.density
        val pause = Button(activity)
        pause.text = "\u275A\u275A"
        pause.setTextColor(Color.WHITE)
        pause.textSize = 15f
        pause.setBackgroundColor(0x66000000)
        pause.setOnClickListener { showPauseDialog(activity) }
        val lp = FrameLayout.LayoutParams(
            (56 * density).toInt(), (44 * density).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        )
        lp.topMargin = (10 * density).toInt()
        activity.addContentView(pause, lp)
        controls.bringToFront()
        pause.bringToFront()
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
