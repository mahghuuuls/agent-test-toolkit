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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A run whose operator dies, through the run's own state machine and the scheduler: the step that
 * killed finishes, nothing after it runs, a wait ends cancelled, the end record says why, and a run
 * that allows the death goes on. The death itself is played by the fake dispatcher telling the
 * scheduler, as the death observer does, so every case runs without a game.
 */
class OperatorDeathStopTest {

    private static final UUID OPERATOR = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return new RecordContext.Snapshot(RecordContext.SERVER, 100L);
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

    /** Never satisfied; the run's deadline or a stop ends it. */
    private static final class Never implements WaitCondition {
        boolean ended;

        @Override
        public Poll poll(int elapsedTicks) {
            return Poll.pending();
        }

        @Override
        public String kind() {
            return "fake";
        }

        @Override
        public void ended() {
            ended = true;
        }

        @Override
        public void describe(LogRecord record) {
        }
    }

    /**
     * Runs every command as a success. {@code kill} tells the scheduler that the operator (or, for
     * {@code killOther}, another player) died, inside the dispatch as a real {@code kill @s} does;
     * {@code wait} parks the run; {@code run child} starts the nested run, as the run command does.
     */
    private static class Dispatcher implements CommandDispatcher {
        final List<String> dispatched = new ArrayList<String>();
        final List<String> announced = new ArrayList<String>();
        BundleScheduler scheduler;
        BundleExecution execution;
        BundleExecution child;
        Never condition = new Never();

        @Override
        public CommandOutcome dispatch(String command) {
            dispatched.add(command);
            if ("kill".equals(command)) {
                scheduler.operatorDied(OPERATOR);
            } else if ("killOther".equals(command)) {
                scheduler.operatorDied(OTHER);
            } else if ("wait".equals(command)) {
                execution.await(condition, 100);
            } else if ("run child".equals(command)) {
                // As the run command binds a nested run: the same player, and its parent.
                child.bindOperator(OPERATOR, false, execution);
                scheduler.submit(child);
                execution.awaitChild(child);
            }
            return CommandOutcome.success();
        }

        @Override
        public void announce(String line) {
            announced.add(line);
        }
    }

    private static BundleDefinition definition(String name, boolean stopOnFailure, boolean mayDie,
                                               String... commands) {
        List<BundleCommand> list = new ArrayList<BundleCommand>();
        for (String command : commands) {
            list.add(new BundleCommand(command, 0));
        }
        return new BundleDefinition(name, null, stopOnFailure, false, false, null, mayDie, list);
    }

    private static BundleExecution submit(BundleScheduler scheduler, Dispatcher dispatcher, BundleDefinition definition) {
        BundleExecution execution = new BundleExecution(definition, dispatcher, CONTEXT);
        execution.bindOperator(OPERATOR, false, null);
        dispatcher.scheduler = scheduler;
        dispatcher.execution = execution;
        scheduler.submit(execution);
        return execution;
    }

    private static void tick(BundleScheduler scheduler, int times) {
        BundleRecorder recorder = new BundleRecorder();
        for (int i = 0; i < times; i++) {
            scheduler.tick(recorder);
        }
    }

