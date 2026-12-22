package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCallStack;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SenderContextSource;
import com.mahghuuuls.agenttesttoolkit.command.ServerCommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Runs a loaded bundle's commands in order, as the caller.
 *
 * <p>The commands do not run inside this method. The execution is handed to the scheduler and
 * advanced on the server tick, which is what lets per-command delays and nested bundles extend
 * the same machinery rather than replacing a loop written here.
 *
 * <p>Permission context is preserved by construction: the original sender is passed through to
 * the command manager. A bundle is a convenience for typing commands, never a way to run
 * commands the caller could not have typed.
 */
public final class RunSubCommand implements SubCommand {

    @Override
    public String getName() {
        return "run";
    }

    @Override
    public String getDescription() {
        return "Run a loaded command bundle";
    }

    @Override
    public String getUsage() {
        return "run <bundle> [quiet=true|false]";
    }

    @Override
    public boolean requiresPlayer() {
        // The console must be able to run bundles: a headless setup routine is one of the
        // things they are for.
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> readQuiet(args)).runs(args.length == 0 ? null : args[0]);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        Boolean quietWord = readQuiet(args);
        if (server != null && !server.isCallingFromMinecraftThread()) {
            // RCON runs commands on its own thread. The scheduler and the run channel are
            // server-thread state, so a bundle started from there could be taken for a nested
            // run of whatever the server thread is advancing. Refused, with a way forward.
            ToolkitLog.error("Bundle refused off the server thread", args[0]);
            throw new CommandException("[DevToolkit] devtool run must be called on the server "
                    + "thread. RCON runs commands on its own thread; use the console or the inbox.");
        }

        String name = args[0];
        BundleDefinition bundle = Bundles.registry().get(name);
        if (bundle == null) {
            // Thrown, not reported and returned. A command that returns normally counts as a
            // success, so a bundle naming a bundle that does not exist would report failed=0
            // and carry on with a world that was never prepared.
            ToolkitLog.error("Bundle not found", name);
            throw new CommandException("Bundle not found: " + name);
        }

        // Non-null only when this command was dispatched by a bundle that is mid-advance,
        // which is the only way to tell a nested run from one the operator typed.
        BundleExecution parent = Bundles.scheduler().getCurrentExecution();

        // A run whose operator is dead and may not be fails at its start and runs no step, so it
        // must not restore a scenario checkpoint first: the checkpoint stays for a later run.
        net.minecraft.entity.player.EntityPlayer runsAs = com.mahghuuuls.agenttesttoolkit.command.Senders.asPlayer(sender);
        boolean failsAtStart = BundleExecution.failsAtStart(isDead(runsAs), bundle, parent);

        // A standing scenario checkpoint decides whether this bundle may run at all. Asked
        // before anything is submitted, so a refused run leaves no start record behind. A
        // nested run is not asked: its parent already was, and a resume bundle built from
        // sub-bundles must be able to run them.
        if (parent == null && !failsAtStart) {
            com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot context =
                    com.mahghuuuls.agenttesttoolkit.logging.RecordContext.snapshot(sender);
            com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.Decision decision =
                    com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.decide(server, bundle);
            if (decision != null && decision.isRefused()) {
                com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.record(decision, bundle, 0, context);
                throw new CommandException(com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.KEY_MISMATCH,
                        decision.refusal + ": expected '" + decision.checkpoint.getNextBundle() + "' ("
                                + com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.abbrev(decision.checkpoint.getNextHash())
                                + "...), offered '" + bundle.getName() + "' ("
                                + com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.abbrev(bundle.getHash()) + "...)");
            }
            if (decision != null) {
                int restored = com.mahghuuuls.agenttesttoolkit.command.ScenarioResume.restore(decision.checkpoint, context);
                com.mahghuuuls.agenttesttoolkit.scenario.Scenarios.record(decision, bundle, restored, context);
            }
        }

        BundleCallStack stack;
        if (parent == null) {
            stack = BundleCallStack.root(bundle.getName());
        } else {
            String rejection = parent.getCallStack().rejectionReason(bundle.getName());
            if (rejection != null) {
                // Thrown rather than reported quietly, so the command manager registers a
                // failure and the parent counts it as a failed command. A cycle or an
                // over-deep chain must fail explicitly, and nothing may recurse.
                ToolkitLog.error("Nested bundle refused", rejection);
                throw new CommandException(rejection);
            }
            stack = parent.getCallStack().push(bundle.getName());
        }

