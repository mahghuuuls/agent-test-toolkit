package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import net.minecraft.command.CommandException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The hold of client steps for a pending teleport, driven tick by tick with a stand-in for the
 * game's players: a turn held while pending and sent once no teleport has been pending for two tick
 * ends, the player's other steps held behind it in order, failed after the longest hold, dropped
 * when the player leaves or the waiting bundle gives up, and the condition a bundle parks on.
 */
class DeferredSendsTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000d2");

    private final List<String> events = new ArrayList<String>();
    private TeleportPending.State teleport;
    private boolean online;

    private final DeferredSends.Probe probe = new DeferredSends.Probe() {
        @Override
        public boolean online(UUID player) {
            return online;
        }

        @Override
        public TeleportPending.State teleport(UUID player) {
            return PLAYER.equals(player) ? teleport : TeleportPending.State.NONE;
        }
    };

    @BeforeEach
    void setUp() {
        DeferredSends.resetForTesting();
        events.clear();
        teleport = TeleportPending.State.PENDING;
        online = true;
    }

    @AfterEach
    void tearDown() {
        DeferredSends.resetForTesting();
    }

    /** A step that notes how it ended under a name. */
    private DeferredSends.Send step(final String name) {
        return new DeferredSends.Send() {
            @Override
            public void send(int heldTicks) {
                events.add("sent " + name + " " + heldTicks);
            }

            @Override
            public void notSent(DeferredSends.Held held) {
                events.add("notSent " + name + " " + held.getKey() + " " + held.getDetail());
            }

            @Override
            public void dropped() {
                events.add("dropped " + name);
            }
        };
    }

    private void ticks(TeleportPending.State... states) {
        for (TeleportPending.State state : states) {
            teleport = state;
            DeferredSends.tick(probe);
        }
    }

    private static final TeleportPending.State P = TeleportPending.State.PENDING;
    private static final TeleportPending.State N = TeleportPending.State.NONE;

    @Test
    @DisplayName("the decision: a turn holds while pending, sends after two clear tick ends or at once when unknown, fails at 40; others follow the steps ahead")
    void decide() {
        assertEquals(DeferredSends.Action.HOLD, DeferredSends.decide(true, P, 1, 0, false, false));
        assertEquals(DeferredSends.Action.FAIL, DeferredSends.decide(true, P, 40, 0, false, false));
        assertEquals(DeferredSends.Action.HOLD, DeferredSends.decide(true, N, 2, 1, false, false));
        assertEquals(DeferredSends.Action.SEND, DeferredSends.decide(true, N, 3, 2, false, false));
        assertEquals(DeferredSends.Action.SEND, DeferredSends.decide(true, N, 40, 1, false, false),
                "nothing pending at the last tick: sent rather than failed for a teleport");
        assertEquals(DeferredSends.Action.SEND, DeferredSends.decide(true, TeleportPending.State.UNKNOWN, 1, 1,
                false, false));
        assertEquals(DeferredSends.Action.SEND, DeferredSends.decide(false, null, 1, 0, false, false));
        assertEquals(DeferredSends.Action.HOLD, DeferredSends.decide(false, null, 5, 0, true, false));
        assertEquals(DeferredSends.Action.FAIL, DeferredSends.decide(false, null, 40, 0, true, false));
        assertEquals(DeferredSends.Action.FAIL, DeferredSends.decide(false, null, 3, 0, false, true));
    }

    @Test
    @DisplayName("AD-3's order: pending, confirmed, pending again after the server's position check, settled; sent only once settled")
    void reportedOrder() {
        DeferredSends.Held held = DeferredSends.hold(PLAYER, true, step("look"));
        ticks(P);
        ticks(N);
        assertTrue(events.isEmpty(), "one clear tick end is not settled: the position check may still come");
        ticks(P);
        assertTrue(events.isEmpty(), "pending again after a move found too long");
        ticks(N);
        assertTrue(events.isEmpty());
        ticks(N);
        assertEquals(Arrays.asList("sent look 5"), events);
        assertEquals(DeferredSends.State.SENT, held.getState());
        ticks(N, N);
        assertEquals(1, events.size(), "sent once");
        assertFalse(DeferredSends.isHolding(PLAYER));
    }

    @Test
    @DisplayName("a teleport pending for 40 ticks fails the turn and the steps held behind it, and none is sent")
    void timedOut() {
        DeferredSends.hold(PLAYER, true, step("look"));
        ticks(P, P, P);
        DeferredSends.Held use = DeferredSends.hold(PLAYER, false, step("use"));
        for (int i = 3; i < DeferredSends.MAX_HOLD_TICKS; i++) {
            ticks(P);
        }
        assertEquals(Arrays.asList("notSent look devtool.client.teleportPending heldForTeleport=40",
                "notSent use devtool.client.teleportPending heldForTeleport=37"), events);
        assertEquals(DeferredSends.State.FAILED, use.getState());
        ticks(N, N, N);
        assertEquals(2, events.size(), "never sent afterwards");
    }

    @Test
    @DisplayName("a player's steps go in the order asked, a click right after its turn; another player's step is not held by them")
    void order() {
        DeferredSends.hold(PLAYER, true, step("look"));
        DeferredSends.hold(PLAYER, false, step("use"));
        DeferredSends.hold(OTHER, false, step("other"));
        ticks(P);
        assertEquals(Arrays.asList("sent other 1"), events, "another player's step goes at once");
        ticks(N, N);
        assertEquals(Arrays.asList("sent other 1", "sent look 3", "sent use 3"), events);
    }

    @Test
    @DisplayName("a released queue sends at most 16 steps of a player in a tick, the rest in order on the next, none failed for it")
    void sendLimit() {
        DeferredSends.hold(PLAYER, true, step("look"));
        for (int i = 1; i <= 20; i++) {
            DeferredSends.hold(PLAYER, false, step("s" + i));
        }
        for (int i = 0; i < DeferredSends.MAX_HOLD_TICKS - 2; i++) {
            ticks(P);
        }
        ticks(N, N);
        assertEquals(DeferredSends.MAX_SENT_PER_TICK, events.size());
        assertEquals("sent look 40", events.get(0));
        assertEquals("sent s15 40", events.get(15));
        ticks(N);
        assertEquals(21, events.size());
        assertEquals("sent s16 41", events.get(16), "the rest next tick, in order, past the longest hold");
        assertEquals("sent s20 41", events.get(20));
        assertFalse(DeferredSends.isHolding(PLAYER));
    }

    @Test
    @DisplayName("the player gone drops their held steps and tells each once; a cancelled step is told nothing")
    void playerGone() {
        DeferredSends.Held held = DeferredSends.hold(PLAYER, true, step("look"));
        online = false;
        ticks(N);
        assertEquals(DeferredSends.State.DROPPED, held.getState());
        assertEquals(Collections.singletonList("dropped look"), events);
        online = true;
        ticks(N, N);
        assertEquals(1, events.size());
        DeferredSends.Held second = DeferredSends.hold(PLAYER, true, step("face"));
        DeferredSends.loggedOut(PLAYER);
        assertEquals(DeferredSends.State.DROPPED, second.getState());
        assertEquals(Arrays.asList("dropped look", "dropped face"), events);
        DeferredSends.Held third = DeferredSends.hold(PLAYER, true, step("cancelled"));
        DeferredSends.cancel(third);
        DeferredSends.loggedOut(PLAYER);
        assertEquals(2, events.size(), "a cancelled step is not told it was dropped");
    }

    @Test
    @DisplayName("a send refused at its moment fails with the refusal's key and arguments")
    void refusedAtSend() {
        DeferredSends.Held held = DeferredSends.hold(PLAYER, true, new DeferredSends.Send() {
            @Override
            public void send(int heldTicks) throws CommandException {
                throw new CommandException("devtool.client.noTarget", "Alex");
            }

            @Override
            public void notSent(DeferredSends.Held why) {
                events.add(why.getKey() + " " + why.getDetail());
            }

            @Override
            public void dropped() {
                events.add("dropped");
            }
        });
        ticks(N, N);
        assertEquals(DeferredSends.State.FAILED, held.getState());
        assertEquals(Arrays.asList("devtool.client.noTarget Alex"), events);
    }

    @Test
    @DisplayName("the bundle's condition: pending while held, the hold's failure, a cancel when dropped, and the step taken out when the wait ends")
    void condition() {
        DeferredSends.Held held = DeferredSends.hold(PLAYER, true, step("look"));
        TeleportHoldWait wait = new TeleportHoldWait(held, null, "Alex", false, "look", 7L);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        ticks(N, N);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("2", record.getFields().get("heldForTeleport"));
        assertEquals("look", record.getFields().get("step"));
        assertEquals("player=Alex", wait.subject());
        assertEquals(DeferredSends.MAX_HOLD_TICKS + 1 + 30, TeleportHoldWait.timeoutFor(30));

        DeferredSends.Held failing = DeferredSends.hold(PLAYER, true, step("face"));
        TeleportHoldWait failingWait = new TeleportHoldWait(failing, null, "Alex", false, "face", 7L);
        for (int i = 0; i < DeferredSends.MAX_HOLD_TICKS; i++) {
            ticks(P);
        }
        assertEquals(DeferredSends.KEY_TELEPORT_PENDING, failingWait.poll(40).getKey());

        DeferredSends.Held given = DeferredSends.hold(PLAYER, true, step("given up"));
        TeleportHoldWait givenUp = new TeleportHoldWait(given, null, "Bob", true, "look", 7L);
        givenUp.ended();
        assertEquals(DeferredSends.State.DROPPED, given.getState());
        assertEquals(WaitCondition.Status.CANCELLED, givenUp.poll(3).getStatus());
        assertEquals(ClientActionWait.REASON_TARGET_LOST, givenUp.poll(3).getReason());
        ticks(N, N);
        assertFalse(events.contains("sent given up 2"), "a step its bundle gave up on is never sent");
    }
}
