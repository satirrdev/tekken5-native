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
import org.json.JSONObject

/**
 * Tekken 5 Native shell mode (v0.9).
 *
 * Our launcher (id.satirr.tekken5native.MainActivity, main process)
 * is the app's only entry point. This activity (com.armsx2.Main)
 * runs in the ":core" process purely as the emulation engine: when
 * launched with ShellContract.EXTRA_SHELL, the ARMSX2 frontend
 * (library, setup wizard, in-game overlay, built-in touch controls)
 * never shows. Instead our DualShock 2 touch overlay is attached
 * over the game, Back / the pause button opens our small pause
 * dialog, and leaving the game finishes this activity, which kills
 * only the ":core" process (MainActivityRuntime.onDestroy) and
 * returns to the launcher.
 *
 * The launcher prepares the ISO/BIOS files and passes the effective
 * Settings as intent extras; [applyIntent] writes them into the
 * core's real config (ConfigStore global settings) before boot, in
 * this process, so no cross-process SharedPreferences writes happen.
 */
object ShellMode {
    /** True when this process was launched by our launcher. */
    @Volatile
    var active: Boolean = false
        private set

    private var padInput: CorePadInput? = null
    private var pauseDialog: AlertDialog? = null

    /** Settings keys our launcher owns; per-game overrides of these are dropped. */
    private val SHELL_MANAGED_KEYS = listOf(
        "renderer", "upscaleFloat", "enableFastBoot", "eeCycleRate",
        "osdShowFps", "audioMuted", "orientation",
    )

    /**
     * Read the shell extras and apply them. Call from
     * MainActivityRuntime.onCreate right after prefs are initialised
     * and before setup/BIOS/config state is read.
     */
    fun applyIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(ShellContract.EXTRA_SHELL, false) != true) return
        active = true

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

        // Apply the launcher's Settings to the core's real global config.
        runCatching {
            val g = ConfigStore.loadGlobal()
            val renderer = intent.getStringExtra(ShellContract.EXTRA_RENDERER)
                ?.takeIf { it == "auto" || it == "vulkan" || it == "opengl" }
                ?: g.output.renderer
            val updated = g.copy(
                cpu = g.cpu.copy(
                    eeCycleRate = intent.getIntExtra(
                        ShellContract.EXTRA_EE_CYCLE_RATE, g.cpu.eeCycleRate,
                    ).coerceIn(-3, 0),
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
                ),
                output = g.output.copy(
                    renderer = renderer,
                    upscaleFloat = intent.getFloatExtra(
                        ShellContract.EXTRA_UPSCALE, g.output.upscaleFloat,
                    ).coerceIn(0.25f, 5.0f),
                    orientation = 1, // landscape, like our launcher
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
                "fastBoot=${intent.getBooleanExtra(ShellContract.EXTRA_FAST_BOOT, true)}",
        )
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
        val input = CorePadInput()
        padInput = input
        val controls = TouchControlsView(activity)
        controls.setListener(input)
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
    }

    /**
     * Our pause dialog: Resume, or Exit back to the launcher.
     * Exit goes through MainActivityRuntime.exitApp(), which stops
     * the VM cleanly (memcard/savestate flush) and finishes this
     * activity; onDestroy then kills only the ":core" process.
     */
    fun showPauseDialog(activity: Activity) {
        if (!active || activity.isFinishing) return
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
                if (wasRunning) MainActivityRuntime.resume()
            }
            .setNegativeButton("Exit to launcher") { _, _ ->
                MainActivityRuntime.exitApp()
            }
            .setOnCancelListener {
                if (wasRunning) MainActivityRuntime.resume()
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
                MainActivityRuntime.exitApp()
            }
            .show()
    }
}