        // A nested run answers to the same inbox request as its parent, so its result file can
        // be matched to that request too.
        String requestId = com.mahghuuuls.agenttesttoolkit.bundle.RunOrigin.requestIdFor(parent != null,
                parent == null ? null : parent.getOrigin(),
                com.mahghuuuls.agenttesttoolkit.command.RunChannel.requestId());
        String channel = parent == null ? com.mahghuuuls.agenttesttoolkit.command.RunChannel.of(sender)
                : com.mahghuuuls.agenttesttoolkit.bundle.RunOrigin.NESTED;
        BundleExecution execution = startRun(server, sender, bundle, stack, parent, channel, requestId, quietWord,
                true);
        if (parent == null) {
            // Taken only once the run is submitted, so a caller that offered a listener, the
            // inbox, can treat "taken" as "this run exists and will end".
            execution.addCompletionListener(com.mahghuuuls.agenttesttoolkit.command.RunCompletion.take());
        }

        if (parent != null) {
            // The parent parks here. A child may itself contain delays, so it cannot be run to
            // completion inside this call; folding its outcome in when it finishes is what
            // makes a child's failure count as one failed command in the parent.
            parent.awaitChild(execution);
        }

        // Judged by the new run, not by whatever started it: a quiet run started by a person
        // keeps even this line out of the chat, and counts it.
        QuietScope.enter(execution);
        try {
            Replies.send(sender, "[DevToolkit] Running bundle '"
                    + bundle.getName() + "' (" + bundle.size()
                    + (bundle.size() == 1 ? " command" : " commands") + ").");
        } finally {
            QuietScope.exit();
        }
    }

    /**
     * Tells a new run which player it acts as, and whether that player is dead now; the rules
     * that follow are the run's own ({@link BundleExecution#bindOperator}).
     *
     * @param parent the run that started this one, or null for a top-level run
     */
    public static void bindOperator(BundleExecution execution, ICommandSender sender, BundleExecution parent) {
        net.minecraft.entity.player.EntityPlayer runsAs = com.mahghuuuls.agenttesttoolkit.command.Senders.asPlayer(sender);
        execution.bindOperator(runsAs == null ? null : runsAs.getUniqueID(), isDead(runsAs), parent);
    }

    /**
     * Gives a new run the random-tick watch of its world-time waits: the run's dimension and its
     * arena, or its operator's chunk, are checked while it waits for the world to change.
     */
    public static void watchWorldTicks(BundleExecution execution, MinecraftServer server, ICommandSender sender) {
        if (server == null) {
            return;
        }
        net.minecraft.entity.player.EntityPlayer player = com.mahghuuuls.agenttesttoolkit.command.Senders.asPlayer(sender);
        execution.watchWorldTicks(com.mahghuuuls.agenttesttoolkit.wait.RandomTickWatch.factory(server,
                player == null ? null : player.getUniqueID(), sender,
                new com.mahghuuuls.agenttesttoolkit.arena.ArenaBoundsSource(server)));
    }

    /**
     * Starts a top-level run of a bundle built in code rather than loaded from a file: the one-step
     * run that answers a single inbox request whose client step waits for the client's answer.
     * It starts through the same steps as a typed top-level run ({@link #startRun}): as this
     * sender, with its origin from the current run channel and request, its quietness as an
     * unmarked run of that channel, its start record, and the scheduler; the caller listens for
     * its end. Deliberately unlike {@code devtool run}: no scenario checkpoint is asked, since the
     * request is one step the sender could type, not a bundle of the scenario; no result file,
     * since the inbox answer is the result; and no "Running bundle" reply, since the request runs
     * quietly. Server thread only.
     */
    public static BundleExecution startBuiltRun(MinecraftServer server, ICommandSender sender, BundleDefinition bundle) {
        return startRun(server, sender, bundle, BundleCallStack.root(bundle.getName()), null,
                com.mahghuuuls.agenttesttoolkit.command.RunChannel.of(sender),
                com.mahghuuuls.agenttesttoolkit.command.RunChannel.requestId(), null, false);
    }

    /**
     * The start steps every run shares, in their order: the execution as this sender, its call
     * stack, operator and world-tick watch, its origin and quietness (decided before the start
     * record, which says them), the result file when asked and allowed, the start record (written
     * before the first command dispatches, so events caused by the bundle fall inside the
     * boundary), and the scheduler.
     *
     * @param parent     the run that started this one, or null for a top-level run
     * @param quietWord  the command's {@code quiet=} word, or null
     * @param resultFile whether a bundle asking for a result file gets one
     */
    private static BundleExecution startRun(MinecraftServer server, ICommandSender sender, BundleDefinition bundle,
                                            BundleCallStack stack, BundleExecution parent, String channel,
                                            String requestId, Boolean quietWord, boolean resultFile) {
        BundleExecution execution = new BundleExecution(bundle,
                new ServerCommandDispatcher(server, sender),
                new SenderContextSource(sender));
        execution.setCallStack(stack);
        bindOperator(execution, sender, parent);
        watchWorldTicks(execution, server, sender);
        execution.setOrigin(new com.mahghuuuls.agenttesttoolkit.bundle.RunOrigin(sender.getName(),
                channel, com.mahghuuuls.agenttesttoolkit.command.DevToolCommand.PERMISSION_LEVEL, requestId));
        execution.setQuiet(quietFor(quietWord, bundle.getQuiet(), parent, channel));
        if (resultFile && bundle.isResultRequested()) {
            attachResultFile(execution, server);
        }
        BundleRecorder.recordStart(execution);
        Bundles.scheduler().submit(execution);
        return execution;
    }

    /**
     * Attaches the result file before the start record, so the file covers the whole run. The
     * directory sits beside the configuration, like the bundles themselves, so a fresh test world
     * does not lose it.
     */
    private static void attachResultFile(BundleExecution execution, MinecraftServer server) {
        java.io.File configDir = com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader.getConfigDirectory();
        com.mahghuuuls.agenttesttoolkit.state.OperatorBinding operator =
                com.mahghuuuls.agenttesttoolkit.state.ToolkitState.getOperator();
        // The wall-clock start and the save folder say which launch and world the file came
        // from; two runs of a bundle at the same tick still share its name, the later
        // overwriting the earlier.
        execution.attachSink(new com.mahghuuuls.agenttesttoolkit.results.BundleResultCollector(
                configDir == null ? null : new java.io.File(configDir, "results"),
                operator == null ? null : operator.getName(),
                System.currentTimeMillis(), server == null ? null : server.getFolderName()));
    }

    /** A player on the death screen: health at zero, or already removed as dead. False for none. */
    private static boolean isDead(net.minecraft.entity.player.EntityPlayer player) {
        return player != null && (player.getHealth() <= 0.0F || player.isDead);
    }

    /**
     * Whether a run started here is quiet. The word on this command is the run's own wish and
     * outranks the bundle file's; either outranks the parent, and a nested run with neither
     * follows its parent; a top-level run with neither is quiet when the inbox started it.
     *
     * @param word     the command's {@code quiet=} word, or null
     * @param file     the bundle file's {@code quiet}, or null
     * @param parent   the run that started this one, or null for a top-level run
     * @param channel  the channel the run is recorded with
     */
    static boolean quietFor(Boolean word, Boolean file, BundleExecution parent, String channel) {
        return QuietScope.decide(word != null ? word : file,
                parent == null ? null : Boolean.valueOf(parent.isQuiet()), channel);
    }

    private static final String QUIET_PREFIX = "quiet=";

    private Boolean readQuiet(String[] args) throws WrongUsageException {
        if (args.length == 0 || args.length > 2) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        return quietWord(args);
    }

    /**
     * The run's own {@code quiet=true|false}, the word after the bundle name; null when not given.
     *
     * @throws WrongUsageException for any other second word
     */
    static Boolean quietWord(String[] args) throws WrongUsageException {
        if (args.length < 2) {
            return null;
        }
        String word = args[1].toLowerCase(java.util.Locale.ROOT);
        if ((QUIET_PREFIX + "true").equals(word)) {
            return Boolean.TRUE;
        }
        if ((QUIET_PREFIX + "false").equals(word)) {
            return Boolean.FALSE;
        }
        throw new WrongUsageException("/devtool run <bundle> [quiet=true|false]");
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                          String[] args) {
        if (args.length <= 1) {
            return CommandBase.getListOfStringsMatchingLastWord(
                    args, new ArrayList<String>(Bundles.registry().names()));
        }
        if (args.length == 2) {
            return CommandBase.getListOfStringsMatchingLastWord(args, "quiet=true", "quiet=false");
        }
        return Collections.emptyList();
    }
}
