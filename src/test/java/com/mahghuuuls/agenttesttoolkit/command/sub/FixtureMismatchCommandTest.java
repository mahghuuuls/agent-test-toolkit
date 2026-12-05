package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.DiagnosticSession;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool fixture list}, {@code clear}, {@code release} and {@code claim} run for real on a
 * handle whose tag a copy carries, as a mod that rebuilds an entity from its NBT leaves it: the
 * pig cached as {@code h} is not loaded, and a new entity with another UUID carries its tag.
 *
 * <p>By default the pig's last place is in an unloaded chunk, since no world is listed for its
 * dimension. Where a test says so, that chunk is loaded and the pig is not there: the pig is
 * gone. The handle is never moved to the copy: {@code list} says {@code mismatch} with both
 * UUIDs, {@code clear} refuses, {@code release} forgets the handle and takes its tag off every
 * loaded carrier without removing any entity, and a {@code claim} of the copy is refused as a
 * copied tag. A carrier with the cached UUID, as after a dimension trip, is still the fixture.
 * Only the world behind the command is replaced: worlds and entities made without running the
 * game's constructors.
 */
class FixtureMismatchCommandTest {

    private static final String SESSION = "s";
    private static final String TAG = "devtool.fx.s.h";
    private static final UUID PIG = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COPY = UUID.fromString("33333333-3333-3333-3333-333333333333");

    /** A plain entity: what the command reads of a carrier is its UUID, tags and life. */
    static final class Carrier extends Entity {
        Carrier(World world) {
            super(world);
        }

        @Override
        protected void entityInit() {
        }

        @Override
        protected void readEntityFromNBT(NBTTagCompound compound) {
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound compound) {
        }
    }

    /** A server that offers only its worlds. */
    abstract static class WorldsOnlyServer extends MinecraftServer {
        WorldsOnlyServer() {
            super(null, null, null, null, null, null, null);
        }
    }

    static final class FakeServer extends WorldsOnlyServer {
        @Override
        public boolean init() {
            return false;
        }

        @Override
        public boolean canStructuresSpawn() {
            return false;
        }

        @Override
        public GameType getGameType() {
            return GameType.CREATIVE;
        }

        @Override
        public EnumDifficulty getDifficulty() {
            return EnumDifficulty.PEACEFUL;
        }

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public int getOpPermissionLevel() {
            return 4;
        }

        @Override
        public boolean shouldBroadcastRconToOps() {
            return false;
        }

        @Override
        public boolean shouldBroadcastConsoleToOps() {
            return false;
        }

        @Override
        public boolean isDedicatedServer() {
            return false;
        }

        @Override
        public boolean shouldUseNativeTransport() {
            return false;
        }

        @Override
        public boolean isCommandBlockEnabled() {
            return false;
        }

        @Override
        public String shareToLAN(GameType type, boolean allowCheats) {
            return null;
        }
    }

