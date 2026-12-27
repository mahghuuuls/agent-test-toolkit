package com.mahghuuuls.agenttesttoolkit.hold;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The holds' lives through a fake player source: a hold runs its ticks and ends {@code done},
 * teleports only on a drift, clears the fall distance every tick, and ends early, with its record,
 * when the player leaves, dies, changes dimension, starts riding, is moved away, is released, held
 * again, or when
 * every hold ends at a session's or the server's stop.
 */
class HoldsTest {

    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-00000000a1e1");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-000000000b0b");

    /** A player the test moves; it counts what the hold did to it. */
    private static final class FakePlayer implements Holds.HeldPlayer {
        double x;
        double y;
        double z;
        double yaw;
        double pitch;
        int dimension;
        boolean dead;
        boolean riding;
        int teleports;
        int fallClears;
        /** The server's number of the last teleport, whoever asked for it. */
        int count = 7;
        double fallen;

        @Override
        public boolean isDead() {
            return dead;
        }

        @Override
        public int dimension() {
            return dimension;
        }

        @Override
        public boolean isRiding() {
            return riding;
        }

        @Override
        public double[] place() {
            return new double[] {x, y, z, yaw, pitch};
        }

        @Override
        public void teleport(Hold hold) {
            teleports++;
            count = count == Holds.UNKNOWN_COUNT ? count : count + 1;
            x = hold.getX();
            y = hold.getY();
            z = hold.getZ();
            yaw = hold.getYaw();
            pitch = hold.getPitch();
        }

        @Override
        public int teleportCount() {
            return count;
        }

        @Override
        public double fallen() {
            return fallen;
        }

        @Override
        public void clearFall() {
            fallClears++;
            fallen = 0.0D;
        }

        /** The client fell this far, and the server took each step of it. */
        void fall(double blocks) {
            y -= blocks;
            fallen += blocks;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    }

    private final Map<UUID, FakePlayer> online = new HashMap<UUID, FakePlayer>();
    private final Holds.PlayerSource source = new Holds.PlayerSource() {
        @Override
        public Holds.HeldPlayer find(UUID player) {
            return online.get(player);
        }
    };

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
        online.put(ALEX, new FakePlayer());
        online.put(BOB, new FakePlayer());
    }

    @AfterEach
    void tearDown() {
        Holds.endAll(Holds.REASON_SERVER_STOPPING, null);
        ToolkitLog.stopCaptureForTesting();
    }

    private Hold hold(UUID player, int ticks) {
        Hold hold = new Hold(player, player == ALEX ? "Alex" : "Bob", 0, 5.5D, 70.0D, 5.5D, 90.0F, 0.0F, ticks);
        Holds.start(hold, online.get(player));
        return hold;
    }

    private static List<String> holdRecords() {
        List<String> out = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[HOLD]")) {
                out.add(line);
            }
        }
        return out;
    }

    private static String lastHold() {
        List<String> records = holdRecords();
        return records.isEmpty() ? "" : records.get(records.size() - 1);
    }

    @Test
    @DisplayName("a hold places the player at once, runs its ticks, and ends done with heldTicks and teleports")
    void done() {
        Hold hold = hold(ALEX, 3);
        FakePlayer alex = online.get(ALEX);
        assertEquals(1, alex.teleports, "placed at the start");
        assertTrue(holdRecords().get(0).contains("action=started"), holdRecords().toString());
        assertTrue(holdRecords().get(0).contains("ticks=3"), holdRecords().toString());
        assertTrue(Holds.isHeld(ALEX));
        Holds.tick(source);
        Holds.tick(source);
        assertFalse(hold.isEnded());
        Holds.tick(source);
        assertEquals(Holds.REASON_DONE, hold.getEndReason());
        assertFalse(Holds.isHeld(ALEX));
        assertTrue(lastHold().contains("action=ended") && lastHold().contains("reason=done")
                && lastHold().contains("heldTicks=3") && lastHold().contains("teleports=1"), lastHold());
        // Nothing more happens to a hold that ended.
        Holds.tick(source);
        assertEquals(3, hold.getHeldTicks());
    }

    @Test
    @DisplayName("a teleport only when the player drifted, and the fall distance cleared every tick")
    void teleportsOnlyOnDrift() {
        Hold hold = hold(ALEX, 10);
        FakePlayer alex = online.get(ALEX);
        Holds.tick(source);
        assertEquals(1, alex.teleports, "in place: no teleport");
        alex.y -= 0.08D;
        Holds.tick(source);
        assertEquals(2, alex.teleports, "fell a little: put back");
        alex.yaw += 30.0D;
        Holds.tick(source);
        assertEquals(3, alex.teleports, "turned: put back");
        assertEquals(3, hold.getTeleports());
        assertEquals(4, alex.fallClears, "at the start and every tick");
        assertEquals(3, hold.getHeldTicks());
    }

    @Test
    @DisplayName("ends left, died, dimensionChanged and moved as the player is then, each with its record")
    void earlyEnds() {
        Hold left = hold(ALEX, 100);
        online.remove(ALEX);
        Holds.tick(source);
        assertEquals(Holds.REASON_LEFT, left.getEndReason());
        assertTrue(lastHold().contains("reason=left"), lastHold());

        online.put(ALEX, new FakePlayer());
        Hold died = hold(ALEX, 100);
        online.get(ALEX).dead = true;
        Holds.tick(source);
        assertEquals(Holds.REASON_DIED, died.getEndReason());
        assertTrue(lastHold().contains("reason=died") && lastHold().contains("heldTicks=0"), lastHold());

        online.put(ALEX, new FakePlayer());
        Hold changed = hold(ALEX, 100);
        Holds.tick(source);
        online.get(ALEX).dimension = -1;
        Holds.tick(source);
        assertEquals(Holds.REASON_DIMENSION_CHANGED, changed.getEndReason());
        assertTrue(lastHold().contains("heldTicks=1"), lastHold());

        Hold moved = hold(ALEX, 100);
        online.get(ALEX).dimension = 0;
        online.get(ALEX).x += 3.0D;
        Holds.tick(source);
        assertEquals(Holds.REASON_MOVED, moved.getEndReason());
        assertEquals(1, moved.getTeleports(), "a move away is not undone");
        assertFalse(Holds.isHeld(ALEX));
    }

    @Test
    @DisplayName("a long fall while the server stood still puts the player back and the hold goes on")
    void longFall() {
        Hold hold = hold(ALEX, 100);
        FakePlayer alex = online.get(ALEX);
        Holds.tick(source);
        alex.fall(4.5D);
        Holds.tick(source);
        assertNull(hold.getEndReason(), "nothing moved the player");
        assertEquals(70.0D, alex.y, 0.0D, "put back");
        assertEquals(2, hold.getTeleports());

        // Landed on the way: the counted fall is gone, and still nothing teleported them.
        alex.fall(6.0D);
        alex.fallen = 0.0D;
        Holds.tick(source);
        assertNull(hold.getEndReason(), "landed");
        assertEquals(70.0D, alex.y, 0.0D);

        // The server corrected a client that fell too far at once: a teleport to a place on the way down.
        alex.fall(9.8D);
        alex.count++;
        Holds.tick(source);
        assertNull(hold.getEndReason(), "corrected on the way down");
        assertEquals(70.0D, alex.y, 0.0D);
    }

    @Test
    @DisplayName("a server that stands still right after the start puts a landed player back too")
    void landedBeforeTheFirstTick() {
        Hold hold = hold(ALEX, 100);
        FakePlayer alex = online.get(ALEX);
        alex.fall(6.0D);
        alex.fallen = 0.0D;
        Holds.tick(source);
        assertNull(hold.getEndReason());
        assertEquals(70.0D, alex.y, 0.0D);
    }

    @Test
    @DisplayName("a teleport straight down still ends the hold moved, and so does one that cannot be told from it")
    void movedDown() {
        Hold down = hold(ALEX, 100);
        FakePlayer alex = online.get(ALEX);
        Holds.tick(source);
        alex.fall(0.08D);
        alex.y -= 5.0D;
        alex.count++;
        Holds.tick(source);
        assertEquals(Holds.REASON_MOVED, down.getEndReason());
        assertEquals(1, down.getTeleports(), "a move away is not undone");

        // The count cannot be read: only a fall the server counted is a fall.
        alex.count = Holds.UNKNOWN_COUNT;
        Hold unknown = hold(ALEX, 100);
        alex.fall(5.0D);
        Holds.tick(source);
        assertNull(unknown.getEndReason(), "counted");
        alex.y -= 5.0D;
        Holds.tick(source);
        assertEquals(Holds.REASON_MOVED, unknown.getEndReason(), "not counted");
    }

    @Test
    @DisplayName("a teleport that leaves the player in place is not remembered against a later fall")
    void teleportInPlace() {
        Hold hold = hold(ALEX, 100);
        FakePlayer alex = online.get(ALEX);
        // The server sends a teleport again when a client is slow to confirm it.
        alex.count++;
        Holds.tick(source);
        alex.fall(6.0D);
        alex.fallen = 0.0D;
        Holds.tick(source);
        assertNull(hold.getEndReason());
        assertEquals(70.0D, alex.y, 0.0D);
    }

    @Test
    @DisplayName("ends riding when the player starts riding, before a drift or a move is judged, with no teleport")
    void riding() {
        Hold hold = hold(ALEX, 100);
        FakePlayer alex = online.get(ALEX);
        Holds.tick(source);
        alex.riding = true;
        // A vehicle sets its rider's place: off by a little, or carried more than 2 blocks away.
        alex.x += 3.0D;
        Holds.tick(source);
        assertEquals(Holds.REASON_RIDING, hold.getEndReason());
        assertEquals(1, alex.teleports, "the rider is not put back");
        assertFalse(Holds.isHeld(ALEX));
        assertTrue(lastHold().contains("reason=riding") && lastHold().contains("heldTicks=1"), lastHold());

        Hold again = hold(ALEX, 100);
        alex.y -= 0.5D;
        Holds.tick(source);
        assertEquals(Holds.REASON_RIDING, again.getEndReason(), "a small drift while riding ends it too");
    }

    @Test
    @DisplayName("forgotten without a record as a server starts")
    void clearedAtStart() {
        hold(ALEX, 100);
        int records = holdRecords().size();
        Holds.clear();
        assertFalse(Holds.any());
        assertEquals(records, holdRecords().size(), "no record for a hold of a world that is gone");
    }

    @Test
    @DisplayName("released, replaced by a new hold of the same player, and every hold ended at a stop")
    void releasedReplacedStopped() {
        Hold first = hold(ALEX, 100);
        Hold second = hold(ALEX, 50);
        assertEquals(Holds.REASON_REPLACED, first.getEndReason());
        assertNull(second.getEndReason());
        assertTrue(Holds.isHeld(ALEX));

        assertEquals(second, Holds.release(ALEX, RecordContext.Snapshot.NONE));
        assertEquals(Holds.REASON_RELEASED, second.getEndReason());
        assertNull(Holds.release(ALEX, RecordContext.Snapshot.NONE), "nothing left to release");

        Hold alex = hold(ALEX, 100);
        Hold bob = hold(BOB, 100);
        Holds.endAll(Holds.REASON_SESSION_STOPPED, source);
        assertEquals(Holds.REASON_SESSION_STOPPED, alex.getEndReason());
        assertEquals(Holds.REASON_SESSION_STOPPED, bob.getEndReason());
        assertFalse(Holds.any());
        assertTrue(lastHold().contains("reason=sessionStopped"), lastHold());
    }

    @Test
    @DisplayName("a hold of 1 to 1200 ticks is accepted; 0 and 1201 are not")
    void tickBounds() {
        new Hold(ALEX, "Alex", 0, 0, 0, 0, 0, 0, 1);
        new Hold(ALEX, "Alex", 0, 0, 0, 0, 0, 0, Holds.MAX_TICKS);
        assertEquals(1200, Holds.MAX_TICKS);
        boolean refused = false;
        try {
            new Hold(ALEX, "Alex", 0, 0, 0, 0, 0, 0, 1201);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        assertTrue(refused);
    }
}
