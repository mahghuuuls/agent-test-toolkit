package com.mahghuuuls.agenttesttoolkit.logging;

import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.text.TextComponentTranslation;

import java.util.regex.Pattern;

/**
 * The text of a failed command as a person reads it in the chat, on one line, with its values
 * filled in. A command's error is a translation key and a list of values, and the key alone loses
 * the values.
 *
 * <p>Only for reading: the words follow the game's language, so what a failure is decided by stays
 * its key.
 */
public final class FailureText {

    /** Longer texts are cut: a record is one line that people and programs read. */
    static final int MAX_LENGTH = 500;
    private static final String CUT = "...";
    private static final String KEY_USAGE = "commands.generic.usage";
    private static final Pattern COLOUR = Pattern.compile("\u00a7[0-9a-fk-orA-FK-OR]?");
    private static final Pattern NOT_ONE_LINE = Pattern.compile("[\\s\\p{Cntrl}]+");

    private FailureText() {
    }

    /** The text of a command's error; a wrong usage has the usage line inside the game's own sentence. */
    public static String of(CommandException error) {
        if (error instanceof WrongUsageException) {
            return of(KEY_USAGE, new Object[] {component(error.getMessage(), error.getErrorObjects())});
        }
        return of(error.getMessage(), error.getErrorObjects());
    }

    /** The text of a key with its values; null when there is none or another mod's value cannot be read. */
    public static String of(String key, Object[] values) {
        if (key == null) {
            return null;
        }
        try {
            return line(component(key, values).getUnformattedText());
        } catch (RuntimeException unreadable) {
            // A value is another mod's object: a report of a failure must not fail for it.
            return null;
        }
    }

    /** A text on one line, without colour codes and not longer than a record may carry; null for an empty one. */
    public static String line(String text) {
        if (text == null) {
            return null;
        }
        String line = NOT_ONE_LINE.matcher(COLOUR.matcher(text).replaceAll("")).replaceAll(" ").trim();
        if (line.isEmpty()) {
            return null;
        }
        return line.length() <= MAX_LENGTH ? line : line.substring(0, MAX_LENGTH - CUT.length()) + CUT;
    }

    /** The text, or for a failure that said nothing in the chat what its detail says. */
    public static String orDetail(String text, String detail) {
        return text != null ? text : line(detail);
    }

    private static TextComponentTranslation component(String key, Object[] values) {
        return new TextComponentTranslation(key == null ? "" : key, values == null ? new Object[0] : values);
    }
}
