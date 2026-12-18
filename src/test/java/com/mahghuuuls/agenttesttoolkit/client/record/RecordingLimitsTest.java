package com.mahghuuuls.agenttesttoolkit.client.record;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a recording ends, what its limits leave out, and the figures of its frames. */
class RecordingLimitsTest {

    @Test
    @DisplayName("a recording ends at its time, at its line limit, or with the world, and leaving the world is named first")
    void endReasons() {
        assertNull(Recordings.endReason(false, false, 4999999999L, 5));
        assertEquals("timeUp", Recordings.endReason(false, false, 5000000000L, 5));
        assertEquals("timeUp", Recordings.endReason(false, false, 600000000000L, 600), "the longest one");
        assertNull(Recordings.endReason(false, false, 599999999999L, 600));
        assertEquals("lineLimit", Recordings.endReason(false, true, 0L, 5));
        assertEquals("leftWorld", Recordings.endReason(true, true, 9000000000L, 5));
    }

    @Test
    @DisplayName("a tick's limit leaves out and counts; the next tick writes again; the whole limit ends it")
    void budget() {
        LineBudget budget = new LineBudget(2, 5);
        assertTrue(budget.take());
        assertTrue(budget.take());
        assertFalse(budget.take());
        assertEquals(1, budget.getOmitted());
        budget.tickEnd();
        assertTrue(budget.take());
        assertTrue(budget.take());
        assertFalse(budget.isFull());
        budget.tickEnd();
        assertTrue(budget.take());
        assertTrue(budget.isFull());
        assertFalse(budget.take(), "full, whatever the tick allows");
        assertEquals(5, budget.getLines());
        assertEquals(2, budget.getOmitted());
    }

    @Test
    @DisplayName("entries left out of a line are counted as omitted; a line given back is not, which would tell of a typed key")
    void omitted() {
        LineBudget budget = new LineBudget(10, 10);
        assertTrue(budget.take());
        assertTrue(budget.take());
        budget.omit(6);
        budget.takeBack();
        assertEquals(1, budget.getLines());
        assertEquals(6, budget.getOmitted());
    }

    @Test
    @DisplayName("frame times: from one start to the next, with the 99th of 100 frames and the slow ones counted")
    void frameTimes() {
        FrameTimes times = new FrameTimes();
        assertEquals(0, times.count());
        assertEquals(0.0, times.averageMillis());
        assertEquals(0.0, times.percentileMillis(99));
        long now = 7000000000L;
        times.frameStart(now);
        assertEquals(0, times.count(), "one start alone is no frame");
        for (int i = 1; i <= 100; i++) {
            // 98 frames of 10 ms, then one of 60 and one of 110.
            now += (i == 99 ? 60 : i == 100 ? 110 : 10) * 1000000L;
            times.frameStart(now);
        }
        assertEquals(100, times.count());
        assertEquals(1.15, times.totalSeconds(), 1e-9);
        assertEquals(11.5, times.averageMillis(), 1e-9);
        assertEquals(10.0, times.percentileMillis(0), 1e-9);
        assertEquals(60.0, times.percentileMillis(99), 1e-9);
        assertEquals(110.0, times.percentileMillis(100), 1e-9);
        assertEquals(2, times.over(50));
        assertEquals(1, times.over(100));
        assertEquals(1, times.over(60), "over, not at");
    }

    @Test
    @DisplayName("more frames than the first room holds are all kept")
    void manyFrames() {
        FrameTimes times = new FrameTimes();
        for (int i = 0; i <= 5000; i++) {
            times.frameStart(i * 2000000L);
        }
        assertEquals(5000, times.count());
        assertEquals(2.0, times.percentileMillis(100), 1e-9);
    }
}
