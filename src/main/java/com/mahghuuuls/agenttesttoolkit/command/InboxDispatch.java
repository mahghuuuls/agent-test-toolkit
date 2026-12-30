package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.command.sub.RunSubCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.bundle.RunOrigin;
import com.mahghuuuls.agenttesttoolkit.inbox.Inbox;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxGate;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxPoller;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequestHandler;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxResult;
import com.mahghuuuls.agenttesttoolkit.inbox.ReplyLines;
import com.mahghuuuls.agenttesttoolkit.logging.FailureText;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.io.File;

/**
 * Runs an accepted inbox request as the player who opened the inbox, and answers it.
 *
 * <p>The request arrives already reduced to a {@code devtool} command line by the allow-list, or
 * to a command of another mod that a person listed. It runs that line through the same
 * {@link CommandRunner} chat uses, with the opener's own player object as sender, so
 * permissions are exactly that player's, and with the run channel set to {@code inbox} for the
 * span of the request, so a bundle it starts says where it came from.
 *
 * <p>Every request gets one result file. A {@code run} is answered when its bundle ends,
 * through a completion listener the run takes as it is submitted; so is a client step with
 * {@code wait=started} or {@code wait=done}, which runs as a one-step run so that it waits for
 * the client's answer as in a bundle; any other verb is answered in the same tick.
 *
 * <p>Any other verb also runs quietly: its replies stay out of the chat, as an inbox-started
 * run's do, because the agent reads the answer file and the person watching the screen does
 * not need the chatter. A failure still shows as one red line. A {@code run} decides its own
 * quietness when it starts.
 *
 * <p>From 1.12.0 the same class answers the server inbox ({@link #forServer}): its requests
 * run with the server as sender, as one typed at the console, so they need no player online,
 * and are answered in the server inbox's folder. The poller has already refused the lines that
 * need a player.
 */
public final class InboxDispatch implements InboxRequestHandler {

    /** The inbox this handler answers, and whose opening its records name. */
    private final Inbox inbox;

    /** The command inbox's handler, which runs requests as the inbox operator. */
    public InboxDispatch() {
        this(Inbox.COMMAND);
    }

    private InboxDispatch(Inbox inbox) {
        this.inbox = inbox;
    }

    /** The server inbox's handler, which runs requests as the server. */
    public static InboxDispatch forServer() {
        return new InboxDispatch(Inbox.SERVER);
    }

    @Override
    public void handle(MinecraftServer server, final InboxRequest request,
                       RecordContext.Snapshot pollContext) {
        if (inbox == Inbox.SERVER) {
            dispatch(server, request, pollContext, server, inbox);
            return;
        }
        final File directory = inbox.directory();
        InboxOpening opening = inbox.current();
        final EntityPlayerMP player = opening == null || server == null || server.getPlayerList() == null
                ? null : server.getPlayerList().getPlayerByUUID(opening.getOperatorUuid());
        if (player == null) {
            // The opener is gone without a logout event reaching us; close rather than run
            // anything as nobody.
            InboxPoller.record(pollContext, "refused", request, "operatorLeft", inbox);
            InboxResult.refused(request, "operatorLeft").writeTo(directory);
            InboxGate.close("operatorLeft", pollContext);
            return;
        }
        dispatch(server, request, pollContext, player, inbox);
    }

