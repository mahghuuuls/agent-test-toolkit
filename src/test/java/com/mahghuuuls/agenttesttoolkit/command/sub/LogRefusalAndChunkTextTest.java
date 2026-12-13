package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two corrections in what the server writes, run as typed: an unknown log category names the typed
 * word and every valid category, in the message and in its {@code ERROR} beside {@code side}; and a
 * chunk wait that passes at once keeps {@code populated} in its quoted command.
 */
class LogRefusalAndChunkTextTest {

    private static final String ALL_CATEGORIES = "block_place, block_break, entity_spawn, entity_death, entity_damage,"
            + " player_interaction, entity_interaction, item_use, item_pickup, entity_remove, entity_join_cancelled";

    private static final ICommandSender CONSOLE = new ICommandSender() {
        @Override
        public String getName() {
            return "Server";
        }

        @Override
        public boolean canUseCommand(int permLevel, String commandName) {
            return true;
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public MinecraftServer getServer() {
            return null;
        }
    };

    private boolean dimensionListed;

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        if (dimensionListed) {
            GameObjects.unregisterDimension(0);
        }
    }

    @Test
    @DisplayName("an unknown category fails naming the word as typed and the 11 valid names, with no pointer to log status")
    void unknownCategory() {
        CommandException e = assertThrows(CommandException.class,
                () -> new LogSubCommand().execute(null, CONSOLE, new String[] {"Player_Damage", "on"}));
        assertEquals("Unknown logging category: Player_Damage. Valid categories: " + ALL_CATEGORIES + ".",
                e.getMessage());
        assertFalse(e.getMessage().contains("log status"), e.getMessage());
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(1, records.size(), records.toString());
        assertEquals("[DevToolkit][ERROR] side=SERVER message=\"Unknown logging category\" detail=player_damage"
                + " valid=\"" + ALL_CATEGORIES + "\"", records.get(0));
    }

    @Test
    @DisplayName("the valid list is built from the categories, so it holds every one in their order")
    void listFollowsCategories() {
        StringBuilder expected = new StringBuilder();
        int count = 0;
        for (LoggingCategory category : LoggingCategory.values()) {
            expected.append(count++ == 0 ? "" : ", ").append(category.getCategoryName());
        }
        assertEquals(expected.toString(), LogSubCommand.validCategories());
        assertEquals(11, count);
        assertTrue(LogSubCommand.validCategories().contains("entity_damage"));
    }

    @Test
    @DisplayName("an at-once await chunks ... populated keeps populated in its quoted command")
    void populatedKeptInCommand() throws CommandException {
        final WorldServer world = GameObjects.world(0, 100L);
        // The region's chunk and the one toward -X and -Z, loaded and decorated, as the check asks.
        for (int cx = -1; cx <= 0; cx++) {
            for (int cz = -1; cz <= 0; cz++) {
                Chunk chunk = GameObjects.allocate(Chunk.class);
                GameObjects.set(Chunk.class, "isTerrainPopulated", chunk, true);
                world.getChunkProvider().loadedChunks.put(ChunkPos.asLong(cx, cz), chunk);
            }
        }
        GameObjects.registerDimension(world);
        dimensionListed = true;
        MinecraftServer server = GameObjects.allocate(FixtureMismatchCommandTest.FakeServer.class);
        ICommandSender inWorld = new ICommandSender() {
            @Override
            public String getName() {
                return "Server";
            }

            @Override
            public boolean canUseCommand(int permLevel, String commandName) {
                return true;
            }

            @Override
            public World getEntityWorld() {
                return world;
            }

            @Override
            public MinecraftServer getServer() {
                return null;
            }
        };

        new AwaitSubCommand().execute(server, inWorld, new String[] {"chunks", "0", "0", "15", "15", "populated"});
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(1, records.size(), records.toString());
        String await = records.get(0);
        assertTrue(await.contains("[AWAIT]"), await);
        assertTrue(await.contains("command=\"devtool await chunks 0 0 15 15 populated\""), await);
        assertTrue(await.contains("outcome=satisfied"), await);
        assertTrue(await.contains("populated=true"), await);
    }
}
