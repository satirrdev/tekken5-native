import id.satirr.tekken5native.Cheats;
import java.util.List;

/** Host test: PNACH parse/toggle/filename (v0.13 Cheats menu). */
public class CheatsTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) {
        String text = "gametitle=Tekken 5\n"
            + "\n"
            + "[Infinite Health]\n"
            + "author=Someone\n"
            + "patch=1,EE,00100000,extended,00000001\n"
            + "//patch=1,EE,00100004,extended,00000002\n"
            + "\n"
            + "[Infinite Time]\n"
            + "// patch=1,EE,00200000,extended,00000003\n";
        List<Cheats.Section> secs = Cheats.parse(text);
        check("two sections", secs.size() == 2);
        check("health lines", secs.get(0).patchLines == 2
            && secs.get(0).activeLines == 1 && secs.get(0).linesActive());
        check("time commented", secs.get(1).patchLines == 1
            && !secs.get(1).linesActive());

        String off = Cheats.setSectionEnabled(text, "Infinite Health", false);
        check("off comments active line",
            off.contains("//patch=1,EE,00100000")
            && !Cheats.parse(off).get(0).linesActive());
        check("off leaves other section",
            off.contains("// patch=1,EE,00200000"));
        String on = Cheats.setSectionEnabled(off, "Infinite Health", true);
        check("on uncomments all lines",
            Cheats.parse(on).get(0).activeLines == 2);
        String timeOn = Cheats.setSectionEnabled(text, "Infinite Time", true);
        check("on handles '// patch='",
            timeOn.contains("patch=1,EE,00200000")
            && Cheats.parse(timeOn).get(1).linesActive());

        String unlabelled = "patch=1,EE,00300000,extended,00000004\n"
            + "[Named]\npatch=1,EE,00300004,extended,00000005\n";
        List<Cheats.Section> u = Cheats.parse(unlabelled);
        check("unlabelled group", u.size() == 2
            && u.get(0).name.equals("Unlabelled"));
        String uOff = Cheats.setSectionEnabled(unlabelled, "Unlabelled", false);
        check("unlabelled off", uOff.startsWith("//patch=")
            && uOff.contains("\npatch=1,EE,00300004"));

        check("filename prefix", Cheats.cheatFileName("my cheats.pnach")
            .equals("SLUS-21059_my cheats.pnach"));
        check("filename keeps serial", Cheats
            .cheatFileName("SLUS-21059_ABCDEF01.pnach")
            .equals("SLUS-21059_ABCDEF01.pnach"));
        check("filename txt", Cheats.cheatFileName("codes.txt")
            .equals("SLUS-21059_codes.pnach"));
        check("filename other serial visible", Cheats
            .cheatFileName("SCES-53202_12345678.pnach")
            .equals("SLUS-21059_SCES-53202_12345678.pnach"));
        check("empty parse", Cheats.parse("").isEmpty()
            && Cheats.parse(null).isEmpty());

        System.out.println("CheatsTest pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
