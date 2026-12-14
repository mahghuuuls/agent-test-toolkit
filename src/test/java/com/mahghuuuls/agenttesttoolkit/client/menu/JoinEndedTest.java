package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When a menu step that enters a world may answer {@code done}: once the join was seen, with a
 * world and a player, and no joining screen still open.
 */
class JoinEndedTest {

    @Test
    @DisplayName("done only with the join seen, a world, a player and no joining screen")
    void joinEnds() {
        assertTrue(JoinEnded.hasEnded(true, true, true, false));
    }

    @Test
    @DisplayName("not while the terrain or the connection screen is still open")
    void joiningScreenHolds() {
        assertFalse(JoinEnded.hasEnded(true, true, true, true));
    }

    @Test
    @DisplayName("not before the world and the player are both there, nor before the join was seen")
    void partsMissing() {
        assertFalse(JoinEnded.hasEnded(true, false, true, false), "no world yet");
        assertFalse(JoinEnded.hasEnded(true, true, false, false), "no player yet");
        assertFalse(JoinEnded.hasEnded(false, true, true, false), "a world left from before the join");
    }
}