    /**
     * Runs one accepted request with this sender and answers it in the inbox's folder: the
     * opener for the command inbox, the server for the server inbox.
     */
    private static void dispatch(MinecraftServer server, final InboxRequest request,
                                 RecordContext.Snapshot pollContext, final ICommandSender sender,
                                 Inbox inbox) {
        final File directory = inbox.directory();
        if (request.isListed()) {
            dispatchListed(server, request, sender, inbox);
            return;
        }
        final String line = ownedCommandLine(server, request.getCommandLine());
        if (line == null) {
            // Another mod has taken both the name and the alias. Running the line would hand
            // the agent's request to that mod's command, which the allow-list never vetted.
            InboxPoller.record(pollContext, "failed", request, "rootShadowed", inbox);
            InboxResult.failed(request, "rootShadowed").writeTo(directory);
            return;
        }

        if (request.isWaited()) {
            dispatchWaited(server, request, pollContext, sender, inbox, line);
            return;
        }

        final boolean isRun = "run".equals(request.getVerb());
        if (isRun) {
            RunCompletion.offer(new BundleExecution.CompletionListener() {
                @Override
                public void completed(BundleExecution execution, boolean discarded) {
                    answerRun(request, execution, discarded, directory);
                }
            });
        }

        final CommandRunner runner = new CommandRunner(server);
        final RunChannel.Action<CommandOutcome> dispatch = new RunChannel.Action<CommandOutcome>() {
            @Override
            public CommandOutcome run() {
                return runner.run(sender, line);
            }
        };
        CommandOutcome outcome;
        boolean started = false;
        try {
            outcome = RunChannel.during(RunOrigin.INBOX, request.getId(), forRequest(isRun, sender,
                    requestName(request.getVerb(), request.getCommandLine()), dispatch));
        } catch (CommandException e) {
            outcome = CommandOutcome.failure(e.getMessage()).withText(FailureText.of(e));
        } finally {
            // In a finally so an exception that escapes before the run is submitted, such as
            // another mod's command event handler throwing, still withdraws the offer.
            started = settleOffer(isRun);
        }

        try {
            RecordContext.Snapshot context = RecordContext.snapshot(sender);
            boolean dispatched = started || outcome.succeeded();
            if (dispatched) {
                InboxPoller.record(context, "dispatched", request,
                        outcome.succeeded() ? null : outcome.getDetail(), inbox);
            } else {
                InboxPoller.recordFailed(context, request, outcome.getDetail(), textOf(outcome), inbox);
            }
        } catch (RuntimeException e) {
            // A started run is answered by its listener; an escape here must not let the
            // poller write a second answer.
            ToolkitLog.error("Inbox record could not be written", request.getId() + ": " + e);
        }

        if (started) {
            // Answered once, by the completion listener, when the bundle ends.
            return;
        }
        if (!outcome.succeeded()) {
            InboxResult.failed(request, InboxResult.REASON_COMMAND_FAILED)
                    .with("detail", outcome.getDetail()).with("failureText", textOf(outcome)).writeTo(directory);
        } else if (isRun) {
            // The command reported success but no run started, as when another mod cancelled
            // the command event. Said plainly rather than left unanswered.
            InboxResult.failed(request, InboxResult.REASON_RUN_NOT_STARTED)
                    .with("detail", outcome.getDetail()).writeTo(directory);
        } else {
            ("client".equals(request.getVerb()) ? InboxResult.sentToClient(request) : InboxResult.done(request))
                    .writeTo(directory);
        }
    }

    /**
     * A command of another mod that a person listed: run through the same runner as the inbox's
     * own words, answered in the same tick with the lines it said. Not run quietly, since its lines
     * are what the request asked for, and a quiet run would keep the game's own feedback from it.
     */
    private static void dispatchListed(MinecraftServer server, InboxRequest request, ICommandSender asker,
                                       Inbox inbox) {
        CommandRunner runner = new CommandRunner(server);
        ReplyLines replies = new ReplyLines();
        CommandOutcome outcome;
        try {
            outcome = RunChannel.during(RunOrigin.INBOX, request.getId(), () -> ReplyCapture.during(asker, replies,
                    sender -> contained(runner, sender, request.getCommandLine())));
        } catch (CommandException e) {
            outcome = CommandOutcome.failure(e.getMessage()).withText(FailureText.of(e));
        }
        boolean done = outcome.succeeded();
        try {
            if (done) {
                InboxPoller.record(RecordContext.snapshot(asker), "dispatched", request, null, inbox);
            } else {
                InboxPoller.recordFailed(RecordContext.snapshot(asker), request, outcome.getDetail(), textOf(outcome),
                        inbox);
            }
        } catch (RuntimeException e) {
            // The command ran: an escape here would let the poller answer that it failed.
            ToolkitLog.error("Inbox record could not be written", request.getId() + ": " + e);
        }
        (done ? InboxResult.done(request) : InboxResult.failed(request, InboxResult.REASON_COMMAND_FAILED)
                .with("key", outcome.getFailureKey()).with("detail", outcome.getDetail())
                .with("failureText", textOf(outcome)))
                .withLines("replies", replies.getLines()).with("repliesLeftOut", replies.getLeftOut())
                .writeTo(inbox.directory());
    }

