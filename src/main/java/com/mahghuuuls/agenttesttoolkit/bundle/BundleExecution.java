package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.FailureText;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.session.SessionManager;
import com.mahghuuuls.agenttesttoolkit.state.DiagnosticSession;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;

import java.util.List;

/**
 * One bundle being run: where it is, what has happened, and what remains.
 *
 * <p>A scheduled state machine rather than a loop. The position is explicit state that survives
 * between advances, which is what lets per-command tick delays gate {@link #advance} instead of
 * requiring execution to be rewritten. A loop would have had to be thrown away when delays were
 * added, taking the counters and the stop rule with it.
 *
 * <p>Three things can park an execution, checked in a fixed order at the top of every advance:
 * a nested bundle it is waiting on, a {@link WaitCondition} it is waiting for, and a delay that
 * has not elapsed. Each was added after the class existed, and each extended it rather than
 * replacing it, which is the reason it was written this way before any were needed.
 *
 * <p>Free of Minecraft types on purpose. Command dispatch arrives through
 * {@link CommandDispatcher}, so ordering, failure classification, the stop rule and counter
 * accuracy are all checkable without a running game. Those are the rules that would otherwise
 * only be observable by reading a log after a manual test.
 */
public final class BundleExecution implements QuietScope.Run {

    /** How a wait ended. */
    public enum WaitOutcome {
        SATISFIED, TIMED_OUT, CANCELLED,
        /** The condition resolved with an answer the step must not pass; its key fails the step. */
        FAILED
    }

    /** Failure key for a wait whose deadline passed. Tolerable by declaration like any key. */
    public static final String KEY_WAIT_TIMEOUT = "devtool.wait.timeout";
    /** Failure key for a wait that became impossible, such as the sender changing dimension. */
    public static final String KEY_WAIT_CANCELLED = "devtool.wait.cancelled";
    /**
     * Failure key of a run stopped because the player it runs as died. Not tolerable: no step
     * failed, the run as a whole could not go on.
     */
    public static final String KEY_OPERATOR_DIED = "devtool.bundle.operatorDied";
    /** Failure key of a step that had to fail and did not, or not as declared: any check's that does not hold. */
    private static final String KEY_NOT_AS_EXPECTED =
            com.mahghuuuls.agenttesttoolkit.inspect.Assertions.KEY_FAILED;
    /** Why a run was cut off: its caller could no longer be reached. */
    public static final String REASON_SENDER_LOST = "senderLost";
    /** Why a run was cut off: the player it runs as died, and the bundle did not allow it. */
    public static final String REASON_OPERATOR_DIED = "operatorDied";

    /** Receives what happened, so record emission stays out of the state machine. */
    public interface Listener {

        /**
         * Called just before a command is dispatched, with the elapsed tick at which it became
         * due and the elapsed tick it is running on. A default no-op, because most listeners
         * only care about failures and completion.
         */
        default void onCommandStarting(BundleExecution execution, int index, String command,
                                       int dueTick, int elapsedTicks) {
        }

        /**
         * Called when a wait ends, whatever the outcome, before any failure it causes is
         * reported. A default no-op for the same reason as {@link #onCommandStarting}.
         *
         * @param reason null unless the outcome is cancelled, or for a failed one its failure key
         */
        default void onWaitEnded(BundleExecution execution, int index, String command,
                                 WaitCondition condition, WaitOutcome outcome, String reason,
                                 int waitedTicks, int timeoutTicks) {
        }

        /**
         * Called when a command failed with a key the toolkit tolerates, so the bundle went on.
         * A default no-op so listeners that predate it keep compiling; the recorder writes the
         * record that makes a tolerated step visible.
         *
         * @param source {@link CommandOutcome#SOURCE_BUILT_IN} or {@link CommandOutcome#SOURCE_DECLARED}
         * @param detail what the failure would have said untolerated; null when that is only its key
         */
        default void onCommandTolerated(BundleExecution execution, int index, String command,
                                        String key, String source, String detail) {
        }

        /** The same with the failure as the chat says it; null when nothing said it. */
        default void onCommandTolerated(BundleExecution execution, int index, String command,
                                        String key, String source, String detail, String failureText) {
            onCommandTolerated(execution, index, command, key, source, detail);
        }

        /**
         * Called when a command that had to fail has ended, whether it did so as declared or not;
         * a wrong ending is also reported through {@link #onCommandFailed}. A default no-op for the
         * same reason as {@link #onCommandTolerated}.
         *
         * @param met    whether the command failed, and with the declared failure
         * @param failed whether it failed at all
         * @param key    the real failure's key; null when it gave none or did not fail
         * @param detail the real failure's detail; after a success its note, or null
         */
        default void onExpectedFailure(BundleExecution execution, int index, String command,
                                       ExpectedFailure expected, boolean met, boolean failed, String key,
                                       String detail) {
        }

        /** The same with the real failure as the chat says it; null when nothing said it. */
        default void onExpectedFailure(BundleExecution execution, int index, String command,
                                       ExpectedFailure expected, boolean met, boolean failed, String key,
                                       String detail, String failureText) {
            onExpectedFailure(execution, index, command, expected, met, failed, key, detail);
        }

        /** The same as below with the failure as the chat says it; null when nothing said it. */
        default void onCommandFailed(BundleExecution execution, int index, String command, String detail,
                                     String failureText) {
            onCommandFailed(execution, index, command, detail);
        }

        /** Called only for a genuine command failure, never for a command that ran and
         * changed nothing. */
        void onCommandFailed(BundleExecution execution, int index, String command, String detail);

        void onFinished(BundleExecution execution);
    }

