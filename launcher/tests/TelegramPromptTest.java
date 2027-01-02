import id.satirr.tekken5native.TelegramPrompt;

/**
 * Host test: v0.20 Telegram prompt persistence + input classes.
 * Drives the pure state machine the dialog is built on: checkbox
 * tap (exactly one toggle per tap), OK, Skip for Now, relaunch
 * with the persisted value, and the upgrade case (key absent).
 * This proves the logic only; real Android touch delivery and
 * the external intent are phone-only and stay unproven here.
 */
public class TelegramPromptTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) {
        // Fresh install / upgrade from v0.19: key absent -> false
        // -> dialog shows on launcher open.
        check("fresh/upgrade shows", TelegramPrompt.shouldShow(false, false));
        // Persisted "don't show" suppresses every later open.
        check("persisted dont-show hides",
            !TelegramPrompt.shouldShow(true, false));
        // Already handled this session (rotate/recreate, return
        // from external app) never re-shows within the session.
        check("handled this session hides",
            !TelegramPrompt.shouldShow(false, true));
        check("handled + persisted hides",
            !TelegramPrompt.shouldShow(true, true));

        // Checkbox: one tap changes it exactly once (a double
        // delivered event would land back on the start value).
        TelegramPrompt.Session s = new TelegramPrompt.Session(false);
        check("starts unticked", !s.isChecked());
        s.tapCheckbox();
        check("one tap ticks once", s.isChecked());
        s.tapCheckbox();
        check("second tap unticks", !s.isChecked());
        s.tapCheckbox();
        check("third tap ticks again", s.isChecked());

        // Ticked + OK: persists true, opens the channel, and the
        // next launcher open does not show the dialog.
        boolean persisted = s.pressOk();
        check("ticked+OK persists true", persisted);
        check("OK opens channel", s.shouldOpenChannel());
        check("OK dismisses", s.isDismissed());
        check("relaunch after ticked+OK hides",
            !TelegramPrompt.shouldShow(persisted, false));
        // Taps after dismissal cannot flip the stored choice.
        s.tapCheckbox();
        check("tap after dismiss is inert", s.isChecked());

        // Ticked + Skip for Now: persists true, opens nothing,
        // next open hides.
        TelegramPrompt.Session skipTicked =
            new TelegramPrompt.Session(false);
        skipTicked.tapCheckbox();
        persisted = skipTicked.pressSkip();
        check("ticked+Skip persists true", persisted);
        check("Skip opens nothing", !skipTicked.shouldOpenChannel());
        check("relaunch after ticked+Skip hides",
            !TelegramPrompt.shouldShow(persisted, false));

        // Unticked + OK: persists false, opens the channel, and
        // the dialog shows again on the next launcher open.
        TelegramPrompt.Session okUnticked =
            new TelegramPrompt.Session(false);
        persisted = okUnticked.pressOk();
        check("unticked+OK persists false", !persisted);
        check("unticked OK still opens channel",
            okUnticked.shouldOpenChannel());
        check("relaunch after unticked+OK shows again",
            TelegramPrompt.shouldShow(persisted, false));

        // Unticked + Skip: persists false, next open shows again.
        TelegramPrompt.Session skipUnticked =
            new TelegramPrompt.Session(false);
        persisted = skipUnticked.pressSkip();
        check("unticked+Skip persists false", !persisted);
        check("relaunch after unticked+Skip shows again",
            TelegramPrompt.shouldShow(persisted, false));

        // Tick then untick before dismissing = unticked: the
        // final checkbox state is what persists.
        TelegramPrompt.Session undone = new TelegramPrompt.Session(false);
        undone.tapCheckbox();
        undone.tapCheckbox();
        persisted = undone.pressSkip();
        check("tick-undone persists false", !persisted);
        check("relaunch after tick-undone shows again",
            TelegramPrompt.shouldShow(persisted, false));

        // Recreate while showing restores the ticked state.
        TelegramPrompt.Session restored = new TelegramPrompt.Session(true);
        check("restored ticked state kept", restored.isChecked());
        check("restored ticked+OK persists true", restored.pressOk());

        // Exact user-facing strings and destinations.
        check("message exact", TelegramPrompt.MESSAGE.equals(
            "Follow our Telegram channel to get latest update!"));
        check("checkbox label exact",
            TelegramPrompt.CHECKBOX_LABEL.equals("Don't show this again"));
        check("skip label exact",
            TelegramPrompt.SKIP_LABEL.equals("Skip for Now"));
        check("telegram url exact", TelegramPrompt.TELEGRAM_URL.equals(
            "https://t.me/neweraports"));
        check("github url exact", TelegramPrompt.GITHUB_URL.equals(
            "https://github.com/satirrdev/tekken5-native"));

        System.out.println("TelegramPromptTest: " + pass + " pass, "
            + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
