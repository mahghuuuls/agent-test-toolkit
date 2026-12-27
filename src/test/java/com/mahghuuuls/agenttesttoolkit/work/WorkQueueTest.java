package com.mahghuuuls.agenttesttoolkit.work;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The budget of a tick with a clock the test moves: how many units run, for whom, and what ends a job. */
class WorkQueueTest {

    private static final long MS = 1_000_000L;

    private long now;

    /** A job whose units take a fixed time. */
    private final class Job implements ServerJob {
        final long unitNanos;
        final int units;
        int done;
        long lastTick;
        String failure;
        boolean throwing;
        boolean throwingAtEnd;

        Job(long unitMillis, int units) {
            this.unitNanos = unitMillis * MS;
            this.units = units;
        }

        @Override
        public Step step() {
            if (throwing) {
                throw new IllegalStateException("broken");
            }
            now += unitNanos;
            done++;
            return done < units ? Step.MORE : Step.REST;
        }

        @Override
        public boolean tickEnded(long tickNanos) {
            lastTick = tickNanos;
            if (throwingAtEnd) {
                throw new IllegalStateException("broken record");
            }
            return done >= units;
        }

        @Override
        public void failed(String why) {
            failure = why;
        }

        @Override
        public void cancel(String reason) {
            failure = reason;
        }

        @Override
        public boolean isOver() {
            return failure != null || done >= units && !throwingAtEnd;
        }

        @Override
        public String getFailureKey() {
            return failure;
        }

        @Override
        public String getFailureDetail() {
            return null;
        }

        @Override
        public String kind() {
            return "test";
        }

        @Override
        public void describe(LogRecord record) {
        }
    }

    private final WorkQueue queue = new WorkQueue(() -> now, 25 * MS);

    @Test
    @DisplayName("units run until the budget is used, and the rest in the next ticks")
    void budget() {
        Job job = new Job(10, 7);
        queue.add(job);
        queue.runTick(0);
        // 0, 10 and 20 ms are below 25; at 30 the tick's work is over.
        assertEquals(3, job.done);
        queue.runTick(0);
        queue.runTick(0);
        assertEquals(7, job.done);
        assertTrue(queue.isEmpty());
        assertEquals(7, queue.getUnitsRun());
    }

    @Test
    @DisplayName("a unit longer than the budget still runs once in each tick")
    void slowUnit() {
        Job job = new Job(80, 2);
        queue.add(job);
        queue.runTick(0);
        assertEquals(1, job.done);
        queue.runTick(0);
        assertEquals(2, job.done);
    }

    @Test
    @DisplayName("two jobs share one budget, and take turns at being first")
    void shared() {
        Job first = new Job(30, 5);
        Job second = new Job(30, 5);
        queue.add(first);
        queue.add(second);
        queue.runTick(0);
        assertEquals(1, first.done);
        assertEquals(0, second.done);
        queue.runTick(0);
        assertEquals(1, first.done);
        assertEquals(1, second.done);
    }

    @Test
    @DisplayName("a job hears the tick's whole time: the server's own and the queue's")
    void tickTime() {
        Job job = new Job(10, 5);
        queue.add(job);
        queue.runTick(40 * MS);
        assertEquals(70 * MS, job.lastTick);
    }

    @Test
    @DisplayName("a unit that throws ends its own job and no other")
    void throwing() {
        Job broken = new Job(1, 5);
        broken.throwing = true;
        Job other = new Job(1, 2);
        queue.add(broken);
        queue.add(other);
        queue.runTick(0);
        assertTrue(broken.failure.contains("broken"));
        assertEquals(2, other.done);
        assertTrue(queue.isEmpty());
    }

    @Test
    @DisplayName("an error at a tick's end stays in its job too, and the record names its place")
    void throwingAtEnd() {
        Job broken = new Job(1, 1);
        broken.throwingAtEnd = true;
        Job other = new Job(1, 1);
        queue.add(broken);
        queue.add(other);
        ToolkitLog.startCaptureForTesting();
        try {
            queue.runTick(0);
            String error = ToolkitLog.capturedForTesting().get(0);
            assertTrue(error.contains("test: ") && error.contains("broken record at ") && error.contains("tickEnded"), error);
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
        assertTrue(broken.failure.contains("broken record"));
        assertEquals(1, other.done);
        assertTrue(queue.isEmpty());
    }

    @Test
    @DisplayName("the queue is asked about running jobs only")
    void any() {
        Job job = new Job(1, 5);
        queue.add(job);
        assertTrue(queue.any(one -> one == job));
        assertFalse(queue.any(one -> one != job));
        job.cancel("over");
        assertFalse(queue.any(one -> one == job));
    }

    @Test
    @DisplayName("a new server forgets the jobs of the last one, and none of them ends in it")
    void forget() {
        Job job = new Job(1, 5);
        queue.add(job);
        queue.forgetAll();
        assertTrue(queue.isEmpty());
        assertNull(job.failure);
        assertEquals(0, job.done);
    }

    @Test
    @DisplayName("a server stop fails every job and empties the queue")
    void stop() {
        Job job = new Job(1, 5);
        queue.add(job);
        queue.failAll("serverStopping");
        assertEquals("serverStopping", job.failure);
        assertTrue(queue.isEmpty());
    }
}
