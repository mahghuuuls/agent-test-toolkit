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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The player a client wait waits on: named in its record and after the key of a timeout or a
 * cancellation, which matters when a step went to another player's client than the run's own;
 * and the readiness rule of {@code await client}.
 */
class ClientWaitPlayerTest {

    private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000009");
    private static final String TOKEN = "fedcba9876543210fedcba9876543210";

    @BeforeEach
    @AfterEach
    void reset() {
        ClientReports.resetForTesting();
    }

    private static BundleExecution run() {
        return new BundleExecution(new BundleDefinition("two_clients", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
    }

    @Test
    @DisplayName("a client step's wait names its target in the AWAIT record and as its subject")
    void actionWaitNamesTarget() {
        ClientReports.sent(run(), TARGET, "Bob", true, TOKEN, "key", 10L, "key.sneak", null);
        ClientActionWait wait = ClientActionWait.forToken(TARGET, TOKEN, ClientWaitDecision.MODE_DONE, null);
        assertEquals("player=Bob", wait.subject());
        wait.poll(1);
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("Bob", record.getFields().get("player"));
    }

    @Test
    @DisplayName("a target leaving cancels the wait with targetLost, and it names the target")
    void targetLeaves() {
        ClientReports.sent(run(), TARGET, "Bob", true, TOKEN, "key", 10L, "key.sneak", null);
        ClientActionWait wait = ClientActionWait.forToken(TARGET, TOKEN, ClientWaitDecision.MODE_DONE, null);
        ClientReports.loggedOut(TARGET);
        WaitCondition.Poll poll = wait.poll(2);
        assertEquals(WaitCondition.Status.CANCELLED, poll.getStatus());
        assertEquals(ClientActionWait.REASON_TARGET_LOST, poll.getReason(), "the target left, not the sender");
        assertEquals("player=Bob", wait.subject());

        ClientReports.sent(run(), TARGET, "Steve", false, TOKEN, "key", 11L, "key.sneak", null);
        ClientActionWait own = ClientActionWait.forToken(TARGET, TOKEN, ClientWaitDecision.MODE_DONE, null);
        ClientReports.loggedOut(TARGET);
        assertEquals("senderLost", own.poll(1).getReason(), "a step of the run's own player, as before");
    }

    @Test
    @DisplayName("a picture's wait names the player whose client takes it, and its leave as targetLost when that is another player")
    void pictureWaitNamesPlayer() {
        BundleExecution run = run();
        ClientReports.requestedPicture(run, TARGET, "Bob", true, "shot", 5L);
        ScreenshotWait wait = ScreenshotWait.forLatest(run, "shot");
        assertEquals("player=Bob", wait.subject());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("Bob", record.getFields().get("player"));
        ClientReports.loggedOut(TARGET);
        assertEquals(ClientActionWait.REASON_TARGET_LOST, wait.poll(1).getReason(),
                "a picture of another player's client: that player left, not the sender");

        BundleExecution own = run();
        ClientReports.requestedPicture(own, TARGET, "Steve", false, "self", 6L);
        ScreenshotWait mine = ScreenshotWait.forLatest(own, "self");
        ClientReports.loggedOut(TARGET);
        assertEquals("senderLost", mine.poll(1).getReason(), "the run's own player's picture, as before");
    }

    @Test
    @DisplayName("await client passes only for a player online whose client said hello")
    void readiness() {
        assertTrue(ClientPresentWait.decide(true, "1.10.0"));
        assertTrue(ClientPresentWait.decide(true, "1.4.0"), "any toolkit version that says hello");
        assertFalse(ClientPresentWait.decide(true, null), "online, still joining");
        assertFalse(ClientPresentWait.decide(false, null), "not online");
        ClientPresentWait wait = new ClientPresentWait(null, "Bob");
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus(), "no server: nobody is online");
        assertEquals("player=Bob", wait.subject());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("Bob", record.getFields().get("player"));
        assertEquals("false", record.getFields().get("online"));
        assertEquals(ClientPresentWait.KIND, wait.kind());
    }
}