    /**
     * The runner contains what the command itself throws. Another mod's permission check or command
     * event can throw as well, and the request still gets its answer and the replies so far.
     */
    static CommandOutcome contained(CommandRunner runner, ICommandSender sender, String line) {
        try {
            return runner.run(sender, line);
        } catch (Throwable t) {
            ToolkitLog.error("Command threw", line + ": " + t);
            return CommandOutcome.failure(String.valueOf(t), "commands.generic.exception");
        }
    }

    /**
     * A client step with {@code wait=started} or {@code wait=done}: run as a one-step run of the
     * inbox's origin, the path a bundle step takes, so the step waits for the client's answer with
     * its own token and timeout, and answered when that run ends ({@link #answerWaited}). Started
     * inside the inbox's run channel, so the run says where it came from and which request it
     * answers.
     */
    private static void dispatchWaited(final MinecraftServer server, final InboxRequest request,
                                       RecordContext.Snapshot pollContext, final ICommandSender sender,
                                       Inbox inbox, String line) {
        final BundleDefinition bundle = waitedBundle(request, line);
        BundleExecution execution = startWaited(request, pollContext, inbox, inbox.directory(),
                new RunChannel.Action<BundleExecution>() {
                    @Override
                    public BundleExecution run() {
                        return RunSubCommand.startBuiltRun(server, sender, bundle);
                    }
                });
        if (execution == null) {
            return;
        }
        try {
            InboxPoller.record(RecordContext.snapshot(sender), "dispatched", request, null, inbox);
        } catch (RuntimeException e) {
            // The run answers through its listener; an escape here must not let the poller write
            // a second answer.
            ToolkitLog.error("Inbox record could not be written", request.getId() + ": " + e);
        }
    }

    /**
     * Starts a waited request's run inside the inbox's run channel and makes sure it is answered
     * exactly once: by the listener attached here when the run ends, or here at once, with
     * {@code commandFailed} and the reason in {@code detail}, when the run could not start (and
     * then nothing was submitted).
     *
     * @param start starts the run and returns it
     * @return the started run, or null when it did not start and was answered here
     */
    static BundleExecution startWaited(final InboxRequest request, RecordContext.Snapshot pollContext, Inbox inbox,
                                       final File directory, RunChannel.Action<BundleExecution> start) {
        BundleExecution execution;
        String failure;
        String failureText = null;
        try {
            execution = RunChannel.during(RunOrigin.INBOX, request.getId(), start);
            failure = execution == null ? "run not started" : null;
        } catch (CommandException | RuntimeException e) {
            execution = null;
            failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            failureText = e instanceof CommandException ? FailureText.of((CommandException) e) : null;
        }
        if (execution == null) {
            failureText = FailureText.orDetail(failureText, failure);
            InboxPoller.recordFailed(pollContext, request, failure, failureText, inbox);
            InboxResult.failed(request, InboxResult.REASON_COMMAND_FAILED).with("detail", failure)
                    .with("failureText", failureText).writeTo(directory);
            return null;
        }
        execution.addCompletionListener(new BundleExecution.CompletionListener() {
            @Override
            public void completed(BundleExecution ended, boolean discarded) {
                answerWaited(request, ended, discarded, directory);
            }
        });
        return execution;
    }

