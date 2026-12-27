package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

/**
 * Gives a held area back, one chunk for each unit.
 *
 * <p>Forge copies its whole list of kept chunks for every chunk that is given back, so thousands at
 * once stop the server for seconds. An end that cannot wait, such as the server's stop, gives back
 * the rest at once.
 */
final class LandRelease implements ServerJob {

    private final Ground ground;
    private boolean over;

    LandRelease(Ground ground) {
        this.ground = ground;
    }

    @Override
    public Step step() {
        over = !ground.letGoOne();
        return over ? Step.REST : Step.MORE;
    }

    @Override
    public boolean tickEnded(long tickNanos) {
        return over;
    }

    /** Gives back all that is left. */
    void finish() {
        if (!over) {
            over = true;
            ground.letGo();
        }
    }

    @Override
    public void failed(String why) {
        finish();
    }

    @Override
    public void cancel(String reason) {
        finish();
    }

    @Override
    public boolean isOver() {
        return over;
    }

    @Override
    public String getFailureKey() {
        return null;
    }

    @Override
    public String getFailureDetail() {
        return null;
    }

    @Override
    public String kind() {
        return "landRelease";
    }

    @Override
    public void describe(LogRecord record) {
        record.add("dimension", ground.dimension());
    }
}