    /**
     * Told once when this one execution has ended, after its end record: normally, early, or
     * discarded at server stop. Per execution, unlike {@link Listener}, so a caller that started
     * a run can wait for exactly that run.
     */
    public interface CompletionListener {
        void completed(BundleExecution execution, boolean discardedOnServerStop);
    }

    private final List<CompletionListener> completionListeners = new java.util.ArrayList<CompletionListener>();
    private boolean completionNotified;
    /** The detail of the first failure, which with stopOnFailure is the one that stopped it. */
    private String firstFailure;
    /** The first failure's detail when it says more than its key; null otherwise. */
    private String firstFailureDetail;
    /** The first failure's key, as the failure was recorded; null when it gave none or none failed. */
    private String firstFailureKey;
    /** The first failure as the chat says it; null when none failed. */
    private String firstFailureText;

    private final String bundleName;
    private final String hash;
    private final List<BundleCommand> commands;
    private final boolean stopOnFailure;
    private final boolean traced;
    private final CommandDispatcher dispatcher;
    private final ContextSource contextSource;

    private int position;
    private int executed;
    private int failed;
    private int tolerated;
    private int toleratedBuiltIn;
    private int toleratedDeclared;
    private int ticksElapsed;

    /**
     * The elapsed-tick count at which the command at {@code position} becomes due.
     *
     * <p>Measured in ticks since submission rather than world ticks, so the arithmetic is
     * self-contained and testable without a world. Dimensions keep independent tick counts, so
     * a world clock would also be the wrong reference for a bundle that spans dimensions.
     */
    private int dueTick;

    /**
     * The nested bundle this one is waiting on, or null.
     *
     * <p>A child cannot be run to completion inside the parent's dispatch, because a child may
     * itself contain delays and therefore span ticks. So the parent parks: it stops advancing
     * until the child finishes, then folds the child's outcome in as the result of the single
     * {@code devtool run} command that started it.
     *
     * <p>That is what makes "a child's failure counts as one failed command in the parent"
     * true rather than aspirational. Treating the child as fire-and-forget would let a parent
     * report success while the routine it delegated to failed.
     */
    private BundleExecution child;
    /**
     * The last tick this run found its child still going. The child takes its turn after its parent
     * in every tick, so that is the tick it ended in, one before the parent sees the end.
     */
    private int childTick;

    /**
     * The condition this execution is waiting for, or null.
     *
     * <p>Registered by the command that asked to wait, during its own dispatch, the same way a
     * nested bundle registers itself. The deadline is held here rather than in the condition
     * so that no condition can be written without one; a wait that could last forever would
     * hang every bundle after it with no record of why.
     */
    private WaitCondition wait;
    private int waitIndex;
    /** The command text as dispatched, after placeholders, for the records a wait writes. */
    private String waitCommandText;
    /** The text being dispatched right now; read by {@link #await} to remember it. */
    private String dispatchingText;
    private int waitStartedTick;
    private int waitDeadlineTick;
    private int waitTimeoutTicks;

    /** Starts the random-tick watches of this run's world-time waits; null watches nothing. */
    private WorldTickWatch.Factory worldTickWatches;
    /** The watch of the world-time wait going on now, a delay or a condition; null otherwise. */
    private WorldTickWatch watch;
    /** The elapsed tick the watched wait began at. */
    private int watchStartedTick;
    /** The position whose delay a watch was last started for; -1 before any. */
    private int delayWatchedFor = -1;

    /** The chain of bundles that led here. Set for nested executions; see BundleCallStack. */
    private BundleCallStack callStack;

    /** Who started this run and how. Set by the submitter; null when it did not say. */
    private RunOrigin origin;
    /** Whether the start of this run has had its chance to bind the inbox's opener. */
    private boolean openerBindChecked;

    /** Receives this execution's records and its end, or null when no result was asked for. */
    private ExecutionSink sink;
    private java.io.File resultFile;
    private boolean stoppedEarly;
    private boolean finished;
    private boolean senderLost;
    /**
     * The player this run acts as, the one whose death stops it; null for the console or a
     * command block, which cannot die. Set by the submitter.
     */
    private java.util.UUID operator;
    /** Another run started this one, and speaks to the caller for both. */
    private boolean nested;
    /** Whether this run goes on when its operator dies: the file's word, or a nested run's parent's. */
    private boolean operatorMayDie;
    /** The operator died while this run was going; acted on at the next point a step could start. */
    private boolean operatorDied;
    /** Why the run was cut off, {@link #REASON_SENDER_LOST} or {@link #REASON_OPERATOR_DIED}; null otherwise. */
    private String stopReason;
    /** Whether this run keeps its chat to itself; decided by the submitter before the start record. */
    private boolean quiet;
    /** Chat lines kept out of the chat on this run's behalf, for the end record. */
    private int chatSuppressed;

    public BundleExecution(BundleDefinition definition, CommandDispatcher dispatcher,
                           ContextSource contextSource) {
        if (definition == null) {
            throw new IllegalArgumentException("definition must not be null");
        }
        if (dispatcher == null) {
            throw new IllegalArgumentException("dispatcher must not be null");
        }
        if (contextSource == null) {
            throw new IllegalArgumentException("contextSource must not be null");
        }
        this.bundleName = definition.getName();
        this.hash = definition.getHash();
        this.commands = definition.getCommands();
        this.stopOnFailure = definition.isStopOnFailure();
        this.traced = definition.isTraced();
        this.operatorMayDie = definition.isOperatorMayDie();
        this.dispatcher = dispatcher;
        this.contextSource = contextSource;
        // The first command's delay runs from submission. An empty bundle leaves this at zero
        // and falls straight through to completion.
        this.dueTick = commands.isEmpty() ? 0 : commands.get(0).getDelayTicks();
    }

