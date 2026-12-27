package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.Durations;

/**
 * The times between one frame's start and the next one's, and the figures of a whole recording.
 * Pure: it is given the clock's values.
 */
final class FrameTimes {

    private final Durations frames = new Durations();
    private long last;
    private boolean started;

    /** A frame starts at this time of one nanosecond clock. */
    void frameStart(long now) {
        if (started) {
            frames.add(now - last);
        }
        started = true;
        last = now;
    }

    /** Whole frames: those whose next frame also started. */
    int count() {
        return frames.count();
    }

    double totalSeconds() {
        return frames.totalSeconds();
    }

    double averageMillis() {
        return frames.averageMillis();
    }

    /** See {@link Durations#percentileMillis}. */
    double percentileMillis(int percent) {
        return frames.percentileMillis(percent);
    }

    int over(int millis) {
        return frames.over(millis);
    }
}
