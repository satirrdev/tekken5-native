package id.satirr.tekken5native;

import java.util.ArrayList;
import java.util.List;

/**
 * PNACH cheat file handling for the launcher Cheats menu (v0.13).
 *
 * The core (ARMSX2/PCSX2 Patch.cpp) applies a cheat only when ALL
 * of these hold: EmuCore/EnableCheats is on, the cheat's [Section]
 * name is in the per-game [Cheats] "Enable" list, the .pnach file
 * sits in the core "cheats" folder named for the game serial
 * ({serial}_*.pnach, any CRC), and the section's patch= lines are
 * not commented out. This helper covers the file side (parse +
 * comment/uncomment); ShellMode writes the Enable list through
 * NativeApp.setEnabledPatches at Play and reloads patches.
 *
 * No cheat codes are bundled: files come from the user (SAF
 * import) or from the core's own bundled patches database.
 */
public final class Cheats {
    private Cheats() {}

    /** Game serial this launcher targets (Tekken 5 USA). */
    public static final String SERIAL = "SLUS-21059";

    public static final class Section {
        public final String name;
        public int patchLines;
        public int activeLines;
        Section(String name) { this.name = name; }
        /** Lines in the file are live (not all commented out). */
        public boolean linesActive() { return activeLines > 0; }
    }

    private static String sectionName(String trimmed) {
        if (trimmed.length() > 2 && trimmed.startsWith("[")
                && trimmed.endsWith("]")) {
            return trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return null;
    }

    private static boolean isPatchLine(String trimmed) {
        return trimmed.startsWith("patch=");
    }

    private static boolean isCommentedPatchLine(String trimmed) {
        return trimmed.startsWith("//patch=")
            || trimmed.startsWith("// patch=");
    }

    /** Sections in file order; patch lines before any [Section]
     *  header group under "Unlabelled" (the core auto-applies
     *  those, so their toggle works by commenting the lines). */
    public static List<Section> parse(String text) {
        List<Section> out = new ArrayList<>();
        Section cur = null;
        if (text == null) return out;
        for (String raw : text.split("\n", -1)) {
            String t = raw.trim();
            String name = sectionName(t);
            if (name != null) {
                cur = null;
                for (Section s : out)
                    if (s.name.equals(name)) { cur = s; break; }
                if (cur == null) {
                    cur = new Section(name);
                    out.add(cur);
                }
                continue;
            }
            boolean active = isPatchLine(t);
            boolean commented = isCommentedPatchLine(t);
            if (!active && !commented) continue;
            if (cur == null) {
                for (Section s : out)
                    if (s.name.equals("Unlabelled")) { cur = s; break; }
                if (cur == null) {
                    cur = new Section("Unlabelled");
                    out.add(cur);
                }
            }
            cur.patchLines++;
            if (active) cur.activeLines++;
        }
        return out;
    }

    /**
     * Comment (off) or uncomment (on) every patch= line of the
     * named section, leaving all other text untouched. Duplicate
     * section names are all flipped: the core matches cheats by
     * name, so they are one cheat as far as it is concerned.
     */
    public static String setSectionEnabled(String text, String name,
                                           boolean on) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length());
        String cur = null;
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String t = raw.trim();
            String sec = sectionName(t);
            if (sec != null) cur = sec;
            boolean inTarget = name.equals(cur)
                || (cur == null && "Unlabelled".equals(name));
            String out = raw;
            if (inTarget && on && isCommentedPatchLine(t)) {
                int idx = raw.indexOf("//");
                out = raw.substring(0, idx)
                    + raw.substring(idx + 2).replaceFirst("^\\s+", "");
            } else if (inTarget && !on && isPatchLine(t)) {
                int idx = raw.indexOf("patch=");
                out = raw.substring(0, idx) + "//" + raw.substring(idx);
            }
            sb.append(out);
            if (i < lines.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    /**
     * File name the core will load for this game: cheats match
     * "{serial}_*.pnach" across all CRCs, so prefix the serial
     * unless the imported name already carries it. A name for a
     * different serial keeps its name visible after the prefix
     * instead of silently never loading.
     */
    public static String cheatFileName(String original) {
        String name = original == null ? "" : original.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (name.isEmpty()) name = "cheats.pnach";
        if (name.toLowerCase().endsWith(".txt"))
            name = name.substring(0, name.length() - 4) + ".pnach";
        if (!name.toLowerCase().endsWith(".pnach"))
            name = name + ".pnach";
        if (name.toUpperCase().startsWith(SERIAL + "_")
                || name.toUpperCase().startsWith(SERIAL + "."))
            return name;
        return SERIAL + "_" + name;
    }
}