    /**
     * Runs the commands that are due now.
     *
     * <p>A command with no delay runs immediately, so an undelayed bundle completes in a single
     * advance. A delayed one parks here and resumes on a later tick.
     */
    public void advance(Listener listener) {
        if (listener == null) {
            throw new IllegalArgumentException("listener must not be null");
        }
        if (finished) {
            return;
        }
        // Entered for the whole advance, so every command, reply and wait report of a quiet run
        // is judged by this run, and left however the advance ends.
        QuietScope.enter(this);
        try {
            advanceDue(listener);
        } finally {
            QuietScope.exit();
        }
    }

    private void advanceDue(Listener listener) {
        // Checked before any command runs, so a bundle whose caller disconnected stops rather
        // than executing the remainder against nobody. This falls out of the normal path
        // because the dispatcher re-resolves the sender each time instead of holding a
        // reference to it. A run whose operator died stops the same way, before anything else.
        String cut = !dispatcher.isSenderAvailable() ? REASON_SENDER_LOST
                : operatorDied ? REASON_OPERATOR_DIED : null;
        if (cut != null) {
            if (child != null && !child.isFinished()) {
                // The nested run acts as the same player, so it is cut off too, in its own turn.
                // It ends first (its wait, then its end record), so this run's end record and
                // its answer come after the nested run's, in the order the two were started.
                return;
            }
            cutOff(listener, cut);
            return;
        }

        // At the run's start, before any step: an inbox run binds its opener when a session is
        // active and nobody is bound, so the steps' operator placeholders and fixtures name them.
        if (!openerBindChecked) {
            openerBindChecked = true;
            bindOpenerIfFree();
        }

        // An empty bundle falls straight through to the completion below rather than being
        // marked finished in the constructor. The parser allows an empty command list, and
        // short-circuiting it earlier would emit a BUNDLE_START with no matching BUNDLE_END,
        // leaving an agent to parse boundaries that do not pair up.
        // Waiting on a nested bundle. Resolved before anything else, since the parent must not
        // advance past the command that started the child.
        if (child != null) {
            if (!child.isFinished()) {
                childTick = ticksElapsed;
                return;
            }
            // As after a wait: the nested run is the completion of the command that started it, so
            // the next command's delay is measured from the nested run's end.
            if (position < commands.size()) {
                dueTick = childTick + commands.get(position).getDelayTicks();
            }
            boolean childFailed = child.getFailed() > 0 || child.isSenderLost();
            String childName = child.getBundleName();
            String childFailure = child.getFirstFailure();
            String childFailureDetail = child.getFirstFailureDetail();
            String childFailureKey = child.getFirstFailureKey();
            String childFailureText = child.getFirstFailureText();
            // A quiet child has already shown its own failure line; a second one here would say
            // the same failure twice.
            boolean childSaidIt = child.isQuiet();
            child = null;

            ExpectedFailure expected = commands.get(position - 1).getExpectedFailure();
            if (expected != null) {
                // Judged by the nested run's own first failure: that it had one says nothing more.
                String detail = !childFailed ? null : childFailureDetail != null ? childFailureDetail
                        : childFailure != null ? childFailure : "nested bundle reported failures";
                if (!endedAsExpected(listener, position - 1, "devtool run " + childName, expected, childFailed,
                        childFailureKey, detail, childFailureText) && stopOnFailure) {
                    stoppedEarly = true;
                    finished = true;
                    finishWith(listener);
                    return;
                }
            } else if (childFailed) {
                failed++;
                noteFailure(childFailureKey, childFailure != null ? childFailure : "nested bundle reported failures",
                        childFailureDetail, childFailureText);
                listener.onCommandFailed(this, position - 1,
                        "devtool run " + childName, "nested bundle reported failures", childFailureText);
                if (!childSaidIt) {
                    announceFailure(position - 1, "nested bundle reported failures");
                }
                if (stopOnFailure) {
                    stoppedEarly = true;
                    finished = true;
                    finishWith(listener);
                    return;
                }
            }
        }

        // Waiting on a condition. Polled once per tick; the deadline turns pending into a
        // timeout. Every failure travels the same path as a thrown command error, so the
        // stop rule and tolerated keys need no special case.
        if (wait != null) {
            WaitCondition.Poll poll = wait.poll(ticksElapsed - waitStartedTick);
            WaitOutcome outcome;
            String reason = null;
            if (poll.getStatus() == WaitCondition.Status.SATISFIED) {
                outcome = WaitOutcome.SATISFIED;
            } else if (poll.getStatus() == WaitCondition.Status.CANCELLED) {
                outcome = WaitOutcome.CANCELLED;
                reason = poll.getReason();
            } else if (poll.getStatus() == WaitCondition.Status.FAILED) {
                outcome = WaitOutcome.FAILED;
                reason = poll.getKey();
            } else if (ticksElapsed >= waitDeadlineTick) {
                outcome = WaitOutcome.TIMED_OUT;
            } else {
                return;
            }
            endWait(listener, outcome, reason);
            String command = waitCommandText;
            String kind = wait.kind();
            String subject = wait.subject();
            wait.ended();
            wait = null;

            // Told to the caller here, because the wait ended on a tick with no command running
            // and the usual red message from a failing command has nowhere to come from.
            int waited = ticksElapsed - waitStartedTick;
            String said = "Wait for " + kind + (outcome == WaitOutcome.SATISFIED ? " satisfied after " + waited + " ticks."
                    : outcome == WaitOutcome.TIMED_OUT ? " timed out after " + waited + " ticks: "
                            + withSubject(KEY_WAIT_TIMEOUT, subject)
                    : outcome == WaitOutcome.FAILED ? " failed after " + waited + " ticks: " + failureDetail(poll)
                    : " cancelled after " + waited + " ticks (" + reason + "): " + withSubject(KEY_WAIT_CANCELLED, subject));
            dispatcher.report("[DevToolkit] " + said, outcome != WaitOutcome.SATISFIED);

            // The next command's delay is measured from the end of the wait, not from the
            // moment the waiting command was dispatched. A wait is the completion of that
            // command, and a delay after it means "after the wait".
            if (position < commands.size()) {
                dueTick = ticksElapsed + commands.get(position).getDelayTicks();
            }

            ExpectedFailure expected = commands.get(waitIndex).getExpectedFailure();
            if (outcome == WaitOutcome.SATISFIED) {
                if (expected != null && !endedAsExpected(listener, waitIndex, command, expected, false, null, null, null)
                        && stopOnFailure) {
                    stoppedEarly = true;
                    finished = true;
                    finishWith(listener);
                    return;
                }
            } else {
                String key;
                if (outcome == WaitOutcome.TIMED_OUT) {
                    key = KEY_WAIT_TIMEOUT;
                } else if (outcome == WaitOutcome.CANCELLED) {
                    key = KEY_WAIT_CANCELLED;
                } else {
                    key = poll.getKey();
                }
                // The key for a timeout or cancellation, then what the wait was on when the
                // condition names it (the player a client wait waited on); a failed condition's
                // detail follows its key. A reader matching on the key still finds it.
                String detail = outcome == WaitOutcome.FAILED ? failureDetail(poll) : withSubject(key, subject);
                if (expected != null) {
                    if (!endedAsExpected(listener, waitIndex, command, expected, true, key, detail, said)
                            && stopOnFailure) {
                        stoppedEarly = true;
                        finished = true;
                        finishWith(listener);
                        return;
                    }
                } else if (commands.get(waitIndex).getToleratedFailures().contains(key)) {
                    countTolerated(CommandOutcome.SOURCE_DECLARED);
                    listener.onCommandTolerated(this, waitIndex, command, key, CommandOutcome.SOURCE_DECLARED,
                            beyondKey(key, detail), said);
                } else {
                    failed++;
                    noteFailure(key, key, beyondKey(key, detail), said);
                    listener.onCommandFailed(this, waitIndex, command, detail, said);
                    announceFailure(waitIndex, detail);
                    if (stopOnFailure) {
                        stoppedEarly = true;
                        finished = true;
                        finishWith(listener);
                        return;
                    }
                }
            }
        }

        while (position < commands.size()) {
            // A step that killed its own operator (kill @s) has finished and been counted; no
            // later step runs.
            if (operatorDied) {
                cutOff(listener, REASON_OPERATOR_DIED);
                return;
            }
            // Not yet due, so the execution stays active and unfinished. Returning here rather
            // than falling through is what keeps BUNDLE_END after the last delayed command
            // instead of before it.
            if (ticksElapsed < dueTick) {
                watchDelay();
                return;
            }
            // A watched delay is over once its step is due; its record comes before the step's.
            endWatch();

            BundleCommand command = commands.get(position);
            int index = position;
            position++;
            executed++;

            // Placeholders are filled in before anything is announced, so the step record and
            // any failure record show the text that ran. A placeholder that cannot be filled
            // fails the command with its own key, tolerable like any other, and nothing runs.
            String text;
            try {
                text = dispatcher.resolve(command.getCommand());
            } catch (PlaceholderException e) {
                listener.onCommandStarting(this, index, command.getCommand(), dueTick, ticksElapsed);
                dispatcher.report("[DevToolkit] " + e.getMessage() + " (" + e.getKey() + ")", true);
                if (position < commands.size()) {
                    dueTick = ticksElapsed + commands.get(position).getDelayTicks();
                }
                if (command.getExpectedFailure() != null) {
                    if (!endedAsExpected(listener, index, command.getCommand(), command.getExpectedFailure(), true,
                            e.getKey(), e.getDetail(), e.getMessage()) && stopOnFailure) {
                        stoppedEarly = true;
                        break;
                    }
                    continue;
                }
                if (command.getToleratedFailures().contains(e.getKey())) {
                    countTolerated(CommandOutcome.SOURCE_DECLARED);
                    listener.onCommandTolerated(this, index, command.getCommand(), e.getKey(),
                            CommandOutcome.SOURCE_DECLARED, beyondKey(e.getKey(), e.getDetail()), e.getMessage());
                    continue;
                }
                failed++;
                // The record's detail carries the step to run first; the key stays the failure's.
                noteFailure(e.getKey(), e.getKey(), e.getHint() == null ? null : e.getDetail(), e.getMessage());
                listener.onCommandFailed(this, index, command.getCommand(), e.getDetail(), e.getMessage());
                announceFailure(index, e.getKey());
                if (stopOnFailure) {
                    stoppedEarly = true;
                    break;
                }
                continue;
            }

            listener.onCommandStarting(this, index, text, dueTick, ticksElapsed);

            dispatchingText = text;
            DiagnosticSession sessionBefore = ToolkitState.getActiveSession();
            CommandOutcome outcome;
            try {
                outcome = dispatcher.dispatch(text, command.getToleratedFailures());
            } finally {
                dispatchingText = null;
            }
            // A step that started a session, such as session start, started it with nobody
            // bound: an inbox run binds its opener again, before the next step.
            DiagnosticSession sessionAfter = ToolkitState.getActiveSession();
            if (sessionAfter != null && sessionAfter != sessionBefore) {
                bindOpenerIfFree();
            }

            // The next command's delay is measured from *now*, the completion of this one,
            // rather than from the bundle's start. That is the behaviour someone editing a
            // list expects: inserting a command shifts everything after it rather than
            // silently compressing the gaps.
            if (position < commands.size()) {
                dueTick = ticksElapsed + commands.get(position).getDelayTicks();
            }

            // The dispatched command may have been `devtool run`, which parks this execution
            // on a child, or a wait command, which parks it on a condition. Checked
            // immediately, so the parent stops here rather than running the rest of its list
            // while the child is still going or the condition is still pending.
            if (child != null || wait != null) {
                return;
            }

            if (command.getExpectedFailure() != null) {
                // A removal that found nothing is a failure the toolkit forgives; a step that had to
                // fail is judged by what the game said, so it counts as the failure it was.
                boolean forgiven = outcome != null && outcome.getToleratedKey() != null;
                boolean failedStep = forgiven || outcome != null && !outcome.succeeded();
                String key = outcome == null ? null : forgiven ? outcome.getToleratedKey() : outcome.getFailureKey();
                String detail = outcome == null ? null : !forgiven ? outcome.getDetail()
                        : outcome.getToleratedDetail() != null ? outcome.getToleratedDetail() : key;
                if (!endedAsExpected(listener, index, text, command.getExpectedFailure(), failedStep, key, detail,
                        outcome == null ? null : outcome.getFailureText())
                        && stopOnFailure) {
                    stoppedEarly = true;
                    break;
                }
                continue;
            }

            if (outcome == null || outcome.succeeded()) {
                if (outcome != null && outcome.getToleratedKey() != null) {
                    countTolerated(outcome.getToleratedSource());
                    listener.onCommandTolerated(this, index, text, outcome.getToleratedKey(),
                            outcome.getToleratedSource(), outcome.getToleratedDetail(), outcome.getFailureText());
                }
                continue;
            }

            failed++;
            noteFailure(outcome.getFailureKey(), outcome.getDetail(), null, outcome.getFailureText());
            listener.onCommandFailed(this, index, text, outcome.getDetail(), outcome.getFailureText());
            announceFailure(index, outcome.getDetail());

            if (stopOnFailure) {
                stoppedEarly = true;
                break;
            }
        }

        if (operatorDied) {
            // The last step, or the one that stopped the run, killed the operator: still a
            // death the bundle did not allow, so the run ends as one cut off by it.
            cutOff(listener, REASON_OPERATOR_DIED);
            return;
        }
        finished = true;
        finishWith(listener);
    }

