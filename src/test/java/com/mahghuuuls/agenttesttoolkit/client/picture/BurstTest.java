package com.mahghuuuls.agenttesttoolkit.client.picture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the pictures of a burst are due, and the memory they may wait in. */
class BurstTest {

    @Test
    @DisplayName("each picture is due its distance after the one before, and a late one moves none after it")
    void due() {
        Burst burst = new Burst(3, 5);
        assertTrue(burst.isDue(100), "the first ask starts it");
        assertEquals(1, burst.take(100));
        assertFalse(burst.isDue(104));
        assertTrue(burst.isDue(107));
        assertEquals(2, burst.late(107));
        assertEquals(2, burst.take(107));
        assertFalse(burst.isDue(109));
        assertTrue(burst.isDue(110), "ten after the first, not five after the late one");
        assertFalse(burst.isOver());
        assertEquals(3, burst.take(110));
        assertTrue(burst.isOver());
        assertFalse(burst.isDue(200));
        assertEquals(2, burst.maxLate());
    }

    @Test
    @DisplayName("the reason of a burst names what is missing, the clips that failed, the stop, and a hidden view last")
    void reason() {
        assertEquals("", BurstRun.reason(0, 3, "", null, false));
        assertEquals("missing:2/3 inBlock", BurstRun.reason(2, 3, "", null, true));
        assertEquals("missing:1/3 gif:IOException disconnected",
                BurstRun.reason(1, 3, " gif:IOException", "disconnected", false));
        assertEquals("missing:1/3 gif:IOException disconnected inBlock",
                BurstRun.reason(1, 3, " gif:IOException", "disconnected", true));
        assertEquals("mp4:IOException", BurstRun.reason(0, 3, " mp4:IOException", null, false));
    }

    @Test
    @DisplayName("a stop ends it where it is; after the last picture there is nothing to stop")
    void stop() {
        Burst burst = new Burst(3, 1);
        burst.isDue(0);
        burst.take(0);
        burst.saved();
        burst.stop();
        assertTrue(burst.isOver());
        assertTrue(burst.isStopped());
        assertFalse(burst.isDue(1));
        assertEquals(1, burst.savedCount());
        Burst whole = new Burst(2, 1);
        whole.isDue(0);
        whole.take(0);
        whole.take(1);
        whole.stop();
        assertFalse(whole.isStopped());
    }

    @Test
    @DisplayName("the waiting pictures may hold 256 MiB to the byte, and what is written makes room")
    void memory() {
        PictureWriter writer = new PictureWriter();
        long half = 128L << 20;
        assertTrue(writer.hold(half));
        assertTrue(writer.hold(half));
        assertFalse(writer.hold(1));
        writer.release(half);
        assertFalse(writer.hold(half + 1));
        assertTrue(writer.hold(half));
    }
}