    /** The name a waited request's one-step run is recorded with: the request's own id. */
    static String waitedRunName(InboxRequest request) {
        return "inbox-request-" + request.getId();
    }

    /**
     * The run of a waited request: the request's own command line, at once, and for a picture the
     * command that waits for it, so there is one way to wait for a picture. The run may
     * go on with its operator dead, since a step such as {@code respawn} is asked of a dead
     * player, and its own failure, not the operator's death, is what answers the request.
     */
    static BundleDefinition waitedBundle(InboxRequest request, String line) {
        java.util.List<BundleCommand> commands = new java.util.ArrayList<BundleCommand>();
        commands.add(new BundleCommand(line, 0));
        if (request.getWaitLine() != null) {
            // Under the same root name as the request's own command, which may be the alias.
            commands.add(new BundleCommand(line.substring(0, line.indexOf(' '))
                    + request.getWaitLine().substring(DevToolCommand.NAME.length()), 0));
        }
        return new BundleDefinition(waitedRunName(request), null, true, false, false, null, true, commands);
    }

    /**
     * Writes the result of a waited request from its one-step run: {@code done} when the step and
     * its wait passed; otherwise {@code failed} with {@code serverStopped}, {@code senderLost} or
     * {@code commandFailed}, the step's failure key in {@code key} and its detail in
     * {@code detail}, as the run's first failure names them. For a picture also its file and the
     * screen open in it.
     */
    static void answerWaited(InboxRequest request, BundleExecution execution, boolean discarded, File directory) {
        boolean senderLost = execution.isSenderLost();
        boolean clean = !discarded && !senderLost && execution.getFailed() == 0;
        InboxResult result = clean ? InboxResult.done(request)
                : InboxResult.failed(request, discarded ? InboxResult.REASON_SERVER_STOPPED
                        : senderLost ? InboxResult.REASON_SENDER_LOST : InboxResult.REASON_COMMAND_FAILED);
        String firstFailure = execution.getFirstFailure();
        String detail = execution.getFirstFailureDetail() != null ? execution.getFirstFailureDetail() : firstFailure;
        ClientReports.Picture picture = clean && request.getWaitLine() != null
                ? ClientReports.latestPicture(execution, request.getCommandLine().split(" ")[2]) : null;
        if (picture != null) {
            result.with("file", picture.getFile()).with("screen", picture.getScreen())
                    .with("eyesInBlock", picture.getEyesInBlock()).with("viewCovered", picture.getViewCovered());
        }
        result.with("waited", Boolean.TRUE)
                .with("durationTicks", execution.getDurationTicks())
                .with("key", clean ? null : execution.getFirstFailureKey())
                .with("detail", clean ? null : detail)
                .with("failureText", clean ? null : execution.getFirstFailureText())
                .writeTo(directory);
    }

    /**
     * What a request runs as: a {@code run} as it is, deciding its own quietness when it starts;
     * any other verb quietly, through {@link #runQuietly}.
     */
    static RunChannel.Action<CommandOutcome> forRequest(boolean isRun, final ICommandSender sender,
                                                         final String name, final RunChannel.Action<CommandOutcome> dispatch) {
        if (isRun) {
            return dispatch;
        }
        return new RunChannel.Action<CommandOutcome>() {
            @Override
            public CommandOutcome run() {
                return runQuietly(sender, name, dispatch);
            }
        };
    }

    /**
     * Runs one request with its replies kept out of the chat, then says a failure in one line
     * the sender sees. Success and failure are the command's own outcome, never read from the
     * text of a reply, so a reply that merely sounds like an error is dropped like any other.
     */
    static CommandOutcome runQuietly(ICommandSender sender, String name, RunChannel.Action<CommandOutcome> action) {
        CommandOutcome outcome;
        QuietScope.enter(QuietScope.REQUEST);
        try {
            outcome = action.run();
        } catch (CommandException e) {
            outcome = CommandOutcome.failure(e.getMessage()).withText(FailureText.of(e));
        } finally {
            QuietScope.exit();
        }
        if (!outcome.succeeded()) {
            FailureLine.announce(sender, failureLine(name, outcome.getDetail()));
        }
        return outcome;
    }

