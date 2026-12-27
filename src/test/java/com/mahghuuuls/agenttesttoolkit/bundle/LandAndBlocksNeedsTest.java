package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.command.sub.BlocksSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.LandSubCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a bundle check knows of {@code devtool land} and {@code devtool blocks} lines. */
class LandAndBlocksNeedsTest {

    private static LineNeeds land(String line) {
        return new LandSubCommand().needs(line.split(" "));
    }

    private static LineNeeds blocks(String line) {
        return new BlocksSubCommand().needs(line.split(" "));
    }

    @Test
    @DisplayName("a hold and a watch need a test session; a release and a list do not")
    void session() {
        assertTrue(land("hold lava 0 0 1 1").needsSession);
        assertTrue(land("watch lava 0 0 1 1").needsSession);
        assertFalse(land("release lava").needsSession);
        assertFalse(land("list").needsSession);
        assertFalse(blocks("snapshot a 0 0 0 1 1 1").needsSession);
    }

    @Test
    @DisplayName("wrong words are found before the run")
    void words() {
        assertEquals(LineNeeds.Words.RIGHT, land("list").words);
        assertEquals(LineNeeds.Words.RIGHT, blocks("compare a from=air to=lava expect=0").words);
        for (String wrong : new String[] {"hold lava 0 0 1", "keep lava 0 0 1 1", "list all"}) {
            assertEquals(LineNeeds.Words.WRONG, land(wrong).words, wrong);
        }
        for (String wrong : new String[] {"compare a expect=-1", "melt a", "snapshot a 0 0 0 256 255 255"}) {
            assertEquals(LineNeeds.Words.WRONG, blocks(wrong).words, wrong);
        }
    }
}
