import id.satirr.tekken5native.BuildIntegrity;
import java.util.Arrays;
import java.util.Collections;

/**
 * Host test: v0.21/v0.22 build-integrity classes + Nice Try countdown.
 * Three classes (user correction 2 Jan 2027): official Satirr Dev
 * build (no screen), honest unofficial source build/fork with its
 * own package name (labelled, never delayed), and the official
 * package name signed by another key = impersonating (Nice Try +
 * 30-second countdown on Play). Drives the pure logic only; real
 * certificate reading, touch, Back, and the external URL intent
 * are phone-only and stay unproven here.
 */
public class BuildIntegrityTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }

    static final String OFFICIAL_FP =
        "e16b76e39c66f18ae82ef85e18ff7767752e651302e032e40205a6176dc3c557";
    static final String OTHER_FP =
        "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";
    static final String OFFICIAL_PKG = "id.satirr.tekken5native";

    public static void main(String[] args) {
        // Constants are exactly the official identity.
        check("official package constant",
            OFFICIAL_PKG.equals(BuildIntegrity.OFFICIAL_PACKAGE));
        check("official fingerprint constant",
            OFFICIAL_FP.equals(BuildIntegrity.OFFICIAL_SIGNING_SHA256));

        // Class A: official fingerprint + official package =
        // official, no label, no countdown, Play direct.
        check("official = OFFICIAL", BuildIntegrity.classify(
            OFFICIAL_PKG, OFFICIAL_FP) == BuildIntegrity.Kind.OFFICIAL);
        check("official needs no countdown",
            !BuildIntegrity.requiresCountdown(
                BuildIntegrity.Kind.OFFICIAL));
        check("official has no unofficial label",
            BuildIntegrity.unofficialLabel(
                BuildIntegrity.Kind.OFFICIAL).isEmpty());
        // Fingerprint formatting (colons / uppercase) still matches.
        check("colon uppercase fingerprint = OFFICIAL",
            BuildIntegrity.classify(OFFICIAL_PKG,
                "E1:6B:76:E3:9C:66:F1:8A:E8:2E:F8:5E:18:FF:77:67:"
                + "75:2E:65:13:02:E0:32:E4:02:05:A6:17:6D:C3:C5:57")
                == BuildIntegrity.Kind.OFFICIAL);
        // One matching CURRENT signer among several = official.
        check("one current signer matches = OFFICIAL",
            BuildIntegrity.classify(OFFICIAL_PKG,
                Arrays.asList(OTHER_FP, OFFICIAL_FP))
                == BuildIntegrity.Kind.OFFICIAL);

        // Class B: honest source build/fork - different signing
        // AND different package = unofficial, labelled, NO
        // countdown, Play direct. Never accused of piracy.
        check("fork own package+key = UNOFFICIAL",
            BuildIntegrity.classify("com.example.myfork", OTHER_FP)
                == BuildIntegrity.Kind.UNOFFICIAL);
        check("unofficial needs no countdown",
            !BuildIntegrity.requiresCountdown(
                BuildIntegrity.Kind.UNOFFICIAL));
        check("unofficial label exact",
            "Unofficial build".equals(BuildIntegrity.unofficialLabel(
                BuildIntegrity.Kind.UNOFFICIAL)));
        check("unofficial diagnostics label",
            "Unofficial build".equals(
                BuildIntegrity.label(BuildIntegrity.Kind.UNOFFICIAL)));

        // Class C: official package, wrong signer = impersonating
        // (modified/re-signed official APK) = Nice Try + countdown.
        check("official pkg + wrong signer = IMPERSONATING",
            BuildIntegrity.classify(OFFICIAL_PKG, OTHER_FP)
                == BuildIntegrity.Kind.IMPERSONATING);
        check("impersonating requires countdown",
            BuildIntegrity.requiresCountdown(
                BuildIntegrity.Kind.IMPERSONATING));

        // Official signer but different package = unofficial
        // (not official, but no punishment either).
        check("official signer + other package = UNOFFICIAL",
            BuildIntegrity.classify("com.example.myfork", OFFICIAL_FP)
                == BuildIntegrity.Kind.UNOFFICIAL);

        // Both different = unofficial fork, no punishment.
        check("both different = UNOFFICIAL",
            BuildIntegrity.classify("org.fork.tekken", OTHER_FP)
                == BuildIntegrity.Kind.UNOFFICIAL);

        // Null/empty inputs: never crash, never official. Official
        // package + unreadable signer = impersonating (safe);
        // different/absent package = unofficial (when in doubt,
        // never punish).
        check("official pkg + null signer = IMPERSONATING",
            BuildIntegrity.classify(OFFICIAL_PKG, (String) null)
                == BuildIntegrity.Kind.IMPERSONATING);
        check("official pkg + empty signers = IMPERSONATING",
            BuildIntegrity.classify(OFFICIAL_PKG,
                Collections.<String>emptyList())
                == BuildIntegrity.Kind.IMPERSONATING);
        check("official pkg + empty fingerprint = IMPERSONATING",
            BuildIntegrity.classify(OFFICIAL_PKG, "")
                == BuildIntegrity.Kind.IMPERSONATING);
        check("null package + official signer = UNOFFICIAL",
            BuildIntegrity.classify(null, OFFICIAL_FP)
                == BuildIntegrity.Kind.UNOFFICIAL);
        check("null + null = UNOFFICIAL, no crash",
            BuildIntegrity.classify(null, (String) null)
                == BuildIntegrity.Kind.UNOFFICIAL);
        check("empty package = UNOFFICIAL",
            BuildIntegrity.classify("", OTHER_FP)
                == BuildIntegrity.Kind.UNOFFICIAL);

        // Exact Nice Try texts + URL.
        check("title exact", "Nice Try".equals(BuildIntegrity.TITLE));
        check("modified line exact",
            "This application may have been modified by a stranger."
                .equals(BuildIntegrity.LINE_MODIFIED));
        check("beware line exact",
            "Beware, unwanted things may happen here!"
                .equals(BuildIntegrity.LINE_BEWARE));
        check("download line exact",
            "Just download it from the official GitHub repository"
                .equals(BuildIntegrity.LINE_DOWNLOAD));
        check("repo URL exact",
            "https://github.com/satirrdev/tekken5-native"
                .equals(BuildIntegrity.REPO_URL));
        check("countdown is 30 s",
            BuildIntegrity.COUNTDOWN_SECONDS == 30);
        check("countdown text 30",
            "Wait 30 seconds to continue to the game"
                .equals(BuildIntegrity.countdownText(30)));
        check("countdown text 1",
            "Wait 1 second to continue to the game"
                .equals(BuildIntegrity.countdownText(1)));

        // Countdown state machine: 30 -> 0 by deadline.
        BuildIntegrity.Countdown c = new BuildIntegrity.Countdown();
        long t0 = 1_000_000L;
        c.start(t0);
        check("starts at 30", c.remainingSeconds(t0) == 30);
        check("locked at start", c.isLocked(t0));
        check("29 after 1 s", c.remainingSeconds(t0 + 1000) == 29);
        check("still 29 at 1.5 s (ceiling)",
            c.remainingSeconds(t0 + 1500) == 29);
        check("15 halfway", c.remainingSeconds(t0 + 15000) == 15);
        check("1 in last second", c.remainingSeconds(t0 + 29500) == 1);
        check("locked at 29.999 s", c.isLocked(t0 + 29999));
        check("0 at deadline", c.remainingSeconds(t0 + 30000) == 0);
        check("unlocked at deadline", !c.isLocked(t0 + 30000));

        // Tap and Back never skip, at any point.
        check("tap does not skip at 0 s", !c.onTap(t0));
        check("back does not skip at 0 s", !c.onBack(t0));
        check("tap does not skip at 29 s", !c.onTap(t0 + 29000));
        check("back does not skip at 29 s", !c.onBack(t0 + 29000));
        check("still locked after tap/back", c.isLocked(t0 + 29000));

        // Boot fires exactly once, only at/after the deadline.
        check("no fire before deadline", !c.tryFire(t0 + 29999));
        check("fires at deadline", c.tryFire(t0 + 30000));
        check("no double fire", !c.tryFire(t0 + 30000));
        check("no fire later either", !c.tryFire(t0 + 60000));

        // Recreate/Home-return/URL-return resume from the saved
        // deadline instead of restarting: 12 s served, recreate,
        // 18 s remain (not 30).
        BuildIntegrity.Countdown c2 = new BuildIntegrity.Countdown();
        c2.start(t0);
        long savedDeadline = c2.deadlineElapsedMs();
        BuildIntegrity.Countdown restored =
            new BuildIntegrity.Countdown();
        restored.restore(savedDeadline, t0 + 12000);
        check("recreate resumes with 18 left",
            restored.remainingSeconds(t0 + 12000) == 18);
        check("recreate keeps same deadline",
            restored.deadlineElapsedMs() == savedDeadline);
        check("restored still locked", restored.isLocked(t0 + 12000));
        check("restored fires at original deadline",
            restored.tryFire(t0 + 30000));

        // Deadline already passed while away (browser/Home):
        // fires immediately on return, once.
        BuildIntegrity.Countdown c3 = new BuildIntegrity.Countdown();
        c3.restore(t0 + 30000, t0 + 45000);
        check("passed deadline = 0 left",
            c3.remainingSeconds(t0 + 45000) == 0);
        check("passed deadline fires on return",
            c3.tryFire(t0 + 45000));
        check("passed deadline fires once", !c3.tryFire(t0 + 45001));

        // Stale deadline far in the future (e.g. saved before a
        // reboot): clamped to one full countdown, never more.
        BuildIntegrity.Countdown c4 = new BuildIntegrity.Countdown();
        c4.restore(t0 + 3_600_000L, t0);
        check("stale deadline clamped to 30",
            c4.remainingSeconds(t0) == 30);
        check("remaining never exceeds 30",
            BuildIntegrity.remainingSeconds(t0 + 999_000L, t0) == 30);

        // Every Play press in the impersonating class waits again:
        // a fresh countdown after a fired one starts at 30 locked.
        BuildIntegrity.Countdown c5 = new BuildIntegrity.Countdown();
        c5.start(t0);
        check("first play fires", c5.tryFire(t0 + 30000));
        c5.start(t0 + 40000);
        check("next play waits 30 again",
            c5.remainingSeconds(t0 + 40000) == 30
                && c5.isLocked(t0 + 40000));

        // v0.22 Simulate Anti Piracy: exact label, simulation
        // returns to Settings (never boots), Play gate boots,
        // build class untouched, full 30 s still applies.
        check("simulate label exact",
            "Simulate Anti Piracy".equals(
                BuildIntegrity.SIMULATE_LABEL));
        check("simulation returns to settings",
            BuildIntegrity.completionFor(
                BuildIntegrity.NiceTryMode.SIMULATION)
                == BuildIntegrity.Completion.RETURN_TO_SETTINGS);
        check("play gate boots game",
            BuildIntegrity.completionFor(
                BuildIntegrity.NiceTryMode.PLAY_GATE)
                == BuildIntegrity.Completion.BOOT_GAME);
        check("simulation keeps build class",
            !BuildIntegrity.simulationChangesBuildClass());
        BuildIntegrity.Countdown sim =
            new BuildIntegrity.Countdown();
        sim.start(t0);
        check("simulation full 30 locked",
            sim.remainingSeconds(t0) == 30 && sim.isLocked(t0));
        check("simulation tap/back no skip",
            !sim.onTap(t0 + 1000) && !sim.onBack(t0 + 1000)
                && sim.isLocked(t0 + 1000));
        check("simulation finishes exactly once",
            !sim.tryFire(t0 + 29999) && sim.tryFire(t0 + 30000)
                && !sim.tryFire(t0 + 30000));
        // Recreate during simulation resumes remaining time.
        BuildIntegrity.Countdown sim2 =
            new BuildIntegrity.Countdown();
        sim2.start(t0);
        BuildIntegrity.Countdown simRestored =
            new BuildIntegrity.Countdown();
        simRestored.restore(sim2.deadlineElapsedMs(), t0 + 7000);
        check("simulation recreate resumes 23",
            simRestored.remainingSeconds(t0 + 7000) == 23);

        System.out.println("BuildIntegrityTest: " + pass
            + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
