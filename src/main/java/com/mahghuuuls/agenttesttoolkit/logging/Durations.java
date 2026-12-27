package com.mahghuuuls.agenttesttoolkit.logging;

import java.util.Arrays;

/** A growing list of durations and its figures, for a recording of frames and a phase of ticks alike. Pure. */
public final class Durations {

    private static final double NANOS_PER_MILLI = 1.0e6;

    private long[] nanos = new long[1024];
    private int count;
    /** The times in order, made when a figure first needs them; null after another time. */
    private long[] sorted;
    private long total;

    public void add(long duration) {
        if (count == nanos.length) {
            nanos = Arrays.copyOf(nanos, count * 2);
        }
        nanos[count++] = duration;
        total += duration;
        sorted = null;
    }

    public int count() {
        return count;
    }

    public double millis(int index) {
        return nanos[index] / NANOS_PER_MILLI;
    }

    public double totalSeconds() {
        return total / 1.0e9;
    }

    public double averageMillis() {
        return count == 0 ? 0 : total / NANOS_PER_MILLI / count;
    }

    /**
     * The shortest time that this many of 100 durations do not exceed: 0 gives the shortest of all,
     * 100 the longest.
     */
    public double percentileMillis(int percent) {
        if (count == 0) {
            return 0;
        }
        if (sorted == null) {
            sorted = Arrays.copyOf(nanos, count);
            Arrays.sort(sorted);
        }
        // Whole numbers, so 99 of 100 durations is the 99th and not, by a rounding error, the 100th.
        int place = (int) (((long) count * percent + 99) / 100);
        return sorted[Math.max(1, place) - 1] / NANOS_PER_MILLI;
    }

    public int over(int millis) {
        int over = 0;
        for (int i = 0; i < count; i++) {
            if (nanos[i] > millis * 1000000L) {
                over++;
            }
        }
        return over;
    }

    /** The place of the longest duration, the first of equals; -1 without one. */
    public int longest() {
        int longest = -1;
        for (int i = 0; i < count; i++) {
            if (longest < 0 || nanos[i] > nanos[longest]) {
                longest = i;
            }
        }
        return longest;
    }
}
