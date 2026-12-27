package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** What a run that waits for a server job hears from it, and what the job hears from the run. */
class WorkWaitTest {

    private static final class Job implements ServerJob {
        boolean over;
        String key;
        String cancelled;

        @Override
        public Step step() {
            return Step.REST;
        }

        @Override
        public boolean tickEnded(long tickNanos) {
            return over;
        }

        @Override
        public void failed(String why) {
        }

        @Override
        public void cancel(String reason) {
            cancelled = reason;
        }

        @Override
        public boolean isOver() {
            return over;
        }

        @Override
        public String getFailureKey() {
            return key;
        }

        @Override
        public String getFailureDetail() {
            return "why";
        }

        @Override
        public String kind() {
            return "blocks";
        }

        @Override
        public void describe(LogRecord record) {
        }
    }

    private final Job job = new Job();
    private final WorkWait wait = new WorkWait(job);

    @Test
    @DisplayName("a wait lasts as long as the job, and takes over its failure")
    void outcome() {
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        job.over = true;
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
        job.key = "devtool.blocks.failed";
        WaitCondition.Poll failed = wait.poll(3);
        assertEquals("devtool.blocks.failed", failed.getKey());
        assertEquals("why", failed.getDetail());
    }

    @Test
    @DisplayName("a wait that ends cancels its job, so no job goes on that nobody waits for")
    void cancels() {
        assertNull(job.cancelled);
        wait.ended();
        assertEquals("waitEnded", job.cancelled);
    }
}
