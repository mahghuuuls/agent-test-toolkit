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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When a run watches the world's random ticks: a {@code delayTicks} of 20 or more and a wait whose
 * condition depends on world time start a watch, a shorter delay and a client wait do not; the
 * watch sees the wait's ticks, ends before the delayed step runs or after the wait's own record,
 * and ends when the run is cut off. The run's real state machine with a fake watch that writes
 * what happened to it.
 */
class WorldTickWatchTest {

    private final List<String> events = new ArrayList<String>();

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
    }

    /** Writes each start, each tick it was given, and its end into the events list. */
    private final WorldTickWatch.Factory factory = new WorldTickWatch.Factory() {
        @Override
        public WorldTickWatch start(BundleExecution run, final int index, final String kind) {
            events.add("start " + index + " " + kind);
            return new WorldTickWatch() {
                private int lastTick;

                @Override
                public void tick(int elapsedTicks) {
                    lastTick = elapsedTicks;
                }

                @Override
                public void end() {
                    events.add("end " + index + " " + kind + " after " + lastTick);
                }
            };
        }
    };

    /** A condition that holds after some polls, with a chosen kind and world-time dependence. */
    private static WaitCondition condition(final String kind, final boolean worldTime, final int polls) {
        return new WaitCondition() {
            private int seen;

            @Override
            public Poll poll(int elapsedTicks) {
                return ++seen >= polls ? Poll.satisfied() : Poll.pending();
            }

            @Override
            public String kind() {
                return kind;
            }

            @Override
            public boolean dependsOnWorldTime() {
                return worldTime;
            }

            @Override
            public void describe(LogRecord record) {
            }
        };
    }

    private BundleExecution run(final WaitCondition wait, BundleCommand... commands) {
        final BundleExecution[] holder = new BundleExecution[1];
        BundleExecution execution = new BundleExecution(
                new BundleDefinition("watched", null, true, Arrays.asList(commands)), new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String command) {
                        events.add("ran " + command);
                        if ("wait".equals(command)) {
                            holder[0].await(wait, 500);
                        }
                        return CommandOutcome.success();
                    }
                }, new ContextSource() {
                    @Override
                    public RecordContext.Snapshot snapshot() {
                        return RecordContext.Snapshot.NONE;
                    }
                });
        holder[0] = execution;
        execution.watchWorldTicks(factory);
        return execution;
    }

    private static void finish(BundleExecution execution) {
        BundleRecorder recorder = new BundleRecorder();
        for (int i = 0; i < 1000 && !execution.isFinished(); i++) {
            execution.onTick();
            execution.advance(recorder);
        }
        assertTrue(execution.isFinished());
    }

    @Test
    @DisplayName("a delay of 20 or more is watched from its start until its step is due, and the watch ends before the step runs")
    void longDelayWatched() {
        finish(run(null, new BundleCommand("first", 20), new BundleCommand("second", 19),
                new BundleCommand("third", 40)));
        assertEquals(Arrays.asList(
                "start 0 delayTicks", "end 0 delayTicks after 20", "ran first",
                "ran second",
                "start 2 delayTicks", "end 2 delayTicks after 40", "ran third"), events);
    }

    @Test
    @DisplayName("a world-time wait is watched for its length and ends after its own record; a client wait is not watched")
    void worldTimeWaitWatched() {
        finish(run(condition("record", true, 30), new BundleCommand("wait", 0), new BundleCommand("after", 0)));
        assertEquals(Arrays.asList("ran wait", "start 0 record", "end 0 record after 30", "ran after"), events);

        events.clear();
        finish(run(condition("client", false, 30), new BundleCommand("wait", 0), new BundleCommand("after", 0)));
        assertEquals(Arrays.asList("ran wait", "ran after"), events);
    }

    @Test
    @DisplayName("a run without watches set watches nothing, as in every test that predates them")
    void noFactoryNoWatch() {
        BundleExecution execution = run(null, new BundleCommand("first", 40));
        execution.watchWorldTicks(null);
        finish(execution);
        assertEquals(Arrays.asList("ran first"), events);
    }

    @Test
    @DisplayName("a watched delay ends when its run is cut off by its operator's death")
    void cutOffEndsWatch() {
        BundleExecution execution = run(null, new BundleCommand("first", 100));
        execution.bindOperator(java.util.UUID.randomUUID(), false, null);
        BundleRecorder recorder = new BundleRecorder();
        for (int i = 0; i < 30; i++) {
            execution.onTick();
            execution.advance(recorder);
        }
        execution.operatorDied();
        execution.onTick();
        execution.advance(recorder);
        assertTrue(execution.isFinished());
        assertEquals(Arrays.asList("start 0 delayTicks", "end 0 delayTicks after 31"), events);
    }
}
