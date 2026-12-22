package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.command.DevToolCommand;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool hurt}'s words and refusals, up to the target: the amount, the source and its list
 * of valid names, {@code resetCooldown}, the usage, a target that is not living, the {@code HURT}
 * record built from its values, and the cooldown cleared before the damage call. The game's own
 * damage handling needs a running world and is checked in the game.
 */
class HurtSubCommandTest {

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

    private final HurtSubCommand command = new HurtSubCommand();

    @BeforeEach
    void capture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static String[] words(String line) {
        return line.split(" ");
    }

    private static String onlyRecord() {
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(1, records.size(), records.toString());
        return records.get(0);
    }

    @Test
    @DisplayName("an amount is a finite number above zero; anything else is refused with an ERROR saying why")
    void amounts() throws CommandException {
        assertEquals(4.0F, HurtSubCommand.parseAmount("4"));
        assertEquals(0.5F, HurtSubCommand.parseAmount("0.5"));
        assertEquals(1000000.0F, HurtSubCommand.parseAmount("1e6"));
        String[][] refused = {{"four", "is not a number"}, {"", "is not a number"}, {"NaN", "is not a finite number"},
                {"Infinity", "is not a finite number"}, {"1e40", "is not a finite number"},
                {"0", "must be above zero"}, {"-2", "must be above zero"}, {"1e-50", "must be above zero"}};
        for (String[] bad : refused) {
            ToolkitLog.stopCaptureForTesting();
            ToolkitLog.startCaptureForTesting();
            LoggedRefusal e = assertThrows(LoggedRefusal.class, () -> HurtSubCommand.parseAmount(bad[0]), bad[0]);
            assertTrue(ToolkitLog.capturedForTesting().isEmpty(), "reading writes nothing");
            e.recorded();
            assertTrue(e.getMessage().contains(bad[1]), e.getMessage());
            String error = onlyRecord();
            assertTrue(error.startsWith("[DevToolkit][ERROR] side=SERVER message="), error);
        }
    }

    @Test
    @DisplayName("the source defaults to generic, takes any of the 20 names as the static object, and resetCooldown in either order")
    void sourceAndOptions() throws CommandException {
        HurtSubCommand.Request plain = command.parse(words("@e[type=zombie,c=1] 4"));
        assertEquals("@e[type=zombie,c=1]", plain.target);
        assertEquals(4.0F, plain.amount);
        assertSame(DamageSource.GENERIC, plain.source);
        assertFalse(plain.resetCooldown);

        HurtSubCommand.Request lava = command.parse(words("Alex 2.5 source=lava resetCooldown"));
        assertSame(DamageSource.LAVA, lava.source);
        assertTrue(lava.resetCooldown);
        HurtSubCommand.Request swapped = command.parse(words("Alex 2.5 resetcooldown SOURCE=outOfWorld"));
        assertSame(DamageSource.OUT_OF_WORLD, swapped.source);
        assertTrue(swapped.resetCooldown);
        assertTrue(ToolkitLog.capturedForTesting().isEmpty(), "good words write nothing");
    }

    @Test
    @DisplayName("an unknown source fails, its message and ERROR naming it, and the message lists every valid name")
    void unknownSource() {
        CommandException e = assertThrows(CommandException.class,
                () -> command.execute(null, null, words("Alex 4 source=fire")));
        assertEquals("[DevToolkit] Unknown damage source: fire. Valid sources: generic, magic, inFire, onFire, lava,"
                + " fall, outOfWorld, starve, drown, wither, cactus, inWall, hotFloor, lightningBolt, cramming,"
                + " flyIntoWall, anvil, fallingBlock, dragonBreath, fireworks.", e.getMessage());
        String error = onlyRecord();
        assertTrue(error.contains("side=SERVER message=\"Unknown damage source\" detail=fire"), error);
    }

    @Test
    @DisplayName("a missing amount, a word twice, an unknown word or too many words are the usage")
    void usage() {
        for (String line : new String[] {"Alex", "Alex 4 source=lava source=magic", "Alex 4 resetCooldown resetCooldown",
                "Alex 4 now", "Alex 4 source=lava resetCooldown extra", "Alex 4 force=true"}) {
            assertThrows(WrongUsageException.class, () -> command.parse(words(line)), line);
        }
        assertThrows(WrongUsageException.class, () -> command.parse(new String[0]));
    }

