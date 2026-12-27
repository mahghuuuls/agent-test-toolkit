package com.mahghuuuls.agenttesttoolkit.client.record;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The count of different players in each frame. */
class DrawnPlayersTest {

    private static void frame(DrawnPlayers players, int count) {
        players.frameStart();
        for (int id = 1; id <= count; id++) {
            players.begun(id);
            players.drawn(id);
        }
    }

    @Test
    @DisplayName("20 players of whom one is drawn twice are 20, and nothing was taken over")
    void twice() {
        DrawnPlayers players = new DrawnPlayers(20);
        frame(players, 20);
        players.begun(7);
        players.drawn(7);
        assertEquals(20, players.inLastFrame());
        players.frameStart();
        assertEquals(20, players.min());
        assertEquals(20, players.max());
        assertEquals(0, players.takenOver());
        assertTrue(players.isComplete());
    }

    @Test
    @DisplayName("one frame with fewer makes the sample incomplete; the frame under way is not judged")
    void fewer() {
        DrawnPlayers players = new DrawnPlayers(2);
        frame(players, 2);
        frame(players, 1);
        frame(players, 3);
        frame(players, 0);
        assertEquals(3, players.frames());
        assertEquals(1, players.min());
        assertEquals(3, players.max());
        assertEquals(1, players.below());
        assertFalse(players.isComplete());
    }

    @Test
    @DisplayName("a player whose drawing a mod took over is counted apart")
    void takenOver() {
        DrawnPlayers players = new DrawnPlayers(0);
        players.frameStart();
        players.begun(1);
        players.begun(2);
        players.drawn(2);
        players.frameStart();
        assertEquals(1, players.max());
        assertEquals(1, players.takenOver());
    }

    @Test
    @DisplayName("without a whole frame nothing is complete, and what came before the first start is left out")
    void noFrame() {
        DrawnPlayers players = new DrawnPlayers(1);
        players.drawn(1);
        players.selfDrawn();
        players.frameStart();
        assertEquals(0, players.frames());
        assertEquals(0, players.inLastFrame());
        assertFalse(players.isSelfDrawn());
        assertFalse(players.isComplete());
        players.selfDrawn();
        assertTrue(players.isSelfDrawn());
    }
}
