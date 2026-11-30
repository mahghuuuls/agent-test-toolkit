package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.wait.ClientActionWait;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ClientWaitDecision;
import net.minecraft.entity.player.EntityPlayerMP;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A respawn or close that a bundle waits on, answered through the server's report path: the answer
 * carries no token, and the wait still resolves, because the outstanding request, the kept step
 * and the answer are all known by one key. The record of the answer names who forwarded it.
 */
class LifecycleWaitReportTest {

    private static final UUID BOB_ID = UUID.fromString("00000000-0000-0000-0000-0000000b0b01");

    private EntityPlayerMP bob;

    @BeforeEach
    void setUp() {
        ClientCapabilities.resetForTesting();
        ClientReports.install();
        bob = TestPlayers.player("Bob", BOB_ID);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        ClientReports.loggedOut(BOB_ID);
        ClientCapabilities.resetForTesting();
    }

    private static BundleExecution run() {
        return new BundleExecution(new BundleDefinition("respawns", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
    }

    @Test
    @DisplayName("a forwarded respawn's done answer, without a token, satisfies the wait and names the forwarder")
    void respawnAnswerResolvesWait() {
        String key = ClientCapabilities.answerKey("respawn", 40L, "");
        ClientCapabilities.expect(bob, "respawn", 40L, "Alex");
        ClientReports.sent(run(), BOB_ID, "Bob", true, key, "respawn", 40L, null, null);
        ClientActionWait wait = ClientActionWait.forToken(BOB_ID, key, ClientWaitDecision.MODE_DONE, null);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());

        ClientCapabilities.report(bob, new ClientActionReport("respawn", "done", "", "", "", "", 40L));
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
        String record = ToolkitLog.capturedForTesting().get(0);
        assertTrue(record.contains("action=reported"), record);
        assertTrue(record.contains("forwardedBy=Alex"), record);
    }

    @Test
    @DisplayName("a close the client refuses fails the wait with devtool.client.actionFailed and its reason")
    void refusedClose() {
        String key = ClientCapabilities.answerKey("close", 41L, "");
        ClientCapabilities.expect(bob, "close", 41L, "");
        ClientReports.sent(run(), BOB_ID, "Bob", false, key, "close", 41L, null, null);
        ClientActionWait wait = ClientActionWait.forToken(BOB_ID, key, ClientWaitDecision.MODE_DONE, null);
        ClientCapabilities.report(bob, new ClientActionReport("close", "refused", "noScreen", "", "", "", 41L));
        WaitCondition.Poll poll = wait.poll(1);
        assertEquals(WaitCondition.Status.FAILED, poll.getStatus());
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, poll.getKey());
        assertEquals("result=refused reason=noScreen", poll.getDetail());
    }
}
