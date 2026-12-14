package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * The server's side of {@code client await screen}: the client's {@code done} passes and its
 * {@code AWAIT} record names the screen it found; the client's own timeout fails with the key a
 * run's timeout gives; any other answer fails as any client step does.
 */
class ScreenWaitAnswerTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String TOKEN = "00112233445566778899aabbccddeeff";
    private static final String CHEST = "net.minecraft.client.gui.inventory.GuiChest";

    @BeforeEach
    @AfterEach
    void reset() {
        ClientReports.resetForTesting();
    }

    private static ClientActionWait sentWait() {
        BundleExecution run = new BundleExecution(new BundleDefinition("screens", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
        ClientReports.sent(run, PLAYER, "Steve", false, TOKEN, "screenWait", 100L, null, null);
        return ClientActionWait.forToken(PLAYER, TOKEN, ClientWaitDecision.MODE_DONE, null);
    }

    @Test
    @DisplayName("a matching screen passes, and the AWAIT record names its class")
    void matched() {
        ClientActionWait wait = sentWait();
        LogRecord before = LogRecord.of(EventType.AWAIT);
        wait.describe(before);
        assertEquals("none", before.getFields().get("screen"), "no answer yet");
        ClientReports.reported(PLAYER, TOKEN, "done", null, CHEST, new LinkedHashMap<String, String>());
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(1).getStatus());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals(CHEST, record.getFields().get("screen"));
        assertEquals("done", record.getFields().get("result"));
    }

    @Test
    @DisplayName("the client's timeout fails with devtool.wait.timeout and its words")
    void clientTimeout() {
        ClientActionWait wait = sentWait();
        ClientReports.reported(PLAYER, TOKEN, "failed", "timeout", "none", new LinkedHashMap<String, String>());
        WaitCondition.Poll poll = wait.poll(1);
        assertEquals(WaitCondition.Status.FAILED, poll.getStatus());
        assertEquals("devtool.wait.timeout", poll.getKey());
        assertEquals("result=failed reason=timeout", poll.getDetail());
    }

    @Test
    @DisplayName("another failure, such as a lost world, fails as any client step does")
    void otherFailure() {
        ClientActionWait wait = sentWait();
        ClientReports.reported(PLAYER, TOKEN, "failed", "noWorld", "none", new LinkedHashMap<String, String>());
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, wait.poll(1).getKey());
    }

    @Test
    @DisplayName("the screen wait's rule changes only the client's timeout")
    void decisionRule() {
        ClientWaitDecision.Decision passed = ClientWaitDecision.decide(ClientWaitDecision.MODE_DONE, "done", null,
                null, null, null, null, null);
        assertSame(passed, ClientWaitDecision.forScreenWait(passed, "done", null));
        ClientWaitDecision.Decision refused = ClientWaitDecision.decide(ClientWaitDecision.MODE_DONE, "refused",
                "busy", null, null, null, null, null);
        assertSame(refused, ClientWaitDecision.forScreenWait(refused, "refused", "busy"));
        ClientWaitDecision.Decision timedOut = ClientWaitDecision.forScreenWait(
                ClientWaitDecision.decide(ClientWaitDecision.MODE_DONE, "failed", "timeout", null, null, null, null,
                        null), "failed", "timeout");
        assertEquals("devtool.wait.timeout", timedOut.getKey());
    }
}
