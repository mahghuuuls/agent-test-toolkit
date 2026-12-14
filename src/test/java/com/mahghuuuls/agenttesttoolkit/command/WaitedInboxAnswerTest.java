package com.mahghuuuls.agenttesttoolkit.command;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.inbox.Inbox;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A waited inbox request's one-step run and its answer: the request's own line, a run that may go
 * on with its operator dead, and a result written when the run ends, {@code done} or
 * {@code failed} with the step's key and detail.
 */
class WaitedInboxAnswerTest {

    private static final String LINE = "devtool client respawn wait=done";

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static JsonObject read(File file) throws Exception {
        return new JsonParser().parse(new String(Files.readAllBytes(file.toPath()),
                Charset.forName("UTF-8"))).getAsJsonObject();
    }

    private static InboxRequest request() {
        return InboxRequest.parse("w7", "client respawn wait=done");
    }

    /** The waited run, its one step answered by this dispatcher. */
    private static BundleExecution run(CommandDispatcher dispatcher) {
        BundleDefinition bundle = InboxDispatch.waitedBundle(request(), LINE);
        return new BundleExecution(bundle, dispatcher, () -> new RecordContext.Snapshot(RecordContext.SERVER, 7L));
    }

    @Test
    @DisplayName("the run is one step, the request's line, and may go on with its operator dead")
    void oneStep() {
        BundleDefinition bundle = InboxDispatch.waitedBundle(request(), LINE);
        assertEquals("inbox-request-w7", bundle.getName());
        assertEquals(1, bundle.size());
        assertEquals(LINE, bundle.getCommands().get(0).getCommand());
        assertTrue(bundle.isOperatorMayDie());
        assertTrue(bundle.isStopOnFailure());
    }

    @Test
    @DisplayName("a step whose wait passed is done")
    void done(@TempDir File dir) throws Exception {
        BundleExecution execution = run(command -> CommandOutcome.success());
        BundleRecorder.recordStart(execution);
        execution.advance(new BundleRecorder());
        InboxDispatch.answerWaited(request(), execution, false, dir);
        JsonObject doc = read(new File(dir, "w7.result.json"));
        assertEquals("done", doc.get("outcome").getAsString());
        assertTrue(doc.get("waited").getAsBoolean());
        assertFalse(doc.has("reason"));
        assertFalse(doc.has("key"));
        assertFalse(doc.has("detail"));
    }

    @Test
    @DisplayName("a step whose wait failed is failed with its key and detail")
    void waitFailed(@TempDir File dir) throws Exception {
        final BundleExecution[] self = new BundleExecution[1];
        BundleExecution execution = run(command -> {
            self[0].await(new WaitCondition() {
                @Override
                public Poll poll(int elapsedTicks) {
                    return Poll.failed("devtool.client.actionFailed", "result=refused reason=screenOpen");
                }

                @Override
                public String kind() {
                    return "client";
                }

                @Override
                public void describe(LogRecord record) {
                }
            }, 40);
            return CommandOutcome.success();
        });
        self[0] = execution;
        BundleRecorder.recordStart(execution);
        for (int i = 0; i < 20 && !execution.isFinished(); i++) {
            execution.onTick();
            execution.advance(new BundleRecorder());
        }
        assertTrue(execution.isFinished());
        InboxDispatch.answerWaited(request(), execution, false, dir);
        JsonObject doc = read(new File(dir, "w7.result.json"));
        assertEquals("failed", doc.get("outcome").getAsString());
        assertEquals("commandFailed", doc.get("reason").getAsString());
        assertEquals("devtool.client.actionFailed", doc.get("key").getAsString());
        assertTrue(doc.get("detail").getAsString().contains("result=refused reason=screenOpen"),
                doc.get("detail").getAsString());
    }

    @Test
    @DisplayName("a step refused at once is failed with its key; a discarded run says serverStopped")
    void refusedAndDiscarded(@TempDir File dir) throws Exception {
        BundleExecution execution = run(command -> CommandOutcome.failure("devtool.client.noClient",
                "devtool.client.noClient"));
        execution.advance(new BundleRecorder());
        InboxDispatch.answerWaited(request(), execution, false, dir);
        JsonObject doc = read(new File(dir, "w7.result.json"));
        assertEquals("failed", doc.get("outcome").getAsString());
        assertEquals("devtool.client.noClient", doc.get("key").getAsString());

        BundleExecution discarded = run(command -> CommandOutcome.success());
        InboxDispatch.answerWaited(request(), discarded, true, dir);
        assertEquals("serverStopped", read(new File(dir, "w7.result.json")).get("reason").getAsString());
    }

    @Test
    @DisplayName("the key is the one the failure was recorded with, never read back out of its words")
    void keyIsData(@TempDir File dir) throws Exception {
        BundleExecution execution = run(command -> CommandOutcome.failure("devtool.wait.timeout looks like a key",
                null));
        execution.advance(new BundleRecorder());
        assertNull(execution.getFirstFailureKey(), "a failure without a key has none");
        InboxDispatch.answerWaited(request(), execution, false, dir);
        JsonObject doc = read(new File(dir, "w7.result.json"));
        assertFalse(doc.has("key"), "the words are not parsed for a key");
        assertEquals("devtool.wait.timeout looks like a key", doc.get("detail").getAsString());
    }

    @Test
    @DisplayName("a run whose caller left is failed with senderLost")
    void senderLost(@TempDir File dir) throws Exception {
        BundleExecution execution = run(new CommandDispatcher() {
            @Override
            public CommandOutcome dispatch(String command) {
                return CommandOutcome.success();
            }

            @Override
            public boolean isSenderAvailable() {
                return false;
            }
        });
        execution.onTick();
        execution.advance(new BundleRecorder());
        assertTrue(execution.isSenderLost());
        InboxDispatch.answerWaited(request(), execution, false, dir);
        JsonObject doc = read(new File(dir, "w7.result.json"));
        assertEquals("failed", doc.get("outcome").getAsString());
        assertEquals("senderLost", doc.get("reason").getAsString());
    }

    @Test
    @DisplayName("a run that cannot start is answered once, at once; a started one once, when it ends")
    void answeredOnce(@TempDir File dir) throws Exception {
        RecordContext.Snapshot context = new RecordContext.Snapshot(RecordContext.SERVER, 7L);
        assertNull(InboxDispatch.startWaited(request(), context, Inbox.COMMAND, dir, () -> {
            throw new net.minecraft.command.CommandException("devtool.client.noClient");
        }));
        assertEquals(java.util.Arrays.asList("w7.result.json"), java.util.Arrays.asList(dir.list()));
        JsonObject refused = read(new File(dir, "w7.result.json"));
        assertEquals("commandFailed", refused.get("reason").getAsString());
        assertEquals("devtool.client.noClient", refused.get("detail").getAsString());
        assertTrue(new File(dir, "w7.result.json").delete());

        final int[] answers = new int[1];
        final BundleExecution started = run(command -> CommandOutcome.success());
        started.addCompletionListener((ended, discarded) -> answers[0]++);
        BundleExecution returned = InboxDispatch.startWaited(request(), context, Inbox.COMMAND, dir, () -> started);
        assertSame(started, returned);
        assertEquals(0, dir.list().length, "nothing is answered before the run ends");
        started.advance(new BundleRecorder());
        assertTrue(started.isFinished());
        assertEquals(1, answers[0]);
        assertEquals("done", read(new File(dir, "w7.result.json")).get("outcome").getAsString());
        assertEquals(1, dir.list().length);
    }
}
