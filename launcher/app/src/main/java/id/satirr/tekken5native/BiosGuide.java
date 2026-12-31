package id.satirr.tekken5native;

/**
 * BIOS guidance (v0.9): every user-visible BIOS text in the shell
 * lives here, in English, as pure Java with no Android imports.
 *
 * Facts the wording is built on: the ARMSX2/PCSX2 core emulates the
 * real PlayStation 2 hardware, which boots from BIOS firmware, so a
 * BIOS file is always needed. Two sources, in priority order:
 * 1. A BIOS dump the user imports from their own console (the same
 *    file used in AetherSX2 works). An imported BIOS always wins.
 * 2. The built-in OpenPS2BIOS 0.8, an independent MIT-licensed
 *    replacement BIOS by Tamariba Devs with no Sony firmware. It is
 *    experimental: the game may boot with it, but a real BIOS dump
 *    is the reliable option.
 * Fast boot (Settings, on by default) only skips the BIOS startup
 * animation; it does not remove the need for a BIOS file.
 *
 * Import rules: only through the system file picker (SAF) after the
 * user taps Import BIOS; any file name is accepted with no hash,
 * size, or extension gate (only a 0-byte file is refused). No Sony
 * BIOS is bundled or downloaded.
 */
public final class BiosGuide {
    private BiosGuide() {}

    /** Exact status labels shown on the home screen and in Settings. */
    public static final String STATUS_READY = "BIOS ready";
    public static final String STATUS_BUILTIN = "Built-in BIOS";
    public static final String STATUS_MISSING = "BIOS missing";

    /** Why a BIOS file is always needed (short, for panels/About). */
    public static final String WHY_NO_SKIP =
        "A BIOS file is always needed: the core emulates the real "
        + "PlayStation 2 hardware, and a real PS2 boots from its BIOS "
        + "firmware. Fast boot only skips the BIOS startup animation.";

    /**
     * Full import guide (Settings > BIOS and the home BIOS dialog).
     * The AetherSX2 folder is described in general terms on purpose:
     * the exact folder depends on where the user put the file.
     */
    public static final String GUIDE_TEXT =
        WHY_NO_SKIP + "\n\n"
        + "This app includes OpenPS2BIOS 0.8, an experimental "
        + "open-source replacement BIOS (MIT license, no Sony "
        + "firmware), so Play can try to boot without importing "
        + "anything. It is experimental and may not boot every game "
        + "reliably.\n\n"
        + "For the reliable option, import the PS2 BIOS file from "
        + "your own console once. An imported BIOS always takes "
        + "priority over the built-in one. Already use AetherSX2 on "
        + "this phone? The same BIOS file you use there works here - "
        + "tap Import BIOS and, in the file picker, look in the bios "
        + "folder you chose in AetherSX2, or in a bios folder inside "
        + "AetherSX2's app data on your phone storage (for example "
        + "under Android/data/.../bios). If the picker cannot open "
        + "that folder, copy the BIOS file to your Download folder "
        + "first, then pick it from there.\n\n"
        + "Any file name works (.bin, .rom, .img, or another name) "
        + "and the file is not checked by hash or size. This app "
        + "never reads another app's folder by itself: you pick the "
        + "file, and only that file is copied into this app. No Sony "
        + "BIOS is bundled or downloaded.";

    /** Home-screen status line (always visible, tappable). */
    public static String homeStatusLine(boolean present, String name) {
        return present
            ? "\u25A0 " + STATUS_READY + " \u00B7 " + name
            : "\u25A0 " + STATUS_BUILTIN
                + " \u00B7 OpenPS2BIOS (experimental) \u00B7 tap to import your own BIOS";
    }

    /** Settings > BIOS status line. */
    public static String settingsStatusLine(boolean present, String name,
                                            String sizeText) {
        return present
            ? STATUS_READY + " - " + name + " (" + sizeText + "). "
                + "This imported BIOS is used at Play and takes priority "
                + "over the built-in OpenPS2BIOS."
            : STATUS_BUILTIN + " - OpenPS2BIOS 0.8 (experimental, MIT) "
                + "will be used at Play. Import your own BIOS dump below "
                + "for the reliable option; it will take priority.";
    }

    /** Diagnostics BIOS line (COPY LOG). */
    public static String diagnosticsLine(boolean present, String name,
                                         String sizeText) {
        return present
            ? "imported by the user \u00B7 " + name + " \u00B7 " + sizeText
                + " (not verified; takes priority over built-in OpenPS2BIOS)"
            : "built-in OpenPS2BIOS 0.8 (experimental) will be used; "
                + "no BIOS imported yet";
    }

    /**
     * Any non-empty file name is accepted, whatever its extension
     * (.bin/.rom/.img/no extension/anything else).
     */
    public static boolean isAcceptedName(String name) {
        return name != null && !name.trim().isEmpty();
    }

    /**
     * Stored file name for an imported BIOS: the user's own name with
     * path separators and unsafe characters replaced. Falls back to
     * "bios.bin" for empty/dot-only names.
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