    /**
     * Ends the run where it stands because it cannot go on: its caller is gone, or the player it
     * runs as died. The one path for both, so a lost caller and a dead operator end alike: an
     * active wait ends cancelled with the reason, no further step runs, and the end record says
     * why. A dead operator also counts as one failure with {@link #KEY_OPERATOR_DIED}, whatever
     * {@code stopOnFailure} says; a lost caller is told by {@code senderLost} instead, as before.
     */
    private void cutOff(Listener listener, String reason) {
        if (wait != null) {
            // The wait is ended explicitly, so the log shows it did not simply vanish.
            endWait(listener, WaitOutcome.CANCELLED, reason);
            wait.ended();
            wait = null;
        }
        // A delay cut short is still a wait that ended.
        endWatch();
        stopReason = reason;
        if (REASON_SENDER_LOST.equals(reason)) {
            senderLost = true;
        } else {
            failed++;
            noteFailure(KEY_OPERATOR_DIED, KEY_OPERATOR_DIED, null, null);
            announceFailure(getLastDispatchedIndex(), KEY_OPERATOR_DIED);
        }
        stoppedEarly = true;
        finished = true;
        finishWith(listener);
    }

    /**
     * Tells this run that the player it runs as died. Unless the run may go on
     * ({@code operatorMayDie}), it stops at the next point a step could start: a step already
     * dispatched finishes, an active wait ends cancelled. Called by the scheduler; also by the
     * submitter for a run started while its operator is dead, which then runs no step.
     *
     * @return whether the run will stop for it
     */
    public boolean operatorDied() {
        if (finished || operatorMayDie) {
            return false;
        }
        operatorDied = true;
        return true;
    }

