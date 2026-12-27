package com.mahghuuuls.agenttesttoolkit.client.picture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the land of a picture counts as drawn. */
class QuietFramesTest {

    private static final long SLOW = 20_000_000L;
    private final QuietFrames frames = new QuietFrames();
    private long now;

    private boolean run(int count, long nanos) {
        boolean last = false;
        for (int i = 0; i < count; i++) {
            now += nanos;
            last = frames.frame(true, false, now);
        }
        return last;
    }

    @Test
    @DisplayName("the tenth quiet frame in a row is the picture, and land that waits starts the count again")
    void tenInARow() {
        assertFalse(run(9, SLOW));
        assertFalse(frames.frame(true, true, now));
        assertFalse(run(9, SLOW));
        assertTrue(run(1, SLOW));
    }

    @Test
    @DisplayName("all frames are counted, and the longest quiet row of them")
    void counts() {
        run(4, SLOW);
        frames.frame(true, true, now);
        run(6, SLOW);
        frames.frame(false, false, now);
        run(2, SLOW);
        assertEquals(14, frames.getDrawn());
        assertEquals(6, frames.getLongest());
    }

    @Test
    @DisplayName("a chunk that is not there starts the count again")
    void missingChunk() {
        run(9, SLOW);
        assertFalse(frames.frame(false, false, now));
        assertFalse(run(1, SLOW));
    }

    @Test
    @DisplayName("a game at 1,000 frames a second still gives a chunk time to be built")
    void fastGame() {
        assertFalse(run(100, 1_000_000L));
        assertTrue(run(1, 1_000_000L));
    }
}