    @Test
    @DisplayName("a target that is not a living entity is refused with an ERROR naming it, before any hit")
    void notLiving() {
        GameObjects.bootstrap();
        UUID uuid = UUID.fromString("44444444-4444-4444-4444-444444444444");
        FixtureMismatchCommandTest.Carrier carrier = GameObjects.allocate(FixtureMismatchCommandTest.Carrier.class);
        GameObjects.set(Entity.class, "entityUniqueID", carrier, uuid);
        GameObjects.set(Entity.class, "tags", carrier, new HashSet<String>());
        WorldServer world = GameObjects.world(0, 100L, carrier);
        MinecraftServer server = GameObjects.allocate(FixtureMismatchCommandTest.FakeServer.class);
        GameObjects.set(MinecraftServer.class, "worlds", server, new WorldServer[] {world});

        CommandException e = assertThrows(CommandException.class,
                () -> command.execute(server, CONSOLE, words(uuid + " 4 source=magic")));
        assertTrue(e.getMessage().contains("is not a living entity"), e.getMessage());
        String error = onlyRecord();
        assertTrue(error.contains("message=\"Hurt target is not a living entity\""), error);
        assertTrue(error.contains(uuid.toString()), error);
        assertFalse(error.contains("[HURT]"), error);
    }

    @Test
    @DisplayName("hurt is registered, and its options complete after the amount")
    void completion() {
        assertEquals(Collections.singletonList("hurt"),
                new DevToolCommand().getTabCompletions(null, CONSOLE, new String[] {"hu"}, null));
        assertEquals(Collections.singletonList("source=lava"),
                command.getTabCompletions(null, CONSOLE, words("Alex 4 source=la")));
        assertEquals(Arrays.asList("source=fall", "source=flyIntoWall", "source=fallingBlock", "source=fireworks"),
                command.getTabCompletions(null, CONSOLE, words("Alex 4 source=f")));
        assertEquals(Collections.singletonList("resetCooldown"),
                command.getTabCompletions(null, CONSOLE, words("Alex 4 source=lava re")));
        assertTrue(command.getTabCompletions(null, CONSOLE, words("Alex 4")).isEmpty(), "the amount has no completion");
    }

    @Test
    @DisplayName("the HURT record lists its fields in order, and spawnProtectionTicks only for a player")
    void record() {
        String pigUuid = "55555555-5555-5555-5555-555555555555";
        LogRecord pig = HurtSubCommand.record(new RecordContext.Snapshot(RecordContext.SERVER, 120L),
                "minecraft:pig", pigUuid, "lava", 4.0F, false, true, 10.0F, 6.0F, null);
        assertEquals("[DevToolkit][HURT] side=SERVER worldTick=120 target=minecraft:pig targetUuid=" + pigUuid
                + " source=lava amount=4.00 resetCooldown=false accepted=true healthBefore=10.00 healthAfter=6.00",
                pig.render());

        String playerUuid = "66666666-6666-6666-6666-666666666666";
        LogRecord player = HurtSubCommand.record(new RecordContext.Snapshot(RecordContext.SERVER, 7L),
                "minecraft:player", playerUuid, "generic", 2.5F, true, false, 20.0F, 20.0F, 55);
        assertEquals("[DevToolkit][HURT] side=SERVER worldTick=7 target=minecraft:player targetUuid=" + playerUuid
                + " source=generic amount=2.50 resetCooldown=true accepted=false healthBefore=20.00"
                + " healthAfter=20.00 spawnProtectionTicks=55", player.render());
    }

    @Test
    @DisplayName("resetCooldown clears the hurt cooldown before the damage call, and without it the cooldown is left")
    void resetCooldownBeforeHit() {
        GameObjects.bootstrap();
        CooldownProbe reset = GameObjects.allocate(CooldownProbe.class);
        reset.hurtResistantTime = 15;
        assertTrue(HurtSubCommand.hit(reset, DamageSource.MAGIC, 3.0F, true));
        assertEquals(0, reset.cooldownAtHit);
        assertSame(DamageSource.MAGIC, reset.sourceAtHit);
        assertEquals(3.0F, reset.amountAtHit);

        CooldownProbe kept = GameObjects.allocate(CooldownProbe.class);
        kept.hurtResistantTime = 15;
        assertTrue(HurtSubCommand.hit(kept, DamageSource.MAGIC, 3.0F, false));
        assertEquals(15, kept.cooldownAtHit);
    }

    /** A living entity whose damage call only notes what it was given and the cooldown at that moment. */
    static final class CooldownProbe extends EntityPig {
        int cooldownAtHit = -1;
        DamageSource sourceAtHit;
        float amountAtHit;

        CooldownProbe() {
            super(null);
        }

        @Override
        public boolean attackEntityFrom(DamageSource source, float amount) {
            cooldownAtHit = hurtResistantTime;
            sourceAtHit = source;
            amountAtHit = amount;
            return true;
        }
    }
}
