package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

/** Holds a run until a server job is over, and passes the job's own failure on to the step. */
public final class WorkWait implements WaitCondition {

    private final ServerJob job;

    public WorkWait(ServerJob job) {
        this.job = job;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (!job.isOver()) {
            return Poll.pending();
        }
        return job.getFailureKey() == null ? Poll.satisfied() : Poll.failed(job.getFailureKey(), job.getFailureDetail());
    }

    @Override
    public String kind() {
        return job.kind();
    }

    /** The server does the work at its own tick's end, also while the world's time stands still. */
    @Override
    public boolean dependsOnWorldTime() {
        return false;
    }

    @Override
    public void describe(LogRecord record) {
        job.describe(record);
    }

    /** A job nobody waits for any more must not go on in the queue. */
    @Override
    public void ended() {
        job.cancel("waitEnded");
    }
}
