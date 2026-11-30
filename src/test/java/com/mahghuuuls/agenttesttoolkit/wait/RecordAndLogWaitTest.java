package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The record and log line waits: a record of the named type whose named fields are exactly the
 * given values, written by the server after the wait starts and heard through the writer's record
 * listeners; and a client's log line, known by its watch's token, its round trip from the report
 * to the wait, and the watch dropped when its player leaves or the wait ends.
 */
class RecordAndLogWaitTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000e2");
    private static final String TOKEN = "aaaabbbbccccddddeeeeffff00001111";

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static LogRecord screenshot(String side, String action, String label) {
        return LogRecord.of(EventType.SCREENSHOT).add("side", side).add("worldTick", 120L)
                .add("action", action).add("label", label);
    }

    @Test
    @DisplayName("a record matches by type and exact field values; another type, value, a missing field or the client's own record does not")
    void matching() {
        java.util.Map<String, String> fields = RecordWait.parseFields(Arrays.asList("action=saved", "label=shot1"));
        assertTrue(RecordWait.matches(EventType.SCREENSHOT, fields, screenshot("SERVER", "saved", "shot1")));
        assertFalse(RecordWait.matches(EventType.SCREENSHOT, fields, screenshot("SERVER", "saved", "shot10")),
                "exact, not a part");
        assertFalse(RecordWait.matches(EventType.SCREENSHOT, fields, screenshot("SERVER", "failed", "shot1")));
        assertFalse(RecordWait.matches(EventType.MARK, fields, screenshot("SERVER", "saved", "shot1")));
        assertFalse(RecordWait.matches(EventType.SCREENSHOT, fields, screenshot("CLIENT", "saved", "shot1")),
                "the client's record in single player does not count");
        assertFalse(RecordWait.matches(EventType.SCREENSHOT, RecordWait.parseFields(Arrays.asList("file=a.png")),
                screenshot("SERVER", "saved", "shot1")), "a field the record lacks");
        assertTrue(RecordWait.matches(EventType.SCREENSHOT, RecordWait.parseFields(Collections.<String>emptyList()),
                screenshot("SERVER", "requested", "x")), "the type alone");
    }

    @Test
    @DisplayName("an unknown type, a word without both halves, and a field named twice are refused with a message")
    void wrongWords() {
        assertThrows(IllegalArgumentException.class, () -> RecordWait.parseType("screenshot"));
        assertThrows(IllegalArgumentException.class, () -> RecordWait.parseFields(Arrays.asList("action")));
        assertThrows(IllegalArgumentException.class, () -> RecordWait.parseFields(Arrays.asList("action=")));
        assertThrows(IllegalArgumentException.class, () -> RecordWait.parseFields(Arrays.asList("=saved")));
        assertThrows(IllegalArgumentException.class,
                () -> RecordWait.parseFields(Arrays.asList("label=a", "label=b")));
        assertEquals("a=b=c", RecordWait.parseFields(Arrays.asList("x=a=b=c")).get("x"), "split at the first =");
    }

    @Test
    @DisplayName("only a record written after the wait starts answers it; its type and tick are recorded; it stops listening when it ends")
    void listensFromStart() {
        ToolkitLog.write(screenshot("SERVER", "saved", "shot1"));
        RecordWait wait = RecordWait.start("SCREENSHOT", Arrays.asList("action=saved", "label=shot1"), () -> 500L);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus(), "the record before the start");
        ToolkitLog.write(screenshot("CLIENT", "saved", "shot1"));
        assertEquals(WaitCondition.Status.PENDING, wait.poll(2).getStatus());
        ToolkitLog.write(screenshot("SERVER", "saved", "shot1"));
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(3).getStatus());
        wait.ended();
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("SCREENSHOT action=saved label=shot1", record.getFields().get("waitedFor"));
        assertEquals("SCREENSHOT", record.getFields().get("matchedType"));
        assertEquals("120", record.getFields().get("matchedTick"), "the record's own tick");
        assertEquals("waitedFor=SCREENSHOT action=saved label=shot1", wait.subject());

        RecordWait other = RecordWait.start("MARK", Collections.<String>emptyList(), () -> 500L);
        other.ended();
        ToolkitLog.write(LogRecord.of(EventType.MARK).add("side", "SERVER").add("label", "x"));
        assertEquals(WaitCondition.Status.PENDING, other.poll(1).getStatus(), "no longer listening");
    }

    @Test
    @DisplayName("a record without its own tick is stamped with the server's tick when the wait sees it")
    void tickWithoutWorldTick() {
        RecordWait wait = RecordWait.start("STARTUP", Collections.<String>emptyList(), () -> 77L);
        ToolkitLog.write(LogRecord.of(EventType.STARTUP).add("version", "1.11.0"));
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(1).getStatus());
        wait.ended();
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("77", record.getFields().get("matchedTick"));
    }

    @Test
    @DisplayName("a client's watch: the report for its token answers it, another player's does not, and the line and ticks are recorded")
    void clientRoundTrip() {
        LogLineWait wait = LogLineWait.onClient(PLAYER, "Alex", TOKEN, "Saved screenshot", () -> 9L);
        assertTrue(LogLineWait.isWatching(TOKEN));
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        LogLineWait.reported(OTHER, TOKEN, "Saved screenshot as other.png", 40L, 41L);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(2).getStatus(), "another player's client cannot answer");
        StringBuilder line = new StringBuilder("Saved screenshot as shot1.png ");
        while (line.length() < 300) {
            line.append('z');
        }
        LogLineWait.reported(PLAYER, TOKEN, line.toString(), 50L, 51L);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(3).getStatus());
        wait.ended();
        assertFalse(LogLineWait.isWatching(TOKEN), "the token is forgotten when the wait ends");
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("client", record.getFields().get("source"));
        assertEquals("Saved screenshot", record.getFields().get("waitedFor"));
        assertEquals("Alex", record.getFields().get("player"));
        assertEquals(LogLineWait.RECORD_LINE, record.getFields().get("matchedLine").length());
        assertTrue(record.getFields().get("matchedLine").startsWith("Saved screenshot as shot1.png"));
        assertEquals("50", record.getFields().get("clientTick"));
        assertEquals("51", record.getFields().get("matchedTick"));
        LogLineWait.reported(PLAYER, TOKEN, "late", 60L, 61L);
    }

    @Test
    @DisplayName("the client's player leaving cancels a client watch")
    void clientLeaves() {
        LogLineWait wait = LogLineWait.onClient(PLAYER, "Alex", TOKEN, "never", () -> 9L);
        LogLineWait.loggedOut(PLAYER);
        WaitCondition.Poll poll = wait.poll(1);
        assertEquals(WaitCondition.Status.CANCELLED, poll.getStatus());
        assertEquals(ClientActionWait.REASON_SENDER_LOST, poll.getReason());
        wait.ended();
        assertFalse(LogLineWait.isWatching(TOKEN));
    }

    @Test
    @DisplayName("a server line wait arms the tap and disarms it when it ends")
    void serverWait() {
        LogLineWait wait = LogLineWait.onServer("joined the game", () -> 300L);
        assertNotNull(wait);
        assertTrue(com.mahghuuuls.agenttesttoolkit.logging.LogLineTap.isArmed());
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        org.apache.logging.log4j.LogManager.getLogger("minecraft/DedicatedServer").error("Bob joined the game");
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
        wait.ended();
        assertFalse(com.mahghuuuls.agenttesttoolkit.logging.LogLineTap.isArmed());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("server", record.getFields().get("source"));
        assertEquals("Bob joined the game", record.getFields().get("matchedLine"));
        assertEquals("300", record.getFields().get("matchedTick"));
        assertEquals("waitedFor=joined the game", wait.subject());
    }
}
