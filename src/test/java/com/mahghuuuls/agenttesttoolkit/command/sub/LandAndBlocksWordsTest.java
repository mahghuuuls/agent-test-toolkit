package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import net.minecraft.command.CommandException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of {@code devtool land} and {@code devtool blocks}, typed, in a bundle check and in an inbox. */
class LandAndBlocksWordsTest {

    private final LandSubCommand land = new LandSubCommand();
    private final BlocksSubCommand blocks = new BlocksSubCommand();

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("a hold reads its area, its dimension and its limit")
    void hold() throws CommandException {
        LandSubCommand.Request request = land.parse(true, words("lava 0 0 -127 511 dimension=-1 waitTicks=99"));
        assertEquals("lava", request.name);
        assertEquals("-127,0..0,511", request.area.toString());
        assertEquals(-1, request.dimension.intValue());
        assertEquals(99, request.waitTicks);
        assertNull(land.parse(true, words("lava 0 0 1 1")).dimension);
        assertEquals(LandSubCommand.DEFAULT_WAIT, land.parse(true, words("lava 0 0 1 1")).waitTicks);
        for (String wrong : new String[] {"lava 0 0 1", "lava 0 0 1 1 1", "lava 0 0 1 x", "la/va 0 0 1 1",
                "lava 0 0 1 1 waitTicks=0", "lava 0 0 1 1 waitTicks=12001", "lava 0 0 1 1 dimension=nether",
                "lava 0 0 1 1 wait=1", "lava 0 0 1 1 dimension=1 dimension=1", "lava 0 0 1 30000001"}) {
            assertThrows(CommandException.class, () -> land.parse(true, words(wrong)), wrong);
        }
        assertThrows(CommandException.class, () -> land.parse(false, words("lava 0 0 1 1 waitTicks=9")), "a watch does not wait");
    }

    @Test
    @DisplayName("a box is refused above its size, with the size it has")
    void sizes() throws CommandException {
        assertEquals(16_777_216L, blocks.parse(words("snapshot a 0 0 0 255 255 255")).box.volume());
        CommandException large = assertThrows(CommandException.class,
                () -> blocks.parse(words("snapshot a 0 0 0 256 255 255")));
        assertEquals(BlocksSubCommand.KEY_TOO_LARGE, large.getMessage());
        assertEquals("16842752 blocks, at most 16777216", large.getErrorObjects()[0]);
        assertEquals(4096L, blocks.parse(words("count 0 0 0 1023 255 1023")).box.chunks());
        assertThrows(CommandException.class, () -> blocks.parse(words("count 0 0 0 1024 255 1023")));
        BlocksSubCommand.Request dark = blocks.parse(words("count 0 0 0 1 1 1 block=lava blockLight=0-7 skyLight=0-0 positions=64"));
        assertEquals(64, dark.places);
        assertEquals("minecraft:lava", dark.only.getBlock().toString());
        for (String wrong : new String[] {"blockLight=7", "blockLight=8-7", "skyLight=0-16", "positions=65", "positions=-1",
                "light=0-7", "blockLight=0-7 blockLight=0-7"}) {
            assertThrows(CommandException.class, () -> blocks.parse(words("count 0 0 0 1 1 1 " + wrong)), wrong);
        }
        for (String wrong : new String[] {"snapshot a 0 -1 0 1 1 1", "snapshot a 0 0 0 1 256 1", "count 0 0 0 1 1 1 states=yes",
                "compare", "compare a limit=1025", "compare a from=", "update lava 0 0 0 1 1", "forget", "forget a b", ""}) {
            assertThrows(CommandException.class, () -> blocks.parse(words(wrong)), wrong);
        }
    }

    @Test
    @DisplayName("an inbox runs what only reads, waited for, and refuses what changes the world with the reason")
    void inbox() {
        InboxRequest count = InboxRequest.parse("r", "blocks count 0 0 0 15 255 15 dimension=-1");
        assertTrue(count.isAccepted());
        assertTrue(count.isWaited());
        assertEquals("devtool blocks count 0 0 0 15 255 15 dimension=-1", count.getCommandLine());
        for (String line : new String[] {"land hold a 0 0 1 1", "land list", "land", "blocks update lava 0 0 0 1 1 1"}) {
            InboxRequest refused = InboxRequest.parse("r", line);
            assertEquals(InboxRequest.REASON_VERB_NOT_ALLOWED, refused.getRefusal(), line);
            assertTrue(refused.getDetail().endsWith("runs only from a bundle, the console or a person"), refused.getDetail());
        }
        InboxRequest wrong = InboxRequest.parse("r", "blocks melt a");
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, wrong.getRefusal());
        assertTrue(wrong.getDetail().startsWith("use: blocks snapshot <name>"));
    }
}
