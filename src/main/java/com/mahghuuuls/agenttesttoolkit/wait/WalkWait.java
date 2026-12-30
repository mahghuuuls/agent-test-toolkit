package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import com.mahghuuuls.agenttesttoolkit.walk.Walks;

import java.util.UUID;

/**
 * Holds a run until the owner ended their tour. What they answered is not judged: a place that looks
 * wrong is what the tour was for.
 */
public final class WalkWait implements WaitCondition {

    public static final String KEY_INCOMPLETE = "devtool.walk.incomplete";

    private final UUID player;
    private final WalkRun walk;

    public WalkWait(UUID player, WalkRun walk) {
        this.player = player;
        this.walk = walk;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (!walk.isOver()) {
            return Poll.pending();
        }
        return walk.isEndedByOwner() ? Poll.satisfied() : Poll.failed(KEY_INCOMPLETE, "label=" + walk.getLabel()
                + " endedBy=" + walk.getEndedBy() + " returned=" + walk.isReturned());
    }

    @Override
    public String kind() {
        return "walk";
    }

    @Override
    public void describe(LogRecord record) {
        record.add("label", walk.getLabel());
        Walks.describe(walk, record);
    }

    /** A run that ends first ends the tour, which brings the owner back. */
    @Override
    public void ended() {
        if (!walk.isOver()) {
            Walks.end(player, WalkRun.STOPPED);
        }
    }
}
