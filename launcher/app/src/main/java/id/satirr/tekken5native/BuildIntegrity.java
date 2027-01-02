package id.satirr.tekken5native;

import java.util.Collection;

/**
 * v0.21/v0.22: build-integrity classification (anti credit-theft, NOT
 * anti open-source). Pure logic, no Android imports, so every
 * class is host-tested in CI (launcher/tests/BuildIntegrityTest.java);
 * IntegrityCheck reads the real package name and signing
 * certificate on Android and feeds them in here.
 *
 * This project is GPL-3.0 and its source is public. Building from
 * source, forking, and redistributing with the credits and license
 * intact is legitimate and is never punished here. Three classes:
 *
 *  - OFFICIAL: the official package name signed with the official
 *    Satirr Dev key. No label, no screen, Play starts directly.
 *  - UNOFFICIAL: any other package name (a source build / fork
 *    using its own identity), whatever key signed it. Honest
 *    "Unofficial build" label in About/Diagnostics, Play starts
 *    directly, no countdown. When in doubt (different package),
 *    the build is treated as unofficial, never punished.
 *  - IMPERSONATING: the official package name
 *    (id.satirr.tekken5native) signed by a key that is NOT the
 *    official Satirr Dev key (or whose signer cannot be read).
 *    That is the official APK modified/re-signed while keeping
 *    the official identity - the credit-theft case. The launcher
 *    stays fully usable; only Play shows the "Nice Try" screen
 *    with a 30-second countdown, every Play press.
 *
 * A legitimate fork avoids the third class by using its own
 * package name (and keeping the credits/license). Forks may also
 * replace the two constants below with their own package name and
 * signing-certificate fingerprint so their build is recognised as
 * theirs; it is still labelled "Unofficial build" unless it is
 * the Satirr Dev release, and it is never punished.
 *
 * Honest limit: from inside an APK the app cannot prove whether a
 * fork kept the credits in its source. The practical detection is
 * exactly the impersonation signal above - official package name
 * plus a non-official signer. This is a deterrent against casual
 * credit theft, not an absolute wall: a determined patcher can
 * remove any in-app check. No file name, install source, or
 * installer is ever consulted.
 */
public final class BuildIntegrity {
    private BuildIntegrity() {}

    /**
     * Official package name. Forks: change this (and the
     * applicationId) to your own package name.
     */
    public static final String OFFICIAL_PACKAGE =
        "id.satirr.tekken5native";
    /**
     * SHA-256 fingerprint (lowercase hex, no colons) of the
     * official Satirr Dev signing certificate. Forks: replace
     * with your own certificate fingerprint if you want your
     * build recognised as yours (still "Unofficial build").
     */
    public static final String OFFICIAL_SIGNING_SHA256 =
        "e16b76e39c66f18ae82ef85e18ff7767752e651302e032e40205a6176dc3c557";

    /** Official repository, shown (tappable) on the Nice Try screen. */
    public static final String REPO_URL =
        "https://github.com/satirrdev/tekken5-native";

    // Nice Try screen texts (English, as everywhere in the app).
    public static final String TITLE = "Nice Try";
    public static final String LINE_MODIFIED =
        "This application may have been modified by a stranger.";
    public static final String LINE_BEWARE =
        "Beware, unwanted things may happen here!";
    public static final String LINE_DOWNLOAD =
        "Just download it from the official GitHub repository";
    /** Countdown length for the impersonating class, seconds. */
    public static final int COUNTDOWN_SECONDS = 30;

    /** Settings button label (v0.22): preview the Nice Try screen
     *  on any build, including the official one. Simulation only:
     *  it never changes the build class and never boots the game. */
    public static final String SIMULATE_LABEL = "Simulate Anti Piracy";

    /** Why the Nice Try screen is showing. */
    public enum NiceTryMode { PLAY_GATE, SIMULATION }

    /** What happens when the countdown reaches zero. */
    public enum Completion { BOOT_GAME, RETURN_TO_SETTINGS }

    /**
     * Completion action per mode: the real Play gate boots the
     * game once the wait is served; the Settings simulation
     * returns to Settings/launcher and never boots anything.
     */
    public static Completion completionFor(NiceTryMode mode) {
        return mode == NiceTryMode.SIMULATION
            ? Completion.RETURN_TO_SETTINGS
            : Completion.BOOT_GAME;
    }

    /** Simulation is a preview only; the build class is untouched. */
    public static boolean simulationChangesBuildClass() { return false; }

    public enum Kind { OFFICIAL, UNOFFICIAL, IMPERSONATING }

    /** Normalise a fingerprint: strip colons/spaces, lowercase. */
    public static String normalizeFingerprint(String fp) {
        if (fp == null) return "";
        return fp.replace(":", "").replace(" ", "")
            .trim().toLowerCase(java.util.Locale.US);
    }

    /**
     * Classify a build from its package name and the SHA-256
     * fingerprints of its CURRENT signers (any one current signer
     * matching the official fingerprint exactly counts; past
     * certificates in a rotation history do not). Null/empty
     * inputs never crash and never classify as official: an
     * official package with an unreadable signer is treated as
     * impersonating, a different package is unofficial.
     */
    public static Kind classify(String packageName,
                                Collection<String> signerFingerprints) {
        boolean officialPackage = OFFICIAL_PACKAGE.equals(packageName);
        boolean officialSigner = false;
        if (signerFingerprints != null) {
            for (String fp : signerFingerprints) {
                if (OFFICIAL_SIGNING_SHA256.equals(
                        normalizeFingerprint(fp))) {
                    officialSigner = true;
                    break;
                }
            }
        }
        if (officialPackage && officialSigner) return Kind.OFFICIAL;
        if (officialPackage) return Kind.IMPERSONATING;
        return Kind.UNOFFICIAL;
    }