    /**
     * Judges a step that had to fail. The declared failure passes and counts as neither failed nor
     * tolerated, since nothing went wrong and nothing was forgiven. A success or another failure is
     * a check that did not hold, so it fails with the assertions' own key; what really happened is
     * in the check's record and in the failure's detail.
     *
     * @return whether the step ended as declared; if not, the caller applies the stop rule
     */
    private boolean endedAsExpected(Listener listener, int index, String command, ExpectedFailure expected,
                                    boolean failedStep, String key, String detail, String failureText) {
        boolean met = failedStep && expected.matches(key, detail);
        listener.onExpectedFailure(this, index, command, expected, met, failedStep, key, detail, failureText);
        if (met) {
            return true;
        }
        String why = KEY_NOT_AS_EXPECTED + ": expected the failure with " + expected.getBy() + " '"
                + expected.getText() + "', " + (failedStep ? "got '" + detail + "'" : "but the command succeeded");
        failed++;
        noteFailure(KEY_NOT_AS_EXPECTED, KEY_NOT_AS_EXPECTED, why, why);
        // The game says nothing in chat about a command that worked, nor that a failure was the wrong one.
        dispatcher.report("[DevToolkit] " + why, true);
        listener.onCommandFailed(this, index, command, why, why);
        announceFailure(index, why);
        return false;
    }

    /** A timeout's or cancellation's key, then what the wait was on, when the condition names it. */
    private static String withSubject(String key, String subject) {
        return subject == null || subject.isEmpty() ? key : key + ": " + subject;
    }

