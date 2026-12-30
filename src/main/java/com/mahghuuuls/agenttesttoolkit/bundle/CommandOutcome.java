package com.mahghuuuls.agenttesttoolkit.bundle;

/**
 * The result of dispatching one command.
 *
 * <p>Failure is defined narrowly, as a raised command error and nothing else. A
 * command that runs and affects nothing has <b>succeeded</b>. That distinction is the whole
 * reason this type exists rather than a bare boolean with an ad hoc convention: a bundle that
 * halts because {@code kill} found nothing to kill would make teardown bundles unusable on a
 * second run, which is precisely the repetitive manual work the toolkit exists to remove.
 *
 * <p>The detail is carried so a failure record can say what went wrong. A failure is never
 * reported without enough context to identify it.
 */
public final class CommandOutcome {

    /** A failure tolerated by the toolkit's own table of removal commands, without a declaration. */
    public static final String SOURCE_BUILT_IN = "builtIn";
    /** A failure tolerated because the step declared its key. */
    public static final String SOURCE_DECLARED = "declared";

    private static final CommandOutcome SUCCESS = new CommandOutcome(true, null, null, null);

    private final boolean succeeded;
    private final String detail;
    private final String toleratedKey;
    private final String toleratedSource;
    /** For a failure, the key it failed with, such as a command's translation key; null when none is known. */
    private final String failureKey;
    /** For a tolerated failure, the detail it would have had untolerated, when that says more than its key. */
    private final String toleratedDetail;
    /** The failure as the chat says it, also of a tolerated one; null when nothing said it. */
    private final String failureText;

    private CommandOutcome(boolean succeeded, String detail, String toleratedKey, String toleratedSource) {
        this(succeeded, detail, toleratedKey, toleratedSource, null, null, null);
    }

    private CommandOutcome(boolean succeeded, String detail, String toleratedKey, String toleratedSource,
                           String failureKey, String toleratedDetail, String failureText) {
        this.succeeded = succeeded;
        this.detail = detail;
        this.toleratedKey = toleratedKey;
        this.toleratedSource = toleratedSource;
        this.failureKey = failureKey;
        this.toleratedDetail = toleratedDetail;
        this.failureText = failureText;
    }

    public static CommandOutcome success() {
        return SUCCESS;
    }

    /** Succeeded, with a note worth recording. Used where vanilla raised an error the toolkit
     * deliberately does not treat as failure, so the log still shows what happened. */
    public static CommandOutcome success(String detail) {
        return detail == null || detail.isEmpty() ? SUCCESS : new CommandOutcome(true, detail, null, null);
    }

    /**
     * A failure the toolkit chose not to treat as one, because the command is one of the built-in
     * removals that may match nothing ({@link #SOURCE_BUILT_IN}) or it declared the key
     * ({@link #SOURCE_DECLARED}).
     *
     * <p>Distinct from {@link #success(String)}, which is also used for "handled by another
     * mod": only an outcome made here is a tolerated failure, and only it is recorded as one.
     * Callers ask {@link #getToleratedKey()} rather than reading the note, so the decision is
     * made once, by the classifier.
     */
    public static CommandOutcome tolerated(String key, String note, String source) {
        return tolerated(key, note, source, null);
    }

    /**
     * The same, with what the failure would have said had it not been tolerated.
     *
     * @param failureDetail the untolerated failure's detail; kept only when it says more than the key
     */
    public static CommandOutcome tolerated(String key, String note, String source, String failureDetail) {
        if (key == null || key.isEmpty()) {
            // A tolerated outcome without its key would record nothing a reader could use,
            // and would quietly become an ordinary success with a note.
            throw new IllegalArgumentException("a tolerated outcome must name its key");
        }
        if (!SOURCE_BUILT_IN.equals(source) && !SOURCE_DECLARED.equals(source)) {
            // The records count the two apart; an outcome that is neither would be counted as neither.
            throw new IllegalArgumentException("a tolerated outcome is built in or declared: " + source);
        }
        return new CommandOutcome(true, note, key, source, null, key.equals(failureDetail) ? null : failureDetail,
                null);
    }

    public static CommandOutcome failure(String detail) {
        return new CommandOutcome(false, detail, null, null);
    }

    /**
     * A failure with the key it failed with, kept as data so a reader of the run need not take
     * the key back out of the detail's words.
     *
     * @param key the failure's key, such as the command's translation key; null when none is known
     */
    public static CommandOutcome failure(String detail, String key) {
        return new CommandOutcome(false, detail, null, null, key, null, null);
    }

    /** The same outcome with the failure's text; a plain success, which has none, stays as it is. */
    public CommandOutcome withText(String text) {
        return text == null || succeeded && toleratedKey == null ? this
                : new CommandOutcome(succeeded, detail, toleratedKey, toleratedSource, failureKey, toleratedDetail, text);
    }

    public boolean succeeded() {
        return succeeded;
    }

    /** @return the key of the failure that was tolerated, or null when this was not one. */
    public String getToleratedKey() {
        return toleratedKey;
    }

    /** @return {@link #SOURCE_BUILT_IN} or {@link #SOURCE_DECLARED} for a tolerated failure; null otherwise. */
    public String getToleratedSource() {
        return toleratedSource;
    }

    /** @return what a tolerated failure would have said, when that is more than its key; null otherwise. */
    public String getToleratedDetail() {
        return toleratedDetail;
    }

    /** @return the key a failure failed with; null for a success, a tolerated failure, or a failure without one. */
    public String getFailureKey() {
        return failureKey;
    }

    /**
     * @return the failure as a person reads it in the chat, its values filled in, also of a tolerated
     *         one; null when nothing said it. In the game's language, so never what a decision rests on
     */
    public String getFailureText() {
        return failureText;
    }

    /** @return why it failed, or a note about a tolerated error; null when there is nothing to say. */
    public String getDetail() {
        return detail;
    }

    @Override
    public String toString() {
        return (succeeded ? "success" : "failure") + (detail == null ? "" : ": " + detail);
    }
}
