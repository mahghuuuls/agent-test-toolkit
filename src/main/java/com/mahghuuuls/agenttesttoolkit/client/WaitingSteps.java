package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * The screen steps that wait for a queued click or typing under way, so one step's events never
 * mix with another's: the steps that use the game's pointer or the input queues, or open a
 * screen, wait in order and are taken once nothing is under way; at most {@link #MAX_WAITING}
 * wait, more than any bundle sends in a few ticks. Pure, so the order is tested without a game.
 *
 * @param <T> a waiting step
 */
final class WaitingSteps<T> {

    /** More steps waiting than any bundle sends in a few ticks. */
    static final int MAX_WAITING = 16;

    /** Whether a queued click or typing is under way. */
    interface Busy {
        boolean isBusy();
    }

    /** Takes one step that waited. */
    interface Taker<T> {
        void take(T step);
    }

    private final List<T> waiting = new ArrayList<T>();

    /** The steps that wait for a queued click or typing under way: those using the pointer or the input queues, or opening a screen. */
    static boolean usesInput(String step) {
        return ScreenOptions.CLICK.equals(step) || ScreenOptions.SCROLL.equals(step) || ScreenOptions.HOVER.equals(step)
                || ScreenOptions.POINTER.equals(step) || ScreenOptions.TYPE.equals(step)
                || ScreenOptions.CONFIG.equals(step);
    }

    /** Keeps a step to take later; false when {@link #MAX_WAITING} already wait. */
    boolean offer(T step) {
        if (waiting.size() >= MAX_WAITING) {
            return false;
        }
        waiting.add(step);
        return true;
    }

    /**
     * Takes the waiting steps in order while nothing is under way; a step taken that starts a
     * queued click or typing leaves the rest waiting for it in turn.
     */
    void takeWhileFree(Busy busy, Taker<T> taker) {
        if (busy.isBusy()) {
            return;
        }
        List<T> due = new ArrayList<T>(waiting);
        waiting.clear();
        for (int i = 0; i < due.size(); i++) {
            if (busy.isBusy()) {
                waiting.addAll(due.subList(i, due.size()));
                return;
            }
            taker.take(due.get(i));
        }
    }

    int size() {
        return waiting.size();
    }
}
