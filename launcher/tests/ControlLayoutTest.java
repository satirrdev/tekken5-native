import id.satirr.tekken5native.ControlLayout;
import id.satirr.tekken5native.PerfStats;

/** Host test: editable button layout + resolution presets (v0.12). */
public class ControlLayoutTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }
    static void eq(String name, Object a, Object b) {
        check(name + " (" + a + " vs " + b + ")",
            a == null ? b == null : a.equals(b));
    }
    public static void main(String[] args) {
        // Empty/broken = default, never crashes.
        check("empty default", !ControlLayout.parse("").isCustom());
        check("null default", !ControlLayout.parse(null).isCustom());
        check("garbage default", !ControlLayout.parse(";;==,x").isCustom());
        check("unknown unit ignored",
            !ControlLayout.parse("1;NOPE=10,10").isCustom());

        // Roundtrip.
        ControlLayout.Layout l = ControlLayout.parse(
            "1;FACE=-8,15,1100;TRIANGLE=0,-6;LSTICK=20,40,900");
        eq("roundtrip",
            ControlLayout.serialize(l),
            "1;FACE=-8,15,1100;TRIANGLE=0,-6;LSTICK=20,40,900");

        // v0.19 legacy: DPAD offset becomes LSTICK (same anchor,
        // wins over old LSTICK either order), RSTICK dropped.
        ControlLayout.Layout leg = ControlLayout.parse(
            "1;LSTICK=20,40,900;DPAD=12,-30;RSTICK=50,50");
        eq("legacy dpad->lstick dx", leg.get("LSTICK").dx, 12);
        eq("legacy dpad->lstick dy", leg.get("LSTICK").dy, -30);
        check("legacy rstick dropped",
            !ControlLayout.serialize(leg).contains("RSTICK"));
        ControlLayout.Layout leg2 = ControlLayout.parse(
            "1;DPAD=12,-30;LSTICK=20,40,900");
        eq("legacy order-independent", leg2.get("LSTICK").dx, 12);

        // Clamps + duplicate last wins.
        ControlLayout.Layout c = ControlLayout.parse(
            "1;FACE=9999,-9999,9999;FACE=1,2,100");
        eq("clamp dx", c.get("FACE").dx, 1);
        eq("clamp scale", c.get("FACE").scale, 700);
        ControlLayout.Layout big = ControlLayout.parse("1;LSTICK=9999,-9999");
        eq("offset clamp hi", big.get("LSTICK").dx, 600);
        eq("offset clamp lo", big.get("LSTICK").dy, -600);

        // Group + single composition.
        int[] eff = ControlLayout.effective(l, "TRIANGLE");
        eq("eff dx", eff[0], -8);
        eq("eff dy", eff[1], 9);
        eq("eff scale", eff[2], 1100);
        int[] stick = ControlLayout.effectiveStick(l, true);
        eq("stick dx", stick[0], 20);
        eq("stick scale", stick[2], 900);

        // Reset = empty serialisation.
        ControlLayout.Layout r = new ControlLayout.Layout();
        r.set("FACE", 10, 10, 1000);
        check("custom before reset", r.isCustom());
        r.set("FACE", 0, 0, 1000);
        eq("reset serialises empty", ControlLayout.serialize(r), "");

        // Resolution presets: multiplier + surface override.
        check("448p = 1x",
            Math.abs(PerfStats.resolutionUpscale(
                PerfStats.RES_NATIVE_PS2, 720) - 1.0f) < 0.001f);
        check("144p mult",
            Math.abs(PerfStats.resolutionUpscale("144p", 720)
                - 144f / 448f) < 0.001f);
        check("4K mult",
            Math.abs(PerfStats.resolutionUpscale("4K (2160p)", 720)
                - 2160f / 448f) < 0.001f);
        check("native device 720 panel",
            Math.abs(PerfStats.resolutionUpscale(
                PerfStats.RES_NATIVE_DEVICE, 720) - 720f / 448f) < 0.001f);
        check("native device 1080 panel",
            Math.abs(PerfStats.resolutionUpscale(
                PerfStats.RES_NATIVE_DEVICE, 1080) - 1080f / 448f) < 0.001f);
        eq("override 360p on 1528x720",
            PerfStats.resolutionOutputOverride("360p", 1528, 720), "764x360");
        eq("override 448p on 1528x720",
            PerfStats.resolutionOutputOverride(
                PerfStats.RES_NATIVE_PS2, 1528, 720), "951x448");
        eq("override 720p = auto",
            PerfStats.resolutionOutputOverride("720p", 1528, 720), "auto");
        eq("override native device = auto",
            PerfStats.resolutionOutputOverride(
                PerfStats.RES_NATIVE_DEVICE, 1528, 720), "auto");
        eq("override 144p on 1920x1080",
            PerfStats.resolutionOutputOverride("144p", 1920, 1080), "256x144");

        // Migration from v0.10/v0.11 upscale prefs.
        eq("migrate 1x", PerfStats.migrateResolutionPreset("1x"),
            PerfStats.RES_NATIVE_PS2);
        eq("migrate Auto", PerfStats.migrateResolutionPreset("Auto"),
            PerfStats.RES_NATIVE_PS2);
        eq("migrate 0.5x", PerfStats.migrateResolutionPreset("0.5x"), "240p");
        eq("migrate 0.75x", PerfStats.migrateResolutionPreset("0.75x"), "360p");
        eq("migrate 2x", PerfStats.migrateResolutionPreset("2x"), "720p");
        eq("migrate bogus", PerfStats.migrateResolutionPreset("bogus"),
            PerfStats.RES_NATIVE_PS2);

        System.out.println("ControlLayoutTest: " + pass + " pass, "
            + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
