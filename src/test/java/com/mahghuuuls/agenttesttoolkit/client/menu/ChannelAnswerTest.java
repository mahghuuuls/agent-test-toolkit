package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.client.menu.ChannelAnswer.Answer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the client request channel does with each request, by the client's state. */
class ChannelAnswerTest {

    @Test
    @DisplayName("a quit in a world leaves it; close is taken; every other step is inWorld, also during a join")
    void inWorld() {
        assertEquals(Answer.QUIT_WORLD, ChannelAnswer.of(MenuRequest.QUIT, false, false, true, false));
        assertEquals(Answer.CLOSE, ChannelAnswer.of(MenuRequest.CLOSE, false, false, true, false));
        for (String step : new String[] {MenuRequest.CREATE, MenuRequest.OPEN, MenuRequest.CONNECT, MenuRequest.SCREEN,
                MenuRequest.SCREENSHOT, MenuRequest.MODS, MenuRequest.HOVER, MenuRequest.POINTER, MenuRequest.CLICK,
                MenuRequest.TYPE, MenuRequest.CONFIG}) {
            assertEquals(Answer.IN_WORLD, ChannelAnswer.of(step, false, false, true, false), step);
            assertEquals(Answer.IN_WORLD, ChannelAnswer.of(step, false, false, true, true), step + " while joining");
        }
    }

    @Test
    @DisplayName("quit is busy while the channel's own step, the toolkit's leave or a join is under way")
    void busy() {
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, true, false, true, false),
                "a connect, open or create until the player is in the world");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, true, false, false, false),
                "at a menu, while it loads");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, false, true, true, false),
                "a reconnect, a client quit or another channel quit");
        assertEquals(Answer.BUSY, ChannelAnswer.of(MenuRequest.QUIT, false, false, true, true),
                "the terrain screen right after a join");
        assertEquals(Answer.AT_MENU, ChannelAnswer.of(MenuRequest.QUIT, false, false, false, false),
                "at a menu the old quit");
        assertEquals(Answer.AT_MENU, ChannelAnswer.of(MenuRequest.CLICK, false, false, false, false));
    }
}
