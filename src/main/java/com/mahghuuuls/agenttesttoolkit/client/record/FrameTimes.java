package com.mahghuuuls.agenttesttoolkit.client.record;

import java.util.Arrays;

/**
 * The times between one frame's start and the next one's, and the figures of a whole recording.
 * Pure: it is given the clock's values.
 */
final class FrameTimes {

    private static final double NANOS_PER_MILLI = 1.0e6;

    private long[] nanos = new long[1024];
    private int count;
    /** The times in order, made when a figure first needs them; null after another frame. */
    private long[] sorted;
    private long total;
    private long last;
    private boolean started;

    /** A frame starts at this time of one nanosecond clock. */
    void frameStart(long now) {
        if (started) {
            if (count == nanos.length) {
                nanos = Arrays.copyOf(nanos, count * 2);
            }
            nanos[count++] = now - last;
            total += now - last;
            sorted = null;
        }
        started = true;
        last = now;
    }

    /** Whole frames: those whose next frame also started. */
    int count() {
        return count;
    }

    double totalSeconds() {
        return total / 1.0e9;
    }

    double averageMillis() {
        return count == 0 ? 0 : total / NANOS_PER_MILLI / count;
    }

    /**
     * The shortest time that this many of 100 frames do not exceed: 0 gives the shortest of all,
     * 100 the longest.
     */
    double percentileMillis(int percent) {
        if (count == 0) {
            return 0;
        }
        if (sorted == null) {
            sorted = Arrays.copyOf(nanos, count);
            Arrays.sort(sorted);
        }
        // Whole numbers, so 99 of 100 frames is the 99th and not, by a rounding error, the 100th.
        int place = (int) (((long) count * percent + 99) / 100);
        return sorted[Math.max(1, place) - 1] / NANOS_PER_MILLI;
    }

    int over(int millis) {
        int over = 0;
        for (int i = 0; i < count; i++) {
            if (nanos[i] > millis * 1000000L) {
                over++;
            }
        }
        return over;
    }
}
