package com.mahghuuuls.agenttesttoolkit.bundle;

/**
 * Watches, during one of a run's world-time waits, whether the world around the run gets random
 * ticks, and says so at the wait's end when it did not.
 *
 * <p>A world-time wait is a {@code delayTicks} of {@link #MIN_DELAY_TICKS} or more before a step,
 * or a wait whose condition {@link WaitCondition#dependsOnWorldTime depends on world time}. Such a
 * wait looks the same in the log whether the world could change during it or not, and a world
 * watched only by a spectator does not get random ticks, so a crop that never grew would read as
 * a defect of the mod under test. The watch only reads the world and writes its own record; it
 * never changes a wait's outcome or fails a run.
 *
 * <p>Defined here, free of game types, so the run decides when a watch starts and ends and a test
 * can check that with a fake; the implementation that reads the world lives in {@code wait}.
 */
public interface WorldTickWatch {

    /** The kind a delay's watch names, the bundle's own word for it. */
    String KIND_DELAY = "delayTicks";
    /** The shortest delay that is watched; a shorter one could not be checked even once. */
    int MIN_DELAY_TICKS = 20;

    /**
     * Called once per server tick while the wait lasts, outside the run's advance, so it must only
     * read the world.
     *
     * @param elapsedTicks ticks since the wait began
     */
    void tick(int elapsedTicks);

    /** Called once when the wait ends, however it ends, inside the run's turn, so a record it writes reaches the run's result file. */
    void end();

    /** Starts watches for one run. */
    interface Factory {
        /**
         * @param run   the run that waits
         * @param index the index of the step the wait belongs to: the waiting step, or for a delay the step it delays
         * @param kind  {@link #KIND_DELAY} or the waiting condition's kind
         * @return the watch; null to watch nothing
         */
        WorldTickWatch start(BundleExecution run, int index, String kind);
    }
}
