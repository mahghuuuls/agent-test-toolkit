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
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A bundle parked on a condition.
 *
 * <p>The rules that matter: a satisfied wait continues the bundle; a wait that never
 * resolves ends as a timeout, which is a failure the stop rule sees; a declared key
 * tolerates it; a cancellation is a different key; and a delay after a wait counts from the
 * end of the wait. All of these are invisible from inside a game except as the absence of
 * something, which is why they are pinned here with a fake condition and a fake clock.
 */
class BundleWaitTest {

    @BeforeEach
    void startCapture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stopCapture() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return new RecordContext.Snapshot(RecordContext.SERVER, 500L);
        }
    };

    /** Satisfied after a fixed number of polls, or never, or cancelled on a given poll. */
    private static final class FakeCondition implements WaitCondition {
        private final int satisfiedOnPoll;
        private final int cancelledOnPoll;
        private int polls;

        FakeCondition(int satisfiedOnPoll, int cancelledOnPoll) {
            this.satisfiedOnPoll = satisfiedOnPoll;
            this.cancelledOnPoll = cancelledOnPoll;
        }

        static FakeCondition satisfiedAfter(int polls) {
            return new FakeCondition(polls, -1);
        }

        static FakeCondition never() {
            return new FakeCondition(-1, -1);
        }

        static FakeCondition cancelledOn(int poll) {
            return new FakeCondition(-1, poll);
        }

        @Override
        public Poll poll(int elapsedTicks) {
            polls++;
            if (polls == cancelledOnPoll) {
                return Poll.cancelled("dimensionChanged");
            }
            if (polls == satisfiedOnPoll) {
                return Poll.satisfied();
            }
            return Poll.pending();
        }

        @Override
        public String kind() {
            return "fake";
        }

        @Override
        public void describe(LogRecord record) {
            record.add("polls", polls);
        }
    }

    /**
     * Dispatches everything as a success, and when it sees the wait command, registers the
     * condition with the execution the way the real subcommand does.
     */
    private static class WaitingDispatcher implements CommandDispatcher {
        private final WaitCondition condition;
        private final int timeout;
        private final List<String> dispatched = new ArrayList<String>();
        private final List<String> reports = new ArrayList<String>();
        BundleExecution execution;

        WaitingDispatcher(WaitCondition condition, int timeout) {
            this.condition = condition;
            this.timeout = timeout;
        }

        @Override
        public CommandOutcome dispatch(String command) {
            dispatched.add(command);
            if (command.equals("wait")) {
                execution.await(condition, timeout);
            }
            return CommandOutcome.success();
        }

        @Override
        public void report(String message, boolean failure) {
            reports.add((failure ? "RED " : "") + message);
        }
    }

    private static BundleExecution run(WaitingDispatcher dispatcher, boolean stopOnFailure,
                                       List<String> toleratedOnWait, int delayAfterWait,
                                       BundleRecorder recorder) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("before", 0));
        commands.add(new BundleCommand("wait", 0, toleratedOnWait));
        commands.add(new BundleCommand("after", delayAfterWait));
        BundleDefinition definition =
                new BundleDefinition("waiting_bundle", null, stopOnFailure, commands);
        BundleExecution execution = new BundleExecution(definition, dispatcher, CONTEXT);
        dispatcher.execution = execution;
        int safety = 0;
        while (!execution.isFinished() && safety++ < 500) {
            execution.onTick();
            execution.advance(recorder);
        }
        assertTrue(execution.isFinished(), "execution did not finish");
        return execution;
    }

    private static List<String> records(String eventType) {
        List<String> out = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[" + eventType + "]")) {
                out.add(line);
            }
        }
        return out;
    }

    @Test
    @DisplayName("a satisfied wait continues the bundle and records satisfied")
    void satisfiedWaitContinues() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.satisfiedAfter(3), 100);
        BundleExecution execution =
                run(dispatcher, true, Collections.<String>emptyList(), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait", "after"), dispatcher.dispatched);
        assertEquals(0, execution.getFailed());
        assertFalse(execution.isStoppedEarly());
        List<String> awaits = records("AWAIT");
        assertEquals(1, awaits.size(), awaits.toString());
        assertTrue(awaits.get(0).contains("outcome=satisfied"), awaits.get(0));
        assertTrue(awaits.get(0).contains("condition=fake"), awaits.get(0));
        assertTrue(awaits.get(0).contains("index=1"), awaits.get(0));
        assertTrue(awaits.get(0).contains("polls=3"), awaits.get(0));
        assertTrue(awaits.get(0).contains("bundle=waiting_bundle"), awaits.get(0));
        assertEquals(1, dispatcher.reports.size(), dispatcher.reports.toString());
        assertTrue(dispatcher.reports.get(0).contains("satisfied after"), dispatcher.reports.get(0));
        assertFalse(dispatcher.reports.get(0).startsWith("RED "), dispatcher.reports.get(0));
    }

    @Test
    @DisplayName("a wait that never resolves times out, fails the bundle, and stops it")
    void timeoutIsAFailureThatStops() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.never(), 20);
        BundleExecution execution =
                run(dispatcher, true, Collections.<String>emptyList(), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait"), dispatcher.dispatched);
        assertEquals(1, execution.getFailed());
        assertTrue(execution.isStoppedEarly());
        assertTrue(records("AWAIT").get(0).contains("outcome=timedOut"), records("AWAIT").toString());
        assertTrue(records("AWAIT").get(0).contains("waitedTicks=20"), records("AWAIT").toString());
        List<String> errors = records("ERROR");
        assertEquals(1, errors.size(), errors.toString());
        assertTrue(errors.get(0).contains("detail=" + BundleExecution.KEY_WAIT_TIMEOUT), errors.get(0));
        assertTrue(errors.get(0).contains("index=1"), errors.get(0));
        assertTrue(records("BUNDLE_END").get(0).contains("stoppedEarly=true"));
        // The caller is told, in red, because no command was running when the wait ended.
        assertEquals(1, dispatcher.reports.size(), dispatcher.reports.toString());
        assertTrue(dispatcher.reports.get(0).startsWith("RED "), dispatcher.reports.get(0));
        assertTrue(dispatcher.reports.get(0).contains("timed out after 20 ticks"), dispatcher.reports.get(0));
    }

    @Test
    @DisplayName("a declared timeout key tolerates the timeout and the bundle continues")
    void toleratedTimeoutContinues() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.never(), 20);
        BundleExecution execution = run(dispatcher, true,
                Collections.singletonList(BundleExecution.KEY_WAIT_TIMEOUT), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait", "after"), dispatcher.dispatched);
        assertEquals(0, execution.getFailed());
        assertEquals(1, execution.getTolerated());
        assertTrue(records("AWAIT").get(0).contains("outcome=timedOut"));
        assertTrue(records("ERROR").isEmpty(), records("ERROR").toString());
        assertEquals(1, records("TOLERATED").size(), records("TOLERATED").toString());
        assertTrue(records("TOLERATED").get(0).contains("key=" + BundleExecution.KEY_WAIT_TIMEOUT),
                records("TOLERATED").get(0));
    }

    @Test
    @DisplayName("a wait's records show the command text after placeholders were filled in")
    void waitRecordsShowSubstitutedText() {
        final WaitCondition never = FakeCondition.never();
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("wait for ${operator.name}", 0,
                Collections.singletonList(BundleExecution.KEY_WAIT_TIMEOUT)));
        BundleDefinition definition =
                new BundleDefinition("substituted_wait", null, true, commands);
        final BundleExecution[] holder = new BundleExecution[1];
        CommandDispatcher bound = new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                if (command.startsWith("wait")) {
                    holder[0].await(never, 20);
                }
                return CommandOutcome.success();
            }

            @Override
            public String resolve(String command) {
                return command.replace("${operator.name}", "Developer");
            }
        };
        BundleExecution execution = new BundleExecution(definition, bound, CONTEXT);
        holder[0] = execution;
        BundleRecorder recorder = new BundleRecorder();
        int safety = 0;
        while (!execution.isFinished() && safety++ < 100) {
            execution.onTick();
            execution.advance(recorder);
        }

        assertTrue(execution.isFinished(), "execution did not finish");
        assertTrue(records("AWAIT").get(0).contains("command=\"wait for Developer\""),
                records("AWAIT").get(0));
        assertTrue(records("TOLERATED").get(0).contains("command=\"wait for Developer\""),
                records("TOLERATED").get(0));
    }

    @Test
    @DisplayName("a declared timeout key does not tolerate a cancellation")
    void cancellationIsADifferentKey() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.cancelledOn(2), 100);
        BundleExecution execution = run(dispatcher, true,
                Collections.singletonList(BundleExecution.KEY_WAIT_TIMEOUT), 0, new BundleRecorder());

        assertEquals(1, execution.getFailed());
        assertTrue(execution.isStoppedEarly());
        String await = records("AWAIT").get(0);
        assertTrue(await.contains("outcome=cancelled"), await);
        assertTrue(await.contains("reason=dimensionChanged"), await);
        assertTrue(records("ERROR").get(0).contains("detail=" + BundleExecution.KEY_WAIT_CANCELLED));
    }

    @Test
    @DisplayName("without stopOnFailure a timed-out wait is counted and the bundle goes on")
    void timeoutWithoutStopContinues() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.never(), 5);
        BundleExecution execution =
                run(dispatcher, false, Collections.<String>emptyList(), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait", "after"), dispatcher.dispatched);
        assertEquals(1, execution.getFailed());
        assertFalse(execution.isStoppedEarly());
    }

    @Test
    @DisplayName("a delay after a wait is measured from the end of the wait")
    void delayAfterWaitCountsFromWaitEnd() {
        // Satisfied on the third poll, which is the third tick after the wait command ran on
        // tick 1: ticks 2, 3, 4. Then a delay of 10 puts the next command at tick 14, not at
        // tick 11 as it would if the delay had been measured from the wait command's dispatch.
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.satisfiedAfter(3), 100);
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("wait", 0));
        commands.add(new BundleCommand("after", 10));
        BundleDefinition definition =
                new BundleDefinition("delayed_after_wait", null, true, true, commands);
        BundleExecution execution = new BundleExecution(definition, dispatcher, CONTEXT);
        dispatcher.execution = execution;
        BundleRecorder recorder = new BundleRecorder();
        while (!execution.isFinished()) {
            execution.onTick();
            execution.advance(recorder);
        }
        List<String> steps = records("BUNDLE_STEP");
        assertEquals(2, steps.size(), steps.toString());
        assertTrue(steps.get(1).contains("command=after"), steps.get(1));
        assertTrue(steps.get(1).contains("elapsedTicks=14"), steps.get(1));
    }

    /** Fails with a key and detail on a given poll, as a client that refused the step's action does. */
    private static final class FailingCondition implements WaitCondition {
        private final int failOnPoll;
        private int polls;
        private boolean ended;

        FailingCondition(int failOnPoll) {
            this.failOnPoll = failOnPoll;
        }

        @Override
        public Poll poll(int elapsedTicks) {
            polls++;
            return polls == failOnPoll ? Poll.failed("devtool.client.actionFailed", "result=refused reason=screenOpen")
                    : Poll.pending();
        }

        @Override
        public String kind() {
            return "client";
        }

        @Override
        public void ended() {
            ended = true;
        }

        @Override
        public void describe(LogRecord record) {
            record.add("polls", polls);
        }
    }

    @Test
    @DisplayName("a failed poll is the step's command failure: its key and detail, the AWAIT record, and the stop rule")
    void failedPollFailsTheStep() {
        FailingCondition condition = new FailingCondition(2);
        WaitingDispatcher dispatcher = new WaitingDispatcher(condition, 100);
        BundleExecution execution =
                run(dispatcher, true, Collections.<String>emptyList(), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait"), dispatcher.dispatched, "stopOnFailure stops at the step");
        assertEquals(1, execution.getFailed());
        assertTrue(execution.isStoppedEarly());
        assertTrue(condition.ended, "the condition is told the wait is over");
        assertEquals("devtool.client.actionFailed", execution.getFirstFailure());
        assertEquals("devtool.client.actionFailed", execution.getFirstFailureKey(), "the key is kept as data");
        assertEquals("devtool.client.actionFailed: result=refused reason=screenOpen", execution.getFirstFailureDetail());
        String await = records("AWAIT").get(0);
        assertTrue(await.contains("outcome=failed"), await);
        assertTrue(await.contains("key=devtool.client.actionFailed"), await);
        assertTrue(await.contains("condition=client"), await);
        assertTrue(await.contains("waitedTicks=2"), await);
        assertFalse(await.contains("reason="), "a failure key is not a reason word: " + await);
        String error = records("ERROR").get(0);
        assertTrue(error.contains("devtool.client.actionFailed: result=refused reason=screenOpen"), error);
        assertTrue(error.contains("index=1"), error);
        assertTrue(dispatcher.reports.get(0).startsWith("RED "), dispatcher.reports.toString());
        assertTrue(dispatcher.reports.get(0).contains("failed after 2 ticks"), dispatcher.reports.toString());
    }

    @Test
    @DisplayName("a failed poll's key declared in toleratedFailures is tolerated, and the bundle goes on")
    void failedPollTolerated() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(new FailingCondition(1), 100);
        BundleExecution execution = run(dispatcher, true,
                Collections.singletonList("devtool.client.actionFailed"), 0, new BundleRecorder());

        assertEquals(Arrays.asList("before", "wait", "after"), dispatcher.dispatched);
        assertEquals(0, execution.getFailed());
        assertEquals(1, execution.getToleratedDeclared());
        assertTrue(records("AWAIT").get(0).contains("outcome=failed"), records("AWAIT").toString());
        assertTrue(records("TOLERATED").get(0).contains("key=devtool.client.actionFailed"),
                records("TOLERATED").toString());
        assertTrue(records("TOLERATED").get(0)
                .contains("detail=\"devtool.client.actionFailed: result=refused reason=screenOpen"),
                "why the tolerated wait failed: " + records("TOLERATED"));
        assertTrue(records("ERROR").isEmpty(), records("ERROR").toString());
    }

    @Test
    @DisplayName("a declared timeout key does not tolerate a failed poll, and a failed poll never waits for the deadline")
    void failedPollIsItsOwnKey() {
        WaitingDispatcher dispatcher = new WaitingDispatcher(new FailingCondition(1), 100);
        BundleExecution execution = run(dispatcher, true,
                Collections.singletonList(BundleExecution.KEY_WAIT_TIMEOUT), 0, new BundleRecorder());
        assertEquals(1, execution.getFailed());
        assertTrue(execution.getDurationTicks() < 100, "ended on the failing poll: " + execution.getDurationTicks());
    }

    @Test
    @DisplayName("a failed poll needs a key")
    void failedPollNeedsKey() {
        assertThrows(IllegalArgumentException.class, () -> WaitCondition.Poll.failed(null, "x"));
        assertThrows(IllegalArgumentException.class, () -> WaitCondition.Poll.failed("", "x"));
        assertEquals(null, WaitCondition.Poll.failed("k", null).getReason(), "a failure has no cancellation reason");
    }

    @Test
    @DisplayName("registering a wait needs a positive timeout and refuses a second wait")
    void awaitGuards() {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("wait", 0));
        BundleExecution execution = new BundleExecution(
                new BundleDefinition("guarded", null, true, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String command) {
                        return CommandOutcome.success();
                    }
                }, CONTEXT);
        assertThrows(IllegalArgumentException.class,
                () -> execution.await(FakeCondition.never(), 0));
        execution.await(FakeCondition.never(), 5);
        assertTrue(execution.isWaiting());
        assertThrows(IllegalStateException.class,
                () -> execution.await(FakeCondition.never(), 5));
    }

    @Test
    @DisplayName("a sender lost during a wait ends the wait as cancelled and the bundle as senderLost")
    void senderLostDuringWait() {
        final boolean[] available = {true};
        // Registers the wait as the real command would, then reports the sender gone.
        WaitingDispatcher dispatcher = new WaitingDispatcher(FakeCondition.never(), 100) {
            @Override
            public boolean isSenderAvailable() {
                return available[0];
            }
        };
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("wait", 0));
        commands.add(new BundleCommand("after", 0));
        BundleExecution execution = new BundleExecution(
                new BundleDefinition("lost", null, true, commands), dispatcher, CONTEXT);
        dispatcher.execution = execution;
        BundleRecorder recorder = new BundleRecorder();
        execution.onTick();
        execution.advance(recorder);
        assertTrue(execution.isWaiting());
        execution.onTick();
        execution.advance(recorder);
        assertTrue(execution.isWaiting());
        available[0] = false;
        execution.onTick();
        execution.advance(recorder);
        assertTrue(execution.isFinished());
        assertTrue(execution.isSenderLost());
        String await = records("AWAIT").get(0);
        assertTrue(await.contains("outcome=cancelled"), await);
        assertTrue(await.contains("reason=senderLost"), await);
        assertTrue(records("BUNDLE_END").get(0).contains("senderLost=true"));
    }
}
