package id.satirr.tekken5native;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.File;

/**
 * Core activity: fullscreen landscape, a SurfaceView for the ARMSX2
 * core render + a multi-touch DualShock 2 style touch-control
 * overlay on top (D-pad, both analog sticks, Triangle/Circle/
 * Cross/Square, L1/L2/R1/R2, Select/Start, L3/R3 by double-tapping
 * a stick). Play from the launcher always enters here.
 *
 * Shell only (stage 8): the previous in-house engine is discarded
 * and not packaged. Play forwards the imported ISO path, BIOS path,
 * memory-card path and effective settings to the ARMSX2 core via
 * Armsx2Core (see ARMSX2-CORE-CONTRACT.md), with no verification
 * step. Honest states shown inside this activity (not a dialog):
 * - No ISO imported yet -> "Waiting for ISO" + Back / Import ISO.
 * - ISO imported but no BIOS -> "BIOS missing" guide panel (stage 9:
 *   why there is no skip-BIOS, the same AetherSX2 BIOS file works,
 *   where it usually is) + Back / Import BIOS. The core is not
 *   started in this state, so Play never crashes or dead-ends.
 * - ARMSX2 core not installed in this shell build -> surface +
 *   overlay are shown and a panel says so plainly; touch buttons
 *   still light up. Nothing pretends the game is running.
 * - Core installed -> nativeInit(iso, bios, memcard, settingsJson);
 *   surface/input/lifecycle are forwarded to the core.
 *
 * Second-session safeguard: every Play re-reads settings fresh,
 * resets session samples/state, and onDestroy shuts the core down
 * and clears all activity state, so leaving and playing again
 * cannot inherit stale shell state. The core contract requires
 * nativeShutdown to stop emulation fully and a later nativeInit in
 * the same process to start cleanly.
 * All user-visible text is in English.
 */
public class RuntimeActivity extends Activity implements SurfaceHolder.Callback {
    public static final int RESULT_IMPORT_ISO = RESULT_FIRST_USER;
    public static final int RESULT_IMPORT_BIOS = RESULT_FIRST_USER + 1;

    SharedPreferences prefs;
    TouchControlsView controls;
    TextView statusView;
    LinearLayout centerPanel;
    boolean coreStarted;
    final java.util.Set<String> prevPressed = new java.util.HashSet<>();

    /** Overlay element name -> DualShock 2 button code (PadMapping, host-tested). */
    static int buttonCode(String name) { return PadMapping.buttonCode(name); }
    final Handler ui = new Handler(Looper.getMainLooper());
    long sessionStartElapsedMs;   // wall-clock (elapsedRealtime) at Play
    long sessionStartFrame;       // guest frame counter at Play
    // Stage 8 session recording: persistent session number, fps-over-
    // time samples (about every 5 s, with thermal status), so the
    // next COPY LOG can tell an instant second-session collapse from
    // gradual thermal decay. See PerfStats.appendSample.
    int sessionNumber;
    long sampleWindowStartElapsedMs;
    long sampleWindowStartFrame;
    String sessionSamples = "";
    String lastStatusShown = "";
    final Runnable statusPoll = new Runnable() {
        @Override public void run() {
            if (coreStarted) {
                long frames = Armsx2Core.frameCount();
                String text = Armsx2Core.statusText()
                    + "  \u00B7 frame " + frames;
                // FPS counter (Settings, default on): session average of
                // guest frames over wall-clock time since Play, labelled
                // "avg" so it is never read as an instant fps claim.
                if (prefs.getBoolean("fps_counter", true)
                        && sessionStartElapsedMs > 0) {
                    long elapsed = SystemClock.elapsedRealtime()
                        - sessionStartElapsedMs;
                    double fps = PerfStats.averageGuestFps(
                        PerfStats.sessionGuestFrames(sessionStartFrame, frames),
                        elapsed);
                    if (fps >= 0)
                        text += "  \u00B7 " + PerfStats.formatFps(fps) + " avg";
                }
                // Redraw only on change: an unconditional setText every
                // 500 ms invalidates the overlay for no visible reason.
                if (!text.equals(lastStatusShown)) {
                    lastStatusShown = text;
                    statusView.setText(text);
                }
                recordSampleIfDue(frames);
                ui.postDelayed(this, 500);
            }
        }
    };

