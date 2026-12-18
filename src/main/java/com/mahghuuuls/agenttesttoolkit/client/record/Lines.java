package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/** Where a recorder writes: the limits are applied here, so no recorder counts for itself. */
interface Lines {

    /**
     * A new line of the recording, with {@code side} and {@code clientTick} set; the recorder adds
     * its fields and writes it. Null when a limit leaves the line out, which is counted.
     */
    LogRecord next(EventType type);

    /** Counts entries a recorder left out of a line itself. */
    void omit(int entries);

    /**
     * A line given out was not written after all. Not counted as left out: for a click on a key
     * that is written as typed, the count would say that it was the attack or use key.
     */
    void takeBack();
}
