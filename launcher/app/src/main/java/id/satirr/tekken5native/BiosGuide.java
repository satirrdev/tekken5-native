package id.satirr.tekken5native;

/**
 * BIOS import guidance (stage 9): every user-visible BIOS text in the
 * shell lives here, in English, as pure Java with no Android imports.
 * That keeps the wording host-testable (tests/BiosGuideTest.java) and
 * portable: if the final APK uses the ARMSX2 frontend (path A1)
 * instead of this shell, these exact strings and the status wording
 * can be copied into that frontend unchanged.
 *
 * Facts the wording is built on (stage 8 audit): the ARMSX2/PCSX2
 * core emulates the real PlayStation 2 hardware, which boots from
 * its BIOS firmware. There is no HLE / no-BIOS mode and no "skip
 * BIOS" option in this core, so a PS2 BIOS file from the user's own
 * console is required once. The same BIOS file the user already uses
 * in AetherSX2 on the same phone works here.
 *
 * Import rules the wording promises, and the shell keeps:
 * - Import happens only through the system file picker (SAF) after
 *   the user taps Import BIOS. The app never reads or copies files
 *   from another app's folder by itself.
 * - Any file name is accepted (.bin, .rom, .img, or any other name);
 *   there is no hash, size, or extension verification gate. Only a
 *   completely empty (0-byte) file is refused, because it cannot
 *   contain firmware.
 * - No BIOS is bundled or downloaded by the app.
 */
public final class BiosGuide {
    private BiosGuide() {}

    /** Exact status labels shown on the home screen and in Settings. */
    public static final String STATUS_READY = "BIOS ready";
    public static final String STATUS_MISSING = "BIOS missing";

    /** Why there is no skip-BIOS option (short, for panels/About). */
    public static final String WHY_NO_SKIP =
        "There is no \"skip BIOS\" option in this core: it emulates the "
        + "real PlayStation 2 hardware, and a real PS2 boots from its "
        + "BIOS firmware, so the game cannot start without that file.";

    /**
     * Full import guide (Settings > BIOS and the home BIOS dialog).
     * The AetherSX2 folder is described in general terms on purpose:
     * the exact folder depends on where the user put the file, and
     * this shell has not verified a specific path on the user's
     * phone, so no exact path is claimed.
     */
    public static final String GUIDE_TEXT =
        WHY_NO_SKIP + "\n\n"
        + "Import the PS2 BIOS file from your own console once, and Play "
        + "will boot straight into the game from then on.\n\n"
        + "Already use AetherSX2 on this phone? The same BIOS file you "
        + "use there works here - you do not need a different one. Tap "
        + "Import BIOS and, in the file picker, look in the bios folder "
        + "you chose in AetherSX2, or in a bios folder inside "
        + "AetherSX2's app data on your phone storage (for example "
        + "under Android/data/.../bios). The exact folder depends on "
        + "where you put the file; if you are not sure, check the BIOS "
        + "folder shown in AetherSX2's settings. If the picker cannot "
        + "open that folder, copy the BIOS file to your Download folder "
        + "or another folder in internal storage with your file manager "
        + "first, then pick it from there.\n\n"
        + "Any file name works (.bin, .rom, .img, or another name) and "
        + "the file is not checked by hash or size. This app never reads "
        + "another app's folder by itself: you pick the file, and only "
        + "that file is copied into this app. No BIOS is bundled or "
        + "downloaded.";

    /** Play-without-BIOS panel title (RuntimeActivity). */
    public static final String PLAY_MISSING_TITLE = "BIOS missing";

    /**
     * Play-without-BIOS panel body: what is missing, why it cannot be
     * skipped, where the file usually is, and the one-tap next step.
     * Shown instead of starting the core, so Play never ends in a
     * crash or a dead-end dialog.
     */
    public static final String PLAY_MISSING_TEXT =
        "The game cannot start yet because no PS2 BIOS file has been "
        + "imported into this app.\n\n"
        + WHY_NO_SKIP + "\n\n"
        + "Already use AetherSX2 on this phone? The same BIOS file you "
        + "use there works here. Tap Import BIOS and pick it from the "
        + "bios folder you chose in AetherSX2 (or a bios folder inside "
        + "AetherSX2's app data, for example under "
        + "Android/data/.../bios). Any file name works (.bin, .rom, "
        + ".img, or another name); the file is not checked by hash or "
        + "size, and only the file you pick is copied into this app.";

    /** Core reported waiting-for-BIOS even though a file is imported. */
    public static final String CORE_WAITING_BIOS_TEXT =
        "The core could not boot from the imported BIOS file. Import "
        + "the BIOS again - the same BIOS file you use in AetherSX2 on "
        + "this phone works here. Any file name works (.bin, .rom, "
        + ".img, or another name) and the file is not checked by hash "
        + "or size.";

    /** Home-screen status line (always visible, tappable). */
    public static String homeStatusLine(boolean present, String name) {
        return present
            ? "\u25A0 " + STATUS_READY + " \u00B7 " + name
            : "\u25A0 " + STATUS_MISSING
                + " \u00B7 tap here to import (the same BIOS file as "
                + "AetherSX2 works)";
    }

    /** Settings > BIOS status line. */
    public static String settingsStatusLine(boolean present, String name,
                                            String sizeText) {
        return present
            ? STATUS_READY + " - " + name + " (" + sizeText + "). Its "
                + "path is passed to the ARMSX2 core at Play."
            : STATUS_MISSING + " - no BIOS imported yet. Import it "
                + "below; Play will ask for it until then.";
    }

    /** Diagnostics BIOS line (COPY LOG). */
    public static String diagnosticsLine(boolean present, String name,
                                         String sizeText) {
        return present
            ? "ready \u00B7 " + name + " \u00B7 " + sizeText
                + " (imported by the user, not verified)"
            : "missing (import it in Settings > BIOS; the same BIOS "
                + "file as AetherSX2 works)";
    }

    /**
     * Any non-empty file name is accepted, whatever its extension
     * (.bin/.rom/.img/no extension/anything else). There is no
     * extension, hash, or size gate in the shell.
     */
    public static boolean isAcceptedName(String name) {
        return name != null && !name.trim().isEmpty();
    }

    /**
     * Stored file name for an imported BIOS: the user's own name with
     * path separators and unsafe characters replaced, so the original
     * name and extension stay recognisable in Settings/Diagnostics.
     * Falls back to "bios.bin" for empty/dot-only names.
     */
    public static String safeStoredName(String displayName) {
        if (displayName == null) return "bios.bin";
        String base = displayName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        String safe = base.replaceAll("[^A-Za-z0-9._-]", "_")
            .replaceAll("^\\.+", "").replaceAll("\\.+$", "").trim();
        if (safe.isEmpty() || ".".equals(safe) || "..".equals(safe))
            return "bios.bin";
        if (safe.length() > 120) {
            int dot = safe.lastIndexOf('.');
            String ext = dot > 0 ? safe.substring(dot) : "";
            if (ext.length() > 16) ext = "";
            safe = safe.substring(0, 120 - ext.length()) + ext;
        }
        return safe;
    }
}
