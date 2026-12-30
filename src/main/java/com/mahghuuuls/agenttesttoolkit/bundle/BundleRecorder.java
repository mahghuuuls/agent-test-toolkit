package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.FailureText;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

/**
 * Writes the execution boundary, step, wait and failure records.
 *
 * <p>Separated from {@link BundleExecution} so the state machine holds no opinion about
 * logging, and so every record shape this feature emits sits in one readable place.
 *
 * <p>The boundaries are the reason bundles are worth logging at all. An agent reading
 * {@code latest.log} needs to know which observed events happened because a bundle ran and
 * which came from the manual test that followed; without a start and an end, setup effects and
 * test effects are indistinguishable.
 */
public final class BundleRecorder implements BundleExecution.Listener {

    /** Said for a player whose client gave no word, and before anything knows the clients' screens. */
    public static final String UNKNOWN_SCREEN = "unknown";
    /** A client's word for no open screen; anything else it says is a screen's class. */
    public static final String NO_SCREEN = "none";

    private static java.util.function.Function<java.util.UUID, String> openScreens = player -> UNKNOWN_SCREEN;

    /** What tells the screen a player's client has open: its class, {@code none} or {@code unknown}. */
    public static void setOpenScreens(java.util.function.Function<java.util.UUID, String> source) {
        openScreens = source;
    }

    private static java.util.function.LongFunction<Boolean> landAsleep = lastTicks -> null;

    /**
     * What tells whether land held or watched slept during a run of this many ticks: null when none was.
     */
    public static void setLandAsleep(java.util.function.LongFunction<Boolean> source) {
        landAsleep = source;
    }

    /**
     * The screen a run leaves open on its operator's client; null for a run that acts as no player.
     * What the client last said, so the run's end waits for nobody.
     */
    private static String openScreen(BundleExecution execution) {
        return execution.getOperator() == null ? null : openScreens.apply(execution.getOperator());
    }

    /**
     * {@code inbox=server} on the boundaries of a run the server inbox started, or null for any
     * other run. Both inboxes record {@code channel=inbox}, so a request id alone does not say
     * which inbox's folder holds the request. A command inbox run always acts as the player who
     * opened it; a run on the inbox channel that acts as no player came from the server inbox.
     */
    static String serverInbox(BundleExecution execution) {
        RunOrigin origin = execution.getOrigin();
        return origin != null && RunOrigin.INBOX.equals(origin.getChannel()) && execution.getOperator() == null
                ? "server" : null;
    }