    /** A failure's detail when it says more than its key; null otherwise. */
    private static String beyondKey(String key, String detail) {
        return detail == null || detail.equals(key) ? null : detail;
    }

    /** A failed poll's key, then its detail when it has one. */
    private static String failureDetail(WaitCondition.Poll poll) {
        return poll.getDetail() == null || poll.getDetail().isEmpty()
                ? poll.getKey() : poll.getKey() + ": " + poll.getDetail();
    }

    /** Ends the run: the listener writes the end record, then the sink, if any, is told. */
    private void finishWith(Listener listener) {
        listener.onFinished(this);
        if (sink != null) {
            sink.finished(this);
        }
        notifyCompletion(false);
    }

    /**
     * In a quiet run, says one failure in one short line the caller sees: every other line of
     * the run was kept out of the chat, and a failure must not be.
     */
    private void announceFailure(int index, String detail) {
        if (quiet) {
            dispatcher.announce(failureLine(bundleName, index, detail));
        }
    }

    /** The failure line: the bundle, the command's index as its records give it, and the key. */
    static String failureLine(String bundle, int index, String detail) {
        // A run cut off before its first step has no command to name.
        return Replies.failureLine("Bundle '" + bundle + "'" + (index < 0 ? " at its start" : " command " + index),
                detail);
    }

    /** @param key the failure's key, kept as data; null when it gave none */
    private void noteFailure(String key, String detail, String fullDetail, String failureText) {
        if (firstFailure == null) {
            firstFailure = detail;
            firstFailureDetail = fullDetail;
            firstFailureKey = key;
            firstFailureText = FailureText.orDetail(failureText, fullDetail != null ? fullDetail : detail);
        }
    }

    /** @return the detail of the first failed command, or null when none failed. */
    public String getFirstFailure() {
        return firstFailure;
    }

    /**
     * The first failed command's detail when it says more than {@link #getFirstFailure}: an
     * unbound placeholder's key followed by the step to run first. Null otherwise.
     */
    public String getFirstFailureDetail() {
        return firstFailureDetail;
    }

    /**
     * The first failure's key, set where the failure was recorded: a wait's key (such as
     * {@code devtool.wait.timeout}), a command's translation key, a placeholder's key, the
     * operator's death, or a nested run's own first key. Null when none failed or the failure
     * gave no key, as a command that threw.
     */
    public String getFirstFailureKey() {
        return firstFailureKey;
    }

    /** The first failure as a person reads it in the chat, its values filled in. Null when none failed. */
    public String getFirstFailureText() {
        return firstFailureText;
    }

    /** Registers a listener told once when this execution ends. */
    public void addCompletionListener(CompletionListener completion) {
        if (completion != null) {
            completionListeners.add(completion);
        }
    }

    /** Called once the end record for a run discarded at server stop has been written. */
    public void notifyDiscarded() {
        notifyCompletion(true);
    }

    private void notifyCompletion(boolean discarded) {
        if (completionNotified) {
            return;
        }
        completionNotified = true;
        for (CompletionListener completion : completionListeners) {
            try {
                completion.completed(this, discarded);
            } catch (RuntimeException e) {
                // Contained, so one listener cannot stop the next, the scheduler, or a server
                // stop that still has bundles to record and an inbox to close.
                com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error(
                        "Bundle completion listener failed", bundleName + ": " + e);
            }
        }
    }

    private void endWait(Listener listener, WaitOutcome outcome, String reason) {
        listener.onWaitEnded(this, waitIndex, waitCommandText, wait,
                outcome, reason, ticksElapsed - waitStartedTick, waitTimeoutTicks);
        // After the wait's own record, so the warning reads as a note on the wait just ended.
        endWatch();
    }

    /**
     * Gives this run the watches of its world-time waits. Set by the submitter before the first
     * advance; a run without one, as in a test, watches nothing.
     */
    public void watchWorldTicks(WorldTickWatch.Factory factory) {
        this.worldTickWatches = factory;
    }

    /**
     * Starts the watch of the delay before the step at {@code position}, once, when the delay is
     * long enough to be checked. The delay began at {@code dueTick} minus its length: at submission
     * for the first step, else when the step before it, or its wait, ended.
     */
    private void watchDelay() {
        if (watch != null || worldTickWatches == null || position >= commands.size()
                || delayWatchedFor == position) {
            return;
        }
        // Tried once per delay, so a watch that failed is not started again on every tick.
        delayWatchedFor = position;
        int delay = commands.get(position).getDelayTicks();
        if (delay >= WorldTickWatch.MIN_DELAY_TICKS) {
            startWatch(position, WorldTickWatch.KIND_DELAY, dueTick - delay);
        }
    }

    private void startWatch(int index, String kind, int startedTick) {
        try {
            watch = worldTickWatches.start(this, index, kind);
        } catch (RuntimeException e) {
            // A warning that cannot be watched must never stop the run it would have warned about.
            watch = null;
            com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error("Random tick watch could not start",
                    bundleName + ": " + e);
        }
        watchStartedTick = startedTick;
    }

    /** Ends the watch going on, if any; it writes its record then when it found something. */
    private void endWatch() {
        if (watch == null) {
            return;
        }
        WorldTickWatch ending = watch;
        watch = null;
        try {
            ending.end();
        } catch (RuntimeException e) {
            com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error("Random tick watch could not end",
                    bundleName + ": " + e);
        }
    }

