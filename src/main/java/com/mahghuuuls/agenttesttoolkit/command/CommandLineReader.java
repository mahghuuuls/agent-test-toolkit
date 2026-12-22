package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCheck;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Asks each toolkit command what a line for it needs, finding the command as a run does. */
final class CommandLineReader implements BundleCheck.Reader {

    /** The game's commands that run other commands, so what they change cannot be known. */
    private static final Set<String> RUN_OTHERS = new HashSet<String>(Arrays.asList("execute", "function"));

    private final Map<String, SubCommand> subCommands;

    CommandLineReader(Map<String, SubCommand> subCommands) {
        this.subCommands = subCommands;
    }

    @Override
    public LineNeeds read(String commandLine) {
        // Split as CommandRunner splits it, so a doubled space gives the same empty word here.
        String line = commandLine.startsWith("/") ? commandLine.substring(1) : commandLine;
        String[] words = line.split(" ");
        String root = words.length == 0 ? "" : words[0];
        if (!DevToolCommand.NAME.equals(root) && !DevToolCommand.ALIAS.equals(root)) {
            LineNeeds other = LineNeeds.notToolkit();
            return RUN_OTHERS.contains(root) ? other.unknownEffect() : other;
        }
        if (words.length == 1) {
            return LineNeeds.right();
        }
        SubCommand sub = subCommands.get(words[1].toLowerCase(Locale.ROOT));
        return sub == null ? LineNeeds.wrong(DevToolCommand.unknownText(words[1].toLowerCase(Locale.ROOT),
                subCommands.keySet())) : sub.needs(Arrays.copyOfRange(words, 2, words.length));
    }
}
