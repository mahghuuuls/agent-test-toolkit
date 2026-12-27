package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.phase.ServerPhases;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;

import java.io.File;

/** {@code devtool phase start|stop <name>}: how long the server's ticks take between two moments. */
public final class PhaseSubCommand implements SubCommand {

    public static final String KEY_UNKNOWN = "devtool.phase.unknown";
    public static final String KEY_RUNNING = "devtool.phase.running";
    public static final String KEY_TOO_MANY = "devtool.phase.tooMany";

    @Override
    public String getName() {
        return "phase";
    }

    @Override
    public String getDescription() {
        return "Measure every server tick between two moments";
    }

    @Override
    public String getUsage() {
        return "phase <start|stop> <name>";
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    /** @return the phase's name */
    private String parse(String[] args) throws CommandException {
        if (args.length != 2 || !"start".equals(args[0]) && !"stop".equals(args[0])) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        return OptionWords.name(args[1]);
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> parse(args));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        String name = parse(args);
        File results = new File(ToolkitConfigLoader.getConfigDirectory(), "results");
        RecordContext.Snapshot context = RecordContext.snapshot(sender);
        if ("start".equals(args[0])) {
            if (ServerPhases.isRunning(name)) {
                throw new CommandException(KEY_RUNNING, name);
            }
            if (ServerPhases.isFull()) {
                throw new CommandException(KEY_TOO_MANY, name);
            }
            ServerPhases.start(name, results, context);
            Replies.send(sender, "[DevToolkit] Phase '" + name + "' started.");
            return;
        }
        if (!ServerPhases.isRunning(name)) {
            throw new CommandException(KEY_UNKNOWN, name);
        }
        LogRecord record = ServerPhases.stop(name, results, context);
        String longest = record.getFields().get("maxMs");
        Replies.send(sender, "[DevToolkit] Phase '" + name + "': " + record.getFields().get("ticks") + " ticks"
                + (longest == null ? "." : ", mean " + record.getFields().get("avgMs") + " ms, longest " + longest + " ms."));
    }
}