    /** Single-signer convenience overload (host tests, diagnostics). */
    public static Kind classify(String packageName, String signerFingerprint) {
        java.util.List<String> one = new java.util.ArrayList<>();
        if (signerFingerprint != null) one.add(signerFingerprint);
        return classify(packageName, one);
    }

    /** Only the impersonating class ever sees the countdown. */
    public static boolean requiresCountdown(Kind kind) {
        return kind == Kind.IMPERSONATING;
    }

    /** Short honest label for About/Diagnostics/launcher. */
    public static String label(Kind kind) {
        switch (kind) {
            case OFFICIAL: return "Official build";
            case IMPERSONATING:
                return "Unofficial build (official package name, "
                    + "not signed by Satirr Dev)";
            default: return "Unofficial build";
        }
    }

    /**
     * Label shown on the launcher home / About. The official
     * build shows nothing; every other build is honestly labelled
     * "Unofficial build" (never accused of piracy).
     */
    public static String unofficialLabel(Kind kind) {
        return kind == Kind.OFFICIAL ? "" : "Unofficial build";
    }

    /** Countdown line, e.g. "Wait 30 seconds to continue to the game". */
    public static String countdownText(int secondsLeft) {
        if (secondsLeft < 0) secondsLeft = 0;
        return "Wait " + secondsLeft
            + (secondsLeft == 1 ? " second" : " seconds")
            + " to continue to the game";
    }

    /**
     * Whole seconds left until {@code deadlineElapsedMs} at
     * {@code nowElapsedMs} (both SystemClock.elapsedRealtime()
     * based, so wall-clock changes cannot shorten the wait).
     * Ceiling division: 30 at the start, 1 during the last
     * second, 0 only once the deadline is reached. Clamped to
     * [0, COUNTDOWN_SECONDS] so a stale/restored deadline can
     * never demand more than the full countdown.
     */
    public static int remainingSeconds(long deadlineElapsedMs,
                                       long nowElapsedMs) {
        long leftMs = deadlineElapsedMs - nowElapsedMs;
        if (leftMs <= 0) return 0;
        long secs = (leftMs + 999) / 1000;
        if (secs > COUNTDOWN_SECONDS) secs = COUNTDOWN_SECONDS;
        return (int) secs;
    }

    /**
     * Countdown state machine for one Play press in the
     * impersonating class. The deadline is absolute
     * (elapsedRealtime), so recreating the activity, pressing
     * Home and returning, or opening the repository URL in a
     * browser and coming back all resume from the same deadline
     * instead of restarting or skipping. Taps and Back never
     * skip. {@link #tryFire} returns true exactly once, at or
     * after the deadline, so the game boots once and only once.
     * If the whole process dies and the saved state is lost, the
     * next Play simply starts a fresh countdown.
     */
    public static final class Countdown {
        private long deadlineElapsedMs;
        private boolean started;
        private boolean fired;

        /** Start a fresh 30-second countdown at {@code nowElapsedMs}. */
        public void start(long nowElapsedMs) {
            deadlineElapsedMs = nowElapsedMs + COUNTDOWN_SECONDS * 1000L;
            started = true;
            fired = false;
        }

        /**
         * Restore a countdown saved across an activity recreate.
         * A deadline further out than the full countdown (stale
         * state, e.g. from before a reboot when elapsedRealtime
         * restarted) is clamped to a fresh full countdown from
         * {@code nowElapsedMs}; a deadline already reached stays
         * reached (the wait was served).
         */
        public void restore(long savedDeadlineElapsedMs, long nowElapsedMs) {
            started = true;
            fired = false;
            if (savedDeadlineElapsedMs - nowElapsedMs
                    > COUNTDOWN_SECONDS * 1000L) {
                deadlineElapsedMs =
                    nowElapsedMs + COUNTDOWN_SECONDS * 1000L;
            } else {
                deadlineElapsedMs = savedDeadlineElapsedMs;
            }
        }

        public boolean isStarted() { return started; }
        public long deadlineElapsedMs() { return deadlineElapsedMs; }

        public int remainingSeconds(long nowElapsedMs) {
            if (!started) return COUNTDOWN_SECONDS;
            return BuildIntegrity.remainingSeconds(
                deadlineElapsedMs, nowElapsedMs);
        }

        /** Play stays locked until the deadline is reached. */
        public boolean isLocked(long nowElapsedMs) {
            return started && !fired && nowElapsedMs < deadlineElapsedMs;
        }

        /** A tap on the screen never skips. Returns false always. */
        public boolean onTap(long nowElapsedMs) { return false; }

        /** Back never skips (the screen simply stays). */
        public boolean onBack(long nowElapsedMs) { return false; }

        /**
         * Fire the boot exactly once: true only on the first call
         * at or after the deadline, false before it and on every
         * later call (no double boot).
         */
        public boolean tryFire(long nowElapsedMs) {
            if (!started || fired || nowElapsedMs < deadlineElapsedMs)
                return false;
            fired = true;
            return true;
        }

        public boolean hasFired() { return fired; }
    }
}
