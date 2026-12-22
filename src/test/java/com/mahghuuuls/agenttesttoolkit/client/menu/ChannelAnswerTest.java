package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.client.menu.ChannelAnswer.Answer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the client request channel does with each request, by the client's state. */
class ChannelAnswerTest {

    /** The six screen steps taken on a screen that pauses single player. */
    private static final String[] SCREEN_STEPS = {MenuRequest.SCREEN, MenuRequest.HOVER, MenuRequest.POINTER,
            MenuRequest.TYPE, MenuRequest.CLICK, MenuRequest.SCREENSHOT};
    /** Every other step of the channel but close and quit. */
    private static final String[] OTHER_STEPS = {MenuRequest.CREATE, MenuRequest.OPEN, MenuRequest.CONNECT,
            MenuRequest.MODS, MenuRequest.CONFIG};

    @Test
    @DisplayName("a quit in a world leaves it; close is taken; every other step is inWorld when not paused, also during a join")
    void inWorld() {
        assertEquals(Answer.LEAVE_WORLD, ChannelAnswer.of(MenuRequest.QUIT, false, false, true, false, false));
        assertEquals(Answer.CLOSE, ChannelAnswer.of(MenuRequest.CLOSE, false, false, true, false, false));
        for (String[] steps : new String[][] {SCREEN_STEPS, OTHER_STEPS}) {
            for (String step : steps) {
                assertEquals(Answer.IN_WORLD, ChannelAnswer.of(step, false, false, true, false, false), step);
                assertEquals(Answer.IN_WORLD, ChannelAnswer.of(step, false, false, true, true, false),
                        step + " while joining");
            }
        }
    }

    @Test
    @DisplayName("while single player is paused the six screen steps are taken on the open screen; every other step is still inWorld; close and quit as before")
    void pausedSinglePlayer() {
        assertEquals(Arrays.asList(SCREEN_STEPS), ChannelAnswer.PAUSED_SCREEN_STEPS);
        for (String step : SCREEN_STEPS) {
            assertEquals(Answer.PAUSED_SCREEN, ChannelAnswer.of(step, false, false, true, false, true), step);
        }
        for (String step : OTHER_STEPS) {
            assertEquals(Answer.IN_WORLD, ChannelAnswer.of(step, false, false, true, false, true), step + " while paused");
        }
        assertEquals(Answer.CLOSE, ChannelAnswer.of(MenuRequest.CLOSE, false, false, true, false, true));
        assertEquals(Answer.LEAVE_WORLD, ChannelAnswer.of(MenuRequest.QUIT, false, false, true, false, true));
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.SCREEN, true, false, true, false, true),
                "one step at a time, as at a menu");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.TYPE, false, true, true, false, true));
    }

    @Test
    @DisplayName("only a paused single-player world takes them: not paused, or on a remote server, they stay inWorld; their answers carry paused=true")
    void whoIsPaused() {
        assertEquals(true, ChannelAnswer.pausedSinglePlayer(true, true, true));
        assertEquals(false, ChannelAnswer.pausedSinglePlayer(true, true, false), "not paused");
        assertEquals(false, ChannelAnswer.pausedSinglePlayer(true, false, true), "a remote server");
        assertEquals(false, ChannelAnswer.pausedSinglePlayer(false, true, true), "no world");
        assertEquals(Answer.IN_WORLD, ChannelAnswer.of(MenuRequest.SCREEN, false, false, true, false,
                ChannelAnswer.pausedSinglePlayer(true, false, true)), "a remote server's screen step");
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
        ChannelAnswer.markPaused(fields, false);
        assertEquals(new java.util.LinkedHashMap<String, String>(), fields, "nothing at a menu");
        ChannelAnswer.markPaused(fields, true);
        assertEquals("true", fields.get("paused"));
    }

    @Test
    @DisplayName("quit is busy while the channel's own step, the toolkit's leave or a join is under way")
    void busy() {
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, true, false, true, false, false),
                "a connect, open or create until the player is in the world");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, true, false, false, false, false),
                "at a menu, while it loads");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, false, true, true, false, false),
                "a reconnect, a client quit or another channel quit");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, false, false, true, true, false),
                "the terrain screen right after a join");
        assertEquals(Answer.AT_MENU, ChannelAnswer.of(MenuRequest.QUIT, false, false, false, false, false),
                "at a menu the old quit");
        assertEquals(Answer.AT_MENU, ChannelAnswer.of(MenuRequest.CLICK, false, false, false, false, false));
    }

    @Test
    @DisplayName("a leave is taken in a world, paused or not; with no world it is notInWorld; during a join or another step busy")
    void leave() {
        assertEquals(Answer.LEAVE_WORLD, ChannelAnswer.of(MenuRequest.LEAVE, false, false, true, false, false));
        assertEquals(Answer.LEAVE_WORLD, ChannelAnswer.of(MenuRequest.LEAVE, false, false, true, false, true));
        assertEquals(Answer.NOT_IN_WORLD, ChannelAnswer.of(MenuRequest.LEAVE, false, false, false, false, false));
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.LEAVE, false, false, true, true, false));
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.LEAVE, false, false, false, true, false),
                "a join a person started, before its world is open");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.LEAVE, true, false, false, false, false));
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.LEAVE, false, true, true, false, false));
    }
}
