package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The leave every toolkit leave shares, against a fake game: the wait, the connection no longer
 * read, the drain marker and its bounded wait, a world already gone, and a leave given up; and the
 * channel quit's tick that unloads the world, or does not when it is gone.
 */
class WorldLeaveTest {

    private static final class FakeGame implements WorldLeave.Game {
        long now = 10000L;
        boolean world = true;
        boolean channelOpen = true;
        Runnable marker;
        final List<String> calls = new ArrayList<String>();

        @Override
        public long nowMillis() {
            return now;
        }

        @Override
        public boolean worldOpen() {
            return world;
        }

        @Override
        public void stopReading() {
            calls.add("stopReading");
        }

        @Override
        public boolean queueDrainMarker(Runnable drained) {
            calls.add("marker");
            marker = drained;
            return channelOpen;
        }

        @Override
        public void readAgain() {
            calls.add("readAgain");
        }
    }

    /** Ticks until the leave says something other than wait, the clock moving 50 ms a tick. */
    private static WorldLeave.Next run(WorldLeave leave, FakeGame game, int maxTicks) {
        for (int i = 0; i < maxTicks; i++) {
            WorldLeave.Next next = leave.tick();
            if (next != WorldLeave.Next.WAIT) {
                return next;
            }
            game.now += 50L;
        }
        return WorldLeave.Next.WAIT;
    }

    @Test
    @DisplayName("after the wait the connection stops being read, the marker goes behind the packets, and the leave is ready once it ran")
    void drained() {
        FakeGame game = new FakeGame();
        WorldLeave leave = new WorldLeave(game);
        for (int i = 0; i < 25; i++) {
            assertEquals(WorldLeave.Next.WAIT, leave.tick(), "tick " + i);
            game.now += 50L;
        }
        assertEquals(Arrays.asList("stopReading", "marker"), game.calls, "the read stopped, then the marker queued");
        assertEquals(WorldLeave.Next.WAIT, leave.tick(), "the marker has not run");
        game.marker.run();
        assertEquals(WorldLeave.Next.LEAVE, leave.tick());
    }

    @Test
    @DisplayName("when the game stays open the marker goes behind the server's next time packet, which comes once a second")
    void drainedWhileStaying() {
        FakeGame game = new FakeGame();
        WorldLeave leave = new WorldLeave(game, WorldLeave.READ_SETTLE_STAYING_MS);
        long stopped = 0L;
        while (game.marker == null && game.now < 20000L) {
            assertEquals(WorldLeave.Next.WAIT, leave.tick(), "at " + game.now);
            if (stopped == 0L && !game.calls.isEmpty()) {
                stopped = game.now;
            }
            game.now += 50L;
        }
        assertTrue(game.marker != null && game.now - 50L - stopped > 1000L);
        game.world = false;
        assertEquals(WorldLeave.Next.LEFT_ALREADY, leave.tick(), "gone during the drain");
    }

    @Test
    @DisplayName("nothing happens before the delay in ticks and in time")
    void delay() {
        FakeGame game = new FakeGame();
        WorldLeave leave = new WorldLeave(game);
        for (int i = 0; i < 10; i++) {
            leave.tick();
        }
        assertTrue(game.calls.isEmpty(), "ten ticks in the same millisecond: still waiting");
        game.now += WorldLeave.DELAY_MS;
        leave.tick();
        assertEquals(Arrays.asList("stopReading"), game.calls);
    }

    @Test
    @DisplayName("a marker that never runs is waited for 2 seconds; a closed connection has nothing to drain")
    void drainBounds() {
        FakeGame never = new FakeGame();
        WorldLeave slow = new WorldLeave(never);
        assertEquals(WorldLeave.Next.LEAVE, run(slow, never, 200));
        assertTrue(never.now - 10000L >= WorldLeave.DELAY_MS + WorldLeave.READ_SETTLE_MS + WorldLeave.DRAIN_TIMEOUT_MS);

        FakeGame closed = new FakeGame();
        closed.channelOpen = false;
        WorldLeave quick = new WorldLeave(closed);
        assertEquals(WorldLeave.Next.LEAVE, run(quick, closed, 200));
        assertTrue(closed.now - 10000L < WorldLeave.DELAY_MS + WorldLeave.DRAIN_TIMEOUT_MS);
    }

