package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.command.sub.ItemSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.PhaseSubCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** What a bundle check knows of {@code devtool phase} and {@code devtool item} lines. */
class PhaseAndItemNeedsTest {

    @Test
    @DisplayName("right and wrong words are told apart before the run, and no session is needed")
    void words() {
        for (String line : new String[] {"start load", "stop load"}) {
            assertEquals(LineNeeds.Words.RIGHT, new PhaseSubCommand().needs(line.split(" ")).words, line);
            assertFalse(new PhaseSubCommand().needs(line.split(" ")).needsSession);
        }
        for (String line : new String[] {"start", "begin load", "start a b", "start a/b"}) {
            assertEquals(LineNeeds.Words.WRONG, new PhaseSubCommand().needs(line.split(" ")).words, line);
        }
        for (String line : new String[] {"snapshot a", "snapshot a @p", "compare a", "compare a Steve expect=changed"}) {
            assertEquals(LineNeeds.Words.RIGHT, new ItemSubCommand().needs(line.split(" ")).words, line);
        }
        for (String line : new String[] {"snapshot", "snapshot a expect=same x", "compare a expect=equal", "compare a b c",
                "hold a"}) {
            assertEquals(LineNeeds.Words.WRONG, new ItemSubCommand().needs(line.split(" ")).words, line);
        }
    }
}
