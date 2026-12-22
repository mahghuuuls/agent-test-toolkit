package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import net.minecraft.command.CommandException;
import net.minecraft.util.text.TextComponentTranslation;

/** Turns a command's own reading of its words into the check's answer. */
final class WordCheck {

    /** A reader that throws what the command itself would throw for words it does not take. */
    interface Reading {
        void read() throws CommandException;
    }

    private WordCheck() {
    }

    static LineNeeds of(String[] words, Reading reading) {
        try {
            reading.read();
            return LineNeeds.right();
        } catch (CommandException refused) {
            for (String word : words) {
                if (word.startsWith("~")) {
                    // Read here from 0, and in the run from where the player is, so the run may take it.
                    return LineNeeds.wordsNotRead();
                }
            }
            return LineNeeds.wrong(answer(refused));
        }
    }

    private static String answer(CommandException refused) {
        try {
            return new TextComponentTranslation(refused.getMessage(), refused.getErrorObjects()).getUnformattedText();
        } catch (IllegalArgumentException percent) {
            // The message holds a word of the line, and its percent sign is no place for a value.
            return refused.getMessage();
        }
    }

    static LineNeeds wrong(SubCommand command) {
        return LineNeeds.wrong("/devtool " + command.getUsage());
    }
}
