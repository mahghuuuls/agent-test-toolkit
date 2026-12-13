package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool inspect attributes [target] [attributeName]} run as typed, on a pig made without
 * the game's constructors: every attribute with its limits through the game's own clamp, one named
 * attribute with its case ignored, an unknown name failing and naming the target, and extra words
 * refused.
 */
class InspectAttributesCommandTest {

    private static final UUID PIG = UUID.fromString("55555555-5555-5555-5555-555555555555");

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

    private MinecraftServer server;

    @BeforeEach
    void setUp() {
        GameObjects.bootstrap();
        EntityPig pig = GameObjects.pig(PIG, 0.5, 64.0, 0.5);
        pig.getAttributeMap().registerAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(10.0);
        pig.getAttributeMap().registerAttribute(SharedMonsterAttributes.ARMOR);
        WorldServer world = GameObjects.world(0, 100L, pig);
        server = GameObjects.allocate(FixtureMismatchCommandTest.FakeServer.class);
        GameObjects.set(MinecraftServer.class, "worlds", server, new WorldServer[] {world});
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
    }

    private List<String> run(String... args) throws CommandException {
        new InspectSubCommand().execute(server, CONSOLE, args);
        return ToolkitLog.capturedForTesting();
    }

    private static List<String> ofType(List<String> records, String type) {
        List<String> out = new ArrayList<String>();
        for (String record : records) {
            if (record.contains("[" + type + "]")) {
                out.add(record);
            }
        }
        return out;
    }

    @Test
    @DisplayName("every attribute, sorted by name, with min, max and ranged from the clamp")
    void everyAttribute() throws CommandException {
        List<String> attributes = ofType(run("attributes", PIG.toString()), "ATTRIBUTE");
        assertEquals(2, attributes.size(), attributes.toString());
        assertTrue(attributes.get(0).contains("name=generic.armor base=0.00 value=0.00 modifiers=0 min=0.00 max=30.00"
                + " ranged=true"), attributes.get(0));
        assertTrue(attributes.get(1).contains("name=generic.maxHealth base=10.00 value=10.00 modifiers=0"
                + " min=1.401298464324817E-45 max=1024.00 ranged=true"), attributes.get(1));
    }

    @Test
    @DisplayName("a named attribute, its case ignored, writes only that attribute")
    void namedAttribute() throws CommandException {
        List<String> records = run("attributes", PIG.toString(), "GENERIC.MAXHEALTH");
        List<String> attributes = ofType(records, "ATTRIBUTE");
        assertEquals(1, attributes.size(), records.toString());
        assertTrue(attributes.get(0).contains("target=minecraft:pig targetUuid=" + PIG + " name=generic.maxHealth"),
                attributes.get(0));
        assertTrue(attributes.get(0).contains("max=1024.00"), attributes.get(0));
    }

    @Test
    @DisplayName("an unknown name fails naming the target, with an ERROR naming the name and the target")
    void unknownName() {
        CommandException e = assertThrows(CommandException.class,
                () -> run("attributes", PIG.toString(), "generic.nothing"));
        assertEquals("[DevToolkit] minecraft:pig " + PIG + " has no attribute named generic.nothing.", e.getMessage());
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(1, records.size(), records.toString());
        assertEquals("[DevToolkit][ERROR] side=SERVER message=\"Unknown attribute\" detail=generic.nothing"
                + " target=minecraft:pig targetUuid=" + PIG, records.get(0));
    }

    @Test
    @DisplayName("a third word is refused before anything is read")
    void extraWords() {
        assertThrows(WrongUsageException.class,
                () -> run("attributes", PIG.toString(), "generic.armor", "extra"));
        assertTrue(ToolkitLog.capturedForTesting().isEmpty());
    }
}