    /**
     * Ends a pending wait as cancelled because the server is stopping.
     *
     * <p>Called when in-flight executions are discarded, so a wait does not simply vanish
     * from the log: the record says the server stopped, which is a different fact from a
     * timeout or a lost caller.
     */
    public void abandonWait(Listener listener) {
        if (wait != null) {
            endWait(listener, WaitOutcome.CANCELLED, "serverStopping");
            wait.ended();
            wait = null;
        }
        endWatch();
    }

    /** Called once per server tick while this execution is active, for the duration count. Public so a
     * test in another package can drive the clock the way the scheduler does. */
    public void onTick() {
        ticksElapsed++;
        if (watch != null) {
            try {
                watch.tick(ticksElapsed - watchStartedTick);
            } catch (RuntimeException e) {
                // Dropped rather than retried every tick: one error, and the run goes on unwatched.
                com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error("Random tick watch failed",
                        bundleName + ": " + e);
                watch = null;
            }
        }
    }

    /**
     * Parks this execution until the given child finishes.
     *
     * <p>Called from the command layer while this execution's {@code devtool run} command is
     * being dispatched, which is the only moment a nested call can be recognised.
     */
    public void awaitChild(BundleExecution childExecution) {
        this.child = childExecution;
        this.childTick = ticksElapsed;
    }

    /**
     * Parks this execution until the condition holds, is cancelled, or the timeout elapses.
     *
     * <p>Called from the command layer while a wait command is being dispatched, exactly as
     * {@link #awaitChild} is. The timeout is mandatory and counts from now.
     *
     * @throws IllegalStateException if a wait is already registered, which would mean two
     *                               commands ran in one dispatch, or the timeout is not positive
     */
    public void await(WaitCondition condition, int timeoutTicks) {
        if (condition == null) {
            throw new IllegalArgumentException("condition must not be null");
        }
        if (timeoutTicks <= 0) {
            throw new IllegalArgumentException("timeoutTicks must be positive: " + timeoutTicks);
        }
        if (wait != null) {
            throw new IllegalStateException("already waiting on " + wait.kind());
        }
        this.wait = condition;
        // position has already advanced past the command being dispatched.
        this.waitIndex = position - 1;
        if (dispatchingText != null) {
            this.waitCommandText = dispatchingText;
        } else if (waitIndex >= 0 && waitIndex < commands.size()) {
            this.waitCommandText = commands.get(waitIndex).getCommand();
        } else {
            this.waitCommandText = null;
        }
        this.waitStartedTick = ticksElapsed;
        this.waitTimeoutTicks = timeoutTicks;
        this.waitDeadlineTick = ticksElapsed + timeoutTicks;
        condition.parked(timeoutTicks);
        if (worldTickWatches != null && watch == null && condition.dependsOnWorldTime()) {
            startWatch(waitIndex, condition.kind(), ticksElapsed);
        }
    }

    /** Index of the command most recently dispatched, or -1 before the first. */
    public int getLastDispatchedIndex() {
        return position - 1;
    }

    /**
     * Attaches the sink that receives this execution's records.
     *
     * <p>Set before the start record is written and never replaced, so a result file covers
     * the whole run or none of it.
     */
    public void attachSink(ExecutionSink next) {
        if (this.sink != null) {
            throw new IllegalStateException("a sink is already attached");
        }
        this.sink = next;
    }

    /** The attached sink, or null. */
    public ExecutionSink getSink() {
        return sink;
    }

    /** Whether this execution is currently parked on a condition. */
    public boolean isWaiting() {
        return wait != null;
    }

    /** The chain that led to this execution, for nesting guards. Never null for a root. */
    public BundleCallStack getCallStack() {
        return callStack == null ? BundleCallStack.root(bundleName) : callStack;
    }

    public void setCallStack(BundleCallStack callStack) {
        this.callStack = callStack;
    }

    public void setOrigin(RunOrigin origin) {
        this.origin = origin;
    }

    /**
     * Binds the command inbox's opener as the session's operator, with {@code by=inbox}, when
     * {@link #bindsOpener} says this run should, so an inbox run's operator placeholders and
     * fixture steps name the person who opened the inbox. The binding then lasts as any
     * binding does; an explicit {@code session operator} step replaces it.
     */
    private void bindOpenerIfFree() {
        InboxOpening opening = ToolkitState.getInboxOpening();
        if (bindsOpener(origin, operator, opening == null ? null : opening.getOperatorUuid(),
                ToolkitState.hasActiveSession(), ToolkitState.getOperator() != null)) {
            SessionManager.bindOperator(operator, opening.getOperatorName(), contextSource.snapshot(),
                    SessionManager.BY_INBOX);
        }
    }

    /**
     * Whether a run binds the inbox's opener now: it came through the command inbox (not a
     * nested run, which has its own channel), it runs as the inbox's opener (the server inbox's
     * runs act as no player and bind nobody), a session is active, and nobody is bound.
     *
     * @param runsAs the player the run acts as; null for the console or the server
     * @param opener the command inbox's opener; null when it is closed
     */
    static boolean bindsOpener(RunOrigin origin, java.util.UUID runsAs, java.util.UUID opener,
                               boolean sessionActive, boolean operatorBound) {
        return origin != null && RunOrigin.INBOX.equals(origin.getChannel())
                && runsAs != null && runsAs.equals(opener)
                && sessionActive && !operatorBound;
    }

