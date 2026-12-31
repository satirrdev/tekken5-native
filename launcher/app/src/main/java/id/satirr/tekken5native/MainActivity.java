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

/**
 * Tekken 5 Native shell v0.8 (original shell code; layout/visual
 * language follows the PES 6 Native launcher at the user's request;
 * no Bandai Namco assets/logos/covers are bundled).
 *
 * User decision 31 Dec 2026: the previous in-house engine is thrown
 * away and is not packaged in v0.8. This is a shell only, ready for
 * the ARMSX2 core (see Armsx2Core + ARMSX2-CORE-CONTRACT.md): home,
 * DualShock 2 touch overlay, Settings/Diagnostics, ISO import slot
 * and BIOS import slot. The APK contains no game or BIOS data: the
 * USA ISO (SLUS-21059, PAL SCES-53202 secondary) and the PS2 BIOS
 * file are imported by the user from their own copies. There is no
 * verification gate (no hash/serial/size check) in the import or
 * Play path; the serial is read only to detect the region, defaulting
 * to USA when it cannot be read. Until the ARMSX2 core build is
 * proven and packaged, Play shows that honestly. All user-visible
 * text in this app is in English; the app is fully offline with no
 * permissions.
 */
public class MainActivity extends Activity {
    static final int REQ_ISO = 41, REQ_BG = 42, REQ_LOGO = 43, REQ_LOG = 45, REQ_BIOS = 46;
    static final String VERSION = "0.8";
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
    ImageView coverView, logoImage;
    LinearLayout logoText;
    Button playBtn;
    FrameLayout root;
    LinearLayout overlay;
    TouchControlsView touchPreview;
    TextView diagnosticsView;
    String pendingLogText; // captured at SAVE LOG tap, written in onActivityResult
    final Handler ui = new Handler(Looper.getMainLooper());

