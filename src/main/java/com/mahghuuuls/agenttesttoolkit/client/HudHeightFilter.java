package com.mahghuuuls.agenttesttoolkit.client;

import java.util.HashMap;
import java.util.Map;

/**
 * Which HUD heights are written: only a change for one element and phase, and at most
 * {@link #MAX_PER_SECOND} records a second. Pure, so the change filter and the cap are tested
 * without a game.
 *
 * <p>The heights are read at every element's start and end of every frame, and Forge resets them
 * each frame, so an unchanged value is the normal case and writes nothing. The cap guards against
 * a mod that moves the heights every frame: the readings over the cap are counted, not written, and
 * the next record written says how many were left out. Only a value written is remembered, so a
 * height left out still differs from the last record and is written once the cap allows: after a
 * burst the newest record of each element and phase is its current height. {@code suppressed}
 * counts the readings left out, so a height that stays changed through a capped second counts once
 * a reading.
 *
 * <p>Client thread only.
 */
public final class HudHeightFilter {

    /** The most records written in one second. */
    public static final int MAX_PER_SECOND = 100;
    /** {@link #offer}'s answer for a value that is not written. */
    public static final int SKIP = -1;

    private static final long WINDOW_MILLIS = 1000L;
    private static final int SLOTS = 6;

    /** The last heights written per element, both phases in one array. */
    private final Map<String, int[]> last = new HashMap<String, int[]>();
    private long windowStart = Long.MIN_VALUE;
    private int writtenInWindow;
    private int suppressed;

    /**
     * One reading of the heights at an element's start or end.
     *
     * @param element   the HUD element's name
     * @param post      the reading is at the element's end; at its start otherwise
     * @param nowMillis a clock that only goes forward, in milliseconds
     * @return {@link #SKIP} when nothing is written; otherwise the number of readings left out by the
     *         cap since the last record written, 0 for none
     */
    public int offer(String element, boolean post, int left, int right, long nowMillis) {
        int[] heights = last.get(element);
        if (heights == null) {
            heights = new int[SLOTS];
            last.put(element, heights);
        }
        // Three slots a phase: whether it was seen, then left and right. Read every frame, so no
        // key is built and nothing is allocated for an element already seen.
        int at = post ? 3 : 0;
        if (heights[at] == 1 && heights[at + 1] == left && heights[at + 2] == right) {
            return SKIP;
        }
        if (windowStart == Long.MIN_VALUE || nowMillis - windowStart >= WINDOW_MILLIS) {
            windowStart = nowMillis;
            writtenInWindow = 0;
        }
        if (writtenInWindow >= MAX_PER_SECOND) {
            // Not remembered, so the height is written once the cap allows.
            suppressed++;
            return SKIP;
        }
        heights[at] = 1;
        heights[at + 1] = left;
        heights[at + 2] = right;
        writtenInWindow++;
        int leftOut = suppressed;
        suppressed = 0;
        return leftOut;
    }

    /**
     * Forgets every last value and the cap's count, so the next reading of each element is written:
     * a recording turned on starts by stating the heights as they are.
     */
    public void reset() {
        last.clear();
        windowStart = Long.MIN_VALUE;
        writtenInWindow = 0;
        suppressed = 0;
    }
}
