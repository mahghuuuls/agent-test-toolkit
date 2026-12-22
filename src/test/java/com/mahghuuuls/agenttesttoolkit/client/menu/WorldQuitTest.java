package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.client.WorldLeave;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The channel's quit in a world, against a fake game: leave, answer, close in that order; or,
 * when the stages before the world's unload pass the deadline, the answer that it failed and the
 * game left open. The unload itself blocks the client thread, so no tick can come during it and
 * these tests cannot reach it.
 */
class WorldQuitTest {

    /** Everything the quit asked of the game, in order. */
    private static final class FakeGame implements WorldQuit.Game {
        long now = 1000L;
        boolean leaveStarts = true;
        boolean staysOpen;
        WorldLeave.Left left;
        final List<String> calls = new ArrayList<String>();
        Map<String, String> fields;
        String reason;
        String screen = "net.minecraft.client.gui.GuiMainMenu";

        @Override
        public String screen() {
            return screen;
        }

        @Override
        public long nowMillis() {
            return now;
        }

        @Override
        public boolean startLeave(boolean gameStaysOpen, WorldLeave.Left left) {
            staysOpen = gameStaysOpen;
            calls.add("startLeave");
            this.left = left;
            return leaveStarts;
        }

        @Override
        public void cancelLeave() {
            calls.add("cancelLeave");
        }

        @Override
        public void answer(String outcome, String reason, Map<String, String> fields) {
            calls.add("answer:" + outcome);
            this.reason = reason;
            this.fields = fields;
        }

        @Override
        public void shutdown() {
            calls.add("shutdown");
        }
    }

    @Test
    @DisplayName("the world is left first, then the answer done with leftWorld and saved, then the game closes")
    void leaveAnswerClose() {
        FakeGame game = new FakeGame();
        WorldQuit quit = WorldQuit.start(true, game);
        assertFalse(game.staysOpen, "a quit");
        assertNotNull(quit);
        assertEquals(Arrays.asList("startLeave"), game.calls);
        game.now += 2000L;
        quit.tick();
        assertFalse(quit.isOver(), "the leave is still under way");
        assertEquals(Arrays.asList("startLeave"), game.calls, "nothing answered before the world is left");
        game.left.left(new WorldLeave.Unloaded(true, "true", null));
        assertEquals(Arrays.asList("startLeave", "answer:done", "shutdown"), game.calls,
                "the answer is in place before the game closes");
        assertEquals("true", game.fields.get("leftWorld"));
        assertEquals("true", game.fields.get("saved"));
        assertNull(game.reason);
        assertTrue(quit.isOver());
        quit.tick();
        assertEquals(3, game.calls.size(), "nothing after");
    }

    @Test
    @DisplayName("a remote server's world, or one already left, was not saved by the client: saved=notApplicable")
    void remote() {
        FakeGame game = new FakeGame();
        WorldQuit.start(true, game);
        game.left.left(new WorldLeave.Unloaded(true, WorldLeave.SAVED_NOT_APPLICABLE, null));
        assertEquals("notApplicable", game.fields.get("saved"));
    }

    @Test
    @DisplayName("an unload that threw is still answered, saved=false with its detail and leftWorld as the client found it, and the game closes")
    void unloadThrew() {
        FakeGame game = new FakeGame();
        WorldQuit.start(true, game);
        game.left.left(new WorldLeave.Unloaded(false, "false", "IllegalStateException"));
        assertEquals(Arrays.asList("startLeave", "answer:done", "shutdown"), game.calls);
        assertEquals("false", game.fields.get("saved"));
        assertEquals("false", game.fields.get("leftWorld"));
        assertEquals("IllegalStateException", game.fields.get("detail"));
    }

    @Test
    @DisplayName("stages before the unload past 60 seconds: failed leaveTimeout, the leave given up, the game left open, a late leave answering nothing")
    void timeoutBeforeTheUnload() {
        FakeGame game = new FakeGame();
        WorldQuit quit = WorldQuit.start(true, game);
        game.now += WorldQuit.DEADLINE_MS;
        quit.tick();
        assertFalse(quit.isOver(), "at the deadline itself it still waits");
        game.now += 1L;
        quit.tick();
        assertTrue(quit.isOver());
        assertEquals(Arrays.asList("startLeave", "cancelLeave", "answer:failed"), game.calls);
        assertEquals(WorldQuit.REASON_LEAVE_TIMEOUT, game.reason);
        assertEquals("false", game.fields.get("leftWorld"));
        assertEquals(String.valueOf(WorldQuit.DEADLINE_MS + 1), game.fields.get("waitedMs"));
        game.left.left(new WorldLeave.Unloaded(true, "true", null));
        assertFalse(game.calls.contains("shutdown"), "never closed after the answer said it stays open");
        assertEquals(3, game.calls.size());
    }

    @Test
    @DisplayName("a leave that cannot start leaves nothing under way, so the channel answers busy")
    void cannotStart() {
        FakeGame game = new FakeGame();
        game.leaveStarts = false;
        assertNull(WorldQuit.start(true, game));
        assertEquals(Arrays.asList("startLeave"), game.calls);
    }

    @Test
    @DisplayName("a leave answers done once the world is left and never closes the game; one still in its world failed")
    void leaveStaysOpen() {
        FakeGame game = new FakeGame();
        WorldQuit leave = WorldQuit.start(false, game);
        assertTrue(game.staysOpen, "a leave");
        game.left.left(new WorldLeave.Unloaded(true, "true", null));
        assertEquals(Arrays.asList("startLeave", "answer:done"), game.calls);
        assertEquals("true", game.fields.get("saved"));
        assertTrue(leave.isOver(), "so the next request is read");

        FakeGame stuck = new FakeGame();
        WorldQuit.start(false, stuck);
        stuck.left.left(new WorldLeave.Unloaded(false, "false", "IllegalStateException"));
        assertEquals(Arrays.asList("startLeave", "answer:failed"), stuck.calls);
        assertEquals(WorldQuit.REASON_LEAVE_FAILED, stuck.reason);

        FakeGame blank = new FakeGame();
        blank.screen = null;
        WorldQuit.start(false, blank);
        blank.left.left(new WorldLeave.Unloaded(true, "true", "menu:NullPointerException"));
        assertEquals(WorldQuit.REASON_LEAVE_FAILED, blank.reason, "no title screen");
        assertEquals("none", blank.fields.get("screen"));
    }
}