    /** Written when the run is accepted, before the first command dispatches. */
    public static void recordStart(BundleExecution execution) {
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.BUNDLE_START), execution.getContext());
        SessionStamp.apply(record);
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        record.add("commands", execution.getTotal());
        // Said on both boundaries, so a reader knows whether to look for the run's chat at all.
        record.add("quiet", execution.isQuiet());
        RunOrigin origin = execution.getOrigin();
        if (origin != null) {
            // Who started it and how, so a run's authority is in the evidence rather than
            // inferred from whether it worked.
            record.add("caller", origin.getCaller());
            record.add("channel", origin.getChannel());
            record.add("permissionLevel", origin.getPermissionLevel());
            if (origin.getRequestId() != null) {
                record.add("requestId", origin.getRequestId());
            }
            record.add("inbox", serverInbox(execution));
        }
        // Written during the caller's dispatch, when the tap belongs to whoever is running,
        // which for a nested bundle is the parent. Swapped for the span of this one write so
        // the start record reaches exactly this execution's sink and no other.
        writeAs(execution, record);
    }

    @Override
    public void onCommandStarting(BundleExecution execution, int index, String command,
                                  int dueTick, int elapsedTicks) {
        if (!execution.isTraced()) {
            return;
        }
        // Both ticks are counted from submission, the same clock durationTicks uses, so a
        // reader can subtract them. The stamped worldTick gives the absolute moment. When
        // elapsedTicks exceeds dueTick the scheduler ran late, which is itself worth seeing.
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.BUNDLE_STEP), execution.getContext());
        SessionStamp.apply(record);
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        record.add("index", index);
        record.add("command", command);
        record.add("dueTick", dueTick);
        record.add("elapsedTicks", elapsedTicks);
        ToolkitLog.write(record);
    }

    @Override
    public void onWaitEnded(BundleExecution execution, int index, String command,
                            WaitCondition condition, BundleExecution.WaitOutcome outcome,
                            String reason, int waitedTicks, int timeoutTicks) {
        recordAwait(execution.getContext(), execution.getBundleName(), execution.getHash(),
                index, command, condition, outcomeName(outcome), reason, waitedTicks,
                timeoutTicks);
    }

    /**
     * Writes the record that ends a wait, inside or outside a bundle.
     *
     * <p>Shared with the wait commands so a wait typed by the operator, which has no
     * execution to park, produces the same record shape as one inside a bundle. The bundle
     * fields are simply absent in that case rather than filled with a placeholder.
     *
     * @param outcome  {@code satisfied}, {@code timedOut}, {@code cancelled}, {@code failed},
     *                 or {@code pending} for a single check outside a bundle that found nothing
     *                 ready
     * @param reason   null unless cancelled; for {@code failed}, the failure key, written as
     *                 {@code key} since it is a key and not a reason word
     */
    public static void recordAwait(RecordContext.Snapshot context, String bundle, String hash,
                                   int index, String command, WaitCondition condition,
                                   String outcome, String reason, int waitedTicks,
                                   int timeoutTicks) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.AWAIT), context);
        SessionStamp.apply(record);
        if (bundle != null) {
            record.add("bundle", bundle);
            record.add("hash", hash);
            record.add("index", index);
        }
        record.add("command", command);
        record.add("condition", condition.kind());
        record.add("outcome", outcome);
        if (reason != null) {
            record.add("failed".equals(outcome) ? "key" : "reason", reason);
        }
        record.add("waitedTicks", waitedTicks);
        record.add("timeoutTicks", timeoutTicks);
        condition.describe(record);
        if ("timedOut".equals(outcome)) {
            condition.describeTimeout(record);
        }
        ToolkitLog.write(record);
    }

    private static String outcomeName(BundleExecution.WaitOutcome outcome) {
        switch (outcome) {
            case SATISFIED:
                return "satisfied";
            case TIMED_OUT:
                return "timedOut";
            case FAILED:
                return "failed";
            default:
                return "cancelled";
        }
    }

    /**
     * Makes a tolerated step visible. Without it a step whose selector matched nothing reads
     * exactly like one that ran and printed nothing, which an agent scoring a check from the
     * log cannot tell apart.
     */
    @Override
    public void onCommandTolerated(BundleExecution execution, int index, String command,
                                   String key, String source, String detail, String failureText) {
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.TOLERATED), execution.getContext());
        SessionStamp.apply(record);
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        record.add("index", index);
        record.add("command", command);
        record.add("key", key);
        // Built in or declared, so a reader can tell a removal that found nothing from a
        // failure the author said to expect.
        record.add("source", source);
        // Why it failed, such as the reason a client step was refused: the key alone does not say.
        record.add("detail", detail);
        record.add("failureText", FailureText.orDetail(failureText, detail != null ? detail : key));
        ToolkitLog.write(record);
    }

    /**
     * A step that had to fail is a check, so it is written as one, and a result file lists it
     * among its assertions. The real failure's key and detail stay in the record either way.
     */
    @Override
    public void onExpectedFailure(BundleExecution execution, int index, String command, ExpectedFailure expected,
                                  boolean met, boolean failed, String key, String detail, String failureText) {
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.ASSERT), execution.getContext());
        SessionStamp.apply(record);
        record.add("predicate", "command.failure");
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        record.add("index", index);
        record.add("command", command);
        record.add("by", expected.getBy());
        record.add("expected", expected.getText());
        record.add("observed", failed ? "failed" : "succeeded");
        record.add("key", key);
        record.add(failed ? "detail" : "note", detail);
        record.add("failureText", failed ? FailureText.orDetail(failureText, detail) : null);
        record.add("outcome", met ? "pass" : "fail");
        ToolkitLog.write(record);
    }

    @Override
    public void onCommandFailed(BundleExecution execution, int index, String command,
                                String detail) {
        onCommandFailed(execution, index, command, detail, null);
    }

    @Override
    public void onCommandFailed(BundleExecution execution, int index, String command,
                                String detail, String failureText) {
        // The bundle, the command text, and the position must all be identifiable from the
        // record alone. A bundle can contain the same command twice, so the index is not
        // redundant with the text.
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.ERROR), execution.getContext());
        SessionStamp.apply(record);
        record.add("message", "Bundle command failed");
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        record.add("index", index);
        record.add("command", command);
        record.add("detail", detail);
        record.add("failureText", FailureText.orDetail(failureText, detail));
        ToolkitLog.write(record);
    }

    /**
     * Reports a bundle abandoned because the server stopped.
     *
     * <p>In-flight executions are discarded on shutdown. Doing so silently would leave a
     * {@code BUNDLE_START} with no matching end, which is exactly the unpaired boundary the
     * empty-bundle case was fixed to avoid, and an agent reading the log would be left
     * wondering whether the bundle hung.
     */
    public static void recordDiscarded(BundleExecution execution) {
        // Runs from the server-stopping handler, outside any tick, so no tap is set. Every
        // record here is routed to the execution's own sink explicitly, or a result file
        // would end without its end record.
        ToolkitLog.Tap previous = ToolkitLog.getTap();
        ToolkitLog.setTap(execution.getSink());
        try {
            execution.abandonWait(new BundleRecorder());
            LogRecord record = RecordContext.stamp(
                    LogRecord.of(EventType.BUNDLE_END), execution.getContext());
            SessionStamp.apply(record);
            record.add("bundle", execution.getBundleName());
            record.add("hash", execution.getHash());
            record.add("executed", execution.getExecuted());
            record.add("failed", execution.getFailed());
            record.add("tolerated", execution.getTolerated());
            record.add("toleratedBuiltIn", execution.getToleratedBuiltIn());
            record.add("toleratedDeclared", execution.getToleratedDeclared());
            record.add("total", execution.getTotal());
            record.add("stoppedEarly", true);
            record.add("discardedOnServerStop", true);
            record.add("durationTicks", execution.getDurationTicks());
            record.add("quiet", execution.isQuiet());
            record.add("chatSuppressed", execution.getChatSuppressed());
            record.add("inbox", serverInbox(execution));
            record.add("openScreen", openScreen(execution));
            ToolkitLog.write(record);
            ToolkitLog.error("Bundle abandoned, server stopping", execution.getBundleName());
        } finally {
            ToolkitLog.setTap(previous);
        }
        // The sink first, as at a normal end, so a waiting inbox answer can name the result file.
        if (execution.getSink() != null) {
            execution.getSink().finished(execution);
        }
        execution.notifyDiscarded();
    }

    /** Writes one record with the execution's sink as the tap, whatever the tap was before. */
    private static void writeAs(BundleExecution execution, LogRecord record) {
        ToolkitLog.Tap previous = ToolkitLog.getTap();
        ToolkitLog.setTap(execution.getSink());
        try {
            ToolkitLog.write(record);
        } finally {
            ToolkitLog.setTap(previous);
        }
    }

    @Override
    public void onFinished(BundleExecution execution) {
        boolean operatorDied = BundleExecution.REASON_OPERATOR_DIED.equals(execution.getStopReason());
        if (operatorDied) {
            // The run's one failure has no command of its own, so it gets its own failure record,
            // before the end record, which a result file lists among its failures.
            LogRecord failure = RecordContext.stamp(LogRecord.of(EventType.ERROR), execution.getContext());
            SessionStamp.apply(failure);
            failure.add("message", "Bundle stopped, its operator died");
            failure.add("bundle", execution.getBundleName());
            failure.add("hash", execution.getHash());
            if (execution.getLastDispatchedIndex() >= 0) {
                // A run cut off at its start ran no step, so there is no index to name.
                failure.add("index", execution.getLastDispatchedIndex());
            }
            failure.add("key", BundleExecution.KEY_OPERATOR_DIED);
            ToolkitLog.write(failure);
        }
        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.BUNDLE_END), execution.getContext());
        SessionStamp.apply(record);
        record.add("bundle", execution.getBundleName());
        record.add("hash", execution.getHash());
        // executed counts dispatches including failures; total is the bundle's full length, so
        // an agent can derive both successes and the number skipped by an early stop without
        // having to open the bundle file.
        record.add("executed", execution.getExecuted());
        record.add("failed", execution.getFailed());
        record.add("tolerated", execution.getTolerated());
        // The total split by where the tolerance came from; the two always add up to it.
        record.add("toleratedBuiltIn", execution.getToleratedBuiltIn());
        record.add("toleratedDeclared", execution.getToleratedDeclared());
        record.add("total", execution.getTotal());
        record.add("stoppedEarly", execution.isStoppedEarly());
        record.add("durationTicks", execution.getDurationTicks());
        // How many lines the run kept out of the chat: vanilla feedback, for the sender and the
        // other operators, and the toolkit's replies. Zero for a run that was not quiet.
        record.add("quiet", execution.isQuiet());
        record.add("chatSuppressed", execution.getChatSuppressed());
        if (execution.isSenderLost()) {
            // Stated, not inferred. A bundle that stops with no
            // failure record and no remaining commands would otherwise look like a clean run
            // that happened to be short.
            record.add("senderLost", true);
        }
        if (operatorDied) {
            record.add("reason", BundleExecution.REASON_OPERATOR_DIED);
        }
        record.add("inbox", serverInbox(execution));
        String openScreen = openScreen(execution);
        record.add("openScreen", openScreen);
        Boolean asleep = landAsleep.apply(execution.getDurationTicks());
        if (asleep != null) {
            record.add("landAsleep", asleep.booleanValue());
        }
        ToolkitLog.write(record);
        if (openScreen != null && !NO_SCREEN.equals(openScreen) && !UNKNOWN_SCREEN.equals(openScreen)) {
            // Not a failure, but the next run's first step would be refused by it.
            execution.tellAtEnd("[DevToolkit] Bundle '" + execution.getBundleName() + "' ended with a screen open: "
                    + openScreen);
        }
        if (execution.isSenderLost()) {
            ToolkitLog.error("Bundle terminated, caller no longer available",
                    execution.getBundleName());
        }
    }
}
