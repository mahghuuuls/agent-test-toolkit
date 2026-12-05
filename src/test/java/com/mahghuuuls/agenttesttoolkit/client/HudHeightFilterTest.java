package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Which HUD heights are written: a change per element and phase only, and at most 100 records a
 * second, with the changes left out counted on the next record written.
 */
class HudHeightFilterTest {

    private static final int SKIP = HudHeightFilter.SKIP;

    @Test
    @DisplayName("the first reading is written, an unchanged one is not, a changed one is")
    void changesOnly() {
        HudHeightFilter filter = new HudHeightFilter();
        assertEquals(0, filter.offer("ARMOR", false, 39, 39, 0L));
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 39, 10L));
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 39, 20L));
        assertEquals(0, filter.offer("ARMOR", false, 49, 39, 30L), "left changed");
        assertEquals(0, filter.offer("ARMOR", false, 49, 49, 40L), "right changed");
        assertEquals(SKIP, filter.offer("ARMOR", false, 49, 49, 50L));
    }

    @Test
    @DisplayName("each element and each phase keeps its own last value")
    void perElementAndPhase() {
        HudHeightFilter filter = new HudHeightFilter();
        assertEquals(0, filter.offer("ARMOR", false, 39, 39, 0L));
        assertEquals(0, filter.offer("ARMOR", true, 39, 39, 0L), "the end of an element is its own phase");
        assertEquals(0, filter.offer("AIR", false, 39, 39, 0L), "another element is its own");
        assertEquals(SKIP, filter.offer("ARMOR", true, 39, 39, 1L));
        assertEquals(SKIP, filter.offer("AIR", false, 39, 39, 1L));
        assertEquals(0, filter.offer("ARMOR", true, 49, 39, 2L));
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 39, 3L), "the start keeps its own value");
    }

    @Test
    @DisplayName("over 100 a second the readings are counted, and the next record written says how many")
    void rateCap() {
        HudHeightFilter filter = new HudHeightFilter();
        for (int i = 0; i < HudHeightFilter.MAX_PER_SECOND; i++) {
            assertEquals(0, filter.offer("HEALTH", false, i, 0, 0L), "change " + i);
        }
        for (int i = 0; i < 7; i++) {
            assertEquals(SKIP, filter.offer("HEALTH", false, 1000 + i, 0, 500L), "over the cap " + i);
        }
        assertEquals(SKIP, filter.offer("FOOD", false, 1, 1, 999L), "another element is under the same cap");
        assertEquals(8, filter.offer("HEALTH", false, 1006, 0, 1000L),
                "a new second: the current height is written, naming the eight left out");
        assertEquals(0, filter.offer("HEALTH", false, 7, 0, 1001L), "and the count starts again");
        assertEquals(0, filter.offer("FOOD", false, 1, 1, 1002L), "a reading left out is not remembered");
        assertEquals(SKIP, filter.offer("FOOD", false, 1, 1, 1003L), "a reading written is");
    }

    @Test
    @DisplayName("after a burst the newest record is the current height, and the count left out goes with it")
    void convergesAfterBurst() {
        HudHeightFilter filter = new HudHeightFilter();
        for (int i = 0; i < HudHeightFilter.MAX_PER_SECOND; i++) {
            filter.offer("ARMOR", false, i, 0, 0L);
        }
        // The burst ends on 39 and stays there, read each frame while the cap holds.
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 0, 100L), "39 differs from the last written, 99");
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 0, 200L));
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 0, 300L));
        assertEquals(3, filter.offer("ARMOR", false, 39, 0, 1000L),
                "once the cap allows, 39 is written with the three readings left out");
        assertEquals(SKIP, filter.offer("ARMOR", false, 39, 0, 1001L), "then it is the last value");
    }

    @Test
    @DisplayName("a reset forgets every last value and the cap, so the heights are stated again")
    void reset() {
        HudHeightFilter filter = new HudHeightFilter();
        for (int i = 0; i <= HudHeightFilter.MAX_PER_SECOND; i++) {
            filter.offer("ARMOR", false, i, 0, 0L);
        }
        filter.reset();
        assertEquals(0, filter.offer("ARMOR", false, HudHeightFilter.MAX_PER_SECOND, 0, 1L),
                "the same value is written again, with nothing left out named");
        assertEquals(SKIP, filter.offer("ARMOR", false, HudHeightFilter.MAX_PER_SECOND, 0, 2L));
    }
}
