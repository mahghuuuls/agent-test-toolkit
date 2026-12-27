package com.mahghuuuls.agenttesttoolkit.work;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * Work on the server's world that is too long for one tick, cut into units.
 *
 * <p>The queue calls {@link #step} for one unit at a time and {@link #tickEnded} once at the end of
 * each tick the job was in the queue; only the latter ends a job, so a job always knows the time of
 * its last tick. A run that waits for the job reads the rest. All on the server thread.
 */
public interface ServerJob {

    /** What a unit left to do. */
    enum Step {
        /** There is another unit that can run at once. */
        MORE,
        /** Nothing more can be done in this tick. */
        REST
    }

    /** Runs one unit: about one chunk, or one chunk section. */
    Step step();

    /**
     * Told at the end of each tick, after the queue's units.
     *
     * @param tickNanos the server's own time of this tick and the time of all the queue's units in it
     * @return true when the job is over, with its result or its failure set
     */
    boolean tickEnded(long tickNanos);

    /** A unit threw, or the server stops: the job is over and out of the queue. */
    void failed(String why);

    /** Ends the job before its result, as when the run that waits for it timed out. */
    void cancel(String reason);

    boolean isOver();

    /** The failure key when the job is over and failed; null otherwise. */
    String getFailureKey();

    String getFailureDetail();

    /** The word a wait for this job is recorded with, such as {@code land}. */
    String kind();

    /** Adds what the job is about and where it stands. */
    void describe(LogRecord record);
}
