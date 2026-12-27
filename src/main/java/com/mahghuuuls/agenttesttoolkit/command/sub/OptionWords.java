package com.mahghuuuls.agenttesttoolkit.command.sub;

import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The words of a step split into plain words and {@code name=value} options.
 *
 * <p>Options come after the plain words, each at most once and only those the step knows, so a wrong
 * word is refused instead of being taken for something else.
 */
final class OptionWords {

    private final List<String> plain = new ArrayList<String>();
    private final Map<String, String> options = new LinkedHashMap<String, String>();
    private final String usage;

    /** @param known the option names, without {@code =} */
    OptionWords(String[] args, String usage, String... known) throws CommandException {
        this.usage = usage;
        for (String word : args) {
            String name = null;
            for (String option : known) {
                if (word.toLowerCase(Locale.ROOT).startsWith(option.toLowerCase(Locale.ROOT) + "=")) {
                    name = option;
                }
            }
            if (name != null) {
                if (options.put(name, word.substring(name.length() + 1)) != null) {
                    throw wrong();
                }
            } else if (options.isEmpty()) {
                plain.add(word);
            } else {
                throw wrong();
            }
        }
    }

    WrongUsageException wrong() {
        return new WrongUsageException("/devtool " + usage);
    }

    /** The plain words, exactly {@code count} of them. */
    List<String> plain(int count) throws CommandException {
        if (plain.size() != count) {
            throw wrong();
        }
        return plain;
    }

    int plainCount() {
        return plain.size();
    }

    String text(String name) {
        return options.get(name);
    }

    /** The option as a whole number in the range; null when it was not given. */
    Integer number(String name, int min, int max) throws CommandException {
        String value = options.get(name);
        return value == null ? null : Integer.valueOf(net.minecraft.command.CommandBase.parseInt(value, min, max));
    }

    /** A name for test state and files: letters, digits, {@code _}, {@code -} and {@code .}, at most 64, not starting with a dot. */
    static String name(String word) throws CommandException {
        if (!word.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,63}")) {
            throw new CommandException("[DevToolkit] Not a name: " + word
                    + ". Use letters, digits, _ - and . (at most 64, not a dot first).");
        }
        return word;
    }
}
