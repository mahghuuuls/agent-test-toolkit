package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * Parks a bundle on a step that {@link DeferredSends} holds for a teleport: until it is sent, and
 * then, when the step waits, on its answer as it would have waited unheld.
 *
 * <p>A held step parks its bundle even without {@code wait=}, so the next step never reaches the
 * client before it: a turn held for a teleport and then a click must still turn before the click.
 * A step that stays held fails the bundle step with {@link DeferredSends#KEY_TELEPORT_PENDING}, or
 * with the refusal met when it was finally sent; a player who left cancels it. A wait that ends
 * while the step is still held, as when its bundle stops, takes the step out of the hold, so it is
 * never sent after its bundle gave up on it.
 */
public final class TeleportHoldWait implements WaitCondition {

    private final DeferredSends.Held held;
    /** The wait on the step's answer once sent; null for a step that does not wait. */
    private final WaitCondition after;
    private final String playerName;
    private final boolean forwarded;
    private final String step;
    private final long requestTick;

    /**
     * The time limit of a run parked on a held step: the longest hold, a tick for the send, and the
     * time the step's own wait takes after it is sent.
     *
     * @param answerTicks the step's {@code waitTicks}, or 0 when it does not wait
     */
    public static int timeoutFor(int answerTicks) {
        return DeferredSends.MAX_HOLD_TICKS + 1 + answerTicks;
    }

    public TeleportHoldWait(DeferredSends.Held held, WaitCondition after, String playerName, boolean forwarded,
                            String step, long requestTick) {
        this.held = held;
        this.after = after;
        this.playerName = playerName;
        this.forwarded = forwarded;
        this.step = step;
        this.requestTick = requestTick;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        switch (held.getState()) {
            case HELD:
                return Poll.pending();
            case FAILED:
                return Poll.failed(held.getKey(), held.getDetail());
            case DROPPED:
                return Poll.cancelled(forwarded ? ClientActionWait.REASON_TARGET_LOST
                        : ClientActionWait.REASON_SENDER_LOST);
            default:
                return after == null ? Poll.satisfied() : after.poll(elapsedTicks);
        }
    }

    /** The run's time limit, passed on to the wait on the answer, which counts from the same start. */
    @Override
    public void parked(int timeoutTicks) {
        if (after != null) {
            after.parked(timeoutTicks);
        }
    }

    @Override
    public String kind() {
        return after == null ? ClientActionWait.KIND : after.kind();
    }

    @Override
    public void ended() {
        DeferredSends.cancel(held);
        if (after != null) {
            after.ended();
        }
    }

    @Override
    public String subject() {
        return playerName == null ? null : "player=" + playerName;
    }

    /** The answer's fields when the step waits, else the player and the step; then the ticks held. */
    @Override
    public void describe(LogRecord record) {
        if (after != null) {
            after.describe(record);
        } else {
            record.add("player", playerName);
            record.add("step", step);
            record.add("requestTick", requestTick);
        }
        record.add("heldForTeleport", held.getHeldTicks());
    }
}