    private static List<String> records(String type) {
        List<String> out = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[" + type + "]")) {
                out.add(line);
            }
        }
        return out;
    }

    @Test
    @DisplayName("kill @s with stopOnFailure false: the kill finishes, say after never runs, the end says operatorDied")
    void killStopsTheRun() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher, definition("dies", false, false, "kill", "say after"));
        tick(scheduler, 3);
        assertTrue(run.isFinished());
        assertEquals(Arrays.asList("kill"), dispatcher.dispatched, "the killing step ran, nothing after it");
        assertTrue(run.isStoppedEarly());
        assertFalse(run.isSenderLost());
        assertEquals(BundleExecution.REASON_OPERATOR_DIED, run.getStopReason());
        assertEquals(1, run.getExecuted());
        assertEquals(1, run.getFailed(), "the death is the run's one failure");
        assertEquals(BundleExecution.KEY_OPERATOR_DIED, run.getFirstFailure());
        String end = records("BUNDLE_END").get(0);
        assertTrue(end.contains("stoppedEarly=true"), end);
        assertTrue(end.contains("reason=operatorDied"), end);
        String failure = records("ERROR").get(0);
        assertTrue(failure.contains("key=devtool.bundle.operatorDied"), failure);
        assertTrue(failure.contains("index=0"), "names the step that was running: " + failure);
    }

    @Test
    @DisplayName("the last step killing the operator still ends the run as cut off by the death")
    void lastStepKills() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher, definition("last", true, false, "say before", "kill"));
        tick(scheduler, 2);
        assertEquals(Arrays.asList("say before", "kill"), dispatcher.dispatched);
        assertEquals(BundleExecution.REASON_OPERATOR_DIED, run.getStopReason());
        assertEquals(1, run.getFailed());
    }

    @Test
    @DisplayName("a death during a wait ends the wait cancelled with reason=operatorDied and runs nothing after it")
    void deathDuringWait() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher, definition("waits", false, false, "wait", "say after"));
        tick(scheduler, 2);
        assertTrue(run.isWaiting());
        assertSame(run, scheduler.runningFor(OPERATOR), "the record names the waiting run");
        assertEquals(0, run.getLastDispatchedIndex(), "and the wait's step");
        assertEquals(1, scheduler.operatorDied(OPERATOR), "a zombie kills the operator between ticks");
        tick(scheduler, 1);
        assertTrue(run.isFinished());
        assertTrue(dispatcher.condition.ended, "the condition was told the wait is over");
        assertEquals(Arrays.asList("wait"), dispatcher.dispatched);
        String await = records("AWAIT").get(0);
        assertTrue(await.contains("outcome=cancelled"), await);
        assertTrue(await.contains("reason=operatorDied"), await);
        assertEquals(1, run.getFailed(), "the cancelled wait itself is not counted again");
    }

    @Test
    @DisplayName("a death during a delay stops the run before the delayed step")
    void deathBetweenSteps() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        List<BundleCommand> list = Arrays.asList(new BundleCommand("say first", 0), new BundleCommand("say later", 20));
        BundleExecution run = submit(scheduler, dispatcher,
                new BundleDefinition("delayed", null, true, false, false, null, false, list));
        tick(scheduler, 3);
        scheduler.operatorDied(OPERATOR);
        tick(scheduler, 30);
        assertEquals(Arrays.asList("say first"), dispatcher.dispatched);
        assertEquals(BundleExecution.REASON_OPERATOR_DIED, run.getStopReason());
    }

    @Test
    @DisplayName("operatorMayDie: the run goes on after the death and ends with failed=0")
    void operatorMayDie() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher,
                definition("allowed", true, true, "kill", "client respawn", "say after"));
        tick(scheduler, 2);
        assertTrue(run.isFinished());
        assertEquals(Arrays.asList("kill", "client respawn", "say after"), dispatcher.dispatched);
        assertEquals(0, run.getFailed());
        assertFalse(run.isStoppedEarly());
        assertNull(run.getStopReason());
        assertFalse(records("BUNDLE_END").get(0).contains("reason="));
    }

    @Test
    @DisplayName("another player's death never stops a run")
    void otherPlayerDeath() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher, definition("other", true, false, "killOther", "say after"));
        tick(scheduler, 2);
        assertEquals(Arrays.asList("killOther", "say after"), dispatcher.dispatched);
        assertEquals(0, run.getFailed());
        assertNull(run.getStopReason());
        assertNull(scheduler.runningFor(OTHER));
    }

    @Test
    @DisplayName("a run started while its operator is dead fails at its start and runs no step")
    void startedDead() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleDefinition late = definition("late", true, false, "say a", "say b");
        assertTrue(BundleExecution.failsAtStart(true, late, null), "asked before a checkpoint is restored");
        BundleExecution run = new BundleExecution(late, dispatcher, CONTEXT);
        dispatcher.scheduler = scheduler;
        dispatcher.execution = run;
        run.bindOperator(OPERATOR, true, null);
        run.setQuiet(true);
        scheduler.submit(run);
        tick(scheduler, 1);
        assertTrue(run.isFinished());
        assertTrue(dispatcher.dispatched.isEmpty());
        assertEquals(0, run.getExecuted());
        assertEquals(1, run.getFailed());
        assertEquals(BundleExecution.KEY_OPERATOR_DIED, run.getFirstFailure());
        String failure = records("ERROR").get(0);
        assertFalse(failure.contains("index="), "no step ran, so none is named: " + failure);
        assertEquals("[DevToolkit] Bundle 'late' at its start failed: devtool.bundle.operatorDied",
                dispatcher.announced.get(0));
    }

    @Test
    @DisplayName("a run that allows the death, or whose parent does, is not stopped at its start")
    void startedDeadAllowed() {
        BundleDefinition allowed = definition("late", true, true, "say a");
        BundleDefinition strict = definition("late", true, false, "say a");
        assertFalse(BundleExecution.failsAtStart(true, allowed, null));
        assertFalse(BundleExecution.failsAtStart(false, strict, null), "an operator alive at the start");
        BundleExecution run = new BundleExecution(allowed, new Dispatcher(), CONTEXT);
        run.bindOperator(OPERATOR, true, null);
        assertTrue(run.isOperatorMayDie(), "its own operatorMayDie kept");
        assertFalse(run.operatorDied(), "and the dead operator does not stop it");

        BundleExecution mayDieParent = new BundleExecution(allowed, new Dispatcher(), CONTEXT);
        BundleExecution strictParent = new BundleExecution(strict, new Dispatcher(), CONTEXT);
        assertFalse(BundleExecution.failsAtStart(true, strict, mayDieParent), "a nested run follows its parent");
        assertTrue(BundleExecution.failsAtStart(true, allowed, strictParent), "both ways");
        BundleExecution child = new BundleExecution(strict, new Dispatcher(), CONTEXT);
        child.bindOperator(OPERATOR, true, mayDieParent);
        assertTrue(child.isOperatorMayDie());
        assertFalse(child.operatorDied(), "so the dead operator does not stop it");
    }

    @Test
    @DisplayName("a quiet run says the stop in its one failure line")
    void quietLine() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution run = submit(scheduler, dispatcher, definition("hushed", true, false, "kill", "say after"));
        run.setQuiet(true);
        tick(scheduler, 2);
        assertEquals(1, dispatcher.announced.size());
        assertTrue(dispatcher.announced.get(0).contains(BundleExecution.KEY_OPERATOR_DIED), dispatcher.announced.get(0));
    }

    @Test
    @DisplayName("a nested run stops with its parent; the parent runs nothing after the nested run")
    void nestedStopsWithParent() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution parent = submit(scheduler, dispatcher,
                definition("parent", false, false, "run child", "say after child"));
        Dispatcher childDispatcher = new Dispatcher();
        childDispatcher.scheduler = scheduler;
        BundleExecution child = new BundleExecution(definition("child", false, false, "wait", "say in child"),
                childDispatcher, CONTEXT);
        childDispatcher.execution = child;
        dispatcher.child = child;
        tick(scheduler, 3);
        assertTrue(child.isWaiting());
        assertSame(child, scheduler.runningFor(OPERATOR), "the record names the nested run's step");
        assertEquals(2, scheduler.operatorDied(OPERATOR));
        ToolkitLog.stopCaptureForTesting();
        ToolkitLog.startCaptureForTesting();
        tick(scheduler, 1);
        assertFalse(parent.isFinished(), "the parent waits for the nested run to end first");
        tick(scheduler, 1);
        List<String> order = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[AWAIT]") || line.contains("[BUNDLE_END]")) {
                order.add((line.contains("[AWAIT]") ? "AWAIT " : "END ")
                        + (line.contains("bundle=child") ? "child" : "parent"));
            }
        }
        assertEquals(Arrays.asList("AWAIT child", "END child", "END parent"), order,
                "the nested run's wait and end come before the parent's end, and so before its answer");
        assertTrue(parent.isFinished());
        assertTrue(child.isFinished());
        assertEquals(BundleExecution.REASON_OPERATOR_DIED, parent.getStopReason());
        assertEquals(BundleExecution.REASON_OPERATOR_DIED, child.getStopReason());
        assertEquals(Arrays.asList("run child"), dispatcher.dispatched);
        assertEquals(Arrays.asList("wait"), childDispatcher.dispatched);
        assertEquals(0, scheduler.activeCount());
    }

    @Test
    @DisplayName("a nested run follows its parent's operatorMayDie, whatever its own file says")
    void nestedFollowsParent() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher();
        BundleExecution parent = submit(scheduler, dispatcher,
                definition("parent", true, true, "run child", "say after child"));
        Dispatcher childDispatcher = new Dispatcher();
        childDispatcher.scheduler = scheduler;
        BundleExecution child = new BundleExecution(definition("child", true, false, "kill", "say in child"),
                childDispatcher, CONTEXT);
        childDispatcher.execution = child;
        dispatcher.child = child;
        tick(scheduler, 5);
        assertTrue(parent.isFinished());
        assertEquals(Arrays.asList("kill", "say in child"), childDispatcher.dispatched);
        assertEquals(Arrays.asList("run child", "say after child"), dispatcher.dispatched);
        assertEquals(0, parent.getFailed());
    }

    @Test
    @DisplayName("a lost caller still ends as senderLost, not counted as a failure, with no reason field")
    void senderLostUnchanged() {
        BundleScheduler scheduler = new BundleScheduler();
        Dispatcher dispatcher = new Dispatcher() {
            @Override
            public boolean isSenderAvailable() {
                return false;
            }
        };
        BundleExecution run = submit(scheduler, dispatcher, definition("gone", true, false, "say a"));
        tick(scheduler, 1);
        assertTrue(run.isSenderLost());
        assertEquals(0, run.getFailed());
        assertEquals(BundleExecution.REASON_SENDER_LOST, run.getStopReason());
        String end = records("BUNDLE_END").get(0);
        assertTrue(end.contains("senderLost=true"), end);
        assertFalse(end.contains("reason="), end);
    }
}