    /**
     * One fps/thermal sample about every 5 s of Play (stage 8).
     * Window fps = guest frames since the previous sample over its
     * wall-clock length, so a collapse at session start and a slow
     * thermal decay look different in the log. Persisted as it goes
     * (a killed app still leaves the samples) and capped at 120
     * samples (about 10 minutes) by PerfStats.appendSample.
     */
    void recordSampleIfDue(long frames) {
        if (sessionStartElapsedMs <= 0) return;
        long now = SystemClock.elapsedRealtime();
        if (sampleWindowStartElapsedMs <= 0) {
            sampleWindowStartElapsedMs = now;
            sampleWindowStartFrame = frames;
            return;
        }
        long windowMs = now - sampleWindowStartElapsedMs;
        if (windowMs < 5000) return;
        long windowFrames = PerfStats.sessionGuestFrames(
            sampleWindowStartFrame, frames);
        double fps = windowFrames >= 0
            ? windowFrames * 1000.0 / windowMs : 0;
        long tSec = (now - sessionStartElapsedMs) / 1000;
        sessionSamples = PerfStats.appendSample(sessionSamples, tSec, fps,
            ThermalStatus.current(this), 120);
        prefs.edit().putString("perf_session_samples", sessionSamples)
            .putInt("perf_session_thermal_last", ThermalStatus.current(this))
            .apply();
        sampleWindowStartElapsedMs = now;
        sampleWindowStartFrame = frames;
    }

    File isoFile() { return new File(new File(getFilesDir(), "game"), "tekken5.iso"); }
    File memcardFile() { return new File(new File(getFilesDir(), "saves"), "memcard.ps2"); }
    /** Per-ISO cache directory keyed by local file identity (size + mtime
     *  + name), never by a content hash. */
    File cacheDirNative() {
        File f = new File(new File(getFilesDir(), "core-cache"), isoCacheKey());
        f.mkdirs(); return f;
    }
    String isoCacheKey() {
        File iso = isoFile();
        String name = prefs.getString("iso_name", "tekken5.iso")
            .replaceAll("[^A-Za-z0-9._-]", "_");
        return iso.length() + "-" + iso.lastModified() + "-" + name;
    }
    String isoRegion() {
        return "PAL".equals(prefs.getString("iso_region", "")) ? "PAL" : "USA";
    }
    String isoSerial() {
        String serial = prefs.getString("iso_serial", "");
        return serial.isEmpty() ? IsoDisc.USA_SERIAL : serial;
    }
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /** Presence is the only condition to boot: no hash/serial/size gate. */
    boolean isoPresent() {
        File iso = isoFile();
        return iso.exists() && iso.length() > 0;
    }

    /** Imported BIOS file, or null (never verified by the shell). */
    File biosFile() {
        String path = prefs.getString("bios_path", "");
        if (!path.isEmpty()) {
            File f = new File(path);
            if (f.exists() && f.length() > 0) return f;
        }
        File dir = new File(getFilesDir(), "bios");
        File[] files = dir.listFiles();
        if (files != null)
            for (File f : files)
                // Skip the in-progress import temp file (MainActivity).
                if (f.isFile() && f.length() > 0
                        && !f.getName().endsWith(".part")) return f;
        return null;
    }
    boolean biosPresent() { return biosFile() != null; }

