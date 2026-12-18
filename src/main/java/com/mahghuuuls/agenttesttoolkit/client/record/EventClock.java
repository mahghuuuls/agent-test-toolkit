package com.mahghuuuls.agenttesttoolkit.client.record;

/**
 * Turns an input event's time stamp into milliseconds from a recording's start. The input library
 * and the toolkit stamp their events with different clocks. The toolkit's is the system's own; the
 * library's is tied to it once, at the library's first event, so times within one clock are exact
 * and the distance between the two is not. Pure.
 */
final class EventClock {

    private final long startNanos;
    private boolean tied;
    private long libraryOffset;

    EventClock(long startNanos) {
        this.startNanos = startNanos;
    }

    /** @param now the system's clock as the event is read */
    double millis(long stamp, boolean own, long now) {
        if (!own && !tied) {
            tied = true;
            libraryOffset = now - stamp;
        }
        return (stamp + (own ? 0L : libraryOffset) - startNanos) / 1.0e6;
    }
}
