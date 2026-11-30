package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A wait that names what it waited on: its timeout or cancellation carries the name after the key,
 * in the failure record, the run's first failure detail (which the inbox answer copies) and the
 * caller's line, so a client that never answered is named even when it was another player's.
 */
class WaitSubjectTest {

    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return new RecordContext.Snapshot(RecordContext.SERVER, 7L);
        }
    };

    @BeforeEach
    void startCapture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stopCapture() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static final class Named implements WaitCondition {
        private final String subject;
        private final boolean cancel;

        Named(String subject, boolean cancel) {
            this.subject = subject;
            this.cancel = cancel;
        }

        @Override
        public Poll poll(int elapsedTicks) {
            return cancel ? Poll.cancelled("senderLost") : Poll.pending();
        }

        @Override
        public String kind() {
            return "client";
        }

        @Override
        public String subject() {
            return subject;
        }

        @Override
        public void describe(LogRecord record) {
        }
    }

    private static BundleExecution run(final WaitCondition condition, final List<String> reports) {
        final BundleExecution[] self = new BundleExecution[1];
        CommandDispatcher dispatcher = new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                if ("wait".equals(command)) {
                    self[0].await(condition, 3);
                }
                return CommandOutcome.success();
            }

            @Override
            public void report(String message, boolean failure) {
                reports.add(message);
            }
        };
        self[0] = new BundleExecution(new BundleDefinition("named", null, true,
                Arrays.asList(new BundleCommand("wait", 0), new BundleCommand("after", 0))), dispatcher, CONTEXT);
        BundleRecorder recorder = new BundleRecorder();
        for (int i = 0; i < 10 && !self[0].isFinished(); i++) {
            self[0].onTick();
            self[0].advance(recorder);
        }
        return self[0];
    }

    private static String errorRecord() {
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[ERROR]")) {
                return line;
            }
        }
        return "";
    }

    @Test
    @DisplayName("a timeout names the player after devtool.wait.timeout")
    void timeoutNamesSubject() {
        List<String> reports = new ArrayList<String>();
        BundleExecution execution = run(new Named("player=Bob", false), reports);
        assertEquals(BundleExecution.KEY_WAIT_TIMEOUT, execution.getFirstFailure(), "the key alone, for matching");
        assertEquals("devtool.wait.timeout: player=Bob", execution.getFirstFailureDetail());
        assertTrue(errorRecord().contains("player=Bob"), errorRecord());
        assertTrue(reports.get(reports.size() - 1).contains("player=Bob"), reports.toString());
    }

    @Test
    @DisplayName("a cancellation names the player after devtool.wait.cancelled")
    void cancelNamesSubject() {
        List<String> reports = new ArrayList<String>();
        BundleExecution execution = run(new Named("player=Bob", true), reports);
        assertEquals(BundleExecution.KEY_WAIT_CANCELLED, execution.getFirstFailure());
        assertEquals("devtool.wait.cancelled: player=Bob", execution.getFirstFailureDetail());
    }

    @Test
    @DisplayName("a wait that names nothing keeps the key alone, as before")
    void noSubject() {
        BundleExecution execution = run(new Named(null, false), new ArrayList<String>());
        assertEquals(BundleExecution.KEY_WAIT_TIMEOUT, execution.getFirstFailure());
        assertNull(execution.getFirstFailureDetail());
    }
}
