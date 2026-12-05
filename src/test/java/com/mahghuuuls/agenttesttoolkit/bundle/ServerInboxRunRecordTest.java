package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Both inboxes record their runs as {@code channel=inbox}; a server inbox run's start and end
 * records say {@code inbox=server}, so a request id can be matched to the right folder.
 */
class ServerInboxRunRecordTest {

    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return new RecordContext.Snapshot(RecordContext.SERVER, 3L);
        }
    };

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    /** The run's BUNDLE_START and BUNDLE_END, in that order. */
    private static List<String> boundaries(RunOrigin origin, UUID runsAs) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("say hi", 0));
        BundleExecution execution = new BundleExecution(new BundleDefinition("b", null, true, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String command) {
                        return CommandOutcome.success();
                    }
                }, CONTEXT);
        execution.bindOperator(runsAs, false, null);
        execution.setOrigin(origin);
        BundleRecorder.recordStart(execution);
        execution.onTick();
        execution.advance(new BundleRecorder());
        assertTrue(execution.isFinished());
        List<String> out = new ArrayList<String>();
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[BUNDLE_START]") || record.contains("[BUNDLE_END]")) {
                out.add(record);
            }
        }
        assertEquals(2, out.size(), out.toString());
        return out;
    }

    @Test
    @DisplayName("a run on the inbox channel that acts as no player, the server inbox's, says inbox=server at both ends")
    void serverInboxRun() {
        for (String record : boundaries(new RunOrigin("Server", RunOrigin.INBOX, 2, "s1"), null)) {
            assertTrue(record.contains("inbox=server"), record);
        }
    }

    @Test
    @DisplayName("a command inbox run, and a console run, say no inbox")
    void otherRunsUnchanged() {
        for (String record : boundaries(new RunOrigin("Dev", RunOrigin.INBOX, 2, "r1"),
                UUID.fromString("00000000-0000-0000-0000-0000000000a1"))) {
            assertFalse(record.contains("inbox="), record);
        }
        ToolkitLog.stopCaptureForTesting();
        ToolkitLog.startCaptureForTesting();
        for (String record : boundaries(new RunOrigin("Server", RunOrigin.CONSOLE, 2), null)) {
            assertFalse(record.contains("inbox="), record);
        }
    }

    /** The BUNDLE_END of a run cut off by a server stop while its second command waits. */
    private static String discardedEnd(RunOrigin origin, UUID runsAs) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("say a", 0));
        commands.add(new BundleCommand("say b", 40));
        BundleExecution execution = new BundleExecution(new BundleDefinition("d", null, true, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String command) {
                        return CommandOutcome.success();
                    }
                }, CONTEXT);
        execution.bindOperator(runsAs, false, null);
        execution.setOrigin(origin);
        BundleRecorder.recordStart(execution);
        execution.onTick();
        execution.advance(new BundleRecorder());
        assertFalse(execution.isFinished());
        BundleRecorder.recordDiscarded(execution);
        String end = null;
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[BUNDLE_END]")) {
                assertEquals(null, end, "one end record");
                end = record;
            }
        }
        assertTrue(end != null && end.contains("discardedOnServerStop=true"), String.valueOf(end));
        return end;
    }

    @Test
    @DisplayName("a server inbox run discarded at a server stop says inbox=server on its end record")
    void discardedServerInboxRun() {
        String end = discardedEnd(new RunOrigin("Server", RunOrigin.INBOX, 2, "s2"), null);
        assertTrue(end.contains("inbox=server"), end);
    }

    @Test
    @DisplayName("a command inbox run discarded at a server stop says no inbox")
    void discardedCommandInboxRun() {
        String end = discardedEnd(new RunOrigin("Dev", RunOrigin.INBOX, 2, "r2"),
                UUID.fromString("00000000-0000-0000-0000-0000000000a1"));
        assertFalse(end.contains("inbox="), end);
    }
}