    @Test
    @DisplayName("a world already gone is said, and nothing is sent; a world gone during the drain, too")
    void leftAlready() {
        FakeGame game = new FakeGame();
        game.world = false;
        assertEquals(WorldLeave.Next.LEFT_ALREADY, run(new WorldLeave(game), game, 100));
        assertTrue(game.calls.isEmpty());

        FakeGame during = new FakeGame();
        WorldLeave leave = new WorldLeave(during);
        for (int i = 0; i < 25; i++) {
            leave.tick();
            during.now += 50L;
        }
        during.world = false;
        assertEquals(WorldLeave.Next.LEFT_ALREADY, leave.tick());
    }

    @Test
    @DisplayName("a leave given up reads the connection again, only when it had stopped reading it")
    void cancel() {
        FakeGame early = new FakeGame();
        new WorldLeave(early).cancel();
        assertTrue(early.calls.isEmpty(), "nothing was stopped");

        FakeGame stopped = new FakeGame();
        WorldLeave leave = new WorldLeave(stopped);
        for (int i = 0; i < 21; i++) {
            leave.tick();
            stopped.now += 50L;
        }
        leave.cancel();
        leave.cancel();
        assertEquals(Arrays.asList("stopReading", "readAgain"), stopped.calls.subList(0, 2));
        assertEquals(1, stopped.calls.stream().filter("readAgain"::equals).count(), "read again once");
    }

    @Test
    @DisplayName("the channel quit's tick unloads the world once ready, shows the menu, and only then tells the channel; a world already gone is notApplicable, unloading nothing")
    void channelTick() {
        final List<String> order = new ArrayList<String>();
        WorldLeave.Unload unload = new WorldLeave.Unload() {
            @Override
            public WorldLeave.Unloaded unload() {
                order.add("unload");
                return new WorldLeave.Unloaded(true, "true", null);
            }

            @Override
            public void showMenu() {
                order.add("menu");
            }

            @Override
            public void menuFailed(Throwable failure) {
                order.add("menuFailed");
            }
        };
        final List<WorldLeave.Unloaded> told = new ArrayList<WorldLeave.Unloaded>();
        WorldLeave.Left left = unloaded -> {
            order.add("told");
            told.add(unloaded);
        };
        FakeGame game = new FakeGame();
        game.channelOpen = false;
        WorldLeave leave = new WorldLeave(game);
        int ticks = 0;
        while (!WorldLeave.channelTick(leave, left, unload)) {
            assertTrue(order.isEmpty());
            game.now += 50L;
            assertTrue(++ticks < 200);
        }
        assertEquals(Arrays.asList("unload", "menu", "told"), order,
                "the game is out of play before the channel answers and closes the game");
        assertEquals("true", told.get(0).saved);

        FakeGame gone = new FakeGame();
        gone.world = false;
        WorldLeave already = new WorldLeave(gone);
        order.clear();
        told.clear();
        while (!WorldLeave.channelTick(already, left, unload)) {
            gone.now += 50L;
        }
        assertEquals(Arrays.asList("told"), order, "nothing unloaded, the other route's screen left");
        assertEquals(WorldLeave.SAVED_NOT_APPLICABLE, told.get(0).saved);
        assertTrue(told.get(0).leftWorld);
        assertFalse(told.isEmpty());
    }

    @Test
    @DisplayName("a title screen that throws, an Error included, is logged once and the channel is still told, with the failure in the detail")
    void menuThrows() {
        final List<String> order = new ArrayList<String>();
        WorldLeave.Unload unload = new WorldLeave.Unload() {
            @Override
            public WorldLeave.Unloaded unload() {
                order.add("unload");
                return new WorldLeave.Unloaded(true, "true", null);
            }

            @Override
            public void showMenu() {
                order.add("menu");
                throw new NoClassDefFoundError("a mod's screen");
            }

            @Override
            public void menuFailed(Throwable failure) {
                order.add("menuFailed:" + failure.getClass().getSimpleName());
            }
        };
        final List<WorldLeave.Unloaded> told = new ArrayList<WorldLeave.Unloaded>();
        FakeGame game = new FakeGame();
        game.channelOpen = false;
        WorldLeave leave = new WorldLeave(game);
        int ticks = 0;
        while (!WorldLeave.channelTick(leave, unloaded -> {
            order.add("told");
            told.add(unloaded);
        }, unload)) {
            game.now += 50L;
            assertTrue(++ticks < 200);
        }
        assertEquals(Arrays.asList("unload", "menu", "menuFailed:NoClassDefFoundError", "told"), order);
        assertEquals("menu:NoClassDefFoundError", told.get(0).detail);
        assertEquals("true", told.get(0).saved);
        assertEquals("IllegalStateException,menu:Error",
                new WorldLeave.Unloaded(false, "false", "IllegalStateException").withProblem("menu:Error").detail);
    }
}
