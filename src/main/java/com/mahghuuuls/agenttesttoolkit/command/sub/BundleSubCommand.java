package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCheck;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Lists loaded bundles, shows what one contains, and runs one as {@code devtool run} does.
 *
 * <p>{@code show} matters more than it looks: an agent that wrote a bundle file has no
 * other way to confirm the toolkit parsed it the way it intended, and a silently
 * misinterpreted delay or a dropped command would only surface as a confusing test result.
 */
public final class BundleSubCommand implements SubCommand {

    /** Failure key for a check that found commands that fail as written. */
    public static final String KEY_PROBLEMS = "devtool.bundle.problems";

    /** Problems named in the reply; the log has every one. */
    private static final int SHOWN = 10;

    private static final List<String> ACTIONS = Arrays.asList("list", "show", "check", "run");

    private final BundleCheck.Reader reader;

    /** {@code bundle run} is {@code devtool run} under the bundle commands, with the same words. */
    private final RunSubCommand run = new RunSubCommand();

    /** @param reader says what a command line needs, for {@code check} */
    public BundleSubCommand(BundleCheck.Reader reader) {
        this.reader = reader;
    }

    @Override
    public String getName() {
        return "bundle";
    }

    @Override
    public String getDescription() {
        return "List loaded command bundles, show one's contents, check one without running it, or run one";
    }

    @Override
    public String getUsage() {
        return "bundle <list|show <name>|check <name>|run <name> [quiet=true|false]>";
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if ("run".equals(action)) {
            return run.needs(Arrays.copyOfRange(args, 1, args.length));
        }
        LineNeeds needs = WordCheck.of(args, () -> checkWords(args));
        return "list".equals(action) || args.length < 2 ? needs : needs.namesBundle(args[1]);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (args.length > 0 && !ACTIONS.contains(action)) {
            ToolkitLog.error("Unknown bundle action", action);
        }
        checkWords(args);
        if ("list".equals(action)) {
            list(sender);
        } else if ("show".equals(action)) {
            show(sender, loaded(args[1]));
        } else if ("check".equals(action)) {
            check(server, sender, loaded(args[1]));
        } else {
            run.execute(server, sender, Arrays.copyOfRange(args, 1, args.length));
        }
    }

    private void checkWords(String[] args) throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            // Thrown rather than reported and returned. A command that returns normally counts
            // as a success, so from inside a bundle this would be invisible.
            throw new CommandException(
                    "Unknown bundle action: " + action + ". Expected list, show, check or run.");
        }
        if (("show".equals(action) || "check".equals(action)) && args.length < 2) {
            throw new WrongUsageException("/devtool bundle " + action + " <name>");
        }
    }

    private static BundleDefinition loaded(String name) throws CommandException {
        BundleDefinition bundle = Bundles.registry().get(name);
        if (bundle == null) {
            ToolkitLog.error("Bundle not found", name);
            throw new CommandException("Bundle not found: " + name);
        }
        return bundle;
    }

    /** Writes one record a finding and one with the counts; fails when a command would fail as written. */
    private void check(MinecraftServer server, ICommandSender sender, BundleDefinition bundle) throws CommandException {
        long began = System.nanoTime();
        BundleCheck check = BundleCheck.of(bundle, Bundles.registry()::get, reader, CheckStart.now(server, bundle));
        RecordContext.Snapshot context = RecordContext.snapshot(sender);
        int shown = 0;
        for (BundleCheck.Finding finding : check.getFindings()) {
            ToolkitLog.write(record(context).add("kind", finding.kind.word()).add("bundle", finding.bundle)
                    .add("index", finding.index).add("command", finding.command).add("reason", finding.reason)
                    .add("detail", finding.detail).add("chain", finding.chain));
            if (finding.kind == BundleCheck.Kind.PROBLEM && shown++ < SHOWN) {
                Replies.send(sender, "[DevToolkit] " + finding.bundle + " " + finding.index + ": " + finding.reason
                        + (finding.detail == null ? "" : " (" + finding.detail + ")") + ": " + finding.command);
            }
        }
        int problems = check.count(BundleCheck.Kind.PROBLEM);
        int possible = check.count(BundleCheck.Kind.POSSIBLE);
        int notChecked = check.count(BundleCheck.Kind.NOT_CHECKED);
        // The records above are in the time too: they are part of what the caller waits for.
        ToolkitLog.write(record(context).add("kind", "counts").add("bundle", bundle.getName())
                .add("hash", bundle.getHash()).add("commands", check.getCommands()).add("problems", problems)
                .add("possible", possible).add("notChecked", notChecked)
                .add("millis", (System.nanoTime() - began) / 1000000L));
        String counts = problems + " problem" + (problems == 1 ? "" : "s") + ", " + possible + " possible, " + notChecked
                + " not checked";
        if (problems > 0) {
            throw new CommandException(KEY_PROBLEMS, bundle.getName(), counts);
        }
        Replies.send(sender, "[DevToolkit] " + bundle.getName() + ": " + counts + ", of " + check.getCommands()
                + " commands. No problem found does not mean that the run passes.");
    }

    private static LogRecord record(RecordContext.Snapshot context) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.BUNDLE_CHECK), context);
        SessionStamp.apply(record);
        return record;
    }

    private void list(ICommandSender sender) {
        int count = Bundles.registry().size();
        List<String> problems = Bundles.registry().getProblems();

        if (count == 0) {
            Replies.send(sender, "[DevToolkit] No bundles loaded.");
        } else {
            Replies.send(sender,
                    "[DevToolkit] Loaded bundles (" + count + "):");
            for (BundleDefinition bundle : Bundles.registry().all()) {
                String description = bundle.getDescription() == null ? "" : "  -  " + bundle.getDescription();
                String commandCount = bundle.size() + (bundle.size() == 1 ? " command" : " commands");
                Replies.send(sender,
                        "  " + bundle.getName() + " (" + commandCount + ")" + description);
            }
        }

        // Problems are surfaced alongside the list rather than only at load. A file that failed
        // to parse hours ago is exactly what an agent needs to know when its bundle is missing.
        if (!problems.isEmpty()) {
            Replies.send(sender,
                    "[DevToolkit] " + problems.size() + " load problem"
                            + (problems.size() == 1 ? "" : "s") + ", see the log.");
        }
    }

    private void show(ICommandSender sender, BundleDefinition bundle) {
        Replies.send(sender, "[DevToolkit] " + bundle.getName()
                + "  stopOnFailure=" + bundle.isStopOnFailure()
                + "  commands=" + bundle.size());
        if (bundle.getDescription() != null) {
            Replies.send(sender, "  " + bundle.getDescription());
        }
        int index = 0;
        for (BundleCommand command : bundle.getCommands()) {
            Replies.send(sender, "  " + index + ": " + command);
            index++;
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length <= 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, ACTIONS);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && ("show".equals(action) || "check".equals(action))) {
            return CommandBase.getListOfStringsMatchingLastWord(
                    args, new ArrayList<String>(Bundles.registry().names()));
        }
        if ("run".equals(action)) {
            return run.getTabCompletions(server, sender, Arrays.copyOfRange(args, 1, args.length));
        }
        return Collections.emptyList();
    }
}