    File gameDir() { File f = new File(getFilesDir(), "game"); f.mkdirs(); return f; }
    File isoFile() { return new File(gameDir(), "tekken5.iso"); }
    File savesDir() { File f = new File(getFilesDir(), "saves"); f.mkdirs(); return f; }
    File memcardFile() { return new File(savesDir(), "memcard.ps2"); }
    File cacheDirNative() { File f = new File(getFilesDir(), "core-cache"); f.mkdirs(); return f; }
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

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        buildHome();
    }

    void buildHome() {
        root = new FrameLayout(this);
        coverView = new ImageView(this);
        coverView.setImageResource(R.drawable.cover);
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
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        logoLp.setMargins(dp(28), dp(22), 0, 0);
        root.addView(logo, logoLp);

        // Top-right gear (Settings; no globe/download: the app is offline)
        LinearLayout topRight = new LinearLayout(this);
        topRight.setOrientation(LinearLayout.HORIZONTAL);
        Button gear = btn("\u2699", 0xCC111111, Color.WHITE);
        gear.setOnClickListener(v -> showSettings());
        topRight.addView(gear);
        FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        trLp.setMargins(0, dp(18), dp(24), 0);
        root.addView(topRight, trLp);

        // Bottom-left block: title, status, buttons (PES6 pattern)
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
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        bLp.setMargins(dp(36), 0, 0, dp(30));
        root.addView(bottom, bLp);

        // Credit + YouTube at the bottom-right corner (like PES6)
        LinearLayout credit = new LinearLayout(this);
        credit.setOrientation(LinearLayout.HORIZONTAL);
        credit.setGravity(Gravity.CENTER_VERTICAL);
        Button yt = btn("\u25B6 YouTube", 0xCC111111, Color.WHITE);
        yt.setOnClickListener(v -> openYouTube());
        credit.addView(yt, new LinearLayout.LayoutParams(-2, dp(44)));
        credit.addView(tv("  Created by Satirr Dev", 13, 0xFFDDDDDD, true));
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        cLp.setMargins(0, 0, dp(28), dp(100));
        root.addView(credit, cLp);

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        // Fully opaque (was 0xF2 alpha in v0.3: the home logo showed through
        // behind the Settings/Saves/Cheats header and overlapped its title).
        overlay.setBackgroundColor(0xFF0A0A0C);
        overlay.setElevation(dp(8));
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        applyArtwork();
        refreshStatus();
    }

    void addMenuBtn(LinearLayout row, String label, int width, View.OnClickListener l) {
        Button b = btn(label, 0x66000000, Color.WHITE);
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

    /** Is the ARMSX2 core installed in this APK? (libarmsx2core.so) */
    boolean coreInstalled() { return Armsx2Core.LOADED; }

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
                    + ") \u00B7 ARMSX2 core not installed in this shell build (v" + VERSION + ")");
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
                ? 0xFF7DFF8A : 0xFFFFC46B);
        }
    }

    /** BIOS guide dialog (home BIOS line tap): why a BIOS is needed,
     *  why it cannot be skipped, where the AetherSX2 file usually is,
     *  and a direct Import BIOS button. Never a dead end. */
    void showBiosGuide() {
        new AlertDialog.Builder(this)
            .setTitle(biosPresent()
                ? BiosGuide.STATUS_READY + " - " + biosName()
                : BiosGuide.STATUS_MISSING)
            .setMessage(BiosGuide.GUIDE_TEXT)
            .setPositiveButton(biosPresent() ? "Replace BIOS" : "Import BIOS",
                (d, w) -> { biosImportFromPlay = false; pickBios(); })
            .setNegativeButton("Close", null)
            .show();
    }

    static final int REQ_RUNTIME = 44;

    /** Play goes straight to RuntimeActivity (core surface + control
     *  overlay) with no verification step; only the no-ISO and
     *  core-not-installed states are shown there. */
    void onPlay() {
        // Normally a no-op here (the home status already ran the lazy
        // serial migration); it never gates or fails Play either way.
        ensureSerialDetected();
        startActivityForResult(new Intent(this, RuntimeActivity.class), REQ_RUNTIME);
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
            refreshStatus();
            if (res == RuntimeActivity.RESULT_IMPORT_ISO) pickIso();
            else if (res == RuntimeActivity.RESULT_IMPORT_BIOS) {
                // Play without BIOS -> guide panel -> here: open the
                // picker straight away (one tap from the guide).
                biosImportFromPlay = true;
                pickBios();
            }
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
        p.setBackground(bg(0xFF141416, 4, 0xFF2A2A2E));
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
            new String[]{"Auto", "Vulkan", "OpenGL"}, "Auto", this::applyGraphicsSettings);
        spinnerRow(gfx, "Internal resolution", "internal_res",
            new String[]{"Auto", "0.5x", "1x"},
            GpuTier.defaultInternalResolution(gpu.tier()),
            this::applyGraphicsSettings);
        spinnerRow(gfx, "Video mode", "video_mode",
            new String[]{"NTSC 60Hz", "480p", "PAL 50Hz"}, "NTSC 60Hz");
        switchRow(gfx, "V-Sync", "vsync", true);
        switchRow(gfx, "FPS counter", "fps_counter", true);
        spinnerRow(gfx, "Frame skip", "frame_skip",
            new String[]{"Off", "Auto", "1", "2"},
            GpuTier.defaultFrameSkip(gpu.tier()), this::applyPerformanceSettings);
        spinnerRow(gfx, "Performance mode", "performance_mode",
            new String[]{"Balanced", "Fast"}, "Balanced", this::applyPerformanceSettings);
        spinnerRow(gfx, "EE cycle scale", "ee_cycle_scale",
            new String[]{"100%", "75%", "50%"}, "100%",
            this::applyEeCycleScaleSettings);
        switchRow(gfx, "Mute", "mute", false);
        TextView perfNote = tv("Renderer, frame skip, performance mode and "
            + "EE cycle scale are forwarded to the ARMSX2 core when Play is "
            + "pressed (and live when the core supports it). Frame skip Auto "
            + "skips presenting when the renderer falls behind; 1/2 present "
            + "every 2nd/3rd guest frame. Performance mode Fast favours speed "
            + "over smoothness and may tear. EE cycle scale 100% is neutral; "
            + "75%/50% ask the core to run the EE slower, which can help weak "
            + "phones but may break game timing. Settings are never changed "
            + "automatically between sessions; Diagnostics records the "
            + "effective settings of this and the previous Play session.",
            13, 0xFFBBBBBB, false);
        perfNote.setPadding(0, dp(12), 0, dp(6));
        gfx.addView(perfNote);
        TextView note = tv("Detected GPU: "
            + (gpu.detected() ? gpu.renderer : "not detected yet")
            + " (tier " + GpuTier.tierName(gpu.tier()) + "). Renderer Auto lets "
            + "the ARMSX2 core choose (Vulkan where the driver is healthy, "
            + "OpenGL otherwise); choose Vulkan or OpenGL manually if one "
            + "misbehaves on your driver. Internal resolution Auto starts at "
            + (gpu.tier() == GpuTier.TIER_LOW ? "0.5x on this low-tier GPU" : "1x")
            + "; 0.5x cuts GPU cost on weak phones. NTSC 60Hz matches the USA "
            + "disc; 480p is experimental. The app is fully offline and asks "
            + "for no permissions.",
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
            14, biosPresent() ? 0xFF7DFF8A : 0xFFFFC46B, true);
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
            + "move both analog sticks (multi-touch):", 13, 0xFFBBBBBB, false));
        touchPreview = new TouchControlsView(this);
        touchPreview.setPreviewMode(true);
        touchPreview.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(300)));
        touchPreview.setBackground(bg(0xFF0A0A0C, 4, 0xFF2A2A2E));
        ctl.addView(touchPreview);
        sliderRow(ctl, "Controls opacity", "ctl_opacity", 60, 100,
            () -> { if (touchPreview != null) touchPreview.invalidate(); });
        sliderRow(ctl, "Controls size", "ctl_size", 100, 160,
            () -> { if (touchPreview != null) touchPreview.invalidate(); });
        TextView cnote = tv("Full DualShock 2 layout: D-pad and left analog stick on the "
            + "left, Triangle/Circle/Cross/Square and the right analog stick on the right, "
            + "L2/L1 and R1/R2 triggers at the top, Select/Start in the middle. "
            + "Tekken mapping: Square = LP (left punch), Triangle = RP (right punch), "
            + "Cross = LK (left kick), Circle = RK (right kick). "
            + "Double-tap an analog stick knob and keep it held for L3/R3. "
            + "Sticks have a small deadzone and return to the centre when released.",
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
        TextView about = tv("Created by Satirr Dev \u00B7 YouTube: Satirr Dev (@tirrdev). "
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
            + "This app is a launcher shell: home screen, DualShock 2 touch "
            + "controls, Settings and Diagnostics. Emulation is provided by "
            + "the ARMSX2 core, which is based on PCSX2, the PlayStation 2 "
            + "emulator. ARMSX2/PCSX2 are free software distributed under "
            + "the GNU General Public License (GPL) version 3; when the core "
            + "is packaged, its license texts and corresponding source offer "
            + "ship with it. "
            + (Armsx2Core.LOADED
                ? "The ARMSX2 core library is installed in this build."
                : "The ARMSX2 core is not installed in this shell build yet, "
                    + "so the game cannot start from this build alone.")
            + "\n\nNo game or BIOS data is bundled. Import the Tekken 5 ISO "
            + "and the PS2 BIOS file from your own copies. "
            + BiosGuide.WHY_NO_SKIP + " The same BIOS file used in "
            + "AetherSX2 on this phone works here (Settings > BIOS). "
            + "PlayStation, PS2 "
            + "and Tekken are trademarks of their respective owners; this is "
            + "an unofficial fan project and is not affiliated with Sony or "
            + "Bandai Namco. The app works fully offline and asks for no "
            + "permissions.",
            13, 0xFFDDDDDD, false));
    }

    /** Push the saved frame-skip / performance-mode settings to the
     *  runtime (live when it supports nativeSetPerformance; the same
     *  values also go in settingsJson at the next Play). */
    /** Push renderer / internal-resolution settings to the runtime
     *  (live via nativeSetGraphics; also in settingsJson at Play). */
    void applyGraphicsSettings() {
        Armsx2Core.setGraphics(
            PerfStats.rendererCode(prefs.getString("renderer", "Auto")),
            PerfStats.internalResolutionCode(
                prefs.getString("internal_res", "Auto")));
    }

    void applyPerformanceSettings() {
        Armsx2Core.setPerformance(
            PerfStats.frameSkipCode(prefs.getString("frame_skip", "Off")),
            PerfStats.performanceModeCode(prefs.getString("performance_mode", "Balanced")));
    }

    /** Forward the EE cycle-scale setting to the ARMSX2 core. */
    void applyEeCycleScaleSettings() {
        Armsx2Core.setEeCycleScale(PerfStats.eeCycleScalePercent(
            prefs.getString("ee_cycle_scale", "100%")));
    }

    /**
     * Multi-line English diagnostics shown in Settings (read-only, v0.6).
     * Labelled sections (BOOT, core, renderer, audio) copy their
     * values verbatim from the native diagnostics text (plus the optional
     * nativeBootDiagnostics() report when the runtime provides it). The
     * Java UI never invents numbers: a field the runtime does not report
     * yet says "not reported yet", and the full native report is always
     * shown as-is at the end, so nothing is hidden or lost.
     */
    String diagnosticsText() {
        ensureSerialDetected();
        String nativeText = Armsx2Core.diagnostics();
        String bootText = Armsx2Core.bootDiagnostics();
        String corpus = (bootText == null ? "" : bootText + "\n") + nativeText;
        StringBuilder s = new StringBuilder();
        s.append("SHELL / ARMSX2 CORE (v").append(VERSION).append(")\n");
        s.append("Core status: ").append(Armsx2Core.statusText()).append('\n');
        s.append("Frame count: ").append(Armsx2Core.frameCount()).append('\n');
        GpuProbe.Result gpu = GpuProbe.probe();
        s.append("GPU (launcher probe): ")
            .append(gpu.detected() ? gpu.renderer : "not detected yet")
            .append(" (family ").append(GpuTier.family(gpu.renderer, gpu.vendor))
            .append(", tier ").append(GpuTier.tierName(gpu.tier()))
            .append(gpu.version.isEmpty() ? "" : ", " + gpu.version)
            .append(")\n");
        s.append("Core library: ").append(Armsx2Core.LOADED
            ? "libarmsx2core.so loaded (ARMSX2 core installed)"
            : "libarmsx2core.so not installed in this shell build yet")
            .append('\n');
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
        appendBootSection(s, corpus);
        appendPerformanceSection(s, corpus);
        appendDiagSection(s, "CORE (EE/JIT)", corpus,
            "ee ", "jit", "recompiler", "cache");
        appendDiagSection(s, "RENDERER", corpus,
            "gpu:", "renderer", "vulkan", "opengl", "gs ");
        appendDiagSection(s, "AUDIO", corpus,
            "audio", "spu", "aaudio", "underrun");
        if (bootText != null && !bootText.trim().isEmpty()) {
            s.append("\nCORE BOOT DIAGNOSTICS (FULL REPORT)\n");
            s.append(bootText);
            if (!bootText.endsWith("\n")) s.append('\n');
        }
        s.append("\nCORE DIAGNOSTICS (FULL REPORT)\n");
        s.append(nativeText);
        if (!nativeText.endsWith("\n")) s.append('\n');
        return s.toString();
    }

    /**
     * BOOT section: one row per boot field. Each row shows the matching
     * native diagnostics line verbatim, or "not reported yet" when the
     * runtime has not reported that field. Frame count is the one value
     * the launcher already knows for real (nativeFrameCount()).
     */
    void appendBootSection(StringBuilder s, String corpus) {
        s.append("\nBOOT\n");
        appendBootRow(s, "Boot state", corpus,
            "boot state", "boot_state", "boot stage", "boot:");
        appendBootRow(s, "Hottest PC", corpus,
            "hottest pc", "hot pc", "hot_pc", "top pc", "hottest_pc");
        appendBootRow(s, "Last syscall", corpus, "last syscall", "syscall");
        appendBootRow(s, "Last RPC", corpus, "last rpc", "rpc");
        appendBootRow(s, "Last CDVD", corpus, "last cdvd", "cdvd");
        appendBootRow(s, "VBlank delivered", corpus,
            "vblank delivered", "vblank count", "vblanks", "vblank");
        appendBootRow(s, "GIF calls", corpus, "gif calls", "gif_calls", "gif");
        appendBootRow(s, "Last syscall repeat", corpus, "last syscall repeat");
        appendBootRow(s, "Native preemptions", corpus, "native preemptions");
        appendBootRow(s, "Watchdog", corpus, "watchdog:");
        s.append("Frame count: ").append(Armsx2Core.frameCount()).append('\n');
    }

    /**
     * PERFORMANCE section (v0.6): guest counters copied verbatim from the
     * native report, plus honest wall-clock math from the launcher's own
     * Play-session record (RuntimeActivity stores when Play was pressed).
     * Every line is labelled guest or wall-clock so the two are never
     * confused, and the average guest frame rate is labelled as a session
     * average including boot/loading - not a benchmark, no fps claim.
     * Any native line mentioning performance (perf/fps/frame time/
     * histogram/frame skip/...) is also copied verbatim below, so new
     * native performance lines from the runtime show up here in full and
     * are never truncated (the full native report follows at the end).
     */
    /**
     * Play-session record (stage 8): persistent session counter,
     * effective-settings snapshot of this vs the previous session,
     * thermal status (PowerManager, no permission), and fps-over-
     * time samples. This is the part of the log that separates a
     * second-session lifecycle/settings collapse (fps low from the
     * first sample, settings or native boot count changed) from
     * thermal throttling (fps decaying while thermal status rises).
     */
    void appendSessionSection(StringBuilder s) {
        int session = prefs.getInt("perf_session_number", 0);
        int counter = prefs.getInt("perf_session_counter", 0);
        s.append("Play session: ");
        if (session <= 0) {
            s.append("no Play session recorded yet in v0.8 "
                + "(counter starts at the next Play)\n");
        } else {
            s.append('#').append(session)
             .append(" (persistent counter ").append(counter)
             .append(", survives app restart)\n");
            String snapshot = prefs.getString("perf_session_settings", "");
            s.append("Session settings (effective at Play): ")
             .append(snapshot.isEmpty() ? "not recorded" : snapshot)
             .append('\n');
            s.append("Thermal status: now ")
             .append(ThermalStatus.describe(this))
             .append(", at session start ")
             .append(thermalText(prefs.getInt(
                 "perf_session_thermal_start", -1)))
             .append(", at session end ")
             .append(thermalText(prefs.getInt(
                 "perf_session_thermal_end", -1)))
             .append(" (Android PowerManager, no permission)\n");
            s.append("Session fps samples: ")
             .append(PerfStats.summarizeSamples(
                 prefs.getString("perf_session_samples", "")))
             .append('\n');
        }
        int prev = prefs.getInt("perf_prev_session_number", 0);
        if (prev > 0) {
            long prevDuration = prefs.getLong("perf_prev_duration_ms", -1);
            long prevFrames = prefs.getLong("perf_prev_guest_frames", -1);
            double prevFps = PerfStats.averageGuestFps(prevFrames, prevDuration);
            s.append("Previous session: #").append(prev)
             .append(", duration ")
             .append(prevDuration >= 0
                 ? PerfStats.formatDuration(prevDuration) : "unknown")
             .append(", guest frames ")
             .append(prevFrames >= 0 ? String.valueOf(prevFrames) : "unknown")
             .append(", average guest frame rate ")
             .append(PerfStats.formatFps(prevFps))
             .append(" (session average, includes boot/loading)\n");
            String prevSnapshot = prefs.getString("perf_prev_settings", "");
            s.append("Previous session settings: ")
             .append(prevSnapshot.isEmpty() ? "not recorded" : prevSnapshot)
             .append('\n');
            String changes = PerfStats.settingsChanges(prevSnapshot,
                prefs.getString("perf_session_settings", ""));
            s.append("Settings changed since previous session: ")
             .append(changes.isEmpty()
                 ? "none (snapshots identical or not recorded)"
                 : changes)
             .append('\n');
            s.append("Previous thermal status: start ")
             .append(thermalText(prefs.getInt(
                 "perf_prev_thermal_start", -1)))
             .append(", end ")
             .append(thermalText(prefs.getInt(
                 "perf_prev_thermal_end", -1)))
             .append('\n');
            s.append("Previous session fps samples: ")
             .append(PerfStats.summarizeSamples(
                 prefs.getString("perf_prev_samples", "")))
             .append('\n');
        } else {
            s.append("Previous session: none recorded yet\n");
        }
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

    void appendPerformanceSection(StringBuilder s, String corpus) {
        s.append("\nPERFORMANCE\n");
        s.append("Settings: Renderer ")
            .append(PerfStats.rendererLabel(prefs.getString("renderer", "Auto")))
            .append(" \u00B7 Internal resolution ")
            .append(PerfStats.internalResolutionLabel(
                prefs.getString("internal_res", "Auto")))
            .append(" \u00B7 Frame skip ")
            .append(PerfStats.frameSkipLabel(prefs.getString("frame_skip", "Off")))
            .append(" \u00B7 Performance mode ")
            .append(PerfStats.performanceModeLabel(
                prefs.getString("performance_mode", "Balanced")))
            .append(" \u00B7 EE cycle scale ")
            .append(PerfStats.eeCycleScaleLabel(
                prefs.getString("ee_cycle_scale", "100%")))
            .append(" (forwarded to the ARMSX2 core at Play; "
                + "see GPU line above)\n");
        appendSessionSection(s);

        // Wall-clock Play session recorded by RuntimeActivity.
        long startElapsed = prefs.getLong("perf_session_start_elapsed_ms", 0);
        long endElapsed = prefs.getLong("perf_session_end_elapsed_ms", 0);
        long startWall = prefs.getLong("perf_session_start_wall_ms", 0);
        long endWall = prefs.getLong("perf_session_end_wall_ms", 0);
        long startFrame = prefs.getLong("perf_session_start_frame", -1);
        long endFrame = prefs.getLong("perf_session_end_frame", -1);
        boolean running = startElapsed > 0 && endElapsed == 0;
        long elapsedMs = -1;
        if (startElapsed > 0) {
            long end = running ? SystemClock.elapsedRealtime() : endElapsed;
            elapsedMs = end - startElapsed;
            // elapsedRealtime resets on reboot: fall back to wall time.
            if (elapsedMs < 0 || elapsedMs > 7L * 24 * 3600 * 1000) {
                long wallEnd = running ? System.currentTimeMillis() : endWall;
                elapsedMs = (startWall > 0 && wallEnd > 0)
                    ? wallEnd - startWall : -1;
            }
        }
        long guestFrames = -1;
        if (startElapsed > 0) {
            long curFrame = running ? Armsx2Core.frameCount() : endFrame;
            guestFrames = PerfStats.sessionGuestFrames(startFrame, curFrame);
        }
        if (startElapsed <= 0) {
            s.append("Play session (wall-clock): no Play session recorded yet\n");
            s.append("Guest frames this session: not recorded yet\n");
            s.append("Average guest frame rate: not enough data yet\n");
        } else {
            s.append("Play session (wall-clock): ")
                .append(elapsedMs >= 0 ? PerfStats.formatDuration(elapsedMs)
                    : "unknown")
                .append(running ? " since Play was pressed (still running)\n"
                    : " in the last Play session\n");
            s.append("Guest frames this session: ")
                .append(guestFrames >= 0 ? String.valueOf(guestFrames)
                    : "not recorded")
                .append(" (native guest frame counter)\n");
            double fps = PerfStats.averageGuestFps(guestFrames, elapsedMs);
            s.append("Average guest frame rate: ")
                .append(PerfStats.formatFps(fps))
                .append(" (guest frames / wall-clock time, includes "
                    + "boot/loading; session average, not a benchmark)\n");
        }

        // Native present/GS counters, verbatim line first, parsed after.
        PerfStats.CorePerf np = PerfStats.parseCore(corpus);
        s.append("Presents (native): ")
            .append(np.presentsLine != null ? np.presentsLine
                : "not reported yet").append('\n');
        if (np.presents >= 0)
            s.append("  presents include status frames; guest frame count is "
                + Armsx2Core.frameCount() + "\n");
        if (np.presentsSkipped >= 0)
            s.append("Presents skipped by frame skip (native): ")
                .append(np.presentsSkipped).append('\n');
        s.append("GS observer (native): ")
            .append(np.gsLine != null ? np.gsLine : "not reported yet")
            .append('\n');
        if (np.gsDropped >= 0)
            s.append("  dropped = finished guest frames discarded because the "
                + "finished frames were discarded before the renderer "
                + "took them; guest emulation itself is unaffected\n");

        // Any other core performance lines, verbatim and untruncated,
        // so one COPY LOG carries the decision data in this section
        // (the full core report still follows at the end).
        java.util.Set<String> shown = new java.util.HashSet<>();
        if (np.presentsLine != null) shown.add(np.presentsLine);
        if (np.gsLine != null) shown.add(np.gsLine);
        StringBuilder extra = new StringBuilder();
        for (String line : corpus.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || shown.contains(t)) continue;
            String lower = t.toLowerCase(Locale.US);
            if (lower.contains("perf") || lower.contains("fps")
                    || lower.contains("frame time")
                    || lower.contains("frame skip")
                    || lower.contains("presents skipped")
                    || lower.contains("queue")
                    || lower.contains("draw calls")
                    || lower.contains("cache")
                    || lower.contains("session")
                    || lower.contains("boot count")
                    || lower.contains("settings active")
                    || lower.contains("renderer")
                    || lower.contains("internal resolution")
                    || lower.contains("thermal")) {
                extra.append(t).append('\n');
                shown.add(t);
            }
        }
        if (extra.length() > 0) {
            s.append("Core performance lines (verbatim):\n");
            s.append(extra);
        }
    }

    void appendBootRow(StringBuilder s, String label, String corpus,
                       String... keywords) {
        String line = findDiagLine(corpus, keywords);
        s.append(label).append(": ")
            .append(line != null ? line : "not reported yet").append('\n');
    }

    /** First native line containing any keyword (trimmed), or null. */
    String findDiagLine(String text, String... keywords) {
        if (text == null) return null;
        for (String line : text.split("\n")) {
            String lower = line.toLowerCase(Locale.US);
            for (String keyword : keywords)
                if (lower.contains(keyword)) return line.trim();
        }
        return null;
    }

    /** Copy the native lines matching a section's keywords, verbatim. */
    void appendDiagSection(StringBuilder s, String title, String nativeText,
                           String... keywords) {
        s.append('\n').append(title).append('\n');
        boolean found = false;
        if (nativeText != null) {
            for (String line : nativeText.split("\n")) {
                String lower = line.toLowerCase(Locale.US);
                for (String keyword : keywords) {
                    if (lower.contains(keyword)) {
                        s.append(line.trim()).append('\n');
                        found = true;
                        break;
                    }
                }
            }
        }
        if (!found) s.append("Not reported by the core in this build.\n");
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
    void showSaves() {
        LinearLayout body = openOverlay("Saves");
        File mc = memcardFile();
        LinearLayout p = panel(body, "MEMORY CARD");
        if (mc.exists()) {
            String when = new SimpleDateFormat("d MMM yyyy HH:mm", Locale.US)
                .format(new Date(mc.lastModified()));
            p.addView(tv("Memory card installed: memcard.ps2 \u00B7 " + human(mc.length())
                + " \u00B7 modified " + when + ".", 15, Color.WHITE, false));
        } else {
            p.addView(tv("No memory card yet. Create an empty 8 MB file in app storage; "
                + "the core will format/fill it the first time the game runs.", 15, 0xFFCCCCCC, false));
            Button create = btn("Create empty memory card (8 MB)", ACCENT, Color.WHITE);
            create.setOnClickListener(v -> createMemcard());
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(380), dp(54));
            clp.setMargins(0, dp(14), 0, 0);
            p.addView(create, clp);
        }
        TextView note = tv("The memory card/saves are never deleted when the ISO is deleted.",
            13, 0xFFBBBBBB, false);
        note.setPadding(0, dp(12), 0, 0);
        p.addView(note);
        File[] files = savesDir().listFiles();
        if (files != null && files.length > 0) {
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            TextView head = tv("Files in the saves folder:", 15, Color.WHITE, true);
            head.setPadding(0, dp(20), 0, dp(6));
            body.addView(head);
            for (File f : files) {
                TextView t = tv(f.getName() + "   \u00B7   " + human(f.length()), 15, Color.WHITE, false);
                t.setPadding(0, dp(8), 0, dp(8));
                body.addView(t);
            }
        }
    }

    void createMemcard() {
        new Thread(() -> {
            try {
                File mc = memcardFile();
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(mc))) {
                    byte[] zeros = new byte[1 << 16];
                    for (int i = 0; i < (8 * 1024 * 1024) / zeros.length; i++) out.write(zeros);
                }
                ui.post(this::showSaves);
            } catch (Exception e) {
                ui.post(() -> alert("Could not create memory card", String.valueOf(e.getMessage())));
            }
        }).start();
    }

    // ---------- Cheats (replaces the PES6 Patches menu) ----------
    void showCheats() {
        LinearLayout body = openOverlay("Cheats");
        LinearLayout p = panel(body, "CHEATS");
        switchRow(p, "Unlock all characters", "cheat_unlock_all", false);
        switchRow(p, "Infinite health (Player 1)", "cheat_inf_health", false);
        switchRow(p, "Infinite time", "cheat_inf_time", false);
        switchRow(p, "Unlock all stages", "cheat_unlock_stages", false);
        TextView note = tv("Cheat choices are saved and will be applied by the core "
            + "while the game is running. They have no effect until the core applies them "
            + "(v" + VERSION + ").", 13, 0xFFBBBBBB, false);
        note.setPadding(0, dp(12), 0, 0);
        p.addView(note);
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
        else coverView.setImageResource(R.drawable.cover);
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
