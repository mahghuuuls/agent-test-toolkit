package com.mahghuuuls.agenttesttoolkit.client.picture;

/**
 * When each picture of a burst is due, and how the burst went. Counts in ticks the caller gives; the
 * first picture is due when it is first asked, each next one its distance after that, so a late
 * picture does not move those after it.
 */
final class Burst {

    private final int count;
    private final int every;
    private long start = -1;
    private int given;
    private int saved;
    private long maxLate;
    private boolean stopped;

    Burst(int count, int every) {
        this.count = count;
        this.every = every;
    }

    /** Whether a picture is due; the first ask starts the burst. */
    boolean isDue(long tick) {
        if (stopped || given == count) {
            return false;
        }
        if (start < 0) {
            start = tick;
        }
        return tick >= start + (long) given * every;
    }

    /** How many ticks later than due the next picture is. */
    long late(long tick) {
        return tick - start - (long) given * every;
    }

    /** Takes the next picture's turn, also when the picture then fails; gives its number, from 1. */
    int take(long tick) {
        maxLate = Math.max(maxLate, late(tick));
        return ++given;
    }

    void saved() {
        saved++;
    }

    /** No further picture is taken; those not yet taken count as failed. */
    void stop() {
        stopped = given < count;
    }

    /** Whether the burst ended before its last picture's turn. */
    boolean isStopped() {
        return stopped;
    }

    boolean isOver() {
        return stopped || given == count;
    }

    int asked() {
        return count;
    }

    int savedCount() {
        return saved;
    }

    long maxLate() {
        return maxLate;
    }
}
