package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.command.CommandOutcomes;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A step that must fail passes only with the declared failure, and its record says what happened. */
class ExpectedFailureTest {

    private static final String REFUSED = "Vanilla XP is disabled.";
    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return new RecordContext.Snapshot(RecordContext.SERVER, 100L);
        }
    };

    private final List<String> said = new ArrayList<String>();
    private BundleExecution execution;

    @BeforeEach
    void startCapture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stopCapture() {
        ToolkitLog.stopCaptureForTesting();
    }

    /** Fails {@code xp} with a mod's plain text, forgives {@code kill} as vanilla's table does, and runs the rest. */
    private CommandDispatcher dispatcher() {
        return new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                return dispatch(command, Collections.<String>emptySet());
            }

            @Override
            public CommandOutcome dispatch(String command, Collection<String> tolerated) {
                if (command.startsWith("xp")) {
                    return CommandOutcomes.classify(0, REFUSED, tolerated, "xp", new String[0]);
                }
                if (command.startsWith("kill")) {
                    return CommandOutcomes.classify(0, CommandOutcomes.KEY_SELECTOR_NOT_FOUND, tolerated, "kill",
                            new String[0]);
                }
                if (command.startsWith("threw")) {
                    return CommandOutcome.failure("IllegalStateException: broken");
                }
                if (command.startsWith("handled")) {
                    return CommandOutcome.success("handled by another mod");
                }
                if (command.startsWith("wait")) {
                    final boolean satisfied = command.endsWith("ok");
                    execution.await(new FixedWait(satisfied), 1);
                }
                if (command.equals("after")) {
                    ToolkitLog.write(LogRecord.of(EventType.MARK).add("label", "after"));
                }
                return CommandOutcome.success();
            }

            @Override
            public void report(String message, boolean failure) {
                if (failure) {
                    said.add(message);
                }
            }
        };
    }

    private static final class FixedWait implements WaitCondition {
        private final boolean satisfied;

        FixedWait(boolean satisfied) {
            this.satisfied = satisfied;
        }

        @Override
        public Poll poll(int elapsedTicks) {
            return satisfied ? Poll.satisfied() : Poll.pending();
        }

        @Override
        public String kind() {
            return "fixed";
        }

        @Override
        public void describe(LogRecord record) {
        }
    }

    private void run(boolean stopOnFailure, BundleCommand... commands) {
        execution = new BundleExecution(new BundleDefinition("expect", null, stopOnFailure, Arrays.asList(commands)),
                dispatcher(), CONTEXT);
        BundleRecorder.recordStart(execution);
        BundleRecorder recorder = new BundleRecorder();
        for (int i = 0; i < 4 && !execution.isFinished(); i++) {
            execution.advance(recorder);
            execution.onTick();
        }
        assertTrue(execution.isFinished());
    }

    private static BundleCommand must(String command, ExpectedFailure expected) {
        return new BundleCommand(command, 0, null, expected);
    }

    private static String only(EventType type) {
        String found = null;
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[" + type + "]")) {
                assertNull(found, "one " + type + " only: " + ToolkitLog.capturedForTesting());
                found = record;
            }
        }
        return found;
    }

    private static void contains(String record, String... parts) {
        for (String part : parts) {
            assertTrue(record != null && record.contains(part), part + " in " + record);
        }
    }

    @Test
    @DisplayName("the declared failure passes, is recorded as a passed check, counts as no failure, and the bundle goes on")
    void happens() {
        for (ExpectedFailure expected : new ExpectedFailure[] {ExpectedFailure.byDetail(REFUSED),
                ExpectedFailure.byKey(REFUSED)}) {
            ToolkitLog.startCaptureForTesting();
            run(true, must("xp 14L @s", expected), new BundleCommand("after", 0));
            contains(only(EventType.ASSERT), "predicate=command.failure", "bundle=expect", "index=0",
                    "command=\"xp 14L @s\"", "by=" + expected.getBy(), "expected=\"" + REFUSED + "\"", "observed=failed",
                    "detail=\"" + REFUSED + "\"", "outcome=pass");
            contains(only(EventType.MARK), "label=after");
            contains(only(EventType.BUNDLE_END), "executed=2", "failed=0", "tolerated=0", "stoppedEarly=false");
            assertNull(only(EventType.ERROR));
            assertNull(execution.getFirstFailureKey());
            assertTrue(said.isEmpty(), said.toString());
        }
    }

    @Test
    @DisplayName("a command that succeeds fails the check and stops the bundle, with the note of a command another mod took")
    void succeeds() {
        run(true, must("handled", ExpectedFailure.byDetail(REFUSED)), new BundleCommand("after", 0));
        contains(only(EventType.ASSERT), "observed=succeeded", "note=\"handled by another mod\"", "outcome=fail");
        assertNull(only(EventType.MARK));
        contains(only(EventType.ERROR), "devtool.assert.failed", REFUSED, "but the command succeeded");
        contains(only(EventType.BUNDLE_END), "failed=1", "stoppedEarly=true");
        assertEquals("devtool.assert.failed", execution.getFirstFailureKey());
        assertEquals(1, said.size(), said.toString());
    }

    @Test
    @DisplayName("another failure fails the check and keeps its own words; without stopOnFailure the bundle goes on")
    void another() {
        run(false, must("threw", ExpectedFailure.byDetail(REFUSED)), new BundleCommand("after", 0));
        String check = only(EventType.ASSERT);
        contains(check, "observed=failed", "detail=\"IllegalStateException: broken\"", "outcome=fail");
        assertFalse(check.contains(" key="), "it gave none: " + check);
        contains(only(EventType.ERROR), "got 'IllegalStateException: broken'");
        contains(only(EventType.BUNDLE_END), "executed=2", "failed=1", "stoppedEarly=false");
        contains(only(EventType.MARK), "label=after");
    }

    @Test
    @DisplayName("the match is exact: a part of the text, another case, or the key where the detail is asked does not pass")
    void exact() {
        assertTrue(ExpectedFailure.byKey("a.b").matches("a.b", "a.b: more"));
        assertFalse(ExpectedFailure.byDetail("a.b").matches("a.b", "a.b: more"));
        assertTrue(ExpectedFailure.byDetail("a.b: more").matches("a.b", "a.b: more"));
        assertFalse(ExpectedFailure.byKey("a.b").matches(null, "a.b"));
        assertFalse(ExpectedFailure.byDetail("vanilla xp is disabled.").matches(REFUSED, REFUSED));
        assertFalse(ExpectedFailure.byDetail("Vanilla XP").matches(REFUSED, REFUSED));
    }

    @Test
    @DisplayName("a removal that found nothing is the failure it was, not a forgiven one")
    void forgiven() {
        run(true, must("kill @e[tag=x]", ExpectedFailure.byKey(CommandOutcomes.KEY_SELECTOR_NOT_FOUND)));
        contains(only(EventType.ASSERT), "outcome=pass", "key=" + CommandOutcomes.KEY_SELECTOR_NOT_FOUND);
        assertNull(only(EventType.TOLERATED));
        contains(only(EventType.BUNDLE_END), "failed=0", "tolerated=0");
    }

    @Test
    @DisplayName("a wait that had to time out passes by its key, and one that is satisfied fails")
    void waits() {
        run(true, must("wait no", ExpectedFailure.byKey(BundleExecution.KEY_WAIT_TIMEOUT)), new BundleCommand("after", 0));
        contains(only(EventType.ASSERT), "key=devtool.wait.timeout", "outcome=pass");
        contains(only(EventType.BUNDLE_END), "executed=2", "failed=0");
        ToolkitLog.startCaptureForTesting();
        run(true, must("wait ok", ExpectedFailure.byKey(BundleExecution.KEY_WAIT_TIMEOUT)), new BundleCommand("after", 0));
        contains(only(EventType.ASSERT), "observed=succeeded", "outcome=fail");
        contains(only(EventType.BUNDLE_END), "executed=1", "failed=1", "stoppedEarly=true");
    }

    @Test
    @DisplayName("a placeholder without a value is judged too")
    void placeholder() {
        CommandDispatcher unbound = new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                return CommandOutcome.success();
            }

            @Override
            public String resolve(String command) throws PlaceholderException {
                throw new PlaceholderException(PlaceholderException.KEY_UNBOUND, "${fixture.x}", "no value");
            }
        };
        execution = new BundleExecution(new BundleDefinition("expect", null, true, Collections.singletonList(
                must("tp ${fixture.x} 0 0 0", ExpectedFailure.byKey(PlaceholderException.KEY_UNBOUND)))), unbound, CONTEXT);
        execution.advance(new BundleRecorder());
        contains(only(EventType.ASSERT), "key=devtool.placeholder.unbound", "outcome=pass");
        assertEquals(0, execution.getFailed());
    }

    /** Runs a step that starts a nested run; {@code childStep} is that run's only command, null for an empty one. */
    private void runNested(boolean stopOnFailure, ExpectedFailure expected, String childStep) {
        ToolkitLog.startCaptureForTesting();
        final BundleExecution nested = new BundleExecution(new BundleDefinition("child", null, true,
                childStep == null ? Collections.<BundleCommand>emptyList()
                        : Collections.singletonList(new BundleCommand(childStep, 0))), dispatcher(), CONTEXT);
        final CommandDispatcher plain = dispatcher();
        execution = new BundleExecution(new BundleDefinition("expect", null, stopOnFailure, Arrays.asList(
                new BundleCommand("first", 0), must("devtool run child", expected), new BundleCommand("after", 3))),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String command) {
                        if (command.equals("devtool run child")) {
                            execution.awaitChild(nested);
                            return CommandOutcome.success();
                        }
                        return plain.dispatch(command);
                    }
                }, CONTEXT);
        BundleRecorder recorder = new BundleRecorder();
        execution.advance(recorder);
        assertNull(only(EventType.ASSERT), "not judged before the nested run ended");
        BundleExecution.Listener silent = new BundleExecution.Listener() {
            @Override
            public void onCommandFailed(BundleExecution run, int index, String command, String detail) {
            }

            @Override
            public void onFinished(BundleExecution run) {
            }
        };
        nested.advance(silent);
        for (int i = 0; i < 6 && !execution.isFinished(); i++) {
            execution.onTick();
            execution.advance(recorder);
        }
        assertTrue(execution.isFinished());
    }

    @Test
    @DisplayName("a nested run is judged once, by its own first failure, at the step that started it")
    void nested() {
        runNested(true, ExpectedFailure.byKey(REFUSED), "xp 14L @s");
        contains(only(EventType.ASSERT), "index=1", "command=\"devtool run child\"", "key=\"" + REFUSED + "\"", "outcome=pass");
        contains(only(EventType.BUNDLE_END), "executed=3", "failed=0");
        contains(only(EventType.MARK), "label=after");

        runNested(true, ExpectedFailure.byKey("a.b"), "xp 14L @s");
        contains(only(EventType.ASSERT), "observed=failed", "detail=\"" + REFUSED + "\"", "outcome=fail");
        contains(only(EventType.BUNDLE_END), "executed=2", "failed=1", "stoppedEarly=true");

        runNested(false, ExpectedFailure.byKey("a.b"), null);
        contains(only(EventType.ASSERT), "observed=succeeded", "outcome=fail");
        contains(only(EventType.BUNDLE_END), "executed=3", "failed=1", "stoppedEarly=false");
        contains(only(EventType.MARK), "label=after");
    }

    @Test
    @DisplayName("a wait that ends otherwise lets the bundle go on when it may, and the next step keeps its delay")
    void waitGoesOn() {
        run(false, must("wait ok", ExpectedFailure.byKey(BundleExecution.KEY_WAIT_TIMEOUT)), new BundleCommand("after", 1));
        contains(only(EventType.BUNDLE_END), "executed=2", "failed=1", "stoppedEarly=false", "durationTicks=2");
        contains(only(EventType.MARK), "label=after");
    }

    private static BundleDefinition parse(String step) throws BundleParseException {
        return BundleParser.parse("{\"b\":{\"commands\":[" + step + "]}}").get("b");
    }

    @Test
    @DisplayName("the file gives either a key or a detail, and nothing else")
    void parsed() throws BundleParseException {
        ExpectedFailure detail = parse("{\"command\":\"xp 1\",\"expectFailure\":{\"detail\":\"" + REFUSED + "\"}}")
                .getCommands().get(0).getExpectedFailure();
        assertEquals("detail", detail.getBy());
        assertEquals(REFUSED, detail.getText());
        assertEquals("key", parse("{\"command\":\"xp 1\",\"expectFailure\":{\"key\":\"a.b\"}}")
                .getCommands().get(0).getExpectedFailure().getBy());
        assertNull(parse("{\"command\":\"xp 1\",\"expectFailure\":null}").getCommands().get(0).getExpectedFailure());
        for (String wrong : new String[] {"true", "\"a.b\"", "[]", "{}", "{\"keys\":\"a.b\"}", "{\"key\":\" \"}",
                "{\"key\":1}", "{\"key\":\"a\",\"detail\":\"b\"}"}) {
            assertThrows(BundleParseException.class,
                    () -> parse("{\"command\":\"xp 1\",\"expectFailure\":" + wrong + "}"), wrong);
        }
        assertThrows(BundleParseException.class, () -> parse(
                "{\"command\":\"xp 1\",\"toleratedFailures\":[\"a\"],\"expectFailure\":{\"key\":\"a\"}}"));
    }

    @Test
    @DisplayName("the hash follows the declaration, and a bundle without one keeps the hash it had")
    void hash() throws BundleParseException {
        String plain = BundleHashes.normalizedHash(parse("\"xp 1\""));
        String key = BundleHashes.normalizedHash(parse("{\"command\":\"xp 1\",\"expectFailure\":{\"key\":\"a\"}}"));
        String detail = BundleHashes.normalizedHash(parse("{\"command\":\"xp 1\",\"expectFailure\":{\"detail\":\"a\"}}"));
        assertNotEquals(plain, key);
        assertNotEquals(key, detail);
        // Written out whole: a line more, whatever it says, would give every older bundle another hash.
        assertEquals("v1\nname=1:b\nstopOnFailure=true\ntrace=false\ncommands=1\ncommand=4:xp 1\ndelayTicks=0\ntolerated=0\n",
                BundleHashes.normalized(parse("\"xp 1\"")));
    }
}
