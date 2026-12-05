package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.hold.Hold;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * {@code hold ... wait=done}: parks a bundle until its hold ends. A hold that ran all its ticks
 * satisfies the wait; one that ended any other way (released, replaced, the player died, left or
 * changed dimension, started riding, was moved away, the session or the server stopped) fails it with
 * {@link Holds#KEY_ENDED}, the detail naming why, so the next step never runs on a player who was
 * not held as long as the bundle asked.
 */
public final class HoldWait implements WaitCondition {

    public static final String KIND = "hold";
    /** Room beyond the hold's own ticks for the tick it ends in to be seen. */
    static final int MARGIN_TICKS = 20;

    private final Hold hold;

    public HoldWait(Hold hold) {
        if (hold == null) {
            throw new IllegalArgumentException("hold must not be null");
        }
        this.hold = hold;
    }

    /** The run's time limit for a hold of this many ticks. */
    public static int timeoutFor(int ticks) {
        return ticks + MARGIN_TICKS;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        String reason = hold.getEndReason();
        if (reason == null) {
            return Poll.pending();
        }
        if (Holds.REASON_DONE.equals(reason)) {
            return Poll.satisfied();
        }
        return Poll.failed(Holds.KEY_ENDED, "reason=" + reason + " heldTicks=" + hold.getHeldTicks()
                + " ticks=" + hold.getTicks());
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public String subject() {
        return "player=" + hold.getPlayerName();
    }

    @Override
    public void describe(LogRecord record) {
        record.add("player", hold.getPlayerName());
        record.add("ticks", hold.getTicks());
        record.add("heldTicks", hold.getHeldTicks());
        record.add("teleports", hold.getTeleports());
        if (hold.getEndReason() != null) {
            record.add("holdEnded", hold.getEndReason());
        }
    }
}