    GradientDrawable bg(int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }
    TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button btn(String s, int color) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(Color.WHITE); b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(bg(color, 4, color == Color.TRANSPARENT ? 0xFF888888 : 0));
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        return b;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        SurfaceView surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));

        // DualShock 2 touch-control overlay on top of the surface.
        controls = new TouchControlsView(this);
        controls.setListener(new TouchControlsView.Listener() {
            @Override public void onButtonsChanged(int mask, java.util.Set<String> pressed) {
                // Final contract: nativeKey per button (down/up), diffed vs the old set.
                for (String name : pressed)
                    if (!prevPressed.contains(name)) Armsx2Core.key(buttonCode(name), true);
                for (String name : prevPressed)
                    if (!pressed.contains(name)) Armsx2Core.key(buttonCode(name), false);
                prevPressed.clear(); prevPressed.addAll(pressed);
                if (!coreStarted)
                    statusView.setText(pressed.isEmpty() ? idleStatus()
                        : "Buttons: " + pressed + "  (mask " + mask + ")");
            }
            @Override public void onAxesChanged(float lx, float ly, float rx, float ry) {
                // Final contract: nativeAxis 0=LX, 1=LY, 2=RX, 3=RY.
                Armsx2Core.axis(Armsx2Core.AXIS_LX, lx);
                Armsx2Core.axis(Armsx2Core.AXIS_LY, ly);
                Armsx2Core.axis(Armsx2Core.AXIS_RX, rx);
                Armsx2Core.axis(Armsx2Core.AXIS_RY, ry);
                if (!coreStarted && prevPressed.isEmpty()
                        && (lx != 0f || ly != 0f || rx != 0f || ry != 0f))
                    statusView.setText(String.format(java.util.Locale.US,
                        "Left stick %.2f, %.2f  Right stick %.2f, %.2f", lx, ly, rx, ry));
            }
        });
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));

        // Top bar: back (+ Import ISO) only. The runtime status text used to
        // sit here and overlapped the big "TEKKEN 5 NATIVE RUNTIME" title the
        // native runtime draws at the top of the surface (v0.3 phone bug), so
        // the status now lives in a small pill below that title instead.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(10), dp(16), dp(10));
        Button back = btn("\u2190", 0xCC111111);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (!isoPresent()) {
            Button imp = btn("Import ISO", 0xFFD81E28);
            imp.setOnClickListener(v -> { setResult(RESULT_IMPORT_ISO); finish(); });
            top.addView(imp);
        } else if (!biosPresent()) {
            Button impBios = btn("Import BIOS", 0xFFD81E28);
            impBios.setOnClickListener(v -> {
                setResult(RESULT_IMPORT_BIOS); finish();
            });
            top.addView(impBios);
        }
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Runtime status: small pill centred just below the native title
        // (the title ends around 11% of the surface height), width-capped to
        // the middle 48% of the screen so it stays clear of the L1/L2/R1/R2
        // triggers at the top corners and never covers a control. Not
        // clickable/focusable: touches fall through to the overlay below.
        statusView = tv(idleStatus(), 12, Color.WHITE, true);
        statusView.setGravity(Gravity.CENTER);
        statusView.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.48f));
        statusView.setPadding(dp(14), dp(6), dp(14), dp(6));
        statusView.setBackground(bg(0xB3000000, 10, 0xFF2A2A2E));
        statusView.setClickable(false);
        statusView.setFocusable(false);
        FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(
            -2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusLp.setMargins(dp(16), dp(48), dp(16), 0);
        root.addView(statusView, statusLp);

        // Center panel for the waiting-for-ISO / runtime-not-installed states.
        centerPanel = new LinearLayout(this);
        centerPanel.setOrientation(LinearLayout.VERTICAL);
        centerPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        centerPanel.setBackground(bg(0xE6141416, 6, 0xFF2A2A2E));
        centerPanel.setPadding(dp(28), dp(22), dp(28), dp(22));
        FrameLayout.LayoutParams cpLp = new FrameLayout.LayoutParams(dp(500), -2, Gravity.CENTER);
        root.addView(centerPanel, cpLp);

        setContentView(root);
        showState();
    }

    String idleStatus() {
        if (!isoPresent()) return "Waiting for ISO \u2014 import one to play";
        if (!biosPresent()) return BiosGuide.STATUS_MISSING
            + " \u2014 import your PS2 BIOS file to play";
        if (!Armsx2Core.LOADED) return "Game ready \u00B7 " + BiosGuide.STATUS_READY
            + " \u00B7 ARMSX2 core not installed in this shell build yet";
        return Armsx2Core.statusText();
    }

    /** Shared centre-panel builder for the waiting states: title,
     *  message, and Back + one action button. No state is a dead end. */
    void showPanel(String title, String msg, String actionLabel,
                   int actionResult) {
        centerPanel.removeAllViews();
        centerPanel.setVisibility(View.VISIBLE);
        // Wider than the old fixed 500dp and with a scrolling message:
        // the BIOS guide is long, and the title + buttons must stay
        // visible on a landscape phone instead of overflowing.
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams cpLp = new FrameLayout.LayoutParams(
            Math.min(dp(760), (int) (screenW * 0.78f)), -2, Gravity.CENTER);
        centerPanel.setLayoutParams(cpLp);
        TextView t = tv(title, 26, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        centerPanel.addView(t);
        TextView m = tv(msg, 15, 0xFFCCCCCC, false);
        m.setPadding(0, dp(12), 0, dp(16));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(m);
        centerPanel.addView(scroll, new LinearLayout.LayoutParams(
            -1, Math.min(dp(230), (int) (screenH * 0.44f))));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        Button back = btn("Back", 0xFF222226);
        back.setOnClickListener(v -> finish());
        row.addView(back, new LinearLayout.LayoutParams(dp(170), dp(54)));
        if (actionLabel != null) {
            Button act = btn(actionLabel, 0xFFD81E28);
            act.setOnClickListener(v -> { setResult(actionResult); finish(); });
            LinearLayout.LayoutParams alp =
                new LinearLayout.LayoutParams(dp(210), dp(54));
            alp.setMargins(dp(12), 0, 0, 0);
            row.addView(act, alp);
        }
        centerPanel.addView(row);
    }

    void showState() {
        if (!isoPresent()) {
            showPanel("Waiting for ISO",
                "Import a Tekken 5 PS2 ISO from your own copy, "
                + "then press Play to go straight into the game.\n\n"
                + (biosPresent()
                    ? BiosGuide.STATUS_READY + "."
                    : BiosGuide.STATUS_MISSING + " as well: after the ISO, "
                        + "import your PS2 BIOS file in Settings > BIOS. "
                        + "The same BIOS file you use in AetherSX2 on this "
                        + "phone works here."),
                "Import ISO", RESULT_IMPORT_ISO);
            return;
        }
        if (!biosPresent()) {
            // Stage 9: Play without BIOS shows the import guide and
            // does not start the core (which cannot boot without a
            // BIOS and has no skip-BIOS mode). Import BIOS returns to
            // the launcher, which opens the file picker straight away.
            showPanel(BiosGuide.PLAY_MISSING_TITLE,
                BiosGuide.PLAY_MISSING_TEXT,
                "Import BIOS", RESULT_IMPORT_BIOS);
            return;
        }
        if (!Armsx2Core.LOADED) {
            // Build without the .so: shown honestly inside the surface activity.
            showPanel("ARMSX2 core not installed yet",
                "Game ready: " + prefs.getString("iso_name", "tekken5.iso")
                + " \u00B7 " + isoRegion() + " (" + isoSerial() + ")\n"
                + BiosGuide.STATUS_READY + ".\n\n"
                + "This is the v0.8 shell build: the ARMSX2 core "
                + "(libarmsx2core.so) is not packaged yet, so the game cannot "
                + "start from this build alone. The surface and control "
                + "overlay on this screen are ready (try pressing the "
                + "buttons). Once the core is packaged into the APK, Play "
                + "will boot straight into the game from the same ISO and BIOS.",
                null, 0);
            prefs.edit().putString("pipeline_state", MainActivity.ST_RUNTIME_MISSING)
                .apply();
            return;
        }
        centerPanel.removeAllViews();
        centerPanel.setVisibility(View.GONE);
        startCore();
    }

    void startCore() {
        if (coreStarted) return;
        String video;
        switch (prefs.getString("video_mode", "NTSC 60Hz")) {
            case "480p": video = "480p"; break;
            case "PAL 50Hz": video = "pal50"; break;
            default: video = "ntsc60";
        }
        // Stage 7: seed tier defaults even if Settings was never
        // opened, then send renderer/internal-resolution/GPU hint.
        GpuProbe.applyTierDefaults(prefs);
        GpuProbe.Result gpu = GpuProbe.probe();
        String internalRes = prefs.getString("internal_res", "Auto");
        int resPermille = PerfStats.internalResolutionPermille(internalRes);
        // Stage 8 session recording: persistent Play-session counter
        // (survives app restart, so session #N vs #N-1 is visible in
        // one log), rotation of the previous session record, and the
        // effective-settings snapshot for this session. Settings are
        // read once here and never rewritten by Play (seeding above
        // only fills absent keys), so a changed snapshot between
        // sessions means the user changed it in Settings.
        sessionNumber = prefs.getInt("perf_session_counter", 0) + 1;
        String settingsSnapshot = PerfStats.settingsSnapshot(
            prefs.getString("renderer", "Auto"), internalRes,
            prefs.getString("frame_skip", "Off"),
            prefs.getString("performance_mode", "Balanced"),
            prefs.getString("ee_cycle_scale", "100%"),
            prefs.getString("video_mode", "NTSC 60Hz"));
        SharedPreferences.Editor sessionEd = prefs.edit()
            .putInt("perf_session_counter", sessionNumber)
            .putInt("perf_session_number", sessionNumber)
            .putString("perf_session_settings", settingsSnapshot)
            .putString("perf_session_samples", "")
            .putInt("perf_session_thermal_start", ThermalStatus.current(this))
            .putInt("perf_session_thermal_last", ThermalStatus.current(this))
            .putInt("perf_session_thermal_end", -1);
        int prevNumber = prefs.getInt("perf_session_number", 0);
        if (prevNumber > 0 && prevNumber != sessionNumber) {
            long prevStart = prefs.getLong("perf_session_start_elapsed_ms", 0);
            long prevEnd = prefs.getLong("perf_session_end_elapsed_ms", 0);
            long prevFrames = PerfStats.sessionGuestFrames(
                prefs.getLong("perf_session_start_frame", -1),
                prefs.getLong("perf_session_end_frame", -1));
            sessionEd.putInt("perf_prev_session_number", prevNumber)
                .putString("perf_prev_settings",
                    prefs.getString("perf_session_settings", ""))
                .putLong("perf_prev_duration_ms",
                    prevStart > 0 && prevEnd > prevStart
                        ? prevEnd - prevStart : -1)
                .putLong("perf_prev_guest_frames", prevFrames)
                .putString("perf_prev_samples",
                    prefs.getString("perf_session_samples", ""))
                .putInt("perf_prev_thermal_start",
                    prefs.getInt("perf_session_thermal_start", -1))
                .putInt("perf_prev_thermal_end",
                    prefs.getInt("perf_session_thermal_end", -1));
        }
        sessionEd.apply();
        sessionSamples = "";
        sampleWindowStartElapsedMs = 0;
        new File(getFilesDir(), "saves").mkdirs();
        // Region/serial/boot ELF are hints for the runtime (USA default when
        // the serial was unreadable); cacheKey is local file identity only.
        String settingsJson = "{\"language\":\"en\",\"experimentalInterpreter\":true,\"video\":\"" + video
            + "\",\"cacheDir\":\"" + cacheDirNative().getAbsolutePath()
            + "\",\"cacheKey\":\"" + isoCacheKey()
            + "\",\"region\":\"" + isoRegion()
            + "\",\"serial\":\"" + isoSerial()
            + "\",\"bootFile\":\"" + IsoDisc.bootFileOf(isoRegion())
            + "\",\"volume\":" + (prefs.getBoolean("mute", false) ? 0 : 100)
            + ",\"frameSkip\":\"" + PerfStats.frameSkipJson(
                prefs.getString("frame_skip", "Off")) + "\""
            + ",\"performanceMode\":\"" + PerfStats.performanceModeJson(
                prefs.getString("performance_mode", "Balanced")) + "\""
            + ",\"renderer\":\"" + PerfStats.rendererJson(
                prefs.getString("renderer", "Auto")) + "\""
            + ",\"internalResolution\":\""
            + PerfStats.internalResolutionJson(internalRes) + "\""
            + ",\"gpuRenderer\":\"" + gpu.renderer.replace("\"", "") + "\""
            + ",\"gpuTier\":\"" + GpuTier.tierName(gpu.tier()) + "\""
            + ",\"isoPath\":\""
            + (isoPresent() ? isoFile().getAbsolutePath() : "") + "\""
            + ",\"biosPath\":\""
            + (biosPresent() ? biosFile().getAbsolutePath() : "") + "\""
            + ",\"eeCycleScalePercent\":"
            + PerfStats.eeCycleScalePercent(
                prefs.getString("ee_cycle_scale", "100%"))
            + ",\"sessionNumber\":" + sessionNumber
            + ",\"internalResPermille\":" + resPermille + "}";
        // Boot directly: isoPath is passed whenever the file exists, with no
        // verification of any kind. Null only when no ISO was imported yet.
        // Record the Play session for the Diagnostics PERFORMANCE section:
        // wall-clock start + guest frame counter at Play. End fields are
        // filled in onDestroy; end=0 means "still running".
        sessionStartElapsedMs = SystemClock.elapsedRealtime();
        sessionStartFrame = Armsx2Core.frameCount();
        prefs.edit()
            .putLong("perf_session_start_elapsed_ms", sessionStartElapsedMs)
            .putLong("perf_session_start_wall_ms", System.currentTimeMillis())
            .putLong("perf_session_start_frame", sessionStartFrame)
            .putLong("perf_session_end_elapsed_ms", 0)
            .putLong("perf_session_end_wall_ms", 0)
            .putLong("perf_session_end_frame", -1)
            .apply();
        int rc = Armsx2Core.init(
            isoPresent() ? isoFile().getAbsolutePath() : null,
            biosPresent() ? biosFile().getAbsolutePath() : null,
            memcardFile().getAbsolutePath(), settingsJson);
        // Same settings via JNI (safe no-op when the core is absent;
        // settingsJson above already carried them for nativeInit).
        Armsx2Core.setPerformance(
            PerfStats.frameSkipCode(prefs.getString("frame_skip", "Off")),
            PerfStats.performanceModeCode(
                prefs.getString("performance_mode", "Balanced")));
        Armsx2Core.setGraphics(
            PerfStats.rendererCode(prefs.getString("renderer", "Auto")),
            PerfStats.internalResolutionCode(internalRes));
        // EE cycle scale forwarded to the core (settingsJson above
        // already carried the value).
        Armsx2Core.setEeCycleScale(PerfStats.eeCycleScalePercent(
            prefs.getString("ee_cycle_scale", "100%")));
        coreStarted = true;
        statusView.setText(Armsx2Core.statusText());
        if (rc == Armsx2Core.STATUS_READY || rc == Armsx2Core.STATUS_RUNNING)
            prefs.edit().putString("pipeline_state", MainActivity.ST_READY).apply();
        else if (rc == Armsx2Core.STATUS_WAITING_BIOS) {
            // A BIOS file is imported (Play checks that first) but the
            // core could not boot from it: guide + re-import, not a
            // silent black surface. coreStarted stays true so
            // onDestroy shuts the core down cleanly.
            showPanel(BiosGuide.STATUS_MISSING,
                BiosGuide.CORE_WAITING_BIOS_TEXT
                + "\n\nCore status: " + Armsx2Core.statusText(),
                "Import BIOS", RESULT_IMPORT_BIOS);
        } else if (rc == Armsx2Core.STATUS_WAITING_ISO) {
            showPanel("Waiting for ISO",
                "The core could not open the imported ISO. Import the "
                + "Tekken 5 ISO again from your own copy."
                + "\n\nCore status: " + Armsx2Core.statusText(),
                "Import ISO", RESULT_IMPORT_ISO);
        } else if (rc == Armsx2Core.STATUS_ERROR) {
            showPanel("The core could not start",
                Armsx2Core.statusText()
                + "\n\nGo back and press Play again. If it keeps "
                + "happening, open Settings > Diagnostics and use "
                + "COPY LOG so the exact core status is recorded.",
                null, 0);
        }
        ui.postDelayed(statusPoll, 500);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        Armsx2Core.surfaceCreated(holder.getSurface());
    }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        Armsx2Core.surfaceChanged(w, h);
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        Armsx2Core.surfaceDestroyed();
    }

    @Override protected void onPause() {
        super.onPause();
        if (controls != null) controls.releaseAll(); // buttons up, sticks centred
        if (coreStarted) Armsx2Core.pause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (coreStarted) Armsx2Core.resume();
    }
    @Override protected void onDestroy() {
        ui.removeCallbacks(statusPoll);
        if (coreStarted) {
            // Close the Play-session record before shutdown so the
            // Diagnostics PERFORMANCE section keeps the real end values.
            prefs.edit()
                .putLong("perf_session_end_elapsed_ms",
                    SystemClock.elapsedRealtime())
                .putLong("perf_session_end_wall_ms",
                    System.currentTimeMillis())
                .putLong("perf_session_end_frame", Armsx2Core.frameCount())
                .putInt("perf_session_thermal_end",
                    ThermalStatus.current(this))
                .putString("perf_session_samples", sessionSamples)
                .apply();
            Armsx2Core.shutdown();
        }
        // Clear every piece of session state so the next Play in
        // this process starts from a clean shell (second-session
        // safeguard); settings are re-read fresh at Play.
        coreStarted = false;
        sessionStartElapsedMs = 0;
        sessionStartFrame = 0;
        sampleWindowStartElapsedMs = 0;
        sampleWindowStartFrame = 0;
        sessionSamples = "";
        lastStatusShown = "";
        prevPressed.clear();
        if (controls != null) controls.releaseAll();
        super.onDestroy();
    }
}