    /** A failed command's text as the chat has it, or what its detail says when the chat had none. */
    private static String textOf(CommandOutcome outcome) {
        return FailureText.orDetail(outcome.getFailureText(), outcome.getDetail());
    }

    /**
     * The request as its failure lines name it: the verb, and for {@code client} also its step,
     * such as {@code client close}; a step sent to another player's client keeps its
     * {@code for <player>}, such as {@code client for Alex close}. The step's late failure line
     * ({@link InboxClientFailures}) names it the same way and is said to the same requester.
     *
     * @param commandLine the request's command line, such as {@code devtool client close}
     */
    static String requestName(String verb, String commandLine) {
        if (!"client".equals(verb) || commandLine == null) {
            return verb;
        }
        String[] words = commandLine.trim().split("\\s+");
        for (int i = 0; i + 1 < words.length; i++) {
            if ("client".equals(words[i])) {
                if ("for".equals(words[i + 1]) && i + 3 < words.length) {
                    return "client for " + words[i + 2] + " " + words[i + 3];
                }
                return "client " + words[i + 1];
            }
        }
        return verb;
    }

    /** The failure line of a quiet request, worded as a quiet run's. */
    static String failureLine(String name, String detail) {
        return Replies.failureLine("Inbox request '" + name + "'", detail);
    }

    /**
     * Whether a {@code run} started, withdrawing its offer when it did not. Taken means
     * submitted: RunSubCommand takes the offer only after the run is in the scheduler, so a
     * taken offer is a run that will end and be answered by its listener. An offer still
     * pending is withdrawn so it cannot attach to an unrelated run.
     */
    static boolean settleOffer(boolean isRun) {
        boolean started = isRun && !RunCompletion.isPending();
        if (isRun && !started) {
            RunCompletion.take();
        }
        return started;
    }

    /** Writes the result of a {@code run} from the bundle's own counters. */
    static void answerRun(InboxRequest request, BundleExecution execution, boolean discarded,
                          File directory) {
        InboxResult.run(request, execution.getBundleName(), execution.getHash(),
                execution.getExecuted(), execution.getFailed(), execution.getTolerated(),
                execution.getToleratedBuiltIn(), execution.getToleratedDeclared(),
                execution.getTotal(), execution.isStoppedEarly(), execution.getDurationTicks(),
                execution.isSenderLost(), discarded, execution.getFirstFailure())
                // The step to run first, for a failure that names one, so the agent reads it here.
                .with("detail", execution.getFirstFailureDetail())
                .with("failureText", execution.getFirstFailureText())
                .with("resultFile", execution.getResultFile())
                // The key of a run cut off by its operator's death, even when an earlier step's
                // failure is the first one.
                .with("stopKey", BundleExecution.REASON_OPERATOR_DIED.equals(execution.getStopReason())
                        ? BundleExecution.KEY_OPERATOR_DIED : null)
                .writeTo(directory, execution.getResultPath());
    }

    /**
     * The request line, addressed to a root name that is this toolkit's own command: the name
     * when it is ours, else the alias when that is ours, else null.
     */
    static String ownedCommandLine(MinecraftServer server, String devtoolLine) {
        java.util.Map<String, net.minecraft.command.ICommand> commands =
                server.getCommandManager().getCommands();
        if (commands.get(DevToolCommand.NAME) instanceof DevToolCommand) {
            return devtoolLine;
        }
        if (commands.get(DevToolCommand.ALIAS) instanceof DevToolCommand) {
            return DevToolCommand.ALIAS + devtoolLine.substring(DevToolCommand.NAME.length());
        }
        return null;
    }
}
