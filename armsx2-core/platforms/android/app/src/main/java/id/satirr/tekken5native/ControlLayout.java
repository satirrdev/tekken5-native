package id.satirr.tekken5native;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure model for the editable DualShock 2 button layout (v0.12).
 * No Android dependencies, so launcher/tests/ControlLayoutTest.java
 * can verify it on the host, like PadMapping.
 *
 * Storage: one SharedPreferences string "ctl_layout_v1":
 *   1;FACE=-8,15,1100;TRIANGLE=0,-6;LSTICK=20,40,900
 * The leading 1 is the format version. Each entry is
 * UNIT=dx,dy[,scale] in per-mille: dx shifts the unit centre by
 * dx/1000 of the view width from its default anchor, dy by dy/1000
 * of the view height, scale 1000 = 100% (clamped 700..1600).
 * Only non-default units are stored; reset removes the key.
 * Offsets are normalised (not absolute coordinates) so the default
 * anchors stay sensible on other aspect ratios/resolutions and a
 * global controls-size change never moves element centres.
 *
 * Units: groups FACE, LTRIG, RTRIG, SYS and the left stick
 * LSTICK (v0.19: the left pad sits where the D-pad was; there is
 * no separate D-pad and no right stick); single buttons
 * TRIANGLE/CIRCLE/CROSS/
 * SQUARE, L2/L1, R1/R2, SELECT/START. An element's effective
 * offset is group + single, its effective scale group x single, so
 * moving a group after tweaking one button keeps the tweak.
 *
 * The parser is tolerant by design: unknown units are ignored,
 * values are clamped, duplicate entries keep the last one, and a
 * broken/empty string means the default layout. A corrupt pref
 * must never crash the overlay.
 */
public final class ControlLayout {
    private ControlLayout() {}

    public static final String PREF_KEY = "ctl_layout_v1";
    public static final int MAX_OFFSET = 600;      // per-mille of view size
    public static final int MIN_SCALE = 700;       // per-mille
    public static final int MAX_SCALE = 1600;

    public static final String[] GROUPS =
        {"FACE", "LTRIG", "RTRIG", "SYS", "LSTICK"};
    public static final String[] SINGLES =
        {"TRIANGLE", "CIRCLE", "CROSS", "SQUARE",
         "L2", "L1", "R1", "R2", "SELECT", "START"};

    /** Element name -> its group unit, or null for sticks/unknown. */
    public static String groupOf(String element) {
        switch (element) {
            case "TRIANGLE": case "CIRCLE": case "CROSS": case "SQUARE":
                return "FACE";
            case "L2": case "L1": return "LTRIG";
            case "R1": case "R2": return "RTRIG";
            case "SELECT": case "START": return "SYS";
            default: return null;
        }
    }

    public static boolean isUnit(String name) {
        for (String g : GROUPS) if (g.equals(name)) return true;
        for (String s : SINGLES) if (s.equals(name)) return true;
        return false;
    }

    /** One unit's stored offset/scale (per-mille). */
    public static final class Unit {
        public int dx, dy, scale = 1000;
        public boolean isDefault() { return dx == 0 && dy == 0 && scale == 1000; }
        Unit copy() { Unit u = new Unit(); u.dx = dx; u.dy = dy; u.scale = scale; return u; }
    }

    /** Parsed layout: unit name -> Unit (only non-default units). */
    public static final class Layout {
        public final Map<String, Unit> units = new LinkedHashMap<>();
        public Unit get(String name) {
            Unit u = units.get(name);
            return u != null ? u : new Unit();
        }
        public void set(String name, int dx, int dy, int scale) {
            if (!isUnit(name)) return;
            Unit u = new Unit();
            u.dx = clamp(dx, -MAX_OFFSET, MAX_OFFSET);
            u.dy = clamp(dy, -MAX_OFFSET, MAX_OFFSET);
            u.scale = clamp(scale, MIN_SCALE, MAX_SCALE);
            if (u.isDefault()) units.remove(name);
            else units.put(name, u);
        }
        public boolean isCustom() { return !units.isEmpty(); }
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Parse a stored string; never throws, broken input = default. */
    public static Layout parse(String s) {
        Layout layout = new Layout();
        String legacyDpad = null;
        if (s == null) return layout;
        String[] parts = s.trim().split(";");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) continue;
            if (i == 0 && part.equals("1")) continue; // format version
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String name = part.substring(0, eq).trim();
            // v0.19 legacy migration: the old DPAD unit's offset was
            // relative to the D-pad anchor, which is exactly where
            // the left pad now sits, so it becomes LSTICK (winning
            // over a stored LSTICK offset from the old lower anchor).
            // The removed RSTICK is dropped silently.
            if (name.equals("RSTICK")) continue;
            if (name.equals("DPAD")) { legacyDpad = part.substring(eq + 1); continue; }
            if (!isUnit(name)) continue;
            String[] nums = part.substring(eq + 1).split(",");
            try {
                int dx = Integer.parseInt(nums[0].trim());
                int dy = nums.length > 1 ? Integer.parseInt(nums[1].trim()) : 0;
                int scale = nums.length > 2
                    ? Integer.parseInt(nums[2].trim()) : 1000;
                layout.set(name, dx, dy, scale); // duplicates: last wins
            } catch (RuntimeException ignored) {
                // Broken entry: skip it, keep the rest of the layout.
            }
        }
        if (legacyDpad != null) {
            String[] nums = legacyDpad.split(",");
            try {
                layout.set("LSTICK", Integer.parseInt(nums[0].trim()),
                    nums.length > 1 ? Integer.parseInt(nums[1].trim()) : 0,
                    nums.length > 2 ? Integer.parseInt(nums[2].trim()) : 1000);
            } catch (RuntimeException ignored) {}
        }
        return layout;
    }

    /** Serialise; the default layout serialises to "" (key removed). */
    public static String serialize(Layout layout) {
        if (layout == null || !layout.isCustom()) return "";
        StringBuilder sb = new StringBuilder("1");
        for (Map.Entry<String, Unit> e : layout.units.entrySet()) {
            Unit u = e.getValue();
            if (u.isDefault()) continue;
            sb.append(';').append(e.getKey()).append('=')
              .append(u.dx).append(',').append(u.dy);
            if (u.scale != 1000) sb.append(',').append(u.scale);
        }
        return sb.length() == 1 ? "" : sb.toString();
    }

    /**
     * Effective per-mille offset/scale for one element: group and
     * single composed (offset added, scale multiplied). Sticks use
     * their own unit only. Returns {dx, dy, scale} per-mille.
     */
    public static int[] effective(Layout layout, String element) {
        Unit single = layout.get(element);
        String group = groupOf(element);
        Unit g = group != null ? layout.get(group) : new Unit();
        return new int[]{
            clamp(g.dx + single.dx, -MAX_OFFSET, MAX_OFFSET),
            clamp(g.dy + single.dy, -MAX_OFFSET, MAX_OFFSET),
            clamp(g.scale * single.scale / 1000, MIN_SCALE, MAX_SCALE),
        };
    }

    /** Effective unit for the left stick (only stick since v0.19). */
    public static int[] effectiveStick(Layout layout, boolean left) {
        Unit u = layout.get("LSTICK");
        return new int[]{u.dx, u.dy, u.scale};
    }
}