    /**
     * Tells a new run, before its first advance, which player it acts as: the one whose death stops
     * it. The one owner of the rules around the start of a run: a nested run follows the
     * {@code operatorMayDie} of the run that started it, so a parent that may lose its operator
     * keeps its children going and a parent that stops takes them with it; and a run started
     * while that player is dead fails at its start, before any step, unless it may lose its
     * operator ({@link #failsAtStart}).
     *
     * @param operator     the player the run acts as; null for the console or a command block
     * @param operatorDead whether that player is dead now, on the death screen
     * @param parent       the run that started this one; null for a run started on its own
     */
    public void bindOperator(java.util.UUID operator, boolean operatorDead, BundleExecution parent) {
        this.operator = operator;
        this.operatorMayDie = mayDie(operatorMayDie, parent);
        this.nested = parent != null;
        if (operator != null && operatorDead) {
            operatorDied();
        }
    }

    /**
     * Whether a run of this definition, started by this parent (null for none) while its operator
     * is or is not dead, fails at its start. Asked by the submitter before it does anything else
     * for the run, such as restoring a scenario checkpoint, that a run which runs no step must not do.
     */
    public static boolean failsAtStart(boolean operatorDead, BundleDefinition definition, BundleExecution parent) {
        return operatorDead && !mayDie(definition.isOperatorMayDie(), parent);
    }

    /** Tells the caller one line at the run's end; not from a nested run, nor from a quiet one. */
    void tellAtEnd(String line) {
        if (!nested && !isQuiet()) {
            dispatcher.report(line, false);
        }
    }

    /** A run's own {@code operatorMayDie}, or for a nested run its parent's. */
    private static boolean mayDie(boolean own, BundleExecution parent) {
        return parent != null ? parent.isOperatorMayDie() : own;
    }

    /** The player this run acts as, whose death stops it; null for the console or a command block. */
    public java.util.UUID getOperator() {
        return operator;
    }

    /** Whether this run goes on when its operator dies. */
    public boolean isOperatorMayDie() {
        return operatorMayDie;
    }

    /**
     * Why the run was cut off: {@link #REASON_SENDER_LOST} or {@link #REASON_OPERATOR_DIED}; null
     * for a run that ended any other way, a stop on failure included.
     */
    public String getStopReason() {
        return stopReason;
    }

    /** Whether this run is parked on a nested run it started, so its own step is not the one running. */
    public boolean isAwaitingChild() {
        return child != null;
    }

    /** Set by the submitter, before the start record, from {@link QuietScope#decide}. */
    public void setQuiet(boolean quiet) {
        this.quiet = quiet;
    }

    /** Whether this run keeps vanilla feedback and the toolkit's replies out of the chat. */
    @Override
    public boolean isQuiet() {
        return quiet;
    }

    @Override
    public void noteSuppressed(int lines) {
        chatSuppressed += lines;
    }

    /** Chat lines kept out of the chat on this run's behalf so far. */
    public int getChatSuppressed() {
        return chatSuppressed;
    }

    /** Set by the result sink once it has given the run's result file to be written; null when it has none. */
    public void setResultFile(java.io.File resultFile) {
        this.resultFile = resultFile;
    }

    /** @return the name of the result file this run wrote, or null when it wrote none. */
    public String getResultFile() {
        return resultFile == null ? null : resultFile.getName();
    }

    /** @return the result file itself, which may still wait for another program to let go of it; or null. */
    public java.io.File getResultPath() {
        return resultFile;
    }

    /** @return who started this run and how, or null when the submitter did not say. */
    public RunOrigin getOrigin() {
        return origin;
    }

    public String getBundleName() {
        return bundleName;
    }

    /** The normalized hash of the definition this run came from. */
    public String getHash() {
        return hash;
    }

    /** Whether the bundle asked for a step record per command. */
    public boolean isTraced() {
        return traced;
    }

    /** The context as it is <i>now</i>, not as it was when the bundle started. */
    public RecordContext.Snapshot getContext() {
        RecordContext.Snapshot snapshot = contextSource.snapshot();
        return snapshot == null ? RecordContext.Snapshot.NONE : snapshot;
    }

    public boolean isFinished() {
        return finished;
    }

    /**
     * Commands dispatched, <b>including</b> those that failed.
     *
     * <p>Stated explicitly because an agent reading {@code executed=4 failed=1} has to know
     * whether three succeeded or four did. Successes are {@code executed - failed}.
     */
    public int getExecuted() {
        return executed;
    }

    public int getFailed() {
        return failed;
    }

    /** Commands that failed with a tolerated key. Counted among {@link #getExecuted()} and not
     * among {@link #getFailed()}. */
    public int getTolerated() {
        return tolerated;
    }

    /** Tolerated failures of the built-in removal commands; with {@link #getToleratedDeclared()}, {@link #getTolerated()}. */
    public int getToleratedBuiltIn() {
        return toleratedBuiltIn;
    }

    /** Tolerated failures whose key the step declared. */
    public int getToleratedDeclared() {
        return toleratedDeclared;
    }

    /** One tolerated failure, counted in the total and under its source, so the three always agree. */
    private void countTolerated(String source) {
        tolerated++;
        if (CommandOutcome.SOURCE_BUILT_IN.equals(source)) {
            toleratedBuiltIn++;
        } else {
            toleratedDeclared++;
        }
    }

    /** The bundle's full length, so the number skipped after an early stop is derivable. */
    public int getTotal() {
        return commands.size();
    }

    /** Whether execution halted before the end, by {@code stopOnFailure}, a lost sender or a dead operator. */
    public boolean isStoppedEarly() {
        return stoppedEarly;
    }

    /**
     * Whether execution ended because the caller could no longer be reached.
     *
     * <p>Distinct from {@code stoppedEarly} on purpose. Both mean the bundle did not finish,
     * but "a command failed" and "the player left" call for completely different responses, and
     * an agent should not have to infer which happened from the absence of a failure record.
     */
    public boolean isSenderLost() {
        return senderLost;
    }

    public int getDurationTicks() {
        return ticksElapsed;
    }
}
