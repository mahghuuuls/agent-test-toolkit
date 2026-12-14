package com.mahghuuuls.agenttesttoolkit.client.screen;

import java.util.List;

/**
 * One screen wait's clock: the class it waits for (empty for any screen), its ticks, and the ticks
 * waited so far. Looked at once when the wait is taken, then once at each client tick's end, each
 * look deciding by {@link ScreenTargets#screenWait}.
 *
 * <p>Pure: the client reads the open screen's class and superclasses and hands them here, so the
 * counting and the timeout are tested without a game.
 */
public final class ScreenWait {

    private final String expect;
    private final int ticks;
    private int waited;

    /**
     * @param expect the full class name the open screen must be or extend; empty for any screen
     * @param ticks  the client ticks the wait lasts
     */
    public ScreenWait(String expect, int ticks) {
        this.expect = expect == null ? "" : expect;
        this.ticks = ticks;
    }

    /** The look as the wait is taken, before any tick has passed: a screen already open passes at once. */
    public ScreenTargets.WaitState taken(List<String> hierarchy) {
        return ScreenTargets.screenWait(hierarchy, expect, waited, ticks);
    }

    /** The look at a client tick's end, one more tick waited. */
    public ScreenTargets.WaitState tickEnd(List<String> hierarchy) {
        waited++;
        return ScreenTargets.screenWait(hierarchy, expect, waited, ticks);
    }

    /** The client ticks waited so far. */
    public int waited() {
        return waited;
    }
}
