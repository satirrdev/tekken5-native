package id.satirr.tekken5native;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import com.armsx2.R;

/**
 * Tekken 5 Native launcher v0.22 (original shell code; layout/visual
 * language follows the PES 6 Native launcher at the user's request;
 * no Bandai Namco assets/logos/covers are bundled).
 *
 * This launcher is the app's only entry point: home, DualShock 2
 * touch overlay, Settings/Diagnostics, ISO import slot and BIOS
 * import slot. Emulation is the ARMSX2 core (libemucore.so) running
 * in the ":core" process behind this launcher; the core's own
 * frontend/library/setup wizard never shows (shell mode, see
 * ShellContract). v0.8 shipped the ARMSX2 frontend as the entry
 * point by mistake; v0.9 fixes that.
 *
 * The APK contains no game data and no Sony BIOS: the USA ISO
 * (SLUS-21059, PAL SCES-53202 secondary) is imported by the user
 * from their own copy, with no verification gate. For the BIOS, an
 * imported dump from the user's own console always wins; otherwise
 * the built-in experimental OpenPS2BIOS 0.8 (MIT, no Sony firmware)
 * is seeded into the core BIOS folder. Fast boot (skip BIOS startup
 * animation) is on by default. All user-visible text is in English;
 * the app is fully offline.
 *
 * v0.21 build integrity (BuildIntegrity/IntegrityCheck): official
 * Satirr Dev builds and honest unofficial source builds/forks (own
 * package name, credits/license intact) play directly; only a build
 * keeping the official package name while signed by another key
 * (modified/re-signed official APK) sees the "Nice Try" screen with
 * a 30-second countdown on Play. The launcher stays fully usable in
 * every class. Checked when the launcher opens and re-checked on
 * the Play path. v0.22 adds Settings -> "Simulate Anti Piracy":
 * the same Nice Try screen with the full 30-second countdown as
 * a preview on any build (official included); when it finishes
 * it returns to Settings without booting the game and without
 * changing the build class or locking the next Play.
 *
 * v0.22 launcher redesign: floating frosted glass. The title/
 * menu block floats in a translucent glass panel over the
 * artwork (real backdrop blur of the artwork on Android 12+ via
 * RenderEffect, translucent gradient + bright edge + soft
 * shadow everywhere), logo/gear/social credit sit in glass
 * pills, and Settings panels use the same glass language.
 * Contrast is kept by a dark tint under white text; every
 * control, label and touch target from v0.21 is unchanged.
 */
public class MainActivity extends Activity {
    static final int REQ_ISO = 41, REQ_BG = 42, REQ_LOGO = 43, REQ_LOG = 45, REQ_BIOS = 46,
        REQ_LSFG_DLL = 48, REQ_CHEAT = 49, REQ_DRIVER = 50;
    static final String VERSION = "0.22";
    static final int ACCENT = 0xFFD81E28;

    // Persistent pipeline stages (prefs "pipeline_state").
    static final String ST_NO_ISO = "no_iso";
    static final String ST_IMPORTED = "imported";            // ISO imported, ready to play
    static final String ST_RUNTIME_MISSING = "runtime_missing"; // ARMSX2 core not packaged yet
    static final String ST_READY = "ready";                  // core started

    SharedPreferences prefs;
    TextView statusView;
    TextView biosStatusView;
    /** True when the BIOS picker was opened from the Play BIOS guide,
     *  so a successful import returns to the home screen (Play next)
     *  instead of Settings. */
    boolean biosImportFromPlay;
    ImageView coverView, logoImage, glassBackdrop;
    LinearLayout logoText;
    Button playBtn;
    FrameLayout root;
    LinearLayout overlay;
    TouchControlsView touchPreview;
    FrameLayout layoutEditor; // fullscreen button-layout editor (v0.12)
    TextView diagnosticsView;
    String pendingLogText; // captured at SAVE LOG tap, written in onActivityResult
    // v0.20 Telegram prompt session state: handled = already
    // dismissed in this activity instance (restored across a
    // recreate so it never re-shows mid-session); checked mirrors
    // the checkbox so a recreate while showing keeps the tick.
    boolean telegramPromptHandled;
    boolean telegramPromptChecked;
    AlertDialog telegramDialog;
    CheckBox telegramCheckBox;
    // v0.21 build integrity: result of the check when the launcher
    // opened (kept for the unofficial-build label + Diagnostics);
    // Play re-checks before booting. Nice Try state: view +
    // deadline-based countdown (elapsedRealtime, restored across
    // recreate via saved state; taps/Back never skip).
    IntegrityCheck.Result integrityAtLaunch;
    NiceTryView niceTryView;
    BuildIntegrity.Countdown niceTryCountdown;
    boolean niceTryGatePassed; // countdown served for this Play press
    boolean niceTrySimulation; // v0.22 Settings preview, not a Play gate
    boolean activityResumed;
    final Runnable niceTryTick = new Runnable() {
        @Override public void run() {
            if (niceTryView == null || niceTryCountdown == null) return;
            long now = SystemClock.elapsedRealtime();
            niceTryView.setSecondsLeft(
                niceTryCountdown.remainingSeconds(now));
            niceTryView.invalidate(); // typewriter/cursor/glitch
            if (activityResumed && niceTryCountdown.tryFire(now)) {
                completeNiceTry();
                return;
            }
            ui.postDelayed(this, 50);
        }
    };
    final Handler ui = new Handler(Looper.getMainLooper());

    File gameDir() { File f = new File(getFilesDir(), "game"); f.mkdirs(); return f; }
    File isoFile() { return new File(gameDir(), "tekken5.iso"); }
    File biosDir() { File f = new File(getFilesDir(), "bios"); f.mkdirs(); return f; }
    /** Imported BIOS file, or null. The shell never verifies it. */
    File biosFile() {
        String path = prefs.getString("bios_path", "");
        if (!path.isEmpty()) {
            File f = new File(path);
            if (f.exists() && f.length() > 0) return f;
        }
        File[] files = biosDir().listFiles();
        if (files != null)
            for (File f : files)
                // Skip the in-progress import temp file: a half-copied
                // BIOS must never count as ready.
                if (f.isFile() && f.length() > 0
                        && !f.getName().endsWith(".part")) return f;
        return null;
    }
    boolean biosPresent() { return biosFile() != null; }
    String biosName() {
        File f = biosFile();
        return f == null ? "" : prefs.getString("bios_name", f.getName());
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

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
    Button btn(String s, int color, int textColor) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(textColor); b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(bg(color, 4, color == Color.TRANSPARENT ? 0xFF888888 : 0));
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        return b;
    }

