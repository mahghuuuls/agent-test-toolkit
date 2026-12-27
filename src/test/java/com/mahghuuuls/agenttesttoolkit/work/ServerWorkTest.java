package com.mahghuuuls.agenttesttoolkit.work;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ServerWorkTest {

    /** A job that would go on for ever, and what it was told. */
    private static final class Endless implements ServerJob {
        final List<String> told = new ArrayList<String>();

        @Override
        public String kind() {
            return "test";
        }

        @Override
        public Step step() {
            return Step.REST;
        }

        @Override
        public boolean tickEnded(long tickNanos) {
            return false;
        }

        @Override
        public boolean isOver() {
            return false;
        }

        @Override
        public void failed(String why) {
            told.add(why);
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
        public void describe(LogRecord record) {
        }

        @Override
        public void cancel(String reason) {
            told.add(reason);
        }
    }

    @Test
    @DisplayName("a stop fails the jobs, and a new server only forgets those that a crash left")
    void stopAndStart() {
        Endless stopped = new Endless();
        ServerWork.start(stopped);
        ServerWork.serverStopping();
        assertEquals(Arrays.asList("serverStopping"), stopped.told);

        Endless left = new Endless();
        ServerWork.start(left);
        ServerWork.serverStarting();
        assertFalse(ServerWork.any(job -> true));
        assertEquals(Collections.<String>emptyList(), left.told);
    }
}
