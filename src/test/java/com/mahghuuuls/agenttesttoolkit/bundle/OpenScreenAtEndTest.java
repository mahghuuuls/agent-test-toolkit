package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a run's end says of the screen left open. */
class OpenScreenAtEndTest {

    private static final UUID OPERATOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final List<String> chat = new ArrayList<String>();

    @BeforeEach
    void capture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        BundleRecorder.setOpenScreens(player -> "unknown");
        BundleRecorder.setLandAsleep(lastTicks -> null);
    }

    private BundleExecution run(BundleExecution parent, UUID operator, Boolean quiet) {
        BundleExecution execution = new BundleExecution(new BundleDefinition("b", null, true, false, false, quiet,
                Collections.singletonList(new BundleCommand("one", 0))), new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                return CommandOutcome.success();
            }

            @Override
            public void report(String message, boolean failure) {
                assertFalse(failure);
                chat.add(message);
            }
        }, () -> RecordContext.Snapshot.NONE);
        execution.setQuiet(quiet);
        execution.bindOperator(operator, false, parent);
        return execution;
    }

    private static String end(BundleExecution execution) {
        execution.advance(new BundleRecorder());
        String found = null;
        for (String record : ToolkitLog.capturedForTesting()) {
            found = record.contains("[BUNDLE_END]") ? record : found;
        }
        return found;
    }

    @Test
    @DisplayName("an open screen is named on the end record and in one chat line, and the run passes")
    void open() {
        BundleRecorder.setOpenScreens(player -> OPERATOR.equals(player) ? "a.Chest" : "unknown");
        String record = end(run(null, OPERATOR, false));
        assertTrue(record.contains("openScreen=a.Chest") && record.contains("failed=0"), record);
        assertEquals(1, chat.size());
        assertTrue(chat.get(0).contains("a.Chest"), chat.get(0));
    }

    @Test
    @DisplayName("the end record says whether tested land slept, and nothing without such land")
    void landAsleep() {
        assertFalse(end(run(null, OPERATOR, true)).contains("landAsleep"));
        BundleRecorder.setLandAsleep(lastTicks -> Boolean.FALSE);
        assertTrue(end(run(null, OPERATOR, true)).contains(" landAsleep=false"));
        BundleRecorder.setLandAsleep(lastTicks -> Boolean.TRUE);
        assertTrue(end(run(null, OPERATOR, true)).contains(" landAsleep=true"));
    }

    @Test
    @DisplayName("no chat line for a quiet run, a nested run, no screen, or a client that did not say")
    void silent() {
        BundleRecorder.setOpenScreens(player -> "a.Chest");
        assertTrue(end(run(null, OPERATOR, true)).contains("openScreen=a.Chest"));
        assertTrue(end(run(run(null, OPERATOR, false), OPERATOR, false)).contains("openScreen=a.Chest"));
        BundleRecorder.setOpenScreens(player -> "none");
        assertTrue(end(run(null, OPERATOR, false)).contains("openScreen=none"));
        BundleRecorder.setOpenScreens(player -> "unknown");
        assertTrue(end(run(null, OPERATOR, false)).contains("openScreen=unknown"));
        assertEquals(Collections.emptyList(), chat);
    }

    @Test
    @DisplayName("a run that acts as no player has no such field")
    void noOperator() {
        BundleRecorder.setOpenScreens(player -> "a.Chest");
        assertFalse(end(run(null, null, false)).contains("openScreen"));
    }
}