    private static final ICommandSender SENDER = new ICommandSender() {
        @Override
        public String getName() {
            return "tester";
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
    private WorldServer world;
    private boolean dimensionListed;

    @BeforeEach
    void setUp() {
        ToolkitState.resetForTesting();
        ToolkitState.setActiveSession(new DiagnosticSession(SESSION));
        // The pig was claimed as h at this place.
        ToolkitState.putFixture("h", PIG.toString());
        ToolkitState.putFixturePlace(PIG.toString(), 0, 10, 64, 10);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
        if (dimensionListed) {
            GameObjects.unregisterDimension(0);
        }
    }

    /** A plain entity with this UUID carrying the handle's tag. */
    private static Carrier carrier(UUID uuid) {
        Carrier carrier = GameObjects.allocate(Carrier.class);
        GameObjects.set(Entity.class, "entityUniqueID", carrier, uuid);
        GameObjects.set(Entity.class, "tags", carrier, new HashSet<String>());
        carrier.addTag(TAG);
        return carrier;
    }

    /** Dimension 0 holding these entities; its chunks are unloaded and it is not listed as loaded. */
    private void worldWith(Entity... entities) {
        world = GameObjects.world(0, 100L, entities);
        server = GameObjects.allocate(FakeServer.class);
        GameObjects.set(MinecraftServer.class, "worlds", server, new WorldServer[] {world});
    }

    /** Lists the world as dimension 0's and loads the chunk of the pig's last place: the pig is gone from it. */
    private void loadPigsPlace() {
        GameObjects.loadChunkAt(world, 10, 10);
        GameObjects.registerDimension(world);
        dimensionListed = true;
    }

    private List<String> run(String... args) throws Exception {
        new FixtureSubCommand().execute(server, SENDER, args);
        return ToolkitLog.capturedForTesting();
    }

    private static String record(List<String> records, String type) {
        for (String record : records) {
            if (record.contains("[" + type + "]")) {
                return record;
            }
        }
        throw new AssertionError("no " + type + " record in " + records);
    }

    private static String fixtureRecord(List<String> records) {
        return record(records, "FIXTURE");
    }

    @Test
    @DisplayName("release of a mismatched handle forgets it, records forgotten with both UUIDs, and untags the copy without removing it")
    void releaseForgetsMismatch() throws Exception {
        Carrier copy = carrier(COPY);
        worldWith(copy);
        String record = fixtureRecord(run("release", "h"));
        assertTrue(record.contains("action=release handle=h uuid=" + PIG), record);
        assertTrue(record.contains("outcome=forgotten carrierUuid=" + COPY + " untagged=1"), record);
        assertNull(ToolkitState.getFixtureUuid("h"), "the handle is forgotten");
        assertFalse(copy.getTags().contains(TAG), "the copy no longer carries the tag");
        assertFalse(copy.isDead, "the copy is left in the world");
    }

    @Test
    @DisplayName("after a release of a mismatch with both entities loaded, a later list does not name the handle and both entities remain")
    void releaseThenListForgetsHandle() throws Exception {
        // The pig is loaded but lost its tag; the copy carries it.
        EntityPig pig = GameObjects.pig(PIG, 10.5, 64.0, 10.5);
        Carrier copy = carrier(COPY);
        worldWith(pig, copy);
        assertTrue(fixtureRecord(run("release", "h")).contains("outcome=forgotten"));
        ToolkitLog.stopCaptureForTesting();
        ToolkitLog.startCaptureForTesting();

        String list = fixtureRecord(run("list"));
        assertTrue(list.contains("action=list fixtures=0"), list);
        assertFalse(list.contains("handle=h"), list);
        assertFalse(pig.isDead, "the pig remains");
        assertFalse(copy.isDead, "the copy remains");
        assertFalse(copy.getTags().contains(TAG));
        assertFalse(pig.getTags().contains(TAG));
    }

    @Test
    @DisplayName("list reports mismatch with both UUIDs and does not move the handle to the copy (pig's place unloaded)")
    void listReportsMismatch() throws Exception {
        worldWith(carrier(COPY));
        String record = fixtureRecord(run("list"));
        assertTrue(record.contains("uuid=" + PIG + " state=mismatch carrierUuid=" + COPY), record);
        assertTrue(record.contains("dimension=0 lastX=10 lastY=64 lastZ=10"), "the pig's last place: " + record);
        assertEquals(PIG.toString(), ToolkitState.getFixtureUuid("h"), "the handle still names the pig");
    }

    @Test
    @DisplayName("with the pig's place loaded and the pig gone, list still reports mismatch and keeps the handle on the pig")
    void listReportsMismatchWithPlaceLoaded() throws Exception {
        worldWith(carrier(COPY));
        loadPigsPlace();
        String record = fixtureRecord(run("list"));
        assertTrue(record.contains("uuid=" + PIG + " state=mismatch carrierUuid=" + COPY), record);
        assertEquals(PIG.toString(), ToolkitState.getFixtureUuid("h"), "the handle still names the pig");
    }

    @Test
    @DisplayName("clear refuses a mismatched handle and removes nothing")
    void clearRefusesMismatch() throws Exception {
        Carrier copy = carrier(COPY);
        worldWith(copy);
        String record = fixtureRecord(run("clear", "h"));
        assertTrue(record.contains("outcome=refused reason=mismatch carrierUuid=" + COPY), record);
        assertFalse(copy.isDead, "the copy is not removed");
        assertTrue(copy.getTags().contains(TAG));
        assertEquals(PIG.toString(), ToolkitState.getFixtureUuid("h"));
    }

    @Test
    @DisplayName("a carrier with the cached UUID, as after a dimension trip, is the fixture: loaded, no mismatch")
    void sameUuidIsLoaded() throws Exception {
        worldWith(carrier(PIG));
        String record = fixtureRecord(run("list"));
        assertTrue(record.contains("uuid=" + PIG + " state=loaded"), record);
        assertFalse(record.contains("carrierUuid"), record);
    }

    @Test
    @DisplayName("claiming the copy is refused as copiedTag, naming the cached handle, its unloaded state and last place, and the carrier")
    void claimOfCopyIsRefused() throws Exception {
        EntityPig copy = GameObjects.pig(COPY, 20.5, 65.0, -4.5);
        copy.addTag(TAG);
        worldWith(copy);
        assertThrows(CommandException.class, () -> run("claim", "other", COPY.toString()));
        List<String> records = ToolkitLog.capturedForTesting();
        String record = fixtureRecord(records);
        assertTrue(record.contains("action=claim handle=other uuid=" + COPY
                + " outcome=refused reason=copiedTag tag=" + TAG + " cachedHandle=h cachedUuid=" + PIG
                + " cachedState=unloaded cachedDimension=0 cachedLastX=10 cachedLastY=64 cachedLastZ=10"
                + " carrierUuid=" + COPY + " carrierEntity=minecraft:pig carrierDimension=0"
                + " carrierPosX=20.50 carrierPosY=65.00 carrierPosZ=-4.50"), record);
        String error = record(records, "ERROR");
        assertTrue(error.contains("cachedHandle=h cachedUuid=" + PIG + " carrierUuid=" + COPY), error);
        assertTrue(copy.getTags().contains(TAG), "nothing is untagged by a refusal");
        assertEquals(PIG.toString(), ToolkitState.getFixtureUuid("h"), "the handle keeps naming the pig");
        assertNull(ToolkitState.getFixtureUuid("other"), "nothing is claimed");
    }

    @Test
    @DisplayName("with the pig's place loaded and the pig gone, the refusal says cachedState=stale")
    void claimOfCopyWithPlaceLoaded() throws Exception {
        EntityPig copy = GameObjects.pig(COPY, 20.5, 65.0, -4.5);
        copy.addTag(TAG);
        worldWith(copy);
        loadPigsPlace();
        assertThrows(CommandException.class, () -> run("claim", "h", COPY.toString()));
        String record = fixtureRecord(ToolkitLog.capturedForTesting());
        assertTrue(record.contains("reason=copiedTag tag=" + TAG + " cachedHandle=h cachedUuid=" + PIG
                + " cachedState=stale"), record);
        assertTrue(record.contains("carrierEntity=minecraft:pig"), record);
    }
}