    /** v0.22 frosted-glass background: translucent diagonal
     *  gradient (bright top edge fading to a dark tint that keeps
     *  white text readable over any artwork), hairline bright
     *  stroke, large soft corners. */
    GradientDrawable glassBg(int radiusDp) {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{0x40FFFFFF, 0x26000000, 0x66000000});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(1)), 0x80FFFFFF);
        return g;
    }
    /** Float a view as a glass card/pill: glass background +
     *  soft shadow. Content and touch targets are untouched. */
    void makeGlass(View v, int radiusDp) {
        v.setBackground(glassBg(radiusDp));
        v.setElevation(dp(14));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        // v0.21 integrity check #1: when the launcher opens. The
        // result drives the unofficial-build label and is kept for
        // Diagnostics; Play re-checks (check #2) before booting.
        integrityAtLaunch = IntegrityCheck.check(this);
        migrateV010Defaults();
        migrateV012Defaults();
        migrateV014Renderer();
        migrateV016StickModes();
        migrateV019StickMode();
        boolean restoreNiceTry = false;
        boolean restoreNiceTrySimulation = false;
        long restoreNiceTryDeadline = 0;
        if (saved != null) {
            telegramPromptHandled =
                saved.getBoolean("telegram_prompt_handled", false);
            telegramPromptChecked =
                saved.getBoolean("telegram_prompt_checked", false);
            restoreNiceTry = saved.getBoolean("nice_try_showing", false);
            restoreNiceTrySimulation =
                saved.getBoolean("nice_try_simulation", false);
            restoreNiceTryDeadline =
                saved.getLong("nice_try_deadline_elapsed", 0);
        }
        buildHome();
        // v0.21: a recreate during the Nice Try countdown resumes
        // from the saved deadline (remaining time, never a reset).
        if (restoreNiceTry) showNiceTry(restoreNiceTryDeadline,
                restoreNiceTrySimulation);
        // v0.20: Telegram channel prompt on launcher open. Posted
        // so the home screen is attached first; the dialog is
        // modal, only ever shows here in the launcher (never in
        // the core/game process), and once dismissed it does not
        // block anything.
        ui.post(() -> maybeShowTelegramPrompt());
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (telegramCheckBox != null)
            telegramPromptChecked = telegramCheckBox.isChecked();
        out.putBoolean("telegram_prompt_handled", telegramPromptHandled);
        out.putBoolean("telegram_prompt_checked", telegramPromptChecked);
        out.putBoolean("nice_try_showing", niceTryView != null);
        out.putBoolean("nice_try_simulation", niceTrySimulation);
        if (niceTryCountdown != null)
            out.putLong("nice_try_deadline_elapsed",
                niceTryCountdown.deadlineElapsedMs());
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        // Returning from Home/browser: the countdown kept running
        // by deadline; if it finished while away, boot now.
        if (niceTryView != null) {
            ui.removeCallbacks(niceTryTick);
            ui.post(niceTryTick);
        }
    }

    @Override protected void onPause() {
        activityResumed = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(niceTryTick);
        if (telegramDialog != null && telegramDialog.isShowing())
            telegramDialog.dismiss();
        super.onDestroy();
    }

    /** Build class from the launcher-open check (checked lazily
     *  if somehow not run yet). */
    BuildIntegrity.Kind integrityKind() {
        if (integrityAtLaunch == null)
            integrityAtLaunch = IntegrityCheck.check(this);
        return integrityAtLaunch.kind;
    }

    /**
     * v0.20 Telegram prompt. Shows on launcher open unless the
     * user previously ticked "Don't show this again" and pressed
     * either button. The checkbox is a stock Android CheckBox
     * with NO extra click listener: one tap toggles it exactly
     * once (a synthetic toggle layer could double-deliver and
     * land back on the starting value). The dialog is not
     * cancelable, so OK / Skip for Now are the only exits and
     * both apply the checkbox state identically; OK additionally
     * opens the channel in an external app/browser (this app
     * stays offline, no INTERNET permission). Rules live in
     * TelegramPrompt and are host-tested in CI.
     */
    void maybeShowTelegramPrompt() {
        if (isFinishing() || isDestroyed()) return;
        // Never over the Nice Try countdown screen; the prompt
        // simply waits for a later launcher open.
        if (niceTryView != null) return;
        if (telegramDialog != null && telegramDialog.isShowing()) return;
        boolean dontShow = prefs.getBoolean(
            TelegramPrompt.PREF_DONT_SHOW, false);
        if (!TelegramPrompt.shouldShow(dontShow, telegramPromptHandled))
            return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(20), dp(24), dp(4));
        TextView msg = new TextView(this);
        msg.setText(TelegramPrompt.MESSAGE);
        msg.setTextSize(17);
        body.addView(msg);
        telegramCheckBox = new CheckBox(this);
        telegramCheckBox.setText(TelegramPrompt.CHECKBOX_LABEL);
        telegramCheckBox.setTextSize(16);
        telegramCheckBox.setChecked(telegramPromptChecked);
        telegramCheckBox.setMinHeight(dp(48));
        LinearLayout.LayoutParams boxLp =
            new LinearLayout.LayoutParams(-2, -2);
        boxLp.setMargins(0, dp(10), 0, 0);
        body.addView(telegramCheckBox, boxLp);
        telegramDialog = new AlertDialog.Builder(this)
            .setView(body)
            .setCancelable(false)
            .setPositiveButton(TelegramPrompt.OK_LABEL,
                (d, w) -> dismissTelegramPrompt(true))
            .setNegativeButton(TelegramPrompt.SKIP_LABEL,
                (d, w) -> dismissTelegramPrompt(false))
            .create();
        telegramDialog.setCanceledOnTouchOutside(false);
        telegramDialog.show();
    }

    void dismissTelegramPrompt(boolean openChannel) {
        boolean checked = telegramCheckBox != null
            && telegramCheckBox.isChecked();
        telegramPromptChecked = checked;
        telegramPromptHandled = true;
        // commit(), not apply(): the choice must already be on
        // disk if the process dies while the external Telegram /
        // browser app is in front. One boolean, same "settings"
        // file as every other preference; no older key is touched,
        // so an upgrade install keeps its settings intact.
        prefs.edit().putBoolean(TelegramPrompt.PREF_DONT_SHOW,
            TelegramPrompt.persistOnDismiss(checked)).commit();
        if (openChannel)
            openExternal(TelegramPrompt.TELEGRAM_URL, "Telegram");
    }

    /** Open a link in an external app/browser (offline app: the
     *  intent is the only way out, no INTERNET permission). */
    void openExternal(String url, String label) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            alert(label, "No browser/app is available to open " + url);
        }
    }

    /**
     * v0.10 one-time defaults migration (flagged, runs once): the
     * user's own settings become the defaults — renderer Vulkan,
     * upscale 1x, EE cycle scale 50% (EECycleRate -3), frame
     * skipping 1, aspect Stretch. Only absent keys or the exact old
     * defaults ("Auto"/"Auto"/"100%", plus the old seeded frame_skip
     * "Auto") are overwritten; any other stored value is an explicit
     * user choice and is left alone. Limitation: an explicit old
     * choice that happens to equal an old default (e.g. the user
     * deliberately picked renderer Auto in v0.9) cannot be told
     * apart from the default and is migrated too; it can be changed
     * back in Settings and then stays.
     */
    void migrateV010Defaults() {
        if (prefs.getBoolean("v010_defaults_migrated", false)) return;
        SharedPreferences.Editor ed = prefs.edit();
        String renderer = prefs.getString("renderer", null);
        if (renderer == null || "Auto".equals(renderer))
            ed.putString("renderer", "Vulkan");
        String internalRes = prefs.getString("internal_res", null);
        if (internalRes == null || "Auto".equals(internalRes))
            ed.putString("internal_res", "1x");
        String eeScale = prefs.getString("ee_cycle_scale", null);
        if (eeScale == null || "100%".equals(eeScale))
            ed.putString("ee_cycle_scale", "50%");
        String frameSkip = prefs.getString("frame_skip", null);
        if (frameSkip == null || "Auto".equals(frameSkip))
            ed.putString("frame_skip", "1");
        if (!prefs.contains("aspect_ratio"))
            ed.putString("aspect_ratio", PerfStats.ASPECT_STRETCH);
        if (!prefs.contains("startup_video"))
            ed.putBoolean("startup_video", true);
        ed.putBoolean("v010_defaults_migrated", true);
        ed.apply();
    }

    /**
     * v0.14: the user's phone (Mali-G57/Unisoc T615, stock driver)
     * runs OpenGL smoother than Vulkan - newer device evidence
     * beats the old Vulkan screenshot default. The migrated
     * "Vulkan" default becomes "Auto": Auto resolves to OpenGL on
     * stock Mali, Vulkan on Adreno or when a custom driver
     * (MaliSX2/Turnip) is selected. An explicit later choice in
     * Settings is stored after this one-time migration and stays.
     */
    void migrateV014Renderer() {
        if (prefs.getBoolean("v014_renderer_migrated", false)) return;
        SharedPreferences.Editor ed = prefs.edit();
        if ("Vulkan".equals(prefs.getString("renderer", null)))
            ed.putString("renderer", "Auto");
        ed.putBoolean("v014_renderer_migrated", true);
        ed.apply();
    }

    /**
     * v0.16: both sticks default to pure Analog (user instruction
     * 1 Jan: "defaultnya mode analog murni"), replacing the v0.15
     * D-Pad / Face Buttons defaults. In v0.15 the stick-mode keys
     * were only ever written by an explicit Settings spinner choice
     * (the spinner's initial callback does not write), so an absent
     * key means "never chose" and migrates to Analog, while a
     * stored value is an explicit choice: it is kept and marked
     * explicit. Choices made from v0.16 on are marked explicit by
     * the spinner onChange handlers in Settings.
     */
    void migrateV016StickModes() {
        if (prefs.getBoolean("v016_stick_modes_migrated", false)) return;
        SharedPreferences.Editor ed = prefs.edit();
        for (String key : new String[]{"left_stick_mode", "right_stick_mode"}) {
            if (prefs.contains(key))
                ed.putBoolean(key + "_explicit", true);
            else
                ed.putString(key, "Analog");
        }
        ed.putBoolean("v016_stick_modes_migrated", true);
        ed.apply();
    }

    /**
     * v0.19: one left pad (no separate D-pad, no right stick),
     * default Hybrid - analog axes plus D-pad translation at
     * once (user instruction 2 Jan; the fight reads D-pad,
     * Starblade reads analog). An explicit Left choice from
     * Settings is kept; anything never chosen explicitly (the
     * v0.16 Analog default included) migrates to Hybrid. The
     * right-stick keys are dead and simply stop being read.
     */
    void migrateV019StickMode() {
        if (prefs.getBoolean("v019_stick_mode_migrated", false)) return;
        SharedPreferences.Editor ed = prefs.edit();
        if (!prefs.getBoolean("left_stick_mode_explicit", false))
            ed.putString("left_stick_mode", "Hybrid");
        ed.putBoolean("v019_stick_mode_migrated", true);
        ed.apply();
    }

    /**
     * v0.12: resolution presets replace the upscale spinner. The
     * old internal_res value maps to the nearest preset with an
     * equivalent render height (1x -> Native PS2 448p, the old
     * default, so nobody's render size changes silently; the
     * smaller present surface is the new part).
     */
    void migrateV012Defaults() {
        if (prefs.contains("resolution_preset")) return;
        prefs.edit().putString("resolution_preset",
            PerfStats.migrateResolutionPreset(
                prefs.getString("internal_res", "1x"))).apply();
    }

    /** Panel size in px, landscape-normalised {long, short}. */
    int[] panelSize() {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        int h = Math.min(dm.widthPixels, dm.heightPixels);
        return new int[]{w, h};
    }
    String resolutionPreset() {
        return PerfStats.resolutionPresetLabel(
            prefs.getString("resolution_preset", PerfStats.RES_NATIVE_PS2));
    }

    void buildHome() {
        root = new FrameLayout(this);
        coverView = new ImageView(this);
        coverView.setImageResource(R.drawable.tekken5_cover);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(coverView, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xE6000000});
        scrim.setBackground(gd);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, dp(300), Gravity.BOTTOM));

        // Top-left logo (generic; official artwork only from the user's ISO/image)
        LinearLayout logo = new LinearLayout(this);
        logo.setOrientation(LinearLayout.HORIZONTAL); logo.setGravity(Gravity.CENTER_VERTICAL);
        logoImage = new ImageView(this);
        logoImage.setScaleType(ImageView.ScaleType.FIT_START);
        logoImage.setAdjustViewBounds(true);
        logoImage.setVisibility(View.GONE);
        logo.addView(logoImage, new LinearLayout.LayoutParams(-2, dp(64)));
        logoText = new LinearLayout(this);
        logoText.setOrientation(LinearLayout.HORIZONTAL); logoText.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = tv(" T5 ", 18, Color.WHITE, true);
        mark.setBackground(bg(ACCENT, 3, 0));
        logoText.addView(mark);
        TextView name = tv("  TEKKEN 5 NATIVE", 16, Color.WHITE, true);
        name.setLetterSpacing(0.18f);
        logoText.addView(name);
        logo.addView(logoText);
        logo.setPadding(dp(14), dp(10), dp(18), dp(10));
        makeGlass(logo, 24);
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        logoLp.setMargins(dp(24), dp(18), 0, 0);
        root.addView(logo, logoLp);

        // Top-right gear (Settings; no globe/download: the app is offline)
        LinearLayout topRight = new LinearLayout(this);
        topRight.setOrientation(LinearLayout.HORIZONTAL);
        Button gear = btn("\u2699", Color.TRANSPARENT, Color.WHITE);
        makeGlass(gear, 24);
        gear.setOnClickListener(v -> showSettings());
        topRight.addView(gear);
        FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        trLp.setMargins(0, dp(18), dp(24), 0);
        root.addView(topRight, trLp);

        // Bottom-left floating frosted-glass panel: title, status,
        // buttons (PES6 pattern) in a translucent glass card over
        // the artwork. Behind the card sits a clipped copy of the
        // artwork itself, blurred for real on Android 12+
        // (RenderEffect); older Android keeps the translucent
        // gradient + dark tint, which still reads as frosted glass
        // and keeps white text at full contrast.
        FrameLayout bottomWrap = new FrameLayout(this);
        FrameLayout backdropClip = new FrameLayout(this);
        backdropClip.setClipToOutline(true);
        backdropClip.setOutlineProvider(
            new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v,
                        android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(),
                        v.getHeight(), dp(24));
                }
            });
        glassBackdrop = new ImageView(this);
        glassBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            glassBackdrop.setRenderEffect(
                android.graphics.RenderEffect.createBlurEffect(
                    28f, 28f, android.graphics.Shader.TileMode.CLAMP));
        }
        backdropClip.addView(glassBackdrop);
        View glassTint = new View(this);
        glassTint.setBackground(glassBg(24));
        backdropClip.addView(glassTint,
            new FrameLayout.LayoutParams(-1, -1));
        bottomWrap.addView(backdropClip,
            new FrameLayout.LayoutParams(-1, -1));
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.addView(tv("Tekken 5 \u00B7 PlayStation 2 \u00B7 USA (" + IsoDisc.USA_SERIAL + ")",
                13, 0xFFCCCCCC, false));
        bottom.addView(tv("TEKKEN 5", 54, Color.WHITE, true));
        statusView = tv("", 14, Color.WHITE, true);
        bottom.addView(statusView);
        // BIOS status is always visible on the home screen (stage 9),
        // whatever the ISO/core state, and tappable: it opens the
        // import guide with an Import BIOS button.
        biosStatusView = tv("", 13, Color.WHITE, true);
        biosStatusView.setPadding(0, dp(4), 0, 0);
        biosStatusView.setOnClickListener(v -> showBiosGuide());
        bottom.addView(biosStatusView);
        // v0.21: honest "Unofficial build" label for source
        // builds/forks (and impersonating builds); the official
        // Satirr Dev build shows nothing here.
        String unofficial = BuildIntegrity.unofficialLabel(integrityKind());
        if (!unofficial.isEmpty()) {
            TextView unofficialView = tv(unofficial, 12, 0xFFFFB3B3, true);
            unofficialView.setPadding(0, dp(2), 0, 0);
            bottom.addView(unofficialView);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        playBtn = btn("\u25B6  Play", ACCENT, Color.WHITE);
        playBtn.setOnClickListener(v -> onPlay());
        row.addView(playBtn, new LinearLayout.LayoutParams(dp(170), dp(56)));
        addMenuBtn(row, "Saves", dp(120), v -> showSaves());
        addMenuBtn(row, "Import ISO", dp(160), v -> pickIso());
        addMenuBtn(row, "Cheats", dp(120), v -> showCheats());
        addMenuBtn(row, "Settings", dp(140), v -> showSettings());
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-2, -2);
        rowLp.setMargins(0, dp(14), 0, 0);
        bottom.addView(row, rowLp);
        bottom.setPadding(dp(24), dp(18), dp(24), dp(20));
        bottomWrap.addView(bottom);
        bottomWrap.setElevation(dp(16));
        // Align the blurred backdrop copy with the full-screen
        // artwork behind the panel, so the frost matches what is
        // actually behind the glass.
        bottomWrap.addOnLayoutChangeListener(
            (v, l, t, r, b, ol, ot, orr, ob) -> {
                int[] ps = panelSize();
                FrameLayout.LayoutParams blp =
                    new FrameLayout.LayoutParams(ps[0], ps[1],
                        Gravity.TOP | Gravity.START);
                blp.setMargins(-l, -t, 0, 0);
                glassBackdrop.setLayoutParams(blp);
            });
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        bLp.setMargins(dp(24), 0, 0, dp(22));
        root.addView(bottomWrap, bLp);

        // Credit + social links at the bottom-right corner (like
        // PES6): YouTube, then the v0.20 GitHub and Telegram logo
        // buttons in the same row, clear of the menu row below
        // (this row sits above it) and of the title block left.
        LinearLayout credit = new LinearLayout(this);
        credit.setOrientation(LinearLayout.HORIZONTAL);
        credit.setGravity(Gravity.CENTER_VERTICAL);
        Button yt = btn("\u25B6 YouTube", Color.TRANSPARENT, Color.WHITE);
        yt.setBackground(glassBg(18));
        yt.setContentDescription("YouTube: Satirr Dev (@tirrdev)");
        yt.setOnClickListener(v -> openYouTube());
        credit.addView(yt, new LinearLayout.LayoutParams(-2, dp(48)));
        credit.addView(socialIconButton(SocialIcons.github(),
            "GitHub: Tekken 5 Native repository",
            () -> openExternal(TelegramPrompt.GITHUB_URL, "GitHub")));
        credit.addView(socialIconButton(SocialIcons.telegram(),
            "Telegram: NewEra Ports channel",
            () -> openExternal(TelegramPrompt.TELEGRAM_URL, "Telegram")));
        credit.addView(tv("  Created by Satirr Dev", 13, 0xFFDDDDDD, true));
        credit.setPadding(dp(10), dp(8), dp(16), dp(8));
        makeGlass(credit, 24);
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        // v0.20: raised from dp(100) - with two logo buttons the
        // row is wider, and at dp(100) it could reach over a long
        // BIOS status line; at dp(148) it sits beside the title
        // block, above the status/BIOS lines and the menu row.
        cLp.setMargins(0, 0, dp(28), dp(148));
        root.addView(credit, cLp);

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        // v0.22 frosted glass: near-opaque dark gradient, so the
        // artwork glows through faintly while Settings text keeps
        // full contrast (header/title overlap of v0.3 cannot recur
        // at this opacity; panels below carry their own tint).
        GradientDrawable overlayBg = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xE6141418, 0xF20A0A0C});
        overlay.setBackground(overlayBg);
        overlay.setElevation(dp(8));
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        applyArtwork();
        refreshStatus();
    }

    /**
     * v0.20 social logo button: 48dp square touch target, hand-
     * drawn vector mark (SocialIcons, no downloaded logo asset),
     * English accessibility label, opens its link externally.
     */
    ImageButton socialIconButton(android.graphics.drawable.Drawable icon,
            String description, Runnable action) {
        ImageButton b = new ImageButton(this);
        b.setImageDrawable(icon);
        b.setContentDescription(description);
        b.setBackground(glassBg(18));
        b.setPadding(dp(7), dp(7), dp(7), dp(7));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp =
            new LinearLayout.LayoutParams(dp(48), dp(48));
        lp.setMargins(dp(8), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    void addMenuBtn(LinearLayout row, String label, int width, View.OnClickListener l) {
        Button b = btn(label, Color.TRANSPARENT, Color.WHITE);
        b.setBackground(glassBg(16));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, dp(56));
        lp.setMargins(dp(10), 0, 0, 0);
        row.addView(b, lp);
    }

    String human(long bytes) {
        if (bytes >= 1L << 30) return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
        if (bytes >= 1L << 20) return String.format(Locale.US, "%.0f MB", bytes / 1048576.0);
        return bytes + " B";
    }

    // ---------- Persistent pipeline state ----------
    String pipelineState() { return prefs.getString("pipeline_state", ST_NO_ISO); }

    /**
     * An ISO is present and can be played. Presence is the only condition:
     * no hash, exact-size, or serial check gates Play (since v0.4).
     */
    boolean isoPresent() {
        File iso = isoFile();
        return iso.exists() && iso.length() > 0;
    }

    /** Detected region ("USA"/"PAL"); defaults to USA when unknown. */
    String isoRegion() {
        return "PAL".equals(prefs.getString("iso_region", "")) ? "PAL" : "USA";
    }

    /** Detected serial, or the USA default when it could not be read. */
    String isoSerial() {
        String serial = prefs.getString("iso_serial", "");
        return serial.isEmpty() ? IsoDisc.USA_SERIAL : serial;
    }

    /**
     * Lazy serial migration (v0.5). An ISO imported before v0.4 (or whose
     * serial could not be read at import time) has no
     * "iso_serial_detected" record, so diagnostics used to claim
     * "serial not readable, defaulted to USA" even when a serial/region
     * was already stored. When the status, diagnostics, or Play first
     * needs the serial, re-read it once from the already-imported ISO
     * file and store the result. The attempt is stamped per launcher
     * version + ISO file identity ("iso_serial_check"), so it runs at
     * most once per imported file per version, never on every refresh.
     *
     * This is not a verification step: it reads only the volume
     * descriptors, root directory, and SYSTEM.CNF head, it never rejects
     * or delays Play, and any failure simply keeps the stored values /
     * USA default. Play proceeds either way.
     */
    void ensureSerialDetected() {
        try {
            if (prefs.getBoolean("iso_serial_detected", false)) return;
            if (!isoPresent()) return;
            String checkKey = VERSION + "|" + isoCacheKey();
            if (checkKey.equals(prefs.getString("iso_serial_check", ""))) return;
            String serial = null;
            try { serial = IsoDisc.readSerial(isoFile()); }
            catch (Exception ignored) {}
            SharedPreferences.Editor ed = prefs.edit()
                .putString("iso_serial_check", checkKey);
            if (serial != null) {
                String region = IsoDisc.regionOf(serial);
                ed.putString("iso_serial", serial)
                  .putString("iso_region", region != null ? region : "USA")
                  .putBoolean("iso_serial_detected", true);
            }
            // Unreadable: keep whatever serial/region is already stored
            // (legacy imports) or the USA default; only the stamp is saved
            // so the read is not retried until the file or version changes.
            ed.apply();
        } catch (Exception ignored) {
            // Serial detection must never block the launcher or Play.
        }
    }

    /**
     * Honest diagnostics wording for where the shown serial came from:
     * actually read from SYSTEM.CNF, read but an unknown region, not
     * readable (USA assumed), or a stored legacy value that could not be
     * re-read. Call ensureSerialDetected() first.
     */
    String serialSourceText() {
        if (prefs.getBoolean("iso_serial_detected", false)) {
            return IsoDisc.regionOf(isoSerial()) != null
                ? "serial detected from SYSTEM.CNF"
                : "serial detected from SYSTEM.CNF; unknown region, defaulted to USA";
        }
        String stored = prefs.getString("iso_serial", "");
        if ((!stored.isEmpty() && !IsoDisc.USA_SERIAL.equalsIgnoreCase(stored))
                || "PAL".equals(isoRegion()))
            return "serial not re-read from SYSTEM.CNF; stored region kept";
        return "serial not readable from SYSTEM.CNF, defaulted to USA";
    }

    /**
     * Local cache identity for the imported ISO: size + mtime + file name.
     * Deliberately not a content hash, so nothing has to be computed or
     * matched before the game can start.
     */
    String isoCacheKey() {
        File iso = isoFile();
        String name = prefs.getString("iso_name", "tekken5.iso")
            .replaceAll("[^A-Za-z0-9._-]", "_");
        return iso.length() + "-" + iso.lastModified() + "-" + name;
    }

    /** Is the ARMSX2 core packaged in this APK? (libemucore.so) */
    boolean coreInstalled() { return Armsx2Core.coreInstalled(this); }

    void refreshStatus() {
        ensureSerialDetected();
        if (isoPresent()) {
            String name = prefs.getString("iso_name", "tekken5.iso");
            if (coreInstalled()) {
                statusView.setText("\u25A0 Game ready \u00B7 " + name + " \u00B7 "
                    + isoRegion() + " (" + isoSerial() + ")"
                    + " \u00B7 v" + VERSION);
                statusView.setTextColor(0xFF7DFF8A);
                playBtn.setAlpha(1f);
            } else {
                statusView.setText("\u25A0 Game ready \u00B7 " + name + " \u00B7 "
                    + isoRegion() + " (" + isoSerial()
                    + ") \u00B7 ARMSX2 core library missing from this APK (v" + VERSION + ")");
                statusView.setTextColor(0xFFFFC46B);
                playBtn.setAlpha(0.75f);
            }
        } else {
            statusView.setText("\u25A0 No game yet \u00B7 Import ISO to play \u00B7 v"
                + VERSION);
            statusView.setTextColor(0xFFFFC46B);
            playBtn.setAlpha(0.55f);
        }
        if (biosStatusView != null) {
            biosStatusView.setText(BiosGuide.homeStatusLine(
                biosPresent(), biosName()));
            biosStatusView.setTextColor(biosPresent()
                ? 0xFF7DFF8A : 0xFFCCCCCC);
        }
    }

    /** BIOS guide dialog (home BIOS line tap): why a BIOS is needed,
     *  why it cannot be skipped, where the AetherSX2 file usually is,
     *  and a direct Import BIOS button. Never a dead end. */
    void showBiosGuide() {
        new AlertDialog.Builder(this)
            .setTitle(biosPresent()
                ? BiosGuide.STATUS_READY + " - " + biosName()
                : BiosGuide.STATUS_BUILTIN + " - OpenPS2BIOS")
            .setMessage(BiosGuide.GUIDE_TEXT)
            .setPositiveButton(biosPresent() ? "Replace BIOS" : "Import BIOS",
                (d, w) -> { biosImportFromPlay = false; pickBios(); })
            .setNegativeButton("Close", null)
            .show();
    }

    static final int REQ_RUNTIME = 44;

    /**
     * Play: prepare the BIOS for the core, then start the ARMSX2 core
     * activity (com.armsx2.Main) in shell mode in its ":core" process
     * with the ISO path and the effective Settings. No verification
     * step: presence of the imported ISO is the only condition. Our
     * DualShock 2 overlay is attached over the game by the core side
     * (ShellMode); leaving the game returns here.
     */
    /**
     * v0.21 Nice Try screen (impersonating builds only). With
     * {@code restoreDeadlineElapsedMs} > 0 the countdown resumes
     * from that saved deadline (recreate); otherwise a fresh
     * 30-second countdown starts. Taps (except the URL) and Back
     * never skip; the URL opens the official repository
     * externally and the deadline keeps running while away.
     */
    void showNiceTry(long restoreDeadlineElapsedMs) {
        showNiceTry(restoreDeadlineElapsedMs, false);
    }

    /**
     * v0.22 Settings preview ("Simulate Anti Piracy"): shows the
     * exact Nice Try screen with the full 30-second countdown on
     * any build, official included, so it can be tested without
     * re-signing anything. One tap starts it once (the fullscreen
     * view then covers Settings); taps/Back never skip, the URL
     * stays tappable, rotate/recreate resumes the deadline. When
     * the countdown finishes it returns to Settings: no game
     * boot, no build-class change, next Play unaffected.
     */
    void simulateAntiPiracy() {
        if (niceTryView != null) return;
        showNiceTry(0, true);
    }

    void showNiceTry(long restoreDeadlineElapsedMs, boolean simulation) {
        if (niceTryView != null) return;
        niceTrySimulation = simulation;
        long now = SystemClock.elapsedRealtime();
        niceTryCountdown = new BuildIntegrity.Countdown();
        if (restoreDeadlineElapsedMs > 0)
            niceTryCountdown.restore(restoreDeadlineElapsedMs, now);
        else
            niceTryCountdown.start(now);
        niceTryView = new NiceTryView(this,
            () -> openExternal(BuildIntegrity.REPO_URL, "GitHub"));
        niceTryView.setSecondsLeft(
            niceTryCountdown.remainingSeconds(now));
        root.addView(niceTryView, new FrameLayout.LayoutParams(-1, -1));
        niceTryView.bringToFront();
        ui.removeCallbacks(niceTryTick);
        ui.post(niceTryTick);
    }

    /** Countdown served, exactly once (tryFire): the real Play
     *  gate boots through the normal Play path (startup
     *  video/preload included); the v0.22 simulation returns to
     *  Settings instead and never boots or locks anything. */
    void completeNiceTry() {
        boolean simulation = niceTrySimulation;
        if (niceTryView != null) root.removeView(niceTryView);
        niceTryView = null;
        niceTryCountdown = null;
        niceTrySimulation = false;
        if (BuildIntegrity.completionFor(simulation
                ? BuildIntegrity.NiceTryMode.SIMULATION
                : BuildIntegrity.NiceTryMode.PLAY_GATE)
                == BuildIntegrity.Completion.RETURN_TO_SETTINGS) {
            showSettings();
            return;
        }
        niceTryGatePassed = true;
        onPlay();
    }

    void onPlay() {
        // v0.21 integrity check #2: re-check on the Play path
        // before anything boots. Only the impersonating class
        // (official package name, non-official signer) waits on
        // the Nice Try screen - every Play press. Official and
        // honest unofficial builds go straight through. The one
        // Play press that just served the countdown passes via
        // niceTryGatePassed (consumed here, so the next Play
        // press waits again).
        if (niceTryView != null) return;
        boolean gatePassed = niceTryGatePassed;
        niceTryGatePassed = false;
        if (!gatePassed) {
            integrityAtLaunch = IntegrityCheck.check(this);
            if (BuildIntegrity.requiresCountdown(integrityAtLaunch.kind)) {
                showNiceTry(0);
                return;
            }
        }
        // Normally a no-op here (the home status already ran the lazy
        // serial migration); it never gates or fails Play either way.
        ensureSerialDetected();
        if (!isoPresent()) {
            new AlertDialog.Builder(this)
                .setTitle("No game yet")
                .setMessage("Import your Tekken 5 ISO first, then press Play. "
                    + "The ISO is copied into this app; your original file "
                    + "is not modified.")
                .setPositiveButton("Import ISO", (d, w) -> pickIso())
                .setNegativeButton("Close", null)
                .show();
            return;
        }
        if (!coreInstalled()) {
            alert("Core missing",
                "The ARMSX2 core library (libemucore.so) is missing from "
                + "this APK, so the game cannot start. Reinstall the "
                + "complete Tekken 5 Native v" + VERSION + " APK.");
            return;
        }
        final File iso = isoFile();
        new Thread(() -> {
            try {
                File bios = prepareCoreBios();
                ui.post(() -> launchCore(iso, bios));
            } catch (Exception e) {
                ui.post(() -> alert("Could not prepare the BIOS",
                    String.valueOf(e.getMessage())));
            }
        }).start();
    }

    /**
     * Put the BIOS the core will boot from into the core BIOS folder
     * (externalFilesDir/bios, where the core expects it). An imported
     * BIOS dump always wins and is copied there; otherwise the
     * built-in OpenPS2BIOS 0.8 from assets is seeded there. Returns
     * the prepared file; its path goes to the core as an intent extra
     * and the core side records it in its own prefs (this process
     * never writes the core's SharedPreferences, which would be
     * unsafe across processes).
     */
    File prepareCoreBios() throws IOException {
        File ext = getExternalFilesDir(null);
        File dir = new File(ext != null ? ext : getFilesDir(), "bios");
        if (!dir.exists() && !dir.mkdirs())
            throw new IOException("Could not create the BIOS folder.");
        File imported = biosFile();
        if (imported != null) {
            File dest = new File(dir, BiosGuide.safeStoredName(imported.getName()));
            copyFile(imported, dest);
            prefs.edit().putString("bios_source", "imported").apply();
            return dest;
        }
        File dest = new File(dir, "OpenPS2BIOS-0.8.bin");
        if (!dest.exists() || dest.length() == 0) {
            try (InputStream in = getAssets().open("bios/OpenPS2BIOS-0.8.bin");
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(dest))) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        prefs.edit().putString("bios_source", "openps2bios").apply();
        return dest;
    }

    static void copyFile(File src, File dest) throws IOException {
        if (src.getCanonicalPath().equals(dest.getCanonicalPath())) return;
        File tmp = new File(dest.getParentFile(), dest.getName() + ".part");
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new IOException("Could not copy " + src.getName()
                + " into the core BIOS folder.");
        }
    }

    /** Effective Settings snapshot text (Diagnostics session record). */
    String settingsSnapshot() {
        return "Renderer " + PerfStats.rendererLabel(prefs.getString("renderer", "Auto"))
            + " \u00B7 Resolution " + resolutionPreset()
            + " (panel " + panelSize()[0] + "x" + panelSize()[1]
            + ", output " + PerfStats.resolutionOutputOverride(
                resolutionPreset(), panelSize()[0], panelSize()[1]) + ")"
            + " \u00B7 Button layout "
            + (prefs.getString(ControlLayout.PREF_KEY, "").isEmpty()
                ? "default" : "custom")
            + " \u00B7 Target FPS "
            + PerfStats.targetFpsLabel(prefs.getString("target_fps", "Off"))
            + (PerfStats.targetFpsFrameGen(prefs.getString("target_fps", "Off"))
                ? " (LSFG x2, Vulkan, Lossless.dll "
                    + (lsfgDllFile().isFile() ? "imported" : "NOT imported")
                    + ")" : "")
            + " \u00B7 Performance preset "
            + PerfStats.perfPresetLabel(prefs.getString("performance_preset", "Balanced"))
            + " \u00B7 Frame skipping "
            + PerfStats.frameSkipLabel(prefs.getString("frame_skip", "1"))
            + (PerfStats.targetFpsFrameGen(prefs.getString("target_fps", "Off"))
                    && lsfgDllFile().isFile()
                ? " (effective Off: LSFG frame generation needs every frame)" : "")
            + " \u00B7 Aspect ratio "
            + PerfStats.aspectRatioLabel(prefs.getString("aspect_ratio", PerfStats.ASPECT_STRETCH))
            + " \u00B7 Fast boot " + (prefs.getBoolean("fast_boot", true) ? "on" : "off")
            + " \u00B7 EE cycle scale "
            + PerfStats.eeCycleScaleLabel(prefs.getString("ee_cycle_scale", "50%"))
            + " \u00B7 Startup video " + (prefs.getBoolean("startup_video", true) ? "on" : "off")
            + " \u00B7 FPS counter " + (prefs.getBoolean("fps_counter", true) ? "on" : "off")
            + " \u00B7 Mute " + (prefs.getBoolean("mute", false) ? "on" : "off")
            + " \u00B7 Cheats " + (prefs.getBoolean("cheats_enabled", false)
                ? "on (" + cheatEnabledNames().size() + " enabled)" : "off")
            + " \u00B7 Left pad " + prefs.getString("left_stick_mode", "Hybrid")
            + " \u00B7 BIOS " + prefs.getString("bios_source", "openps2bios");
    }

    void launchCore(File iso, File bios) {
        // Session record for Diagnostics: counter, settings snapshot,
        // thermal status, wall-clock start. Guest frame counts live
        // in the core process and are not claimed here.
        int session = prefs.getInt("perf_session_counter", 0) + 1;
        prefs.edit()
            .putInt("perf_session_counter", session)
            .putInt("perf_session_number", session)
            .putString("perf_prev_settings",
                prefs.getString("perf_session_settings", ""))
            .putString("perf_session_settings", settingsSnapshot())
            .putLong("perf_session_start_elapsed_ms", SystemClock.elapsedRealtime())
            .putLong("perf_session_start_wall_ms", System.currentTimeMillis())
            .putLong("perf_session_end_elapsed_ms", 0)
            .putInt("perf_session_thermal_start", ThermalStatus.current(this))
            .apply();

        Intent i = new Intent();
        i.setClassName(getPackageName(), ShellContract.CORE_ACTIVITY);
        i.putExtra(ShellContract.EXTRA_PATH, Uri.fromFile(iso).toString());
        i.putExtra(ShellContract.EXTRA_SHELL, true);
        i.putExtra(ShellContract.EXTRA_BIOS_PATH, bios.getAbsolutePath());
        i.putExtra(ShellContract.EXTRA_RENDERER, coreRendererValue());
        // v0.14 Graphics Driver: core LaunchExtras resolves this id
        // against installed packs and falls back safely if missing.
        i.putExtra("armsx2.driver", graphicsDriverId());
        i.putExtra(ShellContract.EXTRA_FAST_BOOT, prefs.getBoolean("fast_boot", true));
        i.putExtra(ShellContract.EXTRA_UPSCALE, coreUpscaleValue());
        i.putExtra(ShellContract.EXTRA_EE_CYCLE_RATE, coreEeCycleRateValue());
        i.putExtra(ShellContract.EXTRA_FPS_COUNTER, prefs.getBoolean("fps_counter", true));
        i.putExtra(ShellContract.EXTRA_MUTED, prefs.getBoolean("mute", false));
        // v0.17: Target FPS 30/45/60 and frame skipping work
        // together; only active LSFG (90/120 + DLL) forces
        // skipping Off (stated in Settings + snapshot above).
        i.putExtra(ShellContract.EXTRA_FRAME_SKIP,
            (PerfStats.targetFpsFrameGen(prefs.getString("target_fps", "Off"))
                && !lsfgDllFile().isFile())
                ? PerfStats.frameSkipValue(prefs.getString("frame_skip", "1"))
                : PerfStats.effectiveFrameSkip(
                    prefs.getString("target_fps", "Off"),
                    prefs.getString("frame_skip", "1")));
        i.putExtra(ShellContract.EXTRA_PERF_PRESET,
            PerfStats.perfPresetJson(prefs.getString("performance_preset", "Balanced")));
        i.putExtra(ShellContract.EXTRA_TARGET_FPS,
            PerfStats.targetFpsValue(prefs.getString("target_fps", "Off")));
        i.putExtra(ShellContract.EXTRA_LSFG_DLL_PATH,
            lsfgDllFile().isFile() ? lsfgDllFile().getAbsolutePath() : "");
        // v0.13 preload: the core boots behind the startup video
        // overlay in its own activity; no serial video activity.
        i.putExtra(ShellContract.EXTRA_STARTUP_VIDEO,
            prefs.getBoolean("startup_video", true));
        // v0.13 cheats: master + per-cheat Enable list, applied by
        // ShellMode through NativeApp.setEnabledPatches at boot.
        i.putExtra(ShellContract.EXTRA_CHEATS_ENABLED,
            prefs.getBoolean("cheats_enabled", false));
        i.putExtra(ShellContract.EXTRA_CHEAT_NAMES,
            allCheatNames().toArray(new String[0]));
        i.putExtra(ShellContract.EXTRA_CHEAT_ENABLED_NAMES,
            cheatEnabledNames().toArray(new String[0]));
        i.putExtra(ShellContract.EXTRA_BUNDLED_PATCH_NAMES,
            bundledPatchNames().toArray(new String[0]));
        i.putExtra(ShellContract.EXTRA_BUNDLED_PATCH_ENABLED_NAMES,
            bundledEnabledNames().toArray(new String[0]));
        i.putExtra(ShellContract.EXTRA_ASPECT_RATIO,
            PerfStats.aspectRatioCode(prefs.getString("aspect_ratio", PerfStats.ASPECT_STRETCH)));
        // v0.12: resolution preset surface cap + editable button
        // layout/style, forwarded by intent so the ":core" overlay
        // never reads a stale SharedPreferences cache.
        i.putExtra(ShellContract.EXTRA_OUTPUT_RESOLUTION,
            PerfStats.resolutionOutputOverride(resolutionPreset(),
                panelSize()[0], panelSize()[1]));
        i.putExtra(ShellContract.EXTRA_CTL_LAYOUT,
            prefs.getString(ControlLayout.PREF_KEY, ""));
        i.putExtra(ShellContract.EXTRA_CTL_SIZE, prefs.getInt("ctl_size", 100));
        i.putExtra(ShellContract.EXTRA_CTL_OPACITY,
            prefs.getInt("ctl_opacity", 60));
        // v0.19 left pad mode (default Hybrid; Analog / D-Pad /
        // Face Buttons remain selectable). No right stick.
        i.putExtra(ShellContract.EXTRA_LEFT_STICK_MODE,
            stickModeValue(prefs.getString("left_stick_mode", "Hybrid")));
        // Unique per Play press: lets the core distinguish this fresh
        // session from Android restoring the previous session's
        // intent after Exit (which must not boot the game again).
        i.putExtra(ShellContract.EXTRA_SESSION_TOKEN,
            SystemClock.elapsedRealtime() ^ (System.nanoTime() << 1));
        startActivityForResult(i, REQ_RUNTIME);
    }

    /** Settings renderer -> core renderer value. Auto (v0.14
     *  default): OpenGL on stock Mali (user's Mali-G57/T615 runs
     *  OpenGL smoother than stock Vulkan), Vulkan when a custom
     *  driver (MaliSX2/Turnip) is selected or on Adreno. */
    static String stickModeValue(String label) {
        if ("Analog".equals(label)) return "analog";
        if ("Face Buttons".equals(label)) return "face";
        if ("D-Pad".equals(label)) return "dpad";
        return "hybrid";
    }

    String coreRendererValue() {
        switch (PerfStats.rendererCode(prefs.getString("renderer", "Auto"))) {
            case Armsx2Core.RENDERER_VULKAN: return "vulkan";
            case Armsx2Core.RENDERER_OPENGL: return "opengl";
            default:
                if (!"system".equals(graphicsDriverId())) return "vulkan";
                String fam = GpuTier.family(GpuProbe.probe().renderer,
                    GpuProbe.probe().vendor);
                if ("Mali".equals(fam)) return "opengl";
                if ("Adreno".equals(fam)) return "vulkan";
                return "auto";
        }
    }

    // ---------- Graphics Driver (v0.14): Turnip / MaliSX2 / custom ----------
    // The core already loads AdrenoTools-style packs from
    // filesDir/drivers/<id>/ (meta.json + .so); our Settings is the
    // only face. No driver binary is bundled: the user imports
    // their own .zip. Turnip packs only fit Adreno, MaliSX2 only
    // Mali; a mismatch is rejected with a clear message. Selecting
    // a pack forwards its id via the armsx2.driver launch extra;
    // the core falls back to the system driver if it cannot load.
    String graphicsDriverId() {
        String id = prefs.getString("graphics_driver_id", "system");
        if (id == null || id.isEmpty()) return "system";
        if (!"system".equals(id)
                && !new File(new File(getFilesDir(), "drivers"), id).isDirectory())
            return "system";
        return id;
    }
    java.util.List<File> installedDriverDirs() {
        java.util.List<File> out = new ArrayList<>();
        File root = new File(getFilesDir(), "drivers");
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs != null) {
            Arrays.sort(dirs, Comparator.comparing(File::getName));
            for (File d : dirs)
                if (new File(d, "meta.json").isFile()) out.add(d);
        }
        return out;
    }
    String driverMeta(File dir, String key) {
        try {
            byte[] b = java.nio.file.Files.readAllBytes(
                new File(dir, "meta.json").toPath());
            return new org.json.JSONObject(new String(b, "UTF-8"))
                .optString(key, "");
        } catch (Exception e) { return ""; }
    }
    String driverFamily(File dir) {
        String hay = (dir.getName() + " " + driverMeta(dir, "name")
            + " " + driverMeta(dir, "libraryName")).toLowerCase(Locale.US);
        if (hay.contains("malisx2") || hay.contains("libmali")) return "Mali";
        if (hay.contains("freedreno") || hay.contains("turnip")) return "Adreno";
        return "";
    }
    String graphicsDriverStatus() {
        String id = graphicsDriverId();
        GpuProbe.Result gpu = GpuProbe.probe();
        String fam = GpuTier.family(gpu.renderer, gpu.vendor);
        if ("system".equals(id))
            return "System default driver (" + fam + "). "
                + ("Mali".equals(fam)
                    ? "MaliSX2 packs fit this GPU; Turnip is Adreno-only."
                    : "Adreno".equals(fam)
                    ? "Turnip packs fit this GPU; MaliSX2 is Mali-only."
                    : "Import a pack that matches your GPU.");
        File dir = new File(new File(getFilesDir(), "drivers"), id);
        String name = driverMeta(dir, "name");
        return "Active: " + (name.isEmpty() ? id : name)
            + " (" + driverFamily(dir) + " pack, Vulkan). "
            + "If it fails to load, the core falls back to the "
            + "system driver; pick System default here to undo.";
    }
    void pickDriverZip() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_DRIVER);
    }
    void importDriverZip(Uri uri) {
        new Thread(() -> {
            File tmpDir = null;
            try {
                String display = queryDisplayName(uri);
                String base = display == null ? "custom-driver" : display;
                if (base.toLowerCase(Locale.US).endsWith(".zip"))
                    base = base.substring(0, base.length() - 4);
                String id = base.replaceAll("[^A-Za-z0-9._-]", "_");
                if (id.isEmpty()) id = "custom-driver";
                File root = new File(getFilesDir(), "drivers");
                root.mkdirs();
                tmpDir = new File(root, id + ".part");
                deleteRecursively(tmpDir);
                tmpDir.mkdirs();
                boolean hasMeta = false, hasSo = false;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     java.util.zip.ZipInputStream zip =
                         new java.util.zip.ZipInputStream(in)) {
                    if (in == null) throw new IOException(
                        "Could not open the selected file");
                    java.util.zip.ZipEntry e;
                    byte[] buf = new byte[65536];
                    while ((e = zip.getNextEntry()) != null) {
                        String name = e.getName();
                        // Packs are flat: meta.json + .so at the root.
                        String leaf = name.substring(name.lastIndexOf('/') + 1);
                        if (leaf.isEmpty() || e.isDirectory()) continue;
                        if (!leaf.equals("meta.json")
                                && !leaf.endsWith(".so")) continue;
                        File outFile = new File(tmpDir, leaf);
                        try (OutputStream out = new BufferedOutputStream(
                                new FileOutputStream(outFile))) {
                            int n;
                            while ((n = zip.read(buf)) > 0)
                                out.write(buf, 0, n);
                        }
                        if (leaf.equals("meta.json")) hasMeta = true;
                        if (leaf.endsWith(".so")) hasSo = true;
                    }
                }
                if (!hasSo) throw new IOException(
                    "That zip has no driver .so at its root. Pick an "
                    + "AdrenoTools/MaliSX2/Turnip driver pack .zip "
                    + "(meta.json + libvulkan_*.so).");
                if (!hasMeta) {
                    // Synthesize meta like the core does for packs
                    // that omit it.
                    String lib = "";
                    File[] fs = tmpDir.listFiles();
                    if (fs != null) for (File f : fs)
                        if (f.getName().endsWith(".so")) lib = f.getName();
                    String meta = "{\"name\":\"" + id
                        + "\",\"libraryName\":\"" + lib + "\"}";
                    java.nio.file.Files.write(
                        new File(tmpDir, "meta.json").toPath(),
                        meta.getBytes("UTF-8"));
                }
                String fam = driverFamily(tmpDir);
                String gpuFam = GpuTier.family(GpuProbe.probe().renderer,
                    GpuProbe.probe().vendor);
                if (!fam.isEmpty() && !fam.equals(gpuFam))
                    throw new IOException("This is a " + fam
                        + " driver pack, but this phone's GPU is "
                        + gpuFam + ". Turnip only works on Adreno, "
                        + "MaliSX2 only on Mali. Nothing was installed.");
                File dest = new File(root, id);
                deleteRecursively(dest);
                if (!tmpDir.renameTo(dest))
                    throw new IOException("Could not store the driver pack");
                tmpDir = null;
                prefs.edit().putString("graphics_driver_id", id).apply();
                final String driverId = id;
                ui.post(() -> {
                    showSettings();
                    alert("Graphics driver imported",
                        "Installed and selected: " + driverId + ". It applies "
                        + "on the next Play (Vulkan). If the game fails "
                        + "to start with it, pick System default in "
                        + "Settings > Graphics Driver. Custom drivers "
                        + "can crash or break rendering; the system "
                        + "driver is always the safe fallback.");
                });
            } catch (Exception e) {
                if (tmpDir != null) deleteRecursively(tmpDir);
                ui.post(() -> alert("Driver import failed",
                    String.valueOf(e.getMessage())));
            }
        }).start();
    }
    void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursively(k);
        f.delete();
    }
    String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {}
        return null;
    }

    /** Resolution preset -> core upscale multiplier (render height
     *  = preset height; Native device = panel short side). */
    float coreUpscaleValue() {
        return PerfStats.resolutionUpscale(resolutionPreset(), panelSize()[1]);
    }

    /** Settings EE cycle scale -> core EECycleRate step (-3=50%, -1=75%, 0=100%). */
    int coreEeCycleRateValue() {
        switch (PerfStats.eeCycleScalePercent(
                prefs.getString("ee_cycle_scale", "50%"))) {
            case Armsx2Core.EE_CYCLE_50: return -3;
            case Armsx2Core.EE_CYCLE_75: return -1;
            default: return 0;
        }
    }

    // ---------- Lossless.dll for LSFG frame generation (v0.13) ----------
    /** Imported Lossless.dll in app storage (same folder the core
     *  frontend uses). The core reads LSFG shaders out of the
     *  user's own file at runtime; no DLL ships in the APK. */
    File lsfgDllFile() {
        File dir = new File(getFilesDir(), "lsfg");
        dir.mkdirs();
        return new File(dir, "Lossless.dll");
    }
    String lsfgDllStatus() {
        File f = lsfgDllFile();
        return f.isFile() && f.length() > 0
            ? "Lossless.dll imported (" + human(f.length()) + ")"
            : "Lossless.dll not imported";
    }
    void pickLsfgDll() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_LSFG_DLL);
    }
    void importLsfgDll(Uri uri) {
        new Thread(() -> {
            File tmp = new File(lsfgDllFile().getParentFile(), "Lossless.dll.part");
            try {
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new BufferedOutputStream(
                         new FileOutputStream(tmp))) {
                    if (in == null)
                        throw new IOException("Could not open the selected file");
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                // Basic honesty check only (MZ/PE header): the core
                // validates that real LSFG shaders are inside and
                // says so on its LSFG OSD line if they are not.
                byte[] head = new byte[2];
                try (InputStream in = new FileInputStream(tmp)) {
                    if (in.read(head) != 2 || head[0] != 'M' || head[1] != 'Z')
                        throw new IOException("That file is not a Windows DLL "
                            + "(no MZ header). Pick Lossless.dll from your own "
                            + "Lossless Scaling installation.");
                }
                File dest = lsfgDllFile();
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest))
                    throw new IOException("Could not store Lossless.dll");
                ui.post(() -> {
                    showSettings();
                    alert("Lossless.dll imported",
                        "Stored in app storage (" + human(dest.length())
                        + "). Target FPS 90/120 will use it for LSFG frame "
                        + "generation on the next Play. It still needs a "
                        + "supported GPU (Adreno 7xx or newer, Adreno 6xx on "
                        + "Turnip, or Mali on malisx2 - stock Mali drivers "
                        + "are not supported) and a panel that can show "
                        + "90/120 Hz; a 60 Hz panel cannot display them. "
                        + "If it cannot run, the game shows why on the "
                        + "LSFG line of the FPS counter.");
                });
            } catch (Exception e) {
                tmp.delete();
                ui.post(() -> alert("Lossless.dll import failed",
                    String.valueOf(e.getMessage())));
            }
        }).start();
    }

    // ---------- Import ISO / BIOS (SAF, no verification) ----------
    void pickIso() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_ISO);
    }

    /** BIOS slot: the ARMSX2/PCSX2 core needs a PS2 BIOS file from
     *  the user's own console (no skip-BIOS/HLE in this core; see
     *  BiosGuide). Import is only ever this explicit SAF picker tap:
     *  the app never reads another app's folder by itself. Any file
     *  name/extension is accepted (.bin/.rom/.img/free name) with no
     *  hash/size gate; the shell only stores the picked file and
     *  passes its path to the core at Play. It never downloads or
     *  bundles a BIOS. */
    void pickBios() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_BIOS);
    }

    void importBios(Uri uri) {
        ProgressDialogShim pd = new ProgressDialogShim(this, "Importing BIOS\u2026");
        new Thread(() -> {
            // Copy to a temp file first and only replace the old BIOS
            // after the copy succeeds, so a failed re-import cannot
            // destroy a working BIOS slot.
            File tmp = new File(biosDir(), ".bios-import.part");
            try {
                String name = displayName(uri);
                if (name == null || name.trim().isEmpty()) name = "bios.bin";
                String safe = BiosGuide.safeStoredName(name);
                File dest = new File(biosDir(), safe);
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("Could not open the selected file");
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                if (tmp.length() == 0) {
                    tmp.delete();
                    throw new IOException("The selected BIOS file is empty, so it "
                        + "cannot contain BIOS firmware. Pick your PS2 BIOS file "
                        + "again - the same file you use in AetherSX2 works.");
                }
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest))
                    throw new IOException("Could not store the imported BIOS file");
                // One BIOS slot: remove any previous BIOS file.
                File[] old = biosDir().listFiles();
                if (old != null)
                    for (File f : old)
                        if (!f.equals(dest)) f.delete();
                prefs.edit().putString("bios_name", name)
                    .putString("bios_path", dest.getAbsolutePath()).apply();
                final String fName = name;
                final long fSize = dest.length();
                final boolean fromPlay = biosImportFromPlay;
                biosImportFromPlay = false;
                ui.post(() -> {
                    pd.dismiss(); refreshStatus();
                    if (!fromPlay) showSettings();
                    alert(BiosGuide.STATUS_READY,
                        fName + " imported (" + human(fSize) + ").\n\n"
                        + (fromPlay
                            ? "Press Play to boot straight into the game."
                            : "Press Play on the home screen to boot straight "
                                + "into the game."));
                });
            } catch (Exception e) {
                tmp.delete();
                biosImportFromPlay = false;
                ui.post(() -> {
                    pd.dismiss();
                    new AlertDialog.Builder(this)
                        .setTitle("BIOS import failed")
                        .setMessage(String.valueOf(e.getMessage()))
                        .setPositiveButton("Try again",
                            (d, w) -> pickBios())
                        .setNegativeButton("Close", null).show();
                });
            }
        }).start();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_RUNTIME) {
            // Back from the game (core process has exited): close the
            // session record and refresh the home status.
            prefs.edit()
                .putLong("perf_session_end_elapsed_ms",
                    SystemClock.elapsedRealtime())
                .putInt("perf_session_thermal_end",
                    ThermalStatus.current(this))
                .apply();
            refreshStatus();
            return;
        }
        if (req == REQ_LOG) {
            // SAVE LOG: cancelling the document picker is a silent no-op.
            if (res == RESULT_OK && data != null && data.getData() != null)
                writeLogTo(data.getData());
            pendingLogText = null;
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_ISO) importIso(uri);
        else if (req == REQ_BIOS) importBios(uri);
        else if (req == REQ_LSFG_DLL) importLsfgDll(uri);
        else if (req == REQ_CHEAT) importCheatFile(uri);
        else if (req == REQ_DRIVER) importDriverZip(uri);
        else if (req == REQ_BG) importArtwork(uri, true);
        else if (req == REQ_LOGO) importArtwork(uri, false);
    }

    String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {}
        return "file";
    }

    /**
     * Import = copy the chosen file into app storage, then it can be played
     * immediately. No hash, exact-size, or serial check can reject it
     * (since v0.4); the serial is read afterwards only to detect the region/boot
     * ELF, defaulting to USA when unreadable. The only failure besides I/O
     * is a file that is not a disc image at all.
     */
    void importIso(Uri uri) {
        ProgressDialogShim pd = new ProgressDialogShim(this, "Importing ISO\u2026");
        new Thread(() -> {
            File tmp = new File(gameDir(), "tekken5.iso.part");
            try {
                long total = -1;
                try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        int idx = c.getColumnIndex(OpenableColumns.SIZE);
                        if (idx >= 0 && !c.isNull(idx)) total = c.getLong(idx);
                    }
                }
                if (total > 0 && gameDir().getUsableSpace() < total)
                    throw new IOException("Not enough free space: need " + human(total)
                        + ", available " + human(gameDir().getUsableSpace()));
                long done = 0;
                try (InputStream in = new BufferedInputStream(getContentResolver().openInputStream(uri));
                     OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
                    byte[] buf = new byte[1 << 20];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        final long d = done, t = total;
                        ui.post(() -> pd.update(t > 0 ? (int) (d * 100 / t) : -1,
                            "Copying: " + human(d) + (t > 0 ? " / " + human(t) : "")));
                    }
                }
                if (!IsoDisc.looksLikeIsoImage(tmp)) {
                    tmp.delete();
                    ui.post(() -> { pd.dismiss(); alert("Could not read that file as an ISO",
                        "That file does not look like a disc image (no ISO9660/UDF "
                        + "volume descriptor was found), so it cannot be booted. "
                        + "Choose a Tekken 5 PS2 ISO file from your own copy."); });
                    return;
                }
                // Lightweight, non-blocking region detection only. A
                // serial that was read but is not a known Tekken 5 region
                // still counts as detected (diagnostics say so honestly);
                // only the boot region falls back to USA.
                String serial = null;
                try { serial = IsoDisc.readSerial(tmp); } catch (Exception ignored) {}
                String region = IsoDisc.regionOf(serial);
                boolean serialDetected = serial != null;
                if (region == null) region = "USA";
                if (!serialDetected) serial = IsoDisc.USA_SERIAL;
                File dest = isoFile();
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest)) throw new IOException("Could not rename the imported ISO copy.");
                String name = displayName(uri);
                // Same stamp ensureSerialDetected() uses, so the serial
                // read above is not repeated by the lazy migration.
                String checkKey = VERSION + "|" + dest.length() + "-"
                    + dest.lastModified() + "-"
                    + name.replaceAll("[^A-Za-z0-9._-]", "_");
                prefs.edit()
                    .remove("iso_hash").remove("iso_sha256") // legacy v0.1-v0.3 records
                    .putString("iso_region", region)
                    .putString("iso_serial", serial)
                    .putBoolean("iso_serial_detected", serialDetected)
                    .putString("iso_serial_check", checkKey)
                    .putString("iso_name", name)
                    .putLong("iso_size", dest.length())
                    .putLong("iso_mtime", dest.lastModified())
                    .putString("pipeline_state", ST_IMPORTED)
                    .remove("prepare_step")
                    .apply();
                String artNote = extractIsoArtwork(dest);
                final String fRegion = region, fSerial = serial;
                final boolean fDetected = serialDetected;
                ui.post(() -> { pd.dismiss(); refreshStatus(); applyArtwork();
                    alert("Game ready",
                        name + " imported (" + human(dest.length()) + ")."
                        + "\nRegion: " + fRegion + " (" + fSerial + ")"
                        + (fDetected && IsoDisc.regionOf(fSerial) != null
                            ? ", detected from the disc."
                            : fDetected
                                ? " \u2014 serial detected from the disc, but the region "
                                    + "is unknown, so USA is assumed."
                                : " \u2014 the disc serial could not be read, so USA is assumed.")
                        + "\nYour original ISO was not modified." + artNote
                        + "\n\nPress Play to go straight into the game."); });
            } catch (Exception e) {
                tmp.delete();
                ui.post(() -> { pd.dismiss(); alert("Import failed", String.valueOf(e.getMessage())); });
            }
        }).start();
    }

    void alert(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("OK", null).show();
    }

    void openYouTube() {
        Uri uri = Uri.parse("https://www.youtube.com/@tirrdev");
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            i.setPackage("com.google.android.youtube");
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
            catch (Exception e2) { alert("YouTube", "No browser/app is available to open youtube.com/@tirrdev"); }
        }
    }

    // ---------- Overlay helpers (PES6 pattern) ----------
    LinearLayout openOverlay(String title) {
        overlay.removeAllViews();
        overlay.setVisibility(View.VISIBLE);
        overlay.bringToFront(); // header always above the home logo/cover
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(14), dp(20), dp(10));
        Button back = btn("\u2190", Color.TRANSPARENT, Color.WHITE);
        back.setOnClickListener(v -> overlay.setVisibility(View.GONE));
        head.addView(back);
        TextView t = tv("  " + title, 26, 0xFFFF4B4B, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        Button done = btn("Done", ACCENT, Color.WHITE);
        done.setOnClickListener(v -> overlay.setVisibility(View.GONE));
        head.addView(done, new LinearLayout.LayoutParams(dp(170), dp(52)));
        overlay.addView(head);
        View line = new View(this); line.setBackgroundColor(ACCENT);
        overlay.addView(line, new LinearLayout.LayoutParams(-1, dp(2)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(18), dp(24), dp(24));
        scroll.addView(body);
        overlay.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return body;
    }

    LinearLayout panel(LinearLayout parent, String title) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(glassBg(20));
        p.setElevation(dp(8));
        p.setPadding(dp(20), dp(16), dp(20), dp(16));
        TextView t = tv(title, 19, Color.WHITE, true);
        t.setLetterSpacing(0.12f);
        p.addView(t);
        View line = new View(this); line.setBackgroundColor(ACCENT);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(90), dp(3));
        ll.setMargins(0, dp(6), 0, dp(12));
        p.addView(line, ll);
        // Horizontal parent: equal-width columns. Vertical parent: full width.
        if (parent.getOrientation() == LinearLayout.HORIZONTAL)
            parent.addView(p, new LinearLayout.LayoutParams(0, -2, 1f));
        else
            parent.addView(p, new LinearLayout.LayoutParams(-1, -2));
        return p;
    }

    void spinnerRow(LinearLayout p, String label, String key, String[] options, String def) {
        spinnerRow(p, label, key, options, def, null);
    }

    void spinnerRow(LinearLayout p, String label, String key, String[] options, String def,
                    Runnable onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(tv(label, 15, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        String cur = prefs.getString(key, def);
        int sel = Arrays.asList(options).indexOf(cur);
        sp.setSelection(sel >= 0 ? sel : 0);
        // The first callback is the programmatic selection above, not
        // a user choice: do not write it back as if the user picked it
        // (that made tier defaults indistinguishable from explicit
        // choices). A stored value missing from the options (e.g. the
        // old internal resolution 1.5x) does migrate to options[0].
        final boolean[] initial = {true};
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> a, View v, int i, long id) {
                if (initial[0]) {
                    initial[0] = false;
                    if (options[i].equals(cur)) return;
                }
                prefs.edit().putString(key, options[i]).apply();
                if (onChange != null) onChange.run();
            }
            public void onNothingSelected(AdapterView<?> a) {}
        });
        row.addView(sp, new LinearLayout.LayoutParams(dp(230), dp(52)));
        p.addView(row);
    }

    void switchRow(LinearLayout p, String label, String key, boolean def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(tv(label, 15, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean(key, c).apply());
        row.addView(sw);
        p.addView(row);
    }

    void sliderRow(LinearLayout p, String label, String key, int def, int max, Runnable onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(tv(label, 15, Color.WHITE, false), new LinearLayout.LayoutParams(dp(190), -2));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(prefs.getInt(key, def));
        TextView val = tv(sb.getProgress() + "%", 15, Color.WHITE, false);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) {
                val.setText(prog + "%");
                prefs.edit().putInt(key, prog).apply();
                if (onChange != null) onChange.run();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(val, new LinearLayout.LayoutParams(dp(64), -2));
        p.addView(row);
    }

    // ---------- Settings: Graphics + Controls ----------
    void showSettings() {
        LinearLayout body = openOverlay("Settings");
        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(cols);
        LinearLayout gfx = panel(cols, "GRAPHICS");
        View gap = new View(this);
        cols.addView(gap, new LinearLayout.LayoutParams(dp(18), 1));
        LinearLayout ctl = panel(cols, "CONTROLS");

        GpuProbe.applyTierDefaults(prefs);
        GpuProbe.Result gpu = GpuProbe.probe();
        spinnerRow(gfx, "Renderer", "renderer",
            new String[]{"Auto", "Vulkan", "OpenGL"}, "Auto");
        TextView rendererNote = tv("Auto (default): OpenGL on "
            + "stock Mali (smoother on Mali-G57/Unisoc T615), Vulkan "
            + "on Adreno or when a custom driver below is selected. "
            + "Pick Vulkan/OpenGL to force one.",
            13, 0xFFBBBBBB, false);
        rendererNote.setPadding(0, dp(4), 0, dp(6));
        gfx.addView(rendererNote);
        gfx.addView(tv("Graphics Driver", 15, Color.WHITE, true));
        gfx.addView(tv(graphicsDriverStatus(), 13, 0xFFCCCCCC, false));
        {
            java.util.List<File> drivers = installedDriverDirs();
            String[] labels = new String[drivers.size() + 1];
            labels[0] = "System default";
            for (int di = 0; di < drivers.size(); di++) {
                String nm = driverMeta(drivers.get(di), "name");
                labels[di + 1] = (nm.isEmpty()
                    ? drivers.get(di).getName() : nm)
                    + " (" + driverFamily(drivers.get(di)) + ")";
            }
            Spinner driverSpinner = new Spinner(this);
            ArrayAdapter<String> driverAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
            driverAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
            driverSpinner.setAdapter(driverAdapter);
            int sel = 0;
            for (int di = 0; di < drivers.size(); di++)
                if (drivers.get(di).getName().equals(graphicsDriverId()))
                    sel = di + 1;
            driverSpinner.setSelection(sel);
            driverSpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override public void onItemSelected(
                            AdapterView<?> parent, View view,
                            int pos, long id) {
                        String pick = pos == 0 ? "system"
                            : drivers.get(pos - 1).getName();
                        if (!pick.equals(graphicsDriverId())) {
                            prefs.edit().putString(
                                "graphics_driver_id", pick).apply();
                            showSettings();
                        }
                    }
                    @Override public void onNothingSelected(
                            AdapterView<?> parent) {}
                });
            gfx.addView(driverSpinner,
                new LinearLayout.LayoutParams(-1, dp(50)));
            Button importDriverBtn = btn("Import custom driver (.zip)",
                0xFF1C1C20, Color.WHITE);
            importDriverBtn.setOnClickListener(v -> pickDriverZip());
            LinearLayout.LayoutParams idLp =
                new LinearLayout.LayoutParams(-1, dp(50));
            idLp.setMargins(0, dp(8), 0, dp(6));
            gfx.addView(importDriverBtn, idLp);
            if (!"system".equals(graphicsDriverId())) {
                Button delDriverBtn = btn("Delete selected driver",
                    Color.TRANSPARENT, 0xFFFF6B6B);
                delDriverBtn.setOnClickListener(v -> {
                    deleteRecursively(new File(
                        new File(getFilesDir(), "drivers"),
                        graphicsDriverId()));
                    prefs.edit().putString(
                        "graphics_driver_id", "system").apply();
                    showSettings();
                });
                gfx.addView(delDriverBtn,
                    new LinearLayout.LayoutParams(-1, dp(50)));
            }
            gfx.addView(tv("Turnip packs are Adreno-only, MaliSX2 "
                + "packs are Mali-only; a pack for the wrong GPU is "
                + "rejected. No driver is bundled - import your own "
                + ".zip (meta.json + libvulkan_*.so). Custom drivers "
                + "can crash or break rendering; System default is "
                + "the safe fallback and applies on the next Play.",
                13, 0xFFBBBBBB, false));
        }
        spinnerRow(gfx, "Performance preset", "performance_preset",
            PerfStats.PERF_PRESET_OPTIONS, PerfStats.PERF_PRESET_BALANCED,
            () -> {
                // One-tap bundle (v0.17): writes the existing
                // prefs below; nothing changes silently later.
                if (PerfStats.isMaliLowPreset(
                        prefs.getString("performance_preset", "Balanced"))) {
                    prefs.edit()
                        .putString("resolution_preset", "360p")
                        .putString("frame_skip", "1")
                        .putString("ee_cycle_scale", "50%")
                        .putString("renderer", "Auto")
                        .apply();
                } else {
                    prefs.edit()
                        .putString("resolution_preset", PerfStats.RES_NATIVE_PS2)
                        .putString("frame_skip", "1")
                        .apply();
                }
                showSettings();
            });
        TextView presetNote = tv("Mali low-end (v0.17) is a one-tap "
            + "bundle for Mali-G57-class phones: 360p resolution, "
            + "frame skipping 1, EE cycle scale 50%, renderer Auto "
            + "(OpenGL on stock Mali), plus Minimum blending, "
            + "mipmap off and Partial texture preloading in the "
            + "core. Balanced restores Native PS2 (448p) and the "
            + "locked graphics defaults. Target FPS is not "
            + "changed by the preset. You can still adjust every "
            + "setting below afterwards.",
            13, 0xFFBBBBBB, false);
        presetNote.setPadding(0, dp(4), 0, dp(6));
        gfx.addView(presetNote);
        spinnerRow(gfx, "Resolution", "resolution_preset",
            PerfStats.RESOLUTION_OPTIONS, PerfStats.RES_NATIVE_PS2);
        TextView resNote = tv("Resolution presets set the render "
            + "height and cap the output surface at the same height, "
            + "so the phone's display hardware does the final upscale "
            + "instead of the GPU presenting a full-panel frame (the "
            + "double work that hurts low-end phones). Your panel is "
            + panelSize()[0] + "x" + panelSize()[1] + ": Native device "
            + "renders about " + Math.round(640f * panelSize()[1] / 448f)
            + "x" + panelSize()[1] + " (the PS2 picture is not "
            + "square-pixel, so exact panel size on both axes is not "
            + "possible). Native PS2 (448p) is the old 1x default; "
            + "360p/240p/144p render fewer pixels for more fps; "
            + "720p and up render more and will be slower here.",
            13, 0xFFBBBBBB, false);
        resNote.setPadding(0, dp(4), 0, dp(6));
        gfx.addView(resNote);
        spinnerRow(gfx, "Frame skipping", "frame_skip",
            new String[]{"Off", "1", "2", "3", "4", "5"}, "1");
        spinnerRow(gfx, "Target FPS", "target_fps",
            PerfStats.TARGET_FPS_OPTIONS, PerfStats.TARGET_FPS_OFF);
        TextView targetNote = tv("Target FPS Off (default) changes "
            + "nothing. 30/45/60 cap the presented frame rate (the "
            + "game itself keeps running at Normal Speed 105%, which "
            + "presents about 63 uncapped, so 60 is a real cap too). "
            + "The counter shows a Presented FPS line under a cap - "
            + "that is the number the cap controls; the plain FPS "
            + "number is the guest rate and does not move. A cap "
            + "cannot raise fps above what the phone can render. "
            + "90/120 are Experimental Frame "
            + "Generation (LSFG x2 on Vulkan): they interpolate extra "
            + "frames and need your own Lossless.dll imported below, "
            + "a supported GPU (Adreno 7xx or newer, Adreno 6xx on "
            + "Turnip, or Mali on malisx2 - stock Mali is NOT "
            + "supported), and a 90/120 Hz panel; on a 60 Hz panel "
            + "they cannot be displayed and will not help. Since "
            + "v0.17 Target FPS 30/45/60 and Frame skipping work "
            + "together: the cap is the presented ceiling and "
            + "skipping still drops presents to save GPU work, so "
            + "Presented can sit below the cap when skipping is "
            + "high. Only active 90/120 frame generation forces "
            + "Frame skipping Off. "
            + "The FPS counter shows the presented rate (the LSFG "
            + "line for 90/120).",
            13, 0xFFBBBBBB, false);
        targetNote.setPadding(0, dp(4), 0, dp(6));
        gfx.addView(targetNote);
        gfx.addView(tv(lsfgDllStatus()
            + " - required only for Target FPS 90/120. The file is "
            + "copied into app storage; no DLL is bundled.",
            13, lsfgDllFile().isFile() ? 0xFF7DFF8A : 0xFFCCCCCC, false));
        Button pickDllBtn = btn(lsfgDllFile().isFile()
            ? "Replace Lossless.dll" : "Import Lossless.dll",
            0xFF1C1C20, Color.WHITE);
        pickDllBtn.setOnClickListener(v -> pickLsfgDll());
        LinearLayout.LayoutParams dllLp =
            new LinearLayout.LayoutParams(-1, dp(50));
        dllLp.setMargins(0, dp(8), 0, dp(6));
        gfx.addView(pickDllBtn, dllLp);
        if (lsfgDllFile().isFile()) {
            Button delDllBtn = btn("Delete Lossless.dll",
                Color.TRANSPARENT, 0xFFFF6B6B);
            delDllBtn.setOnClickListener(v -> {
                lsfgDllFile().delete();
                showSettings();
            });
            LinearLayout.LayoutParams ddLp =
                new LinearLayout.LayoutParams(-1, dp(50));
            ddLp.setMargins(0, 0, 0, dp(6));
            gfx.addView(delDllBtn, ddLp);
        }
        spinnerRow(gfx, "Aspect ratio", "aspect_ratio",
            new String[]{PerfStats.ASPECT_STRETCH, PerfStats.ASPECT_16_9,
                PerfStats.ASPECT_4_3, PerfStats.ASPECT_AUTO},
            PerfStats.ASPECT_STRETCH);
        switchRow(gfx, "Startup video", "startup_video", true);
        switchRow(gfx, "Fast boot (skip BIOS startup)", "fast_boot", true);
        spinnerRow(gfx, "EE cycle scale", "ee_cycle_scale",
            new String[]{"50%", "75%", "100%"}, "50%");
        switchRow(gfx, "FPS counter", "fps_counter", true);
        switchRow(gfx, "Mute", "mute", false);
        TextView perfNote = tv("Every setting above is forwarded to the "
            + "ARMSX2 core when Play is pressed and applied to its real "
            + "config before the game boots. The defaults (Vulkan, "
            + "Native PS2 448p resolution, frame skipping 1, Stretch "
            + "aspect, EE cycle scale "
            + "50%) are applied on every Play together with the locked "
            + "core defaults. Frame skipping 1 presents 1 of every 2 "
            + "frames: it can raise the presented frame rate on weak "
            + "phones, but motion looks less smooth; Off presents every "
            + "frame. Higher resolutions (720p and up) are very heavy "
            + "for a Mali-G57-class GPU and will drop the frame rate; "
            + "144p is the fastest option if you need more fps. Fast "
            + "boot skips the BIOS startup animation and boots straight "
            + "into the game (a BIOS file is still used; see BIOS "
            + "below). EE cycle scale 50% underclocks the emulated EE "
            + "(EECycleRate -3), which can help weak phones but may "
            + "break game timing; 100% is neutral. Settings are never "
            + "changed automatically between sessions; Diagnostics "
            + "records the effective settings of this and the previous "
            + "Play session.",
            13, 0xFFBBBBBB, false);
        perfNote.setPadding(0, dp(12), 0, dp(6));
        gfx.addView(perfNote);
        TextView note = tv("Detected GPU: "
            + (gpu.detected() ? gpu.renderer : "not detected yet")
            + " (tier " + GpuTier.tierName(gpu.tier()) + "). Vulkan is "
            + "Auto picks OpenGL on stock Mali and Vulkan on "
            + "and OpenGL is there if Vulkan misbehaves on your driver. "
            + "The app is fully offline and asks for no permissions.",
            13, 0xFFBBBBBB, false);
        note.setPadding(0, dp(12), 0, dp(6));
        gfx.addView(note);
        gfx.addView(tv("Changes apply the next time the game starts.", 12, 0xFF888888, false));
        File iso = isoFile();
        Button del = btn("\uD83D\uDDD1  Delete the imported ISO" +
            (iso.exists() ? " (" + human(iso.length()) + ")" : ""), Color.TRANSPARENT, 0xFFFF6B6B);
        del.setEnabled(iso.exists());
        del.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Delete the imported ISO?")
            .setMessage("Your memory card/saves and settings will not be deleted.")
            .setPositiveButton("Delete", (d, w) -> {
                isoFile().delete();
                artworkFile(true, false).delete();
                artworkFile(false, false).delete();
                SharedPreferences.Editor ed = prefs.edit()
                    .remove("iso_sha256").remove("iso_hash").remove("iso_region")
                    .remove("iso_serial").remove("iso_name")
                    .remove("iso_serial_detected").remove("iso_serial_check")
                    .remove("iso_mtime")
                    .remove("iso_size").remove("prepare_step")
                    .putString("pipeline_state", ST_NO_ISO);
                if ("iso".equals(prefs.getString("bg_source", ""))) ed.remove("bg_source");
                if ("iso".equals(prefs.getString("logo_source", ""))) ed.remove("logo_source");
                ed.apply();
                refreshStatus(); applyArtwork(); showSettings();
            }).setNegativeButton("Cancel", null).show());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(54));
        dlp.setMargins(0, dp(14), 0, 0);
        gfx.addView(del, dlp);
        // BIOS slot (ARMSX2 core requirement): import/delete + status.
        TextView biosHead = tv("BIOS", 15, Color.WHITE, true);
        biosHead.setPadding(0, dp(18), 0, dp(4));
        gfx.addView(biosHead);
        TextView biosStatus = tv(BiosGuide.settingsStatusLine(
            biosPresent(), biosName(),
            biosPresent() ? human(biosFile().length()) : ""),
            14, biosPresent() ? 0xFF7DFF8A : 0xFFCCCCCC, true);
        gfx.addView(biosStatus);
        TextView biosGuide = tv(BiosGuide.GUIDE_TEXT, 13, 0xFFBBBBBB, false);
        biosGuide.setPadding(0, dp(8), 0, 0);
        gfx.addView(biosGuide);
        Button pickBiosBtn = btn(biosPresent() ? "Replace BIOS" : "Import BIOS",
            0xFF1C1C20, Color.WHITE);
        pickBiosBtn.setOnClickListener(v -> {
            biosImportFromPlay = false; pickBios();
        });
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, dp(50));
        pbLp.setMargins(0, dp(10), 0, 0); gfx.addView(pickBiosBtn, pbLp);
        if (biosPresent()) {
            Button delBios = btn("Delete the imported BIOS",
                Color.TRANSPARENT, 0xFFFF6B6B);
            delBios.setOnClickListener(v -> {
                File f = biosFile();
                if (f != null) f.delete();
                prefs.edit().remove("bios_name").remove("bios_path").apply();
                refreshStatus(); showSettings();
            });
            LinearLayout.LayoutParams db2Lp =
                new LinearLayout.LayoutParams(-1, dp(50));
            db2Lp.setMargins(0, dp(8), 0, 0); gfx.addView(delBios, db2Lp);
        }

        // Interactive multi-touch DualShock 2 touch-layout preview.
        ctl.addView(tv("DualShock 2 touch layout preview \u2014 press the buttons, "
            + "move the left pad (multi-touch):", 13, 0xFFBBBBBB, false));
        touchPreview = new TouchControlsView(this);
        touchPreview.setPreviewMode(true);
        touchPreview.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(300)));
        touchPreview.setBackground(bg(0xFF0A0A0C, 4, 0xFF2A2A2E));
        ctl.addView(touchPreview);
        spinnerRow(ctl, "Left pad mode", "left_stick_mode",
            new String[]{"Hybrid", "Analog", "D-Pad", "Face Buttons"}, "Hybrid",
            () -> prefs.edit().putBoolean("left_stick_mode_explicit", true).apply());
        TextView stickNote = tv("One left pad where the D-pad used "
            + "to be; there is no separate D-pad and no right stick. "
            + "Hybrid (default) sends the true analog axes and "
            + "D-pad directions past half travel at the same time: "
            + "the Tekken 5 fight reads the D-pad, Starblade reads "
            + "analog, so both work from one pad. Analog, D-Pad and "
            + "Face Buttons send only one side. Deadzone 0.05, "
            + "AxisScale 1.33, Pad1 DualShock2 - the ARMSX2 pad "
            + "defaults.",
            13, 0xFFBBBBBB, false);
        stickNote.setPadding(0, dp(4), 0, dp(6));
        ctl.addView(stickNote);
        sliderRow(ctl, "Controls opacity", "ctl_opacity", 60, 100,
            () -> { if (touchPreview != null) touchPreview.invalidate(); });
        sliderRow(ctl, "Controls size", "ctl_size", 100, 160,
            () -> { if (touchPreview != null) touchPreview.invalidate(); });
        Button editLayout = btn("Edit button layout", ACCENT, Color.WHITE);
        editLayout.setOnClickListener(v -> showLayoutEditor());
        LinearLayout.LayoutParams elLp =
            new LinearLayout.LayoutParams(-1, dp(54));
        elLp.setMargins(0, dp(12), 0, 0);
        ctl.addView(editLayout, elLp);
        Button resetLayout = btn("Reset button layout",
            Color.TRANSPARENT, 0xFFFF6B6B);
        resetLayout.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Reset button layout?")
            .setMessage("All buttons return to their default positions and sizes.")
            .setPositiveButton("Reset", (d, w) -> {
                prefs.edit().remove(ControlLayout.PREF_KEY).commit();
                if (touchPreview != null) touchPreview.reloadLayout();
            }).setNegativeButton("Cancel", null).show());
        LinearLayout.LayoutParams rlLp =
            new LinearLayout.LayoutParams(-1, dp(50));
        rlLp.setMargins(0, dp(8), 0, 0);
        ctl.addView(resetLayout, rlLp);
        TextView cnote = tv("Layout: left pad on the left (Hybrid "
            + "analog + D-pad), Triangle/Circle/Cross/Square on the "
            + "right, L2/L1 and R1/R2 triggers at the top, "
            + "Select/Start in the middle. No separate D-pad, no "
            + "right stick. Tekken mapping: Square = LP (left "
            + "punch), Triangle = RP (right punch), Cross = LK "
            + "(left kick), Circle = RK (right kick). Double-tap "
            + "the left pad knob and keep it held for L3. The pad "
            + "has a small deadzone and returns to the centre when "
            + "released.",
            13, 0xFFBBBBBB, false);
        cnote.setPadding(0, dp(12), 0, 0);
        ctl.addView(cnote);

        // Appearance: artwork from the user's ISO/copy, never bundled.
        TextView ahead = tv("APPEARANCE", 15, Color.WHITE, true);
        ahead.setPadding(0, dp(20), 0, dp(4));
        ctl.addView(ahead);
        ctl.addView(tv("Background: " + artworkSourceLabel(true)
            + " \u00B7 Logo: " + artworkSourceLabel(false)
            + ". Official artwork is only taken from your own ISO copy at import time "
            + "(if its format is readable) or from an image you choose; the APK does not "
            + "bundle Bandai Namco logos/covers.", 13, 0xFFBBBBBB, false));
        Button pickBg = btn("Choose background image", 0xFF1C1C20, Color.WHITE);
        pickBg.setOnClickListener(v -> pickArtwork(true));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(-1, dp(50));
        abLp.setMargins(0, dp(10), 0, 0); ctl.addView(pickBg, abLp);
        Button pickLogo = btn("Choose logo image", 0xFF1C1C20, Color.WHITE);
        pickLogo.setOnClickListener(v -> pickArtwork(false));
        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(-1, dp(50));
        alLp.setMargins(0, dp(8), 0, 0); ctl.addView(pickLogo, alLp);
        Button resetArt = btn("Reset artwork to generic", Color.TRANSPARENT, 0xFFFF6B6B);
        resetArt.setOnClickListener(v -> {
            artworkFile(true, true).delete(); artworkFile(true, false).delete();
            artworkFile(false, true).delete(); artworkFile(false, false).delete();
            prefs.edit().remove("bg_source").remove("logo_source").apply();
            applyArtwork(); showSettings();
        });
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(-1, dp(50));
        arLp.setMargins(0, dp(8), 0, 0); ctl.addView(resetArt, arLp);
        String unofficialSettings =
            BuildIntegrity.unofficialLabel(integrityKind());
        TextView about = tv("Created by Satirr Dev \u00B7 YouTube: Satirr Dev (@tirrdev). "
            + (unofficialSettings.isEmpty() ? ""
                : unofficialSettings + ". ")
            + "Original launcher code; official artwork comes from your ISO/copy, not bundled.",
            13, 0xFFBBBBBB, false);
        about.setPadding(0, dp(16), 0, dp(4));
        ctl.addView(about);
        Button ytBtn = btn("\u25B6  YouTube Satirr Dev", ACCENT, Color.WHITE);
        ytBtn.setOnClickListener(v -> openYouTube());
        LinearLayout.LayoutParams ytLp = new LinearLayout.LayoutParams(-1, dp(50));
        ytLp.setMargins(0, dp(8), 0, 0); ctl.addView(ytBtn, ytLp);

        // Diagnostics: read-only shell/core status + core report.
        View diagGap = new View(this);
        body.addView(diagGap, new LinearLayout.LayoutParams(-1, dp(18)));
        LinearLayout diag = panel(body, "DIAGNOSTICS");
        diagnosticsView = tv(diagnosticsText(), 13, 0xFFDDDDDD, false);
        diagnosticsView.setTypeface(Typeface.MONOSPACE);
        diag.addView(diagnosticsView);
        LinearLayout diagBtns = new LinearLayout(this);
        diagBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button refreshDiag = btn("Refresh diagnostics", 0xFF1C1C20, Color.WHITE);
        refreshDiag.setOnClickListener(v -> diagnosticsView.setText(diagnosticsText()));
        diagBtns.addView(refreshDiag, new LinearLayout.LayoutParams(dp(280), dp(50)));
        Button copyLog = btn("COPY LOG", 0xFF1C1C20, Color.WHITE);
        copyLog.setOnClickListener(v -> copyLogToClipboard());
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(dp(180), dp(50));
        clLp.setMargins(dp(12), 0, 0, 0);
        diagBtns.addView(copyLog, clLp);
        Button saveLog = btn("SAVE LOG", ACCENT, Color.WHITE);
        saveLog.setOnClickListener(v -> saveLogToDocument());
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(dp(180), dp(50));
        slLp.setMargins(dp(12), 0, 0, 0);
        diagBtns.addView(saveLog, slLp);
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(-2, -2);
        dbLp.setMargins(0, dp(12), 0, 0);
        diag.addView(diagBtns, dbLp);

        // About / license (English). The shell is original code; the
        // emulation core is ARMSX2, based on PCSX2. License texts for
        // the core must ship with the core build; this panel does not
        // claim a core is installed before it is proven packaged.
        View aboutGap = new View(this);
        body.addView(aboutGap, new LinearLayout.LayoutParams(-1, dp(18)));
        LinearLayout aboutPanel = panel(body, "ABOUT");
        aboutPanel.addView(tv("Tekken 5 Native v" + VERSION + " \u00B7 Created by "
            + "Satirr Dev \u00B7 YouTube: Satirr Dev (@tirrdev).\n\n"
            + "This app is our launcher (home screen, DualShock 2 touch "
            + "controls, Settings and Diagnostics) with the ARMSX2 "
            + "emulation core behind it. ARMSX2 is based on PCSX2, the "
            + "PlayStation 2 emulator. ARMSX2/PCSX2 are free software "
            + "distributed under the GNU General Public License (GPL) "
            + "version 3; the complete corresponding source is the public "
            + "repository github.com/satirrdev/tekken5-native, and license "
            + "texts ship inside the APK (assets/licenses). "
            + (coreInstalled()
                ? "The ARMSX2 core library (libemucore.so) is installed "
                    + "in this build and runs in its own process behind "
                    + "this launcher."
                : "The ARMSX2 core library is missing from this APK.")
            + "\n\nNo game data and no Sony BIOS are bundled. Import the "
            + "Tekken 5 ISO from your own copy. For the BIOS, import a "
            + "dump from your own console for the reliable option (it "
            + "always takes priority), or use the built-in OpenPS2BIOS "
            + "0.8, an experimental MIT-licensed replacement BIOS by "
            + "Tamariba Devs with no Sony firmware. "
            + BiosGuide.WHY_NO_SKIP + " "
            + "PlayStation, PS2 and Tekken are trademarks of their "
            + "respective owners; this is an unofficial fan project and "
            + "is not affiliated with Sony or Bandai Namco. The app "
            + "works fully offline and asks for no permissions."
            + "\n\nBuild: " + BuildIntegrity.label(integrityKind())
            + ". Created by Satirr Dev. Building this app from its "
            + "public GPL-3.0 source is welcome: keep the credits "
            + "and license intact and use your own package name, "
            + "and your build is a legitimate unofficial build "
            + "that plays directly. Only a build that keeps the "
            + "official package name (id.satirr.tekken5native) "
            + "while being signed by another key - the official "
            + "APK modified or re-signed - is delayed 30 seconds "
            + "on Play. That check is a deterrent against credit "
            + "theft, not a limit on your GPL rights; the app "
            + "cannot prove from inside an APK whether a fork "
            + "kept its source credits, so it only detects the "
            + "official-identity impersonation. Official "
            + "repository: github.com/satirrdev/tekken5-native.",
            13, 0xFFDDDDDD, false));
        // v0.22: preview the anti-piracy screen on this build.
        TextView simNote = tv("Preview the anti-piracy screen exactly "
            + "as a modified build sees it, full 30-second countdown "
            + "included. Simulation only: it does not change this "
            + "build and does not start the game.",
            13, 0xFFBBBBBB, false);
        simNote.setPadding(0, dp(16), 0, dp(4));
        aboutPanel.addView(simNote);
        Button simulateBtn = btn(BuildIntegrity.SIMULATE_LABEL,
            ACCENT, Color.WHITE);
        simulateBtn.setOnClickListener(v -> simulateAntiPiracy());
        LinearLayout.LayoutParams simLp =
            new LinearLayout.LayoutParams(-1, dp(50));
        simLp.setMargins(0, dp(8), 0, 0);
        aboutPanel.addView(simulateBtn, simLp);
    }

    /**
     * Multi-line English diagnostics shown in Settings (read-only).
     * Honest by construction: the launcher process does not load the
     * core, so it reports what it can actually see - core library
     * presence, ISO/BIOS state, the effective settings forwarded at
     * Play, the wall-clock session record, thermal status, and the
     * tail of the core's own log file (logs/emulog.txt in the core
     * data folder) verbatim. No frame counts or fps are invented
     * here; the in-game FPS counter is the core's native OSD.
     */
    String diagnosticsText() {
        ensureSerialDetected();
        StringBuilder s = new StringBuilder();
        s.append("TEKKEN 5 NATIVE v").append(VERSION)
         .append(" - LAUNCHER + ARMSX2 CORE\n");
        s.append("Core status: ").append(Armsx2Core.statusText(this)).append('\n');
        s.append("Entry point: our launcher (id.satirr.tekken5native.MainActivity); ")
         .append("core runs in the :core process, shell mode\n");
        s.append("Created by Satirr Dev\n");
        if (integrityAtLaunch == null)
            integrityAtLaunch = IntegrityCheck.check(this);
        s.append(integrityAtLaunch.diagnosticsLine()).append('\n');
        GpuProbe.Result gpu = GpuProbe.probe();
        s.append("GPU (launcher probe): ")
            .append(gpu.detected() ? gpu.renderer : "not detected yet")
            .append(" (family ").append(GpuTier.family(gpu.renderer, gpu.vendor))
            .append(", tier ").append(GpuTier.tierName(gpu.tier()))
            .append(gpu.version.isEmpty() ? "" : ", " + gpu.version)
            .append(")\n");
        s.append("BIOS: ").append(BiosGuide.diagnosticsLine(
            biosPresent(), biosName(),
            biosPresent() ? human(biosFile().length()) : ""))
            .append('\n');
        if (isoPresent()) {
            s.append("ISO: ").append(prefs.getString("iso_name", "tekken5.iso"))
                .append(" \u00B7 ").append(human(isoFile().length()))
                .append(" \u00B7 region ").append(isoRegion())
                .append(" (").append(isoSerial()).append(", boot ELF ")
                .append(IsoDisc.bootFileOf(isoRegion())).append(") ")
                .append(serialSourceText())
                .append("\nISO cache key: ").append(isoCacheKey()).append('\n');
        } else {
            s.append("ISO: not imported yet\n");
        }
        s.append("\nINPUT\n");
        s.append("Overlay: DualShock 2 touch layout (")
         .append(prefs.getString(ControlLayout.PREF_KEY, "").isEmpty()
             ? "default positions" : "custom positions")
         .append("), port 1 forced to DualShock2, multitap off, "
             + "per-game Pad sections and InputProfileName stripped "
             + "every Play. ")
         .append("Left pad mode " + prefs.getString("left_stick_mode", "Hybrid")
             + " (no separate D-pad, no right stick; deadzone 0.05, "
             + "AxisScale 1.33). Stick proof is in the @@SHELLPAD@@ "
             + "stick-grab / first-axis / hybrid (analog+digital "
             + "together) / apply-native-defaults (peakAxes) lines "
             + "below. ")
         .append("If buttons light up red but the game does not "
             + "react, check the @@SHELLPAD@@ lines below (extracted "
             + "from the whole emulog, not just its tail).\n");
        s.append("Graphics driver: ").append(graphicsDriverStatus())
         .append(" (id=").append(graphicsDriverId()).append(")\n");
        s.append("\nSETTINGS FORWARDED TO THE CORE AT PLAY\n");
        s.append(settingsSnapshot()).append('\n');
        appendSessionSection(s);
        s.append("\nPAD / INI / PREF LINES (whole emulog, extracted)\n");
        s.append(coreLogExtract());
        s.append("\nINI FILES ON DISK (Pad sections)\n");
        s.append(iniPadSections());
        s.append("\nLAST CRASH / SESSION LOG (crash guard)\n");
        s.append(crashLogTail());
        s.append("\nCORE LOG (logs/emulog.txt, tail, verbatim)\n");
        s.append(coreLogTail());
        return s.toString();
    }

    /**
     * Play-session record: persistent session counter, effective
     * settings of this vs the previous session, thermal status
     * (PowerManager, no permission), and wall-clock duration. Guest
     * frame counts are inside the core process and are not reported
     * to the launcher, so no fps average is claimed here.
     */
    void appendSessionSection(StringBuilder s) {
        s.append("\nPLAY SESSION\n");
        int session = prefs.getInt("perf_session_number", 0);
        if (session <= 0) {
            s.append("No Play session recorded yet (counter starts at "
                + "the next Play)\n");
            return;
        }
        s.append("Session #").append(session)
         .append(" (persistent counter, survives app restart)\n");
        String snapshot = prefs.getString("perf_session_settings", "");
        s.append("Session settings (effective at Play): ")
         .append(snapshot.isEmpty() ? "not recorded" : snapshot)
         .append('\n');
        String prevSnapshot = prefs.getString("perf_prev_settings", "");
        if (!prevSnapshot.isEmpty()) {
            s.append("Previous session settings: ").append(prevSnapshot)
             .append('\n');
            String changes = PerfStats.settingsChanges(prevSnapshot, snapshot);
            s.append("Settings changed since previous session: ")
             .append(changes.isEmpty()
                 ? "none (snapshots identical or not recorded)"
                 : changes)
             .append('\n');
        }
        long startElapsed = prefs.getLong("perf_session_start_elapsed_ms", 0);
        long endElapsed = prefs.getLong("perf_session_end_elapsed_ms", 0);
        if (startElapsed > 0) {
            boolean running = endElapsed == 0;
            long elapsedMs = (running
                ? SystemClock.elapsedRealtime() : endElapsed) - startElapsed;
            s.append("Session duration (wall-clock): ")
             .append(elapsedMs >= 0
                 ? PerfStats.formatDuration(elapsedMs) : "unknown")
             .append(running ? " since Play was pressed (game still running)\n"
                 : " in the last Play session\n");
        }
        s.append("Thermal status: now ")
         .append(ThermalStatus.describe(this))
         .append(", at session start ")
         .append(thermalText(prefs.getInt("perf_session_thermal_start", -1)))
         .append(", at session end ")
         .append(thermalText(prefs.getInt("perf_session_thermal_end", -1)))
         .append(" (Android PowerManager, no permission)\n");
        String seeded = prefs.getString("gpu_defaults_seeded", "");
        if (!seeded.isEmpty())
            s.append("Tier defaults seeded (absent keys only, stored "
                + "values are never overwritten): ").append(seeded)
             .append('\n');
    }

    static String thermalText(int status) {
        return status < 0 ? "not available"
            : PerfStats.thermalLabel(status) + " (" + status + ")";
    }

    /**
     * Tail of the core's log (externalFilesDir/logs/emulog.txt),
     * verbatim, capped so COPY LOG stays a sane size. The core
     * truncates this file when a game boots, so it is the last
     * session's log.
     */
    /**
     * v0.14 crash guard: newest crash-*.txt (Java/Kotlin) plus the
     * session.log tail (stdout/stderr breadcrumbs, which survive a
     * native crash) from the core logs folder, so a force close is
     * never silent in COPY LOG again.
     */
    String crashLogTail() {
        try {
            File ext = getExternalFilesDir(null);
            if (ext == null) return "Core data folder unavailable.\n";
            File dir = new File(ext, "logs");
            StringBuilder out = new StringBuilder();
            File newest = null;
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.getName().startsWith("crash-")
                            && f.getName().endsWith(".txt")
                            && (newest == null
                                || f.lastModified() > newest.lastModified()))
                        newest = f;
                }
            }
            if (newest != null) {
                out.append("Newest crash file: ").append(newest.getName())
                   .append('\n').append(readTail(newest, 8 * 1024));
            } else {
                out.append("No Java crash file recorded.\n");
            }
            File session = new File(dir, "session.log");
            if (session.isFile() && session.length() > 0) {
                out.append("session.log tail:\n")
                   .append(readTail(session, 8 * 1024));
            }
            return out.toString();
        } catch (Exception e) {
            return "Could not read crash logs: " + e.getMessage() + "\n";
        }
    }

    String readTail(File log, int cap) throws Exception {
        long len = log.length();
        byte[] data;
        try (RandomAccessFile raf = new RandomAccessFile(log, "r")) {
            long from = Math.max(0, len - cap);
            raf.seek(from);
            data = new byte[(int) (len - from)];
            raf.readFully(data);
        }
        String text = new String(data, "UTF-8");
        if (len > cap) {
            int nl = text.indexOf('\n');
            text = "[... earlier lines omitted ...]\n"
                + (nl >= 0 ? text.substring(nl + 1) : text);
        }
        return text.endsWith("\n") ? text : text + "\n";
    }

    String coreLogTail() {
        try {
            File ext = getExternalFilesDir(null);
            if (ext == null) return "Core data folder unavailable.\n";
            File log = new File(new File(ext, "logs"), "emulog.txt");
            if (!log.isFile() || log.length() == 0)
                return "No core log yet (the core writes logs/emulog.txt "
                    + "when a game boots).\n";
            long len = log.length();
            int cap = 24 * 1024;
            byte[] data;
            try (RandomAccessFile raf = new RandomAccessFile(log, "r")) {
                long from = Math.max(0, len - cap);
                raf.seek(from);
                data = new byte[(int) (len - from)];
                raf.readFully(data);
            }
            String text = new String(data, "UTF-8");
            if (len > cap) {
                int nl = text.indexOf('\n');
                text = "[... earlier log lines omitted ...]\n"
                    + (nl >= 0 ? text.substring(nl + 1) : text);
            }
            return text.endsWith("\n") ? text : text + "\n";
        } catch (Exception e) {
            return "Could not read the core log: " + e.getMessage() + "\n";
        }
    }

    /**
     * v0.13: pad/INI/pref evidence extracted from the WHOLE
     * emulog, not only its 24 KB tail - the boot-stage
     * @@SHELLPAD@@ / game-INI lines sit at the top of the log and
     * were exactly what the tail cut off. Bounded: reads at most
     * 8 MB, keeps at most 200 matching lines.
     */
    String coreLogExtract() {
        try {
            File ext = getExternalFilesDir(null);
            if (ext == null) return "Core data folder unavailable.\n";
            File log = new File(new File(ext, "logs"), "emulog.txt");
            if (!log.isFile() || log.length() == 0)
                return "No core log yet.\n";
            long len = Math.min(log.length(), 8L * 1024 * 1024);
            byte[] data = new byte[(int) len];
            try (RandomAccessFile raf = new RandomAccessFile(log, "r")) {
                raf.readFully(data);
            }
            String[] keys = {"@@SHELLPAD@@", "@@ANDROID_GAMEINI@@",
                "@@ANDROID_GS_SETTINGS@@", "InputProfileName",
                "Multitap", "Pad1", "gamesettings", "Loading game settings",
                "Loading input profile", "LSFG", "Lsfg", "filter=",
                "textureFiltering", "align", "halfPixel", "UserHacks",
                "@@ANDROID_PNACH@@", "cheats", "Cheats", "pnach",
                "@@ANDROID_FPSCAPP@@", "@@ANDROID_FRAMESKIP@@", "@@PRESENT@@",
                "@@ANDROID_SPEED@@"};
            StringBuilder out = new StringBuilder();
            int kept = 0;
            for (String line : new String(data, "UTF-8").split("\n")) {
                boolean hit = false;
                for (String k : keys)
                    if (line.contains(k)) { hit = true; break; }
                if (!hit) continue;
                if (kept >= 200) {
                    out.append("[... more matching lines omitted ...]\n");
                    break;
                }
                out.append(line.trim()).append('\n');
                kept++;
            }
            return kept == 0
                ? "No pad/INI lines in the emulog yet (play once first).\n"
                : out.toString();
        } catch (Exception e) {
            return "Could not extract from the core log: "
                + e.getMessage() + "\n";
        }
    }

    /**
     * v0.13: the Pad sections actually on disk (base
     * PCSX2-Android.ini + every gamesettings/*.ini), so a stale
     * per-game [Pad1] Type=None or InputProfileName is visible in
     * COPY LOG instead of being guessed at. Read-only, bounded.
     */
    String iniPadSections() {
        StringBuilder out = new StringBuilder();
        try {
            java.util.List<File> roots = new java.util.ArrayList<>();
            File ext = getExternalFilesDir(null);
            if (ext != null) roots.add(ext);
            roots.add(getFilesDir());
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (File root : roots) {
                java.util.List<File> files = new java.util.ArrayList<>();
                File base = new File(root, "PCSX2-Android.ini");
                if (base.isFile()) files.add(base);
                File gs = new File(root, "gamesettings");
                File[] inis = gs.listFiles();
                if (inis != null)
                    for (File f : inis)
                        if (f.isFile() && f.getName().endsWith(".ini"))
                            files.add(f);
                for (File f : files) {
                    if (!seen.add(f.getAbsolutePath())) continue;
                    out.append(f.getName()).append(":\n");
                    String section = "";
                    int lines = 0;
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(
                                new FileInputStream(f), "UTF-8"))) {
                        String line;
                        while ((line = br.readLine()) != null && lines < 80) {
                            String t = line.trim();
                            if (t.startsWith("[") && t.endsWith("]"))
                                section = t;
                            boolean padSection = section.equals("[Pad]")
                                || section.matches("\\[Pad[1-8]\\]");
                            if (padSection || t.startsWith("InputProfileName")) {
                                out.append("  ").append(t).append('\n');
                                lines++;
                            }
                        }
                    }
                    if (lines == 0)
                        out.append("  (no Pad sections)\n");
                }
            }
            return out.length() == 0
                ? "No INI files found in the core data folder yet.\n"
                : out.toString();
        } catch (Exception e) {
            return "Could not read INI files: " + e.getMessage() + "\n";
        }
    }

    // ---------- Button layout editor (v0.12) ----------
    /**
     * Fullscreen editor over the home screen: the same
     * TouchControlsView in edit mode at exact in-game geometry
     * (the Settings preview is smaller and not WYSIWYG). Drag a
     * group (D-pad, face diamond, triggers, Select/Start, sticks)
     * or switch to Single buttons; the Size slider scales the
     * selected unit. Every change is committed to prefs at once
     * and forwarded to the game overlay by intent extra at Play.
     */
    void showLayoutEditor() {
        if (layoutEditor != null) return;
        layoutEditor = new FrameLayout(this);
        layoutEditor.setBackgroundColor(0xFF0A0A0C);
        TouchControlsView editor = new TouchControlsView(this);
        editor.reloadLayout();
        editor.setEditMode(true, false);
        layoutEditor.addView(editor, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(6), dp(16), dp(6));
        bar.setBackgroundColor(0xE6141416);
        TextView title = tv("Edit button layout", 17, Color.WHITE, true);
        bar.addView(title);
        TextView selected = tv("  Drag a button group", 14, 0xFFBBBBBB, false);
        bar.addView(selected, new LinearLayout.LayoutParams(0, -2, 1f));
        Button mode = btn("Groups", 0xFF1C1C20, Color.WHITE);
        bar.addView(mode, new LinearLayout.LayoutParams(dp(150), dp(48)));
        TextView sizeLabel = tv(" Size", 14, Color.WHITE, false);
        bar.addView(sizeLabel);
        SeekBar size = new SeekBar(this);
        size.setMax(90); // 70..160%
        size.setProgress(30);
        size.setEnabled(false);
        bar.addView(size, new LinearLayout.LayoutParams(dp(220), dp(48)));
        TextView sizeVal = tv("100%", 14, Color.WHITE, false);
        bar.addView(sizeVal, new LinearLayout.LayoutParams(dp(70), -2));
        Button reset = btn("Reset", Color.TRANSPARENT, 0xFFFF6B6B);
        bar.addView(reset, new LinearLayout.LayoutParams(dp(130), dp(48)));
        Button done = btn("Done", ACCENT, Color.WHITE);
        bar.addView(done, new LinearLayout.LayoutParams(dp(140), dp(48)));
        FrameLayout.LayoutParams barLp =
            new FrameLayout.LayoutParams(-1, dp(60), Gravity.TOP);
        layoutEditor.addView(bar, barLp);

        final boolean[] single = {false};
        mode.setOnClickListener(v -> {
            single[0] = !single[0];
            mode.setText(single[0] ? "Single buttons" : "Groups");
            editor.setEditSingle(single[0]);
        });
        editor.setLayoutEditListener(new TouchControlsView.LayoutEditListener() {
            public void onLayoutEdited(String serialized) {
                if (serialized.isEmpty())
                    prefs.edit().remove(ControlLayout.PREF_KEY).commit();
                else
                    prefs.edit().putString(ControlLayout.PREF_KEY, serialized)
                        .commit();
            }
            public void onEditSelectionChanged(String unit, int scalePermille) {
                selected.setText("  Selected: " + unit);
                size.setEnabled(true);
                size.setProgress(scalePermille / 10 - 70);
                sizeVal.setText((scalePermille / 10) + "%");
            }
        });
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int prog, boolean user) {
                sizeVal.setText((prog + 70) + "%");
                if (user) editor.setSelectedScale((prog + 70) * 10);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        reset.setOnClickListener(v -> {
            editor.resetLayout();
            selected.setText("  Layout reset to default");
            size.setEnabled(false);
        });
        done.setOnClickListener(v -> closeLayoutEditor());
        root.addView(layoutEditor, new FrameLayout.LayoutParams(-1, -1));
        layoutEditor.bringToFront();
    }
    void closeLayoutEditor() {
        if (layoutEditor == null) return;
        root.removeView(layoutEditor);
        layoutEditor = null;
        if (touchPreview != null) touchPreview.reloadLayout();
    }
    @Override public void onBackPressed() {
        // v0.21: Back never skips the Nice Try countdown; the
        // screen simply stays until the deadline (no crash, no
        // exit into the game).
        if (niceTryView != null) return;
        if (layoutEditor != null) { closeLayoutEditor(); return; }
        super.onBackPressed();
    }

    // ---------- Diagnostics log export (COPY LOG / SAVE LOG) ----------

    /** Full exportable log: version/region/time header + diagnostics text. */
    String buildLogText() {
        ensureSerialDetected();
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
            .format(new Date());
        return "Tekken 5 Native diagnostics log\n"
            + "App version: " + VERSION + "\n"
            + "Region: " + (isoPresent()
                ? isoRegion() + " (" + isoSerial() + ")"
                : "no ISO imported") + "\n"
            + "Time: " + when + "\n"
            + "----------------------------------------\n"
            + diagnosticsText();
    }

    void copyLogToClipboard() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "Tekken 5 Native log", buildLogText()));
            Toast.makeText(this, "Log copied to clipboard", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not copy log: " + e.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }

    /** SAVE LOG via SAF (ACTION_CREATE_DOCUMENT, text/plain, no permission). */
    void saveLogToDocument() {
        pendingLogText = buildLogText();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            .format(new Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE,
            "tekken5-native-log-v" + VERSION + "-" + stamp + ".txt");
        try {
            startActivityForResult(i, REQ_LOG);
        } catch (Exception e) {
            pendingLogText = null;
            Toast.makeText(this, "No app available to save the log file",
                Toast.LENGTH_LONG).show();
        }
    }

    void writeLogTo(Uri uri) {
        String text = pendingLogText != null ? pendingLogText : buildLogText();
        try (OutputStream out = new BufferedOutputStream(
                getContentResolver().openOutputStream(uri))) {
            out.write(text.getBytes("UTF-8"));
            Toast.makeText(this, "Log saved", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not save log: " + e.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Saves / memory card ----------
    /** The core's memory-card folder (externalFilesDir/memcards). */
    File coreMemcardsDir() {
        File ext = getExternalFilesDir(null);
        return new File(ext != null ? ext : getFilesDir(), "memcards");
    }

    void showSaves() {
        LinearLayout body = openOverlay("Saves");
        LinearLayout p = panel(body, "MEMORY CARDS");
        File dir = coreMemcardsDir();
        File[] files = dir.listFiles();
        java.util.List<File> cards = new java.util.ArrayList<>();
        if (files != null)
            for (File f : files) if (f.isFile()) cards.add(f);
        if (cards.isEmpty()) {
            p.addView(tv("No memory card yet. The core creates and formats "
                + "its memory card automatically the first time the game "
                + "runs; it will appear here after that.", 15, 0xFFCCCCCC, false));
        } else {
            cards.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (File f : cards) {
                String when = new SimpleDateFormat("d MMM yyyy HH:mm", Locale.US)
                    .format(new Date(f.lastModified()));
                TextView t = tv(f.getName() + "   \u00B7   " + human(f.length())
                    + "   \u00B7   modified " + when, 15, Color.WHITE, false);
                t.setPadding(0, dp(8), 0, dp(8));
                p.addView(t);
            }
        }
        TextView note = tv("Memory cards are managed by the ARMSX2 core in "
            + "its memcards folder and are never deleted when the ISO is "
            + "deleted.", 13, 0xFFBBBBBB, false);
        note.setPadding(0, dp(12), 0, 0);
        p.addView(note);
    }

    // ---------- Cheats (real PNACH, wired to the core) ----------
    /** Core "cheats" folder (EmuFolders::Cheats = data root/cheats;
     *  the launcher and :core processes share externalFilesDir). */
    File cheatsDir() {
        File ext = getExternalFilesDir(null);
        File dir = new File(ext != null ? ext : getFilesDir(), "cheats");
        dir.mkdirs();
        return dir;
    }
    List<File> cheatFiles() {
        List<File> out = new ArrayList<>();
        File[] fs = cheatsDir().listFiles();
        if (fs != null)
            for (File f : fs)
                if (f.isFile() && f.getName().toLowerCase()
                        .endsWith(".pnach"))
                    out.add(f);
        out.sort(Comparator.comparing(File::getName));
        return out;
    }
    String readTextFile(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
    /** Every cheat section name across imported files. */
    List<String> allCheatNames() {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (File f : cheatFiles())
            for (Cheats.Section sec : Cheats.parse(readTextFile(f)))
                if (!sec.name.equals("Unlabelled")) names.add(sec.name);
        return new ArrayList<>(names);
    }
    Set<String> prefNameSet(String key) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String n : prefs.getString(key, "").split("\n"))
            if (!n.trim().isEmpty()) out.add(n.trim());
        return out;
    }
    void saveNameSet(String key, Set<String> names) {
        prefs.edit().putString(key, String.join("\n", names)).apply();
    }
    /** ON cheats that still exist in an imported file. */
    List<String> cheatEnabledNames() {
        Set<String> on = prefNameSet("cheat_enabled_names");
        List<String> out = new ArrayList<>();
        for (String n : allCheatNames())
            if (on.contains(n)) out.add(n);
        return out;
    }
    /** Bundled core patch names cached by ShellMode after Play
     *  (the patches database compiled into the core, per serial). */
    List<String> bundledPatchNames() {
        File ext = getExternalFilesDir(null);
        if (ext == null) return new ArrayList<>();
        File cache = new File(ext, "tekken5-bundled-patches.txt");
        if (!cache.isFile()) return new ArrayList<>();
        List<String> out = new ArrayList<>();
        for (String line : readTextFile(cache).split("\n"))
            if (!line.trim().isEmpty()) out.add(line.trim());
        return out;
    }
    List<String> bundledEnabledNames() {
        Set<String> on = prefNameSet("bundled_patch_enabled_names");
        List<String> out = new ArrayList<>();
        for (String n : bundledPatchNames())
            if (on.contains(n)) out.add(n);
        return out;
    }
    void pickCheatFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_CHEAT);
    }
    void importCheatFile(Uri uri) {
        new Thread(() -> {
            try {
                String text;
                try (InputStream in = getContentResolver()
                        .openInputStream(uri)) {
                    if (in == null)
                        throw new IOException("Could not open the file");
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    text = bos.toString("UTF-8");
                }
                List<Cheats.Section> secs = Cheats.parse(text);
                int patchLines = 0;
                for (Cheats.Section sec : secs) patchLines += sec.patchLines;
                if (patchLines == 0)
                    throw new IOException("No patch= lines found. A "
                        + ".pnach cheat file needs [Cheat Name] sections "
                        + "with patch=1,EE,... lines.");
                File dest = new File(cheatsDir(),
                    Cheats.cheatFileName(displayName(uri)));
                try (OutputStream out = new FileOutputStream(dest)) {
                    out.write(text.getBytes("UTF-8"));
                }
                // Imported cheats start ON (master switch still
                // gates them); the user can flip each one below.
                Set<String> on = prefNameSet("cheat_enabled_names");
                for (Cheats.Section sec : secs)
                    if (!sec.name.equals("Unlabelled")) on.add(sec.name);
                saveNameSet("cheat_enabled_names", on);
                prefs.edit().putBoolean("cheats_enabled", true).apply();
                ui.post(() -> {
                    showCheats();
                    alert("Cheat file imported",
                        dest.getName() + " (" + secs.size()
                        + " cheat(s)). Cheats are ON and apply on the "
                        + "next Play. Flip any cheat off below.");
                });
            } catch (Exception e) {
                ui.post(() -> alert("Cheat import failed",
                    String.valueOf(e.getMessage())));
            }
        }).start();
    }
    /** Flip one cheat: persist the ON set AND comment/uncomment
     *  its patch= lines in every imported file (the core needs
     *  both the Enable list and live lines). */
    void setCheatEnabled(String name, boolean on) {
        Set<String> set = prefNameSet("cheat_enabled_names");
        if (on) set.add(name); else set.remove(name);
        saveNameSet("cheat_enabled_names", set);
        for (File f : cheatFiles()) {
            String text = readTextFile(f);
            String updated = Cheats.setSectionEnabled(text, name, on);
            if (!updated.equals(text)) {
                try (OutputStream out = new FileOutputStream(f)) {
                    out.write(updated.getBytes("UTF-8"));
                } catch (Exception ignored) {}
            }
        }
    }
    void cheatToggleRow(LinearLayout p, String name, String detail,
                        boolean on, java.util.function.Consumer<Boolean> flip) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(name, 15, Color.WHITE, false));
        texts.addView(tv(detail + "  -  " + (on ? "ON" : "OFF"),
            12, on ? 0xFF7DFF8A : 0xFF999999, false));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, c) -> {
            flip.accept(c);
            showCheats();
        });
        row.addView(sw);
        p.addView(row);
    }
    void showCheats() {
        LinearLayout body = openOverlay("Cheats");
        LinearLayout p = panel(body, "CHEATS");
        boolean master = prefs.getBoolean("cheats_enabled", false);
        switchRow(p, "Enable cheats (applies on Play)",
            "cheats_enabled", false);
        TextView status = tv(master
            ? "Cheats are ON: enabled cheats below are written to the "
                + "core [Cheats] Enable list and applied at boot."
            : "Cheats are OFF: nothing below applies until this is on.",
            13, master ? 0xFF7DFF8A : 0xFFBBBBBB, false);
        status.setPadding(0, dp(4), 0, dp(8));
        p.addView(status);

        List<File> files = cheatFiles();
        Set<String> on = prefNameSet("cheat_enabled_names");
        if (files.isEmpty()) {
            p.addView(tv("No cheat files yet. Import a .pnach file "
                + "for Tekken 5 (USA, " + Cheats.SERIAL + "). Format:\n\n"
                + "[Infinite Health]\n"
                + "patch=1,EE,00100000,extended,00000001\n\n"
                + "One [Name] section per cheat, patch= lines under "
                + "it. No cheat codes are bundled with the app; use "
                + "your own files.",
                13, 0xFFBBBBBB, false));
        }
        for (File f : files) {
            TextView head = tv(f.getName(), 14, 0xFFFF4B4B, true);
            head.setPadding(0, dp(12), 0, 0);
            p.addView(head);
            for (Cheats.Section sec : Cheats.parse(readTextFile(f))) {
                boolean secOn = sec.name.equals("Unlabelled")
                    ? sec.linesActive() : on.contains(sec.name);
                cheatToggleRow(p, sec.name,
                    sec.patchLines + " code line(s) in " + f.getName(),
                    secOn, c -> setCheatEnabled(sec.name, c));
            }
            Button del = btn("Delete " + f.getName(),
                Color.TRANSPARENT, 0xFFFF6B6B);
            del.setOnClickListener(v -> {
                f.delete();
                showCheats();
            });
            p.addView(del, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        Button importBtn = btn("Import .pnach cheat file",
            ACCENT, Color.WHITE);
        importBtn.setOnClickListener(v -> pickCheatFile());
        LinearLayout.LayoutParams ilp =
            new LinearLayout.LayoutParams(-1, dp(54));
        ilp.setMargins(0, dp(14), 0, dp(6));
        p.addView(importBtn, ilp);

        List<String> bundled = bundledPatchNames();
        LinearLayout bp = panel(body, "BUNDLED CORE PATCHES");
        if (bundled.isEmpty()) {
            bp.addView(tv("The core's bundled patches database for "
                + Cheats.SERIAL + " is listed here after your first "
                + "Play (the core reports what it ships for this "
                + "serial). Nothing is enabled from it by default.",
                13, 0xFFBBBBBB, false));
        } else {
            Set<String> bon = prefNameSet("bundled_patch_enabled_names");
            for (String name : bundled) {
                cheatToggleRow(bp, name,
                    "Bundled in the core for " + Cheats.SERIAL,
                    bon.contains(name), c -> {
                        Set<String> set =
                            prefNameSet("bundled_patch_enabled_names");
                        if (c) set.add(name); else set.remove(name);
                        saveNameSet("bundled_patch_enabled_names", set);
                    });
            }
        }
    }

    // ---------- Launcher artwork (from the user's copy, not bundled) ----------
    File artworkDir() { File f = new File(getFilesDir(), "artwork"); f.mkdirs(); return f; }
    File artworkFile(boolean bg, boolean manual) {
        return new File(artworkDir(), (bg ? "bg" : "logo") + (manual ? "_manual" : "_iso") + ".img");
    }
    String artworkSourceLabel(boolean bg) {
        String src = prefs.getString(bg ? "bg_source" : "logo_source", "generic");
        if ("manual".equals(src) && artworkFile(bg, true).exists()) return "your chosen image";
        if ("iso".equals(src) && artworkFile(bg, false).exists()) return "from your ISO";
        return "generic";
    }
    void applyArtwork() {
        if (coverView == null) return;
        Bitmap bgBmp = loadArtwork(true);
        if (bgBmp != null) coverView.setImageBitmap(bgBmp);
        else coverView.setImageResource(R.drawable.tekken5_cover);
        if (glassBackdrop != null) {
            if (bgBmp != null) glassBackdrop.setImageBitmap(bgBmp);
            else glassBackdrop.setImageResource(R.drawable.tekken5_cover);
        }
        Bitmap logoBmp = loadArtwork(false);
        if (logoBmp != null) {
            logoImage.setImageBitmap(logoBmp);
            logoImage.setVisibility(View.VISIBLE);
            logoText.setVisibility(View.GONE);
        } else {
            logoImage.setVisibility(View.GONE);
            logoText.setVisibility(View.VISIBLE);
        }
    }
    Bitmap loadArtwork(boolean bg) {
        String src = prefs.getString(bg ? "bg_source" : "logo_source", "generic");
        File f = "manual".equals(src) ? artworkFile(bg, true)
               : "iso".equals(src) ? artworkFile(bg, false) : null;
        if (f == null || !f.exists()) return null;
        try { return BitmapFactory.decodeFile(f.getAbsolutePath()); }
        catch (Exception e) { return null; }
    }

    /**
     * Try to take artwork from the user's newly imported ISO: PNG/JPEG files in
     * the ISO9660 root whose names suggest a background/cover or logo/icon.
     * PS2 discs usually carry no cover PNG, so an empty result is expected and
     * the generic artwork stays in use. The user's manual choice is not
     * overwritten.
     */
    String extractIsoArtwork(File iso) {
        try {
            Map<String, long[]> root = IsoDisc.listRoot(iso);
            if (root == null) return "\nArtwork in the ISO could not be read; generic artwork stays in use.";
            byte[] bgData = null, logoData = null;
            for (Map.Entry<String, long[]> e : root.entrySet()) {
                String name = e.getKey();
                long size = e.getValue()[1];
                if (size <= 0 || size > 16L * 1024 * 1024) continue;
                if (!name.endsWith(".PNG") && !name.endsWith(".JPG") && !name.endsWith(".JPEG"))
                    continue;
                boolean isBg = name.contains("PIC") || name.contains("COVER")
                    || name.contains("BACKGROUND") || name.contains("BG");
                boolean isLogo = name.contains("ICON") || name.contains("LOGO");
                if (!isBg && !isLogo) continue;
                byte[] data = IsoDisc.readAt(iso, e.getValue()[0] * 2048L, (int) size);
                if (data == null || !isImage(data)) continue;
                if (isBg && bgData == null) bgData = data;
                if (isLogo && logoData == null) logoData = data;
            }
            SharedPreferences.Editor ed = prefs.edit();
            boolean gotBg = false, gotLogo = false;
            if (bgData != null) {
                writeBytes(artworkFile(true, false), bgData); gotBg = true;
                if (!"manual".equals(prefs.getString("bg_source", "generic")))
                    ed.putString("bg_source", "iso");
            }
            if (logoData != null) {
                writeBytes(artworkFile(false, false), logoData); gotLogo = true;
                if (!"manual".equals(prefs.getString("logo_source", "generic")))
                    ed.putString("logo_source", "iso");
            }
            ed.apply();
            if (gotBg || gotLogo)
                return "\nArtwork from your ISO is now used as the launcher "
                    + (gotBg && gotLogo ? "background + logo" : gotBg ? "background" : "logo")
                    + " (you can change/reset it in Settings).";
            return "\nThis ISO contains no readable PNG/JPEG artwork in the disc root; "
                + "generic artwork stays in use (you can set an image manually in Settings).";
        } catch (Exception e) {
            return "\nArtwork could not be extracted from the ISO (" + e.getMessage() + "); generic artwork stays in use.";
        }
    }
    static boolean isImage(byte[] d) {
        boolean png = d.length > 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G';
        boolean jpg = d.length > 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8;
        return png || jpg;
    }
    static void writeBytes(File f, byte[] data) throws IOException {
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(f))) { out.write(data); }
    }
    void pickArtwork(boolean bg) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, bg ? REQ_BG : REQ_LOGO);
    }
    void importArtwork(Uri uri, boolean bg) {
        new Thread(() -> {
            try {
                File dest = artworkFile(bg, true);
                long total = 0;
                try (InputStream in = new BufferedInputStream(getContentResolver().openInputStream(uri));
                     OutputStream out = new BufferedOutputStream(new FileOutputStream(dest))) {
                    byte[] buf = new byte[1 << 16]; int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > 20L * 1024 * 1024) throw new IOException("Image is larger than 20 MB.");
                        out.write(buf, 0, n);
                    }
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(dest.getAbsolutePath(), o);
                if (o.outWidth <= 0 || o.outHeight <= 0) {
                    dest.delete();
                    ui.post(() -> alert("Image rejected", "That file is not a readable image."));
                    return;
                }
                prefs.edit().putString(bg ? "bg_source" : "logo_source", "manual").apply();
                ui.post(() -> { applyArtwork(); showSettings(); });
            } catch (Exception e) {
                ui.post(() -> alert("Could not set image", String.valueOf(e.getMessage())));
            }
        }).start();
    }

    /** Simple progress dialog (ProgressDialog is deprecated), PES6 pattern. */
    static class ProgressDialogShim {
        final AlertDialog dialog; final ProgressBar bar; final TextView label;
        ProgressDialogShim(Activity a, String title) {
            LinearLayout l = new LinearLayout(a);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setPadding(48, 32, 48, 32);
            label = new TextView(a); label.setText("0%");
            bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            l.addView(label); l.addView(bar);
            dialog = new AlertDialog.Builder(a).setTitle(title).setView(l)
                    .setCancelable(false).create();
            dialog.show();
        }
        void update(int pct, String text) {
            if (pct >= 0) { bar.setIndeterminate(false); bar.setProgress(pct); }
            else bar.setIndeterminate(true);
            label.setText((pct >= 0 ? pct + "%  " : "") + text);
        }
        void dismiss() { dialog.dismiss(); }
    }
}
