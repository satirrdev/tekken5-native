import id.satirr.tekken5native.BiosGuide;

/**
 * Host test for BiosGuide (stage 9 BIOS import UX). BiosGuide is pure
 * Java, so no Android device or android.jar is needed:
 *   javac -d /tmp/classes \
 *     app/src/main/java/id/satirr/tekken5native/BiosGuide.java \
 *     tests/BiosGuideTest.java
 *   java -cp /tmp/classes BiosGuideTest
 *
 * Checks the exact promises the UI makes: clear ready/missing status,
 * no skip-BIOS explanation, same-AetherSX2-file guidance with a
 * general (not falsely exact) folder description, any file name
 * accepted with no hash/size gate, SAF-only import wording, and the
 * stored-name sanitiser.
 */
public class BiosGuideTest {
    static int checks = 0, failures = 0;
    static void check(String name, boolean cond, String detail) {
        checks++;
        System.out.println((cond ? "ok   " : "FAIL ") + name + " :: " + detail);
        if (!cond) failures++;
    }
    static boolean has(String text, String needle) {
        return text != null && text.contains(needle);
    }

    public static void main(String[] args) {
        // Exact status labels.
        check("ready label", "BIOS ready".equals(BiosGuide.STATUS_READY),
            BiosGuide.STATUS_READY);
        check("missing label", "BIOS missing".equals(BiosGuide.STATUS_MISSING),
            BiosGuide.STATUS_MISSING);
        check("home ready line",
            has(BiosGuide.homeStatusLine(true, "scph10000.bin"),
                "BIOS ready") && has(BiosGuide.homeStatusLine(true,
                "scph10000.bin"), "scph10000.bin"),
            BiosGuide.homeStatusLine(true, "scph10000.bin"));
        check("home missing line",
            has(BiosGuide.homeStatusLine(false, ""), "BIOS missing")
                && has(BiosGuide.homeStatusLine(false, ""), "AetherSX2"),
            BiosGuide.homeStatusLine(false, ""));
        check("settings ready line",
            has(BiosGuide.settingsStatusLine(true, "bios.bin", "4 MB"),
                "BIOS ready - bios.bin (4 MB)"),
            BiosGuide.settingsStatusLine(true, "bios.bin", "4 MB"));
        check("settings missing line",
            has(BiosGuide.settingsStatusLine(false, "", ""), "BIOS missing"),
            BiosGuide.settingsStatusLine(false, "", ""));
        check("diagnostics ready",
            has(BiosGuide.diagnosticsLine(true, "bios.rom", "4 MB"),
                "ready") && has(BiosGuide.diagnosticsLine(true, "bios.rom",
                "4 MB"), "not verified"),
            BiosGuide.diagnosticsLine(true, "bios.rom", "4 MB"));
        check("diagnostics missing",
            has(BiosGuide.diagnosticsLine(false, "", ""), "missing")
                && has(BiosGuide.diagnosticsLine(false, "", ""), "AetherSX2"),
            BiosGuide.diagnosticsLine(false, "", ""));

        // No-skip explanation + same-file guidance in every guide text.
        for (String[] pair : new String[][]{
                {"WHY_NO_SKIP", BiosGuide.WHY_NO_SKIP},
                {"GUIDE_TEXT", BiosGuide.GUIDE_TEXT},
                {"PLAY_MISSING_TEXT", BiosGuide.PLAY_MISSING_TEXT}}) {
            check(pair[0] + " says no skip BIOS",
                has(pair[1], "no \"skip BIOS\""), pair[0]);
            check(pair[0] + " explains real hardware boot",
                has(pair[1], "real PlayStation 2 hardware")
                    && has(pair[1], "boots from its"), pair[0]);
        }
        for (String[] pair : new String[][]{
                {"GUIDE_TEXT", BiosGuide.GUIDE_TEXT},
                {"PLAY_MISSING_TEXT", BiosGuide.PLAY_MISSING_TEXT},
                {"CORE_WAITING_BIOS_TEXT", BiosGuide.CORE_WAITING_BIOS_TEXT}}) {
            check(pair[0] + " same AetherSX2 file works",
                has(pair[1], "same BIOS file") && has(pair[1], "AetherSX2"),
                pair[0]);
            check(pair[0] + " any name, no hash/size check",
                has(pair[1], ".bin") && has(pair[1], ".rom")
                    && has(pair[1], ".img")
                    && has(pair[1], "not checked by hash or size"), pair[0]);
        }
        // Folder guidance is general, never a claimed exact path.
        check("guide folder guidance general",
            has(BiosGuide.GUIDE_TEXT, "bios folder you chose in AetherSX2")
                && has(BiosGuide.GUIDE_TEXT, "Android/data/.../bios")
                && has(BiosGuide.GUIDE_TEXT, "exact folder depends"),
            "general folder wording, ellipsis path only");
        check("guide has Download fallback",
            has(BiosGuide.GUIDE_TEXT, "Download folder"), "fallback copy step");
        check("guide SAF-only promise",
            has(BiosGuide.GUIDE_TEXT, "never reads")
                && has(BiosGuide.GUIDE_TEXT, "you pick the file"),
            "no automatic reading of another app's folder");
        check("guide no bundle/download",
            has(BiosGuide.GUIDE_TEXT, "No BIOS is bundled or downloaded"),
            "honest sourcing");
        check("play missing title",
            "BIOS missing".equals(BiosGuide.PLAY_MISSING_TITLE),
            BiosGuide.PLAY_MISSING_TITLE);

        // Any file name accepted; only empty names refused.
        for (String name : new String[]{"scph10000.bin", "bios.rom",
                "ps2.img", "BIOS.BIN", "my bios file", "noextension",
                "weird.name.with.dots.dat"})
            check("accepted name " + name, BiosGuide.isAcceptedName(name), name);
        check("empty name refused", !BiosGuide.isAcceptedName("")
            && !BiosGuide.isAcceptedName("   ")
            && !BiosGuide.isAcceptedName(null), "empty/null refused");

        // Stored-name sanitiser keeps name+extension recognisable.
        check("safe keeps bin",
            "scph10000.bin".equals(BiosGuide.safeStoredName("scph10000.bin")),
            BiosGuide.safeStoredName("scph10000.bin"));
        check("safe strips path",
            "bios.rom".equals(BiosGuide.safeStoredName("/storage/bios/bios.rom")),
            BiosGuide.safeStoredName("/storage/bios/bios.rom"));
        check("safe replaces spaces",
            "my_bios.img".equals(BiosGuide.safeStoredName("my bios.img")),
            BiosGuide.safeStoredName("my bios.img"));
        check("safe empty fallback",
            "bios.bin".equals(BiosGuide.safeStoredName(""))
                && "bios.bin".equals(BiosGuide.safeStoredName(null))
                && "bios.bin".equals(BiosGuide.safeStoredName("...")),
            "bios.bin fallback");
        check("safe dotdot not traversal",
            !"..".equals(BiosGuide.safeStoredName(".."))
                && !BiosGuide.safeStoredName("../evil.bin").contains("/"),
            BiosGuide.safeStoredName("../evil.bin"));
        String longName = "a".repeat(200) + ".bin";
        check("safe caps length keeps ext",
            BiosGuide.safeStoredName(longName).length() <= 120
                && BiosGuide.safeStoredName(longName).endsWith(".bin"),
            "len=" + BiosGuide.safeStoredName(longName).length());

        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
