package com.mahghuuuls.agenttesttoolkit.wait;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When land is too far from every player to become ready. */
class LandReachTest {

    @Test
    @DisplayName("the reach is the server's distance within the game's limits, one less for decorated land")
    void reach() {
        assertEquals(4, LandReach.of(4, false));
        assertEquals(3, LandReach.of(4, true));
        assertEquals(3, LandReach.of(1, false));
        assertEquals(32, LandReach.of(60, false));
    }

    @Test
    @DisplayName("land is sent in a square, so a corner counts by its longer side; the nearest player counts")
    void beyond() {
        assertFalse(LandReach.isBeyond(4, -4, Collections.singletonList(new int[] {0, 0}), 4));
        assertTrue(LandReach.isBeyond(5, 0, Collections.singletonList(new int[] {0, 0}), 4));
        assertFalse(LandReach.isBeyond(5, 0, Arrays.asList(new int[] {0, 0}, new int[] {9, 0}), 4));
        assertTrue(LandReach.isBeyond(0, 0, Collections.<int[]>emptyList(), 4), "nobody is there");
    }
}
