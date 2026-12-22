package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** When the command after a {@code devtool run} runs, with both runs in the real scheduler. */
class NestedDelayTest {

    private final BundleScheduler scheduler = new BundleScheduler();
    /** Each command, and each end of a run as {@code end <name>}, with the scheduler tick it came in. */
    private final Map<String, Integer> ticks = new LinkedHashMap<String, Integer>();
    private int now;

    private final BundleExecution.Listener listener = new BundleExecution.Listener() {
        @Override
        public void onCommandFailed(BundleExecution e, int i, String c, String d) {
        }

        @Override
        public void onFinished(BundleExecution e) {
            ticks.put("end " + e.getBundleName(), now);
        }
    };

    private BundleExecution run(String name, boolean stopOnFailure, final BundleExecution child, final String failing,
                                BundleCommand... commands) {
        final BundleExecution[] self = new BundleExecution[1];
        List<BundleCommand> list = new ArrayList<BundleCommand>(Arrays.asList(commands));
        self[0] = new BundleExecution(new BundleDefinition(name, null, stopOnFailure, list), new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                ticks.put(command, now);
                if ("nest".equals(command)) {
                    // As devtool run does: submitted while its parent has its turn, then awaited.
                    scheduler.submit(child);
                    self[0].awaitChild(child);
                }
                return command.equals(failing) ? CommandOutcome.failure("boom") : CommandOutcome.success();
            }
        }, new ContextSource() {
            @Override
            public RecordContext.Snapshot snapshot() {
                return RecordContext.Snapshot.NONE;
            }
        });
        return self[0];
    }

    private void play(BundleExecution parent) {
        scheduler.submit(parent);
        for (now = 1; now <= 200; now++) {
            scheduler.tick(listener);
        }
    }

    @Test
    @DisplayName("a delay after a nested run counts from the tick the nested run ended in")
    void delayCountsFromTheEnd() {
        BundleExecution child = run("child", true, null, null, new BundleCommand("c1", 0), new BundleCommand("c2", 40));
        play(run("parent", true, child, null, new BundleCommand("nest", 0), new BundleCommand("after", 20),
                new BundleCommand("last", 5)));
        assertEquals(ticks.get("c1") + 40, (int) ticks.get("end child"));
        assertEquals(ticks.get("end child") + 20, (int) ticks.get("after"));
        assertEquals(ticks.get("after") + 5, (int) ticks.get("last"));
    }

    @Test
    @DisplayName("without a delay the next command runs in the tick the parent goes on, the one after the child's end")
    void noDelay() {
        BundleExecution child = run("child", true, null, null, new BundleCommand("c1", 0), new BundleCommand("c2", 7));
        play(run("parent", true, child, null, new BundleCommand("nest", 0), new BundleCommand("after", 0)));
        assertEquals(ticks.get("end child") + 1, (int) ticks.get("after"));
    }

    @Test
    @DisplayName("the same after a nested run that failed, when the parent goes on")
    void afterAFailure() {
        BundleExecution child = run("child", true, null, "c2", new BundleCommand("c1", 0), new BundleCommand("c2", 10));
        play(run("parent", false, child, null, new BundleCommand("nest", 0), new BundleCommand("after", 20)));
        assertEquals(ticks.get("end child") + 20, (int) ticks.get("after"));
    }
}
