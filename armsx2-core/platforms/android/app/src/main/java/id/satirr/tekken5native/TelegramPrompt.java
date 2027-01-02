package id.satirr.tekken5native;

/**
 * v0.20: "Follow our Telegram channel" prompt shown when the
 * launcher opens. Pure logic (no Android imports) so the
 * persistence rules are host-tested in CI
 * (launcher/tests/TelegramPromptTest.java); MainActivity only
 * renders the dialog and reads/writes the one preference key.
 *
 * Rules (user instruction 2 Jan 2027):
 *  - The dialog shows on launcher open unless the user has
 *    previously ticked "Don't show this again" and dismissed it
 *    with either button (OK or Skip for Now).
 *  - Unticked + either button = the dialog shows again on the
 *    next launcher open.
 *  - OK opens the Telegram channel externally; Skip for Now only
 *    closes. Both buttons apply the checkbox state the same way.
 *  - One tap on the checkbox changes it exactly once. The real
 *    dialog uses a stock Android CheckBox with no extra click
 *    listener, so a tap can never be delivered twice; this class
 *    models that single toggle for the host test.
 *  - Upgrade safety: the key is new in v0.20 and absent in every
 *    older install, so an upgraded install simply shows the
 *    dialog once; no existing preference is read differently or
 *    rewritten.
 */
public final class TelegramPrompt {
    private TelegramPrompt() {}

    /** Telegram channel opened by OK and by the home-screen logo. */
    public static final String TELEGRAM_URL = "https://t.me/neweraports";
    /** Project repository opened by the home-screen GitHub logo. */
    public static final String GITHUB_URL =
        "https://github.com/satirrdev/tekken5-native";
    /** SharedPreferences key ("settings" file, same as the rest). */
    public static final String PREF_DONT_SHOW =
        "telegram_prompt_dont_show";

    public static final String MESSAGE =
        "Follow our Telegram channel to get latest update!";
    public static final String CHECKBOX_LABEL = "Don't show this again";
    public static final String OK_LABEL = "OK";
    public static final String SKIP_LABEL = "Skip for Now";

    /**
     * Whether the dialog shows on this launcher open.
     * {@code dontShowPersisted} is the stored preference, defaulting
     * to false when absent (fresh install and every upgrade from
     * v0.19 or older). {@code handledThisSession} is true when the
     * dialog was already dismissed in this activity instance (or
     * restored after a recreate), so a rotate/recreate or a return
     * from the external Telegram/browser app never re-shows it
     * within the same session.
     */
    public static boolean shouldShow(boolean dontShowPersisted,
                                     boolean handledThisSession) {
        return !dontShowPersisted && !handledThisSession;
    }

    /**
     * The value to persist when either button dismisses the
     * dialog: exactly the checkbox state at dismissal. Ticked
     * persists true (never show again); unticked persists false
     * (show again next open), which also correctly overwrites a
     * tick that was undone before pressing a button.
     */
    public static boolean persistOnDismiss(boolean checked) {
        return checked;
    }

    /**
     * Minimal state machine mirroring one dialog showing, used by
     * the host test to drive the input classes end to end: tap the
     * checkbox (one tap = one toggle), press OK, press Skip, and
     * relaunch with the persisted value.
     */
    public static final class Session {
        private boolean checked;
        private boolean dismissed;
        private boolean openChannel;

        public Session(boolean initiallyChecked) {
            this.checked = initiallyChecked;
        }

        /** One physical tap on the checkbox: toggles exactly once. */
        public void tapCheckbox() {
            if (!dismissed) checked = !checked;
        }

        public boolean isChecked() { return checked; }
        public boolean isDismissed() { return dismissed; }
        /** True when dismissal must open the Telegram channel. */
        public boolean shouldOpenChannel() { return openChannel; }

        /** OK button: persist the checkbox, open the channel. */
        public boolean pressOk() {
            dismissed = true;
            openChannel = true;
            return persistOnDismiss(checked);
        }

        /** Skip for Now button: persist the checkbox, only close. */
        public boolean pressSkip() {
            dismissed = true;
            openChannel = false;
            return persistOnDismiss(checked);
        }
    }
}
