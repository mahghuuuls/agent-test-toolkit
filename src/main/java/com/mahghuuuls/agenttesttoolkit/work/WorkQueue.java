package com.mahghuuuls.agenttesttoolkit.work;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Runs the server jobs inside one time budget for each tick.
 *
 * <p>One budget for all jobs, so two jobs at once do not slow the server twice as much. At least one
 * unit runs in a tick, or a unit longer than the budget would stop a job for good. The first job of
 * the next tick is another one, so a long job does not keep the others out. The clock is handed in,
 * so the budget is tested without waiting.
 */
public final class WorkQueue {

    /** Half a tick: the server's own work has the other half before it falls behind. */
    public static final long BUDGET_NANOS = 25_000_000L;

    /** The time now, in nanoseconds. */
    public interface Clock {
        long nanos();
    }

    private final Clock clock;
    private final long budgetNanos;
    private final List<ServerJob> jobs = new ArrayList<ServerJob>();
    private long unitsRun;

    public WorkQueue(Clock clock, long budgetNanos) {
        this.clock = clock;
        this.budgetNanos = budgetNanos;
    }

    public void add(ServerJob job) {
        jobs.add(job);
    }

    public boolean isEmpty() {
        return jobs.isEmpty();
    }

    /** Units run since the game started, so a measurement can tell whether some ran meanwhile. */
    public long getUnitsRun() {
        return unitsRun;
    }

    /**
     * One tick's work.
     *
     * @param gameNanos the server's own time of this tick, told to the jobs with the queue's time added
     */
    public void runTick(long gameNanos) {
        long start = clock.nanos();
        List<ServerJob> now = new ArrayList<ServerJob>(jobs);
        boolean ranOne = false;
        for (ServerJob job : now) {
            ServerJob.Step step = ServerJob.Step.MORE;
            while (step == ServerJob.Step.MORE && !job.isOver()
                    && (!ranOne || clock.nanos() - start < budgetNanos)) {
                ranOne = true;
                unitsRun++;
                try {
                    step = job.step();
                } catch (RuntimeException e) {
                    broke(job, e);
                }
            }
        }
        long tickNanos = gameNanos + (clock.nanos() - start);
        for (ServerJob job : now) {
            if (job.isOver() || isDone(job, tickNanos)) {
                jobs.remove(job);
            }
        }
        if (jobs.size() > 1) {
            jobs.add(jobs.remove(0));
        }
    }

    /** A job writes its records here, so another mod's error can surface here as well as in a unit. */
    private static boolean isDone(ServerJob job, long tickNanos) {
        try {
            return job.tickEnded(tickNanos);
        } catch (RuntimeException e) {
            broke(job, e);
            return true;
        }
    }

    /** The place of the error is told too: the job's own detail has only its message. */
    private static void broke(ServerJob job, RuntimeException e) {
        ToolkitLog.error("Work on the server broke", job.kind() + ": " + e
                + (e.getStackTrace().length == 0 ? "" : " at " + e.getStackTrace()[0]));
        job.failed(String.valueOf(e));
    }

    /** Whether a job that is not over yet meets the question. */
    public boolean any(Predicate<ServerJob> question) {
        for (ServerJob job : jobs) {
            if (!job.isOver() && question.test(job)) {
                return true;
            }
        }
        return false;
    }

    /** Drops every job without a word: whoever waited for one is gone with its server. */
    public void forgetAll() {
        jobs.clear();
    }

    /** Ends every job, as when the server stops: its world is about to unload. */
    public void failAll(String why) {
        List<ServerJob> now = new ArrayList<ServerJob>(jobs);
        jobs.clear();
        for (ServerJob job : now) {
            if (!job.isOver()) {
                job.failed(why);
            }
        }
    }
}
